# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A panel bot of the trading tasks: the baseline a step behind (it acts on the view of ten minutes before)."""
import pathlib

from rs_rl.botview import load_bot

Baseline = load_bot(pathlib.Path(__file__).with_name("baseline.py"))


class Bot(Baseline):
    def __init__(self):
        super().__init__()
        self.last = None

    def step(self, view):
        seen, self.last = self.last, view
        return super().step(seen) if seen is not None else [{"collect": "all"}]
