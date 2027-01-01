//! The duel (platform.rl.Duel, DuelMacro, Env) as a batch of fights: duel_macro_mixed's four builds in the macro space,
//! each fight a fixed-size record stepped a tick a call. `engine` is the game's tick as a duel pair lives it,
//! `space` the macro heads, masks and observation rows. A pair's second side may be the world's own to play
//! (env_reset's `scripted`: crate::scripted, with the bows, spells, Barrows sets and specials its kits bring into `engine`).

pub mod bounty;
pub mod wild;
mod engine;
pub mod fog;
pub mod pit;
pub mod castlewars;
pub mod clanwars;
pub mod stealingcreation;
pub mod sight;
pub mod gear;
mod space;
pub mod curses;
pub mod tape;

pub use crate::scripted::Bot;

use crate::data::*;
use crate::rng::{mix, JavaRandom, Tlr};
use std::sync::{Arc, Condvar, Mutex};

/// R30 (d) appended attack 4 (tank) and 5 (the ranged set's special) and melee 6 (the granite maul's twice in one tick);
/// R31 the venge head; the arms melee 7-13 (MORE_SPECS) and mage 3-15 (CASTS), then melee 14-17 (each gear set's own
/// weapon's special) and 18-29 (each item's, swapped into the melee set).
pub const HEADS: [usize; 10] = [6, 30, 16, 7, 2, 2, 5, 7, 5, 2];
/// Swings on their way to one side at most (Duel.INCOMING has no cap): 20 attackers a war's side, two each.
pub const INCOMING: usize = 40;
pub const H_ATTACK: usize = 0;
pub const H_MELEE: usize = 1;
pub const H_MAGE: usize = 2;
pub const H_POTION: usize = 3;
pub const H_FOOD: usize = 4;
pub const H_KARAMBWAN: usize = 5;
pub const H_MOVE: usize = 6;
pub const H_FARCAST: usize = 7;
pub const H_PRAYER: usize = 8;
/// R31's venge head (DuelMacro.HEADS' last): shut unless env_reset's `venge` opens it (Cfg.venge).
pub const H_VENGE: usize = 9;
pub const MASKS: usize = 82;
/// The mask bits before the arms (melee's first 7 options, mage's first 3): a file recorded without `arms` holds
/// its masks as these (narrow_masks), then legacy_masks' filter.
pub const NARROW_MASKS: usize = 46;
/// The narrow mask bits before the venge head (a file recorded without it holds these, then legacy_masks' filter).
pub const OLD_MASKS: usize = 44;
/// A step's masks as a run recorded without the arms holds them: melee's first 7 options, mage's first 3.
pub fn narrow_masks(m: &[i8]) -> Vec<i8> {
    let mut out = Vec::with_capacity(NARROW_MASKS);
    for h in 0..HEADS.len() {
        let n = match h { H_MELEE => 7, H_MAGE => 3, _ => HEADS[h] };
        out.extend_from_slice(&m[HEAD_AT[h]..HEAD_AT[h] + n]);
    }
    out
}
/// The mask bits a run recorded before R30 (d) had (attack's first 4, melee's first 6, every other head's): a golden
/// file recorded without `tank` or `stack` holds its masks as these (the venge head's are OLD_MASKS on: held apart).
pub fn legacy_masks(m: &[i8]) -> impl Iterator<Item = i8> + '_ {
    m[..OLD_MASKS].iter().enumerate().filter(|&(k, _)| !(4..6).contains(&k) && k != 12).map(|(_, &v)| v)
}
/// Where each head's bits start in a step's masks.
pub const HEAD_AT: [usize; 10] = [0, 6, 36, 52, 59, 61, 63, 68, 75, 80];
/// A row's floats: self 316, opponent 61, events 7, fight 60, kit 23, venge 6 (R31), clicks 2 (R33), gear 10, build 15,
/// then the privileged block's 21.
pub const ROW: usize = 521;
/// Where the venge entry starts in a row (DuelMacro.VENGE), and its width: a minigame's row over the duel's leaves it out.
pub const VENGE_AT: usize = 467;
pub const VENGE_COLS: usize = 6;
/// R33: the clicks entry (DuelMacro.CLICKS: 1 / the budget, the clicks carried / 8), after venge; a minigame's row leaves it out too.
pub const CLICKS_AT: usize = VENGE_AT + VENGE_COLS;
pub const CLICKS_COLS: usize = 2;
/// The gear entry (DuelMacro.GEAR: what a loadout no kit names carries and faces, gear::draw's), after clicks; a
/// minigame's row leaves it out too.
pub const GEAR_AT: usize = CLICKS_AT + CLICKS_COLS;
pub const GEAR_COLS: usize = 10;
/// The build entry (platform.rl.BuildView, crate::build), the last before the privileged block, in a minigame's row too.
pub const BUILD_AT: usize = GEAR_AT + GEAR_COLS;
/// Where the privileged block starts in a row.
pub const PRIV_AT: usize = BUILD_AT + crate::build::COLS;
/// What a minigame's row takes from the duel's behind its own entries: the build entry and the privileged block.
pub const TAIL: usize = ROW - BUILD_AT;
/// A step's info floats: dealt, taken, success, died, left, food_left, protected, hit_off, frozen_me, frozen_opp, no_prayer, steps, reset,
/// then a scripted side's draw: its role (-1: a side its acts play), competence and gear tier, then R31's step of
/// Vengeance (the kernel's own, for its lessons' measures): casts, casts its own special hid, the opponent's specials at
/// it, those while its Vengeance was on.
pub const INFO: usize = 20;
pub const RING: i32 = 12;
pub const BUDGET: i32 = 1000;
pub const MARGIN: f64 = 0.3;

// prayers by the book's order (PrayerType's ordinals)
pub const P_SUPERHUMAN_STRENGTH: u8 = 6;
pub const P_IMPROVED_REFLEXES: u8 = 7;
pub const P_ULTIMATE_STRENGTH: u8 = 14;
pub const P_INCREDIBLE_REFLEXES: u8 = 15;
pub const P_MAGIC: u8 = 17;
pub const P_MISSILES: u8 = 18;
pub const P_MELEE: u8 = 19;
pub const P_EAGLE_EYE: u8 = 20;
pub const P_MYSTIC_MIGHT: u8 = 21;
pub const P_SMITE: u8 = 24;
pub const P_PIETY: u8 = 26;
/// Duel.PROTECT: melee, missiles, magic.
pub const PROTECT: [u8; 3] = [P_MELEE, P_MISSILES, P_MAGIC];
// the Ancient Curses, after every standard prayer (PrayerType's ordinals; duel::curses)
pub const P_SAP_WARRIOR: u8 = 30;
pub const P_SAP_RANGER: u8 = 31;
pub const P_SAP_MAGE: u8 = 32;
pub const P_SAP_SPIRIT: u8 = 33;
pub const P_DEFLECT_MAGIC: u8 = 36;
pub const P_DEFLECT_MISSILES: u8 = 37;
pub const P_DEFLECT_MELEE: u8 = 38;
pub const P_LEECH_ATTACK: u8 = 39;
pub const P_LEECH_RANGED: u8 = 40;
pub const P_LEECH_MAGIC: u8 = 41;
pub const P_LEECH_DEFENCE: u8 = 42;
pub const P_LEECH_STRENGTH: u8 = 43;
pub const P_LEECH_ENERGY: u8 = 44;
pub const P_LEECH_SPECIAL: u8 = 45;
pub const P_SOUL_SPLIT: u8 = 47;
pub const P_TURMOIL: u8 = 48;
/// The first curse's ordinal (Protect Item's).
pub const P_CURSES: u8 = 29;
/// The Deflects by the style they protect from, as PROTECT.
pub const DEFLECT: [u8; 3] = [P_DEFLECT_MELEE, P_DEFLECT_MISSILES, P_DEFLECT_MAGIC];

