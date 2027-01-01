//! Clan Wars (platform.rl.ClanWarsRl over content.minigame.clanwars.ClanWarsActivityPlugin) as two clans of sides on
//! one fight: the duel's tick (engine.rs, space.rs) for each side against whichever enemy it attacks, on Plateau's ground
//! in the original map's tiles (a war's copy moved back), and this module is what the war adds: the clans (seats
//! alternating, the challenger's south), the start at each clan's start box (the plugin's join: `at`), the plugin's rule
//! that only a fighter of the other clan is attacked, the knock-out (a death is out, to its clan's viewing room; the
//! last clan standing wins), each side's focus (its partner: the one its duel row, masks and clicks are about), the
//! `clanwars` entry over the enemies and clanmates in each seat's view (super::sight), the war's end paid.

use super::*;
use crate::build::{MATE, SHOWN};
use crate::path::{permitted, Ground};
use std::sync::OnceLock;

/// A war's budget (ClanWarsRl.BUDGET): a knock-out war has no clock of its own.
pub const BUDGET: i32 = 1000;
/// The most seats a war takes, twenty a side.
pub const MAX: usize = 40;
pub const SIDE: usize = MAX / 2;
/// The entry's slots: every enemy (the target head's choices) and every clanmate a war holds, those the seat sees
/// filling them (ClanWarsRl.FOES, ALLIES).
pub const FOES: usize = SIDE;
pub const ALLIES: usize = SIDE - 1;
/// The attackers column's scale (ClanWarsRl.ATTACKERS).
const ATTACKERS: f64 = 7.0;
/// A walk's leg toward or away from the focus, in tiles.
pub const LEG: i32 = 16;
/// Plateau's copy (ClanWarsArena.PLATEAU.copy): its south-west corner and size, the ground clanwars_data.txt holds.
pub const COPY: (i32, i32) = (2816, 5888);
const W: i32 = 128;
const H: i32 = 64;
/// The multi-combat field the walk's legs stay on (x0, y0, x1, y1 inclusive).
pub const FIELD: (i32, i32, i32, i32) = (2856, 5893, 2912, 5948);
/// Each clan's start box (the challenger's south) and viewing room.
pub const START: [(i32, i32, i32, i32); 2] = [(2880, 5900, 2884, 5901), (2880, 5939, 2884, 5940)];
pub const VIEW: [(i32, i32, i32, i32); 2] = [(2847, 5897, 2853, 5916), (2847, 5922, 2853, 5944)];
/// The field's middle, which the entry's tiles count from, and their scale.
pub const MIDDLE: (i32, i32) = (2882, 5920);
pub const SPAN: f64 = 32.0;
/// ClanWarsRl.KIT: where a war's players are kitted, ten a row.
pub const KIT: (i32, i32) = (2818, 5890);
/// DeathTask's wait: the player's death animation's length in ticks.
pub const DEATH_TICKS: i32 = 4;
/// ClanWarsRl.HEADS: attack, melee, mage, potion, food, karambwan, prayer, walk, target.
pub const HEADS: [usize; 9] = [4, 6, 3, 7, 2, 2, 5, 12, 1 + FOES];
pub const MASKS: usize = 42 + FOES;
const GLOBAL: usize = 12;
const SLOT: usize = 18;
pub const COLS: usize = GLOBAL + SLOT * (FOES + ALLIES);
/// DuelMacro's row (self 316, opponent 61, events 7, fight 60, kit 23), the clanwars entry, player_builds, the
/// build entry's 15, the privileged 21.
pub const ROW: usize = MACRO + COLS + PLAYERS + super::TAIL;
/// The player_builds entry: the styles each enemy shows; a clanmate's styles and levels, and whether it can freeze.
const PLAYERS: usize = SHOWN * FOES + (MATE + 1) * ALLIES;
const MACRO: usize = 467;
/// The duel's own width: the hitpoints a row's hits took (its last float) are read for every task.
pub const INFO: usize = super::INFO;
const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];
/// duel_macro's opponent and fight entries in the row: read as none while the focus is out of view.
const OPPONENT: (usize, usize) = (316, 377);
const FIGHT: (usize, usize) = (384, 444);
/// events' opponent columns (ate, drank, switched): after its damage dealt and taken
const EVENTS: usize = 377 + 2;

