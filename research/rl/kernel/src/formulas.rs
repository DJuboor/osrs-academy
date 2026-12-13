//! The engine's rolls for a player against a player: accuracy, defence, max hit and hit chance of each style
//! (MeleeSwingHandler, RangeSwingHandler, MagicSwingHandler, CombatSwingHandler.isAccurateImpact), in its own order of
//! double arithmetic so the numbers are the engine's to the bit. Dharok's set is here (a scripted bot's) and Void's
//! ranged (the void kit's); familiars, slayer gear and skillcape perks, which no duel kit has, are left at their
//! neutral values.

use crate::data::{data, ATT, DEF, MAG, RNG, STR};

pub const ACCURATE: i32 = 0;
pub const AGGRESSIVE: i32 = 1;
pub const CONTROLLED: i32 = 2;
pub const DEFENSIVE: i32 = 3;
pub const RANGE_ACCURATE: i32 = 4;
pub const LONG_RANGE: i32 = 6;

/// What the rolls read of a fighter.
#[derive(Clone, Copy, Debug, Default)]
pub struct Rolls<'a> {
    /// levels as boosted or drained now, and as trained, by data::ATT..MAG
    pub dynamic: [i32; 7],
    pub fixed: [i32; 7],
    /// worn bonuses: 0-4 attack (stab, slash, crush, magic, ranged), 5-9 defence, 10 summoning, 11 strength, 12 prayer, 13 magic damage, 14 ranged strength
    pub bonus: [i32; 15],
    /// the attack style in use and its bonus type
    pub style: i32,
    pub bonus_type: i32,
    /// prayers on, in the order they went on (the book sums their bonuses in it)
    pub prayers: &'a [u8],
    /// the hitpoints a swing in Dharok's set is short of its most (a hundredth of its strength each), else 0
    pub dharok: i32,
    /// the void ranger set worn (RangeSwingHandler.getSetMultiplier: a fifth more ranged level, accuracy and strength)
    pub void_range: bool,
    /// the Ancient Curses' share of each skill's bonus (AncientCurses.skillBonus: Turmoil, its leeches' boosts, the drains
    /// on it), by data::ATT..MAG; zeros off the curses
    pub curse: [f64; 7],
}

