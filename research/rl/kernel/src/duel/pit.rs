//! The TzHaar Fight Pit (platform.rl.Pit over content.area.tzhaar.TzhaarFightPitsPlugin) as a free-for-all of several
//! sides on one fight: the duel's tick (engine.rs, space.rs) for each side against whichever one it attacks, on the
//! pit's ground in absolute tiles, and this module is what the game adds: the round's players (WAR_PLAYERS), the start
//! at the pit's spawn areas (getZoneDestination), the plugin's rule that only a player in the round is attacked, the
//! safe death (DeathTask, then the plugin's removeFromBattle once it is over), the victor, each side's focus (its
//! partner: the one its duel row, masks and clicks are about), the `pit` entry over every other player, the places paid.

use super::*;
use crate::build::SHOWN;
use crate::path::Ground;
use std::sync::OnceLock;

pub const BUDGET: i32 = 400;
/// The most sides a round takes, and so the pit entry's slots for the others.
pub const MAX: usize = 8;
pub const SLOTS: usize = MAX - 1;
/// A walk's leg toward or away from the focus, in tiles.
pub const LEG: i32 = 16;
/// The pit's floor (TzhaarFightPitsPlugin.WAR_ZONE: x0, y0, x1, y1 inclusive).
pub const WAR: (i32, i32, i32, i32) = (2368, 5120, 2420, 5168);
/// The pit's middle, which the pit entry's tiles count from, and their scale.
pub const MIDDLE: (i32, i32) = (2394, 5144);
pub const SPAN: f64 = 26.0;
/// Pit.OUTSIDE: where a round's players are kitted, five a row.
pub const OUTSIDE: (i32, i32) = (2397, 5178);
/// The pit's region (9552): the ground pit_data.txt holds.
pub const REGION: (i32, i32) = (2368, 5120);
pub const TOKKUL: i32 = 6529;
/// The viewing area a death in the pit wakes in (TzhaarFightPitsPlugin.getSpawnLocation: x 2395-2402, y 5170-5174,
/// the door's tile one south).
pub const VIEWING: (i32, i32) = (2395, 5170);
/// DeathTask's wait: the player's death animation's length in ticks.
pub const DEATH_TICKS: i32 = 4;
/// Pit.HEADS: attack, melee, mage, potion, food, karambwan, prayer, walk, target.
pub const HEADS: [usize; 9] = [4, 6, 3, 7, 2, 2, 5, 12, 1 + SLOTS];
pub const MASKS: usize = 49;
const GLOBAL: usize = 8;
const SLOT: usize = 18;
pub const COLS: usize = GLOBAL + SLOT * SLOTS;
/// DuelMacro's row (self 316, opponent 61, events 7, fight 60, kit 23), the pit entry, player_builds, the build
/// entry's 15, the privileged 21.
pub const ROW: usize = MACRO + COLS + PLAYERS + super::TAIL;
/// The player_builds entry: the styles each slot's player shows.
const PLAYERS: usize = SHOWN * SLOTS;
const MACRO: usize = 467;
/// The duel's own width: the hitpoints a row's hits took (its last float) are read for every task.
pub const INFO: usize = super::INFO;
const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];

