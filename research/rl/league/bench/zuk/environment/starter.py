# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for zuk: copy it to /app/bot.py and make it better.

Each tick it keeps Protect from Magic up, drinks a Saradomin brew below half its hitpoints and shoots the nearest
monster of the wave; on Zuk's wave it walks north toward the glyph until it stands in the glyph's cover and shoots
TzKal-Zuk. It never changes its prayer for a wave's monsters, never follows the glyph as it moves, never reads the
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
        up = [k for k in range(1, 11) if n[f"npc{k}_present"] > 0.5]
        zuk = next((k for k in up if n[f"npc{k}_zuk"] > 0.5), 0)
        target = zuk if z.present > 0.5 else min(up, key=lambda k: n[f"npc{k}_distance"], default=0)
        if "move" not in act and target and mask["attack"][target]:
            act["attack"] = target
        return act
