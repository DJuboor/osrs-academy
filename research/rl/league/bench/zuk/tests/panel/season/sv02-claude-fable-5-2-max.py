"""Inferno bot: per-tick prayer flicking by each monster's swing clock, target priority, glyph cover on Zuk."""

KN = ('zuk', 'mejjak', 'hurkot', 'jad', 'zek', 'xil', 'imkot', 'ak', 'akrek_mej', 'akrek_xil', 'akrek_ket', 'mejrah', 'nib')
SIZE = {'zuk': 7, 'mejjak': 1, 'hurkot': 1, 'jad': 5, 'zek': 4, 'xil': 3, 'imkot': 4, 'ak': 3, 'akrek_mej': 1,
        'akrek_xil': 1, 'akrek_ket': 1, 'mejrah': 2, 'nib': 1}
WAYS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4, (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}
PRIO = {'zek': 1, 'xil': 2, 'imkot': 3, 'mejrah': 0.4, 'ak': 5, 'akrek_mej': 0.2, 'akrek_xil': 0.25, 'akrek_ket': 0.3,
        'hurkot': 0, 'jad': 8, 'nib': 9, 'mejjak': 10, 'zuk': 11}
NIB_YOU = 9
AK_PRE_MAX = 20
GREEDY = True
AKMODEL = False
SIDESTEP = True
PRESTYLE = True
PERIOD = {'nib': 4, 'mejrah': 3, 'ak': 6, 'akrek_mej': 4, 'akrek_xil': 4, 'akrek_ket': 4, 'imkot': 4, 'xil': 4, 'zek': 4,
          'jad': 8, 'hurkot': 4}
HPMAX = {'nib': 10, 'mejrah': 25, 'ak': 40, 'akrek_mej': 15, 'akrek_xil': 15, 'akrek_ket': 15, 'imkot': 75, 'xil': 125,
         'zek': 220, 'jad': 350, 'hurkot': 90}


W = {'xil': 46, 'xil_m': 19, 'zek': 70, 'zek_m': 52, 'mejrah': 19, 'akrek': 18, 'ak': 29, 'imkot': 45, 'hurkot': 18, 'nib': 0}
AK_EARLY = False
HOME = (-7, -1)


def threat_of(m):
    kind = m['kind']
    if kind == 'xil':
        return (0, W['xil_m']) if m['adj'] else (1, W['xil'])
    if kind == 'zek':
        return (0, W['zek_m']) if m['adj'] else (2, W['zek'])
    if kind == 'mejrah':
        return (1, W['mejrah'])
    if kind == 'akrek_mej':
        return (2, W['akrek'])
    if kind == 'akrek_xil':
        return (1, W['akrek'])
    if kind == 'ak':
        return (3, W['ak'])
    if kind == 'imkot':
        return (0, W['imkot']) if m['gap'] <= 2 else None
    if kind == 'akrek_ket':
        return (0, W['akrek']) if m['gap'] <= 2 else None
    if kind == 'hurkot':
        return (0, W['hurkot']) if m['gap'] <= 2 else None
    if kind == 'nib':
        return (0, W['nib']) if m['gap'] <= 2 and W['nib'] > 0 else None
    return None


def unprot(ths, skip):
    tot = 0.0
    for t in range(12):
        w = [0.0, 0.0, 0.0]
        flex = 0.0
        any_ = False
        for i, (st, wt, nxt, per) in enumerate(ths):
            if i == skip or t < nxt or (t - nxt) % per:
                continue
            any_ = True
            if st == 3:
                flex += wt
            else:
                w[st] += wt
        if not any_:
            continue
        if flex:
            if AKMODEL:
                if w[1] > 0 or w[2] > 0:
                    if w[1] >= w[2]:
                        w[2] += flex
                    else:
                        w[1] += flex
                else:
                    w[1] += flex
            elif w[1] >= w[2]:
                w[1] += flex
            else:
                w[2] += flex
        tot += w[0] + w[1] + w[2] - max(w)
    return tot


