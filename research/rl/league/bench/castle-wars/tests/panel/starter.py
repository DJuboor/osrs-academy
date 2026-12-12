# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for castle-wars: copy it to /app/bot.py and make it better. One Bot plays each seat of your team.

Each tick a seat takes the standard act whenever it opens (take the enemy's standard off its stand, capture it at its
own) and otherwise goes for the enemy's standard (home with it once it carries it). It never fights, eats, bandages,
defends its own standard or uses the game's tools. `academy describe castle-wars` lists every column of the view and
every option of the action."""


class Bot:
    def step(self, view):
        mask = view.mask
        if mask["act"][1]:
            return {"act": 1}
        if mask["walk"][11]:
            return {"walk": 11}
        return {}
