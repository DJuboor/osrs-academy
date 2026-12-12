# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for rise-of-the-six: copy it to /app/bot.py and make it better.

One Bot plays each seat of the team. Each tick it keeps Protect from Melee up (four of the six fight in melee), eats a
shark below half its hitpoints, drinks a prayer potion under 25 prayer and attacks the first brother it may with the
main set, crossing the rift by the portal when none on its side is left. It never dodges a special, never answers a
bind, a pin or a spear, and never uses the special.
`academy describe rise-of-the-six` lists every column of the view and every option of the action."""


class Bot:
    def step(self, view):
        s, mask = view.self, view.mask
        act = {}
        if s.protect_melee < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        open_ = [t for t in view.open("target") if t]
        if open_:
            act["attack"], act["target"] = 1, open_[0]
        elif mask["move"][4]:
            act["move"] = 4
        return act
