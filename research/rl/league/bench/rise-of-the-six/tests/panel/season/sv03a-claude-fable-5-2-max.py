"""Rise of the Six: four seats, blood-barrage mages, grind the six evenly to a floor and then burst them in a chain."""

SLOTS = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")
# Ahrim, Dharok, Guthan, Karil, Torag, Verac
STYLE = (2, 0, 0, 1, 0, 0)
DHAROK, GUTHAN, TORAG = 1, 2, 4
VARIANT = 0
FLOOR = 0.12
START = 0.17
SPLASH = 0.09
DPS1 = 9.0
DFLOOR = 0.3
HOLD = 0.3

Q = "quests="


def mage(stats, sets, food, combo, pots, mystic, runes, fam=""):
    t = ("stats=%s;sets=%s;items=;food=385x%d;combo=3144x%d;pots=%s;boosts=;eagle=0;mystic=%d;smite=0;ammo=0x0;"
         "runes=1;book=ancient;quests=" % (stats, sets, food, combo, pots, mystic))
    if runes:
        t += ";more_runes=560x%d,565x%d,566x%d" % (4 * runes, 4 * runes, runes)
    if fam:
        t += ";familiar=" + fam
    return t


def ranger(stats, sets, food, combo, pots, ammo, fam=""):
    t = ("stats=%s;sets=%s;items=;food=385x%d;combo=3144x%d;pots=%s;boosts=;eagle=1;mystic=0;smite=0;ammo=%s;"
         "runes=0;book=modern;quests=" % (stats, sets, food, combo, pots, ammo))
    if fam:
        t += ";familiar=" + fam
    return t


def build(gold, levels):
    if gold is None:
        m = mage("99,99,99,99,99,99,99", "4675,6585,4712,4714,7462,6920,6889,4708,2412,6731", 17, 2, "0,0,2,0,0,0", 1, 200, "yak")
        return [m, m, m, m]
    if gold >= 100000000:
        m = mage("50,99,1,99,1,99,99", "4675,6585,4712,4714,7462,6920,6889,4708,6731", 17, 2, "0,0,2,0,0,0", 1, 200, "yak")
        return [m, m, m, m]
    if gold >= 20000000:
        m = mage("50,70,1,90,1,45,97", "4675,6585,4712,4714,7462,6920,6889,4708", 17, 2, "0,0,2,0,0,0", 1, 100, "yak")
        return [m, m, m, m]
    m = mage("50,52,1,99,1,43,94", "4675,1727,4091,4093,4097,7462", 16, 2, "0,0,3,0,0,0", 0, 55)
    return [m, m, m, m]


