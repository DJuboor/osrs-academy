# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for kalphite-king: copy it to /app/bot.py and make it better.

Its team: two scimitars and two crossbows (FIGHTER, RANGER; 1.9M and total level 1,338 in all) in every bracket, so it
spends little of a larger one. The text's fields are rs_rl.byok's; `academy team bot.py kalphite-king` says what yours is worth
and why one is refused.

One Bot plays each seat of the team. Each tick it keeps up the protection prayer for the King's stance and Piety, steps
off any tile one of his marks covers (an orb, a dig, a charge) to the nearest clear one, eats a shark below half its
hitpoints, drinks a prayer potion under 25 prayer and otherwise attacks the Kalphite King with the main set. It never
answers the green goo, never turns to the marauders, never uses the special or other potions, and steps off a mark as
soon as it appears, though a move breaks the attack off.
`academy describe kalphite-king` lists every column of the view and every option of the action."""

PRAY = (("boss_magic", 1, "protect_magic"), ("boss_ranged", 2, "protect_missiles"), ("boss_melee", 3, "protect_melee"))
FIGHTER = ("stats=70,70,75,90,1,70,1;sets=4587,10828,10551,1079,1725,6568,7462,4131;items=;food=385x15;combo=3144x3;pots=1,1,4,0,2,1;"
           "boosts=26;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")
RANGER = ("stats=1,70,1,85,90,44,1;sets=9185,12934,10828,10499,1712,2503,2497,7462,6328;items=;food=385x17;combo=3144x3;pots=0,0,4,1,2,1;"
          "boosts=;eagle=1;mystic=0;smite=0;ammo=9242x200;runes=0;book=modern;quests=")


class Bot:
    def team(self, gold, levels, seats):
        return [FIGHTER, FIGHTER, RANGER, RANGER]

    def step(self, view):
        s, g, h, mask = view.self, view.general, view.hazard, view.mask
        act = {}
        pray, col = next(((p, c) for st, p, c in PRAY if g[st] > 0.5), (3, "protect_melee"))
        if s[col] < 0.5 and mask["prayer"][pray]:
            act["prayer"] = pray
        if s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if s.prayer * 99 < 25 and mask["potion"][4]:
            act["potion"] = 4
        if h.here_lands > 0 and mask["move"][1]:
            act["move"] = 1
        elif mask["target"][1]:
            act["attack"], act["target"] = 1, 1
        return act
