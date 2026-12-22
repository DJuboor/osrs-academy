# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Rando, a practice opponent for fight-pit: an open option on every head, drawn (the same draws each fight)."""
import pathlib

import numpy as np

from rs_rl.botview import load_bot

Starter = load_bot(pathlib.Path(__file__).with_name("starter.py"))  # its team is the starter's


class Bot(Starter):
    def __init__(self):
        self.rng = np.random.default_rng(7)

    def step(self, view):
        act = {}
        for head in ("attack", "potion", "food", "karambwan", "prayer", "walk", "target"):
            act[head] = int(self.rng.choice(view.open(head)))
        if act["attack"] == 3:
            act["melee"] = int(self.rng.choice(view.open("melee")[1:] or [0]))
        if act["attack"] == 1:
            act["mage"] = int(self.rng.choice(view.open("mage")[1:] or [0]))
        return act
