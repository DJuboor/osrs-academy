//! General Graardor (platform.rl.Boss's boss_graardor, the `boss` space) as a batch of fights: one player in the 2009
//! Bandos kit (whip and rune defender, a Bandos godsword for Warstrike, Bandos chestplate and tassets; a super attack,
//! strength and defence, five prayer potions, three Saradomin brews, two super restores, ten sharks, three karambwans;
//! 99s) against the boss and his three sergeants in a copy of the chamber of the player's own, each run by its own AI:
//! aggression (AggressiveHandler: 7 ticks in 10 a target is looked for while idle), the boss's melee or the ranged slam
//! (GWDGraardorSwingHandler: 7 in 10 melee, a melee roll out of reach an idle turn as he walks in; the slam's rocks land 1 + 0.3 a
//! tile after it, the overhead read as they land), Strongstack's melee, Steelwill's magic (DefaultCombatSpell),
//! Grimspike's ranged; a sergeant's death sequence and its respawn 50 ticks on; the boss's battle cries and an idle
//! boss's walk, and the three nameless NPCs the chamber's spawns make, which walk about and draw (their draws are the
//! chamber's: Rolls.area). One fight a record, stepped a tick a call.
//!
//! The ground is the chamber's copy's (boss_data.txt's `chamber` lines, from the chamber's south-west corner);
//! coordinates here are from that corner.

use crate::data::{data, Item, ATT, DEF, HP, MAG, PRAY, RNG, STR};
use crate::duel::{Pool, Slot, P_MAGIC, P_MELEE, P_MISSILES, P_PIETY, VIAL};
use crate::formulas::{chance, Rolls, LONG_RANGE};
use crate::path::{border, cheb, clipped, dumb, euclid, standing_in, walk, Combat, Ground, Walker, E, N, NE, NW, S, SE, SW, W, WALLS};
use crate::pvm::per;
use crate::rng::{mix, JavaRandom};
use crate::gwd::Kit;
use crate::titan::{Titan, WHO};
use std::sync::Mutex;

pub const BOSS: i32 = 6260;
/// the sergeants in the NPC table's order: Strongstack (melee), Steelwill (magic), Grimspike (ranged)
pub const SERGEANTS: [i32; 3] = [6261, 6263, 6265];
/// the chamber's NPCs in the order the world makes and ticks them: the boss, his sergeants (his init makes them), and
/// the three nameless ones of the chamber's spawns
const IDS: [i32; 7] = [6260, 6261, 6263, 6265, 6262, 6264, 6266];
const SPAWN: [(i32, i32); 7] = [(6, 8), (3, 3), (9, 3), (2, 12), (2, 7), (6, 3), (4, 11)];
const START: (i32, i32) = (2, 6);
/// the chamber, from its south-west corner: 13 x 19
const CHAMBER: (i32, i32) = (12, 18);
pub const NPCS: usize = 7;
/// the heads: attack 3, target 5, prayer 5, boost 3, potion 7, food 4, move 5
pub const HEADS: [usize; 7] = [3, 5, 5, 3, 7, 4, 5];
pub const MASKS: usize = 32;
/// self 48, npcs 4 x 16, events 7; privileged 8
pub const OBS: usize = 119;
pub const ROW: usize = OBS + 8;
/// info: dealt (the boss), taken, success, died, reset, steps, ticks, return, minion kills (the fight's), timeout, boss
/// left, dealt the boss (the fight's), taken (the fight's), food used, doses used, hitpoints left, prayed right, the
/// step's prayer correctness, dealt the sergeants (the step's); the fight's damage at the player by source (Boss's
/// taken_by): the boss's melee, his slam, Strongstack, Steelwill, Grimspike
pub const INFO: usize = 24;
pub const BUDGET: i32 = 1000;
const KILL: f64 = 1.0;
const DEATH: f64 = -1.0;
const DAMAGE: f64 = 0.25;
const SUPPLY: f64 = -0.005;
const TIME: f64 = -0.0002;
const WHIP: i32 = 4151;
const DEFENDER: i32 = 8850;
const BGS: i32 = 11696;
const SHARK: i32 = 385;
const KARAMBWAN: i32 = 3144;
/// the potion head's kinds (super attack, strength, defence, prayer potion, Saradomin brew, super restore; the seat's ranging
/// potion, which the `boss` space has no option for), 4 doses to 1
const POTIONS: [[i32; 4]; 7] = [[2436, 145, 147, 149], [2440, 157, 159, 161], [2442, 163, 165, 167], [2434, 139, 141, 143], [6685, 6687, 6689, 6691], [3024, 3026, 3028, 3030], [2444, 169, 171, 173]];
/// boss_graardor's kit (Boss.BANDOS); a tier's (crate::kits: the whip and defender, the godsword, the first six potion
/// kinds alike) by Cfg.kit
pub static BANDOS: Kit = Kit { ranged: false, main: &[WHIP, DEFENDER], special: &[BGS], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 0], foods: 10, combos: 3,
    worn: crate::gwd::MELEE_WORN, packed: &[], levels: [99; 7] };
/// the overheads in the prayer head's order: protect from magic, missiles, melee
const OVERHEADS: [u8; 3] = [P_MAGIC, P_MISSILES, P_MELEE];

fn it(id: i32) -> &'static Item {
    data().item(id)
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}

/// The chamber's clip and projectile flags from its corner, -48..48 by -40..56 (boss_data.txt).
pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/boss_data.txt"), "chamber", -48, 48, -40, 56);
        g.align = (2864 % 8, 5351 % 8); // the chamber's corner (2864, 5351); a copy lies whole regions away
        g
    })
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
    pub walks: bool,
    pub walk_radius: i32,
    pub next_walk: i32,
    pub aggressive: bool,
    /// the tick its respawn comes (it is gone till then), and whether it is waiting for it
    pub respawn: i32,
    pub respawning: bool,
    /// the tick its hitpoints reached 0 (its death sequence runs), -1 alive
    pub died: i32,
    /// its SkillRestore clock
    pub restore: i32,
    /// its last swing at the player: tick, style (0 melee, 1 ranged, 2 magic), tick it lands, damage, the most it could do; tick -1 none
    pub swing: [i32; 5],
    /// the boss's next battle cry
    pub next_cry: i32,
    /// the player has swung at it (its combat-attacker: CombatPulse.isInCombat while the player attacks)
    pub attacker: bool,
    /// R39: its combat-attacker is the steel titan (the titan swung at it last), not the player
    pub by_titan: bool,
    /// R39: the tick its combat-time runs out (setCombatFlags: ten seconds from the last swing at it; Entity.inCombat)
    pub combat_until: i32,
    /// a teleport to its spawn waiting for its walking update
    pub teleport: bool,
    pub timeout_max: i32,
}

/// The player in the Bandos kit, as the engine holds what this fight reaches of it.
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
    pub spec_restore: i32,
    pub lock_until: i32,
    pub dead: bool,
    /// R43: its Summoning level now and its static (a fresh account's 1; 99 with a familiar), restored by a super restore
    pub summoning: i32,
    pub summoning_max: i32,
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
    /// the combat pulse of the player (0) or a chamber NPC (its place + 1)
    Combat(u8),
    Walk(u32),
    /// an item click: its slot and id, 0 a wield, 1 an eat or drink
    Item(u8, i32, u8),
    Hit(u8),
    /// an NPC's death sequence (DeathTask): its place (or the titan's WHO), the ticks it has left
    Death(u8, i32),
    /// R39: the titan's follow (Familiar.startFollowing's MovementPulse)
    Follow,
}

#[derive(Clone, Copy, Debug)]
pub enum Packet {
    Item(u8, i32, u8),
    Walk(i32, i32),
}

