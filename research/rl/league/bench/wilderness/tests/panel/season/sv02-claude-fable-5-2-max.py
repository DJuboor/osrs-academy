"""Wilderness 1v1 bot.

What it plays on (the kernel's rules as they show in the view):
- a melee or ranged swing goes out the tick after its weapon is wielded, so a protection prayer that follows the weapon
  held is always in time for it; a spell goes out on the tick its staff is wielded, so a barrage cast from a melee or
  ranged weapon held as bait meets the prayer of the bait;
- food puts the next attack off three ticks, a potion does not; a brew costs a tenth of the attack levels a sip.
So: it prays by what the opponent's swings were, given the weapon it holds; it picks each swing by its expected damage
against the prayer it has met for that kind of swing; it heals with brews (restored), then food."""


class Bot:
    def __init__(self):
        self.t = 0
        self.prev = None
        self.prev2 = None
        # the opponent's swing style (1 magic, 2 ranged, 3 melee) by the weapon style it held the tick before
        self.trans = {1: [0.0, 1.5, 0.05, 0.6], 2: [0.0, 0.3, 2.0, 0.05], 3: [0.0, 0.3, 0.05, 2.0]}
        # my swings by (style, fresh: its weapon came out at the last moment): [count, protected]
        self.g = {(1, 1): [2.0, 0.4], (1, 0): [2.0, 1.6], (2, 1): [2.0, 1.5], (2, 0): [2.0, 1.7],
                  (3, 1): [2.0, 1.5], (3, 0): [2.0, 1.7]}
        self.spd = {1: 2.0, 2: 3.0, 3: 2.0}
        self.spd_seen = False
        self.brews_since_restore = 0
        self.dealt = 0.0
        self.taken = 0.0
        self.obs = 0
        self.flee_dir = 0
        self.flee = 0
        self.stuck = 0
        self.no_melee_until = 0
        self.flips = 0
        self.stirred = 0
        self.fight_on = False

    @staticmethod
    def _style(e):
        if e.weapon_magic > 0.5:
            return 1
        if e.weapon_ranged > 0.5:
            return 2
        return 3

    @staticmethod
    def _prot(e):
        if e.protect_magic > 0.5:
            return 1
        if e.protect_missiles > 0.5:
            return 2
        if e.protect_melee > 0.5:
            return 3
        return 0

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            return self._fallback(view)

    def _fallback(self, view):
        mask = view.mask
        act = {}
        for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
            if mask["attack"][attack] and (head is None or mask[head][kind]):
                act["attack"] = attack
                if head:
                    act[head] = kind
                break
        return act

    def _step(self, view):
        s, o, f, w, mask = view.self, view.opponent, view.fight, view.wild, view.mask
        self.t += 1
        t = self.t
        act = {}
        hp = s.hitpoints * 99.0
        mhp = max(1.0, s.max_hitpoints * 99.0)
        my_held = self._style(s)
        opp_held = self._style(o)
        opp_pray = self._prot(o)
        my_cd = int(round(s.ticks_to_next_attack * 8))
        opp_cd = int(round(o.ticks_to_next_attack * 8))
        dist = w.opp_distance * 96.0
        inc = int(round(s.incoming_ticks * 8))
        inc_style = 1 if s.incoming_magic > 0.5 else 2 if s.incoming_ranged > 0.5 else 3 if s.incoming_melee > 0.5 else 0
        p, pp = self.prev, self.prev2

        if not self.spd_seen:
            self.spd_seen = True
            for k in (1, 2, 3, 4):
                if s["set_%d_present" % k] > 0.5:
                    sp = s["set_%d_speed" % k] * 8.0 / 2.0
                    if sp >= 1.0:
                        if s["set_%d_ranged" % k] > 0.5:
                            self.spd[2] = sp
                        elif s["set_%d_melee" % k] > 0.5 and k == 2:
                            self.spd[3] = sp

        ohp_now = o.hitpoints_now * 99.0
        if p is not None:
            d = p["ohp"] - ohp_now
            if d > 0 and p["atk"]:
                self.dealt += d      # the kernel credits a drop to a side that was attacking the tick before
            tk = p["hp"] + p["heal"] - hp
            if tk > 0:
                self.taken += tk
        # ---- learn ----
        if p is not None:
            # the opponent's swing in the last tick: its attack shown, or a new hit on its way
            st = 0
            if o.attacked > 0.5:
                st = 1 if o.attack_magic > 0.5 else 2 if o.attack_ranged > 0.5 else 3 if o.attack_melee > 0.5 else 0
            if not st and inc > 0 and inc_style and (p["inc"] == 0 or inc >= p["inc"]):
                st = inc_style
            if st:
                row = self.trans[p["opp_held"]]
                for a in (1, 2, 3):
                    row[a] *= 0.9
                row[st] += 1.0
            # my swing in the last tick
            if p["my_cd"] == 0 and my_cd >= 1 and not p["ate"]:
                style = my_held
                if style == 1:
                    fresh = 1 if p["my_held"] != 1 else 0
                else:
                    fresh = 1 if (pp is not None and pp["my_held"] != style) else 0
                right = 1.0 if f.opp_prayed_right > 0.5 else 0.0
                e = self.g[(style, fresh)]
                e[0] = e[0] * 0.85 + 1.0
                e[1] = e[1] * 0.85 + right
                if my_cd + 1 <= 4:
                    self.spd[style] = 0.5 * self.spd[style] + 0.5 * (my_cd + 1)

        # ---- prayer ----
        dmg = [0.0, f.opp_magic_hit_chance * f.opp_magic_max_hit, f.opp_ranged_hit_chance * f.opp_ranged_max_hit,
               f.opp_melee_hit_chance * f.opp_melee_max_hit]
        row = self.trans[opp_held]
        best, best_v = 0, -1.0
        for a in (1, 2, 3):
            if not mask["prayer"][a]:
                continue
            v = row[a] * (dmg[a] if dmg[a] > 0 else 0.2)
            if a == 3 and o.frozen_ticks > 0 and f.in_melee_range < 0.5 and dist > 1.5:
                v *= 0.02
            if v > best_v:
                best, best_v = a, v
        if best:
            act["prayer"] = best

        # ---- food and potions ----
        frac = hp / mhp
        ate = False
        pot = 0
        pr_frac = s.prayer * 99.0 / max(1.0, s.prayer_base * 99.0)
        rel = min(f.attack_relative, f.strength_relative, f.ranged_relative, f.magic_relative)
        restores = s.potion_6_doses * 8.0
        brew_ok = mask["potion"][1] and (rel > 0.78 or frac < 0.3)
        if frac < 0.6 and brew_ok and (restores > 0 or frac < 0.4):
            pot = 1
        elif rel < 0.8 and mask["potion"][2] and frac >= 0.5:
            pot = 2
        elif pr_frac < 0.25 and mask["potion"][6]:
            pot = 6
        elif pr_frac < 0.25 and mask["potion"][2]:
            pot = 2
        elif frac > 0.5:
            if f.strength_relative < 0.9 and mask["potion"][4]:
                pot = 4
            elif f.attack_relative < 0.9 and mask["potion"][3]:
                pot = 3
            elif f.ranged_relative < 0.9 and mask["potion"][5]:
                pot = 5
            elif rel < 0.9 and mask["potion"][2] and restores > 2:
                pot = 2
        if pot:
            act["potion"] = pot
        if frac < 0.45 and mask["food"][1]:
            act["food"] = 1
            ate = True
        if frac < 0.28 and mask["karambwan"][1]:
            act["karambwan"] = 1
            ate = True
        elif frac < 0.45 and not mask["food"][1] and s.food <= 0 and mask["karambwan"][1]:
            act["karambwan"] = 1
            ate = True

        # ---- hit and run: a main (126) and the others (85) fight at level 41 alone; a step south ends it ----
        k = view.kit
        underdog = k.opp_build_main > 0.5 and k.build_main < 0.5
        lv, olv = int(round(w.level * 41)), int(round(w.opp_level * 41))
        in_range = w.in_range > 0.5
        can_walk = bool(mask["walk"][5]) and s.frozen_ticks <= 0
        pending = f.pending_on_opponent > 0.001
        lead = self.dealt - self.taken - (14.0 if inc > 0 else 0.0)
        run = None
        if underdog and not self.fight_on and not in_range:
            # watching it from out of its reach: one that never stirs, or prays at random, is one to fight
            self.obs += 1
            if p is not None and opp_pray != p["opp_pray"]:
                self.flips += 1
            if o.attacking_you > 0.5 or f.opp_moving > 0.5 or opp_pray != 0 or (p is not None and opp_held != p["opp_held"]):
                self.stirred += 1
            if self.obs == 12 and self.flips >= 7:
                self.fight_on = True
            if self.obs >= 14 and self.stirred == 0:
                self.fight_on = True
        if underdog and not self.fight_on:
            if not in_range:
                # safe here: heal up freely
                if frac < 0.9 and mask["food"][1] and lead < 1.0:
                    act["food"] = 1
                    ate = True
                elif frac < 0.75 and lead < 1.0 and mask["karambwan"][1]:
                    act["karambwan"] = 1
                    ate = True
                if lead >= 1.0:
                    run = 10 if (lv >= 41 and can_walk) else 0
                elif frac < 0.85 and (s.food > 0 or s.combo_food > 0 or mask["potion"][1]):
                    run = 10 if (lv >= 41 and can_walk) else 0
                    if frac < 0.85 and mask["potion"][1] and not pot:
                        act["potion"] = 1
                        pot = 1
                else:
                    run = 10 if (lv >= 41 and can_walk) else 0     # out of its reach: stay there
            else:
                if can_walk and (not pending or lead < 1.0):
                    # out of level 41 at once; a leg the ground refuses (the Lava Maze's walls) gives way to another
                    if self.flee > 0 and f.moving < 0.5:
                        self.flee_dir += 1
                    run = (10, 5, 6, 4, 7, 3)[self.flee_dir % 6]
                    self.flee += 1
                    if self.flee > 5:
                        self.fight_on = True                       # no way out: fight
                        run = None
        heal = (20.0 if act.get("food") else 0.0) + (18.0 if act.get("karambwan") else 0.0) + (16.0 if act.get("potion") == 1 else 0.0)
        self.prev2 = p
        self.prev = {"opp_held": opp_held, "my_held": my_held, "opp_pray": opp_pray, "my_cd": my_cd, "ate": ate,
                     "inc": inc, "ohp": ohp_now, "hp": hp, "heal": heal, "atk": s.attacking_opponent > 0.5,
                     "dist": dist}
        # a melee attack that cannot reach (ground in the way, a runner): the bow or the staff instead for a while
        if f.in_melee_range > 0.5:
            self.stuck = 0
        elif my_held == 3 and my_cd == 0 and p is not None and dist >= p.get("dist", 99.0) - 0.01 and dist <= 8:
            self.stuck += 1
            if self.stuck >= 3:
                self.stuck = 0
                self.no_melee_until = t + 30

        # ---- the wild: run on; out of range walk north (deeper) ----
        if mask["wild"][5]:
            act["wild"] = 5
        if run is not None:
            if run:
                act["walk"] = run
            return act
        if w.in_range < 0.5 and mask["walk"][1]:
            act["walk"] = 1
            return act
        if dist > 7 and mask["walk"][9]:
            act["walk"] = 9
            return act

        # ---- attack ----
        ev = [0.0, f.my_magic_hit_chance * f.my_magic_max_hit, f.my_ranged_hit_chance * f.my_ranged_max_hit,
              f.my_melee_hit_chance * f.my_melee_max_hit]
        can = {1: bool(mask["attack"][1] and (mask["mage"][1] or mask["mage"][2])), 2: bool(mask["attack"][2]),
               3: bool(mask["attack"][3] and mask["melee"][1])}
        spec_k, spec_m = 0, 1.0
        if mask["attack"][3]:
            for k, m in ((3, 2.1), (5, 1.9), (2, 1.5)):
                if mask["melee"][k]:
                    spec_k, spec_m = k, m
                    break
            if not can[3] and not spec_k and mask["melee"][4]:
                spec_k, spec_m = 4, 1.0
        if not (can[1] or can[2] or can[3] or spec_k):
            return act
        in_melee = f.in_melee_range > 0.5

        def guard(c, fresh):
            e = self.g[(c, fresh)]
            return e[1] / e[0]

        def val(c, fresh, mult=1.0):
            v = ev[c] * mult * (1.0 - 0.4 * guard(c, fresh)) / self.spd[c]
            if c == 3 and not in_melee:
                v *= 0.03 if t < self.no_melee_until else (0.75 if dist <= 3 else 0.5)
            return v

        attacking = s.attacking_opponent > 0.5
        cands = []  # (value, style, melee option)
        late = my_cd == 0
        for c in (2, 3):
            if not can[c] and not (c == 3 and spec_k):
                continue
            stale = (my_held == c)
            ready = stale and attacking  # its swing goes out when the cooldown ends
            pen = 1.0
            if late and not ready:
                pen = self.spd[c] / (self.spd[c] + 1.0)
            fr = 0 if stale else 1
            if can[c]:
                cands.append((val(c, fr) * pen, c, 1))
            if c == 3 and spec_k:
                # a special's weapon is a wield: its swing a tick on
                pen2 = self.spd[3] / (self.spd[3] + 1.0) if late else 1.0
                cands.append((val(3, fr, spec_m) * pen2, 3, spec_k))
        bait = 0
        if can[1]:
            if my_held != 1:
                cands.append((val(1, 1), 1, 0))
            else:
                # a bait first (a tick, free while the cooldown runs), or the cast as it stands
                for c in (3, 2):
                    if can[c]:
                        bait = c
                        break
                if bait and not late:
                    cands.append((val(1, 1), 1, 0))
                elif bait and late:
                    cands.append((max(val(1, 0), val(1, 1) * self.spd[1] / (self.spd[1] + 1.0)), 1, 0))
                else:
                    cands.append((val(1, 0), 1, 0))
        if not cands:
            return act
        v, c, k = max(cands)

        def cast():
            act["attack"] = 1
            m = 1 if mask["mage"][1] else 2
            if mask["mage"][2] and (not mask["mage"][1] or frac < 0.8 or o.frozen_ticks > 0 or f.opp_freeze_immunity > 0):
                m = 2
            act["mage"] = m

        def swing(c, k):
            act["attack"] = c
            if c == 3:
                act["melee"] = k

        if c == 1:
            if late:
                if my_held == 1 and bait and val(1, 1) * self.spd[1] / (self.spd[1] + 1.0) > val(1, 0):
                    swing(bait, 1)
                else:
                    cast()
            else:
                if my_held == 1 and bait:
                    swing(bait, 1)       # the bait goes on while the cooldown runs
                elif my_held != 1:
                    swing(my_held, 1) if can[my_held] else None
                else:
                    cast()
        else:
            if my_cd >= 2 and my_held != c:
                # hold the wield for the last tick before the swing
                if can.get(my_held) and my_held != 1:
                    swing(my_held, 1)
            else:
                swing(c, k)
        return act
