# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The fight-pit baseline, held at 1000: duel-kits' scripted fighter with a focus.

Its focus (the opponent of the view): the weakest of those attacking it, else the weakest in the round, held while it
stays in the round unless another attacks it and the focus does not; walks at its focus while it is over 7 tiles off;
prays against its focus's next swing, flicking against one that keeps to one style (guard); attacks with a style the
opponent is not protecting (ice barrage on one not frozen, then range, melee with the set's weapon, blood barrage; with
every open style prayed against, the first open one anyway); a special (godsword, claws, maul, dragon dagger, as
carried) once the opponent is under 55%; eats below two thirds and a karambwan below 45%; a brew below 40%, a restore or
prayer potion at low prayer, its boosts while they raise something.
It picks its style as its own swing comes due and keeps that gear on between swings."""

# (attack, its kind's head, kind): ice barrage, range, melee with the set's weapon, blood barrage
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}  # what the opponent prays against each attack


class Bot:
    def __init__(self):
        self.pick = None  # the style of its last swing (STYLES)
        self.shown = {}  # each other player's styles worn or swung (its focus's swings: the fight entry's)
        self.worn, self.kept = {}, {}  # each other player's weapon style and the ticks it has kept it

    def guard(self, view):
        """The protect prayer for its focus's next swing. A focus that has kept its weapon's style over 8 ticks swings
        that style, so the prayer flicks: the protection from that style on the tick its swing goes out (its attack
        timer at 0), the next protection between its swings. A fighter that switches swings a style this player's prayer
        leaves open, so the prayer holds until that swing is due and then turns to the first style (magic, ranged,
        melee) the focus has shown that the prayer on leaves open."""
        s, o, f, p = view.self, view.opponent, view.fight, view.pit
        mine = next((k for k in range(7) if p[f"foe{k}_focus"] > 0.5), None)
        style = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
        shown = self.shown.setdefault(mine, set())
        hits = (f.opp_melee_max_hit, f.opp_ranged_max_hit, f.opp_magic_max_hit)
        shown |= {style} | {i for i, h in enumerate(hits) if h > 0}
        self.kept[mine] = self.kept.get(mine, 0) + 1 if style == self.worn.get(mine) else 0
        self.worn[mine] = style
        if self.kept[mine] > 8:
            return (3, 2, 1)[style if round(o.ticks_to_next_attack * 8) == 0 else (style + 1) % 3]
        on = next((i for i, c in enumerate(("protect_melee", "protect_missiles", "protect_magic")) if s[c]), None)
        if o.ticks_to_next_attack * 8 <= 1:
            style = next((i for i in (2, 1, 0) if i in shown and i != on), style)
        elif on is not None:
            style = on
        return (3, 2, 1)[style]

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
        a["prayer"] = next((k for k in (self.guard(view), 1, 2, 3, 4) if mask["prayer"][k]), 0)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.65 and mask["food"][1]:
            a["food"] = 1
        if hp < 0.45 and mask["karambwan"][1]:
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
        if self.pick in open_ and s.ticks_to_next_attack * 8 > 1:  # its gear stays on between its swings
            fits = [self.pick]
        spec = next((k for k in (3, 2, 5, 4) if o.hitpoints < 0.55 and mask["attack"][3] and mask["melee"][k]), None)
        if spec is not None:
            a["attack"], a["melee"] = 3, spec
        elif fits or open_:
            att, head, kind = self.pick = (fits or open_)[0]
            a["attack"] = att
            if head:
                a[head] = kind
        return a