pub const WHIP: i32 = 4151;
pub const DDS: i32 = 5698;
pub const AGS: i32 = 11694;
pub const CLAWS: i32 = 14484;
pub const MAUL: i32 = 4153;
pub const DSCIM: i32 = 4587;
pub const STAFF: i32 = 4675;
pub const RCB: i32 = 9185;
pub const BOLTS: i32 = 9243;
pub const SHARK: i32 = 385;
pub const KARAMBWAN: i32 = 3144;
pub const VIAL: i32 = 229;
/// R31: the ring of recoil, and Vengeance's runes on the Lunar kits (Duel.VENGE_RUNES: 20 casts) and a cast's
/// (VengeanceSpell: 4 astral, 2 death, 10 earth)
pub const RECOIL: i32 = 2550;
pub const LUNAR_RUNES: [(i32, i32); 3] = [(9075, 80), (560, 40), (557, 200)];
pub const VENGE_COST: [(i32, i32); 3] = [(9075, 4), (560, 2), (557, 10)];
/// The ticks from one Vengeance cast to the next (VengeanceSpell's vengeance_delay).
pub const VENGE_DELAY: i32 = 50;
/// DuelMacro.SPECS: the melee head's specials from option 2 on.
pub const SPECS: [i32; 4] = [AGS, CLAWS, MAUL, DDS];
pub const DARK_BOW: i32 = 11235;
pub const MSB: i32 = 861;
/// The arms (DuelMacro.MORE_SPECS): the melee head's specials from option 7 on: the dragon longsword, the Bandos and
/// Saradomin godswords, the plain dragon dagger, the dragon mace, the dragon scimitar, the whip.
pub const MORE_SPECS: [i32; 7] = [1305, 11696, 11698, 1215, 1434, DSCIM, WHIP];
pub const M_MORE: usize = 7;
/// The arms' every special (DuelMacro.SETS, ITEMS): melee 14-17 the special of gear set k's own weapon, the set put on
/// as it stands; 18-29 item k's, swapped into the melee set as the fixed specials' weapons are.
pub const M_SETS: usize = 14;
pub const M_ITEMS: usize = 18;
/// The weapon melee option `k` (2-13) puts on: SPECS', the maul's twice (6), MORE_SPECS'.
pub fn spec_weapon(k: usize) -> i32 {
    match k {
        2..=5 => SPECS[k - 2],
        M_DOUBLE_MAUL => MAUL,
        _ => MORE_SPECS[k - M_MORE],
    }
}
/// The arms (DuelMacro.CASTS): the mage head's options from 3 on, each the spells it casts by engine::spell_def's
/// numbering, the first castable of them (a standard tier's elements strongest first: fire, earth, water, air).
/// Options 3-8: ice and blood blitz, burst, rush (the Ancient book); 9-12: strike, bolt, blast, wave; 13-15: bind, snare,
/// entangle (the standard book). The spells after the bots' sixteen are data's MACRO casts (KernelGoldenTest.MACRO_SPELLS).
pub const CASTS: [&[i32]; 13] = [&[5], &[6], &[7], &[8], &[9], &[10], &[17, 19, 18, 20], &[15, 21, 16, 22], &[13, 23, 14, 24], &[11, 25, 12, 26], &[27], &[28], &[29]];
/// duel_macro's attack options from R30 (d), and the melee head's double maul.
pub const A_TANK: usize = 4;
pub const A_RANGED_SPECIAL: usize = 5;
pub const M_DOUBLE_MAUL: usize = 6;
/// Duel.macroCost: what duel_macro's bar asks of a weapon, its special's cost as its handler drains it; -1 for a weapon
/// with none.
pub fn macro_cost(id: i32) -> i32 {
    engine::specials::bar_cost(id)
}
/// Duel.SPECIALS.
pub fn special_cost(id: i32) -> i32 {
    match id {
        DDS => 25,
        WHIP | MAUL | AGS | CLAWS => 50,
        DSCIM => 55,
        _ => 0,
    }
}
const POTIONS: [[i32; 4]; 6] = [[2436, 145, 147, 149], [2440, 157, 159, 161], [2434, 139, 141, 143], [2444, 169, 171, 173], [6685, 6687, 6689, 6691], [3024, 3026, 3028, 3030]];
pub const RUNES: [(i32, i32); 4] = [(560, 120), (565, 80), (555, 120), (566, 10)];
const TIER_DOWN: [(i32, i32); 13] = [(WHIP, DSCIM), (11724, 3140), (11726, 4087), (6916, 4091), (6924, 4093), (2503, 2501), (2497, 2495), (11283, 8850), (6585, 1712), (1712, 1731), (6570, 6568), (10828, 1163), (11732, 4131)];

/// A PvP build (Duel.Build): what a side is and carries.
#[derive(Clone, Copy, Debug)]
pub struct Build {
    /// 0 pure, 1 tribrid, 2 nh, 3 main, 4 none of them
    pub name: u8,
    pub stats: [i32; 7],
    /// what a switch to set i wears, 0-terminated; set 0 is worn at the start (a scripted side's: all it wears)
    pub sets: [[i32; 12]; 4],
    pub nsets: usize,
    pub items: [i32; 12],
    pub food: i32,
    pub foods: i32,
    pub combo: i32,
    pub combos: i32,
    /// how many 4-dose potions of each kind (POTIONS)
    pub pots: [i32; 6],
    pub npots: usize,
    pub boosts: [u8; 2],
    pub nboosts: usize,
    pub eagle: bool,
    pub mystic: bool,
    pub smite: bool,
    pub ammo: bool,
    pub runes: bool,
    pub ancient: bool,
    pub tier_down: bool,
    /// on the Lunar book with Vengeance's runes (LUNAR_RUNES; R31)
    pub lunar: bool,
    /// on the Ancient Curses (Duel.Build.curses): its boosts are curses, and the prayer head's and the attacks' prayers
    /// are the book's own (Build::overheads, smite_prayer, eagle_prayer, mystic_prayer)
    pub curses: bool,
    /// a drawn loadout's ammunition and count (gear::draw); (0, 0): the kit's own (ammo_of, 100)
    pub quiver: (i32, i32),
    /// Runes it carries beside the barrages' and Vengeance's (a bot mage's seven, a standard caster's), id and
    /// count, 0-terminated
    pub more_runes: [(i32, i32); 10],
}

pub(crate) fn set(ids: &[i32]) -> [i32; 12] {
    let mut s = [0; 12];
    s[..ids.len()].copy_from_slice(ids);
    s
}

