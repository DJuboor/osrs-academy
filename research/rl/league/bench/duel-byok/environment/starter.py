# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for duel-byok: copy it to /app/bot.py and make it better.

Its kit: in every budget the 1m bracket's anchor kit for its build (KITS), so it spends little of a larger budget.

Each tick it eats below half its hitpoints, keeps Protect from Melee up, and attacks with the first style the kit
opens: melee with the set's weapon, then range, then ice barrage. It never drinks, switches prayers, specials or moves.
`academy describe duel-byok` lists every column of the view and every option of the action."""


# Loadout texts (rs_rl.byok): stats (any: a kit fights at its build's), the gear sets (ids, a slash between sets), the
# items carried, food, karambwans, potions, prayers, the spellbook; `python -m rs_rl.byok anchors` prints every bracket's.
KITS = {
    "pure": "stats=99,1,99,99,99,52,99;sets=4675,2414,1727,1035,1033,1059,3105/4587,1725,6568/5698,1725,6568/9185,1731;"
            "items=;food=385x7;combo=3144x3;pots=1,1,2,1,2,1;boosts=14,15;eagle=0;mystic=0;smite=1;ammo=9243x100;runes=1;"
            "book=ancient;quests=",
    "zerker": "stats=99,45,99,99,99,52,99;sets=4587,1163,10551,1079,3105,7462,8850,1731,6568,2550;items=4153,5698;"
              "food=385x11;combo=3144x4;pots=1,1,2,0,2,1;boosts=14,15;eagle=0;mystic=0;smite=1;ammo=0x0;runes=0;"
              "book=lunar;quests=",
    "main": "stats=99,99,99,99,99,99,99;sets=4587,1163,1127,1079,4131,7462,8850,1731,6568,2550/9185,2501,2495;items=4153;"
            "food=385x9;combo=3144x4;pots=1,1,1,1,2,1;boosts=26;eagle=1;mystic=0;smite=1;ammo=9243x100;runes=0;"
            "book=lunar;quests=",
}


class Bot:
    def kit(self, build, budget):
        return KITS[build]

    def step(self, view):
        s, mask = view.self, view.mask
        act = {"prayer": 3 if mask["prayer"][3] else next(iter(view.open("prayer")[1:]), 0)}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
