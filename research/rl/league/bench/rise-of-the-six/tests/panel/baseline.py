# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The rise-of-the-six baseline, held at 1000: four mages whose Blood Barrages hit a whole side at once.

A barrage reaches every brother within a tile of its target, and the brothers walk up to whoever comes through the portal,
so the team lands on one tile, casts into the three that gather there and goes back through while the next cast is
readied: off a spin, a blast or a meteor, or to the side where a round of spells does more. Nobody is brought down before
all six are low, since each death heals the rest and the fallen rise after 50 ticks: then the nearest his death first,
quickly. Dharok is left alone while he soaks, and whoever stands beside him; Torag is hit while he pins a mate.
Each seat prays against whoever swings next, saves its prayer from a bind, stands beside Guthan when speared, eats a shark
under 55% hitpoints and a karambwan with it lower, and drinks a brew then, and a restore before the next cast, which a
brew has made it forget. The front seat, whom the brothers go for, brings a beast of burden's supplies. Never leaves."""

import math

SLOTS = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")
AHRIM, DHAROK, GUTHAN, KARIL, TORAG, VERAC = range(6)
MELEE, MAGIC, MISSILES = 3, 1, 2  # the prayer head's options
SWINGS = {AHRIM: (MAGIC, 10), KARIL: (MISSILES, 10)}  # the prayer that stops him, how hard he hits; the rest melee, 16
PRAYERS = {MAGIC: "protect_magic", MISSILES: "protect_missiles", MELEE: "protect_melee"}
RING = {"here": (0, 0), "n": (0, 1), "ne": (1, 1), "e": (1, 0), "se": (1, -1), "s": (0, -1), "sw": (-1, -1), "w": (-1, 0), "nw": (-1, 1)}
WEST, EAST, RIFT = 39, 45, 42  # columns: a seat this far in is within the portal's reach; the rift between the sides
HARD = {AHRIM: 2.6, KARIL: 1.4}  # how many times the spells another takes: Ahrim resists most
LOW, KEEP = 0.3, 0.06  # all this low (Ahrim and Karil by HARD): bring them down; until then none goes under KEEP
RISE = 35  # ticks after a death by which the next must be dying, less 45 for each whole brother's work left


def kit(prayer, defence, sets, food, combo, pots, casts, pet="", rest="50,{},1,99,1,{},99"):
    return (f"stats={rest.format(defence, prayer)};sets=4675,{sets};items=;food=385x{food};combo=3144x{combo};pots={pots};boosts=;eagle=0;mystic=1;"
            f"smite=0;ammo=0x0;runes=1;book=ancient;quests=;more_runes=560x{4 * casts},565x{4 * casts},566x{casts}" + (f";familiar={pet}" if pet else ""))