/// Duel.kit(name): one of the four as a mixed-build side fights it (its own stats and food, steps and Smite open).
pub fn kit(name: u8) -> Build {
    let none = [0; 12];
    let melee = [P_ULTIMATE_STRENGTH, P_INCREDIBLE_REFLEXES];
    let b = Build { name, stats: [75, 1, 99, 90, 99, 52, 94], sets: [none; 4], nsets: 4, items: [0; 12], food: SHARK, foods: 7, combo: KARAMBWAN, combos: 3, pots: [1, 1, 2, 1, 2, 1], npots: 6,
        boosts: melee, nboosts: 2, eagle: false, mystic: false, smite: true, ammo: true, runes: true, ancient: true, tier_down: false, lunar: false, curses: false, quiver: (0, 0), more_runes: [(0, 0); 10] };
    match name {
        0 => Build { stats: [75, 1, 99, 90, 1, 52, 1], sets: [set(&[WHIP, 1725, 6568, 544, 542, 1059, 3105]), set(&[DDS]), none, none], nsets: 2, foods: 19, combos: 4, pots: [1, 1, 2, 0, 0, 0], npots: 3,
            ammo: false, runes: false, ancient: false, ..b },
        1 => Build { sets: [set(&[STAFF, 2414, 1727, 1035, 1033, 1059, 3105]), set(&[WHIP, 1725, 6568]), set(&[DDS, 1725, 6568]), set(&[RCB, 1712])], ..b },
        2 => Build { sets: [set(&[STAFF, 2414, 1712, 1035, 1033, 1059, 3105]), set(&[WHIP, 1725, 6568]), set(&[AGS, 1725, 6568]), set(&[RCB, 2497])], pots: [1, 1, 0, 1, 2, 1], eagle: true, mystic: true,
            items: [STAFF, WHIP, RCB, MAUL, AGS, CLAWS, 2497, 1033, 1712, 1725, 2414, 6568], ..b },
        // R25's kits (Duel.MORE), each as defined there: its own Smite, no runes or Ancients unless named
        ZERKER_BUDGET..=F2P => {
            let k = Build { nsets: 1, items: [0; 12], smite: false, ammo: false, runes: false, ancient: false, ..b };
            // R31: the Lunar kits carry Vengeance's runes in three sharks' room; R25's budget and mid wear a ring of recoil
            let zerker = [4151, 3751, 10551, 1079, 3105, 7462, 8850, 6585, 6570, RECOIL];
            let bis = |helm: i32, def: i32| Build { stats: [75, def, 99, 99, 70, 55, 94], sets: [set(&[13923, helm, 10551, 1079, 3105, 7462, 13734, 6585, 6570, 6737]), set(&[RCB]), none, none], nsets: 2,
                items: set(&[CLAWS, MAUL]), foods: 9, combos: 4, pots: [1, 1, 2, 1, 2, 1], smite: true, eagle: true, ammo: true, lunar: true, ..k };
            let med_worn = [10828, 6585, 6570, 7462, 11732];
            let range = [RCB, 2503, 2497];
            let med = Build { stats: [75, 70, 99, 99, 70, 70, 94], boosts: [P_PIETY, 0], nboosts: 1, smite: true, eagle: true, ammo: true, ..k };
            match name {
                ZERKER_BUDGET => Build { stats: [60, 45, 99, 90, 1, 43, 94], sets: [set(&[DSCIM, 3751, 10551, 1079, 4131, 7460, 8850, 1725, 6568, RECOIL]), none, none, none], items: set(&[DDS]),
                    foods: 13, combos: 4, pots: [1, 1, 2, 0, 2, 1], lunar: true, ..k },
                ZERKER_MID => Build { stats: [75, 45, 99, 95, 1, 52, 94], sets: [set(&zerker), none, none, none], items: set(&[AGS, MAUL]), foods: 11, combos: 4, pots: [1, 1, 2, 0, 2, 1], smite: true,
                    lunar: true, ..k },
                ZERKER_BIS => bis(3751, 45),
                RUNEPURE_BUDGET => Build { stats: [60, 40, 99, 85, 1, 43, 94], sets: [set(&[DSCIM, 1163, 1127, 1079, 4131, 7460, 8850, 1725, 6568, RECOIL]), none, none, none], items: set(&[DDS]),
                    foods: 13, combos: 4, pots: [1, 1, 2, 0, 2, 1], lunar: true, ..k },
                RUNEPURE_MID => Build { stats: [70, 40, 99, 90, 1, 52, 94], sets: [set(&[WHIP, 1163, 10551, 1079, 3105, 7462, 8850, 1712, 6568, RECOIL]), none, none, none], items: set(&[MAUL, DDS]),
                    foods: 11, combos: 4, pots: [1, 1, 2, 0, 2, 1], smite: true, lunar: true, ..k },
                RUNEPURE_BIS => bis(1163, 40),
                MED_BUDGET => Build { sets: [set(&[WHIP, 10828, 1127, 1079, 11732, 7462, 8850, 1712, 6568, RECOIL]), set(&range), none, none], nsets: 2, items: set(&[MAUL]), foods: 9, combos: 4,
                    pots: [1, 1, 1, 1, 2, 1], lunar: true, ..med },
                MED_MID => Build { sets: [set(&[&[STAFF, 4091, 4093][..], &med_worn[..], &[8850][..]].concat()), set(&[WHIP, 1127, 1079]), set(&range), none], nsets: 3, items: set(&[AGS, MAUL]),
                    foods: 6, combos: 3, pots: [1, 1, 0, 1, 2, 1], mystic: true, runes: true, ancient: true, ..med },
                MED_BIS => Build { sets: [set(&[&[STAFF, 6916, 6924, 6889][..], &med_worn[..], &[6737][..]].concat()), set(&[13923, 11724, 11726, 8850]), set(&[RCB, 2503, 2497, 8850]), none], nsets: 3,
                    items: set(&[AGS, CLAWS]), foods: 6, combos: 3, pots: [1, 1, 0, 0, 2, 1], mystic: true, runes: true, ancient: true, ..med },
                VOID => Build { stats: [50, 42, 50, 70, 70, 22, 42], sets: [set(&[RCB, 11664, 8839, 8840, 8842, 1712, 10499, 3105, 1201]), set(&[1333, 1725]), none, none], nsets: 2, items: set(&[MAUL]),
                    foods: 15, combos: 4, pots: [0, 1, 0, 1, 2, 1], boosts: [P_SUPERHUMAN_STRENGTH, P_IMPROVED_REFLEXES], ammo: true, ..k },
                _ => Build { stats: [40, 40, 90, 80, 40, 31, 1], sets: [set(&[1333, 1163, 1127, 1079, 1201, 1725, 1059]), set(&[853]), none, none], nsets: 2, food: 373, foods: 26, combos: 0,
                    pots: [0; 6], boosts: [P_ULTIMATE_STRENGTH, P_IMPROVED_REFLEXES], ammo: true, ..k },
            }
        }
        // R30 (d): the NH kit with the dark bow and dragon arrows for the crossbow and its bolts (Duel.NH_DBOW)
        NH_DBOW => {
            let nh = kit(2);
            let mut items = nh.items;
            items.iter_mut().filter(|x| **x == RCB).for_each(|x| *x = DARK_BOW);
            Build { name, sets: [nh.sets[0], nh.sets[1], nh.sets[2], set(&[DARK_BOW, 2497])], items, ..nh }
        }
        // R21's Castle Wars role kits (platform.rl.Castle's RUNNER .. SUPPORT, in its role table's order)
        CW_RUNNER..=CW_SUPPORT => {
            let k = Build { nsets: 2, items: [0; 12], foods: 8, combos: 2, eagle: false, mystic: false, smite: true, ammo: false, runes: false, ancient: false, ..b };
            let anc = Build { runes: true, ancient: true, mystic: true, ..k };
            let scim = set(&[1333]);
            match name {
                CW_RUNNER => Build { stats: [75, 99, 90, 99, 70, 70, 94], sets: [set(&[STAFF, 11720, 11722, 13744, 6585, 7462, 4097, 6731]), set(&[WHIP, 11724, 11726]), none, none],
                    pots: [0, 0, 2, 0, 3, 1], boosts: [P_PIETY, 0], nboosts: 1, ..anc },
                CW_FREEZER => Build { stats: [60, 70, 60, 90, 70, 70, 94], sets: [set(&[STAFF, 4091, 4093, 6889, 6585, 7462, 6920, 6731]), set(&[1333, 8850]), none, none],
                    foods: 10, pots: [0, 0, 2, 0, 2, 2], ..anc },
                CW_RANGER => Build { stats: [60, 70, 60, 90, 99, 52, 1], sets: [set(&[RCB, 2503, 2497, 2491, 6328, 1712, 6733, 1201]), scim, none, none],
                    foods: 12, pots: [0, 0, 2, 2, 1, 1], eagle: true, ammo: true, ..k },
                CW_DEFENDER => Build { stats: [75, 70, 90, 99, 70, 70, 94], sets: [set(&[WHIP, 1127, 1079, 8850, 11732, 7462, 6585, 6737]), set(&[STAFF, 4091, 4093]), set(&[RCB, 2503, 2497]), none],
                    nsets: 3, items: set(&[1929]), foods: 6, pots: [1, 1, 1, 0, 2, 1], boosts: [P_PIETY, 0], nboosts: 1, eagle: true, ammo: true, ..anc },
                CW_TUNNELER => Build { stats: [60, 45, 70, 75, 50, 43, 1], sets: [set(&[1333, 1113, 1079, 1201, 3105, 1059, 1725]), none, none, none], nsets: 1,
                    items: set(&[1265, 590]), foods: 14, pots: [1, 1, 0, 0, 0, 0], smite: false, ..k },
                CW_CATAPULT => Build { stats: [50, 40, 50, 70, 60, 31, 1], sets: [set(&[1333, 1113, 1079, 1201, 3105, 1059, 1725]), set(&[853]), none, none],
                    items: set(&[1929]), foods: 14, combos: 0, pots: [0; 6], boosts: [P_ULTIMATE_STRENGTH, P_IMPROVED_REFLEXES], smite: false, ammo: true, ..k },
                _ => Build { stats: [60, 60, 60, 85, 70, 52, 1], sets: [set(&[RCB, 2503, 2497, 2491, 1201, 3105, 1712]), scim, none, none],
                    items: set(&[1929]), combos: 0, pots: [0, 0, 2, 0, 1, 1], eagle: true, ammo: true, ..k },
            }
        }
        // R21's Stealing Creation role kits (platform.rl.Sc's MINER .. BUILDER): levels alone, nothing carried (the game
        // banks a player's items on the way in); the skills' levels are stealingcreation::role_skills'
        SC_MINER..=SC_BUILDER => {
            let stats = match name {
                SC_MINER..=SC_HUNTER => [50, 50, 50, 60, 50, 43, 50],
                SC_CRAFTER => [60, 60, 60, 70, 60, 52, 60],
                SC_RUNNER => [60, 70, 60, 85, 60, 52, 60],
                SC_FIGHTER => [99, 99, 99, 99, 99, 70, 99],
                SC_THIEF => [70, 60, 70, 80, 70, 52, 70],
                _ => [60, 70, 60, 80, 60, 52, 60],
            };
            Build { stats, sets: [none; 4], nsets: 1, items: [0; 12], foods: 0, combos: 0, pots: [0; 6], boosts: [0; 2], nboosts: 0, smite: false, ammo: false, runes: false,
                ancient: false, ..b }
        }
        _ => Build { stats: [99; 7], sets: [set(&[STAFF, 6916, 6924, 6889, 10828, 6585, 6570, 7462, 11732, 6737]), set(&[WHIP, 11724, 11726, 11283]), set(&[AGS, 11724, 11726]), set(&[RCB, 2503, 2497, 11283])],
            foods: 6, pots: [1, 1, 0, 1, 2, 1], boosts: [P_PIETY, 0], nboosts: 1, eagle: true, mystic: true,
            items: [STAFF, WHIP, RCB, AGS, 6916, 6924, 11724, 11726, 2503, 2497, 11283, 6889], ..b },
    }
}