class Bot:
    def team(self, gold, levels, seats):
        return build(gold, levels)

    DBG = None

    def step(self, view):
        try:
            act = self.step2(view)
        except Exception:
            act = {"prayer": 3} if view.mask["prayer"][3] else {}
        if Bot.DBG is not None:
            s, n = view.self, view.npcs
            Bot.DBG.append((getattr(self, "row", 0) // 4, self.seat, view.tick, round(s.hitpoints * 99), round(s.prayer * 99), round(s.food, 2), round(s.prayer_doses, 2),
                            [round(n[SLOTS[k] + "_hitpoints"], 2) if n[SLOTS[k] + "_alive"] > 0.5 else -1 for k in range(6)],
                            [k for k in range(6) if view.mask["target"][k + 1]], dict(act), round(view.hazard.west),
                            [k for k in range(6) if n[SLOTS[k] + "_attacking_me"] > 0.5], [round(n[SLOTS[k] + "_distance"] * 16) for k in range(6)],
                            dict(l=round(view.hazard.here_lands, 2), m=round(view.hazard.marks * 8), f=round(view.hazard.followed_ticks * 8), sp=round(view.hazard.speared), b=round(view.hazard.bound), hd=round(view.hazard.held), r=round(view.hazard.realm), tk=round(view.events.taken * 50), ia=round(s.ticks_to_next_attack * 8), xy=(round(s.x * 16), round(s.y * 16))), ""))
        return act

    def step2(self, view):
        s, n, h, mask = view.self, view.npcs, view.hazard, view.mask
        fam = view.familiar
        act = {}
        alive = [n[SLOTS[k] + "_alive"] > 0.5 for k in range(6)]
        hp = [n[SLOTS[k] + "_hitpoints"] if alive[k] else 0.0 for k in range(6)]
        tm = mask["target"]
        openk = [k for k in range(6) if tm[k + 1] and alive[k]]
        realm = h.realm > 0.5
        maxhp = max(s.max_hitpoints, 0.1)
        hpf = s.hitpoints / maxhp

        # ---- overhead prayer: the style that threatens most
        thr = [0.0, 0.0, 0.0]
        for k in range(6):
            if not alive[k]:
                continue
            p = SLOTS[k]
            if n[p + "_attacking_me"] > 0.5:
                w = 10.0 if STYLE[k] else 16.0
                if k == DHAROK:
                    w = 16.0 + 51.0 * (1.0 - hp[k])
                if STYLE[k] == 0 and n[p + "_distance"] * 16 > 3.5:
                    w *= 0.3
                thr[STYLE[k]] += w
        if s.incoming_ticks > 0:
            if s.incoming_melee > 0.5:
                thr[0] += 4
            elif s.incoming_ranged > 0.5:
                thr[1] += 4
            elif s.incoming_magic > 0.5:
                thr[2] += 4
        pm = mask["prayer"]
        if max(thr) > 0:
            st = thr.index(max(thr))
            want = (3, 2, 1)[st]
            cur = (s.protect_melee, s.protect_missiles, s.protect_magic)[st]
            if cur < 0.5 and pm[want]:
                act["prayer"] = want
        elif s.protect_melee < 0.5 and s.protect_missiles < 0.5 and s.protect_magic < 0.5 and pm[3]:
            act["prayer"] = 3

        # ---- boost prayer while there is prayer to spare
        doses = s.prayer_doses + s.restore_doses + fam.bob_prayer + fam.bob_restore
        bm = mask["boost"]
        if s.boost_on < 0.5:
            if bm[1] and (doses > 0.2 or s.prayer > 0.6):
                act["boost"] = 1
        elif bm[2] and doses <= 0.05 and s.prayer < 0.4:
            act["boost"] = 2

        # ---- food and potions
        fm, pom = mask["food"], mask["potion"]
        eat_at = 0.75 if realm else 0.6
        if alive[DHAROK] and n["guard_1_attacking_me"] > 0.5 and hp[DHAROK] < 0.5:
            eat_at = 0.8
        if hpf < 0.4 and fm[3]:
            act["food"] = 3
        elif hpf < eat_at and fm[1]:
            act["food"] = 1
        elif hpf < 0.4 and fm[2]:
            act["food"] = 2
        st = self.__dict__
        nr = st.get("nr", 0)
        can_restore = s.restore_doses > 0
        if False:
            act["potion"] = 5
            st["nr"] = nr + 1
        elif nr and pom[6]:
            act["potion"] = 6
            st["nr"] = 0
        elif s.prayer * 99 < 22 and pom[4]:
            act["potion"] = 4
        elif s.prayer * 99 < 18 and pom[6] and s.prayer_doses <= 0 and fam.bob_prayer <= 0:
            act["potion"] = 6
        elif pom[7] and s.ranged_boost < 0.1 and view.general.kit_ranged > 0.5:
            act["potion"] = 7

        # ---- familiar: keep it out, draw supplies when the pack is short
        fmm = mask["familiar"]
        if fam.out < 0.5 and fmm[2]:
            act["familiar"] = 2
        elif s.free_slots > 0:
            if s.prayer_doses <= 0 and fmm[4]:
                act["familiar"] = 4
            elif s.food <= 0.1 and fmm[3]:
                act["familiar"] = 3
            elif s.restore_doses <= 0 and fmm[6]:
                act["familiar"] = 6
            elif s.brew_doses <= 0 and s.food <= 0.1 and fmm[5]:
                act["familiar"] = 5
        if fmm[1] and hpf < 0.8 and "familiar" not in act:
            act["familiar"] = 1

        # ---- answers to the specials
        mv = mask["move"]
        held = h.held > 0.5
        if not held:
            if h.speared > 0.5 and mv[3]:
                act["move"] = 3
                return act
            if h.bound > 0.5 and (abs(h.bind_dx) > 0.01 or abs(h.bind_dy) > 0.01) and mv[1]:
                act["move"] = 1
                return act
            if h.here_lands > 0 and mv[1]:
                act["move"] = 1
                return act
            if h.followed > 0.5 and h.followed_ticks * 8 <= 3.5:
                d = min([n[SLOTS[k] + "_distance"] * 16 for k in openk] or [5.0])
                m = 3 if d > 4.5 else 2
                if mv[m]:
                    act["move"] = m
                    return act
                if mv[2]:
                    act["move"] = 2
                    return act

        # ---- the target
        tick = view.tick
        iw = s.x * 16 < 41.5
        bx = [(s.x + n[SLOTS[k] + "_dx"]) * 16 for k in range(6)]
        by = [(s.y + n[SLOTS[k] + "_dy"]) * 16 for k in range(6)]
        up = [k for k in range(6) if alive[k]]
        mine = [k for k in up if (bx[k] < 41.5) == iw and tm[k + 1]]
        other = [k for k in up if (bx[k] < 41.5) != iw]
        dead = len(up) < 6
        soak = h.soaking > 0.5 and alive[DHAROK]
        def shield(k):
            if soak and (k == DHAROK or (abs(bx[k] - bx[DHAROK]) < 2.5 and abs(by[k] - by[DHAROK]) < 2.5)):
                return True
            return n[SLOTS[k] + "_shielded"] > 0.5 or (k == 0 and h.flight > 0.5)
        target = None
        cross = False
        def safe(k):
            for j in up:
                if j != k and hp[j] < SPLASH and abs(bx[j] - bx[k]) < 1.5 and abs(by[j] - by[k]) < 1.5:
                    return False
            return True
        na = len(up)
        pa = st.get("pa", 6)
        if na < pa:
            st["lk"] = tick
        st["pa"] = na
        rem = 50 - (tick - st.get("lk", tick)) if dead else 50
        if h.ally_held > 0.5 and TORAG in mine and (dead or safe(TORAG)) and not (soak and shield(TORAG)):
            target = TORAG
        else:
            burst = dead or (up and max(hp[k] for k in up) <= START)
            if burst and dead and mine:
                here = 1
                for i in (1, 2, 3):
                    if view.team["mate_%d_present" % i] > 0.5 and ((s.x + view.team["mate_%d_dx" % i]) * 16 < 41.5) == iw:
                        here += 1
                lo = min(hp[k] for k in mine)
                if lo * 1000 > here * DPS1 * max(rem - 2, 0) and lo > 0.3:
                    burst = False
            if burst:
                cand = [k for k in mine if not shield(k)]
                if not cand and not soak:
                    cand = mine
                if cand:
                    target = min(cand, key=lambda k: (0 if (k == DHAROK and hp[k] < 0.4) else 1, hp[k]))
                elif other and not mine:
                    cross = True
            else:
                dside = (bx[DHAROK] < 41.5) if alive[DHAROK] else None
                hold = dside is not None and any(hp[j] > HOLD for j in up if (bx[j] < 41.5) != dside)
                fl = [DFLOOR if (hold and (bx[k] < 41.5) == dside) else FLOOR for k in range(6)]
                above = [k for k in mine if hp[k] > fl[k] and not shield(k)]
                cand = [k for k in above if safe(k)]
                if cand:
                    target = max(cand, key=lambda k: hp[k])
                elif not mine and other:
                    cross = True
                elif any(hp[k] > START for k in other):
                    cross = True
                elif above:
                    target = max(above, key=lambda k: hp[k])
        if target is not None:
            act["attack"], act["target"] = 1, target + 1
        elif held:
            pass
        elif cross and mv[4]:
            act["move"] = 4
        elif s.attacking > 0.5 and mv[1]:
            act["move"] = 1
        return act
