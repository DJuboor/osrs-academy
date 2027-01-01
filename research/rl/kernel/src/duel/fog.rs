//! Fist of Guthix (platform.rl.Fog over content.minigame.fistofguthix.FogMatch) as a duel pair's match: the fight is
//! the duel's (engine.rs: clicks, swings, walks, prayers) on the game's arena ([ground]), and this module is what the
//! game adds: the match's world pulse (rounds, the stone's packets, drains and hurts, the houses), the
//! death sequence the arena keeps (DeathTask, then FogMatch.died's tile), the `fog` space's heads, masks and rows, and
//! an episode's start, step and end as Env runs them. Tiles count from the Fist (1663, 5694).

use super::engine::it;
use super::*;
use crate::path::Ground;
use std::sync::OnceLock;

pub const ROUND_TICKS: i32 = 1000;
pub const COUNTDOWN: i32 = 5;
pub const BREAK: i32 = 5;
pub const PACKET_TICKS: i32 = 5;
pub const PACKETS_PER_HURT: i32 = 6;
pub const MAX_CHARGES: i32 = 5000;
pub const HOUSE_MIN: i32 = 10;
pub const HOUSE_DAMAGE: i32 = 3;
pub const HOUSE_COOLDOWN: i32 = 10;
pub const BANDAGE_HEAL: i32 = 15;
/// DeathTask's wait: the player's death animation's length in ticks.
pub const DEATH_TICKS: i32 = 4;
/// The game's stone, bandages, orb and runes.
pub const STONE: i32 = 12845;
pub const STONES: [i32; 5] = [12845, 12846, 12847, 12848, 12849];
pub const BANDAGES: i32 = 12853;
pub const ORB: i32 = 12855;
pub const ELEMENTAL: i32 = 12850;
pub const CATALYTIC: i32 = 12851;
/// The houses' portals and the dispensers (in opposite pairs), from the Fist.
pub const HOUSES: [(i32, i32); 4] = [(-12, 9), (4, 10), (-7, -11), (13, -6)];
pub const DISPENSERS: [(i32, i32); 8] = [(-37, 3), (37, 1), (-2, -34), (-2, 37), (-29, -21), (24, 21), (-25, 27), (31, -18)];
/// Fog.HEADS: attack, melee, mage, prayer, move, fog.
pub const HEADS: [usize; 6] = [4, 6, 3, 5, 12, 8];
pub const MASKS: usize = 38;
/// Fog.OBS (self 20, opponent 13, game 20, events 4, build 15) and the privileged block's 4.
pub const ROW: usize = 76;
/// The duel's own width: the hitpoints a row's hits took (its last float) are read for every task.
pub const INFO: usize = super::INFO;
const OVERHEADS: [u8; 3] = [P_MAGIC, P_MISSILES, P_MELEE];
const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];
const PAY: f64 = 1000.0;

