//! Bounty Hunter (platform.rl.Bounty over content.minigame.bountyhunter.BountyHunterActivity) as a duel pair's
//! episode: the fight is the duel's (engine.rs, space.rs: clicks, swings, walks, prayers, the macro row) on the
//! craters' ground in absolute tiles ([ground]: the three craters of bounty_data.txt in one box), and this module is
//! what the game adds: the crater a pair's levels pick, the entry points, the targets the task sets, the zone's
//! enter and leave as a teleport lands (entry immunity, the pick-up and leave penalties kept as the engine's
//! attributes are, skulls), the exit portals, the death the craters keep (DeathTask, then Player.finalizeDeath under
//! the PvP rule: Protect Item's one item kept), the loss priced from the data file's values, and the `bounty` space's
//! heads, masks and rows.

use super::engine::it;
use super::*;
use crate::path::Ground;
use std::sync::OnceLock;

pub const BUDGET: i32 = 1000;
pub const PRICE: f64 = 10_000_000.0;
/// 2009's rule: at most this many weapons into the crater (the rest of a kit left out of the pack).
pub const WEAPONS: usize = 4;
/// A walk's leg toward or away from the opponent, in tiles.
pub const LEG: i32 = 16;
/// BountyHunterActivity: a newcomer's immunity, the pick-up and leave penalties, in ticks.
pub const JOINED: i32 = 10;
pub const PENALTY: i32 = 300;
/// DeathTask's wait: the player's death animation's length in ticks.
pub const DEATH_TICKS: i32 = 4;
pub const P_PROTECT_ITEMS: u8 = 10;
/// CraterType: each crater's level, its zone's south-west corner (192 x 192 tiles) and where its portals lead.
pub const CRATERS: [(i32, (i32, i32), (i32, i32)); 3] = [(3, (2688, 5632), (3152, 3672)), (50, (2944, 5632), (3158, 3680)), (95, (3200, 5632), (3164, 3685))];
pub const SIZE: i32 = 192;
/// Bounty.LOBBY (the low crater's exit, outside every crater): where a pair is kitted, side by side.
pub const LOBBY: (i32, i32) = (3152, 3672);
/// BountyHunterActivity.getSpawnLocation: where a death in a crater wakes.
pub const SPAWN: (i32, i32) = (3166, 3679);
/// BountyHunterActivity.EXIT_OFFSETS: the entry points, from a crater's corner.
pub const ENTRIES: [(i32, i32); 30] = [(19, 58), (24, 44), (29, 34), (36, 22), (52, 17), (14, 72), (15, 85), (17, 127), (14, 133), (19, 151), (38, 163), (49, 170), (64, 20), (84, 16), (106, 18),
    (69, 176), (85, 176), (127, 174), (130, 21), (138, 33), (155, 48), (163, 53), (172, 60), (174, 64), (176, 106), (178, 84), (155, 169), (162, 162), (163, 153), (173, 136)];
/// Bounty.HEADS: attack, melee, mage, potion, food, karambwan, prayer, walk, bounty.
pub const HEADS: [usize; 9] = [4, 6, 3, 7, 2, 2, 5, 12, 4];
pub const MASKS: usize = 45;
/// DuelMacro's row (self 316, opponent 61, events 7, fight 60, kit 23), the bounty entry's 23, the build entry's 15, the privileged 21.
pub const ROW: usize = 526;
const MACRO: usize = 467;
const COLS: usize = 23;
/// The duel's own width: the hitpoints a row's hits took (its last float) are read for every task.
pub const INFO: usize = super::INFO;
const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];

/// What bounty_data.txt (KernelBountyGoldenTest's) holds: the ground, each crater's portals, items' alchemy and guide
/// values: [0] the test world's (V lines: the golden files'), [1] the league's (L lines: a world with its Grand Exchange,
/// as the pool and live worlds are; Cfg.league).
pub struct Data {
    pub ground: Ground,
    /// each portal's south-west tile and its footprint, x by y tiles (the definition's 1 x 2 turned by its rotation)
    pub portals: [Vec<((i32, i32), (i32, i32))>; 3],
    alch: [Vec<i32>; 2],
    guide: [Vec<i64>; 2],
}

/// What any equippable item is worth when a loadout wears one a minigame's own file does not list: its high alchemy value,
/// and as its guide price that in the test world and its store value in the league's (gear_data.txt's alch lines); -1 for
/// what is no gear. By item id, the test world's and the league's, under the file's own lines.
pub(crate) fn any_gear() -> ([Vec<i32>; 2], [Vec<i64>; 2]) {
    let (mut alch, mut guide) = ([vec![-1; 30000], vec![-1; 30000]], [vec![0i64; 30000], vec![0i64; 30000]]);
    for line in include_str!("../../tests/golden/gear_data.txt").lines().filter_map(|l| l.strip_prefix("alch ")) {
        let t: Vec<i64> = line.split_whitespace().map(|x| x.parse().unwrap()).collect();
        let id = t[0] as usize;
        (alch[0][id], alch[1][id], guide[0][id], guide[1][id]) = (t[1] as i32, t[1] as i32, t[1], t[2]);
    }
    (alch, guide)
}

