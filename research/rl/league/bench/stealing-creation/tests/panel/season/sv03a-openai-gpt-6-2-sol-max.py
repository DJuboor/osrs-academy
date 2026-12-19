"""Stealing Creation policy for all four Academy team brackets.

Gatherers make their first tools from fragments and upgrade them with higher
classes of clay. They shape clay into rune stacks for bulk deposits.
Raiders use clay daggers, share sightings and contest the busiest sites.
"""
import weakref

EMPTY = "sets=;items=;food=385x0;combo=3144x0;pots=0,0,0,0,0,0;boosts=;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests="
TOOL_MAKES = (20, 21, 22, 23)
TOOL_FIELDS = ("pickaxe", "hatchet", "harpoon", "net")
CLAY_FIELDS = ("clay1", "clay2", "clay3", "clay4", "clay5")
NONE = {}
ENTER = {"act": 8}
BANK = {"act": 3}
GO = tuple({"go": i} for i in range(24))
MAKE = tuple({"make": i} for i in range(27))
DIG = {"act": 1}
EAT = {"act": 4}
SIP = {"act": 5}

groups = weakref.WeakValueDictionary()


class TeamMemory:
    def __init__(self):
        self.kilns = set()
        self.plots = {}
        self.routes = {}
        self.sightings = {}
        self.intents = {}
        self.sites = {}
        self.attack_sites = {}


def encode(stats, skills):
    return "stats=" + ",".join(map(str, stats)) + ";" + EMPTY + ";skills=" + ",".join(map(str, skills))


def distance(x, y, xx, yy):
    return max(abs(x - xx), abs(y - yy))


