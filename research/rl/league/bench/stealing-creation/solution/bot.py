# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The stealing-creation baseline, held at 1000: a team of twenty in roles, as a strong team plays the game.

The team's seats share one process, so they share what they see (TEAMS[made // 20]): each seat's levels, the enemies
any seat has in view lately (where they stood, carrying clay or not) and the enemy the fighters last called. Each seat's role is
what its team spent its levels on (thief: 70 Thieving or more; fighter: 150 or more over Attack, Strength and Defence;
else gatherer). At max levels or without a loadout, the last seat to report assigns the team's roles:

- thieves (the two best Thieving levels at 80 or more): walk to enemies carrying clay out of their base and pick their
  pockets beside them (the game's Thieving roll, no stun on a failure; a mark it cannot rob is left a while), then shape
  the loot at a kiln and bank it;
- fighters (the six best melee levels of the rest, gatherers at 80 or more kept back): a first kit of fragments shaped
  at the kiln, then the best clay weapon and armour the team's store holds and food; they hunt enemies out of their
  base, the team's called target first, then whoever hits them, carries clay, is hurt or wears less; they pray against
  the target's style, eat under half their hitpoints, go home when out of food and hurt, and pick up the clay the fallen
  drop; with nobody in view they walk to the team's latest sighting, else toward the enemy's base;
- gatherers (the rest): the class of clay that pays most a tick from where they stand (its points, the odds with the
  tools they carry, the walk, the stock left; fragments by hand), a set of tools of a class above theirs shaped at the
  kiln from the first four clay of it, every full pack shaped at the kiln into the fighters' melee kit, food and tools
  (each item scores again as it is made and banks for twice its clay) and banked through the base's force field. Armed,
  a gatherer turns on an enemy that hits it or stands beside it to pick its pocket; hit under half its hitpoints with
  clay, it runs home to bank it.

Every seat eats under half its hitpoints and wears the best it holds."""

TEAMS = {}  # what each team's seats share: TEAMS[made // 20]
SLOTS = 39  # the players entry's slots, the other team's first
# make: 1 scimitar, 9 helm, 10 platebody, 11 platelegs, 18 food, 20-23 pickaxe, hatchet, harpoon, net
GEAR = (1, 10, 11, 9, 4, 5, 12, 13, 14, 6, 7, 8, 15, 16, 17)
TOOLS = ((20, "pickaxe"), (21, "hatchet"), (22, "harpoon"), (23, "net"))
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # go 1-8
THIEVES, FIGHTERS = 2, 6
FOOD = 4  # food a fighter carries; a gatherer two


def chance(tool: int, c: int) -> float:
    """A gather roll's odds (every fourth tick) with a tool of class [tool] at a deposit of class [c]."""
    return 1.0 if c == 1 else (0.06 if tool == 0 else min(1.0, (20 + 30 * tool // c) / 100))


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

    # ---- the team ----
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
        if mask["act"][9]:
            return {"act": 9}
        return {"go": 16} if mask["go"][16] else {}

    def trip(self, s, mask, clay):
        """A full pack (or clay with the clock nearly out): shaped at a kiln, then banked; None while it gathers. A
        gatherer with four clay of a class above its tools goes to the kiln for that class's tools first."""
        if s.free <= 0 or clay >= 14 or (clay > 0 and s.time_left < 0.05):
            self.home = True
        elif s.free >= 1:  # an empty pack (a death empties it) has nothing to bank
            self.home = False
        if not self.home and self.role == "gatherer" and s.time_left > 0.2:
            tool = min(round(s[col] * 5) for _, col in TOOLS)
            c = max((c for c in range(1, 6) if s[f"clay{c}"] > 0), default=0)
            if c > tool and (c == 1 or s[f"clay{c}"] * 28 >= 4) and s.in_base < 0.5:
                if s.at_kiln > 0.5:
                    k = next((k for k, col in TOOLS if round(s[col] * 5) < c and mask["make"][k]), None)
                    if k:
                        return {"make": k}
                elif mask["go"][15]:
                    return {"go": 15}
        if not self.home:
            return None
        if clay > 0 and s.time_left >= 0.06 and s.in_base < 0.5:
            got = self.kiln(s, mask, self.shape_order(s))
            if got:
                return got
        a = self.bank(s, mask)
        if a.get("act") in (2, 9):
            self.home = False
        return a

    def clay(self, s):
        return round(sum(s[f"clay{c}"] for c in range(1, 6)) * 28)

    def shape_order(self, s):
        """What a pack is shaped into: missing tools of the best class it holds, food, then the fighters' gear."""
        best = max((c for c in range(1, 6) if s[f"clay{c}"] > 0), default=0)
        order = [k for k, col in TOOLS if round(s[col] * 5) < best and self.role == "gatherer"]
        if round(s.food * 28) < (FOOD if self.role == "fighter" else 2):
            order.append(18)
        if s.familiar < 0.5 and s.pouch <= 0:
            order.append(25)
        self.made_n += 1
        g = GEAR[self.made_n % len(GEAR):] + GEAR[:self.made_n % len(GEAR)]
        return order + list(g) + [18, 19, 4, 6, 3, 2]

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
            return a
        style = max(range(3), key=lambda i: pl[f"p{k}_weapon_{('melee', 'ranged', 'magic')[i]}"])
        pray = (3, 2, 1)[style]
        if mask["prayer"][pray]:
            a["prayer"] = pray
        if mask["fight"][2]:
            a["fight"] = 2
        elif mask["fight"][1]:
            a["fight"] = 1
        return a

    # ---- the roles ----
    def gatherer(self, view, a):
        s, sc, pl, mask = view.self, view.sc, view.players, view.mask
        clay = self.clay(s)
        hit = self.attackers(pl)
        if hit and s.hitpoints < 0.5 and clay > 0:  # run home with the pack
            return self.bank(s, mask)
        thief = next((k for k in self.foe_slots(pl) if pl[f"p{k}_distance"] * 64 <= 1.5 and pl[f"p{k}_in_base"] < 0.5
                      and pl[f"p{k}_dying"] < 0.5), None)
        if (hit or thief is not None) and clay > 0 and s.weapon_class > 0:
            return self.strike(pl, mask, hit[0] if hit else thief, a)
        if hit and clay == 0 and s.weapon_class > 0:
            return self.strike(pl, mask, hit[0], a)
        trip = self.trip(s, mask, clay)
        if trip is not None:
            return trip
        if mask["act"][7]:
            return {"act": 7}
        a2 = self.through_field(s, mask, True)
        if a2 is not None:
            return a2
        if s.gathering > 0.5:
            return a
        c = self.pick_class(s, sc, mask)
        if c is None:
            return a
        if s.at_deposit > 0.5 and mask["act"][1] and sc[f"class{c}_distance"] * 64 <= 2.5:
            return {"act": 1}
        return {"go": 9 + c}

    def pick_class(self, s, sc, mask):
        """The class of clay that pays most a tick from here: its points, the odds with its tools, the walk."""
        tool = min(round(s[col] * 5) for _, col in TOOLS)
        free = max(1, round(s.free * 28))
        best, rate = None, 0.0
        claims = self.team.setdefault("claims", {})
        kiln = (sc.kiln_dx, sc.kiln_dy)
        home = max(abs(kiln[0] - sc.table_dx), abs(kiln[1] - sc.table_dy)) * 32
        for c in range(1, 6):
            if sc[f"class{c}_present"] < 0.5 or not mask["go"][9 + c]:
                continue
            per = 4 / chance(tool, c) if c > 1 else 1.0
            dx, dy = sc[f"class{c}_dx"], sc[f"class{c}_dy"]
            tile = (round((s.x + dx) * 64), round((s.y + dy) * 64))
            others = sum(1 for seat, (spot, tick) in claims.items()
                         if seat != self.seat and tile == spot and tick >= self.route_tick - 8)
            n = min(free, sc[f"class{c}_stock"] * 50 / (1 + others))
            # Estimate the full trip via the visible kiln and our table, in running ticks.
            walk = sc[f"class{c}_distance"] * 32
            back = max(abs(dx - kiln[0]), abs(dy - kiln[1])) * 32 + home
            r = 60 * c * n / (walk + n * (per + 1) + back)
            # Keep skilled workers on high-class deposits even when hand gathering nearby looks cheaper.
            if self.seat % 3 and tool > 0:
                r *= 1 + c * c
            if r > rate:
                best, rate = c, r
                claims[self.seat] = (tile, self.route_tick)
        return best

    def thief(self, view, a, tick):
        s, pl, mask = view.self, view.players, view.mask
        clay = self.clay(s)
        trip = self.trip(s, mask, clay)
        if trip is not None:
            return trip
        if mask["act"][7]:
            return {"act": 7}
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
        seen = self.team["seen"]
        pts = [(p, v) for p, v in seen.items() if v[0] >= tick - 15 and (v[1] > 0 or not carriers)]
        if not pts and carriers:
            pts = [(p, v) for p, v in seen.items() if v[0] >= tick - 15]
        if pts:
            p = min(pts, key=lambda pv: max(abs(pv[0][0] - here[0]), abs(pv[0][1] - here[1])))[0]
            return self.walk(s, mask, *p)
        bx, by = self.enemy_base()
        # Search different approaches instead of oscillating on a single tile outside the safe area.
        sign = -1 if bx > 40 else 1
        dx, dy = ((8, 17), (13, 10), (17, 8), (22, 22))[(self.seat + tick // 24) % 4]
        tx, ty = bx + sign * dx, by + sign * dy
        return {} if here == (tx, ty) else self.walk(s, mask, tx, ty)

    def fighter(self, view, a, tick):
        s, sc, pl, mask = view.self, view.sc, view.players, view.mask
        e = self.eat(s, mask)
        if e:
            return e
        if mask["act"][7]:
            return {"act": 7}
        armed = s.weapon_class > 0
        # Return for a higher-class set when workers have stocked the corresponding tables.
        style = self.seat % 3
        weapon = (sc.store_melee_weapon, sc.store_bow, sc.store_mage_weapon)[style]
        armour = (sc.store_melee_armour, sc.store_ranger_armour, sc.store_mage_armour)[style]
        if tick > 180 and weapon > s.weapon_class + 0.1 and not self.attackers(pl) and tick % 100 == self.seat:
            self.refit = True
        if self.refit and s.in_base < 0.5:
            if weapon <= s.weapon_class + 0.1:
                self.refit = False
            else:
                return self.through_field(s, mask, False) or a
        if s.in_base > 0.5:
            self.refit = False
            # rearm from the store: a better weapon, armour, food
            if weapon > s.weapon_class + 0.1 and mask["act"][14 + style * 2] and s.free > 0:
                return {"act": 14 + style * 2}
            if armour > s.armour + 0.1 and mask["act"][15 + style * 2] and s.free * 28 > 8:
                return {"act": 15 + style * 2}
            if round(s.food * 28) < FOOD and sc.store_food > 0 and mask["act"][21]:
                return {"act": 21}
        clay = self.clay(s)
        if s.in_base > 0.5 and armed and s.hitpoints < 0.35:
            return a
        # Finish the kit before leaving the kiln. The first weapon alone used to end this trip.
        if clay and s.at_kiln > 0.5:
            load = ((1, 10, 11, 9), (4, 5, 13, 14, 12), (6, 7, 8, 16, 17, 15))[self.seat % 3]
            order = ([25] if s.familiar < 0.5 and s.pouch <= 0 else []) + list(load[self.made_n:]) + [18]
            got = self.kiln(s, mask, order)
            if got:
                if got["make"] in load:
                    self.made_n = load.index(got["make"]) + 1
                return got
        if not armed and tick < 1200:
            self.made_n = 0
            # its first kit: fragments, shaped at the kiln into a weapon and armour
            if clay >= 8 or (clay > 0 and s.free <= 0):
                got = self.kiln(s, mask, [1, 10, 11, 9, 18])
                if got:
                    return got
            a2 = self.through_field(s, mask, True)
            if a2 is not None:
                return a2
            if s.at_deposit > 0.5 and mask["act"][1]:
                return {"act": 1}
            return {"go": 10} if mask["go"][10] else a
        if clay > 0 and s.free <= 0:
            return self.bank(s, mask)
        hp_out = s.hitpoints < 0.35 and round(s.food * 28) == 0
        if hp_out:
            return self.bank(s, mask)
        a2 = self.through_field(s, mask, True)
        if a2 is not None:
            return a2
        here = (round(s.x * 64), round(s.y * 64))
        foes = [k for k in self.foe_slots(pl) if pl[f"p{k}_in_base"] < 0.5 and pl[f"p{k}_dying"] < 0.5 and pl[f"p{k}_in_fog"] < 0.5]
        hit = [k for k in foes if pl[f"p{k}_attacking_me"] > 0.5]
        if foes:
            call = self.team["call"]
            def score(k):
                at = (here[0] + pl[f"p{k}_dx"] * 64, here[1] + pl[f"p{k}_dy"] * 64)
                called = call is not None and call[0] >= tick - 2 and max(abs(at[0] - call[1][0]), abs(at[1] - call[1][1])) <= 3
                return (pl[f"p{k}_distance"] * 64 - 12 * called - 6 * (k in hit) - 4 * (pl[f"p{k}_clay"] > 0)
                        + 8 * pl[f"p{k}_hitpoints"] + 3 * pl[f"p{k}_armour"])
            k = min(foes, key=score)
            at = (here[0] + pl[f"p{k}_dx"] * 64, here[1] + pl[f"p{k}_dy"] * 64)
            self.team["call"] = (tick, at)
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

    def step(self, view):
        s, mask = view.self, view.mask
        tick = self.route_tick = view.tick
        if s.in_game < 0.5 or s.dying > 0.5:
            return {}
        if self.seat not in self.team["roles"]:
            self.report(s, view.sc)
        self.role = self.team["roles"].get(self.seat, "gatherer")
        self.see(view, tick)
        here = (round(s.x * 64), round(s.y * 64))
        self.still = self.still + 1 if here == self.last else 0
        self.last = here
        a = {}
        e = self.eat(s, mask)
        if e:
            return e
        if mask["act"][30]:
            return {"act": 30}
        if self.role == "thief":
            return self.thief(view, a, tick)
        if self.role == "fighter":
            return self.fighter(view, a, tick)
        return self.gatherer(view, a)