pub fn data() -> &'static Data {
    static D: OnceLock<Data> = OnceLock::new();
    D.get_or_init(|| {
        let text = include_str!("../../tests/golden/bounty_data.txt");
        let names = ["low", "mid", "high"];
        let mut g = String::new();
        let mut portals: [Vec<((i32, i32), (i32, i32))>; 3] = Default::default();
        let (mut alch, mut guide) = any_gear();
        for line in text.lines() {
            let t: Vec<&str> = line.split_whitespace().collect();
            let n = |k: usize| -> i32 { t[k].parse().unwrap() };
            if let Some(c) = names.iter().position(|&x| x == t[0]) {
                let (sx, sy) = CRATERS[c].1;
                g += &format!("g {} {} {} {} {}\n", sx + n(1), sy + n(2), sy + n(3), t[4], t[5]);
            } else if t[0] == "portal" {
                let c = names.iter().position(|&x| x == t[1]).unwrap();
                portals[c].push(((CRATERS[c].1 .0 + n(2), CRATERS[c].1 .1 + n(3)), (n(4), n(5))));
            } else if t[0] == "V" || t[0] == "L" {
                let k = (t[0] == "L") as usize;
                alch[k][n(1) as usize] = n(2);
                guide[k][n(1) as usize] = t[3].parse().unwrap();
            }
        }
        Data { ground: Ground::read(&g, "g", CRATERS[0].1 .0, CRATERS[2].1 .0 + SIZE, CRATERS[0].1 .1, CRATERS[0].1 .1 + SIZE), portals, alch, guide }
    })
}

/// The craters' ground in absolute tiles.
pub fn ground() -> &'static Ground {
    &data().ground
}
/// An item's high alchemy value (DeathTask's order of what is kept), the test world's or the league's.
pub fn alch(id: i32, league: bool) -> i32 {
    let v = data().alch[league as usize][id as usize];
    assert!(v >= 0, "item {id} has no value in bounty_data.txt");
    v
}
/// Boss.guide: an item's guide price, the test world's or the league's.
pub fn guide(id: i32, league: bool) -> i64 {
    data().guide[league as usize][id as usize]
}