impl Rolls<'_> {
    /// Prayer.getSkillBonus: the prayers' bonuses, then the curses' share.
    pub fn prayer(&self, skill: usize) -> f64 {
        let mut b = 0.0;
        for &p in self.prayers {
            for &(s, v) in &data().prayers[p as usize].bonuses {
                if s == skill {
                    b += v;
                }
            }
        }
        b + self.curse[skill]
    }
    fn boosted(&self, skill: usize) -> f64 {
        let l = self.dynamic[skill] as f64;
        (l + self.prayer(skill) * l).floor()
    }

    pub fn melee_accuracy(&self) -> i32 {
        let mut e = self.boosted(ATT);
        e += match self.style { ACCURATE => 3.0, CONTROLLED => 1.0, _ => 0.0 };
        e += 8.0;
        (e.floor() * (self.bonus[self.bonus_type as usize] + 64) as f64) as i32
    }
    pub fn melee_max(&self, modifier: f64) -> i32 {
        let mut e = self.boosted(STR);
        e += match self.style { AGGRESSIVE => 3.0, CONTROLLED => 1.0, _ => 0.0 };
        e += 8.0;
        e *= 1.0 + self.dharok as f64 * 0.01;
        e = e.floor() * (self.bonus[11] + 64) as f64;
        ((0.5 + e / 640.0).floor() * modifier) as i32
    }
    fn defence_level(&self) -> f64 {
        self.boosted(DEF) + match self.style { DEFENSIVE | LONG_RANGE => 3.0, CONTROLLED => 1.0, _ => 0.0 }
    }
    /// calculateDefence against a melee or ranged attack of bonus type `kind`.
    pub fn defence(&self, kind: i32) -> i32 {
        self.defence_by(kind, 1.0)
    }
    /// MeleeSwingHandler.calculateDefence with a titan familiar's `fam` on the effective level (familiarDefenceBonus: a
    /// steel titan's 1.15; RangeSwingHandler has none, MagicSwingHandler's is the wolpertinger's alone).
    pub fn defence_by(&self, kind: i32, fam: f64) -> i32 {
        (((self.defence_level() + 8.0) * fam) as i32) * (self.bonus[kind as usize + 5] + 64)
    }
    pub fn ranged_accuracy(&self) -> i32 {
        let mut e = self.boosted(RNG);
        if self.style == RANGE_ACCURATE {
            e += 3.0;
        }
        e += 8.0;
        if self.void_range {
            e *= 1.2;
        }
        (e.floor() * (self.bonus[self.bonus_type as usize] + 64) as f64) as i32
    }
    /// calculateHit; `pierce`: a diamond bolt's shot, which a drained Ranged level does not weaken.
    pub fn ranged_max(&self, modifier: f64, pierce: bool) -> i32 {
        let mut l = self.dynamic[RNG] as f64;
        if pierce && (self.fixed[RNG] as f64) > l {
            l = self.fixed[RNG] as f64;
        }
        let mut e = (l + self.prayer(RNG) * l).floor();
        if self.style == RANGE_ACCURATE {
            e += 3.0;
        }
        e += 8.0;
        if self.void_range {
            e *= 1.2;
        }
        e = e.floor() * (self.bonus[14] + 64) as f64;
        ((0.5 + e / 640.0).floor() * modifier) as i32
    }
    pub fn magic_accuracy(&self) -> i32 {
        let e = self.boosted(MAG) + 8.0;
        (e.floor() * (self.bonus[3] + 64) as f64) as i32
    }
    pub fn magic_defence(&self) -> i32 {
        let e = self.defence_level() * 0.3 + self.boosted(MAG) * 0.7 + 8.0;
        (e as i32) * (self.bonus[8] + 64)
    }
}

/// A monster's rolls (the swing handlers' NPC branches): its level and 9, by its bonus and 64.
impl crate::data::Npc {
    /// calculateAccuracy by the style's handler: melee and ranged by its attack style's bonus, magic by its magic attack bonus.
    pub fn accuracy(&self, style: i32) -> i32 {
        match style {
            2 => (self.levels[MAG] + 9) * (self.bonus[3] + 64),
            1 => (self.levels[RNG] + 9) * (self.bonus[self.bonus_type as usize] + 64),
            _ => (self.levels[ATT] + 9) * (self.bonus[self.bonus_type as usize] + 64),
        }
    }
    /// calculateDefence against a player's swing of `style` in attack bonus `kind`.
    pub fn defence(&self, style: i32, kind: i32) -> i32 {
        if style == 2 { (self.levels[MAG] + 9) * (self.bonus[8] + 64) } else { (self.levels[DEF] + 9) * (self.bonus[kind as usize + 5] + 64) }
    }
    /// calculateHit by the level formula (a Fight Cave monster's comes from its own table: max_hit): melee, ranged.
    pub fn max(&self, style: i32) -> i32 {
        let (level, bonus) = if style == 1 { (self.levels[RNG], self.bonus[14]) } else { (self.levels[STR], self.bonus[11]) };
        (0.5 + ((level + 9) * (bonus + 64)) as f64 / 640.0).floor() as i32
    }
}

/// A combat spell's max hit from its base damage (ice barrage 30, blood barrage 29, ice blitz 26).
pub fn magic_max(base: i32) -> i32 {
    base + 1
}

/// isAccurateImpact's chance from the two rolls.
pub fn chance(accuracy: i32, defence: i32, accuracy_mod: f64) -> f64 {
    let a = accuracy as f64 * accuracy_mod * 1.0;
    let d = defence as f64 * 1.0;
    if a > d {
        1.0 - (d + 2.0) / (2.0 * (a + 1.0))
    } else {
        a / (2.0 * (d + 1.0))
    }
}