/// The arena's ground from the Fist (fog_data.txt, KernelFogGoldenTest's).
pub fn ground() -> &'static Ground {
    static G: OnceLock<Ground> = OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../../tests/golden/fog_data.txt"), "fog", -56, 58, -56, 56);
        g.align = (1663 % 8, 5694 % 8);
        g
    })
}

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
/// FogRules.packet: charges a packet by Chebyshev distance from the Fist.
pub fn packet(d: i32) -> i32 {
    match d { 0..=3 => 28, 4..=8 => 21, 9..=16 => 15, 17..=24 => 10, 25..=32 => 6, _ => 3 }
}
/// FogRules.drain: the share of attack, defence, ranged and magic a packet takes.
pub fn drain(packet: i32) -> f64 {
    match packet { 28.. => 0.6, 21.. => 0.5, 15.. => 0.4, 10.. => 0.3, 6.. => 0.25, _ => 0.2 }
}
pub fn hurt(last: i32) -> i32 {
    if last > 15 { 2 } else { 1 }
}
pub fn distance(l: (i32, i32)) -> i32 {
    l.0.abs().max(l.1.abs())
}
/// FistOfGuthix.houseAt: the house whose 3x3 floor a tile is on.
pub fn house_at(l: (i32, i32)) -> Option<usize> {
    HOUSES.iter().position(|h| (l.0 - h.0).abs() <= 1 && (l.1 - h.1).abs() <= 1)
}
/// FistOfGuthix.freeNear.
pub fn free_near(l: (i32, i32), radius: i32) -> (i32, i32) {
    for r in 0..=radius {
        for dx in -r..=r {
            for dy in -r..=r {
                if dx.abs().max(dy.abs()) != r {
                    continue;
                }
                let t = (l.0 + dx, l.1 + dy);
                if house_at(t).is_none() && ground().clip(t.0, t.1) == 0 {
                    return t;
                }
            }
        }
    }
    l
}
/// FistOfGuthix.startBeside: two steps from a dispenser toward the Fist.
pub fn start_beside(d: (i32, i32)) -> (i32, i32) {
    free_near((d.0 + (-d.0).signum() * 2, d.1 + (-d.1).signum() * 2), 3)
}
/// Fog.BARRIERS: each house's four, north, east, south, west.
pub fn barriers() -> [(i32, i32); 16] {
    let mut out = [(0, 0); 16];
    for (k, h) in HOUSES.iter().enumerate() {
        for (j, d) in [(0, 2), (2, 0), (0, -2), (-2, 0)].iter().enumerate() {
            out[4 * k + j] = (h.0 + d.0, h.1 + d.1);
        }
    }
    out
}
fn nearest(at: (i32, i32), ls: &[(i32, i32)]) -> (i32, i32) {
    let mut best = ls[0];
    for &l in &ls[1..] {
        if cheb(at, l) < cheb(at, best) {
            best = l;
        }
    }
    best
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Phase {
    Countdown,
    Playing,
    Break,
    Over,
}

/// FogMatch's state, and what each side's last step counted.
#[derive(Clone, Debug)]
pub struct Match {
    pub phase: Phase,
    pub round: i32,
    pub hunted: usize,
    pub ticks: i32,
    pub charges: [i32; 2],
    pub turns: [bool; 2],
    pub packets: i32,
    pub last_packet: i32,
    pub since_packet: i32,
    pub left_house: [i32; 2],
    pub house_hurt: i32,
    pub invisible: [bool; 2],
    /// the tick each side's death began (DeathTask's tick:death), -1 for none
    pub dying: [i32; 2],
    /// impacts are refused until this tick (ImpactHandler's disabled ticks)
    pub shield: [i32; 2],
    /// the winner (0, 1), 2 a tie, -1 not over
    pub winner: i8,
    /// each side's charges and its opponent's at its last step
    pub seen: [(i32, i32); 2],
}

impl Match {
    fn new() -> Match {
        Match { phase: Phase::Countdown, round: 0, hunted: 0, ticks: 0, charges: [0; 2], turns: [false; 2], packets: 0, last_packet: 0, since_packet: 0, left_house: [-1; 2], house_hurt: 0,
            invisible: [false; 2], dying: [-1; 2], shield: [0; 2], winner: -1, seen: [(0, 0); 2] }
    }
    pub fn hunter(&self) -> usize {
        1 - self.hunted
    }
}

fn m(f: &Fight) -> &Match {
    f.fog.as_deref().unwrap()
}
fn mm(f: &mut Fight) -> &mut Match {
    f.fog.as_deref_mut().unwrap()
}
fn at(f: &Fight, i: usize) -> (i32, i32) {
    (f.p[i].x, f.p[i].y)
}
pub fn in_house(f: &Fight, i: usize) -> bool {
    house_at(at(f, i)).is_some()
}
pub fn stone_worn(p: &Fighter) -> bool {
    p.equip[3].n > 0 && STONES.contains(&p.equip[3].id)
}
pub fn stone_carried(p: &Fighter) -> bool {
    STONES.iter().any(|&s| p.count(s) > 0)
}

// ---- the engine's hooks (engine.rs) ----

/// CombatPulse.pulse's first check: either side in its death.
pub(crate) fn dying(f: &Fight, i: usize) -> bool {
    let g = m(f);
    g.dying[i] >= 0 || g.dying[1 - i] >= 0
}
/// FogMatch.Arena.continueAttack at a swing: a round being played, neither side in a house.
pub(crate) fn attackable(f: &Fight, i: usize) -> bool {
    m(f).phase == Phase::Playing && !in_house(f, i) && !in_house(f, 1 - i)
}
/// A side in its death (DeathTask's lock): its item clicks are refused.
pub(crate) fn locked(f: &Fight, i: usize) -> bool {
    m(f).dying[i] >= 0
}
pub(crate) fn shielded(f: &Fight, v: usize) -> bool {
    m(f).shield[v] > f.tick
}
/// ImpactHandler: a side at 0 hitpoints starts its death (DeathTask.start): what it was doing stops, it cannot be hit.
pub(crate) fn fall(f: &mut Fight, v: usize) {
    let tick = f.tick;
    let g = mm(f);
    if g.dying[v] >= 0 {
        return;
    }
    g.dying[v] = tick;
    g.shield[v] = tick + 50;
    let p = &mut f.p[v];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.clear_pulse(tick);
    f.q.push(Pulse::FogDeath(v as u8));
}
/// DeathTask.exec, then stop: the arena's tile (FogMatch.died), everything back, a few ticks no hit lands.
pub(crate) fn death_pulse(f: &mut Fight, v: usize) -> bool {
    let tick = f.tick;
    if m(f).dying[v] > tick - DEATH_TICKS {
        return true;
    }
    mm(f).dying[v] = -1;
    let to = died(f, v);
    let p = &mut f.p[v];
    p.spec_energy = 100;
    p.run_energy = 100.0;
    p.nprayers = 0;
    p.prayed();
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP]; // and nobody's hurt left on it
    p.hurt_by = -1;
    p.prayer_points = p.fixed[PRAY] as f64;
    (p.frozen, p.immune, p.poison) = (0, 0, 0);
    p.teleport = Some(to);
    mm(f).shield[v] = tick + 4;
    false
}

/// FogMatch.died: the hunted's death ends the round where it fell; anyone else goes back to the rim, to the dispenser
/// farthest from the hunted.
fn died(f: &mut Fight, v: usize) -> (i32, i32) {
    let (phase, hunted) = (m(f).phase, m(f).hunted);
    if phase == Phase::Playing && v == hunted {
        end_round(f);
        return free_near(at(f, v), 4);
    }
    let h = at(f, hunted);
    let d2 = |d: (i32, i32)| ((d.0 - h.0) as f64).hypot((d.1 - h.1) as f64);
    let mut far = DISPENSERS[0];
    for &d in &DISPENSERS[1..] {
        if d2(d) > d2(far) {
            far = d;
        }
    }
    start_beside(far)
}

// ---- the match (FogMatch) ----

