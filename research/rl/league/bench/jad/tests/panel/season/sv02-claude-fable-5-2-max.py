"""jad: the Fight Cave, wave 1 through TzTok-Jad, in the 2009 ranged kit.

Waves: the overhead against the worst style that can land (magic while a Ket-Zek stands, else missiles / melee by what
is in reach), the monsters the overhead does not cover killed first, supplies drunk between waves where they can be.
Jad: the overhead his swing names, read as it lands; protect from melee between his swings while his healers fight the
player; each healer tagged once."""

import math

PREPOS = True
STANDOFF = 5
GAP_WALK = 12
KILL_TICKS = {"tz_kih": 4, "tz_kek": 14, "tz_kek_small": 4, "tok_xil": 10, "yt_mejkot": 20, "ket_zek": 38, "jad": 60, "yt_hurkot": 12}
KINDS = ("jad", "yt_hurkot", "ket_zek", "yt_mejkot", "tok_xil", "tz_kek", "tz_kek_small", "tz_kih")
SIZE = {"jad": 5, "yt_hurkot": 1, "ket_zek": 5, "yt_mejkot": 4, "tok_xil": 3, "tz_kek": 2, "tz_kek_small": 1, "tz_kih": 1}
MAXHIT = {"jad": 97, "yt_hurkot": 14, "ket_zek": 49, "yt_mejkot": 25, "tok_xil": 13, "tz_kek": 7, "tz_kek_small": 4, "tz_kih": 4}
NPC_COLS = [(f"npc{k}_present", [f"npc{k}_{c}" for c in KINDS], f"npc{k}_hitpoints", f"npc{k}_dx", f"npc{k}_dy",
             f"npc{k}_distance", f"npc{k}_attacking_you", f"npc{k}_distracted") for k in range(1, 9)]
PCOL = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}
RING = [(0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1)]
OPEN = ["n_open", "ne_open", "e_open", "se_open", "s_open", "sw_open", "w_open", "nw_open"]
TURNS = [0, 1, -1, 2, -2, 3, -3, 4]
STALL = 1
HEAL_CHASE = 1
SPOTS = [(-24, 12), (-4, -4), (-27, -23), (14, -11), (-2, -22)]
CYCLE = [3, 2, 1, 0, 2, 3, 4, 0, 1, 3, 2, 4, 0, 1, 4]
WAVE_KINDS = [("tz_kih", 0), ("tz_kek", 2), ("tok_xil", 6), ("yt_mejkot", 14), ("ket_zek", 30), ("jad", 62)]


def wave_kinds(w):
    """Wave w's monsters (0 the first), strongest first."""
    out = []
    count = w
    for kind, worth in reversed(WAVE_KINDS):
        if count >= worth:
            if count > worth * 2:
                out.append(kind)
                count -= worth + 1
            out.append(kind)
            count -= worth + 1
    return out


