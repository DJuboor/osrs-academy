# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The clan-wars baseline, held at 1000: the fight-pit baseline's fighter in a clan that piles on.

Its focus: of the enemies in its view still fighting, the one its clan piles on most (the players attacking it), then
the weakest, then the nearest; held while that enemy fights unless another is at least as piled on and weaker. With no
enemy in view it walks to the field's middle; it walks at its focus while it is over 7 tiles off; prays against its focus's next swing (guard); attacks with a style the focus
is not protecting (ice barrage on one not frozen, then range, melee with the set's weapon, blood barrage; with every
open style prayed against, the first open one anyway); a special (godsword, claws, maul, dragon dagger, as carried)
once the focus is under 55%; eats below half and a karambwan below a third; a brew below 40%, a restore or prayer
potion at low prayer, its boosts while they raise something."""

FOES = 20  # the entry's enemy slots: every enemy of a war of 20, those in view filling them
# (attack, its kind's head, kind): ice barrage, range, melee with the set's weapon, blood barrage
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}  # what the focus prays against each attack


class Bot:
    def guard(self, view):
        """The protect prayer for its focus's next swing: held until that swing is due, then the focus's weapon's style."""
        s, o = view.self, view.opponent
        style = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
        on = next((i for i, c in enumerate(("protect_melee", "protect_missiles", "protect_magic")) if s[c]), None)
        if o.ticks_to_next_attack * 8 > 1 and on is not None:
            style = on
        return (3, 2, 1)[style]

    def step(self, view):
        s, o, mask, c = view.self, view.opponent, view.mask, view.clanwars
        a = {}
        foes = [k for k in range(FOES) if c[f"foe{k}_present"] > 0.5 and c[f"foe{k}_dying"] < 0.5]
        mine = next((k for k in foes if c[f"foe{k}_focus"] > 0.5), None)

        def rank(k):
            return (-round(c[f"foe{k}_attacked"] * 20), c[f"foe{k}_hitpoints"], c[f"foe{k}_distance"])
        if foes:
            best = min(foes, key=rank)
            if (mine is None or rank(best) < rank(mine) and rank(best)[0] <= rank(mine)[0]) and mask["target"][best + 1]:
                a["target"] = best + 1
                mine = best
        a["prayer"] = next((k for k in (self.guard(view), 1, 2, 3, 4) if mask["prayer"][k]), 0)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.5 and mask["food"][1]:
            a["food"] = 1
        if hp < 0.34 and mask["karambwan"][1]:
            a["karambwan"] = 1
        low_prayer = s.prayer * 99 < 15
        a["potion"] = next((k for k, want in ((2, low_prayer), (6, low_prayer), (1, hp < 0.4), (3, True), (4, True), (5, True))
                            if want and mask["potion"][k]), 0)
        if not foes and mask["walk"][10]:
            a["walk"] = 10
            return a
        if mine is not None and c[f"foe{mine}_distance"] * 32 > 7 and mask["walk"][9]:
            a["walk"] = 9
            return a
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        fits = [(att, head, kind) for att, head, kind in open_
                if not o[PROTECTS[att]] and not (head == "mage" and kind == 1 and o.frozen_ticks > 0)]
        spec = next((k for k in (3, 2, 5, 4) if o.hitpoints < 0.55 and mask["attack"][3] and mask["melee"][k]), None)
        if spec is not None:
            a["attack"], a["melee"] = 3, spec
        elif fits or open_:
            att, head, kind = (fits or open_)[0]
            a["attack"] = att
            if head:
                a[head] = kind
        return a
