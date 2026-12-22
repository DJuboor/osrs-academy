# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""Clan Wars. A mixed clan: casters freeze, archers hold their weapon's reach, skirmishers throw and then run a frozen
enemy down with a blade, and anyone with a special weapon to hand uses it up close. The clan calls targets together,
but each war's draw (read from where its first fighter stands) picks how it comes: which wing leads, who scouts, who trails.
"""

CLANS = {}  # what each clan's seats share: CLANS[made // 20]
FOES, ALLIES = 20, 19
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))
WEAPONS = ("weapon_melee", "weapon_ranged", "weapon_magic")
STYLES = ("melee", "ranged", "magic")
PRAYERS = (3, 2, 1)  # against melee, ranged, magic
SPELL = 100  # a spell's reach in tiles, squared
RECAST = 3  # ticks between two spells
# A weapon's reach in tiles and ticks between its swings at this arena's speed, where they are not a crossbow's 7 and 3.
REACH = {868: 5, 805: 5, 13879: 5, 6522: 5, 11230: 5, 11235: 10, 4212: 10}
SPEED = {868: 1, 11230: 1, 805: 2, 6522: 2, 4212: 2, 4734: 2, 861: 2, 11235: 4}
SPECIALS = {11694: 2, 14484: 3, 4153: 4, 5698: 5}  # the melee head's option for each special's weapon

def dressed(n, text, **wardrobe):
    """[n] fighters of one kit, no two of them dressed alike: each {piece} of [text] is dealt round from its own list."""
    return [text.format(**{piece: of[j % len(of)] for piece, of in wardrobe.items()}) for j in range(n)]


# Each bracket's kits: casters, archers, skirmishers who shoot or throw and then close in with a blade, and in the two smaller
# ones blades alone.
TEAMS = {
    3500: (
        dressed(4, "stats=50,20,1,43,1,37,94;sets=4675,2414,1704,{robes},{hands},{off},2550;items=;food=385x10;combo=3144x4;pots=0,0,0,0,3,4;boosts=;"
                "eagle=0;mystic=0;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
                robes=("7400,7399,7398,4097", "4099,4101,4103,4107", "4109,4111,4113,4117", "4089,4091,4093,4097"), hands=("7460", "4105", "7460", "4095"),
                off=("9731", "4156", "2890", "1540")),
        dressed(9, "stats=1,1,1,39,61,40,1;sets={arms},{head},10499,1704,{body},{legs},{hands},{feet},2550;items=;food=385x11;combo=3144x5;pots=0,0,0,2,3,2;boosts=;"
                "eagle=0;mystic=0;smite=0;ammo={shots};runes=0;book=modern;quests=",
                arms=("9185,1540", "9185,1191", "861", "9185,9731", "9185,1175"), shots=("9244x33", "9244x33", "892x150", "9244x33", "9244x33"),
                head=("1169", "10045", "10051", "10039"), body=("10049", "10043", "10037", "1129", "10053", "10065", "10057"), legs=("2495", "2493", "2495"),
                hands=("2489", "10083"), feet=("3105", "1061", "6145", "6143")),
        dressed(4, "stats=60,1,1,41,40,44,1;sets={arms},{head},10499,1704,{body},1099,{hands},{feet},2550/{blade};items=5698;food=385x8;combo=3144x4;pots=1,1,0,1,3,2;"
                "boosts=;eagle=1;mystic=0;smite=0;ammo={shots};runes=0;book=modern;quests=",
                arms=("868,1540", "868,1191", "805,1175", "868,2890"), shots=("868x60", "868x60", "805x60", "868x60"), head=("1169", "10039", "10051", "10045"),
                body=("1129", "10037", "10049", "10043"), hands=("1065", "10079"), feet=("3105", "6145"), blade=("4587", "1305", "4587", "1434")),
        dressed(3, "stats=60,20,30,43,1,1,1;sets={arms},{head},{cape},1725,{body},{legs},7460,3105,2550;items=5698;food=385x10;combo=3144x4;pots=1,1,0,0,3,1;boosts=;"
                "eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=",
                arms=("4587,1540", "1249", "1305,1181"), head=("1159", "5574", "1143"), cape=("6570", "1007", "6568"), body=("1121", "5575", "1109"),
                legs=("1071", "5576", "1085")),
    ),
    6500: (
        dressed(8, "stats=50,{levels},1,45,94;sets=4675,{off},2414,1704,{robes},{hands},{feet},6731;items=;food=385x8;combo=3144x3;pots=0,0,0,0,4,4;boosts=;"
                "eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
                levels=("70,1,79", "25,1,95"), off=("4156", "6889", "9731", "1540", "1187", "2890", "1540", "4156"),
                robes=("4708,4712,4714", "6918,6916,6924", "4708,4712,4714", "14499,14497,14501"), hands=("7462", "6922"), feet=("4097", "6920", "4107", "2579")),
        dressed(4, "stats=1,45,1,84,90,44,1;sets={arms},{head},10499,1704,{body},{hands},{feet},2550;items=;food=385x9;combo=3144x4;pots=0,0,0,2,4,3;boosts=;"
                "eagle=1;mystic=0;smite=0;ammo={shots};runes=0;book=modern;quests=",
                arms=("11235", "868,1540", "11235", "4734"), shots=("11212x60", "868x200", "11212x60", "4740x300"), head=("6131", "3749", "10390", "10382"),
                body=("2503,2497", "10378,10380", "10386,10388"), hands=("7462", "10376", "7462"), feet=("6328", "4131")),
        dressed(6, "stats=60,45,40,80,90,44,1;sets={blade},{head},10499,1704,{body},7462,{feet},2550/9185{off};items=5698;food=385x7;combo=3144x3;pots=1,1,0,2,4,3;"
                "boosts=14,15;eagle=1;mystic=0;smite=0;ammo=9244x150;runes=0;book=modern;quests=",
                blade=("4587,8850", "1305,8850", "4587,1201", "1434,8850", "4587,8850", "1249"), off=("", "", "", "", "", ",3488"),
                head=("6131", "3749", "10374", "6326"), body=("2503,2497", "10370,10372", "2503,10380", "10386,2497"), feet=("6328", "4131", "6328")),
        dressed(2, "stats=70,70,70,72,1,44,1;sets={arms},{cape},1725,7462,11732,2550;items=5698;food=385x9;combo=3144x4;pots=1,1,0,0,4,2;boosts=14,15;"
                "eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=", arms=("4151,8850,10828,10551,4087", "4718,4716,4720,4722"), cape=("6570", "6568")),
    ),
    10000: (
        dressed(8, "stats={levels},1,99,1,99,99;sets={staff},2414,6585,{robes},6920,7462,6731;items=;food=385x10;combo=3144x4;pots=0,0,0,0,4,3;boosts=;"
                "eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=;more_runes=566x45,560x140,565x140",
                levels=("50,99", "50,99", "78,99", "50,99"),
                staff=("4675,6889", "4675,13736", "13867,13734", "4675,13736", "4675,6889", "4675,13736", "13867,1187", "4675,4156"),
                robes=("20982,20990,20986", "4708,20990,20986", "20982,20990,20986", "20982,20990,4714", "13864,20990,20986", "20982,4712,20986", "13864,13858,13861")),
        dressed(6, "stats=1,99,1,99,99,99,1;sets={arms},10499,6585,{body},7462,{feet},2550;items=;food=385x10;combo=3144x4;pots=0,0,0,2,6,3;boosts=;"
                "eagle=1;mystic=0;smite=0;ammo={shots};runes=0;book=modern;quests=",
                arms=("9185,13736", "11235", "9185,13734", "868,1187", "9185,1187", "11235"), shots=("9244x250", "11212x150", "9244x250", "868x250", "9244x250", "11212x150"),
                body=("13876,13870,13873", "10390,13870,13873", "13876,13870,2497", "13876,2503,13873", "4732,13870,13873", "13876,13870,13873"), feet=("6328",)),
        dressed(6, "stats=99,99,99,99,99,99,1;sets={blade},10499,6585,{body},7462,{feet},2550/9185,{off};items=5698;food=385x7;combo=3144x3;pots=1,1,0,2,6,3;"
                "boosts=26;eagle=1;mystic=0;smite=0;ammo=9244x250;runes=0;book=modern;quests=",
                blade=("4151,13736", "4151,14671", "4151,14670", "4151,1187", "4151,8850", "4755,14670"), off=("13736", "1187", "13734", "1187", "3488", "13734"),
                body=("13876,13870,13873", "10828,13870,13873", "13876,13870,2497", "13876,2503,13873", "10390,13870,13873", "13876,10378,13873"), feet=("11732",)),
    ),
    13860: (
        dressed(8, "stats=99,99,99,99,99,99,99;sets={staff},2414,6585,{robes},6920,7462,6731/14484;items=;food=385x5;combo=3144x2;pots=0,0,0,0,7,5;boosts=26;"
                "eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=",
                staff=("4675,13740", "13867,13742", "4675,13740", "13867,13742", "4675,13740", "13867,13742", "4675,13738", "13867,13744"),
                robes=("20982,20990,20986", "16009,20990,20986", "13864,20990,20986", "20982,20990,16011", "20982,16010,20986", "4708,20990,20986", "10342,20990,20986", "20982,20990,13861")),
        dressed(6, "stats=99,99,99,99,99,99,99;sets={arms},10499,6585,{body},7462,11732,2550/11694;items=;food=385x8;combo=3144x3;pots=0,0,0,2,5,4;boosts=26;"
                "eagle=1;mystic=0;smite=0;ammo={shots};runes=0;book=modern;quests=",
                arms=("16012,13740", "16012,13742", "9185,16307", "11235", "16012,11283", "11235"),
                shots=("9244x250", "9244x250", "9244x250", "11212x250", "9244x250", "11212x250"),
                body=("13876,13870,13873", "11718,13870,13873", "13876,11720,13873", "10334,13870,13873", "13876,13870,11722", "13876,13870,13873")),
        dressed(6, "stats=99,99,99,99,99,99,99;sets={blade},10499,6585,{body},7462,11732,2550/{bow};items=14484;food=385x7;combo=3144x3;pots=1,1,0,2,5,3;boosts=26;"
                "eagle=1;mystic=0;smite=0;ammo=9244x250;runes=0;book=modern;quests=",
                blade=("13899,14671", "16301,16304", "4151,14671", "16302,16305", "16300,16303", "13899,13740"),
                bow=("16012,13742", "9185,11283", "16012,13736", "9185,16307", "16012,11283", "9185,13740"),
                body=("16006,13870,13873", "11718,13870,13873", "13876,13870,13873", "13876,16007,13873", "13876,13870,16008", "10828,13870,13873")),
    ),
}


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


class Bot:
    made = 0

    def __init__(self):
        self.lane = Bot.made % 20
        self.clan = CLANS.setdefault(Bot.made // 20, {"call": None, "swings": {}, "casts": [0.0] * RECAST})
        Bot.made += 1
        self.start = None  # its first tile on the field, from the field's middle
        self.hardy = True  # whether it can take more than two hits
        self.cast = -RECAST  # the tick of its last spell
        self.felt = [0.0, 0.0, 0.0]  # hits it has lately taken by style, fading
        self.struck = False  # whether a spell was on its way to it last tick
        self.blade = False  # whether its last swing was a blade's: it stays in hand until the next
        self.moved = 0  # the tick it last stepped clear
        self.bow = None  # its bow's reach and ticks a swing, once read from its loadout

    def team(self, gold, levels, seats):
        # Each kit is dealt evenly over the seats, so every wing and every wave has some of each.
        return [text for _, _, text in sorted(((j + 0.5) / len(kits), k, text) for k, kits in enumerate(TEAMS.get(levels, ())) for j, text in enumerate(kits))][:seats] or None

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
        # The wave: scouts first, the body behind them, a rear guard after; each war's draw says who is which.
        order = (seat * 3 + draw * 7) % 20
        # Fighters who fall to two hits cannot wait for a second wave: they come close together.
        gap = 4 if self.hardy else 1
        self.leave = tick + (0 if order < 4 else gap if order < 15 else 2 * gap) + (pos + x) % 3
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
            if abs(x - tx) <= 2 and abs(y - ty) <= 1:
                return a  # the end of its sweep: it looks about until the next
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
            return travel + 6 * crowd, (d - self.lane) % 8
        d = min((d for d in range(8) if mask["walk"][d+1]), key=cost)
        moves.append((x + DIRS[d][0], y + DIRS[d][1]))
        a["walk"] = d + 1
        return a

    def crowded(self, c):
        return any(c[f"ally{k}_present"] > 0.5 and c[f"ally{k}_distance"] * 32 <= 1 for k in range(3))

    def shift(self, c, mask, foes, reach, hurt):
        """Between swings: the two-tile step to where more enemies are in reach, fewer clanmates stand beside it
        (a barrage's 3x3 reaches them all) and, when hurt, fewer of the enemies on it can reach; 0 to stay."""
        spots = [(round(c[f"ally{k}_dx"] * 32), round(c[f"ally{k}_dy"] * 32)) for k in range(ALLIES)
                 if c[f"ally{k}_present"] > 0.5 and c[f"ally{k}_distance"] * 32 <= 4]
        casters = any(e.style == 2 for e in foes)

        def worth(x, y):
            score = min(4, sum((e.dx - x) ** 2 + (e.dy - y) ** 2 <= reach for e in foes))
            if casters:
                score -= 3 * sum(max(abs(ax - x), abs(ay - y)) <= 1 for ax, ay in spots)
            for e in foes:
                gap = (e.dx - x) ** 2 + (e.dy - y) ** 2
                if e.style == 0 and gap <= 8:
                    score -= 1
                elif hurt and e.on_me and gap <= (SPELL, 49, SPELL)[e.style]:
                    score -= 1
            return score
        here = worth(0, 0)
        best = max((d for d in range(8) if mask["walk"][d + 1]), key=lambda d: (worth(*DIRS[d]), -((d - self.lane) % 8)), default=None)
        return best + 1 if best is not None and worth(*DIRS[best]) > here + 0.5 else 0

    def watch(self, view, foes, tick):
        """What the clan calls out: when each seat's focus swings next, by its tile; and the hits this seat has felt."""
        s, o = view.self, view.opponent
        for i, style in enumerate(STYLES):
            self.felt[i] *= 0.85
            if 0 < s.incoming_ticks * 8 <= 1 and s["incoming_" + style]:
                self.felt[i] += 1
        # Casters keep a beat of three ticks and nothing shows whom one aims at: a spell seen in the air tells the clan
        # which ticks theirs fall on.
        if s.incoming_magic and not self.struck:
            casts = self.clan["casts"]
            casts[:] = [x * 0.97 for x in casts]
            casts[(tick - 1) % RECAST] += 1
        self.struck = s.incoming_magic > 0
        focus = next((e for e in foes if e.focus), None)
        if focus is not None:
            self.clan["swings"][(focus.x, focus.y)] = (tick, round(o.ticks_to_next_attack * 8), max(1, round(o.weapon_speed * 8) // 2))

    def prayer(self, foes, tick):
        """Protection counts as a swing goes out: against the style most likely to swing at it this tick."""
        fear = [0.35 * x for x in self.felt]
        casts = self.clan["casts"]
        due = 0.35 * (RECAST * (casts[tick % RECAST] + 0.3) / (sum(casts) + RECAST * 0.3))
        for e in foes:
            if e.style == 0 and e.far > (3 if e.on_me else 1) or e.d2 > 121:
                continue
            weight = 1.0 if e.on_me else due if e.style == 2 else 0.3
            told = self.clan["swings"].get((e.x, e.y))
            if told and tick - told[0] <= 6:
                left = told[1] - (tick - told[0])
                while left < 0:
                    left += told[2]
                weight *= 2.0 if left <= 1 else 0.5
            fear[e.style] += weight
        return PRAYERS[max(range(3), key=lambda i: fear[i])]

    def barrage(self, foes, volleys, hurt, ice, blood):
        """The spell and the enemy to cast it on: every enemy in the 3x3 about that one takes the hit."""
        best, top = None, 0.0
        for e in foes:
            if e.d2 > SPELL:
                continue
            group = [o for o in foes if abs(o.x - e.x) <= 1 and abs(o.y - e.y) <= 1]
            # A hit counts for more on the weak, less through a prayer; a freeze on one still free to walk.
            value = sum((0.6 if o.magic else 1.0) * (1.5 - 0.5 * o.hp) + (0.2 if ice and not o.frozen else 0.0) for o in group)
            value += 0.4 * (1.0 - e.hp) - 0.002 * e.d2 - 0.3 * volleys.get((e.x, e.y), 0)
            if value > top:
                best, top, held = e, value, all(o.frozen for o in group)
        if best is None:
            return None, 0
        return best, 2 if blood and (not ice or held or hurt) else 1

    def arm(self, view):
        """Its bow's reach and speed, from the loadout it fights in."""
        reach = speed = None
        # A kit dealt by the war names no pieces.
        for i in (getattr(self, "loadout", None) or "").partition("sets=")[2].split(";")[0].replace("/", ",").split(","):
            if i and (int(i) in REACH or int(i) in SPEED):
                reach, speed = REACH.get(int(i), 7), SPEED.get(int(i), 3)
        self.bow = (reach or 7, speed or 3)

    def supplies(self, view, a, foes, tick, caster, archer):
        """Eating, drinking. A shark or a karambwan holds the next swing back, a brew does not."""
        s, mask = view.self, view.mask
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        missing = round((s.max_hitpoints - s.hitpoints) * 99)
        hitting = sum(1 for e in foes if e.on_me)
        magic = round(s.magic_level * 99)
        points, burst = round(s.hitpoints * 99), 15 * min(hitting, 5)
        if missing >= 20 and (points <= 20 + burst or hp < 0.65) and mask["food"][1]:
            a["food"] = 1
        if missing >= (38 if "food" in a else 18) and points <= 12 + burst and mask["karambwan"][1]:
            a["karambwan"] = 1
        # A brew drains the level a barrage asks: a caster sips just after a cast and restores before the next,
        # and before the fight every seat drinks itself over its most.
        ice = s.ice_barrage_casts > 0
        drained = magic < (94 if ice else 92) if caster else archer and s.ranged_level < 0.88 * s.ranged_base
        low_prayer = s.prayer * 99 < 15 and s.prayer_base * 99 > 30
        dose = int(s.max_hitpoints * 99 * 0.15) + 2
        spare = not caster or drained or s.potion_6_doses > 0  # a caster with no restore left keeps its level
        sip = spare and (missing >= (2 if caster else 0.6) * dose
                         and (hp < 0.5 or not caster or tick == self.cast + 1 or tick > self.cast + RECAST)
                         or not foes and missing <= 0 and tick < 12 and s.defence_level_now <= s.defence_base)
        blade = mask["attack"][3] or view.kit.has_melee_set > 0.5
        a["potion"] = next((k for k, want in ((1, spare and hp < 0.35), (2, drained or low_prayer), (6, low_prayer), (1, sip),
                                              (5, archer), (3, blade), (4, blade)) if want and mask["potion"][k]), 0)

    def step(self, view):
        s, mask, c, kit = view.self, view.mask, view.clanwars, view.kit
        tick = view.tick
        a = {}
        if self.start is None and mask["walk"][1]:  # on the field (the countdown holds it off it)
            self.hardy = s.max_hitpoints * 99 > 60
            self.deploy(c, tick)
        if self.bow is None:
            self.arm(view)
        foes = [Foe(c, k) for k in range(FOES) if c[f"foe{k}_present"] > 0.5 and c[f"foe{k}_dying"] < 0.5]
        if self.clan.get("volley_tick") != tick:
            self.clan.update(volley_tick=tick, volleys={}, rush=[])
        if foes:
            self.watch(view, foes, tick)
            a["prayer"] = next((k for k in (self.prayer(foes, tick), 1, 2, 3, 4) if mask["prayer"][k]), 0)
        ice = s.on_ancients > 0.5 and s.ice_barrage_casts > 0 and s.magic_base * 99 >= 93.5
        blood = s.on_ancients > 0.5 and s.blood_barrage_casts > 0 and s.magic_base * 99 >= 91.5
        caster = ice or blood  # by the book, level and runes: worn pieces change as they wear down
        archer = not caster and kit.has_ranged_set > 0.5
        self.supplies(view, a, foes, tick, caster, archer)
        if foes:
            near = min(foes, key=lambda e: e.d2)
            self.clan["seen"] = (tick, (near.x, near.y))
        else:  # to the fight its clan last saw, once it is on its way, else across the field
            seen = self.clan.get("seen")
            fresh = seen and self.start and tick >= self.leave and 0 <= tick - seen[0] <= 5
            return self.advance(c, mask, a, tick, seen[1] if fresh else None)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if len(foes) == 1 and self.duck(a, mask, foes[0], hp):
            return a
        foes = [e for e in foes if e.far] or foes  # one on its own tile cannot be swung at: any other first
        ready = s.ticks_to_next_attack * 8 <= 1
        fed = "food" in a or "karambwan" in a
        if not fed and (ready or self.blade) and self.strike(view, a, foes, caster, archer, ready):
            return a
        if caster:
            return self.conjure(view, a, foes, tick, ready and not fed, hp, ice, blood)
        if archer:
            return self.shoot(view, a, foes, tick, ready and not fed, hp)
        return self.charge(view, a, foes, tick)

    def aim(self, a, mask, e):
        if not e.focus and mask["target"][e.k + 1]:
            a["target"] = e.k + 1

    def duck(self, a, mask, e, hp):
        """Hurt beside the only enemy in view, and it frozen: eat standing under it, where it cannot swing, until mended."""
        if not e.frozen or e.far > 2 or not mask["food"][1] or hp > (0.8 if e.far == 0 else 0.65) or e.far and not mask["walk"][9]:
            return False
        self.aim(a, mask, e)
        a["food"] = 1
        if e.far:
            a["walk"] = 9
        return True

    def strike(self, view, a, foes, caster, archer, ready):
        """A blade for whoever carries one: the special first, then the weapon itself where it beats the bow."""
        s, mask, b = view.self, view.mask, view.build
        self.blade = False
        if not mask["attack"][3]:
            return False
        held, c = s.frozen_ticks > 0, view.clanwars
        friends = [(round(c[f"ally{k}_dx"] * 32), round(c[f"ally{k}_dy"] * 32)) for k in range(ALLIES)
                   if c[f"ally{k}_present"] > 0.5 and c[f"ally{k}_distance"] * 32 <= 6]
        spec = next((k for k in (3, 2, 5, 4) if mask["melee"][k]), 0) if ready else 0
        # A special is worth a run. The frail go from further off: they seldom live to be offered a nearer one.
        free, frozen = (4, 7) if spec and not self.hardy else (2, 3)
        best, top = None, 0.0
        for e in foes:
            beside = abs(e.dx) + abs(e.dy) == 1
            if held and not beside or e.far > (frozen if e.frozen else free):
                continue
            if e.melee and not spec:
                continue
            # A pile round one enemy gives their casters a free barrage: one at a victim, two with a special to spend.
            if e.hp > 0.3 and sum(max(abs(e.dx - u), abs(e.dy - v)) <= 1 for u, v in friends) >= (2 if spec else 1):
                continue
            value = 2.0 - e.hp + 0.5 * e.frozen + 0.1 * min(e.piled, 5) - 0.2 * e.far + 0.3 * e.focus - 0.5 * e.melee
            if value > top:
                best, top = e, value
        if best is None:
            return False
        if caster and not spec:
            return False
        if archer and ready and not spec and not beside_blade(b, self.bow, best):
            return False
        self.blade = True
        self.aim(a, mask, best)
        a["attack"], a["melee"] = 3, spec or 1
        return True

    def conjure(self, view, a, foes, tick, ready, hp, ice, blood):
        s, mask, c = view.self, view.mask, view.clanwars
        magic = round(s.magic_level * 99)
        ice, blood = ice and magic >= 94, blood and magic >= 92
        # A cast and its target resolve together, so any enemy in reach will do, whatever the focus was.
        if ready and tick >= self.cast + RECAST and (ice or blood):
            volleys = self.clan["volleys"]
            e, spell = self.barrage(foes, volleys, hp < 0.8, ice, blood)
            if e is not None:
                self.aim(a, mask, e)
                a["attack"], a["mage"] = 1, spell
                self.cast = tick
                volleys[(e.x, e.y)] = volleys.get((e.x, e.y), 0) + 1
                self.clan["call"] = (tick, (e.x, e.y))
                return a
        near = min(foes, key=lambda e: e.d2)
        if near.d2 > SPELL - 10:
            self.aim(a, mask, near)
            return self.advance(c, mask, a, tick, (near.x, near.y))
        if d := self.shift(c, mask, foes, 81, hp < 0.5):
            a["walk"] = d
        return a

    def shoot(self, view, a, foes, tick, ready, hp):
        mask, c = view.mask, view.clanwars
        call = self.clan["call"]
        called = call[1] if call and call[0] >= tick - 3 else None
        reach = self.bow[0] ** 2

        def rank(e):
            near = called is not None and max(abs(e.x - called[0]), abs(e.y - called[1])) <= 1
            return e.hp + 0.3 * e.missiles - 0.2 * near - 0.1 * e.focus - 0.6 * e.frozen + 0.004 * e.d2
        near = [e for e in foes if e.d2 <= reach]
        if near:
            e = min(near, key=rank)
            # A quick thrower has no tick between its throws: it gives one up now and then to stand clear of a clanmate.
            loose = not ready or tick >= self.moved + 2 and any(e.style == 2 for e in foes) and self.crowded(c)
            if loose and (d := self.shift(c, mask, foes, (self.bow[0] - 1) ** 2, hp < 0.5)):
                a["walk"], self.moved = d, tick
                return a
            self.aim(a, mask, e)
            a["attack"] = 2
            return a
        e = min(foes, key=lambda e: (e.d2, e.hp))
        self.aim(a, mask, e)
        return self.advance(c, mask, a, tick, (e.x, e.y))

    def charge(self, view, a, foes, tick):
        mask, c = view.mask, view.clanwars
        rush = self.clan["rush"]
        # A melee pile gives their casters a free barrage. Leave a victim to the first pair in reach.
        friends = [(round((c.x + c[f"ally{k}_dx"]) * 32), round((c.y + c[f"ally{k}_dy"]) * 32))
                   for k in range(ALLIES) if c[f"ally{k}_present"] > 0.5]

        def press(e):
            crowd = sum(max(abs(e.x - u), abs(e.y - v)) <= 2 for u, v in friends + rush)
            return 5 * crowd + e.far - 2 * e.frozen, e.hp
        mine = next((e for e in foes if e.focus), None)
        e = min(foes, key=press)
        if mine is None or press(e) < press(mine):
            self.aim(a, mask, e)
            mine = e
        rush.append((mine.x, mine.y))
        if not mask["attack"][3] or mine.far > 2 and mask["walk"][9]:
            return self.advance(c, mask, a, tick, (mine.x, mine.y))
        ready = view.self.ticks_to_next_attack * 8 <= 1
        a["attack"], a["melee"] = 3, ready and next((k for k in (3, 2, 5, 4) if mask["melee"][k]), 0) or 1
        return a


def beside_blade(b, bow, e):
    """Whether the blade out-hits the bow on [e] from here (the hits are read against the focus)."""
    blade = b.melee_hit_chance * b.melee_max_hit / 2 * (0.6 if e.melee else 1.0)
    shot = b.ranged_hit_chance * b.ranged_max_hit / bow[1] * (0.6 if e.missiles else 1.0)
    return blade > 0.5 * shot
