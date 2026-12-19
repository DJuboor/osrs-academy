"""rise-of-the-six bot: wear every brother down, then finish all six inside the revive window; dodge the marks."""

SLOTS = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")
AHRIM, DHAROK, GUTHAN, KARIL, TORAG, VERAC = range(6)
DIRS = {(0, 1): "n", (1, 1): "ne", (1, 0): "e", (1, -1): "se", (0, -1): "s", (-1, -1): "sw", (-1, 0): "w", (-1, 1): "nw"}
TILE = {"n": 1, "ne": 2, "e": 3, "se": 4, "s": 5, "sw": 6, "w": 7, "nw": 8}
SPEC_ON = (DHAROK, VERAC)
PRI = (14.0, 6.0, 1.0, 10.0, 0.0, 0.0)
DANGER = 9.5


def _sgn(v):
    return (v > 0.5) - (v < -0.5)


class Bot:
    def __init__(self):
        self.target = 0
        self.fdir = 0
        self.prev_rot = None
        self.nspec = 0
        self.soaked = False

    def familiar(self):
        return "unicorn"

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            return {}

    def _step(self, view):
        s, n, h, mask, fam = view.self, view.npcs, view.hazard, view.mask, view.familiar
        act = {}
        hp = s.hitpoints * 99.0
        maxhp = max(s.max_hitpoints * 99.0, 1.0)
        pray = s.prayer * 99.0

        alive = [n[f"{SLOTS[k]}_alive"] > 0.5 for k in range(6)]
        bhp = [n[f"{SLOTS[k]}_hitpoints_abs"] * 255.0 for k in range(6)]
        onme = [alive[k] and n[f"{SLOTS[k]}_attacking_me"] > 0.5 for k in range(6)]

        # --- prayers
        w_magic = 9.0 if onme[AHRIM] else 0.0
        w_range = 11.0 if onme[KARIL] else 0.0
        w_melee = 0.0
        for k in (DHAROK, GUTHAN, TORAG, VERAC):
            if onme[k]:
                w_melee += 13.0 * ((2.0 - bhp[k] / 500.0) if k == DHAROK else 1.0)
        if alive[DHAROK] and h.soaking > 0.5 and mask["target"][DHAROK + 1]:
            w_melee += 40.0
        want = 3
        if w_magic > w_melee and w_magic >= w_range:
            want = 1
        elif w_range > w_melee and w_range > w_magic:
            want = 2
        cur = 1 if s.protect_magic > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_melee > 0.5 else 0
        if cur != want and mask["prayer"][want]:
            act["prayer"] = want
        if s.boost_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1

        # --- food
        fd = mask["food"]
        pm = mask["potion"]
        budget = s.super_attack_doses >= 0.24 and s.super_strength_doses >= 0.24
        brew = hp <= 62 and pm[5] and budget and not (pray < 25 and (pm[4] or pm[6]))
        if hp <= 40 and fd[3]:
            act["food"] = 3
        elif hp <= (44 if brew else 58):
            if fd[1]:
                act["food"] = 1
            elif fd[2]:
                act["food"] = 2
        # --- potions
        if pray < 25 and (pm[4] or pm[6]):
            act["potion"] = 4 if pm[4] else 6
        elif brew:
            act["potion"] = 5
        elif hp <= 60 and "food" not in act and pm[5]:
            act["potion"] = 5
        elif s.poisoned > 0.5 and pm[8]:
            act["potion"] = 8
        elif s.strength_boost * 20 < 9 and pm[2]:
            act["potion"] = 2
        elif s.attack_boost * 20 < 9 and pm[1]:
            act["potion"] = 1
        elif s.defence_boost * 20 < 6 and pm[3]:
            act["potion"] = 3
        elif (s.strength_boost < -0.01 or s.attack_boost < -0.01) and pm[6] and not pm[2] and not pm[1]:
            act["potion"] = 6

        # --- familiar / inventory
        fm = mask["familiar"]
        if fm[1] and hp <= 84:
            act["familiar"] = 1
        elif fam.out < 0.5 and fm[2]:
            act["familiar"] = 2
        elif s.free_slots > 0.001:
            sharks = s.food * 9.0
            pdoses = s.prayer_doses * 20.0
            if sharks < 7 and fm[3]:
                act["familiar"] = 3
            elif pdoses < 9 and fm[4]:
                act["familiar"] = 4
            elif pdoses < 9 and s.restore_doses * 8.0 < 5 and fm[6]:
                act["familiar"] = 6
            elif sharks < 2 and s.brew_doses * 12.0 < 5 and fm[5]:
                act["familiar"] = 5
        if fam.empty_vials > 0.001 and mask["inventory"][1]:
            act["inventory"] = 1

        # --- movement answers
        held = h.held > 0.5
        here_l, here_d = h.here_lands, h.here_damage * 99.0
        followed = h.followed > 0.5
        ft = int(round(h.followed_ticks * 8.0))
        mv = mask["move"]
        tl = mask["tile"]
        rot = h.rotation * 12.0
        if self.prev_rot is not None and rot > self.prev_rot + 3.0:
            self.nspec += 1
        self.prev_rot = rot
        if h.soaking > 0.5:
            self.soaked = True

        if not held:
            if h.speared > 0.5 and mv[3] and not (here_l >= 0.99 and 12.0 <= here_d <= 26.0):
                act["move"] = 3
                self.target = 0
                return act
            if followed:
                # the shadow lands where this player stood a few ticks back: two tiles off it at the end
                if 1 <= ft <= 2:
                    best = None
                    if self.target:
                        p = SLOTS[self.target - 1]
                        d = (-_sgn(n[f"{p}_dx"] * 16.0), -_sgn(n[f"{p}_dy"] * 16.0))
                        if d in DIRS and tl[TILE[DIRS[d]]]:
                            best = TILE[DIRS[d]]
                    if best is None and self.fdir and tl[self.fdir]:
                        best = self.fdir
                    if best is not None:
                        self.fdir = best
                        act["tile"] = best
                        return act
                    for m in (2, 1):
                        if mv[m]:
                            act["move"] = m
                            return act
                elif here_l >= 0.99 and 12.0 <= here_d <= 26.0 and mv[1]:
                    act["move"] = 1
                    self.target = 0
                    return act
            elif here_l > 0 and here_d >= DANGER:
                self.fdir = 0
                moves = int(round(9.0 - 9.0 * here_l)) + 1
                cd = int(round(h.clear_distance * 8.0))
                lasting = here_d <= 26.0
                if mv[1] and (lasting or moves - 1 <= cd <= moves):
                    act["move"] = 1
                    self.target = 0
                    return act
            else:
                self.fdir = 0

        # --- targets
        tm = mask["target"]
        myx = int(round(s.x * 16.0))
        west = h.west > 0.5
        same, other, cands = [], [], []
        dist = {}
        for k in range(6):
            if not alive[k]:
                continue
            p = SLOTS[k]
            bx = myx + int(round(n[f"{p}_dx"] * 16.0))
            if (bx < 42) != west:
                other.append(k)
                continue
            same.append(k)
            if not tm[k + 1] or n[f"{p}_shielded"] > 0.5:
                continue
            inreach = n[f"{p}_in_reach"] > 0.5
            dist[k] = 0 if inreach else max(1, int(round(n[f"{p}_distance"] * 16.0)) - 1)
            if held:
                if not inreach:
                    continue
            elif not inreach:
                d = (_sgn(n[f"{p}_dx"] * 16.0), _sgn(n[f"{p}_dy"] * 16.0))
                nm = DIRS.get(d)
                if nm and h[f"{nm}_lands"] > 0 and h[f"{nm}_damage"] * 99.0 >= DANGER:
                    continue
            cands.append(k)
        # Dharok's first soak comes with the fight's second special: no swing in the air then
        if DHAROK in cands and len(cands) > 1 and False:
            cands.remove(DHAROK)

        tgt = None
        if cands:
            if h.ally_held > 0.5 and TORAG in cands and dist[TORAG] <= 2:
                tgt = TORAG
            else:
                cur = self.target - 1
                tgt = min(cands, key=lambda k: (dist[k] - PRI[k] - (2.0 if k == cur else 0.0) - (3.0 if bhp[k] <= 110.0 else 0.0), k))
        if tgt is not None:
            how = 1
            if (tgt in SPEC_ON and mask["attack"][2] and s.special_energy >= 0.99 and bhp[tgt] >= 140.0
                    and n[f"{SLOTS[tgt]}_in_reach"] > 0.5 and not (self.nspec == 1 and rot <= 3.5 and tgt == DHAROK)):
                how = 2
            act["attack"], act["target"] = how, tgt + 1
            self.target = tgt + 1
            return act
        self.target = 0
        if held:
            return act
        # nobody left on this side: through the portal to the other
        if not same and other and mv[4]:
            act["move"] = 4
            return act
        # nothing may be hit now: break the attack off, and wait beside them
        if s.attacking > 0.5:
            for m in (2, 3, 1, 4):
                if mv[m]:
                    act["move"] = m
                    break
        elif same and mv[3] and not (here_l > 0) and all(n[f"{SLOTS[k]}_in_reach"] < 0.5 for k in same):
            near = min(same, key=lambda k: n[f"{SLOTS[k]}_distance"])
            p = SLOTS[near]
            d = (_sgn(n[f"{p}_dx"] * 16.0), _sgn(n[f"{p}_dy"] * 16.0))
            nm = DIRS.get(d)
            if not (nm and h[f"{nm}_lands"] > 0):
                act["move"] = 3
        return act
