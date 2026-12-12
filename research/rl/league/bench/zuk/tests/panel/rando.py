# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Rando, a practice opponent for zuk: an open option on the attack, prayer, consume and move heads, drawn (the same
draws each fight)."""
import numpy as np


class Bot:
    def __init__(self):
        self.rng = np.random.default_rng(7)

    def step(self, view):
        return {h: int(self.rng.choice(view.open(h))) for h in ("attack", "prayer", "consume", "move")}
