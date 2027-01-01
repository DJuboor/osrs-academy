//! The God Wars generals past Graardor (platform.rl.Boss's boss_zilyana, boss_kreearra and boss_kril, the `boss_gwd`
//! space) as a batch of fights: one player in the general's 2009 kit (the melee kit for Commander Zilyana, with a super
//! antipoison for K'ril Tsutsaroth; the ranged kit for Kree'arra: a rune crossbow with diamond bolts (e) and a dark bow
//! for Descent of Darkness) against the general and its three bodyguards in a copy of the chamber of the player's own,
//! each run by its own AI as boss.rs has Graardor's: aggression, idle walks, deaths and respawns, the chamber's other
//! spawns; the generals' own swings (GWDZilyanaSwingHandler: melee 7 in 10, else magic at every player within three
//! tiles of her; GWDKreeArraSwingHandler: two melee hits up close half the time, else ranged or magic at the chamber,
//! his hits capped as his sendImpact caps them, protect from missiles taking his ranged whole, the ranged knocking a
//! target back a tile 8 times in 10; GWDTsutsarothSwingHandler: melee that poisons, magic 4 in 10, and a melee slam 1
//! in 10 through protect from melee that drains prayer by half its damage) and the bodyguards' melee, magic and ranged.
//! One fight a record, stepped a tick a call.
//!
//! Each general's ground is its chamber's copy's (<key>_data.txt's `chamber` lines, from the chamber's south-west
//! corner); coordinates here are from that corner.

use crate::data::{data, Item, ATT, DEF, HP, MAG, PRAY, RNG, STR};
use crate::duel::{Pool, Slot, P_EAGLE_EYE, P_MAGIC, P_MELEE, P_MISSILES, P_PIETY, VIAL};
use crate::formulas::{chance, Rolls, LONG_RANGE};
use crate::path::{border, cheb, clipped, dumb, euclid, standing_in, walk, Combat, Ground, Walker, E, N, NE, NW, S, SE, SW, W, WALLS};
use crate::pvm::per;
use crate::rng::{mix, JavaRandom};
use crate::titan::{Titan, WHO};
use std::sync::{Mutex, OnceLock};

/// the most NPCs a chamber holds (K'ril's: him, his three and the chamber's other spawn)
pub const NPCS: usize = 5;
/// the heads: attack 3, target 5, prayer 5, boost 3, potion 9, food 4, move 5
pub const HEADS: [usize; 7] = [3, 5, 5, 3, 9, 4, 5];
pub const MASKS: usize = 34;
/// general 9, self 54, npcs 4 x 17, events 7; privileged 8
pub const OBS: usize = 138;
pub const ROW: usize = OBS + 8;
/// info: dealt (the boss), taken, success, died, reset, steps, ticks, return, minion kills (the fight's), timeout, boss
/// left, dealt the boss (the fight's), taken (the fight's), food used, doses used, hitpoints left, prayed right, the
/// step's prayer correctness, dealt the bodyguards (the step's); the fight's damage at the player by source (Boss's
/// taken_by): the boss's melee (K'ril's slam with it), ranged and magic, the melee, magic and ranged bodyguard's
pub const INFO: usize = 25;
pub const BUDGET: i32 = 1000;
const KILL: f64 = 1.0;
const DEATH: f64 = -1.0;
const DAMAGE: f64 = 0.25;
const SUPPLY: f64 = -0.005;
const TIME: f64 = -0.0002;
const WHIP: i32 = 4151;
const DEFENDER: i32 = 8850;
const BGS: i32 = 11696;
const RCB: i32 = 9185;
const BOLTS: i32 = 9243;
/// a dragonfire shield (crate::formulas::dragonfire its charge)
const DFS: i32 = 11283;
const DARK_BOW: i32 = 11235;
const ARROWS: i32 = 11212;
const SHARK: i32 = 385;
const MANTA: i32 = 391;
const KARAMBWAN: i32 = 3144;
/// the potion head's kinds (super attack, strength, defence, prayer potion, Saradomin brew, super restore, ranging
/// potion, super antipoison), 4 doses to 1
const POTIONS: [[i32; 4]; 8] = [[2436, 145, 147, 149], [2440, 157, 159, 161], [2442, 163, 165, 167], [2434, 139, 141, 143], [6685, 6687, 6689, 6691], [3024, 3026, 3028, 3030],
    [2444, 169, 171, 173], [2448, 181, 183, 185]];
/// the overheads in the prayer head's order: protect from magic, missiles, melee
const OVERHEADS: [u8; 3] = [P_MAGIC, P_MISSILES, P_MELEE];
/// a super antipoison's immunity (6 minutes)
const IMMUNITY: i32 = 600;

/// A 2009 kit (Boss.Kit): what it wears, carries and clicks.
#[derive(Debug)]
pub struct Kit {
    pub ranged: bool,
    /// the main attack's set (its weapon first) and the special's (its weapon first)
    pub main: &'static [i32],
    pub special: &'static [i32],
    pub spec_cost: i32,
    pub boost: u8,
    /// each potion kind's 4-dose potions
    pub potions: [i32; 8],
    pub foods: i32,
    pub combos: i32,
    /// worn by slot (the ammunition's count with it)
    pub worn: [(i32, i32); 14],
    /// carried past the special's weapon, before the potions
    pub packed: &'static [(i32, i32)],
    /// the character's levels (data::ATT..MAG): the 99s, or a tier's (Boss.KITS, crate::kits)
    pub levels: [i32; 7],
}

pub const MELEE_WORN: [(i32, i32); 14] = [(10828, 1), (6570, 1), (6585, 1), (WHIP, 1), (11724, 1), (DEFENDER, 1), (0, 0), (11726, 1), (0, 0), (7462, 1), (11732, 1), (0, 0), (6737, 1), (0, 0)];
/// Zilyana's: the melee kit (Boss.SARADOMIN).
pub static SARADOMIN: Kit = Kit { ranged: false, main: &[WHIP, DEFENDER], special: &[BGS], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 0], foods: 10, combos: 3,
    worn: MELEE_WORN, packed: &[], levels: [99; 7] };
/// K'ril's: the melee kit with a super antipoison in a shark's place (Boss.ZAMORAK).
pub static ZAMORAK: Kit = Kit { ranged: false, main: &[WHIP, DEFENDER], special: &[BGS], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 1], foods: 9, combos: 3,
    worn: MELEE_WORN, packed: &[], levels: [99; 7] };
/// Kree'arra's: the rune crossbow with diamond bolts (e) and a dragonfire shield, the dark bow and dragon arrows for its
/// special (Boss.ARMADYL).
pub static ARMADYL: Kit = Kit { ranged: true, main: &[RCB, BOLTS, DFS], special: &[DARK_BOW, ARROWS], spec_cost: 55, boost: P_EAGLE_EYE, potions: [0, 0, 1, 5, 3, 2, 1, 0], foods: 10,
    combos: 3, worn: [(11718, 1), (10499, 1), (6585, 1), (RCB, 1), (11720, 1), (DFS, 1), (0, 0), (11722, 1), (0, 0), (7462, 1), (2577, 1), (0, 0), (6733, 1), (BOLTS, 300)],
    packed: &[(ARROWS, 60)], levels: [99; 7] };

/// One general's fight (Boss.General): its chamber's NPCs, places, kit and ground.
#[derive(Debug)]
pub struct Gen {
    pub key: &'static str,
    /// its place in the `general` entry (General Graardor, Commander Zilyana, Kree'arra, K'ril Tsutsaroth)
    pub index: usize,
    pub boss: i32,
    /// the chamber's NPCs in the order the world makes and ticks them: the boss, its bodyguards as its init makes them
    /// (its id + 1, + 3, + 5), the chamber's other spawns
    pub ids: &'static [i32],
    pub spawn: &'static [(i32, i32)],
    /// the observation's NPCs (the boss, the melee, magic and ranged bodyguard) as places in `ids`
    pub slots: [usize; 4],
    pub start: (i32, i32),
    /// the chamber's north-east corner from its south-west one, and the south-west one's absolute tile
    pub chamber: (i32, i32),
    pub corner: (i32, i32),
    /// the boss's styles (melee, ranged, magic) and whether melee reaches it
    pub styles: [bool; 3],
    pub meleeable: bool,
    /// the boss focuses one target (GodwarsBossNPC's targetFocus: its onImpact turns on whoever hit it once its attack is long due)
    pub focus: bool,
    pub kit: &'static Kit,
}

pub static ZILYANA: Gen = Gen { key: "zilyana", index: 1, boss: 6247, ids: &[6247, 6248, 6250, 6252], spawn: &[(5, 7), (9, 9), (12, 10), (6, 2)], slots: [0, 1, 2, 3],
    start: (16, 7), chamber: (18, 18), corner: (2889, 5258), styles: [true, false, true], meleeable: true, focus: false, kit: &SARADOMIN };
pub static KREEARRA: Gen = Gen { key: "kreearra", index: 2, boss: 6222, ids: &[6222, 6223, 6225, 6227], spawn: &[(7, 5), (4, 2), (13, 3), (10, 6)], slots: [0, 3, 1, 2],
    start: (15, 2), chamber: (18, 12), corner: (2824, 5296), styles: [true, true, true], meleeable: false, focus: false, kit: &ARMADYL };
pub static KRIL: Gen = Gen { key: "kril", index: 3, boss: 6203, ids: &[6203, 6204, 6206, 6208, 6205], spawn: &[(6, 4), (9, 7), (1, 9), (2, 2), (15, 11)], slots: [0, 1, 3, 2],
    start: (7, 11), chamber: (18, 13), corner: (2918, 5318), styles: [true, false, true], meleeable: true, focus: true, kit: &ZAMORAK };
pub static GENERALS: [&Gen; 3] = [&ZILYANA, &KREEARRA, &KRIL];

/// A general by its key.
pub fn general(key: &str) -> Option<&'static Gen> {
    GENERALS.iter().copied().find(|g| g.key == key)
}

/// Each general's data file (<key>_data.txt): its chamber's ground, its kit's items, its F lines.
pub fn text(g: &Gen) -> &'static str {
    match g.index {
        1 => include_str!("../tests/golden/zilyana_data.txt"),
        2 => include_str!("../tests/golden/kreearra_data.txt"),
        _ => include_str!("../tests/golden/kril_data.txt"),
    }
}

/// The chamber's clip and projectile flags from its corner, -48..48 by -40..56.
pub fn ground(g: &Gen) -> &'static Ground {
    static G: [OnceLock<Ground>; 3] = [OnceLock::new(), OnceLock::new(), OnceLock::new()];
    G[g.index - 1].get_or_init(|| {
        let mut gr = Ground::read(text(g), "chamber", -48, 48, -40, 56);
        gr.align = (g.corner.0 % 8, g.corner.1 % 8);
        gr
    })
}

/// An NPC's death sequence in ticks (DeathTask: its death animation's length; the data file's `death` lines).
fn death_ticks(g: &Gen, id: i32) -> i32 {
    static D: [OnceLock<Vec<(i32, i32)>>; 3] = [OnceLock::new(), OnceLock::new(), OnceLock::new()];
    let v = D[g.index - 1].get_or_init(|| text(g).lines().filter(|l| l.starts_with("death ")).map(|l| {
        let t: Vec<i32> = l.split_whitespace().skip(1).map(|x| x.parse().unwrap()).collect();
        (t[0], t[1])
    }).collect());
    v.iter().find(|x| x.0 == id).map_or(6, |x| x.1)
}

/// The kits' items the duel's tables leave out (their data files' `item` lines).
fn it(id: i32) -> &'static Item {
    static MORE: OnceLock<Vec<Item>> = OnceLock::new();
    let d = data().item(id);
    if d.id == id {
        return d;
    }
    MORE.get_or_init(|| {
        let mut v: Vec<Item> = Vec::new();
        for g in GENERALS {
            for line in text(g).lines().filter(|l| l.starts_with("item ")) {
                let t: Vec<&str> = line.split_whitespace().collect();
                let n = |k: usize| -> i32 { t[k].parse().unwrap() };
                let mut it = Item { id: n(1), slot: n(2), speed: n(3), two_handed: n(4) == 1, stackable: n(5) == 1, style0: n(6), bonus0: n(7), ammo_slot: n(8), wtype: n(9), drop_ammo: n(10) == 1,
                    kind: -1, poison: -1, set: -1, piece: -1, ..Default::default() };
                for k in 0..15 {
                    it.bonus[k] = n(20 + k);
                }
                v.push(it);
            }
        }
        v
    }).iter().find(|x| x.id == id).unwrap_or(d)
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}

/// A chamber NPC (GodwarsBossNPC, GodWarsMinionNPC, a plain NPC of the spawns).
#[derive(Clone, Copy, Debug)]
pub struct Mob {
    pub id: i32,
    pub size: i32,
    pub hp: i32,
    pub max: i32,
    /// levels as drained (a godsword's special) and as trained, data::ATT..MAG
    pub lv: [i32; 7],
    pub fixed: [i32; 7],
    pub w: Walker,
    pub c: Combat,
    pub spawn: (i32, i32),
    pub walk_radius: i32,
    pub next_walk: i32,
    pub aggressive: bool,
    /// the tick its respawn comes (it is gone till then), and whether it is waiting for it
    pub respawn: i32,
    pub respawning: bool,
    /// the tick its hitpoints reached 0 (its death sequence runs), -1 alive
    pub died: i32,
    pub restore: i32,
    /// its last swing at the player: tick, style (0 melee, 1 ranged, 2 magic), tick it lands, damage, the most it could do; tick -1 none
    pub swing: [i32; 5],
    pub next_cry: i32,
    /// the player has swung at it (its combat-attacker)
    pub attacker: bool,
    /// the tick its combat-time runs out after (the player's last swing at it + 16: inCombat while the tick is at most this)
    pub combat_until: i32,
    pub teleport: bool,
    pub timeout_max: i32,
    /// its last swing went through protection prayers (K'ril's slam)
    pub through: bool,
    /// R39: its combat-attacker is the titan (its last swing at it came after the player's)
    pub by_titan: bool,
}

/// The player in the general's kit, as the engine holds what this fight reaches of it.
#[derive(Clone, Copy, Debug)]
pub struct Player {
    pub fixed: [i32; 7],
    pub dynamic: [i32; 7],
    pub hp: i32,
    pub prayer_points: f64,
    pub equip: [Slot; 14],
    pub inv: [Slot; 28],
    pub bonus: [i32; 15],
    pub style: i32,
    pub bonus_type: i32,
    pub speed: i32,
    pub prayers: [u8; 8],
    pub nprayers: usize,
    pub prayer_ticks: i32,
    pub next_eat: i32,
    pub next_consume: i32,
    pub next_drink: i32,
    pub spec_energy: i32,
    pub spec_on: bool,
    pub w: Walker,
    pub c: Combat,
    pub current: u8,
    pub walk_on: bool,
    pub walk_gen: u32,
    pub walk_to: (i32, i32),
    pub walk_interact: Option<(i32, i32)>,
    pub walk_truncated: bool,
    pub stall_at: Option<(i32, i32)>,
    pub stall: i32,
    pub restore: i32,
    pub spec_restore: i32,
    pub lock_until: i32,
    pub dead: bool,
    /// R43: its Summoning level now and its static (a fresh account's 1; 99 with a familiar), restored by a super restore
    pub summoning: i32,
    pub summoning_max: i32,
    /// the poison timer: its severity (0 none), the tick it runs next (-1: registered, its first run set at the next timers' turn)
    pub poison: i32,
    pub poison_next: i32,
    /// the antipoison's immunity timer: its ticks left (0 none), the tick it runs next (-1: as the poison's)
    pub immune: i32,
    pub immune_next: i32,
    /// a knock-back's tile, taken at the next walking update
    pub teleport: Option<(i32, i32)>,
    /// R10: the account's own kit its heads read (its food, its potions' variants), none for a kit's fixture
    pub own: Option<&'static crate::kits::Own>,
    /// R10: an overload's run (Overload.Active): 1 registered this tick, 2 running from `ov_next`; its runs, hits and the
    /// hitpoints they took
    pub ov: u8,
    pub ov_next: i32,
    pub ov_elapsed: i32,
    pub ov_hits: i32,
    pub ov_dealt: i32,
}

#[derive(Clone, Copy, Debug)]
pub enum Pulse {
    Combat(u8),
    Walk(u32),
    Item(u8, i32, u8),
    Hit(u8),
    Death(u8, i32),
    /// R39: the titan's follow (Familiar.startFollowing's MovementPulse)
    Follow,
}

#[derive(Clone, Copy, Debug)]
pub enum Packet {
    Item(u8, i32, u8),
    Walk(i32, i32),
}

/// A hit in flight: by whom, at whom (0 the player, an NPC's place + 1), what it lands and the second hit with it (-1
/// none), its style; a knock-back rolled as it is seen land (Kree'arra's ranged); `plain`: a second arrow, which lands a
/// tick after the first with nothing else.
#[derive(Clone, Copy, Debug, Default)]
pub struct Hit {
    pub live: bool,
    pub by: u8,
    pub at: u8,
    pub delay: i32,
    pub passed: i32,
    pub impact: bool,
    pub est: i32,
    pub second: i32,
    pub style: i32,
    pub knock: bool,
    pub plain: bool,
    /// a special of more than one hit: its `n` hits `ests` land in turn, then each of its `states` battle states' onImpact
    /// (pvm::Hit's); 0 a plain hit (`est`)
    pub n: u8,
    pub states: u8,
    pub ests: [i32; 4],
    /// a shot's enchanted bolt (crate::formulas::bolt_of)
    pub bolt: u8,
}

