# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The castle-wars baseline, held at 1000: every seat the go-and-take plan (after rs_rl.policies.castlewars_policy).

Each seat takes the standard act whenever it opens (take the enemy's, capture at its own stand, pick one up), eats below
half its hitpoints and takes four bandages in the respawn room when it carries none; beside the enemy's standard with
too full a pack to take it (the standard takes the slots of the weapon and shield it holds), uses a bandage, eats or
drinks (the potion with the fewest doses) to free one; it fights a focus within two tiles on its floor with a style the
focus is not protecting, and otherwise goes for the enemy's standard (and home with it)."""

STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}


class Bot:
    def step(self, view):
        s, cw, o, mask = view.self, view.castlewars, view.opponent, view.mask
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
        if any(cw[f"p{k}_focus"] > 0.5 and cw[f"p{k}_distance"] * 32 <= 2 for k in range(7)):
            open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
            pick = next((x for x in open_ if not o[PROTECTS[x[0]]]), open_[0] if open_ else None)
            if pick:
                a["attack"] = pick[0]
                if pick[1]:
                    a[pick[1]] = pick[2]
                return a
        if mask["walk"][11]:
            a["walk"] = 11
        return a
