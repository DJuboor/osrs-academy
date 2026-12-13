# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Donut ("do nuthin'"), a panel bot for stealing-creation: it never acts, the floor every other bot should clear."""


class Bot:
    def step(self, view):
        return {}