#[derive(Clone, Copy, Debug)]
pub struct Cfg {
    /// env_reset's attack_speed (the world's player_attack_speed otherwise)
    pub attack_speed: f64,
    /// a curriculum's start (env_reset's `boss`): the boss's hitpoints as a share, which bodyguards stand (melee, magic,
    /// ranged), each hit at the player scaled (1: as rolled)
    pub boss_hp: f64,
    pub guards: [bool; 3],
    pub hit_scale: f64,
    /// a drill's start (the kernel's own): the player's hitpoints and prayer as a share of its own taken off (0: full)
    pub hp: f64,
    pub prayer: f64,
    /// the world's bolt_effects dial: an enchanted bolt's effect against a monster as if rolled this many times
    pub bolt_effects: f64,
    /// a trip's (rl/kernel/src/seat.rs): the boss dies as a bodyguard does and stands again this many ticks after his
    /// death sequence (his npc_configs respawn delay), his dead bodyguards with him; 0: a single fight's, which ends at
    /// his death
    pub boss_respawn: i32,
    /// env_reset's boss_kit (R29): one of the general's other kits ([KITS]) in place of its own
    pub kit: Option<&'static Kit>,
    /// R10: an account's own kit (crate::kits::Own, Boss.own): `kit` its heads' kit ([own_kit]), the pack as its fixture
    /// lays it out, the food and potion variants its heads take
    pub own: Option<&'static crate::kits::Own>,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { attack_speed: 1.0, boss_hp: 1.0, guards: [true; 3], hit_scale: 1.0, hp: 0.0, prayer: 0.0, bolt_effects: 1.0, boss_respawn: 0, kit: None, own: None }
    }
}

/// One chamber's fight.
#[derive(Clone, Debug)]
pub struct Fight {
    /// Only allocated for replay export, like Graardor.
    tape: Option<Box<crate::tape::Tape>>,
    pub g: &'static Gen,
    pub p: Player,
    pub mobs: [Mob; NPCS],
    pub n: usize,
    /// the chamber NPCs a curriculum's start took out (by place in `mobs`)
    pub gone: [bool; NPCS],
    pub tick: i32,
    pub r: JavaRandom,
    pub m: JavaRandom,
    pub q: crate::duel::Line<Pulse, 64>,
    pub packets: crate::duel::Line<Packet, 8>,
    pub hits: [Hit; 32],
    pub cfg: Cfg,
    /// R43: the seat's gear draw's kit (crate::kits::proper_gwd), in place of the cfg's
    pub drawn: Option<&'static Kit>,
    pub steps: i32,
    pub ticks: i32,
    pub done: bool,
    pub returned: f64,
    /// hitpoints each of the observation's four NPCs had at the last step
    pub hp: [i32; 4],
    pub dealt_boss: i32,
    pub taken_all: i32,
    pub minion_kills: i32,
    pub food: i32,
    pub doses: i32,
    pub ate_all: i32,
    pub drank_all: i32,
    pub respec: bool,
    pub reattack: i32,
    pub since: i32,
    pub prayed: [f64; 3],
    pub taken: i32,
    pub last_hp: i32,
    pub ev: [f64; 7],
    /// the fight's damage at the player by source: the boss's melee, ranged, magic, each bodyguard's (melee, magic, ranged)
    pub taken_by: [i32; 6],
    /// R43: the step's prayer correctness by the swing's style (melee, ranged, magic), each swing's max hit / 99, + met, - not
    pub prayed_by: [f64; 3],
    pub inc: [(i32, i32, i32); 16],
    pub ninc: usize,
    /// each of `inc`'s swings' swinger (its place in `mobs`), max hit and whether it goes through protection prayers
    /// (Boss.Swing's: the seat's incoming columns)
    pub inc_src: [(i32, i32, bool); 16],
    /// a seat's restock: the door its teleport lands on with the next tick
    pub door: Option<(i32, i32)>,
    /// R39: the steel titan fighting beside the player (crate::titan), and whether it died since the seat last looked
    pub titan: Option<Titan>,
    pub titan_died: bool,
    /// the player's combat-attacker (the last NPC to swing at it: its place + 1, -1 none) and the tick its combat-time
    /// ends (Entity.inCombat: ten seconds after that swing)
    pub p_attacker: i32,
    pub p_combat_until: i32,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Out {
    pub reward: f64,
    pub terminated: bool,
    pub truncated: bool,
    pub info: [f32; INFO],
}

/// Skills.updateLevel(skill, amount, maximum) on a level: what is left of the amount past the maximum.
fn update(level: &mut i32, amount: i32, maximum: i32) -> i32 {
    if amount > 0 && *level > maximum {
        return -amount;
    }
    let left = *level + amount - maximum;
    let l = *level + amount;
    *level = if l < 0 { 0 } else if (amount < 0 && l < maximum) || (amount > 0 && l > maximum) { maximum } else { l };
    left
}

impl Mob {
    fn new(g: &Gen, k: usize, cfg: &Cfg) -> Mob {
        let id = g.ids[k];
        let named = k < 4;
        let (size, hp, lv) = if named { let d = data().npc(id); (d.size, d.hp, d.levels) } else { (1, 10, [1; 7]) };
        let mut m = Mob { id, size, hp, max: hp, lv, fixed: lv, w: Walker::new(g.spawn[k].0, g.spawn[k].1), c: Combat::default(), spawn: g.spawn[k], walk_radius: if k == 0 { 28 } else { 11 },
            next_walk: 0, aggressive: named, respawn: -1, respawning: false, died: -1, restore: -1, swing: [-1, 0, 0, 0, 0], next_cry: 0, attacker: false, combat_until: -1, teleport: false,
            timeout_max: if k == 0 { 2 } else { 10 }, through: false, by_titan: false };
        if k == 0 && cfg.boss_hp < 1.0 {
            m.hp = ((cfg.boss_hp * hp as f64).round() as i32).max(1);
        }
        m
    }
    fn up(&self, tick: i32) -> bool {
        self.died < 0 && self.respawn <= tick && self.hp > 0
    }
    /// The monster's rolls by its levels now (drained levels in).
    fn accuracy(&self, style: i32) -> i32 {
        let d = data().npc(self.id);
        match style {
            2 => (self.lv[MAG] + 9) * (d.bonus[3] + 64),
            1 => (self.lv[RNG] + 9) * (d.bonus[d.bonus_type as usize] + 64),
            _ => (self.lv[ATT] + 9) * (d.bonus[d.bonus_type as usize] + 64),
        }
    }
    /// Its defence against the player's swing of `style` in attack bonus `kind`.
    fn defence(&self, style: i32, kind: i32) -> i32 {
        let d = data().npc(self.id);
        if style == 2 { (self.lv[MAG] + 9) * (d.bonus[8] + 64) } else { (self.lv[DEF] + 9) * (d.bonus[kind as usize + 5] + 64) }
    }
    /// calculateHit by the style's handler (MagicSwingHandler's level formula for an NPC); `modifier` as the melee and
    /// ranged handlers take it.
    fn max_hit(&self, style: i32, modifier: f64) -> i32 {
        let d = data().npc(self.id);
        match style {
            2 => { let l = self.lv[MAG] as f64; let bo = d.bonus[13] as f64; 1 + ((14.0 + l + bo / 8.0 + l * bo * 0.016865) * 1.0) as i32 / 10 }
            1 => ((0.5 + ((self.lv[RNG] + 9) * (d.bonus[14] + 64)) as f64 / 640.0).floor() * modifier) as i32,
            _ => ((0.5 + ((self.lv[STR] + 9) * (d.bonus[11] + 64)) as f64 / 640.0).floor() * modifier) as i32,
        }
    }
}

/// Overload's boost: each combat level to 5 + 15% over its own where it is under that.
fn overload_boost(p: &mut Player) {
    for s in [ATT, STR, DEF, RNG, MAG] {
        let boosted = p.fixed[s] + 5 + (p.fixed[s] as f64 * 0.15) as i32;
        if p.dynamic[s] < boosted {
            p.dynamic[s] = boosted;
        }
    }
}

impl Player {
    /// The kit's fixture, or an own kit's: its pack as the account's fixture lays it out (R10).
    fn fixture(kit: &Kit, start: (i32, i32), own: Option<&'static crate::kits::Own>) -> Player {
        let mut p = Player::new(kit, start, own.is_none());
        if let Some(o) = own {
            p.inv = o.pack.map(|(id, n)| Slot { id, n });
            p.own = Some(o);
        }
        p
    }
    /// MaxCape: a Max cape worn (the Hitpoints cape's effects, R10).
    fn max_cape(&self) -> bool {
        self.equip[1].n > 0 && crate::pvm::MAX_CAPES.contains(&self.equip[1].id)
    }
    fn new(kit: &Kit, start: (i32, i32), packed: bool) -> Player {
        let mut p = Player { fixed: kit.levels, dynamic: kit.levels, hp: kit.levels[HP], prayer_points: kit.levels[PRAY] as f64, equip: [Slot::default(); 14], inv: [Slot::default(); 28], bonus: [0; 15], style: 0, bonus_type: 1, speed: 4,
            prayers: [0; 8], nprayers: 0, prayer_ticks: 0, next_eat: 0, next_consume: 0, next_drink: 0, spec_energy: 100, spec_on: false, w: Walker::new(start.0, start.1), c: Combat::default(),
            current: 0, walk_on: false, walk_gen: 0, walk_to: (0, 0), walk_interact: None, walk_truncated: false, stall_at: None, stall: 0, restore: 0, spec_restore: 0, lock_until: 0, dead: false, summoning: 1, summoning_max: 1,
            poison: 0, poison_next: -1, immune: 0, immune_next: -1, teleport: None, own: None, ov: 0, ov_next: 0, ov_elapsed: 0, ov_hits: 0, ov_dealt: 0 };
        for (k, &(id, n)) in kit.worn.iter().enumerate() {
            if id > 0 {
                p.equip[k] = Slot { id, n };
            }
        }
        let mut s = 0;
        let mut put = |p: &mut Player, id: i32, n: i32, stack: bool| {
            if stack {
                p.inv[s] = Slot { id, n };
                s += 1;
            } else {
                for _ in 0..n {
                    p.inv[s] = Slot { id, n: 1 };
                    s += 1;
                }
            }
        };
        if packed {
            put(&mut p, kit.special[0], 1, false);
            for &(id, n) in kit.packed {
                put(&mut p, id, n, true);
            }
            for k in 0..8 {
                put(&mut p, POTIONS[k][0], kit.potions[k], false);
            }
            put(&mut p, SHARK, kit.foods, false);
            put(&mut p, KARAMBWAN, kit.combos, false);
        }
        p.worn_changed(true);
        p
    }
    /// EquipmentContainer's listener: the worn bonuses (a dragonfire shield's charged defences), and with the weapon its
    /// first style, its speed and the bar off.
    fn worn_changed(&mut self, weapon: bool) {
        self.bonus = [0; 15];
        for s in self.equip.iter().filter(|s| s.n > 0) {
            for k in 0..15 {
                self.bonus[k] += it(s.id).bonus[k] + crate::formulas::dragonfire(s.id, k);
            }
        }
        if weapon {
            let w = self.equip[3];
            let d = it(w.id);
            self.speed = if w.n > 0 { d.speed } else { 4 };
            (self.style, self.bonus_type) = if w.n > 0 { (d.style0, d.bonus0) } else { (0, 2) };
            self.spec_on = false;
        }
    }
    pub fn rolls(&self) -> Rolls<'_> {
        Rolls { dynamic: self.dynamic, fixed: self.fixed, bonus: self.bonus, style: self.style, bonus_type: self.bonus_type, prayers: &self.prayers[..self.nprayers], dharok: if crate::formulas::barrows(&self.equip) == 1 { (self.fixed[HP] - self.hp).max(0) } else { 0 }, void_range: false, curse: [0.0; 7] }
    }
    fn praying(&self, pr: u8) -> bool {
        self.prayers[..self.nprayers].contains(&pr)
    }
    /// Prayer.toggle (the duel's).
    fn toggle(&mut self, pr: u8) {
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
    fn count(&self, id: i32) -> i32 {
        self.inv.iter().filter(|s| s.n > 0 && s.id == id).map(|s| s.n).sum()
    }
    fn has(&self, id: i32) -> bool {
        self.equip.iter().any(|s| s.n > 0 && s.id == id) || self.count(id) > 0
    }
    fn wears(&self, id: i32) -> bool {
        self.equip.iter().any(|s| s.n > 0 && s.id == id)
    }
    fn slot_of(&self, id: i32) -> Option<usize> {
        self.inv.iter().position(|s| s.n > 0 && s.id == id)
    }
    fn free_slots(&self) -> usize {
        self.inv.iter().filter(|s| s.n == 0).count()
    }
    fn doses(&self, k: usize) -> i32 {
        // Boss.kindDoses: an own kit's variants (R10)
        if let Some(o) = self.own {
            return o.drinks[k].iter().map(|g| g.iter().enumerate().map(|(d, &id)| self.count(id) * (4 - d as i32)).sum::<i32>()).sum();
        }
        let d: i32 = POTIONS[k].iter().enumerate().map(|(d, &id)| self.count(id) * (4 - d as i32)).sum();
        // Boss.drinks: a combat potion on the super attack's head (R43's floor)
        if k == 0 { d + crate::floor::combat_doses(|id| self.count(id)) } else { d }
    }
    /// Boss.edible: every food the food head eats (the kit's sharks, the floor's manta rays and crate::floor::EATS)
    fn fish(&self) -> i32 {
        self.count(SHARK) + self.count(MANTA) + crate::floor::eats_in(|id| self.count(id))
    }
    fn food(&self) -> i32 {
        self.fish() + self.count(KARAMBWAN)
    }
    fn all_doses(&self, kit: &Kit) -> i32 {
        (0..8).filter(|&k| kit.potions[k] > 0).map(|k| self.doses(k)).sum()
    }
    fn can_eat(&self, tick: i32) -> bool {
        self.next_consume < tick && self.next_eat < tick
    }
    fn can_combo(&self, tick: i32) -> bool {
        self.next_consume < tick
    }
    fn can_drink(&self, tick: i32) -> bool {
        self.next_consume < tick && self.next_drink < tick
    }
    fn stop_combat(&mut self) {
        self.c.running = false;
        self.c.victim = -1;
    }
    fn clear_pulse(&mut self) {
        match self.current {
            1 if self.c.running => self.stop_combat(),
            2 => self.walk_on = false,
            _ => {}
        }
        self.current = 0;
    }
    fn attacking(&self) -> bool {
        self.c.victim >= 0 && self.c.running
    }
    fn locked(&self, tick: i32) -> bool {
        self.lock_until > tick
    }
    fn spec_ok(&self, kit: &Kit) -> bool {
        self.spec_energy >= kit.spec_cost && kit.special.iter().all(|&id| self.has(id)) && (self.equip[5].n == 0 || self.equip[3].id == kit.special[0] || self.free_slots() > 0)
    }
    fn poisoned(&self) -> bool {
        self.poison > 0
    }
    /// core.api.applyPoison: nothing under the antipoison's immunity; a weaker poison than the one running is left out.
    fn apply_poison(&mut self, severity: i32) {
        if self.immune > 0 {
            return;
        }
        if self.poison > 0 {
            if self.poison <= severity {
                self.poison = severity;
            }
            return;
        }
        self.poison = severity;
        self.poison_next = -1;
    }
}

impl Fight {
    pub fn new(g: &'static Gen, rolls: i64, index: i64, cfg: Cfg) -> Fight {
        let seed = rolls.wrapping_mul(1_000_003).wrapping_add(index * 16);
        let n = g.ids.len();
        Fight { drawn: None, g, p: Player::fixture(cfg.own.map(|o| o.gwd).or(cfg.kit).unwrap_or(g.kit), g.start, cfg.own), mobs: std::array::from_fn(|k| Mob::new(g, k.min(n - 1), &cfg)), n, gone: [false; NPCS], tick: 1000, r: JavaRandom::new(mix(seed)),
            m: JavaRandom::new(mix(seed + 1)), q: crate::duel::Line::new(Pulse::Hit(0)), packets: crate::duel::Line::new(Packet::Walk(0, 0)), hits: [Hit::default(); 32], cfg, steps: 0, ticks: 0,
            done: false, returned: 0.0, hp: [0; 4], dealt_boss: 0, taken_all: 0, minion_kills: 0, food: 0, doses: 0, ate_all: 0, drank_all: 0, respec: false, reattack: -1, since: 0,
            prayed: [0.0; 3], taken: 0, last_hp: -1, ev: [0.0; 7], taken_by: [0; 6], prayed_by: [0.0; 3], inc: [(0, 0, 0); 16], ninc: 0, inc_src: [(0, 0, false); 16], door: None, titan: None, titan_died: false, p_attacker: -1, p_combat_until: -1, tape: None }
    }

