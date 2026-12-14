# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Sparring, a practice opponent for clan-wars: every seat fights the nearest enemy.

Each tick a seat takes the nearest enemy in view still fighting as its focus (with none in view it walks to the field's
middle), walks at it while it is over 7 tiles off and
attacks it with a style it is not protecting (melee with the set's weapon, range, ice barrage; else the first open),
keeps Protect from Melee up and eats below half its hitpoints."""

STYLES = ((3, "melee", 1), (2, None, 0), (1, "mage", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}


class Bot:
    def step(self, view):
        s, o, mask, c = view.self, view.opponent, view.mask, view.clanwars
        a = {"prayer": 3 if mask["prayer"][3] else 0}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            a["food"] = 1
        if c.foe0_present < 0.5 and mask["walk"][10]:
            a["walk"] = 10
            return a
        if mask["target"][1] and c.foe0_focus < 0.5:
            a["target"] = 1
            return a
        if c.foe0_distance * 32 > 7 and mask["walk"][9]:
            a["walk"] = 9
            return a
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        fits = [x for x in open_ if not o[PROTECTS[x[0]]]]
        if fits or open_:
            att, head, kind = (fits or open_)[0]
            a["attack"] = att
            if head:
                a[head] = kind
        return a
