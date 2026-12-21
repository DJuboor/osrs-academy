# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The fist-of-guthix baseline, held at 1000: the hunted gathers behind a house, its walls between itself and the
hunter, and the hunter works for a clear line and freezes what it finds.

A stone at the Fist pays most and drains most of the hunted's defence, in the open, where a hunter kills it within a
few packets. The four houses are the arena's cover: a shot or a spell needs a clear line from the hunter's tile, and a
house's walls break it. So both sides read the same two things off the houses' walls: who sees whom (`sight`, the
game's projectile line) and where a step lands (`route`, the game's walk).

Hunted: takes and wields a stone and runs to the house the hunter is farthest from, where a packet still pays. There
it plays from a table worked out as the file loads (`hiding`): for each tile of its own and of the hunter's, the ticks
a step there can expect to stay out of the hunter's line, against a hunter that comes for it and now and then takes its
best step. Each tick it takes the step worth most: it stands while the hunter is far, goes round the house ahead of a
hunter that comes round, and walks while a walk is worth enough, which restores its run energy. With no step worth
taking it passes the house's barrier; inside it comes out once the tile outside is worth it, and takes the portal to
another house once waiting has cost more than the portal does. It prays against the hunter's bow, else its staff,
else its melee, bandages as soon as none of a bandage is wasted, and keeps the tele-orb for a freeze in the hunter's
line with no barrier to pass.

Hunter: with a clear line in reach it freezes the hunted with ice barrage, then attacks with the style the hunted is
not protecting, a shot between two casts. Without a line it steps to the tile that sees most of where the hunted can
be next, and otherwise lets the attack path round the house. With the hunted inside a house it goes to the Fist, the
middle of the four. It keeps its bandages for its own round as the hunted."""
from functools import lru_cache

import numpy as np

HOUSES = ((-12, 9), (4, 10), (-7, -11), (13, -6))
MODEL = (100, 100)  # a house with no rocks by it, off the arena: the one the hunted's table is worked out at
# a house's clipping flags from its north-west corner tile, row by row: a 3x3 floor walled in, its ring open
WALLS = ((0x2010, 0x4020, 0x4020, 0x4020, 0x8040), (0x1008, 0x10683, 0x402, 0x1C0E, 0x10080),
         (0x1008, 0x10080, 0x20100, 0x1008, 0x10080), (0x1008, 0x1C0E0, 0x4020, 0x7038, 0x10080),
         (0x804, 0x402, 0x402, 0x402, 0x201))
# the rocks by the houses: all stop a step, the larger a shot too
ROCKS = {(-18, 6): 0x100, (-16, 9): 0x20100, (-9, 13): 0x100, (-1, 6): 0x100, (1, 17): 0x20100, (8, 15): 0x100,
         (9, 4): 0x100, (-13, -17): 0x100, (-11, -9): 0x100, (-4, -12): 0x100, (8, -11): 0x100, (15, -11): 0x20100}
CLIP = ROCKS | {(hx + x - 2, hy + 2 - y): f for hx, hy in HOUSES + (MODEL,) for y, row in enumerate(WALLS) for x, f in enumerate(row)}
# what refuses a step by its direction: the flags of the tile stepped to, and of both tiles beside a diagonal step
REFUSES = {(0, 1): 0x12C0120, (1, 0): 0x12C0180, (0, -1): 0x12C0102, (-1, 0): 0x12C0108,
           (1, 1): 0x12C01E0, (1, -1): 0x12C0183, (-1, -1): 0x12C010E, (-1, 1): 0x12C0138}
WALK = ((0, -1), (-1, 0), (0, 1), (1, 0), (-1, -1), (-1, 1), (1, -1), (1, 1))  # the order a walk tries its steps in
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # move 1-8
DOORS = ((0, 2), (2, 0), (0, -2), (-2, 0))  # a house's barriers, from its middle
RING = tuple((x, y) for x in range(-2, 3) for y in range(-2, 3) if max(abs(x), abs(y)) == 2)
REACH = 10  # a spell's or a dark bow's reach, a tile more at a moving target
SPAN, EDGE = 17, 4  # the table holds a hunter this near a house, and the hunted this near
FAR = 16.0  # the ticks out of sight the table counts to
RISK = 0.2  # the weight of the hunter's best step in the table
CAUGHT = -4.0  # seen where no barrier is in reach, in the table's ticks
ENTER = 1.5  # the hunted passes a barrier when its best step is worth under this many ticks
CALM = 8.0  # and walks, its run energy restoring, while a walked step is worth this many
LEAVE = 6.0  # and comes out when the tile outside is worth this many
PACKET = 3  # charges a tick the stone gathers at a house
KITS = {
    1_000_000: ("1,99,1,99,99,52,99", "11235,10499,1712,2503,2497,7460,10828,10958,2550/1381,577,4093,4089,2414,4117,9731", "11229x32"),
    10_000_000: ("1,99,1,99,99,52,99", "9185,6524,6570,6585,13870,13873,7462,10828,10958,6733/6914,7399,4093,3755,2414,4117,9731,6731", "9244x210"),
    100_000_000: ("1,99,1,99,99,52,99", "11235,10499,6585,13870,13873,13876,7462,2577,6733/6914,13858,13861,13864,2414,6920,6889,6731", "11229x350"),
    None: ("99,99,99,99,99,99,99", "9185,10499,6585,13870,13873,13876,6733,2577,13736,16013", "9244x60"),
}


def cheb(a, b):
    return max(abs(a[0] - b[0]), abs(a[1] - b[1]))


def refused(x, y, dx, dy, also=0):
    """Whether the step from (x, y) by (dx, dy) is refused; `also` the flags that stop a projectile."""
    if dx and CLIP.get((x + dx, y), 0) & (REFUSES[dx, 0] | also):
        return True
    if dy and CLIP.get((x, y + dy), 0) & (REFUSES[0, dy] | also):
        return True
    return bool(dx and dy and CLIP.get((x + dx, y + dy), 0) & (REFUSES[dx, dy] | also))


@lru_cache(maxsize=1 << 17)
def sight(a, b):
    """Whether a shot from tile a reaches tile b, as the game draws a projectile's line: diagonal steps, then straight."""
    (x, y), (bx, by) = a, b
    while (x, y) != (bx, by):
        dx, dy = (bx > x) - (bx < x), (by > y) - (by < y)
        if refused(x, y, dx, dy, 0x20000):
            return False
        x, y = x + dx, y + dy
    return True


