"""The ego-centric entity network (R16): the network the fast path trains, on the entity space's flat rows
(rs_rl.entity; the same rows, masks, heads and checkpoints as the token network of rs_rl.moe, which stays as the
research track's contrast arm).

The token network's heads read one pooled summary, in which the fighter's own state is half lost (own hitpoints
decodable at 0.86-0.90 in its token, 0.43-0.48 in the summary: the skill-gap study). Here the fighter is not a token
among others:

- its own state (the self columns, each item kind's amount and whether it is carried, the area, the choices on their
  way) goes through a 2-layer MLP to one vector that every head reads;
- every other entity (the duel's opponent, a boss and its bodyguards, the Fight Cave's monsters: the actor slots) goes
  through one shared 2-layer encoder; a slot with nobody in it is masked, so a fight has as many as it has;
- one cross-attention, the fighter's vector the query over the entities' embeddings, is what the fighter takes of them;
- the heads are moe.Heads on [the fighter's vector, what it attended to], in order and under the masks, the target a
  pointer over the entities' embeddings;
- the critic is a head on the same torso beside the privileged block (`critic="own"`: a small MLP of its own over the
  normalised inputs, the entities pooled); `value="hl"`: the return as classes (nets.hl_gauss) in place of a number.

Known limits, each with a known add-on: relations among the other entities (an attention layer among them), one summary
for many entities (several queries), no memory.

`slots` names the actor slots a caller's rows can hold (fast.Wire.actors: a duel has one), so the others are not run;
without it every slot is. The interface is the token network's (act, evaluate, value, value_loss, observe, config), so
unified's trainer, the leagues' loaders (moe.build on a checkpoint's config) and the own-versions pool take it as it is.
"""
from __future__ import annotations

import math

import numpy as np
import torch
from torch import nn

from .entity import ACTORS, ITEM_KINDS, SIZES, actors_of
from .moe import Heads, split_widths
from .nets import BINS, VMAX, VMIN, RunningNorm, hl_gauss, mlp

ENT, ATT = 128, 4  # an entity's embedding; the cross-attention's heads
Parts = tuple[torch.Tensor, torch.Tensor, torch.Tensor]


