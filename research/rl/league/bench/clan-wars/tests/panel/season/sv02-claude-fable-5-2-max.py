"""Clan Wars bot: one Bot a seat; the clan musters in a spread grid (two tiles apart at least, so a barrage's 3x3 takes
one of us), calls one target (the caller's pick is shared by its tile, level and hitpoints, which every seat sees alike
on a tick), barrages the enemy's clumps, prays against what is hitting each seat, and eats early under a pile."""

DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # walk 1-8
CLANS = {}
G, SL, NF, NA = 12, 18, 20, 19
# formation: 7 columns by 3 rows, four tiles apart (a seat ends within a tile of its slot)
COLS7 = (0, -1, 1, -2, 2, -3, 3)
FRONT = 9      # the front row's distance from the middle, on our side
T_ADVANCE = 45  # with no enemy seen by then, the formation walks on
KN = {"front": 9, "space": 4, "rowgap": 4, "t_adv": 45, "eat": 0.62, "pile": 22, "kar": 0.45, "brew": 0.5, "hp_w": 60.0, "dist_w": 2.5,
      "stick": 22.0, "aoe": 0.9, "melee_far": 0.5, "melee_mid": 0.75, "melee_w": 1.0, "retreat": 0.0, "rush": 0, "far": 11, "spec_hp": 0.3,
      "frz_w": 4.0, "spread_n": 0, "spread_cd": 4, "main_w": 0.0, "mel_w": 0.0, "unfrz": 1.15, "prot": 0.6, "retreat_n": 2}


def sgn(v):
    return (v > 0) - (v < 0)


def walk_to(x, y, tx, ty):
    """The walk option (1-8) that steps toward (tx, ty), 0 when within a tile on both axes."""
    dx, dy = tx - x, ty - y
    sx = sgn(dx) if abs(dx) >= 2 else 0
    sy = sgn(dy) if abs(dy) >= 2 else 0
    if sx == 0 and sy == 0:
        return 0
    for i, d in enumerate(DIRS):
        if d[0] == 2 * sx and d[1] == 2 * sy:
            return i + 1
    return 0


