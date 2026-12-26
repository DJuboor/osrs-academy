"""One policy for every fight: the entity net (rs_rl.moe) trained with PPO on duels and boss
trips at once, every batch mixing both, started by distilling our own specialists.

Two groups of worlds step together, one act for all their rows:
- duels (`--duel-urls`, duel_macro_mixed: every build, under a person's reaction time as duel-macro-mixed-1 trained):
  each pair's other seat is a specialist checkpoint (`--duel-pool`, frozen), the entity policy itself (both seats
  train) or, on a fixed `--scripted-frac` of pairs, the server's Duel Arena bot; rewards as duel-macro-mixed-1's (the
  kill, damage shaping, food on death, Naton1's prayer, freeze and no-prayer terms, a timeout a loss for both);
- boss trips (`--boss-urls`, boss_pvm1 trips: one kit until death, kill after kill; or the PvM track's boss_seat_hour,
  an hour from a bank on a drawn seat-like character, `--boss-account`): the world's reward with boss-pvm-1's dense terms;
- survival fights (`--surv-urls`, pvm_survival's jad, caves_late or corp): as the caves runs train (the world's reward,
  damage shaping, a timeout a loss).

The policy reads only the entity space; the worlds serve their own spaces and rs_rl.entity maps both ways. No task
label goes in: what routes the experts is what the tokens say.

Distillation (kickstarting, Schmitt et al. 2018, with the teacher's joint distribution through samples): on every
row the entity policy plays, its task's specialist (`--duel-teacher`, `--boss-teacher`) draws `--teacher-samples`
actions from its own observation, mapped into the entity space, and the loss adds `--distill` x their negative log
likelihood under the student (the cross-entropy to the teacher's joint distribution over the heads, whatever either
factorises), held for `--distill-hold` updates and falling to `--distill-floor` by `--distill-updates` (0: pure PPO after).

Attack speed (`--attack-speeds 1 2`): the duel world's sets fight at each speed in turn, `--speed-every` updates each
(env_reset's attack_speed; 2 is the live world's Express dial), each with its own teacher (`--speed-teacher 2=<path>`:
duel-macro-mixed-2, which trains at 2), so one policy learns both clocks; the duel results are logged by speed.

Own past versions (`--self-pool`, as rs_rl.duel's league): every `--snapshot-every` updates the policy joins a pool of
opponents (the newest `--pool-size`, every `--milestone-every`th kept for good) sampled by quality (ppo.OpponentPool), so
a run with no specialist checkpoint to fight (the teacher-free arm) meets its own past as duel-macro-mixed-1 did; a pair
that does not self-play fights one of `--pool-slots` versions drawn for the update. `--scripted-maxed` of the scripted
pairs fight the maxed main and `--maxed-pure` of those fix the learner to the pure kit, as rs_rl.duel's.

Budget (`--budget-samples`): the run stops once the policy's own samples (the rows it played and learned from, every
group's) reach it, and keeps a checkpoint as each of `--marks` of it is passed (marks.jsonl: the update and each group's
samples so far).

Lessons (`--lessons`, R8): the boss group goes from easy to hard as the specialists did (LESSONS), from a
single Graardor fight to the ten-boss hour. A lesson passes when the mean over its bosses of each boss's kills an
episode (over its own last `--lesson-window` / bosses episodes) reaches its bar and every boss reaches `--lesson-floor` of
it; with `--lesson-weights` its bosses are drawn favouring the weak ones (draw_shares: a fresh episode of a boss drawn
above its share is started again). The stage, each boss's kills and draw share are in every metrics row and latest.pt.

Run with the train group: uv run --group train python -m rs_rl.unified --duel-urls ... --boss-urls ... --out <dir>
"""
from __future__ import annotations

import argparse
import copy
import faulthandler
import json
import logging
import math
import pathlib
import time
from collections.abc import Callable
from concurrent.futures import ThreadPoolExecutor

import numpy as np
import torch
from torch import nn

from .boss import dense, eval_actor, timeout_as_loss
from .duel import flat, food_on_death, layout, load_actor, save_whole, timed_out
from .entity import ACTORS, CAP, HOLDS, MINI, NAMES, OPTIONS, SIZES, STAY_ATTACKS, STAY_KIND, STAYS, Entity, _cols, kind_of, pad, pending, staying
from .env import RsSharedVectorEnv, for_task, load_contract
from .kernel import KernelBountyEnv, KernelCastleWarsEnv, KernelClanWarsEnv, KernelDuelEnv, KernelFogEnv, KernelPitEnv, KernelStealingCreationEnv, KernelWildEnv
from .latency import Latency, Reaction
from .moe import EntityNet, Hold, build, current, flat_width, split_widths, widen
from .ppo import OpponentPool, RewardNorm, gae, macro_terms

log = logging.getLogger("rs_rl.unified")
DUEL_TASK, BOSS_TASK = "duel_macro_mixed", "boss_pvm1"
ME, SPEC, SELF, SCRIPTED, VER = "me", "spec", "self", "scripted", "ver"


# Every combat space, in the order the union was grown (a space's new columns after those before it): the duel's,
# boss_pvm1's, boss_trip's familiar, the seat's risk and leave, the hour's hour and bank, pvm_survival's (jad's task).
COMBAT = ("boss_pvm1", "boss_trip", "boss_seat", "boss_seat_hour", "boss_hour", "jad")


# The boss lessons, easiest first: the specialists' path from random init (boss-graardor-3 on one
# general's fights, boss-gwd and boss-pvm-1 on several, boss-trip-1 trips, boss-trip-2 with a familiar, boss-seat on
# drawn characters, then the hour) in the tasks the entity union maps. Each: its task, a trip or single fights, the boss
# fixed or drawn, whether the run's character (--boss-account, --familiar) plays it, a timeout's loss (single fights 1.0
# as the specialists': boss-graardor-1 ran the clock out; a trip out of ticks is its end) and the bar of mean kills an
# episode that passes it: half the single fights won (rs_rl.boss's curriculum bar), trips above the scripted loop's
# (about 1 a trip plain, 2.4 with a yak), the seat's on weaker drawn characters. The last has no bar.
FIVE = ("graardor", "zilyana", "kreearra", "kril", "kq")  # boss_pvm1's, boss_trip's and boss_seat's draw
TEN = FIVE + ("dks", "mole", "chaos", "kbd", "corp")  # the hour's
LESSONS: list[dict] = [
    {"name": "graardor", "task": "boss_pvm1", "trip": False, "general": "graardor", "bosses": ("graardor",), "seat": False, "timeout_loss": 1.0, "bar": 0.5},
    {"name": "five", "task": "boss_pvm1", "trip": False, "general": None, "bosses": FIVE, "seat": False, "timeout_loss": 1.0, "bar": 0.5},
    {"name": "trips", "task": "boss_pvm1", "trip": True, "general": None, "bosses": FIVE, "seat": False, "timeout_loss": 0.0, "bar": 1.5},
    {"name": "familiar", "task": "boss_trip", "trip": True, "general": None, "bosses": FIVE, "seat": False, "timeout_loss": 0.0, "bar": 2.5},
    {"name": "seat", "task": "boss_seat", "trip": True, "general": None, "bosses": FIVE, "seat": True, "timeout_loss": 0.0, "bar": 2.0},
    {"name": "hour", "task": "boss_seat_hour", "trip": False, "general": None, "bosses": TEN, "seat": True, "timeout_loss": 0.0, "bar": None},
]


def kills(r: dict) -> float:
    return r.get("kills", int(r.get("killed", 0)))


