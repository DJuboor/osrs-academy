"""zilyana bot v5: predictive protection prayers (hits are fixed at swing time), Piety, boosts, specials, food, familiar."""

CFG = dict(EMERG=1, EMERG_HP=0.35, RD=3.2, BWM=9.45, BWG=4.8, GM=7.5, GG=14.0, GR=8.0, BREW_FIRST=0, BF_HP=0.55, FAMILIAR="yak", EAT=0.55, COMBO=0.45, SPEC=1, FAMSPEC=1, PRAYER_POT=20, DRINK_AT=5,
           BREW=1, BREW_HP=0.5, RESTORE_AT=95, RESTORE_HP=0.3, REACH=1, WITHDRAW=1, IDLE_GUARDS=0)


class Bot:
    def familiar(self):
        return CFG["FAMILIAR"]

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            return self._fallback(view)

    def _fallback(self, view):
        act = {}
        try:
            s, mask = view.self, view.mask
            if s.protect_melee < 0.5 and mask["prayer"][3]:
                act["prayer"] = 3
            if s.hitpoints < 0.5 * s.max_hitpoints and mask["food"][1]:
                act["food"] = 1
            if mask["target"][1]:
                act["attack"], act["target"] = 1, 1
        except Exception:
            pass
        return act

    def _step(self, view):
        C = CFG
        s, n, mask = view.self, view.npcs, view.mask
        act = {}
        hp = s.hitpoints * 99.0
        maxhp = s.max_hitpoints * 99.0
        pr = s.prayer * 99.0

        # ---- expected damage by style from the NPCs that swing this tick (nxt == 0)
        w = [0.0, 0.0, 0.0]  # melee, ranged, magic
        if n.boss_alive > 0.5 and n.boss_ticks_to_next_attack * 8 < 0.5 and (not C["REACH"] or n.boss_distance * 16 < C["RD"]):
            w[0] += C["BWM"]
            w[2] += C["BWG"]
        for name, st, e in (("guard_1", 0, C["GM"]), ("guard_2", 2, C["GG"]), ("guard_3", 1, C["GR"])):
            if getattr(n, name + "_alive") > 0.5 and getattr(n, name + "_ticks_to_next_attack") * 8 < 0.5:
                if st == 0 and C["REACH"] and getattr(n, name + "_distance") * 16 > C["RD"]:
                    continue
                w[st] += e
        want = None
        if max(w) > 0:
            want = (3, 2, 1)[w.index(max(w))]
        cur = 3 if s.protect_melee > 0.5 else (2 if s.protect_missiles > 0.5 else (1 if s.protect_magic > 0.5 else 0))
        if want is None:
            want = cur if cur else 3
        if want != cur and mask["prayer"][want]:
            act["prayer"] = want

        # ---- boost prayer
        if pr > 1 and s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1

        # ---- eating
        brew_first = C["BREW_FIRST"] and hp < C["BF_HP"] * maxhp and hp >= C["COMBO"] * maxhp and mask["potion"][5] and not (
            (s.attack_level * 99 < C["RESTORE_AT"] or s.strength_level * 99 < C["RESTORE_AT"]) and mask["potion"][6])
        if brew_first:
            pass
        elif hp < C["COMBO"] * maxhp and mask["food"][3]:
            act["food"] = 3
        elif hp < C["EAT"] * maxhp and mask["food"][1]:
            act["food"] = 1
        elif hp < C["EAT"] * maxhp and mask["food"][2]:
            act["food"] = 2

        # ---- potions
        d = C["DRINK_AT"]
        if pr < C["PRAYER_POT"] and mask["potion"][4]:
            act["potion"] = 4
        elif brew_first:
            act["potion"] = 5
        elif C["EMERG"] and hp < C["EMERG_HP"] * maxhp and mask["potion"][5] and not (mask["food"][1] or mask["food"][2] or mask["food"][3]):
            act["potion"] = 5
        elif C["BREW"] and hp < C["BREW_HP"] * maxhp and mask["potion"][5] and s.food < 0.05 and s.combo_food < 0.05 and not (
                (s.attack_level * 99 < C["RESTORE_AT"] or s.strength_level * 99 < C["RESTORE_AT"]) and mask["potion"][6] and hp > C["RESTORE_HP"] * maxhp):
            act["potion"] = 5
        elif (s.attack_level * 99 < C["RESTORE_AT"] or s.strength_level * 99 < C["RESTORE_AT"]) and mask["potion"][6]:
            act["potion"] = 6
        elif s.strength_boost * 20 < d and mask["potion"][2]:
            act["potion"] = 2
        elif s.attack_boost * 20 < d and mask["potion"][1]:
            act["potion"] = 1
        elif s.defence_boost * 20 < d and mask["potion"][3]:
            act["potion"] = 3

        # ---- familiar: withdrawals from a beast of burden, else its special
        fam = None
        if C["WITHDRAW"]:
            f = view.familiar
            if mask["familiar"][3] and s.food < 0.35:
                fam = 3
            elif mask["familiar"][4] and s.prayer_doses < 0.3:
                fam = 4
            elif mask["familiar"][5] and s.brew_doses < 0.1 and s.food < 0.35:
                fam = 5
            elif mask["familiar"][6] and s.restore_doses < 0.2:
                fam = 6
        if fam is None and C["FAMSPEC"] and mask["familiar"][1]:
            fam = 1
        if fam is not None:
            act["familiar"] = fam

        # ---- attack
        if mask["target"][1]:
            if C["SPEC"] and mask["attack"][2] and s.special_energy >= s.special_cost - 1e-6:
                act["attack"], act["target"] = 2, 1
            else:
                act["attack"], act["target"] = 1, 1
        elif C["IDLE_GUARDS"]:
            for k in (2, 3, 4):
                if mask["target"][k]:
                    act["attack"], act["target"] = 1, k
                    break
        return act
