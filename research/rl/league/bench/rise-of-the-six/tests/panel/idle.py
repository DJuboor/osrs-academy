# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A panel bot for rise-of-the-six: does nothing (every head 0); each seat stands where it comes in, the game's own
auto-retaliate all it does."""


class Bot:
    def step(self, view):
        return {}
