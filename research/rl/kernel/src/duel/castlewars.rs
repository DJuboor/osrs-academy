//! Castle Wars (platform.rl.Castle over content.minigame.castlewars) as a game of two teams on one fight: the duel's tick
//! (engine.rs, space.rs) for each side against whichever enemy it attacks, as the Fight Pit's N sides (crate::pit), on the
//! arena's ground, and this module is what the game adds: the teams (seats alternating, seat 0 Saradomin's), the start in
//! the respawn rooms (CastleWarsGame.startGame), the safe death and the respawn (DeathTask, the arena's safeRespawn), the
//! standards (take, carry, capture, drop, pick up, return: by its team inside its castle, by a carrier walking in, after
//! two minutes on the ground), the large doors (opened and shut, their 500-tick restore) and the side doors (unlocked,
//! locked, picked), the stairs (ClimbActionHandler: a lock and the landing a tick on), the respawn rooms' energy barriers
//! (forceMove), the bandage tables, the clock, the score and the game's end (tickets, the walk out to the lobby).
//!
//! The arena's four floors are one ground (castlewars_data.txt): floor z's tile (x, y) is the kernel's (x, y + 128 z),
//! so a floor's tiles are never near another's and a path never leaves its floor; the tunnels under the field (y 9472 to
//! 9535 on plane 0) are a band after floor 3's at y - 5920. The doors' state and each tunnel mouth's rocks pick one of the
//! grounds (the base with each open door's change and each mouth's). The castles' tools are in: breaking and mending a
//! large door, the catapults, the explosive potions, the climbing ropes, the barricades, the ladders and trapdoors, the
//! tunnels' rocks (mined, blown up, brought down by a cave wall's collapse), and the tools players bring: a tinderbox on
//! a catapult or a barricade, a bucket on their fires or at the tap, a teammate's bandage, the standard and an explosive
//! potion dropped, the field's stepping stones.

use super::engine::it;
use super::*;
use crate::build::{MATE, SHOWN};
use crate::path::{euclid, Ground};
use std::sync::OnceLock;

/// The most seats a game takes: CastleWarsGame has no cap (it balances on people), so 25 a team (Castle.MAX).
pub const MAX: usize = 50;
/// The entry's slots: every other player a game holds (Castle.SLOTS), those the seat sees filling them.
pub const SLOTS: usize = MAX - 1;
/// The attackers column's scale (Castle.ATTACKERS).
const ATTACKERS: f64 = 7.0;
pub const LEG: i32 = 16;
/// The game's twenty minutes and a little (Castle.BUDGET): the game's end comes first.
pub const BUDGET: i32 = 2100;
/// CastleWars.gameTimeMinutes in ticks: the game clock's scale in the entry.
pub const GAME_TICKS: i32 = 2000;
/// A minute of ticks (core.tools.ticksPerMinute at the game's 600 ms): the overlay's clock counts them.
const MINUTE: i32 = 100;
/// Castle.HEADS: attack, melee, mage, potion, food, karambwan, prayer, walk, target, act.
pub const HEADS: [usize; 10] = [4, 6, 3, 7, 2, 2, 5, 19, 1 + SLOTS, 20];
pub const MASKS: usize = 69 + SLOTS;
const GLOBAL: usize = 61 + ROLE_COLS;
const SLOT: usize = 19;
pub const COLS: usize = GLOBAL + SLOT * SLOTS;
/// DuelMacro's row (self 316, opponent 61, events 7, fight 60, kit 23), the castlewars entry, player_builds, the
/// build entry's 15, the privileged 21.
pub const ROW: usize = MACRO + COLS + PLAYERS + super::TAIL;
/// The player_builds entry, a slot's: a teammate's styles and levels, whether it can freeze, whether it carries a bandage;
/// an enemy's styles as it shows them, the rest 0.
const PLAYER: usize = MATE + 2;
const PLAYERS: usize = PLAYER * SLOTS;
const MACRO: usize = 467;
const OPPONENT: (usize, usize) = (316, 377);
const FIGHT: (usize, usize) = (384, 444);
/// events' opponent columns (ate, drank, switched): after its damage dealt and taken
const EVENTS: usize = 377 + 2;
/// The duel's own width: the hitpoints a row's hits took (its last float) are read for every task.
pub const INFO: usize = super::INFO;
const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];

/// The ground's box (KernelCastleWarsGoldenTest's X0..X1, Y0..Y1 on each floor) and a floor's rise in the kernel's y.
pub const X0: i32 = 2352;
pub const X1: i32 = 2464;
pub const Y0: i32 = 3040;
pub const FLOOR: i32 = 128;
/// The tunnels' band: its kernel y (after floor 3's box), the ground's rows with its 64, the engine's y less the kernel's.
pub const TUNNELS: i32 = Y0 + 4 * FLOOR;
const HEIGHT: i32 = 4 * FLOOR + 64;
const SHIFT: i32 = 5920;
/// The tunnels' tiles read in the entry as under the field (Castle.flatY: their y - 6400).
const UNDER: i32 = 6400;
/// The field's middle (Castle.MIDDLE) and the entry's scale.
const MIDDLE: (i32, i32) = (2400, 3104);
const SPAN: f64 = 32.0;
/// The lobby where a game's players are kitted, five a row (Castle.LOBBY), and CastleWars.lobbyBankArea.
const LOBBY: (i32, i32) = (2440, 3086);
const LOBBY_AREA: (i32, i32, i32, i32) = (2440, 3086, 2444, 3092);
const DEATH_TICKS: i32 = 4;
/// CastleWarsGame.droppedFlagTicks: two minutes.
const DROPPED_TICKS: i32 = 200;
/// DoorActionHandler.handleDoor's restore of an opened large door.
const DOOR_TICKS: i32 = 500;
/// forceMove(.., 0, 30) through an energy barrier: the lock (delayEntity) and the landing's tick after the click.
const PASS_LOCK: i32 = 3;
const PASS_LAND: i32 = 2;

pub const SARA: usize = 0;
pub const ZAM: usize = 1;
/// The items (castlewars_data.txt's): each team's hooded cloak, hood and standard; the bandages; the ticket.
const CLOAK: [i32; 2] = [4041, 4042];
const HOOD: [i32; 2] = [4513, 4515];
const BANNER: [i32; 2] = [4037, 4039];
const BANDAGES: i32 = 4049;
const TOOLKIT: i32 = 4051;
const ROCK: i32 = 4043;
const POTION: i32 = 4045;
const ROPE: i32 = 4047;
const BARRICADE: i32 = 4053;
const PICKAXE: i32 = 1265;
/// The tools a player brings (the castles' floors respawn them too): a tinderbox, a bucket of water, an empty bucket.
const TINDERBOX: i32 = 590;
const WATER: i32 = 1929;
const BUCKET: i32 = 1925;
/// CastleWars.catapultBurnTicks and barricadeBurnTicks: a fire's time before it breaks the catapult or takes the barricade.
const CATAPULT_BURN: i32 = 30;
const BARRICADE_BURN: i32 = 15;
/// CastleWarsListeners.dropPotion: what a dropped explosive potion hits its dropper for at most.
const DROP_HIT: i32 = 15;
/// A tunnel mouth's rocks (CastleWars.rockSites): whole, loosened (an explosive potion's), cleared.
const WHOLE: u8 = 0;
const LOOSE: u8 = 1;
const CLEAR: u8 = 2;
/// The rocks' grounds a set of doors has: three states at each of four mouths.
const ROCK_KEYS: usize = 81;
/// CastleWars.maxBarricades: a team's barricades up at once.
const MAX_BARRICADES: usize = 10;
/// An area hit's target past the players: a barricade, BAR + its index in the game's list.
pub const BAR: usize = 256;
/// CastleWars.ropeAliveTicks: a rope's time over the battlements.
const ROPE_TICKS: i32 = 100;
/// Each side's catapult's south-west tile (CastleWarsTeam.catapult; 3 by 3) and the pad's steps (CastleWars.catapultRange).
const CATAPULT: [(i32, i32); 2] = [(2413, 3088), (2384, 3117)];
const PAD: i32 = 30;
/// Each castle's supply room: the tile a go heads for (Castle.SUPPLIES); a take reaches a table within REACH tiles.
const SUPPLIES: [(i32, i32); 2] = [(2427, 3074), (2372, 3133)];
const REACH: i32 = 4;
/// A large door's health (CastleWarsListeners.doorHealth's default).
const DOOR_HP: i32 = 100;
const TICKET: i32 = 4067;
/// CastleWars.arenaItems, which leaving takes.
const ARENA_ITEMS: [i32; 11] = [4041, 4042, 4037, 4039, 4043, 4045, 4047, 4049, 4051, 4053, 1265];

/// Each team's stand (its standard's tile, floor 3), respawn room (x0, y0, x1, y1 on floor 1), castle (any floor),
/// bandage table, large doors' leaves (the one a click opens first), the tile outside them, side door.
const STAND: [(i32, i32); 2] = [(2429, 3074), (2370, 3133)];
const ROOM: [(i32, i32, i32, i32); 2] = [(2423, 3072, 2430, 3080), (2369, 3127, 2376, 3135)];
const CASTLE: [(i32, i32, i32, i32); 2] = [(2414, 3072, 2431, 3089), (2368, 3118, 2385, 3135)];
const TABLE: [(i32, i32); 2] = [(2423, 3078), (2376, 3128)];
const DOORS: [[(i32, i32); 2]; 2] = [[(2426, 3088), (2427, 3088)], [(2373, 3119), (2372, 3119)]];
const OUTSIDE: [(i32, i32); 2] = [(2426, 3089), (2373, 3118)];
const SIDE: [(i32, i32); 2] = [(2415, 3073), (2385, 3134)];

/// A tile of the arena as the engine has it: x, y and floor.
pub type Loc = (i32, i32, i32);

/// A teleport to engine tile l: where it lands, and the scene's origin for its floor, so the scene's rule (a rebuild
/// four chunks from where the scene was built, with no step that tick: WalkingQueue.updateRegion) reads the engine's
/// x and y, its floor aside.
pub(crate) fn land(p: &mut Fighter, l: Loc) {
    p.teleport = Some(kernel(l));
    p.origin = Some((0, if l.1 > 9000 { SHIFT } else { -FLOOR * l.2 }));
}

/// After a tick's teleports: a walk click's MovementPulse outlives the landing and paths to its tile on the floor it
/// landed on (the click's x and y; the tunnels are plane 0's), its click taken before the landing or after.
pub(crate) fn landed(f: &mut Fight) {
    for p in f.p.iter_mut().filter(|p| p.teleported) {
        let z = real(p.x, p.y).2;
        let on = |l: (i32, i32)| (l.0, l.1 + FLOOR * (z - real(l.0, l.1).2));
        p.walk_to = on(p.walk_to);
        p.walk_interact = p.walk_interact.map(on);
    }
}

/// The kernel's tile of an engine tile, and back (the tunnels' band at y - 5920).
pub fn kernel(l: Loc) -> (i32, i32) {
    if l.1 > 9000 {
        return (l.0, l.1 - SHIFT);
    }
    (l.0, l.1 + FLOOR * l.2)
}
pub fn real(x: i32, y: i32) -> Loc {
    if y >= TUNNELS {
        return (x, y + SHIFT, 0);
    }
    let z = (y - Y0).div_euclid(FLOOR).clamp(0, 3);
    (x, y - FLOOR * z, z)
}
/// Castle.level: a tile's floor, the tunnels -1.
pub fn level(l: Loc) -> i32 {
    if l.1 > 9000 { -1 } else { l.2 }
}
/// Castle.flatY: a tile's y with the tunnels laid under the field.
fn flat_y(l: Loc) -> i32 {
    if l.1 > 9000 { l.1 - UNDER } else { l.1 }
}

/// A castle's stairs (Castle.STAIRS: [0] up from the ground, [1] down from 1, [2] up from 1, [3] down from 2, [4] up
/// from 2, [5] down from the top), each where a click walks to (its front) and where it lands, as the engine reads them.
#[derive(Clone, Copy, Debug, Default)]
pub struct Stair {
    pub at: Loc,
    pub front: Loc,
    pub dest: Loc,
}

pub struct Arena {
    pub stairs: [[Stair; 6]; 2],
    /// each respawn room's barriers and their rotations
    pub barriers: [[(Loc, i32); 2]; 2],
    /// the ground for each set of open doors (bit k: door k open; 0 Saradomin's large doors, 1 Zamorak's, 2 and 3 the side
    /// doors) and of the mouths' rocks
    grounds: Vec<OnceLock<Ground>>,
    base: String,
    deltas: [String; 4],
    /// each stand's tiles emptied (takeFlag's swap: the empty stand stops no projectile), absolute flags; a dropped
    /// standard's flags added about its tile (it is solid scenery), dx, dy
    stands: [Vec<(i32, i32, i32, i32)>; 2],
    /// each castle's supply tables: the item a take gives and the table's tile
    pub tables: [Vec<(i32, Loc)>; 2],
    /// the battlements a rope goes over: the side, the tile (on the ground) and the wall's rotation, in the map's order
    pub battlements: Vec<(usize, i32, i32, i32)>,
    /// a barricade's (CastleWarsBarricade's NPC): hitpoints, magic level, magic defence bonus, its death's ticks
    pub barricade: (i32, i32, i32, i32),
    drops: [Vec<(i32, i32, i32, i32)>; 2],
    /// the tiles with landscape (RegionManager.isLandscape), by column: x - X0, y' - Y0
    land: Vec<u64>,
    /// each ladder and trapdoor (not the stairs; Castle.CLIMBS' order): its tile and where its climb lands, engine tiles
    pub climbs: Vec<(Loc, Loc)>,
    /// each tunnel mouth's rocks' tile, and the ground's lines for its rocks loosened and cleared
    pub mouths: [Loc; 4],
    rocks: [[String; 2]; 4],
    /// the cave walls (Collapse), engine tiles
    pub walls: Vec<Loc>,
    /// the bronze pickaxe's tier (SkillingTool's ordinal) and the kits' Mining
    pub pickaxe: (i32, i32),
    /// each castle's taps (a bucket filled) and the field's stepping stones, engine tiles
    pub taps: Vec<Loc>,
    pub stones: Vec<Loc>,
    /// each side's catapult on fire: the tiles it blocks (absolute flags), as `stands`
    burns: [Vec<(i32, i32, i32, i32)>; 2],
    /// each stair's front candidates in ClimbActionHandler.getDestination's order: the tile and its way out's traversal flags
    fronts: [[Vec<(Loc, i32)>; 6]; 2],
    /// each stair's landing candidates in the same order (none: a special ladder's fixed landing, its dest)
    lands: [[Vec<(Loc, i32)>; 6]; 2],
    /// the floors' respawning items (GroundSpawnLoader's in the arena, by x, y, id): the item, its tile and its respawn's ticks
    pub spawns: Vec<(i32, Loc, i32)>,
}

impl Arena {
    fn landscape(&self, x: i32, y: i32) -> bool {
        if x < X0 || x >= X1 || y < Y0 || y >= Y0 + HEIGHT {
            return false;
        }
        let k = ((x - X0) * HEIGHT + (y - Y0)) as usize;
        self.land[k / 64] >> (k % 64) & 1 != 0
    }
}

pub fn arena() -> &'static Arena {
    static A: OnceLock<Arena> = OnceLock::new();
    A.get_or_init(|| {
        let text = include_str!("../../tests/golden/castlewars_data.txt");
        let mut a = Arena { stairs: [[Stair::default(); 6]; 2], barriers: [[((0, 0, 0), 0); 2]; 2], grounds: (0..16 * ROCK_KEYS).map(|_| OnceLock::new()).collect(), base: String::new(), deltas: Default::default(), stands: Default::default(), drops: Default::default(), tables: Default::default(), battlements: Vec::new(), barricade: (0, 0, 0, 6), land: vec![0; ((X1 - X0) * HEIGHT / 64 + 1) as usize],
            climbs: Vec::new(), mouths: [(0, 0, 0); 4], rocks: Default::default(), walls: Vec::new(), pickaxe: (0, 1), taps: Vec::new(), stones: Vec::new(), burns: Default::default(), fronts: Default::default(), lands: Default::default(), spawns: Vec::new() };
        let mut nb = [0usize; 2];
        for line in text.lines() {
            let t: Vec<&str> = line.split_whitespace().collect();
            let n = |k: usize| -> i32 { t[k].parse().unwrap() };
            match t.first() {
                Some(&"g") => {
                    a.base += line;
                    a.base.push('\n');
                }
                Some(&"d") => {
                    let (x, y) = kernel((n(2), n(3), 0));
                    a.deltas[n(1) as usize] += &format!("g {x} {y} {y} {} {}\n", t[4], t[5]);
                }
                Some(&"l") => {
                    for y in n(2)..=n(3) {
                        let k = ((n(1) - X0) * HEIGHT + (y - Y0)) as usize;
                        a.land[k / 64] |= 1 << (k % 64);
                    }
                }
                Some(&"s") => a.stands[n(1) as usize].push((n(2), n(3), i32::from_str_radix(t[4], 16).unwrap(), i32::from_str_radix(t[5], 16).unwrap())),
                Some(&"f") => a.drops[n(1) as usize].push((n(2), n(3), i32::from_str_radix(t[4], 16).unwrap(), i32::from_str_radix(t[5], 16).unwrap())),
                Some(&"barricade") => a.barricade = (n(1), n(2), n(3), n(4)),
                Some(&"climb") => a.climbs.push((real(n(1), n(2)), real(n(5), n(6)))),
                Some(&"rock") => a.mouths[n(1) as usize] = real(n(2), n(3)),
                // a mouth's loosened (1) and cleared (2) rocks' ground; a collapse's rocks (3) lie as the map's, so whole
                Some(&"r") => {
                    assert!(n(2) < 3, "a collapse's rocks at mouth {} change the map's ground: the kernel keeps them whole", t[1]);
                    a.rocks[n(1) as usize][n(2) as usize - 1] += &format!("g {} {} {} {} {}\n", t[3], t[4], t[4], t[5], t[6]);
                }
                Some(&"wall") => a.walls.push(real(n(1), n(2))),
                Some(&"pickaxe") => a.pickaxe = (n(2), n(3)),
                Some(&"tap") => a.taps.push(real(n(1), n(2))),
                Some(&"stone") => a.stones.push(real(n(1), n(2))),
                Some(&"spawn") => a.spawns.push((n(1), (n(2), n(3), n(4)), n(5))),
                Some(&"front") => a.fronts[n(1) as usize][n(2) as usize].push(((n(3), n(4), n(5)), i32::from_str_radix(t[6], 16).unwrap())),
                Some(&"land") => a.lands[n(1) as usize][n(2) as usize].push(((n(3), n(4), n(5)), i32::from_str_radix(t[6], 16).unwrap())),
                Some(&"kb") => a.burns[n(1) as usize].push((n(2), n(3), i32::from_str_radix(t[4], 16).unwrap(), i32::from_str_radix(t[5], 16).unwrap())),
                Some(&"battlements") => a.battlements.push((n(1) as usize, n(2), n(3), n(4))),
                Some(&"table") => a.tables[n(1) as usize].push((n(2), (n(3), n(4), n(5)))),
                Some(&"stair") => a.stairs[n(1) as usize][n(2) as usize] = Stair { at: (n(3), n(4), n(5)), front: (n(6), n(7), n(8)), dest: (n(9), n(10), n(11)) },
                Some(&"barrier") => {
                    let k = n(1) as usize;
                    a.barriers[k][nb[k]] = ((n(2), n(3), n(4)), n(5));
                    nb[k] += 1;
                }
                _ => {}
            }
        }
        a
    })
}

