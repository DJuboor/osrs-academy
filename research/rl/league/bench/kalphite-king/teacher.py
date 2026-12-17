# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The kalphite-king teacher: the baseline's team kept on the King.

A kill is a race: a fight lasts about a hundred ticks, its team enters the next in new kits, so no supply runs short, and
what decides the kills is the ticks he is hit. So a mark about to land is stepped off to the tile beside that is clear and
still reaches him, the nearest clear tile only where none does; the swings go on through his green aura and his burrowing,
not at a marauder; food (which puts the next swing off) waits for 40% hitpoints. It brings no familiar, as a checkpoint's
team brings none there.

The rest is the baseline's: the protection prayer for his stance, Protect from Melee while green goo holds anyone
(the third swing at him turns his blow on the swinger) and Piety; off a tile his marks land on within three ticks (an
orb, a dig, a charge), and not before (a move breaks the attack off); the special on him while the bar is full, else the
main set, a marauder attacking this seat only where the King cannot be hit; a shark (a karambwan once the sharks are gone)
under 40% hitpoints and both under 35%, a brew under 35% with no food left, a prayer potion under 30 prayer, the antipoison when poisoned (the marauders
poison), a restore when drained, the boosting potions while they raise something; the familiar's special, a new pouch when it is gone and empty vials dropped. Never leaves."""

PRAY = (("boss_magic", 1, "protect_magic"), ("boss_ranged", 2, "protect_missiles"), ("boss_melee", 3, "protect_melee"))
LATE = 7 / 9 - 1e-6  # hazard.here_lands of a mark landing within three ticks: time enough to run clear
WAYS = ("n", "ne", "e", "se", "s", "sw", "w", "nw")  # the tile head's, from 1
GUARDS = ("guard_1", "guard_2", "guard_3", "guard_4", "guard_5", "guard_6")

STOCK = (("food", 0.5), ("prayer_doses", 0.4), ("brew_doses", 0.4), ("restore_doses", 0.4))  # the pack yak's withdrawals 3-6


class Bot:
    def __init__(self, pet=None):
        self.pet = pet

    def familiar(self):
        return self.pet

    def step(self, view):
        s, n, h, g, mask = view.self, view.npcs, view.hazard, view.general, view.mask
        ok = lambda head, k: bool(mask[head][k])  # noqa: E731
        a = {}
        goo = h.held > 0.5 or h.ally_held > 0.5
        pray, col = 3, "protect_melee"
        if not goo:
            pray, col = next(((p, c) for st, p, c in PRAY if g[st] > 0.5), (3, "protect_melee"))
        if s[col] < 0.5 and ok("prayer", pray):
            a["prayer"] = pray
        if s.boost_on < 0.5 and ok("boost", 1):
            a["boost"] = 1
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.4:  # every kind of food: a karambwan alone once the sharks are gone
            food = next((k for k in ((3, 1, 2) if hp < 0.35 else (1, 2)) if ok("food", k)), 0)
            if food:
                a["food"] = food
        drained = s.attack_boost < 0 or s.strength_boost < 0 or s.defence_boost < 0
        wants = ((5, hp < 0.35 and not ok("food", 1)), (4, s.prayer * 99 < 30), (8, s.poisoned > 0.5), (6, drained),
                 (1, True), (2, True), (3, True))
        potion = next((k for k, want in wants if want and ok("potion", k)), 0)
        if potion:
            a["potion"] = potion
        f = view.familiar  # the familiar: the unicorn's heal, the tortoise's Testudo, a new pouch, the yak's stock, vials out
        free = s.free_slots * 28
        if ok("familiar", 1) and (hp < 0.7 or f.with_titan > 0.5 or f.with_tortoise > 0.5):
            a["familiar"] = 1
        elif ok("familiar", 2):
            a["familiar"] = 2
        elif free >= 2:
            k = next((3 + k for k, (col, low) in enumerate(STOCK) if s[col] < low and ok("familiar", 3 + k)), 0)
            if k:
                a["familiar"] = k
        if ok("inventory", 1):
            a["inventory"] = 1
        if h.here_lands >= LATE and h.held < 0.5 and ok("move", 1):
            t = view.terrain
            clear = [k for k, d in enumerate(WAYS, 1) if ok("tile", k) and t[f"{d}_open"] > 0.5 and not 0 < h[f"{d}_lands"] >= h.here_lands - 1e-6
                     and (t[f"{d}_reach"] > 0.5 or n.boss_shielded > 0.5)]
            if clear:
                a["tile"] = min(clear, key=lambda k: h[f"{WAYS[k - 1]}_lands"])
            else:
                a["move"] = 1
            return a
        target = 1 if ok("target", 1) else 0
        if not target:
            on_me = [k + 2 for k, p in enumerate(GUARDS) if ok("target", k + 2) and n[f"{p}_attacking_me"] > 0.5]
            target = on_me[0] if on_me else next((t for t in view.open("target") if t), 0)
        if target:
            a["attack"], a["target"] = (2 if target == 1 and ok("attack", 2) else 1), target
        return a
