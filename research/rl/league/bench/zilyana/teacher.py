# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The zilyana teacher (and graardor's): the baseline's trip with a pack yak, its overhead weighed and all its food eaten.

The general swings melee 7 times in 10 and draws the style as she swings (Commander Zilyana's other is magic, General
Graardor's ranged), and the overhead is read as the swing goes out, so no read of the last swing tells the next. The
overhead each tick is the one that blocks the most of the swings due within a tick: the general's melee at 7 in 10
and her other style at 3 in 10, each bodyguard attacking this player in its own style, each weighed by the largest hit
seen of it in that style. The trip brings a pack yak (twice the trip's supplies: the baseline's steel titan adds
damage the trip cannot sustain), and every kind of food is eaten (the baseline eats a karambwan only with a shark, so
it dies with karambwans carried), a brew when the food is gone. The rest is the baseline's: Piety while the boss
stands or anything attacks it (prayers off while it waits to respawn); the special on the boss while the bar is full,
else the main set; a prayer potion under 25 prayer, the antipoison when poisoned, a restore when drained, the
boosting potions while they raise something; the familiar's special, the spare pouch when it is gone, a shark,
prayer potion, brew or restore from the yak when that runs low; empty vials dropped, the floor's supplies taken
between kills. Never turns to the bodyguards, never leaves."""

PRAY = 3  # protect from melee
STOCK = (("food", 0.5), ("prayer_doses", 0.4), ("brew_doses", 0.4), ("restore_doses", 0.4))  # the pack yak's withdrawals 3-6


class Bot:
    def __init__(self, pray="weigh", eat_at=0.55, combo_at=0.35, pet="yak", melee=0.7, under=True):
        self.pray = pray  # weigh (the swings due, weighed), guard (the baseline's) or melee (protect from melee held)
        self.most: dict = {}  # the largest hit seen of each attacker in each style
        self.melee = melee  # the share of the general's swings that are melee
        self.eat_at, self.combo_at = eat_at, combo_at  # a shark (or a karambwan, a brew) under the first, both under the second
        self.pet = pet
        self.under = under  # steps under her while her swing is due and its own is two ticks off or more

    def familiar(self):
        return self.pet

    def guard(self, view) -> int:
        """The protect prayer for the next swing at this player: of the boss and the bodyguards attacking it, the one
        whose swing is due soonest, against the style of its last swing (melee before it has swung); a swing due in a
        tick or more keeps the prayer on."""
        s, n = view.self, view.npcs
        on = next((k for k, c in ((1, "protect_magic"), (2, "protect_missiles"), (3, "protect_melee")) if s[c] > 0.5), PRAY)
        who = [w for w in ["boss"] + [f"guard_{k}" for k in range(1, 5)]
               if n[f"{w}_alive"] > 0.5 and (w == "boss" or n[f"{w}_attacking_me"] > 0.5)]
        if not who:
            return on
        w = min(who, key=lambda w: n[f"{w}_ticks_to_next_attack"])
        if n[f"{w}_ticks_to_next_attack"] * 8 > 1:
            return on
        style = max(range(3), key=lambda i: n[f"{w}_swing_" + ("melee", "ranged", "magic")[i]])
        return (3, 2, 1)[style] if n[f"{w}_swing_" + ("melee", "ranged", "magic")[style]] > 0.5 else PRAY

    def weigh(self, view) -> int:
        """The overhead that blocks the most damage of the swings due in a tick or less: the general's melee at its
        share and its other style at the rest (drawn as it swings), each bodyguard's own style, each weighed by the
        largest hit seen of it in that style; nothing due keeps what is on."""
        s, n = view.self, view.npcs
        on = next((k for k, c in ((1, "protect_magic"), (2, "protect_missiles"), (3, "protect_melee")) if s[c] > 0.5), PRAY)
        for w in ["boss"] + [f"guard_{k}" for k in range(1, 5)]:
            if n[f"{w}_swung"] > 0.5:
                st = max(range(3), key=lambda i: n[f"{w}_swing_" + ("melee", "ranged", "magic")[i]])
                self.most[(w, st)] = max(self.most.get((w, st), 0.0), n[f"{w}_swing_max_hit"] * 99)
        block = [0.0, 0.0, 0.0]  # melee, ranged, magic
        for w in ["boss"] + [f"guard_{k}" for k in range(1, 5)]:
            if n[f"{w}_alive"] < 0.5 or n[f"{w}_ticks_to_next_attack"] * 8 > 1 or (w != "boss" and n[f"{w}_attacking_me"] < 0.5):
                continue
            if w == "boss":  # his melee 7 in 10, his other style (Zilyana's magic, Graardor's ranged) the rest
                other = 2 if view.general.boss_magic > 0.5 else 1
                block[0] += self.melee * self.most.get((w, 0), 30.0)
                block[other] += (1 - self.melee) * self.most.get((w, other), 30.0)
            else:
                st = max(range(3), key=lambda i: n[f"{w}_swing_" + ("melee", "ranged", "magic")[i]])
                if n[f"{w}_swing_" + ("melee", "ranged", "magic")[st]] > 0.5:
                    block[st] += self.most.get((w, st), 20.0)
        if max(block) <= 0:
            return on
        return (3, 2, 1)[max(range(3), key=lambda i: block[i])]

    def step(self, view):
        s, n, mask = view.self, view.npcs, view.mask
        ok = lambda h, k: bool(mask[h][k])  # noqa: E731
        a = {}
        guards = any(n[f"guard_{k}_attacking_me"] > 0.5 for k in range(1, 5))
        idle = n.boss_alive < 0.5 and n.boss_attacking_me < 0.5 and not guards
        if idle:
            if ok("prayer", 4):
                a["prayer"] = 4
            if s.boost_on > 0.5 and ok("boost", 2):
                a["boost"] = 2
        else:
            pray = {"guard": self.guard, "weigh": self.weigh}[self.pray](view) if self.pray in ("guard", "weigh") else PRAY
            if s[("protect_magic", "protect_missiles", "protect_melee")[pray - 1]] < 0.5 and ok("prayer", pray):
                a["prayer"] = pray
            if s.boost_on < 0.5 and ok("boost", 1):
                a["boost"] = 1
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        fed = False
        if hp < self.eat_at:
            k = next((k for k in ((3, 1, 2) if hp < self.combo_at else (1, 2)) if ok("food", k)), 0)
            if k:
                a["food"], fed = k, True
        drained = s.attack_boost < 0 or s.strength_boost < 0 or s.ranged_boost < 0
        wants = ((4, s.prayer * 99 < 25), (5, hp < self.eat_at and not fed), (8, s.poisoned > 0.5), (6, drained),
                 (1, True), (2, True), (3, True), (7, True))
        potion = next((k for k, want in wants if want and ok("potion", k)), 0)
        if potion:
            a["potion"] = potion
        f = view.familiar
        free = s.free_slots * 28
        eager = f.with_titan > 0.5 or f.with_tortoise > 0.5  # a charge or a raise: whenever open
        if ok("familiar", 1) and (hp < 0.7 or eager):
            a["familiar"] = 1
        elif ok("familiar", 2):
            a["familiar"] = 2
        elif free >= 2:
            k = next((3 + k for k, (col, low) in enumerate(STOCK) if s[col] < low and ok("familiar", 3 + k)), 0)
            if k:
                a["familiar"] = k
        if ok("inventory", 1):
            a["inventory"] = 1
        elif idle and free >= 2 and ok("inventory", 2) and f.floor_supplies > 0:
            a["inventory"] = 2
        if (self.under and n.boss_alive > 0.5 and n.boss_ticks_to_next_attack * 8 <= 1 and s.ticks_to_next_attack * 8 >= 2
                and ok("move", 3)):
            a["move"] = 3  # nobody swings at a player under her, and the swing after is not late for it
            return a
        if ok("target", 1):
            a["attack"], a["target"] = (2 if ok("attack", 2) else 1), 1
        return a