// R25's kits (Duel.MORE) by id: 0-3 are duel_mixed's four, 4 none of them (a scripted side, a champion's challenger).
pub const ZERKER_BUDGET: u8 = 5;
pub const ZERKER_MID: u8 = 6;
pub const ZERKER_BIS: u8 = 7;
pub const RUNEPURE_BUDGET: u8 = 8;
pub const RUNEPURE_MID: u8 = 9;
pub const RUNEPURE_BIS: u8 = 10;
pub const MED_BUDGET: u8 = 11;
pub const MED_MID: u8 = 12;
pub const MED_BIS: u8 = 13;
pub const VOID: u8 = 14;
pub const F2P: u8 = 15;
/// R30 (d)'s (Duel.STACK).
pub const NH_DBOW: u8 = 16;
/// R21's Castle Wars role kits (platform.rl.Castle.ROLES' kits).
pub const CW_RUNNER: u8 = 17;
pub const CW_FREEZER: u8 = 18;
pub const CW_RANGER: u8 = 19;
pub const CW_DEFENDER: u8 = 20;
pub const CW_TUNNELER: u8 = 21;
pub const CW_CATAPULT: u8 = 22;
pub const CW_SUPPORT: u8 = 23;
/// R21's Stealing Creation role kits (platform.rl.Sc.ROLES' kits).
pub const SC_MINER: u8 = 24;
pub const SC_HUNTER: u8 = 27;
pub const SC_CRAFTER: u8 = 28;
pub const SC_RUNNER: u8 = 29;
pub const SC_FIGHTER: u8 = 30;
pub const SC_THIEF: u8 = 31;
pub const SC_BUILDER: u8 = 32;
/// How many kit ids there are (4 among them names none).
pub const NKITS: u8 = 33;
/// Every kit's name by its id, as env_reset's kits name them ("" for 4).
pub const KIT_NAMES: [&str; NKITS as usize] = ["pure", "tribrid", "nh", "main", "", "zerker_budget", "zerker_mid", "zerker_bis", "runepure_budget", "runepure_mid", "runepure_bis",
    "med_budget", "med_mid", "med_bis", "void", "f2p", "nh_dbow", "cw_runner", "cw_freezer", "cw_ranger", "cw_defender", "cw_tunneler", "cw_catapult", "cw_support",
    "sc_miner", "sc_woodcutter", "sc_fisher", "sc_hunter", "sc_crafter", "sc_runner", "sc_fighter", "sc_thief", "sc_builder"];
/// A kit's id by its name; -1 (drawn) for any other.
pub fn kit_id(name: &str) -> i8 {
    KIT_NAMES.iter().position(|&k| !k.is_empty() && k == name).map_or(-1, |k| k as i8)
}
/// The ammunition a kit wears from the start (Duel.Build.ammo): diamond bolts (e), the F2P kit's adamant arrows.
pub fn ammo_of(name: u8) -> i32 {
    match name { F2P | CW_CATAPULT => 890, NH_DBOW => 11212, _ => BOLTS }
}

impl Build {
    /// The prayer head's options 1-3 (magic, missiles, melee) on its book: the protection prayers, or the Deflects.
    pub fn overheads(&self) -> [u8; 3] {
        if self.curses { [P_DEFLECT_MAGIC, P_DEFLECT_MISSILES, P_DEFLECT_MELEE] } else { [P_MAGIC, P_MISSILES, P_MELEE] }
    }
    /// The prayer head's option 4 (`smite`) on its book: Smite, or Soul Split.
    pub fn smite_prayer(&self) -> u8 {
        if self.curses { P_SOUL_SPLIT } else { P_SMITE }
    }
    /// What its ranged attack prays (`eagle`): Eagle Eye, or Leech Ranged.
    pub fn eagle_prayer(&self) -> u8 {
        if self.curses { P_LEECH_RANGED } else { P_EAGLE_EYE }
    }
    /// What its magic attack prays (`mystic`): Mystic Might, or Leech Magic.
    pub fn mystic_prayer(&self) -> u8 {
        if self.curses { P_LEECH_MAGIC } else { P_MYSTIC_MIGHT }
    }
    /// What it wears in the ammo slot from the start (its kit's, or a drawn loadout's own), when it wears any.
    pub fn quiver(&self) -> Option<(i32, i32)> {
        if !self.ammo { None } else if self.quiver.0 > 0 { Some(self.quiver) } else { Some((ammo_of(self.name), 100)) }
    }
    pub fn set(&self, k: usize) -> &[i32] {
        let s = &self.sets[k];
        &s[..s.iter().position(|&x| x == 0).unwrap_or(12)]
    }
    pub fn potion(&self, k: usize) -> Option<&'static [i32; 4]> {
        if k < self.npots { Some(&POTIONS[k]) } else { None }
    }
    pub(crate) fn kit_items(&self) -> impl Iterator<Item = i32> + '_ {
        (0..self.nsets).flat_map(move |k| self.set(k).iter().copied()).chain(self.items.iter().copied().filter(|&x| x != 0))
    }
    fn kit_has(&self, id: i32) -> bool {
        self.kit_items().any(|x| x == id)
    }
    /// The lowest stat `s` may be (Duel.floor): what its pieces ask, 10 Hitpoints, its highest prayer's level (Piety's 70,
    /// else Smite's 52), ice barrage's 94 Magic for a build with the barrages' runes.
    fn floor(&self, s: usize) -> i32 {
        let prayer = if self.boosts[0] == P_PIETY { 70 } else { 52 };
        let floor = self.kit_items().map(|id| data().item(id).req[s]).max().unwrap_or(0).max(1);
        floor.max(match s { HP => 10, PRAY => prayer, MAG if self.runes => 94, _ => 1 })
    }
    /// A wall tier's build (Duel.tier): a tier down with `down`, each trained stat `levels` lower, held at its floor.
    pub fn tier(&self, levels: i32, down: bool) -> Build {
        let mut b = if down { self.tiered() } else { *self };
        for s in [ATT, STR, DEF, HP, PRAY, RNG, MAG] {
            if self.stats[s] > 1 {
                b.stats[s] = (self.stats[s] - levels).clamp(b.floor(s).min(99), 99);
            }
        }
        b
    }
    /// Duel.vary: a tier down a quarter of the time, each trained stat moved by up to 10 within what the kit, its
    /// prayers and its spells ask, up to 3 food and 1 combo food fewer; drawn in the engine's order.
    /// The build a tier down: each piece that has a lesser one swapped for it.
    pub fn tiered(&self) -> Build {
        let mut b = *self;
        b.tier_down = true;
        let swap = |id: i32| TIER_DOWN.iter().find(|t| t.0 == id).map_or(id, |t| t.1);
        for s in b.sets.iter_mut() {
            for id in s.iter_mut() {
                *id = swap(*id);
            }
        }
        for id in b.items.iter_mut() {
            *id = swap(*id);
        }
        b
    }
    pub fn vary(&self, rng: &mut JavaRandom) -> Build {
        let mut b = if rng.next_double() < 0.25 { self.tiered() } else { *self };
        for s in [ATT, STR, DEF, HP, PRAY, RNG, MAG] {
            let v = self.stats[s];
            if v <= 1 {
                continue;
            }
            b.stats[s] = (v + rng.next_int(21) - 10).clamp(b.floor(s).min(99), 99);
        }
        b.foods = (self.foods - rng.next_int(4)).max(1);
        b.combos = (self.combos - rng.next_int(2)).max(0);
        b
    }
}

#[derive(Clone, Copy, Debug, Default, PartialEq)]
pub struct Slot {
    pub id: i32,
    pub n: i32,
}

/// A walking queue's point (WalkingQueue's Point): a tile, and the step that reaches it (none for the start).
#[derive(Clone, Copy, Debug, Default)]
pub struct Step {
    pub x: i32,
    pub y: i32,
    pub dir: bool,
    pub dx: i32,
    pub dy: i32,
}

/// A walking queue's point as a fight holds it: 8 bytes for a Step's 20.
#[derive(Clone, Copy, Debug, Default)]
pub struct Pt {
    pub x: i16,
    pub y: i16,
    pub dx: i8,
    pub dy: i8,
    pub dir: bool,
}

impl Pt {
    pub fn of(s: Step) -> Pt {
        Pt { x: s.x as i16, y: s.y as i16, dx: s.dx as i8, dy: s.dy as i8, dir: s.dir }
    }
    pub fn step(self) -> Step {
        Step { x: self.x as i32, y: self.y as i32, dir: self.dir, dx: self.dx as i32, dy: self.dy as i32 }
    }
}

/// The most steps a walking queue holds: past the longest path the search finds (a cost under 100).
pub const QUEUE: usize = 128;

/// What a loadout put on over what a side wears gives its attack (DuelMacro.bonusesWith): the attack bonus its roll
/// uses, the strength bonus, and the defence the opponent rolls against it; `on` false where the build has no such set.
#[derive(Clone, Copy, Debug, Default)]
pub struct SetBonus {
    pub on: bool,
    pub acc: i32,
    pub strength: i32,
    pub kind: u8,
}

/// The items a fighter's inventory is counted by (engine::class): 0 holds everything else.
pub const NCLASS: usize = 128;

/// A swing as it went out (Duel.Swing).
#[derive(Clone, Copy, Debug, Default)]
pub struct Swing {
    /// the side that swung it
    pub by: u8,
    pub tick: i32,
    pub style: i32,
    pub special: bool,
    pub lands: i32,
    pub prayer: i32,
    pub speed: i32,
    pub bonus_type: i32,
    pub roll: i32,
    pub damage: i32,
    pub max: i32,
}

