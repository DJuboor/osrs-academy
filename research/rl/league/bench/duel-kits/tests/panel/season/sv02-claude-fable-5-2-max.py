"""duel-kits bot: learns online what the opponent swings and prays, prays against the swing it expects,
swings the style the opponent is expected to leave open, eats, drinks and specials by thresholds."""

EAT = 0.55
COMBO = 0.6
FOOD_K = 1.3
FOOD_C = 4.0
BREW = 0.52
RESTORE = 0.82
CRIT = 0.5
BREW_WITH_FOOD = True
RESTORE_MODE = 2
SPEC_AT = 1.01
KITE = True
HOLD = True
HOLD_HP = 0.3
FREEZE_BONUS = 1.0
KITE_MIN = 3
MAGE_ORDER = (1, 2, 3, 4, 5, 6, 7, 8, 12, 11, 10, 9, 15, 14, 13)
SPEC_ORDER = (3, 2, 5, 4, 8, 9, 7, 10, 11, 12, 13) + tuple(range(14, 30))


def _amax(row):
    best, bi = 0, None
    for i, c in enumerate(row):
        if c > best:
            best, bi = c, i
    return bi


class Bot:
    def __init__(self):
        self.worn_hist = [0, 0]
        self.pr_hist = [0, 0]
        self.P1, self.P2 = {}, {}
        self.pscore = {"static": 0.0, "l1": 0.0, "l2": 0.0}
        self.ppred = {}
        self.A1, self.A2 = {}, {}
        self.ascore = {"weapon": 0.0, "l1": 0.0, "l2": 0.0, "last": 0.0}
        self.apred = {}
        self.last_opp_style = 0
        self.seen_magic = False

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            try:
                return self._safe(view)
            except Exception:
                return {}

    def _safe(self, view):
        s, mask = view.self, view.mask
        act = {"prayer": 3 if mask["prayer"][3] else next(iter(view.open("prayer")[1:]), 0)}
        if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
            act["food"] = 1
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act

    def _step(self, view):
        s, o, f, g, mask = view.self, view.opponent, view.fight, view.gear, view.mask

        def ok(h, i):
            m = mask[h]
            return i < len(m) and bool(m[i])

        my_worn = 3 if s.weapon_melee > 0.5 else 2 if s.weapon_ranged > 0.5 else 1 if s.weapon_magic > 0.5 else 0
        my_pr = 1 if s.protect_magic > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_melee > 0.5 else 0
        opp_pr = 1 if o.protect_magic > 0.5 else 2 if o.protect_missiles > 0.5 else 3 if o.protect_melee > 0.5 else 0
        opp_worn = 3 if o.weapon_melee > 0.5 else 2 if o.weapon_ranged > 0.5 else 1 if o.weapon_magic > 0.5 else 0

        # ---- learn the opponent's prayer (what it showed after the last tick)
        for name, pred in self.ppred.items():
            if pred is not None:
                self.pscore[name] = 0.85 * self.pscore[name] + (0.15 if pred == opp_pr else 0.0)
        self.P1.setdefault(self.worn_hist[-1], [0, 0, 0, 0])[opp_pr] += 1
        self.P2.setdefault(self.worn_hist[-2], [0, 0, 0, 0])[opp_pr] += 1
        self.ppred = {"static": opp_pr,
                      "l1": _amax(self.P1[my_worn]) if my_worn in self.P1 else None,
                      "l2": _amax(self.P2[self.worn_hist[-1]]) if self.worn_hist[-1] in self.P2 else None}
        best, pred_pr = -1.0, opp_pr
        for name, pred in self.ppred.items():
            sc = self.pscore[name] + (0.03 if name == "static" else 0.0)
            if pred is not None and sc > best:
                best, pred_pr = sc, pred

        # ---- learn the opponent's swings
        if o.attacked > 0.5:
            st = 3 if o.attack_melee > 0.5 else 2 if o.attack_ranged > 0.5 else 1 if o.attack_magic > 0.5 else 0
            if st:
                for name, pred in self.apred.items():
                    if pred is not None:
                        self.ascore[name] = 0.8 * self.ascore[name] + (0.2 if pred == st else 0.0)
                self.A1.setdefault(self.pr_hist[-1], [0, 0, 0, 0])[st] += 1
                self.A2.setdefault(self.pr_hist[-2], [0, 0, 0, 0])[st] += 1
                self.last_opp_style = st
        self.apred = {"weapon": opp_worn or None,
                      "last": self.last_opp_style or None,
                      "l1": _amax(self.A1[my_pr]) if my_pr in self.A1 else None,
                      "l2": _amax(self.A2[self.pr_hist[-1]]) if self.pr_hist[-1] in self.A2 else None}
        ranked = sorted(((self.ascore[n] + (0.03 if n == "weapon" else 0.0), p) for n, p in self.apred.items() if p),
                        reverse=True)
        order = [p for _, p in ranked] + [opp_worn, 3, 2, 1]
        prayer = next((p for p in order if p and ok("prayer", p)), 0)
        if not prayer:
            prayer = next(iter(view.open("prayer")[1:]), 0)
        act = {"prayer": prayer}

        self.worn_hist.append(my_worn)
        self.pr_hist.append(my_pr)
        if len(self.worn_hist) > 8:
            del self.worn_hist[:4]
            del self.pr_hist[:4]

        # ---- food and potions: a potion costs no attack time, a bite three ticks of it
        mx = max(s.max_hitpoints, 1e-6)
        frac = s.hitpoints / mx
        hp = s.hitpoints * 99
        omax = max(g.opp_weapon_max_hit, f.opp_melee_max_hit, f.opp_ranged_max_hit, f.opp_magic_max_hit) * 99
        if omax <= 0:
            omax = 30
        eat_hp = min(max(FOOD_K * omax + FOOD_C, 0.3 * mx * 99), EAT * mx * 99)
        brews = ok("potion", 1)
        ate = False
        if hp < eat_hp and ok("food", 1):
            act["food"] = 1
            ate = True
        if hp < COMBO * eat_hp and ok("karambwan", 1):
            act["karambwan"] = 1
            ate = True
        pot = 0
        pray_pts = s.prayer * 99
        m3, m2, m1 = ok("attack", 3), ok("attack", 2), ok("attack", 1)
        low = min(f.attack_relative / 0.84 if m3 else 9.0, f.strength_relative / 0.84 if m3 else 9.0,
                  f.ranged_relative / 0.88 if m2 else 9.0, f.magic_relative if m1 else 9.0)
        can_restore = ok("potion", 2)
        if m1:
            self.seen_magic = True
        rmode = RESTORE_MODE if RESTORE_MODE < 2 else (1 if self.seen_magic else 0)
        if pray_pts < 14 and (can_restore or ok("potion", 6)):
            pot = 6 if ok("potion", 6) else 2
        elif brews and frac < CRIT and (BREW_WITH_FOOD or not ate or frac < 0.34):
            pot = 1
        elif rmode == 0 and can_restore and low < RESTORE:
            pot = 2
        elif brews and frac < BREW and (low >= RESTORE or not can_restore and s.potion_6_doses <= 0):
            pot = 1
        elif ok("potion", 4) and f.strength_relative < 0.9 and m3:
            pot = 4
        elif ok("potion", 3) and f.attack_relative < 0.9 and m3:
            pot = 3
        elif ok("potion", 5) and f.ranged_relative < 0.9 and m2:
            pot = 5
        elif rmode == 1 and can_restore and frac > 0.6 and min(f.attack_relative, f.strength_relative) < 0.78:
            pot = 2
        if pot:
            act["potion"] = pot
        if ok("venge", 1):
            act["venge"] = 1

        # ---- the swing: the style expected to be left open, by damage a tick
        vals = {}
        spd = {}
        for i in (4, 3, 2, 1):
            v = s["set_%d_speed" % i]
            if v > 0:
                if s["set_%d_magic" % i] > 0.5:
                    spd[1] = v
                elif s["set_%d_ranged" % i] > 0.5:
                    spd[2] = v
                elif s["set_%d_melee" % i] > 0.5:
                    spd[3] = v
        for a, ch, mh in ((1, f.my_magic_hit_chance, f.my_magic_max_hit),
                          (2, f.my_ranged_hit_chance, f.my_ranged_max_hit),
                          (3, f.my_melee_hit_chance, f.my_melee_max_hit)):
            sp = spd.get(a, 0.5)
            if not ok("attack", a):
                continue
            if a == 1 and not any(ok("mage", m) for m in MAGE_ORDER):
                continue
            if a == 3 and not any(ok("melee", m) for m in range(1, 30)):
                continue
            e = ch * mh
            if e <= 0:
                e = 0.05
            if sp > 0:
                e = e / (sp * 8)
            vals[a] = e * (0.6 if a == pred_pr else 1.0)
        dist = o.distance * 10
        far = len(vals) > 1 and 3 in vals and (1 in vals or 2 in vals)
        if 1 in vals and ok("mage", 1) and o.frozen_ticks <= 0 and f.opp_freeze_immunity <= 0:
            vals[1] *= FREEZE_BONUS
        if KITE and far:
            if o.frozen_ticks * 32 >= KITE_MIN:
                # the opponent is held: step out of its reach while the swing waits, and fight from there
                if dist < 1.5 and ok("move", 3):
                    k = next((x for x in (1, 2, 3) if ok("farcast", x)), 0)
                    if k:
                        act["move"] = 3
                        act["farcast"] = k
                        del vals[3]
                elif dist >= 1.5:
                    del vals[3]
            elif s.frozen_ticks > 0 and dist >= 1.5:
                del vals[3]
        if not vals and HOLD and s.attacking_opponent > 0.5 and (o.attacking_you < 0.5 or frac > HOLD_HP):
            # no attack can be started again (the set lost a piece): an item click would stop the one running
            act.pop("food", None)
            act.pop("karambwan", None)
            act.pop("potion", None)
        if vals:
            a = max(vals, key=lambda x: vals[x])
            act["attack"] = a
            if a == 1:
                if ok("mage", 2) and frac < 0.7 and (not ok("mage", 1) or o.frozen_ticks > 0 or frac < 0.5):
                    act["mage"] = 2
                else:
                    act["mage"] = next(m for m in MAGE_ORDER if ok("mage", m))
            elif a == 3:
                m = 1 if ok("melee", 1) else next(m for m in range(1, 30) if ok("melee", m))
                if o.hitpoints < SPEC_AT:
                    m = next((x for x in SPEC_ORDER if ok("melee", x)), m)
                act["melee"] = m
            elif a == 2 and o.hitpoints < SPEC_AT and ok("attack", 5):
                act["attack"] = 5
        return act
