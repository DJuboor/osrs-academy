# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for stealing-creation: copy it to /app/bot.py and make it better. One Bot plays each seat of your team.

Each tick a seat leaves the base through its force field, walks to the nearest deposit of the lowest class of clay its
skills work and gathers there (each clay scores as it is gathered); with a full pack it goes home through the field and
deposits the clay at its table; it eats below half its hitpoints. It never shapes clay at a kiln, fights or builds.
`academy describe stealing-creation` lists every column of the view and every option of the action.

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
        s, sc, mask = view.self, view.sc, view.mask
        if s.hitpoints < 0.5 and mask["act"][4]:
            return {"act": 4}
        if s.gathering > 0.5:
            return {}
        full = s.free <= 0
        if full != (s.in_base > 0.5):  # through the base's force field: out to gather, home with a full pack
            return {"act": 8} if mask["act"][8] else {"go": 17} if mask["go"][17] else {}
        if full:  # deposit the clay at the base's table
            return {"act": 9} if mask["act"][9] else {"go": 16} if mask["go"][16] else {}
        if s.at_deposit > 0.5 and mask["act"][1]:
            return {"act": 1}
        c = next((c for c in range(1, 6) if sc[f"class{c}_present"] > 0.5 and mask["go"][9 + c]), None)
        return {"go": 9 + c} if c else {}
