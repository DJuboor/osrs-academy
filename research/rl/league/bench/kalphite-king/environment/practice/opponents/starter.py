# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for kalphite-king: copy it to /app/bot.py and make it better.

One Bot plays each seat of the team. Each tick it keeps up the protection prayer for the King's stance and Piety, steps
off any tile one of his marks covers (an orb, a dig, a charge) to the nearest clear one, eats a shark below half its
hitpoints, drinks a prayer potion under 25 prayer and otherwise attacks the Kalphite King with the main set. It never
answers the green goo, never turns to the marauders, never uses the special or other potions, and steps off a mark as
soon as it appears, though a move breaks the attack off.
Its seats bring no familiar: `familiar` names the one they bring (the task's instruction lists them).
`academy describe kalphite-king` lists every column of the view and every option of the action."""

PRAY = (("boss_magic", 1, "protect_magic"), ("boss_ranged", 2, "protect_missiles"), ("boss_melee", 3, "protect_melee"))


class Bot:
    def familiar(self):
        return None

    def step(self, view):
        s, g, h, mask = view.self, view.general, view.hazard, view.mask
        act = {}
        pray, col = next(((p, c) for st, p, c in PRAY if g[st] > 0.5), (3, "protect_melee"))
        if s[col] < 0.5 and mask["prayer"][pray]:
            act["prayer"] = pray
        if s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        if h.here_lands > 0 and mask["move"][1]:
            act["move"] = 1
        elif mask["target"][1]:
            act["attack"], act["target"] = 1, 1
        return act
