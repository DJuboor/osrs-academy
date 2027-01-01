//! Every special attack the engine's swing handlers hold (CombatSwingHandler.getSpecial's registry: content.item's
//! special handlers, Korasi's sword, the staff of light, the Barrelchest anchor, the Nex weapons and the Ivandis flail),
//! what a duel's swing does with the ones engine.rs does not carry inline, and the enchanted bolts' effects as a shot
//! lands (BoltEffect). Each is its handler's swing in its order of draws; what a duel never reaches (a multi-combat
//! zone's other targets, an NPC victim's branches) is left out.

use super::*;
use crate::formulas::chance;

/// A special attack's handler.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Sp {
    Backstab,
    Chainhit,
    Snipe,
    Puncture,
    Sweep,
    Smash,
    PhantomStrike,
    Excalibur,
    AncientMace,
    Shatter,
    Powerstab,
    Powershot,
    Judgement,
    Feint,
    Warstrike,
    EnergyDrain,
    Snapshot,
    SliceAndDice,
    Impale,
    Cleave,
    Rampage,
    Shove,
    IceCleave,
    Hamstring,
    Liquefy,
    Sever,
    HealingBlade,
    Descent,
    QuickSmash,
    Clobber,
    Seercull,
    SpearWall,
    Weaken,
    Lightning,
    Disrupt,
    PowerOfLight,
    Sunder,
    BloodSacrifice,
    Evoke,
    Retainer,
}
use Sp::*;

/// The special a weapon's handler holds (each handler's newInstance registers), none for a weapon without one. The
/// unwieldable ids some handlers register (the godswords' and dragon weapons' 134xx, the dark bow's 148xx) are kept,
/// as the handlers keep them.
pub fn handler(id: i32) -> Option<Sp> {
    Some(match id {
        8872 | 8874 | 8876 | 8878 => Backstab,
        805 => Chainhit,
        8880 => Snipe,
        1215 | 1231 | 5680 | 5698 | 13465..=13468 => Puncture,
        3204 => Sweep,
        13902 | 13904 => Smash,
        13879..=13882 => PhantomStrike,
        35 | 14632 => Excalibur,
        11061 => AncientMace,
        1434 | 13479 => Shatter,
        7158 => Powerstab,
        859 | 10284 => Powershot,
        11694 | 13450 => Judgement,
        13899 | 13901 => Feint,
        11696 | 13451 => Warstrike,
        4151 => EnergyDrain,
        861 => Snapshot,
        14484 | 14486 => SliceAndDice,
        3101 => Impale,
        1305 | 13475 => Cleave,
        1377 => Rampage,
        1249 | 1263 | 3176 | 5716 | 5730 | 11716 | 14662 => Shove,
        11700 | 13453 => IceCleave,
        13883 => Hamstring,
        11037 => Liquefy,
        4587 | 13477 => Sever,
        11698 | 13452 => HealingBlade,
        11235 | 13405 | 14803..=14806 => Descent,
        4153 => QuickSmash,
        6739 => Clobber,
        6724 => Seercull,
        13905 | 13907 => SpearWall,
        6746 => Weaken,
        11730 => Lightning,
        16590 => Disrupt,
        16329 => PowerOfLight,
        10887 => Sunder,
        16015 => BloodSacrifice,
        16012 => Evoke,
        13117..=13146 => Retainer,
        _ => return None,
    })
}