/// The render (super::sight): each seat's view of the others, on the war's one plane.
pub(crate) fn sight(f: &mut Fight) {
    let n = f.p.len();
    super::sight::players(f, n, |f, j| (f.p[j].x, f.p[j].y, 0), |_, _, _| false);
}

/// Plateau's ground in the original map's tiles (clanwars_data.txt, KernelClanWarsGoldenTest's).
pub fn ground() -> &'static Ground {
    static G: OnceLock<Ground> = OnceLock::new();
    G.get_or_init(|| {
        let mut g = String::new();
        for line in include_str!("../../tests/golden/clanwars_data.txt").lines() {
            let t: Vec<&str> = line.split_whitespace().collect();
            if t.first() == Some(&"g") {
                let n = |k: usize| -> i32 { t[k].parse().unwrap() };
                g += &format!("g {} {} {} {} {}\n", COPY.0 + n(1), COPY.1 + n(2), COPY.1 + n(3), t[4], t[5]);
            }
        }
        Ground::read(&g, "g", COPY.0, COPY.0 + W, COPY.1, COPY.1 + H)
    })
}

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
/// Kotlin's roundToInt (Math.round).
fn round(x: f64) -> i32 {
    (x + 0.5).floor() as i32
}
/// A seat's clan: 0 the challenger's (south), 1 the challenged (north).
pub fn side(i: usize) -> usize {
    i % 2
}
/// ClanWarsRl.first: the seat seat i starts focused on (the next, always of the other clan).
pub fn first(i: usize, n: usize) -> usize {
    (i + 1) % n
}

/// A war as the plugin and ClanWarsRl.War keep it.
#[derive(Clone, Debug)]
pub struct War {
    pub n: usize,
    /// in its clan's fighters
    pub fighting: [bool; MAX],
    /// the tick each one's death began (DeathTask's tick:death), -1 for none
    pub dying: [i32; MAX],
    /// impacts are refused until this tick (ImpactHandler's disabled ticks)
    pub shield: [i32; MAX],
    /// the order each seat was knocked out in, -1 while it fights; whether its seat is paid
    pub out: [i32; MAX],
    pub paid: [bool; MAX],
    pub outs: i32,
    /// the knocked out in the order they went (the plugin's knockedOut)
    pub gone: Vec<u8>,
    pub over: bool,
    /// the clan that won (-1 none: a draw)
    pub winner: i8,
    /// each clan's fighters as the war last stood, and its kills
    pub standing: [i32; 2],
    pub kills: [i32; 2],
}

impl War {
    fn new(n: usize) -> War {
        War { n, fighting: [false; MAX], dying: [-1; MAX], shield: [0; MAX], out: [-1; MAX], paid: [false; MAX], outs: 0, gone: Vec::new(), over: false, winner: -1, standing: [0; 2], kills: [0; 2] }
    }
}

fn r(f: &Fight) -> &War {
    f.cl.as_deref().unwrap()
}
fn rm(f: &mut Fight) -> &mut War {
    f.cl.as_deref_mut().unwrap()
}

/// The plugin's `at`: a tile of `b` drawn from the generator (ZoneBorders.getRandomLoc, x then y) where a teleport may
/// land, at most 20 tries, else the box's corner.
fn at(f: &mut Fight, b: (i32, i32, i32, i32)) -> (i32, i32) {
    for _ in 0..20 {
        let x = if b.2 == b.0 { b.0 } else { b.0 + f.r.next_int(b.2 - b.0 + 1) };
        let y = if b.3 == b.1 { b.1 } else { b.1 + f.r.next_int(b.3 - b.1 + 1) };
        if permitted(ground(), (x, y)) {
            return (x, y);
        }
    }
    (b.0, b.1)
}

// ---- the engine's hooks (engine.rs) ----

