"""Graardor trip bot: per-tick overhead prayers by whose swing is due, Piety, the special, potions, food, a familiar,
and the bodyguards killed while the boss respawns."""
FAM = "titan"
EAT = 45          # eat a shark at or below this many hitpoints while fighting
EAT_IDLE = 79     # ... while nothing needs attacking
PRAY_LOW = 30
REBOOST = 9
SPEC_HP = 200
HOME = False
HOME_EARLY = 4
SPEC_REACH = 2
PRAY_IDLE = 60
LURE = True
LURE_K = 0.0
LURE_MAX = 5
ORDER = (4, 3, 2)
TITAN_HOLD = True
REBOOST_IDLE = 14


class Bot:
    def familiar(self):
        return FAM

    def __init__(self):
        self.t = 0
        self.slam = set()
        self.prev_g = None
        self.on_boss = 0
        self.lure = False
        self.lure_t = 1
        self.lock_seen = None
        self.was_alive = True
        self.g_drop = -99

    def step(self, view):
        s, n, f, m = view.self, view.npcs, view.familiar, view.mask
        self.t += 1
        t = self.t
        act = {}
        hp = s.hitpoints * 99.0
        mx = s.max_hitpoints * 99.0
        pray = s.prayer * 99.0
        boss_alive = n.boss_alive > 0.5

        def due(k):
            return n[k + "_alive"] > 0.5 and n[k + "_ticks_to_next_attack"] * 8 < 0.5

        # ---- the boss's slam on its way: protect from missiles as it lands
        if boss_alive and n.boss_swung > 0.5 and n.boss_swing_ranged > 0.5:
            d = n.boss_distance * 16
            self.slam.add(t + 1)
            if d > 2.5:
                self.slam.add(t + 2)
        slam_now = t in self.slam
        if s.incoming_area > 0.5 and 0 < s.incoming_ticks * 8 < 1.5:
            slam_now = True
        self.slam.discard(t - 3)

        # ---- the overhead: by the swings due this step
        w = [0.0, 0.0, 0.0]  # magic, missiles, melee
        if boss_alive and due("boss"):
            w[2] += 42.0
        if slam_now:
            w[1] += 35.0
        g1 = n.guard_1_alive > 0.5
        g2 = n.guard_2_alive > 0.5
        g3 = n.guard_3_alive > 0.5
        if g1 and due("guard_1") and n.guard_1_distance * 16 < 2.5:
            w[2] += 15.0
        if g2 and due("guard_2"):
            w[0] += 16.0
        if g3 and due("guard_3"):
            w[1] += 21.0
        best = max(w)
        want = 0
        if best > 0:
            want = w.index(best) + 1
        else:
            # nothing due: a default for a swing the clocks did not show
            cur = 1 if s.protect_magic > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_melee > 0.5 else 0
            if cur == 0:
                want = 3 if boss_alive else 2 if g3 else 1 if g2 else 3
        if want:
            on = (s.protect_magic, s.protect_missiles, s.protect_melee)[want - 1] > 0.5
            if not on and m["prayer"][want]:
                act["prayer"] = want
        if s.boost_on < 0.5 and m["boost"][1]:
            act["boost"] = 1

        # ---- targets
        target = 0
        if boss_alive and m["target"][1]:
            target = 1
        elif not boss_alive:
            for tg in ORDER:
                if m["target"][tg]:
                    target = tg
                    break
        resp = n.boss_respawn_ticks * 50
        if HOME and not boss_alive and (target == 0 or 0 < resp <= HOME_EARLY):
            target = 0
            if m["move"][4]:
                act["move"] = 4
        # the titan joins the last bodyguard to swing at an idle player: hold the attack on a boss just risen until one has
        if boss_alive and not self.was_alive:
            pool = hp + s.food * 200.0 + s.combo_food * 54.0 + s.brew_doses * 192.0
            left = (1.0 - s.fight_progress) * 3000.0
            self.lure, self.lure_t, self.lock_seen = pool < LURE_K * left, t, None
        self.was_alive = boss_alive
        if LURE and self.lure and f.with_titan > 0.5 and f.out > 0.5 and boss_alive and target == 1:
            gs = (g1 and n.guard_1_swung > 0.5) or (g2 and n.guard_2_swung > 0.5) or (g3 and n.guard_3_swung > 0.5)
            if self.lock_seen is None and gs:
                self.lock_seen = t
            if (self.lock_seen is not None and t >= self.lock_seen + 1) or t - self.lure_t >= LURE_MAX or not (g1 or g2 or g3):
                self.lure = False
            else:
                target = 0
                if n.boss_distance * 16 > 2.5 and m["move"][3]:
                    act["move"] = 3
        idle = target == 0 and not boss_alive
        if target == 1 and n.boss_in_reach > 0.5 and s.target_boss > 0.5:
            self.on_boss += 1
        else:
            self.on_boss = 0
        # is the titan busy on a bodyguard (one's hitpoints falling while the boss is the target)?
        gh = (n.guard_1_hitpoints_abs, n.guard_2_hitpoints_abs, n.guard_3_hitpoints_abs)
        if self.prev_g is not None and target == 1:
            for a, b in zip(self.prev_g, gh):
                if b < a - 1e-6:
                    self.g_drop = t
        self.prev_g = gh

        # ---- food
        food_open = m["food"]
        ate = False
        if hp <= 28 and food_open[3]:
            act["food"] = 3
            ate = True
        elif hp <= (EAT_IDLE if idle else EAT) and hp <= mx - 20:
            if food_open[1]:
                act["food"] = 1
                ate = True
            elif food_open[2]:
                act["food"] = 2
                ate = True

        # ---- potions (one a tick)
        pot = m["potion"]
        drink = 0
        rb = REBOOST if boss_alive else REBOOST_IDLE
        plow = PRAY_LOW if boss_alive else PRAY_IDLE
        if pray < plow and pot[4]:
            drink = 4
        elif pray < plow and pot[6]:
            drink = 6
        elif hp <= EAT and not ate and not food_open[1] and not food_open[2] and pot[5]:
            drink = 5
        elif s.strength_boost * 20 < rb and pot[2]:
            drink = 2
        elif s.attack_boost * 20 < rb and pot[1]:
            drink = 1
        elif s.defence_boost * 20 < rb and pot[3]:
            drink = 3
        elif (s.attack_boost < -0.01 or s.strength_boost < -0.01) and pot[6] and not pot[1] and not pot[2]:
            drink = 6
        if drink:
            act["potion"] = drink

        # ---- the familiar
        fam = m["familiar"]
        if f.out < 0.5 and fam[2]:
            act["familiar"] = 2
        elif fam[1]:
            if f.with_titan > 0.5 and TITAN_HOLD:
                if boss_alive and target == 1 and n.boss_in_reach > 0.5 and n.boss_hitpoints_abs * 255 >= 30 and t - self.g_drop > 6:
                    act["familiar"] = 1
            elif f.with_unicorn > 0.5:
                if hp <= mx - 15:
                    act["familiar"] = 1
            else:
                act["familiar"] = 1

        # ---- the attack
        if target:
            a = 1
            if target == 1 and m["attack"][2] and n.boss_hitpoints_abs * 255 >= SPEC_HP and (not SPEC_REACH or (n.boss_in_reach > 0.5 and s.target_boss > 0.5 and self.on_boss >= SPEC_REACH)):
                a = 2
            act["attack"], act["target"] = a, target

        return act
