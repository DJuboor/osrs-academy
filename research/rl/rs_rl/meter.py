# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""What a session simulates, counted where the kernel is stepped, whoever steps it: `academy practice` and `versus`, a
script of the session's own, and the practice service's games for it (yardstick, versus against the baseline).

A game counts when it ends, its ticks always (a game's tick is one, however many play it). Where ACADEMY_METER names a
file, every process adds to it about every two seconds, a JSON line each: the time, who played (`kind`: yardstick, versus,
practice or own), the games, the ticks, the container's CPU seconds so far (its cgroup's), the command and the bot that
stood at /app/bot.py (its sha256's first twelve). Where ACADEMY_TICKS gives the session's budget, no game begins once
it is spent, and none whose usual length (ACADEMY_USUAL) the rest is not worth."""
from __future__ import annotations

import hashlib
import json
import os
import pathlib
import sys
import time

EVERY = 2.0  # seconds between a process's lines, at most
CPU = pathlib.Path("/sys/fs/cgroup/cpu.stat")
BOT = pathlib.Path("/app/bot.py")
OVER = 1.05  # a game under way is played out until this share of the budget, then stopped

kind = "own"  # who plays in this process: the academy command's name once one runs
_open: dict = {"pid": 0, "games": 0.0, "ticks": 0, "at": 0.0, "spent": 0, "read": 0}


class Spent(RuntimeError):
    """The session's budget of simulated ticks is spent, or too small for the games asked."""


def on() -> bool:
    return bool(os.environ.get("ACADEMY_METER"))


def budget() -> int | None:
    """The session's ticks to simulate (ACADEMY_TICKS), None without a budget."""
    return int(os.environ["ACADEMY_TICKS"]) if on() and os.environ.get("ACADEMY_TICKS") else None


def usual() -> int:
    """The usual ticks of a game of the session's task (ACADEMY_USUAL)."""
    return max(1, int(os.environ.get("ACADEMY_USUAL") or 1))


def spent() -> int:
    """The ticks simulated so far, every process's as written (this one's last two seconds too)."""
    o, f = _open, pathlib.Path(os.environ["ACADEMY_METER"])
    if f.is_file() and f.stat().st_size > o["read"]:
        with f.open("rb") as h:
            h.seek(o["read"])
            new = h.read()
        whole = new[:new.rfind(b"\n") + 1]
        o["read"] += len(whole)
        o["spent"] += sum(json.loads(line)["ticks"] for line in whole.splitlines())
    return o["spent"] + (o["ticks"] if o["pid"] == os.getpid() else 0)


def games_left() -> int | None:
    """What is left of the budget in games of the usual length, None without a budget."""
    most = budget()
    return None if most is None else max(0, round((most - spent()) / usual()))


def begin(games: float = 1) -> None:
    """Before [games] begin: Spent where the budget's rest is not worth them."""
    left = games_left()
    if left is not None and games > left:
        raise Spent(f"the session's budget of {budget():,} simulated ticks is spent: no new game begins (`academy clock`)" if left < 1 else
                    f"{games:,.0f} games do not fit what is left of the session's budget: {left:,} games of the usual {usual():,} ticks (`academy clock`)")


def count(games: float, ticks: int, now: bool = False) -> None:
    """[games] ended and [ticks] stepped by this process; written every EVERY seconds, or [now], or once they are a
    two-hundredth of the budget; Spent where the games under way have gone past OVER of it."""
    o, t, most = _open, time.time(), budget()
    if o["pid"] != os.getpid():  # a fork's count is its own
        o.update(pid=os.getpid(), games=0.0, ticks=0, at=t)
    o["games"] += games
    o["ticks"] += ticks
    if o["ticks"] and (now or t - o["at"] > EVERY or (most and o["ticks"] * 200 > most)):
        add(kind, o["games"], o["ticks"])
        o.update(games=0.0, ticks=0, at=t)
        if most and ticks and spent() > OVER * most:
            raise Spent(f"the session's budget of {most:,} simulated ticks is spent: the games under way are stopped (`academy clock`)")


def add(who: str, games: float, ticks: int) -> None:
    """A line of the meter's file."""
    cpu = int(CPU.read_text().split()[1]) // 1_000_000 if CPU.is_file() else None
    bot = hashlib.sha256(BOT.read_bytes()).hexdigest()[:12] if BOT.is_file() else None
    row = {"t": round(time.time(), 1), "kind": who, "games": round(games, 2), "ticks": ticks, "cpu_s": cpu, "bot": bot, "run": " ".join(sys.argv)[:160]}
    try:
        with open(os.environ["ACADEMY_METER"], "a") as f:
            f.write(json.dumps(row) + "\n")
    except OSError:
        pass  # a process that may not write there (a bot's own, as another user) plays on uncounted


def left() -> str | None:
    """The budget and what is left of it in words, None without one."""
    most = budget()
    if most is None:
        return None
    return (f"{games_left():,} of the session's {round(most / usual()):,} games left to simulate "
            f"({max(0, most - spent()):,} of {most:,} ticks, a game's usual length {usual():,})")


def rows(path: pathlib.Path) -> list[dict]:
    """A meter's lines; one cut off as its container stopped is left out."""
    out = []
    for line in path.read_text().splitlines() if path.is_file() else []:
        try:
            out.append(json.loads(line))
        except ValueError:
            continue
    return out


def minutes(lines: list[dict]) -> list[dict]:
    """The meter by the minute from its first line: each kind's games and ticks, and the CPU seconds by then."""
    out: dict[int, dict] = {}
    for r in sorted(lines, key=lambda r: r["t"]):
        m = out.setdefault(int((r["t"] - min(x["t"] for x in lines)) // 60), {"cpu_s": 0})
        k = m.setdefault(r["kind"], {"games": 0.0, "ticks": 0})
        k["games"], k["ticks"] = round(k["games"] + r["games"], 2), k["ticks"] + r["ticks"]
        m["cpu_s"] = max(m["cpu_s"], r["cpu_s"] or 0)
    return [{"minute": i, **m} for i, m in out.items()]
