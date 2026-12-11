"""PPO on the God Wars generals: boss_graardor, the first PvM task, and boss_gwd (server/src/main/platform/rl/Boss.kt).

One player against General Graardor and his three sergeants in his chamber, the boss's own AI. On a gwd-bandos
play-area world each agent fights in its own copy of the chamber (`--agents` a world; a full world holds one fight), over
one or more worlds (`--urls`). Every row is the main policy's but a `--baseline-frac` share played by BossBaseline (evaluation only, never trained on), so the
metrics carry the scripted bossing's kill rate beside the policy's. `--task boss_gwd` draws one of the four generals
each fight (Graardor, Zilyana, Kree'arra, K'ril; worlds holding the four chambers), one net for all four, and the
metrics carry each general's results too (main_by, baseline_by; `--general` fixes one).

The net is the macro space's (NetMacro, Naton1's: running input normalisation, a 512x2 trunk, a small MLP a head sampled
in order under the space's dependency: target is 0 exactly when attack is 0); PPO as rs_rl.duel's (its Learner and
update), one epoch by default. The reward is the world's (Boss.kt: 1 for the kill, 0.25 x the boss's hitpoints taken
off, -1 for dying, -0.005 a piece of food or dose, -0.0002 a tick), optionally normalised (--norm-reward).

Learnable from scratch, with nothing taken from the baseline (boss-graardor-1 and -2 never landed a kill):
dense terms (`dense`: --prayer-reward a swing's prayer correctness, weighed by its max hit, as Naton1's; --damage-scale
the share of the boss's hitpoints dealt; --taken-scale the hitpoints taken), a curriculum (`Curriculum`, --curriculum:
the fight starts easier, the boss lower and fewer sergeants, and hardens as the kill rate passes --curriculum-kill; the
last stage is the real fight) and --hold-prob (the heads whose option 0 keeps what is under way start out keeping it,
so the move head does not break every attack off at init). Measured: the dense terms with the
move head held learnt the real fight fastest (50% kills by update ~37, 98% by 100); the curriculum did not help once
either was in.

Run with the train group: uv run --group train python -m rs_rl.boss --urls http://w1:7891 ... --out <dir>
`--rate-baseline N` plays N episodes with the baseline on every row, prints its results and exits.
"""
from __future__ import annotations

import argparse
import faulthandler
import json
import logging
import pathlib
import time
from collections import deque
from collections.abc import Callable
from contextlib import nullcontext

import numpy as np
import torch

from .duel import MAIN, Learner, Trainer, build, flat, layout, load_actor, save_whole
from .env import RsSharedVectorEnv, for_task, load_contract
from .latency import Latency, Reaction
from .ppo import RewardNorm, gae
from .written import Written

log = logging.getLogger("rs_rl.boss")
TASK = "boss_graardor"
BASELINE = "baseline"



def reaction(args: argparse.Namespace, n: int, heads: list[int], seed: int) -> Reaction | None:
    """The rows' click delays, a tick a step as a real-time seat steps (Env.paced: the click lands on the tick after its
    observation): --reaction-ms draws one a fight (rs_rl.latency, as the duels train: 800 ms is 0 ticks 26%, 1 65%, 2 9%)
    and the net reads it and the clicks on their way; --delay d fixes it (the league's eval: 1; 0, the lockstep pool)."""
    rng = np.random.default_rng(seed)
    if getattr(args, "reaction_ms", 0) > 0:
        return Reaction(n, heads, args.reaction_cap, rng, Latency(inference_ms=args.reaction_ms, tick_ms=600.0, jitter=args.reaction_jitter))
    # fixed, 0 included: a net trained under drawn delays still reads its (0) delay and an empty queue
    d = getattr(args, "delay", 0)
    return Reaction(n, heads, max(d, getattr(args, "reaction_cap", 3)), rng, fixed=d)


def delayed(react: Reaction | None, net: torch.nn.Module, x: np.ndarray) -> np.ndarray:
    """A net's input: under reaction delays a net trained with them also reads each row's delay and clicks on their way."""
    r = int(getattr(net, "reaction", 0))
    return x if react is None or not r else np.concatenate([x, react.pending(r)], 1)


def timeout_as_loss(rew: np.ndarray, term: np.ndarray, trunc: np.ndarray, loss: float) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """With [loss] > 0, a fight out of ticks (truncated, not ended) is a loss of [loss] and ends there: boss-graardor-1
    learnt to run the clock out (99% timeouts, the boss at 99.5%) while a death cost -1 and a timeout nothing,
    as the duels did when a timeout cost nothing."""
    if loss <= 0:
        return rew, term, trunc
    out = trunc & ~term
    return rew - loss * out, term | out, trunc & ~out

def priced(rew: np.ndarray, ended: np.ndarray, infos: list[dict], last: np.ndarray, price: float, budget: int) -> tuple[np.ndarray, np.ndarray]:
    """Time at its price in kills (the Jad track): each tick of a step costs [price], and an episode that ends
    without its kill (a death, a timeout) also pays the ticks of the [budget] it left unused: an unfinished trip, not a
    draw, so a death never buys back the time a timeout burns (caves-jad-1..3 ran the clock out, 99% timeouts at a flat
    timeout loss). [last]: each row's ticks at its previous step; returns the reward and the new [last]."""
    now = np.array([f.get("ticks") or 0 for f in infos], float)
    rew = rew - price * np.maximum(now - last, 0)
    for i in np.flatnonzero(ended):
        fight = infos[i].get("fight")
        if fight and not fight.get("killed"):
            rew[i] -= price * max(0.0, budget - now[i])
    return rew, np.where(ended, 0.0, now)


def dense(infos: list[dict], prayer: float, damage: float, taken: float) -> np.ndarray:
    """The dense terms each row's step adds (the world's info: shape.protected, Boss.swung's prayer correctness, + a swing
    met by the right overhead, - one not, each by its attacker's max hit / 99; dealt, the boss's hitpoints taken off;
    taken, the player's): [prayer] x protected + [damage] x the share of the kill's hitpoints dealt (dealt_share: the
    Dagannoth Kings' three, the Mole's 200; dealt / 255 from a world before it) - [taken] x taken / 99. A reset's row gets 0."""
    out = np.zeros(len(infos), np.float32)
    for i, f in enumerate(infos):
        share = f.get("dealt_share", f.get("dealt", 0) / 255.0)
        out[i] = prayer * (f.get("shape") or {}).get("protected", 0.0) + damage * share - taken * f.get("taken", 0) / 99.0
    return out


# The curriculum's stages, easiest first (env_reset's boss: Boss.Start); the last, None, is the real fight.
STAGES: list[dict | None] = [
    {"boss_hp": 0.25, "sergeants": 0, "hit_scale": 0.5},
    {"boss_hp": 0.5, "sergeants": 0, "hit_scale": 0.75},
    {"boss_hp": 1.0, "sergeants": 0, "hit_scale": 1.0},
    {"boss_hp": 0.5, "sergeants": 3, "hit_scale": 1.0},
    None,
]


class Curriculum:
    """The stage the fights start at: the next once the policy's kill rate over the stage's last [window] fights reaches
    [kill]; the last stage stays."""

    def __init__(self, kill: float, window: int, stage: int = 0, stages: list[dict | None] = STAGES):
        self.kill, self.stages, self.stage = kill, stages, stage
        self.kills: deque[bool] = deque(maxlen=window)

    @property
    def options(self) -> dict | None:
        return self.stages[self.stage]

    def add(self, killed: bool) -> None:
        self.kills.append(killed)

    def advance(self) -> bool:
        """Moves on a stage when this one is passed; whether it did."""
        if self.stage + 1 >= len(self.stages) or len(self.kills) < self.kills.maxlen or np.mean(self.kills) < self.kill:
            return False
        self.stage += 1
        self.kills.clear()
        return True


# The heads whose option 0 keeps what is under way (the attack, the overhead, Piety) or does nothing (a potion, food, a move).
HOLD = ("attack", "prayer", "boost", "potion", "food", "move")


