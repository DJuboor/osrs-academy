//! The fights of the world's RL tasks (server/src/main/platform/rl) ported to run beside the network: thousands of
//! fights stepped a call, no world, no HTTP. One module a fight kind; `formulas` and `rng` are shared. The engine is
//! the judge: tests/golden holds what its own test (KernelGoldenTest) plays and computes, and tests/golden.rs replays it.

pub mod boss;
pub mod build;
pub mod caves;
pub mod chaos;
pub mod corp;
pub mod data;
pub mod dks;
pub mod duel;
pub use duel::bounty;
pub use duel::wild;
pub use duel::fog;
pub use duel::pit;
pub use duel::castlewars;
pub use duel::clanwars;
pub use duel::stealingcreation;
pub mod floor;
pub mod formulas;
pub mod gwd;
pub mod jad;
pub mod kbd;
pub mod kits;
pub mod kk;
pub mod kq;
pub mod loadout;
pub mod mole;
pub mod path;
pub mod pvm;
pub mod rng;
pub mod roles;
pub mod scripted;
pub mod six;
pub mod stage;
pub mod tape;
pub mod team;
pub mod seat;
pub mod titan;
pub mod zuk;

use duel::{Cfg, Kernel, Out, INFO, MASKS, ROW};

/// The C side, for ctypes (rl/rs_rl/kernel.py). Arrays are the caller's: rows n x ROW float32, masks n x MASKS int8,
/// rewards n float64, terminated and truncated n uint8, info n x INFO float32, n twice the pairs.
#[no_mangle]
pub unsafe extern "C" fn rsk_new(pairs: usize, seed: i64, kits: *const i8, attack_speed: f64, engage: i32, rune_saving: f64, threads: usize) -> *mut Kernel {
    let kits = std::slice::from_raw_parts(kits, 2 * pairs);
    Box::into_raw(Box::new(Kernel::new(pairs, seed, kits, Cfg { attack_speed, engage: engage != 0, rune_saving, ..Cfg::default() }, threads)))
}

/// env_reset's `scripted`, an int32 an agent, before the reset: -1 for a side its acts play, else scripted::entry's
/// role | competence << 3 | maxed << 6 (7: drawn each episode) for one the kernel plays as a Duel Arena bot.
#[no_mangle]
pub unsafe extern "C" fn rsk_scripted(k: *mut Kernel, entries: *const i32) {
    let k = &mut *k;
    for (a, &e) in std::slice::from_raw_parts(entries, 2 * k.fights.len()).iter().enumerate() {
        k.fights[a / 2].p[a % 2].scripted = e;
    }
}

/// A drill's start for every pair, before the reset (the kernel's own: the engine's duel has no such options): each
/// side's hitpoints and prayer as a share of its own (0: full), the second side with no food, its hits scaled (1: as rolled).
#[no_mangle]
pub unsafe extern "C" fn rsk_drill(k: *mut Kernel, hp0: f64, hp1: f64, prayer0: f64, prayer1: f64, no_food: i32, hit_scale: f64) {
    for f in (*k).fights.iter_mut() {
        (f.cfg.hp, f.cfg.prayer, f.cfg.no_food, f.cfg.hit_scale) = ([hp0, hp1], [prayer0, prayer1], no_food != 0, hit_scale);
    }
}

/// R31: env_reset's venge for every pair, before the reset: the venge head open (0 shut).
#[no_mangle]
pub unsafe extern "C" fn rsk_venge(k: *mut Kernel, on: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.venge = on != 0;
    }
}

/// R33: env_reset's clicks for every pair, before the reset: each side's budget a tick, `lo` every fight, or with
/// `drawn` lo..=hi drawn per fight and side from the pair's generator; lo 0: no budget.
#[no_mangle]
pub unsafe extern "C" fn rsk_clicks(k: *mut Kernel, lo: i32, hi: i32, drawn: i32) {
    for f in (*k).fights.iter_mut() {
        (f.cfg.clicks, f.cfg.clicks_drawn) = ((lo, hi), drawn != 0);
    }
}

/// R30 (d)'s options for every pair, before the reset (env_reset's tank and stack): attack 4 (tank) open, and attack 5
/// (the ranged set's special) and melee 6 (the granite maul's twice in one tick) open; 0 shut.
#[no_mangle]
pub unsafe extern "C" fn rsk_options(k: *mut Kernel, tank: i32, stack: i32) {
    for f in (*k).fights.iter_mut() {
        (f.cfg.tank, f.cfg.stack) = (tank != 0, stack != 0);
    }
}

/// env_reset's arms for every pair, before the reset: melee 7-29, mage 3-15 and attack 5 open (duel::Cfg.arms);
/// 0 shuts them.
#[no_mangle]
pub unsafe extern "C" fn rsk_arms(k: *mut Kernel, on: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.arms = on != 0;
    }
}

/// How every pair's sides with no kit of their own are drawn, before the reset (duel::gear: 0 the table's four,
/// 1 the wide draw, 2 the held-out draw, 3 a Duel Arena bot's dress).
#[no_mangle]
pub unsafe extern "C" fn rsk_gear(k: *mut Kernel, mode: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.gear = mode as u8;
    }
}

/// Agent `a` fixed to a loadout (duel::gear's text, NUL-terminated), before the reset; 0 when the text is no
/// loadout (nothing set), else 1.
#[no_mangle]
pub unsafe extern "C" fn rsk_loadout(k: *mut Kernel, a: usize, text: *const std::ffi::c_char) -> i32 {
    let Some(b) = std::ffi::CStr::from_ptr(text).to_str().ok().and_then(duel::gear::parse) else { return 0 };
    let k = &mut *k;
    k.fights[a / 2].p[a % 2].loadout = Some(b);
    1
}

/// Kit `kit` of the kernel's kits (duel::kit; a tier down with `down`) as its loadout text (Build::text) into `buf`, at
/// most `cap` bytes and NUL-terminated: the text's length, 0 for no such kit or no room.
#[no_mangle]
pub unsafe extern "C" fn rsk_kit_text(kit: i32, down: i32, buf: *mut u8, cap: usize) -> usize {
    if !(0..duel::NKITS as i32).contains(&kit) || duel::KIT_NAMES[kit as usize].is_empty() {
        return 0;
    }
    let b = duel::kit(kit as u8);
    let text = if down != 0 { b.tiered() } else { b }.text();
    if text.len() + 1 > cap {
        return 0;
    }
    std::ptr::copy_nonoverlapping(text.as_ptr(), buf, text.len());
    *buf.add(text.len()) = 0;
    text.len()
}

/// The wall's tiers (rs_rl.arena TIER_KNOBS): agent `a` fixed to mixed kit `kit` (0-3) as tier `levels` and `down` make it
/// (Build::tier: each trained stat that many lower, held at its floor; a tier down), with its own click budget a tick
/// (`clicks`: 0 none, -1 env_reset's for every side), before the reset; 0 for a kit not 0-3, else 1.
#[no_mangle]
pub unsafe extern "C" fn rsk_tier(k: *mut Kernel, a: usize, kit: i32, levels: i32, down: i32, clicks: i32) -> i32 {
    if !(0..4).contains(&kit) {
        return 0;
    }
    let k = &mut *k;
    let f = &mut k.fights[a / 2];
    f.p[a % 2].loadout = Some(duel::kit(kit as u8).tier(levels, down != 0));
    f.cfg.clicks_side[a % 2] = clicks;
    1
}

/// R24's drill for every pair, before the reset: the second side starts each fight frozen for `ticks` (0 off).
#[no_mangle]
pub unsafe extern "C" fn rsk_drill_frozen(k: *mut Kernel, ticks: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.frozen = ticks;
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsk_free(k: *mut Kernel) {
    drop(Box::from_raw(k));
}

#[no_mangle]
pub extern "C" fn rsk_row() -> usize {
    ROW
}
#[no_mangle]
pub extern "C" fn rsk_masks() -> usize {
    MASKS
}
#[no_mangle]
pub extern "C" fn rsk_info() -> usize {
    INFO
}

/// Each agent's restore counters (stats, special energy), two int32 an agent: what a world's login left running
/// (env_reset's info.rolls), for replaying its fights.
#[no_mangle]
pub unsafe extern "C" fn rsk_restore(k: *mut Kernel, counters: *const i32) {
    let k = &mut *k;
    for (a, c) in std::slice::from_raw_parts(counters, 4 * k.fights.len()).chunks(2).enumerate() {
        let p = &mut k.fights[a / 2].p[a % 2];
        (p.restore, p.spec_restore) = (c[0], c[1]);
    }
}

/// A `*_step`'s acts: the caller's array of `len` int32 (`acts_len`, as the caller counted them), refused unless it is
/// the `want` the kernel reads, so a width from another task's heads stops the call instead of reading past the array.
unsafe fn acts_in<'a>(acts: *const i32, len: usize, want: usize) -> &'a [i32] {
    assert_eq!(len, want, "acts: {len} int32 given, the kernel reads {want}");
    std::slice::from_raw_parts(acts, len)
}

/// The caller's result arrays, written a pair at a time by the thread that stepped it (no two write one pair).
struct Sink {
    rewards: *mut f64,
    terminated: *mut u8,
    truncated: *mut u8,
    info: *mut f32,
    /// the info floats an agent's row holds: the duel's INFO, a minigame's own (its first so many of a step's)
    width: usize,
}
unsafe impl Sync for Sink {}

impl Sink {
    unsafe fn put(&self, pair: usize, outs: &[Out; 2]) {
        for (i, o) in outs.iter().enumerate() {
            let k = 2 * pair + i;
            *self.rewards.add(k) = o.reward;
            *self.terminated.add(k) = o.terminated as u8;
            *self.truncated.add(k) = o.truncated as u8;
            std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.info.add(k * self.width), self.width);
        }
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsk_reset(k: *mut Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: INFO };
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * ROW), std::slice::from_raw_parts_mut(masks, n * MASKS), |pair, outs| to.put(pair, outs));
}

