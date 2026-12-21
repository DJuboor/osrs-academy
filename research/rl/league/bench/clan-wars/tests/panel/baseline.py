# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Clan Wars. Call a target together, but split the approach across both wings and the centre.
Vary each wave with the visible starting draw. Keep the policy reproducible on the same seed.
Casters barrage the group worth most from the edge of their reach; bows pile the weakest enemy in theirs.
"""

CLANS = {}  # what each clan's seats share: CLANS[made // 20]
FOES, ALLIES = 20, 19
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))
WEAPONS = ("weapon_melee", "weapon_ranged", "weapon_magic")
PRAYERS = (3, 2, 1)  # against melee, ranged, magic
SPELL, BOW = 100, 49  # a spell's and a bow's reach in tiles, squared
RECAST = 3  # ticks between two spells


class Foe:
    """An enemy in view: its slot, tile, squared distance and what shows of it."""
    __slots__ = ("k", "dx", "dy", "x", "y", "d2", "far", "hp", "melee", "missiles", "magic", "style", "on_me", "frozen", "piled", "focus")

    def __init__(self, c, k):
        p = f"foe{k}_"
        self.dx, self.dy = dx, dy = round(c[p + "dx"] * 32), round(c[p + "dy"] * 32)
        self.k, self.x, self.y = k, round(c.x * 32) + dx, round(c.y * 32) + dy
        self.d2, self.far = dx * dx + dy * dy, max(abs(dx), abs(dy))
        self.hp = c[p + "hitpoints"]
        self.melee, self.missiles, self.magic = (c[p + "protect_" + w] > 0.5 for w in ("melee", "missiles", "magic"))
        self.style = max(range(3), key=lambda i: c[p + WEAPONS[i]])
        self.on_me, self.frozen = c[p + "attacking_me"] > 0.5, c[p + "frozen"] > 0.5
        self.piled, self.focus = round(c[p + "attacked"] * 20), c[p + "focus"] > 0.5

TEAMS = {
    10000: [
        (5, 'stats=1,99,1,99,1,99,99;sets=20994,2414,6585,20990,20986,20982,6920,7462,6889,6731;items=;food=385x10;combo=3144x4;pots=0,0,0,0,4,3;boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=;more_runes=566x45,560x140,565x140'),
        (5, 'stats=1,99,1,99,99,99,99;sets=9185,10499,6585,13870,13873,13876,7462,6328,2550,13736;items=;food=385x14;combo=3144x4;pots=0,0,0,3,4,3;boosts=;eagle=1;mystic=0;smite=0;ammo=9244x250;runes=0;book=modern;quests='),
        (5, 'stats=1,99,1,99,1,99,99;sets=20994,2414,6585,20990,20986,20982,6920,7462,6889,6731;items=;food=385x10;combo=3144x4;pots=0,0,0,0,4,3;boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=;more_runes=566x45,560x140,565x140'),
        (5, 'stats=1,99,1,99,99,99,99;sets=9185,10499,6585,13870,13873,13876,7462,6328,2550,13736;items=;food=385x14;combo=3144x4;pots=0,0,0,3,4,3;boosts=;eagle=1;mystic=0;smite=0;ammo=9244x250;runes=0;book=modern;quests='),
    ],
}


class Bot:
    made = 0

    def __init__(self):
        self.lane = Bot.made % 20
        self.pick = None  # the melee style of its last swing
        self.clan = CLANS.setdefault(Bot.made // 20, {"call": None})
        Bot.made += 1
        self.start = None  # its first tile on the field, from the field's middle
        self.cast = -RECAST  # the tick of its last spell

    def team(self, gold, levels, seats):
        return [text for n, text in TEAMS.get(levels, ()) for _ in range(n)][:seats] or None

    def deploy(self, c, tick):
        # Use the first scout's spawn for a shared left/right preference. A different spawn
        # also changes which fighters get there first, without reading the grader's RNG.
        x, y = round(c.x * 32), round(c.y * 32)
        self.start = (x, y)
        self.forward = 1 if y < 0 else -1
        draw = self.clan.setdefault("draw", (x + 2) * 2 + abs(y) % 2)
        seat = getattr(self, "seat", self.lane)
        pos = (seat * 7 + draw) % 20
        wing = -1 if draw % 2 else 1
        self.offset = wing * ((pos % 10) * 3 - 13 + (pos // 10) + (draw % 3 - 1) * 2)
        self.leave = tick + (pos // 10) * 2 + (pos + x) % 3
        self.peel = tick
        self.last, self.stuck = None, 0

    def advance(self, c, mask, a, tick, target=None):
        """Take short legs. Approach the called target from the current wing, never all click its tile."""
        if self.start is None or not mask["walk"][1]:
            return a
        x, y = round(c.x * 32), round(c.y * 32)
        if target is None:
            if tick < self.leave:
                return a
            # Sweep back across the field if a lone survivor slipped past.
            depth = (tick - self.leave) // 28
            tx, ty = (self.offset if y * self.forward < 4 else self.offset // 2), self.forward * (19 if depth % 2 == 0 else -19)
        else:
            tx, ty = target
        self.stuck = self.stuck + 1 if (x, y) == self.last else 0
        self.last = (x, y)
        if self.stuck >= 3 and target is not None and mask["walk"][9]:
            self.stuck = 0
            a["walk"] = 9
            return a
        allies = [(round(c[f"ally{k}_dx"] * 32), round(c[f"ally{k}_dy"] * 32))
                  for k in range(ALLIES) if c[f"ally{k}_present"] > .5 and c[f"ally{k}_distance"] * 32 <= 3]
        if self.clan.get("tick") != tick:
            self.clan.update(tick=tick, moves=[])
        moves = self.clan["moves"]

        def cost(d):
            dx, dy = DIRS[d]
            nx, ny = x + dx, y + dy
            if target is None:
                travel = abs(ny - ty) + 1.1 * abs(nx - tx)
            else:
                travel = 2 * max(abs(nx - tx), abs(ny - ty)) + .25 * abs(nx - self.offset)
            if target is None and y * self.forward < 0 and dy * self.forward < 0:
                travel += 15
            if self.stuck:
                travel += (d - self.stuck - self.lane) % 8
            crowd = sum(max(abs(dx-u), abs(dy-v)) <= 1 for u, v in allies)
            crowd += 2 * sum(max(abs(nx-u), abs(ny-v)) <= 1 for u, v in moves)
            return travel + 3 * crowd, (d - self.lane) % 8
        d = min((d for d in range(8) if mask["walk"][d+1]), key=cost)
        moves.append((x + DIRS[d][0], y + DIRS[d][1]))
        a["walk"] = d + 1
        return a

    def apart(self, c, mask):
        """The walk that leaves fewest clanmates beside it (a barrage's 3x3 reaches them all), 0 where it stands well."""
        spots = [(round(c[f"ally{k}_dx"] * 32), round(c[f"ally{k}_dy"] * 32)) for k in range(ALLIES) if c[f"ally{k}_present"] > 0.5]

        def near(x, y):
            return sum(max(abs(ax - x), abs(ay - y)) <= 1 for ax, ay in spots)
        here = near(0, 0)
        if here == 0:
            return 0
        best = min((d for d in range(8) if mask["walk"][d + 1]), key=lambda d: (near(*DIRS[d]), (d - self.lane) % 8), default=None)
        return best + 1 if best is not None and near(*DIRS[best]) < here else 0

    def shift(self, c, mask, foes, reach, hurt):
        """Between swings: the two-tile step to where more enemies are in reach, fewer clanmates stand beside it
        (a barrage's 3x3 reaches them all) and, when hurt, fewer of the enemies on it can reach; 0 to stay."""
        spots = [(round(c[f"ally{k}_dx"] * 32), round(c[f"ally{k}_dy"] * 32)) for k in range(ALLIES)
                 if c[f"ally{k}_present"] > 0.5 and c[f"ally{k}_distance"] * 32 <= 4]
        casters = any(e.style == 2 for e in foes)

        def worth(x, y):
            score = min(4, sum((e.dx - x) ** 2 + (e.dy - y) ** 2 <= reach for e in foes))
            if casters:
                score -= 1.5 * sum(max(abs(ax - x), abs(ay - y)) <= 1 for ax, ay in spots)
            for e in foes:
                gap = (e.dx - x) ** 2 + (e.dy - y) ** 2
                if e.style == 0 and gap <= 8:
                    score -= 1
                elif hurt and e.on_me and gap <= (SPELL, BOW, SPELL)[e.style]:
                    score -= 1
            return score
        here = worth(0, 0)
        best = max((d for d in range(8) if mask["walk"][d + 1]), key=lambda d: (worth(*DIRS[d]), -((d - self.lane) % 8)), default=None)
        return best + 1 if best is not None and worth(*DIRS[best]) > here + 0.5 else 0

    def prayer(self, view, foes):
        """Against the hit about to land; else the style most of the enemies attacking it swing; with none, the nearest's."""
        s = view.self
        if 0 < s.incoming_ticks * 8 <= 1:
            for i, style in enumerate(("melee", "ranged", "magic")):
                if s["incoming_" + style]:
                    return PRAYERS[i]
        hitting = [e for e in foes if e.on_me] or foes[:1]
        counts = [sum(e.style == i for e in hitting) for i in range(3)]
        return PRAYERS[max(range(3), key=lambda i: counts[i])]

    def barrage(self, foes, volleys, hurt, ice, blood):
        """The spell and the enemy to cast it on: every enemy in the 3x3 about that one takes the hit."""
        best, top = None, 0.0
        for e in foes:
            if e.d2 > SPELL:
                continue
            group = [o for o in foes if abs(o.x - e.x) <= 1 and abs(o.y - e.y) <= 1]
            # A hit counts for more on the weak, less through a prayer; a freeze on one still free to walk.
            value = sum((0.6 if o.magic else 1.0) * (1.5 - 0.5 * o.hp) + (0.35 if ice and not o.frozen else 0.0) for o in group)
            value += 0.4 * (1.0 - e.hp) - 0.002 * e.d2 - 0.3 * volleys.get((e.x, e.y), 0)
            if value > top:
                best, top, held = e, value, all(o.frozen for o in group)
        if best is None:
            return None, 0
        return best, 2 if blood and (not ice or held or hurt) else 1

    def step(self, view):
        s, mask, c = view.self, view.mask, view.clanwars
        tick = view.tick
        a = {}
        if self.start is None and mask["walk"][1]:  # on the field (the countdown holds it off it)
            self.deploy(c, tick)
        foes = [Foe(c, k) for k in range(FOES) if c[f"foe{k}_present"] > 0.5 and c[f"foe{k}_dying"] < 0.5]
        mine = next((e for e in foes if e.focus), None)
        call = self.clan["call"]
        called = call[1] if call and call[0] >= tick - 3 else None
        if self.clan.get("volley_tick") != tick:
            self.clan.update(volley_tick=tick, volleys={}, rush=[])
        volleys, rush = self.clan["volleys"], self.clan["rush"]

        if foes:
            a["prayer"] = next((k for k in (self.prayer(view, foes), 1, 2, 3, 4) if mask["prayer"][k]), 0)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        missing = round((s.max_hitpoints - s.hitpoints) * 99)
        hitting = sum(1 for e in foes if e.on_me)
        magic = round(s.magic_level * 99)
        ice = s.on_ancients > 0.5 and s.ice_barrage_casts > 0 and s.magic_base * 99 >= 93.5
        blood = s.on_ancients > 0.5 and s.blood_barrage_casts > 0 and s.magic_base * 99 >= 91.5
        caster = ice or blood  # by the book, level and runes: worn pieces change as they wear down
        archer = not caster and bool(mask["attack"][2])
        # A shark holds the next swing back, so it waits for a real hole; the more enemies on it, the sooner.
        points, burst = round(s.hitpoints * 99), 10 * min(hitting, 5)
        if missing >= 20 and (points <= 20 + burst or hp < 0.5) and mask["food"][1]:
            a["food"] = 1
        if missing >= (38 if "food" in a else 18) and points <= 12 + burst and mask["karambwan"][1]:
            a["karambwan"] = 1
        # A brew heals without holding the swing back, but drains the level a barrage asks: a caster sips just
        # after a cast and restores before the next, and before the fight every seat drinks itself over its most.
        drained = magic < (94 if ice else 92) if caster else False
        low_prayer = s.prayer * 99 < 15
        dose = int(s.max_hitpoints * 99 * 0.15) + 2
        spare = not caster or drained or s.potion_6_doses > 0  # a caster with no restore left keeps its level
        sip = spare and (missing >= dose and (hp < 0.5 or not caster or tick == self.cast + 1 or tick > self.cast + RECAST)
                         or not foes and missing <= 0 and tick < 12 and s.defence_level_now <= s.defence_base)
        a["potion"] = next((k for k, want in ((1, spare and hp < 0.35), (2, drained or low_prayer), (6, low_prayer), (1, sip),
                                              (5, archer), (3, not caster and not archer), (4, not caster and not archer))
                            if want and mask["potion"][k]), 0)
        if not foes:
            return self.advance(c, mask, a, tick)

        def aim(e):
            if not e.focus and mask["target"][e.k + 1]:
                a["target"] = e.k + 1

        ready = s.ticks_to_next_attack * 8 <= 1
        ice, blood = ice and magic >= 94, blood and magic >= 92

        if caster:
            # A cast and its target resolve together, so any enemy in reach will do, whatever the focus was.
            if ready and tick >= self.cast + RECAST and "food" not in a and "karambwan" not in a and (ice or blood):
                e, spell = self.barrage(foes, volleys, hp < 0.8, ice, blood)
                if e is not None:
                    aim(e)
                    a["attack"], a["mage"] = 1, spell
                    self.cast = tick
                    volleys[(e.x, e.y)] = volleys.get((e.x, e.y), 0) + 1
                    self.clan["call"] = (tick, (e.x, e.y))
                    return a
            near = min(foes, key=lambda e: e.d2)
            if near.d2 > SPELL - 10:
                aim(near)
                return self.advance(c, mask, a, tick, (near.x, near.y))
            if d := self.shift(c, mask, foes, 81, hp < 0.5):
                a["walk"] = d
            return a

        if archer:
            def rank(e):
                near = called is not None and max(abs(e.x - called[0]), abs(e.y - called[1])) <= 1
                return e.hp + 0.3 * e.missiles - 0.05 * min(e.piled, 6) - 0.1 * near - 0.1 * e.focus + 0.004 * e.d2
            reach = [e for e in foes if e.d2 <= BOW]
            if reach:
                e = min(reach, key=rank)
                if not ready and (d := self.shift(c, mask, foes, 36, hp < 0.5)):
                    a["walk"] = d
                    return a
                aim(e)
                a["attack"] = 2
                return a
            e = min(foes, key=lambda e: (e.d2, e.hp))
            aim(e)
            return self.advance(c, mask, a, tick, (e.x, e.y))

        # A melee pile gives their casters a free barrage. Leave a victim to the first pair in reach.
        friends = [(round((c.x + c[f"ally{k}_dx"]) * 32), round((c.y + c[f"ally{k}_dy"]) * 32))
                   for k in range(ALLIES) if c[f"ally{k}_present"] > 0.5]

        def press(e):
            crowd = sum(max(abs(e.x - u), abs(e.y - v)) <= 2 for u, v in friends + rush)
            return 5 * crowd + e.far, e.hp
        e = min(foes, key=press)
        if mine is None or press(e) < press(mine):
            aim(e)
            mine = e
        rush.append((mine.x, mine.y))
        if not mask["attack"][3]:
            return self.advance(c, mask, a, tick, (mine.x, mine.y))
        if mine.far > 2 and mask["walk"][9]:
            return self.advance(c, mask, a, tick, (mine.x, mine.y))
        # A special can start the short approach; through a prayer only to finish.
        spec = next((k for k in (3, 2, 5, 4) if k < len(mask["melee"]) and ready and mine.far <= 2
                     and (not mine.melee or mine.hp < 0.4) and mask["melee"][k]), None)
        a["attack"], a["melee"] = 3, spec or 1
        return a
