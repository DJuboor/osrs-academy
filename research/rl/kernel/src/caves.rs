//! The whole Fight Cave (platform.rl.Caves' `caves` task, pvm_survival's space; R20) as a batch of runs: from wave 1
//! (or any start wave) through TzTok-Jad in a cave of the player's own, in the 2009 ranged kit or any loadout
//! (Fight::kit, or one of Fight::pool drawn each episode: crate::loadout), its supplies carried through every wave. Every wave's monsters as TzhaarFightCaveNPC plays them: Tz-Kih (its hits drain the damage + 1 prayer), Tz-Kek
//! (two small ones where it dies), Tok-Xil (ranged, melee 40% of the time beside the player), Yt-MejKot (melee; heals
//! itself or a hurt neighbour 1-10 in place of every other swing), Ket-Zek (magic, melee as Tok-Xil), then Jad and his
//! healers as jad.rs ports them. Waves come from TzhaarFightCavesPlugin's table at the spawn cycle's places, the first 16
//! ticks after the fixture, each next 9 ticks after the last monster's death sequence ends. Jad's fight (jad.rs) is this
//! cave started at wave 63, which replays jad.txt (tests/caves.rs).
//!
//! The ground, the kit and the player's side are jad.rs's; coordinates are the cave copy's. One run a record.

use crate::data::{data, ATT, DEF, HP, MAG, PRAY, RNG, STR};
use crate::duel::{Pool, Slot};
use crate::formulas::chance;
use crate::jad::{foe, ground, kit, tile_masks, CYCLE, DAMAGE, DEATH, DIRS, HEAL, HEALER, JAD, JAD_HIT_DELAY, KILL, OLD_MASKS, SPAWNS, SUPPLY, TERRAIN_END, TILE_MASKS, TIME};
use crate::loadout::{self, dose_count, Deck, Foe, Loadout, Player, Shot, Soft, BOOSTS, BREWS, OVERHEADS, RESTORES, KARAMBWAN};
use crate::path::{terrain, tile_to, TERRAIN};
use crate::path::{border, cheb, clipped, dumb, euclid, standing_in, walk, Combat, Walker};
use crate::rng::{mix, JavaRandom};
use std::sync::{Arc, Mutex};

pub use crate::jad::{HEADS, MASKS, OBS, ROW, SLOTS, WAVE_CLOCK, WAVE_TICKS};

pub const TZ_KIH: [i32; 2] = [2734, 2735];
pub const TZ_KEK: [i32; 2] = [2736, 2737];
pub const SMALL_KEK: i32 = 2738;
pub const TOK_XIL: [i32; 2] = [2739, 2740];
pub const MEJ_KOT: [i32; 2] = [2741, 2742];
pub const KET_ZEK: [i32; 3] = [2743, 2744, 8728];
/// wave 62's second Ket-Zek, where Jad lands next (TzhaarFightCavesPlugin.PALE_KET_ZEK)
pub const PALE_KET_ZEK: i32 = 8728;
/// info: dealt, taken, success, died, reset, steps, kills, swings, met, wave, ticks, goal left, return, waves cleared,
/// doses drunk, prayer Tz-Kih drained, hitpoints left, start wave, the step's protected (+-1 a Jad swing), the step's
/// waves cleared, food eaten, the pool's loadout it plays (-1: none drawn)
pub const INFO: usize = 22;
/// the `caves` task's budget (Caves.kt)
pub const BUDGET: i32 = 20000;
pub const WAVE_PAY: f64 = 0.1;
const MOBS: usize = 16;
const HITS: usize = 40;

fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}

/// TzhaarFightCavesPlugin.WAVES: each kind's first id and its worth less one.
const WAVES: [(i32, i32); 6] = [(2734, 0), (2736, 2), (2739, 6), (2741, 14), (2743, 30), (2745, 62)];

/// TzhaarFightCavesPlugin.waveNpcs: wave `w`'s monsters (0 the first), strongest first.
pub fn wave_npcs(w: i32) -> Vec<i32> {
    let mut ids = Vec::with_capacity(6);
    let mut count = w;
    for &(id, worth) in WAVES.iter().rev() {
        if count >= worth {
            if count > worth * 2 {
                ids.push(id + 1);
                count -= worth + 1;
            }
            ids.push(id);
            count -= worth + 1;
        }
    }
    if w == 61 {
        ids[1] = PALE_KET_ZEK;
    }
    ids
}

/// TzhaarFightCavesPlugin.spawnSpot.
pub fn spawn_spot(rotation: i32, wave: i32, k: i32) -> usize {
    CYCLE[((rotation + wave + k) % 15) as usize]
}

/// caves_data.txt's death lines: a monster's death sequence in ticks (DeathTask).
pub fn death_ticks(id: i32) -> i32 {
    static D: std::sync::OnceLock<Vec<(i32, i32)>> = std::sync::OnceLock::new();
    let d = D.get_or_init(|| {
        include_str!("../tests/golden/caves_data.txt").lines().filter(|l| l.starts_with("death ")).map(|l| {
            let t: Vec<i32> = l.split_whitespace().skip(1).map(|x| x.parse().unwrap()).collect();
            (t[0], t[1])
        }).collect()
    });
    d.iter().find(|x| x.0 == id).map_or(6, |x| x.1)
}

/// The style a monster swings in before its melee draw (TzhaarFightCaveNPC.configure): 0 melee, 1 ranged, 2 magic.
fn main_style(id: i32) -> i32 {
    if TOK_XIL.contains(&id) { 1 } else if KET_ZEK.contains(&id) || id == JAD { 2 } else { 0 }
}

/// Caves.KINDS: a monster's slot kind.
fn kind(id: i32) -> usize {
    match id {
        JAD => 0,
        HEALER => 1,
        _ if KET_ZEK.contains(&id) => 2,
        _ if MEJ_KOT.contains(&id) => 3,
        _ if TOK_XIL.contains(&id) => 4,
        _ if TZ_KEK.contains(&id) => 5,
        SMALL_KEK => 6,
        _ => 7,
    }
}

/// A cave monster (TzhaarFightCaveNPC).
#[derive(Clone, Copy, Debug)]
pub struct Mob {
    /// who it is for the whole run (a victim names it by this)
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
    /// a Yt-MejKot healed on its last swing (it heals at most every other one)
    pub healed_last: bool,
    /// Jad's last swing {tick out, style, tick it lands} and the last to land {tick, met}
    pub swing: [i32; 3],
    pub met: [i32; 2],
    /// the tick it died at (its death sequence runs on in the cave's list), -1 alive
    pub died: i32,
    /// its SkillRestore clock
    pub restore: i32,
    /// what the player's swings and spells leave on it, its levels now
    pub soft: Soft,
}

impl Foe for Mob {
    fn key(&self) -> i32 {
        self.key
    }
    fn id(&self) -> i32 {
        self.id
    }
    fn size(&self) -> i32 {
        self.size
    }
    fn at(&self) -> (i32, i32) {
        self.w.at()
    }
    fn hp(&self) -> i32 {
        self.hp
    }
    fn up(&self) -> bool {
        self.died < 0 && self.hp > 0
    }
    fn fighting(&self) -> bool {
        self.c.running
    }
    fn soft(&self) -> &Soft {
        &self.soft
    }
    fn soft_mut(&mut self) -> &mut Soft {
        &mut self.soft
    }
    fn poisons(&self) -> bool {
        true
    }
}

