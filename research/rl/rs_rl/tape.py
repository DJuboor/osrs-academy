"""A graded fight's record: the kernel's own fight, as the grader played it, tick by tick (rl/kernel/src/tape.rs), for a
world to draw (platform.rl.Playback) and the Bench's replays to show.

    python -m rs_rl.tape BOT.py TASK --seeds FILE [--seed J] [--against PANEL.py] [--out FILE]

The grader's own loop plays it (rs_rl.grade.match, scored), so the record is of the very fight it graded: [Tape] turns
the kernel's record on for one game of one pairing, reads a frame after each tick and closes with the grade's row and
each seat's last info. The record (record()) is the frames and what a world needs to stage them: the task, the seed,
each actor's player and name, the grade.
"""
from __future__ import annotations

import argparse
import ctypes
import json
import pathlib
from typing import Any

import numpy as np

# the tasks whose kernel tiles are from the fight's own middle or arena corner, not the map's: a world stages them from
# where its first seat stands
RELATIVE = ("duel-kits", "duel-byok", "stealing-creation")
# the duel engine's kernels by their env (rl/kernel/src/lib.rs duel_fights)
DUEL_KINDS = {"KernelDuelEnv": 0, "KernelFogEnv": 1, "KernelBountyEnv": 2, "KernelWildEnv": 3, "KernelPitEnv": 4, "KernelCastleWarsEnv": 5,
              "KernelStealingCreationEnv": 6, "KernelClanWarsEnv": 7}


def _bind(lib: ctypes.CDLL) -> None:
    p = ctypes.c_void_p
    if not hasattr(lib, "rtd_tape"):
        raise RuntimeError("the kernel keeps no records: rebuild it (cargo build --release in rl/kernel)")
    lib.rtd_tape.argtypes = [ctypes.c_int32, p, ctypes.c_size_t, ctypes.c_int32]
    lib.rtd_frame.argtypes = [ctypes.c_int32, p, ctypes.c_size_t]
    lib.rtd_json.argtypes = [ctypes.c_int32, p, ctypes.c_size_t, p, ctypes.c_size_t]
    lib.rtd_json.restype = ctypes.c_size_t
    lib.rss_tape.argtypes = [p, ctypes.c_size_t, ctypes.c_int32]
    lib.rss_frame.argtypes = [p, ctypes.c_size_t]
    lib.rss_json.argtypes = [p, ctypes.c_size_t, p, ctypes.c_size_t]
    lib.rss_json.restype = ctypes.c_size_t
    lib.rsc_tape.argtypes = [p, ctypes.c_size_t, ctypes.c_int32]
    lib.rsc_frame.argtypes = [p, ctypes.c_size_t]
    lib.rsc_json.argtypes = [p, ctypes.c_size_t, p, ctypes.c_size_t]
    lib.rsc_json.restype = ctypes.c_size_t
    lib.rsz_tape.argtypes = [p, ctypes.c_size_t, ctypes.c_int32]
    lib.rsz_tape_frame.argtypes = [p, ctypes.c_size_t]
    lib.rsz_tape_json.argtypes = [p, ctypes.c_size_t, p, ctypes.c_size_t]
    lib.rsz_tape_json.restype = ctypes.c_size_t


class Tape:
    """The record of one fight of a grader's run: game [q] of pairing [g] (rs_rl.grade.match: game q is seed q // 2 from
    side q % 2), or player [g]'s fight on seed [q] (rs_rl.grade.scored); its frames once it ends ([frames]) with the
    grade's row ([result]) and each seat's last info ([info])."""

    def __init__(self, g: int = 0, q: int = 0):
        self.g, self.q = g, q
        self.frames: list | None = None
        self.result: dict | None = None
        self.info: list | None = None
        self.deeds: list[dict] | None = None  # each seat's tally, where the game keeps one
        self.seats = 0
        self._fns: tuple | None = None

    def _bind_env(self, env) -> None:
        lib = env.lib
        _bind(lib)
        name = type(env).__name__
        if name == "KernelSeatEnv":
            seats = max(1, int(env.reset_args.get("room", 1) or 1))
            ep = self.q * seats  # a party's room is its first member's
            self._fns = (lambda on: lib.rss_tape(env.k, ep, on), lambda: lib.rss_frame(env.k, ep),
                         lambda buf, cap: lib.rss_json(env.k, ep, buf, cap))
        elif name in DUEL_KINDS:
            if getattr(env, "groups", None) and len(env.groups) > 1:
                raise NotImplementedError("a record is of an env of one game size")
            kind, seats = DUEL_KINDS[name], getattr(env, "seats", 2)
            self._fns = (lambda on: lib.rtd_tape(kind, env.k, self.q, on), lambda: lib.rtd_frame(kind, env.k, self.q),
                         lambda buf, cap: lib.rtd_json(kind, env.k, self.q, buf, cap))
        elif name == "KernelCavesEnv":
            seats = 1
            self._fns = (lambda on: lib.rsc_tape(env.k, self.q, on), lambda: lib.rsc_frame(env.k, self.q),
                         lambda buf, cap: lib.rsc_json(env.k, self.q, buf, cap))
        elif name == "KernelZukEnv":
            seats = 1
            self._fns = (lambda on: lib.rsz_tape(env.k, self.q, on), lambda: lib.rsz_tape_frame(env.k, self.q),
                         lambda buf, cap: lib.rsz_tape_json(env.k, self.q, buf, cap))
        else:
            raise NotImplementedError(f"no record for {name}")
        self.seats = seats

    def start(self, env) -> None:
        """The record on for the fight, and its first frame: the fight as it starts."""
        self._bind_env(env)
        self._fns[0](1)
        self._fns[1]()

    def frame(self, env) -> None:
        self._fns[1]()

    def finish(self, env, result: dict) -> None:
        """The fight is over: its frames read, its row and each seat's last info kept, the record off."""
        _, _, read = self._fns
        n = read(None, 0)
        buf = ctypes.create_string_buffer(n + 1)
        read(buf, n + 1)
        self.frames = json.loads(buf.value.decode())
        self._fns[0](0)
        self.result = dict(result)
        self.info = np.asarray(env.info[self.q * self.seats:(self.q + 1) * self.seats]).round(6).tolist()
        if type(env).__name__ == "KernelCastleWarsEnv":
            from .kernel import CW_TALLY
            self.deeds = [dict(zip(CW_TALLY, map(int, row))) for row in env.tally()[0][self.q * self.seats:(self.q + 1) * self.seats]]


