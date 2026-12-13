//! The Ancient Curses (content.skill.prayer.AncientCurses) as a duel's sides pray them: which curses go together,
//! Turmoil's boost, the saps' and leeches' drains and their caps, the Deflects' hit back, Soul Split's heal and prayer
//! drain. A side prays them when its build is on the curses (Build::curses); the book's drain rates are data's
//! (PrayerType's), and a Deflect protects as its protection prayer does (Fighter::praying, Prayer.get). Wrath (a
//! death's blast), Berserker and Deflect Summoning are left out: a duel ends at a death, no kit names Berserker and
//! no duel has a familiar. Drains here land on players only: no duel kit prays the curses at a monster.

use super::*;

/// The drains a sap or leech puts on its victim, each a key of AncientCurses.CurseState.drain: the curse and the skill.
pub const DRAINS: [(u8, usize); 12] = [(P_SAP_WARRIOR, ATT), (P_SAP_WARRIOR, STR), (P_SAP_WARRIOR, DEF), (P_SAP_RANGER, RNG), (P_SAP_RANGER, DEF), (P_SAP_MAGE, MAG),
    (P_SAP_MAGE, DEF), (P_LEECH_ATTACK, ATT), (P_LEECH_RANGED, RNG), (P_LEECH_MAGIC, MAG), (P_LEECH_DEFENCE, DEF), (P_LEECH_STRENGTH, STR)];
pub const NDRAINS: usize = DRAINS.len();
/// AncientCurses.CHANCE: one swing in four sets each sap or leech off.
pub const CHANCE: i32 = 4;
/// AncientCurses.DEFLECT_PERCENT: a Deflect sends a tenth of the hit back this share of the times it blocks.
pub const DEFLECT_PERCENT: i32 = 40;
/// A drain's first step and its cap, in whole percent (a sap's 10 to 20, a leech's 10 to 25), and a leech's boost's (5 to 10).
const SAP: (i8, i8) = (10, 20);
const LEECH: (i8, i8) = (10, 25);
const BOOST: (i8, i8) = (5, 10);
/// Ticks a drain on a side holds before it eases back a percent (AncientCurses.tick).
const EASE: i32 = 10;

fn sap(p: u8) -> bool {
    (P_SAP_WARRIOR..=P_SAP_SPIRIT).contains(&p)
}
fn leech(p: u8) -> bool {
    (P_LEECH_ATTACK..=P_LEECH_SPECIAL).contains(&p)
}
/// The Deflects, Wrath and Soul Split: one at a time (AncientCurses.OVERHEADS).
fn overhead(p: u8) -> bool {
    (P_DEFLECT_MAGIC..=P_DEFLECT_MELEE).contains(&p) || p == P_SOUL_SPLIT || p == 46
}
/// The skill a leech takes and gives, if it is one of the five stat leeches.
fn leeched(p: u8) -> Option<usize> {
    match p {
        P_LEECH_ATTACK => Some(ATT),
        P_LEECH_RANGED => Some(RNG),
        P_LEECH_MAGIC => Some(MAG),
        P_LEECH_DEFENCE => Some(DEF),
        P_LEECH_STRENGTH => Some(STR),
        _ => None,
    }
}

/// AncientCurses.conflicts: whether turning `p` on turns `other` off. Saps go together and leeches together, never a
/// sap with a leech nor either with Turmoil; one of the Deflects, Wrath and Soul Split; Deflect Summoning goes with a
/// Deflect but not with Wrath or Soul Split; Protect Item and Berserker go with anything.
pub fn conflicts(other: u8, p: u8) -> bool {
    if other == p {
        return false;
    }
    let drainer = |t: u8| sap(t) || leech(t);
    if p == P_TURMOIL && drainer(other) || other == P_TURMOIL && drainer(p) {
        return true;
    }
    if sap(p) && leech(other) || leech(p) && sap(other) {
        return true;
    }
    if overhead(p) && overhead(other) {
        return true;
    }
    let not_with_summoning = |t: u8| t == 46 || t == P_SOUL_SPLIT;
    p == 35 && not_with_summoning(other) || other == 35 && not_with_summoning(p)
}

