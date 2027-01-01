//! The engine's rolls for a player against a player: accuracy, defence, max hit and hit chance of each style
//! (MeleeSwingHandler, RangeSwingHandler, MagicSwingHandler, CombatSwingHandler.isAccurateImpact), in its own order of
//! double arithmetic so the numbers are the engine's to the bit. Dharok's set is here (a scripted bot's, a loadout's) and Void's
//! ranged (the void kit's); familiars, slayer gear and skillcape perks, which no duel kit has, are left at their
//! neutral values.

use crate::data::{data, ATT, DEF, HP, MAG, PRAY, RNG, STR};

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
    /// the hitpoints a swing in Dharok's set is short of its most (a hundredth of its strength each at 100 Hitpoints, less below), else 0
    pub dharok: i32,
    /// the void ranger set worn (RangeSwingHandler.getSetMultiplier: a tenth more ranged level, accuracy and strength)
    pub void_range: bool,
    /// the Ancient Curses' share of each skill's bonus (AncientCurses.skillBonus: Turmoil, its leeches' boosts, the drains
    /// on it), by data::ATT..MAG; zeros off the curses
    pub curse: [f64; 7],
}

/// MeleeSwingHandler's Dharok's set: the strength of one `lost` hitpoints short of its `max`.
pub fn dharok(lost: i32, max: i32) -> f64 {
    1.0 + lost as f64 / 100.0 * (max as f64 / 100.0)
}

/// Warstrike on a monster (WarstrikeSpecialHandler): the hit as rolled off its Defence, then Strength, prayer points,
/// Attack, Magic and Ranged, each taking what the one before could not.
pub fn warstrike(lv: &mut [i32; 7], hit: i32) {
    let mut left = hit;
    for s in [DEF, STR, PRAY, ATT, MAG, RNG] {
        let took = left.min(lv[s]).max(0);
        lv[s] -= took;
        left -= took;
    }
}

