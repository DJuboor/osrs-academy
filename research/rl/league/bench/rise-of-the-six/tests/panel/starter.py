# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for rise-of-the-six: copy it to /app/bot.py and make it better.

One Bot plays each seat of the team. Each tick it keeps Protect from Melee up (four of the six fight in melee), eats a
shark below half its hitpoints, drinks a prayer potion under 25 prayer, steps off a tile a mark is about to land on, and
attacks the weakest brother it may that is not shielded (Dharok soaking, Ahrim in flight) with the main set, crossing
the rift by the portal when none on its side is left. It never answers a bind, a pin or a spear, and never uses the
special.
Its seats bring no familiar: `familiar` names the one they bring (the task's instruction lists them).
`academy describe rise-of-the-six` lists every column of the view and every option of the action."""

SLOTS = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")


class Bot:
    def familiar(self):
        return None

    def step(self, view):
        s, n, mask = view.self, view.npcs, view.mask
        act = {}
        if s.protect_melee < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        if view.hazard.here_lands > 0.7 and mask["move"][1]:
            act["move"] = 1
            return act
        open_ = [t for t in view.open("target") if t]
        if open_:
            fit = [t for t in open_ if n[f"{SLOTS[t - 1]}_shielded"] < 0.5] or open_
            act["attack"], act["target"] = 1, min(fit, key=lambda t: n[f"{SLOTS[t - 1]}_hitpoints"])
        elif mask["move"][4]:
            act["move"] = 4
        return act