/// `acts`: n x duel::HEADS.len() int32; a pair whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsk_step(k: *mut Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: INFO };
    k.step_to(acts_in(acts, acts_len, n * duel::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * ROW), std::slice::from_raw_parts_mut(masks, n * MASKS), |pair, outs| to.put(pair, outs));
}

// ---- Fist of Guthix (fog::Kernel): a match a pair ----

/// Arrays as for the duel with fog's sizes: rows n x fog::ROW float32, masks n x fog::MASKS int8, info n x fog::INFO;
/// kits 2 x pairs (-1 drawn), attack_speed the world's dial.
#[no_mangle]
pub unsafe extern "C" fn rsf_new(pairs: usize, seed: i64, kits: *const i8, attack_speed: f64, threads: usize) -> *mut fog::Kernel {
    let kits = std::slice::from_raw_parts(kits, 2 * pairs);
    Box::into_raw(Box::new(fog::Kernel::new(pairs, seed, kits, Cfg { attack_speed, ..Cfg::default() }, threads)))
}
/// The fog drill every match starts from at its next reset or restart (Cfg.fog_drill; 0 the game's start).
#[no_mangle]
pub unsafe extern "C" fn rsf_drill(k: *mut fog::Kernel, drill: u8) {
    for f in (*k).fights.iter_mut() {
        f.cfg.fog_drill = drill;
    }
}
#[no_mangle]
pub unsafe extern "C" fn rsf_free(k: *mut fog::Kernel) {
    drop(Box::from_raw(k));
}
/// fog::ROW, fog::MASKS, fog::INFO into `out`.
#[no_mangle]
pub unsafe extern "C" fn rsf_sizes(out: *mut usize) {
    (*out, *out.add(1), *out.add(2)) = (fog::ROW, fog::MASKS, fog::INFO);
}
#[no_mangle]
pub unsafe extern "C" fn rsf_reset(k: *mut fog::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: fog::INFO };
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * fog::ROW), std::slice::from_raw_parts_mut(masks, n * fog::MASKS), |pair, outs| to.put(pair, outs));
}
/// `acts`: n x 6 int32; a pair whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsf_step(k: *mut fog::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: fog::INFO };
    k.step_to(acts_in(acts, acts_len, n * 6), std::slice::from_raw_parts_mut(rows, n * fog::ROW), std::slice::from_raw_parts_mut(masks, n * fog::MASKS), |pair, outs| to.put(pair, outs));
}

// ---- Bounty Hunter (bounty::Kernel): an episode a pair ----

/// Arrays as for the duel with bounty's sizes: rows n x bounty::ROW float32, masks n x bounty::MASKS int8, info n x
/// bounty::INFO; kits 2 x pairs (-1 drawn), attack_speed the world's dial.
#[no_mangle]
pub unsafe extern "C" fn rsh_new(pairs: usize, seed: i64, kits: *const i8, attack_speed: f64, threads: usize) -> *mut bounty::Kernel {
    let kits = std::slice::from_raw_parts(kits, 2 * pairs);
    Box::into_raw(Box::new(bounty::Kernel::new(pairs, seed, kits, Cfg { attack_speed, ..Cfg::default() }, threads)))
}
/// The prices every pair's deaths take from its next reset or restart: the league's (1: the pool and live worlds',
/// what a run trains on) or the test world's (0: the golden files').
#[no_mangle]
pub unsafe extern "C" fn rsh_league(k: *mut bounty::Kernel, league: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.league = league != 0;
    }
}
/// The pay every pair's episodes take from now: the run's (1: an exit a loss, a death's gp as the share of the loser's
/// carried value lost) or the engine's (0: the golden files' and a world's).
#[no_mangle]
pub unsafe extern "C" fn rsh_pay(k: *mut bounty::Kernel, run: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.bounty_run_pay = run != 0;
    }
}
#[no_mangle]
pub unsafe extern "C" fn rsh_free(k: *mut bounty::Kernel) {
    drop(Box::from_raw(k));
}
/// bounty::ROW, bounty::MASKS, bounty::INFO into `out`.
#[no_mangle]
pub unsafe extern "C" fn rsh_sizes(out: *mut usize) {
    (*out, *out.add(1), *out.add(2)) = (bounty::ROW, bounty::MASKS, bounty::INFO);
}
#[no_mangle]
pub unsafe extern "C" fn rsh_reset(k: *mut bounty::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: bounty::INFO };
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * bounty::ROW), std::slice::from_raw_parts_mut(masks, n * bounty::MASKS), |pair, outs| to.put(pair, outs));
}
/// `acts`: n x 9 int32; a pair whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsh_step(k: *mut bounty::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: bounty::INFO };
    k.step_to(acts_in(acts, acts_len, n * 9), std::slice::from_raw_parts_mut(rows, n * bounty::ROW), std::slice::from_raw_parts_mut(masks, n * bounty::MASKS), |pair, outs| to.put(pair, outs));
}

// ---- the TzHaar Fight Pit (pit::Kernel, R21): a round of `seats` sides ----

/// Arrays as for the duel with the pit's sizes: rows n x pit::ROW float32, masks n x pit::MASKS int8, info n x
/// pit::INFO, n = rounds x seats (agent k * seats + i round k's seat i); kits one an agent (-1 drawn).
#[no_mangle]
pub unsafe extern "C" fn rpt_new(rounds: usize, seats: usize, seed: i64, kits: *const i8, attack_speed: f64, threads: usize) -> *mut pit::Kernel {
    let kits = std::slice::from_raw_parts(kits, rounds * seats);
    Box::into_raw(Box::new(pit::Kernel::new(rounds, seats, seed, kits, Cfg { attack_speed, ..Cfg::default() }, threads)))
}
#[no_mangle]
pub unsafe extern "C" fn rpt_free(k: *mut pit::Kernel) {
    drop(Box::from_raw(k));
}
/// pit::ROW, pit::MASKS, pit::INFO into `out`.
#[no_mangle]
pub unsafe extern "C" fn rpt_sizes(out: *mut usize) {
    (*out, *out.add(1), *out.add(2)) = (pit::ROW, pit::MASKS, pit::INFO);
}
unsafe fn pit_outs(outs: &[Out], rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    for (k, o) in outs.iter().enumerate() {
        *rewards.add(k) = o.reward;
        *terminated.add(k) = o.terminated as u8;
        *truncated.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), info.add(k * pit::INFO), pit::INFO);
    }
}
#[no_mangle]
pub unsafe extern "C" fn rpt_reset(k: *mut pit::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.reset(std::slice::from_raw_parts_mut(rows, n * pit::ROW), std::slice::from_raw_parts_mut(masks, n * pit::MASKS), &mut outs);
    pit_outs(&outs, rewards, terminated, truncated, info);
}
/// `acts`: n x 9 int32; a round whose first seat's first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rpt_step(k: *mut pit::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.step(acts_in(acts, acts_len, n * pit::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * pit::ROW), std::slice::from_raw_parts_mut(masks, n * pit::MASKS), &mut outs);
    pit_outs(&outs, rewards, terminated, truncated, info);
}

// ---- Clan Wars (clanwars::Kernel): a war of `seats` sides, seats alternating the challenger's clan and the challenged ----

/// Arrays as for the pit with Clan Wars' sizes: rows n x clanwars::ROW float32, masks n x clanwars::MASKS int8, info n x
/// clanwars::INFO, n = wars x seats (agent k * seats + i war k's seat i); kits one an agent (-1 drawn).
#[no_mangle]
pub unsafe extern "C" fn rcl_new(wars: usize, seats: usize, seed: i64, kits: *const i8, attack_speed: f64, threads: usize) -> *mut clanwars::Kernel {
    let kits = std::slice::from_raw_parts(kits, wars * seats);
    Box::into_raw(Box::new(clanwars::Kernel::new(wars, seats, seed, kits, Cfg { attack_speed, ..Cfg::default() }, threads)))
}
#[no_mangle]
pub unsafe extern "C" fn rcl_free(k: *mut clanwars::Kernel) {
    drop(Box::from_raw(k));
}
/// clanwars::ROW, clanwars::MASKS, clanwars::INFO into `out`.
#[no_mangle]
pub unsafe extern "C" fn rcl_sizes(out: *mut usize) {
    (*out, *out.add(1), *out.add(2)) = (clanwars::ROW, clanwars::MASKS, clanwars::INFO);
}
#[no_mangle]
pub unsafe extern "C" fn rcl_reset(k: *mut clanwars::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.reset(std::slice::from_raw_parts_mut(rows, n * clanwars::ROW), std::slice::from_raw_parts_mut(masks, n * clanwars::MASKS), &mut outs);
    pit_outs(&outs, rewards, terminated, truncated, info);
}
/// `acts`: n x 9 int32; a war whose first seat's first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rcl_step(k: *mut clanwars::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.step(acts_in(acts, acts_len, n * clanwars::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * clanwars::ROW), std::slice::from_raw_parts_mut(masks, n * clanwars::MASKS), &mut outs);
    pit_outs(&outs, rewards, terminated, truncated, info);
}

// ---- Castle Wars (castlewars::Kernel, R21): a game of `seats` sides, seats alternating Saradomin and Zamorak ----

