"""The latency model: ticks that pass between an observation and the action it leads to.

A lockstep world waits for the policy; a real one does not. Each step samples d ticks from a distribution matched to
the deployment: mean inference_ms / tick_ms, a relative jitter, and an occasional long stall. d = 0 is a policy that
answers within the tick.

Reaction is the same model put on a duellist as a person's reaction time: one d a fight, the
click chosen on a tick's observation landing d ticks later, while the policy keeps choosing every tick.
"""
from __future__ import annotations

from dataclasses import dataclass

import numpy as np


@dataclass
class Latency:
    inference_ms: float = 0.0   # the policy's mean time to answer
    tick_ms: float = 600.0      # the deployment's tick
    jitter: float = 0.3         # relative spread (lognormal sigma)
    stall_p: float = 0.0        # chance of a stall on a step
    stall_ms: float = 5000.0    # a stall's length

    def sample(self, rng: np.random.Generator) -> int:
        ms = 0.0
        if self.inference_ms > 0:
            ms = self.inference_ms * rng.lognormal(-self.jitter ** 2 / 2, self.jitter)  # mean inference_ms
        if self.stall_p and rng.random() < self.stall_p:
            ms += self.stall_ms
        return int(ms // self.tick_ms)


# A person's reaction in a duel: from a change shown at a tick to the click reaching the server. A choice among a few
# answers (which prayer, which style) takes 350-450 ms (Hick's law), moving the mouse to the prayer or inventory slot
# and clicking 250-350 ms (Fitts), the network 30-60 ms: about 800 ms, spread lognormally (sigma 0.35, as reaction
# times are skewed). A click lands on the first tick after it arrives, so d = floor(ms / 600): 26% of fights 0 ticks,
# 65% 1, 9% 2, under 1% 3.
HUMAN = Latency(inference_ms=800.0, tick_ms=600.0, jitter=0.35)


class Reaction:
    """Each row's reaction delay: d ticks (one a fight, drawn from [latency], at most [cap]; or [fixed] for every fight)
    between the observation an action was chosen on and the tick it lands. The trainer steps one tick at a time, so the
    action sent at a step is the one chosen d steps before (every head 0, nothing, while a fight's first d choices are
    on their way). [pending] is what a row has chosen that has not landed, which a person knows: the delay one-hot
    (cap + 1) and the queued actions one-hot per head, newest first, cap slots."""

    def __init__(self, n: int, heads: list[int], cap: int, rng: np.random.Generator, latency: Latency | None = None,
                 fixed: int | None = None):
        self.heads, self.cap, self.rng, self.latency, self.fixed = heads, cap, rng, latency, fixed
        self.off = np.concatenate([[0], np.cumsum(heads)[:-1]])
        self.d = np.zeros(n, np.int64)
        self.queue: list[list[np.ndarray]] = [[] for _ in range(n)]
        self.reset(np.arange(n))

    @staticmethod
    def width(heads: list[int], cap: int) -> int:
        """The columns [pending] adds to a row's input."""
        return cap + 1 + cap * sum(heads)

    def draw(self) -> int:
        if self.fixed is not None:
            return min(self.fixed, self.cap)
        return min(self.latency.sample(self.rng), self.cap) if self.latency else 0

    def reset(self, rows) -> None:
        """These rows start a new fight: a new delay, nothing on its way."""
        for r in np.asarray(rows).ravel():
            self.d[r] = self.draw()
            self.queue[r] = []

    def send(self, acts: np.ndarray) -> np.ndarray:
        """The actions chosen this step in; the actions that land this step out."""
        out = np.zeros_like(acts)
        for r, a in enumerate(acts):
            q = self.queue[r]
            q.append(a.copy())
            if len(q) > self.d[r]:
                out[r] = q.pop(0)
        return out

    def pending(self, cap: int | None = None) -> np.ndarray:
        """Each row's delay and its actions on their way (rows x [width]), laid out for [cap] (default this one's: a
        net trained with another cap reads its own layout)."""
        cap = self.cap if cap is None else cap
        n, A = len(self.d), sum(self.heads)
        x = np.zeros((n, self.width(self.heads, cap)), np.float32)
        x[np.arange(n), np.minimum(self.d, cap)] = 1.0
        for r, q in enumerate(self.queue):
            for slot, a in enumerate(reversed(q[-cap:] if cap else [])):
                x[r, cap + 1 + slot * A + self.off + a] = 1.0
        return x
