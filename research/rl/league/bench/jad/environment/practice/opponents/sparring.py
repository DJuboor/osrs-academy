# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for jad: prays by Jad's swing (the telegraph), drinks a brew below half and a restore at low
prayer, and attacks Jad only, leaving his healers alone."""

PRAYERS = {"jad_melee": 1, "jad_ranged": 2, "jad_magic": 3}
ON = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}


class Bot:
    def step(self, view):
        s, t, n, mask = view.self, view.telegraph, view.npcs, view.mask
        act = {}
        overhead = next((PRAYERS[c] for c in PRAYERS if t[c] > 0.5), 0)
        if overhead and s[ON[overhead]] < 0.5 and mask["prayer"][overhead]:
            act["prayer"] = overhead
        if s.hitpoints < 0.5 and mask["consume"][2]:
            act["consume"] = 2
        elif s.prayer < 0.3 and mask["consume"][3]:
            act["consume"] = 3
        jad = next((k for k in range(1, 9) if n[f"npc{k}_present"] > 0.5 and n[f"npc{k}_jad"] > 0.5), 0)
        if jad and mask["attack"][jad]:
            act["attack"] = jad
        return act