class Bot:
    def team(self, gold, levels, seats):
        if gold == 2_000_000:
            blue, dark = (f"4089,{robes},1712,7460,2414,4097,1540" for robes in ("4091,4093", "4101,4103"))
            return [kit(45, 25, blue, 10, 3, "0,0,2,0,2,2", 50, "tortoise")] + [kit(45, 28, x, 12, 4, "0,0,3,0,1,1", 50) for x in (dark, blue, dark)]
        if gold == 30_000_000:
            ahrims = "4708,4712,4714,1712,7462,2414,6920,6889,6731"
            return [kit(60, 70, ahrims, 11, 3, "0,0,2,0,2,2", 500, "yak")] + [kit(90, 95, ahrims, 11, 4, "0,0,2,0,2,2", 500)] * 3
        if gold == 120_000_000:
            return [kit(99, 99, "4708,4712,16011,1712,7462,2414,6920,6889,6731", 11, 3, "0,0,2,0,2,2", 300, "yak")] * 4
        return [kit(99, 99, "14664,16010,16011,19735,7462,14663,6920,13738,6731", 11, 3, "0,0,2,0,2,2", 1000, "yak", "99,99,99,99,99,99,99")] * 4

    def __init__(self):
        self.t = 0
        self.crossed = -99
        self.safe = {True: 0, False: 0}  # when the floor at the west's landing and the east's is clear again
        self.brewed = False  # a brew drunk and no restore since
        self.at, self.stuck = None, 0
        self.up, self.fell = 6, 0

    def step(self, view):
        self.t += 1
        s, n, h = view.self, view.npcs, view.hazard
        ok = lambda head, k: bool(view.mask[head][k])  # noqa: E731
        up = [k for k in range(6) if n[f"{SLOTS[k]}_alive"] > 0.5]
        a = self.keep(view, ok, up)
        here = round(s.x * 16), round(s.y * 16)
        self.stuck = self.stuck + 1 if self.at == here else 0
        self.at = None
        if h.held > 0.5 or not up:
            return a
        if h.bound > 0.5 and (h.bind_dx or h.bind_dy) and s.prayer > 0 and ok("move", 1):
            return a | {"move": 1}
        if h.speared > 0.5 and ok("move", 3):
            return a | {"move": 3}
        return a | (self.dodge(view, ok, up, here) or self.fight(view, ok, up, here))

    def keep(self, view, ok, up):
        """The prayer, the food, the potions and the familiar."""
        s, n, f = view.self, view.npcs, view.familiar
        a = {}
        load = {MELEE: 0.0, MISSILES: 0.0, MAGIC: 0.0}
        for k in up:
            if n[f"{SLOTS[k]}_attacking_me"] > 0.5:
                prayer, hard = SWINGS.get(k, (MELEE, 16 + (51 * (1 - n.guard_1_hitpoints) if k == DHAROK else 0)))
                load[prayer] += hard * (300 if n[f"{SLOTS[k]}_ticks_to_next_attack"] * 8 < 1.1 else 1)
        want = max(load, key=load.get)
        if s[PRAYERS[want]] < 0.5 and ok("prayer", want):
            a["prayer"] = want
        if s.boost_on < 0.5 and ok("boost", 1):
            a["boost"] = 1
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        hungry = hp < (0.67 if view.hazard.realm > 0.5 else 0.55)
        if hungry:
            food = next((k for k in ((3, 1, 2) if hp < 0.42 else (1, 2)) if ok("food", k)), 0)
            if food:
                a["food"] = food
        prayer = s.prayer * 99
        wants = (6, self.brewed), (5, hp < 0.56 or (hungry and "food" not in a)), (4, prayer < 25), (6, prayer < 20), (8, s.poisoned > 0.5)
        potion = next((k for k, w in wants if w and ok("potion", k)), 0)
        if potion:
            a["potion"] = potion
            self.brewed = potion == 5 or (self.brewed and potion != 6)
        stock = (3, s.free_slots * 28 > 3 or s.food < 0.4), (5, s.brew_doses < 0.4), (4, s.prayer_doses < 0.4), (6, s.restore_doses < 0.4)
        if ok("familiar", 1) and (hp < 0.75 or f.with_tortoise > 0.5):
            a["familiar"] = 1
        elif ok("familiar", 2):
            a["familiar"] = 2
        elif s.free_slots > 0:
            k = next((k for k, w in stock if w and ok("familiar", k)), 0)
            if k:
                a["familiar"] = k
        if ok("inventory", 1):
            a["inventory"] = 1
        return a

    def places(self, n, up):
        return {k: (round(n[f"{SLOTS[k]}_dx"] * 16), round(n[f"{SLOTS[k]}_dy"] * 16)) for k in up}

    def dodge(self, view, ok, up, here):
        """Off a tile a mark lands on, at the last tick that is still in time: by the portal where that will do, else on foot."""
        s, h = view.self, view.hazard
        if not h.here_lands > 0:
            return None
        lands, need = 9 - 9 * h.here_lands, math.ceil(h.clear_distance * 8 - 0.01)
        realm, west = h.realm > 0.5, h.west > 0.5
        size = h.here_damage * 99 / (2 if realm else 1)
        others = any((here[0] + x < RIFT) != west for x, _ in self.places(view.npcs, up).values())
        if (others or need >= (2 if realm else 3)) and self.outside(here, west) == 0 and ok("move", 4):
            if lands <= (s.ticks_to_next_attack * 8 >= 1):
                self.safe[west] = self.t + round(lands) + (11 if 23 < size <= 31 else 7 if 13 < size <= 20 else 2)  # a spin and a blast go on
                self.crossed = self.t
                return {"move": 4}
        elif lands + 1 <= need:
            self.at = here
            if self.stuck:  # the way is blocked: any step, to the tile whose mark lands last
                marks = {d: 9 - 9 * h[f"{d}_lands"] if h[f"{d}_lands"] > 0 else 9 for d in RING}
                ways = [(-marks[d], abs(x) + abs(y), i) for i, (d, (x, y)) in enumerate(RING.items()) if i and ok("tile", i)]
                if ways:
                    return {"tile": min(ways)[2]}
            if ok("move", 1):
                return {"move": 1}
        return None

    def outside(self, here, west):
        """Tiles to where the portal takes a player at once."""
        return max(0, WEST - here[0] if west else here[0] - EAST)

    def fight(self, view, ok, up, here):
        s, n, h = view.self, view.npcs, view.hazard
        west = h.west > 0.5
        pos = self.places(n, up)
        side = [k for k in up if (here[0] + pos[k][0] < RIFT) == west]
        across = [k for k in up if k not in side]
        reloading = s.ticks_to_next_attack * 8 >= 1
        near = lambda j, k: max(abs(pos[j][0] - pos[k][0]), abs(pos[j][1] - pos[k][1])) <= 1  # noqa: E731
        soaked = lambda k: DHAROK in pos and n.guard_1_shielded > 0.5 and near(k, DHAROK)  # noqa: E731
        work = {k: n[f"{SLOTS[k]}_hitpoints"] * HARD.get(k, 1) for k in up}
        if len(up) < self.up:
            self.fell = self.t
        self.up = len(up)
        finish = len(up) < 6 or max(work.values()) <= LOW
        next_ = min(up, key=lambda k: work[k] - 0.2 * (k == DHAROK) + 0.15 * (k in across) + 0.3 * soaked(k))
        hurry = len(up) < 6 and self.t - self.fell >= RISE - 45 * work[next_]

        def worth(k, of):
            """What a barrage at [k] does: the work left in everybody it hits."""
            hit = [j for j in of if near(j, k)]
            if hurry:
                return 10 * (next_ in hit) + sum(work[j] for j in hit)
            return sum((0.5 if j == AHRIM and h.flight > 0.5 else 1) * (work[j] + 0.1 + 0.2 * (finish and j == DHAROK))
                       if finish or work[j] / HARD.get(j, 1) > KEEP else -0.3 for j in hit)

        best = lambda of: max((worth(k, of) for k in of if not soaked(k)), default=0)  # noqa: E731
        fit = [k for k in side if ok("target", k + 1) and not soaked(k)]
        if not across:
            go = False
        elif not side:
            go = True
        elif self.t <= 12 and len(up) == 6:
            go = west  # the first stack is the east's
        elif all(soaked(k) for k in side):
            go = not all(soaked(k) for k in across)
        elif h.ally_held > 0.5 and TORAG in across and not soaked(TORAG):
            go = True  # a round of spells breaks his pin
        else:
            go = self.t - self.crossed >= 6 and best(across) >= 1.3 * best(side) + 0.1
        if go and self.t >= self.safe[not west] and (reloading or not fit or max(worth(k, side) for k in fit) <= 0) and ok("move", 4):
            self.crossed = self.t
            return {"move": 4}
        if not across and all(k in (AHRIM, KARIL) for k in side):  # nobody left to stack: out of a blast's reach, in a spell's
            if reloading and min(max(abs(x), abs(y)) for x, y in pos.values()) < 3 and ok("move", 2):
                return {"move": 2}
        elif reloading and self.outside(here, west) > 1 and ok("move", 4):
            return {"move": 4}
        if not fit:  # stop casting at a brother who soaks it
            return {"move": 2} if s.attacking > 0.5 and any(s[f"target_{SLOTS[k]}"] > 0.5 for k in side) and ok("move", 2) else {}
        fit = [k for k in fit if pos[k] != (0, 0)]  # a cast at one on the seat's own tile walks it off the team's
        if not fit or self.brewed:
            return {}
        k = TORAG if h.ally_held > 0.5 and TORAG in fit else max(fit, key=lambda k: (worth(k, side), work[k]))
        return {"attack": 1, "target": k + 1}