fn dead(f: &Fight, i: usize) -> bool {
    r(f).dying[i] >= 0
}
/// CombatPulse.pulse's first check: it or its victim in its death.
pub(crate) fn dying(f: &Fight, i: usize) -> bool {
    dead(f, i) || dead(f, f.target(i))
}
/// A swing's hit pulse at its turn: its attacker or its victim in its death, and it is dropped.
pub(crate) fn dropped(f: &Fight, by: usize, to: usize) -> bool {
    dead(f, by) || dead(f, to)
}
/// A side in its death (DeathTask's lock): its clicks are refused.
pub(crate) fn locked(f: &Fight, i: usize) -> bool {
    dead(f, i)
}
pub(crate) fn shielded(f: &Fight, v: usize) -> bool {
    r(f).shield[v] > f.tick
}
/// The plugin's continueAttack: a fighter attacks only a fighter of the other clan.
pub(crate) fn attackable(f: &Fight, i: usize) -> bool {
    let (g, t) = (r(f), f.target(i));
    g.fighting[i] && g.fighting[t] && side(i) != side(t)
}
/// findMultihitTargets on the field: the other clan's fighters in the 3x3 about o (not dying), in
/// RegionManager.getLocalEntities' order (the 3x3 of chunks about o's, column by column, each chunk's players in the
/// order they came into it).
pub(crate) fn multihit(f: &Fight, i: usize, o: usize) -> Vec<usize> {
    let (t, n) = ((f.p[o].x, f.p[o].y), f.p.len());
    let mut out = Vec::new();
    for cx in (t.0 >> 3) - 1..=(t.0 >> 3) + 1 {
        for cy in (t.1 >> 3) - 1..=(t.1 >> 3) + 1 {
            let mut here: Vec<usize> = (0..n).filter(|&j| (f.p[j].x >> 3, f.p[j].y >> 3) == (cx, cy)).collect();
            here.sort_by_key(|&j| f.p[j].chunk_seq);
            out.extend(here.into_iter().filter(|&j| j != i && j != o && cheb((f.p[j].x, f.p[j].y), t) <= 1 && r(f).fighting[j] && side(j) != side(i) && !dead(f, j)));
        }
    }
    out.truncate(8);
    out
}

/// ImpactHandler: a side at 0 hitpoints starts its death (DeathTask.start): what it was doing stops, it cannot be hit.
pub(crate) fn fall(f: &mut Fight, v: usize) {
    let tick = f.tick;
    if r(f).dying[v] >= 0 {
        return;
    }
    (rm(f).dying[v], rm(f).shield[v]) = (tick, tick + 50);
    let p = &mut f.p[v];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.clear_pulse(tick);
    f.q.push(Pulse::ClDeath(v as u8));
}

/// DeathTask.exec, then stop: Player.finalizeDeath in the war's safe zone (nothing lost, everything restored), the
/// plugin's death: a kill to the other clan, the fighter out to its clan's viewing room (`at`, the war's generator), the
/// knock-out's check (a clan with no fighter left loses; both, a draw).
/// Player.fullRestore: stats to their levels, prayers off, full special and run energy.
fn restore(p: &mut Fighter) {
    (p.spec_energy, p.run_energy, p.spec_on) = (100, 100.0, false);
    p.nprayers = 0;
    p.prayed();
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP];
    p.prayer_points = p.fixed[PRAY] as f64;
    (p.frozen, p.immune, p.poison) = (0, 0, 0);
}

pub(crate) fn death_pulse(f: &mut Fight, v: usize) -> bool {
    let tick = f.tick;
    if r(f).dying[v] > tick - DEATH_TICKS {
        return true;
    }
    let g = rm(f);
    (g.dying[v], g.shield[v]) = (-1, tick + 4);
    let s = side(v);
    restore(&mut f.p[v]);
    f.p[v].hurt_by = -1;
    if r(f).over {
        return false;
    }
    let was = r(f).fighting[v];
    if was {
        let g = rm(f);
        g.kills[1 - s] += 1;
        g.fighting[v] = false;
        g.gone.push(v as u8);
    }
    let to = at(f, VIEW[s]);
    f.p[v].teleport = Some(to);
    if was {
        let g = rm(f);
        let left = |c: usize| (0..g.n).any(|k| side(k) == c && g.fighting[k]);
        let (a, b) = (left(0), left(1));
        if !a || !b {
            g.winner = if a { 0 } else if b { 1 } else { -1 };
            for c in 0..2 {
                g.standing[c] = (0..g.n).filter(|&k| side(k) == c && g.fighting[k]).count() as i32;
            }
            g.over = true;
            g.fighting = [false; MAX];
            // finish's fullRestore for everyone in the war: a boost above the level is taken off
            for p in f.p.iter_mut() {
                restore(p);
            }
        }
    }
    false
}

