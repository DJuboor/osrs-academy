# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for clan-wars: copy it to /app/bot.py and make it better. One Bot plays each seat of your clan.

Each seat fights its focus (the war gives it the nearest enemy when its own falls): it walks at the focus while it is
over 7 tiles off and attacks it with the first style the kit opens (melee with the set's weapon, then range, then ice
barrage), eating below half its hitpoints. It never chooses its focus, prays, drinks or specials, and the clan works
together in nothing. `academy describe clan-wars` lists every column of the view and every option of the action."""


class Bot:
    def step(self, view):
        s, mask, c = view.self, view.mask, view.clanwars
        act = {}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        mine = next((k for k in range(7) if c[f"foe{k}_present"] > 0.5 and c[f"foe{k}_focus"] > 0.5), None)
        if mine is not None and c[f"foe{mine}_distance"] * 32 > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
