# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The castle-wars baseline, held at 1000: a clan's team of twenty, each seat a role, playing on what its client shows
and what its team calls out.

The roles, by the order a team's Bots are made (ROLES): two gate keepers, two guards, two flank runners, two
tunnellers, seven attackers, two healers and three hunters.

- Keepers take a barricade and an explosive potion from the supply room and hold the gate: the foot of the stair up to
  the top floor, where the standard stands. One sets its barricade there, and no one climbs past it; both then hold two
  tiles off it (a barrage cast on a defender beside it would hit it too). When the team's own carrier is at the gate and
  no enemy waits by it, a keeper drops its potion there, which blows the barricade up; the carrier climbs, the other
  keeper sets the gate again, and a keeper short of either restocks. Guards hold the floor below the top, kept off the
  barricade; hunters and healers hold it with them until the first barricade is up.
- Flank runners go round by the river's stepping stones (Saradomin's the south-west crossing, Zamorak's the north-east)
  to the enemy castle's side door, pick its lock and go in by it, the way no one holds.
- Tunnellers take a pickaxe and an explosive potion, go down their own castle's trapdoor, mine the rocks at the tunnel
  mouths (a potion where the pickaxe is gone) and climb into the enemy's castle by its ladder. One standing by a cave
  wall that sees an enemy on that wall's mouth brings the wall down on it.
- Attackers take an explosive potion and go in by the front door (opened where it is shut), blowing up, burning or
  hacking down the barricades in their way, and fight round their carrier on its way home.
- Healers bandage hurt teammates beside them and go with the attack.
- Hunters watch the wall and the island ramps before redeploying. One attacker takes the direct tunnel
  while the other two tunnel seats alternate between the island hatches and the castle ladders.

