# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The Bench's grader: a handed-in bot.py played in the kernel on a task's seeds against a panel of bots, rated.

The tasks, each as Express plays it (player_attack_speed 2; rune saving 0.9, bolt effects 2, respawn 2), each its arena (ARENAS):

- match (two sides of one game, each seed played from either side, the first game of each counted):
  duel-kits (a 1v1 duel, both sides in the seed's kit of the kit table: a death wins, a double death or the 1,000-tick
  budget a draw); duel-byok (the same, each side in the kit it brings for the seed's budget and build brackets, sealed
  before it sees the other's: rs_rl.byok); bounty-hunter and wilderness (a 1v1 in the kernel's crater or the open Wilderness, the seed's kit a side:
  a kill wins, then a side that left loses, then in the Wilderness a side standing at levels too low for the two to attack
  each other, which is a way of leaving, then the more hitpoints dealt); fist-of-guthix (a match of two rounds, each
  side the hunted once: the more charges); castle-wars and stealing-creation (two whole teams, the bot every seat of
  one: the game's score, Castle Wars' captures and Stealing Creation's points, then the standards taken, then the
  hitpoints dealt); clan-wars (two clans of 20, the bot every seat of one, a knock-out war: the last clan standing
  wins; at the budget the clan with more fighters standing, then the hitpoints dealt).
- round: fight-pit (four distinct players in the TzHaar Fight Pit, each seed in every seating: each pair of a round
  ranked by who lasted longer, the last one standing first, two standing at the budget by the hitpoints dealt).
