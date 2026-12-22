"""Clan Wars combat policy for the Plateau arena.

Mages freeze groups and heal through blood barrage. Rangers spread out on
the approach and concentrate their fire once enemies come into range.
Each fight shares target commitments and recent enemy sightings.
"""

from functools import lru_cache
from base64 import b85decode
from zlib import decompress

DIRECTIONS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))
NO_ACTION = (0, 0, 0, 0, 0, 0, 0, 0, 0)
CLAN_SIZE = 20


LOW_MAGE = (
    'stats=50,20,1,34,1,45,94;sets=4675,2414,1704,7399,7398,4109,4097,7460,4156,2550;items=;food=385x12;'
    'combo=3144x4;pots=0,0,1,0,2,2;boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=;'
    'more_runes=566x15'
)

LOW_RANGER = (
    'stats=1,1,1,34,70,37,1;sets=9185,10499,1704,1129,2497,2491,1169,1540,2550;items=;food=385x16;combo=3144x6;'
    'pots=0,0,1,2,3,0;boosts=;eagle=0;mystic=0;smite=0;ammo=9244x30;runes=0;book=modern;quests='
)

MID_MAGE = (
    'stats=50,70,1,64,1,55,99;sets=4675,2414,1704,4712,4714,4708,4097,7462,13734,6731;items=;food=385x10;'
    'combo=3144x4;pots=0,0,0,0,4,3;boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=;'
    'more_runes=566x35,560x80,565x100'
)

MID_RANGER = (
    'stats=1,40,1,64,99,44,60;sets=9185,10499,1704,2503,2497,7460,6326,6328,2550,1540;items=;food=385x14;'
    'combo=3144x4;pots=0,0,1,3,4,2;boosts=;eagle=1;mystic=0;smite=0;ammo=9244x220;runes=0;book=modern;quests='
)

HIGH_MAGE = (
    'stats=75,99,1,99,1,99,99;sets=4675,2414,1704,20990,20986,20982,4097,7462,13736,6731;items=;food=385x10;'
    'combo=3144x4;pots=0,0,0,0,4,3;boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;quests=;'
    'curses=1;more_runes=566x45,560x140,565x140'
)

HIGH_RANGER = (
    'stats=1,99,1,99,99,99,99;sets=9185,10499,6585,20990,13873,13876,7462,6328,2550,13736;items=;food=385x14;'
    'combo=3144x4;pots=0,0,0,3,4,3;boosts=;eagle=1;mystic=0;smite=1;ammo=9244x250;runes=0;book=modern;quests=;'
    'curses=1'
)

MAX_MAGE = (
    'stats=99,99,99,99,99,99,99;sets=14385,14663,6585,20990,20986,14664,17196,17594,13740,15663;items=;'
    'food=385x9;combo=3144x4;pots=0,0,0,0,4,3;boosts=;eagle=0;mystic=1;smite=0;ammo=0x0;runes=1;book=ancient;'
    'quests=;curses=1;more_runes=566x100,560x400,565x400,555x400'
)

MAX_RANGER = (
    'stats=99,99,99,99,99,99,99;sets=16012,14663,6585,17478,17467,14664,16013,17412,15663,13740;items=;'
    'food=385x14;combo=3144x4;pots=0,0,0,3,4,3;boosts=;eagle=1;mystic=0;smite=1;ammo=16041x450;runes=0;'
    'book=modern;quests=;curses=1'
)

MAX_RANGER_2 = (
    'stats=99,99,99,99,99,99,99;sets=16012,14663,6585,17478,17467,14664,16013,17412,15663,13740;items=;'
    'food=385x14;combo=3144x4;pots=0,0,0,3,4,3;boosts=;eagle=1;mystic=0;smite=1;ammo=16040x500;runes=0;'
    'book=modern;quests=;curses=1'
)

