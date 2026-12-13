# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for fist-of-guthix: hunted, it takes and wields a stone and gathers at the Fist, a bandage under
25%; hunter, it attacks with a style the opponent is not protecting and walks to the Fist with the opponent out of
sight. It never prays or shelters in a house."""

STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}


class Bot:
    def step(self, view):
        s, o, g, mask = view.self, view.opponent, view.game, view.mask
        act = {}
        if g.hunted > 0.5:
            if s.hitpoints < 0.25 and mask["fog"][5]:
                act["fog"] = 5
            elif s.stone_worn > 0.5:
                if g.fist_distance > 2 / 48 and mask["move"][9]:
                    act["move"] = 9
            elif mask["fog"][2]:
                act["fog"] = 2
            elif mask["fog"][1]:
                act["fog"] = 1
            elif mask["move"][11]:
                act["move"] = 11
            return act
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        pick = next((x for x in open_ if not o[PROTECTS[x[0]]]), open_[0] if open_ else None)
        if o.visible > 0.5 and pick:
            act["attack"] = pick[0]
            if pick[1]:
                act[pick[1]] = pick[2]
        elif o.visible < 0.5 and mask["move"][9]:
            act["move"] = 9
        return act
