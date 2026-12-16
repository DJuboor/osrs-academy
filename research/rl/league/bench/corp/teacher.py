# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The corp teacher: the baseline's team on protect from melee, each seat killing the dark energy core when it lands
beside it, and all its food eaten.

The Beast's melee is met whole by protect from melee and his magic only 40% by protect from magic, so the melee
overhead blocks more of what he deals; the core leeches the seats beside it and heals him all of it, so the seat it
lands by kills it first (the baseline never turns to it). The rest is the baseline's: Piety while the boss stands or
anything attacks it (both off while it waits to respawn); the special on the boss while the bar is full, else the
main set; a shark (a karambwan once the sharks are gone) under 55% hitpoints and both under 35%; a prayer potion
under 25 prayer, a brew under 35% with no food left, the antipoison when poisoned, a restore when drained, the
boosting potions while they raise something; the unicorn stallion's Healing Aura under 70% hitpoints, the spare
pouch when the familiar is gone, empty vials dropped, the floor's supplies taken between kills. Never leaves."""

PRAY = 3  # protect from melee: it takes his melee whole, where protect from magic takes 40% off his magic
STOCK = (("food", 0.5), ("prayer_doses", 0.4), ("brew_doses", 0.4), ("restore_doses", 0.4))  # the pack yak's withdrawals 3-6


class Bot:
    def __init__(self, core=2):
        self.core = core  # the dark energy core is fought when it lands within this many tiles of the seat

    def familiar(self):
        return "unicorn"

    def step(self, view):
        s, n, mask = view.self, view.npcs, view.mask
        ok = lambda h, k: bool(mask[h][k])  # noqa: E731
        a = {}
        guards = any(n[f"guard_{k}_attacking_me"] > 0.5 for k in range(1, 5))
        idle = n.boss_alive < 0.5 and n.boss_attacking_me < 0.5 and not guards
        prot = ("protect_magic", "protect_missiles", "protect_melee")[PRAY - 1]
        if idle:
            if ok("prayer", 4):
                a["prayer"] = 4
            if s.boost_on > 0.5 and ok("boost", 2):
                a["boost"] = 2
        else:
            if s[prot] < 0.5 and ok("prayer", PRAY):
                a["prayer"] = PRAY
            if s.boost_on < 0.5 and ok("boost", 1):
                a["boost"] = 1
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.55:  # every kind of food: a karambwan alone once the sharks are gone
            food = next((k for k in ((3, 1, 2) if hp < 0.35 else (1, 2)) if ok("food", k)), 0)
            if food:
                a["food"] = food
        drained = s.attack_boost < 0 or s.strength_boost < 0 or s.ranged_boost < 0
        wants = ((4, s.prayer * 99 < 25), (5, hp < 0.35 and not ok("food", 1)), (8, s.poisoned > 0.5), (6, drained),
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
        if n.guard_1_alive > 0.5 and ok("target", 2) and n.guard_1_distance * 16 <= self.core:
            a["attack"], a["target"] = 1, 2  # the dark energy core beside this seat: it leeches and heals him all of it
        elif ok("target", 1):
            a["attack"], a["target"] = (2 if ok("attack", 2) else 1), 1
        return a