class EgoNet(nn.Module):
    arch = "entity"  # its checkpoints are entity checkpoints: the loaders build the net its config names

    def __init__(self, widths: dict[str, int], priv: int, width: int = 256, critic: str = "torso", value: str = "mse", span: float = 6.0,
                 actors: int = ACTORS, sizes: list[int] | None = None, net: str = "ego", names: dict | None = None, view: int | None = None):
        super().__init__()
        if actors != ACTORS or (sizes is not None and list(sizes) != SIZES):
            raise ValueError(f"an ego net for {actors} actors and heads {sizes}: this entity layout has {ACTORS} and {SIZES}")
        if critic not in ("torso", "own") or value not in ("mse", "hl"):
            raise ValueError(f"critic {critic} (torso, own), value {value} (mse, hl)")
        self.config = dict(net="ego", widths=widths, priv=priv, width=width, critic=critic, value=value, span=span, actors=ACTORS, sizes=list(SIZES))
        if names is not None:  # its columns' and heads' names (Entity.names), so a later union widens it by name
            self.config["names"] = names
        if view is not None:  # the view it trains on (unified.VIEW); unnamed, view 1, which its policy puts its rows back in
            self.config["view"] = view
        self.widths, self.cuts = widths, {}
        self.own, self.hl, self.span = critic == "own", value == "hl", span  # span: the returns the classes cover, +-
        self.ego_in = widths["self"] + 2 * len(ITEM_KINDS) + widths["area"] + widths["pending"]
        self.norm_ego, self.norm_ent, self.norm_priv = RunningNorm(self.ego_in), RunningNorm(widths["actor"]), RunningNorm(priv)
        self.ego = nn.Sequential(nn.Linear(self.ego_in, width), nn.GELU(), nn.Linear(width, width), nn.GELU())
        self.ent = nn.Sequential(nn.Linear(widths["actor"], ENT), nn.GELU(), nn.Linear(ENT, ENT))
        self.q, self.k, self.v, self.o = nn.Linear(width, ENT), nn.Linear(ENT, ENT), nn.Linear(ENT, ENT), nn.Linear(ENT, ENT)
        d = width + ENT
        self.heads = Heads(d, key=ENT)
        out = BINS if self.hl else 1
        if self.own:
            self.critic_ent = nn.Sequential(nn.Linear(widths["actor"], ENT), nn.GELU())
            self.critic = mlp(self.ego_in + ENT + priv, width, 2, out, 1.0)
        else:
            self.critic = mlp(d + priv, 256, 2, out, 1.0)
        self.register_buffer("centers", torch.linspace(VMIN, VMAX, BINS))
        self.aux = torch.zeros(())  # the token network's load-balancing loss: none here

    @torch.no_grad()
    def wake(self) -> None:
        """The inputs that never moved in training (a column its view held at 0) start at weight 0 and unit scale, so the
        net plays as it did until they teach it something."""
        for norm, layer in ((self.norm_ego, self.ego[0]), (self.norm_ent, self.ent[0])):
            still = norm.var < 1e-7
            layer.weight[:, still] = 0.0
            norm.var[still] = 1.0

    def cut(self, width: int) -> tuple[int, dict[str, tuple[int, int]]]:
        """The actor tokens of a flat row [width] wide and where its parts are (entity.layout)."""
        if width not in self.cuts:
            n = actors_of(self.widths, width)
            at = np.cumsum([0] + [w for _, w in split_widths(self.widths, n)])
            self.cuts[width] = n, {k: (int(at[i]), int(at[i + 1])) for i, (k, _) in enumerate(split_widths(self.widths, n))}
        return self.cuts[width]

    def split(self, x: torch.Tensor, slots: torch.Tensor | None = None) -> Parts:
        """A flat row's parts: the fighter's own columns (self, each item kind's amount and whether it is carried, area,
        pending), the entities at [slots] (default every actor slot its rows hold), and which of those are there."""
        b = len(x)
        n, cut = self.cut(x.shape[1])
        part = lambda k: x[:, cut[k][0]:cut[k][1]]  # noqa: E731
        present = part("present") > 0.5
        carried = present[:, 1 + n:1 + n + len(ITEM_KINDS)].to(x.dtype)
        amount = part("item").reshape(b, len(ITEM_KINDS), -1)[:, :, -1] * carried
        ego = torch.cat([part("self"), amount, carried, part("area"), part("pending")], 1)
        ent, has = part("actor").reshape(b, n, -1), present[:, 1:1 + n]
        if slots is not None:
            ent, has = ent.index_select(1, slots), has.index_select(1, slots)
        return ego, ent, has

    def inputs(self, x: torch.Tensor, slots: torch.Tensor | None = None) -> Parts:
        """split's parts normalised, an absent entity's columns zero."""
        ego, ent, has = self.split(x, slots)
        return self.norm_ego(ego), self.norm_ent(ent) * has[:, :, None], has

    def torso(self, parts: Parts, slots: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor]:
        """What every head reads (the fighter's vector, then what it attends to among the entities: zero with none
        there), and each of the union's ACTORS slots' embedding for the pointer (zero for a slot that was not run or
        that the rows do not hold)."""
        ego, ent, has = parts
        b, n = ent.shape[:2]
        e, t = self.ego(ego), self.ent(ent)
        cut = lambda z: z.view(b, -1, ATT, ENT // ATT).transpose(1, 2)  # noqa: E731
        w = (cut(self.q(e)) @ cut(self.k(t)).transpose(-1, -2)) * (1.0 / math.sqrt(ENT // ATT))  # (B, ATT, 1, n)
        w = w.float().masked_fill(~has[:, None, None, :], -1e9).softmax(-1).to(t.dtype)
        att = self.o((w @ cut(self.v(t))).transpose(1, 2).reshape(b, ENT)) * has.any(1, keepdim=True)
        if slots is not None:  # each slot's place among the ones run; one past them (the zero row) for the rest
            at = slots.new_full((ACTORS,), n).scatter(0, slots, torch.arange(n, device=slots.device))
            t = torch.cat([t, t.new_zeros(b, 1, ENT)], 1).index_select(1, at)
        elif n < ACTORS:
            t = torch.cat([t, t.new_zeros(b, ACTORS - n, ENT)], 1)
        return torch.cat([e, att], 1), t

    def critic_out(self, s: torch.Tensor | None, parts: Parts, priv: torch.Tensor) -> torch.Tensor:
        """The critic's output (a number, or the classes' logits) from the torso, or (own) from the inputs themselves."""
        p = self.norm_priv(priv)
        if not self.own:
            return self.critic(torch.cat([s, p], 1))
        ego, ent, has = parts
        pooled = (self.critic_ent(ent) * has[:, :, None]).sum(1) / has.sum(1, keepdim=True).clamp(min=1)
        return self.critic(torch.cat([ego, pooled, p], 1))

    def scalar(self, out: torch.Tensor) -> torch.Tensor:
        if self.hl:
            return (out.float().softmax(-1) * self.centers).sum(-1) * (self.span / VMAX)
        return out.squeeze(-1).float()

    def loss_of(self, out: torch.Tensor, ret: torch.Tensor) -> torch.Tensor:
        """The value loss of a critic output: half the squared error, or (hl) the cross-entropy against the return
        spread over its neighbouring classes."""
        if self.hl:
            return -(hl_gauss(ret * (VMAX / self.span), self.centers) * out.float().log_softmax(-1)).sum(-1).mean()
        return 0.5 * (out.squeeze(-1).float() - ret).pow(2).mean()

    def both(self, x: torch.Tensor, mask: torch.Tensor, priv: torch.Tensor, actions: torch.Tensor | None = None, slots: torch.Tensor | None = None,
             ret: torch.Tensor | None = None, kinds: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]:
        """One pass for the policy and the critic: the heads' draw (or [actions]), its log probability, each head's
        entropy (a staying act's walk out of both, moe.Heads' [kinds]), and the value (with [ret]: the value loss against it)."""
        parts = self.inputs(x, slots)
        s, keys = self.torso(parts, slots)
        out = self.critic_out(s, parts, priv)
        return *self.heads(s, keys, mask, actions, kinds=kinds), self.scalar(out) if ret is None else self.loss_of(out, ret)

    def policy(self, x: torch.Tensor, mask: torch.Tensor, actions: torch.Tensor | None = None, slots: torch.Tensor | None = None,
               sample: bool = True, kinds: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
        return self.heads(*self.torso(self.inputs(x, slots), slots), mask, actions, sample, kinds)

    @torch.no_grad()
    def act(self, x: torch.Tensor, mask: torch.Tensor, sample: bool = True) -> tuple[torch.Tensor, torch.Tensor]:
        return self.policy(x, mask, sample=sample)[:2]

    def evaluate(self, x: torch.Tensor, mask: torch.Tensor, a: torch.Tensor, extra: list[torch.Tensor] = ()) -> tuple[torch.Tensor, torch.Tensor, list[torch.Tensor]]:
        s, keys = self.torso(self.inputs(x))
        _, logp, ents = self.heads(s, keys, mask, a)
        return logp, ents, [self.heads(s, keys, mask, e)[1] for e in extra]

    def value_out(self, x: torch.Tensor, priv: torch.Tensor, slots: torch.Tensor | None = None) -> torch.Tensor:
        parts = self.inputs(x, slots)
        return self.critic_out(None if self.own else self.torso(parts, slots)[0], parts, priv)

    def value(self, x: torch.Tensor, priv: torch.Tensor, slots: torch.Tensor | None = None) -> torch.Tensor:
        return self.scalar(self.value_out(x, priv, slots))

    def value_loss(self, x: torch.Tensor, priv: torch.Tensor, ret: torch.Tensor) -> torch.Tensor:
        return self.loss_of(self.value_out(x, priv), ret)

    @torch.no_grad()
    def observe(self, x: torch.Tensor, priv: torch.Tensor) -> None:
        """The normalisers take in a rollout's rows (the entities' only where there is one)."""
        ego, ent, has = self.split(x)
        self.norm_ego.update(ego)
        if bool(has.any()):
            self.norm_ent.update(ent[has])
        self.norm_priv.update(priv)

    def routes(self) -> None:
        return None

    def active_params(self) -> dict[str, int]:
        n = sum(p.numel() for p in self.parameters())
        return {"total": n, "trained": n, "active": n}


def input_names(names: dict) -> dict[str, list[str]]:
    """An ego net's inputs by name from its config's names (Entity.names): the fighter's own (self, each item kind's
    amount and whether it is carried, area, pending: the delay one-hot, then each pending slot's options), an entity's,
    and the privileged block's."""
    from .entity import CAP
    opts = [f"{h}:{o}" for h, os in names["heads"] for o in os]
    pend = [f"delay{k}" for k in range(CAP + 1)] + [f"{s}:{o}" for s in range(CAP) for o in opts]
    ego = ([f"self:{c}" for c in names["self"]] + [f"amount:{k}" for k in ITEM_KINDS] + [f"carried:{k}" for k in ITEM_KINDS]
           + [f"area:{c}" for c in names["area"]] + [f"pending:{c}" for c in pend])
    priv = [f"{k}:{i}" for k, _, w in sorted(names["priv"], key=lambda r: r[1]) for i in range(w)]
    return {"ego": ego, "ent": list(names["actor"]), "priv": priv}


GONE = -1 << 40  # widen: an input the new config lacks (stays negative under any offset added to it)


def widen(sd: dict, old: dict, new: dict) -> dict:
    """An ego checkpoint's state dict [sd] (config [old]) as one for config [new], each input column, head and option
    found by its name (the configs' `names`, Entity.names; a checkpoint saved without them is given the ones of the
    union it was trained on, rs_rl.unified.legacy_names): a new input's weights are zero and its normaliser fresh (mean
    0, variance 1), so the net ignores it; an input the new config no longer has (a column the game stopped showing) loses
    its weights, which changes nothing on a row where it was 0; a head's layers move to its new place and read the earlier heads' options by
    name; a new option's output row is zero (a source's masks shut it where the source lacks it); a new head's layers
    are not in [sd] and keep their initialisation (load with strict=False), and its masks shut it unless a run opens
    it. Every old head draws as it did."""
    on, nw = old["names"], new["names"]
    o_heads, n_heads = [h for h, _ in on["heads"]], [h for h, _ in nw["heads"]]
    if old["actors"] > new["actors"] or [h for h in n_heads if h in o_heads] != o_heads or o_heads[:2] != n_heads[:2]:
        raise ValueError(f"not a widening: heads {o_heads} -> {n_heads}, actors {old['actors']} -> {new['actors']}")
    io, inn = input_names(on), input_names(nw)

    def where(o: list[str], n: list[str], drop: bool = False) -> np.ndarray:
        """Each of [o]'s places in [n]; with [drop], one [n] lacks is GONE (its weights dropped), else an error."""
        at = {c: i for i, c in enumerate(n)}
        gone = [c for c in o if c not in at]
        if gone and not drop:
            raise ValueError(f"not a widening: {gone[:5]} are gone")
        return np.array([at.get(c, GONE) for c in o], np.int64)

    def put(t: torch.Tensor, idx: np.ndarray, n: int, fill: float = 0.0, dim: int = -1) -> torch.Tensor:
        t = t.movedim(dim, -1)
        w = t.new_full((*t.shape[:-1], n), fill)
        keep = idx >= 0
        w[..., torch.as_tensor(idx[keep])] = t[..., torch.as_tensor(np.flatnonzero(keep))]
        return w.movedim(-1, dim)
    ego, ent, priv = (where(io[k], inn[k], drop=True) for k in ("ego", "ent", "priv"))
    n_ego, n_ent, n_priv = len(inn["ego"]), len(inn["ent"]), len(inn["priv"])
    d = sd["ego.0.weight"].shape[0] + ENT
    crit = ((np.r_[ego, n_ego + np.arange(ENT), n_ego + ENT + priv], n_ego + ENT + n_priv) if old.get("critic") == "own"
            else (np.r_[np.arange(d), d + priv], d + n_priv))
    # each old option's place among the new heads' one-hot (the later heads' and the target's inputs)
    o_opt, n_opt = dict(map(tuple, on["heads"])), dict(map(tuple, nw["heads"]))
    o_at = np.cumsum([0] + [len(o_opt[h]) for h in o_heads])
    n_at = np.cumsum([0] + [len(n_opt[h]) for h in n_heads])
    onehot = np.concatenate([n_at[n_heads.index(h)] + where(o_opt[h], n_opt[h]) for h in o_heads])
    attack = (np.r_[np.arange(d), d + onehot[:o_at[1]]], d + int(n_at[1]))
    cols = {"ego.0.weight": (ego, n_ego), "norm_ego.mean": (ego, n_ego), "norm_ego.var": (ego, n_ego), "ent.0.weight": (ent, n_ent),
            "critic_ent.0.weight": (ent, n_ent), "norm_ent.mean": (ent, n_ent), "norm_ent.var": (ent, n_ent), "norm_priv.mean": (priv, n_priv),
            "norm_priv.var": (priv, n_priv), "critic.0.weight": crit, "heads.q.weight": attack, "heads.none.0.weight": attack}
    out = {}
    for key, t in sd.items():
        if key.startswith("heads.mlps."):
            continue
        out[key] = put(t, *cols[key], 1.0 if key.endswith(".var") else 0.0) if key in cols else t
    for i, h in enumerate(o_heads):  # a head's layers at its new place
        j = n_heads.index(h)
        for key in [k for k in sd if k.startswith(f"heads.mlps.{i}.")]:
            t = sd[key]
            if key.endswith(".0.weight"):  # the fighter's summary, then the earlier heads' choices one-hot
                t = put(t, np.r_[np.arange(d), d + onehot[:o_at[i]]], d + int(n_at[j]))
            elif key.endswith(".4.weight") or key.endswith(".4.bias"):  # an option a row
                t = put(t, where(o_opt[h], n_opt[h]), len(n_opt[h]), dim=0)
            out[f"heads.mlps.{j}." + key[len(f"heads.mlps.{i}."):]] = t
    return out
