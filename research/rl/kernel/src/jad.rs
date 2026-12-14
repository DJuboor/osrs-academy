//! TzTok-Jad (platform.rl.Caves' `jad` task, pvm_survival's space) as a batch of fights: the Fight Cave's wave 63 in a
//! cave of the player's own, in the 2009 ranged kit (rune crossbow, diamond bolts (e), black d'hide, a ranging potion,
//! nine Saradomin brews, eighteen super restores; 99s). Jad (TzhaarFightCaveNPC) lands 16 ticks after the fixture at
//! the spawn cycle's next place, walks at the player by the dumb pathfinder and swings every 8 ticks: ranged or magic
//! drawn, melee 40% of the time when he could melee, the hit landing JAD_HIT_DELAY (4) ticks after the swing with the
//! overhead read as it lands. Four Yt-HurKot come at his half health from random spawn places, walk to him and heal him 5
//! a swing until the player hits one, which turns it on the player for good. One fight a record, stepped a tick a call.
//!
//! The ground is the cave's own (jad_data.txt's `cave` lines, from the copy's corner); coordinates here are the copy's.

use crate::data::{data, Item, ATT, DEF, HP, MAG, PRAY, RNG, STR};
use crate::duel::{Pool, Slot, P_EAGLE_EYE, P_MAGIC, P_MELEE, P_MISSILES, VIAL};
use crate::formulas::{chance, Rolls};
use crate::rng::{mix, JavaRandom};
use crate::path::{border, cheb, clipped, dumb, euclid, smart, standing_in, step_open, terrain, tile_to, Combat, Ground, Walker, COMPASS, E, N, NE, NW, S, SE, SW, TERRAIN, W};
use std::sync::Mutex;

pub const JAD: i32 = 2745;
pub const HEALER: i32 = 2746;
/// DeathTask: the ticks a monster's death sequence keeps it in the cave's list (its death animation's length)
fn death_ticks(id: i32) -> i32 {
    if id == HEALER { 5 } else { 2 }
}
pub const SLOTS: usize = 8;
/// the heads: attack 17, prayer 5, boost 3, consume 5, move 9, tile 9 (R30: a step to the tile next to the player that
/// way, path::COMPASS; shut unless Cfg.tiles)
pub const HEADS: [usize; 6] = [17, 5, 3, 5, 9, 9];
pub const MASKS: usize = 48;
/// the masks before R30 (a golden file recorded without `tiles` holds these)
pub const OLD_MASKS: usize = 39;
/// self 19, npcs 8 x 17, telegraph 6, healers 2, corp 9, splash 25, fight 5, events 6, terrain 45 (R30, last: a golden
/// file recorded without `tiles` hashes the row without it); privileged 2
pub const OBS: usize = 208 + TERRAIN;
/// fight's wave_ticks (caves-fast-4, its last column): the ticks since the wave began / WAVE_CLOCK, capped at 1. A golden
/// file recorded before it (no `clock` in its header) hashes the row without this column.
pub const WAVE_TICKS: usize = 201;
pub const WAVE_CLOCK: i32 = 500;

/// The tile head's masks (R30, Terrain.masks): none open, each step open when `on` and the step is.
pub(crate) fn tile_masks(on: bool, at: (i32, i32), m: &mut [i8]) {
    m[0] = 1;
    for (k, &d) in COMPASS.iter().enumerate() {
        m[1 + k] = (on && step_open(ground(), at, d)) as i8;
    }
}

/// The terrain view's foe (Caves.arrays): the monster the player attacks (`victim`'s key) among `slots` (key, south-west
/// tile, size: the alive ones in slot order), else the nearest of them (Chebyshev; the first among equals).
pub(crate) fn foe(slots: impl Iterator<Item = (i32, (i32, i32), i32)> + Clone, victim: i32, at: (i32, i32)) -> Option<((i32, i32), i32)> {
    slots.clone().find(|s| victim > 0 && s.0 == victim).or_else(|| slots.min_by_key(|s| cheb(s.1, at))).map(|s| (s.1, s.2))
}

/// The terrain entry (path::terrain on the cave's ground against `foe`, the crossbow kit's 7 tiles).
pub(crate) fn terrain_view(at: (i32, i32), foe: Option<((i32, i32), i32)>) -> [f32; TERRAIN] {
    let mut t = [0f32; TERRAIN];
    terrain(ground(), at, foe, 7, &mut t);
    t
}
pub const ROW: usize = OBS + 2;
/// info: dealt, taken, success, died, reset, steps, kills, swings, met, wave, ticks, goal left, return
pub const INFO: usize = 13;
pub const BUDGET: i32 = 1500;
pub(crate) const JAD_HIT_DELAY: i32 = 4;
pub(crate) const HEAL: i32 = 5;
pub const SPAWNS: [(i32, i32); 5] = [(8, 44), (28, 28), (5, 9), (46, 21), (30, 10)];
pub(crate) const CYCLE: [usize; 15] = [3, 2, 1, 0, 2, 3, 4, 0, 1, 3, 2, 4, 0, 1, 4];
pub(crate) const BREWS: [i32; 4] = [6685, 6687, 6689, 6691];
pub(crate) const RESTORES: [i32; 8] = [3024, 3026, 3028, 3030, 2434, 139, 141, 143];
pub(crate) const BOOSTS: [i32; 12] = [2444, 169, 171, 173, 2440, 157, 159, 161, 2436, 145, 147, 149];
pub(crate) const OVERHEADS: [u8; 3] = [P_MELEE, P_MISSILES, P_MAGIC];
pub(crate) const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];
pub(crate) const KILL: f64 = 1.0;
pub(crate) const DEATH: f64 = -1.0;
pub(crate) const DAMAGE: f64 = 0.25;
pub(crate) const SUPPLY: f64 = -0.005;
pub(crate) const TIME: f64 = -0.0002;
const WORN: [i32; 14] = [4753, 10499, 6585, 9185, 2503, 11283, 0, 4759, 0, 7462, 2577, 0, 6733, 9243];
const PACK: [(i32, usize); 3] = [(2444, 1), (6685, 9), (3024, 18)];

fn it(id: i32) -> &'static Item {
    data().item(id)
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
/// The cave's clip and projectile flags from its corner, -16..80 each way (jad_data.txt).
pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| Ground::read(include_str!("../tests/golden/jad_data.txt"), "cave", -16, 80, -16, 80))
}

/// A cave monster (TzhaarFightCaveNPC).
#[derive(Clone, Copy, Debug)]
pub struct Mob {
    /// who it is for the whole fight (a victim names it by this): 1 Jad, then each healer in the order it came
    pub key: i32,
    pub id: i32,
    pub size: i32,
    pub hp: i32,
    pub max: i32,
    pub w: Walker,
    pub c: Combat,
    /// a healer hit by the player (it fights the player then)
    pub distracted: bool,
    /// Jad's healers are out (until he is back above half)
    pub minions: bool,
    /// Jad's last swing {tick out, style, tick it lands} and the last to land {tick, met}
    pub swing: [i32; 3],
    pub met: [i32; 2],
    /// the tick it died at (its death sequence runs on in the cave's list)
    pub died: i32,
    /// its SkillRestore clock: a hitpoint back every 101 ticks from the tick after its making
    pub restore: i32,
}

/// The player in the ranged kit, as the engine holds what this fight reaches of it.
#[derive(Clone, Copy, Debug)]
pub struct Player {
    pub fixed: [i32; 7],
    pub dynamic: [i32; 7],
    pub hp: i32,
    pub prayer_points: f64,
    pub equip: [Slot; 14],
    pub inv: [Slot; 28],
    pub bonus: [i32; 15],
    pub prayers: [u8; 8],
    pub nprayers: usize,
    pub prayer_ticks: i32,
    pub next_eat: i32,
    pub next_consume: i32,
    pub next_drink: i32,
    pub w: Walker,
    pub c: Combat,
    /// what its pulse manager runs: 0 nothing, 1 its combat pulse, 2 a walk
    pub current: u8,
    pub walk_on: bool,
    pub walk_gen: u32,
    pub walk_to: (i32, i32),
    pub walk_interact: Option<(i32, i32)>,
    pub walk_truncated: bool,
    pub stall_at: Option<(i32, i32)>,
    pub stall: i32,
    pub restore: i32,
    pub lock_until: i32,
    pub dead: bool,
}