/// Arrays as for the Fight Pit with Castle Wars' sizes: rows n x castlewars::ROW float32, masks n x castlewars::MASKS
/// int8, info n x castlewars::INFO, n = games x seats; kits one an agent (-1 drawn); roles one an agent (R21: a role of
/// castlewars::roles(), -1 each game's rosters drawn, -2 none); game_ticks the game's clock.
#[no_mangle]
pub unsafe extern "C" fn rcw_new(games: usize, seats: usize, seed: i64, kits: *const i8, roles: *const i8, attack_speed: f64, game_ticks: i32, threads: usize) -> *mut castlewars::Kernel {
    let kits = std::slice::from_raw_parts(kits, games * seats);
    let roles = std::slice::from_raw_parts(roles, games * seats);
    Box::into_raw(Box::new(castlewars::Kernel::new(games, seats, seed, kits, roles, Cfg { attack_speed, ..Cfg::default() }, game_ticks, threads)))
}
#[no_mangle]
pub unsafe extern "C" fn rcw_free(k: *mut castlewars::Kernel) {
    drop(Box::from_raw(k));
}
/// R21: the role drill (castlewars::DRILLS' index; 0 the game's own start) every game starts from at its next reset or restart.
#[no_mangle]
pub unsafe extern "C" fn rcw_drill(k: *mut castlewars::Kernel, drill: u8) {
    for f in (*k).fights.iter_mut() {
        f.cw_drill(drill);
    }
}
/// R21's eval by role: each agent's deeds this game (castlewars::TALLY) and its role, into `out` (agents x (TALLY + 1) int32).
#[no_mangle]
pub unsafe extern "C" fn rcw_tally(k: *mut castlewars::Kernel, out: *mut i32) {
    let k = &*k;
    let n = k.fights.len() * k.seats * (castlewars::TALLY.len() + 1);
    k.tally(std::slice::from_raw_parts_mut(out, n));
}
/// castlewars::ROW, castlewars::MASKS, castlewars::INFO into `out`.
#[no_mangle]
pub unsafe extern "C" fn rcw_sizes(out: *mut usize) {
    (*out, *out.add(1), *out.add(2)) = (castlewars::ROW, castlewars::MASKS, castlewars::INFO);
}
#[no_mangle]
pub unsafe extern "C" fn rcw_reset(k: *mut castlewars::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.reset(std::slice::from_raw_parts_mut(rows, n * castlewars::ROW), std::slice::from_raw_parts_mut(masks, n * castlewars::MASKS), &mut outs);
    pit_outs(&outs, rewards, terminated, truncated, info);
}
/// `acts`: n x 10 int32; a game whose first seat's first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rcw_step(k: *mut castlewars::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.step(acts_in(acts, acts_len, n * castlewars::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * castlewars::ROW), std::slice::from_raw_parts_mut(masks, n * castlewars::MASKS), &mut outs);
    pit_outs(&outs, rewards, terminated, truncated, info);
}

// ---- Stealing Creation (stealingcreation::Kernel, R21): a game of `seats` sides, the first half blue ----

/// Arrays as for the pit with Stealing Creation's sizes: rows n x stealingcreation::ROW float32, masks n x
/// stealingcreation::MASKS int8, info n x stealingcreation::INFO, n = games x seats; kits one an agent (-1 drawn); roles
/// one an agent (R21: a role of stealingcreation::roles(), -1 each game's rosters drawn, -2 none); ticks each game's clock
/// (0: its own 20 minutes).
#[no_mangle]
pub unsafe extern "C" fn rstc_new(games: usize, seats: usize, seed: i64, kits: *const i8, roles: *const i8, attack_speed: f64, ticks: i32, threads: usize) -> *mut stealingcreation::Kernel {
    let kits = std::slice::from_raw_parts(kits, games * seats);
    let roles = std::slice::from_raw_parts(roles, games * seats);
    Box::into_raw(Box::new(stealingcreation::Kernel::new(games, seats, seed, kits, roles, Cfg { attack_speed, ..Cfg::default() }, ticks, threads)))
}
#[no_mangle]
pub unsafe extern "C" fn rstc_free(k: *mut stealingcreation::Kernel) {
    drop(Box::from_raw(k));
}
/// R21: the role drill (stealingcreation::DRILLS' index; 0 the game's own start) every game starts from at its next reset or restart.
#[no_mangle]
pub unsafe extern "C" fn rstc_drill(k: *mut stealingcreation::Kernel, drill: u8) {
    (*k).drill(drill);
}
/// The seats the kernel plays itself as the live world's bots (stealingcreation::scripted), one int8 an agent (0: its
/// acts play it), from the next reset or restart.
#[no_mangle]
pub unsafe extern "C" fn rstc_scripted(k: *mut stealingcreation::Kernel, flags: *const i8) {
    let k = &mut *k;
    let n = k.fights.len() * k.seats;
    k.scripted(std::slice::from_raw_parts(flags, n));
}
/// R21's eval by role: each agent's deeds this game (stealingcreation::TALLY) and its role, into `out` (agents x (TALLY + 1) int32).
#[no_mangle]
pub unsafe extern "C" fn rstc_tally(k: *mut stealingcreation::Kernel, out: *mut i32) {
    let k = &*k;
    let n = k.fights.len() * k.seats * (stealingcreation::TALLY.len() + 1);
    k.tally(std::slice::from_raw_parts_mut(out, n));
}
/// stealingcreation::ROW, MASKS, INFO into `out`.
#[no_mangle]
pub unsafe extern "C" fn rstc_sizes(out: *mut usize) {
    (*out, *out.add(1), *out.add(2)) = (stealingcreation::ROW, stealingcreation::MASKS, stealingcreation::INFO);
}
unsafe fn sc_outs(outs: &[Out], rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    for (k, o) in outs.iter().enumerate() {
        *rewards.add(k) = o.reward;
        *terminated.add(k) = o.terminated as u8;
        *truncated.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), info.add(k * stealingcreation::INFO), stealingcreation::INFO);
    }
}
#[no_mangle]
pub unsafe extern "C" fn rstc_reset(k: *mut stealingcreation::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.reset(std::slice::from_raw_parts_mut(rows, n * stealingcreation::ROW), std::slice::from_raw_parts_mut(masks, n * stealingcreation::MASKS), &mut outs);
    sc_outs(&outs, rewards, terminated, truncated, info);
}
/// `acts`: n x 6 int32; a game whose first seat's first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rstc_step(k: *mut stealingcreation::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.seats * k.fights.len();
    let mut outs = vec![Out::default(); n];
    k.step(acts_in(acts, acts_len, n * stealingcreation::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * stealingcreation::ROW), std::slice::from_raw_parts_mut(masks, n * stealingcreation::MASKS), &mut outs);
    sc_outs(&outs, rewards, terminated, truncated, info);
}

// ---- the Wilderness (wild::Kernel, R32): an episode a pair ----

/// Arrays as for the duel with wild's sizes: rows n x wild::ROW float32, masks n x wild::MASKS int8, info n x
/// wild::INFO; kits 2 x pairs (-1 drawn), attack_speed the world's dial.
#[no_mangle]
pub unsafe extern "C" fn rsw_new(pairs: usize, seed: i64, kits: *const i8, attack_speed: f64, threads: usize) -> *mut wild::Kernel {
    let kits = std::slice::from_raw_parts(kits, 2 * pairs);
    Box::into_raw(Box::new(wild::Kernel::new(pairs, seed, kits, Cfg { attack_speed, ..Cfg::default() }, threads)))
}
/// The prices every pair's deaths take from its next reset or restart: the league's (1: the pool and live worlds',
/// what a run trains on) or the test world's (0: the golden files').
#[no_mangle]
pub unsafe extern "C" fn rsw_league(k: *mut wild::Kernel, league: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.league = league != 0;
    }
}
/// The pay every pair's episodes take from now: the run's (1: an escape a loss, a death's gp as the share of the loser's
/// carried value lost) or the engine's (0: the golden files' and a world's).
#[no_mangle]
pub unsafe extern "C" fn rsw_pay(k: *mut wild::Kernel, run: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.bounty_run_pay = run != 0;
    }
}
/// R35: the drill every pair's episodes start from at its next reset or restart (wild::DRILLS' index; 0 the game's start).
#[no_mangle]
pub unsafe extern "C" fn rsw_drill(k: *mut wild::Kernel, drill: u8) {
    for f in (*k).fights.iter_mut() {
        wild::set_drill(f, drill);
    }
}
#[no_mangle]
pub unsafe extern "C" fn rsw_free(k: *mut wild::Kernel) {
    drop(Box::from_raw(k));
}
/// wild::ROW, wild::MASKS, wild::INFO into `out`.
#[no_mangle]
pub unsafe extern "C" fn rsw_sizes(out: *mut usize) {
    (*out, *out.add(1), *out.add(2)) = (wild::ROW, wild::MASKS, wild::INFO);
}
#[no_mangle]
pub unsafe extern "C" fn rsw_reset(k: *mut wild::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: wild::INFO };
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * wild::ROW), std::slice::from_raw_parts_mut(masks, n * wild::MASKS), |pair, outs| to.put(pair, outs));
}
/// `acts`: n x 9 int32; a pair whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsw_step(k: *mut wild::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = 2 * k.fights.len();
    let to = Sink { rewards, terminated, truncated, info, width: wild::INFO };
    k.step_to(acts_in(acts, acts_len, n * 9), std::slice::from_raw_parts_mut(rows, n * wild::ROW), std::slice::from_raw_parts_mut(masks, n * wild::MASKS), |pair, outs| to.put(pair, outs));
}

// ---- TzTok-Jad (jad::Kernel): a cave a row ----