/// A game's ground key: its doors open (bits 0-3), each mouth's rocks (16 x their states in base 3).
fn key(g: &Game) -> u16 {
    let rocks = (0..4).rev().fold(0u16, |m, k| m * 3 + g.mouths[k] as u16);
    g.doors as u16 | rocks << 4
}

/// The ground with the doors of `open`'s low bits open, and its high bits' rocks
/// (Ground.read takes a later line for a tile over an earlier one).
pub fn ground(open: u16) -> &'static Ground {
    let a = arena();
    a.grounds[open as usize].get_or_init(|| {
        let mut text = a.base.clone();
        let mut rocks = open >> 4;
        for k in 0..4 {
            let state = (rocks % 3) as usize;
            rocks /= 3;
            if state > 0 {
                text += &a.rocks[k][state - 1];
            }
        }
        for k in 0..4 {
            if open >> k & 1 != 0 {
                text += &a.deltas[k];
            }
        }
        Ground::read(&text, "g", X0, X1, Y0, Y0 + HEIGHT)
    })
}

/// The game's ground now: its doors' ground with each emptied stand and each dropped standard set over it (the variants
/// with a standard away kept once each, by doors and where the standards lie).
fn reground(f: &mut Fight) {
    use std::collections::HashMap;
    use std::sync::Mutex;
    static CACHE: OnceLock<Mutex<HashMap<(u16, u8, Loc, Loc), &'static Ground>>> = OnceLock::new();
    let g = r(f);
    let bits = key(g);
    let base = ground(bits);
    let away = (0..2).fold(0u8, |m, t| m | ((g.flag[t] != Flag::Safe) as u8) << t | ((g.flag[t] == Flag::Dropped) as u8) << (2 + t) | ((g.catapult_fire[t] > 0) as u8) << (4 + t));
    if away == 0 {
        f.ground = Some(base);
        return;
    }
    let lies = |t: usize| if g.flag[t] == Flag::Dropped { g.dropped[t] } else { (0, 0, 0) };
    let key = (bits, away, lies(0), lies(1));
    let mut cache = CACHE.get_or_init(Default::default).lock().unwrap();
    let got = *cache.entry(key).or_insert_with(|| {
        let a = arena();
        let mut tiles: Vec<(i32, i32, i32, i32)> = Vec::new();
        for t in 0..2 {
            if away >> t & 1 != 0 {
                tiles.extend(a.stands[t].iter().copied());
            }
            if away >> (4 + t) & 1 != 0 {
                tiles.extend(a.burns[t].iter().copied()); // a burning catapult's loc blocks its tiles
            }
        }
        for t in 0..2 {
            if away >> (2 + t) & 1 == 0 {
                continue;
            }
            let (x, y) = kernel(if t == 0 { key.2 } else { key.3 });
            for &(dx, dy, c, pc) in &a.drops[t] {
                let (tx, ty) = (x + dx, y + dy);
                match tiles.iter_mut().find(|o| (o.0, o.1) == (tx, ty)) {
                    Some(o) => (o.2, o.3) = (o.2 | c, o.3 | pc),
                    None => tiles.push((tx, ty, base.clip(tx, ty) | c, base.pclip(tx, ty) | pc)),
                }
            }
        }
        if tiles.len() <= 4 {
            return Box::leak(Box::new(base.with(&tiles)));
        }
        // more tiles than an overlay holds (a burning catapult's nine): the ground laid out again with them
        let (mut clip, mut pclip) = (Vec::with_capacity(((X1 - X0) * HEIGHT) as usize), Vec::with_capacity(((X1 - X0) * HEIGHT) as usize));
        for x in X0..X1 {
            for y in Y0..Y0 + HEIGHT {
                let o = tiles.iter().find(|o| (o.0, o.1) == (x, y));
                clip.push(o.map_or(base.clip(x, y), |o| o.2));
                pclip.push(o.map_or(base.pclip(x, y), |o| o.3));
            }
        }
        Box::leak(Box::new(Ground::new(X0, X1, Y0, Y0 + HEIGHT, clip, pclip)))
    });
    drop(cache);
    f.ground = Some(got);
}

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}
fn cheb3(a: Loc, b: Loc) -> i32 {
    cheb((a.0, a.1), (b.0, b.1))
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
fn round(x: f64) -> i32 {
    (x + 0.5).floor() as i32
}
fn inside(r: (i32, i32, i32, i32), x: i32, y: i32) -> bool {
    (r.0..=r.2).contains(&x) && (r.1..=r.3).contains(&y)
}
/// The render (super::sight): each seat's view of the players and of the barricades (NPCs: within 15 tiles each way, kept to 17).
pub(crate) fn sight(f: &mut Fight) {
    let n = f.p.len();
    super::sight::players(f, n, |f, j| real(f.p[j].x, f.p[j].y), |_, _, _| false);
    let tiles: Vec<Loc> = (0..n).map(|i| real(f.p[i].x, f.p[i].y)).collect();
    let g = rm(f);
    let (bars, seen) = (&g.bars, &mut g.seen_bars);
    seen.resize(n, Vec::new());
    for (i, w) in seen.iter_mut().enumerate() {
        w.resize(bars.len().div_ceil(64), 0);
        for (k, b) in bars.iter().enumerate() {
            let held = w[k / 64] >> (k % 64) & 1 != 0;
            let on = !b.gone && super::sight::npc(held, tiles[i], real(b.at.0, b.at.1), false, false);
            w[k / 64] = w[k / 64] & !(1 << (k % 64)) | (on as u64) << (k % 64);
        }
    }
}
/// Whether seat i's view holds barricade k.
fn seen_bar(g: &Game, i: usize, k: usize) -> bool {
    g.seen_bars.get(i).and_then(|w| w.get(k / 64)).is_some_and(|w| w >> (k % 64) & 1 != 0)
}
/// Castle.nearest: the seats of the others seat i sees (super::sight), in its slots: a standard's carriers first, then the
/// enemies before its teammates, each on its floor first, by Chebyshev distance, then the lower seat; players out of
/// the game last; 255 where there is none.
fn nearest(f: &Fight, i: usize) -> [u8; SLOTS] {
    let me = real(f.p[i].x, f.p[i].y);
    let g = r(f);
    let mut others: Vec<(u8, u8, u8, u8, i32, usize)> = (0..f.p.len()).filter(|&j| j != i && super::sight::sees(f, i, j)).map(|j| {
        let l = real(f.p[j].x, f.p[j].y);
        (!g.playing[j] as u8, !g.carrier.contains(&(j as i8)) as u8, (team(j) == team(i)) as u8, (level(l) != level(me)) as u8, cheb3(l, me), j)
    }).collect();
    others.sort_unstable();
    let mut out = [255u8; SLOTS];
    for (k, o) in others.iter().take(SLOTS).enumerate() {
        out[k] = o.5 as u8;
    }
    out
}
pub fn team(i: usize) -> usize {
    i % 2
}
/// Castle.first: the seat seat i starts focused on (the next, always of the other team).
pub fn first(i: usize, n: usize) -> usize {
    (i + 1) % n
}
fn in_room(t: usize, l: Loc) -> bool {
    l.2 == 1 && inside(ROOM[t], l.0, l.1)
}
fn in_castle(t: usize, l: Loc) -> bool {
    inside(CASTLE[t], l.0, l.1)
}
/// CastleWarsGameArea's arena (every floor) and the tunnels under it.
fn in_arena(l: Loc) -> bool {
    if l.1 > 9000 {
        return l.2 == 0 && inside((2366, 9481, 2432, 9534), l.0, l.1);
    }
    inside((2368, 3072, 2431, 3135), l.0, l.1)
}
/// RegionManager.isTeleportPermitted on the arena's ground: a tile with landscape (castlewars_data.txt's `l` runs) and a
/// way out of it.
fn permitted(g: &Ground, l: Loc) -> bool {
    let (x, y) = kernel(l);
    if !arena().landscape(x, y) {
        return false;
    }
    let f = g.clip(x, y);
    f & 0x12c0102 == 0 || f & 0x12c0108 == 0 || f & 0x12c0120 == 0 || f & 0x12c0180 == 0
}
fn stand(t: usize) -> Loc {
    (STAND[t].0, STAND[t].1, 3)
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Flag {
    Safe,
    Taken,
    Dropped,
}

/// A game as CastleWarsGame and Castle.Game keep it.
#[derive(Clone, Debug)]
pub struct Game {
    pub n: usize,
    pub running: bool,
    pub over: bool,
    pub ticks_left: i32,
    pub game_ticks: i32,
    pub score: [i32; 2],
    /// the score as last paid (Castle.Game.score)
    pub paid: [i32; 2],
    pub flag: [Flag; 2],
    /// each team's standard's carrier, where it lies and the ticks before it returns
    pub carrier: [i8; 2],
    pub dropped: [Loc; 2],
    pub dropped_left: [i32; 2],
    /// in the game's sets (CastleWarsGame.playing)
    pub playing: [bool; MAX],
    /// the arena's part it entered last since the game's start (its areaEnter's draw of the respawn tile made): -1 none, 0
    /// the castles and the field, 1 the tunnels (each its own region's zone: a climb between them leaves one and enters the
    /// other, ZoneMonitor.updateLocation, so the arrival draws again)
    pub entered: [i8; MAX],
    pub respawn: [Loc; MAX],
    pub dying: [i32; MAX],
    pub shield: [i32; MAX],
    /// locked (a climb's, a barrier's) until this tick
    pub lock: [i32; MAX],
    /// a climb's landing; a stepping stone's landing and its tick
    pub climb: [Loc; MAX],
    pub pass: [(Loc, i32); MAX],
    /// each seat's barrier passes still to land, in order (forceMove's scripts: one lands from its tick on, on a tick its
    /// player neither stepped nor landed the tick before, finishedMoving, since a walk click's MovementPulse outlives the pass)
    pub forced: Vec<Vec<(Loc, i32)>>,
    /// the doors open (bit k), each large door's restore count and its pulse's generation
    pub doors: u8,
    pub door_left: [i32; 2],
    pub door_gen: [u16; 2],
    /// this step's captures and standards taken, each seat's (info)
    pub captured: [i32; MAX],
    pub took: [i32; MAX],
    pub died: [bool; MAX],
    /// this step's seats carrying the enemy's standard whose walk went home (walk 11 or 12: info 10, the carrier term)
    pub homeward: [bool; MAX],
    /// this step's runners carrying nothing whose walk went for the enemy's standard, no attack beside it and not yet by it
    /// (walk 11: info 13; any seat in a game without roles)
    pub raiding: [bool; MAX],
    /// the seats whose arrival in the arena this tick draws a respawn tile (areaEnter), drawn after the players' ticks in seat order
    pub arrived: u64,
    /// each seat's entry slots as its last row showed them (the target head names a slot)
    pub shown: [[u8; SLOTS]; MAX],
    /// each team's large door's health (CastleWarsListeners.doorHealth of its first leaf; 0 or less broken)
    pub door_hp: [i32; 2],
    /// each seat's Attack on a large door (its queued script): the weak scripts' count it started under, its next run, its run
    pub bash: [Bash; MAX],
    /// each side's catapult broken (an explosive potion's), till a toolkit repairs it
    pub catapult_broken: [bool; 2],
    /// each side's catapult on fire (a tinderbox's): 1 burning
    pub catapult_fire: [i32; 2],
    /// the seat that set each alight (the eval's tally)
    pub fire_by: [u8; 2],
    /// the rocks in flight: ticks left, where it lands, the seat that fired it
    pub rocks: Vec<(i32, (i32, i32), u8)>,
    /// each battlement's rope's ticks left (0: none)
    pub rope_left: Vec<i32>,
    /// the barricades, in the order they went up (a chunk's NPCs' order): its team, its tile (kernel y), hitpoints, the
    /// tick its death began (-1: none), gone (cleared)
    pub bars: Vec<Bar>,
    /// the barricades each seat's view holds (NPCRenderer's), a bit each in bars' order
    pub seen_bars: Vec<Vec<u64>>,
    /// each tunnel mouth's rocks: WHOLE, LOOSE, CLEAR
    pub mouths: [u8; 4],
    /// each seat's Mine on a mouth's rocks (its queued script): the mouth (-1 none), the rocks' state it swings at
    pub mine: [Mine; MAX],
    /// each seat's collapse under way (its pulse): its generation, the mouth, its ticks to go
    pub collapse: [(u32, u8, i32); MAX],
    pub gen: u32,
    /// each seat's way along the stepping stones it last jumped onto (1 north, -1 south)
    pub stone_dir: [i8; MAX],
    /// each floor spawn's respawn tick while it is taken, -1 on the ground (arena().spawns' order)
    pub taken: Vec<i32>,
    /// each seat's Attack on an enemy barricade (its queued script)
    pub hack: [Hack; MAX],
    /// each seat's role (ROLES' index, -1 none), each game's rosters drawn (from `roster`, the kernel's own generator) or
    /// fixed: kept from game to game
    pub roles: [i8; MAX],
    pub draw_roles: bool,
    pub roster: JavaRandom,
    /// R21's role drill each game starts from (DRILLS' index, 0 the game's own start; kept from game to game), each
    /// team's drill goals this game and as last paid, each standard's carrier frozen once already (the freeze drill's)
    pub drill: u8,
    pub goals: [i32; 2],
    pub goals_paid: [i32; 2],
    pub froze: [bool; 2],
    /// R21's eval by role: each seat's deeds this game (TALLY's order), and each seat frozen at the last step's end
    pub tally: [[i32; TALLY.len()]; MAX],
    pub was_frozen: [bool; MAX],
}

/// What each seat did in a game (Kernel::tally; the eval by role reads it): captures, standards taken, kills (an enemy
/// that fell while it attacked it), deaths, freezes (an enemy frozen while it attacked it with magic), barricades set up,
/// enemy barricades destroyed (a potion, its fire, its attack or a dropped potion), collapse kills, catapult rocks fired,
/// large doors broken, bandages used (on itself or a teammate), repairs (a door or a catapult), enemy catapults broken (a
/// potion or its fire), damage dealt.
pub const TALLY: [&str; 14] = ["captures", "took", "kills", "deaths", "freezes", "barricades", "barricades_destroyed", "collapse_kills", "rocks", "doors_broken",
    "bandages", "repairs", "catapults_broken", "dealt"];
const T_CAPTURES: usize = 0;
const T_TOOK: usize = 1;
const T_KILLS: usize = 2;
const T_DEATHS: usize = 3;
const T_FREEZES: usize = 4;
const T_BARRICADES: usize = 5;
const T_BARS_DESTROYED: usize = 6;
const T_COLLAPSES: usize = 7;
const T_ROCKS: usize = 8;
const T_DOORS: usize = 9;
const T_BANDAGES: usize = 10;
const T_REPAIRS: usize = 11;
const T_CATAPULTS: usize = 12;
const T_DEALT: usize = 13;

/// R21's role drills (KernelCastleWarsEnv's reset_args `drill`, the kernel's own: the engine's game has none), the
/// game's own start first. Each sets its seats by role (ROLES; the team's first seat where none has it) once the game
/// has begun, runs on its own clock, and pays its goal to the team that makes it (+1, the other -1) besides the score:
/// `carry`, one team's runner (drawn each game) by the enemy's stand with its standard in hand, its own at home (its
/// goal the capture, the score's own pay), and its shorter forms first (the whole way home is too long a walk to be
/// found by chance): `home`, that runner by its own stand, and `field`, in the field on its way home; then `take`, that
/// runner by the enemy's stand with the standard still on it (its goal the capture: take it, then carry it home);
/// `freeze`, each team's runner in the field carrying the enemy's standard home, an enemy freezer six tiles off (the
/// goal a carrier frozen, once a standard); `stairs`, each team's defender at its castle's stairs up from floor 1 with
/// five barricades, an enemy runner inside its open large door (the goal its standard safe at the clock's end);
/// `collapse`, each team's tunneller by a cave wall with a pickaxe and an explosive potion, its mouth's rocks cleared,
/// an enemy runner on that mouth with the tunneller's standard (the goal a collapse's kill). The way out to their standard
/// (match play alone never sent a runner out for it): `raid`, the runner outside the enemy's large door, and `go`, outside
/// its own, each with nothing in hand and both standards home (the goal the capture).
pub const DRILLS: [&str; 10] = ["match", "carry", "freeze", "stairs", "collapse", "home", "field", "take", "raid", "go"];
const DRILL_TICKS: [i32; 10] = [0, 300, 200, 400, 150, 50, 200, 320, 500, 700];
/// The drills whose goal is a capture (the score's own pay).
const CARRIES: [&str; 6] = ["carry", "home", "field", "take", "raid", "go"];

/// Castle Wars' role table (platform.rl.Castle.ROLES, as castlewars_data.txt's role and mix lines have it).
pub fn roles() -> &'static crate::roles::Table {
    static T: OnceLock<crate::roles::Table> = OnceLock::new();
    T.get_or_init(|| crate::roles::Table::read(include_str!("../../tests/golden/castlewars_data.txt")))
}
/// The role token's columns at the end of the entry's own.
pub const ROLE_COLS: usize = 7;

/// An Attack on a barricade, the door's machinery (CastleWarsListeners.attackBarricade): on while `bar` >= 0, the barricade
/// known by its id.
#[derive(Clone, Copy, Debug)]
pub struct Hack {
    pub bar: i16,
    pub id: u32,
    pub weak: u16,
    pub next: i32,
}

/// A Mine's queued script (CastleWarsListeners.mineRocks): on while `site` >= 0; its run count is its stage.
#[derive(Clone, Copy, Debug)]
pub struct Mine {
    pub site: i8,
    pub state: u8,
    pub weak: u16,
    pub next: i32,
    pub stage: i32,
}

#[derive(Clone, Copy, Debug)]
pub struct Bar {
    pub team: u8,
    pub at: (i32, i32),
    pub hp: i32,
    pub dying: i32,
    pub gone: bool,
    /// on fire (a tinderbox's), and its id (the game's count when it went up: a fire's task finds it by it)
    pub fire: bool,
    pub id: u32,
    /// the seat that set it alight (the eval's tally)
    pub lit_by: u8,
}

/// A door Attack's queued script (CastleWarsListeners.attackDoor): on while `door` >= 0.
#[derive(Clone, Copy, Debug)]
pub struct Bash {
    pub door: i8,
    pub weak: u16,
    pub next: i32,
    pub stage: i32,
}

impl Game {
    fn new(n: usize, game_ticks: i32) -> Game {
        Game { n, running: false, over: false, ticks_left: 0, game_ticks, score: [0; 2], paid: [0; 2], flag: [Flag::Safe; 2], carrier: [-1; 2], dropped: [(0, 0, 0); 2],
            dropped_left: [0; 2], playing: [false; MAX], entered: [-1; MAX], respawn: [(0, 0, 0); MAX], dying: [-1; MAX], shield: [0; MAX], lock: [0; MAX],
            climb: [(0, 0, 0); MAX], pass: [((0, 0, 0), -1); MAX], forced: vec![Vec::new(); MAX], doors: 0, door_left: [0; 2], door_gen: [0; 2], captured: [0; MAX], took: [0; MAX], died: [false; MAX], homeward: [false; MAX], raiding: [false; MAX], arrived: 0, shown: [[255; SLOTS]; MAX], door_hp: [DOOR_HP; 2], bash: [Bash { door: -1, weak: 0, next: 0, stage: 0 }; MAX], catapult_broken: [false; 2], catapult_fire: [0; 2], fire_by: [0; 2], rocks: Vec::new(), rope_left: vec![0; arena().battlements.len()], bars: Vec::new(), seen_bars: Vec::new(),
            mouths: [WHOLE; 4], mine: [Mine { site: -1, state: 0, weak: 0, next: 0, stage: 0 }; MAX], collapse: [(0, 0, 0); MAX], gen: 0, stone_dir: [0; MAX],
            taken: vec![-1; arena().spawns.len()], hack: [Hack { bar: -1, id: 0, weak: 0, next: 0 }; MAX], roles: [-1; MAX], draw_roles: false, roster: JavaRandom::new(0), drill: 0, goals: [0; 2], goals_paid: [0; 2], froze: [false; 2], tally: [[0; TALLY.len()]; MAX], was_frozen: [false; MAX] }
    }
}

fn r(f: &Fight) -> &Game {
    f.cw.as_deref().unwrap()
}
fn rm(f: &mut Fight) -> &mut Game {
    f.cw.as_deref_mut().unwrap()
}

// ---- the engine's hooks (engine.rs) ----

fn dead(f: &Fight, i: usize) -> bool {
    r(f).dying[i] >= 0
}
pub(crate) fn dying(f: &Fight, i: usize) -> bool {
    dead(f, i) || dead(f, f.target(i))
}
pub(crate) fn dropped(f: &Fight, by: usize, to: usize) -> bool {
    dead(f, by) || dead(f, to)
}
/// A death's lock, a climb's or a barrier's (Entity.lock): its clicks are refused.
pub(crate) fn locked(f: &Fight, i: usize) -> bool {
    dead(f, i) || r(f).lock[i] > f.tick
}
pub(crate) fn shielded(f: &Fight, v: usize) -> bool {
    r(f).shield[v] > f.tick
}
/// CastleWarsGameArea.isPvpAllowed: in the arena, only the other team's player (outside it, as in the lobby before a
/// start's landing, no player is attacked).
pub(crate) fn attackable(f: &Fight, i: usize) -> bool {
    let (g, t) = (r(f), f.target(i));
    g.playing[i] && g.playing[t] && team(i) != team(t) && in_arena(real(f.p[i].x, f.p[i].y)) && in_arena(real(f.p[t].x, f.p[t].y))
}
/// findMultihitTargets in the arena's multi-combat: the other team's players in the 3x3 about o (in the game; one in its
/// death too: Player.isAttackable asks only the zone's isPvpAllowed, so its chance is rolled and the hit lands on nothing),
/// in RegionManager.getLocalEntities' order.
pub(crate) fn multihit(f: &Fight, i: usize, o: usize) -> Vec<usize> {
    let (t, n) = ((f.p[o].x, f.p[o].y), f.p.len());
    let mut out = Vec::new();
    for cx in (t.0 >> 3) - 1..=(t.0 >> 3) + 1 {
        for cy in (t.1 >> 3) - 1..=(t.1 >> 3) + 1 {
            let mut here: Vec<usize> = (0..n).filter(|&j| (f.p[j].x >> 3, f.p[j].y >> 3) == (cx, cy)).collect();
            here.sort_by_key(|&j| f.p[j].chunk_seq);
            out.extend(here.into_iter().filter(|&j| j != i && j != o && cheb((f.p[j].x, f.p[j].y), t) <= 1 && r(f).playing[j] && team(j) != team(i)));
            // then the chunk's NPCs: the enemy's barricades about the victim, not in their death (CastleWarsBarricade.isAttackable)
            out.extend(r(f).bars.iter().enumerate().filter(|(_, b)| !b.gone && b.dying < 0 && b.team as usize != team(i) && (b.at.0 >> 3, b.at.1 >> 3) == (cx, cy) && cheb(b.at, t) <= 1).map(|(k, _)| BAR + k));
        }
    }
    out.truncate(8);
    out
}

/// The arena's canStartDeath (a carried standard dropped where it fell), then DeathTask.start.
pub(crate) fn fall(f: &mut Fight, v: usize) {
    let tick = f.tick;
    if r(f).dying[v] >= 0 {
        return;
    }
    for t in 0..2 {
        if r(f).carrier[t] == v as i8 {
            drop_flag(f, v, t, false);
        }
    }
    // the eval's tally: its death, and a kill to the first enemy attacking it
    let killer = (0..f.p.len()).find(|&j| team(j) != team(v) && r(f).playing[j] && f.p[j].attacking() && f.target(j) == v);
    let g = rm(f);
    g.tally[v][T_DEATHS] += 1;
    if let Some(j) = killer {
        g.tally[j][T_KILLS] += 1;
    }
    (g.dying[v], g.shield[v], g.died[v]) = (tick, tick + 50, true);
    let p = &mut f.p[v];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.clear_pulse(tick);
    f.q.push(Pulse::CwDeath(v as u8));
}

/// DeathTask.exec, then stop: back at its safeRespawn (the respawn room's tile its arrival drew), Player.finalizeDeath in
/// the arena's safe zone (nothing lost, everything restored).
pub(crate) fn death_pulse(f: &mut Fight, v: usize) -> bool {
    let tick = f.tick;
    if r(f).dying[v] > tick - DEATH_TICKS {
        return true;
    }
    let g = rm(f);
    (g.dying[v], g.shield[v]) = (-1, tick + 4);
    let to = g.respawn[v];
    let p = &mut f.p[v];
    (p.spec_energy, p.run_energy, p.spec_on) = (100, 100.0, false);
    p.nprayers = 0;
    p.prayed();
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP]; // and nobody's hurt left on it
    p.hurt_by = -1;
    p.prayer_points = p.fixed[PRAY] as f64;
    (p.frozen, p.immune, p.poison) = (0, 0, 0);
    p.screen = true;
    p.update_style(); // openDefaultTabs: WeaponInterface.open's updateStyle (a cast cut short by the death leaves no magic style)
    land(p, to);
    false
}

