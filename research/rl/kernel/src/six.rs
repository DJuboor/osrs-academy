//! Rise of the Six (content.minigame.riseofthesix.RiseOfTheSix: R42's boss_six) as a [Lair] for a party: the six shadow
//! brothers, three each side of the chasm by the day's draw, each fighting through the combat pulse at his own max hit
//! (Dharok's rising to [DHAROK_LAST] as he falls), a protection prayer halving it (Shadow.getFormattedHit); a special every
//! [SPECIAL_EVERY] ticks by turns (each brother's own on his odd turns, a shared one on his even ones: Karil's dash,
//! Torag's pin, Dharok's soak, Verac's deathcopter and soul bind, Guthan's spear, Ahrim's flight and pits, the spin,
//! the meteor, the blast); a kill heals the others [KILL_HEAL], the third opens the shadow realm (every swing lands,
//! all they do doubled but Karil's cloud) for
//! [REALM_TICKS], and the fallen rise again at half health after [REVIVE_TICKS] without a kill. A player fights a
//! brother only from his side of the rift unless no player stands there.
//!
//! Not tick for tick (rl/kernel/tests/team.rs holds it to the engine in distribution). Ground: six_data.txt's `chamber`
//! lines from the copy's corner (the template's 1920, 2304), the realm 64 tiles north.

use crate::duel::{P_MELEE, P_PIETY};
use crate::formulas::chance;
use crate::path::{euclid, permitted, Ground};
use crate::pvm::{Fight, General, Hit, Kit, Lair, Mob, Swing, BGS, DEFENDER, OVERHEADS, WHIP};
use crate::rng::JavaRandom;

pub const AHRIM: i32 = 8810;
pub const DHAROK: i32 = 8811;
pub const GUTHAN: i32 = 8812;
pub const KARIL: i32 = 8813;
pub const TORAG: i32 = 8814;
pub const VERAC: i32 = 8815;
pub const BROTHERS: [i32; 6] = [AHRIM, DHAROK, GUTHAN, KARIL, TORAG, VERAC];

pub const HITPOINTS: i32 = 500;
const MAX_HIT: [i32; 6] = [10, 16, 16, 10, 16, 16];
const DHAROK_LAST: i32 = 67;
const SPEED: [i32; 6] = [5, 5, 5, 4, 5, 5];
const KILL_HEAL: i32 = HITPOINTS / 20;
const REVIVE_TICKS: i32 = 50;
const SPECIAL_EVERY: i32 = 12;
const REALM_TICKS: i32 = 25;
const PIT_MAX: i32 = 12;
const DASH_MAX: i32 = 97;
const DASH_MIN: i32 = 58;
const DASH_TICKS: i32 = 5;
const DASH_REACH: i32 = 4;
const PIN_BREAK: i32 = 30;
const COPTER: i32 = 36;
const REALM_POWER: i32 = 2;
const PIN_TICKS: i32 = 20;
const PUMMEL: i32 = 3;
const BIND_TICKS: i32 = 10;
const BIND_DRAIN: f64 = 5.0;
const SPEAR_TICKS: i32 = 15;
const SPEAR_TICK: i32 = 6;
const SPEAR_OUT: i32 = 12;
const SPIN_TICKS: i32 = 10;
const SPIN_MAX: i32 = 30;
const METEOR_MAX: i32 = 36;
const BLAST_TICKS: i32 = 6;
const BLAST_MAX: i32 = 18;
pub const REALM_DY: i32 = 64;
const RIFT_X: i32 = 42;
pub const WEST_LANDING: i32 = 40;
pub const EAST_LANDING: i32 = 45;
const WEST_SPAWNS: [(i32, i32); 3] = [(36, 36), (35, 30), (36, 24)];
const EAST_SPAWNS: [(i32, i32); 3] = [(49, 36), (49, 30), (48, 24)];
const CHASM: std::ops::RangeInclusive<i32> = 41..=44;

pub static GENERAL: General = General { key: "six", onehot: None, styles: [true, true, true], meleeable: true, hp: HITPOINTS, forms: 1, kings: 6,
    form_ids: [AHRIM, 0], chamber: (63, 127), start: (33, 30) };

/// The scripted teams' kit (BossFightsTest: Torva, a whip, Piety): Team.KITS' bis.
pub static KIT: Kit = Kit { ranged: false, main: [WHIP, DEFENDER, 0], special: [BGS, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 1], foods: 9, combos: 3,
    worn: [WHIP, DEFENDER, 16006, 16007, 16008, 6570, 6585, 7462, 11732, 6737, 0, 0, 0, 0], ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

pub const SOURCES: [&str; 6] = ["ahrim", "dharok", "guthan", "karil", "torag", "verac"];

fn at(id: i32) -> usize {
    BROTHERS.iter().position(|&b| b == id).unwrap()
}

/// The game day a lockstep world's clock reads (GameClock.LOCKSTEP_EPOCH, noon UTC on 2009-02-01, at a time_gates of 1):
/// the day an RL fight's instance opens on, whatever the wall clock says.
pub const LOCKSTEP_DAY: i64 = 1_233_489_600_000 / 86_400_000;

/// RiseOfTheSix.west: the three west of the rift on a day, north to south (Collections.shuffle with Random(day), the first three).
pub fn west(day: i64) -> [i32; 3] {
    let mut b = BROTHERS;
    let mut r = JavaRandom::new(day);
    for i in (1..b.len()).rev() {
        b.swap(i, r.next_int(i as i32 + 1) as usize);
    }
    [b[0], b[1], b[2]]
}

use crate::stage::hitpoints;
pub use crate::stage::Mark;

/// The arrivals west and east of the rift (Fight.join's by turns), the portal on the rift (its 3x3's south-west) and the
/// row it is entered from and lands one on, at either side's landing.
const ARRIVE: [(i32, i32); 2] = [(33, 30), (52, 30)];
const PORTAL: (i32, i32) = (41, 30);
const PORTAL_Y: i32 = 31;
/// the tag of the fight's own pulse (Fight.begin's Pulse(1))
const TICK: i32 = 1;

/// Marked tiles (RiseOfTheSix.Fight.Hazard): by brother `by`, landing at `at` (or every tick until `until`), up to `max`
/// in [lo, max]; a meteor's leap lands its brother on `leap`.
#[derive(Clone, Debug)]
struct Hazard {
    by: usize,
    tiles: Vec<(i32, i32)>,
    at: i32,
    until: i32,
    lo: i32,
    max: i32,
    radius: i32,
    leap: Option<(i32, i32)>,
    /// Karil's cloud: `max` at its tile, down to `lo` at its edge
    falls: bool,
}

#[derive(Clone, Copy, Debug)]
enum Task {
    Pummel { p: usize, k: usize },
    Trail { p: usize, k: usize, step: i32 },
    Rejoin { into: bool },
}

#[derive(Clone, Debug, Default)]
pub struct State {
    pub west: [i32; 3],
    pub kills: i32,
    pub dead: Vec<usize>,
    last_kill: i32,
    next_special: i32,
    rotation: usize,
    /// how many brothers have risen: each one's place in Fight.alive's order (his mob's x[0])
    rises: i32,
    turns: [i32; 6],
    pub realm_ends: i32,
    realm_done: bool,
    pub flight_ends: i32,
    pub soak_ends: i32,
    soaked: i32,
    pub pinned: Option<usize>,
    pin_ends: i32,
    /// the damage on Torag since he pinned, toward [PIN_BREAK]
    pin_dealt: i32,
    pub bound: Option<usize>,
    pub bind_tile: Option<(i32, i32)>,
    bind_ends: i32,
    pub speared: Option<usize>,
    spear_ends: i32,
    hazards: Vec<Hazard>,
    pub followed: Option<usize>,
    pub follow_ends: i32,
    trail: Vec<(i32, i32)>,
    tasks: Vec<(i32, Task)>,
    pub over: bool,
    /// the fight's players as they came in (Fight.players), the instance's opening tick, the brothers risen
    /// (Fight.started), the chest standing (the six down)
    pub order: Vec<usize>,
    /// the seats that died in this instance (Team.Room.fallen)
    pub fallen: Vec<usize>,
    pub started: i32,
    pub risen: bool,
    pub chest: bool,
}

pub struct Six;
pub static LAIR: Six = Six;

pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/six_data.txt"), "chamber", 0, 64, 0, 128);
        g.align = (0, 0);
        g
    })
}

