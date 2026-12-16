"""PPO self-play for the duel task.

Every world holds `agents` players, paired 0-1, 2-3, ...; each pair is fixed to a role. The main policy's pairs fight,
per episode, the main policy itself (both sides' steps train) or a version from the pool (OpponentPool: the newest
snapshots, milestones that never leave, retired exploiters, seeds from earlier runs). An exploiter's pairs fight the
current main policy (both sides train, each its own net); it retires into the pool once it beats main often enough and
starts again from main's weights. A fixed share of pairs fight the scripted DuelBaseline: evaluation only, never
trained on. With --scripted-frac a share of pairs fight a Duel Arena bot the server plays itself (its kit, levels, style
and competence drawn per fight; with --scripted-maxed that share of them 99 in every combat stat in the top gear, as the
live world's residents duel the champions); the main policy learns from its own side of those fights. With --attack-speed
every duel is fought at that attack speed instead of the world's dial (2: the live world's, Express, where the champions
fight people; the pool's worlds are 2009's 1). With --human-frac a share of
pairs fight a clone of a person's play against the champions (P5: rs_rl.clone, <--humans>/<person>.pt), and with
--human-bc the main policy's loss also carries that much of the likelihood of the people's own heads
(<--humans>/rows). Seats are drawn per fight. The run can go on without end (--updates 0) and carry on from where it stopped
(--resume).

The actor reads the partial observation (self, opponent, events) and the masks; the critic also reads the privileged
block. Reward is the world's (the survivor 1 + 0.3 x its share of hitpoints left, the dead -1) plus a damage-difference shaping
term that fades to nothing over the first `--shaping-updates` updates (0: never fades), and with --food-term the food a
kill left uneaten. With --engage the worlds force engagement: a side whose attack is due must attack (Duel.masks).

In the macro space (duel_macro, --arch macro: stage 6 after Naton1's PvP agents) the net samples its heads in order
under their dependencies (NetMacro), normalises its inputs, and with --norm-reward the rewards; --prayer-reward,
--freeze-reward and --no-prayer-penalty add Naton1's reward terms from the server's step signals (info "shape").
duel_macro_mixed (stage 7) is that space with each side's build drawn per fight: one policy for every build.

With --reaction-ms every row plays under a person's reaction time (rs_rl.latency.Reaction): its clicks land d ticks after
the observation they were chosen on, d drawn per fight, so a policy that wins only by answering on the same tick does
not; the nets read the actions they have chosen that have not landed yet.

Run with the train group: uv run --group train python -m rs_rl.duel --urls http://rlw1:7891 ... --out <dir>
"""
from __future__ import annotations

import argparse
import copy
import faulthandler
import json
import logging
import os
import pathlib
import re
import signal
import time

import numpy as np
import torch
from torch import nn

from .env import RsSharedVectorEnv, for_task, load_contract
from .latency import Latency, Reaction

from .nets import Net2, NetMacro, dependencies, mlp, redo
from .policies import DuelBaseline, MacroBaseline
from .ppo import OpponentPool, RewardNorm, gae, macro_terms
from .record import CHAPTER, Fight, Recorder
from .written import Written

log = logging.getLogger("rs_rl.duel")
MAIN, BASELINE = "main", "baseline"  # the main learner and the scripted baseline; any other actor is a learner or a pool version
WRITTEN = "written"  # a pair's role: the main policy against one of the best written bots (an actor named w:<bot>)
SCRIPTED = "scripted"  # a pair's role, and its odd row's actor: the main policy against a minigame bot the server plays (Scripted.kt)
HUMAN = "human"  # a pair's role: the main policy against a clone of a person's play (an actor named h:<person>)