/// FogMatch.restore: every stat back, prayer and run energy full, prayers off.
fn restore(p: &mut Fighter) {
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP];
    p.prayer_points = p.fixed[PRAY] as f64;
    p.run_energy = 100.0;
    p.poison = 0;
    p.nprayers = 0;
    p.prayed();
}

fn start_round(f: &mut Fight, n: i32, hunted: usize) {
    {
        let g = mm(f);
        g.round = n;
        g.hunted = hunted;
        g.turns[hunted] = true;
        (g.packets, g.last_packet, g.since_packet, g.house_hurt) = (0, 0, 0, 0);
        g.left_house = [-1; 2];
    }
    let k = f.t.next_int(4) as usize;
    let (a, b) = if f.r.random(2) == 0 { (DISPENSERS[2 * k], DISPENSERS[2 * k + 1]) } else { (DISPENSERS[2 * k + 1], DISPENSERS[2 * k]) };
    f.p[hunted].teleport = Some(start_beside(a));
    f.p[1 - hunted].teleport = Some(start_beside(b));
    for p in f.p.iter_mut() {
        restore(p);
    }
    drill(f, hunted, a);
    let g = mm(f);
    g.phase = Phase::Countdown;
    g.ticks = COUNTDOWN;
}

/// The free tile beside dispenser `d` nearest the Fist (its eight neighbours; the dispenser's own tile is clipped).
pub fn beside(d: (i32, i32)) -> (i32, i32) {
    let mut best: Option<(i32, i32)> = None;
    for dx in -1..=1 {
        for dy in -1..=1 {
            let t = (d.0 + dx, d.1 + dy);
            if (dx, dy) != (0, 0) && house_at(t).is_none() && ground().clip(t.0, t.1) == 0 && best.map_or(true, |b| distance(t) < distance(b)) {
                best = Some(t);
            }
        }
    }
    best.unwrap_or_else(|| start_beside(d))
}

/// Cfg.fog_drill at a round's start (the kernel's own, no part of the game): the hunted, at dispenser `d`'s start, wields
/// a stone through its click in the countdown (1), holds one (2), or stands beside the dispenser (3).
fn drill(f: &mut Fight, hunted: usize, d: (i32, i32)) {
    match f.cfg.fog_drill {
        1 | 2 => {
            f.p[hunted].add(STONE, 1, None);
            if f.cfg.fog_drill == 1 {
                f.fog_click(hunted, &[STONE], 0);
            }
        }
        3 => f.p[hunted].teleport = Some(beside(d)),
        _ => {}
    }
}

/// FogMatch.start, as Fog.start calls it: both run, the first hunted drawn, round one.
pub fn begin_match(f: &mut Fight) {
    f.fog = Some(Box::new(Match::new()));
    for p in f.p.iter_mut() {
        p.run = true;
        p.energy_on = true;
    }
    let hunted = if f.r.random(2) == 0 { 0 } else { 1 };
    start_round(f, 1, hunted);
    f.q.push(Pulse::Fog);
}

/// FogMatch.tick, the match's world pulse.
pub(crate) fn pulse(f: &mut Fight) -> bool {
    match m(f).phase {
        Phase::Countdown => {
            let g = mm(f);
            g.ticks -= 1;
            if g.ticks <= 0 {
                g.phase = Phase::Playing;
                g.ticks = ROUND_TICKS;
            }
        }
        Phase::Playing => {
            {
                let g = mm(f);
                g.ticks -= 1;
                g.since_packet += 1;
            }
            if m(f).since_packet >= PACKET_TICKS {
                mm(f).since_packet = 0;
                stone_packet(f);
            }
            house_tick(f);
            if m(f).phase == Phase::Playing && m(f).ticks <= 0 {
                end_round(f);
            }
        }
        Phase::Break => {
            mm(f).ticks -= 1;
            if m(f).ticks > 0 {
                return true;
            }
            if m(f).round == 1 {
                let h = m(f).hunter();
                start_round(f, 2, h);
            } else {
                finish(f);
            }
        }
        Phase::Over => {}
    }
    m(f).phase != Phase::Over
}

fn stone_packet(f: &mut Fight) {
    let h = m(f).hunted;
    if m(f).phase != Phase::Playing || !stone_worn(&f.p[h]) || in_house(f, h) {
        return;
    }
    let gained = packet(distance(at(f, h)));
    let g = mm(f);
    g.last_packet = gained;
    g.packets += 1;
    g.charges[h] = (g.charges[h] + gained).min(MAX_CHARGES);
    let (hurts, full) = (g.packets % PACKETS_PER_HURT == 0, g.charges[h] >= MAX_CHARGES);
    let keep = 1.0 - drain(gained);
    let p = &mut f.p[h];
    for s in [ATT, DEF, RNG, MAG] {
        p.dynamic[s] = ((p.fixed[s] as f64 * keep) as i32).max(1);
    }
    if hurts {
        f.impact_pub(h, hurt(gained));
    }
    if full {
        end_round(f);
    }
}

fn house_tick(f: &mut Fight) {
    let h = m(f).hunted;
    if !in_house(f, h) {
        mm(f).house_hurt = 0;
        return;
    }
    mm(f).house_hurt += 1;
    if m(f).house_hurt % 15 == 0 {
        f.impact_pub(h, HOUSE_DAMAGE);
    }
}