def hold(actor: torch.nn.Module, heads: list[int], names: list[str], p: float, held: tuple[str, ...] = HOLD) -> None:
    """Each [held] head's option 0 drawn with probability at least [p] at init (with every other option open; its last
    layer's bias, the weights near 0 there): a uniform move head walks on 3 steps of 4 at the door, so 4 ticks in a row
    without a move (a whip's attack) came 0.4% of the time; held at 0.9, 73% (boss-graardor-2's move entropy 1.53 of ln 5)."""
    with torch.no_grad():
        for i, (n, name) in enumerate(zip(heads, names)):
            if name in held:
                actor.heads[i][-1].bias[0] = float(np.log(p / (1 - p) * (n - 1)))


def reset(actor: torch.nn.Module, heads: list[int], names: list[str], p: float, reopened: tuple[str, ...]) -> None:
    """Each [reopened] head's last layer started again after an --init (weights 0, then held at [p] as hold() holds it, or
    uniform at 0): a carried head its run learnt shut (boss-hour-4's leave, entropy 0) is drawn again."""
    with torch.no_grad():
        for i, name in enumerate(names):
            if name in reopened:
                actor.heads[i][-1].weight.zero_(); actor.heads[i][-1].bias.zero_()
    if p > 0:
        hold(actor, heads, names, p, reopened)


# The overhead (prayer head option) and its self column for each style: protect from magic, missiles, melee.
PROTECT = {"magic": (1, "protect_magic"), "ranged": (2, "protect_missiles"), "melee": (3, "protect_melee")}
# boss_pvm's Dagannoth Kings in their slots (target 1-3): Prime (magic), Supreme (ranged), Rex (melee).
KINGS = ("magic", "ranged", "melee")


class BossBaseline:
    """Scripted bossing, the rules a 2009 solo trip plays by (BossTest's, GwdTest's and PvmTest's plan): the overhead the
    boss's main threat asks (protect from melee; from missiles against Kree'arra, from magic against the Chaos Elemental)
    and the kit's boost prayer on (Piety, Eagle Eye), the special on the boss while the bar is full, then the main set on
    it; a shark under 55% hitpoints and a karambwan with it under 35%, a brew under 35% with no food left, a prayer potion
    under 25 prayer, the antipoison when poisoned, a restore when drained, the boosting potions while they raise
    something. Never turns to the bodyguards. Against the Dagannoth Kings it kills them in order of their max
    hit (Prime, Supreme, Rex), each it has not yet downed, praying against the one it fights; the Giant Mole, dug away more
    than 12 tiles, it walks to (move 3). In the `boss` space
    (boss_graardor) it reads the columns that space names."""

    def __init__(self, contract: dict):
        self.col = {e["name"]: {c: i for i, c in enumerate(e["columns"])} for e in contract["observation"]}
        self.names = [h["name"] for h in contract["actions"]["heads"]]
        self.gwd = "general" in self.col

    def __call__(self, obs: dict, mask: dict) -> np.ndarray:
        s = lambda c: float(obs["self"][self.col["self"][c]])  # noqa: E731
        ok = lambda h, k: bool(mask[h][k])  # noqa: E731
        boss = lambda k: self.gwd and k in self.col["general"] and obs["general"][self.col["general"][k]] > 0.5  # noqa: E731
        a = dict.fromkeys(self.names, 0)
        target, style = 1, "ranged" if boss("kreearra") else "magic" if boss("chaos") else "melee"
        if boss("dks"):
            n = lambda slot, c: float(obs["npcs"][self.col["npcs"][f"{slot}_{c}"]])  # noqa: E731
            slots = ("boss", "guard_1", "guard_2")
            # the seat's spaces have no kill_needed column (boss_pvm1's npcs): any standing king there
            need = lambda sl: f"{sl}_kill_needed" not in self.col["npcs"] or n(sl, "kill_needed") > 0.5  # noqa: E731
            k = next((i for i, sl in enumerate(slots) if need(sl) and n(sl, "alive") > 0.5), 0)
            target, style = k + 1, KINGS[k]
        overhead, prot = PROTECT[style]
        boost = "boost_on" if self.gwd else "piety_on"
        npc = obs["npcs"]
        idle = not boss("dks") and npc[self.col["npcs"]["boss_alive"]] < 0.5 and not any(npc[i] > 0.5 for c, i in self.col["npcs"].items() if c.endswith("_attacking_me"))
        if idle:  # a trip, the boss waiting to respawn and nothing on this player: prayer off, as a player saves it
            a["prayer"] = 4 if ok("prayer", 4) else 0
            a["boost"] = 2 if s(boost) and ok("boost", 2) else 0
        else:
            if not s(prot) and ok("prayer", overhead):
                a["prayer"] = overhead
            if not s(boost) and ok("boost", 1):
                a["boost"] = 1
        hp = s("hitpoints") / max(s("max_hitpoints"), 1e-6)
        if hp < 0.55 and ok("food", 1):
            a["food"] = 3 if hp < 0.35 and ok("food", 3) else 1
        if self.gwd:
            wants = ((4, s("prayer") * 99 < 25), (5, hp < 0.35 and not ok("food", 1)), (8, s("poisoned") > 0.5),
                     (6, s("attack_boost") < 0 or s("strength_boost") < 0 or s("ranged_boost") < 0), (1, True), (2, True), (3, True), (7, True))
        else:
            wants = ((4, s("prayer") * 99 < 25), (5, hp < 0.35 and not ok("food", 1)), (6, s("attack_boost") < 0 or s("strength_boost") < 0),
                     (1, True), (2, True), (3, True))
        a["potion"] = next((k for k, want in wants if want and ok("potion", k)), 0)
        if "familiar" in self.col:
            self.upkeep(obs, ok, a, hp, idle, s)
        if "hour" in self.col and ok("leave", 1) and self.spent(obs, s):
            a = dict.fromkeys(self.names, 0) | {"leave": 1}  # boss_hour: out of supplies, back to the bank for the next kit
        if boss("mole") and obs["npcs"][self.col["npcs"]["boss_distance"]] * 16 > 12 and ok("move", 3):
            a["move"] = 3  # the Giant Mole dug away out of an attack's reach: walk to her
        elif ok("target", target):
            a["attack"], a["target"] = (2 if ok("attack", 2) else 1), target
        return np.array([a[h] for h in self.names], np.int64)


    # boss_trip's withdraw options (Boss.STOCK's order, from familiar option 3) and the self column each restocks
    STOCK = (("shark", "food", 0.5), ("prayer", "prayer_doses", 0.4), ("brew", "brew_doses", 0.4), ("restore", "restore_doses", 0.4))

    def upkeep(self, obs: dict, ok, a: dict, hp: float, idle: bool, s) -> None:
        """boss_trip, as a 2009 tripper keeps a pack: the unicorn's Healing Aura under 70% hitpoints (before a shark at
        55%), the spare pouch summoned when the familiar is gone; from a pack yak the first of shark, prayer potion, brew,
        restore whose share carried has fallen low, while two slots are free (one stays for the defender the godsword
        takes off); empty vials dropped; between kills (the boss respawning, nothing on this player) the floor's supplies
        taken, and its other loot with four slots free."""
        free = s("free_slots") * 28
        if ok("familiar", 1) and hp < 0.7:
            a["familiar"] = 1
        elif ok("familiar", 2):
            a["familiar"] = 2
        elif free >= 2:
            a["familiar"] = next((3 + k for k, (_, col, low) in enumerate(self.STOCK) if s(col) < low and ok("familiar", 3 + k)), 0)
        if ok("inventory", 1):
            a["inventory"] = 1
        elif idle and free >= 2 and ok("inventory", 2):
            a["inventory"] = 2
        elif idle and free >= 4 and ok("inventory", 3):
            a["inventory"] = 3


    def spent(self, obs: dict, s) -> bool:
        """boss_hour's scripted leave, as a 2009 tripper banks: no food left (sharks, karambwans, brews, a yak's sharks and
        brews), or no prayer left to pray with (prayer under 10, no prayer potion or restore carried or in the yak)."""
        f = lambda c: float(obs["familiar"][self.col["familiar"][c]])  # noqa: E731
        food = s("food") + s("combo_food") + s("brew_doses") + f("bob_shark") + f("bob_brew") + f("mantas")
        prayer = s("prayer_doses") + s("restore_doses") + f("bob_prayer") + f("bob_restore")
        return food <= 0 or (prayer <= 0 and s("prayer") * 99 < 10)


