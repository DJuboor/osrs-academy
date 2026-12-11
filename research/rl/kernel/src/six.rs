//! Rise of the Six (content.minigame.riseofthesix.RiseOfTheSix: R42's boss_six) as a [Lair] for a party: the six shadow
//! brothers, three each side of the chasm by the day's draw, each fighting through the combat pulse at 2013's max hit
//! (Dharok's rising as he falls), a protection prayer halving it (Shadow.getFormattedHit); a special every
//! [SPECIAL_EVERY] ticks by turns (each brother's own on his odd turns, a shared one on his even ones: Karil's dash,
//! Torag's pin, Dharok's soak, Verac's deathcopter and soul bind, Guthan's spear, Ahrim's flight and pits, the spin,
//! the meteor, the blast); a kill heals the others [KILL_HEAL], the third opens the shadow realm (every swing lands) for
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
const MAX_HIT: [i32; 6] = [9, 13, 13, 9, 13, 13];
const SPEED: [i32; 6] = [5, 5, 5, 4, 5, 5];
const KILL_HEAL: i32 = HITPOINTS / 20;
const REVIVE_TICKS: i32 = 50;
const SPECIAL_EVERY: i32 = 12;
const REALM_TICKS: i32 = 25;
const PIT_MAX: i32 = 8;
const DASH_MAX: i32 = 60;
const PIN_TICKS: i32 = 20;
const PUMMEL_MIN: i32 = 2;
const PUMMEL_MAX: i32 = 3;
const BIND_TICKS: i32 = 10;
const BIND_DRAIN: f64 = 5.0;
const SPEAR_TICKS: i32 = 15;
const SPEAR_TICK: i32 = 5;
const SPEAR_OUT: i32 = 10;
const SPIN_TICKS: i32 = 10;
const SPIN_MAX: i32 = 25;
const METEOR_MAX: i32 = 30;
const BLAST_TICKS: i32 = 6;
const BLAST_MAX: i32 = 15;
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

/// RiseOfTheSix.west: the three west of the rift on a day, north to south (Collections.shuffle with Random(day), the first three).
pub fn west(day: i64) -> [i32; 3] {
    let mut b = BROTHERS;
    let mut r = JavaRandom::new(day);
    for i in (1..b.len()).rev() {
        b.swap(i, r.next_int(i as i32 + 1) as usize);
    }
    [b[0], b[1], b[2]]
}

#[derive(Clone, Copy, Debug)]
pub struct Mark {
    pub tile: (i32, i32),
    pub radius: i32,
    pub lands: i32,
    pub max: i32,
}

impl Mark {
    pub fn covers(&self, l: (i32, i32)) -> bool {
        (self.tile.0 - l.0).abs() <= self.radius && (self.tile.1 - l.1).abs() <= self.radius
    }
}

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
    turns: [i32; 6],
    pub realm_ends: i32,
    realm_done: bool,
    pub flight_ends: i32,
    pub soak_ends: i32,
    soaked: i32,
    pub pinned: Option<usize>,
    pin_ends: i32,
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
    /// the tick the lair last ran (it runs from the first brother that ticks: Fight.tick's own pulse)
    ran: i32,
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

/// The brothers standing: (place in `mobs`, id).
pub fn alive(f: &Fight) -> Vec<usize> {
    (0..f.n).filter(|&k| f.mobs[k].hp > 0 && f.mobs[k].died < 0 && !f.mobs[k].gone).collect()
}

fn players(f: &Fight) -> Vec<usize> {
    (0..f.np).filter(|&i| !f.player(i).dead).collect()
}

