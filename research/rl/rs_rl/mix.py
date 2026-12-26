"""One combat policy for every fight on the fast path (R39): rs_rl.fast's per-task loops under one
network, each batch drawn from several kernel tasks at once, kickstarted from each task's specialist.

Each task is the single-task run's own trainer (Fast for the duels and the PvP minigames, FastPvM for the seat's
hours, FastCaves for the whole Fight Cave) on its own args: its env, rewards, terms, lessons, self-play pool, reaction
model, rollout length and gamma, as its single-task line has them (TASKS' flags, then --task-flags'). What they share:
one union over every kernel task (UNION: a checkpoint's space covers them all, whichever tasks a run mixes), one net and
one optimiser. Each update every entered task rolls out on its own rows; PPO then steps on minibatches that hold every
task's rows in proportion to its rollout, each task's loss (its advantages normalised over its own rows, its entropy
floors) over its own rows of one pass of the net (fused) and summed by its rows' share. A source's absent heads are
closed by its masks (rs_rl.fast.Wire), so a task never draws or learns a head it lacks.

Rollout workers (--mix-workers N): the tasks split among N processes by rows, each with its tasks' trainers and
a copy of the net, their rollouts in parallel; their buffers go to the learner on the device and each rollout waits for
the learn's weights, as the single process does. With --mix-overlap the next update's rollouts run while it learns, with
the weights of the update before (one update behind, as an actor-learner split is: faster, but it learns otherwise).

The mix (--mix TASK=WEIGHT): each task's share of an update's rows (--mix-rows), as agents of its kernel (rounded to
whole games); --mix-enter TASK=SAMPLES holds a task out until the run's own samples reach that many (the 11-29
curriculum order: survive and the duels first, then the seat's prayer, Jad and the cave, the wilderness, then Bounty
Hunter and the teams). Every task's stats are logged on their own under `tasks` in metrics.jsonl.

Kickstarting (--kick TASK=CHECKPOINT; Schmitt et al. 2018, as rs_rl.unified's distillation): on every row of that task
the specialist (an entity checkpoint, widened by name into the union) draws --teacher-samples actions, and the loss adds
--distill x their negative log likelihood under the student, held for --distill-hold updates from the task's entry and
falling to --distill-floor by --distill-updates (0: pure PPO after), each task's own where --kick-hold and
--kick-updates name it, or to its own --kick-floor: R39 v2 holds the
specialist under a task the student drifted from once it faded (the cave's supplies, the duel's scores). A
task with no specialist trains on PPO alone. --distill-only drops PPO's policy terms: the student's own states labelled by
each task's teacher, a distillation (student-run states, as DAgger's) with the critic learning beside it. `--kick castlewars=plan` (a scripted heuristic as a teacher, annealed
to 0, disclosed) holds the go-and-take plan under Castle Wars' runner seats instead (cw_plan): their walk for the enemy
standard and the standard taken, no attack with no enemy beside them; the plan's heads alone carry its loss. --mix-stage starts a fresh run's task at a lesson of its course (a run from
--init whose weights are past the early ones; a drill a mix cannot pass, as fog's and Castle Wars' first, skipped).

Checkpoints carry the union's tasks (`union`), which rs_rl.unified.EntityPolicy reads, so the leagues, the evals and
fight() play a one-model checkpoint on any one task's space.

Run with the train group: uv run --group train python -m rs_rl.mix --mix duel=0.3 pvm=0.2 ... --kick duel=<ckpt> ... --out <dir>
"""
from __future__ import annotations

import argparse
import copy
import faulthandler
import functools
import json
import logging
import math
import pathlib
import queue
import shlex
import signal
import time
import traceback

import numpy as np
import torch
import torch.multiprocessing as mp
from torch.nn import functional as F

from .ego import EgoNet
from .entity import SIZES, WALKS, Entity, actors_of, pad, staying
from .env import for_task, load_contract
from .fast import Fast, FastCaves, FastJad, FastKernelTeam, FastPvM, FastTeam, FastZuk, Wire, gae, policy, survival_row, value
from .fast import parser as fast_parser
from .kernel import CW_OBS
from .moe import build
from .nets import VMAX, hl_gauss
from .unified import BOSS_TASK, DUEL_TASK, NAMES, grown, save_whole, schedule, spaces

log = logging.getLogger("rs_rl.mix")