def by_general(rs: list[dict], window: int) -> dict:
    """[summary] of each general's last [window] fights (boss_gwd's info.fight.general), for the generals present."""
    keys = sorted({r["general"] for r in rs if r.get("general")})
    return {k: summary([r for r in rs if r.get("general") == k][-window:]) for k in keys}


def summary(rs: list[dict]) -> dict:
    """The episodes' results (Boss.kt's info.fight) as rates and means."""
    if not rs:
        return {"episodes": 0}
    kills = [r for r in rs if r["killed"]]
    return {"episodes": len(rs), "kill": round(len(kills) / len(rs), 3), "death": round(sum(r["died"] for r in rs) / len(rs), 3),
            "timeout": round(sum(r["timeout"] for r in rs) / len(rs), 3), "ticks_to_kill": round(float(np.mean([r["ticks"] for r in kills])), 1) if kills else None,
            "boss_left": round(float(np.mean([r["boss_left"] for r in rs])), 3), "minion_kills": round(float(np.mean([r["minion_kills"] for r in rs])), 2),
            "food_used": round(float(np.mean([r["food_used"] for r in rs])), 1), "doses_used": round(float(np.mean([r["doses_used"] for r in rs])), 1),
            "prayed_right": round(float(np.mean([r.get("prayed_right", 0.0) for r in rs])), 3),
            "return": round(float(np.mean([r["return"] for r in rs])), 3), "kills": round(float(np.mean([r.get("kills", int(r["killed"])) for r in rs])), 2)}


def transplant(state: dict, old: dict, new: dict, base: dict) -> tuple[dict, list[int]]:
    """A macro net's weights (a Learner's whole net: NetMacro's state) carried from layout [old] to [new], where [new] only
    adds: observation entries among the old ones (boss_trip's `familiar` after boss_pvm1's, boss_hour's `hour` and `bank`
    before boss_trip's `risk`: the old entries, in order, matched to the first new entries of their widths, or of the width
    an entry had before it grew at its end: boss_seat_hour's `general`, its new bosses' columns last), heads after
    the old heads, the same privileged block. [base] is the new net's own state (its fresh layers, the --hold bias on its
    new heads): the old trunk's input columns, every old head and the critic's columns are copied over it; the new columns'
    input weights are 0, so the carried policy acts as it did until training moves them. Returns the state and the new
    columns' indices in the input (their running statistics start fresh: BossTrainer sets them from the first rollout)."""
    width = lambda lay: Reaction.width(lay["heads"], lay["reaction"]) if lay.get("reaction") else 0  # noqa: E731
    o, n = sum(old["obs"]), sum(new["obs"]) + width(new)
    if old.get("reaction") and width(old) != width(new):
        raise ValueError(f"a net trained under reaction delays reads them as it was trained: {old} -> {new}")
    if new["heads"][:len(old["heads"])] != old["heads"] or new["priv"] != old["priv"]:
        raise ValueError(f"not an added layout: {old} -> {new}")
    starts = np.cumsum([0] + new["obs"])
    grown = new.get("grown") or [0] * len(new["obs"])
    cols, j = [], 0  # each old input column's place in the new input
    for w in old["obs"]:
        while j < len(new["obs"]) and w not in (new["obs"][j], grown[j]):
            j += 1
        if j == len(new["obs"]):
            raise ValueError(f"not an added layout: {old} -> {new}")
        cols += range(starts[j], starts[j] + w)
        j += 1
    cols += range(sum(new["obs"]), sum(new["obs"]) + width(old))  # the delay and clicks on their way, after the observation
    fresh = sorted(set(range(n)) - set(cols))
    out = {k: v.clone() for k, v in base.items()}
    crit = cols + list(range(n, n + old["priv"]))  # an old critic input's place in the new one
    for k, v in state.items():
        if k in ("actor.norm.mean", "actor.norm.var"):
            out[k][cols] = v
        elif k == "actor.trunk.0.weight":
            out[k].zero_()
            out[k][:, cols] = v
        elif k in ("critic_norm.mean", "critic_norm.var"):
            out[k][crit] = v
        elif k == "critic.0.weight":
            out[k][:, fresh] = 0
            out[k][:, crit] = v
        elif k.startswith("actor.heads.") and int(k.split(".")[2]) >= len(old["heads"]):
            raise ValueError(f"{k}: the old net has more heads than its layout")
        else:
            if out[k].shape != v.shape:
                raise ValueError(f"{k}: {tuple(v.shape)} -> {tuple(out[k].shape)}")
            out[k] = v.clone()
    return out, fresh


