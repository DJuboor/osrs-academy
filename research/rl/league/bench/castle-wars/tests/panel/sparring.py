# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for castle-wars: a third of a team defends, the rest attack.

The Bots of a team take their roles in the order they are made: every third one made defends, the others
attack. Every seat takes the standard act whenever it opens (take the enemy's, capture at its own stand, pick one up),
eats below half its hitpoints and takes four bandages in the respawn room when it carries none. An attacker goes for
the enemy's standard and home with it, fighting no one on the way. The defender holds its own stand, fighting an enemy
within two tiles of it with a style that enemy is not protecting; while its own standard is taken it goes after the
carrier, the standard where it lies, and fights the carrier within two tiles."""

STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}
SLOTS = 49  # the entry's player slots (p0 to p48), the players in view filling them


class Bot:
    made = 0

    def __init__(self):
        self.defends = Bot.made % 3 == 0
        Bot.made += 1

    def step(self, view):
        s, cw, o, mask = view.self, view.castlewars, view.opponent, view.mask
        a = {}
        if mask["act"][1]:
            a["act"] = 1
        elif cw.respawn_room > 0.5 and cw.bandages < 0.05 and mask["act"][2]:
            a["act"] = 2
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            a["food"] = 1
        if not self.defends or cw.carrying_theirs > 0.5:
            if mask["walk"][11]:
                a["walk"] = 11
            return a
        others = [k for k in range(SLOTS) if cw[f"p{k}_present"] > 0.5 and cw[f"p{k}_teammate"] < 0.5 and cw[f"p{k}_dying"] < 0.5]
        if cw.own_taken > 0.5:
            want = next((k for k in others if cw[f"p{k}_carrying"] > 0.5), None)
        else:
            near = [k for k in others if cw[f"p{k}_distance"] * 32 <= 6]
            want = min(near, key=lambda k: cw[f"p{k}_distance"]) if near else None
        if want is not None and cw[f"p{want}_focus"] < 0.5 and mask["target"][want + 1]:
            a["target"] = want + 1
        if want is not None and cw[f"p{want}_focus"] > 0.5 and cw[f"p{want}_distance"] * 32 <= 2:
            open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
            pick = next((x for x in open_ if not o[PROTECTS[x[0]]]), open_[0] if open_ else None)
            if pick:
                a["attack"] = pick[0]
                if pick[1]:
                    a[pick[1]] = pick[2]
                return a
        if cw.own_taken > 0.5:
            if want is not None and cw[f"p{want}_focus"] > 0.5 and mask["walk"][9]:
                a["walk"] = 9
            elif mask["walk"][13]:
                a["walk"] = 13
        elif want is not None and cw[f"p{want}_focus"] > 0.5 and mask["walk"][9]:
            a["walk"] = 9
        elif mask["walk"][12]:
            a["walk"] = 12
        return a
