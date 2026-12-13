# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for graardor: Protect from Melee and Piety, the special while the bar is full, a shark below
half its hitpoints, a prayer potion under 25 prayer, and the main set on the boss; no other potions, no familiar."""


class Bot:
    def step(self, view):
        s, mask = view.self, view.mask
        act = {}
        if s.protect_melee < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        if mask["target"][1]:
            act["attack"], act["target"] = (2 if mask["attack"][2] else 1), 1
        return act