Every seat takes the standard act whenever it opens (take the enemy's, capture at its own stand, pick one up), prays
against the style that hits it, eats, drinks and uses its bandages, restocks bandages in batches in the respawn room, and
fights the enemy its team has called (a carrier first, then one hitting it, then the most hurt) with a style its focus
is not protecting; a caster barrages where its spell would hit several. A team shares what its seats see (TEAMS): its
carrier, the enemy's carrier, its calls, the gate. A carrier comes home by the tunnels, down the enemy's trapdoor, where
no rocks it cannot clear shut that way, else over the field; its escorts keep by it and off its tile. While its own
standard is away the guards, hunters, healers and the attackers not escorting a carrier go after it, where they see it
or where the team last saw it, and keep by the teammate who brings it home. The only barricade it sets is the gate's:
one on the field stops its own team's steps too. Its team for each bracket (roster) leaves every pack room for the
standard and the supply room's items. The ways it walks by its own steps (to the stones' bank, the side
door, the trapdoors and through the tunnels) are on the arena's ground, held below as each tile's open steps."""
import base64
import collections
import zlib

SLOTS, SLOT = 49, 19  # the entry's player slots and each one's columns
TEAM = 20
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}
WORN = {1: "weapon_magic", 2: "weapon_ranged", 3: "weapon_melee"}
PRAY = {0: 3, 1: 2, 2: 1}  # an incoming weapon style (melee, ranged, magic) -> the prayer head's protection
ROLES = ("keeper",) * 2 + ("guard",) * 2 + ("flank",) * 2 + ("tunneller",) * 2 + ("attacker",) * 7 + ("healer",) * 2 + ("hunter",) * 3
DIRS = ((0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1))  # walk 1-8, a step each (a walk takes two)
# The wall stairs and the island ramps reach raised walkways on logical ground (bridge tiles).
WALL_UP = ((2417, 3077), (2382, 3130))
WALL_DOWN = ((2417, 3075), (2382, 3132))
WALL_POST = ((2421, 3088), (2378, 3119))
ISLAND_POST = ((2403, 3100), (2396, 3107))
HATCH = ((2399, 3099), (2400, 3108))
HATCH_AT = ((2399, 3100), (2400, 3107))
ISLAND_LADDER = ((2399, 3579), (2400, 3588))
ISLAND_AT = ((2399, 3578), (2400, 3589))
MID = (2400, 3104)  # the field's middle, the entry's origin
UNDER = 480  # a tunnel tile's y in the map below: the entry's (under the field) + 480
# each team's tiles (Saradomin's, Zamorak's): its large doors, the side door, the gate (the foot of the stair up to the
# top floor, floor 2), its trapdoor down to the tunnels (floor 0) and the ladder up from them, the crossing its flank
# runners take
DOORS = ((2426, 3088), (2373, 3119))  # each castle's large doors, the leaf a click opens first
SIDE_OUT = (((2414, 3073), 3), ((2386, 3134), 7))  # outside each castle's side door, and the walk in through it
AWAY = (2, 6)  # the way off each gate, towards the stair up from the floor below
GATE = ((2425, 3077), (2374, 3130))
TRAPDOOR = ((2430, 3082), (2369, 3125))
LADDER = ((2430, 3562), (2369, 3605))  # the tunnels' ladders up into each castle (map tiles)
# where a seat stands to climb each: the trapdoors' and the ladders' tiles beside them
TRAP_AT = ((2430, 3083), (2369, 3126))
LADDER_AT = ((2430, 3563), (2369, 3604))
CROSSING = (((2378, 3083), 1), ((2418, 3126), 5))  # the near bank and the walk off the far end
MOUTHS = ((2391, 3581), (2401, 3574), (2409, 3583), (2400, 3592))  # each mouth's rocks (2 by 2 from the tile), map tiles
WALLS = ((2390, 3580), (2390, 3583), (2393, 3580), (2393, 3583), (2399, 3591), (2399, 3594), (2400, 3573), (2400, 3576),
         (2402, 3591), (2402, 3594), (2403, 3573), (2403, 3576), (2408, 3582), (2408, 3585), (2411, 3582), (2411, 3585))
WALL_MOUTH = (0, 0, 0, 0, 3, 3, 1, 1, 3, 3, 1, 1, 2, 2, 2, 2)  # the mouth each cave wall brings down

# The arena's ground (castlewars_data.txt): for each tile of x 2360-2439 and of y 3064-3143 (the ground floor) then
# 3552-3615 (the tunnels, their mouths' rocks cleared), the steps it may take (bit k: DIRS[k]), as the engine's clip flags
# allow a step.
X0, X1 = 2360, 2440
YS = list(range(3064, 3144)) + list(range(3552, 3616))
YI = {y: i for i, y in enumerate(YS)}
GROUND = zlib.decompress(base64.b64decode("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"))
DIST = {}  # each goal's distance field (tile -> steps), made once


def opens(x, y):
    if X0 <= x < X1 and y in YI:
        return GROUND[(x - X0) * len(YS) + YI[y]]
    return 0


def dist(goal, shut=()):
    """Every tile's steps to [goal], the map's own walk, round the mouths [shut] whose rocks stand."""
    d = DIST.get((goal, shut))
    if d is None:
        rocks = {(x, y) for k in shut for x in (MOUTHS[k][0], MOUTHS[k][0] + 1) for y in (MOUTHS[k][1], MOUTHS[k][1] + 1)}
        d = {goal: 0}
        q = collections.deque([goal])
        while q:
            c = q.popleft()
            n0 = d[c] + 1
            for k, (dx, dy) in enumerate(DIRS):
                n = (c[0] - dx, c[1] - dy)
                if n not in d and n not in rocks and opens(*n) >> k & 1:
                    d[n] = n0
                    q.append(n)
        DIST[(goal, shut)] = d
    return d


def toward(me, goal, shut=()):
    """The walk (1-8) that brings [me] nearest [goal] by the map's walk, two steps a walk (one where the second is shut);
    0 at it or with no way."""
    d = dist(goal, shut)
    here = d.get(me)
    if here is None or here == 0:
        return 0
    best, pick = here, 0
    for k, (dx, dy) in enumerate(DIRS):
        if not opens(*me) >> k & 1:
            continue
        one = (me[0] + dx, me[1] + dy)
        two = (one[0] + dx, one[1] + dy)
        at = d.get(two, 99999) if opens(*one) >> k & 1 else 99999
        at = min(at, d.get(one, 99999) + 0.5)
        if at < best:
            best, pick = at, k + 1
    return pick


def kit(stats, *sets, food, combo, pots, runes="", ammo="0x0", boosts=""):
    """A loadout text: its levels, its gear [sets] (the first worn), its supplies; [runes] puts it on the Ancient book."""
    return (f"stats={','.join(map(str, stats))};sets={'/'.join(','.join(map(str, x)) for x in sets)};items=;food=385x{food};"
            f"combo=3144x{combo};pots={','.join(map(str, pots))};boosts={boosts};eagle={int(ammo != '0x0' and stats[5] >= 44)};"
            f"mystic={int(bool(runes) and stats[5] >= 45)};smite=0;ammo={ammo};runes=0;book={'ancient' if runes else 'modern'};"
            f"quests=;more_runes={runes}")


def roster(gold, levels):
    """A capped bracket's team in seat order, None for a bracket it has none for: casters on the gate and in the attack,
    the four sturdy seats (the flank runners and the tunnellers) dressed to carry the standard home. Every pack keeps
    room for the standard's hands and the supply tables."""
    if (gold, levels) == (5_000_000, 3500):
        runes = "560x180,565x135,555x140,566x18"
        mage = kit((1, 20, 1, 63, 1, 1, 94), (1383, 1727, 4101, 4103, 4095, 4097, 9731, 2550), food=12, combo=3, pots=(0, 0, 0, 0, 2, 1), runes=runes)
        ranger = kit((1, 20, 1, 68, 70, 1, 20), (9185, 1133, 2495, 2489, 1712, 9731, 2550), food=13, combo=4, pots=(0, 0, 0, 2, 1, 1), ammo="9243x355")
        runner = kit((1, 20, 1, 49, 1, 37, 42), (9731, 4091, 4093, 4095, 4097, 11090, 2550), food=12, combo=4, pots=(0, 0, 2, 0, 3, 0))
        return [mage] * 3 + [ranger] + [runner] * 4 + [ranger] * 2 + [mage] * 5 + [ranger] * 5
    if (gold, levels) == (40_000_000, 6500):
        runes = "560x320,565x270,555x270,566x28"
        bow = (9185, 2503, 2497, 1712, 9731, 7462, 4097, 2550)
        guard = kit((1, 70, 1, 99, 1, 45, 99), (6914, 1727, 4712, 4714, 7462, 4097, 9731, 6731), food=10, combo=3, pots=(0, 0, 1, 0, 2, 2), runes=runes)
        mage = kit((1, 41, 1, 78, 70, 45, 94), (6914, 4101, 4103, 1712, 9731, 7462, 4097, 2550), bow, food=9, combo=3, pots=(0, 0, 1, 1, 0, 1),
                   runes=runes, ammo="9243x400")
        runner = kit((1, 60, 1, 94, 74, 45, 44), bow, food=11, combo=4, pots=(0, 0, 1, 2, 2, 2), ammo="9243x650")
        return [guard] * 4 + [runner] * 4 + [mage] * 12
    if (gold, levels) != (200_000_000, 10000):
        return None
    runes = "560x510,565x430,555x350,566x60"
    robes = (20990, 20986, 7462, 1712)
    bow = (9185, 2503, 2497, 7462, 1712, 4097, 6731)
    battlemage = kit((75, 85, 83, 96, 1, 60, 99), (16329, 13736, *robes, 11732, 6731), (4151, 14670, *robes, 11732, 6731), food=8, combo=3,
                     pots=(1, 1, 1, 0, 0, 1), runes=runes, boosts="14,15")
    mage = kit((75, 85, 1, 99, 70, 70, 99), (16329, *robes, 4097, 6731, 9731), (*bow, 9731), food=8, combo=3, pots=(0, 0, 1, 1, 1, 1),
               runes=runes, ammo="9243x540")
    scholar = kit((75, 85, 1, 99, 70, 70, 99), (16329, *robes, 4097, 6731, 6889), (*bow, 6889), food=8, combo=3, pots=(0, 0, 1, 1, 1, 1),
                  runes=runes, ammo="9243x540")
    held = (13736, 7462, 6585, 6328, 2550)
    runner = kit((1, 99, 1, 99, 99, 99, 99), (9185, 2503, 2497, *held), (6914, 20990, 20986, *held), food=8, combo=3, pots=(0, 0, 1, 1, 1, 1),
                 runes=runes, ammo="9243x740")
    return [battlemage] * 4 + [runner] * 4 + [mage] * 6 + [battlemage] * 4 + [scholar] * 2


TEAMS = {}  # what each team's seats share: TEAMS[made // 20]


