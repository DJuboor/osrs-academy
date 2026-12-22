# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The duel-byok baseline.

Each bracket's kit pairs Ancient Magicks with a second style, so that no overhead and no armour answers both: a magic
shortbow, a crossbow, a longsword and claws, a mace and claws. Ice holds the opponent and the bot steps out of its
reach; between two casts, three ticks apart, the other weapon swings. The points go on Defence and Hitpoints and the
pack on brews, restores and sharks, as a duel lasts hundreds of ticks.

A swing is rolled against the set its victim wears and the overhead it has on as the swing goes out. An attack that
is running swings the weapon it holds before any set sent that tick goes on, so its style shows a tick ahead and the
opponent can pray against it; one that starts over this tick (after a cast, a dose, a bite or a step) goes out
behind its wields, in a style nobody saw coming. The bot plays for that: between swings it breaks its attack off with
a dose, wears the set the opponent's next swing does least against, then swings the style its beliefs leave most
open, drawn among the best so that no habit shows. The beliefs are counts of what the opponent wore,
prayed and swung in each scene it has been seen in. It prays against the swing it expects as that swing comes due,
puts Smite or Soul Split on for its own swing when none can answer, drinks between swings, eats when one more swing
could kill, and spends a special as soon as it is worth more than the swing it replaces.

Nobody can attack from the tile the other stands on, so a frozen opponent's own tile is the safest there is: every
style needs a tile between the two, where distance only answers melee. The bot freezes, and gets under before the
opponent's next swing is due: hurt, it stays there and eats and drinks back to full; whole, it stands there while its
own swing is ticks away. It steps out with its swing on the tick that is due, goes back under after it, and is out
before the ice gives. Frozen itself with the opponent under it, it eats and drinks as freely, the prayer up against
what will step out and its own swing ready for it."""
import collections
import math
import random

MAGIC, RANGED, MELEE, SMITE = 1, 2, 3, 4
STYLES = (MAGIC, RANGED, MELEE)
THROW, BOW, SPELL = 5, 7, 10  # how many tiles each reaches
BLOCK = 0.4            # the share of a hit a protection prayer takes off
FORGET = 0.9           # how fast an old observation fades from the counts
MIX = 0.2              # a swing the opponent cannot see coming: how far below the best a style is still picked
STALE = 0.3            # what a cast is worth when it goes out in the set of an attack still running
SAVE, HOLD = 0.3, 2.0  # the damage a change of set must save: with an attack running, and with none
# the mage head's Ancient spells by their most damage: the ice spells hold, the blood spells heal
ICE, BLOOD = {1: 30, 3: 26, 5: 22, 7: 16}, {2: 29, 4: 25, 6: 21, 8: 15}
# the melee head's specials: the energy each takes and what it is worth in ordinary swings of the kit's weapon
# (godsword, claws, granite maul, dragon dagger, dragon scimitar); the maul's lands at once, outside the swing's timer
SPECIALS = {2: (50, 2.0), 3: (50, 2.4), 4: (50, 1.0), 5: (25, 1.6), 12: (55, 1.3)}
SET_SPECIAL = 1.4       # the same for a set's own weapon: a longsword's
ICE_WORTH = 3         # what the hold makes an ice spell worth
CAST_WAIT = 3           # ticks from one cast to the next: a swing of another style fits between two
MAUL, BOW_SPECIAL = 4, 5
# eating: the share of an unguarded style's hardest hit to stay above, what a special adds to it, and the margin
EAT = (0.8, 1.4, 4.0)
FLYING, CAP = 0.8, 0.75  # the share of a hit in the air kept on top of a swing's, and the most hitpoints kept
DRAINED = 0.17         # the share of an attacking level lost that calls for a restore between brews
BOOST = 0.93           # a boosting dose goes in below this share of the boosted level
# a frozen opponent's own tile: the share of its hitpoints under which this side goes there from any distance, the ticks
# of the freeze it leaves before, and the ticks it must have left over to walk in from a few tiles off
UNDER, THAW, LONG = 0.65, 3, 12
DOSES = 8              # the scale of the dose columns
# each bracket's kit, by its total levels
TEAMS = {
    350: "stats=50,41,1,50,70,44,94;sets=861,2503,2497,10499,1704,1163,7462,4131,2550/4675,7399,4093,1201,2414;"
         "items=;food=385x6;combo=3144x3;pots=0,0,0,1,6,3;boosts=;eagle=1;mystic=0;smite=0;ammo=892x100;runes=1;"
         "book=ancient;quests=",
    450: "stats=50,78,1,85,82,60,94;sets=9185,13736,13870,13873,13896,10499,1704,7462,6328,2550/4675,2414;items=;"
         "food=385x5;combo=3144x2;pots=0,0,0,2,8,5;boosts=;eagle=1;mystic=1;smite=1;ammo=9244x100;runes=1;"
         "book=ancient;quests=",
    560: "stats=78,95,99,96,1,95,96;"
         "sets=13899,14671,13887,13890,13896,6570,6585,7462,11732,6737/13867,13864,13858,13861,2414;items=14484;"
         "food=385x3;combo=3144x1;pots=1,1,0,0,8,4;boosts=48;eagle=0;mystic=0;smite=1;ammo=0x0;runes=1;"
         "book=ancient;quests=;curses=1",
    693: "stats=99,99,99,99,99,99,99;"
         "sets=16302,13740,13884,13890,13896,14690,6737,6585,7462,11732/13867,13864,13858,13861,14723;items=14484;"
         "food=385x6;combo=3144x1;pots=1,1,0,0,6,3;boosts=48;eagle=0;mystic=0;smite=1;ammo=0x0;runes=1;"
         "book=ancient;quests=;curses=1",
}


def overhead(p):
    return MAGIC if p.protect_magic else RANGED if p.protect_missiles else MELEE if p.protect_melee else 0


def weapon(p):
    """The style a side's worn weapon swings: a thrown axe shows as a melee weapon with no melee bonuses."""
    if p.weapon_magic:
        return MAGIC
    if p.weapon_ranged or p.get("weapon_speed") and not p.weapon_accuracy and not p.weapon_strength and p.ranged_base > 0.75:
        return RANGED
    return MELEE