/// FogMatch.endRound: the break, the stone taken back, both fights stopped.
fn end_round(f: &mut Fight) {
    if !matches!(m(f).phase, Phase::Playing | Phase::Countdown) {
        return;
    }
    let tick = f.tick;
    let h = m(f).hunted;
    {
        let g = mm(f);
        g.phase = Phase::Break;
        g.ticks = BREAK;
        g.invisible[h] = false;
    }
    take_stone(&mut f.p[h]);
    for p in f.p.iter_mut() {
        if p.running {
            p.stop_combat(tick);
        }
    }
}

fn take_stone(p: &mut Fighter) {
    if stone_worn(p) {
        p.equip[3] = Slot::default();
        p.worn_changed(true);
    }
    for s in 0..28 {
        if p.inv[s].n > 0 && STONES.contains(&p.inv[s].id) {
            p.put(s, Slot::default());
        }
    }
    for s in [ATT, DEF, RNG, MAG] {
        p.dynamic[s] = p.fixed[s];
    }
}

/// FogMatch.finish: the winner by charges; the episode's end.
fn finish(f: &mut Fight) {
    let g = mm(f);
    g.phase = Phase::Over;
    g.winner = if g.charges[0] > g.charges[1] { 0 } else if g.charges[1] > g.charges[0] { 1 } else { 2 };
    let tick = f.tick;
    for i in 0..2 {
        // FogMatch.leave: the stone and the game's supplies taken back, everything restored, out to the lobby by Fiara
        take_stone(&mut f.p[i]);
        let p = &mut f.p[i];
        for s in 0..28 {
            if p.inv[s].n > 0 && [BANDAGES, ORB, ELEMENTAL, CATALYTIC].contains(&p.inv[s].id) {
                p.put(s, Slot::default());
            }
        }
        if p.running {
            p.stop_combat(tick);
        }
        restore(p);
        p.teleport = Some((53, -95));
    }
}

// ---- the game's acts ----

/// FogMatch.canEnterHouse for side i.
fn can_enter(f: &Fight, i: usize) -> bool {
    let g = m(f);
    g.phase == Phase::Playing && g.hunted == i && g.charges[i] >= HOUSE_MIN && (g.left_house[i] < 0 || f.tick - g.left_house[i] >= HOUSE_COOLDOWN)
}
fn house_open(f: &Fight, i: usize) -> bool {
    can_enter(f, i) && cheb(at(f, i), nearest(at(f, i), &barriers())) <= 1
}
fn left_house(f: &mut Fight, i: usize) {
    let tick = f.tick;
    let g = mm(f);
    g.left_house[i] = tick;
    g.invisible[i] = false;
}
/// FogListeners.pass: through the barrier nearest side i.
fn pass(f: &mut Fight, i: usize) -> bool {
    let bar = nearest(at(f, i), &barriers());
    let mut house = HOUSES[0];
    for &h in &HOUSES[1..] {
        if ((bar.0 - h.0) as f64).hypot((bar.1 - h.1) as f64) < ((bar.0 - house.0) as f64).hypot((bar.1 - house.1) as f64) {
            house = h;
        }
    }
    let (dx, dy) = ((bar.0 - house.0).signum(), (bar.1 - house.1).signum());
    if in_house(f, i) {
        f.p[i].teleport = Some((house.0 + 3 * dx, house.1 + 3 * dy));
        left_house(f, i);
        return true;
    }
    if !can_enter(f, i) {
        return false;
    }
    f.p[i].teleport = Some((house.0 + dx, house.1 + dy));
    // FogMatch.enteredHouse: the barrier's bite, hidden, the hunter's fight off
    f.impact_pub(i, HOUSE_DAMAGE);
    mm(f).invisible[i] = true;
    let tick = f.tick;
    let t = 1 - i;
    if f.p[t].running {
        f.p[t].stop_combat(tick);
    }
    true
}
/// FogMatch.warp through a house's portal.
fn warp(f: &mut Fight, i: usize) -> bool {
    if !in_house(f, i) {
        return false;
    }
    {
        let g = mm(f);
        g.charges[i] = (g.charges[i] - (g.charges[i] as f64 * 0.05) as i32).max(0);
    }
    let to = if f.r.random(5) == 0 {
        left_house(f, i);
        let (x, y) = (f.r.random2(-4, 5), f.r.random2(-4, 5));
        free_near((x, y), 4)
    } else {
        let here = house_at(at(f, i));
        let others: Vec<(i32, i32)> = HOUSES.iter().enumerate().filter(|(k, _)| Some(*k) != here).map(|(_, &h)| h).collect();
        let h = others[f.t.next_int(others.len() as i32) as usize];
        (h.0, h.1 - 1)
    };
    f.p[i].teleport = Some(to);
    true
}
fn first_slot(p: &Fighter, ids: &[i32]) -> Option<(usize, i32)> {
    ids.iter().find_map(|&id| p.slot_of(id).map(|s| (s, id)))
}

impl Fight {
    /// core.api.impact on a player: the hit now (ImpactHandler.manualHit), then a hurt sound drawn (playHurtAudio's
    /// random(), the thread's generator: the pair's own in its scope).
    pub(crate) fn impact_pub(&mut self, v: usize, hit: i32) {
        self.impact_manual(v, hit);
        self.t.next_int(4);
    }

