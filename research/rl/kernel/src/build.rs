//! The `build` entry, the last of every task's view (platform.rl.BuildView, its columns and words): the player's own build
//! in one block, laid out alike in every task, so one network reads any account the same way. Each task measures its
//! styles with its own fight's rolls and lays them here. And the `player_builds` entry of the games with more players in view
//! (platform.rl.PlayerBuilds): a short row for each slot of the task's own list of them.

/// BuildView.COLUMNS: the seven levels in a loadout text's order (data::ATT..MAG), each style's hit chance and max hit,
/// whether the player can freeze, whether it can heal another player.
pub const COLS: usize = 15;
/// Where the block's styles are, and whether the player can heal another.
pub const STYLES: std::ops::Range<usize> = 7..13;
pub const HEAL: usize = 14;

/// The block: `levels` the untouched levels (no potion, no drain); `styles` melee, ranged and magic, each the hit chance
/// (0-1) and the max hit in hitpoints of the gear the player would attack with in that style, against the one it attacks,
/// else the nearest in its view (a match: its focus), (0.0, 0) for a style it has no weapon or spell for or with no one
/// to read it against.
pub fn block(levels: &[i32; 7], styles: [(f64, i32); 3], freeze: bool, heal: bool) -> [f32; COLS] {
    let mut out = [0.0; COLS];
    for (k, &v) in levels.iter().enumerate() {
        out[k] = (v as f64 / 99.0) as f32;
    }
    for (k, (chance, max)) in styles.into_iter().enumerate() {
        (out[7 + 2 * k], out[8 + 2 * k]) = (chance as f32, (max as f64 / 99.0) as f32);
    }
    (out[13], out[14]) = (freeze as u8 as f32, heal as u8 as f32);
    out
}

/// PlayerBuilds' columns a slot: the styles (melee, ranged, magic) alone for a list of opponents (the Fight Pit's), and with a
/// teammate's seven levels behind them.
pub const SHOWN: usize = 3;
pub const MATE: usize = SHOWN + 7;

/// A teammate's columns: the styles it could attack in, its untouched levels / 99.
pub fn mate(styles: [bool; 3], levels: &[i32; 7]) -> [f32; MATE] {
    std::array::from_fn(|k| if k < SHOWN { styles[k] as u8 as f32 } else { (levels[k - SHOWN] as f64 / 99.0) as f32 })
}

/// What each task reads its styles with, the duels' own numbers (DuelMacro.ownSets: no stance, no set effect). A hit chance
/// from an attack roll and the target's defence roll as the fight's own swings meet it.
pub fn chance(a: f64, d: f64) -> f64 {
    if a > d { 1.0 - (d + 2.0) / (2.0 * (a + 1.0)) } else { a / (2.0 * (d + 1.0)) }
}
/// An attack roll (DuelMacro.attackRoll): the level now, the style's boost prayer on (`mult`, 0.23 for Piety's Strength),
/// the gear's attack bonus in the style.
pub fn attack_roll(level: i32, mult: f64, bonus: i32) -> f64 {
    ((level as f64 + mult * level as f64).floor() + 8.0) * (bonus + 64) as f64
}
/// A melee or ranged max hit (DuelMacro.maxHit): the level now, the boost prayer on, the gear's strength bonus. Magic's is
/// the spell's.
pub fn max_hit(level: i32, mult: f64, bonus: i32) -> i32 {
    (0.5 + ((level as f64 + mult * level as f64).floor() + 8.0) * (bonus + 64) as f64 / 640.0).floor() as i32
}

/// The `mates` entry of a boss's room (platform.rl.BuildView.MATE): each of up to three teammates, there is one, the styles it
/// can attack in now (melee, ranged, magic), its seven levels, whether it can freeze and whether it can heal another.
pub const MATES: usize = 3;
pub const MATE_COLS: usize = 13;
pub fn mate(styles: [bool; 3], levels: &[i32; 7]) -> [f32; MATE_COLS] {
    let mut out = [0.0; MATE_COLS];
    out[0] = 1.0;
    for k in 0..3 {
        out[1 + k] = styles[k] as u8 as f32;
    }
    for (k, &v) in levels.iter().enumerate() {
        out[4 + k] = (v as f64 / 99.0) as f32;
    }
    out
}