impl Fight {
    fn wr(&self) -> &War {
        r(self)
    }
    /// ClanWarsRl's dying: in its death, or at no hitpoints.
    fn cl_dying(&self, i: usize) -> bool {
        dead(self, i) || self.p[i].hp <= 0
    }
    /// ClanWarsRl.live: a fighter on the war's map (its start landed), not dying.
    fn cl_live(&self, i: usize) -> bool {
        !self.wr().over && self.wr().fighting[i] && !self.cl_dying(i) && self.p[i].teleport.is_none()
    }
    fn cl_tile(&self, i: usize) -> (i32, i32) {
        (self.p[i].x, self.p[i].y)
    }
    /// A tile kept to the field.
    fn field(&self, (x, y): (i32, i32)) -> (i32, i32) {
        (x.clamp(FIELD.0, FIELD.2), y.clamp(FIELD.1, FIELD.3))
    }
    /// A leg toward (1) or away from (-1) `to`, at most [LEG] tiles, kept to the field.
    fn cl_leg(&self, i: usize, to: (i32, i32), sign: i32) -> (i32, i32) {
        let p = self.cl_tile(i);
        let (dx, dy) = ((to.0 - p.0) * sign, (to.1 - p.1) * sign);
        let d = dx.abs().max(dy.abs());
        if d <= LEG {
            return self.field((p.0 + dx, p.1 + dy));
        }
        self.field((p.0 + round(dx as f64 * LEG as f64 / d as f64), p.1 + round(dy as f64 * LEG as f64 / d as f64)))
    }
    /// Duel.refocus: side i's partner from now on o, what Duel.begin takes of an opponent read from o as it stands.
    fn cl_refocus(&mut self, i: usize, o: usize) {
        if self.foe(i) == o {
            return;
        }
        let (food, combo, doses, weapon) = { let q = &self.p[o]; let ob = &q.build; (q.count(ob.food), q.count(ob.combo), q.all_doses(ob), q.weapon()) };
        let p = &mut self.p[i];
        p.foe = o as u8;
        p.last_opp = (food + combo, doses, weapon);
        (p.opp_food, p.opp_combo, p.opp_doses) = (food, combo, doses);
    }
    fn cl_attacking_on(&self, o: usize, v: usize) -> bool {
        self.p[o].attacking() && self.target(o) == v
    }
    /// ClanWarsRl.sees: seat i's view holds j (super::sight).
    fn cl_sees(&self, i: usize, j: usize) -> bool {
        super::sight::sees(self, i, j)
    }
    /// ClanWarsRl.nearest: the fighters of clan c in seat i's view other than itself, nearest first (then the lower seat), at most k.
    fn cl_nearest(&self, i: usize, c: usize, k: usize) -> Vec<usize> {
        let (me, fighting) = (self.cl_tile(i), &self.wr().fighting);
        let (mut v, mut n) = ([(0i32, 0usize); 64], 0); // a view holds at most 64 (super::sight)
        for j in (0..self.p.len()).filter(|&j| j != i && side(j) == c && fighting[j] && self.cl_sees(i, j)) {
            v[n] = (cheb(self.cl_tile(j), me), j);
            n += 1;
        }
        v[..n].sort_unstable();
        v[..n.min(k)].iter().map(|x| x.1).collect()
    }

