# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The stealing-creation baseline, held at 1000: a team of twenty in roles, as a strong team plays the game.

The team spends its levels itself (team): gatherers at 80 in one gathering skill, the skill that makes its tool and
Runecrafting, with what is left on a second gathering skill, Prayer and Hitpoints; fighters at Strength, Attack, Prayer,
Hitpoints and Defence. At max levels every seat has every level and the last seat to report assigns the roles.

The team's seats share one process, so they share what they see (TEAMS[made // 20]): each seat's levels, the enemies
any seat has in view lately (where they stood, carrying clay or not), the enemy the fighters last called and where a
gatherer was last attacked. Each seat's role is what its team spent its levels on (thief: 70 Thieving or more; fighter:
150 or more over Attack, Strength and Defence; else gatherer):

- thieves (the two best Thieving levels at 80 or more): walk to enemies carrying clay out of their base and pick their
  pockets beside them (the game's Thieving roll, no stun on a failure; a mark it cannot rob is left a while), then shape
  the loot at a kiln and bank it;
- fighters: a first kit of fragments shaped at the kiln (a dagger, which swings fastest, and plate), then the best clay
  weapon and armour the team's store holds; they hunt enemies out of their base, the team's called target first when it
  is armed, then whoever hits them, carries clay, is hurt or wears less; they pray against the target's style, pick its
  pocket between swings, eat under half their hitpoints, go home when out of food and hurt, and pick up and bank what
  the fallen drop; with nobody in view they walk to the team's latest sighting, else toward the enemy's base;
- gatherers (the rest): the class of clay that pays most a tick from where they stand (its points, the odds with the
  tools they carry, the walk, the stock left; fragments by hand), tools of the best class their clay and skills make,
  every pack shaped at the kiln into runes, which stack, so the pack is free again without the walk home; the runes are
  banked through the base's force field once they are worth the trip, sooner after an attack and in time for the
  clock. The smiths among them shape a dagger and plate of their best clay for the store and carry it home at once.
  A gatherer that can fight wears its own and turns on an enemy that hits it; one that cannot runs for the fog or home,
  and the team keeps off a deposit where one was attacked for a while.

Every seat eats under half its hitpoints and wears the best it holds."""

TEAMS = {}  # what each team's seats share: TEAMS[made // 20]
SLOTS = 39  # the players entry's slots, the other team's first
# make: 3 dagger, 7 elemental runes, 9 helm, 10 platebody, 11 platelegs, 18 food, 20-23 pickaxe, hatchet, harpoon, net
GEAR = (1, 10, 11, 9, 4, 5, 12, 13, 14, 6, 7, 8, 15, 16, 17)
TOOLS = ((20, "pickaxe"), (21, "hatchet"), (22, "harpoon"), (23, "net"))
KIT = (3, 10, 11, 9)  # a melee kit: a dagger and plate
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # go 1-8
THIEVES, FIGHTERS = 2, 6
FOOD = 4  # food a fighter carries
EMPTY = "sets=;items=;food=385x0;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests="
# a loadout's skills: mining, woodcutting, fishing, hunter, smithing, crafting, fletching, cooking, herblore,
# runecrafting, construction, summoning, agility, thieving; here each tool's gathering skill and the skill that shapes it
TOOL_SKILLS = ((0, 4), (1, 4), (2, 5), (3, 5))
BANK = 2600  # runes a gatherer carries before the walk home pays
BANK_HUNTED = 900  # after an attack on it
RAID_MEMORY = 150  # ticks the team keeps off a deposit where a gatherer was attacked


def chance(tool: int, c: int) -> float:
    """A gather roll's odds (every fourth tick) with a tool of class [tool] at a deposit of class [c]."""
    return 1.0 if c == 1 else (0.06 if tool == 0 else min(1.0, (20 + 30 * tool // c) / 100))


def spend(levels: list, at: int, most: int, left: int) -> int:
    """Raise levels[at] toward [most] with what is [left]; what remains."""
    add = max(0, min(left, most - levels[at]))
    levels[at] += add
    return left - add


class Bot:
    made = 0

    def __init__(self):
        self.team = TEAMS.setdefault(Bot.made // 20, {"seats": {}, "roles": {}, "seen": {}, "call": None})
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
        self.move_by = self.build_by = self.restock_by = self.next_drink = 0
        self.changed = False
        self.last_take = {}
        self.next_build = self.explore_by = 0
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

    # ---- the team ----
    def team(self, gold, levels, seats):  # noqa: F811 (asked of the class; a seat's self.team is what its team shares)
        """The team's levels: fighters and gatherers, each its own. Every seat alike at max levels."""
        if levels >= seats * 21 * 99:
            return [self.text([99] * 7, [99] * 14)] * seats
        fighters = min(FIGHTERS, seats // 3)
        stats, left = [1, 1, 1, 10, 1, 1, 1], levels // seats + 20 - 30
        left = spend(stats, 2, 99, left)
        left = spend(stats, 0, 99, left)
        left = spend(stats, 5, 43, left)
        left = spend(stats, 3, min(99, 10 + left * 2 // 3), left)
        left = spend(stats, 1, 99, left)
        spend(stats, 3, 99, left)
        fighter, out = self.text(stats, [1] * 14), []
        for seat in range(seats - fighters):
            left = (levels - fighters * (sum(stats) + 14)) // (seats - fighters) - 30
            mine, skills = [1, 1, 1, 10, 1, 1, 1], [1] * 14
            gather, shape = TOOL_SKILLS[seat % 4]
            for at in (gather, shape, 9):
                left = spend(skills, at, 80, left)
            if left >= 100:  # a second deposit to choose from: the other gathering skill its tool skill shapes for
                left = spend(skills, gather ^ 1, 80, left)
            if left >= 60:
                left = spend(mine, 5, 43, left)
            left = spend(mine, 3, 99, left)
            spend(mine, 1, 99, left)
            out.append(self.text(mine, skills))
        return out + [fighter] * fighters

    @staticmethod
    def text(stats, skills):
        return "stats=" + ",".join(map(str, stats)) + ";" + EMPTY + ";skills=" + ",".join(map(str, skills))

    def assignment(self):
        # Work from the actual roster. The cheap teams have different numbers of specialists.
        return sum(role == self.role and seat < self.seat for seat, role in self.team["roles"].items())

    def edge(self, lane):
        return (9, 86) if (lane % 2 == 0) == self.team["blue"] else (86, 9)

    def report(self, s, sc):
        t = self.team
        # At reset both teams are still at the camp. Their own deposit table is already in arena coordinates.
        t["blue"] = s.x + sc.table_dx < 0.75
        t["seats"][self.seat] = (round(s.level * 99), s.attack + s.strength + s.defence)
        # With every skill at 99, every seat qualifies as a thief. Use the team split below to keep gatherers.
        if self.loadout and "skills=" in self.loadout and self.levels != 20 * 21 * 99:
            f = dict(x.split("=", 1) for x in self.loadout.split(";"))
            thieving = int(f["skills"].split(",")[13])
            melee = sum(int(x) for x in f["stats"].split(",")[:3])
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
        self.fights = s.attack + s.strength >= 1.2
        self.style = 0  # a dagger swings fastest, and a staff's runes are the team's points
        text = getattr(self, "loadout", None)
        if not text or "skills=" not in text:
            self.smith = True
            return
        skills = [int(x) for x in text.split("skills=")[1].split(";")[0].split(",")]
        mine = sorted((k for k in range(4) if skills[k] >= 20), key=lambda k: -skills[k]) or list(range(4))
        self.tools = tuple(TOOLS[k] for k in mine)
        self.cap = min(min(5, skills[TOOL_SKILLS[k][1]] // 20 + 1) for k in mine)
        self.smith = skills[4] >= 60

    def see(self, view, tick):
        """Every enemy in view into the team's sightings, by where it stands."""
        s, pl = view.self, view.players
        seen = self.team["seen"]
        for k in range(SLOTS):
            if pl[f"p{k}_present"] < 0.5 or pl[f"p{k}_enemy"] < 0.5:
                break
            if pl[f"p{k}_in_base"] > 0.5 or pl[f"p{k}_dying"] > 0.5:
                continue
            x, y = round((s.x + pl[f"p{k}_dx"]) * 64), round((s.y + pl[f"p{k}_dy"]) * 64)
            seen[(x, y)] = (tick, pl[f"p{k}_clay"])
        if tick % 10 == 0:
            for key in [k for k, v in seen.items() if v[0] < tick - 20]:
                del seen[key]

    # ---- moving ----
    def walk(self, s, mask, tx, ty):
        """Keep a short memory of blocked steps and loops. Only use positions this seat has visited."""
        x, y = round(s.x * 64), round(s.y * 64)
        here = (x, y)
        tick = self.route_tick
        if self.attempt:
            start, step, when = self.attempt
            if start == here and tick == when + 1:
                self.trail[(here, step)] = tick + 20
        if len(self.trail) > 128:
            self.trail = {k: expiry for k, expiry in self.trail.items() if expiry > tick}
        self.trail[here] = tick + 18
        if here == (tx, ty):
            return {}
        choices = []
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
        return (88, 88) if self.team.get("blue", True) else (7, 7)

    # ---- the pieces of every role ----
    def eat(self, s, mask, at=0.5):
        return {"act": 4} if s.hitpoints < at and mask["act"][4] else None

    def kiln(self, s, mask, order):
        """At a kiln, shape one clay as [order] asks; else walk to the nearest kiln."""
        if s.at_kiln > 0.5:
            for k in order:
                if mask["make"][k]:
                    return {"make": k}
            return None
        return {"go": 15} if mask["go"][15] else None

    def bank(self, s, mask):
        """Home through the field and all but the kit onto the base's tables."""
        a = self.through_field(s, mask, False)
        if a is not None:
            return a
        if mask["act"][2]:
            return {"act": 2}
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
        """A gatherer's errands, None while it gathers: its clay to the kiln when the pack is full, a better tool is in
        it or the clock runs out (tools first, a kit for the store, the rest into runes); its runes home when they are
        worth the walk, an enemy has been at it, the store waits for its kit or the clock runs out."""
        tick, runes = self.route_tick, self.runes(s)
        closing = self.closing(s, sc)
        if s.free >= 1:  # a death emptied the pack
            self.home = self.haul = False
            self.kit, self.own = [], []
        if (clay or runes) and closing <= 0:
            self.home = True
        elif not clay and (runes >= (BANK_HUNTED if tick - self.hunted < 100 else BANK) or (runes >= BANK // 2 and sc.table_distance * 64 <= 18)):
            self.home = True
        tool = min(round(s[col] * 5) for _, col in self.tools)
        best = max((c for c in range(1, 6) if s[f"clay{c}"] > 0), default=0)
        near = sc.kiln_distance * 64
        if self.home and not self.shaping:
            a = self.bank(s, mask)
            if a.get("act") in (2, 9):
                self.home = self.haul = False
            return a
        if clay and not self.shaping:
            # Fragments enough for the first tools and a stack of runes; later the first clay of a better class.
            upgrade = min(best, self.cap) > tool and round(s[f"clay{best}"] * 28) >= (10 if tool == 0 else len(self.tools)) and s.time_left > 0.1
            last = closing < near * 0.75 + clay + 6  # no time for another: shape what it has while the kiln can be reached
            self.shaping = s.free <= 0 or upgrade or (last and closing > near * 0.6 + clay)
            self.shape_by = tick + 30 + near
        if not clay:
            self.shaping = False
        if not self.shaping:
            return None
        if s.in_base > 0.5:
            return self.through_field(s, mask, True)
        order = [k for k, col in self.tools if round(s[col] * 5) < min(best, self.cap)]
        if s.at_kiln > 0.5 and not order:
            order = self.own_kit(s, best) or self.store_kit(sc, best, clay, tick)
        got = self.kiln(s, mask, order + [7] + list(GEAR) + [18, 19])
        if got is None or (tick > self.shape_by and not s.at_kiln):  # nothing its skills shape of this clay, or no way there
            self.shaping, self.home = False, True
            return self.bank(s, mask)
        if got.get("make") in self.own:
            self.own.remove(got["make"])
        elif got.get("make") in self.kit:
            self.kit.remove(got["make"])
            self.haul = True
            if not self.kit and tick < 900:
                self.home = True  # the fighters wait for the first of them
        return got

    def own_kit(self, s, best):
        """A gatherer that fights shapes its own dagger and plate of clay of class 4 or 5, once a life."""
        if not self.fights or self.role != "gatherer":
            return []
        if s.weapon_class <= 0 and s.armour <= 0 and best >= 4 and not self.own:
            self.own = list(KIT)
        return list(self.own)

    def store_kit(self, sc, best, clay, tick):
        """A smith shapes a dagger and plate for the store when it holds none as good: one kit a smith at a time."""
        t = self.team
        if self.kit:
            return list(self.kit)
        want = t.get("kits", 0) < FIGHTERS + 2 or min(sc.store_melee_weapon, sc.store_melee_armour) * 5 < 4
        if self.smith and self.role == "gatherer" and best >= 4 and clay >= len(KIT) and want and tick >= self.next_kit and not self.haul:
            t["kits"] = t.get("kits", 0) + 1
            self.kit, self.next_kit = list(KIT), tick + 400
        return list(self.kit)

    def shape_order(self, s):
        """What a thief's pack is shaped into: food, then gear for the store."""
        order = []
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
        if hit:
            self.hunted = tick
            self.team.setdefault("raids", {})[(here[0] // 8, here[1] // 8)] = tick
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
        trip = self.trip(s, sc, mask, clay)
        if trip is not None:
            return trip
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
        if s.at_deposit > 0.5 and mask["act"][1] and sc[f"class{c}_distance"] * 64 <= 2.5:
            return {"act": 1}
        return {"go": 9 + c}

    def pick_class(self, s, sc, mask):
        """The class of clay that pays most a tick from here: its points, the odds with its tools, the walk."""
        tool = min(round(s[col] * 5) for _, col in self.tools)
        free = max(1, round(s.free * 28))
        best, rate = None, 0.0
        claims = self.team.setdefault("claims", {})
        raids = self.team.setdefault("raids", {})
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
            others = sum(1 for seat, (spot, tick) in claims.items()
                         if seat != self.seat and tile == spot and tick >= self.route_tick - 8)
            n = min(free, sc[f"class{c}_stock"] * 50 / (1 + others))
            # Estimate the full trip via the visible kiln and our table, in running ticks.
            walk = sc[f"class{c}_distance"] * 32
            back = max(abs(dx - kiln[0]), abs(dy - kiln[1])) * 32 + home
            r = 60 * c * n / (walk + n * (per + 1) + back)
            if raids.get((tile[0] // 8, tile[1] // 8), -1000) > self.route_tick - RAID_MEMORY:
                r *= 0.4
            if r > rate:
                best, rate = c, r
                claims[self.seat] = (tile, self.route_tick)
        return best

    def thief(self, view, a, tick):
        s, pl, mask = view.self, view.players, view.mask
        clay = self.clay(s)
        if s.free <= 0 or clay >= 14 or ((clay or self.runes(s)) and self.closing(s, view.sc) <= 0):
            self.home = True
        elif s.free >= 1 and not clay:
            self.home = False
        if self.home:
            if clay > 0 and s.time_left >= 0.06 and s.in_base < 0.5:
                got = self.kiln(s, mask, self.shape_order(s))
                if got:
                    return got
            got = self.bank(s, mask)
            if got.get("act") in (2, 9):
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
            shift = (0, 18, 38, 18)[(tick // 45) % 4]
            if max(abs(here[0]-x), abs(here[1]-y)) > 42:
                shift = 0
            return self.walk(s, mask, x + (shift if x < 48 else -shift), y)
        seen = self.team["seen"]
        pts = [(p, v) for p, v in seen.items() if v[0] >= tick - 15 and (v[1] > 0 or not carriers)]
        if not pts and carriers:
            pts = [(p, v) for p, v in seen.items() if v[0] >= tick - 15]
        call = self.team["call"]
        if call and not carriers and tick - call[0] <= 5:
            return self.walk(s, mask, *map(round, call[1]))
        if pts:
            p = min(pts, key=lambda pv: (tick - pv[1][0]) * 4 + max(abs(pv[0][0] - here[0]), abs(pv[0][1] - here[1])))[0]
            return self.walk(s, mask, *p)
        # Hold a destination long enough to reach the remote deposits. Stagger patrols by seat.
        route = [(84, 74), (82, 42), (88, 8), (54, 18), (44, 48), (12, 86), (50, 82), (71, 68)]
        if not self.team.get("blue", True):
            route = [(95-x, 95-y) for x,y in route]
        goal = route[self.patrol % len(route)]
        if self.move_by == 0:
            self.move_by = tick + 62
        if tick >= self.move_by or max(abs(goal[0]-here[0]), abs(goal[1]-here[1])) <= 4:
            self.patrol += 1
            self.move_by = tick + 62
            goal = route[self.patrol % len(route)]
        return self.walk(s, mask, *goal)

    def supplies(self, s, mask):
        """Shape ammunition before leaving the kiln. A staff swing is never a substitute for a spell."""
        if s.weapon_magic and (min(s.elemental, s.catalytic) * 300 < 5 or self.restock_by):
            order = [7 if s.elemental <= s.catalytic * 2 else 8]
            ready = s.elemental * 300 >= 55 and s.catalytic * 300 >= 25
        elif s.weapon_ranged and (s.arrows <= 0 or self.restock_by):
            order, ready = [5], s.arrows * 300 >= 29
        else:
            self.restock_by = 0
            return None
        if ready or self.restock_by and self.route_tick > self.restock_by:
            self.restock_by = 0
            return None
        if not self.restock_by:
            self.restock_by = self.route_tick + 85
        if s.in_base:
            return self.through_field(s, mask, True)
        clay = self.clay(s)
        if clay >= 6 or (clay and (s.at_kiln or s.free <= 0)):
            return self.kiln(s, mask, order)
        if s.gathering and self.still < 45:
            return {}
        if self.still > 40 and clay:
            return self.kiln(s, mask, order)
        if mask["act"][1] and self.still < 40:
            return {"act": 1}
        return {"go": 10} if mask["go"][10] else None

    def fighter(self, view, a, tick):
        s, sc, pl, mask = view.self, view.sc, view.players, view.mask
        e = self.eat(s, mask)
        if e:
            return e
        armed = s.weapon_class > 0
        # Return for a higher-class set when workers have stocked the corresponding tables.
        style = self.seat % 3 if self.style is None else self.style
        weapon = (sc.store_melee_weapon, sc.store_bow, sc.store_mage_weapon)[style]
        armour = (sc.store_melee_armour, sc.store_ranger_armour, sc.store_mage_armour)[style]
        if tick > 120 and weapon > s.weapon_class + 0.3 and not self.attackers(pl) and tick % 25 == self.seat % 25:
            self.refit = True
        if self.refit and s.in_base < 0.5:
            if weapon <= s.weapon_class + 0.1:
                self.refit = False
            else:
                return self.through_field(s, mask, False) or a
        if s.in_base > 0.5:
            self.refit = False
            # Wait for the table walk to complete. A second request for the same helm cannot fill a chest slot.
            if self.changed and s.at_table and mask["act"][2]:
                self.changed = False
                return {"act": 2}
            if weapon > s.weapon_class + 0.1 and mask["act"][14 + style * 2] and s.free > 0:
                return {"act": 14 + style * 2}
            if armour > s.armour + 0.1 and mask["act"][15 + style * 2] and s.free * 28 > 8 and tick >= self.last_take.get(style, 0):
                if self.still > 1:
                    self.last_take[style] = tick + 35
                return {"act": 15 + style * 2}
            if round(s.food * 28) < FOOD and sc.store_food > 0 and mask["act"][21]:
                return {"act": 21}
            if self.changed and mask["go"][16]:
                if s.at_table:
                    self.changed = False
                else:
                    return {"go": 16}
        clay, runes = self.clay(s), self.runes(s) if style != 2 else 0
        if s.in_base > 0.5 and armed and s.hitpoints < 0.35 and self.still < 10:
            return a
        # What the fallen dropped goes home once it is worth the walk, and before the clock runs out.
        if s.in_base > 0.5 and (clay or runes or self.home):
            got = self.bank(s, mask)
            if got.get("act") in (2, 9):
                self.home = False
            return got
        loot = clay or runes or s.free * 28 < 12
        if loot and (self.closing(s, sc) <= 0 or runes >= 1500 or s.free * 28 <= 2):
            self.home = True
        if self.home:
            if not loot:
                self.home = False
            elif not self.attackers(pl):
                return self.bank(s, mask)
        # Finish the kit before leaving the kiln. The first weapon alone used to end this trip.
        load = (KIT, (4, 5, 13, 14, 12), (6, 7, 8, 16, 17, 15))[style]
        if clay and s.at_kiln > 0.5:
            order = list(load[self.made_n:]) + ([19] if s.prayer > 0.3 and s.potions <= 0 else []) + [18]
            got = self.kiln(s, mask, order)
            if got:
                if got["make"] in load:
                    self.made_n = load.index(got["make"]) + 1
                return got
        if not armed and s.time_left > 0.05:
            self.made_n = 0
            # its first kit: fragments, shaped at the kiln into a weapon and armour
            if clay >= 9 or (clay > 0 and s.free <= 0):
                got = self.kiln(s, mask, list(load) + [18])
                if got:
                    return got
            a2 = self.through_field(s, mask, True)
            if a2 is not None:
                return a2
            if s.at_deposit > 0.5 and mask["act"][1]:
                return {"act": 1}
            return {"go": 10} if mask["go"][10] else a
        hp_out = s.hitpoints < 0.35 and round(s.food * 28) == 0
        if hp_out and sc.store_food and not s.in_base:
            return self.bank(s, mask)
        a2 = self.through_field(s, mask, True)
        if a2 is not None:
            return a2
        here = (round(s.x * 64), round(s.y * 64))
        foes = [k for k in self.foe_slots(pl) if pl[f"p{k}_in_base"] < 0.5 and pl[f"p{k}_dying"] < 0.5 and pl[f"p{k}_in_fog"] < 0.5
                and self.skip.get(self.spot(s, pl, k), -1) < tick]
        hit = [k for k in foes if pl[f"p{k}_attacking_me"] > 0.5]
        if foes:
            call = self.team["call"]
            def score(k):
                at = (here[0] + pl[f"p{k}_dx"] * 64, here[1] + pl[f"p{k}_dy"] * 64)
                called = (call is not None and call[0] >= tick - 2 and max(abs(at[0] - call[1][0]), abs(at[1] - call[1][1])) <= 3
                          and pl[f"p{k}_weapon_class"] > 0)
                return (pl[f"p{k}_distance"] * 64 - 12 * called - 6 * (k in hit) - 4 * (pl[f"p{k}_clay"] > 0)
                        + 8 * pl[f"p{k}_hitpoints"] + 3 * pl[f"p{k}_armour"])
            k = min(foes, key=score)
            at = (here[0] + pl[f"p{k}_dx"] * 64, here[1] + pl[f"p{k}_dy"] * 64)
            self.team["call"] = (tick, at)
            if self.still >= 12 and pl[f"p{k}_distance"] * 64 > 2.5 and style == 0:
                self.skip[self.spot(s, pl, k)] = tick + 40  # no way to it from here
            return self.strike(pl, mask, k, a)
        loot = self.loot(s, sc, mask)
        if loot:
            return loot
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
        if self.seat not in self.team["roles"]:
            self.report(s, view.sc)
        if not self.ready:
            self.skills(s)
        self.role = self.team["roles"].get(self.seat, "gatherer")
        self.see(view, tick)
        here = (round(s.x * 64), round(s.y * 64))
        self.still = self.still + 1 if here == self.last else 0
        self.last = here
        a = {}
        e = self.eat(s, mask)
        if e:
            return e
        # Repeated attempts to equip a spare stack must not strand a seat at the table. A kit for the store stays in the pack.
        if mask["act"][7] and self.role == "gatherer":
            if self.fights and not self.haul:
                return {"act": 7}
        elif mask["act"][7] and (self.still < 4 or self.still % 9 == 0):
            if s.in_base and self.role == "fighter":
                self.changed = True
            return {"act": 7}
        if mask["act"][30]:
            return {"act": 30}
        if mask["act"][5] and self.attackers(view.players) and tick >= self.next_drink and s.prayer < 0.2:
            self.next_drink = tick + 80
            return {"act": 5}
        if s.prayer < 0.7 and not s.in_combat and not s.in_base and not s.gathering and view.sc.altar_present and self.role != "gatherer":
            if mask["act"][24]:
                return {"act": 24}
            if mask["go"][21] and view.sc.altar_distance * 64 <= 32 and (tick + self.seat * 7) % 150 < 44:
                return {"go": 21}
        if s.bashing and not s.attackers:
            return {}
        if mask["act"][26] and view.sc.barrier_own and view.sc.barrier_hp < 0.55 and not s.in_combat:
            return {"act": 26}
        if mask["act"][27] and self.still >= 3 and not s.gathering and not s.at_kiln:
            return {"act": 27}
        if mask["act"][28] and (self.role == "fighter" or self.still >= 5 and not s.gathering) and not s.in_combat and not self.attackers(view.players):
            return {"act": 28}
        if self.role == "thief":
            return self.thief(view, a, tick)
        if self.role == "fighter":
            supplies = self.supplies(s, mask)
            if supplies is not None:
                return supplies
            return self.fighter(view, a, tick)
        return self.gatherer(view, a)

    def step(self, view):
        self.sites = view.sc
        a = self.decide(view)
        s = view.self
        if not s.in_game or s.dying:
            return a
        if self.still > 10 and a.get("go") and not s.gathering and not s.bashing and view.tick % 6 < 3:
            if view.mask["act"][27]:
                return {"act": 27}
            if view.mask["act"][28]:
                return {"act": 28}
            if view.mask["act"][23]:
                return {"act": 23}
            a = self.walk(s, view.mask, 48, 48)
        if a.get("fight") == 1 and (s.weapon_magic or s.weapon_ranged and not s.arrows):
            del a["fight"]
        if not a.get("prayer") and (s.protect_magic or s.protect_missiles or s.protect_melee) and not s.attackers and view.mask["prayer"][4]:
            a["prayer"] = 4
        return a