/// BoltEffect.ranged: `share` of the shooter's Ranged level `level` as it stands, rounded down.
pub fn ranged_share(level: i32, share: f64, power: f64) -> i32 {
    (level as f64 * share * power + 1e-9) as i32
}
/// BoltEffect's pearl on monster `id`: a twentieth of the Ranged level, a fifteenth on a fiery one.
pub fn pearl_share(id: i32) -> f64 {
    if data().npc(id).fiery { 1.0 / 15.0 } else { 1.0 / 20.0 }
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
        e *= dharok(self.dharok, self.fixed[HP]);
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
            e *= 1.1;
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
            e *= 1.1;
        }
        e = e.floor() * (self.bonus[14] + 64) as f64;
        ((0.5 + e / 640.0).floor() * modifier) as i32
    }
    /// RangeSwingHandler.specialArrowHit (Snapshot, Powershot, Soulshot, Chain-hit): the level as it stands and 10 by the
    /// shot's own ranged strength, nothing else.
    pub fn special_arrow_max(&self, strength: i32) -> i32 {
        (0.5 + ((self.dynamic[RNG] + 10) * (strength + 64)) as f64 / 640.0).floor() as i32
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

/// EquipmentContainer's listener: a dragonfire shield's full charge on worn bonus `k` (a twentieth of its 1,000 charges on
/// its stab, slash, crush, ranged and summoning defences), 0 for any other item.
pub fn dragonfire(id: i32, k: usize) -> i32 {
    if id == 11283 && matches!(k, 5 | 6 | 7 | 9 | 10) { 50 } else { 0 }
}

/// CombatSwingHandler.getFormattedHit's Elysian spirit shield on a hit at its wearer (called for a hit over 0 as rolled,
/// after the protection prayer made it `hit`): a quarter off seven hits in ten.
pub fn elysian(r: &mut crate::rng::JavaRandom, shield: i32, hit: i32) -> i32 {
    if shield == ELYSIAN && r.random(100) < 70 { (hit - (hit as f64 * 0.25) as i32).max(0) } else { hit }
}

// ---- the specials a boss's rooms play (content.item's handlers) ----

/// The dragon longsword and the dragon mace beside pvm.rs's special weapons.
pub const LONGSWORD: i32 = 1305;
pub const MACE: i32 = 1434;

/// The defence bonus a boss special's swing is rolled against whatever the style in use (MeleeSwingHandler.defenceStyle):
/// the dragon mace's crush, every other's slash.
pub fn special_against(w: i32) -> i32 {
    if w == MACE { 2 } else { 1 }
}

/// A melee special's swing at a monster as its handler rolls it: `n` hits (`ests`) in `states` battle states, whether its
/// one roll landed (Healing Blade heals on a landed hit of 0 too).
/// - Healing Blade (SGS), Ice Cleave (ZGS): accuracy 2.0, calculateHit(1.1).
/// - Judgement (AGS): accuracy 2.0, calculateHit(1.1) * 1.25.
/// - Slice and Dice (dragon claws): four hits from the first of four rolls (accuracy 1.0) that lands, each a battle
///   state of its own.
/// - Puncture (dragon dagger): two stabs, accuracy 1.15, calculateHit(1.15), one battle state.
/// - Cleave (dragon longsword): calculateHit(1.25). Shatter (dragon mace): accuracy 1.25, calculateHit(1.5).
pub fn special(w: i32, rolls: &Rolls, def: i32, m: &mut crate::rng::JavaRandom, r: &mut crate::rng::JavaRandom) -> (usize, u8, [i32; 4], bool) {
    use crate::pvm::{AGS, CLAWS, DDS};
    let acc = rolls.melee_accuracy();
    let mut ests = [0i32; 4];
    match w {
        CLAWS => {
            let top = rolls.melee_max(1.0);
            let mut roll = |hi: i32, lo: i32| if m.next_double() < chance(acc, def, 1.0) { r.random2(lo, hi + 1) } else { 0 };
            let h = roll(top - 1, top / 2);
            ests = if h > 0 {
                [h, h / 2, h / 2 / 2, h / 2 / 2 + 1]
            } else {
                let h = roll(top * 7 / 8, top * 3 / 8);
                if h > 0 {
                    [0, h, h / 2, h / 2 + 1]
                } else {
                    let h = roll(top * 3 / 4, top / 4);
                    if h > 0 {
                        [0, 0, h, h + 1]
                    } else {
                        let h = roll(top * 5 / 4, top / 4);
                        if h > 0 { [0, 0, 0, h] } else { let h = r.random(2); [0, 0, h, h] }
                    }
                }
            };
            (4, 4, ests, true)
        }
        DDS => {
            let top = rolls.melee_max(1.15);
            for e in ests.iter_mut().take(2) {
                *e = if m.next_double() < chance(acc, def, 1.15) { r.random(top + 1) } else { 0 };
            }
            (2, 1, ests, true)
        }
        _ => {
            let (accuracy, top) = match w {
                AGS => (2.0, (rolls.melee_max(1.1) as f64 * 1.25) as i32),
                LONGSWORD => (1.0, rolls.melee_max(1.25)),
                MACE => (1.25, rolls.melee_max(1.5)),
                _ => (2.0, rolls.melee_max(1.1)),
            };
            let landed = m.next_double() < chance(acc, def, accuracy);
            if landed {
                ests[0] = r.random(top + 1);
            }
            (1, 1, ests, landed)
        }
    }
}
/// Healing Blade's gift for a hit of `hit` that landed: hitpoints (half of it, at least 10) and prayer points (a quarter,
/// at least 5) to the player, neither past its level.
pub fn healing_blade(hit: i32, hp: &mut i32, max_hp: i32, prayer: &mut f64, max_prayer: i32) {
    *hp = (*hp + (hit / 2).max(10)).min(max_hp).max(*hp);
    *prayer = (*prayer + (hit as f64 * 0.25).max(5.0)).min(max_prayer as f64);
}

/// RangeSwingHandler.swing at a monster with `hp` left: one shot from a bow or crossbow (a diamond bolt's pierce rolled
/// first, `dial` the world's bolt_effects), or a dark bow's two arrows (`double`; `special` Descent of Darkness:
/// dragon arrows at 1.5 and at least 8 each, others at 1.3 and 5), each capped at what is left: its
/// hits, the second -1 for one arrow.
#[allow(clippy::too_many_arguments)]
pub fn shot(rolls: &Rolls, double: bool, quiver: i32, special: bool, hp: i32, def: i32, dial: f64, m: &mut crate::rng::JavaRandom, r: &mut crate::rng::JavaRandom) -> (i32, i32) {
    let acc = rolls.ranged_accuracy();
    let (mut est, mut second) = (0, -1);
    if special {
        let (modifier, least) = if quiver == crate::pvm::ARROWS { (1.5, 8) } else { (1.3, 5) };
        let max = rolls.ranged_max(modifier, false);
        let mut arrow = || least + if m.next_double() < chance(acc, def, 1.0) { r.random(max - least + 1) } else { 0 };
        est = arrow().min(hp);
        if double {
            second = arrow().min(hp);
        }
        return (est, second);
    }
    let pierce = quiver == crate::pvm::BOLTS && r.next_double() < 1.0 - (1.0 - 10.0 / 100.0f64).powf(dial);
    if pierce || m.next_double() < chance(acc, def, 1.0) {
        let max = if pierce { (rolls.ranged_max(1.0, true) as f64 * 1.15) as i32 } else { rolls.ranged_max(1.0, false) };
        est = r.random(max + 1);
    }
    if double {
        second = if m.next_double() < chance(acc, def, 1.0) { r.random(rolls.ranged_max(1.0, false) + 1) } else { 0 };
    }
    est = est.min(hp);
    if second >= 0 && est + second > hp {
        second -= est + second - hp;
    }
    (est, second)
}

/// RangeSwingHandler.useAmmo: `amount` of the quiver `q` as the swing found it, gone from the ammunition worn; Ava's device
/// keeps four in five, a third of the rest drop (a draw where the floor takes them: `open`). `ranged` the level now. Whether
/// the quiver ran out (the worn bonuses change).
pub fn use_ammo(equip: &mut [crate::duel::Slot; 14], ranged: i32, amount: i32, open: bool, q: crate::duel::Slot, r: &mut crate::rng::JavaRandom) -> bool {
    let mut rate = 1.0;
    if equip[1].n > 0 && matches!(equip[1].id, 10498 | 10499) {
        if r.random(100) < 80 {
            return false;
        }
        rate = 0.33;
    }
    let left = q.n - amount;
    equip[13] = if left > 0 { crate::duel::Slot { id: q.id, n: left } } else { crate::duel::Slot::default() };
    if open && data().item(equip[3].id).drop_ammo {
        let rate = (5.0 * (1.0 + ranged as f64 * 0.01) * rate) as i32;
        if rate >= 1 {
            r.next_int(rate);
        }
    }
    left <= 0
}

/// The enchanted bolt a shot's hit carries to its landing (BoltEffect's ordinal + 1; 0 none): a diamond bolt's effect is
/// its swing's, an arrow has none.
pub fn bolt_of(ammo: i32) -> u8 {
    match data().item(ammo).bolt {
        b if b >= 0 && b as i32 != 7 => b as u8 + 1,
        _ => 0,
    }
}

/// RangeSwingHandler.impact: the enchanted bolt `bolt` ([bolt_of]) of a hit of `est` as it lands on a monster with
/// `target` hitpoints, the roll its chance against a monster as if made `dial` times: the hit it becomes, with what it
/// does to the player (`hp`, its most `max_hp`): an opal's tenth of the player's Ranged level (`ranged`) more, a pearl's
/// `pearl` of it ([pearl_share]), a ruby's fifth
/// of the target's hitpoints, at most 100, for a tenth of the player's, a dragonstone's fifth of the Ranged level more, an onyx's fifth more and a
/// quarter of it healed; a jade's, a topaz's and a sapphire's do nothing to a monster.
#[allow(clippy::too_many_arguments)]
pub fn bolt(bolt: u8, est: i32, target: i32, ranged: i32, pearl: f64, hp: &mut i32, max_hp: i32, dial: f64, r: &mut crate::rng::JavaRandom) -> i32 {
    const CHANCE: [f64; 10] = [5.0, 6.0, 6.0, 0.0, 0.0, 55.0, 6.0, 10.0, 6.0, 11.0];
    if bolt == 0 {
        return est;
    }
    let k = bolt as usize - 1;
    let blood = (*hp as f64 * 0.10) as i32;
    if k == 6 && (blood < 1 || *hp - blood < 1) {
        return est;
    }
    if !(r.next_double() < 1.0 - (1.0 - CHANCE[k] / 100.0).powf(dial)) {
        return est;
    }
    match k {
        0 => est + ranged_share(ranged, 1.0 / 10.0, 1.0),
        2 => est + ranged_share(ranged, pearl, 1.0),
        6 => {
            *hp -= blood;
            ((target as f64 * 0.20) as i32).min(100)
        }
        8 => est + ranged_share(ranged, 1.0 / 5.0, 1.0),
        9 => {
            let e = est + (est as f64 * 0.20) as i32;
            *hp = (*hp + (e as f64 * 0.25) as i32).min(max_hp).max(*hp);
            e
        }
        _ => est,
    }
}

/// The Barrows set worn whole, its four pieces at any stage (ArmourSet's ordinal: 0 Ahrim, 1 Dharok, 2 Guthan, 3 Karil, 4
/// Torag, 5 Verac; -1 none).
pub fn barrows(equip: &[crate::duel::Slot; 14]) -> i32 {
    let set = |s: usize| if equip[s].n > 0 { data().item(equip[s].id).set } else { -1 };
    let w = set(3);
    if w >= 0 && [0, 4, 7].iter().all(|&s| set(s) == w) { w } else { -1 }
}
/// CombatPulse.swing's end: the worn set's effect for a melee or ranged swing that went out with `est`: Guthan's heals a
/// quarter of its swings' hits, Karil's and Torag's drain what no monster has, a draw a hit each.
pub fn set_effect(set: i32, ranged: bool, est: i32, hp: &mut i32, max_hp: i32, r: &mut crate::rng::JavaRandom) {
    match set {
        2 if !ranged => {
            if r.random(100) < 25 {
                *hp = (*hp + est).min(max_hp).max(*hp);
            }
        }
        3 if ranged && est > 0 => {
            r.random(100);
        }
        4 if !ranged && est > 0 => {
            r.random(100);
        }
        _ => {}
    }
}