class BossTrainer:
    """The main policy on every row but the baseline's; PPO steps from rs_rl.duel's Trainer (update, t)."""

    update = Trainer.update
    t = Trainer.t

    def __init__(self, args: argparse.Namespace):
        self.args = args
        self.rng = np.random.default_rng(args.seed)
        torch.manual_seed(args.seed)
        full = load_contract()
        self.contract = for_task(full, args.task)
        self.env = self.make_env(full)
        self.heads = [h["n"] for h in self.contract["actions"]["heads"]]
        self.head_names = [h["name"] for h in self.contract["actions"]["heads"]]
        self.lay = layout(self.contract)
        if args.reaction_ms > 0:  # drawn delays: the net reads them (Reaction.pending after the observation)
            self.lay |= {"reaction": args.reaction_cap}
        self.dev = torch.device(args.device)
        self.main = Learner(MAIN, build(args.arch, self.lay, 1, args.width).to(self.dev), args)
        self.teacher = None
        self.n = self.env.num_envs
        nb = 0 if args.baseline_frac <= 0 else min(self.n - 1, max(1, round(self.n * args.baseline_frac)))
        self.scripted = np.arange(self.n) < nb  # the baseline's rows: evaluation only
        self.react = reaction(args, self.n, self.heads, args.seed + 1)
        self.baseline = BossBaseline(self.contract)
        if args.hold_prob > 0:
            hold(self.main.net.actor, self.heads, self.head_names, args.hold_prob, tuple(args.hold_heads.split(",")))
        self.rnorm = RewardNorm(self.n, args.gamma) if args.norm_reward else None
        self.results: dict[str, list] = {MAIN: [], BASELINE: []}
        self.curriculum = Curriculum(args.curriculum_kill, args.curriculum_window) if args.curriculum else None
        self.out = pathlib.Path(args.out)
        (self.out / "checkpoints").mkdir(parents=True, exist_ok=True)
        self.start = 0
        self.fresh: list[int] | None = None  # input columns a transplant added: their running statistics are set from the first rollout
        if args.resume and (self.out / "latest.pt").exists():
            st = torch.load(self.out / "latest.pt", map_location=self.dev, weights_only=False)
            self.main.load(st["main"])
            if self.rnorm is not None and st.get("rnorm"):
                self.rnorm.load(st["rnorm"])
            self.start, self.results = st["update"], st["results"]
            if self.curriculum is not None:
                self.curriculum.stage = st.get("stage", 0)
            log.info("resumed at update %d", self.start)
        elif args.init:  # fine-tuning: another run's weights (a latest.pt's main policy), its update count and statistics left behind
            ck = torch.load(args.init, map_location=self.dev, weights_only=False)
            if ck.get("layout", self.lay) != self.lay:  # boss_pvm1's net into boss_trip's appended layout
                st, self.fresh = transplant(ck["main"]["net"], ck["layout"], self.lay, self.main.net.state_dict())
                self.main.net.load_state_dict(st)
                log.info("weights from %s, carried from %s to %s", args.init, ck["layout"]["obs"], self.lay["obs"])
            else:
                self.main.load(ck["main"])
                log.info("weights from %s", args.init)
            if args.reset_heads:
                reset(self.main.net.actor, self.heads, self.head_names, args.hold_prob, tuple(args.reset_heads.split(",")))
                log.info("heads started again: %s", args.reset_heads)
        self.stage_options()

    def stage_options(self) -> None:
        """The curriculum's stage as the worlds' start for every fight from the next reset on."""
        opts = self.curriculum.options if self.curriculum else None
        if opts is None:
            self.env.reset_args.pop("boss", None)
        else:
            self.env.reset_args["boss"] = opts

    def make_env(self, contract: dict) -> RsSharedVectorEnv:
        env = RsSharedVectorEnv(self.args.urls, self.args.agents, self.args.task, ticks=self.args.ticks, contract=contract, player=self.args.player)
        if getattr(self.args, "general", None):
            env.reset_args["general"] = self.args.general
        if getattr(self.args, "trip", False):
            env.reset_args["trip"] = True
        character(env, self.args)
        for spec in getattr(self.args, "world_general", None) or []:  # W=BOSS: world W's every fight against BOSS
            w, _, boss = spec.partition("=")
            env.world_args[int(w)]["general"] = boss
        return env

    def actions(self, x: np.ndarray, m: np.ndarray, obs: dict, mask: dict) -> tuple[np.ndarray, np.ndarray]:
        """The net's draw for every row, the baseline's choice on its rows (their log probabilities unused)."""
        a, logp = self.main.net.act(self.t(x), self.t(m))
        a, logp = a.cpu().numpy(), logp.cpu().numpy()
        for i in np.flatnonzero(self.scripted):
            a[i] = self.baseline({k: v[i] for k, v in obs.items()}, {k: v[i] for k, v in mask.items()})
        return a, logp

    def record(self, infos: list[dict], ended: np.ndarray) -> None:
        stage = self.curriculum.stage if self.curriculum else 0
        for i in np.flatnonzero(ended):
            fight = infos[i].get("fight")
            if fight:
                self.results[BASELINE if self.scripted[i] else MAIN].append(fight | {"return": infos[i].get("return", 0.0), "stage": stage})
                if self.curriculum is not None and not self.scripted[i]:
                    self.curriculum.add(bool(fight["killed"]))

    def start_columns(self, x: np.ndarray) -> None:
        """The running normalisers' mean and variance of the [fresh] columns (actor and critic) set from rows [x], once."""
        f = self.fresh
        mean, var = torch.as_tensor(x[:, f].mean(0)), torch.as_tensor(x[:, f].var(0) + 1e-2)
        net = self.main.net
        with torch.no_grad():
            for norm in (net.actor.norm, net.critic_norm):
                norm.mean[f] = mean.to(norm.mean)
                norm.var[f] = var.to(norm.var)
        log.info("the new columns' statistics from %d rows", len(x))
        self.fresh = None

    def save(self, update: int) -> None:
        save_whole({"main": self.main.state(), "rnorm": self.rnorm.state() if self.rnorm else None, "update": update,
                    "stage": self.curriculum.stage if self.curriculum else 0,
                    "results": {k: v[-2000:] for k, v in self.results.items()}, "layout": self.lay, "arch": self.args.arch,
                    "width": self.args.width, "history": 1}, self.out / "latest.pt")

    def save_actor(self, update: int) -> None:
        save_whole({"actor": self.main.net.actor.state_dict(), "layout": self.lay, "arch": self.args.arch, "width": self.args.width,
                    "history": 1, "update": update, "task": self.args.task}, self.out / "checkpoints" / f"u{update:05d}.pt")

    def train(self) -> None:
        args = self.args
        (self.out / "manifest.json").write_text(json.dumps({"task": args.task, "urls": args.urls, "args": vars(args)}, indent=1, default=str))
        if self.start == 0 and args.init:  # the start as a checkpoint: what a fine-tune is measured from
            self.save_actor(0)
        T, N = args.steps, self.n
        obs, info = self.env.reset(seed=args.seed + self.start)
        prev_done = np.zeros(N, bool)
        last_ticks = np.zeros(N)
        t0, total, update = time.perf_counter(), 0, self.start
        while not args.updates or update < args.updates:
            update += 1
            if args.stall_exit > 0:
                faulthandler.dump_traceback_later(args.stall_exit, exit=True)
            tu = time.perf_counter()
            before = len(self.results[MAIN])
            x0 = delayed(self.react, self.main.net, flat(self.contract, obs, info["mask"])[0])
            X = np.zeros((T, N, x0.shape[1]), np.float32); P = np.zeros((T, N, info["privileged"].shape[1]), np.float32)
            M = np.zeros((T, N, sum(self.heads)), np.int8); A = np.zeros((T, N, len(self.heads)), np.int64)
            LP = np.zeros((T, N), np.float32); R = np.zeros((T, N), np.float32)
            TE = np.zeros((T, N), bool); TR = np.zeros((T, N), bool); OWN = np.zeros((T, N), bool)
            for t in range(T):
                x, m = flat(self.contract, obs, info["mask"])
                x = delayed(self.react, self.main.net, x)
                acts, logp = self.actions(x, m, obs, info["mask"])
                X[t], P[t], M[t], A[t], LP[t] = x, info["privileged"], m, acts, logp
                OWN[t] = ~prev_done & ~self.scripted  # a reset's step (its action ignored) and the baseline's are not trained on
                obs, rew, term, trunc, info = self.env.step(acts if self.react is None else self.react.send(acts))
                rew, term, trunc = timeout_as_loss(rew, term, trunc, args.timeout_loss)
                if args.time_price:
                    rew, last_ticks = priced(rew, (term | trunc) & ~prev_done, info["infos"], last_ticks, args.time_price, args.time_budget)
                    term, trunc = term | trunc, np.zeros_like(trunc)  # the budget's end is the trip's end: not bootstrapped
                if args.prayer_reward or args.damage_scale or args.taken_scale:
                    rew = rew + dense(info["infos"], args.prayer_reward, args.damage_scale, args.taken_scale)
                R[t], TE[t], TR[t] = rew, term, trunc
                self.record(info["infos"], (term | trunc) & ~prev_done)
                if self.react is not None:  # an ended fight's, and a reset step's (chosen on the last fight's end), clicks never land
                    self.react.reset(np.flatnonzero(prev_done | term | trunc))
                prev_done = term | trunc
            total += T * N
            if self.fresh is not None:  # the transplanted net's new columns: their statistics from this rollout, not N(0, 1) under the old count
                self.start_columns(X[OWN])
            if self.rnorm is not None:
                R = self.rnorm(R, TE | TR)
            with torch.no_grad():
                V = self.main.net.value(self.t(X.reshape(T * N, -1)), self.t(P.reshape(T * N, -1))).cpu().numpy().reshape(T, N)
                xl = delayed(self.react, self.main.net, flat(self.contract, obs, info["mask"])[0])
                last = self.main.net.value(self.t(xl), self.t(info["privileged"].astype(np.float32))).cpu().numpy()
            ADV = gae(R, V, last, TE, TR, args.gamma, args.lam)
            st = self.update(self.main, X[OWN], P[OWN], M[OWN], A[OWN], LP[OWN], ADV[OWN], (ADV + V)[OWN], X[OWN], np.zeros(int(OWN.sum()), bool))
            self.main.adapt(update, st.get("ent"))
            if update % args.ckpt_every == 0:
                self.save_actor(update)
            stage = self.curriculum.stage if self.curriculum else 0
            staged = {k: [r for r in v if r.get("stage", 0) == stage] for k, v in self.results.items()}  # this stage's fights
            now = {k: v[-args.window:] for k, v in staged.items()}
            row = {"update": update, "time": round(time.time()), "ent_coef": round(self.main.ent_coef, 5), "stage": stage,
                   "steps_per_s": round(T * N / (time.perf_counter() - tu)), "steps_per_s_all": round(total / (time.perf_counter() - t0)), **st,
                   MAIN: summary(now[MAIN]), BASELINE: summary(now[BASELINE]),
                   # the fights this update ended, beside the window: a window of --window long episodes spans dozens of
                   # updates and held caves-jad-5's u11-u21 kills to u61, read as 7% kills a policy no longer made
                   f"{MAIN}_update": summary(self.results[MAIN][before:])}
            if self.rnorm is not None:  # the reward normaliser's return deviation: a death priced too dear blows it up (boss-hour-5)
                row["ret_std"] = round(float(np.sqrt(self.rnorm.var)), 4)
            if any(r.get("general") for r in now[MAIN]):  # boss_gwd: each general's own last --window fights too
                row |= {f"{MAIN}_by": by_general(staged[MAIN], args.window), f"{BASELINE}_by": by_general(staged[BASELINE], args.window)}
            with open(self.out / "metrics.jsonl", "a") as f:
                f.write(json.dumps(row) + "\n")
            log.info("%s", json.dumps(row))
            if self.curriculum is not None and self.curriculum.advance():
                # every world's fights start over at the next stage (the rollout's last fights were bootstrapped above)
                log.info("curriculum: stage %d %s at update %d", self.curriculum.stage, self.curriculum.options, update)
                self.stage_options()
                obs, info = self.env.reset(seed=args.seed + update)
                prev_done = np.zeros(N, bool)
            if update % args.save_every == 0 or update == args.updates:
                self.save(update)
        self.env.close()


