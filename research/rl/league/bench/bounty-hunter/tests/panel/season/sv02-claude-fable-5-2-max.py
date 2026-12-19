"""Bounty Hunter bot: adaptive prayer prediction, off-prayer style switching, specials, sustain."""

# style ids match the attack head and the prayer head: 1 magic, 2 ranged, 3 melee
PRIOR_PROT = {(True, True): 0.85, (True, False): 0.45, (False, True): 0.6, (False, False): 0.2}
SPEC_MULT = {2: 1.55, 3: 1.75, 4: 1.25, 5: 1.6}  # godsword, claws, maul, dragon dagger
SPEC_ORDER = (3, 2, 5, 4)
FARCAST = True
FAKE = True
FAR_RATIO = 0.6
ICE_BONUS = 1.5
BREW_T = 0.7
EAT_T = 0.6
KAR_T = 0.4
SPEC_ALWAYS = False
REACTIVE = False


class Bot:
    def __init__(self):
        self.acnt = {}
        self.acnt_p = {}
        self.prev_ctx = None
        self.pst = {}
        self.pending = None
        self.prev_nta = 1.0
        self.speed = None
        self.prev_conf = 0.0
        self.prev_cnts = (0.0, 0.0, 0.0, 0.0)
        self.prev_o_nta = 0.0
        self.prev_o_ate = 0.0
        self.last_style = 0
        self.ate_last = False
        self.brewed_last = False
        self.prev_nta2 = 1.0
        self.cur = None
        self.hold = 0
        self.kite_cd = 0
        self.mage_closed = 0
        self.far_fail = 0
        self.prev_de = 0.0
        self.cast_wait = 0
        self.cast_out = False
        self.cast_sent = False
        self.faking = False
        self.ate_prev = False
        self.ate_flag = False
        self.far_sign = 1.0
        self.far_moved = False
        self.far_last_away = False

    def _speeds(self, s):
        sp = {1: 5.0, 2: 5.0, 3: 4.0}
        for k in (1, 2, 3, 4):
            if s["set_%d_present" % k] > 0.5:
                v = s["set_%d_speed" % k] * 8.0
                if v <= 0:
                    continue
                if s["set_%d_melee" % k] > 0.5:
                    sp[3] = min(sp[3], v) if k > 1 and sp[3] != 4.0 else v if sp.get('m') is None else min(sp[3], v)
                    sp['m'] = 1
                elif s["set_%d_ranged" % k] > 0.5:
                    sp[2] = v
        self.speed = sp

    def _step(self, view):
        s, o, f, b, mask = view.self, view.opponent, view.fight, view.bounty, view.mask
        if self.speed is None:
            try:
                self._speeds(s)
            except Exception:
                self.speed = {1: 5.0, 2: 5.0, 3: 4.0}
        act = {}
        m_att, m_melee, m_mage, m_pot, m_pray = mask["attack"], mask["melee"], mask["mage"], mask["potion"], mask["prayer"]

        my_pray = 1 if s.protect_magic > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_melee > 0.5 else 0
        opp_w = 1 if o.weapon_magic > 0.5 else 2 if o.weapon_ranged > 0.5 else 3 if o.weapon_melee > 0.5 else 0
        my_w = 1 if s.weapon_magic > 0.5 else 2 if s.weapon_ranged > 0.5 else 3 if s.weapon_melee > 0.5 else 0
        opp_pray = 1 if o.protect_magic > 0.5 else 2 if o.protect_missiles > 0.5 else 3 if o.protect_melee > 0.5 else 0
        dist = b.opp_distance * 96.0
        dxx, dyy = b.opp_dx * 96.0, b.opp_dy * 96.0
        de = (dxx * dxx + dyy * dyy) ** 0.5
        beside = f.in_melee_range > 0.5

        # ---- learn the opponent's attack style given what it saw (swing counts while they last, then its attack clock)
        conf = f.opp_hit_confidence
        cnts = (0.0, f.opp_hit_magic * conf * 20.0, f.opp_hit_ranged * conf * 20.0, f.opp_hit_melee * conf * 20.0)
        o_nta = o.ticks_to_next_attack
        o_ate = o.ate_total + o.combo_total
        st = 0
        if conf < 0.999 or self.prev_conf < 0.999:
            if conf > self.prev_conf + 1e-4:
                d = [cnts[k] - self.prev_cnts[k] for k in (0, 1, 2, 3)]
                st = max((1, 2, 3), key=lambda k: d[k])
        elif o_nta > self.prev_o_nta + 1e-4 and o_ate <= self.prev_o_ate + 1e-6:
            if s.incoming_ticks > 0.0:
                st = 1 if s.incoming_magic > 0.5 else 2 if s.incoming_ranged > 0.5 else 3 if s.incoming_melee > 0.5 else opp_w
            else:
                st = opp_w
        self.prev_conf, self.prev_cnts, self.prev_o_nta, self.prev_o_ate = conf, cnts, o_nta, o_ate
        if st and self.prev_ctx is not None:
            c = self.acnt.setdefault(self.prev_ctx, [0.0, 0.0, 0.0, 0.0])
            for k in (1, 2, 3):
                c[k] *= 0.8
            c[st] += 1.0
            c = self.acnt_p.setdefault(self.prev_ctx[0], [0.0, 0.0, 0.0, 0.0])
            for k in (1, 2, 3):
                c[k] *= 0.8
            c[st] += 1.0
            self.last_style = st
        ctx = (my_pray, opp_w)
        self.prev_ctx = ctx

        # ---- learn the opponent's prayer response to my swings
        nta = s.ticks_to_next_attack
        if self.pending is not None and self.prev_nta <= 0.0 and nta > 0.0 and not self.ate_last:
            st = self.pst.setdefault(self.pending, [0.0, 0.0])
            st[0] = st[0] * 0.85 + (1.0 if f.opp_prayed_right > 0.5 else 0.0)
            st[1] = st[1] * 0.85 + 1.0
        self.prev_nta = nta
        self.pending = None

        # ---- prayer: protect from the style most likely to come
        sc = [0.0, 0.05, 0.05, 0.05]
        if opp_w:
            sc[opp_w] += 0.6
        c = self.acnt.get(ctx)
        if c:
            for k in (1, 2, 3):
                sc[k] += c[k]
        c = self.acnt_p.get(my_pray)
        if c:
            for k in (1, 2, 3):
                sc[k] += 0.4 * c[k]
        if not beside and (o.frozen_ticks > 0.0 or dist > 4):
            sc[3] *= 0.15
        if de > 8.2 and o.frozen_ticks > 0.0:
            sc[2] *= 0.1
            sc[3] *= 0.1
        w = [0.0, f.opp_magic_hit_chance * f.opp_magic_max_hit, f.opp_ranged_hit_chance * f.opp_ranged_max_hit,
             f.opp_melee_hit_chance * f.opp_melee_max_hit]
        for k in (1, 2, 3):
            sc[k] *= (0.5 + w[k]) if w[k] > 0 else 0.7
        if REACTIVE and opp_w:
            sc = [0.0, 0.01, 0.01, 0.01]
            sc[opp_w] = 1.0
            if opp_w == 1 and beside and self.last_style == 3:
                sc[3] = 2.0
        order = sorted((1, 2, 3), key=lambda k: -sc[k])
        for k in order:
            if m_pray[k]:
                act["prayer"] = k
                break

        # ---- sustain
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        ate = False
        idle = not (m_att[1] or m_att[2] or m_att[3])
        if (hp < EAT_T or (idle and hp < 0.85)) and mask["food"][1]:
            act["food"] = 1
            ate = True
        if hp < KAR_T and mask["karambwan"][1]:
            act["karambwan"] = 1
            ate = True
        drained = (s.magic_level < s.magic_base - 0.005 or s.attack_level < s.attack_base - 0.005
                   or s.strength_level < s.strength_base - 0.005 or s.ranged_level < s.ranged_base - 0.005)
        if m_pot[1] and (hp < 0.3 or (hp < BREW_T and s.potion_6_doses > 0.0)):
            act["potion"] = 1
        elif drained and m_pot[2] and (hp >= BREW_T or s.potion_5_doses <= 0.0):
            act["potion"] = 2
        elif s.prayer < 0.2 and m_pot[6]:
            act["potion"] = 6
        elif s.prayer < 0.2 and m_pot[2]:
            act["potion"] = 2
        elif m_pot[4] and f.strength_relative < 0.93:
            act["potion"] = 4
        elif m_pot[3] and f.attack_relative < 0.93:
            act["potion"] = 3
        elif m_pot[5] and f.ranged_relative < 0.93:
            act["potion"] = 5

        self.ate_last = ate
        self.brewed_last = act.get("potion") == 1
        # ---- approach
        if mask["bounty"][3]:
            act["bounty"] = 3
        o_frozen = o.frozen_ticks * 32.0
        magic_ok = m_att[1] and (m_mage[1] or m_mage[2])
        if magic_ok:
            self.mage_closed = 0
        elif de <= 10.0:
            self.mage_closed += 1
        caster = self.mage_closed < 6 and s.on_ancients > 0.5 and (s.ice_barrage_casts > 0.0 or s.blood_barrage_casts > 0.0) and view.kit.has_magic_set > 0.5
        magic_possible = caster and de <= 10
        swung = self.prev_nta2 <= 0.0 and nta > 0.0 and not ate
        if swung and self.cast_sent:
            self.cast_out = True
            self.cast_sent = False
            self.faking = False
        self.ate_prev = self.ate_flag
        self.ate_flag = ate
        self.prev_nta2 = nta
        if mask["walk"][9] and ((dist > 8 and not caster) or de > 10.0) and not magic_ok:
            act["walk"] = 9
            return act
        # ---- farcast: a frozen opponent's bow reaches 7 tiles, a spell 10
        if o_frozen <= 0:
            self.far_fail = 0
            self.prev_de = 0.0
        mdps = f.my_melee_hit_chance * f.my_melee_max_hit / 2.0 if view.kit.has_melee_set > 0.5 else 0.0
        gdps = f.my_magic_hit_chance * f.my_magic_max_hit / 3.0
        far_good = s.defence_base < 0.5 or gdps >= FAR_RATIO * mdps
        if FARCAST and far_good and caster and (o_frozen >= 5 or (o_frozen >= 1 and 7.05 <= de <= 10.0)) and s.frozen_ticks <= 0.0 and self.far_fail < 6:
            if self.cast_wait > 0 and not swung:
                self.cast_wait -= 1
                self.cur = (1, 0)
                self.hold = 2
                return act
            self.cast_wait = 0
            if de < 7.05 or de > 10.0:
                sg = self.far_sign if de < 7.05 else -self.far_sign
                ax, ay = -dxx * sg, -dyy * sg
                if abs(ax) > 2.4 * abs(ay):
                    w = 3 if ax > 0 else 7
                elif abs(ay) > 2.4 * abs(ax):
                    w = 1 if ay > 0 else 5
                elif ax > 0:
                    w = 2 if ay > 0 else 4
                else:
                    w = 8 if ay > 0 else 6
                if self.far_moved:
                    grew = de > self.prev_de + 0.3
                    if (de < 7.05) and not grew and self.far_last_away:
                        self.far_fail += 1
                        if self.far_fail == 2:
                            self.far_sign = -self.far_sign
                self.prev_de = de
                self.far_moved = True
                self.far_last_away = de < 7.05
                if mask["walk"][w]:
                    act["walk"] = w
                    self.cur = None
                    return act
            else:
                self.far_moved = False
                if magic_ok:
                    act["attack"] = 1
                    act["mage"] = 2 if (m_mage[2] and (hp < 0.95 or not m_mage[1])) else 1
                    self.pending = (my_w == 1, opp_pray == 1)
                    self.cast_wait = 4
                self.cur = (1, 0)
                self.hold = 2
                return act
        else:
            self.cast_wait = 0
            self.far_moved = False
        far_ok = m_att[2] or magic_possible
        # step away from a frozen melee fighter: it cannot reach, and this side shoots or casts
        if (o_frozen >= 4 and dist <= 1.5 and s.frozen_ticks <= 0.0 and mask["walk"][11] and far_ok
                and (opp_w == 3 or self.last_style == 3) and self.kite_cd <= 0):
            act["walk"] = 11
            self.cur = None
            self.kite_cd = 3
            return act
        self.kite_cd -= 1
        no_melee = o_frozen >= 2 and not beside and far_ok
        cur = self.cur
        if cur is not None:
            if cur[0] == 3 and (not m_att[3] or no_melee or not m_melee[cur[1]]):
                cur = None
            elif cur[0] == 2 and not m_att[2]:
                cur = None
            elif cur[0] == 1 and not magic_possible:
                cur = None
        if swung or cur is None or self.hold <= 0:
            ms_ticks = max(1.0, round(self.speed[3] / 2.0 + 0.01))
            rs_ticks = max(1.0, round(self.speed[2] / 2.0 + 0.01))
            cands = []
            if magic_ok or (magic_possible and nta > 0.0):
                cands.append((1, 0, f.my_magic_hit_chance * f.my_magic_max_hit / 3.0 * (ICE_BONUS if o_frozen <= 0 and f.opp_freeze_immunity <= 0 else 1.0)))
            if m_att[2]:
                cands.append((2, 0, f.my_ranged_hit_chance * f.my_ranged_max_hit / rs_ticks * (1.0 if de <= 7.0 else 0.6)))
            if m_att[3] and not no_melee:
                base = f.my_melee_hit_chance * f.my_melee_max_hit / ms_ticks
                reach = 1.0 if beside else 0.8 if dist <= 2 else 0.5 if dist <= 4 else 0.3
                if m_melee[1]:
                    cands.append((3, 1, base * reach))
                if beside or dist <= 2:
                    if SPEC_ALWAYS or s.special_energy >= 0.99 or o.hitpoints <= 0.7:
                        for k in SPEC_ORDER:
                            if m_melee[k]:
                                cands.append((3, k, base * reach * SPEC_MULT[k]))
                                break
            best, best_v = None, -1.0
            for a, k, v in cands:
                key = (my_w == 1, opp_pray == 1) if a == 1 else (True, opp_pray == a)
                st = self.pst.get(key)
                pr = PRIOR_PROT[key]
                p = (st[0] + pr * 2.0) / (st[1] + 2.0) if st else pr
                v = v * (1.0 - 0.4 * p) + 1e-6
                if v > best_v:
                    best, best_v = (a, k), v
            cur = best
            self.hold = 4
        else:
            self.hold -= 1
        self.cur = cur
        if cur:
            a, k = cur
            if a == 1:
                if magic_ok:
                    act["attack"] = 1
                    freezable = o_frozen <= 1 and f.opp_freeze_immunity <= 0.0
                    act["mage"] = 2 if (m_mage[2] and ((hp < 0.8 and not freezable) or not m_mage[1])) else 1
                    if not m_mage[act["mage"]]:
                        act["mage"] = 1 if m_mage[1] else 2
                    self.pending = (my_w == 1, opp_pray == 1)
                    self.cast_out = False
                    self.cast_sent = True
                elif FAKE and self.cast_out and not ate and not self.ate_prev and my_w == 1 or (FAKE and self.cast_out and not ate and not self.ate_prev and self.faking):
                    # between casts: show a weapon, so a prayer that follows the weapon leaves the next cast open
                    if beside and m_att[3] and m_melee[1]:
                        act["attack"] = 3
                        act["melee"] = 1
                        self.faking = True
                    elif de <= 6.5 and m_att[2] and not beside:
                        act["attack"] = 2
                        self.faking = True
            else:
                self.cast_out = False
                self.faking = False
                act["attack"] = a
                if a == 3:
                    act["melee"] = k
                self.pending = (my_w == a, opp_pray == a)
        return act

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            try:
                s, mask = view.self, view.mask
                act = {"prayer": 3 if mask["prayer"][3] else 0}
                if s.hitpoints < 0.6 * s.max_hitpoints and mask["food"][1]:
                    act["food"] = 1
                if view.bounty.opp_distance * 96 > 7 and mask["walk"][9]:
                    act["walk"] = 9
                    return act
                for attack, head, kind in ((3, "melee", 1), (2, None, 0), (1, "mage", 1)):
                    if mask["attack"][attack] and (head is None or mask[head][kind]):
                        act["attack"] = attack
                        if head:
                            act[head] = kind
                        break
                return act
            except Exception:
                return {}