pub fn state(f: &Fight) -> Option<&State> {
    f.ext.as_ref().and_then(|b| b.downcast_ref::<State>())
}
fn take(f: &mut Fight) -> Box<dyn std::any::Any + Send + Sync> {
    f.ext.take().expect("the Six's state")
}

/// West of the rift.
pub fn west_of(l: (i32, i32)) -> bool {
    l.0 < RIFT_X
}

/// The brothers standing (their places in `mobs`) in Fight.alive's order: a LinkedHashMap, so in the order they rose,
/// a brother risen again at its end.
pub fn alive(f: &Fight) -> Vec<usize> {
    let mut up: Vec<usize> = (0..f.n).filter(|&k| f.mobs[k].hp > 0 && f.mobs[k].died < 0 && !f.mobs[k].gone).collect();
    up.sort_by_key(|&k| f.mobs[k].x[0]);
    up
}

/// Fight.players, as they came in.
fn players(f: &Fight) -> Vec<usize> {
    state(f).map_or(Vec::new(), |s| s.order.clone())
}

/// Every danger on the floor now (Fight.marks).
pub fn marks(f: &Fight) -> Vec<Mark> {
    let Some(s) = state(f) else { return Vec::new() };
    let now = f.tick;
    let mut out: Vec<Mark> = s.hazards.iter().flat_map(|h| h.tiles.iter().map(move |&t| Mark { tile: t, radius: h.radius, lands: if now < h.at { h.at } else { now + 1 }, max: h.max })).collect();
    if let Some(p) = s.followed {
        if now < s.follow_ends {
            out.push(Mark { tile: f.player(p).w.at(), radius: 1, lands: s.follow_ends, max: COPTER * power(f) });
        }
    }
    out
}

/// Whether hitting mob `k` in melee does nothing now: Dharok soaking, Ahrim in flight.
pub fn shielded(f: &Fight, k: usize) -> bool {
    let Some(s) = state(f) else { return false };
    let id = f.mobs[k].id;
    (id == DHAROK && s.soak_ends != 0) || (id == AHRIM && f.tick < s.flight_ends)
}

/// Fight.reachable: whether party player `i` may fight mob `k`: from his side, unless no player stands there.
pub fn reachable(f: &Fight, k: usize, i: usize) -> bool {
    let side = west_of(f.mobs[k].w.at());
    west_of(f.player(i).w.at()) == side || players(f).iter().all(|&j| west_of(f.player(j).w.at()) != side)
}

/// What the shadow realm multiplies a brother's damage by (all of it but Karil's cloud), now.
fn power(f: &Fight) -> i32 {
    if state(f).is_some_and(|s| f.tick < s.realm_ends) { REALM_POWER } else { 1 }
}

pub fn held(f: &Fight, i: usize) -> bool {
    state(f).is_some_and(|s| s.pinned == Some(i)) || f.player(i).move_lock > f.tick
}

impl Six {
    fn max_hit(f: &Fight, k: usize) -> i32 {
        let m = &f.mobs[k];
        let base = MAX_HIT[at(m.id)];
        let max = if m.id == DHAROK { base + (DHAROK_LAST - base) * (m.max - m.hp) / m.max } else { base };
        max * power(f)
    }

    fn target_for(f: &Fight, s: &State, k: usize) -> Option<usize> {
        let side = west_of(f.mobs[k].w.at());
        // a player down in his death is in Fight.players until the fight lets him go, and n.attack takes him (the
        // brother's pulse then ends on a dead victim)
        let near: Vec<usize> = s.order.clone();
        let mine: Vec<usize> = near.iter().copied().filter(|&i| west_of(f.player(i).w.at()) == side).collect();
        let from = if mine.is_empty() { near } else { mine };
        let c = f.mobs[k].w.at();
        from.into_iter().min_by(|&a, &b| euclid(f.player(a).w.at(), c).total_cmp(&euclid(f.player(b).w.at(), c)))
    }

    /// BossHits.strike: a hit by hand from mob `by` on player `i`, landing in `delay` ticks; `style` the engine's
    /// CombatStyle (none for a hit of no style) and `max` its most, as Boss.struck counts them.
    fn strike(f: &mut Fight, by: usize, i: usize, style: Option<i32>, dmg: i32, delay: i32, max: i32) {
        f.focus(i);
        f.struck(by, style, dmg, delay, max, at(f.mobs[by].id));
        f.hurt(by as u8 + 1, dmg, delay, 0);
    }

    fn rise(f: &mut Fight, s: &mut State, id: i32, hp: i32, k: Option<usize>) {
        let (x, y) = match s.west.iter().position(|&w| w == id) {
            Some(j) => WEST_SPAWNS[j],
            None => EAST_SPAWNS[BROTHERS.iter().filter(|b| !s.west.contains(b)).position(|&b| b == id).unwrap()],
        };
        let dy = if f.tick < s.realm_ends { REALM_DY } else { 0 };
        let mut m = Mob::new(id, (x, y + dy), Some(at(id)));
        (m.walks, m.walk_radius, m.aggressive, m.level, m.death, m.scripted) = (true, 4, false, 650, 3, true);
        (m.hp, m.max) = (hp, hitpoints(f, HITPOINTS));
        m.x[0] = s.rises;
        s.rises += 1;
        match k {
            Some(k) => {
                f.mobs[k] = m;
                f.slots[at(id)] = Some(k);
            }
            None => f.add(m),
        }
    }

    fn shift(f: &mut Fight, s: &mut State, into: bool) {
        s.realm_ends = if into { f.tick + REALM_TICKS } else { 0 };
        if into {
            s.realm_done = true;
        }
        let dy = if into { REALM_DY } else { -REALM_DY };
        for i in s.order.clone() {
            f.focus(i);
            let a = f.p.w.at();
            f.p.teleport = Some((a.0, a.1 + dy));
        }
        for k in alive(f) {
            let a = f.mobs[k].w.at();
            f.mobs[k].teleport = Some((a.0, a.1 + dy));
        }
        // what is marked on the floor goes with it; they land at their own tick, so a special due now waits for that
        s.hazards.clear();
        (s.bound, s.bind_tile) = (None, None);
        s.next_special = s.next_special.max(f.tick + 1);
    }