def safe(contract: dict, obs: dict, mask: dict) -> bool:
    """Whether the fight seat's opt-in scripted escape (rs_rl.fight.escape_now, fight's `escape`) teleports this row out now."""
    from .fight import escape_now
    return escape_now(obs, mask, next(e["columns"] for e in contract["observation"] if e["name"] == "self"))


def character(env: RsSharedVectorEnv, args: argparse.Namespace) -> None:
    """The fights' character on [env]'s resets: --familiar (a key or weights), --account (env_reset's account: JSON, or
    @file), --attack-speed (the player's swing speed, the live world's 2)."""
    if getattr(args, "familiar", None):
        env.reset_args["familiar"] = args.familiar
    if getattr(args, "account", None):
        a = args.account
        env.reset_args["account"] = json.loads(pathlib.Path(a[1:]).read_text() if a.startswith("@") else a)
    if getattr(args, "attack_speed", None):
        env.reset_args["attack_speed"] = args.attack_speed


def rate_baseline(args: argparse.Namespace) -> dict:
    """[args.rate_baseline] episodes of BossBaseline on every row: its results, and the env's steps a second."""
    full = load_contract()
    contract = for_task(full, args.task)
    env = RsSharedVectorEnv(args.urls, args.agents, args.task, ticks=args.ticks, contract=full, player=args.player)
    if args.general:
        env.reset_args["general"] = args.general
    if args.trip:
        env.reset_args["trip"] = True
    character(env, args)
    bot = BossBaseline(contract)
    obs, info = env.reset(seed=args.seed)
    prev, rs, steps, t0 = np.zeros(env.num_envs, bool), [], 0, time.perf_counter()
    while len(rs) < args.rate_baseline:
        acts = np.stack([bot({k: v[i] for k, v in obs.items()}, {k: v[i] for k, v in info["mask"].items()}) for i in range(env.num_envs)])
        obs, _, term, trunc, info = env.step(acts)
        steps += env.num_envs
        for i in np.flatnonzero((term | trunc) & ~prev):
            if info["infos"][i].get("fight"):
                rs.append(info["infos"][i]["fight"] | {"return": info["infos"][i].get("return", 0.0)})
        prev = term | trunc
    wall = time.perf_counter() - t0
    env.close()
    out = summary(rs) | {"steps_per_s": round(steps / wall, 1), "episodes_per_s": round(len(rs) / wall, 3), "worlds": len(args.urls)}
    return out | ({"by_general": by_general(rs, len(rs))} if any(r.get("general") for r in rs) else {})


TICKS_AN_HOUR = 6000  # 0.6 s a game tick


def entrant(spec: str, task: str) -> tuple[str, str, str]:
    """An --eval entrant, NAME=CHECKPOINT[@TASK], NAME=w:BOT.py[@TASK] (a written bot) or baseline[@TASK]: its name,
    checkpoint ('' for the baseline), task."""
    head, _, t = spec.partition("@")
    name, _, path = head.partition("=")
    return name, path, t or task


def written_policy(path: str, contract: dict) -> tuple[Callable, Written]:
    """A written bot (rs_rl.written's file, agent.pkbot's for bossing) as an --eval policy: each row's observation and
    masks as lists by entry and head name, in its own child process; a tick it fails plays every head's 0."""
    heads = [h["name"] for h in contract["actions"]["heads"]]
    bot = Written(pathlib.Path(path), len(heads))

    def policy(obs: dict, mask: dict) -> np.ndarray:
        rows = range(len(mask[heads[0]]))
        return bot.act([{k: np.asarray(v[i]).tolist() for k, v in obs.items()} for i in rows],
                       [{h: np.asarray(mask[h][i]).tolist() for h in heads} for i in rows])
    return policy, bot


def eval_env(args: argparse.Namespace, task: str, full: dict):
    """--eval's env: the play-area worlds, or with --kernel the kernel's copy of the fight (boss_graardor only)."""
    if not args.kernel:
        return RsSharedVectorEnv(args.urls, args.agents, task, ticks=args.ticks, contract=full, player=args.player)
    from .kernel import KernelBossEnv
    return KernelBossEnv(args.agents, task, contract=full)