    /// ClanWarsRl.masks for side i (after its row).
    pub fn cl_masks(&self, i: usize, out: &mut [i8]) {
        self.cl_masks_with(i, &self.cl_nearest(i, 1 - side(i), FOES), out)
    }
    /// cl_masks with its nearest enemies (cl_nearest's) given.
    fn cl_masks_with(&self, i: usize, foes: &[usize], out: &mut [i8]) {
        if !self.wr().fighting[i] || self.wr().over {
            let mut k = 0;
            for &n in HEADS.iter() {
                for j in 0..n {
                    out[k] = (j == 0) as i8;
                    k += 1;
                }
            }
            return;
        }
        let live = self.cl_live(i);
        let seen = self.cl_sees(i, self.foe(i)); // an attack and a leg at the focus need it in view
        let mut m = [0i8; super::MASKS];
        self.masks(i, &mut m);
        let mut k = 0;
        let mut put = |v: bool| {
            out[k] = v as i8;
            k += 1;
        };
        let h = &super::HEAD_AT;
        for (k, (at, n)) in [(h[0], 4usize), (h[1], 6), (h[2], 3), (h[3], 7), (h[4], 2), (h[5], 2), (h[8], 5)].into_iter().enumerate() {
            let open = live && (k > 2 || seen); // attack, melee and mage only at a focus in view
            for j in 0..n {
                put(if open { if at == 0 && j == 0 { true } else { m[at + j] != 0 } } else { j == 0 });
            }
        }
        let walk = live && self.p[i].frozen_ticks(self.tick) == 0;
        put(true);
        for w in 1..12 {
            put(walk && (seen || w != 9 && w != 11));
        }
        put(true);
        for s in 0..FOES {
            put(live && foes.get(s).is_some_and(|&j| !self.cl_dying(j)));
        }
    }

    /// ClanWarsRl.act for side i: one integer a head.
    pub fn cl_act(&mut self, i: usize, a: &[i32]) {
        if !self.cl_live(i) {
            return;
        }
        let t = a[8];
        if (1..=FOES as i32).contains(&t) {
            if let Some(&j) = self.cl_nearest(i, 1 - side(i), FOES).get(t as usize - 1) {
                if !self.cl_dying(j) {
                    self.cl_refocus(i, j);
                }
            }
        }
        let o = self.foe(i);
        let seen = self.cl_sees(i, o);
        let to = if self.p[i].frozen_ticks(self.tick) > 0 {
            None
        } else {
            match a[7] {
                w @ 1..=8 => Some(self.field((self.p[i].x + DIRS[w as usize - 1].0, self.p[i].y + DIRS[w as usize - 1].1))),
                9 if seen => Some(self.cl_leg(i, self.cl_tile(o), 1)),
                10 => Some(self.cl_leg(i, MIDDLE, 1)),
                11 if seen => Some(self.cl_leg(i, self.cl_tile(o), -1)),
                _ => None,
            }
        };
        let macro_act = if seen { [a[0], a[1], a[2], a[3], a[4], a[5], 0, 0, a[6], 0] } else { [0, 0, 0, a[3], a[4], a[5], 0, 0, a[6], 0] };
        self.act_walk(i, &macro_act, to);
    }