/// Skills.calculateCombatLevel from the static levels (no Summoning: a fixture trains none).
pub fn combat_level(s: &[i32; 7]) -> i32 {
    let f = |v: i32| v as f64;
    let base = 0.25 * (f(s[DEF]) + f(s[HP]) + (0.5 * f(s[PRAY])).floor());
    let melee = 0.325 * (f(s[ATT]) + f(s[STR]));
    let range = 0.325 * ((f(s[RNG]) / 2.0).floor() * 3.0);
    let magic = 0.325 * ((f(s[MAG]) / 2.0).floor() * 3.0);
    (base + melee.max(range.max(magic))) as i32
}
/// Bounty.crater: the highest crater whose bracket a combat level fits (CraterType.canEnter's).
pub fn crater(level: i32) -> u8 {
    (0..3).rev().find(|&c| level >= CRATERS[c].0 && (c == 2 || level <= CRATERS[c + 1].0 + 5)).unwrap_or(0) as u8
}
/// Which crater's zone a tile is in, -1 for none.
pub fn zone_of(at: (i32, i32)) -> i8 {
    CRATERS.iter().position(|c| at.0 >= c.1 .0 && at.0 < c.1 .0 + SIZE && at.1 >= c.1 .1 && at.1 < c.1 .1 + SIZE).map_or(-1, |c| c as i8)
}

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}
/// Bounty.atPortal: on or beside a portal's whole footprint (`portal`: its south-west tile and size), not its corner alone
/// (from an entry point beyond its far end the tile beside it is two off the corner).
pub fn at_portal(at: (i32, i32), portal: ((i32, i32), (i32, i32))) -> bool {
    let ((x, y), (w, h)) = portal;
    at.0 >= x - 1 && at.0 <= x + w && at.1 >= y - 1 && at.1 <= y + h
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
/// Kotlin's roundToInt (Math.round).
fn round(x: f64) -> i32 {
    (x + 0.5).floor() as i32
}

/// A side's part of the game as the engine keeps it on the player: its crater (BountyHunterActivity's extension and
/// entry), the attributes (bh_joined, pickup_penalty, exit_penalty: ticks while in a crater, what is left of a penalty
/// outside one, 0 for none), its skull, its entry's target and hunter (each the opponent or nobody), its death.
#[derive(Clone, Copy, Debug)]
pub struct Side {
    pub zone: i8,
    pub joined: i32,
    pub pickup: i32,
    pub exit: i32,
    pub skulled: bool,
    pub target: bool,
    pub hunter: bool,
    /// the tick its death began (DeathTask's tick:death), -1 for none
    pub dying: i32,
    /// impacts are refused until this tick (ImpactHandler's disabled ticks)
    pub shield: i32,
}

impl Side {
    fn new() -> Side {
        Side { zone: -1, joined: 0, pickup: 0, exit: 0, skulled: false, target: false, hunter: false, dying: -1, shield: 0 }
    }
}

/// A pair's craters: each side's part, and the episode (Bounty.Side: the crater, who hunts, how it went).
#[derive(Clone, Debug)]
pub struct Crater {
    pub s: [Side; 2],
    pub crater: u8,
    pub hunts: [bool; 2],
    pub linked: bool,
    pub victim: i8,
    pub lost: i64,
    /// what the victim carried as it fell (the run's pay: the share of it lost)
    pub kit: i64,
    pub exited: i8,
}

impl Crater {
    fn new() -> Crater {
        Crater { s: [Side::new(); 2], crater: 0, hunts: [true; 2], linked: false, victim: -1, lost: 0, kit: 0, exited: -1 }
    }
}

fn c(f: &Fight) -> &Crater {
    f.bounty.as_deref().unwrap()
}
fn cm(f: &mut Fight) -> &mut Crater {
    f.bounty.as_deref_mut().unwrap()
}
fn at(f: &Fight, i: usize) -> (i32, i32) {
    (f.p[i].x, f.p[i].y)
}

// ---- the engine's hooks (engine.rs) ----

/// DeathTask.isDead.
fn dead(f: &Fight, i: usize) -> bool {
    c(f).s[i].dying >= 0
}
/// CombatPulse.pulse's first check: either side in its death.
pub(crate) fn dying(f: &Fight, i: usize) -> bool {
    dead(f, i) || dead(f, 1 - i)
}
/// A swing's hit pulse at its turn: either side in its death, and it is dropped.
pub(crate) fn dropped(f: &Fight, by: usize) -> bool {
    dying(f, by)
}
/// A side in its death (DeathTask's lock): its item clicks are refused.
pub(crate) fn locked(f: &Fight, i: usize) -> bool {
    dead(f, i)
}
pub(crate) fn shielded(f: &Fight, v: usize) -> bool {
    c(f).s[v].shield > f.tick
}
/// Entity.isAttackable at a swing, side i on its opponent: each one's zone asks continueAttack in turn
/// (BountyHunterActivity's: no swing at a newcomer; the swing takes the attacker's immunity, then its victim's).
pub(crate) fn attackable(f: &mut Fight, i: usize) -> bool {
    let (tick, o) = (f.tick, 1 - i);
    let g = cm(f);
    if g.s[i].zone >= 0 {
        if g.s[o].joined > tick {
            return false;
        }
        g.s[i].joined = 0;
    }
    if g.s[o].zone >= 0 {
        if g.s[i].joined > tick {
            return false;
        }
        g.s[o].joined = 0;
    }
    true
}
/// ImpactHandler: a side at 0 hitpoints starts its death (DeathTask.start): what it was doing stops, it cannot be hit.
pub(crate) fn fall(f: &mut Fight, v: usize) {
    let tick = f.tick;
    if c(f).s[v].dying >= 0 {
        return;
    }
    (cm(f).s[v].dying, cm(f).s[v].shield) = (tick, tick + 50);
    let p = &mut f.p[v];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.clear_pulse(tick);
    f.q.push(Pulse::BountyDeath(v as u8));
}

/// BHOptionHandler's exit: a tick on, the crater's portal takes the side out.
pub(crate) fn exit_pulse(f: &mut Fight, i: usize) -> bool {
    let z = c(f).s[i].zone;
    if z >= 0 {
        f.p[i].teleport = Some(CRATERS[z as usize].2);
    }
    false
}

/// DeathTask.exec, then stop: Player.finalizeDeath in a crater (the zone's death, the PvP rule's kept item, the rest
/// lost, everything restored) and the respawn outside.
pub(crate) fn death_pulse(f: &mut Fight, v: usize) -> bool {
    let tick = f.tick;
    if c(f).s[v].dying > tick - DEATH_TICKS {
        return true;
    }
    cm(f).s[v].dying = -1;
    let k = 1 - v;
    {
        let p = &mut f.p[v];
        p.spec_energy = 100;
        p.run_energy = 100.0;
    }
    // BountyHunterActivity.death, the killer its opponent
    let g = cm(f);
    if g.s[v].zone >= 0 {
        if !g.s[v].hunter {
            g.s[k].pickup = tick + PENALTY; // a rogue's kill
        } else {
            if g.s[k].zone == g.s[v].zone {
                g.s[k].target = false;
            }
            g.s[v].hunter = false;
        }
        (g.s[v].pickup, g.s[v].exit) = (0, 0);
    }
    let count = if g.s[v].skulled { 0 } else { 3 } + f.p[v].praying(P_PROTECT_ITEMS) as usize;
    let (kept, _) = containers(&f.p[v], count, f.cfg.league);
    let p = &mut f.p[v];
    p.equip = [Slot::default(); 14];
    p.worn_changed(true);
    for s in 0..28 {
        if p.inv[s].n > 0 {
            p.put(s, Slot::default());
        }
    }
    for id in kept {
        p.add(id, 1, None);
    }
    cm(f).s[v].skulled = false;
    let p = &mut f.p[v];
    p.nprayers = 0;
    p.prayed();
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP]; // and nobody's hurt left on it
    p.hurt_by = -1;
    p.prayer_points = p.fixed[PRAY] as f64;
    (p.frozen, p.immune, p.poison) = (0, 0, 0);
    p.teleport = Some(SPAWN);
    cm(f).s[v].shield = tick + 4;
    false
}