/// Every danger on the floor now (Fight.marks).
pub fn marks(f: &Fight) -> Vec<Mark> {
    let Some(s) = state(f) else { return Vec::new() };
    let now = f.tick;
    let mut out: Vec<Mark> = s.hazards.iter().flat_map(|h| h.tiles.iter().map(move |&t| Mark { tile: t, radius: h.radius, lands: if now < h.at { h.at } else { now + 1 }, max: h.max })).collect();
    if let Some(p) = s.followed {
        if now < s.follow_ends {
            out.push(Mark { tile: f.player(p).w.at(), radius: 1, lands: s.follow_ends, max: 30 });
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

pub fn held(f: &Fight, i: usize) -> bool {
    state(f).is_some_and(|s| s.pinned == Some(i)) || f.player(i).move_lock > f.tick
}

impl Six {
    fn max_hit(f: &Fight, k: usize) -> i32 {
        let m = &f.mobs[k];
        let base = MAX_HIT[at(m.id)];
        if m.id == DHAROK { base * (2 * HITPOINTS - m.hp) / HITPOINTS } else { base }
    }

    fn target_for(f: &Fight, k: usize) -> Option<usize> {
        let side = west_of(f.mobs[k].w.at());
        let near = players(f);
        let mine: Vec<usize> = near.iter().copied().filter(|&i| west_of(f.player(i).w.at()) == side).collect();
        let from = if mine.is_empty() { near } else { mine };
        let c = f.mobs[k].w.at();
        from.into_iter().min_by(|&a, &b| euclid(f.player(a).w.at(), c).total_cmp(&euclid(f.player(b).w.at(), c)))
    }

    /// BossHits.strike: a manual hit on player `i`.
    fn strike(f: &mut Fight, by: usize, i: usize, dmg: i32) {
        f.focus(i);
        f.hurt(by as u8 + 1, dmg, 0, 0);
    }

    fn rise(f: &mut Fight, s: &State, id: i32, hp: i32, k: Option<usize>) {
        let (x, y) = match s.west.iter().position(|&w| w == id) {
            Some(j) => WEST_SPAWNS[j],
            None => EAST_SPAWNS[BROTHERS.iter().filter(|b| !s.west.contains(b)).position(|&b| b == id).unwrap()],
        };
        let dy = if f.tick < s.realm_ends { REALM_DY } else { 0 };
        let mut m = Mob::new(id, (x, y + dy), None);
        (m.walks, m.walk_radius, m.aggressive, m.level, m.death, m.scripted) = (true, 4, false, 650, 3, true);
        m.hp = hp;
        match k {
            Some(k) => {
                f.mobs[k] = m;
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
        for i in players(f) {
            f.focus(i);
            let a = f.p.w.at();
            f.p.teleport = Some((a.0, a.1 + dy));
        }
        for k in alive(f) {
            let a = f.mobs[k].w.at();
            f.mobs[k].teleport = Some((a.0, a.1 + dy));
        }
        s.hazards.clear();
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
            f.mobs[o].hp = (f.mobs[o].hp + KILL_HEAL).min(f.mobs[o].max);
        }
        if alive(f).is_empty() {
            s.over = true;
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
        for i in players(f) {
            let l = f.player(i).w.at();
            if h.tiles.iter().any(|t| (t.0 - l.0).abs() <= h.radius && (t.1 - l.1).abs() <= h.radius) {
                let d = f.r.random2(h.lo, h.max + 1);
                Self::strike(f, h.by, i, d);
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
        let Some(p) = Self::target_for(f, k) else { return };
        let id = f.mobs[k].id;
        s.turns[at(id)] += 1;
        let turn = s.turns[at(id)];
        let side = west_of(f.mobs[k].w.at());
        if turn % 2 == 1 {
            match id {
                KARIL => {
                    let from = f.mobs[k].w.at();
                    s.hazards.push(Hazard { by: k, tiles: vec![from], at: f.tick + 3, until: 0, lo: DASH_MAX / 2, max: DASH_MAX, radius: 4, leap: None });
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
                    if let Some(far) = players(f).into_iter().filter(|&i| west_of(f.player(i).w.at()) == side).max_by(|&a, &b| euclid(f.player(a).w.at(), c).total_cmp(&euclid(f.player(b).w.at(), c))) {
                        s.speared = Some(far);
                        s.spear_ends = f.tick + SPEAR_TICKS;
                    }
                }
                _ => {
                    // Ahrim's flight and pits
                    s.flight_ends = f.tick + 12;
                    let mut tiles = Vec::new();
                    for i in players(f) {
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
                    s.hazards.push(Hazard { by: k, tiles, at: f.tick + 3, until: 0, lo: PIT_MAX / 2, max: PIT_MAX, radius: 0, leap: None });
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
                    f.mobs[k].c.next_attack = f.mobs[k].c.next_attack.max(f.tick + BLAST_TICKS + 2);
                    s.hazards.push(Hazard { by: k, tiles: vec![c], at: f.tick + 2, until: f.tick + 2 + BLAST_TICKS, lo: BLAST_MAX * 2 / 3, max: BLAST_MAX, radius: 2, leap: None });
                    return;
                }
            };
            if meteor {
                let l = f.player(p).w.at();
                s.hazards.push(Hazard { by: k, tiles: vec![l], at: f.tick + 4, until: 0, lo: METEOR_MAX / 2, max: METEOR_MAX, radius: 2, leap: Some(l) });
            } else {
                let c = f.mobs[k].w.at();
                f.mobs[k].c.next_attack = f.mobs[k].c.next_attack.max(f.tick + SPIN_TICKS + 2);
                f.mobs[k].w.reset();
                s.hazards.push(Hazard { by: k, tiles: vec![c], at: f.tick + 2, until: f.tick + 2 + SPIN_TICKS, lo: SPIN_MAX * 4 / 5, max: SPIN_MAX, radius: 1, leap: None });
            }
        }
    }

    fn run_task(f: &mut Fight, s: &mut State, t: Task) {
        match t {
            Task::Pummel { p, k } => {
                if s.pinned == Some(p) && f.mobs[k].hp > 0 && f.mobs[k].died < 0 {
                    let d = f.r.random2(PUMMEL_MIN, PUMMEL_MAX + 1);
                    let d = if f.player(p).praying(P_MELEE) { d / 2 } else { d };
                    Self::strike(f, k, p, d);
                }
            }
            Task::Trail { p, k, step } => {
                if step < 7 {
                    s.trail.push(f.player(p).w.at());
                } else if s.trail.len() >= 3 {
                    let at = s.trail[s.trail.len() - 3];
                    s.hazards.push(Hazard { by: k, tiles: vec![at], at: f.tick, until: 0, lo: 30, max: 30, radius: 1, leap: None });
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
        if players(f).is_empty() {
            s.over = true;
            return;
        }
        let mut j = 0;
        while j < s.tasks.len() {
            if s.tasks[j].0 <= now {
                let (_, t) = s.tasks.remove(j);
                Self::run_task(f, s, t);
            } else {
                j += 1;
            }
        }
        if alive(f).is_empty() {
            return;
        }
        if s.realm_ends != 0 && now >= s.realm_ends {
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
            let g = alive(f).into_iter().find(|&k| f.mobs[k].id == GUTHAN);
            match g {
                Some(g) if !f.player(p).dead && now < s.spear_ends => {
                    let (a, b) = (f.player(p).w.at(), f.mobs[g].w.at());
                    if (a.0 - b.0).abs().max((a.1 - b.1).abs()) <= 1 {
                        Self::strike(f, g, p, SPEAR_OUT);
                        s.speared = None;
                    } else {
                        Self::strike(f, g, p, SPEAR_TICK);
                    }
                }
                _ => s.speared = None,
            }
        }
        if s.soak_ends != 0 && now >= s.soak_ends {
            s.soak_ends = 0;
            if let Some(d) = alive(f).into_iter().find(|&k| f.mobs[k].id == DHAROK) {
                if let Some(p) = Self::target_for(f, d) {
                    if s.soaked > 0 {
                        let hit = if f.player(p).praying(P_MELEE) { s.soaked / 2 } else { s.soaked };
                        f.focus(p);
                        f.hurt(d as u8 + 1, hit, 1, 0);
                    }
                }
            }
            s.soaked = 0;
        }
        if !s.dead.is_empty() && now - s.last_kill >= REVIVE_TICKS {
            for k in std::mem::take(&mut s.dead) {
                let id = f.mobs[k].id;
                Self::rise(f, s, id, HITPOINTS / 2, Some(k));
            }
            s.last_kill = now;
        }
        for k in alive(f) {
            // n.attack(it) restarts his one CombatPulse: a stopped one still in the Pulser runs on (pvm's mob_attack
            // would add a second, and they pile up)
            let pulsing = f.q.iter().any(|&e| matches!(e, crate::pvm::Pulse::Combat(w) if w as usize == k + 1));
            if !f.mobs[k].c.running && pulsing {
                if let Some(p) = Self::target_for(f, k) {
                    f.focus(p);
                    let m = &mut f.mobs[k];
                    (m.c.victim, m.vp, m.c.timeout, m.c.running) = (0, p as u8, 0, true);
                }
            } else if !f.mobs[k].c.running {
                if let Some(p) = Self::target_for(f, k) {
                    f.focus(p);
                    f.mob_attack(k);
                }
            }
        }
        if now >= s.next_special {
            s.next_special = now + SPECIAL_EVERY;
            Self::special(f, s);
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

    /// Fight.begin with launch day's sides ([set_west] sets a day's before the first tick).
    fn spawn(&self, f: &mut Fight) {
        let s = State { west: [AHRIM, DHAROK, GUTHAN], last_kill: f.tick, next_special: f.tick + SPECIAL_EVERY, ..State::default() };
        for id in BROTHERS {
            Self::rise(f, &s, id, HITPOINTS, None);
        }
        f.ext = Some(Box::new(s));
    }

    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        match f.mobs[k].id {
            AHRIM | KARIL => f.far_can_swing(k, 8),
            _ => f.melee_can_swing(k as i32 + 1, true),
        }
    }

    /// A brother's swing at his max (Dharok's rising), half through the protection prayer, every swing landing in the realm.
    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        let id = f.mobs[k].id;
        let style = match id { AHRIM => 2, KARIL => 1, _ => 0 };
        let max = Self::max_hit(f, k);
        let realm = state(f).is_some_and(|s| f.tick < s.realm_ends);
        let m = f.mobs[k];
        let mut hit = if f.m.next_double() < chance(m.accuracy(style), f.player_defence(k, style), 1.0) { f.r.random(max + 1) } else { 0 };
        if realm && hit <= 0 {
            hit = f.r.random2(1, max + 1);
        }
        let rolled = hit; // adjustBattleState formats a hit over 0 after checkImpact's realm floor
        let prayed = f.p.praying(OVERHEADS[2 - style as usize]);
        if prayed {
            hit /= 2;
        }
        if rolled > 0 {
            hit = crate::formulas::elysian(&mut f.r, f.p.worn()[5], hit);
        }
        let hit = hit.min(f.p.hp);
        let dist = euclid(m.w.at(), f.p.w.at());
        let delay = match style { 0 => 1, 1 => 1 + (dist * 0.3).ceil() as i32, _ => 2 + (dist * 0.5).ceil() as i32 };
        let tick = f.tick;
        f.swung(k, Swing { tick, style, lands: tick + delay, damage: hit, special: false, area: false, through: true, max }, Some(prayed), Some(at(id)));
        f.send(k as u8 + 1, 0, delay, hit, style, max, 0);
        f.mobs[k].c.next_attack = tick + SPEED[at(id)];
        true
    }

    /// From his side of the rift only, unless no player stands there.
    fn attackable(&self, f: &Fight, k: usize) -> bool {
        let side = west_of(f.mobs[k].w.at());
        west_of(f.p.w.at()) == side || (0..f.np).all(|i| f.player(i).dead || west_of(f.player(i).w.at()) != side)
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
                if me != p || !(0..f.np).any(|i| i != p && !f.player(i).dead && west_of(f.player(i).w.at()) == side) {
                    Self::unpin(f, s);
                    f.focus(me);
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
        } else {
            let mut b = take(f);
            let s = b.downcast_mut::<State>().unwrap();
            Self::killed(f, s, k);
            f.ext = Some(b);
        }
    }

    fn tick(&self, f: &mut Fight, k: usize) {
        if state(f).is_some_and(|s| s.ran != f.tick) {
            let mut b = take(f);
            let s = b.downcast_mut::<State>().unwrap();
            let me = f.me;
            s.ran = f.tick;
            Self::lair_tick(f, s);
            f.focus(me);
            f.ext = Some(b);
        }
        if f.mobs[k].died >= 0 || f.mobs[k].gone {
            return;
        }
        f.mob_tick(k);
    }

    /// A brother's death sequence over: gone until he rises again.
    fn died(&self, f: &mut Fight, k: usize) {
        f.mobs[k].gone = true;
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

