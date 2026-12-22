"""The fast combat kernel (rl/kernel, Rust): the duel stepped beside the network, thousands of fights a call, in
place of a pool world's HTTP steps.

KernelDuelEnv has RsSharedVectorEnv's interface as the trainers' duel groups use it (reset, step, next-step autoreset
by pair, the same observation entries, masks and info arrays from the contract), so a network moves between a world
and the kernel unchanged. The kernel is held to the engine by golden files the server's own test writes
(rl/kernel/tests/golden; `cargo test` replays them) and, while pool worlds stand, by rl/tests/test_kernel.py against a
world.

The library is built where it runs: `cargo build --release` in rl/kernel (the pool's containers see rl/ as /rl, so a
build on the host is the trainers' too); load() builds it when cargo is on the path and it is missing or older than
its sources (a pushed tree keeps the build it had), and refuses a stale one without cargo.

What it plays: duel_macro_mixed's four builds (drawn or fixed by `kits`), attack speed and forced engagement as
env_reset takes them, and env_reset's `scripted` sides (the Duel Arena bots and the maxed main, platform.rl.Scripted:
a pair's second side, its row and masks left at zero, info.scripted saying what it drew). Not yet: the duel_step space.
KernelJadEnv plays pvm_survival's jad and KernelBossEnv boss_graardor (General Graardor and his sergeants), each in its
task's own space.

reset_args' `drill` starts every fight from a chosen state, which the engine's duel has no option for (the kernel's
own): {"hp": [a, b], "prayer": [a, b]} each side's hitpoints and prayer as a share of its own (0: full), "no_food" the
second side without food, "hit_scale" its hits scaled (0: it cannot hurt), "frozen" the second side frozen that many
ticks at each fight's start (R24). A fixed opponent is `scripted`'s own
{role, competence, maxed}, as the engine's. reset_args' `venge` opens the venge head (R31: Vengeance, as env_reset's
venge); info columns 16-19 are each side's step of it (casts, casts its own swing hid, the opponent's specials at it,
those while its Vengeance was on). reset_args' `clicks` is env_reset's (R33): each side's clicks a tick, an int or
[lo, hi] drawn per fight and side; the row's clicks entry says the budget and the clicks carried.

Any gear: reset_args' `gear` (GEARS) draws each side with no kit of its own from the wide gear draw ("wide": the
table's kits, the Duel Arena bots' dresses, kits with pieces swapped and the main kit in tier-90 gear; "held":
loadouts with the held-out pieces;
"bots": a bot's dress), the kernel's own; a `kits` entry "wide", "held" or "bots" draws that side so whatever `gear`
says, and an entry that is a loadout's text (rs_kernel::duel::gear's, env_reset's) fixes that side to it. The row's
gear entry says what a loadout carries and faces. reset_args' `arms` (as env_reset's) opens melee 7-29, mage 3-15
and attack 5: every special and every spell a drawn loadout can hold (the gear draws are drawn for them).
"""
from __future__ import annotations

import ctypes
import pathlib
import shutil
import subprocess
import sys

import gymnasium as gym
import numpy as np

from . import meter
from .env import _next_step, for_task, load_contract, spaces

CRATE = pathlib.Path(__file__).resolve().parents[1] / "kernel"
# the kernel's kit ids (rs_kernel::duel::KIT_NAMES): duel_mixed's four, then R25's (R29: Duel.MORE), fixed to a side by name
KITS = {"pure": 0, "tribrid": 1, "nh": 2, "main": 3, "zerker_budget": 5, "zerker_mid": 6, "zerker_bis": 7, "runepure_budget": 8, "runepure_mid": 9,
        "runepure_bis": 10, "med_budget": 11, "med_mid": 12, "med_bis": 13, "void": 14, "f2p": 15, "nh_dbow": 16,  # nh_dbow: R30 (d)'s (Duel.STACK)
        "cw_runner": 17, "cw_freezer": 18, "cw_ranger": 19, "cw_defender": 20, "cw_tunneler": 21, "cw_catapult": 22, "cw_support": 23,  # R21: Castle Wars' role kits (Castle.ROLES)
        "sc_miner": 24, "sc_woodcutter": 25, "sc_fisher": 26, "sc_hunter": 27, "sc_crafter": 28, "sc_runner": 29, "sc_fighter": 30, "sc_thief": 31, "sc_builder": 32,  # and Stealing Creation's (Sc.ROLES)
        "wide": -2, "held": -3, "bots": -4}  # a side drawn each fight by rs_kernel::duel::gear's WIDE, HELD or BOTS (the duel's; the minigames draw their own)
MIXED = ("pure", "tribrid", "nh", "main")  # the wall's kits, kernel ids 0-3
GEARS = ("table", "wide", "held", "bots")  # reset_args' gear: how a side with no kit is drawn (rs_kernel::duel::gear::draw's modes)
ROLES = ("main", "pure", "tank", "ranger", "mage")
COMPETENCES = ("novice", "average", "skilled", "elite")


def tier_of(text: str | None) -> tuple[str, int, bool, int] | None:
    """A wall tier's kit entry (env_reset's kit or kits entry, rsk_tier's; rs_rl.arena.tier_kit writes it):
    "<kit>;levels=<n>;down=<0|1>;clicks=<n>", its kit one of the wall's four, as (kit, levels lower, a tier down, its own
    clicks a tick, 0 none); None for any other entry."""
    if not text or ";" not in text or text.split(";", 1)[0] not in MIXED:
        return None
    kit, *rest = text.split(";")
    f = dict(x.split("=", 1) for x in rest if "=" in x)
    return kit, int(f.get("levels", 0)), f.get("down", "0") == "1", int(f.get("clicks", 0))


def entry(said) -> int:
    """env_reset's `scripted` entry for one player as the kernel takes it: -1 for none, else role | competence << 3 |
    maxed << 6 (7: drawn each episode) | burst << 7 (R22's knock-out role, the kernel's own: a meleer that holds its
    energy for a special and a granite maul landing on one tick, rs_kernel::scripted::BURST)."""
    if said is None or said is False:
        return -1
    said = {} if said is True else said
    role = ROLES.index(said["role"]) if said.get("role") else 7
    competence = COMPETENCES.index(said["competence"]) if said.get("competence") else 7
    return role | competence << 3 | int(bool(said.get("maxed"))) << 6 | int(bool(said.get("burst"))) << 7
SHAPE = ("protected", "hit_off", "frozen_me", "frozen_opp")


def stale(lib: pathlib.Path, crate: pathlib.Path = CRATE) -> bool:
    """Whether [crate]'s sources changed after [lib] was built from them."""
    built = lib.stat().st_mtime
    return any(f.stat().st_mtime > built for f in [crate / "Cargo.toml", crate / "Cargo.lock", *(crate / "src").rglob("*.rs")] if f.exists())