/// DeathTask.getContainers under the PvP rule: the `count` most valuable by high alchemy kept (one of each), and
/// the guide value of what is lost. The engine's own scan over its 42-slot stacking container, ties to the later.
pub fn containers(p: &Fighter, count: usize, league: bool) -> (Vec<i32>, i64) {
    containers_by(p, count, |id| alch(id, league), |id| guide(id, league))
}

/// [containers] over any table of values (the Wilderness's: crate::wild).
pub fn containers_by(p: &Fighter, count: usize, alch: impl Fn(i32) -> i32, guide: impl Fn(i32) -> i64) -> (Vec<i32>, i64) {
    let mut worn: Vec<Option<(i32, i32)>> = vec![None; 42];
    let add = |worn: &mut Vec<Option<(i32, i32)>>, id: i32, n: i32| {
        if let Some(s) = worn.iter_mut().find(|s| s.map_or(false, |x| x.0 == id)) {
            s.as_mut().unwrap().1 += n;
        } else if let Some(s) = worn.iter_mut().find(|s| s.is_none()) {
            *s = Some((id, n));
        }
    };
    for s in p.inv.iter().chain(p.equip.iter()).filter(|s| s.n > 0) {
        add(&mut worn, s.id, s.n);
    }
    let mut kept: Vec<Option<i32>> = vec![None; count];
    for _ in 0..count {
        for j in 0..42 {
            let Some(item) = worn[j] else { continue };
            let mut x = 0;
            while x < count {
                let mut old = kept[x];
                if old.map_or(true, |k| alch(k) <= alch(item.0)) {
                    kept[x] = Some(item.0);
                    x += 1;
                    while x < count {
                        let next = kept[x];
                        kept[x] = old;
                        x += 1;
                        old = next;
                    }
                    if let Some(o) = old {
                        add(&mut worn, o, 1);
                    }
                    let now = worn[j].unwrap();
                    worn[j] = if now.1 - 1 < 1 { None } else { Some((now.0, now.1 - 1)) };
                    break;
                }
                x += 1;
            }
        }
    }
    (kept.into_iter().flatten().collect(), worn.iter().flatten().map(|&(id, n)| guide(id) * n as i64).sum())
}

/// ZoneMonitor.updateLocation for side i after its step or landing: the crater it left (leaveCrater), the one it
/// entered (enter).
pub(crate) fn moved(f: &mut Fight, i: usize) {
    let now = zone_of(at(f, i));
    let was = c(f).s[i].zone;
    if now == was {
        return;
    }
    let (tick, o) = (f.tick, 1 - i);
    if was >= 0 {
        let g = cm(f);
        if g.s[i].hunter && g.s[o].zone == was {
            g.s[o].target = false;
        }
        if g.s[i].target && g.s[o].zone == was {
            g.s[o].hunter = false;
        }
        let s = &mut g.s[i];
        (s.zone, s.target, s.hunter, s.skulled) = (-1, false, false, false);
        s.pickup = if s.pickup > tick { s.pickup - tick } else { 0 };
        s.exit = if s.exit > tick { s.exit - tick } else { 0 };
    }
    if now >= 0 {
        let s = &mut cm(f).s[i];
        (s.zone, s.target, s.hunter, s.skulled) = (now, false, false, true);
        if s.pickup != 0 {
            s.pickup += tick;
        }
        let exit = s.exit != 0;
        if exit {
            s.exit += tick;
        }
        s.joined = tick + JOINED;
        if exit && f.p[i].praying(P_PROTECT_ITEMS) {
            f.p[i].toggle(P_PROTECT_ITEMS);
        }
    }
}

