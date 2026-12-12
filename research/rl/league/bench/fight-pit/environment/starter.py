# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for fight-pit: copy it to /app/bot.py and make it better.

Each tick it eats below half its hitpoints, keeps Protect from Melee up, takes the first other player in the round as its
focus when it has none, walks at the focus while it is over 7 tiles off, and attacks it with the first style the kit
opens: melee with the set's weapon, then range, then ice barrage. It never drinks, switches prayers or specials.
`academy describe fight-pit` lists every column of the view and every option of the action."""


class Bot:
    def step(self, view):
        s, mask = view.self, view.mask
        act = {"prayer": 3 if mask["prayer"][3] else next(iter(view.open("prayer")[1:]), 0)}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        p = view.pit
        foes = [k for k in range(7) if p[f"foe{k}_present"] > 0.5 and p[f"foe{k}_in_round"] > 0.5]
        mine = next((k for k in foes if p[f"foe{k}_focus"] > 0.5), None)
        if mine is None and foes and mask["target"][foes[0] + 1]:
            act["target"] = foes[0] + 1
        if mine is not None and p[f"foe{mine}_distance"] * 26 > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
