# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for corp: copy it to /app/bot.py and make it better.

One Bot plays each seat of the team. Each tick it keeps Protect from Magic up, eats a shark below 75% of its hitpoints,
drinks a prayer potion under 25 prayer and attacks the Corporeal Beast: with the special while the bar is full, else the
main set. It never uses Piety, other potions or the familiar, never kills the dark energy core, and never saves prayer
while the boss respawns.
`academy describe corp` lists every column of the view and every option of the action."""


class Bot:
    def step(self, view):
        s, mask = view.self, view.mask
        act = {}
        if s.protect_magic < 0.5 and mask["prayer"][1]:
            act["prayer"] = 1
        if s.hitpoints < 0.75 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        if mask["target"][1]:
            act["attack"], act["target"] = (2 if mask["attack"][2] else 1), 1
        return act
