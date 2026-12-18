# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for rise-of-the-six: copy it to /app/bot.py and make it better.

Its team: two scimitars and two crossbows (FIGHTER, RANGER; 1.9M and total level 1,338 in all) in every bracket, so it
spends little of a larger one. The text's fields are rs_rl.byok's; `academy team bot.py rise-of-the-six` says what yours is worth
and why one is refused.

One Bot plays each seat of the team. Each tick it keeps Protect from Melee up (four of the six fight in melee), eats a
shark below half its hitpoints, drinks a prayer potion under 25 prayer, steps off a tile a mark is about to land on, and
attacks the weakest brother it may that is not shielded (Dharok soaking, Ahrim in flight) with the main set, crossing
the rift by the portal when none on its side is left. It never answers a bind, a pin or a spear, and never uses the
special.
`academy describe rise-of-the-six` lists every column of the view and every option of the action."""

SLOTS = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")
FIGHTER = ("stats=70,70,75,90,1,70,1;sets=4587,10828,10551,1079,1725,6568,7462,4131;items=;food=385x15;combo=3144x3;pots=1,1,4,0,2,1;"
           "boosts=26;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")
RANGER = ("stats=1,70,1,85,90,44,1;sets=9185,12934,10828,10499,1712,2503,2497,7462,6328;items=;food=385x17;combo=3144x3;pots=0,0,4,1,2,1;"
          "boosts=;eagle=1;mystic=0;smite=0;ammo=9242x200;runes=0;book=modern;quests=")


class Bot:
    def team(self, gold, levels, seats):
        return [FIGHTER, FIGHTER, RANGER, RANGER]

    def step(self, view):
        s, n, mask = view.self, view.npcs, view.mask
        act = {}
        if s.protect_melee < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        if view.hazard.here_lands > 0.7 and mask["move"][1]:
            act["move"] = 1
            return act
        open_ = [t for t in view.open("target") if t]
        if open_:
            fit = [t for t in open_ if n[f"{SLOTS[t - 1]}_shielded"] < 0.5] or open_
            act["attack"], act["target"] = 1, min(fit, key=lambda t: n[f"{SLOTS[t - 1]}_hitpoints"])
        elif mask["move"][4]:
            act["move"] = 4
        return act