- score (alone on each seed, of two bots the higher score wins; score_of): jad and zuk (the whole Fight Cave and the
  whole Inferno from wave 1), graardor and zilyana (a trip from the bank), corp (a whole team's trip); each seat of a boss
  trip in the loadout its bot brings, its familiar with it (rs_rl.byok, FAMILIARS).

Each task has a measurement (measure: what the score or result stands for, uncapped by any panel): a dungeon's completion
rate, its time and the waves a failed run cleared, a boss's kills an hour and damage a tick, a duel's or a PvP game's win
rate against its opponents, a team game's captures, points or fighters standing and its margin over the other side.

Every opponent meets on the same seeds: each pairing, group or bot is its own kernel batch reset from the seeds' master
seed, so a seed's game starts alike for everyone. Ratings are Bradley-Terry's (rs_rl.record.elo), each game or seed split
between its two sides so a rating keeps rising with the margin: a scored task's seed by the two scores' shares (h2h_scores), a match's
or a round's game half by its result and half by its margin: Castle Wars' captures and Clan Wars' fighters standing (the
difference over a scale, MARGIN_SCALE), Fist of Guthix's charges and Stealing Creation's points (their shares), else the
hitpoints each side's own hits took off the other (share, h2h_games):
the panel among itself with its baseline at 1000, then the handed-in bot against the panel's ratings held fixed (a round's
fitted together: rate_beside). For scored tasks the origin is the baseline fitted against those same fixed opponents.
The interval resamples seeds when available, otherwise games (elo_ci). A bot that is missing, will not load, crashes, runs too slowly or tampers (botrun's hook: a read
of the verifier's files or the seeds, the network, a write outside its folder) scores nothing: rating 0.

The panel (panel_of, panel.json): the hand-written bots (`panel`, the baseline first), trusted and run in this process
(Local), and the Bench bots of earlier seasons (`season`, tests/panel/season/<name>.py: model-written, each in its own
process as a handed-in bot). The board (rs_rl.leagueboard) adds the RL league's best checkpoint after the sessions, on
the GPU; the verifier never plays one. A handed-in bot runs in its own process as another user (Sandboxed,
rs_rl.botrun), one process for all of its fights.
"""
from __future__ import annotations

import hashlib
import json
import logging
import multiprocessing
import os
import pathlib
import pwd
import random
import select
import shutil
import struct
import subprocess
import sys
import tempfile
import time
from collections.abc import Callable
from itertools import combinations, permutations
from typing import Any, NamedTuple

import numpy as np

from . import trading
from .botview import SIZES, TASKS, Schema, asked, load_bot, played_in, schema_of, seated
from .byok import TASK_FAMILIARS as FAMILIARS
from .record import elo, elo_ci

log = logging.getLogger("rs_rl.grade")
ATTACK_SPEED = 2.0
DUEL_ARGS = {"engage": False, "attack_speed": ATTACK_SPEED, "rune_saving": 0.9, "arms": True, "staves": True}  # a duel seat's options (env_seat opens the arms)
GAME_ARGS = {"attack_speed": ATTACK_SPEED, "rune_saving": DUEL_ARGS["rune_saving"], "staves": True}  # a PvP minigame's, as Express's dials have them
JAD_ARGS = {"attack_speed": ATTACK_SPEED, "bolt_effects": 2.0}
RESPAWN = 2.0  # Express's respawn dial: a trip's boss stands again in half his delay
SEAT_ARGS = {"attack_speed": ATTACK_SPEED, "rune_saving": 0.9, "bolt_effects": 2.0, "one_trip": True, "respawn": RESPAWN}  # a boss trip from the bank, the hour's first
DUEL_TICKS, TRIP_TICKS = 1000, 3000
CAVE_TICKS, INFERNO_TICKS = 20000, 80000  # the whole dungeon's budget: the world's caves and inferno tasks' own
DUNGEONS = {"jad": (63, CAVE_TICKS), "zuk": (69, INFERNO_TICKS)}  # a dungeon task's boss wave and budget
HOUR = 6000  # an hour's game ticks
CW_SEATS = CL_SEATS = 40  # twenty a side
CL_TICKS = 1000  # a knock-out war's budget (ClanWarsRl.BUDGET): it has no clock of its own
SC_SEATS = 40  # twenty a side, the game's most (StealingCreation.MAX_TEAM)
CW_TICKS = SC_TICKS = 2000  # the games' own clocks
PIT_SEATS, CORP_TEAM, TEAM = 4, 4, 4
# a corp seat that dies or leaves is out of the fight for its walk back (Boss.LEGS: 209 and 169 ticks)
PARTY_ARGS = {**SEAT_ARGS, "general": "corp", "room": CORP_TEAM, "walk_back": True}
WALK_IN = {"corp": 137}  # the bank and the way in, in a team trip's budget (Boss.LEGS; a one-player trip's own ticks count its)
# a team fight's seats, a death or a leave walking back in for Team.LEG's 400 ticks as the pay prices it; a kill goes on into
# the next on what each seat has left: a live team climbs out of the lair and down into a new one, and nothing refills it
TEAM_ARGS = {"carry": True, "attack_speed": ATTACK_SPEED, "rune_saving": 0.9, "bolt_effects": 2.0, "respawn": RESPAWN, "room": TEAM, "legs": {"inbound": 400, "out": 0, "bank": 0, "death": 0, "kits": 1, "spares": 0}}
BASELINE = "baseline"
SLOW_S, SLOW_SEAT_S, SLOW_FIGHT_S = 5.0, 0.01, 0.05  # a frame's answer: 5 s, plus 10 ms a seat in it, at least 50 ms a fight
KIT_S = 5.0  # a bot's answer to a kit frame
STALL_S = 300.0  # a shard that uses no CPU for this long is hung (moving); a bot's load, the longest wait, has 60 s
GPU_SHARDS = 4  # the board's shards for a GPU player's items: a CUDA context each, kept few beside the trainers


def cores() -> int:
    """The CPUs this process may use: its affinity, and where a container holds it to fewer, that quota."""
    n = len(os.sched_getaffinity(0)) if hasattr(os, "sched_getaffinity") else os.cpu_count() or 1
    quota = pathlib.Path("/sys/fs/cgroup/cpu.max")
    most, per = quota.read_text().split() if quota.is_file() else ("max", "1")
    return n if most == "max" else max(1, min(n, round(int(most) / int(per))))


PROCS = max(1, cores() - 1)  # shards: the cores less one


# ---- seeds ----

def seeds_of(path: str | pathlib.Path) -> tuple[dict, str]:
    """A seeds file and its sha256 (the hash published before the season)."""
    raw = pathlib.Path(path).read_bytes()
    return json.loads(raw), hashlib.sha256(raw).hexdigest()


def draw_seeds(task: str, n: int, rng: np.random.Generator) -> dict:
    """A task's seeds: the master seed of every batch and what each seed fixes: duel-kits' kit of the kit table (both
    sides'); the bracket of a task whose players bring their teams (rs_rl.byok.BRACKETS: a side's cash stack and total
    level), each as often as the others; a kit a seat of the wall's four (pure, tribrid, nh, main) for the other PvP tasks;
    a PvE task's are its count."""
    from .kernel import KITS, MIXED
    master = int(rng.integers(1, 1 << 62))
    if task == "duel-kits":
        table = [k for k, v in KITS.items() if 0 <= v < 17 and v != 4]
        return {"task": task, "master": master, "kits": [str(rng.choice(table)) for _ in range(n)]}
    from .byok import BRACKETS
    if task in BRACKETS:
        by = BRACKETS[task]
        return {"task": task, "master": master, "brackets": [list(by[i]) for i in rng.permutation(np.arange(n) % len(by))]}
    if ARENAS[task].kind != "score":
        return {"task": task, "master": master, "kits": [[str(rng.choice(MIXED)) for _ in range(ARENAS[task].seats)] for _ in range(n)]}
    return {"task": task, "master": master, "n": n}


# ---- players ----

class Player:
    """One bot's side of the grading: its actions for the rows it plays."""

    name: str
    failed: str | None = None
    errors: int = 0
    error: str | None = None
    forkable = True  # may play in a forked shard
    gpu = False  # plays on the GPU: its own CUDA context in each process it plays in (sharded keeps those few)
    seats: dict[int, dict] | None = None  # what the Bot of each row it plays is told of its place (sit)

    def sit(self, row: int, seat: int, loadout: str | None, bracket: list | None) -> None:
        """Before its fight: the Bot of [row] plays [seat] of its side in [loadout], the side's bracket [bracket] (its
        cash stack and total level; None in a task that gives the kit)."""
        gold, levels = bracket or (None, None)
        self.seats = self.seats if self.seats is not None else {}
        self.seats[row] = {"seat": seat, "loadout": loadout, "gold": gold, "levels": levels}

    def place(self, row: int) -> dict:
        return (self.seats or {}).get(row, {})

    def forked(self, k: int) -> None:
        """In shard k's forked process, before it plays: take up anew what it may not share with this one."""

    def act(self, rows: list[int], new: list[int], obs: np.ndarray, masks: np.ndarray, tick: int) -> np.ndarray:
        raise NotImplementedError

    def decide(self, rows: list[int], new: list[int], views: list[dict]) -> list:
        """A trading task's step (rs_rl.trading): each row's actions for its view; nothing for a player that cannot."""
        return [[] for _ in rows]

    def team(self, gold: int | None, levels: int, seats: int) -> list[str] | None:
        """The bot's side for a bracket (Bot.team: a loadout text a seat; [gold] None: no cash limit), None for none."""
        return None

    def kit(self, build: str, budget: int | None) -> str | None:
        """The bot's kit for one of the live Ladder's own-kit duels (Bot.kit), None for none."""
        return None

    def close(self) -> None:
        pass


class Local(Player):
    """A trusted bot class in this process (a panel bot, a practice opponent): a Bot for each fight."""

    def __init__(self, name: str, bot: type, schema: Schema):
        self.name, self.bot, self.schema, self.bots = name, bot, schema, {}

    def act(self, rows, new, obs, masks, tick):
        for r in new:
            self.bots[r] = seated(self.bot(), self.place(r))
        out = np.zeros((len(rows), len(self.schema.heads)), np.int32)
        for i, r in enumerate(rows):
            try:
                out[i] = self.schema.encode(self.bots[r].step(self.schema.view_of_row(obs[i], masks[i], tick)))
            except Exception as e:  # noqa: BLE001 (counted; a panel bot's error is a bug to see in the grade)
                self.errors += 1
                self.error = self.error or f"{type(e).__name__}: {e}"
        return out

    def decide(self, rows, new, views):
        for r in new:
            self.bots[r] = self.bot()
        out = []
        for r, v in zip(rows, views):
            try:
                out.append(self.bots[r].step(trading.wrap(v)))
            except Exception as e:  # noqa: BLE001 (counted, as act's)
                self.errors += 1
                self.error = self.error or f"{type(e).__name__}: {e}"
                out.append([])
        return out

    def team(self, gold, levels, seats):
        try:
            got = asked(self.bot, "team", gold, levels, seats)
        except Exception:  # noqa: BLE001 (no team: the bracket's anchor)
            return None
        return list(got) if isinstance(got, (list, tuple)) else None

    def kit(self, build, budget):
        try:
            got = self.bot().kit(build, budget)
        except Exception:  # noqa: BLE001 (no kit: the bracket's anchor kit)
            return None
        return got if isinstance(got, str) else None


def one_thread() -> bool:
    """Torch at one thread on the CPU in this process; whether it has been from its start. A process forked from one whose
    OpenMP pool has run blocks for good in its first parallel op, and setting the count in the child does not free it, so
    the variable the pool is made by is set before torch loads. Where torch has loaded without it the pool may stand
    already: such a process must not fork a checkpoint's play."""
    if "torch" not in sys.modules:
        os.environ["OMP_NUM_THREADS"] = "1"
    import torch
    torch.set_num_threads(1)
    return os.environ.get("OMP_NUM_THREADS") == "1"


class Policy(Player):
    """One of our RL checkpoints (rs_rl.unified's entity policy), trusted and played on [device], every row of a step in
    one batch: a reference row on the board, not a competitor. It loads on the CPU and goes to [device] at its first
    step, in the process that plays it, so the process that made it may fork with no CUDA context of its own. [cap] is
    the share of the GPU's memory it may take. A task the checkpoint does not load on marks it failed, the reason its
    status."""

    def __init__(self, name: str, checkpoint: str | pathlib.Path, task: str, device: str = "cuda", cap: float = 0.1, rosters: dict | None = None):
        self.name, self.task, self.heads = name, task, len(Schema(task).heads)
        self.roster = ((rosters or {}).get(name) or (rosters or {}).get("*") or {}).get(task, {})  # its team by bracket
        self.alone = False  # on the CPU: this process has no thread pool, so its shards may fork
        try:
            self.alone = not device.startswith("cuda") and one_thread()
            import torch

            from .env import for_task, load_contract
            from .unified import entity_policy
            contract = for_task(load_contract(), played_in(task))
            self.policy = entity_policy(str(checkpoint), contract, device="cpu")
        except Exception as e:  # noqa: BLE001 (a space the checkpoint has no mapping for, a missing file: its status)
            self.failed = f"does not play {task}: {type(e).__name__}: {e}"
            return
        self.obs = [(e["name"], tuple(e["shape"])) for e in contract["observation"]]
        self.masks = [(h["name"], int(h["n"])) for h in contract["actions"]["heads"]]
        self.device, self.cap, self.gpu = device, cap, device.startswith("cuda")

    def team(self, gold, levels, seats):
        """The roster's side for the bracket (rosters_of), the bracket's anchor team where it names none."""
        from .byok import key
        runs = self.roster.get(key(gold, levels))
        return [t for n, t in runs for _ in range(n)] if runs else None

    @property
    def forkable(self) -> bool:
        """Not once this process holds a CUDA context, nor on the CPU where its OpenMP pool may have started (one_thread): a
        process forked from it can take up neither."""
        if not self.gpu:
            return self.alone
        import torch
        return not torch.cuda.is_initialized()

    def act(self, rows, new, obs, masks, tick):
        if self.failed:
            return np.zeros((len(rows), self.heads), np.int32)
        if self.policy.device != self.device:
            import torch
            if self.gpu:
                torch.cuda.set_per_process_memory_fraction(self.cap)
            self.policy.net.to(self.device)
            self.policy.device = self.device
        n, o, m, at = len(rows), {}, {}, 0
        for name, shape in self.obs:
            size = int(np.prod(shape))
            o[name], at = obs[:, at:at + size].reshape(n, *shape), at + size
        at = 0
        for name, k in self.masks:
            m[name], at = masks[:, at:at + k].astype(np.int8), at + k
        return np.asarray(self.policy(o, m, rows=rows, new=new), np.int32).reshape(n, self.heads)


def rosters_of(folder: pathlib.Path | None) -> dict:
    """The teams our checkpoints bring: rosters.json beside reference.json, {checkpoint, or "*" for any other: {task:
    {"<gold>/<levels>": [[seats, loadout], ...]}}}; nothing where there is no file."""
    f = folder and pathlib.Path(folder) / "rosters.json"
    return json.loads(f.read_text()) if f and f.is_file() else {}


class Absent(Player):
    def __init__(self, name: str, why: str):
        self.name, self.failed = name, why

    def act(self, rows, new, obs, masks, tick):
        return np.zeros((len(rows), 1), np.int32)


class Sandboxed(Player):
    """A handed-in bot in its own process (rs_rl.botrun), in a folder of its own with only its bot.py; as [user] when
    this process may switch to it (the verifier runs as root), with a memory cap. Any failure marks it `failed`. With
    [isolate] (a process that has the network, rs_rl.ladderbots) it also gets a network of its own with nothing in it, as
    the verifier's container has none (Linux, and the right to: CAP_SYS_ADMIN); a process that cannot is refused."""

    def __init__(self, name: str, bot_py: str | pathlib.Path, task: str, user: str | None = "nobody", log_path: pathlib.Path | None = None,
                 isolate: bool = False):
        self.args = (name, bot_py, task, user, log_path)
        self.isolate = isolate
        self.name, self.task, self.heads = name, task, len(schema_of(task).heads)
        self.home = pathlib.Path(tempfile.mkdtemp(prefix="bot-"))
        shutil.copy(bot_py, self.home / "bot.py")
        uid = gid = None
        if user and os.geteuid() == 0:
            pw = pwd.getpwnam(user)
            uid, gid = pw.pw_uid, pw.pw_gid
            for p in (self.home, self.home / "bot.py"):
                os.chown(p, uid, gid)
        os.chmod(self.home, 0o700)
        import rs_rl
        pkg = pathlib.Path(rs_rl.__file__).resolve().parent.parent
        installed = "site-packages" in str(pkg) or "dist-packages" in str(pkg)
        env = {"PATH": "/usr/bin:/bin", "HOME": str(self.home), "TMPDIR": str(self.home), "OMP_NUM_THREADS": "1",
               "OPENBLAS_NUM_THREADS": "1", "PYTHONDONTWRITEBYTECODE": "1", **({} if installed else {"PYTHONPATH": str(pkg)})}

        def drop() -> None:
            import resource
            if sys.platform == "linux":  # macOS refuses an address-space cap
                resource.setrlimit(resource.RLIMIT_AS, (4 << 30, 4 << 30))
            if isolate:
                os.unshare(os.CLONE_NEWNET)  # before the user drops: no route anywhere, loopback down
            if gid is not None:
                os.setgroups([])
                os.setgid(gid)
                os.setuid(uid)
        self.log = open(log_path or os.devnull, "wb")
        self.proc = subprocess.Popen([sys.executable, *(["-I"] if installed else []), "-m", "rs_rl.botrun", task, str(self.home / "bot.py")],
                                     stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=self.log, cwd=self.home, env=env, preexec_fn=drop)
        head = self._answer(60.0)
        if head is not None and not head.get("ready"):
            self._fail(f"did not load: {head.get('load') or head}")

    def _read(self, n: int, deadline: float) -> bytes | None:
        buf = b""
        fd = self.proc.stdout.fileno()
        while len(buf) < n:
            left = deadline - time.monotonic()
            if left <= 0 or not select.select([fd], [], [], left)[0]:
                return None
            chunk = os.read(fd, n - len(buf))
            if not chunk:
                return None
            buf += chunk
        return buf

    def _answer(self, seconds: float) -> dict | None:
        deadline = time.monotonic() + seconds
        n = self._read(4, deadline)
        h = n and self._read(struct.unpack("<I", n)[0], deadline)
        if not h:
            self._fail("too slow" if self.proc.poll() is None else f"its process ended (exit {self.proc.poll()})")
            return None
        try:
            head = json.loads(h)
        except ValueError:
            self._fail("an answer that was not the protocol's")
            return None
        if "tamper" in head:
            self._fail(f"tamper: {head['tamper']}")
            return None
        return head

    def _fail(self, why: str) -> None:
        if not self.failed:
            self.failed = why
            log.warning("%s: %s", self.name, why)
        self.close()

    def act(self, rows, new, obs, masks, tick):
        out = np.zeros((len(rows), self.heads), np.int32)
        if self.failed:
            return out
        head = json.dumps({"tick": tick, "rows": [int(r) for r in rows], "new": [int(r) for r in new], "width": int(obs.shape[1]),
                           "places": [self.place(r) for r in new]}).encode()
        try:
            self.proc.stdin.write(struct.pack("<I", len(head)) + head + np.ascontiguousarray(obs, np.float32).tobytes() + np.ascontiguousarray(masks, np.int8).tobytes())
            self.proc.stdin.flush()
        except (BrokenPipeError, OSError):
            self._answer(1.0)  # a tamper answer may be waiting
            self._fail("its process ended")
            return out
        ans = self._answer(SLOW_S + len(rows) * max(SLOW_SEAT_S, SLOW_FIGHT_S / ARENAS[self.task].team))
        if ans is None:
            return out
        body = self._read(len(rows) * self.heads * 4, time.monotonic() + SLOW_S)
        if body is None:
            self._fail("a short answer")
            return out
        self.errors += int(ans.get("errors", 0))
        self.error = self.error or ans.get("error")
        return np.frombuffer(body, np.int32).reshape(len(rows), self.heads).copy()

    def decide(self, rows, new, views):
        """A trading step: the views as one JSON frame ({market: [[row, new, view], ...]}), the actions in the answer's."""
        out: list = [[] for _ in rows]
        if self.failed:
            return out
        fresh = set(new)
        head = json.dumps({"market": [[int(r), r in fresh, v] for r, v in zip(rows, views)]}).encode()
        try:
            self.proc.stdin.write(struct.pack("<I", len(head)) + head)
            self.proc.stdin.flush()
        except (BrokenPipeError, OSError):
            self._answer(1.0)
            self._fail("its process ended")
            return out
        ans = self._answer(SLOW_S + len(rows) * SLOW_FIGHT_S)
        if ans is None:
            return out
        acts = ans.get("actions")
        if not isinstance(acts, list) or len(acts) != len(rows):
            self._fail("an answer that was not the protocol's")
            return out
        self.errors += int(ans.get("errors", 0))
        self.error = self.error or ans.get("error")
        return acts

    def forked(self, k):
        if self.failed:  # its process is this one's parent's: never to be killed from here
            self.proc = None
            return
        name, bot_py, task, user, log_path = self.args
        self.__init__(name, bot_py, task, user, log_path and pathlib.Path(f"{log_path}.{k}"), self.isolate)  # a process of its own

    def _ask(self, question: dict) -> Any:
        """A new Bot's answer to one question (botrun.ASKED), None where it has none."""
        if self.failed:
            return None
        head = json.dumps(question).encode()
        try:
            self.proc.stdin.write(struct.pack("<I", len(head)) + head)
            self.proc.stdin.flush()
        except (BrokenPipeError, OSError):
            self._answer(1.0)
            self._fail("its process ended")
            return None
        ans = self._answer(KIT_S)
        return ans and ans.get("got")

    def team(self, gold, levels, seats):
        got = self._ask({"team": [gold, levels, seats]})
        return got if isinstance(got, list) else None

    def kit(self, build, budget):
        got = self._ask({"kit": [build, budget]})
        return got if isinstance(got, str) else None

    def close(self) -> None:
        if getattr(self, "proc", None) and self.proc.poll() is None:
            self.proc.kill()
            self.proc.wait()
        if getattr(self, "log", None):
            self.log.close()


def local_bots(folder: str | pathlib.Path, schema: Schema, names: list[str] | None = None) -> list[Player]:
    """The bots of a folder (one <name>.py each with a class Bot) as trusted players, [names] in that order."""
    folder = pathlib.Path(folder)
    names = names or sorted(p.stem for p in folder.glob("*.py"))
    return [Local(n, load_bot(folder / f"{n}.py"), schema) for n in names]


def panel_of(task: str, panel_dir: str | pathlib.Path, user: str | None = "nobody", graded: bool = True) -> list[Player]:
    """[task]'s panel as panel_dir/panel.json names it: its hand-written bots (`panel`, the baseline first) and, with
    [graded], its season bots (`season`: each earlier season's best Bench bot of the task, season/<name>.py,
    model-written and so sandboxed as a handed-in bot). A season bot that will not play the task raises: the panel is
    the published one or no grade. RL's own paths (leagueboard.score, the climb's scalar) take graded=False, so no RL
    path plays a model-written bot."""
    panel_dir = pathlib.Path(panel_dir)
    spec = json.loads((panel_dir / "panel.json").read_text())
    players = local_bots(panel_dir, schema_of(task), spec["panel"])
    if not graded:
        return players
    season: list[Player] = [Sandboxed(n, panel_dir / "season" / f"{n}.py", task, user=user) for n in spec.get("season", [])]
    failed = {p.name: p.failed for p in season if p.failed}
    if failed:
        for p in season:
            p.close()
        raise RuntimeError(f"{task}: panel members that will not play: {failed}")
    return players + season


# ---- the arenas ----

class Arena(NamedTuple):
    """How a task is played: `match` (two sides of one game, the seats alternating between them, each seed played from
    either side), `round` (a free-for-all of `seats` distinct players, each seed played in every seating) or `score`
    (one player, or one player's whole team of `seats`, alone on each seed, scored); the rows a game, the ticks the
    grader plays it to, and its kernel env (made for that many rows, its kits one a row, not yet reset)."""

    kind: str
    seats: int
    ticks: int
    make: Callable[[int, list | None, int], Any]

    @property
    def team(self) -> int:
        """The seats one player plays in a fight: a side of a match, one in a round, all of a score's."""
        return self.seats // 2 if self.kind == "match" else 1 if self.kind == "round" else self.seats


def _duel(rows: int, kits: list | None, threads: int):
    from .kernel import KernelDuelEnv
    env = KernelDuelEnv(rows, TASKS["duel-kits"], reset_args=dict(DUEL_ARGS), threads=threads)
    env.kits = kits
    return env


def _kernel(cls: str, **kw) -> Callable[[int, list | None, int], Any]:
    def make(rows: int, kits: list | None, threads: int):
        from . import kernel
        return getattr(kernel, cls)(rows, threads=threads, kits=kits, **kw)
    return make


def _solo(cls: str, task: str, args: dict) -> Callable[[int, list | None, int], Any]:
    def make(rows: int, kits: list | None, threads: int):
        from . import kernel
        env = getattr(kernel, cls)(rows, task, reset_args=dict(args), threads=threads)
        env.kits = kits
        return env
    return make


ARENAS: dict[str, Arena] = {
    **{t: Arena("score", 1, 0, None) for t in trading.TASKS},  # the trading tasks: a market a seed (rs_rl.trading)
    "duel-kits": Arena("match", 2, DUEL_TICKS, _duel),
    "duel-byok": Arena("match", 2, DUEL_TICKS, _duel),
    "bounty-hunter": Arena("match", 2, 1000, _kernel("KernelBountyEnv", reset_args=GAME_ARGS)),
    "wilderness": Arena("match", 2, 1000, _kernel("KernelWildEnv", reset_args=GAME_ARGS)),
    "fist-of-guthix": Arena("match", 2, 2040, _kernel("KernelFogEnv", reset_args=GAME_ARGS)),
    "castle-wars": Arena("match", CW_SEATS, CW_TICKS, _kernel("KernelCastleWarsEnv", seats=CW_SEATS, reset_args={**GAME_ARGS, "game_ticks": CW_TICKS})),
    "stealing-creation": Arena("match", SC_SEATS, SC_TICKS, _kernel("KernelStealingCreationEnv", seats=SC_SEATS, ticks=SC_TICKS, reset_args=GAME_ARGS)),
    "clan-wars": Arena("match", CL_SEATS, CL_TICKS, _kernel("KernelClanWarsEnv", seats=CL_SEATS, reset_args=GAME_ARGS)),
    **{t: Arena("match", 2 * n, CL_TICKS, _kernel("KernelClanWarsEnv", seats=2 * n, reset_args=GAME_ARGS)) for t, n in SIZES.items()},
    "fight-pit": Arena("round", PIT_SEATS, 400, _kernel("KernelPitEnv", seats=PIT_SEATS, reset_args=GAME_ARGS)),
    "jad": Arena("score", 1, CAVE_TICKS, _solo("KernelCavesEnv", "caves", {**JAD_ARGS, "wave": 1})),
    "zuk": Arena("score", 1, INFERNO_TICKS, _solo("KernelZukEnv", "inferno", {**JAD_ARGS, "wave": 1})),
    "graardor": Arena("score", 1, TRIP_TICKS, _solo("KernelSeatEnv", "boss_seat_hour", {**SEAT_ARGS, "general": "graardor"})),
    "zilyana": Arena("score", 1, TRIP_TICKS, _solo("KernelSeatEnv", "boss_seat_hour", {**SEAT_ARGS, "general": "zilyana"})),
    "corp": Arena("score", CORP_TEAM, TRIP_TICKS, _solo("KernelSeatEnv", "boss_seat_hour", PARTY_ARGS)),
    "kalphite-king": Arena("score", TEAM, TRIP_TICKS, _solo("KernelSeatEnv", "boss_kalphiteking", TEAM_ARGS)),
    "rise-of-the-six": Arena("score", TEAM, TRIP_TICKS, _solo("KernelSeatEnv", "boss_six", TEAM_ARGS)),
}
GAME_ENVS = ("castle-wars", "stealing-creation", "clan-wars", "fight-pit", *SIZES)


def kits_of(task: str, seeds: dict, j: int) -> list | None:
    """Seed j's kit a seat (one for every seat in duel-kits), None where the kernel draws them."""
    if "kits" not in seeds:
        return None
    k = seeds["kits"][j]
    return [k] * ARENAS[task].seats if isinstance(k, str) else list(k)


def n_seeds(seeds: dict) -> int:
    return len(seeds["kits"]) if "kits" in seeds else len(seeds["brackets"]) if "brackets" in seeds else int(seeds["n"])


def _restart(task: str, acts: np.ndarray, ended: np.ndarray, seats: int) -> None:
    """An ended game starts over in place, its next game never counted: every seat's first value -1, or the first
    seat's alone where the kernel starts a whole game from it."""
    for q in np.flatnonzero(ended):
        acts[q * seats if task in GAME_ENVS else slice(q * seats, (q + 1) * seats), 0] = -1


def outcome(task: str, info: np.ndarray, a: list[int], b: list[int], acc: dict[str, np.ndarray]) -> str:
    """A match's result for side a (its rows [a], the other's [b]) from the last step's info and the game's running
    sums ([acc]: dealt, the hitpoints each row dealt; took, Castle Wars' standards each row took)."""
    def cmp(x: float, y: float) -> str | None:
        return "win" if x > y else "loss" if x < y else None
    ra, rb = a[0], b[0]
    dealt = cmp(acc["dealt"][a].sum(), acc["dealt"][b].sum())
    if task in ("duel-kits", "duel-byok"):  # a death; a double death or the budget a draw
        return "win" if info[ra, 2] > 0 else "loss" if info[rb, 2] > 0 else "draw"
    if task in ("bounty-hunter", "wilderness"):  # a kill; then a side that left, or stands out of reach, loses; then the hitpoints dealt
        if info[ra, 2] > 0 or info[rb, 2] > 0:
            return "win" if info[ra, 2] > 0 else "loss"
        if info[ra, 4] > 0 or info[rb, 4] > 0:
            return "loss" if info[ra, 4] > 0 else "win"
        if task == "wilderness" and (info[ra, 16] > 0) != (info[rb, 16] > 0):  # KernelWildEnv's below_reach
            return "loss" if info[ra, 16] > 0 else "win"
        return dealt or "draw"
    if task == "fist-of-guthix":  # the match's charges (its points), each side the hunted once
        return cmp(info[ra, 4], info[ra, 5]) or "draw"
    if task == "castle-wars":  # the score (captures); then the standards taken; then the hitpoints dealt
        return cmp(info[ra, 4], info[ra, 5]) or cmp(acc["took"][a].sum(), acc["took"][b].sum()) or dealt or "draw"
    if task == "stealing-creation":  # the team's points (the game's winner has more); then the hitpoints dealt
        return cmp(info[ra, 4], info[ra, 5]) or dealt or "draw"
    if task == "clan-wars" or task in SIZES:  # the last clan standing; at the budget the more fighters standing; then the hitpoints dealt
        if info[ra, 2] > 0 or info[rb, 2] > 0:
            return "win" if info[ra, 2] > 0 else "loss"
        return cmp(info[ra, 4], info[ra, 5]) or dealt or "draw"
    raise ValueError(f"{task} is no match")


# a match task's count beside its result, side a's and side b's (info 4 and 5 of a side's row): what the game itself
# scores, uncapped by its win
MARGINS = {"castle-wars": "captures", "stealing-creation": "points", "clan-wars": "fighters standing", "fist-of-guthix": "charges",
           **dict.fromkeys(SIZES, "fighters standing")}


# what splits a game between its sides beside its result (share): the game's own count where it runs on through the game
# (Fist of Guthix's charges, Stealing Creation's points), else the hitpoints each side's own hits took off the other (a
# duel's or a fight's whole story; kernel info 19, each hit credited to its striker)
SPLITS = ("fist-of-guthix", "stealing-creation")
# a team game split by its margin, the difference of its count (Castle Wars' captures, Clan Wars' fighters standing) over
# a scale: a share of a half and a half tanh(difference / scale), so a knock-out or a capture lead still rises with its size
MARGIN_SCALE = {"castle-wars": 5.0, "clan-wars": 10.0, **{t: n / 2 for t, n in SIZES.items()}}
DEALT = 19  # kernel info: the hitpoints a row's own hits took in its step
POINTS = {"win": 1.0, "draw": 0.5, "loss": 0.0}


def share(result: str, x: float, y: float) -> float:
    """Side a's share of a game: half its result (a win 1, a draw a half), half its split of the count that carries the
    margin ([x] its own, [y] the other side's: x / (x + y), even where both are 0). A win is worth a half to a whole and
    a loss nothing to a half, so a bot that beats every member of the panel still rises with how far it wins by, where
    counting a game whole held it at the panel's ceiling."""
    x, y = max(float(x), 0.0), max(float(y), 0.0)
    return round((POINTS[result] + (x / (x + y) if x + y > 0 else 0.5)) / 2, 4)


def margin_share(result: str, x: float, y: float, scale: float) -> float:
    """Side a's share of a team game split by its margin: half its result, half 0.5 + 0.5 tanh((x - y) / [scale]), [x] and
    [y] the two sides' counts (MARGIN_SCALE)."""
    return round((POINTS[result] + 0.5 + 0.5 * float(np.tanh((float(x) - float(y)) / scale))) / 2, 4)


def margin(task: str, info: np.ndarray, a: list[int]) -> dict[str, float]:
    """A match's count (MARGINS) for side a and against it, from the last step's info; nothing for a task without one."""
    return {"for": float(info[a[0], 4]), "against": float(info[a[0], 5])} if task in MARGINS else {}


def match(task: str, pairings: list[tuple[Player, Player]], seeds: dict, threads: int = 2, kits: Teams | None = None, tape: Any = None,
          side: int | None = None) -> list[dict]:
    """Each pairing's games on every seed, from either side (game q is seed q // 2 with the first player on side q % 2,
    its seats s with s % 2 == q % 2), or from [side] alone: a row a game with the first player's result. [kits] the
    players' own teams (Teams); else the seed's kits. [tape] (rs_rl.tape.Tape, or a list of them) records its pairing's
    game as it is played."""
    arena = ARENAS[task]
    tapes = [] if tape is None else tape if isinstance(tape, list) else [tape]
    kits = kits or kits_for(task, seeds)
    k, seats = n_seeds(seeds), arena.seats
    at = [(j, i) for j in range(k) for i in ((0, 1) if side is None else (side,))]  # each game's seed and the first player's side
    games = len(at)
    envs = []
    for a, b in pairings:
        row_kits = None
        if kits is not None or "kits" in seeds:
            row_kits = []
            for q in range(games):
                j = at[q][0]
                for s in range(seats):
                    who = a if s % 2 == at[q][1] else b
                    row_kits.append(kits.of(who, j)[s // 2] if kits else kits_of(task, seeds, j)[s])
                    who.sit(len(envs) * games * seats + q * seats + s, s // 2, row_kits[-1], seeds["brackets"][j] if kits else None)
        env = arena.make(games * seats, row_kits, threads)
        env.reset(seed=int(seeds["master"]))
        for x in tapes:
            if x.g == len(envs):
                x.start(env)
        envs.append(env)
    heads = envs[0].single_action_space.shape[0] if envs else 0
    side_rows = [[[q * seats + s for s in range(seats) if s % 2 == at[q][1] ^ team] for q in range(games)] for team in (0, 1)]
    live = [np.ones(games, bool) for _ in pairings]
    prev = [np.zeros(games, bool) for _ in pairings]
    acc = [{"dealt": np.zeros(games * seats), "took": np.zeros(games * seats)} for _ in pairings]
    out: list[dict] = []
    for t in range(arena.ticks + 2):
        for g, ((a, b), env) in enumerate(zip(pairings, envs)):
            if not live[g].any():
                continue
            acts = np.zeros((games * seats, heads), np.int32)
            for player, team in ((a, 0), (b, 1)):
                rows = [r for q in np.flatnonzero(live[g]) for r in side_rows[team][q]]
                ids = [g * games * seats + r for r in rows]  # a player in several pairings keeps a bot apiece in each
                if rows:
                    acts[rows] = player.act(ids, ids if t == 0 else [], env.rows[rows], env.masks[rows], t)
            _restart(task, acts, prev[g], seats)
            env.tick(acts)
            for x in tapes:
                if x.g == g and live[g][x.q]:
                    x.frame(env)
            acc[g]["dealt"] += env.info[:, DEALT]
            if task == "castle-wars":
                acc[g]["took"] += env.info[:, 7]
            ended = (env.term | env.trunc).astype(bool).reshape(games, seats).any(1)
            for q in np.flatnonzero(live[g] & ended):
                ra, rb = side_rows[0][q], side_rows[1][q]
                result = outcome(task, env.info, ra, rb, acc[g])
                x, y = (env.info[ra[0], 4], env.info[ra[0], 5]) if task in SPLITS or task in MARGIN_SCALE else (acc[g]["dealt"][ra].sum(), acc[g]["dealt"][rb].sum())
                split = margin_share(result, x, y, MARGIN_SCALE[task]) if task in MARGIN_SCALE else share(result, x, y)
                out.append({"a": a.name, "b": b.name, "seed": at[q][0], "side": at[q][1], "ticks": t + 1, "result": result,
                            "share": split} | margin(task, env.info, ra))
                live[g][q] = False
                for x in tapes:
                    if x.g == g and x.q == q:
                        x.finish(env, out[-1])
            prev[g] = ended & ~live[g]
    for g, (a, b) in enumerate(pairings):
        out += [{"a": a.name, "b": b.name, "seed": at[q][0], "side": at[q][1], "ticks": -1, "result": "draw", "share": 0.5} for q in np.flatnonzero(live[g])]
        envs[g].close()
    return out


def duel(pairings: list[tuple[Player, Player]], seeds: dict, threads: int = 2) -> list[dict]:
    """duel-kits' fights: match's."""
    return match("duel-kits", pairings, seeds, threads)


def seating(seats: int, seed: int, turn: int) -> tuple[int, ...]:
    """Who sits where in a round: the [turn]-th rotation of the seed's order, the orders that are no rotation of each other
    taken in turn by the seeds, so that a player sits in every seat of each seed and the seeds between them play every
    order (who starts beside whom)."""
    orders = list(permutations(range(1, seats)))
    order = (0, *orders[seed % len(orders)])
    return order[turn % seats:] + order[:turn % seats]


def rounds(task: str, groups: list[tuple[list[Player], list[int]]], seeds: dict, threads: int = 2, kits: Teams | None = None,
           tape: Any = None) -> list[dict]:
    """Each group of `seats` distinct players on its seeds, each player in every seat of each seed (round r is seed
    js[r % len(js)], seat s played by group[seating(seats, seed, r // len(js))[s]]): its places as head-to-head rows, each pair of the round
    ranked by who lasted longer (the last one standing first), two alike (standing at the budget) by the hitpoints each
    dealt. [kits] and [tape] (its group's round) as match's."""
    arena = ARENAS[task]
    kits = kits or kits_for(task, seeds)
    seats = arena.seats
    envs, plans = [], []
    for gi, (group, js) in enumerate(groups):
        n = len(js) * seats
        order = [[group[i] for i in seating(seats, js[r % len(js)], r // len(js))] for r in range(n)]
        if kits:
            row_kits = [kits.of(order[r][s], js[r % len(js)])[0] for r in range(n) for s in range(seats)]
            for x, t in enumerate(row_kits):
                order[x // seats][x % seats].sit(gi * 100_000 + x, 0, t, seeds["brackets"][js[x // seats % len(js)]])
        else:
            row_kits = [k for r in range(n) for k in kits_of(task, seeds, js[r % len(js)])] if "kits" in seeds else None
        env = arena.make(n * seats, row_kits, threads)
        env.reset(seed=int(seeds["master"]) + (0 if len(js) > 1 else 7919 * js[0]))
        if tape is not None and tape.g == gi:
            tape.start(env)
        envs.append(env)
        plans.append(order)
    heads = envs[0].single_action_space.shape[0] if envs else 0
    live = [np.ones(len(p), bool) for p in plans]
    prev = [np.zeros(len(p), bool) for p in plans]
    dealt = [np.zeros(len(p) * seats) for p in plans]
    out: list[dict] = []
    for t in range(arena.ticks + 2):
        for gi, ((group, js), env, order) in enumerate(zip(groups, envs, plans)):
            if not live[gi].any():
                continue
            acts = np.zeros((len(order) * seats, heads), np.int32)
            for player in group:
                rows = [r * seats + s for r in np.flatnonzero(live[gi]) for s in range(seats) if order[r][s] is player]
                ids = [gi * 100_000 + x for x in rows]
                if rows:
                    acts[rows] = player.act(ids, ids if t == 0 else [], env.rows[rows], env.masks[rows], t)
            _restart(task, acts, prev[gi], seats)
            env.tick(acts)
            taped = tape is not None and tape.g == gi and live[gi][tape.q]
            if taped:
                tape.frame(env)
            dealt[gi] += np.repeat(live[gi], seats) * np.maximum(env.info[:, DEALT], 0.0)
            ended = (env.term | env.trunc).astype(bool).reshape(-1, seats).any(1)
            for r in np.flatnonzero(live[gi] & ended):
                out += _placed(order[r], env.info[r * seats:(r + 1) * seats, 4], int(js[r % len(js)]), int(r // len(js)), t + 1,
                               dealt[gi][r * seats:(r + 1) * seats])
                live[gi][r] = False
                if taped and tape.q == r:
                    place = env.info[r * seats:(r + 1) * seats, 4].astype(int).tolist()
                    tape.finish(env, {"ticks": t + 1, "places": place, "result": "win" if place[order[r].index(group[0])] == seats - 1 else "loss"})
            prev[gi] = ended & ~live[gi]
    for gi, env in enumerate(envs):
        for r in np.flatnonzero(live[gi]):
            out += _placed(plans[gi][r], np.full(seats, -1.0), int(groups[gi][1][r % len(groups[gi][1])]), int(r // len(groups[gi][1])), -1,
                           dealt[gi][r * seats:(r + 1) * seats])
        env.close()
    return out


def _placed(players: list[Player], place: np.ndarray, seed: int, seating: int, ticks: int, dealt: np.ndarray | None = None) -> list[dict]:
    """A round's places as a head-to-head row for each pair of its players: a place is the players out before it (the
    victor's the most), -1 for one standing at the end of the budget, which ranks above every fall; two alike, the one
    that dealt more hitpoints ([dealt]) above. Each row's share splits the pair's game by the hitpoints each dealt."""
    d = np.zeros(len(players)) if dealt is None else dealt
    key = [(r, x) for r, x in zip(np.where(place < 0, len(players), place), d)]
    rows = []
    for i in range(len(players)):
        for j in range(i + 1, len(players)):
            result = "win" if key[i] > key[j] else "loss" if key[i] < key[j] else "draw"
            rows.append({"a": players[i].name, "b": players[j].name, "seed": seed, "side": seating, "ticks": ticks, "result": result,
                         "share": share(result, d[i], d[j])})
    return rows


SCORES = {"jad": "a kill of TzTok-Jad 1 plus the 20,000-tick budget over the ticks it took; a failed run a fifth of the waves cleared and the share of Jad's hitpoints dealt, over 63",
          "zuk": "a kill of TzKal-Zuk 1 plus the 80,000-tick budget over the ticks it took; a failed run a fifth of the waves cleared and the share of Zuk's hitpoints dealt, over 69",
          "graardor": "the trip's kills, plus the share dealt of the boss standing at its end",
          "zilyana": "the trip's kills, plus the share dealt of the boss standing at its end",
          "corp": "the team's kills in the trip, plus the share dealt of the Corporeal Beast standing at its end",
          "kalphite-king": "the team's kills of the Kalphite King, plus the share dealt of the King standing at the end",
          "rise-of-the-six": "the team's clears of the six, plus the share dealt of the brothers standing at the end", **trading.SCORES}


def score_of(task: str, info: np.ndarray, kills: float = 0.0) -> float:
    """A PvE fight's score (SCORES) from its last step's info, a team's [kills] counted as they fell."""
    if task in DUNGEONS:
        return dungeon_score(task, **dungeon_fact(task, info))
    if task in ("graardor", "zilyana"):
        return float(info[24]) + _standing(info)
    if task in ("corp", "kalphite-king", "rise-of-the-six"):
        return kills + _standing(info)
    raise ValueError(f"{task} is not scored")


def dungeon_fact(task: str, info: np.ndarray) -> dict[str, float]:
    """A dungeon run's end from its last step's info (KernelCavesEnv's and KernelZukEnv's): whether the boss died, its
    ticks, the waves it cleared and the boss's hitpoints left as a share (Jad's 0, Zuk's 1, before he stands)."""
    if task == "jad":
        return {"killed": float(info[2] > 0), "ticks": float(info[10]), "cleared": float(info[13]), "left": float(info[11])}
    return {"killed": float(info[2] > 0), "ticks": float(info[8]), "cleared": float(info[7]), "left": float(info[9])}


def dungeon_score(task: str, killed: float, ticks: float, cleared: float, left: float) -> float:
    """A dungeon run's score (SCORES): a kill 1 plus the budget over its ticks, at least 2, so a run twice as fast scores
    near twice as much and every completer's rating keeps rising with its speed; a failed run the waves it cleared and the
    share it dealt of the boss on his wave, over the waves, at [FAILED] of its worth, in [0, 0.2]: the slowest kill is worth
    ten runs that died on the boss, so on a seed one bot kills and another does not the kill takes nine parts in ten or
    more (h2h_scores splits a seed by the scores' shares), where a failed run at its full worth took a third of the seed
    and a bot killing half the time rated a few dozen points over one that never does. A kill whose ticks are not known
    (0) counts as the budget's, 2. A boss not killed with none of his hitpoints left is one not yet up (Jad's share reads
    0 then)."""
    waves, budget = DUNGEONS[task]
    if killed:
        return 1.0 + budget / (min(ticks, budget) if ticks > 0 else budget)
    boss = 1.0 - min(1.0, left) if cleared >= waves - 1 and left > 0.0 else 0.0
    return FAILED * (min(waves - 1.0, cleared) / waves + boss / waves)


FAILED = 0.2  # a failed dungeon run's worth beside its waves' share (dungeon_score)


def _standing(info: np.ndarray) -> float:
    """The share dealt of the boss standing (seat info 10, its hitpoints left as a share; a boss not yet up again 0)."""
    left = float(info[10])
    return 1.0 - left if 0.0 < left <= 1.0 else 0.0


def fact_of(task: str, info: np.ndarray, kills: float, dealt: float) -> dict[str, float]:
    """A PvE fight's measurement (measure's) from its last step's info: a dungeon's whether the boss died, the game ticks
    it took and the waves it cleared (dungeon_fact); a trip's kills (a team's counted as they fell, [kills]), the boss
    damage it dealt ([dealt], summed a step) and the game ticks it lasted (a seat's step may span several; a team's trip
    runs the whole budget)."""
    if task in DUNGEONS:
        return dungeon_fact(task, info)
    solo = task in ("graardor", "zilyana")
    return {"kills": float(info[24]) if solo else kills, "dealt": float(dealt), "ticks": float(info[6]) if solo else float(ARENAS[task].ticks)}


def scored(task: str, players: list[Player], seeds: dict, threads: int = 2, facts: dict | None = None, tape: Any = None,
           kits: Teams | None = None) -> dict[str, list[float]]:
    """Each player alone on every seed (its whole team of `seats` rows where the task is a team's), scored (score_of);
    each seed's measurement (fact_of) into [facts] by player where given. A one-player fight ends at its end; a team's
    runs the whole budget, the walk in counted, a member that falls coming back in once it has walked back (a new Bot). [kits] the players' own teams (Teams). [tape] (rs_rl.tape.Tape) records its
    player's fight on its seed as it is played. A trading task's markets are rs_rl.trading's."""
    if task in trading.TASKS:
        return trading.scored(task, players, seeds, threads, facts)
    arena = ARENAS[task]
    kits = kits or kits_for(task, seeds)
    n, seats = n_seeds(seeds), arena.seats
    rows_n = n * seats
    out = {}
    for g, player in enumerate(players):
        team = [t for j in range(n) for t in kits.of(player, j)] if kits else None
        for r, t in enumerate(team or []):
            player.sit(r, r % seats, t, seeds["brackets"][r // seats])
        env = arena.make(rows_n, team, threads)
        env.reset(seed=int(seeds["master"]))
        taped = tape is not None and tape.g == g
        if taped:
            tape.start(env)
        heads = env.single_action_space.shape[0]
        live, prev, away = np.ones(n, bool), np.zeros(rows_n, bool), np.zeros(rows_n, bool)
        budget = arena.ticks - WALK_IN.get(task, 0)
        got, kills, dealt = np.zeros(n), np.zeros(n), np.zeros(n)
        seen: list[dict] = [{}] * n
        fresh = list(range(rows_n))
        for t in range(arena.ticks + 2):
            rows = [r for r in range(rows_n) if live[r // seats] and not prev[r]]
            if not live.any():
                break
            acts = np.zeros((rows_n, heads), np.int32)
            if rows:
                acts[rows] = player.act(rows, [r for r in fresh if r in set(rows)], env.rows[rows], env.masks[rows], t)
            acts[prev, 0] = -1
            fresh = list(np.flatnonzero(prev))
            env.tick(acts)
            if taped and live[tape.q]:
                tape.frame(env)
            ended = (env.term | env.trunc).astype(bool)
            # a team's seats each see the boss's whole fall in a tick (its hitpoints before and after): the most of them, but
            # one just back, which sees the fall of its whole walk
            dealt += live * (np.maximum(env.info[:, 0], 0.0) * ~away).reshape(n, seats).max(1)
            away = env.info[:, 40] > 0 if seats > 1 else away
            if seats == 1:
                for r in np.flatnonzero(live & ended):
                    got[r] = score_of(task, env.info[r])
                    seen[r] = fact_of(task, env.info[r], 0.0, dealt[r])
                    live[r] = False
                    if taped and tape.q == r:
                        tape.finish(env, {"score": round(float(got[r]), 6)} | seen[r])
                prev = ended
            else:
                kills += live & (env.info[:, 2].reshape(n, seats) > 0).any(1)
                if t + 1 >= budget:
                    for q in np.flatnonzero(live):
                        standing = [r for r in range(q * seats, (q + 1) * seats) if not ended[r]]
                        got[q] = score_of(task, env.info[standing[0] if standing else q * seats], float(kills[q]))
                        seen[q] = fact_of(task, env.info[q * seats], float(kills[q]), dealt[q])
                        live[q] = False
                        if taped and tape.q == q:
                            tape.finish(env, {"score": round(float(got[q]), 6)} | seen[q])
                prev = ended & np.repeat(live, seats)
        out[player.name] = [round(float(x), 6) for x in got]
        if facts is not None:
            facts[player.name] = seen
        env.close()
    return out


# ---- the measurement: what a task's score or result stands for, uncapped ----

def mean_ci(x: list[float] | np.ndarray, reps: int = 2000) -> list[float] | None:
    """[x]'s mean with its 95% percentile bootstrap interval (a fixed draw: the same numbers give the same interval);
    None for no values."""
    x = np.asarray(x, float)
    if not len(x):
        return None
    b = x[np.random.default_rng(0).integers(0, len(x), (reps, len(x)))].mean(axis=1)
    return [round(float(v), 4) for v in (x.mean(), np.quantile(b, 0.025), np.quantile(b, 0.975))]


def games_of(rows: list[dict], name: str, against: set[str] | None = None) -> list[dict]:
    """[name]'s games in match or round rows, each from its side: the other player, seed, side, its result and (a task
    with MARGINS) its count and the other side's; with [against] only the games against those players."""
    flip = {"win": "loss", "loss": "win", "draw": "draw"}
    out = []
    for r in rows:
        if name not in (r["a"], r["b"]) or r["a"] == r["b"]:
            continue
        mine = r["a"] == name
        other = r["b"] if mine else r["a"]
        if against is not None and other not in against:
            continue
        g = {"opponent": other, "seed": r["seed"], "side": r["side"], "result": r["result"] if mine else flip[r["result"]]}
        if "for" in r:
            g |= {"for": r["for"], "against": r["against"]} if mine else {"for": r["against"], "against": r["for"]}
        out.append(g)
    return out


def measure(task: str, got: list[dict]) -> dict[str, Any]:
    """A task's measurement over [got], each with its mean and 95% interval: a scored task's seed facts (fact_of) give
    a dungeon's completion rate, its time (the mean ticks of the completed runs) and the waves the failed runs cleared, a
    boss's kills an hour (its kills in the budget, at an hour's pace) and damage a tick; a match's or round's games
    (games_of) give the win rate and score share (a draw half), and a task with MARGINS its count, the other side's and
    the margin. A trading task's is rs_rl.trading's."""
    if task in trading.TASKS:
        return trading.measure(task, got)
    if ARENAS[task].kind == "score":
        got = [f for f in got if f]
        if task in DUNGEONS:
            kills = [f["ticks"] for f in got if f["killed"]]
            return {"fights": len(got), "kill_rate": mean_ci([f["killed"] for f in got]), "kill_ticks": mean_ci(kills),
                    "failed_waves": mean_ci([f["cleared"] for f in got if not f["killed"]])}
        return {"fights": len(got), "kills_per_hour": mean_ci([f["kills"] * HOUR / ARENAS[task].ticks for f in got]),
                "damage_per_tick": mean_ci([f["dealt"] / max(1.0, f["ticks"]) for f in got])}
    out: dict[str, Any] = {"games": len(got), "win_rate": mean_ci([g["result"] == "win" for g in got]),
                           "score_share": mean_ci([{"win": 1.0, "draw": 0.5, "loss": 0.0}[g["result"]] for g in got])}
    if task in MARGINS and got:
        out |= {"count": MARGINS[task], "for": mean_ci([g["for"] for g in got]), "against": mean_ci([g["against"] for g in got]),
                "margin": mean_ci([g["for"] - g["against"] for g in got])}
    return out


def said(task: str, m: dict[str, Any]) -> str:
    """A measurement in a few words (the board's cell, the yardstick's line)."""
    if task in trading.TASKS:
        return trading.said(task, m)

    def pct(v: list[float] | None) -> str:
        return "-" if v is None else f"{100 * v[0]:.0f}%"
    if "kill_rate" in m:
        return (f"{pct(m['kill_rate'])} completed" + (f", {m['kill_ticks'][0]:,.0f} ticks a run" if m["kill_ticks"] else "")
                + (f", {m['failed_waves'][0]:.1f} waves cleared a failed run" if m.get("failed_waves") else ""))
    if "kills_per_hour" in m:
        return "-" if m["kills_per_hour"] is None else f"{m['kills_per_hour'][0]:.2f} kills an hour, {m['damage_per_tick'][0]:.2f} damage a tick"
    out = f"{pct(m['win_rate'])} won"
    if "margin" in m:
        out += f", {m['for'][0]:.1f} {m['count']} to {m['against'][0]:.1f}"
    return out


def jad(players: list[Player], seeds: dict, threads: int = 2) -> dict[str, list[float]]:
    """jad's fights: scored's."""
    return scored("jad", players, seeds, threads)


# ---- results to head-to-head records and ratings ----

def h2h_duel(rows: list[dict]) -> dict[str, dict[str, list[int]]]:
    """{a: {b: [wins, losses, draws]}} from match or round rows, each game whole by its result (a head-to-head's record;
    the ratings' is h2h_games)."""
    h: dict[str, dict[str, list[int]]] = {}
    for r in rows:
        w = h.setdefault(r["a"], {}).setdefault(r["b"], [0, 0, 0])
        w[{"win": 0, "loss": 1, "draw": 2}[r["result"]]] += 1
    return h


def h2h_games(rows: list[dict]) -> dict[str, dict[str, list[float]]]:
    """{a: {b: [w, l, d]}} from match or round rows, the ratings' record: each game split by its share (share; its result
    whole in a row without one), an even share a draw."""
    h: dict[str, dict[str, list[float]]] = {}
    for r in rows:
        w = h.setdefault(r["a"], {}).setdefault(r["b"], [0.0, 0.0, 0])
        s = float(r.get("share", POINTS[r["result"]]))
        if s == 0.5:
            w[2] += 1
        else:
            w[0], w[1] = round(w[0] + s, 4), round(w[1] + 1 - s, 4)
    return h


def h2h_scores(scores: dict[str, list[float]], pairs: list[tuple[str, str]]) -> dict[str, dict[str, list[float]]]:
    """{a: {b: [w, l, d]}} for each pair from per-seed scores. A seed where both scores are at least 0 and one above it
    is split by their shares (x / (x + y) a win for a, the rest for b), so the rating keeps rising with the margin: a
    side three times as good as another sits 400 log10(3) above it, where counting a seed whole saturated at the
    panel's ceiling once a bot beat every member on every seed. Equal scores are a draw; a seed with a score below 0
    (a trading loss) counts whole to the higher."""
    h: dict[str, dict[str, list[float]]] = {}
    for a, b in pairs:
        x, y = np.array(scores[a], float), np.array(scores[b], float)
        split = (x >= 0) & (y >= 0) & (x != y)
        share = np.divide(x, x + y, out=np.zeros_like(x), where=split)
        whole = ~split & (x != y)
        w = float(share[split].sum() + (x > y)[whole].sum())
        l = float((1 - share)[split].sum() + (x < y)[whole].sum())
        h.setdefault(a, {})[b] = [round(w, 4), round(l, 4), int((x == y).sum())]
    return h


def merge(*hs: dict) -> dict[str, dict[str, list[int]]]:
    out: dict[str, dict[str, list[int]]] = {}
    for h in hs:
        for a, row in h.items():
            for b, v in row.items():
                w = out.setdefault(a, {}).setdefault(b, [0, 0, 0])
                for i in range(3):
                    w[i] += v[i]
    return out


def rate(h2h: dict, fixed: dict[str, float] | None = None, anchor: str = BASELINE) -> tuple[dict[str, float], dict[str, tuple[float, float]]]:
    """Bradley-Terry ratings with 95% intervals, [anchor] at 1000 (or [fixed]'s held)."""
    r = elo(h2h, anchor=anchor, fixed=fixed)
    ci = elo_ci(h2h, anchor=anchor, fixed=fixed, rng=np.random.default_rng(0))
    return r, ci


def rate_beside(task: str, mine: dict, panel_h2h: dict, raw: dict | None = None, panel_scores: dict | None = None,
                name: str = "bot", reps: int = 200) -> tuple[dict[str, float], dict[str, tuple[float, float]]]:
    """A bot's rating from its games against a panel ([mine]) and the panel's own: the panel's ratings held at what its own
    games give. A round's are fitted together instead, the baseline alone held: who shares a pit moves everyone's record
    (two strong players meet and the weak outlast both), so the baseline's games beside the bot count as the bot's beside
    the baseline do, and the baseline handed in is rated as itself. With [name]'s [raw] games (play_against's: a match's
    or round's fights, a scored task's scores, with the panel's [panel_scores]) its 95% interval is a bootstrap over the
    seeds (seed_interval), what another draw of seeds would give; else elo_ci's."""
    fixed = None if ARENAS[task].kind == "round" else rate(panel_h2h)[0]
    r, ci = rate(merge(mine, panel_h2h), fixed=fixed)
    if raw is not None:
        ci = ci | seed_interval(name, raw, panel_h2h, fixed, panel_scores or {}, reps)
    if ARENAS[task].kind == "score" and fixed and name in mine and BASELINE in mine[name]:
        # The panel fit regularises each member, whereas a candidate with wins and losses against fixed opponents
        # has no prior. On short panels this can move the origin by tens of points. Score the baseline against the
        # same fixed panel (including a draw against itself per seed), then use one common offset for all entrants.
        # Only scored tasks have exactly the same comparisons available without playing any additional games.
        ref = {opponent: record(panel_h2h, BASELINE, opponent) for opponent in fixed if opponent != BASELINE}
        ref[BASELINE] = [0, 0, sum(mine[name][BASELINE])]
        shift = fixed[BASELINE] - elo({name: ref}, fixed=fixed)[name]
        r[name] = round(r[name] + shift, 1)
        lo, hi = ci[name]
        ci[name] = round(lo + shift, 1), round(hi + shift, 1)
    return r, ci


def robin_interval(by_seed: dict, keep: set[str], reps: int = 200, rng: np.random.Generator | None = None) -> dict[str, tuple[float, float]]:
    """Each of [keep]'s 95% rating interval in a round robin, the baseline at 1000, over [reps] resamples of the seeds
    (seed_interval's, every player refitted together): [by_seed] a scored task's {"scores": {name: per seed}} or a match's
    or round's {"fights": rows}."""
    rng = rng or np.random.default_rng(0)
    if by_seed.get("scores"):
        scores = {n: np.array(v, float) for n, v in by_seed["scores"].items() if n in keep}
        k = min(len(v) for v in scores.values())
        def fit(ix: np.ndarray) -> dict[str, float]:
            return elo(h2h_scores({n: v[ix] for n, v in scores.items()}, pairs(sorted(scores))), anchor=BASELINE)
    else:
        by: dict[int, list[dict]] = {}
        for r in by_seed.get("fights") or []:
            if r["a"] in keep and r["b"] in keep:
                by.setdefault(int(r["seed"]), []).append(r)
        seeds = sorted(by)
        k = len(seeds)
        def fit(ix: np.ndarray) -> dict[str, float]:
            return elo(h2h_games([r for i in ix for r in by[seeds[i]]]), anchor=BASELINE)
    if k < 2:
        return {}
    got = [fit(rng.integers(0, k, k)) for _ in range(reps)]
    return {n: (round(float(np.percentile([x[n] for x in got if n in x], 2.5)), 1), round(float(np.percentile([x[n] for x in got if n in x], 97.5)), 1))
            for n in keep if any(n in x for x in got)}


def seed_interval(name: str, raw: dict, panel_h2h: dict, fixed: dict[str, float] | None, panel_scores: dict, reps: int = 200,
                  rng: np.random.Generator | None = None) -> dict[str, tuple[float, float]]:
    """The 95% interval of [name]'s rating over [reps]
    resamples of the seeds, each the fit again on the games or scores of the seeds drawn (with replacement), the panel's
    ratings held as rate_beside holds them. A game's share counts as its fraction, so unlike elo_ci's redraw of each game
    whole it is no wider than the seeds make it."""
    rng = rng or np.random.default_rng(0)
    if raw.get("scores"):
        mine = np.array(raw["scores"][name], float)
        others = {n: np.array(v, float) for n, v in panel_scores.items() if n != name}
        k = len(mine)
        def fit(ix: np.ndarray) -> float:
            h = h2h_scores({name: mine[ix], **{n: v[ix] for n, v in others.items()}}, [(name, n) for n in others])
            return (elo(h, fixed=fixed) if fixed else elo(merge(h, panel_h2h), anchor=BASELINE))[name]
    else:
        rows = raw.get("fights") or []
        by: dict[int, list[dict]] = {}
        for r in rows:
            by.setdefault(int(r["seed"]), []).append(r)
        seeds = sorted(by)
        k = len(seeds)
        def fit(ix: np.ndarray) -> float:
            h = h2h_games([r for i in ix for r in by[seeds[i]]])
            return (elo(h, fixed=fixed) if fixed else elo(merge(h, panel_h2h), anchor=BASELINE))[name]
    if k < 2:
        return {}
    got = np.array([fit(rng.integers(0, k, k)) for _ in range(reps)])
    return {name: (round(float(np.percentile(got, 2.5)), 1), round(float(np.percentile(got, 97.5)), 1))}


def record(h2h: dict, a: str, b: str) -> list[int]:
    """[a]'s [wins, losses, draws] against [b], both directions of the record counted."""
    x, y = h2h.get(a, {}).get(b, [0, 0, 0]), h2h.get(b, {}).get(a, [0, 0, 0])
    return [x[0] + y[1], x[1] + y[0], x[2] + y[2]]


def tally(h2h: dict, name: str) -> dict[str, float]:
    """[name]'s games, win share and score share (a draw half) in a head-to-head record, both directions counted."""
    w = l = d = 0
    for a, row in h2h.items():
        for b, (x, y, z) in row.items():
            if a == name:
                w, l, d = w + x, l + y, d + z
            elif b == name:
                w, l, d = w + y, l + x, d + z
    g = max(w + l + d, 1)
    return {"games": w + l + d, "wins": w, "losses": l, "draws": d, "win_share": round(w / g, 4), "score_share": round((w + d / 2) / g, 4)}


# ---- grading one bot ----

def pairs(xs: list) -> list[tuple]:
    return [(a, b) for i, a in enumerate(xs) for b in xs[i + 1:]]


def groups(players: list[Player], seats: int, k: int, rng: np.random.Generator, most: int = 70) -> list[tuple[list[Player], list[int]]]:
    """fight-pit's groups for a round robin of [players]: every group of [seats] on every seed while they are at most
    [most], else each seed's players dealt into groups (the last filled from the others), each its own."""
    # All C(8,4) tables of the hidden panel. The entrant meets every trio,
    # so the baseline must meet those trios too, even with both season bots.
    every = list(combinations(players, seats))
    if len(every) <= most:
        return [(list(c), list(range(k))) for c in every]
    out = []
    for j in range(k):
        order = [players[i] for i in rng.permutation(len(players))]
        for at in range(0, len(order), seats):
            g = order[at:at + seats]
            g += [p for p in order if p not in g][:seats - len(g)]
            out.append((g, [j]))
    return out


class Teams:
    """The sides the players bring to a task's seeds (rs_rl.byok): each player asked once a bracket before any fight, its
    team sealed; the bracket's anchor team where it brings none or one that breaks a rule ([refused]: why)."""

    def __init__(self, task: str, seeds: dict):
        self.task, self.seeds, self.seats = task, seeds, ARENAS[task].team
        self.sealed: dict[tuple[str, int, int], list[str]] = {}
        self.refused: dict[tuple[str, int, int], str] = {}

    def ask(self, players: list[Player]) -> None:
        """Every one of [players]' teams for every bracket of the seeds."""
        for p in players:
            for j in range(n_seeds(self.seeds)):
                self.of(p, j)

    def of(self, player: Player, j: int) -> list[str]:
        """[player]'s side on seed [j]: a loadout a seat."""
        from . import byok
        gold, levels = self.seeds["brackets"][j]
        key = (player.name, gold, levels)
        if key not in self.sealed:
            random.seed(f"{self.seeds.get('master')} {j} {player.name}")  # a panel bot that draws one of its builds: the seed's own draw
            got = player.team(gold, levels, self.seats)
            try:
                self.sealed[key] = byok.sealed(self.task, got, gold, levels, self.seats)
            except byok.KitError as e:
                if got is not None:
                    self.refused[key] = str(e)
                self.sealed[key] = byok.anchor(self.task, gold, levels)
        return self.sealed[key]

    def said(self, name: str) -> list[dict]:
        """What [name] fought in, a bracket each: its worth and total level, and why its own team was refused."""
        from . import byok
        out = []
        for (who, gold, levels), team in sorted(self.sealed.items(), key=lambda kv: (kv[0][0], kv[0][1] is None, kv[0])):  # no cash limit last
            if who == name:
                kits = [byok.parse(t) for t in team]
                out.append({"gold": gold, "levels": levels, "worth": sum(map(byok.worth, kits)), "total_level": sum(map(byok.total_level, kits)), "team": team}
                           | ({"refused": self.refused[(who, gold, levels)]} if (who, gold, levels) in self.refused else {}))
        return out


def kits_for(task: str, seeds: dict) -> Teams | None:
    """The players' own teams where the task's seeds give brackets, else None."""
    return Teams(task, seeds) if "brackets" in seeds else None


def sharded(run: Callable[[list, int], Any], work: list, players_of: Callable[[Any], list[Player]], threads: int,
            procs: int | None = None, gpu_shards: int = 1, what: str = "") -> list:
    """[run] (items, threads) over [work] split across up to [procs] forked processes (PROCS by default), each taking up
    its items' players anew (Player.forked); the items with a player that may not fork play in this process meanwhile.
    The items with a GPU player are dealt over [gpu_shards] shards of their own (a CUDA context each: one by default, as
    a scorer's groups beside the trainers run several at once), the rest over the others. Each part's result, and the
    players' failures and errors as though all had played here. A shard that stands still (no CPU time for STALL_S) ends
    them all with an error naming it and [what] it played."""
    procs = PROCS if procs is None else procs
    away = [w for w in work if all(p.forkable for p in players_of(w))]
    home = [w for w in work if not all(p.forkable for p in players_of(w))]
    n = min(procs, len(away)) if sys.platform == "linux" else 1  # fork is Linux's alone to trust with numpy and threads
    if n <= 1:
        return [run(work, threads)]
    players = list({id(p): p for w in away for p in players_of(w)}.values())
    ctx = multiprocessing.get_context("fork")
    shards = []
    on_gpu = [w for w in away if any(p.gpu for p in players_of(w))]
    rest = [w for w in away if not any(p.gpu for p in players_of(w))]
    g = min(gpu_shards, len(on_gpu), n - 1 if rest else n)
    deal = [d for d in [on_gpu[k::g] for k in range(g)] + [rest[k::n - g] for k in range(n - g)] if d]
    for k, items in enumerate(deal):
        got, put = ctx.Pipe(duplex=False)
        proc = ctx.Process(target=_shard, args=(k, run, items, players, put), daemon=True)
        proc.start()
        put.close()
        shards.append((proc, got))
    parts = [run(home, threads)] if home else []
    for k, (proc, got) in enumerate(shards):
        try:
            if not moving(proc.pid, got):
                for p, _ in shards:
                    p.kill()
                raise RuntimeError(f"shard {k} of {len(shards)} ({what}) stood still for {STALL_S:.0f} s without its result")
            part, state = got.recv()
        except EOFError:
            part, state = RuntimeError(f"a shard ended without its result (exit {proc.join() or proc.exitcode})"), []
        proc.join()
        if isinstance(part, BaseException):
            raise part
        parts.append(part)
        for p, (failed, errors, error) in zip(players, state):
            p.errors, p.error = p.errors + errors, p.error or error
            p.failed = p.failed or failed
    return parts


def moving(pid: int, got: Any) -> bool:
    """Wait for the shard [pid]'s result on [got]: False once it has used no CPU time for STALL_S. Its work has no length
    of its own to bound (a board's shard may play for hours), but none of it waits that long: a bot's answer, the
    longest wait, has a limit."""
    used, since = None, time.monotonic()
    while not got.poll(min(5.0, STALL_S / 4)):
        fields = pathlib.Path(f"/proc/{pid}/stat").read_text().rsplit(")", 1)[1].split()
        if fields[11:13] != used:
            used, since = fields[11:13], time.monotonic()
        elif time.monotonic() - since > STALL_S:
            return False
    return True


def _shard(k: int, run: Callable[[list, int], Any], items: list, players: list[Player], put) -> None:
    """A forked shard: its items played on one thread, the result and each player's failure and errors sent back."""
    try:
        for p in players:
            p.errors, p.error = 0, None
            p.forked(k)
        part = run(items, 1)
        put.send((part, [(p.failed, p.errors, p.error) for p in players]))
    except BaseException as e:  # noqa: BLE001 (raised again in the parent)
        put.send((RuntimeError(f"shard {k}: {type(e).__name__}: {e}"), []))
    finally:
        for p in players:
            p.close()
        put.close()


def play(task: str, players: list[Player], seeds: dict, threads: int, against: Player | None = None, kits: Teams | None = None,
         procs: int | None = None) -> tuple[dict, dict]:
    """[players] among themselves, or [against] each of them (each group of the rest with it, in a round): the
    head-to-head record and the raw games (match, round) or scores and their seeds' facts (score); the pairings, groups
    or players sharded over [procs] processes (sharded)."""
    arena = ARENAS[task]
    kits = kits or kits_for(task, seeds)
    if kits:  # before any fight, and before a shard asks for itself
        kits.ask([*players, *([against] if against else [])])
    if task in trading.TASKS:  # sharded by player and seeds itself
        facts: dict[str, list[dict]] = {}
        scores = scored(task, players if against is None else [against], seeds, threads, facts)
        return scores, {"scores": scores, "facts": facts}
    if arena.kind == "score":
        def run(ps: list[Player], th: int) -> tuple[dict, dict]:
            facts: dict[str, list[dict]] = {}
            return scored(task, ps, seeds, th, facts, kits=kits), facts
        parts = sharded(run, players if against is None else [against], lambda p: [p], threads, procs, what=task)
        scores = {name: got for part, _ in parts for name, got in part.items()}
        return scores, {"scores": scores, "facts": {name: f for _, part in parts for name, f in part.items()}}
    if arena.kind == "round":
        k = n_seeds(seeds)
        gs = groups(players, arena.seats, k, np.random.default_rng(int(seeds["master"]) % (1 << 32))) if against is None else \
            [([against, *c], list(range(k))) for c in combinations(players, arena.seats - 1)]
        parts = sharded(lambda part, th: rounds(task, part, seeds, th, kits), gs, lambda gr: gr[0], threads, procs, what=task)
    else:
        pairings = pairs(players) if against is None else [(against, p) for p in players]
        parts = sharded(lambda part, th: match(task, part, seeds, th, kits), pairings, list, threads, procs, what=task)
    rows = [r for part in parts for r in part]
    return h2h_games(rows), {"fights": rows}


def play_panel(task: str, panel: list[Player], seeds: dict, threads: int, kits: Teams | None = None) -> tuple[dict, dict]:
    """The panel among itself: its head-to-head record and the raw games or scores."""
    got, raw = play(task, panel, seeds, threads, kits=kits)
    if ARENAS[task].kind == "score":
        return h2h_scores(got, pairs([p.name for p in panel])), raw
    return got, raw


def check_panel(task: str, panel: list[Player]) -> None:
    """An opponent's failed process cannot contribute games to a grade or a shared cache."""
    failures = {p.name: p.failed or p.error or f"{p.errors} errors" for p in panel if p.failed or p.errors}
    if failures:
        raise RuntimeError(f"{task}: panel failed during play: {failures}")


def panel_games(task: str, panel: list[Player], seeds: dict, threads: int, kits: Teams | None = None,
                cache: pathlib.Path | None = None) -> tuple[dict, dict]:
    """play_panel's head-to-head and a scored task's scores, kept in the file [cache] names when given: the panel's bots
    draw the same each fight, so a second grade on the same seeds replays none of them."""
    if cache and cache.is_file():
        got = json.loads(cache.read_text())
        return got["h2h"], {"scores": got["scores"]}
    h2h, raw = play_panel(task, panel, seeds, threads, kits)
    check_panel(task, panel)
    if cache:
        cache.parent.mkdir(parents=True, exist_ok=True)
        part = cache.with_name(f".{cache.name}.{os.getpid()}")
        part.write_text(json.dumps({"h2h": h2h, "scores": raw.get("scores")}) + "\n")
        part.replace(cache)
    return h2h, raw


def play_against(task: str, bot: Player, panel: list[Player], seeds: dict, threads: int, panel_raw: dict, kits: Teams | None = None) -> tuple[dict, dict]:
    """[bot] against every panel member on the seeds: its head-to-head record and its raw games or scores."""
    got, raw = play(task, panel, seeds, threads, against=bot, kits=kits)
    if ARENAS[task].kind == "score":
        scores = got | panel_raw["scores"]
        return h2h_scores(scores, [(bot.name, p.name) for p in panel]), {"scores": {bot.name: scores[bot.name]}, "facts": raw["facts"]}
    return got, raw


def first(seeds: dict, k: int) -> dict:
    """A match's or round's first [k] seeds."""
    return {key: v[:k] if isinstance(v, list) else v for key, v in seeds.items()}


def beside(task: str, bot: Player, panel: list[Player], extra: list[Player], seeds: dict, threads: int, kits: Teams | None = None,
           trim: tuple[int, int] | None = None, procs: int = 4) -> tuple[dict, dict]:
    """play_against in a match or round with the board's checkpoints [extra] beside the panel, on [procs] processes: a
    checkpoint on the CPU costs many times a hand-written bot, so each one's games are a process of their own. With
    [trim] (the games against a panel member, those against a checkpoint: the first seeds from either side, or one game,
    the checkpoints' sides in turn; in a round a table's games, the checkpoints seated together) every member still
    plays; without it, every game of the grader's schedule."""
    arena = ARENAS[task]
    per = arena.seats if arena.kind == "round" else 2
    a, b = trim or (per * n_seeds(seeds),) * 2
    kits = kits or kits_for(task, seeds)
    if kits:
        kits.ask([bot, *panel, *extra])
    if arena.kind == "round":
        others = arena.seats - 1
        tables = [(c, sum(p in extra for p in c)) for c in combinations([*panel, *extra], others)]
        gs = [([bot, *c], list(range((b if n else a) // per))) for c, n in tables if not trim or n in (0, min(len(extra), others))]
        parts = sharded(lambda part, th: rounds(task, part, seeds, th, kits), gs, lambda gr: gr[0], threads, procs, what=task)
    else:
        rest = max(1, procs - len(extra))
        hands = [[(p, b, i % 2)] for i, p in enumerate(extra)] + [[(p, a, i % 2) for i, p in enumerate(panel)][k::rest] for k in range(rest)]

        def run(part: list, th: int) -> list[dict]:
            return [r for hand in part for p, n, i in hand
                    for r in match(task, [(bot, p)], first(seeds, max(1, n // per)), th, kits, side=i if n == 1 else None)]
        parts = sharded(run, hands, lambda hand: [bot, *(p for p, _, _ in hand)], threads, len(hands), what=task)
    rows = [r for part in parts for r in part]
    return h2h_games(rows), {"fights": rows}


def grade(task: str, bot_py: str | None, panel_dir: str | pathlib.Path, seeds_path: str | pathlib.Path, out: str | pathlib.Path,
          published: str | None = None, threads: int = 2, user: str | None = "nobody", panel_cache: pathlib.Path | None = None,
          extra: list[Player] | None = None, trim: tuple[int, int] | None = None) -> dict:
    """Grade [bot_py] (None: no bot handed in) on [task]; writes out/grade.json and out/reward.json and returns the
    reward. The panel is panel_of's (panel_dir/panel.json, the baseline first) and [extra] after it; grade.json also
    holds the bot's measurement on the seeds (measure: against the panel, for a match or round). The practice service
    (rs_rl.benchpractice) passes [extra], the board's RL checkpoints, [panel_cache], panel_games' file of the panel's own
    games on its seeds, and for a quick rating of a match or round [trim] (beside's)."""
    out = pathlib.Path(out)
    out.mkdir(parents=True, exist_ok=True)
    seeds, sha = seeds_of(seeds_path)
    doc: dict[str, Any] = {"task": task, "seeds_sha256": sha, "seeds_published": published, "seeds_match": published in (None, sha)}
    if not doc["seeds_match"]:  # another task's or season's seeds: no rating, and the verifier fails where it is seen
        (out / "grade.json").write_text(json.dumps(doc | {"status": "seeds mismatch"}, indent=1) + "\n")
        raise SystemExit(f"{task}: the seeds' sha256 {sha[:12]} is not the published {str(published)[:12]}")
    bot: Player
    if not bot_py or not pathlib.Path(bot_py).is_file():
        bot = Absent("bot", "no bot handed in")
    else:
        bot = Sandboxed("bot", bot_py, task, user=user, log_path=out / "bot.log")
    t0 = time.monotonic()
    if not bot.failed:
        panel = panel_of(task, panel_dir, user=user) + list(extra or [])
        names = [p.name for p in panel]
        kits = kits_for(task, seeds)
        try:
            panel_h2h, panel_raw = panel_games(task, panel, seeds, threads, kits, panel_cache)
            ratings, _ = rate(panel_h2h)
            if (extra or trim) and ARENAS[task].kind != "score":
                mine, raw = beside(task, bot, panel[:len(panel) - len(extra or [])], list(extra or []), seeds, threads, kits, trim)
            else:
                mine, raw = play_against(task, bot, panel, seeds, threads, panel_raw, kits)
            check_panel(task, panel)
        finally:
            bot.close()
            for p in panel:
                p.close()
        got = raw["facts"]["bot"] if ARENAS[task].kind == "score" else games_of(raw["fights"], "bot")
        doc |= {"panel": {n: ratings[n] for n in names}, "panel_errors": {p.name: p.errors for p in panel if p.errors}, "h2h": mine, "results": raw,
                "measurement": measure(task, got)} | ({"teams": kits.said("bot")} if kits else {})
    if bot.failed:
        doc |= {"status": bot.failed, "rating": 0.0, "interval": [0.0, 0.0], "win_share": 0.0, "score_share": 0.0}
    else:
        r, ci = rate_beside(task, mine, panel_h2h, raw, panel_raw.get("scores"))
        doc |= {"status": "ok", "rating": r["bot"], "interval": list(ci["bot"]), **tally(mine, "bot"), "bot_errors": bot.errors, "bot_error": bot.error}
    doc["seconds"] = round(time.monotonic() - t0, 1)
    (out / "grade.json").write_text(json.dumps(doc, indent=1) + "\n")
    reward = {"reward": doc["rating"], "rating": doc["rating"], "rating_lo": doc["interval"][0], "rating_hi": doc["interval"][1],
              "win_share": doc["win_share"], "score_share": doc["score_share"], "seeds": int(sha[:12], 16)}
    (out / "reward.json").write_text(json.dumps(reward) + "\n")
    return reward
