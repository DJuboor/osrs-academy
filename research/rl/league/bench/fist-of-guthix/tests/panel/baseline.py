# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The fist-of-guthix baseline, held at 1000: the kernel's scripted plan (rs_rl.policies.fog_policy's) without its
draws or its shelter.

Run on; prays against the opponent's weapon style. Hunted: takes and wields a stone, walks to the Fist and gathers
there, out of the houses (a house stops the gathering); a bandage under 40%. Hunter: a bandage under 40%; attacks with
a style the opponent is not protecting (ice barrage on one not frozen, then range, melee with the set's weapon, blood
barrage), a style held a few swings before it changes, and with the opponent out of sight walks to the Fist, where the
hunted gathers."""

STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}


HOLD = 6  # the ticks a style is held before it changes away from a prayer against it: two or three of its swings


class Bot:
    def __init__(self):
        self.held = 0

    def step(self, view):
        s, o, g, mask = view.self, view.opponent, view.game, view.mask
        a = {}
        if o.visible > 0.5:
            weapon = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
            prayer = (3, 2, 1)[weapon]
            if s[PROTECTS[prayer]] < 0.5 and mask["prayer"][prayer]:
                a["prayer"] = prayer
        hp = s.hitpoints
        if g.hunted > 0.5:
            if hp < 0.4 and mask["fog"][5]:
                a["fog"] = 5
            elif g.in_house > 0.5 and mask["fog"][3]:
                a["fog"] = 3
            elif s.stone_worn > 0.5:
                if g.fist_distance > 2 / 48 and mask["move"][9]:
                    a["move"] = 9
            elif mask["fog"][2]:
                a["fog"] = 2
            elif mask["fog"][1]:
                a["fog"] = 1
            elif mask["move"][11]:
                a["move"] = 11
        else:
            if hp < 0.4 and mask["fog"][5]:
                a["fog"] = 5
            open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
            fits = [(att, head, kind) for att, head, kind in open_
                    if not o[PROTECTS[att]] and not (head == "mage" and kind == 1 and o.frozen > 0)]
            worn = next((att for att, col in ((1, "weapon_magic"), (2, "weapon_ranged"), (3, "weapon_melee")) if s[col] > 0.5), None)
            held = next((x for x in fits + open_ if x[0] == worn), None)
            self.held += 1
            if o.visible > 0.5 and (fits or open_):
                pick = held if held and (self.held < HOLD or not o[PROTECTS[worn]]) else (fits or open_)[0]
                if pick[0] != worn:
                    self.held = 0
                att, head, kind = pick
                a["attack"] = att
                if head:
                    a[head] = kind
            elif o.visible < 0.5 and mask["move"][9]:
                a["move"] = 9
        if "fog" not in a and mask["fog"][7]:
            a["fog"] = 7
        return a
