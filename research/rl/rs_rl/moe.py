"""The entity policy: a transformer over the entity space's tokens (rs_rl.entity) whose trunk can
be swapped, and the union heads sampled in order with a pointer for the target.

- Tokens: each type's features normalised (running statistics, as the macro net's input) and projected to the model's
  width, plus a learnt embedding for each position (self, actor slots, item kinds, area, pending, and a summary token
  last). An absent token (a dead bodyguard, a supply the kit lacks) is masked out of attention and routing.
- Trunks: `moe`, pre-norm transformer layers whose FFN is a sparse mixture of experts (a router picks the top k of E
  experts a token, the outputs mixed by the renormalised gates, and the Switch load-balancing loss); `dense`, the same
  layers with one FFN as wide as k experts, so the active parameters match; `lm`, a pretrained causal language model
  (local weights only) fed the tokens as input embeddings through a projection, its layers frozen with low-rank
  adapters (LoRA) on the attention and MLP projections, its last hidden states projected back. The summary token is
  last, so a causal trunk's summary sees every token.
- Heads: attack, target, overhead, boost, potion, food, move, farcast in order, each reading the summary and the
  earlier choices one-hot, under the space's dependencies (the macro net's rule: a head left with no open option
  takes its option 0). The target is a pointer: the summary's query against each actor token's key, beside a learnt
  "none" logit.
- Critic: a small dense transformer of its own over the same tokens, its summary with the privileged block to a value.
"""
from __future__ import annotations

import math

import numpy as np
import torch
from torch import nn
from torch.nn import functional as F

from .entity import ACTORS, DEPS, ITEM_KINDS, NAMES, SIZES, STAY_ATTACKS, STAYS, TOKENS, WALKS, staying
from .nets import RunningNorm, mlp

T = len(TOKENS) + 1  # the tokens and the summary


def split_widths(widths: dict[str, int]) -> list[tuple[str, int]]:
    """The flat row's parts (Batch.flat's order): each token type's features, then which tokens are present."""
    return [("self", widths["self"]), ("actor", ACTORS * widths["actor"]), ("item", len(ITEM_KINDS) * widths["item"]),
            ("area", widths["area"]), ("pending", widths["pending"]), ("present", len(TOKENS))]


def flat_width(widths: dict[str, int]) -> int:
    return sum(w for _, w in split_widths(widths))


