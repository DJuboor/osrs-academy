# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""A starter bot for jad: copy it to /app/bot.py and make it better.

Each tick it keeps Protect from Missiles up, drinks a Saradomin brew below half its hitpoints and attacks the nearest
monster, TzTok-Jad once he stands. It never changes its overhead for a wave's kinds or Jad's swing (view.telegraph),
never drinks a restore, never touches Jad's healers and never moves. `academy describe jad` lists every column of the
view and every option of the action."""


class Bot:
    def step(self, view):
        s, n, mask = view.self, view.npcs, view.mask
        act = {}
        if s.protect_missiles < 0.5 and mask["prayer"][2]:
            act["prayer"] = 2
        if s.hitpoints < 0.5 and mask["consume"][2]:
            act["consume"] = 2
        up = [k for k in range(1, 9) if n[f"npc{k}_present"] > 0.5]
        jad = next((k for k in up if n[f"npc{k}_jad"] > 0.5), 0)
        target = jad or min(up, key=lambda k: n[f"npc{k}_distance"], default=0)
        if target and mask["attack"][target]:
            act["attack"] = target
        return act