#[derive(Clone, Copy, Debug)]
pub enum Pulse {
    /// the combat pulse of the player (0) or a monster (its key)
    Combat(i32),
    Walk(u32),
    Item(u8, i32),
    Hit(u8),
    /// the cave's wave pulse: TzTok-Jad comes when it runs out
    Wave(i32),
    /// a healer the player hit turns on the player a tick later (its key)
    Turn(i32),
}

#[derive(Clone, Copy, Debug)]
pub enum Packet {
    Item(u8, i32),
    Walk(i32, i32),
}

/// A hit in flight: by whom, at whom (0 the player, a monster's key), what it lands, a heal's or a swing's.
#[derive(Clone, Copy, Debug, Default)]
pub struct Hit {
    pub live: bool,
    pub by: i32,
    pub at: i32,
    pub delay: i32,
    pub passed: i32,
    pub impact: bool,
    pub est: i32,
    /// 0 melee, 1 ranged, 2 magic, 3 a heal
    pub style: i32,
}

#[derive(Clone, Copy, Debug)]
pub struct Cfg {
    /// env_reset's attack_speed (the world's player_attack_speed otherwise)
    pub attack_speed: f64,
    /// a drill's start: the player's hitpoints and prayer as a share of its own (0: full), Jad and his healers' hits
    /// scaled (1: as rolled), Jad's hitpoints as a share (0: full; at a half or less his healers come at the first hit)
    pub hp: f64,
    pub prayer: f64,
    pub hit_scale: f64,
    pub jad_hp: f64,
    /// the world's bolt_effects dial: an enchanted bolt's effect against a monster as if rolled this many times
    pub bolt_effects: f64,
    /// env_reset's tiles (R30): the tile head open (a one-tile step); off, it stays shut, so an old net plays as it did
    pub tiles: bool,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { attack_speed: 1.0, hp: 0.0, prayer: 0.0, hit_scale: 1.0, jad_hp: 0.0, bolt_effects: 1.0, tiles: false }
    }
}

/// One cave's fight.
#[derive(Clone, Debug)]
pub struct Fight {
    pub p: Player,
    /// the cave's monsters in its list's order (activeNPCs)
    pub mobs: [Mob; 9],
    pub nmobs: usize,
    pub keys: i32,
    pub tick: i32,
    pub r: JavaRandom,
    pub m: JavaRandom,
    pub q: crate::duel::Line<Pulse, 48>,
    pub packets: crate::duel::Line<Packet, 8>,
    pub hits: [Hit; 16],
    pub cfg: Cfg,
    pub rotation: i32,
    /// a rotation the next episode takes (a golden replay's), -1 to draw one
    pub next_rotation: i32,
    // the episode
    pub steps: i32,
    pub ticks: i32,
    pub done: bool,
    pub returned: f64,
    pub slots: [i32; SLOTS],
    pub nslots: usize,
    pub goal_hp: i32,
    pub goal_max: i32,
    pub goal: bool,
    pub food: i32,
    pub doses: i32,
    pub swings: i32,
    pub met: i32,
    pub met_at: i32,
    pub dealt_total: i32,
    pub kills: i32,
    pub taken: i32,
    pub step_kills: i32,
    pub died_at: i32,
    /// the step's events (Caves' events entry)
    pub ev: [f64; 6],
    /// the player's hitpoints as the agent's watch last saw them
    pub last_hp: i32,
    /// kills of the last episode's monsters whose death sequences end in this one (the kill is the agent's then)
    pub pending: i32,
    pub pending_at: i32,
    /// the fight's record for a world to draw (crate::tape), none unless asked for
    pub tape: Option<Box<crate::tape::Tape>>,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Out {
    pub reward: f64,
    pub terminated: bool,
    pub truncated: bool,
    pub info: [f32; INFO],
}

pub(crate) fn dose_count(inv: &[Slot; 28], ids: &[i32]) -> i32 {
    inv.iter().filter(|s| s.n > 0).map(|s| ids.iter().position(|&x| x == s.id).map_or(0, |k| 4 - (k as i32) % 4)).sum()
}

impl Player {
    pub(crate) fn new() -> Player {
        let mut p = Player { fixed: [99; 7], dynamic: [99; 7], hp: 99, prayer_points: 99.0, equip: [Slot::default(); 14], inv: [Slot::default(); 28], bonus: [0; 15], prayers: [0; 8], nprayers: 0,
            prayer_ticks: 0, next_eat: 0, next_consume: 0, next_drink: 0, w: Walker::new(32, 32), c: Combat::default(), current: 0, walk_on: false, walk_gen: 0, walk_to: (0, 0), walk_interact: None,
            walk_truncated: false, stall_at: None, stall: 0, restore: 0, lock_until: 0, dead: false };
        for (k, &id) in WORN.iter().enumerate() {
            if id > 0 {
                p.equip[k] = Slot { id, n: if k == 13 { 1000 } else { 1 } };
            }
        }
        let mut s = 0;
        for &(id, n) in &PACK {
            for _ in 0..n {
                p.inv[s] = Slot { id, n: 1 };
                s += 1;
            }
        }
        p.recache();
        p
    }
    pub(crate) fn recache(&mut self) {
        self.bonus = [0; 15];
        for s in self.equip.iter().filter(|s| s.n > 0) {
            for k in 0..15 {
                self.bonus[k] += it(s.id).bonus[k];
            }
            // the dragonfire shield worn has its charged defences (its definition's less 50 in all but magic)
            if s.id == 11283 {
                for k in [5, 6, 7, 9, 10] {
                    self.bonus[k] += 50;
                }
            }
        }
    }
    pub fn rolls(&self) -> Rolls<'_> {
        Rolls { dynamic: self.dynamic, fixed: self.fixed, bonus: self.bonus, style: crate::formulas::RANGE_ACCURATE, bonus_type: 4, prayers: &self.prayers[..self.nprayers], dharok: 0, void_range: false, curse: [0.0; 7] }
    }
    pub(crate) fn praying(&self, pr: u8) -> bool {
        self.prayers[..self.nprayers].contains(&pr)
    }
    /// Prayer.toggle (the duel's).
    pub(crate) fn toggle(&mut self, pr: u8) {
        let d = &data().prayers[pr as usize];
        if !(self.prayer_points > 0.0) || self.fixed[PRAY] < d.level || self.fixed[DEF] < d.def_req {
            return;
        }
        if let Some(k) = self.prayers[..self.nprayers].iter().position(|&q| q == pr) {
            self.prayers.copy_within(k + 1..self.nprayers, k);
            self.nprayers -= 1;
            return;
        }
        let melee = |s: usize| s == STR || s == ATT;
        let other = |s: usize| s == MAG || s == RNG;
        let mut keep = [0u8; 8];
        let mut n = 0;
        for &q in &self.prayers[..self.nprayers] {
            let e = &data().prayers[q as usize];
            let clash = e.restriction == d.restriction || (e.second >= 0 && e.second == d.second)
                || e.bonuses.iter().any(|&(bb, _)| d.bonuses.iter().any(|&(dd, _)| dd == bb || (melee(bb) && other(dd)) || (other(bb) && melee(dd))));
            if !clash {
                keep[n] = q;
                n += 1;
            }
        }
        keep[n] = pr;
        self.prayers = keep;
        self.nprayers = n + 1;
    }
    pub(crate) fn first_of(&self, ids: &[i32]) -> Option<(usize, i32)> {
        ids.iter().find_map(|&id| self.inv.iter().position(|s| s.n > 0 && s.id == id).map(|k| (k, id)))
    }
    pub(crate) fn can_drink(&self, tick: i32) -> bool {
        self.next_consume < tick && self.next_drink < tick
    }
    pub(crate) fn stop_combat(&mut self) {
        self.c.running = false;
        self.c.victim = -1;
    }
    pub(crate) fn clear_pulse(&mut self) {
        match self.current {
            1 if self.c.running => self.stop_combat(),
            2 => self.walk_on = false,
            _ => {}
        }
        self.current = 0;
    }
    pub(crate) fn attacking(&self) -> bool {
        self.c.victim >= 0 && self.c.running
    }
    pub(crate) fn locked(&self, tick: i32) -> bool {
        self.lock_until > tick
    }
}