TEAM_ROSTERS = {
    3500: (
        LOW_MAGE, LOW_MAGE, LOW_MAGE, LOW_RANGER, LOW_RANGER,
        LOW_RANGER, LOW_RANGER, LOW_RANGER, LOW_RANGER, LOW_RANGER,
        LOW_MAGE, LOW_MAGE, LOW_MAGE, LOW_RANGER, LOW_RANGER,
        LOW_RANGER, LOW_RANGER, LOW_RANGER, LOW_RANGER, LOW_RANGER,
    ),
    6500: (
        MID_MAGE, MID_MAGE, MID_MAGE, MID_MAGE, MID_MAGE,
        MID_RANGER, MID_RANGER, MID_RANGER, MID_RANGER, MID_RANGER,
        MID_MAGE, MID_MAGE, MID_MAGE, MID_MAGE, MID_MAGE,
        MID_RANGER, MID_RANGER, MID_RANGER, MID_RANGER, MID_RANGER,
    ),
    10000: (
        HIGH_MAGE, HIGH_MAGE, HIGH_MAGE, HIGH_MAGE, HIGH_MAGE,
        HIGH_RANGER, HIGH_RANGER, HIGH_RANGER, HIGH_RANGER, HIGH_RANGER,
        HIGH_MAGE, HIGH_MAGE, HIGH_MAGE, HIGH_MAGE, HIGH_MAGE,
        HIGH_RANGER, HIGH_RANGER, HIGH_RANGER, HIGH_RANGER, HIGH_RANGER,
    ),
    13860: (
        MAX_MAGE, MAX_MAGE, MAX_MAGE, MAX_MAGE, MAX_MAGE,
        MAX_RANGER, MAX_RANGER, MAX_RANGER, MAX_RANGER, MAX_RANGER,
        MAX_MAGE, MAX_MAGE, MAX_MAGE, MAX_MAGE, MAX_MAGE,
        MAX_RANGER_2, MAX_RANGER_2, MAX_RANGER_2, MAX_RANGER_2, MAX_RANGER_2,
    ),
}

