# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for rise-of-the-six: Protect from Melee and Piety, off a tile a mark is about to land on, a shark
below half its hitpoints, a prayer potion under 25 prayer, and the main set on the nearest brother it may fight, through
the portal when none on its side is left; no special, no answer to a bind, a pin or a spear, no other potions."""


class Bot:
    def step(self, view):
        s, n, h, mask = view.self, view.npcs, view.hazard, view.mask
        act = {}
        if s.protect_melee < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        slots = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")
        open_ = [k for k in range(6) if mask["target"][k + 1]]
        if h.here_lands > 0 and mask["move"][1]:
            act["move"] = 1
        elif open_:
            k = min(open_, key=lambda k: n[f"{slots[k]}_distance"])
            act["attack"], act["target"] = 1, k + 1
        elif mask["move"][4]:
            act["move"] = 4
        return act