impl Fight {
    pub fn new(rolls: i64, index: i64, cfg: Cfg) -> Fight {
        let seed = rolls.wrapping_mul(1_000_003).wrapping_add(index * 16);
        let mob = Mob { key: 0, id: 0, size: 1, hp: 0, max: 1, w: Walker::new(0, 0), c: Combat::default(), distracted: false, minions: false, swing: [-1; 3], met: [-1; 2], died: -1, restore: 0 };
        Fight { p: Player::new(), mobs: [mob; 9], nmobs: 0, keys: 0, tick: 1000, r: JavaRandom::new(mix(seed)), m: JavaRandom::new(mix(seed + 1)), q: crate::duel::Line::new(Pulse::Hit(0)),
            packets: crate::duel::Line::new(Packet::Walk(0, 0)), hits: [Hit::default(); 16], cfg, rotation: 0, next_rotation: -1, steps: 0, ticks: 0, done: false, returned: 0.0, slots: [0; SLOTS], nslots: 0,
            goal_hp: 0, goal_max: 1, goal: false, food: 0, doses: 0, swings: 0, met: 0, met_at: -1, dealt_total: 0, kills: 0, taken: 0, step_kills: 0, died_at: -1, ev: [0.0; 6], last_hp: -1, pending: 0, pending_at: 0, tape: None }
    }

    fn mob(&self, key: i32) -> Option<usize> {
        self.mobs[..self.nmobs].iter().position(|m| m.key == key)
    }
    fn alive(&self, k: usize) -> bool {
        self.mobs[k].hp > 0
    }
    fn jad(&self) -> Option<usize> {
        self.mobs[..self.nmobs].iter().position(|m| m.id == JAD)
    }
    /// An entity's tile and size: 0 the player, else a monster's key.
    fn place(&self, key: i32) -> ((i32, i32), i32) {
        if key == 0 { (self.p.w.at(), 1) } else { self.mob(key).map_or(((0, 0), 1), |k| (self.mobs[k].w.at(), self.mobs[k].size)) }
    }
    fn moving(&self, key: i32) -> bool {
        if key == 0 { self.p.w.moving } else { self.mob(key).map_or(false, |k| self.mobs[k].w.moving) }
    }
    fn has_path(&self, key: i32) -> bool {
        if key == 0 { self.p.w.has_path() } else { self.mob(key).map_or(false, |k| self.mobs[k].w.has_path()) }
    }

    // ---- an episode ----

    /// The fixture and its first observation `after` ticks on (env_reset: 2; a restart: 1).
    fn begin(&mut self, after: i32) {
        let tick = self.tick;
        let mut p = Player::new();
        p.restore = self.p.restore;
        p.hp = (99.0 * (1.0 - self.cfg.hp)).round().max(1.0) as i32;
        p.prayer_points = (99.0 * (1.0 - self.cfg.prayer)).round();
        p.lock_until = tick + 3 - after;
        self.p = p;
        for m in &self.mobs[..self.nmobs] {
            if m.died >= 0 {
                self.pending += 1;
                self.pending_at = self.pending_at.max(m.died + death_ticks(m.id));
            }
        }
        self.nmobs = 0;
        self.q = crate::duel::Line::new(Pulse::Hit(0));
        self.packets = crate::duel::Line::new(Packet::Walk(0, 0));
        self.hits = [Hit::default(); 16];
        self.rotation = if self.next_rotation >= 0 { self.next_rotation } else { -1 };
        self.next_rotation = -1;
        self.q.push(Pulse::Wave(16 - after));
        (self.steps, self.ticks, self.done, self.returned) = (0, 0, false, 0.0);
        (self.goal, self.goal_hp, self.goal_max) = (false, 0, 1);
        (self.swings, self.met, self.met_at, self.dealt_total, self.kills, self.taken, self.step_kills, self.died_at) = (0, 0, -1, 0, 0, 0, 0, -1);
        self.food = 0;
        self.ev = [0.0; 6];
        self.last_hp = self.p.hp;
        self.doses = dose_count(&self.p.inv, &BREWS) + dose_count(&self.p.inv, &RESTORES) + dose_count(&self.p.inv, &BOOSTS);
        self.look();
    }

    fn spawn(&mut self, id: i32, spot: usize) -> usize {
        let d = data().npc(id);
        self.keys += 1;
        let (x, y) = SPAWNS[spot];
        let hp = if id == JAD && self.cfg.jad_hp > 0.0 { ((d.hp as f64) * (1.0 - self.cfg.jad_hp)).round().max(1.0) as i32 } else { d.hp };
        let k = self.nmobs;
        self.mobs[k] = Mob { key: self.keys, id, size: d.size, hp, max: d.hp, w: Walker::new(x, y), c: Combat::default(), distracted: false, minions: false, swing: [-1; 3], met: [-1; 2], died: -1, restore: -1 };
        self.nmobs += 1;
        k
    }

    /// CombatPulse.attack by a monster (its key) at `victim`.
    fn mob_attack(&mut self, k: usize, victim: i32) {
        let m = &mut self.mobs[k];
        if victim == m.c.victim && m.c.running {
            return;
        }
        if victim > 0 {
            if let Some(v) = self.mob(victim) {
                self.mobs[v].w.reset();
            }
        }
        let m = &mut self.mobs[k];
        m.c.victim = victim;
        m.c.prev = None;
        m.c.timeout = 0;
        if !m.c.running {
            m.c.running = true;
            m.w.reset();
            let key = m.key;
            self.q.push(Pulse::Combat(key));
        }
    }

    /// The player clicks a monster (its key).
    fn attack(&mut self, key: i32) {
        let tick = self.tick;
        if self.p.locked(tick) {
            return;
        }
        if self.p.c.victim == key && self.p.attacking() {
            return;
        }
        if let Some(v) = self.mob(key) {
            self.mobs[v].w.reset();
        }
        let p = &mut self.p;
        p.c.victim = key;
        p.c.prev = None;
        p.c.timeout = 0;
        if !p.attacking() || !p.c.running {
            if p.current == 2 {
                p.walk_on = false;
            }
            p.current = 1;
            p.c.running = true;
            p.w.reset();
            self.q.push(Pulse::Combat(0));
        }
    }

    // ---- swinging ----

    /// The player's ranged canSwing at its victim: 0 no, 1 from where it stands, 2 while its victim moves.
    fn player_can_swing(&mut self) -> u8 {
        let v = self.p.c.victim;
        let ((vx, vy), vs) = self.place(v);
        let me = self.p.w.at();
        if !clipped(ground(), me, 1, (vx, vy), vs, false) {
            return 0;
        }
        let reach = (vs >> 1) + 7;
        let centre = (vx + (vs >> 1), vy + (vs >> 1));
        let mut kind = 1;
        let mut good = euclid(centre, me) <= reach as f64;
        if self.moving(v) && !good {
            good = euclid(centre, me) <= (reach + 1) as f64;
            kind = 2;
        }
        // isAttackable: not on its tile, not inside it
        let inside = me.0 >= vx && me.0 < vx + vs && me.1 >= vy && me.1 < vy + vs;
        if good && !inside {
            if kind == 1 {
                self.p.w.reset();
            }
            return kind;
        }
        0
    }

    /// MeleeSwingHandler.canMelee at distance 1.
    pub(crate) fn can_melee(a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
        (0..sa).any(|i| {
            standing_in(a.0 - 1, a.1 + i, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + sa, a.1 + i, 1, 1, v.0, v.1, sv, sv)
                || standing_in(a.0 + i, a.1 - 1, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + i, a.1 + sa, 1, 1, v.0, v.1, sv, sv)
        })
    }

    /// CombatSwingHandler.canStepTowards.
    pub(crate) fn step_towards(a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
        let closest = |at: (i32, i32), s: i32, to: (i32, i32)| {
            let mut best = at;
            if s > 1 {
                let mut low = 9999.0;
                for x in at.0..at.0 + s {
                    for y in at.1..at.1 + s {
                        let d = euclid((x, y), to);
                        if d < low {
                            low = d;
                            best = (x, y);
                        }
                    }
                }
            }
            best
        };
        let ct = closest(v, sv, a);
        let ce = closest(a, sa, ct);
        let dir = ((ct.0 - ce.0).signum(), (ct.1 - ce.1).signum());
        if dir == (0, 0) {
            return true;
        }
        let mut next = ce;
        let skip = euclid(next, ct) as i32 + 1;
        for _ in 0..skip {
            if euclid(next, ct) <= 3.0 {
                break;
            }
            next = (next.0 + dir.0, next.1 + dir.1);
        }
        if euclid(next, ct) > 3.0 {
            return true;
        }
        let g = ground();
        let mut ok = true;
        for _ in 0..euclid(next, ct) as i32 {
            next = (next.0 + dir.0, next.1 + dir.1);
            let f = |x: i32, y: i32| g.clip(x, y);
            ok = match dir {
                (0, 1) => f(next.0, next.1) & N == 0,
                (1, 0) => f(next.0, next.1) & E == 0,
                (0, -1) => f(next.0, next.1) & S == 0,
                (-1, 0) => f(next.0, next.1) & W == 0,
                (sx, sy) => f(next.0 - sx, next.1) & (if sx > 0 { E } else { W }) == 0 && f(next.0, next.1 - sy) & (if sy > 0 { N } else { S }) == 0
                    && f(next.0, next.1) & match (sx, sy) { (1, 1) => NE, (-1, 1) => NW, (1, -1) => SE, _ => SW } == 0,
            };
            if !ok {
                break;
            }
        }
        ok
    }

