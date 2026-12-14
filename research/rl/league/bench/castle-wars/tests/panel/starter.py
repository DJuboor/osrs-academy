# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for castle-wars: copy it to /app/bot.py and make it better. One Bot plays each seat of your team.

Each tick a seat takes the standard act whenever it opens (take the enemy's standard off its stand, capture it at its
own) and otherwise goes for the enemy's standard (home with it once it carries it). It never fights, eats, bandages,
defends its own standard or uses the game's tools. `academy describe castle-wars` lists every column of the view and
every option of the action.

A seat sees only the players its client would show; one process runs every seat of the team, so the seats may share
what they see as players on a call do: a team's twenty Bots are made one after another, so TEAMS[made // 20] is its
own (the starter keeps nothing in it yet)."""

TEAMS = {}  # what each team's seats share: TEAMS[made // 20]


class Bot:
    made = 0

    def __init__(self):
        self.team = TEAMS.setdefault(Bot.made // 20, {})  # this seat's team's shared state
        Bot.made += 1

    def step(self, view):
        mask = view.mask
        if mask["act"][1]:
            return {"act": 1}
        if mask["walk"][11]:
            return {"walk": 11}
        return {}