    fn killed(f: &mut Fight, s: &mut State, k: usize) {
        if s.dead.contains(&k) {
            return;
        }
        let id = f.mobs[k].id;
        s.dead.push(k);
        s.kills += 1;
        s.last_kill = f.tick;
        if id == DHAROK {
            s.soak_ends = 0;
        }
        if id == TORAG {
            Self::unpin(f, s);
        }
        for o in alive(f) {
            f.mobs[o].hp = (f.mobs[o].hp + hitpoints(f, KILL_HEAL)).min(f.mobs[o].max);
        }
        if alive(f).is_empty() {
            // Fight.won: out of the realm, the floor clear, the chest
            if f.tick < s.realm_ends {
                Self::shift(f, s, false);
            }
            (s.over, s.chest) = (true, true);
            s.hazards.clear();
            return;
        }
        if !s.realm_done && s.dead.len() == 3 {
            s.tasks.push((f.tick + 3, Task::Rejoin { into: true }));
        }
    }

    fn unpin(f: &mut Fight, s: &mut State) {
        if let Some(p) = s.pinned.take() {
            f.focus(p);
            f.p.move_lock = 0;
        }
    }

    fn hazard(f: &mut Fight, s: &mut State, h: &Hazard) -> bool {
        let now = f.tick;
        if now < h.at {
            return false;
        }
        if now == h.at {
            if let Some(to) = h.leap {
                if f.mobs[h.by].hp > 0 && f.mobs[h.by].died < 0 && permitted(ground(), to) {
                    f.mobs[h.by].teleport = Some(to);
                }
            }
        }
        for i in s.order.clone() {
            let l = f.player(i).w.at();
            if h.tiles.iter().any(|t| (t.0 - l.0).abs() <= h.radius && (t.1 - l.1).abs() <= h.radius) {
                let d = if h.falls {
                    let off = h.tiles.iter().map(|t| (t.0 - l.0).abs().max((t.1 - l.1).abs())).min().unwrap_or(0);
                    h.max - (h.max - h.lo) * off / h.radius
                } else {
                    f.r.random2(h.lo, h.max + 1)
                };
                Self::strike(f, h.by, i, None, d, 0, h.max);
            }
        }
        let _ = s;
        h.until == 0 || now >= h.until
    }

    fn special(f: &mut Fight, s: &mut State) {
        let up = alive(f);
        if up.is_empty() {
            return;
        }
        let k = up[s.rotation % up.len()];
        s.rotation += 1;
        let Some(p) = Self::target_for(f, s, k) else { return };
        let id = f.mobs[k].id;
        s.turns[at(id)] += 1;
        let turn = s.turns[at(id)];
        let side = west_of(f.mobs[k].w.at());
        // the state is out of the fight while it ticks: [power] by it
        let x = if f.tick < s.realm_ends { REALM_POWER } else { 1 };
        if turn % 2 == 1 {
            match id {
                KARIL => {
                    let from = f.mobs[k].w.at();
                    s.hazards.push(Hazard { by: k, tiles: vec![from], at: f.tick + DASH_TICKS, until: 0, lo: DASH_MIN, max: DASH_MAX, radius: DASH_REACH, leap: None, falls: true });
                    let pl = f.player(p).w.at();
                    if let Some(b) = [(1, 0), (-1, 0), (0, 1), (0, -1)].iter().map(|d| (pl.0 + d.0, pl.1 + d.1)).find(|&t| permitted(ground(), t) && west_of(t) == side && !CHASM.contains(&t.0)) {
                        f.mobs[k].teleport = Some(b);
                    }
                }
                TORAG => {
                    f.focus(p);
                    f.p.w.reset();
                    f.p.clear_pulse();
                    f.p.stop_combat();
                    f.p.move_lock = f.tick + PIN_TICKS;
                    s.pinned = Some(p);
                    s.pin_ends = f.tick + PIN_TICKS;
                    s.pin_dealt = 0;
                    for j in 1..=PIN_TICKS / 2 {
                        s.tasks.push((f.tick + j * 2, Task::Pummel { p, k }));
                    }
                }
                DHAROK => {
                    s.soak_ends = f.tick + 17;
                    s.soaked = 0;
                }
                VERAC if turn % 4 == 1 => {
                    let pl = f.player(p).w.at();
                    let mut tile = pl;
                    for _ in 0..20 {
                        let t = (pl.0 + f.r.random2(-3, 4), pl.1 + f.r.random2(-3, 4));
                        if t != pl && permitted(ground(), t) && west_of(t) == west_of(pl) && !CHASM.contains(&t.0) {
                            tile = t;
                            break;
                        }
                    }
                    s.bound = Some(p);
                    s.bind_tile = Some(tile);
                    s.bind_ends = f.tick + BIND_TICKS;
                }
                VERAC => {
                    s.followed = Some(p);
                    s.follow_ends = f.tick + 7;
                    s.trail.clear();
                    for t in 0..6 {
                        s.tasks.push((f.tick + t.max(1), Task::Trail { p, k, step: t }));
                    }
                    s.tasks.push((f.tick + 7, Task::Trail { p, k, step: 7 }));
                }
                GUTHAN => {
                    let c = f.mobs[k].w.at();
                    if let Some(far) = s.order.clone().into_iter().filter(|&i| west_of(f.player(i).w.at()) == side).max_by(|&a, &b| euclid(f.player(a).w.at(), c).total_cmp(&euclid(f.player(b).w.at(), c))) {
                        s.speared = Some(far);
                        s.spear_ends = f.tick + SPEAR_TICKS;
                    }
                }
                _ => {
                    // Ahrim's flight and pits
                    s.flight_ends = f.tick + 12;
                    let mut tiles = Vec::new();
                    for i in s.order.clone() {
                        let l = f.player(i).w.at();
                        if west_of(l) != side {
                            continue;
                        }
                        tiles.push(l);
                        for _ in 0..2 {
                            tiles.push((l.0 + f.r.random2(-2, 3), l.1 + f.r.random2(-2, 3)));
                        }
                    }
                    tiles.retain(|t| west_of(*t) == side && !CHASM.contains(&t.0));
                    s.hazards.push(Hazard { by: k, tiles, at: f.tick + 3, until: 0, lo: PIT_MAX / 2 * x, max: PIT_MAX * x, radius: 0, leap: None, falls: false });
                }
            }
        } else {
            let meteor = match id {
                GUTHAN => false,
                VERAC => true,
                DHAROK | TORAG => turn % 4 == 0,
                _ => {
                    // the blast
                    let c = f.mobs[k].w.at();
                    f.mobs[k].c.next_attack = f.mobs[k].c.next_attack.max(f.tick) + BLAST_TICKS + 2; // CombatPulse.delayNextAttack
                    f.mobs[k].move_locked = f.tick + BLAST_TICKS + 2;
                    f.mobs[k].w.reset();
                    s.hazards.push(Hazard { by: k, tiles: vec![c], at: f.tick + 2, until: f.tick + 2 + BLAST_TICKS, lo: BLAST_MAX * 2 / 3 * x, max: BLAST_MAX * x, radius: 3, leap: None, falls: false });
                    return;
                }
            };
            if meteor {
                let l = f.player(p).w.at();
                s.hazards.push(Hazard { by: k, tiles: vec![l], at: f.tick + 4, until: 0, lo: METEOR_MAX / 2 * x, max: METEOR_MAX * x, radius: 2, leap: Some(l), falls: false });
            } else {
                let c = f.mobs[k].w.at();
                f.mobs[k].c.next_attack = f.mobs[k].c.next_attack.max(f.tick) + SPIN_TICKS + 2; // CombatPulse.delayNextAttack
                f.mobs[k].move_locked = f.tick + SPIN_TICKS + 2;
                f.mobs[k].w.reset();
                s.hazards.push(Hazard { by: k, tiles: vec![c], at: f.tick + 2, until: f.tick + 2 + SPIN_TICKS, lo: SPIN_MAX * 4 / 5 * x, max: SPIN_MAX * x, radius: 1, leap: None, falls: false });
            }
        }
    }