class Bot:
    made = 0

    def team(self, gold, levels, seats):
        """Its side for a bracket. Leave room for the bandage table and ground-floor supplies."""
        if seats != 20:
            return None
        if gold is not None:
            return roster(gold, levels)
        quests = "LOST_CITY,DEATH_PLATEAU,MONKEY_MADNESS,DESERT_TREASURE,THE_FREMENNIK_ISLES,RECIPE_FOR_DISASTER,THE_FREMENNIK_TRIALS,SUMMERS_END,DRAGON_SLAYER,ANIMAL_MAGNETISM,HEROES_QUEST,LEGENDS_QUEST,REGICIDE,ANOTHER_SLICE_OF_HAM,SHADOW_OF_THE_STORM,DEATH_TO_THE_DORGESHUUN,RECRUITMENT_DRIVE,THE_SLUG_MENACE,ICTHLARINS_LITTLE_HELPER"
        loadouts = (
            'stats=99,99,99,99,99,99,99;sets=4675,6585,7462,6920,16010,16011,13738;items=;food=385x0;combo=3144x0;pots=0,0,0,0,2,0;boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=0;book=ancient;more_runes=560x2000,565x1000,555x3000,566x300',
            'stats=99,99,99,99,99,99,99;sets=7462,11732,6585,6737,16007,16008,16301,16304/5698/4153;items=;food=385x0;combo=3144x0;pots=0,0,2,0,3,1;boosts=26;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern',
            'stats=99,99,99,99,99,99,99;sets=9185,11283,6585,13870,13873,7462,4131,6733;items=;food=385x0;combo=3144x0;pots=0,0,2,1,4,1;boosts=;eagle=1;mystic=0;smite=0;ammo=9244x550;runes=0;book=modern',
        )
        melee = ("16300,16303", "16302,16305", "4151,11283", "11694", "16301,16304")
        bows = ("16012", "9185", "16012")
        team = []
        for seat, role in enumerate((0, 1, 2, 0, 1, 2, 1, 0, 1, 0, 2, 2, 1, 1, 0, 1, 0, 2, 2, 0)):
            kit = loadouts[role]
            if role == 1:
                kit = kit.replace("16301,16304", melee[seat % len(melee)])
            elif role == 2:
                kit = kit.replace("9185", bows[seat % len(bows)])
            team.append(kit + ";quests=" + quests)
        return team

    def __init__(self):
        self.k = 0
        self.role = ROLES[0]
        self.deeds = collections.Counter()
        self.t = 0
        self.arms, self.blood = (False, False, False), False  # what the kit attacks with: ice barrage, a bow, a blade; blood barrage
        self.life()

    def life(self):
        """What a seat starts each life with: its plan from the respawn room."""
        self.stage = "stock"
        self.engage_until = -1
        self.last_me, self.last_walk = None, None
        self.stuck = 0
        self.last = None
        self.mining = None
        self.hack_until = self.shut_at = self.idle = 0
        self.last_tile = None
        self.supplied = False
        self.stock_ticks = self.home_ticks = 0
        self.post_until = self.next_spread = self.post_ticks = 0
        self.post = "approach"
        self.island_route = False

    # ---- the view ----

    def read(self, view):
        cw = view.castlewars
        if not hasattr(Bot, "IX"):
            names = list(cw)
            Bot.IX = {n: i for i, n in enumerate(names)}
            Bot.P0 = Bot.IX["p0_present"]
        a = cw.array
        ix = Bot.IX
        self.cw, self.a, self.s, self.o, self.mask, self.view = cw, a, view.self, view.opponent, view.mask, view
        self.side = int(a[ix["zamorak"]] > 0.5)
        fl = round(a[ix["floor"]] * 3)
        x, fy = MID[0] + round(a[ix["x"]] * 32), MID[1] + round(a[ix["y"]] * 32)
        self.fl, self.me = fl, (x, fy + UNDER if fl < 0 else fy)
        self.slots = a[Bot.P0:Bot.P0 + SLOTS * SLOT].reshape(SLOTS, SLOT)
        kit = view.kit
        self.arms, self.blood = (kit.has_ice_barrage > 0.5, kit.has_ranged_set > 0.5, kit.has_melee_set > 0.5), kit.has_blood_barrage > 0.5

    def col(self, name):
        return float(self.a[Bot.IX[name]])

    def at(self, k):
        """Slot k's tile (absolute, on the map's y) and floor."""
        s = self.slots[k]
        fl = self.fl + round(s[5] * 3)
        x, fy = self.me[0] + round(s[3] * 32), (self.me[1] - (UNDER if self.fl < 0 else 0)) + round(s[4] * 32)
        return (x, fy + UNDER if fl < 0 else fy), fl

    def foes(self, reach=99):
        """The enemies in view on its floor within [reach] tiles, not in their death: (slot, distance)."""
        out = []
        for k in range(SLOTS):
            s = self.slots[k]
            if s[0] < 0.5:
                break
            if s[1] < 0.5 and abs(s[5]) < 0.01 and s[16] < 0.5 and s[6] < 1 and s[6] * 32 <= reach + 0.01:
                out.append((k, s[6] * 32))
        return out

    # ---- a fight ----

    def step_clear(self, a):
        """A player cannot swing through a target on the same tile. Fan out, then refocus."""
        exits = opens(*self.me) if self.fl in (0, -1) else 255
        for delta in range(8):
            d = (self.k + self.t + delta) % 8
            if exits & (1 << d) and self.walk(a, d + 1):
                self.engage_until = self.t + 6
                return True
        return False

    def clump(self, slot):
        """The enemies a barrage on [slot] would hit (those within a tile of it), and how many of them are not frozen."""
        sl = self.slots[slot]
        n = free = 0
        for o in self.slots:
            if o[0] < 0.5:
                break
            if o[1] < 0.5 and abs(o[5]) < 0.01 and o[16] < 0.5 and max(abs(o[3] - sl[3]), abs(o[4] - sl[4])) * 32 < 1.5:
                n += 1
                free += o[17] < 0.5
        return n, free

    def attack(self, a, slot):
        """A swing at [slot], made the focus in the same click: a barrage where it would hit several, else the style it
        holds, unless the slot protects against it."""
        if self.at(slot) == (self.me, self.fl) and self.step_clear(a):
            return True
        s, mask = self.s, self.mask
        sl = self.slots[slot]
        focus = sl[2] > 0.5
        if focus:
            open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        else:
            # the masks are the old focus's: what the kit holds goes out, and the game refuses what cannot
            open_ = [x for x, has in zip(STYLES, self.arms) if has]
        if not open_:
            return False
        if not focus:
            a["target"] = slot + 1
        prot = {1: sl[10], 2: sl[9], 3: sl[8]}  # the slot's protect magic, missiles, melee
        pick = next((x for x in open_ if s[WORN[x[0]]] > 0.5 and prot[x[0]] < 0.5), None)
        distance = sl[6] * 32
        if focus and distance <= 2.5 and prot[3] < 0.5 and mask["attack"][3]:
            special = next((k for k in (6, 3, 2, 5, 4) if k < len(mask["melee"]) and mask["melee"][k]), None)
            if special:
                a["attack"], a["melee"] = 3, special
                return True
        hit, free = self.clump(slot)
        if hit >= 2 and open_[0][0] == 1:
            pick = open_[0]
        elif sl[17] > 0.5 or distance <= 1.5:
            pick = next((x for x in open_ if x[0] == (3 if distance <= 1.5 else 2) and prot[x[0]] < 0.5), pick)
        elif prot[1] < 0.5:
            pick = next((x for x in open_ if x[0] == 1), pick)
        if pick is None:
            free_ = [x for x in open_ if prot[x[0]] < 0.5]
            pick = (free_ or open_)[0]
            if sl[15] > 0.5 or sl[6] * 32 > 1.5:  # a carrier, or one at range: ice barrage first, where it is open
                pick = next((x for x in free_ if x[0] == 1), pick)
        a["attack"] = pick[0]
        if pick[0] == 1:
            # ice while it would freeze someone, else blood, which heals
            blood = mask["mage"][2] if focus else self.blood
            a["mage"] = 2 if blood and not free else 1
        elif pick[1]:
            a[pick[1]] = pick[2]
        return True

    def fight(self, a, reach):
        """Fight the best enemy within [reach] tiles on its floor: its own standard's carrier, the team's call, one
        hitting it, the most hurt; whether it fights."""
        if self.carrying:
            return False
        foes = self.foes(reach)
        if not foes:
            return False
        calls = self.squad["calls"]
        caster = self.arms[0]
        def score(f):
            k, d = f
            s = self.slots[k]
            v = d * 0.2 + s[7] * 3  # near and hurt
            if s[15] > 0.5:
                v -= 20  # a carrier
            if s[14] > 0.5:
                v -= 1.5  # hitting this seat
            if s[2] > 0.5:
                v -= 0.8  # its focus: keep it
            here, _ = self.at(k)
            if calls.get((here, self.fl), -9) >= self.t - 1:
                v -= 2.5
            if caster:
                v -= 1.5 * min(self.clump(k)[0] - 1, 5)  # a barrage hits everyone within a tile of it
            return v
        k, d = min(foes, key=score)
        here, _ = self.at(k)
        if len(calls) > 200:
            for key in [key for key, t in calls.items() if t < self.t - 1]:
                del calls[key]
        calls[(here, self.fl)] = self.t
        if d == 0 and self.step_clear(a):
            return True
        return self.attack(a, k)

    def keep(self, a):
        """Prayer, food and potions, every tick."""
        s, mask = self.s, self.mask
        styles = [0, 0, 0]
        for k in range(SLOTS):
            sl = self.slots[k]
            if sl[0] < 0.5:
                break
            if sl[1] < 0.5 and sl[14] > 0.5:
                for st in range(3):
                    styles[st] += sl[11 + st]
            elif self.carrying and sl[1] < 0.5 and sl[13] > 0.5 and abs(sl[5]) < 0.01 and sl[6] * 32 <= 10:
                styles[2] += 0.6  # a caster in reach of a carrier freezes it next
        if max(styles) > 0:
            want = PRAY[styles.index(max(styles))]
        elif self.foes(8):
            want = PRAY[max(range(3), key=lambda i: self.slots[self.foes(8)[0][0]][11+i])]
        else:
            want = 0
        if want and mask["prayer"][want]:
            a["prayer"] = want
        elif want == 0 and (s.protect_melee > 0.5 or s.protect_missiles > 0.5 or s.protect_magic > 0.5):
            if mask["prayer"][4]:
                a["prayer"] = 4
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.89 and self.col("bandages") > 0 and mask["act"][2] and "act" not in a and not self.col("respawn_room"):
            a["act"] = 2
            self.deeds["bandages_used"] += 1
        # a carrier has no swing to lose by eating: it eats early
        if hp < (0.8 if self.carrying else 0.55) and mask["food"][1]:
            a["food"] = 1
            if hp < (0.6 if self.carrying else 0.35) and mask["karambwan"][1]:
                a["karambwan"] = 1
        elif hp < (0.9 if self.carrying else 0.45) and mask["potion"][1]:
            a["potion"] = 1  # a brew
        elif s.prayer < 0.12 and (mask["potion"][6] or mask["potion"][2]):
            a["potion"] = 6 if mask["potion"][6] else 2

    # ---- the way ----

    def go(self, a, goal, shut=()):
        """A walk toward [goal] (a map tile) by the map, round the mouths [shut]; whether it walks."""
        w = toward(self.me, goal, shut)
        if w and self.mask["walk"][w]:
            a["walk"] = w
            return True
        return False

    def walk(self, a, w):
        # the enemy's standard in its own team's hands and out of its view: the game's go to it would lead to its own
        # stand, so it goes where the team sees that carrier, else to the field's middle
        if (w == 11 and not self.carrying and self.col("their_safe") < 0.5 and self.col("their_dropped") < 0.5 and not self.squad["carrier"]
                and not any(self.slots[k][15] > 0.5 for k, _ in self.foes())):
            seen = self.squad["foe_carrier"]
            if seen and seen[0] >= self.t - 5 and seen[2] == 0 and self.fl == 0 and self.go(a, seen[1]):
                return True
            w = 14
        if self.mask["walk"][w]:
            a["walk"] = w
            return True
        return False

    def take(self, a, act, have):
        """Its supply room's item by [act] when it has none: there (walk 15) and from the table, a slot freed for it where
        the pack is full; whether it is still about it (False: it has one, or there is no room to be made)."""
        if have > 0:
            return False
        if self.mask["act"][act]:
            a["act"] = act
            return True
        at = (2427, 3074) if self.side == 0 else (2372, 3133)
        if self.fl == 0 and max(abs(self.me[0] - at[0]), abs(self.me[1] - at[1])) <= 2:
            return self.room(a)
        self.walk(a, 15)
        return True

    def room(self, a):
        """A full pack: a slot freed (the potion with the fewest doses, a bite, a bandage); whether it could."""
        s, mask = self.s, self.mask
        drinks = [k for k in range(1, 7) if mask["potion"][k]]
        if drinks:
            a["potion"] = min(drinks, key=lambda k: s[f"potion_{k}_doses"])
            return True
        if mask["food"][1]:
            a["food"] = 1
            return True
        if mask["act"][2] and self.col("bandages") > 0:
            a["act"] = 2
            return True
        return False

    # ---- the tick ----

    def join(self):
        # Count playing seats only. Roster questions can construct a temporary Bot.
        self.k = getattr(self, "seat", Bot.made % TEAM)
        self.role = ROLES[self.k]
        self.squad = TEAMS.setdefault(Bot.made // TEAM, {"calls": {}, "gate": False, "carrier": None, "foe_carrier": None, "back": None})
        Bot.made += 1

    def spread(self, a):
        """Move out of a barrage splash if there's a safer reachable tile. Stagger these steps by seat."""
        if self.fl or self.carrying or self.t < self.next_spread or (self.t + self.k) % 4:
            return False
        allies = []
        mage = False
        for sl in self.slots:
            if not sl[0]:
                break
            if sl[5] or sl[16]:
                continue
            if sl[1] and sl[6]*32 <= 3:
                allies.append((round(sl[3]*32), round(sl[4]*32)))
            elif not sl[1] and sl[13] and sl[6]*32 <= 10:
                mage = True
        def danger(x, y):
            return sum(max(abs(x-u), abs(y-v)) <= 1 for u, v in allies)
        crowded = danger(0, 0)
        if not mage or not crowded:
            return False
        exits = opens(*self.me)
        choices = []
        for d, (x, y) in enumerate(DIRS):
            if exits >> d & 1 and self.mask["walk"][d+1]:
                run = 2 if opens(self.me[0]+x, self.me[1]+y) >> d & 1 else 1
                choices.append((danger(run*x, run*y), (d-self.k)%8, d))
        if choices and min(choices)[0] < crowded:
            self.next_spread = self.t + 7
            return self.walk(a, min(choices)[2]+1)
        return False

    def outpost(self, a):
        """A ranged watch on the ramparts or the island. Redeploy when the approach is quiet."""
        if self.k not in (17, 18, 19) or self.post == "done" or not self.supplied:
            return False
        side = self.side
        if self.col("locked"):
            return True
        self.post_ticks += 1
        if self.k == 17:
            up, down, post = WALL_UP[side], WALL_DOWN[side], WALL_POST[side]
            if self.me in dist(post):
                if not self.post_until:
                    self.post_until = self.t + 95
                if self.t >= self.post_until or self.col("own_safe") < 0.5:
                    return self.climb(a, down, ((2416, 3075), (2383, 3132))[side])
                if self.fight(a, 9):
                    return True
                if dist(post)[self.me] <= 1:
                    return True
                return self.go(a, post)
            if self.post_until or self.post_ticks > 55:
                self.post_until = 0
                self.post = "done"
                return False
            return self.climb(a, up, ((2417, 3078), (2382, 3129))[side]) or self.walk(a, 15)
        if self.fl != 0:
            return self.walk(a, 14)
        post = ISLAND_POST[side if self.k == 18 else 1-side]
        if self.me not in dist(post):
            return self.walk(a, 14)
        if dist(post)[self.me] <= 1 and not self.post_until:
            self.post_until = self.t + 72
        if self.post_until and self.t <= self.post_until:
            if self.fight(a, 9) or dist(post)[self.me] <= 1:
                return True
        if self.post_ticks > 115 or self.post_until and self.t > self.post_until:
            self.post_until = 0
            self.post = "done"
            return False
        return self.go(a, post)

    def step(self, view):
        if not self.t:
            self.join()
        self.t += 1
        self.read(view)
        team, mask = self.squad, self.mask
        a = {}
        room = bool(self.col("respawn_room") or self.col("dying"))
        if room and not getattr(self, "was_home", False):
            self.life()
        self.was_home = room
        self.idle = self.idle + 1 if self.last_tile == self.me else 0
        self.last_tile = self.me
        self.carrying = self.col("carrying_theirs") > 0.5 or self.col("carrying_own") > 0.5
        if self.fl == 0 and self.me[0] >= 2436 and self.me[1] < 3100:
            return a  # the lobby: the game not begun
        # the team's calls: its carrier, the enemy's carrier seen
        if self.col("carrying_theirs") > 0.5:
            team["carrier"] = (self.t, self.me, self.fl, self.k)
        elif team["carrier"] and team["carrier"][3] == self.k:
            team["carrier"] = None
        for k in range(SLOTS):
            sl = self.slots[k]
            if sl[0] < 0.5:
                break
            if sl[15] > 0.5 and sl[1] < 0.5:
                team["foe_carrier"] = (self.t,) + self.at(k)
        if self.col("own_safe") > 0.5 and self.col("their_safe") > 0.5:
            team["foe_carrier"] = None
        # Four per click. Keep spare space for the ground floor supplies and the standard.
        stocking = self.col("respawn_room") > 0.5 and self.col("bandages") < (1.2 if self.k in (6, 7, 8, 13, 15, 16) else 0.8)
        if mask["act"][1]:
            a["act"] = 1
        elif stocking and mask["act"][2]:
            a["act"] = 2
        self.keep(a)
        if a.get("act") == 1:
            return a
        if stocking and self.home_ticks < 8:
            self.home_ticks += 1
            if not a.get("act"):
                tx, ty = ((2423, 3078), (2376, 3128))[self.side]
                x, y = self.me
                self.walk(a, 1 + min(range(8), key=lambda j: (x+DIRS[j][0]-tx)**2+(y+DIRS[j][1]-ty)**2))
            return a
        # There's no combat in sanctuary. A visible enemy outside used to keep respawns firing forever.
        if self.col("respawn_room"):
            self.walk(a, 15)
            return a
        if mask["act"][3] and self.fl == 0:
            # a large door shut in its way: opened (the enemy's on the way in, its own on the way home)
            mine = self.col("carrying_theirs") > 0.5 or self.col("carrying_own") > 0.5
            t = self.side if mine else 1 - self.side
            door = DOORS[t]
            shut = self.col("own_doors_open" if mine else "their_doors_open") < 0.5
            if shut and max(abs(self.me[0] - door[0]), abs(self.me[1] - door[1])) <= 2:
                a["act"] = 3
                self.deeds["doors_opened"] += 1
                return a
        if self.col("barricade_near"):
            # Hacking is a weak script. A repeated attack, walk or supply click cancels it.
            if self.t < self.hack_until:
                if a.get("act") == 2 and self.s.hitpoints < 0.35 * self.s.max_hitpoints:
                    self.hack_until = 0
                    return a
                return {}
            if (self.carrying or self.idle >= 2 or self.col("explosive_potions") or not self.foes(5)) and not a.get("act") and self.breach(a):
                return a
        else:
            self.hack_until = 0
        if not a.get("act") and not self.col("locked") and not self.col("respawn_room"):
            if self.fl >= 0 and self.idle >= 5 and (self.carrying or not self.foes(8)) and not self.post_until:
                if self.carrying and self.col("explosive_potions") and mask["act"][16]:
                    a["act"] = 16
                    return a
                if self.role != "keeper" and self.step_clear(a):
                    return a
            if self.supplied and self.spread(a):
                return a
        if self.carrying and self.idle >= 3 and not a.get("act") and self.foes(0) and self.step_clear(a):
            return a
        if self.col("carrying_theirs") > 0.5:
            self.carry(a)
            return a
        if self.col("carrying_own") > 0.5:
            team["back"] = (self.t, self.me, self.fl)
            if self.col("in_own_castle") > 0.5 and mask["act"][15]:
                a["act"] = 15
            else:
                self.walk(a, 12)
            return a
        own_away = self.col("own_safe") < 0.5
        # The closest runner can retrieve the standard. Its escort pins down anyone trying to return it.
        if self.col("their_dropped") and not self.col("their_flag_dz") and self.fl <= 0:
            dx, dy = self.col("their_flag_dx"), self.col("their_flag_dy")
            if 0 < max(abs(dx), abs(dy))*32 <= 12:
                if self.k % 3 and self.fight(a, 9):
                    return a
                if self.walk(a, 11):
                    return a
        # Leave two runners free to press the flag while escorts and hunters engage.
        if self.k in (8, 12, 13) and (self.k != 12 or self.col("their_catapult_broken")) and not own_away and not team["carrier"] and self.supplied and (self.k == 8 or self.t % 14 < 11):
            if self.breach(a) or self.walk(a, 11):
                return a
        if self.fl < 0 and self.mining is not None and self.dig(a):
            return a if a.get("act") in (7, 11) else {}
        if self.fl < 0 and self.fight(a, 8):
            return a
        carrier = team["carrier"]
        # a carrier waiting on its top floor for its own standard keeps three by it: the other escorts go for that standard
        if carrier and carrier[0] >= self.t - 1 and self.k in (9, 10, 14, 15, 16) and not (own_away and carrier[2] == 3 and self.k in (10, 14)):
            distance = max(abs(x-y) for x, y in zip(self.me, carrier[1])) if self.fl == carrier[2] else 100
            if distance > 3 and self.walk(a, 11):
                return a
            if distance <= 1 and mask["act"][14] and not a.get("act"):
                a["act"] = 14
            if self.fight(a, 8):
                return a
            # by the carrier, off its tile: a barrage on it would take them all
            if distance > 2:
                self.walk(a, 11)
            elif distance == 0:
                self.step_clear(a)
            return a
        # The third seat always uses the direct castle route, covering the island pair underground.
        if self.k in (6, 7, 10) and self.stage in ("stock", "down", "through") and not a.get("act"):
            self.tunneller(a)
            return a
        if self.k == 11 and self.role == "attacker" and not a.get("act") and self.col("own_catapult_broken"):
            if self.take(a, 5, self.col("toolkits")):
                return a
            if mask["act"][5]:
                a["act"] = 5
                return a
            if self.walk(a, 18):
                return a
        if self.k == 11 and self.role == "attacker" and not a.get("act") and not self.col("own_catapult_broken"):
            if self.gunner(a):
                return a
        if not a.get("act") and self.role not in ("keeper", "tunneller") and self.k != 11 and not self.supplied and self.stage == "stock":
            self.stock_ticks += 1
            if self.stock_ticks < 28:
                if self.take(a, 7, self.col("explosive_potions")):
                    return a
                if self.k in (4, 5, 12, 13) and self.take(a, 12, self.col("tinderboxes")):
                    return a
            self.supplied = True
        if not a.get("act") and self.outpost(a):
            return a
        if self.fl == 0 and not a.get("act") and self.col("respawn_room") < 0.5:
            side = SIDE_OUT[self.side][0] if self.col("own_side_open") else None
            if side and mask["act"][3] and max(abs(x-y) for x,y in zip(self.me, side)) <= 3:
                a["act"] = 3
                return a
            if self.k == 12 and not self.col("their_catapult_broken") and (self.col("tinderboxes") or self.col("explosive_potions")):
                x,y = ((2384,3117),(2413,3088))[self.side]
                if max(abs(self.me[0]-x),abs(self.me[1]-y)) <= 3:
                    if self.col("explosive_potions") and mask["act"][7]:
                        a["act"] = 7
                        return a
                    if mask["act"][12]:
                        a["act"] = 12
                        return a
                if self.walk(a, 18):
                    return a
            if self.k == 2 and not own_away and self.t % 130 < 48:
                if self.fight(a, 9):
                    return a
                if self.col("own_doors_open") and mask["act"][3] and self.t >= self.shut_at:
                    self.shut_at = self.t + 18
                    a["act"] = 3
                    return a
                if self.walk(a, 17):
                    return a
            if self.role in ("attacker", "hunter", "guard") and self.t % 18 < 11 and self.fight(a, 9):
                return a
        # A role's destination can be occupied by an enemy. A walk to that same tile cannot start combat.
        if not a.get("act") and any(d == 0 for _, d in self.foes(0)) and self.step_clear(a):
            return a
        # Keep the new angle long enough to select a target and swing before walking back into the pile.
        if self.t <= self.engage_until and self.fight(a, 5):
            return a
        # A tank can carry and bandage but may have no weapon. Stay in reach of a drop
        # while armed teammates attack, rather than walking onto the occupied standard every other tick.
        enemies = self.foes(6)
        if any(self.slots[k][15] > 0.5 for k, _ in enemies):
            if self.fight(a, 6):
                return a
            if mask["act"][14] and self.col("bandages") > 0:
                a["act"] = 14
                self.deeds["bandages_used"] += 1
            return a
        carrier = team["carrier"]
        escort = self.role == "attacker" and self.k < 10 and carrier and carrier[0] >= self.t - 1
        # A friendly carrier on the top floor cannot score while our standard is out.
        # Only the escort stays. The other runners must find our standard instead of walking onto the carrier.
        both_out = carrier and carrier[0] >= self.t - 1 and self.role in ("flank", "tunneller")
        seen = team["foe_carrier"]
        if (not own_away and seen and seen[0] >= self.t - 2 and self.role in ("hunter", "healer")
                and not self.col("their_safe") and not carrier):
            self.walk(a, 11)
            return a
        if own_away and (self.role in ("guard", "hunter", "healer") or (self.role == "attacker" and not escort) or both_out):
            self.recover(a)
            return a
        if self.role == "keeper" and self.k == 1 and self.t > 95 and not self.foes(10) and not own_away:
            self.attacker(a)
            return a
        getattr(self, self.role)(a)
        return a

    def recover(self, a):
        """Its own standard away: fight its carrier, else go where it lies or where the team last saw it."""
        foes = self.foes()
        carrier = next((k for k, d in foes if self.slots[k][15] > 0.5), None)
        if carrier is not None:
            if self.slots[carrier][6] == 0 and self.step_clear(a):
                return
            if self.slots[carrier][6] * 32 <= 8 and self.attack(a, carrier):
                return
            if self.slots[carrier][2] < 0.5 and self.mask["target"][carrier + 1]:
                a["target"] = carrier + 1
            if self.slots[carrier][2] > 0.5 and self.walk(a, 9):
                return
        back = self.squad["back"]
        if back and back[0] >= self.t - 1 and self.fl == back[2] and max(abs(self.me[0] - back[1][0]), abs(self.me[1] - back[1][1])) <= 2:
            # a teammate brings it home: it keeps by that one, off its tile, and fights what comes
            if not self.fight(a, 8) and self.me == back[1]:
                self.step_clear(a)
            return
        if self.fight(a, 2):
            return
        seen = self.squad["foe_carrier"]
        lost = self.col("own_flag_dx") == 0 and self.col("own_flag_dy") == 0  # out of its view
        if seen and seen[0] >= self.t - 3 and seen[2] == 0 and self.fl == 0 and lost:
            if self.go(a, seen[1]):
                return
        self.walk(a, 13)

    def carry(self, a):
        """Home with the enemy's standard: by the tunnels where it came that way, else the castles' ways."""
        if self.idle >= 2 and not a.get("act") and self.breach(a):
            return
        if self.tunnel_home(a):
            return
        self.walk(a, 11)

    # ---- the roles ----

    def attacker(self, a):
        if self.stage == "stock":
            if self.take(a, 7, self.col("explosive_potions")):
                return
            self.stage = "go"
        if self.breach(a):
            return
        c = self.squad["carrier"]
        # Break contact with a stack even when there is no friendly standard to escort.
        together = c and c[0] >= self.t - 2
        if self.fight(a, 8 if together or self.fl != 0 else 3):
            return
        if together and self.fl == c[2] and max(abs(x - y) for x, y in zip(self.me, c[1])) <= 2:
            if self.me == c[1]:
                self.step_clear(a)
            return
        self.walk(a, 11)

    def breach(self, a):
        """An enemy barricade in the way: a potion on it, else a tinderbox, else an attack."""
        if self.col("barricade_near") < 0.5:
            return False
        for act, deed in ((7, "barricades_blown"), (12, "barricades_lit"), (19, "barricades_hacked")):
            if self.mask["act"][act] and (act != 7 or self.col("explosive_potions") > 0):
                a["act"] = act
                if act == 19:
                    self.hack_until = self.t + 23
                self.deeds[deed] += 1
                return True
        return False

    def healer(self, a):
        mask = self.mask
        if mask["act"][14] and self.col("bandages") > 0:
            a["act"] = 14
            self.deeds["bandages_used"] += 1
            return
        if self.fight(a, 2):
            return
        self.walk(a, 11)

    def hunter(self, a):
        if self.fight(a, 6):
            return
        if self.squad["carrier"] or (self.t // 90 + self.k) % 3 == 0:
            self.walk(a, 11)
        elif self.idle >= 9 and self.t % 6 < 3:
            self.step_clear(a)
        else:
            self.walk(a, 14)

    def gate_off(self):
        """Its distance from its own gate on the floor below the top, else None."""
        if self.fl != 2 or self.col("in_own_castle") < 0.5:
            return None
        gate = GATE[self.side]
        return max(abs(self.me[0] - gate[0]), abs(self.me[1] - gate[1]))

    def clear(self, a):
        """Off the barricade's tiles: a barrage cast on a defender beside it would hit it too."""
        off = self.gate_off()
        if off is not None and off <= 1 and self.squad["gate"]:
            return self.walk(a, AWAY[self.side])
        return False

    def gunner(self, a):
        """Shuttle a rock from supplies and aim at an enemy crossing the midfield."""
        if self.col("rocks") <= 0:
            return self.take(a, 6, 0)
        if self.mask["act"][6]:
            foes = self.foes(15)
            if foes:
                k, _ = min(foes, key=lambda f: (not self.slots[f[0]][15], f[1]))
                if self.slots[k][2] < 0.5 and self.mask["target"][k + 1]:
                    a["target"] = k + 1
                    return True
            a["act"] = 6
            self.deeds["catapult"] += 1
            return True
        return self.walk(a, 18)

    def guard(self, a):
        """Below the gate: the floor under the top, fighting what comes up, kept off the barricade."""
        if self.clear(a):
            return
        if self.fight(a, 6):
            return
        off = self.gate_off()
        if off is not None and off <= 4:
            return
        self.walk(a, 12)

    def keeper(self, a):
        """The gate: a barricade on the foot of the stair to the top floor, blown with a potion for its own carrier
        only when that carrier is at the gate, set again once it has climbed; held from two tiles off."""
        team, mask = self.squad, self.mask
        bars, pots = self.col("barricades"), self.col("explosive_potions")
        if self.stage == "stock":
            if self.take(a, 9, bars) or self.take(a, 7, pots):
                return
            self.stage = "gate" if bars + pots > 0 else "full"
        if self.stage == "full":
            return self.guard(a)  # no room in the pack for either
        gate = GATE[self.side]
        off = self.gate_off()
        c = team["carrier"]
        at_gate = bool(c and c[0] >= self.t - 2 and c[2] == 2 and max(abs(c[1][0] - gate[0]), abs(c[1][1] - gate[1])) <= 4)
        if at_gate and not team.get("waits"):
            team["waits"] = self.t
        if not at_gate:
            team["waits"] = None
        crowd = any(d <= 4 for k, d in self.foes(6))  # enemies at the gate would climb behind the carrier
        if at_gate and team["gate"] and pots > 0 and (not crowd or self.t - team["waits"] > 40):
            if off is not None and off <= 1 and mask["act"][16]:
                a["act"] = 16  # the gate blown open for its carrier
                team["gate"] = False
                self.deeds["gate_opened"] += 1
                return
            if off is not None and off <= 4:
                self.walk(a, 12)
                return
        if off == 0 and mask["act"][9] and bars > 0 and not at_gate:
            a["act"] = 9
            team["gate"] = True
            self.deeds["barricades_set"] += 1
            return
        if off == 1 and self.last_walk == 12 and self.me == self.last_me:
            team["gate"] = True  # the foot of the stair refuses it: a barricade stands there
        self.last_me, self.last_walk = self.me, None
        if bars == 0 or (pots == 0 and team["gate"]):
            self.stage = "stock"  # restocks what it lacks
            self.walk(a, 15)
            return
        if team["gate"]:
            if self.clear(a):
                return
            if self.fight(a, 4):
                return
            if off is not None and off <= 4:
                if self.t - team.get("checked", 0) > 60 and off == 2:
                    team["checked"] = self.t  # still up? a step at it tells
                    if self.walk(a, 12):
                        self.last_walk = 12
                return
            self.walk(a, 12)
            return
        if off is not None and off > 0 and self.fight(a, 1):
            return
        if off != 0 and self.walk(a, 12):
            self.last_walk = 12

    def flank(self, a):
        """Round by the stepping stones and in by the enemy's side door, its lock picked: the way nobody holds."""
        if self.stage == "stock":
            self.stage = "out"
        if self.stage == "out":
            bank, off = CROSSING[self.side]
            if self.fl == 0 and self.me in dist(bank):
                if self.mask["act"][17] and max(abs(self.me[0] - bank[0]), abs(self.me[1] - bank[1])) <= 1:
                    a["act"] = 17
                    self.stage = "stones"
                    self.deeds["stones_crossed"] += 1
                    return
                if self.go(a, bank):
                    return
            if self.fight(a, 1):
                return
            self.walk(a, 16)
            return
        if self.stage == "stones":
            if self.col("locked") > 0.5:
                return
            if self.mask["act"][17]:
                a["act"] = 17
                return
            self.walk(a, CROSSING[self.side][1])
            self.stage = "side"
            return
        if self.stage == "side":
            door, step = SIDE_OUT[1 - self.side]
            there = self.fl == 0 and max(abs(self.me[0] - door[0]), abs(self.me[1] - door[1])) <= 1
            if there and self.mask["act"][3]:
                a["act"] = 3  # the lock picked (the enemy's own team opens it outright)
                self.deeds["locks_picked"] += 1
                return
            if there and self.col("their_side_open") > 0.5:
                self.walk(a, step)
                self.stage = "in"
                self.deeds["side_door_runs"] += 1
                return
            if self.fight(a, 1):
                return
            if self.fl == 0 and self.go(a, door):
                return
            self.stage = "in"
        if self.fight(a, 1):
            return
        self.walk(a, 11)

    def tunneller(self, a):
        """Down its trapdoor, through the tunnels (their rocks mined), up into the enemy's castle by its ladder."""
        if self.stage == "stock":
            if self.take(a, 11, self.col("pickaxes")) or self.take(a, 7, self.col("explosive_potions")):
                return
            self.stage = "down" if self.col("pickaxes") > 0 else "go"
            self.island_route = self.t < 150 or (self.t // 210 + self.side) % 3 == 0
        if self.stage == "go" and self.fl >= 0:
            return self.attacker(a)
        if self.fl < 0:
            if self.dig(a):
                return
            if self.idle > 6 and self.step_clear(a):
                return
            if self.collapse(a):
                return
            if self.stage == "down":
                self.stage = "through"
            if self.k == 7 and (self.island_route or self.t % 200 < 100):
                # Surface at the far island hatch and cut off traffic on the bridge.
                end = 1 - self.side
                if self.climb(a, ISLAND_LADDER[end], ISLAND_AT[end]):
                    if a.get("act") == 10:
                        self.stage = "in"
                    return
            if self.climb(a, LADDER[1 - self.side], LADDER_AT[1 - self.side]):
                if a.get("act") == 10:
                    self.stage = "in"
                    self.deeds["tunnel_runs"] += 1
                return
            self.stuck += 1
            if self.stuck > 20:
                self.stage = "go"
            return
        if self.stage == "down":
            if self.k == 6 and (self.island_route or self.t % 200 < 100):
                if self.fl == 0 and self.climb(a, HATCH[self.side], HATCH_AT[self.side]):
                    return
                self.walk(a, 14)
                return
            if self.fl == 0 and self.climb(a, TRAPDOOR[self.side], TRAP_AT[self.side]):
                return
            self.walk(a, 15)
            return
        if self.fight(a, 1):
            return
        self.walk(a, 11)

    def dig(self, a):
        """At a mouth whose rocks stand, the pickaxe on them (no other click while it swings), or a potion."""
        for k, m in enumerate(MOUTHS):
            r = self.col(f"rocks_{k}")
            if r <= 0:
                continue
            if max(abs(self.me[0] - m[0]), abs(self.me[0] - m[0] - 1), abs(self.me[1] - m[1]), abs(self.me[1] - m[1] - 1)) > 2:
                continue
            near = min(max(abs(self.me[0] - x), abs(self.me[1] - y)) for x in (m[0], m[0] + 1) for y in (m[1], m[1] + 1))
            if near > 1:
                continue
            if self.mining == k and self.t - self.mine_t < 14:
                return True  # its swings run on
            if self.mask["act"][7] and self.col("explosive_potions") > 0:
                a["act"] = 7
                self.deeds["rocks_blown"] += 1
                return True
            if self.idle < 3 and (self.view.fight.moving > 0 or self.view.fight.destination_distance > 0):
                return True  # the walk ends first (a walk's pulse would stop the swings)
            if self.mask["act"][11] and self.col("pickaxes") > 0:
                a["act"] = 11
                if self.mining != k:
                    self.deeds["rocks_mined"] += 1
                self.mining, self.mine_t = k, self.t
                return True
        self.mining = None
        return False

    def tunnel_home(self, a):
        """The enemy's standard home by the tunnels: down the enemy's trapdoor, along them, up its own ladder."""
        # without a tool it goes round the mouths whose rocks stand, and stays above where they shut the way
        shut = () if self.col("pickaxes") or self.col("explosive_potions") else tuple(k for k in range(4) if self.col(f"rocks_{k}") > 0)
        home = dist(LADDER_AT[self.side], shut)
        if self.fl < 0:
            if self.dig(a):
                return True
            if self.me in home:
                return self.climb(a, LADDER[self.side], LADDER_AT[self.side], shut)
            return self.climb(a, LADDER[1 - self.side], LADDER_AT[1 - self.side], shut)
        if self.fl == 0 and self.col("in_their_castle") > 0.5 and LADDER_AT[1 - self.side] in home:
            return self.climb(a, TRAPDOOR[1 - self.side], TRAP_AT[1 - self.side])
        return False

    def climb(self, a, it, beside, shut=()):
        """The ladder or trapdoor [it]: climbed within a tile, else a walk to the tile [beside] it; whether it goes."""
        if max(abs(self.me[0] - it[0]), abs(self.me[1] - it[1])) <= 1 and self.mask["act"][10]:
            a["act"] = 10
            return True
        return self.go(a, beside, shut)

    def collapse(self, a):
        """A cave wall it stands by brought down on an enemy at that wall's mouth."""
        if not self.mask["act"][11] or (self.col("pickaxes") == 0 and self.col("explosive_potions") == 0):
            return False
        for w, mouth in zip(WALLS, WALL_MOUTH):
            if max(abs(self.me[0] - w[0]), abs(self.me[1] - w[1])) > 1 or self.col(f"rocks_{mouth}") > 0:
                continue
            m = MOUTHS[mouth]
            if max(abs(self.me[0] - m[0]), abs(self.me[1] - m[1])) <= 2:
                continue  # it stands on the mouth itself
            for k, d in self.foes(6):
                there, _ = self.at(k)
                if m[0] <= there[0] <= m[0] + 1 and m[1] <= there[1] <= m[1] + 1:
                    a["act"] = 11
                    self.deeds["collapses"] += 1
                    return True
        return False
