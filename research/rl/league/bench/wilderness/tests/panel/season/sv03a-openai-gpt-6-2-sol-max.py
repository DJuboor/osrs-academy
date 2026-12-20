"""Wilderness combat policy and one sealed loadout for each bracket."""

TEAMS = {
    1_000_000: (
        'stats=1,99,1,99,99,92,59;'
        'sets=13883,10499,1712,2503,7462,6328,2550,6326,2497,13734;'
        'items=;'
        'food=385x9;'
        'combo=3144x3;'
        'pots=0,0,0,2,9,4;'
        'boosts=40,42;'
        'eagle=0;'
        'mystic=0;'
        'smite=1;'
        'ammo=13883x29;'
        'runes=0;'
        'book=modern;'
        'quests=;'
        'curses=1'
    ),
    10_000_000: (
        'stats=1,99,1,99,99,92,59;'
        'sets=13736,7462,2550,13883,13876,13870,13873,10499,6328,6585;'
        'items=;'
        'food=385x7;'
        'combo=3144x2;'
        'pots=0,0,0,2,11,5;'
        'boosts=40,42;'
        'eagle=0;'
        'mystic=0;'
        'smite=1;'
        'ammo=13883x97;'
        'runes=0;'
        'book=modern;'
        'quests=;'
        'curses=1'
    ),
    100_000_000: (
        'stats=78,78,99,98,1,95,1;'
        'sets=13899,13896,6585,6570,7462,11732,2550,13887,13890,14671/14484/4153;'
        'items=;'
        'food=385x3;'
        'combo=3144x2;'
        'pots=3,3,0,0,10,4;'
        'boosts=48;'
        'eagle=0;'
        'mystic=0;'
        'smite=1;'
        'ammo=0x0;'
        'runes=0;'
        'book=modern;'
        'quests=;'
        'curses=1'
    ),
    None: (
        'stats=99,99,99,99,99,99,99;'
        'sets=14305,14663,7462,14664,17423,17335,17672,16303,18691,2550/14484/4153;'
        'items=;'
        'food=385x5;'
        'combo=3144x2;'
        'pots=1,2,0,0,11,4;'
        'boosts=48;'
        'eagle=0;'
        'mystic=0;'
        'smite=1;'
        'ammo=0x0;'
        'runes=0;'
        'book=modern;'
        'quests=;'
        'curses=1'
    ),
}


DIRECTIONS = (
    (0, 1), (1, 1), (1, 0), (1, -1),
    (0, -1), (-1, -1), (-1, 0), (-1, 1),
)


