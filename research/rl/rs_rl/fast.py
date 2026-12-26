"""The fast loop for the kernel's duels: rs_rl.unified's trainer for a world that steps in microseconds.

unified's loop was built when a world took seconds an update: each tick it maps numpy rows to tokens in Python, copies
them to the device, pulls actions back and maps them again, once for the policy and once for every own version in
play; it keeps the rollout in numpy, forwards it a second time for the values and reads a handful of numbers back a
minibatch. With the kernel (rs_rl.kernel) that loop, not the world, was the update. Here the same network, heads,
reward terms, self-play pool and checkpoints run with the data left on the device:

- the kernel writes its rows and masks into pinned arrays that go to the device as they are, one copy a tick; the
  entity layout (the flat row the net reads, the union masks, the heads both ways) is made there by index tables that
  are read off rs_rl.entity's own Source at start (Wire, Table), so the mapping stays entity.py's;
- the reaction delays' queues are tensors (Reactions: latency.Reaction's rule), a fight's delay still Latency.sample's;
- the policy acts once a tick on its seats, with the values from the same rows; the own versions in play act in one
  forward, their weights stacked (torch.func: stacked), each on its rows padded to the longest (a mixture of experts
  routes by row and does not stack: its versions act in turn);
- a forward runs the net's own modules over the tokens a duel has (13 of the union's 22: policy, value), which is the
  net's forward at the cost of the tokens that exist;
- the rollout is the kernel's rows as they came (a third of the flat row's width) with the actions on their way as
  indices, expanded a minibatch at a time; rewards and ends stay where the kernel writes them, take unified's terms
  and normaliser there, and go up once an update for the advantages;
- PPO's step is unified's (the same surrogate, value and entropy terms, clip and optimiser) with its statistics kept
  as tensors and read once an update; `--amp` runs the forwards in bfloat16.

One sync a tick is left, the actions on their way to the kernel. Duels in the kernel only: self-play and own past
versions (`--self-pool`), the kernel's scripted sides (`--scripted-frac`: the Duel Arena bots and the maxed main) and
fixed checkpoints as opponents (`--duel-pool NAME=PATH`, `--pool-share` of the pairs: the duel specialists and the
league's best networks, Frozen), no teachers, no worlds; the boss and Jad stay on unified's loop. A checkpoint is
unified's, so the leagues read it the same.

Lessons (`--lessons`, R16; measured and passed by the code rs_rl.unified's boss lessons use): the duels'
opponents go from easy to hard (DUEL_LESSONS: the Duel Arena bots, the maxed main, the specialists, the champions).
`--lesson-share` of the pairs fight the lesson's opponents, `--lesson-keep` of those the passed lessons' (a floor of
what was learnt), the rest self-play and own past versions as without lessons. A lesson passes when the learner's score
against each of its opponents (a win 1, a draw or a timeout 0.5) over its own last `--lesson-window` / opponents fights
reaches the bar on the mean and `--lesson-floor` of it each; `--lesson-weights` draws a lesson's checkpoints favouring
the ones it scores least against. A lesson short of its bar also moves on (R16, curriculum v2) once
its mean score over its last `--lesson-plateau` own samples is under `--lesson-gain` above the same span before them,
or once it has had `--lesson-budget` own samples; the last lesson, the learner's own versions, never ends. The stage is
in every metrics row and latest.pt, the fights and the lesson's score trend in lessons.json.

Run with the train group: uv run --group train python -m rs_rl.fast --duel-kernel 6 --duel-agents 8192 --self-pool ...
"""
from __future__ import annotations

import copy
import faulthandler
import json
import logging
import math
import pathlib
import sys
import time
from collections.abc import Callable

import numpy as np
import torch
from torch.func import functional_call, stack_module_state, vmap
from torch.nn import functional as F
from torch.optim.swa_utils import get_ema_multi_avg_fn

from .boss import STAGES, timeout_as_loss
from .botview import seated
from .duel import food_on_death, layout, load_actor, timed_out
from .ego import EgoNet
from .diagnose import capture
from .diagnose import diagnose as diagnose_skills
from .diagnose import record as record_skills
from .entity import ACTORS, CAP, HOLDS, ITEM_KINDS, MOVES, PENDING, SIZES, STAY_ATTACKS, STAY_KIND, STAYS, WALKS, Entity, Source, staying, tokens_of
from .env import for_task
from .kernel import BOSSES as SEAT_ALL
from .kernel import KITS, PORTED, SEAT_BOSSES, TEAM_TASKS, KernelCavesEnv, KernelJadEnv, KernelSeatEnv, KernelZukEnv, pool_drawn
from .skills import EAT_AT
from .latency import Latency, Reaction
from .league import CAP as PVM_CAP
from .moe import Dense, Embed, Encoder, EntityNet, Hold, build, split_widths
from .ppo import RewardNorm
from .unified import ME, NAMES, SCRIPTED, SPEC, VER, OldView, BossGroup, Trainer, draw_shares, grown, hold, lesson_rates, passed, resumed, save_whole, to_flat
from .unified import parser as unified_parser

log = logging.getLogger("rs_rl.fast")
BOT, MAXED, BURST = "bot", "maxed", "burst"  # the kernel's scripted sides as opponents: the Duel Arena bots (role and competence drawn), the maxed main, R22's burst role (a maxed main that stacks a special and a maul)
VERSIONS = "versions"  # the learner's own past versions, as one opponent in the fights' tally
# The duel lessons, easiest first (R16: the engine runs' curriculum, scripted bots through mixed
# opponents to the specialists, on the fast path): each lesson's opponents (a scripted side, or a --duel-pool name) and
# the bar of the learner's mean score against them that passes it. The specialists and champions are the duel runs'
# frozen checkpoints the PvP league scored, less the three pool g0 holds (mixed1-u1125, mixed2-u1200, mixed2-u1425: the
# league's own opponents stay out of training); the champions are its champion duel-macro-pure-1 u1725 and the best
# entity network on it, moe-6 u250. The last lesson (v2) is the learner's own versions, as without lessons
# but with the passed lessons' floor kept; it has no bar.
DUEL_LESSONS: list[dict] = [
    {"name": "bots", "opponents": (BOT,), "bar": 0.7},
    {"name": "maxed", "opponents": (MAXED,), "bar": 0.7},
    {"name": "specialists", "opponents": ("mixed1-u950", "mixed2-u1000", "pure1-u150", "pure1-u450"), "bar": 0.6},
    {"name": "champions", "opponents": ("pure1-u1725", "moe6-u250"), "bar": 0.6},
    {"name": "own", "opponents": (VERSIONS,), "bar": None},
]
# R22's survival lessons (--survival-lessons puts them before DUEL_LESSONS): every fight from a
# drill's start (the learner's side low, the other side's food out; eat against the burst role, where the combo pays:
# rl/experiments.jsonl r22-burst-pays-2; brew against the maxed main), passed on the
# learner's own choices (survival_terms' counts over its last --skill-window updates) rather than a score: `skill` the
# bars, each an upper bound but combo_low's (a lower one); a lesson short of them moves on at --lesson-budget. Eat:
# low ticks with an eat open and none chosen 0.10 or under, the combo 0.35 or more of low eats (R19's pass). Brew: a
# brew sip holds a ready swing on 0.2 or under of sips (brews on a swing tick 0.8: R19's), from half hitpoints.
SURVIVAL_LESSONS: list[dict] = [
    {"name": "eat", "opponents": (BURST,), "bar": None, "drill": "hp=0.3,no_food=1", "skill": {"uneaten": 0.10, "combo_low": 0.35}},
    {"name": "brew", "opponents": (MAXED,), "bar": None, "drill": "hp=0.5,no_food=1", "skill": {"brew_idle": 0.2}},
]


# Fist of Guthix's lessons (R21; with --lessons and --duel-task fog in place of the duels'): the stone is
# three acts in a row (walk to a dispenser, take, wield) before it pays, so each round's hunted first starts with it
# worn, then in hand, then beside a dispenser (the kernel's drills, KernelFogEnv's `drill`), then the game's own start.
# Opponents are self-play and own versions throughout; a lesson passes on the learner's charges a match (gathered in its
# hunted round) over its last --lesson-window matches in the lesson: `bar` charges, about half what KernelFogGoldenTest's
# plan gathers from any of the starts against random legal acts (2,376-2,638; random acts gather 132 worn, 125 in hand, 71
# beside a dispenser, 25 from the game's start; rl-meas/r21/drills). --lesson-plateau's and --lesson-gain's spans are in charges.
FOG_LESSONS: list[dict] = [
    {"name": "worn", "opponents": (VERSIONS,), "drill": "worn", "bar": 1200, "measure": "charges"},
    {"name": "hand", "opponents": (VERSIONS,), "drill": "hand", "bar": 1200, "measure": "charges"},
    {"name": "dispenser", "opponents": (VERSIONS,), "drill": "dispenser", "bar": 1200, "measure": "charges"},
    {"name": "match", "opponents": (VERSIONS,), "drill": "match", "bar": None, "measure": "charges"},
]


# The wilderness lessons (R35; with --lessons and --duel-task wild): R32's net stands and fights but
# catches 19% of runners, so each episode first starts from a drill (KernelWildEnv's `drill`: side 1 the runner, at level
# 21 or deeper, just attacked; its escape paid 0 to it and -1 to its hunter): catch (the runner on 40% of its hitpoints),
# then escape (the runner a PvMer at full hitpoints, its hunter on Teleblock's book where it can), then the game's own
# start with the run's pay (the full fight with risk). Opponents are self-play and own versions throughout; a lesson passes
# on the learner's own seat over its last --lesson-window episodes in the lesson (`measure`): caught, the hunter's (side
# 0's) share of runners killed; escaped, the runner's (side 1's) share of episodes it got away from or won.
WILD_LESSONS: list[dict] = [
    {"name": "catch", "opponents": (VERSIONS,), "drill": "catch", "bar": 0.5, "measure": "caught"},
    {"name": "escape", "opponents": (VERSIONS,), "drill": "escape", "bar": 0.5, "measure": "escaped"},
    {"name": "match", "opponents": (VERSIONS,), "drill": "match", "bar": None, "measure": "score"},
]


# Castle Wars' role lessons (R21; with --lessons, --cw-roles and --duel-task castlewars): each game first
# starts from a role drill (KernelCastleWarsEnv's `drill`, rl/kernel castlewars::DRILLS: both teams in it at once), then
# the game's own start. Opponents are self-play and own versions throughout; the game's pay stays the score, each drill
# adding only its own goal's (+1 to the team that makes it, -1 the other). A lesson passes on its goal's rate over the
# learner's seats' last --lesson-window games (`drill`: its team made the goal at least once): home, field, carry and take
# (one team's runner with the enemy's standard by its own stand, on its way home, by the enemy's stand, then by the enemy's
# stand with the standard still on it: the capture; one team a game carries, so their bars are half the others'), raid and go (that runner
# outside the enemy's large door, then outside its own, nothing in hand: the capture, the way out the match's runners never found), freeze (a freezer behind an enemy carrier: the carrier frozen), collapse
# (a tunneller by a cave wall, an enemy runner on its mouth: a collapse's kill), stairs (a defender with five barricades
# at its stairs, an enemy runner inside its open door: the standard held to the clock's end), then the match.
CW_LESSONS: list[dict] = [
    {"name": "home", "opponents": (VERSIONS,), "drill": "home", "bar": 0.25, "measure": "drill"},
    {"name": "field", "opponents": (VERSIONS,), "drill": "field", "bar": 0.25, "measure": "drill"},
    {"name": "carry", "opponents": (VERSIONS,), "drill": "carry", "bar": 0.25, "measure": "drill"},
    {"name": "take", "opponents": (VERSIONS,), "drill": "take", "bar": 0.25, "measure": "drill"},
    {"name": "raid", "opponents": (VERSIONS,), "drill": "raid", "bar": 0.25, "measure": "drill"},
    {"name": "go", "opponents": (VERSIONS,), "drill": "go", "bar": 0.25, "measure": "drill"},
    {"name": "freeze", "opponents": (VERSIONS,), "drill": "freeze", "bar": 0.5, "measure": "drill"},
    {"name": "collapse", "opponents": (VERSIONS,), "drill": "collapse", "bar": 0.3, "measure": "drill"},
    {"name": "stairs", "opponents": (VERSIONS,), "drill": "stairs", "bar": 0.7, "measure": "drill"},
    {"name": "match", "opponents": (VERSIONS,), "drill": "match", "bar": None, "measure": "score"},
]


# Stealing Creation's role lessons (R21; with --lessons, --sc-roles and --duel-task stealingcreation), as
# Castle Wars' are: each game first starts from a role drill (KernelStealingCreationEnv's `drill`, rl/kernel
# stealingcreation::DRILLS: both teams in it at once), then the game's own start; the pay stays the score, each drill
# adding only its own goal's (+1 to the team that makes it, -1 the other), and a lesson passes on its goal's rate over the
# learner's seats' last --lesson-window games: gather (a gatherer by its best deposit with its tool, an enemy fighter near:
# clay deposited at its table), arm (a crafter by a kiln with class-4 clay: a seat of its team newly wielding a clay weapon
# of class 2 or more), hold (a builder by a free ring with eight barriers, an enemy fighter near: its barrier standing on
# the ring at the clock's end), raid (a thief beside an enemy gatherer carrying clay: a pocket picked), then the match.
SC_LESSONS: list[dict] = [
    {"name": "gather", "opponents": (VERSIONS,), "drill": "gather", "bar": 0.5, "measure": "drill"},
    {"name": "arm", "opponents": (VERSIONS,), "drill": "arm", "bar": 0.5, "measure": "drill"},
    {"name": "hold", "opponents": (VERSIONS,), "drill": "hold", "bar": 0.5, "measure": "drill"},
    {"name": "raid", "opponents": (VERSIONS,), "drill": "raid", "bar": 0.3, "measure": "drill"},
    {"name": "match", "opponents": (VERSIONS,), "drill": "match", "bar": None, "measure": "score"},
]


def fog_charges(r: dict) -> float:
    return r["charges"]


def skilled(rows: list[np.ndarray], bars: dict[str, float]) -> bool:
    """A survival lesson's bars met over the summed counts of [rows] (each an update's, SURVIVAL's order): combo_low at
    its bar or above, every other share at its bar or under; a share with nothing to count does not pass."""
    got = survival_row(torch.from_numpy(np.sum(rows, 0))) if rows else {}
    return all(got.get(k) is not None and (got[k] >= v if k == "combo_low" else got[k] <= v) for k, v in bars.items())


def duel_score(r: dict) -> float:
    return r["score"]


def moved_on(trend: list[tuple[int, float]], began: int, samples: int, plateau: float, gain: float, budget: float) -> str | None:
    """Why a lesson short of its bar moves on at [samples] own samples, or None: "budget" once [budget] own samples have
    gone since it [began]; "plateau" once its [trend] (own samples and its mean score after each update with every
    opponent's window full) has two [plateau] spans behind it and the mean over the last is under [gain] above the
    mean over the one before. 0 turns either rule off."""
    if budget and samples - began >= budget:
        return "budget"
    if plateau and trend and samples - trend[0][0] >= 2 * plateau:
        last = [k for n, k in trend if n > samples - plateau]
        before = [k for n, k in trend if samples - 2 * plateau < n <= samples - plateau]
        if last and before and float(np.mean(last)) - float(np.mean(before)) < gain:
            return "plateau"
    return None


def source_pending(d: torch.Tensor, held: torch.Tensor, src: torch.Tensor, heads: list[int], cap: int) -> torch.Tensor:
    """latency.Reaction.pending on tensors: each row's delay one-hot (at most [cap]), then its [held] newest source
    choices on their way ([src]: rows x CAP x heads, newest first, as Reactions keeps them) one-hot a head, [cap] slots:
    the block a specialist trained under reaction delays reads after its observation."""
    n, width, dev = len(d), sum(heads), d.device
    out = torch.zeros((n, Reaction.width(heads, cap)), device=dev)
    out[torch.arange(n, device=dev), d.clamp(max=cap)] = 1.0
    if cap:
        off = torch.tensor(np.concatenate([[0], np.cumsum(heads)[:-1]]), device=dev)
        at = cap + 1 + torch.arange(cap, device=dev)[:, None] * width + off  # (cap, heads)
        live = (torch.arange(cap, device=dev) < held[:, None])[:, :, None].expand(-1, -1, len(heads))
        out.scatter_(1, (at + src[:, :cap]).reshape(n, -1), live.reshape(n, -1).to(out.dtype))
    return out


class Frozen:
    """A fixed checkpoint in a duel's seat (--duel-pool NAME=PATH): a duel specialist (rs_rl.duel's actor on the duel's
    own rows, its clicks on their way in the pending block it trained with) or an entity network (the learner's inputs),
    each at the reaction model it trained under: a delay drawn as the learner's, at most its cap (0: its clicks land at
    once). Its rows act in one forward a tick."""

    def __init__(self, spec: str, contract: dict, ent: Entity, dev: torch.device):
        name, _, path = spec.rpartition("=")
        self.name = name or pathlib.Path(path).stem
        ck = torch.load(path, map_location="cpu", weights_only=False)
        self.entity = "actor" not in ck
        if self.entity:
            sd, cfg = grown(ck, ent)
            self.net = build(cfg)
            self.net.load_state_dict(sd, strict=False)
            self.cap, self.view = CAP, ck["config"].get("view", 1)
        else:
            if int(ck.get("history", 1)) != 1:
                raise ValueError(f"{path}: a specialist that reads past ticks (history {ck['history']}) has no history here")
            self.net = load_actor(ck, layout(contract))[0]
            self.cap = int(getattr(self.net, "reaction", 0))
            if self.cap > CAP:
                raise ValueError(f"{path} reads {self.cap} pending actions; the loop keeps {CAP}")
        self.net = self.net.to(dev).eval().requires_grad_(False)
        self.heads = [h["n"] for h in contract["actions"]["heads"]]
        self.obs = sum(int(np.prod(e["shape"])) for e in contract["observation"])

    def act(self, raw: torch.Tensor, mask: torch.Tensor, d: torch.Tensor, held: torch.Tensor, src: torch.Tensor) -> torch.Tensor:
        """A specialist's source actions on its rows: the kernel's rows and masks as they come, its choices on their way."""
        x = raw[:, :self.obs]
        if self.cap:
            x = torch.cat([x, source_pending(d, held, src, self.heads, self.cap)], 1)
        with torch.autocast(raw.device.type, enabled=False):  # in float32, as it trained
            return self.net.act(x, mask)[0]


def bot_class(spec: str) -> tuple[type, str]:
    """A bot spec's class and name: `path.py` (its Bot), `path.py:Name` (that class) and `?knob=value&...` after either,
    its KNOBS overridden in a subclass (an int, a float, a word, or words joined by + as a tuple): rs_rl.cwbots' form."""
    from .botview import load_bot
    path, _, query = spec.partition("?")
    path, _, cname = path.partition(":")
    cls = load_bot(path)
    if cname:
        cls = getattr(sys.modules[cls.__module__], cname)

    def value(v: str) -> object:
        if "+" in v or not v:
            return tuple(x for x in v.split("+") if x)
        for kind in (int, float):
            try:
                return kind(v)
            except ValueError:
                pass
        return v
    name = "bot-" + pathlib.Path(path).stem + (f"-{cname}" if cname else "")
    if query:
        knobs = {k: value(v) for k, v in (kv.split("=", 1) for kv in query.split("&"))}
        cls = type(cls.__name__, (cls,), {"KNOBS": {**getattr(cls, "KNOBS", {}), **knobs}})
        name += "-" + "-".join(f"{k}{v}" for k, v in sorted(knobs.items()))
    return cls, name


def side_pool(task: str) -> tuple[list[list[tuple[str, ...]]], list[dict]]:
    """The teams the Bench's [task] is trained in (--teams), as reset_args' pool (rs_rl.kernel.seat_pool): a bracket each, every
    team our baseline brings to it (each of the builds it draws one of) twice and the bracket's anchor team once. Beside it
    each entry's place, counted over the brackets as pool_drawn counts them: its bracket's cash stack and total level, its loadouts."""
    from . import byok
    from .botview import asked
    from .grade import ARENAS
    bot, seats = bot_class(f"league/bench/{task}/tests/panel/baseline.py")[0], ARENAS[task].team
    pool, places = [], []
    for gold, levels in byok.BRACKETS[task]:
        own = sorted({tuple(byok.sealed(task, team, gold, levels, seats)) for team in (asked(bot, "team", gold, levels, seats) for _ in range(64 if seats == 1 else 1)) if team})
        pool.append([*own, *own, tuple(byok.anchor(task, gold, levels))])
        places += [{"gold": gold, "levels": levels, "team": team} for team in pool[-1]]
    return pool, places


