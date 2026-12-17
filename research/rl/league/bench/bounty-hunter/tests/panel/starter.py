# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for bounty-hunter: copy it to /app/bot.py and make it better.

Its team: one modest fighter (TEAM: scimitar, crossbow and dagger, total level 350, under 1M) in every bracket, so it spends
little of a larger one. The text's fields are rs_rl.byok's; `academy team bot.py bounty-hunter` says what yours is worth and
why one is refused.

Each tick it eats below half its hitpoints, keeps Protect from Melee up, walks at the opponent while it is over 7 tiles
off, and attacks with the first style the kit opens: melee with the set's weapon, then range, then ice barrage. It
never drinks, switches prayers, specials or turns Protect Item on.
`academy describe bounty-hunter` lists every column of the view and every option of the action."""


TEAM = ("stats=60,45,70,70,61,43,1;sets=4587,8850,3751,10551,1079,7462,4131,1725,6568/9185,2501/5698;items=;"
        "food=385x15;combo=3144x4;pots=1,1,1,0,2,1;boosts=14,15;eagle=0;"
        "mystic=0;smite=0;ammo=9243x60;runes=0;book=modern;quests=")


class Bot:
    def team(self, gold, levels, seats):
        return [TEAM]

    def step(self, view):
        s, mask = view.self, view.mask
        act = {"prayer": 3 if mask["prayer"][3] else next(iter(view.open("prayer")[1:]), 0)}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if view.bounty.opp_distance * 96 > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