/// A hit in flight: by whom, at whom (0 the player, an NPC's place + 1), what it lands, its style; a slam's overhead
/// read as it lands.
#[derive(Clone, Copy, Debug, Default)]
pub struct Hit {
    pub live: bool,
    pub by: u8,
    pub at: u8,
    pub delay: i32,
    pub passed: i32,
    pub impact: bool,
    pub est: i32,
    pub style: i32,
    pub slam: bool,
    pub most: i32,
    /// DualWield's off-hand hitsplat (-1 none), sent a tick after `est` lands as a [plain] hit
    pub second: i32,
    /// a hit with nothing after it (no onImpact): DualWield's off-hand, its pulse a tick after the main hand's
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
    /// a curriculum's start (env_reset's `boss`): the boss's hitpoints as a share (1: full), which sergeants stand
    /// (Strongstack, Steelwill, Grimspike), each hit at the player scaled (1: as rolled)
    pub boss_hp: f64,
    pub sergeants: [bool; 3],
    pub hit_scale: f64,
    /// a drill's start (the kernel's own): the player's hitpoints and prayer as a share of its own taken off (0: full)
    pub hp: f64,
    pub prayer: f64,
    /// a trip's (rl/kernel/src/seat.rs): the boss dies as a sergeant does and stands again this many ticks after his
    /// death sequence (his npc_configs respawn_delay, 150), his dead sergeants with him; 0: a single fight's, which ends
    /// at his death
    pub boss_respawn: i32,
    /// env_reset's boss_kit (R29): one of Graardor's tier kits (crate::kits) in place of [BANDOS]
    pub kit: Option<&'static Kit>,
    /// R10: an account's own kit (crate::kits::Own, Boss.own): `kit` its heads' kit (crate::kits::own_gwd), the pack as its
    /// fixture lays it out, the food and potion variants its heads take
    pub own: Option<&'static crate::kits::Own>,
    /// R23's swing-timer drill (the kernel's own), read by the boss_pvm lairs (pvm::Cfg): the boss's attack timer
    /// put this many ticks ahead whenever he stands (a fight's start, a trip's respawn); -1 off
    pub swing_phase: i32,
    /// the world's bolt_effects dial (a ranged loadout's): an enchanted bolt's effect as if rolled this many times
    pub bolt_effects: f64,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { attack_speed: 1.0, boss_hp: 1.0, sergeants: [true; 3], hit_scale: 1.0, hp: 0.0, prayer: 0.0, boss_respawn: 0, kit: None, own: None, swing_phase: -1, bolt_effects: 1.0 }
    }
}

