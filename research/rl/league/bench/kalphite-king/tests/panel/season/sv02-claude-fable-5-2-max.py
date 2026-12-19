"""kalphite-king team bot: one Bot a seat."""

import random

DIRS = ("n", "ne", "e", "se", "s", "sw", "w", "nw")
RANKS = (0, 0, 1, 2)


class Bot:
    FAM = "unicorn"
    BREW = 60
    MEND = 1
    SHARK = 40
    SAFE = 15
    REPOT = 9
    MARGIN = 0
    MAR = 0
    GREEN = 1

    TH = 0.9
    MARPRAY = 1
    GAP = 1

    def __init__(self):
        self.goo_guard = 0
        self.inc_guard = 0
        self.rank = random.choice(RANKS)
        self.turn = 0

    def familiar(self):
        return self.FAM

    def step(self, view):
        s, g, h, mask, n, fam = view.self, view.general, view.hazard, view.mask, view.npcs, view.familiar
        act = {}
        hp = s.hitpoints * 99.0
        ally = h.ally_held > 0.5

        # --- prayers: the stance's protection, Protect from Melee while a goo is to be broken
        if (g.boss_ranged > 0.5 and abs(h.rotation - 0.5) < 0.02) or (g.boss_melee > 0.5 and abs(h.rotation - 8.0 / 9.0) < 0.02):
            self.goo_guard = 5  # the goo is his next move: the swing that breaks it must find Protect from Melee on
        elif self.goo_guard > 0:
            self.goo_guard -= 1
        if g.boss_magic > 0.5:
            pray, col = 1, "protect_magic"
        elif g.boss_ranged > 0.5:
            pray, col = 2, "protect_missiles"
        else:
            pray, col = 3, "protect_melee"
        if self.MARPRAY and pray != 1:
            # the marauders' magic lands where the King's melee and ranged rolls mostly miss Torva
            if g.boss_ranged > 0.5 and 0.55 < h.rotation < 0.75:
                self.inc_guard = 3
            elif self.inc_guard > 0:
                self.inc_guard -= 1
            if self.inc_guard <= 0:
                for i in range(1, 7):
                    if n["guard_%d_alive" % i] > 0.5:
                        pray, col = 1, "protect_magic"
                        break
        if ally or self.goo_guard > 0:
            pray, col = 3, "protect_melee"
        if s[col] < 0.5 and mask["prayer"][pray]:
            act["prayer"] = pray
        if s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1

        # --- the mark on this tile: what it would do, and whether to take it standing
        burrowed = h.burrowed > 0.5
        in_reach = n.boss_in_reach > 0.5
        boss_open = mask["target"][1]
        big = h.here_lands > 0 and h.here_damage > 0.2
        dmg = h.here_damage * 99.0 if big else 0.0
        t = int(round(9 - 9 * h.here_lands)) if big else 9
        d = int(round(h.clear_distance * 8)) if big else 0
        need = dmg + self.SAFE if (big and not burrowed) else 0.0

        # --- healing: the unicorn's aura (free), a brew while a super strength dose is left to mend it, else a shark
        fm = mask["food"]
        pm = mask["potion"]
        fk = mask["familiar"]
        pot = 0
        gain = 0
        line = max(self.BREW, need)
        aura = fam.with_unicorn > 0.5 and fk[1] and hp <= 90
        if aura:
            gain += 14
        brew = False
        if hp + gain <= line and pm[5]:
            mend = s.super_strength_doses > 0 or not self.MEND
            if mend or not fm[1] or hp + gain <= self.SHARK:
                brew = True
                gain += 16
        if hp + gain <= max(self.SHARK, need - 4 if t <= d + 1 else 0) or (hp + gain <= line and not brew and s.super_strength_doses <= 0 and self.MEND):
            if fm[1]:
                act["food"] = 1
                gain += 20
            elif fm[2]:
                act["food"] = 2
                gain += 18
        if s.prayer * 99 < 25:
            if pm[4]:
                pot = 4
            elif pm[6]:
                pot = 6
        if brew and (not pot or hp <= 50):
            pot = 5
        if not pot:
            if s.strength_boost * 20 < self.REPOT and pm[2]:
                pot = 2
            elif s.attack_boost * 20 < self.REPOT and pm[1]:
                pot = 1
            elif s.defence_boost * 20 < 6 and pm[3]:
                pot = 3
            elif (s.strength_boost * 20 < -6 or s.attack_boost * 20 < -6) and pm[6]:
                pot = 6
            elif s.poisoned > 0.5 and pm[8]:
                pot = 8
        if pot:
            act["potion"] = pot

        # --- familiar
        if fam.out < 0.5 and fk[2]:
            act["familiar"] = 2
        elif fam.with_unicorn > 0.5:
            if aura:
                act["familiar"] = 1
        elif fam.with_tortoise > 0.5:
            if fk[1]:
                act["familiar"] = 1
            elif s.brew_doses <= 0.0 and fk[5]:
                act["familiar"] = 5
        elif fam.with_yak > 0.5:
            if s.brew_doses <= 0.0 and fk[5]:
                act["familiar"] = 5
            elif s.food <= 0.0 and fk[3]:
                act["familiar"] = 3
            elif s.prayer_doses <= 0.0 and fk[4]:
                act["familiar"] = 4

        # --- marks, then the attack
        must_move = False
        if h.here_lands > 0 and h.held < 0.5:
            if big:
                if burrowed:
                    must_move = True
                elif t <= d - 1 + self.MARGIN and hp + gain <= need:
                    must_move = True
            elif not in_reach:
                must_move = True
        if ally and boss_open and hp > 45:
            must_move = False
        if must_move and mask["move"][1]:
            act["move"] = 1
            return act

        if h.here_lands <= 0 and not in_reach and not ally:
            for k in DIRS:
                if h[k + "_lands"] > 0 and h[k + "_damage"] > 0.2 and (burrowed or hp <= h[k + "_damage"] * 99.0 + self.SAFE):
                    return act  # wait beside the mark till it lands

        tgt = 0
        if self.MAR and not ally:
            best = None
            for i in range(1, 7):
                if mask["target"][i + 1] and n["guard_%d_alive" % i] > 0.5:
                    dd = n["guard_%d_distance" % i]
                    if best is None or dd < best[0]:
                        best = (dd, i + 1)
            if best is not None and (self.MAR == 2 or best[0] * 16 <= 3):
                tgt = best[1]
        if not tgt and boss_open and (self.GREEN or h.aura_green < 0.5 or ally):
            tgt = 1
        if tgt:
            spec = False
            if tgt == 1 and mask["attack"][2] and not ally and n.boss_defence_drained < self.TH:
                if in_reach:
                    spec = self.turn >= self.rank * self.GAP
                    self.turn += 1
                else:
                    spec = self.rank == 0
            else:
                self.turn = 0
            act["attack"] = 2 if spec else 1
            act["target"] = tgt
        return act