/// Arrays as for the duel, n the caves: rows n x jad::ROW float32, masks n x jad::MASKS int8, info n x jad::INFO;
/// attack_speed and bolt_effects the world's dials.
#[no_mangle]
pub unsafe extern "C" fn rsj_new(n: usize, seed: i64, attack_speed: f64, bolt_effects: f64, threads: usize) -> *mut jad::Kernel {
    Box::into_raw(Box::new(jad::Kernel::new(n, seed, jad::Cfg { attack_speed, bolt_effects, ..jad::Cfg::default() }, threads)))
}

/// A drill's start for every cave, before the reset: the player's hitpoints and prayer as a share of its own taken
/// off (0: full), Jad and his healers' hits scaled (1: as rolled), Jad's hitpoints as a share taken off (0: full).
#[no_mangle]
pub unsafe extern "C" fn rsj_drill(k: *mut jad::Kernel, hp: f64, prayer: f64, hit_scale: f64, jad_hp: f64) {
    for f in (*k).fights.iter_mut() {
        (f.cfg.hp, f.cfg.prayer, f.cfg.hit_scale, f.cfg.jad_hp) = (hp, prayer, hit_scale, jad_hp);
    }
}

/// env_reset's tiles (R30) for every cave, before the reset: the tile head open (0 keeps it shut, as every run before it).
#[no_mangle]
pub unsafe extern "C" fn rsj_tiles(k: *mut jad::Kernel, on: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.tiles = on != 0;
    }
}

/// env_reset's tiles (R30) for every cave of the whole Fight Cave's kernel, as rsj_tiles.
#[no_mangle]
pub unsafe extern "C" fn rsc_tiles(k: *mut caves::Kernel, on: i32) {
    for f in (*k).fights.iter_mut() {
        f.cfg.tiles = on != 0;
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsj_free(k: *mut jad::Kernel) {
    drop(Box::from_raw(k));
}

/// The row, mask and info widths, into three size_t.
#[no_mangle]
pub unsafe extern "C" fn rsj_sizes(out: *mut usize) {
    std::ptr::copy_nonoverlapping([jad::ROW, jad::MASKS, jad::INFO].as_ptr(), out, 3);
}

struct JadSink(*mut f64, *mut u8, *mut u8, *mut f32);
unsafe impl Sync for JadSink {}
impl JadSink {
    unsafe fn put(&self, k: usize, o: &jad::Out) {
        *self.0.add(k) = o.reward;
        *self.1.add(k) = o.terminated as u8;
        *self.2.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.3.add(k * jad::INFO), jad::INFO);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsj_reset(k: *mut jad::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = JadSink(rewards, terminated, truncated, info);
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * jad::ROW), std::slice::from_raw_parts_mut(masks, n * jad::MASKS), |c, o| to.put(c, o));
}

/// `acts`: n x 5 int32; a cave whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsj_step(k: *mut jad::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = JadSink(rewards, terminated, truncated, info);
    k.step_to(acts_in(acts, acts_len, n * jad::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * jad::ROW), std::slice::from_raw_parts_mut(masks, n * jad::MASKS), |c, o| to.put(c, o));
}

// ---- TzKal-Zuk (zuk::Kernel, pvm_inferno's zuk): an arena a row ----

/// Arrays as for Jad, n the arenas: rows n x zuk::ROW float32, masks n x zuk::MASKS int8, info n x zuk::INFO;
/// attack_speed and bolt_effects the world's dials.
#[no_mangle]
pub unsafe extern "C" fn rsz_new(n: usize, seed: i64, attack_speed: f64, bolt_effects: f64, threads: usize) -> *mut zuk::Kernel {
    Box::into_raw(Box::new(zuk::Kernel::new(n, seed, zuk::Cfg { attack_speed, bolt_effects, ..zuk::Cfg::default() }, threads)))
}

/// The task from each arena's next episode: the wave the run starts at (69 the zuk task's Zuk alone, else the inferno
/// task's whole run from there) and the episode's budget in ticks.
#[no_mangle]
pub unsafe extern "C" fn rsz_task(k: *mut zuk::Kernel, wave: i32, budget: i32) {
    for f in (*k).fights.iter_mut() {
        (f.cfg.wave, f.cfg.budget) = (wave.clamp(1, 69), budget);
    }
}

/// The inferno run's training start from each arena's next episode: a wave drawn evenly from the task's wave to `hi`
/// (zuk::Fight::wave_hi; at or under the task's wave, no draw).
#[no_mangle]
pub unsafe extern "C" fn rsz_wave_hi(k: *mut zuk::Kernel, hi: i32) {
    for f in (*k).fights.iter_mut() {
        f.wave_hi = hi;
    }
}

/// The training starts (zuk::Fight::start_in) from each arena's next episode: the shares begun in the glyph's cover, in
/// Jad's phase and with a set up, and of those last two the share whose monsters start weakened.
#[no_mangle]
pub unsafe extern "C" fn rsz_starts(k: *mut zuk::Kernel, cover: f64, late: f64, set: f64, weak: f64) {
    for f in (*k).fights.iter_mut() {
        (f.cover, f.late, f.set, f.weak) = (cover, late, set, weak);
    }
}

/// Arena `f` fixed to a loadout (duel::gear's text, NUL-terminated) over its episodes, before the reset; 0 when the text
/// is none (nothing set), else 1.
#[no_mangle]
pub unsafe extern "C" fn rsz_kit(k: *mut zuk::Kernel, f: usize, text: *const std::ffi::c_char) -> i32 {
    let Some(lo) = std::ffi::CStr::from_ptr(text).to_str().ok().and_then(loadout::Loadout::parse) else { return 0 };
    (&mut (*k).fights)[f].kit = Some(std::sync::Arc::new(lo));
    1
}

/// The pool of loadouts (texts a line each, a blank line between brackets, NUL-terminated) every arena with none of its own draws one from at each episode;
/// its size, or a text that is none by its place: -1 the first.
#[no_mangle]
pub unsafe extern "C" fn rsz_pool(k: *mut zuk::Kernel, texts: *const std::ffi::c_char) -> i32 {
    match loadout::Deck::parse(std::ffi::CStr::from_ptr(texts).to_str().unwrap_or("?")) {
        Ok(d) => {
            for f in (*k).fights.iter_mut().filter(|f| f.kit.is_none()) {
                f.pool = Some(d.clone());
            }
            d.len() as i32
        }
        Err(i) => -1 - i as i32,
    }
}

/// The world's rune_saving and XP rate dials for every arena, and env_reset's close_in, before the reset.
#[no_mangle]
pub unsafe extern "C" fn rsz_dials(k: *mut zuk::Kernel, rune_saving: f64, xp: f64, close_in: i32) {
    for f in (*k).fights.iter_mut() {
        (f.cfg.rune_saving, f.cfg.xp, f.cfg.close_in) = (rune_saving, xp, close_in != 0);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsz_free(k: *mut zuk::Kernel) {
    drop(Box::from_raw(k));
}

/// The row, mask and info widths, into three size_t.
#[no_mangle]
pub unsafe extern "C" fn rsz_sizes(out: *mut usize) {
    std::ptr::copy_nonoverlapping([zuk::ROW, zuk::MASKS, zuk::INFO].as_ptr(), out, 3);
}

struct ZukSink(*mut f64, *mut u8, *mut u8, *mut f32);
unsafe impl Sync for ZukSink {}
impl ZukSink {
    unsafe fn put(&self, k: usize, o: &zuk::Out) {
        *self.0.add(k) = o.reward;
        *self.1.add(k) = o.terminated as u8;
        *self.2.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.3.add(k * zuk::INFO), zuk::INFO);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsz_reset(k: *mut zuk::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = ZukSink(rewards, terminated, truncated, info);
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * zuk::ROW), std::slice::from_raw_parts_mut(masks, n * zuk::MASKS), |c, o| to.put(c, o));
}

/// `acts`: n x zuk::HEADS.len() int32; an arena whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsz_step(k: *mut zuk::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = ZukSink(rewards, terminated, truncated, info);
    k.step_to(acts_in(acts, acts_len, n * zuk::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * zuk::ROW), std::slice::from_raw_parts_mut(masks, n * zuk::MASKS), |c, o| to.put(c, o));
}

// ---- the whole Fight Cave (caves::Kernel, pvm_survival's caves): a cave a row ----

/// Arrays as for Jad, n the caves: rows n x caves::ROW float32, masks n x caves::MASKS int8, info n x caves::INFO;
/// attack_speed and bolt_effects the world's dials.
#[no_mangle]
pub unsafe extern "C" fn rsc_new(n: usize, seed: i64, attack_speed: f64, bolt_effects: f64, threads: usize) -> *mut caves::Kernel {
    Box::into_raw(Box::new(caves::Kernel::new(n, seed, caves::Cfg { attack_speed, bolt_effects, ..caves::Cfg::default() }, threads)))
}

/// Every cave's episodes, before the reset: the start wave drawn from wave_lo to wave_hi (1-63), the budget in ticks, and
/// a drill's start: the player's hitpoints and prayer as a share taken off (0: full), the kit's brews and restores (-1:
/// its 9 and 18), the monsters' hits scaled (1: as rolled), Jad's hitpoints as a share taken off.
#[no_mangle]
pub unsafe extern "C" fn rsc_drill(k: *mut caves::Kernel, wave_lo: i32, wave_hi: i32, budget: i32, hp: f64, prayer: f64, brews: i32, restores: i32, hit_scale: f64, jad_hp: f64) {
    for f in (*k).fights.iter_mut() {
        let c = &mut f.cfg;
        (c.wave_lo, c.wave_hi, c.budget, c.hp, c.prayer, c.brews, c.restores, c.hit_scale, c.jad_hp) = (wave_lo.clamp(1, 63), wave_hi.clamp(wave_lo.clamp(1, 63), 63), budget.max(1), hp, prayer, brews, restores, hit_scale, jad_hp);
    }
}

