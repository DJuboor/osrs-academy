# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The fight-pit baseline. Protect against incoming hits, switch on the swing, and separate after a freeze.
Combines food with a fast second eat under burst pressure and restores after brewing."""

# (attack, its kind's head, kind): ice barrage, range, melee with the set's weapon, blood barrage
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}  # what the opponent prays against each attack


class Bot:
    def __init__(self):
        self.pick = None
        self.brewed = False
        self.next_boost = self.next_escape = 0

    def guard(self, view):
        """Protect against the hit about to land, then the opponent's visible weapon."""
        s, o = view.self, view.opponent
        if 0 < s.incoming_ticks * 8 <= 1:
            for style, prayer in (("magic", 1), ("ranged", 2), ("melee", 3)):
                if s["incoming_" + style] > 0.5:
                    return prayer
        if o.weapon_melee and o.distance * 10 <= 2:
            return 3
        if o.weapon_ranged:
            return 2
        if o.weapon_magic:
            return 1
        return 3 if o.distance * 10 <= 2 else 1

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
        distance = o.distance * 10
        close = distance <= 1.5
        ready = s.ticks_to_next_attack * 8 <= 1
        threat = (close and o.weapon_melee and o.ticks_to_next_attack * 8 <= 1) or 0 < s.incoming_ticks * 8 <= 1
        threat = threat or len(on_me) >= 2
        if hp < (0.68 if threat else 0.51) and mask["food"][1]:
            a["food"] = 1
        if hp < (0.49 if threat else 0.34) and mask["karambwan"][1]:
            a["karambwan"] = 1
        low = s.prayer * 99 < 15
        if hp < (0.41 if threat else 0.30) and mask["potion"][1]:
            self.brewed = True
            a["potion"] = 1
        elif (self.brewed or low) and mask["potion"][2]:
            self.brewed = False
            a["potion"] = 2
        elif low and mask["potion"][6]:
            a["potion"] = 6
        elif view.tick >= self.next_boost and distance <= 8:
            # Don't spend all the boosts at the opening, or range pots on a melee-only loadout.
            options = (4, 3, 5) if close or not mask["attack"][2] else (5, 4, 3)
            for k in options:
                if mask["potion"][k] and mask["attack"][2 if k == 5 else 3]:
                    a["potion"] = k
                    self.next_boost = view.tick + 12
                    break
        if a.get("target"):
            return a  # don't spend a special using the previous focus's distance and prayer
        if distance > 7 and mask["walk"][9]:
            a["walk"] = 9
            return a
        if (not ready and close and (o.frozen_ticks > 0 or hp < 0.45 and o.weapon_melee)
                and view.tick >= self.next_escape and mask["walk"][11] and (s.weapon_ranged or s.weapon_magic)):
            self.next_escape = view.tick + 6
            a["walk"] = 11
            return a
        open_ = [x for x in STYLES if mask["attack"][x[0]] and (x[1] is None or mask[x[1]][x[2]])]
        # Avoid showing a special weapon during cooldown or chasing a distant target into a freeze.
        spec = next((k for k in (6, 3, 2, 5, 4, *range(7, len(mask["melee"])))
                     if k < len(mask["melee"]) and mask["melee"][k]), None)
        if ready and distance <= 2 and mask["attack"][3] and spec and (not o.protect_melee or o.hitpoints < 0.28):
            a["attack"], a["melee"] = 3, spec
            return a
        if not open_:
            return a
        def priority(x):
            att, head, kind = x
            if att == 3 and not close:
                return 5
            if o[PROTECTS[att]]:
                return 4
            if att == 3:
                return 0
            if head == "mage":
                if kind == 1:
                    return 0 if not o.frozen_ticks else 3
                return 0 if hp < 0.72 else 2
            return 1
        if ready or self.pick not in open_:
            self.pick = min(open_, key=priority)
        att, head, kind = self.pick
        a["attack"] = att
        if head:
            a[head] = kind
        return a
