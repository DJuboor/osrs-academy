# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for jad: copy it to /app/bot.py and make it better.

Each tick it keeps Protect from Missiles up, drinks a Saradomin brew below half its hitpoints and attacks TzTok-Jad. It
never reads his swing (view.telegraph), never touches his healers and never moves. `academy-league describe jad` lists
every column of the view and every option of the action."""


class Bot:
    def step(self, view):
        s, n, mask = view.self, view.npcs, view.mask
        act = {}
        if s.protect_missiles < 0.5 and mask["prayer"][2]:
            act["prayer"] = 2
        if s.hitpoints < 0.5 and mask["consume"][2]:
            act["consume"] = 2
        jad = next((k for k in range(1, 9) if n[f"npc{k}_present"] > 0.5 and n[f"npc{k}_jad"] > 0.5), 0)
        if jad and mask["attack"][jad]:
            act["attack"] = jad
        return act
