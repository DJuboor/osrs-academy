# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for corp: copy it to /app/bot.py and make it better.

Its team: two spears and two crossbows (FIGHTER, RANGER; 3.6M and total level 1,478 in all) in every bracket, so it
spends little of a larger one. The text's fields are rs_rl.byok's; `academy team bot.py corp` says what yours is worth
and why one is refused.

One Bot plays each seat of the team. Each tick it keeps Protect from Magic and Piety up, eats a shark below 60% of its
hitpoints (a karambwan with it below 35%), drinks a prayer potion under 25 prayer, a brew below 35% with no food left,
else a super attack or super strength while it raises something, and attacks the Corporeal Beast: with the special
while the bar is full, else the main set. It never uses the familiar, never kills the dark energy core, and never saves
prayer while the boss respawns.
`academy describe corp` lists every column of the view and every option of the action."""


FIGHTER = ("stats=70,70,75,90,1,70,1;sets=11716,10828,10551,1079,1725,6568,7462,4131;items=;food=385x15;combo=3144x3;pots=1,1,4,0,2,1;"
           "boosts=26;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")
RANGER = ("stats=1,70,1,85,90,44,1;sets=9185,12934,10828,10499,1712,2503,2497,7462,6328;items=;food=385x17;combo=3144x3;pots=0,0,4,1,2,1;"
          "boosts=;eagle=1;mystic=0;smite=0;ammo=9242x200;runes=0;book=modern;quests=")


class Bot:
    def team(self, gold, levels, seats):
        return [FIGHTER, FIGHTER, RANGER, RANGER]

    def step(self, view):
        s, mask = view.self, view.mask
        act = {}
        if s.protect_magic < 0.5 and mask["prayer"][1]:
            act["prayer"] = 1
        if s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.6 and mask["food"][1]:
            act["food"] = 3 if hp < 0.35 and mask["food"][3] else 1
        wants = ((4, s.prayer * 99 < 25), (5, hp < 0.35 and not mask["food"][1]), (1, True), (2, True))
        act["potion"] = next((k for k, want in wants if want and mask["potion"][k]), 0)
        if mask["target"][1]:
            act["attack"], act["target"] = (2 if mask["attack"][2] else 1), 1
        return act