# Every kernel task one model plays (the union's spaces: a one-model checkpoint maps into any of them)
UNION = ("duel_macro_mixed", "boss_seat_hour", "caves", "wild", "bounty", "fog", "pit", "castlewars", "stealingcreation", "boss_kalphiteking", "zuk", "clanwars")
# Each mix task: its trainer, its kernel's flag and its single-task line's flags (the specialists' manifests: the duels
# r33-long-s1's, the seat pvm-walk-2-s1's, the cave caves-fast-5-s3's, the wilderness r35-wild-drills', Bounty Hunter
# r21-bounty-s1's, Fist of Guthix r21-fog-bandage-s1's, the Fight Pit r21-pit-s1's, Castle Wars r21-cw-roles-arm's,
# Stealing Creation r21-sc-s1's). The self-play pool, attack speed and the net are the run's (common) flags.
# the drawn accounts, in this tree wherever it lies (the trainers' containers see it as /rl)
DRAW = shlex.quote("@" + str(pathlib.Path(__file__).resolve().parents[1] / "league" / "accounts" / "draw.json"))
TASKS: dict[str, tuple[type, str, str]] = {
    "duel": (Fast, "duel_kernel", "--lessons --survival-lessons --survival-stats --lesson-window 4000 --lesson-floor 0.75 --lesson-weights "
             "--lesson-plateau 5000000 --lesson-budget 20000000 --low-uneaten 0.03 --food-waste 0.1 --brew-idle 0.01 --clicks 3,8"),
    "pvm": (FastPvM, "boss_kernel", f"--lessons --pvm-deficit --boss-account {DRAW} --boss-attack-speed 2 --steps 32"),
    "caves": (FastCaves, "caves_kernel", "--lessons --caves-order forward --boss-prayer 0.1 --gamma 0.999 --boss-timeout-loss 1 --head-floor overhead=0.3 "
              "--steps 128 --caves-wave-deadline 500 --caves-prayer-cap 1"),
    # R39 v2: the cave's last waves and Jad as rows of their own (the whole run reaches Jad once in ~65
    # updates of a row), from a start drawn over waves 55-63 in the full kit, the cave's pay and terms
    "jad": (FastCaves, "caves_kernel", "--caves-wave 55-63 --boss-prayer 0.1 --gamma 0.999 --boss-timeout-loss 1 --head-floor overhead=0.3 "
            "--steps 128 --caves-wave-deadline 500 --caves-prayer-cap 1"),
    # the cave's late waves at 2009's dials, as the Normal world plays them
    "jad2009": (FastCaves, "caves_kernel", "--caves-wave 31-63 --boss-attack-speed 1 --bolt-effects 1 --boss-prayer 0.1 --gamma 0.999 "
                "--boss-timeout-loss 1 --head-floor overhead=0.3 --steps 128 --caves-wave-deadline 500 --caves-prayer-cap 1"),
    "wild": (Fast, "duel_kernel", "--duel-task wild --lessons --lesson-budget 75000000"),
    "bounty": (Fast, "duel_kernel", "--duel-task bounty"),
    "fog": (Fast, "duel_kernel", "--duel-task fog --lessons --lesson-budget 100000000 --low-uneaten 0.03"),
    "pit": (Fast, "duel_kernel", "--duel-task pit --pit-seats 4"),
    "castlewars": (Fast, "duel_kernel", "--duel-task castlewars --cw-seats 5,10 --cw-roles --lessons --lesson-budget 60000000"),
    "stealingcreation": (Fast, "duel_kernel", "--duel-task stealingcreation --sc-team 10"),
    # Clan Wars' knock-out wars as the Bench plays them (20 a side, the winners +1, the losers -1)
    "clanwars": (Fast, "duel_kernel", "--duel-task clanwars --cl-seats 40"),
    # R39 v3 (the specialist experiments folded in as tasks): R41's kite lesson (Graardor's and Zilyana's
    # hours, the seat's tile head open, each hitpoint taken priced), R41's party (Corp, five rows one room, the hour's one
    # trip), the wide gear draw (gear-wide) and duels without forced engagement (r34-free), each its line's flags
    "kite": (FastPvM, "boss_kernel", f"--boss-task boss_seat_hour --no-trip --pvm-bosses graardor,zilyana --boss-account {DRAW} "
             "--boss-attack-speed 2 --tiles --pvm-taken 0.5 --steps 32"),
    "corp": (FastPvM, "boss_kernel", "--pvm-room 5 --pvm-bosses corp --boss-attack-speed 2 --steps 32"),
    # Zilyana's hours in her kit (the one model had stopped attacking her: v2-s2 chose no attack on every step of
    # her room, the PvM specialist 0.91 kills an hour there), a task of its own so her specialist is held on her rows alone
    "zilyana": (FastPvM, "boss_kernel", "--boss-task boss_seat_hour --no-trip --pvm-bosses zilyana --boss-attack-speed 2 --steps 32"),
    "gear": (Fast, "duel_kernel", "--gear wide --low-uneaten 0.03 --food-waste 0.1 --brew-idle 0.01 --clicks 3,8"),
    "free": (Fast, "duel_kernel", "--free-share 0.5 --low-uneaten 0.03 --food-waste 0.1 --brew-idle 0.01 --clicks 3,8"),
    # the table's kits outside the four mixed builds, where the champion loses nearly every duel to the Bench's fighter
    # (rs_rl.duelbots.KITS); a run gives it its opponent (--task-flags 'kits=--bot-opp rs_rl/duelbots.py:Raid --bot-opp-play 0.3')
    "kits": (Fast, "duel_kernel", "--duel-kit void,zerker_bis,zerker_mid,zerker_budget,med_budget,runepure_bis --low-uneaten 0.03 --food-waste 0.1 "
             "--brew-idle 0.01 --clicks 3,8"),
    # R42: the team fights, boss_team on engine worlds (rs_rl.fast.FastTeam; no kernel copy), r42-team's line: teams
    # of four, no trip, attack speed 2; their worlds and seats (--boss-urls, --boss-agents) are the run's --task-flags, and
    # a task's agents are its worlds' seats, not its share of --mix-rows (the share weighs nothing but the worker split)
    "king": (FastTeam, "", "--boss-task boss_kalphiteking --no-trip --boss-room 4 --boss-attack-speed 2 --steps 128"),
    "six": (FastTeam, "", "--boss-task boss_six --no-trip --boss-room 4 --boss-attack-speed 2 --steps 128"),
    # the same fights in the kernel as the Bench plays them (rs_rl.fast.FastKernelTeam): teams of four, a fallen seat
    # walking back in, their agents their share of --mix-rows in whole teams
    "kk": (FastKernelTeam, "boss_kernel", "--boss-task boss_kalphiteking --no-trip --boss-room 4 --boss-attack-speed 2 --steps 128"),
    "rots": (FastKernelTeam, "boss_kernel", "--boss-task boss_six --no-trip --boss-room 4 --boss-attack-speed 2 --steps 128"),
    # C7: TzKal-Zuk in the kernel (rs_rl.fast.FastZuk, pvm_inferno's zuk), the cave's long-fight terms (gamma,
    # a timeout a loss, the overhead's entropy floor); no specialist exists, so it trains on PPO alone
    "zuk": (FastZuk, "zuk_kernel", "--gamma 0.999 --boss-timeout-loss 1 --head-floor overhead=0.3 --steps 128"),
    # the Bench's zuk: the whole Inferno from wave 1, each episode begun at a wave drawn from 1 to 69 so the late waves
    # are met, paid the Bench's score as it accrues
    "inferno": (FastZuk, "zuk_kernel", "--zuk-run inferno --zuk-waves 1-69 --zuk-pay bench --zuk-death 0.1 --gamma 0.999 --head-floor overhead=0.3 --steps 128"),
    # the Bench's jad: Jad alone in the ranged kit (rs_rl.fast.FastJad), the fight's pay and its time cost; the cave's
    # long-fight terms
    "jadsolo": (FastJad, "zuk_kernel", "--gamma 0.999 --boss-timeout-loss 1 --head-floor overhead=0.3 --steps 128"),
}


PLAN = "plan"  # --kick castlewars=plan: the scripted go-and-take plan on the runner seats (cw_plan)
BOT = "bot"  # --kick TASK=bot: the panel bot's choices on the learner's own seats (the task's --bot and --bot-teach: rs_rl.fast.Bots)
CW_AT = sum(n for _, n in CW_OBS[:[e for e, _ in CW_OBS].index("castlewars")])  # the castlewars entry's place in its rows


@functools.cache
def cw_columns() -> list[str]:
    return next(e["columns"] for e in for_task(load_contract(), "castlewars")["observation"] if e["name"] == "castlewars")


