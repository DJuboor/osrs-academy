"""A fighter for each Duel Arena bracket and its tick-by-tick controller."""

MAGIC, RANGED, MELEE = 1, 2, 3
MORRIGANS_AXE = 13883
VESTAS_LONGSWORD = 13899
CLAY_DAGGER = 14305
DIVINE_SHIELD = 13740

# Adapt prayers, Soul Split threshold, brew at missing HP, brew for defence,
# restore at stat loss, boost margin, and Korasi's finishing threshold.
DEFAULT_TACTICS = (True, 0.78, 19, 15, 21, 8, 43)


class Bot:
    def team(self, gold, levels, seats):
        if gold is None:
            from rs_rl.byok import anchor
            return anchor("duel-byok", gold, levels)
        return [LOADOUTS[levels]]

    def _setup(self):
        fields = dict(field.split("=", 1) for field in self.loadout.split(";") if "=" in field)
        worn, *spares = [tuple(map(int, group.split(","))) for group in fields["sets"].split("/")]
        self.attack, self.defence, self.strength, self.max_hp, self.ranged, _, _ = map(int, fields["stats"].split(","))
        self.weapon = worn[0]
        self.throwing = self.weapon == MORRIGANS_AXE
        self.fast_dagger = self.weapon == CLAY_DAGGER
        self.has_range_backup = any(16012 in gear for gear in spares)
        self.soul_split = fields["smite"] == "1"
        self.divine = DIVINE_SHIELD in worn
        (
            self.adaptive, self.soul_weight, self.brew_missing, self.brew_defence,
            self.restore_deficit, self.boost_margin, self.korasi_limit,
        ) = TACTICS.get(self.levels, DEFAULT_TACTICS)
        self.prebrew, self.renew, self.finish, self.brew_on_impact = CONSUMABLES.get(self.levels, (0, 0, 0, 0))
        self.last_foe_style = 0
        self.last_foe_context = 0
        self.foe_transitions = [[0, 0, 0, 0] for _ in range(4)]
        self.foe_replies = [[0, 0, 0, 0] for _ in range(32)]
        self.last_special = -20

    def step(self, view):
        if view.tick == 0 or not hasattr(self, "weapon"):
            self._setup()
        s, o, fight, gear, masks = view.self, view.opponent, view.fight, view.gear, view.mask
        tick = view.tick
        hp = round(s.hitpoints * 99)
        points = s.prayer * 99
        distance = o.distance * 10
        adjacent = bool(fight.in_melee_range)
        due = s.ticks_to_next_attack == 0
        enemy_due = o.ticks_to_next_attack == 0
        prayer_mask = masks["prayer"]

        # The worn model of a thrown axe appears in the melee column. Its
        # ranged levels and its actual attack animations identify its style.
        if o.weapon_ranged or (o.weapon_melee and o.ranged_base > 0.68 and o.attack_base < 0.38):
            foe_style = RANGED
        elif o.weapon_magic and o.magic_base > 0.5:
            foe_style = MAGIC
        else:
            foe_style = MELEE
        protect = self._protect(s, o, fight, foe_style, distance, prayer_mask) if self.adaptive else foe_style
        if not prayer_mask[protect]:
            protect = next((p for p in (MAGIC, RANGED, MELEE) if prayer_mask[p]), 0)
        act = {"prayer": protect} if protect else {}

        attack, special = 0, 1
        melee_mask = masks["melee"]
        can_melee = masks["attack"][MELEE] and melee_mask[1]
        if can_melee:
            attack = MELEE
        if self.has_range_backup and masks["attack"][RANGED] and not can_melee:
            attack = RANGED

        pending = fight.pending_on_opponent * o.hitpoints_base * 99
        remaining = round(o.hitpoints_now * 99) - pending
        if s.ticks_to_next_attack <= 0.125 and tick > self.last_special:
            if (self.fast_dagger and melee_mask[18] and (adjacent or s.under_opponent)
                    and 8 < remaining <= self.korasi_limit and s.strength_level * 99 >= 82):
                attack, special = MELEE, 18
            elif (self.weapon == VESTAS_LONGSWORD and melee_mask[18] and adjacent
                  and 12 < remaining <= 46 and s.strength_level * 99 >= 94):
                attack, special = MELEE, 18
            elif (self.weapon == VESTAS_LONGSWORD and melee_mask[14] and (adjacent or s.under_opponent)
                  and remaining > 7 and (attack == MELEE or remaining < 48)):
                attack, special = MELEE, 14
            elif self.throwing and melee_mask[14] and distance <= 5 and remaining > 13:
                attack, special = MELEE, 14
            if (attack == RANGED and masks["attack"][5] and due
                    and 13 < remaining <= 55 and distance <= 8.0):
                attack = 5
            if special != 1 or attack == 5:
                self.last_special = tick

        exposed = foe_style != MELEE or adjacent or (distance < 2 and not o.frozen_ticks)
        if self.soul_split and attack and due and prayer_mask[4]:
            if not enemy_due or not exposed:
                act["prayer"] = 4
            elif self.soul_weight and hp >= self.max_hp * 0.57 and o.prayer_now * 99 > 0.5:
                if attack in (RANGED, 5):
                    damage = fight.my_ranged_hit_chance * fight.my_ranged_max_hit * 99
                    damage *= 0.6 if o.protect_missiles else 1.0
                elif self.throwing:
                    damage = 24.0 * (0.6 if o.protect_missiles else 1.0)
                else:
                    damage = fight.my_melee_hit_chance * fight.my_melee_max_hit * 99
                    damage *= 0.6 if o.protect_melee else 1.0
                    if not adjacent and not s.under_opponent:
                        damage /= 1.0 + 0.45 * distance
                if special != 1:
                    damage *= 1.65
                threat = gear.opp_weapon_hit_chance * gear.opp_weapon_max_hit * 99
                if protect != foe_style:
                    threat *= 1.20
                if foe_style == MAGIC:
                    threat = max(threat, 13.0)
                if o.special_bar_shown:
                    threat *= 1.45
                if self.divine:
                    threat *= 0.80
                weight = self.soul_weight
                if o.prayer_now < 0.18:
                    weight *= 1.25
                if hp < self.max_hp - 4:
                    weight *= 1.18
                if damage * weight > threat and (adjacent or attack != MELEE or self.throwing):
                    act["prayer"] = 4

        self._supplies(act, masks, s, o, gear, hp, points, tick, due, adjacent, foe_style, distance, remaining)
        if attack:
            act["attack"] = attack
        if attack == MELEE:
            act["melee"] = special
        return act

    def _protect(self, s, o, fight, style, distance, mask):
        near = distance < 1.75
        overhead = MELEE if s.protect_melee else RANGED if s.protect_missiles else MAGIC if s.protect_magic else 0
        if o.attacked and self.last_foe_style:
            actual = MELEE if o.attack_melee else RANGED if o.attack_ranged else MAGIC
            self.foe_transitions[self.last_foe_style][actual] += 1
            self.foe_replies[self.last_foe_context][actual] += 1
        # Condition the next style on the visible weapon, the overhead the
        # opponent saw, and whether melee was in reach.
        context = style * 8 + overhead * 2 + near
        self.last_foe_style, self.last_foe_context = style, context
        if not mask[style] or o.ticks_to_next_attack > 0:
            return style
        specific = self.foe_replies[context]
        general = self.foe_transitions[style]
        if sum(general) < 3:
            return style
        weights = [0.0, 0.0, 0.0, 0.0]
        weights[style] = 3.0
        hits = (
            0.0, fight.opp_magic_hit_chance * fight.opp_magic_max_hit,
            fight.opp_ranged_hit_chance * fight.opp_ranged_max_hit,
            fight.opp_melee_hit_chance * fight.opp_melee_max_hit,
        )
        for option in (MAGIC, RANGED, MELEE):
            if mask[option]:
                strength = 1.0
                if option != style and hits[option]:
                    strength = min(1.5, max(0.75, hits[option] / max(hits[style], 0.06)))
                weights[option] += (2.2 * specific[option] + 0.45 * general[option]) * strength
        if o.frozen_ticks and not near:
            weights[MELEE] *= 0.1
        return max((p for p in (MAGIC, RANGED, MELEE) if mask[p]), key=weights.__getitem__)

    def _supplies(self, act, masks, s, o, gear, hp, prayer, tick, due, adjacent, foe_style, distance, remaining):
        potions = masks["potion"]
        attack = round(s.attack_level * 99)
        strength = round(s.strength_level * 99)
        ranged = round(s.ranged_level * 99)
        defence = round(s.defence_level * 99)
        have_brew = s.potion_5_doses > 0
        hit = gear.opp_weapon_max_hit * 99
        if foe_style == MAGIC:
            hit = max(31, hit)
        if foe_style == RANGED and o.weapon_speed >= 1.0:
            hit *= 1.5
        if o.special_bar_shown:
            hit *= 1.55
        if act.get("prayer") == foe_style:
            hit *= 0.65
        if self.divine and prayer > 9:
            hit *= 0.76
        if foe_style == MELEE and o.frozen_ticks and not adjacent:
            hit = 0.0
        if s.incoming_ticks:
            hit *= 1.10
        danger = max(28, min(62, int(hit + 15)))
        missing = self.max_hp - hp
        food, combo = masks["food"][1], masks["karambwan"][1]
        if food and (hp <= max(21, danger - 6) or (not have_brew and missing >= 26)):
            act["food"] = 1
        if combo and ((hp <= danger - 13 and not food) or (hp <= danger - 22 and food)
                      or (not have_brew and not food and missing >= 25)):
            act["karambwan"] = 1

        deficit = self.ranged - ranged if self.throwing else max(self.attack - attack, self.strength - strength)
        low_prayer = 19 if self.divine else 9
        low_health = hp <= danger and not (act.get("food") and hp > danger - 10)

        # Drinking on the weapon's cooldown keeps the next swing on time.
        # Save solid food for damage that could arrive before another dose.
        safe_tick = not due or not s.attacking_opponent
        soft_brew = (missing >= self.brew_missing or
                     (defence <= self.defence and missing >= self.brew_defence) or
                     (safe_tick and missing >= self.brew_missing - 4))
        opening = tick <= 2 and defence <= self.defence and distance > (5.1 if self.throwing else 2.1)
        threshold = self.restore_deficit
        if not safe_tick and hp > self.max_hp - 43 and tick > 2:
            threshold += 5
            soft_brew = soft_brew and missing >= self.brew_missing + 7
        boost_margin = self.boost_margin + self.renew if safe_tick else max(0, self.boost_margin - 5)
        if self.finish and remaining < self.finish and hp >= danger + 14:
            soft_brew = False
        if (self.brew_on_impact and 0 < s.incoming_ticks <= 0.25 and hp < self.max_hp + 10
                and defence <= self.defence + 9 and (safe_tick or hp < self.max_hp - 5)):
            soft_brew = True
        if self.prebrew and tick <= self.prebrew and defence <= self.defence and safe_tick:
            opening = True

        if potions[1] and low_health:
            act["potion"] = 1
        elif potions[2] and (prayer <= low_prayer or deficit >= threshold):
            act["potion"] = 2
        elif potions[1] and (soft_brew or opening):
            act["potion"] = 1
        elif potions[5] and ranged <= self.ranged + (boost_margin if have_brew else max(6, boost_margin)):
            act["potion"] = 5
        elif potions[4] and strength <= self.strength + (boost_margin if have_brew else max(8, boost_margin)):
            act["potion"] = 4
        elif potions[3] and attack <= self.attack + (boost_margin if have_brew else max(8, boost_margin)):
            act["potion"] = 3
        elif potions[2] and (prayer < low_prayer + 8 or (not have_brew and deficit >= 7)):
            act["potion"] = 2