#[derive(Clone, Copy, Debug)]
pub enum Pulse {
    /// the combat pulse of the player (0) or a monster (its key)
    Combat(i32),
    Walk(u32),
    Item(u8, i32),
    Hit(u8),
    /// the cave's wave pulse: ticks left, the wave it brings (0 the first)
    Wave(i32, i32),
    /// a healer the player hit turns on the player a tick later (its key)
    Turn(i32),
    /// a monster's death sequence (DeathTask, its key): it leaves the cave's list when it ends
    Death(i32),
    /// a shot's second hits a tick after its first (its place in Fight::shots)
    After(u8),
    /// damage that is no swing on its way to the player: a Tz-Kek's recoil
    Sting(i32),
    /// the ancient godsword's mark on a monster (its key): the tick it bursts
    Mark(i32, i32),
}

/// A hit in flight: by whom, at whom (0 the player, a monster's key), the swing's victim (whose death drops it), what it
/// lands, a heal's or a swing's.
#[derive(Clone, Copy, Debug, Default)]
pub struct Hit {
    pub live: bool,
    pub by: i32,
    pub at: i32,
    pub victim: i32,
    pub delay: i32,
    pub passed: i32,
    pub impact: bool,
    pub est: i32,
    /// 0 melee, 1 ranged, 2 magic, 3 a heal
    pub style: i32,
    /// the player's: its place in Fight::shots
    pub shot: u8,
}

#[derive(Clone, Copy, Debug)]
pub enum Packet {
    Item(u8, i32),
    Walk(i32, i32),
    /// a spell (loadout::spell's numbering) clicked on a monster (its key), Vengeance's button
    Cast(i32, i32),
    Venge,
    /// the Attack click on the monster of a key (Packet.AttackClick)
    Attack(i32),
}

#[derive(Clone, Copy, Debug)]
pub struct Cfg {
    /// env_reset's attack_speed (the world's player_attack_speed otherwise)
    pub attack_speed: f64,
    /// the world's bolt_effects dial
    pub bolt_effects: f64,
    /// the waves an episode starts at, drawn evenly from lo to hi (1-63; env_reset's `wave`)
    pub wave_lo: i32,
    pub wave_hi: i32,
    /// the episode's ticks before it is cut off (the task's budget)
    pub budget: i32,
    /// a drill's start, which the engine's task has no option for: the player's hitpoints and prayer as a share taken
    /// off (0: full), the kit's brews and restores (-1: the kit's 9 and 18), the monsters' hits scaled (1: as rolled),
    /// Jad's hitpoints as a share taken off
    pub hp: f64,
    pub prayer: f64,
    pub brews: i32,
    pub restores: i32,
    pub hit_scale: f64,
    pub jad_hp: f64,
    /// env_reset's tiles (R30): the tile head open (a one-tile step); off, it stays shut, so an old net plays as it did
    pub tiles: bool,
    /// the world's rune_saving dial (the share of casts that use no runes) and XP rate (a low level rises on the way)
    pub rune_saving: f64,
    pub xp: f64,
    /// env_reset's close_in: a monster attacked that is on its way to the player and gets nowhere is walked to (Player::waits);
    /// off, it is waited for until the attack gives up
    pub close_in: bool,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { attack_speed: 1.0, bolt_effects: 1.0, wave_lo: 1, wave_hi: 1, budget: BUDGET, hp: 0.0, prayer: 0.0, brews: -1, restores: -1, hit_scale: 1.0, jad_hp: 0.0, tiles: false, rune_saving: 0.0, xp: 0.0, close_in: false }
    }
}

/// One cave's run.
#[derive(Clone, Debug)]
pub struct Fight {
    pub p: Player,
    /// the loadout the episode plays, the one every episode does (none: the cave's own kit), and the pool each draws
    /// from instead, with the place of the one drawn (-1: none)
    pub lo: Arc<Loadout>,
    pub kit: Option<Arc<Loadout>>,
    pub pool: Option<Deck>,
    pub drawn: i32,
    /// the cave's monsters in its list's order (activeNPCs)
    pub mobs: [Mob; MOBS],
    pub nmobs: usize,
    pub keys: i32,
    pub tick: i32,
    pub r: JavaRandom,
    pub m: JavaRandom,
    /// the episodes' draws (a start wave, a free run's place in the spawn cycle): none of the world's
    pub d: JavaRandom,
    pub q: crate::duel::Line<Pulse, 128>,
    pub packets: crate::duel::Line<Packet, 8>,
    pub hits: [Hit; HITS],
    /// the player's swings on their way, a landed one's place used again
    pub shots: Vec<Shot>,
    /// the count of entries into a chunk (Soft::seq)
    pub entries: u32,
    pub cfg: Cfg,
    pub rotation: i32,
    /// the player's fc_wave: the wave last brought (0 the first)
    pub wave: i32,
    /// the start wave a golden replay gives the next episode, 0 to draw one
    pub next_wave: i32,
    // the episode
    pub start: i32,
    pub steps: i32,
    pub ticks: i32,
    pub done: bool,
    pub returned: f64,
    pub slots: [i32; SLOTS],
    pub nslots: usize,
    pub goal_hp: i32,
    pub goal_max: i32,
    pub goal: bool,
    /// the wave the episode has counted (Caves.Fight.wave)
    pub seen: i32,
    /// the episode's ticks when its wave began: its start, else the last step a wave was cleared (Caves.Fight.waveAt)
    pub wave_at: i32,
    pub cleared: i32,
    pub doses: i32,
    pub food: i32,
    pub drank: i32,
    pub ate: i32,
    pub drained: f64,
    pub swings: i32,
    pub met: i32,
    pub met_at: i32,
    pub dealt_total: i32,
    pub kills: i32,
    pub taken: i32,
    pub step_kills: i32,
    pub died_at: i32,
    pub ev: [f64; 6],
    pub last_hp: i32,
    pub pending: i32,
    pub pending_at: i32,
    /// the tile the client's map was last built around (PlayerFlags.lastSceneGraph): the cave's middle where it lands
    pub scene: (i32, i32),
    /// the episode's damage at the player by the hitter's slot kind (Caves.KINDS' first eight)
    pub taken_by: [i32; 8],
    /// the run's record for a world to draw (crate::tape), none unless asked for
    pub tape: Option<Box<crate::tape::Tape>>,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Out {
    pub reward: f64,
    pub terminated: bool,
    pub truncated: bool,
    pub info: [f32; INFO],
}

impl Fight {
    pub fn new(rolls: i64, index: i64, cfg: Cfg) -> Fight {
        let seed = rolls.wrapping_mul(1_000_003).wrapping_add(index * 16);
        let mob = Mob { key: 0, id: 0, size: 1, hp: 0, max: 1, w: Walker::new(0, 0), c: Combat::default(), distracted: false, minions: false, healed_last: false, swing: [-1; 3], met: [-1; 2], died: -1, restore: 0, soft: Soft::default() };
        Fight { p: kit().start, lo: kit().clone(), kit: None, pool: None, drawn: -1, shots: Vec::new(), entries: 0, mobs: [mob; MOBS], nmobs: 0, keys: 0, tick: 1000, r: JavaRandom::new(mix(seed)), m: JavaRandom::new(mix(seed + 1)), d: JavaRandom::new(mix(seed + 2)),
            q: crate::duel::Line::new(Pulse::Hit(0)), packets: crate::duel::Line::new(Packet::Walk(0, 0)), hits: [Hit::default(); HITS], cfg, rotation: -1, wave: 0, next_wave: 0, start: 1, steps: 0, ticks: 0,
            done: false, returned: 0.0, slots: [0; SLOTS], nslots: 0, goal_hp: 0, goal_max: 1, goal: false, seen: 0, wave_at: 0, cleared: 0, doses: 0, food: 0, drank: 0, ate: 0, drained: 0.0, swings: 0, met: 0, met_at: -1,
            dealt_total: 0, kills: 0, taken: 0, step_kills: 0, died_at: -1, ev: [0.0; 6], last_hp: -1, pending: 0, pending_at: 0, scene: (32, 32), taken_by: [0; 8], tape: None }
    }