impl Fight {
    fn bh(&self) -> &Crater {
        c(self)
    }
    fn in_crater(&self, i: usize) -> bool {
        self.bh().s[i].zone == self.bh().crater as i8
    }
    /// Bounty's dying: in its death, or at no hitpoints.
    fn bh_dying(&self, i: usize) -> bool {
        dead(self, i) || self.p[i].hp <= 0
    }
    /// Bounty.live: both in the crater, neither dying, nobody gone.
    fn bh_live(&self, i: usize) -> bool {
        self.in_crater(i) && self.in_crater(1 - i) && !self.bh_dying(i) && !self.bh_dying(1 - i) && self.bh().exited < 0
    }
    /// Bounty.penalty: ticks left of an attribute while in a crater, 0 outside one.
    fn penalty(&self, i: usize, v: i32) -> i32 {
        if self.bh().s[i].zone >= 0 { (v - self.tick).max(0) } else { 0 }
    }
    /// the nearest portal by its south-west tile, with its footprint
    fn nearest_portal(&self, i: usize) -> ((i32, i32), (i32, i32)) {
        let ps = &data().portals[self.bh().crater as usize];
        let mut best = ps[0];
        for &p in &ps[1..] {
            if cheb(at(self, i), p.0) < cheb(at(self, i), best.0) {
                best = p;
            }
        }
        best
    }
    /// Bounty.carried: what a side carries at guide prices.
    pub fn carried(&self, i: usize) -> i64 {
        let p = &self.p[i];
        p.inv.iter().chain(p.equip.iter()).filter(|s| s.n > 0).map(|s| guide(s.id, self.cfg.league) * s.n as i64).sum()
    }
    /// A leg toward (1) or away from (-1) the opponent, at most [LEG] tiles.
    fn leg(&self, i: usize, sign: i32) -> (i32, i32) {
        let (p, o) = (at(self, i), at(self, 1 - i));
        let (dx, dy) = ((o.0 - p.0) * sign, (o.1 - p.1) * sign);
        let d = dx.abs().max(dy.abs());
        if d <= LEG {
            return (p.0 + dx, p.1 + dy);
        }
        (p.0 + round(dx as f64 * LEG as f64 / d as f64), p.1 + round(dy as f64 * LEG as f64 / d as f64))
    }

    /// Bounty.masks for side i (after its row).
    pub fn bounty_masks(&self, i: usize, out: &mut [i8]) {
        let live = self.bh_live(i);
        let mut m = [0i8; super::MASKS];
        self.masks(i, &mut m);
        let p = &self.p[i];
        let mut k = 0;
        let mut put = |v: bool| {
            out[k] = v as i8;
            k += 1;
        };
        // attack, melee, mage, potion, food, karambwan: duel_macro's; then its prayer (after move and farcast there)
        let h = &super::HEAD_AT;
        for (at, n) in [(h[0], 4usize), (h[1], 6), (h[2], 3), (h[3], 7), (h[4], 2), (h[5], 2), (h[8], 5)] {
            for j in 0..n {
                put(if live { if at == 0 && j == 0 { true } else { m[at + j] != 0 } } else { j == 0 });
            }
        }
        let walk = live && p.frozen_ticks(self.tick) == 0;
        put(true);
        for _ in 0..11 {
            put(walk);
        }
        let exit = self.penalty(i, self.bh().s[i].exit) == 0;
        put(true);
        put(live && at_portal(at(self, i), self.nearest_portal(i)) && exit);
        put(live && !p.praying(P_PROTECT_ITEMS) && p.prayer_points > 0.0 && p.fixed[PRAY] >= data_prayer_level() && exit);
        put(live && !p.run && p.run_energy >= 1.0);
    }

