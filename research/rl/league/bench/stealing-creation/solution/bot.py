# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The stealing-creation baseline, held at 1000: a team of twenty in roles, as a strong team plays the game.

The team spends its levels itself (team, roster): workers at 80 in a gathering skill, the skill that makes its tool and
Runecrafting, some with Construction or Fletching; and six or seven fighters, melee, ranged and magic. At max levels two
seats are thieves. A team given other levels takes its roles from them (thief: 70 Thieving or more; fighter: 150 or more
over Attack, Strength and Defence; else gatherer).

The team's seats share one process, so they share what they see (TEAMS[made // 20]): the enemies any seat has in view
lately, the enemy the fighters last called, where a gatherer was attacked, the kilns, deposits and barriers seen, and
the kits on their way to the store.

- gatherers: the class of clay that pays most a tick from where they stand (its points, the odds with the tools they
  carry, the walk, the stock left), each at its own side of the deposit. Every pack, and the familiar's, is shaped at a
  kiln: tools first, then a pouch, their own dagger and body, barriers, kits for the store, and the rest into runes,
  which stack. The last load before the walk home is gear, worth the same on the table. An enemy that hits one is fought
  if it can fight, else it runs for the fog or home;
- the builders among them ring the kilns and the clay the team works or will next, never a poor deposit beside a better
  one, of the best clay their Construction works; three to six of them, drawn each game, are sappers: they carry two
  barriers at a time to what the enemy works and to the kilns and best clay of its half, all game, and work there behind
  them. The team passes its own barriers by their doors, and repairs them;
- fighters: a first kit of fragments, then the best of their own style that the store holds, or its class 5 of another
  while a teammate fights in theirs; what they wore goes back on the table. Rangers and mages shape arrows and runes of
  fragments before they run out and never swing a staff. They
  hunt enemies out of their base, the team's called target first, pray against its style while they fight, pick its
  pocket between swings, eat, drink, use the altar near by, bank what the fallen drop and break the enemy's barriers.
  Two of them sweep the far corners, where gatherers hide;
