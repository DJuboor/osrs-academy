# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The rise-of-the-six teacher: the baseline's team with all its food eaten (the baseline eats a karambwan only with a
shark, so a seat falls with karambwans carried) and a war tortoise's Testudo.

The rest is the baseline's: the protection prayer for the brothers attacking this seat (melee over Karil's
missiles over Ahrim's magic) and Piety; the bound seat to the tile that saves its prayer, the speared one beside
Guthan, Torag hit while he pins a mate; off a tile a mark lands on within three ticks to the nearest clear one, and
not before (a move breaks the attack off); the team's damage on the brother nearest his death that this seat may
fight and that is not shielded (Dharok soaking, Ahrim in flight), with the special while the bar is full, else the
main set; through the portal when none on this side is left; a shark (a karambwan once the sharks are gone)
under 55% hitpoints and both under 35%, a brew under 35% with no food left, a prayer potion under 30 prayer, a restore when drained, the boosting
potions while they raise something; the familiar's special, a new pouch when it is gone and empty vials dropped. Never leaves."""

SLOTS = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")  # Ahrim, Dharok, Guthan, Karil, Torag, Verac
AHRIM, KARIL, TORAG = 0, 3, 4
LATE = 7 / 9 - 1e-6  # hazard.here_lands of a mark landing within three ticks: time enough to run clear

STOCK = (("food", 0.5), ("prayer_doses", 0.4), ("brew_doses", 0.4), ("restore_doses", 0.4))  # the pack yak's withdrawals 3-6


class Bot:
    def __init__(self, pet="tortoise"):
        self.pet = pet

    def familiar(self):
        return self.pet

    def step(self, view):
        s, n, h, mask = view.self, view.npcs, view.hazard, view.mask
        ok = lambda head, k: bool(mask[head][k])  # noqa: E731
        a = {}
        on = [k for k, p in enumerate(SLOTS) if n[f"{p}_alive"] > 0.5 and n[f"{p}_attacking_me"] > 0.5]
        pray, col = 3, "protect_melee"
        if on and all(k in (AHRIM, KARIL) for k in on):
            pray, col = (2, "protect_missiles") if KARIL in on else (1, "protect_magic")
        if s[col] < 0.5 and ok("prayer", pray):
            a["prayer"] = pray
        if s.boost_on < 0.5 and ok("boost", 1):
            a["boost"] = 1
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.55:  # every kind of food: a karambwan alone once the sharks are gone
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
        if h.held > 0.5:
            return a
        if h.bound > 0.5 and (abs(h.bind_dx) > 0 or abs(h.bind_dy) > 0) and ok("move", 1):
            a["move"] = 1
            return a
        if h.speared > 0.5 and ok("move", 3):
            a["move"] = 3
            return a
        if h.here_lands >= LATE and ok("move", 1):
            a["move"] = 1
            return a
        open_ = [k for k in range(len(SLOTS)) if ok("target", k + 1)]
        if not open_:
            if any(n[f"{p}_alive"] > 0.5 for p in SLOTS) and ok("move", 4):
                a["move"] = 4
            return a
        if h.ally_held > 0.5 and TORAG in open_:
            k = TORAG
        else:
            fit = [k for k in open_ if n[f"{SLOTS[k]}_shielded"] < 0.5] or open_
            k = min(fit, key=lambda k: n[f"{SLOTS[k]}_hitpoints"])
        a["attack"], a["target"] = (2 if ok("attack", 2) else 1), k + 1
        return a