class Bot:
    LOG = []

    def __init__(self):
        self.t = 0
        self.info = {}
        Bot.LOG.append(self.info)
        self.last_jad_style = 3
        self.pos = None
        self.stall = 0
        self.manual = 0
        self.turn = 0
        self.moved = False
        self.only_near = 0
        self.sig = None
        self.rots = list(range(15))
        self.had_mobs = False
        self.fought = 0
        self.stand = None
        self.stand_for = -1
        self.far = False
        self.manual_gap = 0
        self.last = None
        self.drank_at = -9
        self.same = 0
        self.ban = {}

    @staticmethod
    def stand_point(rot, w, pos):
        """Where to wait for wave w (0 the first): the place its monsters are all shot from soonest (each walks in from
        its spawn; the strongest is shot from its spawn's side while the rest arrive), off every spawn's side."""
        kinds = wave_kinds(w)
        if not kinds:
            return None
        spawns = [(kinds[k], SPOTS[CYCLE[(rot + w + k) % 15]]) for k in range(len(kinds))]
        cands = []
        for kd, (sx, sy) in spawns:
            sz = SIZE[kd]
            cx, cy = sx + (sz >> 1), sy + (sz >> 1)
            dist = (sz >> 1) + STANDOFF
            for ang in range(16):
                a = ang * math.pi / 8
                cands.append((round(cx + dist * math.cos(a)), round(cy + dist * math.sin(a))))
        xs = [q[1][0] for q in spawns] + [pos[0]]
        ys = [q[1][1] for q in spawns] + [pos[1]]
        for x in range(min(xs), max(xs) + 1, 3):
            for y in range(min(ys), max(ys) + 1, 3):
                cands.append((x, y))
        best = None
        for x, y in cands:
            if not (-30 <= x <= 30 and -30 <= y <= 30):
                continue
            ok = True
            arr = []
            for kd, (qx, qy) in spawns:
                q = SIZE[kd]
                gx = 0 if qx <= x <= qx + q - 1 else (qx - x if x < qx else x - qx - q + 1)
                gy = 0 if qy <= y <= qy + q - 1 else (qy - y if y < qy else y - qy - q + 1)
                if max(gx, gy) < 3:
                    ok = False
                    break
                h = q >> 1
                d = math.hypot(qx + h - x, qy + h - y) - (h + 7)
                if kd in ("tok_xil", "ket_zek", "jad"):
                    # it stops where it can shoot (15 tiles): the rest of the way is the player's walk
                    d = d if d <= 0 else (d * 0.5 + 4 if d > 8 else d)
                else:
                    d = d * 0.5 if d > 0 else d
                arr.append((max(0.0, d), KILL_TICKS[kd]))
            if not ok:
                continue
            late = max(0.0, max(abs(x - pos[0]), abs(y - pos[1])) - GAP_WALK)
            arr.sort()
            t = 0.0
            for a_i, k_i in arr:
                t = max(t, a_i + late) + k_i
            cost = t + 0.02 * math.hypot(x + 2, y + 2) + 0.01 * math.hypot(x - pos[0], y - pos[1])
            if best is None or cost < best[0]:
                best = (cost, (x, y))
        return best[1] if best else None

    @staticmethod
    def in_range(m):
        sz = SIZE[m[1]]
        h = sz >> 1
        cx, cy = m[3] + h, m[4] + h
        return cx * cx + cy * cy <= (h + 7) * (h + 7)

    def step(self, view):
        try:
            return self._step(view)
        except Exception:
            return self._fallback(view)

    def _fallback(self, view):
        """A plain, safe answer should the step above ever raise: the overhead for what is up, the nearest attacked."""
        act = {}
        try:
            s, n, tg, mask = view.self, view.npcs, view.telegraph, view.mask
            up = [k for k in range(1, 9) if n[f"npc{k}_present"] > 0.5]
            if tg.jad_present > 0.5:
                overhead = 2 if tg.jad_ranged > 0.5 else 3 if tg.jad_magic > 0.5 else 1 if tg.jad_melee > 0.5 else 0
                target = next((k for k in up if n[f"npc{k}_jad"] > 0.5), 0)
            else:
                overhead = 3 if any(n[f"npc{k}_ket_zek"] > 0.5 for k in up) else 2
                target = min(up, key=lambda k: n[f"npc{k}_distance"], default=0)
            if overhead and s[PCOL[overhead]] < 0.5 and mask["prayer"][overhead]:
                act["prayer"] = overhead
            if s.hitpoints < 0.5 and mask["consume"][2]:
                act["consume"] = 2
            elif s.prayer < 0.3 and mask["consume"][3]:
                act["consume"] = 3
            if target and mask["attack"][target]:
                act["attack"] = target
        except Exception:
            pass
        return act

    def _step(self, view):
        self.t += 1
        s, n, tg, f, mask = view.self, view.npcs, view.telegraph, view.fight, view.mask
        hp = s.hitpoints * 99.0
        pray = s.prayer * 99.0
        rng = s.ranged * 99.0
        brews = round(s.brew_doses * 40)
        restores = round(s.restore_doses * 80)
        boosts = round(s.boost_doses * 16)
        wave = round(f.wave * 63)
        act = {}

        mobs = []
        for k, (cp, ck, chp, cdx, cdy, cdist, catt, cdis) in enumerate(NPC_COLS, 1):
            if n[cp] > 0.5:
                kind = "tz_kih"
                for name, c in zip(KINDS, ck):
                    if n[c] > 0.5:
                        kind = name
                        break
                dx = round(n[cdx] * 16)
                dy = round(n[cdy] * 16)
                sz = SIZE[kind]
                # melee reach: the player's tile beside the monster's square
                near = (-sz <= dx <= 1) and (-sz <= dy <= 1)
                # distance from the player's tile to the monster's square
                gx = 0 if -sz < dx <= 0 else (dx if dx > 0 else -dx - sz + 1)
                gy = 0 if -sz < dy <= 0 else (dy if dy > 0 else -dy - sz + 1)
                gap = max(gx, gy)
                mobs.append((k, kind, n[chp], dx, dy, gap, near, n[catt] > 0.5, n[cdis] > 0.5))

        jad_up = tg.jad_present > 0.5
        ppos = (round(s.dx * 32), round(s.dy * 32))
        if mobs:
            if not self.had_mobs and len(self.rots) > 1:
                kinds = wave_kinds(wave - 1)
                if len(kinds) == len(mobs):
                    seen = []
                    for m in mobs:
                        ax, ay = ppos[0] + m[3], ppos[1] + m[4]
                        sp = min(range(5), key=lambda j: max(abs(SPOTS[j][0] - ax), abs(SPOTS[j][1] - ay)))
                        if max(abs(SPOTS[sp][0] - ax), abs(SPOTS[sp][1] - ay)) > 3:
                            seen = None
                            break
                        seen.append((m[1], sp))
                    if seen is not None:
                        seen.sort()
                        keep = [r for r in self.rots
                                if sorted((kinds[k], CYCLE[(r + wave - 1 + k) % 15]) for k in range(len(kinds))) == seen]
                        if keep:
                            self.rots = keep
            self.had_mobs = True
            self.fought = wave
        else:
            self.had_mobs = False
        cur = 1 if s.protect_melee > 0.5 else 2 if s.protect_missiles > 0.5 else 3 if s.protect_magic > 0.5 else 0
        overhead = 0
        target = 0
        danger = 0.0

        if jad_up:
            style = 2 if tg.jad_ranged > 0.5 else 3 if tg.jad_magic > 0.5 else 1 if tg.jad_melee > 0.5 else 0
            land = round(tg.ticks_to_land * 8)
            fighting = [m for m in mobs if m[1] == "yt_hurkot" and m[8] and m[5] <= 2]
            others = [m for m in mobs if m[1] not in ("jad", "yt_hurkot")]
            if style:
                self.last_jad_style = style
                if fighting and land > 1 and style != 1:
                    overhead = 1
                else:
                    overhead = style
            else:
                overhead = 1 if fighting else (cur or self.last_jad_style)
            danger = 14.0 * len(fighting) if overhead != 1 else 0.0
            jad = next((m for m in mobs if m[1] == "jad"), None)
            fresh = [m for m in mobs if m[1] == "yt_hurkot" and not m[8]]
            pick = None
            if fresh and jad:
                # only the healers at Jad heal him: tag those in reach, walk to them only when several heal out of reach
                jx, jy = jad[3], jad[4]
                healing = [m for m in fresh if -2 <= m[3] - jx <= 6 and -2 <= m[4] - jy <= 6]
                inr = [m for m in healing if self.in_range(m)]
                if inr:
                    pick = min(inr, key=lambda m: m[5])
                elif len(healing) >= HEAL_CHASE:
                    pick = min(healing, key=lambda m: m[5])
            elif fresh:
                pick = min(fresh, key=lambda m: m[5])
            if pick is not None:
                target = pick[0]
            elif jad:
                target = jad[0]
            elif mobs:
                target = min(mobs, key=lambda m: m[5])[0]
        elif mobs:
            magic = 49.0 if any(m[1] == "ket_zek" for m in mobs) else 0.0
            missiles = 13.0 * sum(1 for m in mobs if m[1] == "tok_xil")
            melee = 0.0
            close = False
            for m in mobs:
                if m[1] in ("yt_mejkot", "tz_kek", "tz_kek_small", "tz_kih"):
                    if m[5] <= 1:
                        melee += MAXHIT[m[1]] + (6 if m[1] == "tz_kih" else 0)
                    if m[5] <= 3:
                        close = True
            if magic > 0:
                overhead = 3
            elif melee > 0 and melee >= missiles:
                overhead = 1
            elif missiles > 0:
                overhead = 2
            elif close:
                overhead = 1
            else:
                overhead = 4 if cur else 0
            danger = (magic if overhead != 3 else 0) + (missiles if overhead != 2 else 0) + (melee if overhead != 1 else 0)
            if any(m[1] == "ket_zek" and m[5] <= 2 for m in mobs):
                danger += 49.0

            # the target: what the overhead does not cover first, the quickest to kill among it
            def rank(m):
                k, kind, mhp, dx, dy, gap, near, att, dis = m
                if kind == "tz_kih":
                    cls = 0 if gap <= 8 else 4
                elif kind == "tok_xil":
                    cls = 1 if overhead != 2 else 5
                elif kind == "yt_mejkot":
                    cls = (1 if gap <= 2 else 3) if overhead != 1 else 5
                elif kind in ("tz_kek", "tz_kek_small"):
                    cls = (2 if gap <= 2 else 3) if overhead != 1 else 5
                else:
                    cls = 6 if overhead == 3 else 1
                return (cls, gap)
            pool = mobs
            if self.ban:
                px, py = round(s.dx * 32), round(s.dy * 32)
                ok = [m for m in pool if self.ban.get((m[1], px + m[3], py + m[4]), 0) < self.t]
                if ok:
                    pool = ok
                else:
                    self.ban = {}
            # shoot what is in reach before walking anywhere; with nothing in reach, the nearest
            inr = [m for m in pool if self.in_range(m)]
            if inr:
                pool = inr
                best = min(pool, key=rank)
            else:
                best = min(pool, key=lambda m: m[5])
            # hold the last target while nothing of a better class is up (no flip-flop as the gaps change)
            px, py = round(s.dx * 32), round(s.dy * 32)
            if self.last is not None:
                lk, lx, ly = self.last
                prev = [m for m in pool if m[1] == lk and abs(px + m[3] - lx) <= 1 and abs(py + m[4] - ly) <= 1]
                if prev:
                    pm = min(prev, key=lambda m: abs(px + m[3] - lx) + abs(py + m[4] - ly))
                    if rank(pm)[0] <= rank(best)[0] and self.in_range(pm):
                        best = pm
            self.last = (best[1], px + best[3], py + best[4])
            target = best[0]
        else:
            overhead = 4 if cur else 0

        if overhead in (1, 2, 3):
            if cur != overhead and mask["prayer"][overhead]:
                act["prayer"] = overhead
        elif overhead == 4:
            act["prayer"] = 4

        # the boost prayer while there is something to shoot
        if mobs:
            if s.boost_on < 0.5 and mask["boost"][1]:
                act["boost"] = 1
        elif s.boost_on > 0.5:
            act["boost"] = 2

        # supplies
        can_brew = bool(mask["consume"][2])
        can_restore = bool(mask["consume"][3])
        can_boost = bool(mask["consume"][4])
        drink = 0
        if mobs:
            floor_hp = max(34.0, danger + 9.0)
            if jad_up:
                floor_hp = max(floor_hp, 50.0)
            if hp <= floor_hp and can_brew:
                drink = 2
            elif pray < 22 and can_restore:
                drink = 3
            elif rng < 86 and can_restore and hp > floor_hp + 10:
                drink = 3
            elif jad_up and can_boost and rng < 104 and hp > 70 and rng >= 99:
                drink = 4
        else:
            want_hp = 80.0 if wave < 30 else 92.0 if wave < 62 else 99.0
            if hp < want_hp and can_brew and brews > 0:
                drink = 2
            elif (rng < 99 or pray < 60) and can_restore:
                drink = 3
            elif can_boost and rng < 100 and (wave >= 55 or boosts > 1):
                drink = 4
        if drink:
            act["consume"] = drink
            self.drank_at = self.t

        # moving: off a big monster's side (a Ket-Zek, a Tok-Xil and Jad melee there), out of the middle spawn between
        # waves, and by hand to a monster the chase stands still on (one blocked on its way here)
        pos = (round(s.dx * 32), round(s.dy * 32))
        tm = next((m for m in mobs if m[0] == target), None)
        if tm is not None and not jad_up:
            sig = (tm[1], round(tm[2] * 1000), tm[3], tm[4], pos)
            if sig == self.sig:
                self.same += 1
                if self.same >= 10 and s.attacking < 0.5 and self.t - self.drank_at > 2:
                    self.same = 0
                    if len(mobs) > 1:
                        self.ban[(tm[1], pos[0] + tm[3], pos[1] + tm[4])] = self.t + 25
                    else:
                        self.manual = 8
                        self.far = False
            else:
                self.sig = sig
                self.same = 0
        if self.moved and pos == self.pos:
            self.turn = (self.turn + 1) % 8
        elif not self.moved:
            self.turn = 0
        self.moved = False
        vec = None
        big = [m for m in mobs if m[1] == "ket_zek" and m[5] <= 1]
        if big and s.frozen_ticks <= 0:
            m = big[0]
            sz = SIZE[m[1]]
            vec = (-(m[3] + (sz - 1) / 2.0), -(m[4] + (sz - 1) / 2.0))
            self.stall = 0
        elif not mobs:
            nxt = wave + 1 if wave == self.fought else wave
            if len(self.rots) == 1 and PREPOS and nxt <= 63:
                if self.stand_for != nxt:
                    self.stand_for = nxt
                    self.stand = self.stand_point(self.rots[0], nxt - 1, pos)
                if self.stand is not None:
                    ddx, ddy = self.stand[0] - pos[0], self.stand[1] - pos[1]
                    if max(abs(ddx), abs(ddy)) >= 2:
                        vec = (float(ddx), float(ddy))
            elif -8 <= pos[0] <= 4 and -8 <= pos[1] <= 4:
                vec = (pos[0] + 2.0 if pos[0] != -2 else 1.0, pos[1] + 2.0 if pos[1] != -2 else 1.0)
            self.stall = 0
            self.manual = 0
        elif tm is not None and (self.manual > 0 or not self.in_range(tm)):
            if pos == self.pos:
                self.stall += 1
            else:
                self.stall = 0
            if self.stall >= STALL and self.manual <= 0 and not self.in_range(tm):
                self.manual = 8
                self.manual_gap = tm[5]
                self.far = True
            if self.manual > 0 and self.far and self.in_range(tm):
                self.manual = 0
            if self.manual > 0:
                self.manual -= 1
                if self.manual == 0 and tm[5] > self.manual_gap - 2 and not jad_up:
                    # no nearer after the walk (a wall between): another target, whose chase the game may path
                    if len(mobs) > len(self.ban) + 1:
                        self.ban[(tm[1], pos[0] + tm[3], pos[1] + tm[4])] = self.t + 40
                    else:
                        self.ban = {}
                sz = SIZE[tm[1]]
                vec = (tm[3] + (sz - 1) / 2.0, tm[4] + (sz - 1) / 2.0)
        else:
            self.stall = 0
            self.manual = 0
        self.pos = pos
        if vec is not None:
            vx, vy = vec
            sx = 0 if abs(vx) * 2 < abs(vy) else (1 if vx > 0 else -1)
            sy = 0 if abs(vy) * 2 < abs(vx) else (1 if vy > 0 else -1)
            if sx == 0 and sy == 0:
                sx = 1
            base = RING.index((sx, sy))
            tr = view.terrain
            pick = 0
            for off in TURNS[self.turn:] + TURNS[:self.turn]:
                d = (base + off) % 8
                if tr[OPEN[d]] > 0.5:
                    pick = d + 1
                    break
            if pick and mask["move"][pick]:
                act["move"] = pick
                self.moved = True
        if "move" not in act and target and mask["attack"][target]:
            act["attack"] = target

        i = self.info
        if not mobs:
            i["gap"] = i.get("gap", 0) + 1
        elif tm is not None and not self.in_range(tm):
            i["far"] = i.get("far", 0) + 1
        elif s.attacking < 0.5:
            i["idle"] = i.get("idle", 0) + 1
        if jad_up:
            i["jadt"] = i.get("jadt", 0) + 1
        if drink and mobs:
            i["cdrink"] = i.get("cdrink", 0) + 1
        i["wave"] = wave
        i["hp"] = hp
        i["brews"] = brews
        i["restores"] = restores
        i["boosts"] = boosts
        i["pray"] = pray
        i["t"] = self.t
        return act
