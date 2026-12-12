# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for fist-of-guthix: copy it to /app/bot.py and make it better.

Hunted, it takes a stone, wields it and walks to the Fist; hunter, it attacks with the first style the kit opens (melee
with the set's weapon, then range, then ice barrage). It never prays, bandages, shelters in a house or uses the orb.
`academy describe fist-of-guthix` lists every column of the view and every option of the action."""


class Bot:
    def step(self, view):
        s, g, mask = view.self, view.game, view.mask
        act = {}
        if g.hunted > 0.5:
            if s.stone_worn > 0.5:
                if g.fist_distance > 2 / 48 and mask["move"][9]:
                    act["move"] = 9
            elif mask["fog"][2]:
                act["fog"] = 2
            elif mask["fog"][1]:
                act["fog"] = 1
            elif mask["move"][11]:
                act["move"] = 11
            return act
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