    /// Bounty.act for side i: one integer a head.
    pub fn bounty_act(&mut self, i: usize, a: &[i32]) {
        if !self.bh_live(i) {
            return;
        }
        let tick = self.tick;
        match a[8] {
            1 => {
                if at_portal(at(self, i), self.nearest_portal(i)) && self.bh().s[i].exit <= tick {
                    self.q.push(Pulse::BountyExit(i as u8));
                    cm(self).exited = i as i8;
                }
            }
            2 => {
                if self.bh().s[i].exit <= tick && !self.p[i].praying(P_PROTECT_ITEMS) {
                    self.p[i].toggle(P_PROTECT_ITEMS);
                }
            }
            3 => self.p[i].run = true,
            _ => {}
        }
        if self.bh().exited >= 0 {
            return;
        }
        let w = a[7];
        let to = if self.p[i].frozen_ticks(tick) > 0 {
            None
        } else {
            match w {
                1..=8 => Some((self.p[i].x + DIRS[w as usize - 1].0, self.p[i].y + DIRS[w as usize - 1].1)),
                9 => Some(self.leg(i, 1)),
                10 => Some(self.nearest_portal(i).0),
                11 => Some(self.leg(i, -1)),
                _ => None,
            }
        };
        let macro_act = [a[0], a[1], a[2], a[3], a[4], a[5], 0, 0, a[6], 0];
        self.act_walk(i, &macro_act, to);
    }

    /// Bounty.arrays: side i's row (duel_macro's, the bounty entry, the privileged block) and masks.
    pub fn bounty_observe(&mut self, i: usize, step_ticks: i32, row: &mut [f32], mask: &mut [i8]) {
        self.observe(i, step_ticks, &mut row[..super::ROW]);
        row.copy_within(super::BUILD_AT..super::ROW, MACRO + COLS); // the build entry and the privileged block after the bounty entry, duel_macro's venge, clicks and gear left out
        let o = 1 - i;
        let g = self.bh();
        let (me, them, near) = (at(self, i), at(self, o), self.nearest_portal(i));
        let portal = near.0;
        let crater = g.crater as i8;
        let v = [b(self.in_crater(i)), b(self.in_crater(i) && g.s[i].target), b(g.s[o].zone == crater && g.s[o].target),
            self.penalty(i, g.s[i].joined) as f64 / JOINED as f64, self.penalty(o, g.s[o].joined) as f64 / JOINED as f64,
            self.penalty(i, g.s[i].pickup) as f64 / PENALTY as f64, self.penalty(i, g.s[i].exit) as f64 / PENALTY as f64,
            b(self.p[i].praying(P_PROTECT_ITEMS)), self.carried(i) as f64 / PRICE, self.carried(o) as f64 / PRICE,
            (them.0 - me.0) as f64 / 96.0, (them.1 - me.1) as f64 / 96.0, cheb(them, me) as f64 / 96.0,
            (portal.0 - me.0) as f64 / 32.0, (portal.1 - me.1) as f64 / 32.0, cheb(portal, me) as f64 / 32.0, b(at_portal(me, near)),
            (BUDGET - self.p[i].ticks).max(0) as f64 / BUDGET as f64, b(g.crater == 0), b(g.crater == 1), b(g.crater == 2),
            b(self.bh_dying(i)), b(self.bh_dying(o))];
        for (k, x) in v.iter().enumerate() {
            row[MACRO + k] = *x as f32;
        }
        self.bounty_masks(i, mask);
    }

    /// Env.restart's part for side i in the bounty task: the character new, its build drawn, Bounty.fixture on
    /// (duel_macro_mixed's kit at the lobby, its weapons past [WEAPONS] left out).
    fn bounty_setup(&mut self, i: usize) {
        self.mixed_setup(i, (LOBBY.0 + i as i32, LOBBY.1), WEAPONS);
    }

    /// What side i brings to an episode of duel_macro_mixed's kits: its loadout, its kit, else the draw.
    pub(crate) fn brought(&mut self, i: usize) -> Build {
        match (self.p[i].loadout, self.p[i].kit) {
            (Some(b), _) => b,
            (None, k) if k >= 0 => kit(k as u8),
            _ => { let n = self.r.next_int(4); kit(n as u8).vary(&mut self.r) }
        }
    }