    fn mob(&self, key: i32) -> Option<usize> {
        self.mobs[..self.nmobs].iter().position(|m| m.key == key)
    }
    /// Caves.alive: in the list, its death not begun, hitpoints left.
    fn alive(&self, k: usize) -> bool {
        self.mobs[k].died < 0 && self.mobs[k].hp > 0
    }
    /// DeathTask.isDead for a key: a monster whose death has begun, or one gone from the list.
    fn gone(&self, key: i32) -> bool {
        key != 0 && self.mob(key).map_or(true, |m| self.mobs[m].died >= 0)
    }
    fn jad(&self) -> Option<usize> {
        self.mobs[..self.nmobs].iter().position(|m| m.id == JAD)
    }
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
        if let Some(pool) = self.pool.as_ref().filter(|_| self.kit.is_none()) {
            (self.drawn, self.lo) = pool.draw(&mut self.d);
        } else {
            self.lo = self.kit.as_ref().unwrap_or_else(|| kit()).clone();
        }
        let mut p = self.lo.start;
        (p.restore, p.spec_restore) = (self.p.restore, self.p.spec_restore);
        // a drill's supplies: the kit's brews and restores in place of its own (its ranging potion first, as the kit packs)
        if self.lo.own && (self.cfg.brews >= 0 || self.cfg.restores >= 0) {
            let (brews, restores) = (if self.cfg.brews >= 0 { self.cfg.brews } else { 9 }, if self.cfg.restores >= 0 { self.cfg.restores } else { 18 });
            p.inv = [Slot::default(); 28];
            p.inv[0] = Slot { id: BOOSTS[0], n: 1 };
            let mut s = 1;
            for (id, n) in [(BREWS[0], brews), (RESTORES[0], restores)] {
                for _ in 0..n {
                    if s < 28 {
                        p.inv[s] = Slot { id, n: 1 };
                        s += 1;
                    }
                }
            }
        }
        p.hp = (p.fixed[HP] as f64 * (1.0 - self.cfg.hp)).round().max(1.0) as i32;
        p.prayer_points = (p.fixed[PRAY] as f64 * (1.0 - self.cfg.prayer)).round();
        p.c.next_attack = -1;
        p.lock_until = tick + 3 - after;
        self.p = p;
        self.scene = self.p.w.at(); // the fixture's teleport builds the map around the cave's middle
        // the last episode's monsters in their death sequences: the restart clears them as the player leaves the old cave
        // (the step's tick), so each sequence stops at the next tick's pulses if it has not ended, and its kill counts then
        for m in &self.mobs[..self.nmobs] {
            if m.died >= 0 {
                self.pending += 1;
                self.pending_at = self.pending_at.max((m.died + death_ticks(m.id)).min(tick + 1));
            }
        }
        self.nmobs = 0;
        self.q = crate::duel::Line::new(Pulse::Hit(0));
        self.packets = crate::duel::Line::new(Packet::Walk(0, 0));
        self.hits = [Hit::default(); HITS];
        self.shots.clear();
        self.start = if self.next_wave > 0 {
            self.next_wave
        } else if self.cfg.wave_hi > self.cfg.wave_lo {
            self.cfg.wave_lo + self.d.next_int(self.cfg.wave_hi - self.cfg.wave_lo + 1)
        } else {
            self.cfg.wave_lo
        };
        self.next_wave = 0;
        self.rotation = -1;
        self.wave = self.start - 1;
        self.q.push(Pulse::Wave(16 - after, self.wave));
        (self.steps, self.ticks, self.done, self.returned) = (0, 0, false, 0.0);
        (self.goal, self.goal_hp, self.goal_max) = (false, 0, 1);
        (self.swings, self.met, self.met_at, self.dealt_total, self.kills, self.taken, self.step_kills, self.died_at) = (0, 0, -1, 0, 0, 0, 0, -1);
        (self.seen, self.wave_at, self.cleared, self.drank, self.ate, self.drained, self.taken_by) = (self.wave, 0, 0, 0, 0, 0.0, [0; 8]);
        self.ev = [0.0; 6];
        self.last_hp = self.p.hp;
        self.doses = dose_count(&self.p.inv, &BREWS) + dose_count(&self.p.inv, &RESTORES) + dose_count(&self.p.inv, &BOOSTS);
        self.food = self.foods();
        self.lo.refresh(&mut self.p);
        self.look();
    }

    /// The food and karambwans it carries.
    fn foods(&self) -> i32 {
        if self.lo.own { 0 } else { self.p.count(self.lo.build.food) + self.p.count(KARAMBWAN) }
    }

    fn spawn(&mut self, id: i32, (x, y): (i32, i32)) -> usize {
        let d = data().npc(id);
        self.keys += 1;
        let hp = if id == JAD && self.cfg.jad_hp > 0.0 { ((d.hp as f64) * (1.0 - self.cfg.jad_hp)).round().max(1.0) as i32 } else { d.hp };
        let k = self.nmobs;
        self.entries += 1;
        self.mobs[k] = Mob { soft: Soft { seq: self.entries, ..Soft::new(id) }, key: self.keys, id, size: d.size, hp, max: d.hp, w: Walker::new(x, y), c: Combat::default(), distracted: false, minions: false, healed_last: false, swing: [-1; 3], met: [-1; 2], died: -1, restore: -1 };
        self.nmobs += 1;
        k
    }

    /// TzhaarFightCavesPlugin.spawnWave: wave `w`'s monsters at the cycle's places, each going for the player.
    fn spawn_wave(&mut self, w: i32) {
        self.wave = w;
        if self.rotation < 0 {
            self.rotation = self.d.next_int(15);
        }
        for (k, id) in wave_npcs(w).into_iter().enumerate() {
            let n = self.spawn(id, SPAWNS[spawn_spot(self.rotation, w, k as i32)]);
            self.mob_attack(n, 0);
        }
    }

    /// CombatPulse.attack by a monster at `victim`.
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
        p.c.victim = key; // the chase keeps its last path's end over a new attack (MovementPulse.previousLoc)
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

    /// The player's canSwing at its victim by the style in hand: 0 no, 1 from where it stands, 2 while its victim moves.
    fn player_can_swing(&mut self) -> u8 {
        let v = self.p.c.victim;
        let ((vx, vy), vs) = self.place(v);
        let me = self.p.w.at();
        let reach = self.p.swing_reach();
        if reach == 0 {
            return self.player_can_melee();
        }
        if !clipped(ground(), me, 1, (vx, vy), vs, false) {
            return 0;
        }
        let reach = (vs >> 1) + reach;
        let centre = (vx + (vs >> 1), vy + (vs >> 1));
        let mut kind = 1;
        let mut good = euclid(centre, me) <= reach as f64;
        if self.moving(v) && !good {
            good = euclid(centre, me) <= (reach + 1) as f64;
            kind = 2;
        }
        let inside = me.0 >= vx && me.0 < vx + vs && me.1 >= vy && me.1 < vy + vs;
        if good && !inside {
            if self.p.pulse_style == 2 && self.p.swings_by_style() {
                self.p.spec_on = false; // a spell's reach read: the weapon's tab is put up again, the bar off
            }
            if kind == 1 {
                self.p.w.reset();
            }
            return kind;
        }
        0
    }