/// ClimbActionHandler.climb's Pulse(1): the landing.
pub(crate) fn climb_pulse(f: &mut Fight, i: usize) -> bool {
    let to = r(f).climb[i];
    land(&mut f.p[i], to);
    false
}

/// SceneryBuilder's restore of an opened large door, 500 ticks on (a door shut by hand stops it: its generation moved on).
pub(crate) fn door_pulse(f: &mut Fight, k: usize, gen: u16) -> bool {
    let g = rm(f);
    if g.door_gen[k] != gen || g.doors >> k & 1 == 0 {
        return false;
    }
    g.door_left[k] -= 1;
    if g.door_left[k] > 0 {
        return true;
    }
    g.doors &= !(1 << k);
    reground(f);
    false
}

/// CastleWarsClock's tick (the world's tick listeners, after its pulses and before its players): the game's clock, its
/// end, the hats the arena takes off, the standards that lay two minutes; and a barrier's landing (forceMove's script).
pub(crate) fn clock(f: &mut Fight) {
    game_clock(f);
    // the players' own ticks come after it: a barrier's pass that lands on the game's last tick stands over the way out
    let tick = f.tick;
    for i in 0..f.p.len() {
        let (to, at) = r(f).pass[i];
        if at == tick {
            land(&mut f.p[i], to);
            rm(f).pass[i].1 = -1;
        }
        if !f.p[i].moving && !f.p[i].teleported && r(f).forced[i].iter().any(|&(_, at)| at <= tick) {
            let mut left = std::mem::take(&mut rm(f).forced[i]);
            for &(to, _) in left.iter().filter(|&&(_, at)| at <= tick) {
                land(&mut f.p[i], to); // in the queue's order: the last one's landing stands
            }
            left.retain(|&(_, at)| at > tick);
            rm(f).forced[i] = left;
        }
    }
}

fn game_clock(f: &mut Fight) {
    if !r(f).running {
        return;
    }
    rm(f).ticks_left -= 1;
    if r(f).ticks_left <= 0 {
        end_game(f);
        return;
    }
    for i in 0..f.p.len() {
        if !r(f).playing[i] {
            continue;
        }
        let hat = f.p[i].equip[0];
        if hat.n > 0 && !HOOD.contains(&hat.id) {
            let p = &mut f.p[i];
            p.equip[0] = Slot::default();
            p.add(hat.id, hat.n, None);
            p.worn_changed(false);
        }
    }
    for t in 0..2 {
        if r(f).flag[t] != Flag::Dropped {
            continue;
        }
        let g = rm(f);
        g.dropped_left[t] -= 1;
        if g.dropped_left[t] <= 0 {
            return_flag(f, t);
        }
    }
}

/// The arena's zone as a side moves (CastleWarsGameArea.areaEnter, entityStep): its arrival draws its respawn tile; a
/// carrier of its own standard who walks into its castle sends it home.
pub(crate) fn moved(f: &mut Fight, i: usize) {
    let l = real(f.p[i].x, f.p[i].y);
    let part = (l.1 > 9000) as i8;
    if r(f).playing[i] && r(f).entered[i] != part && in_arena(l) {
        let g = rm(f);
        g.entered[i] = part;
        g.arrived |= 1 << i;
    }
    let t = team(i);
    if r(f).carrier[t] == i as i8 && in_castle(t, l) {
        drop_flag(f, i, t, true);
    }
}

/// The arrivals' respawn tiles (CastleWarsGame.enterArena's safeRespawn), each from the game's generator, in seat order.
fn arrivals(f: &mut Fight) {
    let a = r(f).arrived;
    rm(f).arrived = 0;
    for i in (0..f.p.len()).filter(|&i| a >> i & 1 != 0) {
        let at = walkable(f, ROOM[team(i)], 1);
        rm(f).respawn[i] = at;
    }
}

/// ZoneBorders.getRandomWalkableLoc from the game's generator.
fn walkable(f: &mut Fight, b: (i32, i32, i32, i32), z: i32) -> Loc {
    let g = f.ground.unwrap();
    let draw = |r: &mut crate::rng::JavaRandom| -> Loc {
        let x = if b.2 == b.0 { b.0 } else { r.next_int(b.2 - b.0 + 1) + b.0 };
        let y = if b.3 == b.1 { b.1 } else { r.next_int(b.3 - b.1 + 1) + b.1 };
        (x, y, z)
    };
    let mut l = draw(&mut f.r);
    let mut tries = 0;
    while !permitted(g, l) && tries < 20 {
        l = draw(&mut f.r);
        tries += 1;
    }
    l
}

// ---- the standards (CastleWarsGame) ----

fn hands(p: &Fighter) -> usize {
    (p.equip[3].n > 0) as usize + (p.equip[5].n > 0) as usize
}

/// holdFlag: the weapon and shield to the pack, the banner in hand.
fn hold_flag(f: &mut Fight, i: usize, t: usize) -> bool {
    let p = &mut f.p[i];
    if p.free_slots() < hands(p) {
        return false;
    }
    for s in [3, 5] {
        let old = p.equip[s];
        if old.n > 0 {
            p.equip[s] = Slot::default();
            p.add(old.id, old.n, None);
        }
    }
    p.equip[3] = Slot { id: BANNER[t], n: 1 };
    p.worn_changed(true);
    rm(f).carrier[t] = i as i8;
    true
}

fn take_banner(p: &mut Fighter, t: usize) {
    if p.equip[3].n > 0 && p.equip[3].id == BANNER[t] {
        p.equip[3] = Slot::default();
        p.worn_changed(true);
    }
    if let Some(s) = p.slot_of(BANNER[t]) {
        p.put(s, Slot::default());
    }
}

/// returnFlag: the standard back on its stand.
fn return_flag(f: &mut Fight, t: usize) {
    let g = rm(f);
    g.flag[t] = Flag::Safe;
    g.dropped_left[t] = 0;
    reground(f);
}

/// dropFlag: the carrier lets it go where it stands, or it goes home (sent there, off the ground, or its own team's in its castle).
fn drop_flag(f: &mut Fight, i: usize, t: usize, home: bool) {
    if r(f).carrier[t] != i as i8 {
        return;
    }
    rm(f).carrier[t] = -1;
    take_banner(&mut f.p[i], t);
    let l = real(f.p[i].x, f.p[i].y);
    let standable = permitted(f.ground.unwrap(), l) && in_arena(l);
    if home || !standable || (team(i) == t && in_castle(t, l)) {
        return_flag(f, t);
        return;
    }
    let g = rm(f);
    (g.flag[t], g.dropped[t], g.dropped_left[t]) = (Flag::Dropped, l, DROPPED_TICKS);
    reground(f);
}

/// What act 1 would do for side i now (Castle.standard): 1 take, 2 capture, 3 pick up, 0 nothing.
fn standard(f: &Fight, i: usize) -> i32 {
    let (g, t, p) = (r(f), team(i), &f.p[i]);
    let l = real(p.x, p.y);
    let carrying = (0..2).find(|&k| g.carrier[k] == i as i8);
    let (free, hands) = (p.free_slots(), hands(p));
    if carrying.is_none() && g.flag[1 - t] == Flag::Safe && cheb3(l, stand(1 - t)) <= 1 && l.2 == 3 && free >= hands {
        return 1;
    }
    if carrying == Some(1 - t) && g.flag[t] == Flag::Safe && cheb3(l, stand(t)) <= 1 && l.2 == 3 {
        return 2;
    }
    if carrying.is_none() {
        for ft in 0..2 {
            if g.flag[ft] != Flag::Dropped {
                continue;
            }
            let at = g.dropped[ft];
            if at.2 == l.2 && cheb3(at, l) <= 1 && (free >= hands || (ft == t && in_castle(t, at))) {
                return 3;
            }
        }
    }
    0
}

/// Castle.breakOk: the enemy's large door stands shut within a tile.
fn break_ok(f: &Fight, i: usize) -> bool {
    let (l, t) = (real(f.p[i].x, f.p[i].y), 1 - team(i));
    l.2 == 0 && DOORS[t].iter().any(|&d| cheb(d, (l.0, l.1)) <= 1) && r(f).doors >> t & 1 == 0
}