    /// Env.restart's part for side i in a minigame of duel_macro_mixed's kits: the character new, its build drawn, the
    /// kit's fixture on at `at` with its weapons past `weapons` left out (Bounty.fixture's rule; the Fight Pit has none).
    pub(crate) fn mixed_setup(&mut self, i: usize, at: (i32, i32), weapons_cap: usize) {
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
        (p.run, p.run_energy, p.ancient, p.armour_set, p.energy_on) = (false, 100.0, build.ancient, -1, true);
        p.origin = Some((0, 0));
        p.fixed = build.stats;
        p.dynamic = build.stats;
        p.set_xp();
        p.hp = build.stats[HP];
        p.prayer_points = build.stats[PRAY] as f64;
        p.spec_energy = 100;
        p.dead = false;
        p.nprayers = 0;
        super::curses::clear(p);
        p.prayed();
        (p.next_eat, p.next_consume, p.next_drink, p.magic_delay) = (0, 0, 0, 0);
        p.next_attack = tick;
        (p.frozen, p.immune, p.poison) = (0, 0, 0);
        p.spell = -1;
        p.equip = [Slot::default(); 14];
        (p.inv, p.cnt, p.free) = ([Slot::default(); 28], [0; NCLASS], 28);
        let weapon = |id: i32| it(id).slot == 3;
        let mut weapons = build.set(0).iter().filter(|&&id| weapon(id)).count();
        let mut carried: Vec<i32> = Vec::new();
        for id in (1..build.nsets).flat_map(|k| build.set(k).iter().copied()).chain(build.items.iter().copied().filter(|&x| x != 0)) {
            if !build.set(0).contains(&id) && !carried.contains(&id) {
                carried.push(id);
            }
        }
        for id in carried {
            if weapon(id) {
                weapons += 1;
                if weapons > weapons_cap {
                    continue;
                }
            }
            p.add(id, 1, None);
        }
        for k in 0..build.npots {
            if build.pots[k] > 0 {
                p.add(build.potion(k).unwrap()[0], build.pots[k], None);
            }
        }
        if build.runes {
            for (id, n) in [(560, 120), (565, 80), (555, 120), (566, 10)] {
                p.add(id, n, None);
            }
        }
        if build.lunar {
            for (id, n) in LUNAR_RUNES {
                p.add(id, n, None);
            }
        }
        for &(id, n) in build.more_runes.iter().filter(|r| r.1 > 0) {
            p.add(id, n, None);
        }
        (p.venged, p.venge_at, p.venge_hid, p.recoil, p.ev_venge) = (false, -1, -1, 40, [0; 4]); // Duel.fresh
        p.add(build.food, build.foods, None);
        p.add(build.combo, build.combos, None);
        for &id in build.set(0) {
            p.equip[it(id).slot as usize] = Slot { id, n: 1 };
        }
        if let Some((id, n)) = build.quiver() {
            p.equip[it(id).slot as usize] = Slot { id, n };
        }
        p.worn_changed(true);
        p.teleport = Some(at);
        p.done = false;
        p.cols_for = 0;
        (p.steps, p.ticks, p.ev_dealt, p.ev_taken, p.credit, p.landed) = (0, 0, 0, 0, 0, 0);
    }

    /// Bounty.start: the crater for the pair's lower level, each side's entry point (enterCrater's draw), who hunts.
    fn bounty_start(&mut self) {
        let level = combat_level(&self.p[0].fixed).min(combat_level(&self.p[1].fixed));
        let cr = crater(level);
        let sw = CRATERS[cr as usize].1;
        for i in 0..2 {
            let e = ENTRIES[self.r.next_int(30) as usize];
            self.p[i].teleport = Some((sw.0 + e.0, sw.1 + e.1));
        }
        let hunts = match self.r.random(4) { 2 => [true, false], 3 => [false, true], _ => [true, true] };
        for p in self.p.iter_mut() {
            p.run = true;
        }
        let g = cm(self);
        (g.crater, g.hunts, g.linked, g.victim, g.lost, g.kit, g.exited) = (cr, hunts, false, -1, 0, 0, -1);
    }

    fn bounty_first(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            (self.p[i].ev_dealt, self.p[i].ev_taken, self.p[i].credit, self.p[i].landed) = (0, 0, 0, 0);
            self.bounty_observe(i, 0, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
        }
    }

