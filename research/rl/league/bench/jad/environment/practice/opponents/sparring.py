# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for jad: through the waves Protect from Magic while a Ket-Zek is up and Protect from Missiles
otherwise, the nearest monster attacked; against Jad the overhead his swing names (the telegraph), Jad attacked and his
healers left alone. A brew below half hitpoints and a restore at low prayer."""

PRAYERS = {"jad_melee": 1, "jad_ranged": 2, "jad_magic": 3}
ON = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}


class Bot:
    def step(self, view):
        s, t, n, mask = view.self, view.telegraph, view.npcs, view.mask
        act = {}
        up = [k for k in range(1, 9) if n[f"npc{k}_present"] > 0.5]
        if t.jad_present > 0.5:
            overhead = next((PRAYERS[c] for c in PRAYERS if t[c] > 0.5), 0)
            target = next((k for k in up if n[f"npc{k}_jad"] > 0.5), 0)
        else:
            overhead = 3 if any(n[f"npc{k}_ket_zek"] > 0.5 for k in up) else 2
            target = min(up, key=lambda k: n[f"npc{k}_distance"], default=0)
        if overhead and s[ON[overhead]] < 0.5 and mask["prayer"][overhead]:
            act["prayer"] = overhead
        if s.hitpoints < 0.5 and mask["consume"][2]:
            act["consume"] = 2
        elif s.prayer < 0.3 and mask["consume"][3]:
            act["consume"] = 3
        if target and mask["attack"][target]:
            act["attack"] = target
        return act