impl Sp {
    /// The style whose handler holds it: 0 melee, 1 ranged.
    pub fn style(self) -> i32 {
        match self {
            Chainhit | Snipe | PhantomStrike | Powershot | Snapshot | Hamstring | Descent | Seercull | Evoke => 1,
            _ => 0,
        }
    }
    /// What its handler drains (Liquefy, which works under water alone, drains none in a duel).
    pub fn cost(self) -> i32 {
        match self {
            Chainhit => 10,
            Liquefy => 0,
            Puncture | Shatter | Feint | Impale | Cleave | Shove => 25,
            Sweep => 30,
            Smash | Powershot => 35,
            PhantomStrike | Judgement | EnergyDrain | SliceAndDice | Hamstring | HealingBlade | QuickSmash | SpearWall | Weaken | Sunder | BloodSacrifice | Retainer => 50,
            Sever | Snapshot | Descent => 55,
            Powerstab | IceCleave | Disrupt => 60,
            Backstab | Snipe | Evoke => 75,
            Excalibur | AncientMace | Warstrike | Rampage | Clobber | Seercull | Lightning | PowerOfLight => 100,
        }
    }
    /// The defence bonus its melee roll is made against whatever its wielder's style (MeleeSwingHandler.defenceStyle): 0
    /// stab, 1 slash, 2 crush; -1 for the style's own.
    pub fn against(self) -> i8 {
        match self {
            Puncture | Cleave | EnergyDrain | Sever | Sweep | Judgement | Warstrike | HealingBlade | IceCleave | SliceAndDice | Lightning => 1,
            Shatter | AncientMace => 2,
            Weaken => 0,
            _ => -1,
        }
    }
    /// Its handler's swing goes out on the bar's click (fireEvent("instant_spec")): the granite maul's, and the three
    /// that need no target (Rampage, Excalibur's Sanctuary, the staff of light's Power of Light).
    pub fn instant(self) -> bool {
        matches!(self, QuickSmash | Excalibur | Rampage | PowerOfLight)
    }
    /// Its handler asks Death to the Dorgeshuun done (DeathToTheDorgeshuun.maySpecial): the bone dagger's and the
    /// Dorgeshuun crossbow's.
    pub fn dorgeshuun(self) -> bool {
        matches!(self, Backstab | Snipe)
    }
}

/// duel_macro's bar (Duel.macroCost): what it asks of a weapon, -1 for one with no special.
pub fn bar_cost(id: i32) -> i32 {
    handler(id).map_or(-1, |s| s.cost())
}

/// Fighter.quests' bit for Death to the Dorgeshuun done.
pub const DORGESHUUN: u8 = 4;

/// The enchanted bolts' effects (BoltEffect's order) and their chance against a player, in hundredths.
pub const OPAL: i8 = 0;
pub const JADE: i8 = 1;
pub const PEARL: i8 = 2;
pub const TOPAZ: i8 = 3;
pub const SAPPHIRE: i8 = 4;
pub const EMERALD: i8 = 5;
pub const RUBY: i8 = 6;
pub const DIAMOND: i8 = 7;
pub const DRAGON: i8 = 8;
pub const ONYX: i8 = 9;
const PVP: [f64; 10] = [5.0, 6.0, 6.0, 4.0, 5.0, 54.0, 11.0, 5.0, 6.0, 10.0];
pub const ZARYTE: i32 = 16012;
pub const STAFF_OF_LIGHT: i32 = 16329;

/// What a special's swing leaves for the rest of CombatPulse.swing beside its hits: its delay, the max it records, the
/// style its hits are formatted under, and what its handler does past the ordinary swing.
#[derive(Clone, Copy, Debug)]
pub(in crate::duel) struct Out {
    pub est: [i32; 4],
    pub n: usize,
    /// one battle state with a secondary hit (both formatted, Smite on their total)
    pub two: bool,
    pub max: i32,
    pub delay: i32,
    /// the style getFormattedHit reads (state.style: the Saradomin sword's and Korasi's sword's are magic)
    pub pstyle: usize,
    /// getFormattedHit is formatHit alone (the ancient mace's, Korasi's sword's): no prayer, no shield
    pub raw: bool,
    /// Korasi's sword: its hit is a target state's (adjustBattleState's recursion), the outer state's own after it
    pub disrupt: bool,
    /// Ice Cleave: a hit over 0 freezes the victim for 33 ticks
    pub freeze: bool,
    /// the shot's bolt effect at its landing (-1: none), certain where it can work (the zaryte crossbow's special)
    pub bolt: i8,
    pub evoke: bool,
    /// its two hits are battle states of their own, the second magic's (the Saradomin sword's)
    pub split: bool,
}

