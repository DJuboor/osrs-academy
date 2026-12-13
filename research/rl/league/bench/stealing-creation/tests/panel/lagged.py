# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A panel bot for stealing-creation: the baseline a tick late (each tick it plays what the baseline chose from the last
tick's view, where the mask still allows it)."""
import pathlib

from rs_rl.botview import load_bot

Baseline = load_bot(pathlib.Path(__file__).with_name("baseline.py"))


class Bot(Baseline):
    def __init__(self):
        super().__init__()
        self.last = {}

    def step(self, view):
        a, self.last = self.last, super().step(view)
        return {head: o for head, o in a.items() if view.mask[head][o]}