    /// ClanWarsRl.arrays: side i's row (duel_macro's against its focus, the clanwars entry, the privileged block) and
    /// masks; a side out of the war waits (ClanWarsRl.waiting).
    pub fn cl_observe(&mut self, i: usize, step_ticks: i32, row: &mut [f32], mask: &mut [i8]) {
        if !self.wr().fighting[i] || self.wr().over {
            row.fill(0.0);
            self.cl_masks(i, mask);
            return;
        }
        self.derived();
        self.observe(i, step_ticks, &mut row[..super::ROW]);
        row.copy_within(super::BUILD_AT..super::ROW, MACRO + COLS + PLAYERS); // the build entry and the privileged block last, duel_macro's venge, clicks and gear left out
        row[MACRO + COLS..MACRO + COLS + PLAYERS].fill(0.0);
        let f = self.foe(i);
        let seen = self.cl_sees(i, f);
        if !seen {
            row[OPPONENT.0..OPPONENT.1].fill(0.0);
            row[FIGHT.0..FIGHT.1].fill(0.0);
            row[EVENTS..EVENTS + 3].fill(0.0); // the opponent ate, drank, switched
            row[MACRO + COLS + PLAYERS..][crate::build::STYLES].fill(0.0);
        }
        let (n, me, tick, s) = (self.p.len(), self.cl_tile(i), self.tick, side(i));
        let g = self.wr();
        // the overlay's numbers (varcs 261-264): each clan's fighters left, each clan's kills
        let mine = (0..n).filter(|&j| side(j) == s && g.fighting[j]).count();
        let theirs = (0..n).filter(|&j| side(j) != s && g.fighting[j]).count();
        // the seats as bits (a view holds at most 64, super::sight): each victim's fighters attacking it, the seats in
        // i's view, its clan's
        let mut on = [0u64; 64];
        let (mut view, mut clan) = (0u64, 0u64);
        for j in 0..n {
            if g.fighting[j] && self.p[j].attacking() && self.target(j) < 64 {
                on[self.target(j)] |= 1 << j;
            }
            view |= (self.cl_sees(i, j) as u64) << j;
            clan |= ((side(j) == s) as u64) << j;
        }
        let count = |bits: u64| bits.count_ones() as usize;
        // what its view shows: the enemies attacking it, its focus, its clanmates on its focus
        let attackers = count(on[i] & view & !clan);
        let on_focus = if seen { count(on[f] & view & clan & !(1 << i)) } else { 0 };
        let v = [1.0, b(self.cl_dying(i)), mine as f64 / SIDE as f64, theirs as f64 / SIDE as f64, g.kills[s] as f64 / SIDE as f64, g.kills[1 - s] as f64 / SIDE as f64,
            (BUDGET - self.p[i].ticks).max(0) as f64 / BUDGET as f64, (me.0 - MIDDLE.0) as f64 / SPAN, (me.1 - MIDDLE.1) as f64 / SPAN, attackers as f64 / ATTACKERS,
            b(g.fighting[f] && seen), on_focus as f64 / SIDE as f64];
        for (k, x) in v.iter().enumerate() {
            row[MACRO + k] = *x as f32;
        }
        let foes = self.cl_nearest(i, 1 - s, FOES);
        let slots: Vec<Option<usize>> = {
            let allies = self.cl_nearest(i, s, ALLIES);
            (0..FOES).map(|k| foes.get(k).copied()).chain((0..ALLIES).map(|k| allies.get(k).copied())).collect()
        };
        for (k, j) in slots.into_iter().enumerate() {
            let at = MACRO + GLOBAL + k * SLOT;
            row[at..at + SLOT].fill(0.0);
            let Some(j) = j else { continue };
            let o = &self.p[j];
            let them = self.cl_tile(j);
            let style = o.wstyle as usize;
            let attacked = count(on[j] & (view | 1 << i) & !(1 << j));
            let cols = [1.0, b(j == f), (them.0 - me.0) as f64 / SPAN, (them.1 - me.1) as f64 / SPAN, cheb(them, me) as f64 / SPAN,
                o.hp as f64 / o.fixed[HP].max(1) as f64, b(o.praying(PROTECT[0])), b(o.praying(PROTECT[1])), b(o.praying(PROTECT[2])),
                b(style == 0), b(style == 1), b(style == 2), b(self.cl_attacking_on(j, i)), b(self.cl_attacking_on(j, f)), b(self.cl_dying(j)),
                b(o.frozen_ticks(tick) > 0), crate::bounty::combat_level(&o.fixed) as f64 / 126.0, attacked as f64 / SIDE as f64];
            for (c, x) in cols.iter().enumerate() {
                row[at + c] = *x as f32;
            }
            let at = MACRO + COLS;
            if k < FOES {
                for c in 0..SHOWN {
                    row[at + SHOWN * k + c] = (o.shown >> c & 1) as f32;
                }
            } else {
                let at = at + SHOWN * FOES + (MATE + 1) * (k - FOES);
                row[at..at + MATE].copy_from_slice(&crate::build::mate(self.styles_of(j), &o.fixed));
                row[at + MATE] = b(self.spells(j).1) as f32;
            }
        }
        self.cl_masks_with(i, &foes, mask);
    }

    /// The war's start (ClanWarsRl.start): every seat a fighter of its clan, run on, each to its clan's start box
    /// (the plugin's join: `at`), drawn seat by seat from the war's generator; the battle begun.
    fn cl_start(&mut self) {
        let n = self.p.len();
        let mut g = War::new(n);
        self.sight.clear(); // a new war's views start empty (ClanWarsRl.start's)
        for i in 0..n {
            g.fighting[i] = true;
            self.p[i].run = true;
        }
        self.cl = Some(Box::new(g));
        for i in 0..n {
            let to = at(self, START[side(i)]);
            self.p[i].teleport = Some(to);
        }
    }

