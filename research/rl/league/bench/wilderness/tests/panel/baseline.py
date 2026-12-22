# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The wilderness baseline: a tank on the Ancient Curses in every bracket, armoured before anything else.

With a million coins it is a mage in mystic robes, a dragon dagger in the pack; with ten million it throws Morrigan's
axes from behind Vesta's and Statius's armour; with a hundred million it casts in Ahrim's robes behind a dragonfire
shield, dragon claws in the pack; with everything it swings Vesta's longsword under Turmoil, barrages with Zuriel's
staff and finishes with dragon claws and a granite maul.

It prays the Deflect of the swing it expects (the weapon in the opponent's hands, corrected by what its swings turned
out to be), and flicks to Soul Split on its own swing when the opponent's is not due. It heals with brews and restores
what they drain, keeps its hitpoints above what the opponent's best swing and a special could take, eats only when a
sip is not enough, and saves its specials for an opponent they can finish.

Where it carries a staff it freezes, and fights from under the frozen: nobody can attack from the tile the other stands
on, so no style reaches it there. A cast comes round every three ticks, and in, out and the cast take three: it stands
under between its own casts at no cost, and hurt it stays there to drink back to full, until the ice is about to give.
A mage throws its special in from there: the swing steps out by itself, on an opponent praying against the barrages.
Frozen itself with the opponent under it, it drinks as freely, the prayer up against what will step out."""

# a mage's runes pay for 140 barrages; the special's weapon and a free slot for the shield take the food's room
TEAMS = {
    # its runes come one by one: a caster whose runes come as a set is on the standard book half the time
    1_000_000: "stats=60,99,1,95,1,95,99;sets=4675,13734,10828,4091,4093,1712,2414,7462,4131,2550/5698;items=;"
               "food=385x1;combo=3144x1;pots=0,0,0,0,11,9;boosts=;eagle=0;mystic=1;smite=1;ammo=0x0;runes=0;"
               "book=ancient;quests=;curses=1;more_runes=560x560,565x280,555x840,566x70",
    # Leech Ranged and Leech Defence go on with the axes
    10_000_000: "stats=1,99,1,99,99,92,59;sets=13883,10499,1712,13887,7462,11732,2550,13896,13873,13736;items=;"
                "food=385x7;combo=3144x2;pots=0,0,0,2,11,5;boosts=40,42;eagle=0;mystic=0;smite=1;ammo=13883x97;runes=0;"
                "book=modern;quests=;curses=1",
    100_000_000: "stats=60,99,1,95,1,95,99;sets=4675,11283,13896,4712,4714,6585,2414,7462,11732,2550/14484;items=;"
                 "food=385x0;combo=3144x1;pots=0,0,0,0,11,9;boosts=;eagle=0;mystic=1;smite=1;ammo=0x0;runes=0;"
                 "book=ancient;quests=;curses=1;more_runes=560x560,565x280,555x840,566x70",
    None: "stats=99,99,99,99,99,99,99;sets=13899,13740,6585,14663,7462,11732,6737,13887,13890,13896/13867,2414;"
          "items=14484,4153;food=385x0;combo=3144x1;pots=1,1,0,0,8,7;boosts=48;eagle=0;mystic=0;smite=1;ammo=0x0;"
          "runes=0;book=ancient;quests=;curses=1;more_runes=560x560,565x280,555x840,566x70",
}

MAGIC, RANGED, MELEE = 1, 2, 3  # an attack's style, the attack head's option and the prayer head's protection from it
SOUL_SPLIT = 4  # the prayer head's fourth on the curses
ICE, BLOOD = 1, 2  # the mage head's barrages
BREW, RESTORE, SUPER_ATTACK, SUPER_STRENGTH, RANGING = 1, 2, 3, 4, 5  # the potion head
CAST_WAIT = 3  # ticks from one cast to the next
UNDER, THAW = .8, 3  # the share of its hitpoints that sends it under a frozen opponent to heal, the ticks of ice it leaves before
CLAWS, MAUL, DAGGER = 3, 4, 5  # the melee head's specials
CLAW_TOP, MAUL_TOP, DAGGER_TOP = 1.3, .8, 1.5  # the most each is trusted to take, in the hardest hits of its weapon
STAVES = ("4675", "4710", "13867")
AXE, KNIFE = "13883", "5667"  # thrown weapons: the axe sits on the melee head, the knife on the ranged one
STEPS = ((0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1))  # walk 1-8, north first


def combat_level(e):
    """An entry's combat level from its static levels."""
    att, strength, defence, hp, ranged, magic, prayer = (
        round(99 * e[k + "_base"]) for k in ("attack", "strength", "defence", "hitpoints", "ranged", "magic", "prayer"))
    return (10 * (defence + hp + prayer // 2) + 13 * max(att + strength, 3 * (ranged // 2), 3 * (magic // 2))) // 40


class Bot:
    def team(self, gold, levels, seats):
        return [TEAMS[gold]]

    def __init__(self):
        self.ready = False
        self.cast_at = -9  # the tick of its last cast
        self.resting = False  # it stays under the opponent until it is whole
        self.fought = False  # the opponent has swung at it
        self.swung = (0, -9)  # the opponent's last swing: its style and tick
        self.context = None  # what it saw before the opponent's next swing: the weapon's style and its own overhead
        self.votes = [[0, 0, 0] for _ in range(12)]  # by context, the styles the swings turned out to be
        self.after = [[0, 0, 0] for _ in range(4)]  # by the last swing's style, the next ones', the recent weighing most
        self.opp_energy = 100  # the opponent's special energy, counted from its specials
        self.special = (0, 0, 0)  # the special it is waiting on: the option, the tick it was clicked, the energy then
        self.walked = (-9, 0)  # its last walk away: the tick and the walk
        self.refused = [-9] * 8  # by walk, the tick the ground last refused it

    def setup(self, view):
        s = view.self
        weapon = getattr(self, "loadout", "").partition("sets=")[2].partition(",")[0]
        self.style = MAGIC if weapon in STAVES else RANGED if weapon in (AXE, KNIFE) else MELEE
        self.head = RANGED if weapon == KNIFE else MELEE
        self.caster = "book=ancient" in getattr(self, "loadout", "")
        self.max_hp = round(99 * s.hitpoints_base)
        self.attack, self.strength, self.ranged = (round(99 * s[k]) for k in ("attack_base", "strength_base", "ranged_base"))
        # the two can attack each other only this deep: the difference of their combat levels
        self.depth = abs(combat_level(s) - combat_level(view.opponent))
        self.ready = True

    def watch(self, view):
        """The opponent's last swing: what it was, against what was seen before it, and the special energy it cost."""
        o, tick = view.opponent, view.tick
        if o.attacked:
            style = MAGIC if o.attack_magic else RANGED if o.attack_ranged else MELEE
            if self.context is not None:
                self.votes[self.context][style - 1] += 1
            after = self.after[self.swung[0]]
            after[:] = [.7 * n for n in after]
            after[style - 1] += 1
            self.fought, self.swung = True, (style, tick)
            if o.special:
                self.opp_energy = max(0, self.opp_energy - max(25, round(100 * o.weapon_spec_cost)))
        if tick % 50 == 0:
            self.opp_energy = min(100, self.opp_energy + 10)

    def threat(self, view, distance):
        """The style of the opponent's next swing."""
        s, o, f = view.self, view.opponent, view.fight
        style = MAGIC if o.weapon_magic else RANGED if o.weapon_ranged else MELEE
        if style == MELEE and not o.weapon_accuracy and not o.weapon_strength and o.ranged_base >= .78:
            style = RANGED  # a thrown weapon shows as a melee one with no bonuses
        overhead = MAGIC if s.protect_magic else RANGED if s.protect_missiles else MELEE if s.protect_melee else 0
        self.context = (style - 1) * 4 + overhead
        votes, after = self.votes[self.context], self.after[self.swung[0]]
        most, next_ = max(range(3), key=votes.__getitem__), max(range(3), key=after.__getitem__)
        if after[next_] > 2.1 and 4 * after[next_] >= 3 * sum(after):
            style = next_ + 1  # an opponent that switches as it swings: its last swing says what follows
        elif votes[most] >= 4 and 4 * votes[most] >= 3 * sum(votes) and f.opp_hit_confidence >= .25:
            style = most + 1  # one that swings another style than its weapon shows, time after time
        if style == MELEE and distance > 2 and self.swung[0] == MAGIC and view.tick - self.swung[1] <= 3:
            style = MAGIC  # a caster holding a melee weapon between casts
        return style

    def top_hit(self, view, style):
        """The most the opponent's ordinary swing in a style can take, from its last one or from what it shows."""
        o, f = view.opponent, view.fight
        if style == MELEE:
            top = max(99 * f.opp_melee_max_hit, .5 + (119 * o.strength_now + 8) * (150 * o.weapon_strength + 94) / 640)
        elif style == RANGED:
            top = max(99 * f.opp_ranged_max_hit, .5 + (114 * o.ranged_now + 11) * (150 * o.weapon_strength + 64) / 640)
        else:
            top = max(34, 99 * f.opp_magic_max_hit)
        return max(8, min(85, top))

    def away(self, view):
        """The walk that leaves the opponent farthest behind, kept inside the levels where the two can fight, 0 when none leaves it
        farther."""
        o, tick = view.opponent, view.tick
        x, y, level = round(10 * o.dx), round(10 * o.dy), round(41 * view.wild.level)
        if self.walked[0] == tick - 1:
            if view.fight.moving:
                self.refused = [-9] * 8  # new ground
            else:
                self.refused[self.walked[1] - 1] = tick  # the ground refused it: another way for a while
        low, high = level <= max(11, self.depth) + 1, level >= 41

        def gap(walk):
            dx, dy = STEPS[walk - 1]
            if tick - self.refused[walk - 1] < 9 or dy < 0 and low or dy > 0 and high:
                return 0
            return (x - 2 * dx) ** 2 + (y - 2 * dy) ** 2 + (walk + tick // 3) % 8 / 16  # no way better: turn with time

        walk = max(range(1, 9), key=gap)
        if gap(walk) < x * x + y * y + 1:
            return 0
        self.walked = (tick, walk)
        return walk

    def supplies(self, view, act, threat, can_hit, reach, kite):
        """Food and one potion: hitpoints kept above what could land before the next sip, then what the brews drained."""
        s, o, mask = view.self, view.opponent, view.mask
        pots = mask["potion"]
        hp, prayer = round(99 * s.hitpoints), 99 * s.prayer
        incoming = s.incoming_ticks > 0
        if self.style == MELEE:
            lost_attack = self.attack + 5 + int(.15 * self.attack) - 99 * s.attack_level
            lost_strength = self.strength + 5 + int(.15 * self.strength) - 99 * s.strength_level
            attack_first = pots[SUPER_ATTACK] and (not pots[SUPER_STRENGTH] or lost_attack > lost_strength + 2)
            boost, gap = (SUPER_ATTACK, lost_attack) if attack_first else (SUPER_STRENGTH, lost_strength)
            drained = min(99 * s.attack_level - self.attack, 99 * s.strength_level - self.strength)
        elif self.style == MAGIC:
            boost, gap, drained = 0, 0, 99 * s.magic_level - 99 * s.magic_base
        else:
            boost, gap = RANGING, self.ranged + 4 + self.ranged // 10 - 99 * s.ranged_level
            drained = 99 * s.ranged_level - self.ranged

        top = self.top_hit(view, threat) * (.65 if act.get("prayer") == threat else 1)
        if not can_hit:
            top *= .65 if incoming else .35
        burst = 0
        if self.opp_energy >= 25 and threat == MELEE and o.attack_base >= .6 and can_hit:
            burst = 12 if o.weapon_spec_cost >= .24 else 8
        if o.special and incoming:
            burst += 9
        floor = max(26, min(76, max(46, top + burst + 9)))
        if not can_hit and not incoming:
            floor = min(floor, 35)

        # a sip costs the next swing a tenth of its levels: between swings, unless hitpoints cannot wait
        calm = s.ticks_to_next_attack > 0 or not s.attacking_opponent or not reach
        if hp < floor - 17 and mask["karambwan"][1] and (can_hit or incoming):
            act["karambwan"] = 1
        if mask["food"][1] and hp < floor and (not pots[BREW] or hp < floor - 9 or drained < -17 or kite):
            act["food"] = 1
        if (pots[BREW] and hp <= max(floor + 1, 77 if calm and not kite else 0)
                and (drained >= -12 or hp < floor or prayer >= 12 and not mask["food"][1])
                and (hp < floor + 4 or calm or not can_hit)):
            act["potion"] = BREW
        elif pots[RESTORE] and (prayer < 15 or calm and (prayer < 24 or drained < -5) or drained < -15):
            act["potion"] = RESTORE
        elif pots[boost] and (gap > 10 and calm or gap > 22):
            act["potion"] = boost
        elif pots[BREW] and not can_hit and calm and hp <= self.max_hp - .15 * self.max_hp:
            act["potion"] = BREW
        if not self.fought and not can_hit and not incoming and not kite:
            # before the first swing: hitpoints over the top, then the boost
            if pots[BREW] and hp <= self.max_hp and not s.attacking_opponent:
                act["potion"] = BREW
            elif pots[boost] and gap > 10:
                act["potion"] = boost
        if hp >= self.max_hp - 4 and prayer < 9 and pots[RESTORE]:
            act["potion"] = RESTORE
        if (kite or self.freezes(view)) and 99 * s.magic_level < 94 and pots[RESTORE] and hp >= floor - 9:
            act["potion"] = RESTORE  # a barrage asks its whole Magic

    def finisher(self, view):
        """The melee head's option for this swing: a special when it can finish the opponent, else the weapon."""
        s, o, f, mask, tick = view.self, view.opponent, view.fight, view.mask["melee"], view.tick
        option, clicked, had = self.special
        energy = round(100 * s.special_energy)
        if option and energy >= had and tick <= clicked + 4 and mask[option]:
            return option  # a special's weapon is wielded a tick before it swings: hold it until it has gone out
        hp = left = round(99 * o.hitpoints_now)
        if f.ticks_to_my_hit <= .25:
            left -= 99 * f.pending_on_opponent * o.hitpoints_base
        guarded = o.protect_melee
        option = 1
        if mask[MAUL] and s.attacking_opponent and 0 < left <= (27 if guarded else 43) and hp > 5:
            option = MAUL
        elif mask[CLAWS] and s.ticks_to_next_attack <= .125 and 5 < left <= (39 if guarded else 61):
            option = CLAWS
        self.special = (option, tick, energy) if option > 1 else (0, 0, 0)
        return option

    def blow(self, view, held, hp, distance):
        """A mage's special: the melee head's option, thrown in while the opponent does not protect from it, 0 for none.
        One goes out at full energy on an opponent held in the ice; the rest are kept for one they can finish."""
        s, o, f, mask, tick = view.self, view.opponent, view.fight, view.mask["melee"], view.tick
        option, clicked, had = self.special
        energy = round(100 * s.special_energy)
        if option and energy >= had and tick <= clicked + 3 and mask[option]:
            return option  # its weapon is wielded a tick before it swings
        self.special = (0, 0, 0)
        ready = max(8 * s.ticks_to_next_attack, self.cast_at + CAST_WAIT - 1 - tick)
        if not (f.in_melee_range or s.under_opponent and held and not s.frozen_ticks) or hp < 45:
            return 0  # out from under it the swing steps by itself; from a corner it would walk round
        left = 99 * (o.hitpoints_now - (f.pending_on_opponent * o.hitpoints_base if f.ticks_to_my_hit <= .25 else 0))
        top = 99 * f.my_melee_max_hit * (.6 if o.protect_melee else 1)
        option = 0
        if mask[MAUL] and 0 < left <= MAUL_TOP * top:
            option = MAUL
        elif mask[CLAWS] and ready <= 1 and 0 < left <= CLAW_TOP * top:
            option = CLAWS
        elif energy >= 100 and held > 2 and not o.protect_melee and ready <= 1:
            option = CLAWS if mask[CLAWS] else DAGGER if mask[DAGGER] else 0
        elif mask[DAGGER] and ready <= 1 and 0 < left <= DAGGER_TOP * top:
            option = DAGGER
        if option:
            self.special = (option, tick, energy)
        return option

    def freezes(self, view):
        """Whether ice can hold the opponent by the time this side's next swing goes out."""
        s, o, f = view.self, view.opponent, view.fight
        return bool(self.caster and s.ice_barrage_casts > 0 and not o.frozen_ticks and 32 * f.opp_freeze_immunity <= 2)

    def shelter(self, view, act, hp, threat, distance, can_hit, held):
        """Under a frozen opponent, where none of its swings lands: there to heal, or to sit out one of its swings."""
        s, o, walk = view.self, view.opponent, view.mask["walk"]
        wait = round(8 * s.ticks_to_next_attack)
        if self.style == MAGIC:
            wait = max(wait, self.cast_at + CAST_WAIT - view.tick)
        hurt = hp < self.max_hp - 14 and (view.mask["potion"][BREW] or view.mask["food"][1])
        if s.under_opponent:
            if held > THAW and (wait > 1 or hurt and (self.resting or hp < UNDER * self.max_hp)):
                self.resting = hurt and (self.resting or hp < UNDER * self.max_hp)
                return True
            self.resting = False
            if self.style == MAGIC and walk[1]:
                act["walk"] = self.away(view) or 1 + view.tick % 8  # out, and the cast goes out next tick
                return True
            return False  # the attack steps off by itself, a tick ahead of its swing
        self.resting = False
        if held <= THAW + distance / 2 or not can_hit or not walk[9] or wait == 0:
            return False
        if hurt and hp < UNDER * self.max_hp or wait > 1 and (distance <= 2 or self.style == MAGIC):
            act["walk"] = 9
            return True
        return False

    def step(self, view):
        s, o, f, w, mask = view.self, view.opponent, view.fight, view.wild, view.mask
        if not w.in_wild or w.dying or w.opp_dying:
            return {}
        if not self.ready:
            self.setup(view)
        if self.depth > 41:
            return {}  # no level of the Wilderness lets the two attack each other
        self.watch(view)
        hp = round(99 * s.hitpoints)
        distance = 10 * o.distance
        level = round(41 * w.level)
        walk = mask["walk"]
        threat = self.threat(view, distance)
        can_hit = bool(w.in_range) and distance <= (2.3 if threat == MELEE else 8 if threat == RANGED else 10)
        if s.under_opponent and (s.frozen_ticks or o.frozen_ticks) or o.frozen_ticks and threat == MELEE and not f.in_melee_range:
            can_hit = False

        act = {}
        if mask["prayer"][threat]:
            act["prayer"] = threat
        if mask["wild"][5] and walk[1]:
            act["wild"] = 5  # run
        reach = f.in_melee_range if self.style == MELEE else distance <= 5.1
        held = round(32 * o.frozen_ticks)
        # a caster keeps a melee fighter frozen and out of its reach while it has the Magic and the runes to
        kite = bool(self.caster and threat == MELEE and s.ice_barrage_casts > 0
                    and (99 * s.magic_level >= 94 or s.potion_6_doses > 0))
        self.supplies(view, act, threat, can_hit, reach, kite)
        eating = act.get("food") or act.get("karambwan")

        # the Wilderness: stay where the two can fight, and never follow an opponent below it
        if level < self.depth and walk[1]:
            act["walk"] = 1
            return act
        if not w.in_range and 41 * w.opp_level < self.depth - .1:
            if walk[1] and s.attacking_opponent:
                act["walk"] = 1
            return act
        blow = self.blow(view, held, hp, distance) if self.style == MAGIC and not kite and not eating else 0
        if blow:
            act["attack"], act["melee"] = MELEE, blow
            return act
        if self.caster and held and self.shelter(view, act, hp, threat, distance, can_hit, held):
            return act
        if s.under_opponent and self.style == MAGIC and walk[1] and not held:
            act["walk"] = self.away(view) or 1 + view.tick % 8
            return act

        cast = 0
        if kite:
            if not held and not f.opp_freeze_immunity and mask["mage"][ICE]:
                cast = ICE
            elif distance > 9.5 and walk[9]:
                act["walk"] = 9  # a barrage reaches ten tiles
                return act
            elif walk[1] and distance < (9 if held <= 4 else 4.9):  # a wider gap as the freeze runs out
                step = self.away(view)
                if step:
                    act["walk"] = step
                    return act
        elif self.freezes(view) and mask["mage"][ICE] and s.ticks_to_next_attack <= .125 and not eating:
            cast = ICE
        if not cast and (kite or self.style == MAGIC) and s.ticks_to_next_attack == 0:
            cast = BLOOD if mask["mage"][BLOOD] else ICE if mask["mage"][ICE] and held > 8 else 0
        if cast:
            act["attack"], act["mage"] = MAGIC, cast
            self.cast_at = view.tick
        elif kite or self.style == MAGIC:
            if not kite and distance > 9 and walk[9]:
                act["walk"] = 9
            return act
        elif mask["attack"][self.head]:
            act["attack"] = self.head
            if self.head == MELEE:
                act["melee"] = 1
                if self.style == MELEE and reach and not eating:
                    act["melee"] = self.finisher(view)
                    if act["melee"] > 1 and hp >= 52:
                        act.pop("potion", None)
        elif not s.attacking_opponent:
            if distance > 2.1 and walk[9] and not f.moving:
                act["walk"] = 9
            return act
        # Soul Split on its own swing while the opponent's is not due: a protection counts as a swing goes out
        if (reach and s.ticks_to_next_attack == 0 and not eating and not act.get("potion") and mask["prayer"][SOUL_SPLIT]
                and (o.ticks_to_next_attack > 0 or not can_hit) and (hp < self.max_hp - 6 or o.prayer_now > 0)):
            act["prayer"] = SOUL_SPLIT
        return act