/// A side of a fight: the player as the engine holds it, its agent's watch and its Duel.Side.
#[derive(Clone, Debug)]
pub struct Fighter {
    pub build: Build,
    pub fixed: [i32; 7],
    pub dynamic: [i32; 7],
    pub hp: i32,
    pub prayer_points: f64,
    pub spec_energy: i32,
    pub spec_on: bool,
    pub equip: [Slot; 14],
    pub inv: [Slot; 28],
    pub bonus: [i32; 15],
    pub attack_speed: i32,
    pub style: i32,
    pub bonus_type: i32,
    pub prayers: [u8; 8],
    pub nprayers: usize,
    pub prayer_ticks: i32,
    pub next_eat: i32,
    pub next_consume: i32,
    pub next_drink: i32,
    pub magic_delay: i32,
    // the combat pulse
    pub running: bool,
    pub victim: bool,
    /// the one the agent's watch read last tick (Agent.watch's lastVictim)
    pub watch_v: u8,
    /// when it entered the chunk it stands in, by its fight's count (RegionChunk.players' order: the Fight Pit's barrages)
    pub chunk_seq: u32,
    /// its place among the world's players (login order: who ticks first, who strikes first on one tile), in the Fight
    /// Pit; a pair goes by Fight.low
    pub index: u16,
    /// the side its combat pulse is on (CombatPulse.victim: its partner in a duel, anyone in the Fight Pit's free-for-all)
    pub target: u8,
    /// its partner (Duel.partner): the side its row and its clicks are about; in the Fight Pit the one it last chose
    pub foe: u8,
    pub last_victim: bool,
    pub combat_stop: i32,
    pub next_attack: i32,
    pub timeout: i32,
    /// its style: 0 melee, 1 ranged, 2 magic
    pub cstyle: i32,
    /// a spell clicked on the opponent, waiting for its swing (the cast head's index)
    pub spell: i32,
    /// what the pulse manager runs for it: 0 nothing, 1 its combat pulse, 2 a walk
    pub current: u8,
    pub walk_gen: u32,
    pub walk_on: bool,
    pub walk_to: (i32, i32),
    /// the weak scripts' count: a queued script started under another count was taken off (ScriptProcessor.removeWeakScripts)
    pub weak: u16,
    pub walk_interact: Option<(i32, i32)>,
    pub walk_near: bool,
    pub walk_truncated: bool,
    pub stall_at: Option<(i32, i32)>,
    pub stall: i32,
    /// the combat pulse's own path to its victim (its MovementPulse)
    pub chase_interact: Option<(i32, i32)>,
    pub chase_prev: Option<(i32, i32)>,
    pub chase_truncated: bool,
    pub x: i32,
    pub y: i32,
    pub teleport: Option<(i32, i32)>,
    /// a teleport landed this tick (Properties.isTeleporting, cleared at the tick's end): a view lets go of it (crate::duel::sight)
    pub teleported: bool,
    pub queue: [Pt; QUEUE],
    pub qhead: usize,
    pub qlen: usize,
    pub moving: bool,
    // timers: 0 none, 1 registered this tick, 2 running; the tick each next runs
    pub frozen: u8,
    pub frozen_at: i32,
    pub immune: u8,
    pub immune_at: i32,
    pub poison: u8,
    pub poison_at: i32,
    pub severity: i32,
    /// the death screen is open on it (Player.finalizeDeath, a respawn's): its timers wait (TimerManager.processTimers) until a
    /// walk click, its own swing or one at it closes the screen
    pub screen: bool,
    pub restore: i32,
    pub spec_restore: i32,
    pub dead: bool,
    // the agent's watch
    pub last_hp: i32,
    pub last_max: i32,
    pub last_victim_hp: i32,
    pub ev_dealt: i32,
    /// the hitpoints this side's own hits took off the others since its last step (each hit credited to its striker:
    /// a spell's and a splash's too, never another's hit on the same target), and in the step just ended (info 19)
    pub credit: i32,
    pub landed: i32,
    pub ev_taken: i32,
    // Duel.Side (its opponent's build is the opponent's own: both are drawn before a fight begins)
    pub food_start: i32,
    pub prayer_start: f64,
    pub doses_start: i32,
    pub dealt: i32,
    pub taken: i32,
    pub dealt_total: i32,
    pub taken_total: i32,
    pub opp_ate: i32,
    pub opp_drank: i32,
    pub opp_switched: i32,
    pub last_opp: (i32, i32, i32),
    pub opp_food: i32,
    pub opp_combo: i32,
    pub opp_doses: i32,
    pub opp_swing: Option<Swing>,
    pub since: i32,
    pub last: i32,
    pub reattack: bool,
    pub respec: bool,
    /// melee 6's second maul special once the first has gone out (Duel.Side.respec2)
    pub respec2: bool,
    pub froze_me: i32,
    pub froze_opp: i32,
    /// R33: its clicks a tick this fight (0: no budget), and its last choice's clicks still to go (DuelMacro.act): held only
    /// while a budget is on, so a fighter without one stays its size
    pub budget: i32,
    pub carried: Option<Box<Line<Click, 24>>>,
    /// its swings at its partner this fight: the last, the last of each style, the newest 16, and the counts
    pub swing: Option<Swing>,
    pub by_style: [Option<Swing>; 3],
    pub log: [Swing; 16],
    pub nlog: usize,
    pub tally: [i32; 8],
    /// swings on their way to this side
    pub incoming: [Swing; INCOMING],
    pub nincoming: usize,
    pub hits: [i32; 8],
    pub nhits: usize,
    /// the hitsplats its last step showed (info's hits)
    pub seen: [i32; 8],
    pub nseen: usize,
    // the episode
    pub steps: i32,
    pub ticks: i32,
    pub done: bool,
    /// a mixed-build side fixed to one kit (-1: drawn each episode as Cfg.gear says; -2, -3, -4: drawn by gear::draw's
    /// WIDE, HELD and BOTS whatever Cfg.gear says)
    pub kit: i8,
    /// a side fixed to one loadout (gear's text: env_reset's kits entry that names no kit), before `kit`
    pub loadout: Option<Build>,
    /// that loadout's Stealing Creation skills (gear::skills); None: the game's own draw
    pub skills: Option<[i32; stealingcreation::NSKILLS]>,
    /// its row's columns that only its build and ammo move (64-314) stay in the caller's row between steps: where
    /// they were last written, and the ammo they were made for (+1; 0: none made)
    pub cols_at: usize,
    pub cols_for: i32,
    // kept beside the state they follow from, so a step reads them instead of working them out
    /// the build's layout (space::Layout: its loadouts and their prayers' boosts), made at its setup
    pub lay: space::Layout,
    /// its inventory by class (put), and its free slots
    pub cnt: [i16; NCLASS],
    pub free: u8,
    /// its prayers as bits, and their boosts to Defence and Magic (prayed)
    pub pmask: u64,
    pub pdef: f64,
    pub pmag: f64,
    /// from what it wears (recache): its worn defence column, the set its weapon is of, the weapon's kind, the
    /// weapon's columns as its opponent sees them, and each attack loadout's bonuses (melee, ranged, magic)
    pub wdef: f64,
    pub worn: u8,
    pub wstyle: u8,
    /// which of its build's items it wears, a bit an item
    pub witems: u16,
    /// the styles what it wears shows another player (PlayerBuilds.shown), a bit a style: melee, ranged, magic
    pub shown: u8,
    pub wcols: [f64; 5],
    pub sb: [SetBonus; 3],
    /// which loadouts it holds every piece of, which of SPECS it holds (derive, when `stale`)
    pub has_loads: u32,
    pub has_specs: u8,
    pub stale: bool,
    // what only a scripted side or its kit reaches
    /// env_reset's `scripted` entry: -1 for a side its acts play, else role | competence << 3 | maxed << 6 (7: drawn each episode)
    pub scripted: i32,
    /// this episode's scripted fighter (Scripted.Fighter: its MinigameBot)
    pub bot: Option<Bot>,
    /// the character's bot:spec attribute, which no new kit takes away
    pub spec_attr: i32,
    /// quests its fixtures have set done so far (they stay done): 1 Lost City, 2 Monkey Madness
    pub quests: u8,
    pub run: bool,
    pub run_energy: f64,
    /// run energy kept for a side its acts play (a minigame's runner: crate::fog); a duel's walk and never tire
    pub energy_on: bool,
    /// its Agility, which sets run energy's restore (1 but in Stealing Creation, whose game draws it)
    pub agility: i32,
    /// the absolute tile its coordinates count from, for the scene's rule (a minigame's arena: crate::fog); none in a
    /// duel, whose fight zone never takes a player four chunks from where its scene was built
    pub origin: Option<(i32, i32)>,
    /// a zone's move rule on its steps (crate::stealingcreation: the arena's box, then the other team's base, entered
    /// only from within), x0 y0 x1 y1 each; none: no rule
    pub fence: Option<[i32; 8]>,
    /// the tiles a step may not go onto (Castle Wars' barricades: MultiwayCombatZone.move's NPCs that stop stacking)
    pub bars: Option<Box<Vec<(i32, i32)>>>,
    /// the chunk its client's scene was last built around (PlayerFlags.lastSceneGraph), and whether it is built again this tick
    pub scene: (i32, i32),
    pub rebuild: bool,
    /// its last step was a run's second (WalkingQueue.runDir)
    pub ran: bool,
    /// on the Ancient book
    pub ancient: bool,
    pub xp: [f64; 7],
    /// the Barrows set its last swing went out in (Properties.armourSet), -1 for none
    pub armour_set: i32,
    /// R31: Vengeance on (the "vengeance" attribute), the tick it can be cast again ("vengeance_delay"), the tick of a
    /// cast its own swing hid (-1: none), and its ring of recoil's charges (GlobalData.recoilDamage)
    pub venged: bool,
    pub venge_at: i32,
    pub venge_hid: i32,
    pub recoil: i32,
    /// this step's Vengeance (info 16-19): casts, casts its own special hid, the opponent's specials at it, those while it was on
    pub ev_venge: [i32; 4],
    /// The binding spells: the tick its movement lock ends (ActionLocks' movement lock: locked while it is ahead of
    /// the tick; a bind, snare or entangle sets it), and the tick before which it cannot cast another (its
    /// "entangleDelay"). Neither is cleared between fights, as the engine's fixture leaves both.
    pub bound: i32,
    pub bind_delay: i32,
    /// The specials' marks on it: the tick its interaction lock ends (a jade bolt's Player.lock: no attack, retaliation
    /// or item click while it is ahead of the tick), the tick Power of Light ends, the javelins' bleeds (a timer each:
    /// 0 none, 1 registered this tick, 2 running; what is left; the side that threw; its next run) and Excalibur's heal
    /// over time (the same states; its next run; what is left).
    pub locked: i32,
    pub sol_until: i32,
    /// the tick Vesta's spear's Spear Wall ends; the ticks a Sever still keeps its protection prayers from coming on; whether
    /// the swing just made was the rune claws' special or the rune thrownaxe's, a tick slower
    pub wall_until: i32,
    pub severed: i32,
    pub slow: bool,
    /// the defence bonus its special is rolled against, whatever its style's (MeleeSwingHandler.defenceStyle), -1 for its style's
    pub against: i8,
    /// the side whose damage it took last (ImpactHandler.lastHurtBy), -1 for none
    pub hurt_by: i16,
    pub bleed: [(u8, i32, u8, i32); 4],
    pub hot: (u8, i32, i32),
    /// The Ancient Curses on it (AncientCurses.CurseState): its own leeches' boosts in whole percent by skill, the drains
    /// others' saps and leeches put on it by curses::DRAINS' key and the tick each last changed, the side that last swung
    /// at it with a curse on ("curses:attacker", -1 for none), and the Attack, Strength and Defence that Turmoil reads of
    /// its victim (set as its combat pulse takes it) and of that side (set as it swings).
    pub cboost: [i8; 7],
    pub cdrain: [i8; curses::NDRAINS],
    pub crenewed: [i32; curses::NDRAINS],
    pub cursed_by: i8,
    pub tlv: [i32; 3],
    pub clv: [i32; 3],
}

