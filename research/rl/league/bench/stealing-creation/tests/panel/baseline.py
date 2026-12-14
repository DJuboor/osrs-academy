# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The stealing-creation baseline, held at 1000: every seat a gatherer that fights back.

Each seat eats below half its hitpoints; turns on an enemy attacking it (its focus, attacked) while it carries no clay
to save; with a full pack of clay shapes it at the nearest kiln into weapons or armour (each deposits for twice its
clay's worth) while the clock allows; with a full pack, or clay carried and the clock nearly out, goes home through the
base's force field and deposits all it carries but its kit at its table; else goes out through the field and gathers the
lowest class of clay its skills work at the nearest deposit holding it, and lets a gathering run on."""


# the make head's kinds that deposit for twice their clay's worth, one a clay: weapons and armour
SHAPES = (1, 2, 3, 4, 6, 9, 10, 11, 12, 13, 14, 15, 16, 17)
SLOTS = 39  # the players entry's slots: those in view, the other team's first


class Bot:
    def step(self, view):
        s, sc, pl, mask = view.self, view.sc, view.players, view.mask
        a = {}
        if s.in_game < 0.5 or s.dying > 0.5:
            return a
        clay = sum(s[f"clay{c}"] for c in range(1, 6))
        if s.hitpoints < 0.5 and mask["act"][4]:
            a["act"] = 4
            return a
        foe = next((k for k in range(SLOTS) if pl[f"p{k}_present"] > 0.5 and pl[f"p{k}_enemy"] > 0.5
                    and pl[f"p{k}_attacking_me"] > 0.5 and pl[f"p{k}_dying"] < 0.5), None)
        if foe is not None and clay == 0:
            if pl[f"p{foe}_focus"] < 0.5 and mask["target"][foe + 1]:
                a["target"] = foe + 1
            elif mask["fight"][1]:
                a["fight"] = 1
            return a
        if s.free <= 0 and clay > 0 and s.time_left >= 0.08 and s.in_base < 0.5:  # shape the clay at a kiln first
            if s.at_kiln > 0.5:
                k = next((k for k in SHAPES if mask["make"][k]), 0)
                if k:
                    a["make"] = k
                    return a
            elif mask["go"][15]:
                a["go"] = 15
                return a
        home = s.free <= 0 or (clay > 0 and s.time_left < 0.05)
        if home != (s.in_base > 0.5):  # the base's force field between it and where it goes: walk to it, pass it
            if mask["act"][8]:
                a["act"] = 8
            elif mask["go"][17]:
                a["go"] = 17
            return a
        if home:
            if mask["act"][2]:
                a["act"] = 2
            elif mask["act"][9]:
                a["act"] = 9
            elif mask["go"][16]:
                a["go"] = 16
            return a
        if s.gathering > 0.5:
            return a
        if s.at_deposit > 0.5 and mask["act"][1]:
            a["act"] = 1
            return a
        low = next((c for c in range(1, 6) if sc[f"class{c}_present"] > 0.5 and mask["go"][9 + c]), None)
        if low:
            a["go"] = 9 + low
        return a
