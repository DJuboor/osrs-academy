# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Rando, a practice opponent for stealing-creation: an open option on every head, drawn (the same draws each game)."""
import numpy as np


class Bot:
    def __init__(self):
        self.rng = np.random.default_rng(7)

    def step(self, view):
        return {h: int(self.rng.choice(view.open(h))) for h in ("go", "act", "make", "fight", "target", "prayer")}