/// Cave `f` fixed to a loadout (duel::gear's text, NUL-terminated) over its episodes, before the reset; 0 when the text
/// is none (nothing set), else 1.
#[no_mangle]
pub unsafe extern "C" fn rsc_kit(k: *mut caves::Kernel, f: usize, text: *const std::ffi::c_char) -> i32 {
    let Some(lo) = std::ffi::CStr::from_ptr(text).to_str().ok().and_then(loadout::Loadout::parse) else { return 0 };
    (&mut (*k).fights)[f].kit = Some(std::sync::Arc::new(lo));
    1
}

/// The pool of loadouts (texts a line each, a blank line between brackets, NUL-terminated) every cave with none of its own draws one from at each episode;
/// its size, or a text that is none by its place: -1 the first.
#[no_mangle]
pub unsafe extern "C" fn rsc_pool(k: *mut caves::Kernel, texts: *const std::ffi::c_char) -> i32 {
    match loadout::Deck::parse(std::ffi::CStr::from_ptr(texts).to_str().unwrap_or("?")) {
        Ok(d) => {
            for f in (*k).fights.iter_mut().filter(|f| f.kit.is_none()) {
                f.pool = Some(d.clone());
            }
            d.len() as i32
        }
        Err(i) => -1 - i as i32,
    }
}

/// The world's rune_saving and XP rate dials for every cave, and env_reset's close_in, before the reset.
#[no_mangle]
pub unsafe extern "C" fn rsc_dials(k: *mut caves::Kernel, rune_saving: f64, xp: f64, close_in: i32) {
    for f in (*k).fights.iter_mut() {
        (f.cfg.rune_saving, f.cfg.xp, f.cfg.close_in) = (rune_saving, xp, close_in != 0);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsc_free(k: *mut caves::Kernel) {
    drop(Box::from_raw(k));
}

/// The row, mask and info widths, into three size_t.
#[no_mangle]
pub unsafe extern "C" fn rsc_sizes(out: *mut usize) {
    std::ptr::copy_nonoverlapping([caves::ROW, caves::MASKS, caves::INFO].as_ptr(), out, 3);
}

struct CavesSink(*mut f64, *mut u8, *mut u8, *mut f32);
unsafe impl Sync for CavesSink {}
impl CavesSink {
    unsafe fn put(&self, k: usize, o: &caves::Out) {
        *self.0.add(k) = o.reward;
        *self.1.add(k) = o.terminated as u8;
        *self.2.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.3.add(k * caves::INFO), caves::INFO);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsc_reset(k: *mut caves::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = CavesSink(rewards, terminated, truncated, info);
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * caves::ROW), std::slice::from_raw_parts_mut(masks, n * caves::MASKS), |c, o| to.put(c, o));
}

/// `acts`: n x 5 int32; a cave whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsc_step(k: *mut caves::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = CavesSink(rewards, terminated, truncated, info);
    k.step_to(acts_in(acts, acts_len, n * caves::HEADS.len()), std::slice::from_raw_parts_mut(rows, n * caves::ROW), std::slice::from_raw_parts_mut(masks, n * caves::MASKS), |c, o| to.put(c, o));
}

// ---- General Graardor (boss::Kernel, boss_graardor's `boss` space): a chamber a row ----

/// Arrays as for Jad, n the chambers: rows n x boss::ROW float32, masks n x boss::MASKS int8, info n x boss::INFO;
/// attack_speed the world's dial.
#[no_mangle]
pub unsafe extern "C" fn rsb_new(n: usize, seed: i64, attack_speed: f64, threads: usize) -> *mut boss::Kernel {
    Box::into_raw(Box::new(boss::Kernel::new(n, seed, boss::Cfg { attack_speed, ..boss::Cfg::default() }, threads)))
}

/// env_reset's `boss` for every chamber, before the reset (a curriculum's start): the boss's hitpoints as a share (1:
/// full), which sergeants stand (bits 1, 2, 4: Strongstack, Steelwill, Grimspike), each hit at the player scaled (1: as
/// rolled); and the kernel's own drill: the player's hitpoints and prayer as a share taken off (0: full).
#[no_mangle]
pub unsafe extern "C" fn rsb_start(k: *mut boss::Kernel, boss_hp: f64, sergeants: i32, hit_scale: f64, hp: f64, prayer: f64) {
    for f in (*k).fights.iter_mut() {
        f.cfg.boss_hp = boss_hp;
        f.cfg.sergeants = [sergeants & 1 != 0, sergeants & 2 != 0, sergeants & 4 != 0];
        (f.cfg.hit_scale, f.cfg.hp, f.cfg.prayer) = (hit_scale, hp, prayer);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsb_free(k: *mut boss::Kernel) {
    drop(Box::from_raw(k));
}

/// The row, mask and info widths, into three size_t.
#[no_mangle]
pub unsafe extern "C" fn rsb_sizes(out: *mut usize) {
    std::ptr::copy_nonoverlapping([boss::ROW, boss::MASKS, boss::INFO].as_ptr(), out, 3);
}

struct BossSink(*mut f64, *mut u8, *mut u8, *mut f32);
unsafe impl Sync for BossSink {}
impl BossSink {
    unsafe fn put(&self, k: usize, o: &boss::Out) {
        *self.0.add(k) = o.reward;
        *self.1.add(k) = o.terminated as u8;
        *self.2.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.3.add(k * boss::INFO), boss::INFO);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsb_reset(k: *mut boss::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = BossSink(rewards, terminated, truncated, info);
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * boss::ROW), std::slice::from_raw_parts_mut(masks, n * boss::MASKS), |c, o| to.put(c, o));
}

/// `acts`: n x 7 int32; a chamber whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsb_step(k: *mut boss::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = BossSink(rewards, terminated, truncated, info);
    k.step_to(acts_in(acts, acts_len, n * 7), std::slice::from_raw_parts_mut(rows, n * boss::ROW), std::slice::from_raw_parts_mut(masks, n * boss::MASKS), |c, o| to.put(c, o));
}

// ---- the God Wars generals past Graardor (gwd::Kernel, boss_zilyana's, boss_kreearra's and boss_kril's `boss_gwd` space): a chamber a row ----

/// Arrays as for Graardor, n the chambers: rows n x gwd::ROW float32, masks n x gwd::MASKS int8, info n x gwd::INFO;
/// `general` 1 Commander Zilyana, 2 Kree'arra, 3 K'ril Tsutsaroth (the `general` entry's places); attack_speed and
/// bolt_effects the world's dials.
#[no_mangle]
pub unsafe extern "C" fn rsg_new(general: i32, n: usize, seed: i64, attack_speed: f64, bolt_effects: f64, threads: usize) -> *mut gwd::Kernel {
    let g = gwd::GENERALS[(general - 1) as usize];
    Box::into_raw(Box::new(gwd::Kernel::new(g, n, seed, gwd::Cfg { attack_speed, bolt_effects, ..gwd::Cfg::default() }, threads)))
}

/// env_reset's `boss` for every chamber, before the reset: the boss's hitpoints as a share (1: full), which bodyguards
/// stand (bits 1, 2, 4: melee, magic, ranged), each hit at the player scaled; and the kernel's own drill: the player's
/// hitpoints and prayer as a share taken off (0: full).
#[no_mangle]
pub unsafe extern "C" fn rsg_start(k: *mut gwd::Kernel, boss_hp: f64, guards: i32, hit_scale: f64, hp: f64, prayer: f64) {
    for f in (*k).fights.iter_mut() {
        f.cfg.boss_hp = boss_hp;
        f.cfg.guards = [guards & 1 != 0, guards & 2 != 0, guards & 4 != 0];
        (f.cfg.hit_scale, f.cfg.hp, f.cfg.prayer) = (hit_scale, hp, prayer);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsg_free(k: *mut gwd::Kernel) {
    drop(Box::from_raw(k));
}

/// The row, mask and info widths, into three size_t.
#[no_mangle]
pub unsafe extern "C" fn rsg_sizes(out: *mut usize) {
    std::ptr::copy_nonoverlapping([gwd::ROW, gwd::MASKS, gwd::INFO].as_ptr(), out, 3);
}

struct GwdSink(*mut f64, *mut u8, *mut u8, *mut f32);
unsafe impl Sync for GwdSink {}
impl GwdSink {
    unsafe fn put(&self, k: usize, o: &gwd::Out) {
        *self.0.add(k) = o.reward;
        *self.1.add(k) = o.terminated as u8;
        *self.2.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.3.add(k * gwd::INFO), gwd::INFO);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsg_reset(k: *mut gwd::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = GwdSink(rewards, terminated, truncated, info);
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * gwd::ROW), std::slice::from_raw_parts_mut(masks, n * gwd::MASKS), |c, o| to.put(c, o));
}

/// `acts`: n x 7 int32; a chamber whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsg_step(k: *mut gwd::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = GwdSink(rewards, terminated, truncated, info);
    k.step_to(acts_in(acts, acts_len, n * 7), std::slice::from_raw_parts_mut(rows, n * gwd::ROW), std::slice::from_raw_parts_mut(masks, n * gwd::MASKS), |c, o| to.put(c, o));
}

// ---- the seat's episodes (seat::Kernel, boss_seat and boss_seat_hour): a player a row ----