#[derive(Clone, Copy, Debug)]
pub enum Pulse {
    Combat(u8),
    Walk(u8, u32),
    /// an item click's pulse: side, slot, item, 0 wield, 1 eat, 2 drink
    Item(u8, u8, i32, u8),
    Hit(u8),
    /// a minigame's own world pulse (crate::fog: a Fist of Guthix match's)
    Fog,
    /// a side's death sequence in a minigame that keeps it (DeathTask: crate::fog)
    FogDeath(u8),
    /// Bounty Hunter (crate::bounty): a side's walk out through a portal (BHOptionHandler's Pulse(1)), and its death sequence
    BountyExit(u8),
    BountyDeath(u8),
    /// the Fight Pit (crate::pit): a side's death sequence
    PitDeath(u8),
    /// Clan Wars (crate::clanwars): a side's death sequence
    ClDeath(u8),
    /// Castle Wars (crate::castlewars): a side's death sequence, a climb's landing, a large door's restore (its door, its generation)
    CwDeath(u8),
    CwClimb(u8),
    CwDoor(u8, u16),
    CwRock(u8),
    CwRope(u8),
    CwBar(u16),
    /// a seat's collapse of a tunnel mouth (its pulse's generation)
    CwCollapse(u8, u32),
    /// a catapult's fire task (its side, the tick it ends), a barricade's (its index and id, the tick it ends)
    CwBurn(u8, i32),
    CwBarBurn(u16, u32, i32),
    /// a floor spawn's respawn (its index in castlewars::arena().spawns, the tick it ends)
    CwSpawn(u8, i32),
    /// Stealing Creation (crate::stealingcreation): the game's clock, a side's gather pulse (its generation), its death sequence
    Sc,
    ScGather(u8, u32),
    ScDeath(u8),
    /// a side's attack on a barrier (its generation)
    ScBash(u8, u32),
    /// a clay familiar's follow of its owner (Familiar.startFollowing's MovementPulse: the familiar's side, its generation)
    ScFollow(u8, u32),
    /// the Wilderness (crate::wild): a side's death sequence, a tablet's teleport, a glory's script
    WildDeath(u8),
    WildTele(u8),
    WildGlory(u8, u8, u8, i32),
    /// a Deflect curse's hit back (AncientCurses.deflect's manualHit a tick on): the side that deflected, the side it
    /// lands on, the damage
    Deflect(u8, u8, i32),
    /// the ancient godsword's mark (its Pulse(8)): the wielder, the marked, the tick it bursts
    Mark(u8, u8, i32),
}

/// R33: one click of a duel_macro choice (DuelMacro.Click): a wield, food, a potion kind, a karambwan, a prayer's toggle
/// (true: the attack's own prayer), the special bar on (true: the granite maul's second click) or off, Vengeance, a walk,
/// a cast, the attack.
#[derive(Clone, Copy, Debug)]
pub enum Click {
    Wield(i32),
    Eat,
    Drink(u8),
    Combo,
    Pray(u8, bool),
    Spec(bool),
    SpecOff,
    Venge,
    Walk(i32, i32),
    Cast(u8),
    Attack,
}

#[derive(Clone, Copy, Debug)]
pub enum Packet {
    Item(u8, u8, i32, u8),
    Walk(u8, i32, i32),
    Cast(u8, u8),
    /// R31: the Lunar book's Vengeance button (MagicTabInterface)
    Venge(u8),
    /// the Attack click on its opponent (Packet.PlayerAttack)
    Attack(u8),
}

/// A hit in flight (CombatPulse.swing's pulse and its BattleState).
#[derive(Clone, Copy, Debug, Default)]
pub struct Hit {
    pub live: bool,
    pub by: u8,
    /// the side it lands on (the swing's victim)
    pub to: u8,
    pub delay: i32,
    pub passed: i32,
    pub impact: bool,
    /// the hitsplats it lands, in order; -1 for none (a splashed spell)
    pub est: [i32; 4],
    pub n: usize,
    /// a second arrow, landing a tick behind the first (-1: none)
    pub later: i32,
    /// a hit with no swing of its own behind it (that second arrow): nothing follows its landing
    pub plain: bool,
    /// a magic shortbow's special: its second arrow lands with the first from two tiles or nearer
    pub snap: bool,
    /// a burst's or barrage's other targets in a multi-combat zone (a war's, a game's, the Fight Pit's), up to findMultihitTargets' eight, each with its hit (-1: a splash)
    pub aoe: [(u16, i32); 8],
    pub naoe: u8,
    /// its hits are battle states of their own (the Saradomin sword's two), each followed by its own onImpact
    pub split: bool,
    /// the enchanted bolt's effect as the shot lands (specials::OPAL..ONYX; -1 none), certain (the zaryte crossbow's special)
    pub bolt: i8,
    pub evoke: bool,
}

/// A short list held in place (a fight's share of the pulse queue, its tick's packets): no fight owns memory of its own.
#[derive(Clone, Copy, Debug)]
pub struct Line<T: Copy, const N: usize> {
    items: [T; N],
    len: usize,
}

impl<T: Copy, const N: usize> Line<T, N> {
    pub(crate) fn new(fill: T) -> Self {
        Line { items: [fill; N], len: 0 }
    }
    pub fn push(&mut self, x: T) {
        assert!(self.len < N, "a fight's list is full");
        self.items[self.len] = x;
        self.len += 1;
    }
    pub fn len(&self) -> usize {
        self.len
    }
    pub fn get(&self, k: usize) -> T {
        self.items[k]
    }
    pub fn iter(&self) -> std::slice::Iter<'_, T> {
        self.items[..self.len].iter()
    }
    pub fn iter_mut(&mut self) -> std::slice::IterMut<'_, T> {
        self.items[..self.len].iter_mut()
    }
    /// Keeps the first n.
    pub fn truncate(&mut self, n: usize) {
        self.len = self.len.min(n);
    }
    /// Drops the first n.
    pub fn shift(&mut self, n: usize) {
        self.items.copy_within(n..self.len, 0);
        self.len -= n;
    }
}

