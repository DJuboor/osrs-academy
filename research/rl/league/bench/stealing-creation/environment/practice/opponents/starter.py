# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for stealing-creation: copy it to /app/bot.py and make it better. One Bot plays each seat of your team.

Each tick a seat leaves the base through its force field, walks to the nearest deposit of the lowest class of clay its
skills work and gathers there (each clay scores as it is gathered). It never deposits its clay, shapes it at a kiln,
eats, fights or builds. `academy describe stealing-creation` lists every column of the view and every option of the
action."""


class Bot:
    def step(self, view):
        s, sc, mask = view.self, view.sc, view.mask
        if s.gathering > 0.5:
            return {}
        if s.in_base > 0.5:  # out through the base's force field
            return {"act": 8} if mask["act"][8] else {"go": 17} if mask["go"][17] else {}
        if s.at_deposit > 0.5 and mask["act"][1]:
            return {"act": 1}
        c = next((c for c in range(1, 6) if sc[f"class{c}_present"] > 0.5 and mask["go"][9 + c]), None)
        return {"go": 9 + c} if c else {}
