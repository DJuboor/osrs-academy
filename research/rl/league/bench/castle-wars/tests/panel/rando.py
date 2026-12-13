# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Rando, a practice opponent for castle-wars: an open option on the attack, prayer, food, walk, target and act heads,
drawn (the same draws each game)."""
import numpy as np


class Bot:
    def __init__(self):
        self.rng = np.random.default_rng(7)

    def step(self, view):
        act = {h: int(self.rng.choice(view.open(h))) for h in ("attack", "prayer", "food", "walk", "target", "act")}
        if act["attack"] == 3:
            act["melee"] = int(self.rng.choice(view.open("melee")[1:] or [0]))
        if act["attack"] == 1:
            act["mage"] = int(self.rng.choice(view.open("mage")[1:] or [0]))
        return act