def evaluate(args: argparse.Namespace) -> None:
    """--eval: each entrant fights each boss of --bosses it knows (its space's `general` entry) exactly one fight a row
    (worlds x --agents rows, the number decided before the run: rows that end first play on unrecorded until the last
    ends, so a short fight is not counted more often than a long one), every boss from the same seed. Each fight's
    info.fight, with its entrant, task and boss, goes to <out>/fights.jsonl. The policy draws from its distribution, as it
    plays in training."""
    out = pathlib.Path(args.out); out.mkdir(parents=True, exist_ok=True)
    full = load_contract()
    if args.device == "cuda":  # unified memory: an overshoot would take the host's RAM
        torch.cuda.set_per_process_memory_fraction(min(1.0, args.mem_cap_gb * 2 ** 30 / torch.cuda.get_device_properties(0).total_memory))
    for spec in args.eval:
        name, path, task = entrant(spec, args.task)
        contract = for_task(full, task)
        known = {c for e in contract["observation"] if e["name"] == "general" for c in e["columns"]} or {"graardor"}  # `boss`: Graardor's own
        bot = None
        if path.startswith("w:"):
            policy, bot = written_policy(path[2:], contract)
        elif path:
            entity = entity_checkpoint(path, contract, args.device)
            if entity is not None:  # the combat network: the eval's delay and the clicks on their way, read from react
                def policy(obs, mask, entity=entity):
                    return entity(obs, mask, react)
            else:
                net = eval_actor(torch.load(path, map_location="cpu", weights_only=False), layout(contract))
                def policy(obs, mask, net=net):
                    x, m = flat(contract, obs, mask)
                    return net.act(torch.from_numpy(delayed(react, net, x)), torch.from_numpy(m))[0].numpy()
        else:
            scripted = BossBaseline(contract)
            policy = lambda obs, mask: np.stack([scripted({k: v[i] for k, v in obs.items()}, {k: v[i] for k, v in mask.items()})  # noqa: E731
                                                 for i in range(len(mask["attack"]))])
        env = eval_env(args, task, full)
        react = None
        if args.trip:
            env.reset_args["trip"] = True
        if args.room > 1:  # R41's rooms: each room's first row is its leader, the rest its members (env_reset's room)
            env.reset_args["room"] = args.room
        if args.team > 1:  # boss_team: each --team rows a team in one instance, every seat's first episode recorded (its `team`)
            env.reset_args["room"] = args.team
        if args.boss_kit:
            env.reset_args["boss_kit"] = args.boss_kit
        if args.one_trip:  # an hour task's first trip only (env_reset's one_trip): Corp's rooms on boss_seat_hour
            env.reset_args["one_trip"] = True
        character(env, args)
        for boss in args.bosses.split(","):
            if boss not in known:
                continue
            env.reset_args["general"] = boss
            obs, info = env.reset(seed=args.seed)
            n = env.num_envs
            react = reaction(args, n, [h["n"] for h in contract["actions"]["heads"]], args.seed)
            prev, seen, t0 = np.zeros(n, bool), np.zeros(n, bool), time.perf_counter()
            # a room's members fight beside its leader, unrecorded: their deaths while its trip lasts go on its row (its own
            # dealt_own over its dealt_boss, the room's whole damage, is its share)
            member = np.arange(n) % args.room != 0
            seen |= member
            member_deaths = np.zeros(n, int)
            kills, ticks = np.zeros(n, int), np.zeros(n, int)  # --safety: the trip so far, for an escape's row
            food = np.zeros(n)  # the food left (the self entry's share of the kit's) at the step before the trip's end
            taken: list[dict] = [{} for _ in range(n)]  # the trip's info.taken_by so far: [hit, swings] by source, style, overhead
            col = {e["name"]: {c: k for k, c in enumerate(e["columns"])} for e in contract["observation"]}
            with torch.no_grad(), open(out / "fights.jsonl", "a") as f, open(out / "trace.jsonl", "a") if args.trace else nullcontext() as tr:
                while not seen.all():
                    act = policy(obs, info["mask"])
                    if args.safety:  # the fight seat's opt-in scripted escape (rs_rl.fight.escape_now), as a seat with `escape` plays
                        for i in np.flatnonzero(~seen):
                            if safe(contract, {k: v[i] for k, v in obs.items()}, {k: v[i] for k, v in info["mask"].items()}):  # the trip ends as the seat's does: out by teleport, its kills so far, no death
                                seen[i] = True
                                f.write(json.dumps({"entrant": name, "task": task, "boss": boss, "row": int(i), "kills": int(kills[i]),
                                                    "killed": bool(kills[i]), "died": False, "ended": "escaped", "ticks": int(ticks[i]),
                                                    "trip": bool(args.trip), "food_used": 0, "doses_used": 0, "gp_lost": 0,
                                                    "food_left": round(float(food[i]), 3), "taken_by": taken[i]}) + "\n")
                                env.done[i] = True  # the row starts over on the next step, unrecorded
                    obs, _, term, trunc, info = env.step(act if react is None else react.send(act))
                    for i in range(n):
                        m = info["infos"][i]
                        kills[i] = 0 if prev[i] else kills[i] + int((m.get("parts") or {}).get("kill", 0) > 0)
                        ticks[i] = int(m.get("ticks") or 0)
                        if prev[i]:
                            taken[i] = {}
                        for k, (hit, swings) in (m.get("taken_by") or {}).items():
                            was = taken[i].get(k, (0, 0))
                            taken[i][k] = [was[0] + hit, was[1] + swings]
                    for i in range(min(args.trace, n)):
                        if not seen[i] and not prev[i]:
                            tr.write(json.dumps({"entrant": name, "boss": boss, "row": i} | step_trace(obs, info["infos"][i], col, i)) + "\n")
                    for i in np.flatnonzero((term | trunc) & ~prev & member):
                        fight, lead = info["infos"][i].get("fight") or {}, i - i % args.room
                        if not seen[lead] or (term | trunc)[lead] and not prev[lead]:  # its leader's trip still on (or ending with it)
                            member_deaths[lead] += bool(fight.get("died"))
                    for i in np.flatnonzero((term | trunc) & ~prev & ~seen):
                        fight = info["infos"][i].get("fight")
                        if fight:
                            seen[i] = True
                            room = {"room": args.room, "member_deaths": int(member_deaths[i])} if args.room > 1 else {}
                            f.write(json.dumps({"entrant": name, "task": task, "boss": boss, "row": int(i), "food_left": round(float(food[i]), 3), "taken_by": taken[i]} | room | fight) + "\n")
                    if react is not None:
                        react.reset(np.flatnonzero(prev | term | trunc))
                    prev = term | trunc
                    if "food" in col["self"]:
                        food = np.where(prev, food, obs["self"][:, col["self"]["food"]])
            log.info("eval %s %s: %d fights in %.0f s", name, boss, n, time.perf_counter() - t0)
        env.close()
        if bot is not None:  # what a written bot's author is told of its failed ticks (agent.pkbot)
            bot.close()
            with open(out / "written.jsonl", "a") as f:
                f.write(json.dumps({"entrant": name, "failures": bot.failures, "error": bot.error}) + "\n")


# What a trace keeps of a step (--trace): these self columns, and these of the boss's (the npcs entry's boss_)
TRACE_SELF = ("hitpoints", "prayer", "attacking", "target_boss", "free_slots", "food", "prayer_doses", "brew_doses", "restore_doses",
              "ranged_boost", "attack_boost", "strength_boost", "x", "y", "moving", "protect_magic", "protect_missiles", "protect_melee")
TRACE_BOSS = ("alive", "distance", "in_range", "in_reach", "attacking_me", "swung")


def step_trace(obs: dict, info: dict, col: dict, i: int) -> dict:
    """Row [i]'s step for a trace: what it did (info.did) and what it saw of itself and the boss."""
    out = {"did": info.get("did"), "ticks": info.get("ticks")}
    out |= {c: round(float(obs["self"][i][col["self"][c]]), 3) for c in TRACE_SELF if c in col["self"]}
    out |= {f"boss_{c}": round(float(obs["npcs"][i][col["npcs"][f"boss_{c}"]]), 3) for c in TRACE_BOSS if f"boss_{c}" in col["npcs"]}
    return out


def entity_checkpoint(path: str, contract: dict, device: str = "cpu"):
    """The combat network (an entity checkpoint) as [contract]'s policy on [device] (rs_rl.unified.EntityPolicy), or None
    for any other checkpoint."""
    if torch.load(path, map_location="cpu", weights_only=False).get("arch") != "entity":
        return None
    from .unified import entity_policy
    return entity_policy(path, contract, device)


def eval_actor(ck: dict, lay: dict) -> torch.nn.Module:
    """A checkpoint's actor for [lay]: as it was saved, or carried into an appended layout (transplant: a boss_hour
    checkpoint from before its bank entry plays the hour as it did, the new columns' weights 0)."""
    if ck.get("layout") in (None, lay) or ck.get("arch") != "macro" or (ck["layout"].get("reaction") and ck["layout"] == lay | {"reaction": ck["layout"]["reaction"]}):
        return load_actor(ck, lay)[0]
    if ck["layout"].get("reaction"):  # it reads its delay and clicks on their way after the new layout's observation
        lay = lay | {"reaction": ck["layout"]["reaction"]}
    net = build("macro", lay, 1, int(ck.get("width", 512)))
    st, _ = transplant({f"actor.{k}": v for k, v in ck["actor"].items()}, ck["layout"], lay, net.state_dict())
    net.load_state_dict(st)
    return net.eval()


