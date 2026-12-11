"""Live play as training data (R40): every seated fight's observations, masks, acts and outcome, one compressed file an
episode under <root>/<game>/<date>/ (np.savez_compressed: x, the observation's entries flat in the contract's order and
the privileged block; mask; act, -1 where none was chosen; did, each step's fate as the world tells it; meta, a JSON
string: the checkpoint, the opponent's kind, the gear, the pace, the outcome). The folder is capped: past --log-cap-gb
the oldest files go first. Written by the seat server (rs_rl.seats) and the fight server (rs_rl.fight) for the worlds
that ask (world.rl_log_live, on for the dev world); nothing here reads an episode back, a training arm does.
"""
from __future__ import annotations

import json
import logging
import pathlib
import threading
import time
from collections import deque

import numpy as np

log = logging.getLogger("rs_rl.livelog")
MAX_STEPS = 20000  # an episode longer than this is written whole and a new one starts (a Fight Cave run is about 8,300)


class Episode:
    """One seated fight's steps as they come, then its arrays."""

    def __init__(self, meta: dict):
        self.meta = dict(meta)
        self.x: list[np.ndarray] = []
        self.m: list[np.ndarray] = []
        self.a: list[np.ndarray] = []
        self.did: list[str] = []

    def step(self, x: np.ndarray, m: np.ndarray, act: list[int] | None, heads: int, did: str = "") -> None:
        self.x.append(np.asarray(x, np.float32))
        self.m.append(np.asarray(m, np.int8))
        self.a.append(np.asarray(act if act is not None else [-1] * heads, np.int16))
        self.did.append(did)

    def __len__(self) -> int:
        return len(self.x)

    def arrays(self) -> dict[str, np.ndarray]:
        return {"x": np.stack(self.x), "mask": np.stack(self.m), "act": np.stack(self.a), "did": np.asarray(self.did)}


class LiveLog:
    """Episodes into <root>/<game>/<date>/<time>-<id>.npz, the whole folder kept under [cap] bytes, oldest out first."""

    def __init__(self, root: pathlib.Path, cap: int):
        self.root, self.cap = pathlib.Path(root), cap
        self.lock = threading.Lock()
        # what is there already, by its sizes alone (no file is read): the oldest first
        files = sorted(self.root.glob("*/*/*.npz"), key=lambda p: (p.parent.name, p.name))
        self.files = deque((p, p.stat().st_size) for p in files)
        self.total = sum(s for _, s in self.files)
        self.n = 0

    def write(self, game: str, ep: Episode, outcome: dict | None) -> pathlib.Path | None:
        """[ep] with its [outcome] (None: the fight was cut off, its end never told) as one file; None for an empty one."""
        if not len(ep):
            return None
        now = time.gmtime()
        d = self.root / game / time.strftime("%Y-%m-%d", now)
        with self.lock:
            self.n += 1
            path = d / f"{time.strftime('%H%M%S', now)}-{ep.meta.get('seat', 'x')}-{self.n}.npz"
        meta = ep.meta | {"steps": len(ep), "outcome": outcome, "written": time.strftime("%Y-%m-%dT%H:%M:%SZ", now)}
        try:
            d.mkdir(parents=True, exist_ok=True)
            np.savez_compressed(path, meta=np.asarray(json.dumps(meta, default=str)), **ep.arrays())
        except OSError:
            log.exception("live log %s", path)
            return None
        with self.lock:
            self.files.append((path, path.stat().st_size))
            self.total += self.files[-1][1]
            while self.total > self.cap and len(self.files) > 1:
                old, size = self.files.popleft()
                old.unlink(missing_ok=True)
                self.total -= size
        return path


def from_args(root: str | None, cap_gb: float) -> LiveLog | None:
    """--log-dir and --log-cap-gb: a log, or None (off) without a folder."""
    return LiveLog(pathlib.Path(root), int(cap_gb * 2 ** 30)) if root else None
