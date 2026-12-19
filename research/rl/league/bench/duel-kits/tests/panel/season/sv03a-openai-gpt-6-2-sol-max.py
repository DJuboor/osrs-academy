"""An Express Duel Arena policy using the combat clock, equipment and visible attacks."""
from math import ceil


# Equipment bonuses and sets used by the arena's duel fixtures.
ITEMS = {
    542: (7, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 5, 0, 0)),
    544: (4, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 6, 0, 0)),
    853: (3, 2, 4, 1, 4, 4, (0, 0, 0, 0, 29, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    890: (13, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 31)),
    1033: (7, 0, 4, 0, 0, 2, (0, 0, 0, 2, 0, 0, 0, 0, 3, 0, 0, 0, 3, 0, 0)),
    1035: (4, 0, 4, 0, 0, 2, (0, 0, 0, 2, 0, 0, 0, 0, 3, 0, 3, 0, 3, 0, 0)),
    1059: (9, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 1, 2, 0, 0, 0, 0, 0, 0, 0)),
    1079: (7, 0, 4, 0, 0, 2, (0, 0, 0, -21, -7, 51, 49, 47, -4, 49, 15, 0, 0, 0, 0)),
    1127: (4, 0, 4, 0, 0, 2, (0, 0, 0, -30, -10, 82, 80, 72, -6, 80, 40, 0, 0, 0, 0)),
    1163: (0, 0, 4, 0, 0, 2, (0, 0, 0, -6, -2, 30, 32, 27, -1, 30, 7, 0, 0, 0, 0)),
    1201: (5, 0, 4, 0, 0, 2, (0, 0, 0, -8, -2, 44, 48, 46, -1, 46, 40, 0, 0, 0, 0)),
    1333: (3, 3, 4, 0, 0, 1, (7, 45, -2, 0, 0, 0, 1, 0, 0, 0, 0, 44, 0, 0, 0)),
    1712: (2, 0, 4, 0, 0, 2, (10, 10, 10, 10, 10, 3, 3, 3, 3, 3, 3, 6, 3, 0, 0)),
    1725: (2, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 10, 0, 0, 0)),
    1727: (2, 0, 4, 0, 0, 2, (0, 0, 0, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    2414: (1, 0, 4, 0, 0, 2, (0, 0, 0, 10, 0, 1, 1, 2, 10, 0, 5, 0, 0, 0, 0)),
    2497: (7, 0, 4, 0, 0, 2, (0, 0, 0, -10, 17, 31, 25, 33, 28, 31, 30, 0, 0, 0, 0)),
    2503: (4, 0, 4, 0, 0, 2, (0, 0, 0, -15, 30, 55, 47, 60, 50, 55, 55, 0, 0, 0, 0)),
    2550: (12, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    3105: (10, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 2, 2, 0, 0, 0, 2, 0, 0, 0)),
    3751: (0, 0, 4, 0, 0, 2, (0, 0, 0, -5, -5, 31, 29, 33, 0, 30, 7, 3, 0, 0, 0)),
    4091: (4, 0, 4, 0, 0, 2, (0, 0, 0, 20, 0, 0, 0, 0, 20, 0, 20, 0, 0, 0, 0)),
    4093: (7, 0, 4, 0, 0, 2, (0, 0, 0, 15, 0, 0, 0, 0, 15, 0, 15, 0, 0, 0, 0)),
    4131: (10, 0, 4, 0, 0, 2, (0, 0, 0, -3, -1, 12, 13, 14, 0, 0, 10, 2, 0, 0, 0)),
    4151: (3, 3, 4, 0, 0, 1, (0, 82, 0, 0, 0, 0, 0, 0, 0, 0, 0, 82, 0, 0, 0)),
    4153: (3, 3, 7, 1, 0, 2, (0, 0, 81, 0, 0, 0, 0, 0, 0, 0, 0, 79, 0, 0, 0)),
    4587: (3, 3, 4, 0, 0, 1, (8, 67, -2, 0, 0, 0, 1, 0, 0, 0, 0, 66, 0, 0, 0)),
    4675: (3, 1, 4, 0, 0, 2, (10, -1, 40, 15, 0, 2, 3, 1, 15, 0, 0, 50, -1, 0, 0)),
    5698: (3, 3, 4, 0, 0, 0, (40, 25, -4, 1, 0, 0, 0, 0, 1, 0, 0, 40, 0, 0, 0)),
    6568: (1, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 9, 9, 9, 9, 9, 9, 0, 0, 0, 0)),
    6570: (1, 0, 4, 0, 0, 2, (1, 1, 1, 1, 1, 11, 11, 11, 11, 11, 11, 4, 2, 0, 0)),
    6585: (2, 0, 4, 0, 0, 2, (10, 10, 10, 10, 10, 15, 15, 15, 15, 15, 15, 8, 5, 0, 0)),
    6737: (12, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 4, 0, 0, 0, 4, 0, 0, 0)),
    6889: (5, 0, 4, 0, 0, 2, (0, 0, 0, 15, 0, 0, 0, 0, 15, 0, 15, 0, 0, 0, 0)),
    6916: (4, 0, 4, 0, 0, 2, (0, 0, 0, 22, 0, 0, 0, 0, 22, 0, 20, 0, 0, 0, 0)),
    6924: (7, 0, 4, 0, 0, 2, (0, 0, 0, 17, 0, 0, 0, 0, 17, 0, 17, 0, 0, 0, 0)),
    7460: (9, 0, 4, 0, 0, 2, (8, 8, 8, 4, 8, 8, 8, 8, 4, 8, 4, 8, 0, 0, 0)),
    7462: (9, 0, 4, 0, 0, 2, (12, 12, 12, 6, 12, 12, 12, 12, 6, 12, 6, 12, 0, 0, 0)),
    8839: (4, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 45, 45, 45, 45, 45, 45, 0, 0, 0, 0)),
    8840: (7, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 30, 30, 30, 30, 30, 15, 0, 0, 0, 0)),
    8842: (9, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 6, 6, 6, 6, 6, 6, 0, 0, 0, 0)),
    8850: (5, 0, 4, 0, 0, 2, (20, 19, 18, -3, -2, 20, 19, 18, -3, -2, 8, 5, 0, 0, 0)),
    9185: (3, 2, 6, 0, 4, 4, (0, 0, 0, 0, 90, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    9243: (13, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 105)),
    10499: (1, 0, 4, 0, 0, 2, (0, 0, 0, 0, 4, 0, 1, 0, 4, 0, 0, 0, 0, 0, 0)),
    10551: (4, 0, 4, 0, 0, 2, (0, 0, 0, -30, 0, 66, 85, 62, -6, 67, 40, 4, 0, 0, 0)),
    10828: (0, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 31, 29, 34, 3, 30, 8, 3, 3, 0, 0)),
    11212: (13, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 60)),
    11235: (3, 2, 9, 1, 4, 4, (0, 0, 0, 0, 95, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
    11283: (5, 0, 4, 0, 0, 2, (0, 0, 0, -10, -5, 20, 25, 22, 10, 22, 17, 7, 0, 0, 0)),
    11664: (0, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 6, 6, 6, 6, 6, 6, 0, 0, 0, 0)),
    11694: (3, 3, 6, 1, 0, 1, (0, 132, 80, 0, 0, 0, 0, 0, 0, 0, 0, 132, 8, 0, 0)),
    11724: (4, 0, 4, 0, 0, 2, (0, 0, 0, -15, -10, 98, 93, 105, -6, 133, 52, 4, 1, 0, 0)),
    11726: (7, 0, 4, 0, 0, 2, (0, 0, 0, -21, -7, 71, 63, 66, -4, 93, 25, 2, 1, 0, 0)),
    11732: (10, 0, 4, 0, 0, 2, (0, 0, 0, -3, -1, 16, 17, 18, 0, 0, 15, 4, 0, 0, 0)),
    13734: (5, 0, 4, 0, 0, 2, (0, 0, 0, 0, 0, 39, 41, 50, 1, 45, 40, 0, 1, 0, 0)),
    13923: (3, 3, 5, 0, 0, 0, (106, 121, -2, 0, 0, 1, 4, 3, 0, 0, 0, 118, 0, 0, 0)),
    14484: (3, 3, 4, 1, 0, 1, (41, 57, -4, 0, 0, 13, 26, 7, 0, 0, 0, 56, 0, 0, 0)),
}

