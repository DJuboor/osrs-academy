# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for clan-wars: copy it to /app/bot.py and make it better. One Bot plays each seat of your clan.

Its team: eight mages who barrage (MAGE), four tanks (TANK) and eight bodies to stand among them (BODY) in every bracket, so
it spends little of a larger one.
The text's fields are rs_rl.byok's; `academy team bot.py clan-wars` says what yours is worth and why one is refused. A Bot's
`self.seat` is its place in the list.

Each seat fights its focus (the war gives it the nearest enemy in view when its own falls or leaves its view): with no
enemy in view it walks to the field's middle and on toward the side the enemy started on (the clans start farther apart
than a client draws, so an enemy that waits is found only by walking to it); it walks at the focus while it is over 7
tiles off and attacks it with the first style the kit opens (melee with the set's weapon, then range, then ice barrage),
eating below half its hitpoints. It never chooses its focus, prays, drinks or specials, and the clan works together in
nothing. `academy describe clan-wars` lists every column of the view and every option of the action.

A seat sees only the players its client would show; one process runs every seat of the clan, so the seats may share what
they see as players on a call do: a clan's twenty Bots are made one after another, so CLANS[made // 20] is its own (the
starter keeps nothing in it yet)."""

FOES = 20  # the entry's enemy slots: every enemy of a war of 20, those in view filling them
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # walk 1-8: two tiles N, NE, E, ...
MAGE = ("stats=50,1,1,53,1,1,94;sets=4675,2414,1727,577,1011,3105;items=;food=385x16;combo=3144x3;"
        "pots=0,0,2,0,2,1;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=1;book=ancient;quests=")
TANK = ("stats=60,45,60,70,1,43,1;sets=4587,8850,3751,10551,1079,7462,4131,1725,6568/5698;items=;food=385x18;combo=3144x3;"
        "pots=1,1,1,0,2,1;boosts=14,15;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")
BODY = ("stats=1,1,1,10,1,1,1;sets=;items=;food=385x28;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=0;mystic=0;smite=0;"
        "ammo=0x0;runes=0;book=modern;quests=")
CLANS = {}  # what each clan's seats share: CLANS[made // 20]


class Bot:
    made = 0

    def __init__(self):
        self.clan = CLANS.setdefault(Bot.made // 20, {})  # this seat's clan's shared state
        Bot.made += 1
        self.start = None  # its first tile on the field, from the field's middle

    def team(self, gold, levels, seats):
        return [MAGE] * 8 + [TANK] * 4 + [BODY] * 8

    def step(self, view):
        s, mask, c = view.self, view.mask, view.clanwars
        act = {}
        x, y = c.x * 32, c.y * 32  # its tile from the field's middle
        if self.start is None and max(abs(x), abs(y)) <= 24:  # on the field (the countdown holds it off it)
            self.start = (x, y)
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if c.foe0_present < 0.5:
            if self.start is None or x * self.start[0] + y * self.start[1] > 4:  # still on its own side of the middle
                walk = 10
            else:  # past the middle: a step toward the enemy's side
                walk = 1 + max(range(8), key=lambda i: -DIRS[i][0] * self.start[0] - DIRS[i][1] * self.start[1])
            if mask["walk"][walk]:
                act["walk"] = walk
            return act
        mine = next((k for k in range(FOES) if c[f"foe{k}_present"] > 0.5 and c[f"foe{k}_focus"] > 0.5), None)
        if mine is not None and c[f"foe{mine}_distance"] * 32 > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
