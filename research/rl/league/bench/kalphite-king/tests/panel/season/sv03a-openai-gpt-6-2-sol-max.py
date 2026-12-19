"""Kalphite King team builds and seat controller."""

from base64 import b64decode
from zlib import decompress

# Legal steps and boss footprint tiles in the lair, indexed by x * 64 + y.
_TERRAIN = decompress(b64decode(
    "eNrt1rEJwzAQhWEdHKjVAAKvoiIDZYCAZ1OVMTKDq5ROkaSxJXPi2Rgl7y8Nn04yAts5xthZ6RFe19V8KjwTPyyLsbJIyfv7"
    "vGz8LGI5kvjHXGwcYjD4wvhvtwCMt/r6eJP3TV5btm+Zv7X9gk+gR+frjvMVO79ogObLBfQJ8++zSH5i9zeD91/o6f/Z56na"
    "1fL9Sxvxh4sxxhj7geQIL+vaFq0EcusKoJe+vTR5Ab3r3O95func7/P+HT09/XmeMcZMvQCUVTqs"
))
OPEN_STEPS = _TERRAIN[:4096]
OPEN_TILES = _TERRAIN[4096:]
STEP_OFFSETS = (1, 65, 64, 63, -1, -65, -64, -63)
COMPASS = ((0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1))
LOCAL_TILES = ((0, 0),) + COMPASS
NPC_COLUMNS = 27
RUNE_CROSSBOW = 9185
RUBY_BOLTS = 9242
SARADOMIN_GODSWORD = 11698
BANDOS_GODSWORD = 11696
BUDGET_RANGER = (RUNE_CROSSBOW, 10499, 1712, 2503, 2497, 2491, 6328, 9731, 6131)
KARIL_RANGER = (RUNE_CROSSBOW, 4732, 10499, 6585, 4736, 4738, 7462, 6328, 13736, 6733)
ARMADYL_RANGER = (RUNE_CROSSBOW, 11718, 10499, 6585, 11720, 11722, 7462, 6328, 13736, 6733)
MAX_FIGHTER = (14305, 16303, 14664, 14325, 14335, 14663, 6585, 7462, 17759, 15663)

def kit(stats, gear, pots, food, combo, ammo=(0, 0), familiar="", spec=0):
    worn = ",".join(map(str, gear))
    if spec:
        worn += "/" + str(spec)
    ranged = bool(ammo[0])
    boost = "" if ranged else "26"
    stats_text = ",".join(map(str, stats))
    potion_text = ",".join(map(str, pots))
    return (
        f"stats={stats_text};sets={worn};items=;food=385x{food};combo=3144x{combo};"
        f"pots={potion_text};boosts={boost};eagle={int(ranged)};mystic=0;smite=0;"
        f"ammo={ammo[0]}x{ammo[1]};runes=0;book=modern;quests=;familiar={familiar}"
    )


def sign(n):
    return (n > 0) - (n < 0)


def footprint_gap(x, y, kx, ky):
    return max(0, kx - x, ky - y, x - kx - 4, y - ky - 4)