KITS = {
    0: ((75, 1, 99, 90, 1, 1, 52), ((4151, 1725, 6568, 544, 542, 1059, 3105), (5698,)), (), 0, (0.15, 0.15, 0, 0, 0)),  # pure
    1: ((75, 1, 99, 90, 99, 94, 52), ((4675, 2414, 1727, 1035, 1033, 1059, 3105), (4151, 1725, 6568), (5698, 1725, 6568), (9185, 1712)), (), 9243, (0.15, 0.15, 0, 0, 0)),  # tribrid
    2: ((75, 1, 99, 90, 99, 94, 52), ((4675, 2414, 1712, 1035, 1033, 1059, 3105), (4151, 1725, 6568), (11694, 1725, 6568), (9185, 2497)), (4153, 14484), 9243, (0.15, 0.15, 0.15, 0.15, 0)),  # nh
    16: ((75, 1, 99, 90, 99, 94, 52), ((4675, 2414, 1712, 1035, 1033, 1059, 3105), (4151, 1725, 6568), (11694, 1725, 6568), (11235, 2497)), (4153, 14484), 11212, (0.15, 0.15, 0.15, 0.15, 0)),  # nh_dbow
    3: ((99, 99, 99, 99, 99, 99, 99), ((4675, 6916, 6924, 6889, 10828, 6585, 6570, 7462, 11732, 6737), (4151, 11724, 11726, 11283), (11694, 11724, 11726), (9185, 2503, 2497, 11283)), (), 9243, (0.2, 0.23, 0.15, 0.15, 0.25)),  # main
    5: ((60, 45, 99, 90, 1, 94, 43), ((4587, 3751, 10551, 1079, 4131, 7460, 8850, 1725, 6568, 2550),), (5698,), 0, (0.15, 0.15, 0, 0, 0)),  # zerker_budget
    6: ((75, 45, 99, 95, 1, 94, 52), ((4151, 3751, 10551, 1079, 3105, 7462, 8850, 6585, 6570, 2550),), (11694, 4153), 0, (0.15, 0.15, 0, 0, 0)),  # zerker_mid
    7: ((75, 45, 99, 99, 70, 94, 55), ((13923, 3751, 10551, 1079, 3105, 7462, 13734, 6585, 6570, 6737), (9185,)), (14484, 4153), 9243, (0.15, 0.15, 0.15, 0, 0)),  # zerker_bis
    8: ((60, 40, 99, 85, 1, 94, 43), ((4587, 1163, 1127, 1079, 4131, 7460, 8850, 1725, 6568, 2550),), (5698,), 0, (0.15, 0.15, 0, 0, 0)),  # runepure_budget
    9: ((70, 40, 99, 90, 1, 94, 52), ((4151, 1163, 10551, 1079, 3105, 7462, 8850, 1712, 6568, 2550),), (4153, 5698), 0, (0.15, 0.15, 0, 0, 0)),  # runepure_mid
    10: ((75, 40, 99, 99, 70, 94, 55), ((13923, 1163, 10551, 1079, 3105, 7462, 13734, 6585, 6570, 6737), (9185,)), (14484, 4153), 9243, (0.15, 0.15, 0.15, 0, 0)),  # runepure_bis
    11: ((75, 70, 99, 99, 70, 94, 70), ((4151, 10828, 1127, 1079, 11732, 7462, 8850, 1712, 6568, 2550), (9185, 2503, 2497)), (4153,), 9243, (0.2, 0.23, 0.15, 0, 0.25)),  # med_budget
    12: ((75, 70, 99, 99, 70, 94, 70), ((4675, 4091, 4093, 10828, 6585, 6570, 7462, 11732, 8850), (4151, 1127, 1079), (9185, 2503, 2497)), (11694, 4153), 9243, (0.2, 0.23, 0.15, 0.15, 0.25)),  # med_mid
    13: ((75, 70, 99, 99, 70, 94, 70), ((4675, 6916, 6924, 6889, 10828, 6585, 6570, 7462, 11732, 6737), (13923, 11724, 11726, 8850), (9185, 2503, 2497, 8850)), (11694, 14484), 9243, (0.2, 0.23, 0.15, 0.15, 0.25)),  # med_bis
    14: ((50, 42, 50, 70, 70, 42, 22), ((9185, 11664, 8839, 8840, 8842, 1712, 10499, 3105, 1201), (1333, 1725)), (4153,), 9243, (0.1, 0.1, 0, 0, 0)),  # void
    15: ((40, 40, 90, 80, 40, 1, 31), ((1333, 1163, 1127, 1079, 1201, 1725, 1059), (853,)), (), 890, (0.1, 0.15, 0, 0, 0)),  # f2p
}

SPECIAL = {
    11694: (2, 50), 14484: (3, 50), 4153: (4, 50), 5698: (5, 25),
    1305: (7, 25), 11696: (8, 100), 11698: (9, 50), 1215: (10, 25),
    1434: (11, 25), 4587: (12, 55), 4151: (13, 50), 11235: (5, 55),
}
ICE = (1, 3, 5, 7)
BLOOD = (2, 4, 6, 8)
SPELL_HIT = (0, 30, 29, 26, 25, 22, 21, 16, 15, 8, 12, 16, 20, 0, 0, 0)



def chance(attack, defence):
    if attack <= 0:
        return 0.0
    if attack >= defence:
        return 1.0 - (defence + 2) / (2 * (attack + 1))
    return attack / (2 * (defence + 1))


def weapon_style(p):
    return 3 if p.weapon_melee else (2 if p.weapon_ranged else 1)


def overhead(p):
    return 3 if p.protect_melee else (2 if p.protect_missiles else (1 if p.protect_magic else 0))


