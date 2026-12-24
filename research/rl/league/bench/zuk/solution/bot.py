# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The zuk baseline, held at 1000: the waves from the stand that plays out best, then TzKal-Zuk from the glyph's cover.

A monster swings only at a player in its sight, one straight ray that a support stops, and one overhead a tick stops one
style. So each tick of a wave it plays out the stands within its reach some ticks ahead, the monsters walking and swinging
as they do: what gets past the overhead there against what it shoots from there, the Jal-Nibs first while a support stands
for them to chew. It walks to the best, prays against whoever swings this tick (a Jad's as his hit is read, a Jal-Ak by
what it saw), and shoots the blowpipe. The prayers rest while they do nothing: the overhead with no swing near, Rigour
with no shot, or the restores run out by the last waves.
On Zuk's wave it fires each time the crossbow is ready and walks between, in the cover as the glyph will stand when his
blast is read, off the lava his healers aim at where it stood: first a healer still healing, then what chews the glyph,
the set, the Jad, then Zuk, whom it holds above a half and a fifth while the next set is near, so that Jad or the healers
do not come on top of it."""

import numpy as np

# a monster through the waves: tiles a side, its swing's reach, the overhead that stops it, what a swing past it hurts, ticks a swing, its hitpoints
WAVE = {"mejrah": (2, 4, 2, 7, 3, 25), "ak": (3, 15, 0, 9, 3, 40), "akrek_mej": (1, 15, 3, 6, 4, 15), "akrek_xil": (1, 15, 2, 6, 4, 15), "akrek_ket": (1, 1, 1, 6, 4, 15),
        "imkot": (4, 1, 1, 15, 4, 75), "xil": (3, 15, 2, 14, 4, 125), "zek": (4, 15, 3, 24, 4, 220), "jad": (5, 15, 0, 40, 8, 350), "hurkot": (1, 1, 1, 6, 4, 90), "nib": (1, 1, 1, 2, 4, 10)}
START, WEST, EAST, SOUTH, NORTH = (31, 18), 17, 45, 17, 46  # the arena's floor
SUPPORTS = (17, 37), (34, 39), (27, 23)  # their south-west tiles
TALL = NORTH - SOUTH + 1
FLOOR = np.array([(x, y) for x in range(WEST, EAST + 1) for y in range(SOUTH, NORTH + 1)])
KINDS = ("zuk", "mejjak", "hurkot", "jad", "zek", "xil", "imkot", "ak", "akrek_mej", "akrek_xil", "akrek_ket", "mejrah", "nib")
WAYS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4, (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}  # move and tile options
DIRS = np.array(list(WAYS))
QUIET = 1  # ticks to the next swing past which the overhead rests
ON = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}
# the look-ahead: its ticks; what a tick's shooting is worth, a step costs, the last goal gains; a Nib's weight as a target with a
# support up; what a shot takes; the share of its hit a shooter's melee costs beside it; a Nib's weight with none; what a hit on a
# healing healer is worth; what a tick beside a Jad costs
AHEAD, SHOOT, WALK, STICK, NIBS, SHOT, BESIDE, BARE, TAG, MAUL = 18, 8, 0.4, 1.5, 1, 14, 0.6, 4, 30, 12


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


class Arena:
    """The arena with some supports standing: sight between tiles, room for a monster by its size, the way to every tile."""

    def __init__(self, up):
        self.sees = np.ones((len(FLOOR), len(FLOOR)), bool)
        self.room = np.zeros((6, 80, 80), bool)  # room[size, x, y]: a monster of that size fits with its south-west tile there
        for size in range(1, 6):
            self.room[size, WEST:EAST - size + 2, SOUTH:NORTH - size + 2] = True
            for x, y in up:
                self.room[size, x - size + 1:x + 3, y - size + 1:y + 3] = False
        for t in up:
            self.sees &= SIGHT[t]
        free = self.room[1]
        x, y = FLOOR.T
        to = np.empty((len(FLOOR), 8), int)
        for d, (dx, dy) in enumerate(DIRS):
            ok = free[x, y] & free[x + dx, y + dy] & free[x + dx, y] & free[x, y + dy]
            to[:, d] = np.where(ok, (x + dx - WEST) * TALL + y + dy - SOUTH, np.arange(len(FLOOR)))
        far = np.full((len(FLOOR), len(FLOOR)), 99, np.int8)
        np.fill_diagonal(far, 0)
        while True:
            new = far
            for d in range(8):
                new = np.minimum(new, far[to[:, d]] + 1).astype(np.int8)
            if (new == far).all():
                break
            far = new
        self.far = far
        best, way = far.copy(), np.full(far.shape, 8, np.int8)
        for d in range(8):
            t = far[to[:, d]]
            closer = t < best
            best[closer], way[closer] = t[closer], d
        self.way, self.to = way, np.hstack([to, np.arange(len(FLOOR))[:, None]])


SIGHT = {t: sight(t) for t in SUPPORTS}
ARENAS = {up: Arena([t for t, u in zip(SUPPORTS, up) if u]) for up in ((a, b, c) for a in (0, 1) for b in (0, 1) for c in (0, 1))}


class Bot:
    def __init__(self):
        self.aks = []  # each Jal-Ak: where it stood, the overhead that stops its next attack (0: it has yet to look), in sight then
        self.goal = None
        self.trail, self.ready = [], 0  # where it stood, and the tick the crossbow is ready

    def wave(self, view, up, kind):
        """A wave's step: the stand the look-ahead likes best, the overhead against whoever swings this tick, a shot."""
        s, n, z, mask = view.self, view.npcs, view.supports, view.mask
        me = min(max(START[0] + round(s.dx * 32), WEST), EAST), min(max(START[1] + round(s.dy * 32), SOUTH), NORTH)
        stand = [(me[0] + round(z[f"support{i}_dx"] * 16), me[1] + round(z[f"support{i}_dy"] * 16)) for i in range(1, 4) if z[f"support{i}_present"] > 0.5]
        A = ARENAS[tuple(int(t in stand) for t in SUPPORTS)]
        here = (me[0] - WEST) * TALL + me[1] - SOUTH
        slots = [(k, kind(k)) for k in up]
        slots = [(k, c) for k, c in slots if c in WAVE]
        a = self.upkeep(s, mask)
        if not slots:
            self.aks, self.goal = [], None
            if any(s[c] > 0.5 for c in ON.values()) and mask["prayer"][4]:
                a["prayer"] = 4
            return self.rest(a, s, mask)
        names = [c for _, c in slots]
        size, reach, stop, hurt, speed, full = np.array([WAVE[c] for c in names]).T
        x = np.array([me[0] + round(n[f"npc{k}_dx"] * 16) for k, _ in slots])
        y = np.array([me[1] + round(n[f"npc{k}_dy"] * 16) for k, _ in slots])
        wait = np.array([round(n[f"npc{k}_next_attack"] * 8) for k, _ in slots])
        left = np.array([max(n[f"npc{k}_hitpoints"], 0.01) for k, _ in slots]) * full
        nib, melee, ak, jad = (np.array([c in kinds for c in names]) for kinds in (("nib",), ("akrek_ket", "imkot", "hurkot", "nib"), ("ak",), ("jad",)))
        # what each Jal-Ak saw: the overhead that will stop its next attack
        saw, seen = np.zeros(len(names), int), np.zeros(len(names), bool)
        for i in np.flatnonzero(ak):
            was = [b for b in self.aks if max(abs(b[0] - x[i]), abs(b[1] - y[i])) <= 1]
            if was:
                saw[i], seen[i] = was[0][2:]
                self.aks.remove(was[0])
        sees = self.sights(A, np.array([here]), x[None], y[None], size, reach, melee)[0][0]
        # this tick's swings, and the overhead that stops the most of them
        due = (wait <= 0) & np.where(ak, (saw > 0) & (seen | ~sees), sees) & ~jad & ~(nib & bool(stand))
        cost = np.zeros(4)
        for i in np.flatnonzero(due):
            if not ak[i]:
                cost[stop[i]] += hurt[i]
            elif saw[i]:
                cost[saw[i]] += hurt[i]
        for k, c in slots:  # a Jad's is read three ticks on from its swing
            if c == "jad" and round(n[f"npc{k}_next_attack"] * 8) in (5, 6):
                cost[1 + int(np.argmax([n[f"npc{k}_swing_{w}"] for w in ("melee", "ranged", "magic")]))] += 40
        looks = ak & sees & (~seen | (saw == 0) & (wait <= 0))
        held = next((i for i in ON if s[ON[i]] > 0.5), 0)
        if cost.any():
            hold = int(cost.argmax())
        elif looks.any():
            hold = held if held in (2, 3) else 3
        else:
            soon = np.where(sees & ~ak & ~jad & ~nib, wait, 99)
            hold = int(stop[soon.argmin()]) if soon.min() < 4 else held
            if soon.min() > QUIET and not (ak & sees).any() and not (jad.any()):
                hold = 0
        self.aks = []
        for i in np.flatnonzero(ak):
            if looks[i]:
                saw[i] = {2: 3, 3: 2}.get(hold, 3)
            elif due[i]:
                saw[i] = 0
            self.aks.append((x[i], y[i], int(saw[i]), bool(sees[i])))
        if hold != held and mask["prayer"][hold or 4]:
            a["prayer"] = hold or 4
        # the stands within reach, each played out
        far = A.far[here]
        near = (far <= 3) | ((far <= 14) & (FLOOR.sum(1) % 2 == 0) & (FLOOR[:, 0] % 2 == 0))
        if self.goal is not None and far[self.goal] < 99:
            near[self.goal] = True
        goals = np.flatnonzero(near)
        worth = hurt / speed / left * 10 * np.where(nib, NIBS if stand else BARE, 1)
        heals = np.array([c == "hurkot" and n[f"npc{k}_healing"] > 0.5 for k, c in slots])
        calm, worth = worth, np.where(heals, 50, worth)  # a hit on each healer and it leaves the Jad be
        calm, worth = calm / worth.max(), worth / worth.max()
        score = self.play(A, here, goals, x, y, size, reach, stop, hurt, speed, wait, melee, ak, saw, seen, jad, nib & bool(stand), nib, worth, left, heals, calm)
        score -= WALK * far[goals]
        if self.goal is not None:
            score += STICK * (goals == self.goal)
        goal = int(goals[score.argmax()])
        self.goal = goal
        if goal != here:
            d = A.way[here, goal]
            on = A.to[here, d]
            two = on != goal and A.way[on, goal] == d
            head = "move" if two else "tile"
            if mask[head][d + 1]:
                a[head] = int(d) + 1
                return self.rest(a, s, mask)
        shoot = self.sights(A, np.array([here]), x[None], y[None], size, reach, melee)[1][0]
        if shoot.any():
            t = int(np.where(shoot, worth, -1).argmax())
            if mask["attack"][slots[t][0]]:
                a["attack"] = slots[t][0]
        return a if "attack" in a else self.rest(a, s, mask)

    @staticmethod
    def rest(a, s, mask):
        """No shot this tick: Rigour off till there is one."""
        a.pop("boost", None)
        if s.rigour_on > 0.5 and mask["boost"][2]:
            a["boost"] = 2
        return a

    @staticmethod
    def upkeep(s, mask):
        a = {}
        if s.rigour_on < 0.5 and mask["boost"][1]:
            a["boost"] = 1
        if s.blowpipe < 0.5 and mask["weapon"][2]:
            a["weapon"] = 2
        if s.hitpoints < 0.5 and mask["consume"][1]:
            a["consume"] = 1
        elif (s.prayer < 0.2 or s.ranged < 0.9) and mask["consume"][2]:
            a["consume"] = 2
        elif s.ranged * 99 < 103 and mask["consume"][3]:
            a["consume"] = 3
        return a

    @staticmethod
    def sights(A, p, x, y, size, reach, melee):
        """Whether each monster can swing at a player on tile p, and the player with a blowpipe at it."""
        px, py = FLOOR[p, 0][:, None], FLOOR[p, 1][:, None]
        nx, ny = np.minimum(np.maximum(px, x), x + size - 1), np.minimum(np.maximum(py, y), y + size - 1)
        gx, gy = abs(nx - px), abs(ny - py)
        gap = np.maximum(gx, gy)
        ray = (gap > 0) & A.sees[p[:, None], (np.minimum(np.maximum(nx, WEST), EAST) - WEST) * TALL + np.minimum(np.maximum(ny, SOUTH), NORTH) - SOUTH]
        half = size >> 1
        shoot = ray & ((x + half - px) ** 2 + (y + half - py) ** 2 <= (half + 5) ** 2)
        return np.where(melee, gx + gy == 1, ray & (gap <= reach)), shoot, gap

    def play(self, A, here, goals, x, y, size, reach, stop, hurt, speed, wait, melee, ak, saw, seen, jad, chews, nib, worth, left, heals, calm):
        """Each goal's worth over the ticks ahead: walked to and stood on, the monsters coming as they do, what gets past
        the one overhead a tick against the ticks with a shot."""
        c = len(goals)
        p = np.full(c, here)
        x, y, wait, saw, seen = (np.repeat(v[None], c, 0) for v in (x, y, wait, saw, seen))
        left, worth, heals = (np.repeat(v[None], c, 0) for v in (left.astype(float), worth, heals))
        rows = np.arange(c)
        score = np.zeros(c)
        there = p == goals
        for t in range(AHEAD):
            sees, shoot, gap = self.sights(A, p, x, y, size, reach, melee)
            live = left > 0
            sees, shoot = sees & live, shoot & live
            due = (wait <= 0) & ~jad & ~chews & live & ~heals
            swing = due & np.where(ak, saw > 0, sees)
            look = ak & sees & (~seen | (saw == 0) & (wait <= 0))
            swing &= ~look
            seen = sees
            by = np.where(ak, saw, stop)
            hits = np.stack([np.where(swing & (by == k), hurt, 0).sum(1) for k in (1, 2, 3)], 1)
            leak = (hits.sum(1) - hits.max(1)).astype(float)
            leak += (np.where(swing & (gap <= 1) & ~melee, hurt, 0)).sum(1) * BESIDE  # beside one its melee is half its attacks
            leak += MAUL * ((gap <= 1) & jad & live).sum(1)  # beside a Jad his melee comes with no warning
            score -= leak
            aim = np.where(shoot, worth, -1)
            at = aim.argmax(1)
            shot = there & (aim[rows, at] > 0)
            score += SHOOT * shot * (aim[rows, at] * 0.5 + 0.5) + TAG * (shot & heals[rows, at])
            left[rows, at] -= SHOT * shot
            worth[rows[shot], at[shot]] = calm[at[shot]]
            heals[rows[shot], at[shot]] = False  # hit, it comes for the player
            wait = np.where(swing | look, speed, wait)
            saw = np.where(swing & ak, 0, np.where(look, 3, saw))
            # they come: a tile, the diagonal first, where there is room
            px, py = FLOOR[p, 0][:, None], FLOOR[p, 1][:, None]
            comes = ~sees & ~chews & live & ~heals
            dx, dy = np.sign(px - x), np.sign(py - y)
            rx, ry = A.room[size, x + dx, y], A.room[size, x, y + dy]
            both = rx & ry & A.room[size, x + dx, y + dy]
            goes_x = comes & (both | rx & (dx != 0))
            goes_y = comes & (both | ry & ~(rx & (dx != 0)))
            nx, ny = x + dx * goes_x, y + dy * goes_y
            if len(size) > 1:  # no two stand on one tile, but the Nibs
                meet = lambda ax, ay: (ax[:, :, None] < x[:, None] + size) & (x[:, None] < ax[:, :, None] + size[:, None]) & (ay[:, :, None] < y[:, None] + size) & (y[:, None] < ay[:, :, None] + size[:, None])  # noqa: E731
                stuck = (meet(nx, ny) & ~meet(x, y) & (live & ~nib)[:, None]).any(2) & ~nib
                nx, ny = np.where(stuck, x, nx), np.where(stuck, y, ny)
            x, y = nx, ny
            wait = np.maximum(wait - 1, 0)
            d = A.way[p, goals]
            on = A.to[p, d]
            d2 = A.way[on, goals]
            there = p == goals
            p = np.where(d2 == d, A.to[on, d], on)
        return score

    def step(self, view):
        s, n, z, mask = view.self, view.npcs, view.zuk, view.mask
        a = {}
        up = [k for k in range(1, 11) if n[f"npc{k}_present"] > 0.5]
        kind = lambda k: next((c for c in KINDS if n[f"npc{k}_{c}"] > 0.5), None)  # noqa: E731
        jad = next((k for k in up if kind(k) == "jad"), None)
        waves = z.present < 0.5  # Zuk not up: a wave of the run
        overhead = 3
        if jad:
            swing = max(("swing_melee", 1), ("swing_ranged", 2), ("swing_magic", 3), key=lambda c: n[f"npc{jad}_{c[0]}"])
            overhead = swing[1] if n[f"npc{jad}_{swing[0]}"] > 0.5 else 2
        if not waves:
            # the set and Jad on the player: against the hardest that swings this tick
            due = [(WAVE[kind(k)][3], WAVE[kind(k)][2]) for k in up if kind(k) in ("xil", "zek") and n[f"npc{k}_attacking_you"] > 0.5 and n[f"npc{k}_next_attack"] < 0.01]
            if not (jad and round(n[f"npc{jad}_next_attack"] * 8) in (5, 6)):  # a Jad's hit is read then: nothing else comes before it
                overhead = max(due)[1] if due else overhead
        if waves:
            return self.wave(view, up, kind)
        if overhead and s[ON[overhead]] < 0.5 and mask["prayer"][overhead]:
            a["prayer"] = overhead
        if s.rigour_on < 0.5 and mask["boost"][1]:
            a["boost"] = 1
        if s.hitpoints < BREW and mask["consume"][1]:
            a["consume"] = 1
        elif (s.prayer < 0.3 or s.ranged < 0.95) and mask["consume"][2]:
            a["consume"] = 2
        elif s.ranged * 99 < 105 and mask["consume"][3]:
            a["consume"] = 3
        return self.boss(view, up, kind, a)

    def boss(self, view, up, kind, a):
        """Zuk's wave: a shot every time the crossbow is ready and its mark in reach, the ticks between spent walking: into
        the glyph's cover as it will stand when the blast is read, and off the lava."""
        s, n, z, mask, t = view.self, view.npcs, view.zuk, view.mask, view.tick
        me = min(max(START[0] + round(s.dx * 32), WEST), EAST), min(max(START[1] + round(s.dy * 32), SOUTH), NORTH)
        first = lambda *kinds, on=lambda k: True: next((k for c in kinds for k in up if kind(k) == c and on(k)), 0)  # noqa: E731
        heals = first("mejjak", "hurkot", on=lambda k: n[f"npc{k}_healing"] > 0.5)
        chews = first("jad", "zek", "xil", on=lambda k: n[f"npc{k}_attacking_glyph"] > 0.5)
        mark = heals or chews or first(*ORDER)
        if not mark:
            return a
        side = SIDES.get(kind(mark), 1)
        x, y = me[0] + round(n[f"npc{mark}_dx"] * 16), me[1] + round(n[f"npc{mark}_dy"] * 16)
        q = STANDS
        reach = np.maximum(np.maximum(x - q[:, 0], q[:, 0] - x - side + 1), np.maximum(y - q[:, 1], q[:, 1] - y - side + 1))
        half, here = side >> 1, np.flatnonzero((q[:, 0] == me[0]) & (q[:, 1] == me[1]))
        away = (x + half - q[:, 0]) ** 2 + (y + half - q[:, 1]) ** 2  # a reach is counted from the mark's middle
        beside, inside = reach < 1, away <= (half + REACH) ** 2
        close = (away <= (half + 5) ** 2) & (mark != chews and kind(mark) != "zuk")  # the blowpipe reaches it
        pipe = len(here) and close[here[0]]
        if (s.blowpipe > 0.5) != bool(pipe) and mask["weapon"][2 if pipe else 1]:
            a["weapon"] = 2 if pipe else 1
        far = np.maximum(abs(q[:, 0] - me[0]), abs(q[:, 1] - me[1]))
        cost = far * 0.3 + 10 * ~inside + 4 * beside - NEAR * close + 0.5 * abs(q[:, 1] - 45)
        if first("jad"):
            k = first("jad")
            jx, jy = me[0] + round(n[f"npc{k}_dx"] * 16), me[1] + round(n[f"npc{k}_dy"] * 16)
            cost += 15 * ((q[:, 0] >= jx - 1) & (q[:, 0] <= jx + 5) & (q[:, 1] >= jy - 1) & (q[:, 1] <= jy + 5))
        if first("mejjak", on=lambda k: n[f"npc{k}_healing"] < 0.5):
            for b in self.trail[-3:]:  # the lava falls where the player stood
                cost += LAVA * (np.maximum(abs(q[:, 0] - b[0]), abs(q[:, 1] - b[1])) <= 1)
        if z.glyph_present > 0.5:
            at, left = me[0] + round(z.blast_glyph_dx * 16), round(z.ticks_to_blast * 10)
            ax, ay = np.minimum(np.maximum(at + 1 - q[:, 0], -99), 99), 44 - q[:, 1]
            back = STEPS[abs(np.sign(ax) * np.maximum(abs(ax) - 1, 0)), np.maximum(ay, 0)]  # to the cover's middle: 0 to 2 east
            going = STEPS[abs(q[:, 0] - me[0]), abs(q[:, 1] - me[1])]
            late = np.maximum(going, 1) + back + (back > 0) - max(left - 1, 0)
            late = np.where((back == 0) & (far == 0), 0, late)
            cost += 40 * np.maximum(late, 0)
        self.trail = self.trail[-4:] + [me]
        i = int(cost.argmin())
        here = np.flatnonzero((q[:, 0] == me[0]) & (q[:, 1] == me[1]))
        ready = t >= self.ready and mask["attack"][mark]
        hp = z.hitpoints * 1200
        if kind(mark) == "zuk" and (600 < hp <= 710 and z.set_ticks * SET < HALF or 240 < hp <= 350 and z.set_ticks * SET < CALM) and z.set_paused < 0.5:
            ready = False  # Jad and then the healers come as he falls past half and a fifth: not on top of the next set
        soon = z.glyph_present > 0.5 and round(z.ticks_to_blast * 10) <= 2
        if ready and len(here) and inside[here[0]] and not beside[here[0]] and cost[here[0]] < 40 and not (soon and (s.blowpipe > 0.5) != bool(pipe)):
            a["attack"], self.ready = mark, t + (1 if pipe else PACE)
        elif far[i]:
            dx, dy = int(q[i, 0]) - me[0], int(q[i, 1]) - me[1]
            i, (ux, uy) = min(((i, d) for i in (2, 1) for d in WAYS), key=lambda m: STEPS[abs(dx - m[0] * m[1][0]), abs(dy - m[0] * m[1][1])] + 0.1 * (abs(dx - m[0] * m[1][0]) + abs(dy - m[0] * m[1][1])))
            way, head = WAYS[ux, uy], "move" if i == 2 else "tile"
            if mask[head][way]:
                a[head] = way
        if soon and "attack" not in a and "move" not in a and "tile" not in a and mask["attack"][11]:
            a["attack"] = 11  # stop: an attack under way would walk it out of the cover
        return a


def steps():
    """Ticks to walk so many tiles across and up, one or two a tick along a line or a diagonal."""
    t = np.full((110, 40), 999)
    t[0, 0] = 0
    for _ in range(60):
        for i in (1, 2):
            for a, b in ((i, 0), (0, i), (i, i)):
                t[a:, b:] = np.minimum(t[a:, b:], t[:110 - a, :40 - b] + 1)
    return t


STEPS = steps()
STANDS = np.array([(x, y) for x in range(WEST, EAST + 1) for y in range(41, NORTH + 1)])
SET = 350  # what the set's ticks are counted in
SIDES = {"zuk": 7, "jad": 5, "zek": 4, "xil": 3}
# Zuk's wave: what the blowpipe's reach is worth; the set's ticks under which his half and his last fifth wait; the hitpoints to brew
# at; the crossbow's reach and its ticks a shot; what a tile the lava is aimed at costs; whom it shoots, in order
NEAR, HALF, CALM, BREW, REACH, PACE, LAVA, ORDER = 3, 40, 100, 0.5, 8, 3, 6, ("mejjak", "xil", "zek", "jad", "zuk")