/// n players, `mode` seat::FIGHT, TRIP or HOUR (its space: boss_seat, boss_seat, boss_seat_hour), the world's attack
/// speed, `bosses` the bits of seat::BOSSES an episode draws from (the ported ones). Arrays as for the boss: rows n x
/// rss_sizes' row float32, masks n x seat::MASKS int8, info n x seat::INFO.
#[no_mangle]
pub unsafe extern "C" fn rss_new(n: usize, seed: i64, mode: i32, attack_speed: f64, bosses: u32, threads: usize) -> *mut seat::Kernel {
    let cfg = seat::Cfg { mode, fight: boss::Cfg { attack_speed, ..boss::Cfg::default() }, bosses, ..seat::Cfg::default() };
    Box::into_raw(Box::new(seat::Kernel::new(n, seed, cfg, threads)))
}

/// A curriculum's start and the drill for every player, before the reset: as rsb_start (the boss's hitpoints as a
/// share, the sergeants that stand as bits, each hit at the player scaled; the player's hitpoints and prayer as a share
/// taken off), each trip's room alike.
#[no_mangle]
pub unsafe extern "C" fn rss_start(k: *mut seat::Kernel, boss_hp: f64, sergeants: i32, hit_scale: f64, hp: f64, prayer: f64) {
    for e in (*k).eps.iter_mut() {
        let c = &mut e.cfg.fight;
        c.boss_hp = boss_hp;
        c.sergeants = [sergeants & 1 != 0, sergeants & 2 != 0, sergeants & 4 != 0];
        (c.hit_scale, c.hp, c.prayer) = (hit_scale, hp, prayer);
        e.reconfigure();
    }
}

/// R23's swing-timer drill for every player, before the reset: a boss_pvm lair's boss (the Mole, KBD, ...) has his
/// attack timer put `phase` ticks ahead whenever he stands (pvm::Cfg::swing_phase); -1 off.
#[no_mangle]
pub unsafe extern "C" fn rss_swing(k: *mut seat::Kernel, phase: i32) {
    for e in (*k).eps.iter_mut() {
        e.cfg.fight.swing_phase = phase;
        e.reconfigure();
    }
}

/// The account for every player, before the reset: `draw` 1 draws its levels and supplies each episode, else
/// `levels` (five int32: attack, strength, defence, hitpoints, prayer; 0 keeps 99) and `supplies` (0-1].
#[no_mangle]
pub unsafe extern "C" fn rss_account(k: *mut seat::Kernel, draw: i32, levels: *const i32, supplies: f64) {
    let mut l = [0i32; 5];
    l.copy_from_slice(std::slice::from_raw_parts(levels, 5));
    for e in (*k).eps.iter_mut() {
        e.cfg.account = seat::Account { draw: draw != 0, levels: l, supplies };
    }
}

/// The hour's legs for every player, before the reset (env_reset's `legs`): six int32, inbound, out, bank, death,
/// kits, spares; a negative first one puts each boss's own back.
#[no_mangle]
pub unsafe extern "C" fn rss_legs(k: *mut seat::Kernel, legs: *const i32) {
    let l = std::slice::from_raw_parts(legs, 6);
    let v = (l[0] >= 0).then(|| seat::Legs { inbound: l[0], out: l[1], bank: l[2], death: l[3], kits: l[4], spares: l[5] });
    for e in (*k).eps.iter_mut() {
        e.cfg.legs = v;
    }
}

/// The fast path's pay and drill for every player, before the reset: `price_fights` 1 prices a single fight's death as a
/// trip's; `short_share` of episodes start (and in an hour refit) with their supplies scaled by `short_scale` (0: off).
#[no_mangle]
pub unsafe extern "C" fn rss_pay(k: *mut seat::Kernel, price_fights: i32, short_share: f64, short_scale: f64) {
    for e in (*k).eps.iter_mut() {
        (e.cfg.price_fights, e.cfg.short) = (price_fights != 0, (short_share, short_scale));
    }
}

/// env_reset's boss_kit for every player, before the reset: each boss's kit at tier `tier` (kits::TIERS: 1 budget,
/// 2 mid, 3 bis, 4 max; 0 each boss's own).
#[no_mangle]
pub unsafe extern "C" fn rss_kit(k: *mut seat::Kernel, tier: i32) {
    for e in (*k).eps.iter_mut() {
        e.cfg.kit = tier;
    }
}

/// R10: env_reset's account with its own gear and pack for every player, before the reset: `worn` its n worn ids and
/// `inv` its m inventory items as (id, count) int32 pairs, in the account's order. Returns 0, or -1 when the kernel has no
/// own kit for that account (kits::owns: own_kits.txt), the players left as they were.
#[no_mangle]
pub unsafe extern "C" fn rss_own(k: *mut seat::Kernel, worn: *const i32, n: usize, inv: *const i32, m: usize) -> i32 {
    let worn = std::slice::from_raw_parts(worn, n);
    let inv: Vec<(i32, i32)> = std::slice::from_raw_parts(inv, 2 * m).chunks(2).map(|c| (c[0], c[1])).collect();
    let Some(own) = kits::own_of(worn, &inv) else { return -1 };
    for e in (*k).eps.iter_mut() {
        e.cfg.own = Some(own);
    }
    0
}

/// Player `episode` fixed to a loadout (duel::gear's text, `familiar=` beside it, NUL-terminated), before the reset: its worn
/// gear and pack, all seven levels and the familiar its trips bring (kits::loadout); a party's members each their own. 0 when
/// the text is no loadout a boss's room plays (nothing set), else 1.
#[no_mangle]
pub unsafe extern "C" fn rss_loadout(k: *mut seat::Kernel, episode: usize, text: *const std::ffi::c_char) -> i32 {
    let Some(own) = std::ffi::CStr::from_ptr(text).to_str().ok().and_then(kits::loadout) else { return 0 };
    (&mut (*k).eps)[episode].cfg.own = Some(own);
    1
}

/// Every episode draws its loadout from a pool (seat::Drawn's text, NUL-terminated), from the next on, each room from a
/// generator of its own (`seed`); a player with a loadout of its own keeps it. 0 when the text is no pool (nothing set),
/// else 1. After rss_room.
#[no_mangle]
pub unsafe extern "C" fn rss_pool(k: *mut seat::Kernel, text: *const std::ffi::c_char, seed: i64) -> i32 {
    let Some(pool) = std::ffi::CStr::from_ptr(text).to_str().ok().and_then(seat::Drawn::parse) else { return 0 };
    let (pool, room) = (std::sync::Arc::new(pool), (*k).room);
    for (i, eps) in (*k).eps.chunks_mut(room).enumerate() {
        let fixed = eps.iter().map(|e| e.cfg.own.is_some()).collect();
        eps[0].draw = Some(Box::new(seat::Draw::new(pool.clone(), seed.wrapping_mul(1_000_003).wrapping_add(i as i64), fixed)));
    }
    1
}

/// What each player drew from its pool for the episode it is in (seat::Draw.drawn), into `out`, one a player; nothing where
/// it has no pool.
#[no_mangle]
pub unsafe extern "C" fn rss_drawn(k: *mut seat::Kernel, out: *mut i32) {
    let room = (*k).room;
    for (i, eps) in (*k).eps.chunks(room).enumerate() {
        if let Some(d) = &eps[0].draw {
            std::ptr::copy_nonoverlapping(d.drawn.as_ptr(), out.add(i * room), d.drawn.len());
        }
    }
}

/// env_reset's walk_back and carry for every player: a party's member that died or left walks its legs back before it comes in
/// again; a team fight won goes on into the next on what each standing seat has left. 0 off, as every run before them.
#[no_mangle]
pub unsafe extern "C" fn rss_trip(k: *mut seat::Kernel, walk_back: i32, carry: i32) {
    for e in (*k).eps.iter_mut() {
        (e.cfg.walk_back, e.cfg.carry) = (walk_back != 0, carry != 0);
    }
}

/// The world's bolt_effects dial for every player (a ranged loadout's): an enchanted bolt's effect as if rolled this many
/// times (1 OSRS's, Express 2); takes effect at each player's next room.
#[no_mangle]
pub unsafe extern "C" fn rss_bolt_effects(k: *mut seat::Kernel, dial: f64) {
    for e in (*k).eps.iter_mut() {
        e.cfg.bolt_effects = dial;
    }
}

/// The world's rune_saving dial (R30's magic player) for every player: the share of a person's casts that use no runes
/// (0 2009's, every run before it; Express 0.9); takes effect at each player's next room.
#[no_mangle]
pub unsafe extern "C" fn rss_rune_saving(k: *mut seat::Kernel, share: f64) {
    for e in (*k).eps.iter_mut() {
        e.cfg.rune_saving = share;
    }
}

/// env_reset's switch (R30 (c)) for every player: the set head open and the kit's second set packed (0 keeps both off, as
/// every run before it); takes effect at each player's next room.
#[no_mangle]
pub unsafe extern "C" fn rss_switch(k: *mut seat::Kernel, on: i32) {
    for e in (*k).eps.iter_mut() {
        e.cfg.switch = on != 0;
    }
}

/// R43's prayer probe for every player: the pay's weight on each style's (melee, ranged, magic) prayer correctness a step
/// (three float64; zeros: off).
#[no_mangle]
pub unsafe extern "C" fn rss_prayer_pay(k: *mut seat::Kernel, w: *const f64) {
    let mut v = [0f64; 3];
    v.copy_from_slice(std::slice::from_raw_parts(w, 3));
    for e in (*k).eps.iter_mut() {
        e.cfg.prayer_pay = v;
    }
}

