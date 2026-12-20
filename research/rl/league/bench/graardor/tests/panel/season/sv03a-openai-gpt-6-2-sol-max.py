"""Solo General Graardor with timed protection, room clears, and steel titans."""

from math import ceil, hypot


def kit(stats, gear, pots, titan=False, claws=False):
    food = 28 - sum(pots) - (2 if titan else 0) - (2 if claws else 0)
    worn = ",".join(map(str, gear)) + ("/14484" if claws else "")
    return (
        f"stats={','.join(map(str, stats))};sets={worn};items=;"
        f"food=385x{food};combo=3144x0;pots={','.join(map(str, pots))};"
        "boosts=26;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests="
        + (";familiar=titan" if titan else "")
    )


VERAC = (4755, 4753, 4757, 4759, 7462, 6570)
VERAC_UPGRADED = VERAC + (14671, 6585, 11732, 6737)
TEAMS = {
    380: kit((90, 70, 99, 49, 1, 70, 1), VERAC + (14670, 1712, 11732, 6731),
             (3, 3, 0, 0, 3, 3)),
    440: kit((99, 70, 99, 99, 1, 70, 2), VERAC_UPGRADED, (4, 4, 0, 0, 3, 3)),
    500: kit((99, 70, 99, 61, 1, 70, 1), VERAC_UPGRADED, (3, 3, 0, 0, 3, 3), True, claws=True),
    792: kit((99,) * 7, (14305, 16303, 14724, 16310, 16311, 7462, 17759, 14663, 18691, 15663),
             (4, 4, 0, 0, 1, 2), True),
}

# Offsets into view.npcs.array. The bodyguards sling melee, magic, and ranged.
STRONGSTACK, STEELWILL, GRIMSPIKE = 25, 50, 75


