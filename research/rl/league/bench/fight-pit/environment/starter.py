# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for fight-pit: copy it to /app/bot.py and make it better.

It holds back, then engages: while more than one other player is left in the round and none attacks it, it keeps away
from the nearest one (its focus), letting the others wear each other down. Once it is attacked, or only one other is
left, it fights: a player attacking it (else the first left) as its focus, walking at the focus while it is over 7 tiles
off, and attacking it with the first style the kit opens: melee with the set's weapon, then range, then ice barrage.
Each tick it eats below half its hitpoints and prays against the weapon of a player attacking it (else its focus's). It
never drinks, specials or switches its own style. `academy describe fight-pit` lists every column of the view and every
option of the action."""


class Bot:
    def step(self, view):
        s, mask, p = view.self, view.mask, view.pit
        foes = [k for k in range(7)
                if p[f"foe{k}_present"] > 0.5 and p[f"foe{k}_in_round"] > 0.5 and p[f"foe{k}_dying"] < 0.5]
        on_me = [k for k in foes if p[f"foe{k}_attacking_me"] > 0.5]
        mine = next((k for k in foes if p[f"foe{k}_focus"] > 0.5), None)
        threat = (on_me or [mine])[0]  # a player attacking it, else its focus
        pray = 3  # Protect from Melee, else from the threat's weapon (2 Missiles, 1 Magic)
        if threat is not None:
            weapon = max(("melee", "ranged", "magic"), key=lambda w: p[f"foe{threat}_weapon_{w}"])
            pray = {"melee": 3, "ranged": 2, "magic": 1}[weapon]
        act = {"prayer": pray if mask["prayer"][pray] else next(iter(view.open("prayer")[1:]), 0)}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if not on_me and len(foes) > 1:  # hold back: keep away from the nearest
            near = min(foes, key=lambda k: p[f"foe{k}_distance"])
            if mine != near and mask["target"][near + 1]:
                act["target"] = near + 1
            elif p[f"foe{near}_distance"] * 26 < 8 and mask["walk"][11]:
                act["walk"] = 11
            return act
        want = (on_me or foes or [None])[0]
        if want is not None and mine != want and mask["target"][want + 1]:
            act["target"] = want + 1
        if mine is not None and p[f"foe{mine}_distance"] * 26 > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