/// Castle.toolkitOk: 2 mend its own broken large door (open, within a tile), 1 take a toolkit, 0 nothing.
fn toolkit_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    let l = real(p.x, p.y);
    let kits = p.count(TOOLKIT);
    let g = r(f);
    if kits > 0 && g.door_hp[t] <= 0 && g.doors >> t & 1 != 0 && l.2 == 0 && DOORS[t].iter().any(|&d| cheb(d, (l.0, l.1)) <= 1) {
        return 2;
    }
    if kits > 0 && g.catapult_broken[t] && near_catapult(l, t) {
        return 3;
    }
    if kits == 0 && p.free_slots() > 0 && supply_near(l, t, TOOLKIT) {
        return 1;
    }
    0
}

/// Location.withinDistance(the catapult's tile, 3): on the ground, three tiles as the crow flies.
fn near_catapult(l: Loc, t: usize) -> bool {
    l.2 == 0 && euclid((l.0, l.1), CATAPULT[t]) <= 3.0
}

/// Castle.rockOk: 2 fire its own whole catapult within 3 tiles at its focus (in the game), 1 take a rock, 0 nothing.
fn rock_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    let l = real(p.x, p.y);
    let rocks = p.count(ROCK);
    let o = f.foe(i);
    if rocks > 0 && !r(f).catapult_broken[t] && r(f).catapult_fire[t] == 0 && near_catapult(l, t) && o < f.p.len() && r(f).playing[o] {
        return 2;
    }
    if rocks == 0 && p.free_slots() > 0 && supply_near(l, t, ROCK) {
        return 1;
    }
    0
}

/// Castle.potionOk: 2 blow up the enemy's catapult within 3 tiles, 3 an enemy barricade within a tile, 4 a mouth's rocks
/// within a tile, 1 take an explosive potion, 0 nothing.
fn potion_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    let l = real(p.x, p.y);
    let potions = p.count(POTION);
    if potions > 0 && !r(f).catapult_broken[1 - t] && near_catapult(l, 1 - t) {
        return 2;
    }
    if potions > 0 && enemy_bar_near(f, i).is_some() {
        return 3;
    }
    if potions > 0 && rocks_near(f, i).is_some() {
        return 4;
    }
    if potions == 0 && p.free_slots() > 0 && supply_near(l, t, POTION) {
        return 1;
    }
    0
}

/// A team's barricades up (CastleWarsGame.barricades' active ones: a dying one is up till it is cleared).
fn up(g: &Game, t: usize) -> usize {
    g.bars.iter().filter(|b| !b.gone && b.team as usize == t).count()
}

/// Castle.enemyBarricadeNear: the enemy barricade within a tile on its floor (not in its death), nearest, the first up on a tie.
fn enemy_bar_near(f: &Fight, i: usize) -> Option<usize> {
    let (me, t) = ((f.p[i].x, f.p[i].y), team(i));
    let g = r(f);
    let near = |b: &Bar| !b.gone && b.dying < 0 && b.team as usize == 1 - t && cheb(b.at, me) <= 1;
    g.bars.iter().enumerate().filter(|(_, b)| near(b)).min_by_key(|(_, b)| cheb(b.at, me)).map(|(k, _)| k)
}

/// Castle.barricadeOk: 2 set one up where it stands (its team's ten at most, one a tile, a tile a teleport may land on,
/// not in a respawn room), 1 take one, 0 nothing.
fn barricade_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    let (l, me) = (real(p.x, p.y), (p.x, p.y));
    let have = p.count(BARRICADE);
    let g = r(f);
    if have > 0 && up(g, t) < MAX_BARRICADES && !g.bars.iter().any(|b| !b.gone && b.at == me) && permitted(f.ground.unwrap(), l) && !in_room(0, l) && !in_room(1, l) {
        return 2;
    }
    if have == 0 && p.free_slots() > 0 && supply_near(l, t, BARRICADE) {
        return 1;
    }
    0
}

/// The barricades' tiles into every player's way (each step onto one is refused: MultiwayCombatZone.move).
fn sync_bars(f: &mut Fight) {
    let tiles: Vec<(i32, i32)> = r(f).bars.iter().filter(|b| !b.gone).map(|b| b.at).collect();
    for p in f.p.iter_mut() {
        p.bars = if tiles.is_empty() { None } else { Some(Box::new(tiles.clone())) };
    }
}

/// A burst's or barrage's accuracy roll on a barricade: the caster's magic accuracy against the NPC's (magic + 9) x (its
/// magic defence bonus + 64).
pub(crate) fn bar_chance(f: &mut Fight, i: usize) -> bool {
    let (_, magic, mdef, _) = arena().barricade;
    let acc = f.p[i].rolls().magic_accuracy();
    f.m.next_double() < crate::formulas::chance(acc, (magic + 9) * (mdef + 64), 1.0)
}

pub(crate) fn bar_hp(f: &Fight, t: usize) -> i32 {
    r(f).bars[t - BAR].hp
}

/// A hit landing on a barricade: its hitpoints down; at none its death begins (DeathTask), and it is cleared its death's
/// ticks later. One of the game before (cw_restart) is gone, with its place in the list.
pub(crate) fn bar_hit(f: &mut Fight, t: usize, hit: i32) {
    let tick = f.tick;
    let Some(b) = rm(f).bars.get_mut(t - BAR).filter(|b| !b.gone) else {
        return;
    };
    b.hp -= hit.min(b.hp);
    if b.hp <= 0 && b.dying < 0 {
        b.dying = tick;
        f.q.push(Pulse::CwBar((t - BAR) as u16));
    }
}

/// DeathTask on a barricade: cleared once its death's ticks have passed (finalizeDeath: destroyBarricade).
pub(crate) fn bar_pulse(f: &mut Fight, k: usize) -> bool {
    let tick = f.tick;
    let Some(b) = r(f).bars.get(k).copied().filter(|b| !b.gone) else {
        return false;
    };
    if b.dying > tick - arena().barricade.3 {
        return true;
    }
    rm(f).bars[k].gone = true;
    sync_bars(f);
    false
}

/// The battlements on the tile a player stands on.
fn battlement_at(l: Loc) -> Option<usize> {
    if l.2 != 0 {
        return None;
    }
    arena().battlements.iter().position(|b| (b.1, b.2) == (l.0, l.1))
}

/// Castle.ropeOk: 3 climb the rope over the battlements it stands on, 2 set its rope over them, 1 take a rope, 0 nothing.
fn rope_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    let l = real(p.x, p.y);
    let ropes = p.count(ROPE);
    match battlement_at(l) {
        Some(k) if r(f).rope_left[k] > 0 => return 3,
        Some(_) if ropes > 0 => return 2,
        _ => {}
    }
    if ropes == 0 && p.free_slots() > 0 && supply_near(l, t, ROPE) {
        return 1;
    }
    0
}

/// The rope's time over the battlements (SceneryBuilder's removal and the wall's restore).
pub(crate) fn rope_pulse(f: &mut Fight, k: usize) -> bool {
    let g = rm(f);
    g.rope_left[k] -= 1;
    g.rope_left[k] > 0
}

/// A barricade within a tile of side i: its team's (own) or the enemy's, on fire or not, standing (not in its death); the
/// nearest, the first up on a tie.
fn bar_near(f: &Fight, i: usize, own: bool, lit: bool) -> Option<usize> {
    let (me, t) = ((f.p[i].x, f.p[i].y), team(i));
    let ok = |b: &Bar| !b.gone && b.dying < 0 && (b.team as usize == t) == own && b.fire == lit && cheb(b.at, me) <= 1;
    r(f).bars.iter().enumerate().filter(|(_, b)| ok(b)).min_by_key(|(_, b)| cheb(b.at, me)).map(|(k, _)| k)
}

/// Castle.tinderboxOk: 2 set the enemy's whole catapult within 3 tiles alight, 3 an enemy barricade within a tile, 0 nothing.
fn tinder_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    if p.count(TINDERBOX) == 0 {
        return 0;
    }
    let g = r(f);
    if !g.catapult_broken[1 - t] && g.catapult_fire[1 - t] == 0 && near_catapult(real(p.x, p.y), 1 - t) {
        return 2;
    }
    if bar_near(f, i, false, false).is_some() { 3 } else { 0 }
}

/// The field's stepping stones as the two crossings run, south bank to north (Castle.CROSSINGS; castlewars_data.txt's
/// `stone` lines, each once).
pub const CROSSINGS: [&[(i32, i32)]; 2] = [&[(2378, 3084), (2378, 3085), (2377, 3085), (2377, 3086), (2377, 3087), (2377, 3088)], &[(2420, 3123), (2419, 3123), (2419, 3124), (2419, 3125), (2418, 3125)]];

/// Castle.stoneTo: where act 17 jumps and the way it goes along its crossing (1 north, -1 south): on a stone, the next one
/// the way it came on (none at the far end: a step takes it off); off them, onto a crossing's end within a tile.
fn stone_to(f: &Fight, i: usize) -> Option<(i8, Loc)> {
    let l = real(f.p[i].x, f.p[i].y);
    if l.2 != 0 || l.1 > 9000 {
        return None;
    }
    for c in CROSSINGS {
        if let Some(k) = c.iter().position(|&s| s == (l.0, l.1)) {
            let dir = if r(f).stone_dir[i] < 0 { -1 } else { 1 };
            let n = k as i32 + dir as i32;
            return (0..c.len() as i32).contains(&n).then(|| (dir, (c[n as usize].0, c[n as usize].1, 0)));
        }
    }
    for c in CROSSINGS {
        for (end, dir) in [(0, 1), (c.len() - 1, -1)] {
            if cheb(c[end], (l.0, l.1)) <= 1 {
                return Some((dir, (c[end].0, c[end].1, 0)));
            }
        }
    }
    None
}

/// A castle's tap within a tile on its floor.
fn tap_near(l: Loc) -> bool {
    arena().taps.iter().any(|&t| t.2 == l.2 && cheb3(t, l) <= 1)
}

/// Castle.bucketOk: 2 douse its own burning catapult within 3 tiles, 3 its own burning barricade within a tile (a bucket of
/// water), 4 fill an empty bucket at a tap within a tile, 0 nothing.
fn bucket_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    let (l, water) = (real(p.x, p.y), p.count(WATER) > 0);
    if water && r(f).catapult_fire[t] > 0 && near_catapult(l, t) {
        return 2;
    }
    if water && bar_near(f, i, true, true).is_some() {
        return 3;
    }
    if p.count(BUCKET) > 0 && tap_near(l) { 4 } else { 0 }
}

/// Castle.mate: the teammate a bandage goes to, the first of its entry's slots within a tile on its floor who is hurt or
/// short of run energy.
fn mate(f: &Fight, i: usize) -> Option<usize> {
    if f.p[i].count(BANDAGES) == 0 {
        return None;
    }
    let g = r(f);
    g.shown[i].iter().map(|&j| j as usize).find(|&j| {
        j < f.p.len() && g.playing[j] && team(j) == team(i) && !dead(f, j) && f.p[j].hp > 0 && cheb((f.p[j].x, f.p[j].y), (f.p[i].x, f.p[i].y)) <= 1
            && (f.p[j].hp < f.p[j].fixed[HP] || f.p[j].run_energy < 100.0)
    })
}

/// Castle.floorItem: the floor spawn on the ground within a tile on its floor that act 18 picks up (arena().spawns' order),
/// with room in the pack for it.
fn floor_item(f: &Fight, i: usize) -> Option<usize> {
    let l = real(f.p[i].x, f.p[i].y);
    if f.p[i].free_slots() == 0 {
        return None;
    }
    arena().spawns.iter().enumerate().position(|(k, s)| r(f).taken[k] < 0 && s.1 .2 == l.2 && (s.1 .1 > 9000) == (l.1 > 9000) && cheb3(s.1, l) <= 1)
}

/// A floor spawn's respawn (GroundSpawn.respawn's Pulse(its ticks)): back on the ground at its end, unless a new
/// game has put it back (GroundSpawn.restore).
pub(crate) fn spawn_pulse(f: &mut Fight, k: usize, end: i32) -> bool {
    if f.tick < end {
        return true;
    }
    if r(f).taken[k] == end {
        rm(f).taken[k] = -1;
    }
    false
}

/// An Attack's run on a barricade (CastleWarsListeners.attackBarricade): gone once the barricade is (cleared, in its death,
/// another's since), else a hit of 1 to 10 + Strength / 5 (the player's rolls) and again 4 ticks on.
fn hack(f: &mut Fight, i: usize) {
    let h = r(f).hack[i];
    if h.bar < 0 {
        return;
    }
    if h.weak != f.p[i].weak {
        rm(f).hack[i].bar = -1;
        return;
    }
    if h.next > f.tick {
        return;
    }
    let k = h.bar as usize;
    let b = r(f).bars.get(k).copied();
    if !b.is_some_and(|b| b.id == h.id && !b.gone && b.dying < 0) {
        rm(f).hack[i].bar = -1;
        return;
    }
    let hit = 1 + f.r.random(9 + f.p[i].fixed[STR] / 5);
    bar_hit(f, BAR + k, hit);
    if r(f).bars[k].dying == f.tick {
        rm(f).tally[i][T_BARS_DESTROYED] += 1; // its hit took the barricade down
    }
    rm(f).hack[i].next = f.tick + 4;
}

/// A catapult fire's task (runWorldTask(catapultBurnTicks)): at its end, broken if it burns then (doused and set alight
/// again since, the first fire's task still finds it burning, as the engine's checks the loc).
pub(crate) fn burn_pulse(f: &mut Fight, t: usize, end: i32) -> bool {
    if f.tick < end {
        return true;
    }
    let g = rm(f);
    if g.catapult_fire[t] == 0 {
        return false;
    }
    (g.catapult_fire[t], g.catapult_broken[t]) = (0, true);
    let by = g.fire_by[t] as usize;
    g.tally[by][T_CATAPULTS] += 1;
    reground(f);
    false
}

/// A barricade fire's task (runWorldTask(barricadeBurnTicks)): at its end the barricade gone if it burns then.
pub(crate) fn bar_burn_pulse(f: &mut Fight, k: usize, id: u32, end: i32) -> bool {
    if f.tick < end {
        return true;
    }
    let b = r(f).bars.get(k).copied();
    if b.is_some_and(|b| b.id == id && !b.gone && b.fire) {
        let g = rm(f);
        g.bars[k].gone = true;
        g.tally[g.bars[k].lit_by as usize][T_BARS_DESTROYED] += 1;
        sync_bars(f);
    }
    false
}

/// Castle.aim: the pad's step nearest a tile (CastleWarsCatapult.target's inverse).
fn aim(t: usize, o: (i32, i32)) -> (i32, i32) {
    if t == SARA {
        ((o.0 - 2369 + 1).div_euclid(2).clamp(0, PAD), (o.1 - 3073 + 1).div_euclid(2).clamp(0, PAD))
    } else {
        ((2430 - o.0 + 1).div_euclid(2).clamp(0, PAD), (3134 - o.1 + 1).div_euclid(2).clamp(0, PAD))
    }
}

/// CastleWarsCatapult.fire: the rock lands a tile or none short of the aimed tile each way (the player's rolls), after
/// (60 + 5 x its distance) / 30 ticks.
fn fire(f: &mut Fight, i: usize, x: i32, y: i32) {
    let t = team(i);
    let at = if t == SARA { (2369 + 2 * x, 3073 + 2 * y) } else { (2430 - 2 * x, 3134 - 2 * y) };
    let dx = -1 + f.r.random(2);
    let dy = -1 + f.r.random(2);
    let land = (at.0 + dx, at.1 + dy);
    let speed = 60 + euclid(CATAPULT[t], land) as i32 * 5;
    let k = {
        let g = rm(f);
        g.rocks.push(((speed / 30).max(1), land, i as u8));
        g.rocks.len() - 1
    };
    f.q.push(Pulse::CwRock(k as u8));
}

/// The rock's runWorldTask: where it lands, everyone in the game on the ground within a tile (by chunk, then each chunk's
/// players in order) is hit for 8 to 23 (the firer's rolls), friend or foe.
pub(crate) fn rock_pulse(f: &mut Fight, k: usize) -> bool {
    let g = rm(f);
    if k >= g.rocks.len() {
        return false; // fired in a game that has since restarted (cw_restart builds a new Game; its rocks start empty)
    }
    g.rocks[k].0 -= 1;
    if g.rocks[k].0 > 0 {
        return true;
    }
    let (_, land, _) = g.rocks[k];
    let n = f.p.len();
    let mut hit = Vec::new();
    for cx in (land.0 >> 3) - 1..=(land.0 >> 3) + 1 {
        for cy in (land.1 >> 3) - 1..=(land.1 >> 3) + 1 {
            let mut here: Vec<usize> = (0..n).filter(|&j| (f.p[j].x >> 3, f.p[j].y >> 3) == (cx, cy)).collect();
            here.sort_by_key(|&j| f.p[j].chunk_seq);
            hit.extend(here.into_iter().filter(|&j| cheb((f.p[j].x, f.p[j].y), land) <= 1 && r(f).playing[j]));
        }
    }
    for v in hit {
        let dmg = 8 + f.r.random(16);
        if !dead(f, v) {
            f.impact_manual(v, dmg);
        }
    }
    false
}

/// Castle.climbNear: the ladder or trapdoor within a tile on its floor, the nearest, the first on a tie.
fn climb_near(f: &Fight, i: usize) -> Option<usize> {
    let l = real(f.p[i].x, f.p[i].y);
    arena().climbs.iter().enumerate().filter(|(_, c)| level(c.0) == level(l) && cheb3(c.0, l) <= 1).min_by_key(|(_, c)| cheb3(c.0, l)).map(|(k, _)| k)
}