    /// MeleeSwingHandler.canSwing for the player (a halberd's from two tiles).
    fn player_can_melee(&mut self) -> u8 {
        let k = self.mob(self.p.c.victim).expect("its victim");
        let m = self.mobs[k];
        let kind = loadout::can_melee(ground(), &self.p, m.w.at(), m.size, m.w.moving, m.c.running && m.c.victim == 0);
        if kind == 1 && !loadout::striding(&self.p, m.w.at()) {
            self.p.w.reset();
        }
        kind
    }

    /// A monster's canSwing at its victim: a ranged or magic one's by its reach (Tok-Xil, Ket-Zek, Jad), the others' melee.
    fn mob_can_swing(&mut self, k: usize) -> u8 {
        let m = self.mobs[k];
        if main_style(m.id) == 0 {
            return self.melee_can_swing(k);
        }
        let (v, vs) = self.place(m.c.victim);
        let me = m.w.at();
        if !clipped(ground(), me, m.size, v, vs, false) {
            return 0;
        }
        let reach = (m.size >> 1) + (vs >> 1) + 15;
        let centre = (me.0 + (m.size >> 1), me.1 + (m.size >> 1));
        let vc = (v.0 + (vs >> 1), v.1 + (vs >> 1));
        let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
        if euclid(vc, centre) <= reach as f64 && !inside {
            self.mobs[k].w.reset();
            return 1;
        }
        0
    }

    /// MeleeSwingHandler.canSwing for a monster.
    fn melee_can_swing(&mut self, k: usize) -> u8 {
        let m = self.mobs[k];
        let (v, vs) = self.place(m.c.victim);
        let me = m.w.at();
        let mut kind = 1;
        let mut good = crate::jad::Fight::can_melee(me, m.size, v, vs);
        let victim_fights_me = if m.c.victim == 0 { self.p.c.victim == m.key && self.p.c.running } else { self.mob(m.c.victim).map_or(false, |j| self.mobs[j].c.victim == m.key) };
        if !good && !victim_fights_me && self.moving(m.c.victim) && m.size == 1 {
            kind = 2;
            // from middle to middle (MeleeSwingHandler.canMelee); the own kit's runs are held with it from corner to corner
            good = if self.lo.own { euclid(me, v) <= 2.0 || crate::jad::Fight::can_melee(me, m.size, v, vs) } else { euclid(me, (v.0 + (vs >> 1), v.1 + (vs >> 1))) <= (2 + (vs >> 1)) as f64 };
        }
        if !clipped(ground(), me, m.size, v, vs, true) {
            return 0;
        }
        if !crate::jad::Fight::step_towards(me, m.size, v, vs) {
            return 0;
        }
        let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
        if me == v || inside {
            return 0;
        }
        if m.w.moving && euclid(me, v) <= 2.0 && good {
            return kind;
        } else if good {
            if !crate::jad::Fight::step_towards(me, m.size, v, vs) {
                return 0;
            }
            if kind == 1 {
                self.mobs[k].w.reset();
            }
            return kind;
        }
        0
    }

    /// Takes back a healer's turn that has not come yet (its key names nobody any more).
    fn unturn(&mut self, key: i32) {
        for p in self.q.iter_mut() {
            if matches!(p, Pulse::Turn(k) if *k == key) {
                *p = Pulse::Turn(i32::MIN);
            }
        }
    }

    /// The player's swing (loadout::swing), on its way until it lands.
    fn player_swing(&mut self) -> bool {
        let Some(vk) = self.mob(self.p.c.victim) else { return false };
        let weapon = self.p.equip[3].id;
        let cx = loadout::Around { tick: self.tick, ground: ground(), bolt_effects: self.cfg.bolt_effects, rune_saving: self.cfg.rune_saving, xp: self.cfg.xp };
        let Some(shot) = loadout::swing(&mut self.p, &mut self.mobs[..self.nmobs], vk, &mut self.r, &mut self.m, &cx) else { return false };
        let key = self.mobs[vk].key;
        self.throw(shot, key, weapon);
        // CombatPulse.setCombatFlags: a swing ends what its victim is about to do, a struck healer's turn on the player too
        self.unturn(key);
        true
    }

    /// The player's `shot` at `victim` on its way.
    fn throw(&mut self, shot: Shot, victim: i32, weapon: i32) {
        if let Some(t) = self.tape.as_deref_mut() {
            t.swing(0, victim, shot.style, -1, false, weapon);
        }
        if shot.mark {
            self.q.push(Pulse::Mark(victim, self.tick + 8));
        }
        let at = self.shots.iter().position(|s| !s.live).unwrap_or(self.shots.len());
        if at == self.shots.len() {
            self.shots.push(shot);
        } else {
            self.shots[at] = shot;
        }
        if shot.now {
            self.land_shot(at);
            return;
        }
        let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
        self.hits[slot] = Hit { live: true, by: 0, at: victim, victim, delay: shot.delay - 1, passed: 0, impact: false, est: 0, style: shot.style, shot: at as u8 };
        self.q.push(Pulse::Hit(slot as u8));
    }

    /// The player's shot landing: the bolt's effect, every hit, then each one hit's answer (CombatSwingHandler.impact, onImpact).
    fn land_shot(&mut self, at: usize) {
        let shot = self.shots[at];
        let hits = &shot.to[..shot.n as usize];
        let mut after = false;
        for (j, h) in hits.iter().enumerate() {
            let Some(k) = self.mob(h.key) else { continue };
            let (est, own) = if j == 0 && shot.bolt >= 0 && self.mobs[k].died < 0 { loadout::bolt(&mut self.p, &mut self.mobs[k], &shot, h.est, &mut self.r, self.cfg.bolt_effects) } else { (h.est, 0) };
            if own > 0 {
                self.hurt(own);
            }
            if est >= 0 {
                self.strike(k, est);
            }
            if h.second >= 0 {
                if shot.later && !(shot.snap && euclid(self.p.w.at(), self.mobs[k].w.at()) <= 2.0) { after = true } else { self.strike(k, h.second) }
            }
        }
        if after {
            self.q.push(Pulse::After(at as u8));
        } else {
            self.shots[at].live = false;
        }
        if shot.now {
            return; // handleImpact alone
        }
        for h in hits {
            if let Some(k) = self.mob(h.key) {
                self.felt(k, shot.style);
            }
        }
    }

    /// Whom Turmoil counts by (AncientCurses.turmoil): the monster the player fights now, none between fights.
    fn faced(&mut self) {
        if self.p.curses {
            self.p.foe = self.mob(self.p.c.victim).map_or([0; 3], |k| { let lv = &self.mobs[k].soft.lv; [lv[ATT], lv[STR], lv[DEF]] });
        }
    }

    fn send(&mut self, by: i32, at: i32, victim: i32, delay: i32, est: i32, style: i32) {
        if let Some(t) = self.tape.as_deref_mut().filter(|_| style < 3) {
            // by key (crate::tape::caves places them at the frame)
            t.swing(by as usize, at, style, -1, false, -1);
        }
        let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
        self.hits[slot] = Hit { live: true, by, at, victim, delay: delay - 1, passed: 0, impact: false, est, style, shot: 0 };
        self.q.push(Pulse::Hit(slot as u8));
    }

    /// TzhaarFightCaveNPC.mejKotHealTarget: what a Yt-MejKot heals in place of its swing (itself or a neighbour below half
    /// health, the list's first), none on the swing after a heal.
    fn mejkot_target(&mut self, k: usize) -> Option<i32> {
        if self.mobs[k].healed_last {
            self.mobs[k].healed_last = false;
            return None;
        }
        let me = self.mobs[k];
        let target = if me.hp < me.max >> 1 {
            Some(me.key)
        } else {
            let (a, s) = (me.w.at(), me.size);
            self.mobs[..self.nmobs].iter().find(|n| n.key != me.key && n.hp < n.max >> 1
                && n.w.x <= a.0 + s && n.w.x + n.size >= a.0 && n.w.y <= a.1 + s && n.w.y + n.size >= a.1).map(|n| n.key)
        };
        self.mobs[k].healed_last = target.is_some();
        target
    }