    fn fog_alive(&self, i: usize) -> bool {
        self.p[i].hp > 0 && m(self).dying[i] < 0
    }
    fn fog_click(&mut self, i: usize, ids: &[i32], op: u8) -> bool {
        match first_slot(&self.p[i], ids) {
            Some((slot, id)) => {
                self.packets.push(Packet::Item(i as u8, slot as u8, id, op));
                true
            }
            None => false,
        }
    }
    /// Fog.casts: ice (0) or blood barrage (1) casts the runes pay for.
    pub fn fog_casts(&self, i: usize, k: usize) -> i32 {
        let sp = &data().spells[k];
        let (mut e, mut c) = (0, 0);
        for &(id, n) in &sp.runes {
            if [556, 555, 557, 554].contains(&id) { e += n } else { c += n }
        }
        let (ne, nc) = (self.p[i].count(ELEMENTAL), self.p[i].count(CATALYTIC));
        (if e == 0 { i32::MAX } else { ne / e }).min(if c == 0 { i32::MAX } else { nc / c }).min(999)
    }
    fn fog_castable(&self, i: usize, k: usize) -> bool {
        let p = &self.p[i];
        p.ancient && self.staff_set(i) && p.dynamic[MAG] >= data().spells[k].level && self.fog_casts(i, k) > 0 && p.magic_delay <= self.tick && self.dist() <= 10.0
    }
    fn fog_melee_ok(&self, i: usize, k: usize) -> bool {
        let p = &self.p[i];
        if p.has_loads & (2 << k) == 0 {
            return false;
        }
        if k == 1 {
            return true;
        }
        let w = SPECS[k - 2];
        p.spec_energy >= special_cost(w) && (!it(w).two_handed || p.equip[5].n == 0 || p.free_slots() > 0)
    }

    /// Fog.masks for side i.
    pub fn fog_masks(&mut self, i: usize, out: &mut [i8]) {
        for p in self.p.iter_mut() {
            if p.stale {
                p.derive();
            }
        }
        let o = 1 - i;
        let g = m(self);
        let live = g.phase == Phase::Playing && self.fog_alive(i);
        let inside = live && in_house(self, i);
        let fight = live && !inside && !in_house(self, o);
        let free = self.p[i].frozen_ticks(self.tick) == 0;
        let p = &self.p[i];
        let mut k = 0;
        let mut put = |v: bool| {
            out[k] = v as i8;
            k += 1;
        };
        let melee: Vec<bool> = (1..=5).map(|j| fight && self.fog_melee_ok(i, j)).collect();
        let magic_set = p.lay.loads[0].is_some();
        let mage: Vec<bool> = (0..2).map(|j| fight && magic_set && self.fog_castable(i, j)).collect();
        let ranged = fight && p.has_loads & 2 != 0;
        put(true);
        put(mage.iter().any(|&x| x));
        put(ranged);
        put(melee.iter().any(|&x| x));
        put(true);
        melee.iter().for_each(|&v| put(v));
        put(true);
        mage.iter().for_each(|&v| put(v));
        let pts = p.prayer_points > 0.0;
        let level = p.fixed[PRAY];
        put(true);
        for q in OVERHEADS {
            put(live && pts && level >= data().prayers[q as usize].level);
        }
        put(live);
        let walk = live && !inside && free;
        let hunted = live && g.hunted == i;
        put(true);
        for _ in 0..8 {
            put(walk);
        }
        put(walk);
        put(walk);
        put(walk && hunted && !stone_worn(p) && !stone_carried(p));
        let at_disp = hunted && !inside && cheb(at(self, i), nearest(at(self, i), &DISPENSERS)) <= 1;
        put(true);
        put(at_disp && !stone_worn(p) && !stone_carried(p) && p.free_slots() > 0);
        put(hunted && stone_carried(p));
        put(inside || (hunted && house_open(self, i)));
        put(inside);
        put(live && p.hp < p.fixed[HP] && p.count(BANDAGES) > 0);
        put(live && p.count(ORB) > 0);
        put(live && !p.run && p.run_energy >= 1.0);
    }

