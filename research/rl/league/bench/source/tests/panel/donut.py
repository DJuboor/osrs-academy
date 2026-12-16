# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Donut ("do nuthin'"), a panel bot of the trading tasks: it never trades, the floor every other bot should clear."""


class Bot:
    def step(self, view):
        return []
