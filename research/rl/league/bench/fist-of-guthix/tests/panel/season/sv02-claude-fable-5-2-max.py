"""Fist of Guthix bot: hunted, it gathers at the Fist behind protection prayers, bandages and the houses; hunter, it
orbs to the Fist, freezes and attacks with the style the hunted is not protecting."""


HOUSES = [(-12, 9), (4, 10), (-7, -11), (13, -6)]
BARS = [(h[0] + d[0], h[1] + d[1]) for h in HOUSES for d in ((0, 2), (2, 0), (0, -2), (-2, 0))]
DIRS = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)]


def cheb(a, b):
    return max(abs(a[0] - b[0]), abs(a[1] - b[1]))


def sgn(v):
    return (v > 0) - (v < 0)


class Bot:
    LOG = None  # a harness may set a list here

    # knobs
    PRAY_DIST = 24
    HOUSE_HP = 0.0      # hunted shelters under this hp share (0 off)
    ORB_HUNTED = 1
    ORB_HUNTER = 1
    KITE = 1
    KITE_QUIET = 4
    FLICK = 1
    FLIP_N = 3
    FLIP_WIN = 9
    FLICK_MAX = 2
    RUN_ON = 10
    PRAY_MODE = 0
    KITE_DIST = 5
    KITE_OUT = 8
    KITE_FAR = 6

    def __init__(self):
        self.max_hp = 0.0
        self.was_playing = False
        self.round_ticks = 0
        self.was_hunted = False
        self.style = 0
        self.style_since = -99
        self.last_seen = None
        self.t = 0
        self.house_ticks = 0
        self.kite_last = None
        self.unseen = 0
        self.prev_o = None
        self.still = 0
        self.off = 0
        self.off_n = 0
        self.prev_ow = 0
        self.staff_seen = -99
        self.last_nonmelee = -99
        self.pm_n = 0
        self.cast_seen = False
        self.changes = []

    def _log_round(self, g):
        if Bot.LOG is not None:
            if self.was_hunted:
                Bot.LOG.append(("hunted", self.round_ticks, g.my_charges * 5000))
            else:
                Bot.LOG.append(("hunter", self.round_ticks, g.their_charges * 5000))

    def step(self, view):
        s, o, g, mask = view.self, view.opponent, view.game, view.mask
        self.t += 1
        playing = g.playing > 0.5
        if not playing:
            if self.was_playing:
                self._log_round(g)
            self.was_playing = False
            self.round_ticks = 0
            self.max_hp = max(self.max_hp, s.hitpoints)
            self.style = 0
            self.style_since = -99
            self.house_ticks = 0
            return {}
        self.was_playing = True
        self.round_ticks += 1
        self.was_hunted = g.hunted > 0.5
        if s.hitpoints > self.max_hp:
            self.max_hp = s.hitpoints
        if g.hunted > 0.5:
            return self.hunted(view, s, o, g, mask)
        return self.hunter(view, s, o, g, mask)

    # ------------------------------------------------------------------ hunted
    def hunted(self, view, s, o, g, mask):
        act = {}
        fogm, movem, praym = mask["fog"], mask["move"], mask["prayer"]
        vis = o.visible > 0.5
        dist = o.distance * 48 if vis else 99
        hp = s.hitpoints * 99
        maxhp = self.max_hp * 99
        inside = g.in_house > 0.5

        # prayer against the weapon the hunter holds
        if vis and dist <= self.PRAY_DIST:
            want = 3 if o.weapon_melee > 0.5 else 2 if o.weapon_ranged > 0.5 else 1 if o.weapon_magic > 0.5 else 3
            ow = 1 if o.weapon_magic > 0.5 else 2 if o.weapon_ranged > 0.5 else 3
            if ow == 1 and self.prev_ow != 1:
                self.staff_seen = self.round_ticks
            if self.prev_ow and ow != self.prev_ow:
                self.changes.append(self.round_ticks)
                if len(self.changes) > 8:
                    self.changes.pop(0)
            self.prev_ow = ow
            dt = self.round_ticks - self.staff_seen
            flips = sum(1 for c in self.changes if self.round_ticks - c <= self.FLIP_WIN)
            if self.FLICK and flips >= self.FLIP_N and ow != 1 and self.staff_seen > 0 and dt >= 2 and (dt - 2) % 3 == 0 and dt <= self.FLICK_MAX:
                want = 1
            cur = 1 if s.protect_magic > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_melee > 0.5 else 0
            if cur != want and praym[want]:
                act["prayer"] = want
        elif (s.protect_magic + s.protect_missiles + s.protect_melee) > 0.5 and praym[4]:
            act["prayer"] = 4

        if inside:
            self.house_ticks += 1
            # bandage inside when hurt
            if hp <= maxhp - 15 and fogm[5]:
                act["fog"] = 5
            return act
        self.house_ticks = 0

        # the stone
        if s.stone_worn < 0.5:
            if s.stone_carried > 0.5:
                if fogm[2]:
                    act["fog"] = 2
                if movem[9]:
                    act["move"] = 9
            elif fogm[1]:
                act["fog"] = 1
            elif movem[11]:
                act["move"] = 11
            return act

        # bandage
        if hp <= maxhp - 15 and fogm[5]:
            act["fog"] = 5
            if g.fist_distance > 1.5 / 48 and movem[9]:
                act["move"] = 9
            return act

        # the orb: to the Fist at once
        if self.ORB_HUNTED and s.orb > 0.5 and fogm[6] and g.fist_distance > 8 / 48:
            act["fog"] = 6
            return act

        if s.running < 0.5 and fogm[7] and s.run_energy * 100 >= self.RUN_ON:
            act["fog"] = 7
        if vis and o.weapon_melee < 0.5:
            self.last_nonmelee = self.round_ticks
        if self.KITE and vis and o.weapon_melee > 0.5 and s.frozen <= 0 and dist <= self.KITE_DIST and movem[1] and self.round_ticks - self.last_nonmelee > self.KITE_QUIET:
            P = (int(round(g.x * 48)), int(round(g.y * 48)))
            O = (P[0] + int(round(o.dx * 48)), P[1] + int(round(o.dy * 48)))
            stuck = self.kite_last is not None and self.kite_last[0] == P
            best, bk = None, 0
            for k, (dx, dy) in enumerate(DIRS):
                Q = (P[0] + dx, P[1] + dy)
                if cheb(Q, (0, 0)) > self.KITE_OUT:
                    continue
                if stuck and self.kite_last[1] == k + 1:
                    continue
                sc = (min(cheb(Q, O), self.KITE_FAR), -cheb(Q, (0, 0)), abs(Q[0] - O[0]) + abs(Q[1] - O[1]))
                if best is None or sc > best:
                    best, bk = sc, k + 1
            if bk:
                act["move"] = bk
                self.kite_last = (P, bk)
                return act
        self.kite_last = None
        if g.fist_distance > 1.5 / 48 and movem[9]:
            act["move"] = 9
        return act

    # ------------------------------------------------------------------ hunter
    BAIT_LO = 8
    BAIT_HI = 9
    BAIT_WAIT = 30
    HYBRID = 1
    DECOY = 2
    PM_N = 3
    HOLD = 4
    NOPRAY = 1
    STILL = 2
    MELEE_FROZEN = 1

    def hunter(self, view, s, o, g, mask):
        act = {}
        fogm, movem, attm, meleem, magem = mask["fog"], mask["move"], mask["attack"], mask["melee"], mask["mage"]
        vis = o.visible > 0.5
        P = (int(round(g.x * 48)), int(round(g.y * 48)))
        if s.running < 0.5 and fogm[7]:
            act["fog"] = 7
        if not vis:
            self.unseen = getattr(self, "unseen", 0) + 1
            L = self.last_seen
            if L is None or self.unseen > self.BAIT_WAIT:
                if movem[9] and g.fist_distance > 2 / 48:
                    act["move"] = 9
                return act
            H = min(HOUSES, key=lambda h: cheb(h, L))
            ddx, ddy = L[0] - H[0], L[1] - H[1]
            d = (sgn(ddx), 0) if abs(ddx) >= abs(ddy) else (0, sgn(ddy))
            inside = (H[0] + d[0], H[1] + d[1])
            T = (H[0] + (self.BAIT_LO + 1) * d[0], H[1] + (self.BAIT_LO + 1) * d[1])
            dI = cheb(P, inside)
            if self.BAIT_LO <= dI <= self.BAIT_HI:
                return act
            best, bk = None, 0
            for k, (dx, dy) in enumerate(DIRS):
                Q = (P[0] + dx, P[1] + dy)
                q = cheb(Q, inside)
                pen = 0 if self.BAIT_LO <= q <= self.BAIT_HI else min(abs(q - self.BAIT_LO), abs(q - self.BAIT_HI))
                sc = (pen, cheb(Q, T))
                if best is None or sc < best:
                    best, bk = sc, k + 1
            if movem[bk]:
                act["move"] = bk
            return act
        self.unseen = 0
        O = (P[0] + int(round(o.dx * 48)), P[1] + int(round(o.dy * 48)))
        self.last_seen = O
        dist = o.distance * 48
        # the orb to the Fist when the hunted is nearer the Fist than this side is to it
        if self.ORB_HUNTER and s.orb > 0.5 and fogm[6] and dist > 14:
            od = max(abs(O[0]), abs(O[1]))
            if od + 4 < dist:
                act["fog"] = 6
                return act
        prot = 1 if o.protect_magic > 0.5 else 2 if o.protect_missiles > 0.5 else 3 if o.protect_melee > 0.5 else 0
        frozen = o.frozen > 0
        ice = attm[1] and magem[1]
        blood = attm[1] and magem[2]
        pick = None
        moved = self.prev_o is not None and self.prev_o != O
        self.prev_o = O
        if moved:
            self.still = 0
        else:
            self.still += 1
        if self.NOPRAY and prot == 0:
            if ice and not frozen and dist > 1:
                pick = 1
            elif attm[3] and (frozen or self.still >= self.STILL or not attm[2]):
                pick = 3
            elif attm[2]:
                pick = 2
            elif ice or blood:
                pick = 1
            elif attm[3]:
                pick = 3
        elif self.HYBRID:
            if prot == 1 and s.weapon_magic < 0.5:
                self.pm_n += 1
            elif prot != 1:
                self.pm_n = 0
            if ice or blood:
                self.cast_seen = True
            if prot != 1 and (ice or blood):
                pick = 1
                self.off = 0
                self.off_n = 0
            else:
                if self.off and attm[self.off] and self.off_n < self.HOLD and not (self.off == 3 and not frozen and self.still < 1 and attm[2]):
                    pick = self.off
                    self.off_n += 1
                else:
                    near = frozen or self.still >= self.STILL
                    stuck_magic = self.pm_n >= self.PM_N
                    if self.DECOY and attm[3] and (near or self.DECOY > 1) and (ice or blood or attm[1] or self.cast_seen) and not stuck_magic:
                        pick = 3
                    elif attm[3] and near and (prot != 3 or not attm[2]):
                        pick = 3
                    elif attm[2] and prot != 2:
                        pick = 2
                    elif attm[3] and near:
                        pick = 3
                    elif attm[2]:
                        pick = 2
                    elif attm[3]:
                        pick = 3
                    elif ice or blood:
                        pick = 1
                    self.off = pick if pick in (2, 3) else 0
                    self.off_n = 1
        else:
            opts = [x for x in (3, 2, 1) if attm[x]]
            if ice and not frozen and prot != 1 and dist > 1:
                pick = 1
            elif opts:
                free = [x for x in opts if x != prot]
                pick = free[0] if free else opts[0]
        if pick is None:
            return act
        act["attack"] = pick
        if pick == 3:
            m = 1
            for k in (3, 2, 5, 4):
                if meleem[k]:
                    m = k
                    break
            act["melee"] = m
        elif pick == 1:
            act["mage"] = 1 if (ice and (not frozen or not blood)) else 2
        return act