    /// Fog.act for side i: one integer a head.
    pub fn fog_act(&mut self, i: usize, a: &[i32]) {
        let tick = self.tick;
        if m(self).phase != Phase::Playing || !self.fog_alive(i) {
            return;
        }
        match a[3] {
            pr @ 1..=3 => {
                let q = OVERHEADS[pr as usize - 1];
                if !self.p[i].praying(q) && self.p[i].prayer_points > 0.0 {
                    self.p[i].toggle(q);
                }
            }
            4 => {
                for q in OVERHEADS {
                    if self.p[i].praying(q) {
                        self.p[i].toggle(q);
                    }
                }
            }
            _ => {}
        }
        let g = a[5];
        let mut orb = false;
        match g {
            1 => {
                let p = &self.p[i];
                if m(self).hunted == i && !stone_worn(p) && !stone_carried(p) && p.free_slots() > 0 {
                    self.p[i].add(STONE, 1, None);
                }
            }
            2 => {
                self.fog_click(i, &STONES, 0);
            }
            3 => {
                pass(self, i);
            }
            4 => {
                warp(self, i);
            }
            5 => {
                let p = &mut self.p[i];
                if p.hp < p.fixed[HP] {
                    if let Some((s, _)) = first_slot(p, &[BANDAGES]) {
                        p.put(s, Slot::default());
                        p.hp = (p.hp + BANDAGE_HEAL).min(p.fixed[HP]);
                    }
                }
            }
            6 => {
                if let Some((s, _)) = first_slot(&self.p[i], &[ORB]) {
                    if in_house(self, i) {
                        left_house(self, i);
                    }
                    self.p[i].put(s, Slot::default());
                    let (x, y) = (self.r.random2(-2, 3), self.r.random2(-2, 3));
                    self.p[i].teleport = Some(free_near((x, y), 3));
                    orb = true;
                }
            }
            7 => self.p[i].run = true,
            _ => {}
        }
        if g == 3 || g == 4 || orb {
            return;
        }
        let attack = if (1..=3).contains(&a[0]) { a[0] as usize } else { 0 };
        let melee = if attack == 3 { a[1].clamp(1, 5) as usize } else { 0 };
        let spell = if attack == 1 { a[2].clamp(1, 2) as usize } else { 0 };
        let fighting = self.p[i].attacking();
        let mut wielded = false;
        let lay = &self.p[i].lay;
        let load = match attack { 1 => lay.loads[0].clone(), 2 => lay.loads[1].clone(), 3 => lay.loads[1 + melee].clone(), _ => None };
        if let Some(l) = load {
            for &id in &l.ids[..l.n] {
                if !self.p[i].wears(id) && self.fog_click(i, &[id], 0) {
                    wielded = true;
                }
            }
        }
        let bd = self.p[i].build;
        let p = &mut self.p[i];
        if attack > 0 && p.prayer_points > 0.0 {
            let prayers: &[u8] = match attack { 1 if bd.mystic => &[P_MYSTIC_MIGHT], 2 if bd.eagle => &[P_EAGLE_EYE], 3 => &bd.boosts[..bd.nboosts], _ => &[] };
            for &pr in prayers {
                if !p.praying(pr) && p.fixed[PRAY] >= data().prayers[pr as usize].level {
                    p.toggle(pr);
                }
            }
        }
        if attack > 0 {
            if melee >= 2 && !p.spec_on {
                let cost = special_cost(p.weapon());
                if wielded {
                    p.respec = true;
                } else if cost > 0 && p.spec_energy >= cost {
                    p.spec_on = true;
                    if fighting && p.weapon() == MAUL {
                        self.maul(i, false);
                    }
                }
            } else if melee < 2 && p.spec_on {
                p.spec_on = false;
            }
        }
        let mv = a[4];
        let to = if self.p[i].frozen_ticks(tick) > 0 || in_house(self, i) {
            None
        } else {
            match mv {
                1..=8 => Some((self.p[i].x + DIRS[mv as usize - 1].0, self.p[i].y + DIRS[mv as usize - 1].1)),
                9 => Some((0, 0)),
                10 => Some(nearest(at(self, i), &barriers())),
                11 => Some(nearest(at(self, i), &DISPENSERS)),
                _ => None,
            }
        };
        if let Some((x, y)) = to {
            self.packets.push(Packet::Walk(i as u8, x, y));
            return;
        }
        if attack == 1 {
            if self.fog_castable(i, spell - 1) {
                self.packets.push(Packet::Cast(i as u8, spell as u8 - 1));
            }
        } else if attack > 1 && self.p[i].respec {
            self.p[i].reattack = true; // a special waits for its bar (act_walk's)
        } else if attack > 1 && (wielded || !fighting) {
            self.packets.push(Packet::Attack(i as u8));
        }
    }

    /// Fog.arrays: side i's row (self, opponent, game, events, privileged), each column a double written as a float.
    pub fn fog_observe(&self, i: usize, ev: [f64; 4], row: &mut [f32]) {
        let o = 1 - i;
        let g = m(self);
        let (p, q) = (&self.p[i], &self.p[o]);
        let tick = self.tick;
        let kind = |f: &Fighter| if f.equip[3].n > 0 { it(f.equip[3].id).kind } else { -1 };
        let w = kind(p);
        let mut v: Vec<f64> = Vec::with_capacity(ROW);
        v.extend([p.hp as f64 / 99.0, p.prayer_points / 99.0]);
        v.extend(OVERHEADS.map(|x| b(p.praying(x))));
        v.extend([p.run_energy / 100.0, b(p.run), p.spec_energy as f64 / 100.0, p.frozen_ticks(tick) as f64 / 16.0,
            1.0 - p.dynamic[ATT] as f64 / p.fixed[ATT] as f64, 1.0 - p.dynamic[DEF] as f64 / p.fixed[DEF] as f64,
            p.count(BANDAGES) as f64 / 5.0, b(p.count(ORB) > 0), b(stone_worn(p)), b(stone_carried(p)), b(w == 0), b(w == 1), b(w == 2),
            self.fog_casts(i, 0) as f64 / 50.0, self.fog_casts(i, 1) as f64 / 50.0]);
        if in_house(self, o) {
            v.extend([0.0; 13]);
        } else {
            let ow = kind(q);
            v.extend([1.0, q.hp as f64 / q.fixed[HP] as f64]);
            v.extend(OVERHEADS.map(|x| b(q.praying(x))));
            v.extend([q.frozen_ticks(tick) as f64 / 16.0, b(stone_worn(q)), b(ow == 0), b(ow == 1), b(ow == 2), (q.x - p.x) as f64 / 48.0, (q.y - p.y) as f64 / 48.0,
                cheb(at(self, o), at(self, i)) as f64 / 48.0]);
        }
        let hunted = g.hunted == i;
        let play = g.phase == Phase::Playing;
        let me = at(self, i);
        let (house, disp) = (nearest(me, &barriers()), nearest(me, &DISPENSERS));
        let cool = if g.left_house[i] < 0 { 0 } else { (HOUSE_COOLDOWN - (tick - g.left_house[i])).max(0) };
        v.extend([b(hunted), b(play), b(g.phase == Phase::Countdown), b(g.round == 2), if play { g.ticks as f64 / ROUND_TICKS as f64 } else { 0.0 },
            g.charges[i] as f64 / MAX_CHARGES as f64, g.charges[o] as f64 / MAX_CHARGES as f64,
            if hunted { packet(distance(me)) as f64 / 28.0 } else { 0.0 }, (PACKET_TICKS - g.since_packet) as f64 / PACKET_TICKS as f64,
            (PACKETS_PER_HURT - g.packets % PACKETS_PER_HURT) as f64 / PACKETS_PER_HURT as f64, b(in_house(self, i)), cool as f64 / HOUSE_COOLDOWN as f64,
            b(play && hunted && house_open(self, i)), me.0 as f64 / 48.0, me.1 as f64 / 48.0, distance(me) as f64 / 48.0,
            (house.0 - me.0) as f64 / 48.0, (house.1 - me.1) as f64 / 48.0, (disp.0 - me.0) as f64 / 48.0, (disp.1 - me.1) as f64 / 48.0]);
        v.extend(ev);
        // the build entry: its styles against the opponent in view, magic by the game's own runes
        let seen = !in_house(self, o);
        let cast = |k: usize| p.lay.loads[0].is_some() && p.ancient && self.staff_set(i) && p.dynamic[MAG] >= data().spells[k].level && self.fog_casts(i, k) > 0;
        let mut styles = if seen { self.own_sets(i, o) } else { [(0.0, 0); 3] };
        styles[2] = match (0..2).find(|&k| cast(k)) { Some(k) if seen => (styles[2].0, data().spells[k].base), _ => (0.0, 0) };
        v.extend(crate::build::block(&p.fixed, styles, cast(0), false).map(|x| x as f64));
        v.extend([p.hp as f64 / 1000.0, q.hp as f64 / 1000.0, (q.x - p.x) as f64 / 48.0, (q.y - p.y) as f64 / 48.0]);
        for (k, x) in v.iter().enumerate() {
            row[k] = *x as f32;
        }
    }

