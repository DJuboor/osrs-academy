//! The generic `boss_pvm` fight (platform.rl.Boss with Layout `boss_pvm`): one player in a boss's 2009 kit against the
//! boss and whatever stands in its lair, the space's rows, masks and pay. The player's side is here, once (the kit as a
//! table, its pulses and hits, walking, eating and drinking, prayer, poison and freezes, Boss.act and Boss.settle,
//! observe and masks); each boss's side is a [Lair] in its own module (kbd.rs, chaos.rs, mole.rs; kq.rs, dks.rs,
//! corp.rs), which makes the lair's NPCs and runs their AI through the hooks below. General Graardor's `boss` space
//! stays in boss.rs as it was built.
//!
//! The interface, in short:
//! - [General]: what the space's `general` entry and the pay read of a boss (its one-hot place, styles, hitpoints, forms,
//!   kings). [Kit]: a 2009 kit as Boss.Kit has it (what is worn, the main and special sets, potions, food, the boost).
//! - [Lair]: a boss's side. `spawn` puts the lair's NPCs into [Fight::mobs] in the order the world makes and ticks them
//!   (the `slot` of each: its place in the npcs entry, or none for an unseen one) and makes the reset's draws;
//!   `can_swing` and `swing` are its handler's (a swing sends its hit with [Fight::send] and records it with
//!   [Fight::swung]); `on_player` runs as a swing's hit lands on the player (CombatSwingHandler.impact: `before` it
//!   is applied, then after; a teleport, a disarm, poison, a freeze, a drain); `on_npc` a player's hit landing on one of
//!   the lair's NPCs; `tick` an NPC's whole tick (the default is [Fight::mob_tick]: respawn, idle walk, aggression, its
//!   step, its restore); `died` what an NPC's death sequence ends in (the default: [Fight::respawn_in] 50 ticks; the
//!   Kalphite Queen's second form, a Dagannoth King's respawn); `on_swing_at` the player's swing at an NPC before it is
//!   sent (Corp's halving); `pulse` a pulse it submitted ([Fight::submit]: the Mole's dig). [Fight::hurt] is damage
//!   that is no swing (ImpactHandler.manualHit). The player's melee swing has Verac's set effect (all four pieces worn:
//!   one `r` roll(4) before the accuracy draw). Every hook has a default that is the engine's generic behaviour, so a
//!   lair overrides only where its NPCs differ.
//! - [Fight]: one fight, stepped a tick a call: `restart` (the reset and fixture, then a tick), `step(act)`; `observe`
//!   and `masks` write the space's row and masks. [Kernel]: N fights stepped together (C side: lib.rs's rsp_*).
//! - Generators: `r` is RandomFunction.RANDOM (the pair's, which the lair's NPCs draw from too: Rolls.area), `m` the
//!   hit chance's draw, as in boss.rs.
//!
//! Coordinates are from the lair's south-west corner (Boss.General's chamber), as the engine's `x`, `y` columns are.

use crate::data::{data, Item, ATT, DEF, HP, MAG, PRAY, RNG, STR};
use crate::duel::{Line, Pool, Slot, P_MAGIC, P_MELEE, P_MISSILES, VIAL};
use crate::formulas::{chance, Rolls, LONG_RANGE};
use crate::path::{border, cheb, clipped, dumb, euclid, smart_sized, standing_in, walk, Combat, Ground, Walker, E, N, NE, NW, S, SE, SW, W, WALLS};
use crate::rng::{mix, JavaRandom};
use crate::titan::{Titan, WHO};
use std::sync::Mutex;

/// NPC slots the space observes (the boss and four others).
pub const SLOTS: usize = 5;
/// the most NPC slots a fight holds (boss_team's seven: the King and six marauders, the six brothers); a lair shows
/// [Lair::slots] of them, boss_pvm's lairs [SLOTS]
pub const TEAM_SLOTS: usize = 7;
/// R41: the most players one fight holds (a party at one boss: env_reset's room, the Group Finder's Corp group of five)
pub const PARTY: usize = 5;
/// Blood Barrage's runes: 1 soul, 4 blood, 4 death
const RUNES: [(i32, i32); 3] = [(566, 1), (565, 4), (560, 4)];
/// The hits in flight a fight starts with room for; more as they come ([Fight::hit_slot])
const HITS: usize = 48;
/// Where a party's member on its way back stands: off every lair's ground, another region's scene
pub const OUTSIDE: (i32, i32) = (-4096, -4096);
/// Where the engine has that member (Boss.OUTSIDE, Lumbridge) from a room's south-west corner: a monster its last hit in
/// flight draws after it walks that way, north-east. A room's copy lies a few hundred tiles from the one this is measured
/// from, which turns the walk's 14-tile cut by a tile at most.
const AWAY: (i32, i32) = (3222 - 1374, 3218 - 17);
/// a player's combat pulse is Pulse::Combat(PL + its place in the party); a mob's its place + 1
const PL: u8 = 100;
/// NPCs a lair may hold (the seen and the unseen: the Chaos Elemental's ground has 19).
pub const MOBS: usize = 24;
/// heads: attack 3, target 6, prayer 5, boost 3, potion 9, food 4, move 5
pub const HEADS: [usize; 7] = [3, 1 + SLOTS, 5, 3, 9, 4, 5];
pub const MASKS: usize = 35;
/// general 13, self 59, npcs 5 x 26, events 7; privileged 10
pub const GENERAL: usize = 13;
pub const SELF: usize = 59;
pub const NPC_COLS: usize = 26;
pub const OBS: usize = GENERAL + SELF + SLOTS * NPC_COLS + 7;
pub const PRIVILEGED: usize = 10;
pub const ROW: usize = OBS + PRIVILEGED;
/// info: as boss.rs's first 19 (dealt the boss, taken, success, died, reset, steps, ticks, return, minion kills,
/// timeout, boss left, dealt the boss (the fight's), taken (the fight's), food used, doses used, hitpoints left, prayed
/// right, the step's prayer correctness, dealt the others (the step's)), then the fight's damage at the player by its
/// lair's sources ([Lair::sources]: up to 8)
pub const INFO: usize = 27;
pub const BUDGET: i32 = 1000;
const KILL: f64 = 1.0;
const DEATH: f64 = -1.0;
const DAMAGE: f64 = 0.25;
const SUPPLY: f64 = -0.005;
const TIME: f64 = -0.0002;

pub const FOOD: i32 = 385;
pub const MANTA: i32 = 391;
pub const COMBO: i32 = 3144;
pub const WHIP: i32 = 4151;
pub const DEFENDER: i32 = 8850;
pub const BGS: i32 = 11696;
/// R30's specials (the engine's handlers): Saradomin's, Zamorak's and Armadyl's godswords, dragon claws, the dragon
/// dagger (unpoisoned: a poisoned one's adjustBattleState poisons the NPC, which the kernel's lairs do not model)
pub const SGS: i32 = 11698;
pub const ZGS: i32 = 11700;
pub const AGS: i32 = 11694;
pub const CLAWS: i32 = 14484;
pub const DDS: i32 = 1215;
/// a ranged kit's (gwd.rs's): the dark bow and its dragon arrows, diamond bolts (e)
pub const DARK_BOW: i32 = 11235;
pub const ARROWS: i32 = 11212;
pub const BOLTS: i32 = 9243;

/// What a special weapon's handler drains of the bar (its SPECIAL_ENERGY); 100 for one with none here.
pub fn special_cost(id: i32) -> i32 {
    match id {
        DDS | crate::formulas::LONGSWORD | crate::formulas::MACE => 25,
        DARK_BOW => 55,
        ZGS => 60,
        SGS | AGS | CLAWS => 50,
        _ => 100,
    }
}
/// Boss.POTION_IDS: super attack, strength, defence, prayer, Saradomin brew, super restore, ranging, super
/// antipoison, 4 doses to 1
pub const POTIONS: [[i32; 4]; 8] = [[2436, 145, 147, 149], [2440, 157, 159, 161], [2442, 163, 165, 167], [2434, 139, 141, 143], [6685, 6687, 6689, 6691],
    [3024, 3026, 3028, 3030], [2444, 169, 171, 173], [2448, 181, 183, 185]];
/// the overheads in the prayer head's order: protect from magic, missiles, melee
pub const OVERHEADS: [u8; 3] = [P_MAGIC, P_MISSILES, P_MELEE];
/// Boss.MELEE_WORN: the melee kits' worn set
pub const MELEE_WORN: [i32; 14] = [WHIP, DEFENDER, 10828, 6585, 6570, 11724, 11726, 7462, 11732, 6737, 0, 0, 0, 0];

/// What the boss_pvm space and its pay read of a boss (Boss.General).
#[derive(Clone, Copy, Debug)]
pub struct General {
    pub key: &'static str,
    /// its place in boss_pvm's `general` one-hot (Layout.bosses: the generals, the Queen, the kings, the Mole, the
    /// Chaos Elemental), none for one the entry cannot name (the King Black Dragon, the Corporeal Beast)
    pub onehot: Option<usize>,
    /// melee, ranged, magic
    pub styles: [bool; 3],
    pub meleeable: bool,
    /// npc_configs' lifepoints of each form or king: the share the damage term and boss_left are of
    pub hp: i32,
    /// the forms the boss rises in (the Queen: 2), and how many NPCs from slot 0 on must each die once (the kings: 3)
    pub forms: i32,
    pub kings: i32,
    /// each form's NPC id (the form is the place of slot 0's id here)
    pub form_ids: [i32; 2],
    /// the lair's north-east corner from its south-west one (Fight's coordinates): the moves' chamber
    pub chamber: (i32, i32),
    /// where the fight starts (the move head's door)
    pub start: (i32, i32),
}

impl General {
    /// the hitpoints the kill takes off in all
    pub fn whole(&self) -> i32 {
        self.hp * self.kings * self.forms
    }
}

/// A 2009 kit (Boss.Kit): the item ids in the order the fixture lays them out.
#[derive(Clone, Copy, Debug)]
pub struct Kit {
    pub ranged: bool,
    /// the main set (its weapon first) and the special's (its weapon first); 0 past the end
    pub main: [i32; 3],
    pub special: [i32; 2],
    pub spec_cost: i32,
    /// the boost prayer (duel's prayer index: P_PIETY, P_EAGLE_EYE)
    pub boost: u8,
    /// each potion kind's 4-dose potions carried ([POTIONS]' order)
    pub potions: [i32; 8],
    pub foods: i32,
    pub combos: i32,
    /// worn from the start, by id (the slot is the item's own; 0 none), and ammo worn with its count
    pub worn: [i32; 14],
    pub ammo: (i32, i32),
    /// packed after the special's weapon, each with its count ((0, 0) past the end: the dark bow's arrows, a spell kit's runes)
    pub packed: [(i32, i32); 3],
    /// the character's levels (data::ATT..MAG): the 99s, or a tier's (Boss.KITS, crate::kits)
    pub levels: [i32; 7],
    /// R30 (c): a second set (its weapon first, with counts; (0, 0) none: the Queen's phase-2 crossbow and bolts), packed
    /// after `packed` and its set head open only in a switch run's kit (`switch`: crate::kits::switched)
    pub second: [(i32, i32); 2],
    pub switch: bool,
    /// R30: the Ancient spell its staff (the main set's weapon) autocasts, by its id in the book (Blood Barrage 7); 0 none
    pub spell: i32,
}

/// An NPC's swing at the player as it goes out (Boss.Swing): kept on the NPC (what the player sees it do) and in the
/// player's incoming list.
#[derive(Clone, Copy, Debug, Default)]
pub struct Swing {
    pub tick: i32,
    /// 0 melee, 1 ranged, 2 magic
    pub style: i32,
    pub lands: i32,
    pub damage: i32,
    pub special: bool,
    pub area: bool,
    pub through: bool,
    pub max: i32,
}

/// A lair NPC.
#[derive(Clone, Copy, Debug)]
pub struct Mob {
    pub id: i32,
    /// its place in the npcs entry, or none for one the space does not see
    pub slot: Option<usize>,
    pub size: i32,
    pub hp: i32,
    pub max: i32,
    /// levels as drained and as trained (data::ATT..MAG)
    pub lv: [i32; 7],
    pub fixed: [i32; 7],
    pub w: Walker,
    pub c: Combat,
    pub spawn: (i32, i32),
    pub walks: bool,
    pub walk_radius: i32,
    pub next_walk: i32,
    /// its AggressiveHandler: aggressive, chance ratio, radius, paused until, and its combat level (the level check)
    pub aggressive: bool,
    pub agg_ratio: i32,
    pub agg_radius: i32,
    pub agg_pause: i32,
    /// it looks for a target while it attacks too (AggressiveHandler.targetSwitching: configureBossData's)
    pub agg_switch: bool,
    pub level: i32,
    /// the tick its respawn comes (gone till then) and whether it waits for it; the tick its hitpoints reached 0 (-1 alive)
    pub respawn: i32,
    pub respawning: bool,
    pub died: i32,
    pub restore: i32,
    /// its last swing at the player
    pub swing: Option<Swing>,
    /// R41: the party's player its victim 0 is (its place in the party), and the one that swung at it last (its
    /// combat-attacker)
    pub vp: u8,
    pub ap: u8,
    /// R41: the damage each party player has dealt it since it last stood (its ImpactHandler's player log): its killer is
    /// the most (getMostDamageEntity), whose combat time its death takes off (DeathTask.start); and the order each first
    /// landed (1 the first, 0 none: the log keeps its insertion order, so a tie for the most goes to the first to land)
    pub log: [i32; PARTY],
    pub first: [u8; PARTY],
    /// the player has swung at it (its combat-attacker), and the tick it was last swung at (its combat-time)
    pub attacker: bool,
    pub swung_at: i32,
    /// a teleport to `to` waiting for its walking update
    pub teleport: Option<(i32, i32)>,
    /// its combat pulse's timeout (NPC.setCombatTimeOut)
    pub timeout_max: i32,
    /// interaction and movement locked until
    pub locked: i32,
    pub move_locked: i32,
    /// it protects from melee, missiles, magic now
    pub protects: [bool; 3],
    /// gone for this fight (a curriculum's start took it out)
    pub gone: bool,
    /// a poisonous NPC's poison severity (npc_configs' poison_amount), 0 none
    pub poison: i32,
    /// the lair's own per-NPC state (a dig's clock, a breath's kind, an attack in a cycle)
    pub x: [i32; 4],
    /// its death sequence's ticks (DeathTask: its death animation's length, 6 past 30)
    pub death: i32,
    /// on its way back to its spawn (NPC.handleTickActions' return-to-spawn pulse): still a target, it neither fights back
    /// nor picks a target until it is home; the walk's end and whether its path is cut short
    pub returning: bool,
    /// a script's NPC, not the world's spawn: it never walks back home (NPC.handleTickActions' `spawned:npc` test)
    pub scripted: bool,
    pub ret_end: Option<(i32, i32)>,
    pub ret_cut: bool,
    /// ImpactHandler's disabled ticks: until this tick it takes no hit (the Kalphite Queen's transformation)
    pub immune: i32,
    /// R30: the Frozen and FrozenImmunity timers on it as [Player::frozen] keeps them (a Zamorak godsword's Ice Cleave),
    /// and a freeze that landed on it frozen: it walks at its next walking update ([Fight::freeze_mob])
    pub frozen: u8,
    pub frozen_at: i32,
    pub frozen_immune: u8,
    pub frozen_immune_at: i32,
    pub thaw: bool,
    /// R30: the level its magic defence is rolled with (an NPC's academy:magic_defence_level: the kings' 1), -1 its Magic level
    pub magic_def: i32,
    /// R30: the map chunk it stands in and when it came into it (its place in the chunk's NPC list, which orders a
    /// barrage's targets: RegionManager.getLocalEntities)
    pub chunk: (i32, i32),
    pub seq: u32,
    /// R39: its combat-attacker is the titan (its last swing at it came after the player's)
    pub by_titan: bool,
}

/// A weapon's defensive attack style's bonus type (WeaponInterfaces: the last style of that kind, which
/// WeaponInterface.ensureStyleIndex keeps through a weapon change), for the weapons a spell kit holds: a godsword's block
/// (slash), a staff's focus and the fists' block (crush).
fn defensive_bonus(id: i32) -> i32 {
    match id {
        AGS | BGS | SGS | ZGS => 1,
        _ => 2,
    }
}

/// The player, as the engine holds what a boss fight reaches of it.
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
    /// the walk is a click's ([Packet::Click])
    pub walk_click: bool,
    pub walk_to: (i32, i32),
    pub walk_interact: Option<(i32, i32)>,
    pub walk_truncated: bool,
    pub stall_at: Option<(i32, i32)>,
    pub stall: i32,
    pub restore: i32,
    pub spec_restore: i32,
    pub lock_until: i32,
    pub dead: bool,
    /// the Frozen, FrozenImmunity and Poison timers as duel.rs keeps them: 0 off, 1 registered this tick (it starts at
    /// the player's timers), 2 running until its `_at` tick; the poison's severity; PoisonImmunity until
    pub frozen: u8,
    pub frozen_at: i32,
    pub immune: u8,
    pub immune_at: i32,
    pub poison: u8,
    pub poison_at: i32,
    pub severity: i32,
    pub antipoison: i32,
    /// a teleport waiting for its walking update
    pub teleport: Option<(i32, i32)>,
    /// the tile its last scene graph was built at (PlayerFlags.lastSceneGraph): a walk 4 map chunks from it waits a tick
    pub scene: (i32, i32),
    /// a freeze landed on a frozen player this tick: it walks this tick (see [Fight::freeze_player])
    pub thaw: bool,
    /// its Summoning level (a fresh account's 1; the Corporeal Beast drains it), restored by a super restore
    pub summoning: i32,
    /// Boss.clear took its fight's mark (Boss.FIGHT) off at a restart, till Boss.begin puts it back: no swing at it is kept
    pub cleared: bool,
    /// R43: its static (99 with a familiar)
    pub summoning_max: i32,
    /// R30: the kit's spell is its autocast now (its staff in hand), and the autocast forgotten (runes run out: the staff
    /// wielded again brings nothing back)
    pub autocast: bool,
    pub forgot: bool,
    /// R30: the attack style chosen is a defensive one (a forgotten autocast's setAttackStyle(3): the staff's focus), which
    /// each weapon after keeps in its own defensive style (WeaponInterface.ensureStyleIndex); else each weapon's first
    pub defensive: bool,
    /// R10: an overload's timer (content.skill.herblore.Overload.Active) as the duel's timers are kept: 0 off, 1
    /// registered this tick, 2 running from `ov_next`; its runs, hits and the hitpoints they took
    pub ov: u8,
    pub ov_next: i32,
    pub ov_elapsed: i32,
    pub ov_hits: i32,
    pub ov_dealt: i32,
    /// R41: the tick a monster last swung at it (setCombatFlags' combat-time: in combat for 10 s of game clock after), and
    /// whether the boss's aggression has picked it (the aggressor attribute, which outlives a restart): the boss's choice
    /// among a party (AggressiveBehavior.getPriorityFlag)
    pub combat_time: i32,
    pub aggressor: bool,
    /// R42: its movement locked until (Entity.locks.lockMovement: a stun, a bind, the King's goo), and its run on (two
    /// steps a tick: a person's toggle, the team fights' scripted players)
    pub move_lock: i32,
    pub run: bool,
    /// R10: the character's own kit its heads read (crate::kits::Own: its food, its potions' variants), none for a kit's
    /// fixture; a party's each its own
    pub own: Option<&'static crate::kits::Own>,
}

/// R10: an overload's doses, 4 to 1 (content.skill.herblore.Overload.IDS), drunk on the super attack's head of an own kit
pub const OVERLOAD: [i32; 4] = [14713, 14714, 14715, 14716];
/// An own kit's weaker variants (Boss.VARIANTS, Consumables), 4 doses to 1: the attack, strength and defence potions
/// (SkillEffect 3 + 10%), the restore potion (RestoreEffect(10, 0.3)), and the antipoison, antipoison+ and antipoison++
/// with their immunity's ticks (90 seconds, 9 and 12 minutes)
pub const REGULAR: [[i32; 4]; 4] = [[2428, 121, 123, 125], [113, 115, 117, 119], [2432, 133, 135, 137], [2430, 127, 129, 131]];
pub const ANTIPOISONS: [([i32; 4], i32); 3] = [([2446, 175, 177, 179], 150), ([5943, 5945, 5947, 5949], 900), ([5952, 5954, 5956, 5958], 1200)];
/// R10: MaxCape.CAPES, each colour's Max cape and Fire max cape
pub const MAX_CAPES: [i32; 10] = [14663, 14692, 14694, 14696, 14698, 14690, 14717, 14719, 14721, 14723];

