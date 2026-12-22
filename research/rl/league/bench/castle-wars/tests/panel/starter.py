# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for castle-wars: copy it to /app/bot.py and make it better. One Bot plays each seat of your team.

Its team: six mages (MAGE) and fourteen runners in rune (RUNNER) in every bracket, so it spends little of a larger one.
The text's fields are rs_rl.byok's; `academy team bot.py castle-wars` says what yours is worth and why one is refused. A Bot's
`self.seat` is its place in the list.

Each tick a seat takes the standard act whenever it opens (take the enemy's standard off its stand, capture it at its
own) and otherwise goes for the enemy's standard (home with it once it carries it). It never fights, eats, bandages,
defends its own standard or uses the game's tools. `academy describe castle-wars` lists every column of the view and
every option of the action.

A seat sees only the players its client would show; one process runs every seat of the team, so the seats may share
what they see as players on a call do: a team's twenty Bots are made one after another, so TEAMS[made // 20] is its
own (the starter keeps nothing in it yet)."""

MAGE = ("stats=50,1,1,53,1,1,94;sets=4675,1727,577,1011,3105;items=;food=385x15;combo=3144x3;"
        "pots=0,0,2,0,2,1;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=1;book=ancient;quests=")
RUNNER = ("stats=1,40,1,70,1,43,1;sets=1201,1127,1079,4131,1704;items=;food=385x19;combo=3144x4;"
          "pots=0,0,1,0,2,1;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=")
TEAMS = {}  # what each team's seats share: TEAMS[made // 20]


class Bot:
    made = 0

    def __init__(self):
        self.shared = TEAMS.setdefault(Bot.made // 20, {})  # this seat's team's shared state
        Bot.made += 1

    def team(self, gold, levels, seats):
        return [MAGE] * 6 + [RUNNER] * 14

    def step(self, view):
        mask = view.mask
        if mask["act"][1]:
            return {"act": 1}
        if mask["walk"][11]:
            return {"walk": 11}
        return {}