def cw_plan(raw: torch.Tensor, m: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
    """The go-and-take plan (rs_rl.policies' castlewars_policy) on Castle Wars' runner seats (every seat in a game without
    roles) with no enemy beside them, as a
    kickstart's draws: of these rows ([raw] the kernel's, [m] the union masks) the ones it teaches, its union actions there
    (no attack, no step, the walk for the enemy standard (union goto 3: walk 11; home when carrying it), the standard taken
    when that act is open) and the masks its loss reads them under: the real masks on those heads, every other head shut
    to its option 0, so only the plan's heads carry the loss."""
    cols = cw_columns()
    cw = raw[:, CW_AT:CW_AT + len(cols)]
    focus, distance = ([i for i, c in enumerate(cols) if c[:1] == "p" and c.split("_", 1)[0][1:].isdigit() and c.endswith(f"_{x}")] for x in ("focus", "distance"))
    near = ((cw[:, focus] > 0.5) & (cw[:, distance] * 32 <= 2)).any(1)
    ms = list(m.split(SIZES, -1))
    goto, errand, attack, step = (NAMES.index(h) for h in ("goto", "errand", "attack", "step"))
    roles = cw[:, [cols.index(c) for c in cols if c.startswith("role_")]]
    runner = (cw[:, cols.index("role_runner")] > 0.5) | (roles <= 0.5).all(1)  # a game without roles (the Bench's): every seat runs
    rows = torch.nonzero(runner & ~near & (ms[goto][:, 3] > 0)).squeeze(-1)
    take = ms[errand][rows, 1] > 0
    drawn = torch.zeros(len(rows), len(NAMES), dtype=torch.long, device=m.device)
    drawn[:, goto], drawn[:, errand] = 3, take.long()
    km = []
    for h, x in enumerate(ms):
        shut = torch.zeros_like(x[rows])
        shut[:, 0] = 1
        km.append(x[rows] if h in (attack, step, goto) else torch.where(take[:, None], x[rows], shut) if h == errand else shut)
    return rows, drawn, torch.cat(km, -1)


def bot_labels(heads, m: torch.Tensor, d: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
    """A panel bot's choices [d] (union actions) as a kick's draws under the rows' union masks [m]: head by head, a choice
    the masks or the heads' rules on the earlier choices (moe.Heads.allowed) shut is replaced by the first option open,
    and that head's mask is the option alone, so it teaches nothing; the rest are the bot's under the row's masks."""
    d, out, n = d.clone(), [], len(d)
    for h, o in enumerate(m.split(SIZES, -1)):
        ok = o != 0
        if heads.by_head[h]:
            ok = ok & heads.allowed(h, [d[:, k] for k in range(h)], n, d.device)
        ok[:, 0] |= ~ok.any(-1)
        bad = ~ok.gather(1, d[:, [h]]).squeeze(1)
        d[:, h] = torch.where(bad, ok.float().argmax(-1), d[:, h])
        out.append(torch.where(bad[:, None], F.one_hot(d[:, h], o.shape[1]).to(o.dtype), o))
    return d, torch.cat(out, -1)


def pairs(items: list[str], what: str) -> dict[str, str]:
    """KEY=VALUE items by key, each key a mix task."""
    out = dict(kv.split("=", 1) for kv in items)
    if bad := set(out) - set(TASKS):
        raise ValueError(f"{what} names no task {sorted(bad)} (tasks: {', '.join(TASKS)})")
    return out


def unit(task: str, a) -> int:
    """A task's agents come in whole games: a duel's pair, a pit round, every Castle Wars size's game, a Stealing Creation
    game, a party's room."""
    if TASKS[task][0] is FastPvM:
        return max(1, a.pvm_room)
    if TASKS[task][0] is FastKernelTeam:
        return a.boss_room
    if task == "pit":
        return a.pit_seats
    if task == "castlewars":
        sizes = [2 * int(x) for x in str(a.cw_seats).split(",")]
        return len(sizes) * math.lcm(*sizes)
    if task == "stealingcreation":
        return 2 * a.sc_team
    if task == "clanwars":
        return a.cl_seats
    return 1 if task in ("caves", "jad", "jad2009", "zuk", "inferno", "jadsolo") else 2


def agents(rows: float, steps: int, k: int) -> int:
    """The agents that make about [rows] rows an update at [steps] a rollout, in whole units of [k], at least one."""
    return max(k, round(rows / steps / k) * k)


def task_args(a, task: str, share: float):
    """A task's own args: the run's, its single-task line's flags (TASKS), then --task-flags', with its kernel, agents
    for its share of --mix-rows, its folder and the union."""
    cls, kernel, flags = TASKS[task]
    ns = fast_parser().parse_args(shlex.split(flags) + shlex.split(pairs(a.task_flags, "--task-flags").get(task, "")), namespace=copy.deepcopy(a))
    ns.duel_kernel = ns.boss_kernel = ns.caves_kernel = ns.zuk_kernel = 0
    ns.out, ns.union = str(pathlib.Path(a.out) / "tasks" / task), UNION
    if cls is FastTeam:  # its worlds' seats
        return ns
    setattr(ns, kernel, a.mix_threads)
    n = agents(a.mix_rows * share, ns.steps, unit(task, ns))
    if cls is Fast:
        ns.duel_agents = n
    else:
        ns.boss_agents = n
    return ns


def fused(net: EgoNet, x: torch.Tensor, m: torch.Tensor, priv: torch.Tensor, acts: torch.Tensor, logp_old: torch.Tensor, adv: torch.Tensor,
          ret: torch.Tensor, seg: torch.Tensor, coef: torch.Tensor, clip: torch.Tensor, vf: torch.Tensor, floors: torch.Tensor, floor_coef: torch.Tensor,
          krow: torch.Tensor | None = None, drawn: torch.Tensor | None = None, kseg: torch.Tensor | None = None,
          w: torch.Tensor | None = None, kmask: torch.Tensor | None = None, kinds: torch.Tensor | None = None) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]:
    """Every task's loss on one minibatch in one pass of the net (rs_rl.fast.Fast.losses a task, each over its own rows
    [seg], with its entropy weight [coef], clip, value weight, head floors and their weight; the kickstart's draws [drawn]
    at rows [krow] of tasks [kseg] read by the heads off the same pass at weight [w], under masks [kmask]; each row's [kinds], moe.Heads'), summed by each task's share of the
    rows: the loss, each task's (pi, v, ent, kl, aux), its heads' entropy where they have a choice, and its draws' negative
    log likelihood. Every actor slot is run: a slot a task's source lacks has no entity in its rows and a target its masks
    never open, so it adds nothing to the attention or the heads (Wire's check), and the rows come out as its wire's own."""
    T = len(coef)
    parts = net.inputs(x)
    s, keys = net.torso(parts)
    out = net.critic_out(s, parts, priv)
    _, lp, ents = net.heads(s, keys, m, acts, kinds=kinds)
    v = -(hl_gauss(ret * (VMAX / net.span), net.centers) * out.float().log_softmax(-1)).sum(-1) if net.hl else 0.5 * (out.squeeze(-1).float() - ret).pow(2)
    ratio = (lp - logp_old).exp()
    c = clip[seg]
    pi = -torch.min(ratio * adv, torch.minimum(torch.maximum(ratio, 1 - c), 1 + c) * adv)
    ents = ents.float()
    opens = torch.stack([o.sum(-1) >= 2 for o in m.split(SIZES, -1)], -1)
    if kinds is not None:  # a staying act's walk has no choice
        opens[:, list(WALKS)] &= ~staying(net.heads.stays, net.heads.stay_attacks, kinds, acts)[:, None]
    opens = opens.float()

    def by(r: torch.Tensor, at: torch.Tensor = seg) -> torch.Tensor:  # a sum a task, by a one-hot mask: Inductor's index_add_ into
        # a task dimension of 1 emits an atomic add Triton refuses ("Expected pointer argument to have shape [8, 1]")
        hot = (at[:, None] == torch.arange(T, device=at.device)).to(r.dtype)
        return (hot.view(*hot.shape, *[1] * (r.dim() - 1)) * r.unsqueeze(1)).sum(0)
    n = by(torch.ones_like(pi))
    mean = by(torch.stack([pi, v, ents.sum(-1), logp_old - lp], -1)) / n.clamp(min=1)[:, None]
    open_ent = by(ents * opens) / by(opens).clamp(min=1)
    part = mean[:, 0] + vf * mean[:, 1] - coef * mean[:, 2] + floor_coef * torch.relu(floors - open_ent).sum(-1)
    nll = torch.zeros_like(coef)
    if krow is not None:
        _, lpd, _ = net.heads(s.index_select(0, krow), keys.index_select(0, krow), m.index_select(0, krow) if kmask is None else kmask, drawn,
                              kinds=None if kinds is None else kinds.index_select(0, krow))
        nll = by(-lpd, kseg) / by(torch.ones_like(lpd), kseg).clamp(min=1)
        part = part + w * nll
    stats = torch.cat([mean, torch.zeros_like(n)[:, None]], 1)  # (pi, v, ent, kl) and the token network's aux: none here
    return (part * n).sum() / n.sum(), stats.detach(), open_ent.detach(), nll.detach()


class Part:
    """A task's rollout as the learner reads it: its own rows (tt, rr), their advantages (normalised over them), returns,
    old log probabilities and inputs (rs_rl.fast.Fast.batch off its buffers and wire), its entropy weight and floors."""
    batch = Fast.batch

    def __init__(self, wire, roll: dict, own: np.ndarray, coef: float, floors: list[float] | None, args):
        dev = roll["raw"].device
        self.wire, self.roll, self.args = wire, roll, args
        self.tt, self.rr = (torch.from_numpy(k).to(dev) for k in np.nonzero(own))
        self.adv, self.ret, self.logp = roll["adv"][self.tt, self.rr], roll["ret"][self.tt, self.rr], roll["logp"][self.tt, self.rr]
        self.coef, self.floors = coef, floors


class Held:
    """A net or an optimiser as a save reads it, its state already off the device."""

    def __init__(self, state: dict, config: dict | None = None):
        self.state, self.config = state, config

    def state_dict(self) -> dict:
        return self.state


class Player:
    """Some of the mix's tasks played on one net: their trainers (kernels, lessons, self-play pools), each update's
    rollout and its advantages (with the weights that played it, as Fast.learn's first half), the tasks' reports (their
    lessons moved on here, as a single-task run does after its update) and their saves. The learner's own net (no
    --mix-workers) or a worker process's copy of it, loaded from the learner's weights each update."""

    def __init__(self, args, tasks: list[str], weights: dict[str, float], index: dict[str, int], swap: bool):
        total = sum(weights.values())
        self.args, self.index, self.swap = args, index, swap
        self.subs: dict[str, Fast] = {}
        for task in tasks:  # the first one's net and optimiser are the player's
            self.subs[task] = TASKS[task][0](task_args(args, task, weights[task] / total))
            log.info("%s: %d agents x %d steps", task, self.subs[task].args.boss_agents if isinstance(self.subs[task], FastPvM) else self.subs[task].n, self.subs[task].args.steps)
        first = next(iter(self.subs.values()))
        self.net, self.opt, self.dev, self.ent = first.net, first.opt, first.dev, first.ent
        self.params = [q for q in self.net.parameters() if q.requires_grad]
        for sub in self.subs.values():
            sub.net, sub.opt, sub.params = self.net, self.opt, self.params
            if sub.start != first.start:
                raise ValueError(f"the tasks' saved states are of different updates ({sub.start}, {first.start}): resume from one save")
        self.start = first.start
        if not self.start:  # a fresh run's tasks start at --mix-stage's lessons (a resumed one keeps its own)
            for task, name in pairs(args.mix_stage, "--mix-stage").items():
                sub = self.subs.get(task)
                names = [les["name"] for les in (sub.lessons if isinstance(sub, FastPvM) else sub.course())] if sub and sub.args.lessons else []
                if sub and name not in names:
                    raise ValueError(f"--mix-stage: {task} has no lesson {name} (its lessons: {names})")
                if sub:
                    sub.stage = names.index(name)
        self.spare: dict[str, dict] = {}  # with swap: each task's other buffers (the ones the learner read the update before)
        self.snaps: list[tuple[str, int]] = []  # own-version snapshots waiting for their update's weights
        for task in self.subs:
            self.begin(task, args.seed + self.start + 1000 * index[task])

    def begin(self, task: str, seed: int) -> None:
        """A task's first fights, as its single-task run starts them."""
        sub = self.subs[task]
        sub.manifest(sub.course() if isinstance(sub, Fast) and not isinstance(sub, FastPvM) else sub.lessons)
        if isinstance(sub, FastPvM) or sub.args.lessons or sub.frozen:
            sub.arrange(seed)
        else:
            sub.g.reset(seed)
            sub.begin()
        if sub.args.stagger:  # at the first update's attack speed: a change of it starts every game over
            self.pace(sub, self.start + 1)
            sub.stagger()

    def pace(self, sub: Fast, update: int) -> None:
        """The duels' attack speed in [update], as Fast.train sets it: a change starts the fights over."""
        if isinstance(sub, FastPvM):
            return
        speed = sub.g.speed
        sub.g.at_speed(update, self.args.seed + update)
        if sub.g.speed != speed:
            for p in range(sub.n // 2) if sub.draw_p else []:
                sub.assign(p)
            sub.begin()

    def samples(self) -> dict[str, dict]:
        return {t: dict(sub.samples) for t, sub in self.subs.items()}

    def load(self, weights: dict | None, version: int, held: dict | None, save: int | None) -> None:
        """The learner's weights after update [version] (a worker's copy; none for the learner's own net), the own-version
        snapshots of updates up to it, and with [save] every task's state. [held]: the learner's net and optimiser off the
        device, copied once for every worker. The snapshots and saves of every task write that one copy: a copy a task,
        each worker's at once, hangs in the GB10's driver."""
        if weights is not None:
            self.net.load_state_dict(weights)
        if held is not None:
            self.opt.load_state_dict(held["opt"])
        snaps = [s for s in self.snaps if s[1] <= version]
        self.snaps = [s for s in self.snaps if s[1] > version]
        if not snaps and save is None:
            return
        held = held or tensors(host({"net": self.net.state_dict(), "opt": self.opt.state_dict()}))
        net, opt = Held(held["net"], self.net.config), Held(held["opt"])
        for task, update in snaps:
            self.subs[task].g.snapshot(update, net)
        for sub in self.subs.values() if save is not None else ():
            sub.net, sub.opt = net, opt
            sub.save(save)
            sub.net, sub.opt = self.net, self.opt

    def rollout(self, update: int, live: list[str]) -> dict[str, dict]:
        """Each live task's rollout (as Fast.train steps it), its advantages, and its report: its buffers, own rows,
        entropy weight, floors, samples and metrics (the learner's statistics go in beside them)."""
        for t in live:
            sub = self.subs[t]
            sub.clock = {}
            self.pace(sub, update)
            for k in range(sub.args.steps):
                sub.tick(k)
        out = {}
        for t in live:
            sub = self.subs[t]
            coef, floors = self.prepare(sub)
            own = int(sub.own.sum())
            roll, mine = sub.roll, sub.own.copy()
            sub.samples[sub.g.name] += own
            if not isinstance(sub, FastPvM) and sub.g.vpool is not None and update % sub.args.snapshot_every == 0:
                self.snaps.append((t, update))
            if not isinstance(sub, FastPvM):
                del sub.g.results[:-4000]
            else:
                del sub.g.results[:-20000]
            row = self.report(sub, update) | {"clock": {k: round(v, 2) for k, v in sub.clock.items()}}
            if self.swap and sub.roll is roll:  # the next rollout into the buffers the learner read the update before
                spare = self.spare.get(t)
                same = spare is not None and all(spare[k].shape == v.shape for k, v in roll.items())
                sub.roll = spare if same else {k: torch.zeros_like(v) for k, v in roll.items()}
            self.spare[t] = roll
            out[t] = {"space": sub.g.src.name, "roll": roll, "own": mine, "coef": coef, "floors": floors, "count": own,
                      "samples": dict(sub.samples), "report": row}
        if self.swap and self.dev.type == "cuda":
            torch.cuda.synchronize()  # the buffers written before the learner reads them
        return out

    def prepare(self, sub: Fast) -> tuple[float, list[float] | None]:
        """rs_rl.fast.Fast.learn's first half on a task's rollout, with the weights that played it: the value of the
        rows it stopped at, its advantages (normalised over its own rows) and returns into its buffers (`adv`, `ret`);
        its entropy weight and head floors."""
        a, g, r, dev = sub.args, sub.g, sub.roll, self.dev
        rew = g.rnorm(sub.rew, sub.term | sub.trunc) if g.rnorm is not None else sub.rew
        with torch.no_grad(), torch.autocast(dev.type, dtype=torch.bfloat16, enabled=a.amp):
            last = torch.zeros(sub.n, device=dev)
            raw, d = sub.rows.to(dev), sub.up(sub.d)
            for rows in sub.up(np.flatnonzero((sub.seat == 0) | sub.prev_done)).split(a.act_rows):
                x = sub.wire.flat(raw[rows], d[rows], sub.react.held(d)[rows], sub.react.uni[rows])
                last[rows] = value(self.net, sub.wire, x, sub.wire.privileged(raw[rows])).float()
        adv = gae(sub.up(rew), r["val"], last, sub.up(sub.term), sub.up(sub.trunc), a.gamma, a.lam)
        tt, rr = (sub.up(k) for k in np.nonzero(sub.own))
        own = adv[tt, rr]
        for k in ("adv", "ret"):
            if k not in r:
                r[k] = torch.zeros_like(r["val"])
        r["ret"][tt, rr] = own + r["val"][tt, rr]
        r["adv"][tt, rr] = (own - own.mean()) / (own.std() + 1e-8)
        floor = dict(kv.split("=") for kv in a.head_floor)
        return sub.ent_coef(), [float(floor.get(h, 0.0)) for h in NAMES] if floor else None

    def report(self, sub: Fast, update: int) -> dict:
        """A task's metrics after an update, as its single-task run logs them (Fast.train's and FastPvM.train's rows) but
        the learner's: its group's stats, its opponents, the survival counts, and its lesson (moved on here, as there)."""
        a, g = sub.args, sub.g
        if isinstance(sub, FastPvM):
            row = {"samples_total": sub.samples["boss"], "boss": g.stats(a.window), "stage": sub.stage, "lesson": sub.lessons[sub.stage]["name"]}
            if sub.dry[0]:
                row["dry"] = {"dry_open": int(sub.dry[0]), "undrunk": round(float(sub.dry[1] / sub.dry[0]), 4), "restores": int(sub.dry[2])}
                sub.dry.zero_()
            if sub.met.sum():
                row["met"] = round(float(sub.met[0] / sub.met.sum()), 4)
                sub.met[:] = 0
            row["prayer_spent"], sub.spent = round(sub.spent, 1), 0.0
            if sub.surv.any():
                row["survival"] = survival_row(sub.surv)
                sub.surv.zero_()
            if a.lessons:
                row["lesson_bosses"], passing = sub.next_lesson(update)
                if passing:
                    row["lesson_passed"] = passing
            if isinstance(sub, FastZuk) and a.zuk_run == "inferno":
                row |= sub.curriculum()  # the run's waves cleared
            return row
        ticks = [s for _, _, s in g.results[-a.window:]]
        row = {"samples_total": sub.samples[g.name], g.name: g.stats(a.window), "fight_ticks": round(float(np.mean(ticks)), 1) if ticks else None,
               "opponents": sub.opponents(), "behaviour": sub.behaviour()}
        if sub.surv.any():
            row["survival"] = survival_row(sub.surv)
            sub.surv_log = [*sub.surv_log[-99:], sub.surv.cpu().numpy().copy()]  # a survival lesson's pass reads them (Fast.next_lesson)
            sub.surv.zero_()
        if a.lessons:
            row["stage"], row["lesson"] = sub.stage, sub.course()[sub.stage]["name"]
            row["lesson_opponents"], passing = sub.next_lesson(update)
            if passing:
                row["lesson_passed"] = passing
        return row

    def close(self) -> None:
        for sub in self.subs.values():
            sub.g.env.close()


def host(o):
    """A state dict's tensors as numpy arrays (a pipe's pickle: no shared memory, which a container keeps small)."""
    if isinstance(o, torch.Tensor):
        return o.detach().cpu().numpy()
    if isinstance(o, dict):
        return {k: host(v) for k, v in o.items()}
    if isinstance(o, list):
        return [host(v) for v in o]
    return o


def tensors(o):
    """host's arrays as tensors again (on the CPU: load_state_dict puts them where they go)."""
    if isinstance(o, np.ndarray):
        return torch.from_numpy(o)
    if isinstance(o, dict):
        return {k: tensors(v) for k, v in o.items()}
    if isinstance(o, list):
        return [tensors(v) for v in o]
    return o


def serve(args, table: dict, tasks: list[str], weights: dict[str, float], index: dict[str, int], inbox, outbox) -> None:
    """A rollout worker (--mix-workers): its tasks' Player on a copy of the net, which rolls out each update the learner
    asks for with the weights it names (from the learner's two weight buffers, shared on the device), its buffers handed
    to the learner on the device. [table]: the learner's TASKS (a test's own)."""
    global TASKS
    TASKS = table
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s")
    faulthandler.register(signal.SIGUSR1, all_threads=True)  # as the learner's: every thread's stack in train.log
    torch.backends.mkldnn.enabled = False
    torch.distributions.Distribution.set_default_validate_args(False)
    capped(args)
    player = None
    try:
        player = Player(args, tasks, weights, index, swap=True)
        outbox.put(("hello", {"start": player.start, "samples": player.samples(), "config": player.net.config, "net": host(player.net.state_dict()),
                              "opt": host(player.opt.state_dict())}))
        mirrors = inbox.get()
        while (msg := inbox.get())[0] != "stop":
            _, update, live, version, held, save = msg
            player.load(mirrors[version % 2], version, tensors(held) if held is not None else None, save)
            if update is None:
                outbox.put(("saved",))
                continue
            t0 = time.perf_counter()
            out = player.rollout(update, live)
            outbox.put(("rollout", out, time.perf_counter() - t0))
    except BaseException:
        outbox.put(("error", traceback.format_exc()))
        raise
    finally:
        if player is not None:
            player.close()


class Local:
    """The learner's own player (no --mix-workers): each rollout in turn with the learn, on the learner's net."""

    def __init__(self, player: Player):
        self.player, self.tasks, self.ask = player, list(player.subs), None

    def go(self, update: int | None, live: list[str], version: int, held: dict | None, save: int | None) -> None:
        self.ask = (update, live, version, save)

    def get(self) -> tuple:
        update, live, version, save = self.ask
        self.player.load(None, version, None, save)
        if update is None:
            return ("saved",)
        t0 = time.perf_counter()
        out = self.player.rollout(update, live)
        return ("rollout", out, time.perf_counter() - t0)

    def stop(self) -> None:
        self.player.close()


class Remote:
    """A rollout worker process (serve) and the learner's end of its queues."""

    def __init__(self, ctx, args, tasks: list[str], weights: dict[str, float], index: dict[str, int]):
        self.tasks, self.inbox, self.outbox = tasks, ctx.Queue(), ctx.Queue()
        self.proc = ctx.Process(target=serve, args=(args, TASKS, tasks, weights, index, self.inbox, self.outbox), name=f"mix-{'-'.join(tasks)}", daemon=True)  # ends with the trainer, one that failed to start too
        self.proc.start()

    def go(self, update: int | None, live: list[str], version: int, held: dict | None, save: int | None) -> None:
        self.inbox.put(("go", update, live, version, held, save))

    def get(self) -> tuple:
        while True:
            try:
                msg = self.outbox.get(timeout=10)
            except queue.Empty:
                if not self.proc.is_alive():
                    raise RuntimeError(f"rollout worker {self.proc.name} exited ({self.proc.exitcode})") from None
                continue
            if msg[0] == "error":
                raise RuntimeError(f"rollout worker {self.proc.name} failed:\n{msg[1]}")
            return msg

    def stop(self) -> None:
        if self.proc.is_alive():
            self.inbox.put(("stop",))
            self.proc.join(120)
        if self.proc.is_alive():
            self.proc.kill()


def split(weights: dict[str, float], k: int) -> list[list[str]]:
    """The tasks in [k] groups of about equal rows (the heaviest first, each into the lightest group so far), each group
    in TASKS' order."""
    out: list[list[str]] = [[] for _ in range(min(k, len(weights)))]
    load = [0.0] * len(out)
    for t in sorted(weights, key=lambda t: -weights[t]):
        i = load.index(min(load))
        out[i].append(t)
        load[i] += weights[t]
    return [[t for t in TASKS if t in g] for g in out]


def align_saves(root: pathlib.Path, tasks: list[str]) -> None:
    """The tasks' saves under [root] at one update before a resume. Each worker saves its own tasks, so a trainer
    stopped between two workers' saves leaves some a save ahead (r39-v4n-s2 twice, 310/320 and 470/480);
    those go back to the save they kept (prev.pt), their newer one kept as ahead.pt. A first save cut short (a task
    that played, its folder there, with none) sends every task back to the start, each save kept as ahead.pt.
    Anything else is left for Mix's own check to refuse."""
    ups = {t: torch.load(p, map_location="cpu", weights_only=False)["update"] for t in tasks if (p := root / t / "latest.pt").exists()}
    unsaved = [t for t in tasks if (root / t).is_dir() and t not in ups]
    if ups and unsaved:
        for t in ups:
            (root / t / "latest.pt").replace(root / t / "ahead.pt")
        log.warning("resume: %s never saved; %s back to the start", ", ".join(unsaved), ", ".join(ups))
        return
    if len(set(ups.values())) < 2:
        return
    low = min(ups.values())
    ahead = [t for t, u in ups.items() if u > low]
    prevs = {t: root / t / "prev.pt" for t in ahead}
    if not all(p.exists() and torch.load(p, map_location="cpu", weights_only=False)["update"] == low for p in prevs.values()):
        return
    for t in ahead:
        (root / t / "latest.pt").replace(root / t / "ahead.pt")
        prevs[t].replace(root / t / "latest.pt")
    log.warning("resume: %s back from a save ahead to update %d", ", ".join(ahead), low)


class Mix:
    """The learner: one net and optimiser over every task's rows, the tasks played by Players (its own, or with
    --mix-workers one a worker process each, whose rollouts run beside its learn)."""

    def __init__(self, args):
        if args.ema or args.aux_fact or args.diagnose_every or args.top_adv or args.duel_pool:
            raise ValueError("the mix has no --ema, --aux-fact, --diagnose-every or --top-adv, and a duel pool is a task's (--task-flags duel=...)")
        if args.net != "ego":
            raise ValueError("the mix learns every task's rows in one pass of the ego network (--net ego)")
        if args.mix_workers and args.release:
            raise ValueError("--release holds the learner's heads from a worker's lesson: it needs --mix-workers 0")
        weights = {k: float(v) for k, v in pairs(args.mix, "--mix").items() if float(v) > 0}
        if not weights:
            raise ValueError("--mix: at least one task with a weight")
        self.args, self.out = args, pathlib.Path(args.out)
        self.enter = {k: float(v) for k, v in pairs(args.mix_enter, "--mix-enter").items()}
        tasks = self.tasks = [t for t in TASKS if t in weights]
        index = {t: k for k, t in enumerate(tasks)}
        self.targs = {t: task_args(args, t, weights[t] / sum(weights.values())) for t in tasks}  # each task's own args (its loss's)
        if args.resume:
            align_saves(self.out / "tasks", tasks)
        if args.mix_workers:
            ctx = mp.get_context("spawn")
            self.players, hello = [], []
            for g in split(weights, args.mix_workers):  # one at a time: CUDA contexts opened together run out on a host whose free memory is in small pieces
                self.players.append(Remote(ctx, args, g, weights, index))
                hello.append(self.players[-1].get()[1])
            torch.manual_seed(args.seed)
            torch.set_num_threads(args.threads)
            self.dev = torch.device(args.device)
            self.ent = Entity(spaces(load_contract(), DUEL_TASK, BOSS_TASK, *UNION))
            first = hello[next(k for k, p in enumerate(self.players) if tasks[0] in p.tasks)]
            self.net = build(first["config"]).to(self.dev)
            self.net.load_state_dict(tensors(first["net"]))
            self.opt = torch.optim.Adam([q for q in self.net.parameters() if q.requires_grad], lr=args.lr, eps=1e-5)
            self.opt.load_state_dict(tensors(first["opt"]))
            starts = {h["start"] for h in hello}
            self.counts = {t: next(h["samples"][t] for h in hello if t in h["samples"]) for t in tasks}
            self.mirrors = [{k: v.clone() for k, v in self.net.state_dict().items()} for _ in range(2)]
            for p in self.players:
                p.inbox.put(self.mirrors)
        else:
            player = Player(args, tasks, weights, index, swap=False)
            self.players = [Local(player)]
            self.net, self.opt, self.dev, self.ent = player.net, player.opt, player.dev, player.ent
            starts, self.counts = {player.start}, player.samples()
        if len(starts) > 1:
            raise ValueError(f"the tasks' saved states are of different updates ({sorted(starts)}): resume from one save")
        self.start = starts.pop()
        self.params = [q for q in self.net.parameters() if q.requires_grad]
        self.wires: dict[str, Wire] = {}
        self.kick = {}
        for task, path in pairs(args.kick, "--kick").items():
            if task in weights:
                if path == PLAN and task != "castlewars":
                    raise ValueError("--kick: the scripted plan is Castle Wars' runners' (castlewars=plan)")
                if path == BOT and not self.targs[task].bot_teach:
                    raise ValueError(f"--kick {task}=bot: the task's flags name the bot and the games it teaches (--bot, --bot-teach)")
                self.kick[task] = path if path in (PLAN, BOT) else self.teacher(path)
        self.floor = {t: float(v) for t, v in pairs(args.kick_floor, "--kick-floor").items()}
        self.hold = {t: int(v) for t, v in pairs(args.kick_hold, "--kick-hold").items()}
        self.fade = {t: int(v) for t, v in pairs(args.kick_updates, "--kick-updates").items()}
        # the kickstart's draws and every task's loss, compiled as the tasks' acting forwards are
        self.policy = torch.compile(policy, dynamic=True) if args.compile and any(v not in (PLAN, BOT) for v in self.kick.values()) else policy
        self.losses = torch.compile(fused, dynamic=True) if args.compile else fused
        state = self.out / "mix.json"
        self.entered: dict[str, int] = json.loads(state.read_text())["entered"] if args.resume and state.exists() else {}
        (self.out / "checkpoints").mkdir(parents=True, exist_ok=True)

    def teacher(self, path: str) -> torch.nn.Module:
        """A specialist (an entity checkpoint) widened by name into the union, in eval mode on the device."""
        ck = torch.load(path, map_location="cpu", weights_only=False)
        if "net" not in ck or "actor" in ck:
            raise ValueError(f"{path}: a kickstart's specialist is an entity checkpoint (the fast path's)")
        sd, cfg = grown(ck, self.ent)
        net = build(cfg)
        net.load_state_dict(sd, strict=False)
        return net.to(self.dev).eval().requires_grad_(False)

    def samples(self) -> int:
        return sum(v for c in self.counts.values() for v in c.values())

    def live(self) -> list[str]:
        """The tasks whose rows the run plays now: --mix-enter's own samples reached."""
        done = self.samples()
        return [t for t in self.counts if done >= self.enter.get(t, 0.0)]

    def go(self, update: int | None, version: int, save: int | None) -> None:
        """Each player's next rollout ([update]; None: only the weights and the save) with the weights after [version]."""
        live = self.live() if update is not None else []
        for t in live:
            self.entered.setdefault(t, update)
        held = host({"net": self.net.state_dict(), "opt": self.opt.state_dict()}) if save is not None and self.args.mix_workers else None
        for p in self.players:
            p.go(update, [t for t in live if t in p.tasks], version, held, save)

    def publish(self, version: int) -> None:
        """The weights after update [version] into the workers' buffer for it (the one they did not read last)."""
        if self.args.mix_workers:
            for k, v in self.net.state_dict().items():
                self.mirrors[version % 2][k].copy_(v)
            if self.dev.type == "cuda":
                torch.cuda.synchronize()

    def wire(self, space: str) -> Wire:
        if space not in self.wires:
            self.wires[space] = Wire(self.ent.sources[space], self.dev)
        return self.wires[space]

    def learn(self, update: int, parts: dict[str, Part]) -> dict[str, dict]:
        """PPO over every live task's rows at once: each minibatch takes each task's next slice of its shuffled rows
        (every task's rows spread over the same number of minibatches) in one pass of the net (fused: each task's loss
        over its own rows, and its kickstart's, weighted by its rows' share of the minibatch); one step a minibatch."""
        a, dev, live = self.args, self.dev, list(parts)
        n = sum(len(p.tt) for p in parts.values())
        steps = max(1, math.ceil(n / a.minibatch))
        w = {t: schedule(update - self.entered[t] + 1, a.distill, self.hold.get(t, a.distill_hold), self.fade.get(t, a.distill_updates),
                         self.floor.get(t, a.distill_floor)) if t in self.kick else 0.0 for t in live}
        per = lambda f: torch.tensor([f(parts[t]) for t in live], device=dev, dtype=torch.float32)  # noqa: E731
        coef, clip, vf, fcoef = per(lambda p: p.coef), per(lambda p: p.args.clip), per(lambda p: p.args.vf), per(lambda p: p.args.head_floor_coef)
        if a.distill_only:  # the teachers' labels alone: no policy gradient, entropy bonus or head floors; the critic still learns
            coef, fcoef = torch.zeros_like(coef), torch.zeros_like(fcoef)
        floors = torch.tensor([p.floors or [0.0] * len(NAMES) for p in parts.values()], device=dev)
        kw = torch.tensor([w[t] for t in live], device=dev)
        T, k = len(live), a.teacher_samples
        stats = torch.zeros(T, 5, device=dev)
        opens = torch.zeros(T, len(NAMES), device=dev)
        nll = torch.zeros(T, device=dev)
        seen, kicked = torch.zeros(T, device=dev), torch.zeros(T, device=dev)
        for _ in range(a.epochs):
            cuts = {t: torch.randperm(len(p.tt), device=dev).tensor_split(steps) for t, p in parts.items()}
            for j in range(steps):
                ins: list[list[torch.Tensor]] = []
                krow, drawn, kseg, kmask, at, here, there = [], [], [], [], 0, [0.0] * T, [0.0] * T
                with torch.autocast(dev.type, dtype=torch.bfloat16, enabled=a.amp):
                    for i, t in enumerate(live):
                        idx, p = cuts[t][j], parts[t]
                        if not len(idx):
                            continue
                        x, m, priv, acts = p.batch(p.tt[idx], p.rr[idx])
                        adv = torch.zeros_like(p.adv[idx]) if a.distill_only else p.adv[idx]
                        ins.append([x, m, priv, acts, p.logp[idx], adv, p.ret[idx], torch.full((len(idx),), i, device=dev),
                                    torch.full((len(idx),), p.wire.stay_kind, device=dev)])
                        here[i] = 1.0
                        if w[t] > 0 and self.kick[t] == PLAN:  # the plan's draws on the runner rows it teaches
                            rows, d, km = cw_plan(p.roll["raw"][p.tt[idx], p.rr[idx]], m)
                            drawn.append(d)
                            kmask.append(km)
                            krow.append(at + rows)
                            kseg.append(torch.full((len(rows),), i, device=dev))
                            there[i] = 1.0
                        elif w[t] > 0 and self.kick[t] == BOT:  # the panel bot's choices on the rows it chose on; a head whose choice
                            # the row's masks shut (a walk held, the learner's own gates) teaches nothing: its mask that choice alone
                            rows = torch.nonzero(p.roll["taught"][p.tt[idx], p.rr[idx]]).squeeze(-1)
                            d, km = bot_labels(self.net.heads, m[rows], p.roll["teach"][p.tt[idx[rows]], p.rr[idx[rows]]].long())
                            drawn.append(d)
                            kmask.append(km)
                            krow.append(at + rows)
                            kseg.append(torch.full((len(rows),), i, device=dev))
                            there[i] = 1.0
                        elif w[t] > 0:  # the specialist's draws on these rows, in float32 as it trained
                            with torch.no_grad(), torch.autocast(dev.type, enabled=False):
                                y = p.wire.old(x) if self.kick[t].config.get("view", 1) < 2 else x
                                drawn.append(self.policy(self.kick[t], p.wire, y.repeat(k, 1).float(), m.repeat(k, 1))[0])
                            kmask.append(m.repeat(k, 1))
                            krow.append((at + torch.arange(len(idx), device=dev)).repeat(k))
                            kseg.append(torch.full((k * len(idx),), i, device=dev))
                            there[i] = 1.0
                        at += len(idx)
                    if not ins:
                        continue
                    most = max(actors_of(self.ent.widths, r[0].shape[1]) for r in ins)
                    for r in ins:  # each task's rows laid out for the most actor tokens among this minibatch's tasks
                        r[0] = pad(r[0], self.ent.widths, most)
                    x, m, priv, acts, logp, adv, ret, seg, kinds = (torch.cat(c) for c in zip(*ins))
                    self.opt.zero_grad()
                    kick = (torch.cat(krow), torch.cat(drawn), torch.cat(kseg), kw, torch.cat(kmask)) if krow else ()
                    loss, st, op, kl = self.losses(self.net, x, m, priv, acts, logp, adv, ret, seg, coef, clip, vf, floors, fcoef, *kick, kinds=kinds)
                loss.backward()
                torch.nn.utils.clip_grad_norm_(self.params, a.max_grad_norm)
                self.opt.step()
                here, there = torch.tensor(here, device=dev), torch.tensor(there, device=dev)
                stats += st * here[:, None]
                opens += op * here[:, None]
                seen += here
                nll += kl * there
                kicked += there
        out = {}
        with torch.no_grad():
            stats, opens, nll = (stats / seen.clamp(min=1)[:, None]).tolist(), (opens / seen.clamp(min=1)[:, None]).tolist(), (nll / kicked.clamp(min=1)).tolist()
            seen, kicked = seen.tolist(), kicked.tolist()
            for i, (t, p) in enumerate(parts.items()):
                for idx in torch.arange(len(p.tt), device=dev).split(a.act_rows):  # the input normalisers, as Fast.learn
                    x, _, pv, _ = p.batch(p.tt[idx], p.rr[idx])
                    self.net.observe(x, pv)
                row = dict(zip(("pi", "v", "ent", "kl", "aux"), stats[i])) if seen[i] else {}
                row = {k: round(v, 5) for k, v in row.items()} | {"learnt": len(p.tt), "ent_coef": float(p.coef), "distill": round(w[t], 4)}
                if kicked[i]:
                    row["distill_nll"] = round(nll[i], 4)
                if seen[i]:
                    row["ent_open"] = dict(zip(NAMES, np.round(opens[i], 5).tolist()))
                out[t] = row
        return out

    def save_actor(self, update: int) -> None:
        save_whole({"net": self.net.state_dict(), "config": self.net.config, "update": update, "arch": "entity", "union": list(UNION)},
                   self.out / "checkpoints" / f"u{update:05d}.pt")

    def train(self) -> None:
        """Each update: every player's rollout, then the learn on all of them. With --mix-workers and --mix-overlap the
        next rollout starts as the learn begins, with the weights of the update before (a one-update lag: rollout u + 1 plays update u - 1's
        weights, as an actor-learner split's does), save for an update that saves or ends, whose next rollout waits for
        its weights (every task's state saved with them)."""
        a = self.args
        (self.out / "manifest.json").write_text(json.dumps({"args": vars(a), "params": self.net.active_params(), "loop": "mix", "union": UNION,
                                                            "kick": dict(pairs(a.kick, "--kick")), "tasks": {t: vars(s) for t, s in self.targs.items()}}, default=str, indent=1))
        update, tooks = self.start, []
        overlap = bool(a.mix_workers) and a.mix_overlap
        self.publish(self.start)
        self.go(update + 1, self.start, None)
        try:
            while True:
                update += 1
                if a.stall_exit > 0:
                    faulthandler.dump_traceback_later(a.stall_exit, exit=True)
                tu = time.perf_counter()
                got = [p.get() for p in self.players]
                waited = time.perf_counter() - tu
                msgs = {t: m for g in got for t, m in g[1].items()}
                before = self.samples()
                for t, m in msgs.items():
                    self.counts[t] = m["samples"]
                done = self.samples()
                last = bool(a.updates and update >= a.updates or a.stop_samples and done >= a.stop_samples)
                hold = last or update % a.save_every == 0
                if overlap and not hold:
                    self.go(update + 1, update - 1, None)
                parts = {t: Part(self.wire(m["space"]), m["roll"], m["own"], m["coef"], m["floors"], self.targs[t]) for t in self.tasks if (m := msgs.get(t))}
                c0 = time.perf_counter()
                st = self.learn(update, parts)
                learnt = time.perf_counter() - c0
                del parts
                for m in msgs.values():  # the workers' buffers let go (a worker exits only once the learner holds none of them)
                    del m["roll"]
                self.publish(update)
                rows = {t: {"samples": msgs[t]["count"]} | st[t] | msgs[t]["report"] for t in st}
                marks = [mk for mk in a.marks if a.budget_samples and before < mk * a.budget_samples <= done]
                if update % a.ckpt_every == 0 or marks or (last and a.stop_samples and done >= a.stop_samples):
                    self.save_actor(update)
                for mk in marks:
                    with open(self.out / "marks.jsonl", "a") as f:
                        f.write(json.dumps({"mark": mk, "update": update, "samples": done, "by": self.counts}) + "\n")
                if hold:
                    (self.out / "mix.json").write_text(json.dumps({"update": update, "entered": self.entered}))
                    self.go(None if last else update + 1, update, update)
                elif not overlap:
                    self.go(update + 1, update, None)
                took = time.perf_counter() - tu
                tooks.append(took)
                row = {"update": update, "time": round(time.time()), "samples": done - before, "samples_total": done, "samples_per_s": round((done - before) / took),
                       "clock_used": round(float(np.minimum(tooks, 2 * np.median(tooks)).sum()), 1), "learn_s": round(learnt, 2),
                       "rollout_s": round(max(g[2] for g in got), 2), "wait_s": round(waited, 2), "live": list(rows), "tasks": rows}
                with open(self.out / "metrics.jsonl", "a") as f:
                    f.write(json.dumps(row) + "\n")
                log.info("%s", json.dumps(row))
                if last:
                    for p in self.players:
                        p.get()  # the tasks' saves
                    if a.stop_samples and done >= a.stop_samples:
                        log.info("the box of %d own samples is spent at update %d", a.stop_samples, update)
                    break
        finally:
            faulthandler.cancel_dump_traceback_later()
            for p in self.players:
                p.stop()


def parser():
    ap = fast_parser()
    ap.add_argument("--mix", nargs="+", default=[], help="TASK=WEIGHT ...: each task's share of an update's rows (tasks: " + ", ".join(TASKS) + ")")
    ap.add_argument("--mix-rows", type=int, default=524288, help="an update's rows over every task (the R16 duel line's 32,768 x 16)")
    ap.add_argument("--mix-threads", type=int, default=20, help="each task's kernel threads (the kernels step in turn)")
    ap.add_argument("--mix-enter", nargs="*", default=[], help="TASK=SAMPLES ...: a task plays from the run's own samples reaching that many (default: from the start)")
    ap.add_argument("--cuda-fraction", type=float, default=0.0, help="each of the run's processes (the learner, every rollout worker) at most this share of the device's memory (0: no cap)")
    ap.add_argument("--mix-workers", type=int, default=0, help="rollout worker processes, the tasks split among them by rows, their rollouts in parallel "
                    "(0: the learner plays every task in turn, then learns)")
    ap.add_argument("--mix-overlap", action=argparse.BooleanOptionalAction, default=False, help="with --mix-workers: the next rollout runs beside the learn, "
                    "on the weights of the update before (rl-meas/onemodel/fast: kl twice the single process's and fog's charges behind it over "
                    "30 updates from --init); without, each rollout waits for the learn's weights and the curves are the single process's")
    ap.add_argument("--task-flags", nargs="*", default=[], help="TASK='FLAGS' ...: a task's flags after its single-task line's (TASKS)")
    ap.add_argument("--kick", nargs="*", default=[], help="TASK=CHECKPOINT ...: the task's specialist, distilled into the student on its rows (--distill's schedule from its entry)")
    ap.add_argument("--kick-floor", nargs="*", default=[], help="TASK=FLOOR ...: the weight that task's kickstart falls to and holds, in place of --distill-floor")
    ap.add_argument("--kick-hold", nargs="*", default=[], help="TASK=UPDATES ...: that task's kickstart held at full weight this many updates from its entry, "
                    "in place of --distill-hold (R39 v4: the plan held until Castle Wars' match, which the mix reaches 330-470 updates in)")
    ap.add_argument("--kick-updates", nargs="*", default=[], help="TASK=UPDATES ...: the update from its entry by which that task's kickstart has fallen to its floor, "
                    "in place of --distill-updates")
    ap.add_argument("--distill-only", action="store_true", help="distillation: the student plays (its own states), each task's --kick labels "
                    "them and the loss is that kick and the critic's alone (no policy gradient, entropy bonus or head floors); a task without a kick "
                    "learns only its critic")
    ap.add_argument("--mix-stage", nargs="*", default=[], help="TASK=LESSON ...: a fresh run's task starts at that lesson of its course (with --init: where the weights already are)")
    return ap


def capped(args) -> None:
    """--cuda-fraction: this process's share of the device's memory at most (the learner's and each rollout worker's), so
    an eval or a board refit beside the run finds room on the GB10's unified memory."""
    if args.cuda_fraction and str(args.device).startswith("cuda"):
        torch.cuda.set_per_process_memory_fraction(args.cuda_fraction)


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(name)s %(message)s")
    faulthandler.register(signal.SIGUSR1, all_threads=True)  # kill -USR1 <pid>: every thread's stack in train.log (pool.sh watch asks before it restarts a stalled run)
    torch.backends.mkldnn.enabled = False  # as rs_rl.unified's main
    torch.distributions.Distribution.set_default_validate_args(False)
    args = parser().parse_args()
    capped(args)
    Mix(args).train()


if __name__ == "__main__":
    main()
