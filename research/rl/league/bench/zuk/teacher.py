# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The zuk teacher: the baseline's run with the overhead planned a few ticks ahead, the blowpipe and Zuk fought from the
glyph's cover.

Each monster's swing reads the overhead on the tick it goes out (a JalTok-Jad's as it lands), so the bot looks at every
monster fighting it, the ticks to its next swing and the style that swing will take (Jal-Xil and Jal-Zek melee half the
time from beside, a corner too, else their own; a Jal-Ak the style the overhead of three ticks before it leaves open), and picks the overhead of
the next few ticks that blocks the most of the damage due, its first tick played. Through the waves it shoots the
blowpipe (no ruby bolt's cost in its own hitpoints) at the most hurt monster. On Zuk's wave it steps into the glyph's
cover as the baseline does and shoots only what the crossbow reaches from there on longrange (an attack out of reach
walks it out of the cover): a MejJak still healing him, the set, then Zuk. Everything else is the baseline's."""

KINDS = ("zuk", "mejjak", "hurkot", "jad", "zek", "xil", "imkot", "ak", "akrek_mej", "akrek_xil", "akrek_ket", "mejrah", "nib")
SIZE = {"zuk": 7, "mejjak": 1, "hurkot": 1, "jad": 5, "zek": 4, "xil": 3, "imkot": 4, "ak": 3, "akrek_mej": 1, "akrek_xil": 1, "akrek_ket": 1,
        "mejrah": 2, "nib": 1}
MELEE, MISSILES, MAGIC = 1, 2, 3  # the prayer head's overheads
# a kind's swing: its style away from the player, its style beside it, its max hit (a Jal-Ak's style is its own rule)
SWING = {"mejrah": (MISSILES, MISSILES, 19), "ak": (0, 0, 29), "akrek_mej": (MAGIC, MAGIC, 18), "akrek_xil": (MISSILES, MISSILES, 18),
         "akrek_ket": (MELEE, MELEE, 18), "imkot": (MELEE, MELEE, 49), "xil": (MISSILES, MELEE, 46), "zek": (MAGIC, MELEE, 70),
         "hurkot": (MELEE, MELEE, 18), "nib": (MELEE, MELEE, 4), "mejjak": (MELEE, MELEE, 10)}
WAYS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4, (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}
ON = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}
HORIZON = 4
REACH = 10  # the zaryte crossbow's reach on longrange, from a monster's centre past its half-size (RangeSwingHandler)
ZUK_ORDER = ("mejjak_healing", "zek", "xil", "zuk")  # Jad left on the glyph: tagged, he costs more than he saves
SMALL = ("nib", "akrek_mej", "akrek_xil", "akrek_ket", "mejrah")


def sign(x):
    return (x > 0) - (x < 0)


def beside(dx, dy, size, corner=False):
    """The player's tile on a side of a monster of [size] whose south-west tile is (dx, dy) from it, or with [corner] on its corner."""
    ox = -dx - (size - 1) if -dx > size - 1 else (-dx if -dx < 0 else 0)
    oy = -dy - (size - 1) if -dy > size - 1 else (-dy if -dy < 0 else 0)
    return max(abs(ox), abs(oy)) == 1 if corner else (abs(ox) == 1 and oy == 0) or (ox == 0 and abs(oy) == 1)