def combat_level(attack, strength, defence, hp, ranged, magic, prayer):
    offence = max(attack + strength, 3 * (ranged // 2), 3 * (magic // 2))
    return (10 * (defence + hp + prayer // 2) + 13 * offence) // 40


def levels_of(player):
    return tuple(round(99 * x) for x in (
        player.attack_base, player.strength_base, player.defence_base, player.hitpoints_base,
        player.ranged_base, player.magic_base, player.prayer_base,
    ))


class Bot:
    brew_target = 77
    food_target = 46
    buff_gap = 10
    kite_axes = False

    def __init__(self):
        self.initialized = False
        self.special = 0
        self.special_tick = -20
        self.special_energy = 100
        self.first_dagger = True
        self.last_swing_style = 0
        self.last_swing_tick = -20
        self.last_walk = 0
        self.previous_xy = None
        self.opp_spec = 100
        self.active = False
        self.last_context = None
        self.style_votes = [[0, 0, 0] for _ in range(12)]

    def team(self, gold, levels, seats):
        if gold is None:
            from rs_rl.byok import anchor
            return anchor("wilderness", gold, levels)
        return [TEAMS[gold]]

    def initialize(self, s, o):
        ours = levels_of(s)
        theirs = levels_of(o)
        self.attack, self.strength, _, self.max_hp, self.ranged, _, self.prayer = ours
        self.min_level = abs(combat_level(*ours) - combat_level(*theirs))
        self.melee_primary = self.attack >= 50 and self.strength >= 50
        self.throwing_axe = not self.melee_primary and s.set_1_speed == .625 and s.set_1_melee
        self.maxed = self.melee_primary and self.ranged == 99
        self.initialized = True

    def retreat(self, x, y, level, tick):
        horizontal = 0 if x == 0 else -1 if x > 0 else 1
        vertical = 0 if y == 0 else -1 if y > 0 else 1
        if (vertical < 0 and level <= max(11, self.min_level) + 1 or
                vertical > 0 and level >= 41):
            vertical = 0
        if horizontal == 0 and vertical == 0:
            horizontal = 1 if tick % 6 < 3 else -1
        direction = DIRECTIONS.index((horizontal, vertical)) + 1
        if self.previous_xy == (x, y) and self.last_walk == direction:
            direction = (direction + (1 if tick % 2 else 5)) % 8 + 1
            if level <= max(11, self.min_level) + 1 and direction in (4, 5, 6):
                direction = 1
        self.previous_xy = (x, y)
        self.last_walk = direction
        return direction

    def choose_consumables(self, act, s, o, f, mask, hp, danger, reach, foe_can_hit):
        prayer = s.prayer * 99
        pots = mask["potion"]
        my_wait = s.ticks_to_next_attack > 0
        incoming = s.incoming_ticks > 0
        gain = self.max_hp * .15
        melee = self.melee_primary and (reach != 2 or self.ranged < 65)

        if melee:
            a = s.attack_level * 99
            st = s.strength_level * 99
            missing_a = self.attack + 5 + int(.15 * self.attack) - a
            missing_s = self.strength + 5 + int(.15 * self.strength) - st
            buff = 3 if pots[3] and (not pots[4] or missing_a > missing_s + 2) else 4
            buff_gap = missing_a if buff == 3 else missing_s
            drained = min(a - self.attack, st - self.strength)
        else:
            r = s.ranged_level * 99
            buff = 5
            buff_gap = self.ranged + 4 + self.ranged // 10 - r
            drained = r - self.ranged

        # Include the threat of a special before saving healing for the attack cooldown.
        protect = act.get("prayer", 0) == danger
        if danger == 3:
            normal_top = max(f.opp_melee_max_hit * 99,
                             (.5 + (o.strength_now * 119 + 8) * (o.weapon_strength * 150 + 94) / 640))
        elif danger == 2:
            normal_top = max(f.opp_ranged_max_hit * 99,
                             (.5 + (o.ranged_now * 114 + 11) * (o.weapon_strength * 150 + 64) / 640))
        else:
            normal_top = max(34, f.opp_magic_max_hit * 99)
        normal_top = max(8, min(85, normal_top))
        likely_top = normal_top * (.65 if protect else 1.0)
        if not foe_can_hit:
            likely_top *= .65 if incoming else .35

        special_ready = self.opp_spec >= 25 and danger == 3 and o.attack_base >= .60 and foe_can_hit
        burst = (12 if o.weapon_spec_cost >= .24 else 8) if special_ready else 0
        if o.special and incoming:
            burst += 9
        reserve = max(26, min(76, max(self.food_target, likely_top + burst + 9)))
        if not foe_can_hit and not incoming:
            reserve = min(reserve, 35)

        safe_window = my_wait or not s.attacking_opponent or reach == 0
        if hp < reserve - 17 and mask["karambwan"][1] and (foe_can_hit or incoming):
            act["karambwan"] = 1
        if mask["food"][1] and hp < reserve and (not pots[1] or hp < reserve - 9 or drained < -17):
            act["food"] = 1
        if hp <= max(reserve + 1, self.brew_target if safe_window else 0) and pots[1] and (
                drained >= -12 or hp < reserve or prayer >= 12 and not mask["food"][1]):
            if hp < reserve + 4 or my_wait or not s.attacking_opponent or not foe_can_hit:
                act["potion"] = 1
        elif pots[2] and (prayer < 15 or safe_window and (prayer < 24 or drained < -5) or drained < -15):
            act["potion"] = 2
        elif pots[6] and prayer < (25 if safe_window else 14):
            act["potion"] = 6
        elif pots[buff] and (buff_gap > self.buff_gap and safe_window or buff_gap > (15 if self.maxed else 22)):
            act["potion"] = buff
        elif pots[1] and not foe_can_hit and safe_window and hp <= self.max_hp - gain:
            act["potion"] = 1

        if not self.active and not foe_can_hit and not incoming:
            if pots[1] and hp <= self.max_hp and not s.attacking_opponent:
                act["potion"] = 1
            elif pots[buff] and buff_gap > self.buff_gap:
                act["potion"] = buff
        if hp >= self.max_hp - 4 and prayer < 9 and pots[2]:
            act["potion"] = 2

    def step(self, view):
        s, o, f, w = view.self, view.opponent, view.fight, view.wild
        mask = view.mask
        if not w.in_wild or w.dying or w.opp_dying:
            return {}
        if not self.initialized:
            self.initialize(s, o)
        if self.min_level > 41:
            return {}

        tick = view.tick
        enemy_hp = round(o.hitpoints_now * 99)
        hp = round(s.hitpoints * 99)
        distance = o.distance * 10
        level = round(w.level * 41)
        x, y = round(o.dx * 10), round(o.dy * 10)
        prayer_mask = mask["prayer"]
        attacks = mask["attack"]
        melee_mask = mask["melee"]
        walk_mask = mask["walk"]
        ready = s.ticks_to_next_attack == 0
        foe_ready = o.ticks_to_next_attack == 0

        if o.attacked:
            self.active = True
            self.last_swing_style = 1 if o.attack_magic else 2 if o.attack_ranged else 3
            self.last_swing_tick = tick
            if self.last_context is not None:
                votes = self.style_votes[self.last_context]
                votes[self.last_swing_style - 1] += 1
            if o.special:
                self.opp_spec = max(0, self.opp_spec - max(25, round(o.weapon_spec_cost * 100)))
        if tick % 51 == 0:
            self.opp_spec = min(100, self.opp_spec + 10)
        danger = 1 if o.weapon_magic else 2 if o.weapon_ranged else 3
        overhead = 1 if s.protect_magic else 2 if s.protect_missiles else 3 if s.protect_melee else 0
        # Throwing axes use the melee loadout head but launch ranged attacks.
        if danger == 3 and (o.weapon_speed == .625 and o.weapon_accuracy == 0 and
                            o.weapon_strength == 0 and o.ranged_base >= .78):
            danger = 2
        self.last_context = (danger - 1) * 4 + overhead
        votes = self.style_votes[self.last_context]
        if f.opp_hit_confidence >= .25 and max(f.opp_hit_melee, f.opp_hit_ranged, f.opp_hit_magic) < .95:
            most = max(range(3), key=votes.__getitem__)
            if votes[most] >= 4 and 4 * votes[most] >= 3 * sum(votes):
                danger = most + 1
        if danger == 3 and tick - self.last_swing_tick <= 3 and self.last_swing_style == 1 and distance > 2:
            danger = 1
        foe_can_hit = distance <= (2.3 if danger == 3 else 8.0 if danger == 2 else 10.0)
        if o.frozen_ticks and danger == 3 and not f.in_melee_range:
            foe_can_hit = False
        if not w.in_range:
            foe_can_hit = False

        act = {}
        if prayer_mask[danger]:
            act["prayer"] = danger
        if mask["wild"][5] and walk_mask[1]:
            act["wild"] = 5

        if attacks[3] and melee_mask[1] and (self.melee_primary or self.throwing_axe):
            choice = 3
        elif attacks[2]:
            choice = 2
        else:
            choice = 0

        attack_style = 2 if choice == 3 and self.throwing_axe else choice
        reach = attack_style
        if (reach == 3 and not f.in_melee_range or
                reach == 2 and distance > (5.1 if self.throwing_axe else 8.1)):
            reach = 0
        self.choose_consumables(act, s, o, f, mask, hp, danger, reach, foe_can_hit)

        if level < self.min_level and walk_mask[1]:
            act["walk"] = 1
            return act
        if not w.in_range and w.opp_level * 41 < self.min_level - .1:
            if walk_mask[1] and s.attacking_opponent:
                act["walk"] = 1
            return act
        if s.under_opponent and not s.acts_first and walk_mask[1] and (f.opp_moving == 0 or f.opp_freeze_immunity == 0):
            act["walk"] = self.retreat(x, y, level, tick)
            return act

        if self.kite_axes and attack_style == 2 and not self.melee_primary and danger == 3 and walk_mask[1]:
            gap = 3.6 if self.throwing_axe else 5.2
            can_create_space = o.frozen_ticks and distance <= 2.1 or (
                o.attacking_you and distance < gap and not o.frozen_ticks)
            if can_create_space and (not ready or act.get("potion") and s.attacking_opponent):
                act["walk"] = self.retreat(x, y, level, tick)
                return act

        if not choice and not self.melee_primary and not attacks[2] and walk_mask[1] and w.in_range:
            if self.active and s.dealt_total > s.taken_total + .02 and (o.attacking_you or distance < 6):
                if distance < 8 or not f.moving:
                    act["walk"] = self.retreat(x, y, level, tick)
                return act

        if choice:
            act["attack"] = choice
        elif distance > 2.1 and walk_mask[9] and not f.moving and not s.attacking_opponent:
            act["walk"] = 9
        if choice == 3:
            # A switched special needs time to arm. An adjacent maul can hit immediately.
            act["melee"] = 1
            can_spec = self.melee_primary and f.in_melee_range and not act.get("food") and not act.get("karambwan")
            if can_spec:
                pending = f.pending_on_opponent * o.hitpoints_base * 99
                remaining = enemy_hp - pending if f.ticks_to_my_hit <= .25 else enemy_hp
                energy = round(s.special_energy * 100)
                if self.special and energy >= self.special_energy and tick <= self.special_tick + 4 and melee_mask[self.special]:
                    act["melee"] = self.special
                    if hp >= 52:
                        act.pop("potion", None)
                else:
                    self.special = 0
                    if melee_mask[4] and s.attacking_opponent and (
                            0 < remaining <= (27 if o.protect_melee else 43) and enemy_hp > 5):
                        act["melee"] = 4
                    elif melee_mask[3] and s.ticks_to_next_attack <= .125 and (
                            5 < remaining <= (39 if o.protect_melee else 61) and not (self.maxed and o.protect_melee)):
                        act["melee"] = 3
                    elif melee_mask[5] and s.ticks_to_next_attack <= .125 and not self.maxed and (
                            self.first_dagger and enemy_hp > 60 and not melee_mask[3] or
                            5 < remaining <= (29 if o.protect_melee else 43)):
                        act["melee"] = 5
                        self.first_dagger = False
                    if act["melee"] != 1:
                        self.special = act["melee"]
                        self.special_tick = tick
                        self.special_energy = energy
        # A protection prayer applies when the opponent launches its attack.
        if (prayer_mask[4] and reach and ready and not act.get("food") and
                not act.get("karambwan") and not act.get("potion")):
            safe = not foe_ready or not foe_can_hit
            if not safe and hp >= 73 and self.prayer >= 92:
                if attack_style == 3:
                    output = f.my_melee_hit_chance * f.my_melee_max_hit
                    output *= .62 if o.protect_melee else 1
                else:
                    output = f.my_ranged_hit_chance * f.my_ranged_max_hit
                    output *= .62 if o.protect_missiles else 1
                if danger == 3:
                    received = f.opp_melee_hit_chance * f.opp_melee_max_hit
                elif danger == 2:
                    received = f.opp_ranged_hit_chance * f.opp_ranged_max_hit
                else:
                    received = f.opp_magic_hit_chance * f.opp_magic_max_hit
                safe = f.opp_hit_confidence > .25 and output > max(.065, 2.6 * received)
            if safe and (hp < self.max_hp - 6 or o.prayer_now > 0):
                act["prayer"] = 4
        return act