/// Castle.rocksNear: the mouth within a tile of whose rocks (2 by 2 from their tile) stand, whole or loosened: the first.
fn rocks_near(f: &Fight, i: usize) -> Option<usize> {
    let l = real(f.p[i].x, f.p[i].y);
    if l.1 <= 9000 {
        return None;
    }
    arena().mouths.iter().enumerate().position(|(k, &m)| (m.0 - 1..=m.0 + 2).contains(&l.0) && (m.1 - 1..=m.1 + 2).contains(&l.1) && r(f).mouths[k] != CLEAR)
}

/// Castle.wallNear: the cave wall within a tile, the nearest, the first on a tie.
fn wall_near(f: &Fight, i: usize) -> Option<usize> {
    let l = real(f.p[i].x, f.p[i].y);
    if l.1 <= 9000 {
        return None;
    }
    arena().walls.iter().enumerate().filter(|(_, &w)| cheb3(w, l) <= 1).min_by_key(|(_, &w)| cheb3(w, l)).map(|(k, _)| k)
}

/// CastleWarsListeners.collapse's mouth: the one nearest the wall (the first on a tie).
fn mouth_of(wall: usize) -> usize {
    let w = arena().walls[wall];
    let d = |m: Loc| euclid((m.0, m.1), (w.0, w.1));
    (0..4).fold(0, |b, k| if d(arena().mouths[k]) < d(arena().mouths[b]) { k } else { b })
}

/// Castle.pickaxeOk: 2 mine the rocks within a tile, 3 collapse the cave wall within a tile (its mouth not blocked; a
/// pickaxe or an explosive potion), 1 take a pickaxe, 0 nothing.
fn pickaxe_ok(f: &Fight, i: usize) -> i32 {
    let p = &f.p[i];
    let pick = p.count(PICKAXE) > 0;
    if pick && rocks_near(f, i).is_some() {
        return 2;
    }
    if let Some(w) = wall_near(f, i) {
        if (pick || p.count(POTION) > 0) && r(f).mouths[mouth_of(w)] != WHOLE {
            return 3;
        }
    }
    if !pick && p.free_slots() > 0 && supply_near(real(p.x, p.y), team(i), PICKAXE) {
        return 1;
    }
    0
}

/// A mouth's rocks set (a mine, a potion, a collapse, the arena's reset): its ground with them.
fn set_rocks(f: &mut Fight, k: usize, state: u8) {
    rm(f).mouths[k] = state;
    reground(f);
}

/// The collapse's runTask (a pulse of the player's own: a walk, an attack or a click of another pulse stops it): its
/// mouth's rocks down, and whoever in the game stands there killed.
pub(crate) fn collapse_pulse(f: &mut Fight, i: usize, gen: u32) -> bool {
    let (g0, k, left) = r(f).collapse[i];
    if g0 != gen || f.p[i].current != 3 {
        return false;
    }
    if left > 1 {
        rm(f).collapse[i].2 -= 1;
        return true;
    }
    f.p[i].current = 0;
    let k = k as usize;
    if r(f).mouths[k] == WHOLE {
        return false;
    }
    set_rocks(f, k, WHOLE);
    let at = kernel(arena().mouths[k]);
    let mut under: Vec<usize> = (0..f.p.len()).filter(|&j| (f.p[j].x, f.p[j].y) == at && r(f).playing[j]).collect();
    under.sort_by_key(|&j| f.p[j].chunk_seq);
    for v in under {
        if !dead(f, v) {
            let hp = f.p[v].hp;
            f.impact_manual(v, hp);
            if DRILLS[r(f).drill as usize] == "collapse" && team(v) != team(i) {
                rm(f).goals[team(i)] += 1; // R21's collapse drill: an enemy killed under the rocks
                rm(f).tally[i][T_COLLAPSES] += 1;
            }
        }
    }
    false
}

/// CombatPulse.setCombatFlags after side i's swing: its victim's own pulse (a collapse) cleared.
pub(crate) fn flags(f: &mut Fight, i: usize) {
    let (v, tick) = (f.target(i), f.tick);
    if f.p[v].current == 3 {
        f.p[v].clear_pulse(tick);
    }
}

fn supply_near(l: Loc, t: usize, item: i32) -> bool {
    l.2 == 0 && arena().tables[t].iter().any(|&(it, at)| it == item && at.2 == 0 && cheb((at.0, at.1), (l.0, l.1)) <= REACH)
}

/// The queued scripts at the player's tick's start (ScriptProcessor.preMovement): a door Attack's hit every four ticks
/// (1 to 10 + Strength / 5 from the player's rolls) until the door breaks open; a click, a walk or an attack on the
/// player took it off the queue.
pub(crate) fn scripts(f: &mut Fight, i: usize) {
    mine(f, i);
    bash(f, i);
    hack(f, i);
}

/// A Mine's run (CastleWarsListeners.mineRocks): gone with its rocks (changed since its click), from its third run a roll
/// in 100 under 20 + the pickaxe's tier x 10 + Mining / 4 that clears them, else again 4 ticks on.
fn mine(f: &mut Fight, i: usize) {
    let m = r(f).mine[i];
    if m.site < 0 {
        return;
    }
    if m.weak != f.p[i].weak {
        rm(f).mine[i].site = -1;
        return;
    }
    if m.next > f.tick {
        return;
    }
    let k = m.site as usize;
    if r(f).mouths[k] != m.state {
        rm(f).mine[i].site = -1;
        return;
    }
    let (tier, mining) = arena().pickaxe;
    if m.stage >= 2 && f.r.random(100) < 20 + tier * 10 + mining / 4 {
        rm(f).mine[i].site = -1;
        set_rocks(f, k, CLEAR);
        return;
    }
    let tick = f.tick;
    let g = rm(f);
    g.mine[i].stage += 1;
    g.mine[i].next = tick + 4;
}

fn bash(f: &mut Fight, i: usize) {
    let b = r(f).bash[i];
    if b.door < 0 {
        return;
    }
    if b.weak != f.p[i].weak {
        rm(f).bash[i].door = -1;
        return;
    }
    if b.next > f.tick {
        return;
    }
    let t = b.door as usize;
    if r(f).doors >> t & 1 != 0 {
        rm(f).bash[i].door = -1; // the door is not the one it attacked any more
        return;
    }
    let hit = 1 + f.r.random(9 + f.p[i].fixed[STR] / 5);
    let tick = f.tick;
    let g = rm(f);
    g.door_hp[t] -= hit;
    g.bash[i].stage += 1;
    if g.door_hp[t] <= 0 {
        g.tally[i][T_DOORS] += 1;
        g.bash[i].door = -1;
        handle_door(f, t);
        return;
    }
    g.bash[i].next = tick + 4;
}

/// Castle.doorNear: the door within a tile (a large door's team, a side door's team + 2), or -1.
fn door_near(f: &Fight, i: usize) -> i32 {
    let l = real(f.p[i].x, f.p[i].y);
    if l.2 != 0 {
        return -1;
    }
    for t in 0..2 {
        if DOORS[t].iter().any(|&d| cheb(d, (l.0, l.1)) <= 1) && r(f).door_hp[t] > 0 {
            return t as i32;
        }
        if cheb(SIDE[t], (l.0, l.1)) <= 1 && (r(f).doors >> (2 + t) & 1 == 0 || team(i) == t) {
            return 2 + t as i32;
        }
    }
    -1
}

fn bandage_ok(f: &Fight, i: usize) -> i32 {
    let (p, t) = (&f.p[i], team(i));
    let l = real(p.x, p.y);
    if in_room(t, l) && cheb((l.0, l.1), TABLE[t]) <= 2 {
        return (p.free_slots() > 0) as i32;
    }
    if p.count(BANDAGES) > 0 && (p.hp < p.fixed[HP] || p.run_energy < 100.0) { 2 } else { 0 }
}

fn set_doors(f: &mut Fight, doors: u8) {
    let g = rm(f);
    g.doors = doors;
    reground(f);
}

/// A large door's Open (both leaves, restored 500 ticks on) or Close (both back, the restore stopped); a broken one
/// neither (the listener's Open and Close).
fn large_door(f: &mut Fight, t: usize) {
    if r(f).door_hp[t] <= 0 {
        return;
    }
    handle_door(f, t);
}

/// DoorActionHandler.handleDoor on a large door.
fn handle_door(f: &mut Fight, t: usize) {
    let d = r(f).doors;
    if d >> t & 1 == 0 {
        set_doors(f, d | 1 << t);
        let g = rm(f);
        g.door_gen[t] = g.door_gen[t].wrapping_add(1);
        g.door_left[t] = DOOR_TICKS;
        let gen = g.door_gen[t];
        f.q.push(Pulse::CwDoor(t as u8, gen));
    } else {
        set_doors(f, d & !(1 << t));
        let g = rm(f);
        g.door_gen[t] = g.door_gen[t].wrapping_add(1);
    }
}

/// A side door's Unlock (its team opens it; the enemy picks the lock, 30% and half its Thieving) or Lock (its team).
fn side_door(f: &mut Fight, i: usize, t: usize) {
    let d = r(f).doors;
    if d >> (2 + t) & 1 == 0 {
        if team(i) != t && f.r.random(100) >= 30 + f.p[i].dynamic_thieving() / 2 {
            return;
        }
        set_doors(f, d | 1 << (2 + t));
        return;
    }
    if team(i) == t {
        set_doors(f, d & !(1 << (2 + t)));
    }
}

impl Fighter {
    /// getStatLevel(THIEVING): a duel kit's 1.
    fn dynamic_thieving(&self) -> i32 {
        1
    }
}

// ---- the castles' ways (Castle.area, Castle.route) ----

/// (castle, floor) with floor 4 a respawn room, (-1, 0) the field, None off the arena.
fn area(l: Loc) -> Option<(i32, i32)> {
    if l.1 > 9000 || !in_arena(l) {
        return None;
    }
    for t in 0..2 {
        if in_room(t, l) {
            return Some((t as i32, 4));
        }
        if l.2 > 0 && (l.0 >= 2400) == (t == SARA) {
            return Some((t as i32, l.2));
        }
        let inner = if t == SARA { (2414..=2431).contains(&l.0) && (3072..=3088).contains(&l.1) } else { (2368..=2385).contains(&l.0) && (3119..=3135).contains(&l.1) };
        if l.2 == 0 && inner {
            return Some((t as i32, 0));
        }
    }
    Some((-1, 0))
}

/// Castle.Stair.front on the ground now (ClimbActionHandler.getDestination): the first candidate a teleport may land on
/// with its way out open, else the stair's own tile.
fn front(g: &Ground, t: usize, k: usize) -> Loc {
    let a = arena();
    open_of(g, &a.fronts[t][k]).unwrap_or(a.stairs[t][k].at)
}
/// Where the stair lands now (climbLadder): its other end's first open candidate, or none (the climb leads nowhere); a
/// special ladder's fixed landing, or a tile beside it ([beside]).
fn landing(g: &Ground, t: usize, k: usize) -> Option<Loc> {
    let a = arena();
    if a.lands[t][k].is_empty() {
        return Some(beside(g, a.stairs[t][k].dest));
    }
    // the top floor's trapdoor has no ladder right under it: with the nearest one's landings blocked (a standard on them)
    // the climb takes the next nearest's (ClimbActionHandler.findLadder)
    open_of(g, &a.lands[t][k]).or_else(|| (k == 5).then_some([(2429, 3075, 2), (2370, 3132, 2)][t]).filter(|&l| permitted(g, l)))
}
/// ClimbActionHandler.landing: the tile itself, or where it is blocked (a standard dropped on it, a barricade) the first
/// open one beside it, north, east, south, west; with none the tile.
fn beside(g: &Ground, to: Loc) -> Loc {
    if permitted(g, to) {
        return to;
    }
    let sides = [(0, 1, 0x12c0120), (1, 0, 0x12c0180), (0, -1, 0x12c0102), (-1, 0, 0x12c0108)].map(|(dx, dy, way)| ((to.0 + dx, to.1 + dy, to.2), way));
    open_of(g, &sides).unwrap_or(to)
}
fn open_of(g: &Ground, candidates: &[(Loc, i32)]) -> Option<Loc> {
    candidates.iter().find(|&&(l, mask)| { let (x, y) = kernel(l); permitted(g, l) && g.clip(x, y) & mask == 0 }).map(|c| c.0)
}

#[derive(Clone, Copy, Debug)]
enum Hop {
    Walk(Loc),
    Climb(Option<Loc>),
    Pass(Loc, i32),
    Open(usize),
}

fn route(g: &Ground, doors: u8, from: Loc, to: Loc) -> Option<Hop> {
    let a = area(from)?;
    let bb = area(to)?;
    if a == bb {
        return Some(Hop::Walk(to));
    }
    let (c, z) = a;
    if c >= 0 {
        let t = c as usize;
        if z == 4 {
            let bs = &arena().barriers[t];
            let (at, rot) = if cheb3(bs[1].0, from) < cheb3(bs[0].0, from) { bs[1] } else { bs[0] };
            return Some(if from == at { Hop::Pass(at, rot) } else { Hop::Walk(at) });
        }
        let stair = if bb.0 == c && (1..=3).contains(&bb.1) && bb.1 > z {
            Some(2 * z as usize)
        } else if bb.0 == c && bb.1 == 4 && z == 0 {
            Some(0)
        } else if z > 0 && !(bb.0 == c && bb.1 == 4 && z == 1) {
            Some(2 * z as usize - 1)
        } else {
            None
        };
        if let Some(k) = stair {
            let front = front(g, t, k);
            return Some(if from == front { Hop::Climb(landing(g, t, k)) } else { Hop::Walk(front) });
        }
        if z == 4 || (bb.0 == c && bb.1 == 4) {
            return None;
        }
        return Some(door(doors, t, from, true));
    }
    Some(door(doors, bb.0 as usize, from, false))
}

fn door(doors: u8, t: usize, from: Loc, out: bool) -> Hop {
    let (inner, outer) = ((DOORS[t][0].0, DOORS[t][0].1, 0), (OUTSIDE[t].0, OUTSIDE[t].1, 0));
    if doors >> t & 1 != 0 {
        return Hop::Walk(if out { outer } else { inner });
    }
    if DOORS[t].iter().any(|&d| cheb(d, (from.0, from.1)) <= 1) {
        return Hop::Open(t);
    }
    Hop::Walk(if out { inner } else { outer })
}

/// DoorActionHandler.getEndLocation for a barrier.
fn end_of(from: Loc, at: Loc, rot: i32) -> Loc {
    match rot {
        0 if from.0 >= at.0 => (at.0 - 1, at.1, at.2),
        1 if from.1 <= at.1 => (at.0, at.1 + 1, at.2),
        2 if from.0 <= at.0 => (at.0 + 1, at.1, at.2),
        3 if from.1 >= at.1 => (at.0, at.1 - 1, at.2),
        _ => at,
    }
}

impl Fight {
    fn cr(&self) -> &Game {
        r(self)
    }
    fn at3(&self, i: usize) -> Loc {
        real(self.p[i].x, self.p[i].y)
    }
    fn cw_dying(&self, i: usize) -> bool {
        dead(self, i) || self.p[i].hp <= 0
    }
    fn cw_locked(&self, i: usize) -> bool {
        self.cr().lock[i] > self.tick || dead(self, i) // a death locks too (DeathTask.start: lock(50))
    }
    /// Castle.live: the game running, in it, not dying, not locked.
    fn cw_live(&self, i: usize) -> bool {
        let g = self.cr();
        !g.over && g.running && g.playing[i] && !self.cw_dying(i) && !self.cw_locked(i)
    }
    fn enemy(&self, i: usize, j: usize) -> bool {
        self.cr().playing[j] && team(j) != team(i)
    }
    fn on_floor(&self, i: usize, j: usize) -> bool {
        level(self.at3(i)) == level(self.at3(j))
    }
    /// Castle.sees: seat i's view holds j (super::sight).
    fn sees(&self, i: usize, j: usize) -> bool {
        super::sight::sees(self, i, j)
    }
    fn carrying(&self, i: usize) -> Option<usize> {
        (0..2).find(|&t| self.cr().carrier[t] == i as i8)
    }
    /// Castle.flagAt.
    fn flag_at(&self, t: usize) -> Loc {
        let g = self.cr();
        match g.flag[t] {
            Flag::Safe => stand(t),
            Flag::Dropped => g.dropped[t],
            Flag::Taken => if g.carrier[t] >= 0 { self.at3(g.carrier[t] as usize) } else { stand(t) },
        }
    }
    /// Castle.flagFor: where seat i knows team t's standard to be: where it is, or, while a carrier it does not see
    /// holds it, the stand that carrier takes it to.
    fn flag_for(&self, i: usize, t: usize) -> Loc {
        let c = self.cr().carrier[t];
        if self.cr().flag[t] == Flag::Taken && c >= 0 && c as usize != i && !self.sees(i, c as usize) {
            return stand(1 - t);
        }
        self.flag_at(t)
    }
    /// Castle.goal: where a go of walk option w heads for.
    fn goal(&self, i: usize, w: i32) -> Option<Loc> {
        let t = team(i);
        match w {
            11 => Some(if self.carrying(i) == Some(1 - t) { stand(t) } else { self.flag_for(i, 1 - t) }),
            12 => Some(stand(t)),
            13 => Some(self.flag_for(i, t)),
            14 => Some((MIDDLE.0, MIDDLE.1, 0)),
            15 => Some((SUPPLIES[t].0, SUPPLIES[t].1, 0)),
            16 => Some(if self.p[i].count(ROPE) > 0 {
                let me = self.at3(i);
                arena().battlements.iter().filter(|b| b.0 == 1 - t).min_by_key(|b| cheb((b.1, b.2), (me.0, me.1))).map_or((OUTSIDE[1 - t].0, OUTSIDE[1 - t].1, 0), |b| (b.1, b.2, 0))
            } else {
                (OUTSIDE[1 - t].0, OUTSIDE[1 - t].1, 0)
            }),
            17 => Some((DOORS[t][0].0, DOORS[t][0].1, 0)),
            18 => Some(if (self.p[i].count(POTION) > 0 || self.p[i].count(TINDERBOX) > 0) && self.p[i].count(ROCK) == 0 { (CATAPULT[1 - t].0, CATAPULT[1 - t].1, 0) } else { (CATAPULT[t].0, CATAPULT[t].1, 0) }),
            _ => None,
        }
    }
    fn cw_leg(&self, i: usize, to: (i32, i32), sign: i32) -> (i32, i32) {
        let p = (self.p[i].x, self.p[i].y);
        let (dx, dy) = ((to.0 - p.0) * sign, (to.1 - p.1) * sign);
        let d = dx.abs().max(dy.abs());
        if d <= LEG {
            return (p.0 + dx, p.1 + dy);
        }
        (p.0 + round(dx as f64 * LEG as f64 / d as f64), p.1 + round(dy as f64 * LEG as f64 / d as f64))
    }
    fn cw_refocus(&mut self, i: usize, o: usize) {
        if self.foe(i) == o {
            return;
        }
        let (food, combo, doses, weapon) = { let q = &self.p[o]; let ob = &q.build; (q.count(ob.food), q.count(ob.combo), q.all_doses(ob), q.weapon()) };
        let p = &mut self.p[i];
        p.foe = o as u8;
        p.last_opp = (food + combo, doses, weapon);
        (p.opp_food, p.opp_combo, p.opp_doses) = (food, combo, doses);
    }
    fn cw_attacking_on(&self, o: usize, v: usize) -> bool {
        self.p[o].attacking() && self.target(o) == v
    }

