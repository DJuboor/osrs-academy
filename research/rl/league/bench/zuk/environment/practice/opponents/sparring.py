# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for zuk: walks into the glyph's cover and follows it as it moves (the cover's middle, where the
glyph stands now), prays against magic, drinks a brew below half and a restore at low prayer, and shoots Zuk only."""

WAYS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4, (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}


def sign(x):
    return (x > 0) - (x < 0)


class Bot:
    def step(self, view):
        s, n, z, mask = view.self, view.npcs, view.zuk, view.mask
        act = {}
        if z.glyph_present > 0.5 and z.covered < 0.5:
            x, y = z.glyph_dx * 16 + 1, z.glyph_dy * 16 - 3
            way = WAYS.get((sign(round(x)), sign(round(y))))
            head = "move" if max(abs(x), abs(y)) >= 2 else "tile"
            if way and mask[head][way]:
                act[head] = way
        if s.protect_magic < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 and mask["consume"][1]:
            act["consume"] = 1
        elif s.prayer < 0.3 and mask["consume"][2]:
            act["consume"] = 2
        zuk = next((k for k in range(1, 11) if n[f"npc{k}_present"] > 0.5 and n[f"npc{k}_zuk"] > 0.5), 0)
        if "move" not in act and "tile" not in act and zuk and mask["attack"][zuk]:
            act["attack"] = zuk
        return act