    fn run_task(f: &mut Fight, s: &mut State, t: Task) {
        let x = if f.tick < s.realm_ends { REALM_POWER } else { 1 };
        match t {
            Task::Pummel { p, k } => {
                if s.pinned == Some(p) && f.mobs[k].hp > 0 && f.mobs[k].died < 0 {
                    // by hand, through protect from melee
                    let d = PUMMEL * x;
                    Self::strike(f, k, p, Some(0), d, 0, d);
                }
            }
            Task::Trail { p, k, step } => {
                if step < 7 {
                    s.trail.push(f.player(p).w.at());
                } else if s.trail.len() >= 3 {
                    let at = s.trail[s.trail.len() - 3];
                    s.hazards.push(Hazard { by: k, tiles: vec![at], at: f.tick, until: 0, lo: COPTER * x, max: COPTER * x, radius: 1, leap: None, falls: false });
                }
            }
            Task::Rejoin { into } => {
                if !s.over {
                    Self::shift(f, s, into);
                }
            }
        }
    }

    fn lair_tick(f: &mut Fight, s: &mut State) {
        if s.over {
            return;
        }
        let now = f.tick;
        if s.order.is_empty() {
            Self::end(f, s);
            return;
        }
        if alive(f).is_empty() {
            return;
        }
        if s.realm_ends != 0 && now == s.realm_ends {
            Self::shift(f, s, false);
        }
        let mut hz = std::mem::take(&mut s.hazards);
        hz.retain(|h| !Self::hazard(f, s, h));
        hz.append(&mut s.hazards);
        s.hazards = hz;
        if s.pinned.is_some() && now >= s.pin_ends {
            Self::unpin(f, s);
        }
        if let (Some(p), Some(tile)) = (s.bound, s.bind_tile) {
            if now >= s.bind_ends || f.player(p).dead {
                (s.bound, s.bind_tile) = (None, None);
            } else if f.player(p).w.at() != tile {
                f.focus(p);
                f.p.prayer_points = (f.p.prayer_points - BIND_DRAIN).max(0.0);
            }
        }
        if let Some(p) = s.speared {
            let x = if now < s.realm_ends { REALM_POWER } else { 1 };
            let g = alive(f).into_iter().find(|&k| f.mobs[k].id == GUTHAN);
            match g {
                Some(g) if !f.player(p).dead && now < s.spear_ends => {
                    let (a, b) = (f.player(p).w.at(), f.mobs[g].w.at());
                    if (a.0 - b.0).abs().max((a.1 - b.1).abs()) <= 1 {
                        Self::strike(f, g, p, None, SPEAR_OUT * x, 0, SPEAR_OUT * x);
                        s.speared = None;
                    } else {
                        Self::strike(f, g, p, None, SPEAR_TICK * x, 0, SPEAR_TICK * x);
                    }
                }
                _ => s.speared = None,
            }
        }
        if s.soak_ends != 0 && now >= s.soak_ends {
            s.soak_ends = 0;
            if let Some(d) = alive(f).into_iter().find(|&k| f.mobs[k].id == DHAROK) {
                if let Some(p) = Self::target_for(f, s, d) {
                    if s.soaked > 0 {
                        let hit = if f.player(p).praying(P_MELEE) { s.soaked / 2 } else { s.soaked };
                        Self::strike(f, d, p, Some(0), hit, 1, s.soaked);
                    }
                }
            }
            s.soaked = 0;
        }
        if !s.dead.is_empty() && now - s.last_kill >= REVIVE_TICKS {
            for k in std::mem::take(&mut s.dead) {
                let id = f.mobs[k].id;
                let hp = hitpoints(f, HITPOINTS) / 2;
                Self::rise(f, s, id, hp, Some(k));
            }
            s.last_kill = now;
        }
        for k in alive(f) {
            // only a brother out of combat (no one has swung at him for 10 s of game clock: NPC.inCombat), and he takes
            // his target every tick, though he fights another: CombatPulse.attack switches him, his timer kept
            if (now - f.mobs[k].swung_at) * 600 < 10_000 {
                continue;
            }
            let Some(p) = Self::target_for(f, s, k) else { continue };
            f.focus(p);
            // n.attack(it) restarts his one CombatPulse: a stopped one still in the Pulser runs on (pvm's mob_attack
            // would add a second, and they pile up); one that ended earlier in the tick is gone, and he gets a new one
            let pulsing = f.q.iter().skip(f.q_live).any(|&e| matches!(e, crate::pvm::Pulse::Combat(w) if w as usize == k + 1));
            if !f.mobs[k].c.running && pulsing {
                let m = &mut f.mobs[k];
                (m.c.victim, m.vp, m.c.timeout, m.c.running) = (0, p as u8, 0, true);
            } else {
                f.mob_attack(k);
            }
        }
        if now >= s.next_special {
            s.next_special = now + SPECIAL_EVERY;
            Self::special(f, s);
        }
        // its runWorldTasks, which stand behind the fight's own pulse in the world's queue
        let mut j = 0;
        while j < s.tasks.len() {
            if s.tasks[j].0 <= now {
                let (_, t) = s.tasks.remove(j);
                Self::run_task(f, s, t);
            } else {
                j += 1;
            }
        }
    }
}