/// A fight's list that grows with its sides (Castle Wars' 50 players' pulses and packets), its room kept between ticks.
#[derive(Clone, Debug)]
pub struct Grow<T: Copy> {
    items: Vec<T>,
}

impl<T: Copy> Grow<T> {
    pub(crate) fn new(room: usize) -> Self {
        Grow { items: Vec::with_capacity(room) }
    }
    pub fn push(&mut self, x: T) {
        self.items.push(x);
    }
    pub fn len(&self) -> usize {
        self.items.len()
    }
    pub fn get(&self, k: usize) -> T {
        self.items[k]
    }
    pub fn iter(&self) -> std::slice::Iter<'_, T> {
        self.items.iter()
    }
    pub fn truncate(&mut self, n: usize) {
        self.items.truncate(n);
    }
    /// Drops the first n.
    pub fn shift(&mut self, n: usize) {
        self.items.drain(..n);
    }
}

/// The staves that autocast the Ancient book (WeaponInterface.canAutocast): the ancient staff, Ahrim's and Zuriel's.
pub const AUTOCASTS: [i32; 10] = [4675, 4710, 4862, 4863, 4864, 4865, 13867, 13869, 13941, 13943];

#[derive(Clone, Copy, Debug)]
pub struct Cfg {
    /// env_reset's attack_speed (the world's player_attack_speed otherwise)
    pub attack_speed: f64,
    pub engage: bool,
    /// the world's rune_saving dial: the share of casts that use no runes
    pub rune_saving: f64,
    /// the Bench's: an Ancient spell goes out only from a staff that autocasts the book ([AUTOCASTS])
    pub staves: bool,
    /// the world's XP rate (a hit's experience can take a low level up mid-fight)
    pub xp: f64,
    /// a drill's start, which the engine's duel has no option for: each side's hitpoints and prayer as a share of its own (0: full),
    /// the second side's food left out, and its hits scaled (1: as rolled)
    pub hp: [f64; 2],
    pub prayer: [f64; 2],
    pub no_food: bool,
    pub hit_scale: f64,
    /// fog's drills, the kernel's own: the hunted starts each round with the stone worn (1), in hand (2) or beside a
    /// dispenser (3); 0 the game's start
    pub fog_drill: u8,
    /// R24's drill, the kernel's own: the second side starts each fight frozen for this many ticks, as an ice spell
    /// leaves it (its immunity after); 0 off
    pub frozen: i32,
    /// bounty's prices: the league's (a world with its Grand Exchange, as the pool and live worlds are) in place of the
    /// test world's the golden files hold (crate::bounty::Data)
    pub league: bool,
    /// bounty's pay for a run, the kernel's own (crate::bounty's settle): an exit a loss (-1 to the leaver), a death's gp
    /// as the share of the loser's carried value lost; off, the engine's pay the golden files hold
    pub bounty_run_pay: bool,
    /// R31: env_reset's venge, the venge head open (Duel.Side.venge); off, it stays shut
    pub venge: bool,
    /// R30 (d): env_reset's tank (attack 4 open) and stack (attack 5 and melee 6 open)
    pub tank: bool,
    pub stack: bool,
    /// R33: env_reset's clicks: each side's budget a tick, lo..=hi drawn per fight and side from the pair's generator when
    /// `clicks_drawn`, else lo; 0 none (every click of a choice in its tick)
    pub clicks: (i32, i32),
    pub clicks_drawn: bool,
    /// the wall's tiers (rsk_tier): a side's own budget a tick over `clicks` (-1: `clicks`' as above; 0 none)
    pub clicks_side: [i32; 2],
    /// How a side with no kit of its own (kit -1) is drawn (gear::draw): TABLE (duel_mixed's four, varied),
    /// WIDE (the training draw), HELD (the held-out draw), BOTS (a Duel Arena bot's dress)
    pub gear: u8,
    /// env_reset's arms (Duel.Side.arms): melee 7-29 (MORE_SPECS, SETS, ITEMS), mage 3-15 (CASTS) and attack 5 (the ranged set's
    /// special) open; off, they stay shut
    pub arms: bool,
    /// env_reset's roam (Duel.Side.roam, a duel seat's): the fight zone is the square of RING about where a side
    /// stands now, so its moves are relative to it; off, the fixed zone about the fight's middle
    pub roam: bool,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { attack_speed: 2.0, engage: true, rune_saving: 0.0, staves: false, xp: 1.0, hp: [0.0; 2], prayer: [0.0; 2], no_food: false, hit_scale: 1.0, fog_drill: 0, frozen: 0, league: false, bounty_run_pay: false,
            venge: false, tank: false, stack: false, clicks: (0, 0), clicks_drawn: false, clicks_side: [-1; 2], gear: 0, arms: false, roam: false }
    }
}

/// One pair's fight: its two sides, its part of the world's pulse queue, its packets, its generators.
#[derive(Clone, Debug)]
pub struct Fight {
    /// its sides: a pair's two, the Fight Pit's several (crate::pit)
    pub p: Vec<Fighter>,
    pub tick: i32,
    pub r: JavaRandom,
    pub m: JavaRandom,
    pub t: Tlr,
    pub q: Grow<Pulse>,
    pub packets: Grow<Packet>,
    /// the hits in flight (more slots for a game of many sides: crate::castlewars)
    pub hits: Vec<Hit>,
    pub cfg: Cfg,
    first: (i32, i32),
    /// the side that logged in first (the lower index among the world's players: on one tile only it attacks, and
    /// its own tick runs first): 0 as env_reset logs a pair in
    pub low: usize,
    /// which of the scripted kits' mechanics this fight has played, a bit each (scripted::MECHANICS): what a golden sample is chosen by
    pub cover: u64,
    /// a minigame's ground (crate::fog's arena), its tiles from its own middle; none: the duel's fight zone
    pub ground: Option<&'static crate::path::Ground>,
    /// a Fist of Guthix match on this pair (crate::fog), none for a duel
    pub fog: Option<Box<crate::fog::Match>>,
    /// a Bounty Hunter pair in its craters (crate::bounty), none for a duel
    pub bounty: Option<Box<crate::bounty::Crater>>,
    /// a pair in the open Wilderness (crate::wild), none for a duel
    pub wild: Option<Box<crate::wild::Wild>>,
    /// a Fight Pit round on these sides (crate::pit), none for a duel
    pub pit: Option<Box<crate::pit::Round>>,
    /// a Castle Wars game on these sides (crate::castlewars), none for a duel
    pub cw: Option<Box<crate::castlewars::Game>>,
    /// a Stealing Creation game on these sides (crate::stealingcreation), none for a duel
    pub sc: Option<Box<crate::stealingcreation::Game>>,
    /// a clan war on these sides (crate::clanwars), none for a duel
    pub cl: Option<Box<crate::clanwars::War>>,
    /// the chunk entries so far (Fighter.chunk_seq)
    pub seq: u32,
    /// a team game's views: the players each seat's client holds, a bit a seat (crate::duel::sight)
    pub sight: Vec<u64>,
    /// the fight's record for a world to draw (crate::tape), none unless asked for
    pub tape: Option<Box<crate::tape::Tape>>,
    /// the loadouts a trainer's games draw from (gear::Pool), none: each side's own
    pub pool: Option<Box<gear::Draw>>,
}

/// A step's results for one side beside its row and masks.
#[derive(Clone, Copy, Debug, Default)]
pub struct Out {
    pub reward: f64,
    pub terminated: bool,
    pub truncated: bool,
    pub info: [f32; INFO],
}

impl Fight {
    /// A pair with platform.rl.Rolls' generators for `rolls` and the pair's place, each side fixed to a kit or drawn (-1).
    pub fn new(rolls: i64, pair: i64, kits: [i8; 2], cfg: Cfg) -> Fight {
        let seed = rolls.wrapping_mul(1_000_003).wrapping_add(pair * 16);
        let (mut f, mut g) = (Fighter::new(kits[0]), Fighter::new(kits[1]));
        (f.target, f.foe, f.watch_v, g.target, g.foe, g.watch_v) = (1, 1, 1, 0, 0, 0);
        Fight { p: vec![f, g], tick: 1000, r: JavaRandom::new(mix(seed)), m: JavaRandom::new(mix(seed + 1)), t: Tlr { s: mix(seed + 2) as u64 }, q: Grow::new(128), packets: Grow::new(96),
            hits: vec![Hit::default(); 32], cfg, first: (0, 0), low: 0, cover: 0, ground: None, fog: None, bounty: None, wild: None, pit: None, cw: None, sc: None, cl: None, seq: 0, sight: Vec::new(), tape: None, pool: None }
    }
}