def record(task: str, tape: Tape, seed: int, names: list[str], sides: list[int]) -> dict[str, Any]:
    """The record a world stages: the task and seed, each actor's side (0 the first player's) and name, the grade's row
    and last infos, and the frames. The seats are the first actors; any past them are NPCs (rs_rl.tape's frames say
    which); [relative] where its tiles are the fight's own (RELATIVE)."""
    if tape.frames is None:
        raise RuntimeError("the game never ended in the grader's budget")
    if not tape.frames:
        raise RuntimeError(f"{task}: the kernel recorded no frames, cannot export a replay")
    info = tape.info
    if task == "stealing-creation":
        # Kernel rows alternate blue/red (stealingcreation::place). Actors and the world's seats are blue first, red second.
        names, sides = names[::2] + names[1::2], sides[::2] + sides[1::2]
        info = info[::2] + info[1::2]
    return {"v": 1, "task": task, "seed": seed, "side": tape.q % 2, "relative": task in RELATIVE, "seats": tape.seats, "sides": sides, "names": names,
            "result": tape.result, "info": info, "ticks": len(tape.frames), "frames": tape.frames}


def graded(task: str, bot, against, seeds: dict, seed: int = 0, side: int = 0, threads: int = 2, teams: Any = None) -> dict[str, Any]:
    """[bot] (a grade.Player) against [against] (a round's: the list of its others, the bot's seat the seed's first) on
    seed [seed] from side [side] (a score task's: alone), played as the
    grader plays it, recorded; [teams] (grade.Teams) the sides' own where the caller has asked for them.
    The grader's seeds up to [seed] are played (a game's rolls are its place in the batch: its seed and side), the
    others' records never kept."""
    from . import grade
    arena = grade.ARENAS[task]
    upto = {**seeds, **({"n": seed + 1} if "n" in seeds else {})}
    for key in ("kits", "brackets"):
        if key in seeds:
            upto[key] = seeds[key][:seed + 1]
    seats = arena.seats
    if arena.kind == "score":
        tape = Tape(0, seed)
        grade.scored(task, [bot], upto, threads, tape=tape, kits=teams)
        return record(task, tape, seed, [bot.name] * seats, [0] * seats)
    if arena.kind == "round":
        tape, group = Tape(0, seed), [bot, *against]
        grade.rounds(task, [(group, list(range(seed + 1)))], upto, threads, kits=teams, tape=tape)
        who = list(grade.seating(seats, seed, 0))
        return record(task, tape, seed, [group[w].name for w in who], who)
    tape = Tape(0, 2 * seed + side)
    grade.match(task, [(bot, against)], upto, threads, kits=teams, tape=tape)
    who = [0 if s % 2 == side else 1 for s in range(seats)]
    names = [(bot.name if w == 0 else against.name) for w in who]
    return record(task, tape, seed, names, who)


def opponents(named: list, n: int) -> list:
    """A round's [n] others from those [named], taken in turn and each a player of its own by name."""
    import copy
    out = []
    for i in range(n):
        p = copy.copy(named[i % len(named)])
        p.name, p.bots = p.name + (f" {i // len(named) + 1}" if i >= len(named) else ""), {}
        out.append(p)
    return out


def main(argv: list[str] | None = None) -> None:
    from . import grade
    from .botview import Schema, load_bot
    p = argparse.ArgumentParser(prog="python -m rs_rl.tape", description=__doc__.split("\n\n")[0])
    p.add_argument("bot")
    p.add_argument("task")
    p.add_argument("--seeds", required=True)
    p.add_argument("--seed", type=int, default=0)
    p.add_argument("--side", type=int, default=0)
    p.add_argument("--against", action="append", help="the opponent's bot.py (repeat for a round's others); default the task's baseline")
    p.add_argument("--out", help="where to write the record (default stdout)")
    a = p.parse_args(argv)
    league = pathlib.Path(__file__).resolve().parents[1] / "league"
    against = a.against or [str(league / "bench" / a.task / "tests" / "panel" / "baseline.py")]
    schema = Schema(a.task)
    bot = grade.Local(pathlib.Path(a.bot).stem, load_bot(a.bot), schema)
    others = [grade.Local(pathlib.Path(f).stem, load_bot(f), schema) for f in against]
    if grade.ARENAS[a.task].kind == "round":
        others = opponents(others, grade.ARENAS[a.task].seats - 1)
    rec = graded(a.task, bot, others if grade.ARENAS[a.task].kind == "round" else others[0], json.loads(pathlib.Path(a.seeds).read_text()), a.seed, a.side)
    text = json.dumps(rec, separators=(",", ":"))
    if a.out:
        pathlib.Path(a.out).write_text(text)
    else:
        print(text)


if __name__ == "__main__":
    main()
