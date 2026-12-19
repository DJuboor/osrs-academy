"""Castle Wars team bot: runners rush and camp the enemy's stand, a few hold the home stand, everyone hunts a carrier
of the team's own standard. One Bot a seat; a team's twenty share TEAMS[made // 20]."""

SLOTS, SLOT, TEAM = 49, 19, 20
PRAY = (3, 2, 1)  # an incoming style (melee, ranged, magic) -> the prayer head's protection
TEAMS = {}
WALKS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4, (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}
IX = {}

DEFEND = 5      # the first this many seats hold the team's own stand
GUARD = 10      # a defender fights an enemy within this many tiles
CHASE = 14      # a seat chases a carrier of its own standard seen this near
EAT = 0.55
CAMP_FIGHT = 8  # a camper fights an enemy within this many tiles
ESCORT = 3      # this many runner seats stay with the carrier and fight who is near it
LEAD = 6        # farm takes (take, drop by their stand, take again) until this far ahead on takes
ENDGAME = 1880  # from this tick no carry gets home: every take is farmed


class Bot:
    made = 0

    def __init__(self):
        self.team = TEAMS.setdefault(Bot.made // TEAM, {})
        self.k = Bot.made % TEAM
        Bot.made += 1
        self.at_stand = False
        self.clicked = -9
        self.pos, self.stuck, self.walked, self.hacking, self.hack_click = None, 0, False, False, -99
        self.tow = 0

    # a swing at slot k (its row's base b): focus it first, then a style it does not protect
    def swing(self, a, k, b, A, mask, view, freeze=False):
        if A[b + 2] < 0.5:
            if mask["target"][k + 1]:
                a["target"] = k + 1
                return True
            return False
        mat = mask["attack"]
        dist = A[b + 6] * 32
        f = view.fight
        best, pick = -1.0, None
        # magic
        if mat[1]:
            mm = mask["mage"]
            kind = 1 if mm[1] else (2 if mm[2] else 0)
            if kind:
                sc = f.my_magic_hit_chance * max(f.my_magic_max_hit, 0.05) * (0.6 if A[b + 10] > 0.5 else 1.0)
                if kind == 1 and A[b + 17] < 0.5 and (freeze or A[b + 15] > 0.5):
                    sc = sc * 1.5 + 0.2
                if sc > best:
                    best, pick = sc, (1, "mage", kind)
        if mat[2]:
            sc = f.my_ranged_hit_chance * max(f.my_ranged_max_hit, 0.05) * (0.6 if A[b + 9] > 0.5 else 1.0)
            if sc > best:
                best, pick = sc, (2, None, 0)
        if mat[3] and mask["melee"][1]:
            sc = f.my_melee_hit_chance * max(f.my_melee_max_hit, 0.05) * (0.6 if A[b + 8] > 0.5 else 1.0)
            if dist > 1.5:
                sc *= 0.5
            if sc > best:
                best, pick = sc, (3, "melee", 1)
        if pick is None:
            return False
        a["attack"] = pick[0]
        if pick[1]:
            kind = pick[2]
            if pick[0] == 3:  # a special when the energy is there
                mm = mask["melee"]
                for sp in (3, 2, 5, 4):
                    if mm[sp] and dist <= 1.5:
                        kind = sp
                        break
            a[pick[1]] = kind
        if pick[0] == 3 and dist > 1.5 and mask["walk"][9]:
            a["walk"] = 9
        return True

    def step(self, view):
        try:
            a = self._step(view)
        except Exception:
            a = {}
            try:
                mask = view.mask
                if mask["act"][1]:
                    a["act"] = 1
                if mask["walk"][11]:
                    a["walk"] = 11
            except Exception:
                a = {}
        self.walked = a.get("walk", 0) >= 11
        return a

    def _step(self, view):
        cw = view.castlewars
        if not IX:
            IX.update({n: i for i, n in enumerate(cw)})
        A = cw.array.tolist()
        mask, s = view.mask, view.self
        mact, mwalk = mask["act"], mask["walk"]
        a = {}
        p0 = IX["p0_present"]
        foes = []
        styles = [0.0, 0.0, 0.0]
        mate_carrier = False
        for k in range(SLOTS):
            b = p0 + k * SLOT
            if A[b] < 0.5:
                break
            if A[b + 1] > 0.5:
                if A[b + 15] > 0.5:
                    mate_carrier = True
                continue
            if A[b + 16] > 0.5:
                continue
            if A[b + 14] > 0.5:
                styles[0] += A[b + 11]
                styles[1] += A[b + 12]
                styles[2] += A[b + 13]
            if A[b + 6] < 1:
                foes.append((A[b + 6] * 32, k, b))
        # ---- keep alive ----
        m = max(styles)
        if m > 0:
            want = PRAY[styles.index(m)]
            if mask["prayer"][want]:
                a["prayer"] = want
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < EAT and mask["food"][1]:
            a["food"] = 1
            if hp < 0.35 and mask["karambwan"][1]:
                a["karambwan"] = 1
        elif hp < EAT - 0.1 and mask["potion"][1]:
            a["potion"] = 1

        carrying_theirs = A[IX["carrying_theirs"]] > 0.5
        carrying_own = A[IX["carrying_own"]] > 0.5
        own_safe = A[IX["own_safe"]] > 0.5
        their_safe = A[IX["their_safe"]] > 0.5
        their_taken = A[IX["their_taken"]] > 0.5
        in_room = A[IX["respawn_room"]] > 0.5
        if in_room:
            self.at_stand = False
        tick = view.tick
        T = self.team
        if T.get("tick") != tick:  # the team's count of each side's takes, once a tick
            T["tick"] = tick
            if "ours" not in T:
                T["ours"], T["theirs"], T["pts"], T["pos"], T["hold"] = 0, 0, True, True, -1
            if T["pts"] and their_taken:
                T["ours"] += 1
            if T["pos"] and A[IX["own_taken"]] > 0.5:
                T["theirs"] += 1
            T["pts"], T["pos"] = their_safe, own_safe
        tdx, tdy, tdz = A[IX["their_flag_dx"]] * 32, A[IX["their_flag_dy"]] * 32, A[IX["their_flag_dz"]]
        their_dropped = A[IX["their_dropped"]] > 0.5
        by_theirs = abs(tdx) <= 1.5 and abs(tdy) <= 1.5 and abs(tdz) < 0.1

        # ---- an enemy barricade in the way: hack it down ----
        pos = (A[IX["x"]], A[IX["y"]], A[IX["floor"]])
        if pos != self.pos:
            self.stuck, self.hacking, self.tow = 0, False, 0
        elif self.walked and A[IX["locked"]] < 0.5:
            self.stuck += 1
        self.pos = pos
        if self.stuck >= 2 and not mact[1] and s.frozen_ticks <= 0:
            if A[IX["barricade_near"]] > 0.5 and mact[19]:
                self.hacking = True
                if "food" in a:  # eating breaks the hack off: clicked again next tick
                    self.hack_click = -99
                    return {k: v for k, v in a.items() if k in ("food", "karambwan")}
                if tick - self.hack_click >= 2:  # a click's first hit lands a tick on: clicked every other tick
                    self.hack_click = tick
                    return {"act": 19}
                return {}
            bdx, bdy = A[IX["barricade_dx"]] * 32, A[IX["barricade_dy"]] * 32
            if A[IX["barricade_near"]] < 0.5 and self.tow < 3 and (abs(bdx) > 0.5 or abs(bdy) > 0.5) and abs(bdx) <= 6 and abs(bdy) <= 6:
                sx = 1 if bdx > 0.5 else (-1 if bdx < -0.5 else 0)
                sy = 1 if bdy > 0.5 else (-1 if bdy < -0.5 else 0)
                w = WALKS.get((sx, sy), 0)
                if w and mwalk[w]:
                    a["walk"] = w
                    self.tow += 1
                    return a

        if mact[1] and not (their_dropped and by_theirs and tick < T["hold"] and A[IX["in_their_castle"]] > 0.5):
            a["act"] = 1  # the standard: take, capture, pick up
            if their_safe and by_theirs:
                self.clicked = tick
        elif hp < 0.45 and "food" not in a and mact[2] and A[IX["bandages"]] > 0.05 and not in_room:
            a["act"] = 2

        if carrying_theirs:
            fresh = self.clicked == tick - 1
            if fresh and mact[15] and "act" not in a and A[IX["in_their_castle"]] > 0.5:
                enemy_carrier = any(A[f[2] + 15] > 0.5 for f in foes)
                near = any(f[0] <= 3.5 for f in foes)
                diff = A[IX["own_score"]] - A[IX["their_score"]]
                lead = LEAD
                if abs(diff) < 1e-6:  # level on captures: the takes decide, the more so the later it is
                    lead = LEAD if tick < 1200 else (15 if tick < 1600 else 30)
                elif diff < 0:
                    lead = -999  # behind: only a capture helps
                if near and not enemy_carrier and (T["ours"] < T["theirs"] + lead or tick >= ENDGAME):
                    a["act"] = 15  # farm the take: dropped by their stand, theirs to return, ours to take again
                    T["hold"] = tick + 3
                    return a
            if mwalk[11]:
                a["walk"] = 11
            return a
        if carrying_own:
            if A[IX["in_own_castle"]] > 0.5 and mact[15] and "act" not in a:
                a["act"] = 15
            elif mwalk[12]:
                a["walk"] = 12
            return a

        defender = self.k < DEFEND
        if not own_safe:  # its carrier, where it is seen near
            for d, k, b in foes:
                if A[b + 15] > 0.5 and d <= CHASE:
                    if d > 1.5 and mwalk[9] and A[b + 2] > 0.5 and (self.k % 2 == 0 or A[b + 17] > 0.5) and d <= 6:
                        a["walk"] = 9  # next to it: the one beside a carrier that falls picks the standard up
                        return a
                    if self.swing(a, k, b, A, mask, view, True):
                        if d > 1.5 and "walk" not in a and a.get("attack") == 3 and mwalk[9]:
                            a["walk"] = 9
                        elif d > 7 and mwalk[9]:
                            a["walk"] = 9
                        return a
                    break
            if defender or their_taken or A[IX["own_dropped"]] > 0.5:
                if mwalk[13]:
                    a["walk"] = 13
                return a
        if defender:
            near = [f for f in foes if f[0] <= GUARD]
            if near:
                d, k, b = min(near, key=lambda f: (A[f[2] + 15] < 0.5, f[0]))
                if self.swing(a, k, b, A, mask, view, True):
                    return a
            if mwalk[12]:
                a["walk"] = 12
            return a

        # ---- a runner ----
        if their_safe:
            near_stand = by_theirs
            self.at_stand = abs(tdx) <= 6 and abs(tdy) <= 6 and abs(tdz) < 0.1
            if near_stand and "act" not in a:
                # by the stand and the take is shut: the pack is full, so make room
                if mask["food"][1] and hp < 0.999:
                    a["food"] = 1
                elif mask["potion"][1]:
                    a["potion"] = 1
            hit = [f for f in foes if f[0] <= 1.5 and A[f[2] + 14] > 0.5]
            if hit and not near_stand and self.at_stand is False and False:
                pass
            if mwalk[11]:
                a["walk"] = 11
            return a
        # their standard is away: a teammate has it, or it lies somewhere
        if their_dropped:
            if mwalk[11] and not by_theirs:
                a["walk"] = 11
            return a
        escort = (self.k - DEFEND) < ESCORT
        if escort and not self.at_stand:
            # with the carrier: fight who is near it
            if mate_carrier and foes:
                d, k, b = min(foes)
                if d <= CAMP_FIGHT and self.swing(a, k, b, A, mask, view, True):
                    return a
            if mwalk[11]:
                a["walk"] = 11
            return a
        # a camper: hold the enemy's stand, fighting who comes near, until the standard is back on it
        if foes:
            d, k, b = min(foes)
            if d <= CAMP_FIGHT and self.swing(a, k, b, A, mask, view):
                return a
        if not self.at_stand and mwalk[16] and A[IX["in_their_castle"]] < 0.5:
            a["walk"] = 16
        return a