/// R43's floor for every player: the bosses' and bodyguards' drops on the room's floor and the takes open.
#[no_mangle]
pub unsafe extern "C" fn rss_floor(k: *mut seat::Kernel, on: i32) {
    for e in (*k).eps.iter_mut() {
        e.cfg.floor = on != 0;
    }
}

/// R43's gear draw for every player: each kit's defender the best the levels allow and this share of episodes on the
/// brew-and-restore pack (negative: off, the kits as they are).
#[no_mangle]
pub unsafe extern "C" fn rss_gear(k: *mut seat::Kernel, tank: f64) {
    for e in (*k).eps.iter_mut() {
        e.cfg.gear = (tank >= 0.0).then_some(tank);
    }
}

/// env_reset's familiar (R43) for every player: each trip's drawn by six weights (none, the pack yak, the unicorn
/// stallion, the steel titan, the war tortoise, the bunyip: seat::SUMMONS' order), from each row's next episode on.
#[no_mangle]
pub unsafe extern "C" fn rss_familiar(k: *mut seat::Kernel, w: *const f64) {
    let mut v = seat::NO_FAMILIAR;
    v.copy_from_slice(std::slice::from_raw_parts(w, seat::NO_FAMILIAR.len()));
    for e in (*k).eps.iter_mut() {
        e.cfg.familiar = v;
    }
}

/// env_reset's tiles (R30) for every player: the tile head open (0 keeps it shut, as every run before it).
#[no_mangle]
pub unsafe extern "C" fn rss_tiles(k: *mut seat::Kernel, on: i32) {
    for e in (*k).eps.iter_mut() {
        e.cfg.tiles = on != 0;
    }
}

/// Each boss's weight in an episode's draw (ten float64, seat::BOSSES' order), before the reset.
#[no_mangle]
pub unsafe extern "C" fn rss_weights(k: *mut seat::Kernel, w: *const f64) {
    let mut v = [1f64; seat::ALL_BOSSES];
    v[..10].copy_from_slice(std::slice::from_raw_parts(w, 10));
    for e in (*k).eps.iter_mut() {
        e.cfg.weights = v;
    }
}

/// R41: env_reset's room for every player, before the reset: each `room` players in turn a party at one boss (one fight,
/// a member's restart rejoining it as it stands), every episode the hour's one trip; 1 none. The players divide by it.
#[no_mangle]
pub unsafe extern "C" fn rss_room(k: *mut seat::Kernel, room: usize) {
    (*k).rooms(room);
}

/// env_reset's respawn for every player, before the reset: the world's respawn dial (Express 2), a trip's boss standing
/// again after his delay divided by it; 1 the table's own.
#[no_mangle]
pub unsafe extern "C" fn rss_respawn(k: *mut seat::Kernel, dial: f64) {
    for e in (*k).eps.iter_mut() {
        e.cfg.respawn = dial;
    }
}

/// R41: env_reset's one_trip for every player, before the reset: an hour's first trip only, ended by its leave or death.
#[no_mangle]
pub unsafe extern "C" fn rss_one_trip(k: *mut seat::Kernel, on: i32) {
    for e in (*k).eps.iter_mut() {
        e.cfg.one_trip = on != 0;
    }
}

#[no_mangle]
pub unsafe extern "C" fn rss_free(k: *mut seat::Kernel) {
    drop(Box::from_raw(k));
}

/// The row (its mode's observation and the privileged block), mask and info widths, into three size_t.
#[no_mangle]
pub unsafe extern "C" fn rss_sizes(k: *const seat::Kernel, out: *mut usize) {
    std::ptr::copy_nonoverlapping([(*k).row(), (*k).masks(), seat::INFO].as_ptr(), out, 3);
}

/// Each player's generators (the fight's two from `seeds`, as KernelGoldenTest's R lines install them) and restore
/// clocks, before a step that starts its episode: n x 3 int64 (seed, stats' clock, special energy's), a negative seed
/// leaving that player as it is.
#[no_mangle]
pub unsafe extern "C" fn rss_rolls(k: *mut seat::Kernel, rows: *const i64, len: usize) {
    let k = &mut *k;
    let n = k.eps.len();
    assert_eq!(len, 3 * n, "rolls: {len} int64 given, the kernel reads {}", 3 * n);
    for (e, r) in k.eps.iter_mut().zip(std::slice::from_raw_parts(rows, len).chunks(3)) {
        if r[0] >= 0 {
            e.rolls = Some((r[0], r[1] as i32, r[2] as i32));
        }
    }
}

struct SeatSink(*mut f64, *mut u8, *mut u8, *mut f32);
unsafe impl Sync for SeatSink {}
impl SeatSink {
    unsafe fn put(&self, k: usize, o: &seat::Out) {
        *self.0.add(k) = o.reward;
        *self.1.add(k) = o.terminated as u8;
        *self.2.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.3.add(k * seat::INFO), seat::INFO);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rss_reset(k: *mut seat::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let (n, row) = (k.eps.len(), k.row());
    let to = SeatSink(rewards, terminated, truncated, info);
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * row), std::slice::from_raw_parts_mut(masks, n * k.masks()), |c, o| to.put(c, o));
}

/// `acts`: n x seat::HEADS int32; a player whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rss_step(k: *mut seat::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let (n, row) = (k.eps.len(), k.row());
    let to = SeatSink(rewards, terminated, truncated, info);
    k.step_to(acts_in(acts, acts_len, n * seat::HEADS), std::slice::from_raw_parts_mut(rows, n * row), std::slice::from_raw_parts_mut(masks, n * k.masks()), |c, o| to.put(c, o));
}

// ---- the boss_pvm lairs (pvm::Kernel, a boss_pvm task's `boss_pvm` space): a lair a row ----

/// The lair a boss_pvm task fights in, by the task's name.
pub fn lair(task: &str) -> Option<&'static dyn pvm::Lair> {
    match task {
        "boss_dks" => Some(&dks::LAIR),
        "boss_kbd" => Some(&kbd::LAIR),
        "boss_mole" => Some(&mole::LAIR),
        "boss_chaos" => Some(&chaos::LAIR),
        "boss_kq" => Some(&kq::LAIR),
        "boss_corp" => Some(&corp::LAIR),
        _ => None,
    }
}

/// Arrays as for Graardor's, n the lairs, each a copy of `task`'s (a C string: boss_dks, ...); null for a task the
/// kernel has no lair of. attack_speed the world's dial.
#[no_mangle]
pub unsafe extern "C" fn rsp_new(n: usize, seed: i64, task: *const std::os::raw::c_char, attack_speed: f64, threads: usize) -> *mut pvm::Kernel {
    let Some(l) = std::ffi::CStr::from_ptr(task).to_str().ok().and_then(lair) else { return std::ptr::null_mut() };
    Box::into_raw(Box::new(pvm::Kernel::new(n, seed, &[l], pvm::Cfg { attack_speed, ..pvm::Cfg::default() }, threads)))
}