/// The pit's ground in absolute tiles (pit_data.txt, KernelPitGoldenTest's).
pub fn ground() -> &'static Ground {
    static G: OnceLock<Ground> = OnceLock::new();
    G.get_or_init(|| {
        let mut g = String::new();
        for line in include_str!("../../tests/golden/pit_data.txt").lines() {
            let t: Vec<&str> = line.split_whitespace().collect();
            if t.first() == Some(&"g") {
                let n = |k: usize| -> i32 { t[k].parse().unwrap() };
                g += &format!("g {} {} {} {} {}\n", REGION.0 + n(1), REGION.1 + n(2), REGION.1 + n(3), t[4], t[5]);
            }
        }
        Ground::read(&g, "g", REGION.0, REGION.0 + 64, REGION.1, REGION.1 + 64)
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
/// Seat i's slot k: the kth other seat.
pub fn other(i: usize, k: usize) -> usize {
    if k < i { k } else { k + 1 }
}
/// Pit.first: the seat seat i starts focused on.
pub fn first(i: usize, n: usize) -> usize {
    (i + 1) % n
}

/// A round as the plugin and Pit.Round keep it.
#[derive(Clone, Debug)]
pub struct Round {
    pub n: usize,
    /// in WAR_PLAYERS
    pub in_round: [bool; MAX],
    /// the tick each one's death began (DeathTask's tick:death), -1 for none
    pub dying: [i32; MAX],
    /// impacts are refused until this tick (ImpactHandler's disabled ticks)
    pub shield: [i32; MAX],
    /// each seat's place (the seats out before it; n - 1 the victor's), -1 while in the round; whether it is paid
    pub place: [i32; MAX],
    pub paid: [bool; MAX],
    pub out: i32,
    pub over: bool,
    /// the victor's Tokkul (startGameSession's tokkulAmount: the round's combat levels)
    pub tokkul: i32,
}

impl Round {
    fn new(n: usize) -> Round {
        Round { n, in_round: [false; MAX], dying: [-1; MAX], shield: [0; MAX], place: [-1; MAX], paid: [false; MAX], out: 0, over: false, tokkul: 0 }
    }
}

fn r(f: &Fight) -> &Round {
    f.pit.as_deref().unwrap()
}
fn rm(f: &mut Fight) -> &mut Round {
    f.pit.as_deref_mut().unwrap()
}

// ---- the engine's hooks (engine.rs) ----

/// DeathTask.isDead.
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
/// The plugin's continueAttack: only a player in the round is attacked.
pub(crate) fn attackable(f: &Fight, i: usize) -> bool {
    r(f).in_round[f.target(i)]
}
/// findMultihitTargets for a burst or barrage of side i on side o: the others in the 3x3 about o that may be attacked
/// (in the round, not dying), in RegionManager.getLocalEntities' order (the 3x3 of chunks about o's, column by column,
/// each chunk's players in the order they came into it).
pub(crate) fn multihit(f: &Fight, i: usize, o: usize) -> Vec<usize> {
    let (t, n) = ((f.p[o].x, f.p[o].y), f.p.len());
    let mut out = Vec::new();
    for cx in (t.0 >> 3) - 1..=(t.0 >> 3) + 1 {
        for cy in (t.1 >> 3) - 1..=(t.1 >> 3) + 1 {
            let mut here: Vec<usize> = (0..n).filter(|&j| (f.p[j].x >> 3, f.p[j].y >> 3) == (cx, cy)).collect();
            here.sort_by_key(|&j| f.p[j].chunk_seq);
            out.extend(here.into_iter().filter(|&j| j != i && j != o && cheb((f.p[j].x, f.p[j].y), t) <= 1 && r(f).in_round[j] && !dead(f, j)));
        }
    }
    out.truncate(7);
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
    f.q.push(Pulse::PitDeath(v as u8));
}

/// DeathTask.exec, then stop: Player.finalizeDeath in the pit's safe zone (nothing lost, everything restored), the
/// plugin's removeFromBattle (out of the round), the player to a tile of the viewing area ([VIEWING]) drawn from the
/// round's generator (the plugin's death).
pub(crate) fn death_pulse(f: &mut Fight, v: usize) -> bool {
    let tick = f.tick;
    if r(f).dying[v] > tick - DEATH_TICKS {
        return true;
    }
    let g = rm(f);
    (g.dying[v], g.in_round[v], g.shield[v]) = (-1, false, tick + 4);
    // removeFromBattle: one left is the victor, paid its Tokkul (twice in a fire cape)
    let left: Vec<usize> = (0..g.n).filter(|&k| g.in_round[k]).collect();
    if left.len() == 1 {
        let (w, amount) = (left[0], g.tokkul);
        let q = &mut f.p[w];
        let amount = if q.equip[1].n > 0 && q.equip[1].id == 6570 { amount * 2 } else { amount };
        if amount > 0 && (q.free > 0 || q.count(TOKKUL) > 0) {
            q.add(TOKKUL, amount, None); // a full pack's goes to the bank
        }
    }
    let p = &mut f.p[v];
    (p.spec_energy, p.run_energy, p.spec_on) = (100, 100.0, false); // the default tabs opened again: the weapon tab's bar off
    p.nprayers = 0;
    p.prayed();
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP]; // and nobody's hurt left on it
    p.hurt_by = -1;
    p.prayer_points = p.fixed[PRAY] as f64;
    (p.frozen, p.immune, p.poison) = (0, 0, 0);
    let (x, mut y) = (VIEWING.0 + f.r.next_int(8), VIEWING.1 + f.r.next_int(5));
    if (x, y) == (2399, 5172) {
        y -= 1;
    }
    f.p[v].teleport = Some((x, y));
    false
}

impl Fight {
    fn pr(&self) -> &Round {
        r(self)
    }
    /// Pit's dying: in its death, or at no hitpoints.
    fn pit_dying(&self, i: usize) -> bool {
        dead(self, i) || self.p[i].hp <= 0
    }
    /// Pit.live: the round not over, in it and on the pit's floor (its start landed), not dying.
    fn pit_live(&self, i: usize) -> bool {
        let (x, y) = self.at(i);
        !self.pr().over && self.pr().in_round[i] && !self.pit_dying(i) && (WAR.0..=WAR.2).contains(&x) && (WAR.1..=WAR.3).contains(&y)
    }
    fn at(&self, i: usize) -> (i32, i32) {
        (self.p[i].x, self.p[i].y)
    }
    /// A leg toward (1) or away from (-1) `to`, at most [LEG] tiles.
    fn pit_leg(&self, i: usize, to: (i32, i32), sign: i32) -> (i32, i32) {
        let p = self.at(i);
        let (dx, dy) = ((to.0 - p.0) * sign, (to.1 - p.1) * sign);
        let d = dx.abs().max(dy.abs());
        if d <= LEG {
            return (p.0 + dx, p.1 + dy);
        }
        (p.0 + round(dx as f64 * LEG as f64 / d as f64), p.1 + round(dy as f64 * LEG as f64 / d as f64))
    }
    /// Duel.refocus: side i's partner from now on o, what Duel.begin takes of an opponent read from o as it stands.
    fn refocus(&mut self, i: usize, o: usize) {
        if self.foe(i) == o {
            return;
        }
        let (food, combo, doses, weapon) = { let q = &self.p[o]; let ob = &q.build; (q.count(ob.food), q.count(ob.combo), q.all_doses(ob), q.weapon()) };
        let p = &mut self.p[i];
        p.foe = o as u8;
        p.last_opp = (food + combo, doses, weapon);
        (p.opp_food, p.opp_combo, p.opp_doses) = (food, combo, doses);
    }
    fn attacking_on(&self, o: usize, v: usize) -> bool {
        self.p[o].attacking() && self.target(o) == v
    }

    /// Pit.masks for side i (after its row).
    pub fn pit_masks(&self, i: usize, out: &mut [i8]) {
        if !self.pr().in_round[i] {
            let mut k = 0;
            for &n in HEADS.iter() {
                for j in 0..n {
                    out[k] = (j == 0) as i8;
                    k += 1;
                }
            }
            return;
        }
        let live = self.pit_live(i);
        let mut m = [0i8; super::MASKS];
        self.masks(i, &mut m);
        let mut k = 0;
        let mut put = |v: bool| {
            out[k] = v as i8;
            k += 1;
        };
        let h = &super::HEAD_AT;
        for (at, n) in [(h[0], 4usize), (h[1], 6), (h[2], 3), (h[3], 7), (h[4], 2), (h[5], 2), (h[8], 5)] {
            for j in 0..n {
                put(if live { if at == 0 && j == 0 { true } else { m[at + j] != 0 } } else { j == 0 });
            }
        }
        let walk = live && self.p[i].frozen_ticks(self.tick) == 0;
        put(true);
        for _ in 0..11 {
            put(walk);
        }
        put(true);
        for s in 0..SLOTS {
            let j = other(i, s);
            put(live && j < self.p.len() && self.pr().in_round[j] && !self.pit_dying(j));
        }
    }

    /// Pit.act for side i: one integer a head.
    pub fn pit_act(&mut self, i: usize, a: &[i32]) {
        if !self.pit_live(i) {
            return;
        }
        let t = a[8];
        if (1..=SLOTS as i32).contains(&t) {
            let j = other(i, t as usize - 1);
            if j < self.p.len() && self.pr().in_round[j] && !self.pit_dying(j) {
                self.refocus(i, j);
            }
        }
        let o = self.foe(i);
        let to = if self.p[i].frozen_ticks(self.tick) > 0 {
            None
        } else {
            match a[7] {
                w @ 1..=8 => Some((self.p[i].x + DIRS[w as usize - 1].0, self.p[i].y + DIRS[w as usize - 1].1)),
                9 => Some(self.pit_leg(i, self.at(o), 1)),
                10 => Some(self.pit_leg(i, MIDDLE, 1)),
                11 => Some(self.pit_leg(i, self.at(o), -1)),
                _ => None,
            }
        };
        let macro_act = [a[0], a[1], a[2], a[3], a[4], a[5], 0, 0, a[6], 0];
        self.act_walk(i, &macro_act, to);
    }

    /// Pit.arrays: side i's row (duel_macro's against its focus, the pit entry, the privileged block) and masks; a
    /// side out of the round waits (Pit.waiting).
    pub fn pit_observe(&mut self, i: usize, step_ticks: i32, row: &mut [f32], mask: &mut [i8]) {
        if !self.pr().in_round[i] {
            row.fill(0.0);
            self.pit_masks(i, mask);
            return;
        }
        self.observe(i, step_ticks, &mut row[..super::ROW]);
        row.copy_within(super::BUILD_AT..super::ROW, MACRO + COLS + PLAYERS); // the build entry and the privileged block last, duel_macro's venge, clicks and gear left out
        row[MACRO + COLS..MACRO + COLS + PLAYERS].fill(0.0);
        let f = self.foe(i);
        let (n, me, tick) = (self.p.len(), self.at(i), self.tick);
        let g = self.pr();
        let others = (0..n).filter(|&j| j != i);
        let left = others.clone().filter(|&j| g.in_round[j]).count();
        let attackers = others.filter(|&j| g.in_round[j] && self.attacking_on(j, i)).count();
        let v = [b(g.in_round[i]), b(self.pit_dying(i)), left as f64 / SLOTS as f64, (BUDGET - self.p[i].ticks).max(0) as f64 / BUDGET as f64,
            (me.0 - MIDDLE.0) as f64 / SPAN, (me.1 - MIDDLE.1) as f64 / SPAN, attackers as f64 / SLOTS as f64, b(g.in_round[f])];
        for (k, x) in v.iter().enumerate() {
            row[MACRO + k] = *x as f32;
        }
        for s in 0..SLOTS {
            let at = MACRO + GLOBAL + s * SLOT;
            let j = other(i, s);
            let c = &mut row[at..at + SLOT];
            c.fill(0.0);
            if j >= n {
                continue;
            }
            c[0] = 1.0;
            if !g.in_round[j] {
                continue;
            }
            let o = &self.p[j];
            let them = self.at(j);
            let style = o.wstyle as usize;
            let cols = [1.0, b(j == f), (them.0 - me.0) as f64 / SPAN, (them.1 - me.1) as f64 / SPAN, cheb(them, me) as f64 / SPAN,
                o.hp as f64 / o.fixed[HP].max(1) as f64, b(o.praying(PROTECT[0])), b(o.praying(PROTECT[1])), b(o.praying(PROTECT[2])),
                b(style == 0), b(style == 1), b(style == 2), b(self.attacking_on(j, i)), b(self.attacking_on(j, f)), b(self.pit_dying(j)),
                b(o.frozen_ticks(tick) > 0), crate::bounty::combat_level(&o.fixed) as f64 / 126.0];
            for (k, x) in cols.iter().enumerate() {
                c[1 + k] = *x as f32;
            }
            for k in 0..SHOWN {
                row[MACRO + COLS + SHOWN * s + k] = (o.shown >> k & 1) as f32;
            }
        }
        self.pit_masks(i, mask);
    }

    /// The round's start (Pit.start, TzhaarFightPitsPlugin.academyRound): every seat in the round, run on, each to one of
    /// the pit's spawn areas (getZoneDestination), drawn seat by seat from the round's generator.
    fn pit_start(&mut self) {
        let n = self.p.len();
        let mut g = Round::new(n);
        for i in 0..n {
            g.in_round[i] = true;
            g.tokkul += crate::bounty::combat_level(&self.p[i].fixed);
            self.p[i].run = true;
        }
        self.pit = Some(Box::new(g));
        for i in 0..n {
            let r = &mut self.r;
            let at = match r.next_int(5) {
                0 => { let x = 2384 + r.random(29); (x, 5133 + r.random(4)) }
                1 => { let x = 2410 + r.random(4); (x, 5140 + r.random(18)) }
                2 => { let x = 2392 + r.random(11); (x, 5141 + r.random(26)) }
                3 => { let x = 2383 + r.random(3); (x, 5141 + r.random(15)) }
                _ => { let x = 2392 + r.random(12); (x, 5145 + r.random(20)) }
            };
            self.p[i].teleport = Some(at);
        }
    }

    /// Env.reset's and restart's kit for every seat (Pit.fixture: the kit outside the door), each one's first focus.
    fn pit_setup(&mut self) {
        let n = self.p.len();
        for i in 0..n {
            self.mixed_setup(i, (OUTSIDE.0 + (i % 5) as i32, OUTSIDE.1 + (i / 5) as i32), usize::MAX);
            let f = first(i, n) as u8;
            (self.p[i].foe, self.p[i].target, self.p[i].watch_v) = (f, f, f);
        }
    }

    fn pit_first(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..self.p.len() {
            (self.p[i].ev_dealt, self.p[i].ev_taken, self.p[i].credit, self.p[i].landed) = (0, 0, 0, 0);
            self.pit_observe(i, 0, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]); // Pit.begin's rows: no step behind them
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
            outs[i].info[4] = -1.0;
        }
    }

    /// env_reset: every seat's character new, its fixture's two ticks, the round begun.
    pub fn pit_reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.ground = Some(ground());
        self.pit = Some(Box::new(Round::new(self.p.len())));
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        self.pit_setup();
        self.world_tick();
        self.world_tick();
        self.begin();
        self.pit_start();
        self.pit_first(0, rows, masks, outs);
    }

    /// env_step's null acts: every seat starts over where it stands, the next round drawn; the step's tick lands them in the pit.
    pub fn pit_restart(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.pit_setup();
        self.begin();
        self.pit_start();
        self.world_tick();
        self.pit_first(1, rows, masks, outs);
    }

    /// env_step's acts: every seat's acts in seat order, a tick, each step's end, the round's state, what each was paid.
    pub fn pit_step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (n, h) = (self.p.len(), HEADS.len());
        for i in 0..n {
            self.pit_act(i, &acts[i * h..(i + 1) * h]);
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
        self.pit_update();
        for i in 0..n {
            outs[i] = self.pit_settle(i, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
        }
    }

    /// Pit.update: who is out, each one's place, the round over at one left, a focus out of the round replaced by the
    /// nearest one in it (ties to the lower seat).
    fn pit_update(&mut self) {
        let n = self.p.len();
        let g = rm(self);
        let gone: Vec<usize> = (0..n).filter(|&k| g.place[k] < 0 && !g.in_round[k]).collect();
        for &k in &gone {
            g.place[k] = g.out;
        }
        g.out += gone.len() as i32;
        let left: Vec<usize> = (0..n).filter(|&k| g.place[k] < 0).collect();
        if left.len() <= 1 {
            for &k in &left {
                g.place[k] = n as i32 - 1;
            }
            g.over = true;
        }
        if g.over {
            return;
        }
        for i in 0..n {
            if !self.pr().in_round[i] {
                continue;
            }
            let f = self.foe(i);
            if self.pr().in_round[f] && !self.pit_dying(f) {
                continue;
            }
            let near = (0..n).filter(|&j| j != i && self.pr().in_round[j] && !self.pit_dying(j)).min_by_key(|&j| (cheb(self.at(j), self.at(i)), j));
            if let Some(j) = near {
                self.refocus(i, j);
            }
        }
    }

    /// Pit.settle for side i: its place paid once, the round's end, its next row.
    fn pit_settle(&mut self, i: usize, row: &mut [f32], mask: &mut [i8]) -> Out {
        let n = self.p.len() as i32;
        self.watch(i);
        let mut out = Out::default();
        let g = rm(self);
        let place = g.place[i];
        if place >= 0 && !g.paid[i] {
            out.reward = if place == n - 1 { 1.0 } else { -1.0 + 2.0 * place as f64 / (n - 1) as f64 };
            g.paid[i] = true;
        }
        let over = g.over;
        let p = &mut self.p[i];
        out.terminated = over;
        out.truncated = !over && p.ticks >= BUDGET;
        p.done = out.terminated || out.truncated;
        out.info[0] = p.dealt as f32;
        out.info[19] = p.landed as f32; // the hitpoints its own hits took (Player.credit)
        out.info[1] = p.taken as f32;
        out.info[2] = b(place == n - 1) as f32;
        out.info[3] = b(place >= 0 && place < n - 1) as f32;
        out.info[4] = place as f32;
        out.info[11] = p.steps as f32;
        self.pit_observe(i, 1, row, mask);
        out
    }
}

