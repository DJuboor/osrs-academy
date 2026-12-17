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