    /// A monster's swing (CombatAction.swing).
    fn mob_swing(&mut self, k: usize) -> bool {
        let tick = self.tick;
        let m = self.mobs[k];
        let npc = data().npc(m.id);
        let jad = m.id == JAD;
        let mut style = if jad { 1 + self.r.next_int(2) } else { main_style(m.id) };
        let mut ticks = 1;
        if style != 0 {
            let reach = { let (v, vs) = self.place(m.c.victim); crate::jad::Fight::can_melee(m.w.at(), m.size, v, vs) && clipped(ground(), m.w.at(), m.size, v, vs, true) };
            if reach && self.melee_can_swing(k) != 0 && self.r.random(10) < 4 {
                style = 0;
            } else if jad {
                ticks = JAD_HIT_DELAY;
            } else {
                let (v, _) = self.place(m.c.victim);
                ticks += (euclid(m.w.at(), v) * 0.4).ceil() as i32;
            }
        }
        // a heal in place of the swing: an undistracted healer at Jad, a Yt-MejKot itself or a hurt neighbour
        if m.id == HEALER {
            let jad_key = self.jad().map_or(-1, |j| self.mobs[j].key);
            if !m.distracted && m.c.victim == jad_key {
                self.send(m.key, jad_key, m.c.victim, 1, HEAL, 3);
                return true;
            }
        } else if MEJ_KOT.contains(&m.id) {
            if let Some(t) = self.mejkot_target(k) {
                let heal = self.r.random2(1, 11);
                self.send(m.key, t, m.c.victim, 1, heal, 3);
                return true;
            }
        }
        let max = npc.max_hit;
        let mut hit = 0;
        self.faced();
        // as it stands, drained or not
        let acc = (m.soft.lv[match style { 2 => MAG, 1 => RNG, _ => ATT }] + 9) * (npc.bonus[if style == 2 { 3 } else { npc.bonus_type as usize }] + 64);
        let def = if style == 2 { self.p.rolls().magic_defence() } else { self.p.rolls().defence(npc.bonus_type) };
        if self.m.next_double() < chance(acc, def, 1.0) {
            hit = self.r.random(max + 1);
        }
        if self.cfg.hit_scale != 1.0 {
            hit = (hit as f64 * self.cfg.hit_scale) as i32;
        }
        if jad {
            self.mobs[k].swing = [tick, style, tick + ticks];
        }
        self.send(m.key, m.c.victim, m.c.victim, ticks, hit, style);
        true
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
            // Tz-Kih: the damage + 1 prayer, a 0 included
            if self.mob(h.by).map_or(false, |j| TZ_KIH.contains(&self.mobs[j].id)) {
                let before = self.p.prayer_points;
                self.p.prayer_points = (self.p.prayer_points - (est + 1) as f64).max(0.0);
                self.drained += before - self.p.prayer_points;
            }
            if let Some(j) = self.mob(h.by) {
                self.taken_by[kind(self.mobs[j].id)] += est;
            }
            self.p.hp -= est;
            if let Some(t) = self.tape.as_deref_mut() {
                t.hit(0, est, 1);
            }
            if self.p.hp < 1 {
                self.player_died();
                return;
            }
            self.answer(h.by, est);
            return;
        }
        let Some(k) = self.mob(h.at) else { return };
        if h.style == 3 {
            // a heal lands on whom the swing chose, its death begun or not
            let m = &mut self.mobs[k];
            m.hp = (m.hp + h.est).min(m.max);
            if m.id == JAD && m.hp >= m.max >> 1 {
                m.minions = false;
            }
            if h.victim == 0 && !self.lo.own && !self.p.dead {
                self.answer(h.by, h.est); // the engine's player answers a Yt-MejKot's heal as a hit of its size
            }
            return;
        }
    }

    /// Player.onImpact: one idle fights back, then what a loadout wears and has cast answers a hit of `est`.
    fn answer(&mut self, by: i32, est: i32) {
        if !self.p.attacking() && self.p.c.next_attack < self.tick && self.p.w.qlen == 0 && !(self.p.current == 2 && self.p.walk_on) {
            self.attack(by);
        }
        if !self.lo.own {
            for d in self.p.struck(est, &mut self.r) {
                if let Some(j) = self.mob(by).filter(|_| d > 0) {
                    self.strike(j, d);
                }
            }
        }
    }

    /// Damage at the player that is no swing (ImpactHandler.manualHit).
    fn hurt(&mut self, hit: i32) {
        if self.p.dead {
            return;
        }
        let est = hit.min(self.p.hp);
        self.p.hp -= est;
        if let Some(t) = self.tape.as_deref_mut() {
            t.hit(0, est, 1);
        }
        if self.p.hp < 1 {
            self.player_died();
        }
    }

    /// The player's damage on a monster (ImpactHandler.handleImpact): capped at what it has left, its death if it falls.
    fn strike(&mut self, k: usize, est: i32) {
        if self.mobs[k].died >= 0 {
            return;
        }
        let est = est.min(self.mobs[k].hp);
        self.mobs[k].hp -= est;
        self.mobs[k].soft.hurt |= est > 0;
        let key = self.mobs[k].key;
        if let Some(t) = self.tape.as_deref_mut() {
            t.hit(key as usize, est.max(0), if est >= 0 { 1 } else { -1 });
        }
        if self.mobs[k].hp <= 0 {
            self.mobs[k].died = self.tick;
            self.mobs[k].c.running = false;
            self.mobs[k].w.reset();
            if self.p.c.victim == key {
                self.p.stop_combat();
            }
            self.q.push(Pulse::Death(key));
        }
    }

    /// TzhaarFightCaveNPC.onImpact: a healer turns on the player a tick on, a Tz-Kek hit by melee stings back through
    /// prayer, Jad under half his health calls his healers.
    fn felt(&mut self, k: usize, style: i32) {
        let m = self.mobs[k];
        if m.died >= 0 {
            return;
        }
        if m.id == HEALER {
            self.mobs[k].distracted = true;
            self.mobs[k].c.running = false;
            self.q.push(Pulse::Turn(m.key));
            return;
        }
        if TZ_KEK.contains(&m.id) && style == 0 {
            self.q.push(Pulse::Sting(1));
        }
        if m.id == JAD && !m.minions && m.hp < m.max >> 1 {
            self.mobs[k].minions = true;
            let alive = self.mobs[..self.nmobs].iter().filter(|x| x.id == HEALER).count();
            for _ in alive..4 {
                let spot = self.r.random(5) as usize;
                let n = self.spawn(HEALER, SPAWNS[spot]);
                self.r.next_int(10); // one more of the world's draws in the healer's making (jad.rs)
                self.mob_attack(n, m.key);
            }
        }
    }

    /// DeathTask's end for a monster (TzhaarFightCavesPlugin.death): a Tz-Kek leaves two small ones where it stood; out of
    /// the list, the last of a wave brings the next 9 ticks on.
    fn finalize(&mut self, k: usize) {
        let m = self.mobs[k];
        self.step_kills += 1;
        if TZ_KEK.contains(&m.id) {
            for dx in [0, 1] {
                let n = self.spawn(SMALL_KEK, (m.w.x + dx, m.w.y));
                self.mob_attack(n, 0);
            }
        }
        self.mobs.copy_within(k + 1..self.nmobs, k);
        self.nmobs -= 1;
        if m.id == JAD {
            self.wave = 63;
        } else if self.nmobs == 0 {
            self.wave += 1;
            let w = self.wave;
            self.q.push(Pulse::Wave(9, w));
        }
    }

    /// Caves.intercept: no death sequence; the fight stops where it stands.
    fn player_died(&mut self) {
        if !self.p.dead {
            self.died_at = self.tick;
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

    /// A monster's step in the cave's multiway zone: onto a tile of another monster near it that it does not already stand in
    /// is refused, and its queue cleared.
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
        if (at.0 >> 3, at.1 >> 3) != (dest.0 >> 3, dest.1 >> 3) {
            self.entries += 1;
            self.mobs[k].soft.seq = self.entries;
        }
    }

    /// The player's combat pulse's MovementPulse.updatePath toward its victim.
    fn player_chase(&mut self) {
        let v = self.p.c.victim;
        let (at, vs) = self.place(v);
        let me = self.p.w.at();
        if let Some(k) = self.mob(v) {
            let m = &self.mobs[k];
            let path1 = m.w.qlen == 1 && (m.w.queue[m.w.qhead].x as i32, m.w.queue[m.w.qhead].y as i32) == at;
            if m.w.has_path() && m.c.running && m.c.victim == 0 && self.p.waits(at, self.cfg.close_in) && !path1 {
                return;
            }
        }
        let loc = if !self.moving(v) && standing_in(me.0, me.1, 1, 1, at.0, at.1, vs, vs) { border(ground(), me, 1, at, vs) } else { None };
        if loc.is_some() && self.p.c.prev == loc && self.p.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _, _) = if mag >= crate::path::WALK_REACH {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (to.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
            self.p.c.truncated = true;
            walk(ground(), me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            self.p.c.interact = None;
            self.p.c.truncated = false;
            walk(ground(), me, to, if loc.is_some() { 0 } else { vs })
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
        let me = m.w.at();
        let loc = if !self.moving(m.c.victim) && standing_in(me.0, me.1, m.size, m.size, at.0, at.1, vs, vs) { border(ground(), me, m.size, at, vs) } else { None };
        if loc.is_some() && m.c.prev == loc && m.w.has_path() {
            return;
        }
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
            let (points, _, _) = if mag >= crate::path::WALK_REACH {
                let (vx, vy) = ((p.walk_to.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (p.walk_to.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
                p.walk_truncated = true;
                walk(ground(), me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
            } else {
                p.walk_interact = None;
                p.walk_truncated = false;
                walk(ground(), me, p.walk_to, 0)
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
        if !self.alive(vk) || self.p.dead {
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
            let magic = self.p.cstyle() == 2;
            if !self.player_swing() {
                self.p.pulse_style = self.p.cstyle();
                return false;
            }
            let pace = self.p.pace(magic);
            let slow = std::mem::take(&mut self.p.slow) as i32;
            self.p.c.next_attack = self.tick + self.attack_delay(pace + slow);
        }
        self.mob(v).map_or(true, |k| self.mobs[k].hp < 1)
    }

    /// CombatPulse.pulse for a monster; true when it ends.
    fn mob_combat(&mut self, k: usize) -> bool {
        let m = self.mobs[k];
        if m.died >= 0 {
            return true;
        }
        if m.c.victim != 0 && self.gone(m.c.victim) {
            return true;
        }
        let kind = self.mob_can_swing(k);
        if kind != 1 {
            if m.soft.live && m.soft.bound > self.tick {
                return false; // CombatPulse.interactable: held, it makes no path
            }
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
            self.mobs[k].c.next_attack = self.tick + data().npc(m.id).speed;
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
                Packet::Cast(spell, key) => self.cast(spell, key),
                Packet::Venge => if self.p.can_venge(tick) { self.p.venge(tick, self.cfg.xp) },
                Packet::Attack(key) => if self.mob(key).is_some_and(|k| self.alive(k)) { self.attack(key) },
            }
        }
        self.packets.shift(self.packets.len());
    }

    /// A spell clicked on a monster (MagicSpell.castSpell, CombatSpell.cast): within 15 tiles, its level and runes there.
    fn cast(&mut self, spell: i32, key: i32) {
        let Some(k) = self.mob(key).filter(|&k| self.alive(k)) else { return };
        if self.p.locked(self.tick) || euclid(self.p.w.at(), self.mobs[k].w.at()) > 15.0 {
            return;
        }
        (self.p.spell, self.p.pulse_style) = (spell, 2);
        if self.p.attacking() {
            self.p.w.reset();
            let c = &mut self.p.c;
            c.timeout = 0;
            if c.victim != key {
                c.victim = key;
            }
        } else {
            self.attack(key);
            (self.p.spell, self.p.pulse_style) = (spell, 2);
        }
        self.p.magic_delay = self.tick + 3;
    }

    /// An item click's pulse: a piece put on, or food or a dose taken.
    fn item(&mut self, slot: usize, id: i32) {
        if data().item(id).slot >= 0 {
            self.p.wield(slot, id);
        } else {
            self.p.consume(slot, id, &mut self.r, self.tick);
        }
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
                    self.item(slot as usize, id);
                    false
                }
                Pulse::Wave(left, w) => {
                    if left > 1 {
                        self.q.push(Pulse::Wave(left - 1, w));
                    } else {
                        self.spawn_wave(w);
                    }
                    false
                }
                Pulse::Turn(key) => {
                    if let Some(m) = self.mob(key) {
                        if self.alive(m) {
                            self.mobs[m].c.running = false;
                            self.mob_attack(m, 0);
                        }
                    }
                    false
                }
                Pulse::Death(key) => match self.mob(key) {
                    Some(m) if self.tick - self.mobs[m].died >= death_ticks(self.mobs[m].id) => {
                        self.finalize(m);
                        false
                    }
                    Some(_) => true,
                    None => false,
                },
                Pulse::After(at) => {
                    let shot = self.shots[at as usize];
                    self.shots[at as usize].live = false;
                    for h in shot.to[..shot.n as usize].iter().filter(|h| h.second >= 0) {
                        if let Some(k) = self.mob(h.key) {
                            self.strike(k, h.second);
                        }
                    }
                    false
                }
                Pulse::Sting(d) => {
                    self.hurt(d);
                    false
                }
                Pulse::Mark(key, at) => {
                    if self.tick < at {
                        true
                    } else {
                        if let Some(k) = self.mob(key).filter(|&k| euclid(self.p.w.at(), self.mobs[k].w.at()) <= 5.0) {
                            self.strike(k, 25);
                            self.p.heal(25);
                        }
                        false
                    }
                }
                Pulse::Hit(h) => {
                    let h = h as usize;
                    let hit = self.hits[h];
                    if self.gone(hit.by) || self.gone(hit.victim) {
                        self.hits[h].live = false;
                        if hit.by == 0 {
                            self.shots[hit.shot as usize].live = false;
                        }
                        false
                    } else {
                        self.hits[h].passed += 1;
                        if self.hits[h].passed < hit.delay {
                            true
                        } else {
                            self.hits[h].passed = 0;
                            if hit.impact || hit.delay == 0 {
                                self.hits[h].live = false;
                                if hit.by == 0 { self.land_shot(hit.shot as usize) } else { self.land(hit) }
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
        // the agent's watch: what the player lost over the tick's pulses, heals netted
        if self.last_hp >= 0 && self.p.hp < self.last_hp {
            self.taken += self.last_hp - self.p.hp;
        }
        self.last_hp = self.p.hp;
        let tick = self.tick;
        while self.pending > 0 && self.pending_at <= tick {
            self.step_kills += 1;
            self.pending -= 1;
        }
        // the monsters' ticks: its step, its restore, then TzhaarFightCaveNPC.tick's (one not fighting goes for the player)
        for k in 0..self.nmobs {
            // one in its death sequence stands (its queue reset) and its restore clock runs on
            if self.mobs[k].died < 0 {
                if self.mobs[k].soft.walks(tick) { self.mob_walk(k) } else { self.mobs[k].w.moving = false }
            }
            let m = &mut self.mobs[k];
            let old = m.restore;
            m.restore += 1;
            if old >= 100 {
                if m.hp < m.max {
                    m.hp += 1;
                }
                m.restore = 0;
            }
            if m.soft.live {
                let hurts = m.soft.tick(&data().npc(m.id).levels, old >= 100, tick);
                for d in hurts.into_iter().filter(|&d| d > 0) {
                    self.strike(k, d);
                }
            }
            if self.mobs[k].id != HEALER && !self.mobs[k].c.running && self.mobs[k].died < 0 {
                self.mob_attack(k, 0);
            }
        }
        self.player_tick();
        self.tick += 1;
    }

    fn player_tick(&mut self) {
        // WalkingQueue.updateRegion: four map chunks (8 tiles) from where the map was last built, the step waits a tick
        // while the scene is built again around the player (a copy's corner is a region's, so its chunks are the copy's)
        let at = self.p.w.at();
        if ((at.0 >> 3) - (self.scene.0 >> 3)).abs() >= 4 || ((at.1 >> 3) - (self.scene.1 >> 3)).abs() >= 4 {
            self.scene = at;
            self.p.w.moving = false;
        } else {
            self.p.w.walk();
        }
        self.p.tick(self.tick);
    }

    // ---- the space ----

    /// Caves.npcs: the cave's living monsters by kind (the goal first, the healers, the strongest), the nearer first.
    fn look(&mut self) {
        let me = self.p.w.at();
        let mut idx: Vec<usize> = (0..self.nmobs).filter(|&k| self.alive(k)).collect();
        idx.sort_by_key(|&k| (kind(self.mobs[k].id), cheb(self.mobs[k].w.at(), me)));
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
        self.jad().filter(|&j| self.alive(j)).map_or(0, |j| self.mobs[j].hp)
    }

    pub fn masks(&self, m: &mut [i8]) {
        let dead = self.p.dead;
        let open = |v: bool| (v && !dead) as i8;
        let mut any = false;
        m[0] = 1;
        for s in 0..SLOTS {
            let ok = s < self.nslots && self.mob(self.slots[s]).map_or(false, |k| self.alive(k));
            m[1 + s] = open(ok);
            m[1 + SLOTS + s] = 0; // blood barrage: shut in the cave's own kit, on the standard book; the cast head's with a loadout
            any |= ok;
        }
        let points = self.p.prayer_points > 0.0;
        m[17] = 1;
        for k in 0..3 {
            m[18 + k] = open(points && self.p.prays(self.p.in_book(OVERHEADS[k])));
        }
        m[21] = 1;
        m[22] = 1;
        m[23] = open(points && (0..3).any(|k| self.lo.boost(&self.p, k).0));
        m[24] = 1;
        let drink = self.lo.own && self.p.can_drink(self.tick); // a loadout's food and potions have heads of their own
        m[25] = 1;
        m[26] = 0;
        m[27] = open(drink && dose_count(&self.p.inv, &BREWS) > 0);
        m[28] = open(drink && dose_count(&self.p.inv, &RESTORES) > 0);
        m[29] = open(drink && dose_count(&self.p.inv, &BOOSTS) > 0);
        m[30] = 1;
        for k in 0..8 {
            m[31 + k] = open(true);
        }
        tile_masks(self.cfg.tiles && !dead, self.p.w.at(), &mut m[OLD_MASKS..TILE_MASKS]);
        (m[TILE_MASKS], m[TILE_MASKS + 1]) = (1, open(!self.lo.own && self.specials()));
        self.lo.masks(&self.p, self.tick, any, &mut m[TILE_MASKS + 2..]);
    }

    /// Whether the special bar would go on: the weapon in hand has one and the bar holds its cost.
    fn specials(&self) -> bool {
        let cost = crate::duel::macro_cost(self.p.equip[3].id);
        self.p.equip[3].n > 0 && cost >= 0 && self.p.spec_energy >= cost && !self.p.spec_on
    }

    pub fn act(&mut self, a: &[i32]) {
        if self.p.dead {
            return;
        }
        let heads: [i32; loadout::NHEADS] = if self.lo.own { [0; loadout::NHEADS] } else { std::array::from_fn(|k| a.get(7 + k).copied().unwrap_or(0)) };
        match a[3] {
            _ if !self.lo.own => {}
            2 => if let Some((s, id)) = self.p.sip(&BREWS) { self.packets.push(Packet::Item(s as u8, id)) },
            3 => if let Some((s, id)) = self.p.sip(&RESTORES) { self.packets.push(Packet::Item(s as u8, id)) },
            4 => if let Some((s, id)) = self.p.sip(&BOOSTS) { self.packets.push(Packet::Item(s as u8, id)) },
            _ => {}
        }
        // a gear, item, food or dose click's packet clears the attack the engine has under way: its own click goes in behind them
        let was = if self.p.attacking() { self.p.c.victim } else { -1 };
        let mut clicked = false;
        if !self.lo.own {
            for (slot, id) in self.lo.clicks(&self.p, &heads) {
                self.packets.push(Packet::Item(slot, id));
                clicked = true;
            }
            let stances = loadout::stances(self.p.weapon());
            if let Some(&(style, bonus)) = stances.get((heads[loadout::H_STANCE] - 1).max(-1) as usize) {
                (self.p.style, self.p.bonus_type) = (style, bonus);
            }
        }
        let points = self.p.prayer_points > 0.0;
        match a[1] {
            k @ 1..=3 => {
                let pr = self.p.in_book(OVERHEADS[k as usize - 1]);
                if !self.p.praying(pr) && points {
                    self.p.toggle(pr);
                }
            }
            4 => {
                for pr in OVERHEADS.map(|o| self.p.in_book(o)) {
                    if self.p.praying(pr) {
                        self.p.toggle(pr);
                    }
                }
            }
            _ => {}
        }
        let style = self.lo.style_of(&self.p, &heads);
        match a[2] {
            1 => self.lo.pray(&mut self.p, style, true),
            2 => for k in 0..3 { self.lo.pray(&mut self.p, k, false) },
            _ => {}
        }
        if !self.lo.own {
            self.lo.smite(&mut self.p, heads[loadout::H_SMITE]);
            if a.get(6) == Some(&1) && self.specials() {
                self.p.spec_on = true;
                self.instant();
            }
            if heads[loadout::H_VENGE] == 1 {
                self.packets.push(Packet::Venge);
            }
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
        let cast = heads[loadout::H_CAST] as usize;
        let key = if !(1..=SLOTS as i32).contains(&k) { -1 } else { self.slots[..self.nslots].get(k as usize - 1).copied().unwrap_or(-1) };
        if !self.lo.own {
            if cast > 0 && key > 0 {
                if let Some(spell) = self.p.cast_of(cast.min(15), self.tick) {
                    self.packets.push(Packet::Cast(spell, key));
                }
                return; // the cast is the tick's click on the monster
            }
            if clicked {
                let to = if key > 0 { key } else { was };
                if to > 0 {
                    self.packets.push(Packet::Attack(to)); // behind the clicks that clear it
                }
                return;
            }
        }
        if (1..=SLOTS as i32).contains(&k) {
            let s = (k - 1) as usize;
            if s < self.nslots {
                let key = self.slots[s];
                if self.mob(key).map_or(false, |m| self.alive(m)) && !(self.p.attacking() && self.p.c.victim == key) {
                    self.attack(key);
                }
            }
        }
    }

    /// CombatTabInterface.instantSpec: a special that swings on the bar's click: the granite maul's at the monster fought, from
    /// beside it; the ones that need no target.
    fn instant(&mut self) {
        let w = self.p.weapon();
        if !loadout::instant(w) {
            return;
        }
        if w != loadout::GRANITE_MAUL {
            loadout::selfish(&mut self.p, self.tick);
            return;
        }
        let key = self.p.c.victim;
        let Some(k) = self.mob(key).filter(|&k| self.alive(k) && self.p.attacking()) else { return };
        if crate::jad::Fight::can_melee(self.p.w.at(), 1, self.mobs[k].w.at(), self.mobs[k].size) {
            let cx = loadout::Around { tick: self.tick, ground: ground(), bolt_effects: self.cfg.bolt_effects, rune_saving: self.cfg.rune_saving, xp: self.cfg.xp };
            if let Some(shot) = loadout::swing(&mut self.p, &mut self.mobs[..self.nmobs], k, &mut self.r, &mut self.m, &cx) {
                self.throw(shot, key, w);
            }
        }
    }

    /// Caves.settle: what the step paid.
    pub fn settle(&mut self) -> Out {
        self.steps += 1;
        self.ticks += 1;
        self.lo.refresh(&mut self.p);
        self.look();
        let now = self.goal_now();
        let dealt = if self.goal { (self.goal_hp - now).max(0) } else { 0 };
        if self.goal {
            self.goal_hp = self.goal_hp.min(now);
        }
        let killed = self.goal && now <= 0 && !self.p.dead;
        let cleared = (self.wave.min(62) - self.seen).max(0);
        self.seen = self.seen.max(self.wave);
        self.cleared += cleared;
        if cleared > 0 {
            self.wave_at = self.ticks;
        }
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
        let doses = dose_count(&self.p.inv, &BREWS) + dose_count(&self.p.inv, &RESTORES) + dose_count(&self.p.inv, &BOOSTS);
        let drank = (self.doses - doses).max(0);
        self.doses = doses;
        self.drank += drank;
        let foods = self.foods();
        let ate = (self.food - foods).max(0);
        self.food = foods;
        self.ate += ate;
        let taken = self.taken;
        self.taken = 0;
        let kills = self.step_kills;
        self.step_kills = 0;
        self.kills += kills;
        self.dealt_total += dealt;
        let died = self.p.dead;
        let r = (if killed { KILL } else { 0.0 }) + WAVE_PAY * KILL * cleared as f64 + DAMAGE * dealt as f64 / self.goal_max as f64 - DAMAGE * taken as f64 / 99.0
            + (if died { DEATH } else { 0.0 }) + SUPPLY * (ate + drank) as f64 + TIME;
        let terminated = killed || died;
        let truncated = !terminated && self.ticks >= self.cfg.budget;
        self.done = terminated || truncated;
        self.returned += r;
        let mut out = Out { reward: r, terminated, truncated, info: [0.0; INFO] };
        let i = &mut out.info;
        i[0] = dealt as f32;
        i[1] = taken as f32;
        i[2] = killed as i32 as f32;
        i[3] = died as i32 as f32;
        i[5] = self.steps as f32;
        i[6] = self.kills as f32;
        i[7] = self.swings as f32;
        i[8] = self.met as f32;
        i[9] = (self.seen + 1) as f32;
        i[10] = self.ticks as f32;
        i[11] = now as f32 / self.goal_max as f32;
        i[12] = self.returned as f32;
        i[13] = self.cleared as f32;
        i[14] = self.drank as f32;
        i[15] = self.drained as f32;
        i[16] = self.p.hp as f32;
        i[17] = self.start as f32;
        i[18] = protected as f32;
        i[19] = cleared as f32;
        i[20] = self.ate as f32;
        i[21] = self.drawn as f32;
        self.ev = [dealt as f64 / 50.0, taken as f64 / 50.0, 1.0 / 8.0, kills as f64, ate as f64, drank as f64];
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
        put(row, b(self.lo.boosting(p)));
        put(row, self.food as f64 / 20.0);
        put(row, dose_count(&p.inv, &BREWS) as f64 / 40.0);
        put(row, dose_count(&p.inv, &RESTORES) as f64 / 80.0);
        put(row, dose_count(&p.inv, &BOOSTS) as f64 / 16.0);
        put(row, p.spec_energy as f64 / 100.0);
        put(row, 0.0);
        put(row, (at.0 - 32) as f64 / 32.0);
        put(row, (at.1 - 32) as f64 / 32.0);
        put(row, b(p.attacking()));
        put(row, self.lo.barrages(p).min(100) as f64 / 100.0);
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
                    let kd = kind(m.id);
                    for j in 0..10 {
                        put(row, b(j == kd));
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
        let healers = self.mobs[..self.nmobs].iter().enumerate().filter(|&(k, m)| m.id == HEALER && self.alive(k)).map(|(_, m)| m);
        let (alive, healing) = healers.fold((0, 0), |(a, h), m| (a + 1, h + !m.distracted as i32));
        put(row, alive as f64 / 4.0);
        put(row, healing as f64 / 4.0);
        for _ in 0..9 + 25 {
            put(row, 0.0);
        }
        put(row, (self.seen + 1) as f64 / 63.0);
        put(row, self.nmobs as f64 / 8.0);
        put(row, self.ticks as f64 / self.cfg.budget as f64);
        put(row, self.goal_now() as f64 / self.goal_max as f64);
        put(row, ((self.ticks - self.wave_at) as f64 / WAVE_CLOCK as f64).min(1.0));
        for v in self.ev {
            put(row, v);
        }
        // terrain (R30): against the monster the player attacks, else the nearest in its slots
        let slots = (0..self.nslots).filter_map(|s| self.mob(self.slots[s]).filter(|&k| self.alive(k))).map(|k| (self.mobs[k].key, self.mobs[k].w.at(), self.mobs[k].size));
        let mut view = [0f32; TERRAIN];
        terrain(ground(), at, foe(slots, p.c.victim, at), self.lo.range(p), &mut view);
        for v in view {
            put(row, v as f64);
        }
        self.lo.observe(p, t, &mut row[TERRAIN_END..]);
        let up = (0..self.nslots).filter_map(|s| self.mob(self.slots[s])).filter(|&k| self.alive(k));
        let near = up.clone().find(|&k| self.mobs[k].key == p.c.victim).or_else(|| up.min_by_key(|&k| cheb(self.mobs[k].w.at(), at)));
        self.lo.build(p, t, near.map(|k| (self.mobs[k].id, &self.mobs[k].soft.lv)), &mut row[TERRAIN_END + loadout::COLS..]);
        c = OBS;
        let mut put = |row: &mut [f32], v: f64| {
            row[c] = v as f32;
            c += 1;
        };
        put(row, self.goal_now() as f64 / 1000.0);
        put(row, p.hp as f64 / 1000.0);
    }

    /// env_reset: the episode's first row and masks.
    pub fn reset(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.begin(2);
        self.observe(row);
        self.masks(mask);
        let mut out = Out::default();
        (out.info[17], out.info[21]) = (self.start as f32, self.drawn as f32);
        out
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
        (out.info[17], out.info[21]) = (self.start as f32, self.drawn as f32);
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