def greedy_target(mobs):
    ths, ms = [], []
    for m in mobs:
        if not m['you'] or m['kind'] in ('zuk', 'mejjak', 'jad'):
            continue
        th = threat_of(m)
        if th is None:
            continue
        ths.append((th[0], th[1], m['nxt'], PERIOD.get(m['kind'], 4)))
        ms.append(m)
    if len(ths) < 2:
        return None
    base = unprot(ths, -1)
    if base <= 0:
        return None
    best, bs = None, 0.0
    for i, m in enumerate(ms):
        gain = base - unprot(ths, i)
        sc = gain / (m['hp'] * HPMAX.get(m['kind'], 50) + 4.0)
        if sc > bs:
            best, bs = m, sc
    return best
WAVE_WEAPON = 2   # 1 crossbow, 2 blowpipe
ZUK_WEAPON = 1
BREW_AT = 0.6


def sign(x):
    return (x > 0) - (x < 0)


class Bot:
    def __init__(self):
        self.hist = [-1, -1, -1, -1]
        self.prev = {}
        self.jspeed1 = None
        self.wave = -1

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            try:
                return self._fallback(view)
            except Exception:
                return {}

    def _fallback(self, view):
        s, n, mask = view.self, view.npcs, view.mask
        act = {}
        if s.protect_magic < 0.5 and mask["prayer"][3]:
            act["prayer"] = 3
        if s.hitpoints < 0.5 and mask["consume"][1]:
            act["consume"] = 1
        up = [k for k in range(1, 11) if n["npc%d_present" % k] > 0.5]
        if up:
            t = min(up, key=lambda k: n["npc%d_distance" % k])
            if mask["attack"][t]:
                act["attack"] = t
        return act

    def _step(self, view):
        s, n, z, f, mask = view.self, view.npcs, view.zuk, view.fight, view.mask
        act = {}
        wave = int(round(f.wave * 69))
        if wave != self.wave:
            self.wave = wave
            self.jspeed1 = None
            self.prev = {}
        cur = 0 if s.protect_melee > .5 else 1 if s.protect_missiles > .5 else 2 if s.protect_magic > .5 else -1
        self.hist.append(cur)
        if len(self.hist) > 16:
            del self.hist[:8]
        hp = s.hitpoints
        zuk_up = z.present > 0.5

        mobs = []
        prev = {}
        for k in range(1, 11):
            p = "npc%d_" % k
            if n[p + "present"] < 0.5:
                continue
            kind = 'nib'
            for name in KN:
                if n[p + name] > 0.5:
                    kind = name
                    break
            m = {
                'k': k, 'kind': kind, 'hp': n[p + "hitpoints"], 'dx': int(round(n[p + "dx"] * 16)),
                'dy': int(round(n[p + "dy"] * 16)), 'dist': int(round(n[p + "distance"] * 16)),
                'you': n[p + "attacking_you"] > .5, 'glyph': n[p + "attacking_glyph"] > .5,
                'healing': n[p + "healing"] > .5,
                'style': 0 if n[p + "swing_melee"] > .5 else 1 if n[p + "swing_ranged"] > .5 else 2 if n[p + "swing_magic"] > .5 else -1,
                'nxt': int(round(n[p + "next_attack"] * 8)),
            }
            sz = SIZE[kind]
            gx = max(m['dx'], -(m['dx'] + sz - 1), 0)
            gy = max(m['dy'], -(m['dy'] + sz - 1), 0)
            m['gap'] = max(gx, gy)
            m['sx'] = 1 if m['dx'] >= 1 else (-1 if m['dx'] + sz - 1 <= -1 else 0)
            m['sy'] = 1 if m['dy'] >= 1 else (-1 if m['dy'] + sz - 1 <= -1 else 0)
            m['adj'] = (gx == 1 and gy == 0) or (gx == 0 and gy == 1)
            mobs.append(m)
            prev[k] = (kind, m['nxt'])
            if kind == 'jad':
                pk = self.prev.get(k)
                if pk and pk[0] == 'jad' and m['nxt'] > pk[1]:
                    if self.jspeed1 is None or m['nxt'] > self.jspeed1:
                        self.jspeed1 = m['nxt']
        self.prev = prev

        # ---- prayer ----
        need = [0.0, 0.0, 0.0]
        h3 = self.hist[-4]
        ak_pre = False
        for m in mobs:
            kind = m['kind']
            if kind in ('zuk', 'mejjak') or not m['you']:
                continue
            nxt = m['nxt']
            if kind == 'jad':
                if self.jspeed1 is not None and m['style'] >= 0 and nxt == max(self.jspeed1 - 3, 0):
                    need[m['style']] += 113
                elif self.jspeed1 is None and m['style'] >= 0:
                    need[m['style']] += 50
                continue
            if kind == 'ak':
                if nxt == 0:
                    if h3 == 1:
                        need[2] += W['ak']
                    elif h3 == 2:
                        need[1] += W['ak']
                    else:
                        need[2] += W['ak'] * 0.5
                elif nxt == 4:
                    ak_pre = True
                continue
            if nxt > 0:
                continue
            th = threat_of(m)
            if th is None or (th[0] == 0 and m['gap'] > 1):
                continue
            need[th[0]] += th[1]
        best = max(range(3), key=lambda i: need[i])
        if ak_pre and need[best] < AK_PRE_MAX:
            want = 2 if need[2] > need[1] else 1
            if PRESTYLE and need[1] == need[2]:
                # what else swings with the Ak four ticks on: make the Ak use that style
                f1 = f2 = 0
                for m in mobs:
                    if not m['you'] or m['kind'] in ('ak', 'jad', 'zuk', 'mejjak'):
                        continue
                    per = PERIOD.get(m['kind'], 4)
                    if m['nxt'] <= 4 and (4 - m['nxt']) % per == 0:
                        th = threat_of(m)
                        if th and th[0] == 1:
                            f1 += th[1]
                        elif th and th[0] == 2:
                            f2 += th[1]
                if f1 > f2:
                    want = 2
        elif need[best] > 0:
            want = best
        else:
            want = -1
        if want >= 0:
            if cur != want and mask["prayer"][want + 1]:
                act["prayer"] = want + 1
        elif cur >= 0:
            act["prayer"] = 4
        if s.rigour_on < 0.5 and mask["boost"][1]:
            act["boost"] = 1

        # ---- supplies ----
        brews = s.brew_doses * 48
        if hp < BREW_AT and mask["consume"][1]:
            act["consume"] = 1
        elif (s.prayer < 0.25 or (s.ranged < 0.93 and hp >= BREW_AT)) and mask["consume"][2]:
            act["consume"] = 2
        elif s.ranged <= 1.02 and s.ranged >= 0.99 and hp >= 0.7 and mask["consume"][3] and mobs and \
                (zuk_up or s.boost_doses * 8 > 0.5):
            act["consume"] = 3

        # ---- weapon ----
        wantw = ZUK_WEAPON if zuk_up else WAVE_WEAPON
        piped = s.blowpipe > 0.5
        if wantw == 2 and not piped and mask["weapon"][2]:
            act["weapon"] = 2
        elif wantw == 1 and piped and mask["weapon"][1]:
            act["weapon"] = 1

        # ---- target ----
        target = 0
        if zuk_up:
            target = self.zuk_phase(view, mobs, act)
        else:
            cands = [m for m in mobs if m['kind'] != 'zuk']
            if cands:
                has_zek = any(m['kind'] == 'zek' for m in cands)

                def key(m):
                    pr = PRIO.get(m['kind'], 9)
                    if m['kind'] == 'hurkot' and not m['healing']:
                        pr = 0.5
                    if m['kind'] == 'nib' and m['you']:
                        pr = NIB_YOU
                    if AK_EARLY and m['kind'] == 'ak' and not has_zek:
                        pr = 0.45
                    return (pr, m['hp'], m['dist'])
                target = min(cands, key=key)['k']
                if GREEDY and wave < 67:
                    g = greedy_target(cands)
                    if g is not None:
                        target = g['k']
        if HOME is not None and not mobs and not zuk_up:
            ddx = HOME[0] - int(round(s.dx * 32))
            ddy = HOME[1] - int(round(s.dy * 32))
            if ddx or ddy:
                mx = sign(ddx) if abs(ddx) >= 2 else 0
                my = sign(ddy) if abs(ddy) >= 2 else 0
                if (mx, my) != (0, 0):
                    act["move"] = WAYS[(mx, my)]
                else:
                    w = WAYS[(sign(ddx), sign(ddy))]
                    if mask["tile"][w]:
                        act["tile"] = w
        if SIDESTEP and not zuk_up and "move" not in act and "tile" not in act:
            for m in mobs:
                if m['kind'] == 'imkot' and m['you'] and m['adj'] and m['nxt'] == 1:
                    clash = False
                    for o in mobs:
                        if o is m or not o['you'] or o['nxt'] != 1:
                            continue
                        th = threat_of(o)
                        if th and th[0] != 0 and th[1] >= 18:
                            clash = True
                    if clash:
                        w = WAYS.get((-m['sx'], -m['sy']))
                        if w and mask["tile"][w]:
                            act["tile"] = w
                    break
        if "move" not in act and "tile" not in act and target and mask["attack"][target]:
            act["attack"] = target
        return act

    def zuk_phase(self, view, mobs, act):
        s, z, mask = view.self, view.zuk, view.mask
        gp = z.glyph_present > 0.5
        target = 0
        zk = 0
        for m in mobs:
            if m['kind'] == 'zuk':
                zk = m['k']
        if gp:
            gdy = int(round(z.glyph_dy * 16))
            bdx = int(round(z.blast_glyph_dx * 16))
            dt = int(round(z.ticks_to_blast * 10))
            needx = 0 if -3 <= bdx <= 1 else (bdx - 1 if bdx > 1 else bdx + 3)
            needy = 0 if 2 <= gdy <= 4 else (gdy - 2 if gdy > 4 else gdy - 4)
            need = max(abs(needx), abs(needy))
            far = gdy > 6
            if need > 0 and (far or dt - 2 <= need):
                # walk to the cover the blast will read
                tx = needx
                ty = needy if not far else gdy - 2
                if far:
                    # head for the glyph's cover centre
                    tx = int(round(z.glyph_dx * 16)) + 1
                mx = sign(tx) if abs(tx) >= 2 else 0
                my = sign(ty) if abs(ty) >= 2 else 0
                if (mx, my) != (0, 0) and mask["move"][WAYS[(mx, my)]]:
                    act["move"] = WAYS[(mx, my)]
                else:
                    w = WAYS.get((sign(tx), sign(ty)))
                    if w and mask["tile"][w]:
                        act["tile"] = w
                    elif sign(tx) and mask["tile"][WAYS[(sign(tx), 0)]]:
                        act["tile"] = WAYS[(sign(tx), 0)]
                    elif sign(ty) and mask["tile"][WAYS[(0, sign(ty))]]:
                        act["tile"] = WAYS[(0, sign(ty))]
                return 0
        # targets: healers still healing, jad, the set, zuk
        def key(m):
            kind = m['kind']
            if kind == 'mejjak':
                return (0 if m['healing'] else 20, m['dist'])
            if kind == 'hurkot':
                return (1 if m['healing'] else 6, m['dist'])
            if kind == 'jad':
                return (2, m['dist'])
            if kind == 'zek':
                return (3, m['dist'])
            if kind == 'xil':
                return (4, m['dist'])
            if kind == 'zuk':
                return (10, 0)
            return (5, m['dist'])
        if mobs:
            target = min(mobs, key=key)['k']
        return target or zk
