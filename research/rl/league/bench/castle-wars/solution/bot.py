# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The castle-wars baseline, held at 1000: a team that takes the enemy's standard, brings it home, wins its own back
and guards its stand.

The Bots of a team take their roles in the order they are made: every fourth one made guards its own stand, the
others go for the enemy's. Every seat takes the standard act whenever it opens (take the enemy's, capture at its own
stand, pick one up), eats below half its hitpoints and takes four bandages in the respawn room when it carries none;
beside the enemy's standard with too full a pack to take it (the standard takes the slots of the weapon and shield it
holds), uses a bandage, eats or drinks (the potion with the fewest doses) to free one.

The enemy's standard goes home to its stand, and waits there for its own to come back. Its own standard, taken or
dropped, is the guards' and, once the enemy's is off its stand too, everyone's but that carrier's: each goes to it,
fights its carrier and picks it up where it lies, and carried, drops it inside its own castle, which sends it home.
Otherwise a guard holds near its stand (a step off it, its own way, once there) and fights an enemy within six tiles on
its floor; an attacker goes for the enemy's standard (where it lies, or with its carrier), fighting an enemy within two
tiles on the way. A fight keeps the weapon it holds until a swing is due into a protect prayer against it, then takes a
style the focus is not protecting."""

STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}
SLOTS = 49  # the entry's player slots (p0 to p48), the players in view filling them
WORN = {1: "weapon_magic", 2: "weapon_ranged", 3: "weapon_melee"}


class Bot:
    made = 0

    def __init__(self):
        self.guards = Bot.made % 4 == 0
        self.way = Bot.made % 8 + 1  # a guard's step off the stand: its own of the eight ways
        self.stepped = False
        Bot.made += 1

    def attack(self, view, a):
        """A swing at the focus: the style it holds, unless a swing is due into a prayer against it."""
        s, o, mask = view.self, view.opponent, view.mask
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        if not open_:
            return False
        pick = next((x for x in open_ if s[WORN[x[0]]] > 0.5), None)
        if pick is None or (s.ticks_to_next_attack * 8 <= 1 and o[PROTECTS[pick[0]]] > 0.5):
            pick = next((x for x in open_ if not o[PROTECTS[x[0]]]), pick or open_[0])
        a["attack"] = pick[0]
        if pick[1]:
            a[pick[1]] = pick[2]
        return True

    def fight(self, view, a, want, reach):
        """Focus [want] (an entry slot) and swing at it within [reach] tiles; whether it swung."""
        cw, mask = view.castlewars, view.mask
        if want is None:
            return False
        if cw[f"p{want}_focus"] < 0.5:
            if mask["target"][want + 1]:
                a["target"] = want + 1
            return False
        return cw[f"p{want}_distance"] * 32 <= reach and self.attack(view, a)

    def step(self, view):
        s, cw, mask = view.self, view.castlewars, view.mask
        a = {}
        if mask["act"][1]:
            a["act"] = 1
        elif cw.respawn_room > 0.5 and cw.bandages < 0.05 and mask["act"][2]:
            a["act"] = 2
        elif cw.their_safe > 0.5 and cw.their_flag_dz == 0 and max(abs(cw.their_flag_dx), abs(cw.their_flag_dy)) * 32 < 2:
            # a full pack: the standard takes the hands' slots; a bandage, food or a potion's last dose frees one
            if mask["act"][2]:
                a["act"] = 2
            elif mask["food"][1]:
                a["food"] = 1
            else:
                drinks = [k for k in range(1, 7) if mask["potion"][k]]
                if drinks:
                    a["potion"] = min(drinks, key=lambda k: s[f"potion_{k}_doses"])
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            a["food"] = 1
        if cw.carrying_theirs > 0.5:  # home with it; the stand's capture waits for its own standard
            if mask["walk"][11]:
                a["walk"] = 11
            return a
        if cw.carrying_own > 0.5:  # its own castle sends it home
            if cw.in_own_castle > 0.5 and mask["act"][15]:
                a["act"] = 15
            elif mask["walk"][12]:
                a["walk"] = 12
            return a
        foes = [k for k in range(SLOTS) if cw[f"p{k}_present"] > 0.5 and cw[f"p{k}_teammate"] < 0.5 and cw[f"p{k}_dying"] < 0.5
                and cw[f"p{k}_distance"] < 1]  # on its floor
        nearest = min(foes, key=lambda k: cw[f"p{k}_distance"], default=None)
        if cw.own_safe < 0.5 and (self.guards or cw.their_safe < 0.5):  # its own standard: after it
            carrier = next((k for k in foes if cw[f"p{k}_carrying"] > 0.5), None)
            if self.fight(view, a, carrier, 10) or self.fight(view, a, nearest if nearest is not None and cw[f"p{nearest}_distance"] * 32 <= 2 else None, 2):
                return a
            if carrier is not None and cw[f"p{carrier}_focus"] > 0.5 and mask["walk"][9]:
                a["walk"] = 9
            elif mask["walk"][13]:
                a["walk"] = 13
            return a
        if self.guards:
            near = nearest if nearest is not None and cw[f"p{nearest}_distance"] * 32 <= 6 else None
            if self.fight(view, a, near, 6):
                return a
            if near is not None and cw[f"p{near}_focus"] > 0.5 and mask["walk"][9]:
                a["walk"] = 9
            elif cw.own_flag_dz != 0 or max(abs(cw.own_flag_dx), abs(cw.own_flag_dy)) * 32 > 3:
                self.stepped = False
                if mask["walk"][12]:
                    a["walk"] = 12
            elif not self.stepped and mask["walk"][self.way]:
                a["walk"], self.stepped = self.way, True
            return a
        if self.fight(view, a, nearest if nearest is not None and cw[f"p{nearest}_distance"] * 32 <= 2 else None, 2):
            return a
        if mask["walk"][11]:
            a["walk"] = 11
        return a
