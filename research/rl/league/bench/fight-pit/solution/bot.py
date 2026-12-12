# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The fight-pit baseline, held at 1000: duel-kits' scripted fighter with a focus.

Its focus (the opponent of the view): the weakest of those attacking it, else the weakest in the round, held while it
stays in the round unless another attacks it and the focus does not; walks at its focus while it is over 7 tiles off;
prays against the focus's weapon style; attacks with a style the opponent is not protecting (ice barrage on one not frozen, then range, melee with the
set's weapon, blood barrage; with every open style prayed against, the first open one anyway); a special (godsword,
claws, maul, dragon dagger, as carried) once the opponent is under 55%; eats below half and a karambwan below a third;
a brew below 40%, a restore or prayer potion at low prayer, its boosts while they raise something."""

# (attack, its kind's head, kind): ice barrage, range, melee with the set's weapon, blood barrage
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}  # what the opponent prays against each attack


class Bot:
    def step(self, view):
        s, o, mask = view.self, view.opponent, view.mask
        a = {}
        p = view.pit
        foes = [k for k in range(7) if p[f"foe{k}_present"] > 0.5 and p[f"foe{k}_in_round"] > 0.5 and p[f"foe{k}_dying"] < 0.5]
        mine = next((k for k in foes if p[f"foe{k}_focus"] > 0.5), None)
        on_me = [k for k in foes if p[f"foe{k}_attacking_me"] > 0.5]
        if (mine is None or (on_me and mine not in on_me)) and (on_me or foes):
            pick = min(on_me or foes, key=lambda k: p[f"foe{k}_hitpoints"])
            if mask["target"][pick + 1]:
                a["target"] = pick + 1
        weapon = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
        a["prayer"] = next((k for k in ((3, 2, 1)[weapon], 1, 2, 3, 4) if mask["prayer"][k]), 0)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.5 and mask["food"][1]:
            a["food"] = 1
        if hp < 0.34 and mask["karambwan"][1]:
            a["karambwan"] = 1
        low_prayer = s.prayer * 99 < 15
        a["potion"] = next((k for k, want in ((2, low_prayer), (6, low_prayer), (1, hp < 0.4), (3, True), (4, True), (5, True))
                            if want and mask["potion"][k]), 0)
        if mine is not None and p[f"foe{mine}_distance"] * 26 > 7 and mask["walk"][9]:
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