/// One chamber's fight.
#[derive(Clone, Debug)]
pub struct Fight {
    pub p: Player,
    pub mobs: [Mob; NPCS],
    /// the chamber NPCs a curriculum's start took out
    pub gone: [bool; 4],
    pub tick: i32,
    pub r: JavaRandom,
    pub m: JavaRandom,
    pub q: crate::duel::Line<Pulse, 64>,
    pub packets: crate::duel::Line<Packet, 8>,
    pub hits: [Hit; 32],
    pub cfg: Cfg,
    /// R43: the seat's gear draw's kit (crate::kits::proper_gwd), in place of the cfg's
    pub drawn: Option<&'static Kit>,
    // the episode
    pub steps: i32,
    pub ticks: i32,
    pub done: bool,
    pub returned: f64,
    /// hitpoints each of the boss and sergeants had at the last step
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
    /// the tick the last step ended on
    pub since: i32,
    /// the step's prayer correctness, the fight's weight protected and in all
    pub prayed: [f64; 3],
    /// the step's damage at the player (the agent's watch)
    pub taken: i32,
    pub last_hp: i32,
    pub ev: [f64; 7],
    /// the fight's damage at the player by source: the boss's melee, his slam, each sergeant's
    pub taken_by: [i32; 5],
    /// R43: the step's prayer correctness by the swing's style (melee, ranged, magic), each swing's max hit / 99, + met, - not
    pub prayed_by: [f64; 3],
    /// the swings on their way to the player (Boss's INCOMING), as they went out: the tick each lands, its style, its damage
    pub inc: [(i32, i32, i32); 16],
    pub ninc: usize,
    /// each of `inc`'s swings' swinger (its place) and max hit (Boss.Swing's max: the seat's incoming columns)
    pub inc_src: [(i32, i32); 16],
    /// a seat's restock: the door its teleport lands on with the next tick
    pub door: Option<(i32, i32)>,
    /// R39: the steel titan fighting beside the player (crate::titan), and whether it died since the seat last looked
    pub titan: Option<crate::titan::Titan>,
    pub titan_died: bool,
    /// the player's combat-attacker (the last NPC to swing at it: its place + 1, -1 none) and the tick its combat-time
    /// ends (Entity.inCombat: ten seconds after that swing)
    pub p_attacker: i32,
    pub p_combat_until: i32,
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
    fn new(k: usize, cfg: &Cfg) -> Mob {
        let id = IDS[k];
        let named = k < 4;
        let (size, hp, lv) = if named { let d = data().npc(id); (d.size, d.hp, d.levels) } else { (1, 10, [1; 7]) };
        let mut m = Mob { id, size, hp, max: hp, lv, fixed: lv, w: Walker::new(SPAWN[k].0, SPAWN[k].1), c: Combat::default(), spawn: SPAWN[k], walks: true,
            walk_radius: if k == 0 { 28 } else { 11 }, next_walk: 0, aggressive: named, respawn: -1, respawning: false, died: -1, restore: -1, swing: [-1, 0, 0, 0, 0],
            next_cry: 0, attacker: false, by_titan: false, combat_until: -1, teleport: false, timeout_max: if k == 0 { 2 } else { 10 } };
        if k == 0 && cfg.boss_hp < 1.0 {
            m.hp = ((cfg.boss_hp * hp as f64).round() as i32).max(1);
        }
        m
    }
    fn up(&self, tick: i32) -> bool {
        self.died < 0 && self.respawn <= tick && self.hp > 0
    }
    /// The monster's rolls by its levels now (formulas' Npc, drained levels in).
    fn accuracy(&self, style: i32) -> i32 {
        let d = data().npc(self.id);
        match style {
            2 => (self.lv[MAG] + 9) * (d.bonus[3] + 64),
            1 => (self.lv[RNG] + 9) * (d.bonus[d.bonus_type as usize] + 64),
            _ => (self.lv[ATT] + 9) * (d.bonus[d.bonus_type as usize] + 64),
        }
    }
    fn defence(&self, kind: i32) -> i32 {
        (self.lv[DEF] + 9) * (data().npc(self.id).bonus[kind as usize + 5] + 64)
    }
    /// calculateHit by the style's handler: melee, ranged by the level formula; magic DefaultCombatSpell's, whose
    /// handler takes 1.0 as the modifier for an NPC.
    fn max_hit(&self, style: i32) -> i32 {
        let d = data().npc(self.id);
        match style {
            2 => { let l = self.lv[MAG] as f64; let bo = d.bonus[13] as f64; 1 + ((14.0 + l + bo / 8.0 + l * bo * 0.016865) * 1.0) as i32 / 10 }
            1 => (0.5 + ((self.lv[RNG] + 9) * (d.bonus[14] + 64)) as f64 / 640.0).floor() as i32,
            _ => (0.5 + ((self.lv[STR] + 9) * (d.bonus[11] + 64)) as f64 / 640.0).floor() as i32,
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
    fn fixture(kit: &Kit, own: Option<&'static crate::kits::Own>) -> Player {
        let mut p = Player::new(kit, own.is_none());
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
    fn new(kit: &Kit, packed: bool) -> Player {
        let mut p = Player { fixed: kit.levels, dynamic: kit.levels, hp: kit.levels[HP], prayer_points: kit.levels[PRAY] as f64, equip: [Slot::default(); 14], inv: [Slot::default(); 28], bonus: [0; 15], style: 0, bonus_type: 1, speed: 4,
            prayers: [0; 8], nprayers: 0, prayer_ticks: 0, next_eat: 0, next_consume: 0, next_drink: 0, spec_energy: 100, spec_on: false, w: Walker::new(START.0, START.1), c: Combat::default(),
            current: 0, walk_on: false, walk_gen: 0, walk_to: (0, 0), walk_interact: None, walk_truncated: false, stall_at: None, stall: 0, restore: 0, spec_restore: 0, lock_until: 0, dead: false, summoning: 1, summoning_max: 1, own: None, ov: 0, ov_next: 0, ov_elapsed: 0, ov_hits: 0, ov_dealt: 0 };
        for (k, &(id, n)) in kit.worn.iter().enumerate() {
            if id > 0 {
                p.equip[k] = Slot { id, n };
            }
        }
        let mut s = 0;
        let mut put = |p: &mut Player, id: i32, n: i32| for _ in 0..n {
            p.inv[s] = Slot { id, n: 1 };
            s += 1;
        };
        if packed {
            put(&mut p, kit.special[0], 1);
            for k in 0..6 {
                put(&mut p, POTIONS[k][0], kit.potions[k]);
            }
            put(&mut p, SHARK, kit.foods);
            put(&mut p, KARAMBWAN, kit.combos);
        }
        p.worn_changed(true);
        p
    }
    /// EquipmentContainer's listener: the worn bonuses, and with the weapon its first style, its speed and the bar off.
    pub(crate) fn worn_changed(&mut self, weapon: bool) {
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
    pub(crate) fn praying(&self, pr: u8) -> bool {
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
    pub(crate) fn count(&self, id: i32) -> i32 {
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
    pub(crate) fn free_slots(&self) -> usize {
        self.inv.iter().filter(|s| s.n == 0).count()
    }
    /// doses of a potion kind
    pub(crate) fn doses(&self, k: usize) -> i32 {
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
        self.count(SHARK) + self.count(391) + crate::floor::eats_in(|id| self.count(id))
    }
    pub(crate) fn food(&self) -> i32 {
        self.fish() + self.count(KARAMBWAN)
    }
    pub(crate) fn all_doses(&self) -> i32 {
        (0..6).map(|k| self.doses(k)).sum::<i32>() + if self.own.is_some() { self.doses(6) } else { 0 }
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
    fn locked(&self, tick: i32) -> bool {
        self.lock_until > tick
    }
    fn spec_ok(&self, kit: &Kit) -> bool {
        self.spec_energy >= kit.spec_cost && kit.special.iter().all(|&id| self.has(id)) && (self.equip[5].n == 0 || self.equip[3].id == kit.special[0] || self.free_slots() > 0)
    }
}

impl Fight {
    /// The kit: a tier's (Cfg.kit) or boss_graardor's own.
    pub fn kit(&self) -> &'static Kit {
        self.p.own.map(|o| o.gwd).or(self.drawn).or(self.cfg.kit).unwrap_or(&BANDOS)
    }
    pub fn new(rolls: i64, index: i64, cfg: Cfg) -> Fight {
        let seed = rolls.wrapping_mul(1_000_003).wrapping_add(index * 16);
        Fight { drawn: None, p: Player::fixture(cfg.own.map(|o| o.gwd).or(cfg.kit).unwrap_or(&BANDOS), cfg.own), mobs: std::array::from_fn(|k| Mob::new(k, &cfg)), gone: [false; 4], tick: 1000, r: JavaRandom::new(mix(seed)), m: JavaRandom::new(mix(seed + 1)),
            q: crate::duel::Line::new(Pulse::Hit(0)), packets: crate::duel::Line::new(Packet::Walk(0, 0)), hits: [Hit::default(); 32], cfg, steps: 0, ticks: 0, done: false, returned: 0.0,
            hp: [0; 4], dealt_boss: 0, taken_all: 0, minion_kills: 0, food: 0, doses: 0, ate_all: 0, drank_all: 0, respec: false, reattack: -1, since: 0, prayed: [0.0; 3], taken: 0, last_hp: -1, ev: [0.0; 7], taken_by: [0; 5], prayed_by: [0.0; 3], inc: [(0, 0, 0); 16], ninc: 0, inc_src: [(0, 0); 16], door: None, titan: None, titan_died: false, p_attacker: -1, p_combat_until: -1, tape: None }
    }

    /// Whether the boss or sergeant `k` stands (Boss.alive).
    pub(crate) fn alive(&self, k: usize) -> bool {
        k < 4 && !self.gone[k] && self.mobs[k].up(self.tick)
    }
    /// An entity's tile and size: 0 the player, else an NPC's place + 1.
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
    pub(crate) fn present(&self, k: usize) -> bool {
        !(k < 4 && self.gone[k])
    }

    // ---- an episode ----

    /// A chamber's reset and the fixture (a restart in place: Boss.clear, Boss.resetChamber, the fixture), its first
    /// observation after the step's tick.
    pub(crate) fn begin(&mut self) {
        let mut p = Player::fixture(self.kit(), self.p.own);
        (p.restore, p.spec_restore) = (self.p.restore, self.p.spec_restore);
        // R10: an overload's timer runs on into the next fight (the chamber's fall at 0 is no DeathTask: its ClearOnDeath)
        (p.ov, p.ov_next, p.ov_elapsed, p.ov_hits, p.ov_dealt) = (self.p.ov, self.p.ov_next, self.p.ov_elapsed, self.p.ov_hits, self.p.ov_dealt);
        // the player's combat pulse and its movement are the character's own, from one episode to the next
        (p.c.prev, p.c.interact, p.c.truncated) = (self.p.c.prev, self.p.c.interact, self.p.c.truncated);
        p.hp = (99.0 * (1.0 - self.cfg.hp)).round().max(1.0) as i32;
        p.prayer_points = (99.0 * (1.0 - self.cfg.prayer)).round();
        self.p = p;
        self.mobs = std::array::from_fn(|k| Mob::new(k, &self.cfg));
        for k in 1..4 {
            self.gone[k] = !self.cfg.sergeants[k - 1];
        }
        self.q = crate::duel::Line::new(Pulse::Hit(0));
        self.packets = crate::duel::Line::new(Packet::Walk(0, 0));
        self.hits = [Hit::default(); 32];
        (self.titan, self.titan_died, self.p_attacker) = (None, false, -1);
        (self.steps, self.ticks, self.done, self.returned) = (0, 0, false, 0.0);
        (self.dealt_boss, self.taken_all, self.minion_kills, self.ate_all, self.drank_all) = (0, 0, 0, 0, 0);
        (self.respec, self.reattack, self.prayed, self.taken, self.taken_by, self.ninc) = (false, -1, [0.0; 3], 0, [0; 5], 0);
        self.last_hp = self.p.hp;
        self.ev = [0.0; 7];
        // the chamber's reset draws seven times from the episode's generator before its first tick (measured: in every
        // chamber and episode of the golden sample; nothing played reads what they drew)
        for _ in 0..7 {
            self.r.next_int(10);
        }
    }

    /// Boss.begin, after the step's tick: the hitpoints, food and doses the step's settle counts from.
    pub(crate) fn first(&mut self) {
        for k in 0..4 {
            self.hp[k] = if self.present(k) { self.mobs[k].hp } else { 0 };
        }
        self.food = self.p.food();
        self.doses = self.p.all_doses();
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
    pub(crate) fn attack(&mut self, k: usize) {
        let tick = self.tick;
        if self.p.locked(tick) {
            return;
        }
        let key = k as i32 + 1;
        if self.p.c.victim == key && self.p.attacking() {
            return;
        }
        self.mobs[k].w.reset();
        // (its movement's previous destination stays: CombatPulse.setVictim resets only its last)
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

    /// MeleeSwingHandler.canMelee at distance 1.
    fn can_melee(a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
        (0..sa).any(|i| {
            standing_in(a.0 - 1, a.1 + i, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + sa, a.1 + i, 1, 1, v.0, v.1, sv, sv)
                || standing_in(a.0 + i, a.1 - 1, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + i, a.1 + sa, 1, 1, v.0, v.1, sv, sv)
        })
    }

    /// CombatSwingHandler.canStepTowards.
    fn step_towards(a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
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
        if !clipped(ground(), me, size, v, vs, true) {
            return 0;
        }
        if !Self::step_towards(me, size, v, vs) {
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

    /// RangeSwingHandler's and MagicSwingHandler's canSwing for `who` (an NPC's place + 1, or the titan) at its victim.
    fn far_can_swing(&mut self, who: i32, distance: i32) -> u8 {
        let ((me, size), victim) = (self.place(who), self.combat(who).victim);
        let (v, vs) = self.place(victim);
        if !clipped(ground(), me, size, v, vs, false) {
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

    /// A ranged weapon in hand (the engine's swing handler is the weapon's).
    fn ranged_in_hand(&self) -> bool {
        self.p.equip[3].n > 0 && it(self.p.equip[3].id).ammo_slot >= 0
    }

    /// The player's canSwing: melee, or the ranged weapon's reach (7, the long-range style's 9, a dark bow's 10).
    fn player_can_swing(&mut self) -> u8 {
        if !self.ranged_in_hand() {
            return self.melee_can_swing(0, true);
        }
        let w = it(self.p.equip[3].id);
        let distance = if w.wtype == 2 { 10 } else if self.p.style == LONG_RANGE { 9 } else { 7 };
        self.far_can_swing(0, distance)
    }

    /// NPC `k`'s canSwing at the player: the boss's (GWDGraardorSwingHandler: his melee's, else the player in his
    /// chamber, where he walks in for his melee and swings: 2), Strongstack's melee, Steelwill's magic (10), Grimspike's
    /// ranged (7).
    fn mob_can_swing(&mut self, k: usize) -> u8 {
        match self.mobs[k].id {
            BOSS => {
                let melee = self.melee_can_swing(k as i32 + 1, true);
                let at = self.p.w.at();
                // his slam's turn is a player's in his chamber only (the titan he reaches by his melee alone)
                if melee != 1 && self.mobs[k].c.victim == 0 && at.0 >= 0 && at.0 <= CHAMBER.0 && at.1 >= 0 && at.1 <= CHAMBER.1 && !self.p.dead {
                    return 2;
                }
                melee
            }
            6263 => self.far_can_swing(k as i32 + 1, 10),
            6265 => self.far_can_swing(k as i32 + 1, 7),
            _ => self.melee_can_swing(k as i32 + 1, true),
        }
    }

    fn send(&mut self, by: u8, at: u8, delay: i32, est: i32, style: i32, slam: bool, most: i32) -> usize {
        if let Some(t) = self.tape.as_deref_mut() {
            t.swing(by as usize, at as i32, style, -1, false, if by == 0 { self.p.equip[3].id } else { -1 });
        }
        let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
        self.hits[slot] = Hit { live: true, by, at, delay: delay - 1, passed: 0, impact: false, est, style, slam, most, second: -1, plain: false, n: 0, states: 1, ests: [0; 4], bolt: 0 };
        self.q.push(Pulse::Hit(slot as u8));
        slot
    }

    /// Boss.swung's prayer correctness and Boss.account: a swing at the player into the step's and the fight's.
    fn account(&mut self, prayed: bool, most: i32, style: usize) {
        let w = most as f64 / 99.0;
        self.prayed_by[style] += if prayed { w } else { -w };
        self.prayed[0] += if prayed { w } else { -w };
        if prayed {
            self.prayed[1] += w;
        }
        self.prayed[2] += w;
    }

    /// NPC `k`'s swing at the player (CombatPulse.swing: the handler's swing, adjustBattleState, Boss.swung).
    fn mob_swing(&mut self, k: usize) -> bool {
        if self.mobs[k].c.victim == WHO {
            return self.mob_swing_titan(k);
        }
        let tick = self.tick;
        let m = self.mobs[k];
        let d = data().npc(m.id);
        let (at, _) = self.place(0);
        let dist = euclid(m.w.at(), at);
        // the player's defence, a steel titan's 15% on its melee
        let fam = if self.titan.is_some() { crate::titan::SUMMONER_DEFENCE } else { 1.0 };
        let def = |p: &Player, style: i32| match style {
            2 => p.rolls().magic_defence(),
            1 => p.rolls().defence(d.bonus_type),
            _ => p.rolls().defence_by(d.bonus_type, fam),
        };
        let (style, delay, mut hit, slam) = match m.id {
            BOSS => {
                let melee = self.r.next_int(10) < 7;
                if melee && self.melee_can_swing(k as i32 + 1, false) != 1 {
                    // out of his reach the turn he would have meleed goes by with no attack
                    self.mobs[k].c.next_attack = tick + d.speed;
                    return false;
                }
                if melee {
                    let mut hit = 0;
                    if self.m.next_double() < chance(m.accuracy(0), def(&self.p, 0), 1.0) {
                        hit = self.r.random(m.max_hit(0) + 1);
                    }
                    (0, 1, hit, false)
                } else {
                    let ticks = 1 + (dist * 0.3).ceil() as i32;
                    let mut hit = 0;
                    if !self.p.dead || self.p.hp > 0 {
                        if self.m.next_double() < chance(m.accuracy(1), def(&self.p, 1), 1.0) {
                            hit = self.r.random(m.max_hit(1) + 1);
                        }
                    }
                    (1, ticks, hit, true)
                }
            }
            6263 => {
                let max = m.max_hit(2);
                let hit = if self.m.next_double() < chance(m.accuracy(2), def(&self.p, 2), 1.0) { self.r.random(max) } else { -1 };
                (2, 2 + (dist * 0.5).ceil() as i32, hit, false)
            }
            6265 => {
                let mut hit = 0;
                if self.m.next_double() < chance(m.accuracy(1), def(&self.p, 1), 1.0) {
                    hit = self.r.random(m.max_hit(1) + 1);
                }
                (1, 1 + (dist * 0.3).ceil() as i32, hit, false)
            }
            _ => {
                let mut hit = 0;
                if self.m.next_double() < chance(m.accuracy(0), def(&self.p, 0), 1.0) {
                    hit = self.r.random(m.max_hit(0) + 1);
                }
                (0, 1, hit, false)
            }
        };
        // the swing's own cap at what the player has left; adjustBattleState: the overhead (the slam's is read as it lands)
        if hit > self.p.hp {
            hit = self.p.hp;
        }
        if hit > 0 && !slam && self.p.praying(OVERHEADS[2 - style as usize]) {
            hit = 0;
        }
        if hit > 0 && hit > self.p.hp {
            hit = self.p.hp;
        }
        if self.cfg.hit_scale < 1.0 && hit > 0 {
            hit = (hit as f64 * self.cfg.hit_scale) as i32;
        }
        let most = m.max_hit(style);
        if !slam {
            let prayed = self.p.praying(OVERHEADS[2 - style as usize]);
            self.account(prayed, most, style as usize);
            self.taken_by[if k == 0 { 0 } else { k + 1 }] += hit.max(0);
        }
        self.mobs[k].swing = [tick, style, tick + delay, hit.max(0), most];
        if self.ninc < self.inc.len() {
            self.inc[self.ninc] = (tick + delay, style, hit.max(0));
            self.inc_src[self.ninc] = (k as i32, most);
            self.ninc += 1;
        }
        self.send(k as u8 + 1, 0, delay, hit, style, slam, most);
        true
    }

    /// R39: NPC `k`'s swing at the titan, as its handler swings at an NPC: the boss's melee (or the turn of his slam, which
    /// goes at every player in his chamber, its rocks landing by the titan's distance), Strongstack's melee, Steelwill's
    /// magic, Grimspike's ranged; each rolled against the titan's defence, no prayer, capped at its hitpoints.
    fn mob_swing_titan(&mut self, k: usize) -> bool {
        let tick = self.tick;
        let m = self.mobs[k];
        let d = data().npc(m.id);
        let (at, _) = self.place(WHO);
        let dist = euclid(m.w.at(), at);
        let tdef = |style: i32| crate::titan::defence(style, d.bonus_type);
        let (style, delay, hit) = match m.id {
            BOSS => {
                let melee = self.r.next_int(10) < 7;
                if melee && self.melee_can_swing(k as i32 + 1, false) != 1 {
                    self.mobs[k].c.next_attack = tick + d.speed;
                    return false;
                }
                if !melee {
                    // the slam: the player in his chamber (Boss's, as mob_swing has it), its rocks 1 + 0.3 a tile to the titan
                    let ticks = 1 + (dist * 0.3).ceil() as i32;
                    let mut hit = 0;
                    let pat = self.p.w.at();
                    let inside = pat.0 >= 0 && pat.0 <= CHAMBER.0 && pat.1 >= 0 && pat.1 <= CHAMBER.1;
                    if !inside || self.p.dead {
                        return true;
                    }
                    if self.m.next_double() < chance(m.accuracy(1), self.p.rolls().defence(d.bonus_type), 1.0) {
                        hit = self.r.random(m.max_hit(1) + 1);
                    }
                    let hit = hit.min(self.p.hp);
                    let hit = if self.cfg.hit_scale < 1.0 && hit > 0 { (hit as f64 * self.cfg.hit_scale) as i32 } else { hit };
                    // his victim the titan, the swing is no player's: none sees it as his swing or as a hit on its way (Boss.swung)
                    let most = m.max_hit(1);
                    self.send(k as u8 + 1, 0, ticks, hit, 1, true, most);
                    return true;
                }
                let mut hit = 0;
                if self.m.next_double() < chance(m.accuracy(0), tdef(0), 1.0) {
                    hit = self.r.random(m.max_hit(0) + 1);
                }
                (0, 1, hit)
            }
            6263 => {
                let max = m.max_hit(2);
                let hit = if self.m.next_double() < chance(m.accuracy(2), tdef(2), 1.0) { self.r.random(max) } else { -1 };
                (2, 2 + (dist * 0.5).ceil() as i32, hit)
            }
            6265 => {
                let mut hit = 0;
                if self.m.next_double() < chance(m.accuracy(1), tdef(1), 1.0) {
                    hit = self.r.random(m.max_hit(1) + 1);
                }
                (1, 1 + (dist * 0.3).ceil() as i32, hit)
            }
            _ => {
                let mut hit = 0;
                if self.m.next_double() < chance(m.accuracy(0), tdef(0), 1.0) {
                    hit = self.r.random(m.max_hit(0) + 1);
                }
                (0, 1, hit)
            }
        };
        let hit = hit.min(self.titan.map_or(0, |t| t.hp));
        self.send(k as u8 + 1, WHO as u8, delay, hit, style, false, m.max_hit(style));
        true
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
            self.send(WHO as u8, k as u8 + 1, delay, h, style, false, 0);
        }
        true
    }

    /// The shot of the bow or crossbow in hand (gwd.rs's: crate::formulas::shot), a dark bow's special with the bar on; the
    /// ammunition spent after (postSwing).
    fn ranged_swing(&mut self, k: usize) -> bool {
        let w = self.p.equip[3];
        let quiver = self.p.equip[13];
        let double = it(w.id).wtype == 2 && quiver.n >= 2;
        if quiver.n < 1 {
            self.p.stop_combat();
            return false;
        }
        let at = self.mobs[k].w.at();
        let def = self.mobs[k].defence(4);
        let spec = self.p.spec_on && w.id == crate::pvm::DARK_BOW;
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
        let open = ground().clip(at.0, at.1) & 0x200000 == 0;
        if crate::formulas::use_ammo(&mut self.p.equip, self.p.dynamic[RNG], if double { 2 } else { 1 }, open, quiver, &mut self.r) {
            self.p.worn_changed(false);
        }
        let delay = 1 + (euclid(self.p.w.at(), at) * 0.3).ceil() as i32;
        let slot = self.send(0, k as u8 + 1, delay, est, 1, false, 0);
        (self.hits[slot].second, self.hits[slot].bolt) = (second, crate::formulas::bolt_of(quiver.id));
        let set = crate::formulas::barrows(&self.p.equip);
        crate::formulas::set_effect(set, true, est, &mut self.p.hp, self.p.fixed[HP], &mut self.r);
        true
    }

    /// The player's swing at NPC `k`: the bow's or crossbow's in hand, the melee weapon's, or its special's with the bar on.
    fn player_swing(&mut self, k: usize) -> bool {
        if self.ranged_in_hand() {
            return self.ranged_swing(k);
        }
        let m = self.mobs[k];
        let special = self.p.spec_on && self.p.equip[3].id == self.kit().special[0];
        let def = m.defence(self.p.bonus_type);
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
            // the drain: Defence, then Strength, by the hit as rolled
            let mm = &mut self.mobs[k];
            let left = -update(&mut mm.lv[DEF], -hit, 0);
            if left > 0 {
                update(&mut mm.lv[STR], -left, 0);
            }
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
        let slot = self.send(0, k as u8 + 1, 1, est, 0, false, 0);
        self.hits[slot].second = second;
        let set = crate::formulas::barrows(&self.p.equip);
        crate::formulas::set_effect(set, false, est, &mut self.p.hp, self.p.fixed[HP], &mut self.r);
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
        let slot = self.send(0, k as u8 + 1, 1, ests[0], 0, false, 0);
        if n > 1 {
            (self.hits[slot].n, self.hits[slot].states, self.hits[slot].ests) = (n as u8, states, ests);
        }
        true
    }

    // ---- hits landing ----

    fn land(&mut self, h: Hit) {
        let tick = self.tick;
        if h.at == 0 {
            if self.p.dead {
                // a hit on a fallen player (a chamber's death has no death sequence) stops its combat again (handleImpact
                // at 0 hitpoints); its onImpact's retaliation and armour wear still follow
                self.player_died();
            } else {
                let mut est = h.est;
                if h.slam {
                    let prayed = self.p.praying(P_MISSILES);
                    if prayed {
                        est = 0;
                    }
                    self.account(prayed, h.most, 1);
                    self.taken_by[1] += est;
                }
                // a splash lands nothing, but the swing's onImpact still comes (the retaliation below)
                if let Some(t) = self.tape.as_deref_mut() {
                    t.hit(0, est.clamp(0, self.p.hp), if est >= 0 { 1 } else { -1 });
                }
                if est >= 0 {
                    let est = est.min(self.p.hp);
                    self.p.hp -= est;
                    if self.p.hp < 1 {
                        self.player_died();
                    }
                }
            }
            // auto retaliate: a player idle when hit fights back (one just fallen too: its onImpact follows the death)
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
        let est = crate::formulas::bolt(h.bolt, h.est, self.mobs[k].hp, &mut self.p.hp, self.p.fixed[HP], self.cfg.bolt_effects, &mut self.r);
        for &e in if h.n > 0 { &h.ests[..h.n as usize] } else { std::slice::from_ref(&est) } {
            if self.mobs[k].hp <= 0 {
                break;
            }
            let est = e.min(self.mobs[k].hp);
            self.mobs[k].hp -= est;
            if let Some(t) = self.tape.as_deref_mut() {
                t.hit(k + 1, est.max(0), if est >= 0 { 1 } else { -1 });
            }
        }
        if h.second >= 0 {
            // DualWield.impact, RangeSwingHandler.impact: the off-hand's hitsplat, the second arrow's, a tick after the first, with nothing else
            let s = self.send(h.by, h.at, 1, h.second, h.style, false, 0);
            self.hits[s].plain = true;
        }
        if self.mobs[k].hp <= 0 {
            self.mobs[k].died = tick;
            self.p_combat_until = -1; // DeathTask.start: its killer's combat-time gone (the player, or its titan's owner)
            self.mobs[k].c.running = false;
            self.mobs[k].c.victim = -1;
            // the player's own kill stops its fight; a titan's leaves the player's pulse to find its victim dead
            if self.p.c.victim == h.at as i32 && h.by as i32 != WHO {
                self.p.stop_combat();
            }
            if k > 0 || self.cfg.boss_respawn > 0 {
                // the death sequence: a sergeant's five ticks, the general's three (a trip's: seat.rs)
                self.q.push(Pulse::Death(k as u8, if k == 0 { 3 } else { 5 }));
            }
            return;
        }
        if h.plain {
            return;
        }
        // GodwarsBossNPC.onImpact: the boss, his attack long due, turns on whoever hit him; else a monster hit while idle fights back
        let by = if h.by as i32 == WHO { WHO } else { 0 };
        for _ in 0..h.states {
            let m = self.mobs[k];
            if m.id == BOSS && m.c.next_attack < tick - 3 {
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
        if !t.up() || h.est < 0 {
            return;
        }
        let est = h.est.min(t.hp);
        t.hp -= est;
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

    /// Boss.Chamber.startDeath: no death sequence; the fight stops where it stands, the chamber's NPCs leave it be.
    fn player_died(&mut self) {
        self.p.dead = true;
        self.p.stop_combat();
        self.p.current = 0;
        self.p.walk_on = false;
        for k in 0..NPCS {
            if self.mobs[k].c.victim == 0 {
                self.mobs[k].c.running = false;
                self.mobs[k].c.victim = -1;
            }
        }
    }

    // ---- moving ----

    /// The player's combat pulse's MovementPulse.updatePath toward its victim (a player's walk: crate::path::walk).
    fn player_chase(&mut self) {
        let v = self.p.c.victim;
        let (at, vs) = self.place(v);
        let me = self.p.w.at();
        let k = v as usize - 1;
        // checkAllowMovement: a victim on its way here to fight it is waited for
        {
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

    /// NPC `k`'s combat pulse's MovementPulse.updatePath toward the player (the dumb pathfinder).
    fn mob_chase(&mut self, k: usize) {
        let m = self.mobs[k];
        let v = m.c.victim.max(0);
        let (at, vs) = self.place(v);
        // checkAllowMovement
        let (vc, vw) = (self.combat(v), if v == WHO { self.titan.unwrap().w } else { self.p.w });
        let vfights = vc.running && vc.victim == k as i32 + 1;
        let vpath1 = vw.qlen == 1 && (vw.queue[vw.qhead].x as i32, vw.queue[vw.qhead].y as i32) == at;
        if vw.has_path() && vfights && !vpath1 {
            return;
        }
        let me = m.w.at();
        let loc = if !self.moving(v) && standing_in(me.0, me.1, m.size, m.size, at.0, at.1, vs, vs) { border(ground(), me, m.size, at, vs) } else { None };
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
            if !self.player_swing(k) {
                return false;
            }
            self.mobs[k].attacker = true; // setCombatFlags
            self.mobs[k].by_titan = false;
            self.mobs[k].combat_until = self.tick + 17;
            self.p.c.next_attack = self.tick + self.attack_delay(self.p.speed);
        }
        self.mobs[k].hp < 1 || self.p.hp < 1
    }

    /// CombatPulse.pulse for NPC `k`; true when it ends.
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
            self.mobs[k].combat_until = self.tick + 17;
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
        let loc = if !self.moving(v) && standing_in(me.0, me.1, size, size, at.0, at.1, vs, vs) { border(ground(), me, size, at, vs) } else { None };
        if loc.is_some() && t.c.prev == loc && t.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _) = if mag >= 14.0 {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * 14.0, (to.1 - me.1) as f64 / mag * 14.0);
            dumb(ground(), me, size, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            dumb(ground(), me, size, to, if loc.is_some() { 0 } else { vs })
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
        let g = ground();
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
        let sees = clipped(ground(), here, size, me, 1, false);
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
        let (points, ok, near) = crate::path::smart_sized(ground(), at, crate::titan::follow_to(ground(), at, t.size(), me, self.p.w.moving), 0, t.size());
        let ends = crate::titan::follow_ends(ground(), at, t.size(), me, self.p.w.has_path(), &points, !ok || near);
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

    /// EquipHandler's wield of the item in `slot` (what comes off goes where it was; a two-handed weapon takes the shield off).
    fn wield(&mut self, slot: usize, id: i32) {
        let p = &mut self.p;
        if p.inv[slot].id != id || p.inv[slot].n == 0 {
            return;
        }
        let d = it(id);
        let es = d.slot as usize;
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
            p.inv[slot] = Slot { id, n: 1 }; // no room for what comes off: the item goes back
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
        p.equip[es] = Slot { id, n: 1 };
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
            SHARK => {
                if p.next_consume < tick && p.next_eat < tick {
                    if p.inv[slot].id == id {
                        p.inv[slot] = Slot::default();
                    }
                    heal(p, 20);
                    // R10: a Max cape is the Hitpoints cape (SkillcapeFunctions.extra): food heals a tenth more, its
                    // fraction a chance of one more drawn on the player's r (a shark's 2.0 draws too)
                    if p.max_cape() {
                        let b = 20.0 * 0.1;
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
                    6 => boost(p, RNG, 4.0, 0.1),
                    _ => {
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
        let m = &mut self.mobs[k];
        let mut to = (m.spawn.0 + x, m.spawn.1 + y);
        let at = m.w.at();
        if euclid(at, to) as i32 > 14 {
            let (vx, vy) = ((to.0 - at.0) as f64, (to.1 - at.1) as f64);
            let mag = (vx * vx + vy * vy).sqrt();
            to = (at.0 + (vx / mag * 14.0).floor() as i32, at.1 + (vy / mag * 14.0).floor() as i32);
        }
        let (points, _) = dumb(ground(), at, m.size, to, 0);
        m.w.reset();
        for &(x, y) in &points {
            m.w.add_path(x, y);
        }
        false
    }

    /// NPC `k`'s tick: the boss's cry, its respawn, NPC.handleTickActions (an idle walk, the aggression), its step and timers.
    fn mob_tick(&mut self, k: usize) {
        let tick = self.tick;
        if !self.present(k) {
            return;
        }
        let m = self.mobs[k];
        // GodwarsBossNPC.tick: while it fights (the player, or a titan that drew it)
        if m.id == BOSS && (m.c.victim == 0 || m.c.victim == WHO && self.titan_up()) && m.c.running && m.next_cry < tick {
            self.r.next_int(11);
            self.mobs[k].next_cry = tick + 7 + self.r.next_int(20);
        }
        if k == 0 && m.respawning && m.respawn == tick {
            // GodwarsBossNPC.tick: the boss standing again brings every sergeant back
            for j in 1..4 {
                if self.mobs[j].respawning {
                    self.mobs[j].respawn = -1;
                    // NPC.respawn at its spawn: a sergeant whose own countdown had not yet put it there lands with this
                    // tick's walking update (R43's seat_familiar.txt: one dead a tick before the general stood)
                    self.mobs[j].teleport = true;
                }
            }
        }
        if m.respawn > tick {
            if m.respawn - tick == 2 {
                self.mobs[k].teleport = true; // lands at its next walking update (the respawn's tick)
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
        // Entity.tick: its walking queue (a teleport due lands in place of a step), its timers
        if self.mobs[k].teleport {
            let mm = &mut self.mobs[k];
            mm.teleport = false;
            // WalkingQueue.updateTeleport: the queue reset where it stood (that point stays for the chase's checks), then the move
            mm.w.reset();
            (mm.w.x, mm.w.y, mm.w.moving) = (mm.spawn.0, mm.spawn.1, false);
        } else if self.mobs[k].died < 0 {
            self.mobs[k].w.walk();
        }
        let mm = &mut self.mobs[k];
        let old = mm.restore;
        mm.restore += 1;
        if old >= 100 {
            // SkillRestore: each skill's clock runs alike; a hitpoint back, each drained level one toward its own
            if mm.hp < mm.max {
                mm.hp += 1;
            }
            for s in [ATT, DEF, STR, RNG, MAG] {
                mm.lv[s] += (mm.fixed[s] - mm.lv[s]).signum();
            }
            mm.restore = 0;
        }
        // R39: GodWarsMinionNPC.tick: with the general in combat, a sergeant attacking another than his combat-attacker
        // turns to it (CombatPulse.setVictim; one not attacking is left be): the titan's swing at him draws them off the player
        let g = self.mobs[0];
        if (1..4).contains(&k) && g.attacker && g.combat_until > tick {
            let to = if g.by_titan { WHO } else { 0 };
            let m = &mut self.mobs[k];
            let on = m.c.running && m.c.victim >= 0 && (m.c.victim != WHO || self.titan.is_some_and(|t| t.up()));
            if on && m.c.victim != to {
                (m.c.victim, m.c.timeout) = (to, 0);
            }
        }
    }

    /// NPC.handleTickActions for NPC `k`.
    fn actions(&mut self, k: usize) {
        let tick = self.tick;
        let m = self.mobs[k];
        let attacking = m.c.victim >= 0 && m.c.running;
        let in_combat = m.attacker && if m.by_titan { self.titan.is_some_and(|t| t.c.running && t.c.victim > 0) } else { self.p.attacking() };
        if m.walks && !attacking && !in_combat && m.next_walk < tick && self.walk_next(k) {
            return;
        }
        if m.aggressive && !attacking {
            if self.r.next_int(10) > 6 {
                return;
            }
            // the chamber's target rule: a player standing in it (one fallen at 0 hitpoints too: no death sequence makes it dead)
            let at = self.p.w.at();
            if at.0 >= 0 && at.0 <= CHAMBER.0 && at.1 >= 0 && at.1 <= CHAMBER.1 {
                self.mob_attack(k);
            }
        }
    }

    /// One tick of the world for this chamber.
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
                        if k > 0 && self.mobs[0].respawn > tick {
                            // GodWarsMinionNPC.finalizeDeath: with the general down, a sergeant stands again with him
                            self.mobs[k as usize].respawn = self.mobs[0].respawn;
                        }
                        if k == 0 {
                            // GodwarsBossNPC.finalizeDeath: a sergeant still waiting stands again with him
                            let at = self.mobs[0].respawn;
                            for j in 1..4 {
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
                let e = self.q.get(j);
                self.q.push(e);
            }
        }
        self.q.shift(n);
        // the agent's watch (Agent.watch): what the player lost over the tick's pulses, heals netted
        if self.last_hp >= 0 && self.p.hp < self.last_hp {
            self.taken += self.last_hp - self.p.hp;
        }
        self.last_hp = self.p.hp;
        for k in 0..NPCS {
            self.mob_tick(k);
        }
        // R39: the titan, the world's newest NPC, after the chamber's
        self.titan_tick();
        self.player_tick();
        self.tick += 1;
        // Boss.incoming: those landed before now leave the list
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

    fn player_tick(&mut self) {
        let p = &mut self.p;
        p.w.walk();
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
        // R10: an overload's run (Overload.Active): a hit of 10 every 2 ticks until 5 have landed (never below 1 hitpoint),
        // the boost every 25, and after 500 the boosted levels back and its hitpoints given back
        let tick = self.tick;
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

    /// Boss.destination: where move `m` walks to (none: no move, the boss gone, or already there).
    fn destination(&self, mv: i32) -> Option<(i32, i32)> {
        let me = self.p.w.at();
        let boss = if self.alive(0) { Some(self.mobs[0].w.at()) } else { None };
        let inside = |x: i32, y: i32| (x.clamp(0, CHAMBER.0), y.clamp(0, CHAMBER.1));
        let to = match mv {
            1 => [(0, 0), (CHAMBER.0, 0), (0, CHAMBER.1), (CHAMBER.0, CHAMBER.1)].into_iter().fold(None, |best: Option<(i32, i32)>, c| match best {
                Some(bb) if cheb(me, bb) <= cheb(me, c) => Some(bb),
                _ => Some(c),
            }),
            2 => boss.map(|bo| {
                let sx = (me.0 - bo.0).signum();
                let dx = if sx != 0 || me.1 != bo.1 { sx } else { 1 };
                let dy = (me.1 - bo.1).signum();
                inside(bo.0 + 5 * dx, bo.1 + 5 * dy)
            }),
            3 => boss,
            4 => Some(START),
            _ => None,
        };
        to.filter(|&t| t != me)
    }

    /// Whether the player's melee reaches NPC `k` now: next to its footprint, not diagonally, not under it.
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

    /// Boss.useful: whether a dose of each kind would do something now.
    fn useful(&self) -> [bool; 7] {
        let p = &self.p;
        let most = |s: usize| p.fixed[s] + (p.fixed[s] as f64 * 0.15).floor() as i32 + 5;
        [p.dynamic[ATT] + 1 < most(ATT), p.dynamic[STR] + 1 < most(STR), p.dynamic[DEF] + 1 < most(DEF), p.prayer_points < p.fixed[PRAY] as f64, p.hp < p.fixed[HP],
            [ATT, STR, DEF].iter().any(|&s| p.dynamic[s] < p.fixed[s]) || (self.kit().ranged && p.dynamic[RNG] < p.fixed[RNG]) || p.prayer_points < p.fixed[PRAY] as f64,
            p.dynamic[RNG] + 1 < p.fixed[RNG] + (p.fixed[RNG] as f64 * 0.10).floor() as i32 + 4]
    }

    pub fn masks(&self, m: &mut [i8]) {
        let tick = self.tick;
        let p = &self.p;
        let live = !p.dead;
        let i = |v: bool| v as i8;
        let targets: [bool; 4] = std::array::from_fn(|k| live && self.alive(k));
        let any = targets.iter().any(|&t| t);
        let pts = p.prayer_points > 0.0;
        m[0] = 1;
        m[1] = i(any && self.kit().main.iter().all(|&id| p.has(id)));
        m[2] = i(any && p.spec_ok(self.kit()));
        m[3] = 1;
        for k in 0..4 {
            m[4 + k] = i(targets[k]);
        }
        m[8] = 1;
        for k in 0..3 {
            m[9 + k] = i(live && pts && !p.praying(OVERHEADS[k]));
        }
        m[12] = i(OVERHEADS.iter().any(|&o| p.praying(o)));
        m[13] = 1;
        m[14] = i(live && pts && !p.praying(self.kit().boost));
        m[15] = i(p.praying(self.kit().boost));
        m[16] = 1;
        let good = self.useful();
        for k in 0..6 {
            m[17 + k] = i(live && self.kit().potions[k] > 0 && p.can_drink(tick) && good[k] && p.doses(k) > 0);
        }
        let hurt = p.hp < p.fixed[HP];
        let (sharks, karambwans) = (p.fish(), p.count(KARAMBWAN));
        m[23] = 1;
        m[24] = i(live && hurt && sharks > 0 && p.can_eat(tick));
        m[25] = i(live && hurt && karambwans > 0 && p.can_combo(tick));
        m[26] = i(live && hurt && sharks > 0 && karambwans > 0 && p.can_eat(tick));
        m[27] = 1;
        for mv in 1..5 {
            m[27 + mv as usize] = i(live && self.destination(mv).is_some());
        }
    }

    /// Duel.click: the first of `ids` carried, as an item packet.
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
        let attack = if (1..=2).contains(&a[0]) { a[0] } else { 0 };
        let target = if attack > 0 && (1..=4).contains(&a[1]) && self.alive(a[1] as usize - 1) { Some(a[1] as usize - 1) } else { None };
        let mut wielded = false;
        if target.is_some() {
            let ids: &[i32] = if attack == 1 { self.kit().main } else { self.kit().special };
            for &id in ids {
                if !self.p.wears(id) && self.click(&[id], 0) {
                    wielded = true;
                }
            }
        }
        let food = a[5];
        // Boss.eats: an own kit's food (R10), else the kit's sharks and the floor's manta rays; then the floor's food
        let eats: &[i32] = match self.p.own { Some(o) => &o.eats, None => &[SHARK, 391] };
        if (food == 1 || food == 3) && !self.click(eats, 1) {
            self.click(&crate::floor::EAT_IDS, 1);
        }
        if (1..=7).contains(&a[4]) && self.kit().potions[a[4] as usize - 1] > 0 {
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
            1 => if !self.p.praying(self.kit().boost) && self.p.prayer_points > 0.0 { self.p.toggle(self.kit().boost) },
            2 => if self.p.praying(self.kit().boost) { self.p.toggle(self.kit().boost) },
            _ => {}
        }
        if target.is_some() {
            // the special bar: on for the godsword (once its wield has gone through: a wield puts the bar off), off for the whip
            if attack == 2 && !self.p.spec_on {
                if wielded { self.respec = true } else if self.p.spec_ok(self.kit()) { self.p.spec_on = true }
            } else if attack == 1 && self.p.spec_on {
                self.p.spec_on = false;
            }
        }
        if let Some(to) = self.destination(a[6]).or_else(|| crate::path::tile_to(ground(), self.p.w.at(), a.get(7))) {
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

    /// The share of the kill's hitpoints still to take off.
    fn remaining(&self) -> f64 {
        self.hp[0] as f64 / 255.0
    }

    /// Boss.settle: what the step paid.
    pub fn settle(&mut self) -> Out {
        self.steps += 1;
        self.ticks += 1;
        if !self.p.dead {
            if self.respec {
                self.respec = false;
                if !self.p.spec_on && self.p.equip[3].id == self.kit().special[0] && self.p.spec_energy >= self.kit().spec_cost {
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
        for k in 0..4 {
            let now = if self.alive(k) { self.mobs[k].hp } else { 0 };
            let fell = (self.hp[k] - now).max(0);
            if k == 0 {
                dealt_boss = fell;
            } else {
                dealt_minions += fell;
                if self.hp[k] > 0 && now == 0 {
                    kills += 1;
                }
            }
            self.hp[k] = now;
        }
        let taken = self.taken;
        self.taken = 0;
        self.dealt_boss += dealt_boss;
        self.minion_kills += kills;
        self.taken_all += taken;
        let (food, doses) = (self.p.food(), self.p.all_doses());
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
        for s in 0..5 {
            i[19 + s] = self.taken_by[s] as f32;
        }
        self.prayed[0] = 0.0;
        out
    }

    /// The swings on their way to the player, the soonest first: (lands, style, damage).
    pub(crate) fn incoming(&self) -> ([(i32, i32, i32); 16], usize) {
        let t = self.tick;
        let mut v = [(0, 0, 0); 16];
        let mut n = 0;
        for &s in &self.inc[..self.ninc] {
            if s.0 >= t {
                v[n] = s;
                n += 1;
            }
        }
        v[..n].sort_by_key(|s| s.0); // stable: ties in the order they went out
        (v, n)
    }

    /// Boss.observe and privileged: each column worked out as a double and written as a float.
    pub fn observe(&self, row: &mut [f32]) {
        let t = self.tick;
        let p = &self.p;
        let kit = self.kit();
        let at = p.w.at();
        let mut c = 0;
        let mut put = |row: &mut [f32], v: f64| {
            row[c] = v as f32;
            c += 1;
        };
        let wait = |x: i32, n: i32| (x - t).max(0) as f64 / n as f64;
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
        let target = if attacking { p.c.victim } else { 0 };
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
        put(row, b(p.equip[3].id == kit.main[0] && p.equip[3].n > 0)); // the kit's main weapon (Boss.kt: kit.main[0]): the max kit's a drygore
        put(row, b(p.equip[3].id == kit.special[0] && p.equip[3].n > 0));
        put(row, at.0 as f64 / 16.0);
        put(row, at.1 as f64 / 16.0);
        put(row, b(p.w.moving));
        // Boss.observe: an own kit's food is every food it carried at the start (Boss.fish), a trained kit's its sharks
        let food = match self.p.own { Some(o) => o.eats.iter().map(|&id| p.count(id)).sum(), None => p.count(SHARK) };
        put(row, per(food, kit.foods));
        put(row, per(p.count(KARAMBWAN), kit.combos));
        for k in 0..6 {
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
        for k in 0..4 {
            if !self.present(k) {
                for _ in 0..16 {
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
        }
        for v in self.ev {
            put(row, v);
        }
        let hp = |k: usize| if self.alive(k) { self.mobs[k].hp } else { 0 };
        put(row, hp(0) as f64 / 255.0);
        for k in 1..4 {
            put(row, hp(k) as f64 / 150.0);
        }
        put(row, if self.present(0) { self.mobs[0].lv[DEF] } else { 0 } as f64 / 250.0);
        put(row, inc.iter().map(|s| s.2).sum::<i32>() as f64 / 100.0);
        put(row, self.ticks as f64 / BUDGET as f64);
        put(row, self.minion_kills as f64 / 3.0);
    }
}

impl Fight {
    /// The episode's first row and masks: the chamber's reset and the fixture, then a tick (env_step's null act: a
    /// restart in place, as env_reset's first episode is played here).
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
}

/// N chambers stepped together: rows and masks into the caller's arrays, a chamber a row.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    pub fn new(n: usize, seed: i64, cfg: Cfg, threads: usize) -> Kernel {
        Kernel { fights: (0..n).map(|k| Fight::new(seed, k as i64, cfg)).collect(), threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)) }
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

    pub fn reset_to<T: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: T) {
        self.each(rows, masks, |f, row, mask, _| f.restart(row, mask), sink);
    }

    /// `acts`: seven heads a chamber; a negative first head starts that chamber's episode over.
    pub fn step_to<T: Fn(usize, &Out) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: T) {
        self.each(rows, masks, |f, row, mask, k| {
            let a = &acts[k * 7..k * 7 + 7];
            if a[0] < 0 { f.restart(row, mask) } else { f.step(a, row, mask) }
        }, sink);
    }
}

impl Fight {
    /// The weapon's style as the engine's test set it (KernelGoldenTest's F lines), its bonuses again.
    pub fn restyle(&mut self, style: i32, bonus_type: i32) {
        self.p.worn_changed(true);
        (self.p.style, self.p.bonus_type) = (style, bonus_type);
    }
    /// boss_data.txt's F line for NPC `k`: the player's melee accuracy, the NPC's defence against it, the top hits (the
    /// whip's or godsword's, Warstrike's); the NPC's accuracy by style, the player's defence against each, its top hits.
    pub fn rolls_at(&self, k: usize) -> Vec<i32> {
        let r = self.p.rolls();
        let m = &self.mobs[k];
        let d = data().npc(m.id);
        vec![r.melee_accuracy(), m.defence(self.p.bonus_type), r.melee_max(1.0), (r.melee_max(1.1) as f64 * 1.1) as i32, m.accuracy(0), m.accuracy(1), m.accuracy(2),
            r.defence(d.bonus_type), r.defence(d.bonus_type), r.magic_defence(), m.max_hit(0), m.max_hit(1), if m.id == 6263 { m.max_hit(2) } else { 1 }]
    }
}

/// The seat's room (rl/kernel/src/seat.rs) over General Graardor's fight, in the `boss` space.
impl crate::seat::Room for Fight {
    fn tape(&mut self, on: bool) {
        self.tape = on.then(crate::tape::Tape::new);
    }
    fn tape_frame(&mut self, fams: &[crate::tape::Familiar]) {
        crate::tape::boss::frame(self, fams);
    }
    fn tape_json(&self) -> String {
        self.tape.as_ref().map_or_else(|| "[]".to_string(), |t| t.json())
    }
    fn boss(&self) -> usize {
        0
    }
    fn layout(&self) -> crate::seat::Layout {
        crate::seat::Layout::Boss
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
        7
    }
    fn special_cost(&self) -> i32 {
        self.kit().spec_cost
    }
    fn ranging(&self) -> (f64, bool) {
        let (p, kit) = (&self.p, self.kit());
        if kit.potions[6] == 0 {
            return (0.0, false);
        }
        let n = p.doses(6);
        (n as f64 / (4.0 * kit.potions[6] as f64), !p.dead && p.can_drink(self.tick) && self.useful()[6] && n > 0)
    }
    fn reaches(&self, s: usize) -> bool {
        self.alive(s) && self.in_range(s)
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
            // the walking queue's last update stands till the next (gwd.rs's: a leave mid-step still shows it moving)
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
            // the fixture's supplies scaled, each rounded (the special's weapon, each potion kind, the sharks, the karambwans)
            p.inv = [Slot::default(); 28];
            let mut s = 0;
            let mut put = |p: &mut Player, id: i32, n: i32| for _ in 0..n {
                p.inv[s] = Slot { id, n: 1 };
                s += 1;
            };
            let share = |n: i32| ((n as f64 * supplies) + 0.5).floor().max(0.0) as i32;
            put(p, BGS, 1);
            for k in 0..6 {
                put(p, POTIONS[k][0], share(kit.potions[k]));
            }
            put(p, SHARK, share(kit.foods));
            put(p, KARAMBWAN, share(kit.combos));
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
        if self.respec {
            self.respec = false;
            if !self.p.spec_on && self.p.equip[3].id == self.kit().special[0] && self.p.spec_energy >= self.kit().spec_cost {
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
        (s < 4 && self.present(s)).then(|| if self.alive(s) { self.mobs[s].hp } else { 0 })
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
        (self.p.food(), self.p.all_doses())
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
    fn debug(&self) -> String {
        let p = &self.p;
        format!("{} p:{}:{}:{}:{}:w{}:spec{} r{} m{} hp{} path{}", self.tick, p.w.moving, p.attacking(), p.c.victim, p.c.next_attack, p.equip[3].id, p.spec_on, self.r.s, self.m.s, p.hp, p.w.has_path())
            + &self.mobs.iter().map(|m| format!(" {}:{}:{}:{}:{}:{:?}", m.id, m.w.moving, m.c.running, m.c.victim, m.c.next_attack, m.w.at())).collect::<String>()
            + &self.titan.map_or(String::new(), |t| format!(" titan:{}:{}:{}:{}:{:?}", t.hp, t.c.running, t.c.victim, t.c.next_attack, t.w.at()))
            + &format!(" q{:?}", (0..self.q.len()).map(|j| self.q.get(j)).collect::<Vec<_>>())
            + &self.hits.iter().enumerate().filter(|(_, h)| h.live).map(|(i, h)| format!(" h{i}:{}>{}:{}:{}/{}", h.by, h.at, h.est, h.passed, h.delay)).collect::<String>()
    }
    fn arms(&self) -> ([(f64, i32); 3], [i32; 7]) {
        let (p, kit) = (&self.p, self.kit());
        let up = |k: &usize| self.alive(*k);
        let foe = if p.attacking() && p.c.victim > 0 && p.c.victim != WHO { Some(p.c.victim as usize - 1) } else { (0..4).filter(up).min_by_key(|&k| cheb(self.mobs[k].w.at(), p.w.at())) };
        let foe = foe.map(|k| { let m = &self.mobs[k]; [m.defence(0), m.defence(1), m.defence(2), 1, m.defence(4)] });
        let arms = crate::build::Arms { equip: &p.equip, has: &|id| p.has(id), main: kit.main, special: kit.special, now: &p.dynamic, fixed: &p.fixed, boost: kit.boost, casts: None };
        (arms.styles(foe), p.fixed)
    }
    fn equip(&mut self, own: &'static crate::kits::Own) {
        self.p.own = Some(own);
    }
    fn draw_kit(&mut self, att: i32, def: i32, tank: bool) {
        self.drawn = Some(crate::kits::proper_gwd(self.cfg.kit.unwrap_or(&BANDOS), att, def, tank));
    }
    fn summoning(&self) -> i32 {
        self.p.summoning
    }
    fn npc(&self, s: usize) -> Option<(i32, (i32, i32))> {
        (s < 4 && self.present(s)).then(|| (self.mobs[s].id, self.mobs[s].w.at()))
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
        Some((t.hp, t.w.at(), t.up() && (0..NPCS).any(|k| self.mobs[k].c.running && self.mobs[k].c.victim == WHO && self.alive(k))))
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
        std::array::from_fn(|s| if s < 5 { self.taken_by[s] } else { 0 })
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
    /// The soonest hit on its way: the general's ranged slam is an area attack.
    fn incoming(&self) -> crate::seat::Kind {
        let t = self.tick;
        let Some(j) = (0..self.ninc).filter(|&j| self.inc[j].0 >= t).min_by_key(|&j| self.inc[j].0) else { return [0.0; 4] };
        let ((_, style, _), (by, most)) = (self.inc[j], self.inc_src[j]);
        [0.0, b(by == 0 && style == 1), 0.0, most as f64 / 99.0]
    }
    fn swing(&self, k: usize) -> crate::seat::Kind {
        let s = self.mobs[k].swing;
        if s[0] >= 0 { [0.0, b(k == 0 && s[1] == 1), 0.0, s[4] as f64 / 99.0] } else { [0.0; 4] }
    }
    fn ranged(&self) -> [f64; 2] {
        [self.p.dynamic[RNG] as f64 / 99.0, (self.p.dynamic[RNG] - self.p.fixed[RNG]) as f64 / 20.0]
    }
    fn trace(&self) -> (i32, f64, i32, i32, i32, String) {
        let npcs: Vec<String> = (0..4).map(|k| { let m = &self.mobs[k]; format!("{}:{}:{}:{}:{}", m.id, m.hp.max(0), m.w.x, m.w.y, (m.died < 0 && m.respawn <= self.tick) as i32) }).collect();
        (self.p.hp, self.p.prayer_points, self.p.spec_energy, self.p.w.x, self.p.w.y, npcs.join(";"))
    }
    fn site(&self) -> (&'static Ground, (i32, i32), Option<((i32, i32), i32)>, i32) {
        (ground(), self.p.w.at(), self.alive(0).then(|| (self.mobs[0].w.at(), self.mobs[0].size)), if self.kit().ranged { 7 } else { 0 })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// R43: the food head eats the floor's food once the sharks are gone, a summer pie in two bites leaving its dish;
    /// the super attack's head drinks a combat potion once the super attacks are gone (Strength and Attack 3 + 10%).
    #[test]
    fn the_floor_food_and_a_combat_potion_are_eaten_and_drunk() {
        let mut f = Fight::new(1, 0, Cfg { attack_speed: 2.0, ..Cfg::default() });
        let (mut row, mut mask) = (vec![0f32; ROW], vec![0i8; MASKS]);
        f.restart(&mut row, &mut mask);
        f.p.inv = [Slot::default(); 28];
        (f.p.inv[0], f.p.inv[1]) = (Slot { id: 7218, n: 1 }, Slot { id: 9739, n: 1 });
        let mut seen = Vec::new();
        for _ in 0..12 {
            f.p.hp = 80;
            f.step(&[0, 0, 0, 0, 1, 1, 0], &mut row, &mut mask);
            seen.push(f.p.inv[0].id);
        }
        assert!(seen.contains(&7220), "a half pie after the first bite: {seen:?}");
        assert_eq!(f.p.inv[0].id, 2313, "the dish after the second: {seen:?}");
        assert_eq!(f.p.inv[1].id, VIAL, "the combat potion's four doses drunk");
        assert_eq!((f.p.dynamic[STR], f.p.dynamic[ATT]), (99 + 12, 99 + 12), "Strength and Attack 3 + 10% over 99");
    }
}