    /// A monster's canSwing at its victim (TzhaarFightCaveNPC.CombatAction: Jad's by range, a healer's melee).
    fn mob_can_swing(&mut self, k: usize) -> u8 {
        let m = self.mobs[k];
        let (v, vs) = self.place(m.c.victim);
        let me = m.w.at();
        if m.id == JAD {
            if !clipped(ground(), me, m.size, v, vs, false) {
                return 0;
            }
            let reach = (m.size >> 1) + (vs >> 1) + 15;
            let centre = (me.0 + (m.size >> 1), me.1 + (m.size >> 1));
            let vc = (v.0 + (vs >> 1), v.1 + (vs >> 1));
            // isAttackable: not where its victim stands (its own corner inside the victim's tiles)
            let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
            if euclid(vc, centre) <= reach as f64 && !inside {
                self.mobs[k].w.reset();
                return 1;
            }
            return 0;
        }
        self.melee_can_swing(k)
    }

    /// MeleeSwingHandler.canSwing for a monster.
    fn melee_can_swing(&mut self, k: usize) -> u8 {
        let m = self.mobs[k];
        let (v, vs) = self.place(m.c.victim);
        let me = m.w.at();
        let mut kind = 1;
        let mut good = Self::can_melee(me, m.size, v, vs);
        let victim_fights_me = if m.c.victim == 0 { self.p.c.victim == m.key && self.p.c.running } else { self.mob(m.c.victim).map_or(false, |j| self.mobs[j].c.victim == m.key) };
        if !good && !victim_fights_me && self.moving(m.c.victim) && m.size == 1 {
            kind = 2;
            // distance 2: the four tiles two away, or one diagonal
            good = euclid(me, v) <= 2.0 || Self::can_melee(me, m.size, v, vs);
        }
        if !clipped(ground(), me, m.size, v, vs, true) {
            return 0;
        }
        // isAttackable: canStepTowards, then not on its tile or inside it
        if !Self::step_towards(me, m.size, v, vs) {
            return 0;
        }
        let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
        if me == v || inside {
            return 0;
        }
        if m.w.moving && euclid(me, v) <= 2.0 && good {
            return kind;
        } else if good {
            if !Self::step_towards(me, m.size, v, vs) {
                return 0;
            }
            if kind == 1 {
                self.mobs[k].w.reset();
            }
            return kind;
        }
        0
    }

    /// The player's swing: a diamond bolt's pierce (BoltEffect.canFire: OSRS's 10% against a monster, as if rolled the
    /// bolt_effects dial's times) or the hit chance, the hit, the bolt spent; the hit on its way.
    fn player_swing(&mut self) -> bool {
        let tick = self.tick;
        let v = self.p.c.victim;
        let Some(vk) = self.mob(v) else { return false };
        let quiver = self.p.equip[13];
        if quiver.n < 1 {
            self.p.stop_combat();
            return false;
        }
        let npc = data().npc(self.mobs[vk].id);
        let mut est = 0;
        let pierce = quiver.id == 9243 && self.r.next_double() < 1.0 - (1.0 - 10.0 / 100.0f64).powf(self.cfg.bolt_effects);
        let r = self.p.rolls();
        if pierce || self.m.next_double() < chance(r.ranged_accuracy(), npc.defence(1, 4), 1.0) {
            let max = if pierce { (r.ranged_max(1.0, true) as f64 * 1.15) as i32 } else { r.ranged_max(1.0, false) };
            est = self.r.random(max + 1);
        }
        est = est.min(self.mobs[vk].hp);
        // useAmmo: Ava's device keeps four in five, a third of the rest drop
        let mut rate = 1.0;
        let cape = self.p.equip[1];
        let mut kept = false;
        if cape.n > 0 && matches!(cape.id, 10498 | 10499) {
            if self.r.random(100) < 80 {
                kept = true;
            } else {
                rate = 0.33;
            }
        }
        if !kept {
            let left = quiver.n - 1;
            self.p.equip[13] = if left > 0 { Slot { id: quiver.id, n: left } } else { Slot::default() };
            if left <= 0 {
                self.p.recache();
            }
            let at = self.mobs[vk].w.at();
            if ground().clip(at.0, at.1) & 0x200000 == 0 && it(9185).drop_ammo {
                let rate = (5.0 * (1.0 + self.p.dynamic[RNG] as f64 * 0.01) * rate) as i32;
                if rate >= 1 {
                    self.r.next_int(rate);
                }
            }
        }
        let delay = 1 + (euclid(self.p.w.at(), self.mobs[vk].w.at()) * 0.3).ceil() as i32;
        self.send(0, v, delay, est, 1);
        let _ = tick;
        true
    }

    fn send(&mut self, by: i32, at: i32, delay: i32, est: i32, style: i32) {
        if let Some(t) = self.tape.as_deref_mut().filter(|_| style < 3) {
            t.swing(by as usize, at, style, -1, false, if by == 0 { self.p.equip[3].id } else { -1 });
        }
        let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
        self.hits[slot] = Hit { live: true, by, at, delay: delay - 1, passed: 0, impact: false, est, style };
        self.q.push(Pulse::Hit(slot as u8));
    }

    /// A monster's swing (CombatAction.swing).
    fn mob_swing(&mut self, k: usize) -> bool {
        let tick = self.tick;
        let m = self.mobs[k];
        let npc = data().npc(m.id);
        let jad = m.id == JAD;
        let mut style = if jad { 1 + self.r.next_int(2) } else { 0 };
        let mut ticks = 1;
        if style != 0 {
            let reach = { let (v, vs) = self.place(m.c.victim); Self::can_melee(m.w.at(), m.size, v, vs) && clipped(ground(), m.w.at(), m.size, v, vs, true) };
            if reach && self.melee_can_swing_peek(k) && self.r.random(10) < 4 {
                style = 0;
            } else {
                ticks = JAD_HIT_DELAY;
            }
        }
        // a heal in place of the swing: an undistracted healer at Jad
        let jad_key = self.jad().map_or(-1, |j| self.mobs[j].key);
        if m.id == HEALER && !m.distracted && m.c.victim == jad_key {
            self.send(m.key, jad_key, 1, HEAL, 3);
            return true;
        }
        let max = npc.max_hit;
        let mut hit = 0;
        let def = if style == 2 { self.p.rolls().magic_defence() } else { self.p.rolls().defence(npc.bonus_type) };
        if self.m.next_double() < chance(npc.accuracy(style), def, 1.0) {
            hit = self.r.random(max + 1);
        }
        if self.cfg.hit_scale != 1.0 {
            hit = (hit as f64 * self.cfg.hit_scale) as i32;
        }
        if jad {
            self.mobs[k].swing = [tick, style, tick + ticks];
        }
        self.send(m.key, m.c.victim, ticks, hit, style);
        true
    }

    /// Whether melee's canSwing would pass (its walking-queue reset included, as the engine's call does).
    fn melee_can_swing_peek(&mut self, k: usize) -> bool {
        self.melee_can_swing(k) != 0
    }

    // ---- hits landing ----

