# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for clan-wars at SIDE a side: copy it to /app/bot.py and make it better. One Bot plays each seat of your clan.

Each seat fights its focus (the war gives it the nearest enemy in view when its own falls or leaves its view): with no
enemy in view it walks to the field's middle and on toward the side the enemy started on (the clans start farther apart
than a client draws, so an enemy that waits is found only by walking to it); it walks at the focus while it is over 7
tiles off and attacks it with the first style the kit opens (melee with the set's weapon, then range, then ice barrage;
ice barrage first where another enemy stands beside the focus), eating below half its hitpoints. It prays against the weapon most of the enemies attacking it hold, with none attacking
it the one its focus holds. It never chooses its focus, switches style, drinks or specials, and the clan works together
in nothing. `academy describe clan-wars-SIDE` lists every column of the view and every option of the action.

A seat sees only the players its client would show; one process runs every seat of the clan, so the seats may share what
they see as players on a call do: a clan's Bots are made one after another, so CLANS[made // SIDE] is its own (the
starter keeps nothing in it yet)."""

SIDE = 20  # the seats of a clan
FOES = 20  # the entry's enemy slots: every enemy of the largest war, those in view filling them
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # walk 1-8: two tiles N, NE, E, ...
CLANS = {}  # what each clan's seats share: CLANS[made // SIDE]


class Bot:
    made = 0

    def __init__(self):
        self.clan = CLANS.setdefault(Bot.made // SIDE, {})  # this seat's clan's shared state
        Bot.made += 1
        self.start = None  # its first tile on the field, from the field's middle

    def step(self, view):
        s, o, mask, c = view.self, view.opponent, view.mask, view.clanwars
        act = {}
        x, y = c.x * 32, c.y * 32  # its tile from the field's middle
        if self.start is None and max(abs(x), abs(y)) <= 24:  # on the field (the countdown holds it off it)
            self.start = (x, y)
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        on_me = [k for k in range(FOES) if c[f"foe{k}_present"] > 0.5 and c[f"foe{k}_attacking_me"] > 0.5]
        hold = [sum(c[f"foe{k}_{w}"] for k in on_me) if on_me else o[w] for w in ("weapon_magic", "weapon_ranged", "weapon_melee")]
        pray = 1 + hold.index(max(hold))  # 1 Protect from Magic, 2 Missiles, 3 Melee
        if max(hold) > 0 and mask["prayer"][pray]:
            act["prayer"] = pray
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
        styles = ((3, "melee", 1), (2, None, 0), (1, "mage", 1))
        if mine is not None and sum(c[f"foe{k}_present"] > 0.5 and max(abs(c[f"foe{k}_dx"] - c[f"foe{mine}_dx"]), abs(c[f"foe{k}_dy"] - c[f"foe{mine}_dy"])) * 32 < 1.5
                                    for k in range(FOES)) >= 2:  # another enemy beside its focus: a barrage's 3x3 reaches both
            styles = ((1, "mage", 1), (3, "melee", 1), (2, None, 0))
        for attack, head, kind in styles:
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act