def efficiency(rs: list[dict], reps: int = 2000, seed: int = 0) -> dict:
    """A cell of the boss table from its episodes (one fight, or a trip of fights back to back on one inventory): kills an
    episode (a trip's headline, with its median), kills an hour of fight time (game ticks), deaths an episode, supplies
    (food and doses) a kill, each with a 95% bootstrap interval over the episodes, and ticks a kill; where the episodes
    carry the coins (a trip's drop_gp and gp_lost), net coins an episode in millions: its kills at the boss's mean drop
    less what its deaths lost."""
    k = np.array([r.get("kills", int(r["killed"])) for r in rs], float); d = np.array([r["died"] for r in rs], float)
    t = np.array([r["ticks"] for r in rs], float); s = np.array([r["food_used"] + r["doses_used"] for r in rs], float)
    stats = {"kills": lambda i: k[i].mean(), "kills_h": lambda i: TICKS_AN_HOUR * k[i].sum() / max(t[i].sum(), 1),
             "death": lambda i: d[i].mean(), "supplies_kill": lambda i: s[i].sum() / max(k[i].sum(), 1)}
    if all("drop_gp" in r for r in rs):
        net = np.array([(r.get("kills", int(r["killed"])) * r["drop_gp"] - r.get("gp_lost", 0)) / 1e6 for r in rs], float)
        stats["net_m"] = lambda i: net[i].mean()
    rng = np.random.default_rng(seed)
    draws = [rng.integers(0, len(rs), len(rs)) for _ in range(reps)]
    everyone = np.arange(len(rs))
    out = {"fights": len(rs), "trip": bool(rs[0].get("trip")), "kill": round(float((k > 0).mean()), 3), "kills_median": float(np.median(k)),
           "ticks_kill": round(float(t[k > 0].sum() / k.sum()), 1) if k.any() else None}
    for key, f in stats.items():
        b = np.array([f(i) for i in draws])
        out[key] = [round(float(f(everyone)), 3), round(float(np.quantile(b, 0.025)), 3), round(float(np.quantile(b, 0.975)), 3)]
    return out


def table(rs: list[dict]) -> list[dict]:
    """The boss table: one row an entrant and boss, from --eval's fights; a boss_trip entrant by its familiar too (name+yak),
    a seat table's by its account (name@owner)."""
    cells: dict[tuple[str, str, bool], list[dict]] = {}
    for r in rs:
        who = r["entrant"] + (f"+{r['familiar']}" if r.get("familiar") else "") + (f"@{r['account']}" if r.get("account") else "")
        cells.setdefault((r["boss"], who, bool(r.get("trip"))), []).append(r)
    kind = lambda e: "scripted" if e.split("+")[0] == "baseline" else "written bot" if e.startswith("w:") else "rl"  # noqa: E731
    return [{"boss": b, "entrant": e, "kind": kind(e)} | efficiency(v) for (b, e, _), v in sorted(cells.items())]


def show(rows: list[dict]) -> str:
    """The table as text, one line a row."""
    fmt = lambda c: f"{c[0]:.2f} [{c[1]:.2f}, {c[2]:.2f}]"  # noqa: E731
    lines = [f"{'boss':<9} {'entrant':<16} {'kind':<8} {'n':>4} {'kills/ep [95%] med':<24} {'kills/h [95%]':<22} {'death [95%]':<20} {'supplies/kill [95%]':<22} ticks/kill"
             + ("  net coins/ep (m) [95%]" if any("net_m" in r for r in rows) else "")]
    for r in rows:
        dth = r["death"]
        lines.append(f"{r['boss']:<9} {r['entrant']:<16} {r['kind']:<8} {r['fights']:>4} {fmt(r['kills']) + f' {r["kills_median"]:g}':<24} {fmt(r['kills_h']):<22} "
                     f"{dth[0]:.3f} [{dth[1]:.3f}, {dth[2]:.3f}]{'':<3} {fmt(r['supplies_kill']):<22} {r['ticks_kill']}" + (f"  {fmt(r['net_m'])}" if "net_m" in r else ""))
    return "\n".join(lines)


# Student's t at 97.5% by degrees of freedom: a 95% interval over a handful of seeds
T975 = {1: 12.706, 2: 4.303, 3: 3.182, 4: 2.776, 5: 2.571, 6: 2.447, 7: 2.365, 8: 2.306, 9: 2.262, 10: 2.228}


def run_result(run: pathlib.Path, window: int = 200) -> dict:
    """One run's result for a seeds comparison (R7): kills an hour of fight time over its policy's last [window] fights
    (latest.pt's results), its kill rate there, and the first update whose logged kill rate passed 50%."""
    st = torch.load(run / "latest.pt", map_location="cpu", weights_only=False)
    rs = st["results"][MAIN][-window:]
    rows = [json.loads(line) for line in (run / "metrics.jsonl").read_text().splitlines() if line.strip()]
    half = next((r["update"] for r in rows if (r.get(MAIN) or {}).get("kill", 0) >= 0.5), None)
    return {"run": run.name, "update": st["update"], "fights": len(rs), "kills_h": TICKS_AN_HOUR * sum(r.get("kills", int(r["killed"])) for r in rs) / max(sum(r["ticks"] for r in rs), 1),
            "kill": float(np.mean([r["killed"] for r in rs])), "kills": float(np.mean([r.get("kills", int(r["killed"])) for r in rs])), "half_at": half}


def difference(a: list[float], b: list[float]) -> tuple[float, float, float]:
    """mean(b) - mean(a) over independent seeds, with a 95% pooled-variance t interval (df = len(a) + len(b) - 2)."""
    a, b = np.asarray(a, float), np.asarray(b, float)
    df = len(a) + len(b) - 2
    sp = np.sqrt(((len(a) - 1) * a.var(ddof=1) + (len(b) - 1) * b.var(ddof=1)) / df)
    d, h = b.mean() - a.mean(), T975[df] * sp * np.sqrt(1 / len(a) + 1 / len(b))
    return float(d), float(d - h), float(d + h)


