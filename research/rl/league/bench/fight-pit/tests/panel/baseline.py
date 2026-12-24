# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The fight-pit baseline: one bot that plays every kind of fighter a pit sees.

A bracket has four fighters (BUILDS) and the bot draws one when it is asked for its team, so the seats of a round bring
different ones: a blade in heavy armour, a mage with a blade, a crossbow in armour, an archer with the Ancient book. What
it carries decides how it plays. A blade closes in, stays on a player that is held in ice and spends its special on one
it can bring down. A staff throws ice at whoever comes for it and blood when it is hurt. A bow or a crossbow shoots from
outside the reach of what it has frozen, and walks between its shots. With two styles it swings the one the focus's
prayer and armour leave open.

It steps under a frozen player that can shoot or cast: nothing hits a fighter from its own tile, so it drinks and eats
there until it is whole, and comes out for its next swing. A frozen player with a blade alone it leaves standing and
shoots from a distance. It prays against the swings that can reach it (reading which style a switching fighter swings
next), Smites when none can, and heals with brews, which delay no attack, in rounds of three that one restore dose
undoes."""
import math
import random

PLAIN = "runes=0;book=modern;quests="
CASTS = "runes=0;book=ancient;quests=;more_runes=560x560,565x280,555x840"  # 140 barrages: one every third tick of a whole round
PIETY, TURMOIL = "boosts=26;eagle=0;mystic=0;smite=1", "boosts=48;eagle=0;mystic=0;smite=1"
EAGLE, MYSTIC, BOTH = "boosts=;eagle=1;mystic=0;smite=1", "boosts=;eagle=0;mystic=1;smite=1", "boosts=;eagle=1;mystic=1;smite=1"


def fighter(stats, sets, food, pots, prayers, book, ammo="0x0"):
    sharks, karambwans = food
    return f"stats={stats};sets={sets};items=;food=385x{sharks};combo=3144x{karambwans};pots={pots};{prayers};ammo={ammo};{book}"


BLADE, HYBRID, RANGER, ARCHER = "80,99,99,99,1,70,1", "60,60,83,99,1,52,94", "60,99,40,99,99,52,1", "50,55,1,99,99,52,94"
MAXED = "99,99,99,99,99,99,99"
# no Barrows armour: a hit turns a piece into its worn one, and the set it was part of can no longer be put on.
# a bracket's cash stack -> its fighters, one drawn for the team: a blade, a mage with a blade, a crossbow in armour, an
# archer with the Ancient book. sets: what it comes in / its other style's / the special's weapon
BUILDS = {
    1_000_000: (
        fighter(BLADE, "4587,14670,10551,1079,3753,6570,1704,7462,4131,6735/5698", (7, 4), "1,1,0,0,8,4", PIETY, PLAIN),
        fighter(HYBRID, "4587,8850,3387,3389,3385,6570,1704,7462,4131,2550/4675/5698", (7, 2), "0,1,0,0,7,4", MYSTIC, CASTS),
        fighter(RANGER, "9185,2503,2497,1201,3749,10499,1704,7462,4131,2550/5698", (10, 3), "0,0,0,1,8,3", EAGLE, PLAIN, "9243x240"),
        fighter(ARCHER, "9185,2503,2497,1201,10828,10499,1704,7462,4131,2550/4675,7399,7398", (7, 2), "0,0,0,1,8,3", BOTH, CASTS, "9243x240"),
    ),
    10_000_000: (
        fighter(BLADE, "4151,14671,10551,4087,10828,6570,6585,7462,11732,6737/5698", (6, 4), "1,1,0,0,9,4", PIETY, PLAIN),
        fighter("70,70,64,99,1,52,94", "4151,14671,20978,20974,20970,6570,1704,7462,11732,6735/4675,6889/5698", (6, 2), "0,1,0,0,7,4", MYSTIC, CASTS),
        fighter(RANGER, "9185,13870,13873,6524,13876,10499,6585,7462,11732,6733/5698", (10, 3), "0,0,0,1,8,3", EAGLE, PLAIN, "9244x240"),
        fighter(ARCHER, "11235,2503,2497,10828,10499,1704,7462,4131,6733/4675,6889,6916,6924", (6, 2), "0,0,0,1,8,3", BOTH, CASTS, "11212x240"),
    ),
    100_000_000: (
        fighter(BLADE, "13899,14671,11724,11726,13896,6570,6585,7462,11732,6737/14484", (6, 4), "1,1,0,0,9,4", PIETY, PLAIN),
        fighter("78,78,47,99,1,52,94", "13899,14671,13858,13861,13864,6570,6585,7462,11732,6737/13867,6889/14484", (6, 2), "0,1,0,0,7,4", MYSTIC, CASTS),
        fighter(RANGER, "9185,11720,11722,11283,11718,10499,6585,7462,2577,6733/14484", (10, 3), "0,0,0,1,8,3", EAGLE, PLAIN, "9244x240"),
        fighter(ARCHER, "11235,10330,10332,10334,10499,6585,7462,2577,6733/4675,6889,20978,20974", (6, 2), "0,0,0,1,8,3", BOTH, CASTS, "11212x240"),
    ),
    None: (
        fighter(MAXED, "16301,16304,16007,16008,16006,6570,6585,7462,11732,6737/14484", (8, 3), "1,1,0,0,8,4", TURMOIL, PLAIN + ";curses=1"),
        fighter(MAXED, "16300,16303,16010,16011,16009,6570,6585,7462,11732,6737/13867,16308/14484", (5, 2), "1,1,0,0,8,4", TURMOIL.replace("mystic=0", "mystic=1"), CASTS + ";curses=1"),
        fighter(MAXED, "16012,11720,11722,16307,11718,10499,6585,16013,2577,6733/14484", (8, 3), "0,0,0,1,8,4", EAGLE, PLAIN, "9244x240"),
        fighter(MAXED, "11235,13870,13873,14664,14663,6585,16013,2577,6733/13867,16308,13858,13861", (5, 2), "0,0,0,1,9,3", BOTH, CASTS, "11212x240"),
    ),
}
LONG_BOW = "11235"  # the dark bow shoots as far as a spell

MAGIC, RANGED, MELEE = 1, 2, 3  # the attack head's styles, and the prayer head's protection from each
STYLES = (MAGIC, RANGED, MELEE)
SMITE = 4
BEATS = {MAGIC: MELEE, RANGED: MAGIC, MELEE: RANGED}  # the armour each style goes through
WEAPON = ("weapon_magic", "weapon_ranged", "weapon_melee")
PROTECT = ("protect_magic", "protect_missiles", "protect_melee")
STEPS = ((0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2))  # the walk head's options 1-8
UNDER = 9  # the walk to the focus's own tile, inside a leg of it
BREW, RESTORE, ATTACK, STRENGTH, RANGING, PRAYER = 1, 2, 3, 4, 5, 6  # the potion head's options
ICE, BLOOD = 1, 2  # the mage head's
SPECIALS = (3, 2, 5, 4)  # the melee head's, the best first: claws, godsword, dragon dagger, granite maul
BLOCKED = 0.6  # what a protection prayer leaves of a player's hit
SPELL_REACH, BOW_REACH = 10, 7
ICE_LEVEL = 94
IMMUNE = 7  # ticks no ice holds a player after one has melted
CAST_WAIT = 3  # ticks between two spells
ROUND = 3  # brews to one restore dose
EXPRESS = 2  # attacks go out at twice the weapons' speeds


class Foe:
    """Another player in the round, as the pit entry shows it."""

    def __init__(self, pit, k):
        f = f"foe{k}_"
        self.k = k
        self.focus = pit[f + "focus"] > 0.5
        self.dx, self.dy = round(pit[f + "dx"] * 26), round(pit[f + "dy"] * 26)
        self.far = math.hypot(self.dx, self.dy)
        self.hp = pit[f + "hitpoints"]
        self.style = next((st for st, col in zip(STYLES, WEAPON) if pit[f + col] > 0.5), MELEE)
        self.protects = [st for st, col in zip(STYLES, PROTECT) if pit[f + col] > 0.5]
        self.on_me = pit[f + "attacking_me"] > 0.5
        self.frozen = pit[f + "frozen"] > 0.5

    def after(self, sx, sy):
        """Its distance once this player has stepped (sx, sy)."""
        return math.hypot(self.dx - sx, self.dy - sy)


class Bot:
    def __init__(self):
        self.styles = {}  # each other player's weapon styles seen in its hands
        self.iced, self.melted = set(), {}  # those in ice at the last look; the tick each one's ice went
        self.habit, self.called = {}, None  # how well each habit has called a switching player's swings; the last calls
        self.walls = set()  # (tile, step) that did not carry it
        self.blind = {}  # a tile -> the focus's tile its attack did not reach from there
        self.tile = self.walked = None
        self.swung = False  # whether its last step sent an attack out
        self.drawn = None  # the attack its last step sent as its weapon went on: it goes out this tick
        self.cast_at = -9  # the tick of its last spell
        self.hiding = False  # whether it stays under its focus until it is whole

    def team(self, gold, levels, seats):
        return [random.choice(BUILDS[gold])]

    def step(self, view):
        pit = view.pit
        if pit.in_round < 0.5 or pit.dying > 0.5:
            return {}
        foes = [Foe(pit, k) for k in range(7) if pit[f"foe{k}_in_round"] > 0.5 and pit[f"foe{k}_dying"] < 0.5]
        if not foes:
            return {}
        self.look(view, foes)
        target = max(foes, key=lambda e: self.worth(view, e, foes))
        fresh = not target.focus  # the opponent and fight entries still describe the old focus
        act = {"target": target.k + 1} if fresh else {}
        style, option, goes = self.swing(view, target, fresh, foes)
        if self.drawn and self.ready and not fresh and target.far:
            style, option, goes = *self.drawn, True
        spot = (self.tile[0] + target.dx, self.tile[1] + target.dy)
        if style != MELEE and self.swung and self.ready and target.far < self.reach[style]:
            self.blind[self.tile] = spot  # its last attack is still in hand: a rock between the two tiles
        if self.blind.get(self.tile) == spot:
            goes = False
        under = not fresh and self.under(view, target, foes, style)
        if under:
            goes, walk = False, UNDER if target.far else 0
        else:
            walk = 0 if goes else self.move(view, target, foes, style)
        act["prayer"] = self.guard(view, foes, fresh, bool(walk), goes)
        self.sustain(view, act, foes, goes, not fresh and not target.far)
        if walk:
            act["walk"] = walk
        elif not under and (goes or style == MELEE or style == RANGED and target.far <= self.reach[style] - 0.5):
            act["attack"] = style  # between swings too: its set stays on and the attack goes on
            if style == MAGIC:
                act["mage"], self.cast_at = option, view.tick
            elif style == MELEE:
                act["melee"] = option
        going = goes and not walk
        self.drawn = (style, option) if going and view.self[WEAPON[style - 1]] < 0.5 and not self.drawn else None
        self.walked, self.swung = walk, going and not self.drawn
        return act

    # ---- what it sees

    def look(self, view, foes):
        """Where it stands and what its sets are; what the others have shown."""
        me, pit, o = view.self, view.pit, view.opponent
        tile = (round(pit.x * 26), round(pit.y * 26))
        if self.walked and 0 < self.walked <= 8 and (tile[0] - self.tile[0], tile[1] - self.tile[1]) != STEPS[self.walked - 1]:
            self.walls.add((self.tile, self.walked))
        self.tile = tile
        self.ticks = {}  # each style's ticks between attacks
        for k in range(1, 5):
            if me[f"set_{k}_present"] > 0.5:
                style = next(st for st, col in zip(STYLES, ("magic", "ranged", "melee")) if me[f"set_{k}_{col}"] > 0.5)
                self.ticks.setdefault(style, max(1, round(me[f"set_{k}_speed"] * 8) // EXPRESS))
        if MAGIC in self.ticks:
            self.ticks[MAGIC] = CAST_WAIT
        bow = SPELL_REACH if (getattr(self, "loadout", None) or "").partition("sets=")[2].partition(",")[0] == LONG_BOW else BOW_REACH
        self.reach = {MAGIC: SPELL_REACH, RANGED: bow, MELEE: 1}
        self.main = next(iter(self.ticks))  # what it lives by: the style of the set it comes in
        self.hp, self.max_hp = me.hitpoints * 99, me.max_hitpoints * 99
        self.wait = round(me.ticks_to_next_attack * 8)
        self.ready, self.held = self.wait <= 0, me.frozen_ticks > 0
        self.ice = MAGIC in self.ticks and me.ice_barrage_casts > 0 and me.magic_level * 99 >= ICE_LEVEL
        for e in foes:
            self.styles.setdefault(e.k, set()).add(e.style)
            if e.frozen:
                self.iced.add(e.k)
            elif e.k in self.iced:
                self.iced.discard(e.k)
                self.melted[e.k] = view.tick
        # score the habits on the swing its focus has just made at it
        swung = next((st for st, col in zip(STYLES, ("attack_magic", "attack_ranged", "attack_melee")) if o[col] > 0.5), 0)
        if self.called and o.attacked > 0.5 and swung:
            k, calls = self.called
            for habit, call in calls.items():
                self.habit.setdefault(k, {})[habit] = 0.8 * self.habit.get(k, {}).get(habit, 0.0) + (call == swung)
        self.called = None

    def hits_from(self, e, moving=False):
        """How far a player's swings reach this one: a spell's ten tiles once it has shown a staff, a bow's seven, a
        blade's one; a tile or two more at one that moves."""
        seen = self.styles[e.k]
        if MAGIC in seen:
            return SPELL_REACH
        if RANGED in seen:
            return BOW_REACH + (1 if moving else 0)
        return 1 + (2 if moving else 0)

    def holds(self, view, e, fresh):
        """Whether ice would stop a player now: one that has to come to it (no spells of its own, and a reach its bow
        beats), or any where it has a blade to bring to one that cannot leave, not in ice and past the last ice's immunity."""
        mine = self.reach[RANGED if RANGED in self.ticks else MAGIC]
        if not self.ice or e.frozen or e.far > SPELL_REACH + 2 or self.hits_from(e) >= mine and MELEE not in self.ticks:
            return False
        if e.focus and not fresh:
            return view.fight.opp_freeze_immunity <= 0 and view.fight.my_magic_hit_chance >= 0.2
        return view.tick > self.melted.get(e.k, -99) + IMMUNE

    # ---- whom to fight

    def worth(self, view, e, foes):
        """How good a focus a player is: an attacker that ice would stop, first; then one nearly down, one it can
        shoot from where it stands, one already in ice, one that is on it."""
        reach = max(self.reach[st] for st in self.ticks)
        score = 2.5 * (1 - min(1.0, e.hp)) + 1.0 * (e.hp < 0.25) + 0.5 * e.focus + 0.5 * e.on_me + 0.6 * e.frozen
        score -= 0.3 * max(0.0, e.far - reach)
        if self.held and (e.far > reach + 0.5 or not e.far):
            score -= 3.0  # out of its hands while it is in ice
        shown = [st for st, name in zip(STYLES, ("magic", "ranged", "melee")) if view.player_builds[f"foe{e.k}_can_{name}"] > 0.5]
        score += 0.7 * any(BEATS[st] in shown for st in self.ticks)  # bolts into robes, a blade into hide, a spell into plate
        if e.on_me and self.holds(view, e, not e.focus):
            score += 3.0 + 2.0 / (1.0 + e.far)
        if any(st in e.protects for st in self.ticks if st != MAGIC):
            score -= 0.5
        if e.focus and view.fight.pending_on_opponent > e.hp + 0.015:
            score -= 4.0  # hits on their way already finish it
        return score

    # ---- the swing

    def swing(self, view, target, fresh, foes):
        """What it attacks with, (style, spell, whether the attack goes out this tick): ice for a player it would
        stop, waiting out the spell's own delay when the next cast is nearer than a shot would leave it; else the
        style with the most damage a tick through the focus's prayer."""
        f = view.fight
        can_cast = self.ice and view.tick >= self.cast_at + CAST_WAIT
        if self.holds(view, target, fresh) and (target.on_me or len(foes) == 1 or target.far <= 6):
            return MAGIC, 1, self.ready and can_cast and target.far <= SPELL_REACH
        chance = {MAGIC: f.my_magic_hit_chance, RANGED: f.my_ranged_hit_chance, MELEE: f.my_melee_hit_chance}
        most = {MAGIC: 30.0, RANGED: f.my_ranged_max_hit * 99, MELEE: f.my_melee_max_hit * 99}
        pile = sum(1 for e in foes if e is not target and abs(e.dx - target.dx) <= 1 and abs(e.dy - target.dy) <= 1)
        near = abs(target.dx) + abs(target.dy) == 1
        finish = MELEE in self.ticks and target.hp <= 0.5 and self.special(view, target, near)
        if finish:
            return MELEE, finish, True
        best, best_rate = self.main, -1.0  # a mage with no cast left has no style to pick: it holds its attack
        for st in self.ticks:
            if st == MAGIC and not self.ice:
                continue
            rate = {MAGIC: 0.3 * 30, RANGED: 0.5 * 30, MELEE: 0.6 * 35}[st] if fresh else chance[st] * most[st]
            rate *= (BLOCKED if st in target.protects else 1.0) * (1 + 0.7 * pile if st == MAGIC else 1.0) / self.ticks[st]
            if st == MELEE and len(self.ticks) > 1 and not near:
                # the walk in, and whether it gets there: a player in ice waits for it, one with a blade comes
                rate *= 0.0 if self.held else 1 - target.far / 20 if target.frozen else 0.8 if self.hits_from(target) == 1 else 0.5
            if st == MELEE and len(self.ticks) > 1 and target.frozen and self.hits_from(target) == 1:
                rate *= 0.4  # it cannot swing back at one that stands off
            rate *= 1.3 if st == self.main else 1.0
            if rate > best_rate:
                best, best_rate = st, rate
        if best == MELEE:
            return best, self.special(view, target, near) or 1, self.ready and near
        option = 0
        if best == MAGIC:
            option = BLOOD if view.mask["mage"][BLOOD] and (self.hp < 80 or target.frozen) else ICE
        return best, option, self.ready and 0 < target.far <= self.reach[best] and (best != MAGIC or can_cast)

    def special(self, view, target, near):
        """The special to swing, or None: on a player low enough to fall, or with a full bar on one not praying
        against it."""
        if not near or not self.ready or target.hp > 0.6 and (view.self.special_energy < 1 or MELEE in target.protects):
            return None
        return next((k for k in SPECIALS if view.mask["melee"][k]), None)

    # ---- under a frozen player

    def under(self, view, target, foes, style):
        """Whether to be on its focus's tile this tick: the focus in ice, free itself, where nothing the focus has can hit
        it. To drink and eat until it is whole; or between two swings far enough apart to be back out for the next. A
        focus with a blade alone it walks away from instead, unless it is beside it to swing."""
        left = round(view.opponent.frozen_ticks * 32)
        if left <= 2 or self.held or not view.mask["walk"][UNDER]:
            self.hiding = False
            return False
        me = view.self
        heals = 16 if me.potion_5_doses > 0 else 20 if me.food > 0 else 18 if me.combo_food > 0 else 999  # its next one's
        whole = self.hp > self.max_hp - max(8, heals - 8) or target.hp < 0.35 and self.hp > 45  # or the kill is there
        steps = math.ceil(max(abs(target.dx), abs(target.dy)) / 2)
        shoots = self.hits_from(target) > 1
        others = any(e is not target and e.on_me and e.far <= self.hits_from(e, True) for e in foes)
        if self.hiding:
            self.hiding = not whole and not others
        elif shoots and not whole and not others and self.hp <= 62 and steps <= 3 and left > steps + 3:
            self.hiding = True
        if self.hiding:
            return True
        return (shoots or style == MELEE) and steps <= 1 and self.wait >= 2 and target.on_me

    # ---- protection

    def guard(self, view, foes, fresh, moving, swinging):
        """The prayer against the swings that can reach it now, each attacker's by the weapon it holds; its focus's,
        whose timer shows, weighs most on the tick its swing is due, and a focus that switches is met with the style
        its best-kept habit calls. With no swing to meet, Smite on its own."""
        me, o = view.self, view.opponent
        on = next((st for st, col in zip(STYLES, PROTECT) if me[col] > 0.5), 0)
        threat = dict.fromkeys(STYLES, 0.0)
        for e in foes:
            if not e.on_me and len(foes) > 1:
                continue
            spans = {MAGIC: SPELL_REACH, RANGED: BOW_REACH + 1, MELEE: 3 if e.frozen else 5}
            can = [st for st in self.styles[e.k] if e.far <= spans[st] + (1 if moving else 0)]
            if not can:
                continue
            style, weight = e.style if e.style in can else can[0], 1.0
            if e.focus and not fresh:
                if len(can) > 1:
                    calls = {"keeps": style, "swaps": next(st for st in can if st != style),
                             "reads": next((st for st in can if st != on), style)}
                    style = calls[max(calls, key=lambda h: self.habit.get(e.k, {}).get(h, 0.0))]
                    self.called = (e.k, calls)
                weight = 1.5 if o.ticks_to_next_attack <= 0 else 0.6
            threat[style] += weight
        best = max(STYLES, key=lambda st: threat[st])
        if not threat[best]:
            best = SMITE if swinging else on
        return best if best and view.mask["prayer"][best] else on

    # ---- food and potions

    def sustain(self, view, act, foes, swinging, safe):
        """Brews for hitpoints, a round of three and then the restore dose that gives back what they drained (a spell
        needs its level); a shark and a karambwan when a burst outruns the sips, or when no restore is left to pay for
        a brew; the ranging potion and prayer between rounds."""
        me, mask, build = view.self, view.mask, view.build
        potion, hp, top = mask["potion"], self.hp, self.max_hp
        hit = sum(1 for e in foes
                  if e.on_me and e.far and e.far <= self.hits_from(e, True) and (not e.frozen or e.far <= self.hits_from(e)))
        level, now = {MAGIC: (build.magic, me.magic_level), RANGED: (build.ranged, me.ranged_level),
                      MELEE: (build.attack, me.attack_level)}[MAGIC if MAGIC in self.ticks else self.main]
        sip = max(1, round(level * 9.9))  # what a brew takes from it
        drained = round((level - now) * 99)
        prayer = me.prayer * 99
        paid = potion[RESTORE] or me.potion_6_doses > 0  # a restore to undo the brew
        low = hp <= (90 if safe else 64 if hit else 78) - (0 if paid else 18)
        if potion[BREW] and (low and (drained < ROUND * sip or hp <= 40) or 0 < drained < ROUND * sip and hp <= top and paid):
            act["potion"] = BREW
        elif potion[RESTORE] and (drained >= sip or prayer < 12):
            act["potion"] = RESTORE
        elif potion[PRAYER] and prayer < 12:
            act["potion"] = PRAYER
        elif potion[RANGING] and RANGED in self.ticks and me.ranged_level < build.ranged + 0.04 and not hit:
            act["potion"] = RANGING
        elif potion[STRENGTH] and MELEE in self.ticks and me.strength_level < build.strength + 0.04:
            act["potion"] = STRENGTH
        elif potion[ATTACK] and MELEE in self.ticks and me.attack_level < build.attack + 0.04:
            act["potion"] = ATTACK
        healed = hp + (16 if act.get("potion") == BREW else 0)
        if mask["food"][1] and (healed <= (top - 20 if safe else 40 + 12 * hit if hit else 36) or not paid and hp <= (60 if hit else 70) and not swinging):
            act["food"] = 1
            healed += 20
        if mask["karambwan"][1] and (hit and healed <= 24 + 12 * hit or safe and not act.get("food") and healed <= top - 18):
            act["karambwan"] = 1

    # ---- where to stand

    def move(self, view, target, foes, style):
        """A step for a tick with no attack of its own, or 0: out of the reach of players in ice, away from those
        free to come, never out of its own reach of its focus; the walls it has met and the tiles its attacks
        did not leave for where its focus stands are remembered."""
        if not view.mask["walk"][1] or style == MELEE:
            return 0  # an attack with a blade walks in by itself
        reach = self.reach[style]
        x, y = self.tile
        spot = (x + target.dx, y + target.dy)
        lost = self.blind.get(self.tile) == spot
        best, best_value = 0, None
        for w, (sx, sy) in enumerate(((0, 0),) + STEPS):
            if w and (not view.mask["walk"][w] or (self.tile, w) in self.walls):
                continue
            value = -0.4 * max(0.0, math.hypot(x + sx, y + sy) - 12) - (0.35 if w else 0.0)
            if self.blind.get((x + sx, y + sy)) == spot:
                value -= 4.0
            if lost:
                value -= 0.5 * target.after(sx, sy)  # nearer its focus the rock is sooner out of the way
            for e in foes:
                d, mine = e.after(sx, sy), 1.0 if e.on_me or len(foes) == 1 else 0.3
                hits = self.hits_from(e, bool(w))
                if hits >= SPELL_REACH:
                    continue
                if e.frozen:
                    value -= mine * (3.0 + 0.5 * (hits - d)) if d <= hits else 0.0
                else:
                    value += 0.3 * mine * min(d, hits + 3)
            value -= 2.0 * max(0.0, target.after(sx, sy) - (reach - 0.5))
            if best_value is None or value > best_value:
                best, best_value = w, value
        if not best and self.ready and target.far > reach:
            return 9  # no step of its own gets nearer: the path to its focus
        return best