    /// Env.reset's and restart's kit for every seat (ClanWarsRl.fixture: the kit on the arena's own map), each one's first focus.
    fn cl_setup(&mut self) {
        let n = self.p.len();
        for i in 0..n {
            self.mixed_setup(i, (KIT.0 + (i % 10) as i32, KIT.1 + (i / 10) as i32), usize::MAX);
            let f = first(i, n) as u8;
            (self.p[i].foe, self.p[i].target, self.p[i].watch_v) = (f, f, f);
        }
    }

    fn cl_first(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..self.p.len() {
            (self.p[i].ev_dealt, self.p[i].ev_taken, self.p[i].credit, self.p[i].landed) = (0, 0, 0, 0);
            self.cl_observe(i, 0, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]); // ClanWarsRl.begin's rows: no step behind them
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
            outs[i].info[3] = -1.0;
        }
    }

    /// env_reset: every seat's character new, its fixture's two ticks, the war begun.
    pub fn cl_reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.ground = Some(ground());
        self.cl = Some(Box::new(War::new(self.p.len())));
        let room = (4 * self.p.len()).max(32); // a hit slot a swing in flight, a crowd's
        self.hits.resize(room, Hit::default());
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        self.cl_setup();
        self.world_tick();
        self.world_tick();
        self.begin();
        self.cl_start();
        self.cl_first(0, rows, masks, outs);
    }

    /// env_step's null acts: every seat kitted again where it stands, the next war started; the step's tick lands them.
    pub fn cl_restart(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..self.p.len() {
            let tick = self.tick;
            let p = &mut self.p[i];
            if p.running {
                p.stop_combat(tick);
            }
            p.clear_pulse(tick);
            p.q_reset();
        }
        rm(self).dying = [-1; MAX];
        self.cl_setup();
        self.begin();
        self.cl_start();
        self.world_tick();
        self.cl_first(1, rows, masks, outs);
    }

    /// env_step's acts: every seat's acts in seat order, a tick, each step's end, the war's state, what each was paid.
    pub fn cl_step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (n, h) = (self.p.len(), HEADS.len());
        for i in 0..n {
            self.cl_act(i, &acts[i * h..(i + 1) * h]);
        }
        self.world_tick();
        for i in 0..n {
            self.step_end(i);
        }
        for i in 0..n {
            let p = &mut self.p[i];
            p.steps += 1;
            p.ticks += 1;
        }
        self.cl_update();
        for i in 0..n {
            outs[i] = self.cl_settle(i, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
        }
    }

    /// ClanWarsRl.update: who is out and in what order, each clan's fighters, a focus out of the war or in its death
    /// replaced by the nearest enemy still in it (ties to the lower seat).
    fn cl_update(&mut self) {
        let n = self.p.len();
        let g = rm(self);
        let gone: Vec<usize> = g.gone.iter().map(|&k| k as usize).filter(|&k| g.out[k] < 0).collect();
        let mut sorted = gone.clone();
        sorted.sort_unstable();
        for &k in &sorted {
            g.out[k] = g.outs;
        }
        g.outs += sorted.len() as i32;
        if g.over {
            return;
        }
        for c in 0..2 {
            g.standing[c] = (0..n).filter(|&k| side(k) == c && g.fighting[k]).count() as i32;
        }
        for i in 0..n {
            if !self.wr().fighting[i] {
                continue;
            }
            let f = self.foe(i);
            if self.wr().fighting[f] && !self.cl_dying(f) && self.cl_sees(i, f) {
                continue;
            }
            let near = (0..n).filter(|&j| side(j) != side(i) && self.wr().fighting[j] && !self.cl_dying(j) && self.cl_sees(i, j)).min_by_key(|&j| (cheb(self.cl_tile(j), self.cl_tile(i)), j));
            if let Some(j) = near {
                self.cl_refocus(i, j);
            }
        }
    }

    /// ClanWarsRl.settle for side i: the war's end paid once (+1 the winners, -1 the losers), the budget, its next row.
    fn cl_settle(&mut self, i: usize, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.watch(i);
        let mut out = Out::default();
        let s = side(i);
        let g = rm(self);
        if g.over && !g.paid[i] {
            out.reward = if g.winner < 0 { 0.0 } else if g.winner as usize == s { 1.0 } else { -1.0 };
            g.paid[i] = true;
        }
        let (over, won, o, standing, kills) = (g.over, g.over && g.winner == s as i8, g.out[i], g.standing, g.kills);
        let p = &mut self.p[i];
        out.terminated = over;
        out.truncated = !over && p.ticks >= BUDGET;
        p.done = out.terminated || out.truncated;
        out.info[0] = p.dealt as f32;
        out.info[19] = p.landed as f32; // the hitpoints its own hits took (Player.credit)
        out.info[1] = p.taken as f32;
        out.info[2] = b(won) as f32;
        out.info[3] = o as f32;
        out.info[4] = standing[s] as f32;
        out.info[5] = standing[1 - s] as f32;
        out.info[6] = kills[s] as f32;
        out.info[7] = kills[1 - s] as f32;
        out.info[11] = p.steps as f32;
        self.cl_observe(i, 1, row, mask);
        out
    }
}