impl Fight {
    /// isAccurateImpact with a defence modifier: the accuracy roll of side i's swing at side t, its defence roll scaled.
    pub(super) fn chance_dm(&mut self, i: usize, accuracy_mod: f64, defence_mod: f64) -> bool {
        let t = self.target(i);
        let (a, v) = (self.p[i].rolls(), self.p[t].rolls());
        let (acc, def) = match self.p[i].cstyle {
            1 => (a.ranged_accuracy(), v.defence(a.bonus_type)),
            _ => (a.melee_accuracy(), v.defence(self.p[i].against())),
        };
        if defence_mod == 1.0 {
            return self.m.next_double() < chance(acc, def, accuracy_mod);
        }
        let (at, d) = (acc as f64 * accuracy_mod * 1.0, def as f64 * defence_mod);
        self.m.next_double() < if at > d { 1.0 - (d + 2.0) / (2.0 * (at + 1.0)) } else { at / (2.0 * (d + 1.0)) }
    }

    /// RangeSwingHandler.calculateHit for side i's swing: a thrown weapon's leaves the arrow slot's ranged strength out.
    pub(super) fn ranged_hit(&self, i: usize, modifier: f64) -> i32 {
        let p = &self.p[i];
        let mut r = p.rolls();
        if it(p.weapon()).ammo_slot == 3 && p.equip[13].n > 0 {
            r.bonus[14] -= it(p.equip[13].id).bonus[14];
        }
        r.ranged_max(modifier, false)
    }

    /// Skills.updateLevel(skill, -amount, 0) on side v: the level down by `amount`, no lower than 0.
    fn drain(&mut self, v: usize, skill: usize, amount: i32) {
        let p = &mut self.p[v];
        p.dynamic[skill] = (p.dynamic[skill] - amount).max(0);
    }

    /// The instant specials' swings (the bar's click, or a swing's at its timer): no target, no hit (the handler
    /// returns -1); the energy is drained first (Settings.drainSpecial); false without it.
    pub(super) fn sanctuary(&mut self, i: usize, sp: Sp) -> bool {
        let p = &mut self.p[i];
        p.spec_on = false;
        if sp.cost() > p.spec_energy {
            return false;
        }
        p.spec_energy -= sp.cost();
        let st = |p: &Fighter, s: usize| p.fixed[s];
        match sp {
            // Excalibur's Sanctuary: Defence up 8; the enhanced one's a heal over time (4 every 3 ticks, 20 in all) and 15%
            Excalibur if p.weapon() == 35 => update(p, DEF, 8, st(p, DEF) + 8),
            Excalibur => {
                p.hot = (1, 3, 20);
                let (up, top) = ((st(p, DEF) as f64 * 0.15) as i32, (st(p, DEF) as f64 * 1.15) as i32);
                update(p, DEF, up, top);
            }
            // Rampage: a tenth off Attack, Defence, Ranged and Magic (by skill id), Strength up 10 and a quarter of what came off
            Rampage => {
                let mut boost = 0;
                for s in [ATT, DEF, RNG, MAG] {
                    let drain = (p.dynamic[s] as f64 * 0.1) as i32;
                    boost += drain;
                    update(p, s, -drain, 0);
                }
                let boost = 10 + boost / 4;
                let top = (st(p, STR) + boost).max(p.dynamic[STR]);
                update(p, STR, boost, top);
            }
            // Power of Light: a minute of melee hits halved while the staff is in hand
            _ => p.sol_until = self.tick + 100,
        }
        true
    }

    /// CombatTabInterface.instantSpec: the bar just turned on, the worn weapon's special swings at once if it is one
    /// that goes out on the click (the granite maul's at the side's victim, the others with no target).
    pub(in crate::duel) fn instant(&mut self, i: usize) {
        match handler(self.p[i].weapon()) {
            Some(QuickSmash) => _ = self.maul(i, false),
            Some(s) if s.instant() => _ = self.sanctuary(i, s),
            _ => {}
        }
    }

