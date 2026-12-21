# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The clan-wars baseline, held at 1000: a clan that musters, calls one target and barrages the clumps.

The clan's seats share one process, so they share a called target (CLANS[made // 20]): the enemy the last seat to choose
a focus chose, where it stood. Before the first enemy shows each seat walks to its clanmates in view until fourteen
stand within four tiles of it, then the clan walks to the field's middle together, and on from there toward the side the
enemy started on while no enemy is in view (the clans start farther apart than a client draws). Its focus: of the
enemies in view still fighting, the one most piled on, counting the players already attacking it, three more for the
called target (within two tiles of where it was called) and one for each enemy beside it (a barrage's 3x3 reaches them),
then the weakest, then the nearest; held while that enemy fights unless another ranks as high and is weaker. It walks at
its focus while it is over 7 tiles off. It prays against the style most of the enemies attacking it swing (with none,
its focus's next swing). Use a ready special on the approach, favour melee at contact and spread
ranged and barrage choices across the team. Protect against the expected incoming swing."""

CLANS = {}  # what each clan's seats share: CLANS[made // 20]
FOES, ALLIES = 20, 19
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1), (1, "mage", 2))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}
DIRS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))
WEAPONS = ("weapon_melee", "weapon_ranged", "weapon_magic")
PRAYERS = (3, 2, 1)  # against melee, ranged, magic
MUSTER = 14  # clanmates within four tiles before it walks out to meet the enemy
RETREAT = 0.3  # the hitpoints share under which it walks away from its focus when pressed or out of food


class Bot:
    made = 0

    def __init__(self):
        self.lane = Bot.made % 20
        self.pick = None  # the style of its last swing (STYLES)
        self.clan = CLANS.setdefault(Bot.made // 20, {"call": None})
        Bot.made += 1
        self.start = None  # its first tile on the field, from the field's middle

    def seek(self, c, mask, a):
        """No enemy in view: to the field's middle, then on toward the side the enemy started on (the clans start
        farther apart than a client draws, so an enemy that waits is found only by walking to it)."""
        x, y = c.x * 32, c.y * 32
        if self.start is None or x * self.start[0] + y * self.start[1] > 4:  # still on its own side of the middle
            if mask["walk"][10]:
                a["walk"] = 10
            return a
        tx, ty = -self.start[0], -self.start[1]
        d = max(range(8), key=lambda i: DIRS[i][0] * (tx - x) + DIRS[i][1] * (ty - y))
        if mask["walk"][d + 1]:
            a["walk"] = d + 1
        return a

    def foes(self, c):
        return [k for k in range(FOES) if c[f"foe{k}_present"] > 0.5 and c[f"foe{k}_dying"] < 0.5]

    def where(self, c, k, kind="foe"):
        return (round((c.x + c[f"{kind}{k}_dx"]) * 32), round((c.y + c[f"{kind}{k}_dy"]) * 32))

    def apart(self, c, mask):
        """The walk that leaves fewest clanmates beside it (a barrage's 3x3 reaches them all), 0 where it stands well."""
        spots = [(round(c[f"ally{k}_dx"] * 32), round(c[f"ally{k}_dy"] * 32)) for k in range(ALLIES) if c[f"ally{k}_present"] > 0.5]

        def near(x, y):
            return sum(max(abs(ax - x), abs(ay - y)) <= 1 for ax, ay in spots)
        here = near(0, 0)
        if here < 2:
            return 0
        best = min((d for d in range(8) if mask["walk"][d + 1]), key=lambda d: near(*DIRS[d]), default=None)
        return best + 1 if best is not None and near(*DIRS[best]) < here else 0

    def prayer(self, view, foes):
        """Against the style most of the enemies attacking it swing; with none, its focus's next swing."""
        s, o, c = view.self, view.opponent, view.clanwars
        if 0 < s.incoming_ticks * 8 <= 1:
            for i, style in enumerate(("melee", "ranged", "magic")):
                if s["incoming_" + style]:
                    return PRAYERS[i]
        hitting = [k for k in foes if c[f"foe{k}_attacking_me"] > 0.5]
        if hitting:
            counts = [sum(c[f"foe{k}_{w}"] > 0.5 for k in hitting) for w in WEAPONS]
            return PRAYERS[max(range(3), key=lambda i: counts[i])]
        style = max(range(3), key=lambda i: o[WEAPONS[i]])
        on = next((i for i, col in enumerate(("protect_melee", "protect_missiles", "protect_magic")) if s[col]), None)
        if o.ticks_to_next_attack * 8 > 1 and on is not None:
            style = on
        return PRAYERS[style]

    def step(self, view):
        s, mask, c = view.self, view.mask, view.clanwars
        tick = view.tick
        a = {}
        if self.start is None and max(abs(c.x), abs(c.y)) * 32 <= 24:  # on the field (the countdown holds it off it)
            self.start = (c.x * 32, c.y * 32)
        foes = self.foes(c)
        mine = next((k for k in foes if c[f"foe{k}_focus"] > 0.5), None)
        call = self.clan["call"]
        called = call if call and call[0] >= tick - 3 else None
        spots = {k: self.where(c, k) for k in foes}

        def clump(k):
            x, y = spots[k]
            return sum(1 for j in foes if j != k and max(abs(spots[j][0] - x), abs(spots[j][1] - y)) <= 1)

        def rank(k):
            near = called is not None and max(abs(spots[k][0] - called[1][0]), abs(spots[k][1] - called[1][1])) <= 2
            return (-(round(c[f"foe{k}_attacked"] * 20) + (3 if near else 0) + clump(k)),
                    c[f"foe{k}_hitpoints"], c[f"foe{k}_distance"])
        if foes:
            best = min(foes, key=rank)
            if (mine is None or rank(best) < rank(mine) and rank(best)[0] <= rank(mine)[0]) and mask["target"][best + 1]:
                a["target"] = best + 1
                mine = best
            if mine is not None:
                self.clan["call"] = (tick, spots[mine])
        a["prayer"] = next((k for k in (self.prayer(view, foes), 1, 2, 3, 4) if mask["prayer"][k]), 0)
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        hitting = sum(1 for k in foes if c[f"foe{k}_attacking_me"] > 0.5)
        if hp < (0.72 if hitting >= 3 else 0.5) and mask["food"][1]:
            a["food"] = 1
        if hp < (0.52 if hitting >= 3 else 0.34) and mask["karambwan"][1]:
            a["karambwan"] = 1
        low_prayer = s.prayer * 99 < 15
        a["potion"] = next((k for k, want in ((2, low_prayer), (6, low_prayer), (1, hp < 0.4), (3, True), (4, True), (5, True))
                            if want and mask["potion"][k]), 0)
        out = not mask["food"][1] and not mask["karambwan"][1] and not mask["potion"][1]
        if hp < RETREAT and (out or hitting >= 2) and mine is not None and mask["walk"][11]:
            a["walk"] = 11
            return a
        if not foes:
            allies = [k for k in range(ALLIES) if c[f"ally{k}_present"] > 0.5]
            near = sum(1 for k in allies if c[f"ally{k}_distance"] * 32 <= 4)
            if near < MUSTER and tick < 120 and allies:
                cx = sum(c[f"ally{k}_dx"] for k in allies) / len(allies)
                cy = sum(c[f"ally{k}_dy"] for k in allies) / len(allies)
                if max(abs(cx), abs(cy)) * 32 > 1.5:
                    d = max(range(8), key=lambda i: DIRS[i][0] * cx + DIRS[i][1] * cy)
                    if mask["walk"][d + 1]:
                        a["walk"] = d + 1
                        return a
                return a
            return self.seek(c, mask, a)
        if mine is not None and c[f"foe{mine}_distance"] * 32 > 7 and mask["walk"][9]:
            a["walk"] = 9
            return a
        if s.ticks_to_next_attack * 8 > 1 and any(c[f"foe{k}_weapon_magic"] > 0.5 for k in foes):
            d = self.apart(c, mask)
            if d:
                a["walk"] = d
                return a
        if mine is None:
            return a
        # Target and attack resolve together. The opponent view still describes last tick's focus.
        distance = c[f"foe{mine}_distance"] * 32
        health = c[f"foe{mine}_hitpoints"]
        frozen = c[f"foe{mine}_frozen"] > 0
        protects = {att: c[f"foe{mine}_{column}"] > 0.5 for att, column in PROTECTS.items()}
        open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        fits = [(att, head, kind) for att, head, kind in open_
                if not protects[att] and not (head == "mage" and kind == 1 and frozen)]
        if self.pick in open_ and s.ticks_to_next_attack * 8 > 1:  # its gear stays on between its swings
            fits = [self.pick]
        close = distance <= 1.5
        ready = s.ticks_to_next_attack * 8 <= 1
        # A special can initiate the short approach. Never run across the arena with a spec weapon out.
        spec = next((k for k in (6, 3, 2, 5, 4, *range(7, len(mask["melee"])))
                     if k < len(mask["melee"]) and ready and distance <= 3
                     and (not protects[3] or health < 0.4) and mask["attack"][3] and mask["melee"][k]), None)
        if close and ready:
            fits.sort(key=lambda x: (x[0] == 2, x[0] != 3))
        if not close and self.lane % 3 == 1:
            fits.sort(key=lambda x: x[0] != 2)
        if clump(mine) >= 1 and spec is None and not close and not protects[1] and (self.lane % 3 == 0 or not frozen):
            ice, blood = (1, "mage", 1), (1, "mage", 2)
            pick = ice if ice in open_ and not frozen and not protects[1] else blood if blood in open_ else None
            if pick:
                a["attack"], a["mage"] = 1, pick[2]
                return a
        if spec is not None:
            a["attack"], a["melee"] = 3, spec
        elif fits or open_:
            att, head, kind = self.pick = (fits or open_)[0]
            a["attack"] = att
            if head:
                a[head] = kind
        return a
