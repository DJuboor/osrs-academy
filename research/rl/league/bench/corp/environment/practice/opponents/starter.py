# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for corp: copy it to /app/bot.py and make it better.

Its team: four crossbows (RANGER; 1.4M and total level 1,168 in all) in every bracket, so it spends little of a larger
one. The text's fields are rs_rl.byok's; `academy team bot.py corp` says what yours is worth
and why one is refused.

One Bot plays each seat of the team. Each tick it keeps Protect from Magic and Eagle Eye up, eats a shark below 60% of its
hitpoints (a karambwan with it below 35%), drinks a prayer potion under 25 prayer, a brew below 35% with no food left,
else a ranging potion while it raises something, and attacks the Corporeal Beast: with the special
while the bar is full, else the main set. It never uses the familiar, never kills the dark energy core, and never saves
prayer while the boss respawns.
`academy describe corp` lists every column of the view and every option of the action."""


RANGER = ("stats=1,70,1,85,90,44,1;sets=9185,12934,10828,10499,1712,2503,2497,7462,6328;items=;food=385x17;combo=3144x3;pots=0,0,4,1,2,1;"
          "boosts=;eagle=1;mystic=0;smite=0;ammo=9242x200;runes=0;book=modern;quests=")


class Bot:
    def team(self, gold, levels, seats):
        return [RANGER] * 4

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