    /// The swing of a special engine.rs does not carry inline, after its bar's energy is drained: its hits and what its
    /// handler does beside them (drains, a timer or pulse on the victim). `quiver`: the ammunition as the swing began.
    pub(super) fn special(&mut self, i: usize, o: usize, sp: Sp, quiver: Slot) -> Out {
        // the style each handler's state carries: the Seercull's none (3), which no prayer cuts
        let pstyle = if sp == Seercull { 3 } else { sp.style() as usize };
        let mut out = Out { est: [0; 4], n: 1, two: false, max: 0, delay: 1, pstyle, raw: false, disrupt: false, freeze: false, bolt: -1, evoke: false, split: false };
        let shot = 1 + (self.dist_of(i, o) * 0.3).ceil() as i32;
        let melee = |f: &Fight, m: f64| f.p[i].rolls().melee_max(m);
        match sp {
            // the bone dagger's Backstab and the Dorgeshuun crossbow's Snipe: certain on a victim this side was
            // not the last to hurt; the hit comes off Defence not lowered yet
            Backstab | Snipe => {
                if self.p[o].hurt_by != i as i16 || self.chance(i, 1.0) {
                    let top = if sp == Snipe { self.ranged_hit(i, 1.0) } else { melee(self, 1.0) };
                    out.est[0] = self.r.random(top + 1);
                    if self.p[o].dynamic[DEF] >= self.p[o].fixed[DEF] {
                        self.drain(o, DEF, out.est[0]);
                    }
                }
                if sp == Snipe {
                    out.delay = shot;
                }
            }
            // the dragon halberd's Sweep (one target: a player is one tile), the rune claws' Impale, the Zamorak godsword's
            // Ice Cleave, the ancient godsword's Blood Sacrifice
            Sweep | Impale | IceCleave | BloodSacrifice => {
                if self.chance(i, if matches!(sp, Sweep | Impale) { 1.0 } else { 2.0 }) {
                    let top = melee(self, 1.1);
                    out.est[0] = self.r.random(top + 1);
                }
                self.p[i].slow = sp == Impale; // CombatPulse: its next swing a tick later
                out.freeze = sp == IceCleave;
                if sp == BloodSacrifice && out.est[0] > 0 {
                    self.q.push(Pulse::Mark(i as u8, o as u8, self.tick + 8));
                }
            }
            // Statius's warhammer's Smash: a quarter of the max more, and 30% off the victim's Defence
            Smash => {
                if self.chance(i, 1.0) {
                    let top = melee(self, 1.0);
                    out.est[0] = top / 4 + self.r.random(top + 1);
                    let lower = (self.p[o].dynamic[DEF] as f64 * 0.30) as i32;
                    self.drain(o, DEF, lower);
                }
            }
            // Morrigan's javelin's Phantom Strike: the hit bleeds again, 5 every 3 ticks, as much as it was
            PhantomStrike => {
                out.max = self.ranged_hit(i, 1.0);
                if self.chance(i, 1.0) {
                    out.est[0] = self.r.random(out.max + 1);
                }
                let v = &mut self.p[o];
                if let Some(b) = v.bleed.iter_mut().find(|b| b.0 == 0) {
                    *b = (1, out.est[0], i as u8, 0);
                }
                out.delay = shot;
            }
            // the ancient mace's: prayer drained by the hit, and as much to the wielder, above its own by this hit at most; protection prayers go through
            AncientMace => {
                if self.chance(i, 1.0) {
                    let top = melee(self, 1.0);
                    out.est[0] = self.r.random(top + 1);
                    let p = &mut self.p[i];
                    p.prayer_points = p.prayer_points.max((p.prayer_points + out.est[0] as f64).min((p.fixed[PRAY] + out.est[0]) as f64));
                    let v = &mut self.p[o];
                    v.prayer_points = (v.prayer_points - out.est[0] as f64).max(0.0);
                }
                out.raw = true;
            }
            // the magic longbow's and composite bow's Powershot: no accuracy roll, no prayer in its strength
            Powershot => {
                let top = self.p[i].rolls().special_arrow_max(it(quiver.id).bonus[14]);
                out.est[0] = self.r.random(top + 1);
                out.delay = shot;
            }
            // Vesta's longsword's Feint: a fifth of the max at least, against a quarter of the defence
            Feint => {
                if self.chance_dm(i, 1.0, 0.25) {
                    let least = melee(self, 0.2);
                    let top = melee(self, 1.0);
                    out.est[0] = least + self.r.random(top + 1);
                }
            }
            // the dragon spear's and Zamorakian spear's Shove: no hit; the victim's walk and fight stop, it is stunned for
            // 5 ticks (its movement locked) and pushed a tile away from the wielder
            Shove => {
                out.est[0] = -1;
                let (v, s) = ((self.p[o].x, self.p[o].y), (self.p[i].x, self.p[i].y));
                let dir = ((v.0 - s.0).signum(), (v.1 - s.1).signum());
                let tick = self.tick;
                let p = &mut self.p[o];
                p.q_reset();
                p.clear_pulse(tick);
                if 5 > p.bound - tick {
                    p.bound = tick + 5;
                }
                if dir != (0, 0) && self.can_step(v, dir) {
                    self.p[o].add_path(v.0 + dir.0, v.1 + dir.1);
                }
            }
            // Morrigan's throwing axe's Hamstring: a fifth of the max at least (the victim's run drain, four times over
            // for 100 ticks, is nothing to a duel's walkers)
            Hamstring => {
                out.max = self.ranged_hit(i, 1.2);
                if self.chance(i, 1.0) {
                    let least = self.ranged_hit(i, 0.2);
                    let top = self.ranged_hit(i, 1.0);
                    out.est[0] = least + self.r.random(top + 1);
                }
                out.delay = shot;
            }
            // the dragon axe's Clobber (the engine's own): the hit comes off the victim's Defence and Magic, landed or not
            Clobber => {
                if self.chance(i, 1.0) {
                    out.max = melee(self, 1.0);
                    out.est[0] = self.r.random(out.max + 1);
                }
                self.drain(o, DEF, out.est[0]);
                self.drain(o, MAG, out.est[0]);
            }
            // the Seercull's Soulshot: no accuracy roll, no prayer in its strength; the hit comes off the victim's Magic
            // while that is not drained
            Seercull => {
                let top = self.p[i].rolls().special_arrow_max(it(quiver.id).bonus[14]);
                out.est[0] = self.r.random(top + 1);
                if self.p[o].dynamic[MAG] >= self.p[o].fixed[MAG] {
                    self.drain(o, MAG, out.est[0]);
                }
            }
            // Darklight's Weaken: a twentieth (and one) off the victim's Defence, Attack and Strength
            Weaken => {
                if self.chance(i, 1.0) {
                    let top = melee(self, 1.0);
                    out.est[0] = self.r.random(top + 1);
                    for s in [DEF, ATT, STR] {
                        let lower = (self.p[o].fixed[s] as f64 * 0.05) as i32 + 1;
                        self.drain(o, s, lower);
                    }
                }
            }
            // the Saradomin sword's Saradomin's Lightning: a melee hit and 1-16 of magic, none through Protect from Magic
            Lightning => {
                if self.chance(i, 1.0) {
                    let top = melee(self, 1.1);
                    out.est[0] = self.r.random(top + 1);
                    out.est[1] = 1 + self.r.random(16);
                    if self.p[o].praying(PROTECT[2]) {
                        out.est[1] = 0;
                    }
                }
                out.n = 2;
                out.split = true;
            }
            // Korasi's sword's Disrupt: half to one and a half of the max, never missing, through protection prayers
            Disrupt => {
                let top = melee(self, 1.0);
                out.est[0] = top / 2 + self.r.random(top + 1);
                out.pstyle = 2;
                out.raw = true;
                out.disrupt = true;
            }
            // the Barrelchest anchor's Sunder: a tenth of the hit off Defence, or with that at 1 Attack, then Ranged, then Magic
            Sunder => {
                if self.chance_dm(i, 2.0, 1.0) {
                    out.max = melee(self, 1.1);
                    out.est[0] = self.r.random(out.max + 1);
                    let skill = [DEF, ATT, RNG, MAG].into_iter().find(|&s| self.p[o].dynamic[s] > 1).unwrap_or(MAG);
                    let drain = out.est[0] / 10;
                    if drain > 0 {
                        self.drain(o, skill, drain);
                    }
                }
            }
            // the zaryte crossbow's Evoke: twice the accuracy; a diamond bolt pierces for certain, any other's effect is certain on a hit
            Evoke => {
                let effect = it(quiver.id).bolt;
                if self.chance_dm(i, 2.0, 1.0) {
                    let top = self.ranged_hit(i, 1.0);
                    out.max = if effect == DIAMOND { (top as f64 * (1.15 * 1.1)) as i32 } else { top };
                    out.est[0] = self.r.random(out.max + 1);
                    out.bolt = if effect == DIAMOND { -1 } else { effect };
                }
                out.evoke = true;
                out.delay = shot;
            }
            // the Ivandis flail's: an ordinary roll (its hold is on the Vyrewatch alone)
            Retainer => {
                if self.chance(i, 1.0) {
                    out.max = melee(self, 1.0);
                    out.est[0] = self.r.random(out.max + 1);
                }
            }
            _ => unreachable!("a special engine.rs swings itself"),
        }
        out
    }