class Bot:
    made = 0

    def __init__(self):
        self.clan = CLANS.setdefault(Bot.made // 20, {"tick": -1, "call": None, "prev": None, "seen": -100, "pos": {}, "side": 0})
        self.seat = Bot.made % 20
        Bot.made += 1
        self.start = None
        self.last_side = -100
        self.dps = {1: 4.0, 2: 5.0, 3: 6.0}  # the last expected damage a tick read for each style

    # ---- the call ----
    def make_call(self, F, foes, x, y, A, t):
        cl = self.clan
        # the clan's centroid as this seat sees it
        cx, cy, n = float(x), float(y), 1
        for k in range(NA):
            if A[k, 0] > 0.5:
                cx += x + A[k, 2] * 32
                cy += y + A[k, 3] * 32
                n += 1
        cx /= n
        cy /= n
        prev = cl["prev"]
        best, bs = None, 1e9
        cand = None
        if prev is not None and prev[4] >= t - 2:
            # the last call, followed: same level, within a run's step, the nearest hitpoints
            bd = 1e9
            for k in foes:
                ax, ay = x + round(F[k, 2] * 32), y + round(F[k, 3] * 32)
                if abs(F[k, 16] - prev[2]) < 1e-4 and max(abs(ax - prev[0]), abs(ay - prev[1])) <= 2:
                    d = abs(F[k, 5] - prev[3]) + 0.01 * max(abs(ax - prev[0]), abs(ay - prev[1]))
                    if d < bd:
                        bd, cand = d, k
        for k in foes:
            ax, ay = x + F[k, 2] * 32, y + F[k, 3] * 32
            d = max(abs(ax - cx), abs(ay - cy))
            s = F[k, 5] * KN['hp_w'] + d * KN['dist_w'] - F[k, 15] * KN['frz_w'] + (KN['main_w'] if F[k, 16] > 0.95 else 0.0) + KN['mel_w'] * F[k, 9]
            if k == cand:
                s -= KN['stick']
            if s < bs:
                bs, best = s, k
        k = best
        cl["call"] = (x + round(F[k, 2] * 32), y + round(F[k, 3] * 32), float(F[k, 16]), float(F[k, 5]), t)

    def step(self, view):
        try:
            return self.step2(view)
        except Exception:
            return {}

    def step2(self, view):
        c = view.clanwars
        a = c.array
        if a[0] < 0.5 or a[1] > 0.5:
            return {}
        s, mask = view.self, view.mask
        cl = self.clan
        t = view.tick
        x, y = int(round(a[7] * 32)), int(round(a[8] * 32))
        if cl["tick"] != t:
            cl["tick"] = t
            if cl["call"] is not None:
                cl["prev"] = cl["call"]
            cl["call"] = None
        if self.start is None and max(abs(x), abs(y)) <= 30:
            self.start = (x, y)
            if cl["side"] == 0:
                cl["side"] = -1 if y < 0 else 1
        side = cl["side"] or (-1 if y < 0 else 1)
        F = a[G:G + SL * NF].reshape(NF, SL)
        A = a[G + SL * NF:G + SL * (NF + NA)].reshape(NA, SL)
        foes = [k for k in range(NF) if F[k, 0] > 0.5 and F[k, 14] < 0.5]
        act = {}
        hp, mhp = s.hitpoints * 99, s.max_hitpoints * 99
        attackers = int(round(a[9] * 7))

        # ---- food ----
        mf, mk, mp = mask["food"], mask["karambwan"], mask["potion"]
        if mf[1] and (hp < KN['eat'] * mhp or (attackers >= 2 and hp <= mhp - KN['pile'])):
            act["food"] = 1
        if mk[1] and hp < KN['kar'] * mhp:
            act["karambwan"] = 1
        if mp[1] and hp < KN['brew'] * mhp and "food" not in act:
            act["potion"] = 1
        elif s.prayer * 99 < 12 and (mp[2] or mp[6]):
            act["potion"] = 2 if mp[2] else 6

        # ---- prayer: against what is on this seat, else what is nearest ----
        cm = cr = cg = 0.0
        for k in foes:
            if F[k, 12] > 0.5:
                w = 3.0
            else:
                d = F[k, 4] * 32
                w = 0.3 if d <= 10 else 0.05
            cm += w * F[k, 9]
            cr += w * F[k, 10]
            cg += w * F[k, 11]
        if foes:
            mpz = mask["prayer"]
            order = sorted(((cm, 3), (cr, 2), (cg, 1)), reverse=True)
            for _, p in order:
                if mpz[p]:
                    act["prayer"] = p
                    break

        if foes:
            cl["seen"] = t
            if cl["call"] is None:
                self.make_call(F, foes, x, y, A, t)
        call = cl["call"]

        # ---- nothing in view: the formation, or a walk at the call ----
        if not foes:
            if call is None and cl["prev"] is not None and cl["prev"][4] >= t - 3:
                call = cl["prev"]
            if call is not None:
                w = walk_to(x, y, call[0], call[1])
            else:
                if "potion" not in act:
                    for p in (3, 4, 5):
                        if mp[p]:
                            act["potion"] = p
                            break
                front = KN['front']
                if t > KN['t_adv'] and cl["seen"] < t - 12:
                    front = max(-20, KN['front'] - 2 * (t - KN['t_adv']))
                col, row = COLS7[self.seat % 7], self.seat // 7
                tx, ty = col * KN['space'], side * (front + KN['rowgap'] * row)
                if KN['rush']:
                    tx, ty = 0, -side * min(20, max(0, 2 * (t - 10)))
                tx = max(-25, min(29, tx))
                ty = max(-26, min(27, ty))
                w = walk_to(x, y, tx, ty)
            if w and mask["walk"][w]:
                act["walk"] = w
            return act

        # ---- the target: the call if this seat sees it, else its own nearest weakest ----
        tk = None
        if call is not None:
            for k in foes:
                if abs(F[k, 16] - call[2]) < 1e-4 and abs(F[k, 5] - call[3]) < 1e-4 and x + round(F[k, 2] * 32) == call[0] and y + round(F[k, 3] * 32) == call[1]:
                    tk = k
                    break
        if tk is None:
            tk = min(foes, key=lambda k: F[k, 5] * 40 + F[k, 4] * 32 * 3 + (KN['main_w'] * 0.5 if F[k, 16] > 0.95 else 0.0))
        kit = view.kit
        has = {1: kit.has_magic_set > 0.5 and (kit.has_ice_barrage > 0.5 or kit.has_blood_barrage > 0.5), 2: kit.has_ranged_set > 0.5, 3: kit.has_melee_set > 0.5}
        # the fight entry's numbers are the focus's: kept while the focus is the target
        f = view.fight
        if F[tk, 1] > 0.5 and a[10] > 0.5:
            sp = (max(s.set_1_speed * 8, 1.0), max(s.set_4_speed * 8, 1.0), max(s.set_2_speed * 8, 1.0))
            self.dps[1] = f.my_magic_hit_chance * f.my_magic_max_hit * 99 / 2 / 2.5
            self.dps[2] = f.my_ranged_hit_chance * f.my_ranged_max_hit * 99 / 2 / sp[1]
            self.dps[3] = f.my_melee_hit_chance * f.my_melee_max_hit * 99 / 2 / sp[2]
        dist = F[tk, 4] * 32
        # a clump about the target: the enemy within a tile of it that has the most enemies within a tile
        mk_t, near_n = tk, 0
        if has[1]:
            pos = [(F[k, 2] * 32, F[k, 3] * 32) for k in foes]
            tx0, ty0 = F[tk, 2] * 32, F[tk, 3] * 32
            for i, k in enumerate(foes):
                if max(abs(pos[i][0] - tx0), abs(pos[i][1] - ty0)) <= 1.01:
                    n = sum(1 for q in pos if max(abs(q[0] - pos[i][0]), abs(q[1] - pos[i][1])) <= 1.01) - 1
                    if n > near_n or (n == near_n and k == tk):
                        near_n, mk_t = n, k
        frozen_me = s.frozen_ticks > 0
        best, bv = 0, -1.0
        for st in (3, 2, 1):
            if not has[st]:
                continue
            v = max(self.dps[st], 0.05)
            prot = F[tk, 6] if st == 3 else F[tk, 7] if st == 2 else F[tk, 8]
            if prot > 0.5:
                v *= KN['prot']
            if st == 1:
                v *= 1.0 + KN['aoe'] * min(near_n, 8)
                if F[tk, 15] < 0.5:
                    v *= KN['unfrz']
            if st == 3:
                v *= KN['melee_w']
                if dist > 1.5:
                    if frozen_me:
                        continue
                    v *= KN['melee_mid'] if dist <= 4 else KN['melee_far']
            if v > bv:
                bv, best = v, st
        tgt = mk_t if best == 1 else tk
        if F[tgt, 1] < 0.5:
            act["target"] = tgt + 1
        dist = F[tgt, 4] * 32
        if dist > KN['far'] and not frozen_me:
            act["walk"] = 9
            return act
        # ---- stacked beside clanmates while shooting: a sidestep, so a barrage's 3x3 takes fewer of us ----
        if KN['spread_n'] > 0 and best != 3 and best and not frozen_me and t - self.last_side >= KN['spread_cd'] and (t + self.seat) % 2 == 0:
            allies = [(A[k, 2] * 32, A[k, 3] * 32) for k in range(NA) if A[k, 0] > 0.5 and A[k, 4] * 32 <= 5.01]
            if sum(1 for q in allies if max(abs(q[0]), abs(q[1])) <= 1.01) >= KN['spread_n']:
                tx0, ty0 = F[tgt, 2] * 32, F[tgt, 3] * 32
                bw, bsc = 0, 1.5
                for j in range(8):
                    i = (j + self.seat) % 8
                    d = DIRS[i]
                    if not (-26 <= x + d[0] <= 30 and -27 <= y + d[1] <= 28):
                        continue
                    dt = max(abs(tx0 - d[0]), abs(ty0 - d[1]))
                    if dt > KN['far'] or dt < 3:
                        continue
                    m = min(max(abs(q[0] - d[0]), abs(q[1] - d[1])) for q in allies)
                    if m > bsc:
                        bsc, bw = m, i + 1
                if bw and mask["walk"][bw]:
                    act["walk"] = bw
                    self.last_side = t
                    return act
        if best:
            act["attack"] = best
            if best == 3:
                mm = mask["melee"]
                m = 1
                if F[tk, 6] < 0.5 and F[tk, 5] > KN['spec_hp'] and dist <= 1.5:
                    for q in (3, 2, 5, 4):
                        if mm[q]:
                            m = q
                            break
                act["melee"] = m
            elif best == 1:
                mg = mask["mage"]
                act["mage"] = 1 if (mg[1] or not mg[2]) else 2
        return act

KN.update({'stick': 70.0, 'dist_w': 16.0, 'far': 8, 'space': 6, 'aoe': 0.4, 'melee_w': 0.5})

KN.update({'main_w': -60.0})

KN.update({'spread_n': 2, 'spread_cd': 8})
