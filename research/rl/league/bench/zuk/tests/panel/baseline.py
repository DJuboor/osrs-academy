# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The zuk baseline, held at 1000: run to the glyph's cover and keep in it, and shoot TzKal-Zuk from there.

Before each blast is read it steps into the middle of the glyph's cover (1 west to 3 east of the glyph, 2 to 4 south)
as the glyph will stand then, two tiles a step while it is far, in place a tick early, and starts no attack the last two
ticks; the rest of the time it shoots, first the healers
(Jal-MejJak) while they stand, then JalTok-Jad while he is called, then Zuk. Its overhead: against Jad's last swing
while he stands, else protect from magic. Rigour on; a brew under half hitpoints, a restore under 30% prayer or with
Ranged drained, a ranging dose while it raises something."""

KINDS = ("zuk", "mejjak", "hurkot", "jad", "zek", "xil", "imkot", "ak", "akrek_mej", "akrek_xil", "akrek_ket", "mejrah", "nib")
WAYS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4, (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}  # move and tile options
ON = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}


def sign(x):
    return (x > 0) - (x < 0)


class Bot:
    def step(self, view):
        s, n, z, mask = view.self, view.npcs, view.zuk, view.mask
        a = {}
        up = [k for k in range(1, 11) if n[f"npc{k}_present"] > 0.5]
        kind = lambda k: next((c for c in KINDS if n[f"npc{k}_{c}"] > 0.5), None)  # noqa: E731
        moving = hold = False
        if z.glyph_present > 0.5:
            # where this player stands from the glyph where the next blast will be read: the cover is x -1..3, y -4..-2;
            # it keeps to the middle three columns, and starts no attack the last two ticks (an attack may walk it out)
            px, py = -z.blast_glyph_dx * 16, -z.glyph_dy * 16
            x = 1 - px if abs(px - 1) >= 1 else 0
            y = min(max(py, -4), -2) - py
            need = max(abs(x), abs(y))
            left = z.ticks_to_blast * 10
            hold = left <= 2
            if need >= 0.5 and left - 1 <= (need + 1) // 2 + 1:  # in place a tick before the read
                x, y = 1 - px, -3 - py
                way = WAYS.get((sign(round(x)), sign(round(y))))
                head = "move" if max(abs(x), abs(y)) >= 2 else "tile"
                if way and mask[head][way]:
                    a[head], moving = way, True
        jad = next((k for k in up if kind(k) == "jad"), None)
        overhead = 3
        if jad:
            swing = max(("swing_melee", 1), ("swing_ranged", 2), ("swing_magic", 3), key=lambda c: n[f"npc{jad}_{c[0]}"])
            overhead = swing[1] if n[f"npc{jad}_{swing[0]}"] > 0.5 else 2
        if s[ON[overhead]] < 0.5 and mask["prayer"][overhead]:
            a["prayer"] = overhead
        if s.rigour_on < 0.5 and mask["boost"][1]:
            a["boost"] = 1
        if s.hitpoints < 0.5 and mask["consume"][1]:
            a["consume"] = 1
        elif (s.prayer < 0.3 or s.ranged < 0.95) and mask["consume"][2]:
            a["consume"] = 2
        elif s.ranged * 99 < 105 and mask["consume"][3]:
            a["consume"] = 3
        if not moving and not hold:
            target = next((k for k in up if kind(k) == "mejjak"), None) or jad or next((k for k in up if kind(k) == "zuk"), 0)
            if target and mask["attack"][target]:
                a["attack"] = target
        return a