class Bot:
    def team(self, gold, levels, seats):
        if gold is None:
            stats = (99,) * 7
            # The lead fighter carries extra healing. Two Bandos specials drain the King's Defence.
            tank = kit(stats, MAX_FIGHTER, (1, 1, 1, 0, 12, 8), 2, 1,
                       familiar="yak", spec=SARADOMIN_GODSWORD)
            fighters = [kit(stats, MAX_FIGHTER, (2, 2, 1, 0, 11, 7), 2, 1, familiar="yak", spec=spec)
                        for spec in (BANDOS_GODSWORD, SARADOMIN_GODSWORD, BANDOS_GODSWORD)]
            return [tank, *fighters]
        if gold >= 120_000_000:
            stats = (1, 86, 1, 99, 99, 70, 98)
            return [kit(stats, ARMADYL_RANGER, (0, 0, 2, 2, 12, 7), 3, 1, (RUBY_BOLTS, 560), "yak")] * seats
        if gold >= 30_000_000:
            stats = (1, 70, 1, 99, 99, 60, 24)
            return [kit(stats, KARIL_RANGER, (0, 0, 1, 2, 13, 6), 3, 1, (RUBY_BOLTS, 450), "yak")] * seats
        stats = (1, 40, 1, 87, 99, 44, 1)
        return [kit(stats, BUDGET_RANGER, (0, 0, 1, 2, 13, 7), 2, 1, (RUBY_BOLTS, 198), "tortoise")] * seats

    def __init__(self):
        self.rotation = -1
        self.stance = 0
        self.incendiary = -1
        self.brewed = -20
        # Each mark is (landing tick, minimum x, maximum x, minimum y, maximum y, damage).
        self.zones = []
        self.party = ()
        self.burrowed = False
        self.emerge = None
        self.charge = None
        self.opening = -1

    def track_hazards(self, view, stance, phase, x, y, kx, ky):
        tick, h = view.tick, view.hazard
        old_party = self.party
        layout = view.team.array
        self.party = ((x, y),) + tuple(
            (x + round(float(layout[j+2]) * 16), y + round(float(layout[j+3]) * 16))
            for j in (0, 6, 12) if layout[j]
        )
        zones = [z for z in self.zones if z[0] >= tick]
        if not old_party:
            old_party = self.party
        next_move = self.rotation != phase and self.stance == stance
        if h.burrowed and not self.burrowed:
            ordered = sorted(old_party, key=lambda p: (p[0]-kx-2)**2 + (p[1]-ky-2)**2)
            tx, ty = ordered[0]
            if len(ordered) > 1:
                def fits(p):
                    return sum(
                        (max(abs(x+dx-p[0]), abs(y+dy-p[1])) <= 2)
                        != (round(float(h.array[2*i+1])*99) == 61)
                        for i, (dx, dy) in enumerate(LOCAL_TILES)
                    )
                tx, ty = min(ordered, key=fits)
            zones.append((tick + 6, tx - 2, tx + 2, ty - 2, ty + 2, 61))
            ox, oy = tx - 2, ty - 2
            if 0 <= ox < 60 and 0 <= oy < 60 and all(OPEN_TILES[dx*64+dy] for dx in range(ox,ox+5) for dy in range(oy,oy+5)):
                self.emerge = (ox, oy)
        elif not h.burrowed:
            self.emerge = None
        if stance == 1 and next_move and phase in (1, 5, 7, 8):
            damage = 50 if phase == 7 else 49
            if any(round(float(value) * 99) == damage for value in h.array[1:18:2]):
                centers = old_party
                if phase == 5:
                    # Combust marks only one player. Fit it to the local outline.
                    def mismatches(p):
                        return sum(
                            (abs(x+dx-p[0]) <= 2 and abs(y+dy-p[1]) <= 2)
                            != (round(float(h.array[2*i+1])*99) == 49)
                            for i, (dx, dy) in enumerate(LOCAL_TILES)
                        )
                    centers = (min(centers, key=mismatches),)
                w = 3 if phase == 7 else 2
                zones.extend((tick + 6, tx-w, tx+w, ty-2, ty+2, damage) for tx, ty in centers)
        if self.charge and self.charge[0] < tick:
            self.charge = None
        if next_move and ((stance == 3 and phase == 6) or (stance == 1 and phase == 0)):
            tx, ty = min(old_party, key=lambda p: (p[0]-kx-2)**2 + (p[1]-ky-2)**2)
            vx, vy = tx-kx-2, ty-ky-2
            if abs(vx) >= abs(vy) and vx:
                sx, sy = sign(vx), 0
            else:
                sx, sy = (0, sign(vy)) if vy else (1, 0)
            run = 0
            for travel in range(1,10):
                edge_x = kx + (4 + travel if sx > 0 else -travel) if sx else kx
                edge_y = ky + (4 + travel if sy > 0 else -travel) if sy else ky
                edge = ((edge_x + j * bool(sy), edge_y + j * bool(sx)) for j in range(5))
                if not all(0 <= xx < 64 and 0 <= yy < 64 and OPEN_TILES[xx * 64 + yy] for xx, yy in edge):
                    break
                run = travel
            if run > 2:
                a = kx - run if sx < 0 else kx + 5 if sx > 0 else kx
                b = kx - 1 if sx < 0 else kx + 4 + run if sx > 0 else kx + 4
                c = ky - run if sy < 0 else ky + 5 if sy > 0 else ky
                d = ky - 1 if sy < 0 else ky + 4 + run if sy > 0 else ky + 4
                zones.append((tick + 3, a, b, c, d, 44))
                self.charge = (tick+3, kx+sx*run, ky+sy*run)
        self.zones = zones
        self.rotation = phase
        self.stance = stance
        self.burrowed = h.burrowed

    def dodge_local(self, view, act, x, y, kx, ky, ranged):
        h = view.hazard
        tiles = view.mask["tile"]
        terrain = view.terrain.array
        lands = h.array
        known = any(a <= x <= b and c <= y <= d for _, a, b, c, d, _ in self.zones)
        side = -1 if self.seat in (0, 2) else 1
        if not known or h.here_damage < .2:
            # An observed clear step is useful even when the mark originated out of view.
            options = []
            for i, (dx, dy) in enumerate(COMPASS, 1):
                if tiles[i] and not lands[2*i]:
                    dist = (x+dx-kx-2)**2 + (y+dy-ky-2)**2
                    score = (3 * terrain[5*i+4] - .018 * dist + .08 * side * dx)
                    options.append((score, i))
            if options:
                act["tile"] = max(options)[1]
            else:
                act["move"] = 1
            return

        # Find a short path clear of the pending marks, favouring squares that can hit back.
        # The local open and mark bits take precedence over projected marks.
        options = []
        for i, (dx, dy) in enumerate(COMPASS, 1):
            if not tiles[i]:
                continue
            px, py = x+dx, y+dy
            if not lands[2*i]:
                paths = ((1, px, py),)
            else:
                paths = ()
                for travel in range(2, 5):
                    xx, yy = x+dx*travel, y+dy*travel
                    if not any(a <= xx <= b and c <= yy <= d for _, a, b, c, d, _ in self.zones):
                        paths = ((travel, xx, yy),)
                        break
            for travel, tx, ty in paths:
                dd = (tx-kx-2)**2 + (ty-ky-2)**2
                gap = footprint_gap(tx, ty, kx, ky)
                if ranged:
                    reach = 0 < gap and dd <= 81
                    positioning = min(gap, 4) * .28 - max(0, dd-76)*.034 - (gap == 0)*2
                else:
                    reach = gap == 1 and (kx <= tx <= kx+4 or ky <= ty <= ky+4)
                    positioning = -abs(gap-1)*.55
                allies = min((max(abs(tx-ax), abs(ty-ay)) for ax,ay in self.party[1:]), default=3)
                score = -1.4*travel + 1.65*reach + positioning + .22*min(allies,4) + .26*side*dx
                if lands[2*i] >= .99:
                    score -= 4
                if travel <= round(h.clear_distance*8) + 1:
                    options.append((score, i, travel))
        if options:
            act["tile"] = max(options)[1]
        else:
            act["move"] = 1

    def dodge(self, view, act, x, y, kx, ky, ranged):
        tick = view.tick
        h = view.hazard
        tiles = view.mask["tile"]
        zones = self.zones
        if not any(a <= x <= b and c <= y <= d for _, a, b, c, d, _ in zones):
            self.dodge_local(view, act, x, y, kx, ky, ranged)
            return

        hazard = h.array
        if self.emerge is not None:
            kx, ky = self.emerge
        max_steps = min(4, max(2, round(h.clear_distance * 8) + 1))
        deadline = max(0, 10 - round(float(hazard[0])*9))
        if h.here_lands >= .99:
            deadline = 0
        origin = x*64+y
        considered = {origin}
        queue = []
        side = -1 if self.seat in (0, 2) else 1
        preferred_y = 1 if self.seat in (0, 1) else -1
        best_score, best_dir, best_len = -1.e9, 0, 0
        allies = self.party[1:]
        for direction, offset in enumerate(STEP_OFFSETS, 1):
            if tiles[direction]:
                square = origin + offset
                queue.append((square, 1, direction))
                considered.add(square)
        for square, distance, first in queue:
            px, py = divmod(square, 64)
            seconds_to_mark = min((end-tick for end,a,b,c,d,_ in zones if a<=px<=b and c<=py<=d), default=20)
            if distance == 1:
                marked = bool(hazard[2*first])
                if marked:
                    local = max(0, 10 - round(float(hazard[2*first])*9))
                    seconds_to_mark = min(local, seconds_to_mark)
                else:
                    seconds_to_mark = 20
            else:
                marked = seconds_to_mark < 20
            if marked and distance < max_steps and (distance <= seconds_to_mark or deadline < distance):
                allowed = OPEN_STEPS[square]
                for k, offset in enumerate(STEP_OFFSETS):
                    if allowed & (1 << k):
                        neighbor = square + offset
                        if neighbor not in considered:
                            considered.add(neighbor)
                            queue.append((neighbor, distance+1, first))
            if marked:
                continue
            ax, ay = px-kx-2, py-ky-2
            d2 = ax*ax + ay*ay
            gap = footprint_gap(px,py,kx,ky)
            if ranged:
                reach = gap > 0 and d2 <= 81
                positioning = min(gap,4)*.38 - max(0,d2-72)*.053 - (gap==0)*2
            else:
                reach = gap == 1 and (kx <= px <= kx+4 or ky <= py <= ky+4)
                positioning = -.75 * abs(gap - 1)
            separation = min((max(abs(px-ox),abs(py-oy)) for ox,oy in allies),default=3)
            value = (1.8*reach + positioning - 1.65*distance + .19*min(separation,4)
                     + .13*side*(px-x) + .09*preferred_y*(py-y))
            if self.gold is not None and ranged and self.charge and self.charge[0] - tick <= distance+1:
                _, cx, cy = self.charge
                after_dist = (px-cx-2)**2+(py-cy-2)**2
                after_gap = footprint_gap(px,py,cx,cy)
                value += 1.0 * (after_dist<=81 and after_gap>0) - .020 * max(0,after_dist-81)
            if self.gold == 2_000_000 and len(allies) > 1:
                value += min(separation, 5) * .55
            if distance > max(1, deadline):
                value -= 4
            if value > best_score:
                best_score,best_dir,best_len=value,first,distance
        if not best_dir:
            self.dodge_local(view, act, x, y, kx, ky, ranged)
            return
        if ranged and deadline >= best_len + 2 and deadline >= 3:
            s = view.self
            if not h.burrowed and s.attacking and s.ticks_to_next_attack < .01 and (view.npcs.boss_in_range or not s.target_boss):
                return
        act["tile"] = best_dir

    def step(self, view):
        mask = view.mask
        if not (mask["attack"][1] or mask["leave"][1]):
            return {}
        bracket = {2_000_000: 0, 30_000_000: 1, 120_000_000: 2, None: 3}[self.gold]
        s, h, g, n = view.self, view.hazard, view.general, view.npcs
        p = mask["potion"]
        f = mask["food"]
        fam = mask["familiar"]
        moves = mask["move"]
        tick = view.tick
        act = {}
        hp = round(s.hitpoints * 99)
        maxhp = round(s.max_hitpoints * 99)
        stance = 1 if g.boss_magic else 2 if g.boss_ranged else 3
        rotation = round(h.rotation * (10 if stance == 2 else 9))
        dx, dy = round(n.boss_dx * 16), round(n.boss_dy * 16)
        gap = max(0, dx, dy, -dx - 4, -dy - 4)
        if stance == 2 and rotation == 7 and self.rotation == 6 and self.stance == 2:
            self.incendiary = tick + 5
        x, y = round(s.x * 16), round(s.y * 16)
        kx, ky = x + dx, y + dy
        self.track_hazards(view, stance, rotation, x, y, kx, ky)
        # The third teammate's hit redirects the impale to that teammate.
        if h.ally_held or (h.held_ticks >= .25 and view.team.size < .5):
            prayer = 3
        elif stance == 2 and (rotation in (3, 4, 7) or tick == self.incendiary):
            prayer = 2
        elif stance == 3 and gap <= 3 and rotation in (1, 2, 6):
            prayer = 3
        else:
            prayer = 1
        if mask["prayer"][prayer]:
            act["prayer"] = prayer

        mark = h.here_lands
        ranged = bool(g.kit_ranged)
        flank = bracket in (1, 2) and ranged and n.boss_alive and self.seat in (0, 2)
        if mark and (moves[1] or any(mask["tile"][1:])):
            self.dodge(view, act, x, y, kx, ky, ranged)
        elif flank and tick < self.opening:
            if not s.moving and tick + 1 < self.opening and moves[2]:
                act["move"] = 2
        elif flank and (x, y) == (30, 19) and self.opening < 0 and moves[2]:
            self.opening = tick + 7
            act["move"] = 2
        elif n.boss_alive and ranged and moves[2]:
            if gap <= 1 and h.aura_green:
                act["move"] = 2
            elif (bracket in (1, 2) and gap <= (2 if bracket == 1 else 1) and stance == 3
                  and not h.ally_held and not h.burrowed and rotation not in (5, 8)):
                act["move"] = 2

        moving = bool(act.get("move") or act.get("tile"))
        targets = mask["target"]
        target = 0
        guard = 0
        # Attack nearby marauders while the King's aura or burrow reduces damage to him.
        if not h.ally_held and (h.burrowed or h.aura_green or hp < 43):
            cols = n.array
            best = -100.
            for i in range(1, 7):
                j = NPC_COLUMNS * i
                if targets[i + 1] and cols[j + 16]:
                    value = 1.0 * cols[j + 7] - .6 * cols[j + 1] - .3 * cols[j + 5]
                    if value > best:
                        guard, best = i + 1, value
        if targets[1] and not h.burrowed:
            target = guard or 1
        elif guard:
            target = guard
        if target and not s.attacking and self.zones:
            j = (target - 1) * NPC_COLUMNS
            bx, by = x + round(float(n.array[j+3])*16), y + round(float(n.array[j+4])*16)
            cx, cy = (bx+2, by+2) if target == 1 else (bx+1, by+1)
            if ranged:
                reach = (cx-x)**2 + (cy-y)**2 <= 81 and (gap > 0 or target != 1)
                if target == 1 and not view.terrain.here_foe_sight:
                    reach = False
            else:
                reach = bool(n.array[j+6])
            if not reach:
                sx, sy = sign(cx-x), sign(cy-y)
                if bracket == 1:
                    directions = view.hazard.array
                    index = COMPASS.index((sx,sy))+1 if sx or sy else 0
                    cannot_cross = directions[index*2] >= .66 and directions[index*2+1] >= .44
                    if not cannot_cross:
                        cannot_cross = any((end-tick in (1,2,3)) and a <= x+2*sx <= b and c <= y+2*sy <= d for end,a,b,c,d,_ in self.zones)
                    if cannot_cross:
                        target = 0
                if target and any(a <= x+sx <= b and c <= y+sy <= d and end-tick <= 3 for end,a,b,c,d,_ in self.zones):
                    target = 0

        if tick < self.opening:
            target = 0
        if target and not moving:
            act["attack"], act["target"] = 1, target
            special_armed = not s.wearing_special or s.special_bar_on
            if mask["attack"][2] and special_armed and n.boss_in_reach and s.ticks_to_next_attack <= .125:
                if s.special_cost > .9:
                    should_special = n.boss_hitpoints > .33 and n.boss_defence_drained < .66 and not h.aura_green
                else:
                    need_healing = hp < maxhp - 18 or s.prayer < s.prayer_base - .13
                    should_special = (need_healing and n.boss_hitpoints > .018
                                      and (not h.aura_green or hp < maxhp - 24))
                if should_special:
                    act["attack"], act["target"] = 2, 1

        want_boost = target > 0 and not moving and s.ticks_to_next_attack <= .125
        if want_boost and mask["boost"][1]:
            act["boost"] = 1
        elif not want_boost and mask["boost"][2]:
            act["boost"] = 2

        if fam[1] and view.familiar.with_tortoise:
            act["familiar"] = 1
        elif fam[2]:
            act["familiar"] = 2

        missing = maxhp - hp
        emergency = 36 if s.incoming_count else 27
        if mark >= .66 and (not moving or mark >= .99) and (h.held or mark >= .99):
            emergency = max(emergency, min(64, h.here_damage * 99 + 7))
        if hp <= emergency:
            if f[3] and hp < emergency - 11:
                act["food"] = 3
            elif f[1]:
                act["food"] = 1
            elif f[2]:
                act["food"] = 2

        prayer_points = s.prayer * 99
        prayer_base = s.prayer_base * 99
        offensive_drain = s.ranged_boost if ranged else min(s.strength_boost, s.attack_boost)
        recovery_window = h.burrowed or act.get("move")
        if bracket != 1:
            recovery_window = (recovery_window or h.aura_green or act.get("tile")
                               or (not s.attacking and not n.boss_in_range))
        if bracket == 2 and recovery_window and missing >= 21 and f[1] and not act.get("food"):
            act["food"] = 1
        drink_brew = hp <= 74 and (bracket in (1, 2) or hp <= 62 or s.ticks_to_next_attack > 0)
        if p[5] and missing >= 18 and (drink_brew or recovery_window) and not (bracket == 2 and act.get("food")):
            act["potion"] = 5
            self.brewed = tick
        elif p[6] and ((offensive_drain < -.02 and tick > self.brewed + 3) or (prayer_points < 13 and not p[4])):
            act["potion"] = 6
        elif p[4] and prayer_points < max(10, prayer_base * .31):
            act["potion"] = 4
        elif p[7] and s.ranged_boost < .26:
            act["potion"] = 7
        elif p[2] and s.strength_boost < .36:
            act["potion"] = 2
        elif p[1] and s.attack_boost < .36:
            act["potion"] = 1
        else:
            short_of_brews = (not p[5]) if bracket == 2 else s.brew_doses <= .001
            if short_of_brews and missing >= 22 and (hp < 68 or (missing >= 32 and recovery_window)):
                if f[1] and not act.get("food"):
                    act["food"] = 1
                elif f[2] and not act.get("food"):
                    act["food"] = 2

        if not act.get("familiar"):
            if fam[5] and s.brew_doses <= .065:
                act["familiar"] = 5
            elif fam[6] and s.restore_doses <= .115:
                act["familiar"] = 6
            elif fam[3] and s.food <= .26:
                act["familiar"] = 3
            elif fam[4] and s.prayer_doses <= .10:
                act["familiar"] = 4
        if mask["inventory"][1] and (s.free_slots < .11 or act.get("familiar", 0) >= 3):
            act["inventory"] = 1
        return act