impl Lair for Six {
    fn general(&self) -> &'static General {
        &GENERAL
    }
    fn kit(&self) -> &'static Kit {
        &KIT
    }
    fn ground(&self) -> &'static Ground {
        ground()
    }
    fn sources(&self) -> &'static [&'static str] {
        &SOURCES
    }

    /// RiseOfTheSix.open: a fight of its own on the sides of [LOCKSTEP_DAY] ([set_west] sets another day's), nobody in it
    /// and no brother until [begin].
    fn spawn(&self, f: &mut Fight) {
        f.ext = Some(Box::new(State { west: west(LOCKSTEP_DAY), last_kill: f.tick, next_special: f.tick + SPECIAL_EVERY, started: f.tick, ..State::default() }));
    }

    fn holds(&self, f: &Fight, i: usize) -> bool {
        state(f).map_or(false, |s| s.order.contains(&i))
    }

    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        match f.mobs[k].id {
            // MagicSwingHandler's 10 tiles, RangeSwingHandler's 7 (their definitions set no combat distance)
            AHRIM => f.far_can_swing(k, 10),
            KARIL => f.far_can_swing(k, 7),
            _ => f.melee_can_swing(k as i32 + 1, true),
        }
    }

    /// A brother's swing in the engine's order: his handler rolls at its own max (MagicSwingHandler's random(max), the
    /// others' random(max + 1)); adjustBattleState halves it through the protection prayer (the Shadow's) and the Elysian
    /// takes its share; Boss.swung sees it so, the handler's max its most; at the impact Fight.attacked scales it to his
    /// own max (Dharok's rising) and, in the realm, lands a miss whole, 1 to his max.
    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        let id = f.mobs[k].id;
        let style = match id { AHRIM => 2, KARIL => 1, _ => 0 };
        let max = Self::max_hit(f, k);
        let realm = state(f).is_some_and(|s| f.tick < s.realm_ends);
        let m = f.mobs[k];
        let most = m.max_hit(style);
        let mut hit = if f.m.next_double() < chance(m.accuracy(style), f.player_defence(k, style), 1.0) { f.r.random(if style == 2 { most } else { most + 1 }) } else { 0 };
        let prayed = f.p.praying(OVERHEADS[2 - style as usize]);
        if hit > 0 {
            if prayed {
                hit /= 2;
            }
            hit = crate::formulas::elysian(&mut f.r, f.p.worn()[5], hit);
        }
        let dist = euclid(m.w.at(), f.p.w.at());
        let delay = match style { 0 => 1, 1 => 1 + (dist * 0.3).ceil() as i32, _ => 2 + (dist * 0.5).ceil() as i32 };
        let tick = f.tick;
        f.swung(k, Swing { tick, style, lands: tick + delay, damage: hit, special: false, area: false, through: false, max: most }, Some(prayed), Some(at(id)));
        if hit > 0 && most > 0 {
            hit = hit * max / most;
        }
        if realm && hit <= 0 {
            hit = f.r.random2(1, max + 1);
            if prayed {
                hit /= 2;
            }
        }
        let hit = hit.min(f.p.hp);
        f.send(k as u8 + 1, 0, delay, hit, style, max, 0);
        f.mobs[k].c.next_attack = tick + SPEED[at(id)];
        true
    }

    /// From his side of the rift only, unless no player stands there.
    fn attackable(&self, f: &Fight, k: usize) -> bool {
        reachable(f, k, f.me)
    }

    /// Fight.damage: a realm miss lands, Ahrim in flight turns melee aside and halves magic, Dharok soaks, Torag's pin breaks.
    fn on_swing_at(&self, f: &mut Fight, k: usize, h: &mut Hit) {
        let mut b = take(f);
        let s = b.downcast_mut::<State>().unwrap();
        let id = f.mobs[k].id;
        if f.tick < s.realm_ends && h.est <= 0 {
            h.est = f.r.random2(1, (h.most + 1).max(2));
        }
        if id == AHRIM && f.tick < s.flight_ends {
            match h.style {
                0 => {
                    h.est = 0;
                    h.second = -1;
                }
                2 => h.est /= 2,
                _ => {}
            }
        }
        let hit = h.est.max(0) + h.second.max(0);
        if id == DHAROK && s.soak_ends != 0 {
            s.soaked += hit;
            h.est = 0;
            h.second = -1;
        }
        if id == TORAG && hit > 0 {
            if let Some(p) = s.pinned {
                let me = f.me;
                let side = west_of(f.mobs[k].w.at());
                if me != p || !s.order.iter().any(|&i| i != p && west_of(f.player(i).w.at()) == side) {
                    s.pin_dealt += hit;
                    h.est = 0;
                    h.second = -1;
                    if s.pin_dealt >= hitpoints(f, PIN_BREAK) {
                        Self::unpin(f, s);
                        f.focus(me);
                    }
                }
            }
        }
        // DualWield's two hitsplats land as the one battle state the brother's hooks read (soak, his death): one hit here
        if h.style == 0 && h.second >= 0 {
            h.est = h.est.max(0) + h.second;
            h.second = -1;
        }
        f.ext = Some(b);
    }

    fn on_npc(&self, f: &mut Fight, k: usize, h: &Hit) {
        if f.damage_npc(k, h.est) {
            f.retaliate(k);
        }
    }

    /// Shadow.onDeathStarted: Fight.killed, whatever hit felled him.
    fn fell(&self, f: &mut Fight, k: usize) {
        let mut b = take(f);
        let s = b.downcast_mut::<State>().unwrap();
        Self::killed(f, s, k);
        f.ext = Some(b);
    }

    fn tick(&self, f: &mut Fight, k: usize) {
        if state(f).is_some_and(|s| s.over) && f.mobs[k].hp > 0 {
            f.mobs[k].gone = true;
            return;
        }
        if f.mobs[k].died >= 0 || f.mobs[k].gone {
            return;
        }
        f.mob_tick(k);
    }

    /// Fight.begin's Pulse(1): the fight's tick, every tick until it is over.
    fn tagged(&self, f: &mut Fight, _k: usize, _count: i32, tag: i32) -> bool {
        if tag != TICK {
            return false;
        }
        let mut b = take(f);
        let s = b.downcast_mut::<State>().unwrap();
        let me = f.me;
        Self::lair_tick(f, s);
        let over = s.over;
        f.focus(me);
        f.ext = Some(b);
        !over
    }

    fn slots(&self) -> usize {
        crate::pvm::TEAM_SLOTS
    }
    fn reachable(&self, f: &Fight, s: usize) -> bool {
        f.in_slot(s).map_or(true, |k| reachable(f, k, f.me))
    }
    fn stage(&self) -> Option<&'static dyn crate::stage::Stage> {
        Some(&LAIR)
    }

    /// The portal entered from its side's landing: a teleport to the other side's, which lands at the player's own tick, after
    /// the fight's (a spell or a spin that lands in between finds the player where it stood).
    fn arrived(&self, f: &mut Fight) {
        let dy = if state(f).is_some_and(|s| f.tick < s.realm_ends) { REALM_DY } else { 0 };
        f.p.teleport = Some((if west_of(f.p.w.at()) { EAST_LANDING } else { WEST_LANDING }, PORTAL_Y + dy));
    }

    /// A brother's death sequence over: gone until he rises again.
    fn died(&self, f: &mut Fight, k: usize) {
        f.mobs[k].gone = true;
    }
}

/// Fight.begin: the six rise on their sides, the first special a fight's length in, the fight's own pulse.
pub fn begin(f: &mut Fight) {
    let mut b = take(f);
    let s = b.downcast_mut::<State>().unwrap();
    s.risen = true;
    for id in BROTHERS {
        let hp = hitpoints(f, HITPOINTS);
        Six::rise(f, s, id, hp, None);
    }
    s.last_kill = f.tick;
    s.next_special = f.tick + SPECIAL_EVERY;
    f.ext = Some(b);
    f.submit_tagged(0, TICK);
}