// ---- the tier-90 pieces (content.item.tier90: the Kalphite King's and the Six's rewards) and the Elysian spirit shield ----

/// The drygore rapier, longsword and mace, and their off-hands.
pub const DRYGORES: [i32; 3] = [16300, 16301, 16302];
pub const OFF_HANDS: [i32; 3] = [16303, 16304, 16305];
/// The malevolent, merciless and vengeful kiteshields, and the malevolent helm, cuirass and greaves.
pub const KITESHIELDS: [i32; 3] = [16306, 16307, 16308];
pub const MALEVOLENT: [i32; 3] = [16309, 16310, 16311];
pub const ELYSIAN: i32 = 13742;
/// Tier90.WEAR_ODDS: a use costs a charge one time in this many.
const WEAR_ODDS: i32 = 15;

/// DualWield.swingHandler: a drygore in hand with an off-hand drygore swings both (ids of the worn weapon and shield, 0 none).
pub fn dual(weapon: i32, shield: i32) -> bool {
    DRYGORES.contains(&weapon) && OFF_HANDS.contains(&shield)
}

/// DualWield.swing: each hand's own accuracy roll (on `m`, chance `p`) and damage roll (on `r`), the main hand's to two
/// thirds of `max` and the off-hand's to the third left (est, second).
pub fn dual_rolls(m: &mut crate::rng::JavaRandom, r: &mut crate::rng::JavaRandom, p: f64, max: i32) -> (i32, i32) {
    let main = if m.next_double() < p { r.random(max - max / 3 + 1) } else { 0 };
    let off = if m.next_double() < p { r.random(max / 3 + 1) } else { 0 };
    (main, off)
}

/// DualWield.swing's end: capAtSwing at the target's hitpoints, then an off-hand at 0 shows no hitsplat (-1).
pub fn dual_cap(est: i32, second: i32, hp: i32) -> (i32, i32) {
    let est = est.min(hp);
    let second = if est + second > hp { hp - est } else { second };
    (est, if second == 0 { -1 } else { second })
}

/// Tier90.wearWeapons on a swing (EquipmentDegrader.checkWeaponDegrades in adjustBattleState): a RandomFunction.roll for
/// a drygore in hand, then one for an off-hand drygore. The charges are not kept: a piece's 1,000 last about 15,000 uses,
/// past any episode.
pub fn wear_weapons(r: &mut crate::rng::JavaRandom, weapon: i32, shield: i32) {
    if DRYGORES.contains(&weapon) {
        r.random(WEAR_ODDS);
    }
    if OFF_HANDS.contains(&shield) {
        r.random(WEAR_ODDS);
    }
}

/// Tier90.wearArmour on a hit taken (Player.onImpact's checkArmourDegrades): a roll for a tier-90 kiteshield, then one
/// for each malevolent piece on the head, body and legs (worn ids by equipment slot, 0 none).
pub fn wear_armour(r: &mut crate::rng::JavaRandom, worn: [i32; 14]) {
    if KITESHIELDS.contains(&worn[5]) {
        r.random(WEAR_ODDS);
    }
    for s in [0, 4, 7] {
        if MALEVOLENT.contains(&worn[s]) {
            r.random(WEAR_ODDS);
        }
    }
}

/// CombatSwingHandler.getFormattedHit's Elysian spirit shield on a hit at its wearer (called for a hit over 0 as rolled,
/// after the protection prayer made it `hit`): a quarter off seven hits in ten.
pub fn elysian(r: &mut crate::rng::JavaRandom, shield: i32, hit: i32) -> i32 {
    if shield == ELYSIAN && r.random(100) < 70 { (hit - (hit as f64 * 0.25) as i32).max(0) } else { hit }
}
