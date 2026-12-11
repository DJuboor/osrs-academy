"""The v2 duel net: memory over the last ticks, layer-normed residual blocks, a value learnt as a distribution, and the
tools that keep a never-ending run learning.

- Memory: a GRU reads History's ticks (oldest to newest) afresh every step, so nothing carries over between steps and
  every caller (trainer, pool, ladder, exhibitions) runs it like the feed-forward net.
- SimBa-style trunk: residual MLP blocks behind layer norm, which stay stable as they grow.
- HL-Gauss value: the critic classifies the return over fixed bins (a Gaussian-smoothed target), steadier than
  regressing noisy win/loss returns.
- ReDo: units that have gone dormant are given fresh weights (in) and no say (out), against the plasticity a long run
  loses.
- Self-prediction (SPR-style, the cheap core of the model-based methods): a small model predicts the next tick's
  latent from this one and the action taken, trained against the encoder's own next latent (stop-gradient).

And the macro space's net (NetMacro, stage 6), after Naton1's PvP agents: running input normalisation, a 512x2 MLP
actor and critic, and a small MLP a head sampled in order, each conditioned on the earlier choices and their
dependency masks.
"""
from __future__ import annotations

import torch
from torch import nn
from torch.nn import functional as F

BINS, VMIN, VMAX = 51, -2.0, 2.0  # returns are a fight's 1 + 0.3 x hp share (or -1) plus a little shaping


class Block(nn.Module):
    """x + MLP(LN(x)): a residual block of the SimBa trunk."""

    def __init__(self, width: int):
        super().__init__()
        self.norm, self.up, self.act, self.down = nn.LayerNorm(width), nn.Linear(width, 2 * width), nn.ReLU(), nn.Linear(2 * width, width)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return x + self.down(self.act(self.up(self.norm(x))))


class Encoder(nn.Module):
    """History's flat view (this tick's observation, then k-1 earlier ticks each with its actions) to one latent: each
    tick embedded, a GRU over them oldest first, then the residual trunk."""

    def __init__(self, obs: int, acts: int, k: int, width: int, blocks: int = 2):
        super().__init__()
        self.obs, self.acts, self.k = obs, acts, k
        self.embed = nn.Sequential(nn.Linear(obs + acts, width), nn.LayerNorm(width))
        self.gru = nn.GRU(width, width, batch_first=True)
        self.trunk = nn.Sequential(*[Block(width) for _ in range(blocks)])
        self.norm = nn.LayerNorm(width)

    def ticks(self, x: torch.Tensor) -> torch.Tensor:
        """(rows, k, obs + acts), oldest tick first; this tick's actions (not yet taken) are zeros."""
        n = len(x)
        now = torch.cat([x[:, :self.obs], x.new_zeros(n, self.acts)], 1).unsqueeze(1)
        before = x[:, self.obs:].reshape(n, self.k - 1, self.obs + self.acts)
        return torch.cat([now, before], 1).flip(1)

    def forward(self, x: torch.Tensor, unrolled: bool = False) -> torch.Tensor:
        seq = self.embed(self.ticks(x))
        h = self.unrolled(seq) if unrolled else self.gru(seq)[1][-1]
        return self.norm(self.trunk(h))

    def unrolled(self, seq: torch.Tensor) -> torch.Tensor:
        """The GRU's last state from its own weights, gate by gate (r, z, n as torch orders them): the same numbers as
        nn.GRU, in ops torch.func.vmap can batch over many nets (it has no rule for the fused GRU)."""
        g = self.gru
        xi = seq @ g.weight_ih_l0.T + g.bias_ih_l0  # every tick's input projection at once
        h = seq.new_zeros(seq.shape[0], g.hidden_size)
        for t in range(seq.shape[1]):
            hh = h @ g.weight_hh_l0.T + g.bias_hh_l0
            ir, iz, i_n = xi[:, t].chunk(3, -1)
            hr, hz, h_n = hh.chunk(3, -1)
            r, z = torch.sigmoid(ir + hr), torch.sigmoid(iz + hz)
            h = (1 - z) * torch.tanh(i_n + r * h_n) + z * h
        return h