class Bot:
    def __init__(self, ready=1.0, order=(), weapon="pipe", near=False, cover=True, zuk_order=ZUK_ORDER):
        self.ready = ready  # weight of a swing due now from a monster that may not reach this tick
        self.order = order  # kinds shot first, in that order ("nib_on_me": a Jal-Nib at the player); the rest after
        self.weapon = weapon  # zcb, pipe, or small (the blowpipe against the small kinds)
        self.near = near  # within a rank the nearest first (else the most hurt)
        self.cover = cover  # on Zuk's wave, only targets reached from the cover (else the baseline's targets)
        self.zuk_order = zuk_order
        self.prayed = [0, 0, 0]  # the overheads of the last three ticks, the oldest first

    def swings(self, view):
        """The swings due within HORIZON ticks: (ticks from now, style or 'ak', weight)."""
        n = view.npcs
        out = []
        for k in range(1, 11):
            if n[f"npc{k}_present"] < 0.5 or n[f"npc{k}_attacking_you"] < 0.5:
                continue
            kind = next((c for c in KINDS if n[f"npc{k}_{c}"] > 0.5), None)
            if kind not in SWING:
                continue
            t = round(n[f"npc{k}_next_attack"] * 8)
            if t >= HORIZON:
                continue
            far, near, hit = SWING[kind]
            close = beside(round(n[f"npc{k}_dx"] * 16), round(n[f"npc{k}_dy"] * 16), SIZE[kind], corner=kind in ("xil", "zek"))
            style = "ak" if kind == "ak" else (near if close else far)
            if style in (MELEE,) and not close and kind not in ("xil", "zek"):
                continue  # a melee monster away from the player does not swing
            out.append((t, style, hit * (self.ready if t == 0 else 1.0)))
        return out

    def plan(self, swings, past):
        """The overhead now that, with the best of the next ticks, blocks the most damage due."""
        best, pick = -1.0, 0
        options = (MELEE, MISSILES, MAGIC)

        def blocked(seq):
            got = 0.0
            for t, style, w in swings:
                if style == "ak":
                    before = (past + seq)[t]  # the overhead three ticks before its swing (past: the last three)
                    if before in (MISSILES, MAGIC):
                        got += w * (seq[t] == (MAGIC if before == MISSILES else MISSILES))
                    else:
                        got += w * 0.5 * (seq[t] in (MISSILES, MAGIC))
                elif seq[t] == style:
                    got += w
            return got
        for a in options:
            for b in options:
                for c in options:
                    for d in options:
                        seq = [a, b, c, d]
                        v = blocked(seq)
                        if v > best:
                            best, pick = v, a
        return pick

    def step(self, view):
        s, n, z, mask = view.self, view.npcs, view.zuk, view.mask
        a = {}
        up = [k for k in range(1, 11) if n[f"npc{k}_present"] > 0.5]
        kind = lambda k: next((c for c in KINDS if n[f"npc{k}_{c}"] > 0.5), None)  # noqa: E731
        now = next((p for p, c in ON.items() if s[c] > 0.5), 0)
        self.prayed = (self.prayed + [now])[-3:]
        moving = hold = False
        if z.glyph_present > 0.5:
            px, py = -z.blast_glyph_dx * 16, -z.glyph_dy * 16
            x = 1 - px if abs(px - 1) >= 1 else 0
            y = min(max(py, -4), -2) - py
            need = max(abs(x), abs(y))
            left = z.ticks_to_blast * 10
            hold = left <= 2
            if need >= 0.5 and left - 1 <= (need + 1) // 2 + 1:
                x, y = 1 - px, -3 - py
                way = WAYS.get((sign(round(x)), sign(round(y))))
                head = "move" if max(abs(x), abs(y)) >= 2 else "tile"
                if way and mask[head][way]:
                    a[head], moving = way, True
        jad = next((k for k in up if kind(k) == "jad"), None)
        waves = z.present < 0.5
        if jad and (n[f"npc{jad}_attacking_you"] > 0.5 or not self.cover):
            swing = max(("swing_melee", 1), ("swing_ranged", 2), ("swing_magic", 3), key=lambda c: n[f"npc{jad}_{c[0]}"])
            overhead = swing[1] if n[f"npc{jad}_{swing[0]}"] > 0.5 else 2
        elif waves or self.cover:
            sw = self.swings(view)
            overhead = self.plan(sw, self.prayed) if sw else (now or MAGIC)
        else:
            overhead = MAGIC
        if overhead and s[ON[overhead]] < 0.5 and mask["prayer"][overhead]:
            a["prayer"] = overhead
        if s.rigour_on < 0.5 and mask["boost"][1]:
            a["boost"] = 1
        if s.hitpoints < 0.5 and mask["consume"][1]:
            a["consume"] = 1
        elif (s.prayer < 0.3 or s.ranged < 0.95) and mask["consume"][2]:
            a["consume"] = 2
        elif s.ranged * 99 < 105 and mask["consume"][3]:
            a["consume"] = 3
        if waves:
            def rank(k):
                c = kind(k)
                c = "nib_on_me" if c == "nib" and n[f"npc{k}_attacking_you"] > 0.5 else c
                return (self.order.index(c) if c in self.order else len(self.order) + (c == "nib"), *((n[f"npc{k}_distance"], 0) if self.near else (n[f"npc{k}_hitpoints"], n[f"npc{k}_distance"])))
            target = min(up, key=rank) if up else 0
            if target and mask["attack"][target]:
                a["attack"] = target
                pipe = self.weapon == "pipe" or (self.weapon == "small" and kind(target) in SMALL)
                if pipe and s.blowpipe < 0.5 and mask["weapon"][2]:
                    a["weapon"] = 2
                elif not pipe and s.blowpipe > 0.5 and mask["weapon"][1]:
                    a["weapon"] = 1
        elif self.cover and not moving and not hold:
            target = self.zuk_target(view, up, kind)
            if target and mask["attack"][target]:
                a["attack"] = target
            if s.blowpipe > 0.5 and mask["weapon"][1]:
                a["weapon"] = 1
            if s.longrange < 0.5 and mask["style"][2]:
                a["style"] = 2
        elif not moving and not hold:
            target = next((k for k in up if kind(k) == "mejjak"), None) or jad or next((k for k in up if kind(k) == "zuk"), 0)
            if target and mask["attack"][target]:
                a["attack"] = target
        return a

    def zuk_target(self, view, up, kind):
        """On Zuk's wave, the first of zuk_order the crossbow reaches from where the player stands (an attack out of reach
        walks the player out of the glyph's cover): a MejJak still healing him, the set, Zuk; the most hurt first."""
        n = view.npcs

        def reach(k):
            size = SIZE[kind(k)]
            cx, cy = n[f"npc{k}_dx"] * 16 + size // 2, n[f"npc{k}_dy"] * 16 + size // 2
            return (cx * cx + cy * cy) ** 0.5 <= size // 2 + REACH - 0.5

        def named(k):
            c = kind(k)
            return f"{c}_healing" if c in ("mejjak", "hurkot") and n[f"npc{k}_healing"] > 0.5 else c
        for want in self.zuk_order:
            got = [k for k in up if named(k) == want and reach(k)]
            if got:
                return min(got, key=lambda k: n[f"npc{k}_hitpoints"])
        return 0
