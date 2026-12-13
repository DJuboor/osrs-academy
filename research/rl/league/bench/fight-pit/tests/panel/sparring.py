# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for fight-pit: takes the first other player in the round as its focus when it has none, walks at
it while it is over 7 tiles off, prays against its weapon, eats below 40%, attacks with a style it is not protecting;
no potions, no specials."""

STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}


class Bot:
    def step(self, view):
        s, o, mask = view.self, view.opponent, view.mask
        weapon = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
        act = {"prayer": next((k for k in ((3, 2, 1)[weapon], 1, 2, 3) if mask["prayer"][k]), 0)}
        if s.hitpoints < 0.4 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        p = view.pit
        foes = [k for k in range(7) if p[f"foe{k}_present"] > 0.5 and p[f"foe{k}_in_round"] > 0.5]
        mine = next((k for k in foes if p[f"foe{k}_focus"] > 0.5), None)
        if mine is None and foes and mask["target"][foes[0] + 1]:
            act["target"] = foes[0] + 1
        if mine is not None and p[f"foe{mine}_distance"] * 26 > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        pick = next((x for x in open_ if not o[PROTECTS[x[0]]]), open_[0] if open_ else None)
        if pick:
            act["attack"] = pick[0]
            if pick[1]:
                act[pick[1]] = pick[2]
        return act