# what both sides show as a tick starts: overheads, sets, reach, whose swing is due, whose attack is running
Scene = collections.namedtuple("Scene", "my_over my_set their_over their_set near ready due running their_running")


class Belief:
    """Counts of what followed each situation, and a draw of the odds from them."""

    def __init__(self, rng):
        self.rng, self.counts = rng, {}

    def saw(self, keys, what):
        for key in keys:
            row = self.counts.setdefault(key, [0.0] * 5)
            for k in range(5):
                row[k] *= FORGET
            row[what] += 1.0

    def draw(self, keys, prior):
        """The odds of each outcome: a Dirichlet draw over the prior and the counts of every situation that holds now.
        A few sightings leave it wide, so an opponent that reads this side's habits finds none; many make it sure."""
        total = list(prior)
        for key in keys:
            for k, n in enumerate(self.counts.get(key, ())):
                total[k] += n
        drawn = [self.rng.gammavariate(a, 1.0) if a > 0 else 0.0 for a in total]
        norm = sum(drawn) or 1.0
        return [x / norm for x in drawn]


class Bot:
    def __init__(self):
        self.rng = None
        self.seen = None        # the scene the opponent chose its last action in
        self.spells = {}        # the spells its book, level and runes open, as last seen between two casts
        self.cast = -9          # the tick of its last cast
        self.charge = None      # a swing sent a tick early (a special's bar, a cast's robes): it goes out this tick
        self.back = None        # the style whose weapon the maul took the place of
        self.tried = None       # the swing sent last tick and the distance it was sent from
        self.range = 1.0        # the nearest distance a shot has failed to go out from
        self.their_energy = 100.0
        self.hit = {}           # this side's chance with a style against each set the opponent has worn
        self.taken = {}         # the opponent's chance with a style against each set this side has worn

    def team(self, gold, levels, seats):
        return [TEAMS[levels]]

    def step(self, view):
        s, o, f, mask = view.self, view.opponent, view.fight, view.mask
        if self.rng is None:
            self.rng = random.Random(round(1000 * o.dx) * 7919 + round(1000 * o.dy) * 104729 + round(99 * s.hitpoints))
            self.wears, self.guards, self.swings = Belief(self.rng), Belief(self.rng), Belief(self.rng)
            self.their_specials = [k for k in SPECIALS if k < len(mask["melee"]) and mask["melee"][k]]
            self.their_styles = {weapon(o)}
        hp, top = round(s.hitpoints * 99), round(s.max_hitpoints * 99)
        near = bool(f.in_melee_range)
        wait, their_wait = round(s.ticks_to_next_attack * 8), round(o.ticks_to_next_attack * 8)
        worn = weapon(s)
        now = Scene(overhead(s), worn, overhead(o), weapon(o), near, wait == 0, their_wait == 0, bool(s.attacking_opponent), bool(o.attacking_you))
        self.learn(view, now)
        if self.tried and wait == 0 and self.tried[0] == RANGED:
            self.range = min(self.range, max(0.35, self.tried[1]))  # the shot sent last tick did not go out: too far
        self.tried = None

        self.kiting = self.out_of_reach(view, now)
        mine = self.arsenal(view, now, hp, top, near)
        theirs = self.threats(view, near) if their_wait <= 1 else {}
        known = [0.0] + [0.3 if k in self.their_styles else 0.05 for k in STYLES] + [0.0]
        known[now.their_set] = 1.0
        wears, odds = self.wears.draw(self.wear_keys(now), known), self.swings.draw(self.swing_keys(now), known)
        prayers = [k for k in STYLES if mask["prayer"][k]]
        drawn = {}

        def loss(k):
            """The damage the opponent's next swing does to this side in set k, under the overhead that takes most off."""
            hits = {j: odds[j] * self.their_chance(j, k, now.my_set) * power for j, power in theirs.items()}
            scale = sum(odds[j] for j in theirs) or 1.0
            guard = max(prayers, key=lambda j: hits.get(j, 0.0), default=0)
            return (sum(hits.values()) - BLOCK * hits.get(guard, 0.0)) / scale, guard

        def gain(k, shown, running):
            """The damage a swing of style k does over two ticks, the opponent having seen this side in the set
            shown, its attack running or not, as the tick began."""
            if (shown, running) not in drawn:
                prior = [0.0, 0.2, 0.2, 0.2, 0.0]
                prior[now.their_over] += 1.0
                if running:
                    prior[shown] += 1.0  # a running attack swings the weapon it shows
                scene = now._replace(my_set=shown, running=running, ready=True)
                drawn[shown, running] = self.guards.draw(self.guard_keys(scene), prior) if o.prayer_now > 0 else [0.0] * 5
            power, speed, _ = mine[k]
            chance = sum(wears[w] * self.hit.get((k, w), self.hit.get((k, now.their_set), 0.5)) for w in STYLES)
            return chance * power * (1 - BLOCK * drawn[shown, running][k]) * 2 / speed

        def cost(k):
            """What ending this tick in set k costs: the swing the opponent can send next tick meets it."""
            return loss(k)[0] if their_wait == 1 else 0.0

        act = {}
        guard = loss(now.my_set)[1] if theirs else now.my_over if now.my_over in prayers else 0
        need = self.need(view, theirs, guard, near, top)
        fed = self.eat(view, act, hp, need)
        if self.shelter(view, act, hp, top, wait, their_wait, near):
            pass
        elif wait == 0 and mine and not fed:
            swing = self.strike(view, now, mine, gain, cost)
            act.update(swing)
            # a dose stops an attack that is running, and a brew can take a spell's level away under its cast: it goes
            # with a swing that starts over this tick, or to live
            if not swing or not now.running and "mage" not in swing or hp <= need:
                self.drink(view, act, hp, top, need)
            self.tried = (act.get("attack"), o.distance)
        else:
            self.drink(view, act, hp, top, need)
            if mine:
                self.between(view, now, act, mine, gain, cost, wait, fed)
            elif step := self.step_off(view, now):
                act.update(step)
        if now.due and theirs:
            if guard:
                act["prayer"] = guard
        elif not now.my_over and prayers:
            act["prayer"] = now.their_set if now.their_set in prayers else prayers[0]
        if wait == 0 and not fed and not now.due and mask["prayer"][SMITE] and s.prayer * 99 > 5 and o.prayer_now > 0:
            act["prayer"] = SMITE  # no swing of theirs can go out this tick, so the overhead is free to drain
        self.seen = now
        if act.get("attack") == MAGIC and wait == 0 and mask["attack"][MAGIC]:
            self.cast = view.tick
        return act

    def learn(self, view, now):
        """Counts what the opponent put on, prayed and swung against the scene it chose in, and notes the hit chances."""
        o, f = view.opponent, view.fight
        self.their_styles.add(now.their_set)
        for k, chance in ((MAGIC, f.my_magic_hit_chance), (RANGED, f.my_ranged_hit_chance), (MELEE, f.my_melee_hit_chance)):
            if chance:
                self.hit[k, now.their_set] = chance
        for k, chance in ((MAGIC, f.opp_magic_hit_chance), (RANGED, f.opp_ranged_hit_chance), (MELEE, f.opp_melee_hit_chance)):
            if chance:
                self.taken[k, now.my_set] = chance
        if self.seen is None:
            return
        self.wears.saw(self.wear_keys(self.seen), now.their_set)
        self.guards.saw(self.guard_keys(self.seen), now.their_over)
        self.their_energy = min(100.0, self.their_energy + 0.2)
        if o.attacked:
            style = MELEE if o.attack_melee else RANGED if o.attack_ranged else MAGIC
            self.their_styles.add(style)
            self.swings.saw(self.swing_keys(self.seen), style)
            if o.special:
                self.their_energy -= round(o.weapon_spec_cost * 100) or 50

    @staticmethod
    def wear_keys(c):
        return ("shown", c.due, c.ready, c.my_over, c.my_set, c.near), ("over", c.due, c.their_set, c.my_over, c.near), ("set", c.due, c.ready, c.their_set, c.my_set)

    @staticmethod
    def guard_keys(c):
        return ("shown", c.ready, c.running, c.my_set, c.near), ("sets", c.ready, c.due, c.my_set, c.their_set), ("over", c.ready, c.their_over, c.their_set)

    @staticmethod
    def swing_keys(c):
        return ("shown", c.their_running, c.their_set, c.my_over, c.near), ("sets", c.their_running, c.their_set, c.my_set), ("any", c.their_running, c.near)

    def their_chance(self, style, dressed, worn):
        """The opponent's chance with a style against a set of this side's: as seen, else scaled from the set worn now
        by what this side's own swings do against the same two sets."""
        known = self.taken.get((style, dressed))
        if known:
            return known
        base, there, here = self.taken.get((style, worn)), self.hit.get((style, dressed)), self.hit.get((style, worn))
        if base and there and here:
            return min(1.0, base * there / here)
        return there or base or 0.6

    def arsenal(self, view, now, hp, top, near):
        """Each style this side can swing now: its damage when it lands, its ticks a swing, the head options that
        swing it."""
        s, o, f, mask = view.self, view.opponent, view.fight, view.mask
        speed = {}
        for k in (4, 3, 2, 1):
            if s["set_%d_present" % k]:
                style = MAGIC if s["set_%d_magic" % k] else RANGED if s["set_%d_ranged" % k] else MELEE
                speed[style] = max(1, int(s["set_%d_speed" % k] * 8) // 2)
        out = {}
        if mask["attack"][MELEE] and mask["melee"][1] and f.my_melee_max_hit:
            out[MELEE] = (f.my_melee_max_hit * 99 / 2, speed.get(MELEE, 2), {"attack": MELEE, "melee": 1})
        if mask["attack"][RANGED] and view.gear.ammo:
            out[RANGED] = (f.my_ranged_max_hit * 99 / 2, speed.get(RANGED, 3), {"attack": RANGED})
        if mask["attack"][MAGIC]:
            self.spells = {k: hit for k, hit in (ICE | BLOOD).items() if mask["mage"][k]}
        if self.spells and view.tick + (s.ticks_to_next_attack > 0) >= self.cast + CAST_WAIT:
            holds = not o.frozen_ticks and not f.opp_freeze_immunity
            worth = {k: hit * (ICE_WORTH if k in ICE and holds else 1.0 + 0.25 * (k in BLOOD and hp < top - 8)) for k, hit in self.spells.items()}
            spell = max(worth, key=worth.get)
            out[MAGIC] = (worth[spell] / 2, 2, {"attack": MAGIC, "mage": spell})
        return out

    @staticmethod
    def beyond(o, style):
        """Whether an opponent held where it stands is too far to swing a style."""
        far = math.hypot(o.dx, o.dy) * 10
        return far > (1.2 if style == MELEE else (THROW if not o.weapon_ranged else BOW) + 0.1 if style == RANGED else SPELL + 0.1)

    def kites(self, view, now):
        """Whether ice and distance keep this opponent's swings off: every style it has shown falls short of a spell."""
        return view.self.on_ancients and MAGIC not in self.their_styles and (RANGED not in self.their_styles or not view.opponent.weapon_ranged)

    def out_of_reach(self, view, now):
        return bool(view.opponent.frozen_ticks) and self.kites(view, now) and all(self.beyond(view.opponent, k) for k in self.their_styles)

    def threats(self, view, near):
        """The damage a swing of each style open to the opponent does when it lands unprotected."""
        s, o, f, g = view.self, view.opponent, view.fight, view.gear
        seen = {MAGIC: f.opp_magic_max_hit, RANGED: f.opp_ranged_max_hit, MELEE: f.opp_melee_max_hit}
        own = {MAGIC: f.my_magic_max_hit, RANGED: f.my_ranged_max_hit, MELEE: f.my_melee_max_hit}
        out = {}
        if s.under_opponent:
            return out
        for style in self.their_styles:
            if style == MELEE and not near and (o.frozen_ticks or o.distance * 10 > 2.5):
                continue
            if o.frozen_ticks and self.beyond(o, style):
                continue
            top = max(seen[style], g.opp_weapon_max_hit if style == weapon(o) else 0.0) or own[style] or 0.3
            out[style] = top * 99 / 2
        return out

    def need(self, view, theirs, guard, near, top):
        """The hitpoints to keep: more than the hardest swing open to the opponent can take at once."""
        worst = 0.0
        for style, power in (theirs or self.threats(view, near)).items():
            hit = 2 * power * (1 - BLOCK if style == guard else EAT[0])
            if style == MELEE and near and any(self.their_energy >= SPECIALS[k][0] for k in self.their_specials):
                hit *= EAT[1]  # a special weapon may come out
            worst = max(worst, hit)
        if not any(view.mask["prayer"][k] for k in STYLES):
            worst *= 1.5  # no prayer to take the edge off: the swing after can land before the next bite
        s = view.self
        if s.incoming_ticks:  # a hit already in the air lands on top of the next swing
            flying = MAGIC if s.incoming_magic else RANGED if s.incoming_ranged else MELEE
            worst += 2 * self.threats(view, True).get(flying, 0.0) * self.their_chance(flying, weapon(s), weapon(s)) * FLYING
        return min(CAP * top, worst + EAT[2])

    def eat(self, view, act, hp, need):
        """A bite, which puts the next swing off three ticks; the karambwan with it when one bite is not enough."""
        g, mask = view.gear, view.mask
        if hp > need:
            return False
        if mask["food"][1]:
            act["food"] = 1
            hp += round(g.food_heal * 30)
        if mask["karambwan"][1] and (hp <= need - 6 or "food" not in act):
            act["karambwan"] = 1
        return "food" in act or "karambwan" in act

    def shelter(self, view, act, hp, top, wait, their_wait, near):
        """The tick, where a frozen opponent's tile takes it: under there to heal back to full or to sit out a swing of its
        own while this side's is ticks away, and out for the tick its own is due. The one frozen with the opponent under
        it heals as freely."""
        s, o, mask = view.self, view.opponent, view.mask
        held, shark = round(o.frozen_ticks * 32), round(view.gear.food_heal * 30)
        fits = [heal for heal, n in ((shark, s.food), (18, s.combo_food), (int(top * 0.15) + 1, s.potion_5_doses)) if n > 0]
        mends = bool(fits) and hp <= top - min(fits)  # something it carries heals it whole

        def bite():
            if mask["food"][1] and hp <= top - shark:
                act["food"] = 1
            elif mask["karambwan"][1] and hp <= top - 18:
                act["karambwan"] = 1
            return "food" in act or "karambwan" in act

        if s.under_opponent and s.frozen_ticks:
            self.drink(view, act, hp, top, 0)
            return bite()
        if s.under_opponent and held:
            if (not mends or held <= THAW) and wait < 2:
                return False  # out, with the swing on the tick it is due
            bite()
            self.drink(view, act, hp, top, 0)
            return True
        steps = max(abs(o.dx), abs(o.dy)) * 10
        if s.frozen_ticks or wait == 0 or held <= THAW + steps or not self.threats(view, near):
            return False
        hurt, behind = mends and hp < UNDER * top, mends and hp < o.hitpoints_now * 99
        if not (hurt or steps > 1.5 and held > LONG + steps or steps < wait + 0.5 and (behind or wait > 1 and their_wait < 2)):
            return False
        if mask["move"][2]:
            act["move"] = 2
        self.drink(view, act, hp, top, 0)
        return True

    def drink(self, view, act, hp, top, need):
        """One dose. A brew heals without holding the next swing back, so brews go before food, and the first goes
        at once for its defence; each takes a tenth off the attacking levels, which a restore gives back and a
        boosting dose tops up once no brew is about to follow."""
        s, f, mask = view.self, view.fight, view.mask
        potion, brew = mask["potion"], int(top * 0.15) + 2
        brews, restores = s.potion_5_doses > 0, s.potion_6_doses > 0
        lost = 0.0
        if mask["attack"][MELEE] or s.set_1_melee:
            lost = max(1 - s.attack_level / s.attack_base, 1 - s.strength_level / s.strength_base)
        if s.ranged_base > 0.02 and view.kit.has_ranged_set:
            lost = max(lost, 1 - s.ranged_level / s.ranged_base)
        if s.on_ancients:
            lost = max(lost, 1 - s.magic_level / s.magic_base)
        low_prayer = s.prayer * 99 < max(12, 0.25 * s.prayer_base * 99)
        armour = s.defence_base > 0.3 and s.defence_level_now <= s.defence_base
        wants_brew = potion[1] and (top - hp >= brew - 1 or armour)
        spare = not brews or s.potion_6_doses * 2 > s.potion_5_doses  # more restores than the brews left will need
        restore = potion[2] and (low_prayer or lost > DRAINED or lost > 0.02 and spare)
        if restore and hp > need:
            act["potion"] = 2
        elif wants_brew:
            act["potion"] = 1
        elif restore:
            act["potion"] = 2
        elif potion[6] and low_prayer:
            act["potion"] = 6
        elif not brews or top - hp < brew - 1:
            spare = 2 if brews else 1  # the last dose waits for the last brew
            if potion[4] and f.strength_relative < BOOST and s.potion_2_doses * DOSES >= spare:
                act["potion"] = 4
            elif potion[3] and f.attack_relative < BOOST and s.potion_1_doses * DOSES >= spare:
                act["potion"] = 3
            elif potion[5] and mask["attack"][RANGED] and f.ranged_relative < BOOST and s.potion_4_doses * DOSES >= spare:
                act["potion"] = 5

    def strike(self, view, now, mine, gain, cost):
        """The swing to send as this side's attack comes due. An attack that is running swings what it holds, and a
        change of set sent with it goes on behind that swing, so it keeps its style. One that starts over this tick
        goes out behind its wields: any style, which the opponent has not seen coming, drawn among the best."""
        mask = view.mask
        if self.charge:
            swing, self.charge = self.charge, None
            if swing["attack"] == MAGIC:
                if now.running and now.my_set == MAGIC:
                    return {}  # the cast sent with the robes last tick goes out by itself
            elif mask["attack"][swing["attack"]] and (swing["attack"] != MELEE or mask["melee"][swing["melee"]]):
                return swing
        reach, held = self.reach(view, now, mine), now.my_set
        if MAGIC in mine and not mask["attack"][MAGIC]:
            reach[MAGIC] = 0.0
        if now.running and held in mine and reach[held] == 1:
            return dict(mine[held][2])
        if now.running and MAGIC in reach:
            reach[MAGIC] = STALE  # a melee attack out of reach is still running: a cast would go out in its set
        style = self.pick({k: gain(k, held, now.running) * reach[k] - cost(k) for k in mine})
        return dict(mine[style][2]) if reach[style] else {}

    def pick(self, value):
        """A style drawn with odds that fall off below the best value, so no habit shows."""
        best = max(value.values())
        if best <= 0:
            return max(value, key=value.get)
        styles = list(value)
        return self.rng.choices(styles, [math.exp((value[k] - best) / (MIX * best)) for k in styles])[0]

    def reach(self, view, now, mine):
        """The share of a swing's worth left after the walk to it: a swing out of reach starts with one."""
        s, o = view.self, view.opponent
        out = {k: 1.0 for k in mine}
        if self.kiting:
            return {k: float(k == MAGIC or k == RANGED and o.distance < self.range) for k in mine}
        if MELEE in mine and not now.near:
            out[MELEE] = 0.0 if s.frozen_ticks else 0.5 if o.distance * 10 < 3 else 0.25
        if RANGED in mine and o.distance >= self.range:
            out[RANGED] = 0.0 if s.frozen_ticks else 0.5
        return out

    def between(self, view, now, act, mine, gain, cost, wait, fed):
        """A tick between swings: the set for the tick to come and, on the last, how the next swing goes out. Shown:
        its set goes on now, a tick early, and the attack runs on. Hidden: a dose has broken the attack off, and the swing
        changes style unseen as it starts over."""
        reach = self.reach(view, now, mine)
        worn, step = now.my_set, self.step_off(view, now)
        wearable = [k for k in mine if reach[k]]
        back, self.back = self.back, None
        if back in mine:
            act.update(mine[back][2])
        elif wait > 1 and now.near and not fed and MAUL < len(view.mask["melee"]) and view.mask["melee"][MAUL]:
            # the maul's special lands as it is clicked: with two ticks to the swing, the weapon is back in time
            act.update({"attack": MELEE, "melee": MAUL})
            self.back = worn if worn in (RANGED, MELEE) else MELEE
        elif step:
            act.update(step)  # out from under, or away from an opponent held in place
        elif list(mine) == [MELEE] and not now.near:
            if not now.running and not fed:
                act.update({"attack": MELEE, "melee": 1})  # keep walking in
        elif wait > 1:
            safest = min(wearable, key=cost, default=worn)
            if cost(worn) - cost(safest) >= (SAVE if now.running else HOLD) and "potion" not in act:
                act.update(mine[safest][2])
        else:
            plans = {("show", k): gain(k, k, True) * reach[k] - cost(k) for k in wearable}
            if not now.running or "potion" in act or fed:
                plans["hide", worn] = max(gain(k, worn, False) * reach[k] for k in mine) - cost(worn)
            how, style = max(plans, key=plans.get, default=("hide", worn))
            special = None if fed or not plans else self.special(view, now, plans)
            if special:
                act.update(special)
                self.charge = special
                return
            if how != "hide" and style != worn:
                act.update(mine[style][2])
                if how == "show" and style == MAGIC:
                    self.charge = {"attack": MAGIC}

    def special(self, view, now, plans):
        """A special worth more than every ordinary plan for the next swing: its weapon and bar go on now."""
        mask = view.mask
        melee, best, out = mask["melee"], max(plans.values()), None
        if ("show", MELEE) in plans and now.near:
            for k, (_, worth) in SPECIALS.items():
                if k != MAUL and k < len(melee) and melee[k] and worth * plans["show", MELEE] > best:
                    best, out = worth * plans["show", MELEE], {"attack": MELEE, "melee": k}
        own = plans.get(("show", MELEE), 0.0) * SET_SPECIAL if now.near else 0.0
        for k in range(14, 18):  # the special of a set's own weapon
            if k < len(melee) and melee[k] and own > best:
                best, out = own, {"attack": MELEE, "melee": k}
        if BOW_SPECIAL < len(mask["attack"]) and mask["attack"][BOW_SPECIAL] and 1.5 * plans.get(("show", RANGED), 0.0) > best:
            out = {"attack": BOW_SPECIAL}
        return out

    def step_off(self, view, now):
        """A step open now, which costs no swing: out from under the opponent, or away from one that ice keeps
        out of its reach."""
        s, o, mask = view.self, view.opponent, view.mask
        move = mask["move"]
        if s.frozen_ticks or not any(move[1:]):
            return None
        if s.under_opponent and move[1]:  # by one tile or two: an opponent that follows lands on the same one half the time
            if move[3] and mask["farcast"][2] and self.rng.random() < 0.5:
                return {"move": 3, "farcast": 2}
            return {"move": 1}
        if self.kites(view, now) and now.their_set:
            gap, short = math.hypot(o.dx, o.dy) * 10, self.their_styles == {MELEE}
            want = 6.5 if o.frozen_ticks * 32 < 8 else 3 if short else 5.1
            if gap <= want and (o.frozen_ticks or view.fight.opp_freeze_immunity > 0):
                far = next((k for k in (6, 5, 4, 3, 2) if move[3] and mask["farcast"][k]), 0)
                return {"move": 3, "farcast": far} if far else None
            return None