class Embed(nn.Module):
    """A flat row to (B, T, d) tokens and their (B, T) presence (the summary always present)."""

    def __init__(self, widths: dict[str, int], d: int):
        super().__init__()
        self.widths, self.parts = widths, split_widths(widths)
        self.norm = nn.ModuleDict({k: RunningNorm(widths[k]) for k in ("self", "actor", "item", "area", "pending")})
        self.proj = nn.ModuleDict({k: nn.Linear(widths[k], d) for k in ("self", "actor", "item", "area", "pending")})
        self.pos = nn.Parameter(torch.randn(T, d) * 0.02)

    def pieces(self, x: torch.Tensor) -> dict[str, torch.Tensor]:
        out, at = {}, 0
        for k, w in self.parts:
            out[k] = x[:, at:at + w]
            at += w
        b = len(x)
        out["actor"] = out["actor"].reshape(b, ACTORS, self.widths["actor"])
        out["item"] = out["item"].reshape(b, len(ITEM_KINDS), self.widths["item"])
        return out

    def forward(self, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        p = self.pieces(x)
        e = lambda k: self.proj[k](self.norm[k](p[k]))  # noqa: E731
        b = len(x)
        tok = torch.cat([e("self")[:, None], e("actor"), e("item"), e("area")[:, None], e("pending")[:, None],
                         x.new_zeros(b, 1, self.pos.shape[1])], 1) + self.pos
        present = torch.cat([p["present"] > 0.5, torch.ones(b, 1, dtype=torch.bool, device=x.device)], 1)
        return tok, present

    @torch.no_grad()
    def observe(self, x: torch.Tensor) -> None:
        p = self.pieces(x)
        for k in self.norm:
            v = p[k]
            if k in ("actor", "item"):  # only the tokens that exist
                pres = p["present"][:, 1:1 + ACTORS] if k == "actor" else p["present"][:, 1 + ACTORS:1 + ACTORS + len(ITEM_KINDS)]
                v = v[pres > 0.5]
            if len(v):
                self.norm[k].update(v)


class Experts(nn.Module):
    """A sparse mixture of [experts] GELU FFNs of [hidden], [k] a token. forward returns the output and the Switch
    load-balancing loss (experts x sum of each expert's share of assignments x its mean gate), and keeps each token's
    top choice in [last] for the routing analysis."""

    def __init__(self, d: int, hidden: int, experts: int, k: int):
        super().__init__()
        self.e, self.k = experts, k
        self.router = nn.Linear(d, experts, bias=False)
        nn.init.normal_(self.router.weight, std=0.01)
        self.w1 = nn.Parameter(torch.randn(experts, d, hidden) * math.sqrt(2.0 / d))
        self.b1 = nn.Parameter(torch.zeros(experts, hidden))
        self.w2 = nn.Parameter(torch.randn(experts, hidden, d) * math.sqrt(1.0 / hidden) * 0.5)
        self.b2 = nn.Parameter(torch.zeros(experts, d))
        self.last: torch.Tensor | None = None

    def forward(self, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        probs = self.router(x).float().softmax(-1)
        top, idx = probs.topk(self.k, -1)
        gates = (top / top.sum(-1, keepdim=True)).to(x.dtype)
        out = torch.zeros_like(x)
        for e in range(self.e):
            row, slot = (idx == e).nonzero(as_tuple=True)
            if len(row):
                h = F.gelu(x[row] @ self.w1[e] + self.b1[e]) @ self.w2[e] + self.b2[e]
                out.index_add_(0, row, h * gates[row, slot, None])
        share = F.one_hot(idx, self.e).sum(1).float().mean(0) / self.k
        self.last = idx[:, 0].detach()
        return out, self.e * (share * probs.mean(0)).sum()


class Dense(nn.Module):
    def __init__(self, d: int, hidden: int):
        super().__init__()
        self.up, self.down = nn.Linear(d, hidden), nn.Linear(hidden, d)

    def forward(self, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        return self.down(F.gelu(self.up(x))), x.new_zeros(())


class Layer(nn.Module):
    """Pre-norm self-attention over the present tokens, then the FFN (dense or experts) on the present tokens only."""

    def __init__(self, d: int, heads: int, ffn: nn.Module):
        super().__init__()
        self.n1, self.n2 = nn.LayerNorm(d), nn.LayerNorm(d)
        self.attn = nn.MultiheadAttention(d, heads, batch_first=True)
        self.ffn = ffn

    def forward(self, x: torch.Tensor, present: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        h = self.n1(x)
        x = x + self.attn(h, h, h, key_padding_mask=~present, need_weights=False)[0]
        if isinstance(self.ffn, Dense):  # every token through it: a present token's output is the same, no indexing
            return x + self.ffn(self.n2(x))[0], x.new_zeros(())
        h = self.n2(x)[present]
        f, aux = self.ffn(h)
        out = x.clone()
        out[present] = x[present] + f
        return out, aux


class Encoder(nn.Module):
    """[layers] Layers; ffn 'moe' (E experts of [hidden], top k) or 'dense' (one FFN of k x [hidden])."""

    def __init__(self, d: int, layers: int, heads: int, ffn: str, hidden: int, experts: int = 8, k: int = 2):
        super().__init__()
        make = (lambda: Experts(d, hidden, experts, k)) if ffn == "moe" else (lambda: Dense(d, hidden * k))
        self.layers = nn.ModuleList(Layer(d, heads, make()) for _ in range(layers))
        self.norm = nn.LayerNorm(d)

    def forward(self, tok: torch.Tensor, present: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        aux = tok.new_zeros(())
        for layer in self.layers:
            tok, a = layer(tok, present)
            aux = aux + a
        return self.norm(tok), aux / len(self.layers)

    def routes(self, present: torch.Tensor) -> list[torch.Tensor] | None:
        """Each layer's top expert for each token of the last forward, (B, T) with -1 for an absent token; None when
        the FFNs are dense."""
        if not isinstance(self.layers[0].ffn, Experts):
            return None
        out = []
        for layer in self.layers:
            r = torch.full(present.shape, -1, dtype=torch.long, device=present.device)
            r[present] = layer.ffn.last
            out.append(r)
        return out


class LoRA(nn.Module):
    """A frozen linear layer plus a trained low-rank update (B A x, B starting at zero)."""

    def __init__(self, base: nn.Linear, rank: int, alpha: float):
        super().__init__()
        self.base, self.scale = base, alpha / rank
        self.a = nn.Parameter(torch.randn(rank, base.in_features, dtype=torch.float32) / math.sqrt(base.in_features))
        self.b = nn.Parameter(torch.zeros(base.out_features, rank, dtype=torch.float32))

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        return self.base(x) + F.linear(F.linear(x, self.a.to(x.dtype)), self.b.to(x.dtype)) * self.scale


class LMTrunk(nn.Module):
    """A pretrained causal language model as the trunk: the tokens projected into its embedding space, its layers
    frozen with LoRA on q, k, v, o, gate, up and down projections, its last hidden states projected back to [d]. The
    same model, adapters on, answers in language through its own head (speak)."""

    def __init__(self, path: str, d: int, rank: int = 16, alpha: float = 32.0, dtype: torch.dtype = torch.bfloat16):
        super().__init__()
        from transformers import AutoModelForCausalLM, AutoTokenizer  # the `llm` group: only this arm needs it
        self.lm = AutoModelForCausalLM.from_pretrained(path, torch_dtype=dtype)
        self.tok = AutoTokenizer.from_pretrained(path)
        self.lm.requires_grad_(False)
        names = ("q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj")
        for mod in list(self.lm.model.layers.modules()):
            for n in names:
                child = getattr(mod, n, None)
                if isinstance(child, nn.Linear):
                    setattr(mod, n, LoRA(child, rank, alpha))
        self.lm.gradient_checkpointing_enable(gradient_checkpointing_kwargs={"use_reentrant": False})
        self.lm.config.use_cache = False
        h = self.lm.config.hidden_size
        self.inp, self.out = nn.Linear(d, h), nn.Linear(h, d)
        self.dtype = dtype

    def forward(self, tok: torch.Tensor, present: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        e = self.inp(tok).to(self.dtype)
        hs = self.lm.model(inputs_embeds=e, attention_mask=present.long()).last_hidden_state
        return self.out(hs.float()), tok.new_zeros(())

    def routes(self, present: torch.Tensor) -> None:
        return None

    @torch.no_grad()
    def speak(self, prompt: str, max_new_tokens: int = 200) -> str:
        """The language path: a chat turn answered by the same weights (adapters on), greedy."""
        text = self.tok.apply_chat_template([{"role": "user", "content": prompt}], tokenize=False, add_generation_prompt=True, enable_thinking=False)
        ids = self.tok(text, return_tensors="pt").to(self.lm.device)
        out = self.lm.generate(**ids, max_new_tokens=max_new_tokens, do_sample=False)
        return self.tok.decode(out[0, ids["input_ids"].shape[1]:], skip_special_tokens=True)


class Heads(nn.Module):
    """The union heads in order: an MLP a head over the summary and the earlier choices one-hot; the target head a
    pointer over the actor tokens (each [key] wide; default the summary's width) beside a "none" logit."""

    def __init__(self, d: int, width: int = 128, key: int | None = None):
        super().__init__()
        self.sizes, self.deps = SIZES, DEPS
        self.mlps = nn.ModuleList(mlp(d + sum(SIZES[:i]), width, 2, n, 0.01) if i != 1 else nn.Identity() for i, n in enumerate(SIZES))
        self.q = nn.Linear(d + SIZES[0], width)
        self.kp = nn.Linear(key or d, width)
        self.none = mlp(d + SIZES[0], width, 1, 1, 0.01)

        self.offsets = [sum(SIZES[:i]) for i in range(len(SIZES))]
        self.by_head = {i: [(opt, all_, on, on_opt) for head, opt, all_, on, on_opt in DEPS if head == i] for i in range(len(SIZES))}
        self.register_buffer("stays", torch.from_numpy(STAYS), persistent=False)  # no checkpoint holds these two
        self.register_buffer("stay_attacks", torch.from_numpy(STAY_ATTACKS), persistent=False)

    def allowed(self, i: int, chosen: list[torch.Tensor], n: int, device: torch.device) -> torch.Tensor:
        ok = [torch.ones(n, dtype=torch.bool, device=device)] * self.sizes[i]  # a column an option, none written in place (torch.func.vmap)
        for opt, all_, on, on_opt in self.by_head[i]:
            hit = chosen[on] == on_opt
            ok[opt] = ok[opt] & (hit if all_ else ~hit)
        return torch.stack(ok, -1)

    def forward(self, summary: torch.Tensor, actors: torch.Tensor, mask: torch.Tensor, actions: torch.Tensor | None = None,
                sample: bool = True, kinds: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
        """Each head sampled in order (or [actions]' option taken; with sample False the most likely): the actions,
        their summed log probability and each head's entropy. With [kinds] (each row's STAY_KIND) a row whose act stays
        (entity.STAYS) leaves its walk heads out of both: they are sent as none (Source.settle), so they chose nothing. A head's first layer is split, as the same weights: its
        summary part for every head in one matmul, its earlier choices' one-hot part a sum of gathered weight columns
        (the kernels a step launches, not the arithmetic, were the acting's cost)."""
        n, dev, d = len(summary), summary.device, summary.shape[1]
        masks = mask.split(self.sizes, -1)
        firsts = [i for i in range(len(self.sizes)) if i != 1]
        w1 = [self.mlps[i][0].weight for i in firsts]
        width = w1[0].shape[0]
        pre = F.linear(summary, torch.cat([w[:, :d] for w in w1]), torch.cat([self.mlps[i][0].bias for i in firsts])).split(width, -1)
        pre = dict(zip(firsts, pre))
        chosen: list[torch.Tensor] = []
        cols: list[torch.Tensor] = []  # each choice's column in the one-hot block
        ents: list[torch.Tensor] = []
        lps: list[torch.Tensor] = []
        for i in range(len(self.sizes)):
            ok = masks[i] != 0
            if self.by_head[i]:
                ok = ok & self.allowed(i, chosen, n, dev)
            ok[:, 0] |= ~ok.any(-1)
            if i == 1:
                inp = torch.cat([summary, F.one_hot(chosen[0], self.sizes[0]).to(summary.dtype)], -1)
                q = self.q(inp)
                logits = torch.cat([self.none(inp), torch.einsum("bw,baw->ba", q, self.kp(actors)) / math.sqrt(q.shape[-1])], -1)
            else:
                h = pre[i]
                if cols:  # the one-hot inputs' weights: column d + offset + choice of each earlier head
                    h = h + F.embedding(torch.stack(cols, -1), self.mlps[i][0].weight[:, d:].t()).sum(1)
                m = self.mlps[i]
                logits = m[4](m[3](m[2](m[1](h))))
            lp = logits.float().masked_fill(~ok, -1e9).log_softmax(-1)
            if actions is not None:
                a = actions[:, i]
            elif sample:  # Gumbel-max: argmax of log p - log E, E ~ Exp(1)
                a = (lp - torch.empty_like(lp).exponential_().log()).argmax(-1)
            else:
                a = lp.argmax(-1)
            chosen.append(a)
            cols.append(a + self.offsets[i])
            lps.append(lp.gather(-1, a[:, None]).squeeze(-1))
            ents.append(-(lp.exp() * lp).sum(-1))
        if kinds is not None:
            stay = staying(self.stays, self.stay_attacks, kinds, torch.stack(chosen, -1))
            for i in WALKS:
                lps[i], ents[i] = lps[i].masked_fill(stay, 0.0), ents[i].masked_fill(stay, 0.0)
        return torch.stack(chosen, -1), torch.stack(lps, -1).sum(-1), torch.stack(ents, -1)


class Hold:
    """Each row's walk to a goto target held while it goes on: from the tick after a learned policy sends one (union goto
    above none, no step), its walk is shut (the source's go head none alone, so the walk heads drop out of the log
    probability and entropy and the walk under way goes on) until the seat stops moving once its delay [d] has passed,
    takes damage, starts over, or its act stays (entity.STAYS), so a walk is not turned round tick by tick. Its rows are
    the caller's own ids ([at]); a learned policy's composition only, as Source.settle."""
    GRACE = 2  # ticks past the delay before a seat that has not moved counts as arrived

    def __init__(self, n: int, device: torch.device | str = "cpu"):
        self.target = torch.zeros(n, dtype=torch.long, device=device)
        self.since = torch.zeros(n, dtype=torch.long, device=device)
        self.xy = torch.zeros((n, 2), device=device)
        self.hp = torch.zeros(n, device=device)

    def on(self, at: torch.Tensor, xy: torch.Tensor, hp: torch.Tensor, d: torch.Tensor, fresh: torch.Tensor) -> torch.Tensor:
        """Whether each of rows [at] holds its walk this tick, by its position [xy] and hitpoints [hp] now."""
        moved = (xy != self.xy[at]).any(-1)
        on = (self.target[at] > 0) & ~fresh & (hp >= self.hp[at]) & (moved | (self.since[at] <= d + self.GRACE))
        self.xy[at], self.hp[at] = xy.float(), hp.float()
        return on

    def after(self, at: torch.Tensor, on: torch.Tensor, sent: torch.Tensor, stay: torch.Tensor) -> torch.Tensor:
        """Rows [at]'s holds after this tick's [sent] union actions (settled), whose act stays where [stay]: whether each
        sent a new walk to a target other than the one it held before (the behaviour log's walk switch)."""
        go, step = sent[:, NAMES.index("goto")], sent[:, NAMES.index("step")]
        keep, new = on & ~stay, (go > 0) & (step == 0)
        switch = new & (self.target[at] > 0) & (go != self.target[at])
        self.target[at] = torch.where(keep, self.target[at], torch.where(new, go, 0))
        self.since[at] = torch.where(keep, self.since[at] + 1, 0)
        return switch


class EntityNet(nn.Module):
    """The entity policy: Embed, a trunk (moe, dense or lm), Heads; and a critic of its own (a 2-layer dense encoder).
    The trainer's interface: act, evaluate, value, value_loss, observe, and logp_of for distillation."""

    arch = "entity"

    def __init__(self, widths: dict[str, int], priv: int, trunk: str = "moe", d: int = 128, layers: int = 3, heads: int = 4,
                 hidden: int = 256, experts: int = 8, k: int = 2, lm_path: str | None = None, lora_rank: int = 16,
                 actors: int = ACTORS, sizes: list[int] | None = None):
        super().__init__()
        if actors != ACTORS or (sizes is not None and list(sizes) != SIZES):
            raise ValueError(f"a net for {actors} actors and heads {sizes}: widen its state first (moe.widen)")
        self.config = dict(widths=widths, priv=priv, trunk=trunk, d=d, layers=layers, heads=heads, hidden=hidden, experts=experts, k=k,
                           lm_path=lm_path, lora_rank=lora_rank, actors=ACTORS, sizes=list(SIZES))
        self.embed = Embed(widths, d)
        self.trunk = LMTrunk(lm_path, d, lora_rank) if trunk == "lm" else Encoder(d, layers, heads, trunk, hidden, experts, k)
        self.heads = Heads(d)
        self.critic_embed = Embed(widths, d)
        self.critic_trunk = Encoder(d, 2, heads, "dense", hidden, k=1)
        self.critic = mlp(d + priv, 256, 2, 1, 1.0)
        self.critic_norm = RunningNorm(priv)
        self.aux = torch.zeros(())
        self.present: torch.Tensor | None = None

    def features(self, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        """The trunk's summary and actor tokens (the trunk's load-balancing loss in [aux])."""
        tok, present = self.embed(x)
        h, self.aux = self.trunk(tok, present)
        self.present = present
        return h[:, -1], h[:, 1:1 + ACTORS]

    @torch.no_grad()
    def act(self, x: torch.Tensor, mask: torch.Tensor, sample: bool = True) -> tuple[torch.Tensor, torch.Tensor]:
        s, a = self.features(x)
        acts, logp, _ = self.heads(s, a, mask, sample=sample)
        return acts, logp

    def evaluate(self, x: torch.Tensor, mask: torch.Tensor, a: torch.Tensor, extra: list[torch.Tensor] = ()) -> tuple[torch.Tensor, torch.Tensor, list[torch.Tensor]]:
        """The log probability and per-head entropy of [a], and the log probability of each of [extra] (the teacher's
        draws, for distillation) from the same trunk pass."""
        s, ac = self.features(x)
        _, logp, ents = self.heads(s, ac, mask, a)
        return logp, ents, [self.heads(s, ac, mask, e)[1] for e in extra]

    def value(self, x: torch.Tensor, priv: torch.Tensor) -> torch.Tensor:
        tok, present = self.critic_embed(x)
        h, _ = self.critic_trunk(tok, present)
        return self.critic(torch.cat([h[:, -1], self.critic_norm(priv)], -1)).squeeze(-1)

    def value_loss(self, x: torch.Tensor, priv: torch.Tensor, ret: torch.Tensor) -> torch.Tensor:
        return 0.5 * (self.value(x, priv) - ret).pow(2).mean()

    def observe(self, x: torch.Tensor, priv: torch.Tensor) -> None:
        """The normalisers take in a rollout's rows."""
        self.embed.observe(x)
        self.critic_embed.observe(x)
        self.critic_norm.update(priv)

    def routes(self) -> list[torch.Tensor] | None:
        return self.trunk.routes(self.present)

    def active_params(self) -> dict[str, int]:
        """The actor's parameters, all and active a token (an MoE layer counts k of its experts); the LM trunk's frozen
        weights and its adapters apart."""
        total = sum(p.numel() for n, p in self.named_parameters() if not n.startswith("critic"))
        trained = sum(p.numel() for n, p in self.named_parameters() if not n.startswith("critic") and p.requires_grad)
        active = total
        for m in self.trunk.modules():
            if isinstance(m, Experts):
                per = (m.w1.numel() + m.b1.numel() + m.w2.numel() + m.b2.numel()) // m.e
                active -= per * (m.e - m.k)
        return {"total": total, "trained": trained, "active": active}


def build(cfg: dict) -> nn.Module:
    """The net a config names: the ego-centric network (rs_rl.ego; `net: ego`) or the token network here."""
    if cfg.get("net") == "ego":
        from .ego import EgoNet  # it takes this module's Heads
        return EgoNet(**cfg)
    return EntityNet(**cfg)


LEGACY_SIZES = [10, 6, 6, 3, 9, 4, 8, 7, 7, 4]  # the heads before the seat's leave and pvm_survival's step, five actors


def layout_of(cfg: dict) -> tuple[int, list[int]]:
    """A net config's actor tokens and head sizes: as saved, or for a net saved before they were (five actors, the heads
    its pending token's width holds)."""
    if "sizes" in cfg:
        return int(cfg["actors"]), list(cfg["sizes"])
    from .entity import CAP
    a = (cfg["widths"]["pending"] - CAP - 1) // CAP
    n = next(i for i in range(len(LEGACY_SIZES) + 1) if sum(LEGACY_SIZES[:i]) == a)
    return 5, LEGACY_SIZES[:n]


def current(cfg: dict) -> bool:
    """Whether a net config is for the entity space's layout as it is now (else widen its state first)."""
    return layout_of(cfg) == (ACTORS, SIZES)


def widen(sd: dict, old: dict, new: dict) -> dict:
    """A state dict of a net with config [old] as one for config [new], the entity space having grown by appending:
    columns after a token type's old ones (boss_trip's familiar, the seat hour's hour, bank and risk, pvm_survival's),
    actor tokens after the old slots (five to eight), heads after the old heads (familiar, inventory, leave, step), a
    privileged block after the old ones. A new column's input weights are zero (its normaliser fresh); a new actor
    token's position embedding starts as the last old slot's; the pending token's one-hot slots and the later heads'
    inputs (the earlier choices one-hot) move to the wider head layout; the new heads' layers are not in [sd] and keep
    their initialisation. Nothing it played changes until the new inputs move."""
    from .entity import CAP
    (a_old, s_old), (a_new, s_new) = layout_of(old), layout_of(new)
    same = all(s_new[i] >= s_old[i] for i in range(len(s_old)) if i != 1)  # a head's options appended (R30 (d)'s attack options)
    if a_new < a_old or len(s_new) < len(s_old) or not same or s_old[1] != 1 + a_old or s_new[1] != 1 + a_new:
        raise ValueError(f"not an appended layout: {a_old} actors {s_old} -> {a_new} {s_new}")
    wo, wn = old["widths"], new["widths"]
    off_new = np.concatenate([[0], np.cumsum(s_new)])
    opt = np.concatenate([off_new[h] + np.arange(n) for h, n in enumerate(s_old)])  # an old one-hot option's new place
    cols = {k: np.arange(wo[k]) for k in ("self", "actor", "area", "item")}
    cols["pending"] = np.concatenate([np.arange(CAP + 1)] + [CAP + 1 + s * sum(s_new) + opt for s in range(CAP)])
    rest = len(TOKENS) - 1 - ACTORS  # the item tokens, area and pending, the same in both
    t_new = 1 + a_new + rest + 1  # and the summary last
    rows = np.r_[0, 1 + np.arange(a_old), 1 + a_new + np.arange(rest + 1)]  # an old position's new row
    d = int(old["d"])
    out = dict(sd)

    def put(t: torch.Tensor, idx: np.ndarray, n: int, fill: float = 0.0) -> torch.Tensor:
        w = t.new_full((*t.shape[:-1], n), fill)
        w[..., torch.as_tensor(idx)] = t
        return w
    for key, t in sd.items():
        part = next((k for k in cols if f".norm.{k}." in key or f".proj.{k}." in key), None)
        if part is not None:
            if wo[part] != wn[part] and t.dim() and t.shape[-1] == wo[part]:  # not a normaliser's count
                out[key] = put(t, cols[part], wn[part], 1.0 if key.endswith(".var") else 0.0)
        elif key.endswith("embed.pos") and t.shape[0] != t_new:
            p = t.new_zeros(t_new, t.shape[1])
            p[torch.as_tensor(rows)] = t
            p[1 + a_old:1 + a_new] = t[a_old]  # the new slots start as the last old one
            out[key] = p
        elif key.startswith("heads.mlps.") and key.endswith(".0.weight") and int(key.split(".")[2]) >= 2 and s_new != s_old:
            i = int(key.split(".")[2])
            out[key] = put(t, np.r_[np.arange(d), d + opt[:sum(s_old[:i])]], d + int(off_new[i]))
        elif key.startswith("heads.mlps.") and (key.endswith(".4.weight") or key.endswith(".4.bias")) and s_new[int(key.split(".")[2])] != s_old[int(key.split(".")[2])]:
            i = int(key.split(".")[2])  # a head with options appended: their rows zero (a source's masks shut them where it lacks them)
            w = t.new_zeros((s_new[i], *t.shape[1:]))
            w[:s_old[i]] = t
            out[key] = w
        elif key in ("heads.q.weight", "heads.none.0.weight") and s_new[0] != s_old[0]:
            out[key] = put(t, np.r_[np.arange(d), d + np.arange(s_old[0])], d + s_new[0])
        elif key == "critic.0.weight" and t.shape[1] != d + new["priv"]:
            out[key] = put(t, np.arange(t.shape[1]), d + new["priv"])
        elif key in ("critic_norm.mean", "critic_norm.var") and t.shape[0] != new["priv"]:
            out[key] = put(t, np.arange(t.shape[0]), new["priv"], 1.0 if key.endswith(".var") else 0.0)
    return out