@lru_cache(maxsize=1 << 15)
def route(s, t):
    """The game's walk from tile s to tile t, breadth first: its tiles after s. A walk to a walled-in tile goes to
    the nearest tile it can reach, the game's way of measuring (a tile to the south-west counts nearer)."""
    back, queue, far = {s: None}, [s], cheb(s, t) + 4
    for x, y in queue:
        if (x, y) == t:
            break
        for dx, dy in WALK:
            to = (x + dx, y + dy)
            if to not in back and cheb(to, s) <= far and not refused(x, y, dx, dy):
                back[to] = (x, y)
                queue.append(to)
    else:
        cost = {}
        for q in queue:
            cost[q] = cost[back[q]] + 1 if back[q] else 0
        off = lambda v, w: w - v if v < w else v - w + 1  # noqa: E731
        t = min(queue, key=lambda q: (off(q[0], t[0]) ** 2 + off(q[1], t[1]) ** 2, cost[q], q))
    path = []
    while back[t]:
        path.append(t)
        t = back[t]
    return tuple(reversed(path))


def walk(at, to, steps):
    """Where a walk from `at` to a tile stands `steps` tiles on."""
    if cheb(at, to) <= 8 and any(cheb(at, h) <= 8 for h in HOUSES + (MODEL,)):
        return (route(at, to)[:steps] or (at,))[-1]
    for _ in range(steps):
        at = (at[0] + (to[0] > at[0]) - (to[0] < at[0]), at[1] + (to[1] > at[1]) - (to[1] < at[1]))
    return at


