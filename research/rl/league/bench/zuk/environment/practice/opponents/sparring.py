# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A practice opponent for zuk: through the waves it prays against magic and shoots the nearest monster; on Zuk's wave it
walks into the glyph's cover and follows it as it moves (the cover's middle, where the glyph stands now), prays against
magic and shoots Zuk only. A brew below half, a restore at low prayer."""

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
        up = [k for k in range(1, 11) if n[f"npc{k}_present"] > 0.5]
        zuk = next((k for k in up if n[f"npc{k}_zuk"] > 0.5), 0)
        target = zuk if z.present > 0.5 else min(up, key=lambda k: n[f"npc{k}_distance"], default=0)
        if "move" not in act and "tile" not in act and target and mask["attack"][target]:
            act["attack"] = target
        return act
