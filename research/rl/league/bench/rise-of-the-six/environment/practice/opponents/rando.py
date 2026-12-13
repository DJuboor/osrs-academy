# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Rando, a practice opponent for rise-of-the-six: an open option on the attack (and then the target), prayer, potion and
food heads, drawn (the same draws each fight)."""
import numpy as np


class Bot:
    def __init__(self):
        self.rng = np.random.default_rng(7)

    def step(self, view):
        act = {h: int(self.rng.choice(view.open(h))) for h in ("attack", "prayer", "potion", "food")}
        targets = [t for t in view.open("target") if t]
        if act["attack"] and targets:
            act["target"] = int(self.rng.choice(targets))
        else:
            act["attack"] = 0
        return act