    /// Env.restart's part for side i in the fog task: the character new, its build drawn, its fixture (Fog.fixture) on.
    fn fog_setup(&mut self, i: usize) {
        if i == 0 {
            self.draw_pool();
        }
        let tick = self.tick;
        let build = self.brought(i);
        let p = &mut self.p[i];
        if p.running {
            p.stop_combat(tick);
        }
        p.clear_pulse(tick);
        p.q_reset();
        p.build = build;
        p.lay = super::space::layout_of(&build);
        p.bot = None;
        p.quests |= (build.name < 2) as u8 | ((build.tier_down as u8) << 1);
        if build.name == super::gear::DRAWN {
            p.quests |= super::gear::quest_bits(&build);
        }
        (p.run, p.run_energy, p.ancient, p.armour_set, p.energy_on) = (false, 100.0, build.ancient, -1, false);
        p.origin = Some((1663, 5694));
        p.fixed = build.stats;
        p.dynamic = build.stats;
        p.set_xp();
        p.hp = build.stats[HP];
        p.prayer_points = build.stats[PRAY] as f64;
        p.spec_energy = 100;
        p.dead = false;
        p.spec_on = false;
        p.nprayers = 0;
        super::curses::clear(p);
        p.prayed();
        (p.next_eat, p.next_consume, p.next_drink, p.magic_delay) = (0, 0, 0, 0);
        p.next_attack = tick;
        (p.frozen, p.immune, p.poison) = (0, 0, 0);
        p.spell = -1;
        p.equip = [Slot::default(); 14];
        (p.inv, p.cnt, p.free) = ([Slot::default(); 28], [0; NCLASS], 28);
        let mut carried: Vec<i32> = Vec::new();
        for id in (1..build.nsets).flat_map(|k| build.set(k).iter().copied()).chain(build.items.iter().copied().filter(|&x| x != 0)) {
            if !build.set(0).contains(&id) && !carried.contains(&id) {
                carried.push(id);
            }
        }
        for id in carried {
            p.add(id, 1, None);
        }
        p.add(BANDAGES, 5, None);
        p.add(ELEMENTAL, 1000, None);
        p.add(CATALYTIC, 300, None);
        p.add(ORB, 1, None);
        for &id in build.set(0) {
            p.equip[it(id).slot as usize] = Slot { id, n: 1 };
        }
        if let Some((id, n)) = build.quiver() {
            p.equip[it(id).slot as usize] = Slot { id, n };
        }
        p.worn_changed(true);
        p.teleport = Some((37 + i as i32, -94)); // Fog.LOBBY, side by side
        p.done = false;
        (p.steps, p.ticks, p.ev_dealt, p.ev_taken, p.credit, p.landed) = (0, 0, 0, 0, 0, 0);
        p.nlog = 0; // Duel.begin: a new fight's swing log
    }

