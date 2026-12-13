# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The rise-of-the-six baseline, held at 1000: a team's rules for the six, every seat alike.

The protection prayer for the brothers attacking this seat (melee over Karil's missiles over Ahrim's magic) and Piety;
the bound seat to the tile that saves its prayer, the speared one beside Guthan, Torag hit while he pins a mate; off a
tile a mark lands on within three ticks to the nearest clear one, and not before (a move breaks the attack off); the
team's damage on the brother nearest his death that this seat may fight and that is not shielded (Dharok soaking,
Ahrim in flight), with the special while the bar is full, else the main set; through the portal when none on this side
is left; a shark under 55% hitpoints and a karambwan with it under 35%, a brew under 35% with no food left, a prayer
potion under 30 prayer, a restore when drained, the boosting potions while they raise something. Never leaves."""

SLOTS = ("boss", "guard_1", "guard_2", "guard_3", "guard_4", "guard_5")  # Ahrim, Dharok, Guthan, Karil, Torag, Verac
AHRIM, KARIL, TORAG = 0, 3, 4
LATE = 7 / 9 - 1e-6  # hazard.here_lands of a mark landing within three ticks: time enough to run clear


class Bot:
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
        if hp < 0.55 and ok("food", 1):
            a["food"] = 3 if hp < 0.35 and ok("food", 3) else 1
        drained = s.attack_boost < 0 or s.strength_boost < 0 or s.defence_boost < 0
        wants = ((5, hp < 0.35 and not ok("food", 1)), (4, s.prayer * 99 < 30), (8, s.poisoned > 0.5), (6, drained),
                 (1, True), (2, True), (3, True))
        potion = next((k for k, want in wants if want and ok("potion", k)), 0)
        if potion:
            a["potion"] = potion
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
