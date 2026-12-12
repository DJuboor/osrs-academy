# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for stealing-creation: every seat goes out through its base's force field, gathers the lowest class
of clay its skills work at the nearest deposit holding it and deposits the clay at its table when its pack is full; it
never eats or fights."""


class Bot:
    def step(self, view):
        s, sc, mask = view.self, view.sc, view.mask
        if s.in_game < 0.5 or s.dying > 0.5 or s.gathering > 0.5:
            return {}
        home = s.free <= 0
        if home != (s.in_base > 0.5):  # through the base's force field
            return {"act": 8} if mask["act"][8] else {"go": 17} if mask["go"][17] else {}
        if home:
            return {"act": 9} if mask["act"][9] else {"go": 16} if mask["go"][16] else {}
        if s.at_deposit > 0.5 and mask["act"][1]:
            return {"act": 1}
        c = next((c for c in range(1, 6) if sc[f"class{c}_present"] > 0.5 and mask["go"][9 + c]), None)
        return {"go": 9 + c} if c else {}