/// AncientCurses.toggle on: what it conflicts with goes off, in the order they went on, then it goes on last.
pub(super) fn on(f: &mut Fighter, p: u8) {
    let mut keep = [0u8; 8];
    let mut n = 0;
    for k in 0..f.nprayers {
        let q = f.prayers[k];
        if q >= P_CURSES && conflicts(q, p) {
            off(f, q);
        } else {
            keep[n] = q;
            n += 1;
        }
    }
    if n < keep.len() {
        keep[n] = p;
        n += 1;
    }
    f.prayers = keep;
    f.nprayers = n;
}

/// AncientCurses.toggle off: a leech's boost goes with it.
pub(super) fn off(f: &mut Fighter, p: u8) {
    if let Some(s) = leeched(p) {
        f.cboost[s] = 0;
    }
}

/// The Attack, Strength and Defence Turmoil reads of a side (its static levels).
pub fn levels(f: &Fighter) -> [i32; 3] {
    [f.fixed[ATT], f.fixed[STR], f.fixed[DEF]]
}

/// Duel.clear's: a fight starts with no curse on either side, nothing drained, no boost and no attacker.
pub fn clear(f: &mut Fighter) {
    (f.cboost, f.cdrain, f.crenewed, f.cursed_by, f.tlv, f.clv) = ([0; 7], [0; NDRAINS], [0; NDRAINS], -1, [0; 3], [0; 3]);
}

impl Fighter {
    /// CurseState.drained: the drains on a skill, at most 90.
    pub fn drained(&self, skill: usize) -> i32 {
        DRAINS.iter().zip(self.cdrain).filter(|(d, _)| d.1 == skill).map(|(_, v)| v as i32).sum::<i32>().min(90)
    }
    /// AncientCurses.turmoil: 15% Attack and Defence and 23% Strength, plus 15% (Strength 10%) of the opponent's level
    /// (its victim, else the side that last cursed it) counted no higher than its own.
    pub fn turmoil(&self, skill: usize) -> f64 {
        let (base, share, k) = match skill {
            ATT => (0.15, 0.15, 0),
            STR => (0.23, 0.10, 1),
            DEF => (0.15, 0.15, 2),
            _ => return 0.0,
        };
        let own = self.fixed[skill].max(1);
        let theirs = if self.victim { self.tlv[k] } else { self.clv[k] };
        base + share * theirs.min(own) as f64 / own as f64
    }
    /// AncientCurses.skillBonus by skill: Turmoil's, its leeches' boosts, less the drains on it (fractions).
    pub fn curse_bonus(&self) -> [f64; 7] {
        let mut out = [0.0; 7];
        if !self.build.curses && self.cdrain.iter().all(|&d| d == 0) {
            return out;
        }
        let turmoil = self.praying(P_TURMOIL);
        for s in [ATT, DEF, STR, RNG, MAG] {
            let mut b = 0.0;
            if turmoil {
                b += self.turmoil(s);
            }
            out[s] = b + (self.cboost[s] as i32 - self.drained(s)) as f64 / 100.0;
        }
        out
    }
}

/// AncientCurses.tick (Prayer.tick's first): each drain on the side eases back a percent once it has held EASE ticks.
pub(super) fn ease(f: &mut Fighter, now: i32) {
    for k in 0..NDRAINS {
        if f.cdrain[k] == 0 || now - f.crenewed[k] < EASE {
            continue;
        }
        f.cdrain[k] -= 1;
        f.crenewed[k] = if f.cdrain[k] > 0 { now } else { 0 };
    }
}

impl Fight {
    /// AncientCurses.onHit (CombatSwingHandler.adjustBattleState, a battle state's formatted hits summed): with any
    /// curse on, side v remembers i as its attacker, Soul Split heals a fifth of the hit and takes a fifth from v's
    /// prayer, and each sap and leech on rolls its one chance in four, in the order they went on.
    pub(super) fn cursed(&mut self, i: usize, v: usize, hit: i32) {
        let a = &self.p[i];
        if !a.prayers[..a.nprayers].iter().any(|&q| q >= P_CURSES) {
            return;
        }
        let lv = levels(&self.p[i]);
        (self.p[v].cursed_by, self.p[v].clv) = (i as i8, lv);
        if self.p[i].praying(P_SOUL_SPLIT) && hit > 0 {
            let share = hit / 5;
            if share > 0 {
                let p = &mut self.p[i];
                p.hp = (p.hp + share).min(p.fixed[HP]).max(p.hp); // Skills.heal
                let o = &mut self.p[v];
                o.prayer_points = (o.prayer_points - share as f64).max(0.0);
            }
        }
        let (on, n) = (self.p[i].prayers, self.p[i].nprayers);
        for &t in &on[..n] {
            if !sap(t) && !leech(t) {
                continue;
            }
            if self.r.random(CHANCE) != 0 {
                continue;
            }
            self.curse(i, v, t);
        }
    }