- thieves: walk to enemies carrying clay out of their base and pick their pockets, then shape the loot and bank it."""

import random

TEAMS = {}  # what each team's seats share: TEAMS[made // 20]
SLOTS = 39  # the players entry's slots, the other team's first
# make: 3 dagger, 4 bow, 5 arrows, 6 staff, 7-8 runes, 9-11 plate, 12-14 leather, 15-17 robes, 18 food, 19 potion, 20-23 the
# tools, 24 barrier, 25 pouch
GEAR = (1, 10, 11, 9, 4, 5, 12, 13, 14, 6, 7, 8, 15, 16, 17)
TOOLS = ((20, "pickaxe"), (21, "hatchet"), (22, "harpoon"), (23, "net"))
# a fighter's kit by style: dagger and plate; bow, arrows and leather; staff, runes and robes
KITS = ((3, 10, 11, 9), (5, 4, 13, 14, 12, 5, 5, 5), (7, 8, 6, 16, 7, 7, 17, 7, 8, 15, 7, 7, 7))
CASTS = ((94, 6, 6), (82, 3, 4), (70, 4, 6), (58, 2, 4), (0, 6, 1))  # a mage's best ice, or a wave, by Magic: elemental and catalytic runes a cast
STORE_KITS = ((3, 10), (4, 13, 5, 5, 5), (6, 16))  # what a worker shapes of one for the store: its weapon and the body
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # go 1-8
THIEVES, FIGHTERS = 2, 6
STYLES = {6000: (1, 4, 3), 8000: (1, 4, 2), 10000: (2, 3, 2), 41580: (1, 3, 3)}  # fighters by style: melee, ranged, magic
BESIDE = ((2, 3), (2, 4), (5, 3), (5, 4), (3, 2), (4, 2), (3, 5), (4, 5))  # a piece's tiles beside its kiln or deposit
DOORS = ((1, 3), (1, 4), (3, 1), (4, 1), (6, 3), (6, 4), (3, 6), (4, 6))  # a barrier ring's doors in its 8x8 piece
LOADS = (0, 1, 6, 12, 18, 24)  # what a familiar of each class carries
FOOD = 10  # food a fighter carries
EMPTY = "sets=;items=;food=385x0;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests="
# a loadout's skills: mining, woodcutting, fishing, hunter, smithing, crafting, fletching, cooking, herblore,
# runecrafting, construction, summoning, agility, thieving; here each tool's gathering skill and the skill that shapes it
TOOL_SKILLS = ((0, 4), (1, 4), (2, 5), (3, 5))
BANK = 1350  # runes a gatherer carries before the walk home pays; the cheapest team, short of gear, goes sooner
BANK_CHEAP = 1000
BANK_HUNTED = 700  # after an attack on it
RAID_MEMORY = 150  # ticks the team keeps off a deposit where a gatherer was attacked


def chance(tool: int, c: int) -> float:
    """A gather roll's odds (every fourth tick) with a tool of class [tool] at a deposit of class [c]."""
    return 1.0 if c == 1 else (0.06 if tool == 0 else min(1.0, (20 + 30 * tool // c) / 100))


def spend(levels: list, at: int, most: int, left: int) -> int:
    """Raise levels[at] toward [most] with what is [left]; what remains."""
    add = max(0, min(left, most - levels[at]))
    levels[at] += add
    return left - add


def worker(gather, extra, stats=()):
    """A worker's levels: its gathering skills, what shapes their tools, Runecrafting, and [extra] (skill: level)."""
    skills, st = [1] * 14, [1, 1, 1, 10, 1, 1, 1]
    for g in gather:
        skills[g] = skills[TOOL_SKILLS[g][1]] = 80
    skills[9] = 80
    for k, v in dict(extra).items():
        skills[k] = max(skills[k], v)
    for k, v in dict(stats).items():
        st[k] = v
    return {"role": "gatherer", "stats": st, "skills": skills}


def soldier(style, **levels):
    st = [1, 1, 1, 10, 1, 43, 1]
    for k, v in levels.items():
        st[("attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic").index(k)] = v
    return {"role": "fighter", "style": style, "stats": st, "skills": [1] * 14}


ROSTERS = {}


def roster(levels, seats=20):
    """Each seat's job at a total level: its role, style and levels."""
    if levels in ROSTERS and len(ROSTERS[levels]) == seats:
        return ROSTERS[levels]
    styles = STYLES.get(levels, (3, 2, 2))
    full = levels >= seats * 21 * 99
    out = []
    if full:
        for k in range(seats - sum(styles) - THIEVES):
            skills = [99] * 14
            pair = (0, 1) if k % 2 == 0 else (2, 3)
            for g in range(4):
                if g not in pair:
                    skills[g] = 1
            out.append({"role": "gatherer", "stats": [99] * 7, "skills": skills})
        out += [{"role": "thief", "stats": [99] * 7, "skills": [99] * 14} for _ in range(THIEVES)]
        for style, n in enumerate(styles):
            out += [{"role": "fighter", "style": style, "stats": [99] * 7, "skills": [99] * 14} for _ in range(n)]
        ROSTERS[levels] = out
        return out
    n = seats - sum(styles)
    for k in range(n):
        g = k % 4
        extra = {13: 22}
        if k < (4 if levels < 7000 else 8 if levels < 9000 else 12):
            extra[10] = 80
        if levels < 7000:
            gather = (g,)
            if k in (2, 5):
                extra[6] = 80
            if k in (3, 4, 6):
                extra[7] = 80
        else:
            gather = (g, g ^ 1)
            if k in (0, 1, 4, 5):
                gather = (g,)
            if k in (2, 3, 8):
                gather, extra[6] = (g,), 80
            if k in (6, 7, 9, 10):
                extra[7] = 80
            if levels >= 9000:
                extra[13] = 66
                extra[11] = 60
        out.append(worker(gather, extra))
    left = levels - sum(sum(j["stats"]) + sum(j["skills"]) for j in out)
    order = [st for st, m in enumerate(styles) for _ in range(m)]
    for i, style in enumerate(order):
        mine = left // (len(order) - i)
        j = soldier(style)
        st, sk = j["stats"], j["skills"]
        mine -= sum(st) + sum(sk)
        main = {0: ((2, 99), (0, 50)), 1: ((4, 99),), 2: ((6, 59),)}[style]
        for at, most in main:
            mine = spend(st, at, most, mine)
        mine = spend(st, 3, 60, mine)
        if levels >= 9000:
            mine = spend(sk, 13, 40, mine)
        share = mine // 2
        mine = mine - share + spend(st, 3, 99, share)
        mine = spend(st, 1, 75, mine)
        mine = spend(st, 3, 99, mine)
        mine = spend(st, 0 if style == 0 else 6 if style == 2 else 1, 99, mine)
        mine = spend(sk, 13, 60, mine)
        left -= sum(st) + sum(sk)
        out.append(j)
    for i, j in enumerate(out[:n]):  # what the fighters leave, on the workers' hitpoints
        left -= left // (n - i) - spend(j["stats"], 3, 99, left // (n - i))
    ROSTERS[levels] = out
    return out


class Bot:
    made = 0

    def __init__(self):
        self.crew = TEAMS.setdefault(Bot.made // 20, {"seats": {}, "roles": {}, "seen": {}, "call": None})
        self.seat = Bot.made % 20
        Bot.made += 1
        self.role = "-"
        self.last = None
        self.still = 0
        self.trail = {}
        self.attempt = None
        self.made_n = 0
        self.route_tick = 0
        self.skip = {}  # a mark it could not rob: the tick it may try again, by where it stood
        self.tries = 0
        self.home = False
        self.refit = False
        self.patrol = self.seat
        self.move_by = self.restock_by = self.next_drink = 0
        self.changed = False
        self.explore_by = 0  # a prospector's walk outwards ends
        self.tools = TOOLS  # the tools its gathering skills use
        self.cap = 5  # the best class of tool its skills shape
        self.style = None  # a fighter's: 0 melee, 1 ranged, 2 magic; None: by seat
        self.ready = self.fights = self.smith = False
        self.shaping = False  # at the kiln, or on its way, until the clay is shaped
        self.hunted = -1000  # the tick an enemy last hit it
        self.kit = []  # what is left to shape of a kit for the store
        self.own = []  # and of its own
        self.next_kit = 0
        self.haul = False  # a kit for the store in the pack
        self.hide_by = self.shape_by = 0
        self.goal = None  # where its own steps head (walk), for the barriers' doors
        self.con = self.summons = self.fletch = self.cook = 0  # its Construction, Summoning, Fletching and Cooking
        self.dug = 0  # the tick it last made barriers
        self.site = None  # the ring it carries its barriers to
        self.site_by = 0
        self.wall = self.beside = 0  # those barriers' class; the ticks it stood by the site with nothing raised
        self.spoilt = {}  # sites nothing could be raised at: until when
        self.geared = 0  # the class of its own gear
        self.crafts = False  # its Crafting shapes leather, robes and staffs
        self.batch = self.suit = 0  # gear made of its last load; the style that load began with
        self.takes = self.quivers = 0  # armour and arrows taken on this visit to the store
        self.asked = None  # a weapon asked of the table: its free slots, arrows, the tick and the style
        self.packed = 0  # the class of a weapon it holds until it has the ammunition
        self.pick = None  # that weapon's style
        self.holds = 0  # the style of the weapon it wears
        self.no_weapon = self.next_refit = 0  # when it may ask for a weapon, and come home for one, again
        self.spoils = False  # the fallen's things in the pack
        self.worn, self.wear_from = None, 0  # what its last wear left it with; no other before this tick
        self.place = None  # its tile at a deposit
        self.course, self.side, self.round_by = None, 1, 0  # a walk's goal and progress, the side it goes round by

    # ---- the team ----
    def team(self, gold, levels, seats):
        """The team's levels: workers, each its gathering skills and the skills that shape what it gathers, then thieves
        (at max levels) and fighters of the three styles."""
        return [self.text(j["stats"], j["skills"]) for j in roster(levels, seats)]

    @staticmethod
    def text(stats, skills):
        return "stats=" + ",".join(map(str, stats)) + ";" + EMPTY + ";skills=" + ",".join(map(str, skills))

    def assignment(self):
        # Work from the actual roster. The cheap teams have different numbers of specialists.
        return sum(role == self.role and seat < self.seat for seat, role in self.crew["roles"].items())

    def edge(self, lane):
        return (9, 86) if (lane % 2 == 0) == self.crew["blue"] else (86, 9)

    def report(self, s, sc):
        t = self.crew
        # At reset both teams are still at the camp. Their own deposit table is already in arena coordinates.
        t["blue"] = s.x + sc.table_dx < 0.75
        t["seats"][self.seat] = (round(s.level * 99), s.attack + s.strength + s.defence)
        jobs = roster(self.levels) if self.loadout and getattr(self, "levels", None) else None
        f = dict(x.split("=", 1) for x in self.loadout.split(";") if "=" in x) if self.loadout else {}
        mine = [[int(x) for x in f[k].split(",")] for k in ("stats", "skills")] if "skills" in f else None
        if jobs and self.seat < len(jobs) and (mine == [jobs[self.seat]["stats"], jobs[self.seat]["skills"]] or self.levels == 20 * 21 * 99):
            t["roles"][self.seat] = jobs[self.seat]["role"]
            self.style = jobs[self.seat].get("style")
        elif self.loadout and "skills=" in self.loadout:
            thieving, melee = mine[1][13], sum(mine[0][:3])
            t["roles"][self.seat] = "thief" if thieving >= 70 else "fighter" if melee >= 150 else "gatherer"
        elif len(t["seats"]) == 20 and not t["roles"]:
            seats = t["seats"]
            thieves = sorted((k for k in seats if seats[k][0] >= 80), key=lambda k: (-seats[k][0], seats[k][1]))[:THIEVES]
            rest = [k for k in seats if k not in thieves]
            fighters = sorted(rest, key=lambda k: (seats[k][0] >= 80, -seats[k][1]))[:FIGHTERS]
            for k in seats:
                t["roles"][k] = "thief" if k in thieves else "fighter" if k in fighters else "gatherer"

    def skills(self, s):
        """What its own levels make of it: its tools, the class its tool skill shapes, whether it fights and how."""
        self.ready = True
        self.crew.setdefault("con", {})[self.seat] = 99
        self.fights = s.attack + s.strength >= 1.2
        text = getattr(self, "loadout", None)
        magic = int(text.split("stats=")[1].split(";")[0].split(",")[6]) if text and "stats=" in text else 99
        self.cast = next(c[1:] for c in CASTS if magic >= c[0])
        if not text or "skills=" not in text:
            self.smith = self.crafts = True
            self.con = self.summons = self.fletch = 99
            return
        skills = [int(x) for x in text.split("skills=")[1].split(";")[0].split(",")]
        mine = sorted((k for k in range(4) if skills[k] >= 20), key=lambda k: -skills[k]) or list(range(4))
        self.tools = tuple(TOOLS[k] for k in mine)
        self.cap = min(min(5, skills[TOOL_SKILLS[k][1]] // 20 + 1) for k in mine)
        self.smith = skills[4] >= 60
        self.crafts = skills[5] >= 60
        self.fletch, self.cook, self.con, self.summons = skills[6], skills[7], skills[10], skills[11]
        self.crew["con"][self.seat] = self.con

    def see(self, view, tick):
        """Every enemy in view into the team's sightings, by where it stands."""
        s, pl = view.self, view.players
        seen = self.crew["seen"]
        for k in range(SLOTS):
            if pl[f"p{k}_present"] < 0.5 or pl[f"p{k}_enemy"] < 0.5:
                break
            if pl[f"p{k}_in_base"] > 0.5 or pl[f"p{k}_dying"] > 0.5:
                continue
            x, y = round((s.x + pl[f"p{k}_dx"]) * 64), round((s.y + pl[f"p{k}_dy"]) * 64)
            if seen.get((x, y), (-1,))[0] != tick and self.inside(x, y):
                self.tally("theirs", self.inside(x, y), tick)
            seen[(x, y)] = (tick, pl[f"p{k}_clay"])
        here = self.inside(round(s.x * 64), round(s.y * 64))
        if here and (s.gathering or s.at_kiln):
            self.tally("ours", here, tick)
        if tick % 10 == 0:
            for key in [k for k, v in seen.items() if v[0] < tick - 20]:
                del seen[key]
        self.chart(s, view.sc, tick)

    def tally(self, whose, p, tick):
        self.crew.setdefault(whose, {})[p] = (self.lately(whose, p, tick) + 1, tick)

    def lately(self, whose, p, tick):
        """The ticks a team's players have lately spent at piece p's kiln or deposit ("ours", "theirs"), halved every 100."""
        n, at = self.crew.get(whose, {}).get(p, (0, tick))
        return n * 0.5 ** ((tick - at) / 100)

    def chart(self, s, sc, tick):
        """The team's map: the kilns, the deposits in sight of a seat's skills and every barrier it knows, by the 8x8
        piece they stand in (a ring stands round the middle four by four of its piece)."""
        t = self.crew
        x, y = round(s.x * 64), round(s.y * 64)
        piece = lambda dx, dy: (round((s.x + dx) * 64) // 8, round((s.y + dy) * 64) // 8)
        t.setdefault("kilns", {})[piece(sc.kiln_dx, sc.kiln_dy)] = tick
        t["home"] = piece(sc.table_dx, sc.table_dy)
        deps = t.setdefault("deps", {})
        for c in range(1, 6):
            if sc[f"class{c}_present"]:
                deps[piece(sc[f"class{c}_dx"], sc[f"class{c}_dy"])] = (c, round(sc[f"class{c}_stock"] * 50), tick)
        bars = t.setdefault("bars", {})
        if sc.barrier_present:
            at, near = piece(sc.barrier_dx, sc.barrier_dy), sc.barrier_distance * 64
            for p in [p for p in bars if p != at and self.ring_away(p, x, y) < near - 0.5]:
                del bars[p]
            bars[at] = (sc.barrier_own > 0.5, sc.barrier_hp, round(sc.barrier_class * 5), tick)
        else:
            bars.clear()

    @staticmethod
    def ring_away(p, x, y):
        """The tiles from (x, y) to the nearest base of the ring in piece p."""
        rx, ry = x - 8 * p[0], y - 8 * p[1]
        if 1 <= rx <= 6 and 1 <= ry <= 6:
            return min(rx - 1, 6 - rx, ry - 1, 6 - ry)
        return max(1 - rx, rx - 6, 1 - ry, ry - 6)

    @staticmethod
    def inside(x, y):
        """The piece whose ring's ground (x, y) is, else None."""
        return (x // 8, y // 8) if 2 <= x % 8 <= 5 and 2 <= y % 8 <= 5 else None

    def far_side(self, p):
        """How far into the enemy's half piece p lies: under 0 its own half, over 0 the enemy's."""
        d = p[0] + p[1] - 11
        return d if self.crew.get("blue", True) else -d

    # ---- moving ----
    def walk(self, s, mask, tx, ty):
        """Keep a short memory of blocked steps and loops. Only use positions this seat has visited."""
        x, y = round(s.x * 64), round(s.y * 64)
        here = (x, y)
        tick = self.route_tick
        self.goal = (tx, ty)
        if self.attempt:
            start, step, when = self.attempt
            if start == here and tick == when + 1:
                self.trail[(here, step)] = tick + 20
        if len(self.trail) > 128:
            self.trail = {k: expiry for k, expiry in self.trail.items() if expiry > tick}
        self.trail[here] = tick + 18
        if here == (tx, ty):
            return {}
        # No nearer for a while: something it cannot see is in the way, so it goes round by one side, then the other.
        away = max(abs(tx - x), abs(ty - y))
        if self.course is None or max(abs(tx - self.course[0]), abs(ty - self.course[1])) > 6 or away < self.course[2]:
            self.course = [tx, ty, away, tick]
        elif tick > self.course[3] + 16:
            self.side, self.round_by = -self.side, tick + 14
            self.course[2:] = 99, tick + 14
        if tick < self.round_by:
            size = max(1, away)
            tx, ty = x - round(12 * self.side * (ty - y) / size), y + round(12 * self.side * (tx - x) / size)
            tx, ty = min(95, max(0, tx)), min(95, max(0, ty))
        choices = []
        bars, mine, theirs = self.crew.get("bars", {}), (x // 8, y // 8), (tx // 8, ty // 8)
        for offset in range(8):
            d = (self.seat + offset) % 8
            if not mask["go"][d + 1]:
                continue
            dx, dy = DIRS[d]
            at = (x + dx, y + dy)
            recent = max(0, self.trail.get(at, 0) - tick)
            blocked = self.trail.get((here, d), 0) > tick
            # Distance to the destination after a step, with a penalty for reversing back into a trap.
            cost = ((tx - at[0]) ** 2 + (ty - at[1]) ** 2) ** 0.5
            ring = (at[0] // 8, at[1] // 8)
            if ring in bars and ring not in (mine, theirs) and self.ring_away(ring, *at) <= 0:
                cost += 25  # a barrier's walls: round them
            choices.append((cost + recent + 50 * blocked, offset, d))
        if not choices:
            return {}
        chosen = min(choices)[2]
        self.attempt = (here, chosen, tick)
        return {"go": chosen + 1}

    def through_field(self, s, mask, out):
        """Through its base's force field when it is on the wrong side of it, else None."""
        if out == (s.in_base > 0.5):
            if mask["act"][8]:
                return {"act": 8}
            if mask["go"][17]:
                return {"go": 17}
            return {}
        return None

    def enemy_base(self):
        return (88, 88) if self.crew.get("blue", True) else (7, 7)

    # ---- the pieces of every role ----
    def eat(self, s, mask, at=0.5):
        return {"act": 4} if s.hitpoints < at and mask["act"][4] else None

    def kiln(self, s, mask, order):
        """At a kiln, shape one clay as [order] asks; else walk to the nearest kiln the other team has not ringed."""
        if s.at_kiln > 0.5:
            for k in order:
                if mask["make"][k]:
                    return {"make": k}
            return None
        bars, sites = self.crew.get("bars", {}), getattr(self, "sites", None)
        if bars and sites is not None:
            x, y = round(s.x * 64), round(s.y * 64)
            shut = lambda p: p in bars and not bars[p][0]
            if shut(((x + round(sites.kiln_dx * 64)) // 8, (y + round(sites.kiln_dy * 64)) // 8)):
                free = [p for p in self.crew["kilns"] if not shut(p)]
                if free:
                    p = min(free, key=lambda p: self.ring_away(p, x, y))
                    return self.walk(s, mask, 8 * p[0] + 1, 8 * p[1] + 3)
        return {"go": 15} if mask["go"][15] else None

    def bank(self, s, mask):
        """Home through the field and all but its tools (a fighter's: but its kit) onto the base's tables."""
        a = self.through_field(s, mask, False)
        if a is not None:
            return a
        drop = 2 if self.role == "fighter" else 3
        if mask["act"][drop]:
            return {"act": drop}
        if s.at_table and self.still >= 3 and not self.clay(s):
            self.home = False
            return self.through_field(s, mask, True) or {}
        if mask["act"][9]:
            return {"act": 9}
        return {"go": 16} if mask["go"][16] else {}

    def clay(self, s):
        return round(sum(s[f"clay{c}"] for c in range(1, 6)) * 28)

    def runes(self, s):
        return round((s.elemental + s.catalytic) * 300)

    def closing(self, s, sc):
        """The ticks left once the walk home and the tables are paid for."""
        return s.time_left * 2000 - 22 - sc.table_distance * 48

    def trip(self, s, sc, mask, clay):
        """A gatherer's errands, None while it gathers: its clay to the kiln when the pack (and its familiar's) is full, a
        better tool is in it or the clock runs out (tools first, then its own gear, barriers, a kit for the store, the rest
        into runes); its runes home when they are worth the walk, an enemy has been at it, the store waits for its kit or
        the clock runs out."""
        tick, runes = self.route_tick, self.runes(s)
        bank = BANK_CHEAP if (getattr(self, "levels", None) or 9999) < 7000 else BANK
        closing = self.closing(s, sc)
        load = round(s.familiar_load * 24) if s.familiar > 0.5 else 0
        if s.free >= 1:  # a death emptied the pack
            self.home = self.haul = False
            self.kit, self.own = [], []
            self.geared = self.batch = 0
        if (clay or runes) and closing <= 0:
            self.home = True
        elif not clay and (not load or s.free <= 0) and (s.free <= 0 or self.batch > 4 or runes >= (BANK_HUNTED if tick - self.hunted < 100 else bank) or (runes >= bank // 2 and sc.table_distance * 64 <= 18)):
            self.home = True
        tool = min(round(s[col] * 5) for _, col in self.tools)
        best = max((c for c in range(1, 6) if s[f"clay{c}"] > 0), default=0)
        near = sc.kiln_distance * 64
        if self.home and not self.shaping:
            a = self.bank(s, mask)
            if a.get("act") in (2, 3, 9):
                if self.haul and self.seat in self.crew.get("kit_by", {}):
                    self.crew["kits"][self.crew["kit_by"].pop(self.seat)[0]] += 1
                if self.batch and self.crafts:
                    self.crew.setdefault("kits", {0: 0, 1: 0, 2: 0})[2] += 1
                self.batch = 0
                self.home = self.haul = False
            return a
        if s.free <= 0 and mask["act"][31] and LOADS[round(s.familiar_class * 5)] - load >= 5 and closing > near + 2 * clay + 60 and not self.shaping:
            return {"act": 31}  # the familiar carries the first of it
        if clay and not self.shaping:
            # Fragments enough for the first tools and a stack of runes; later the first clay of a better class.
            upgrade = min(best, self.cap) > tool and round(s[f"clay{best}"] * 28) >= (14 if tool == 0 else len(self.tools)) and s.time_left > 0.1
            last = closing < near * 0.75 + clay + load + 6  # no time for another: shape what it has while the kiln can be reached
            load_up = (self.sapper() and s.barriers * 28 < 3.5 and self.con >= 20 * (best - 1) and best >= 3 and round(s[f"clay{best}"] * 28) >= 12
                       and tick < 1750 and self.next_site(s, tick) is not None)
            self.shaping = s.free <= 0 or upgrade or load_up or (last and closing > near * 0.6 + clay)
            self.shape_by = tick + 30 + near
        if not clay:
            if self.shaping and load and mask["act"][34]:
                return {"act": 34}
            self.shaping = False
        if not self.shaping:
            return None
        if s.in_base > 0.5:
            return self.through_field(s, mask, True)
        order = [k for k, col in self.tools if round(s[col] * 5) < min(best, self.cap)]
        if s.at_kiln > 0.5 and not order:
            order = [18] if self.sapper() and s.hitpoints < 0.7 and round(s.food * 28) < 3 and mask["make"][18] else self.pouch(s, best, tick) + self.own_kit(s, best) or self.barriers(s, sc, clay, tick) or self.store_kit(s, sc, best, clay, tick)
        if s.at_kiln > 0.5 and not order and tick < 1800 and runes + 15 * (clay + load) >= (bank // 2 if self.fletch >= 60 and not self.fights else bank) and best >= 2:
            # Its last load before the walk home is gear: worth the same on the table, and the fighters wear it.
            order = self.gear_for(s)
        got = self.kiln(s, mask, order + [7] + list(GEAR) + [18, 19])
        if got is None or (tick > self.shape_by and not s.at_kiln):  # nothing its skills shape of this clay, or no way there
            self.shaping, self.home = False, True
            return self.bank(s, mask)
        if got.get("make") in GEAR and got["make"] not in (7, 8):
            self.batch += 1
            self.haul = self.haul or not (self.own or self.shaping and got["make"] in self.own)
        if got.get("make") in self.own:
            self.own.remove(got["make"])
        elif got.get("make") in self.kit:
            self.kit.remove(got["make"])
            self.haul = True
            if not self.kit:
                self.home = True  # the fighters wait for it
        return got

    def gear_for(self, s):
        """The next piece of a full set of a style its skills shape, a set a style in turn."""
        if self.fletch >= 60 and not self.fights:  # the team's fletchers keep its rangers in bows and arrows
            return [(4, 5, 5, 5, 13, 5, 5, 5)[self.batch % 8]]
        sets = ([(3, 10, 18, 11, 9, 18, 19, 18, 18)] if self.smith else []) + ([(4, 5, 5, 13, 5, 18, 14, 12, 5, 18)] if self.crafts and self.fletch >= 60 else []) + ([(6, 16, 18, 17, 15, 18, 19, 18)] if self.crafts else [])
        if not sets:
            return []
        if self.cook >= 80 and not self.fights and self.batch % 4:  # the team's cooks: three of four are food
            return [18]
        if not self.batch:
            self.suit = self.crew["suits"] = self.crew.get("suits", -1) + 1
        turn = [sets[(self.suit + i) % len(sets)] for i in range(len(sets))]
        order = [q[0] for q in turn] + [k for q in turn for k in q[1:]]  # its weapons first, of its best clay
        return [order[self.batch % len(order)]]

    def pouch(self, s, best, tick):
        """A pouch for the familiar it lacks: of the class its Summoning works, or of what it has once that takes long."""
        if s.familiar > 0.5 or s.pouch > 0:
            return []
        return [25] if best >= min(5, self.summons // 20 + 1) or tick > 130 or self.role == "fighter" else []

    def own_kit(self, s, best):
        """Its own gear, once a life and again for clay of class 4 or 5: a dagger and plate, all of it when it can fight; a
        crafter's body is leather."""
        if self.role != "gatherer":
            return []
        if best > self.geared and (self.geared == 0 or best >= 4):
            first, self.geared = self.geared == 0 and best < 4, best
            if self.smith or first:
                self.own = list(KITS[0]) if self.fights and best >= 4 else [3, 10]
            else:
                self.own = [13]
        return list(self.own)

    def store_kit(self, s, sc, best, clay, tick):
        """A weapon and a body of class 4 or 5 for the store, of the style it is shortest of that this worker's skills
        shape: one kit a style on its way at a time."""
        t = self.crew
        if self.kit:
            return list(self.kit)
        if self.haul or self.sapper() or best < (2 if tick < 400 else 3) or tick < self.next_kit or s.time_left < 0.12:
            return []
        on_way = t.setdefault("kit_by", {})
        have = {0: (sc.store_melee_weapon, sc.store_melee_armour), 1: (sc.store_bow, sc.store_ranger_armour), 2: (sc.store_mage_weapon, sc.store_mage_armour)}
        can = {0: self.smith, 1: self.crafts and self.fletch >= 60, 2: self.crafts}
        stock = t.setdefault("kits", {0: 0, 1: 0, 2: 0})
        for k in stock:
            if min(have[k]) * 5 < 2.5:
                stock[k] = 0
        styles = [k for k in range(3) if can[k] and stock[k] + sum(1 for q, by in on_way.values() if q == k and by > tick) < (3, 2, 2)[k]]
        if styles:
            k = min(styles, key=lambda k: (stock[k] + sum(1 for q, by in on_way.values() if q == k and by > tick), k))
            on_way[self.seat], self.next_kit = (k, tick + 90), tick + 60
            self.kit = list(STORE_KITS[k])
            if len(self.kit) > clay:
                self.kit = []
        return list(self.kit)

    # ---- barriers ----
    def plan(self):
        """The team's own way with its barriers this game, drawn from the arena and its side: how many of its builders are
        sappers, the flank they lean to and how it ranks the sites."""
        t = self.crew
        if "draw" not in t:
            sites = sorted(t.get("kilns", {})) + sorted((p, c) for p, (c, *_) in t.get("deps", {}).items())
            draw = random.Random(f"{t.get('blue')} {sites}")
            builders = sorted((-self.crew["con"].get(k, 0), draw.random(), k) for k, role in t["roles"].items() if role == "gatherer")
            t["sappers"] = {k for *_, k in builders[:draw.choice((3, 4, 4, 5)) + (len(builders) < 12)]}
            t["draw"], t["flank"], t["taste"] = draw.random(), draw.choice((-1, 0, 1)), {}

    def outclassed(self, p):
        """Better clay than piece p's lies near it, not shut by the other team: nobody works p while it lasts."""
        t = self.crew
        return any(c > t["deps"][p][0] and stock >= 100 and max(abs(q[0] - p[0]), abs(q[1] - p[1])) <= 3 and t["bars"].get(q, (True,))[0]
                   for q, (c, stock, _) in t["deps"].items())

    def reasons(self, p, tick):
        """What a barrier round piece p is worth to those who hold it (the kilns and the deposits the team works, or will
        next: the best clay near by) and to those who shut the other team out of it (what it works, and the kilns and
        richest clay of its half)."""
        t = self.crew
        kiln = p in t.get("kilns", {})
        c, stock, _ = (5, 999, 0) if kiln else t.get("deps", {}).get(p, (0, 0, 0))
        if p in t.get("bars", {}) or c < 2 or stock < 40 or tick > (1900 if kiln else 1870):
            return 0, 0
        far, ours, theirs = self.far_side(p), self.lately("ours", p, tick), self.lately("theirs", p, tick)
        better = not kiln and self.outclassed(p)
        hold = shut = 0
        if ours >= (5 if kiln else 60 if better else 15) or not better and far <= 1 and max(abs(p[0] - t["home"][0]), abs(p[1] - t["home"][1])) <= (7 if c >= 3 else 5):
            hold = c + min(8, ours / 20) + 2 * kiln
        if c >= 3 and (theirs >= 10 and theirs > ours or far >= 3 and (c >= 4 or not better or tick > 900)):  # late, what it turns to next too
            shut = c + min(8, theirs / 15)
        return hold, shut

    def ring_worth(self, p, tick):
        return max(self.reasons(p, tick))

    def sapper(self):
        return self.seat in self.crew.get("sappers", ())

    def barriers(self, s, sc, clay, tick):
        """The four pieces of a barrier, a sapper's eight, while a site is worth one: the ring round this kiln at once, the
        rest for the best site it can carry them to."""
        have, need = round(s.barriers * 28), 8 if self.sapper() or tick < 150 else 4
        if have >= need or self.role != "gatherer" or s.time_left < 0.05:
            return []
        if self.dug and have:
            return [24]
        self.dug = 0
        able = [c for c in range(1, 6) if s[f"clay{c}"] > 0 and self.con >= (20 * (c - 1) or 1)]
        if not able or round(s[f"clay{max(able)}"] * 28) < need + 2 - have:
            return []
        self.wall = max(able)
        if tick > 200 and self.wall < 3 and self.sapper():
            return []  # it waits for clay that makes a barrier worth breaking
        p = self.next_site(s, tick)
        if p is None and (self.wall < 3 or tick > 1700 or self.sapper()):
            return []
        self.site, self.site_by, self.dug = p, tick + 130, tick  # good ones without a site are spares for the next that falls
        if p:
            self.crew.setdefault("ringing", {})[p] = (self.seat, tick)
        return [24]

    def next_site(self, s, tick):
        """The site it carries its barriers to: a sapper's one that shuts the other team out, deep in its half; another
        builder's one its own team holds, near by."""
        t = self.crew
        self.plan()
        x, y = round(s.x * 64), round(s.y * 64)
        best, top = None, 0
        for p in set(t.get("kilns", {})) | set(t.get("deps", {})):
            seat, when = t.get("ringing", {}).get(p, (None, -1000))
            if seat not in (None, self.seat) and when > tick - 110 or self.spoilt.get(p, -1) > tick:
                continue
            hold, shut = self.reasons(p, tick)
            away, far = max(0, self.ring_away(p, x, y)), self.far_side(p)
            if p not in t["taste"]:
                t["taste"][p] = 12 * random.Random(f"{t['draw']} {p}").random()
            taste = t["taste"][p]
            if self.sapper() and shut:
                w = shut * 6 + 40 + far * 4 + 3 * t["flank"] * (p[0] - p[1]) + taste - away * 0.5
            elif hold:
                w = hold * 6 + taste - away * 0.6
            else:
                continue
            if w > top:
                best, top = p, w
        return best

    def carry_barriers(self, s, sc, mask):
        """Barriers in the pack: up where it stands when the place is worth one, else on to their site; None when done."""
        tick = self.route_tick
        x, y = round(s.x * 64), round(s.y * 64)
        if s.in_base or round(s.barriers * 28) < 4:
            return None
        here = (x // 8, y // 8)
        if mask["act"][25] and (here == self.site or self.reasons(here, tick)[1] or not self.sapper() and self.ring_worth(here, tick)):
            self.dug = 0
            return {"act": 25}
        if self.site is None or not self.ring_worth(self.site, tick) and self.site not in self.crew.get("kilns", {}) or self.site in self.crew["bars"] or tick > self.site_by:
            self.site = self.next_site(s, tick) if (tick + self.seat) % 5 == 0 else None
            self.site_by = tick + 110
            if self.site is None:
                return None
        self.crew.setdefault("ringing", {})[self.site] = (self.seat, tick)
        self.beside = self.beside + 1 if self.ring_away(self.site, x, y) <= 1 else 0
        if self.beside > 5:  # nothing can be raised here
            self.spoilt[self.site], self.beside, self.site = tick + 300, 0, None
            return None
        px, py = self.site
        if sc.ring_present and ((x + round(sc.ring_dx * 64)) // 8, (y + round(sc.ring_dy * 64)) // 8) == self.site and mask["go"][22] and self.still < 4:
            return {"go": 22}
        gates = [(8 * px + a, 8 * py + b) for a, b in DOORS]
        return self.walk(s, mask, *min(gates, key=lambda g: max(abs(g[0] - x), abs(g[1] - y))))

    def doors(self, a, view):
        """Its team's barriers are passed by their doors: out of the ring it stands in, or into the one it walks to. A ring
        of the other team's round it is broken."""
        s, sc, mask, bars = view.self, view.sc, view.mask, self.crew.get("bars", {})
        go = a.get("go", 0)
        if not bars or s.in_base or not (go or a.get("fight")) or a.get("act"):
            return a
        x, y = round(s.x * 64), round(s.y * 64)
        name = {10: "class1", 11: "class2", 12: "class3", 13: "class4", 14: "class5", 15: "kiln", 18: "clay", 19: "fog", 21: "altar", 22: "ring", 23: "barrier"}.get(go)
        if name:
            to = (x + round(sc[name + "_dx"] * 64), y + round(sc[name + "_dy"] * 64))
        elif 1 <= go <= 8:
            to = self.goal if self.goal else (x, y)
        elif go in (16, 17):
            to = (0, 0)
        else:
            k = next((k for k in self.foe_slots(view.players) if view.players[f"p{k}_focus"] > 0.5), None)
            if k is None:
                return a
            to = (x + round(view.players[f"p{k}_dx"] * 64), y + round(view.players[f"p{k}_dy"] * 64))
        at, ring = self.inside(x, y), self.inside(*to)
        keep = {k: v for k, v in a.items() if k in ("prayer", "target")}
        if at in bars:
            if ring == at and go != 23:
                return a
            if bars[at][0]:
                return dict(keep, act=27) if mask["act"][27] else a
            if mask["act"][28]:
                return keep if s.bashing else dict(keep, act=28)
        elif ring in bars and bars[ring][0] and mask["act"][27] and self.ring_away(ring, x, y) <= 1:
            return dict(keep, act=27)
        return a

    def shape_order(self, s):
        """What a thief's pack is shaped into: a pouch, food, a potion, then gear for the store."""
        order = [25] if s.familiar < 0.5 and s.pouch <= 0 else []
        if round(s.food * 28) < 2:
            order.append(18)
        if s.potions <= 0:
            order.append(19)
        self.made_n += 1
        g = GEAR[self.made_n % len(GEAR):] + GEAR[:self.made_n % len(GEAR)]
        return order + [7] + list(g) + [18, 19, 4, 6, 3, 2]

    def foe_slots(self, pl):
        for k in range(SLOTS):
            if pl[f"p{k}_present"] < 0.5 or pl[f"p{k}_enemy"] < 0.5:
                return
            yield k

    def attackers(self, pl):
        return [k for k in self.foe_slots(pl) if pl[f"p{k}_attacking_me"] > 0.5 and pl[f"p{k}_dying"] < 0.5]

    def strike(self, pl, mask, k, a):
        """Slot k as the focus and an attack on it, praying against its style."""
        if pl[f"p{k}_distance"] == 0:
            # The target is underfoot. Spread the team out instead of swinging into the stack.
            for offset in range(8):
                go = 1 + (self.seat + self.still + offset) % 8
                if mask["go"][go]:
                    return {"go": go}
        if pl[f"p{k}_focus"] < 0.5:
            if mask["target"][k + 1]:
                a["target"] = k + 1
            a["fight"] = 1  # the focus is set before the swing
            return a
        style = max(range(3), key=lambda i: pl[f"p{k}_weapon_{('melee', 'ranged', 'magic')[i]}"])
        pray = (3, 2, 1)[style]
        if pl[f"p{k}_weapon_class"] > 0 and mask["prayer"][pray]:
            a["prayer"] = pray
        if mask["fight"][2]:
            a["fight"] = 2
        elif mask["fight"][1]:
            a["fight"] = 1
        if mask["act"][29] and pl[f"p{k}_clay"] > 0:
            a["act"] = 29  # its pocket between swings
        return a

    # ---- the roles ----
    def gatherer(self, view, a):
        s, sc, pl, mask = view.self, view.sc, view.players, view.mask
        tick = self.route_tick
        clay = self.clay(s)
        hit = self.attackers(pl)
        here = (round(s.x * 64), round(s.y * 64))
        bars = self.crew.get("bars", {})
        walled = self.inside(*here) in bars and bars[self.inside(*here)][0]  # behind its own barrier: they cannot follow
        if hit and walled and s.hitpoints > 0.4:
            hit = []
        if hit:
            self.hunted = tick
            self.crew.setdefault("raids", {})[(here[0] // 8, here[1] // 8)] = tick
            if self.fights and s.weapon_class > 0 and s.hitpoints > 0.3:
                return self.strike(pl, mask, min(hit, key=lambda k: pl[f"p{k}_hitpoints"]), a)
            style = max(range(3), key=lambda i: sum(pl[f"p{k}_weapon_{('melee', 'ranged', 'magic')[i]}"] for k in hit))
            if mask["prayer"][(3, 2, 1)[style]]:
                a["prayer"] = (3, 2, 1)[style]
            # No weapon to answer with: the fog hides it, else its runes are safest at home.
            if s.in_base < 0.5 and mask["act"][22]:
                self.hide_by = tick + 14
                return dict(a, act=22)
            if s.in_base < 0.5 and sc.fog_present > 0.5 and sc.fog_distance * 64 <= 7 and mask["go"][19]:
                return dict(a, go=19)
            if self.runes(s) >= 150 or clay >= 8:
                self.home, self.shaping = True, False
                return dict(self.bank(s, mask), **a)
        elif s.in_fog > 0.5 and tick < self.hide_by:
            return a
        thief = next((k for k in self.foe_slots(pl) if pl[f"p{k}_distance"] * 64 <= 1.5 and pl[f"p{k}_in_base"] < 0.5
                      and pl[f"p{k}_dying"] < 0.5), None)
        if thief is not None and self.fights and s.weapon_class > 0:
            return self.strike(pl, mask, thief, a)
        if not self.shaping or here[0] // 8 == round((s.x + sc.kiln_dx) * 64) // 8 and here[1] // 8 == round((s.y + sc.kiln_dy) * 64) // 8:
            late = self.home and (tick - self.hunted < 60 or self.closing(s, sc) < 60)  # else they go up before the walk home
            ring = self.carry_barriers(s, sc, mask) if not late else None
            if ring is not None and (not self.shaping or ring.get("act")):
                return ring
        trip = self.trip(s, sc, mask, clay)
        if trip is not None:
            return trip
        if not s.in_base:
            self.takes = 0
        elif self.sapper() and mask["act"][21] and round(s.food * 28) < (3 if s.hitpoints > 0.6 else 6) and s.free * 28 > 6 and self.takes < 8:
            self.takes += 1
            return {"act": 21}  # food for the far side
        a2 = self.through_field(s, mask, True)
        if a2 is not None:
            return a2
        if s.gathering > 0.5:
            return a
        # A pair of prospectors work outwards after gearing up, then mine the best nearby class.
        lane = self.assignment()
        if lane < 2 and self.route_tick > 100 and not clay and s.time_left > 0.09:
            if self.route_tick >= self.explore_by + 155:
                self.explore_by = self.route_tick + 56
            if self.route_tick < self.explore_by:
                tx, ty = self.edge(lane)
                if max(abs(s.x*64-tx), abs(s.y*64-ty)) > 10:
                    return self.walk(s, mask, tx, ty)
                self.explore_by = self.route_tick
        c = self.pick_class(s, sc, mask)
        if c is None:
            return a
        at = self.stand(s, sc, mask, c)
        if at is not None:
            return at
        if s.at_deposit > 0.5 and mask["act"][1] and sc[f"class{c}_distance"] * 64 <= 2.5:
            return {"act": 1}
        return {"go": 9 + c}

    def stand(self, s, sc, mask, c):
        """Its own tile at the deposit, of the four on the side it comes from: the workers of one deposit stand round it."""
        x, y = round(s.x * 64), round(s.y * 64)
        p = (x + round(sc[f"class{c}_dx"] * 64)) // 8, (y + round(sc[f"class{c}_dy"] * 64)) // 8
        if self.ring_away(p, x, y) > 1:
            self.place = None
            return None
        if self.place is None or self.place[0] != p:
            tiles = sorted(((8 * p[0] + a, 8 * p[1] + b) for a, b in BESIDE), key=lambda t: (t[0] - x) ** 2 + (t[1] - y) ** 2)
            self.place = (p, tiles[self.seat % 4], self.route_tick + 9)
        _, tile, by = self.place
        if (x, y) == tile or self.route_tick > by or self.still >= 2 or p in self.crew.get("bars", {}) and self.inside(x, y) != p:
            return None
        return self.walk(s, mask, *tile)

    def pick_class(self, s, sc, mask):
        """The class of clay that pays most a tick from here: its points, the odds with its tools, the walk."""
        tool = min(round(s[col] * 5) for _, col in self.tools)
        free = max(1, round(s.free * 28))
        best, rate = None, 0.0
        claims = self.crew.setdefault("claims", {})
        raids = self.crew.setdefault("raids", {})
        kiln = (sc.kiln_dx, sc.kiln_dy)
        home = max(abs(kiln[0] - sc.table_dx), abs(kiln[1] - sc.table_dy)) * 32
        for c in range(1, 6):
            if sc[f"class{c}_present"] < 0.5 or not mask["go"][9 + c]:
                continue
            # The first clay of a class above its tools shapes better ones, so it works the rest with those.
            with_tool = max(tool, min(c, self.cap)) if tool else 0
            per = 4 / chance(with_tool, c) if c > 1 else 1.0
            dx, dy = sc[f"class{c}_dx"], sc[f"class{c}_dy"]
            tile = (round((s.x + dx) * 64), round((s.y + dy) * 64))
            ring = self.crew.get("bars", {}).get((tile[0] // 8, tile[1] // 8))
            if ring and not ring[0] and self.inside(round(s.x * 64), round(s.y * 64)) != (tile[0] // 8, tile[1] // 8):
                continue  # the other team's barrier stands round it
            others = sum(1 for seat, (spot, tick) in claims.items()
                         if seat != self.seat and tile == spot and tick >= self.route_tick - 8)
            n = min(free, sc[f"class{c}_stock"] * 50 / (1 + others))
            # Estimate the full trip via the visible kiln and our table, in running ticks.
            walk = sc[f"class{c}_distance"] * 32
            back = max(abs(dx - kiln[0]), abs(dy - kiln[1])) * 32 + home
            r = 60 * c * n / (walk + n * (per + 1) + back)
            if raids.get((tile[0] // 8, tile[1] // 8), -1000) > self.route_tick - RAID_MEMORY:
                r *= 0.4 if not ring else 0.8
            if r > rate:
                best, rate = c, r
                claims[self.seat] = (tile, self.route_tick)
        return best

    def thief(self, view, a, tick):
        s, pl, mask = view.self, view.players, view.mask
        clay = self.clay(s)
        if s.free * 28 <= 1 or clay >= 14 or ((clay or self.runes(s)) and self.closing(s, view.sc) <= 0):
            self.home = True
        elif s.free >= 1 and not clay:
            self.home = False
        if self.home:
            if clay > 0 and s.time_left >= 0.06 and s.in_base < 0.5:
                got = self.kiln(s, mask, self.shape_order(s))
                if got:
                    return got
            got = self.bank(s, mask)
            if got.get("act") in (2, 3, 9):
                self.home = False
            return got
        a2 = self.through_field(s, mask, True)
        if a2 is not None:
            return a2
        if self.attackers(pl) and s.hitpoints < 0.5:
            return self.bank(s, mask)
        here = (round(s.x * 64), round(s.y * 64))
        marks = [k for k in self.foe_slots(pl) if pl[f"p{k}_clay"] > 0 and pl[f"p{k}_in_base"] < 0.5 and pl[f"p{k}_dying"] < 0.5
                 and pl[f"p{k}_in_fog"] < 0.5 and self.skip.get(self.spot(s, pl, k), -1) < tick]
        if marks:
            k = min(marks, key=lambda k: pl[f"p{k}_distance"] - pl[f"p{k}_clay"] * 0.2)
            if pl[f"p{k}_focus"] < 0.5:
                a["target"] = k + 1
                return a
            if pl[f"p{k}_distance"] * 64 <= 1.5:
                if mask["act"][29]:
                    self.tries += 1
                    if self.tries >= 5:
                        self.skip[self.spot(s, pl, k)] = tick + 30
                        self.tries = 0
                    return {"act": 29}
                self.tries += 1
                if self.tries > 4:  # its Thieving too low for this one, or it fights: another
                    self.skip[self.spot(s, pl, k)] = tick + 30
                    self.tries = 0
            return {"go": 9} if mask["go"][9] else a
        loot = self.loot(s, view.sc, mask)
        if loot:
            return loot
        return self.roam(s, mask, tick, here, carriers=True)

    def spot(self, s, pl, k):
        return (round((s.x + pl[f"p{k}_dx"]) * 64) // 4, round((s.y + pl[f"p{k}_dy"]) * 64) // 4)

    def roam(self, s, mask, tick, here, carriers):
        """Toward the nearest enemy a seat of the team saw lately (carrying clay first), else the enemy's base."""
        lane = self.assignment()
        if lane < 2 and (tick + 43 * lane) % 240 < 156:
            # Local enemies still take priority. Don't drag both scouts into every mid-field call.
            x, y = self.edge(lane)
            y = 87 if y > 48 else 8  # the lane between two rows of barriers
            # To and fro along the edge and into its corner, where gatherers hide.
            leg = tick % 104
            shift = max(-4, min(38, abs(leg - 52) - 9))
            if max(abs(here[0]-x), abs(here[1]-y)) > 42:
                shift = 0
            return self.walk(s, mask, x + (shift if x < 48 else -shift), y)
        seen = self.crew["seen"]
        pts = [(p, v) for p, v in seen.items() if v[0] >= tick - 15 and (v[1] > 0 or not carriers)]
        if not pts and carriers:
            pts = [(p, v) for p, v in seen.items() if v[0] >= tick - 15]
        call = self.crew["call"]
        if call and not carriers and tick - call[0] <= 5:
            return self.walk(s, mask, *map(round, call[1]))
        if pts:
            p = min(pts, key=lambda pv: (tick - pv[1][0]) * 4 + max(abs(pv[0][0] - here[0]), abs(pv[0][1] - here[1])))[0]
            return self.walk(s, mask, *p)
        # Hold a destination long enough to reach the remote deposits. Stagger patrols by seat.
        route = [(84, 74), (82, 42), (88, 8), (54, 18), (44, 48), (12, 86), (50, 82), (71, 68)]
        if not self.crew.get("blue", True):
            route = [(95-x, 95-y) for x,y in route]
        goal = route[self.patrol % len(route)]
        if self.move_by == 0:
            self.move_by = tick + 62
        if tick >= self.move_by or max(abs(goal[0]-here[0]), abs(goal[1]-here[1])) <= 4:
            self.patrol += 1
            self.move_by = tick + 62
            goal = route[self.patrol % len(route)]
        return self.walk(s, mask, *goal)

    def ammo(self, s):
        """The shots or casts it carries: a ranger's arrows, a mage's runes over its spell's (the most a spell takes)."""
        style = self.fights_as(s)
        if style == 1:
            return round(s.arrows * 300)
        if style == 2:
            return min(round(s.elemental * 300) // self.cast[0], round(s.catalytic * 300) // self.cast[1])
        return 99

    def fights_as(self, s):
        """The style of the weapon it holds for its ammunition, else of the one it wears, else its own."""
        if self.packed and self.pick is not None:
            return self.pick
        if s.weapon_class > 0:
            return 1 if s.weapon_ranged else 2 if s.weapon_magic else 0
        return self.seat % 3 if self.style is None else self.style

    def supplies(self, s, sc, mask, pl):
        """Ammunition before it runs out: fragments shaped into arrows or runes, between fights while some is left. A staff
        swing is never a substitute for a spell."""
        style = self.fights_as(s)
        if style == 0 or max(s.weapon_class, self.packed) <= 0 or s.time_left < 0.03:
            self.restock_by = 0
            return None
        n, tick, clay = self.ammo(s), self.route_tick, self.clay(s)
        calm = not self.attackers(pl)
        in_hand = self.packed > 0 and s.weapon_class > 0  # a dagger in hand until the bow or the staff has its ammunition
        if in_hand and not calm:
            return None
        want = (0, 90, 30)[style]
        if not self.restock_by:
            if n > (12 if calm else 0):
                return None
            self.restock_by = tick + 110
        if n >= want and not clay or tick > self.restock_by:
            self.restock_by = 0
            return None
        order = [5] if style == 1 else [8 if s.catalytic * 300 < 15 or s.catalytic * self.cast[0] < s.elemental * self.cast[1] else 7]
        if s.familiar < 0.5 and s.pouch <= 0 and n > 0:
            order.insert(0, 25)
        if n >= want and round(s.food * 28) < FOOD:
            order.insert(0, 18)
        if s.in_base:
            return self.through_field(s, mask, True)
        if clay >= (6 if style == 1 else 9 if n <= 0 else 16) + 4 * (s.weapon_class > 0) or (clay and (s.at_kiln or s.free <= 0)):
            return self.kiln(s, mask, order)
        if s.gathering and self.still < 45:
            return {}
        if mask["act"][1] and sc.class1_distance * 64 <= 2.5:
            return {"act": 1}
        if clay and (self.still > 40 or not sc.class1_present):
            return self.kiln(s, mask, order)
        return {"go": 10} if mask["go"][10] else None

    def table(self, s, sc, style):
        """The style whose weapon it takes at home, and that weapon's class: its own, but class 5 of another where its own
        table has less, and with empty hands a melee weapon to hold until a bow or a staff has its ammunition. It leaves
        its style only while another of the team fights in it."""
        stores = [sc.store_melee_weapon, sc.store_bow, sc.store_mage_weapon]
        # A class 1 stack on the mage's table is the workers' runes, theirs to score with, unless a staff is known there.
        if stores[2] <= 0.3 and self.crew.get("kits", {}).get(2, 0) <= 0:
            stores[2] = 0
        have, own = max(s.weapon_class, self.packed), stores[style]
        near = [k for seat, (k, at) in self.crew.get("arms", {}).items() if at >= self.route_tick - 5 and seat != self.seat]
        spare = (self.holds if s.weapon_class > 0 else style) in near
        if have <= 0 and style and 0 < stores[0] < own - 0.1:
            return 0, stores[0]
        if have <= 0 and style and stores[0] > 0 and spare and near.count(0) < 4:
            return 0, stores[0]
        if own > 0.9 or have > 0.9 or not spare:
            return style, own
        best = max((k for k in range(3) if k != style), key=lambda k: stores[k])
        if stores[best] > 0.9:
            return best, stores[best]
        return style, own

    def dress(self, s, sc, mask, style, tick):
        """At home: the store's best weapon and the armour of its style where they beat what it has, food and potions."""
        style, weapon = self.table(s, sc, style)
        if self.asked is not None and self.asked[3] != style:
            self.asked = None
        free, arrows = round(s.free * 28), round(getattr(s, "arrows", 0) * 300)
        kits = self.crew.setdefault("kits", {0: 0, 1: 0, 2: 0})
        if weapon > max(s.weapon_class, self.packed) + 0.1 and mask["act"][14 + style * 2] and free > 0 and tick >= self.no_weapon:
            if self.asked is None:
                self.asked = (free, arrows, tick, style)
            if free < self.asked[0] and arrows == self.asked[1]:
                self.packed, self.pick, self.changed, self.asked = weapon, style, True, None
                kits[style] = max(0, kits[style] - 1)
            elif tick - self.asked[2] > 20:
                self.asked, self.no_weapon = None, tick + 60
            else:
                if arrows > self.asked[1]:  # its arrows came first
                    self.asked = (free, arrows, tick, style)
                return {"act": 14 + style * 2}
        style = self.fights_as(s)
        armour = (sc.store_melee_armour, sc.store_ranger_armour, sc.store_mage_armour)[style]
        if style == 1 and self.ammo(s) < 30 and self.quivers < 10 and sc.store_bow > 0.3 and mask["act"][16] and s.free * 28 > 4:
            self.quivers += 1
            self.changed = True
            return {"act": 16}
        light = self.packed > 0 and s.weapon_class <= 0  # it wears nothing until its weapon has ammunition: off to shape that
        # The table gives the same piece again while it has two, so a few takes and the rest goes back.
        if armour > 0 and armour * 5 > s.armour * 15 / 3 + 0.1 and mask["act"][15 + style * 2] and free > 6 and self.takes < (1 if light else 5):
            self.takes += 1
            self.changed = True
            return {"act": 15 + style * 2}
        if round(getattr(s, "potions", 1) * 28) < 2 and sc.store_potion > 0 and mask["act"][20] and s.free * 28 > 4:
            return {"act": 20}
        if round(getattr(s, "food", 1) * 28) < (4 if light else FOOD) and sc.store_food > 0 and mask["act"][21] and s.free * 28 > 4:
            return {"act": 21}
        return None

    def fighter(self, view, a, tick):
        s, sc, pl, mask = view.self, view.sc, view.players, view.mask
        e = self.eat(s, mask)
        if e:
            return e
        if s.free >= 1 or s.weapon_class > 0 and not mask["act"][7]:  # a death emptied the pack, or it wears it
            self.packed = 0
        if s.free >= 1 and s.weapon_class <= 0 and s.armour <= 0:
            self.takes = self.quivers = 0
        armed = max(s.weapon_class, self.packed) > 0
        style = self.seat % 3 if self.style is None else self.style
        weapon = self.table(s, sc, style)[1]
        # Return for a higher-class set when workers have stocked the corresponding tables.
        if tick > 120 and tick >= (self.no_weapon if weapon > 0.9 else self.next_refit) and weapon > max(s.weapon_class, self.packed) + (0.1 if weapon > 0.9 else 0.3) and not self.attackers(pl) and (weapon > 0.9 or tick % 25 == self.seat % 25):
            self.refit = True
        if self.refit and s.in_base < 0.5:
            if weapon <= max(s.weapon_class, self.packed) + 0.1:
                self.refit = False
            else:
                return self.through_field(s, mask, False) or a
        if s.in_base > 0.5:
            self.refit, self.next_refit = False, tick + 60
            if self.spoils and s.at_table and s.weapon_class > 0:  # what it took from the fallen, its potions too when they fill the pack
                self.spoils = False
                heavy = 3 if round(s.potions * 28) > 6 else 2
                if mask["act"][heavy]:
                    return {"act": heavy}
            if self.spoils and s.weapon_class > 0 and mask["go"][16] and self.still < 5:
                return {"go": 16}
            self.spoils = False
            got = self.dress(s, sc, mask, style, tick)
            if got:
                return got
            # What it took twice and what it wore before go onto the table for the others.
            if self.changed:
                if s.at_table:
                    self.changed = False
                    if mask["act"][2] and s.weapon_class > 0 and not self.packed:
                        return {"act": 2}
                elif mask["go"][16]:
                    return {"go": 16}
        else:
            self.takes = self.quivers = 0
            self.asked = None
        style = self.fights_as(s)
        clay, runes = self.clay(s), self.runes(s) if style != 2 else 0
        if s.in_base > 0.5 and armed and s.hitpoints < 0.35 and self.still < 10:
            return a
        # What the fallen dropped goes home once it is worth the walk, and before the clock runs out.
        if s.in_base > 0.5 and armed and not self.packed and (clay or runes or self.home):
            got = self.bank(s, mask)
            if got.get("act") in (2, 9):
                self.home = False
                if round(s.potions * 28) > 6 and mask["act"][3]:
                    return {"act": 3}
            return got
        loot = clay or runes or s.free * 28 < 12
        if armed and loot and (self.closing(s, sc) <= 0 or runes >= 1500 or s.free * 28 <= 2):
            self.home = True
        if self.home and armed:
            if not loot:
                self.home = False
            elif not self.attackers(pl):
                return self.bank(s, mask)
        # Its kit is finished before it leaves the kiln.
        kit = KITS[style]
        if style == 2 and self.cast[1] > 1:
            kit = tuple(8 if k == 7 and i % 2 else k for i, k in enumerate(kit))
        if clay and s.at_kiln > 0.5:
            extra = ([25] if s.familiar < 0.5 and s.pouch <= 0 else []) + ([19] if s.potions * 28 < 2.5 else []) + ([18] if s.food * 28 < 2.5 else [])
            first = [k for k in kit[self.made_n:][:2] if k != 5 or self.ammo(s) < 30] if s.weapon_class <= 0 and self.packed <= 0 else []
            order = first + extra + list(kit[self.made_n:]) + ([5] if style == 1 else [7, 8] if style == 2 else []) + [18]
            got = self.kiln(s, mask, order)
            if got:
                if got["make"] in kit[self.made_n:]:
                    self.made_n += 1
                return got
        if not armed and s.time_left > 0.05:
            # its first kit, or one the store has not: fragments, shaped at the kiln into a weapon, armour and ammunition
            self.made_n = 0
            if clay >= (12, 13 if self.ammo(s) < 30 else 6, 15)[style] or (clay > 0 and s.free <= 0):
                got = self.kiln(s, mask, list(kit) + [18])
                if got:
                    return got
            a2 = self.through_field(s, mask, True)
            if a2 is not None:
                return a2
            if s.at_deposit > 0.5 and mask["act"][1]:
                return {"act": 1}
            return {"go": 10} if mask["go"][10] else a
        hp_out = s.hitpoints < (0.35 if self.attackers(pl) else 0.7) and round(s.food * 28) == 0
        if hp_out and sc.store_food and not s.in_base:
            return self.bank(s, mask)
        a2 = self.through_field(s, mask, True)
        if a2 is not None:
            return a2
        here = (round(s.x * 64), round(s.y * 64))
        bars = self.crew.get("bars", {})
        near_loot = self.loot(s, sc, mask) if sc.clay_present and sc.clay_distance * 64 <= 3 and s.hitpoints > 0.4 and (style != 1 or self.ammo(s) < 20 or not self.attackers(pl)) else None
        if near_loot:
            return near_loot
        foes = [k for k in self.foe_slots(pl) if pl[f"p{k}_in_base"] < 0.5 and pl[f"p{k}_dying"] < 0.5 and pl[f"p{k}_in_fog"] < 0.5
                and self.skip.get(self.spot(s, pl, k), -1) < tick]
        hit = [k for k in foes if pl[f"p{k}_attacking_me"] > 0.5]
        if foes:
            call = self.crew["call"]
            def score(k):
                at = (here[0] + pl[f"p{k}_dx"] * 64, here[1] + pl[f"p{k}_dy"] * 64)
                called = (call is not None and call[0] >= tick - 2 and max(abs(at[0] - call[1][0]), abs(at[1] - call[1][1])) <= 3
                          and pl[f"p{k}_weapon_class"] > 0)
                walled = self.inside(round(at[0]), round(at[1])) in bars  # a barrier between them
                return (pl[f"p{k}_distance"] * 64 - 12 * called - 6 * (k in hit) - 4 * (pl[f"p{k}_clay"] > 0) + 12 * walled
                        + 8 * pl[f"p{k}_hitpoints"] + 3 * pl[f"p{k}_armour"])
            k = min(foes, key=score)
            at = (here[0] + pl[f"p{k}_dx"] * 64, here[1] + pl[f"p{k}_dy"] * 64)
            self.crew["call"] = (tick, at)
            if self.still >= 8 and pl[f"p{k}_distance"] * 64 > 1.5 and not s.in_combat and (style == 0 or self.still % 9 == 8):
                self.skip[self.spot(s, pl, k)] = tick + 40  # no way to it from here
            return self.strike(pl, mask, k, a)
        loot = self.loot(s, sc, mask)
        if loot:
            return loot
        # A barrier of theirs near by comes down while nobody is there to fight.
        if style == 0 and sc.barrier_present and sc.barrier_own < 0.5 and sc.barrier_distance * 64 <= 20 and s.hitpoints > 0.5:
            if mask["act"][28]:
                return {} if s.bashing else {"act": 28}
            if mask["go"][23] and self.still < 6:
                return {"go": 23}
        return self.roam(s, mask, tick, here, carriers=False)

    def loot(self, s, sc, mask):
        """The clay a fallen enemy dropped, when it lies near and the pack has room."""
        if sc.clay_present < 0.5 or s.free <= 0 or sc.clay_distance * 64 > 12:
            return None
        if sc.clay_distance * 64 < 0.5 and mask["act"][6]:
            return {"act": 6}
        return {"go": 18} if mask["go"][18] else None

    def decide(self, view):
        s, mask = view.self, view.mask
        tick = self.route_tick = view.tick
        if s.in_game < 0.5 or s.dying > 0.5:
            return {}
        if self.seat not in self.crew["roles"]:
            self.report(s, view.sc)
        if not self.ready:
            self.skills(s)
        self.role = self.crew["roles"].get(self.seat, "gatherer")
        self.see(view, tick)
        here = (round(s.x * 64), round(s.y * 64))
        self.still = self.still + 1 if here == self.last else 0
        self.last = here
        a = {}
        e = self.eat(s, mask, 0.65 if self.role == "fighter" else 0.5)
        if e:
            return e
        if self.role == "fighter" and s.weapon_class > 0:
            self.holds = 1 if s.weapon_ranged else 2 if s.weapon_magic else 0
            self.crew.setdefault("arms", {})[self.seat] = (self.holds, tick)
        ammo = self.ammo(s) > 0 if self.role == "fighter" else True
        # Repeated attempts to equip a spare stack must not strand a seat at the table. A kit for the store stays in the pack.
        if mask["act"][7] and self.role == "gatherer":
            if not self.haul:
                return {"act": 7}
        elif mask["act"][7] and self.role == "fighter" and (tick < self.wear_from and s.weapon_class > 0 or self.spoils and self.style and 0 < s.weapon_class < 0.9):
            pass  # a stack it swaps to and fro; a fallen fighter's weapon of another style
        elif mask["act"][7] and self.role == "fighter" and s.in_combat and ammo:
            a["act"] = 7  # between swings
        elif mask["act"][7] and ammo and (self.still < 4 or s.weapon_class <= 0 or self.still % 9 == 0):
            if s.in_base and self.role == "fighter":
                self.changed = True
            return {"act": 7}
        if mask["act"][30]:
            return {"act": 30}
        if mask["act"][5] and self.attackers(view.players) and tick >= self.next_drink and (view.build.prayer - s.prayer) * 99 >= 4:
            self.next_drink = tick + 40
            return {"act": 5}
        if (view.build.prayer - s.prayer) * 99 >= 4 and not s.in_combat and not s.in_base and not s.gathering and view.sc.altar_present and self.role != "gatherer":
            if mask["act"][24]:
                return {"act": 24}
            if mask["go"][21] and view.sc.altar_distance * 64 <= (32 if s.prayer < 0.6 * view.build.prayer else 14) and (tick + self.seat * 7) % 150 < 44:
                return {"go": 21}
        if s.bashing and not s.attackers:
            return {}
        if mask["act"][26] and view.sc.barrier_own and view.sc.barrier_hp < 0.85 and not s.in_combat:
            return {"act": 26}
        if mask["act"][27] and self.still >= 3 and not s.gathering and not s.at_kiln:
            return {"act": 27}
        if mask["act"][28] and (self.role == "fighter" or self.still >= 5 and not s.gathering) and not s.in_combat and not self.attackers(view.players):
            return {"act": 28}
        if self.role == "thief":
            return self.thief(view, a, tick)
        if self.role == "fighter":
            supplies = self.supplies(s, view.sc, mask, view.players)
            if supplies is not None:
                return supplies
            return self.fighter(view, a, tick)
        return self.gatherer(view, a)

    def step(self, view):
        self.sites = view.sc
        self.goal = None
        a = self.doors(self.decide(view), view)
        s = view.self
        if a.get("act") in (6, 29):
            self.spoils = True
        elif s.free >= 1:
            self.spoils = False
        if a.get("act") == 7:
            wears = (s.free, s.weapon_class, s.armour)
            if self.worn == wears:
                self.wear_from = view.tick + 60
            self.worn = wears
        if not s.in_game or s.dying:
            return a
        if self.still > 10 and a.get("go") and not s.gathering and not s.bashing and view.tick % 6 < 3:
            if view.mask["act"][27]:
                return {"act": 27}
            if view.mask["act"][28]:
                return {"act": 28}
            if view.mask["act"][23]:
                return {"act": 23}
            a = self.doors(self.walk(s, view.mask, 48, 48), view)
        if a.get("fight") == 1 and (s.weapon_magic or s.weapon_ranged and not s.arrows):
            del a["fight"]
        if not a.get("prayer") and (s.protect_magic or s.protect_missiles or s.protect_melee) and not s.attackers and view.mask["prayer"][4]:
            a["prayer"] = 4
        return a