/// A boss's room's player as its styles are read (platform.rl.Boss.arms): what it wears and carries, its kit's two sets, its
/// levels now and as trained, its boost prayer, whether it can cast the kit's spell now.
pub struct Arms<'a> {
    pub equip: &'a [crate::duel::Slot; 14],
    pub has: &'a dyn Fn(i32) -> bool,
    pub main: &'a [i32],
    pub special: &'a [i32],
    pub now: &'a [i32; 7],
    pub fixed: &'a [i32; 7],
    pub boost: u8,
    pub casts: Option<bool>,
}

impl Arms<'_> {
    /// The set it would attack with in each style: the main set, else the special's; none for a style it has no weapon or spell
    /// for, or where a piece of the set is gone.
    pub fn sets(&self) -> [Option<&[i32]>; 3] {
        let data = crate::data::data();
        let shoots = |set: &[i32]| set.first().is_some_and(|&id| id > 0 && data.item(id).ammo_slot >= 0);
        let held = |set: &[i32]| set.iter().all(|&id| id == 0 || (self.has)(id));
        let (main, special) = (self.main, self.special);
        let mut out = [None; 3];
        match self.casts {
            Some(now) => out[2] = (now && held(main)).then_some(main),
            None => out[shoots(main) as usize] = held(main).then_some(main),
        }
        let k = shoots(special) as usize;
        if out[k].is_none() && held(special) {
            out[k] = Some(special);
        }
        out
    }

    /// Each style's hit chance and max hit against a monster's defence rolls by bonus type (stab, slash, crush, magic, ranged).
    pub fn styles(&self, foe: Option<[i32; 5]>) -> [(f64, i32); 3] {
        use crate::data::{data, ATT, DEF, MAG, PRAY, RNG, STR};
        let Some(foe) = foe else { return [(0.0, 0); 3] };
        let prayer = &data().prayers[self.boost as usize];
        let open = self.fixed[PRAY] >= prayer.level && self.fixed[DEF] >= prayer.def_req;
        let mult = |s: usize| if open { prayer.bonuses.iter().filter(|b| b.0 == s).map(|b| b.1).sum() } else { 0.0 };
        let sets = self.sets();
        std::array::from_fn(|k| {
            let Some(set) = sets[k] else { return (0.0, 0) };
            let (bonus, kind) = self.bonuses(set);
            let (skill, strength, kind) = match k { 0 => (ATT, STR, kind), 1 => (RNG, RNG, 4), _ => (MAG, MAG, 3) };
            let hit = chance(attack_roll(self.now[skill], mult(skill), bonus[kind]), foe[kind] as f64);
            let max = match k { 0 => max_hit(self.now[strength], mult(strength), bonus[11]), 1 => max_hit(self.now[strength], mult(strength), bonus[14]), _ => BLOOD_BARRAGE };
            (hit, max)
        })
    }

    /// The worn bonuses with `set` put on over what is worn, and its weapon's bonus type.
    fn bonuses(&self, set: &[i32]) -> ([i32; 15], usize) {
        let it = |id: i32| crate::data::data().item(id);
        let mut worn = self.equip.map(|s| if s.n > 0 { s.id } else { 0 });
        for &id in set.iter().filter(|&&id| id > 0) {
            let s = it(id).slot as usize;
            worn[s] = id;
            if s == 3 && it(id).two_handed {
                worn[5] = 0;
            }
            if s == 5 && worn[3] > 0 && it(worn[3]).two_handed {
                worn[3] = 0;
            }
        }
        let mut out = [0; 15];
        for &id in worn.iter().filter(|&&id| id > 0) {
            for (k, b) in out.iter_mut().enumerate() {
                *b += it(id).bonus[k] + crate::formulas::dragonfire(id, k);
            }
        }
        (out, if worn[3] > 0 { it(worn[3]).bonus0 as usize } else { 2 })
    }
}
/// The kit spell's base (Blood Barrage's getMaximumImpact).
const BLOOD_BARRAGE: i32 = 29;