    fn fog_first(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            let seen = (m(self).charges[i], m(self).charges[1 - i]);
            mm(self).seen[i] = seen;
            (self.p[i].ev_dealt, self.p[i].ev_taken, self.p[i].credit, self.p[i].landed) = (0, 0, 0, 0);
            self.p[i].since = self.tick; // Fog.begin
            self.fog_observe(i, [0.0; 4], &mut rows[i * ROW..(i + 1) * ROW]);
            self.fog_masks(i, &mut masks[i * MASKS..(i + 1) * MASKS]);
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
        }
    }

    /// env_reset: both characters new, their fixtures' two ticks, the match begun.
    pub fn fog_reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.ground = Some(ground());
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        self.fog_setup(0);
        self.fog_setup(1);
        self.world_tick();
        self.world_tick();
        begin_match(self);
        self.fog_first(0, rows, masks, outs);
    }

    /// env_step's null acts: the pair starts over in place and its next match begins; the step's tick lands the fixtures.
    pub fn fog_restart(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.fog_setup(0);
        self.fog_setup(1);
        begin_match(self);
        self.world_tick();
        self.fog_first(1, rows, masks, outs);
    }

    /// env_step's acts: both sides' acts, a tick, the step ends (a wield's attack again), and what it paid.
    pub fn fog_step(&mut self, acts: [&[i32]; 2], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            self.fog_act(i, acts[i]);
        }
        self.world_tick();
        self.step_end(0);
        self.step_end(1);
        for i in 0..2 {
            outs[i] = self.fog_settle(i, rows, masks);
        }
    }

    /// Fog.settle for side i: the charges gathered on both sides since its last step, the match's end, its next row.
    fn fog_settle(&mut self, i: usize, rows: &mut [f32], masks: &mut [i8]) -> Out {
        let (mine, theirs) = (m(self).charges[i], m(self).charges[1 - i]);
        let (was_mine, was_theirs) = m(self).seen[i];
        mm(self).seen[i] = (mine, theirs);
        let (gained, lost) = ((mine - was_mine).max(0), (theirs - was_theirs).max(0));
        let (over, winner) = (m(self).phase == Phase::Over, m(self).winner);
        // Fog.shape, the duel's protected column (space.rs settle): each of the opponent's swings at this side since its
        // last step, +- its speed / 5 by whether this side's overhead met it
        let protected = { let (o, since) = (&self.p[1 - i], self.p[i].since); o.log[..o.nlog.min(16)].iter().filter(|s| s.tick >= since).map(|s| (if s.prayer == s.style { 1.0 } else { -1.0 }) * s.speed as f64 / 5.0).sum::<f64>() as f32 };
        self.p[i].since = self.tick;
        let p = &mut self.p[i];
        p.steps += 1;
        p.ticks += 1;
        let (dealt, taken, landed) = (p.ev_dealt, p.ev_taken, p.credit);
        (p.ev_dealt, p.ev_taken, p.credit) = (0, 0, 0);
        let mut out = Out::default();
        let end = if !over { 0.0 } else if winner == i as i8 { 1.0 } else if winner == 2 { 0.0 } else { -1.0 };
        out.reward = (gained - lost) as f64 / PAY + end;
        out.terminated = over;
        out.truncated = !over && p.ticks >= 2 * (COUNTDOWN + ROUND_TICKS + 5) + 20;
        p.done = out.terminated || out.truncated;
        out.info[0] = dealt as f32;
        out.info[19] = landed as f32; // the hitpoints its own hits took (Player.credit)
        out.info[1] = taken as f32;
        out.info[2] = b(over && winner == i as i8) as f32;
        out.info[3] = b(over && winner == 2) as f32;
        out.info[4] = mine as f32;
        out.info[5] = theirs as f32;
        out.info[6] = protected;
        out.info[11] = p.steps as f32;
        let ev = [dealt as f64 / 50.0, taken as f64 / 50.0, gained as f64 / 28.0, lost as f64 / 28.0];
        self.fog_observe(i, ev, &mut rows[i * ROW..(i + 1) * ROW]);
        self.fog_masks(i, &mut masks[i * MASKS..(i + 1) * MASKS]);
        out
    }
}

/// N matches stepped together, agent 2k and 2k+1 match k's sides: the duel's Kernel over the fog space's rows.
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
        let per = (n / (self.threads * 16)).clamp(8, 256);
        let parts = std::sync::Mutex::new(self.fights.chunks_mut(per).zip(rows.chunks_mut(per * 2 * ROW).zip(masks.chunks_mut(per * 2 * MASKS))).enumerate());
        pool.run(&|| loop {
            let Some((c, (fights, (rows, masks)))) = parts.lock().unwrap().next() else { break };
            for (k, (fight, (row, mask))) in fights.iter_mut().zip(rows.chunks_mut(2 * ROW).zip(masks.chunks_mut(2 * MASKS))).enumerate() {
                one(fight, row, mask, c * per + k);
            }
        });
    }

    /// env_reset: every match's first rows; restore counters as a world's logins leave them (the duel's Kernel::reset_to).
    pub fn reset_to<S: Fn(usize, &[Out; 2]) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: S) {
        let n = 2 * self.fights.len() as i32;
        self.each(rows, masks, |fight, row, mask, out, k| {
            fight.fog_reset(row, mask, out);
            for (i, p) in fight.p.iter_mut().enumerate() {
                let c = 2 * (n - 2 * k as i32 - i as i32);
                (p.restore, p.spec_restore) = (c % 101, c % 51);
            }
        }, sink);
    }

    /// env_step with ticks 1: `acts` holds six heads an agent; a pair whose first head is negative starts over.
    pub fn step_to<S: Fn(usize, &[Out; 2]) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: S) {
        self.each(rows, masks, |fight, row, mask, out, k| {
            let a = &acts[k * 12..k * 12 + 12];
            if a[0] < 0 {
                fight.fog_restart(row, mask, out);
            } else {
                fight.fog_step([&a[..6], &a[6..]], row, mask, out);
            }
        }, sink);
    }
}