    /// Castle.masks for side i.
    pub fn cw_masks(&self, i: usize, out: &mut [i8]) {
        if !self.cr().playing[i] {
            let mut k = 0;
            for &n in HEADS.iter() {
                for j in 0..n {
                    out[k] = (j == 0) as i8;
                    k += 1;
                }
            }
            return;
        }
        let live = self.cw_live(i);
        let o = self.foe(i);
        let fight = live && self.carrying(i).is_none() && self.sees(i, o) && self.cr().playing[o] && !self.cw_dying(o);
        let mut m = [0i8; super::MASKS];
        self.masks(i, &mut m);
        let mut k = 0;
        let mut put = |v: bool| {
            out[k] = v as i8;
            k += 1;
        };
        let h = &super::HEAD_AT;
        for (at, n) in [(h[0], 4usize), (h[1], 6), (h[2], 3)] {
            for j in 0..n {
                put(if fight { if at == 0 && j == 0 { true } else { m[at + j] != 0 } } else { j == 0 });
            }
        }
        for (at, n) in [(h[3], 7usize), (h[4], 2), (h[5], 2), (h[8], 5)] {
            for j in 0..n {
                put(if live { m[at + j] != 0 } else { j == 0 });
            }
        }
        let walk = live && self.p[i].frozen_ticks(self.tick) == 0;
        let near = walk && self.sees(i, o);
        put(true);
        for _ in 0..8 {
            put(walk);
        }
        put(near);
        put(near);
        let doors = self.cr().doors;
        for w in 11..=18 {
            put(walk && self.goal(i, w).and_then(|g| route(self.ground.unwrap(), doors, self.at3(i), g)).is_some());
        }
        put(true);
        let shown = self.cr().shown[i];
        for s in 0..SLOTS {
            let j = shown[s] as usize;
            put(live && j < self.p.len() && self.enemy(i, j) && !self.cw_dying(j));
        }
        put(true);
        put(live && standard(self, i) > 0);
        put(live && bandage_ok(self, i) > 0);
        put(live && door_near(self, i) >= 0);
        put(live && break_ok(self, i));
        put(live && toolkit_ok(self, i) > 0);
        put(live && rock_ok(self, i) > 0);
        put(live && potion_ok(self, i) > 0);
        put(live && rope_ok(self, i) > 0);
        put(live && barricade_ok(self, i) > 0);
        put(live && climb_near(self, i).is_some());
        put(live && pickaxe_ok(self, i) > 0);
        put(live && tinder_ok(self, i) > 0);
        put(live && bucket_ok(self, i) > 0);
        put(live && mate(self, i).is_some());
        // the standard dropped; shut in the carrying drills (open, it taught a carrier only to drop it at once)
        put(live && self.carrying(i).is_some() && !CARRIES.contains(&DRILLS[self.cr().drill as usize]));
        put(live && self.p[i].count(POTION) > 0);
        put(live && stone_to(self, i).is_some());
        put(live && floor_item(self, i).is_some());
        put(live && enemy_bar_near(self, i).is_some());
    }

