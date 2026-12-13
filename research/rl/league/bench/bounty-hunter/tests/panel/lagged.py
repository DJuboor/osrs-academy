# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A panel bot for bounty-hunter: the baseline with its overhead a tick behind (it puts on the prayer the baseline chose
last tick)."""
import pathlib

from rs_rl.botview import load_bot

Baseline = load_bot(pathlib.Path(__file__).with_name("baseline.py"))


class Bot(Baseline):
    def __init__(self):
        super().__init__()
        self.last = None

    def step(self, view):
        a = super().step(view)
        prayer, self.last = self.last, a.get("prayer", 0)
        if prayer is not None and view.mask["prayer"][prayer]:
            a["prayer"] = prayer
        return a
