# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The wilderness baseline, held at 1000: duel-kits' scripted fighter that walks to its opponent.

Protect Item and run on; Teleblocks the opponent while it is not teleblocked (the standard book); walks at the opponent
while it is over 7 tiles off; prays against the swing it expects, flicking against one that keeps to one style (guard);
attacks with a style the opponent is not protecting (ice barrage on one not frozen, then range, melee with the set's
weapon, blood barrage; with every open style prayed against, the first open one anyway); a special (godsword, claws,
maul, dragon dagger, as carried) once the opponent is under 55%; eats below half and a karambwan below a third; a brew
below 40%, a restore or prayer potion at low prayer, its boosts while they raise something. Never teleports or logs out.
It picks its style as its own swing comes due and keeps that gear on between swings."""

# (attack, its kind's head, kind): ice barrage, range, melee with the set's weapon, blood barrage
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}  # what the opponent prays against each attack


class Bot:
    def __init__(self):
        self.pick = None  # the style of its last swing (STYLES)
        self.shown = set()  # the styles the opponent has worn or swung: 0 melee, 1 ranged, 2 magic
        self.worn, self.kept = None, 0  # the opponent's weapon style and the ticks it has kept it

    def guard(self, view):
        """The protect prayer for the opponent's next swing. An opponent that has kept its weapon's style over 8 ticks
        swings that style, so the prayer flicks: the protection from that style on the tick its swing goes out (its
        attack timer at 0), the next protection between its swings. One that switches swings a style this player's
        prayer leaves open, so the prayer holds until that swing is due and then turns to the first style (magic,
        ranged, melee) the opponent has shown that the prayer on leaves open."""
        s, o, f = view.self, view.opponent, view.fight
        style = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
        self.kept = self.kept + 1 if style == self.worn else 0
        self.worn = style
        hits = (f.opp_melee_max_hit, f.opp_ranged_max_hit, f.opp_magic_max_hit)
        self.shown |= {style} | {i for i, h in enumerate(hits) if h > 0}
        if self.kept > 8:
            return (3, 2, 1)[style if round(o.ticks_to_next_attack * 8) == 0 else (style + 1) % 3]
        on = next((i for i, c in enumerate(("protect_melee", "protect_missiles", "protect_magic")) if s[c]), None)
        if o.ticks_to_next_attack * 8 <= 1:
            style = next((i for i in (2, 1, 0) if i in self.shown and i != on), style)
        elif on is not None:
            style = on
        return (3, 2, 1)[style]

    def step(self, view):
        s, o, mask = view.self, view.opponent, view.mask
        a = {}
        w = view.wild
        if mask["wild"][4]:
            a["wild"] = 4
        elif mask["wild"][5]:
            a["wild"] = 5
        a["prayer"] = next((k for k in (self.guard(view), 1, 2, 3, 4) if mask["prayer"][k]), 0)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.5 and mask["food"][1]:
            a["food"] = 1
        if hp < 0.34 and mask["karambwan"][1]:
            a["karambwan"] = 1
        low_prayer = s.prayer * 99 < 15
        a["potion"] = next((k for k, want in ((2, low_prayer), (6, low_prayer), (1, hp < 0.4), (3, True), (4, True), (5, True))
                            if want and mask["potion"][k]), 0)
        if w.opp_distance * 96 > 7 and mask["walk"][9]:
            a["walk"] = 9
            return a
        if w.opp_teleblocked <= 0 and mask["wild"][3]:  # Teleblock takes the attack's place
            a["wild"] = 3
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