    /// AncientCurses.curse: one sap or leech landing on side v.
    fn curse(&mut self, i: usize, v: usize, t: u8) {
        match t {
            P_SAP_SPIRIT | P_LEECH_SPECIAL => {
                let spec = self.p[v].spec_energy;
                if spec <= 0 {
                    return;
                }
                let taken = spec.min(10);
                self.p[v].spec_energy -= taken;
                if t == P_LEECH_SPECIAL {
                    self.p[i].spec_energy = (self.p[i].spec_energy + taken).min(100);
                }
            }
            P_LEECH_ENERGY => {
                let run = self.p[v].run_energy;
                if run <= 0.0 {
                    return;
                }
                let taken = run.min(10.0);
                self.p[v].run_energy = (run - taken).clamp(0.0, 100.0); // Settings.updateRunEnergy
                self.p[i].run_energy = (self.p[i].run_energy + taken).clamp(0.0, 100.0);
            }
            _ => {
                let (first, cap) = if leech(t) { LEECH } else { SAP };
                let tick = self.tick;
                let o = &mut self.p[v];
                for (k, d) in DRAINS.iter().enumerate() {
                    if d.0 == t {
                        o.cdrain[k] = if o.cdrain[k] > 0 { (o.cdrain[k] + 1).min(cap) } else { first };
                        o.crenewed[k] = tick;
                    }
                }
                if let Some(s) = leeched(t) {
                    let b = &mut self.p[i].cboost[s];
                    *b = if *b == 0 { BOOST.0 } else { (*b + 1).min(BOOST.1) };
                }
            }
        }
    }