def land(at, move, steps):
    """Where a tick of move 1-8 from `at` ends, `steps` tiles on (two at a run)."""
    return walk(at, (at[0] + DIRS[move - 1][0], at[1] + DIRS[move - 1][1]), steps)


def within(a, b, reach):
    return (a[0] - b[0]) ** 2 + (a[1] - b[1]) ** 2 <= reach * reach


def toward(at, to, steps):
    """The move 1-8 that ends nearest a tile."""
    return min(range(1, 9), key=lambda m: cheb(land(at, m, steps), to))


def hiding():
    """The hunted's table at a house: for each tile it stands on (MINE) and each the hunter does (HIS), the ticks it
    can expect to stay out of the hunter's line if it steps there, by the hunter's reach. Worked back from the tiles
    in the hunter's line: a tile is worth a tick more than the best step from it, and a step is worth what the
    hunter's steps leave of it: its best one weighed RISK, the rest spread over its steps nearer the hunted."""
    mx, my = MODEL
    mine = [(x, y) for x in range(-EDGE, EDGE + 1) for y in range(-EDGE, EDGE + 1) if max(abs(x), abs(y)) >= 2]
    his = [(x, y) for x in range(-SPAN, SPAN + 1) for y in range(-SPAN, SPAN + 1) if max(abs(x), abs(y)) >= 2]
    at, to = {t: i for i, t in enumerate(mine)}, {t: i for i, t in enumerate(his)}

    def lands(i, m, move):  # a step off the table's tiles counts as none
        x, y = land((mx + m[0], my + m[1]), move, 2)
        return at.get((x - mx, y - my), i)

    def strides(h):  # where two steps take the hunter
        out = {h}
        for x, y in (h, *((h[0] + dx, h[1] + dy) for dx, dy in WALK if not refused(mx + h[0], my + h[1], dx, dy))):
            out |= {(x + dx, y + dy) for dx, dy in WALK if not refused(mx + x, my + y, dx, dy)}
        return [to[h]] + [to.get(t, to[h]) for t in out - {h}] + [to[h]] * (25 - len(out))

    mine_next = np.array([[i] + [lands(i, m, move) for move in range(1, 9)] for i, m in enumerate(mine)])
    his_next = np.array([strides(h) for h in his])
    home = np.array([to[m] for m in mine])
    walk_to = np.where(np.arange(len(his)) == home[:, None], 0, 99)  # the hunter's ticks to each of the hunted's tiles
    for _ in range(2 * SPAN):
        walk_to = np.minimum(walk_to, walk_to[:, his_next].min(2) + 1)
    nearer = walk_to[:, his_next] < walk_to[:, :, None]
    nearer[:, :, 0] |= ~nearer.any(2)
    caught = np.array([0.0 if min(cheb(m, d) for d in DOORS) <= 1 else CAUGHT for m in mine])[:, None]
    line = np.array([[sight((mx + h[0], my + h[1]), (mx + m[0], my + m[1])) for h in his] for m in mine])
    gap = np.array([[(h[0] - m[0]) ** 2 + (h[1] - m[1]) ** 2 for h in his] for m in mine])
    tables = {}
    for reach in (2, REACH + 1):
        seen = line & (gap <= reach * reach)
        worth = np.where(seen, caught, FAR)
        for _ in range(int(FAR)):
            left = worth[:, his_next]
            step = RISK * left.min(2) + (1 - RISK) * (left * nearer).sum(2) / nearer.sum(2)
            worth = np.where(seen, caught, np.minimum(FAR, 1 + step[mine_next].max(1)))
        tables[reach] = step
    return at, to, tables


MINE, HIS, HIDE = hiding()