class Counted(gym.vector.VectorEnv):
    """A kernel env whose games the session's meter counts (rs_rl.meter), where there is one."""

    def _room(self) -> int:
        """The agents that share a game."""
        args = getattr(self, "reset_args", None) or {}
        return max(1, int(getattr(self, "seats", 0) or args.get("room") or (2 if isinstance(self, KernelDuelEnv | KernelFogEnv | KernelBountyEnv) else 1)))

    def __init_subclass__(cls, **kw):
        super().__init_subclass__(**kw)
        if not meter.on():
            return
        own = cls.__dict__
        if "reset" in own:
            def reset(self, *, seed=None, options=None, _plain=own["reset"]):
                meter.begin(self.agents // self._room())
                return _plain(self, seed=seed, options=options)
            cls.reset = reset
        if "tick" in own:
            def tick(self, acts, _plain=own["tick"]):
                room = self._room()
                if again := int((acts.reshape(self.agents // room, -1) < 0).any(1).sum()):  # ended games start over in place
                    meter.begin(again)
                _plain(self, acts)
                meter.count(float((self.term | self.trunc).astype(bool).sum()) / room, self.agents // room)
            cls.tick = tick
        if "close_extras" in own:
            def close_extras(self, _plain=own["close_extras"], **kwargs):
                _plain(self, **kwargs)
                meter.count(0, 0, True)
            cls.close_extras = close_extras


def load() -> ctypes.CDLL:
    """The kernel's library, built first when it is missing or stale and cargo is at hand."""
    name = "librs_kernel.dylib" if sys.platform == "darwin" else "librs_kernel.so"
    lib = CRATE / "target" / "release" / name
    if not lib.exists() and (pathlib.Path(__file__).resolve().parent / name).exists():
        lib = pathlib.Path(__file__).resolve().parent / name  # the academy-league wheel's, built with it
    elif not lib.exists() or stale(lib):
        if shutil.which("cargo") is None:
            why = "older than its sources" if lib.exists() else "not built"
            raise FileNotFoundError(f"{lib} is {why}: cargo build --release in {CRATE}")
        subprocess.run(["cargo", "build", "--release", "--quiet"], cwd=CRATE, check=True)
    k = ctypes.CDLL(str(lib))
    p = ctypes.c_void_p
    k.rsk_new.restype = p
    k.rsk_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, p, ctypes.c_double, ctypes.c_int32, ctypes.c_double, ctypes.c_size_t]
    k.rsk_free.argtypes = [p]
    k.rsk_reset.argtypes = [p] * 7
    k.rsk_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
    k.rsk_restore.argtypes = [p, p]
    k.rsk_scripted.argtypes = [p, p]
    k.rsk_drill.argtypes = [p, ctypes.c_double, ctypes.c_double, ctypes.c_double, ctypes.c_double, ctypes.c_int32, ctypes.c_double]
    for f in (k.rsk_row, k.rsk_masks, k.rsk_info):
        f.restype = ctypes.c_size_t
    if hasattr(k, "rsf_new"):
        k.rsf_new.restype = p
        k.rsf_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, p, ctypes.c_double, ctypes.c_size_t]
        k.rsf_free.argtypes = [p]
        k.rsf_sizes.argtypes = [p]
        k.rsf_reset.argtypes = [p] * 7
        k.rsf_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        k.rsf_drill.argtypes = [p, ctypes.c_uint8]
    if hasattr(k, "rsh_new"):
        k.rsh_new.restype = p
        k.rsh_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, p, ctypes.c_double, ctypes.c_size_t]
        k.rsh_free.argtypes = [p]
        k.rsh_league.argtypes = [p, ctypes.c_int32]
        k.rsh_pay.argtypes = [p, ctypes.c_int32]
        k.rsh_sizes.argtypes = [p]
        k.rsh_reset.argtypes = [p] * 7
        k.rsh_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
    if hasattr(k, "rpt_new"):
        k.rpt_new.restype = p
        k.rpt_new.argtypes = [ctypes.c_size_t, ctypes.c_size_t, ctypes.c_int64, p, ctypes.c_double, ctypes.c_size_t]
        k.rpt_free.argtypes = [p]
        k.rpt_sizes.argtypes = [p]
        k.rpt_reset.argtypes = [p] * 7
        k.rpt_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
    if hasattr(k, "rcl_new"):
        k.rcl_new.restype = p
        k.rcl_new.argtypes = [ctypes.c_size_t, ctypes.c_size_t, ctypes.c_int64, p, ctypes.c_double, ctypes.c_size_t]
        k.rcl_free.argtypes = [p]
        k.rcl_sizes.argtypes = [p]
        k.rcl_reset.argtypes = [p] * 7
        k.rcl_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
    if hasattr(k, "rcw_new"):
        k.rcw_new.restype = p
        k.rcw_new.argtypes = [ctypes.c_size_t, ctypes.c_size_t, ctypes.c_int64, p, p, ctypes.c_double, ctypes.c_int32, ctypes.c_size_t]
        k.rcw_free.argtypes = [p]
        k.rcw_drill.argtypes = [p, ctypes.c_uint8]
        k.rcw_tally.argtypes = [p, p]
        k.rcw_sizes.argtypes = [p]
        k.rcw_reset.argtypes = [p] * 7
        k.rcw_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
    if hasattr(k, "rstc_new"):
        k.rstc_new.restype = p
        k.rstc_new.argtypes = [ctypes.c_size_t, ctypes.c_size_t, ctypes.c_int64, p, p, ctypes.c_double, ctypes.c_int32, ctypes.c_size_t]
        k.rstc_free.argtypes = [p]
        k.rstc_drill.argtypes = [p, ctypes.c_uint8]
        if hasattr(k, "rstc_scripted"):
            k.rstc_scripted.argtypes = [p, p]
        k.rstc_tally.argtypes = [p, p]
        k.rstc_sizes.argtypes = [p]
        k.rstc_reset.argtypes = [p] * 7
        k.rstc_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
    if hasattr(k, "rsw_new"):
        k.rsw_new.restype = p
        k.rsw_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, p, ctypes.c_double, ctypes.c_size_t]
        k.rsw_free.argtypes = [p]
        k.rsw_league.argtypes = [p, ctypes.c_int32]
        k.rsw_pay.argtypes = [p, ctypes.c_int32]
        k.rsw_drill.argtypes = [p, ctypes.c_uint8]
        k.rsw_sizes.argtypes = [p]
        k.rsw_reset.argtypes = [p] * 7
        k.rsw_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
    return k


def _acts(env, acts: np.ndarray, rows: int | None = None) -> tuple:
    """`acts` as a *_step takes them, its pointer and its int32 count (the kernel refuses a count not its own): int32,
    C-contiguous and `rows` (env.agents) x the env's heads, else refused here before the kernel reads past them."""
    shape = (env.agents if rows is None else rows, env.single_action_space.shape[0])
    if acts.dtype != np.int32 or not acts.flags.c_contiguous or acts.shape != shape:
        raise ValueError(f"acts must be C-contiguous int32 {shape}, not {acts.dtype} {acts.shape}")
    return acts.ctypes.data_as(ctypes.c_void_p), acts.size


# the duel engine's kernels by their functions' prefix: rtd_*'s kind (rl/kernel/src/lib.rs duel_fights)
DUEL_KINDS = {"rsk": 0, "rsf": 1, "rsh": 2, "rsw": 3, "rpt": 4, "rcw": 5, "rstc": 6, "rcl": 7}


def kit_ids(kits: list | None, agents: int) -> np.ndarray:
    """An env's kits as its kernel takes them, one an agent: a named kit's id, -1 for none and for a loadout's text
    (seat_loadouts sets those)."""
    return np.array([KITS[k] if k and "=" not in k else -1 for k in (kits or [None] * agents)], np.int8)


def seat_loadouts(lib: ctypes.CDLL, prefix: str, k, kits: list | None, seats: int) -> None:
    """Each agent whose kit is a loadout's text (rs_rl.byok) fixed to it, its levels with it, in a duel-engine kernel of
    games of [seats], before its reset."""
    for a, kit in enumerate(kits or []):
        if kit and "=" in kit:
            lib.rtd_loadout.argtypes = [ctypes.c_int32, ctypes.c_void_p, ctypes.c_size_t, ctypes.c_size_t, ctypes.c_char_p]
            if not lib.rtd_loadout(DUEL_KINDS[prefix], k, a // seats, a % seats, kit.encode()):
                raise ValueError(f"kits[{a}] is no loadout: {kit}")


def pool_text(pool: list) -> bytes:
    """reset_args' pool as its kernel reads it."""
    brackets = pool if isinstance(pool[0], list) else [pool]
    return "\n\n".join("\n".join(e if isinstance(e, str) else "|".join(e) for e in b) for b in brackets).encode()


def rune_saving(lib: ctypes.CDLL, prefix: str, k, share: float | None) -> None:
    """reset_args' rune_saving in a minigame's kernel (a duel's is made with it): the share of casts that use no runes."""
    if share:
        lib.rtd_rune_saving.argtypes = [ctypes.c_int32, ctypes.c_void_p, ctypes.c_double]
        lib.rtd_rune_saving(DUEL_KINDS[prefix], k, float(share))


def staves(lib: ctypes.CDLL, prefix: str, k, on: bool | None) -> None:
    """reset_args' staves, the Bench's: the Ancient book goes out only from a staff that autocasts it."""
    if on:
        lib.rtd_staves.argtypes = [ctypes.c_int32, ctypes.c_void_p]
        lib.rtd_staves(DUEL_KINDS[prefix], k)


def seat_pool(lib: ctypes.CDLL, prefix: str, k, pool: list | None, seed: int) -> None:
    """reset_args' pool: the loadouts every game draws its seats' from, each game from a generator of its own (a kit the
    env fixes stays fixed). A list of entries, or of brackets, each a list of entries, one drawn a game for all its seats; an entry is one
    seat's loadout text, or a whole side's as a tuple of them."""
    if not pool:
        return
    lib.rtd_pool.argtypes = [ctypes.c_int32, ctypes.c_void_p, ctypes.c_char_p, ctypes.c_int64]
    if not lib.rtd_pool(DUEL_KINDS[prefix], k, pool_text(pool), seed):
        raise ValueError("reset_args' pool holds a text that is no loadout")


def pool_drawn(env) -> np.ndarray:
    """What each agent's game drew from its pool: its entry's place, counted over the brackets; -1 for none. An ended game's
    until its next begins."""
    if isinstance(env, (KernelCavesEnv, KernelZukEnv)):
        return env.info[:, 21 if isinstance(env, KernelCavesEnv) else 14].astype(np.int32)
    out, at = np.full(env.agents, -1, np.int32), 0
    if isinstance(env, KernelSeatEnv):
        env.lib.rss_drawn.argtypes = [ctypes.c_void_p, ctypes.c_void_p]
        env.lib.rss_drawn(env.k, out.ctypes.data_as(ctypes.c_void_p))
        return out
    prefix = getattr(env, "PREFIX", "rsf" if isinstance(env, KernelFogEnv) else "rsk")
    env.lib.rtd_drawn.argtypes = [ctypes.c_int32, ctypes.c_void_p, ctypes.c_void_p]
    for h, m in zip(getattr(env, "handles", None) or [env.k], [g[1] for g in getattr(env, "groups", [])] or [env.agents]):
        env.lib.rtd_drawn(DUEL_KINDS[prefix], h, out[at:].ctypes.data_as(ctypes.c_void_p))
        at += m
    return out


class KernelDuelEnv(Counted):
    """`agents` duellists in pairs (0-1, 2-3, ...) in the kernel: RsSharedVectorEnv over one world's set, without the
    world. reset(seed) starts every pair from the seed (each pair its own generators, as env_reset's rolls gives a
    world's pairs); a pair whose fight ended starts over at its next step, its row there the new fight's first."""

    def __init__(self, agents: int, task: str = "duel_macro_mixed", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        if agents % 2:
            raise ValueError("a duel's agents come in pairs")
        self.lib = load()
        self.contract = for_task(contract or load_contract(), task)
        if self.contract.get("task", {}).get("space") != "duel_macro" or not task.endswith("mixed"):
            raise ValueError(f"the kernel plays duel_macro_mixed, not {task}")
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.scripted: list | None = None
        self.kits: list | None = None
        self.threads, self.task, self.paired = threads, task, True
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        row, nmask = self.lib.rsk_row(), self.lib.rsk_masks()
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError("rl/contract.json's duel_macro space is not the kernel's: the kernel follows the server's space")
        self.rows = np.zeros((agents, row), np.float32)
        self.masks = np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, self.lib.rsk_info()), np.float32)
        self.done = np.zeros(agents, bool)
        self.returned = np.zeros(agents)
        self.ticks = 0
        self.k = None

    def _out(self):
        return [a.ctypes.data_as(ctypes.c_void_p) for a in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def _arrays(self) -> tuple[dict, dict, np.ndarray]:
        obs, at = {}, 0
        for name, n in self.entries:
            obs[name] = self.rows[:, at:at + n].copy()
            at += n
        mask, m = {}, 0
        for name, n in self.heads:
            mask[name] = self.masks[:, m:m + n].copy()
            m += n
        return obs, mask, self.rows[:, at:at + self.priv].copy()

    def reset(self, *, seed=None, options=None):
        said = np.array([entry(s) for s in (self.scripted or [None] * self.agents)], np.int32)
        if (said[0::2] >= 0).any():
            raise NotImplementedError("the kernel plays a pair's second side as its scripted one (as the trainers seat it)")
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        seed = int(self.reset_args.get("rolls", seed))
        named = self.kits or [None] * self.agents
        kits = np.array([KITS[k] if k and "=" not in k else -1 for k in named], np.int8)
        if self.k is not None:
            self.lib.rsk_free(self.k)
        self.k = self.lib.rsk_new(self.agents // 2, seed, kits.ctypes.data_as(ctypes.c_void_p), float(self.reset_args.get("attack_speed", 1.0)),
                                  int(bool(self.reset_args.get("engage", False))), float(self.reset_args.get("rune_saving", 0.0)), self.threads)
        staves(self.lib, "rsk", self.k, self.reset_args.get("staves"))
        self.lib.rsk_scripted(self.k, said.ctypes.data_as(ctypes.c_void_p))
        if gear := self.reset_args.get("gear"):  # how a side with no kit is drawn
            self.lib.rsk_gear.argtypes = [ctypes.c_void_p, ctypes.c_int32]
            self.lib.rsk_gear(self.k, GEARS.index(gear))
        for a, k in enumerate(named):  # a side fixed to a loadout by its text; a wall tier by its kit entry
            if t := tier_of(k):
                self.lib.rsk_tier.argtypes = [ctypes.c_void_p, ctypes.c_size_t] + [ctypes.c_int32] * 4
                self.lib.rsk_tier.restype = ctypes.c_int32
                self.lib.rsk_tier(self.k, a, MIXED.index(t[0]), t[1], int(t[2]), t[3])
            elif k and "=" in k:
                self.lib.rsk_loadout.argtypes = [ctypes.c_void_p, ctypes.c_size_t, ctypes.c_char_p]
                self.lib.rsk_loadout.restype = ctypes.c_int32
                if not self.lib.rsk_loadout(self.k, a, k.encode()):
                    raise ValueError(f"kits[{a}] is no loadout: {k}")
        seat_pool(self.lib, "rsk", self.k, self.reset_args.get("pool"), seed)
        if self.reset_args.get("tank") or self.reset_args.get("stack"):  # R30 (d): attack 4 (tank), attack 5 and melee 6 (stack) open
            self.lib.rsk_options.argtypes = [ctypes.c_void_p, ctypes.c_int32, ctypes.c_int32]
            self.lib.rsk_options(self.k, int(bool(self.reset_args.get("tank"))), int(bool(self.reset_args.get("stack"))))
        if drill := self.reset_args.get("drill"):
            hp, prayer = drill.get("hp", (0.0, 0.0)), drill.get("prayer", (0.0, 0.0))
            self.lib.rsk_drill(self.k, hp[0], hp[1], prayer[0], prayer[1], int(bool(drill.get("no_food"))), float(drill.get("hit_scale", 1.0)))
            if drill.get("frozen"):  # R24: the second side frozen this many ticks at each fight's start
                self.lib.rsk_drill_frozen.argtypes = [ctypes.c_void_p, ctypes.c_int32]
                self.lib.rsk_drill_frozen(self.k, int(drill["frozen"]))
        if self.reset_args.get("arms"):  # melee 7-29, mage 3-15 and attack 5 open
            self.lib.rsk_arms.argtypes = [ctypes.c_void_p, ctypes.c_int32]
            self.lib.rsk_arms(self.k, 1)
        if self.reset_args.get("venge"):  # R31: the venge head open
            self.lib.rsk_venge.argtypes = [ctypes.c_void_p, ctypes.c_int32]
            self.lib.rsk_venge(self.k, 1)
        if (clicks := self.reset_args.get("clicks")) is not None:  # R33: a click budget a tick, an int or [lo, hi] drawn per fight and side
            lo, hi = (clicks, clicks) if isinstance(clicks, int) else clicks
            self.lib.rsk_clicks.argtypes = [ctypes.c_void_p, ctypes.c_int32, ctypes.c_int32, ctypes.c_int32]
            self.lib.rsk_clicks(self.k, int(lo), int(hi), int(not isinstance(clicks, int)))
        self.lib.rsk_reset(self.k, *self._out())  # each side's restore clocks as a world's logins leave them (restore() sets a world's own)
        self.done[:], self.returned[:], self.ticks = False, 0.0, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def restore(self, counters: np.ndarray) -> None:
        """Each agent's restore counters (stats, special energy) as a world's login left them (env_reset's info.rolls)."""
        c = np.ascontiguousarray(counters, np.int32).reshape(self.agents, 2)
        self.lib.rsk_restore(self.k, c.ctypes.data_as(ctypes.c_void_p))

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended pair starts over in place (env_step's null acts)
        self.lib.rsk_step(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 12] > 0
        self.returned = np.where(reset, 0.0, self.returned + self.rew)
        self.done = term | trunc
        shape = [None if reset[r] else {**dict(zip(SHAPE, map(float, i[r, 6:10]))), "no_prayer": bool(i[r, 10])} for r in range(self.agents)]
        drew = [None if i[r, 13] < 0 else {"role": ROLES[int(i[r, 13])], "competence": COMPETENCES[int(i[r, 14])], "tier": int(i[r, 15])} for r in range(self.agents)]
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 11].astype(np.int64), "return": self.returned.copy(), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "left": i[:, 4].copy(), "food_left": i[:, 5].copy(), "died": i[:, 3] > 0,
                "hits": [[] for _ in range(self.agents)], "did": [""] * self.agents, "scripted": drew, "shape": shape,
                "infos": [{} for _ in range(self.agents)]}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """One step for a loop that reads this env's own arrays where they lie (rs_rl.fast): `acts` int32 (agents x heads)
        as the kernel takes them, an ended pair's first value negative by the caller's hand; rows, masks, rew, term,
        trunc and info hold what came back. Nothing is copied, named or counted: not for use beside step()."""
        self.lib.rsk_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsk_free(self.k)
            self.k = None


# ---- Fist of Guthix (the fog task: rl/kernel/src/duel/fog.rs) ----

BUILD = 15  # BuildView's columns, the last entry of every space on the duel's fight
FOG_OBS = (("self", 20), ("opponent", 13), ("game", 20), ("events", 4), ("build", BUILD))  # platform.rl.Fog.OBS
FOG_PRIV = 4
FOG_HEADS = (("attack", 4), ("melee", 6), ("mage", 3), ("prayer", 5), ("move", 12), ("fog", 8))  # Fog.HEADS
# fog's drills (duel::Cfg.fog_drill): each round's hunted starts with the stone worn, in hand, beside a dispenser, or as the game starts it
FOG_DRILLS = ("match", "worn", "hand", "dispenser")


class KernelFogEnv(Counted):
    """`agents` Fist of Guthix players in pairs (0-1, 2-3, ...) in the kernel: the fog task's matches (two rounds,
    hunter and hunted) without the world. reset(seed) starts every match from the seed (each pair its own generators,
    as env_reset's rolls); a pair whose match ended starts its next at its next step. Kits drawn as duel_macro_mixed's
    unless `kits` fixes them (pure, tribrid, nh, main). reset_args' `drill` (FOG_DRILLS' name or number, the kernel's
    own: the engine's task has no such option) starts every round's hunted nearer its charges."""

    def __init__(self, agents: int, task: str = "fog", reset_args: dict | None = None, threads: int = 4, kits: list | None = None, contract: dict | None = None):
        if agents % 2:
            raise ValueError("a match's agents come in pairs")
        if task != "fog":
            raise ValueError(f"the fog kernel plays the fog task, not {task}")
        self.contract = for_task(contract or load_contract(), task)  # the fog space (rs_rl.unified's groups read it)
        self.lib = load()
        sizes = (ctypes.c_size_t * 3)()
        self.lib.rsf_sizes(ctypes.cast(sizes, ctypes.c_void_p))
        row, nmask, ninfo = sizes
        if sum(n for _, n in FOG_OBS) + FOG_PRIV != row or sum(n for _, n in FOG_HEADS) != nmask:
            raise ValueError("FOG_OBS and FOG_HEADS are not the kernel's: both follow platform.rl.Fog")
        self.single_observation_space = gym.spaces.Dict({k: gym.spaces.Box(-np.inf, np.inf, (n,), np.float32) for k, n in FOG_OBS})
        self.single_action_space = gym.spaces.MultiDiscrete([n for _, n in FOG_HEADS])
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args, self.kits, self.threads, self.task, self.paired = reset_args or {}, kits, threads, task, True
        self.metadata = {"autoreset_mode": _next_step()}
        self.rows = np.zeros((agents, row), np.float32)
        self.masks = np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.returned = np.zeros(agents)
        self.ticks = 0
        self.k = None

    def _out(self):
        return [a.ctypes.data_as(ctypes.c_void_p) for a in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def _arrays(self) -> tuple[dict, dict, np.ndarray]:
        obs, at = {}, 0
        for name, n in FOG_OBS:
            obs[name] = self.rows[:, at:at + n].copy()
            at += n
        mask, m = {}, 0
        for name, n in FOG_HEADS:
            mask[name] = self.masks[:, m:m + n].copy()
            m += n
        return obs, mask, self.rows[:, at:at + FOG_PRIV].copy()

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        seed = int(self.reset_args.get("rolls", seed))
        kits = kit_ids(self.kits, self.agents)
        if self.k is not None:
            self.lib.rsf_free(self.k)
        self.k = self.lib.rsf_new(self.agents // 2, seed, kits.ctypes.data_as(ctypes.c_void_p), float(self.reset_args.get("attack_speed", 1.0)), self.threads)
        drill = self.reset_args.get("drill", 0)
        self.lib.rsf_drill(self.k, FOG_DRILLS.index(drill) if isinstance(drill, str) else int(drill))
        seat_loadouts(self.lib, "rsf", self.k, self.kits, 2)
        seat_pool(self.lib, "rsf", self.k, self.reset_args.get("pool"), seed)
        rune_saving(self.lib, "rsf", self.k, self.reset_args.get("rune_saving"))
        staves(self.lib, "rsf", self.k, self.reset_args.get("staves"))
        self.lib.rsf_reset(self.k, *self._out())
        self.done[:], self.returned[:], self.ticks = False, 0.0, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended pair starts over in place (env_step's null acts)
        self.lib.rsf_step(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 12] > 0
        self.returned = np.where(reset, 0.0, self.returned + self.rew)
        self.done = term | trunc
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "reset": reset, "success": i[:, 2] > 0, "tie": i[:, 3] > 0,
                "charges": i[:, 4].astype(np.int64), "their_charges": i[:, 5].astype(np.int64), "steps": i[:, 11].astype(np.int64),
                "return": self.returned.copy(), "dealt": i[:, 0].astype(np.int64), "taken": i[:, 1].astype(np.int64)}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """One step on this env's own arrays (rs_rl.fast): `acts` int32 (agents x 6), an ended pair's first value negative."""
        self.lib.rsf_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsf_free(self.k)
            self.k = None


# ---- Bounty Hunter (the bounty task: rl/kernel/src/duel/bounty.rs) ----

BOUNTY_OBS = (("self", 316), ("opponent", 61), ("events", 7), ("fight", 60), ("kit", 23), ("bounty", 23), ("build", BUILD))  # DuelMacro's entries, then Bounty.BOUNTY
BOUNTY_PRIV = 21
BOUNTY_HEADS = (("attack", 4), ("melee", 6), ("mage", 3), ("potion", 7), ("food", 2), ("karambwan", 2), ("prayer", 5), ("walk", 12), ("bounty", 4))  # Bounty.HEADS


class KernelBountyEnv(Counted):
    """`agents` Bounty Hunter players in pairs (0-1, 2-3, ...) in the kernel: the bounty task's episodes (a 1v1 in the
    crater the pair's levels pick, targets set by the task, a death's loss priced, the exit portals) without the world.
    reset(seed) starts every pair from the seed (each pair its own generators, as env_reset's rolls); a pair whose episode
    ended starts its next at its next step, in place (a side keeps its crater and its penalties, as the engine's
    character does). Kits drawn as duel_macro_mixed's unless `kits` fixes them (pure, tribrid, nh, main). A death's loss is priced at the league's values (the pool and live worlds'; reset_args' league False: the test world's, as the golden files are). The pay is the run's
    (reset_args' run_pay False: the engine's, a world's): a death +-(1 + the share of the loser's carried value it lost),
    an exit -1 to the leaver and 0 to the side left (a round left with no kill is lost), the budget 0 (the trainer's
    timeout rule prices it)."""

    TASK, OBS, HEADS, PREFIX = "bounty", BOUNTY_OBS, BOUNTY_HEADS, "rsh"
    PRIV = BOUNTY_PRIV

    def _fn(self, name: str):
        return getattr(self.lib, f"{self.PREFIX}_{name}")

    def __init__(self, agents: int, task: str | None = None, reset_args: dict | None = None, threads: int = 4, kits: list | None = None, contract: dict | None = None):
        task = task or self.TASK
        if agents % getattr(self, "seats", 2):
            raise ValueError("an episode's agents come in pairs (the Fight Pit's in rounds)")
        if task != self.TASK:
            raise ValueError(f"the {self.TASK} kernel plays the {self.TASK} task, not {task}")
        self.contract = for_task(contract or load_contract(), task)  # the task's space (rs_rl.unified's groups read it)
        self.lib = load()
        sizes = (ctypes.c_size_t * 3)()
        self._fn("sizes")(ctypes.cast(sizes, ctypes.c_void_p))
        row, nmask, ninfo = sizes
        if sum(n for _, n in self.OBS) + self.PRIV != row or sum(n for _, n in self.HEADS) != nmask:
            raise ValueError(f"the {self.TASK} layout is not the kernel's: it follows platform.rl's task")
        self.single_observation_space = gym.spaces.Dict({k: gym.spaces.Box(-np.inf, np.inf, (n,), np.float32) for k, n in self.OBS})
        self.single_action_space = gym.spaces.MultiDiscrete([n for _, n in self.HEADS])
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args, self.kits, self.threads, self.task, self.paired = reset_args or {}, kits, threads, task, True
        self.metadata = {"autoreset_mode": _next_step()}
        self.rows = np.zeros((agents, row), np.float32)
        self.masks = np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.returned = np.zeros(agents)
        self.ticks = 0
        self.k = None

    def _out(self):
        return [a.ctypes.data_as(ctypes.c_void_p) for a in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def _arrays(self) -> tuple[dict, dict, np.ndarray]:
        obs, at = {}, 0
        for name, n in self.OBS:
            obs[name] = self.rows[:, at:at + n].copy()
            at += n
        mask, m = {}, 0
        for name, n in self.HEADS:
            mask[name] = self.masks[:, m:m + n].copy()
            m += n
        return obs, mask, self.rows[:, at:at + self.PRIV].copy()

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        seed = int(self.reset_args.get("rolls", seed))
        kits = kit_ids(self.kits, self.agents)
        if self.k is not None:
            self._fn("free")(self.k)
        self.k = self._fn("new")(self.agents // 2, seed, kits.ctypes.data_as(ctypes.c_void_p), float(self.reset_args.get("attack_speed", 1.0)), self.threads)
        self._fn("league")(self.k, int(bool(self.reset_args.get("league", True))))  # the pool and live worlds' prices unless told the test world's
        self._fn("pay")(self.k, int(bool(self.reset_args.get("run_pay", True))))  # the run's pay unless told the engine's (a world's)
        if self.TASK == "wild" and (drill := self.reset_args.get("drill")):  # R35: every episode from a drill's start
            self._fn("drill")(self.k, WILD_DRILLS.index(drill))
        seat_loadouts(self.lib, self.PREFIX, self.k, self.kits, 2)
        seat_pool(self.lib, self.PREFIX, self.k, self.reset_args.get("pool"), seed)
        rune_saving(self.lib, self.PREFIX, self.k, self.reset_args.get("rune_saving"))
        staves(self.lib, self.PREFIX, self.k, self.reset_args.get("staves"))
        self._fn("reset")(self.k, *self._out())
        self.done[:], self.returned[:], self.ticks = False, 0.0, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended pair starts over in place (env_step's null acts)
        self._fn("step")(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 12] > 0
        self.returned = np.where(reset, 0.0, self.returned + self.rew)
        self.done = term | trunc
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "reset": reset, "success": i[:, 2] > 0, "died": i[:, 3] > 0,
                "exited": i[:, 4] > 0, "lost": i[:, 5].astype(np.int64), "loot": i[:, 13].astype(np.int64), "opp_exited": i[:, 14] > 0,
                "steps": i[:, 11].astype(np.int64), "return": self.returned.copy(), "dealt": i[:, 0].astype(np.int64), "taken": i[:, 1].astype(np.int64)}
        if self.TASK == "wild":
            info["logged_out"], info["below_reach"] = i[:, 15] > 0, i[:, 16] > 0
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """One step on this env's own arrays (rs_rl.fast): `acts` int32 (agents x 9), an ended pair's first value negative."""
        self._fn("step")(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self._fn("free")(self.k)
            self.k = None


# ---- the Wilderness (the wild task, R32: rl/kernel/src/duel/wild.rs) ----

WILD_OBS = (("self", 316), ("opponent", 61), ("events", 7), ("fight", 60), ("kit", 23), ("wild", 25), ("build", BUILD))  # DuelMacro's entries, then Wild.WILD
WILD_HEADS = (("attack", 4), ("melee", 6), ("mage", 3), ("potion", 7), ("food", 2), ("karambwan", 2), ("prayer", 5), ("walk", 12), ("wild", 7))  # Wild.HEADS
WILD_DRILLS = ("match", "catch", "escape")  # Wild.DRILLS (R35): reset_args' drill


class KernelWildEnv(KernelBountyEnv):
    """`agents` players in pairs in the open Wilderness in the kernel: the wild task's episodes (a 1v1 under the
    engine's pre-Dec-2007 rules: the level as the combat range, a skull on attacking first, Protect Item, Smite,
    teleports to level 20 and 30, Teleblock, the log out 10 s after the side was last attacked; a death's loss priced).
    As KernelBountyEnv otherwise: the pay is the run's unless reset_args' run_pay is False (a death +-(1 + the share of
    the loser's carried value it lost), an escape -1 to the side that left and 0 to the side left, the budget 0); info's
    exited is an escape (a teleport or a log out), logged_out the log out; below_reach says the side stands under the lowest
    Wilderness level at which the two can attack each other (their combat levels' difference), where neither can. reset_args' drill (R35, WILD_DRILLS): every
    episode from that drill's start (catch: side 1 a runner on 40% of its hitpoints; escape: side 1 a PvMer, its hunter
    on the standard book where it can Teleblock; both at level 21 or deeper, side 1 just attacked), side 1's escape then
    paid 0 to it and -1 to side 0."""

    TASK, OBS, HEADS, PREFIX = "wild", WILD_OBS, WILD_HEADS, "rsw"


# ---- the TzHaar Fight Pit (the pit task, R21: rl/kernel/src/duel/pit.rs) ----

PIT_SLOTS = 7  # Pit.SLOTS: the most other players a round has
PIT_OBS = (("self", 316), ("opponent", 61), ("events", 7), ("fight", 60), ("kit", 23), ("pit", 8 + 18 * PIT_SLOTS),
           ("player_builds", 3 * PIT_SLOTS), ("build", BUILD))  # DuelMacro's entries, then Pit.PIT
PIT_HEADS = (("attack", 4), ("melee", 6), ("mage", 3), ("potion", 7), ("food", 2), ("karambwan", 2), ("prayer", 5), ("walk", 12), ("target", 1 + PIT_SLOTS))  # Pit.HEADS


class KernelPitEnv(KernelBountyEnv):
    """`agents` TzHaar Fight Pit players in rounds of `seats` (0..seats-1, seats..2 seats-1, ...) in the kernel: the pit
    task's rounds (a free-for-all, multi-combat and safe, the last one standing the victor) without the world. Each
    player's rows are duel_macro's against its focus (the target head chooses it among the others in the round) and the
    pit entry over every other player. The round is its players' episode: it ends for all of them when one is left or at
    the budget; a death pays its place (-1 + 2k / (seats - 1), k the players out before it) once its death is over and
    the seat then waits with every head shut but its first; the victor +1. An ended round starts over at its next step,
    in place. Kits drawn as duel_macro_mixed's unless `kits` fixes them (one an agent)."""

    TASK, OBS, HEADS, PREFIX = "pit", PIT_OBS, PIT_HEADS, "rpt"

    def __init__(self, agents: int, seats: int = 4, task: str | None = None, reset_args: dict | None = None, threads: int = 4, kits: list | None = None, contract: dict | None = None):
        if agents % seats or not 2 <= seats <= 1 + PIT_SLOTS:
            raise ValueError(f"a round is 2 to {1 + PIT_SLOTS} seats, and the agents whole rounds of them")
        self.seats = seats
        super().__init__(agents, task, reset_args, threads, kits, contract)
        self.paired = False

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        seed = int(self.reset_args.get("rolls", seed))
        kits = kit_ids(self.kits, self.agents)
        if self.k is not None:
            self._fn("free")(self.k)
        self.k = self._fn("new")(self.agents // self.seats, self.seats, seed, kits.ctypes.data_as(ctypes.c_void_p), float(self.reset_args.get("attack_speed", 1.0)), self.threads)
        seat_loadouts(self.lib, self.PREFIX, self.k, self.kits, self.seats)
        seat_pool(self.lib, self.PREFIX, self.k, self.reset_args.get("pool"), seed)
        rune_saving(self.lib, self.PREFIX, self.k, self.reset_args.get("rune_saving"))
        staves(self.lib, self.PREFIX, self.k, self.reset_args.get("staves"))
        self._fn("reset")(self.k, *self._out())
        self.done[:], self.returned[:], self.ticks = False, 0.0, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        ended = self.done.reshape(-1, self.seats).any(1)
        acts.reshape(-1, self.seats, acts.shape[1])[ended, 0, 0] = -1  # an ended round starts over in place
        self._fn("step")(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 12] > 0
        self.returned = np.where(reset, 0.0, self.returned + self.rew)
        self.done = term | trunc
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "reset": reset, "success": i[:, 2] > 0, "died": i[:, 3] > 0,
                "place": i[:, 4].astype(np.int64), "steps": i[:, 11].astype(np.int64), "return": self.returned.copy(),
                "dealt": i[:, 0].astype(np.int64), "taken": i[:, 1].astype(np.int64)}
        return obs, self.rew.astype(np.float32), term, trunc, info


# ---- Castle Wars (the castlewars task, R21: rl/kernel/src/duel/castlewars.rs) ----

CW_SLOTS = 49  # Castle.SLOTS: every other seat of the largest game, those the seat sees filling them
CW_MAX = 50  # Castle.MAX: CastleWarsGame has no cap of its own, so 25 a team
CW_OBS = (("self", 316), ("opponent", 61), ("events", 7), ("fight", 60), ("kit", 23), ("castlewars", 68 + 19 * CW_SLOTS),
          ("player_builds", 12 * CW_SLOTS), ("build", BUILD))  # DuelMacro's entries, then Castle.CW
CW_ROLES = ("runner", "freezer", "ranger", "defender", "tunneler", "catapult", "support")  # Castle.ROLES (R21): the role token's order
CW_DRILLS = ("match", "carry", "freeze", "stairs", "collapse", "home", "field", "take", "raid", "go")  # castlewars::DRILLS (R21): reset_args' drill
CW_TALLY = ("captures", "took", "kills", "deaths", "freezes", "barricades", "barricades_destroyed", "collapse_kills", "rocks", "doors_broken",
            "bandages", "repairs", "catapults_broken", "dealt")  # castlewars::TALLY (R21): KernelCastleWarsEnv.tally's columns
CW_HEADS = (("attack", 4), ("melee", 6), ("mage", 3), ("potion", 7), ("food", 2), ("karambwan", 2), ("prayer", 5), ("walk", 19), ("target", 1 + CW_SLOTS), ("act", 20))  # Castle.HEADS


def cw_sizes(seats: int | str | tuple | list) -> list[int]:
    """A game size or a mix of them: 4, "10,20" or (10, 20), each an even number of seats, 2 to CW_MAX."""
    sizes = [int(x) for x in str(seats).split(",")] if isinstance(seats, (int, str)) else [int(x) for x in seats]
    if not sizes or any(n % 2 or not 2 <= n <= CW_MAX for n in sizes):
        raise ValueError(f"a game is an even number of seats, 2 to {CW_MAX}: {seats}")
    return sizes


def role_ids(roles: str | list | None, table: tuple, agents: int) -> np.ndarray:
    """A team minigame's roles (R21) as its kernel takes them, one an agent: -2 none, -1 each game's rosters drawn
    ("drawn"), else the role's index in its table."""
    if roles is None:
        return np.full(agents, -2, np.int8)
    if roles == "drawn":
        return np.full(agents, -1, np.int8)
    if len(roles) != agents or any(r is not None and r not in table for r in roles):
        raise ValueError(f"roles: 'drawn' or one an agent, each None or one of {table}")
    return np.array([table.index(r) if r is not None else -2 for r in roles], np.int8)


class KernelCastleWarsEnv(KernelPitEnv):
    """`agents` Castle Wars players in games of `seats` (an even number up to 50, seats alternating Saradomin and Zamorak,
    seat 0 Saradomin's; a list such as "10,20" splits the agents evenly over games of each size, a kernel each) in the
    kernel: the castlewars task's games (the engine's arena, its doors, stairs and respawn rooms, the standards, the
    clock) without the world. Each player's rows are duel_macro's against its focus (an enemy the target head chooses),
    the castlewars entry over the game as its overlay and view show it and the players in its view. The game is its players'
    episode: it ends for all of them at the game's clock (reset_args' game_ticks, CastleWarsGame's 2,000 unless set); a
    capture pays the capturing team's seats +1 and the other's -1. An ended game starts over at its next step, in place.
    Kits drawn as duel_macro_mixed's unless `kits` fixes them; hats and capes are left out. `roles` (R21): None (no
    roles, the token all 0), "drawn" (each game's rosters drawn from Castle.ROLES' team mixes, each seat in its role's
    kit) or a role name (CW_ROLES) or None an agent (that seat in that role, its kit the role's unless `kits` names one);
    the role's token is the castlewars entry's last own columns. reset_args' `drill` (CW_DRILLS, the kernel's own: R21's
    role drills) starts every game from that drill on its own clock, its goal paid to the team that makes it; tally()
    reads each seat's deeds in its game (CW_TALLY) for the eval by role. info: own and their score, the drill's goals
    (drill_own, drill_other),
    captured and took (this step's), success the game won. `game_first` is each pair's (rows 2p, 2p + 1) game's first pair."""

    TASK, OBS, HEADS, PREFIX = "castlewars", CW_OBS, CW_HEADS, "rcw"

    def __init__(self, agents: int, seats: int | str | tuple = 4, task: str | None = None, reset_args: dict | None = None, threads: int = 4, kits: list | None = None, contract: dict | None = None,
                 roles: str | list | None = None):
        sizes = cw_sizes(seats)
        share = agents // len(sizes)
        self.groups, at = [], 0  # (first agent, agents, seats) a kernel each
        for k, n in enumerate(sizes):
            m = agents - at if k == len(sizes) - 1 else share
            if m % n or m <= 0:
                raise ValueError(f"{agents} agents do not split into games of {sizes}: {m} for games of {n}")
            self.groups.append((at, m, n))
            at += m
        self.sizes = sizes
        self.seats = sizes[0] if len(sizes) == 1 else 2  # a pair's two rows always share a game (every size is even)
        KernelBountyEnv.__init__(self, agents, task, reset_args, threads, kits, contract)
        self.roles = roles
        self.paired = False
        self.handles: list = []
        pair = np.arange(agents // 2)
        self.game_first = np.zeros(agents // 2, np.int64)
        for a0, m, n in self.groups:
            ps = pair[(pair >= a0 // 2) & (pair < (a0 + m) // 2)]
            self.game_first[ps] = a0 // 2 + (ps - a0 // 2) // (n // 2) * (n // 2)

    def _out_at(self, a0: int, m: int):
        return [x[a0:a0 + m].ctypes.data_as(ctypes.c_void_p) for x in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        seed = int(self.reset_args.get("rolls", seed))
        kits = kit_ids(self.kits, self.agents)
        roles = role_ids(self.roles, CW_ROLES, self.agents)
        self.close_extras()
        for k, (a0, m, n) in enumerate(self.groups):
            h = self._fn("new")(m // n, n, seed + 7919 * k, kits[a0:a0 + m].ctypes.data_as(ctypes.c_void_p), roles[a0:a0 + m].ctypes.data_as(ctypes.c_void_p), float(self.reset_args.get("attack_speed", 1.0)),
                                int(self.reset_args.get("game_ticks", 2000)), self.threads)
            self.handles.append(h)
            if drill := self.reset_args.get("drill"):  # R21: every game from a role drill's start (CW_DRILLS)
                self._fn("drill")(h, CW_DRILLS.index(drill))
            seat_loadouts(self.lib, self.PREFIX, h, self.kits and self.kits[a0:a0 + m], n)
            seat_pool(self.lib, self.PREFIX, h, self.reset_args.get("pool"), seed + 7919 * k)
            rune_saving(self.lib, self.PREFIX, h, self.reset_args.get("rune_saving"))
            staves(self.lib, self.PREFIX, h, self.reset_args.get("staves"))
            self._fn("reset")(h, *self._out_at(a0, m))
        self.k = self.handles[0]
        self.done[:], self.returned[:], self.ticks = False, 0.0, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64)}

    def tick(self, acts: np.ndarray) -> None:
        """One step on this env's own arrays (rs_rl.fast): `acts` int32 (agents x 10), an ended game's first value negative."""
        acts = np.ascontiguousarray(acts, np.int32)
        for h, (a0, m, n) in zip(self.handles, self.groups):
            self._fn("step")(h, *_acts(self, acts[a0:a0 + m], m), *self._out_at(a0, m))

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        for a0, m, n in self.groups:
            ended = self.done[a0:a0 + m].reshape(-1, n).any(1)
            acts[a0:a0 + m].reshape(-1, n, acts.shape[1])[ended, 0, 0] = -1  # an ended game starts over in place
        self.tick(acts)
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 12] > 0
        self.returned = np.where(reset, 0.0, self.returned + self.rew)
        self.done = term | trunc
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "reset": reset, "success": i[:, 2] > 0, "died": i[:, 3] > 0,
                "steps": i[:, 11].astype(np.int64), "return": self.returned.copy(), "dealt": i[:, 0].astype(np.int64), "taken": i[:, 1].astype(np.int64),
                "own_score": i[:, 4].astype(np.int64), "their_score": i[:, 5].astype(np.int64), "captured": i[:, 6].astype(np.int64), "took": i[:, 7].astype(np.int64),
                "drill_own": i[:, 8].astype(np.int64), "drill_other": i[:, 9].astype(np.int64)}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tally(self) -> tuple[np.ndarray, np.ndarray]:
        """R21's eval by role: each agent's deeds in its game so far (agents x CW_TALLY; read on the step a game ends,
        before it starts over) and its role (CW_ROLES' index, -1 none)."""
        out = np.zeros((self.agents, len(CW_TALLY) + 1), np.int32)
        for h, (a0, m, n) in zip(self.handles, self.groups):
            self._fn("tally")(h, out[a0:a0 + m].ctypes.data_as(ctypes.c_void_p))
        return out[:, :-1], out[:, -1]

    def close_extras(self, **kwargs):
        for h in getattr(self, "handles", []):
            self._fn("free")(h)
        self.handles, self.k = [], None


# ---- Clan Wars (the clanwars task: rl/kernel/src/duel/clanwars.rs) ----

CL_FOES, CL_ALLIES = 20, 19  # ClanWarsRl.FOES, ALLIES: every enemy and clanmate of the largest war, those the seat sees filling them
CL_MAX = 40  # ClanWarsRl.MAX: 20 a side, the largest of the leaders' numbered sizes
CL_OBS = (("self", 316), ("opponent", 61), ("events", 7), ("fight", 60), ("kit", 23), ("clanwars", 12 + 18 * (CL_FOES + CL_ALLIES)),
          ("player_builds", 3 * CL_FOES + 11 * CL_ALLIES), ("build", BUILD))  # DuelMacro's entries, then ClanWarsRl.ENTRY
CL_HEADS = (("attack", 4), ("melee", 6), ("mage", 3), ("potion", 7), ("food", 2), ("karambwan", 2), ("prayer", 5), ("walk", 12), ("target", 1 + CL_FOES))  # ClanWarsRl.HEADS


class KernelClanWarsEnv(KernelPitEnv):
    """`agents` Clan Wars players in wars of `seats` (an even number up to 40, seats alternating the challenger's clan,
    south, and the challenged clan, north) in the kernel: the clanwars task's wars (Plateau, knock-out, multi-combat and
    safe) without the world. Each player's rows are duel_macro's against its focus (an enemy the target head chooses
    among those in view) and the clanwars entry over the war's overlay and the enemies and clanmates in its view. The war is its
    players' episode: it ends for all of them when a clan has no fighter left or at the budget; the winners' seats are
    paid +1 and the losers' -1; a knocked-out seat waits with every head shut but its first. An ended war starts over at
    its next step, in place. Kits drawn as duel_macro_mixed's unless `kits` fixes them. info: out (the order a seat was
    knocked out in, -1 while it fights), each clan's fighters standing (own, their) and kills (own, their)."""

    TASK, OBS, HEADS, PREFIX = "clanwars", CL_OBS, CL_HEADS, "rcl"

    def __init__(self, agents: int, seats: int = 40, task: str | None = None, reset_args: dict | None = None, threads: int = 4, kits: list | None = None, contract: dict | None = None):
        if seats % 2 or not 2 <= seats <= CL_MAX or agents % seats:
            raise ValueError(f"a war is an even number of seats, 2 to {CL_MAX}, and the agents whole wars of them")
        self.seats = seats
        KernelBountyEnv.__init__(self, agents, task, reset_args, threads, kits, contract)
        self.paired = False

    def step(self, actions):
        obs, rew, term, trunc, info = super().step(actions)
        i = self.info
        info.update(died=i[:, 3] >= 0, out=i[:, 3].astype(np.int64), own_standing=i[:, 4].astype(np.int64), their_standing=i[:, 5].astype(np.int64),
                    own_kills=i[:, 6].astype(np.int64), their_kills=i[:, 7].astype(np.int64))
        del info["place"]
        return obs, rew, term, trunc, info


# ---- Stealing Creation (the stealingcreation task, R21: rl/kernel/src/duel/stealingcreation.rs) ----

SC_SLOTS = 39  # Sc.SLOTS: the other players a row shows, those in view, the other team's first
SC_MAX = 40  # Sc.MAX: StealingCreation.MAX_TEAM a side
SC_OBS = (("self", 72), ("sc", 79), ("players", 18 * SC_SLOTS), ("player_builds", 14 * SC_SLOTS), ("build", BUILD))  # Sc.SELF (its clay familiar's 7 columns, then its last 9 the role token, R21), Sc.ARENA (the sites), Sc.OTHERS (the players in view)
SC_ROLES = ("miner", "woodcutter", "fisher", "hunter", "crafter", "runner", "fighter", "thief", "builder")  # Sc.ROLES (R21): the role token's order
SC_DRILLS = ("match", "gather", "arm", "hold", "raid")  # stealingcreation::DRILLS (R21): reset_args' drill
SC_TALLY = ("gathered", "deposited", "made", "kills", "deaths", "dealt", "barriers", "repairs", "broken", "picked", "crossed", "score")  # stealingcreation::TALLY (R21)
SC_HEADS = (("go", 24), ("act", 35), ("make", 27), ("fight", 3), ("target", 1 + SC_SLOTS), ("prayer", 5))  # Sc.HEADS


class KernelStealingCreationEnv(KernelBountyEnv):
    """`agents` Stealing Creation players in games of `seats` (agents k seats .. (k + 1) seats - 1 game k's, blue and red
    alternating from blue, so each pair 2p, 2p + 1 is one of each team) in the kernel: the stealingcreation task's games
    without the world. Each game draws its arena
    as the engine does, its players gather clay by skill and class, shape it at the kilns, bank it through their base's
    force field and fight the other team in clay gear; each row shows the arena and the players in its view (the world's
    render, none while either stands in fog); each step pays the team score's lead gained / 1,000, and the
    game's end 1 / -1 / 0 for a win, loss or draw. The game is its players' episode (`ticks` its clock: 0 the game's own
    2,000); an ended game starts over at its next step, in place. Combat levels drawn as duel_macro_mixed's unless `kits`
    fixes them (one an agent); the skills' level drawn per player. `roles` (R21): None (no roles, the token all 0),
    "drawn" (each game's rosters drawn from Sc.ROLES' team mixes, each seat in its role's levels) or a role name (SC_ROLES)
    or None an agent (that seat in that role, its levels the role's unless `kits` names a kit); the role's token is the
    self entry's last columns. reset_args' `drill` (SC_DRILLS, the kernel's own) starts every game from that role drill on
    its own clock, its goal paid to the team that makes it (info's drill_own, drill_other); tally() reads each seat's deeds
    in its game (SC_TALLY) for the eval by role. `game_first` is each pair's game's first pair (rs_rl.fast gives a game's
    pairs its first pair's draw, so each team is one player). `scripted` (set before reset): a truthy entry an agent the
    kernel plays itself as the live world's Stealing Creation bots (rl/kernel/src/duel/stealingcreation/scripted.rs:
    ScBrains' roles, styles and levels drawn each game), its acts ignored."""

    TASK, OBS, HEADS, PREFIX, PRIV = "stealingcreation", SC_OBS, SC_HEADS, "rstc", 2

    def __init__(self, agents: int, seats: int = 4, ticks: int = 0, task: str | None = None, reset_args: dict | None = None, threads: int = 4, kits: list | None = None, contract: dict | None = None,
                 roles: str | list | None = None):
        if agents % seats or seats % 2 or not 2 <= seats <= SC_MAX:
            raise ValueError(f"a game is 2 to {SC_MAX} seats, an even number, and the agents whole games of them")
        self.seats, self.game_ticks = seats, ticks
        super().__init__(agents, task, reset_args, threads, kits, contract)
        self.roles = roles
        self.scripted: list | None = None  # a truthy entry an agent the kernel plays itself as the live world's bots (ScBrains)
        self.paired = False
        pair = np.arange(agents // 2)
        self.game_first = pair - pair % (seats // 2)

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        seed = int(self.reset_args.get("rolls", seed))
        kits = kit_ids(self.kits, self.agents)
        roles = role_ids(self.roles, SC_ROLES, self.agents)
        if self.k is not None:
            self._fn("free")(self.k)
        self.k = self._fn("new")(self.agents // self.seats, self.seats, seed, kits.ctypes.data_as(ctypes.c_void_p), roles.ctypes.data_as(ctypes.c_void_p),
                                 float(self.reset_args.get("attack_speed", 1.0)), int(self.reset_args.get("sc_ticks", self.game_ticks)), self.threads)
        if drill := self.reset_args.get("drill"):  # R21: every game from a role drill's start (SC_DRILLS)
            self._fn("drill")(self.k, SC_DRILLS.index(drill))
        if self.scripted is not None and any(self.scripted):  # the seats the kernel plays as the live world's bots
            flags = np.array([bool(x) for x in self.scripted], np.int8)
            self._fn("scripted")(self.k, flags.ctypes.data_as(ctypes.c_void_p))
        seat_loadouts(self.lib, self.PREFIX, self.k, self.kits, self.seats)
        seat_pool(self.lib, self.PREFIX, self.k, self.reset_args.get("pool"), seed)
        rune_saving(self.lib, self.PREFIX, self.k, self.reset_args.get("rune_saving"))
        staves(self.lib, self.PREFIX, self.k, self.reset_args.get("staves"))
        self._fn("reset")(self.k, *self._out())
        self.done[:], self.returned[:], self.ticks = False, 0.0, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        ended = self.done.reshape(-1, self.seats).any(1)
        acts.reshape(-1, self.seats, acts.shape[1])[ended, 0, 0] = -1  # an ended game starts over in place
        self._fn("step")(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 12] > 0
        self.returned = np.where(reset, 0.0, self.returned + self.rew)
        self.done = term | trunc
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "reset": reset, "success": i[:, 2] > 0, "died": np.zeros(self.agents, bool),
                "score": i[:, 3].astype(np.int64), "team_score": i[:, 4].astype(np.int64), "other_score": i[:, 5].astype(np.int64), "steps": i[:, 11].astype(np.int64),
                "return": self.returned.copy(), "dealt": i[:, 0].astype(np.int64), "taken": i[:, 1].astype(np.int64),
                "drill_own": i[:, 8].astype(np.int64), "drill_other": i[:, 9].astype(np.int64)}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tally(self) -> tuple[np.ndarray, np.ndarray]:
        """R21's eval by role: each agent's deeds in its game so far (agents x SC_TALLY, its score the game's; read on the
        step a game ends, before it starts over) and its role (SC_ROLES' index, -1 none)."""
        out = np.zeros((self.agents, len(SC_TALLY) + 1), np.int32)
        self._fn("tally")(self.k, out.ctypes.data_as(ctypes.c_void_p))
        return out[:, :-1], out[:, -1]


# ---- TzTok-Jad (pvm_survival's jad: rl/kernel/src/jad.rs) ----


class KernelJadEnv(Counted):
    """`agents` players, each in a Fight Cave of its own at TzTok-Jad (pvm_survival's jad) in the kernel: RsSharedVectorEnv's
    interface over one world's set of jad players, without the world. An ended episode starts over at its next step.

    reset_args: attack_speed and bolt_effects (the world's player_attack_speed and bolt_effects dials) and `drill` = {"hp": a, "prayer": a, "hit_scale": s, "jad_hp": a}: the player's hitpoints and prayer as a share taken off
    (0: full), Jad's and his healers' hits scaled (1: as rolled), Jad's hitpoints as a share taken off (his healers come
    at his first hit at a half or less). The kernel's own: the engine's task has no such options."""

    def __init__(self, agents: int, task: str = "jad", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        self.lib = lib = load()
        p = ctypes.c_void_p
        lib.rsj_new.restype = p
        lib.rsj_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, ctypes.c_double, ctypes.c_double, ctypes.c_size_t]
        lib.rsj_drill.argtypes = [p, ctypes.c_double, ctypes.c_double, ctypes.c_double, ctypes.c_double]
        lib.rsj_free.argtypes = [p]
        lib.rsj_sizes.argtypes = [p]
        lib.rsj_reset.argtypes = [p] * 7
        lib.rsj_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        self.contract = for_task(contract or load_contract(), task)
        if self.contract.get("task", {}).get("space") != "pvm_survival" or task != "jad":
            raise ValueError(f"the kernel plays pvm_survival's jad, not {task}")
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.threads, self.task, self.paired = threads, task, False
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        sizes = np.zeros(3, np.uintp)
        lib.rsj_sizes(sizes.ctypes.data_as(p))
        row, nmask, ninfo = (int(x) for x in sizes)
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError("rl/contract.json's pvm_survival space is not the kernel's: the kernel follows the server's space")
        self.rows, self.masks = np.zeros((agents, row), np.float32), np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.ticks = 0
        self.k = None

    def _out(self):
        return [a.ctypes.data_as(ctypes.c_void_p) for a in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def _arrays(self) -> tuple[dict, dict, np.ndarray]:
        obs, at = {}, 0
        for name, n in self.entries:
            obs[name] = self.rows[:, at:at + n].copy()
            at += n
        mask, m = {}, 0
        for name, n in self.heads:
            mask[name] = self.masks[:, m:m + n].copy()
            m += n
        return obs, mask, self.rows[:, at:at + self.priv].copy()

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        if self.k is not None:
            self.lib.rsj_free(self.k)
        self.k = self.lib.rsj_new(self.agents, seed, float(self.reset_args.get("attack_speed", 1.0)), float(self.reset_args.get("bolt_effects", 1.0)), self.threads)
        if drill := self.reset_args.get("drill"):
            self.lib.rsj_drill(self.k, float(drill.get("hp", 0.0)), float(drill.get("prayer", 0.0)), float(drill.get("hit_scale", 1.0)), float(drill.get("jad_hp", 0.0)))
        if self.reset_args.get("tiles"):  # R30: the tile head open (a one-tile step); shut otherwise
            self.lib.rsj_tiles.argtypes = [ctypes.c_void_p, ctypes.c_int32]
            self.lib.rsj_tiles(self.k, 1)
        self.lib.rsj_reset(self.k, *self._out())
        self.done[:], self.ticks = False, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended episode starts over in place (env_step's null act)
        self.lib.rsj_step(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 4] > 0
        self.done = term | trunc
        infos = []
        for r in range(self.agents):
            d = {"success": bool(i[r, 2]), "steps": int(i[r, 5]), "return": float(i[r, 12]), "dealt": int(i[r, 0]), "taken": int(i[r, 1]), "reset": bool(reset[r])}
            if self.done[r]:
                d["fight"] = {"killed": bool(i[r, 2]), "died": bool(i[r, 3]), "timeout": bool(trunc[r]), "ticks": int(i[r, 10]), "goal_left": float(i[r, 11]),
                              "kills": int(i[r, 6]), "jad_swings": int(i[r, 7]), "jad_met": int(i[r, 8])}
            infos.append(d)
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 5].astype(np.int64), "return": i[:, 12].astype(np.float64), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "died": i[:, 3] > 0, "infos": infos}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """One step on this env's own arrays (rs_rl.grade): `acts` int32 (agents x heads), an ended episode's first
        value negative by the caller's hand."""
        self.lib.rsj_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsj_free(self.k)
            self.k = None


# ---- TzKal-Zuk (pvm_inferno's zuk: rl/kernel/src/zuk.rs) ----


def outfit(env, prefix: str) -> None:
    """[env]'s loadouts and the dials they feel into its new kernel, before the reset: `env.kits` (a loadout's text or None
    a fight, rs_rl.byok's), reset_args' `pool` (loadout texts, or brackets, each a list of them: a fight with none of its own
    draws a bracket, then one of its texts, at each episode; which, info.fight's loadout and pool_drawn say),
    `rune_saving` (the world's dial), `xp` (the share of 2009's XP rate it learns at; 0, the
    default, holds its levels to the run's end) and `close_in` (a monster attacked that is on its way to the player and gets
    nowhere, stuck behind another, is walked to after three ticks; off, it is waited for until the attack gives up)."""
    p, a = ctypes.c_void_p, env.reset_args
    kit, pool, dials = (getattr(env.lib, f"{prefix}_{f}") for f in ("kit", "pool", "dials"))
    kit.argtypes, kit.restype = [p, ctypes.c_size_t, ctypes.c_char_p], ctypes.c_int32
    pool.argtypes, pool.restype = [p, ctypes.c_char_p], ctypes.c_int32
    dials.argtypes = [p, ctypes.c_double, ctypes.c_double, ctypes.c_int32]
    for i, text in enumerate(env.kits or []):
        if text is not None and not kit(env.k, i, text.encode()):
            raise ValueError(f"kits[{i}] is no loadout: {text}")
    if entries := list(a.get("pool") or []):
        brackets = entries if isinstance(entries[0], list) else [entries]
        n = pool(env.k, "\n\n".join("\n".join(b) for b in brackets).encode())
        if n < 0:
            raise ValueError(f"reset_args' pool holds a text that is no loadout, the {-n}th over its brackets")
    dials(env.k, float(a.get("rune_saving", 0.0)), float(a.get("xp", 0.0)), int(bool(a.get("close_in"))))


class KernelZukEnv(KernelJadEnv):
    """`agents` players, each in an Inferno arena of its own (pvm_inferno, C7) in the kernel, as KernelJadEnv plays jad:
    task "zuk" TzKal-Zuk alone (wave 69), "inferno" the whole run from wave 1 (reset_args' `wave`: any of 1-69, or [lo, hi]
    for a training start drawn evenly between them each episode) through him, each wave cleared paying a tenth of a kill; the engine's space and pay, an ended episode starting over at its next
    step. reset_args: attack_speed and bolt_effects (the world's dials); the zuk task's cover, late and set, the training
    starts' shares (starts()); `pool`, `rune_saving`, `xp` and `close_in` (outfit). `kits` (an attribute, read at reset): a loadout's text
    (rs_rl.byok's) or None, the fixture's own kit, an arena; with one the loadout heads open (gear to venge)."""

    def __init__(self, agents: int, task: str = "zuk", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        self.lib = lib = load()
        p = ctypes.c_void_p
        lib.rsz_new.restype = p
        lib.rsz_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, ctypes.c_double, ctypes.c_double, ctypes.c_size_t]
        lib.rsz_free.argtypes = [p]
        lib.rsz_starts.argtypes = [p, ctypes.c_double, ctypes.c_double, ctypes.c_double, ctypes.c_double]
        lib.rsz_task.argtypes = [p, ctypes.c_int32, ctypes.c_int32]
        lib.rsz_wave_hi.argtypes = [p, ctypes.c_int32]
        lib.rsz_sizes.argtypes = [p]
        lib.rsz_reset.argtypes = [p] * 7
        lib.rsz_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        self.contract = for_task(contract or load_contract(), task)
        if self.contract.get("task", {}).get("space") != "pvm_inferno" or task not in ("zuk", "inferno"):
            raise ValueError(f"the kernel plays pvm_inferno's zuk or inferno, not {task}")
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.threads, self.task, self.paired = threads, task, False
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        sizes = np.zeros(3, np.uintp)
        lib.rsz_sizes(sizes.ctypes.data_as(p))
        row, nmask, ninfo = (int(x) for x in sizes)
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError("rl/contract.json's pvm_inferno space is not the kernel's: the kernel follows the server's space")
        self.rows, self.masks = np.zeros((agents, row), np.float32), np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done, self.total = np.zeros(agents, bool), np.zeros(agents, np.int64)
        self.kits: list[str | None] | None = None
        self.ticks = 0
        self.k = None

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        if self.k is not None:
            self.lib.rsz_free(self.k)
        self.k = self.lib.rsz_new(self.agents, seed, float(self.reset_args.get("attack_speed", 1.0)), float(self.reset_args.get("bolt_effects", 1.0)), self.threads)
        self.starts(self.reset_args.get("cover", 0.0), self.reset_args.get("late", 0.0), self.reset_args.get("set", 0.0), self.reset_args.get("weak", 0.0))
        wave = self.reset_args.get("wave", 1)
        lo, hi = (69, 0) if self.task == "zuk" else (int(wave[0]), int(wave[1])) if isinstance(wave, (list, tuple)) else (int(wave), 0)
        self.lib.rsz_task(self.k, lo, int(self.contract["task"]["budget"]))
        self.lib.rsz_wave_hi(self.k, hi)
        outfit(self, "rsz")
        self.lib.rsz_reset(self.k, *self._out())
        self.done[:], self.total[:], self.ticks = False, 0, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended episode starts over in place (env_step's null act)
        self.tick(acts)
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 4] > 0
        self.done = term | trunc
        infos = []
        for r in range(self.agents):
            d = {"success": bool(i[r, 2]), "steps": int(i[r, 5]), "return": float(i[r, 10]), "dealt": int(i[r, 0]), "taken": int(i[r, 1]), "reset": bool(reset[r]),
                 "did": "reset" if reset[r] else ""}
            if self.done[r]:
                d["fight"] = self.fight(r)
            infos.append(d)
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 5].astype(np.int64), "return": i[:, 10].astype(np.float64), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "died": i[:, 3] > 0, "infos": infos}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def starts(self, cover: float, late: float, set_up: float = 0.0, weak: float = 0.0) -> None:
        """The training starts from each arena's next episode (zuk::Fight::start_in): the shares begun in the glyph's cover,
        in Jad's phase (Zuk at 241-479, in the cover too) and, of the rest, with a set coming for the glyph (Zuk at 601-1200,
        in the cover), and of those last two the share whose monsters are there from the start at 1 to their full hitpoints;
        all 0, the engine's fight."""
        self.lib.rsz_starts(self.k, float(cover), float(late), float(set_up), float(weak))

    def tick(self, acts: np.ndarray) -> None:
        """One step for a loop that reads this env's own arrays where they lie (rs_rl.fast.FastZuk): `acts` int32 (agents x
        9), an ended episode's first value negative by the caller's hand; the episodes' damage taken kept as step() keeps it."""
        self.lib.rsz_step(self.k, *_acts(self, acts), *self._out())
        self.total = np.where(self.info[:, 4] > 0, 0, self.total) + self.info[:, 1].astype(np.int64)

    def fight(self, r: int) -> dict:
        """InfernoRl.record's info.fight for player r's episode as it ended (zuk::INFO)."""
        i = self.info[r]
        # goal_left: of his hitpoints at the start (one in Jad's phase has him at 241-479)
        return {"killed": bool(i[2]), "died": bool(i[3]), "timeout": bool(self.trunc[r]), "ticks": int(i[8]), "zuk_left": float(i[9]), "goal_left": float(i[9] * 1200 / max(i[12], 1)),
                "kills": int(i[6]), "taken": int(self.total[r]), "start": int(i[11]), "waves_cleared": int(i[7]), "food_used": int(i[13]), "loadout": int(i[14])}

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsz_free(self.k)
            self.k = None


# ---- the whole Fight Cave (pvm_survival's caves: rl/kernel/src/caves.rs) ----


class KernelCavesEnv(Counted):
    """`agents` players, each in a Fight Cave of its own from its start wave through TzTok-Jad (pvm_survival's caves;
    R20) in the kernel, as KernelJadEnv plays jad: the space's observation, masks and act, the task's pay (a tenth of a kill
    a wave cleared, Jad's kill, damage to him, damage taken, death, supplies, time). An ended episode starts over at its next
    step. Task "jad" is the cave started at wave 63 on Jad's budget of 1500 ticks.

    reset_args: attack_speed and bolt_effects (the world's dials); `wave` an int (env_reset's wave) or [lo, hi] drawn evenly
    per episode (1-63); `budget` the episode's ticks (the task's 20000); `drill` = {"hp": a, "prayer": a, "brews": n,
    "restores": n, "hit_scale": s, "jad_hp": a}: the player's hitpoints and prayer as a share taken off (0: full), the kit's
    brews and restores (the kit's 9 and 18), the monsters' hits scaled (1: as rolled), Jad's hitpoints as a share taken off;
    `tiles` (R30, either task): the tile head open (a one-tile step; shut otherwise); `pool`, `rune_saving`, `xp` and `close_in` (outfit).
    `kits` (an attribute, read at reset): a loadout's text (rs_rl.byok's) or None, the cave's own kit, a fight; with one the
    loadout heads open (gear to venge, special), and the attack's blood barrage.
    info.infos[i]["fight"] at an episode's end carries Caves.settle's info.fight (wave reached, waves cleared, doses used,
    prayer Tz-Kih drained, Jad's swings and those met)."""

    def __init__(self, agents: int, task: str = "caves", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        self.lib = lib = load()
        p = ctypes.c_void_p
        lib.rsc_new.restype = p
        lib.rsc_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, ctypes.c_double, ctypes.c_double, ctypes.c_size_t]
        lib.rsc_drill.argtypes = [p, ctypes.c_int32, ctypes.c_int32, ctypes.c_int32, ctypes.c_double, ctypes.c_double, ctypes.c_int32, ctypes.c_int32, ctypes.c_double, ctypes.c_double]
        lib.rsc_free.argtypes = [p]
        lib.rsc_sizes.argtypes = [p]
        lib.rsc_reset.argtypes = [p] * 7
        lib.rsc_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        if task not in ("caves", "jad"):
            raise ValueError(f"the kernel's cave plays pvm_survival's caves or jad, not {task}")
        self.contract = for_task(contract or load_contract(), task)
        if self.contract.get("task", {}).get("space") != "pvm_survival":
            raise ValueError(f"rl/contract.json has no pvm_survival task {task}")
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.threads, self.task, self.paired = threads, task, False
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        sizes = np.zeros(3, np.uintp)
        lib.rsc_sizes(sizes.ctypes.data_as(p))
        row, nmask, ninfo = (int(x) for x in sizes)
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError("rl/contract.json's pvm_survival space is not the kernel's: the kernel follows the server's space")
        self.rows, self.masks = np.zeros((agents, row), np.float32), np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.kits: list[str | None] | None = None
        self.ticks = 0
        self.k = None

    def _out(self):
        return [a.ctypes.data_as(ctypes.c_void_p) for a in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def _arrays(self) -> tuple[dict, dict, np.ndarray]:
        obs, at = {}, 0
        for name, n in self.entries:
            obs[name] = self.rows[:, at:at + n].copy()
            at += n
        mask, m = {}, 0
        for name, n in self.heads:
            mask[name] = self.masks[:, m:m + n].copy()
            m += n
        return obs, mask, self.rows[:, at:at + self.priv].copy()

    def episodes(self) -> tuple[int, int, int]:
        """The start waves and the budget the reset_args give: (lo, hi, budget)."""
        a = self.reset_args
        if self.task == "jad":
            return 63, 63, int(a.get("budget", 1500))
        w = a.get("wave", 1)
        lo, hi = (int(w[0]), int(w[1])) if isinstance(w, (list, tuple)) else (int(w), int(w))
        return lo, hi, int(a.get("budget", 20000))

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        if self.k is not None:
            self.lib.rsc_free(self.k)
        a = self.reset_args
        self.k = self.lib.rsc_new(self.agents, seed, float(a.get("attack_speed", 1.0)), float(a.get("bolt_effects", 1.0)), self.threads)
        d = a.get("drill") or {}
        self.lib.rsc_drill(self.k, *self.episodes(), float(d.get("hp", 0.0)), float(d.get("prayer", 0.0)), int(d.get("brews", -1)), int(d.get("restores", -1)),
                           float(d.get("hit_scale", 1.0)), float(d.get("jad_hp", 0.0)))
        if a.get("tiles"):
            self.lib.rsc_tiles.argtypes = [ctypes.c_void_p, ctypes.c_int32]
            self.lib.rsc_tiles(self.k, 1)
        outfit(self, "rsc")
        self.lib.rsc_reset(self.k, *self._out())
        self.done[:], self.ticks = False, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def fight(self, r: int) -> dict:
        """Caves.settle's info.fight for player r's episode as it ended (caves::INFO)."""
        i = self.info[r]
        return {"killed": bool(i[2]), "died": bool(i[3]), "timeout": bool(self.trunc[r]), "ticks": int(i[10]), "wave": int(i[9]), "start_wave": int(i[17]),
                "waves_cleared": int(i[13]), "goal_left": float(i[11]), "kills": int(i[6]), "doses_used": int(i[14]), "food_used": int(i[20]), "loadout": int(i[21]), "hitpoints_left": int(i[16]),
                "jad_swings": int(i[7]), "jad_met": int(i[8]), "prayer_drained": float(i[15])}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended episode starts over in place (env_step's null act)
        self.tick(acts)
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 4] > 0
        self.done = term | trunc
        infos = []
        for r in range(self.agents):
            d = {"success": bool(i[r, 2]), "steps": int(i[r, 5]), "return": float(i[r, 12]), "dealt": int(i[r, 0]), "taken": int(i[r, 1]), "reset": bool(reset[r]),
                 "shape": {"protected": float(i[r, 18])}, "cleared": int(i[r, 19])}
            if self.done[r]:
                d["fight"] = self.fight(r)
            infos.append(d)
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 5].astype(np.int64), "return": i[:, 12].astype(np.float64), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "died": i[:, 3] > 0, "infos": infos}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """One step for a loop that reads this env's own arrays where they lie (rs_rl.fast): `acts` int32 (agents x 5), an
        ended episode's first value negative by the caller's hand. Not for use beside step()."""
        self.lib.rsc_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsc_free(self.k)
            self.k = None


# ---- General Graardor (boss_graardor's `boss` space: rl/kernel/src/boss.rs) ----

TAKEN_BY = ("graardor_melee", "graardor_ranged", "strongstack", "steelwill", "grimspike")


class KernelBossEnv(Counted):
    """`agents` players, each in a copy of General Graardor's chamber of its own with the boss and his three sergeants
    (boss_graardor) in the kernel: RsSharedVectorEnv's interface over one world's set of boss_graardor players, without
    the world, its observation, masks and act the `boss` space's, so a network moves between them unchanged. An ended
    episode starts over at its next step.

    reset_args: attack_speed (the world's player_attack_speed dial), `boss` as env_reset takes it ({"boss_hp": (0, 1],
    "sergeants": three booleans or how many from Strongstack on, "hit_scale": [0, 1]}: a curriculum's start), and
    `drill` = {"hp": a, "prayer": a}: the player's hitpoints and prayer as a share taken off (0: full), the kernel's own.
    info.infos[i]["fight"] at an episode's end carries Boss.settle's info.fight, and taken_by the fight's damage at the
    player by source (TAKEN_BY)."""

    def __init__(self, agents: int, task: str = "boss_graardor", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        self.lib = lib = load()
        p = ctypes.c_void_p
        lib.rsb_new.restype = p
        lib.rsb_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, ctypes.c_double, ctypes.c_size_t]
        lib.rsb_start.argtypes = [p, ctypes.c_double, ctypes.c_int32, ctypes.c_double, ctypes.c_double, ctypes.c_double]
        lib.rsb_free.argtypes = [p]
        lib.rsb_sizes.argtypes = [p]
        lib.rsb_reset.argtypes = [p] * 7
        lib.rsb_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        self.contract = for_task(contract or load_contract(), task)
        if self.contract.get("task", {}).get("space") != "boss" or task != "boss_graardor":
            raise ValueError(f"the kernel plays boss_graardor, not {task}")
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.threads, self.task, self.paired = threads, task, False
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        sizes = np.zeros(3, np.uintp)
        lib.rsb_sizes(sizes.ctypes.data_as(p))
        row, nmask, ninfo = (int(x) for x in sizes)
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError("rl/contract.json's boss space is not the kernel's: the kernel follows the server's space")
        self.rows, self.masks = np.zeros((agents, row), np.float32), np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.ticks = 0
        self.k = None

    def _out(self):
        return [a.ctypes.data_as(ctypes.c_void_p) for a in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def _arrays(self) -> tuple[dict, dict, np.ndarray]:
        obs, at = {}, 0
        for name, n in self.entries:
            obs[name] = self.rows[:, at:at + n].copy()
            at += n
        mask, m = {}, 0
        for name, n in self.heads:
            mask[name] = self.masks[:, m:m + n].copy()
            m += n
        return obs, mask, self.rows[:, at:at + self.priv].copy()

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        if self.k is not None:
            self.lib.rsb_free(self.k)
        self.k = self.lib.rsb_new(self.agents, seed, float(self.reset_args.get("attack_speed", 1.0)), self.threads)
        start, drill = self.reset_args.get("boss") or {}, self.reset_args.get("drill") or {}
        sg = start.get("sergeants", 3)
        bits = sum(1 << k for k in range(3) if (k < sg if isinstance(sg, int) else bool(sg[k])))
        self.lib.rsb_start(self.k, float(start.get("boss_hp", 1.0)), bits, float(start.get("hit_scale", 1.0)), float(drill.get("hp", 0.0)), float(drill.get("prayer", 0.0)))
        self.lib.rsb_reset(self.k, *self._out())
        self.done[:], self.ticks = False, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended episode starts over in place (env_step's null act)
        self.lib.rsb_step(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 4] > 0
        self.done = term | trunc
        infos = []
        for r in range(self.agents):
            d = {"success": bool(i[r, 2]), "steps": int(i[r, 5]), "ticks": int(i[r, 6]), "return": float(i[r, 7]), "dealt": int(i[r, 0]), "dealt_share": float(i[r, 0]) / 255.0,
                 "taken": int(i[r, 1]), "reset": bool(reset[r]), "shape": {"protected": float(i[r, 17])}}
            if self.done[r]:
                d["fight"] = {"killed": bool(i[r, 2]), "kills": int(i[r, 2]), "trip": False, "died": bool(i[r, 3]), "timeout": bool(trunc[r]), "ticks": int(i[r, 6]),
                              "boss_left": float(i[r, 10]), "dealt_boss": int(i[r, 11]), "taken": int(i[r, 12]), "minion_kills": int(i[r, 8]), "food_used": int(i[r, 13]),
                              "doses_used": int(i[r, 14]), "hitpoints_left": int(i[r, 15]), "prayed_right": float(i[r, 16]),
                              "taken_by": dict(zip(TAKEN_BY, map(int, i[r, 19:24])))}
            infos.append(d)
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 5].astype(np.int64), "return": i[:, 7].astype(np.float64), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "died": i[:, 3] > 0, "infos": infos}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """One step for a loop that reads this env's own arrays where they lie (rs_rl.fast): `acts` int32 (agents x 7), an
        ended episode's first value negative by the caller's hand. Not for use beside step()."""
        self.lib.rsb_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsb_free(self.k)
            self.k = None


# ---- the God Wars generals past Graardor (boss_zilyana, boss_kreearra, boss_kril: the `boss_gwd` space, rl/kernel/src/gwd.rs) ----

GWD_TASKS = {"boss_zilyana": 1, "boss_kreearra": 2, "boss_kril": 3}
GWD_KEYS = {1: "zilyana", 2: "kreearra", 3: "kril"}
GWD_TAKEN_BY = ("boss_melee", "boss_ranged", "boss_magic", "melee_guard", "magic_guard", "ranged_guard")


class KernelGwdEnv(KernelBossEnv):
    """`agents` players, each in a copy of a God Wars general's chamber of its own with the general and its three
    bodyguards (boss_zilyana, boss_kreearra or boss_kril) in the kernel, as KernelBossEnv plays boss_graardor: the
    `boss_gwd` space's observation, masks and act. reset_args as KernelBossEnv's (`boss`'s "sergeants" are the
    bodyguards: melee, magic, ranged), and bolt_effects (the world's dial: Kree'arra's kit shoots diamond bolts (e)).
    info.infos[i]["fight"] at an episode's end carries Boss.settle's info.fight with `general`, and taken_by the
    fight's damage at the player by source (GWD_TAKEN_BY)."""

    def __init__(self, agents: int, task: str = "boss_kril", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        if task not in GWD_TASKS:
            raise ValueError(f"the kernel's God Wars env plays {', '.join(GWD_TASKS)}, not {task}")
        self.lib = lib = load()
        p = ctypes.c_void_p
        lib.rsg_new.restype = p
        lib.rsg_new.argtypes = [ctypes.c_int32, ctypes.c_size_t, ctypes.c_int64, ctypes.c_double, ctypes.c_double, ctypes.c_size_t]
        lib.rsg_start.argtypes = [p, ctypes.c_double, ctypes.c_int32, ctypes.c_double, ctypes.c_double, ctypes.c_double]
        lib.rsg_free.argtypes = [p]
        lib.rsg_sizes.argtypes = [p]
        lib.rsg_reset.argtypes = [p] * 7
        lib.rsg_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        self.general = GWD_TASKS[task]
        self.contract = for_task(contract or load_contract(), task)
        if self.contract.get("task", {}).get("space") != "boss_gwd":
            raise ValueError(f"{task}'s space is not boss_gwd in the contract")
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.threads, self.task, self.paired = threads, task, False
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        sizes = np.zeros(3, np.uintp)
        lib.rsg_sizes(sizes.ctypes.data_as(p))
        row, nmask, ninfo = (int(x) for x in sizes)
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError("rl/contract.json's boss_gwd space is not the kernel's: the kernel follows the server's space")
        self.rows, self.masks = np.zeros((agents, row), np.float32), np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.ticks = 0
        self.k = None

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        if self.k is not None:
            self.lib.rsg_free(self.k)
        args = self.reset_args
        self.k = self.lib.rsg_new(self.general, self.agents, seed, float(args.get("attack_speed", 1.0)), float(args.get("bolt_effects", 1.0)), self.threads)
        start, drill = args.get("boss") or {}, args.get("drill") or {}
        sg = start.get("sergeants", 3)
        bits = sum(1 << k for k in range(3) if (k < sg if isinstance(sg, int) else bool(sg[k])))
        self.lib.rsg_start(self.k, float(start.get("boss_hp", 1.0)), bits, float(start.get("hit_scale", 1.0)), float(drill.get("hp", 0.0)), float(drill.get("prayer", 0.0)))
        self.lib.rsg_reset(self.k, *self._out())
        self.done[:], self.ticks = False, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended episode starts over in place (env_step's null act)
        self.lib.rsg_step(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 4] > 0
        self.done = term | trunc
        infos = []
        for r in range(self.agents):
            d = {"success": bool(i[r, 2]), "steps": int(i[r, 5]), "ticks": int(i[r, 6]), "return": float(i[r, 7]), "dealt": int(i[r, 0]), "dealt_share": float(i[r, 0]) / 255.0,
                 "taken": int(i[r, 1]), "reset": bool(reset[r]), "shape": {"protected": float(i[r, 17])}}
            if self.done[r]:
                d["fight"] = {"killed": bool(i[r, 2]), "kills": int(i[r, 2]), "trip": False, "died": bool(i[r, 3]), "timeout": bool(trunc[r]), "ticks": int(i[r, 6]),
                              "boss_left": float(i[r, 10]), "dealt_boss": int(i[r, 11]), "taken": int(i[r, 12]), "minion_kills": int(i[r, 8]), "food_used": int(i[r, 13]),
                              "doses_used": int(i[r, 14]), "hitpoints_left": int(i[r, 15]), "prayed_right": float(i[r, 16]), "general": GWD_KEYS[self.general],
                              "taken_by": dict(zip(GWD_TAKEN_BY, map(int, i[r, 19:25])))}
            infos.append(d)
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 5].astype(np.int64), "return": i[:, 7].astype(np.float64), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "died": i[:, 3] > 0, "infos": infos}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """As KernelBossEnv.tick."""
        self.lib.rsg_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsg_free(self.k)
            self.k = None


# ---- the seat's episodes (boss_seat's fights and trips, boss_seat_hour's hours: rl/kernel/src/seat.rs) ----

# The team fights (boss_team's tasks, platform.rl.Team): each its boss, after BOSSES in seat::TEAM_BOSSES
TEAM_TASKS = {"boss_kalphiteking": "kalphiteking", "boss_six": "six"}
SEAT_TASKS = ("boss_seat", "boss_seat_hour", *TEAM_TASKS)
BOSSES = ("graardor", "zilyana", "kreearra", "kril", "kq", "dks", "mole", "chaos", "kbd", "corp")  # seat::BOSSES
PORTED = BOSSES  # seat::PORTED: the bosses whose ports pass tier 3 (the seat's draws)
SEAT_BOSSES = BOSSES[:5]  # boss_seat's general entry; the later ones are the hour's alone
LEVELS = ("Attack", "Strength", "Defence", "Hitpoints", "Prayer")
BOSS_KITS = ("budget", "mid", "bis", "max")  # env_reset's boss_kit (Boss.TIERS, kits::TIERS): every boss's kit at that tier (R29)
LEGS = ("inbound", "out", "bank", "death", "kits", "spares")


SUMMONS = ("yak", "unicorn", "titan", "tortoise", "bunyip")  # seat::SUMMONS (Boss.SUMMONS): the familiars a seat's trip can bring


def familiar_weights(k: str | dict | None) -> list[float]:
    """env_reset's familiar as the kernel's weights (none, then SUMMONS' order): a key, none, "none=0.7,yak=0.3", or
    those weights as a dict (rs_rl.fast.pvm_extras' form)."""
    if isinstance(k, dict):
        k = ",".join(f"{key}={v}" for key, v in k.items())
    if k in (None, "none"):
        return [1.0] + [0.0] * len(SUMMONS)
    keys = ("none",) + SUMMONS
    if "=" not in k:
        if k not in SUMMONS:
            raise ValueError(f"familiar: none or one of {SUMMONS}")
        return [float(x == k) for x in keys]
    w = dict.fromkeys(keys, 0.0)
    for part in k.split(","):
        key, v = part.split("=")
        if key not in w or float(v) < 0:
            raise ValueError(f"familiar: key=weight with keys {keys}")
        w[key] = float(v)
    if sum(w.values()) <= 0:
        raise ValueError("familiar: the weights sum to more than 0")
    return [w[x] / sum(w.values()) for x in keys]


class KernelSeatEnv(Counted):
    """`agents` players, each in a boss's room of its own, the seat's episodes in the kernel: boss_seat's single fights
    (or with reset_args' trip, its trips) and boss_seat_hour's hours from a bank, RsSharedVectorEnv's interface over a
    world's set of those players without the world: the observation, masks and act are the task's space, so a network
    moves between them unchanged. An ended episode starts over at its next step.

    reset_args, as env_reset takes them: room (R41: each `room` rows in turn a party at one boss, sharing its fight, every
    episode the hour's one trip, a member's restart rejoining the fight as it stands) and one_trip (boss_seat_hour's first
    trip only), trip (boss_seat), general (one of PORTED) or bosses (a list of them, or a dict
    of each one's weight: an episode draws one; default every ported one evenly), legs ({inbound, out, bank, death, kits, spares}: boss_seat_hour), account
    ({"stats": {Attack.., Prayer}, "supplies": (0-1]} or {"draw": true}: levels and supplies only, the kit's gear; or
    {"worn", "inventory"}: an account's own gear and pack at the boss_pvm lairs, one the kernel's own kits list, R10),
    attack_speed, `boss` ({boss_hp, sergeants, hit_scale}: a curriculum's start) and `drill` ({hp, prayer}: the
    kernel's own; swing: R23's swing-timer drill, a boss_pvm lair's boss's attack timer that many ticks ahead whenever
    he stands), and the fast path's own: `price_fights` (a single fight's death priced as a trip's) and `short`
    ({share, scale}: that share of episodes on kits whose supplies are scaled by scale), tiles (R30: the tile head open). familiar (R43: none, a key of
    SUMMONS or weights such as "none=0.7,yak=0.15,unicorn=0.15" each trip draws by; absent, none, where the engine's
    boss_trip draws one of the first three) and prayer_pay (R43's
    probe, the kernel's own: {melee, ranged, magic} weights on the step's prayer correctness by the swing's style) and kit_draw (R43's gear draw,
    the kernel's own: {"tank": share}, each kit's defender the best the levels allow, that share on a brew-and-restore pack) and floor (R43:
    the bosses' and bodyguards' drops on the room's floor as the engine rolls them, the inventory head's takes open) and
    bolt_effects (the world's dial, Express 2: a ranged loadout's enchanted bolts), walk_back (a party's member that died or
    left stands outside for its legs back before it comes in again, info 40 its steps there) and carry (a team fight won goes
    on into the next on what each standing seat has left, not in a new kit) and pool (the loadouts the episodes draw
    from, as the duels' have it: seat_pool; a party of `room` draws a whole side's entry together, a member that starts over
    under one it has played draws the next; pool_drawn tells). `kits`: one a row, None or a loadout's text (rs_rl.byok) the
    row's player brings to every episode: its gear, levels, supplies and familiar. info.infos[i]["fight"] at an episode's end carries Boss.settle's info.fight for the seat (the
    hour's fields too) and whether it drew the short kit."""

    def __init__(self, agents: int, task: str = "boss_seat_hour", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        if task not in SEAT_TASKS:
            raise ValueError(f"the kernel's seat plays {SEAT_TASKS}, not {task}")
        self.lib = lib = load()
        p = ctypes.c_void_p
        lib.rss_new.restype = p
        lib.rss_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, ctypes.c_int32, ctypes.c_double, ctypes.c_uint32, ctypes.c_size_t]
        lib.rss_start.argtypes = [p, ctypes.c_double, ctypes.c_int32, ctypes.c_double, ctypes.c_double, ctypes.c_double]
        lib.rss_account.argtypes = [p, ctypes.c_int32, p, ctypes.c_double]
        lib.rss_legs.argtypes = [p, p]
        lib.rss_weights.argtypes = [p, p]
        lib.rss_pay.argtypes = [p, ctypes.c_int32, ctypes.c_double, ctypes.c_double]
        lib.rss_rolls.argtypes = [p, p, ctypes.c_size_t]
        lib.rss_free.argtypes = [p]
        lib.rss_sizes.argtypes = [p, p]
        lib.rss_reset.argtypes = [p] * 7
        lib.rss_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        self.contract = for_task(contract or load_contract(), task)
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.threads, self.task, self.paired = threads, task, False
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        self.k, self.kits = None, None
        self._make(0)
        sizes = np.zeros(3, np.uintp)
        lib.rss_sizes(self.k, sizes.ctypes.data_as(p))
        row, nmask, ninfo = (int(x) for x in sizes)
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError(f"rl/contract.json's {task} space is not the kernel's: the kernel follows the server's space")
        self.rows, self.masks = np.zeros((agents, row), np.float32), np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.ticks = 0

    def mode(self) -> int:
        """seat::FIGHT, TRIP or HOUR (a team fight's is its own: seat::Episode::team)."""
        return 2 if self.task == "boss_seat_hour" else 1 if self.reset_args.get("trip") and self.task not in TEAM_TASKS else 0

    def bosses(self) -> int:
        a = self.reset_args
        if self.task in TEAM_TASKS:
            return 1 << (len(BOSSES) + list(TEAM_TASKS).index(self.task))
        hour = self.task == "boss_seat_hour"
        names = [a["general"]] if a.get("general") else [b for b in a.get("bosses") or PORTED if hour or b in SEAT_BOSSES]
        if missing := set(names) - set(PORTED):
            raise ValueError(f"the kernel has no room for {sorted(missing)} yet (ported: {PORTED})")
        if not hour and (later := set(names) - set(SEAT_BOSSES)):
            raise ValueError(f"boss_seat names only {SEAT_BOSSES}: {sorted(later)} are the hour's")
        return sum(1 << BOSSES.index(b) for b in names)

    def weigh(self, w: dict[str, float]) -> None:
        """Each boss's weight of the draws (reset_args' bosses as a dict) from each row's next episode on, the kernel kept:
        rs_rl.fast's --pvm-deficit shares."""
        self.reset_args["bosses"] = dict(w)
        self._weights(w)

    def _weights(self, w: dict[str, float]) -> None:
        wv = np.array([float(w.get(b, 1.0)) for b in BOSSES], np.float64)
        self.lib.rss_weights(self.k, wv.ctypes.data_as(ctypes.c_void_p))

    def _make(self, seed: int) -> None:
        a, p = self.reset_args, ctypes.c_void_p
        if self.k is not None:
            self.lib.rss_free(self.k)
        self.k = self.lib.rss_new(self.agents, seed, self.mode(), float(a.get("attack_speed", 1.0)), self.bosses(), self.threads)
        start, drill = a.get("boss") or {}, a.get("drill") or {}
        sg = start.get("sergeants", 3)
        bits = sum(1 << k for k in range(3) if (k < sg if isinstance(sg, int) else bool(sg[k])))
        self.lib.rss_start(self.k, float(start.get("boss_hp", 1.0)), bits, float(start.get("hit_scale", 1.0)), float(drill.get("hp", 0.0)), float(drill.get("prayer", 0.0)))
        if "swing" in drill:  # R23's swing-timer drill: a boss_pvm lair's boss's attack timer this many ticks ahead whenever he stands
            self.lib.rss_swing.argtypes = [p, ctypes.c_int32]
            self.lib.rss_swing(self.k, int(drill["swing"]))
        acct = a.get("account") or {}
        levels = np.array([int((acct.get("stats") or {}).get(n, 0)) for n in LEVELS], np.int32)
        self.lib.rss_account(self.k, int(bool(acct.get("draw"))), levels.ctypes.data_as(p), float(acct.get("supplies", 1.0)))
        if acct.get("worn") is not None or acct.get("inventory") is not None:
            self._own(acct)
        elif acct.get("gear", "kit") != "kit":
            raise ValueError(f"the kernel's seat plays an account in its kit's gear only, not gear {acct['gear']!r} (Boss.MID_GEAR, SEAT_WORN)")
        legs = a.get("legs")
        lv = np.array([int(legs.get(n, -1)) for n in LEGS] if legs else [-1] * 6, np.int32)
        self.lib.rss_legs(self.k, lv.ctypes.data_as(p))
        self._weights(a.get("bosses") if isinstance(a.get("bosses"), dict) else {})
        short = a.get("short") or {}
        self.lib.rss_pay(self.k, int(bool(a.get("price_fights"))), float(short.get("share", 0.0)), float(short.get("scale", 1.0)))
        if a.get("boss_kit"):
            self.lib.rss_kit.argtypes = [p, ctypes.c_int32]
            self.lib.rss_kit(self.k, BOSS_KITS.index(a["boss_kit"]) + 1)
        fam = familiar_weights(a.get("familiar"))
        if fam[0] < 1.0:  # R43: each trip's familiar drawn by these weights (none, then SUMMONS'); none alone otherwise
            self.lib.rss_familiar.argtypes = [p, p]
            fw = np.array(fam, np.float64)  # (R39: a titan drawn where a room has no titan's port is none: seat::Room::titan_ok)
            self.lib.rss_familiar(self.k, fw.ctypes.data_as(p))
        if (kd := a.get("kit_draw")) is not None:  # R43's gear draw: the best defender, and the tank pack in this share
            self.lib.rss_gear.argtypes = [p, ctypes.c_double]
            self.lib.rss_gear(self.k, float(kd.get("tank", 0.0)))
        if a.get("floor"):  # R43's floor: the bosses' drops on the room's floor (rs_kernel::floor) and the inventory head's takes open
            self.lib.rss_floor.argtypes = [p, ctypes.c_int32]
            self.lib.rss_floor(self.k, 1)
        if pp := a.get("prayer_pay"):  # R43's prayer probe: the pay on each style's (melee, ranged, magic) prayer correctness
            self.lib.rss_prayer_pay.argtypes = [p, p]
            pw = np.array([float(pp.get(k, 0.0)) for k in ("melee", "ranged", "magic")], np.float64)
            self.lib.rss_prayer_pay(self.k, pw.ctypes.data_as(p))
        if a.get("tiles"):  # R30: the tile head open (a one-tile step); shut otherwise
            self.lib.rss_tiles.argtypes = [p, ctypes.c_int32]
            self.lib.rss_tiles(self.k, 1)
        if a.get("switch"):  # R30 (c): the set head open and the kit's second set packed; shut otherwise
            self.lib.rss_switch.argtypes = [p, ctypes.c_int32]
            self.lib.rss_switch(self.k, 1)
        if a.get("rune_saving"):  # R30: the world's rune_saving dial for a spell kit's casts (Express 0.9); 0 off
            self.lib.rss_rune_saving.argtypes = [p, ctypes.c_double]
            self.lib.rss_rune_saving(self.k, float(a["rune_saving"]))
        if a.get("respawn", 1.0) != 1.0:  # the world's respawn dial (Scaling.respawn, Express 2): a trip's boss stands again sooner
            self.lib.rss_respawn.argtypes = [p, ctypes.c_double]
            self.lib.rss_respawn(self.k, float(a["respawn"]))
        if a.get("one_trip"):  # R41: an hour's first trip only, ended by its leave or death (no restock)
            if self.task != "boss_seat_hour":
                raise ValueError("one_trip: a boss_seat_hour task's")
            self.lib.rss_one_trip.argtypes = [p, ctypes.c_int32]
            self.lib.rss_one_trip(self.k, 1)
        if int(a.get("room", 1)) > 1:  # R41: each `room` rows in turn a party at one boss, each episode one trip
            room = int(a["room"])
            if self.agents % room or bin(self.bosses()).count("1") != 1 or self.task not in ("boss_seat_hour", *TEAM_TASKS):
                raise ValueError("room: a boss_seat_hour task at one boss or a team fight, dividing its players")
            self.lib.rss_room.argtypes = [p, ctypes.c_size_t]
            self.lib.rss_room(self.k, room)
        if a.get("bolt_effects", 1.0) != 1.0:  # the world's bolt_effects dial (Express 2) for a ranged loadout's bolts
            self.lib.rss_bolt_effects.argtypes = [p, ctypes.c_double]
            self.lib.rss_bolt_effects(self.k, float(a["bolt_effects"]))
        if a.get("walk_back") or a.get("carry"):  # a party's member walks its legs back; a team fight won goes on into the next
            self.lib.rss_trip.argtypes = [p, ctypes.c_int32, ctypes.c_int32]
            self.lib.rss_trip(self.k, int(bool(a.get("walk_back"))), int(bool(a.get("carry"))))
        self.lib.rss_loadout.argtypes = [p, ctypes.c_size_t, ctypes.c_char_p]
        for r, kit in enumerate(self.kits or []):
            if kit and not self.lib.rss_loadout(self.k, r, kit.encode()):
                raise ValueError(f"kits[{r}] is no loadout a boss's room plays: {kit}")
        if a.get("pool"):
            self.lib.rss_pool.argtypes = [p, ctypes.c_char_p, ctypes.c_int64]
            if not self.lib.rss_pool(self.k, pool_text(a["pool"]), seed):
                raise ValueError("reset_args' pool holds a text that is no loadout a boss's room plays")

    def _own(self, acct: dict) -> None:
        """R10: an account with its own gear and pack (Boss.own) for every player, as the kernel's own kits have it
        (rl/kernel/tests/golden/own_kits.txt); one it has not, or a general in the draw, is refused, never played in a kit's gear."""
        worn = np.array([int(w["id"]) for w in acct.get("worn") or []], np.int32)
        inv = np.ascontiguousarray(np.array([[int(s["id"]), int(s.get("count", 1))] for s in acct.get("inventory") or []], np.int32).reshape(-1, 2))
        p = ctypes.c_void_p
        self.lib.rss_own.restype = ctypes.c_int32
        self.lib.rss_own.argtypes = [p, p, ctypes.c_size_t, p, ctypes.c_size_t]
        if self.lib.rss_own(self.k, worn.ctypes.data_as(p), len(worn), inv.ctypes.data_as(p), len(inv)) != 0:
            raise ValueError("the kernel has no own kit for this account's worn and inventory (KernelOwnKitGoldenTest's own_kits.txt)")
        if generals := [b for k, b in enumerate(BOSSES[:4]) if self.bosses() >> k & 1]:
            raise ValueError(f"an own kit plays the boss_pvm lairs only, not {generals}")

    def _out(self):
        return [a.ctypes.data_as(ctypes.c_void_p) for a in (self.rows, self.masks, self.rew, self.term, self.trunc, self.info)]

    def _arrays(self) -> tuple[dict, dict, np.ndarray]:
        obs, at = {}, 0
        for name, n in self.entries:
            obs[name] = self.rows[:, at:at + n].copy()
            at += n
        mask, m = {}, 0
        for name, n in self.heads:
            mask[name] = self.masks[:, m:m + n].copy()
            m += n
        return obs, mask, self.rows[:, at:at + self.priv].copy()

    def rolls(self, seeds: np.ndarray) -> None:
        """Each player's generators and restore clocks before the step that starts its episode (n x 3: seed, the
        stats' clock, special energy's; a negative seed leaves it): a world's forced rolls (Rolls.pair, Rolls.area)."""
        r = np.ascontiguousarray(seeds, np.int64)
        if r.shape != (self.agents, 3):
            raise ValueError(f"rolls are {self.agents} x 3, not {r.shape}")
        self.lib.rss_rolls(self.k, r.ctypes.data_as(ctypes.c_void_p), r.size)

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        self._make(seed)
        self.lib.rss_reset(self.k, *self._out())
        self.done[:], self.ticks = False, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def fight(self, r: int) -> dict:
        """Boss.settle's info.fight for player r's episode as it ended."""
        i, hour, trip = self.info[r], self.task == "boss_seat_hour", self.mode() > 0
        out = {"killed": bool(i[24] > 0), "kills": int(i[24]), "trip": trip, "died": bool(i[3]), "timeout": bool(self.trunc[r]), "ticks": int(i[6]),
               "boss_left": float(i[10]), "dealt_boss": int(i[11]), "taken": int(i[12]), "minion_kills": int(i[8]), "food_used": int(i[13]),
               "doses_used": int(i[14]), "hitpoints_left": int(i[15]), "prayed_right": float(i[16]), "general": (*BOSSES, *TEAM_TASKS.values())[int(i[33])],
               "taken_by": self.taken_by(i), "short": bool(i[39])}
        if trip:
            out |= {"familiar": "none", "familiar_out": False, "gp_lost": int(i[30]), "drop_gp": int(i[31]), "teleported": bool(i[32])}
        if hour:
            out |= {"hour": True, "trips": int(i[27]), "leaves": int(i[26]), "deaths": int(i[25]), "leg_ticks": int(i[28]), "kits_left": int(i[29]),
                    "kills_hour": float(i[35]), "spares_left": int(i[34])}
        return out

    @staticmethod
    def taken_by(i: np.ndarray) -> dict:
        """The episode's damage at the player by its room's sources (seat::Episode::info: 19-23, then 36-38)."""
        boss = (*BOSSES, *TEAM_TASKS.values())[int(i[33])]
        names = TAKEN_BY if boss == "graardor" else GWD_TAKEN_BY if boss in ("zilyana", "kreearra", "kril") else PVM_SOURCES.get(f"boss_{boss}", ())
        return dict(zip(names, map(int, np.concatenate([i[19:24], i[36:39]]))))

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended episode starts over in place (env_step's null act)
        self.lib.rss_step(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 4] > 0
        self.done = term | trunc
        infos = []
        for r in range(self.agents):
            d = {"success": bool(i[r, 2]), "steps": int(i[r, 5]), "ticks": int(i[r, 6]), "return": float(i[r, 7]), "dealt": int(i[r, 0]), "dealt_share": float(i[r, 0]) / 255.0,
                 "taken": int(i[r, 1]), "reset": bool(reset[r]), "shape": {"protected": float(i[r, 17])}}
            if i[r, 40] > 0:
                d["benched"] = True  # Boss.settle's benched step: a fallen seat waiting outside its team's fight, no fight of its own
            elif self.done[r]:
                d["fight"] = self.fight(r)
            infos.append(d)
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 5].astype(np.int64), "return": i[:, 7].astype(np.float64), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "died": i[:, 3] > 0, "infos": infos}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """One step for a loop that reads this env's own arrays where they lie (rs_rl.fast): `acts` int32 (agents x 10),
        an ended episode's first value negative by the caller's hand. Not for use beside step()."""
        self.lib.rss_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rss_free(self.k)
            self.k = None


# ---- the boss_pvm lairs (rl/kernel/src/pvm.rs and a Lair a boss) ----

# each lair's info.taken_by sources (pvm.rs's taken_by, its Lair::sources' order) as a world's Boss.account keys begin
PVM_SOURCES = {"boss_dks": ("dagannoth_prime", "dagannoth_supreme", "dagannoth_rex", "spinolyp"), "boss_kq": ("kq", "kalphite_guardian"), "boss_corp": ("corp",)}
# the hitpoints of each form or king the damage share is of (Boss.General.hp)
PVM_HP = {"boss_dks": 255, "boss_kq": 255, "boss_corp": 2000}
# the King Black Dragon's melee and each breath; the Giant Mole's melee; the Chaos Elemental's Discord in each style,
# Confusion, Madness, then its ground's wolves, scorpions and rogues (the world splits no breath by kind and accounts
# none of the elemental's swings)
PVM_SOURCES |= {"boss_kbd": ("melee", "fire", "shock", "poison", "ice"), "boss_mole": ("melee",),
                "boss_chaos": ("discord_melee", "discord_ranged", "discord_magic", "confusion", "madness", "others")}
PVM_HP |= {"boss_kbd": 240, "boss_mole": 200, "boss_chaos": 250}


class KernelPvmEnv(KernelBossEnv):
    """`agents` players, each in a copy of a boss_pvm task's lair of its own (boss_dks: the Dagannoth Kings and the
    Spinolyps) in the kernel: as KernelBossEnv, with the `boss_pvm` space's rows, masks and act. reset_args as
    KernelBossEnv's (`boss`'s "sergeants": which of npc slots 1-3 stand). info.infos[i]["fight"] at an episode's end
    carries Boss.settle's info.fight, its taken_by the fight's damage at the player by source (PVM_SOURCES)."""

    def __init__(self, agents: int, task: str = "boss_dks", contract: dict | None = None, reset_args: dict | None = None, threads: int = 4):
        self.lib = lib = load()
        p = ctypes.c_void_p
        lib.rsp_new.restype = p
        lib.rsp_new.argtypes = [ctypes.c_size_t, ctypes.c_int64, ctypes.c_char_p, ctypes.c_double, ctypes.c_size_t]
        lib.rsp_start.argtypes = [p, ctypes.c_double, ctypes.c_int32, ctypes.c_double, ctypes.c_double, ctypes.c_double]
        lib.rsp_free.argtypes = [p]
        lib.rsp_sizes.argtypes = [p]
        lib.rsp_reset.argtypes = [p] * 7
        lib.rsp_step.argtypes = [p, p, ctypes.c_size_t] + [p] * 6
        if task not in PVM_SOURCES:
            raise ValueError(f"the kernel's boss_pvm lairs are {', '.join(PVM_SOURCES)}, not {task}")
        self.contract = for_task(contract or load_contract(), task)
        if self.contract.get("task", {}).get("space") != "boss_pvm":
            raise ValueError(f"{task} is no boss_pvm task in rl/contract.json")
        self.single_observation_space, self.single_action_space = spaces(self.contract)
        self.agents = self.num_envs = agents
        self.observation_space = gym.vector.utils.batch_space(self.single_observation_space, agents)
        self.action_space = gym.vector.utils.batch_space(self.single_action_space, agents)
        self.reset_args = reset_args or {}
        self.threads, self.task, self.paired = threads, task, False
        self.metadata = {"autoreset_mode": _next_step()}
        self.entries = [(e["name"], int(np.prod(e["shape"]))) for e in self.contract["observation"]]
        self.heads = [(m["name"], int(np.prod(m["shape"]))) for m in self.contract["masks"]]
        self.priv = int(self.contract["privileged"][0]["shape"][0])
        sizes = np.zeros(3, np.uintp)
        lib.rsp_sizes(sizes.ctypes.data_as(p))
        row, nmask, ninfo = (int(x) for x in sizes)
        if sum(n for _, n in self.entries) + self.priv != row or sum(n for _, n in self.heads) != nmask:
            raise ValueError("rl/contract.json's boss_pvm space is not the kernel's: the kernel follows the server's space")
        self.rows, self.masks = np.zeros((agents, row), np.float32), np.zeros((agents, nmask), np.int8)
        self.rew, self.term, self.trunc = np.zeros(agents), np.zeros(agents, np.uint8), np.zeros(agents, np.uint8)
        self.info = np.zeros((agents, ninfo), np.float32)
        self.done = np.zeros(agents, bool)
        self.ticks = 0
        self.k = None

    def reset(self, *, seed=None, options=None):
        seed = int(seed if seed is not None else np.random.default_rng().integers(1 << 40))
        if self.k is not None:
            self.lib.rsp_free(self.k)
        self.k = self.lib.rsp_new(self.agents, seed, self.task.encode(), float(self.reset_args.get("attack_speed", 1.0)), self.threads)
        start, drill = self.reset_args.get("boss") or {}, self.reset_args.get("drill") or {}
        sg = start.get("sergeants", 3)
        bits = sum(1 << k for k in range(3) if (k < sg if isinstance(sg, int) else bool(sg[k])))
        self.lib.rsp_start(self.k, float(start.get("boss_hp", 1.0)), bits, float(start.get("hit_scale", 1.0)), float(drill.get("hp", 0.0)), float(drill.get("prayer", 0.0)))
        self.lib.rsp_reset(self.k, *self._out())
        self.done[:], self.ticks = False, 0
        obs, mask, priv = self._arrays()
        return obs, {"mask": mask, "privileged": priv, "tick": np.zeros(self.agents, np.int64), "reset_ms": np.zeros(self.agents)}

    def step(self, actions):
        acts = np.ascontiguousarray(actions, np.int32).reshape(self.agents, -1).copy()
        acts[self.done, 0] = -1  # an ended episode starts over in place (env_step's null act)
        self.lib.rsp_step(self.k, *_acts(self, acts), *self._out())
        self.ticks += 1
        obs, mask, priv = self._arrays()
        term, trunc, i = self.term.astype(bool), self.trunc.astype(bool), self.info
        reset = i[:, 4] > 0
        self.done = term | trunc
        sources, hp = PVM_SOURCES[self.task], PVM_HP[self.task]
        infos = []
        for r in range(self.agents):
            d = {"success": bool(i[r, 2]), "steps": int(i[r, 5]), "ticks": int(i[r, 6]), "return": float(i[r, 7]), "dealt": int(i[r, 0]), "dealt_share": float(i[r, 0]) / hp,
                 "taken": int(i[r, 1]), "reset": bool(reset[r]), "shape": {"protected": float(i[r, 17])}}
            if self.done[r]:
                d["fight"] = {"killed": bool(i[r, 2]), "kills": int(i[r, 2]), "trip": False, "died": bool(i[r, 3]), "timeout": bool(trunc[r]), "ticks": int(i[r, 6]),
                              "boss_left": float(i[r, 10]), "dealt_boss": int(i[r, 11]), "taken": int(i[r, 12]), "minion_kills": int(i[r, 8]), "food_used": int(i[r, 13]),
                              "doses_used": int(i[r, 14]), "hitpoints_left": int(i[r, 15]), "prayed_right": float(i[r, 16]), "general": self.task.removeprefix("boss_"),
                              "taken_by": dict(zip(sources, map(int, i[r, 19:19 + len(sources)])))}
            infos.append(d)
        info = {"mask": mask, "privileged": priv, "tick": np.full(self.agents, self.ticks), "delay": np.zeros(self.agents, np.int64), "reset": reset,
                "success": i[:, 2] > 0, "steps": i[:, 5].astype(np.int64), "return": i[:, 7].astype(np.float64), "dealt": i[:, 0].astype(np.int64),
                "taken": i[:, 1].astype(np.int64), "died": i[:, 3] > 0, "infos": infos}
        return obs, self.rew.astype(np.float32), term, trunc, info

    def tick(self, acts: np.ndarray) -> None:
        """As KernelBossEnv.tick, for a boss_pvm lair."""
        self.lib.rsp_step(self.k, *_acts(self, acts), *self._out())

    def close_extras(self, **kwargs):
        if self.k is not None:
            self.lib.rsp_free(self.k)
            self.k = None
