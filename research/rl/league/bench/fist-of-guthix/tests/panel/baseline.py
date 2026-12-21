# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The fist-of-guthix baseline, held at 1000: the hunted gathers where the stone pays and outruns what it can, the
hunter cuts it down with the style that reaches it.

Both run, pray against the other's weapon style and bandage under half their hitpoints (the hunted only with the hunter
within eight tiles, or under 35%).

Hunted: takes and wields a stone and gathers at the Fist. A hunter holding melee and not freezing it cannot hit what
keeps a step ahead, so it kites: each step the open one farthest from the hunter that stays in the stone's good rings
(three to nine tiles from the Fist), and it prays against magic rather than melee, since the ice barrage that would
stop it is the hit that matters. Frozen beside a melee hunter it shelters in the house beside it (the house hides it
and ends the attack), comes out once the hunter is eight tiles off, and takes the portal to another house when the
hunter waits outside; cornered at under 30% with no house open, it breaks away with the tele-orb. Against ranged and
magic it stands at the Fist, where a packet pays most, and prays.

Hunter: runs at the hunted; freezes it with ice barrage when it is free and not praying magic, then attacks with the
style the hunted is not protecting, held a few swings, switching off melee to ranged or magic while the hunted keeps
more than two tiles away, and its weapon's special once the hunted is under 65% (the stone drains the hunted's
defence, so the special's big hit lands). With the hunted out of sight it waits at the barrier of the house it went
into, else by the Fist, where the hunted must come to gather."""

STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # move 1-8
KITE_IN, KITE_OUT = 3, 9  # the rings it kites a melee hunter in
EXIT, WARP = 8, 12  # in a house: out with the hunter this far off; the portal after this long with it waiting outside
HOLD = 6  # the ticks a style is held before it changes away from a prayer against it
SPECS = (2, 3, 5, 4)  # godsword, claws, dragon dagger, maul


class Bot:
    def __init__(self):
        self.held = 0
        self.sheltered = 0
        self.lost = 0
        self.close = False
        self.still = 0
        self.last_move = 0
        self.at = None

    def pray(self, view, a):
        s, o, mask = view.self, view.opponent, view.mask
        if o.visible > 0.5:
            weapon = max(range(3), key=lambda i: o[("weapon_melee", "weapon_ranged", "weapon_magic")[i]])
            prayer = (3, 2, 1)[weapon]
            if view.game.hunted > 0.5 and weapon == 0 and o.distance * 48 > 1 and s.frozen <= 0:
                prayer = 1  # outrunning the melee: against the freeze that would stop it
            if s[PROTECTS[prayer]] < 0.5 and mask["prayer"][prayer]:
                a["prayer"] = prayer

    def away(self, g, o, mask):
        """A step away from the hunter round the Fist: of the open steps, the one that keeps the stone's good rings
        (KITE_IN to KITE_OUT tiles from the Fist) and gets farthest from the hunter, not the one it stood still on."""
        x, y = g.x * 48, g.y * 48
        hx, hy = x + o.dx * 48, y + o.dy * 48
        best, key = None, None
        for d, (dx, dy) in enumerate(DIRS):
            if not mask["move"][d + 1] or (self.still >= 1 and d + 1 == self.last_move):
                continue
            nx, ny = x + dx, y + dy
            far = max(abs(nx - hx), abs(ny - hy))
            fist = max(abs(nx), abs(ny))
            k = min(far, 6) - 2 * max(0, fist - KITE_OUT) - 2 * max(0, KITE_IN - fist)
            if key is None or k > key:
                best, key = d + 1, k
        return best

    def hunted(self, view, a):
        s, o, g, mask = view.self, view.opponent, view.game, view.mask
        hp = s.hitpoints
        seen = o.visible > 0.5
        dist = o.distance * 48 if seen else 99
        melee = seen and o.weapon_melee > 0.5
        if hp < 0.5 and mask["fog"][5] and (dist <= 8 or hp < 0.35):
            a["fog"] = 5
            return a
        if g.in_house > 0.5:
            self.sheltered += 1
            if dist > EXIT and mask["fog"][3]:  # the hunter gone off: out again to gather
                a["fog"] = 3
                self.sheltered = 0
            elif self.sheltered > WARP and dist <= 4 and mask["fog"][4]:  # it waits outside: the portal to another house
                a["fog"] = 4
                self.sheltered = 0
            return a
        self.sheltered = 0
        if s.stone_worn < 0.5:
            if mask["fog"][2]:
                a["fog"] = 2
            elif mask["fog"][1]:
                a["fog"] = 1
            elif mask["move"][11]:
                a["move"] = 11
            return a
        # Break sight when pinned or when the stone has sapped defence against sustained ranged fire.
        pinned = melee and s.frozen > 0 and dist <= 2
        pressured = seen and dist <= 7 and hp < 0.48 and s.defence_drained > 0.2
        if (pinned or pressured) and g.house_open > 0.5 and mask["fog"][3]:
            a["fog"] = 3
            return a
        if pressured and not melee and g.house_open and g.fist_distance * 48 > 3 and mask["move"][10]:
            a["move"] = 10
            return a
        if dist <= 1 and hp < 0.3 and mask["fog"][6] and g.house_open < 0.5:
            a["fog"] = 6
            return a
        if melee and dist <= 3 and s.frozen <= 0:
            d = self.away(g, o, mask)
            if d:
                a["move"] = d
                return a
        if g.fist_distance * 48 > 2 and mask["move"][9]:
            a["move"] = 9
        return a

    def hunter(self, view, a):
        s, o, g, mask = view.self, view.opponent, view.game, view.mask
        if s.hitpoints < 0.5 and mask["fog"][5]:
            a["fog"] = 5
        if o.visible < 0.5:
            self.lost += 1
            house = max(abs(g.house_dx), abs(g.house_dy)) * 48
            if self.lost < 40 and self.close and house > 1 and mask["move"][10]:
                a["move"] = 10  # it went into the house beside it: wait at the barrier
            elif (self.lost >= 40 or not self.close) and g.fist_distance * 48 > 3 and mask["move"][9]:
                a["move"] = 9
            return a
        self.lost = 0
        self.close = o.distance * 48 <= 4
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        if not open_:
            return a
        spec = next((k for k in SPECS if o.distance * 48 <= 2 and (o.hitpoints < 0.7 or s.special >= 0.99) and mask["attack"][3] and mask["melee"][k]), None)
        if spec is not None and not o.protect_melee:
            a["attack"], a["melee"] = 3, spec
            return a
        ice = next((x for x in open_ if x == (1, "mage", 1)), None)
        blood = next((x for x in open_ if x == (1, "mage", 2)), None)
        if blood and s.hitpoints < 0.68 and not o.protect_magic and o.frozen > 0:
            pick = blood
        elif ice and o.frozen <= 0 and not o.protect_magic and o.distance * 48 > 1:
            pick = ice
        else:
            fits = [x for x in open_ if not o[PROTECTS[x[0]]] and not (x[1] == "mage" and x[2] == 1 and o.frozen > 0)]
            worn = next((att for att, col in ((1, "weapon_magic"), (2, "weapon_ranged"), (3, "weapon_melee")) if s[col] > 0.5), None)
            held = next((x for x in fits + open_ if x[0] == worn), None)
            pick = held if held and (self.held < HOLD or not o[PROTECTS[worn]]) else (fits or open_)[0]
            if pick[0] == 3 and o.distance * 48 > 2:  # it runs from the melee: a style that reaches it
                pick = next((x for x in fits + open_ if x[0] != 3), pick)
        self.held += 1
        if pick[0] != (next((att for att, col in ((1, "weapon_magic"), (2, "weapon_ranged"), (3, "weapon_melee")) if s[col] > 0.5), None)):
            self.held = 0
        att, head, kind = pick
        a["attack"] = att
        if head:
            a[head] = kind
        return a

    def step(self, view):
        s, g, mask = view.self, view.game, view.mask
        a = {}
        here = (round(g.x * 48), round(g.y * 48))
        self.still = self.still + 1 if here == self.at else 0
        self.at = here
        self.pray(view, a)
        if g.hunted > 0.5:
            self.hunted(view, a)
        else:
            self.hunter(view, a)
        if "fog" not in a and mask["fog"][7] and s.running < 0.5:
            a["fog"] = 7
        self.last_move = a.get("move", 0)
        return a