/// Fight.join: party player `i` into the arena, west of the rift or east by turns (the realm's while it is on).
pub fn join(f: &mut Fight, i: usize) {
    let mut b = take(f);
    let s = b.downcast_mut::<State>().unwrap();
    if !s.order.contains(&i) {
        s.order.push(i);
    }
    let (x, y) = ARRIVE[(s.order.len() - 1) % 2];
    let dy = if f.tick < s.realm_ends { REALM_DY } else { 0 };
    f.ext = Some(b);
    f.focus(i);
    f.p.w = crate::path::Walker::new(x, y + dy);
    f.p.teleport = None;
}

/// Fight.leave: party player `i` out of the fight, which ends once nobody is in it.
pub fn leave(f: &mut Fight, i: usize) {
    let mut b = take(f);
    let s = b.downcast_mut::<State>().unwrap();
    s.order.retain(|&j| j != i);
    if s.pinned == Some(i) {
        s.pinned = None;
    }
    if s.bound == Some(i) {
        s.bound = None;
    }
    if s.speared == Some(i) {
        s.speared = None;
    }
    if s.order.is_empty() {
        Six::end(f, s);
    }
    f.ext = Some(b);
}

impl Six {
    /// Fight.end: over, the brothers gone.
    fn end(f: &mut Fight, s: &mut State) {
        s.over = true;
        for k in alive(f) {
            f.mobs[k].gone = true;
        }
        s.hazards.clear();
    }
}

/// The day's sides before the first tick: the brothers moved to theirs.
pub fn set_west(f: &mut Fight, w: [i32; 3]) {
    let mut b = take(f);
    let s = b.downcast_mut::<State>().unwrap();
    s.west = w;
    for k in 0..f.n {
        let id = f.mobs[k].id;
        let (x, y) = match w.iter().position(|&x| x == id) {
            Some(j) => WEST_SPAWNS[j],
            None => EAST_SPAWNS[BROTHERS.iter().filter(|b| !w.contains(b)).position(|&b| b == id).unwrap()],
        };
        f.mobs[k].w = crate::path::Walker::new(x, y);
        f.mobs[k].spawn = (x, y);
    }
    f.ext = Some(b);
}