    /// Pathfinder.find(DUMB) one tile from `at` in `dir`: the step's clipping.
    fn can_step(&self, at: (i32, i32), dir: (i32, i32)) -> bool {
        use crate::path::{E, N, NE, NW, S, SE, SW, W};
        let c = |x: i32, y: i32| clip_at(self.ground, x, y);
        let next = (at.0 + dir.0, at.1 + dir.1);
        !match dir {
            (0, 1) => c(next.0, next.1) & N != 0,
            (1, 0) => c(next.0, next.1) & E != 0,
            (0, -1) => c(next.0, next.1) & S != 0,
            (-1, 0) => c(next.0, next.1) & W != 0,
            (dx, dy) => {
                let diag = match (dx, dy) { (1, 1) => NE, (-1, 1) => NW, (1, -1) => SE, _ => SW };
                c(next.0 - dx, next.1) & (if dx > 0 { E } else { W }) != 0 || c(next.0, next.1 - dy) & (if dy > 0 { N } else { S }) != 0 || c(next.0, next.1) & diag != 0
            }
        }
    }

    /// RangeSwingHandler.impact's bolt effect as the shot lands (BoltEffect.canFire then impact), on the hit's first
    /// hitsplat: its chance against a player unless `certain` (the zaryte crossbow's special); a tenth stronger while
    /// the shooter wields the zaryte crossbow.
    pub(super) fn bolt(&mut self, by: usize, v: usize, effect: i8, certain: bool, est: &mut i32) {
        let power = if self.p[by].weapon() == ZARYTE { 1.1 } else { 1.0 };
        let wears = |p: &Fighter, ids: &[i32]| p.equip.iter().any(|s| s.n > 0 && ids.contains(&s.id));
        let allows = match effect {
            JADE => {
                let level = self.p[v].agility as f64;
                let success = ((level * 50.0 - 80.0 * 15.0) / 80.0 / 3.0 * 4.0).ceil();
                let roll = self.r.random(99);
                !(success >= roll as f64)
            }
            PEARL => !wears(&self.p[v], &[1383, 1395]),
            RUBY => {
                let pp = (self.p[by].hp as f64 * 0.10) as i32;
                pp >= 1 && self.p[by].hp - pp >= 1
            }
            DRAGON => !wears(&self.p[v], &[1540, 11283]),
            _ => true,
        };
        if !allows || !(certain || self.r.next_double() < PVP[effect as usize] / 100.0) {
            return;
        }
        match effect {
            OPAL => *est += crate::formulas::ranged_share(self.p[by].dynamic[RNG], 1.0 / 10.0, power),
            PEARL => *est += crate::formulas::ranged_share(self.p[by].dynamic[RNG], 1.0 / 20.0, power),
            JADE => {
                let tick = self.tick;
                let p = &mut self.p[v];
                if 2 > p.locked - tick {
                    p.locked = tick + 2;
                }
                if 2 > p.bound - tick {
                    p.bound = tick + 2;
                }
            }
            TOPAZ => {
                let level = (self.p[v].dynamic[MAG] as f64 * 0.03) as i32;
                self.drain(v, MAG, level);
            }
            SAPPHIRE => {
                let give = (self.p[v].prayer_points * 0.05 * power) as i32;
                if give > 0 {
                    let q = &mut self.p[v];
                    q.prayer_points = (q.prayer_points - give as f64).max(0.0);
                    let p = &mut self.p[by];
                    p.prayer_points = (p.prayer_points + give as f64).max(0.0).min(p.fixed[PRAY] as f64);
                }
            }
            EMERALD => {
                let s = (40.0 * power) as i32;
                let q = &mut self.p[v];
                if q.poison == 0 {
                    q.poison = 1;
                    q.severity = s;
                } else if q.severity <= s {
                    q.severity = s;
                }
            }
            RUBY => {
                let cap = (100.0 * power).round() as i32;
                let vp = ((self.p[v].hp as f64 * 0.20 * power) as i32).min(cap);
                let pp = (self.p[by].hp as f64 * 0.10) as i32;
                *est = vp;
                self.impact_manual(by, pp);
            }
            DRAGON => *est += crate::formulas::ranged_share(self.p[by].dynamic[RNG], 1.0 / 5.0, power),
            ONYX => {
                *est += (*est as f64 * 0.20 * power) as i32;
                let p = &mut self.p[by];
                let heal = (*est as f64 * 0.25) as i32;
                let max = p.fixed[HP];
                p.hp = if p.hp + heal > max { max.max(p.hp) } else { p.hp + heal };
            }
            _ => {}
        }
    }