    fn land(&mut self, h: Hit) {
        if h.at == 0 {
            if self.p.dead {
                return;
            }
            let mut est = h.est;
            if h.style < 3 {
                let met = self.p.praying(OVERHEADS[h.style as usize]);
                if met {
                    est = 0;
                }
                if let Some(j) = self.mob(h.by).filter(|&j| self.mobs[j].id == JAD) {
                    self.mobs[j].met = [self.tick, met as i32];
                }
            }
            let est = est.min(self.p.hp);
            self.p.hp -= est;
            if let Some(t) = self.tape.as_deref_mut() {
                t.hit(0, est.max(0), if est >= 0 { 1 } else { -1 });
            }
            if self.p.hp < 1 {
                self.player_died();
                return;
            }
            // auto retaliate: a player idle when hit fights back
            if !self.p.attacking() && self.p.c.next_attack < self.tick && self.p.w.qlen == 0 && !(self.p.current == 2 && self.p.walk_on) {
                self.attack(h.by);
            }
            return;
        }
        let Some(k) = self.mob(h.at) else { return };
        if self.mobs[k].hp <= 0 {
            return;
        }
        if h.style == 3 {
            let m = &mut self.mobs[k];
            m.hp = (m.hp + h.est).min(m.max);
            if m.id == JAD && m.hp >= m.max >> 1 {
                m.minions = false;
            }
            return;
        }
        let est = h.est.min(self.mobs[k].hp);
        self.mobs[k].hp -= est;
        if let Some(t) = self.tape.as_deref_mut() {
            t.hit(h.at as usize, est.max(0), if est >= 0 { 1 } else { -1 });
        }
        if self.mobs[k].hp <= 0 {
            self.mobs[k].died = self.tick;
            self.mobs[k].c.running = false;
            if self.p.c.victim == h.at {
                self.p.stop_combat();
            }
            return;
        }
        let m = self.mobs[k];
        if m.id == HEALER {
            self.mobs[k].distracted = true;
            self.mobs[k].c.running = false;
            self.q.push(Pulse::Turn(m.key));
            return;
        }
        if m.id == JAD && !m.minions && m.hp < m.max >> 1 {
            self.mobs[k].minions = true;
            let alive = self.mobs[..self.nmobs].iter().filter(|x| x.id == HEALER).count();
            for _ in alive..4 {
                let spot = self.r.random(5) as usize;
                let n = self.spawn(HEALER, spot);
                self.r.next_int(10); // one more of the world's draws in the healer's making (its bound unread: any short of 2^31 takes one)
                self.mob_attack(n, m.key);
            }
        }
        // a monster hit while idle fights back (Jad always fights the player)
    }

    /// Caves.intercept: no death sequence; the fight stops where it stands.
    fn player_died(&mut self) {
        let tick = self.tick;
        if !self.p.dead {
            self.died_at = tick;
        }
        self.p.dead = true;
        self.p.stop_combat();
        self.p.current = 0;
        self.p.walk_on = false;
        for k in 0..self.nmobs {
            if self.mobs[k].c.victim == 0 {
                self.mobs[k].c.running = false;
            }
        }
    }

    // ---- moving ----

    /// A monster's WalkingQueue.update in the cave's multiway zone (MultiwayCombatZone.move): a step onto a tile of another
    /// monster near it that it does not already stand in is refused, and its queue cleared.
    fn mob_walk(&mut self, k: usize) {
        let mut w = self.mobs[k].w;
        w.moving = false;
        let Some(mut p) = w.poll() else { self.mobs[k].w = w; return };
        if !p.dir {
            match w.poll() {
                Some(n) => p = n,
                None => { self.mobs[k].w = w; return }
            }
        }
        if !p.dir {
            self.mobs[k].w = w;
            return;
        }
        let (s1, at) = (self.mobs[k].size, (w.x, w.y));
        let dest = (w.x + p.dx, w.y + p.dy);
        for j in 0..self.nmobs {
            let n = &self.mobs[j];
            // RegionManager.getLocalNPCs(at, 7): a box seven tiles each way around it
            if j == k || cheb(n.w.at(), at) > 7 {
                continue;
            }
            let s2 = n.size;
            if !standing_in(at.0, at.1, s1, s1, n.w.x, n.w.y, s2, s2) && standing_in(dest.0, dest.1, s1, s1, n.w.x, n.w.y, s2, s2) {
                w.reset();
                self.mobs[k].w = w;
                return;
            }
        }
        (w.x, w.y) = dest;
        w.moving = true;
        self.mobs[k].w = w;
    }