/// Team.Six: the fight as the seat reads it.
impl crate::stage::Stage for Six {
    fn players(&self, f: &Fight) -> Vec<usize> {
        players(f)
    }
    fn joined(&self, f: &mut Fight, i: usize) {
        join(f, i);
    }
    fn left_fight(&self, f: &mut Fight, i: usize) {
        leave(f, i);
    }
    fn open(&self, f: &mut Fight) {
        f.reopen();
        self.spawn(f);
    }
    fn begin(&self, f: &mut Fight) {
        begin(f);
    }
    fn begun(&self, f: &Fight) -> bool {
        state(f).is_some_and(|s| s.risen)
    }
    fn started(&self, f: &Fight) -> i32 {
        state(f).map_or(f.tick, |s| s.started)
    }
    fn marks(&self, f: &Fight) -> Vec<Mark> {
        marks(f)
    }
    fn held_ticks(&self, f: &Fight, i: usize) -> i32 {
        let Some(s) = state(f) else { return 0 };
        if s.pinned == Some(i) {
            (s.pin_ends - f.tick).max(1)
        } else if f.player(i).move_lock > f.tick {
            1
        } else {
            0
        }
    }
    fn followed(&self, f: &Fight, i: usize) -> i32 {
        state(f).filter(|s| s.followed == Some(i)).map_or(0, |s| (s.follow_ends - f.tick).max(0))
    }
    fn freed(&self, f: &Fight) -> Option<usize> {
        state(f).and_then(|s| s.pinned)
    }
    fn state(&self, f: &Fight, i: usize) -> [f64; 13] {
        let Some(s) = state(f) else { return [0.0; 13] };
        let now = f.tick;
        let b = |v: bool| if v { 1.0 } else { 0.0 };
        let at = f.player(i).w.at();
        let tile = s.bind_tile.filter(|_| s.bound == Some(i) && now < s.bind_ends);
        [0.0, 0.0, 0.0, b(now < s.realm_ends), b(west_of(at)), b(s.soak_ends != 0), b(now < s.flight_ends),
            (s.next_special - now).clamp(0, SPECIAL_EVERY) as f64 / SPECIAL_EVERY as f64, b(s.speared == Some(i)), b(tile.is_some()),
            (tile.map_or(at.0, |t| t.0) - at.0) as f64 / 8.0, (tile.map_or(at.1, |t| t.1) - at.1) as f64 / 8.0, 0.0]
    }
    fn shielded(&self, f: &Fight, slot: usize) -> bool {
        let Some(k) = f.in_slot(slot) else { return false };
        let Some(s) = state(f) else { return false };
        let id = f.mobs[k].id;
        let melee = !f.kit().ranged && f.kit().spell <= 0;
        (id == DHAROK && s.soak_ends != 0) || (id == AHRIM && f.tick < s.flight_ends && melee)
    }
    fn styles(&self, f: &Fight) -> [bool; 3] {
        let up: Vec<i32> = alive(f).into_iter().map(|k| f.mobs[k].id).collect();
        [up.iter().any(|&id| [DHAROK, GUTHAN, TORAG, VERAC].contains(&id)), up.contains(&KARIL), up.contains(&AHRIM)]
    }
    fn won(&self, f: &Fight) -> bool {
        state(f).is_some_and(|s| s.chest)
    }
    fn left(&self, f: &Fight, slot: usize) -> i32 {
        let id = BROTHERS[slot];
        match alive(f).into_iter().find(|&k| f.mobs[k].id == id) {
            Some(k) => f.mobs[k].hp.max(0),
            None => if state(f).is_some_and(|s| s.risen) { 0 } else { hitpoints(f, HITPOINTS) },
        }
    }
    fn whole(&self, f: &Fight) -> i32 {
        hitpoints(f, HITPOINTS) * BROTHERS.len() as i32
    }
    fn over(&self, f: &Fight) -> bool {
        state(f).map_or(true, |s| s.over)
    }
    fn fallen(&self, f: &Fight, i: usize) -> bool {
        state(f).is_some_and(|s| s.fallen.contains(&i))
    }
    fn fall(&self, f: &mut Fight, i: usize) {
        if let Some(s) = f.ext.as_mut().and_then(|b| b.downcast_mut::<State>()) {
            s.fallen.push(i);
        }
    }
    fn clicks(&self, m: i32) -> bool {
        m == 4
    }
    fn one_life(&self) -> bool {
        true
    }
    fn destination(&self, f: &Fight, m: i32) -> Option<(i32, i32)> {
        let s = state(f)?;
        let me = f.me;
        let at = f.p.w.at();
        let dy = if f.tick < s.realm_ends { REALM_DY } else { 0 };
        // the brother a move reads: Guthan while his spear is in this player, the one it fights, else the nearest it may
        let foe = || {
            if s.speared == Some(me) {
                if let Some(k) = alive(f).into_iter().find(|&k| f.mobs[k].id == GUTHAN) {
                    return Some(k);
                }
            }
            let up: Vec<usize> = (0..BROTHERS.len()).filter_map(|sl| f.in_slot(sl)).filter(|&k| f.mobs[k].up(f.tick) && reachable(f, k, me)).collect();
            let victim = f.p.c.victim - 1;
            up.iter().copied().find(|&k| f.p.attacking() && k as i32 == victim)
                .or_else(|| up.iter().copied().min_by_key(|&k| crate::path::cheb(f.mobs[k].w.at(), at)))
        };
        match m {
            1 => {
                let marks = marks(f);
                s.bind_tile.filter(|t| s.bound == Some(me) && f.tick < s.bind_ends && marks.iter().all(|mk| !mk.covers(*t))).or_else(|| f.clear_of(ground(), &marks))
            }
            2 => foe().and_then(|k| f.away_from(ground(), k, 5)),
            3 => foe().and_then(|k| f.beside(ground(), k)),
            4 => Some((PORTAL.0, PORTAL.1 + dy)),
            _ => None,
        }
    }
    /// The portal: a click, the player walks to its side's landing and goes through from there ([Lair::arrived]).
    fn click(&self, f: &mut Fight, m: i32) -> bool {
        if m != 4 {
            return false;
        }
        let Some(s) = state(f) else { return false };
        let dy = if f.tick < s.realm_ends { REALM_DY } else { 0 };
        let west = west_of(f.p.w.at());
        f.p.stop_combat();
        f.packets.push(crate::pvm::Packet::Click(if west { WEST_LANDING } else { EAST_LANDING }, PORTAL_Y + dy));
        true
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::pvm::Cfg;

    /// RiseOfTheSix.torag's pummel: BossHits.strike by hand at the pinned player, PUMMEL whatever he
    /// prays (a manual hit meets no protection prayer).
    #[test]
    fn torags_pummel_goes_through_protect_from_melee() {
        let mut f = Fight::new(&LAIR, 1, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        join(&mut f, 0);
        f.p.prayer_points = 99.0;
        f.p.toggle(P_MELEE);
        assert!(f.p.praying(P_MELEE));
        let k = alive(&f).into_iter().find(|&k| f.mobs[k].id == TORAG).unwrap();
        let hp = f.p.hp;
        let mut b = take(&mut f);
        let s = b.downcast_mut::<State>().unwrap();
        s.pinned = Some(0);
        Six::run_task(&mut f, s, Task::Pummel { p: 0, k });
        f.ext = Some(b);
        assert_eq!(hp - f.p.hp, PUMMEL, "a pummel through protect from melee");
    }

    /// Fight.spin and Fight.blast: the brother stands where his hazard turns (n.locks.lockMovement(SPIN_TICKS + 2), and
    /// BLAST_TICKS + 2), however far his target walks.
    #[test]
    fn a_spin_or_blast_holds_the_brother_on_its_tile() {
        for (id, ticks) in [(GUTHAN, SPIN_TICKS), (AHRIM, BLAST_TICKS)] {
            let mut f = Fight::new(&LAIR, 3, 0, Cfg::default());
            f.party(1);
            f.focus(0);
            f.begin();
            begin(&mut f);
            join(&mut f, 0);
            let k = alive(&f).into_iter().find(|&k| f.mobs[k].id == id).unwrap();
            let mut b = take(&mut f);
            let s = b.downcast_mut::<State>().unwrap();
            s.rotation = alive(&f).iter().position(|&j| j == k).unwrap();
            s.turns[at(id)] = 1;
            Six::special(&mut f, s);
            f.ext = Some(b);
            let (tick, from) = (f.tick, f.mobs[k].w.at());
            assert!(f.mobs[k].move_locked >= tick + ticks + 2, "{id}'s movement locked to {}, not {}", f.mobs[k].move_locked, tick + ticks + 2);
            let far = if west_of(from) { (from.0 - 8, from.1) } else { (from.0 + 8, from.1) };
            f.p.w = crate::path::Walker::new(far.0, far.1);
            f.mobs[k].c.victim = 0;
            for _ in 0..ticks + 1 {
                f.world_tick();
                assert_eq!(f.mobs[k].w.at(), from, "{id} walked off his hazard at tick {}", f.tick - tick);
            }
        }
    }

    /// CombatPulse.delayNextAttack: a spin or blast puts his next swing SPIN_TICKS + 2 (BLAST_TICKS + 2) past the one he
    /// had coming, not past now.
    #[test]
    fn a_spin_or_blast_puts_off_the_swing_he_had_coming() {
        for (id, ticks) in [(GUTHAN, SPIN_TICKS), (AHRIM, BLAST_TICKS)] {
            let mut f = Fight::new(&LAIR, 3, 0, Cfg::default());
            f.party(1);
            f.focus(0);
            f.begin();
            begin(&mut f);
            join(&mut f, 0);
            let k = alive(&f).into_iter().find(|&k| f.mobs[k].id == id).unwrap();
            let coming = f.tick + 3;
            f.mobs[k].c.next_attack = coming;
            let mut b = take(&mut f);
            let s = b.downcast_mut::<State>().unwrap();
            s.rotation = alive(&f).iter().position(|&j| j == k).unwrap();
            s.turns[at(id)] = 1;
            Six::special(&mut f, s);
            f.ext = Some(b);
            assert_eq!(f.mobs[k].c.next_attack, coming + ticks + 2, "{id}'s next swing");
        }
    }

    /// Fight.alive is a LinkedHashMap: a brother risen again stands at its end, after those still standing, and the
    /// specials' turns go by it.
    #[test]
    fn a_risen_brother_takes_his_turn_after_those_standing() {
        let mut f = Fight::new(&LAIR, 3, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        join(&mut f, 0);
        let k = alive(&f)[0];
        let id = f.mobs[k].id;
        f.mobs[k].hp = 0;
        let mut b = take(&mut f);
        let s = b.downcast_mut::<State>().unwrap();
        Six::killed(&mut f, s, k);
        Six::rise(&mut f, s, id, HITPOINTS / 2, Some(k));
        f.ext = Some(b);
        assert_eq!(alive(&f).last(), Some(&k), "{id} risen again stands at {:?}", alive(&f));
    }

    /// Shadow.onDeathStarted: a brother's death counts whatever hit fells him. A spell lands its damage on every target
    /// before any onImpact, and one it fells takes none: the last brother felled by a spell opens the chest all the same.
    #[test]
    fn the_last_brother_felled_by_a_spell_opens_the_chest() {
        let mut f = Fight::new(&LAIR, 5, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        join(&mut f, 0);
        let up = alive(&f);
        let mut b = take(&mut f);
        let s = b.downcast_mut::<State>().unwrap();
        for &k in &up[1..] {
            f.mobs[k].hp = 0;
            Six::killed(&mut f, s, k);
        }
        f.ext = Some(b);
        let k = up[0];
        let hp = f.mobs[k].hp;
        f.send(0, k as u8 + 1, 1, hp, 2, hp, 0);
        for _ in 0..3 {
            f.world_tick();
        }
        assert!(f.mobs[k].died >= 0, "the spell felled him");
        let s = state(&f).unwrap();
        assert_eq!(s.kills, 6, "six kills");
        assert!(s.chest && s.over, "the six down, the chest standing");
    }

    /// Boss.swung: a brother's swing in his combat pulse goes out as one his overhead meets (halved, not through prayer):
    /// only K'ril's slam is through.
    #[test]
    fn a_brothers_swing_is_not_through_prayer() {
        let mut f = Fight::new(&LAIR, 2, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        join(&mut f, 0);
        let mut seen = 0;
        for _ in 0..200 {
            f.world_tick();
            for s in f.inc[..f.ninc].iter().filter(|s| !s.special) {
                assert!(!s.through, "a brother's swing through prayer: {s:?}");
                seen += 1;
            }
        }
        assert!(seen > 0, "no brother swung");
    }

    /// The engine's order for a brother's swing: the handler rolls at its own max, the Shadow halves it through the
    /// protection prayer, Boss.swung sees it so (the handler's max its most), and at the impact Fight.attacked scales it to
    /// his max, double in the realm, where a miss lands too, 1 to that max and halved alike.
    #[test]
    fn a_brothers_swing_reads_as_the_handler_rolled_it_and_lands_as_scaled() {
        let mut f = Fight::new(&LAIR, 4, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        join(&mut f, 0);
        f.p.prayer_points = 99.0;
        f.p.toggle(P_MELEE);
        let k = alive(&f).into_iter().find(|&k| f.mobs[k].id == TORAG).unwrap();
        let (max, most) = (Six::max_hit(&f, k), f.mobs[k].max_hit(0));
        assert!(most > max, "Torag's handler max {most} over his own {max}");
        let (mut seen, mut top) = (0, 0);
        for _ in 0..400 {
            let mut b = take(&mut f);
            b.downcast_mut::<State>().unwrap().realm_ends = f.tick + 100;
            f.ext = Some(b);
            f.p.hp = 99;
            f.ninc = 0;
            f.q.truncate(0);
            for h in f.hits.iter_mut() {
                h.live = false;
            }
            f.mobs[k].c.victim = 0;
            assert!(LAIR.swing(&mut f, k));
            let sw = f.inc[f.ninc - 1];
            assert_eq!(sw.max, most, "the swing's most the handler's");
            seen = seen.max(sw.damage);
            let h = f.hits.iter().find(|h| h.live).unwrap();
            top = top.max(h.est);
        }
        assert!(seen > max / 2, "the swing as rolled at the handler's max and halved, before his own: at most {seen}");
        assert!(top > max / 2 && top <= max, "his max doubled in the realm and halved by protect from melee: at most {top}");
    }

    /// Fight.shift moves the party and the brothers at their own tick: a special due with it waits till they have landed, or
    /// a brother leaps to where they stood before it and is out of reach. A soul bind ends with it: its tile is left behind.
    #[test]
    fn a_special_due_as_the_realm_opens_or_shuts_finds_them_where_they_land() {
        for (id, turn) in [(KARIL, 0), (VERAC, 1)] {
            for into in [true, false] {
                let mut f = Fight::new(&LAIR, 7, 0, Cfg::default());
                f.party(1);
                f.focus(0);
                f.begin();
                begin(&mut f);
                join(&mut f, 0);
                let k = alive(&f).into_iter().find(|&k| f.mobs[k].id == id).unwrap();
                let up = alive(&f).iter().position(|&j| j == k).unwrap();
                let mut b = take(&mut f);
                let s = b.downcast_mut::<State>().unwrap();
                if !into {
                    Six::shift(&mut f, s, true);
                }
                (s.bound, s.bind_tile, s.bind_ends) = (Some(0), Some((30, 30)), f.tick + 100);
                f.ext = Some(b);
                f.world_tick();
                let mut b = take(&mut f);
                let s = b.downcast_mut::<State>().unwrap();
                (s.rotation, s.turns[at(id)], s.next_special) = (up, turn, f.tick + 1);
                if into {
                    s.tasks.push((f.tick + 1, Task::Rejoin { into }));
                } else {
                    s.realm_ends = f.tick + 1;
                }
                f.ext = Some(b);
                for _ in 0..9 {
                    f.p.hp = 99;
                    f.world_tick();
                }
                assert_eq!(f.p.w.at().1 >= REALM_DY, into, "the player in the realm: {into}");
                assert_eq!(f.mobs[k].w.at().1 >= REALM_DY, into, "{id} with them: {into}, at {:?}", f.mobs[k].w.at());
                assert_eq!(state(&f).unwrap().bind_tile, None, "no tile marked on the floor they left");
            }
        }
    }

    /// The portal's Enter (RiseOfTheSix.Listeners): worked from the landing on the player's side, whatever tile near it the
    /// player clicks from, and a teleport, which lands at the player's own tick: a mark that lands in that tick's fight
    /// still hits it.
    #[test]
    fn the_portal_is_entered_from_the_landing_and_crossed_at_the_players_own_tick() {
        let open = |at: (i32, i32)| {
            let mut f = Fight::new(&LAIR, 6, 0, Cfg::default());
            f.party(1);
            f.focus(0);
            f.begin();
            begin(&mut f);
            join(&mut f, 0);
            f.p.w = crate::path::Walker::new(at.0, at.1);
            assert!(crate::stage::Stage::click(&LAIR, &mut f, 4));
            f
        };
        // from beside the landing: the walk there first, then through
        let mut f = open((39, PORTAL_Y - 2));
        f.world_tick();
        assert!(west_of(f.p.w.at()), "through the portal from {:?}, not its landing", f.p.w.at());
        for _ in 0..3 {
            f.world_tick();
        }
        assert_eq!(f.p.w.at(), (EAST_LANDING, PORTAL_Y), "through from the landing");
        // from the landing, as a mark lands on it
        let mut f = open((WEST_LANDING, PORTAL_Y));
        let (hp, at) = (f.p.hp, f.tick);
        let mut b = take(&mut f);
        b.downcast_mut::<State>().unwrap().hazards.push(Hazard { by: 0, tiles: vec![(WEST_LANDING, PORTAL_Y)], at, until: 0, lo: 20, max: 20, radius: 0, leap: None, falls: false });
        f.ext = Some(b);
        f.world_tick();
        assert_eq!(hp - f.p.hp, 20, "the mark that lands as the player goes through");
        assert_eq!(f.p.w.at(), (EAST_LANDING, PORTAL_Y), "across by the tick's end");
    }

    /// RiseOfTheSix.Fight.west: an instance opens on the sides of the game day its clock reads, and a lockstep world's
    /// clock (GameClock.LOCKSTEP_EPOCH) reads 2009-02-01 at an episode's start, whatever the wall clock says.
    #[test]
    fn a_fight_opens_on_the_lockstep_days_sides() {
        let mut f = Fight::new(&LAIR, 1, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        assert_eq!(state(&f).unwrap().west, west(1_233_489_600_000 / 86_400_000));
        for (j, &id) in state(&f).unwrap().west.iter().enumerate() {
            let k = alive(&f).into_iter().find(|&k| f.mobs[k].id == id).unwrap();
            assert_eq!(f.mobs[k].w.at(), WEST_SPAWNS[j], "{} west of the rift", SOURCES[at(id)]);
        }
    }
}
