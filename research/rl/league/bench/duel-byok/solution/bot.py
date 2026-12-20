# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The duel-byok baseline, held at 1000: the scripted fighter of rs_rl.policies.MacroBaseline on the bot view, in the
bracket's anchor kit (it brings no team of its own: teams.json holds the anchors).

Pray against the expected attack, use a ready special on a short approach, prefer open melee
up close and step away from a frozen opponent between swings. Eat and restore while fighting."""

# (attack, its kind's head, kind): ice barrage, range, melee with the set's weapon, blood barrage
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}  # what the opponent prays against each attack


class Bot:
    def __init__(self):
        self.pick = None  # the style of its last swing (STYLES)
        self.shown = set()  # the styles the opponent has worn or swung: 0 melee, 1 ranged, 2 magic

    def guard(self, view):
        """The protect prayer for the opponent's next swing. It swings a style this player's prayer leaves open, so the
        prayer holds until that swing is due and then turns to the first style (magic, ranged, melee) the opponent has
        shown that the prayer on leaves open."""
        s, o, f = view.self, view.opponent, view.fight
        style = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
        hits = (f.opp_melee_max_hit, f.opp_ranged_max_hit, f.opp_magic_max_hit)
        self.shown |= {style} | {i for i, h in enumerate(hits) if h > 0}
        on = next((i for i, c in enumerate(("protect_melee", "protect_missiles", "protect_magic")) if s[c]), None)
        if o.ticks_to_next_attack * 8 <= 1:
            style = next((i for i in (2, 1, 0) if i in self.shown and i != on), style)
        elif on is not None:
            style = on
        return (3, 2, 1)[style]

    def step(self, view):
        s, o, mask = view.self, view.opponent, view.mask
        a = {}
        a["prayer"] = next((k for k in (self.guard(view), 1, 2, 3, 4) if mask["prayer"][k]), 0)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.5 and mask["food"][1]:
            a["food"] = 1
        if hp < 0.34 and mask["karambwan"][1]:
            a["karambwan"] = 1
        low_prayer = s.prayer * 99 < 15
        a["potion"] = next((k for k, want in ((2, low_prayer), (6, low_prayer), (1, hp < 0.4), (3, True), (4, True), (5, True))
                            if want and mask["potion"][k]), 0)
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        fits = [(att, head, kind) for att, head, kind in open_
                if not o[PROTECTS[att]] and not (head == "mage" and kind == 1 and o.frozen_ticks > 0)]
        if self.pick in open_ and s.ticks_to_next_attack * 8 > 1:  # its gear stays on between its swings
            fits = [self.pick]
        close = o.distance * 10 <= 1.5
        ready = s.ticks_to_next_attack * 8 <= 1
        # A special can initiate the short approach. Never run across the arena with a spec weapon out.
        spec = next((k for k in (6, 3, 2, 5, 4, *range(7, len(mask["melee"])))
                     if k < len(mask["melee"]) and o.distance * 10 <= 2
                     and (not o.protect_melee or o.hitpoints < 0.65 or close and s.ticks_to_next_attack == 0) and mask["attack"][3] and mask["melee"][k]), None)
        if close and ready:
            fits.sort(key=lambda x: (x[0] == 2, x[0] != 3))
        if close and o.frozen_ticks > 0 and not ready and mask["move"][3]:
            away = next((k for k in (3, 2, 4, 1) if mask["farcast"][k]), None)
            if away:
                a["move"], a["farcast"] = 3, away
        if spec is not None:
            a["attack"], a["melee"] = 3, spec
        elif fits or open_:
            att, head, kind = self.pick = (fits or open_)[0]
            a["attack"] = att
            if head:
                a[head] = kind
        return a