class Bot:
    def __init__(self):
        self.slam_due = -1
        self.distances = (0.0, 0.0, 0.0, 0.0)
        self.boss_was_alive = False
        self.respawn_at = 0
        self.last_protection = 0
        self.unblocked_hits = []

    def team(self, gold, levels, seats):
        if gold is None:
            from rs_rl.byok import anchor
            return anchor("graardor", gold, levels)
        return [TEAMS[levels]]

    def step(self, view):
        s, n = view.self.array, view.npcs.array
        masks = view.mask
        act = {}
        tick = view.tick
        targets = masks["target"]
        boss = bool(targets[1])
        small = self.levels == 380
        titan_team = self.levels >= 500
        timed_healing = small or self.levels == 500
        hp = float(s[0]) * 99
        max_hp = float(s[1]) * 99
        prayer = float(s[2]) * 99

        if not boss and self.boss_was_alive:
            self.respawn_at = tick + 77
        self.boss_was_alive = boss
        respawn_in = max(0, self.respawn_at - tick)

        if n[9] and n[11] and n[18]:
            self.slam_due = tick + ceil(self.distances[0] * 0.3)

        if timed_healing:
            self.record_hits(tick, n)

        self.distances = (
            hypot(float(n[3]), float(n[4])) * 16,
            hypot(float(n[28]), float(n[29])) * 16,
            hypot(float(n[53]), float(n[54])) * 16,
            hypot(float(n[78]), float(n[79])) * 16,
        )

        protection, threatened = self.protection(tick, s, n, boss, small)
        old_protection = 1 if s[17] else 2 if s[18] else 3 if s[19] else 0
        if protection != old_protection:
            if protection and masks["prayer"][protection]:
                act["prayer"] = protection
            elif old_protection and not protection:
                act["prayer"] = 4
        self.last_protection = protection if prayer > 0 and (
            protection == old_protection or "prayer" in act
        ) else old_protection

        guards = [target for target in (2, 3, 4) if targets[target]]
        target = 1 if boss else 0
        if not boss and guards and (self.levels != 792 or respawn_in > 5):
            bias = (0, 4, 7) if small else (0, 6, 2)
            distance_weight = 0.5 if self.levels == 440 else 0.85
            stickiness = 1 if self.levels == 500 else 2
            target = max(guards, key=lambda guard: self.guard_priority(
                s, n, guard, bias, distance_weight, stickiness
            ))

        if target:
            use_claws = (self.levels == 500 and boss and n[2] * 255 > 150
                         and s[6] <= 0.125 and masks["attack"][2])
            act["attack"], act["target"] = (2 if use_claws else 1), target
        boost_ready = s[6] == 0 or self.levels != 440
        if protection or target and boost_ready:
            if not s[20] and masks["boost"][1] and prayer > 0:
                act["boost"] = 1
        elif s[20]:
            act["boost"] = 2

        familiar = masks["familiar"]
        if familiar[2]:
            act["familiar"] = 2
        elif familiar[1] and titan_team:
            special_points = float(view.familiar.array[7])
            spend_surplus = self.levels == 500 and special_points >= 0.86
            if spend_surplus or boss and n[2] * 255 > 38:
                act["familiar"] = 1

        busy = boss and (s[6] == 0 or not n[16])
        if timed_healing:
            self.heal_on_respawn_clock(s, masks, act, tick, boss, respawn_in, hp, max_hp, prayer, busy, threatened, small)
        else:
            self.heal_during_cooldowns(s, masks, act, tick, boss, respawn_in, hp, max_hp, prayer, busy, threatened, bool(guards))
        return act

    @staticmethod
    def guard_priority(s, n, guard, bias, distance_weight, stickiness):
        b = (guard - 1) * 25
        distance = 0.0 if n[b + 16] else float(n[b + 5]) * 16
        return (bias[guard - 2] - distance_weight * distance
                - 0.06 * float(n[b + 2]) * 255 + stickiness * float(s[11 + guard]))

    def protection(self, tick, s, n, boss, small):
        """Check protection at swing time for melee and guards, and at impact for the slam."""
        boss_melee = boss and n[7] and n[8] == 0 and n[6]
        slam = boss and (tick == self.slam_due or s[56] and s[43] < 0.13)
        moving = int(bool(s[31]))
        extra = moving if small else 0
        magic = bool(n[57] and n[58] == 0 and self.distances[2] <= 10 + extra)
        missile = bool(n[82] and n[83] == 0 and self.distances[3] <= 7 + extra)
        strong = bool(n[32] and n[33] == 0 and (n[31] or moving and n[30] <= 0.125))
        prayer = 2 if slam else 3 if boss_melee else 1 if magic else 2 if missile else 3 if strong else 0
        return prayer, (magic and prayer != 1, missile and prayer != 2, strong and prayer != 3)

    def record_hits(self, tick, n):
        """Track only the unprotected guard attacks that can still land."""
        if self.unblocked_hits:
            self.unblocked_hits = [h for h in self.unblocked_hits if tick <= h[0] and n[h[1]]]
        for i, b, style, delay, most in ((1, STRONGSTACK, 3, 1, 15),
                                         (2, STEELWILL, 1, 2, 16),
                                         (3, GRIMSPIKE, 2, 1, 21)):
            if n[b+9] and n[b+7] and n[b+13] <= 0.063 and self.last_protection != style:
                extra = ceil(self.distances[i] * (0.5 if style == 1 else 0.3)) if style != 3 else 0
                self.unblocked_hits.append((tick - 1 + delay + extra, b, most))

    def heal_on_respawn_clock(self, s, masks, act, tick, boss, respawn_in, hp, max_hp, prayer, busy, threatened, small):
        pot, food = masks["potion"], masks["food"]
        incoming = sum(most for due, _, most in self.unblocked_hits if due == tick)
        following = sum(most for due, _, most in self.unblocked_hits if due == tick + 1)
        if threatened[2]:
            following += 15
        danger = max(incoming, 0.67 * (incoming + following)) + 5
        near_spawn = not boss and 0 < respawn_in <= (10 if small else 19)
        attack_boost = round(float(s[24]) * 20)
        strength_boost = round(float(s[25]) * 20)
        att_base = round(float(s[21]) * 99) - attack_boost
        str_base = round(float(s[22]) * 99) - strength_boost
        brew_amount = 2 + int(0.15 * max_hp)
        missing = max_hp - hp
        drink = 0
        low_prayer = prayer < 5
        eat_now = hp <= danger
        if pot[5] and missing >= brew_amount - 2 and (eat_now or not low_prayer):
            idle_heal = not boss and (missing >= 21 or near_spawn and hp < max_hp - 8)
            urgent_heal = boss and hp <= (38 if small else 30) and (not busy or not food[1] or hp <= 22)
            if (eat_now or idle_heal or urgent_heal) and (not boss or s[39] > 0.01 or hp <= 30):
                drink = 5
        if not drink:
            drained = min(attack_boost, strength_boost) < 0
            if pot[6] and (low_prayer or drained and (boss or near_spawn or missing <= 10)):
                if not busy or prayer < 1.5 or hp <= max(21, danger):
                    drink = 6
            elif pot[4] and low_prayer and (not busy or prayer < 1.5):
                drink = 4

        if not drink and (not busy or tick < 5 or hp <= max(21, danger)) and (boss or near_spawn or tick < 5):
            if pot[2] and strength_boost < 3 + int(0.15 * str_base):
                drink = 2
            elif pot[1] and attack_boost < 3 + int(0.15 * att_base):
                drink = 1
        if drink:
            act["potion"] = drink
        if drink == 5:
            hp += brew_amount
            missing -= brew_amount

        heal_cap = (31 if boss else 37) if small else (35 if boss else 42)
        if food[1] and (hp <= danger or missing >= 19 and (
                (hp <= heal_cap or near_spawn and missing >= 22) and (not busy or hp < 26))):
            act["food"] = 1

    @staticmethod
    def heal_during_cooldowns(s, masks, act, tick, boss, respawn_in, hp, max_hp, prayer, busy, threatened, guards):
        pot, food = masks["potion"], masks["food"]
        exposure = 16 * threatened[0] + 21 * threatened[1] + 15 * threatened[2]
        if s[43] <= 0.13 and s[58] and not s[56]:
            exposure += min(21, int(float(s[58]) * 99))
        missing = max_hp - hp
        safe_to_attack = hp > max(26, exposure + 9)
        preserve_attack = busy and safe_to_attack
        heal = hp < (45 if boss else 61) or hp <= exposure + 7 or (not boss and not guards and missing >= 21)
        brew = pot[5] and missing >= 0.15 * max_hp and (hp < 62 or not boss)

        if heal and not (brew and (not preserve_attack or hp < 24)):
            if food[1] and (missing >= 19 or hp <= exposure + 8) and not preserve_attack:
                act["food"] = 1

        near_spawn = not boss and 0 < respawn_in <= 15
        minimum_lost = 2 if boss or near_spawn else 4
        attack_boost, strength_boost = float(s[24]), float(s[25])
        att_base = round(float(s[21]) * 99 - attack_boost * 20)
        str_base = round(float(s[22]) * 99 - strength_boost * 20)
        low_prayer = prayer < 5
        restoring = pot[6] and min(attack_boost, strength_boost) < -0.02 and (
            boss or near_spawn or strength_boost < -0.9
        )

        if brew and (heal or not boss and (not guards or missing >= 24)):
            if (not preserve_attack or not food[1] or hp < 30) and ("food" not in act or hp < 25):
                if (not low_prayer or hp < 23) and (not boss or s[39] > 0 or hp < 30):
                    act["potion"] = 5
                    return

        if restoring and (not preserve_attack or low_prayer):
            act["potion"] = 6
        elif low_prayer and (pot[4] or pot[6]) and (not preserve_attack or prayer < 1.1):
            act["potion"] = 4 if pot[4] else 6
        elif not preserve_attack or tick < 6:
            if pot[2] and strength_boost * 20 < 5 + int(0.15 * str_base) - minimum_lost:
                act["potion"] = 2
            elif pot[1] and attack_boost * 20 < 5 + int(0.15 * att_base) - minimum_lost:
                act["potion"] = 1
