# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Donut ("do nuthin'"), a panel bot for bounty-hunter: it never acts, the floor every other bot should clear."""
import pathlib

from rs_rl.botview import load_bot

Starter = load_bot(pathlib.Path(__file__).with_name("starter.py"))  # its team is the starter's


class Bot(Starter):
    def step(self, view):
        return {}
