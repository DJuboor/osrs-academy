# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for clan-wars: copy it to /app/bot.py and make it better. One Bot plays each seat of your clan.

Each seat fights its focus (the war gives it the nearest enemy in view when its own falls or leaves its view): with no
enemy in view it walks to the field's middle; it walks at the focus while it is over 7 tiles off and attacks it with
the first style the kit opens (melee with the set's weapon, then range, then ice barrage), eating below half its
hitpoints. It never chooses its focus, prays, drinks or specials, and the clan works
together in nothing. `academy describe clan-wars` lists every column of the view and every option of the action.

A seat sees only the players its client would show; one process runs every seat of the clan, so the seats may share
what they see as players on a call do: a clan's twenty Bots are made one after another, so CLANS[made // 20] is its
own (the starter keeps nothing in it yet)."""

FOES = 20  # the entry's enemy slots: every enemy of a war of 20, those in view filling them
CLANS = {}  # what each clan's seats share: CLANS[made // 20]


class Bot:
    made = 0

    def __init__(self):
        self.clan = CLANS.setdefault(Bot.made // 20, {})  # this seat's clan's shared state
        Bot.made += 1

    def step(self, view):
        s, mask, c = view.self, view.mask, view.clanwars
        act = {}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        if c.foe0_present < 0.5 and mask["walk"][10]:
            act["walk"] = 10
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