class Bots:
    """A bot of the Bench's interface (rs_rl.botview) on rows of a kernel game in the trainer: a panel bot of the task
    (league/bench/<task>/tests/panel/<name>.py) or one of the loop's (rs_rl.cwbots, scbots, clbots, fogbots), all our own
    hand-written scripted bots, never a Bench session's; its spec as bot_class reads it. As a fixed opponent side
    (--bot-play, --bot-opp: a Frozen's place) or as a teacher whose choices on the learner's own seats a kick distils
    (--bot-teach, rs_rl.mix's kick `bot`). One Bot a row from its game's first row, a team's twenty made in turn as the
    grader makes them (the panel bots share a team's memory by the order they are made), each stepped every tick of its
    game on the row's own view and told its [place] (a row's seat, loadout and bracket, as the grader tells it) where the games bring teams; its choices in the task's heads. A boss task's (seats 0: rs_rl.fast.FastPvM) teaches only,
    its seats each their own."""

    entity, cap = False, 0

    def __init__(self, path: str, task: str, seats: int, place: Callable[[int], dict] | None = None):
        from .botview import TASKS, Schema
        self.place = place
        bench = next(b for b, t in TASKS.items() if t == task)  # the bench tasks of one contract task share its space
        if seats and seats not in ((4,) if bench == "fight-pit" else (2, 40)):
            raise ValueError(f"--bot: the Bench's bots play {bench} with its own seats (twenty a side, one, or the pit's four), not {seats}")
        self.bot, self.name = bot_class(path)
        self.schema, self.seats = Schema(bench), seats or 1
        self.teams = getattr(sys.modules[self.bot.__module__], "TEAMS", None)  # a team's shared memory: the old ones dropped
        self.bots: dict[int, object] = {}
        self.ticks: dict[int, int] = {}

    def entries(self, rows: np.ndarray) -> dict[str, np.ndarray]:
        """Kernel rows as their entries by name (Source.from_source reads some: a seat's kit)."""
        out, at = {}, 0
        for name, _, w in self.schema.entries:
            out[name], at = rows[:, at:at + w], at + w
        return out

    def drop(self, rows: np.ndarray) -> None:
        """The bots of rows whose game ended: the next game's row makes new ones."""
        for r in rows:
            self.bots.pop(int(r), None)

    def act(self, rows: np.ndarray, obs: np.ndarray, masks: np.ndarray) -> np.ndarray:
        """The bots' choices on [rows] (every row of each of their teams, its game under way) from the kernel's rows and
        masks, a row each: the task's heads."""
        new = sorted((int(r) for r in rows if int(r) not in self.bots), key=lambda r: (r // self.seats, r % 2, r))
        for r in new:
            self.bots[r], self.ticks[r] = self.bot() if self.place is None else seated(self.bot(), self.place(r)), 0
        if new and self.teams is not None and len(self.teams) > 64:
            for k in sorted(self.teams)[:-64]:
                del self.teams[k]
        out = np.zeros((len(rows), len(self.schema.heads)), np.int32)
        for i, r in enumerate(rows):
            r = int(r)
            out[i] = self.schema.encode(self.bots[r].step(self.schema.view_of_row(obs[r, :self.schema.width], masks[r], self.ticks[r])))
            self.ticks[r] += 1
        return out


class Table:
    """A mapping between rows of head choices (Source.to_source, from_source) as one gather: each head out is read off
    one or two heads in, found by trying the function itself, tabulated over them and checked against it."""

    def __init__(self, fn: Callable[[np.ndarray], np.ndarray], sizes: list[int], dev: torch.device):
        rng = np.random.default_rng(0)
        a = np.stack([rng.integers(0, n, 4096) for n in sizes], 1)
        out = fn(a)
        deps: list[list[int]] = [[] for _ in range(out.shape[1])]
        for u, n in enumerate(sizes):
            b = a.copy()
            b[:, u] = rng.integers(0, n, len(a))
            for h in np.flatnonzero((fn(b) != out).any(0)):
                deps[h].append(u)
        if max(map(len, deps)) > 2:
            raise ValueError("a head that depends on more than two others has no table here")
        none, ext = len(sizes), [*sizes, 1]  # a head with fewer reads a column of zeros after the last
        one, two = np.array([d[0] if d else none for d in deps]), np.array([d[1] if len(d) > 1 else none for d in deps])
        luts = []
        for h in range(len(deps)):
            grid = np.zeros((ext[one[h]] * ext[two[h]], none + 1), np.int64)
            grid[:, one[h]] = np.repeat(np.arange(ext[one[h]]), ext[two[h]])
            grid[:, two[h]] = np.tile(np.arange(ext[two[h]]), ext[one[h]])
            luts.append(fn(grid[:, :none])[:, h])
        mult, base, lut = np.array([ext[k] for k in two]), np.cumsum([0] + [len(x) for x in luts[:-1]]), np.concatenate(luts)
        ax = np.pad(a, ((0, 0), (0, 1)))
        if not np.array_equal(lut[ax[:, one] * mult + ax[:, two] + base], out):
            raise ValueError("the mapping is not a table over the heads it was found to read")
        self.one, self.two, self.mult, self.base, self.lut = (torch.from_numpy(x).to(dev) for x in (one, two, mult, base, lut))

    def __call__(self, a: torch.Tensor) -> torch.Tensor:
        a = F.pad(a, (0, 1))
        return self.lut[a[:, self.one] * self.mult + a[:, self.two] + self.base]


# What the learner does in a kernel minigame, logged in metrics.jsonl every update (Fast.behaviour): each counter the mean of
# one source column, or of a sum of several, over the learner's live ticks; a duel's (every other task) the share of
# ticks spent attacking. A task the counters stop moving on shows here before its rating does.
BEHAVIOUR = {
    "stealingcreation": {"at_deposit": ("self", "at_deposit"), "gathering": ("self", "gathering"), "at_table": ("self", "at_table"),
                         "in_base": ("self", "in_base"), "clay": ("self", "clay1", "clay2", "clay3", "clay4", "clay5")},
    "castlewars": {"in_their_castle": ("castlewars", "in_their_castle"), "carrying_theirs": ("castlewars", "carrying_theirs"),
                   "attacking": ("self", "attacking_opponent")},
    "pit": {"in_round": ("pit", "in_round"), "attacking": ("self", "attacking_opponent")},
    "clanwars": {"fighting": ("clanwars", "fighting"), "attacking": ("self", "attacking_opponent")},
    "fog": {"stone_carried": ("self", "stone_carried"), "stone_worn": ("self", "stone_worn")},
}
DUEL_BEHAVIOUR = {"attacking": ("self", "attacking_opponent")}


class Wire:
    """A source space's rows as the kernel writes them (the contract's entries in order, then the privileged block) as
    the net's inputs, on the device: the flat entity row, the union masks, the privileged block. Read off [src] itself:
    a flat column is a constant, a copy of one source column or a sum of several (found by passing each column alone
    through Source.tokens), or a boss NPC's presence (its alive column > 0), a union mask bit the AND of at most two source bits (found by closing each in turn)."""

    def __init__(self, src: Source, dev: torch.device):
        entries = [(e["name"], int(np.prod(e["shape"]))) for e in src.space["observation"]]
        heads = [(m["name"], int(np.prod(m["shape"]))) for m in src.space["masks"]]
        self.obs, nm = sum(n for _, n in entries), sum(n for _, n in heads)

        def named(rows: np.ndarray, parts: list[tuple[str, int]]) -> dict[str, np.ndarray]:
            at = np.cumsum([0] + [n for _, n in parts])
            return {name: rows[:, at[k]:at[k + 1]] for k, (name, _) in enumerate(parts)}
        zero = to_flat(src.tokens(named(np.zeros((1, self.obs), np.float32), entries)))[0]
        # a boss space's NPC is there while it is alive (Source.tokens: its token's present flags): a flat column that is
        # (a source column > 0), found by setting each slot's alive column alone to a value that is not 1
        self.when, self.when_col = [], []
        nt = len(tokens_of(src.actors))  # its rows' tokens (entity.layout: its own actor count)
        has_all = zero[-nt:] > 0.5
        slotted = src.kind in ("pvp_pit", "pvp_xcastle", "pvp_xwar")
        if src.kind in ("boss", "pvm", "zuk", "pvp_pit", "pvp_xcastle", "pvp_xsteal", "pvp_xwar"):  # pvm_survival's (and the Inferno's) slot is there while its `present` column is (the caves), the pit's, Castle Wars', Stealing Creation's and Clan Wars' other players likewise
            entry = {"pvp_pit": "pit", "pvp_xcastle": "castlewars", "pvp_xsteal": "players", "pvp_xwar": "clanwars"}.get(src.kind, "npcs")
            at = dict(zip([e for e, _ in entries], np.cumsum([0] + [n for _, n in entries])))[entry]
            alive = next(e for e in src.space["observation"] if e["name"] == entry)["columns"].index({"boss": "boss_alive", "pvm": "npc1_present", "zuk": "npc1_present", "pvp_pit": "foe0_present", "pvp_xcastle": "p0_present", "pvp_xsteal": "p0_present", "pvp_xwar": "foe0_present"}[src.kind])
            cols = next(e for e in src.space["observation"] if e["name"] == entry)["columns"]
            pre = {"pvp_pit": "foe0_", "pvp_xcastle": "p0_", "pvp_xsteal": "p0_", "pvp_xwar": "foe0_"}.get(src.kind)
            width = sum(c.startswith(pre) for c in cols) if pre else src.npc_width  # a slot's own columns (the entry holds more slots than actors)
            for k in range(len(src.actor_map) - slotted):
                row = np.zeros((1, self.obs), np.float32)
                row[0, at + k * width + alive] = 0.5
                lit = to_flat(src.tokens(named(row, entries)))[0]
                for c in np.flatnonzero((lit == 1.0) & (zero != 1.0)):
                    self.when.append(int(c))
                    self.when_col.append(int(at + k * width + alive))
                has_all |= lit[-nt:] > 0.5
        # each source column alone at 0.5: the flat columns it moves and by how much (a boss trip's food is its sharks and
        # the mantas picked up: two columns summed)
        terms: dict[int, list[tuple[int, float]]] = {}
        eye = np.zeros((self.obs, self.obs), np.float32)
        eye[np.arange(self.obs), np.arange(self.obs)] = 0.5
        lit = to_flat(src.tokens(named(eye, entries))) - zero
        for j, c in zip(*np.nonzero(lit)):
            if c not in self.when:
                terms.setdefault(int(c), []).append((int(j), float(lit[j, c] / 0.5)))
        copy = {c: t[0][0] for c, t in terms.items() if len(t) == 1 and abs(t[0][1] - 1.0) < 1e-6}
        more = [(c, j, w) for c, t in terms.items() if c not in copy for j, w in t]
        dst = np.array(sorted(copy), np.int64)
        self.base, self.dst = torch.from_numpy(zero).to(dev), torch.from_numpy(dst).to(dev)
        self.col = torch.tensor([copy[c] for c in dst.tolist()], dtype=torch.long, device=dev)
        self.more_at, self.more_col, self.more_w = (torch.tensor([m[k] for m in more], dtype=dt, device=dev) for k, dt in ((0, torch.long), (1, torch.long), (2, torch.float32)))
        self.when, self.when_col = torch.tensor(self.when, dtype=torch.long, device=dev), torch.tensor(self.when_col, dtype=torch.long, device=dev)
        self.pend_at = sum(w for _, w in split_widths(src.ent.widths, src.actors)[:4])
        shut = np.ones((nm + 1, nm), np.int8)  # row k: source bit k closed; the last row: every bit open
        shut[np.arange(nm), np.arange(nm)] = 0

        def table(obs: dict) -> torch.Tensor:
            u = src.masks(named(shut, heads), obs)
            two = np.full((u.shape[1], 2), nm, np.int64)  # bit nm: always open; nm + 1: never
            for k in range(u.shape[1]):
                needs = np.flatnonzero(u[:-1, k] == 0)
                if not u[-1, k]:
                    two[k] = nm + 1
                elif len(needs) > 2:
                    raise ValueError("a union mask bit that needs more than two source bits has no table here")
                else:
                    two[k, :len(needs)] = needs
            return torch.from_numpy(two).to(dev)
        # a boss space's attack maps by whether the kit is ranged (its general entry's kit_ranged): a table each way,
        # chosen a row at a time by that column of the raw row
        self.ranged_at, self.ors = None, None
        if src.kind == "boss":
            g = next(e for e in src.space["observation"] if e["name"] == "general")["columns"]
            at = dict(zip([e for e, _ in entries], np.cumsum([0] + [n for _, n in entries])))["general"]
            self.ranged_at = int(at + g.index("kit_ranged"))
            pick = lambda v: {"general": np.full((nm + 1, len(g)), v, np.float32)}  # noqa: E731
            self.two, self.two_ranged = table(pick(0.0)), table(pick(1.0))
        elif src.kind in ("pvm", "zuk", "pvp_xsteal"):
            # pvm_survival's attack maps by the kit (the beast's melee or the crossbow): the fast loop plays the caves, the
            # crossbow's (no beast up). Its union bits are ORs of source bits (the weapon open at any slot, a target by
            # the weapon or the barrage), none an AND: each union bit is open where any source bit that alone opens it is.
            # The Inferno's likewise (the ranged attack open at any of its first eight slots), and Stealing Creation's (a
            # blow at any target), with no kit to read
            corp = {"corp": np.zeros((nm + 1, len(next(e for e in src.space["observation"] if e["name"] == "corp")["columns"])), np.float32)} if src.kind == "pvm" else {}
            alone = np.zeros((nm + 1, nm), np.int8)  # row k: source bit k alone open; the last row: every bit closed
            alone[np.arange(nm), np.arange(nm)] = 1
            u = src.masks(named(alone, heads), corp).astype(np.float32)
            self.ors, self.always = torch.from_numpy(u[:-1]).to(dev), torch.from_numpy(u[-1] > 0).to(dev)
            self.two = table(corp)
        else:
            self.two = table({})
        two = self.two.cpu().numpy()
        self.priv_at, self.priv = src.ent.priv_at[src.kind], src.ent.priv
        self.kind = src.kind  # survival_terms reads Fist of Guthix's self row its own way
        # the tokens this source has, the summary last; an actor token it lacks must be one its target mask never opens.
        # Its rows hold src.actors actor tokens; the token network's places are the union's ACTORS (moe.Embed pads to them)
        na = src.actors
        has = np.r_[has_all[:1 + na], np.zeros(ACTORS - na, bool), has_all[1 + na:]]
        if any(two[SIZES[0] + 1 + k, 0] != nm + 1 for k in range(ACTORS) if not has[1 + k]):
            raise ValueError("a target the masks can open has no token: every token must be run")
        if not (has[0] and has[-2] and has[-1]):
            raise ValueError("a source without its self, area or pending token")
        self.tokens = torch.from_numpy(np.flatnonzero(np.r_[has, True])).to(dev)
        self.actors = torch.from_numpy(np.flatnonzero(has[1:1 + ACTORS])).to(dev)  # the actor and item slots it has
        self.items = torch.from_numpy(np.flatnonzero(has[1 + ACTORS:1 + ACTORS + len(ITEM_KINDS)])).to(dev)
        at = np.cumsum(has[1:1 + ACTORS])  # an actor slot's place among `tokens` (after self); one past the last where it has none
        # what the heads read of the trunk's output: the source's actor tokens, then the summary (places among `tokens`)
        self.read = torch.from_numpy(np.r_[1 + np.arange(at[-1]), len(self.tokens) - 1]).to(dev)
        self.actor_at = torch.from_numpy(np.where(has[1:1 + ACTORS], at - 1, len(self.read))).to(dev)  # an actor slot's place among `read`; one past the last where it has none
        self.summary = self.read[-1:]
        self.off = torch.tensor(np.concatenate([[0], np.cumsum(SIZES)[:-1]]), device=dev)
        self.slot = CAP + 1 + torch.arange(CAP, device=dev) * sum(SIZES)
        at = dict(zip([e for e, _ in entries], np.cumsum([0] + [n for _, n in entries])))["self"]
        own = next(e for e in src.space["observation"] if e["name"] == "self")["columns"]
        self.own = {c: int(at + k) for k, c in enumerate(own)}  # the fighter's own columns in the raw row (survival_terms)
        at = dict(zip([e for e, _ in entries], np.cumsum([0] + [n for _, n in entries]))).get("opponent")
        opp = next((e["columns"] for e in src.space["observation"] if e["name"] == "opponent"), [])
        self.opp = {c: int(at + k) for k, c in enumerate(opp)}  # a duel's opponent columns in the raw row (freeze_terms)
        starts = dict(zip([e for e, _ in entries], np.cumsum([0] + [n for _, n in entries])))
        named_cols = lambda name: {c: int(starts[name] + k) for k, c in enumerate(next((e["columns"] for e in src.space["observation"] if e["name"] == name), []))}  # noqa: E731
        self.npc, self.general = named_cols("npcs"), named_cols("general")  # a boss space's NPC and general columns in the raw row (prayer_waste)
        self.kit, self.fight = named_cols("kit"), named_cols("fight")  # a duel's kit and fight columns in the raw row (under_terms, R24's ice waste)
        self.columns = {e["name"]: named_cols(e["name"]) for e in src.space["observation"] if "columns" in e}  # every named entry's (Fast.behaviour)
        # view 1 of a row (unified.OldView): the flat columns it reads 0 at, and those it reads its own way
        view = OldView(src.space)
        self.old_zero, self.old_fight = None, None
        if view.on:
            flat = {}
            for c, raw in copy.items():
                flat.setdefault(raw, []).append(c)
            starts = {e: a for e, (a, _) in view.at.items()}
            self.old_zero = torch.tensor(sorted(c for e, cols in view.zero.items() for k in cols for c in flat[starts[e] + k]), dtype=torch.long, device=dev)
            if view.mini:
                self.old_fight = {k: flat[starts["fight"] + c][0] for k, c in view.fight.items()}
        self.stay_kind = STAY_KIND.get(src.kind, 0)  # whose acts a walk would undo (entity.STAYS); 0: none
        self.stays, self.stay_attacks = (torch.from_numpy(t).to(dev) for t in (STAYS, STAY_ATTACKS))
        self.holds = src.kind in HOLDS  # a goto walk held while it goes on (moe.Hold): the raw columns it reads, the walk mask it shuts
        if self.holds:
            head, *cols = HOLDS[src.kind]
            at = dict(zip([h for h, _ in heads], np.cumsum([0] + [n for _, n in heads])))[head]
            self.go_shut = torch.arange(at + 1, at + dict(heads)[head], device=dev)
            self.hold_cols = [self.columns[e][c] for e, c in cols]

    def kinds(self, x: torch.Tensor) -> torch.Tensor | None:
        """The heads' [kinds] for rows [x] of this source: None where no act of its stays."""
        return x.new_full((len(x),), self.stay_kind, dtype=torch.long) if self.stay_kind else None

    def stayed(self, union: torch.Tensor) -> torch.Tensor:
        """Whether each row's act stays (entity.STAYS): its walk heads then chose nothing."""
        return staying(self.stays, self.stay_attacks, self.stay_kind, union)

    def old(self, x: torch.Tensor) -> torch.Tensor:
        """Flat rows [x] in view 1 (unified.OldView), as a teacher or a rival trained on it reads them."""
        if self.old_zero is None:
            return x
        x = x.clone()
        if c := self.old_fight:
            x[:, c["prayed_right"]] = ((x[:, c["opp_hit_confidence"]] > 0) & (x[:, c["opp_hit_off_prayer"]] < 1)).to(x.dtype)
            x[:, c["opp_prayed_right"]] = (x[:, c["opp_pray_correct"]] > 0).to(x.dtype)
            x[:, c["damage_ratio"]] = 0.5 * (x[:, c["damage_ratio"]] > 0)
        x[:, self.old_zero] = 0.0
        return x

    def settle(self, union: torch.Tensor) -> torch.Tensor:
        """Union actions as they are sent (Source.settle): the walk heads none where the act stays."""
        if not self.stay_kind:
            return union
        out = union.clone()
        out[:, list(WALKS)] = out[:, list(WALKS)].masked_fill(self.stayed(union)[:, None], 0)
        return out

    def flat(self, raw: torch.Tensor, d: torch.Tensor, held: torch.Tensor, queue: torch.Tensor) -> torch.Tensor:
        """The flat rows of [raw] with the pending token entity.pending lays out: the delay [d] one-hot, then the
        newest [held] of [queue]'s union actions (rows x CAP x heads, newest first) one-hot a head."""
        n = len(raw)
        x = self.base.repeat(n, 1)
        x[:, self.dst] = raw[:, self.col]
        if len(self.more_at):
            x.index_add_(1, self.more_at, raw[:, self.more_col] * self.more_w.to(raw.dtype))
        if len(self.when):
            x[:, self.when] = (raw[:, self.when_col] > 0).to(x.dtype)
        p = x[:, self.pend_at:self.pend_at + PENDING]
        p.scatter_(1, d[:, None], 1.0)
        live = (torch.arange(CAP, device=raw.device) < held[:, None])[:, :, None].expand(-1, -1, len(SIZES))
        p.scatter_(1, (self.slot[:, None] + self.off + queue).reshape(n, -1), live.reshape(n, -1).to(x.dtype))
        return x

    def mask(self, m: torch.Tensor, raw: torch.Tensor | None = None) -> torch.Tensor:
        """The union masks of source masks [m]; a boss space's by its rows' kit ([raw]: the rows they came with)."""
        if self.ors is not None:
            return (((m.float() @ self.ors) > 0) | self.always).to(m.dtype)
        m = F.pad(m, (0, 2))
        m[:, -2] = 1
        out = m[:, self.two[:, 0]] & m[:, self.two[:, 1]]
        if self.ranged_at is not None:
            ranged = m[:, self.two_ranged[:, 0]] & m[:, self.two_ranged[:, 1]]
            out = torch.where(raw[:, self.ranged_at, None] > 0.5, ranged, out)
        return out

    def privileged(self, raw: torch.Tensor) -> torch.Tensor:
        out = raw.new_zeros(len(raw), self.priv)
        out[:, self.priv_at:self.priv_at + raw.shape[1] - self.obs] = raw[:, self.obs:]
        return out


def embed(emb: Embed, wire: Wire, x: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
    """Embed.forward for the tokens the wire's source has, in their order, the summary last: a slot it lacks is not
    projected."""
    p = emb.pieces(x)
    e = lambda k, v: emb.proj[k](emb.norm[k](v))  # noqa: E731
    own = e("self", p["self"])[:, None]
    tok = torch.cat([own, e("actor", p["actor"].index_select(1, wire.actors)), e("item", p["item"].index_select(1, wire.items)),
                     e("area", p["area"])[:, None], e("pending", p["pending"])[:, None], own.new_zeros(len(x), 1, emb.pos.shape[1])], 1)
    present = torch.cat([p["present"].index_select(1, wire.tokens[:-1]) > 0.5, torch.ones(len(x), 1, dtype=torch.bool, device=x.device)], 1)
    return tok + emb.pos.index_select(0, wire.tokens).to(tok.dtype), present  # the tokens stay in the projections' type (bfloat16 under --amp)


def attend(m: torch.nn.MultiheadAttention, q: torch.Tensor, h: torch.Tensor, present: torch.Tensor) -> torch.Tensor:
    """nn.MultiheadAttention's forward with its own weights, the queries [q] (B, Q, d) over the keys and values of [h]
    (B, L, d), an absent token no key: as plain matmuls, without the module's transposes, packed projection and
    attention kernel (which cost the same for one query as for thirteen)."""
    b, e, heads = len(h), m.embed_dim, m.num_heads
    (wq, wk, wv), (bq, bk, bv) = m.in_proj_weight.split(e), m.in_proj_bias.split(e)
    if torch.compiler.is_compiling():
        # compiled: the scores and the mix as two sums over the tokens where the projections laid them (B, L, heads,
        # e / heads), which Inductor makes one kernel each, in float32; the matmuls' way moves the heads forward first,
        # a copy of every projection each way (measured: the forward 470k -> 509k rows/s, a step 162k -> 167k)
        lq = F.linear(q, wq, bq)
        cut = lambda t: t.float().view(b, -1, heads, e // heads)  # noqa: E731
        qh, kh, vh = cut(lq), cut(F.linear(h, wk, bk)), cut(F.linear(h, wv, bv))
        w = (qh.unsqueeze(2) * kh.unsqueeze(1)).sum(-1) * (1.0 / math.sqrt(e // heads))  # (B, Q, L, heads)
        w = w.masked_fill(~present[:, None, :, None], float("-inf")).softmax(2)
        return m.out_proj((w.unsqueeze(-1) * vh.unsqueeze(1)).sum(2).reshape(b, -1, e).to(lq.dtype))
    split = lambda t: t.view(b, -1, heads, e // heads).transpose(1, 2)  # noqa: E731
    qh, kh, vh = split(F.linear(q, wq, bq)), split(F.linear(h, wk, bk)), split(F.linear(h, wv, bv))
    w = (qh @ kh.transpose(-1, -2)) * (1.0 / math.sqrt(e // heads))
    w = w.float().masked_fill(~present[:, None, None, :], float("-inf")).softmax(-1).to(qh.dtype)
    return m.out_proj((w @ vh).transpose(1, 2).reshape(b, -1, e))


def encode(enc: Encoder, tok: torch.Tensor, present: torch.Tensor, read: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
    """Encoder.forward for the tokens at [read], which are all a head or the critic takes of it: the layers before the
    last whole, the last one's attention asked for those tokens alone (over every token's key) and its FFN and the
    final norm run on them alone. A dense FFN is a token's own, so they come out as the whole layer's would; a
    mixture of experts balances its load over every token, so its layers run whole, as moe.Layer has them."""
    aux, last = tok.new_zeros(()), len(enc.layers) - 1
    for i, layer in enumerate(enc.layers):
        if not isinstance(layer.ffn, Dense):
            tok, more = layer(tok, present)
            aux = aux + more
            continue
        h = layer.n1(tok)
        x = tok + attend(layer.attn, h, h, present) if i < last else tok.index_select(1, read) + attend(layer.attn, h.index_select(1, read), h, present)
        tok = x + layer.ffn(layer.n2(x))[0]
    return enc.norm(tok if isinstance(enc.layers[last].ffn, Dense) else tok.index_select(1, read)), aux / len(enc.layers)


def policy(net: EntityNet | EgoNet, wire: Wire, x: torch.Tensor, mask: torch.Tensor, actions: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]:
    """EntityNet.features and its heads over the tokens the wire's source has: the actions (drawn, or [actions]), their
    log probability, each head's entropy and the trunk's load-balancing loss. A token the source lacks is masked out of
    attention and read by no head its masks leave open, so the rest come out as the whole row's would. The ego network
    runs the actor slots the source has (EgoNet.policy)."""
    if isinstance(net, EgoNet):
        return *net.policy(x, mask, actions, wire.actors, kinds=wire.kinds(x)), x.new_zeros(())
    h, aux = encode(net.trunk, *embed(net.embed, wire, x), wire.read)
    actors = torch.cat([h, h.new_zeros(len(x), 1, h.shape[-1])], 1).index_select(1, wire.actor_at)
    return *net.heads(h[:, -1], actors, mask, actions, kinds=wire.kinds(x)), aux


def value(net: EntityNet | EgoNet, wire: Wire, x: torch.Tensor, priv: torch.Tensor) -> torch.Tensor:
    """EntityNet.value over the tokens the wire's source has."""
    if isinstance(net, EgoNet):
        return net.value(x, priv, wire.actors)
    h, _ = encode(net.critic_trunk, *embed(net.critic_embed, wire, x), wire.summary)
    return net.critic(torch.cat([h[:, 0], net.critic_norm(priv)], -1)).squeeze(-1)


def both(net: EntityNet | EgoNet, wire: Wire, x: torch.Tensor, mask: torch.Tensor, priv: torch.Tensor, actions: torch.Tensor | None = None,
         ret: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]:
    """policy's four and the value of the same rows (with [ret]: the value loss against it): the ego network's in one
    pass over its torso, the token network's from its two trunks."""
    if isinstance(net, EgoNet):
        u, lp, ents, v = net.both(x, mask, priv, actions, wire.actors, ret, wire.kinds(x))
        return u, lp, ents, x.new_zeros(()), v
    v = value(net, wire, x, priv).float()
    return *policy(net, wire, x, mask, actions), v if ret is None else 0.5 * (v - ret).pow(2).mean()


class Seat(torch.nn.Module):
    """policy's draw as a module's forward, for torch.func to run with each version's weights."""

    def __init__(self, net: EntityNet, wire: Wire):
        super().__init__()
        self.net, self.wire = net, wire

    def forward(self, x: torch.Tensor, mask: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        return policy(self.net, self.wire, x, mask)[:2]


def stacked(seat: Seat, nets: list[EntityNet]) -> Callable[[torch.Tensor, torch.Tensor], tuple[torch.Tensor, torch.Tensor]]:
    """[nets] (one architecture, [seat]'s) as one forward: rows (V, B, ...) in, each net's draw and its log probability
    on its own B rows out."""
    params, buffers = ({"net." + k: v for k, v in part.items()} for part in stack_module_state(nets))

    def one(p: dict, b: dict, x: torch.Tensor, mask: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        return functional_call(seat, (p, b), (x, mask))
    return lambda x, mask: vmap(one, randomness="different")(params, buffers, x, mask)


class Reactions:
    """latency.Reaction on tensors: each row's last CAP choices, newest first, as source actions (what lands) and union
    actions (what the pending token shows), and how many it has made this fight. The delays are the caller's."""

    def __init__(self, n: int, heads: int, dev: torch.device):
        self.src = torch.zeros((n, CAP, heads), dtype=torch.long, device=dev)
        self.uni = torch.zeros((n, CAP, len(SIZES)), dtype=torch.long, device=dev)
        self.made = torch.zeros(n, dtype=torch.long, device=dev)

    def held(self, d: torch.Tensor) -> torch.Tensor:
        """How many of a row's choices are on their way."""
        return torch.minimum(self.made, d)

    def land(self, src: torch.Tensor, uni: torch.Tensor, d: torch.Tensor) -> torch.Tensor:
        """This tick's choices in; what lands this tick out: the choice made d ticks ago, nothing (every head 0) while a
        fight's first d are on their way."""
        k = (d - 1).clamp(min=0)[:, None, None].expand(-1, 1, src.shape[1])
        late = self.src.gather(1, k).squeeze(1) * (self.made >= d)[:, None]
        out = torch.where((d == 0)[:, None], src, late)
        self.src, self.uni = torch.cat([src[:, None], self.src[:, :-1]], 1), torch.cat([uni[:, None], self.uni[:, :-1]], 1)
        self.made = (self.made + 1).clamp(max=CAP)
        return out


def gae(rew: torch.Tensor, val: torch.Tensor, last: torch.Tensor, term: torch.Tensor, trunc: torch.Tensor, gamma: float, lam: float) -> torch.Tensor:
    """ppo.gae on the device: the same rule over a (T, N) rollout under next-step autoreset."""
    adv, nxt = torch.zeros_like(rew), torch.zeros_like(last)
    for t in reversed(range(len(rew))):
        boot = torch.where(term[t], 0.0, last if t == len(rew) - 1 else val[t + 1])
        nxt = rew[t] + gamma * boot - val[t] + gamma * lam * torch.where(term[t] | trunc[t], 0.0, nxt)
        adv[t] = nxt
    return adv


BOSS_HITPOINTS = {"graardor": 255, "zilyana": 255, "corp": 2000}  # the seat's Bench bosses (--pvm-pay bench)


def pvm_extras(a: argparse.Namespace) -> dict:
    """The seat's reset knobs: --pvm-familiar (one familiar, or a draw's weights), --pvm-prayer-pay (each style's
    blocked damage paid), --pvm-kit-draw (the tank kit's share of the draws), --pvm-floor (the bosses' drops on the floor),
    --pvm-respawn (the world's respawn dial, grade.RESPAWN on the Bench); each left out when unset."""
    kv = lambda text: {k: float(v) for k, v in (x.split("=") for x in text.split(","))}  # noqa: E731
    return ({"familiar": kv(a.pvm_familiar) if "=" in a.pvm_familiar else a.pvm_familiar} if a.pvm_familiar else {}) \
        | ({"prayer_pay": {"melee": 0.0, "ranged": 0.0, "magic": 0.0} | kv(a.pvm_prayer_pay)} if a.pvm_prayer_pay else {}) \
        | ({"kit_draw": {"tank": a.pvm_kit_draw}} if a.pvm_kit_draw else {}) \
        | ({"floor": True} if a.pvm_floor else {}) | ({"respawn": a.pvm_respawn} if a.pvm_respawn != 1.0 else {})


def macro_terms(info: np.ndarray, prayer: float, freeze: float, no_prayer: float) -> np.ndarray:
    """ppo.macro_terms over the kernel's info rows (duel.rs INFO: protected 6, hit_off 7, frozen_me 8, frozen_opp 9,
    no_prayer 10, reset 12): a reset's row gets 0."""
    out = prayer * (info[:, 6] + info[:, 7]) + freeze * (info[:, 9] - info[:, 8]) - no_prayer * (info[:, 10] != 0)
    return np.where(info[:, 12] > 0, 0.0, out).astype(np.float32)


LOW_HP = 0.35  # rs_rl.skills.LOW: a hitpoints share low enough that not eating is the mistake
HEALS = (0.0, 20.0, 18.0, 38.0)  # the union food head's options (none, shark, karambwan, both) in hitpoints healed
FOOD, POTION, BREW, RESTORE = NAMES.index("food"), NAMES.index("potion"), 1, 2  # union heads; the potion head's brew and restore (entity.POTIONS)
DRY = 0.25  # --caves-dry-restore's prayer share: at or under it a super restore's 32 points are never wasted
GAME_ACT = NAMES.index("familiar")  # union head: fog's game acts (entity.FOG_FAMILIAR)
FOG_HEALS = (0.0, 15.0, 0.0, 15.0)  # a Fist of Guthix bandage on the food head heals 15 (FogRules.BANDAGE_HEAL)
SURVIVAL = ("low_open", "uneaten", "low_eats", "combo_low", "wasted", "brews", "brew_idle")  # survival_terms' counts


def survival_terms(wire: Wire, raw: torch.Tensor, um: torch.Tensor, union: torch.Tensor, low: float, waste: float, brew_idle: float,
                   bar: float | torch.Tensor = LOW_HP, delay: int | torch.Tensor = 0) -> tuple[torch.Tensor, torch.Tensor]:
    """R22's reward terms on each row's choice, from its raw row, union masks [um] and union
    choice: a low tick (hitpoints at LOW_HP or under, alive) whose food or karambwan is open and not chosen costs [low]
    times the share of the open ones left (a shark alone with both open costs half: the combo eat costs nothing); an eat
    pays -[waste] for each 20 of its heal past the hitpoints missing (food wasted: 20 less the hitpoints missing for a
    shark); a brew sip that lands on a tick the attack is ready (its timer within the row's reaction [delay]) costs
    [brew_idle], whatever attack goes with it: the sip's click stops the fight (the engine's clear_pulse), so the ready
    swing is held, and the duel's forced engagement shuts the attack head's none on a ready tick (brew, then swing: the
    sip the tick before). No brew-chosen low tick costs anything (it heals). Returns the term a row and the
    counts SURVIVAL names over the rows (an online, chosen-not-landed reading of rs_rl.skills' no_eat_low and
    combo_when_low). Fist of Guthix's row (R21) has no maximum or attack timer: its hitpoints are a share of 99, its
    bandage the food head's first option (FOG_HEALS), landing only on a step with no game act on the familiar head
    (Source.to_source sends one fog act a step), and it has no brews."""
    S = lambda c: raw[:, wire.own[c]]  # noqa: E731
    fog = wire.kind == "pvp_fog"
    hp = S("hitpoints") if fog else S("hitpoints") / S("max_hitpoints").clamp(min=1e-6)
    missing = ((1 - S("hitpoints")) if fog else (S("max_hitpoints") - S("hitpoints"))).clamp(min=0) * 99
    off = [0, *np.cumsum(SIZES)[:-1].tolist()]
    fo, po = union[:, FOOD], union[:, POTION]
    if fog:
        fo = torch.where(union[:, GAME_ACT] > 0, torch.zeros_like(fo), fo)
    o_food, o_combo, o_brew = um[:, off[FOOD] + 1] > 0, um[:, off[FOOD] + 2] > 0, um[:, off[POTION] + BREW] > 0
    brew = (po == BREW) & o_brew
    ate_food, ate_combo = (fo == 1) | (fo == 3), (fo == 2) | (fo == 3)
    is_low = (hp <= bar) & (S("hitpoints") > 0)  # [bar]: LOW_HP, or a row's boss's own (FastPvM.low_bar)
    opened = o_food.float() + o_combo.float()
    left = (o_food & ~ate_food).float() + (o_combo & ~ate_combo).float()
    lowo = is_low & (opened > 0)
    miss = torch.where(lowo & ~brew, left / opened.clamp(min=1), torch.zeros_like(hp))
    wasted = (torch.tensor(FOG_HEALS if fog else HEALS, device=raw.device, dtype=hp.dtype)[fo] - missing).clamp(min=0) / 20.0
    idle = torch.zeros_like(brew) if fog else brew & (S("ticks_to_next_attack") * 8 <= delay)
    term = -low * miss - waste * wasted - brew_idle * idle.float()
    eats = lowo & (fo > 0)
    counts = torch.stack([lowo.sum(), (lowo & (fo == 0) & ~brew).sum(), eats.sum(), (eats & (fo == 3)).sum(), wasted.sum(), brew.sum(), idle.sum()]).float()
    return term, counts


def freeze_terms(wire: Wire, raw: torch.Tensor, coef: float) -> tuple[torch.Tensor, torch.Tensor]:
    """R24's reward term: a tick with the target frozen pays [coef] when the fighter stands under
    it or, the target holding a melee weapon, out of its reach (rs_rl.skills' reading: distance over 1.5 tiles). Returns
    the term a row and the counts frozen ticks, under, out of a frozen meleer's reach, frozen meleer ticks."""
    S, O = (lambda c: raw[:, wire.own[c]]), (lambda c: raw[:, wire.opp[c]])  # noqa: E731
    frozen = O("frozen_ticks") > 0
    melee = frozen & (O("weapon_melee") >= O("weapon_ranged")) & (O("weapon_melee") >= O("weapon_magic")) & (O("weapon_melee") > 0.5)
    under = frozen & (S("under_opponent") > 0.5)
    away = melee & (O("distance") * 10 > 1.5)
    return coef * (under | away).float(), torch.stack([frozen.sum(), under.sum(), away.sum(), melee.sum()]).float()


def under_terms(wire: Wire, raw: torch.Tensor, coef: float) -> tuple[torch.Tensor, torch.Tensor]:
    """R24 re-scoped: a tick under a frozen target holding a melee weapon pays [coef], and only
    where the fighter's kit is melee alone (no magic or ranged set, no ice barrage). By the engine's rules a frozen
    meleer cannot reach an adjacent tile and nobody swings from a shared one, so for a meleer under is the
    frozen target's hits denied with the step out ready; a hybrid does better out of reach
    with its ranged and magic (freeze_terms' reach), so it is not paid here. Returns the term a row and the counts
    frozen-meleer ticks in a melee kit, under."""
    S, O, K = (lambda c: raw[:, wire.own[c]]), (lambda c: raw[:, wire.opp[c]]), (lambda c: raw[:, wire.kit[c]])  # noqa: E731
    melee_kit = (K("has_magic_set") < 0.5) & (K("has_ranged_set") < 0.5) & (K("has_ice_barrage") < 0.5)
    on = melee_kit & (O("frozen_ticks") > 0) & (O("weapon_melee") >= O("weapon_ranged")) & (O("weapon_melee") >= O("weapon_magic")) & (O("weapon_melee") > 0.5)
    under = on & (S("under_opponent") > 0.5)
    return coef * under.float(), torch.stack([on.sum(), under.sum()]).float()


def ice_wasted(wire: Wire, before: np.ndarray, after: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """R24: an ice barrage that went out this step (the fighter's casts fell, [before] to [after]) and whether it went
    at a target already frozen or immune to a freeze ([before]: rs_rl.skills' ice_wasted on the step)."""
    cast = (before[:, wire.own["ice_barrage_casts"]] - after[:, wire.own["ice_barrage_casts"]]) * 28 > 0.5
    held = (before[:, wire.opp["frozen_ticks"]] > 0) | (before[:, wire.fight["opp_freeze_immunity"]] > 0)
    return cast, cast & held


def prayer_drain(before: np.ndarray, after: np.ndarray, live: np.ndarray) -> np.ndarray:
    """R23's second stage: the prayer points each row spent over a step, from its prayer column (points / 99) before and
    after; a sip's rise is no spend, a row that started an episode this step ([live] False) spent none."""
    return np.where(live, np.clip(before - after, 0.0, None) * 99.0, 0.0).astype(np.float32)


# R23's third stage: each prayer's drain weight (data's prayer lines: 0.6 / drain points every second tick), the boost's
# by the kit (Piety's drain 2, Eagle Eye's 3) and each overhead's (magic and missiles 3, melee 4)
DRAIN_WEIGHT = {"piety": 1 / 2, "eagle": 1 / 3, "protect_magic": 1 / 3, "protect_missiles": 1 / 3, "protect_melee": 1 / 4}


def prayer_waste(wire: Wire, before: np.ndarray, after: np.ndarray, spent: np.ndarray, window: float) -> np.ndarray:
    """R23's third stage: the points of [spent] (prayer_drain's, a row a step) that went on a
    prayer doing nothing. The prayers on are the step's (the [after] row's); the boost does nothing when no swing of its
    own comes within [window] ticks (the [before] row: attacking, its attack timer), an overhead when no source can hit
    within [window] (no NPC alive and attacking it with its timer that near, nothing on its way to it). A step's points
    are shared among the prayers on by their drains (DRAIN_WEIGHT)."""
    B, A = (lambda c: before[:, wire.own[c]]), (lambda c: after[:, wire.own[c]])  # noqa: E731
    swing = (B("attacking") > 0.5) & (B("ticks_to_next_attack") * 8 <= window)
    threat = B("incoming_count") > 0
    for slot in sorted({c[:-len("_alive")] for c in wire.npc if c.endswith("_alive")}):
        N = lambda c: before[:, wire.npc[f"{slot}_{c}"]]  # noqa: E731
        threat |= (N("alive") > 0.5) & (N("attacking_me") > 0.5) & (N("ticks_to_next_attack") * 8 <= window)
    ranged = before[:, wire.general["kit_ranged"]] > 0.5 if "kit_ranged" in wire.general else np.zeros(len(before), bool)
    boost = (A("boost_on") > 0.5) * np.where(ranged, DRAIN_WEIGHT["eagle"], DRAIN_WEIGHT["piety"])
    over = sum((A(c) > 0.5) * DRAIN_WEIGHT[c] for c in ("protect_magic", "protect_missiles", "protect_melee"))
    waste = boost * ~swing + over * ~threat
    return np.where(boost + over > 0, spent * waste / np.maximum(boost + over, 1e-9), 0.0).astype(np.float32)


def boost_waste(wire: Wire, before: np.ndarray, after: np.ndarray, spent: np.ndarray, window: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """R23's fourth stage, the lazy flick of the boost alone: of the points [spent] a row a step
    (prayer_drain's), the boost's share by the drains (DRAIN_WEIGHT, as prayer_waste shares them), and of that the part
    on a boost with no swing of its own within the row's [window] ticks (the [before] row: attacking, its attack timer).
    The window is the row's reaction delay, so a flick clicked as early as the delay asks is never charged; an
    overhead is never charged (the overhead held). Returns (boost points, boost points wasted) a row."""
    B, A = (lambda c: before[:, wire.own[c]]), (lambda c: after[:, wire.own[c]])  # noqa: E731
    swing = (B("attacking") > 0.5) & (B("ticks_to_next_attack") * 8 <= window)
    ranged = before[:, wire.general["kit_ranged"]] > 0.5 if "kit_ranged" in wire.general else np.zeros(len(before), bool)
    boost = (A("boost_on") > 0.5) * np.where(ranged, DRAIN_WEIGHT["eagle"], DRAIN_WEIGHT["piety"])
    over = sum((A(c) > 0.5) * DRAIN_WEIGHT[c] for c in ("protect_magic", "protect_missiles", "protect_melee"))
    mine = np.where(boost > 0, spent * boost / np.maximum(boost + over, 1e-9), 0.0).astype(np.float32)
    return mine, np.where(swing, 0.0, mine).astype(np.float32)


MOVE, UNDER = NAMES.index("move"), MOVES.index("under")
# R17's skills (rl/experiments.jsonl r17-prereg): the fact a row shows (r17_facts), the head and option it calls for,
# and the training measure that says it is done (the metrics row's section and key, the bar, and whether more is better)
R17_SKILLS = {
    "low_eat": {"fact": "low_hp", "head": FOOD, "option": 1, "measure": ("survival", "uneaten"), "bar": 0.10, "higher": False},
    "step_under": {"fact": "frozen", "head": MOVE, "option": UNDER, "measure": ("under", "under"), "bar": 0.5, "higher": True},
}
PROBE_ROWS = 4096  # the diagnosis's fixed probe set (r17-prereg)


def r17_facts(wire: Wire, raw: torch.Tensor, um: torch.Tensor) -> dict[str, torch.Tensor]:
    """Each R17 fact a row shows, from its raw row and union masks: low_hp, the fighter alive at LOW_HP or under with
    its food open (survival_terms' low tick); frozen, a frozen meleer before a fighter whose kit is melee alone
    (under_terms' tick, where stepping under pays)."""
    S, O, K = (lambda c: raw[:, wire.own[c]]), (lambda c: raw[:, wire.opp[c]]), (lambda c: raw[:, wire.kit[c]])  # noqa: E731
    off = [0, *np.cumsum(SIZES)[:-1].tolist()]
    hp = S("hitpoints") / S("max_hitpoints").clamp(min=1e-6)
    low = (hp <= LOW_HP) & (S("hitpoints") > 0) & (um[:, off[FOOD] + 1] > 0)
    melee_kit = (K("has_magic_set") < 0.5) & (K("has_ranged_set") < 0.5) & (K("has_ice_barrage") < 0.5)
    frozen = melee_kit & (O("frozen_ticks") > 0) & (O("weapon_melee") >= O("weapon_ranged")) & (O("weapon_melee") >= O("weapon_magic")) & (O("weapon_melee") > 0.5)
    return {"low_hp": low, "frozen": frozen}


def survival_row(counts: torch.Tensor) -> dict:
    """An update's survival counts as the metrics row's shares: low ticks with an eat open and none chosen, the combo's
    share of low eats, food wasted (in sharks) and brews with the attack ready and idle."""
    c = dict(zip(SURVIVAL, counts.tolist()))
    share = lambda a, b: round(c[a] / c[b], 4) if c[b] else None  # noqa: E731
    return {"low_open": int(c["low_open"]), "uneaten": share("uneaten", "low_open"), "combo_low": share("combo_low", "low_eats"),
            "wasted": round(c["wasted"], 1), "brews": int(c["brews"]), "brew_idle": share("brew_idle", "brews")}


def parse_drill(spec: str) -> dict:
    """--duel-drill's k=v,...: hp=a:b and prayer=a:b each side's share it starts with (a alone: the first side; 0
    leaves a side full), no_food=1 the second side's food out, hit_scale=s the second side's hits scaled, frozen=k the
    second side frozen k ticks at each fight's start (R24) (KernelDuelEnv's drill)."""
    out: dict = {}
    for kv in filter(None, spec.split(",")):
        k, v = kv.split("=")
        if k in ("hp", "prayer"):
            ab = [float(x) for x in v.split(":")]
            out[k] = (ab[0], ab[1] if len(ab) > 1 else 0.0)
        elif k == "no_food":
            out[k] = bool(int(v))
        elif k == "hit_scale":
            out[k] = float(v)
        elif k == "frozen":
            out[k] = int(v)
        else:
            raise ValueError(f"--duel-drill has no {k} (hp, prayer, no_food, hit_scale, frozen)")
    return out


class Fast(Trainer):
    """unified.Trainer with the kernel's duel group stepped and learnt from on the device (its net, optimiser, resume,
    checkpoints and the group's own-version pool are the Trainer's)."""

    def __init__(self, args):
        if not args.duel_kernel or args.duel_urls or args.boss_urls or args.surv_urls:
            raise ValueError("the fast loop plays the kernel's duels only (--duel-kernel): worlds are rs_rl.unified's")
        if args.duel_teacher or args.speed_teacher or args.micro or args.trunk == "lm":
            raise ValueError("the fast loop has no teachers, micro-batches or LM trunk: rs_rl.unified has")
        if args.duel_task == "fog" and (args.scripted_frac or args.survival_lessons):
            raise ValueError("fog (R21) trains on self-play, own versions and entity checkpoints (--duel-pool), its lessons FOG_LESSONS: the duel lessons' bots play the duel's space")
        if args.venge and args.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars"):
            raise ValueError("--venge opens duel_macro's venge head (R31): the minigames' spaces have none")
        if args.duel_task in ("bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars") and (args.scripted_frac or args.survival_lessons or (args.lessons and args.duel_task not in ("wild", "castlewars", "stealingcreation")) or args.duel_drill):
            raise ValueError(f"{args.duel_task} (R21, R32) trains on self-play, own versions and entity checkpoints (--duel-pool), wild's lessons WILD_LESSONS and Castle Wars' and Stealing Creation's role lessons CW_LESSONS and SC_LESSONS: the duel's bots and drills play the duel's space")
        if args.duel_task == "castlewars" and args.lessons and not args.cw_roles:
            raise ValueError("Castle Wars' lessons (CW_LESSONS) are role drills: they need --cw-roles")
        if args.duel_task == "stealingcreation" and args.lessons and not args.sc_roles:
            raise ValueError("Stealing Creation's lessons (SC_LESSONS) are role drills: they need --sc-roles")
        args.act_device = args.device
        pool, args.duel_pool = args.duel_pool, []  # unified's pool reads specialists alone; the fixed opponents here are Frozen
        super().__init__(args)
        args.duel_pool = pool
        g = self.g = self.groups[0]
        dev, env, self.n = self.dev, g.env, g.n
        if args.duel_drill:  # R22: every fight from the drill's start (the kernel's own option); fog's a FOG_DRILLS name
            env.reset_args["drill"] = args.duel_drill if args.duel_task == "fog" else parse_drill(args.duel_drill)
        if args.tank or args.stack:  # R30 (d): duel_macro's tank, and the stack options (the dark bow's special, the maul twice), open
            if args.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars"):
                raise ValueError("--tank and --stack open duel_macro's options: fog, bounty and wild have their own spaces")
            env.reset_args |= {"tank": args.tank, "stack": args.stack}
        from .grade import GAME_ARGS
        env.reset_args |= {k: GAME_ARGS[k] for k in ("rune_saving", "staves")}  # the Bench's and Express's in every game: without the first a mage has 30 casts
        self.places: list[dict] = []
        if args.teams:
            env.reset_args["pool"], self.places = side_pool(args.teams)
        if args.venge:  # R31: the venge head open (Vengeance on the Lunar kits)
            env.reset_args["venge"] = True
        # R34: --free-share of the fights without forced engagement, as at the Duel Arena: the kernel's engagement is the
        # attack head's none shut on a due tick (duel/space.rs), so an unengaged fight's two rows keep it open; drawn a
        # fight at a time (assign)
        if args.free_share and args.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars"):
            raise ValueError("--free-share lifts duel_macro's forced engagement (R34): the minigames' spaces have none")
        self.free = np.zeros(self.n // 2, bool)
        self.none_at = sum(k for _, k in env.heads[:[h for h, _ in env.heads].index("attack")]) if args.free_share else 0
        if args.clicks:  # R33: a human click budget a tick, drawn per fight and side (or one number for every side)
            if args.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars"):
                raise ValueError("--clicks is duel_macro's click budget (R33): the minigames' spaces have none")
            lo, _, hi = args.clicks.partition(",")
            env.reset_args["clicks"] = [int(lo), int(hi)] if hi else int(lo)
        self.vng = np.zeros(4)  # R31: the own rows' Vengeance (info 16-19: casts, hidden on its own special, specials at it, while on)
        if args.gear:  # every side with no kit drawn from the wide gear draw (rs_kernel::duel::gear)
            if args.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars"):
                raise ValueError("--gear draws duel_macro's sides: the minigames draw their own")
            env.reset_args["gear"] = args.gear
        if args.arms or args.gear:  # the arms' options open (a gear draw's loadouts are drawn for them)
            if args.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars"):
                raise ValueError("--arms opens duel_macro's options: the minigames have their own spaces")
            env.reset_args["arms"] = True
        if args.duel_kit:  # a lesson's fixed kit on every side the kernel does not play (several: by pair, in turn)
            if bad := set(kits := args.duel_kit.split(",")) - set(KITS):
                raise ValueError(f"--duel-kit names no kit {sorted(bad)}")
            env.kits = [None if r % 2 and g.scripted[r // 2] else kits[r // 2 % len(kits)] for r in range(self.n)]
        self.surv = torch.zeros(len(SURVIVAL), device=dev)  # survival_terms' counts over the update's own rows
        self.frz = torch.zeros(4, device=dev)  # freeze_terms' counts over the update's own rows
        self.und = torch.zeros(2, device=dev)  # under_terms' counts
        self.ice = np.zeros(2)  # the own rows' barrages and those at a frozen or immune target (ice_wasted)
        if args.sc_scripted:  # the live world's bots on the red team of that share of the games (whole games, so a team is one player)
            if args.duel_task != "stealingcreation":
                raise ValueError("--sc-scripted is Stealing Creation's (the kernel's ScBrains)")
            seats, pairs = env.seats, self.n // 2
            games = self.n // seats
            chosen = g.rng.permutation(games) < round(games * args.sc_scripted)
            g.scripted = np.array([chosen[2 * p // seats] for p in range(pairs)])
            env.scripted = [bool(r % 2 and g.scripted[r // 2]) for r in range(self.n)]
            for p in range(pairs):  # each game's pairs its first pair's draw (Fast.assign's rule)
                first = env.game_first[p]
                if first == p:
                    g.assign(p)
                else:
                    g.side[p] = g.side[first]
        if args.scripted_role:  # R24: the kernel's scripted sides in one role (competence still drawn)
            env.scripted = [{"role": args.scripted_role} if s is True else s for s in env.scripted]  # the Duel Arena bots, not the maxed main
        self.surv_log: list[np.ndarray] = []  # each update's counts in the lesson (a survival lesson's pass: skilled)
        args.survival_stats = args.survival_stats or args.survival_lessons
        self.frozen = [Frozen(spec, for_task(self.full, args.duel_task), self.ent, dev) for spec in pool]
        self.bots = Bots(args.bot, args.duel_task, getattr(env, "seats", 2), self.placed) if args.bot else None
        if (args.bot_play or args.bot_teach) and not self.bots:
            raise ValueError("--bot-play and --bot-teach play the panel bot --bot names")
        if args.bot_play:  # a fixed opponent side, as a Frozen
            self.frozen.append(self.bots)
        self.opps = [Bots(spec, args.duel_task, getattr(env, "seats", 2), self.placed) for spec in args.bot_opp]  # the loop's opponent bots
        if len({o.name for o in self.opps} | ({self.bots.name} if args.bot_play else set())) < len(self.opps) + bool(args.bot_play):
            raise ValueError("--bot-opp: each opponent bot once (and not --bot's)")
        self.frozen += self.opps
        self.taught = np.arange(self.n) < round(self.n // (seats := getattr(env, "seats", 2)) * args.bot_teach) * seats if args.bot_teach else np.zeros(self.n, bool)
        self.frozen_at = {f.name: k for k, f in enumerate(self.frozen)}
        if args.lessons and (missing := {o for les in self.course() for o in les["opponents"]} - {BOT, MAXED, BURST, VERSIONS} - set(self.frozen_at)):
            raise ValueError(f"the lessons' opponents need --duel-pool entries named {sorted(missing)}")
        if args.prayer_reward_from and not args.lessons:
            raise ValueError("--prayer-reward-from names a lesson: it needs --lessons")
        self.prayer_from = [les["name"] for les in self.course()].index(args.prayer_reward_from) if args.prayer_reward_from else 0  # R21: the stage --prayer-reward pays from
        self.faced: list[dict] = []  # every fight against an opponent not itself: the stage, the opponent, the learner's score
        self.shares: dict[str, float] | None = None  # with --lesson-weights, each of the lesson's checkpoints' share of its draws
        self.trend: list[tuple[int, float]] = []  # the lesson's mean score after each update with its windows full (moved_on)
        self.began = 0  # the own samples the lesson began at
        if args.resume and (self.out / "lessons.json").exists():
            st = json.loads((self.out / "lessons.json").read_text())
            self.faced, self.shares = st["faced"], st["shares"]
            self.trend, self.began = [tuple(x) for x in st.get("trend", [])], st.get("began", 0)
        self.draw_p, self.draw_names, self.draw_w = 0.0, [], np.zeros(0)
        self.wire = Wire(g.src, dev)
        cols = self.wire.columns
        self.behave_cols = {k: [cols[e][c] for c in cs] for k, (e, *cs) in BEHAVIOUR.get(args.duel_task, DUEL_BEHAVIOUR).items()}
        self.behave_extra = ("walk_held", "walk_switch") if self.wire.holds else ()  # the hold's (moe.Hold): its ticks, a walk sent elsewhere than the one under way
        self.behave = np.zeros(1 + len(self.behave_cols) + len(self.behave_extra))  # the live ticks, then each counter's sum over them
        self.hold = None
        self.to_source = Table(lambda u: g.src.to_source(u, {}), SIZES, dev)  # its rows settled first (Wire.settle)
        self.landed = Table(lambda u: g.src.from_source(g.src.to_source(u, {}), {}), SIZES, dev)  # a version's choice as its pending token shows it
        self.latency = Latency(inference_ms=args.reaction_ms, tick_ms=600.0, jitter=args.reaction_jitter) if args.reaction_ms > 0 else None
        self.draws = np.random.default_rng(args.seed + 7)
        pin = (lambda t: t.pin_memory()) if dev.type == "cuda" else (lambda t: t)
        self.rows, self.masks = pin(torch.zeros(env.rows.shape)), pin(torch.zeros(env.masks.shape, dtype=torch.int8))
        self.acts = pin(torch.zeros((self.n, len(g.heads)), dtype=torch.int32))
        env.rows, env.masks = self.rows.numpy(), self.masks.numpy()  # the kernel writes where the device reads
        self.params = [q for q in self.net.parameters() if q.requires_grad]
        # R17's "cannot see" remedy (--aux-fact fact=coef): a linear head on what the heads read predicts each fact, its
        # loss beside PPO's; its weights are its own (never in a checkpoint the leagues read), stepped by the same Adam
        self.aux_facts = {k: float(v) for k, v in (kv.split("=") for kv in args.aux_fact)}
        self.aux_head = None
        if self.aux_facts:
            self.aux_head = torch.nn.Linear(self.net.heads.mlps[0][0].in_features, len(self.aux_facts)).to(dev)
            self.opt.add_param_group({"params": list(self.aux_head.parameters())})
        self.probe: tuple | None = None  # --diagnose-every: the fixed probe set, taken from the first rollout
        self.codes: dict[str, int] = {}  # an own version's number in `seat` (0: the policy itself)
        self.shell = Seat(copy.deepcopy(self.net), self.wire) if args.net == "ego" or args.trunk == "dense" else None  # the form the versions share
        self.rivals: tuple[list[str], Callable | None] = ([], None)  # the versions stacked last, and their forward
        if args.compile:  # one graph each for any row count; a version's weights go in as arguments, so a new one needs no new graph
            if self.shell is None:
                raise ValueError("--compile is for the dense trunk and the ego network")
            self.forward, self.losses, self.rival = (torch.compile(f, dynamic=True) for f in (self.forward, self.losses, self.rival))
        self.clock: dict[str, float] = {}
        self.ema, self.ema_steps = None, 0  # --ema: an averaged copy of the weights, which is what plays
        if args.ema:
            self.ema = copy.deepcopy(self.net).eval().requires_grad_(False)
            self.ema_params = list(self.ema.parameters())
            if args.resume and (self.out / "ema.pt").exists():
                st = torch.load(self.out / "ema.pt", map_location=dev, weights_only=False)
                self.ema.load_state_dict(resumed(st["net"], self.saved_config or self.net.config, self.net.config, self.ent)[0], strict=False)
                self.ema_steps = st["steps"]
        T, n = args.steps, self.n
        z = lambda *shape, dtype=torch.int8: torch.zeros((T, n, *shape), dtype=dtype, device=dev)  # noqa: E731
        self.roll = {"raw": z(env.rows.shape[1], dtype=torch.float32), "mask": z(env.masks.shape[1]), "d": z(), "held": z(), "queue": z(CAP, len(SIZES)),
                     "act": z(len(SIZES)), "logp": z(dtype=torch.float32), "val": z(dtype=torch.float32)}
        if args.bot_teach:  # the panel bot's choices on the learner's seats of the taught games, as union actions, and where they are
            self.roll |= {"teach": z(len(SIZES)), "taught": z(dtype=torch.bool)}
        self.rew, self.term, self.trunc, self.own = np.zeros((T, n), np.float32), np.zeros((T, n), bool), np.zeros((T, n), bool), np.zeros((T, n), bool)

    def placed(self, row: int) -> dict:
        """What [row]'s bot is told of its place (rs_rl.botview.seated): its seat of its side and, with --teams, the loadout
        and bracket its game drew."""
        return self.place(row, 0 if self.args.duel_task == "pit" else row % getattr(self.g.env, "seats", 2) // 2)

    def place(self, row: int, seat: int) -> dict:
        if not self.places:
            return {"seat": seat}
        drew = self.places[pool_drawn(self.g.env)[row]]
        return {"seat": seat, "loadout": drew["team"][seat], "gold": drew["gold"], "levels": drew["levels"]}

    def begin(self) -> None:
        """Every pair's first fight after a reset: the seats as the group drew them, a delay each, nothing on its way."""
        self.seat = np.zeros(self.n, np.int64)
        for p in range(self.n // 2):
            self.seated(p)
        if self.args.free_share:  # R34: which of these fights are unengaged (a later fight's is drawn in assign)
            self.free = self.g.rng.random(self.n // 2) < self.args.free_share
        self.d = np.array([self.delay(r) for r in range(self.n)], np.int64)
        self.react = Reactions(self.n, len(self.g.heads), self.dev)
        self.prev_done = np.zeros(self.n, bool)

    def stagger(self) -> None:
        """--stagger: the team games' first games brought to ages spread evenly over their clock, the task's bot playing
        every seat meanwhile: games that all start together end together, so each update would learn from one moment of
        the game, and the first 125 updates of 16 steps would never meet its end."""
        env, clock, bot = self.g.env, self.args.stagger, Bots(self.args.stagger_bot or self.args.bot or self.args.bot_opp[0], self.args.duel_task, self.g.env.seats, self.placed)
        games = self.n // env.seats
        wait = self.draws.permutation(games) * clock // games  # the ticks each game starts over before it plays on
        for t in range(int(wait.max())):
            rows = np.flatnonzero(np.repeat(wait <= t, env.seats))
            acts = np.zeros((self.n, len(self.g.heads)), np.int32)
            acts[rows] = bot.act(rows, env.rows, env.masks)
            acts[::env.seats, 0][wait > t] = -1
            env.tick(acts)

    def delay(self, row: int) -> int:
        """A new fight's delay on [row]: at most the cap its seat's player trained with."""
        cap = CAP if self.seat[row] > -2 else self.frozen[-2 - self.seat[row]].cap
        return min(self.latency.sample(self.draws), cap) if self.latency else 0

    def seated(self, p: int) -> None:
        for s, who in enumerate(self.g.side[p]):  # 0 the policy, -1 a side the kernel plays itself, -2 - k the kth Frozen, else an own version's number
            self.seat[2 * p + s] = (0 if who == ME else -1 if who == SCRIPTED else -2 - self.frozen_at[who[len(SPEC) + 1:]] if who.startswith(SPEC)
                                    else self.codes.setdefault(who[len(VER) + 1:], len(self.codes) + 1))

    def course(self) -> list[dict]:
        """The duel lessons in order: with --survival-lessons, SURVIVAL_LESSONS first; fog's FOG_LESSONS."""
        if self.args.duel_task == "fog":
            return FOG_LESSONS
        if self.args.duel_task == "wild":
            return WILD_LESSONS
        if self.args.duel_task == "castlewars":
            return CW_LESSONS
        if self.args.duel_task == "stealingcreation":
            return SC_LESSONS
        return (SURVIVAL_LESSONS if self.args.survival_lessons else []) + DUEL_LESSONS

    def mix(self) -> dict[str, float]:
        """Each fixed opponent's share of the pairs now: with --lessons, --lesson-share of them the lesson's (evenly, or by
        --lesson-weights' draw shares) less --lesson-keep of that for the passed lessons' opponents evenly; else
        --duel-pool's evenly over --pool-share."""
        a = self.args
        side = {self.bots.name: a.bot_play} if a.bot_play else {}  # the panel bot's side: its own share, beside the lessons'
        side |= {o.name: a.bot_opp_play / len(self.opps) for o in self.opps}  # the loop's opponent bots: their share evenly
        if not a.lessons:
            pool = [f for f in self.frozen if not isinstance(f, Bots)]
            return {f.name: a.pool_share / len(pool) for f in pool} | side
        now = self.course()[self.stage]["opponents"]
        before = list(dict.fromkeys(o for les in self.course()[:self.stage] for o in les["opponents"] if o not in now))
        keep = a.lesson_keep if before else 0.0
        w = self.shares or {o: 1.0 / len(now) for o in now}
        return {o: a.lesson_share * (1 - keep) * w[o] for o in now} | {o: a.lesson_share * keep / len(before) for o in before} | side

    def weigh(self) -> None:
        """The chance a fight in a pair the kernel does not play draws a Frozen opponent, and each one's weight, from mix()."""
        pairs, mix = self.n // 2, self.mix()
        frozen = {o: s for o, s in mix.items() if o not in (BOT, MAXED, BURST, VERSIONS) and s > 0}  # the own versions' share is the group's draw
        left = pairs - int(self.g.scripted.sum())
        self.draw_p = min(1.0, sum(frozen.values()) * pairs / left) if left and frozen else 0.0
        self.draw_names = list(frozen)
        self.draw_w = np.array(list(frozen.values())) / sum(frozen.values()) if frozen else np.zeros(0)

    def arrange(self, seed: int) -> None:
        """The pairs for mix(), from a fresh start of every fight: with --lessons the pairs whose second side the kernel
        plays (the bots', the maxed main's) are fixed until the next lesson (the kernel takes them at a reset); the rest
        draw a fight at a time (assign)."""
        g, pairs = self.g, self.n // 2
        if self.args.lessons:
            mix = self.mix()
            nb, nm = round(pairs * mix.get(BOT, 0.0)), round(pairs * mix.get(MAXED, 0.0))
            order = g.rng.permutation(pairs)
            kind: list = [None] * pairs
            for p in order[:nb]:
                kind[p] = {"role": self.args.scripted_role} if self.args.scripted_role else True
            for p in order[nb:nb + nm]:
                kind[p] = {"role": "main", "maxed": True}
            for p in order[nb + nm:nb + nm + round(pairs * mix.get(BURST, 0.0))]:
                kind[p] = {"role": "main", "maxed": True, "burst": True}
            g.scripted = np.array([k is not None for k in kind])
            g.env.scripted, g.env.kits = [kind[r // 2] if r % 2 else None for r in range(self.n)], None
            drill = self.course()[self.stage].get("drill", self.args.duel_drill)  # a survival lesson's drill, else the run's
            g.env.reset_args.pop("drill", None)
            if drill:
                g.env.reset_args["drill"] = drill if self.args.duel_task in ("fog", "wild", "castlewars", "stealingcreation") else parse_drill(drill)
        self.weigh()
        g.reset(seed)
        for p in range(pairs):
            self.assign(p)
        self.begin()

    def assign(self, p: int) -> None:
        """A pair's next fight: a Frozen opponent at its share (either seat), else as the group draws (its scripted side,
        self-play or an own version). A Castle Wars game's pairs take its first pair's draw, so each team is one player
        (its Saradomin seats the pair's first, its Zamorak seats the second)."""
        g = self.g
        if self.args.free_share:
            self.free[p] = g.rng.random() < self.args.free_share
        first = getattr(g.env, "game_first", None)
        if first is not None and first[p] != p:
            g.side[p] = g.side[first[p]]
            return
        if self.draw_p and not g.scripted[p] and g.rng.random() < self.draw_p:
            opp = f"{SPEC}:{self.draw_names[g.rng.choice(len(self.draw_names), p=self.draw_w)]}"
            g.side[p] = (ME, opp) if g.rng.random() < 0.5 else (opp, ME)
        else:
            g.assign(p)

    def record(self, p: int) -> None:
        """A pair's fight that ended: into the group's results, and into `faced` by its opponent (a scripted side by what
        the kernel drew, a Frozen by name, every own version as one)."""
        g = self.g
        two = g.side[p]
        if "charges" in g.info:  # fog: every learner side's match, its charges with it (FOG_LESSONS' measure)
            for r in (2 * p + s for s in range(2) if two[s] == ME):
                won, lost = g.info["success"][r], g.info["success"][r ^ 1]
                self.faced.append({"stage": self.stage, "opp": VERSIONS, "score": 1.0 if won else 0.0 if lost else 0.5, "charges": int(g.info["charges"][r])})
        elif self.args.duel_task == "wild" and self.args.lessons:  # WILD_LESSONS: the learner's seat the lesson measures
            measure = self.course()[self.stage]["measure"]
            for s in range(2):
                r = 2 * p + s
                if two[s] != ME or (measure == "caught" and s != 0) or (measure == "escaped" and s != 1):
                    continue
                won, lost = bool(g.info["success"][r]), bool(g.info["success"][r ^ 1])
                score = (float(won) if measure == "caught" else float(won or bool(g.info["exited"][r])) if measure == "escaped"
                         else 1.0 if won else 0.0 if lost else 0.5)
                self.faced.append({"stage": self.stage, "opp": VERSIONS, "score": score})
        elif self.args.duel_task in ("castlewars", "stealingcreation") and self.args.lessons:  # CW_LESSONS, SC_LESSONS: each learner seat's game, its drill's goal
            measure = self.course()[self.stage]["measure"]
            for s in range(2):
                r = 2 * p + s
                if two[s] != ME:
                    continue
                won, lost = bool(g.info["success"][r]), bool(g.info["success"][r ^ 1])
                score = float(g.info["drill_own"][r] > 0) if measure == "drill" else 1.0 if won else 0.0 if lost else 0.5
                self.faced.append({"stage": self.stage, "opp": VERSIONS, "score": score})
        elif two != (ME, ME):
            r = 2 * p if two[0] == ME else 2 * p + 1
            opp = two[1] if two[0] == ME else two[0]
            said = g.env.scripted[2 * p + 1] if g.env.scripted else None
            name = (opp[len(SPEC) + 1:] if opp.startswith(SPEC) else VERSIONS if opp.startswith(VER)
                    else BURST if isinstance(said, dict) and said.get("burst") else MAXED if isinstance(said, dict) and said.get("maxed") else BOT)
            won, lost = g.info["success"][r], g.info["success"][r ^ 1]
            self.faced.append({"stage": self.stage, "opp": name, "score": 1.0 if won else 0.0 if lost else 0.5})
        g.record(p)

    def opponents(self, n: int = 1000) -> dict:
        """The learner's score against each opponent over its last [n] fights."""
        by: dict[str, list[float]] = {}
        for r in reversed(self.faced):
            got = by.setdefault(r["opp"], [])
            if len(got) < n:
                got.append(r["score"])
        return {o: {"fights": len(v), "score": round(float(np.mean(v)), 3)} for o, v in sorted(by.items())}

    def next_lesson(self, update: int) -> tuple[dict, dict | None]:
        """With --lessons, after an update: the lesson's opponents (the learner's score against each over its own recent
        fights, how many, and its draw share, set again from them with --lesson-weights), and when the lesson is passed
        or moves on short of its bar (moved_on), the next one's pairs from a fresh start of every fight; the opponents'
        row and the switch's record (or None)."""
        a, lesson, samples = self.args, self.course()[self.stage], self.samples[self.g.name]
        now = lesson["opponents"]
        value = fog_charges if lesson.get("measure") == "charges" else duel_score
        rates = lesson_rates(self.faced, self.stage, now, a.lesson_window, "opp", value)
        if a.lesson_weights and len(now) > 1 and not {BOT, MAXED, BURST} & set(now):
            self.shares = draw_shares({o: k for o, (k, _) in rates.items()})
            self.weigh()
        row = {o: {"score": round(k, 3), "fights": n, "share": round((self.shares or {}).get(o, 1 / len(now)), 4)} for o, (k, n) in rates.items()}
        score = float(np.mean([k for k, _ in rates.values()]))
        if all(n >= max(1, a.lesson_window // len(now)) for _, n in rates.values()):
            self.trend.append((samples, round(score, 4)))
        if "skill" in lesson:  # a survival lesson: its bars on the learner's own choices, else its budget
            if not (why := "bar" if len(self.surv_log) >= a.skill_window and skilled(self.surv_log[-a.skill_window:], lesson["skill"]) else moved_on([], self.began, samples, 0, 0, a.lesson_budget)):
                return row, None
        elif passed(self.faced, self.stage, a.lesson_window, lesson["bar"], now, a.lesson_floor, "opp", value):
            why = "bar"
        elif lesson["bar"] is None or not (why := moved_on(self.trend, self.began, samples, a.lesson_plateau, a.lesson_gain, a.lesson_budget)):
            return row, None
        self.stage += 1
        self.shares, self.trend, self.began, self.surv_log = None, [], samples, []
        rec = {"update": update, "samples": samples, "from": lesson["name"], "to": self.course()[self.stage]["name"], "stage": self.stage, "why": why,
               "score": round(score, 3), "window": max(1, a.lesson_window // len(now)), "opponents": row}
        self.arrange(a.seed + update)
        log.info("lesson %s ended at update %d (%s, score %.3f): now %s", rec["from"], update, why, rec["score"], rec["to"])
        return row, rec

    def up(self, a: np.ndarray) -> torch.Tensor:
        return torch.from_numpy(a).to(self.dev, non_blocking=True)

    def timed(self, key: str, c0: float) -> float:
        """The seconds since [c0] onto [key]'s clock (with --sync-clock, once the device has done what was asked of it)."""
        if self.args.sync_clock and self.dev.type == "cuda":
            torch.cuda.synchronize()
        now = time.perf_counter()
        self.clock[key] = self.clock.get(key, 0.0) + now - c0
        return now

    def inputs(self, rows: torch.Tensor, raw: torch.Tensor, mask: torch.Tensor, d: torch.Tensor, held: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        return self.wire.flat(raw[rows], d[rows], held[rows], self.react.uni[rows]), self.wire.mask(mask[rows], raw[rows])

    def forward(self, x: torch.Tensor, m: torch.Tensor, priv: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
        """The policy's draw on its rows, its log probability and the critic's value of them."""
        union, logp, _, _, v = both(self.net, self.wire, x, m, priv)
        return union, logp, v

    def rival(self, params: dict, buffers: dict, x: torch.Tensor, m: torch.Tensor) -> torch.Tensor:
        """A version's draw on its rows, its weights passed in."""
        return functional_call(self.shell, (params, buffers), (x, m))[0]

    def survive(self, own: torch.Tensor, raw: torch.Tensor, mask: torch.Tensor, union: torch.Tensor) -> torch.Tensor | None:
        """survival_terms on the policy's rows [own] (R22: --low-uneaten, --food-waste, --brew-idle), every row's term
        (0 off them), the counts onto the update's; None when every weight is 0 and --survival-stats is off."""
        a = self.args
        freeze = getattr(a, "frozen_reach", 0.0) and self.wire.opp  # R24's term: duels only
        under = getattr(a, "frozen_under", 0.0) and self.wire.opp
        if not (a.low_uneaten or a.food_waste or a.brew_idle or a.survival_stats or freeze or under):
            return None
        rows = own[~self.up(self.prev_done)[own]]
        out = torch.zeros(self.n, device=self.dev)
        if len(rows) and (a.low_uneaten or a.food_waste or a.brew_idle or a.survival_stats):
            got, counts = survival_terms(self.wire, raw[rows].float(), self.wire.mask(mask[rows], raw[rows]), union[rows], a.low_uneaten, a.food_waste, a.brew_idle,
                                         self.low_bar(rows), self.up(self.d)[rows])
            out[rows] = got
            self.surv += counts
        if len(rows) and freeze:
            got, counts = freeze_terms(self.wire, raw[rows].float(), a.frozen_reach)
            out[rows] += got
            self.frz += counts
        if len(rows) and under:
            got, counts = under_terms(self.wire, raw[rows].float(), a.frozen_under)
            out[rows] += got
            self.und += counts
        return out

    def count_behaviour(self, rows: np.ndarray, live: np.ndarray, extra: np.ndarray | None = None) -> None:
        """Adds the learner's [live] rows of this step to the behaviour counters (BEHAVIOUR), and [extra]'s columns to
        behave_extra's."""
        if self.behave_cols and live.any():
            r = rows[live]
            self.behave[0] += len(r)
            self.behave[1:1 + len(self.behave_cols)] += [float(r[:, c].sum()) for c in self.behave_cols.values()]
            if extra is not None:
                self.behave[1 + len(self.behave_cols):] += extra[live].sum(0)

    def behaviour(self) -> dict | None:
        """The behaviour counters since the last call, each the mean over the learner's live ticks, and those ticks;
        None with none counted."""
        n = self.behave[0]
        if not n:
            return None
        out = {k: round(float(v / n), 4) for k, v in zip([*self.behave_cols, *self.behave_extra], self.behave[1:])} | {"ticks": int(n)}
        self.behave[:] = 0
        return out

    def sc_own_points(self, i: np.ndarray) -> np.ndarray:
        """Stealing Creation: each seat's own points since its last step, in thousands (the kernel's info 3, its personal
        score: a clay gathered, a shape made, a deposit, less a withdrawal), from 0 again on its episode's first step
        (info 11, its steps, back to 1). The team's lead pays a seat for its 19 mates' gathering as much as its own."""
        steps, own = i[:, 11], i[:, 3].astype(np.float64)
        before = np.where(steps <= 1, 0.0, getattr(self, "sc_points", np.zeros(len(i))))
        self.sc_points = own
        return (own - before) / 1000.0

    def sc_clay_gathered(self, i: np.ndarray) -> np.ndarray:
        """Stealing Creation: the clay each seat has gathered into its pack since its last step (the kernel's info 6, its
        game's count of clay taken from a deposit), from 0 again on its episode's first step. A store and table round trip
        moves points (sc_own_points) and never this; a tick spent at a deposit pays only as its clay lands."""
        steps, got = i[:, 11], i[:, 6].astype(np.float64)
        before = np.where(steps <= 1, 0.0, getattr(self, "sc_gathered", np.zeros(len(i))))
        self.sc_gathered = got
        return got - before

    def low_bar(self, rows: torch.Tensor) -> float | torch.Tensor:
        """The hitpoints share a duel's low tick is at or under (survival_terms)."""
        return LOW_HP

    @torch.no_grad()
    def tick(self, t: int) -> None:
        """One rollout tick: the rows up, the policy on its seats (and on a seat whose fight just ended: its value closes
        a fight cut short), each own version on its rows, the choices through the reaction queues, the kernel's step,
        and unified's reward terms and seat draws on what it wrote."""
        a, g, r, dev = self.args, self.g, self.roll, self.dev
        c0 = time.perf_counter()
        if a.free_share:  # R34: an unengaged fight's attack none stays open where the kernel shut it
            self.masks[torch.from_numpy(np.repeat(self.free, 2)), self.none_at] = 1
        raw, mask = self.rows.to(dev, non_blocking=True), self.masks.to(dev, non_blocking=True)
        d, done = self.up(self.d), self.up(self.prev_done)
        if self.wire.holds:  # a walk under way held: the go head none alone, in the rollout's masks too
            every, c = torch.arange(self.n, device=dev), self.wire.hold_cols
            self.hold = self.hold or Hold(self.n, dev)
            on = self.hold.on(every, raw[:, c[:2]], raw[:, c[2]], d, done)
            mask = mask.clone()
            mask[:, self.wire.go_shut] = mask[:, self.wire.go_shut].masked_fill(on[:, None], 0)
        held = self.react.held(d)
        r["raw"][t], r["mask"][t], r["d"][t], r["held"][t], r["queue"][t] = raw, mask, d, held, self.react.uni
        mine = self.seat == 0
        own = self.up(np.flatnonzero(mine | (self.prev_done & (self.seat != -1))))  # a seat the kernel plays is never the policy's
        union = torch.zeros((self.n, len(SIZES)), dtype=torch.long, device=dev)
        with torch.autocast(dev.type, dtype=torch.bfloat16, enabled=a.amp):
            for rows in own.split(a.act_rows):
                union[rows], r["logp"][t, rows], r["val"][t, rows] = self.forward(*self.inputs(rows, raw, mask, d, held), self.wire.privileged(raw[rows]))
            c0 = self.timed("act", c0)
            opp = np.flatnonzero(self.seat > 0)
            opp = opp[np.argsort(self.seat[opp], kind="stable")]
            parts = np.split(opp, np.flatnonzero(np.diff(self.seat[opp])) + 1) if len(opp) else []
            names = [g.side[part[0] // 2][part[0] % 2][len(VER) + 1:] for part in parts]
            for name, part in zip(names, parts) if a.compile else []:  # a version at a time through the one compiled graph
                params, buffers = ({"net." + k: v for k, v in named} for named in (g.versions[name].named_parameters(), g.versions[name].named_buffers()))
                for rows in self.up(part).split(a.act_rows):
                    union[rows] = self.rival(params, buffers, *self.inputs(rows, raw, mask, d, held))
            if parts and self.shell is not None and not a.compile:  # one forward: every version's rows padded to the longest's
                if names != self.rivals[0]:
                    self.rivals = (names, stacked(self.shell, [g.versions[k] for k in names]))
                V, most = len(parts), max(map(len, parts))
                pad = np.stack([np.r_[part, np.full(most - len(part), part[0])] for part in parts])
                real = np.concatenate([k * most + np.arange(len(part)) for k, part in enumerate(parts)])
                out, step = [], max(1, a.act_rows // V)
                for at in range(0, most, step):
                    x, m = self.inputs(self.up(pad[:, at:at + step].reshape(-1)), raw, mask, d, held)
                    out.append(self.rivals[1](x.view(V, -1, x.shape[-1]), m.view(V, -1, m.shape[-1]))[0])
                union[self.up(opp)] = torch.cat(out, 1).reshape(V * most, -1)[self.up(real)]
            for name, part in zip(names, parts) if self.shell is None else []:
                for rows in self.up(part).split(a.act_rows):
                    union[rows] = policy(g.versions[name], self.wire, *self.inputs(rows, raw, mask, d, held))[0]
            c0 = self.timed("others", c0)
            direct = []  # a specialist's rows and its source actions
            for bots in ([self.bots] if self.bots is not None else []) + self.opps:  # each bot's rows this tick: its side's and
                # the taught games' own (--bot's alone), in one pass
                bots.drop(np.flatnonzero(self.prev_done))
                side = -2 - self.frozen_at[bots.name] if bots.name in self.frozen_at else None
                play = (self.seat == side) & ~self.prev_done if side is not None else np.zeros(self.n, bool)
                teach = self.taught & (self.seat == 0) & ~self.prev_done if bots is self.bots else np.zeros(self.n, bool)
                rows = np.flatnonzero(play | teach)
                chose = bots.act(rows, g.env.rows, g.env.masks) if len(rows) else np.zeros((0, len(g.heads)), np.int32)
                if play.any():
                    direct.append((self.up(np.flatnonzero(play)), torch.from_numpy(chose[play[rows]]).to(dev)))
                if a.bot_teach and bots is self.bots:
                    r["taught"][t] = self.up(teach)
                    if teach.any():
                        r["teach"][t, self.up(np.flatnonzero(teach))] = torch.from_numpy(g.src.from_source(chose[teach[rows]], bots.entries(g.env.rows[np.flatnonzero(teach)]))).to(dev, r["teach"].dtype)
            for k, f in enumerate(self.frozen):
                if isinstance(f, Bots):
                    continue
                at = np.flatnonzero(self.seat == -2 - k)
                for rows in self.up(at).split(a.act_rows) if len(at) else []:
                    if f.entity:
                        with torch.autocast(dev.type, enabled=False):  # in float32, as the specialists (a mixture of experts' layers take no bfloat16)
                            x, m = self.inputs(rows, raw, mask, d, held)
                            union[rows] = policy(f.net, self.wire, self.wire.old(x) if f.view < 2 else x, m)[0]
                    else:
                        direct.append((rows, f.act(raw[rows], mask[rows], d[rows], held[rows], self.react.src[rows])))
            if self.frozen:
                c0 = self.timed("frozen", c0)
        r["act"][t] = union
        surv = self.survive(own, raw, mask, union)
        settled = self.wire.settle(union)  # a staying act's walk none, as the learner's log probability leaves it out
        extra = None
        if self.wire.holds:
            switch = self.hold.after(every, on, settled, self.wire.stayed(union))
            extra = torch.stack([on, switch], -1).float().cpu().numpy()
        queued = self.landed(settled)
        queued[own] = settled[own]
        src = self.to_source(settled)
        for rows, acts in direct:
            src[rows] = acts.to(src.dtype)
        sent = self.react.land(src, queued, d)
        sent[:, 0].masked_fill_(done, -1)  # an ended pair starts over in place
        self.acts.copy_(sent)
        self.react.made.masked_fill_(done, 0)
        c0 = self.timed("wait", c0)
        for row in np.flatnonzero(self.prev_done):  # a new fight: a new delay
            self.d[row] = self.delay(row)
        pre = g.env.rows.copy() if (a.ice_waste or a.frozen_reach or a.frozen_under) and self.wire.opp else None  # R24's ice waste reads the step's rows
        g.env.tick(self.acts.numpy())
        c0 = self.timed("env", c0)
        env, i = g.env, g.env.info
        fog = a.duel_task in ("fog", "bounty", "wild", "pit", "castlewars", "stealingcreation", "clanwars")  # a minigame's info columns 4 and 5 are its own (fog's charges, bounty's and wild's exit and loss, the pit's place, Castle Wars' score, Stealing Creation's team scores): no duel terms on them
        # bounty and wild take the duel's timeout rule (R21: an exit or escape priced a loss, the budget must not be the next free way out);
        # the pit's budget is bootstrapped (its seats out of the round wait to it: no loss for them, and a round's places are its pay); Castle Wars' and Stealing Creation's games end on their own clocks first
        rew, term, trunc = timed_out(env.rew.astype(np.float32), env.term.astype(bool), env.trunc.astype(bool), i[:, 4], 0.0, 0.0 if a.duel_task in ("fog", "pit", "castlewars", "stealingcreation", "clanwars") else a.timeout_loss)
        rew = rew if fog else food_on_death(rew, term, i[:, 2] > 0, i[:, 5], a.food_term)
        rew = rew + a.shaping * (i[:, 0] - i[:, 1]).astype(np.float64) / 90.0
        if a.duel_task not in ("castlewars", "stealingcreation"):  # their info 6-10 are no duel's (Castle Wars' 8 and 9 its score in the carrying drills, 10 a carrier's walk home: a lead and the walk were charged as freezes and no prayer)
            rew = rew + macro_terms(i, a.prayer_reward if self.stage >= self.prayer_from else 0.0, a.freeze_reward, a.no_prayer_penalty)
        if surv is not None:
            rew = rew + surv.cpu().numpy()
        if a.duel_task == "castlewars" and (a.cw_home or a.cw_go or a.cw_take):  # a carrier's walk home (info 10), a runner's walk for their standard (info 13), a standard taken (info 7)
            rew = rew + a.cw_home * i[:, 10] + a.cw_go * i[:, 13] + a.cw_take * i[:, 7]
        if a.duel_task == "stealingcreation" and a.sc_own:
            rew = rew + a.sc_own * self.sc_own_points(i)
        if a.duel_task == "stealingcreation" and a.sc_clay:
            rew = rew + a.sc_clay * self.sc_clay_gathered(i)
        if a.venge:  # R31's vengeance lesson: Vengeance on when their special goes out, a cast hidden under its own special
            v = i[:, 16:20].astype(np.float64)
            rew = rew + a.venge_before * v[:, 3] + a.venge_hidden * v[:, 1]
            self.vng += v[mine & ~self.prev_done].sum(0)
        if pre is not None:  # R24: a barrage at a frozen or immune target costs --ice-waste (the freeze terms no longer pay for kiting with one)
            cast, wasted = ice_wasted(self.wire, pre, env.rows)
            mine_now = mine & ~self.prev_done
            rew = rew - a.ice_waste * wasted
            self.ice += float((cast & mine_now).sum()), float((wasted & mine_now).sum())
        self.rew[t], self.term[t], self.trunc[t], self.own[t] = rew, term, trunc, mine & ~self.prev_done
        self.count_behaviour(env.rows, mine & ~self.prev_done, extra)
        g.info = {"success": i[:, 2] > 0, "died": (i[:, 3] > 0) & (a.duel_task != "stealingcreation"), "steps": i[:, 11]} | ({"charges": i[:, 4].copy()} if a.duel_task == "fog" else {}) \
            | ({"score": i[:, 3].copy(), "lead": (i[:, 4] - i[:, 5]).copy()} if a.duel_task == "stealingcreation" else {}) \
            | ({"exited": i[:, 4] > 0} if a.duel_task == "wild" else {}) | ({"drill_own": i[:, 8].copy()} if a.duel_task in ("castlewars", "stealingcreation") else {})
        for p in np.flatnonzero((term | trunc)[0::2] & ~self.prev_done[0::2]):
            self.record(p)
            self.assign(p)
            self.seated(p)
        self.prev_done = term | trunc
        self.timed("terms", c0)

    def batch(self, t: torch.Tensor, k: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]:
        """The rollout's rows at ticks [t], seats [k] as the net's inputs: flat rows, masks, privileged block, and the actions taken."""
        r = self.roll
        raw = r["raw"][t, k]
        x = self.wire.flat(raw, r["d"][t, k].long(), r["held"][t, k].long(), r["queue"][t, k].long())
        return x, self.wire.mask(r["mask"][t, k], raw), self.wire.privileged(raw), r["act"][t, k].long()

    def facts(self, t: torch.Tensor, k: torch.Tensor) -> torch.Tensor:
        """The rollout's rows at ticks [t], seats [k]: their --aux-fact facts (r17_facts), a column each."""
        raw = self.roll["raw"][t, k]
        shown = r17_facts(self.wire, raw, self.wire.mask(self.roll["mask"][t, k], raw))
        return torch.stack([shown[f] for f in self.aux_facts], -1)

    def diagnose(self, update: int, row: dict) -> dict[str, str]:
        """R17's online diagnosis (--diagnose-every): each skill's probe, edit and cause on the fixed probe set (PROBE_ROWS
        rows of the first rollout diagnosed, kept), with its training measure from this update's metrics row; written to
        <run>/skills.json. Returns each skill's cause for the metrics row."""
        r = self.roll
        if self.probe is None:
            ticks, seats = r["raw"].shape[:2]
            pick = torch.randperm(ticks * seats, generator=torch.Generator().manual_seed(17))[:PROBE_ROWS].to(self.dev)
            t, k = pick // seats, pick % seats
            x, m, p, _ = self.batch(t, k)
            raw = r["raw"][t, k].clone()
            self.probe = (x.clone(), m.clone(), p.clone(), raw)
        x, m, _, raw = self.probe
        shown = r17_facts(self.wire, raw, m)
        skills = {}
        for name, sk in R17_SKILLS.items():
            section, key = sk["measure"]
            skills[name] = {"fact": shown[sk["fact"]], "head": sk["head"], "option": sk["option"], "bar": sk["bar"],
                            "higher": sk["higher"], "measure": (row.get(section) or {}).get(key)}
        with torch.no_grad():
            readings = diagnose_skills(self.net.heads, lambda: policy(self.net, self.wire, x, m), skills)
        record_skills(self.out, update, int(self.samples[self.g.name]), readings)
        return {name: rd["cause"] for name, rd in readings.items()}

    def losses(self, x: torch.Tensor, m: torch.Tensor, p: torch.Tensor, acts: torch.Tensor, logp_old: torch.Tensor, adv: torch.Tensor,
               ret: torch.Tensor, coef: torch.Tensor, floors: torch.Tensor | None = None,
               facts: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
        """unified's PPO loss on a minibatch (the entropy bonus's weight [coef] a tensor: a schedule moves it without a
        new graph), its statistics (pi, v, entropy, kl, aux) and each head's entropy: over all rows, and over the rows
        where the head has a choice (its masks leave two options or more). With [floors] (a floor a head, --head-floor),
        each head's shortfall of the second under its floor is a loss at --head-floor-coef (R17's per-head entropy
        floor: a head closed in most rows keeps exploring where it is open, as pvm-seat-ego-3's leave). With [facts]
        (--aux-fact: a row's R17 facts, one column each), the aux head's prediction of each from the summary the heads
        read is a loss at its coefficient (R17's remedy for a fact the network cannot see)."""
        a = self.args
        if facts is None:
            _, lp, ents, aux, v = both(self.net, self.wire, x, m, p, acts, ret)
        else:
            with capture(self.net.heads, keep_grad=True) as seen:
                _, lp, ents, aux, v = both(self.net, self.wire, x, m, p, acts, ret)
            guess = self.aux_head(seen[0][0].float())
            coefs = torch.tensor(list(self.aux_facts.values()), device=guess.device)
            aux_fact = (F.binary_cross_entropy_with_logits(guess, facts.float(), reduction="none").mean(0) * coefs).sum()
        ratio = (lp - logp_old).exp()
        pi = -torch.min(ratio * adv, ratio.clamp(1 - a.clip, 1 + a.clip) * adv).mean()
        ent = ents.sum(-1).mean()
        opens = torch.stack([o.sum(-1) >= 2 for o in m.split(SIZES, -1)], -1)
        opens[:, list(WALKS)] &= ~self.wire.stayed(acts)[:, None]  # a staying act's walk has no choice
        open_ent = (ents.float() * opens).sum(0) / opens.sum(0).clamp(min=1)
        loss = pi + a.vf * v - coef * ent + a.aux * aux
        if floors is not None:
            loss = loss + a.head_floor_coef * torch.relu(floors - open_ent).sum()
        if facts is not None:
            loss = loss + aux_fact
        return loss, torch.stack([pi, v, ent, (logp_old - lp).mean(), aux.float()]).detach(), torch.stack([ents.detach().float().mean(0), open_ent.detach()])

    def step(self, x: torch.Tensor, m: torch.Tensor, p: torch.Tensor, acts: torch.Tensor, logp_old: torch.Tensor, adv: torch.Tensor,
             ret: torch.Tensor, coef: torch.Tensor, floors: torch.Tensor | None = None,
             facts: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor]:
        """One optimiser step on a minibatch; the loss's statistics and each head's entropy, left on the device. With
        --ema the averaged copy follows it."""
        self.opt.zero_grad()
        with torch.autocast(self.dev.type, dtype=torch.bfloat16, enabled=self.args.amp):
            loss, stats, heads = self.losses(x, m, p, acts, logp_old, adv, ret, coef, floors, facts)
        loss.backward()
        torch.nn.utils.clip_grad_norm_(self.params, self.args.max_grad_norm)
        self.opt.step()
        if self.ema is not None:  # the decay rises to --ema over the first steps, so the copy leaves the random start behind
            self.ema_steps += 1
            get_ema_multi_avg_fn(min(self.args.ema, (1 + self.ema_steps) / (10 + self.ema_steps)))(self.ema_params, self.params, None)
        return stats, heads

    def ent_coef(self) -> float:
        """The entropy bonus's weight now: --ent, or with --ent-decay-samples falling from it to --ent-final by a
        constant ratio a sample over that many own samples, and held there."""
        a = self.args
        if not a.ent_decay_samples:
            return a.ent
        return a.ent * (a.ent_final / a.ent) ** min(1.0, self.samples[self.g.name] / a.ent_decay_samples)

    def played(self) -> torch.nn.Module:
        """The weights that play (the checkpoints the leagues score, the versions the pool keeps): the averaged copy
        with --ema, else the net."""
        return self.net if self.ema is None else self.ema

    def save_actor(self, update: int) -> None:
        # the union it plays in (the Zuk specialist's: the one model's), so its readers build that space (zuk-spec's reads failed without it)
        wide = {"union": list(self.args.union)} if getattr(self.args, "union", None) else {}
        save_whole({"net": self.played().state_dict(), "config": self.net.config, "update": update, "arch": "entity"} | wide, self.out / "checkpoints" / f"u{update:05d}.pt")

    def save(self, update: int) -> None:
        del self.faced[:-50000]
        (self.out / "lessons.json.tmp").write_text(json.dumps({"stage": self.stage, "shares": self.shares, "faced": self.faced, "trend": self.trend, "began": self.began}))
        (self.out / "lessons.json.tmp").replace(self.out / "lessons.json")
        super().save(update)
        if self.ema is not None:
            save_whole({"net": self.ema.state_dict(), "steps": self.ema_steps}, self.out / "ema.pt")

    def learn(self) -> dict:
        """PPO on the rollout's own rows, as unified.Trainer.update: advantages from the acting forward's values, each
        minibatch's rows expanded to the net's inputs as it is taken, the statistics read once at the end."""
        a, g, r, dev = self.args, self.g, self.roll, self.dev
        rew = g.rnorm(self.rew, self.term | self.trunc) if g.rnorm is not None else self.rew
        with torch.no_grad(), torch.autocast(dev.type, dtype=torch.bfloat16, enabled=a.amp):
            last = torch.zeros(self.n, device=dev)
            raw, d = self.rows.to(dev), self.up(self.d)
            for rows in self.up(np.flatnonzero((self.seat == 0) | self.prev_done)).split(a.act_rows):
                x = self.wire.flat(raw[rows], d[rows], self.react.held(d)[rows], self.react.uni[rows])
                last[rows] = value(self.net, self.wire, x, self.wire.privileged(raw[rows])).float()
        adv = gae(self.up(rew), r["val"], last, self.up(self.term), self.up(self.trunc), a.gamma, a.lam)
        tt, rr = (self.up(k) for k in np.nonzero(self.own))
        adv, logp_old = adv[tt, rr], r["logp"][tt, rr]
        ret = adv + r["val"][tt, rr]
        adv = (adv - adv.mean()) / (adv.std() + 1e-8)
        seen = (tt, rr)
        if a.top_adv:  # the rows the rollout's largest advantages (of either sign) are on; every term of the loss on them alone
            top = adv.abs().topk(max(1, int(len(adv) * a.top_adv))).indices
            tt, rr, adv, logp_old, ret = tt[top], rr[top], adv[top], logp_old[top], ret[top]
        coef = torch.tensor(self.ent_coef(), device=dev)
        floor = dict(kv.split("=") for kv in a.head_floor)
        floors = torch.tensor([float(floor.get(h, 0.0)) for h in NAMES], device=dev) if floor else None

        stats, heads = [], []
        for _ in range(a.epochs):
            for idx in torch.randperm(len(tt), device=dev).split(a.minibatch):
                facts = self.facts(tt[idx], rr[idx]) if getattr(self, "aux_facts", None) else None
                st, hd = self.step(*self.batch(tt[idx], rr[idx]), logp_old[idx], adv[idx], ret[idx], coef, floors, facts)
                stats.append(st)
                heads.append(hd)
        with torch.no_grad():
            for idx in torch.arange(len(seen[0]), device=dev).split(a.act_rows):
                x, _, p, _ = self.batch(seen[0][idx], seen[1][idx])
                self.net.observe(x, p)
            if self.ema is not None:  # the normalisers are the net's own, not averaged
                for mine, its in zip(self.ema.buffers(), self.net.buffers()):
                    mine.copy_(its)
        out = dict(zip(("pi", "v", "ent", "kl", "aux"), torch.stack(stats).mean(0).tolist())) | {"ent_coef": float(coef)}
        hd = torch.stack(heads).mean(0).tolist()
        return {k: round(v, 5) for k, v in out.items()} | {"learnt": len(tt), "ent_heads": dict(zip(NAMES, np.round(hd[0], 4).tolist())),
                                                           "ent_open": dict(zip(NAMES, np.round(hd[1], 5).tolist()))}

    def train(self) -> None:
        a, g = self.args, self.g
        (self.out / "manifest.json").write_text(json.dumps({"args": vars(a), "params": self.net.active_params(), "entity": self.ent.contract(), "loop": "fast",
                                                            "lessons": self.course() if a.lessons else None, "stage": self.stage if a.lessons else None,
                                                            "frozen": {f.name: {"entity": f.entity, "cap": f.cap} for f in self.frozen}}, default=str, indent=1))
        self.manifest(self.course())  # a line a (re)start: the commit and the code it ran (manifest.json is overwritten each start)
        if a.lessons or self.frozen:
            self.arrange(a.seed + self.start)
        else:
            g.reset(a.seed + self.start)
            self.begin()
        t0, total, update, tooks = time.perf_counter(), 0, self.start, []
        while not a.updates or update < a.updates:
            update += 1
            if a.stall_exit > 0:
                faulthandler.dump_traceback_later(a.stall_exit, exit=True)
            speed = g.speed
            g.at_speed(update, a.seed + update)
            if g.speed != speed:
                for p in range(self.n // 2) if self.draw_p else []:  # the group drew its pairs again: the Frozen ones' too
                    self.assign(p)
                self.begin()
            self.clock, tu = {}, time.perf_counter()
            for t in range(a.steps):
                self.tick(t)
            total += a.steps * self.n
            c0 = time.perf_counter()
            st = self.learn()
            self.timed("learn", c0)
            if g.vpool is not None and update % a.snapshot_every == 0:
                g.snapshot(update, self.played())
            del g.results[:-4000]
            own, before = int(self.own.sum()), self.samples[g.name]
            done = self.samples[g.name] = before + own
            passed = [mk for mk in a.marks if a.budget_samples and before < mk * a.budget_samples <= done]
            if update % a.ckpt_every == 0 or passed:
                self.save_actor(update)
            for mk in passed:
                with open(self.out / "marks.jsonl", "a") as f:
                    f.write(json.dumps({"mark": mk, "update": update, "samples": done, "by": dict(self.samples)}) + "\n")
            took = time.perf_counter() - tu
            tooks.append(took)
            used = float(np.minimum(tooks, 2 * np.median(tooks)).sum())  # the training clock: an update that compiled a graph counts as two usual ones at most
            ticks = [s for _, _, s in g.results[-a.window:]]
            row = {"update": update, "time": round(time.time()), "steps_per_s": round(a.steps * self.n / took), "steps_per_s_all": round(total / (time.perf_counter() - t0)),
                   "samples": own, "samples_per_s": round(own / took), "clock_used": round(used, 1), "samples_total": done, "samples_by": dict(self.samples), **st,
                   "clock": {k: round(v, 2) for k, v in self.clock.items()}, g.name: g.stats(a.window), "fight_ticks": round(float(np.mean(ticks)), 1) if ticks else None,
                   "opponents": self.opponents(), "behaviour": self.behaviour()}
            if self.surv.any():
                row["survival"] = survival_row(self.surv)
                self.surv_log = [*self.surv_log[-99:], self.surv.cpu().numpy().copy()]  # a copy: on the CPU, .cpu() is the tensor zeroed next
                self.surv.zero_()
            if self.frz.any():
                f = self.frz.tolist()
                row["freeze"] = {"frozen": int(f[0]), "under": round(f[1] / f[0], 4) if f[0] else None, "reach": round(f[2] / f[3], 4) if f[3] else None}
                self.frz.zero_()
            if self.und.any():
                u = self.und.tolist()
                row["under"] = {"frozen_melee": int(u[0]), "under": round(u[1] / u[0], 4) if u[0] else None}
                self.und.zero_()
            if self.ice[0]:
                row["ice"] = {"casts": int(self.ice[0]), "wasted": round(self.ice[1] / self.ice[0], 4)}
                self.ice[:] = 0
            if a.venge:
                c, h, sp, on = self.vng.tolist()
                row["venge"] = {"casts": int(c), "hidden": round(h / c, 4) if c else None, "opp_specs": int(sp), "venged": round(on / sp, 4) if sp else None}
                self.vng[:] = 0
            if a.diagnose_every and update % a.diagnose_every == 0:  # R17: why each skill is missing, to <run>/skills.json
                row["diagnosis"] = self.diagnose(update, row)
            if a.lessons:
                row["stage"], row["lesson"] = self.stage, self.course()[self.stage]["name"]
                row["lesson_opponents"], passing = self.next_lesson(update)  # the passed lesson's row; its fights from here are the next's
                if passing:
                    row["lesson_passed"] = passing
            with open(self.out / "metrics.jsonl", "a") as f:
                f.write(json.dumps(row) + "\n")
            log.info("%s", json.dumps(row))
            if update % a.save_every == 0 or update == a.updates or (a.budget_samples and done >= a.budget_samples):
                self.save(update)
            if a.train_seconds and used >= a.train_seconds:
                self.save_actor(update)
                self.save(update)
                log.info("the clock's %d s of training are spent at update %d, %d own samples", a.train_seconds, update, done)
                break
            if a.stop_samples and done >= a.stop_samples:
                self.save_actor(update)
                self.save(update)
                log.info("the box of %d own samples is spent at update %d, %d own samples", a.stop_samples, update, done)
                break
            if a.budget_samples and done >= a.budget_samples:
                log.info("budget of %d samples spent at update %d", a.budget_samples, update)
                break
        faulthandler.cancel_dump_traceback_later()
        g.env.close()


# ---- PvM: the kernel's seat episodes (rs_rl.kernel.KernelSeatEnv) as the fast loop's one group ----

TRACK = pathlib.Path(__file__).resolve().parents[1] / "league" / "pvm.json"


def reference() -> dict[str, float]:
    """The PvM league's frozen per-boss kills an hour (rl/league/pvm.json's reference): pvm_norm's denominators."""
    return {b: v["kills_h"] for b, v in json.loads(TRACK.read_text())["reference"]["bosses"].items()}


# the bosses scored but not trained solo (Corp was a team boss in 2009): the deficit
# draw keeps them at their even share, where a boss nobody kills alone would take the largest
TEAM = ("corp",)


def deficit_shares(results: list[dict], stage: int, bosses: tuple[str, ...], window: int) -> dict[str, float] | None:
    """--pvm-deficit: the hour's draw shares (R10, pvm-walk-2): draw_shares fed each boss's kills an hour
    over the league's reference rate, capped at its CAP (pvm_norm's), over its own last [window] / len(bosses) hours, not
    raw kills an episode, which starve KBD and the Mole for their high counts. A team boss keeps its even share. None
    until every boss has its window."""
    ref, per = reference(), max(1, window // len(bosses))
    rates = lesson_rates(results, stage, bosses, window, value=lambda r: min(r["kills"] * 6000 / max(r["ticks"], 6000) / ref[r["general"]], PVM_CAP))
    solo = {b: k for b, (k, _) in rates.items() if b not in TEAM}
    if len(solo) < 2 or any(n < per for _, n in rates.values()):
        return None
    return {b: round(v * len(solo) / len(bosses), 4) for b, v in draw_shares(solo).items()} | {b: round(1 / len(bosses), 4) for b in bosses if b in TEAM}


def pvm_lessons(bosses: tuple[str, ...]) -> list[dict]:
    """The PvM lessons over [bosses] (R10: unified's boss lessons generalised, every boss the kernel has):
    the easiest boss's fights from rs_rl.boss's curriculum starts, then each boss's single fights alone, easiest first by
    the league's reference rate (the champion's kills an hour there),
    the bosses already passed keeping --lesson-keep of the draws (`keep`); then trips over them all, then the hour (the
    league's own episode, no bar). A fight's bar is half of them won (rs_rl.boss's curriculum bar), a trip's 1.5 kills
    (above the scripted loop's 1); a boss whose reference is a floor (no kill an hour) sorts last. The
    leave head is closed before the hour (`leave`): a fight's or a trip's leave is a teleport out, which a fresh policy
    takes over every death (a smoke run teleported out of every fight by 0.6M samples, as S1's trips did)."""
    ref = reference()
    hour = sorted(bosses, key=lambda b: -ref.get(b, 0.0))
    # boss_seat's fights and trips name only its five; the hour's later bosses (the Mole, the Chaos Elemental, the King
    # Black Dragon) come in the hour alone
    order = [b for b in hour if b in SEAT_BOSSES]
    # the easiest boss first through rs_rl.boss's curriculum starts (a weak boss, no bodyguards, softer hits: the engine
    # runs' path from random init; a smoke run killed nothing in 3.9M samples of the whole fight)
    out = [{"name": f"{order[0]}-start{k}", "task": "boss_seat", "trip": False, "bosses": order[:1], "keep": (), "timeout_loss": 1.0, "bar": 0.5,
            "leave": False, "start": st} for k, st in enumerate(STAGES[:-1])]
    out += [{"name": b, "task": "boss_seat", "trip": False, "bosses": (b,), "keep": tuple(order[:k]), "timeout_loss": 1.0, "bar": 0.5, "leave": False}
            for k, b in enumerate(order)]
    return out + [{"name": "trips", "task": "boss_seat", "trip": True, "bosses": tuple(order), "keep": (), "timeout_loss": 0.0, "bar": 1.5, "leave": False},
                  {"name": "hour", "task": "boss_seat_hour", "trip": False, "bosses": tuple(hour), "keep": (), "timeout_loss": 0.0, "bar": None, "leave": True}]


class PvM:
    """The fast loop's group over the kernel's seat episodes: what unified's BossGroup holds (results tagged with the
    lesson, its stats, the reward normaliser) without the world."""

    name = "boss"

    def __init__(self, tr: Trainer, env: KernelSeatEnv, src: Source):
        self.tr, self.env, self.src, self.n = tr, env, src, env.num_envs
        self.heads = [h["n"] for h in env.contract["actions"]["heads"]]
        self.rnorm = RewardNorm(self.n, tr.args.gamma) if tr.args.norm_reward else None
        self.results: list[dict] = []
        self.stage: int | None = None
        self.shares: dict[str, float] | None = None
        self.vpool = None

    def stats(self, window: int) -> dict:
        """BossGroup.stats, and over the hours the league's numbers in the kernel: each boss's kills an hour over its
        reference (pvm_norm's mean, the bosses present weighing alike, each hour at most the league's CAP; the uncapped
        mean beside it), deaths and leaves an hour, over the full kits' hours (the league's); the short-kit drill's hours
        apart (deaths_h_short, leaves_h_short); the trips' share teleported out."""
        out = BossGroup.stats(self, window)
        hours = [r for r in self.results[-window:] if r.get("hour")]
        hour = lambda r, k: r[k] * 6000 / max(r["ticks"], 6000)  # noqa: E731
        rs = [r for r in hours if not r.get("short")]
        if rs:
            ref, by = reference(), {}
            for r in rs:
                by.setdefault(r["general"], []).append(r)
            norm = lambda cap: round(float(np.mean([np.mean([min(hour(r, "kills") / ref[b], cap) for r in v]) for b, v in by.items()])), 3)  # noqa: E731
            out["pvm_norm"], out["pvm_norm_uncapped"] = norm(PVM_CAP), norm(math.inf)
            out["deaths_h"] = round(float(np.mean([hour(r, "deaths") for r in rs])), 3)
            out["leaves_h"] = round(float(np.mean([hour(r, "leaves") for r in rs])), 3)
        if short := [r for r in hours if r.get("short")]:
            out["deaths_h_short"] = round(float(np.mean([hour(r, "deaths") for r in short])), 3)
            out["leaves_h_short"] = round(float(np.mean([hour(r, "leaves") for r in short])), 3)
        if trips := [r for r in self.results[-window:] if r.get("trip") and not r.get("hour")]:
            out["teleported"] = round(float(np.mean([r.get("teleported", False) for r in trips])), 3)
        if rooms := [r for r in self.results[-window:] if r.get("room")]:  # R41's party: each seat's one trip, the rooms check's measures
            out["kill_in_trip"] = round(float(np.mean([r["kills"] > 0 for r in rooms])), 3)
            out["kills_trip"] = round(float(np.mean([r["kills"] for r in rooms])), 3)
            out["deaths_trip"] = round(float(np.mean([r["died"] for r in rooms])), 3)
            out["trip_ticks"] = round(float(np.mean([r["ticks"] - r["leg_ticks"] for r in rooms])), 1)
        return out


class FastPvM(Fast):
    """rs_rl.fast's loop for the PvM track: the kernel's seat episodes (boss_seat's fights and trips, boss_seat_hour's
    hours) at every boss the kernel has, every row the policy's, stepped and learnt from on the device as the duels
    are (Fast's PPO step, checkpoints, --ema, --compile, the reaction delay), on the seat spaces' rows, so a checkpoint
    plays the engine's boss_seat_hour unchanged (the PvM league, rl/league/pvm.sh, scores it there). With
    --lessons, pvm_lessons; without, --boss-task (and --trip) at every boss evenly. With --pvm-room K (R41's party
    lesson), boss_seat_hour at --pvm-bosses' one boss, each K rows a party in one room (one fight, every member the
    learner), every episode the hour's one trip, as the rooms check and the Group Finder's group play it."""

    met_col = 17  # the info column of a step's swing met (+1) or not (-1): the seat's

    def __init__(self, args):
        if not args.boss_kernel or args.duel_kernel or args.duel_urls or args.boss_urls or args.surv_urls:
            raise ValueError("the PvM fast loop plays the kernel's seat episodes only (--boss-kernel)")
        if args.boss_teacher or args.trunk == "lm":
            raise ValueError("the fast loop has no teachers or LM trunk")
        args.act_device = args.device
        Trainer.__init__(self, args)
        self.bosses = tuple(args.pvm_bosses.split(",")) if args.pvm_bosses else PORTED
        if args.pvm_pay == "bench" and (len(self.bosses) != 1 or self.bosses[0] not in BOSS_HITPOINTS):
            raise ValueError(f"--pvm-pay bench: one of the Bench's bosses (--pvm-bosses {', '.join(BOSS_HITPOINTS)})")
        if args.pvm_room > 1 and (args.lessons or len(self.bosses) != 1 or args.boss_agents % args.pvm_room):
            raise ValueError("--pvm-room: one boss (--pvm-bosses), no --lessons, --boss-agents a multiple of the room")
        self.lessons = pvm_lessons(self.bosses) if args.lessons else [
            {"name": f"party{args.pvm_room}" if args.pvm_room > 1 else args.boss_task, "task": "boss_seat_hour" if args.pvm_room > 1 else args.boss_task,
             "trip": args.trip and args.pvm_room < 2, "bosses": self.bosses, "keep": (), "timeout_loss": args.boss_timeout_loss, "bar": None, "leave": True,
             "room": args.pvm_room if args.pvm_room > 1 else 0}]
        self.stage = min(self.stage, len(self.lessons) - 1) if args.lessons else 0
        self.pool, self.places = side_pool(args.teams) if args.teams else ([], [])
        self.unit = max(1, args.pvm_room, args.boss_room if isinstance(self, FastKernelTeam) else 1)  # a room's or a team's rows
        self.faced: list[dict] = []  # the lessons passed (lessons.json)
        self.shares, self.trend, self.began = None, [], 0  # Fast.save's (the duels' draw shares and plateau); the draw shares are the group's
        st = torch.load(self.out / "latest.pt", map_location="cpu", weights_only=False) if args.resume and (self.out / "latest.pt").exists() else None
        self.prior = st["results"].get("boss", []) if st else []
        self.prior_shares = st.get("shares") if st else None
        self.samples = {"boss": (st or {}).get("samples", {}).get("boss", 0)}
        self.latency = Latency(inference_ms=args.reaction_ms, tick_ms=600.0, jitter=args.reaction_jitter) if args.pve_delay < 0 else None
        self.draws = np.random.default_rng(args.seed + 7)
        self.params = [q for q in self.net.parameters() if q.requires_grad]
        self.shell, self.frozen, self.draw_p = None, [], 0.0
        self.surv = torch.zeros(len(SURVIVAL), device=self.dev)
        self.dry = torch.zeros(3, device=self.dev)  # --caves-dry-restore's counts: dry ticks with a restore open, those undrunk, restores chosen
        self.spent = 0.0  # the update's prayer points spent (prayer_drain)
        self.wasted = 0.0  # of them, the points on a prayer doing nothing (prayer_waste)
        self.boost = np.zeros(2)  # of them, the boost's points and those with no swing of its own in the row's delay (boost_waste)
        self.met = np.zeros(2)  # the update's steps with a swing at the player met and unmet by the overhead (info 17's sign: R23)
        if args.compile:
            if not isinstance(self.net, EgoNet) and args.trunk != "dense":
                raise ValueError("--compile is for the dense trunk and the ego network")
            self.forward, self.losses = torch.compile(self.forward, dynamic=True), torch.compile(self.losses, dynamic=True)
        self.clock: dict[str, float] = {}
        self.ema, self.ema_steps = None, 0
        if args.ema:
            self.ema = copy.deepcopy(self.net).eval().requires_grad_(False)
            self.ema_params = list(self.ema.parameters())
            if args.resume and (self.out / "ema.pt").exists():
                e = torch.load(self.out / "ema.pt", map_location=self.dev, weights_only=False)
                self.ema.load_state_dict(resumed(e["net"], self.saved_config or self.net.config, self.net.config, self.ent)[0], strict=False)
                self.ema_steps = e["steps"]
        self.g = None

    def reset_args(self) -> dict:
        """The lesson's env_reset arguments: a trip or not, its bosses' weights (the lesson's, --lesson-keep for the
        ones passed, or with --lesson-weights the draw shares), the run's account, attack speed and drill; with
        --pvm-price-fights a fight's death priced as a trip's, and in a lesson whose leave is open --pvm-short's
        short-kit drill."""
        from .grade import SEAT_ARGS
        a, les = self.args, self.lessons[self.stage]
        if self.g is not None and self.g.shares:
            w = dict(self.g.shares)
        elif les["keep"]:
            w = {b: 1.0 - a.lesson_keep for b in les["bosses"]} | {b: a.lesson_keep / len(les["keep"]) for b in les["keep"]}
        else:
            w = {b: 1.0 for b in les["bosses"]}
        account = a.boss_account and json.loads(pathlib.Path(a.boss_account[1:]).read_text() if a.boss_account.startswith("@") else a.boss_account)
        drill = dict(kv.split("=") for kv in a.pvm_drill.split(",")) if a.pvm_drill else {}
        start = {k: float(drill.pop(k)) for k in ("boss_hp", "hit_scale") if k in drill} | ({"sergeants": int(drill.pop("sergeants"))} if "sergeants" in drill else {})
        start = start | (les.get("start") or {})  # a curriculum lesson's start
        return ({"trip": True} if les["trip"] else {}) | {"bosses": w} | ({"account": account} if account else {}) \
            | ({"attack_speed": a.boss_attack_speed} if a.boss_attack_speed else {}) | ({"boss": start} if start else {}) \
            | ({"drill": {k: float(v) for k, v in drill.items()}} if drill else {}) | ({"price_fights": True} if a.pvm_price_fights else {}) \
            | ({"short": dict(zip(("share", "scale"), map(float, a.pvm_short.split(","))))} if a.pvm_short and les.get("leave", True) else {}) \
            | ({"boss_kit": a.boss_kit} if a.boss_kit else {}) | ({"tiles": True} if a.tiles else {}) | ({"switch": True} if a.switch else {}) \
            | ({"room": les["room"], "one_trip": True} if les.get("room") else {}) | ({"one_trip": True} if a.pvm_one_trip else {}) | pvm_extras(a) \
            | ({k: SEAT_ARGS[k] for k in ("attack_speed", "rune_saving", "bolt_effects", "respawn")} | {"pool": self.pool} if a.teams else {})

    def arrange(self, seed: int) -> None:
        """The lesson's env (a new one: its task's rows are their own width), the wire to the net, the rollout's buffers,
        every episode fresh."""
        a, les = self.args, self.lessons[self.stage]
        if self.g is not None:
            self.g.env.close()
        env = self.make_env(les)
        g = PvM(self, env, self.ent.sources[env.contract["task"]["space"]])
        if self.g is not None:
            g.results, g.rnorm = self.g.results, self.g.rnorm
        else:
            g.results, g.shares = self.prior, self.prior_shares if a.lesson_weights or a.pvm_deficit else None
            if a.pvm_deficit and g.shares and les["task"] == "boss_seat_hour":
                env.weigh(g.shares)  # a resumed hour draws as it did
        g.stage = self.stage
        self.g, self.groups, self.n = g, [g], g.n
        dev = self.dev
        self.wire = Wire(g.src, dev)
        self.to_source = Table(lambda u: g.src.to_source(u, {}), SIZES, dev)
        pin = (lambda t: t.pin_memory()) if dev.type == "cuda" else (lambda t: t)
        self.rows, self.masks = pin(torch.zeros(env.rows.shape)), pin(torch.zeros(env.masks.shape, dtype=torch.int8))
        self.acts = pin(torch.zeros((self.n, len(g.heads)), dtype=torch.int32))
        env.rows, env.masks = self.rows.numpy(), self.masks.numpy()
        T, n = a.steps, self.n
        z = lambda *shape, dtype=torch.int8: torch.zeros((T, n, *shape), dtype=dtype, device=dev)  # noqa: E731
        self.roll = {"raw": z(env.rows.shape[1], dtype=torch.float32), "mask": z(env.masks.shape[1]), "d": z(), "held": z(), "queue": z(CAP, len(SIZES)),
                     "act": z(len(SIZES)), "logp": z(dtype=torch.float32), "val": z(dtype=torch.float32)}
        if a.bot_play:
            raise ValueError("--bot-play is the team games' (Castle Wars, Stealing Creation): a boss task's bot teaches only")
        self.bots = Bots(a.bot, env.contract["task"]["name"], 0, self.placed) if a.bot_teach else None
        if a.bot_teach:  # the first rows, in whole rooms and teams, the panel bot labels each tick (rs_rl.mix's kick TASK=bot)
            self.taught = np.arange(n) < round(n // self.unit * a.bot_teach) * self.unit
            self.roll |= {"teach": z(len(SIZES)), "taught": z(dtype=torch.bool)}
        self.rew, self.term, self.trunc, self.own = np.zeros((T, n), np.float32), np.zeros((T, n), bool), np.zeros((T, n), bool), np.zeros((T, n), bool)
        g.env.reset(seed=seed)
        self.shut()
        self.seat = np.zeros(self.n, np.int64)
        self.d = np.array([self.delay(r) for r in range(self.n)], np.int64)
        self.react = Reactions(self.n, len(g.heads), dev)
        self.prev_done = np.zeros(self.n, bool)

    def placed(self, row: int) -> dict:
        return self.place(row, row % self.unit)

    def make_env(self, les: dict) -> KernelSeatEnv:
        """The lesson's kernel env."""
        return KernelSeatEnv(self.args.boss_agents, les["task"], self.full, self.reset_args(), threads=self.args.boss_kernel)

    def terms(self, rew: np.ndarray, i: np.ndarray) -> np.ndarray:
        """A step's reward: the seat's pay and unified's dense boss terms (the overhead met, damage to the boss), less
        --pvm-taken's price of the step's damage taken (R41's kite lesson: a tile not facetanked pays); under --pvm-pay
        bench the Bench's score as it accrues instead (rs_rl.grade.score_of: the kill and the share dealt of the boss standing)."""
        if self.args.pvm_pay == "bench":
            return (i[:, 2] + i[:, 0] / BOSS_HITPOINTS[self.bosses[0]]).astype(np.float32)
        return rew.astype(np.float32) + self.args.boss_prayer * i[:, 17] + self.args.boss_damage * i[:, 0] / 255.0 \
            - self.args.pvm_taken * i[:, 1] / 99.0

    def result(self, row: int) -> dict:
        """An ended episode's record (the lessons' and the stats' unit)."""
        return self.g.env.fight(row) | {"return": float(self.g.env.info[row, 7]), "stage": self.stage} | ({"room": True} if self.lessons[self.stage].get("room") else {})

    def shut(self) -> None:
        """The lesson's closed options in the masks the kernel wrote: the leave's before the hour."""
        if not self.lessons[self.stage].get("leave", True):
            names = [n for n, _ in self.g.env.heads]
            self.masks[:, sum(k for _, k in self.g.env.heads[:names.index("leave")]) + 1] = 0

    def delay(self, row: int) -> int:
        """A new episode's reaction delay: --pve-delay, or drawn as the duels' (0-2 ticks, mostly 1)."""
        return self.args.pve_delay if self.latency is None else min(self.latency.sample(self.draws), CAP)

    def opponents(self, n: int = 1000) -> dict:
        return {}

    def curriculum(self) -> dict:
        """An update's start curriculum and its row (FastZuk's); none here."""
        return {}

    def low_bar(self, rows: torch.Tensor) -> torch.Tensor:
        """Each row's low-tick bar: its boss's eating hitpoints (rs_rl.skills.EAT_AT, R25's research) over 99, else LOW_HP;
        the boss read off the last step's info (33), which an episode keeps."""
        bars = torch.tensor([EAT_AT.get(b, LOW_HP * 99) / 99 for b in SEAT_ALL], device=self.dev)
        return bars[self.up(self.g.env.info[:, 33].astype(np.int64))[rows]]

    @torch.no_grad()
    def tick(self, t: int) -> None:
        """One rollout tick: the rows up, the policy on every row, its choices through the reaction queues, the kernel's
        step, the seat's pay and unified's dense boss terms on what it wrote."""
        a, g, r, dev = self.args, self.g, self.roll, self.dev
        c0 = time.perf_counter()
        raw, mask = self.rows.to(dev, non_blocking=True), self.masks.to(dev, non_blocking=True)
        d, done = self.up(self.d), self.up(self.prev_done)
        held = self.react.held(d)
        r["raw"][t], r["mask"][t], r["d"][t], r["held"][t], r["queue"][t] = raw, mask, d, held, self.react.uni
        union = torch.zeros((self.n, len(SIZES)), dtype=torch.long, device=dev)
        with torch.autocast(dev.type, dtype=torch.bfloat16, enabled=a.amp):
            for rows in torch.arange(self.n, device=dev).split(a.act_rows):
                union[rows], r["logp"][t, rows], r["val"][t, rows] = self.forward(*self.inputs(rows, raw, mask, d, held), self.wire.privileged(raw[rows]))
        c0 = self.timed("act", c0)
        r["act"][t] = union
        if self.bots is not None:  # the panel bot on the taught rows, every tick of their episodes
            self.bots.drop(np.flatnonzero(self.prev_done))
            teach = self.taught & ~self.prev_done
            r["taught"][t] = self.up(teach)
            if teach.any():
                rows = np.flatnonzero(teach)
                r["teach"][t, self.up(rows)] = torch.from_numpy(g.src.from_source(self.bots.act(rows, g.env.rows, g.env.masks), self.bots.entries(g.env.rows[rows]))).to(dev, r["teach"].dtype)
            c0 = self.timed("bot", c0)
        surv = self.survive(torch.arange(self.n, device=dev), raw, mask, union)
        sent = self.react.land(self.to_source(union), union, d)
        sent[:, 0].masked_fill_(done, -1)  # an ended episode starts over in place
        self.acts.copy_(sent)
        self.react.made.masked_fill_(done, 0)
        c0 = self.timed("wait", c0)
        for row in np.flatnonzero(self.prev_done):
            self.d[row] = self.delay(row)
        before = g.env.rows[:, self.wire.own["prayer"]].copy()
        start = g.env.rows.copy() if a.prayer_waste or a.boost_waste or a.survival_stats else None
        g.env.tick(self.acts.numpy())
        self.shut()
        c0 = self.timed("env", c0)
        env, i = g.env, g.env.info
        rew = self.terms(env.rew, i)
        if surv is not None:
            rew = rew + surv.cpu().numpy()
        spent = prayer_drain(before, env.rows[:, self.wire.own["prayer"]], ~self.prev_done)
        rew = rew - a.prayer_cost * spent  # R23: a prayer point's cost (--prayer-cost)
        self.spent += float(spent.sum())
        if start is not None:
            wasted = prayer_waste(self.wire, start, env.rows, spent, a.waste_window)
            rew = rew - a.prayer_waste * wasted  # R23: a point on a prayer doing nothing costs (--prayer-waste)
            self.wasted += float(wasted.sum())
            mine, idle = boost_waste(self.wire, start, env.rows, spent, (self.d + a.boost_window).astype(np.float64))
            rew = rew - a.boost_waste * idle  # R23's lazy flick: a boost point with no own swing in the delay costs (--boost-waste)
            self.boost += float(mine.sum()), float(idle.sum())
        rew, term, trunc = timeout_as_loss(rew, env.term.astype(bool), env.trunc.astype(bool), self.lessons[self.stage]["timeout_loss"])
        self.rew[t], self.term[t], self.trunc[t], self.own[t] = rew, term, trunc, ~self.prev_done
        pr = i[~self.prev_done, self.met_col]
        self.met += (pr > 0).sum(), (pr < 0).sum()
        env.trunc[:] = trunc  # what fight() reads as a timeout
        for row in np.flatnonzero((term | trunc) & ~self.prev_done):
            g.results.append(self.result(row))
        env.done = term | trunc
        self.prev_done = term | trunc
        self.timed("terms", c0)

    def next_lesson(self, update: int) -> tuple[dict, dict | None]:
        """unified.Trainer.next_lesson on the kernel: the lesson's bosses (kills an episode over each one's own recent
        episodes, their draw shares with --lesson-weights), and when it is passed the next lesson's env."""
        a, g, les = self.args, self.g, self.lessons[self.stage]
        rates = lesson_rates(g.results, self.stage, les["bosses"], a.lesson_window)
        if a.pvm_deficit and les["task"] == "boss_seat_hour":
            if (s := deficit_shares(g.results, self.stage, les["bosses"], a.lesson_window)) is not None:
                g.shares = s
                g.env.weigh(s)  # the kernel's draws from each row's next episode on
        elif a.lesson_weights and len(rates) > 1:
            g.shares = draw_shares({b: k for b, (k, _) in rates.items()})
        row = {b: {"kills": round(k, 3), "episodes": n, "share": (g.shares or {}).get(b, round(1 / len(rates), 4))} for b, (k, n) in rates.items()}
        if self.stage + 1 >= len(self.lessons) or not passed(g.results, self.stage, a.lesson_window, les["bar"], les["bosses"], a.lesson_floor):
            return row, None
        self.stage += 1
        g.shares = None
        rec = {"update": update, "samples": self.samples["boss"], "from": les["name"], "to": self.lessons[self.stage]["name"], "stage": self.stage,
               "kills": round(float(np.mean([k for k, _ in rates.values()])), 3), "bosses": row}
        if a.release and not les.get("leave", True) and self.lessons[self.stage].get("leave", True):
            # the leave opens: its head, held and untrained while shut, starts again at --release's hold (the averaged copy's too)
            rel = {h: float(q) for h, q in (kv.split("=") for kv in a.release)}
            for net in (self.net,) if self.ema is None else (self.net, self.ema):
                for h, q in rel.items():
                    hold(net, [NAMES.index(h)], q)
            rec["released"] = rel
        self.faced.append(rec)
        self.arrange(a.seed + update)
        log.info("lesson %s passed at update %d (%.3f kills an episode): now %s", rec["from"], update, rec["kills"], rec["to"])
        return row, rec

    def train(self) -> None:
        a = self.args
        self.arrange(a.seed + self.start)
        (self.out / "manifest.json").write_text(json.dumps({"args": vars(a), "params": self.net.active_params(), "entity": self.ent.contract(), "loop": "fast-pvm",
                                                            "bosses": self.bosses, "lessons": self.lessons, "stage": self.stage}, default=str, indent=1))
        self.manifest(self.lessons)
        t0, total, update, tooks = time.perf_counter(), 0, self.start, []
        while not a.updates or update < a.updates:
            update += 1
            if a.stall_exit > 0:
                faulthandler.dump_traceback_later(a.stall_exit, exit=True)
            self.clock, tu = {}, time.perf_counter()
            for t in range(a.steps):
                self.tick(t)
            total += a.steps * self.n
            c0 = time.perf_counter()
            st = self.learn()
            self.timed("learn", c0)
            del self.g.results[:-20000]
            own, before = int(self.own.sum()), self.samples["boss"]
            done = self.samples["boss"] = before + own
            marks = [mk for mk in a.marks if a.budget_samples and before < mk * a.budget_samples <= done]
            if update % a.ckpt_every == 0 or marks:
                self.save_actor(update)
            for mk in marks:
                with open(self.out / "marks.jsonl", "a") as f:
                    f.write(json.dumps({"mark": mk, "update": update, "samples": done, "by": dict(self.samples)}) + "\n")
            took = time.perf_counter() - tu
            tooks.append(took)
            used = float(np.minimum(tooks, 2 * np.median(tooks)).sum())
            row = {"update": update, "time": round(time.time()), "steps_per_s": round(a.steps * self.n / took), "steps_per_s_all": round(total / (time.perf_counter() - t0)),
                   "samples": own, "samples_per_s": round(own / took), "clock_used": round(used, 1), "samples_total": done, "samples_by": dict(self.samples), **st,
                   "clock": {k: round(v, 2) for k, v in self.clock.items()}, "boss": self.g.stats(a.window), "stage": self.stage, "lesson": self.lessons[self.stage]["name"]}
            if self.surv.any():
                row["survival"] = survival_row(self.surv)
                self.surv.zero_()
            if self.dry[0]:  # R37: prayer run dry with a restore open, the share of those ticks with none chosen
                row["dry"] = {"dry_open": int(self.dry[0]), "undrunk": round(float(self.dry[1] / self.dry[0]), 4), "restores": int(self.dry[2])}
                self.dry.zero_()
            if self.boost[0]:  # the boost's points, those wasted, and its points a met swing (R23's lazy flick)
                row["boost_spent"], row["boost_wasted"] = round(self.boost[0], 1), round(self.boost[1], 1)
                row["boost_per_met"] = round(self.boost[0] / max(self.met[0], 1), 3)
                self.boost[:] = 0
            if self.met.sum():
                row["met"] = round(float(self.met[0] / self.met.sum()), 4)  # the overhead met a step a swing came (the policy's own draws)
                row["prayer_per_met"] = round(self.spent / max(self.met[0], 1), 3)  # points spent a swing the overhead met
                self.met[:] = 0
            row["prayer_spent"], self.spent = round(self.spent, 1), 0.0
            if self.wasted:
                row["prayer_wasted"], self.wasted = round(self.wasted, 1), 0.0
            if a.lessons:
                row["lesson_bosses"], passing = self.next_lesson(update)
                if passing:
                    row["lesson_passed"] = passing
            row |= self.curriculum()
            with open(self.out / "metrics.jsonl", "a") as f:
                f.write(json.dumps(row) + "\n")
            log.info("%s", json.dumps(row))
            if update % a.save_every == 0 or update == a.updates:
                self.save(update)
            if a.stop_samples and done >= a.stop_samples:
                self.save_actor(update)
                self.save(update)
                log.info("the box of %d own samples is spent at update %d", a.stop_samples, update)
                break
            if a.train_seconds and used >= a.train_seconds:
                self.save_actor(update)
                self.save(update)
                break
        faulthandler.cancel_dump_traceback_later()
        self.g.env.close()


# ---- R42 in the one model: boss_team's team fights on engine worlds, in a kernel env's arrays ----

class EngineSeats:
    """boss_team's engine worlds (platform.rl.Team: the Kalphite King's lair, Rise of the Six; no kernel copy) behind the
    arrays a kernel seat env writes, so FastPvM's loop steps them as it steps the kernel: rows (the space's entries then
    its privileged block), masks, reward, terminated, truncated and the seat's info columns FastPvM reads (seat.rs's
    Episode::info: 0 the step's damage to the boss as 255 x its share of the kill's hitpoints, 1 the step's damage taken,
    7 the return, 17 the step's prayer correctness, 33 a boss index (Graardor's, for low_bar)). `agents` seats a world,
    each `room` of them a team in an instance of its own (env_reset's room); an ended episode starts over in place."""

    def __init__(self, urls: list[str], agents: int, task: str, contract: dict, player: str, reset_args: dict):
        from .env import RsSharedVectorEnv
        self.env = RsSharedVectorEnv(urls, agents, task, ticks=1, contract=contract, player=player, reset_args=dict(reset_args))
        self.contract, self.task, self.reset_args = self.env.contract, task, self.env.reset_args
        self.num_envs = self.agents = self.env.num_envs
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        priv = int(self.contract["privileged"][0]["shape"][0])
        self.rows = np.zeros((self.num_envs, sum(n for _, n in self.entries) + priv), np.float32)
        self.masks = np.zeros((self.num_envs, sum(n for _, n in self.heads)), np.int8)
        self.rew, self.term, self.trunc = np.zeros(self.num_envs), np.zeros(self.num_envs, np.uint8), np.zeros(self.num_envs, np.uint8)
        self.info = np.zeros((self.num_envs, 40), np.float32)
        self.done = np.zeros(self.num_envs, bool)
        self.fights: list[dict] = [{} for _ in range(self.num_envs)]

    def _put(self, obs: dict, info: dict) -> None:
        self.rows[:] = np.concatenate([obs[name].reshape(self.num_envs, -1) for name, _ in self.entries] + [info["privileged"]], 1)
        self.masks[:] = np.concatenate([info["mask"][name].reshape(self.num_envs, -1) for name, _ in self.heads], 1)

    def reset(self, *, seed=None, options=None):
        obs, info = self.env.reset(seed=seed)
        self._put(obs, info)
        self.done[:] = False
        return obs, info

    def tick(self, acts: np.ndarray) -> None:
        """One step of every world (an ended episode's row starts over in place, its action unread)."""
        obs, rew, term, trunc, info = self.env.step(np.maximum(acts, 0))
        self._put(obs, info)
        self.rew[:], self.term[:], self.trunc[:] = rew, term, trunc
        self.info[:] = 0.0
        for r, m in enumerate(info["infos"]):
            self.info[r, 0] = 255.0 * m.get("dealt_share", 0.0)
            self.info[r, 1] = m.get("taken", 0)
            self.info[r, 4] = float(bool(m.get("reset")))
            self.info[r, 7] = m.get("return", 0.0)
            self.info[r, 17] = (m.get("shape") or {}).get("protected", 0.0)
            if m.get("fight"):
                self.fights[r] = m["fight"]

    def fight(self, r: int) -> dict:
        """The engine's info.fight for row r's episode as it ended (Boss.settle's)."""
        return dict(self.fights[r])

    def close(self) -> None:
        self.env.close()


class FastTeam(FastPvM):
    """FastPvM's loop on boss_team's engine worlds (EngineSeats, --boss-urls: the King's or the Six's, --boss-task's), each
    --boss-room seats a team, --boss-agents seats a world: rs_rl.mix's king and six tasks, the R42 team fights in the one
    model. No lessons; the reset is the fight's room, attack speed and kit (rl/experiments.jsonl r42-*)."""

    def __init__(self, args):
        if not args.boss_urls or args.boss_kernel or args.duel_kernel or args.duel_urls or args.surv_urls or args.lessons:
            raise ValueError("the team fights play boss_team's engine worlds only (--boss-urls), no lessons")
        args.boss_kernel = 1  # FastPvM's own check: the loop is the kernel's, the env below is not
        urls, args.boss_urls = args.boss_urls, []
        super().__init__(args)
        args.boss_urls = urls

    def make_env(self, les: dict) -> EngineSeats:
        a = self.args
        reset = {"room": a.boss_room} | ({"attack_speed": a.boss_attack_speed} if a.boss_attack_speed else {}) | ({"boss_kit": a.boss_kit} if a.boss_kit else {})
        return EngineSeats(a.boss_urls, a.boss_agents, a.boss_task, self.full, f"{a.player}{a.boss_task.removeprefix('boss_')[:4]}", reset)


class FastKernelTeam(FastPvM):
    """FastPvM's loop on the kernel's team fights as the Bench plays them (rs_rl.grade's kalphite-king and
    rise-of-the-six: KernelSeatEnv's boss_kalphiteking and boss_six), each --boss-room rows a team in a room of its own, a
    seat that falls walking back in for Team.LEG's 400 ticks (grade.TEAM_ARGS): rs_rl.mix's kk and rots tasks, FastTeam's
    fights without the engine's worlds. No lessons."""

    def __init__(self, args):
        if args.lessons or args.boss_task not in TEAM_TASKS or args.boss_room < 2 or args.boss_agents % args.boss_room:
            raise ValueError("the kernel's team fights: --boss-task boss_kalphiteking or boss_six, --boss-room seats a team, whole teams, no lessons")
        super().__init__(args)

    HITPOINTS = {"boss_kalphiteking": 2600, "boss_six": 6 * 500}  # the King's; the six brothers' together (a clear), at 2009's attack speed

    def terms(self, rew: np.ndarray, i: np.ndarray) -> np.ndarray:
        """FastPvM's, or under --team-pay bench the Bench's score as it accrues (rs_rl.grade's: the team's kill, the share
        of the King or of the six brothers dealt, net of their heals), every seat paid the team's kill and its own share, a
        death or a leave costing --team-death (the kills the seat's 400 ticks walking back in would have made at the
        baseline's rate): a leave is the episode's leaves (seat info 26) rising, which a reset starts over."""
        if self.args.team_pay == "task":
            return super().terms(rew, i)
        seen = getattr(self, "leaves_seen", np.zeros(len(i), np.float32))
        left, self.leaves_seen = np.maximum(i[:, 26] - seen, 0.0), i[:, 26].astype(np.float32)
        from .grade import TEAM_ARGS
        whole = self.HITPOINTS[self.args.boss_task] * (self.args.boss_attack_speed or TEAM_ARGS["attack_speed"])  # content.boss.hitpoints
        return (i[:, 2] + i[:, 0] / whole - self.args.team_death * (i[:, 3] + left)).astype(np.float32)

    def reset_args(self) -> dict:
        from .grade import TEAM_ARGS
        a = self.args
        return dict(TEAM_ARGS) | {"room": a.boss_room} | ({"attack_speed": a.boss_attack_speed} if a.boss_attack_speed else {}) | ({"pool": self.pool} if a.teams else {})


def caves_lessons(order: str = "late") -> list[dict]:
    """The whole Fight Cave's lessons (R20): the cave from later starts to earlier ones (the start wave drawn evenly over
    the lesson's span, through Jad), then the whole run from wave 1, which has no bar. A lesson passes when its episodes'
    progress (the waves from the start cleared, Jad's kill the last, over those there were) reaches the bar. Not Jad alone
    first: from random init his fight pays almost nothing (a CPU smoke of 1M samples dealt him 2-4% of his hitpoints a
    fight, no kill), where a late start's waves pay a tenth of a kill each and bring Jad in a ninth of the episodes.
    Each lesson's budget is CAVES_WAVE_TICKS a wave from its earliest start, the whole run's the task's 20,000; a run out
    of it a loss with --boss-timeout-loss: caves-fast-1 (no loss, the task's 20,000) learnt to wait out of the monsters' reach.
    Order "forward" (--caves-order): starts drawn from wave 1 up to 15, 30, 45, then 63, each of the first three passed when
    half its episodes get past its top wave ("past"), the last at the late order's bar, then the whole run: from random init
    a start in waves 1-10 clears 3.4 waves under random acts, one in 55-63 none (rl-meas/r20/fast2/spans.txt)."""
    span = lambda lo: CAVES_WAVE_TICKS * (64 - lo)  # noqa: E731
    if order == "forward":
        return [{"name": f"to{hi}", "wave": (1, hi), "bar": 0.5, "budget": span(1), "past": hi} for hi in (15, 30, 45)] \
            + [{"name": "to63", "wave": (1, 63), "bar": 0.5, "budget": span(1)}, {"name": "whole", "wave": (1, 1), "bar": None, "budget": 20000}]
    return [{"name": "late", "wave": (55, 63), "bar": 0.5, "budget": span(55)}, {"name": "ket-zek", "wave": (31, 63), "bar": 0.5, "budget": span(31)},
            {"name": "half", "wave": (16, 63), "bar": 0.5, "budget": span(16)}, {"name": "whole", "wave": (1, 1), "bar": None, "budget": 20000}]


# a lesson's ticks a wave (its budget's): SurvivalBaseline takes 195 a wave from wave 55 and 108 from wave 1 (R20 tier 3)
CAVES_WAVE_TICKS = 300


def progress(r: dict) -> float:
    """An episode's share of its way to Jad's kill: the waves it cleared from its start wave, his kill the last."""
    return (r["waves_cleared"] + int(r["killed"])) / max(1, 64 - r["start_wave"])


def lesson_value(les: dict):
    """A caves lesson's per-episode value against its bar: past its top wave (a forward lesson's "past"), else progress."""
    return (lambda r: float(r["wave"] > les["past"] or r["killed"])) if "past" in les else progress


def caves_course(args) -> list[dict]:
    """FastCaves' lessons for its args: caves_lessons' order with --lessons, else the whole run from --caves-wave. Each
    runs to --caves-budget when set, else its own budget, or the task's 20,000 under --caves-wave-deadline: the deadline
    takes the lesson budget's place (caves-fast-2's 18,900 put the stall's loss ~14,000 ticks off, 1e-6 at 0.999)."""
    lessons = caves_lessons(args.caves_order) if args.lessons else [{"name": "whole", "wave": tuple(int(w) for w in args.caves_wave.split("-")), "bar": None, "budget": 20000}]
    for les in lessons:
        les |= {"task": "caves", "trip": False, "bosses": ("caves",), "keep": (), "timeout_loss": args.boss_timeout_loss, "leave": True}
        les["budget"] = args.caves_budget or (20000 if args.caves_wave_deadline else les["budget"])
        if len(les["wave"]) == 1:
            les["wave"] = les["wave"] * 2
    return lessons


CAVE_PAR = (45.0, 1.2)  # ticks a wave: the first, and for each wave on


def wave_deadline(ticks: np.ndarray, cleared: np.ndarray, reset: np.ndarray, at: np.ndarray, deadline: int) -> tuple[np.ndarray, np.ndarray]:
    """Each cave's wave held to its deadline (--caves-wave-deadline): `at` the tick its wave started (a restart's 0, a
    clear's tick: caves::INFO 10 the ticks, 19 the step's waves cleared, 4 the restart), over where `deadline` ticks
    have passed since without a clear. Returns (over, the new `at`)."""
    at = np.where(reset | (cleared > 0), ticks, at)
    return ticks - at >= deadline, at


def speed_pay(wave: np.ndarray, done: np.ndarray, reset: np.ndarray, cost: float) -> np.ndarray:
    """--caves-time's pay in each cave: a tick costs `cost`, and a wave's end (`done`: its clear, or Jad's kill) gives back
    its par's (CAVE_PAR, about the Bench baseline's ticks for wave `wave`), so a wave under par pays, one over costs, and
    a death saves nothing. A restart's tick (`reset`) is free."""
    return (cost * (np.where(done, CAVE_PAR[0] + CAVE_PAR[1] * wave, 0.0) - 1.0) * ~reset).astype(np.float32)


def prayer_pay(protected: np.ndarray, reset: np.ndarray, paid: np.ndarray, weight: float, cap: float) -> tuple[np.ndarray, np.ndarray]:
    """--boss-prayer's pay in each cave: `weight` for each of Jad's swings the overhead met (caves::INFO 18 +1), less
    `weight` for each it missed (-1), the met swings' pay at most `cap` an episode (--caves-prayer-cap; 0 none):
    caves-fast-4 met 98% of his swings to the deadline, ~+7.7 against his kill's +1.25. `paid` the episode's met pay so
    far, back to 0 on a restart (INFO 4). Returns (the pay, the new `paid`)."""
    paid = np.where(reset, 0.0, paid).astype(np.float32)
    met = weight * (protected > 0)
    if cap:
        met = np.minimum(met, np.maximum(cap - paid, 0.0))
    return (met - weight * (protected < 0)).astype(np.float32), paid + met


def jad_damage_pay(dealt: np.ndarray, left: np.ndarray, reset: np.ndarray, low: np.ndarray, weight: float) -> tuple[np.ndarray, np.ndarray]:
    """--caves-jad-damage's pay in each cave (R37): `weight` for Jad's whole bar taken, beside the task's own 0.25, paid
    as the kernel pays its damage: on a new low of his hitpoints only, so a hit his healers undo is not paid twice.
    `dealt` the step's damage to him (caves::INFO 0, nonzero only on a new low), `left` his share left (INFO 11: 0 before
    he spawns and at his death), `low` the episode's lowest share so far, back to 1 on a restart (INFO 4). Returns (the
    pay, the new `low`)."""
    low = np.where(reset, 1.0, low)
    hit = dealt > 0
    pay = np.where(hit, weight * (low - left), 0.0)
    low = np.where(hit, left, np.where(left > 0, np.minimum(low, left), low))
    return pay.astype(np.float32), low.astype(np.float32)


def jad_heal_cost(left: np.ndarray, reset: np.ndarray, prev: np.ndarray, weight: float) -> tuple[np.ndarray, np.ndarray]:
    """--caves-jad-heal's cost in each cave (R39 v2): `weight` for Jad's whole bar his healers give back, the mirror of the
    task's damage pay, so the progress a fight loses shows in its return (the kernel pays only his new lows, so a heal
    leaves the pay flat). `left` his share left (INFO 11: 0 before he spawns and at his death), `prev` the step before's
    (0 on a restart, INFO 4). Returns (the cost, the new `prev`)."""
    prev = np.where(reset, 0.0, prev)
    healed = np.where((prev > 0) & (left > 0), np.maximum(left - prev, 0.0), 0.0)
    return (weight * healed).astype(np.float32), left.astype(np.float32)


class FastCaves(FastPvM):
    """rs_rl.fast's loop for the whole Fight Cave (pvm_survival's caves, R20): the kernel's caves (rs_rl.kernel
    KernelCavesEnv) on --caves-kernel threads, --boss-agents caves, the space's rows as the engine sends them, so a
    checkpoint plays the engine's caves task (and jad) unchanged. With --lessons, caves_lessons (late waves first, then
    earlier starts, then the whole run); without, the whole run from --caves-wave. The reward is the task's pay (a tenth of
    a kill a wave cleared, Jad's kill, damage to him, damage taken, death, supplies, time) and --boss-prayer for each of
    Jad's swings the overhead met (less for each it missed; --caves-prayer-cap: the met ones' at most that an episode). --caves-drill: a drill's start for every episode. An episode
    runs to the lesson's budget (--caves-budget: every lesson's), out of it a loss of --boss-timeout-loss; with
    --caves-wave-deadline a wave not cleared within that many ticks of its start ends it, a loss of --caves-deadline-loss."""

    met_col = 18  # caves::INFO's protected (Jad's swings); its 17 is the start wave

    def __init__(self, args):
        args.boss_kernel = args.caves_kernel
        super().__init__(args)
        self.lessons = caves_course(args)
        self.stage = min(self.stage, len(self.lessons) - 1)
        self.began = self.samples["boss"]

    def arrange(self, seed: int) -> None:
        super().arrange(seed)
        self.wave_at, self.over, self.prayer_paid = np.zeros(self.n, np.float32), np.zeros(self.n, bool), np.zeros(self.n, np.float32)
        self.jad_low, self.jad_prev = np.ones(self.n, np.float32), np.zeros(self.n, np.float32)

    def reset_args(self) -> dict:
        from .grade import JAD_ARGS  # the Bench's and Express's dials; --boss-attack-speed 1 --bolt-effects 1 are 2009's (the Normal world's)
        a, les = self.args, self.lessons[self.stage]
        drill = {k: float(v) for k, v in (kv.split("=") for kv in a.caves_drill.split(","))} if a.caves_drill else {}
        return JAD_ARGS | {"wave": list(les["wave"]), "budget": les["budget"]} | ({"attack_speed": a.boss_attack_speed} if a.boss_attack_speed else {}) \
            | ({"bolt_effects": a.bolt_effects} if a.bolt_effects else {}) \
            | ({"drill": drill} if drill else {}) | ({"tiles": True} if a.tiles else {})

    def make_env(self, les: dict) -> KernelCavesEnv:
        return KernelCavesEnv(self.args.boss_agents, "caves", self.full, self.reset_args(), threads=self.args.caves_kernel)

    def terms(self, rew: np.ndarray, i: np.ndarray) -> np.ndarray:
        """The task's pay and --boss-prayer's (prayer_pay, capped by --caves-prayer-cap); under --caves-wave-deadline a cave over it (not ended by the kernel this
        step) ends here as a terminal loss: the kernel's term is set, its next act restarts it."""
        pay, self.prayer_paid = prayer_pay(i[:, 18], i[:, 4] > 0, self.prayer_paid, self.args.boss_prayer, self.args.caves_prayer_cap)
        out = rew.astype(np.float32) + pay
        if self.args.caves_jad_damage:
            dmg, self.jad_low = jad_damage_pay(i[:, 0], i[:, 11], i[:, 4] > 0, self.jad_low, self.args.caves_jad_damage)
            out += dmg
        if self.args.caves_jad_heal:
            heal, self.jad_prev = jad_heal_cost(i[:, 11], i[:, 4] > 0, self.jad_prev, self.args.caves_jad_heal)
            out -= heal
        if self.args.caves_time:
            out += speed_pay(i[:, 9] - (i[:, 2] <= 0), (i[:, 19] > 0) | (i[:, 2] > 0), i[:, 4] > 0, self.args.caves_time)
        if self.args.caves_wave_deadline:
            env = self.g.env
            self.over, self.wave_at = wave_deadline(i[:, 10], i[:, 19], i[:, 4] > 0, self.wave_at, self.args.caves_wave_deadline)
            self.over &= ~env.term.astype(bool)
            out -= self.args.caves_deadline_loss * self.over
            env.term[self.over], env.trunc[self.over] = 1, 0
        return out

    def survive(self, own: torch.Tensor, raw: torch.Tensor, mask: torch.Tensor, union: torch.Tensor) -> torch.Tensor | None:
        """--caves-low-brew: a tick at half hitpoints or under with a brew open and none chosen costs it (R22's low_uneaten
        for the cave's only healing: caves-fast-1's potion head stopped drinking at all). The counts as survival_row's:
        low_open the low ticks with a brew open, uneaten those without one chosen, brews every brew chosen.
        --caves-dry-restore (R37): a tick alive with prayer at DRY or under and a restore open, none chosen, costs it
        (caves-fast-5 died at Jad with prayer at 0.6 and 34 restore doses left); its counts in self.dry."""
        w, dry = self.args.caves_low_brew, self.args.caves_dry_restore
        if not (w or dry):
            return None
        rows = own[~self.up(self.prev_done)[own]]
        out = torch.zeros(self.n, device=self.dev)
        if len(rows):
            hp, um = raw[rows, self.wire.own["hitpoints"]].float(), self.wire.mask(mask[rows], raw[rows])
            if w:
                brew = union[rows, POTION] == BREW
                low = (hp <= 0.5) & (hp > 0) & (um[:, sum(SIZES[:POTION]) + BREW] > 0)
                out[rows] -= w * (low & ~brew).float()
                self.surv[0] += low.sum()
                self.surv[1] += (low & ~brew).sum()
                self.surv[5] += brew.sum()
            if dry:
                restore = union[rows, POTION] == RESTORE
                dried = (raw[rows, self.wire.own["prayer"]].float() <= DRY) & (hp > 0) & (um[:, sum(SIZES[:POTION]) + RESTORE] > 0)
                out[rows] -= dry * (dried & ~restore).float()
                self.dry += torch.stack([dried.sum(), (dried & ~restore).sum(), restore.sum()]).float()
        return out

    def result(self, row: int) -> dict:
        return self.g.env.fight(row) | {"return": float(self.g.env.info[row, 12]), "stage": self.stage, "general": "caves", "deadline": bool(self.over[row])}

    def shut(self) -> None:
        pass

    def next_lesson(self, update: int) -> tuple[dict, dict | None]:
        """The lesson's progress over its last --lesson-window episodes; passed at its bar (or after --lesson-budget own
        samples in it), the next lesson's env."""
        a, g, les = self.args, self.g, self.lessons[self.stage]
        rates = lesson_rates(g.results, self.stage, ("caves",), a.lesson_window, value=lesson_value(les))
        row = {"progress": round(rates["caves"][0], 3), "episodes": rates["caves"][1], "wave": list(les["wave"])}
        if a.caves_wave_deadline:
            row["deadline"] = round(lesson_rates(g.results, self.stage, ("caves",), a.lesson_window, value=lambda r: float(r.get("deadline", False)))["caves"][0], 3)
        if self.stage + 1 >= len(self.lessons):
            return row, None
        over = a.lesson_budget and self.samples["boss"] - self.began >= a.lesson_budget
        if not over and not passed(g.results, self.stage, a.lesson_window, les["bar"], ("caves",), value=lesson_value(les)):
            return row, None
        self.stage += 1
        self.began = self.samples["boss"]
        rec = {"update": update, "samples": self.samples["boss"], "from": les["name"], "to": self.lessons[self.stage]["name"], "stage": self.stage,
               "progress": row["progress"], "by": "budget" if over else "bar"}
        self.faced.append(rec)
        self.arrange(a.seed + update)
        log.info("lesson %s passed at update %d (progress %.3f): now %s", rec["from"], update, rec["progress"], rec["to"])
        return row, rec


class FastZuk(FastPvM):
    """rs_rl.fast's loop for TzKal-Zuk (pvm_inferno's zuk, C7): the kernel's fight (rs_rl.kernel KernelZukEnv) on
    --zuk-kernel threads, --boss-agents arenas, the space's rows as the engine sends them, so a checkpoint plays the
    engine's zuk task unchanged. The reward is the task's pay (InfernoRl.settle: Zuk's kill, damage to him, damage taken,
    death, supplies, time); an episode out of the task's 4,000 ticks a loss of --boss-timeout-loss. No lessons: rs_rl.mix's
    zuk task."""

    met_col = 7  # zuk::INFO has no swings met: a column it leaves 0

    def __init__(self, args):
        if args.lessons:
            raise ValueError("the Zuk loop has no lessons")
        from .mix import UNION
        args.boss_kernel = args.zuk_kernel
        args.union = getattr(args, "union", None) or UNION  # the one model's union: a Zuk specialist kicks into rs_rl.mix as it is
        super().__init__(args)
        self.lessons = [{"name": "zuk", "task": "zuk", "trip": False, "bosses": ("zuk",), "keep": (), "timeout_loss": args.boss_timeout_loss, "bar": None, "leave": True}]
        self.stage = 0

    def reset_args(self) -> dict:
        return {"attack_speed": self.args.boss_attack_speed} if self.args.boss_attack_speed else {}

    def make_env(self, les: dict) -> KernelZukEnv:
        a = self.args
        from .grade import JAD_ARGS
        waves = [int(w) for w in a.zuk_waves.split("-")]
        run = JAD_ARGS | {"wave": [waves[0], waves[-1]]} if a.zuk_run == "inferno" else {}  # the run at the Bench's dials
        return KernelZukEnv(a.boss_agents, a.zuk_run, self.full, self.reset_args() | run | {"cover": a.zuk_cover, "late": a.zuk_late, "set": a.zuk_set, "weak": a.zuk_weak},
                            threads=a.zuk_kernel)

    def arrange(self, seed: int) -> None:
        super().arrange(seed)
        self.cleared = np.zeros(self.n, np.float32)

    def terms(self, rew: np.ndarray, i: np.ndarray) -> np.ndarray:
        """The task's pay, or under --zuk-pay bench a boss-only score (Zuk's share dealt, 1 for the kill, a death free) as
        it accrues, a death costing --zuk-death: the task's pay prices 99 hitpoints taken as all of
        Zuk's dealt, so its policy hides in the cover and swings at him on 2% of its ticks where the baseline swings on 45%.
        The inferno run (--zuk-run inferno) under bench pay is the Bench's zuk score as it accrues: each wave cleared and
        Zuk's share dealt over 69, the kill 1 more."""
        if self.args.zuk_pay == "task":
            return rew.astype(np.float32)
        if self.args.zuk_run == "inferno":
            waves = np.maximum(i[:, 7] - self.cleared, 0.0)
            self.cleared = i[:, 7].astype(np.float32)
            return ((waves + i[:, 0] / 1200.0) / 69.0 + i[:, 2] - self.args.zuk_death * i[:, 3]).astype(np.float32)
        return (i[:, 0] / 1200.0 + i[:, 2] - self.args.zuk_death * i[:, 3]).astype(np.float32)

    def result(self, row: int) -> dict:
        """The episode's record; its kills Zuk's (the stats' unit), the monsters it killed beside them, its start."""
        f = self.g.env.fight(row)
        return f | {"kills": int(f["killed"]), "monsters": f["kills"], "return": float(self.g.env.info[row, 10]), "stage": 0, "general": "zuk"}

    def shut(self) -> None:
        pass

    def curriculum(self) -> dict:
        """C7's training starts (zuk::Fight::start_in), set for each arena's next episode: --zuk-late of them in Jad's
        phase, --zuk-set of the rest with a set coming for the glyph, --zuk-weak of those two with their monsters already up and
        weakened, and --zuk-cover of them in the glyph's cover, annealed
        toward the arena's own start as Zuk's share dealt rises (its mean over the window's episodes begun at the arena's
        start or in the cover: --zuk-cover x (1 - dealt / --zuk-anneal), 0 from --zuk-anneal on). Each start kind's
        episodes, kills, deaths and share dealt beside it."""
        a = self.args
        rs = self.g.results[-a.window:]
        early = [1.0 - r["goal_left"] for r in rs if r["start"] < 2]
        cover = a.zuk_cover * min(1.0, max(0.0, 1.0 - float(np.mean(early)) / a.zuk_anneal)) if early else a.zuk_cover
        self.g.env.starts(cover, a.zuk_late, a.zuk_set, a.zuk_weak)
        by = {k: [r for r in rs if r["start"] == i] for i, k in enumerate(("arena", "cover", "late_open", "late", "set", "set_weak", "late_weak"))}
        if a.zuk_run == "inferno":  # the run's waves cleared an episode, from its drawn start
            return {"waves_cleared": round(float(np.mean([r["waves_cleared"] for r in rs])), 2) if rs else 0.0}
        return {"starts": {"cover_share": round(cover, 4), "late_share": a.zuk_late, "set_share": a.zuk_set, "weak_share": a.zuk_weak} | {k: {"episodes": len(v), "kills": round(float(np.mean([r["kills"] for r in v])), 3),
                "died": round(float(np.mean([bool(r.get("died")) for r in v])), 3), "goal_dealt": round(float(np.mean([1.0 - r["goal_left"] for r in v])), 4)} for k, v in by.items() if v}}



class FastJad(FastZuk):
    """FastZuk's loop on the kernel's jad (KernelJadEnv, Jad alone in the ranged kit at grade.JAD_ARGS' attack speed and
    bolt effects), the fight's own pay, its time cost with it, so a kill sooner pays more: rs_rl.mix's jadsolo
    task. No lessons, no start curriculum."""

    met_col = 9  # jad::INFO has no swings met: a column it leaves 0

    def __init__(self, args):
        super().__init__(args)
        self.lessons = [{"name": "jad", "task": "jad", "trip": False, "bosses": ("jad",), "keep": (), "timeout_loss": args.boss_timeout_loss, "bar": None, "leave": True}]

    def terms(self, rew: np.ndarray, i: np.ndarray) -> np.ndarray:
        """The fight's pay, each tick costing --jad-time more: the kernel's time cost (jad::TIME, 0.0002 a tick against a
        kill's 1) is a third of a kill's bonus falling by 1/1500 a tick over the task's 1,500-tick budget."""
        return (rew - self.args.jad_time).astype(np.float32)

    def make_env(self, les: dict) -> KernelJadEnv:
        from .grade import JAD_ARGS
        return KernelJadEnv(self.args.boss_agents, "jad", self.full, dict(JAD_ARGS), threads=self.args.zuk_kernel)

    def result(self, row: int) -> dict:
        """The episode's record (KernelJadEnv's info.fight); its kills Jad's."""
        i = self.g.env.info[row]
        return {"killed": bool(i[2]), "kills": int(i[2]), "died": bool(i[3]), "timeout": bool(self.g.env.trunc[row]), "ticks": int(i[10]),
                "goal_left": float(i[11]), "monsters": int(i[6]), "return": float(i[12]), "stage": 0, "general": "jad"}

    def curriculum(self) -> dict:
        return {}

def parser():
    ap = unified_parser()
    ap.add_argument("--boss-kernel", type=int, default=0, help="PvM: the kernel's seat episodes on this many threads (FastPvM; --boss-agents players), in place of --boss-urls' worlds")
    ap.add_argument("--caves-kernel", type=int, default=0, help="the whole Fight Cave: the kernel's caves on this many threads (FastCaves; --boss-agents caves)")
    ap.add_argument("--zuk-kernel", type=int, default=0, help="TzKal-Zuk: the kernel's fight on this many threads (FastZuk; --boss-agents arenas)")
    ap.add_argument("--zuk-cover", type=float, default=0.0, help="Zuk: the share of episodes begun in the glyph's cover at the start, annealed by --zuk-anneal (FastZuk.curriculum)")
    ap.add_argument("--team-pay", choices=["task", "bench"], default="task", help="kk and rots: the seat's pay or the Bench's score (FastKernelTeam.terms)")
    ap.add_argument("--team-death", type=float, default=0.0, help="kk and rots under --team-pay bench: a death's cost in kills")
    ap.add_argument("--zuk-pay", choices=["task", "bench"], default="task", help="Zuk's reward: the task's pay (InfernoRl.settle) or the Bench's score (FastZuk.terms)")
    ap.add_argument("--zuk-death", type=float, default=0.25, help="Zuk under --zuk-pay bench: a death's cost")
    ap.add_argument("--zuk-run", choices=["zuk", "inferno"], default="zuk", help="FastZuk's fight: Zuk's wave alone or the whole Inferno run (the Bench's zuk)")
    ap.add_argument("--zuk-waves", default="1", help="--zuk-run inferno: the start wave, or lo-hi drawn evenly each episode")
    ap.add_argument("--jad-time", type=float, default=0.0, help="jadsolo: a tick's cost beside the kernel's own (FastJad.terms)")
    ap.add_argument("--zuk-anneal", type=float, default=0.5, help="Zuk: the share of his hitpoints dealt (episodes not begun in Jad's phase) at which the cover starts reach 0")
    ap.add_argument("--zuk-late", type=float, default=0.0, help="Zuk: the share of episodes begun in Jad's phase (Zuk at 241-479, the player in the glyph's cover)")
    ap.add_argument("--zuk-set", type=float, default=0.0, help="Zuk: of the episodes not begun in Jad's phase, the share begun with a set coming for the glyph (Zuk at 601-1200, the player in the cover)")
    ap.add_argument("--zuk-weak", type=float, default=0.0, help="Zuk: of the Jad-phase and set starts, the share begun with their monsters already up at 1 to their full hitpoints (zuk-spec3-result)")
    ap.add_argument("--bolt-effects", type=float, default=0.0, help="the cave's bolt_effects dial in place of the Bench's (grade.JAD_ARGS)")
    ap.add_argument("--caves-wave", default="1", help="caves without --lessons: the start wave, or lo-hi drawn evenly")
    ap.add_argument("--caves-budget", type=int, default=0, help="caves: an episode's ticks before it is cut off (0: the lesson's, caves_lessons; the whole run without --lessons the task's 20000)")
    ap.add_argument("--caves-order", default="late", choices=["late", "forward"], help="caves --lessons: caves_lessons' order (late starts first, or early starts widening upward)")
    ap.add_argument("--caves-low-brew", type=float, default=0.0, help="caves: a tick at half hitpoints or under with a brew open and none chosen costs this")
    ap.add_argument("--caves-dry-restore", type=float, default=0.0, help="caves (R37): a tick at a quarter of prayer or under with a restore open and none chosen costs this")
    ap.add_argument("--caves-wave-deadline", type=int, default=0, help="caves: a wave not cleared within this many ticks of its start ends the run (0: none); "
                    "every lesson's budget then the task's 20000")
    ap.add_argument("--caves-prayer-cap", type=float, default=0.0, help="caves: --boss-prayer's pay for Jad's swings met at most this an episode, a missed one's loss uncapped (0: none)")
    ap.add_argument("--caves-jad-heal", type=float, default=0.0, help="caves (R39 v2): the hitpoints Jad's healers give back cost this for his whole bar (0.25: the mirror of the task's damage pay; 0: none)")
    ap.add_argument("--caves-jad-damage", type=float, default=0.0, help="caves (R37): damage to Jad pays this more for his whole bar, on his new lows as the task's own 0.25 (0: none)")
    ap.add_argument("--caves-deadline-loss", type=float, default=2.0, help="caves: the loss of a run ended by --caves-wave-deadline")
    ap.add_argument("--caves-time", type=float, default=0.0, help="caves: a tick costs this more, a wave's end giving back its par's (speed_pay; 0: none)")
    ap.add_argument("--caves-drill", default="", help="caves: a drill's start, k=v,... of hp, prayer (shares taken off), brews, restores (the kit's 9 and 18), hit_scale, jad_hp")
    ap.add_argument("--pvm-bosses", default="", help="PvM: the bosses its episodes draw (comma-separated; default every one the kernel has: rs_rl.kernel.PORTED)")
    ap.add_argument("--pvm-drill", default="", help="PvM: a drill's start for every episode, k=v,... of boss_hp, sergeants (how many stand), hit_scale, hp, prayer (the kernel's start and drill options: R17's remedies)")
    ap.add_argument("--tiles", action="store_true", help="PvM: the seat's tile head open (R30: a one-tile step; its terrain entry is there either way)")
    ap.add_argument("--switch", action="store_true", help="PvM: the seat's set head open and a tier kit's second set packed (R30 (c): the Kalphite Queen's phase-2 crossbow; with --boss-kit)")
    ap.add_argument("--pvm-price-fights", action="store_true", help="PvM: a single fight's death priced as a trip's (its lost items in kills of the mean drop), not -1 alone")
    ap.add_argument("--pvm-deficit", action="store_true", help="PvM --lessons: the hour's bosses drawn by each one's deficit against the league's reference "
                    "(deficit_shares: draw_shares of kills an hour over the reference, capped at 2; a team boss at its even share), not evenly")
    ap.add_argument("--pvm-short", default="", help="PvM: share,scale: in the lessons whose leave is open, that share of episodes on kits whose supplies are scaled by scale (the short-kit drill: a leave pays)")
    ap.add_argument("--pvm-familiar", default="", help="PvM: the seat's familiar (none, yak, unicorn, titan, tortoise or bunyip: rs_rl.kernel.SUMMONS), or a draw's weights (none=0.2,yak=0.4,unicorn=0.4); unset: the kernel's own, none")
    ap.add_argument("--pvm-prayer-pay", default="", help="PvM: each style's damage blocked by the right overhead paid, melee=..,ranged=..,magic=.. (a style left out 0)")
    ap.add_argument("--pvm-kit-draw", type=float, default=0.0, help="PvM: the tank kit's share of the seat's kit draws (0: off)")
    ap.add_argument("--pvm-respawn", type=float, default=1.0, help="PvM: the world's respawn dial, a trip's boss standing again in his delay over it (2: Express and the Bench, grade.RESPAWN; 1: the table's)")
    ap.add_argument("--pvm-floor", action="store_true", help="PvM: the bosses' drops on the seat's floor (rs_kernel::floor), the inventory head's takes open")
    ap.add_argument("--pvm-taken", type=float, default=0.0, help="PvM (R41's kite lesson, #113): each step's damage taken costs this per 99 hitpoints "
                    "(0: none), so a kill without facetanking pays more")
    ap.add_argument("--pvm-one-trip", action="store_true", help="PvM: the hour's first trip alone, ended by its leave or death, as the Bench plays Graardor and Zilyana (env_reset's one_trip)")
    ap.add_argument("--pvm-pay", choices=["task", "bench"], default="task", help="PvM: the seat's pay (a death and a leave priced) or the Bench's score, a kill 1 and the share dealt of the boss (FastPvM.terms)")
    ap.add_argument("--pvm-room", type=int, default=0, help="PvM (R41's party lesson): boss_seat_hour at --pvm-bosses' one boss, each this many rows a party "
                    "in one room, every episode one trip (0: none)")
    ap.add_argument("--release", nargs="*", default=[], help="PvM --lessons: head=p ...: when a lesson opens a head the one before shut (the leave), it starts again held at p")
    ap.add_argument("--head-floor", nargs="*", default=[], help="head=floor ...: each head's entropy over the rows where it has a choice kept above its floor (nats) by a loss at --head-floor-coef")
    ap.add_argument("--head-floor-coef", type=float, default=1.0, help="with --head-floor: the weight of a head's entropy shortfall under its floor")
    ap.add_argument("--aux-fact", nargs="*", default=[], help="fact=coef ...: R17's remedy for a fact the net cannot see: a linear head on the summary the "
                    "heads read predicts the fact (r17_facts: low_hp, frozen), its loss at coef; the duels' loop (its weights stay out of checkpoints; a "
                    "--resume must name the same facts, the optimiser's state holding their group)")
    ap.add_argument("--diagnose-every", type=int, default=0, help="R17's online diagnosis every this many updates (the duels' loop): each R17 skill's "
                    "probe, edit and cause on a fixed probe set, to <run>/skills.json and the metrics row's diagnosis; 0: off")
    ap.add_argument("--amp", action="store_true", help="the forwards in bfloat16 (autocast)")
    ap.add_argument("--compile", action="store_true", help="the acting forwards and the loss through torch.compile (dense trunk; a C compiler where it runs; about a minute at the start)")
    ap.add_argument("--act-rows", type=int, default=8192, help="rows a forward at most while acting (memory: a wider tick acts in parts)")
    ap.add_argument("--train-seconds", type=float, default=0.0, help="stop once this much training clock is spent (clock_used in metrics.jsonl: an update counts at most twice the median so far); a capped comparison's arm")
    ap.add_argument("--ent-final", type=float, default=0.001, help="with --ent-decay-samples: where the entropy bonus's weight ends")
    ap.add_argument("--ent-decay-samples", type=float, default=0.0, help="the entropy bonus's weight falls from --ent to --ent-final over this many own samples (0: --ent throughout)")
    ap.add_argument("--top-adv", type=float, default=0.0, help="learn on this share of a rollout's own rows, the largest absolute advantages (0: all of them)")
    ap.add_argument("--ema", type=float, default=0.0, help="an averaged copy of the weights at this decay an optimiser step, which the checkpoints and the pool's versions then are (0: the weights themselves)")
    ap.add_argument("--sync-clock", action="store_true", help="wait for the device at each clock's end, so the split is exact (a measurement's flag)")
    ap.add_argument("--stop-samples", type=float, default=0.0, help="stop once this many own samples are spent, with a checkpoint there; --budget-samples stays the marks' scale (rs_rl.compare reads a mark as a share of a billion)")
    ap.add_argument("--pool-share", type=float, default=0.0, help="without --lessons: the share of the pairs whose fights draw a --duel-pool opponent, evenly")
    ap.add_argument("--lesson-share", type=float, default=0.5, help="--lessons: the share of the pairs that fight the lessons' opponents (the rest self-play and own versions)")
    ap.add_argument("--lesson-keep", type=float, default=0.25, help="--lessons: of --lesson-share, what the passed lessons' opponents keep")
    ap.add_argument("--lesson-plateau", type=float, default=0.0, help="--lessons: a lesson short of its bar moves on once its mean score over this many own samples gains under --lesson-gain on the same span before (0: off)")
    ap.add_argument("--lesson-gain", type=float, default=0.01, help="--lessons: with --lesson-plateau, the gain in mean score a span that keeps a lesson going")
    ap.add_argument("--lesson-budget", type=float, default=0.0, help="--lessons: a lesson short of its bar moves on after this many own samples in it (0: no limit)")
    ap.add_argument("--duel-drill", default="", help="R22: every duel from a drill's start, k=v,... of hp=a:b and prayer=a:b (each side's share it starts with; 0 full), no_food=1 (the second side's), hit_scale=s (the second side's hits)")
    ap.add_argument("--tank", action="store_true", help="R30 (d): duel_macro's attack 4 open, the tank (the build's defensive set on, no attack)")
    ap.add_argument("--stack", action="store_true", help="R30 (d): duel_macro's attack 5 (the ranged set's special: kit nh_dbow's dark bow) and melee 6 (the granite maul's special twice in one tick) open")
    ap.add_argument("--free-share", type=float, default=0.0, help="R34: this share of the duels' fights (drawn a fight at a time) without forced "
                    "engagement, as at the Duel Arena: the attack head's none open on a due tick for both sides (0: every fight engaged)")
    ap.add_argument("--cw-home", type=float, default=0.0, help="Castle Wars: a step whose seat carries the enemy's standard and walks home (walk 11 or 12, "
                    "the kernel's info 10) pays this (a carrier walking at random never got it home in a drill's clock, so no capture was ever learnt)")
    ap.add_argument("--cw-go", type=float, default=0.0, help="Castle Wars: a step whose runner carries nothing and walks for the enemy's standard (walk 11 with "
                    "no attack, not yet by it: the kernel's info 13) pays this (the match's runners never went for it after the carrying drills)")
    ap.add_argument("--sc-own", type=float, default=0.0, help="Stealing Creation: a seat's own points since its last step, in thousands, pay this "
                    "times over (Fast.sc_own_points) beside the team's lead")
    ap.add_argument("--sc-clay", type=float, default=0.0, help="Stealing Creation: pay this for each clay a seat gathers into its pack "
                    "(Fast.sc_clay_gathered) beside the team's lead")
    ap.add_argument("--cw-take", type=float, default=0.0, help="Castle Wars: a standard taken off the enemy's stand (the kernel's info 7) pays this: "
                    "the Bench's tiebreak after captures, which a match where both standards are out never reaches")
    ap.add_argument("--arms", action="store_true", help="duel_macro's melee 7-29 (every other special), mage 3-15 (the other Ancient and the standard book's spells) and attack 5 open; --gear opens them too")
    ap.add_argument("--gear", default="", choices=["", "wide", "held", "bots"], help="how each side with no kit is drawn: wide (the table's kits, the bots' dresses, kits with pieces swapped), held (loadouts with the held-out pieces), bots (a Duel Arena bot's dress); default the table's four")
    ap.add_argument("--duel-kit", default="", help="a lesson's fixed kit on every side the kernel does not play: duel_mixed's four or R25's, or several by comma, a pair's in turn (default: drawn)")
    ap.add_argument("--low-uneaten", type=float, default=0.0, help="R22: a low tick (35%% hitpoints or under) whose food or karambwan is open and not chosen costs this times the open ones' share left")
    ap.add_argument("--prayer-reward-from", default="", help="R21: --prayer-reward pays only from this lesson on (a --lessons name, fog's match), 0 in the lessons before it")
    ap.add_argument("--food-waste", type=float, default=0.0, help="R22: an eat costs this for each 20 of its heal past the hitpoints missing")
    ap.add_argument("--brew-idle", type=float, default=0.0, help="R22: a brew sip with the attack ready and no attack chosen costs this (brew, then swing)")
    ap.add_argument("--survival-lessons", action="store_true", help="--lessons: R22's survival lessons (SURVIVAL_LESSONS: eat, then brew, each from its drill against the maxed main) before the duel lessons")
    ap.add_argument("--skill-window", type=int, default=10, help="--survival-lessons: the updates whose summed counts a survival lesson's bars are read over")
    ap.add_argument("--frozen-reach", type=float, default=0.0, help="R24: a tick with the target frozen pays this when under it or out of a frozen meleer's reach")
    ap.add_argument("--frozen-under", type=float, default=0.0, help="R24 re-scoped: a tick under a frozen meleer pays this, only in a melee-only kit (fast.under_terms; metrics.jsonl under)")
    ap.add_argument("--ice-waste", type=float, default=0.0, help="R24: an ice barrage at a frozen or immune target costs this (fast.ice_wasted; metrics.jsonl ice, counted whenever a freeze term is on)")
    ap.add_argument("--bot", default="", help="Castle Wars, Stealing Creation, Fist of Guthix: a bot of the Bench's interface for --bot-play and --bot-teach (a panel bot, league/bench/<task>/tests/panel/<name>.py, or a spec as --bot-opp's)")
    ap.add_argument("--bot-play", type=float, default=0.0, help="the share of games whose other side --bot plays (a fixed opponent beside the lessons' own)")
    ap.add_argument("--bot-opp", nargs="*", default=[], help="opponent bots beside --bot (each a spec: path.py[:Class][?knob=value&...], "
                    "rs_rl.fast.bot_class), the loop's exploiters (rs_rl.cwbots, scbots, clbots, fogbots), each a Frozen side")
    ap.add_argument("--bot-opp-play", type=float, default=0.0, help="the share of games whose other side --bot-opp plays, split evenly among them")
    ap.add_argument("--bot-teach", type=float, default=0.0, help="the share of games (the first ones) whose learner seats --bot labels each tick, for rs_rl.mix's kick TASK=bot")
    ap.add_argument("--teams", default="", help="each game's sides in the teams the Bench's task of this name brings to its brackets (side_pool), a bracket drawn a game; "
                    "a boss's fights at its dials too (grade.SEAT_ARGS)")
    ap.add_argument("--stagger", type=int, default=0, help="Castle Wars, Stealing Creation: the first games begun at ages spread over this many ticks (their clock: 2,000), "
                    "played there by --bot (else the first --bot-opp), so an update's rows span the whole game (0: every game starts at once)")
    ap.add_argument("--stagger-bot", default="", help="--stagger: the bot that plays them there (a spec as --bot-opp's) in place of --bot: a quick one, where the teacher takes long over a tick")
    ap.add_argument("--sc-scripted", type=float, default=0.0, help="the share of Stealing Creation games whose red team the kernel plays itself as the live world's bots "
                    "(ScBrains: roles, styles and levels drawn each game; the learner's team blue); 0 none")
    ap.add_argument("--scripted-role", default="", choices=["", "main", "pure", "tank", "ranger", "mage"], help="R24: the kernel's scripted sides in this role (competence drawn)")
    ap.add_argument("--prayer-cost", type=float, default=0.0, help="R23: each prayer point spent costs this (PvM: the boost off between swings, a lazy flick)")
    ap.add_argument("--prayer-waste", type=float, default=0.0, help="R23: each prayer point on a prayer doing nothing costs this (PvM: prayer_waste; with --survival-stats the points are counted, metrics.jsonl prayer_wasted)")
    ap.add_argument("--boost-waste", type=float, default=0.0, help="R23's lazy flick: each boost point with no swing of its own within the row's reaction delay (+ --boost-window) costs this; overheads never (fast.boost_waste; metrics.jsonl boost_spent, boost_wasted)")
    ap.add_argument("--boost-window", type=int, default=0, help="R23: ticks past the row's reaction delay that --boost-waste's window adds")
    ap.add_argument("--waste-window", type=float, default=2.0, help="R23: --prayer-waste's window in ticks (a swing of its own for the boost, a source's for an overhead)")
    ap.add_argument("--survival-stats", action="store_true", help="the survival counts in metrics.jsonl with every R22 term at 0 (a control arm's reading)")
    ap.add_argument("--venge", action="store_true", help="R31: duel_macro's venge head open (Vengeance on the Lunar kits: --duel-kit); metrics.jsonl venge: casts, the share hidden "
                    "under its own special, the opponent's specials at it and the share that met its Vengeance on")
    ap.add_argument("--venge-before", type=float, default=0.0, help="R31's vengeance lesson: each opponent special that goes out at the learner while its Vengeance is on pays this")
    ap.add_argument("--venge-hidden", type=float, default=0.0, help="R31's vengeance lesson: each Vengeance cast its own special hides (cast on the special's tick) pays this")
    ap.add_argument("--clicks", default="", help="R33: a human click budget a tick, lo,hi drawn per fight and side (or one number for every side): a switch's "
                    "clicks past it carry to the next ticks; the row's clicks entry says the budget and the clicks carried. Default: none")
    return ap


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s")
    torch.backends.mkldnn.enabled = False  # as rs_rl.unified's main
    torch.distributions.Distribution.set_default_validate_args(False)
    args = parser().parse_args()
    (FastZuk if args.zuk_kernel else FastCaves if args.caves_kernel else FastPvM if args.boss_kernel else Fast)(args).train()


if __name__ == "__main__":
    main()
