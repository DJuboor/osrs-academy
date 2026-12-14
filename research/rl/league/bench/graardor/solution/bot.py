# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The graardor baseline, held at 1000: a 2009 solo trip's rules (after rs_rl.boss.BossBaseline's, in the bot
interface).

A protect prayer and Piety while the boss stands or anything attacks it (both off while it waits to respawn, as a player
saves prayer): the prayer against the swing due next at it (guard), from melee until one is due; the special on the boss
while the bar is full, else the main set; a shark under 55% hitpoints and a karambwan with it under 35%; a prayer potion
under 25 prayer, a brew under 35% with no food left, the antipoison when poisoned, a restore when drained, the boosting
potions while they raise something. Its trips bring the steel titan, which fights beside it in the multi-way chamber.
With a familiar: the unicorn's Healing Aura under 70% hitpoints, the steel titan's Steel of Legends and the war
tortoise's Testudo whenever they are open, the spare pouch when the familiar is gone, a shark, prayer potion, brew or
restore from the pack yak when that runs low; empty vials dropped, the floor's supplies taken between kills. Never turns
to the bodyguards, never leaves."""

PRAY = 3  # protect from melee
STOCK = (("food", 0.5), ("prayer_doses", 0.4), ("brew_doses", 0.4), ("restore_doses", 0.4))  # the pack yak's withdrawals 3-6


class Bot:
    def familiar(self):
        return "titan"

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
            pray = self.guard(view)
            if s[("protect_magic", "protect_missiles", "protect_melee")[pray - 1]] < 0.5 and ok("prayer", pray):
                a["prayer"] = pray
            if s.boost_on < 0.5 and ok("boost", 1):
                a["boost"] = 1
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.55 and ok("food", 1):
            a["food"] = 3 if hp < 0.35 and ok("food", 3) else 1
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
        if ok("target", 1):
            a["attack"], a["target"] = (2 if ok("attack", 2) else 1), 1
        return a