# Plateau collision data, in rows of y and then x.
SHOT_FLAGS = {(-14, 13): 4104, (-13, 12): 1026, (-13, 13): 218538, (-13, 14): 16416, (-12, -13): 4104, (-12, 13): 65664, (-11, -14): 1026, (-11, -13): 218538, (-11, -12): 16416, (-10, -13): 65664, (0, -22): 131328, (0, -21): 131328, (0, 22): 131328, (0, 23): 131328, (1, -22): 131328, (1, -21): 131328, (1, 3): 4104, (1, 22): 131328, (1, 23): 131328, (2, -22): 131328, (2, -21): 131328, (2, 2): 1026, (2, 3): 218538, (2, 4): 16416, (2, 22): 131328, (2, 23): 131328, (3, -22): 131328, (3, -21): 131328, (3, 3): 65664, (3, 22): 131328, (3, 23): 131328, (13, -12): 4104, (14, -13): 1026, (14, -12): 218538, (14, -11): 16416, (15, -12): 65664, (15, 17): 4104, (16, 16): 1026, (16, 17): 218538, (16, 18): 16416, (17, 17): 65664}
STRIDES = decompress(b85decode(
    'c-rk;368@c4Ez$~|37ZGEjK0!;ZBUSvec!i>oGp5mD*!bL}ksDKb7t$(iGn7u&=h_=PF-s(>Eu79|t6_Qg%Q6_J8Sz5b&i?K'
    ')Sn}AM<=<|C{PhtVjLyZTh)OCGszS{BZaZQif`LVyf}7`$<z!Kw(i%rT8yFLlH~#%MbMPQNWjiI{tqPeOu?;*>gntdlSVt1n'
    '?wyc{_+(h@PtPBrPXWnZFM|%Dl(pDEZWgFT{ETo)+obYA29VJ->=a?Fyx+wI?`(!P#U^j^nf+e~!-p&vm@0#m{&cUvmep)EW'
    'l<EwvlI1suX)%qJK=7qF+J<&x8TW5v(>m)nV%d>+SF6XF=s9%{5)C}X{I{%w@KFXhvCBUZW{am&RqvvAyX@wg(4bMN}m1Kdn'
    'LFk7#mjVlwkmEkx&{*)ErNH=iw{T<@C1?{Z}j%|$KScoI|xTSsm5JhX|lcq+HOX?$^M_sk2ze*z%SCMEcfI!cZynLVNq?bOr'
    's*$yg*Ww+wH>q%TJ(1J%xwZ5WA&w?C;j8lJ9<pQIDzQ1((>u1+$JkCQYgTVo2iW?I#2vl$(P~94euCrV_%yN8HPyL=>ZOurw'
    '5i|Bu9pgqbvW7>NwV?@hP60fOzHq!|4<Md9yfvMpO)a+J#Um%693-5H$bEBJIFf1^LD>O@{K3NJ(6!c5yu(#q+~V1aq@k)zE'
    '!jB`kWOwKFTld-scn?Lx^_kb0WkMug7uIKBwz@*z}PK`i>9Aaj!mSW#2>c#=ZTb;J7x9D6Fr7$5HSc?+whaFq!j6QYYWouA='
    'N-j?~E?;2*oy$>sj|vvAz~{`ly`<L12pP_Mq#L++1{&U*m{$I|{|^t*sJ)>Y=?c(;%2`W<ca$fw*N9}@>u)>q{|z#?%#Wqq}'
    'ue|#B`wQ)f8y>jyEI*ET2JV(U=^?66|yE*W69l^6#98m2SkAESs%|wnk&WL7&S;~J8EW@v!c~|NeAA@Hm&dAZ}nNPwmH+`<<'
    'G^7Ymf9Bl^dVL{2AZ8Lt6n|hveuqtTbmwz{jGnJ&9n9~X)2D0h2ir_|wDK?$b}}<8OKEmCX3h?{nG{CDPUm-iW_-eX&!Js8^'
    'S^n%2Km7@6U+2OTAQ(`YqMr=&#H}P-nv=1o_tJBd^Eo^@&CLYIlNB3AH!GlzTSSY*4`qW0nPfSGs?}120v*lxIukaJ{kX?;F'
    'W*=UA|Twirm^d6wjis`uuWz9K)BaRrGP>`UB+{MWz'
))


def distance_squared(x, y, to_x, to_y):
    return (x - to_x) ** 2 + (y - to_y) ** 2


def projectile_direction(dx, dy):
    if dx > 0:
        return 1 if dy > 0 else 3 if dy < 0 else 2
    if dx < 0:
        return 7 if dy > 0 else 5 if dy < 0 else 6
    return 0 if dy > 0 else 4


@lru_cache(maxsize=65536)
def line_of_sight(x, y, ex, ey):
    if max(abs(x), abs(ex)) < 10 and max(abs(y - 3), abs(ey - 3)) < 10:
        if x < 0 and ex < 0 or x > 3 and ex > 3 or y < 2 and ey < 2 or y > 4 and ey > 4:
            return True
    flags = SHOT_FLAGS.get
    while x != ex or y != ey:
        dx = (ex > x) - (ex < x)
        dy = (ey > y) - (ey < y)
        nx, ny = x + dx, y + dy
        if flags((nx, ny), 0) & (PROJECTILE_MASKS[projectile_direction(dx, dy)] | 0x20000):
            return False
        if dx and dy and (flags((nx, y), 0) & (0x12c0180 if dx > 0 else 0x12c0108) or
                          flags((x, ny), 0) & (0x12c0120 if dy > 0 else 0x12c0102)):
            return False
        x, y = nx, ny
    return True


PROJECTILE_MASKS = (0x12c0120, 0x12c01e0, 0x12c0180, 0x12c0183, 0x12c0102, 0x12c010e, 0x12c0108, 0x12c0138)


