"""Written bots: a duel policy a person or an agent wrote as code, playing in the arena beside the checkpoints.

A written bot is one Python file, `<run>/bots/<name>.py`, defining `act(obs, mask)`: `obs` and `mask` are one row's
observation and masks as the duel contract lays them out (lists by entry and head name, rl/contract.json), and it
returns one integer a head: a dict by head name (a head left out plays 0), or a list in the contract's head order. It plays as the entrant `w:<name>` on the run's ladder, on
the same scale as the checkpoints and the baseline.

The code is someone else's, so it never runs in the arena's own process: each bot is a child Python (isolated mode,
1 GB of memory, and as the user nobody in the arena's container) given the bot's source, then fed one tick's rows a line at a time. A tick it does not answer within [BUDGET_S], or answers wrongly,
it plays every head's no-op (0) for those rows, and a bot that dies is started again.
"""
from __future__ import annotations

import json
import logging
import os
import pathlib
import select
import subprocess
import sys

import numpy as np

log = logging.getLogger("rs_rl.written")
BUDGET_S = 0.5  # a tick's answer for all its rows (the game's tick is 0.6 s)

CHILD = r'''
import json, resource, sys, types
try:
    resource.setrlimit(resource.RLIMIT_AS, (1 << 30, 1 << 30))
except (ValueError, OSError):
    pass  # not every system caps a process's address space (macOS); the arena's container does
# the bot's source comes as the first line, not from its file: as nobody this process may not read the file
bot = types.ModuleType("bot")
bot.__file__ = sys.argv[1]
exec(compile(json.loads(sys.stdin.readline()), sys.argv[1], "exec"), bot.__dict__)
def answer(a, mask):
    if isinstance(a, dict):
        return [int(a.get(h, 0)) for h in mask]
    a = [int(x) for x in a]
    return a + [0] * (len(mask) - len(a))  # a bot written before heads were added: those play nothing
for line in sys.stdin:
    rows = json.loads(line)
    try:
        out = [answer(bot.act(r["obs"], r["mask"]), r["mask"]) for r in rows]
    except Exception as e:
        out = {"error": f"{type(e).__name__}: {e}"[:300]}
    sys.stdout.write(json.dumps(out) + "\n")
    sys.stdout.flush()
'''


class Written:
    """One written bot, run in its own child process."""

    def __init__(self, path: pathlib.Path, heads: int):
        self.path, self.heads = path, heads
        self.proc: subprocess.Popen | None = None
        self.failures = 0  # ticks answered late, wrongly or not at all
        self.error: str | None = None  # the last of them, for whoever wrote the bot

    def _start(self) -> None:
        # as nobody where the arena runs as root (its container): the bot's code can then read neither the match
        # world's operator token nor write the run's files
        who = {"user": 65534, "group": 65534, "extra_groups": []} if os.geteuid() == 0 else {}
        self.proc = subprocess.Popen([sys.executable, "-I", "-c", CHILD, str(self.path)], stdin=subprocess.PIPE, cwd="/",
                                     stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, bufsize=1, **who)
        # its source read here: a file only root (the arena, the trainers) can read never loaded as nobody, and the
        # bot played no-ops (D7)
        self.proc.stdin.write(json.dumps(self.path.read_text()) + "\n")

    def act(self, obs: list[dict], mask: list[dict]) -> np.ndarray:
        """Actions for these rows (each row's obs and mask as lists), every head 0 where the bot fails."""
        none = np.zeros((len(obs), self.heads), np.int64)
        try:
            if self.proc is None or self.proc.poll() is not None:
                self._start()
            self.proc.stdin.write(json.dumps([{"obs": o, "mask": m} for o, m in zip(obs, mask)]) + "\n")
            self.proc.stdin.flush()
            ready, _, _ = select.select([self.proc.stdout], [], [], BUDGET_S)
            if not ready:
                raise TimeoutError(f"no answer in {BUDGET_S} s")
            out = json.loads(self.proc.stdout.readline())
            if isinstance(out, dict):
                raise RuntimeError(out.get("error"))
            a = np.asarray(out, np.int64)
            if a.shape != none.shape:
                raise ValueError(f"answered {a.shape}, wanted {none.shape}")
            return a
        except Exception as e:  # noqa: BLE001 - whatever the bot does wrong, the fight goes on
            self.failures += 1
            self.error = f"{type(e).__name__}: {e}"[:300]
            if self.failures <= 5 or self.failures % 1000 == 0:  # a bot that fails every tick would fill the log
                log.warning("%s: %s", self.path.stem, e)
            if isinstance(e, (TimeoutError, BrokenPipeError, ValueError)) and self.proc:
                self.proc.kill()  # a late answer would be read as the next tick's: start it again
                self.proc = None
            return none

    def close(self) -> None:
        if self.proc:
            self.proc.kill()
