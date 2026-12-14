# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for graardor: copy it to /app/bot.py and make it better.

Each tick it keeps Protect from Melee up, eats a shark below half its hitpoints and attacks General Graardor with the
main set. It never uses the special, Piety, potions or the familiar, and never saves prayer while the boss respawns.
Its trips bring no familiar: `familiar` names the one they bring (the task's instruction lists them).
`academy describe graardor` lists every column of the view and every option of the action."""


class Bot:
    def familiar(self):
        return None

    def step(self, view):
        s, mask = view.self, view.mask
        act = {}
        if s.protect_melee < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if mask["target"][1]:
            act["attack"], act["target"] = 1, 1
        return act