/// N wars stepped together, each of `seats` sides: agent k * seats + i is war k's seat i.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub seats: usize,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    /// `kits`: a kit for each agent (-1 drawn).
    pub fn new(wars: usize, seats: usize, seed: i64, kits: &[i8], cfg: Cfg, threads: usize) -> Kernel {
        assert!((2..=MAX).contains(&seats) && seats % 2 == 0, "a war is 2 to {MAX} seats, an even number");
        let fights: Vec<Fight> = (0..wars).map(|k| {
            let mut f = Fight::new(seed, k as i64, [kits[k * seats], kits[k * seats + 1]], cfg);
            for i in 2..seats {
                f.p.push(Fighter::new(kits[k * seats + i]));
            }
            for (i, p) in f.p.iter_mut().enumerate() {
                p.index = i as u16 + 1; // logged in in seat order
            }
            f
        }).collect();
        Kernel { fights, seats, threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)) }
    }

    fn each<F: Fn(&mut Fight, &mut [f32], &mut [i8], &mut [Out], usize) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out], f: F) {
        let (n, s) = (self.fights.len(), self.seats);
        let Some(pool) = self.pool.as_ref().filter(|_| n >= 8) else {
            for (k, (fight, ((row, mask), out))) in self.fights.iter_mut().zip(rows.chunks_mut(s * ROW).zip(masks.chunks_mut(s * MASKS)).zip(outs.chunks_mut(s))).enumerate() {
                f(fight, row, mask, out, k);
            }
            return;
        };
        let per = (n / (self.threads * 4)).clamp(1, 64);
        let parts = std::sync::Mutex::new(self.fights.chunks_mut(per).zip(rows.chunks_mut(per * s * ROW).zip(masks.chunks_mut(per * s * MASKS)).zip(outs.chunks_mut(per * s))).enumerate());
        pool.run(&|| loop {
            let Some((c, (fights, ((rows, masks), outs)))) = parts.lock().unwrap().next() else { break };
            for (k, (fight, ((row, mask), out))) in fights.iter_mut().zip(rows.chunks_mut(s * ROW).zip(masks.chunks_mut(s * MASKS)).zip(outs.chunks_mut(s))).enumerate() {
                f(fight, row, mask, out, c * per + k);
            }
        });
    }

    /// env_reset: every war's first rows; restore counters as a world's logins leave them (the duel's Kernel::reset_to).
    pub fn reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (n, s) = ((self.seats * self.fights.len()) as i32, self.seats as i32);
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            fight.cl_reset(row, mask, out);
            for (i, p) in fight.p.iter_mut().enumerate() {
                let c = 2 * (n - s * k as i32 - i as i32);
                (p.restore, p.spec_restore) = (c % 101, c % 51);
            }
        });
    }

    /// env_step with ticks 1: `acts` holds nine heads an agent; a war whose first seat's first head is negative starts over.
    pub fn step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let w = self.seats * HEADS.len();
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            let a = &acts[k * w..(k + 1) * w];
            if a[0] < 0 {
                fight.cl_restart(row, mask, out);
            } else {
                fight.cl_step(a, row, mask, out);
            }
        });
    }
}