class Net(nn.Module):
    """A feed-forward actor over the partial observation with one masked categorical per head, and a critic that also
    reads the privileged block (Naton1's finding: plain MLPs learned faster than recurrent or attention models)."""

    arch = "mlp"

    def __init__(self, obs: int, priv: int, heads: list[int], width: int = 256):
        super().__init__()
        self.heads = heads
        self.actor = nn.Sequential(nn.Linear(obs, width), nn.Tanh(), nn.Linear(width, width), nn.Tanh(), nn.Linear(width, sum(heads)))
        self.critic = nn.Sequential(nn.Linear(obs + priv, width), nn.Tanh(), nn.Linear(width, width), nn.Tanh(), nn.Linear(width, 1))
        nn.init.orthogonal_(self.actor[-1].weight, 0.01)

    def dists(self, x: torch.Tensor, mask: torch.Tensor) -> list[torch.distributions.Categorical]:
        logits = self.actor(x).masked_fill(mask == 0, -1e9)
        return [torch.distributions.Categorical(logits=l) for l in logits.split(self.heads, dim=-1)]

    def value(self, x: torch.Tensor, priv: torch.Tensor) -> torch.Tensor:
        return self.critic(torch.cat([x, priv], -1)).squeeze(-1)

    def value_loss(self, x: torch.Tensor, priv: torch.Tensor, ret: torch.Tensor) -> torch.Tensor:
        return 0.5 * (self.value(x, priv) - ret).pow(2).mean()

    def logits(self, x: torch.Tensor, mask: torch.Tensor) -> torch.Tensor:
        return self.actor(x).masked_fill(mask == 0, -1e9)

    @torch.no_grad()
    def act(self, x: torch.Tensor, mask: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        ds = self.dists(x, mask)
        a = torch.stack([d.sample() for d in ds], -1)
        return a, sum(d.log_prob(a[:, i]) for i, d in enumerate(ds))

    def evaluate(self, x: torch.Tensor, mask: torch.Tensor, a: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        ds = self.dists(x, mask)
        return sum(d.log_prob(a[:, i]) for i, d in enumerate(ds)), torch.stack([d.entropy() for d in ds], -1)


def layout(contract: dict) -> dict:
    """What a net's input and output are laid out from: each observation entry's width, each head's options, the
    privileged width. Saved with every checkpoint, so a net can be widened to a later contract (widen)."""
    lay = {"obs": [int(np.prod(e["shape"])) for e in contract["observation"]], "heads": [h["n"] for h in contract["actions"]["heads"]],
           "priv": int(contract["privileged"][0]["shape"][0])}
    if contract["actions"].get("dependencies"):  # the macro space's: its net samples its heads under them
        lay["deps"] = dependencies(contract)
    if any(e.get("grown_from") for e in contract["observation"]):  # entries widened at their end: the width each had before
        lay["grown"] = [int(e.get("grown_from", 0)) for e in contract["observation"]]
    return lay


LAYOUT_V1 = {"obs": [26, 14, 7], "heads": [2, 2, 4, 4, 4, 5, 3], "priv": 12}  # the pure's space, before checkpoints carried one


def spans(sizes_old: list[int], sizes_new: list[int]) -> np.ndarray:
    """Where each of an old layout's items (entries' columns, heads' options) sits in a grown one."""
    no = np.cumsum([0] + sizes_new[:-1])
    if len(sizes_new) < len(sizes_old) or any(b < a for a, b in zip(sizes_old, sizes_new)):
        raise ValueError(f"not a widening: {sizes_old} -> {sizes_new}")
    return np.concatenate([no[e] + np.arange(n) for e, n in enumerate(sizes_old)]) if sizes_old else np.zeros(0, int)


def columns(old: dict, new: dict, k: int) -> tuple[np.ndarray, np.ndarray]:
    """Where each of an old layout's input columns and action options sit in a new one, the contract having only grown
    by appending (columns at each entry's end, options at each head's end, heads after the last). Inputs are History's:
    this tick's observation, then k-1 earlier ticks each with its actions one-hot."""
    obs, act = spans(old["obs"], new["obs"]), spans(old["heads"], new["heads"])
    O, A, O2, A2 = sum(old["obs"]), sum(old["heads"]), sum(new["obs"]), sum(new["heads"])
    cols = [obs] + [O2 + (j - 1) * (O2 + A2) + np.concatenate([obs, O2 + act]) for j in range(1, k)]
    return np.concatenate(cols), act


NEW_LOGIT = -4.0  # a new action option's starting logit: about 2% beside an even old one


def widen(state: dict, old: dict, new: dict, k: int, critic: bool = True) -> dict:
    """A net's weights (Net.state_dict, or with critic=False its actor's) moved into a wider contract's net: every old
    input column and action option keeps its weights at its new place; new inputs start with no weight. A new option
    starts at NEW_LOGIT, except option 0 (the no-op) of a head that is new altogether, so the widened net plays as
    before and tries what it can now do now and then, rather than switching and casting at random from the start."""
    cols, act = columns(old, new, k)
    O2, A2 = sum(new["obs"]), sum(new["heads"])
    n_in = O2 + (k - 1) * (O2 + A2)
    out = dict(state)
    pre = "actor." if critic else ""
    w = state[pre + "0.weight"]; w2 = w.new_zeros((w.shape[0], n_in)); w2[:, torch.as_tensor(cols)] = w; out[pre + "0.weight"] = w2
    last = [key for key in state if key.startswith(pre) and key.endswith(".weight")][-1].rsplit(".", 1)[0]
    lw, lb = state[last + ".weight"], state[last + ".bias"]
    lw2 = lw.new_zeros((A2, lw.shape[1])); lb2 = lb.new_full((A2,), NEW_LOGIT)
    lb2[np.cumsum([0] + new["heads"][:-1])[len(old["heads"]):]] = 0.0  # a new head's no-op
    lw2[torch.as_tensor(act)], lb2[torch.as_tensor(act)] = lw, lb
    out[last + ".weight"], out[last + ".bias"] = lw2, lb2
    if critic:
        cw = state["critic.0.weight"]; n_old = cw.shape[1] - old["priv"]
        cw2 = cw.new_zeros((cw.shape[0], n_in + new["priv"]))
        cw2[:, torch.as_tensor(cols)] = cw[:, :n_old]
        cw2[:, n_in:n_in + old["priv"]] = cw[:, n_old:]
        out["critic.0.weight"] = cw2
    return out


def widen2(state: dict, old: dict, new: dict, critic: bool = True) -> dict:
    """A v2 net's weights (Net2.state_dict, or with critic=False its actor's) moved into a grown contract's net, as
    [widen] does for the feed-forward one: a tick's input (its observation, then its actions one-hot) keeps every old
    column at its new place and gives new ones no weight; the policy head's new options start at NEW_LOGIT, a new
    head's no-op at 0; the critic's privileged columns and the self-prediction's action columns move the same way."""
    obs, act = spans(old["obs"], new["obs"]), spans(old["heads"], new["heads"])
    O2, A2 = sum(new["obs"]), sum(new["heads"])
    tick = torch.as_tensor(np.concatenate([obs, O2 + act]))
    a = torch.as_tensor(act)
    out = dict(state)
    pre = "actor." if critic else ""
    for enc in [pre + "enc"] + (["critic_enc"] if critic else []):
        w = state[f"{enc}.embed.0.weight"]
        w2 = w.new_zeros((w.shape[0], O2 + A2)); w2[:, tick] = w; out[f"{enc}.embed.0.weight"] = w2
    hw, hb = state[pre + "head.weight"], state[pre + "head.bias"]
    hw2 = hw.new_zeros((A2, hw.shape[1])); hb2 = hb.new_full((A2,), NEW_LOGIT)
    hb2[np.cumsum([0] + new["heads"][:-1])[len(old["heads"]):]] = 0.0
    hw2[a], hb2[a] = hw, hb
    out[pre + "head.weight"], out[pre + "head.bias"] = hw2, hb2
    if critic:
        cw = state["critic_head.0.weight"]; width = cw.shape[1] - old["priv"]
        cw2 = cw.new_zeros((cw.shape[0], width + new["priv"])); cw2[:, :width + old["priv"]] = cw; out["critic_head.0.weight"] = cw2
        pw = state["predict.0.weight"]
        pw2 = pw.new_zeros((pw.shape[0], width + A2)); pw2[:, :width] = pw[:, :width]; pw2[:, width + a] = pw[:, width:]
        out["predict.0.weight"] = pw2
    return out


STEP_LOGIT = -7.0  # a macro net's appended option's starting logit beside its no-op at 0: about 1.5% in all for duel_step's 16


def widen_macro(state: dict, old: dict, new: dict, critic: bool = True) -> dict:
    """A macro net's weights (NetMacro's, or with critic=False its actor's) carried into a space grown by appending
    (duel_macro to duel_step's head; R30 (d)'s attack and melee options; R31's venge entry and head): every old input
    column (the observation's, then a reaction-delay net's pending actions') keeps its weights at its new place and a
    new one has none; each old head reads the earlier heads' choices at their new places, and an option appended to it
    starts with no weight at STEP_LOGIT; each new head is a fresh MLP whose options start at STEP_LOGIT beside its no-op
    at 0. With the new options shut the carried net plays as before; open, it tries them now and then. A dependency
    added may bind only a new option, or an old one on a new option."""
    oh, nh = old["heads"], new["heads"]
    added = [d for d in new.get("deps", []) if d not in old.get("deps", [])]
    if any(d not in new.get("deps", []) for d in old.get("deps", [])) or any(
            d[0] < len(oh) and d[1] < oh[d[0]] and d[4] < oh[d[3]] for d in added):
        raise ValueError(f"a macro net carries over an appended space only: {old} -> {new}")
    obs, act = spans(old["obs"], new["obs"]), spans(oh, nh)
    O2, A2, r = sum(new["obs"]), sum(nh), int(old.get("reaction", 0))
    cols = np.concatenate([obs] + ([O2 + np.arange(r + 1)] + [O2 + r + 1 + s * A2 + act for s in range(r)] if r else []))
    n_in = O2 + (r + 1 + r * A2 if r else 0)
    pre = "actor." if critic else ""
    out = dict(state)
    for nm in (pre + "norm", "critic_norm") if critic else (pre + "norm",):
        extra = new["priv"] if nm == "critic_norm" else 0
        idx = torch.as_tensor(np.concatenate([cols, n_in + np.arange(old["priv"])]) if extra else cols)
        for buf, fill in (("mean", 0.0), ("var", 1.0)):
            v = state[f"{nm}.{buf}"]; v2 = v.new_full((n_in + extra,), fill); v2[idx] = v; out[f"{nm}.{buf}"] = v2
        w_key = pre + "trunk.0.weight" if nm == pre + "norm" else "critic.0.weight"
        w = state[w_key]; w2 = w.new_zeros((w.shape[0], n_in + extra)); w2[:, idx] = w; out[w_key] = w2
    width = state[pre + "trunk.2.weight"].shape[0]
    last = max(int(k.split(".")[-2]) for k in state if k.startswith(pre + "heads.0."))
    for i in range(len(oh)):
        p = f"{pre}heads.{i}."
        w = state[p + "0.weight"]; w2 = w.new_zeros((w.shape[0], width + sum(nh[:i])))
        w2[:, torch.as_tensor(np.r_[np.arange(width), width + act[:sum(oh[:i])]])] = w; out[p + "0.weight"] = w2
        lw, lb = state[p + f"{last}.weight"], state[p + f"{last}.bias"]
        lw2, lb2 = lw.new_zeros((nh[i], lw.shape[1])), lb.new_full((nh[i],), STEP_LOGIT)
        lw2[:oh[i]], lb2[:oh[i]] = lw, lb
        out[p + f"{last}.weight"], out[p + f"{last}.bias"] = lw2, lb2
    for i in range(len(oh), len(nh)):
        fresh = mlp(width + sum(nh[:i]), state[pre + "heads.0.0.weight"].shape[0], 2, nh[i], 0.01)
        fresh[-1].bias.data.fill_(STEP_LOGIT); fresh[-1].bias.data[0] = 0.0
        out |= {f"{pre}heads.{i}.{k}": v for k, v in fresh.state_dict().items()}
    return out


def grown(state: dict, old: dict, new: dict, k: int, critic: bool = True) -> dict:
    """A net's weights (a whole net's, or with critic=False its actor's) widened from [old] to [new], by its kind (a
    v2 net's keys name its encoder, a macro net's its trunk)."""
    pre = "actor." if critic else ""
    if pre + "trunk.0.weight" in state:
        return widen_macro(state, old, new, critic)
    v2 = pre + "enc.embed.0.weight" in state
    return widen2(state, old, new, critic) if v2 else widen(state, old, new, k, critic)


def build(arch: str, lay: dict, k: int, width: int = 128) -> nn.Module:
    """A fresh net of [arch] for a layout and [k] ticks of history. A layout with a "reaction" cap (a run trained under
    reaction delays) reads its pending actions after the history (Reaction.pending), and the net remembers the cap."""
    obs, heads, r = sum(lay["obs"]), lay["heads"], int(lay.get("reaction", 0))
    extra = Reaction.width(heads, r) if r else 0
    if arch == "macro":
        net = NetMacro(History.size(obs, heads, k) + extra, lay["priv"], heads, lay.get("deps", []), width)
    elif arch == "v2":
        if r:
            raise ValueError("reaction delays read their pending actions in the mlp and macro nets only")
        net = Net2(obs, lay["priv"], heads, k, width)
    else:
        net = Net(History.size(obs, heads, k) + extra, lay["priv"], heads)
    net.reaction = r
    return net


def load_actor(ck: dict, lay: dict) -> tuple[nn.Module, int]:
    """A saved actor (a checkpoint or a pool file) as a net for [lay], and the ticks of history it reads; one from a
    narrower contract is widened. One trained under reaction delays reads its pending actions as it was trained to."""
    k, old, arch = int(ck.get("history", 1)), ck.get("layout") or LAYOUT_V1, ck.get("arch", "mlp")
    if old.get("reaction"):
        lay = lay | {"reaction": old["reaction"]}
    net = build(arch, lay, k, int(ck.get("width", 128)))
    net.actor.load_state_dict(ck["actor"] if old == lay else grown(ck["actor"], old, lay, k, critic=False))
    return net.eval(), k


def kick_kl(teacher: torch.Tensor, student: torch.Tensor, heads: list[int]) -> torch.Tensor:
    """KL(teacher || student), summed over the heads, per row (both logits already masked)."""
    out = 0.0
    for t, s in zip(teacher.split(heads, -1), student.split(heads, -1)):
        lt = t.log_softmax(-1)
        out = out + (lt.exp() * (lt - s.log_softmax(-1))).sum(-1)
    return out


def save_whole(obj, path: pathlib.Path, keep: str | None = None) -> None:
    """torch.save, whole or not at all: beside the file, then renamed onto it. A trainer that stopped inside a save
    (one hung copying weights off the GPU and was restarted) left a 200 KB latest.pt and could not resume.
    With [keep], the file it replaces stays beside it under that name (the mix's tasks: mix.align_saves). The file
    leaves the page cache once written: on unified memory (spark's GB10) cached pages count against the GPU, and a
    save's copy off the device hangs when free memory runs low."""
    path = pathlib.Path(path)
    tmp = path.with_name(path.name + ".tmp")
    torch.save(obj, tmp)
    if hasattr(os, "posix_fadvise"):
        fd = os.open(tmp, os.O_RDONLY)
        try:
            os.fsync(fd)
            os.posix_fadvise(fd, 0, 0, os.POSIX_FADV_DONTNEED)
        finally:
            os.close(fd)
    if keep and path.exists():
        path.replace(path.with_name(keep))
    tmp.replace(path)


def flat(contract: dict, obs: dict, mask: dict) -> tuple[np.ndarray, np.ndarray]:
    """The observation's entries and the masks, each as one row per agent, in the contract's order."""
    x = np.concatenate([obs[e["name"]].reshape(len(obs[e["name"]]), -1) for e in contract["observation"]], 1)
    m = np.concatenate([mask[h["name"]].reshape(len(mask[h["name"]]), -1) for h in contract["masks"]], 1)
    return x.astype(np.float32), m.astype(np.int8)


class History:
    """Each row's last ticks: what it saw and what it did on each (one-hot per head), newest first, so a feed-forward
    actor sees what just happened (its own switch last tick, the opponent's hitpoints falling) without memory. A row's
    history starts empty with its next fight: the env resets a finished row on its next step (whose action is
    ignored), so the history is cleared the step after the one [see] was told ended.

    view(k): the current observation, then the k-1 ticks before it with their actions; k=1 is the observation alone
    (what the first checkpoints were trained on), so every checkpoint reads the slice it was trained with."""

    KEEP = 16

    def __init__(self, n: int, obs_n: int, heads: list[int], k: int = KEEP):
        self.obs_n, self.heads = obs_n, heads
        self.off = np.concatenate([[0], np.cumsum(heads)[:-1]])
        self.buf = np.zeros((n, k, obs_n + sum(heads)), np.float32)
        self.pending = np.zeros(n, bool)

    @staticmethod
    def size(obs_n: int, heads: list[int], k: int) -> int:
        return obs_n + (k - 1) * (obs_n + sum(heads))

    def see(self, x: np.ndarray, ended: np.ndarray | None = None) -> None:
        """This tick's observation; [ended]: rows whose fight ended on the last step (their next fight starts after this one)."""
        self.buf[self.pending] = 0.0
        self.buf = np.roll(self.buf, 1, axis=1)
        self.buf[:, 0] = 0.0
        self.buf[:, 0, :self.obs_n] = x
        self.pending = np.zeros(len(x), bool) if ended is None else ended.copy()

    def did(self, acts: np.ndarray) -> None:
        """The actions taken on this tick's observation."""
        rows = np.arange(len(acts))
        for h, off in enumerate(self.off):
            self.buf[rows, 0, self.obs_n + off + acts[:, h]] = 1.0

    def view(self, k: int, rows: list[int] | np.ndarray | None = None) -> np.ndarray:
        b = self.buf if rows is None else self.buf[rows]
        return np.concatenate([b[:, 0, :self.obs_n], b[:, 1:k].reshape(len(b), -1)], 1)


def timed_out(rew: np.ndarray, term: np.ndarray, trunc: np.ndarray, left: np.ndarray, scale: float,
              loss: float = 0.0) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """A duel that runs out its ticks is over, not cut short: decided as the ladder decides it (rs_rl.arena.decide),
    each side scores [scale] x (its share left - its opponent's) and the step terminates, so nothing is bootstrapped
    past it. Rows pair as (0, 1), (2, 3), ... A truncation was bootstrapped as if the fight went on, and a timeout
    scored 0 against a death's -1: with stage 4's sight both runs learnt to outlast, 96% of self-play fights ending on
    the budget. With [loss] (the ladder's rule: a duel is won by a kill) each side also
    scores -[loss], the reward a death gives. [scale] and [loss] 0 leave the steps as they were."""
    if (scale <= 0 and loss <= 0) or not trunc.any():
        return rew, term, trunc
    rew, term, trunc = rew.copy(), term.copy(), trunc.copy()
    other = np.arange(len(rew)) ^ 1
    out = trunc & trunc[other]  # both sides out of ticks together: the budget, not a player gone
    rew[out] += scale * (left[out] - left[other][out]) - loss
    term[out], trunc[out] = True, False
    return rew, term, trunc


def shaping_at(update: int, shaping: float, updates: int) -> float:
    """The damage shaping's weight at [update]: [shaping] falling linearly to 0 over [updates] updates, or held for good
    with [updates] 0 (Naton1's never fades)."""
    if updates <= 0:
        return shaping
    return shaping * max(0.0, 1.0 - (update - 1) / updates)


def hide_opp_build(obs: dict, cols: list[int], hidden: np.ndarray) -> dict:
    """[obs] with the opponent's build in the kit entry (its one-hot and tier: [cols]) zeroed on the [hidden] rows, as a
    live champion sees a challenger in their own gear (Duel.own: none of the builds), so the policy learns to read an
    opponent by its levels and worn gear (the opponent entry's) where the build is not one of the draw's."""
    if not hidden.any():
        return obs
    kit = obs["kit"].copy()
    kit[np.ix_(hidden, cols)] = 0.0
    return obs | {"kit": kit}


def food_on_death(rew: np.ndarray, term: np.ndarray, success: np.ndarray, food: np.ndarray, k: float) -> np.ndarray:
    """At a kill the winner gains [k] x the loser's share of food left (a kill before the food ran out), the loser loses
    [k] x its own (it died with food uneaten), after Naton1's food-on-death terms. Rows pair as (0, 1), (2, 3), ...;
    [food] is each row's share left at its fight's end (info food_left). A double death or a timeout pays nothing."""
    if k <= 0 or not term.any():
        return rew
    rew, other = rew.copy(), np.arange(len(rew)) ^ 1
    won, lost = term & success, term & success[other]
    rew[won] += k * food[other][won]
    rew[lost] -= k * food[lost]
    return rew


def valuers(own: np.ndarray, trunc: np.ndarray, own_now: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """Whose critic values each row (an index into the learners, -1 none), and the observation after the rollout. A row
    is valued by its own learner; the row after a truncated step (the episode's last observation, before the reset;
    nobody trains on it) by the truncated step's learner, so the truncation bootstraps that value and not 0 (gae);
    the observation after the rollout likewise when the last step was truncated."""
    vo = own.copy()
    after = np.zeros_like(trunc); after[1:] = trunc[:-1] & (own[1:] < 0) & (own[:-1] >= 0)
    vo[1:][after[1:]] = own[:-1][after[1:]]
    lo = np.where(trunc[-1] & (own[-1] >= 0), own[-1], own_now)
    return vo, lo


def plateau(rows: list[dict], start: int, window: int, gain: float, games: int) -> dict | None:
    """Whether the main policy's checkpoints (u<update>, with enough games) still climb: the last [window] updates'
    best against the best before them, once the run has gone two windows past [start]. With the ladder's intervals
    ("lo"), it climbs only while a recent checkpoint's lower bound clears the earlier best by [gain]: the max over a
    window of noisy ratings is biased up, its lower bound much less. Without them, the point estimates."""
    main = [r for r in rows if re.fullmatch(r"u\d+", r["name"]) and r["games"] >= games]
    if not main:
        return None
    last = max(r["update"] for r in main)
    recent = [r for r in main if r["update"] > last - window]
    before = [r for r in main if r["update"] <= last - window]
    out = {"best": round(max(r["elo"] for r in main)), "last": last}
    if before and recent:
        top = max(r["elo"] for r in before)
        g = max((r["lo"] if r.get("lo") is not None else r["elo"]) for r in recent) - top
        out |= {"gain": round(g), "plateau": bool(g < gain and last - start >= 2 * window)}
    return out


class Learner:
    """A policy being trained: its net, optimiser and entropy bonus. An exploiter also keeps when it (re)started and
    its results against the main policy (1 a win, 0 not)."""

    def __init__(self, name: str, net: Net, args: argparse.Namespace, born: int = 0):
        self.name, self.net, self.args = name, net, args
        self.opt = torch.optim.Adam(net.parameters(), lr=args.lr, eps=1e-5)
        self.ent_coef, self.born, self.games = args.ent, born, []

    def adapt(self, update: int, ent: float | None) -> None:
        """The entropy bonus: held so entropy stays near --ent-target (raised when it falls below, lowered above), or
        else the linear schedule from --ent to --ent-final."""
        a = self.args
        if a.ent_target is not None and ent is not None:
            self.ent_coef = float(np.clip(self.ent_coef * np.exp(a.ent_adapt * (a.ent_target - ent)), 1e-4, 0.05))
        elif a.ent_final is not None:
            self.ent_coef = a.ent + (a.ent_final - a.ent) * min(1.0, (update - 1) / max(1, a.ent_updates))

    def state(self) -> dict:
        return {"name": self.name, "net": self.net.state_dict(), "opt": self.opt.state_dict(), "ent_coef": self.ent_coef,
                "born": self.born, "games": self.games[-1000:]}

    def load(self, st: dict, old: dict | None = None, new: dict | None = None) -> None:
        """A saved learner; from a narrower layout ([old] to [new]) its net is widened and its optimiser starts afresh."""
        if old is not None and old != new:
            self.net.load_state_dict(grown(st["net"], old, new, self.args.history))
        else:
            self.net.load_state_dict(st["net"]); self.opt.load_state_dict(st["opt"])
        self.ent_coef, self.born, self.games = st["ent_coef"], st["born"], list(st["games"])


def best_written(run: pathlib.Path, top: int, games: int = 40) -> list[str]:
    """The [top] best-rated written bots on [run]'s ladder (w:<name>, with [games] rated fights and their file still
    in <run>/bots), best first: the trainers' written opponents."""
    try:
        rows = json.loads((run / "ladder.json").read_text())["entrants"]
    except (OSError, ValueError, KeyError):
        return []
    ok = [r for r in rows if r["name"].startswith("w:") and r["games"] >= games and (run / "bots" / f"{r['name'][2:]}.py").exists()]
    return [r["name"] for r in sorted(ok, key=lambda r: -r["elo"])[:top]]


def roles(pairs: int, order: np.ndarray, args: argparse.Namespace) -> list[str]:
    """Each pair's role, fixed for the run: [order] (a permutation of the pairs) hands out the baseline's share first,
    then the exploiters' pairs, the written bots' share (with --written-from), the scripted bots' share; the rest are
    the main policy's."""
    k = max(1, round(pairs * args.baseline_frac)) if args.baseline_frac > 0 else 0
    out = [MAIN] * pairs
    for p in order[:k]:
        out[p] = BASELINE
    x = k + args.exploiters * args.x_pairs
    for i, p in enumerate(order[k:x]):
        out[p] = f"x{i % args.exploiters}"
    # a small share of the pairs fight the best written bots of a run's ladder, and the main policy learns from
    # them: what an agent's bot finds (pk6 stalled every checkpoint to the tick budget) the
    # policy otherwise never meets. With no such bot yet, these pairs fight as the main policy's others do.
    if args.written_from:
        w = round(pairs * args.written_frac)
        for p in order[x:x + w]:
            out[p] = WRITTEN
        x += w
    # and a share fight the minigame bots' many levels, kits and styles
    s = round(pairs * args.scripted_frac)
    for p in order[x:x + s]:
        out[p] = SCRIPTED
    # and a share a clone of a person's play (human habits, a human-like opponent)
    for p in order[x + s:x + s + round(pairs * getattr(args, "human_frac", 0.0))]:
        out[p] = HUMAN
    return out


def name_of(update: int, who: str = MAIN) -> str:
    """A version's name, as the arena's ladder shows it: u1400 for the main policy, x0u1400 for exploiter 0's."""
    return f"u{update}" if who == MAIN else f"{who}u{update}"


class Trainer:
    """The league: the main policy, and exploiters that train only against the current main one and join its pool of
    opponents when they retire (beating it, or out of time), then start again from it. Each pair is fixed to a role:
    the baseline's (evaluation only), an exploiter's, or the main policy's (against itself or a pool version). Seats
    are drawn per fight, so no policy learns only one side of the pair."""

    def __init__(self, args: argparse.Namespace):
        self.args = args
        self.rng = np.random.default_rng(args.seed)
        torch.manual_seed(args.seed)
        self.contract = for_task(load_contract(), args.task)
        self.env = RsSharedVectorEnv(args.urls, args.agents, args.task, ticks=1, contract=load_contract(), player=args.player,
                                     reset_args=({"engage": True} if args.engage else {}) | ({"attack_speed": args.attack_speed} if args.attack_speed else {}))
        self.heads = [h["n"] for h in self.contract["actions"]["heads"]]
        self.head_names = [h["name"] for h in self.contract["actions"]["heads"]]
        self.obs_n = sum(int(np.prod(e["shape"])) for e in self.contract["observation"])
        self.priv_n = int(self.contract["privileged"][0]["shape"][0])
        self.in_n = History.size(self.obs_n, self.heads, args.history)
        self.lay = layout(self.contract)
        # a person's reaction time (--reaction-ms): each row's clicks land d ticks after the observation they were
        # chosen on, d drawn a fight; the nets also read what they have chosen that has not landed
        self.react = None
        if args.reaction_ms > 0:
            self.react = Reaction(self.env.num_envs, self.heads, args.reaction_cap, np.random.default_rng(args.seed + 1),
                                  Latency(inference_ms=args.reaction_ms, tick_ms=600.0, jitter=args.reaction_jitter))
            self.lay |= {"reaction": args.reaction_cap}
            self.in_n += Reaction.width(self.heads, args.reaction_cap)
        n_self, n_opp = self.lay["obs"][0], self.lay["obs"][1]
        self.cut = (slice(0, n_self), slice(n_self, n_self + n_opp))  # the self and opponent columns of an input row
        self.out = pathlib.Path(args.out)
        for d in ("checkpoints", "pool"):
            (self.out / d).mkdir(parents=True, exist_ok=True)
        # the learners train on [dev]; every step's acting runs on [adev] (cpu by default): a step's small batches wait
        # behind a busy GPU's other work (the residents' model), the PPO batches do not mind
        self.dev, self.adev = torch.device(args.device), torch.device(args.act_device)
        self.main = Learner(MAIN, build(args.arch, self.lay, args.history, args.width).to(self.dev), args)
        self.start = 0
        if args.init:
            self.warm(pathlib.Path(args.init))
        self.teacher, self.teacher_k = (None, 0)
        if args.teacher and args.arch == "macro":
            raise ValueError("--teacher: the macro net's heads are sampled in order, so it has no one set of logits to pull toward")
        if args.teacher:  # kickstarting: the main policy is pulled toward an earlier run's own learnt policy at first
            self.teacher, self.teacher_k = load_actor(self.widened(pathlib.Path(args.teacher)), self.lay)
            self.teacher = self.teacher.to(self.dev)
            log.info("kickstarted by %s (%s, %d ticks)", args.teacher, self.teacher.arch, self.teacher_k)
        self.exploiters = [Learner(f"x{k}", copy.deepcopy(self.main.net), args) for k in range(args.exploiters)]
        self.learners = {l.name: l for l in [self.main, *self.exploiters]}
        self.pool = OpponentPool(self.rng, size=args.pool_size)
        self.versions: dict[str, Net] = {}
        self.baseline = MacroBaseline() if self.contract.get("task", {}).get("space") in ("duel_macro", "duel_step") else DuelBaseline()
        self.n = self.env.num_envs
        self.rnorm = RewardNorm(self.n, args.gamma) if args.norm_reward else None
        self.hist = History(self.n, self.obs_n, self.heads, args.history)
        pairs = self.n // 2
        self.role = roles(pairs, self.rng.permutation(pairs), args)
        self.written: dict[str, Written] = {}
        # the server plays a scripted pair's odd row from its reset on (env_reset's scripted): competence and kit drawn each fight;
        # --scripted-maxed of them a maxed main, as the residents who duel the live champions (Scripted.Spec.maxed)
        scripted = [p for p in range(pairs) if self.role[p] == SCRIPTED]
        maxed = set(scripted[:round(len(scripted) * args.scripted_maxed)])
        self.env.scripted = [({"role": "main", "maxed": True} if r // 2 in maxed else True) if r % 2 and self.role[r // 2] == SCRIPTED else None
                             for r in range(self.n)]
        # --maxed-pure of those maxed pairs fix the learner's side to the pure kit (env_reset kits, over its restarts): the
        # live wall's pure against the residents' 99s, 3% of pairs when kits are drawn, which mixed-2 and mixed-3 drifted out of
        self.pure_maxed = set(sorted(maxed)[:round(len(maxed) * args.maxed_pure)])
        self.env.kits = ["pure" if r % 2 == 0 and r // 2 in self.pure_maxed else None for r in range(self.n)]
        # --hide-opp-build: that share of fights see no opponent build (drawn per row and fight), as a live champion sees a
        # resident in their own gear; the kit entry's opp_build_* and opp_tier_down columns
        kc = next((e.get("columns", []) for e in self.contract["observation"] if e["name"] == "kit"), [])
        self.opp_cols = [i for i, c in enumerate(kc) if c.startswith("opp_build_") or c == "opp_tier_down"]
        self.hidden = self.rng.random(self.n) < args.hide_opp_build
        self.side: list[tuple[str, str]] = [(MAIN, MAIN)] * pairs
        self.results: dict[str, list] = {}
        self.find_written()
        self.humans: dict[str, nn.Module] = {}  # h:<person>: clones of people's play (P5), never trained, never pooled
        self.human_rows = None  # the people's own rows for --human-bc: inputs, masks, heads on the nets' device
        if args.humans:
            self.find_humans(pathlib.Path(args.humans))
        self.rec = Recorder(self.out, self.rng, self.head_names)
        self.fights: list[Fight | None] = [None] * pairs
        if args.resume and (self.out / "latest.pt").exists():
            self.resume()
        elif args.pool_seed:
            self.seed_pool(pathlib.Path(args.pool_seed))
        for p in range(pairs):
            self.assign(p)

    def sync_acting(self) -> None:
        """Each learner's acting copy (on [adev]) takes its trained weights; the same net when both devices are one."""
        if self.dev == self.adev:
            self.acting = {n: l.net for n, l in self.learners.items()}
            return
        if not hasattr(self, "acting"):
            self.acting = {n: copy.deepcopy(l.net).to(self.adev).eval() for n, l in self.learners.items()}
        for n, l in self.learners.items():
            self.acting[n].load_state_dict(l.net.state_dict())

    def view(self, hist: History) -> np.ndarray:
        """The nets' input: the history's view, then (under reaction delays) each row's actions on their way."""
        x = hist.view(self.args.history)
        return x if self.react is None else np.concatenate([x, self.react.pending()], 1)

    def t(self, a: np.ndarray) -> torch.Tensor:
        """An array as a tensor on the nets' device."""
        return torch.from_numpy(a).to(self.dev)

    # ---- weights in and out ----

    def widened(self, path: pathlib.Path) -> dict:
        """A latest.pt or a checkpoint as an actor checkpoint (load_actor's input)."""
        ck = torch.load(path, map_location="cpu", weights_only=False)
        if "actor" in ck:
            return ck
        lay = ck.get("layout") or ck.get("main", {}).get("layout") or LAYOUT_V1
        actor = {k[len("actor."):]: v for k, v in ck["net"].items() if k.startswith("actor.")}
        return {"actor": actor, "layout": lay, "history": ck["args"]["history"], "arch": ck["args"].get("arch", "mlp")}

    def warm(self, path: pathlib.Path) -> None:
        """The main policy starts from another run's weights: a latest.pt (actor and critic) or a checkpoint (actor)."""
        ck = torch.load(path, map_location="cpu", weights_only=False)
        if ck.get("arch", ck.get("args", {}).get("arch", "mlp")) != self.args.arch:
            raise ValueError(f"{path} is another architecture than --arch {self.args.arch}: start it with --teacher")
        old = ck.get("layout") or ck.get("main", {}).get("layout") or LAYOUT_V1
        k = int(ck.get("history") or ck.get("args", {}).get("history", 1))
        if k != self.args.history:
            raise ValueError(f"{path}: trained with --history {k}, this run uses {self.args.history}")
        if "net" in ck:
            self.main.net.load_state_dict(ck["net"] if old == self.lay else grown(ck["net"], old, self.lay, k))
        else:
            self.main.net.actor.load_state_dict(ck["actor"] if old == self.lay else grown(ck["actor"], old, self.lay, k, critic=False))
        log.info("main starts from %s%s", path, "" if old == self.lay else f" (widened from {old})")

    def actor(self, path: pathlib.Path) -> nn.Module:
        net, k = load_actor(torch.load(path, map_location="cpu"), self.lay)
        if k != self.args.history:
            raise ValueError(f"{path}: trained with --history {k}, this run uses {self.args.history}")
        return net.to(self.adev)

    def save_actor(self, net: nn.Module, path: pathlib.Path, update: int) -> None:
        save_whole({"actor": net.actor.state_dict(), "heads": self.heads, "obs": self.in_n, "priv": self.priv_n, "update": update,
                    "history": self.args.history, "layout": self.lay, "task": self.args.task, "arch": net.arch,
                    "width": getattr(net, "width", 0)}, path)

    def snapshot(self, name: str, net: Net, update: int, keep: bool) -> None:
        """A version joins the pool, its actor on disk (pool/) so a resumed run has it; what it pushes out is deleted."""
        self.versions[name] = copy.deepcopy(net).to(self.adev).eval()
        self.save_actor(net, self.out / "pool" / f"{name}.pt", update)
        self.pool.add(name, keep)
        self.prune()

    def prune(self) -> None:
        """Versions that left the pool are dropped once no pair is still fighting one (a fight under way keeps its
        opponent to the end)."""
        busy = {w for two in self.side for w in two}
        for gone in [v for v in self.versions if v not in self.pool.ids and v not in busy]:
            del self.versions[gone]
            (self.out / "pool" / f"{gone}.pt").unlink(missing_ok=True)

    def seed_pool(self, d: pathlib.Path) -> None:
        """Milestones from an earlier run (its checkpoints, copied into [d]): the pool remembers what came before."""
        for f in sorted(d.glob("*.pt")):
            name = f"seed-{f.stem}"
            self.versions[name] = self.actor(f)
            self.save_actor(self.versions[name], self.out / "pool" / f"{name}.pt", 0)
            self.pool.add(name, keep=True)
        log.info("pool seeded with %d milestones from %s", len(self.pool.ids), d)

    def save(self, update: int) -> None:
        save_whole({"net": self.main.net.state_dict(), "update": update, "args": vars(self.args), "layout": self.lay, "main": self.main.state(),
                    "exploiters": [x.state() for x in self.exploiters], "pool": self.pool.state(),
                    "rnorm": self.rnorm.state() if self.rnorm else None}, self.out / "latest.pt")

    def rebuild(self, why: str) -> None:
        """The state file cannot be read but the pool is on disk (a trainer restarted while it hung
        inside a save): the main policy and the exploiters carry on from the pool's newest
        version of the main policy, at its update, against the pool as its files have it (seeds and every
        --milestone-every'th version kept for good). The critic, the optimisers and the pool's qualities start afresh."""
        files = {f.stem: f for f in (self.out / "pool").glob("*.pt")}
        own = sorted((n for n in files if re.fullmatch(r"u\d+", n)), key=lambda n: int(n[1:]))
        if not own:
            raise RuntimeError(f"{self.out}/latest.pt cannot be read ({why}) and its pool holds no version to carry on from")
        self.main.net.actor.load_state_dict(torch.load(files[own[-1]], map_location="cpu")["actor"])
        for x in self.exploiters:
            x.net.load_state_dict(self.main.net.state_dict())
        self.start = int(own[-1][1:])
        for name in sorted(n for n in files if n.startswith("seed-")) + own:
            self.versions[name] = self.actor(files[name])
            self.pool.add(name, keep=name.startswith("seed-") or int(name[1:]) % self.args.milestone_every == 0)
        log.warning("latest.pt cannot be read (%s): carried on from pool/%s at update %d, pool %d (%d milestones); critic, optimisers and exploiters afresh",
                    why, own[-1], self.start, len(self.pool.ids), len(self.pool.keep))

    def resume(self) -> None:
        try:
            ck = torch.load(self.out / "latest.pt", map_location="cpu", weights_only=False)  # this run's own file: it holds the pool's numbers too
        except (RuntimeError, EOFError, OSError) as e:
            return self.rebuild(f"{type(e).__name__}: {str(e)[:80]}")
        self.start = int(ck["update"])
        old = ck.get("layout") or LAYOUT_V1
        if "main" in ck:
            self.main.load(ck["main"], old, self.lay)
        else:
            self.main.net.load_state_dict(ck["net"] if old == self.lay else grown(ck["net"], old, self.lay, self.args.history))
        for x, st in zip(self.exploiters, ck.get("exploiters", [])):
            x.load(st, old, self.lay)
        if old != self.lay:
            log.info("resumed from a narrower contract %s: nets widened, optimisers start afresh", old)
        if self.rnorm and ck.get("rnorm"):
            self.rnorm.load(ck["rnorm"])
        st = ck.get("pool", {"ids": [], "quality": [], "keep": []})
        self.pool.load(st)
        for name in list(self.pool.ids):
            f = self.out / "pool" / f"{name}.pt"
            if f.exists():
                self.versions[name] = self.actor(f)
            else:  # a version saved before its file was: it leaves the pool
                i = self.pool.ids.index(name); self.pool.ids.pop(i); self.pool.quality.pop(i); self.pool.keep.discard(name)
        log.info("resumed at update %d: pool %d (%d milestones), exploiters %s", self.start, len(self.pool.ids), len(self.pool.keep),
                 [(x.name, x.born) for x in self.exploiters])

    # ---- pairs ----

    def assign(self, pair: int) -> None:
        """A pair's next fight: its role's two policies, seats drawn at random."""
        role = self.role[pair]
        if role == SCRIPTED:  # the server's seat: the odd row
            self.side[pair] = (MAIN, SCRIPTED)
            return
        if role == BASELINE:
            two = (MAIN, BASELINE)
        elif role == HUMAN and getattr(self, "humans", None):
            two = (MAIN, str(self.rng.choice(sorted(self.humans))))
        elif role == WRITTEN and self.written:
            two = (MAIN, str(self.rng.choice(sorted(self.written))))
        elif role not in (MAIN, WRITTEN, HUMAN):
            two = (role, MAIN)
        elif self.rng.random() < self.args.self_frac or not self.pool.ids:
            two = (MAIN, MAIN)
        else:
            two = (MAIN, self.opponent())
        self.side[pair] = two if not self.args.flip or self.rng.random() < 0.5 else (two[1], two[0])
        if len(self.versions) > len(self.pool.ids):
            self.prune()

    def find_written(self) -> None:
        """The written opponents are the best on --written-from's ladder now: a bot that fell out of them is stopped
        once no pair is fighting it."""
        a = self.args
        if not a.written_from:
            return
        run = pathlib.Path(a.written_from)
        names = best_written(run, a.written_top)
        busy = {w for two in self.side for w in two}
        for n in [n for n in self.written if n not in names and n not in busy]:
            self.written.pop(n).close()
        for n in names:
            if n not in self.written:
                self.written[n] = Written(run / "bots" / f"{n[2:]}.py", len(self.heads))
                log.info("written opponent %s", n)

    def find_humans(self, d: pathlib.Path) -> None:
        """The clones in [d] (<person>.pt, rs_rl.clone) as opponents h:<person>, and with --human-bc the people's rows in
        [d]/rows (only the task's kit, in the trainer's input). Both are in the macro space only."""
        from .clone import BUILD, rows  # clone reads this module's History and nets
        if self.contract.get("task", {}).get("space") != "duel_macro":
            raise ValueError("--humans: the people's rows and clones are in the macro space (duel_macro)")
        for f in sorted(d.glob("*.pt")):
            self.humans[f"h:{f.stem}"] = self.actor(f)
        if self.args.human_frac and not self.humans:
            log.warning("--human-frac: no clone in %s yet; those pairs fight as the main policy's others do", d)
        if self.args.human_bc:
            x, m, a = rows([d / "rows"], self.contract, self.args.history, BUILD.get(self.args.task))
            if len(x):
                self.human_rows = (self.t(x), self.t(m), self.t(a))
        log.info("people: clones %s, %d rows for --human-bc", sorted(self.humans), 0 if self.human_rows is None else len(self.human_rows[0]))

    def opponent(self) -> str:
        """A pool version for a fight: one of this update's --pool-slots draws from the pool (by its quality), so a step
        runs a few nets, not one a fight (each a batch of its own: the v2 net's acting is most of an update's time)."""
        if not self.args.pool_slots:
            return self.pool.sample()
        live = [v for v in getattr(self, "slots", []) if v in self.pool.ids]
        if not live:
            live = self.slots = [self.pool.sample() for _ in range(self.args.pool_slots)]
        return live[int(self.rng.integers(len(live)))]

    def mine(self, pair: int, who: str = MAIN) -> int:
        """The row [who] plays in a pair (the left one when it plays both)."""
        return 2 * pair if self.side[pair][0] == who else 2 * pair + 1

    def kind(self, pair: int) -> tuple[str, str]:
        """(kind, opponent) of a pair's fight, from the main policy's side."""
        role, (a, b) = self.role[pair], self.side[pair]
        if role == BASELINE:
            return "baseline", "baseline"
        if role == SCRIPTED:
            return SCRIPTED, SCRIPTED
        if role == HUMAN and b != a:
            return HUMAN, b if a == MAIN else a
        if role not in (MAIN, WRITTEN, HUMAN):
            return "exploiter", role
        if a == b:
            return "self", "self"
        opp = b if a == MAIN else a
        return ("written" if opp.startswith("w:") else "past"), opp

    def owners(self) -> np.ndarray:
        """Each row's trainer (an index into the learners), -1 for a row nobody trains on (the baseline's pairs, a pool
        version's seat)."""
        names = list(self.learners)
        own = np.full(self.n, -1, np.int8)
        for p, (a, b) in enumerate(self.side):
            if self.role[p] == BASELINE:
                continue
            for r, who in ((2 * p, a), (2 * p + 1, b)):
                if who in self.learners:
                    own[r] = names.index(who)
        return own

    @torch.inference_mode()
    def actions(self, x: np.ndarray, m: np.ndarray, obs: dict, mask: dict) -> tuple[np.ndarray, np.ndarray]:
        acts = np.zeros((self.n, len(self.heads)), np.int64)
        logp = np.zeros(self.n, np.float32)
        by: dict[str, list[int]] = {}
        for p, (a, b) in enumerate(self.side):
            by.setdefault(a, []).append(2 * p); by.setdefault(b, []).append(2 * p + 1)
        nets = [(who, rows) for who, rows in by.items() if who not in (BASELINE, SCRIPTED) and not who.startswith("w:")]  # a scripted row's act is ignored: zeros
        if BASELINE in by:
            rows = by[BASELINE]
            acts[rows] = np.stack([self.baseline({k: v[r] for k, v in obs.items()}, {k: v[r] for k, v in mask.items()}) for r in rows])
        for who, rows in by.items():
            if who.startswith("w:"):  # a written bot: its own process, every head 0 where it fails
                acts[rows] = self.written[who].act([{k: np.asarray(v[r]).tolist() for k, v in obs.items()} for r in rows],
                                                   [{k: np.asarray(v[r]).tolist() for k, v in mask.items()} for r in rows])
        humans = getattr(self, "humans", {})
        net_of = lambda who: self.acting[who] if who in self.learners else humans[who] if who in humans else self.versions[who]  # noqa: E731
        if self.args.batch_act and len(nets) > 1 and all(isinstance(net_of(w), Net2) for w, _ in nets):
            # each net's logits over its own rows, then one draw a head over every row (the draws of the vmapped
            # call this replaced, which padded every net to the most rows any had)
            flat_rows = np.concatenate([r for _, r in nets])
            xs, at, lg = torch.from_numpy(x[flat_rows]).to(self.adev), 0, []
            for w, r in nets:
                lg.append(net_of(w).actor(xs[at:at + len(r)])); at += len(r)
            lg = torch.cat(lg).masked_fill(torch.from_numpy(m[flat_rows]).to(self.adev) == 0, -1e9)
            ds = [torch.distributions.Categorical(logits=l) for l in lg.split(self.heads, dim=-1)]
            a = torch.stack([d.sample() for d in ds], -1)
            lp = sum(d.log_prob(a[:, i]) for i, d in enumerate(ds))
            acts[flat_rows] = a.cpu().numpy()
            own = np.concatenate([[w in self.learners] * len(r) for w, r in nets]).astype(bool)
            logp[flat_rows[own]] = lp.cpu().numpy()[own]
            return acts, logp
        for who, rows in nets:
            a, lp = net_of(who).act(torch.from_numpy(x[rows]).to(self.adev), torch.from_numpy(m[rows]).to(self.adev))
            acts[rows] = a.cpu().numpy()
            if who in self.learners:
                logp[rows] = lp.cpu().numpy()
        return acts, logp

    def trace(self, pre_x: np.ndarray, pre_p: np.ndarray, obs: dict, info: dict, acts: np.ndarray, prev_done: np.ndarray, update: int) -> None:
        """The arena's record, from the main policy's side: a tick of every pair's fight, its behaviour, a fight's end."""
        live = [p for p in np.flatnonzero(~prev_done[0::2])]
        fresh = [p for p in live if self.fights[p] is None]
        if fresh:
            rows = np.array([self.mine(p) for p in fresh])
            with torch.no_grad():
                v0 = self.acting[MAIN].value(torch.from_numpy(pre_x[rows]).to(self.adev), torch.from_numpy(pre_p[rows].astype(np.float32)).to(self.adev)).cpu().numpy()
            for p, v in zip(fresh, v0):
                self.fights[p] = Fight(*self.kind(p), update, float(v))
        sl = obs["self"]
        for p in live:
            a = self.mine(p); b = a ^ 1
            self.fights[p].add(sl[a], sl[b], info["hits"][a], info["hits"][b], acts[a], acts[b])
        rows = np.array([self.mine(p) for p in live], int)
        self.rec.acts(pre_x[rows, self.cut[0]], pre_x[rows, self.cut[1]], acts[rows])

    def finish(self, pair: int, info: dict) -> None:
        f = self.fights[pair]
        if f is None:
            return
        a = self.mine(pair); b = a ^ 1
        winner = "a" if info["success"][a] else "b" if info["success"][b] else None
        left = float(info["left"][a if winner == "a" else b]) if winner else 0.0
        self.rec.done(f, winner, float(info["return"][a]), left)
        self.fights[pair] = None

    def record(self, pair: int, info: dict) -> None:
        """A pair's fight ended: its result by kind (the exploiters' from their own side), and what the pool and the
        exploiter's tally hear of it."""
        role = self.role[pair]
        who = role if role.startswith("x") else MAIN
        r = self.mine(pair, who)
        won, lost = bool(info["success"][r]), bool(info["success"][r ^ 1])
        res = "win" if won else "loss" if lost else "draw" if info["died"][r] and info["died"][r ^ 1] else "timeout"
        kind, opp = self.kind(pair)
        kind = role if who != MAIN else kind
        self.results.setdefault(kind, []).append((res, int(info["steps"][r]), float(info["left"][r]) if won else 0.0))
        drew = info["scripted"][r ^ 1] if kind == SCRIPTED else None
        if drew:  # and by the bot's competence
            self.results.setdefault(f"{SCRIPTED}_{drew['competence']}", []).append(self.results[kind][-1])
        if kind == SCRIPTED and pair in self.pure_maxed:  # the pure learners' slice against maxed mains (--maxed-pure)
            self.results.setdefault(f"{SCRIPTED}_pure_maxed", []).append(self.results[kind][-1])
        if kind == HUMAN:  # and by whose clone
            self.results.setdefault(opp, []).append(self.results[kind][-1])
        if kind == "past" and (won or lost):
            self.pool.beaten(opp, won)
        if who != MAIN:
            self.learners[who].games.append(int(won))

    def plateau(self) -> dict | None:
        """The ladder's verdict on the main policy (the arena writes ladder.json beside the run): see [plateau]."""
        try:
            rows = json.loads((self.out / "ladder.json").read_text())["entrants"]
        except (OSError, ValueError, KeyError):
            return None
        a = self.args
        return plateau(rows, self.start, a.plateau_window, a.plateau_gain, a.plateau_games)

    def retire(self, update: int) -> None:
        """An exploiter that beats the main policy often enough (or has run out of time) joins the pool as a milestone
        when it beat it at least half the time, then starts again from the main policy's weights."""
        a = self.args
        for x in self.exploiters:
            g, age = x.games[-a.x_window:], update - x.born
            rate = float(np.mean(g)) if g else 0.0
            if not ((len(g) >= a.x_window and rate >= a.x_win and age >= a.x_min) or age >= a.x_max):
                continue
            if len(g) >= a.x_window and rate >= 0.5:
                name = name_of(update, x.name)
                self.snapshot(name, x.net, update, keep=True)
                self.save_actor(x.net, self.out / "checkpoints" / f"{x.name}u{update:05d}.pt", update)
            log.info("%s retires at %d after %d updates, %.2f against main over %d", x.name, update, age, rate, len(g))
            with open(self.out / "league.jsonl", "a") as f:
                f.write(json.dumps({"update": update, "exploiter": x.name, "age": age, "win": round(rate, 3), "games": len(g),
                                    "pooled": len(g) >= a.x_window and rate >= 0.5}) + "\n")
            x.net.load_state_dict(self.main.net.state_dict())
            x.opt = torch.optim.Adam(x.net.parameters(), lr=a.lr, eps=1e-5)
            x.ent_coef, x.born, x.games = a.ent, update, []

    # ---- the loop ----

    def manifest(self) -> None:
        """A line a (re)start in manifest.jsonl: what produced this run's numbers (code, contract, arguments, the
        worlds' build), so two runs are compared knowing what differed."""
        import hashlib, subprocess
        here = pathlib.Path(__file__).resolve().parent
        try:
            commit = subprocess.run(["git", "-C", str(here), "rev-parse", "HEAD"], capture_output=True, text=True, timeout=5).stdout.strip() or None
            dirty = bool(subprocess.run(["git", "-C", str(here), "status", "--porcelain", "--", "."], capture_output=True, text=True, timeout=5).stdout.strip())
        except (OSError, subprocess.SubprocessError):
            commit, dirty = None, None
        stamp = here.parent / "COMMIT"  # the worlds' host runs a copy that is no git checkout: `just research rl push` stamps it
        if not commit and stamp.exists():
            commit, *rest = stamp.read_text().split()
            dirty = "dirty" in rest
        code = hashlib.sha256(b"".join(f.read_bytes() for f in sorted(here.glob("*.py")))).hexdigest()[:16]
        contract = hashlib.sha256(json.dumps(self.contract, sort_keys=True).encode()).hexdigest()[:16]
        builds = {}
        for u in self.args.urls:
            try:
                import urllib.request
                builds[u] = json.loads(urllib.request.urlopen(u.rstrip("/") + "/health", timeout=5).read()).get("build")
            except (OSError, ValueError):
                builds[u] = None
        row = {"time": round(time.time()), "start": self.start, "commit": commit, "dirty": dirty, "code": code, "contract": contract,
               "builds": builds, "torch": torch.__version__, "args": vars(self.args)}
        with open(self.out / "manifest.jsonl", "a") as f:
            f.write(json.dumps(row) + "\n")

    def train(self) -> None:
        args = self.args
        self.manifest()
        self.sync_acting()
        T, N = args.steps, self.n
        obs, info = self.env.reset(seed=args.seed + self.start)
        prev_done = np.zeros(N, bool)
        t0, total = time.perf_counter(), 0
        update = self.start
        while not args.updates or update < args.updates:
            update += 1
            if args.stall_exit > 0:  # armed again every update: see --stall-exit
                faulthandler.dump_traceback_later(args.stall_exit, exit=True)
            shaping = shaping_at(update, args.shaping, args.shaping_updates)
            X = np.zeros((T, N, self.in_n), np.float32); P = np.zeros((T, N, self.priv_n), np.float32)
            M = np.zeros((T, N, sum(self.heads)), np.int8); A = np.zeros((T, N, len(self.heads)), np.int64)
            LP = np.zeros((T, N), np.float32); R = np.zeros((T, N), np.float32); OWN = np.full((T, N), -1, np.int8)
            TE = np.zeros((T, N), bool); TR = np.zeros((T, N), bool)
            if self.pool.ids and self.args.pool_slots:
                self.slots = [self.pool.sample() for _ in range(self.args.pool_slots)]
            tu = time.perf_counter()
            clock = {"env": 0.0, "act": 0.0, "trace": 0.0}  # where an update's wall time goes (seconds)
            for t in range(T):
                if args.hide_opp_build:  # a row starting a fight draws again whether it sees the opponent's build
                    self.hidden[prev_done] = self.rng.random(int(prev_done.sum())) < args.hide_opp_build
                    obs = hide_opp_build(obs, self.opp_cols, self.hidden)
                x0, m = flat(self.contract, obs, info["mask"])
                self.hist.see(x0, prev_done)
                x = self.view(self.hist)
                c0 = time.perf_counter()
                acts, logp = self.actions(x, m, obs, info["mask"])
                clock["act"] += time.perf_counter() - c0
                self.hist.did(acts)
                X[t], P[t], M[t], A[t], LP[t] = x, info["privileged"], m, acts, logp
                OWN[t] = np.where(prev_done, -1, self.owners())
                pre_p = info["privileged"]
                c0 = time.perf_counter()
                sent = acts
                if self.react is not None:  # what lands this tick: the choices of d ticks ago; a row starting over draws a new d
                    sent = self.react.send(acts)
                    self.react.reset(np.flatnonzero(prev_done))
                obs, rew, term, trunc, info = self.env.step(sent)
                rew, term, trunc = timed_out(rew, term, trunc, np.asarray(info["left"], np.float32), args.timeout_reward, args.timeout_loss)
                rew = food_on_death(rew, term, info["success"], np.asarray(info["food_left"], np.float32), args.food_term)
                clock["env"] += time.perf_counter() - c0
                c0 = time.perf_counter()
                R[t] = rew + shaping * (info["dealt"] - info["taken"]) / 90.0
                if args.prayer_reward or args.freeze_reward or args.no_prayer_penalty:
                    R[t] += macro_terms(info["shape"], args.prayer_reward, args.freeze_reward, args.no_prayer_penalty)
                TE[t], TR[t] = term, trunc
                self.trace(x, pre_p, obs, info, acts, prev_done, update)  # the view starts with this tick's observation
                clock["trace"] += time.perf_counter() - c0
                for pair in np.flatnonzero((term | trunc)[0::2] & ~prev_done[0::2]):
                    self.record(pair, info)
                    self.finish(pair, info)
                    self.assign(pair)
                prev_done = term | trunc
            total += T * N
            if self.rnorm is not None:
                R = self.rnorm(R, TE | TR)
            tl = time.perf_counter()
            with torch.no_grad():
                xl, _ = flat(self.contract, obs, info["mask"])
                peek = History(N, self.obs_n, self.heads, args.history)  # the next step's input, without moving the real one
                peek.buf, peek.pending = self.hist.buf.copy(), self.hist.pending.copy()
                peek.see(xl, prev_done)
                xn, pn, own_now = self.view(peek), info["privileged"].astype(np.float32), self.owners()
                V = np.zeros((T, N), np.float32); last = np.zeros(N, np.float32)
                VO, LO = valuers(OWN, TR, own_now)
                for i, l in enumerate(self.learners.values()):
                    sel = VO == i
                    if sel.any():
                        V[sel] = l.net.value(self.t(X[sel]), self.t(P[sel].astype(np.float32))).cpu().numpy()
                    now = LO == i
                    if now.any():
                        last[now] = l.net.value(self.t(xn[now]), self.t(pn[now])).cpu().numpy()
            ADV = gae(R, V, last, TE, TR, args.gamma, args.lam)
            # self-prediction pairs: a step and the same row's next step, within one fight and one trainer
            if args.spr:
                NX = np.concatenate([X[1:], xn[None]], 0)
                NV = ~(TE | TR) & (np.concatenate([OWN[1:], own_now[None]], 0) == OWN)
            else:
                NX, NV = X, np.zeros((T, N), bool)
            kick = args.kick * max(0.0, 1.0 - (update - 1) / max(1, args.kick_updates)) if self.teacher is not None else 0.0
            stats: dict = {"kick": round(kick, 4)} if self.teacher is not None else {}
            for i, l in enumerate(self.learners.values()):
                sel = OWN == i
                st = self.update(l, X[sel], P[sel], M[sel], A[sel], LP[sel], ADV[sel], (ADV + V)[sel], NX[sel], NV[sel], kick)
                if args.redo_every and update % args.redo_every == 0 and sel.any():
                    st["dormant"] = round(redo(l.net, self.t(X[sel][:4096])), 4)
                l.adapt(update, st.get("ent"))
                if l is self.main:
                    stats |= st
                else:
                    stats.setdefault("league", {})[l.name] = {"ent": st.get("ent"), "ent_coef": round(l.ent_coef, 5), "age": update - l.born,
                                     "win": round(float(np.mean(l.games[-args.x_window:])), 3) if l.games else None, "games": len(l.games)}
            clock["learn"] = time.perf_counter() - tl
            stats["clock"] = {k: round(v, 1) for k, v in clock.items()}
            if update % CHAPTER == 0:
                self.rec.chapter_end(update)
            if update % args.ckpt_every == 0:
                self.save_actor(self.main.net, self.out / "checkpoints" / f"u{update:05d}.pt", update)
            if update % args.snapshot_every == 0:
                self.snapshot(name_of(update), self.main.net, update, keep=update % args.milestone_every == 0)
            self.retire(update)
            self.sync_acting()
            if update % 25 == 0 and (lad := self.plateau()):
                stats["ladder"] = lad
            if update % 25 == 0:
                self.find_written()
            self.log(update, shaping, stats, T * N / (time.perf_counter() - tu), total / (time.perf_counter() - t0))
            if update % args.save_every == 0 or update == args.updates:
                self.save(update)
            if args.stop_on_plateau and stats.get("ladder", {}).get("plateau"):
                self.save(update)
                (self.out / "plateau.json").write_text(json.dumps({"update": update, **stats["ladder"]}))
                log.info("plateau at %d: %s; stopping for the next stage", update, stats["ladder"])
                break
        self.env.close()

    def update(self, l: Learner, x, p, m, a, logp_old, adv, ret, nx, nv, kick: float = 0.0) -> dict:
        """PPO epochs over one learner's steps; with [kick] the KL to the teacher, with --spr the self-prediction loss
        over the steps whose next step [nx] is the same fight's ([nv])."""
        args = self.args
        n = len(x)
        if n == 0:
            return {}
        x, p, m, a, nx, nv = map(self.t, (x, p.astype(np.float32), m, a, nx, nv))
        logp_old, adv, ret = map(self.t, (logp_old, adv.astype(np.float32), ret.astype(np.float32)))
        adv = (adv - adv.mean()) / (adv.std() + 1e-8)
        spr = args.spr if hasattr(l.net, "spr_loss") else 0.0
        out: dict[str, list] = {"pi": [], "v": [], "ent": [], "kl": [], "teacher_kl": [], "spr": [], "human_bc": []}
        people = getattr(self, "human_rows", None) if getattr(args, "human_bc", 0.0) and l.name == MAIN else None
        heads = []  # each minibatch's mean entropy per head, to see whether one head (attack) collapses
        # --ent-floor head=h,...: a head's mean entropy held up to h, so an option it draws rarely (boss_hour's leave) is
        # not shut before its return is seen. The hinge is relative (1 - entropy / h): an absolute one held nothing, a
        # rare option's entropy moving too little with its logit (boss-hour-7's first seed: 0.0057 to 0.0001 by update 17)
        floors = [(self.head_names.index(k), float(v)) for k, v in (f.split("=") for f in getattr(args, "ent_floor", "").split(",") if f)]
        for _ in range(args.epochs):
            for idx in torch.randperm(n, device=self.dev).split(args.minibatch):
                lp, ents = l.net.evaluate(x[idx], m[idx], a[idx])
                ent = ents.sum(-1)
                ratio = (lp - logp_old[idx]).exp()
                pi = -torch.min(ratio * adv[idx], ratio.clamp(1 - args.clip, 1 + args.clip) * adv[idx]).mean()
                v = l.net.value_loss(x[idx], p[idx], ret[idx])
                loss = pi + args.vf * v - l.ent_coef * ent.mean()
                for i, h in floors:
                    loss = loss + torch.relu(1 - ents[:, i].mean() / h)
                if kick > 0:
                    with torch.no_grad():
                        t = self.teacher.logits(x[idx][:, :self.teacher.actor[0].in_features] if self.teacher.arch == "mlp" else x[idx], m[idx])
                    tk = kick_kl(t, l.net.logits(x[idx], m[idx]), self.heads).mean()
                    loss = loss + kick * tk
                    out["teacher_kl"].append(tk.item())
                if spr > 0 and nv[idx].any():
                    j = idx[nv[idx]]
                    sp = l.net.spr_loss(x[j], a[j], nx[j])
                    loss = loss + spr * sp
                    out["spr"].append(sp.item())
                if people is not None:  # P5: that much of the people's own heads' likelihood, a minibatch of their rows
                    j = torch.randint(len(people[0]), (min(len(idx), len(people[0])),), device=self.dev)
                    bc = -l.net.evaluate(people[0][j], people[1][j], people[2][j])[0].mean()
                    loss = loss + args.human_bc * bc
                    out["human_bc"].append(bc.item())
                l.opt.zero_grad(); loss.backward()
                nn.utils.clip_grad_norm_(l.net.parameters(), 0.5)
                l.opt.step()
                out["pi"].append(pi.item()); out["v"].append(v.item()); out["ent"].append(ent.mean().item())
                out["kl"].append((logp_old[idx] - lp).mean().item())
                heads.append(ents.detach().mean(0).cpu().numpy())
        if hasattr(l.net, "observe"):  # the macro net's normalisers take in the rollout after the update, as Naton1's
            l.net.observe(x, p)
        ent_heads = dict(zip(self.head_names, np.round(np.mean(heads, 0), 4).tolist()))
        return {k: round(float(np.mean(v)), 4) for k, v in out.items() if v} | {"samples": n, "ent_heads": ent_heads}

    def log(self, update: int, shaping: float, stats: dict, sps: float, sps_all: float) -> None:
        row = {"update": update, "time": round(time.time()), "shaping": round(shaping, 4), "ent_coef": round(self.main.ent_coef, 5),
               "steps_per_s": round(sps), "steps_per_s_all": round(sps_all), **stats}
        for kind, rs in self.results.items():
            w = rs[-self.args.window:]
            row[kind] = {"episodes": len(rs), "win": round(sum(r == "win" for r, _, _ in w) / len(w), 3),
                         "loss": round(sum(r == "loss" for r, _, _ in w) / len(w), 3), "timeout": round(sum(r == "timeout" for r, _, _ in w) / len(w), 3),
                         "steps": round(float(np.mean([s for _, s, _ in w]))), "left_on_win": round(float(np.mean([l for r, _, l in w if r == "win"] or [0])), 3)}
        row["pool_size"] = len(self.pool.ids)
        row["milestones"] = len(self.pool.keep)
        with open(self.out / "metrics.jsonl", "a") as f:
            f.write(json.dumps(row) + "\n")
        log.info("%s", json.dumps(row))


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--urls", nargs="+", required=True)
    ap.add_argument("--agents", type=int, default=64, help="players a world (pairs: half that)")
    ap.add_argument("--task", default="duel_pure")
    ap.add_argument("--player", default="duel")
    ap.add_argument("--out", required=True)
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--updates", type=int, default=500, help="the update to stop at (0: never)")
    ap.add_argument("--stall-exit", type=float, default=900, help="seconds without an update after which the trainer writes every thread's stack to its log and exits "
                    "with status 1 (0: never). Trainers have hung spinning in a copy off the GPU while the host built or tested; "
                    "pool.sh starts a trainer so that such an exit starts it again, and it resumes from its last save")
    ap.add_argument("--timeout-reward", type=float, default=0.0, help="a duel out of ticks ends there, each side scoring this x "
                    "(its share left - its opponent's), as the ladder decides it; 0: truncated and bootstrapped, as before")
    ap.add_argument("--timeout-loss", type=float, default=0.0, help="a duel out of ticks ends there and each side also scores "
                    "-this (1.0: the loss a death gives; the ladder's rule)")
    ap.add_argument("--resume", action="store_true", help="carry on from --out's latest.pt: weights, optimisers, pool, exploiters")
    ap.add_argument("--init", default=None, help="the main policy starts from these weights (a latest.pt or a checkpoint)")
    ap.add_argument("--pool-seed", default=None, help="a folder of checkpoints that join the pool as milestones at the start")
    ap.add_argument("--steps", type=int, default=128, help="steps (ticks) per env per update")
    ap.add_argument("--lr", type=float, default=3e-4)
    ap.add_argument("--gamma", type=float, default=0.995)
    ap.add_argument("--lam", type=float, default=0.95)
    ap.add_argument("--clip", type=float, default=0.2)
    ap.add_argument("--vf", type=float, default=0.5)
    ap.add_argument("--ent", type=float, default=0.01)
    ap.add_argument("--ent-final", type=float, default=None, help="the entropy bonus falls linearly to this over --ent-updates (default: constant)")
    ap.add_argument("--ent-updates", type=int, default=1000)
    ap.add_argument("--ent-target", type=float, default=None, help="hold entropy near this instead of a schedule: the bonus adapts")
    ap.add_argument("--ent-adapt", type=float, default=0.05, help="how fast the bonus adapts to --ent-target")
    ap.add_argument("--history", type=int, default=1, help="ticks the actor sees: this one and the k-1 before it, with its actions on them")
    ap.add_argument("--epochs", type=int, default=4)
    ap.add_argument("--minibatch", type=int, default=4096)
    ap.add_argument("--self-frac", type=float, default=0.5, help="of the main policy's pairs, the share fighting itself")
    ap.add_argument("--baseline-frac", type=float, default=0.125, help="pairs that fight the scripted baseline (evaluation only)")
    ap.add_argument("--shaping", type=float, default=0.1, help="damage-difference shaping at the start (x (dealt - taken) / 90: 0.25 is "
                    "+-0.25 a 90-hitpoint pool)")
    ap.add_argument("--shaping-updates", type=int, default=150, help="updates the shaping fades to nothing over; 0: it never fades")
    ap.add_argument("--food-term", type=float, default=0.0, help="at a kill the winner gains this x the loser's share of food left, "
                    "the loser loses this x its own (0: off)")
    ap.add_argument("--prayer-reward", type=float, default=0.0, help="Naton1's prayer terms (duel_macro): +this for each swing met with the "
                    "right protection and each of this side's off the opponent's, -this for each the other way, weighted by attack speed / 5 (Naton1: 0.025)")
    ap.add_argument("--freeze-reward", type=float, default=0.0, help="Naton1's freeze terms (duel_macro): +this a tick of freeze put on the "
                    "opponent, -this a tick put on this side (Naton1: 0.004 falling to 0.003)")
    ap.add_argument("--no-prayer-penalty", type=float, default=0.0, help="Naton1's (duel_macro): -this a step with no prayer points left (Naton1: 0.01)")
    ap.add_argument("--norm-reward", action="store_true", help="rewards divided by the running deviation of the discounted return, "
                    "held within +-5 (Naton1's); its state is saved with the run")
    ap.add_argument("--engage", action="store_true", help="forced engagement (env_reset engage): a side whose attack is due cannot "
                    "pick attack none, a step away or a farcast walk, and its steps stay in the fight zone")
    ap.add_argument("--reaction-ms", type=float, default=0.0, help="a person's reaction time (rs_rl.latency): each fight every row's clicks "
                    "land d ticks after the observation they were chosen on, d = floor(ms / 600) with ms drawn lognormally around this mean "
                    "(800: latency.HUMAN, 26%% of fights 0 ticks, 65%% 1, 9%% 2); the nets also read what they chose that has not landed. 0: off")
    ap.add_argument("--reaction-jitter", type=float, default=0.35, help="the reaction time's lognormal sigma")
    ap.add_argument("--reaction-cap", type=int, default=3, help="the most ticks a reaction delay takes (and the pending actions the nets read)")
    ap.add_argument("--snapshot-every", type=int, default=10)
    ap.add_argument("--milestone-every", type=int, default=100, help="snapshots that stay in the pool for good")
    ap.add_argument("--pool-slots", type=int, default=4, help="pool versions drawn an update for its fights (0: one drawn a fight)")
    ap.add_argument("--pool-size", type=int, default=40, help="the newest snapshots kept besides the milestones")
    ap.add_argument("--flip", type=int, default=1, help="draw each fight's seats at random (0: the learner always on the even row)")
    ap.add_argument("--exploiters", type=int, default=0, help="policies trained only against the current main one")
    ap.add_argument("--written-from", default=None, help="a run whose ladder's best written bots (<run>/bots, w:<name>) are opponents of a share of the pairs")
    ap.add_argument("--written-frac", type=float, default=0.0625, help="the share of pairs that fight them (with --written-from)")
    ap.add_argument("--written-top", type=int, default=3, help="how many of the best-rated written bots are opponents")
    ap.add_argument("--scripted-frac", type=float, default=0.0, help="the share of pairs that fight a Duel Arena bot the server plays (its kit, "
                    "levels, style and competence drawn per fight under the task's rules); the main policy learns from its own side")
    ap.add_argument("--scripted-maxed", type=float, default=0.0, help="the share of the scripted pairs whose bot is a maxed main (99 in every "
                    "combat stat, the top tier's gear), as the live world's residents duel the champions")
    ap.add_argument("--hide-opp-build", type=float, default=0.0, help="the share of fights (drawn per row) whose kit entry shows no "
                    "opponent build, as a live champion sees a resident in their own gear (Duel.own): the opponent read by its levels and gear")
    ap.add_argument("--maxed-pure", type=float, default=0.0, help="the share of the maxed scripted pairs whose learner is fixed to the pure "
                    "kit, kept over its restarts (env_reset kits): the live pure's fight with the residents; the rest draw their kit")
    ap.add_argument("--attack-speed", type=float, default=0.0, help="every duel at this attack speed (env_reset attack_speed; 2: the live "
                    "world's Express dial, where the champions fight; 0: the worlds' own dial)")
    ap.add_argument("--humans", default=None, help="P5: a folder of people's play against the champions: clones <person>.pt (rs_rl.clone), "
                    "opponents h:<person> with --human-frac, and the recorded rows (rows/, copied from the live world's logs/people) for --human-bc; macro space only")
    ap.add_argument("--human-frac", type=float, default=0.0, help="the share of pairs that fight a clone of a person's play (with --humans); "
                    "the main policy learns from its own side, as against the written and scripted bots")
    ap.add_argument("--human-bc", type=float, default=0.0, help="weight of a behaviour-cloning term toward the people's own heads in the main "
                    "policy's loss (with --humans; 0: off, the policy fights the clones without being pulled toward them)")
    ap.add_argument("--x-pairs", type=int, default=8, help="pairs each exploiter fights on")
    ap.add_argument("--x-window", type=int, default=200, help="fights an exploiter's rate against main is over")
    ap.add_argument("--x-win", type=float, default=0.6, help="the rate at which an exploiter retires into the pool")
    ap.add_argument("--x-min", type=int, default=50, help="updates an exploiter trains at least")
    ap.add_argument("--x-max", type=int, default=400, help="updates an exploiter trains at most")
    ap.add_argument("--save-every", type=int, default=25)
    ap.add_argument("--ckpt-every", type=int, default=50, help="updates between the checkpoints the arena's ladder plays")
    ap.add_argument("--plateau-window", type=int, default=400, help="updates the ladder's recent best is taken over")
    ap.add_argument("--plateau-gain", type=float, default=25.0, help="rating gain over a window under which the run has plateaued")
    ap.add_argument("--plateau-games", type=int, default=40, help="ladder games a checkpoint needs to count")
    ap.add_argument("--stop-on-plateau", action="store_true", help="save and stop at a plateau (plateau.json), for the next stage to start from")
    ap.add_argument("--window", type=int, default=200, help="episodes the logged rates are over")
    ap.add_argument("--threads", type=int, default=4)
    ap.add_argument("--arch", default="mlp", choices=["mlp", "v2", "macro"], help="v2: a GRU over the history's ticks, residual blocks, a distributional "
                    "value; macro (duel_macro): Naton1's normalised 512x2 MLPs and autoregressive heads under the space's dependencies")
    ap.add_argument("--width", type=int, default=128, help="the v2 net's width, the macro net's trunk and critic (Naton1: 512)")
    ap.add_argument("--batch-act", type=int, default=1, help="a step's v2 nets drawn from in one call over all their rows (0: each net its own)")
    ap.add_argument("--act-device", default="cpu", help="where each step's acting runs (its batches are small: cpu beside a busy GPU)")
    ap.add_argument("--device", default="cpu", help="the nets' device: cpu, or cuda (pool.sh train then runs the container with the GPU)")
    ap.add_argument("--teacher", default=None, help="kickstart: a latest.pt or checkpoint the main policy is pulled toward at first (any architecture)")
    ap.add_argument("--kick", type=float, default=1.0, help="the teacher's KL weight at the start")
    ap.add_argument("--kick-updates", type=int, default=300, help="updates the teacher's weight fades to nothing over")
    ap.add_argument("--redo-every", type=int, default=0, help="updates between ReDo's resets of dormant units (0: never)")
    ap.add_argument("--spr", type=float, default=0.0, help="the self-prediction loss's weight (v2 only)")
    args = ap.parse_args()
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    faulthandler.register(signal.SIGUSR1, all_threads=True)  # kill -USR1 <pid>: every thread's stack in train.log (pool.sh watch asks before it restarts a stalled run)
    if args.stall_exit > 0:
        faulthandler.dump_traceback_later(args.stall_exit, exit=True)
    torch.set_num_threads(args.threads)
    # the cpu's nets (acting) without oneDNN: the host's aarch64 torch spends about 1 ms in it on every linear whatever
    # its size and 20 ms on a fused GRU, which made acting most of an update (a step's acting at 192 rows,
    # v2 63 -> 12 ms, macro 240 -> 15 ms); the GPU's learning does not use it
    torch.backends.mkldnn.enabled = False
    # no argument checks on every Categorical (a sync with the GPU each in the update, a tenth of the acting): the
    # logits and actions are the trainer's own
    torch.distributions.Distribution.set_default_validate_args(False)
    Trainer(args).train()


if __name__ == "__main__":
    main()
