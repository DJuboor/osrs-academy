# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A bot of the sized clan-wars field: the baseline held to one style of attack (STYLE) where its kit has it."""
import pathlib

from rs_rl.botview import load_bot

STYLE = 3  # 1 magic, 2 ranged, 3 melee
HEADS = {1: "mage", 3: "melee"}
Baseline = load_bot(pathlib.Path(__file__).with_name("baseline.py"))


class Bot(Baseline):
    def step(self, view):
        act = super().step(view)
        head = HEADS.get(STYLE)
        if act.get("attack", 0) in (0, STYLE) or not view.mask["attack"][STYLE] or (head and not view.mask[head][1]):
            return act
        act = {k: v for k, v in act.items() if k not in ("attack", "melee", "mage")}
        return act | {"attack": STYLE} | ({head: 1} if head else {})