    /// AncientCurses.deflect (Entity.getFormattedHit, the protection blocking side a's hit at side t): with the style's
    /// Deflect on, DEFLECT_PERCENT of the time a tenth of the hit as it would have landed goes back, a tick on.
    pub(super) fn deflect(&mut self, t: usize, a: usize, style: usize, hit: i32) {
        if self.p[t].pmask >> DEFLECT[style] & 1 == 0 || a == t {
            return;
        }
        if self.r.random(100) >= DEFLECT_PERCENT {
            return;
        }
        let back = hit / 10;
        if back > 0 && self.p[a].hp > 0 {
            self.q.push(Pulse::Deflect(t as u8, a as u8, back));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A side on the curses at 99s with `on` prayed, prayer full, and its victim's levels.
    fn cursing(on: &[u8]) -> Fighter {
        let mut f = Fighter::new(-1);
        f.build.curses = true;
        f.fixed = [99; 7];
        f.dynamic = [99; 7];
        f.prayer_points = 99.0;
        f.hp = 99;
        for &p in on {
            f.toggle(p);
        }
        f
    }

    /// The wiki's table of which curses go together (AncientCurses.conflicts).
    #[test]
    fn the_curses_go_together_as_the_book_has_them() {
        let f = cursing(&[P_SAP_WARRIOR, P_SAP_RANGER, P_DEFLECT_MELEE]);
        assert_eq!(&f.prayers[..f.nprayers], &[P_SAP_WARRIOR, P_SAP_RANGER, P_DEFLECT_MELEE]);
        let f = cursing(&[P_SAP_WARRIOR, P_SAP_RANGER, P_DEFLECT_MELEE, P_LEECH_ATTACK]); // a leech puts the saps off
        assert_eq!(&f.prayers[..f.nprayers], &[P_DEFLECT_MELEE, P_LEECH_ATTACK]);
        let f = cursing(&[P_LEECH_ATTACK, P_LEECH_STRENGTH, P_DEFLECT_MAGIC, P_TURMOIL]); // Turmoil puts the leeches off, keeps the Deflect
        assert_eq!(&f.prayers[..f.nprayers], &[P_DEFLECT_MAGIC, P_TURMOIL]);
        let f = cursing(&[P_TURMOIL, P_DEFLECT_MAGIC, P_SOUL_SPLIT]); // one overhead: Soul Split puts the Deflect off
        assert_eq!(&f.prayers[..f.nprayers], &[P_TURMOIL, P_SOUL_SPLIT]);
        let f = cursing(&[P_TURMOIL, P_LEECH_RANGED]);
        assert_eq!(&f.prayers[..f.nprayers], &[P_LEECH_RANGED]);
        // the standard book's prayers do not turn on while on the curses, nor the curses off them
        assert_eq!(cursing(&[P_PIETY, P_MELEE]).nprayers, 0);
        let mut f = cursing(&[]);
        f.build.curses = false;
        f.toggle(P_TURMOIL);
        assert_eq!(f.nprayers, 0);
    }

    /// A Deflect protects as its protection prayer (Prayer.get), and no other way round.
    #[test]
    fn a_deflect_is_its_protection_prayer() {
        let f = cursing(&[P_DEFLECT_MISSILES]);
        assert!(f.praying(P_MISSILES) && !f.praying(P_MELEE) && !f.praying(P_MAGIC));
        assert_eq!(f.overhead(), 1);
        assert!(!f.praying(P_SMITE));
    }

    /// Turmoil: 15% Attack and Defence and 23% Strength, plus 15% (Strength 10%) of the opponent's level, the opponent's
    /// level counted no higher than one's own; with no opponent the base alone.
    #[test]
    fn turmoil_boosts_by_the_opponents_levels() {
        let mut f = cursing(&[P_TURMOIL]);
        assert_eq!(f.curse_bonus()[ATT], 0.15);
        assert_eq!(f.curse_bonus()[STR], 0.23);
        f.victim = true;
        f.tlv = [99, 99, 99];
        let b = f.curse_bonus();
        assert_eq!((b[ATT], b[STR], b[DEF], b[RNG], b[MAG]), (0.15 + 0.15 * 99.0 / 99.0, 0.23 + 0.10 * 99.0 / 99.0, 0.15 + 0.15 * 99.0 / 99.0, 0.0, 0.0));
        f.tlv = [60, 120, 1];
        let b = f.curse_bonus();
        assert_eq!((b[ATT], b[STR], b[DEF]), (0.15 + 0.15 * 60.0 / 99.0, 0.23 + 0.10 * 99.0 / 99.0, 0.15 + 0.15 * 1.0 / 99.0));
        // the rolls: Attack 99 at 30% is 128; Strength at 33% is 131 (floor(99 + 0.33 * 99))
        f.tlv = [99, 99, 99];
        let r = f.rolls();
        assert_eq!(((99.0 + r.prayer(ATT) * 99.0) as i32, (99.0 + r.prayer(STR) * 99.0) as i32), (128, 131));
        // off the victim, the last side that cursed it
        f.victim = false;
        f.clv = [70, 70, 70];
        assert_eq!(f.curse_bonus()[ATT], 0.15 + 0.15 * 70.0 / 99.0);
    }

    /// Saps: 10% first, a percent more each time, up to 20%; Sap Warrior on Attack, Strength and Defence, the three saps'
    /// Defence drains adding up. Leeches: 10% drain to 25%, and the leecher's 5% boost to 10%; off goes the boost.
    #[test]
    fn saps_and_leeches_drain_to_their_caps() {
        let mut fight = Fight::new(1, 0, [-1, -1], Cfg::default());
        fight.p = vec![cursing(&[P_SAP_WARRIOR, P_SAP_RANGER]), cursing(&[])];
        fight.curse(0, 1, P_SAP_WARRIOR);
        assert_eq!((fight.p[1].drained(ATT), fight.p[1].drained(STR), fight.p[1].drained(DEF), fight.p[1].drained(RNG)), (10, 10, 10, 0));
        for _ in 0..30 {
            fight.curse(0, 1, P_SAP_WARRIOR);
        }
        assert_eq!(fight.p[1].drained(ATT), 20);
        fight.curse(0, 1, P_SAP_RANGER);
        assert_eq!((fight.p[1].drained(DEF), fight.p[1].drained(RNG)), (30, 10));
        assert_eq!(fight.p[1].curse_bonus()[DEF], -0.30);
        fight.p[0] = cursing(&[P_LEECH_STRENGTH]);
        fight.curse(0, 1, P_LEECH_STRENGTH);
        assert_eq!((fight.p[0].cboost[STR], fight.p[1].drained(STR)), (5, 20 + 10));
        for _ in 0..30 {
            fight.curse(0, 1, P_LEECH_STRENGTH);
        }
        assert_eq!((fight.p[0].cboost[STR], fight.p[1].drained(STR)), (10, 20 + 25));
        assert_eq!(fight.p[0].curse_bonus()[STR], 0.10);
        fight.p[0].toggle(P_LEECH_STRENGTH);
        assert_eq!(fight.p[0].cboost[STR], 0);
        // the special's leech takes ten (what is left, at most) and gives it, to 100
        fight.p[0] = cursing(&[P_LEECH_SPECIAL]);
        (fight.p[0].spec_energy, fight.p[1].spec_energy) = (95, 7);
        fight.curse(0, 1, P_LEECH_SPECIAL);
        assert_eq!((fight.p[0].spec_energy, fight.p[1].spec_energy), (100, 0));
    }

    /// A drain eases back a percent each 10 ticks once nothing renews it, and goes at 0.
    #[test]
    fn drains_ease_back() {
        let mut fight = Fight::new(1, 0, [-1, -1], Cfg::default());
        fight.p = vec![cursing(&[P_SAP_MAGE]), cursing(&[])];
        fight.tick = 100;
        fight.curse(0, 1, P_SAP_MAGE);
        for t in 101..110 {
            ease(&mut fight.p[1], t);
        }
        assert_eq!(fight.p[1].drained(MAG), 10);
        ease(&mut fight.p[1], 110);
        assert_eq!(fight.p[1].drained(MAG), 9);
        for t in 111..300 {
            ease(&mut fight.p[1], t);
        }
        assert_eq!((fight.p[1].drained(MAG), fight.p[1].cdrain.iter().all(|&d| d == 0)), (0, true));
    }

    /// Soul Split: a fifth of the hit healed (never past the most) and a fifth off the victim's prayer; nothing under 5.
    #[test]
    fn soul_split_heals_a_fifth() {
        let mut fight = Fight::new(1, 0, [-1, -1], Cfg::default());
        fight.p = vec![cursing(&[P_SOUL_SPLIT]), cursing(&[])];
        fight.p[0].hp = 50;
        fight.cursed(0, 1, 37);
        assert_eq!((fight.p[0].hp, fight.p[1].prayer_points), (57, 92.0));
        fight.cursed(0, 1, 4);
        assert_eq!((fight.p[0].hp, fight.p[1].prayer_points), (57, 92.0));
        fight.p[0].hp = 98;
        fight.cursed(0, 1, 30);
        assert_eq!((fight.p[0].hp, fight.p[1].prayer_points), (99, 86.0));
        assert_eq!(fight.p[1].cursed_by, 0);
    }

    /// A Deflect: a tenth of the unprotected hit back, a tick on, DEFLECT_PERCENT of the times; nothing for hits under 10.
    #[test]
    fn a_deflect_sends_a_tenth_back() {
        let mut fight = Fight::new(1, 0, [-1, -1], Cfg::default());
        fight.p = vec![cursing(&[P_DEFLECT_MELEE]), cursing(&[])];
        let (mut back, mut n) = (0, 0);
        for _ in 0..2000 {
            fight.deflect(0, 1, 0, 57);
            fight.deflect(0, 1, 1, 57); // missiles: not deflected
            fight.deflect(0, 1, 0, 9); // under 10: nothing
            while fight.q.len() > 0 {
                if let Pulse::Deflect(by, to, d) = fight.q.get(0) {
                    assert_eq!((by, to, d), (0, 1, 5));
                    back += 1;
                }
                fight.q.shift(1);
            }
            n += 1;
        }
        let share = back as f64 / n as f64;
        assert!((share - 0.4).abs() < 0.04, "{share}");
    }
}
