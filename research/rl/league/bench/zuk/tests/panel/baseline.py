# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The zuk baseline, held at 1000: the waves from behind the supports, then into the glyph's cover to shoot TzKal-Zuk.

A monster swings only at a player in its sight, one straight ray that a support stops. So through the waves it stands
on the tile, near where it is, from which the monsters that see it hurt least past the one overhead that stops the most
(a Jad's by its last swing), with a monster in its own sight and reach where there is one, and shoots from there: the
Jal-Nibs first while a support stands for them to chew, then the one it is hurt by most. On Zuk's wave, before each blast is read it steps into the middle of the glyph's cover (1 west to 3 east of the glyph, 2 to 4 south)
as the glyph will stand then, two tiles a step while it is far, in place a tick early, and starts no attack the last two
ticks; the rest of the time it shoots, first a healer still healing, then the set (the Jal-Xil, the Jal-Zek), then
JalTok-Jad while he is called, then Zuk. Its overhead: against the Xil or the Zek swinging this tick, else Jad's last
swing while he stands, else protect from magic. Rigour on; a brew under half hitpoints, a restore under 30% prayer or with
Ranged drained, a ranging dose while it raises something."""

import numpy as np

# through the waves: a kind's tiles a side, the reach of its swing, the overhead that stops it and its mean damage a tick
WAVE = {"mejrah": (2, 4, 2, 2), "ak": (3, 15, 0, 4), "akrek_mej": (1, 15, 3, 2), "akrek_xil": (1, 15, 2, 2), "akrek_ket": (1, 1, 1, 2), "imkot": (4, 1, 1, 6),
        "xil": (3, 15, 2, 5), "zek": (4, 15, 3, 9), "jad": (5, 15, 0, 12), "hurkot": (1, 1, 1, 2), "nib": (1, 1, 1, 0.3)}
START, WEST, EAST, SOUTH, NORTH = (31, 18), 17, 45, 17, 46  # the arena's floor
SUPPORTS = (17, 37), (34, 39), (27, 23)  # their south-west tiles
TALL = NORTH - SOUTH + 1
FLOOR = np.array([(x, y) for x in range(WEST, EAST + 1) for y in range(SOUTH, NORTH + 1)])
ROWS = np.arange(len(FLOOR))
KINDS = ("zuk", "mejjak", "hurkot", "jad", "zek", "xil", "imkot", "ak", "akrek_mej", "akrek_xil", "akrek_ket", "mejrah", "nib")
WAYS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4, (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}  # move and tile options
ON = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}


def sign(x):
    return (x > 0) - (x < 0)


def sight(support):
    """Whether the straight ray from each floor tile to each other misses the support's 3x3: a tile at a time along its
    longer axis, every tile it crosses."""
    (x, y), (tx, ty) = (v[:, None] for v in FLOOR.T), (v[None] for v in FLOOR.T)
    dx, dy = tx - x, ty - y
    flat = abs(dx) > abs(dy)
    far, off = np.where(flat, dx, dy), np.where(flat, dy, dx)
    slope = np.trunc(off * 65536 / np.maximum(abs(far), 1)).astype(int)
    at, side = np.where(flat, x, y), (np.where(flat, y, x) << 16) + 0x8000 - (off < 0)
    lo = np.where(flat, support[0], support[1]), np.where(flat, support[1], support[0])
    clear = np.ones(far.shape, bool)
    for i in range(1, max(EAST - WEST, NORTH - SOUTH) + 1):
        a = at + np.sign(far) * i - lo[0]
        for v in (side + slope * (i - 1), side + slope * i):
            b = (v >> 16) - lo[1]
            clear &= ~((i <= abs(far)) & (a >= 0) & (a < 3) & (b >= 0) & (b < 3))
    return clear


SIGHT = {t: sight(t) for t in SUPPORTS}


STEP, STAY, IDLE, NIBS, NEAR = 0.3, 1.5, 2.0, 4.0, 0.5  # what a step to a stand costs, what leaving one must save, what a stand with no shot and one with none at the Nibs cost
#, a chaser's share


class Bot:
    def __init__(self):
        self.held = [0, 0, 0]  # the overheads of the last three ticks
        self.idle = 0  # ticks behind a support with no shot, less those since with one: a stand no one sees ends no wave

    def wave(self, view, up, kind):
        """A wave's stand: the way there as heads (none in place), the overhead to hold and whom to shoot."""
        s, n, z = view.self, view.npcs, view.supports
        me = (START[0] + round(s.dx * 32), START[1] + round(s.dy * 32))
        me = min(max(me[0], WEST), EAST), min(max(me[1], SOUTH), NORTH)
        up3 = [t for t in SUPPORTS if any(z[f"support{i}_present"] > 0.5 and me[0] + round(z[f"support{i}_dx"] * 16) == t[0] for i in range(1, 4))]
        solid = {(x + i, y + j) for x, y in up3 for i in range(3) for j in range(3)}
        foes = []
        for k in up:
            c = kind(k)
            if c not in WAVE:
                continue
            size, reach, stop, hurt = WAVE[c]
            if c == "jad":
                stop = max(((n[f"npc{k}_swing_{w}"], i) for w, i in (("melee", 1), ("ranged", 2), ("magic", 3))), key=lambda v: v[0])[1]
            elif c == "ak":
                stop = self.ak(k, n)
            foes.append((k, c, me[0] + round(n[f"npc{k}_dx"] * 16), me[1] + round(n[f"npc{k}_dy"] * 16), size, reach, stop, hurt))
        reach = 5 if s.blowpipe > 0.5 else 8

        # over every tile of the floor: what standing there costs a tick by the overhead that stops it, and whom it shoots
        here = (me[0] - WEST) * TALL + me[1] - SOUTH
        due = np.zeros(4)
        by, order = np.zeros((4, len(FLOOR))), np.full(len(FLOOR), np.inf)
        whom = np.zeros(len(FLOOR), int)
        for k, c, x, y, size, far, stop, hurt in foes:
            nx, ny = np.clip(FLOOR[:, 0], x, x + size - 1), np.clip(FLOOR[:, 1], y, y + size - 1)
            gap = np.maximum(abs(nx - FLOOR[:, 0]), abs(ny - FLOOR[:, 1]))
            sees = gap > 0
            for t in up3:
                sees &= SIGHT[t][ROWS, np.clip(nx - WEST, 0, EAST - WEST) * TALL + np.clip(ny - SOUTH, 0, TALL - 1)]
            # one that walks up to the player gets there wherever they stand; under any the player shoots nothing
            if n[f"npc{k}_next_attack"] < 0.01 and (gap[here] == 1 if far == 1 else sees[here] and gap[here] <= far):
                due[stop] += hurt
            by[stop] += hurt * (np.where(gap <= 1, 1, NEAR) if far == 1 else np.where(sees & (gap <= far), 1, np.where(gap == 0, NEAR, 0)))
            first = ((-1000 if up3 else 1000) if c == "nib" else 0) - 10 * hurt + gap / 100
            better = sees & (gap <= reach) & (first < order)
            order[better], whom[better] = first[better], k
        most = by[1:].max(0)
        away = np.maximum(abs(FLOOR[:, 0] - me[0]), abs(FLOOR[:, 1] - me[1]))
        cost = by.sum(0) - most + STEP * away + IDLE * (1 + self.idle / 10) * (whom == 0)
        if up3 and any(c == "nib" for _, c, *_ in foes):
            cost += NIBS * (order > -500)
        for x, y in solid:
            cost[(x - WEST) * TALL + y - SOUTH] = np.inf
        cost[here] -= STAY
        goal = tuple(FLOOR[cost.argmin()])
        self.idle = max(self.idle + (1 if foes and not whom[here] else -1), 0)
        target = int(whom[here])
        # the overhead against whoever swings this tick (its timer run out), else as the stand has it
        if due.any():
            hold = int(due[1:].argmax()) + 1
        else:
            hold = int(by[1:, here].argmax()) + 1 if most[here] else 0
        # the first two steps of a way there
        w, back, edge = [], {goal: None}, [goal]
        while edge and me not in back:
            out = []
            for t in edge:
                for d in WAYS:
                    u = t[0] - d[0], t[1] - d[1]
                    if u in back or u in solid or not (WEST <= u[0] <= EAST and SOUTH <= u[1] <= NORTH) or (t[0], u[1]) in solid or (u[0], t[1]) in solid:
                        continue
                    back[u] = d
                    out.append(u)
            edge = out
        t = me
        while back.get(t) and len(w) < 2:
            w.append(back[t])
            t = t[0] + w[-1][0], t[1] + w[-1][1]
        a = {}
        if w:
            two = len(w) > 1 and w[0] == w[1]
            a = {"move" if two else "tile": WAYS[w[0]]}
        return a, hold, target

    def ak(self, k, n):
        """The overhead against a Jal-Ak: it attacks past the one it saw three ticks before."""
        return 3 if self.held[0] != 3 else 2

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
        waves = z.present < 0.5  # Zuk not up: a wave of the run
        overhead = 3
        if jad:
            swing = max(("swing_melee", 1), ("swing_ranged", 2), ("swing_magic", 3), key=lambda c: n[f"npc{jad}_{c[0]}"])
            overhead = swing[1] if n[f"npc{jad}_{swing[0]}"] > 0.5 else 2
        if not waves:
            # the set and Jad on the player: against the hardest that swings this tick
            due = [(WAVE[kind(k)][3], WAVE[kind(k)][2]) for k in up if kind(k) in ("xil", "zek") and n[f"npc{k}_attacking_you"] > 0.5 and n[f"npc{k}_next_attack"] < 0.01]
            overhead = max(due)[1] if due else overhead
        if waves:
            go, overhead, target = self.wave(view, up, kind)
            self.held = self.held[1:] + [next((i for i in ON if s[ON[i]] > 0.5), 0)]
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
            head = next(iter(go), None)
            if head and mask[head][go[head]]:
                a |= go
            elif target and mask["attack"][target]:
                a["attack"] = target
        elif not moving and not hold:
            healer = next((k for k in up if kind(k) in ("mejjak", "hurkot") and n[f"npc{k}_healing"] > 0.5), None)
            target = healer or next((k for c in ("xil", "zek", "jad", "zuk") for k in up if kind(k) == c), 0)
            if target and mask["attack"][target]:
                a["attack"] = target
        return a