    fn kit(&self) -> &'static Kit {
        self.p.own.map(|o| o.gwd).or(self.drawn).or(self.cfg.kit).unwrap_or(self.g.kit)
    }
    fn ground(&self) -> &'static Ground {
        ground(self.g)
    }
    /// Whether NPC `k` (a place in `mobs`) stands (Boss.alive).
    fn alive(&self, k: usize) -> bool {
        k < self.n && !self.gone[k] && self.mobs[k].up(self.tick)
    }
    fn place(&self, who: i32) -> ((i32, i32), i32) {
        if who == 0 { (self.p.w.at(), 1) } else if who == WHO { self.titan.map_or(((0, 0), 1), |t| (t.w.at(), t.size())) } else { let m = &self.mobs[who as usize - 1]; (m.w.at(), m.size) }
    }
    fn moving(&self, who: i32) -> bool {
        if who == 0 { self.p.w.moving } else if who == WHO { self.titan.is_some_and(|t| t.w.moving) } else { self.mobs[who as usize - 1].w.moving }
    }
    /// An entity's walker: the player's, the titan's, an NPC's.
    fn walker(&mut self, who: i32) -> &mut Walker {
        if who == 0 { &mut self.p.w } else if who == WHO { &mut self.titan.as_mut().expect("the titan").w } else { &mut self.mobs[who as usize - 1].w }
    }
    /// An entity's combat pulse.
    fn combat(&self, who: i32) -> Combat {
        if who == 0 { self.p.c } else if who == WHO { self.titan.map_or(Combat::default(), |t| t.c) } else { self.mobs[who as usize - 1].c }
    }
    /// R39: the titan stands (summoned, not dying).
    fn titan_up(&self) -> bool {
        self.titan.is_some_and(|t| t.up())
    }
    fn present(&self, k: usize) -> bool {
        k < self.n && !self.gone[k]
    }
    fn in_chamber(&self, at: (i32, i32)) -> bool {
        at.0 >= 0 && at.0 <= self.g.chamber.0 && at.1 >= 0 && at.1 <= self.g.chamber.1
    }
    /// The observation's slot (0 the boss, 1-3 the melee, magic and ranged bodyguard) of NPC `k`, or none.
    fn slot(&self, k: usize) -> Option<usize> {
        self.g.slots.iter().position(|&s| s == k)
    }

    // ---- an episode ----

    /// A chamber's reset and the fixture (a restart in place), its first observation after the step's tick.
    fn begin(&mut self) {
        let mut p = Player::fixture(self.kit(), self.g.start, self.p.own);
        (p.restore, p.spec_restore) = (self.p.restore, self.p.spec_restore);
        // R10: an overload's timer runs on into the next fight (the chamber's fall at 0 is no DeathTask: its ClearOnDeath)
        (p.ov, p.ov_next, p.ov_elapsed, p.ov_hits, p.ov_dealt) = (self.p.ov, self.p.ov_next, self.p.ov_elapsed, self.p.ov_hits, self.p.ov_dealt);
        (p.c.prev, p.c.interact, p.c.truncated) = (self.p.c.prev, self.p.c.interact, self.p.c.truncated);
        p.hp = (99.0 * (1.0 - self.cfg.hp)).round().max(1.0) as i32;
        p.prayer_points = (99.0 * (1.0 - self.cfg.prayer)).round();
        self.p = p;
        let g = self.g;
        self.mobs = std::array::from_fn(|k| Mob::new(g, k.min(self.n - 1), &self.cfg));
        self.gone = [false; NPCS];
        for j in 0..3 {
            self.gone[g.slots[j + 1]] = !self.cfg.guards[j];
        }
        self.q = crate::duel::Line::new(Pulse::Hit(0));
        self.packets = crate::duel::Line::new(Packet::Walk(0, 0));
        self.hits = [Hit::default(); 32];
        (self.titan, self.titan_died, self.p_attacker) = (None, false, -1);
        (self.steps, self.ticks, self.done, self.returned) = (0, 0, false, 0.0);
        (self.dealt_boss, self.taken_all, self.minion_kills, self.ate_all, self.drank_all) = (0, 0, 0, 0, 0);
        (self.respec, self.reattack, self.prayed, self.taken, self.taken_by, self.ninc) = (false, -1, [0.0; 3], 0, [0; 6], 0);
        self.last_hp = self.p.hp;
        self.ev = [0.0; 7];
        // the chamber's reset draws once an NPC it makes from the episode's generator before its first tick
        for _ in 0..self.n {
            self.r.next_int(10);
        }
    }

    fn first(&mut self) {
        for j in 0..4 {
            let k = self.g.slots[j];
            self.hp[j] = if self.present(k) { self.mobs[k].hp } else { 0 };
        }
        self.food = self.p.food();
        self.doses = self.p.all_doses(self.kit());
        self.since = self.tick;
        self.ev = [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0 / 8.0];
    }

    /// CombatPulse.attack by NPC `k` at the player.
    fn mob_attack(&mut self, k: usize) {
        self.mob_attack_at(k, 0);
    }

    /// CombatPulse.attack by NPC `k` at `who` (the player, or the titan: an NPC victim's walking queue reset).
    fn mob_attack_at(&mut self, k: usize, who: i32) {
        if self.mobs[k].c.victim == who && self.mobs[k].c.running {
            return;
        }
        if who == WHO {
            self.walker(WHO).reset();
        }
        let m = &mut self.mobs[k];
        m.c.victim = who;
        m.c.timeout = 0;
        if !m.c.running {
            m.c.running = true;
            m.w.reset();
            self.q.push(Pulse::Combat(k as u8 + 1));
        }
    }

    /// The player attacks NPC `k` (Entity.attack).
    fn attack(&mut self, k: usize) {
        let tick = self.tick;
        if self.p.locked(tick) {
            return;
        }
        let key = k as i32 + 1;
        if self.p.c.victim == key && self.p.attacking() {
            return;
        }
        self.mobs[k].w.reset();
        let p = &mut self.p;
        p.c.victim = key;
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

    fn can_melee(a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
        (0..sa).any(|i| {
            standing_in(a.0 - 1, a.1 + i, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + sa, a.1 + i, 1, 1, v.0, v.1, sv, sv)
                || standing_in(a.0 + i, a.1 - 1, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + i, a.1 + sa, 1, 1, v.0, v.1, sv, sv)
        })
    }

    /// CombatSwingHandler.canStepTowards.
    fn step_towards(&self, a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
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
        let g = self.ground();
        let mut ok = true;
        for _ in 0..euclid(next, ct) as i32 {
            next = (next.0 + dir.0, next.1 + dir.1);
            let f = |x: i32, y: i32| g.clip(x, y);
            // the last step is onto the victim's own tile: only a wall there stops the reach, not what the victim stands on
            let at = f(next.0, next.1) & if next == ct { WALLS } else { -1 };
            ok = match dir {
                (0, 1) => at & N == 0,
                (1, 0) => at & E == 0,
                (0, -1) => at & S == 0,
                (-1, 0) => at & W == 0,
                (sx, sy) => f(next.0 - sx, next.1) & (if sx > 0 { E } else { W }) == 0 && f(next.0, next.1 - sy) & (if sy > 0 { N } else { S }) == 0
                    && at & match (sx, sy) { (1, 1) => NE, (-1, 1) => NW, (1, -1) => SE, _ => SW } == 0,
            };
            if !ok {
                break;
            }
        }
        ok
    }

    /// MeleeSwingHandler.canSwing for `who` (0 the player, an NPC's place + 1) at its victim: 0 no, 1 from where it
    /// stands (its walking queue reset when `reset`), 2 while its victim moves.
    fn melee_can_swing(&mut self, who: i32, reset: bool) -> u8 {
        let ((me, size), moving, victim) = (self.place(who), self.moving(who), self.combat(who).victim);
        let (v, vs) = self.place(victim);
        let mut kind = 1;
        let mut good = Self::can_melee(me, size, v, vs);
        let victim_fights_me = self.combat(victim).victim == who;
        if !good && !victim_fights_me && self.moving(victim) && size == 1 {
            kind = 2;
            // canMelee at distance 2: centre to centre within 2 and both half-sizes (a big victim's centre is inside it)
            good = euclid((me.0 + (size >> 1), me.1 + (size >> 1)), (v.0 + (vs >> 1), v.1 + (vs >> 1))) <= (2 + (size >> 1) + (vs >> 1)) as f64;
        }
        if !clipped(self.ground(), me, size, v, vs, true) {
            return 0;
        }
        if !self.step_towards(me, size, v, vs) {
            return 0;
        }
        let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
        if me == v || inside {
            return 0;
        }
        if moving && euclid(me, v) <= 2.0 && good {
            return kind;
        } else if good {
            if kind == 1 && reset {
                self.walker(who).reset();
            }
            return kind;
        }
        0
    }

    /// RangeSwingHandler's and MagicSwingHandler's canSwing for `who` at its victim at `distance` (the reset when 1).
    fn far_can_swing(&mut self, who: i32, distance: i32) -> u8 {
        let ((me, size), victim) = (self.place(who), self.combat(who).victim);
        let (v, vs) = self.place(victim);
        if !clipped(self.ground(), me, size, v, vs, false) {
            return 0;
        }
        let reach = (size >> 1) + (vs >> 1) + distance;
        let centre = (me.0 + (size >> 1), me.1 + (size >> 1));
        let vc = (v.0 + (vs >> 1), v.1 + (vs >> 1));
        let mut kind = 1;
        let mut good = euclid(vc, centre) <= reach as f64;
        if self.moving(victim) && !good {
            good = euclid(vc, centre) <= (reach + 1) as f64;
            kind = 2;
        }
        let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
        if good && !inside {
            if kind == 1 {
                self.walker(who).reset();
            }
            return kind;
        }
        0
    }

    /// The player's main canSwing: melee, or the ranged weapon's reach (7, the long-range style's 9, a dark bow's 10).
    fn player_can_swing(&mut self) -> u8 {
        if !self.ranged_in_hand() {
            return self.melee_can_swing(0, true);
        }
        let w = it(self.p.equip[3].id);
        let distance = if w.wtype == 2 { 10 } else if self.p.style == LONG_RANGE { 9 } else { 7 };
        self.far_can_swing(0, distance)
    }

    /// NPC `k`'s canSwing at the player: the boss's by its handler, a bodyguard's by its style.
    fn mob_can_swing(&mut self, k: usize) -> u8 {
        let who = k as i32 + 1;
        if k == 0 {
            return match self.g.index {
                // Zilyana: her melee's
                1 => self.melee_can_swing(who, true),
                // Kree'arra: RangeSwingHandler's
                2 => self.far_can_swing(who, 7),
                // K'ril: his melee's, else his magic's from where he stands with the player in his chamber, walking in
                // for his melee as he swings (2)
                _ => {
                    let melee = self.melee_can_swing(who, true);
                    let at = self.p.w.at();
                    // (a Player victim's only: the titan he reaches by his melee)
                    if melee != 1 && self.mobs[k].c.victim == 0 && self.in_chamber(at) && self.far_can_swing(who, 10) == 1 {
                        return 2;
                    }
                    melee
                }
            };
        }
        match data().npc(self.mobs[k].id).style {
            2 => self.far_can_swing(who, 10),
            1 => self.far_can_swing(who, 7),
            _ => self.melee_can_swing(who, true),
        }
    }

    fn send(&mut self, by: u8, at: u8, delay: i32, est: i32, second: i32, style: i32, knock: bool, plain: bool) -> usize {
        if let Some(t) = self.tape.as_deref_mut() {
            // A second hit scheduled for the next tick belongs to the original swing.
            if !plain {
                t.swing(by as usize, at as i32, style, -1, false, if by == 0 { self.p.equip[3].id } else { -1 });
            }
        }
        let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
        self.hits[slot] = Hit { live: true, by, at, delay: delay - 1, passed: 0, impact: false, est, second, style, knock, plain, n: 0, states: 1, ests: [0; 4], bolt: 0 };
        self.q.push(Pulse::Hit(slot as u8));
        slot
    }

    /// Boss.swung's prayer correctness: a swing at the player into the step's and the fight's.
    fn account(&mut self, prayed: bool, most: i32, style: usize) {
        let w = most as f64 / 99.0;
        self.prayed_by[style] += if prayed { w } else { -w };
        self.prayed[0] += if prayed { w } else { -w };
        if prayed {
            self.prayed[1] += w;
        }
        self.prayed[2] += w;
    }

    /// The player's defence against an NPC swing of `style` (its attack style's bonus type).
    fn player_defence(&self, k: usize, style: i32) -> i32 {
        let d = data().npc(self.mobs[k].id);
        // a steel titan out: 15% on its melee
        let fam = if self.titan.is_some() { crate::titan::SUMMONER_DEFENCE } else { 1.0 };
        match style {
            2 => self.p.rolls().magic_defence(),
            1 => self.p.rolls().defence(d.bonus_type),
            _ => self.p.rolls().defence_by(d.bonus_type, fam),
        }
    }

    /// A monster's swing's accuracy roll at the player in `style`.
    fn lands(&mut self, k: usize, style: i32) -> bool {
        let (a, d) = (self.mobs[k].accuracy(style), self.player_defence(k, style));
        self.m.next_double() < chance(a, d, 1.0)
    }

    /// CombatSwingHandler.adjustBattleState's getFormattedHit at the player: the overhead (none through a slam), the
    /// hitpoints left.
    fn formatted(&self, hit: i32, style: i32, through: bool) -> i32 {
        let mut hit = hit;
        if hit > 0 && !through && self.p.praying(OVERHEADS[2 - style as usize]) {
            hit = 0;
        }
        if hit > self.p.hp && hit >= 1 {
            hit = self.p.hp;
        }
        hit
    }

    /// NPC `k`'s swing at the player (CombatPulse.swing: the handler's swing, adjustBattleState, Boss.swung).
    fn mob_swing(&mut self, k: usize) -> bool {
        if self.mobs[k].c.victim == WHO {
            return self.mob_swing_titan(k);
        }
        let tick = self.tick;
        let m = self.mobs[k];
        let (at, _) = self.place(0);
        let dist = euclid(m.w.at(), at);
        // what went out: style, delay, the hit and the second one (-1 none), a knock-back to roll as it is seen land,
        // through protection prayers, the most it could do
        let (style, delay, hit, second, knock, through, most);
        if k == 0 {
            match self.g.index {
                1 => {
                    // GWDZilyanaSwingHandler: melee 7 in 10, else magic at every player within 3 of her centre in her chamber
                    if self.r.next_int(10) < 7 {
                        let mut h = 0;
                        if self.lands(k, 0) {
                            h = self.r.random(m.max_hit(0, 1.0) + 1);
                        }
                        (style, hit) = (0, self.formatted(h, 0, false));
                    } else {
                        let c = (m.w.x + (m.size >> 1), m.w.y + (m.size >> 1));
                        let reached = euclid(at, c) <= ((m.size >> 1) + 2) as f64 && self.in_chamber(at);
                        let mut h = -1;
                        if reached {
                            if self.lands(k, 2) {
                                h = self.r.random(m.max_hit(2, 1.0) + 1);
                            }
                            h = self.formatted(h, 2, false);
                        }
                        (style, hit) = (2, h);
                    }
                    (delay, second, knock, through, most) = (1, -1, false, false, m.max_hit(style, 1.0));
                }
                2 => {
                    // GWDKreeArraSwingHandler: up close (his half-size, one more out of combat) two melee hits half the time
                    let c = (m.w.x + (m.size >> 1), m.w.y + (m.size >> 1));
                    let close = (m.size >> 1) + if m.combat_until >= tick { 0 } else { 1 };
                    if euclid(at, c) <= close as f64 && self.r.next_bool() {
                        let max = m.max_hit(0, 1.0);
                        let mut h = 0;
                        if self.lands(k, 0) {
                            h = self.r.random(max + 1);
                        }
                        let mut h2 = 0;
                        if self.lands(k, 0) {
                            h2 = self.r.random(max + 1);
                        }
                        // sendImpact's cap (26) on the first; the overhead on both
                        if h > 26 {
                            h = self.r.random(17);
                        }
                        (style, delay, hit, second, knock, through, most) = (0, 1, self.formatted(h, 0, false), self.formatted(h2, 0, false), false, false, max.min(26));
                    } else {
                        let d = 1 + (dist * 0.3).ceil() as i32;
                        let mut h = 0;
                        let s = if self.in_chamber(at) {
                            let s = if self.r.next_int(10) < 3 { 2 } else { 1 };
                            if self.lands(k, s) {
                                h = self.r.random(if s == 1 { 71 } else { m.max_hit(2, 1.0) } + 1);
                            }
                            // sendImpact: the magic capped at 21 (rolled again below 11), the ranged taken whole by protect from missiles
                            if s == 2 && h > 21 {
                                h = self.r.random(12);
                            }
                            if s == 1 && self.p.praying(P_MISSILES) {
                                h = 0;
                            }
                            h = self.formatted(h, s, false);
                            s
                        } else {
                            1
                        };
                        (style, delay, hit, second, knock, through, most) = (s, d, h, -1, s == 1 && self.in_chamber(at), false, m.max_hit(s, 1.0).min(if s == 1 { 71 } else { 21 }));
                    }
                }
                _ => {
                    // GWDTsutsarothSwingHandler: magic 4 in 10; melee out of reach an idle turn; a melee slam 1 in 10 through
                    // protect from melee, draining prayer by half its damage; his melee poisons
                    let magic = self.r.next_int(10) < 4;
                    if !magic && self.melee_can_swing(k as i32 + 1, false) != 1 {
                        self.mobs[k].c.next_attack = tick + data().npc(m.id).speed;
                        return false;
                    }
                    let s = if magic { 2 } else { 0 };
                    let special = !magic && self.r.next_int(10) == 0 && self.p.praying(P_MELEE);
                    let mut h = 0;
                    if self.lands(k, s) {
                        h = self.r.random(m.max_hit(s, if special { 1.08 } else { 1.0 }) + 1);
                        if s == 0 {
                            self.p.apply_poison(80);
                        }
                        if special {
                            self.p.prayer_points = (self.p.prayer_points - h as f64 / 2.0).max(0.0);
                        }
                    }
                    let d = if magic { 1 + (dist * 0.3).ceil() as i32 } else { 1 };
                    (style, delay, hit, second, knock, through, most) = (s, d, self.formatted(h, s, special), -1, false, special, (m.max_hit(s, 1.0) as f64 * if special { 1.08 } else { 1.0 }) as i32);
                }
            }
        } else {
            match data().npc(m.id).style {
                2 => {
                    let max = m.max_hit(2, 1.0);
                    let h = if self.lands(k, 2) { self.r.random(max) } else { -1 };
                    (style, delay, hit, second, knock, through, most) = (2, 2 + (dist * 0.5).ceil() as i32, self.formatted(h, 2, false), -1, false, false, max);
                }
                1 => {
                    let mut h = 0;
                    if self.lands(k, 1) {
                        h = self.r.random(m.max_hit(1, 1.0) + 1);
                    }
                    (style, delay, hit, second, knock, through, most) = (1, 1 + (dist * 0.3).ceil() as i32, self.formatted(h, 1, false), -1, false, false, m.max_hit(1, 1.0));
                }
                _ => {
                    let mut h = 0;
                    if self.lands(k, 0) {
                        h = self.r.random(m.max_hit(0, 1.0) + 1);
                    }
                    (style, delay, hit, second, knock, through, most) = (0, 1, self.formatted(h, 0, false), -1, false, false, m.max_hit(0, 1.0));
                }
            }
        }
        let (mut hit, mut second) = (hit, second);
        if self.cfg.hit_scale < 1.0 {
            if hit > 0 {
                hit = (hit as f64 * self.cfg.hit_scale) as i32;
            }
            if second > 0 {
                second = (second as f64 * self.cfg.hit_scale) as i32;
            }
        }
        let dealt = hit.max(0) + second.max(0);
        let source = match self.slot(k) { Some(0) => style as usize, Some(j) => 2 + j, None => 0 };
        if !through {
            let prayed = self.p.praying(OVERHEADS[2 - style as usize]);
            self.account(prayed, most, style as usize);
        }
        self.taken_by[source] += dealt;
        self.mobs[k].swing = [tick, style, tick + delay, dealt, most];
        self.mobs[k].through = through;
        if self.ninc < self.inc.len() {
            self.inc[self.ninc] = (tick + delay, style, dealt);
            self.inc_src[self.ninc] = (k as i32, most, through);
            self.ninc += 1;
        }
        self.send(k as u8 + 1, 0, delay, hit, second, style, knock, false);
        true
    }

    /// R39: NPC `k`'s swing at the titan, as its handler swings at an NPC: Zilyana's melee (her magic goes at the players
    /// near her in her chamber), Kree'arra's two melee hits up close (his ranged and magic at every player in his chamber,
    /// by the titan's distance), K'ril's melee or magic (his slam is a player's), a bodyguard's style; rolled against the
    /// titan's defence, no prayer, capped at its hitpoints.
    fn mob_swing_titan(&mut self, k: usize) -> bool {
        let tick = self.tick;
        let m = self.mobs[k];
        let d = data().npc(m.id);
        let (vat, _) = self.place(WHO);
        let dist = euclid(m.w.at(), vat);
        let tdef = |style: i32| crate::titan::defence(style, d.bonus_type);
        let roll = |f: &mut Fight, style: i32, max: i32| -> i32 {
            if f.m.next_double() < chance(f.mobs[k].accuracy(style), tdef(style), 1.0) { f.r.random(max + 1) } else { 0 }
        };
        let cap = |f: &Fight, h: i32| h.min(f.titan.map_or(0, |t| t.hp));
        if k == 0 {
            match self.g.index {
                1 => {
                    if self.r.next_int(10) < 7 {
                        let h = roll(self, 0, m.max_hit(0, 1.0));
                        let h = cap(self, h);
                        self.send(k as u8 + 1, WHO as u8, 1, h, -1, 0, false, false);
                    } else {
                        // her magic: the player near her centre in her chamber; the titan takes nothing
                        let at = self.p.w.at();
                        let c = (m.w.x + (m.size >> 1), m.w.y + (m.size >> 1));
                        if euclid(at, c) <= ((m.size >> 1) + 2) as f64 && self.in_chamber(at) && !self.p.dead {
                            let mut h = 0;
                            if self.lands(k, 2) {
                                h = self.r.random(m.max_hit(2, 1.0) + 1);
                            }
                            let h = self.formatted(h, 2, false);
                            self.player_hit(k, 2, 1, h, -1, false, false, m.max_hit(2, 1.0));
                        }
                    }
                }
                2 => {
                    let c = (m.w.x + (m.size >> 1), m.w.y + (m.size >> 1));
                    let close = (m.size >> 1) + if m.combat_until >= tick { 0 } else { 1 };
                    if euclid(vat, c) <= close as f64 && self.r.next_bool() {
                        let max = m.max_hit(0, 1.0);
                        let h = roll(self, 0, max);
                        let h2 = roll(self, 0, max);
                        let (h, h2) = (cap(self, h), cap(self, h2));
                        self.send(k as u8 + 1, WHO as u8, 1, h, h2, 0, false, false);
                    } else {
                        let dl = 1 + (dist * 0.3).ceil() as i32;
                        let at = self.p.w.at();
                        if self.in_chamber(at) && !self.p.dead {
                            let s = if self.r.next_int(10) < 3 { 2 } else { 1 };
                            let mut h = 0;
                            if self.lands(k, s) {
                                h = self.r.random(if s == 1 { 71 } else { m.max_hit(2, 1.0) } + 1);
                            }
                            if s == 2 && h > 21 {
                                h = self.r.random(12);
                            }
                            if s == 1 && self.p.praying(P_MISSILES) {
                                h = 0;
                            }
                            let h = self.formatted(h, s, false);
                            self.player_hit(k, s, dl, h, -1, s == 1, false, m.max_hit(s, 1.0).min(if s == 1 { 71 } else { 21 }));
                        }
                    }
                }
                _ => {
                    let magic = self.r.next_int(10) < 4;
                    if !magic && self.melee_can_swing(k as i32 + 1, false) != 1 {
                        self.mobs[k].c.next_attack = tick + d.speed;
                        return false;
                    }
                    let s = if magic { 2 } else { 0 };
                    let h = if self.m.next_double() < chance(m.accuracy(s), tdef(s), 1.0) { self.r.random(m.max_hit(s, 1.0) + 1) } else { 0 };
                    let h = cap(self, h);
                    let dl = if magic { 1 + (dist * 0.3).ceil() as i32 } else { 1 };
                    self.send(k as u8 + 1, WHO as u8, dl, h, -1, s, false, false);
                }
            }
            return true;
        }
        let (s, dl, h) = match d.style {
            2 => {
                let max = m.max_hit(2, 1.0);
                let h = if self.m.next_double() < chance(m.accuracy(2), tdef(2), 1.0) { self.r.random(max) } else { -1 };
                (2, 2 + (dist * 0.5).ceil() as i32, h)
            }
            1 => (1, 1 + (dist * 0.3).ceil() as i32, roll(self, 1, m.max_hit(1, 1.0))),
            _ => (0, 1, roll(self, 0, m.max_hit(0, 1.0))),
        };
        let h = cap(self, h);
        self.send(k as u8 + 1, WHO as u8, dl, h, -1, s, false, false);
        true
    }

    /// A swing of NPC `k`'s at the player while its victim is the titan (a general's swing at his chamber): its
    /// accounting as mob_swing's, then the hit.
    #[allow(clippy::too_many_arguments)]
    fn player_hit(&mut self, k: usize, style: i32, delay: i32, hit: i32, second: i32, knock: bool, through: bool, most: i32) {
        let tick = self.tick;
        let (mut hit, mut second) = (hit, second);
        if self.cfg.hit_scale < 1.0 {
            if hit > 0 {
                hit = (hit as f64 * self.cfg.hit_scale) as i32;
            }
            if second > 0 {
                second = (second as f64 * self.cfg.hit_scale) as i32;
            }
        }
        let dealt = hit.max(0) + second.max(0);
        let source = match self.slot(k) { Some(0) => style as usize, Some(j) => 2 + j, None => 0 };
        if !through {
            let prayed = self.p.praying(OVERHEADS[2 - style as usize]);
            self.account(prayed, most, style as usize);
        }
        self.taken_by[source] += dealt;
        self.mobs[k].swing = [tick, style, tick + delay, dealt, most];
        self.mobs[k].through = through;
        if self.ninc < self.inc.len() {
            self.inc[self.ninc] = (tick + delay, style, dealt);
            self.inc_src[self.ninc] = (k as i32, most, through);
            self.ninc += 1;
        }
        self.send(k as u8 + 1, 0, delay, hit, second, style, knock, false);
    }

    /// R39: the titan's swing at NPC `k` (MultiSwingHandler.swing and SteelTitanNPC's): this swing's style the one drawn
    /// last time (melee only from melee reach, else ranged), the next drawn now; rolled as an NPC at an NPC; a charge's
    /// Steel of Legends three more hits beside it.
    fn titan_swing(&mut self, k: usize) -> bool {
        let Some(t) = self.titan else { return false };
        let m = self.mobs[k];
        let d = data().npc(m.id);
        let mut cur = t.next;
        if crate::titan::STYLES[cur] == 0 && self.melee_can_swing(WHO, false) != 1 {
            cur = 0;
        }
        let style = crate::titan::STYLES[cur];
        let next = self.r.next_int(3) as usize;
        let dist = euclid(t.w.at(), m.w.at());
        let delay = if style == 0 { 1 } else { 1 + (dist * if style == 2 { 0.5 } else { 0.3 }).ceil() as i32 };
        let def = crate::titan::npc_defence(d, &m.lv, style, None);
        let max = crate::titan::max_hit(style);
        // the swing's own roll, then a charge's three more (MultiSwingHandler.rollHit: magic's below its max, the others' to it)
        let roll = |f: &mut Fight| -> i32 {
            if f.m.next_double() < chance(crate::titan::accuracy(style), def, 1.0) {
                if style == 2 { f.r.random(max) } else { f.r.random(max + 1) }
            } else {
                0
            }
        };
        let n = if t.charged { 4 } else { 1 };
        let mut hits = [0; 4];
        for h in hits.iter_mut().take(n) {
            *h = roll(self);
        }
        let tt = self.titan.as_mut().unwrap();
        tt.next = next;
        tt.charged = false;
        for &h in &hits[..n] {
            let h = h.min(self.mobs[k].hp);
            self.send(WHO as u8, k as u8 + 1, delay, h, -1, style, false, false);
        }
        true
    }

    /// The player's swing at NPC `k`: the main weapon's, or the special's with the bar on.
    fn player_swing(&mut self, k: usize) -> bool {
        if self.ranged_in_hand() { self.ranged_swing(k) } else { self.melee_swing(k) }
    }

    /// A ranged weapon in hand (the engine's swing handler is the weapon's).
    fn ranged_in_hand(&self) -> bool {
        self.p.equip[3].n > 0 && it(self.p.equip[3].id).ammo_slot >= 0
    }

    /// The whip's swing, or Warstrike with the bar on and the godsword in hand.
    fn melee_swing(&mut self, k: usize) -> bool {
        let m = self.mobs[k];
        let special = self.p.spec_on && self.p.equip[3].id == self.kit().special[0];
        let def = m.defence(0, if special { crate::formulas::special_against(self.p.equip[3].id) } else { self.p.bonus_type });
        if special && self.p.equip[3].id != BGS {
            return self.special_swing(k, self.p.equip[3].id, def);
        }
        let mut hit = 0;
        if special {
            self.p.spec_on = false;
            if self.p.spec_energy < 100 {
                return false;
            }
            self.p.spec_energy -= 100;
            let r = self.p.rolls();
            if self.m.next_double() < chance(r.melee_accuracy(), def, 2.0) {
                hit = self.r.random((r.melee_max(1.1) as f64 * 1.1) as i32 + 1);
            }
            crate::formulas::warstrike(&mut self.mobs[k].lv, hit);
        }
        let worn = self.p.equip.map(|s| if s.n > 0 { s.id } else { 0 });
        // DualWield: a roll of each hand, two hitsplats in one battle state
        let dual = !special && crate::formulas::dual(worn[3], worn[5]);
        let mut second = -1;
        if dual {
            let r = self.p.rolls();
            (hit, second) = crate::formulas::dual_rolls(&mut self.m, &mut self.r, chance(r.melee_accuracy(), def, 1.0), r.melee_max(1.0));
        } else if !special {
            let verac = crate::formulas::barrows(&self.p.equip) == 5 && self.r.random(4) == 1;
            let r = self.p.rolls();
            if verac || self.m.next_double() < chance(r.melee_accuracy(), def, 1.0) {
                hit = self.r.random(r.melee_max(1.0) + 1);
            }
        }
        let (est, second) = if dual { crate::formulas::dual_cap(hit, second, self.mobs[k].hp) } else { (hit.min(self.mobs[k].hp), -1) };
        crate::formulas::wear_weapons(&mut self.r, worn[3], worn[5]);
        self.send(0, k as u8 + 1, 1, est, second, 0, false, false);
        let set = crate::formulas::barrows(&self.p.equip);
        crate::formulas::set_effect(set, false, est, &mut self.p.hp, self.p.fixed[HP], &mut self.r);
        true
    }

    /// The shot of the bow or crossbow in hand (crate::formulas::shot), a dark bow's special with the bar on; the ammunition
    /// spent after (postSwing).
    fn ranged_swing(&mut self, k: usize) -> bool {
        let w = self.p.equip[3];
        let quiver = self.p.equip[13];
        // RangeSwingHandler.hasAmmo: a dark bow with one arrow left shoots it alone
        let double = it(w.id).wtype == 2 && quiver.n >= 2;
        if quiver.n < 1 {
            self.p.stop_combat();
            return false;
        }
        let at = self.mobs[k].w.at();
        let def = self.mobs[k].defence(1, 4);
        let spec = self.p.spec_on && w.id == DARK_BOW;
        if spec {
            self.p.spec_on = false;
            if self.p.spec_energy < 55 {
                return false;
            }
            self.p.spec_energy -= 55;
        }
        let (est, second) = crate::formulas::shot(&self.p.rolls(), double, quiver.id, spec, self.mobs[k].hp, def, self.cfg.bolt_effects, &mut self.m, &mut self.r);
        let worn = self.p.equip.map(|s| if s.n > 0 { s.id } else { 0 });
        crate::formulas::wear_weapons(&mut self.r, worn[3], worn[5]);
        let open = self.ground().clip(at.0, at.1) & 0x200000 == 0;
        if crate::formulas::use_ammo(&mut self.p.equip, self.p.dynamic[RNG], if double { 2 } else { 1 }, open, quiver, &mut self.r) {
            self.p.worn_changed(false);
        }
        let delay = 1 + (euclid(self.p.w.at(), at) * 0.3).ceil() as i32;
        let slot = self.send(0, k as u8 + 1, delay, est, second, 1, false, false);
        self.hits[slot].bolt = crate::formulas::bolt_of(quiver.id);
        let set = crate::formulas::barrows(&self.p.equip);
        crate::formulas::set_effect(set, true, est, &mut self.p.hp, self.p.fixed[HP], &mut self.r);
        true
    }

    /// The special of any other weapon the rooms play (crate::formulas::special) at NPC `k`, as pvm.rs has it.
    fn special_swing(&mut self, k: usize, w: i32, def: i32) -> bool {
        self.p.spec_on = false;
        let cost = crate::pvm::special_cost(w);
        if self.p.spec_energy < cost {
            return false;
        }
        self.p.spec_energy -= cost;
        let (n, states, ests, landed) = crate::formulas::special(w, &self.p.rolls(), def, &mut self.m, &mut self.r);
        if w == crate::pvm::SGS && landed {
            let p = &mut self.p;
            crate::formulas::healing_blade(ests[0], &mut p.hp, p.fixed[HP], &mut p.prayer_points, p.fixed[PRAY]);
        }
        let ests = ests.map(|e| e.min(self.mobs[k].hp));
        let worn = self.p.equip.map(|s| if s.n > 0 { s.id } else { 0 });
        crate::formulas::wear_weapons(&mut self.r, worn[3], worn[5]);
        let slot = self.send(0, k as u8 + 1, 1, ests[0], -1, 0, false, false);
        if n > 1 {
            (self.hits[slot].n, self.hits[slot].states, self.hits[slot].ests) = (n as u8, states, ests);
        }
        true
    }

    // ---- hits landing ----

    fn land(&mut self, h: Hit) {
        let tick = self.tick;
        if h.at == 0 {
            // a splash lands nothing, but the swing's onImpact still comes (the retaliation below); a hit on a fallen
            // player (a chamber's death has no death sequence) stops its combat again (handleImpact at 0 hitpoints),
            // and the retaliation still follows
            for est in [h.est, h.second] {
                if est >= 0 {
                    let est = est.min(self.p.hp);
                    if let Some(t) = self.tape.as_deref_mut() {
                        t.hit(0, est, 1);
                    }
                    self.p.hp -= est;
                    if self.p.hp < 1 {
                        self.player_died();
                    }
                }
            }
            if !self.p.attacking() && self.p.c.next_attack < tick && self.p.w.qlen == 0 && !(self.p.current == 2 && self.p.walk_on) {
                self.attack(h.by as usize - 1);
            }
            // then Player.onImpact's armour wear
            let worn = self.p.equip.map(|s| if s.n > 0 { s.id } else { 0 });
            crate::formulas::wear_armour(&mut self.r, worn);
            return;
        }
        if h.at as i32 == WHO {
            self.titan_hit(h);
            return;
        }
        let k = h.at as usize - 1;
        if self.mobs[k].hp <= 0 || self.mobs[k].died >= 0 {
            return;
        }
        let est = crate::formulas::bolt(h.bolt, h.est, self.mobs[k].hp, self.p.dynamic[RNG], crate::formulas::pearl_share(self.mobs[k].id), &mut self.p.hp, self.p.fixed[HP], self.cfg.bolt_effects, &mut self.r);
        for &e in if h.n > 0 { &h.ests[..h.n as usize] } else { std::slice::from_ref(&est) } {
            let damage = e.min(self.mobs[k].hp).max(0);
            if let Some(t) = self.tape.as_deref_mut() {
                t.hit(k + 1, damage, if e >= 0 { 1 } else { -1 });
            }
            self.mobs[k].hp -= damage;
        }
        if self.mobs[k].hp <= 0 {
            self.mob_died(k, h.by as i32);
            return;
        }
        if h.second >= 0 {
            // the second arrow, or DualWield's off-hand: a tick after the first, nothing else with it
            self.send(0, h.at, 1, h.second, -1, h.style, false, true);
        }
        if h.plain {
            return;
        }
        // GodwarsBossNPC.onImpact: a focused boss, his attack long due, turns on whoever hit him; else a monster hit while idle fights back
        let by = if h.by as i32 == WHO { WHO } else { 0 };
        for _ in 0..h.states {
            let m = self.mobs[k];
            if k == 0 && self.g.focus && m.c.next_attack < tick - 3 {
                // CombatPulse.attack: a fight going on at a victim still there only takes the new victim; one whose victim
                // is gone (a titan fallen or dismissed) is run again
                let there = m.c.victim == 0 || m.c.victim == WHO && self.titan_up();
                self.mobs[k].c.running = m.c.running && (m.c.victim == by || there);
                self.mob_attack_at(k, by);
            } else if !(m.c.victim >= 0 && m.c.running) && m.c.next_attack < tick {
                self.mob_attack_at(k, by);
            }
        }
    }

    /// R39: a hit landing on the titan: its hitpoints, its death (DeathTask: its death sequence, then Familiar.finalizeDeath
    /// dismisses it); an idle titan hit fights back.
    fn titan_hit(&mut self, h: Hit) {
        let tick = self.tick;
        let Some(t) = self.titan.as_mut() else { return };
        if !t.up() {
            return;
        }
        for est in [h.est, h.second] {
            if est >= 0 {
                t.hp -= est.min(t.hp);
            }
        }
        if t.hp < 1 {
            t.died = tick;
            t.c.running = false;
            t.c.victim = -1;
            t.follow = false;
            let ticks = crate::seat::tables().deaths.get("titan").and_then(|v| v.first()).map_or(6, |x| x.1);
            self.q.push(Pulse::Death(WHO as u8, ticks));
            for k in 0..NPCS {
                if self.mobs[k].c.victim == WHO {
                    self.mobs[k].c.running = false;
                    self.mobs[k].c.victim = -1;
                }
            }
            return;
        }
        if !(t.c.victim >= 0 && t.c.running) && t.c.next_attack < tick && h.by > 0 {
            self.titan_attack(h.by as i32);
        }
    }

    fn mob_died(&mut self, k: usize, by: i32) {
        let tick = self.tick;
        self.mobs[k].died = tick;
        self.p_combat_until = -1; // DeathTask.start: its killer's combat-time gone (the player, or its titan's owner)
        self.mobs[k].c.running = false;
        self.mobs[k].c.victim = -1;
        // the player's own kill stops its fight; a titan's leaves the player's pulse to find its victim dead
        if self.p.c.victim == k as i32 + 1 && by != WHO {
            self.p.stop_combat();
        }
        if k > 0 || self.cfg.boss_respawn > 0 {
            self.q.push(Pulse::Death(k as u8, death_ticks(self.g, self.mobs[k].id)));
        }
    }

    /// Boss.Chamber.startDeath: no death sequence; the fight stops where it stands.
    fn player_died(&mut self) {
        self.p.dead = true;
        self.p.stop_combat();
        self.p.current = 0;
        self.p.walk_on = false;
        for k in 0..self.n {
            if self.mobs[k].c.victim == 0 {
                self.mobs[k].c.running = false;
                self.mobs[k].c.victim = -1;
            }
        }
    }

    // ---- moving ----

    fn player_chase(&mut self) {
        let v = self.p.c.victim;
        let (at, vs) = self.place(v);
        let me = self.p.w.at();
        let k = v as usize - 1;
        {
            let m = &self.mobs[k];
            if m.w.has_path() && m.c.running && m.c.victim == 0 && !(m.w.qlen == 1 && (m.w.queue[m.w.qhead].x as i32, m.w.queue[m.w.qhead].y as i32) == at) {
                return;
            }
        }
        let g = self.ground();
        let loc = if !self.moving(v) && standing_in(me.0, me.1, 1, 1, at.0, at.1, vs, vs) { border(g, me, 1, at, vs) } else { None };
        if loc.is_some() && self.p.c.prev == loc && self.p.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _, _) = if mag >= crate::path::WALK_REACH {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (to.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
            self.p.c.truncated = true;
            walk(g, me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            self.p.c.interact = None;
            self.p.c.truncated = false;
            walk(g, me, to, if loc.is_some() { 0 } else { vs })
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

    fn mob_chase(&mut self, k: usize) {
        let m = self.mobs[k];
        let v = m.c.victim.max(0);
        let (at, vs) = self.place(v);
        let (vc, vw) = (self.combat(v), if v == WHO { self.titan.unwrap().w } else { self.p.w });
        let vfights = vc.running && vc.victim == k as i32 + 1;
        let vpath1 = vw.qlen == 1 && (vw.queue[vw.qhead].x as i32, vw.queue[vw.qhead].y as i32) == at;
        if vw.has_path() && vfights && !vpath1 {
            return;
        }
        let g = self.ground();
        let me = m.w.at();
        let loc = if !self.moving(v) && standing_in(me.0, me.1, m.size, m.size, at.0, at.1, vs, vs) { border(g, me, m.size, at, vs) } else { None };
        if loc.is_some() && m.c.prev == loc && m.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _) = if mag >= 14.0 {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * 14.0, (to.1 - me.1) as f64 / mag * 14.0);
            dumb(g, me, m.size, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            dumb(g, me, m.size, to, if loc.is_some() { 0 } else { vs })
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

    fn walk_pulse(&mut self) -> bool {
        let g = self.ground();
        let p = &mut self.p;
        let me = p.w.at();
        if p.walk_interact.is_none() || (p.w.qlen <= 1 && euclid(p.walk_interact.unwrap(), me) > 0.0) || (p.walk_truncated && euclid(p.walk_to, me) < 14.0) {
            let mag = euclid(me, p.walk_to);
            let (points, _, _) = if mag >= crate::path::WALK_REACH {
                let (vx, vy) = ((p.walk_to.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (p.walk_to.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
                p.walk_truncated = true;
                walk(g, me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
            } else {
                p.walk_interact = None;
                p.walk_truncated = false;
                walk(g, me, p.walk_to, 0)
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

    fn player_combat(&mut self) -> bool {
        let v = self.p.c.victim;
        if v <= 0 {
            return true;
        }
        let k = v as usize - 1;
        // a player fallen in a chamber (Boss.Chamber: no death sequence, so DeathTask.isDead is false) runs a pulse its
        // retaliation started after the fall as CombatPulse does: it chases, and stops at the pulse's end on its hitpoints
        if !self.mobs[k].up(self.tick) {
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
            // isAttackable: melee does not reach a flyer (the pulse stops)
            if !self.ranged_in_hand() && !self.g.meleeable {
                return true;
            }
            if !self.player_swing(k) {
                return false;
            }
            self.mobs[k].attacker = true;
            self.mobs[k].by_titan = false;
            self.mobs[k].combat_until = self.tick + 16;
            self.p.c.next_attack = self.tick + self.attack_delay(self.p.speed);
        }
        self.mobs[k].hp < 1 || self.p.hp < 1
    }

    fn mob_combat(&mut self, k: usize) -> bool {
        let m = self.mobs[k];
        let at_titan = m.c.victim == WHO;
        if m.hp <= 0 || m.died >= 0 || (!at_titan && self.p.dead) || (at_titan && !self.titan_up()) {
            return true;
        }
        let kind = self.mob_can_swing(k);
        if kind != 1 {
            self.mob_chase(k);
            if kind != 2 {
                if self.mobs[k].w.moving {
                    return false;
                }
                self.mobs[k].c.timeout += 1;
                return self.mobs[k].c.timeout - 1 > self.mobs[k].timeout_max;
            }
        }
        self.mobs[k].c.timeout = 0;
        if self.mobs[k].c.next_attack <= self.tick {
            if !self.mob_swing(k) {
                return false;
            }
            let speed = data().npc(m.id).speed;
            self.mobs[k].c.next_attack = self.tick + speed;
            if !at_titan {
                // setCombatFlags: the player's combat-attacker and combat-time (Entity.inCombat: ten seconds)
                (self.p_attacker, self.p_combat_until) = (k as i32 + 1, self.tick + 17);
            }
        }
        if at_titan { self.titan.map_or(true, |t| t.hp < 1) } else { self.p.hp < 1 }
    }

    // ---- the steel titan (R39: crate::titan) ----

    /// CombatPulse.attack by the titan at NPC `who` (its place + 1): the victim's walking queue reset, the pulse run (its
    /// follow put aside, its own walking queue reset as the pulse starts).
    fn titan_attack(&mut self, who: i32) {
        let Some(t) = self.titan else { return };
        if t.c.victim == who && t.c.running {
            return;
        }
        self.walker(who).reset();
        let t = self.titan.as_mut().unwrap();
        t.c.victim = who;
        t.c.timeout = 0;
        (t.c.prev, t.c.interact) = (None, None);
        if !t.c.running {
            t.c.running = true;
            t.follow = false;
            t.w.reset();
            self.q.push(Pulse::Combat(WHO as u8));
        }
    }

    /// CombatPulse.pulse for the titan; true when it ends.
    fn titan_combat(&mut self) -> bool {
        let Some(t) = self.titan else { return true };
        let v = t.c.victim;
        if !t.up() || v <= 0 || v == WHO || !self.mobs[v as usize - 1].up(self.tick) {
            return true;
        }
        let k = v as usize - 1;
        let kind = self.far_can_swing(WHO, 7);
        if kind != 1 {
            self.titan_chase();
            if kind != 2 {
                let t = self.titan.as_mut().unwrap();
                if t.w.moving {
                    return false;
                }
                t.c.timeout += 1;
                return t.c.timeout - 1 > 10;
            }
        }
        self.titan.as_mut().unwrap().c.timeout = 0;
        if t.c.next_attack <= self.tick {
            if !self.titan_swing(k) {
                return false;
            }
            self.mobs[k].attacker = true; // setCombatFlags: its combat-attacker the titan
            self.mobs[k].by_titan = true;
            self.mobs[k].combat_until = self.tick + 16;
            let t = self.titan.as_mut().unwrap();
            t.c.next_attack = self.tick + crate::titan::npc().speed;
        }
        self.mobs[k].hp < 1
    }

    /// The titan's combat pulse's MovementPulse.updatePath toward its victim (an NPC's: the dumb pathfinder).
    fn titan_chase(&mut self) {
        let t = self.titan.unwrap();
        let v = t.c.victim;
        let (at, vs) = self.place(v);
        // checkAllowMovement: a victim on its way here to fight it is waited for
        let m = self.mobs[v as usize - 1];
        if m.w.has_path() && m.c.running && m.c.victim == WHO && !(m.w.qlen == 1 && (m.w.queue[m.w.qhead].x as i32, m.w.queue[m.w.qhead].y as i32) == at) {
            return;
        }
        let me = t.w.at();
        let size = t.size();
        let loc = if !self.moving(v) && standing_in(me.0, me.1, size, size, at.0, at.1, vs, vs) { border(self.ground(), me, size, at, vs) } else { None };
        if loc.is_some() && t.c.prev == loc && t.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _) = if mag >= 14.0 {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * 14.0, (to.1 - me.1) as f64 / mag * 14.0);
            dumb(self.ground(), me, size, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            dumb(self.ground(), me, size, to, if loc.is_some() { 0 } else { vs })
        };
        let t = self.titan.as_mut().unwrap();
        if !points.is_empty() {
            t.w.reset();
            for &(x, y) in &points {
                t.w.add_path(x, y);
            }
            if t.c.interact.is_none() {
                t.c.interact = points.last().copied();
            }
        }
        t.c.prev = loc;
    }

    /// RegionManager.getSpawnLocation for the titan beside the player: the first of the eight directions (Direction.get's
    /// order: north, east, south, west, north-east, south-east, south-west, north-west) whose tiles are all open, one in
    /// sight of the player before one behind a wall.
    fn titan_spot(&self) -> (i32, i32) {
        let size = crate::titan::npc().size;
        let me = self.p.w.at();
        let g = self.ground();
        let mut walled = None;
        for (dx, dy) in [(0, 1), (1, 0), (0, -1), (-1, 0), (1, 1), (1, -1), (-1, -1), (-1, 1)] {
            let l = (me.0 + if dx < 0 { dx - (size - 1) } else { dx }, me.1 + if dy < 0 { dy - (size - 1) } else { dy });
            if (0..size).any(|x| (0..size).any(|y| !crate::path::permitted(g, (l.0 + x, l.1 + y)))) {
                continue;
            }
            if !clipped(g, l, 1, me, 1, false) {
                walled.get_or_insert(l);
                continue;
            }
            return l;
        }
        walled.unwrap_or((me.0 - size, me.1 + 1))
    }

    /// Familiar.handleTickActions' fight and follow for the titan (its drain, special points and time are the seat's
    /// Fam), then NPC.tick's walking update and SkillRestore: it joins the player's fight (the player's victim, else the
    /// last NPC to swing at the player) when it has none; more than 12 tiles off (or lost: FamiliarFollow) it is called
    /// beside the player; idle, it follows.
    fn titan_tick(&mut self) {
        let Some(t) = self.titan else { return };
        let tick = self.tick;
        if !t.up() {
            return;
        }
        // CombatPulse.isAttacking: a victim in its death sequence is still active
        let attacking = t.c.running && t.c.victim > 0 && { let m = &self.mobs[t.c.victim as usize - 1]; m.died >= 0 || m.up(tick) };
        if !attacking && (self.p.attacking() || self.p_combat_until > tick) {
            let v = if self.p.c.victim > 0 { self.p.c.victim } else { self.p_attacker };
            if v > 0 && v != WHO && self.mobs[v as usize - 1].up(tick) {
                self.titan_attack(v);
            }
        }
        let t = self.titan.unwrap();
        let me = self.p.w.at();
        let far = euclid(me, t.w.at()) > 12.0;
        let lost = self.titan_lost();
        if far || lost {
            let at = self.titan_spot();
            let tt = self.titan.as_mut().unwrap();
            tt.teleport = Some(at);
            if tt.c.running {
                // call(): an attacking familiar is put back to following (its pulse manager runs the follow)
                tt.c.running = false;
                tt.c.victim = -1;
                tt.follow = true;
            }
        } else if !t.c.running && !t.follow {
            // startFollowing: the new MovementPulse stops the last and resets the walking queue (a path the ended follow
            // queued this tick is not walked)
            let tt = self.titan.as_mut().unwrap();
            tt.follow = true;
            tt.w.reset();
        }
        let tt = self.titan.as_mut().unwrap();
        if let Some(at) = tt.teleport.take() {
            tt.w.reset();
            (tt.w.x, tt.w.y, tt.w.moving) = (at.0, at.1, false);
        } else {
            tt.w.walk();
        }
        let old = tt.restore;
        tt.restore += 1;
        if old >= 100 {
            if tt.hp < crate::titan::npc().hp {
                tt.hp += 1;
            }
            tt.restore = 0;
        }
    }

    /// FamiliarFollow.lost: out of the player's sight, or standing still not beside it, three ticks in a row; one fighting never
    /// (its count and last tile reset).
    fn titan_lost(&mut self) -> bool {
        let me = self.p.w.at();
        let g = self.ground();
        let t = self.titan.as_mut().unwrap();
        let here = t.w.at();
        let size = crate::titan::npc().size;
        let last = t.last;
        t.last = here;
        if t.c.running {
            t.lost = 0;
            return false;
        }
        if t.called == Some(me) {
            t.lost = 0;
            return false;
        }
        let sees = clipped(g, here, size, me, 1, false);
        let gap = |a: i32, asz: i32, b: i32| if a + asz - 1 < b { b - (a + asz - 1) } else if b < a { a - b } else { 0 };
        let beside = gap(here.0, size, me.0) <= 1 && gap(here.1, size, me.1) <= 1;
        if sees && beside {
            t.lost = 0;
            return false;
        }
        let count = if !sees || here == last { t.lost + 1 } else { 0 };
        if count >= 3 {
            t.lost = 0;
            t.called = Some(me);
            return true;
        }
        t.lost = count;
        false
    }

    /// The titan's follow (Familiar.startFollowing's MovementPulse, the smart pathfinder) a tick: a path to the player's side.
    fn titan_follow(&mut self) {
        let Some(t) = self.titan else { return };
        let me = self.p.w.at();
        let at = t.w.at();
        let (points, ok, near) = crate::path::smart_sized(self.ground(), at, crate::titan::follow_to(self.ground(), at, t.size(), me, self.p.w.moving), 0, t.size());
        let ends = crate::titan::follow_ends(self.ground(), at, t.size(), me, self.p.w.has_path(), &points, !ok || near);
        let tt = self.titan.as_mut().unwrap();
        if !points.is_empty() {
            tt.w.reset();
            for &(x, y) in &points {
                tt.w.add_path(x, y);
            }
        }
        if ends {
            tt.follow = false;
        }
    }

    /// R39: the titan summoned beside the player (FamiliarManager.summon: its spawn tile), its follow running.
    pub fn titan_in(&mut self) {
        let at = self.titan_spot();
        self.titan = Some(Titan::new(at));
        self.q.push(Pulse::Follow);
    }

    /// SteelTitanNPC.specialMove: a charge set and the titan sent at the fight (its own victim, else the player's
    /// opponent); false when it cannot fire.
    pub fn titan_special(&mut self) -> bool {
        let tick = self.tick;
        let Some(t) = self.titan else { return false };
        if !t.up() || t.pending(tick) {
            return false;
        }
        let Some(v) = self.titan_target() else { return false };
        if !self.titan_can(v) {
            return false;
        }
        let tt = self.titan.as_mut().unwrap();
        (tt.charged, tt.charged_at, tt.special_delay) = (true, tick, tick + 3);
        self.titan_attack(v);
        true
    }

    /// ChargedSpecial.target: the titan's victim, else the player's opponent (its victim while it attacks or is in combat,
    /// else its combat-attacker), standing.
    fn titan_target(&self) -> Option<i32> {
        let t = self.titan?;
        let tick = self.tick;
        let up = |v: i32| v > 0 && v != WHO && self.mobs[v as usize - 1].up(tick);
        // the titan's victim while its pulse has one, a fallen one too (none then, till the pulse lets it go)
        if t.c.running && t.c.victim > 0 && t.c.victim != WHO {
            return up(t.c.victim).then_some(t.c.victim);
        }
        if !(self.p.attacking() || self.p_combat_until > tick) {
            return None;
        }
        let v = if self.p.c.victim > 0 { self.p.c.victim } else { self.p_attacker };
        up(v).then_some(v)
    }

    /// Familiar.canCombatSpecial at NPC `v` (its place + 1): within 8 tiles of the titan (canAttack), the player or the
    /// titan fighting (isOwnerAttackable), the last special's 3 ticks past.
    fn titan_can(&self, v: i32) -> bool {
        let Some(t) = self.titan else { return false };
        let tick = self.tick;
        euclid(self.mobs[v as usize - 1].w.at(), t.w.at()) <= 8.0
            && (self.p.attacking() || self.p_combat_until > tick || (t.c.running && t.c.victim > 0))
            && t.special_delay <= tick
    }

    fn packets(&mut self) {
        let tick = self.tick;
        for k in 0..self.packets.len() {
            match self.packets.get(k) {
                Packet::Item(slot, id, op) => {
                    let p = &mut self.p;
                    if p.locked(tick) || p.inv[slot as usize].id != id || p.inv[slot as usize].n == 0 {
                        continue;
                    }
                    p.clear_pulse();
                    self.q.push(Pulse::Item(slot, id, op));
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

    /// EquipHandler's wield of the item in `slot`: what comes off goes where it was (ammunition of the same kind joins
    /// the stack worn); a two-handed weapon takes the shield off, a shield a two-handed weapon.
    fn wield(&mut self, slot: usize, id: i32) {
        let p = &mut self.p;
        if p.inv[slot].id != id || p.inv[slot].n == 0 {
            return;
        }
        let d = it(id);
        let es = d.slot as usize;
        let item = p.inv[slot];
        if p.equip[es].n > 0 && p.equip[es].id == id && d.stackable {
            p.equip[es].n += item.n;
            p.inv[slot] = Slot::default();
            p.worn_changed(false);
            return;
        }
        let mut off = [0usize; 2];
        let mut n = 0;
        if p.equip[es].n > 0 {
            off[n] = es;
            n += 1;
        }
        if d.two_handed && p.equip[5].n > 0 {
            off[n] = 5;
            n += 1;
        } else if es == 5 && p.equip[3].n > 0 && it(p.equip[3].id).two_handed {
            off[n] = 3;
            n += 1;
        }
        p.inv[slot] = Slot::default();
        if p.free_slots() < n {
            p.inv[slot] = item;
            return;
        }
        let mut weapon = es == 3;
        for &s in &off[..n] {
            let old = p.equip[s];
            p.equip[s] = Slot::default();
            let at = if p.inv[slot].n == 0 { slot } else { p.inv.iter().position(|x| x.n == 0).unwrap() };
            p.inv[at] = old;
            weapon |= s == 3;
        }
        p.equip[es] = item;
        p.worn_changed(weapon);
    }

    /// ConsumableListener: the Eat or Drink click on `slot`.
    fn consume(&mut self, slot: usize, id: i32) {
        let tick = self.tick;
        let p = &mut self.p;
        let max = p.fixed[HP];
        let heal = |p: &mut Player, n: i32| p.hp = if p.hp + n > max { max.max(p.hp) } else { p.hp + n }; // Skills.heal: never lowers hitpoints over the maximum
        match id {
            KARAMBWAN => {
                if p.next_consume < tick {
                    if p.inv[slot].id == id {
                        p.inv[slot] = Slot::default();
                    }
                    heal(p, 18);
                    p.next_consume = tick + 2;
                    p.next_eat = tick + 2;
                    p.c.next_attack = p.c.next_attack.max(tick) + 3;
                }
            }
            SHARK | MANTA => {
                if p.next_consume < tick && p.next_eat < tick {
                    if p.inv[slot].id == id {
                        p.inv[slot] = Slot::default();
                    }
                    let n = if id == SHARK { 20 } else { 22 };
                    heal(p, n);
                    // R10: a Max cape is the Hitpoints cape (SkillcapeFunctions.extra): food heals a tenth more, its
                    // fraction a chance of one more drawn on the player's r
                    if p.max_cape() {
                        let b = n as f64 * 0.1;
                        heal(p, b as i32 + i32::from(self.r.next_double() < b % 1.0));
                    }
                    p.next_eat = tick + 2;
                    p.c.next_attack = p.c.next_attack.max(tick) + 3;
                }
            }
            // R43: the floor's food (a pie leaves its half, then its dish) and a combat potion
            id if crate::floor::eat(id).is_some() => {
                let (n, left) = crate::floor::eat(id).unwrap();
                if p.next_consume < tick && p.next_eat < tick {
                    if p.inv[slot].id == id {
                        p.inv[slot] = if left > 0 { Slot { id: left, n: 1 } } else { Slot::default() };
                    }
                    heal(p, n);
                    // the Max cape's tenth as above
                    if p.max_cape() {
                        let b = n as f64 * 0.1;
                        heal(p, b as i32 + i32::from(self.r.next_double() < b % 1.0));
                    }
                    p.next_eat = tick + 2;
                    p.c.next_attack = p.c.next_attack.max(tick) + 3;
                }
            }
            id if crate::pvm::OVERLOAD.contains(&id) => {
                if !(p.next_consume < tick && p.next_drink < tick) {
                    return;
                }
                // Overload.Drink: refused while one runs or at 50 hitpoints or under, the drink's clock set either way
                if p.ov == 0 && p.hp > 50 {
                    let dose = crate::pvm::OVERLOAD.iter().position(|&x| x == id).unwrap();
                    if p.inv[slot].id == id {
                        p.inv[slot] = Slot { id: if dose < 3 { crate::pvm::OVERLOAD[dose + 1] } else { VIAL }, n: 1 };
                    }
                    overload_boost(p);
                    (p.ov, p.ov_elapsed, p.ov_hits, p.ov_dealt) = (1, 0, 0, 0);
                }
                p.next_drink = tick + 1;
            }
            id if crate::floor::COMBAT.contains(&id) => {
                if !(p.next_consume < tick && p.next_drink < tick) {
                    return;
                }
                let dose = crate::floor::COMBAT.iter().position(|&x| x == id).unwrap();
                if p.inv[slot].id == id {
                    p.inv[slot] = Slot { id: if dose < 3 { crate::floor::COMBAT[dose + 1] } else { VIAL }, n: 1 };
                }
                for s in [STR, ATT] {
                    let st = p.fixed[s];
                    let delta = (3.0 + 0.1 * st as f64) as i32;
                    update(&mut p.dynamic[s], delta, st + delta);
                }
                p.next_drink = tick + 1;
            }
            _ => {
                if !(p.next_consume < tick && p.next_drink < tick) {
                    return;
                }
                let Some((kind, dose)) = POTIONS.iter().enumerate().find_map(|(k, ids)| ids.iter().position(|&x| x == id).map(|d| (k, d))) else { return };
                if p.inv[slot].id == id {
                    p.inv[slot] = Slot { id: if dose < 3 { POTIONS[kind][dose + 1] } else { VIAL }, n: 1 };
                }
                let boost = |p: &mut Player, s: usize, base: f64, bonus: f64| {
                    let st = p.fixed[s];
                    let delta = (base + bonus * st as f64) as i32;
                    update(&mut p.dynamic[s], delta, if delta >= 0 { st + delta } else { 0 });
                };
                match kind {
                    0 => boost(p, ATT, 5.0, 0.15),
                    1 => boost(p, STR, 5.0, 0.15),
                    2 => boost(p, DEF, 5.0, 0.15),
                    3 => p.prayer_points = (p.prayer_points + (7.0 + p.fixed[PRAY] as f64 * 0.25).floor()).min(p.fixed[PRAY] as f64),
                    4 => {
                        let amount = ((max as f64 * 0.15).floor() as i32).min(((1.0 + 0.15) * max as f64 - p.hp as f64) as i32);
                        p.hp += 2 + amount;
                        boost(p, ATT, 0.0, -0.10);
                        boost(p, STR, 0.0, -0.10);
                        boost(p, MAG, 0.0, -0.10);
                        boost(p, RNG, 0.0, -0.10);
                        boost(p, DEF, 2.0, 0.2);
                    }
                    5 => {
                        for s in [ATT, DEF, STR, RNG, PRAY, MAG] {
                            let st = p.fixed[s];
                            let bb = (8.0 + st as f64 * 0.25) as i32;
                            if p.dynamic[s] < st {
                                update(&mut p.dynamic[s], bb, st);
                            }
                            if s == PRAY {
                                p.prayer_points = (p.prayer_points + bb as f64).max(0.0).min(st as f64);
                            }
                        }
                        // and Summoning (R43: a familiar's 99 drained by its upkeep)
                        let st = p.summoning_max;
                        if p.summoning < st {
                            update(&mut p.summoning, (8.0 + st as f64 * 0.25) as i32, st);
                        }
                    }
                    6 => boost(p, RNG, 4.0, 0.1),
                    _ => {
                        // AddTimerEffect: the immunity anew, which takes the poison off
                        (p.immune, p.immune_next) = (IMMUNITY, -1);
                        p.poison = 0;
                    }
                }
                p.next_drink = tick + 1;
            }
        }
    }

    /// NPC.walkToNextDest: true when it stays put this time.
    fn walk_next(&mut self, k: usize) -> bool {
        if self.r.next_bool() {
            return true;
        }
        let tick = self.tick;
        let m = &mut self.mobs[k];
        m.next_walk = tick + 5 + self.r.next_int(10);
        let radius = m.walk_radius / 2;
        let x = self.r.random2(-radius, radius + 1);
        let y = self.r.random2(-radius, radius + 1);
        let g = self.ground();
        let m = &mut self.mobs[k];
        let mut to = (m.spawn.0 + x, m.spawn.1 + y);
        let at = m.w.at();
        if euclid(at, to) as i32 > 14 {
            let (vx, vy) = ((to.0 - at.0) as f64, (to.1 - at.1) as f64);
            let mag = (vx * vx + vy * vy).sqrt();
            to = (at.0 + (vx / mag * 14.0).floor() as i32, at.1 + (vy / mag * 14.0).floor() as i32);
        }
        let (points, _) = dumb(g, at, m.size, to, 0);
        m.w.reset();
        for &(x, y) in &points {
            m.w.add_path(x, y);
        }
        false
    }

    fn mob_tick(&mut self, k: usize) {
        let tick = self.tick;
        if !self.present(k) {
            return;
        }
        let m = self.mobs[k];
        // GodwarsBossNPC.tick: while it fights (the player, or a titan that drew it)
        if k == 0 && (m.c.victim == 0 || m.c.victim == WHO && self.titan_up()) && m.c.running && m.next_cry < tick {
            let cries = [9, 1, 10][self.g.index - 1];
            self.r.next_int(cries);
            self.mobs[k].next_cry = tick + 7 + self.r.next_int(20);
        }
        if m.respawn > tick {
            if m.respawn - tick == 2 {
                self.mobs[k].teleport = true;
            }
            return;
        }
        if m.respawning && m.respawn <= tick {
            let mm = &mut self.mobs[k];
            mm.hp = mm.max;
            mm.lv = mm.fixed;
            mm.respawning = false;
        }
        if self.mobs[k].died < 0 {
            self.actions(k);
        }
        if self.mobs[k].teleport {
            // WalkingQueue.updateTeleport: the queue reset where it stood (that point stays for the checks), then the move
            let mm = &mut self.mobs[k];
            mm.teleport = false;
            mm.w.reset();
            (mm.w.x, mm.w.y, mm.w.moving) = (mm.spawn.0, mm.spawn.1, false);
        } else if self.mobs[k].died < 0 {
            self.mobs[k].w.walk();
        }
        let mm = &mut self.mobs[k];
        let old = mm.restore;
        mm.restore += 1;
        if old >= 100 {
            if mm.hp < mm.max {
                mm.hp += 1;
            }
            for s in [ATT, DEF, STR, RNG, MAG] {
                mm.lv[s] += (mm.fixed[s] - mm.lv[s]).signum();
            }
            mm.restore = 0;
        }
        // R39: GodWarsMinionNPC.tick: with the general in combat, a bodyguard attacking another than his combat-attacker
        // turns to it (CombatPulse.setVictim; one not attacking is left be): the titan's swing at him draws them off the player
        let g = self.mobs[self.g.slots[0]];
        if self.g.slots[1..].contains(&k) && g.attacker && g.combat_until >= tick {
            let to = if g.by_titan { WHO } else { 0 };
            let m = &mut self.mobs[k];
            let on = m.c.running && m.c.victim >= 0 && (m.c.victim != WHO || self.titan.is_some_and(|t| t.up()));
            if on && m.c.victim != to {
                (m.c.victim, m.c.timeout) = (to, 0);
            }
        }
    }

    fn actions(&mut self, k: usize) {
        let tick = self.tick;
        let m = self.mobs[k];
        let attacking = m.c.victim >= 0 && m.c.running;
        let in_combat = m.attacker && if m.by_titan { self.titan.is_some_and(|t| t.c.running && t.c.victim > 0) } else { self.p.attacking() };
        if !attacking && !in_combat && m.next_walk < tick && self.walk_next(k) {
            return;
        }
        if m.aggressive && !attacking {
            if self.r.next_int(10) > 6 {
                return;
            }
            let at = self.p.w.at();
            if self.in_chamber(at) {
                self.mob_attack(k);
            }
        }
    }

    pub fn world_tick(&mut self) {
        self.packets();
        let n = self.q.len();
        for j in 0..n {
            let keep = match self.q.get(j) {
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
                Pulse::Combat(w) if w as i32 == WHO => {
                    if !self.titan.is_some_and(|t| t.c.running) {
                        false
                    } else if self.titan_combat() {
                        if let Some(t) = self.titan.as_mut() {
                            t.c.running = false;
                            t.c.victim = -1;
                        }
                        false
                    } else {
                        self.titan.is_some_and(|t| t.c.running)
                    }
                }
                Pulse::Follow => {
                    if self.titan.is_some_and(|t| t.up() && t.follow) {
                        self.titan_follow();
                        true
                    } else {
                        self.titan.is_some_and(|t| t.up())
                    }
                }
                Pulse::Death(w, left) if w as i32 == WHO => {
                    if left > 1 {
                        self.q.push(Pulse::Death(w, left - 1));
                    } else {
                        // Familiar.finalizeDeath: dismissed
                        self.titan = None;
                        self.titan_died = true;
                    }
                    false
                }
                Pulse::Combat(w) => {
                    let k = w as usize - 1;
                    if !self.mobs[k].c.running {
                        false
                    } else if self.mob_combat(k) {
                        self.mobs[k].c.running = false;
                        false
                    } else {
                        self.mobs[k].c.running
                    }
                }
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
                Pulse::Item(slot, id, op) => {
                    if op == 0 { self.wield(slot as usize, id) } else { self.consume(slot as usize, id) }
                    false
                }
                Pulse::Death(k, left) => {
                    if left > 1 {
                        self.q.push(Pulse::Death(k, left - 1));
                    } else {
                        let tick = self.tick;
                        let boss = self.cfg.boss_respawn;
                        let m = &mut self.mobs[k as usize];
                        m.died = -1;
                        m.hp = m.max;
                        m.lv = m.fixed;
                        m.respawn = tick + if k == 0 { boss } else { 50 };
                        m.respawning = true;
                        m.c = Combat::default();
                        // a trip's general (seat.rs): GodWarsMinionNPC.finalizeDeath, with the general down a bodyguard
                        // stands again with him; GodwarsBossNPC.finalizeDeath, a bodyguard still waiting stands with him
                        let guards = &self.g.slots[1..];
                        if boss > 0 && k > 0 && guards.contains(&(k as usize)) && self.mobs[0].respawn > tick {
                            self.mobs[k as usize].respawn = self.mobs[0].respawn;
                        }
                        if k == 0 {
                            let at = self.mobs[0].respawn;
                            for &j in guards {
                                if self.mobs[j].respawn >= tick {
                                    self.mobs[j].respawn = at;
                                }
                            }
                        }
                    }
                    false
                }
                Pulse::Hit(h) => {
                    let h = h as usize;
                    let hit = self.hits[h];
                    let gone = |f: &Fight, who: u8| if who as i32 == WHO { !f.titan_up() } else { who > 0 && (f.mobs[who as usize - 1].died >= 0 || f.mobs[who as usize - 1].hp <= 0) };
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
                                if hit.delay == 0 && !hit.impact {
                                    self.knock(&hit);
                                }
                                self.hits[h].live = false;
                                self.land(hit);
                                false
                            } else {
                                self.hits[h].delay = 1;
                                self.hits[h].impact = true;
                                self.knock(&hit);
                                true
                            }
                        }
                    }
                }
            };
            if keep {
                let e = self.q.get(j);
                self.q.push(e);
            }
        }
        self.q.shift(n);
        if self.last_hp >= 0 && self.p.hp < self.last_hp {
            self.taken += self.last_hp - self.p.hp;
        }
        self.last_hp = self.p.hp;
        for k in 0..self.n {
            self.mob_tick(k);
        }
        // R39: the titan, the world's newest NPC, after the chamber's
        self.titan_tick();
        // (a poison hit in the player's timers is the next tick's watch's)
        self.player_tick();
        self.tick += 1;
        let t = self.tick;
        let mut n = 0;
        for j in 0..self.ninc {
            if self.inc[j].0 >= t {
                self.inc[n] = self.inc[j];
                self.inc_src[n] = self.inc_src[j];
                n += 1;
            }
        }
        self.ninc = n;
    }

    /// Kree'arra's knock-back as his ranged is seen land (visualizeImpact): 8 in 10, a tile away from him, inside his chamber.
    fn knock(&mut self, h: &Hit) {
        if !h.knock {
            return;
        }
        if self.r.next_int(10) < 8 {
            let (from, to) = (self.mobs[h.by as usize - 1].w.at(), self.p.w.at());
            let (ox, oy) = ((to.0 - from.0).abs(), (to.1 - from.1).abs());
            let step = if ox > oy { if to.0 > from.0 { (1, 0) } else { (-1, 0) } } else if to.1 < from.1 { (0, -1) } else { (0, 1) };
            let dest = (to.0 + step.0, to.1 + step.1);
            if self.in_chamber(dest) {
                self.p.teleport = Some(dest);
            }
        }
    }

    fn player_tick(&mut self) {
        // its walking queue: a knock-back's tile in place of a step (WalkingQueue.updateTeleport: the queue reset where
        // it stood, a point that stays there for its checks, then the move)
        if let Some(t) = self.p.teleport.take() {
            self.p.w.reset();
            (self.p.w.x, self.p.w.y, self.p.w.moving) = (t.0, t.1, false);
        } else {
            self.p.w.walk();
        }
        // its timers in their order: SkillRestore, the poison, the immunity (a new one's first run set now)
        let tick = self.tick;
        let p = &mut self.p;
        let old = p.restore;
        p.restore += 1;
        if old >= 100 {
            for s in [ATT, DEF, STR, RNG, MAG] {
                p.dynamic[s] += (p.fixed[s] - p.dynamic[s]).signum();
            }
            if p.hp < p.fixed[HP] { // SkillRestore heals a fallen player too (the seat sees its 1 hitpoint)
                // R10: twice under a Max cape (the Hitpoints cape's: SkillRestore.getHealAmount)
                p.hp = (p.hp + if p.max_cape() { 2 } else { 1 }).min(p.fixed[HP]);
            }
            p.restore = 0;
        }
        let old = p.spec_restore;
        p.spec_restore += 1;
        if old >= 50 {
            p.spec_energy = (p.spec_energy + 10).min(100);
            p.spec_restore = 0;
        }
        if p.poison > 0 {
            if p.poison_next < 0 {
                p.poison_next = tick + 30;
            } else if p.poison_next <= tick {
                let hit = ((p.poison + 4) / 5).min(p.hp);
                p.poison -= 1;
                p.poison_next = tick + 30;
                if hit > 0 && !p.dead {
                    p.hp -= hit;
                    if p.hp < 1 {
                        self.player_died();
                    }
                }
            }
        }
        // R10: an overload's run (Overload.Active): a hit of 10 every 2 ticks until 5 have landed (never below 1 hitpoint),
        // the boost every 25, and after 500 the boosted levels back and its hitpoints given back
        let p = &mut self.p;
        if p.ov == 2 && p.ov_next <= tick {
            p.ov_elapsed += 1;
            if p.ov_hits < 5 && p.ov_elapsed % 2 == 0 {
                p.ov_hits += 1;
                let hit = 10.min(p.hp - 1);
                if hit > 0 {
                    p.ov_dealt += hit;
                    p.hp -= hit;
                }
            }
            if p.ov_elapsed % 25 == 0 {
                overload_boost(p);
            }
            if p.ov_elapsed < 500 {
                p.ov_next = tick + 1;
            } else {
                for s in [ATT, STR, DEF, RNG, MAG] {
                    p.dynamic[s] = p.dynamic[s].min(p.fixed[s]);
                }
                p.hp = (p.hp + p.ov_dealt).min(p.fixed[HP]).max(p.hp);
                p.ov = 0;
            }
        }
        if p.ov == 1 {
            p.ov = 2;
            p.ov_next = tick + 1;
        }
        if p.immune > 0 {
            if p.immune_next < 0 {
                p.immune_next = tick + 1;
            } else if p.immune_next <= tick {
                p.immune -= 1;
                p.immune_next = tick + 1;
            }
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

    /// Boss.destination: where move `m` walks to.
    fn destination(&self, mv: i32) -> Option<(i32, i32)> {
        let me = self.p.w.at();
        let boss = if self.alive(0) { Some(self.mobs[0].w.at()) } else { None };
        let c = self.g.chamber;
        let inside = |x: i32, y: i32| (x.clamp(0, c.0), y.clamp(0, c.1));
        let to = match mv {
            1 => [(0, 0), (c.0, 0), (0, c.1), (c.0, c.1)].into_iter().fold(None, |best: Option<(i32, i32)>, k| match best {
                Some(bb) if cheb(me, bb) <= cheb(me, k) => Some(bb),
                _ => Some(k),
            }),
            2 => boss.map(|bo| {
                let sx = (me.0 - bo.0).signum();
                let dx = if sx != 0 || me.1 != bo.1 { sx } else { 1 };
                let dy = (me.1 - bo.1).signum();
                inside(bo.0 + 5 * dx, bo.1 + 5 * dy)
            }),
            3 => boss,
            4 => Some(self.g.start),
            _ => None,
        };
        to.filter(|&t| t != me)
    }

    fn reach(&self, k: usize) -> bool {
        let m = &self.mobs[k];
        let (s, (x, y), (nx, ny)) = (m.size, self.p.w.at(), m.w.at());
        let in_x = x >= nx && x < nx + s;
        let in_y = y >= ny && y < ny + s;
        (in_x && (y == ny - 1 || y == ny + s)) || (in_y && (x == nx - 1 || x == nx + s))
    }

    /// Boss.inRange: melee next to it, ranged 1-7 tiles off its footprint.
    fn in_range(&self, k: usize) -> bool {
        if !self.kit().ranged {
            return self.reach(k);
        }
        let m = &self.mobs[k];
        let (p, n, s) = (self.p.w.at(), m.w.at(), m.size);
        let dx = 0.max((n.0 - p.0).max(p.0 - (n.0 + s - 1)));
        let dy = 0.max((n.1 - p.1).max(p.1 - (n.1 + s - 1)));
        (1..=7).contains(&dx.max(dy))
    }

    /// Boss.useful.
    fn useful(&self) -> [bool; 8] {
        let p = &self.p;
        let most = |s: usize| p.fixed[s] + (p.fixed[s] as f64 * 0.15).floor() as i32 + 5;
        let ranged = self.kit().ranged;
        [p.dynamic[ATT] + 1 < most(ATT), p.dynamic[STR] + 1 < most(STR), p.dynamic[DEF] + 1 < most(DEF), p.prayer_points < p.fixed[PRAY] as f64, p.hp < p.fixed[HP],
            [ATT, STR, DEF].iter().any(|&s| p.dynamic[s] < p.fixed[s]) || (ranged && p.dynamic[RNG] < p.fixed[RNG]) || p.prayer_points < p.fixed[PRAY] as f64,
            p.dynamic[RNG] + 1 < p.fixed[RNG] + (p.fixed[RNG] as f64 * 0.10).floor() as i32 + 4, p.poisoned()]
    }

    pub fn masks(&self, m: &mut [i8]) {
        let tick = self.tick;
        let p = &self.p;
        let kit = self.kit();
        let live = !p.dead;
        let i = |v: bool| v as i8;
        let hittable = kit.ranged || self.g.meleeable;
        let targets: [bool; 4] = std::array::from_fn(|j| live && self.alive(self.g.slots[j]) && hittable);
        let any = targets.iter().any(|&t| t);
        let pts = p.prayer_points > 0.0;
        m[0] = 1;
        m[1] = i(any && kit.main.iter().all(|&id| p.has(id)));
        m[2] = i(any && p.spec_ok(kit));
        m[3] = 1;
        for j in 0..4 {
            m[4 + j] = i(targets[j]);
        }
        m[8] = 1;
        for k in 0..3 {
            m[9 + k] = i(live && pts && !p.praying(OVERHEADS[k]));
        }
        m[12] = i(OVERHEADS.iter().any(|&o| p.praying(o)));
        m[13] = 1;
        m[14] = i(live && pts && !p.praying(kit.boost));
        m[15] = i(p.praying(kit.boost));
        m[16] = 1;
        let good = self.useful();
        for k in 0..8 {
            m[17 + k] = i(live && kit.potions[k] > 0 && p.can_drink(tick) && good[k] && p.doses(k) > 0);
        }
        let hurt = p.hp < p.fixed[HP];
        let (fish, karambwans) = (p.fish(), p.count(KARAMBWAN));
        m[25] = 1;
        m[26] = i(live && hurt && fish > 0 && p.can_eat(tick));
        m[27] = i(live && hurt && karambwans > 0 && p.can_combo(tick));
        m[28] = i(live && hurt && fish > 0 && karambwans > 0 && p.can_eat(tick));
        m[29] = 1;
        for mv in 1..5 {
            m[29 + mv as usize] = i(live && self.destination(mv).is_some());
        }
    }

    fn click(&mut self, ids: &[i32], op: u8) -> bool {
        for &id in ids {
            if let Some(s) = self.p.slot_of(id) {
                self.packets.push(Packet::Item(s as u8, id, op));
                return true;
            }
        }
        false
    }

    /// Boss.act.
    pub fn act(&mut self, a: &[i32]) {
        if self.p.dead {
            return;
        }
        let kit = self.kit();
        let hittable = kit.ranged || self.g.meleeable;
        let attack = if (1..=2).contains(&a[0]) { a[0] } else { 0 };
        let target = if attack > 0 && (1..=4).contains(&a[1]) && hittable && self.alive(self.g.slots[a[1] as usize - 1]) { Some(self.g.slots[a[1] as usize - 1]) } else { None };
        let mut wielded = false;
        if target.is_some() {
            let ids = if attack == 1 { kit.main } else { kit.special };
            for &id in ids {
                if !self.p.wears(id) && self.click(&[id], 0) {
                    wielded = true;
                }
            }
        }
        let food = a[5];
        // Boss.eats: an own kit's food (R10), else the kit's sharks and the floor's manta rays; then the floor's food
        let eats: &[i32] = match self.p.own { Some(o) => &o.eats, None => &[SHARK, MANTA] };
        if (food == 1 || food == 3) && !self.click(eats, 1) {
            self.click(&crate::floor::EAT_IDS, 1);
        }
        if (1..=8).contains(&a[4]) && kit.potions[a[4] as usize - 1] > 0 {
            let k = a[4] as usize - 1;
            // Boss.act: an own kit's variants, the strongest first, each from its last dose (R10)
            let ids: Vec<i32> = match self.p.own { Some(o) => o.drinks[k].iter().flat_map(|g| g.iter().rev().copied()).collect(), None => vec![POTIONS[k][3], POTIONS[k][2], POTIONS[k][1], POTIONS[k][0]] };
            if !self.click(&ids, 1) && k == 0 && self.p.own.is_none() {
                let c = crate::floor::COMBAT;
                self.click(&[c[3], c[2], c[1], c[0]], 1);
            }
        }
        if food == 2 || food == 3 {
            self.click(&[KARAMBWAN], 1);
        }
        match a[2] {
            k @ 1..=3 => {
                let pr = OVERHEADS[k as usize - 1];
                if !self.p.praying(pr) && self.p.prayer_points > 0.0 {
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
        match a[3] {
            1 => if !self.p.praying(kit.boost) && self.p.prayer_points > 0.0 { self.p.toggle(kit.boost) },
            2 => if self.p.praying(kit.boost) { self.p.toggle(kit.boost) },
            _ => {}
        }
        if target.is_some() {
            if attack == 2 && !self.p.spec_on {
                if wielded { self.respec = true } else if self.p.spec_ok(kit) { self.p.spec_on = true }
            } else if attack == 1 && self.p.spec_on {
                self.p.spec_on = false;
            }
        }
        if let Some(to) = self.destination(a[6]).or_else(|| crate::path::tile_to(self.ground(), self.p.w.at(), a.get(7))) {
            self.packets.push(Packet::Walk(to.0, to.1));
            return;
        }
        if let Some(k) = target {
            if wielded {
                self.reattack = k as i32;
            } else if !(self.p.attacking() && self.p.c.victim == k as i32 + 1) {
                self.attack(k);
            }
        }
    }

    fn remaining(&self) -> f64 {
        self.hp[0] as f64 / 255.0
    }

    /// Boss.settle: what the step paid.
    pub fn settle(&mut self) -> Out {
        self.steps += 1;
        self.ticks += 1;
        let kit = self.kit();
        if !self.p.dead {
            if self.respec {
                self.respec = false;
                if !self.p.spec_on && self.p.equip[3].id == kit.special[0] && self.p.spec_energy >= kit.spec_cost {
                    self.p.spec_on = true;
                }
            }
            if self.reattack >= 0 {
                let k = self.reattack as usize;
                self.reattack = -1;
                if self.alive(k) {
                    self.attack(k);
                }
            }
        }
        let (mut dealt_boss, mut dealt_minions, mut kills) = (0, 0, 0);
        for j in 0..4 {
            let k = self.g.slots[j];
            let now = if self.alive(k) { self.mobs[k].hp } else { 0 };
            let fell = (self.hp[j] - now).max(0);
            if j == 0 {
                dealt_boss = fell;
            } else {
                dealt_minions += fell;
                if self.hp[j] > 0 && now == 0 {
                    kills += 1;
                }
            }
            self.hp[j] = now;
        }
        let taken = self.taken;
        self.taken = 0;
        self.dealt_boss += dealt_boss;
        self.minion_kills += kills;
        self.taken_all += taken;
        let (food, doses) = (self.p.food(), self.p.all_doses(kit));
        let ate = (self.food - food).max(0);
        let drank = (self.doses - doses).max(0);
        (self.food, self.doses) = (food, doses);
        self.ate_all += ate;
        self.drank_all += drank;
        let died = self.p.dead;
        let killed = !died && self.present(0) && self.hp[0] == 0;
        let share = dealt_boss as f64 / 255.0;
        let parts = [if killed { KILL } else { 0.0 }, DAMAGE * share, if died { DEATH } else { 0.0 } - 0.0, SUPPLY * (ate + drank) as f64, TIME * 1.0];
        let r = parts.iter().sum::<f64>();
        let terminated = killed || died;
        let truncated = !terminated && self.ticks >= BUDGET;
        self.done = terminated || truncated;
        self.returned += r;
        self.ev = [dealt_boss as f64 / 50.0, dealt_minions as f64 / 50.0, taken as f64 / 50.0, kills as f64, ate as f64, drank as f64, 1.0 / 8.0];
        let mut out = Out { reward: r, terminated, truncated, info: [0.0; INFO] };
        let i = &mut out.info;
        i[0] = dealt_boss as f32;
        i[1] = taken as f32;
        i[2] = killed as i32 as f32;
        i[3] = died as i32 as f32;
        i[5] = self.steps as f32;
        i[6] = self.ticks as f32;
        i[7] = self.returned as f32;
        i[8] = self.minion_kills as f32;
        i[9] = truncated as i32 as f32;
        i[10] = self.remaining() as f32;
        i[11] = self.dealt_boss as f32;
        i[12] = self.taken_all as f32;
        i[13] = self.ate_all as f32;
        i[14] = self.drank_all as f32;
        i[15] = self.p.hp as f32;
        i[16] = if self.prayed[2] > 0.0 { (self.prayed[1] / self.prayed[2]) as f32 } else { 0.0 };
        i[17] = self.prayed[0] as f32;
        i[18] = dealt_minions as f32;
        for s in 0..6 {
            i[19 + s] = self.taken_by[s] as f32;
        }
        self.prayed[0] = 0.0;
        out
    }

    fn incoming(&self) -> ([(i32, i32, i32); 16], usize) {
        let t = self.tick;
        let mut v = [(0, 0, 0); 16];
        let mut n = 0;
        for &s in &self.inc[..self.ninc] {
            if s.0 >= t {
                v[n] = s;
                n += 1;
            }
        }
        v[..n].sort_by_key(|s| s.0);
        (v, n)
    }

    /// Boss.observe in the God Wars space and privileged: each column worked out as a double and written as a float.
    pub fn observe(&self, row: &mut [f32]) {
        let t = self.tick;
        let p = &self.p;
        let kit = self.kit();
        let g = self.g;
        let at = p.w.at();
        let mut c = 0;
        let mut put = |row: &mut [f32], v: f64| {
            row[c] = v as f32;
            c += 1;
        };
        let wait = |x: i32, n: i32| (x - t).max(0) as f64 / n as f64;
        // general: which of the four, the boss's styles, melee reaches it, the kit ranged
        for k in 0..4 {
            put(row, b(k == g.index));
        }
        for s in g.styles {
            put(row, b(s));
        }
        put(row, b(g.meleeable));
        put(row, b(kit.ranged));
        // self
        let attacking = p.attacking();
        put(row, p.hp as f64 / 99.0);
        put(row, p.fixed[HP] as f64 / 99.0);
        put(row, p.prayer_points / 99.0);
        put(row, p.fixed[PRAY] as f64 / 99.0);
        put(row, p.spec_energy as f64 / 100.0);
        put(row, b(p.spec_on));
        put(row, wait(p.c.next_attack, 8));
        put(row, wait(p.next_eat + 1, 3));
        put(row, wait(p.next_consume + 1, 3));
        put(row, wait(p.next_drink + 1, 3));
        put(row, b(attacking));
        let target = if attacking { self.slot(p.c.victim as usize - 1).map_or(0, |j| j + 1) } else { 0 };
        for k in 0..5 {
            put(row, b(k == target));
        }
        for o in OVERHEADS {
            put(row, b(p.praying(o)));
        }
        put(row, b(p.praying(kit.boost)));
        for s in [ATT, STR, DEF] {
            put(row, p.dynamic[s] as f64 / 99.0);
        }
        for s in [ATT, STR, DEF] {
            put(row, (p.dynamic[s] - p.fixed[s]) as f64 / 20.0);
        }
        put(row, b(p.equip[3].n > 0 && p.equip[3].id == kit.main[0]));
        put(row, b(p.equip[3].n > 0 && p.equip[3].id == kit.special[0]));
        put(row, at.0 as f64 / 16.0);
        put(row, at.1 as f64 / 16.0);
        put(row, b(p.w.moving));
        // Boss.observe: an own kit's food is every food it carried at the start (Boss.fish), a trained kit's its sharks
        let food = match self.p.own { Some(o) => o.eats.iter().map(|&id| p.count(id)).sum(), None => p.count(SHARK) };
        put(row, per(food, kit.foods));
        put(row, per(p.count(KARAMBWAN), kit.combos));
        for k in 0..8 {
            put(row, if kit.potions[k] > 0 { p.doses(k) as f64 / (4.0 * kit.potions[k] as f64) } else { 0.0 });
        }
        put(row, p.free_slots() as f64 / 28.0);
        let (inc, ninc) = self.incoming();
        let inc = &inc[..ninc];
        match inc.first() {
            Some(&(lands, style, _)) => {
                put(row, (lands - t + 1) as f64 / 8.0);
                for s in 0..3 {
                    put(row, b(s == style));
                }
            }
            None => {
                for _ in 0..4 {
                    put(row, 0.0);
                }
            }
        }
        put(row, inc.len().min(4) as f64 / 4.0);
        put(row, self.dealt_boss as f64 / 255.0);
        put(row, self.taken_all as f64 / 200.0);
        put(row, self.ticks as f64 / BUDGET as f64);
        put(row, p.dynamic[RNG] as f64 / 99.0);
        put(row, (p.dynamic[RNG] - p.fixed[RNG]) as f64 / 20.0);
        put(row, b(p.poisoned()));
        put(row, kit.spec_cost as f64 / 100.0);
        // npcs
        for j in 0..4 {
            let k = g.slots[j];
            if !self.present(k) {
                for _ in 0..17 {
                    put(row, 0.0);
                }
                continue;
            }
            let m = &self.mobs[k];
            let up = self.alive(k);
            put(row, b(up));
            put(row, if up { m.hp as f64 / m.max.max(1) as f64 } else { 0.0 });
            put(row, (if up { m.hp } else { 0 }) as f64 / 255.0);
            put(row, (m.w.x - at.0) as f64 / 16.0);
            put(row, (m.w.y - at.1) as f64 / 16.0);
            put(row, cheb(m.w.at(), at) as f64 / 16.0);
            put(row, b(up && self.reach(k)));
            put(row, b(up && m.c.running && m.c.victim == 0));
            put(row, if up { wait(m.c.next_attack, 8) } else { 0.0 });
            let sw = if m.swing[0] >= 0 { Some(m.swing) } else { None };
            put(row, b(sw.map_or(false, |s| s[0] >= self.since)));
            for s in 0..3 {
                put(row, b(sw.map_or(false, |x| x[1] == s)));
            }
            put(row, sw.map_or(1.0, |s| (t - s[0]).min(16) as f64 / 16.0));
            put(row, if up { 0.0 } else { wait(m.respawn, 50).min(1.0) });
            put(row, 1.0 - m.lv[DEF] as f64 / m.fixed[DEF].max(1) as f64);
            put(row, b(up && self.in_range(k)));
        }
        for v in self.ev {
            put(row, v);
        }
        let hp = |j: usize| { let k = g.slots[j]; if self.alive(k) { self.mobs[k].hp } else { 0 } };
        put(row, hp(0) as f64 / 255.0);
        for j in 1..4 {
            put(row, hp(j) as f64 / 150.0);
        }
        put(row, if self.present(0) { self.mobs[0].lv[DEF] } else { 0 } as f64 / 250.0);
        put(row, inc.iter().map(|s| s.2).sum::<i32>() as f64 / 100.0);
        put(row, self.ticks as f64 / BUDGET as f64);
        put(row, self.minion_kills as f64 / 3.0);
    }

    /// The episode's first row and masks: the chamber's reset and the fixture, then a tick.
    pub fn restart(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.begin();
        self.world_tick();
        self.first();
        self.observe(row);
        self.masks(mask);
        self.since = self.tick;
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
        self.since = self.tick;
        out
    }

    /// The weapon's style as the engine's test set it (an F line's), its bonuses again.
    pub fn restyle(&mut self, style: i32, bonus_type: i32) {
        self.p.worn_changed(true);
        (self.p.style, self.p.bonus_type) = (style, bonus_type);
    }

    /// <key>_data.txt's F line for NPC `k`: the main attack's accuracy, the NPC's defence against it, the top hits (melee:
    /// the weapon's, Warstrike's; ranged: the shot's, a diamond bolt's pierce, Descent of Darkness's with dragon arrows);
    /// the NPC's accuracy by style, the player's defence against each, its top hits.
    pub fn rolls_at(&self, k: usize) -> Vec<i32> {
        let r = self.p.rolls();
        let m = &self.mobs[k];
        let mine = if self.kit().ranged {
            vec![r.ranged_accuracy(), m.defence(1, 4), r.ranged_max(1.0, false), (r.ranged_max(1.0, false) as f64 * 1.15) as i32, r.ranged_max(1.5, false)]
        } else {
            vec![r.melee_accuracy(), m.defence(0, self.p.bonus_type), r.melee_max(1.0), (r.melee_max(1.1) as f64 * 1.1) as i32, 0]
        };
        let d = data().npc(m.id);
        mine.into_iter().chain([m.accuracy(0), m.accuracy(1), m.accuracy(2), r.defence(d.bonus_type), r.defence(d.bonus_type), r.magic_defence(), m.max_hit(0, 1.0), m.max_hit(1, 1.0),
            m.max_hit(2, 1.0)]).collect()
    }
}

/// N chambers of one general stepped together: rows and masks into the caller's arrays, a chamber a row.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    pub fn new(g: &'static Gen, n: usize, seed: i64, cfg: Cfg, threads: usize) -> Kernel {
        Kernel { fights: (0..n).map(|k| Fight::new(g, seed, k as i64, cfg)).collect(), threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)) }
    }

    fn each<F: Fn(&mut Fight, &mut [f32], &mut [i8], usize) -> Out + Sync, T: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], f: F, sink: T) {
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

    /// Every chamber's first episode: the player's restore counters (stats, special energy) as a world's logins leave
    /// them, one two ticks after another (agent a of n has run 2(n - a) ticks: the golden files' R lines).
    pub fn reset_to<T: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: T) {
        let n = self.fights.len() as i32;
        self.each(rows, masks, |f, row, mask, k| {
            let c = 2 * (n - k as i32);
            (f.p.restore, f.p.spec_restore) = (c % 101, c % 51);
            f.restart(row, mask)
        }, sink);
    }

    /// `acts`: seven heads a chamber; a negative first head starts that chamber's episode over.
    pub fn step_to<T: Fn(usize, &Out) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: T) {
        self.each(rows, masks, |f, row, mask, k| {
            let a = &acts[k * 7..k * 7 + 7];
            if a[0] < 0 { f.restart(row, mask) } else { f.step(a, row, mask) }
        }, sink);
    }
}

/// The seat's room (rl/kernel/src/seat.rs) over a general's fight, in the `boss_gwd` space.
impl crate::seat::Room for Fight {
    fn tape(&mut self, on: bool) {
        self.tape = on.then(crate::tape::Tape::new);
    }
    fn tape_json(&self) -> String {
        self.tape.as_ref().map_or_else(|| "[]".to_string(), |t| t.json())
    }
    fn tape_frame(&mut self, fams: &[crate::tape::Familiar]) {
        use crate::tape::{Actor, Familiar};
        let z = if self.g.boss == ZILYANA.boss { 0 } else { 2 };
        let Some(mut t) = self.tape.take() else { return };
        t.map(|a| if a == WHO { self.n as i32 + 1 } else { a });
        let p = &self.p;
        let at = p.w.at();
        let mut actors = vec![Actor { x: self.g.corner.0 + at.0, y: self.g.corner.1 + at.1, z, hp: p.hp, max: p.fixed[HP], target: if p.attacking() { p.c.victim } else { -1 }, id: -1, shown: true,
            worn: p.equip.map(|s| if s.n > 0 { s.id } else { -1 }), prayers: &p.prayers[..p.nprayers], inv: &p.inv,
            prayer: [p.prayer_points as i32, p.fixed[crate::data::PRAY]], spec: p.spec_energy, venge: 0 }];
        for k in 0..self.n {
            let m = &self.mobs[k];
            let at = m.w.at();
            let shown = !self.gone[k] && (m.died >= 0 || m.respawn <= self.tick && m.hp > 0);
            actors.push(Actor { x: self.g.corner.0 + at.0, y: self.g.corner.1 + at.1, z, hp: m.hp, max: m.max, target: if !m.c.running { -1 } else if m.c.victim == WHO { self.n as i32 + 1 } else { m.c.victim }, id: m.id, shown,
                worn: [-1; 14], ..Actor::default() });
        }
        let fam = fams.first().unwrap_or(&Familiar::EMPTY);
        actors.push(Actor { x: self.g.corner.0 + fam.at.0, y: self.g.corner.1 + fam.at.1, z, hp: -1, max: -1, target: -1, id: fam.id, shown: fam.out, inv: if fam.out && matches!(fam.id, 6873 | 6815) { &fam.bob } else { &[] }, worn: [-1; 14], ..Actor::default() });
        t.frame(self.tick, &actors, "");
        self.tape = Some(t);
    }
    fn boss(&self) -> usize {
        self.g.index
    }
    fn layout(&self) -> crate::seat::Layout {
        crate::seat::Layout::Gwd
    }
    fn width(&self) -> usize {
        ROW
    }
    fn mask_width(&self) -> usize {
        MASKS
    }
    fn whole(&self) -> i32 {
        255
    }
    fn forms(&self) -> i32 {
        1
    }
    fn kings(&self) -> usize {
        1
    }
    fn targets(&self) -> usize {
        4
    }
    fn potions(&self) -> usize {
        8
    }
    fn reseed(&mut self, seed: i64, restore: i32, spec_restore: i32) {
        let s = seed.wrapping_mul(1_000_003);
        (self.r, self.m) = (JavaRandom::new(mix(s)), JavaRandom::new(mix(s + 1)));
        (self.p.restore, self.p.spec_restore) = (restore, spec_restore);
    }
    fn clocks(&self) -> (i32, i32) {
        (self.p.restore, self.p.spec_restore)
    }
    fn set_clocks(&mut self, c: (i32, i32)) {
        (self.p.restore, self.p.spec_restore) = c;
    }
    fn begin(&mut self, refit: bool) {
        let (at, r, drain, moving) = (self.p.w.at(), self.r.clone(), self.p.prayer_ticks, self.p.w.moving);
        Fight::begin(self);
        self.door = None;
        if refit {
            // the prayer drain's count is the character's: no tick with every prayer off comes between (Prayer.tick)
            self.p.prayer_ticks = drain;
            // a restock's chamber reset draws nothing from the episode's generator (seat.txt's hours: an episode's start does)
            self.r = r;
            // the new kit is laid out where the player stands; the teleport to the door lands with the next tick
            self.door = Some(self.p.w.at());
            self.p.w = Walker::new(at.0, at.1);
            // the walking queue's last update stands till the next (a player that fell mid-step still shows it moving)
            self.p.w.moving = moving;
        }
    }
    fn outfit(&mut self, levels: [i32; 5], supplies: f64) {
        let kit = self.kit();
        let p = &mut self.p;
        for (k, s) in [ATT, STR, DEF, HP, PRAY].into_iter().enumerate() {
            if levels[k] > 0 {
                p.fixed[s] = levels[k];
                p.dynamic[s] = levels[k];
            }
        }
        p.hp = ((p.fixed[HP] as f64) * (1.0 - self.cfg.hp)).round().max(1.0) as i32;
        p.prayer_points = ((p.fixed[PRAY] as f64) * (1.0 - self.cfg.prayer)).round();
        if supplies < 1.0 {
            // the fixture's pack with its supplies scaled, each rounded (Player::new's order)
            p.inv = [Slot::default(); 28];
            let mut s = 0;
            let mut put = |p: &mut Player, id: i32, n: i32, stack: bool| {
                if stack {
                    p.inv[s] = Slot { id, n };
                    s += 1;
                } else {
                    for _ in 0..n {
                        p.inv[s] = Slot { id, n: 1 };
                        s += 1;
                    }
                }
            };
            let share = |n: i32| ((n as f64 * supplies) + 0.5).floor().max(0.0) as i32;
            put(p, kit.special[0], 1, false);
            for &(id, n) in kit.packed {
                put(p, id, n, true);
            }
            for k in 0..8 {
                put(p, POTIONS[k][0], share(kit.potions[k]), false);
            }
            put(p, SHARK, share(kit.foods), false);
            put(p, KARAMBWAN, share(kit.combos), false);
        }
        self.last_hp = self.p.hp;
    }
    fn world_tick(&mut self) {
        Fight::world_tick(self);
    }
    fn land(&mut self) {
        if let Some((x, y)) = self.door.take() {
            self.p.w = Walker::new(x, y);
        }
    }
    fn act(&mut self, a: &[i32]) {
        Fight::act(self, a);
    }
    fn resume(&mut self) {
        let kit = self.kit();
        if self.respec {
            self.respec = false;
            if !self.p.spec_on && self.p.equip[3].id == kit.special[0] && self.p.spec_energy >= kit.spec_cost {
                self.p.spec_on = true;
            }
        }
        if self.reattack >= 0 {
            let k = self.reattack as usize;
            self.reattack = -1;
            if self.alive(k) {
                self.attack(k);
            }
        }
    }
    fn mark(&mut self) {
        self.since = self.tick;
    }
    fn tick(&self) -> i32 {
        self.tick
    }
    fn hp(&self, s: usize) -> Option<i32> {
        let k = *self.g.slots.get(s)?;
        self.present(k).then(|| if self.alive(k) { self.mobs[k].hp } else { 0 })
    }
    fn form(&self) -> i32 {
        0
    }
    fn dead(&self) -> bool {
        self.p.dead
    }
    fn hitpoints(&self) -> i32 {
        self.p.hp
    }
    fn supplies(&self) -> (i32, i32) {
        (self.p.food(), self.p.all_doses(self.kit()))
    }
    fn items(&self, each: &mut dyn FnMut(i32, i32)) {
        for s in self.p.inv.iter().chain(self.p.equip.iter()).filter(|s| s.n > 0) {
            each(s.id, s.n);
        }
    }
    fn vials(&self) -> i32 {
        self.p.count(VIAL)
    }
    fn body(&mut self) -> crate::seat::Body<'_> {
        let p = &mut self.p;
        crate::seat::Body { max_hp: p.fixed[HP], inv: &mut p.inv, hp: &mut p.hp, summoning: &mut p.summoning, summoning_max: &mut p.summoning_max,
            defence: &mut p.dynamic[DEF], defence_max: p.fixed[DEF] }
    }
    fn arms(&self) -> ([(f64, i32); 3], [i32; 7]) {
        let (p, kit) = (&self.p, self.kit());
        let up = |k: &usize| self.alive(*k);
        let foe = if p.attacking() && p.c.victim > 0 && p.c.victim != WHO { Some(p.c.victim as usize - 1) } else { self.g.slots.iter().copied().filter(up).min_by_key(|&k| cheb(self.mobs[k].w.at(), p.w.at())) };
        let foe = foe.map(|k| { let m = &self.mobs[k]; [m.defence(0, 0), m.defence(0, 1), m.defence(0, 2), 1, m.defence(1, 4)] });
        let arms = crate::build::Arms { equip: &p.equip, has: &|id| p.has(id), main: kit.main, special: kit.special, now: &p.dynamic, fixed: &p.fixed, boost: kit.boost, casts: None };
        (arms.styles(foe), p.fixed)
    }
    fn equip(&mut self, own: &'static crate::kits::Own) {
        self.p.own = Some(own);
    }
    fn draw_kit(&mut self, att: i32, def: i32, tank: bool) {
        self.drawn = Some(crate::kits::proper_gwd(self.cfg.kit.unwrap_or(self.g.kit), att, def, tank));
    }
    fn summoning(&self) -> i32 {
        self.p.summoning
    }
    fn npc(&self, s: usize) -> Option<(i32, (i32, i32))> {
        let k = *self.g.slots.get(s)?;
        self.present(k).then(|| (self.mobs[k].id, self.mobs[k].w.at()))
    }
    fn walk(&mut self, to: (i32, i32)) {
        self.packets.push(Packet::Walk(to.0, to.1));
    }
    fn kit_potions(&self) -> [i32; 8] {
        self.kit().potions
    }
    fn drop_vial(&mut self) {
        if let Some(s) = self.p.inv.iter().position(|s| s.n > 0 && s.id == VIAL) {
            self.p.inv[s] = Slot::default();
        }
    }
    fn titan_in(&mut self) {
        Fight::titan_in(self);
    }
    fn titan_out(&mut self) {
        self.titan = None;
    }
    fn titan_ok(&self) -> bool {
        true
    }
    fn titan(&self) -> Option<(i32, (i32, i32), bool)> {
        let t = self.titan?;
        Some((t.hp, t.w.at(), t.up() && (0..self.n).any(|k| self.mobs[k].c.running && self.mobs[k].c.victim == WHO && self.alive(k))))
    }
    fn titan_died(&mut self) -> bool {
        std::mem::replace(&mut self.titan_died, false)
    }
    fn titan_special(&mut self) -> bool {
        Fight::titan_special(self)
    }
    fn titan_ready(&self) -> bool {
        self.titan.is_some_and(|t| t.up() && !t.pending(self.tick)) && self.titan_target().is_some_and(|v| self.titan_can(v))
    }
    fn cast(&mut self) {
        self.p.stop_combat();
        self.p.current = 0;
        self.p.walk_on = false;
    }
    fn boost_open(&self) -> bool {
        let d = &data().prayers[self.kit().boost as usize];
        self.p.fixed[PRAY] >= d.level && self.p.fixed[DEF] >= d.def_req
    }
    fn take_taken(&mut self) -> i32 {
        std::mem::take(&mut self.taken)
    }
    fn prayed(&mut self) -> &mut [f64; 3] {
        &mut self.prayed
    }
    fn prayed_by(&mut self) -> &mut [f64; 3] {
        &mut self.prayed_by
    }
    fn taken_by(&self) -> [i32; 8] {
        std::array::from_fn(|s| if s < 6 { self.taken_by[s] } else { 0 })
    }
    fn show(&mut self, dealt_boss: i32, taken_all: i32, minion_kills: i32, ev: [f64; 7], _form: i32, _downed: [bool; 5]) {
        (self.dealt_boss, self.taken_all, self.minion_kills, self.ev) = (dealt_boss, taken_all, minion_kills, ev);
    }
    fn observe(&self, row: &mut [f32]) {
        Fight::observe(self, row);
    }
    fn masks(&self, m: &mut [i8]) {
        Fight::masks(self, m);
    }
    /// The soonest hit on its way, as Boss.swung marks it: K'ril's slam a special through protection prayers,
    /// Kree'arra's ranged a special (its knock-back), a general's attack at the whole chamber an area one.
    fn incoming(&self) -> crate::seat::Kind {
        let t = self.tick;
        let Some(j) = (0..self.ninc).filter(|&j| self.inc[j].0 >= t).min_by_key(|&j| self.inc[j].0) else { return [0.0; 4] };
        let ((_, style, _), (by, most, through)) = (self.inc[j], self.inc_src[j]);
        self.kind(by as usize, style, most, through)
    }
    fn swing(&self, s: usize) -> crate::seat::Kind {
        let k = self.g.slots[s];
        let m = &self.mobs[k];
        if m.swing[0] >= 0 { self.kind(k, m.swing[1], m.swing[4], m.through) } else { [0.0; 4] }
    }
    fn ranged(&self) -> [f64; 2] {
        [self.p.dynamic[RNG] as f64 / 99.0, (self.p.dynamic[RNG] - self.p.fixed[RNG]) as f64 / 20.0]
    }
    fn trace(&self) -> (i32, f64, i32, i32, i32, String) {
        let npcs: Vec<String> = self.g.slots.iter().map(|&k| { let m = &self.mobs[k]; format!("{}:{}:{}:{}:{}", m.id, m.hp.max(0), m.w.x, m.w.y, (m.died < 0 && m.respawn <= self.tick) as i32) }).collect();
        (self.p.hp, self.p.prayer_points, self.p.spec_energy, self.p.w.x, self.p.w.y, npcs.join(";"))
    }
    fn site(&self) -> (&'static Ground, (i32, i32), Option<((i32, i32), i32)>, i32) {
        (self.ground(), self.p.w.at(), self.alive(0).then(|| (self.mobs[0].w.at(), self.mobs[0].size)), if self.kit().ranged { 7 } else { 0 })
    }
}

impl Fight {
    /// A swing's kind (Boss.swung): by mob `k` in `style`, its max hit, through protection prayers.
    fn kind(&self, k: usize, style: i32, most: i32, through: bool) -> crate::seat::Kind {
        let boss = k == 0;
        // Boss.General's areaStyles: Zilyana's magic, Kree'arra's ranged and magic
        let area = boss && match self.g.key {
            "zilyana" => style == 2,
            "kreearra" => style >= 1,
            _ => false,
        };
        [b(through || (boss && self.g.key == "kreearra" && style == 1)), b(area), b(through), most as f64 / 99.0]
    }
}