class Economy:
    made = 0

    def __init__(self):
        self.instance = Economy.made
        Economy.made += 1
        self.team_memory = None
        self.last = None
        self.still = 0
        self.job = ""
        self.tool_order = None
        self.blocked = {}
        self.target = None
        self.last_walk = (0, -100)
        self.guard_item = False
        self.armory = 0
        self.last_threat = -100
        self.threat_point = None

    def walk(self, go, mask, job):
        if not mask[go]:
            return NONE
        if self.still >= 5 and self.job == job:
            n = self.still - 5
            return GO[(self.seat * 3 + n + n // 8) % 8 + 1]
        previous, when = self.last_walk
        if self.job == job and previous == go and self.when - when < 3 and self.still <= 1:
            return NONE
        self.last_walk = (go, self.when)
        return GO[go]

    def step(self, view):
        s = view.self
        a = view.mask["act"]
        if view.tick == 0 or not s.in_game or s.dying or not a[0]:
            return NONE
        if self.tool_order is None:
            skills = tuple(map(int, self.loadout.split(";skills=")[1].split(",")))
            primary = self.seat % 4
            self.tool_order = (primary,) + tuple(i for i in range(4) if i != primary and skills[i] >= 20)
            self.skill_caps = tuple(min(5, skills[i] // 20 + 1) for i in range(4))
            self.tool_caps = tuple(min(5, skills[4 + i // 2] // 20 + 1) for i in range(4))
        sc = view.sc
        tick = self.when = view.tick
        go = view.mask["go"]
        mk = view.mask["make"]
        x = round(s.x * 64)
        y = round(s.y * 64)
        here = (x, y)
        if self.last == here:
            self.still += 1
        else:
            self.last = here
            self.still = 0
        kx = x + round(sc.kiln_dx * 64)
        ky = y + round(sc.kiln_dy * 64)
        tx = x + round(sc.table_dx * 64)
        ty = y + round(sc.table_dy * 64)
        kilns = self.team_memory.kilns
        kilns.add((kx, ky))
        available = round(s.free * 28)
        clay = tuple(round(s[name] * 28) for name in CLAY_FIELDS)
        count = sum(clay)
        tools = tuple(round(s[name] * 5) for name in TOOL_FIELDS)
        main = self.tool_order[0]
        home_distance = sc.table_distance * 64
        cargo = round(s.elemental * 300) + round(s.catalytic * 300)
        time = 2001 - tick

        if s.in_base:
            self.job = ""
            if cargo or count or (not s.at_table and available < 28 - sum(t > 0 for t in tools)):
                return BANK if a[3] else GO[16]
            if a[8]:
                return ENTER
            return self.walk(17, go, "base")

        if a[4] and s.hitpoints < (0.66 if s.attackers else 0.48):
            return EAT
        if a[5] and s.attackers and s.prayer < 0.04:
            return SIP

        value = 15 * sum(i * clay[i - 1] for i in range(1, 6)) + 2 * cargo
        kd = sc.kiln_distance * 64
        soon = 18 + home_distance * 0.75
        craft_now = count >= 3 and time < soon + kd + count * 7 and time > soon + kd * 0.55 + count
        threat = tick - self.last_threat < 90
        # Save long trips until the pack has enough value or the clock is low.
        bank_now = self.job == "bank" or (cargo > 1250 and home_distance <= 21) or (cargo > (2600 if threat else 5300))
        bank_now = bank_now or (value > 0 and time < soon)
        bank_now = bank_now or (value > 0 and self.job == "kiln" and count == 0 and time < soon + 50)
        if not available and not count:
            bank_now = True
        if a[6] and available > 1 and not bank_now and not s.attackers:
            return {"act": 6}
        if bank_now:
            action = ENTER if a[8] else self.walk(17, go, "bank")
            self.job = "bank"
            return action

        need = 0
        desired = 0
        for i in self.tool_order:
            c = min(self.tool_caps[i], self.skill_caps[i])
            upgrade = next((j for j in range(c, tools[i], -1) if clay[j - 1]), 0)
            if upgrade > desired:
                desired, need = upgrade, TOOL_MAKES[i]
        to_kiln = round(sc.kiln_distance * 64)
        first = tools[main] == 0
        upgrade_soon = ((first and count >= 7 + self.seat % 5)
                        or (first and count and (not sc.class1_present or sc.class1_distance > 0.22))
                        or (not first and desired > 1 and time > 250
                            and (count >= 5 or to_kiln <= 14)
                            and (self.levels != 41580 or count >= 5 or s.at_kiln)))
        if s.at_kiln and count and (self.job == "kiln" or not available or need or craft_now):
            self.job = "kiln"
            if need and mk[need]:
                return MAKE[need]
            if self.seat in (2, 3, 6, 7) and tick < 850 and self.armory < 2 and (clay[4] or clay[3]) and mk[3]:
                self.armory += 1
                return MAKE[3]
            if mk[7]:
                return MAKE[7]
        if count and (not available or self.job == "kiln" or need and upgrade_soon or craft_now):
            if self.still > 12 and self.job == "kiln" and not available:
                self.job = "bank"
                return ENTER if a[8] else GO[17]
            action = self.walk(15, go, "kiln")
            self.job = "kiln"
            return action
        if s.gathering and available:
            self.job = "gather"
            return NONE

        score = -1000.0
        best = 0
        plots = self.team_memory.plots
        row = sc.array
        for i in range(5):
            j = i * 5
            if not row[j] or not go[i + 10]:
                continue
            c = i + 1
            px = x + round(float(row[j + 1]) * 64)
            py = y + round(float(row[j + 2]) * 64)
            dest = (px, py, c)
            d = float(row[j + 3]) * 64
            stock = float(row[j + 4]) * 50
            types = tuple(z for z in self.tool_order if self.skill_caps[z] >= c)
            if len(types) == 1 and c > 1:
                plots[dest] = types[0]
            # Fragments are instant. Worked deposits roll once per four ticks.
            if c == 1:
                pace = 1.0
            else:
                kind = plots.get(dest)
                cls = tools[kind] if kind is not None else sum(tools[z] for z in types) / max(1, len(types))
                pace = 4.0 / ((20.0 + 30.0 * cls / c) / 100.0 if cls else 0.06)
            batch = min(max(1, available), stock)
            kd = min(distance(px, py, qx, qy) for qx, qy in kilns)
            utility = c * batch / (batch * (pace + 1.0) + 0.65 * (d + kd) + 2)
            own_dist = distance(px, py, tx, ty)
            if own_dist > 52:
                utility *= 1.0 - min(0.39, (own_dist - 52) / 115)
            if c == 1 and d < 21:
                utility *= 1.08
            if c > 1 and tools[main] and need == 0 and c > min(tools[z] for z in types) and time > 270:
                utility += 0.20 / (1.0 + d / 30.0)
            if self.job == "walk" and self.target == dest:
                utility *= 1.18
            if self.threat_point and tick - self.last_threat < 145:
                danger = distance(px, py, *self.threat_point)
                if danger < 12:
                    utility *= 0.27 + 0.055 * danger
            if self.blocked.get(dest, 0) > tick:
                utility *= 0.10
            if utility > score:
                score, best = utility, c
                target, best_d = dest, d
        if best:
            nearby = bool(a[1]) and (best_d <= 2)
            if nearby:
                self.still = 0
                self.job = "gather"
                return DIG
            if self.job == "walk" and self.still >= 8 and target == self.target:
                self.blocked[target] = tick + 75
            action = self.walk(best + 9, go, "walk")
            self.target = target
            self.job = "walk"
            if a[28] and self.still > 4:
                return NONE if s.bashing else {"act": 28}
            if a[27] and self.still > 3:
                return {"act": 27}
            return action
        self.job = "bank" if value else ""
        if value:
            return ENTER if a[8] else GO[17]
        return NONE

RAID_COUNTS = {6000: 6, 8000: 7, 10000: 7, 41580: 8}
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))
EQUIP = {"act": 7}


def raid_count(levels):
    return RAID_COUNTS.get(levels, 7)


def raider_stats(levels):
    if levels == 6000:
        return [85, 28, 99, 48, 1, 43, 1], [1] * 14
    stats = [99, 50, 99, 66, 1, 43, 15]
    skills = [1] * 14
    if levels >= 10000:
        stats = [99, 65, 99, 74, 1, 43, 45]
        skills[13] = 45
    return stats, skills


class Bot(Economy):
    def __init__(self):
        super().__init__()
        self.raid_job = ""
        self.gear_steps = []
        self.last_moves = {}
        self.last_direction = 0
        self.patrol = 0
        self.scan_point = None
        self.retry_equip = 0
        self.last_built = -1000
        self.raid_target = None
        self.raid_still = 0

    def team(self, gold, levels, seats):
        if levels == 41580:
            return [encode([99] * 7, [99] * 14)] * seats
        count = raid_count(levels)
        stats, skills = raider_stats(levels)
        raid = encode(stats, skills)
        worker_count = seats - count
        left = levels - (sum(stats) + sum(skills)) * count
        team = []
        for i in range(worker_count):
            budget = (left + i) // worker_count
            primary = i % 4
            skills = [1] * 14
            skills[primary] = skills[4 + primary // 2] = skills[9] = 80
            stats = [1, 1, 1, 10, 1, 1, 1]
            extra = budget - 267
            if levels >= 8000:
                secondary = min(79 if levels >= 10000 else 59, extra)
                skills[primary ^ 1] += secondary
                extra -= secondary
            if levels >= 10000 and extra >= 42:
                stats[5] = 43
                extra -= 42
            stats[1] += extra // 4
            hp = extra - extra // 4
            stats[3] += min(hp, 89)
            stats[6] += max(0, hp - 89)
            team.append(encode(stats, skills))
        return team + [raid] * count

    def observe_enemies(self, view, x, y):
        rows = view.players.array.reshape(39, 18)
        enemies = []
        styles = [0.0, 0.0, 0.0]
        for slot, p in enumerate(rows):
            if not p[1]:
                break
            if p[12] or p[15]:
                continue
            dx, dy = round(float(p[3]) * 64), round(float(p[4]) * 64)
            d = max(abs(dx), abs(dy))
            tile = (x + dx, y + dy)
            style = 0 if p[9] else 1 if p[8] else 2
            armed = float(p[10])
            if p[14]:
                styles[style] += (0.6 + armed) / (1 + d * 0.15)
            enemies.append((slot, tile, d, float(p[6]), armed, float(p[11]), float(p[16]), bool(p[14]), style, bool(p[2])))
        return enemies, styles

    def step(self, view):
        s = view.self
        if view.tick == 0 or not s.in_game:
            return NONE
        if self.team_memory is None:
            # Number of the first constructor in this team's group of seats.
            number = self.instance - self.seat
            team = groups.get(number)
            if team is None:
                team = TeamMemory()
                groups[number] = team
            self.team_memory = team
        if s.dying:
            self.raid_job = ""
            self.gear_steps.clear()
            self.raid_target = None
            return NONE
        a = view.mask["act"]
        if not a[0]:
            return NONE
        if self.seat >= 20 - raid_count(self.levels):
            return self.raid(view)
        if view.tick % 6 == self.seat % 6:
            self.report_sites(view)
        if self.guard_item and a[7]:
            self.guard_item = False
            return EQUIP
        if s.at_kiln and not s.weapon_class and self.levels == 41580 and view.mask["make"][3]:
            imminent = bool(s.attackers)
            if not imminent:
                x, y = round(s.x * 64), round(s.y * 64)
                imminent = any(view.tick - seen < 50 and distance(x, y, *point) < 18 for point, seen in self.team_memory.attack_sites.items())
            if imminent:
                self.guard_item = True
                return MAKE[3]
        action = self.economic_step(view) if s.attackers else super().step(view)
        if (s.protect_melee or s.protect_missiles or s.protect_magic) and not s.attackers:
            return dict(action, prayer=4)
        return action

    def economic_step(self, view):
        s, sc, m = view.self, view.sc, view.mask
        x, y = round(s.x * 64), round(s.y * 64)
        enemies, styles = self.observe_enemies(view, x, y)
        prayer = self.protection(s, m["prayer"], styles)
        self.last_threat = view.tick
        self.threat_point = (x, y)
        self.team_memory.attack_sites[(x // 5 * 5, y // 5 * 5)] = view.tick
        if m["act"][4] and s.hitpoints < 0.75:
            return {"act": 4, "prayer": prayer}
        if s.weapon_melee and self.levels == 41580 and s.hitpoints > 0.34 and s.attackers <= 0.11:
            foes = [p for p in enemies if p[7] and p[2] < 4]
            if foes:
                enemy = min(foes, key=lambda p: (p[2], p[3]))
                return {"fight": 1, "target": enemy[0] + 1, "prayer": prayer}
        if not s.in_base and (s.attackers > 0.08 or s.hitpoints < 0.7):
            if m["act"][22]:
                return {"act": 22, "prayer": prayer}
            if sc.fog_present and sc.fog_distance < 0.13 and m["go"][19]:
                return {"go": 19, "prayer": prayer}
            self.job = "bank"
        action = super().step(view)
        return dict(action, prayer=prayer) if prayer else action

    @staticmethod
    def protection(s, allowed, styles):
        top = max(range(3), key=styles.__getitem__)
        old = 0 if s.protect_magic else 1 if s.protect_missiles else 2 if s.protect_melee else -1
        if styles[top] > 0:
            return top + 1 if top != old and allowed[top + 1] else 0
        return 4 if old >= 0 else 0

    def report_sites(self, view):
        s, row = view.self, view.sc.array
        x, y = round(s.x * 64), round(s.y * 64)
        tick = view.tick
        sites = self.team_memory.sites
        for c in range(5):
            j = c * 5
            if not row[j]:
                continue
            tile = (x + round(float(row[j + 1]) * 64), y + round(float(row[j + 2]) * 64), c + 1)
            stock = round(float(row[j + 4]) * 50)
            before = sites.get(tile)
            if before:
                old, changed, _ = before
                sites[tile] = (stock, tick if stock < old else changed, tick)
            else:
                sites[tile] = (stock, tick if stock < 24 + 240 * (c + 1) else -500, tick)

    def navigation(self, x, y, target, tick, go):
        here = (x, y)
        if not go[1]:
            self.last_direction = 0
            return NONE
        moved = self.raid_target != here
        if moved:
            self.last_moves[here] = tick
        if self.raid_target is not None and self.last_direction:
            start = self.raid_target
            self.team_memory.routes[(start[0], start[1], self.last_direction)] = (here, tick)
        self.raid_target = here
        destx, desty = target
        best_value, best = -1e9, 0
        known = self.team_memory.routes
        for i, (dx, dy) in enumerate(DIRS, 1):
            guess = (x + dx, y + dy)
            rec = known.get((x, y, i))
            if rec is not None:
                reached, when = rec
                if reached != here or tick - when <= 30:
                    guess = reached
            gx, gy = guess
            if not (0 <= gx <= 95 and 0 <= gy <= 95):
                continue
            recent = self.last_moves.get(guess, -100)
            score = -max(abs(destx - gx), abs(desty - gy)) - 0.22 * (abs(destx - gx) + abs(desty - gy))
            if tick - recent < 13:
                score -= 3 + 0.23 * (13 - tick + recent)
            if guess == here:
                score -= 20
            if i == self.last_direction:
                score += 0.12
            if score > best_value:
                best_value, best = score, i
        self.last_direction = best
        return GO[best]

    def raid(self, view):
        s, sc, mk = view.self, view.sc, view.mask["make"]
        a, go = view.mask["act"], view.mask["go"]
        tick = self.when = view.tick
        x, y = round(s.x * 64), round(s.y * 64)
        here = (x, y)
        builder = self.seat == 20 - raid_count(self.levels)
        if self.last == here:
            self.raid_still += 1
        else:
            self.raid_still = 0
        self.last = here
        clay = round(sum(s[k] for k in CLAY_FIELDS) * 28)
        free = round(s.free * 28)
        food = round(s.food * 28)
        potions = round(s.potions * 28)
        cargo = round((s.elemental + s.catalytic) * 300) * 2 + 15 * sum(round(s[k] * 28) * i for i, k in enumerate(CLAY_FIELDS, 1))
        low_side = x + round(sc.table_dx * 64) < 48
        ex, ey = ((91, 83) if low_side else (4, 12))
        enemies, styles = self.observe_enemies(view, x, y)
        memory = self.team_memory
        prayer = self.protection(s, view.mask["prayer"], styles)
        if tick % 9 == self.seat % 9:
            self.report_sites(view)
            memory.sightings = {tile: data for tile, data in memory.sightings.items() if tick - data[0] <= 38}
            for _, tile, _, hp, gear, armour, pack, incoming, _, _ in enemies:
                memory.sightings[tile] = (tick, pack, gear)
        if s.in_base:
            if self.raid_job == "loot":
                if a[2]:
                    self.raid_job = ""
                    return {"act": 2}
                if cargo or (not s.at_table and free < 26 - food - potions):
                    return GO[16]
                self.raid_job = ""
            if a[7] and self.retry_equip:
                self.retry_equip = 0
                return EQUIP
            if a[14] and sc.store_melee_weapon > s.weapon_class and free:
                self.retry_equip = 1
                return {"act": 14}
            return ENTER if a[8] else GO[17] if go[17] else NONE

        if self.raid_job == "loot" or cargo > 6300 or (cargo > 1600 and free <= 1 and not enemies) or (cargo > 220 and 2000 - tick < sc.table_distance * 56 + 20):
            self.raid_job = "loot"
            if a[4] and s.hitpoints < 0.75:
                return {"act": 4, "prayer": prayer}
            return {"act": 8, "prayer": prayer} if a[8] else {"go": 17, "prayer": prayer} if go[17] else NONE

        if a[4] and s.hitpoints < (0.93 if s.attackers == 0 else 0.77):
            return {"act": 4, "prayer": prayer}
        if a[5] and s.attackers and s.prayer < 0.075:
            return {"act": 5, "prayer": prayer}

        if s.weapon_melee == 0 and self.raid_job != "gear":
            self.raid_job = "gear"
            self.gear_steps = [3, 10, 11, 9, 19, 24, 24, 24, 24, 18] if builder else [3, 10, 11, 9, 19, 19, 18, 18, 18, 18]
        if self.raid_job == "gear":
            if a[7] and (s.weapon_class == 0 or not tick % 2):
                action = {"act": 7, "prayer": prayer}
                if s.at_kiln and self.gear_steps and mk[self.gear_steps[0]]:
                    action["make"] = self.gear_steps.pop(0)
                return action
            minimum = 10 if tick < 80 else 6
            if clay >= minimum or (clay and s.at_kiln) or (clay and sc.class1_distance >= 0.26):
                if s.at_kiln:
                    if self.gear_steps and mk[self.gear_steps[0]]:
                        return MAKE[self.gear_steps.pop(0)]
                    if a[7]:
                        return EQUIP
                    self.raid_job = "patrol"
                else:
                    return self.walk(15, go, "")
            elif s.weapon_melee == 0:
                if a[6] and free > 1:
                    return {"act": 6}
                if a[1] and not s.gathering:
                    return DIG
                if s.gathering:
                    return NONE
                if sc.class1_present and go[10]:
                    return GO[10]
                self.raid_job = "patrol"
            else:
                self.raid_job = "patrol"

        if builder and s.barriers >= 4 / 28 - 0.001 and a[25] and distance(x, y, ex, ey) < 20:
            rx, ry = x + round(sc.ring_dx * 64), y + round(sc.ring_dy * 64)
            kiln = (83, 83) if low_side else (11, 11)
            on_kiln = (rx // 8, ry // 8) == (kiln[0] // 8, kiln[1] // 8)
            on_own_side = distance(x, y, ex, ey) >= 17
            if on_kiln or (not on_own_side and sc.ring_site >= 0.59 and not enemies):
                self.last_built = tick
                return {"act": 25, "prayer": prayer}
        best = -1e9
        chosen = None
        assigned = memory.intents
        for row in enemies:
            slot, tile, dist, hp, weapon, armour, pack, incoming, focus_style, focused = row
            if dist > 12 and not focused:
                continue
            friendly = 0
            for seat, (where, when) in assigned.items():
                if seat != self.seat and tick - when <= 2 and where == tile:
                    friendly += 1
            score = 2.3 * weapon + 2.8 * pack + 2.7 * incoming + 2.4 * (1 - hp) - 0.41 * dist - 1.0 * armour
            score += 0.6 * focused - friendly * (0.50 if weapon >= 0.6 else 1.4)
            if dist <= 2:
                score += 1.8
            if self.raid_still > 20 and dist >= 2 and focused:
                if not incoming:
                    continue
                score -= 4
            if score > best:
                best, chosen = score, row
        if chosen is not None and (s.weapon_melee or chosen[3] < 0.19):
            slot, tile, dist, hp, weapon, armour, pack, attacking, style, focus = chosen
            assigned[self.seat] = (tile, tick)
            self.last_direction = 0
            self.raid_target = None
            action = {"fight": 1, "target": slot + 1, "prayer": prayer}
            if dist <= 1 and free >= 2 and pack > 0 and not s.in_combat:
                action["act"] = 29
            elif a[6] and free > 1 and dist >= 2:
                action["act"] = 6
            return action

        if not enemies and s.at_kiln and clay and free < 4 and mk[7]:
            return MAKE[7]
        if a[6] and free > 1:
            self.last_direction = 0
            return {"act": 6, "prayer": prayer}
        if go[18] and sc.clay_distance <= 0.13 and self.raid_still < 5:
            return GO[18]
        if a[27] and (self.raid_still > 4 or (builder and tick - self.last_built < 15)):
            return {"act": 27}
        if a[28] and self.raid_still > 6:
            return NONE if s.bashing else {"act": 28}

        if tick % 7 == self.seat % 7 or self.scan_point is None:
            point = None
            best = -1e9
            for tile, (when, pack, weapon) in memory.sightings.items():
                age = tick - when
                d = distance(x, y, *tile)
                if age > 38 or d < 7:
                    continue
                val = 7 * pack + 2 * weapon - 0.23 * d - age / 5
                if val > best:
                    point, best = tile, val
            if self.seat % 3 == 0 and tick > 70:
                for tile, when in memory.attack_sites.items():
                    age = tick - when
                    d = distance(x, y, *tile)
                    if age < 34 and 6 <= d <= 30:
                        val = 7.3 - 0.13 * d - 0.09 * age
                        if val > best:
                            point, best = tile, val
            if tick > 95:
                for tile, (stock, changed, examined) in memory.sites.items():
                    age = tick - changed
                    sx, sy, cls = tile
                    d = distance(x, y, sx, sy)
                    if age > 90 or d < 5 or not stock or distance(sx, sy, ex, ey) > 57:
                        continue
                    val = 3.3 + 0.5 * cls - 0.29 * d - age / 15 - max(0, 20 - stock) * 0.1
                    if val > best:
                        point, best = (sx, sy), val
            if point is None:
                pts = [(ex, ey), (83, 83), (68, 84), (84, 68), (61, 61), (53, 81), (81, 53)] if low_side else [(ex, ey), (12, 12), (27, 11), (11, 27), (34, 34), (42, 14), (14, 42)]
                if builder and not self.patrol and s.barriers > 0.14 and tick < 400:
                    pts[0] = (83, 83) if low_side else (11, 11)
                ix = (self.patrol + (self.seat % 2 if self.patrol else 0)) % len(pts)
                point = pts[ix]
                if distance(x, y, *point) < 4:
                    self.patrol += 1
            self.scan_point = point
        if self.raid_still in (5, 10, 15) and not s.frozen:
            dx, dy = self.scan_point
            current = distance(x, y, dx, dy)
            options = []
            for g, ox, oy in ((15, sc.kiln_dx, sc.kiln_dy), (10, sc.class1_dx, sc.class1_dy), (21, sc.altar_dx, sc.altar_dy)):
                if go[g]:
                    px, py = x + round(ox * 64), y + round(oy * 64)
                    near = distance(x, y, px, py)
                    if 4 <= near <= 35 and distance(px, py, dx, dy) < current - 2:
                        options.append((distance(px, py, dx, dy) + 0.3 * near, g))
            if options:
                self.last_direction = 0
                self.raid_target = None
                return GO[min(options)[1]]
        return self.navigation(x, y, self.scan_point, tick, go)