class Bot:
    def __init__(self):
        self.house = None  # the house the hunted keeps to
        self.bow = self.armed = False  # whether the hunter has held a bow, and a bow or a staff
        self.going = False  # whether the hunted's last walk has tiles left
        self.hurry = True  # whether to run again once it can
        self.sat = 0  # ticks in a house
        self.cast = -9  # the tick of the hunter's last spell
        self.was = None  # where the hunted stood a tick ago

    def team(self, gold, levels, seats):
        stats, sets, ammo = KITS[gold]
        book = "ancient" if "/" in sets else "modern"
        return [f"stats={stats};sets={sets};items=;food=385x0;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=1;"
                f"mystic={int('/' in sets)};smite=0;ammo={ammo};runes=0;book={book};quests="]

    def step(self, view):
        s, o, g, mask = view.self, view.opponent, view.game, view.mask
        a = {}
        if g.playing < 0.5:
            self.house, self.was = None, None
            return a
        self.hurry = True
        me = (round(g.x * 48), round(g.y * 48))
        foe = (me[0] + round(o.dx * 48), me[1] + round(o.dy * 48)) if o.visible > 0.5 else None
        if g.hunted > 0.5:
            self.hunted(view, a, me, foe)
        else:
            self.hunter(view, a, me, foe)
        if "fog" not in a and mask["fog"][7] and s.running < 0.5 and self.hurry:
            a["fog"] = 7
        return a

    def pray(self, view, a, want):
        s, mask = view.self, view.mask
        on = 1 if s.protect_magic > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_melee > 0.5 else 0
        if want != on and (want == 0 or mask["prayer"][want]):
            a["prayer"] = want or 4

    # ---- the hunted ----

    def hunted(self, view, a, me, foe):
        s, o, g, mask = view.self, view.opponent, view.game, view.mask
        fog = mask["fog"]
        self.bow |= o.weapon_ranged > 0.5
        self.armed |= o.weapon_ranged > 0.5 or o.weapon_magic > 0.5
        self.pray(view, a, (2 if self.bow else 1 if self.armed else 3) if cheb(me, foe) <= REACH + 6 else 0)
        if fog[5] and s.hitpoints <= view.build.hitpoints - 15 / 99:
            a["fog"] = 5
        worth = HIDE[REACH + 1 if self.armed else 2]
        if g.in_house > 0.5:
            return self.inside(view, a, me, foe, worth)
        self.sat = 0
        if s.stone_worn < 0.5:
            if fog[2]:
                a["fog"] = 2
            elif fog[1]:
                a["fog"] = 1
            elif mask["move"][11]:
                a["move"] = 11
            return
        if self.house is None:  # the house the hunter is farthest from, for its own way there
            self.house = min(HOUSES, key=lambda h: cheb(me, h) - cheb(foe, h))
        hx, hy = self.house
        spot, him = MINE.get((me[0] - hx, me[1] - hy)), HIS.get((foe[0] - hx, foe[1] - hy))
        steps = 2 if s.running > 0.5 or fog[7] else 1
        held = s.frozen > 0 or not mask["move"][1]
        if spot is None and not held:  # on its way: to the tile of the house's ring worth most
            self.going = False
            post = max(((hx + x, hy + y) for x, y in RING),
                       key=lambda t: (worth[MINE[t[0] - hx, t[1] - hy], him] if him is not None else 0) - cheb(t, me) / 4)
            a["move"] = toward(me, post, steps)
            return
        if him is None or spot is None:  # the hunter far off, or frozen in the open: the orb if it is near
            if spot is None and fog[6] and cheb(foe, (0, 0)) >= 14 and cheb(me, foe) <= REACH + 2:
                a["fog"] = 6
            return
        # at the house: the step worth most, standing still when that is as good; a walk while a walk is worth enough
        stay = worth[spot, him] + 0.05 if held or not self.going else -9.0

        def choose(steps):
            best, most = 0, stay
            for move in range(1, 9):
                to = land(me, move, steps)
                k = MINE.get((to[0] - hx, to[1] - hy))
                if k is not None and to != me and worth[k, him] > most:
                    best, most = move, worth[k, him]
            return best, most

        best, most = (0, stay) if held else choose(steps)
        if steps == 2 and s.running < 0.5 and not held and choose(1)[1] >= CALM:
            (best, most), steps, self.hurry = choose(1), 1, False
        if most < ENTER and fog[3]:
            a["fog"] = 3
        elif most < ENTER and held and fog[6] and cheb(foe, (0, 0)) >= 14:
            a["fog"] = 6
        elif best:
            a["move"] = best
            self.going = len(route(me, (me[0] + DIRS[best - 1][0], me[1] + DIRS[best - 1][1]))) > steps
        else:
            self.going = False

    def inside(self, view, a, me, foe, worth):
        """In a house: out when the tile outside is worth it; by the portal once waiting for that has cost more than
        the portal's twentieth of the charges, later with the hunter at the Fist, where one warp in five lands."""
        s, g, fog = view.self, view.game, view.mask["fog"]
        hx, hy = self.house = min(HOUSES, key=lambda h: cheb(me, h))
        self.sat += 1
        self.going = False
        out, him = (3 * me[0] - 2 * hx, 3 * me[1] - 2 * hy), HIS.get((foe[0] - hx, foe[1] - hy))
        if s.frozen * 16 > max(0, cheb(foe, out) - REACH) / 2:  # a freeze outlasts the hunter's way here
            return
        if him is None or worth[MINE[out[0] - hx, out[1] - hy], him] >= LEAVE:
            if fog[3]:
                a["fog"] = 3
        elif fog[4] and self.sat * PACKET > g.my_charges * 5000 / 20 + (30 if cheb(foe, (0, 0)) < 12 else 0):
            a["fog"] = 4
            self.house, self.sat = None, 0

    # ---- the hunter ----

    def hunter(self, view, a, me, foe):
        s, o, g, b, mask = view.self, view.opponent, view.game, view.build, view.mask
        attack, mage = mask["attack"], mask["mage"]
        armed = foe and o.stone_worn < 0.5 and (o.weapon_magic > 0.5 or o.weapon_ranged > 0.5)
        self.pray(view, a, (1 if o.weapon_magic > 0.5 else 2) if armed and cheb(me, foe) <= REACH + 2 else 0)
        if s.hitpoints < 0.3 and mask["fog"][5]:
            a["fog"] = 5
        if foe is None:
            self.was = None
            if cheb(me, (0, 0)) > 2 and mask["move"][9]:
                a["move"] = 9
            return
        if mask["fog"][6] and g.round_two > 0.5 and cheb(me, (0, 0)) > 30:
            a["fog"] = 6
            return
        moved = (foe[0] - self.was[0], foe[1] - self.was[1]) if self.was else (0, 0)
        self.was = foe
        reach = REACH if attack[1] else 7
        if sight(me, foe) and within(me, foe, reach):
            magic = b.magic_hit_chance * b.magic_max_hit * (0.6 if o.protect_magic > 0.5 else 1)
            ranged = b.ranged_hit_chance * b.ranged_max_hit * (0.6 if o.protect_missiles > 0.5 else 1)
            freeze = attack[1] and mage[1] and o.frozen <= 0
            if attack[1] and (freeze or not attack[2] or (magic > ranged and view.tick - self.cast >= 5)):
                a["attack"], a["mage"] = 1, 1 if freeze or not mage[2] else 2
                self.cast = view.tick
            elif attack[2]:
                a["attack"] = 2
            return
        if o.frozen <= 0 and mask["move"][1]:
            steps = 2 if s.running > 0.5 or mask["fog"][7] else 1
            ahead = (foe[0] + moved[0], foe[1] + moved[1])
            spots = [(foe, 2), (ahead, 2)] + [((foe[0] + dx, foe[1] + dy), 1) for dx, dy in DIRS]

            def sees(to):
                return sum(w for t, w in spots if cheb(to, t) <= reach and sight(to, t))

            best = max(range(1, 9), key=lambda m: (sees(land(me, m, steps)), -cheb(land(me, m, steps), foe)))
            if sees(land(me, best, steps)) > sees(me):
                a["move"] = best
                return
        if attack[2]:
            a["attack"] = 2
        elif attack[1]:
            a["attack"], a["mage"] = 1, 1
        elif mask["move"][9]:
            a["move"] = toward(me, foe, 2)