class Actor(nn.Module):
    def __init__(self, obs: int, heads: list[int], k: int, width: int):
        super().__init__()
        self.enc = Encoder(obs, sum(heads), k, width)
        self.head = nn.Linear(width, sum(heads))
        nn.init.orthogonal_(self.head.weight, 0.01)
        nn.init.zeros_(self.head.bias)

    def forward(self, x: torch.Tensor, unrolled: bool = False) -> torch.Tensor:
        return self.head(self.enc(x, unrolled))


class Net2(nn.Module):
    """Net's interface (actor, dists, value, act, evaluate, value_loss) over the v2 parts. [obs] is one tick's
    observation width; the input is History's view over [k] ticks."""

    arch = "v2"

    def __init__(self, obs: int, priv: int, heads: list[int], k: int, width: int = 128):
        super().__init__()
        self.heads, self.width = heads, width
        self.actor = Actor(obs, heads, k, width)
        self.critic_enc = Encoder(obs, sum(heads), k, width)
        self.critic_head = nn.Sequential(nn.Linear(width + priv, width), nn.LayerNorm(width), nn.ReLU(), nn.Linear(width, BINS))
        self.register_buffer("centers", torch.linspace(VMIN, VMAX, BINS))
        # self-prediction: the next latent from this one and the action (one-hot per head)
        self.predict = nn.Sequential(nn.Linear(width + sum(heads), width), nn.LayerNorm(width), nn.ReLU(), nn.Linear(width, width))
        self.off = [0] + list(torch.tensor(heads).cumsum(0)[:-1].tolist())

    def dists(self, x: torch.Tensor, mask: torch.Tensor) -> list[torch.distributions.Categorical]:
        logits = self.actor(x).masked_fill(mask == 0, -1e9)
        return [torch.distributions.Categorical(logits=l) for l in logits.split(self.heads, dim=-1)]

    def logits(self, x: torch.Tensor, mask: torch.Tensor) -> torch.Tensor:
        return self.actor(x).masked_fill(mask == 0, -1e9)

    def value_logits(self, x: torch.Tensor, priv: torch.Tensor) -> torch.Tensor:
        return self.critic_head(torch.cat([self.critic_enc(x), priv], -1))

    def value(self, x: torch.Tensor, priv: torch.Tensor) -> torch.Tensor:
        return (self.value_logits(x, priv).softmax(-1) * self.centers).sum(-1)

    def value_loss(self, x: torch.Tensor, priv: torch.Tensor, ret: torch.Tensor) -> torch.Tensor:
        return -(hl_gauss(ret, self.centers) * self.value_logits(x, priv).log_softmax(-1)).sum(-1).mean()

    @torch.no_grad()
    def act(self, x: torch.Tensor, mask: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        ds = self.dists(x, mask)
        a = torch.stack([d.sample() for d in ds], -1)
        return a, sum(d.log_prob(a[:, i]) for i, d in enumerate(ds))

    def evaluate(self, x: torch.Tensor, mask: torch.Tensor, a: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        ds = self.dists(x, mask)
        return sum(d.log_prob(a[:, i]) for i, d in enumerate(ds)), torch.stack([d.entropy() for d in ds], -1)

    def spr_loss(self, x: torch.Tensor, a: torch.Tensor, nxt: torch.Tensor) -> torch.Tensor:
        """1 - cos(predicted next latent, the encoder's next latent without its gradient)."""
        z = self.actor.enc(x)
        one = torch.zeros(len(a), sum(self.heads), device=x.device)
        one[torch.arange(len(a)).unsqueeze(1), a + torch.tensor(self.off, device=x.device)] = 1.0
        with torch.no_grad():
            target = self.actor.enc(nxt)
        return (1 - F.cosine_similarity(self.predict(torch.cat([z, one], -1)), target, dim=-1)).mean()


def hl_gauss(ret: torch.Tensor, centers: torch.Tensor) -> torch.Tensor:
    """Each return as a distribution over the bins: a Gaussian (0.75 of a bin wide) integrated over each bin."""
    w = float(centers[1] - centers[0])
    edges = torch.cat([centers - w / 2, centers[-1:] + w / 2])
    r = ret.clamp(VMIN, VMAX).unsqueeze(-1)
    cdf = torch.special.ndtr((edges - r) / (0.75 * w))
    p = cdf[..., 1:] - cdf[..., :-1]
    return p / p.sum(-1, keepdim=True)


@torch.no_grad()
def redo(net: nn.Module, x: torch.Tensor, tau: float = 0.025) -> float:
    """ReDo over every residual block in [net]: a hidden unit whose mean activation on [x] is under [tau] of its
    layer's mean gets fresh incoming weights and its outgoing weights zeroed. The share of units found dormant."""
    blocks = [m for m in net.modules() if isinstance(m, Block)]
    acts: dict[Block, torch.Tensor] = {}
    hooks = [b.act.register_forward_hook(lambda mod, i, o, b=b: acts.__setitem__(b, o.abs().mean(0))) for b in blocks]
    try:
        net.actor(x)
        if hasattr(net, "critic_enc"):
            net.critic_enc(x)
    finally:
        for h in hooks:
            h.remove()
    dormant = total = 0
    for b, a in acts.items():
        dead = a / (a.mean() + 1e-8) <= tau
        n = int(dead.sum())
        dormant, total = dormant + n, total + len(a)
        if n:
            fresh = nn.Linear(b.up.in_features, b.up.out_features).to(b.up.weight.device)
            b.up.weight[dead] = fresh.weight[dead]
            b.up.bias[dead] = 0.0
            b.down.weight[:, dead] = 0.0
    return dormant / max(1, total)


class RunningNorm(nn.Module):
    """Inputs moved to running zero mean and unit variance and held within +-clip (SB3's RunningMeanStd, as Naton1's
    agents normalise their observations). The statistics are buffers, so a saved net carries them; they move only when
    [update] is called (after each PPO update, from the rollout's rows), never while acting."""

    def __init__(self, n: int, clip: float = 5.0):
        super().__init__()
        self.clip = clip
        self.register_buffer("mean", torch.zeros(n))
        self.register_buffer("var", torch.ones(n))
        self.register_buffer("count", torch.tensor(1e-4))

    @torch.no_grad()
    def update(self, x: torch.Tensor) -> None:
        x = x.reshape(-1, self.mean.shape[0]).float()
        n, mean, var = x.shape[0], x.mean(0), x.var(0, unbiased=False)
        delta, total = mean - self.mean, self.count + n
        m2 = self.var * self.count + var * n + delta.square() * self.count * n / total
        self.mean.add_(delta * n / total)
        self.var.copy_(m2 / total)
        self.count.fill_(float(total))

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return ((x - self.mean) / torch.sqrt(self.var + 1e-8)).clamp(-self.clip, self.clip)


def mlp(n_in: int, width: int, layers: int, n_out: int, gain_out: float) -> nn.Sequential:
    """[layers] ReLU layers of [width], then a linear output; orthogonal weights (sqrt 2 inside, [gain_out] at the end)."""
    mods: list[nn.Module] = []
    n = n_in
    for _ in range(layers):
        mods += [nn.Linear(n, width), nn.ReLU()]
        n = width
    mods.append(nn.Linear(n, n_out))
    for m in mods:
        if isinstance(m, nn.Linear):
            nn.init.orthogonal_(m.weight, gain_out if m is mods[-1] else 2 ** 0.5)
            nn.init.zeros_(m.bias)
    return nn.Sequential(*mods)


def dependencies(contract: dict) -> list[list[int]]:
    """A space's head dependencies (the contract's actions.dependencies, Naton1's format: head -> option -> require_all
    or require_none of (head, option) pairs) as [head, option, all (1) or none (0), on head, on option] rows, by head
    index. A head may depend only on heads before it: they are sampled first."""
    names = [h["name"] for h in contract["actions"]["heads"]]
    out = []
    for head, opts in contract["actions"].get("dependencies", {}).items():
        for opt, req in opts.items():
            for kind, pairs in req.items():
                for on, on_opt in pairs:
                    i, j = names.index(head), names.index(on)
                    if j >= i:
                        raise ValueError(f"{head} depends on {on}, a head after it")
                    out.append([i, int(opt), int(kind == "require_all"), j, int(on_opt)])
    return sorted(out)


class MacroActor(nn.Module):
    """Naton1's actor: the input normalised, a 512x2 ReLU trunk, and a 128x2 ReLU MLP a head, each head reading the
    trunk and the earlier heads' choices one-hot (autoregressive). A head's open options are its mask and what its
    dependencies allow given the earlier choices; a head left with none open takes its option 0."""

    def __init__(self, n_in: int, heads: list[int], deps: list[list[int]], width: int = 512, head_width: int = 128):
        super().__init__()
        self.sizes, self.deps = heads, deps
        self.norm = RunningNorm(n_in)
        self.trunk = mlp(n_in, width, 1, width, 2 ** 0.5)  # two layers: a ReLU follows the second in forward
        self.heads = nn.ModuleList(mlp(width + sum(heads[:i]), head_width, 2, n, 0.01) for i, n in enumerate(heads))

    def allowed(self, i: int, chosen: list[torch.Tensor], n: int, device: torch.device) -> torch.Tensor:
        """Head [i]'s options the earlier choices allow (rows x options, bool)."""
        ok = torch.ones(n, self.sizes[i], dtype=torch.bool, device=device)
        for head, opt, all_, on, on_opt in self.deps:
            if head == i:
                hit = chosen[on] == on_opt
                ok[:, opt] &= hit if all_ else ~hit
        return ok

    def forward(self, x: torch.Tensor, mask: torch.Tensor, actions: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
        """Each head in order, sampled (or [actions]' option taken): the actions, their summed log probability and each
        head's entropy."""
        h = torch.relu(self.trunk(self.norm(x)))
        masks = mask.split(self.sizes, -1)
        chosen: list[torch.Tensor] = []
        ones: list[torch.Tensor] = []
        ents: list[torch.Tensor] = []
        logp = torch.zeros(len(x), device=x.device)
        for i, head in enumerate(self.heads):
            ok = (masks[i] != 0) & self.allowed(i, chosen, len(x), x.device)
            ok[:, 0] |= ~ok.any(-1)
            d = torch.distributions.Categorical(logits=head(torch.cat([h, *ones], -1)).masked_fill(~ok, -1e9))
            a = d.sample() if actions is None else actions[:, i]
            chosen.append(a)
            ones.append(F.one_hot(a, self.sizes[i]).float())
            logp = logp + d.log_prob(a)
            ents.append(d.entropy())
        return torch.stack(chosen, -1), logp, torch.stack(ents, -1)


class NetMacro(nn.Module):
    """The macro space's net (stage 6, after Naton1's): MacroActor, and a 512x2 ReLU critic over the normalised
    observation and privileged block with a scalar value. Net's interface for the trainer and the arena (act, evaluate,
    value, value_loss), and [observe] for the normalisers. Widened only by appending (duel.widen_macro)."""

    arch = "macro"

    def __init__(self, obs: int, priv: int, heads: list[int], deps: list[list[int]], width: int = 512):
        super().__init__()
        self.heads, self.width = heads, width
        self.actor = MacroActor(obs, heads, deps, width)
        self.critic_norm = RunningNorm(obs + priv)
        self.critic = mlp(obs + priv, width, 2, 1, 1.0)

    @torch.no_grad()
    def act(self, x: torch.Tensor, mask: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        a, logp, _ = self.actor(x, mask)
        return a, logp

    def evaluate(self, x: torch.Tensor, mask: torch.Tensor, a: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        _, logp, ents = self.actor(x, mask, a)
        return logp, ents

    def value(self, x: torch.Tensor, priv: torch.Tensor) -> torch.Tensor:
        return self.critic(self.critic_norm(torch.cat([x, priv], -1))).squeeze(-1)

    def value_loss(self, x: torch.Tensor, priv: torch.Tensor, ret: torch.Tensor) -> torch.Tensor:
        return 0.5 * (self.value(x, priv) - ret).pow(2).mean()

    def observe(self, x: torch.Tensor, priv: torch.Tensor) -> None:
        """The normalisers take in a rollout's rows."""
        self.actor.norm.update(x)
        self.critic_norm.update(torch.cat([x, priv], -1))