    /// The timers the specials leave on side i, run in its tick after its others (TimerManager.processTimers): a
    /// javelin's bleed (5 every 3 ticks), Excalibur's heal (4 every 3 ticks); a new one's first run 3 ticks on.
    pub(super) fn special_timers(&mut self, i: usize) {
        let tick = self.tick;
        for k in 0..self.p[i].bleed.len() {
            let (state, left, by, at) = self.p[i].bleed[k];
            if state == 2 && at <= tick {
                let d = left.min(5);
                self.p[i].bleed[k] = if left - d > 0 { (2, left - d, by, tick + 3) } else { (0, 0, 0, 0) };
                self.impact_manual(i, d);
            }
        }
        let p = &mut self.p[i];
        if p.hot.0 == 2 && p.hot.1 <= tick {
            let d = p.hot.2.min(4);
            p.hot.2 -= d;
            let max = p.fixed[HP];
            p.hp = if p.hp + d > max { max.max(p.hp) } else { p.hp + d };
            p.hot = if p.hot.2 > 0 { (2, tick + 3, p.hot.2) } else { (0, 0, 0) };
        }
        for b in p.bleed.iter_mut().filter(|b| b.0 == 1) {
            (b.0, b.3) = (2, tick + 3);
        }
        if p.hot.0 == 1 {
            p.hot.1 += tick;
            p.hot.0 = 2;
        }
    }
}

/// Skills.updateLevel(skill, amount, maximum).
pub(super) fn update(p: &mut Fighter, s: usize, amount: i32, maximum: i32) {
    if amount > 0 && p.dynamic[s] > maximum {
        return;
    }
    let l = p.dynamic[s] + amount;
    p.dynamic[s] = if l < 0 { 0 } else if (amount < 0 && l < maximum) || (amount > 0 && l > maximum) { maximum } else { l };
}