    /// The player's combat pulse's MovementPulse.updatePath toward its victim.
    fn player_chase(&mut self) {
        let v = self.p.c.victim;
        let (at, vs) = self.place(v);
        let me = self.p.w.at();
        // checkAllowMovement: a victim on its way here to fight it is waited for
        if let Some(k) = self.mob(v) {
            let m = &self.mobs[k];
            if m.w.has_path() && m.c.running && m.c.victim == 0 && !(m.w.qlen == 1 && (m.w.queue[m.w.qhead].x as i32, m.w.queue[m.w.qhead].y as i32) == at) {
                return;
            }
        }
        let loc = if !self.moving(v) && standing_in(me.0, me.1, 1, 1, at.0, at.1, vs, vs) { border(ground(), me, 1, at, vs) } else { None };
        if loc.is_some() && self.p.c.prev == loc && self.p.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _, _) = if mag >= 25.0 {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * 25.0, (to.1 - me.1) as f64 / mag * 25.0);
            self.p.c.truncated = true;
            smart(ground(), me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            self.p.c.interact = None;
            self.p.c.truncated = false;
            smart(ground(), me, to, if loc.is_some() { 0 } else { vs })
        };
        if !points.is_empty() {
            self.p.w.reset();
            for &(x, y) in &points {
                self.p.w.add_path(x, y);
            }
            if self.p.c.interact.is_none() {
                self.p.c.interact = points.last().copied();
            }
        }
        self.p.c.prev = loc;
    }

    /// A monster's combat pulse's MovementPulse.updatePath toward its victim (the dumb pathfinder).
    fn mob_chase(&mut self, k: usize) {
        let m = self.mobs[k];
        let (at, vs) = self.place(m.c.victim);
        // checkAllowMovement
        let (vfights, vpath1) = if m.c.victim == 0 {
            (self.p.c.running && self.p.c.victim == m.key, self.p.w.qlen == 1 && (self.p.w.queue[self.p.w.qhead].x as i32, self.p.w.queue[self.p.w.qhead].y as i32) == at)
        } else {
            let j = self.mob(m.c.victim).unwrap();
            let x = &self.mobs[j];
            (x.c.running && x.c.victim == m.key, x.w.qlen == 1 && (x.w.queue[x.w.qhead].x as i32, x.w.queue[x.w.qhead].y as i32) == at)
        };
        if self.has_path(m.c.victim) && vfights && !vpath1 {
            return;
        }
        // standing in its target (it standing still): a step out of it
        let me = m.w.at();
        let loc = if !self.moving(m.c.victim) && standing_in(me.0, me.1, m.size, m.size, at.0, at.1, vs, vs) { border(ground(), me, m.size, at, vs) } else { None };
        if loc.is_some() && m.c.prev == loc && m.w.has_path() {
            return;
        }
        // truncateLoc: an NPC's path goes at most 14 tiles toward its target (a tile there, not the target)
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _) = if mag >= 14.0 {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * 14.0, (to.1 - me.1) as f64 / mag * 14.0);
            dumb(ground(), me, m.size, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            dumb(ground(), me, m.size, to, if loc.is_some() { 0 } else { vs })
        };
        if !points.is_empty() {
            let w = &mut self.mobs[k].w;
            w.reset();
            for &(x, y) in &points {
                w.add_path(x, y);
            }
            if self.mobs[k].c.interact.is_none() {
                self.mobs[k].c.interact = points.last().copied();
            }
        }
        self.mobs[k].c.prev = loc;
    }

    /// The walk click's MovementPulse.update; true when it ends.
    fn walk_pulse(&mut self) -> bool {
        let p = &mut self.p;
        let me = p.w.at();
        if p.walk_interact.is_none() || (p.w.qlen <= 1 && euclid(p.walk_interact.unwrap(), me) > 0.0) || (p.walk_truncated && euclid(p.walk_to, me) < 14.0) {
            let mag = euclid(me, p.walk_to);
            let (points, _, _) = if mag >= 25.0 {
                let (vx, vy) = ((p.walk_to.0 - me.0) as f64 / mag * 25.0, (p.walk_to.1 - me.1) as f64 / mag * 25.0);
                p.walk_truncated = true;
                smart(ground(), me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
            } else {
                p.walk_interact = None;
                p.walk_truncated = false;
                smart(ground(), me, p.walk_to, 0)
            };
            if !points.is_empty() {
                p.w.reset();
                for &(x, y) in &points {
                    p.w.add_path(x, y);
                }
                if p.walk_interact.is_none() {
                    p.walk_interact = points.last().copied();
                }
            }
        }
        if p.walk_interact == Some(me) {
            return true;
        }
        if p.stall_at == Some(me) && p.w.qlen == 0 {
            p.stall += 1;
            if p.stall >= 15 {
                return true;
            }
        } else {
            p.stall_at = Some(me);
            p.stall = 0;
        }
        false
    }

    // ---- the tick ----

    fn attack_delay(&self, speed: i32) -> i32 {
        if self.cfg.attack_speed <= 1.0 { speed } else { ((speed as f64 / self.cfg.attack_speed).floor() as i32).max(1) }
    }

    /// CombatPulse.pulse for the player; true when it ends.
    fn player_combat(&mut self) -> bool {
        let v = self.p.c.victim;
        let Some(vk) = self.mob(v) else { return true };
        if self.mobs[vk].hp <= 0 || self.p.dead {
            return true;
        }
        let kind = self.player_can_swing();
        if kind != 1 {
            if !self.p.locked(self.tick) {
                self.player_chase();
            }
            if kind != 2 {
                if self.p.w.moving {
                    return false;
                }
                self.p.c.timeout += 1;
                return self.p.c.timeout - 1 > 10;
            }
        }
        self.p.c.timeout = 0;
        if self.p.c.next_attack <= self.tick {
            if !self.player_swing() {
                return false;
            }
            self.p.c.next_attack = self.tick + self.attack_delay(it(9185).speed);
        }
        self.mobs[vk].hp < 1
    }

    /// CombatPulse.pulse for a monster; true when it ends.
    fn mob_combat(&mut self, k: usize) -> bool {
        let m = self.mobs[k];
        if m.hp <= 0 {
            return true;
        }
        let vdead = if m.c.victim == 0 { self.p.dead } else { self.mob(m.c.victim).map_or(true, |j| self.mobs[j].hp <= 0) };
        if vdead && m.c.victim != 0 {
            return true;
        }
        let kind = self.mob_can_swing(k);
        if kind != 1 {
            self.mob_chase(k);
            if kind != 2 {
                return false; // its timeout never runs out
            }
        }
        self.mobs[k].c.timeout = 0;
        if m.c.next_attack <= self.tick {
            if !self.mob_swing(k) {
                return false;
            }
            let speed = data().npc(m.id).speed;
            self.mobs[k].c.next_attack = self.tick + speed;
        }
        false
    }

    fn packets(&mut self) {
        let tick = self.tick;
        for k in 0..self.packets.len() {
            match self.packets.get(k) {
                Packet::Item(slot, id) => {
                    let p = &mut self.p;
                    if p.locked(tick) || p.inv[slot as usize].id != id || p.inv[slot as usize].n == 0 {
                        continue;
                    }
                    p.clear_pulse();
                    self.q.push(Pulse::Item(slot, id));
                }
                Packet::Walk(x, y) => {
                    let p = &mut self.p;
                    if p.locked(tick) {
                        continue;
                    }
                    p.w.reset();
                    p.clear_pulse();
                    p.walk_gen += 1;
                    p.walk_on = true;
                    p.walk_to = (x, y);
                    p.walk_interact = None;
                    p.walk_truncated = false;
                    p.stall_at = None;
                    p.stall = 0;
                    p.current = 2;
                    let g = p.walk_gen;
                    self.q.push(Pulse::Walk(g));
                }
            }
        }
        self.packets.shift(self.packets.len());
    }

    fn consume(&mut self, slot: usize, id: i32) {
        let tick = self.tick;
        let p = &mut self.p;
        if !(p.next_consume < tick && p.next_drink < tick) {
            return;
        }
        let fams: [&[i32]; 3] = [&BREWS, &RESTORES[..4], &BOOSTS[..4]];
        let Some((kind, dose)) = fams.iter().enumerate().find_map(|(k, ids)| ids.iter().position(|&x| x == id).map(|d| (k, d))) else { return };
        if p.inv[slot].id == id {
            p.inv[slot] = Slot { id: if dose < 3 { fams[kind][dose + 1] } else { VIAL }, n: 1 };
        }
        fn update(p: &mut Player, s: usize, amount: i32, maximum: i32) {
            if amount > 0 && p.dynamic[s] > maximum {
                return;
            }
            let l = p.dynamic[s] + amount;
            p.dynamic[s] = if l < 0 { 0 } else if (amount < 0 && l < maximum) || (amount > 0 && l > maximum) { maximum } else { l };
        }
        let boost = |p: &mut Player, s: usize, base: f64, bonus: f64| {
            let st = p.fixed[s];
            let delta = (base + bonus * st as f64) as i32;
            update(p, s, delta, if delta >= 0 { st + delta } else { 0 });
        };
        let max = p.fixed[HP];
        match kind {
            0 => {
                let amount = ((max as f64 * 0.15).floor() as i32).min(((1.0 + 0.15) * max as f64 - p.hp as f64) as i32);
                p.hp += 2 + amount;
                boost(p, ATT, 0.0, -0.10);
                boost(p, STR, 0.0, -0.10);
                boost(p, MAG, 0.0, -0.10);
                boost(p, RNG, 0.0, -0.10);
                boost(p, DEF, 2.0, 0.2);
            }
            1 => {
                for s in [ATT, DEF, STR, RNG, PRAY, MAG] {
                    let st = p.fixed[s];
                    let b = (8.0 + st as f64 * 0.25) as i32;
                    if p.dynamic[s] < st {
                        update(p, s, b, st);
                    }
                    if s == PRAY {
                        p.prayer_points = (p.prayer_points + b as f64).max(0.0).min(st as f64);
                    }
                }
            }
            _ => boost(p, RNG, 4.0, 0.1),
        }
        p.next_drink = tick + 1;
    }

    /// One tick of the world for this cave.
    pub fn world_tick(&mut self) {
        self.packets();
        let n = self.q.len();
        for k in 0..n {
            let keep = match self.q.get(k) {
                Pulse::Combat(0) => {
                    if !self.p.c.running {
                        false
                    } else if self.player_combat() {
                        if self.p.c.running {
                            self.p.stop_combat();
                        }
                        false
                    } else {
                        self.p.c.running
                    }
                }
                Pulse::Combat(key) => match self.mob(key) {
                    Some(m) if self.mobs[m].c.running => {
                        if self.mob_combat(m) {
                            self.mobs[m].c.running = false;
                            false
                        } else {
                            self.mobs[m].c.running
                        }
                    }
                    _ => false,
                },
                Pulse::Walk(gen) => {
                    if !self.p.walk_on || self.p.walk_gen != gen {
                        false
                    } else if self.walk_pulse() {
                        self.p.walk_on = false;
                        false
                    } else {
                        true
                    }
                }
                Pulse::Item(slot, id) => {
                    self.consume(slot as usize, id);
                    false
                }
                Pulse::Wave(left) => {
                    if left > 1 {
                        self.q.push(Pulse::Wave(left - 1));
                    } else {
                        if self.rotation < 0 {
                            self.rotation = self.r.random(15);
                        }
                        let j = self.spawn(JAD, CYCLE[((self.rotation + 62) % 15) as usize]);
                        self.mob_attack(j, 0);
                    }
                    false
                }
                Pulse::Turn(key) => {
                    if let Some(m) = self.mob(key) {
                        if self.mobs[m].hp > 0 {
                            self.mobs[m].c.running = false;
                            self.mob_attack(m, 0);
                        }
                    }
                    false
                }
                Pulse::Hit(h) => {
                    let h = h as usize;
                    let hit = self.hits[h];
                    let gone = |f: &Fight, key: i32| if key == 0 { false } else { f.mob(key).map_or(true, |m| f.mobs[m].hp <= 0) };
                    if gone(self, hit.by) || gone(self, hit.at) {
                        self.hits[h].live = false;
                        false
                    } else {
                        self.hits[h].passed += 1;
                        if self.hits[h].passed < hit.delay {
                            true
                        } else {
                            self.hits[h].passed = 0;
                            if hit.impact || hit.delay == 0 {
                                self.hits[h].live = false;
                                self.land(hit);
                                false
                            } else {
                                self.hits[h].delay = 1;
                                self.hits[h].impact = true;
                                true
                            }
                        }
                    }
                }
            };
            if keep {
                let e = self.q.get(k);
                self.q.push(e);
            }
        }
        self.q.shift(n);
        // the agent's watch (Agent.watch): what the player lost over the tick's pulses, heals netted
        if self.last_hp >= 0 && self.p.hp < self.last_hp {
            self.taken += self.last_hp - self.p.hp;
        }
        self.last_hp = self.p.hp;
        // dead monsters leave the cave's list when their death sequence ends (DeathTask, a pulse: before the monsters step)
        let tick = self.tick;
        while self.pending > 0 && self.pending_at <= tick {
            self.step_kills += 1;
            self.pending -= 1;
        }
        let mut k = 0;
        while k < self.nmobs {
            if self.mobs[k].died >= 0 && tick - self.mobs[k].died >= death_ticks(self.mobs[k].id) {
                self.step_kills += 1; // the kill is the agent's when the death sequence ends
                self.mobs.copy_within(k + 1..self.nmobs, k);
                self.nmobs -= 1;
            } else {
                k += 1;
            }
        }
        // the monsters' ticks: its step, then TzhaarFightCaveNPC.tick's (one not fighting goes for the player). One left
        // idle (the player died this tick) first draws a random walk off the world's generator, which is not played here
        // (KernelGoldenTest keeps the cave's monsters from walking).
        for k in 0..self.nmobs {
            if self.mobs[k].hp <= 0 {
                continue;
            }
            self.mob_walk(k);
            let m = &mut self.mobs[k];
            let old = m.restore;
            m.restore += 1;
            if old >= 100 {
                if m.hp < m.max {
                    m.hp += 1;
                }
                m.restore = 0;
            }
            if self.mobs[k].id != HEALER && !self.mobs[k].c.running {
                self.mob_attack(k, 0);
            }
        }
        self.player_tick();
        self.tick += 1;
    }

    fn player_tick(&mut self) {
        let p = &mut self.p;
        p.w.walk();
        let old = p.restore;
        p.restore += 1;
        if old >= 100 {
            for s in [ATT, DEF, STR, RNG, MAG] {
                p.dynamic[s] += (p.fixed[s] - p.dynamic[s]).signum();
            }
            if p.hp < p.fixed[HP] { // SkillRestore heals a fallen player too (the engine shows 1 hitpoint at its death)
                p.hp += 1;
            }
            p.restore = 0;
        }
        if p.nprayers > 0 { p.prayer_ticks += 1 } else { p.prayer_ticks = 0 }
        if p.prayer_ticks > 0 && p.prayer_ticks % 2 == 0 {
            if p.prayer_points == 0.0 {
                p.nprayers = 0;
                return;
            }
            let bonus = ((1.0f32 / 30.0f32) * p.bonus[12] as f32) as f64;
            let mut amount = 0.0;
            for &q in &p.prayers[..p.nprayers] {
                amount += 0.6 / (data().prayers[q as usize].drain as f64 * (1.0 + bonus));
            }
            p.prayer_points = (p.prayer_points - amount).max(0.0);
        }
    }

    // ---- the space ----

    /// Caves.npcs: the cave's living monsters, the goal first, then healers, the nearer first among one kind.
    fn look(&mut self) {
        let me = self.p.w.at();
        let mut idx: Vec<usize> = (0..self.nmobs).filter(|&k| self.alive(k)).collect();
        idx.sort_by_key(|&k| (if self.mobs[k].id == JAD { 0 } else { 1 }, cheb(self.mobs[k].w.at(), me)));
        self.nslots = idx.len().min(SLOTS);
        for (s, &k) in idx.iter().take(SLOTS).enumerate() {
            self.slots[s] = self.mobs[k].key;
        }
        if !self.goal {
            if let Some(j) = self.jad() {
                self.goal = true;
                self.goal_hp = self.mobs[j].hp;
                self.goal_max = self.mobs[j].max.max(1);
            }
        }
    }

    fn goal_now(&self) -> i32 {
        self.jad().map_or(0, |j| self.mobs[j].hp.max(0))
    }

    pub fn masks(&self, m: &mut [i8]) {
        let dead = self.p.dead;
        let open = |v: bool| (v && !dead) as i8;
        m[0] = 1;
        for s in 0..SLOTS {
            let ok = s < self.nslots && self.mob(self.slots[s]).map_or(false, |k| self.alive(k));
            m[1 + s] = open(ok);
            m[1 + SLOTS + s] = 0; // blood barrage: the ranged kit is on the standard book
        }
        let points = self.p.prayer_points > 0.0;
        m[17] = 1;
        for k in 0..3 {
            m[18 + k] = open(points && self.p.fixed[PRAY] >= data().prayers[OVERHEADS[k] as usize].level);
        }
        m[21] = 1;
        m[22] = 1;
        m[23] = open(points && self.p.fixed[PRAY] >= data().prayers[P_EAGLE_EYE as usize].level);
        m[24] = 1;
        let tick = self.tick;
        let drink = self.p.can_drink(tick);
        m[25] = 1;
        m[26] = 0;
        m[27] = open(drink && dose_count(&self.p.inv, &BREWS) > 0);
        m[28] = open(drink && dose_count(&self.p.inv, &RESTORES) > 0);
        m[29] = open(drink && dose_count(&self.p.inv, &BOOSTS) > 0);
        m[30] = 1;
        for k in 0..8 {
            m[31 + k] = open(true);
        }
        tile_masks(self.cfg.tiles && !dead, self.p.w.at(), &mut m[OLD_MASKS..]);
    }

    pub fn act(&mut self, a: &[i32]) {
        if self.p.dead {
            return;
        }
        match a[3] {
            2 => if let Some((s, id)) = self.p.first_of(&BREWS) { self.packets.push(Packet::Item(s as u8, id)) },
            3 => if let Some((s, id)) = self.p.first_of(&RESTORES) { self.packets.push(Packet::Item(s as u8, id)) },
            4 => if let Some((s, id)) = self.p.first_of(&BOOSTS) { self.packets.push(Packet::Item(s as u8, id)) },
            _ => {}
        }
        let points = self.p.prayer_points > 0.0;
        match a[1] {
            k @ 1..=3 => {
                let pr = OVERHEADS[k as usize - 1];
                if !self.p.praying(pr) && points {
                    self.p.toggle(pr);
                }
            }
            4 => {
                for pr in OVERHEADS {
                    if self.p.praying(pr) {
                        self.p.toggle(pr);
                    }
                }
            }
            _ => {}
        }
        match a[2] {
            1 => if !self.p.praying(P_EAGLE_EYE) && self.p.prayer_points > 0.0 { self.p.toggle(P_EAGLE_EYE) },
            2 => if self.p.praying(P_EAGLE_EYE) { self.p.toggle(P_EAGLE_EYE) },
            _ => {}
        }
        if (1..=8).contains(&a[4]) {
            let (dx, dy) = DIRS[a[4] as usize - 1];
            let (x, y) = self.p.w.at();
            self.packets.push(Packet::Walk(x + dx, y + dy));
            return;
        }
        if let Some(to) = tile_to(ground(), self.p.w.at(), a.get(5).filter(|_| self.cfg.tiles)) {
            self.packets.push(Packet::Walk(to.0, to.1)); // as a move, it breaks an attack off
            return;
        }
        let k = a[0];
        if (1..=SLOTS as i32).contains(&k) {
            let s = (k - 1) as usize;
            if s < self.nslots {
                let key = self.slots[s];
                if self.mob(key).map_or(false, |m| self.alive(m)) {
                    if !(self.p.attacking() && self.p.c.victim == key) {
                        self.attack(key);
                    }
                }
            }
        }
    }

    /// Caves.settle: what the step paid.
    pub fn settle(&mut self) -> Out {
        self.steps += 1;
        self.ticks += 1;
        self.look();
        let now = self.goal_now();
        let dealt = if self.goal { (self.goal_hp - now).max(0) } else { 0 };
        if self.goal {
            self.goal_hp = self.goal_hp.min(now);
        }
        let killed = self.goal && now <= 0 && !self.p.dead;
        let mut protected = 0.0;
        if let Some(j) = self.jad() {
            let m = self.mobs[j].met;
            if m[0] > self.met_at {
                self.met_at = m[0];
                self.swings += 1;
                self.met += m[1];
                protected = if m[1] == 1 { 1.0 } else { -1.0 };
            }
        }
        let _ = protected;
        let doses = dose_count(&self.p.inv, &BREWS) + dose_count(&self.p.inv, &RESTORES) + dose_count(&self.p.inv, &BOOSTS);
        let drank = (self.doses - doses).max(0);
        self.doses = doses;
        let taken = self.taken;
        self.taken = 0;
        let kills = self.step_kills;
        self.step_kills = 0;
        self.kills += kills;
        self.dealt_total += dealt;
        let died = self.p.dead;
        let r = (if killed { KILL } else { 0.0 }) + DAMAGE * dealt as f64 / self.goal_max as f64 - DAMAGE * taken as f64 / 99.0 + (if died { DEATH } else { 0.0 }) + SUPPLY * drank as f64 + TIME;
        let terminated = killed || died;
        let truncated = !terminated && self.ticks >= BUDGET;
        self.done = terminated || truncated;
        self.returned += r;
        let mut out = Out { reward: r, terminated, truncated, info: [0.0; INFO] };
        out.info[0] = dealt as f32;
        out.info[1] = taken as f32;
        out.info[2] = killed as i32 as f32;
        out.info[3] = died as i32 as f32;
        out.info[5] = self.steps as f32;
        out.info[6] = self.kills as f32; // the episode's kills so far (Caves' fight.kills), the last episode's Jad among them when his death sequence ends in this one
        out.info[7] = self.swings as f32;
        out.info[8] = self.met as f32;
        out.info[10] = self.ticks as f32;
        out.info[11] = now as f32 / self.goal_max as f32;
        out.info[12] = self.returned as f32;
        self.ev = [dealt as f64 / 50.0, taken as f64 / 50.0, 1.0 / 8.0, kills as f64, 0.0, drank as f64];
        out
    }

    /// Caves.arrays: the row, each column worked out as a double and written as a float.
    pub fn observe(&self, row: &mut [f32]) {
        let t = self.tick;
        let p = &self.p;
        let at = p.w.at();
        let mut c = 0;
        let mut put = |row: &mut [f32], v: f64| {
            row[c] = v as f32;
            c += 1;
        };
        put(row, p.hp as f64 / 99.0);
        put(row, p.prayer_points / 99.0);
        for pr in OVERHEADS {
            put(row, b(p.praying(pr)));
        }
        put(row, b(p.praying(P_EAGLE_EYE)));
        put(row, 0.0);
        put(row, dose_count(&p.inv, &BREWS) as f64 / 40.0);
        put(row, dose_count(&p.inv, &RESTORES) as f64 / 80.0);
        put(row, dose_count(&p.inv, &BOOSTS) as f64 / 16.0);
        put(row, 1.0);
        put(row, 0.0);
        // from the cave's middle, where a run starts
        put(row, (at.0 - 32) as f64 / 32.0);
        put(row, (at.1 - 32) as f64 / 32.0);
        put(row, b(p.attacking()));
        put(row, 0.0);
        put(row, p.dynamic[RNG] as f64 / 99.0);
        put(row, p.dynamic[MAG] as f64 / 99.0);
        put(row, p.dynamic[DEF] as f64 / 99.0);
        for s in 0..SLOTS {
            let k = if s < self.nslots { self.mob(self.slots[s]).filter(|&k| self.alive(k)) } else { None };
            match k {
                None => {
                    for _ in 0..17 {
                        put(row, 0.0);
                    }
                }
                Some(k) => {
                    let m = &self.mobs[k];
                    put(row, 1.0);
                    let kind = if m.id == JAD { 0 } else { 1 };
                    for j in 0..10 {
                        put(row, b(j == kind));
                    }
                    put(row, m.hp as f64 / m.max.max(1) as f64);
                    put(row, (m.w.x - at.0) as f64 / 16.0);
                    put(row, (m.w.y - at.1) as f64 / 16.0);
                    put(row, cheb(m.w.at(), at) as f64 / 16.0);
                    put(row, b(m.c.victim == 0 && m.c.running));
                    put(row, b(m.id == HEALER && m.distracted));
                }
            }
        }
        let jad = self.jad().filter(|&j| self.alive(j)).map(|j| &self.mobs[j]);
        let swing = jad.map(|j| j.swing).filter(|s| s[0] >= 0 && s[2] >= t);
        put(row, b(swing.map_or(false, |s| s[1] == 1)));
        put(row, b(swing.map_or(false, |s| s[1] == 2)));
        put(row, b(swing.map_or(false, |s| s[1] == 0)));
        put(row, swing.map_or(0, |s| s[2] - t) as f64 / 8.0);
        put(row, jad.map_or(0, |j| (j.c.next_attack - t).max(0)) as f64 / 8.0);
        put(row, b(jad.is_some()));
        let healers: Vec<&Mob> = self.mobs[..self.nmobs].iter().filter(|m| m.id == HEALER && m.hp > 0).collect();
        put(row, healers.len() as f64 / 4.0);
        put(row, healers.iter().filter(|m| !m.distracted).count() as f64 / 4.0);
        for _ in 0..9 + 25 {
            put(row, 0.0);
        }
        put(row, 63.0 / 63.0);
        put(row, self.nmobs as f64 / 8.0);
        put(row, self.ticks as f64 / BUDGET as f64);
        put(row, self.goal_now() as f64 / self.goal_max as f64);
        put(row, (self.ticks as f64 / WAVE_CLOCK as f64).min(1.0)); // Jad's wave is the episode's
        for v in self.ev {
            put(row, v);
        }
        // terrain (R30): against the monster the player attacks, else the nearest in its slots
        let slots = (0..self.nslots).filter_map(|s| self.mob(self.slots[s]).filter(|&k| self.alive(k))).map(|k| (self.mobs[k].key, self.mobs[k].w.at(), self.mobs[k].size));
        for v in terrain_view(at, foe(slots, p.c.victim, at)) {
            put(row, v as f64);
        }
        put(row, self.goal_now() as f64 / 1000.0);
        put(row, p.hp as f64 / 1000.0);
    }
}