/// The step's threads, kept between calls and woken for each: a tick of a few thousand fights is shorter than
/// starting twenty threads.
pub(crate) struct Pool {
    state: Arc<(Mutex<Turn>, Condvar, Condvar)>,
    workers: Vec<std::thread::JoinHandle<()>>,
}

#[derive(Default)]
struct Turn {
    job: Option<Job>,
    turn: u64,
    busy: usize,
    quit: bool,
    /// a worker's job panicked this turn: `run` panics on the caller's thread once every worker is out
    panicked: bool,
}

/// A call's work for every thread, borrowed from the caller's stack: `run` returns only once no worker holds it.
#[derive(Clone, Copy)]
struct Job(*const (dyn Fn() + Sync));
unsafe impl Send for Job {}

impl Pool {
    pub(crate) fn new(threads: usize) -> Pool {
        let state = Arc::new((Mutex::new(Turn::default()), Condvar::new(), Condvar::new()));
        let worker = |state: Arc<(Mutex<Turn>, Condvar, Condvar)>| move || {
            let (lock, wake, done) = &*state;
            let mut seen = 0;
            loop {
                let mut t = wake.wait_while(lock.lock().unwrap(), |t| t.turn == seen && !t.quit).unwrap();
                if t.quit {
                    return;
                }
                seen = t.turn;
                let Some(job) = t.job else { continue };  // woken after the turn's work was done
                t.busy += 1;
                drop(t);
                // caught, so a panicking job still hands its turn back: `run` would otherwise wait on it for ever
                let ran = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| unsafe { (*job.0)() }));
                let mut t = lock.lock().unwrap();
                t.busy -= 1;
                t.panicked |= ran.is_err();
                if t.busy == 0 {
                    done.notify_all();
                }
            }
        };
        Pool { workers: (0..threads).map(|_| std::thread::spawn(worker(state.clone()))).collect(), state }
    }

    /// `job` on every worker and on the caller's thread, until each has returned; a panic in any of them is the
    /// caller's, raised only once no worker is in the job.
    pub(crate) fn run(&self, job: &(dyn Fn() + Sync)) {
        /// Takes the job back and waits out every worker in it when `run` leaves, by return or by a panic of the
        /// caller's own share: the borrow lent below never outlives this frame.
        struct Back<'a>(&'a (Mutex<Turn>, Condvar, Condvar));
        impl Drop for Back<'_> {
            fn drop(&mut self) {
                let (lock, _, done) = self.0;
                let mut t = lock.lock().unwrap_or_else(|e| e.into_inner());
                t.job = None;
                drop(done.wait_while(t, |t| t.busy > 0).unwrap_or_else(|e| e.into_inner()));
            }
        }
        let (lock, wake, _) = &*self.state;
        let back = Back(&self.state);
        {
            let mut t = lock.lock().unwrap();
            // the borrow is lent past its lifetime: `back` takes it back, and waits out the workers in it, before this frame goes
            t.job = Some(Job(unsafe { std::mem::transmute::<&(dyn Fn() + Sync), &'static (dyn Fn() + Sync)>(job) }));
            t.turn += 1;
            t.panicked = false;
            wake.notify_all();
        }
        job();
        drop(back);
        assert!(!lock.lock().unwrap().panicked, "a pool worker's share of the step panicked");
    }
}

impl Drop for Pool {
    fn drop(&mut self) {
        self.state.0.lock().unwrap().quit = true;
        self.state.1.notify_all();
        for w in self.workers.drain(..) {
            let _ = w.join();
        }
    }
}

/// N fights stepped together (the pool world's set of pairs): rows and masks are written into the caller's arrays,
/// agent 2k and 2k+1 the pair k's sides.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    pub fn new(pairs: usize, seed: i64, kits: &[i8], cfg: Cfg, threads: usize) -> Kernel {
        let fights: Vec<Fight> = (0..pairs).map(|k| Fight::new(seed, k as i64, [kits[2 * k], kits[2 * k + 1]], cfg)).collect();
        Kernel { fights, threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)) }
    }

    /// `f` on every pair with its rows and masks, its two results handed to `sink` by the thread that made them.
    fn each<F: Fn(&mut Fight, &mut [f32], &mut [i8], &mut [Out], usize) + Sync, S: Fn(usize, &[Out; 2]) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], f: F, sink: S) {
        let n = self.fights.len();
        let one = |fight: &mut Fight, row: &mut [f32], mask: &mut [i8], k: usize| {
            let mut out = [Out::default(); 2];
            f(fight, row, mask, &mut out, k);
            sink(k, &out);
        };
        let Some(pool) = self.pool.as_ref().filter(|_| n >= 64) else {
            for (k, (fight, (row, mask))) in self.fights.iter_mut().zip(rows.chunks_mut(2 * ROW).zip(masks.chunks_mut(2 * MASKS))).enumerate() {
                one(fight, row, mask, k);
            }
            return;
        };
        // small parts taken as a thread comes free: the host's cores are of two speeds, and equal shares waited on the slow ones
        let per = (n / (self.threads * 16)).clamp(8, 256);
        let parts = Mutex::new(self.fights.chunks_mut(per).zip(rows.chunks_mut(per * 2 * ROW).zip(masks.chunks_mut(per * 2 * MASKS))).enumerate());
        pool.run(&|| loop {
            let Some((c, (fights, (rows, masks)))) = parts.lock().unwrap().next() else { break };
            for (k, (fight, (row, mask))) in fights.iter_mut().zip(rows.chunks_mut(2 * ROW).zip(masks.chunks_mut(2 * MASKS))).enumerate() {
                one(fight, row, mask, c * per + k);
            }
        });
    }

    /// env_reset: every pair's first episode and its first rows; agent a's results to `sink(pair, results)`. Each side's
    /// restore counters (stats, special energy) start as a world's logins leave them, one login two ticks after another:
    /// agent a of n has run 2(n - a) ticks, so a pair's first side restores two ticks before its second (rsk_restore puts
    /// a world's own in their place). Drawn anywhere in their cycles instead, each side apart, the PvP specialist's win
    /// rate against the maxed main was 0.44 to the world's 0.55.
    pub fn reset_to<S: Fn(usize, &[Out; 2]) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: S) {
        let n = 2 * self.fights.len() as i32;
        self.each(rows, masks, |fight, row, mask, out, k| {
            fight.reset(row, mask, out);
            for (i, p) in fight.p.iter_mut().enumerate() {
                let c = 2 * (n - 2 * k as i32 - i as i32);
                (p.restore, p.spec_restore) = (c % 101, c % 51);
            }
        }, sink);
    }

    /// env_step's batched form with ticks 1: `acts` holds nine heads an agent; a pair whose first head is negative
    /// starts over in place (an act of null), its rows the new episode's first.
    pub fn step_to<S: Fn(usize, &[Out; 2]) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: S) {
        self.each(rows, masks, |fight, row, mask, out, k| {
            let h = HEADS.len();
            let a = &acts[k * 2 * h..(k + 1) * 2 * h];
            if a[0] < 0 {
                fight.restart(row, mask, out);
            } else {
                fight.step([&a[..h], &a[h..]], row, mask, out);
            }
        }, sink);
    }

    pub fn reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let to = Outs(outs.as_mut_ptr());
        self.reset_to(rows, masks, |k, o| unsafe { to.put(k, o) });
    }

    pub fn step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let to = Outs(outs.as_mut_ptr());
        self.step_to(acts, rows, masks, |k, o| unsafe { to.put(k, o) });
    }
}

/// The caller's results, written a pair at a time by whichever thread stepped it (no two write one pair).
struct Outs(*mut Out);
unsafe impl Sync for Outs {}
impl Outs {
    unsafe fn put(&self, pair: usize, o: &[Out; 2]) {
        std::ptr::copy_nonoverlapping(o.as_ptr(), self.0.add(2 * pair), 2);
    }
}

#[cfg(test)]
mod tests {
    use super::Pool;
    use std::sync::atomic::{AtomicUsize, Ordering};

    #[test]
    fn a_worker_panic_is_the_callers_and_the_pool_runs_on() {
        let pool = Pool::new(3);
        let caller = std::thread::current().id();
        let entered = AtomicUsize::new(0);
        let failed = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            pool.run(&|| {
                if std::thread::current().id() == caller {
                    while entered.load(Ordering::SeqCst) == 0 {
                        std::hint::spin_loop(); // the caller's share outlasts a worker's start
                    }
                } else {
                    entered.fetch_add(1, Ordering::SeqCst);
                    panic!("a worker's share fails");
                }
            })
        }));
        assert!(failed.is_err(), "the worker's panic reaches the caller");
        let ran = AtomicUsize::new(0);
        pool.run(&|| {
            ran.fetch_add(1, Ordering::SeqCst);
        });
        assert!(ran.load(Ordering::SeqCst) >= 1, "the next turn runs: no worker is left holding the last");
    }
}