/// N rounds stepped together, each of `seats` sides: agent k * seats + i is round k's seat i.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub seats: usize,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    /// `kits`: a kit for each agent (-1 drawn).
    pub fn new(rounds: usize, seats: usize, seed: i64, kits: &[i8], cfg: Cfg, threads: usize) -> Kernel {
        assert!((2..=MAX).contains(&seats), "a round is 2 to {MAX} seats");
        let fights: Vec<Fight> = (0..rounds).map(|k| {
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
        let Some(pool) = self.pool.as_ref().filter(|_| n >= 64) else {
            for (k, (fight, ((row, mask), out))) in self.fights.iter_mut().zip(rows.chunks_mut(s * ROW).zip(masks.chunks_mut(s * MASKS)).zip(outs.chunks_mut(s))).enumerate() {
                f(fight, row, mask, out, k);
            }
            return;
        };
        let per = (n / (self.threads * 16)).clamp(8, 256);
        let parts = std::sync::Mutex::new(self.fights.chunks_mut(per).zip(rows.chunks_mut(per * s * ROW).zip(masks.chunks_mut(per * s * MASKS)).zip(outs.chunks_mut(per * s))).enumerate());
        pool.run(&|| loop {
            let Some((c, (fights, ((rows, masks), outs)))) = parts.lock().unwrap().next() else { break };
            for (k, (fight, ((row, mask), out))) in fights.iter_mut().zip(rows.chunks_mut(s * ROW).zip(masks.chunks_mut(s * MASKS)).zip(outs.chunks_mut(s))).enumerate() {
                f(fight, row, mask, out, c * per + k);
            }
        });
    }

    /// env_reset: every round's first rows; restore counters as a world's logins leave them (the duel's Kernel::reset_to).
    pub fn reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (n, s) = ((self.seats * self.fights.len()) as i32, self.seats as i32);
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            fight.pit_reset(row, mask, out);
            for (i, p) in fight.p.iter_mut().enumerate() {
                let c = 2 * (n - s * k as i32 - i as i32);
                (p.restore, p.spec_restore) = (c % 101, c % 51);
            }
        });
    }

    /// env_step with ticks 1: `acts` holds nine heads an agent; a round whose first seat's first head is negative starts over.
    pub fn step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let w = self.seats * HEADS.len();
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            let a = &acts[k * w..(k + 1) * w];
            if a[0] < 0 {
                fight.pit_restart(row, mask, out);
            } else {
                fight.pit_step(a, row, mask, out);
            }
        });
    }
}