    /// Castle.act for side i: one integer a head.
    pub fn cw_act(&mut self, i: usize, a: &[i32]) {
        if !self.cw_live(i) {
            return;
        }
        let tick = self.tick;
        // a fight across floors breaks off
        let v = self.target(i);
        if self.p[i].attacking() && !self.on_floor(i, v) {
            self.p[i].stop_combat(tick);
        }
        let t = a[8];
        if (1..=SLOTS as i32).contains(&t) {
            let j = self.cr().shown[i][t as usize - 1] as usize;
            if j < self.p.len() && self.enemy(i, j) && !self.cw_dying(j) {
                self.cw_refocus(i, j);
            }
        }
        let tm = team(i);
        let mut climbed = false;
        match a[9] {
            1 => match standard(self, i) {
                1 => {
                    if hold_flag(self, i, 1 - tm) {
                        rm(self).flag[1 - tm] = Flag::Taken;
                        reground(self);
                    }
                    rm(self).took[i] += 1;
                    rm(self).tally[i][T_TOOK] += 1;
                }
                2 => {
                    let g = rm(self);
                    g.carrier[1 - tm] = -1;
                    g.score[tm] += 1;
                    g.captured[i] += 1;
                    g.tally[i][T_CAPTURES] += 1;
                    let p = &mut self.p[i];
                    if p.equip[3].n > 0 && p.equip[3].id == BANNER[1 - tm] {
                        p.equip[3] = Slot::default();
                        p.worn_changed(true);
                    }
                    return_flag(self, 1 - tm);
                }
                3 => {
                    let l = self.at3(i);
                    for ft in 0..2 {
                        let g = self.cr();
                        if g.flag[ft] != Flag::Dropped || g.dropped[ft].2 != l.2 || cheb3(g.dropped[ft], l) > 1 {
                            continue;
                        }
                        if team(i) == ft && in_castle(ft, g.dropped[ft]) {
                            return_flag(self, ft);
                        } else if hold_flag(self, i, ft) {
                            let g = rm(self);
                            (g.flag[ft], g.dropped_left[ft]) = (Flag::Taken, 0);
                            reground(self);
                        }
                        break;
                    }
                }
                _ => {}
            },
            2 => match bandage_ok(self, i) {
                1 => {
                    let n = self.p[i].free_slots().min(4);
                    for _ in 0..n {
                        self.p[i].add(BANDAGES, 1, None);
                    }
                }
                2 => {
                    let p = &mut self.p[i];
                    p.hp = (p.hp + (p.fixed[HP] / 10).max(1)).min(p.fixed[HP]).max(p.hp);
                    p.poison = 0;
                    p.run_energy = (p.run_energy + 30.0).min(100.0);
                    if let Some(s) = p.slot_of(BANDAGES) {
                        p.put(s, Slot::default());
                    }
                    rm(self).tally[i][T_BANDAGES] += 1;
                }
                _ => {}
            },
            3 => match door_near(self, i) {
                d @ 0..=1 => large_door(self, d as usize),
                d @ 2..=3 => side_door(self, i, d as usize - 2),
                _ => {}
            },
            // a click: the weak scripts it had queued go (InteractionListeners.run)
            4 => {
                if break_ok(self, i) {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    let weak = p.weak;
                    rm(self).bash[i] = Bash { door: (1 - tm) as i8, weak, next: tick + 1, stage: 0 };
                }
            }
            5 => match toolkit_ok(self, i) {
                2 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(TOOLKIT) {
                        p.put(s, Slot::default());
                    }
                    rm(self).door_hp[tm] = DOOR_HP;
                    rm(self).tally[i][T_REPAIRS] += 1;
                }
                3 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(TOOLKIT) {
                        p.put(s, Slot::default());
                    }
                    rm(self).catapult_broken[tm] = false;
                    rm(self).tally[i][T_REPAIRS] += 1;
                }
                1 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.add(TOOLKIT, 1, None);
                }
                _ => {}
            },
            6 => match rock_ok(self, i) {
                2 => {
                    let o = self.foe(i);
                    let (x, y) = aim(tm, (self.p[o].x, real(self.p[o].x, self.p[o].y).1));
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(ROCK) {
                        p.put(s, Slot::default());
                    }
                    fire(self, i, x, y);
                    rm(self).tally[i][T_ROCKS] += 1;
                }
                1 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.add(ROCK, 1, None);
                }
                _ => {}
            },
            8 => match rope_ok(self, i) {
                3 => {
                    // climbRope: a tile over the wall (the rope's direction's opposite, turned), to the ground
                    let (x, y, _) = self.at3(i);
                    let k = battlement_at((x, y, 0)).unwrap();
                    let (dx, dy) = [(0, 1), (1, 0), (0, -1), (-1, 0)][arena().battlements[k].3 as usize & 3];
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    land(p, (x - dy, y + dx, 0));
                }
                2 => {
                    let k = battlement_at(self.at3(i)).unwrap();
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(ROPE) {
                        p.put(s, Slot::default());
                    }
                    rm(self).rope_left[k] = ROPE_TICKS;
                    self.q.push(Pulse::CwRope(k as u8));
                }
                1 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.add(ROPE, 1, None);
                }
                _ => {}
            },
            9 => match barricade_ok(self, i) {
                2 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(BARRICADE) {
                        p.put(s, Slot::default());
                    }
                    let at = (self.p[i].x, self.p[i].y);
                    let hp = arena().barricade.0;
                    let g = rm(self);
                    g.gen = g.gen.wrapping_add(1);
                    let id = g.gen;
                    g.bars.push(Bar { team: tm as u8, at, hp, dying: -1, gone: false, fire: false, id, lit_by: 0 });
                    g.tally[i][T_BARRICADES] += 1;
                    sync_bars(self);
                }
                1 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.add(BARRICADE, 1, None);
                }
                _ => {}
            },
            7 => match potion_ok(self, i) {
                3 => {
                    let k = enemy_bar_near(self, i).unwrap();
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(POTION) {
                        p.put(s, Slot::default());
                    }
                    rm(self).bars[k].gone = true;
                    rm(self).tally[i][T_BARS_DESTROYED] += 1;
                    sync_bars(self);
                }
                2 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(POTION) {
                        p.put(s, Slot::default());
                    }
                    let g = rm(self);
                    (g.catapult_broken[1 - tm], g.catapult_fire[1 - tm]) = (true, 0); // a burning one too: its fire's task finds it broken
                    g.tally[i][T_CATAPULTS] += 1;
                    reground(self);
                }
                4 => {
                    // CastleWarsListeners.explodeRocks: whole rocks loosened, loosened ones cleared
                    let k = rocks_near(self, i).unwrap();
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(POTION) {
                        p.put(s, Slot::default());
                    }
                    let to = if self.cr().mouths[k] == WHOLE { LOOSE } else { CLEAR };
                    set_rocks(self, k, to);
                }
                1 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.add(POTION, 1, None);
                }
                _ => {}
            },
            // a ladder's or trapdoor's climb as the stairs' (ClimbActionHandler.climbLadder: a 2-tick lock, the landing a tick on)
            10 => {
                if let Some(k) = climb_near(self, i) {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if p.running {
                        p.stop_combat(tick);
                    }
                    p.q_reset();
                    let to = arena().climbs[k].1;
                    if permitted(self.ground.unwrap(), to) {
                        let g = rm(self);
                        (g.lock[i], g.climb[i]) = (tick + 2, to);
                        self.q.push(Pulse::CwClimb(i as u8));
                    }
                    climbed = true;
                }
            }
            11 => match pickaxe_ok(self, i) {
                2 => {
                    // mineRocks: a weak queued script, its first run on the tick after the click
                    let k = rocks_near(self, i).unwrap();
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    let weak = p.weak;
                    let state = self.cr().mouths[k];
                    rm(self).mine[i] = Mine { site: k as i8, state, weak, next: tick + 1, stage: 0 };
                }
                3 => {
                    // collapse: the potion spent at once without a pickaxe, then its runTask (PulseManager.run: what the
                    // player was doing stops) lands 1 tick on with the potion, 3 with the pickaxe
                    let k = mouth_of(wall_near(self, i).unwrap());
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    let explosive = p.count(PICKAXE) == 0;
                    if explosive {
                        if let Some(s) = p.slot_of(POTION) {
                            p.put(s, Slot::default());
                        }
                    }
                    p.clear_pulse(tick);
                    p.current = 3;
                    let g = rm(self);
                    g.gen = g.gen.wrapping_add(1);
                    g.collapse[i] = (g.gen, k as u8, if explosive { 1 } else { 3 });
                    let gen = g.gen;
                    self.q.push(Pulse::CwCollapse(i as u8, gen));
                }
                1 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.add(PICKAXE, 1, None);
                }
                _ => {}
            },
            // a tinderbox (CastleWarsListeners.burnCatapult, burnBarricade): the fire's task on the world's pulses
            12 => match tinder_ok(self, i) {
                2 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    rm(self).catapult_fire[1 - tm] = 1;
                    rm(self).fire_by[1 - tm] = i as u8;
                    self.q.push(Pulse::CwBurn((1 - tm) as u8, tick + CATAPULT_BURN - 1)); // its Pulse(n) runs first in this tick's pulses
                    reground(self);
                }
                3 => {
                    let k = bar_near(self, i, false, false).unwrap();
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    let b = &mut rm(self).bars[k];
                    b.fire = true;
                    b.lit_by = i as u8;
                    let id = b.id;
                    self.q.push(Pulse::CwBarBurn(k as u16, id, tick + BARRICADE_BURN - 1));
                }
                _ => {}
            },
            // a bucket (douseCatapult, douseBarricade: the bucket emptied in its slot; fillBucket: filled, a tick's lock)
            13 => match bucket_ok(self, i) {
                k @ 2..=3 => {
                    let bar = if k == 3 { bar_near(self, i, true, true) } else { None };
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    let s = p.slot_of(WATER).unwrap();
                    p.put(s, Slot { id: BUCKET, n: 1 });
                    let g = rm(self);
                    match bar {
                        Some(b) => g.bars[b].fire = false,
                        None => {
                            g.catapult_fire[tm] = 0;
                            reground(self);
                        }
                    }
                }
                4 => {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    let s = p.slot_of(BUCKET).unwrap();
                    p.put(s, Slot { id: WATER, n: 1 });
                    rm(self).lock[i] = tick + 1;
                }
                _ => {}
            },
            // a bandage used on a teammate (CastleWarsListeners.bandage)
            14 => {
                if let Some(j) = mate(self, i) {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if let Some(s) = p.slot_of(BANDAGES) {
                        p.put(s, Slot::default());
                    }
                    let q = &mut self.p[j];
                    q.hp = (q.hp + (q.fixed[HP] / 10).max(1)).min(q.fixed[HP]).max(q.hp);
                    q.poison = 0;
                    q.run_energy = (q.run_energy + 30.0).min(100.0);
                    rm(self).tally[i][T_BANDAGES] += 1;
                }
            }
            // the standard taken off (its onUnequip: CastleWarsGame.dropFlag where it stands)
            15 => {
                if let Some(t) = self.carrying(i) {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    drop_flag(self, i, t, false);
                }
            }
            // a stepping stone's Jump-to (CastleWarsListeners.jumpStone: a forced walk a tick on, the landing its distance's
            // ticks later, locked and taking no hit till then)
            17 => {
                if let Some((k, to)) = stone_to(self, i) {
                    let from = self.at3(i);
                    let d = euclid((from.0, from.1), (to.0, to.1)).ceil() as i32;
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    if p.running {
                        p.stop_combat(tick);
                    }
                    p.q_reset();
                    // forceWalk's Pulse(1) starts the walk in this tick's pulses, which lands its distance's ticks on (its stop unlocks)
                    let end = kernel(to);
                    p.forced_to(end.0, end.1);
                    let land = tick + d;
                    let g = rm(self);
                    (g.lock[i], g.pass[i], g.shield[i]) = (land + 1, (to, land), g.shield[i].max(tick + 1 + d));
                    g.stone_dir[i] = k;
                    climbed = true;
                }
            }
            // a floor spawn picked up (PickupHandler.take: its respawn's pulse begun)
            18 => {
                if let Some(k) = floor_item(self, i) {
                    let (id, _, ticks) = arena().spawns[k];
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.add(id, 1, None);
                    rm(self).taken[k] = tick + ticks - 1;
                    self.q.push(Pulse::CwSpawn(k as u8, tick + ticks - 1));
                }
            }
            // an Attack on the enemy barricade within a tile: the large door's machinery (a weak queued script, its first hit the
            // tick after the click)
            19 => {
                if let Some(k) = enemy_bar_near(self, i) {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    let weak = p.weak;
                    let id = r(self).bars[k].id;
                    rm(self).hack[i] = Hack { bar: k as i16, id, weak, next: tick + 1 };
                }
            }
            // an explosive potion dropped (CastleWarsListeners.dropPotion): 15 at most on itself, every barricade within a tile gone
            16 => {
                if let Some(s) = self.p[i].slot_of(POTION) {
                    let p = &mut self.p[i];
                    p.weak = p.weak.wrapping_add(1);
                    p.put(s, Slot::default());
                    let hp = self.p[i].hp;
                    self.impact_manual(i, DROP_HIT.min(hp));
                    let me = (self.p[i].x, self.p[i].y);
                    let mut any = false;
                    let g = rm(self);
                    for b in g.bars.iter_mut().filter(|b| !b.gone && cheb(b.at, me) <= 1) {
                        b.gone = true;
                        any = true;
                        if b.team as usize != tm {
                            g.tally[i][T_BARS_DESTROYED] += 1;
                        }
                    }
                    if any {
                        sync_bars(self);
                    }
                }
            }
            _ => {}
        }
        let o = self.foe(i);
        let w = a[7];
        if (w == 11 || w == 12) && self.carrying(i) == Some(1 - team(i)) {
            rm(self).homeward[i] = true;
        } else if w == 11 && a[0] == 0 && self.carrying(i).is_none() && self.cr().roles[i] <= 0
            && self.goal(i, 11).is_some_and(|g| { let me = self.at3(i); g.2 != me.2 || cheb3(g, me) > 1 }) {
            rm(self).raiding[i] = true; // a runner's (role 0) walk, not a chase under an attack, nor standing by their standard
        }
        let mut to = None;
        let mut moved = climbed;
        if self.p[i].frozen_ticks(tick) == 0 && !climbed {
            match w {
                1..=8 => to = Some((self.p[i].x + DIRS[w as usize - 1].0, self.p[i].y + DIRS[w as usize - 1].1)),
                9 if self.sees(i, o) => to = Some(self.cw_leg(i, (self.p[o].x, self.p[o].y), 1)),
                10 if self.sees(i, o) => to = Some(self.cw_leg(i, (self.p[o].x, self.p[o].y), -1)),
                11..=18 => {
                    let doors = self.cr().doors;
                    match self.goal(i, w).and_then(|g| route(self.ground.unwrap(), doors, self.at3(i), g)) {
                        Some(Hop::Walk(l)) => to = Some(kernel(l)),
                        Some(Hop::Climb(dest)) => {
                            let p = &mut self.p[i];
                            if p.running {
                                p.stop_combat(tick);
                            }
                            p.q_reset();
                            // standards dropped on every landing block it: the climb leads nowhere (ClimbActionHandler.getDestination)
                            if let Some(dest) = dest {
                                let g = rm(self);
                                (g.lock[i], g.climb[i]) = (tick + 2, dest);
                                self.q.push(Pulse::CwClimb(i as u8));
                            }
                            moved = true;
                        }
                        Some(Hop::Pass(at, rot)) => {
                            let from = self.at3(i);
                            let p = &mut self.p[i];
                            if p.running {
                                p.stop_combat(tick);
                            }
                            p.q_reset();
                            let g = rm(self);
                            g.lock[i] = tick + PASS_LOCK;
                            g.forced[i].push((end_of(from, at, rot), tick + PASS_LAND));
                            moved = true;
                        }
                        Some(Hop::Open(t)) => large_door(self, t),
                        None => {}
                    }
                }
                _ => {}
            }
        }
        let fight = self.carrying(i).is_none() && self.sees(i, o) && !moved;
        let macro_act = if fight { [a[0], a[1], a[2], a[3], a[4], a[5], 0, 0, a[6], 0] } else { [0, 0, 0, a[3], a[4], a[5], 0, 0, a[6], 0] };
        self.act_walk(i, &macro_act, to);
    }

    /// Castle.arrays: side i's row (duel_macro's against its focus, the castlewars entry, the privileged block) and masks.
    pub fn cw_observe(&mut self, i: usize, step_ticks: i32, row: &mut [f32], mask: &mut [i8]) {
        if !self.cr().playing[i] {
            row.fill(0.0);
            self.cw_masks(i, mask);
            return;
        }
        self.derived();
        self.observe(i, step_ticks, &mut row[..super::ROW]);
        row.copy_within(super::BUILD_AT..super::ROW, MACRO + COLS + PLAYERS); // the build entry and the privileged block last
        row[MACRO + COLS..MACRO + COLS + PLAYERS].fill(0.0);
        row[MACRO + COLS + PLAYERS + crate::build::HEAL] = b(self.p[i].count(BANDAGES) > 0) as f32;
        let f = self.foe(i);
        // the walk's end as the engine measures it, its floor aside (a queue's last point from before a climb)
        let (me, last) = (self.at3(i), self.p[i].q_last().map(|s| real(s.x, s.y)));
        row[384 + 52] = (last.map_or(0, |l| cheb((me.0, me.1), (l.0, l.1))).min(7) as f64 / 7.0) as f32;
        if !self.sees(i, f) {
            row[OPPONENT.0..OPPONENT.1].fill(0.0);
            row[FIGHT.0..FIGHT.1].fill(0.0);
            row[EVENTS..EVENTS + 3].fill(0.0); // the opponent ate, drank, switched
            row[MACRO + COLS + PLAYERS..][crate::build::STYLES].fill(0.0);
        }
        let (n, me, tick) = (self.p.len(), self.at3(i), self.tick);
        let t = team(i);
        let g = self.cr();
        let rel = |l: Loc| [(l.0 - me.0) as f64 / SPAN, (flat_y(l) - flat_y(me)) as f64 / SPAN, (level(l) - level(me)) as f64 / 3.0];
        let state = |s: Flag| [b(s == Flag::Safe), b(s == Flag::Taken), b(s == Flag::Dropped)];
        let carrying = self.carrying(i);
        let attackers = (0..n).filter(|&j| j != i && self.enemy(i, j) && self.sees(i, j) && self.cw_attacking_on(j, i)).count();
        // where each standard is: its stand, where it lies, its carrier (none while the carrier is out of its view)
        let flag = |t: usize| match g.flag[t] {
            Flag::Taken if g.carrier[t] >= 0 && g.carrier[t] as usize != i && !self.sees(i, g.carrier[t] as usize) => None,
            _ => Some(self.flag_at(t)),
        };
        let (own, theirs) = (flag(t), flag(1 - t));
        let mut v: Vec<f64> = Vec::with_capacity(GLOBAL);
        // the clock as the team overlay's minutes (varp 380, rounded up) of the game's twenty
        let minutes = (g.ticks_left.max(0) + MINUTE - 1) / MINUTE;
        v.extend([b(t == ZAM), b(in_room(t, me)), b(self.cw_dying(i)), minutes as f64 / 20.0, g.score[t] as f64 / 5.0, g.score[1 - t] as f64 / 5.0]);
        v.extend(state(g.flag[t]));
        v.extend(state(g.flag[1 - t]));
        v.extend([b(carrying == Some(1 - t)), b(carrying == Some(t)), (me.0 - MIDDLE.0) as f64 / SPAN, (flat_y(me) - MIDDLE.1) as f64 / SPAN, level(me) as f64 / 3.0,
            b(in_castle(t, me)), b(in_castle(1 - t, me))]);
        v.extend(own.map_or([0.0; 3], rel));
        v.extend(theirs.map_or([0.0; 3], rel));
        v.extend([b(self.cw_locked(i)), b(g.doors >> t & 1 != 0), b(g.doors >> (1 - t) & 1 != 0), b(g.doors >> (2 + t) & 1 != 0), b(g.doors >> (3 - t) & 1 != 0),
            attackers as f64 / ATTACKERS, b(self.sees(i, f)), self.p[i].count(BANDAGES) as f64 / 10.0]);
        v.extend([b(g.door_hp[t] <= 0), b(g.door_hp[1 - t] <= 0), self.p[i].count(TOOLKIT) as f64,
            self.p[i].count(ROCK) as f64, self.p[i].count(POTION) as f64, b(g.catapult_broken[t]), b(g.catapult_broken[1 - t]),
            self.p[i].count(ROPE) as f64, b(battlement_at(self.at3(i)).is_some_and(|k| g.rope_left[k] > 0)),
            self.p[i].count(BARRICADE) as f64, b(enemy_bar_near(self, i).is_some())]);
        let mk = (self.p[i].x, self.p[i].y);
        let near = g.bars.iter().enumerate().filter(|(k, b)| !b.gone && b.team as usize == 1 - t && level(real(b.at.0, b.at.1)) == level(me) && seen_bar(g, i, *k)).min_by_key(|(_, b)| cheb(b.at, mk));
        v.extend(near.map_or([0.0, 0.0], |(_, b)| [(b.at.0 - mk.0) as f64 / SPAN, (b.at.1 - mk.1) as f64 / SPAN]));
        // the tunnels: pickaxes carried, in them, each mouth's rocks, the nearest ladder or trapdoor on its floor
        v.extend([self.p[i].count(PICKAXE) as f64, b(me.1 > 9000)]);
        v.extend(g.mouths.iter().map(|&m| [1.0, 0.5, 0.0][m as usize]));
        let climb = arena().climbs.iter().filter(|c| level(c.0) == level(me)).min_by_key(|c| cheb3(c.0, me));
        v.extend(climb.map_or([0.0, 0.0], |c| [(c.0 .0 - me.0) as f64 / SPAN, (c.0 .1 - me.1) as f64 / SPAN]));
        // the fires, the tools carried, the nearest stepping stone on its floor
        let p = &self.p[i];
        v.extend([b(g.catapult_fire[t] > 0), b(g.catapult_fire[1 - t] > 0), p.count(TINDERBOX) as f64, p.count(WATER) as f64, p.count(BUCKET) as f64]);
        let stone = CROSSINGS.iter().flat_map(|c| c.iter()).filter(|_| level(me) == 0).min_by_key(|s| cheb(**s, (me.0, me.1)));
        v.extend(stone.map_or([0.0, 0.0], |s| [(s.0 - me.0) as f64 / SPAN, (s.1 - me.1) as f64 / SPAN]));
        // R21: its role's token
        let mut tok = [0.0; ROLE_COLS];
        roles().token(g.roles[i], &mut tok);
        v.extend(tok);
        for (k, x) in v.iter().enumerate() {
            row[MACRO + k] = *x as f32;
        }
        let shown = nearest(self, i);
        for s in 0..SLOTS {
            let at = MACRO + GLOBAL + s * SLOT;
            let j = shown[s] as usize;
            let c = &mut row[at..at + SLOT];
            c.fill(0.0);
            if j >= n {
                continue;
            }
            c[0] = 1.0;
            if !g.playing[j] {
                continue;
            }
            let o = &self.p[j];
            let them = self.at3(j);
            let style = o.wstyle as usize;
            let rl = rel(them);
            let cols = [1.0, b(team(j) == t), b(j == f), rl[0], rl[1], rl[2], if level(them) == level(me) { cheb3(them, me) as f64 / SPAN } else { 1.0 },
                o.hp as f64 / o.fixed[HP].max(1) as f64, b(o.praying(PROTECT[0])), b(o.praying(PROTECT[1])), b(o.praying(PROTECT[2])),
                b(style == 0), b(style == 1), b(style == 2), b(self.cw_attacking_on(j, i)), b(self.carrying(j).is_some()), b(self.cw_dying(j)),
                b(o.frozen_ticks(tick) > 0), crate::bounty::combat_level(&o.fixed) as f64 / 126.0];
            for (k, x) in cols.iter().enumerate() {
                c[k] = *x as f32;
            }
            let c = &mut row[MACRO + COLS + PLAYER * s..][..PLAYER];
            if team(j) == t {
                c[..MATE].copy_from_slice(&crate::build::mate(self.styles_of(j), &o.fixed));
                (c[MATE], c[MATE + 1]) = (b(self.spells(j).1) as f32, b(o.count(BANDAGES) > 0) as f32);
            } else {
                for k in 0..SHOWN {
                    c[k] = (o.shown >> k & 1) as f32;
                }
            }
        }
        rm(self).shown[i] = shown;
        self.cw_masks(i, mask);
    }

    /// CastleWarsGame.startGame after the waiting rooms' areaEnter: every seat in its team's set in its colours, then
    /// each to its respawn room, Saradomin's set first (each team's in seat order), drawn from the game's generator.
    fn cw_start(&mut self) {
        let (n, gt) = (self.p.len(), self.cr().game_ticks);
        let door_gen = self.cr().door_gen;
        let pulses = self.cr().gen; // the barricades' ids run on from game to game
        let mut g = Game::new(n, gt);
        self.sight.clear(); // a new game's views start empty (Castle.start's)
        g.gen = pulses;
        (g.roles, g.draw_roles, g.roster, g.drill) = (self.cr().roles, self.cr().draw_roles, self.cr().roster, self.cr().drill);
        g.door_gen = door_gen; // the doors shut (CastleWarsGame.reset's resetScenery); a restore still queued knows its opening is over
        g.running = true;
        g.ticks_left = gt;
        self.cw = Some(Box::new(g));
        sync_bars(self); // CastleWarsGame.resetArena: the barricades cleared
        self.ground = Some(ground(0));
        for i in 0..n {
            let t = team(i);
            rm(self).playing[i] = true;
            let p = &mut self.p[i];
            p.run = true;
            p.equip[1] = Slot { id: CLOAK[t], n: 1 };
            if p.equip[0].n == 0 {
                p.equip[0] = Slot { id: HOOD[t], n: 1 };
            }
            p.worn_changed(false);
        }
        for t in 0..2 {
            for i in (0..n).filter(|&i| team(i) == t) {
                let l = walkable(self, ROOM[t], 1);
                land(&mut self.p[i], l);
            }
        }
        if self.cr().drill > 0 {
            self.cw_drill_start();
        }
    }

    /// Team t's seat in `role` (ROLES' name; the team's first seat where none has it, none taken twice).
    fn drill_seat(&self, t: usize, role: &str, taken: &[usize]) -> usize {
        let k = roles().index(role).map_or(-2, |k| k as i8);
        let mine: Vec<usize> = (0..self.p.len()).filter(|&i| team(i) == t && !taken.contains(&i)).collect();
        mine.iter().copied().find(|&i| self.cr().roles[i] == k).unwrap_or(mine[0])
    }

    /// A tile a teleport may land on nearest `at` (within 4), on its floor.
    fn drill_tile(&self, at: Loc) -> Loc {
        let g = self.ground.unwrap();
        for r in 0..=4 {
            for dx in -r..=r {
                for dy in -r..=r {
                    let l = (at.0 + dx, at.1 + dy, at.2);
                    if (dx.abs() == r || dy.abs() == r) && permitted(g, l) {
                        return l;
                    }
                }
            }
        }
        at
    }

    /// R21: a role drill's start (DRILLS), once the game has begun and everyone is bound for its respawn room.
    fn cw_drill_start(&mut self) {
        let d = self.cr().drill as usize;
        rm(self).ticks_left = DRILL_TICKS[d];
        match DRILLS[d] {
            "carry" | "home" | "field" | "take" | "raid" | "go" => {
                // one team's runner (drawn each game) with the enemy's standard, its own standard at home: a capture needs
                // the carrier's own standard safe, so with both taken neither team could score. carry: by
                // the enemy's stand; home: by its own; field: on its way home, where the freeze drill's runners start; take:
                // by the enemy's stand, its standard still there; raid and go: outside the enemy's large door and its own,
                // nothing in hand
                let t = rm(self).roster.next_int(2) as usize;
                let i = self.drill_seat(t, "runner", &[]);
                let field = [(2406, 3098), (2393, 3109)][t];
                let at = self.drill_tile(match DRILLS[d] {
                    "home" => stand(t),
                    "field" => (field.0, field.1, 0),
                    "raid" => (OUTSIDE[1 - t].0, OUTSIDE[1 - t].1, 0),
                    "go" => (OUTSIDE[t].0, OUTSIDE[t].1, 0),
                    _ => (stand(1 - t).0 + if t == SARA { 1 } else { -1 }, stand(1 - t).1, 3),
                });
                land(&mut self.p[i], at);
                if !matches!(DRILLS[d], "take" | "raid" | "go") && hold_flag(self, i, 1 - t) {
                    rm(self).flag[1 - t] = Flag::Taken;
                }
            }
            "freeze" => {
                // each runner toward home in the field with the enemy's standard, an enemy freezer six tiles behind it
                let spots = [((2406, 3098), (2400, 3098)), ((2393, 3109), (2399, 3109))];
                for t in 0..2 {
                    let r = self.drill_seat(t, "runner", &[]);
                    let z = self.drill_seat(1 - t, "freezer", &[]);
                    let (a, b) = (self.drill_tile((spots[t].0 .0, spots[t].0 .1, 0)), self.drill_tile((spots[t].1 .0, spots[t].1 .1, 0)));
                    land(&mut self.p[r], a);
                    land(&mut self.p[z], b);
                    if hold_flag(self, r, 1 - t) {
                        rm(self).flag[1 - t] = Flag::Taken;
                    }
                }
            }
            "stairs" => {
                // each castle's large door open, its defender at the stairs up from floor 1 with five barricades, an enemy
                // runner inside the door
                let open = (0..2).fold(self.cr().doors, |m, t| m | 1 << t);
                set_doors(self, open);
                for t in 0..2 {
                    let dfd = self.drill_seat(t, "defender", &[]);
                    let r = self.drill_seat(1 - t, "runner", &[]);
                    let front = front(self.ground.unwrap(), t, 2);
                    land(&mut self.p[dfd], front);
                    for _ in 0..5 {
                        let p = &mut self.p[dfd];
                        if p.free_slots() == 0 {
                            let food = p.build.food; // a defender fills up on barricades: a shark makes room
                            if let Some(s) = p.slot_of(food) {
                                p.put(s, Slot::default());
                            }
                        }
                        p.add(BARRICADE, 1, None);
                    }
                    let inside = self.drill_tile((DOORS[t][0].0, DOORS[t][0].1, 0));
                    land(&mut self.p[r], inside);
                }
            }
            "collapse" => {
                // each team's tunneller by a cave wall with a pickaxe and a potion, the wall's mouth cleared, an enemy runner
                // with the tunneller's standard on the mouth
                let walls = [0, (0..arena().walls.len()).find(|&w| mouth_of(w) != mouth_of(0)).unwrap_or(0)];
                for t in 0..2 {
                    let k = self.drill_seat(t, "tunneler", &[]);
                    let r = self.drill_seat(1 - t, "runner", &[]);
                    let (w, m) = (arena().walls[walls[t]], mouth_of(walls[t]));
                    set_rocks(self, m, CLEAR);
                    let at = self.drill_tile(w);
                    land(&mut self.p[k], at);
                    for id in [PICKAXE, POTION] {
                        if self.p[k].count(id) == 0 {
                            self.p[k].add(id, 1, None);
                        }
                    }
                    land(&mut self.p[r], arena().mouths[m]);
                    if hold_flag(self, r, t) {
                        rm(self).flag[t] = Flag::Taken;
                    }
                }
            }
            _ => {}
        }
        reground(self);
    }

    /// Env.reset's and restart's kit for every seat (Castle.fixture: the kit in the lobby, its hats and capes left out).
    fn cw_setup(&mut self) {
        let n = self.p.len();
        // R21's rosters: each team's roles drawn from ROLES' mixes (Saradomin's first), each seat its role's kit
        if self.cr().draw_roles {
            for t in 0..2 {
                let seats: Vec<usize> = (0..n).filter(|&i| team(i) == t).collect();
                let drawn = roles().draw(seats.len(), &mut rm(self).roster);
                for (&i, &k) in seats.iter().zip(&drawn) {
                    rm(self).roles[i] = k;
                }
            }
        }
        for i in 0..n {
            let k = self.cr().roles[i];
            if k >= 0 && (self.cr().draw_roles || self.p[i].kit < 0) {
                self.p[i].kit = roles().roles[k as usize].kit;
            }
        }
        for i in 0..n {
            self.mixed_setup(i, kernel((LOBBY.0 + (i % 5) as i32, LOBBY.1 + (i / 5) as i32, 0)), usize::MAX);
            let p = &mut self.p[i];
            for s in [0, 1] {
                p.equip[s] = Slot::default();
            }
            let kept: Vec<Slot> = p.inv.iter().copied().filter(|s| s.n > 0 && !matches!(it(s.id).slot, 0 | 1)).collect();
            for s in 0..28 {
                p.put(s, Slot::default());
            }
            for (s, x) in kept.into_iter().enumerate() {
                p.put(s, x);
            }
            // Castle.kit: its sets without the hats and capes left out, so a switch wears the rest under the team's hood and cloak
            for s in p.build.sets.iter_mut() {
                let kept: Vec<i32> = s.iter().copied().filter(|&id| id != 0 && !matches!(it(id).slot, 0 | 1)).collect();
                *s = [0; 12];
                s[..kept.len()].copy_from_slice(&kept);
            }
            p.lay = super::space::Layout::of(&p.build);
            p.worn_changed(true);
            let f = first(i, n) as u8;
            (p.foe, p.target, p.watch_v) = (f, f, f);
        }
    }

    fn cw_first(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..self.p.len() {
            (self.p[i].ev_dealt, self.p[i].ev_taken, self.p[i].credit, self.p[i].landed) = (0, 0, 0, 0);
            self.cw_observe(i, 0, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
            outs[i].info[4] = 0.0;
        }
    }

    /// env_reset: every seat's character new, its fixture's two ticks, the game begun.
    /// R21's roles for every seat before the reset (kept over its games): each seat's role (ROLES' index, -1 none), or
    /// each game's rosters drawn from the role table's mixes by the kernel's own generator seeded with `seed`. A seat with
    /// a role and no kit fixed takes its role's (a drawn roster's always).
    pub fn cw_roles(&mut self, roles: &[i8], draw: bool, seed: i64) {
        let mut g = Game::new(self.p.len(), 0);
        g.roles[..roles.len()].copy_from_slice(roles);
        (g.draw_roles, g.roster) = (draw, JavaRandom::new(crate::rng::mix(seed)));
        self.cw = Some(Box::new(g));
    }

    /// R21: the role drill (DRILLS' index, 0 the game's own start) every game starts from at its next reset or restart.
    pub fn cw_drill(&mut self, drill: u8) {
        assert!((drill as usize) < DRILLS.len(), "no drill {drill}");
        if self.cw.is_none() {
            self.cw = Some(Box::new(Game::new(self.p.len(), 0)));
        }
        rm(self).drill = drill;
    }

    pub fn cw_reset(&mut self, game_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let mut g = Game::new(self.p.len(), game_ticks);
        if let Some(old) = self.cw.as_deref() {
            (g.roles, g.draw_roles, g.roster, g.drill) = (old.roles, old.draw_roles, old.roster, old.drill);
        }
        self.cw = Some(Box::new(g));
        sync_bars(self);
        self.ground = Some(ground(0));
        let room = (4 * self.p.len()).max(32); // a hit slot a swing in flight, a crowd's
        self.hits.resize(room, Hit::default());
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        self.cw_setup();
        self.world_tick();
        self.world_tick();
        self.begin();
        self.cw_start();
        self.cw_first(0, rows, masks, outs);
    }

    /// env_step's null acts: every seat kitted again in the lobby, the next game started; the step's tick lands them.
    pub fn cw_restart(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..self.p.len() {
            rm(self).playing[i] = false; // Castle.clear
            let tick = self.tick;
            let p = &mut self.p[i];
            if p.running {
                p.stop_combat(tick);
            }
            p.clear_pulse(tick);
            p.q_reset();
        }
        self.cw_setup();
        self.begin();
        self.cw_start();
        self.world_tick();
        arrivals(self);
        self.cw_first(1, rows, masks, outs);
    }

    /// env_step's acts: every seat's acts in seat order, a tick, each step's end, the game's state, what each was paid.
    pub fn cw_step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (n, h) = (self.p.len(), HEADS.len());
        for i in 0..n {
            self.cw_act(i, &acts[i * h..(i + 1) * h]);
        }
        self.world_tick();
        arrivals(self);
        for i in 0..n {
            self.step_end(i);
        }
        for i in 0..n {
            let p = &mut self.p[i];
            p.steps += 1;
            p.ticks += 1;
        }
        let paid = self.cw_update();
        for i in 0..n {
            outs[i] = self.cw_settle(i, paid, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
        }
    }

    /// Castle.update: the score's change, the game's end, a focus out of reach replaced by the nearest enemy on its floor.
    fn cw_update(&mut self) -> [i32; 2] {
        let n = self.p.len();
        // the eval's tally: a seat newly frozen, a freeze to the first enemy attacking it with magic
        for v in 0..n {
            let frozen = self.p[v].frozen_ticks(self.tick) > 0;
            if frozen && !self.cr().was_frozen[v] {
                if let Some(j) = (0..n).find(|&j| team(j) != team(v) && self.cr().playing[j] && self.p[j].attacking() && self.target(j) == v && self.p[j].wstyle == 2) {
                    rm(self).tally[j][T_FREEZES] += 1;
                }
            }
            rm(self).was_frozen[v] = frozen;
        }
        // R21's freeze drill: a standard's carrier frozen pays the other team, once a standard
        if DRILLS[self.cr().drill as usize] == "freeze" {
            for s in 0..2 {
                let c = self.cr().carrier[s];
                if c >= 0 && !self.cr().froze[s] && self.p[c as usize].frozen_ticks(self.tick) > 0 {
                    let g = rm(self);
                    g.froze[s] = true;
                    g.goals[1 - team(c as usize)] += 1;
                }
            }
        }
        let g = rm(self);
        // the score's change, and a drill's goals besides (the carrying drills' goal is the capture, the score's own)
        let paid = [g.score[0] - g.paid[0] + g.goals[0] - g.goals_paid[0], g.score[1] - g.paid[1] + g.goals[1] - g.goals_paid[1]];
        (g.paid, g.goals_paid) = (g.score, g.goals);
        if !g.running {
            g.over = true;
        }
        if g.over {
            return paid;
        }
        for i in 0..n {
            if !self.cr().playing[i] {
                continue;
            }
            let f = self.foe(i);
            if self.cr().playing[f] && !self.cw_dying(f) && self.sees(i, f) {
                continue;
            }
            let me = self.at3(i);
            let near = (0..n).filter(|&j| self.enemy(i, j) && !self.cw_dying(j) && self.sees(i, j)).min_by_key(|&j| (cheb3(self.at3(j), me), j));
            if let Some(j) = near {
                self.cw_refocus(i, j);
            }
        }
        paid
    }

    fn cw_settle(&mut self, i: usize, paid: [i32; 2], row: &mut [f32], mask: &mut [i8]) -> Out {
        self.watch(i);
        let dealt = self.p[i].dealt;
        rm(self).tally[i][T_DEALT] += dealt;
        let t = team(i);
        let mut out = Out::default();
        out.reward = (paid[t] - paid[1 - t]) as f64;
        let g = rm(self);
        let over = g.over;
        out.info[2] = b(over && g.score[t] > g.score[1 - t]) as f32;
        out.info[3] = b(g.died[i]) as f32;
        out.info[4] = g.score[t] as f32;
        out.info[5] = g.score[1 - t] as f32;
        out.info[6] = g.captured[i] as f32;
        out.info[7] = g.took[i] as f32;
        // R21: a drill's goals this game, its own team's and the other's (the carrying drills' its captures)
        let wins = if CARRIES.contains(&DRILLS[g.drill as usize]) { g.score } else { g.goals };
        (out.info[8], out.info[9]) = (wins[t] as f32, wins[1 - t] as f32);
        (out.info[10], out.info[13]) = (b(g.homeward[i]) as f32, b(g.raiding[i]) as f32); // info 12 is the reset step's
        (g.died[i], g.captured[i], g.took[i], g.homeward[i], g.raiding[i]) = (false, 0, 0, false, false);
        let p = &mut self.p[i];
        out.terminated = over;
        out.truncated = !over && p.ticks >= BUDGET;
        p.done = out.terminated || out.truncated;
        out.info[0] = p.dealt as f32;
        out.info[19] = p.landed as f32; // the hitpoints its own hits took (Player.credit)
        out.info[1] = p.taken as f32;
        out.info[11] = p.steps as f32;
        self.cw_observe(i, 1, row, mask);
        out
    }
}