@lru_cache(maxsize=3300)
def steps_from(x, y):
    offset = ((y + 27) * 57 + x + 26) * 8
    steps = []
    for j, (dx, dy) in enumerate(DIRECTIONS):
        stride = STRIDES[offset + j] - 48
        if stride:
            steps.append((j + 1, x + dx * stride // 2, y + dy * stride // 2))
    return tuple(steps)


class Clan:
    __slots__ = ("volley_tick", "volleys", "last_contact")

    def __init__(self):
        self.volley_tick = -1
        self.volleys = {}
        self.last_contact = None


def direction(dx, dy):
    if dx > 0:
        return 2 if dy > 0 else 4 if dy < 0 else 3
    if dx < 0:
        return 8 if dy > 0 else 6 if dy < 0 else 7
    return 1 if dy > 0 else 5 if dy < 0 else 0


def steer(x, y, ex, ey, reach):
    current = distance_squared(x, y, ex, ey)
    preferred = direction(ex - x, ey - y)
    if current > reach + 24:
        if any(a == preferred for a, _, _ in steps_from(x, y)):
            return preferred
    best, pick = 1e9, preferred
    for action, nx, ny in steps_from(x, y):
        distance = distance_squared(nx, ny, ex, ey)
        cost = distance
        if distance <= reach and distance > 0 and line_of_sight(nx, ny, ex, ey):
            cost -= 35
        if distance == 0:
            cost += 30
        if cost < best:
            best, pick = cost, action
    return pick


class Bot:
    made = 0
    clan = None

    def __init__(self):
        if Bot.made % CLAN_SIZE == 0 or Bot.clan is None:
            Bot.clan = Clan()
        self.clan = Bot.clan
        Bot.made += 1
        self.side = 0
        self.last_cast = -20
        self.reach = 49

    def team(self, gold, levels, seats):
        if gold is None:
            from rs_rl.byok import anchor
            return anchor("clan-wars", gold, levels)
        return list(TEAM_ROSTERS[levels][:seats])

    def step(self, view):
        war = view.clanwars.array
        if not war[0] or war[1]:
            return NO_ACTION
        x, y = round(float(war[7]) * 32), round(float(war[8]) * 32)
        if not self.side:
            if abs(x) > 28 or abs(y) > 29:
                return NO_ACTION
            self.side = 1 if y >= 0 else -1
            if self.loadout and "sets=16012," in self.loadout:
                self.reach = 64
        if not (-26 <= x <= 30 and -27 <= y <= 28):
            return NO_ACTION

        s = view.self.array
        mask = view.mask
        tick = view.tick
        hp = round(float(s[0]) * 99)
        full = round(float(s[1]) * 99)
        missing = full - hp
        magic = round(float(s[28]) * 99)
        ranged = bool(s[36])
        melee = bool(s[35])
        caster = bool(s[34])
        walk, attack, target, mage, melee_opt = 0, 0, 0, 0, 0
        pressure = [0.0, 0.0, 0.0]
        enemies = []
        for idx in range(20):
            off = 12 + 18 * idx
            if not war[off]:
                break
            if war[off + 14]:
                continue
            dx = round(float(war[off + 2]) * 32)
            dy = round(float(war[off + 3]) * 32)
            dist_sq = dx * dx + dy * dy
            clear = dist_sq <= 121 and line_of_sight(x, y, x + dx, y + dy)
            style = 2 if war[off + 11] else 1 if war[off + 10] else 0
            active = bool(war[off + 12])
            if dist_sq <= (26, 105, 130)[style]:
                pressure[style] += ((0.3, 0.8, 1.2)[style] + (5.0 if active else 0.0))
            enemies.append((idx + 1, x + dx, y + dy, dist_sq, float(war[off + 5]), style,
                            bool(war[off + 8]), bool(war[off + 7]), bool(war[off + 15]), bool(war[off + 1]),
                            float(war[off + 16]), active, clear))

        prayer = 0
        p_mask = mask["prayer"]
        if enemies:
            if x or y:
                pressure[2] += 0.25
            if self.clan.last_contact is None or self.clan.last_contact[0] != tick:
                self.clan.last_contact = tick, enemies[0][1], enemies[0][2]
            threat = -1.0
            for j in (2, 1, 0):
                if p_mask[3 - j] and pressure[j] > threat:
                    threat, prayer = pressure[j], 3 - j

        hits_on_me = round(float(war[9]) * 7)
        damage = float(view.events.array[1]) * 50
        incoming = bool(s[43])
        under_fire = hits_on_me > 0 or damage > 0 or incoming
        urgent = under_fire and (hp < 16 + 8 * min(6, hits_on_me) or hp <= 0.46 * full)
        food = combo = pot = 0
        p = mask["potion"]

        if enemies:
            if mask["food"][1] and missing >= (14 if urgent else 20) and (urgent or under_fire and missing >= 30 or missing >= 37):
                food = 1
            if mask["karambwan"][1] and missing >= (24 if food else 15) and (
                    hp <= 22 + 8 * min(7, hits_on_me) - 18 * food or (hits_on_me >= 5 and missing >= 35)):
                combo = 1

        if p[2] and (caster and magic < 94 or ranged and s[29] < s[68] - 0.01 or
                     s[70] > 0.30 and s[2] < (0.16 if caster else 0.23)):
            pot = 2
        elif p[6] and s[2] < 0.17:
            pot = 6
        elif p[1] and (not enemies and tick < 4 and s[42] <= s[66] or
                       missing - 20 * food - 18 * combo >= (13 if caster else 8) and
                       (not caster or urgent or not s[39] and magic < 94)):
            pot = 1
        elif p[5] and ranged:
            pot = 5

        if not enemies:
            lane = (self.seat % 5 - 2) * 4
            rank = 16 + 2 * (self.seat // 5)
            if caster:
                rank -= 2
            rank = max(-23, rank - 2 * tick)
            dx, dy = lane - x, self.side * rank - y
            contact = self.clan.last_contact
            if tick > 20 and contact is not None and tick - contact[0] <= 8:
                dx, dy = contact[1] + (self.seat % 5 - 2) * 2 - x, contact[2] - y
            if tick > 65 and rank < -20:
                dx = ((-1 if (tick // 50 + self.seat // 5) % 2 else 1) * 19) - x
                dy = ((-1 if (tick // 100) % 2 else 1) * self.side * 19) - y
            if mask["walk"][1]:
                walk = direction(dx if abs(dx) >= 2 else 0, dy if abs(dy) >= 2 else 0)
            return attack, melee_opt, mage, pot, food, combo, prayer, walk, target

        if not caster and not ranged and not melee:
            if mask["walk"][1]:
                dx = x - enemies[0][1]
                dy = y - enemies[0][2]
                walk = direction(dx, dy if dy else self.side)
            return attack, melee_opt, mage, pot, food, combo, prayer, walk, target

        # Share commitments made this tick. Reserving a few casts per enemy limits
        # wasted shots when a previous projectile is about to remove the target.
        clan = self.clan
        if clan.volley_tick != tick:
            clan.volley_tick = tick
            clan.volleys.clear()
        volleys = clan.volleys

        ready_to_cast = caster and tick >= self.last_cast + 3 and ((magic >= 94 and s[31] > 0) or
                                                                (magic >= 92 and s[32] > 0))
        cast_range = 100
        if ready_to_cast and s[5] <= 0.125 and not food and not combo and pot != 1:
            best_score = -1e9
            choice = None
            for e in enemies:
                idx, ex, ey, dsq, ehp, style, prot, _, frozen, focus, combat, active, clear = e
                if dsq > cast_range or dsq == 0 or not clear:
                    continue
                other_count = 0
                value = 0.0
                for other in enemies:
                    if abs(other[1] - ex) <= 1 and abs(other[2] - ey) <= 1 and other is not e:
                        value += 0.61 if other[6] else 0.96
                        other_count += 1
                committed = volleys.get((ex, ey), 0)
                if other_count:
                    value *= 0.77 + 0.23 * ehp
                value += (0.67 if prot else 1.05) * (1.16 - 0.35 * ehp)
                value += (0.43 if style != 2 else 0.25) if not frozen else 0
                value += 0.08 if active else 0
                value -= 0.003 * dsq
                value -= committed * (0.27 + 0.24 * (1 - ehp))
                if value > best_score:
                    best_score = value
                    choice = e
            if choice is not None:
                idx, ex, ey, _, ehp, style, _, _, frozen, focus, _, _, _ = choice
                attack = 1
                target = 0 if focus else idx
                mage = 2 if s[32] > 0 and magic >= 92 and (s[31] <= 0 or magic < 94 or
                           missing >= (5 if frozen else 17)) else 1
                self.last_cast = tick
                volleys[(ex, ey)] = volleys.get((ex, ey), 0) + 1
                return attack, melee_opt, mage, pot, food, combo, prayer, walk, target

        closest = enemies[0]
        idx, ex, ey, dsq, _, _, _, _, frozen, focus, _, _, clear = closest
        dx, dy = ex - x, ey - y
        if ranged:
            best_score = -1e9
            choice = None
            reach = self.reach
            for e in enemies:
                slot, ex, ey, dist, ehp, style, _, protect, _, focused, combat, active, clear = e
                if not dist or dist > reach or not clear:
                    continue
                commitment = volleys.get((ex, ey), 0)
                value = 1.35 * (1.0 - ehp) + (0.15 if style == 2 else 0) + (0.05 if active else 0)
                value -= 0.65 if protect else 0
                value -= 0.009 * dist + (0.10 + 0.17 * (1 - ehp)) * max(0, commitment - 2)
                if focused:
                    value += 0.23 + (0.7 if s[5] > 0.125 and s[9] else 0)
                if value > best_score:
                    best_score, choice = value, e
            if choice is not None:
                idx, ex, ey, dsq, _, _, _, _, _, focus, _, _, _ = choice
                if s[5] <= 0.125 and not food and not combo:
                    volleys[(ex, ey)] = volleys.get((ex, ey), 0) + 1
                if not food and not combo or hits_on_me <= 2 or not mask["walk"][1]:
                    if mask["prayer"][4] and not under_fire and sum(pressure) < 2.3 and hp < full - 3:
                        prayer = 4
                    return (2, 0, 0, pot, food, combo, prayer, 0, 0 if focus else idx)
            if mask["walk"][1]:
                dx, dy = closest[1] - x, closest[2] - y
                if under_fire and urgent:
                    walk = direction(-dx, -dy if dy else self.side)
                else:
                    walk = steer(x, y, closest[1], closest[2], self.reach)
            return attack, melee_opt, mage, pot, food, combo, prayer, walk, target
        if melee and not caster:
            return 3, 1, mage, pot, food, combo, prayer, walk, idx

        if mask["walk"][1]:
            if (hits_on_me >= 3 and under_fire and (hp < full * 0.60 or dsq < 30)) or dsq <= 5:
                # Pull hostile melee and piled players away from the rest of the formation.
                walk = direction(-dx, -dy if dy else self.side)
            elif dsq > 95 or not clear:
                # A short step preserves the back line when a foe enters casting range next tick.
                walk = steer(x, y, ex, ey, 100)
            elif not ready_to_cast:
                # Leave 3x3 barrage clusters before the next cast is available.
                repel_x = repel_y = neighbors = 0
                for off in range(372, 714, 18):
                    if not war[off] or war[off + 4] > 0.0625:
                        break
                    if not war[off + 14]:
                        repel_x -= round(float(war[off + 2]) * 32)
                        repel_y -= round(float(war[off + 3]) * 32)
                        neighbors += 1
                if neighbors >= 1:
                    if repel_x == 0 and repel_y == 0:
                        repel_x = -1 if self.seat % 2 else 1
                        repel_y = self.side if self.seat % 4 < 2 else -self.side
                    walk = direction(repel_x, repel_y)
        return attack, melee_opt, mage, pot, food, combo, prayer, walk, target

