# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for duel-kits: copy it to /app/bot.py and make it better.

Each tick it eats below half its hitpoints, keeps Protect from Melee up, and attacks with the first style the kit
opens: melee with the set's weapon, then range, then ice barrage. It never drinks, switches prayers, specials or moves.
`academy-league describe duel-kits` lists every column of the view and every option of the action."""


class Bot:
    def step(self, view):
        s, mask = view.self, view.mask
        act = {"prayer": 3 if mask["prayer"][3] else next(iter(view.open("prayer")[1:]), 0)}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