/// A hit in flight: by whom, at whom (0 the player, a mob's place + 1), what it lands, its style; `kind` the lair's own
/// tag (a breath's, an attack's of a cycle) for its `on_player`.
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
    pub most: i32,
    pub kind: i32,
    /// a manual hit (ImpactHandler.manualHit): no swing's impact, no prayer
    pub manual: bool,
    /// a battle state's secondary hit (-1 none) as a lair's [Lair::on_swing_at] sees it (a dragon dagger's second stab,
    /// a dark bow's second arrow)
    pub second: i32,
    /// R30: a player's swing of more than one hit (dragon claws' four, a dragon dagger's two, a dark bow's two arrows):
    /// its `n` hits `ests` each land in turn (ImpactHandler.handleImpact), then each of its `states` battle states'
    /// onImpact; `n` 0 a plain hit (`est`)
    pub n: u8,
    /// the second of `ests` lands a tick after the first, alone, as a dark bow's second arrow does: DualWield's off-hand
    pub later: bool,
    pub ests: [i32; 4],
    pub states: u8,
    /// R30: a spell's other targets about the one it was cast at (a barrage's: `nt` of them, each a mob's place + 1 and its
    /// hit, -1 a splash), landing with it
    pub nt: u8,
    pub tg: [u8; 8],
    pub te: [i32; 8],
    /// R41: the party's player it is by (`by` 0) or at (`at` 0): the one in focus when it was made
    pub pl: u8,
    /// a shot's enchanted bolt (crate::formulas::bolt_of)
    pub bolt: u8,
}

/// A fight's options: env_reset's attack_speed and `boss` start, the kernel's drill.
#[derive(Clone, Copy, Debug)]
pub struct Cfg {
    pub attack_speed: f64,
    pub boss_hp: f64,
    /// which of slots 1-3 stand (Boss.Start's sergeants)
    pub guards: [bool; 3],
    pub hit_scale: f64,
    pub hp: f64,
    pub prayer: f64,
    /// a trip's boss (seat.rs): he stands again this many ticks after his death sequence (npc_configs' respawn delay as
    /// the world scales it, seat_data.txt's); 0: a single fight's, which ends at his death (the lair's `died` as it is)
    pub boss_respawn: i32,
    /// a trip's killing forms and kings (seat.rs): each id's death sequence in ticks as the engine has it (DeathTask: its
    /// death animation's length; seat_data.txt's `P death` lines), over the lair's own
    pub deaths: &'static [(i32, i32)],
    /// env_reset's boss_kit (R29): one of the boss's tier kits (crate::kits) in place of the lair's own
    pub kit: Option<&'static Kit>,
    /// R23's swing-timer drill (the kernel's own): the boss's (slot 0's) attack timer put this many ticks ahead
    /// whenever he stands (the fight's start, a trip's respawn), so his first swing's phase is known; -1 off (the engine's)
    pub swing_phase: i32,
    /// the world's bolt_effects dial (R30's ranged kits): an enchanted bolt's effect against a monster as if rolled this
    /// many times (gwd::Cfg's)
    pub bolt_effects: f64,
    /// the world's rune_saving dial (R30's magic player): the share of a person's casts that use no runes (Express 0.9)
    pub rune_saving: f64,
    /// R10: an account's own kit (crate::kits::Own, Boss.own): `kit` its heads' kit, the pack as its fixture lays it out,
    /// the food and potion variants its heads take; None a kit's own fixture
    pub own: Option<&'static crate::kits::Own>,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { attack_speed: 1.0, boss_hp: 1.0, guards: [true; 3], hit_scale: 1.0, hp: 0.0, prayer: 0.0, boss_respawn: 0, deaths: &[], kit: None, swing_phase: -1, bolt_effects: 1.0,
            rune_saving: 0.0, own: None }
    }
}

/// The lairs' NPCs whose definition has no Attack option, which a player's swing never takes (NPCBehavior.canBeAttackedBy;
/// the 530 cache's ops): the Kalphite larva and the three baby moles. A barrage passes over them.
const NO_ATTACK: [i32; 4] = [1161, 3341, 3342, 3343];

/// A boss's side: its lair, its NPCs and their AI. Each hook's default is the engine's generic behaviour.
pub trait Lair: Sync {
    fn general(&self) -> &'static General;
    fn kit(&self) -> &'static Kit;
    /// the lair's clip and projectile flags (Ground::align set to its corner mod 8)
    fn ground(&self) -> &'static Ground;
    /// names of the sources [Fight::taken_by] counts (info's last 8), in their index order
    fn sources(&self) -> &'static [&'static str];
    /// the lair's NPCs into `f.mobs` (and `f.n`), in the order the world makes and ticks them, at full health; the
    /// reset's draws before its first tick
    fn spawn(&self, f: &mut Fight);
    /// mob `k`'s canSwing at the player: 0 no, 1 from where it stands, 2 while the player moves
    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        f.melee_can_swing(k as i32 + 1, true)
    }
    /// mob `k`'s swing (its handler's swing and adjustBattleState, Boss.swung): false when no swing went out (it set
    /// its own next attack)
    fn swing(&self, f: &mut Fight, k: usize) -> bool;
    /// R39: mob `k`'s canSwing at the steel titan (the default: its melee's)
    fn can_swing_titan(&self, f: &mut Fight, k: usize) -> u8 {
        f.melee_can_swing(k as i32 + 1, true)
    }
    /// R39: mob `k`'s swing at the steel titan (the default: its style's generic handler at an NPC)
    fn swing_titan(&self, f: &mut Fight, k: usize) -> bool {
        f.npc_at_titan(k, data().npc(f.mobs[k].id).style)
    }
    /// R39: whether the steel titan's fight here is ported (its handlers' swings at an NPC): none is drawn where not
    fn titan_ok(&self) -> bool {
        false
    }
    /// a swing's hit of mob `h.by - 1` landing on the player (CombatSwingHandler.impact): `before` its damage is
    /// applied, then after it (the player still standing)
    fn on_player(&self, _f: &mut Fight, _h: &Hit, _before: bool) {}
    /// the player's swing at mob `k` (specials' too) after its roll and MeleeSwingHandler.swing's cap at the NPC's
    /// hitpoints, before the hit is sent: what the NPC's checkImpact / NPCBehavior.beforeDamageReceived do at the swing
    fn on_swing_at(&self, _f: &mut Fight, _k: usize, _h: &mut Hit) {}
    /// whether mob `k` can be attacked now (NPC.isAttackable: the Giant Mole while she digs cannot); the player's combat
    /// pulse ends at its next swing when not
    fn attackable(&self, _f: &Fight, _k: usize) -> bool {
        true
    }
    /// whether mob `k` is hidden now (NPC.isHidden: invisible, the Corporeal Beast's core in its jump): the player's combat
    /// pulse on it stops at its next run (CombatPulse.interactable)
    fn hidden(&self, _f: &Fight, _k: usize) -> bool {
        false
    }
    /// the player's hit landing on mob `k`
    fn on_npc(&self, f: &mut Fight, k: usize, h: &Hit) {
        f.land_npc(k, h)
    }
    /// mob `k`'s death begins (NPC.onDeathStarted), whatever hit felled it: a spell's or a swing of several hits' too,
    /// whose felled target takes no [Lair::on_npc]
    fn fell(&self, _f: &mut Fight, _k: usize) {}
    /// the lair's own TickListener (MajorUpdateWorker: after the world's pulses, before the NPCs' ticks)
    fn listen(&self, _f: &mut Fight) {}
    /// mob `k`'s whole tick (the default, [Fight::mob_tick]: its respawn, idle walk, aggression, its step, its restore)
    fn tick(&self, f: &mut Fight, k: usize) {
        f.mob_tick(k)
    }
    /// whether the lair is a multi-combat zone (MultiwayCombatZone: a barrage hits about its target only there); every lair
    /// played here is, and its copy keeps it (PlayArea.copy; PvmTest.everyLairsCopyIsMultiCombat): the Kings', the King
    /// Black Dragon's and the Mole's by their borders, the Chaos Elemental's ground in the deep Wilderness's, the Queen's and
    /// the Corporeal Beast's regions
    fn multi(&self) -> bool {
        true
    }
    /// a pulse the lair submitted ([Fight::submit]) for mob `k`, its `count`th run: whether it runs again
    fn pulse(&self, _f: &mut Fight, _k: usize, _count: i32) -> bool {
        false
    }
    /// a pulse the lair submitted with a tag ([Fight::submit_tagged]: which of its pulses it is) for mob `k`, its
    /// `count`th run: whether it runs again
    fn tagged(&self, _f: &mut Fight, _k: usize, _count: i32, _tag: i32) -> bool {
        false
    }
    /// the player in focus stands where its click ([Packet::Click]) walked it: what it clicked works (InteractionListeners.run's
    /// MovementPulse, in the world's pulses: a teleport it gives lands at the player's own tick)
    fn arrived(&self, _f: &mut Fight) {}
    /// whether a tagged pulse goes on through the lair's reset (the world's pulse checks none of the lair's NPCs)
    fn keeps(&self, _tag: i32) -> bool {
        false
    }
    /// how many entries the engine's fight lists (Boss.General.all: a golden line's npcs, an empty one as `-`), past
    /// the slots that stand now (the Corporeal Beast's core before it rises and after it falls)
    fn entries(&self) -> usize {
        0
    }
    /// how many NPC slots its space shows (boss_pvm's [SLOTS]; boss_team's [TEAM_SLOTS])
    fn slots(&self) -> usize {
        SLOTS
    }
    /// whether the player in focus may fight the NPC in slot `s` from where it stands (the Six's rift)
    fn reachable(&self, _f: &Fight, _s: usize) -> bool {
        true
    }
    /// whether party player `i` stands in the lair: a team fight's seat gone out of it is in another region
    /// (Team.Stage.outside), where a monster fighting it makes no path to it and lands no swing
    fn holds(&self, _f: &Fight, _i: usize) -> bool {
        true
    }
    /// a team fight's stage (crate::stage), which the seat's boss_team layout reads
    fn stage(&self) -> Option<&'static dyn crate::stage::Stage> {
        None
    }
    /// mob `k`'s death sequence ended (a trip's boss: [Fight::respawn_boss])
    fn died(&self, f: &mut Fight, k: usize) {
        let ticks = f.respawn_boss(k, 50);
        f.respawn_in(k, ticks)
    }
}

#[derive(Clone, Copy, Debug)]
pub enum Pulse {
    /// the combat pulse of the player (0) or a mob (its place + 1)
    Combat(u8),
    /// a walk click's pulse: its player (its place in the party), its walk
    Walk(u8, u32),
    /// an item click: its player, its slot and id, 0 a wield, 1 an eat or drink
    Item(u8, u8, i32, u8),
    Hit(u8),
    /// a mob's death sequence: its place, the ticks it has left
    Death(u8, i32),
    /// a lair's pulse for a mob: its place, its runs so far
    Lair(u8, i32),
    /// a lair's tagged pulse for a mob: its place, its runs so far, its tag
    Tagged(u8, i32, i32),
    /// a mob's walk back to its spawn (its MovementPulse)
    Return(u8),
    /// R39: the titan's follow (Familiar.startFollowing's MovementPulse)
    Follow,
}

#[derive(Clone, Copy, Debug)]
pub enum Packet {
    Item(u8, i32, u8),
    Walk(i32, i32),
    /// a click on a thing worked from that tile: walked to, then [Lair::arrived]
    Click(i32, i32),
}

/// One lair's fight.
pub struct Fight {
    pub lair: &'static dyn Lair,
    pub p: Player,
    pub mobs: [Mob; MOBS],
    pub n: usize,
    pub tick: i32,
    pub r: JavaRandom,
    pub m: JavaRandom,
    pub cfg: Cfg,
    /// R43: the seat's gear draw's kit (crate::kits::proper_pvm), in place of the cfg's
    pub drawn: Option<&'static Kit>,
    /// the world's pulse list: a stopped pulse started again before its turn is in it twice (PulseManager.run), so the
    /// players' pulses pile up in a long fight (the King's 163 at most in his scripted fights)
    pub q: Line<Pulse, 256>,
    /// the first of the list's pulses still to run (the tick's later ones, then those kept for the next): the ones
    /// before it have run this tick, and those not kept are gone though still in the list until the tick's end
    pub q_live: usize,
    pub packets: Line<Packet, 8>,
    /// the hits on their way, a landed one's slot used again
    pub hits: Vec<Hit>,
    // the episode (Boss.Fight's)
    pub steps: i32,
    pub ticks: i32,
    pub done: bool,
    pub returned: f64,
    /// each slot's hitpoints at the last step; the boss's form; the kings down once
    pub hp: [i32; TEAM_SLOTS],
    pub form: i32,
    pub downed: [bool; TEAM_SLOTS],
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
    pub taken_by: [i32; 8],
    /// R43: the step's prayer correctness by the swing's style (melee, ranged, magic), each swing's max hit / 99, + met, - not
    pub prayed_by: [f64; 3],
    /// R30's barrage measure: the player's spell casts by how many they hit (index: targets, 1-9), the fight's whole
    pub casts: [u32; 10],
    /// the swings on their way to the player, as they went out
    pub inc: [Swing; 16],
    pub ninc: usize,
    /// the mob in each slot (its place in `mobs`), none for an empty slot
    pub slots: [Option<usize>; TEAM_SLOTS],
    /// the lair's own state (what its pulses carry: a splash's tiles), kept through a reset for the pulses that outlive it
    /// ([Lair::keeps]): the lair's `spawn` clears what does not
    pub lx: [i32; 80],
    /// a seat's restock: the door its teleport lands on with the next tick (seat::Room::land)
    pub door: Option<(i32, i32)>,
    /// R30 (c): the second set is the one the attack head's main option wields (a switch run's set head)
    pub second: bool,
    /// R30: how many times a mob has come into a chunk this fight ([Fight::enter_chunk])
    pub seq: u32,
    /// R41: the players at this fight (a party: env_reset's room), the one in focus (whose state `p` and the fields
    /// [Bench] names are now), and each one's own state while out of focus (none for one player)
    pub np: usize,
    pub me: usize,
    pub bench: Vec<Bench>,
    /// R39: the steel titan fighting beside the player (crate::titan; one player only), whether it died since the seat
    /// last looked, the player's combat-attacker (the last mob to swing at it: its place + 1, -1 none), and who struck
    /// the hit landing now (a hit's `by`: the titan's draws its target's retaliation)
    pub titan: Option<crate::titan::Titan>,
    pub titan_died: bool,
    pub p_attacker: i32,
    pub striker: u8,
    /// R42: a lair's own state past `lx` (the team fights': the King's hazards and tasks, the Six's), which its hooks take
    /// out and put back
    pub ext: Option<Box<dyn std::any::Any + Send + Sync>>,
    /// the fight's record for a world to draw (crate::tape), none unless asked for
    pub tape: Option<Box<crate::tape::Tape>>,
    /// each player's familiar as the lair's NPCs see it, by the player's place (its seat's crate::seat::Fam)
    pub fams: [Familiar; PARTY],
}

/// A player's familiar in the fight: its hitpoints (0: none out), its tile, and the Corporeal Beast's count on it
/// (CorporealBeastNPC.devour's attributes: ticks left, the tick he last saw it in his lair), and whether he devoured it
#[derive(Clone, Copy, Default)]
pub struct Familiar {
    pub hp: i32,
    pub at: (i32, i32),
    pub left: i32,
    pub seen: i32,
    pub eaten: bool,
}

/// R41: what of a fight is a party player's own (the player and its episode's counts), kept apart while another is in focus.
#[derive(Clone, Copy)]
pub struct Bench {
    pub(crate) p: Player,
    packets: Line<Packet, 8>,
    steps: i32,
    ticks: i32,
    done: bool,
    returned: f64,
    hp: [i32; TEAM_SLOTS],
    form: i32,
    downed: [bool; TEAM_SLOTS],
    dealt_boss: i32,
    taken_all: i32,
    minion_kills: i32,
    food: i32,
    doses: i32,
    ate_all: i32,
    drank_all: i32,
    respec: bool,
    reattack: i32,
    since: i32,
    prayed: [f64; 3],
    taken: i32,
    last_hp: i32,
    ev: [f64; 7],
    taken_by: [i32; 8],
    prayed_by: [f64; 3],
    casts: [u32; 10],
    inc: [Swing; 16],
    ninc: usize,
    door: Option<(i32, i32)>,
    second: bool,
}

#[derive(Clone, Copy, Debug)]
pub struct Out {
    pub reward: f64,
    pub terminated: bool,
    pub truncated: bool,
    pub info: [f32; INFO],
}

impl Default for Out {
    fn default() -> Self {
        Out { reward: 0.0, terminated: false, truncated: false, info: [0.0; INFO] }
    }
}

fn it(id: i32) -> &'static Item {
    data().item(id)
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}

/// Overload.boost: Attack, Strength, Defence, Ranged and Magic up to 5 + 15% over their levels, where under that.
fn overload_boost(p: &mut Player) {
    for s in [ATT, STR, DEF, RNG, MAG] {
        let boosted = p.fixed[s] + 5 + (p.fixed[s] as f64 * 0.15) as i32;
        if p.dynamic[s] < boosted {
            p.dynamic[s] = boosted;
        }
    }
}

/// Skills.updateLevel(skill, amount, maximum) on a level: what is left of the amount past the maximum.
/// Boss.per: `n` of a kit's `of` carried, 0 when the kit packs none (a tier with no karambwans: 0/0 put a NaN in the row).
pub fn per(n: i32, of: i32) -> f64 {
    if of > 0 { n as f64 / of as f64 } else { 0.0 }
}

pub fn update(level: &mut i32, amount: i32, maximum: i32) -> i32 {
    if amount > 0 && *level > maximum {
        return -amount;
    }
    let left = *level + amount - maximum;
    let l = *level + amount;
    *level = if l < 0 { 0 } else if (amount < 0 && l < maximum) || (amount > 0 && l > maximum) { maximum } else { l };
    left
}

impl Mob {
    /// An NPC as a spawn makes it (npc_data's line), standing at `at`, in `slot`; walking with radius 11, not aggressive.
    pub fn new(id: i32, at: (i32, i32), slot: Option<usize>) -> Mob {
        let d = data().npc(id);
        Mob { id, slot, size: d.size, hp: d.hp, max: d.hp, lv: d.levels, fixed: d.levels, w: Walker::new(at.0, at.1), c: Combat::default(), spawn: at, walks: true,
            walk_radius: 11, next_walk: 0, aggressive: false, agg_ratio: 2, agg_radius: 4, agg_pause: 0, agg_switch: false, level: 1, respawn: -1, respawning: false, died: -1, restore: -1,
            swing: None, vp: 0, ap: 0, log: [0; PARTY], first: [0; PARTY], attacker: false, swung_at: -100, teleport: None, timeout_max: 10, locked: 0, move_locked: 0, protects: [false; 3], gone: false, poison: 0, x: [0; 4], death: 5, returning: false, scripted: false, ret_end: None, ret_cut: false, immune: 0,
            frozen: 0, frozen_at: 0, frozen_immune: 0, frozen_immune_at: 0, thaw: false, magic_def: crate::dks::magic_defence(id), chunk: (i32::MIN, 0), seq: 0, by_titan: false }
    }
    pub fn up(&self, tick: i32) -> bool {
        !self.gone && self.died < 0 && self.respawn <= tick && self.hp > 0
    }
    /// The monster's rolls by its levels now (drained levels in): accuracy by style.
    pub fn accuracy(&self, style: i32) -> i32 {
        let d = data().npc(self.id);
        match style {
            2 => (self.lv[MAG] + 9) * (d.bonus[3] + 64),
            1 => (self.lv[RNG] + 9) * (d.bonus[d.bonus_type as usize] + 64),
            _ => (self.lv[ATT] + 9) * (d.bonus[d.bonus_type as usize] + 64),
        }
    }
    pub fn defence(&self, kind: i32) -> i32 {
        (self.lv[DEF] + 9) * (data().npc(self.id).bonus[kind as usize + 5] + 64)
    }
    /// MagicSwingHandler.calculateDefence at an NPC: its magic defence level (academy:magic_defence_level, else its Magic) and 9,
    /// by its magic defence bonus and 64
    pub fn magic_defence(&self) -> i32 {
        let level = if self.magic_def >= 0 { self.magic_def } else { self.lv[MAG] };
        (level + 9) * (data().npc(self.id).bonus[8] + 64)
    }
    /// calculateHit by the style's generic handler (melee, ranged by the level formula; magic as DefaultCombatSpell's
    /// with 1.0 for an NPC)
    pub fn max_hit(&self, style: i32) -> i32 {
        let d = data().npc(self.id);
        match style {
            2 => { let l = self.lv[MAG] as f64; let bo = d.bonus[13] as f64; 1 + ((14.0 + l + bo / 8.0 + l * bo * 0.016865) * 1.0) as i32 / 10 }
            1 => (0.5 + ((self.lv[RNG] + 9) * (d.bonus[14] + 64)) as f64 / 640.0).floor() as i32,
            _ => (0.5 + ((self.lv[STR] + 9) * (d.bonus[11] + 64)) as f64 / 640.0).floor() as i32,
        }
    }
    /// Whether it is locked for interaction (Entity.lock).
    pub fn interaction_locked(&self, tick: i32) -> bool {
        self.locked > tick
    }
}