/// CastleWarsGame.endGame: the tickets (2 to the winners, 1 each at a draw), each player out (leave: a standard home,
/// the arena's items gone, the walk out to the lobby), the arena reset (the standards home, the doors shut, the
/// rocks and the large doors whole).
fn end_game(f: &mut Fight) {
    rm(f).running = false;
    if DRILLS[r(f).drill as usize] == "stairs" {
        for t in 0..2 {
            if r(f).flag[t] == Flag::Safe {
                rm(f).goals[t] += 1; // R21's stairs drill: its standard held to the clock's end
            }
        }
    }
    let (s, z) = (r(f).score[SARA], r(f).score[ZAM]);
    for t in 0..2 {
        let (mine, theirs) = if t == SARA { (s, z) } else { (z, s) };
        let tickets = if mine > theirs { 2 } else if mine == theirs { 1 } else { 0 };
        let seats: Vec<usize> = (0..f.p.len()).filter(|&i| team(i) == t && r(f).playing[i]).collect();
        for i in seats {
            if tickets > 0 {
                f.p[i].add(TICKET, tickets, None);
            }
            leave(f, i);
        }
    }
    for t in 0..2 {
        rm(f).carrier[t] = -1;
        return_flag(f, t);
    }
    rm(f).mouths = [WHOLE; 4]; // resetScenery: the rocks back
    rm(f).taken.fill(-1); // the floors' items too
    rm(f).door_hp = [DOOR_HP; 2]; // and the large doors whole (doorHealth cleared)
    set_doors(f, 0);
    rm(f).ticks_left = 500;
}

/// CastleWarsGame.leave: a carried standard home, out of the sets, the arena's items gone, out to the lobby.
fn leave(f: &mut Fight, i: usize) {
    for t in 0..2 {
        if r(f).carrier[t] == i as i8 {
            drop_flag(f, i, t, true);
        }
    }
    rm(f).playing[i] = false;
    let p = &mut f.p[i];
    let mut weapon = false;
    for s in 0..14 {
        if p.equip[s].n > 0 && ARENA_ITEMS.contains(&p.equip[s].id) {
            p.equip[s] = Slot::default();
            weapon |= s == 3;
        }
    }
    for s in 0..28 {
        if p.inv[s].n > 0 && ARENA_ITEMS.contains(&p.inv[s].id) {
            p.put(s, Slot::default());
        }
    }
    if p.equip[0].n > 0 && HOOD.contains(&p.equip[0].id) {
        p.equip[0] = Slot::default();
    }
    p.worn_changed(weapon);
    let l = real(p.x, p.y);
    if in_arena(l) {
        let to = walkable(f, LOBBY_AREA, 0);
        land(&mut f.p[i], to);
    }
}

/// N games stepped together, each of `seats` sides: agent k * seats + i is game k's seat i.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub seats: usize,
    pub threads: usize,
    pub game_ticks: i32,
    pool: Option<Pool>,
}

impl Kernel {
    /// `kits`: a kit for each agent (-1 drawn); `game_ticks`: the game's clock (CastleWarsGame.gameTicks).
    /// `roles` (R21): a role an agent (ROLES' index; -1 a roster drawn for its game each game, every seat of it; -2 none).
    pub fn new(games: usize, seats: usize, seed: i64, kits: &[i8], roles: &[i8], cfg: Cfg, game_ticks: i32, threads: usize) -> Kernel {
        assert!((2..=MAX).contains(&seats) && seats % 2 == 0, "a game is 2 to {MAX} seats, an even number");
        let fights: Vec<Fight> = (0..games).map(|k| {
            let mut f = Fight::new(seed, k as i64, [kits[k * seats], kits[k * seats + 1]], cfg);
            for i in 2..seats {
                f.p.push(Fighter::new(kits[k * seats + i]));
            }
            for (i, p) in f.p.iter_mut().enumerate() {
                p.index = i as u16 + 1;
            }
            let rs = &roles[k * seats..(k + 1) * seats];
            if rs.iter().any(|&r| r > -2) {
                let fixed: Vec<i8> = rs.iter().map(|&r| r.max(-1)).collect();
                f.cw_roles(&fixed, rs.iter().any(|&r| r == -1), seed.wrapping_mul(31).wrapping_add(k as i64));
            }
            f
        }).collect();
        Kernel { fights, seats, threads: threads.max(1), game_ticks, pool: (threads > 1).then(|| Pool::new(threads - 1)) }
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

    /// env_reset: every game's first rows; restore counters as a world's logins leave them.
    pub fn reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (n, s, gt) = ((self.seats * self.fights.len()) as i32, self.seats as i32, self.game_ticks);
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            fight.cw_reset(gt, row, mask, out);
            for (i, p) in fight.p.iter_mut().enumerate() {
                let c = 2 * (n - s * k as i32 - i as i32);
                (p.restore, p.spec_restore) = (c % 101, c % 51);
            }
        });
    }

    /// R21's eval by role: each agent's TALLY this game (its last step's: read it on the step a game ends), its role
    /// (ROLES' index, -1 none) after them; `out` holds agents x (TALLY + 1).
    pub fn tally(&self, out: &mut [i32]) {
        let w = TALLY.len() + 1;
        for (k, f) in self.fights.iter().enumerate() {
            let g = f.cw.as_deref().unwrap();
            for i in 0..self.seats {
                let at = (k * self.seats + i) * w;
                out[at..at + TALLY.len()].copy_from_slice(&g.tally[i]);
                out[at + TALLY.len()] = g.roles[i] as i32;
            }
        }
    }

    /// env_step with ticks 1: `acts` holds ten heads an agent; a game whose first seat's first head is negative starts over.
    pub fn step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let w = self.seats * HEADS.len();
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            let a = &acts[k * w..(k + 1) * w];
            if a[0] < 0 {
                fight.cw_restart(row, mask, out);
            } else {
                fight.cw_step(a, row, mask, out);
            }
        });
    }
}

#[cfg(test)]
mod tests {
    use super::super::{Cfg, Fight, Out};
    use super::*;

    /// A burst thrown at a barricade as a game ends lands in the next one, whose start cleared them all: on nothing.
    #[test]
    fn a_new_games_start_ends_what_was_on_its_way_to_a_barricade() {
        let mut f = Fight::new(1, 0, [0, 0], Cfg { attack_speed: 1.0, ..Cfg::default() });
        let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
        f.cw_reset(50, &mut rows, &mut masks, &mut outs);
        rm(&mut f).bars.push(Bar { team: 0, at: (0, 0), hp: 5, dying: -1, gone: false, fire: false, id: 0, lit_by: 0 });
        bar_hit(&mut f, BAR, 5); // its death waits its ticks
        f.cw_restart(&mut rows, &mut masks, &mut outs);
        bar_hit(&mut f, BAR, 5); // a second caster's, still in the air
        assert!(r(&f).bars.is_empty());
    }
}