class Gear:
    __slots__ = ("w", "style", "speed", "kind", "stance", "bonus", "shown", "void", "next")

    def __init__(self, equip):
        self.w = equip[3]
        _, self.style, speed, two_handed, self.stance, self.kind, weapon_bonus = ITEMS[self.w]
        self.speed = max(1, speed // 2)
        bonuses = [sum(ITEMS[i][6][k] for i in equip if i) for k in range(15)]
        visible_defence = sum(bonuses[5:10])
        if equip[5] == 11283:
            for j in (5, 6, 7, 9, 10):
                bonuses[j] += 50
        strength = weapon_bonus[11] if self.style == 3 else (weapon_bonus[13] if self.style == 1 else bonuses[14])
        accuracy = max(weapon_bonus[:3]) if self.style == 3 else weapon_bonus[self.kind]
        self.shown = (self.style, speed, accuracy, strength, visible_defence)
        self.void = equip[0] == 11664 and equip[4] == 8839 and equip[7] == 8840 and equip[9] == 8842
        self.bonus = bonuses
        self.next = {}

    def defence(self, levels, piety, mystic):
        level = int(levels[1] * (1.25 if piety else 1.0))
        if self.stance in (2, 6):
            level += 3
        elif self.stance == 3:
            level += 1
        magic = int(0.3 * level + 0.7 * int(levels[5] * (1.15 if mystic else 1.0)) + 8)
        return tuple((magic if j == 3 else level + 8) * (64 + self.bonus[5 + j]) for j in range(5))

    def attack(self, lv, boost):
        if self.style == 1:
            return (int(lv[5] * (1.0 + boost[3])) + 8) * (64 + self.bonus[3]), 30
        if self.style == 2:
            modifier = 1.2 if self.void else 1.0
            level = int((int(lv[4] * (1.0 + boost[2])) + 8 + (3 if self.stance == 4 else 0)) * modifier)
            return level * (64 + self.bonus[4]), int(0.5 + level * (64 + self.bonus[14]) / 640)
        level = int(lv[0] * (1.0 + boost[0])) + 8 + (3 if self.stance == 0 else (1 if self.stance == 3 else 0))
        strength = int(lv[2] * (1.0 + boost[1])) + 8 + (3 if self.stance == 1 else (1 if self.stance == 3 else 0))
        return level * (64 + self.bonus[self.kind]), int(0.5 + strength * (64 + self.bonus[11]) / 640)


class Kit:
    def __init__(self, number, data):
        self.number = number
        self.levels, sets, extras, ammo, self.boost = data
        self.specials = {}
        for gear in sets:
            for i in gear:
                if i in SPECIAL and ITEMS[i][1] == 3:
                    self.specials[SPECIAL[i][0]] = i
        for i in extras:
            self.specials[SPECIAL[i][0]] = i

        def style(s):
            return next(ITEMS[j][1] for j in s if ITEMS[j][0] == 3)

        melee = next(s for s in sets if style(s) == 3 and s[0] not in (11694, 14484, 4153, 5698))
        ranged = next((s for s in sets if style(s) == 2), ())
        magic = next((s for s in sets if style(s) == 1), ())
        self.has_mage, self.has_range = bool(magic), bool(ranged)
        self.dark = bool(ranged and ranged[0] == 11235)
        self.range_reach = 10.0 if self.dark else 7.0
        self.recoil = any(2550 in s for s in sets)
        self.modes = {1: magic, 2: ranged, 3: melee, 5: ranged if self.dark else ()}
        for mode, w in self.specials.items():
            self.modes[30 + mode] = tuple(w if ITEMS[i][0] == 3 else i for i in melee
                                         if not (ITEMS[w][3] and ITEMS[i][0] == 5))
        start = self.wear((0,) * 14, sets[0] + ((ammo,) if ammo else ()))
        states = {start: Gear(start)}
        todo = [start]
        self.first = states[start]
        self.shown = {}
        self.self_seen = {}
        for equip in todo:
            gear = states[equip]
            self.shown.setdefault(gear.shown, gear)
            self.self_seen.setdefault((gear.shown[0], *gear.bonus[5:10]), gear)
            for mode, new in self.modes.items():
                if not new:
                    continue
                changed = self.wear(equip, new)
                if changed not in states:
                    states[changed] = Gear(changed)
                    todo.append(changed)
                gear.next[mode] = states[changed]
        self.spec_list = tuple(sorted(self.specials))

    @staticmethod
    def wear(equip, pieces):
        changed = list(equip)
        for i in pieces:
            slot, _, _, two_handed, *_ = ITEMS[i]
            changed[slot] = i
            if slot == 3 and two_handed:
                changed[5] = 0
            if slot == 5 and changed[3] and ITEMS[changed[3]][3]:
                changed[3] = 0
        return tuple(changed)


BUILDS = {number: Kit(number, data) for number, data in KITS.items()}
KIT_BY_LEVELS = {data[0]: number for number, data in KITS.items()}


def kill_odds(hitpoints, p, max_hit, shape=1):
    if hitpoints <= 0:
        return 0.0
    if max_hit < hitpoints or max_hit <= 0:
        return 0.0
    if shape == 1:
        return p * (max_hit - hitpoints + 1) / (max_hit + 1)
    h = max_hit * 0.5
    single = (h - hitpoints + 1) / (h + 1) if h >= hitpoints else 0.0
    if hitpoints < h:
        both = 1.0 - 0.5 * (hitpoints / (h + 1)) ** 2
    else:
        both = 0.5 * ((max_hit - hitpoints + 1) / (h + 1)) ** 2
    return 2 * p * (1 - p) * single + p * p * both


def hit_values(gear, levels, boost, defence, mode=0):
    roll, top = gear.attack(levels, boost)
    d = defence[gear.kind]
    p = chance(roll, d)
    count = 1
    mean = p * top * 0.5
    if mode == 2:
        top = int(int(top * 1.1) * 1.25)
        p = chance(roll * 2, d)
        mean = p * top * 0.5
    elif mode == 3:
        mean = (p * 0.74 + (1 - p) * p * 0.61 + (1 - p) ** 2 * p * 0.48
                + (1 - p) ** 3 * p * 0.41) * 2 * top
        p = 1 - (1 - p) ** 3
        top *= 2
    elif mode in (5, 10):
        p = chance(roll * 1.15, d)
        top = 2 * int(top * 1.15)
        count = 2
        mean = p * top * 0.5
    elif mode in (12, 13):
        p = chance(roll * 1.25, d)
        mean = p * top * 0.5
    elif gear.style == 2:
        if gear.w == 11235:
            count = 2
            top *= 2
            if mode == 15:
                p = chance(roll * 1.15, d)
                top = int(top * 0.75) * 2
                mean = 16 + p * (top - 16) * 0.5
            else:
                mean = p * top * 0.5
        elif gear.w == 9185:
            mean = 0.95 * mean + 0.05 * int(1.15 * top) * 0.5
            p += (1.0 - p) * 0.05
    return mean, p, top, count



def two_hit_risk(hp, first, second):
    p, a = first
    q, b = second
    if hp <= 0:
        return 1.0
    if a <= 0:
        return q * max(0.0, 1.0 - hp / max(1.0, b))
    if b <= 0:
        return p * max(0.0, 1.0 - hp / max(1.0, a))
    low_a = max(0.0, hp - a)
    low_b = max(0.0, hp - b)
    low_ab = max(0.0, hp - a - b)
    both = max(0.0, 1.0 - (hp * hp - low_a * low_a - low_b * low_b + low_ab * low_ab) / (2.0 * a * b))
    return p * q * both + p * (1 - q) * max(0.0, 1.0 - hp / a) + (1 - p) * q * max(0.0, 1.0 - hp / b)


def claw_kill(hp, acc, top):
    if hp > top:
        return 0.0
    base = top * 0.5
    def uniform(lo, hi):
        if hp <= lo:
            return 1.0
        return max(0.0, (hi - hp + 1.0) / (hi - lo + 1.0))
    fail = 1.0 - acc
    return acc * (uniform(base, top - 1) + fail * uniform(0.75 * base, 0.875 * top)
                   + fail * fail * uniform(0.5 * base, 0.75 * top)
                   + fail * fail * fail * uniform(0.25 * base, 0.625 * top))

class Bot:
    """Track the opponent's attack timing, then script the best legal exchange."""

    def __init__(self):
        self.kit = None
        self.light_armour = False
        self.enemy_ate_at = -100
        self.enemy_combo_at = -100
        self.enemy_ate = 0
        self.enemy_combo = 0
        self.enemy_eat_hp = 44.0
        self.brews_in_row = 0
        self.last_prayer = 0
        self.old_own_prayer = 0
        self.opp_context = {}
        self.expert_weights = [2.0, 1.0, 0.9, 1.0, 0.7]
        self.expert_predictions = []
        self.last_range_band = 0
        self.last_weapon = 0
        self.opp_energy = 100
        self.in_flight = []
        self.swings = [0.0] * 4
        self.transition = {}
        self.prev_opp_hp = 100
        self.prev_dist = 4.0
        self.last_spell = -30
        self.enemy_spec_time = -100
        self.previous_forecast = [0.0, 30.0, 30.0, 40.0]
        self.previous_accuracies = [0.0, 0.6, 0.6, 0.6]

    def initialize(self, v):
        s, k = v.self, v.kit
        self.light_armour = bool(k.build_nh or k.build_tribrid or (s.defence_base < 0.02 and k.has_magic_set))
        levels = tuple(round(x * 99) for x in (s.attack_base, s.defence_base, s.strength_base, s.hitpoints_base,
                                               s.ranged_base, s.magic_base, s.prayer_base))
        if k.build_pure:
            number = 0
        elif k.build_tribrid:
            number = 1
        elif k.build_nh:
            number = 2
        elif k.build_main:
            number = 3
        else:
            number = KIT_BY_LEVELS.get(levels, -1)
            if levels == KITS[12][0]:
                number = 11 if not k.has_magic_set else (13 if k.has_claws else 12)
            if levels == KITS[2][0] and k.has_maul:
                number = 2
        if number == 2 and any(getattr(s, f"set_{i}_speed") > 1 for i in (1, 2, 3, 4)):
            number = 16
        self.kit = BUILDS.get(number, False) if not k.tier_down else False
        if self.kit:
            self.gear = self.kit.first
            self.enemy_gear = self.kit.first
        self.food = round(v.gear.food_heal * 30)
        self.enemy_food_start = round(s.food * 28)
        self.enemy_combo_start = round(s.combo_food * 28)
        self.combo = round(v.gear.combo_heal * 30)
        self.maxhp = round(s.max_hitpoints * 99)
        self.initial_food = round(s.food * 28)
        self.initial_combo = round(s.combo_food * 28)
        self.levels = levels

    @staticmethod
    def fallback(v):
        s, o, f, m = v.self, v.opponent, v.fight, v.mask
        pr = weapon_style(o)
        act = {"prayer": pr if m["prayer"][pr] else next((i for i in (3, 2, 1) if m["prayer"][i]), 0)}
        if s.hitpoints < 0.51 * s.max_hitpoints and m["food"][1]:
            act["food"] = 1
        if s.hitpoints < 0.31 * s.max_hitpoints and m["karambwan"][1]:
            act["karambwan"] = 1
        options = []
        if m["attack"][3] and m["melee"][1]:
            options.append((f.my_melee_hit_chance * f.my_melee_max_hit * (1.0 if f.in_melee_range else 0.3), 3, 1))
        if m["attack"][2] and v.gear.ammo:
            options.append((f.my_ranged_hit_chance * f.my_ranged_max_hit, 2, 0))
        if m["attack"][1] and (m["mage"][1] or m["mage"][2]):
            options.append((f.my_magic_hit_chance * 0.26, 1, 2 if m["mage"][2] and s.hitpoints < 0.87 * s.max_hitpoints else 1))
        if options:
            _, a, mode = max(options, key=lambda x: x[0] * (0.60 if x[1] == overhead(o) else 1.0))
            act["attack"] = a
            if a == 3:
                act["melee"] = mode
            if a == 1:
                act["mage"] = mode
        if m["potion"][2] and (s.prayer < 0.2 or s.magic_level + 0.05 < s.magic_base and m["attack"][1]):
            act["potion"] = 2
        elif m["potion"][1] and s.hitpoints < 0.75 * s.max_hitpoints:
            act["potion"] = 1
        elif m["potion"][6] and s.prayer < 0.26:
            act["potion"] = 6
        return act

    def step(self, v):
        if self.kit is None:
            self.initialize(v)
        if not self.kit:
            return self.fallback(v)
        s, o, f, g = v.self, v.opponent, v.fight, v.gear
        a, m, spells, pots, prayers, movement = (v.mask[x] for x in ("attack", "melee", "mage", "potion", "prayer", "move"))
        tick = v.tick
        k = self.kit
        own_levels = [round(x * 99) for x in (s.attack_level, s.defence_level_now, s.strength_level, s.hitpoints,
                                               s.ranged_level, s.magic_level, s.prayer)]
        other_levels = [round(x * 99) for x in (o.attack_now, o.defence_now, o.strength_now, o.hitpoints_now,
                                                 o.ranged_now, o.magic_now, o.prayer_now)]
        hp, enemy_hp, pp = own_levels[3], other_levels[3], own_levels[6]
        missing = self.maxhp - hp
        my_style, enemy_style = weapon_style(s), weapon_style(o)
        my_last_prayer, enemy_prayer = overhead(s), overhead(o)
        distance = o.distance * 10.0
        adjacent = bool(f.in_melee_range)
        under = bool(s.under_opponent)
        frozen = bool(s.frozen_ticks)
        enemy_frozen = round(o.frozen_ticks * 32)
        wait, enemy_wait = round(s.ticks_to_next_attack * 8), round(o.ticks_to_next_attack * 8)
        pending = round(f.pending_on_opponent * self.maxhp)
        first_hit = round(s.incoming_ticks * 8)
        food_open, combo_open = v.mask["food"][1], v.mask["karambwan"][1]
        own_stats = tuple(round(300 * x) for x in (g.defence_stab, g.defence_slash, g.defence_crush, g.defence_magic, g.defence_ranged))
        shown = (enemy_style, round(o.weapon_speed * 8), round(o.weapon_accuracy * 150),
                 round(o.weapon_strength * 150), round(o.worn_defence * 500))
        if self.gear.style != my_style or self.gear.bonus[5:10] != list(own_stats):
            self.gear = k.self_seen.get((my_style, *own_stats), self.gear)
        enemy_gear = k.shown.get(shown)
        if enemy_gear is not None:
            self.enemy_gear = enemy_gear
        elif self.enemy_gear.style != enemy_style:
            self.enemy_gear = self.enemy_gear.next.get(enemy_style, self.enemy_gear)
        enemy_gear = self.enemy_gear
        own_def = self.gear.defence(own_levels, bool(k.boost[4] and s.boosts_on), bool(s.mystic_might_on))
        enemy_def = enemy_gear.defence(other_levels, bool(k.boost[4] and other_levels[6] and enemy_style == 3),
                                       bool(k.boost[3] and other_levels[6] and enemy_style == 1))
        boost = k.boost
        enemy_boost = boost if other_levels[6] else (0, 0, 0, 0, 0)
        own_boost = boost if pp else (0, 0, 0, 0, 0)

        if self.light_armour:
            foe_ate = round(o.ate_total * 28)
            foe_combo = round(o.combo_total * 28)
            if foe_ate > self.enemy_ate:
                self.enemy_eat_hp = 0.7 * self.enemy_eat_hp + 0.3 * self.prev_opp_hp
                self.enemy_ate_at = tick - 1
            if foe_combo > self.enemy_combo:
                self.enemy_combo_at = tick - 1
            self.enemy_ate, self.enemy_combo = foe_ate, foe_combo
            self.prev_opp_hp = enemy_hp
            foe_can_feed = (foe_ate < self.enemy_food_start and tick >= self.enemy_ate_at + 3
                            and tick >= self.enemy_combo_at + 3)
            foe_can_combo = (foe_combo < self.enemy_combo_start and tick >= self.enemy_combo_at + 3)

        if tick and tick % 51 == 0:
            self.opp_energy = min(100, self.opp_energy + 10)
        self.in_flight = [hit for hit in self.in_flight if hit[0] >= tick]
        if o.attacked:
            swung = 3 if o.attack_melee else (2 if o.attack_ranged else 1)
            self.swings[swung] += 1.0
            counts = self.transition.setdefault((self.last_weapon, self.old_own_prayer), [0.0] * 4)
            context = self.opp_context.setdefault((self.last_range_band, self.old_own_prayer), [0.0] * 4)
            context[swung] += 1.0
            if self.expert_predictions:
                for j, predicted in enumerate(self.expert_predictions):
                    self.expert_weights[j] = max(0.07, self.expert_weights[j] * (0.20 + 0.80 * predicted[swung]) ** 0.33)
                largest = max(self.expert_weights)
                self.expert_weights = [0.025 + 0.975 * x / largest for x in self.expert_weights]
            counts[swung] += 1.0
            main_top = self.previous_forecast[swung]
            p = self.previous_accuracies[swung]
            delay = 1 if swung == 3 else (1 + ceil(self.prev_dist * 0.3) if swung == 2 else
                     2 + ceil(self.prev_dist * 0.5))
            if o.special:
                cost = round(o.weapon_spec_cost * 100)
                self.opp_energy = max(0, self.opp_energy - (cost or 50))
                self.enemy_spec_time = tick
                multiplier = 1.42 if enemy_gear.w == 11694 else (1.85 if enemy_gear.w != 4153 else 1.0)
                main_top *= multiplier
                p = min(0.98, p * (1.3 if enemy_gear.w == 11694 else 1.1))
            if self.last_prayer == swung and not (o.special and enemy_gear.w == 4587):
                main_top *= 0.60
            if delay > 1 or not o.special or enemy_gear.w != 4153:
                self.in_flight.append((tick + delay - 1, main_top, p))
                if swung == 2 and k.dark:
                    self.in_flight[-1] = (tick + delay - 1, main_top * 0.5, p)
                    self.in_flight.append((tick + delay, main_top * 0.5, p))

        enemy_viable = [False, k.has_mage and other_levels[5] >= 82 and distance <= 10.05,
                        k.has_range and distance <= k.range_reach + 0.1,
                        adjacent or (not enemy_frozen and distance <= 2.05)]
        if under:
            enemy_viable = [False] * 4
        enemy_damage = [0.0] * 4
        enemy_tops = [0.0] * 4
        enemy_hits = [0.0] * 4
        foe_options = [None] * 4
        recent = (0.0, f.recent_opp_hit_magic, f.recent_opp_hit_ranged, f.recent_opp_hit_melee)
        pr_weights = [0.0] * 4
        contextual = self.transition.get((enemy_style, my_last_prayer), (0.0,) * 4)
        seen_attacks = sum(self.swings)
        for style in (1, 2, 3):
            target_gear = enemy_gear.next.get(style)
            if target_gear is None:
                continue
            foe_options[style] = target_gear
            mean, p, top, _ = hit_values(target_gear, other_levels, enemy_boost, own_def)
            if style == 1:
                top = 30 if other_levels[5] >= 94 else (29 if other_levels[5] >= 92 else 26)
                mean = p * top * 0.5
            if enemy_style == style:
                chance_now = g.opp_weapon_hit_chance
                top_now = g.opp_weapon_max_hit * 99.0
                if top_now and style != 1:
                    scale = 2.0 if style == 2 and k.dark else 1.0
                    top = max(top, top_now * scale)
                    mean = 0.55 * mean + 0.45 * chance_now * top * 0.5
                    p = 0.55 * p + 0.45 * chance_now
            enemy_damage[style], enemy_hits[style], enemy_tops[style] = mean, p, top
            if enemy_viable[style]:
                history = recent[style] * 2.4 + self.swings[style] * 3.1 / (seen_attacks + 9)
                same_weapon = (1.25 if o.attacking_you else 0.72) if enemy_style == style else 0.0
                prior = (0.60 if style == 3 and adjacent else 0.33)
                pr_weights[style] = prior + history + same_weapon + 0.48 * min(8.0, contextual[style])
                if style == 3 and not adjacent:
                    pr_weights[style] *= 0.55
        if adjacent and self.opp_energy >= 25 and k.spec_list:
            for mode in k.spec_list:
                if mode == 13:
                    continue
                cost = SPECIAL[k.specials[mode]][1]
                if cost > self.opp_energy:
                    continue
                spec_gear = enemy_gear.next[30 + mode]
                spec_mean, _, spec_top, _ = hit_values(spec_gear, other_levels, enemy_boost, own_def, mode)
                active = enemy_gear.w == spec_gear.w
                likelihood = (0.48 if active else 0.13) + (0.18 if hp < spec_top * 0.75 else 0.0)
                enemy_damage[3] += likelihood * max(0.0, spec_mean - enemy_damage[3])
                if active or hp < spec_top * 0.75:
                    enemy_tops[3] = max(enemy_tops[3], spec_top * (1.0 if active else 0.85))
            if enemy_gear.w in SPECIAL and enemy_gear.w != k.modes[3][0]:
                pr_weights[3] += 1.8
        if k.dark and enemy_viable[2] and self.opp_energy >= 55:
            enemy_tops[2] *= 1.25
            enemy_damage[2] *= 1.12
        if not g.ammo and my_style == 2 and not enemy_viable[3] and not k.has_mage:
            pr_weights[2] *= 1.2

        if seen_attacks >= 0.5:
            distance_band = 0 if adjacent else (1 if distance < k.range_reach + 0.1 else 2)
            context = self.opp_context.get((distance_band, my_last_prayer), (0.0,) * 4)
            unprotected = next((j for j in (1, 2, 3) if enemy_viable[j] and j != my_last_prayer), 0)
            predictions = [[0.0] * 4 for _ in range(5)]
            for j in (1, 2, 3):
                if not enemy_viable[j]:
                    continue
                pr = 0.60 if j == my_last_prayer else 1.0
                predictions[0][j] = 12.0 if j == enemy_style else (1.0 + recent[j])
                predictions[1][j] = (0.6 + enemy_damage[j] * pr) ** 1.75
                predictions[2][j] = 8.0 if j == unprotected else 0.9
                predictions[3][j] = 0.5 + 2.5 * recent[j] + self.swings[j] * 3 / (seen_attacks + 4.0)
                predictions[4][j] = 0.35 + 0.9 * context[j] + 1.2 * contextual[j]
            for j, pred in enumerate(predictions):
                total = sum(pred)
                if total:
                    predictions[j] = [x / total for x in pred]
            self.expert_predictions = predictions
            total_w = sum(self.expert_weights)
            old_total = sum(pr_weights)
            if old_total and total_w:
                for j in (1, 2, 3):
                    pr_weights[j] = 0.37 * pr_weights[j] + 0.63 * old_total * sum(
                        w * pred[j] for w, pred in zip(self.expert_weights, predictions)
                    ) / total_w
            if adjacent and enemy_gear.w in (11694, 14484, 4153, 5698) and self.opp_energy >= 25:
                pr_weights[3] += 1.7 + (1.8 if hp <= 54 else 0.0)
        # Use the best-supported protection against the opponent's next swing.
        scores = [pr_weights[j] * (enemy_damage[j] + (0.13 if hp < 52 else 0.015) * enemy_tops[j])
                  for j in range(4)]
        prayer = max((j for j in (3, 2, 1) if prayers[j]), key=lambda j: scores[j], default=0)
        if not any(scores) and my_last_prayer and prayers[my_last_prayer]:
            prayer = my_last_prayer
        act = {"prayer": int(prayer)}

        weight = sum(pr_weights)
        q = [x / weight for x in pr_weights] if weight else pr_weights
        mitigation = [1.0, 1.0, 1.0, 1.0]
        if prayer:
            mitigation[prayer] = 0.60
        incoming_mean = incoming_high = 0.0
        if first_hit:
            for lands, top, p in self.in_flight:
                if lands <= tick + 3:
                    incoming_mean += top * p * 0.5
                    if lands <= tick + 1:
                        incoming_high += top * min(0.86, 0.35 + p * 0.45)
            if not incoming_high and first_hit == 1:
                j = 3 if s.incoming_melee else (2 if s.incoming_ranged else 1)
                incoming_high = enemy_tops[j] * (0.42 if self.last_prayer == j else 0.64)
        # Pending hits keep the protection and accuracy they had when launched.
        future_mean = sum(q[i] * enemy_damage[i] * mitigation[i] for i in (1, 2, 3))
        future_high = max((enemy_tops[i] * mitigation[i] * (0.54 + 0.3 * q[i])
                           for i in (1, 2, 3) if q[i] > 0.12), default=0.0)
        if self.light_armour:
            need = max(36.0, 8 + max(future_high, incoming_high) + 0.48 * min(future_high, incoming_high),
                       9 + 1.45 * future_mean + 0.83 * incoming_mean)
            if enemy_wait >= 2 and not first_hit:
                need -= 6
            if self.enemy_spec_time >= tick - 2 and first_hit:
                need += 4
        else:
            need = max(18.0, 9 + max(future_high, incoming_high) + 0.45 * min(future_high, incoming_high),
                       10 + 1.6 * future_mean + 0.78 * incoming_mean)
            if k.number == 15:
                need = min(32, need + 1.0)
            elif k.number == 14:
                need = max(26, need)
            else:
                need = max(34.0 if k.has_mage else 30.0, need)
            if enemy_wait >= 2 and not first_hit:
                need -= 5
        if self.food and k.number != 15 and s.food and enemy_hp - pending <= 12 and hp > incoming_high + 5:
            need -= 5
        need = min(self.maxhp - 17, need)

        # Drinking can preserve an attack cycle when eating would delay it.
        pot = 0
        brew_heal = int(self.maxhp * 0.15) + 2
        can_brew = bool(pots[1])
        dangerous = hp <= need
        prebrew = tick <= 5 and self.levels[1] >= 39 and own_levels[1] <= self.levels[1]
        if self.light_armour:
            brewing_further = self.brews_in_row < 2 or hp < need + 14 or missing >= brew_heal * 2
            use_brew = can_brew and (prebrew or (missing >= brew_heal + 1 and brewing_further and
                                (wait > 0 or hp < need + 9 or not s.food or not adjacent)))
        else:
            use_brew = can_brew and (prebrew or (missing >= brew_heal - 1 and
                                (wait > 0 or hp < need + 6 or not s.food or not adjacent)))
        if use_brew:
            pot = 1
        should_feed = hp <= need + (4 if wait and first_hit else 0)
        if should_feed and missing >= self.food - 1 and food_open:
            if pot != 1 or hp + brew_heal <= need + 2 or hp <= incoming_high + 1:
                act["food"] = 1
        if combo_open and ((not s.food and should_feed and missing >= self.combo - 1) or
                           (dangerous and hp + (brew_heal if pot else 0) + self.food * act.get("food", 0) < need - 5)):
            if missing >= (self.combo + self.food * act.get("food", 0) - 3) or hp < incoming_high + 2:
                act["karambwan"] = 1
        eaten = int(act.get("food", 0)) + int(act.get("karambwan", 0))
        if not pot:
            supp = self.levels[6]
            restore_gain = 8 + supp // 4
            lost_magic = self.levels[5] - own_levels[5] if k.has_mage else 0
            lost_melee = max(self.levels[0] - own_levels[0], self.levels[2] - own_levels[2])
            lost_ranged = self.levels[4] - own_levels[4] if k.has_range else 0
            if self.light_armour:
                many_restores = s.potion_6_doses * 2.0 >= s.potion_5_doses + 0.20
                drained_offence = (max(lost_magic, lost_ranged) if not adjacent else max(lost_melee, lost_magic))
                restore_stats = (drained_offence >= 5 and (self.brews_in_row >= 2 or many_restores
                                 or pp <= supp - restore_gain + 6 or (tick <= 8 and not k.has_mage and adjacent)))
                if (self.brews_in_row >= 1 and k.has_mage and not enemy_frozen and not f.opp_freeze_immunity
                        and own_levels[5] < 94 and many_restores and hp > need):
                    restore_stats = True
                should_restore = pp <= max(11, supp * 0.23) or restore_stats
                if pots[6] and pp <= max(16, supp - 7 - supp // 4 - 3):
                    pot = 6
                elif pots[2] and should_restore and (wait or pp <= 11 or k.has_mage or tick < 8):
                    pot = 2
            else:
                should_restore = (pp <= max(10, supp * 0.28) or
                                  (max(lost_magic, lost_melee, lost_ranged) > 3 and
                                   (not can_brew or missing < brew_heal + 4 or not dangerous)
                                   and (s.potion_6_doses > 0.125 or s.potion_5_doses < 0.375 or tick <= 12)))
                if pots[6] and pp <= max(15, supp - 7 - supp // 4 - 3):
                    pot = 6
                elif pots[2] and should_restore and (wait or pp <= 10 or k.has_mage or tick < 7):
                    pot = 2
            if not pot and pots[4] and own_levels[2] <= self.levels[2] + 5 and (adjacent or not k.has_mage or distance > k.range_reach):
                pot = 4
            elif not pot and pots[3] and own_levels[0] <= self.levels[0] + 4 and (adjacent or not k.has_mage or distance > k.range_reach):
                pot = 3
            elif not pot and pots[5] and own_levels[4] <= self.levels[4] + 3 and k.has_range:
                pot = 5
            if wait == 0 and not eaten and pp > 10 and s.attacking_opponent and tick >= 8:
                if (pot in (3, 4) and my_style == 3) or (pot == 5 and my_style == 2) or (pot == 6 and pp > 14):
                    pot = 0
        if pot:
            act["potion"] = pot
            if pot == 1:
                self.brews_in_row += 1
                for j in (0, 2, 4, 5):
                    own_levels[j] = max(0, own_levels[j] - self.levels[j] // 10)
            elif pot == 2:
                self.brews_in_row = 0
                for j in (0, 1, 2, 4, 5):
                    own_levels[j] = max(own_levels[j], min(self.levels[j], own_levels[j] + 8 + self.levels[j] // 4))
            elif pot in (3, 4, 5):
                j = (0, 2, 4)[pot - 3]
                base = self.levels[j]
                gain = (4 + base // 10) if pot == 5 else (5 + int(0.15 * base))
                own_levels[j] = min(base + gain, own_levels[j] + gain)
        if v.mask["venge"][1]:
            act["venge"] = 1

        # Compare available attacks by accuracy, effective speed, and knockout chance.
        opt, value, spec, spell = 0, -0.01, 0, 0
        attack_value = [0.0] * 4
        spell_options = [j for j in (1, 2, 3, 4, 5, 6, 7, 8, 12, 11, 10, 9)
                         if spells[j] and (j > 8 or own_levels[5] >= (0, 94, 92, 82, 80, 70, 68, 58, 56)[j])]
        freeze_ok = not enemy_frozen and not f.opp_freeze_immunity
        gap = 0 if adjacent else (1 if distance < 2.5 else min(6.0, (abs(o.dx) + abs(o.dy)) * 8.0))
        if under:
            gap = 2
        until_lands = (0, 2 + ceil(distance * 0.5), 1 + ceil(distance * 0.3), 1)
        land_at = round(f.ticks_to_my_hit * 8) - 1
        combo_window = 0 < pending and land_at >= 1 and enemy_hp < 72

        remaining = max(1, enemy_hp - pending)
        target_hp = remaining
        if self.light_armour and enemy_hp <= self.enemy_eat_hp + 4 and (foe_can_feed or foe_can_combo):
            target_hp += int((self.food if foe_can_feed else self.combo) * (0.58 if foe_ate + foe_combo else 0.24))
        protect_discount = [1.0] * 4
        if other_levels[6] > 0:
            for style in (1, 2, 3):
                correct = 0.10
                if enemy_prayer == style:
                    correct += 0.69 if my_style != style else 0.86
                elif style == my_style:
                    correct += 0.08
                    if f.opp_pray_correct >= 0.63 and f.opp_pray_confidence > 0.15:
                        correct += 0.24
                elif f.opp_pray_correct >= 0.50 and enemy_wait == 0:
                    correct += 0.11
                protect_discount[style] = 1.0 - 0.4 * min(1.0, correct)
        for style in (3, 2, 1):
            if not a[style] or (style == 2 and not g.ammo) or (style == 3 and not m[1]) or (style == 1 and not spell_options):
                continue
            gear = self.gear.next.get(style)
            if gear is None:
                continue
            mean, p, top, count = hit_values(gear, own_levels, own_boost, enemy_def)
            candidate_spell = 0
            if style == 1:
                def spell_value(j):
                    extra = 0.0
                    if j in ICE and freeze_ok:
                        extra = 4.0 if distance >= 1.5 else 1.0
                        if distance >= 1.5 and (not o.attacking_you or enemy_style == 3):
                            extra += 6.0 if enemy_style == 3 else 3.5
                    if j in BLOOD and missing > 5:
                        extra += 0.22 * SPELL_HIT[j] * protect_discount[1] * 0.5 - 0.32
                    return SPELL_HIT[j] * protect_discount[1] * 0.5 + extra
                candidate_spell = max(spell_options, key=spell_value)
                top = SPELL_HIT[candidate_spell]
                mean = p * spell_value(candidate_spell) / protect_discount[1]
            disc = protect_discount[style]
            speed = 2.75 if style == 1 else gear.speed
            if style == 3 and not adjacent:
                if frozen and not under:
                    continue
                speed += 1.5 * gap
            if style == 2 and distance > k.range_reach + 0.05:
                if frozen:
                    continue
                speed += max(2.0, distance - k.range_reach + 2.5)
            pace = 2.0 / speed
            immediate = kill_odds(target_hp, p, int(top * disc), count)
            if combo_window:
                if abs(until_lands[style] - land_at) <= 1:
                    immediate *= 1.12
                else:
                    immediate *= 0.69
            elif until_lands[style] > 3:
                immediate *= 0.72
            score = mean * disc * pace + immediate * (10.0 if hp >= need else 16.0)
            if style != 3 and adjacent and gear.bonus[6] < self.gear.bonus[6] - 40 and q[3] > 0.15:
                score -= 0.55 * q[3] * future_mean
            if style == 1 and not adjacent and k.has_range and gear.bonus[9] < self.gear.bonus[9] - 30:
                score -= 0.22 * q[2] * future_mean
            if style == 3 and enemy_frozen and not adjacent and not k.has_mage and not k.has_range:
                score += 0.75
            if style == 3 and k.number == 15 and adjacent:
                score += 1.0
            attack_value[style] = score
            if score > value:
                opt, value, spell = style, score, candidate_spell

        if not eaten and adjacent and wait <= 1:
            for mode in k.spec_list:
                if not m[mode] or (mode == 4 and not s.attacking_opponent):
                    continue
                if mode == 13 and (k.number != 11 or s.special_energy < 0.99 or tick < 48):
                    continue
                if mode == 4 and wait == 0 and target_hp > 27 and attack_value[3] > 1:
                    continue
                gear = self.gear.next[30 + mode]
                mean, p, top, count = hit_values(gear, own_levels, own_boost, enemy_def, mode)
                disc = 1.0 if mode == 12 else protect_discount[3]
                kill = kill_odds(target_hp, p, int(top * disc), count)
                if mode == 3:
                    acc, _ = gear.attack(own_levels, own_boost)
                    kill = claw_kill(target_hp / disc, chance(acc, enemy_def[gear.kind]), top)
                if combo_window and land_at <= 2:
                    kill *= 1.17
                if self.light_armour:
                    spec_charge = 3.8 if s.special_energy < 0.99 else 1.45
                else:
                    spec_charge = 3.5 if s.special_energy < 0.99 else 1.6
                score = mean * disc * 2 / max(2, gear.speed) + (14.0 if hp > need else 23.0) * kill
                if mode == 4:
                    score += max(0.0, value) * (0.90 if wait else 0.44) + 1.0
                if mode == 5 and tick < 22:
                    score += 2.0 if self.light_armour else 1.3
                if self.light_armour and mode in (2, 3) and pending > 8 and remaining < 55:
                    score += 2.3
                if mode == 12:
                    score += 1.3 if enemy_prayer == 3 else 0.75
                if mode == 4 and pending >= 6 and land_at <= 2:
                    score += 1.35
                if mode == 3 and enemy_hp > 60:
                    spec_charge += 1.3
                if mode == 2 and wait == 0 and gear.w != self.gear.w:
                    score *= 0.87
                if s.special_bar_on and gear.w == self.gear.w:
                    score += 3.0
                if mode in (2, 3, 5) and kill > 0.36:
                    spec_charge -= 1.4
                if act.get("prayer") == 3 and enemy_wait >= 2 and hp > self.maxhp * 0.6:
                    spec_charge -= 0.55
                if score > value + spec_charge and (wait == 0 or mode == 4 or wait == 1):
                    opt, value, spec, spell = 3, score, mode, 0
        if a[5] and g.ammo and k.dark and not eaten and wait <= 1 and distance <= k.range_reach:
            gear = self.gear.next[5]
            mean, p, top, count = hit_values(gear, own_levels, own_boost, enemy_def, 15)
            disc = protect_discount[2]
            score = mean * disc * 2.0 / gear.speed + kill_odds(target_hp, p, int(top * disc), count) * (16 if self.light_armour else 15)
            if score > value + (3 if remaining > 46 else 1.3):
                opt, value, spec, spell = 5, score, 0, 0

        choose = wait == 0 or (wait <= 1 and (spec or opt == 5))
        if self.light_armour:
            if (opt == 2 and not spell_options and not adjacent and k.has_mage and not pot == 1
                    and wait == 0 and tick - self.last_spell == 2 and own_levels[5] >= 80
                    and distance <= 10.0 and not eaten):
                mage_gear = self.gear.next[1]
                mage_roll, _ = mage_gear.attack(own_levels, own_boost)
                mage_value = chance(mage_roll, enemy_def[3]) * protect_discount[1] * (17 if missing >= 11 else 14)
                if not enemy_frozen and not f.opp_freeze_immunity and ((not enemy_viable[2]) or distance > 3.0):
                    mage_value += 2.0
                if mage_value * 0.35 > value and remaining > 14:
                    choose = False
                    opt = 0

        if eaten and wait > 0:
            choose = False
        if (pot or eaten) and wait and not frozen and opt == 3 and not adjacent and not f.moving:
            choose = True
        move, farcast = 0, 0
        if wait > 0 and not frozen and not spec:
            if movement[2] and enemy_frozen > 5 and distance <= 1.45 and (eaten or (pot == 1 and hp < need + 11)):
                move = 2
            elif under and movement[1] and not eaten:
                move = 1
            elif movement[3] and k.has_mage and enemy_frozen > 5 and adjacent and not under:
                melee_power = attack_value[3]
                ranged_power = max(attack_value[1], attack_value[2])
                if not k.has_range or hp < need + 6 or (ranged_power > melee_power * 0.80 and q[3] > 0.62):
                    for far in (1, 2, 3):
                        if v.mask["farcast"][far]:
                            move, farcast = 3, far
                            break
            elif movement[1] and not adjacent and not k.has_mage and (not k.has_range or opt == 3) and not f.moving:
                move = 1
        if move:
            act["move"] = move
            if farcast:
                act["farcast"] = farcast
            choose = False
        if not choose and not eaten and not s.special_bar_on and (enemy_wait <= 1 or eaten or pot):
            best_defence = 0.0
            defensive = 0
            for style in (3, 2):
                if not a[style] or (style == 2 and not g.ammo) or (style == 3 and not m[1]):
                    continue
                gear = self.gear.next.get(style)
                if gear is None or gear is self.gear:
                    continue
                defence = gear.defence(own_levels, bool(style == 3 and k.boost[4] and pp), False)
                improvement = 0.0
                for j in (1, 2, 3):
                    if q[j] < 0.08:
                        continue
                    foe = foe_options[j]
                    typ = foe.kind
                    delta = (defence[typ] - own_def[typ]) / (max(own_def[typ], defence[typ]) + 1)
                    improvement += delta * q[j] * enemy_damage[j] * mitigation[j]
                if improvement > best_defence + 0.2:
                    best_defence, defensive = improvement, style
            if defensive and best_defence >= (1.2 if wait <= 1 else 0.85):
                opt, choose, spec, spell = defensive, True, 0, 0

        if choose and opt and not move:
            act["attack"] = opt
            if opt == 3:
                act["melee"] = spec or 1
            elif opt == 1:
                act["mage"] = spell
                self.last_spell = tick
        smite_floor = 2 if self.light_armour else 4
        if choose and opt and prayers[4] and other_levels[6] > smite_floor and pp > 6 and not eaten:
            threat_now = any(enemy_viable) and (enemy_wait == 0 or adjacent and self.opp_energy >= 50 and k.specials.get(4))
            if not threat_now and (opt != 3 or adjacent) and distance <= 9.9:
                act["prayer"] = 4
            elif self.light_armour and enemy_wait == 0 and own_levels[6] > 12 and o.smite_on:
                gain = attack_value[2 if opt == 5 else opt] * 0.25
                damage_cost = q[prayer] * enemy_damage[prayer] * 0.4
                if (gain >= 3.0 and damage_cost <= 2.3 and hp >= need + 20
                        and (o.prayer_now * 99 < 18 or other_levels[6] < own_levels[6] - 12)):
                    act["prayer"] = 4
        self.old_own_prayer = my_last_prayer
        self.last_range_band = 0 if adjacent else (1 if distance < k.range_reach + 0.1 else 2)
        self.last_weapon = enemy_style
        self.last_prayer = act["prayer"] if act["prayer"] else my_last_prayer
        self.prev_dist = distance
        self.previous_forecast = enemy_tops
        self.previous_accuracies = enemy_hits
        return act


