# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for graardor: copy it to /app/bot.py and make it better.

Its team: one modest fighter (TEAM: a dragon scimitar and defender, the dagger's special, a bunyip; total level 380, under
1M) in every bracket, so it spends little of a larger one. The text's fields are rs_rl.byok's; `academy team bot.py graardor`
says what yours is worth and why one is refused.

Each tick it keeps Protect from Melee up, eats a shark below half its hitpoints and attacks General Graardor with the
main set. It never uses the special, Piety, potions or the familiar, and never saves prayer while the boss respawns.
`academy describe graardor` lists every column of the view and every option of the action."""


TEAM = ("stats=60,60,66,81,1,43,1;sets=4587,14670,10828,10551,1079,1725,6568,7462,4131/1215;items=;food=385x16;combo=3144x3;pots=1,1,3,0,1,1;"
        "boosts=14;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=;familiar=bunyip")


class Bot:
    def team(self, gold, levels, seats):
        return [TEAM]

    def step(self, view):
        s, mask = view.self, view.mask
        act = {}
        if s.protect_melee < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if mask["target"][1]:
            act["attack"], act["target"] = 1, 1
        return act