def lesson_rates(results: list[dict], stage: int, units: tuple[str, ...], window: int, key: str = "general",
                 value: Callable[[dict], float] = kills) -> dict[str, tuple[float, int]]:
    """Each of lesson [stage]'s [units] (a boss, or a duel's opponent: the result's [key]): the mean of [value] (kills an
    episode, or a duel's score) over its own last [window] / len(units) results of the lesson, and how many there were.
    The boss lessons here and the duel lessons in rs_rl.fast are measured and passed by these two."""
    per = max(1, window // len(units))
    out = {}
    for u in units:
        vs = [value(r) for r in results if r.get("stage") == stage and r.get(key) == u][-per:]
        out[u] = (float(np.mean(vs)) if vs else 0.0, len(vs))
    return out


def passed(results: list[dict], stage: int, window: int, bar: float | None, units: tuple[str, ...], floor: float = 0.0, key: str = "general",
           value: Callable[[dict], float] = kills) -> bool:
    """Whether lesson [stage] is passed: every one of its [units] has its own window full (lesson_rates), the mean of their
    rates is at [bar] or more, and each one's at [floor] x [bar] or more (one boss unlearnt holds the lesson: the smoke
    passed the five on the mean with Kree'arra at 0.00); a lesson without a bar never is."""
    if bar is None:
        return False
    rates = lesson_rates(results, stage, units, window, key, value)
    per = max(1, window // len(units))
    return (all(n >= per for _, n in rates.values()) and float(np.mean([k for k, _ in rates.values()])) >= bar
            and all(k >= floor * bar for k, _ in rates.values()))


def draw_shares(rates: dict[str, float], least: float = 0.1) -> dict[str, float]:
    """The share of a lesson's draws each boss gets from its kills an episode: even at the bosses' mean, rising as it falls
    below (a boss at 0 with the rest at the mean weighs 3), falling above, and none under [least] of its even share."""
    mean, n = float(np.mean(list(rates.values()))), len(rates)
    w = {b: max(0.0, 1.0 + 2.0 * (mean - k) / max(mean, 0.05)) for b, k in rates.items()}
    total = sum(w.values())
    p = {b: max(v / total if total > 0 else 1.0 / n, least / n) for b, v in w.items()}
    total = sum(p.values())
    return {b: round(v / total, 4) for b, v in p.items()}


def spaces(contract: dict, duel_task: str = DUEL_TASK, boss_task: str = BOSS_TASK, *more: str) -> dict[str, dict]:
    """The source spaces the entity space is built over, by space name: the duel's and every combat space of COMBAT
    (always, so the union keeps its columns in the order every checkpoint was trained on), and the tasks' when one is
    yet another: one union, whichever task runs, so every checkpoint loads into it (moe.widen grows the narrower ones)."""
    out = {}
    known = [t["name"] for t in contract["tasks"]]
    for task in dict.fromkeys(t for t in (duel_task, *COMBAT, boss_task, *more) if t in known):
        c = for_task(contract, task)
        out[c["task"]["space"]] = c
    return out


def to_flat(tok: dict[str, np.ndarray]) -> np.ndarray:
    """Source.tokens' arrays as the net's flat rows (entity.layout's order, for the source's own actor tokens)."""
    n = len(tok["self"])
    return np.concatenate([tok["self"], tok["actor"].reshape(n, -1), tok["item"].reshape(n, -1), tok["area"], tok["pending"],
                           tok["present"].astype(np.float32)], 1)


def schedule(update: int, coef: float, hold: int, end: int, floor: float = 0.0) -> float:
    """[coef] for the first [hold] updates, then falling linearly to [floor] at [end] and held there."""
    if update <= hold:
        return coef
    return max(floor, coef * max(0.0, 1.0 - (update - hold) / max(1, end - hold)))


class Teacher:
    """A specialist's actor on its own space: [k] draws a row, mapped into the entity space."""

    def __init__(self, path: str, contract: dict, src, k: int):
        ck = torch.load(path, map_location="cpu", weights_only=False)
        if "actor" not in ck:  # a run's latest.pt: its main policy's net
            ck = {"actor": {n[len("actor."):]: v for n, v in ck["main"]["net"].items() if n.startswith("actor.")}, "layout": ck["layout"],
                  "arch": ck.get("arch", "macro"), "width": ck.get("width", 512), "history": ck.get("history", 1)}
        # a boss checkpoint carried into an appended layout (boss_seat into the hour's columns at 0), one trained under
        # reaction delays with its pending block (boss-seat-2-react); a duel one widened by load_actor
        lay = layout(contract) | ({"reaction": ck["layout"]["reaction"]} if (ck.get("layout") or {}).get("reaction") else {})
        self.net = load_actor(ck, layout(contract))[0] if src.kind == "duel" else eval_actor(ck, lay)
        self.reaction = int(getattr(self.net, "reaction", 0))
        self.contract, self.src, self.k = contract, src, k

    @torch.no_grad()
    def draws(self, x: np.ndarray, m: np.ndarray, obs: dict) -> np.ndarray:
        """(N, k, 8) union actions drawn from the teacher on its inputs [x] (with its pending actions, if it reads them)."""
        n = len(x)
        a = self.net.act(torch.from_numpy(np.tile(x, (self.k, 1))), torch.from_numpy(np.tile(m, (self.k, 1))))[0].numpy()
        u = self.src.from_source(a, {key: np.tile(v, (self.k,) + (1,) * (v.ndim - 1)) for key, v in obs.items()})
        return u.reshape(self.k, n, -1).transpose(1, 0, 2)


class Group:
    """One kind of world: its env, its source mapping, and what the trainer needs from its rows each step."""

    def __init__(self, tr: "Trainer", name: str, env: RsSharedVectorEnv, src, teacher: Teacher | None):
        self.tr, self.name, self.env, self.src, self.teacher = tr, name, env, src, teacher
        self.n = env.num_envs
        self.contract = env.contract
        self.heads = [h["n"] for h in self.contract["actions"]["heads"]]
        self.prev_done = np.zeros(self.n, bool)
        self.rnorm = RewardNorm(self.n, tr.args.gamma) if tr.args.norm_reward else None
        self.results: list = []
        self.timing = {"world": 0.0, "others": 0.0}  # this update's seconds in the world's step and the other seats' acting

    def reset(self, seed: int) -> None:
        self.obs, self.info = self.env.reset(seed=seed)

    def mine(self) -> np.ndarray:
        """The rows the entity policy plays this step (bool)."""
        return np.ones(self.n, bool)

    def pending_union(self) -> np.ndarray | None:
        return None

    def inputs(self) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
        """Every row's flat entity input (laid out for the union's ACTORS, as every group's in one buffer), union mask and
        privileged block."""
        x = pad(to_flat(self.src.tokens(self.obs, self.pending_union())), self.src.ent.widths, ACTORS)
        return x, self.src.masks(self.info["mask"], self.obs), self.src.privileged(self.info["privileged"])

    def source_x(self) -> tuple[np.ndarray, np.ndarray]:
        return flat(self.contract, self.obs, self.info["mask"])

    def labels(self, rows: np.ndarray) -> np.ndarray | None:
        if self.teacher is None or not len(rows):
            return None
        x, m = self.source_x()
        sub = {k: v[rows] for k, v in self.obs.items()}
        return self.teacher.draws(x[rows], m[rows], sub)


class BossGroup(Group):
    """Boss trips, seats and hours, or the survival fights: every row the entity policy's, each on its track's own
    reward (the world's, plus [prayer] and [damage]'s dense terms; a timeout charged [timeout_loss]). With --pve-reaction,
    the duels' reaction model (one for every track): a delay drawn each episode from the duels' latency (0-2 ticks,
    mostly 1; --pve-delay fixes it), the actions landing that many ticks late, the delay and the actions on their way
    in the pending token, as a seat on a real-time world plays (Env.paced)."""

    def __init__(self, tr: "Trainer", name: str, env: RsSharedVectorEnv, src, teacher: Teacher | None, prayer: float = 0.0,
                 damage: float = 0.0, timeout_loss: float = 0.0):
        super().__init__(tr, name, env, src, teacher)
        self.prayer, self.damage, self.timeout_loss = prayer, damage, timeout_loss
        self.stage: int | None = None  # with --lessons, the lesson its episodes are of (each result tagged with it)
        self.shares: dict[str, float] | None = None  # with --lesson-weights, each boss's share of the draws (draw_shares)
        self.draws = np.random.default_rng(tr.args.seed + 13)
        self.react = None
        self.reaction(0)

    def reset(self, seed: int) -> None:
        super().reset(seed)
        self.prev_done = self.redraw(np.arange(self.n))

    def redraw(self, rows: np.ndarray) -> np.ndarray:
        """Of [rows], just started, those whose boss (the `general` entry) the world drew above its share: marked done,
        so the env starts them again at its next step and the world draws anew (the world draws evenly; a boss is kept
        with its share over the largest's, so the kept episodes go by the shares)."""
        out = np.zeros(self.n, bool)
        if not self.shares or "general" not in self.obs:
            return out
        cols = next(e["columns"] for e in self.contract["observation"] if e["name"] == "general")
        top = max(self.shares.values())
        for i in rows:
            b = next((c for k, c in enumerate(cols) if c in self.shares and self.obs["general"][i, k] > 0.5), None)
            if b is not None and self.draws.random() >= self.shares[b] / top:
                out[i] = True
        if out.any() and hasattr(self.env, "done"):
            self.env.done[out] = True
        return out

    def reaction(self, salt: int) -> None:
        """The reaction model on this group's heads (--pve-reaction), nothing on its way."""
        a = self.tr.args
        if a.pve_reaction:
            lat = Latency(inference_ms=a.reaction_ms, tick_ms=600.0, jitter=a.reaction_jitter)
            self.react = Reaction(self.n, self.heads, CAP, np.random.default_rng(a.seed + 11 + len(self.name) + salt), lat,
                                  fixed=None if a.pve_delay < 0 else a.pve_delay)
            self.uq: list[list[np.ndarray]] = [[] for _ in range(self.n)]

    def lesson(self, env: RsSharedVectorEnv, src, stage: int, timeout_loss: float) -> None:
        """Lesson [stage]'s env (its task's, or the same one with new settings) in place of the last, before a reset."""
        self.env, self.src, self.contract, self.stage, self.timeout_loss = env, src, env.contract, stage, timeout_loss
        self.heads = [h["n"] for h in self.contract["actions"]["heads"]]
        self.prev_done = np.zeros(self.n, bool)
        self.reaction(stage)

    def pending_union(self) -> np.ndarray | None:
        return pending(self.react.d, self.uq) if self.react else None

    def source_x(self) -> tuple[np.ndarray, np.ndarray]:
        """The teacher's input: a teacher trained under reaction delays also reads this group's delay and clicks on
        their way (rs_rl.boss.delayed's layout); without the reaction model it sees none on their way."""
        tc = self.teacher.contract if self.teacher else self.contract  # the teacher's own space: its entries of ours
        x, m = flat(tc, {e["name"]: self.obs[e["name"]] for e in tc["observation"]}, self.info["mask"])
        r = self.teacher.reaction if self.teacher else 0
        if r:
            p = self.react.pending(r) if self.react else np.zeros((self.n, Reaction.width(self.heads, r)), np.float32)
            x = np.concatenate([x, p], 1)
        return x, m

    def step(self, union: np.ndarray) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
        acts = self.src.to_source(union, self.obs)
        if self.react:  # what lands this step is what was chosen d steps ago; the union queue mirrors the reaction's
            sent = self.react.send(acts)
            for r in range(self.n):
                self.uq[r].append(union[r])
                if len(self.uq[r]) > self.react.d[r]:
                    self.uq[r].pop(0)
            fresh = np.flatnonzero(self.prev_done)
            self.react.reset(fresh)
            for r in fresh:
                self.uq[r] = []
            acts = sent
        c0 = time.perf_counter()
        self.obs, rew, term, trunc, self.info = self.env.step(acts)
        self.timing["world"] += time.perf_counter() - c0
        rew, term, trunc = timeout_as_loss(rew, term, trunc, self.timeout_loss)
        if self.prayer or self.damage:
            rew = rew + dense(self.info["infos"], self.prayer, self.damage, 0.0)
        for i in np.flatnonzero((term | trunc) & ~self.prev_done):
            fight = self.info["infos"][i].get("fight")
            if fight:
                self.results.append(fight | {"return": self.info["infos"][i].get("return", 0.0)} | ({"stage": self.stage} if self.stage is not None else {}))
        trunc = trunc | self.redraw(np.flatnonzero(self.prev_done))  # this step's fresh episodes, the boss drawn again where over its share
        self.prev_done = term | trunc
        return rew, term, trunc

    def stats(self, window: int) -> dict:
        """Over the last [window] episodes (with --lessons, of this lesson): kills, deaths and timeouts an episode, the
        return, and where the world prices them, the PvM league's scalar (rs_rl.league.pvm: kills less deaths' coins, an
        hour); by boss too."""
        results = self.results if self.stage is None else [r for r in self.results if r.get("stage") == self.stage]
        def cell(rs: list[dict]) -> dict:
            mean = lambda f: round(float(np.mean([f(r) for r in rs])), 3)  # noqa: E731
            out = {"episodes": len(rs), "kills": mean(lambda r: r.get("kills", int(r.get("killed", 0)))), "death": mean(lambda r: float(r.get("died", 0))),
                   "timeout": mean(lambda r: float(r.get("timeout", 0))), "return": mean(lambda r: r.get("return", 0.0))}
            if all("ticks" in r for r in rs):  # kills an hour of play (6000 ticks), every episode's ticks together
                out["kills_h"] = round(float(sum(r.get("kills", int(r.get("killed", 0))) for r in rs) * 6000 / max(sum(r["ticks"] for r in rs), 1)), 3)
            if all("deaths" in r for r in rs):  # the hour's deaths (died is only whether it ended in one)
                out["deaths"] = mean(lambda r: r["deaths"])
            if all("goal_left" in r for r in rs):  # pvm_survival: the share of the goal's (Jad's) hitpoints dealt
                out["goal_dealt"] = mean(lambda r: 1.0 - r["goal_left"])
            if all("fight_ticks" in r for r in rs):  # a team fight (boss_team): the kill's hitpoints still standing as the seat's episode ended
                out["boss_left"] = mean(lambda r: r["boss_left"])
            if all("drop_gp" in r and "gp_lost" in r for r in rs):
                out["pvm"] = mean(lambda r: (r["kills"] - r["gp_lost"] / max(r["drop_gp"], 1)) * 6000 / max(r["ticks"], 6000))
            return out
        rs = results[-window:]
        if not rs:
            return {}
        by = {g: cell([r for r in results if r.get("general") == g][-window:]) for g in sorted({r.get("general") for r in rs if r.get("general")})}
        return {"all": cell(rs), "by": by}


class DuelGroup(Group):
    """Duels in pairs (0-1, 2-3, ...) under a person's reaction time: the entity policy against a specialist checkpoint,
    itself, or (fixed pairs) the server's bot. Its clicks and its opponents' land d ticks after they were chosen."""

    def __init__(self, tr: "Trainer", name: str, env: RsSharedVectorEnv, src, teacher: Teacher | None, pool: dict[str, nn.Module], rng: np.random.Generator,
                 teachers: dict[float, Teacher] | None = None):
        super().__init__(tr, name, env, src, teacher)
        a = tr.args
        self.rng, self.pool = rng, pool
        self.speeds = list(a.attack_speeds)
        self.teachers = teachers or {}  # a teacher by attack speed; the default one for a speed without
        self.default_teacher, self.speed = teacher, 0.0
        for net in [*pool.values(), *([teacher.net] if teacher else []), *(t.net for t in self.teachers.values())]:
            if getattr(net, "reaction", 0) != CAP:
                raise ValueError(f"a duel checkpoint here reads {CAP} pending actions (duel-macro-mixed-1's), this one {getattr(net, 'reaction', 0)}")
        pairs = self.n // 2
        self.scripted = rng.permutation(pairs) < round(pairs * a.scripted_frac)
        sp = [p for p in range(pairs) if self.scripted[p]]
        maxed = set(sp[:round(len(sp) * a.scripted_maxed)])  # the maxed main, as the residents who duel the live champions
        pure = set(sorted(maxed)[:round(len(maxed) * a.maxed_pure)])  # the learner's side (the even row) fixed to the pure kit
        burst = set(sorted(maxed)[:round(len(maxed) * getattr(a, "scripted_burst", 0.0))])  # R22's burst role (the PvP league's burst column)
        env.scripted = [({"role": "main", "maxed": True} | ({"burst": True} if r // 2 in burst else {}) if r // 2 in maxed else True) if r % 2 and self.scripted[r // 2] else None
                        for r in range(self.n)]
        if pure:
            env.kits = ["pure" if r % 2 == 0 and r // 2 in pure else None for r in range(self.n)]
        self.vpool = OpponentPool(rng, size=a.pool_size) if a.self_pool else None
        self.versions: dict[str, nn.Module] = {}  # own versions in this update's slots or a fight under way, loaded from pool/
        self.slots: list[str] = []
        lat = Latency(inference_ms=a.reaction_ms, tick_ms=600.0, jitter=a.reaction_jitter) if a.reaction_ms > 0 else None
        self.react = Reaction(self.n, self.heads, CAP, np.random.default_rng(a.seed + 7), lat, fixed=None if lat else 0)
        self.uq: list[list[np.ndarray]] = [[] for _ in range(self.n)]
        self.side: list[tuple[str, str]] = [(ME, ME)] * pairs
        for p in range(pairs):
            self.assign(p)

    def assign(self, p: int) -> None:
        """A pair's next fight: its two seats (the entity policy's seat drawn at random against a checkpoint)."""
        a = self.tr.args
        if self.scripted[p]:
            self.side[p] = (ME, SCRIPTED)
        elif self.vpool is not None:
            if not self.vpool.ids or self.rng.random() < a.self_frac:
                self.side[p] = (ME, ME)
                return
            opp = f"{VER}:{self.opponent()}"
            self.side[p] = (ME, opp) if self.rng.random() < 0.5 else (opp, ME)
        elif not self.pool or self.rng.random() < a.self_frac:
            self.side[p] = (ME, ME)
        else:
            opp = f"{SPEC}:{self.rng.choice(sorted(self.pool))}"
            self.side[p] = (ME, opp) if self.rng.random() < 0.5 else (opp, ME)

    def opponent(self) -> str:
        """An own version for a fight: one of this update's --pool-slots draws from the pool by quality (a step runs a few
        nets, not one a fight)."""
        live = [v for v in self.slots if v in self.vpool.ids]
        if not live:
            live = self.slots = [self.vpool.sample() for _ in range(self.tr.args.pool_slots)]
        name = live[int(self.rng.integers(len(live)))]
        if name not in self.versions:
            ck = torch.load(self.tr.out / "pool" / f"{name}.pt", map_location="cpu", weights_only=False)
            net = build(ck["config"])
            net.load_state_dict(ck["net"], strict=False)
            self.versions[name] = net.to(self.tr.adev).eval()
        return name

    def snapshot(self, update: int, net: EntityNet) -> None:
        """The policy as it is now joins the pool (its weights in pool/, so a resumed run has it); what it pushes out is
        deleted, the next fights draw new slots, and a version no fight holds is let go."""
        a, name = self.tr.args, f"u{update}"
        (self.tr.out / "pool").mkdir(exist_ok=True)
        save_whole({"net": net.state_dict(), "config": net.config, "update": update}, self.tr.out / "pool" / f"{name}.pt")
        for gone in self.vpool.add(name, keep=update % a.milestone_every == 0):
            (self.tr.out / "pool" / f"{gone}.pt").unlink(missing_ok=True)
        self.slots = []
        busy = {w[len(VER) + 1:] for two in self.side for w in two if w.startswith(VER)}
        for v in [v for v in self.versions if v not in busy]:
            del self.versions[v]

    def mine(self) -> np.ndarray:
        return np.array([self.side[r // 2][r % 2] == ME for r in range(self.n)])

    def at_speed(self, update: int, seed: int) -> None:
        """The speed this update's duels fight at (the list in turn, --speed-every updates each): on a change the world's
        sets start over at the new speed, with that speed's teacher."""
        if not self.speeds:
            return
        s = self.speeds[((update - 1) // self.tr.args.speed_every) % len(self.speeds)]
        if s == self.speed:
            return
        self.speed = s
        self.env.reset_args["attack_speed"] = s
        self.teacher = self.teachers.get(s, self.default_teacher)
        self.reset(seed)
        self.prev_done = np.zeros(self.n, bool)
        self.react.reset(np.arange(self.n))
        self.uq = [[] for _ in range(self.n)]
        for p in range(self.n // 2):
            self.assign(p)
        log.info("duels at attack speed %g from update %d", s, update)

    def pending_union(self) -> np.ndarray:
        return pending(self.react.d, self.uq)

    def source_x(self) -> tuple[np.ndarray, np.ndarray]:
        x, m = flat(self.contract, self.obs, self.info["mask"])
        return np.concatenate([x, self.react.pending()], 1), m  # the specialists read their actions on their way

    @torch.no_grad()
    def others(self) -> np.ndarray:
        """The source actions of the seats the entity policy does not play (a checkpoint's draw; a scripted seat's are ignored)."""
        out = np.zeros((self.n, len(self.heads)), np.int64)
        by: dict[str, list[int]] = {}
        for p, two in enumerate(self.side):
            for s, who in enumerate(two):
                if who.startswith(SPEC):
                    by.setdefault(who[len(SPEC) + 1:], []).append(2 * p + s)
        if by:
            x, m = self.source_x()
            for name, rows in by.items():
                out[rows] = self.pool[name].act(torch.from_numpy(x[rows]), torch.from_numpy(m[rows]))[0].numpy()
        ver: dict[str, list[int]] = {}
        for p, two in enumerate(self.side):
            for s, who in enumerate(two):
                if who.startswith(VER):
                    ver.setdefault(who[len(VER) + 1:], []).append(2 * p + s)

        def version(name: str, rows: list[int]) -> tuple[list[int], np.ndarray]:
            """An own version's draw on its rows: it reads the entity space, its own clicks on their way in the pending token."""
            sub = {k: v[rows] for k, v in self.obs.items()}
            xu = to_flat(self.src.tokens(sub, pending(self.react.d[rows], [self.uq[r] for r in rows])))
            mu = self.src.masks({k: v[rows] for k, v in self.info["mask"].items()}, sub)
            with torch.no_grad():
                u = self.versions[name].act(torch.from_numpy(xu).to(self.tr.adev), torch.from_numpy(mu).to(self.tr.adev))[0].cpu().numpy()
            return rows, self.src.to_source(self.src.settle(u), sub)

        if self.tr.args.parallel_versions and len(ver) > 1:  # each version's forward on its own thread (torch releases the GIL)
            if getattr(self, "vexec", None) is None:
                self.vexec = ThreadPoolExecutor(self.tr.args.pool_slots)
            done = list(self.vexec.map(lambda kv: version(*kv), ver.items()))
        else:
            done = [version(name, rows) for name, rows in ver.items()]
        for rows, acts in done:
            out[rows] = acts
        return out

    def step(self, union: np.ndarray) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
        a = self.tr.args
        mine = self.mine()
        c0 = time.perf_counter()
        src = self.others()
        self.timing["others"] += time.perf_counter() - c0
        src[mine] = self.src.to_source(self.src.settle(union[mine]), {k: v[mine] for k, v in self.obs.items()})
        uni = np.zeros((self.n, len(SIZES)), np.int64)
        uni[mine] = union[mine]
        uni[~mine] = self.src.from_source(src[~mine], {k: v[~mine] for k, v in self.obs.items()})
        sent = self.react.send(src)
        for r in range(self.n):  # the union queue mirrors the reaction's: append, and pop what landed
            self.uq[r].append(uni[r])
            if len(self.uq[r]) > self.react.d[r]:
                self.uq[r].pop(0)
        fresh = np.flatnonzero(self.prev_done)
        self.react.reset(fresh)
        for r in fresh:
            self.uq[r] = []
        c0 = time.perf_counter()
        self.obs, rew, term, trunc, self.info = self.env.step(sent)
        self.timing["world"] += time.perf_counter() - c0
        rew, term, trunc = timed_out(rew, term, trunc, np.asarray(self.info["left"], np.float32), 0.0, a.timeout_loss)
        rew = food_on_death(rew, term, self.info["success"], np.asarray(self.info["food_left"], np.float32), a.food_term)
        rew = rew + a.shaping * (self.info["dealt"] - self.info["taken"]) / 90.0
        rew = rew + macro_terms(self.info["shape"], a.prayer_reward, a.freeze_reward, a.no_prayer_penalty)
        for p in np.flatnonzero((term | trunc)[0::2] & ~self.prev_done[0::2]):
            self.record(p)
            self.assign(p)
        self.prev_done = term | trunc
        return rew, term, trunc

    def record(self, p: int) -> None:
        two = self.side[p]
        if two == (ME, ME):
            return
        r = 2 * p if two[0] == ME else 2 * p + 1
        i = self.info
        res = "win" if i["success"][r] else "loss" if i["success"][r ^ 1] else "draw" if i["died"][r] and i["died"][r ^ 1] else "timeout"
        opp = two[1] if two[0] == ME else two[0]
        if opp.startswith(VER) and res in ("win", "loss"):
            self.vpool.beaten(opp[len(VER) + 1:], res == "win")
        self.results.append((f"{opp}@{self.speed:g}" if self.speeds else opp, res, int(i["steps"][r])))

    def stats(self, window: int) -> dict:
        out = {}
        kind_of = lambda o: o.split(":")[0] + ("@" + o.split("@")[1] if ":" in o and "@" in o else "")  # noqa: E731  (spec:<name>@2 -> spec@2)
        for kind in sorted({kind_of(o) for o, _, _ in self.results}):
            rs = [r for o, r, _ in self.results if kind_of(o) == kind][-window:]
            out[kind] = {"fights": len(rs), "win": round(rs.count("win") / len(rs), 3), "timeout": round(rs.count("timeout") / len(rs), 3)}
        return out


def redundancy(X: np.ndarray, M: np.ndarray, own: np.ndarray, at: np.ndarray, names: list[str], widths: dict[str, int]) -> dict:
    """By group, over the rollout's own rows: `forced`, the share where every head has at most one legal option (the
    policy's choice cannot matter); `attack_closed`, where the attack head has nothing but its no-op; `same_obs`, where
    the row's observation (its input less the pending token, which moves with the policy's own clicks) equals the same
    seat's a step before (the world showed nothing new)."""
    bounds = np.cumsum([0, *SIZES])
    legal = np.stack([M[..., bounds[i]:bounds[i + 1]].sum(-1) for i in range(len(SIZES))], -1)  # (T, N, heads)
    same = np.zeros(own.shape, bool)
    cols = np.ones(X.shape[-1], bool)
    at_p = sum(w for k, w in split_widths(widths)[:4])
    cols[at_p:at_p + widths["pending"]] = False
    same[1:] = (X[1:, :, cols] == X[:-1, :, cols]).all(-1)
    out = {}
    for k, name in enumerate(names):
        o = own[:, at[k]:at[k + 1]]
        if not o.any():
            continue
        lg = legal[:, at[k]:at[k + 1]][o]
        out[name] = {"forced": round(float((lg <= 1).all(-1).mean()), 4), "attack_closed": round(float((lg[:, 0] <= 1).mean()), 4),
                     "same_obs": round(float(same[:, at[k]:at[k + 1]][o].mean()), 4)}
    return out


def hold(net: EntityNet, heads: list[int], p: float) -> None:
    """The [heads]' last layers set to keep option 0 (the no-op: no teleport, no step) with probability [p], the rest
    even: a head new to a carried net (the hour's leave, the survival fights' step) does not throw away what the net
    already plays while it learns (a fresh leave head at its initial 3% left the hour within steps, every hour)."""
    with torch.no_grad():
        for i in heads:
            last = net.heads.mlps[i][-1]
            n = last.out_features
            last.weight.zero_()
            last.bias.zero_()
            last.bias[0] = math.log(p * (n - 1) / (1 - p))


def net_config(args: argparse.Namespace, ent: Entity) -> dict:
    if args.net == "ego":
        return dict(net="ego", widths=ent.widths, priv=ent.priv, width=args.ego_width, critic=args.ego_critic, value=args.value, span=args.value_span,
                    names=ent.names(), view=VIEW)
    if args.value != "mse":
        raise ValueError("--value hl is the ego network's (--net ego)")
    return dict(widths=ent.widths, priv=ent.priv, trunk=args.trunk, d=args.d, layers=args.layers, heads=args.attn_heads, hidden=args.hidden,
                experts=args.experts, k=args.top_k, lm_path=args.lm_path, lora_rank=args.lora_rank)


def union() -> Entity:
    """The entity space over every combat space of the committed contract."""
    return Entity(spaces(load_contract()))


def grown(ck: dict, ent: Entity) -> tuple[dict, dict]:
    """An entity checkpoint's state and config for [ent]'s space: as saved, or widened from a narrower one (moe.widen)."""
    cfg, sd = ck["config"], ck["net"]
    if cfg.get("net") == "ego":  # the ego network widens by name (its config's, else the union's it was trained on)
        from .ego import widen as widen_ego
        old = cfg if "names" in cfg else cfg | {"names": legacy_names(cfg, ent)}
        if old["names"] == ent.names():
            return sd, old
        new = cfg | {"widths": ent.widths, "priv": ent.priv, "actors": ACTORS, "sizes": list(SIZES), "names": ent.names()}
        return widen_ego(sd, old, new), new
    if cfg["widths"] == ent.widths and cfg["priv"] == ent.priv and current(cfg):
        return sd, cfg
    new = cfg | {"widths": ent.widths, "priv": ent.priv, "actors": ACTORS, "sizes": list(SIZES)}
    return widen(sd, cfg, new), new


def resumed(sd: dict, saved: dict, config: dict, ent: Entity) -> tuple[dict, bool]:
    """A run's own state dict [sd] (its latest.pt or ema.pt, saved under config [saved]) for the net it now builds
    (config [config], on [ent]'s union): as saved, or an ego net's widened by name where the union has grown since it
    was saved (R21's goto, errand and make heads; ego.widen), so a run resumes on a newer tree. True when
    widened: the optimiser's state, shaped for the narrower net, is then not restored."""
    if "names" not in config:
        return sd, False
    old = saved if "names" in saved else saved | {"names": legacy_names(saved, ent)}
    if old["names"] == config["names"]:
        return sd, False
    from .ego import widen as widen_ego
    return widen_ego(sd, old, config), True


def legacy_names(cfg: dict, ent: Entity) -> dict:
    """The names of an ego net's inputs and heads for a config saved before configs named them: those of the union
    it was trained on, found among the unions a run could have built from today's contract (with Fist of Guthix's space
    or not; before R30's terrain entry, or with it after every other in the order of the day) by its widths, privileged
    width and heads; for none of them, the first of [ent]'s columns and blocks (the widening by place it had before)."""
    from .entity import BUILD, BUILDS, HEADS, LATE, MATES, NEWEST, OPTIONS
    full = load_contract()
    sizes = list(cfg["sizes"])
    # each head's options as they were: today's first ones (options are only appended: R30 (d)'s attack options)
    heads = [[h, list(OPTIONS[h])[:n]] for (h, _), n in zip(HEADS, sizes)]
    if len(sizes) > len(HEADS) or [len(o) for _, o in heads] != sizes:
        raise ValueError(f"heads {sizes}: not a prefix of today's {SIZES}")
    strip = lambda sp: sp | {"observation": [e for e in sp["observation"] if e["name"] not in LATE + NEWEST + (BUILD, BUILDS, MATES)]}  # noqa: E731
    young = lambda sp: sp | {"observation": [e for e in sp["observation"] if e["name"] not in NEWEST + (BUILD, BUILDS, MATES)]}  # noqa: E731
    before = lambda sp: sp | {"observation": [e for e in sp["observation"] if e["name"] not in NEWEST[1:] + (BUILD, BUILDS, MATES)]}  # R31's venge, not R33's clicks  # noqa: E731
    for more in ((), ("fog",)):
        sp = spaces(full, DUEL_TASK, BOSS_TASK, *more)
        for e in (Entity({k: strip(v) for k, v in sp.items()}), Entity({k: young(v) for k, v in sp.items()}, last=()), Entity({k: before(v) for k, v in sp.items()})):
            if e.widths | {"pending": 0} == cfg["widths"] | {"pending": 0} and e.priv == cfg["priv"]:
                return e.names() | {"heads": heads}
    log.warning("no union of today's contract has widths %s and privileged %d: widened by place", cfg["widths"], cfg["priv"])
    names, w, left = ent.names(), cfg["widths"], int(cfg["priv"])
    priv = []
    for k, at, n in names["priv"]:
        priv.append([k, at, max(0, min(n, left - at))])
    return {k: names[k][:w[k]] for k in ("self", "actor", "area")} | {"heads": heads, "priv": priv}


def load_net(path: str | pathlib.Path, device: str = "cpu", ent: Entity | None = None) -> EntityNet:
    """An entity checkpoint (a checkpoints/u*.pt or a latest.pt) as a net in eval mode for [ent]'s space (default the
    union of every combat space), widened when it was made for a narrower one."""
    ck = torch.load(path, map_location=device, weights_only=True)  # every policy loader reads tensors and plain data only (R5)
    sd, cfg = grown(ck, ent or union())
    net = build(cfg)
    net.load_state_dict(sd, strict=False)
    return net.to(device).eval()


VIEW = 2  # the view a net trains on, its config's `view`; a checkpoint without one is of view 1 (old_view)


class OldView:
    """View 1 of a space's rows, as a checkpoint whose config's `view` is below 2 was trained on them: in the duel
    engine's minigames (the pit, Bounty Hunter, the Wilderness, Castle Wars, Clan Wars) no damage, meal, dose, weapon
    change or swing of the focus shows, the damage ratio stands at its middle and "the right protection this step"
    reads as "in any swing so far" both ways, which the row's own shares over the fight tell; in those and the duels the
    opponent's magic max hit reads 0. The rest of a row is as it is. `on` is whether the space's rows differ at all."""

    def __init__(self, space: dict):
        names = {e["name"]: e["columns"] for e in space["observation"] if "columns" in e}
        self.zero: dict[str, list[int]] = {}
        duel = "opp_magic_max_hit" in names.get("fight", ())  # the duel engine's fight entry (a cave's is its waves')
        self.mini = duel and kind_of(space) in MINI
        if duel:
            self.fight = {c: names["fight"].index(c) for c in ("damage_ratio", "prayed_right", "opp_prayed_right", "opp_hit_confidence", "opp_hit_off_prayer", "opp_pray_correct")}
            self.zero["fight"] = [names["fight"].index("opp_magic_max_hit")]
        if self.mini:
            for entry, cols in (("self", ("dealt_total", "taken_total")), ("opponent", ("attacked", "attack_melee", "attack_ranged", "attack_magic", "special")),
                                ("events", ("damage_dealt", "damage_taken", "opponent_ate", "opponent_drank", "opponent_switched_weapon"))):
                self.zero[entry] = [names[entry].index(c) for c in cols]
        self.on = bool(self.zero)
        sizes = [int(np.prod(e["shape"])) for e in space["observation"]]
        self.at = {e["name"]: (end - n, end) for e, n, end in zip(space["observation"], sizes, np.cumsum(sizes).tolist())}

    def entry(self, name: str, x):
        """Entry [name]'s rows [x] (numpy or torch, a row a fight) in view 1, changed in place."""
        if name == "fight" and self.mini:
            c = self.fight
            x[:, c["prayed_right"]] = 1.0 * ((x[:, c["opp_hit_confidence"]] > 0) & (x[:, c["opp_hit_off_prayer"]] < 1))
            x[:, c["opp_prayed_right"]] = 1.0 * (x[:, c["opp_pray_correct"]] > 0)
            x[:, c["damage_ratio"]] = 0.5 * (x[:, c["damage_ratio"]] > 0)  # 0 with the whole entry, its focus out of view
        x[:, self.zero[name]] = 0.0
        return x

    def obs(self, obs: dict) -> dict:
        """A batch's observation by entry (the evals' and the seats') in view 1."""
        return obs | {k: self.entry(k, np.array(obs[k])) for k in self.zero}

    def rows(self, x):
        """Whole rows [x] as the kernel writes them (the contract's entries in order; numpy or torch) in view 1: what a
        trainer gives a rival or a teacher of view 1."""
        x = x.copy() if isinstance(x, np.ndarray) else x.clone()
        for k in self.zero:
            a, b = self.at[k]
            self.entry(k, x[:, a:b])  # a view of x, so x itself changes
        return x


class EntityPolicy:
    """An entity checkpoint as a source space's policy, (obs, mask) batches -> its actions (the evals' and fight()'s
    interface to the combat network): mapped into the union, drawn from its distribution, mapped back. Played at a
    fixed [delay] (the world lands each action that many ticks late: a real-time seat, or an eval's lag), its pending
    token holds that delay and its own last choices, as it trained under the reaction model; fresh() is a copy with
    nothing on its way (a new fight: the fight server's players each their own), the net shared. [trained_only]: it draws
    only among the options it was trained with (its config's names), so a checkpoint widened onto a grown space plays as
    it was checked (a new option's zero row would otherwise be drawn beside its trained ones)."""

    def __init__(self, path: str, contract: dict, device: str = "cpu", delay: int = 0, trained_only: bool = False):
        full = load_contract()
        ck = torch.load(path, map_location="cpu", weights_only=True)
        wide = ck.get("union", ())  # a one-model checkpoint's tasks (rs_rl.mix)
        ent = Entity(spaces(full, DUEL_TASK, contract["task"]["name"], *wide))
        self.src, self.device, self.delay = ent.sources[contract["task"]["space"]], device, min(delay, CAP)
        self.net = load_net(path, device, ent)
        old = OldView(self.src.space)
        self.old = old if old.on and ck["config"].get("view", 1) < 2 else None
        self.known = trained_options(ck["config"].get("names")) if trained_only else None
        self.queues: list[list[np.ndarray]] | None = None
        self.hold: Hold | None = None  # its walks held while they go on (moe.Hold), as it trained, a row's by its id

    def fresh(self) -> "EntityPolicy":
        out = copy.copy(self)
        out.queues, out.hold = None, None
        return out

    @torch.no_grad()
    def __call__(self, obs: dict, mask: dict, react: Reaction | None = None,
                 queues: list[list[np.ndarray]] | None = None, rows: list[int] | None = None, new: list[int] = ()) -> np.ndarray:
        """Source actions for a batch; with [react] (an eval's rs_rl.boss.reaction, which lands the clicks late) the
        delay and the clicks on their way are its, mapped into the union, else this policy's own at [delay]: each row's
        clicks on their way in [queues] where given (the fight server's batch of fights, each its own list, updated in
        place), else this copy's. Its held walks (moe.Hold) go by each row's id in [rows] (those in [new] starting over),
        else by its place in the batch."""
        n = len(next(iter(obs.values())))
        if self.old is not None:
            obs = self.old.obs(obs)
        if react is not None:
            pend = pending(react.d, self.union_queues(react, obs))
        else:
            if queues is None:
                if self.queues is None or len(self.queues) != n:
                    self.queues = [[] for _ in range(n)]
                queues = self.queues
            pend = pending(np.full(n, self.delay), queues) if self.delay else None
        if self.src.kind in HOLDS:
            ids = torch.as_tensor(np.arange(n) if rows is None else np.asarray(rows), dtype=torch.long)
            if self.hold is None or len(self.hold.target) <= int(ids.max()):
                self.hold = Hold(int(ids.max()) + 1)
            head, *cols = HOLDS[self.src.kind]
            xyh = np.stack([obs[e][:, _cols(self.src.space, e).index(c)] for e, c in cols], -1)
            d = torch.as_tensor(react.d if react is not None else np.full(n, self.delay), dtype=torch.long)
            on = self.hold.on(ids, torch.as_tensor(xyh[:, :2]), torch.as_tensor(xyh[:, 2]), d, torch.as_tensor(np.isin(ids.numpy(), list(new))))
            mask = dict(mask)
            mask[head] = np.where(on.numpy()[:, None] & (np.arange(mask[head].shape[1]) > 0), 0, mask[head]).astype(mask[head].dtype)
        x, m = to_flat(self.src.tokens(obs, pend)), self.src.masks(mask, obs)
        if self.known is not None:
            m = m & self.known
        u = self.src.settle(self.net.act(torch.from_numpy(x).to(self.device), torch.from_numpy(m).to(self.device))[0].cpu().numpy())
        if self.src.kind in HOLDS:
            self.hold.after(ids, on, torch.from_numpy(u), torch.from_numpy(staying(STAYS, STAY_ATTACKS, STAY_KIND[self.src.kind], u)))
        if react is None and self.delay:
            for r in range(n):
                queues[r][:] = (queues[r] + [u[r]])[-self.delay:]
        return self.src.to_source(u, obs)

    def union_queues(self, react: Reaction, obs: dict) -> list[list[np.ndarray]]:
        """[react]'s queued source clicks as union actions, oldest first (mapped on this step's observation: what
        from_source reads of it, the kit, holds through a fight)."""
        out: list[list[np.ndarray]] = [[] for _ in react.queue]
        for slot in range(max((len(q) for q in react.queue), default=0)):
            rows = [r for r, q in enumerate(react.queue) if len(q) > slot]
            u = self.src.from_source(np.stack([react.queue[r][slot] for r in rows]), {k: v[rows] for k, v in obs.items()})
            for r, a in zip(rows, u):
                out[r].append(a)
        return out


def entity_policy(path: str, contract: dict, device: str = "cpu", delay: int = 0, trained_only: bool = False) -> EntityPolicy:
    return EntityPolicy(path, contract, device, delay, trained_only)


def trained_options(names: dict | None) -> np.ndarray | None:
    """The union's options an ego checkpoint was trained with (its config's `names`), 1 each, in the heads' order (a head
    it never had keeps its first option, nothing); None for a checkpoint saved without names."""
    if not names:
        return None
    had = {h: set(o) for h, o in names["heads"]}
    return np.concatenate([[o in had.get(h, {OPTIONS[h][0]}) for o in OPTIONS[h]] for h in NAMES]).astype(np.int8)


class Trainer:
    def __init__(self, args: argparse.Namespace):
        self.args = args
        self.rng = np.random.default_rng(args.seed)
        torch.manual_seed(args.seed)
        torch.set_num_threads(args.threads)
        self.full = full = load_contract()
        # Fist of Guthix's space after the union's (R21): a fog run's net is the duels' widened by its columns
        # Bounty Hunter's (R21) and the Wilderness's (R32) likewise: the duels' widened by its columns
        sp = spaces(full, DUEL_TASK, args.boss_task, args.surv_task, args.duel_task) if args.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars") else spaces(full, args.duel_task, args.boss_task, args.surv_task)
        if getattr(args, "union", None):  # rs_rl.mix: one union over every kernel task, whichever this trainer plays
            sp = spaces(full, DUEL_TASK, BOSS_TASK, *args.union)
        self.ent = Entity(sp)
        self.dev, self.adev = torch.device(args.device), torch.device(args.act_device)
        if args.mem_cap_gb and self.dev.type == "cuda":  # unified memory: an overshoot would take the host's RAM and swap
            torch.cuda.set_per_process_memory_fraction(args.mem_cap_gb * 2 ** 30 / torch.cuda.get_device_properties(0).total_memory)
        if args.trunk == "lm" and self.dev.type == "cuda":
            free, total = torch.cuda.mem_get_info()
            log.info("cuda memory before the backbone: %.1f GB free of %.1f", free / 2 ** 30, total / 2 ** 30)
        self.net = build(net_config(args, self.ent)).to(self.dev)
        params = [p for p in self.net.parameters() if p.requires_grad]
        self.opt = torch.optim.Adam(params, lr=args.lr, eps=1e-5)
        log.info("net %s: %s", self.net.config.get("net", args.trunk), self.net.active_params())
        self.groups: list[Group] = []
        if args.duel_urls or args.duel_kernel:
            dsp = for_task(full, args.duel_task)
            src = self.ent.sources[dsp["task"]["space"]]
            teacher = Teacher(args.duel_teacher, dsp, src, args.teacher_samples) if args.duel_teacher else None
            pool = {pathlib.Path(p).stem: Teacher(p, dsp, src, 1).net for p in args.duel_pool}
            teachers = {float(k): Teacher(v, dsp, src, args.teacher_samples) for k, v in (t.split("=", 1) for t in args.speed_teacher)}
            env = (KernelFogEnv(args.duel_agents, threads=args.duel_kernel, contract=full) if args.duel_kernel and args.duel_task == "fog"  # Fist of Guthix's matches (R21)
                   else KernelBountyEnv(args.duel_agents, threads=args.duel_kernel, contract=full) if args.duel_kernel and args.duel_task == "bounty"  # Bounty Hunter's craters (R21)
                   else KernelWildEnv(args.duel_agents, threads=args.duel_kernel, contract=full) if args.duel_kernel and args.duel_task == "wild"  # the open Wilderness (R32)
                   else KernelPitEnv(args.duel_agents, seats=args.pit_seats, threads=args.duel_kernel, contract=full) if args.duel_kernel and args.duel_task == "pit"  # the TzHaar Fight Pit's rounds (R21)
                   else KernelCastleWarsEnv(args.duel_agents, seats=",".join(str(2 * int(x)) for x in str(args.cw_seats).split(",")), threads=args.duel_kernel, contract=full, roles="drawn" if args.cw_roles else None) if args.duel_kernel and args.duel_task == "castlewars"  # Castle Wars' games (R21)
                   else KernelClanWarsEnv(args.duel_agents, seats=args.cl_seats, threads=args.duel_kernel, contract=full) if args.duel_kernel and args.duel_task == "clanwars"  # Clan Wars' knock-out wars
                   else KernelStealingCreationEnv(args.duel_agents, seats=2 * args.sc_team, ticks=args.sc_ticks, threads=args.duel_kernel, contract=full, roles="drawn" if args.sc_roles else None) if args.duel_kernel and args.duel_task == "stealingcreation"  # Stealing Creation's games (R21)
                   else KernelDuelEnv(args.duel_agents, args.duel_task, full, {"engage": True}, threads=args.duel_kernel) if args.duel_kernel  # the fast kernel in the worlds' place
                   else self.make_env(args.duel_urls, args.duel_agents, args.duel_task, full, args.player + "d", {"engage": True}))
            self.groups.append(DuelGroup(self, "duel", env, src, teacher, pool, self.rng, teachers))
        self.out = pathlib.Path(args.out)
        st = torch.load(self.out / "latest.pt", map_location=self.dev, weights_only=False) if args.resume and (self.out / "latest.pt").exists() else None
        self.stage = st.get("stage", 0) if st and args.lessons else 0
        if args.boss_urls:
            task = LESSONS[self.stage]["task"] if args.lessons else args.boss_task
            bsp = for_task(full, task)
            src = self.ent.sources[bsp["task"]["space"]]
            # a teacher trained in a space whose entries are among ours (boss_seat's trips for the hour) reads its own
            tsp = for_task(full, args.boss_teacher_task) if args.boss_teacher_task else bsp
            teacher = Teacher(args.boss_teacher, tsp, self.ent.sources[tsp["task"]["space"]], args.teacher_samples) if args.boss_teacher else None
            env = self.make_env(args.boss_urls, args.boss_agents, task, full, args.player + "b", self.boss_reset())
            for spec in args.boss_world_task:  # W=TASK: world W's fights are TASK's (boss_team: the King's on some worlds, the Six's on others)
                w, _, t = spec.partition("=")
                if for_task(full, t)["task"]["space"] != bsp["task"]["space"]:
                    raise ValueError(f"--boss-world-task {spec}: not a task of {task}'s space")
                env.world_args[int(w)]["task"] = t
            boss = BossGroup(self, "boss", env, src, teacher, args.boss_prayer, args.boss_damage, args.boss_timeout_loss)
            if args.lessons:
                boss.stage, boss.timeout_loss = self.stage, LESSONS[self.stage]["timeout_loss"]
                boss.shares = st.get("shares") if st and args.lesson_weights else None
            self.groups.append(boss)
        if args.surv_urls:  # pvm_survival (jad, caves_late, corp): as the caves runs train (damage shaping, a timeout a loss)
            ssp = for_task(full, args.surv_task)
            src = self.ent.sources[ssp["task"]["space"]]
            teacher = Teacher(args.surv_teacher, ssp, src, args.teacher_samples) if args.surv_teacher else None
            env = self.make_env(args.surv_urls, args.surv_agents, args.surv_task, full, args.player + "s", {})
            self.groups.append(BossGroup(self, "surv", env, src, teacher, 0.0, args.surv_damage, args.surv_timeout_loss))
        (self.out / "checkpoints").mkdir(parents=True, exist_ok=True)
        self.start = 0
        self.samples = {g.name: 0 for g in self.groups}  # the policy's own samples so far, by group (the budget's measure)
        held = {NAMES.index(h.partition("=")[0]): float(h.partition("=")[2] or args.hold_new) for h in args.hold}
        self.saved_config = st["config"] if st is not None else None  # what the run saved under: its ema.pt widens alike
        if st is not None:
            sd, widened = resumed(st["net"], st["config"], self.net.config, self.ent)
            self.net.load_state_dict(sd, strict=False)
            if widened:
                log.warning("latest.pt widened by name to this tree's union (heads %s): the optimiser starts fresh", [h for h, _ in self.net.config["names"]["heads"]])
            else:
                self.opt.load_state_dict(st["opt"])
            self.start = st["update"]
            self.samples |= st.get("samples", {})
            for g in self.groups:
                g.results = st["results"].get(g.name, [])
                if getattr(g, "vpool", None) is not None and g.name in st.get("pool", {}):
                    g.vpool.load(st["pool"][g.name])
                    g.vpool.drop([v for v in g.vpool.ids if not (self.out / "pool" / f"{v}.pt").exists()])
            log.info("resumed at update %d", self.start)
        elif args.init:
            missing = self.net.load_state_dict(grown(torch.load(args.init, map_location=self.dev, weights_only=False), self.ent)[0], strict=False).missing_keys
            held = {int(k.split(".")[2]): args.hold_new for k in missing if k.startswith("heads.mlps.")} | held
            if args.net == "ego":
                self.net.wake()
            for i, p in held.items():
                hold(self.net, [i], p)
            log.info("from %s; heads new to it or named, held at option 0: %s", args.init, {NAMES[i]: p for i, p in held.items()})
        elif held:  # from random init: these heads start at their no-op too (a fresh leave head ends a trip in ticks)
            for i, p in held.items():
                hold(self.net, [i], p)
            log.info("heads held at option 0: %s", {NAMES[i]: p for i, p in held.items()})
        self.acting = self.net if self.dev == self.adev else None
        self.sync_acting()
        self.pool = ThreadPoolExecutor(max(1, len(self.groups)))

    def make_env(self, urls: list[str], agents: int, task: str, contract: dict, player: str, reset_args: dict) -> RsSharedVectorEnv:
        """The task's worlds, refused when a world serves its space in other shapes than the committed contract (the
        binary replies are read by the contract's layout)."""
        env = RsSharedVectorEnv(urls, agents, task, ticks=1, contract=contract, player=player, reset_args=dict(reset_args))
        live = for_task(env.worlds[0].call("env_contract"), task)
        shapes = lambda c: [(e["name"], e["shape"]) for e in c["observation"] + c["masks"]] + [c["privileged"][0]["shape"]]  # noqa: E731
        if shapes(live) != shapes(env.contract):
            raise ValueError(f"{urls[0]} serves {task} in other shapes than rl/contract.json")
        return env

    def boss_reset(self) -> dict:
        """The boss episodes' env_reset arguments: the flags', or with --lessons the stage's (a trip or single fights, its
        boss, and the run's character only where the lesson is a seat's); the attack speed either way."""
        a = self.args
        lesson = LESSONS[self.stage] if a.lessons else None
        seat = lesson is None or lesson["seat"]
        account = seat and a.boss_account and json.loads(pathlib.Path(a.boss_account[1:]).read_text() if a.boss_account.startswith("@") else a.boss_account)
        trip = lesson["trip"] if lesson else a.trip
        return (({"trip": True} if trip else {}) | ({"general": lesson["general"]} if lesson and lesson["general"] else {})
                | ({"familiar": a.familiar} if seat and a.familiar else {}) | ({"account": account} if account else {})
                | ({"attack_speed": a.boss_attack_speed} if a.boss_attack_speed else {}) | ({"room": a.boss_room} if a.boss_room > 1 else {}) | ({"boss_kit": a.boss_kit} if a.boss_kit else {}))

    def next_lesson(self, update: int) -> tuple[dict, dict | None]:
        """With --lessons, after an update: the lesson's bosses (each one's kills an episode over its own recent episodes,
        how many, and its draw share, set again from them with --lesson-weights), and when the lesson is passed, the next
        one's task and settings on the same worlds and players (a new env when the task changes), its fights starting now,
        drawn evenly; the bosses' row and the switch's record (or None)."""
        a = self.args
        boss = next(g for g in self.groups if g.name == "boss")
        lesson = LESSONS[self.stage]
        rates = lesson_rates(boss.results, self.stage, lesson["bosses"], a.lesson_window)
        if a.lesson_weights and len(rates) > 1:
            boss.shares = draw_shares({b: k for b, (k, _) in rates.items()})
        bosses = {b: {"kills": round(k, 3), "episodes": n, "share": (boss.shares or {}).get(b, round(1 / len(rates), 4))} for b, (k, n) in rates.items()}
        if not passed(boss.results, self.stage, a.lesson_window, lesson["bar"], lesson["bosses"], a.lesson_floor):
            return bosses, None
        old, self.stage = self.stage, self.stage + 1
        lesson = LESSONS[self.stage]
        rec = {"update": update, "samples": sum(self.samples.values()), "samples_boss": self.samples["boss"], "from": LESSONS[old]["name"],
               "to": lesson["name"], "stage": self.stage, "kills": round(float(np.mean([k for k, _ in rates.values()])), 3),
               "window": max(1, a.lesson_window // len(rates)), "bosses": bosses}
        boss.shares = None
        env = boss.env
        if lesson["task"] != env.contract["task"]["name"]:
            env.close()
            env = self.make_env(a.boss_urls, a.boss_agents, lesson["task"], self.full, a.player + "b", {})
        env.reset_args = self.boss_reset()
        boss.lesson(env, self.ent.sources[env.contract["task"]["space"]], self.stage, lesson["timeout_loss"])
        boss.reset(a.seed + update)
        log.info("lesson %s passed at update %d (%.3f kills an episode): now %s", rec["from"], update, rec["kills"], rec["to"])
        return bosses, rec

    def manifest(self, lessons: list | None = None) -> None:
        """A line a (re)start in manifest.jsonl, as rs_rl.duel's: what produced this run's numbers (code, contract, the
        worlds' builds, arguments, the lessons: [lessons] where a subclass has its own plan), so a run's lineage can be
        traced and run again."""
        import hashlib
        import subprocess
        import urllib.request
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
        contract = hashlib.sha256(json.dumps(self.full, sort_keys=True).encode()).hexdigest()[:16]
        builds = {}
        for u in dict.fromkeys(w.url for g in self.groups for w in getattr(g.env, "worlds", [])):
            try:
                builds[u] = json.loads(urllib.request.urlopen(u.rstrip("/") + "/health", timeout=5).read()).get("build")
            except (OSError, ValueError):
                builds[u] = None
        row = {"time": round(time.time()), "start": self.start, "commit": commit, "dirty": dirty, "code": code, "contract": contract,
               "builds": builds, "torch": torch.__version__, "args": vars(self.args), "params": self.net.active_params(),
               "lessons": (lessons or LESSONS) if self.args.lessons else None, "stage": self.stage if self.args.lessons else None,
               "shares": next((g.shares for g in self.groups if g.name == "boss"), None)}
        with open(self.out / "manifest.jsonl", "a") as f:
            f.write(json.dumps(row, default=str) + "\n")

    def sync_acting(self) -> None:
        if self.dev == self.adev:
            self.acting = self.net
            return
        if self.acting is None or self.acting is self.net:
            self.acting = build(self.net.config).to(self.adev).eval()
        self.acting.load_state_dict(self.net.state_dict())

    def t(self, a: np.ndarray) -> torch.Tensor:
        return torch.from_numpy(np.ascontiguousarray(a)).to(self.dev)

    def state(self) -> dict:
        """The net's weights, without a pretrained trunk's frozen ones (they load from its folder)."""
        sd = self.net.state_dict()
        if self.net.config.get("trunk") == "lm":
            sd = {k: v for k, v in sd.items() if not k.startswith("trunk.lm.") or k.endswith((".a", ".b"))}
        return sd

    def save(self, update: int) -> None:
        save_whole({"net": self.state(), "opt": self.opt.state_dict(), "config": self.net.config, "update": update,
                    "results": {g.name: g.results[-4000:] for g in self.groups}, "samples": self.samples, "stage": self.stage,
                    "shares": next((g.shares for g in self.groups if g.name == "boss"), None),
                    "pool": {g.name: g.vpool.state() for g in self.groups if getattr(g, "vpool", None) is not None}}, self.out / "latest.pt", keep="prev.pt")

    def save_actor(self, update: int) -> None:
        save_whole({"net": self.state(), "config": self.net.config, "update": update, "arch": "entity"}, self.out / "checkpoints" / f"u{update:05d}.pt")

    def train(self) -> None:
        a = self.args
        (self.out / "manifest.json").write_text(json.dumps({"args": vars(a), "params": self.net.active_params(), "entity": self.ent.contract()}, default=str, indent=1))
        self.manifest()
        for k, g in enumerate(self.groups):
            g.reset(a.seed + self.start + 1000 * k)
        T, W, K = a.steps, flat_width(self.ent.widths), a.teacher_samples
        N = sum(g.n for g in self.groups)
        at = np.cumsum([0] + [g.n for g in self.groups])
        t0, total, update = time.perf_counter(), 0, self.start
        while not a.updates or update < a.updates:
            update += 1
            if a.stall_exit > 0:
                faulthandler.dump_traceback_later(a.stall_exit, exit=True)
            for g in self.groups:
                if isinstance(g, DuelGroup):
                    g.at_speed(update, a.seed + update)
            distill = schedule(update, a.distill, a.distill_hold, a.distill_updates, a.distill_floor) if any(g.teacher for g in self.groups) else 0.0
            X = np.zeros((T, N, W), np.float32); P = np.zeros((T, N, self.ent.priv), np.float32)
            M = np.zeros((T, N, sum(SIZES)), np.int8); A = np.zeros((T, N, len(SIZES)), np.int64)
            LP = np.zeros((T, N), np.float32); R = np.zeros((T, N), np.float32)
            TE = np.zeros((T, N), bool); TR = np.zeros((T, N), bool); OWN = np.zeros((T, N), bool)
            TA = np.zeros((T, N, K, len(SIZES)), np.int64) if distill > 0 else None
            HAS = np.zeros((T, N), bool)
            clock = {"env": 0.0, "act": 0.0, "teach": 0.0, "inputs": 0.0}
            tu = time.perf_counter()
            if a.act_threads:
                torch.set_num_threads(a.act_threads)
            for t in range(T):
                if a.pipeline:  # each group acts and its world steps while the next group acts
                    self.tick_pipelined(t, at, X, P, M, A, LP, R, TE, TR, OWN, TA, HAS, clock)
                    continue
                c0 = time.perf_counter()
                parts = [g.inputs() for g in self.groups]
                x = np.concatenate([p[0] for p in parts]); m = np.concatenate([p[1] for p in parts]); pv = np.concatenate([p[2] for p in parts])
                clock["inputs"] += time.perf_counter() - c0  # the observation mapped into tokens; "act" below includes it
                mine = np.concatenate([g.mine() for g in self.groups])
                acts = np.zeros((N, len(SIZES)), np.int64); logp = np.zeros(N, np.float32)
                rows = np.flatnonzero(mine)
                with torch.no_grad():
                    ac, lp = self.acting.act(torch.from_numpy(x[rows]).to(self.adev), torch.from_numpy(m[rows]).to(self.adev))
                acts[rows], logp[rows] = ac.cpu().numpy(), lp.cpu().numpy()
                clock["act"] += time.perf_counter() - c0
                if TA is not None:
                    c0 = time.perf_counter()
                    for k, g in enumerate(self.groups):
                        mrows = np.flatnonzero(mine[at[k]:at[k + 1]])
                        lab = g.labels(mrows)
                        if lab is not None:
                            TA[t, at[k] + mrows], HAS[t, at[k] + mrows] = lab, True
                    clock["teach"] += time.perf_counter() - c0
                prev = np.concatenate([g.prev_done for g in self.groups])
                X[t], P[t], M[t], A[t], LP[t] = x, pv, m, acts, logp
                OWN[t] = mine & ~prev
                c0 = time.perf_counter()
                outs = list(self.pool.map(lambda kg: kg[1].step(acts[at[kg[0]]:at[kg[0] + 1]]), enumerate(self.groups)))
                clock["env"] += time.perf_counter() - c0
                for k, (rew, term, trunc) in enumerate(outs):
                    R[t, at[k]:at[k + 1]], TE[t, at[k]:at[k + 1]], TR[t, at[k]:at[k + 1]] = rew, term, trunc
            total += T * N
            if a.act_threads:
                torch.set_num_threads(a.threads)
            for k, g in enumerate(self.groups):
                if g.rnorm is not None:
                    R[:, at[k]:at[k + 1]] = g.rnorm(R[:, at[k]:at[k + 1]], TE[:, at[k]:at[k + 1]] | TR[:, at[k]:at[k + 1]])
            tl = time.perf_counter()
            with torch.no_grad():
                V = np.concatenate([self.values(X[i:i + 8].reshape(-1, W), P[i:i + 8].reshape(-1, self.ent.priv)).reshape(-1, N) for i in range(0, T, 8)])
                parts = [g.inputs() for g in self.groups]
                last = self.values(np.concatenate([p[0] for p in parts]), np.concatenate([p[2] for p in parts]))
            ADV = gae(R, V, last, TE, TR, a.gamma, a.lam)
            st = self.update(X[OWN], P[OWN], M[OWN], A[OWN], LP[OWN], ADV[OWN], (ADV + V)[OWN], TA[OWN] if TA is not None else None,
                             HAS[OWN], distill)
            clock["learn"] = time.perf_counter() - tl
            self.sync_acting()
            for g in self.groups:
                if getattr(g, "vpool", None) is not None and update % a.snapshot_every == 0:
                    g.snapshot(update, self.net)
            before = sum(self.samples.values())
            for k, g in enumerate(self.groups):
                self.samples[g.name] += int(OWN[:, at[k]:at[k + 1]].sum())
            done = sum(self.samples.values())
            passed = [mk for mk in a.marks if a.budget_samples and before < mk * a.budget_samples <= done]
            if update % a.ckpt_every == 0 or passed:
                self.save_actor(update)
            for mk in passed:
                with open(self.out / "marks.jsonl", "a") as f:
                    f.write(json.dumps({"mark": mk, "update": update, "samples": done, "by": dict(self.samples)}) + "\n")
            row = {"update": update, "time": round(time.time()), "distill": round(distill, 4), "steps_per_s": round(T * N / (time.perf_counter() - tu)),
                   "steps_per_s_all": round(total / (time.perf_counter() - t0)), "samples": int(OWN.sum()),
                   "samples_total": done, "samples_by": dict(self.samples), **st,
                   "clock": {k: round(v, 1) for k, v in clock.items()} | {f"{k}_{g.name}": round(v, 1) for g in self.groups for k, v in g.timing.items() if v},
                   **{g.name: g.stats(a.window) for g in self.groups}}
            for g in self.groups:
                g.timing = dict.fromkeys(g.timing, 0.0)
            row["redundancy"] = redundancy(X, M, OWN, at, [g.name for g in self.groups], self.ent.widths)
            if a.lessons and a.boss_urls:
                row["stage"], row["lesson"] = self.stage, LESSONS[self.stage]["name"]
                row["lesson_bosses"], passing = self.next_lesson(update)  # the passed lesson's row; its fights from here are the next's
                if passing:
                    row["lesson_passed"] = passing
            if update % a.route_every == 0 and self.net.config.get("trunk") == "moe":
                row["routes"] = self.route_stats(X, OWN, at)
            with open(self.out / "metrics.jsonl", "a") as f:
                f.write(json.dumps(row) + "\n")
            log.info("%s", json.dumps(row))
            if update % a.save_every == 0 or update == a.updates or (a.budget_samples and done >= a.budget_samples):
                self.save(update)
            if a.budget_samples and done >= a.budget_samples:
                log.info("budget of %d samples spent at update %d: %s", a.budget_samples, update, self.samples)
                break
        for g in self.groups:
            g.env.close()

    def tick_pipelined(self, t: int, at: np.ndarray, X, P, M, A, LP, R, TE, TR, OWN, TA, HAS, clock: dict) -> None:
        """One rollout tick with acting overlapped on the worlds' steps (--pipeline): the groups act in turn, largest first,
        and each group's step (its world, and the duels' other seats) starts as soon as its actions are drawn, so the
        policy's forward for the next group runs while the last one's world steps. The rows, their actions' distribution
        and what is recorded are as the batched tick's; only the forwards are per group."""
        futs = []
        for k in sorted(range(len(self.groups)), key=lambda k: -self.groups[k].n):
            g, sl = self.groups[k], slice(at[k], at[k + 1])
            c0 = time.perf_counter()
            x, m, pv = g.inputs()
            clock["inputs"] += time.perf_counter() - c0
            mine = g.mine()
            acts = np.zeros((g.n, len(SIZES)), np.int64); logp = np.zeros(g.n, np.float32)
            rows = np.flatnonzero(mine)
            if len(rows):
                with torch.no_grad():
                    ac, lp = self.acting.act(torch.from_numpy(x[rows]).to(self.adev), torch.from_numpy(m[rows]).to(self.adev))
                acts[rows], logp[rows] = ac.cpu().numpy(), lp.cpu().numpy()
            clock["act"] += time.perf_counter() - c0
            if TA is not None:
                c0 = time.perf_counter()
                lab = g.labels(rows)
                if lab is not None:
                    TA[t, at[k] + rows], HAS[t, at[k] + rows] = lab, True
                clock["teach"] += time.perf_counter() - c0
            X[t, sl], P[t, sl], M[t, sl], A[t, sl], LP[t, sl] = x, pv, m, acts, logp
            OWN[t, sl] = mine & ~g.prev_done
            futs.append((k, self.pool.submit(g.step, acts)))
        c0 = time.perf_counter()
        for k, f in futs:
            R[t, at[k]:at[k + 1]], TE[t, at[k]:at[k + 1]], TR[t, at[k]:at[k + 1]] = f.result()
        clock["env"] += time.perf_counter() - c0

    def values(self, x: np.ndarray, p: np.ndarray) -> np.ndarray:
        out = []
        for i in range(0, len(x), 8192):
            out.append(self.net.value(self.t(x[i:i + 8192]), self.t(p[i:i + 8192])).float().cpu().numpy())
        return np.concatenate(out)

    def update(self, x, p, m, a, logp_old, adv, ret, ta, has, distill: float) -> dict:
        args = self.args
        n = len(x)
        x, p, m, a, logp_old, adv, ret = map(self.t, (x, p, m, a, logp_old, adv.astype(np.float32), ret.astype(np.float32)))
        has = self.t(has)
        ta = self.t(ta) if ta is not None else None
        adv = (adv - adv.mean()) / (adv.std() + 1e-8)
        out: dict[str, list] = {"pi": [], "v": [], "ent": [], "kl": [], "aux": [], "distill_nll": [], "agree": []}
        heads = []
        params = [q for q in self.net.parameters() if q.requires_grad]
        for _ in range(args.epochs):
            for batch in torch.randperm(n, device=self.dev).split(args.minibatch):
                self.opt.zero_grad()
                for idx in batch.split(args.micro or args.minibatch):  # gradients summed over micro-batches (the LM trunk's memory)
                    share = len(idx) / len(batch)
                    extra = [ta[idx, k] for k in range(ta.shape[1])] if ta is not None and distill > 0 else []
                    lp, ents, lps = self.net.evaluate(x[idx], m[idx], a[idx], extra)
                    aux = self.net.aux
                    ratio = (lp - logp_old[idx]).exp()
                    pi = -torch.min(ratio * adv[idx], ratio.clamp(1 - args.clip, 1 + args.clip) * adv[idx]).mean()
                    v = self.net.value_loss(x[idx], p[idx], ret[idx])
                    ent = ents.sum(-1)
                    loss = pi + args.vf * v - args.ent * ent.mean() + args.aux * aux
                    if lps:
                        h = has[idx].float()
                        nll = -(torch.stack(lps, 0).mean(0) * h).sum() / h.sum().clamp(min=1)
                        loss = loss + distill * nll
                        out["distill_nll"].append(nll.item())
                        # the student's own draw agreeing with the teacher's first draw on every head
                        out["agree"].append(((a[idx] == ta[idx, 0]).all(-1).float() * h).sum().item() / max(1.0, h.sum().item()))
                    (loss * share).backward()
                    out["pi"].append(pi.item()); out["v"].append(v.item()); out["ent"].append(ent.mean().item())
                    out["kl"].append((logp_old[idx] - lp).mean().item()); out["aux"].append(aux.item() if torch.is_tensor(aux) else float(aux))
                    heads.append(ents.detach().mean(0).cpu().numpy())
                nn.utils.clip_grad_norm_(params, args.max_grad_norm)
                self.opt.step()
        self.net.observe(x, p)
        return {k: round(float(np.mean(v)), 4) for k, v in out.items() if v} | {"ent_heads": dict(zip(NAMES, np.round(np.mean(heads, 0), 4).tolist()))}

    @torch.no_grad()
    def route_stats(self, X: np.ndarray, OWN: np.ndarray, at: np.ndarray) -> dict:
        """Each group's share of tokens on each expert, by layer (the last layer's also by token type), over a sample
        of the rollout's rows."""
        out = {}
        for k, g in enumerate(self.groups):
            x = X[:, at[k]:at[k + 1]][OWN[:, at[k]:at[k + 1]]]
            if not len(x):
                continue
            x = x[self.rng.choice(len(x), min(len(x), 2048), replace=False)]
            self.net.features(self.t(x))
            rs = self.net.routes()
            if rs is None:
                return {}
            e = self.net.config["experts"]
            out[g.name] = [np.round(np.bincount(r[r >= 0].cpu().numpy(), minlength=e) / max(1, int((r >= 0).sum())), 3).tolist() for r in rs]
        return out


def parser() -> argparse.ArgumentParser:
    ap = argparse.ArgumentParser()
    ap.add_argument("--duel-urls", nargs="*", default=[])
    ap.add_argument("--duel-agents", type=int, default=512)
    ap.add_argument("--duel-kernel", type=int, default=0, help="the duels in the fast kernel (rs_rl.kernel) on this many threads, in place of --duel-urls' worlds; no scripted pairs yet (--scripted-frac 0)")
    ap.add_argument("--duel-task", default=DUEL_TASK)
    ap.add_argument("--pit-seats", type=int, default=4, help="--duel-task pit: a round's players (2 to 8), its seats taken a pair at a time as the duels' are")
    ap.add_argument("--cw-roles", action=argparse.BooleanOptionalAction, default=False, help="--duel-task castlewars (R21): each game's rosters drawn from Castle.ROLES' team mixes, every seat in its role's kit with its role's token (the role lessons CW_LESSONS need it)")
    ap.add_argument("--cw-seats", default="2", help="--duel-task castlewars: each team's players (1 to 25), or a mix (5,10: the players split evenly over 5 v 5 and 10 v 10 games); a game's seats alternate Saradomin and Zamorak")
    ap.add_argument("--cl-seats", type=int, default=40, help="--duel-task clanwars: a war's players (an even number, 2 to 40: the Bench's 20 a side), seats alternating the two clans")
    ap.add_argument("--sc-team", type=int, default=2, help="--duel-task stealingcreation: a team's players (1 to 20, the game's cap); a game is two teams, its seats taken a pair at a time as the duels' are")
    ap.add_argument("--sc-roles", action="store_true", help="--duel-task stealingcreation (R21): each game's rosters drawn from Sc.ROLES' team mixes, every seat in its role's levels with its role's token (the role lessons SC_LESSONS need it)")
    ap.add_argument("--sc-ticks", type=int, default=0, help="--duel-task stealingcreation: a game's clock in ticks (0: the game's own 20 minutes, 2,000)")
    ap.add_argument("--boss-urls", nargs="*", default=[])
    ap.add_argument("--boss-agents", type=int, default=96)
    ap.add_argument("--boss-task", default=BOSS_TASK, help="boss_pvm1, or boss_trip (a familiar, mantas, the familiar and inventory heads)")
    ap.add_argument("--familiar", default=None, help="boss_trip: every trip's familiar (yak, unicorn, none; default drawn each trip)")
    ap.add_argument("--trip", action=argparse.BooleanOptionalAction, default=True, help="boss episodes are trips (env_reset trip)")
    ap.add_argument("--boss-account", default=None, help="the boss episodes' character (env_reset account: JSON or @file; {\"draw\": true} a seat-like one each episode)")
    ap.add_argument("--boss-attack-speed", type=float, default=None, help="the boss episodes' attack speed (env_reset attack_speed)")
    ap.add_argument("--boss-timeout-loss", type=float, default=0.0)
    ap.add_argument("--boss-kit", default="", help="every boss fight's kit at this tier (env_reset boss_kit: budget, mid, bis, max; default the boss's own)")
    ap.add_argument("--boss-room", type=int, default=1, help="players a fight (env_reset room; boss_team: a team in one instance), dividing --boss-agents")
    ap.add_argument("--boss-world-task", nargs="*", default=[], metavar="W=TASK", help="world W (its index in --boss-urls) plays TASK, one of --boss-task's space")
    ap.add_argument("--pve-reaction", action="store_true", help="the boss and survival groups under the duels' reaction model (--reaction-ms)")
    ap.add_argument("--pve-delay", type=int, default=-1, help="with --pve-reaction: every episode this delay (-1: drawn)")
    ap.add_argument("--surv-urls", nargs="*", default=[], help="pvm_survival worlds (full worlds: each Fight Cave is the engine's own copy)")
    ap.add_argument("--surv-agents", type=int, default=32)
    ap.add_argument("--surv-task", default="jad", help="jad, caves_late or corp")
    ap.add_argument("--surv-teacher", default=None, help="the survival track's champion (rl/league/jad.json)")
    ap.add_argument("--surv-timeout-loss", type=float, default=1.0, help="as the caves runs train: a fight out of ticks a loss")
    ap.add_argument("--surv-damage", type=float, default=0.5, help="as the caves runs train: + this x the share of the goal's hitpoints dealt")
    ap.add_argument("--player", default="moe")
    ap.add_argument("--out", default="out")
    ap.add_argument("--seed", type=int, default=1)
    # the net
    ap.add_argument("--net", default="token", choices=["token", "ego"], help="token: the entity transformer (rs_rl.moe; --trunk and its sizes); ego: the ego-centric entity network (rs_rl.ego)")
    ap.add_argument("--ego-width", type=int, default=256, help="--net ego: the fighter's MLP")
    ap.add_argument("--ego-critic", default="torso", choices=["torso", "own"], help="--net ego: the critic a head on the torso, or a small MLP of its own")
    ap.add_argument("--value", default="mse", choices=["mse", "hl"], help="--net ego: the critic a number, or the return as classes (HL-Gauss)")
    ap.add_argument("--value-span", type=float, default=6.0, help="--value hl: the classes cover normalised returns within +- this (the duels' reach about 5 at their 99.9th percentile)")
    ap.add_argument("--trunk", default="moe", choices=["moe", "dense", "lm"])
    ap.add_argument("--d", type=int, default=128)
    ap.add_argument("--layers", type=int, default=3)
    ap.add_argument("--attn-heads", type=int, default=4)
    ap.add_argument("--hidden", type=int, default=256, help="an expert's FFN width (dense: top-k x this)")
    ap.add_argument("--experts", type=int, default=8)
    ap.add_argument("--top-k", type=int, default=2)
    ap.add_argument("--aux", type=float, default=0.01, help="the load-balancing loss's weight")
    ap.add_argument("--lm-path", default=None, help="trunk lm: a local model folder (Hugging Face layout)")
    ap.add_argument("--lora-rank", type=int, default=16)
    # PPO
    ap.add_argument("--steps", type=int, default=64)
    ap.add_argument("--updates", type=int, default=0)
    ap.add_argument("--lr", type=float, default=3e-4)
    ap.add_argument("--gamma", type=float, default=0.995)
    ap.add_argument("--lam", type=float, default=0.95)
    ap.add_argument("--clip", type=float, default=0.2)
    ap.add_argument("--vf", type=float, default=0.5)
    ap.add_argument("--ent", type=float, default=0.003)
    ap.add_argument("--epochs", type=int, default=1)
    ap.add_argument("--max-grad-norm", type=float, default=0.5, help="the whole net's gradient (actor and critic together) clipped to this norm")
    ap.add_argument("--minibatch", type=int, default=2048)
    ap.add_argument("--micro", type=int, default=0, help="a minibatch's gradient summed over parts this size (0: whole)")
    ap.add_argument("--mem-cap-gb", type=float, default=0.0, help="cuda memory this process may hold (0: no cap); past it, it fails, not the host")
    ap.add_argument("--norm-reward", action=argparse.BooleanOptionalAction, default=True)
    # distillation
    ap.add_argument("--duel-teacher", default=None, help="the duel specialist's checkpoint (duel-macro-mixed-1 u1125)")
    ap.add_argument("--boss-teacher", default=None, help="the boss specialist's checkpoint")
    ap.add_argument("--boss-teacher-task", default=None, help="the task the boss teacher plays, when not --boss-task (boss_seat for the hour: its entries minus hour and bank)")
    ap.add_argument("--teacher-samples", type=int, default=4)
    ap.add_argument("--distill", type=float, default=1.0)
    ap.add_argument("--distill-hold", type=int, default=100)
    ap.add_argument("--distill-updates", type=int, default=300)
    ap.add_argument("--distill-floor", type=float, default=0.0, help="the weight the decay stops at and holds")
    ap.add_argument("--attack-speeds", nargs="*", type=float, default=[], help="the duels' attack speeds in turn (env_reset attack_speed; none: the world's dial)")
    ap.add_argument("--speed-every", type=int, default=10, help="updates at each attack speed before the next")
    ap.add_argument("--speed-teacher", nargs="*", default=[], help="SPEED=CHECKPOINT: the duel teacher at that speed (else --duel-teacher)")
    # duels
    ap.add_argument("--duel-pool", nargs="*", default=[], help="specialist checkpoints the duels' other seats are drawn from (rs_rl.fast: NAME=PATH, a specialist or an entity network, Frozen)")
    ap.add_argument("--self-frac", type=float, default=0.33)
    ap.add_argument("--self-pool", action="store_true", help="the duels' other seats from the policy's own past versions, as rs_rl.duel's league")
    ap.add_argument("--snapshot-every", type=int, default=10)
    ap.add_argument("--pool-size", type=int, default=20)
    ap.add_argument("--milestone-every", type=int, default=100)
    ap.add_argument("--pool-slots", type=int, default=4)
    ap.add_argument("--scripted-frac", type=float, default=0.125)
    ap.add_argument("--scripted-maxed", type=float, default=0.0, help="of the scripted pairs, the share against the maxed main")
    ap.add_argument("--maxed-pure", type=float, default=0.0, help="of the maxed pairs, the share with the learner in the pure kit")
    ap.add_argument("--scripted-burst", type=float, default=0.0, help="of the maxed pairs, the share against R22's burst role (the maxed main that stacks a special and a maul)")
    ap.add_argument("--reaction-ms", type=float, default=800.0)
    ap.add_argument("--reaction-jitter", type=float, default=0.35)
    ap.add_argument("--timeout-loss", type=float, default=1.0)
    ap.add_argument("--food-term", type=float, default=0.5)
    ap.add_argument("--shaping", type=float, default=0.25)
    ap.add_argument("--prayer-reward", type=float, default=0.025)
    ap.add_argument("--freeze-reward", type=float, default=0.004)
    ap.add_argument("--no-prayer-penalty", type=float, default=0.01)
    # bosses
    ap.add_argument("--boss-prayer", type=float, default=0.02)
    ap.add_argument("--boss-damage", type=float, default=0.5)
    ap.add_argument("--lessons", action=argparse.BooleanOptionalAction, default=False, help="the boss group goes through LESSONS, easy to hard, in place of --boss-task and --trip (rs_rl.fast: the duels through DUEL_LESSONS)")
    ap.add_argument("--lesson-window", type=int, default=400, help="a lesson's last episodes (each boss or opponent its share of them) whose mean kills or score must reach its bar")
    ap.add_argument("--lesson-floor", type=float, default=0.25, help="of a lesson's bar, what every boss or opponent in it must reach over its own recent episodes")
    ap.add_argument("--lesson-weights", action="store_true", help="a lesson's bosses (rs_rl.fast: checkpoints) drawn favouring the weak ones (draw_shares)")
    # bookkeeping
    ap.add_argument("--window", type=int, default=200)
    ap.add_argument("--budget-samples", type=int, default=0, help="stop once the policy's own samples reach this (0: --updates decides)")
    ap.add_argument("--marks", nargs="*", type=float, default=[0.1, 0.25, 0.5, 1.0], help="shares of the budget kept as checkpoints (marks.jsonl)")
    ap.add_argument("--ckpt-every", type=int, default=25)
    ap.add_argument("--save-every", type=int, default=10)
    ap.add_argument("--route-every", type=int, default=10)
    ap.add_argument("--resume", action="store_true")
    ap.add_argument("--change", default=None, help="the run's one change in six words or fewer (the start record keeps it; the orb's Training shows it)")
    ap.add_argument("--baseline", default=None, help="the arm this run is judged against, or none")
    ap.add_argument("--arm", default=None, help="the arm this run is a seed of (default: its name without a seed suffix)")
    ap.add_argument("--init", default=None, help="an entity checkpoint to start from")
    ap.add_argument("--hold-new", type=float, default=0.9999, help="with --init: a head new to it starts keeping its option 0 with this probability")
    ap.add_argument("--hold", nargs="*", default=[], help="these heads (by name, e.g. move, or name=p: leave=0.9998) start keeping option 0 with --hold-new's probability (or p), from random init or --init")
    ap.add_argument("--stall-exit", type=float, default=900)
    ap.add_argument("--device", default="cpu")
    ap.add_argument("--act-device", default="cpu")
    ap.add_argument("--threads", type=int, default=4)
    # rollout throughput (none changes what is played or learnt)
    ap.add_argument("--pipeline", action="store_true", help="each group acts and its world steps while the next group acts")
    ap.add_argument("--parallel-versions", action="store_true", help="the duels' own past versions act on threads of their own at once")
    ap.add_argument("--act-threads", type=int, default=0, help="torch's threads while the rollout acts (0: --threads throughout)")
    return ap


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s")
    # as rs_rl.duel's main: the host's aarch64 oneDNN costs ~1 ms a linear whatever its size, and Categorical's argument
    # checks are per head; S1's net acted 315 rows in 162 ms with both, 74 ms without (the heads 70 -> ~7 ms)
    torch.backends.mkldnn.enabled = False
    torch.distributions.Distribution.set_default_validate_args(False)
    Trainer(parser().parse_args()).train()


if __name__ == "__main__":
    main()