# After the weapons, each loadout lists its worn armour and jewellery.
LOADOUTS = {
    350: (
        'stats=1,70,1,98,99,80,1;sets=13883,1163,10499,1712,2503,2497,2491,1201,4131,2550;'
        'items=;food=385x6;combo=3144x3;pots=0,0,0,3,10,4;'
        'boosts=40,42;eagle=0;mystic=0;smite=0;ammo=13883x30;runes=0;book=modern;quests=;curses=1'
    ),
    450: (
        'stats=1,99,1,99,99,92,59;sets=13883,13896,10499,1712,13887,2497,7462,13736,6328,2550;'
        'items=;food=385x2;combo=3144x0;pots=0,0,0,3,17,6;'
        'boosts=40,42;eagle=0;mystic=0;smite=1;ammo=13883x135;runes=0;book=modern;quests=;curses=1'
    ),
    560: (
        'stats=99,99,99,99,1,95,68;sets=13899,13896,6570,6585,13884,13890,7462,11283,11732,2550;items=14484;food=385x1;combo=3144x0;pots=3,3,0,0,13,6;boosts=48;eagle=0;mystic=0;smite=1;ammo=0x0;runes=0;book=modern;quests=;curses=1'
    ),
    693: (
        'stats=99,99,99,99,99,99,99;sets=14305,14693,14690,17234,17423,17335,7462,13740,17672,2550/16012;'
        'items=16590;food=385x0;combo=3144x0;pots=3,3,0,0,13,7;'
        'boosts=48;eagle=1;mystic=0;smite=1;ammo=9245x380;runes=0;book=modern;quests=;curses=1'
    ),
}

TACTICS = {450: (True, 0, 19, 15, 21, 8, 43), 560: (False, 0, 9, 4, 13, 13, 41), 693: (False, 0, 14, 4, 22, 13, 58)}
CONSUMABLES = {560: (1, 4, 0, 0), 693: (4, 7, 0, 0)}