def parser() -> argparse.ArgumentParser:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--urls", nargs="+", default=[], help="the play-area worlds (gwd-bandos; boss_gwd: the four chambers; boss_pvm: the eight areas)")
    ap.add_argument("--agents", type=int, default=1, help="players a world, a copy of the chamber each")
    ap.add_argument("--task", default=TASK, help="boss_graardor (the boss space), boss_gwd (one of the four generals each fight) or a general's own")
    ap.add_argument("--general", default=None, help="boss_gwd: every fight against this general (env_reset's general)")
    ap.add_argument("--player", default="boss")
    ap.add_argument("--out", default="out")
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--arch", default="macro", choices=["macro"], help="the macro space's net (NetMacro)")
    ap.add_argument("--width", type=int, default=512)
    ap.add_argument("--ticks", type=int, default=1, help="ticks a step")
    ap.add_argument("--delay", type=int, default=0, help="every click lands this many ticks after its observation (reaction(): 1 is a real-time seat's)")
    ap.add_argument("--reaction-ms", type=float, default=0.0, help="a click delay drawn each fight (rs_rl.latency; 800: 0 ticks 26%%, 1 65%%, 2 9%%), the net "
                    "reading it and its clicks on their way (the duels' recipe); 0: off")
    ap.add_argument("--reaction-jitter", type=float, default=0.35, help="the delay's lognormal sigma")
    ap.add_argument("--reaction-cap", type=int, default=3, help="the most ticks a delay takes (and the clicks on their way the net reads)")
    ap.add_argument("--steps", type=int, default=512, help="steps per env per update")
    ap.add_argument("--updates", type=int, default=0, help="the update to stop at (0: never)")
    ap.add_argument("--lr", type=float, default=3e-4)
    ap.add_argument("--gamma", type=float, default=0.995)
    ap.add_argument("--lam", type=float, default=0.95)
    ap.add_argument("--clip", type=float, default=0.2)
    ap.add_argument("--vf", type=float, default=0.5)
    ap.add_argument("--ent", type=float, default=0.01)
    ap.add_argument("--ent-final", type=float, default=None)
    ap.add_argument("--ent-updates", type=int, default=1000)
    ap.add_argument("--ent-target", type=float, default=None)
    ap.add_argument("--ent-adapt", type=float, default=0.05)
    ap.add_argument("--epochs", type=int, default=1)
    ap.add_argument("--minibatch", type=int, default=2048)
    ap.add_argument("--norm-reward", action="store_true")
    ap.add_argument("--timeout-loss", type=float, default=0.0,
                    help="a fight that runs out of ticks ends as a loss of this much (and is not bootstrapped): 0 leaves it truncated")
    ap.add_argument("--time-price", type=float, default=0.0, help="kills a tick (priced(): 1/400 is boss_hour's HOUR_TICK): each "
                    "tick costs it, and an episode ended without its kill pays the rest of --time-budget too; its end is terminal")
    ap.add_argument("--time-budget", type=int, default=1500, help="--time-price: the episode's ticks (the task's budget: jad 1500)")
    ap.add_argument("--prayer-reward", type=float, default=0.0, help="dense: +this x each swing at the player met by the right "
                    "overhead, - one not, each by its attacker's max hit / 99 (Naton1's prayer term for a boss)")
    ap.add_argument("--damage-scale", type=float, default=0.0, help="dense: +this x the share of the boss's hitpoints dealt (beside the world's 0.25)")
    ap.add_argument("--taken-scale", type=float, default=0.0, help="dense: -this x the hitpoints taken / 99")
    ap.add_argument("--curriculum", action="store_true", help="fights start easier (STAGES) and harden as the kill rate rises; the last stage is the real fight")
    ap.add_argument("--curriculum-kill", type=float, default=0.5, help="the policy's kill rate over a stage's last --curriculum-window fights that passes it")
    ap.add_argument("--curriculum-window", type=int, default=400)
    ap.add_argument("--hold-prob", type=float, default=0.0, help="at init, each --hold-heads head keeps what is under way with at least this probability (0: uniform)")
    ap.add_argument("--ent-floor", default="", help="head=entropy,...: each head's mean entropy held up to that (a hinge in the loss), so a rarely drawn option is not shut (boss-hour-6's leave: 0 by update 26)")
    ap.add_argument("--reset-heads", default="", help="with --init: these heads' last layers started again (held at --hold-prob): a carried head learnt shut explores again")
    ap.add_argument("--hold-heads", default="move", help="the heads --hold-prob holds (comma-separated, of HOLD): the move alone measured best, holding the overhead too kept the policy from learning to switch it (prayer correctness 0.51 against 0.60)")
    ap.add_argument("--baseline-frac", type=float, default=0.125, help="rows the scripted baseline plays (evaluation only)")
    ap.add_argument("--window", type=int, default=200, help="episodes the logged rates are over")
    ap.add_argument("--ckpt-every", type=int, default=25)
    ap.add_argument("--save-every", type=int, default=10)
    ap.add_argument("--resume", action="store_true")
    ap.add_argument("--stall-exit", type=float, default=900)
    ap.add_argument("--device", default="cpu")
    ap.add_argument("--mem-cap-gb", type=float, default=4.0, help="--eval on cuda: the GPU memory this process may take")
    ap.add_argument("--threads", type=int, default=4)
    ap.add_argument("--rate-baseline", type=int, default=0, help="play this many baseline episodes on every row, print, exit")
    ap.add_argument("--eval", nargs="+", default=None, help="the boss table's fights: entrants NAME=CHECKPOINT[@TASK] or baseline[@TASK], "
                    "one fight a row against each of --bosses, to <out>/fights.jsonl; exit")
    ap.add_argument("--trip", action="store_true", help="trips (env_reset's trip): fights back to back on one inventory until a death or "
                    "Boss.TRIP ticks, the return each kill; with it --timeout-loss should be 0 (a trip out of ticks is its end, not a loss)")
    ap.add_argument("--init", default=None, help="a run's latest.pt to start from (fine-tuning: its main policy, nothing else; "
                    "a boss_pvm1 net into boss_trip carried over by transplant)")
    ap.add_argument("--world-general", nargs="+", default=None, metavar="W=BOSS", help="training: world W (its index in --urls) fights "
                    "only BOSS (env_reset's general there), the others their task's draw: more of one boss's fights in the rollouts")
    ap.add_argument("--trace", type=int, default=0, help="--eval: every step of the first this many rows of each boss to <out>/trace.jsonl")
    ap.add_argument("--familiar", default=None, help="boss_trip: every trip's familiar (env_reset's familiar: yak, unicorn, none, or weights none=0.7,yak=0.15,unicorn=0.15); default drawn")
    ap.add_argument("--account", default=None, help="env_reset's account, JSON or @file: levels, gear, supplies, a worn gear and pack, or {\"draw\": true} (a seat-like character each episode)")
    ap.add_argument("--safety", action="store_true", help="--eval: the fight seat's opt-in scripted escape (rs_rl.fight.escape_now) on every step, its escape ending the trip with its kills so far")
    ap.add_argument("--attack-speed", type=float, default=None, help="the player's attack speed (env_reset's attack_speed; the live world's player_attack_speed is 2)")
    ap.add_argument("--bosses", default="graardor,zilyana,kreearra,kril,kq,dks,mole,chaos", help="--eval's bosses (env_reset's general)")
    ap.add_argument("--room", type=int, default=1, help="--eval: players a chamber (R41's rooms check, env_reset's room): rows 0..room-1 "
                    "fight one chamber, the first the leader whose trip is recorded (its row: dealt_own, its members' deaths); the "
                    "others members, back at the door as they end, unrecorded")
    ap.add_argument("--team", type=int, default=1, help="--eval on a boss_team task: seats a team (env_reset's room), every seat recorded")
    ap.add_argument("--boss-kit", default="", help="--eval: every fight's kit at this tier (env_reset's boss_kit: budget, mid, bis, max; default the boss's own)")
    ap.add_argument("--one-trip", action="store_true", help="--eval on an hour task (boss_seat_hour: Corp, the Kings, KBD): each row one "
                    "trip from the door, ended by its leave or death (env_reset's one_trip)")
    ap.add_argument("--kernel", action="store_true", help="--eval in the kernel's copy of the fight (boss_graardor), no worlds; rs_rl.caves --task zuk: train in the kernel's TzKal-Zuk")
    ap.add_argument("--table", nargs="+", type=pathlib.Path, default=None, help="print the boss table from these fights.jsonl files; exit")
    ap.add_argument("--seeds-window", type=int, default=200, help="--seeds: each run's last this many policy episodes")
    ap.add_argument("--seeds", nargs=2, default=None, metavar="ARM=RUN,RUN,...", help="R7: two arms' runs (independent seeds); "
                    "each run's result and the second arm's minus the first's with a 95%% t interval over the seeds; exit")
    return ap


def main() -> None:
    args = parser().parse_args()
    if args.table:
        rows = table([json.loads(line) for p in args.table for line in p.read_text().splitlines() if line.strip()])
        print(show(rows))
        return
    if args.seeds:
        arms = [(s.partition("=")[0], [run_result(pathlib.Path(p), args.seeds_window) for p in s.partition("=")[2].split(",")]) for s in args.seeds]
        for arm, rs in arms:
            for r in rs:
                print(json.dumps({"arm": arm} | r))
        for key in ("kills", "kills_h", "kill"):
            d, lo, hi = difference([r[key] for r in arms[0][1]], [r[key] for r in arms[1][1]])
            print(f"{key}: {arms[1][0]} - {arms[0][0]} = {d:.3f} [{lo:.3f}, {hi:.3f}] (95% t, {len(arms[0][1])}+{len(arms[1][1])} seeds)")
        return
    args.spr, args.kick = 0.0, 0.0  # rs_rl.duel's update reads them
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s")
    torch.set_num_threads(args.threads)
    torch.backends.mkldnn.enabled = False  # as the duel trainer's: oneDNN costs this host's cpu about 1 ms a linear
    if args.rate_baseline:
        print(json.dumps(rate_baseline(args)))
        return
    if args.eval:
        evaluate(args)
        return
    BossTrainer(args).train()


if __name__ == "__main__":
    main()
