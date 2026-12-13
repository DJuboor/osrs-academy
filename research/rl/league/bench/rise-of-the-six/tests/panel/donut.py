# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Donut ("do nuthin'"), a panel bot for rise-of-the-six: it never acts, the floor every other bot should clear."""


class Bot:
    def step(self, view):
        return {}