/// env_reset's `boss` for every lair, before the reset: the boss's hitpoints as a share, which of slots 1-3 stand (bits
/// 1, 2, 4), each hit at the player scaled; the kernel's drill: the player's hitpoints and prayer as a share taken off.
#[no_mangle]
pub unsafe extern "C" fn rsp_start(k: *mut pvm::Kernel, boss_hp: f64, guards: i32, hit_scale: f64, hp: f64, prayer: f64) {
    for f in (*k).fights.iter_mut() {
        f.cfg.boss_hp = boss_hp;
        f.cfg.guards = [guards & 1 != 0, guards & 2 != 0, guards & 4 != 0];
        (f.cfg.hit_scale, f.cfg.hp, f.cfg.prayer) = (hit_scale, hp, prayer);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsp_free(k: *mut pvm::Kernel) {
    drop(Box::from_raw(k));
}

/// The row, mask and info widths, into three size_t.
#[no_mangle]
pub unsafe extern "C" fn rsp_sizes(out: *mut usize) {
    std::ptr::copy_nonoverlapping([pvm::ROW, pvm::MASKS, pvm::INFO].as_ptr(), out, 3);
}

struct PvmSink(*mut f64, *mut u8, *mut u8, *mut f32);
unsafe impl Sync for PvmSink {}
impl PvmSink {
    unsafe fn put(&self, k: usize, o: &pvm::Out) {
        *self.0.add(k) = o.reward;
        *self.1.add(k) = o.terminated as u8;
        *self.2.add(k) = o.truncated as u8;
        std::ptr::copy_nonoverlapping(o.info.as_ptr(), self.3.add(k * pvm::INFO), pvm::INFO);
    }
}

#[no_mangle]
pub unsafe extern "C" fn rsp_reset(k: *mut pvm::Kernel, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = PvmSink(rewards, terminated, truncated, info);
    k.reset_to(std::slice::from_raw_parts_mut(rows, n * pvm::ROW), std::slice::from_raw_parts_mut(masks, n * pvm::MASKS), |c, o| to.put(c, o));
}

/// `acts`: n x 7 int32; a lair whose first value is negative starts over in place.
#[no_mangle]
pub unsafe extern "C" fn rsp_step(k: *mut pvm::Kernel, acts: *const i32, acts_len: usize, rows: *mut f32, masks: *mut i8, rewards: *mut f64, terminated: *mut u8, truncated: *mut u8, info: *mut f32) {
    let k = &mut *k;
    let n = k.fights.len();
    let to = PvmSink(rewards, terminated, truncated, info);
    k.step_to(acts_in(acts, acts_len, n * 7), std::slice::from_raw_parts_mut(rows, n * pvm::ROW), std::slice::from_raw_parts_mut(masks, n * pvm::MASKS), |c, o| to.put(c, o));
}

// ---- a graded fight's record (crate::tape), for the duel engine's kernels ----

/// The fights of a duel-engine kernel of kind `kind`: 0 rsk (a duel), 1 rsf (Fist of Guthix), 2 rsh (Bounty Hunter), 3
/// rsw (the Wilderness), 4 rpt (the Fight Pit), 5 rcw (Castle Wars), 6 rstc (Stealing Creation), 7 rcl (Clan Wars).
unsafe fn duel_fights<'a>(kind: i32, k: *mut std::ffi::c_void) -> &'a mut Vec<duel::Fight> {
    match kind {
        0 => &mut (*(k as *mut Kernel)).fights,
        1 => &mut (*(k as *mut fog::Kernel)).fights,
        2 => &mut (*(k as *mut bounty::Kernel)).fights,
        3 => &mut (*(k as *mut wild::Kernel)).fights,
        4 => &mut (*(k as *mut pit::Kernel)).fights,
        5 => &mut (*(k as *mut castlewars::Kernel)).fights,
        6 => &mut (*(k as *mut stealingcreation::Kernel)).fights,
        7 => &mut (*(k as *mut clanwars::Kernel)).fights,
        _ => panic!("no duel-engine kernel of kind {kind}"),
    }
}

/// Agent `seat` of fight `fight` (counted as the caller's rows are: Stealing Creation's sides alternating) fixed to a loadout (duel::gear's text, NUL-terminated: its levels and, in `skills=`, its
/// Stealing Creation skills), before the reset; 0 when the text is no loadout (nothing set), else 1.
#[no_mangle]
pub unsafe extern "C" fn rtd_loadout(kind: i32, k: *mut std::ffi::c_void, fight: usize, seat: usize, text: *const std::ffi::c_char) -> i32 {
    let Ok(text) = std::ffi::CStr::from_ptr(text).to_str() else { return 0 };
    let Some(b) = duel::gear::parse(text) else { return 0 };
    let f = &mut duel_fights(kind, k)[fight];
    let n = f.p.len();
    let seat = if kind == 6 { (0..n).find(|&i| stealingcreation::place(i, n) == seat).unwrap() } else { seat };
    let p = &mut f.p[seat];
    (p.loadout, p.skills) = (Some(b), duel::gear::skills(text));
    1
}

/// The world's rune_saving dial for every game of kernel `k`: the share of its casts that use no runes.
#[no_mangle]
pub unsafe extern "C" fn rtd_rune_saving(kind: i32, k: *mut std::ffi::c_void, share: f64) {
    for f in duel_fights(kind, k).iter_mut() {
        f.cfg.rune_saving = share;
    }
}

/// Every fight of kernel `k` casts the Ancient book only from a staff that autocasts it (Cfg.staves).
#[no_mangle]
pub unsafe extern "C" fn rtd_staves(kind: i32, k: *mut std::ffi::c_void) {
    for f in duel_fights(kind, k).iter_mut() {
        f.cfg.staves = true;
    }
}

/// Every game of kernel `k` draws its seats' loadouts from a pool (duel::gear::Pool's text, NUL-terminated), from the next
/// game on, each fight from a generator of its own (`seed`); a seat with a kit or loadout of its own keeps it. 0 when the
/// text is no pool (nothing set), else 1.
#[no_mangle]
pub unsafe extern "C" fn rtd_pool(kind: i32, k: *mut std::ffi::c_void, text: *const std::ffi::c_char, seed: i64) -> i32 {
    let Some(pool) = std::ffi::CStr::from_ptr(text).to_str().ok().and_then(duel::gear::Pool::parse) else { return 0 };
    let pool = std::sync::Arc::new(pool);
    for (i, f) in duel_fights(kind, k).iter_mut().enumerate() {
        f.pool = Some(Box::new(duel::gear::Draw { pool: pool.clone(), r: rng::JavaRandom::new(rng::mix(seed.wrapping_mul(1_000_003).wrapping_add(i as i64))),
            fixed: f.p.iter().map(|p| p.loadout.is_some() || p.kit >= 0).collect(), drawn: vec![-1; f.p.len()] }));
    }
    1
}

/// What each agent of kernel `k` drew from its pool for the game it is in (gear::Draw.drawn), into `out`, one an agent; nothing
/// where it has no pool.
#[no_mangle]
pub unsafe extern "C" fn rtd_drawn(kind: i32, k: *mut std::ffi::c_void, out: *mut i32) {
    let mut at = 0;
    for d in duel_fights(kind, k).iter().filter_map(|f| f.pool.as_ref()) {
        let n = d.drawn.len();
        for i in 0..n {
            *out.add(at + if kind == 6 { stealingcreation::place(i, n) } else { i }) = d.drawn[i];
        }
        at += n;
    }
}

/// Fight `fight`'s record on (a fresh one) or off.
#[no_mangle]
pub unsafe extern "C" fn rtd_tape(kind: i32, k: *mut std::ffi::c_void, fight: usize, on: i32) {
    duel::tape::on(&mut duel_fights(kind, k)[fight], on != 0);
}

/// Fight `fight`'s frame of the step just taken (nothing without a record).
#[no_mangle]
pub unsafe extern "C" fn rtd_frame(kind: i32, k: *mut std::ffi::c_void, fight: usize) {
    duel::tape::frame(&mut duel_fights(kind, k)[fight]);
}

/// Fight `fight`'s record as JSON into `buf` when it fits in `cap` bytes with its NUL: its length either way.
#[no_mangle]
pub unsafe extern "C" fn rtd_json(kind: i32, k: *mut std::ffi::c_void, fight: usize, buf: *mut u8, cap: usize) -> usize {
    tape::copy_out(&duel::tape::json(&duel_fights(kind, k)[fight]), buf, cap)
}

// ---- a graded fight's record (crate::tape), for the seat's boss rooms ----

/// Seat kernel `k`'s room of episode `ep`: a party's (env_reset's room over 1: party ep / room) or the episode's own boss's.
unsafe fn seat_room<'a>(k: *mut seat::Kernel, ep: usize) -> Option<&'a mut Box<dyn seat::Room>> {
    let k = &mut *k;
    if k.room > 1 {
        return k.parties.get_mut(ep / k.room).and_then(|p| p.room.as_mut());
    }
    let e = &mut k.eps[ep];
    let b = e.boss;
    e.rooms.get_mut(b).and_then(|r| r.as_mut())
}

/// Episode `ep`'s room's record on (a fresh one) or off.
#[no_mangle]
pub unsafe extern "C" fn rss_tape(k: *mut seat::Kernel, ep: usize, on: i32) {
    if let Some(r) = seat_room(k, ep) {
        r.tape(on != 0);
    }
}

/// Episode `ep`'s room's frame of the step just taken (nothing without a record).
#[no_mangle]
pub unsafe extern "C" fn rss_frame(k: *mut seat::Kernel, ep: usize) {
    // the room's members' familiars: a party's each, else the episode's own
    let fams: Vec<tape::Familiar> = {
        let s = &*k;
        let from = if s.room > 1 { ep / s.room * s.room } else { ep };
        s.eps[from..from + s.room.max(1)].iter().map(|e| tape::familiar(&e.fam)).collect()
    };
    if let Some(r) = seat_room(k, ep) {
        r.tape_frame(&fams);
    }
}

/// Episode `ep`'s room's record as JSON into `buf` when it fits in `cap` bytes with its NUL: its length either way.
#[no_mangle]
pub unsafe extern "C" fn rss_json(k: *mut seat::Kernel, ep: usize, buf: *mut u8, cap: usize) -> usize {
    tape::copy_out(&seat_room(k, ep).map_or_else(|| "[]".to_string(), |r| r.tape_json()), buf, cap)
}

/// The whole Fight Cave's record (crate::tape::caves) for cave `fight` of `k`: on or off, the tick's frame, the frames so far.
#[no_mangle]
pub unsafe extern "C" fn rsc_tape(k: *mut caves::Kernel, fight: usize, on: i32) {
    let k = &mut *k;
    k.fights[fight].tape = (on != 0).then(tape::Tape::new);
}

#[no_mangle]
pub unsafe extern "C" fn rsc_frame(k: *mut caves::Kernel, fight: usize) {
    let k = &mut *k;
    tape::caves::frame(&mut k.fights[fight]);
}

#[no_mangle]
pub unsafe extern "C" fn rsc_json(k: *mut caves::Kernel, fight: usize, buf: *mut u8, cap: usize) -> usize {
    let k = &*k;
    let f = &k.fights[fight];
    tape::copy_out(&f.tape.as_ref().map_or("[]".to_string(), |t| t.json()), buf, cap)
}

/// The Inferno's record (crate::tape::caves) for arena `fight` of `k`: on or off, the tick's frame, the frames so far.
#[no_mangle]
pub unsafe extern "C" fn rsz_tape(k: *mut zuk::Kernel, fight: usize, on: i32) {
    let k = &mut *k;
    k.fights[fight].tape = (on != 0).then(tape::Tape::new);
}

#[no_mangle]
pub unsafe extern "C" fn rsz_tape_frame(k: *mut zuk::Kernel, fight: usize) {
    let k = &mut *k;
    tape::caves::inferno(&mut k.fights[fight]);
}

#[no_mangle]
pub unsafe extern "C" fn rsz_tape_json(k: *mut zuk::Kernel, fight: usize, buf: *mut u8, cap: usize) -> usize {
    let k = &*k;
    let f = &k.fights[fight];
    tape::copy_out(&f.tape.as_ref().map_or("[]".to_string(), |t| t.json()), buf, cap)
}