impl Player {
    pub fn new(kit: &Kit, at: (i32, i32), packed: bool) -> Player {
        let mut p = Player { fixed: kit.levels, dynamic: kit.levels, hp: kit.levels[HP], prayer_points: kit.levels[PRAY] as f64, equip: [Slot::default(); 14], inv: [Slot::default(); 28], bonus: [0; 15], style: 0, bonus_type: 1, speed: 4,
            prayers: [0; 8], nprayers: 0, prayer_ticks: 0, next_eat: 0, next_consume: 0, next_drink: 0, spec_energy: 100, spec_on: false, w: Walker::new(at.0, at.1), c: Combat::default(),
            current: 0, walk_on: false, walk_gen: 0, walk_click: false, walk_to: (0, 0), walk_interact: None, walk_truncated: false, stall_at: None, stall: 0, restore: 0, spec_restore: 0, lock_until: 0, dead: false,
            frozen: 0, frozen_at: 0, immune: 0, immune_at: 0, poison: 0, poison_at: 0, severity: 0, antipoison: 0, teleport: None, scene: at, thaw: false, summoning: 1, cleared: false, summoning_max: 1,
            autocast: false, forgot: false, defensive: false, ov: 0, ov_next: 0, ov_elapsed: 0, ov_hits: 0, ov_dealt: 0, combat_time: -100, aggressor: false, move_lock: 0, run: false, own: None };
        for &id in kit.worn.iter().filter(|&&id| id > 0) {
            p.equip[it(id).slot as usize] = Slot { id, n: 1 };
        }
        if kit.ammo.0 > 0 {
            p.equip[13] = Slot { id: kit.ammo.0, n: kit.ammo.1 };
        }
        let mut s = 0;
        let mut put = |p: &mut Player, id: i32, n: i32| {
            if it(id).stackable {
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
            put(&mut p, kit.special[0], 1);
            for &(id, n) in kit.packed.iter().filter(|s| s.0 > 0) {
                put(&mut p, id, n);
            }
            if kit.switch {
                for &(id, n) in kit.second.iter().filter(|s| s.0 > 0) {
                    put(&mut p, id, n);
                }
            }
            for k in 0..8 {
                if kit.potions[k] > 0 {
                    put(&mut p, POTIONS[k][0], kit.potions[k]);
                }
            }
            put(&mut p, FOOD, kit.foods);
            put(&mut p, COMBO, kit.combos);
        }
        p.worn_changed(true);
        p.autocast = kit.spell > 0 && p.equip[3].n > 0 && p.equip[3].id == kit.main[0];
        p
    }
    /// The fixture: `kit` as [Player::new] lays it out, or an account's own pack in its place (R10).
    pub fn fixture(kit: &Kit, at: (i32, i32), own: Option<&'static crate::kits::Own>) -> Player {
        let mut p = Player::new(kit, at, own.is_none());
        if let Some(o) = own {
            p.inv = o.pack.map(|(id, n)| Slot { id, n });
            p.own = Some(o);
        }
        p
    }
    /// EquipmentContainer's listener: the worn bonuses, and with the weapon its first style, its speed and the bar off.
    pub fn worn_changed(&mut self, weapon: bool) {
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
            if self.defensive {
                (self.style, self.bonus_type) = (crate::formulas::DEFENSIVE, defensive_bonus(if w.n > 0 { w.id } else { 0 }));
            }
            self.spec_on = false;
        }
    }
    pub fn rolls(&self) -> Rolls<'_> {
        Rolls { dynamic: self.dynamic, fixed: self.fixed, bonus: self.bonus, style: self.style, bonus_type: self.bonus_type, prayers: &self.prayers[..self.nprayers], dharok: if crate::formulas::barrows(&self.equip) == 1 { (self.fixed[HP] - self.hp).max(0) } else { 0 }, void_range: self.void_range(), curse: [0.0; 7] }
    }
    /// Player.isWearingVoid(RANGE) (duel.rs's): the ranger helm, the robe, a top and the gloves.
    pub fn void_range(&self) -> bool {
        let on = |s: usize, id: i32| self.equip[s].n > 0 && self.equip[s].id == id;
        on(0, 11664) && on(7, 8840) && (on(4, 8839) || on(4, 10611)) && on(9, 8842)
    }
    pub fn praying(&self, pr: u8) -> bool {
        self.prayers[..self.nprayers].contains(&pr)
    }
    /// Prayer.toggle (the duel's).
    pub fn toggle(&mut self, pr: u8) {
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
    pub fn count(&self, id: i32) -> i32 {
        self.inv.iter().filter(|s| s.n > 0 && s.id == id).map(|s| s.n).sum()
    }
    pub fn has(&self, id: i32) -> bool {
        self.equip.iter().any(|s| s.n > 0 && s.id == id) || self.count(id) > 0
    }
    pub fn wears(&self, id: i32) -> bool {
        self.equip.iter().any(|s| s.n > 0 && s.id == id)
    }
    /// R10: a Max cape worn (MaxCape.isCape, the world's power on): every skillcape's effects
    pub fn max_cape(&self) -> bool {
        self.equip[1].n > 0 && MAX_CAPES.contains(&self.equip[1].id)
    }
    fn slot_of(&self, id: i32) -> Option<usize> {
        self.inv.iter().position(|s| s.n > 0 && s.id == id)
    }
    pub fn free_slots(&self) -> usize {
        self.inv.iter().filter(|s| s.n == 0).count()
    }
    /// doses of a potion kind
    pub fn doses(&self, k: usize) -> i32 {
        POTIONS[k].iter().enumerate().map(|(d, &id)| self.count(id) * (4 - d as i32)).sum()
    }
    /// Boss.edible: the kit's sharks, the floor's manta rays and crate::floor::EATS
    fn fish(&self) -> i32 {
        self.count(FOOD) + self.count(MANTA) + crate::floor::eats_in(|id| self.count(id))
    }
    fn food(&self) -> i32 {
        self.fish() + self.count(COMBO)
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
    pub fn stop_combat(&mut self) {
        self.c.running = false;
        self.c.victim = -1;
    }
    pub fn clear_pulse(&mut self) {
        match self.current {
            1 if self.c.running => self.stop_combat(),
            2 => self.walk_on = false,
            _ => {}
        }
        self.current = 0;
    }
    pub fn attacking(&self) -> bool {
        self.c.victim >= 0 && self.c.running
    }
    pub fn locked(&self, tick: i32) -> bool {
        self.lock_until > tick
    }
    fn spec_ok(&self, kit: &Kit) -> bool {
        self.spec_energy >= kit.spec_cost && kit.special.iter().filter(|&&id| id > 0).all(|&id| self.has(id))
            && (self.equip[5].n == 0 || self.equip[3].id == kit.special[0] || self.free_slots() > 0)
    }
    /// ArmourSet.AHRIM: all four of Ahrim's pieces worn, at any stage
    fn ahrim(&self) -> bool {
        let pieces = self.equip.iter().filter(|s| s.n > 0).map(|s| it(s.id)).filter(|d| d.set == 0).map(|d| 1 << d.piece).fold(0, |a, b| a | b);
        pieces == 15
    }
    pub fn poisoned(&self) -> bool {
        self.poison != 0
    }
    /// What is worn in each equipment slot (0 none).
    pub fn worn(&self) -> [i32; 14] {
        self.equip.map(|s| if s.n > 0 { s.id } else { 0 })
    }
}

impl Fight {
    /// A fight of `lair` from the kernel's seed and its index (the generators as boss.rs seeds them).
    pub fn new(lair: &'static dyn Lair, rolls: i64, index: i64, cfg: Cfg) -> Fight {
        let seed = rolls.wrapping_mul(1_000_003).wrapping_add(index * 16);
        let g = lair.general();
        let m0 = Mob::new(g.form_ids[0], (0, 0), None);
        Fight { drawn: None, lair, p: Player::fixture(cfg.own.map(|o| o.kit).or(cfg.kit).unwrap_or(lair.kit()), g.start, cfg.own), mobs: [m0; MOBS], n: 0, tick: 1000, r: JavaRandom::new(mix(seed)), m: JavaRandom::new(mix(seed + 1)), cfg,
            q: Line::new(Pulse::Hit(0)), q_live: 0, packets: Line::new(Packet::Walk(0, 0)), hits: vec![Hit::default(); HITS], steps: 0, ticks: 0, done: false, returned: 0.0, hp: [0; TEAM_SLOTS], form: 0,
            downed: [false; TEAM_SLOTS], dealt_boss: 0, taken_all: 0, minion_kills: 0, food: 0, doses: 0, ate_all: 0, drank_all: 0, respec: false, reattack: -1, since: 0, prayed: [0.0; 3],
            taken: 0, last_hp: -1, ev: [0.0; 7], taken_by: [0; 8], prayed_by: [0.0; 3], casts: [0; 10], inc: [Swing::default(); 16], ninc: 0, slots: [None; TEAM_SLOTS], lx: [0; 80], door: None, second: false, seq: 0, np: 1, me: 0, bench: Vec::new(), titan: None, titan_died: false, p_attacker: -1, striker: 0, ext: None, tape: None, fams: [Familiar::default(); PARTY] }
    }

    pub fn g(&self) -> &'static Ground {
        self.lair.ground()
    }

    // ---- R41: a party ----

    /// The fight holds `n` players (a party at one boss), each a copy of the one now in it, the first in focus.
    pub fn party(&mut self, n: usize) {
        assert!((1..=PARTY).contains(&n), "a party of 1 to {PARTY}");
        self.focus(0);
        self.np = n;
        let b = Bench { p: self.p, packets: self.packets, steps: self.steps, ticks: self.ticks, done: self.done, returned: self.returned, hp: self.hp, form: self.form, downed: self.downed,
            dealt_boss: self.dealt_boss, taken_all: self.taken_all, minion_kills: self.minion_kills, food: self.food, doses: self.doses, ate_all: self.ate_all, drank_all: self.drank_all,
            respec: self.respec, reattack: self.reattack, since: self.since, prayed: self.prayed, taken: self.taken, last_hp: self.last_hp, ev: self.ev, taken_by: self.taken_by, prayed_by: self.prayed_by, casts: self.casts,
            inc: self.inc, ninc: self.ninc, door: self.door, second: self.second };
        self.bench = if n > 1 { vec![b; n] } else { Vec::new() };
    }

    /// Player `i` of the party into focus: `p` and its own state are its. The one in focus goes to its bench slot and
    /// i's comes out of its own, copied (the slot of the player in focus is never read: [Self::player] and the tape
    /// read `p` for it).
    pub fn focus(&mut self, i: usize) {
        if i == self.me {
            return;
        }
        let me = self.me;
        macro_rules! out_in {
            ($($f:ident),*) => { $(self.bench[me].$f = self.$f; self.$f = self.bench[i].$f;)* };
        }
        out_in!(p, packets, steps, ticks, done, returned, hp, form, downed, dealt_boss, taken_all, minion_kills, food, doses, ate_all, drank_all, respec, reattack, since, prayed,
            taken, last_hp, ev, taken_by, prayed_by, casts, inc, ninc, door, second);
        self.me = i;
    }

    /// Player `i` of the party, in focus or not.
    pub fn player(&self, i: usize) -> &Player {
        if i == self.me { &self.p } else { &self.bench[i].p }
    }

    /// Whether mob `k` fights the player in focus.
    fn on_me(&self, k: usize) -> bool {
        self.mobs[k].c.victim == 0 && self.mobs[k].vp as usize == self.me
    }
    pub fn general(&self) -> &'static General {
        self.lair.general()
    }
    pub fn kit(&self) -> &'static Kit {
        self.p.own.map(|o| o.kit).or(self.drawn).or(self.cfg.kit).unwrap_or(self.lair.kit())
    }
    /// `of` one of the party's players as its styles are read (build::Arms).
    fn arms_of<R>(&self, p: &Player, of: impl FnOnce(&crate::build::Arms) -> R) -> R {
        let kit = p.own.map(|o| o.kit).unwrap_or_else(|| self.drawn.or(self.cfg.kit).unwrap_or(self.lair.kit()));
        let casts = (kit.spell > 0).then(|| p.dynamic[MAG] >= 92 && RUNES.iter().all(|&(id, n)| p.count(id) >= n));
        of(&crate::build::Arms { equip: &p.equip, has: &|id| p.has(id), main: &kit.main, special: &kit.special, now: &p.dynamic, fixed: &p.fixed, boost: kit.boost, casts })
    }
    /// Puts mob `m` at the end of the lair's list (spawn's).
    pub fn add(&mut self, m: Mob) {
        self.mobs[self.n] = m;
        self.enter_chunk(self.n, true);
        if let Some(s) = m.slot {
            self.slots[s] = Some(self.n);
        }
        self.n += 1;
    }
    /// R30: mob `k` into the chunk list of where it stands, if it has come into another chunk (RegionManager.move: the
    /// chunk's NPCs in the order they came; `new` a spawn's first entry), stamped with the order it came in.
    fn enter_chunk(&mut self, k: usize, new: bool) {
        let at = self.mobs[k].w.at();
        let (ox, oy) = self.g().align;
        let c = ((at.0 + ox).div_euclid(8), (at.1 + oy).div_euclid(8));
        let m = &self.mobs[k];
        if new || ((m.chunk.0 + ox).div_euclid(8), (m.chunk.1 + oy).div_euclid(8)) != c {
            self.seq += 1;
            self.mobs[k].seq = self.seq;
        }
        self.mobs[k].chunk = at;
    }

    /// The NPC slots this fight's space shows ([Lair::slots]).
    pub fn seen(&self) -> usize {
        self.lair.slots()
    }
    /// The mob in slot `s`, if one stands there this fight.
    pub fn in_slot(&self, s: usize) -> Option<usize> {
        self.slots[s].filter(|&k| !self.mobs[k].gone)
    }
    /// Whether the mob in slot `s` stands (Boss.alive).
    pub fn alive(&self, s: usize) -> bool {
        self.in_slot(s).map_or(false, |k| self.mobs[k].up(self.tick))
    }
    /// An entity's tile and size: 0 the player, else mob `who - 1`.
    pub fn place(&self, who: i32) -> ((i32, i32), i32) {
        if who == 0 { (self.p.w.at(), 1) } else if who == WHO { self.titan.map_or(((0, 0), 1), |t| (t.w.at(), t.size())) } else { let m = &self.mobs[who as usize - 1]; (m.w.at(), m.size) }
    }
    pub fn moving(&self, who: i32) -> bool {
        if who == 0 { self.p.w.moving } else if who == WHO { self.titan.is_some_and(|t| t.w.moving) } else { self.mobs[who as usize - 1].w.moving }
    }
    fn mob_gone(&self, who: u8) -> bool {
        if who as i32 == WHO {
            return !self.titan_up();
        }
        who > 0 && (self.mobs[who as usize - 1].died >= 0 || self.mobs[who as usize - 1].hp <= 0)
    }
    /// An entity's walker: the player's, the titan's, a mob's.
    pub fn walker(&mut self, who: i32) -> &mut Walker {
        if who == 0 { &mut self.p.w } else if who == WHO { &mut self.titan.as_mut().expect("the titan").w } else { &mut self.mobs[who as usize - 1].w }
    }
    /// An entity's combat pulse.
    pub fn combat(&self, who: i32) -> Combat {
        if who == 0 { self.p.c } else if who == WHO { self.titan.map_or(Combat::default(), |t| t.c) } else { self.mobs[who as usize - 1].c }
    }
    /// R39: the titan stands (summoned, not dying).
    pub fn titan_up(&self) -> bool {
        self.titan.is_some_and(|t| t.up())
    }
    /// R39: mob `k` fights the titan now.
    pub fn at_titan(&self, k: usize) -> bool {
        self.mobs[k].c.victim == WHO
    }

    // ---- an episode ----

    /// The lair's reset and the fixture (a restart in place: Boss.clear, Boss.resetChamber, the fixture).
    pub fn begin(&mut self) {
        self.fixture();
        // the lair's reset
        self.n = 0;
        self.slots = [None; TEAM_SLOTS];
        // what outlives the lair's reset, as in the world: a manual hit on its way to another of the party (its pulse
        // checks only that player; the fixture dropped this player's), a lair's pulse that checks none of the lair's NPCs ([Lair::keeps]: a splash in flight), and a player's
        // combat pulse still in the pulse list (Boss.clear stops it, it is dropped only at its next turn: an attack before
        // then runs it beside a new one, twice a tick, its time-out counting double)
        let lair = self.lair;
        let (old_q, old_hits) = (self.q, std::mem::take(&mut self.hits));
        self.q = Line::new(Pulse::Hit(0));
        self.hits = vec![Hit::default(); old_hits.len()];
        (self.titan, self.titan_died, self.p_attacker, self.striker) = (None, false, -1, 0);
        for j in 0..old_q.len() {
            match old_q.get(j) {
                Pulse::Hit(h) if old_hits[h as usize].live && old_hits[h as usize].manual && old_hits[h as usize].at == 0 => {
                    self.hits[h as usize] = old_hits[h as usize];
                    self.q.push(Pulse::Hit(h));
                }
                e @ Pulse::Tagged(_, _, tag) if lair.keeps(tag) => self.q.push(e),
                e @ Pulse::Combat(w) if w >= PL => self.q.push(e),
                _ => {}
            }
        }
        lair.spawn(self);
        if let Some(k) = self.slots[0] {
            if self.cfg.boss_hp < 1.0 {
                self.mobs[k].hp = ((self.cfg.boss_hp * self.mobs[k].max as f64).round() as i32).max(1);
            }
            if self.cfg.swing_phase >= 0 {
                self.mobs[k].c.next_attack = self.tick + self.cfg.swing_phase;
            }
        }
        for s in 1..4 {
            if let Some(k) = self.slots[s] {
                self.mobs[k].gone = !self.cfg.guards[s - 1];
            }
        }
    }

    /// The player in focus starts over at the door (Boss.clear and the fixture: R41's rejoin of a party's fight as it
    /// stands, an episode's start without the lair's reset), its episode's counts from nothing.
    pub fn fixture(&mut self) {
        let g = self.general();
        let mut p = Player::fixture(self.kit(), g.start, self.p.own);
        (p.restore, p.spec_restore, p.scene) = (self.p.restore, self.p.spec_restore, self.p.scene);
        // the player's combat pulse and its movement are the character's own, from one episode to the next
        (p.c.prev, p.c.interact, p.c.truncated) = (self.p.c.prev, self.p.c.interact, self.p.c.truncated);
        p.scene = self.p.scene;
        // Boss.clear (fullRestore) takes poison and its immunity off, not a freeze or its immunity: they run on into the next fight
        (p.frozen, p.frozen_at, p.immune, p.immune_at) = (self.p.frozen, self.p.frozen_at, self.p.immune, self.p.immune_at);
        // R10: so does an overload's timer, a death's too: the fight's fall at 0 is no DeathTask (its ClearOnDeath)
        (p.ov, p.ov_next, p.ov_elapsed, p.ov_hits, p.ov_dealt) = (self.p.ov, self.p.ov_next, self.p.ov_elapsed, self.p.ov_hits, self.p.ov_dealt);
        p.hp = (99.0 * (1.0 - self.cfg.hp)).round().max(1.0) as i32;
        p.prayer_points = (99.0 * (1.0 - self.cfg.prayer)).round();
        // the fixture's teleport to the door lands at the player's own tick, after the lair's NPCs have ticked: they see
        // the player where the last fight left it (a new Dagannoth King beside a fallen player attacks it)
        let was = self.p.w.at();
        if was != g.start {
            p.w = crate::path::Walker::new(was.0, was.1);
            // the walking queue's last update stands till the next: a player that fell mid-step still shows as moving to
            // the monsters' tick before its teleport (one it stands inside does not step off it)
            p.w.moving = self.p.w.moving;
            p.teleport = Some(g.start);
        }
        // the boss's aggression's pick outlives the restart (an attribute Boss.clear leaves); its combat time does not
        p.aggressor = self.p.aggressor;
        // the attack style chosen is the character's too (a forgotten autocast's defensive one): re-wielding the kit's
        // weapon keeps it (WeaponInterface.ensureStyleIndex)
        if self.p.defensive {
            p.defensive = true;
            p.worn_changed(true);
        }
        self.p = p;
        self.second = false;
        // a hit swung or sent at this player before it started over never lands (Caves.RESTART): the seat is gone
        let (me, old) = (self.me as u8, self.q);
        self.q = Line::new(Pulse::Hit(0));
        for &e in old.iter() {
            if let Pulse::Hit(h) = e {
                let x = &mut self.hits[h as usize];
                if x.at == 0 && x.pl == me {
                    x.live = false;
                    continue;
                }
            }
            self.q.push(e);
        }
        self.counts();
    }

    /// The player in focus's episode counts from nothing.
    fn counts(&mut self) {
        self.packets = Line::new(Packet::Walk(0, 0));
        (self.steps, self.ticks, self.done, self.returned) = (0, 0, false, 0.0);
        (self.dealt_boss, self.taken_all, self.minion_kills, self.ate_all, self.drank_all) = (0, 0, 0, 0, 0);
        (self.respec, self.reattack, self.prayed, self.taken, self.taken_by, self.ninc) = (false, -1, [0.0; 3], 0, [0; 8], 0);
        (self.form, self.downed) = (0, [false; TEAM_SLOTS]);
        self.last_hp = self.p.hp;
        self.ev = [0.0; 7];
    }

    /// Boss.kindDoses: the doses potion head `k` drinks from, its kind's 4-dose potions or an own kit's variants (R10).
    pub fn kind_doses(&self, k: usize) -> i32 {
        match self.p.own {
            Some(o) => o.drinks[k].iter().map(|g| g.iter().enumerate().map(|(d, &id)| self.p.count(id) * (4 - d as i32)).sum::<i32>()).sum(),
            // Boss.drinks: a combat potion on the super attack's head (R43's floor)
            None => self.p.doses(k) + if k == 0 { crate::floor::combat_doses(|id| self.p.count(id)) } else { 0 },
        }
    }
    /// Boss.doses: every head's doses the kit carries.
    fn all_doses(&self) -> i32 {
        let kit = self.kit();
        (0..8).filter(|&k| kit.potions[k] > 0).map(|k| self.kind_doses(k)).sum()
    }

    /// Boss.begin, after the step's tick: the hitpoints, food and doses the step's settle counts from.
    fn first(&mut self) {
        for s in 0..self.seen() {
            self.hp[s] = self.in_slot(s).map_or(0, |k| self.mobs[k].hp);
        }
        self.food = self.p.food();
        self.doses = self.all_doses();
        self.since = self.tick;
        self.ev = [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0 / 8.0];
    }

    /// CombatPulse.attack by mob `k` at the player.
    pub fn mob_attack(&mut self, k: usize) {
        self.mob_attack_at(k, 0);
    }

    /// CombatPulse.attack by mob `k` at `who` (the player in focus, or the titan: an NPC victim's walking queue reset).
    pub fn mob_attack_at(&mut self, k: usize, who: i32) {
        let me = self.me as u8;
        if self.mobs[k].c.victim == who && (who == WHO || self.mobs[k].vp == me) && self.mobs[k].c.running {
            return;
        }
        if who == WHO {
            self.walker(WHO).reset();
        }
        let m = &mut self.mobs[k];
        m.c.victim = who;
        m.vp = me;
        m.c.timeout = 0;
        if !m.c.running {
            m.c.running = true;
            m.w.reset();
            self.q.push(Pulse::Combat(k as u8 + 1));
        }
    }

    /// The player attacks mob `k` (Entity.attack).
    pub fn attack(&mut self, k: usize) {
        let tick = self.tick;
        if self.p.locked(tick) {
            return;
        }
        let key = k as i32 + 1;
        if self.p.c.victim == key && self.p.attacking() {
            return;
        }
        // CombatPulse.attack: the victim's walk stops unless its movement is locked
        if self.mobs[k].move_locked <= tick {
            self.mobs[k].w.reset();
        }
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
            self.q.push(Pulse::Combat(PL + self.me as u8));
        }
    }

    // ---- swinging ----

    /// MeleeSwingHandler.canMelee at distance 1.
    pub fn can_melee(a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
        (0..sa).any(|i| {
            standing_in(a.0 - 1, a.1 + i, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + sa, a.1 + i, 1, 1, v.0, v.1, sv, sv)
                || standing_in(a.0 + i, a.1 - 1, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + i, a.1 + sa, 1, 1, v.0, v.1, sv, sv)
        })
    }

    /// CombatSwingHandler.canStepTowards.
    pub fn step_towards(&self, a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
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
        let g = self.g();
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

    /// MeleeSwingHandler.canSwing for `who` (0 the player, a mob's place + 1) at its victim: 0 no, 1 from where it
    /// stands (its walking queue reset when `reset`), 2 while its victim moves.
    pub fn melee_can_swing(&mut self, who: i32, reset: bool) -> u8 {
        let ((me, size), moving, victim) = (self.place(who), self.moving(who), self.combat(who).victim);
        let (v, vs) = self.place(victim);
        let mut kind = 1;
        let mut good = Self::can_melee(me, size, v, vs);
        let victim_fights_me = if victim == 0 || victim == WHO { self.combat(victim).victim == who } else { self.mobs[victim as usize - 1].c.victim == who && (who != 0 || self.on_me(victim as usize - 1)) };
        if !good && !victim_fights_me && self.moving(victim) && size == 1 {
            kind = 2;
            // canMelee at 2 (not running): the centres within 2 + half of each size
            good = euclid((me.0 + (size >> 1), me.1 + (size >> 1)), (v.0 + (vs >> 1), v.1 + (vs >> 1))) <= (2 + (size >> 1) + (vs >> 1)) as f64;
        }
        if !clipped(self.g(), me, size, v, vs, true) {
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

    /// RangeSwingHandler's and MagicSwingHandler's canSwing for mob `k` at its victim (the player, or the titan), from
    /// `distance`.
    pub fn far_can_swing(&mut self, k: usize, distance: i32) -> u8 {
        self.far_can_swing_by(k as i32 + 1, distance)
    }

    /// The same for `who` (a mob's place + 1, or the titan) at its victim.
    pub fn far_can_swing_by(&mut self, who: i32, distance: i32) -> u8 {
        let ((me, size), victim) = (self.place(who), self.combat(who).victim.max(0));
        let (v, vs) = self.place(victim);
        if !clipped(self.g(), me, size, v, vs, false) {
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

    /// A hit on its way: by (0 the player, a mob's place + 1), at, the ticks it takes, its damage (-1 a splash), style,
    /// its max, the lair's tag.
    pub fn send(&mut self, by: u8, at: u8, delay: i32, est: i32, style: i32, most: i32, kind: i32) -> usize {
        if let Some(t) = self.tape.as_deref_mut() {
            crate::tape::pvm::swing(t, self.np, self.me, by, at, style, if by == 0 { self.p.equip[3].id } else { -1 });
        }
        let slot = self.hit_slot();
        self.hits[slot] = Hit { live: true, by, at, delay: delay - 1, passed: 0, impact: false, est, style, most, kind, manual: false, second: -1, n: 0, later: false, ests: [0; 4], states: 1, nt: 0, tg: [0; 8], te: [0; 8], pl: self.me as u8, bolt: 0 };
        self.q.push(Pulse::Hit(slot as u8));
        slot
    }

    /// The place of a new hit in flight: the first free, else one more.
    fn hit_slot(&mut self) -> usize {
        let slot = self.hits.iter().position(|h| !h.live).unwrap_or(self.hits.len());
        if slot == self.hits.len() {
            self.hits.push(Hit::default());
        }
        slot
    }

    /// A swing's damage at the player as adjustBattleState leaves it: capped at its hitpoints, the overhead (unless it
    /// goes `through`), capped again, a curriculum's scale (Boss.swung).
    pub fn at_player(&mut self, hit: i32, style: i32, through: bool) -> i32 {
        let mut hit = hit;
        if hit > self.p.hp {
            hit = self.p.hp;
        }
        let rolled = hit;
        if hit > 0 && !through && self.p.praying(OVERHEADS[2 - style as usize]) {
            hit = 0;
        }
        if rolled > 0 {
            hit = crate::formulas::elysian(&mut self.r, self.p.worn()[5], hit);
        }
        if hit > 0 && hit > self.p.hp {
            hit = self.p.hp;
        }
        if self.cfg.hit_scale < 1.0 && hit > 0 {
            hit = (hit as f64 * self.cfg.hit_scale) as i32;
        }
        hit
    }

    /// Boss.swung for mob `k`'s swing as it goes out: kept on the mob and in the incoming list, and Boss.account's
    /// prayer correctness (`prayed`: none for one through protection) and damage by source `src` ([Lair::sources]);
    /// `src` none for a swing Boss.swung does not account (its NPC ignores protection prayers).
    pub fn swung(&mut self, k: usize, s: Swing, prayed: Option<bool>, src: Option<usize>) {
        if self.p.cleared {
            return;
        }
        if let Some(src) = src {
            if let Some(pr) = prayed {
                let w = s.max as f64 / 99.0;
                self.prayed[0] += if pr { w } else { -w };
                self.prayed_by[s.style as usize] += if pr { w } else { -w };
                if pr {
                    self.prayed[1] += w;
                }
                self.prayed[2] += w;
            }
            self.taken_by[src] += s.damage;
        }
        self.mobs[k].swing = Some(s);
        if self.ninc < self.inc.len() {
            self.inc[self.ninc] = s;
            self.ninc += 1;
        }
    }

    /// Boss.struck: a staged boss's hit by hand (BossHits.strike: the King's specials, the Six's) as it goes out from mob
    /// `k` at the player in focus, a special on its way; one of a style (0 melee, 1 ranged, 2 magic) is the mob's swing,
    /// in the prayer correctness by the overhead now and the damage by source `src`; one of none goes through every prayer.
    pub fn struck(&mut self, k: usize, style: Option<i32>, hit: i32, delay: i32, most: i32, src: usize) {
        if self.p.cleared {
            return;
        }
        let s = Swing { tick: self.tick, style: style.unwrap_or(0), lands: self.tick + delay, damage: hit, special: true, area: false, through: style.is_none(), max: most };
        match style {
            Some(st) => {
                let prayed = self.p.praying(OVERHEADS[2 - st as usize]);
                self.swung(k, s, Some(prayed), Some(src));
            }
            None if self.ninc < self.inc.len() => {
                self.inc[self.ninc] = s;
                self.ninc += 1;
            }
            None => {}
        }
    }

    /// The player's defence against mob `k`'s style (2 magic: the magic defence; else by its bonus type).
    pub fn player_defence(&self, k: usize, style: i32) -> i32 {
        // a steel titan out: 15% on its melee
        let fam = if self.titan.is_some() { crate::titan::SUMMONER_DEFENCE } else { 1.0 };
        let kind = data().npc(self.mobs[k].id).bonus_type;
        match style {
            2 => self.p.rolls().magic_defence(),
            1 => self.p.rolls().defence(kind),
            _ => self.p.rolls().defence_by(kind, fam),
        }
    }

    /// A generic NPC swing's end: adjustBattleState's prayer and caps on `hit` (-1 a splash stays), Boss.swung with
    /// the generic max of `style` (`most`), and the hit sent to land in `delay` ticks.
    pub fn npc_swing(&mut self, k: usize, style: i32, delay: i32, hit: i32, most: i32, src: usize) -> bool {
        let tick = self.tick;
        let hit = if hit < 0 { hit } else { self.at_player(hit, style, false) };
        let prayed = self.p.praying(OVERHEADS[2 - style as usize]);
        self.swung(k, Swing { tick, style, lands: tick + delay, damage: hit.max(0), special: false, area: false, through: false, max: most }, Some(prayed), Some(src));
        self.send(k as u8 + 1, 0, delay, hit, style, most, 0);
        true
    }

    /// MeleeSwingHandler for mob `k` at the player: accuracy on `m`, the roll on `r`, the cap at the player's
    /// hitpoints; a poisonous NPC's `r.random(10) < 4` (adjustBattleState) poisons at its [Mob::poison].
    pub fn npc_melee(&mut self, k: usize, src: usize) -> bool {
        let m = self.mobs[k];
        let mut hit = 0;
        if self.m.next_double() < chance(m.accuracy(0), self.player_defence(k, 0), 1.0) {
            hit = self.r.random(m.max_hit(0) + 1);
        }
        hit = hit.min(self.p.hp);
        if m.poison > 0 && self.r.random(10) < 4 {
            self.poison_player(m.poison);
        }
        self.npc_swing(k, 0, 1, hit, m.max_hit(0), src)
    }

    /// RangeSwingHandler for mob `k` at the player: lands 1 + ceil(distance * 0.3) ticks on.
    pub fn npc_ranged(&mut self, k: usize, src: usize) -> bool {
        let m = self.mobs[k];
        let dist = euclid(m.w.at(), self.p.w.at());
        let mut hit = 0;
        if self.m.next_double() < chance(m.accuracy(1), self.player_defence(k, 1), 1.0) {
            hit = self.r.random(m.max_hit(1) + 1);
        }
        self.npc_swing(k, 1, 1 + (dist * 0.3).ceil() as i32, hit, m.max_hit(1), src)
    }

    /// MagicSwingHandler for mob `k` at the player with its autocast spell's calculateHit `max` (the hit is drawn
    /// below it; a miss splashes, -1): lands 2 + ceil(distance * 0.5) ticks on.
    pub fn npc_magic(&mut self, k: usize, max: i32, src: usize) -> bool {
        let m = self.mobs[k];
        let dist = euclid(m.w.at(), self.p.w.at());
        let hit = if self.m.next_double() < chance(m.accuracy(2), self.player_defence(k, 2), 1.0) { self.r.random(max) } else { -1 };
        self.npc_swing(k, 2, 2 + (dist * 0.5).ceil() as i32, hit, m.max_hit(2), src)
    }

    /// The player's swing at mob `k`: the bow or crossbow in hand, else melee (a disarmed ranged kit's fists).
    fn player_swing(&mut self, k: usize) -> bool {
        if self.p.autocast { self.magic_swing(k) } else if self.ranged_in_hand() { self.ranged_swing(k) } else { self.melee_swing(k) }
    }

    /// A ranged weapon in hand (the engine's swing handler is the weapon's: the Chaos Elemental's Madness can take it off).
    fn ranged_in_hand(&self) -> bool {
        self.p.equip[3].n > 0 && it(self.p.equip[3].id).ammo_slot >= 0
    }

    /// The kit's main weapon's melee swing, or its special weapon's special with the bar on and it in hand: Warstrike
    /// here, the others in [Fight::special_swing].
    fn melee_swing(&mut self, k: usize) -> bool {
        let kit = self.kit();
        let m = self.mobs[k];
        let special = self.p.spec_on && self.p.equip[3].id == kit.special[0];
        let def = m.defence(self.p.bonus_type);
        let mut hit = 0;
        if special && kit.special[0] != BGS {
            return self.special_swing(k, kit.special[0], def);
        }
        if special {
            self.p.spec_on = false;
            if self.p.spec_energy < kit.spec_cost {
                return false;
            }
            self.p.spec_energy -= kit.spec_cost;
            let r = self.p.rolls();
            if self.m.next_double() < chance(r.melee_accuracy(), def, 2.0) {
                hit = self.r.random((r.melee_max(1.1) as f64 * 1.1) as i32 + 1);
            }
            // Warstrike's drain: Defence, then Strength, by the hit as rolled
            let mm = &mut self.mobs[k];
            let left = -update(&mut mm.lv[DEF], -hit, 0);
            if left > 0 {
                update(&mut mm.lv[STR], -left, 0);
            }
        }
        let w = self.p.worn();
        // DualWield: a roll of each hand, two hitsplats in one battle state (its own swing handler: no Verac's roll)
        let dual = !special && crate::formulas::dual(w[3], w[5]);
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
        let mut h = Hit { live: true, by: 0, at: k as u8 + 1, delay: 1, passed: 0, impact: false, est, style: 0, most: 0, kind: 0, manual: false, second, n: 0, later: false, ests: [0; 4], states: 1, nt: 0, tg: [0; 8], te: [0; 8], pl: self.me as u8, bolt: 0 };
        let lair = self.lair;
        lair.on_swing_at(self, k, &mut h);
        crate::formulas::wear_weapons(&mut self.r, w[3], w[5]);
        if h.second >= 0 {
            let hp = self.mobs[k].hp;
            let s = self.send_all(k, 1, 0, 2, [h.est.min(hp), h.second.min(hp), 0, 0], 1, h.kind);
            self.hits[s].later = true; // DualWield.impact: the off-hand a tick after
        } else {
            self.send(0, k as u8 + 1, 1, h.est, 0, 0, h.kind);
        }
        let set = crate::formulas::barrows(&self.p.equip);
        crate::formulas::set_effect(set, false, h.est, &mut self.p.hp, self.p.fixed[HP], &mut self.r);
        true
    }

    /// Whether the hit chance's draw (`m`) lands at `modifier` on the accuracy.
    fn lands(&mut self, accuracy: i32, defence: i32, modifier: f64) -> bool {
        self.m.next_double() < chance(accuracy, defence, modifier)
    }

    /// R30: the boss specials players bring (dragon claws or a godsword far more than the DDS), each its
    /// handler's swing and adjustBattleState at an NPC: the energy (the handler's own), the rolls, a lair's checkImpact
    /// on each battle state ([Lair::on_swing_at]: the swing's own first, then its targets'), each hit over 0 capped at
    /// the NPC's hitpoints (formatHit), and the effect: the rolls crate::formulas::special's, Healing Blade's gift to the
    /// player, and Ice Cleave's (a hit over 0 after adjustBattleState freezes the NPC 33 ticks).
    fn special_swing(&mut self, k: usize, w: i32, def: i32) -> bool {
        self.p.spec_on = false;
        let cost = special_cost(w);
        if self.p.spec_energy < cost {
            return false;
        }
        self.p.spec_energy -= cost;
        let (n, states, mut ests, landed) = crate::formulas::special(w, &self.p.rolls(), def, &mut self.m, &mut self.r);
        if w == SGS && landed {
            let p = &mut self.p;
            crate::formulas::healing_blade(ests[0], &mut p.hp, p.fixed[HP], &mut p.prayer_points, p.fixed[PRAY]);
        }
        let lair = self.lair;
        let mut kind = 0;
        let base = Hit { live: true, by: 0, at: k as u8 + 1, delay: 1, est: 0, second: -1, states: 1, pl: self.me as u8, ..Hit::default() };
        if w == CLAWS {
            // the swing's own battle state (no hit of its own), then each target's
            let mut h = base;
            lair.on_swing_at(self, k, &mut h);
            for e in ests.iter_mut() {
                let mut h = Hit { est: *e, ..base };
                lair.on_swing_at(self, k, &mut h);
                *e = h.est;
                kind = h.kind;
            }
        } else {
            let mut h = Hit { est: ests[0], second: if n == 2 { ests[1] } else { -1 }, ..base };
            lair.on_swing_at(self, k, &mut h);
            ests[0] = h.est;
            if n == 2 {
                ests[1] = h.second;
            }
            kind = h.kind;
        }
        let hp = self.mobs[k].hp;
        for e in ests.iter_mut().take(n) {
            if *e > hp {
                *e = hp;
            }
        }
        let worn = self.p.worn();
        crate::formulas::wear_weapons(&mut self.r, worn[3], worn[5]);
        if w == ZGS && ests[0] > 0 {
            self.freeze_mob(k, 33);
        }
        if n == 1 {
            self.send(0, k as u8 + 1, 1, ests[0], 0, 0, kind);
        } else {
            self.send_all(k, 1, 0, n, ests, states, kind);
        }
        true
    }

    /// A player's swing of `n` hits (`ests`) in `states` battle states on its way to mob `k` ([Hit::n]).
    #[allow(clippy::too_many_arguments)]
    fn send_all(&mut self, k: usize, delay: i32, style: i32, n: usize, ests: [i32; 4], states: u8, kind: i32) -> usize {
        let slot = self.hit_slot();
        self.hits[slot] = Hit { live: true, by: 0, at: k as u8 + 1, delay: delay - 1, passed: 0, impact: false, est: ests[0], style, most: 0, kind, manual: false, second: -1, n: n as u8, later: false, ests, states, nt: 0, tg: [0; 8], te: [0; 8], pl: self.me as u8, bolt: 0 };
        self.q.push(Pulse::Hit(slot as u8));
        slot
    }

    /// RangeSwingHandler.canSwing for the player at its victim from `distance` (the walking queue reset when it can now).
    fn player_far_can_swing(&mut self, distance: i32) -> u8 {
        let me = self.p.w.at();
        let victim = self.p.c.victim;
        let (v, vs) = self.place(victim);
        if !clipped(self.g(), me, 1, v, vs, false) {
            return 0;
        }
        let reach = (vs >> 1) + distance;
        let vc = (v.0 + (vs >> 1), v.1 + (vs >> 1));
        let mut kind = 1;
        let mut good = euclid(vc, me) <= reach as f64;
        if self.moving(victim) && !good {
            good = euclid(vc, me) <= (reach + 1) as f64;
            kind = 2;
        }
        let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
        if good && !inside {
            if kind == 1 {
                self.p.w.reset();
            }
            return kind;
        }
        0
    }

    /// The player's canSwing: melee, or the ranged weapon's reach (7, the long-range style's 9, a dark bow's 10).
    fn player_can_swing(&mut self) -> u8 {
        if self.p.autocast {
            return self.player_far_can_swing(10); // MagicSwingHandler.canSwing
        }
        if !self.ranged_in_hand() {
            return self.melee_can_swing(0, true);
        }
        let w = it(self.p.equip[3].id);
        let distance = if w.wtype == 2 { 10 } else if self.p.style == LONG_RANGE { 9 } else { 7 };
        self.player_far_can_swing(distance)
    }

    /// R30: a ranged kit's shot (crate::formulas::shot), a dark bow's special with the bar on; a lair's checkImpact on the
    /// capped hits; the ammunition spent after (postSwing); two arrows land as one battle state.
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
        let def = self.mobs[k].defence(4);
        let spec = self.p.spec_on && w.id == DARK_BOW;
        if spec {
            self.p.spec_on = false;
            if self.p.spec_energy < 55 {
                return false;
            }
            self.p.spec_energy -= 55;
        }
        let (est, second) = crate::formulas::shot(&self.p.rolls(), double, quiver.id, spec, self.mobs[k].hp, def, self.cfg.bolt_effects, &mut self.m, &mut self.r);
        let mut h = Hit { live: true, by: 0, at: k as u8 + 1, delay: 1, est, second, style: 1, states: 1, pl: self.me as u8, ..Hit::default() };
        let lair = self.lair;
        lair.on_swing_at(self, k, &mut h);
        let worn = self.p.worn();
        crate::formulas::wear_weapons(&mut self.r, worn[3], worn[5]);
        let open = self.g().clip(at.0, at.1) & 0x200000 == 0;
        if crate::formulas::use_ammo(&mut self.p.equip, self.p.dynamic[RNG], if double { 2 } else { 1 }, open, quiver, &mut self.r) {
            self.p.worn_changed(false);
        }
        let delay = 1 + (euclid(self.p.w.at(), at) * 0.3).ceil() as i32;
        let slot = if h.second >= 0 {
            self.send_all(k, delay, 1, 2, [h.est, h.second, 0, 0], 1, h.kind)
        } else {
            self.send(0, k as u8 + 1, delay, h.est, 1, 0, h.kind)
        };
        self.hits[slot].bolt = crate::formulas::bolt_of(quiver.id);
        let set = crate::formulas::barrows(&self.p.equip);
        crate::formulas::set_effect(set, true, h.est, &mut self.p.hp, self.p.fixed[HP], &mut self.r);
        true
    }

    /// R30: the player's autocast spell at mob `k` (MagicSwingHandler.swing at an NPC; Blood Barrage, the one kit spell):
    /// MagicSpell.meetsRequirements (92 Magic, the runes: 1 soul, 4 blood, 4 death; then the rune_saving dial's draw, every
    /// cast of a person's, and the runes taken unless it saved them; short of runes the autocast is forgotten and the swing is
    /// none), its targets (findMultihitTargets in a multi-combat lair: the target, then up to 8 standing within a tile of its
    /// south-west tile, in the order RegionManager.getLocalEntities finds them), each its own accuracy roll and hit below
    /// calculateHit(29) (a splash -1), each capped at its target's hitpoints and healing the player a quarter of it at the
    /// swing (BloodSpells.fireEffect), then Ahrim's set effect on the target (a quarter of swings lower its Strength by 5);
    /// all land together 2 + ceil(distance / 2) ticks on.
    fn magic_swing(&mut self, k: usize) -> bool {
        if self.p.dynamic[MAG] < 92 || RUNES.iter().any(|&(id, n)| self.p.count(id) < n) {
            self.p.autocast = false;
            self.p.forgot = true;
            // selectAutoSpell(-1, true, true) with the autocast on: setAttackStyle(3), the staff's focus (defensive crush)
            self.p.defensive = true;
            self.p.worn_changed(true);
            return false;
        }
        if !(self.r.next_double() < self.cfg.rune_saving) {
            for &(id, n) in &RUNES {
                let s = self.p.slot_of(id).expect("the runes");
                self.p.inv[s].n -= n;
                if self.p.inv[s].n == 0 {
                    self.p.inv[s] = Slot::default();
                }
            }
        }
        let mut tg = [0usize; 9];
        tg[0] = k;
        let mut nt = 1;
        if self.lair.multi() {
            for j in 0..self.n {
                self.enter_chunk(j, false);
            }
            let (at, (ox, oy)) = (self.mobs[k].w.at(), self.g().align);
            // each attackable by the player (NPC.isAttackable: the lair's rule, and NPCBehavior.canBeAttackedBy's Attack option)
            let near = |j: usize, f: &Fight| {
                j != k && f.mobs[j].up(f.tick) && !NO_ATTACK.contains(&f.mobs[j].id) && f.lair.attackable(f, j) && (f.mobs[j].w.at().0 - at.0).abs() <= 1
                    && (f.mobs[j].w.at().1 - at.1).abs() <= 1
            };
            let mut others: Vec<usize> = (0..self.n).filter(|&j| near(j, self)).collect();
            // the chunks about the target column by column, each chunk's NPCs in the order they came into it
            let chunk = |c: i32, o: i32| (c + o).div_euclid(8);
            others.sort_by_key(|&j| (chunk(self.mobs[j].w.at().0, ox), chunk(self.mobs[j].w.at().1, oy), self.mobs[j].seq));
            for &j in others.iter().take(8) {
                tg[nt] = j;
                nt += 1;
            }
        }
        self.casts[nt] += 1;
        let acc = self.p.rolls().magic_accuracy();
        let max = crate::formulas::magic_max(29);
        let mut est = [0i32; 9];
        for (j, &t) in tg[..nt].iter().enumerate() {
            est[j] = if self.lands(acc, self.mobs[t].magic_defence(), 1.0) { self.r.random(max) } else { -1 };
        }
        let lair = self.lair;
        for (j, &t) in tg[..nt].iter().enumerate() {
            // adjustBattleState: the target's checkImpact, a hit over its hitpoints capped; then the heal
            let mut h = Hit { live: true, by: 0, at: t as u8 + 1, est: est[j], style: 2, states: 1, second: -1, pl: self.me as u8, ..Hit::default() };
            lair.on_swing_at(self, t, &mut h);
            est[j] = if h.est > self.mobs[t].hp { self.mobs[t].hp } else { h.est };
            // Skills.heal: over the most it is the most, but never below where it was (a brew's boost stays)
            if est[j] / 4 > 0 {
                let v = self.p.hp + est[j] / 4;
                self.p.hp = if v > self.p.fixed[HP] { self.p.fixed[HP].max(self.p.hp) } else { v };
            }
        }
        if self.p.ahrim() && self.r.random(100) < 25 {
            update(&mut self.mobs[k].lv[STR], -5, 0);
        }
        let delay = 2 + (euclid(self.p.w.at(), self.mobs[k].w.at()) * 0.5).ceil() as i32;
        let slot = self.hit_slot();
        let mut h = Hit { live: true, by: 0, at: k as u8 + 1, delay: delay - 1, est: est[0], style: 2, states: 1, second: -1, nt: nt as u8 - 1, pl: self.me as u8, ..Hit::default() };
        for j in 1..nt {
            h.tg[j - 1] = tg[j] as u8 + 1;
            h.te[j - 1] = est[j];
        }
        self.hits[slot] = h;
        self.q.push(Pulse::Hit(slot as u8));
        true
    }

    /// The Frozen timer on mob `k` for `ticks` as [Fight::freeze_player] has it on the player (none while frozen or
    /// immune; one that lands on it frozen lets it walk at its next walking update).
    pub fn freeze_mob(&mut self, k: usize, ticks: i32) {
        let m = &mut self.mobs[k];
        if m.frozen != 0 {
            m.thaw = true;
        } else if m.frozen_immune == 0 {
            m.frozen = 1;
            m.frozen_at = ticks;
        }
    }

    // ---- hits landing ----

    /// ImpactHandler.manualHit (or handleImpact with no swing) at the player by `by` (a mob's place + 1): damage that is no
    /// swing (no prayer, no swung, not incoming, no retaliation), after `delay` ticks (0: now); `kind` the lair's tag.
    pub fn hurt(&mut self, by: u8, amount: i32, delay: i32, kind: i32) {
        if delay > 0 {
            let slot = self.hit_slot();
            self.hits[slot] = Hit { live: true, by, at: 0, delay, passed: 0, impact: true, est: amount, style: 0, most: 0, kind, manual: true, second: -1, n: 0, later: false, ests: [0; 4], states: 1, nt: 0, tg: [0; 8], te: [0; 8], pl: self.me as u8, bolt: 0 };
            self.q.push(Pulse::Hit(slot as u8));
            return;
        }
        self.damage_player(by, amount.min(self.p.hp));
    }

    /// Damage on the player (ImpactHandler.handleImpact): its fall at 0. No retaliation: only a swing's onImpact brings that.
    fn damage_player(&mut self, _by: u8, est: i32) {
        // a fallen player takes it too (the chamber has no death sequence: a brew drunk after the fall left it hitpoints,
        // which the Corporeal Beast's core leeches), and at 0 the chamber's death rule runs again
        if est >= 0 {
            let est = est.min(self.p.hp);
            self.p.hp -= est;
            if let Some(t) = self.tape.as_deref_mut() {
                t.hit(self.me, est, 1);
            }
            if self.p.hp < 1 {
                self.player_died();
            }
        }
    }

    fn land(&mut self, h: Hit) {
        if h.at == 0 {
            if self.p.dead {
                // a swing's impact still runs on a fallen player (the chamber has no death sequence): its lair's
                // effects before the damage, none after (seat_dks.txt: a Spinolyp's prayer drain on a death's step)
                if !h.manual {
                    let lair = self.lair;
                    lair.on_player(self, &h, true);
                }
                // ImpactHandler.handleImpact at 0 hitpoints: the combat pulse stopped and the chamber's death rule again
                // (its pulses cleared, the NPCs on it stopped), then the swing's onImpact (seat_tiles.txt's Dagannoth
                // Kings: a Spinolyp's hit after Prime's felling one stops the attack the felling one's retaliation began,
                // and that restart's reset walking queue keeps this one from retaliating)
                if h.est >= 0 || h.manual {
                    self.player_died();
                }
                let tick = self.tick;
                if !h.manual && !self.p.attacking() && self.p.c.next_attack < tick && self.p.w.qlen == 0 && !(self.p.current == 2 && self.p.walk_on) {
                    self.attack(h.by as usize - 1);
                }
                if !h.manual {
                    let worn = self.p.worn();
                    crate::formulas::wear_armour(&mut self.r, worn);
                }
                return;
            }
            if h.manual {
                self.damage_player(h.by, h.est.min(self.p.hp));
                return;
            }
            let lair = self.lair;
            lair.on_player(self, &h, true);
            if self.p.dead {
                return;
            }
            // a splash lands nothing, but the swing's onImpact still comes (the retaliation)
            if let Some(t) = self.tape.as_deref_mut() {
                t.hit(self.me, h.est.clamp(0, self.p.hp), if h.est >= 0 { 1 } else { -1 });
            }
            if h.est >= 0 {
                let est = h.est.min(self.p.hp);
                self.p.hp -= est;
                if self.p.hp < 1 {
                    self.player_died();
                }
            }
            if !self.p.dead {
                lair.on_player(self, &h, false);
            }
            // Entity.onImpact's retaliation: a player its hit felled too (the chamber has no death sequence to stop it)
            let tick = self.tick;
            if !self.p.attacking() && self.p.c.next_attack < tick && self.p.w.qlen == 0 && !(self.p.current == 2 && self.p.walk_on) {
                self.attack(h.by as usize - 1);
            }
            // then Player.onImpact's armour wear
            let worn = self.p.worn();
            crate::formulas::wear_armour(&mut self.r, worn);
            return;
        }
        if h.at as i32 == WHO {
            self.titan_hit(h);
            return;
        }
        let k = h.at as usize - 1;
        // R39: whose hit lands (the titan's draws its target's retaliation onto it)
        self.striker = h.by;
        let open = |f: &Fight| f.mobs[k].hp > 0 && f.mobs[k].died < 0 && f.mobs[k].immune <= f.tick;
        if !open(self) {
            return;
        }
        let lair = self.lair;
        let mut h = h;
        if h.bolt > 0 {
            let est = crate::formulas::bolt(h.bolt, h.est, self.mobs[k].hp, &mut self.p.hp, self.p.fixed[HP], self.cfg.bolt_effects, &mut self.r);
            (h.est, h.ests[0], h.bolt) = (est, est, 0);
        }
        if h.style == 2 && h.by == 0 {
            // R30: the player's spell (MagicSwingHandler.impact, then onImpact): each target's hit lands (a splash none),
            // then each one still standing takes its onImpact (CombatSwingHandler.onImpact, each target's battle state, a
            // splash's too: the lair's own, the Giant Mole's dig draw; else Entity.onImpact, it fights back)
            let mut all = [(0usize, 0i32); 9];
            all[0] = (k, h.est);
            for j in 0..h.nt as usize {
                all[j + 1] = (h.tg[j] as usize - 1, h.te[j]);
            }
            let all = &all[..1 + h.nt as usize];
            for &(t, est) in all {
                if est >= 0 && self.mobs[t].hp > 0 && self.mobs[t].died < 0 && self.mobs[t].immune <= self.tick {
                    self.damage_npc(t, est);
                }
            }
            for &(t, _) in all {
                if self.mobs[t].hp > 0 && self.mobs[t].died < 0 && self.mobs[t].immune <= self.tick {
                    lair.on_npc(self, t, &Hit { est: 0, nt: 0, ..h });
                }
            }
            return;
        }
        if h.states == 0 {
            // a dark bow's second arrow: its damage alone (RangeSwingHandler.impact's pulse a tick after the first)
            self.damage_npc(k, h.est);
            return;
        }
        if h.n > 0 && (h.style == 1 || h.later) {
            // RangeSwingHandler.impact (DualWield.impact the same): the first arrow, the second a tick later with nothing else, then onImpact
            self.damage_npc(k, h.ests[0]);
            if open(self) {
                if h.ests[1] >= 0 {
                    let slot = self.hit_slot();
                    self.hits[slot] = Hit { live: true, delay: 0, passed: 0, impact: false, est: h.ests[1], n: 0, states: 0, ..h };
                    self.q.push(Pulse::Hit(slot as u8));
                }
                lair.on_npc(self, k, &Hit { est: 0, n: 0, ..h });
            }
            return;
        }
        if h.n > 0 {
            // R30: a swing of more than one hit: each lands in turn (handleImpact), then each battle state's onImpact (the
            // lair's own after its damage, with nothing more to land)
            for &est in &h.ests[..h.n as usize] {
                if open(self) {
                    self.damage_npc(k, est);
                }
            }
            for _ in 0..h.states {
                if open(self) {
                    lair.on_npc(self, k, &Hit { est: 0, n: 0, ..h });
                }
            }
            return;
        }
        lair.on_npc(self, k, &h);
    }

    /// The generic landing of the player's hit on mob `k`: damage, death (its death sequence), retaliation.
    pub fn land_npc(&mut self, k: usize, h: &Hit) {
        if self.damage_npc(k, h.est) {
            self.retaliate(k);
        }
    }

    /// Damage on mob `k`; false when it fell (its death sequence starts).
    pub fn damage_npc(&mut self, k: usize, est: i32) -> bool {
        let tick = self.tick;
        let est = est.min(self.mobs[k].hp);
        self.mobs[k].hp -= est;
        if let Some(t) = self.tape.as_deref_mut() {
            t.hit(2 * self.np + k, est.max(0), if est >= 0 { 1 } else { -1 });
        }
        if est > 0 {
            let m = &mut self.mobs[k];
            if m.log[self.me] == 0 {
                m.first[self.me] = 1 + m.first.iter().filter(|&&x| x > 0).count() as u8;
            }
            m.log[self.me] += est;
        }
        if self.mobs[k].hp <= 0 {
            let (log, first) = (std::mem::take(&mut self.mobs[k].log), std::mem::take(&mut self.mobs[k].first));
            let killer = (0..self.np).fold(0, |best, i| if log[i] > log[best] || (log[i] > 0 && log[i] == log[best] && first[i] < first[best]) { i } else { best });
            if log[killer] > 0 {
                if killer == self.me { self.p.combat_time = -100 } else { self.bench[killer].p.combat_time = -100 }
            }
            self.mobs[k].died = tick;
            self.mobs[k].frozen = 0; // Frozen clears on death
            self.mobs[k].thaw = false;
            self.mobs[k].c.running = false;
            self.mobs[k].c.victim = -1;
            // the player's own kill stops its fight; a titan's leaves the player's pulse to find its victim dead
            if self.p.c.victim == k as i32 + 1 && self.striker as i32 != WHO {
                self.p.stop_combat();
            }
            let id = self.mobs[k].id;
            let death = self.cfg.deaths.iter().find(|d| d.0 == id).map_or(self.mobs[k].death, |d| d.1);
            self.q.push(Pulse::Death(k as u8, death));
            let lair = self.lair;
            lair.fell(self, k);
            return false;
        }
        true
    }

    /// Entity.onImpact for mob `k`: a monster hit while idle fights back.
    pub fn retaliate(&mut self, k: usize) {
        let m = self.mobs[k];
        // Entity.onImpact: not on its way home (it fights back once there)
        if !(m.c.victim >= 0 && m.c.running) && !m.returning && !m.interaction_locked(self.tick) && m.c.next_attack < self.tick {
            // the hit's striker: the titan's draws it onto the titan
            let by = if self.striker as i32 == WHO && self.titan_up() { WHO } else { 0 };
            self.mob_attack_at(k, by);
        }
    }

    /// Boss.Chamber.startDeath: no death sequence; the fight stops where it stands, the lair's NPCs leave it be.
    fn player_died(&mut self) {
        self.p.dead = true;
        self.p.stop_combat();
        self.p.current = 0;
        self.p.walk_on = false;
        for k in 0..self.n {
            if self.on_me(k) {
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
        {
            let m = &self.mobs[k];
            if m.w.has_path() && m.c.running && m.c.victim == 0 && m.vp as usize == self.me && !(m.w.qlen == 1 && (m.w.queue[m.w.qhead].x as i32, m.w.queue[m.w.qhead].y as i32) == at) {
                return;
            }
        }
        let g = self.g();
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

    /// Mob `k`'s combat pulse's MovementPulse.updatePath toward the player (the dumb pathfinder).
    pub fn mob_chase(&mut self, k: usize) {
        let m = self.mobs[k];
        if m.move_locked > self.tick {
            return;
        }
        let v = m.c.victim.max(0);
        let (at, vs) = self.place(v);
        let (vc, vw) = (self.combat(v), if v == WHO { self.titan.unwrap().w } else { self.p.w });
        let vfights = vc.running && vc.victim == k as i32 + 1;
        let vpath1 = vw.qlen == 1 && (vw.queue[vw.qhead].x as i32, vw.queue[vw.qhead].y as i32) == at;
        if vw.has_path() && vfights && !vpath1 {
            return;
        }
        let g = self.g();
        let me = m.w.at();
        let loc = if !self.moving(v) && standing_in(me.0, me.1, m.size, m.size, at.0, at.1, vs, vs) { border(g, me, m.size, at, vs) } else { None };
        if loc.is_some() && m.c.prev == loc && m.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(if at == OUTSIDE { AWAY } else { at });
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

    /// The walk click's MovementPulse.update; true when it ends.
    fn walk_pulse(&mut self) -> bool {
        let g = self.g();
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

    /// Mob `k`'s walk back to its spawn (its MovementPulse.update, the smart pathfinder): true when it stands there.
    fn mob_return(&mut self, k: usize) -> bool {
        let g = self.g();
        let m = &mut self.mobs[k];
        let (me, to) = (m.w.at(), m.spawn);
        if m.ret_end.is_none() || (m.w.qlen <= 1 && euclid(m.ret_end.unwrap(), me) > 0.0) || (m.ret_cut && euclid(to, me) < 14.0) {
            let mag = euclid(me, to);
            let (points, _, _) = if mag >= 25.0 {
                let (vx, vy) = ((to.0 - me.0) as f64 / mag * 25.0, (to.1 - me.1) as f64 / mag * 25.0);
                m.ret_cut = true;
                smart_sized(g, me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0, m.size)
            } else {
                m.ret_end = None;
                m.ret_cut = false;
                smart_sized(g, me, to, 0, m.size)
            };
            if !points.is_empty() {
                m.w.reset();
                for &(x, y) in &points {
                    m.w.add_path(x, y);
                }
                if m.ret_end.is_none() {
                    m.ret_end = points.last().copied();
                }
            }
        }
        m.ret_end == Some(me)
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
        // a fallen player's pulse still swings this tick (the chamber has no death sequence: CombatPulse sees none)
        if !self.mobs[k].up(self.tick) {
            return true;
        }
        if self.lair.hidden(self, k) {
            self.p.stop_combat();
            return false;
        }
        let kind = self.player_can_swing();
        if kind != 1 {
            // CombatPulse.interactable: a movement lock stops the path; a freeze does not (the walk waits for it)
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
            if !self.lair.attackable(self, k) {
                return true;
            }
            // a player's spell is 5 ticks whatever the weapon (CombatPulse.pulse), then the attack speed dial
            let speed = if self.p.autocast { 5 } else { self.p.speed };
            if !self.player_swing(k) {
                return false;
            }
            self.mobs[k].attacker = true; // setCombatFlags
            self.mobs[k].ap = self.me as u8;
            self.mobs[k].by_titan = false;
            self.mobs[k].swung_at = self.tick;
            self.p.c.next_attack = self.tick + self.attack_delay(speed);
        }
        self.mobs[k].hp < 1 || self.p.hp < 1
    }

    /// CombatPulse.pulse for mob `k`; true when it ends.
    fn mob_combat(&mut self, k: usize) -> bool {
        let m = self.mobs[k];
        let at_titan = m.c.victim == WHO;
        if m.hp <= 0 || m.died >= 0 || (!at_titan && self.p.dead) || (at_titan && !self.titan_up()) {
            return true;
        }
        let lair = self.lair;
        let out = !at_titan && !lair.holds(self, self.me);
        let mut kind = if out { 0 } else if at_titan { lair.can_swing_titan(self, k) } else { lair.can_swing(self, k) };
        if kind != 1 {
            // CombatPulse.interactable: a mover whose movement is locked (on its way back to its spawn) makes no path, and
            // its swing at a moving victim just out of reach is none (Supreme at a ranged player stepping off, the Kings);
            // nor is there a path to a victim gone out of the lair
            if self.mobs[k].move_locked <= self.tick && !out {
                self.mob_chase(k);
            } else {
                kind = 0;
            }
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
            if at_titan {
                if !lair.swing_titan(self, k) {
                    return false;
                }
            } else {
                if !lair.swing(self, k) {
                    return false;
                }
                self.p.combat_time = self.tick; // setCombatFlags: the victim in combat (R41: the boss's choice among a party)
                self.p_attacker = k as i32 + 1; // and its combat-attacker (the titan's join)
            }
            let speed = data().npc(m.id).speed;
            self.mobs[k].c.next_attack = self.tick + speed;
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
        let kind = self.far_can_swing_by(WHO, 7);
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
            self.mobs[k].swung_at = self.tick;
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
        let loc = if !self.moving(v) && standing_in(me.0, me.1, size, size, at.0, at.1, vs, vs) { border(self.g(), me, size, at, vs) } else { None };
        if loc.is_some() && t.c.prev == loc && t.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _) = if mag >= 14.0 {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * 14.0, (to.1 - me.1) as f64 / mag * 14.0);
            dumb(self.g(), me, size, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            dumb(self.g(), me, size, to, if loc.is_some() { 0 } else { vs })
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
        let g = self.g();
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
        let attacking = t.c.running && t.c.victim > 0 && { let m = &self.mobs[t.c.victim as usize - 1]; !m.gone && m.died >= 0 || m.up(tick) };
        if !attacking && (self.p.attacking() || (tick - self.p.combat_time) * 600 < 10_000) {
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
        let g = self.g();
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
        let (points, ok, near) = crate::path::smart_sized(self.g(), at, crate::titan::follow_to(self.g(), at, t.size(), me, self.p.w.moving), 0, t.size());
        let ends = crate::titan::follow_ends(self.g(), at, t.size(), me, self.p.w.has_path(), &points, !ok || near);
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
        if !(self.p.attacking() || (tick - self.p.combat_time) * 600 < 10_000) {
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
            && (self.p.attacking() || (tick - self.p.combat_time) * 600 < 10_000 || (t.c.running && t.c.victim > 0))
            && t.special_delay <= tick
    }


    /// R39: the titan's swing at mob `k` (MultiSwingHandler.swing and SteelTitanNPC's): this swing's style the one drawn
    /// last time (melee only from melee reach, else ranged), the next drawn now; rolled as an NPC at an NPC (its magic
    /// defence level the lair's); a charge's Steel of Legends three more hits beside it; each through the lair's
    /// beforeDamageReceived (the Corporeal Beast halves it) and capped at the mob's hitpoints.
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
        let def = crate::titan::npc_defence(d, &m.lv, style, (m.magic_def >= 0).then_some(m.magic_def));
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
        let lair = self.lair;
        for &h in &hits[..n] {
            let mut hit = Hit { by: WHO as u8, at: k as u8 + 1, est: h.min(self.mobs[k].hp), style, ..Hit::default() };
            lair.on_swing_at(self, k, &mut hit);
            self.send(WHO as u8, k as u8 + 1, delay, hit.est, style, max, 0);
        }
        true
    }

    /// R39: mob `k`'s generic swing at the titan in `style` (MeleeSwingHandler, RangeSwingHandler, MagicSwingHandler at
    /// an NPC): rolled against the titan's defence, no prayer, capped at its hitpoints; a magic miss splashes.
    pub fn npc_at_titan(&mut self, k: usize, style: i32) -> bool {
        let m = self.mobs[k];
        let d = data().npc(m.id);
        let (at, _) = self.place(WHO);
        let dist = euclid(m.w.at(), at);
        let lands = self.m.next_double() < chance(m.accuracy(style), crate::titan::defence(style, d.bonus_type), 1.0);
        let (delay, hit) = match style {
            2 => (2 + (dist * 0.5).ceil() as i32, if lands { self.r.random(m.max_hit(2)) } else { -1 }),
            1 => (1 + (dist * 0.3).ceil() as i32, if lands { self.r.random(m.max_hit(1) + 1) } else { 0 }),
            _ => (1, if lands { self.r.random(m.max_hit(0) + 1) } else { 0 }),
        };
        let hit = hit.min(self.titan.map_or(0, |t| t.hp));
        self.send(k as u8 + 1, WHO as u8, delay, hit, style, m.max_hit(style), 0);
        true
    }

    /// R39: a hit landing on the titan: its hitpoints, its death (DeathTask: its death sequence, then Familiar.finalizeDeath
    /// dismisses it); an idle titan hit fights back.
    fn titan_hit(&mut self, h: Hit) {
        let tick = self.tick;
        let Some(t) = self.titan.as_mut() else { return };
        if !t.up() {
            return;
        }
        if h.est >= 0 {
            t.hp -= h.est.min(t.hp);
        }
        if t.hp < 1 {
            t.died = tick;
            t.c.running = false;
            t.c.victim = -1;
            t.follow = false;
            let ticks = crate::seat::tables().deaths.get("titan").and_then(|v| v.first()).map_or(6, |x| x.1);
            self.q.push(Pulse::Death(WHO as u8, ticks));
            for k in 0..self.n {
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
                    self.q.push(Pulse::Item(self.me as u8, slot, id, op));
                }
                to @ (Packet::Walk(x, y) | Packet::Click(x, y)) => {
                    let p = &mut self.p;
                    let click = matches!(to, Packet::Click(..));
                    // InteractionListeners.run: no click works while its player is held
                    if p.locked(tick) || (click && p.move_lock > tick) {
                        continue;
                    }
                    // processWalkPacket: a click past a walk's reach is taken to a tile short of it, toward the click
                    let me = p.w.at();
                    let mag = euclid(me, (x, y));
                    let (x, y) = if mag > crate::path::WALK_REACH {
                        (me.0 + ((x - me.0) as f64 / mag * (crate::path::WALK_REACH - 1.0)).floor() as i32, me.1 + ((y - me.1) as f64 / mag * (crate::path::WALK_REACH - 1.0)).floor() as i32)
                    } else {
                        (x, y)
                    };
                    p.w.reset();
                    p.clear_pulse();
                    p.walk_gen += 1;
                    p.walk_click = click;
                    p.walk_on = true;
                    p.walk_to = (x, y);
                    p.walk_interact = None;
                    p.walk_truncated = false;
                    p.stall_at = None;
                    p.stall = 0;
                    p.current = 2;
                    let g = p.walk_gen;
                    self.q.push(Pulse::Walk(self.me as u8, g));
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
        let item = p.inv[slot];
        // a stack onto the same worn stack (a ranged kit's ammunition: gwd.rs's)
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
        if weapon {
            self.weapon_changed();
        }
    }

    /// WeaponInterface.updateInterface on a change of weapon (a wield, or one taken off: the Chaos Elemental's Madness): a
    /// weapon that is no staff, or none, drops the autocast; the staff it was chosen with brings it back (restoreAutocast)
    /// unless it was forgotten.
    pub fn weapon_changed(&mut self) {
        let (spell, staff) = (self.kit().spell, self.kit().main[0]);
        let p = &mut self.p;
        p.autocast = spell > 0 && !p.forgot && p.equip[3].n > 0 && p.equip[3].id == staff;
    }

    /// ConsumableListener: the Eat or Drink click on `slot`.
    fn consume(&mut self, slot: usize, id: i32) {
        let tick = self.tick;
        let p = &mut self.p;
        let max = p.fixed[HP];
        let heal = |p: &mut Player, n: i32| p.hp = if p.hp + n > max { max.max(p.hp) } else { p.hp + n }; // Skills.heal: never lowers hitpoints over the maximum
        match id {
            COMBO => {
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
            FOOD | MANTA => {
                if p.next_consume < tick && p.next_eat < tick {
                    if p.inv[slot].id == id {
                        p.inv[slot] = Slot::default();
                    }
                    let n = if id == FOOD { 20 } else { 22 };
                    heal(p, n);
                    // R10: a Max cape is the Hitpoints cape (SkillcapeFunctions.extra): food heals a tenth more, its
                    // fraction a chance of one more drawn on the player's r (a shark's 2.0 draws too: a manta ray's 2.2
                    // heals 3 a fifth of the time)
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
            id if OVERLOAD.contains(&id) => {
                if !(p.next_consume < tick && p.next_drink < tick) {
                    return;
                }
                // Overload.Drink: refused while one runs or at 50 hitpoints or under (a lair is no PvP zone, the world's
                // power on), the drink's clock set either way (ConsumableListener)
                if p.ov == 0 && p.hp > 50 {
                    let dose = OVERLOAD.iter().position(|&x| x == id).unwrap();
                    if p.inv[slot].id == id {
                        p.inv[slot] = Slot { id: if dose < 3 { OVERLOAD[dose + 1] } else { VIAL }, n: 1 };
                    }
                    overload_boost(p);
                    (p.ov, p.ov_elapsed, p.ov_hits, p.ov_dealt) = (1, 0, 0, 0);
                }
                p.next_drink = tick + 1;
            }
            id if REGULAR.iter().chain(ANTIPOISONS.iter().map(|a| &a.0)).any(|ids| ids.contains(&id)) => {
                if !(p.next_consume < tick && p.next_drink < tick) {
                    return;
                }
                let (ids, immunity) = REGULAR.iter().map(|ids| (ids, 0)).chain(ANTIPOISONS.iter().map(|a| (&a.0, a.1))).find(|(ids, _)| ids.contains(&id)).unwrap();
                let dose = ids.iter().position(|&x| x == id).unwrap();
                if p.inv[slot].id == id {
                    p.inv[slot] = Slot { id: if dose < 3 { ids[dose + 1] } else { VIAL }, n: 1 };
                }
                let boost = |p: &mut Player, s: usize| {
                    let st = p.fixed[s];
                    let delta = (3.0 + 0.1 * st as f64) as i32;
                    update(&mut p.dynamic[s], delta, st + delta);
                };
                match REGULAR.iter().position(|r| r == ids) {
                    Some(0) => boost(p, ATT),
                    Some(1) => boost(p, STR),
                    Some(2) => boost(p, DEF),
                    // RestoreEffect(10, 0.3): defence, attack, strength, magic and ranged back up to their levels
                    Some(_) => {
                        for s in [DEF, ATT, STR, MAG, RNG] {
                            let st = p.fixed[s];
                            if p.dynamic[s] < st {
                                update(&mut p.dynamic[s], (10.0 + st as f64 * 0.3) as i32, st);
                            }
                        }
                    }
                    // PoisonImmunity.onRegister: the poison cured, immune for its ticks
                    None => {
                        p.poison = 0;
                        p.antipoison = tick + immunity;
                    }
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
                        // and Summoning, at a fresh account's level 1 (R43: a familiar's 99)
                        let st = p.summoning_max;
                        if p.summoning < st {
                            update(&mut p.summoning, (8.0 + st as f64 * 0.25) as i32, st);
                        }
                    }
                    6 => boost(p, RNG, 4.0, 0.10),
                    _ => {
                        // super antipoison: cured, and immune for 6 minutes
                        p.poison = 0;
                        p.antipoison = tick + 600;
                    }
                }
                p.next_drink = tick + 1;
            }
        }
    }

    /// NPC.walkToNextDest for mob `k`: true when it stays put this time.
    pub fn walk_next(&mut self, k: usize) -> bool {
        if self.r.next_bool() {
            return true;
        }
        let tick = self.tick;
        let m = &mut self.mobs[k];
        m.next_walk = tick + 5 + self.r.next_int(10);
        let radius = m.walk_radius / 2;
        let x = self.r.random2(-radius, radius + 1);
        let y = self.r.random2(-radius, radius + 1);
        let g = self.g();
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

    /// The ticks mob `k` waits to stand again: a trip's boss (the lair's slot 0, [Cfg::boss_respawn] set) his, else `ticks`.
    pub fn respawn_boss(&self, k: usize, ticks: i32) -> i32 {
        if self.slots[0] == Some(k) && self.cfg.boss_respawn > 0 { self.cfg.boss_respawn } else { ticks }
    }

    /// Mob `k` gone until `ticks` from now, then back at its spawn at full health.
    pub fn respawn_in(&mut self, k: usize, ticks: i32) {
        let tick = self.tick;
        let m = &mut self.mobs[k];
        m.died = -1;
        m.hp = m.max;
        m.lv = m.fixed;
        m.respawn = tick + ticks;
        m.respawning = true;
        m.c = Combat::default();
    }

    /// The generic NPC tick: its respawn, NPC.handleTickActions (an idle walk, its aggression), its step and timers.
    pub fn mob_tick(&mut self, k: usize) {
        let tick = self.tick;
        let m = self.mobs[k];
        if m.gone {
            return;
        }
        if m.respawn > tick {
            if m.respawn - tick == 2 {
                self.mobs[k].teleport = Some(m.spawn); // lands at its next walking update (the respawn's tick)
            }
            return;
        }
        if m.respawning && m.respawn <= tick {
            let mm = &mut self.mobs[k];
            mm.hp = mm.max;
            mm.lv = mm.fixed;
            mm.respawning = false;
            if mm.returning {
                // killed on its way home: its walk ends at the respawn (the return pulse's end: back at its spawn)
                (mm.c.running, mm.c.victim, mm.move_locked, mm.returning) = (false, -1, 0, false);
            }
            if self.cfg.swing_phase >= 0 && self.slots[0] == Some(k) {
                self.mobs[k].c.next_attack = tick + self.cfg.swing_phase; // R23's drill: his first swing's phase
            }
        }
        if self.mobs[k].died < 0 {
            self.actions(k);
        }
        self.mob_step(k);
    }

    /// Entity.tick for mob `k`: its walking queue (a teleport due lands in place of a step), its SkillRestore.
    pub fn mob_step(&mut self, k: usize) {
        let tick = self.tick;
        if let Some(to) = self.mobs[k].teleport {
            let mm = &mut self.mobs[k];
            mm.teleport = None;
            mm.w.teleport(to);
        } else if self.mobs[k].frozen != 0 && !self.mobs[k].thaw {
            // WalkingQueue.update: a frozen entity takes no step (R30's Ice Cleave)
            self.mobs[k].w.moving = false;
        } else if self.mobs[k].died < 0 && (self.mobs[k].move_locked <= tick || self.mobs[k].returning) {
            self.mobs[k].w.walk();
        }
        let mm = &mut self.mobs[k];
        mm.thaw = false;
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
        // its timers (Entity.tick's last): Frozen, then FrozenImmunity 7 ticks, as the player's
        if mm.frozen == 2 && mm.frozen_at <= tick {
            mm.frozen = 0;
            mm.frozen_immune = 1;
            mm.frozen_immune_at = 7;
        } else if mm.frozen_immune == 2 && mm.frozen_immune_at <= tick {
            mm.frozen_immune = 0;
        }
        if mm.frozen == 1 {
            mm.frozen = 2;
            mm.frozen_at += tick;
        }
        if mm.frozen_immune == 1 {
            mm.frozen_immune = 2;
            mm.frozen_immune_at += tick;
        }
    }

    /// NPC.handleTickActions for mob `k`: an idle walk, then AggressiveHandler.selectTarget.
    pub fn actions(&mut self, k: usize) {
        let tick = self.tick;
        let m = self.mobs[k];
        if m.interaction_locked(tick) {
            return;
        }
        let attacking = m.c.victim >= 0 && m.c.running;
        // CombatPulse.isInCombat: its combat-attacker (the last player to swing at it) attacks
        let in_combat = m.attacker && if m.by_titan { self.titan.is_some_and(|t| t.c.running && t.c.victim > 0) } else { self.player(m.ap as usize).attacking() };
        // a world spawn walked past 1.5 x its walk radius (of 20 or less) from its spawn goes back there: its aggression
        // paused and its next walk put off by the radius + 1, its movement locked until it arrives, its fight given up
        // (CombatPulse.stop): a fighter follows it and hits it on the way
        let wr = m.walk_radius;
        if m.move_locked <= tick && !m.scripted && wr > 0 && wr <= 20 && euclid(m.w.at(), m.spawn) > (wr as f64 * 1.5).floor() {
            if m.returning {
                return;
            }
            let mm = &mut self.mobs[k];
            (mm.agg_pause, mm.next_walk, mm.move_locked, mm.c.running, mm.c.victim) = (tick + wr + 1, tick + wr + 1, tick + 100, false, -1);
            (mm.returning, mm.ret_end, mm.ret_cut) = (true, None, false);
            mm.w.reset(); // the lock stops the step it was taking
            self.q.push(Pulse::Return(k as u8));
            return;
        }
        if m.move_locked <= tick && m.walks && !attacking && !in_combat && m.next_walk < tick && self.walk_next(k) {
            return;
        }
        if m.aggressive && !m.returning && (m.agg_switch || !attacking) && m.agg_pause <= tick {
            if self.r.next_int(10) > m.agg_ratio {
                return;
            }
            if self.np > 1 {
                return self.select(k, attacking);
            }
            // AggressiveBehavior.canSelectTarget: in its radius, not dead (DeathTask: a player fallen in a chamber has no
            // death sequence, so it stays a target), a level no more than twice its own
            let (at, me) = (self.p.w.at(), self.mobs[k].w.at());
            let near = (at.0 - me.0).abs() <= m.agg_radius && (at.1 - me.1).abs() <= m.agg_radius;
            if near && 126 <= m.level << 1 {
                // AggressiveHandler.selectTarget: one attacking takes the target again (setVictim: its time-out starts over)
                if attacking { self.mobs[k].c.timeout = 0 } else { self.mob_attack(k) }
            }
        }
    }

    /// R41: AggressiveHandler.selectTarget among a party (CorporealBeastNPC.ROOM's getLogicalTarget): the players in its
    /// radius (a fallen one too: a chamber's fall has no death sequence), the lowest priority flag (in combat: swung at in
    /// the last 10 s; interaction locked; picked by it and its victim now), a tie drawn from `r` over them in party order.
    /// The one picked is in focus after; one attacking takes it as its victim (setVictim), else attacks it.
    fn select(&mut self, k: usize, attacking: bool) {
        let tick = self.tick;
        let m = self.mobs[k];
        let me = m.w.at();
        let (mut best, mut tied, mut n) = (i32::MAX, [0usize; PARTY], 0);
        for i in 0..self.np {
            let p = self.player(i);
            let at = p.w.at();
            if (at.0 - me.0).abs() > m.agg_radius || (at.1 - me.1).abs() > m.agg_radius || 126 > m.level << 1 {
                continue;
            }
            let flag = ((tick - p.combat_time) * 600 < 10_000) as i32 + p.locked(tick) as i32 + (p.aggressor && m.c.running && m.c.victim == 0 && m.vp as usize == i) as i32;
            if flag < best {
                (best, n) = (flag, 0);
            }
            if flag == best {
                tied[n] = i;
                n += 1;
            }
        }
        if n == 0 {
            return;
        }
        let i = if n == 1 { tied[0] } else { tied[self.r.random(n as i32) as usize] };
        self.focus(i);
        self.p.aggressor = true;
        if attacking {
            let mm = &mut self.mobs[k];
            (mm.c.victim, mm.vp, mm.c.timeout) = (0, i as u8, 0);
        } else {
            self.mob_attack(k);
        }
    }

    /// Lean.ticks: whether mob `k` ticks this tick in a lean world (the pool's and the live world's), which skips an NPC's
    /// whole tick when no player stands within Space.RADIUS (15) plus the larger of 10 and its aggression radius + 2
    /// (Chebyshev, from its south-west tile); one dead (its respawn to come), in combat (swung at within 10 s of game
    /// clock: NPC.inCombat) or attacking ticks wherever it is.
    pub fn wakes(&self, k: usize) -> bool {
        let m = &self.mobs[k];
        if m.respawn >= self.tick || (self.tick - m.swung_at) * 600 < 10_000 || (m.c.victim >= 0 && m.c.running) {
            return true;
        }
        let reach = 15 + 10.max(if m.aggressive { m.agg_radius + 2 } else { 0 });
        let a = m.w.at();
        (0..self.np).any(|i| {
            let b = self.player(i).w.at();
            (a.0 - b.0).abs().max((a.1 - b.1).abs()) <= reach
        })
    }

    /// A pulse of the lair's for mob `k` into the world's pulse list (GameWorld.getPulser().submit): [Lair::pulse] runs it.
    pub fn submit(&mut self, k: usize) {
        self.q.push(Pulse::Lair(k as u8, 0));
    }

    /// A pulse of the lair's for mob `k` with its `tag`: [Lair::tagged] runs it.
    pub fn submit_tagged(&mut self, k: usize, tag: i32) {
        self.q.push(Pulse::Tagged(k as u8, 0, tag));
    }

    /// One tick of the world for this lair.
    pub fn world_tick(&mut self) {
        // PacketProcessor: each player's clicks in turn (R41: a party's in its order, as their acts went in)
        for i in 0..self.np {
            self.focus(i);
            self.packets();
        }
        let n = self.q.len();
        let lair = self.lair;
        self.striker = 0;
        for j in 0..n {
            self.q_live = j + 1;
            let keep = match self.q.get(j) {
                Pulse::Combat(w) if w >= PL => {
                    self.focus((w - PL) as usize);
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
                    if self.mobs[k].c.victim == 0 {
                        self.focus(self.mobs[k].vp as usize);
                    }
                    if !self.mobs[k].c.running {
                        false
                    } else if self.mob_combat(k) {
                        self.mobs[k].c.running = false;
                        false
                    } else {
                        self.mobs[k].c.running
                    }
                }
                Pulse::Walk(i, gen) => {
                    self.focus(i as usize);
                    if !self.p.walk_on || self.p.walk_gen != gen {
                        false
                    } else if self.p.walk_click && self.p.w.at() == self.p.walk_to {
                        self.p.walk_on = false;
                        lair.arrived(self);
                        false
                    } else if self.walk_pulse() {
                        self.p.walk_on = false;
                        false
                    } else {
                        true
                    }
                }
                Pulse::Item(i, slot, id, op) => {
                    self.focus(i as usize);
                    // InteractPlugin.handleItemOption's pulse: nothing while the player is locked (Madness's tick)
                    if !self.p.locked(self.tick) {
                        if op == 0 { self.wield(slot as usize, id) } else { self.consume(slot as usize, id) }
                    }
                    false
                }
                Pulse::Death(k, left) => {
                    if left > 1 {
                        self.q.push(Pulse::Death(k, left - 1));
                    } else {
                        lair.died(self, k as usize);
                    }
                    false
                }
                Pulse::Return(k) => {
                    let k = k as usize;
                    if !self.mobs[k].returning {
                        false
                    } else if self.mob_return(k) {
                        // arrived: the fight it left stops, its movement free again
                        let mm = &mut self.mobs[k];
                        (mm.c.running, mm.c.victim, mm.move_locked, mm.returning) = (false, -1, 0, false);
                        false
                    } else {
                        true
                    }
                }
                Pulse::Lair(k, count) => {
                    if lair.pulse(self, k as usize, count) {
                        self.q.push(Pulse::Lair(k, count + 1));
                    }
                    false
                }
                Pulse::Tagged(k, count, tag) => {
                    if lair.tagged(self, k as usize, count, tag) {
                        self.q.push(Pulse::Tagged(k, count + 1, tag));
                    }
                    false
                }
                Pulse::Hit(h) => {
                    let h = h as usize;
                    let hit = self.hits[h];
                    if hit.at == 0 || hit.by == 0 {
                        self.focus(hit.pl as usize);
                    }
                    if self.mob_gone(hit.by) || self.mob_gone(hit.at) {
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
        self.q_live = 0;
        // the agent's watch (Agent.watch): what the player lost over the tick's pulses, heals netted
        for i in 0..self.np {
            self.focus(i);
            if self.last_hp >= 0 && self.p.hp < self.last_hp {
                self.taken += self.last_hp - self.p.hp;
            }
            self.last_hp = self.p.hp;
        }
        lair.listen(self);
        for k in 0..self.n {
            if self.wakes(k) {
                lair.tick(self, k);
            }
        }
        // R39: the titan, the world's newest NPC, after the lair's
        self.titan_tick();
        // the players' ticks in their order (UpdateSequence: renderablePlayers)
        for i in 0..self.np {
            self.focus(i);
            self.player_tick();
        }
        for k in 0..self.n {
            self.enter_chunk(k, false);
        }
        self.tick += 1;
        let t = self.tick;
        for i in 0..self.np {
            self.focus(i);
            let mut n = 0;
            for j in 0..self.ninc {
                if self.inc[j].lands >= t {
                    self.inc[n] = self.inc[j];
                    n += 1;
                }
            }
            self.ninc = n;
        }
    }


    fn player_tick(&mut self) {
        let tick = self.tick;
        // WalkingQueue.updateRegion: 4 map chunks from where its scene graph was built, the player's scene is built again
        // where it stands (its update, the tick's end) and a walk waits that tick; a teleport there builds it too
        let (ox, oy) = self.g().align;
        let far = |a: (i32, i32), b: (i32, i32)| ((a.0 + ox).div_euclid(8) - (b.0 + ox).div_euclid(8)).abs() >= 4 || ((a.1 + oy).div_euclid(8) - (b.1 + oy).div_euclid(8)).abs() >= 4;
        if let Some(to) = self.p.teleport.take() {
            self.p.w.teleport(to);
            if far(to, self.p.scene) {
                self.p.scene = to;
            }
        } else if far(self.p.w.at(), self.p.scene) {
            self.p.scene = self.p.w.at();
            self.p.w.moving = false;
        } else if (self.p.frozen == 0 || self.p.thaw) && self.p.move_lock <= tick {
            self.p.w.walk();
            if self.p.run && self.p.w.moving {
                // WalkingQueue.update running: a second step
                self.p.w.walk();
                self.p.w.moving = true;
            }
        } else {
            self.p.w.moving = false;
        }
        self.p.thaw = false;
        let p = &mut self.p;
        let old = p.restore;
        p.restore += 1;
        if old >= 100 {
            for s in [ATT, DEF, STR, RNG, MAG] {
                p.dynamic[s] += (p.fixed[s] - p.dynamic[s]).signum();
            }
            if p.hp < p.fixed[HP] { // SkillRestore heals a fallen player too (the engine shows 1 hitpoint at its death)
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
        if p.frozen == 2 && p.frozen_at <= tick {
            p.frozen = 0;
            p.immune = 1;
            p.immune_at = 7;
        } else if p.immune == 2 && p.immune_at <= tick {
            p.immune = 0;
        }
        let mut poisoned = 0;
        if p.poison == 2 && p.poison_at <= tick {
            poisoned = (p.severity + 4) / 5;
            p.severity -= 1;
            if p.severity > 0 { p.poison_at = tick + 30 } else { p.poison = 0 }
        }
        if p.frozen == 1 {
            p.frozen = 2;
            p.frozen_at += tick;
        }
        if p.immune == 1 {
            p.immune = 2;
            p.immune_at += tick;
        }
        if p.poison == 1 {
            p.poison = 2;
            p.poison_at = tick + 30;
        }
        if poisoned > 0 {
            self.damage_player(0, poisoned.min(self.p.hp));
        }
        // R10: an overload's run (Overload.Active, a 600 ms tick): a hit of 10 every 2 ticks until 5 have landed (never
        // below 1 hitpoint), the boost every 25, and after 500 the boosted levels back and its hitpoints given back
        let p = &mut self.p;
        if p.ov == 2 && p.ov_next <= tick {
            p.ov_elapsed += 1;
            let mut hit = 0;
            if p.ov_hits < 5 && p.ov_elapsed % 2 == 0 {
                p.ov_hits += 1;
                hit = 10.min(p.hp - 1);
                if hit > 0 {
                    p.ov_dealt += hit;
                }
            }
            if hit > 0 {
                self.damage_player(0, hit);
            }
            let p = &mut self.p;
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
        let p = &mut self.p;
        if p.ov == 1 {
            p.ov = 2;
            p.ov_next = tick + 1;
        }
        let p = &mut self.p;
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

    /// applyPoison on the player at `severity` (none while immune; a stronger one already on stays).
    pub fn poison_player(&mut self, severity: i32) {
        let p = &mut self.p;
        if p.antipoison > self.tick || (p.poison != 0 && p.severity > severity) {
            return;
        }
        if p.poison == 0 {
            p.poison = 1;
        }
        p.severity = severity;
    }

    /// The Frozen timer on the player for `ticks` (none while frozen or immune), FrozenImmunity 7 ticks after it. On a
    /// frozen player, Frozen.beforeRegister drops the new timer, which TimerManager.getTimer finds after the old one and
    /// so reads as none until the player's timers run: it walks that tick.
    pub fn freeze_player(&mut self, ticks: i32) {
        let p = &mut self.p;
        if p.frozen != 0 {
            p.thaw = true;
        } else if p.immune == 0 {
            p.frozen = 1;
            p.frozen_at = ticks;
        }
    }

    // ---- the space ----

    /// Boss.destination: where move `m` walks to (none: no move, the boss gone, or already there).
    pub fn destination(&self, mv: i32) -> Option<(i32, i32)> {
        let g = self.general();
        let me = self.p.w.at();
        if let Some(st) = self.lair.stage() {
            return st.destination(self, mv).filter(|&t| t != me);
        }
        let boss = if self.alive(0) { Some(self.mobs[self.slots[0].unwrap()].w.at()) } else { None };
        let inside = |x: i32, y: i32| (x.clamp(0, g.chamber.0), y.clamp(0, g.chamber.1));
        let to = match mv {
            1 => [(0, 0), (g.chamber.0, 0), (0, g.chamber.1), (g.chamber.0, g.chamber.1)].into_iter().fold(None, |best: Option<(i32, i32)>, c| match best {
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
            4 => Some(g.start),
            _ => None,
        };
        to.filter(|&t| t != me)
    }

    /// Whether the player's melee reaches mob `k` now: next to its footprint, not diagonally, not under it.
    pub fn reach(&self, k: usize) -> bool {
        let m = &self.mobs[k];
        let (s, (x, y), (nx, ny)) = (m.size, self.p.w.at(), m.w.at());
        let in_x = x >= nx && x < nx + s;
        let in_y = y >= ny && y < ny + s;
        (in_x && (y == ny - 1 || y == ny + s)) || (in_y && (x == nx - 1 || x == nx + s))
    }

    /// Boss.rangedSet: whether the set the attack head wields is ranged (the kit's, or a switch run's second set).
    fn ranged_set(&self) -> bool {
        let kit = self.kit();
        kit.ranged || (self.second && kit.second[0].0 > 0 && it(kit.second[0].0).ammo_slot >= 0)
    }

    /// Boss.inRange: melee next to it, ranged 1-7 tiles off its footprint.
    pub fn in_range(&self, k: usize) -> bool {
        let magic = self.kit().spell > 0 && !self.second;
        if !self.ranged_set() && !magic {
            return self.reach(k);
        }
        let m = &self.mobs[k];
        let (p, n, s) = (self.p.w.at(), m.w.at(), m.size);
        // An empty side opens the target selector. It does not guarantee a clear shot over the rift.
        if self.general().key == "six" && !clipped(self.g(), p, 1, n, s, false) {
            return false;
        }
        let dx = 0.max((n.0 - p.0).max(p.0 - (n.0 + s - 1)));
        let dy = 0.max((n.1 - p.1).max(p.1 - (n.1 + s - 1)));
        (1..=if magic { 10 } else { 7 }).contains(&dx.max(dy))
    }

    /// Boss.useful: whether a dose of each kind would do something now.
    fn useful(&self) -> [bool; 8] {
        let p = &self.p;
        let kit = self.kit();
        let most = |s: usize| p.fixed[s] + (p.fixed[s] as f64 * 0.15).floor() as i32 + 5;
        let restore = [ATT, STR, DEF].iter().any(|&s| p.dynamic[s] < p.fixed[s]) || (kit.ranged && p.dynamic[RNG] < p.fixed[RNG]) || p.prayer_points < p.fixed[PRAY] as f64;
        [p.dynamic[ATT] + 1 < most(ATT), p.dynamic[STR] + 1 < most(STR), p.dynamic[DEF] + 1 < most(DEF), p.prayer_points < p.fixed[PRAY] as f64, p.hp < p.fixed[HP], restore,
            p.dynamic[RNG] + 1 < p.fixed[RNG] + (p.fixed[RNG] as f64 * 0.10).floor() as i32 + 4, p.poisoned()]
    }

    /// Boss.masks into `m` (MASKS bytes, the heads in order).
    pub fn masks(&self, m: &mut [i8]) {
        let tick = self.tick;
        let p = &self.p;
        let kit = self.kit();
        let g = self.general();
        let live = !p.dead;
        let i = |v: bool| v as i8;
        let n = self.seen();
        let targets: [bool; TEAM_SLOTS] = std::array::from_fn(|s| s < n && live && self.alive(s) && (kit.ranged || g.meleeable) && self.lair.reachable(self, s));
        let any = targets.iter().any(|&t| t);
        let pts = p.prayer_points > 0.0;
        m[0] = 1;
        m[1] = i(any && kit.main.iter().filter(|&&id| id > 0).all(|&id| p.has(id)));
        m[2] = i(any && p.spec_ok(kit));
        m[3] = 1;
        for s in 0..n {
            m[4 + s] = i(targets[s]);
        }
        let c = 4 + n;
        m[c] = 1;
        for k in 0..3 {
            m[c + 1 + k] = i(live && pts && !p.praying(OVERHEADS[k]));
        }
        m[c + 4] = i(OVERHEADS.iter().any(|&o| p.praying(o)));
        let c = c + 5;
        m[c] = 1;
        m[c + 1] = i(live && pts && !p.praying(kit.boost));
        m[c + 2] = i(p.praying(kit.boost));
        let c = c + 3;
        m[c] = 1;
        let good = self.useful();
        for k in 0..8 {
            m[c + 1 + k] = i(live && kit.potions[k] > 0 && p.can_drink(tick) && good[k] && self.kind_doses(k) > 0);
        }
        let c = c + 9;
        let hurt = p.hp < p.fixed[HP];
        let (fish, combos) = (p.fish(), p.count(COMBO));
        m[c] = 1;
        m[c + 1] = i(live && hurt && fish > 0 && p.can_eat(tick));
        m[c + 2] = i(live && hurt && combos > 0 && p.can_combo(tick));
        m[c + 3] = i(live && hurt && fish > 0 && combos > 0 && p.can_eat(tick));
        let c = c + 4;
        m[c] = 1;
        // a team fight holds a player in place (the King's goo, a pin, a stun): no step then
        let free = self.lair.stage().map_or(true, |st| st.held_ticks(self, self.me) == 0);
        for mv in 1..5 {
            m[c + mv as usize] = i(live && free && self.destination(mv).is_some());
        }
    }

    /// Duel.click: the first of `ids` carried, as an item packet.
    fn click(&mut self, ids: &[i32], op: u8) -> bool {
        for &id in ids.iter().filter(|&&id| id > 0) {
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
        let g = self.general();
        let attack = if (1..=2).contains(&a[0]) { a[0] } else { 0 };
        let target = if attack > 0 && (1..=self.seen() as i32).contains(&a[1]) && self.alive(a[1] as usize - 1) && (kit.ranged || g.meleeable) { self.in_slot(a[1] as usize - 1) } else { None };
        let mut wielded = false;
        // R30 (c): the set head picks the set the attack head's main option wields; without an attack, its items now (an
        // attack under way starts again at the step's end, as a wield clears it)
        let set = if kit.switch { a.get(8).copied().unwrap_or(0) } else { 0 };
        let second = [kit.second[0].0, kit.second[1].0];
        if (1..=2).contains(&set) && (set == 2) != self.second {
            self.second = set == 2;
            if target.is_none() {
                let ids: &[i32] = if self.second { &second } else { &kit.main };
                for &id in ids.iter().filter(|&&id| id > 0) {
                    if !self.p.wears(id) && self.click(&[id], 0) {
                        wielded = true;
                    }
                }
            }
        }
        let switching = wielded;
        if target.is_some() {
            let ids: &[i32] = if attack == 2 { &kit.special } else if self.second { &second } else { &kit.main };
            for &id in ids.iter().filter(|&&id| id > 0) {
                if !self.p.wears(id) && self.click(&[id], 0) {
                    wielded = true;
                }
            }
        }
        let food = a[5];
        if food == 1 || food == 3 {
            let kit_food = match self.p.own {
                Some(o) => self.click(&o.eats, 1),
                None => self.click(&[FOOD, MANTA], 1),
            };
            // Boss.eats: the floor's food after the kit's own
            if !kit_food {
                self.click(&crate::floor::EAT_IDS, 1);
            }
        }
        if (1..=8).contains(&a[4]) && kit.potions[a[4] as usize - 1] > 0 {
            let k = a[4] as usize - 1;
            match self.p.own {
                // Boss.act: the kind's variants, the strongest first, each from its last dose
                Some(o) => {
                    let ids: Vec<i32> = o.drinks[k].iter().flat_map(|g| g.iter().rev().copied()).collect();
                    self.click(&ids, 1)
                }
                None => {
                    // Boss.drinks: a combat potion on the super attack's head
                    let c = crate::floor::COMBAT;
                    self.click(&[POTIONS[k][3], POTIONS[k][2], POTIONS[k][1], POTIONS[k][0]], 1) || (k == 0 && self.click(&[c[3], c[2], c[1], c[0]], 1))
                }
            };
        }
        if food == 2 || food == 3 {
            self.click(&[COMBO], 1);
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
        if let Some(to) = self.destination(a[6]).or_else(|| crate::path::tile_to(self.lair.ground(), self.p.w.at(), a.get(7))) {
            self.packets.push(Packet::Walk(to.0, to.1));
            return;
        }
        if let Some(k) = target {
            if wielded {
                self.reattack = k as i32;
            } else if !(self.p.attacking() && self.p.c.victim == k as i32 + 1) {
                self.attack(k);
            }
        } else if switching && self.p.attacking() {
            let k = self.p.c.victim as usize - 1;
            if self.mobs[k].up(self.tick) && self.mobs[k].hp > 0 {
                self.reattack = k as i32;
            }
        }
    }

    /// The set head's options past keep (R30 (c)): the main set, the second set, each open in a switch run's kit while the
    /// other is the one in use.
    pub fn sets(&self) -> [bool; 2] {
        let on = self.kit().switch && !self.p.dead;
        [on && self.second, on && !self.second]
    }

    /// The share of the kill's hitpoints still to take off.
    fn remaining(&self) -> f64 {
        let g = self.general();
        if g.kings > 1 {
            (0..g.kings as usize).map(|s| if self.downed[s] { 0 } else { self.hp[s] }).sum::<i32>() as f64 / g.whole() as f64
        } else {
            (self.hp[0] as f64 + g.hp as f64 * (g.forms - 1 - self.form) as f64) / g.whole() as f64
        }
    }

    /// Boss.settle: what the step paid.
    pub fn settle(&mut self) -> Out {
        let kit = self.kit();
        let g = self.general();
        self.steps += 1;
        self.ticks += 1;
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
                if self.mobs[k].up(self.tick) {
                    self.attack(k);
                }
            }
        }
        if let Some(k) = self.slots[0] {
            self.form = self.form.max(g.form_ids.iter().position(|&id| id == self.mobs[k].id && id > 0).unwrap_or(0) as i32);
        }
        let (mut dealt_boss, mut dealt_minions, mut kills) = (0, 0, 0);
        for s in 0..self.seen() {
            let now = if self.alive(s) { self.mobs[self.slots[s].unwrap()].hp } else { 0 };
            let fell = (self.hp[s] - now).max(0);
            if g.kings > 1 && s < g.kings as usize {
                if !self.downed[s] {
                    dealt_boss += fell;
                    if self.hp[s] > 0 && now == 0 {
                        self.downed[s] = true;
                    }
                }
            } else if s == 0 {
                dealt_boss = fell;
            } else {
                dealt_minions += fell;
                if self.hp[s] > 0 && now == 0 {
                    kills += 1;
                }
            }
            self.hp[s] = now;
        }
        let taken = self.taken;
        self.taken = 0;
        self.dealt_boss += dealt_boss;
        self.minion_kills += kills;
        self.taken_all += taken;
        let (food, doses) = (self.p.food(), self.all_doses());
        let ate = (self.food - food).max(0);
        let drank = (self.doses - doses).max(0);
        (self.food, self.doses) = (food, doses);
        self.ate_all += ate;
        self.drank_all += drank;
        let died = self.p.dead;
        let killed = !died && if g.kings > 1 { (0..g.kings as usize).all(|s| self.downed[s]) } else { self.slots[0].is_some() && self.hp[0] == 0 && self.form == g.forms - 1 };
        let share = dealt_boss as f64 / g.whole() as f64;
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
        for s in 0..8 {
            i[19 + s] = self.taken_by[s] as f32;
        }
        self.prayed[0] = 0.0;
        out
    }

    /// The swings on their way to the player, the soonest first.
    fn incoming(&self) -> ([Swing; 16], usize) {
        let t = self.tick;
        let mut v = [Swing::default(); 16];
        let mut n = 0;
        for &s in &self.inc[..self.ninc] {
            if s.lands >= t {
                v[n] = s;
                n += 1;
            }
        }
        v[..n].sort_by_key(|s| s.lands); // stable: ties in the order they went out
        (v, n)
    }

    /// Boss.observe and privileged into `row` (ROW floats): each column worked out as a double and written as a float.
    pub fn observe(&self, row: &mut [f32]) {
        let t = self.tick;
        let p = &self.p;
        let kit = self.kit();
        let g = self.general();
        let at = p.w.at();
        let mut c = 0;
        let mut put = |row: &mut [f32], v: f64| {
            row[c] = v as f32;
            c += 1;
        };
        let wait = |x: i32, n: i32| (x - t).max(0) as f64 / n as f64;
        let kind = |row: &mut [f32], put: &mut dyn FnMut(&mut [f32], f64), s: Option<&Swing>| match s {
            Some(s) => {
                put(row, b(s.special));
                put(row, b(s.area));
                put(row, b(s.through));
                put(row, s.max as f64 / 99.0);
            }
            None => {
                for _ in 0..4 {
                    put(row, 0.0);
                }
            }
        };
        // general
        for k in 0..8 {
            put(row, b(g.onehot == Some(k)));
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
        let n = self.seen();
        let target = if attacking { (0..n).find(|&s| self.slots[s] == Some(p.c.victim as usize - 1)).map_or(0, |s| s + 1) } else { 0 };
        for k in 0..1 + n {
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
        let food = match self.p.own {
            Some(o) => o.eats.iter().map(|&id| p.count(id)).sum(),
            None => p.count(FOOD),
        };
        put(row, per(food, kit.foods));
        put(row, per(p.count(COMBO), kit.combos));
        for k in 0..8 {
            put(row, if kit.potions[k] > 0 { self.kind_doses(k) as f64 / (4.0 * kit.potions[k] as f64) } else { 0.0 });
        }
        put(row, p.free_slots() as f64 / 28.0);
        let (inc, ninc) = self.incoming();
        let inc = &inc[..ninc];
        match inc.first() {
            Some(s) => {
                put(row, (s.lands - t + 1) as f64 / 8.0);
                for st in 0..3 {
                    put(row, b(st == s.style));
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
        kind(row, &mut put, inc.first());
        // npcs
        for s in 0..n {
            let Some(k) = self.in_slot(s) else {
                for _ in 0..NPC_COLS {
                    put(row, 0.0);
                }
                continue;
            };
            let m = &self.mobs[k];
            let up = m.up(t);
            put(row, b(up));
            put(row, if up { m.hp as f64 / m.max.max(1) as f64 } else { 0.0 });
            put(row, (if up { m.hp } else { 0 }) as f64 / 255.0);
            put(row, (m.w.x - at.0) as f64 / 16.0);
            put(row, (m.w.y - at.1) as f64 / 16.0);
            put(row, cheb(m.w.at(), at) as f64 / 16.0);
            put(row, b(up && self.reach(k)));
            put(row, b(up && m.c.running && m.c.victim == 0 && m.vp as usize == self.me));
            put(row, if up { wait(m.c.next_attack, 8) } else { 0.0 });
            let sw = m.swing;
            put(row, b(sw.map_or(false, |s| s.tick >= self.since)));
            for st in 0..3 {
                put(row, b(sw.map_or(false, |x| x.style == st)));
            }
            put(row, sw.map_or(1.0, |s| (t - s.tick).min(16) as f64 / 16.0));
            put(row, if up { 0.0 } else { wait(m.respawn, 50).min(1.0) });
            put(row, 1.0 - m.lv[DEF] as f64 / m.fixed[DEF].max(1) as f64);
            put(row, b(up && self.in_range(k)));
            kind(row, &mut put, sw.as_ref());
            for st in 0..3 {
                put(row, b(up && m.protects[st]));
            }
            put(row, b(s == 0 && self.form > 0));
            put(row, b(if g.kings > 1 { s < g.kings as usize && !self.downed[s] } else { s == 0 }));
        }
        for v in self.ev {
            put(row, v);
        }
        // privileged
        let hp = |s: usize| if self.alive(s) { self.mobs[self.slots[s].unwrap()].hp } else { 0 };
        put(row, hp(0) as f64 / 255.0);
        for s in 1..SLOTS {
            put(row, hp(s) as f64 / 150.0);
        }
        put(row, self.in_slot(0).map_or(0, |k| self.mobs[k].lv[DEF]) as f64 / 250.0);
        put(row, inc.iter().map(|s| s.damage).sum::<i32>() as f64 / 100.0);
        put(row, self.ticks as f64 / BUDGET as f64);
        put(row, self.minion_kills as f64 / 3.0);
        let needed = if g.kings > 1 { (0..g.kings as usize).filter(|&s| !self.downed[s]).count() as i32 } else { g.forms - self.form };
        put(row, needed as f64 / 3.0);
    }

    /// The episode's first row and masks: the lair's reset and the fixture, then a tick (env_step's null act: a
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

    /// One step: the act (seven heads), a tick, what it paid.
    pub fn step(&mut self, a: &[i32], row: &mut [f32], mask: &mut [i8]) -> Out {
        self.act(a);
        self.world_tick();
        let out = self.settle();
        self.observe(row);
        self.masks(mask);
        self.since = self.tick;
        out
    }

    /// The weapon's style as the engine's test set it (the data file's F lines), its bonuses again.
    pub fn restyle(&mut self, style: i32, bonus_type: i32) {
        self.p.worn_changed(true);
        (self.p.style, self.p.bonus_type) = (style, bonus_type);
    }
}

/// N fights stepped together: rows and masks into the caller's arrays, a fight a row.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    /// `lairs`: each fight's lair, in turn (one for all, or one a fight).
    pub fn new(n: usize, seed: i64, lairs: &[&'static dyn Lair], cfg: Cfg, threads: usize) -> Kernel {
        Kernel { fights: (0..n).map(|k| Fight::new(lairs[k % lairs.len()], seed, k as i64, cfg)).collect(), threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)) }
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

    /// `acts`: seven heads a fight; a negative first head starts that fight's episode over.
    pub fn step_to<T: Fn(usize, &Out) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: T) {
        self.each(rows, masks, |f, row, mask, k| {
            let a = &acts[k * 7..k * 7 + 7];
            if a[0] < 0 { f.restart(row, mask) } else { f.step(a, row, mask) }
        }, sink);
    }
}

/// The seat's room (rl/kernel/src/seat.rs) over a lair's fight, in the `boss_pvm` space. A trip's boss dies as the
/// engine's death sequence has it and stands again after his respawn delay (Cfg's deaths and boss_respawn, from
/// seat_data.txt): a lair joins the seat's draw (seat::PORTED) once its port passes tier 3 and its trips have an engine golden.
impl crate::seat::Room for Fight {
    fn casts(&self) -> [u32; 10] {
        self.casts
    }
    fn tape(&mut self, on: bool) {
        self.tape = on.then(crate::tape::Tape::new);
    }
    fn tape_frame(&mut self, fams: &[crate::tape::Familiar]) {
        crate::tape::pvm::frame(self, fams);
    }
    fn tape_json(&self) -> String {
        self.tape.as_ref().map_or_else(|| "[]".to_string(), |t| t.json())
    }
    fn boss(&self) -> usize {
        crate::seat::BOSSES.iter().position(|&k| k == self.general().key).unwrap_or(0)
    }
    fn layout(&self) -> crate::seat::Layout {
        if self.lair.stage().is_some() { crate::seat::Layout::Team } else { crate::seat::Layout::Pvm }
    }
    fn fight(&self) -> Option<&Fight> {
        Some(self)
    }
    fn fight_mut(&mut self) -> Option<&mut Fight> {
        Some(self)
    }
    fn width(&self) -> usize {
        ROW
    }
    fn mask_width(&self) -> usize {
        MASKS
    }
    fn whole(&self) -> i32 {
        self.lair.stage().map_or(self.general().whole(), |s| s.whole(self))
    }
    fn forms(&self) -> i32 {
        self.general().forms
    }
    fn kings(&self) -> usize {
        self.general().kings as usize
    }
    fn targets(&self) -> usize {
        self.seen()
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
    /// An episode's start: the fixture's teleport to the door lands at the player's own next tick (Fight::begin). A
    /// restock's (refit) as boss.rs and gwd.rs have it: the lair's reset draws nothing from the episode's generator, the
    /// prayer drain's count is the character's, and the player stands where it fell until the next tick ends, then at
    /// the door.
    fn begin(&mut self, refit: bool) {
        let (r, drain, moving) = (self.r.clone(), self.p.prayer_ticks, self.p.w.moving);
        Fight::begin(self);
        self.door = None;
        if refit {
            self.p.prayer_ticks = drain;
            self.r = r;
            self.door = Some(self.p.teleport.take().unwrap_or(self.general().start));
            // the walking queue's last update stands till the next (a player that fell mid-step still shows it moving)
            self.p.w.moving = moving;
        }
    }
    fn party(&mut self, n: usize) {
        Fight::party(self, n);
    }
    fn focus(&mut self, i: usize) {
        Fight::focus(self, i);
    }
    fn rejoin(&mut self) {
        Fight::fixture(self);
        self.door = None;
    }
    fn go_on(&mut self) {
        self.p.stop_combat();
        self.p.clear_pulse();
        self.counts();
        self.door = None;
    }
    fn stand(&mut self, inside: bool) {
        // out: another region (Boss.OUTSIDE), off this room's ground; in: a teleport to the door, whose scene is built at the
        // first tick (Boss.settle's updateTeleport: at once)
        if !inside {
            if self.p.w.at() != OUTSIDE {
                // the fixture's teleport out lands at the player's own tick, after the lair's NPCs have ticked (as its
                // teleport to the door: Fight::fixture): they see the player where it fell, and one after it swings at it
                self.p.teleport = Some(OUTSIDE);
                return;
            }
            // once it has landed (Boss.begin) no monster stays after it, and it fights nothing till it comes in again (an
            // interaction lock: a hit still on its way does not draw it back in)
            for k in (0..self.n).filter(|&k| self.mobs[k].c.victim == 0 && self.mobs[k].vp as usize == self.me).collect::<Vec<_>>() {
                self.mobs[k].c.running = false;
                self.mobs[k].c.victim = -1;
            }
            self.p.lock_until = i32::MAX;
            return;
        }
        let at = self.general().start;
        self.p.w = Walker::new(at.0, at.1);
        (self.p.teleport, self.p.scene, self.p.lock_until) = (None, OUTSIDE, 0);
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
            let mut put = |p: &mut Player, id: i32, n: i32| {
                if it(id).stackable {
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
            put(p, kit.special[0], 1);
            for &(id, n) in kit.packed.iter().filter(|s| s.0 > 0) {
                put(p, id, n);
            }
            for k in 0..8 {
                if kit.potions[k] > 0 {
                    put(p, POTIONS[k][0], share(kit.potions[k]));
                }
            }
            put(p, FOOD, share(kit.foods));
            put(p, COMBO, share(kit.combos));
        }
        self.last_hp = self.p.hp;
    }
    fn world_tick(&mut self) {
        Fight::world_tick(self);
    }
    fn land(&mut self) {
        if let Some(to) = self.door.take() {
            self.p.w = Walker::new(to.0, to.1);
            // a teleport's scene: built again there when 4 map chunks from the last (player_tick), so the next tick walks
            let ((ox, oy), sc) = (self.g().align, self.p.scene);
            if ((to.0 + ox).div_euclid(8) - (sc.0 + ox).div_euclid(8)).abs() >= 4 || ((to.1 + oy).div_euclid(8) - (sc.1 + oy).div_euclid(8)).abs() >= 4 {
                self.p.scene = to;
            }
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
            if self.mobs[k].up(self.tick) {
                self.attack(k);
            }
        }
    }
    fn mark(&mut self) {
        self.since = self.tick;
        self.p.cleared = false;
    }
    fn clear_fight(&mut self) {
        self.p.cleared = true;
    }
    fn tick(&self) -> i32 {
        self.tick
    }
    fn hp(&self, s: usize) -> Option<i32> {
        self.in_slot(s).map(|k| if self.mobs[k].up(self.tick) { self.mobs[k].hp } else { 0 })
    }
    fn form(&self) -> i32 {
        let g = self.general();
        self.slots[0].and_then(|k| g.form_ids.iter().position(|&id| id == self.mobs[k].id && id > 0)).unwrap_or(0) as i32
    }
    fn dead(&self) -> bool {
        self.p.dead
    }
    fn hitpoints(&self) -> i32 {
        self.p.hp
    }
    fn supplies(&self) -> (i32, i32) {
        (self.p.food(), self.all_doses())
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
        let p = &self.p;
        let foe = if p.attacking() && p.c.victim > 0 && p.c.victim != WHO { Some(p.c.victim as usize - 1) } else {
            (0..self.seen()).filter(|&s| self.alive(s)).filter_map(|s| self.in_slot(s)).min_by_key(|&k| cheb(self.mobs[k].w.at(), p.w.at()))
        };
        let foe = foe.map(|k| { let m = &self.mobs[k]; [m.defence(0), m.defence(1), m.defence(2), m.magic_defence(), m.defence(4)] });
        (self.arms_of(p, |a| a.styles(foe)), p.fixed)
    }
    fn mate(&self, i: usize) -> Option<([bool; 3], [i32; 7])> {
        let p = self.player(i);
        Some((self.arms_of(p, |a| a.sets().map(|s| s.is_some())), p.fixed))
    }
    fn equip(&mut self, own: &'static crate::kits::Own) {
        self.p.own = Some(own);
    }
    fn draw_kit(&mut self, att: i32, def: i32, tank: bool) {
        self.drawn = Some(crate::kits::proper_pvm(self.cfg.kit.unwrap_or(self.lair.kit()), att, def, tank));
    }
    fn summoning(&self) -> i32 {
        self.p.summoning
    }
    fn familiar(&mut self, hp: i32, at: (i32, i32)) {
        let d = &mut self.fams[self.me];
        (d.hp, d.at) = (hp, at);
    }
    fn devoured(&mut self) -> bool {
        std::mem::take(&mut self.fams[self.me].eaten)
    }
    fn npc(&self, s: usize) -> Option<(i32, (i32, i32))> {
        self.in_slot(s).map(|k| (self.mobs[k].id, self.mobs[k].w.at()))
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
        self.np == 1 && self.lair.titan_ok()
    }
    fn titan(&self) -> Option<(i32, (i32, i32), bool)> {
        let t = self.titan?;
        Some((t.hp, t.w.at(), t.up() && (0..self.n).any(|k| self.mobs[k].c.running && self.mobs[k].c.victim == WHO && self.mobs[k].up(self.tick))))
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
        self.taken_by
    }
    fn show(&mut self, dealt_boss: i32, taken_all: i32, minion_kills: i32, ev: [f64; 7], form: i32, downed: [bool; 5]) {
        (self.dealt_boss, self.taken_all, self.minion_kills, self.ev, self.form) = (dealt_boss, taken_all, minion_kills, ev, form);
        self.downed[..5].copy_from_slice(&downed);
    }
    fn observe(&self, row: &mut [f32]) {
        Fight::observe(self, row);
    }
    fn masks(&self, m: &mut [i8]) {
        Fight::masks(self, m);
    }
    fn incoming(&self) -> crate::seat::Kind {
        let (v, n) = Fight::incoming(self);
        if n == 0 { [0.0; 4] } else { let s = v[0]; [b(s.special), b(s.area), b(s.through), s.max as f64 / 99.0] }
    }
    fn swing(&self, s: usize) -> crate::seat::Kind {
        match self.in_slot(s).and_then(|k| self.mobs[k].swing) {
            Some(s) => [b(s.special), b(s.area), b(s.through), s.max as f64 / 99.0],
            None => [0.0; 4],
        }
    }
    fn ranged(&self) -> [f64; 2] {
        [self.p.dynamic[RNG] as f64 / 99.0, (self.p.dynamic[RNG] - self.p.fixed[RNG]) as f64 / 20.0]
    }
    fn trace(&self) -> (i32, f64, i32, i32, i32, String) {
        let npcs: Vec<String> = (0..SLOTS).filter_map(|s| match self.slots[s] {
            Some(k) => { let m = &self.mobs[k]; Some(format!("{}:{}:{}:{}:{}", m.id, m.hp.max(0), m.w.x, m.w.y, (m.died < 0 && m.respawn <= self.tick) as i32)) }
            None => (s < self.lair.entries()).then(|| "-".to_string()),
        }).collect();
        (self.p.hp, self.p.prayer_points, self.p.spec_energy, self.p.w.x, self.p.w.y, npcs.join(";"))
    }
    fn debug(&self) -> String {
        let p = &self.p;
        format!("{} p:{}:{}:{}:{}:w{}:a{}:s{}:spec{}", self.tick, p.w.moving, p.attacking(), p.c.victim, p.c.next_attack, p.equip[3].id, p.equip[13].n, p.equip[5].id, p.spec_on) + &format!(" r{} m{} hp{} ac{}{}", self.r.s, self.m.s, p.hp, p.autocast, p.forgot)
            + &format!(" fz{}:{} path{}", p.frozen, p.frozen_at, p.w.has_path())
            + &(0..self.n).map(|k| { let m = &self.mobs[k]; format!(" {}:{}:{}:{}:{}:path{}:to{:?}", m.id, m.w.moving, m.c.running, if m.c.victim == 0 { format!("kp{}", m.vp) } else { m.c.victim.to_string() }, m.c.next_attack, m.w.has_path(), m.c.prev) }).collect::<String>()
            + &format!(" ct{} ag{} dead{}", p.combat_time, p.aggressor, p.dead)
    }
    fn sets(&self) -> [bool; 2] {
        Fight::sets(self)
    }
    fn site(&self) -> (&'static Ground, (i32, i32), Option<((i32, i32), i32)>, i32) {
        // the boss; at the Kings the king the player attacks, else the nearest (the first among equals), as the cave's view
        let boss = if self.general().kings > 1 {
            let kings = (0..self.general().kings as usize).filter(|&s| self.alive(s)).filter_map(|s| self.in_slot(s)).map(|k| (k as i32 + 1, self.mobs[k].w.at(), self.mobs[k].size));
            crate::jad::foe(kings, self.p.c.victim, self.p.w.at())
        } else if self.alive(0) { self.in_slot(0).map(|k| (self.mobs[k].w.at(), self.mobs[k].size)) } else { None };
        (self.lair.ground(), self.p.w.at(), boss, if self.ranged_set() { 7 } else { 0 })
    }
}