impl Fight {
    /// env_reset: the episode's first row and masks.
    pub fn reset(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.begin(2);
        self.observe(row);
        self.masks(mask);
        Out::default()
    }

    /// A null act: the episode starts over in place, its row the new one's first after the step's tick.
    pub fn restart(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.begin(0);
        self.world_tick();
        self.look();
        self.observe(row);
        self.masks(mask);
        let mut out = Out::default();
        out.info[4] = 1.0;
        out
    }

    /// One step: the act, a tick, what it paid.
    pub fn step(&mut self, a: &[i32], row: &mut [f32], mask: &mut [i8]) -> Out {
        self.act(a);
        self.world_tick();
        let out = self.settle();
        self.observe(row);
        self.masks(mask);
        out
    }
}

/// N caves stepped together: rows and masks into the caller's arrays, a cave a row.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    pub fn new(n: usize, seed: i64, cfg: Cfg, threads: usize) -> Kernel {
        Kernel { fights: (0..n).map(|k| Fight::new(seed, k as i64, cfg)).collect(), threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)) }
    }

    fn each<F: Fn(&mut Fight, &mut [f32], &mut [i8], usize) -> Out + Sync, S: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], f: F, sink: S) {
        let n = self.fights.len();
        let Some(pool) = self.pool.as_ref().filter(|_| n >= 64) else {
            for (k, (fight, (row, mask))) in self.fights.iter_mut().zip(rows.chunks_mut(ROW).zip(masks.chunks_mut(MASKS))).enumerate() {
                sink(k, &f(fight, row, mask, k));
            }
            return;
        };
        let per = (n / (self.threads * 16)).clamp(8, 256);
        let parts = Mutex::new(self.fights.chunks_mut(per).zip(rows.chunks_mut(per * ROW).zip(masks.chunks_mut(per * MASKS))).enumerate());
        pool.run(&|| loop {
            let Some((c, (fights, (rows, masks)))) = parts.lock().unwrap().next() else { break };
            for (k, (fight, (row, mask))) in fights.iter_mut().zip(rows.chunks_mut(ROW).zip(masks.chunks_mut(MASKS))).enumerate() {
                sink(c * per + k, &f(fight, row, mask, c * per + k));
            }
        });
    }

    pub fn reset_to<S: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: S) {
        self.each(rows, masks, |f, row, mask, _| f.reset(row, mask), sink);
    }

    /// `acts`: HEADS.len() heads a cave; a negative first head starts that cave's episode over.
    pub fn step_to<S: Fn(usize, &Out) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: S) {
        self.each(rows, masks, |f, row, mask, k| {
            let a = &acts[k * HEADS.len()..(k + 1) * HEADS.len()];
            if a[0] < 0 { f.restart(row, mask) } else { f.step(a, row, mask) }
        }, sink);
    }
}