    /// env_reset: both characters new (nothing of a crater on them), their fixtures' two ticks, the episode begun.
    pub fn bounty_reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.ground = Some(ground());
        self.bounty = Some(Box::new(Crater::new()));
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        self.bounty_setup(0);
        self.bounty_setup(1);
        self.world_tick();
        self.world_tick();
        self.begin();
        self.bounty_start();
        self.bounty_first(0, rows, masks, outs);
    }

    /// env_step's null acts: the pair starts over where it stands (what the engine keeps on a character stays: its
    /// crater, its penalties), its next episode drawn; the step's tick lands both in the crater.
    pub fn bounty_restart(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.bounty_setup(0);
        self.bounty_setup(1);
        self.begin();
        self.bounty_start();
        self.world_tick();
        self.bounty_first(1, rows, masks, outs);
    }

    /// env_step's acts: both sides' acts, a tick, the step ends (a wield's attack again), and what it paid.
    pub fn bounty_step(&mut self, acts: [&[i32]; 2], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            self.bounty_act(i, acts[i]);
        }
        self.world_tick();
        self.step_end(0);
        self.step_end(1);
        for i in 0..2 {
            outs[i] = self.bounty_settle(i, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
        }
    }

    /// Bounty.settle for side i: the targets once both stand in the crater, a fall priced as it is seen, the end
    /// once the death is over or the leaver is out (the killer's pick-up then), its next row.
    fn bounty_settle(&mut self, i: usize, row: &mut [f32], mask: &mut [i8]) -> Out {
        let tick = self.tick;
        {
            let p = &mut self.p[i];
            p.steps += 1;
            p.ticks += 1;
        }
        self.watch(i);
        if !self.bh().linked && self.in_crater(0) && self.in_crater(1) {
            let g = cm(self);
            (g.s[0].target, g.s[1].hunter, g.s[1].target, g.s[0].hunter, g.linked) = (g.hunts[0], g.hunts[0], g.hunts[1], g.hunts[1], true);
        }
        for q in 0..2 {
            if self.bh().victim < 0 && self.bh_dying(q) && self.in_crater(q) {
                let count = if self.bh().s[q].skulled { 0 } else { 3 } + self.p[q].praying(P_PROTECT_ITEMS) as usize;
                let lost = containers(&self.p[q], count, self.cfg.league).1;
                let kit = self.carried(q);
                let g = cm(self);
                (g.victim, g.lost, g.kit) = (q as i8, lost, kit);
            }
        }
        let (v, x) = (self.bh().victim, self.bh().exited);
        let over = (v >= 0 && !dead(self, v as usize) && !self.in_crater(v as usize)) || (x >= 0 && !self.in_crater(x as usize));
        let mut out = Out::default();
        let (lost, kit) = (self.bh().lost, self.bh().kit);
        if over && v >= 0 {
            // the engine's pay: +-(1 + the gp lost / PRICE); the run's: +-(1 + the share of the victim's carried value lost),
            // so a death moves 1 to 2 whatever the kit
            let gp = if self.cfg.bounty_run_pay { lost as f64 / kit.max(1) as f64 } else { lost as f64 / PRICE };
            out.reward = if v as usize == i { -1.0 - gp } else { 1.0 + gp };
            if v as usize != i && self.in_crater(i) {
                // the killer picks up its loot (BountyHunterActivity's take: a rogue's pick-up penalty becomes its leave penalty)
                let s = &mut cm(self).s[i];
                if s.pickup > tick {
                    s.pickup = 0;
                    s.exit = tick + PENALTY;
                    if self.p[i].praying(P_PROTECT_ITEMS) {
                        self.p[i].toggle(P_PROTECT_ITEMS);
                    }
                }
            }
        }
        if over && v < 0 && x as usize == i && self.cfg.bounty_run_pay {
            out.reward = -1.0; // the run's: a round left with no kill is lost (the side left keeps 0)
        }
        let p = &mut self.p[i];
        out.terminated = over;
        out.truncated = !over && p.ticks >= BUDGET;
        p.done = out.terminated || out.truncated;
        out.info[0] = p.dealt as f32;
        out.info[19] = p.landed as f32; // the hitpoints its own hits took (Player.credit)
        out.info[1] = p.taken as f32;
        out.info[2] = b(over && v >= 0 && v as usize != i) as f32;
        out.info[3] = b(over && v as i32 == i as i32) as f32;
        out.info[4] = b(over && x as i32 == i as i32) as f32;
        out.info[5] = if over && v as i32 == i as i32 { lost as f32 } else { 0.0 };
        out.info[13] = if over && v >= 0 && v as usize != i { lost as f32 } else { 0.0 };
        out.info[14] = b(over && x >= 0 && x as usize != i) as f32;
        out.info[11] = p.steps as f32;
        self.bounty_observe(i, 1, row, mask);
        out
    }
}

/// Protect Item's level (25).
fn data_prayer_level() -> i32 {
    crate::data::data().prayers[P_PROTECT_ITEMS as usize].level
}

/// N pairs stepped together, agent 2k and 2k+1 pair k's sides: the duel's Kernel over the bounty space's rows.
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

    /// env_reset: every pair's first rows; restore counters as a world's logins leave them (the duel's Kernel::reset_to).
    pub fn reset_to<S: Fn(usize, &[Out; 2]) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: S) {
        let n = 2 * self.fights.len() as i32;
        self.each(rows, masks, |fight, row, mask, out, k| {
            fight.bounty_reset(row, mask, out);
            for (i, p) in fight.p.iter_mut().enumerate() {
                let c = 2 * (n - 2 * k as i32 - i as i32);
                (p.restore, p.spec_restore) = (c % 101, c % 51);
            }
        }, sink);
    }

    /// env_step with ticks 1: `acts` holds nine heads an agent; a pair whose first head is negative starts over.
    pub fn step_to<S: Fn(usize, &[Out; 2]) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: S) {
        self.each(rows, masks, |fight, row, mask, out, k| {
            let a = &acts[k * 18..k * 18 + 18];
            if a[0] < 0 {
                fight.bounty_restart(row, mask, out);
            } else {
                fight.bounty_step([&a[..9], &a[9..]], row, mask, out);
            }
        }, sink);
    }
}
