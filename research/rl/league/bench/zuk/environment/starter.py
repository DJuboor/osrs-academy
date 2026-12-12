# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for zuk: copy it to /app/bot.py and make it better.

Each tick it walks north toward the glyph until it stands in the glyph's cover, then keeps Protect from Magic up, drinks
a Saradomin brew below half its hitpoints and shoots TzKal-Zuk. It never follows the glyph as it moves, never reads the
blast's timer, never touches the healers or Jad. `academy describe zuk` lists every column of the view and every option
of the action."""


class Bot:
    def step(self, view):
        s, n, z, mask = view.self, view.npcs, view.zuk, view.mask
        act = {}
        if z.glyph_present > 0.5 and z.covered < 0.5 and z.glyph_dy * 16 > 3 and mask["move"][1]:
            act["move"] = 1
        if s.protect_magic < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 and mask["consume"][1]:
            act["consume"] = 1
        zuk = next((k for k in range(1, 11) if n[f"npc{k}_present"] > 0.5 and n[f"npc{k}_zuk"] > 0.5), 0)
        if "move" not in act and zuk and mask["attack"][zuk]:
            act["attack"] = zuk
        return act
