//! Stealing Creation (platform.rl.Sc over content.minigame.stealingcreation.StealingCreationGame) as two teams on one
//! fight: the duel's tick (engine.rs: clicks, swings, walks, prayers) for each side against whichever one it attacks, on
//! an arena generated each game as the engine generates it (StealingCreationLayout: the bag of template pieces shuffled
//! from the game's rolls, each piece's ground and scenery as the catalogue in sc_data.txt shows it), and this module is
//! what the game adds: the clay deposits and their stock, gathering by skill and class (the game's gather pulse and its
//! roll), the kilns, the deposit tables and the scores, the force fields' pass, the fog's rules, the safe bases, the
//! death that drops the clay and wakes in the base (DeathTask, the arena zone's death), the damage points, the clock and
//! the game's end; the `stealingcreation` space's heads, masks and rows; an episode's start, step and end as Env runs
//! them. Tiles count from the arena's corner.
//!
//! Also the game's other acts: the take tables and the team stores behind them, the clay and tool deposits, a fog bank's
//! Enter, the rifts jumped and walls climbed, the altar, barriers built round a ring (their walls in the ground as the
//! engine's pieces flag it), repaired, gone through and attacked, pickpocketing, and the arrows a shot leaves on the
//! ground; the clay familiars (summoned, their clay stored, sent home by scroll or taken back out, their fights).
//!
//! R21's roles (platform.rl.Sc.ROLES, read from sc_data.txt's role, mix and rolekit lines): each seat's skills its own
//! (a role's levels, or one drawn level for every skill), a role token in its row, rosters drawn from the team mixes, the
//! role drills (DRILLS) and each seat's deeds a game (TALLY) for the eval by role.

use super::engine::it;
use super::*;
use crate::build::{MATE, SHOWN};
use crate::path::Ground;
use std::sync::OnceLock;

pub mod scripted;

/// The most players a game takes, StealingCreation.MAX_TEAM (20) a side.
pub const MAX: usize = 40;
pub const TEAM: usize = MAX / 2;
/// The other players a row shows: every other player of a full game, those in its view (super::sight) only.
pub const SLOTS: usize = MAX - 1;
/// The game's twenty minutes in the timer's seconds (Sc.GAME_SECONDS).
const GAME_SECONDS: f64 = 1200.0;
/// Sc.HEADS: go, act, make, fight, target, prayer.
pub const HEADS: [usize; 6] = [24, SUMMON + 5, 27, 3, 1 + SLOTS, 5];
pub const MASKS: usize = 24 + SUMMON + 5 + 27 + 3 + 1 + SLOTS + 5;
/// The self entry: its 56 columns, its clay familiar's 7 (FAM_COLS), the role token.
const GLOBAL: usize = 56 + FAM_COLS + ROLE_COLS;
const FAM_COLS: usize = 7;
const PLACE: usize = 5;
/// The take tables (Sc.TABLES): the clay table's, then StealingCreation.ITEM_TABLES' order (their loc ids run so).
pub const TABLES: usize = 11;
const TABLE_IDS: [i32; TABLES] = [39534, 39535, 39536, 39537, 39538, 39539, 39540, 39541, 39542, 39543, 39544];
/// act's first take table (Sc.TAKE), and its fog bank's Enter (Sc.FOG), the acts after it in order
pub const TAKE: usize = 11;
pub const FOG: usize = TAKE + TABLES;
/// act's clay familiar acts after the pickpocket (Sc.SUMMON): summon, store the clay, its scroll, attack an enemy's
/// familiar, take its load back
pub const SUMMON: usize = FOG + 8;
/// Sc.FAMILIAR_REACH: the most tiles off an enemy's familiar may be for the attack on it
const FAMILIAR_REACH: i32 = 15;
const SITES: usize = 5 * PLACE + 10 + 4 + 5 + 4 + 5 + 7 + TABLES + 2 + 6;
const SLOT: usize = 18;
pub const COLS: usize = GLOBAL + SITES + SLOT * SLOTS;
const PRIV: usize = 2;
/// The player_builds entry, a slot's: a teammate's styles and levels, an opponent's styles as it shows them; an
/// opponent's combat level and overheads, which the players entry leaves out.
const PLAYER: usize = MATE + 4;
pub const ROW: usize = COLS + PLAYER * SLOTS + crate::build::COLS + PRIV;
/// The duel's own width: the hitpoints a row's hits took (its last float) are read for every task.
pub const INFO: usize = super::INFO;
const PAY: f64 = 1000.0;
const SPAN: f64 = 64.0;
/// The game's twenty minutes at 600 ms (GAME_MINUTES * ticksPerMinute).
pub const GAME_TICKS: i32 = 2000;
/// DeathTask's wait: the player's death animation's length in ticks.
pub const DEATH_TICKS: i32 = 4;
/// Sc.LEVELS: the gathering and making skills' one level.
pub const LEVELS: [i32; 5] = [20, 40, 60, 80, 99];
/// Sc.SKILLS: the skills the game reads, a seat's levels in this order.
pub const SKILLS: [&str; 14] = ["mining", "woodcutting", "fishing", "hunter", "smithing", "crafting", "fletching", "cooking", "herblore", "runecrafting",
    "construction", "summoning", "agility", "thieving"];
pub const NSKILLS: usize = SKILLS.len();
const S_SMITHING: usize = 4;
const S_CRAFTING: usize = 5;
const S_FLETCHING: usize = 6;
const S_COOKING: usize = 7;
const S_HERBLORE: usize = 8;
const S_RUNECRAFTING: usize = 9;
const S_CONSTRUCTION: usize = 10;
const S_SUMMONING: usize = 11;
const S_AGILITY: usize = 12;
const S_THIEVING: usize = 13;
/// Each plot's gathering skill (Plot's: rock Mining, pool Fishing, swarm Hunter, tree Woodcutting).
const PLOT_SKILL: [usize; 4] = [0, 2, 3, 1];
/// Each kind's kiln skill (Kind.skill, KINDS' order; the clay's none: 0).
const KIND_SKILL: [usize; 27] = [0, S_SMITHING, S_SMITHING, S_CRAFTING, S_CRAFTING, S_COOKING, S_CONSTRUCTION, S_FLETCHING, S_FLETCHING, S_SMITHING, S_SMITHING,
    S_SMITHING, S_CRAFTING, S_CRAFTING, S_CRAFTING, S_SMITHING, S_SMITHING, S_SMITHING, S_CRAFTING, S_CRAFTING, S_CRAFTING, S_CRAFTING, S_RUNECRAFTING,
    S_RUNECRAFTING, S_HERBLORE, S_SUMMONING, S_SUMMONING];
/// Sc.OUTSIDE (the camp), where a game's players are kitted, absolute.
pub const OUTSIDE: (i32, i32) = (3132, 3633);
/// StealingCreation.CAMP_EXIT, where a game's end puts its players, absolute.
pub const CAMP: (i32, i32) = (3134, 3633);
/// The arena's corner when a reset names none: the golden games' first.
pub const BASE: (i32, i32) = (0, 0);
const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];
const OVERHEADS: [u8; 3] = [P_MAGIC, P_MISSILES, P_MELEE];
/// The spell table's place (engine's spell_def) of crate::data's casts: the Ancient book's eight, then Pvp.MODERN.
const CASTS: usize = 3;
/// Sc.ANCIENT_LEVEL: a player with this Magic is on the Ancient book.
const ANCIENT_LEVEL: i32 = 58;

// ---- the game's items (StealingCreation.Kind) ----

/// A kind: its first id (class 1), the id step a class (0: one id), what a clay makes, stackable.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Kind {
    pub first: i32,
    pub step: i32,
    pub per: i32,
    pub stack: bool,
}
const fn k(first: i32, step: i32, per: i32, stack: bool) -> Kind {
    Kind { first, step, per, stack }
}
pub const CLAY: usize = 0;
pub const PICKAXE: usize = 1;
pub const HATCHET: usize = 2;
pub const HARPOON: usize = 3;
pub const NET: usize = 4;
pub const FOOD: usize = 5;
pub const BARRIER: usize = 6;
pub const BOW: usize = 7;
pub const ARROWS: usize = 8;
pub const SCIMITAR: usize = 9;
pub const DAGGER: usize = 10;
pub const WARHAMMER: usize = 11;
pub const STAFF: usize = 18;
pub const ELEMENTAL: usize = 22;
pub const CATALYTIC: usize = 23;
pub const POTION: usize = 24;
pub const POUCH: usize = 25;
pub const SCROLL: usize = 26;
/// In the enum's order: clay, pickaxe, hatchet, harpoon, net, food, barrier, bow, arrows, scimitar, dagger, warhammer,
/// robe top, robe bottom, hat, platebody, platelegs, helm, staff, leather body, chaps, coif, elemental, catalytic,
/// potion, pouch, scroll.
pub const KINDS: [Kind; 27] = [
    k(14182, 2, 1, false), k(14122, 2, 1, false), k(14132, 2, 1, false), k(14142, 2, 1, false), k(14152, 2, 1, false), k(14162, 2, 1, false),
    k(14172, 2, 1, false), k(14192, 2, 1, false), k(14202, 1, 15, true), k(14287, 2, 1, false), k(14297, 2, 1, false), k(14307, 2, 1, false),
    k(14317, 2, 1, false), k(14327, 2, 1, false), k(14337, 2, 1, false), k(14347, 2, 1, false), k(14357, 2, 1, false), k(14367, 2, 1, false),
    k(14377, 2, 1, false), k(14391, 2, 1, false), k(14401, 2, 1, false), k(14411, 2, 1, false), k(12850, 0, 15, true), k(12851, 0, 15, true),
    k(14215, -2, 1, false), k(14422, 2, 1, false), k(14421, 0, 1, true),
];
/// Sc.MAKES: what make 1..26 shapes.
pub const MAKES: [usize; 26] = [SCIMITAR, WARHAMMER, DAGGER, BOW, ARROWS, STAFF, ELEMENTAL, CATALYTIC, 17, 15, 16, 21, 19, 20, 14, 12, 13, FOOD, POTION, PICKAXE, HATCHET, HARPOON, NET,
    BARRIER, POUCH, SCROLL];
/// StealingCreationGame.TABLE_KINDS by take table: the kinds each holds, in its order.
const TABLE_KINDS: [&[usize]; TABLES] = [&[CLAY], &[BARRIER], &[PICKAXE, HATCHET, HARPOON, NET], &[DAGGER, SCIMITAR, WARHAMMER], &[17, 15, 16], &[BOW, ARROWS],
    &[21, 19, 20], &[STAFF, ELEMENTAL, CATALYTIC], &[14, 12, 13], &[POTION], &[FOOD]];
pub const WEAPONS: [usize; 5] = [SCIMITAR, WARHAMMER, DAGGER, BOW, STAFF];
pub const ARMOUR: [usize; 9] = [17, 15, 16, 21, 19, 20, 14, 12, 13];
/// The tools by Plot's order (rock, pool, swarm, tree).
const PLOT_TOOLS: [usize; 4] = [PICKAXE, HARPOON, NET, HATCHET];

impl Kind {
    pub fn item(&self, c: i32) -> i32 {
        self.first + self.step * (c - 1)
    }
    pub fn made(&self, c: i32) -> i32 {
        if self.step == 0 { self.per * c } else { self.per }
    }
    pub fn class_of(&self, id: i32) -> i32 {
        if self.step == 0 {
            return (id == self.first) as i32;
        }
        let d = id - self.first;
        if d % self.step != 0 {
            return 0;
        }
        let c = d / self.step + 1;
        if (1..=5).contains(&c) { c } else { 0 }
    }
}
/// Kind.of: the first kind (in the enum's order) the id is, and its class (a table over the game's ids, made once).
pub fn kind_of(id: i32) -> Option<(usize, i32)> {
    const LO: i32 = 12850;
    const HI: i32 = 14431;
    static T: OnceLock<Vec<i16>> = OnceLock::new();
    if !(LO..=HI).contains(&id) {
        return None;
    }
    let t = T.get_or_init(|| (LO..=HI).map(|id| KINDS.iter().enumerate().find_map(|(k, d)| { let c = d.class_of(id); (c > 0).then_some((k * 8) as i16 + c as i16) }).unwrap_or(-1)).collect());
    let v = t[(id - LO) as usize];
    (v >= 0).then(|| ((v / 8) as usize, (v % 8) as i32))
}
/// StealingCreation.levelFor.
pub fn level_for(c: i32) -> i32 {
    if c <= 1 { 1 } else { 20 * (c - 1) }
}
/// What `n` of a kind at a class pays to deposit (StealingCreationGame.worth).
fn worth(kind: usize, c: i32, n: i32) -> i32 {
    (if kind == CLAY { 15 } else { 30 }) * c * n / (if KINDS[kind].stack { KINDS[kind].per } else { 1 })
}

/// A team store's count of the item up by n (StealingCreationGame.deposit's merge).
fn store_add(g: &mut Game, t: usize, id: i32, n: i32) {
    match g.stores[t].iter_mut().find(|x| x.0 == id) {
        Some(x) => x.1 += n,
        None => g.stores[t].push((id, n)),
    }
}

/// RandomFunction.getSkillSuccessChance (the success dial at 1): a percentage.
fn skill_chance(low: f64, high: f64, level: i32) -> f64 {
    let value = ((low * ((99 - level) as f64 / 98.0)).floor() + (high * ((level - 1) as f64 / 98.0)).floor() + 1.0) as i32;
    ((value as f64 / 256.0).max(0.0)).min(1.0) * 100.0
}

// ---- the arena: the catalogue's pieces ----

/// A piece of scenery as the catalogue lists it, from its piece's chunk corner.
#[derive(Clone, Copy, Debug)]
pub struct Obj {
    pub id: i32,
    pub x: i32,
    pub y: i32,
    pub kind: i32,
    pub rot: i32,
    pub sx: i32,
    pub sy: i32,
}

/// A piece's ground window: its chunk and the ring of tiles about it (a wall on a chunk's edge flags the tile across).
const W: usize = 10;

/// A template piece as the catalogue shows it: its ground over its chunk and the tiles about it, its scenery.
pub struct Piece {
    pub clip: Vec<i32>,
    pub pclip: Vec<i32>,
    pub objs: Vec<Obj>,
}

pub struct Catalogue {
    /// by template chunk (tx * 8 + ty); 64 a red base (blue's turned half round)
    pub pieces: Vec<Option<Piece>>,
    /// the clay items' tradeability (sct lines): an untradeable drop stays its looter's
    pub tradeable: Vec<bool>,
    /// each barrier piece's flags as a wall of its type and rotation (bm lines): (id, type, rotation) -> (dx, dy, clip, projectile)
    pub masks: std::collections::HashMap<(i32, i32, i32), Vec<(i32, i32, i32, i32)>>,
}

const FOG_LOC: i32 = 44200;
const FOG_SIZE: i32 = 4;
const KILN: i32 = 39546;
const ALTAR: i32 = 39547;
/// StealingCreationObstacles: a rift (jumped at 40 Agility, its forceMove 60 cycles) and the walls (climbed at 60, 45 cycles)
const RIFT: i32 = 39602;
const WALLS: [i32; 3] = [39611, 39612, 39613];
/// StealingCreationBarriers: a ring's bases (the corner, the two door halves), the pillars (four damage states a class), the doors
const CORNER: i32 = 39615;
const DOOR_A: i32 = 39616;
const DOOR_B: i32 = 39617;
const PILLAR: i32 = 39619;
const BLUE_DOOR: i32 = 39649;
const RED_DOOR: i32 = 39659;
const DEPOSIT_TABLE: i32 = 39533;
const FRAGMENTS: i32 = 39548;
const BLUE_FIELDS: [i32; 4] = [39495, 39497, 42210, 42211];
const RED_FIELDS: [i32; 4] = [39499, 39501, 42212, 42213];
/// Plot's full ids by its order (rock, pool, swarm, tree): the first four classes 2..5, the second four again.
const PLOTS: [[i32; 8]; 4] = [
    [39550, 39551, 39552, 39553, 39554, 39555, 39556, 39557],
    [39565, 39564, 39563, 39562, 39569, 39568, 39567, 39566],
    [39577, 39576, 39575, 39574, 39581, 39580, 39579, 39578],
    [39589, 39588, 39587, 39586, 39593, 39592, 39591, 39590],
];
/// Plot.emptyOf by its order (rock, pool, swarm, tree): the spent form of the full ids' place modulo four.
const EMPTIES: [[i32; 4]; 4] = [[39558, 39559, 39560, 39561], [39570, 39571, 39572, 39573], [39582, 39583, 39584, 39585], [39594, 39595, 39596, 39597]];
const FRAGMENTS_EMPTY: i32 = 39549;
/// The spent form of a deposit object (StealingCreationGame.take's swap).
fn empty_of(id: i32) -> i32 {
    if id == FRAGMENTS {
        return FRAGMENTS_EMPTY;
    }
    PLOTS.iter().enumerate().find_map(|(k, ids)| ids.iter().position(|&x| x == id).map(|i| EMPTIES[k][i % 4])).unwrap()
}
/// A deposit object's plot (0 rock, 1 pool, 2 swarm, 3 tree; 4 the fragments) and clay class.
pub fn deposit(id: i32) -> Option<(usize, i32)> {
    if id == FRAGMENTS {
        return Some((4, 1));
    }
    PLOTS.iter().enumerate().find_map(|(k, ids)| ids.iter().position(|&x| x == id).map(|i| (k, i as i32 % 4 + 2)))
}

pub fn catalogue() -> &'static Catalogue {
    static C: OnceLock<Catalogue> = OnceLock::new();
    C.get_or_init(|| parse_catalogue(include_str!("../../tests/golden/sc_data.txt")))
}

fn piece_id(t: &str) -> usize {
    let (a, b) = t.split_once(',').unwrap();
    a.parse::<usize>().unwrap() * 8 + b.parse::<usize>().unwrap()
}

pub fn parse_catalogue(text: &str) -> Catalogue {
    let mut c = Catalogue { pieces: (0..65).map(|_| None).collect(), tradeable: vec![true; 20000], masks: std::collections::HashMap::new() };
    let mut plan: Vec<usize> = Vec::new();
    let mut clip = vec![0i32; 128 * 128];
    let mut pclip = vec![0i32; 128 * 128];
    let mut objs: Vec<Obj> = Vec::new();
    // a 9-chunk catalogue arena: blue's base at 0,0, red's (turned half round) at 8,8, a piece on each even cell clear of the edges
    const C: usize = 9;
    const A: i32 = 128;
    let cells: Vec<(usize, usize)> = [(0, 0), (C - 1, C - 1)].into_iter().chain((1..=3).flat_map(|a| (1..=3).map(move |b| (2 * a, 2 * b)))).collect();
    let flush = |plan: &Vec<usize>, clip: &Vec<i32>, pclip: &Vec<i32>, objs: &Vec<Obj>, c: &mut Catalogue| {
        if plan.is_empty() {
            return;
        }
        for &(cx, cy) in &cells {
            let id = plan[cx * C + cy];
            let at = if (cx, cy) == (C - 1, C - 1) { 64 } else { id };
            if id == P_EMPTY || c.pieces[at].is_some() {
                continue;
            }
            let mut p = Piece { clip: vec![0; W * W], pclip: vec![0; W * W], objs: Vec::new() };
            for wx in 0..W as i32 {
                for wy in 0..W as i32 {
                    let (x, y) = (cx as i32 * 8 - 1 + wx, cy as i32 * 8 - 1 + wy);
                    if (0..A).contains(&x) && (0..A).contains(&y) {
                        p.clip[(wx * W as i32 + wy) as usize] = clip[(x * A + y) as usize];
                        p.pclip[(wx * W as i32 + wy) as usize] = pclip[(x * A + y) as usize];
                    }
                }
            }
            for o in objs.iter().filter(|o| o.x >> 3 == cx as i32 && o.y >> 3 == cy as i32) {
                p.objs.push(Obj { x: o.x - cx as i32 * 8, y: o.y - cy as i32 * 8, ..*o });
            }
            c.pieces[at] = Some(p);
        }
    };
    for line in text.lines() {
        let t: Vec<&str> = line.split_whitespace().collect();
        match t.first().copied() {
            Some("catalogue") => {
                flush(&plan, &clip, &pclip, &objs, &mut c);
                plan = t[2..].iter().map(|s| piece_id(s)).collect();
                clip.fill(0);
                pclip.fill(0);
                objs.clear();
            }
            Some("g") if !plan.is_empty() => {
                let n = |k: usize| -> i32 { t[k].parse().unwrap() };
                for y in n(2)..=n(3) {
                    clip[(n(1) * 128 + y) as usize] = u32::from_str_radix(t[4], 16).unwrap() as i32;
                    pclip[(n(1) * 128 + y) as usize] = u32::from_str_radix(t[5], 16).unwrap() as i32;
                }
            }
            Some("o") if !plan.is_empty() => {
                let n = |k: usize| -> i32 { t[k].parse().unwrap() };
                objs.push(Obj { id: n(1), x: n(2), y: n(3), kind: n(4), rot: n(5), sx: n(6), sy: n(7) });
            }
            Some("sct") => c.tradeable[t[1].parse::<usize>().unwrap()] = t[2] == "1",
            Some("bm") => {
                let n = |k: usize| -> i32 { t[k].parse().unwrap() };
                c.masks.entry((n(1), n(2), n(3))).or_default().push((n(4), n(5), u32::from_str_radix(t[6], 16).unwrap() as i32, u32::from_str_radix(t[7], 16).unwrap() as i32));
            }
            _ => {}
        }
    }
    flush(&plan, &clip, &pclip, &objs, &mut c);
    c
}

// ---- the arena as one game builds it (StealingCreationLayout) ----

const P_BASE: usize = 0;
const P_KILN: usize = 2;
const P_ALTAR: usize = 8 + 2;
const P_FOG: usize = 3;
const P_RIFT: usize = 4;
const P_WALL: usize = 8 + 4;
const P_BOULDER: usize = 16 + 4;
const P_EMPTY: usize = 8 + 3;
const P_FRAGMENTS: usize = 6 * 8;
fn p_plot(c: usize, row: usize) -> usize {
    (7 - c) * 8 + row
}

/// java.util.Collections.shuffle on a random-access list.
fn shuffle<T>(v: &mut [T], r: &mut JavaRandom) {
    for i in (2..=v.len()).rev() {
        let j = r.next_int(i as i32) as usize;
        v.swap(i - 1, j);
    }
}

/// StealingCreationLayout.plan for an 8-chunk arena: the fixed cells, the bag of [counts] shuffled into the rest.
/// StealingCreationLayout.sizeFor: chunks a side for a game of `players`, 8 to ten players and a chunk more for each
/// seven or eight after, to 12.
pub fn size_for(players: usize) -> usize {
    ((8.0 + (players as f64 - 10.0) / 7.5 + 0.5).floor() as i64).clamp(8, 12) as usize
}

/// StealingCreationLayout.plan for an arena of `size` chunks a side (x major): the fixed cells, the bag of counts
/// shuffled into the rest.
pub fn plan(r: &mut JavaRandom, size: usize) -> Vec<u8> {
    let (e, c) = (size - 1, size / 2);
    let fixed: [((usize, usize), usize); 10] = [((0, 0), P_BASE), ((0, 1), P_FRAGMENTS), ((1, 1), P_KILN), ((1, 0), P_EMPTY), ((e, e), P_BASE), ((e, e - 1), P_FRAGMENTS),
        ((e - 1, e - 1), P_KILN), ((e - 1, e), P_EMPTY), ((c - 1, c), P_KILN), ((c, c - 1), P_ALTAR)];
    let free = (size * size - fixed.len()) as i32;
    let deposits = free / 3;
    let by: [(usize, i32); 3] = [(5, (deposits / 10).max(1)), (4, (deposits / 5).max(1)), (3, (deposits * 3 / 10).max(1))];
    let c2 = deposits - by.iter().map(|x| x.1).sum::<i32>();
    // a LinkedHashMap: keys in their first insertion's order
    let mut out: Vec<(usize, i32)> = Vec::new();
    let merge = |out: &mut Vec<(usize, i32)>, key: usize, n: i32| match out.iter_mut().find(|e| e.0 == key) { Some(e) => e.1 += n, None => out.push((key, n)) };
    for (clazz, n) in by.iter().copied().chain(std::iter::once((2, c2))) {
        let mut rows = [0usize, 1, 2, 3];
        shuffle(&mut rows, r);
        for i in 0..n as usize {
            merge(&mut out, p_plot(clazz, rows[i % 4]), 1);
        }
    }
    let set = |out: &mut Vec<(usize, i32)>, key: usize, n: i32| match out.iter_mut().find(|e| e.0 == key) { Some(e) => e.1 = n, None => out.push((key, n)) };
    set(&mut out, P_FRAGMENTS, free / 10);
    set(&mut out, P_FOG, size as i32 / 4);
    let obstacles = (free / 25).max(1);
    set(&mut out, P_RIFT, obstacles);
    set(&mut out, P_WALL, obstacles);
    set(&mut out, P_BOULDER, obstacles);
    set(&mut out, P_KILN, (size * size / 48) as i32);
    set(&mut out, P_ALTAR, (size * size / 96) as i32);
    let rest = free - out.iter().map(|e| e.1).sum::<i32>();
    set(&mut out, P_EMPTY, rest);
    let mut bag: Vec<usize> = Vec::new();
    for &(piece, n) in &out {
        for _ in 0..n {
            bag.push(piece);
        }
    }
    shuffle(&mut bag, r);
    let mut grid = vec![0u8; size * size];
    let mut i = 0;
    for x in 0..size {
        for y in 0..size {
            grid[x * size + y] = match fixed.iter().find(|f| f.0 == (x, y)) {
                Some(f) => f.1 as u8,
                None => {
                    i += 1;
                    bag[i - 1] as u8
                }
            };
        }
    }
    grid
}

/// A deposit as the game holds it: its tile and size, its plot and class, the clay left.
#[derive(Clone, Copy, Debug)]
pub struct Dep {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
    pub plot: usize,
    pub class: i32,
    pub stock: i32,
    /// its scenery: id, type, rotation (spent, it becomes its empty form)
    pub id: i32,
    pub kind: i32,
    pub rot: i32,
}

/// A thing of the arena's one stands beside: its tile and size.
#[derive(Clone, Copy, Debug, Default)]
pub struct Spot {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
    pub rot: i32,
}

/// Clay on the ground: GroundItemManager's item, its dropper (a seat), the tick it goes, whether it stays its dropper's.
#[derive(Clone, Copy, Debug)]
pub struct Gi {
    pub id: i32,
    pub n: i32,
    pub x: i32,
    pub y: i32,
    pub by: u8,
    pub decay: i32,
    pub private: bool,
}

/// A rift or wall: its tile and footprint, which it is, and the whole line it belongs to (StealingCreationObstacles.line).
#[derive(Clone, Copy, Debug)]
pub struct Obstacle {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
    pub rift: bool,
    pub line: (i32, i32, i32, i32),
}

/// A barrier ring's base: its tile, id (corner or door half), wall type and rotation.
#[derive(Clone, Copy, Debug)]
pub struct Base {
    pub x: i32,
    pub y: i32,
    pub id: i32,
    pub kind: i32,
    pub rot: i32,
}

/// A barrier standing on a ring (StealingCreationBarriers.Barrier); `serial` tells one barrier from the next on its ring.
#[derive(Clone, Copy, Debug)]
pub struct Barrier {
    pub team: usize,
    pub class: i32,
    pub hp: i32,
    pub state: i32,
    pub repairs: i32,
    pub serial: u32,
}

/// A barrier ring: its chunk's corner, its bases (x, then y), what it guards (the kilns' 5 and the altars' 2, then the
/// deposits whose class counts while they hold clay), the barrier on it.
#[derive(Clone, Debug)]
pub struct Ring {
    pub origin: (i32, i32),
    pub bases: Vec<Base>,
    pub fixed: i32,
    pub deps: Vec<usize>,
    pub bar: Option<Barrier>,
}

impl Ring {
    fn encloses(&self, l: (i32, i32)) -> bool {
        (self.origin.0 + 2..=self.origin.0 + 5).contains(&l.0) && (self.origin.1 + 2..=self.origin.1 + 5).contains(&l.1)
    }
}

/// StealingCreationBarriers.maxHp: forty a class.
fn max_hp(class: i32) -> i32 {
    40 * class
}
/// StealingCreationBarriers.stateOf: the damage state a quarter of the hit points each.
fn state_of(hp: i32, max: i32) -> i32 {
    if hp * 4 > max * 3 { 0 } else if hp * 2 > max { 1 } else if hp * 4 > max { 2 } else { 3 }
}
/// Barrier.idOf: the id a base shows built (a pillar of the class and state, a door of the team and class).
pub(crate) fn built_id(b: &Barrier, base: &Base) -> i32 {
    if base.id == CORNER { PILLAR + 4 * (b.class - 1) + b.state } else { (if b.team == 0 { BLUE_DOOR } else { RED_DOOR }) + 2 * (b.class - 1) + (base.id == DOOR_B) as i32 }
}

/// A seat's clay familiar (StealingCreationFamiliars, ClayFamiliar: a BurdenBeast) beside its side in the fight, the
/// fight's side n + seat: what the NPC keeps that a fighter does not.
#[derive(Clone, Copy, Debug)]
pub struct Fam {
    /// summoned and in the world (until its death's end or the game's dismisses it)
    pub on: bool,
    pub class: i32,
    /// its container (BurdenBeast's), CAPACITY of its class
    pub load: [Slot; 24],
    /// the tick its death began (DeathTask's tick:death), -1 for none
    pub dying: i32,
    /// its place in the world's NPC list (the order NPCs tick in)
    pub seq: u32,
    /// Familiar.ticks; it shows nowhere but its invisible recall (each 25th)
    pub ticks: i32,
    pub invisible: bool,
    /// FamiliarFollow's academy:follow-last and academy:follow-lost
    pub last: Option<(i32, i32)>,
    pub lost: i32,
    /// FamiliarFollow's academy:follow-called: its owner's tile it was last called to
    pub called: Option<(i32, i32)>,
    /// its follow's MovementPulse (Familiar.startFollowing): generation (0 none), previousLoc, interactLocation, a
    /// truncated path, near
    pub follow: u32,
    pub fprev: Option<(i32, i32)>,
    pub finteract: Option<(i32, i32)>,
    pub ftrunc: bool,
    pub fnear: bool,
    /// its ImpactHandler's player log: what each seat landed on it, and the order each first landed (1 the first, 0
    /// none: the log keeps its insertion order, so a tie for the most goes to the first to land)
    pub log: [i32; MAX],
    pub first: [u8; MAX],
    /// Familiar.fracDrain: its owner's Summoning points drained so far, a point taken each time it passes 1
    pub frac: f64,
    /// its SkillRestore timer's ticks since it last healed (every NPC has one: a hitpoint each 101 ticks)
    pub restore: i32,
}
impl Fam {
    const NONE: Fam = Fam { on: false, class: 0, load: [Slot { id: 0, n: 0 }; 24], dying: -1, seq: 0, ticks: 0, invisible: false, last: None, lost: 0, called: None, follow: 0, fprev: None,
        finteract: None, ftrunc: false, fnear: false, log: [0; MAX], first: [0; MAX], frac: 0.0, restore: 0 };
}
/// Familiar.pointsPerTick's points by class: SummoningPouch's SACRED_CLAY_POUCH_1-5, its level less its summon cost and
/// one (1 - 1 + 1, 20 - 3 + 1, ...), spread over ClayFamiliar.LIFETIME (the summon itself costs none: it skips
/// FamiliarManager.summon)
const FAM_DRAIN: [i32; 5] = [1, 18, 36, 54, 72];
/// StealingCreationFamiliars.CAPACITY: what each class's familiar carries.
const FAM_CAPACITY: [usize; 5] = [1, 6, 12, 18, 24];
/// StealingCreationFamiliars.SCROLL, and ClayFamiliar.LIFETIME (Familiar.ticks at a summon)
const FAM_SCROLL: i32 = 14421;
const FAM_LIFETIME: i32 = 3000;
/// Each class's familiar as it fights (its combat form's NPC id) and its death's ticks: sc_data.txt's scfam lines.
pub(crate) fn fam_data() -> &'static [(i32, i32); 5] {
    static T: OnceLock<[(i32, i32); 5]> = OnceLock::new();
    T.get_or_init(|| {
        let mut t = [(0, 0); 5];
        for w in include_str!("../../tests/golden/sc_data.txt").lines().filter(|l| l.starts_with("scfam ")).map(|l| l.split_whitespace().collect::<Vec<_>>()) {
            let c: usize = w[1].parse().unwrap();
            t[c - 1] = (w[2].parse().unwrap(), w[3].parse().unwrap());
            assert_eq!(w[4].parse::<usize>().unwrap(), FAM_CAPACITY[c - 1], "class {c}'s capacity");
        }
        assert!(t.iter().all(|x| x.0 > 0), "sc_data.txt names every class's familiar");
        t
    })
}

/// One game as StealingCreationGame and Sc.Round keep it.
#[derive(Clone, Debug)]
pub struct Game {
    pub n: usize,
    /// chunks a side, and the template piece of each cell (x major)
    pub size: usize,
    pub plan: Vec<u8>,
    pub base: (i32, i32),
    pub ground: Box<Ground>,
    pub deps: Vec<Dep>,
    pub kilns: Vec<Spot>,
    pub tables: [Spot; 2],
    pub fields: [Vec<Spot>; 2],
    pub fogs: Vec<(i32, i32)>,
    /// each base's tiles to wake on, in the set's order (spawnIn's roomy)
    pub roomy: [Vec<(i32, i32)>; 2],
    pub active: bool,
    pub over: bool,
    pub ticks_left: i32,
    pub length: i32,
    pub in_game: [bool; MAX],
    /// each seat's levels in SKILLS' order
    pub levels: [[i32; NSKILLS]; MAX],
    pub scores: [i32; MAX],
    /// each seat's team lead as last paid
    pub scored: [i32; MAX],
    /// each seat's view of the other seats' clay familiars (a bit an owner's seat: super::sight::npc)
    pub fam_sight: [u64; MAX],
    /// ImpactHandler's player log (victim, dealer): what each dealt each since the victim's last death; and the game's damageSeen
    pub log: [[i32; MAX]; MAX],
    pub seen: [[i32; MAX]; MAX],
    /// the dealer of the hit landing now (engine.rs's Hit pulse), for the log
    pub by: Option<u8>,
    /// the tick each one's death began (DeathTask's tick:death), -1 for none; impacts refused until `shield`
    pub dying: [i32; MAX],
    /// whose hit put each one down (the death's killer, its looter), itself when no one's
    pub slain_by: [u8; MAX],
    /// the last tick each one's tile changed (ScriptProcessor.postMovement's movement clock, a tick on for a walk)
    pub moved: [i32; MAX],
    pub shield: [i32; MAX],
    /// its gather pulse: generation, deposit, tool class, its ticks
    pub gather: [(u32, u16, i32, i32); MAX],
    pub gen: u32,
    /// a force field's pass under way: the tick it lands and where; the tick its delay and locks end
    pub pass: [Vec<(i32, (i32, i32))>; MAX],
    pub locked: [i32; MAX],
    pub items: Vec<Gi>,
    /// the tick the clock (Pulse::Sc) last ran
    pub at: i32,
    /// a client cycle's share of this world's tick (cyclesToTicks: ticks = ceil(cycles / this))
    pub cycles: i32,
    /// the rifts and walls, the altars, each base's take tables (Sc.TABLES' order), the barrier rings (in the order their
    /// first bases come, x then y)
    pub obstacles: Vec<Obstacle>,
    pub altars: Vec<Spot>,
    pub takes: [[Option<Spot>; TABLES]; 2],
    pub rings: Vec<Ring>,
    /// the barriers built so far (each one's serial)
    pub built: u32,
    /// each team's store (StealingCreationGame.stores): item, count
    pub stores: [Vec<(i32, i32)>; 2],
    /// the last tick each one is in combat (its combat-time: ten seconds after a swing at it)
    pub combat: [i32; MAX],
    /// its attack on a barrier (StealingCreationBarriers.attack's Pulse(4)): generation, ring, the barrier's serial and repairs, ticks
    pub bash: [(u32, u16, u32, i32, i32); MAX],
    /// R21: each seat's role and the drill, kept from game to game
    pub roster: Roster,
    /// R21's drill goals this game (each team's), what each seat was paid of them (own - other), each seat armed already
    /// (the arm drill's), each team's held ring (the hold drill's)
    pub goals: [i32; 2],
    pub goals_paid: [i32; MAX],
    pub armed: [bool; MAX],
    pub held: [i32; 2],
    /// R21's eval by role: each seat's deeds this game (TALLY's order; its score is read at the tally)
    pub tally: [[i32; TALLY.len()]; MAX],
    /// each seat's clay familiar, and the NPCs made so far (their tick order)
    pub fams: [Fam; MAX],
    pub fam_seq: u32,
    /// each seat's combat-attacker (the side whose swing last flagged it: a player or a familiar), -1 none
    pub attacker: [i16; MAX],
    /// each seat's Summoning points (its dynamic Summoning: a familiar drains them, the altar and a death restore them)
    pub summ: [i32; MAX],
    /// each scripted seat's bot this game (scripted.rs; none for a seat its acts play), and each team's called target
    /// (ScCombat.call: the foe, the tick)
    pub bots: Vec<Option<scripted::ScBot>>,
    pub calls: [Option<(u8, i32)>; 2],
}

/// R21's roles and drill for a fight's seats, kept from game to game: each seat's role (ROLES' index, -1 none), each
/// game's rosters drawn (from `rng`, the kernel's own generator) or fixed, and the drill each game starts from.
#[derive(Clone, Copy, Debug)]
pub struct Roster {
    pub roles: [i8; MAX],
    pub draw: bool,
    pub rng: JavaRandom,
    pub drill: u8,
    /// the seats the kernel plays itself as the live world's bots (scripted.rs), kept from game to game
    pub scripted: [bool; MAX],
}
impl Default for Roster {
    fn default() -> Roster {
        Roster { roles: [-1; MAX], draw: false, rng: JavaRandom::new(0), drill: 0, scripted: [false; MAX] }
    }
}

/// Stealing Creation's role table (platform.rl.Sc.ROLES, as sc_data.txt's role and mix lines have it).
pub fn roles() -> &'static crate::roles::Table {
    static T: OnceLock<crate::roles::Table> = OnceLock::new();
    T.get_or_init(|| crate::roles::Table::read(include_str!("../../tests/golden/sc_data.txt")))
}
/// The role token's columns at the end of the self entry.
pub const ROLE_COLS: usize = 9;
/// Each role's skills' levels (SKILLS' order), by its index in roles(): sc_data.txt's rolekit lines (the kit's name, its
/// combat levels, its skills').
pub fn role_skills() -> &'static Vec<[i32; NSKILLS]> {
    static T: OnceLock<Vec<[i32; NSKILLS]>> = OnceLock::new();
    T.get_or_init(|| {
        let lines: Vec<Vec<&str>> = include_str!("../../tests/golden/sc_data.txt").lines().filter(|l| l.starts_with("rolekit ")).map(|l| l.split_whitespace().collect()).collect();
        roles().roles.iter().map(|r| {
            let w = lines.iter().find(|w| crate::duel::kit_id(w[1]) == r.kit).unwrap_or_else(|| panic!("no rolekit line for role {}", r.name));
            let v: Vec<i32> = w[3].split(',').map(|x| x.parse().unwrap()).collect();
            v.try_into().expect("a rolekit line's skills are SKILLS' fourteen")
        }).collect()
    })
}

/// What each seat did in a game (Kernel::tally; the eval by role reads it): clay gathered (from a deposit), clay
/// deposited at its table, items made at a kiln, kills (an enemy put down by its hit), deaths, damage dealt, barriers
/// built, repairs, enemy barriers broken, pickpockets made, rifts and walls crossed, its score at the read.
pub const TALLY: [&str; 12] = ["gathered", "deposited", "made", "kills", "deaths", "dealt", "barriers", "repairs", "broken", "picked", "crossed", "score"];
const T_GATHERED: usize = 0;
const T_DEPOSITED: usize = 1;
const T_MADE: usize = 2;
const T_KILLS: usize = 3;
const T_DEATHS: usize = 4;
const T_DEALT: usize = 5;
const T_BARRIERS: usize = 6;
const T_REPAIRS: usize = 7;
const T_BROKEN: usize = 8;
const T_PICKED: usize = 9;
const T_CROSSED: usize = 10;
const T_SCORE: usize = 11;

/// R21's role drills (KernelStealingCreationEnv's reset_args `drill`, the kernel's own: the engine's game has none), the
/// game's own start first. Each sets its seats by role (the team's first free seat where none has it; a pair whose seat
/// is taken is left out, so a team of one plays the first pair alone) once the game has begun, runs on its own clock,
/// and pays its goal to the team that makes it (+1, the other -1) besides the score: `gather`, each team's gatherer
/// beside a deposit of its skill's best class it works with that class's tool, an enemy fighter (where its team has one) four tiles
/// off (the goal clay deposited at its table); `arm`, each team's crafter beside the kiln nearest its base with six class-4 clay (the
/// goal a seat of its team newly wielding a clay weapon of class 2 or more); `hold`, each team's builder beside a free
/// ring that guards something with eight class-4 barriers, an enemy fighter (where there is one) four tiles off (the goal its barrier
/// standing on that ring at the clock's end); `raid`, each team's thief beside an enemy gatherer in the open carrying
/// ten class-3 clay, the thief's focus on it (the goal each pickpocket made).
pub const DRILLS: [&str; 5] = ["match", "gather", "arm", "hold", "raid"];
const DRILL_TICKS: [i32; 5] = [0, 400, 300, 300, 150];
const GATHERERS: [&str; 4] = ["miner", "woodcutter", "fisher", "hunter"];

fn team(n: usize, i: usize) -> usize {
    (i >= n / 2) as usize
}
fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
/// A thing's footprint's chebyshev distance from a tile (Sc.reach).
fn reach(x: i32, y: i32, w: i32, h: i32, l: (i32, i32)) -> i32 {
    let dx = if l.0 < x { x - l.0 } else if l.0 >= x + w { l.0 - (x + w - 1) } else { 0 };
    let dy = if l.1 < y { y - l.1 } else if l.1 >= y + h { l.1 - (y + h - 1) } else { 0 };
    dx.max(dy)
}
fn footprint(o: &Obj) -> (i32, i32) {
    if o.rot % 2 == 1 { (o.sy, o.sx) } else { (o.sx, o.sy) }
}

/// A Java HashSet's iteration order of tiles (Location.hashCode, absolute) put in in `order`, its table grown from
/// `initial` slots as a HashMap grows.
fn hash_order(order: &[(i32, i32)], base: (i32, i32), initial: usize) -> Vec<(i32, i32)> {
    let mut cap = initial.next_power_of_two().max(1);
    let mut size = 0;
    for _ in order {
        size += 1;
        if size as f64 > cap as f64 * 0.75 {
            cap *= 2;
        }
    }
    let bucket = |t: &(i32, i32)| {
        let h = (((t.0 + base.0) & 0x7fff) << 15) | ((t.1 + base.1) & 0x7fff);
        ((h ^ ((h as u32) >> 16) as i32) & (cap as i32 - 1)) as usize
    };
    let mut v: Vec<(usize, usize, (i32, i32))> = order.iter().enumerate().map(|(k, t)| (bucket(t), k, *t)).collect();
    v.sort();
    v.into_iter().map(|e| e.2).collect()
}

impl Game {
    /// No game yet (a reset's fixture ticks): every seat ticks as a game's would, nothing is in one.
    fn placeholder(n: usize) -> Game {
        Game { n, size: 8, plan: Vec::new(), base: (0, 0), ground: Box::new(Ground::new(0, 0, 0, 0, Vec::new(), Vec::new())), deps: Vec::new(), kilns: Vec::new(), tables: [Spot::default(); 2],
            fields: [Vec::new(), Vec::new()], fogs: Vec::new(), roomy: [Vec::new(), Vec::new()], active: false, over: false, ticks_left: 0, length: 1, in_game: [false; MAX], fam_sight: [0; MAX], levels: [[0; NSKILLS]; MAX],
            scores: [0; MAX], scored: [0; MAX], log: [[0; MAX]; MAX], seen: [[0; MAX]; MAX], by: None, dying: [-1; MAX], slain_by: [0; MAX], moved: [0; MAX], shield: [0; MAX], gather: [(0, 0, 0, 0); MAX], gen: 0,
            pass: std::array::from_fn(|_| Vec::new()), locked: [0; MAX], items: Vec::new(), at: -1, cycles: 30, obstacles: Vec::new(), altars: Vec::new(), takes: [[None; TABLES]; 2],
            rings: Vec::new(), built: 0, stores: [Vec::new(), Vec::new()], combat: [-1; MAX], bash: [(0, 0, 0, 0, 0); MAX], roster: Roster::default(), goals: [0; 2],
            goals_paid: [0; MAX], armed: [false; MAX], held: [-1; 2], tally: [[0; TALLY.len()]; MAX], fams: [Fam::NONE; MAX], fam_seq: 0, attacker: [-1; MAX], summ: [0; MAX], bots: Vec::new(), calls: [None; 2] }
    }

    /// StealingCreationLayout.build and StealingCreationGame.start's scan: the arena of `plan` from the catalogue.
    pub fn build(n: usize, plan: Vec<u8>, base: (i32, i32), levels: [[i32; NSKILLS]; MAX], ticks: i32, tick_ms: i32) -> Game {
        let c = catalogue();
        let size = (plan.len() as f64).sqrt() as usize;
        let side = size as i32 * 8;
        // the reserved area: whole regions (64 or 128 a side); past the arena its chunks are void, flagged 0 but for the
        // arena's edge walls reaching across (the engine's pathfinder walks there; the zone's move rule refuses the step)
        let area = ((side + 63) / 64 * 64).max(128); // two regions by two at least, as StealingCreationLayout.build makes
        let mut clip = vec![0i32; (area * area) as usize];
        let mut pclip = vec![0i32; (area * area) as usize];
        let mut objs: Vec<Obj> = Vec::new();
        for cx in 0..size {
            for cy in 0..size {
                let id = plan[cx * size + cy] as usize;
                let at = if id == P_BASE && cx == size - 1 && cy == size - 1 { 64 } else { id };
                let Some(p) = c.pieces[at].as_ref() else { continue };
                for wx in 0..W as i32 {
                    for wy in 0..W as i32 {
                        let (x, y) = (cx as i32 * 8 - 1 + wx, cy as i32 * 8 - 1 + wy);
                        if (0..area).contains(&x) && (0..area).contains(&y) {
                            clip[(x * area + y) as usize] |= p.clip[(wx * W as i32 + wy) as usize];
                            pclip[(x * area + y) as usize] |= p.pclip[(wx * W as i32 + wy) as usize];
                        }
                    }
                }
                for o in &p.objs {
                    objs.push(Obj { x: o.x + cx as i32 * 8, y: o.y + cy as i32 * 8, ..*o });
                }
            }
        }
        objs.sort_by_key(|o| (o.x, o.y));
        let mut ground = Ground::new(0, area, 0, area, clip, pclip);
        ground.align = (base.0 & 7, base.1 & 7);
        let stock = |class: i32| 24 + 6 * class * (n as i32).min(40);
        let mut g = Game {
            n, size, plan, base, ground: Box::new(ground), deps: Vec::new(), kilns: Vec::new(), tables: [Spot::default(); 2], fields: [Vec::new(), Vec::new()], fogs: Vec::new(),
            roomy: [Vec::new(), Vec::new()], active: true, over: false, ticks_left: ticks, length: ticks, in_game: [false; MAX], fam_sight: [0; MAX], levels, scores: [0; MAX], scored: [0; MAX],
            log: [[0; MAX]; MAX], seen: [[0; MAX]; MAX], by: None, dying: [-1; MAX], slain_by: [0; MAX], moved: [0; MAX], shield: [0; MAX], gather: [(0, 0, 0, 0); MAX], gen: 0, pass: std::array::from_fn(|_| Vec::new()),
            locked: [0; MAX], items: Vec::new(), at: -1, cycles: tick_ms / 20, obstacles: Vec::new(), altars: Vec::new(), takes: [[None; TABLES]; 2],
            rings: Vec::new(), built: 0, stores: [Vec::new(), Vec::new()], combat: [-1; MAX], bash: [(0, 0, 0, 0, 0); MAX],
            roster: Roster::default(), goals: [0; 2], goals_paid: [0; MAX], armed: [false; MAX], held: [-1; 2], tally: [[0; TALLY.len()]; MAX], fams: [Fam::NONE; MAX], fam_seq: 0, attacker: [-1; MAX], summ: [0; MAX],
            bots: Vec::new(), calls: [None; 2],
        };
        for i in 0..n {
            g.in_game[i] = true;
            g.summ[i] = g.levels[i][S_SUMMONING];
        }
        let base_of = |t: usize, l: (i32, i32)| { let c = if t == 0 { 0 } else { side - 8 }; (c..c + 8).contains(&l.0) && (c..c + 8).contains(&l.1) };
        for o in &objs {
            let (w, h) = footprint(o);
            if let Some((plot, class)) = deposit(o.id) {
                g.deps.push(Dep { x: o.x, y: o.y, w, h, plot, class, stock: stock(class), id: o.id, kind: o.kind, rot: o.rot });
            } else if o.id == KILN {
                g.kilns.push(Spot { x: o.x, y: o.y, w, h, rot: o.rot });
            } else if o.id == DEPOSIT_TABLE {
                for t in 0..2 {
                    if base_of(t, (o.x, o.y)) {
                        g.tables[t] = Spot { x: o.x, y: o.y, w, h, rot: o.rot };
                    }
                }
            } else if o.id == FOG_LOC {
                g.fogs.push((o.x, o.y));
            } else if o.id == RIFT || WALLS.contains(&o.id) {
                g.obstacles.push(Obstacle { x: o.x, y: o.y, w, h, rift: o.id == RIFT, line: (0, 0, 0, 0) });
            } else if o.id == ALTAR {
                g.altars.push(Spot { x: o.x, y: o.y, w, h, rot: o.rot });
            } else if let Some(k) = TABLE_IDS.iter().position(|&t| t == o.id) {
                for t in 0..2 {
                    if base_of(t, (o.x, o.y)) && g.takes[t][k].is_none() {
                        g.takes[t][k] = Some(Spot { x: o.x, y: o.y, w, h, rot: o.rot });
                    }
                }
            } else if [CORNER, DOOR_A, DOOR_B].contains(&o.id) {
                let origin = (o.x & !7, o.y & !7);
                let base = Base { x: o.x, y: o.y, id: o.id, kind: o.kind, rot: o.rot };
                match g.rings.iter_mut().find(|r| r.origin == origin) {
                    Some(r) => r.bases.push(base),
                    None => g.rings.push(Ring { origin, bases: vec![base], fixed: 0, deps: Vec::new(), bar: None }),
                }
            }
            for t in 0..2 {
                if (if t == 0 { &BLUE_FIELDS } else { &RED_FIELDS }).contains(&o.id) && base_of(t, (o.x, o.y)) {
                    g.fields[t].push(Spot { x: o.x, y: o.y, w, h, rot: o.rot });
                }
            }
        }
        // each obstacle's line (StealingCreationObstacles.line: the pieces of its kind beside it, and those beside them)
        for k in 0..g.obstacles.len() {
            let o = g.obstacles[k];
            let mut seen: Vec<usize> = Vec::new();
            let mut todo = std::collections::VecDeque::from([k]);
            let mut b = (o.x, o.y, o.x, o.y);
            while let Some(j) = todo.pop_front() {
                if seen.contains(&j) {
                    continue;
                }
                seen.push(j);
                let q = g.obstacles[j];
                b = (b.0.min(q.x), b.1.min(q.y), b.2.max(q.x + q.w - 1), b.3.max(q.y + q.h - 1));
                for (dx, dy) in [(-q.w, 0), (q.w, 0), (0, -q.h), (0, q.h)] {
                    if let Some(n) = g.obstacles.iter().position(|n| (n.x, n.y) == (q.x + dx, q.y + dy) && n.rift == o.rift) {
                        if !seen.contains(&n) {
                            todo.push_back(n);
                        }
                    }
                }
            }
            g.obstacles[k].line = b;
        }
        // what each ring guards (StealingCreationBarriers.siteClass: the type-10 scenery on its chunk's tiles)
        for r in g.rings.iter_mut() {
            for o in objs.iter().filter(|o| o.kind == 10 && (o.x & !7, o.y & !7) == r.origin) {
                if o.id == KILN {
                    r.fixed = r.fixed.max(5);
                } else if o.id == ALTAR {
                    r.fixed = r.fixed.max(2);
                } else if let Some(d) = g.deps.iter().position(|d| (d.x, d.y) == (o.x, o.y)) {
                    r.deps.push(d);
                }
            }
        }
        // spawnIn's tiles: walked from the force fields' own tiles inside the base, a HashSet's order
        for t in 0..2 {
            let start: Vec<(i32, i32)> = g.fields[t].iter().map(|f| (f.x, f.y)).collect();
            let mut seen: Vec<(i32, i32)> = Vec::new();
            for &s in &start {
                if !seen.contains(&s) {
                    seen.push(s);
                }
            }
            let initial_cap = { let s = start.len(); if s < 3 { s + 1 } else { (s as f64 / 0.75 + 1.0) as usize } };
            // the deque walks the set's own order
            let mut todo: std::collections::VecDeque<(i32, i32)> = hash_order(&seen, base, initial_cap).into_iter().collect();
            while let Some(l) = todo.pop_front() {
                for d in [(0, 1), (1, 0), (0, -1), (-1, 0)] {
                    let nl = (l.0 + d.0, l.1 + d.1);
                    if base_of(t, nl) && !seen.contains(&nl) && crate::path::step_open(&g.ground, l, d) {
                        seen.push(nl);
                        todo.push_back(nl);
                    }
                }
            }
            g.roomy[t] = hash_order(&seen, base, initial_cap);
        }
        g
    }

    /// StealingCreationGame.secondsLeft: the timer's seconds (VARP_TIMER), rounded up.
    pub fn seconds_left(&self) -> i32 {
        ((self.ticks_left as i64 * (self.cycles * 20) as i64 + 999) / 1000).max(0) as i32
    }
    /// StealingCreationGame.gameSeconds: the game's ticks left in the timer's seconds at the source game's 600 ms tick, whatever the world's.
    pub fn game_seconds(&self) -> i32 {
        ((self.ticks_left as i64 * 600 + 999) / 1000).max(0) as i32
    }
    pub fn in_fog(&self, l: (i32, i32)) -> bool {
        self.fogs.iter().any(|f| (f.0..f.0 + 4).contains(&l.0) && (f.1..f.1 + 4).contains(&l.1))
    }
    /// teamAt: the team whose base a tile is in.
    pub fn team_at(&self, l: (i32, i32)) -> Option<usize> {
        (0..2).find(|&t| { let c = if t == 0 { 0 } else { self.size as i32 * 8 - 8 }; (c..c + 8).contains(&l.0) && (c..c + 8).contains(&l.1) })
    }
    fn team_score(&self, t: usize) -> i32 {
        (0..self.n).filter(|&i| team(self.n, i) == t).map(|i| self.scores[i]).sum()
    }
    /// StealingCreationGame.addScore: a score falls below zero when its player takes more out of the base than it earned.
    fn add_score(&mut self, i: usize, points: i32) {
        self.scores[i] += points;
    }
}

fn g(f: &Fight) -> &Game {
    f.sc.as_deref().unwrap()
}
fn gm(f: &mut Fight) -> &mut Game {
    f.sc.as_deref_mut().unwrap()
}

// ---- the engine's hooks (engine.rs) ----

/// The seat whose clay familiar side i is (the fight's sides past its seats: n + seat), none for a seat's own.
pub(crate) fn owner(f: &Fight, i: usize) -> Option<usize> {
    let n = g(f).n;
    (i >= n).then(|| i - n)
}
/// Whether side i is a clay familiar (an NPC).
pub(crate) fn npc(f: &Fight, i: usize) -> bool {
    owner(f, i).is_some()
}
/// In its death; a familiar also once it is gone (its pulses end on the inactive NPC).
fn dead(f: &Fight, i: usize) -> bool {
    match owner(f, i) {
        Some(s) => !g(f).fams[s].on || g(f).fams[s].dying >= 0,
        None => g(f).dying[i] >= 0,
    }
}
/// CombatPulse.pulse's first check: it or its victim in its death.
pub(crate) fn dying(f: &Fight, i: usize) -> bool {
    dead(f, i) || dead(f, f.target(i))
}
/// A swing's hit pulse at its turn: its attacker or its victim in its death, and it is dropped.
pub(crate) fn dropped(f: &Fight, by: usize, to: usize) -> bool {
    dead(f, by) || dead(f, to)
}
/// StealingCreationGame.missesInFog: a hit landing on a player in a fog bank misses (a familiar's is not spared).
pub(crate) fn fogged(f: &Fight, v: usize) -> bool {
    let p = &f.p[v];
    !npc(f, v) && g(f).in_game[v] && g(f).in_fog((p.x, p.y))
}
/// A side in its death, or held by a force field's pass (delayEntity's locks): its clicks are refused.
pub(crate) fn locked(f: &Fight, i: usize) -> bool {
    dead(f, i) || !npc(f, i) && g(f).locked[i] > f.tick
}
/// Movement-locked (a forceMove's delay, the altar's lock): CombatPulse.interactable swings from where it stands but makes
/// no path and no move toward its victim.
pub(crate) fn held(f: &Fight, i: usize) -> bool {
    !npc(f, i) && g(f).locked[i] > f.tick
}
pub(crate) fn shielded(f: &Fight, v: usize) -> bool {
    if npc(f, v) {
        return dead(f, v);
    }
    g(f).shield[v] > f.tick
}
/// The arena zone's continueAttack: both in the game, the other team, neither in fog, the victim out of the bases; a
/// familiar's fights by their own rules (fam_may_hit, fam_open_to).
pub(crate) fn attackable(f: &Fight, i: usize) -> bool {
    open_to(f, i, f.target(i))
}
/// findMultihitTargets for a burst or barrage of side i on side o: up to eight others in the 3x3 about o that i may
/// attack, familiars too, in RegionManager.getLocalEntities' order (chunk column by column, each chunk's players in the
/// order they came into it, then its NPCs).
pub(crate) fn multihit(f: &Fight, i: usize, o: usize) -> Vec<usize> {
    let (t, n) = ((f.p[o].x, f.p[o].y), f.p.len());
    let mut out = Vec::new();
    for cx in (t.0 >> 3) - 1..=(t.0 >> 3) + 1 {
        for cy in (t.1 >> 3) - 1..=(t.1 >> 3) + 1 {
            let mut here: Vec<usize> = (0..n).filter(|&j| (f.p[j].x >> 3, f.p[j].y >> 3) == (cx, cy)).collect();
            here.sort_by_key(|&j| (npc(f, j), f.p[j].chunk_seq));
            out.extend(here.into_iter().filter(|&j| j != i && j != o && cheb((f.p[j].x, f.p[j].y), t) <= 1 && !dead(f, j) && open_to(f, i, j)));
        }
    }
    out.truncate(8);
    out
}
/// Whether side i may attack side o.
fn open_to(f: &Fight, i: usize, o: usize) -> bool {
    match (owner(f, i), owner(f, o)) {
        (None, None) => {}
        (None, Some(s)) => return fam_open_to(f, s, i),
        (Some(s), None) => return fam_may_hit(f, s, o),
        _ => return false,
    }
    let gm = g(f);
    let (a, v) = ((f.p[i].x, f.p[i].y), (f.p[o].x, f.p[o].y));
    gm.in_game[i] && gm.in_game[o] && team(gm.n, i) != team(gm.n, o) && !gm.in_fog(a) && !gm.in_fog(v) && gm.team_at(v).is_none()
}
/// Player.isAttackable(owner) as seat s's familiar's checks ask it of player j: both in the game and standing, the other
/// team, neither in fog, neither in a base (the arena's continueAttack both ways).
fn owner_open_to(f: &Fight, s: usize, j: usize) -> bool {
    let gm = g(f);
    let (a, v) = ((f.p[j].x, f.p[j].y), (f.p[s].x, f.p[s].y));
    gm.in_game[s] && gm.in_game[j] && gm.dying[s] < 0 && team(gm.n, s) != team(gm.n, j) && !gm.in_fog(a) && !gm.in_fog(v) && gm.team_at(a).is_none() && gm.team_at(v).is_none()
}
/// A swing of seat s's familiar at player v (Player.isAttackable through Familiar.continueAttack): v standing, and its
/// owner one v may fight.
fn fam_may_hit(f: &Fight, s: usize, v: usize) -> bool {
    g(f).dying[v] < 0 && owner_open_to(f, s, v)
}
/// ClayFamiliar.isAttackable by player j: the familiar standing and seen, out of the fog and the bases, j out of the fog,
/// and its owner one j may fight (Familiar.isAttackableBy).
fn fam_open_to(f: &Fight, s: usize, j: usize) -> bool {
    let (gm, k) = (g(f), g(f).n + s);
    let at = (f.p[k].x, f.p[k].y);
    !dead(f, k) && !gm.fams[s].invisible && !gm.in_fog(at) && gm.team_at(at).is_none() && owner_open_to(f, s, j)
}
/// The seat the landing hit counts for (ImpactHandler.handleImpact: a familiar's hit is its owner's).
fn dealer(f: &Fight) -> Option<usize> {
    g(f).by.map(|a| owner(f, a as usize).unwrap_or(a as usize))
}
/// ImpactHandler's player log: what the hit's dealer landed on v (a familiar's own log for a hit on one).
pub(crate) fn logged(f: &mut Fight, v: usize, hit: i32) {
    let (a, s) = (dealer(f), owner(f, v));
    let gm = gm(f);
    if let (Some(a), true) = (a, hit > 0) {
        match s {
            Some(s) => {
                let fm = &mut gm.fams[s];
                if fm.log[a] == 0 {
                    fm.first[a] = 1 + fm.first.iter().filter(|&&x| x > 0).count() as u8;
                }
                fm.log[a] += hit;
            }
            None => gm.log[v][a] += hit,
        }
    }
}
/// The arena's clay food and potions, clicked (their listener and Consumables' potion); false for anything else.
pub(crate) fn item(f: &mut Fight, i: usize, slot: usize, id: i32, op: u8) -> bool {
    let Some((kind, c)) = kind_of(id) else { return false };
    let tick = f.tick;
    let p = &mut f.p[i];
    if kind == FOOD && op == 1 {
        if p.inv[slot].id == id && p.inv[slot].n > 0 {
            p.put(slot, Slot::default());
            p.hp = (p.hp + 4 * c).min(p.fixed[HP]).max(p.hp);
        }
        return true;
    }
    if kind == ARROWS && op == 0 {
        // the Wield of a stack: the whole stack into the quiver, onto the same arrows there or in place of others
        if p.inv[slot].id != id || p.inv[slot].n == 0 || (0..7).any(|k| p.fixed[k] < it(id).req[k]) {
            return true;
        }
        let n = p.inv[slot].n;
        let old = p.equip[13];
        p.put(slot, Slot::default());
        if old.n > 0 && old.id == id {
            p.equip[13].n += n;
        } else {
            if old.n > 0 {
                p.add(old.id, old.n, Some(slot));
            }
            p.equip[13] = Slot { id, n };
        }
        p.worn_changed(false);
        return true;
    }
    if kind == POTION && op == 2 {
        if !(p.next_consume < tick && p.next_drink < tick) || p.inv[slot].id != id {
            return true;
        }
        p.put(slot, Slot { id: if c > 1 { KINDS[POTION].item(c - 1) } else { VIAL }, n: 1 });
        p.prayer_points = (p.prayer_points + (7.0 + p.fixed[PRAY] as f64 * 0.25).floor()).min(p.fixed[PRAY] as f64);
        p.next_drink = tick + 1;
        return true;
    }
    false
}

/// ImpactHandler: a side at 0 hitpoints starts its death (DeathTask.start): what it was doing stops, it cannot be hit.
pub(crate) fn fall(f: &mut Fight, v: usize) {
    if npc(f, v) {
        return fam_fall(f, v);
    }
    let tick = f.tick;
    if g(f).dying[v] >= 0 {
        return;
    }
    let by = dealer(f);
    (gm(f).dying[v], gm(f).shield[v]) = (tick, tick + 50);
    gm(f).slain_by[v] = by.unwrap_or(v) as u8;
    // the eval's tally: its death, and a kill to the enemy whose hit put it down
    let n = g(f).n;
    let gm = gm(f);
    gm.tally[v][T_DEATHS] += 1;
    if let Some(a) = by.filter(|&a| team(n, a) != team(n, v)) {
        gm.tally[a][T_KILLS] += 1;
    }
    let p = &mut f.p[v];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.clear_pulse(tick);
    f.q.push(Pulse::ScDeath(v as u8));
}

/// DeathTask.exec, then stop: Player.finalizeDeath in the arena (StealingCreationGame.Arena.death: the clay and all the
/// game's items at the tile for the killer, the player back in its base), everything restored.
pub(crate) fn death_pulse(f: &mut Fight, v: usize) -> bool {
    if npc(f, v) {
        return fam_death_pulse(f, v);
    }
    let tick = f.tick;
    if g(f).dying[v] > tick - DEATH_TICKS {
        return true;
    }
    let looter = g(f).slain_by[v] as usize; // getMostDamageEntity gives a player the killing hit's dealer
    let n = g(f).n;
    let at = (f.p[v].x, f.p[v].y);
    // the zone's death: the game's items dropped, inventory then equipment, each where it fell
    let mut drops: Vec<Slot> = Vec::new();
    {
        let p = &mut f.p[v];
        for s in 0..28 {
            if p.inv[s].n > 0 && kind_of(p.inv[s].id).is_some() {
                drops.push(p.inv[s]);
                p.put(s, Slot::default());
            }
        }
        let mut weapon = false;
        for s in 0..14 {
            if p.equip[s].n > 0 && kind_of(p.equip[s].id).is_some() {
                drops.push(p.equip[s]);
                p.equip[s] = Slot::default();
                weapon |= s == 3;
            }
        }
        p.worn_changed(weapon);
    }
    let c = catalogue();
    for s in drops {
        let gm = gm(f);
        gm.items.push(Gi { id: s.id, n: s.n, x: at.0, y: at.1, by: looter as u8, decay: tick + 200, private: !c.tradeable[s.id as usize] });
    }
    let t = team(n, v);
    let room = g(f).roomy[t].len() as i32;
    let spawn = if room > 0 { let k = f.t.next_int(room) as usize; g(f).roomy[t][k] } else { at };
    let gm = gm(f);
    (gm.dying[v], gm.shield[v]) = (-1, tick + 4);
    gm.combat[v] = -1; // the death's restore ends its combat-time
    for a in 0..MAX {
        gm.log[v][a] = 0;
    }
    gm.summ[v] = gm.levels[v][S_SUMMONING]; // Skills.restore: its Summoning points too
    let p = &mut f.p[v];
    (p.spec_energy, p.run_energy, p.spec_on) = (100, 100.0, false);
    p.nprayers = 0;
    p.prayed();
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP];
    p.prayer_points = p.fixed[PRAY] as f64;
    (p.frozen, p.immune, p.poison) = (0, 0, 0);
    p.screen = true;
    p.teleport = Some(spawn);
    false
}

/// The force field's pass (forceMove's script): once its tick comes and it has stood still a tick (finishedMoving), it
/// lands across.
pub(crate) fn before_walk(f: &mut Fight, i: usize) {
    let tick = f.tick;
    // each queued script in turn (a fog bank's Enter left waiting while it walked lands before a later pass)
    if g(f).moved[i] + 1 >= tick {
        return;
    }
    let mut q = std::mem::take(&mut gm(f).pass[i]);
    q.retain(|&(arrive, to)| {
        if tick >= arrive {
            f.p[i].teleport = Some(to);
        }
        tick < arrive
    });
    gm(f).pass[i] = q;
}
/// Entity.tick's postMovement: the movement clock of a side whose tile changed this tick.
pub(crate) fn after_walk(f: &mut Fight, i: usize, was: (i32, i32)) {
    if (f.p[i].x, f.p[i].y) != was {
        gm(f).moved[i] = f.tick;
    }
}
/// CombatPulse.setCombatFlags after side i's swing: its victim's pulse cleared unless it moves it (a gather, an attack on
/// a barrier stops), its combat-time ten seconds on.
/// A familiar's victim flags as any's, its combat-attacker the familiar; a familiar flagged keeps nothing the game reads.
pub(crate) fn flags(f: &mut Fight, i: usize) {
    let (v, tick) = (f.target(i), f.tick);
    if npc(f, v) {
        return;
    }
    if f.p[v].current == 3 || f.p[v].current == 5 {
        f.p[v].clear_pulse(tick);
    }
    let ms = gm(f).cycles * 20;
    gm(f).combat[v] = tick + (10000 + ms - 1) / ms - 1;
    gm(f).attacker[v] = i as i16;
}

// ---- the clay familiars (StealingCreationFamiliars, ClayFamiliar, Familiar, BurdenBeast): an NPC side each ----

/// A side's size: a clay familiar's 2 by 2, a player's 1.
fn size(f: &Fight, i: usize) -> i32 {
    if npc(f, i) { 2 } else { 1 }
}
/// The render (super::sight): each seat's view of the players (none while either stands in fog:
/// StealingCreationGame.hiddenFrom) and of the other seats' clay familiars (NPCRenderer's ranges).
pub(crate) fn sight(f: &mut Fight) {
    let n = g(f).n.min(f.p.len());
    super::sight::players(f, n, |f, j| (f.p[j].x, f.p[j].y, 0), |f, i, j| {
        let gm = g(f);
        (gm.in_game[i] || gm.in_game[j]) && (gm.in_fog(at(f, j)) || gm.in_fog(at(f, i)))
    });
    for i in 0..n {
        let me = (f.p[i].x, f.p[i].y, 0);
        let mut keep = 0u64;
        for s in (0..n).filter(|&s| g(f).fams[s].on) {
            let q = &f.p[n + s];
            if super::sight::npc(fam_seen(g(f), i, s), me, (q.x, q.y, 0), q.teleported, g(f).fams[s].invisible) {
                keep |= 1 << s;
            }
        }
        gm(f).fam_sight[i] = keep;
    }
}
/// Whether seat i's view holds seat s's familiar.
fn fam_seen(g: &Game, i: usize, s: usize) -> bool {
    g.fam_sight[i] >> s & 1 != 0
}
/// An invisible familiar (one its call found no place for): NPC.isHidden.
fn hidden(f: &Fight, i: usize) -> bool {
    owner(f, i).is_some_and(|s| g(f).fams[s].invisible)
}
/// Side i's fight has a familiar in it (its own or its victim's): the sized rules (sized_can_swing, sized_chase).
pub(crate) fn sized(f: &Fight, i: usize) -> bool {
    npc(f, i) || npc(f, f.target(i))
}
fn at(f: &Fight, i: usize) -> (i32, i32) {
    (f.p[i].x, f.p[i].y)
}
fn centre(f: &Fight, i: usize) -> (i32, i32) {
    let s = size(f, i) >> 1;
    (f.p[i].x + s, f.p[i].y + s)
}

/// The accuracy and defence rolls of side i's swing at side t when either is a familiar (an NPC's: its level and 9 by
/// its bonus and 64), none between two players.
pub(crate) fn npc_rolls(f: &Fight, i: usize, t: usize) -> Option<(i32, i32)> {
    match (npc(f, i), npc(f, t)) {
        (false, false) => None,
        // MeleeSwingHandler for an NPC (a familiar fights in melee) at a player's calculateDefence against its bonus type
        (true, _) => {
            let a = &f.p[i];
            Some(((a.dynamic[ATT] + 9) * (a.bonus[a.bonus_type as usize] + 64), f.p[t].rolls().defence(a.bonus_type)))
        }
        // a player's swing at a familiar: the NPC's defence (its Magic against a spell, else its Defence against the bonus type)
        (false, true) => {
            let (a, v) = (f.p[i].rolls(), &f.p[t]);
            Some(match f.p[i].cstyle {
                _ if f.p[i].spell >= 0 => (a.magic_accuracy(), (v.dynamic[MAG] + 9) * (v.bonus[8] + 64)),
                1 => (a.ranged_accuracy(), (v.dynamic[DEF] + 9) * (v.bonus[a.bonus_type as usize + 5] + 64)),
                _ => (a.melee_accuracy(), (v.dynamic[DEF] + 9) * (v.bonus[a.bonus_type as usize + 5] + 64)),
            })
        }
    }
}

/// CombatSwingHandler.canStepTowards between sized sides: from the closest tiles, the straight steps within three
/// tiles, each refused by the clipping it would cross (pvm.rs's step_towards).
fn sized_step_towards(gr: &Ground, a: (i32, i32), sa: i32, v: (i32, i32), sv: i32) -> bool {
    use crate::path::{euclid, E, N, NE, NW, S, SE, SW, W};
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
    for _ in 0..euclid(next, ct) as i32 + 1 {
        if euclid(next, ct) <= 3.0 {
            break;
        }
        next = (next.0 + dir.0, next.1 + dir.1);
    }
    if euclid(next, ct) > 3.0 {
        return true;
    }
    let c = |x: i32, y: i32| gr.clip(x, y);
    for _ in 0..euclid(next, ct) as i32 {
        next = (next.0 + dir.0, next.1 + dir.1);
        // the last step is onto the victim's own tile: only a wall there stops the reach, not what the victim stands on
        let here = c(next.0, next.1) & if next == ct { crate::path::WALLS } else { -1 };
        let ok = match dir {
            (0, 1) => here & N == 0,
            (1, 0) => here & E == 0,
            (0, -1) => here & S == 0,
            (-1, 0) => here & W == 0,
            (sx, sy) => c(next.0 - sx, next.1) & (if sx > 0 { E } else { W }) == 0 && c(next.0, next.1 - sy) & (if sy > 0 { N } else { S }) == 0
                && here & match (sx, sy) { (1, 1) => NE, (-1, 1) => NW, (1, -1) => SE, _ => SW } == 0,
        };
        if !ok {
            return false;
        }
    }
    true
}

/// The swing handlers' canSwing where a familiar is in the fight (MeleeSwingHandler, RangeSwingHandler and
/// MagicSwingHandler with the sides' sizes): 0 no, 1 from where it stands (its walking queue reset), 2 while its victim moves.
pub(crate) fn sized_can_swing(f: &mut Fight, i: usize) -> u8 {
    use crate::path::{clipped, euclid, standing_in};
    let o = f.target(i);
    if hidden(f, i) || hidden(f, o) {
        // CombatPulse.interactable: a fight with an NPC hidden (an invisible familiar) stops
        let tick = f.tick;
        f.p[i].stop_combat(tick);
        return 0;
    }
    let gr = f.ground.expect("an arena");
    let (a, v, sa, sv) = (at(f, i), at(f, o), size(f, i), size(f, o));
    // isAttackable's own-tile rule (no player's earlier-index rule with an NPC) and its standing inside the victim
    let inside = a.0 >= v.0 && a.0 < v.0 + sv && a.1 >= v.1 && a.1 < v.1 + sv;
    if f.p[i].cstyle == 0 && f.p[i].spell < 0 {
        // canMelee at 1: a side of its footprint against the victim's, or its very tile
        let mut good = a == v || (0..sa).any(|k| standing_in(a.0 - 1, a.1 + k, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + sa, a.1 + k, 1, 1, v.0, v.1, sv, sv)
            || standing_in(a.0 + k, a.1 - 1, 1, 1, v.0, v.1, sv, sv) || standing_in(a.0 + k, a.1 + sa, 1, 1, v.0, v.1, sv, sv));
        let mut kind = 1;
        let on_me = f.p[o].attacking() && f.target(o) == i;
        if !good && !on_me && f.p[o].moving && sa == 1 {
            kind = 2;
            // canMelee further: the centres within the distance and half of each size
            let d = 1 + if f.p[i].run { 2 } else { 1 };
            good = euclid(centre(f, i), centre(f, o)) <= (d + (sa >> 1) + (sv >> 1)) as f64;
        }
        if !clipped(gr, a, sa, v, sv, true) || !sized_step_towards(gr, a, sa, v, sv) || a == v || inside || !good {
            return 0;
        }
        let far = if f.p[i].ran { if f.p[o].ran { 3.0 } else { 4.0 } } else { 2.0 };
        if !(f.p[i].moving && euclid(a, v) <= far) && kind == 1 {
            f.p[i].q_reset();
        }
        return kind;
    }
    // a bow's seven tiles (a dark bow's ten, a thrown weapon's five), a spell's ten, from centre to centre past half of each size
    if !clipped(gr, a, sa, v, sv, false) {
        return 0;
    }
    let w = it(f.p[i].weapon());
    let reach = if f.p[i].cstyle != 1 || f.p[i].spell >= 0 || matches!(w.wtype, 2 | 4) { 10 } else if w.iface == 91 { 5 } else { 7 } + (sa >> 1) + (sv >> 1);
    let d = euclid(centre(f, o), centre(f, i));
    let (mut kind, mut good) = (1, d <= reach as f64);
    if f.p[o].moving && !good {
        good = d <= (reach + 1) as f64;
        kind = 2;
    }
    if !good || a == v || inside {
        return 0;
    }
    if kind == 1 {
        f.p[i].q_reset();
    }
    kind
}

/// The combat pulse's MovementPulse.updatePath where a familiar is in the fight: a path to where its victim can be
/// reached, a familiar's by the dumb pathfinder cut at 14 tiles (truncateLoc's NPC multiplier), a player's by its walk
/// (crate::path::walk) at a walk's reach.
pub(crate) fn sized_chase(f: &mut Fight, i: usize) {
    use crate::path::{border, dumb, euclid, standing_in};
    let o = f.target(i);
    if !f.p[i].running {
        return; // stopped by its check (a hidden familiar): no path
    }
    let gr = f.ground.expect("an arena");
    let (me, them, sa, so) = (at(f, i), at(f, o), size(f, i), size(f, o));
    // isInsideEntity (the victim standing still): findBorderLocation
    let loc = if !f.p[o].moving && standing_in(me.0, me.1, sa, sa, them.0, them.1, so, so) { border(gr, me, sa, them, so) } else { None };
    if f.p[i].chase_interact.is_none() {
        f.p[i].chase_interact = loc;
    }
    // checkAllowMovement: a victim on its way here is waited for
    let v = &f.p[o];
    if v.qlen > 0 && v.running && v.victim && v.target as usize == i && !(v.qlen == 1 && (v.queue[v.qhead].x as i32, v.queue[v.qhead].y as i32) == them) {
        return;
    }
    if f.p[i].chase_prev.is_some() && f.p[i].chase_prev == loc && f.p[i].qlen > 0 {
        return;
    }
    let target = loc.unwrap_or(them);
    let mag = euclid(me, target);
    let (npc_mover, far) = if npc(f, i) { (true, 14.0) } else { (false, crate::path::WALK_REACH) };
    let way = |to: (i32, i32), ds: i32| if npc_mover { dumb(gr, me, sa, to, ds).0 } else { crate::path::walk(gr, me, to, ds).0 };
    let points = if mag >= far {
        let (vx, vy) = ((target.0 - me.0) as f64 / mag * far, (target.1 - me.1) as f64 / mag * far);
        f.p[i].chase_truncated = true;
        way((me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
    } else {
        f.p[i].chase_interact = None;
        f.p[i].chase_truncated = false;
        way(target, if loc.is_some() { 0 } else { so })
    };
    if !points.is_empty() {
        let p = &mut f.p[i];
        p.q_reset();
        for &(x, y) in points.iter() {
            p.add_path(x, y);
        }
        if p.chase_interact.is_none() {
            p.chase_interact = points.last().copied();
        }
    }
    f.p[i].chase_prev = loc;
}

/// CombatPulse.swing for a familiar (MeleeSwingHandler.swing for an NPC): its accuracy roll, a hit below its top, the
/// victim's protection from melee stopping it (Entity.getFormattedHit: any NPC's), its owner's Attack experience
/// (CombatSwingHandler.addExperience: a familiar's accurate style), the hit on its way.
pub(crate) fn fam_swing(f: &mut Fight, k: usize) -> bool {
    let (v, s) = (f.target(k), owner(f, k).unwrap());
    let (acc, def) = npc_rolls(f, k, v).unwrap();
    let mut est = 0;
    if f.m.next_double() < crate::formulas::chance(acc, def, 1.0) {
        let a = &f.p[k];
        let max = (0.5 + ((a.dynamic[STR] + 9) * (a.bonus[11] + 64)) as f64 / 640.0).floor() as i32;
        est = f.r.random(max + 1);
    }
    est = est.min(f.p[v].hp);
    if est > 0 && f.p[v].praying(P_MELEE) {
        est = 0;
    }
    let xp = est as f64 * 4.0 * f.cfg.xp;
    f.p[s].gain(ATT, xp);
    if let Some(t) = f.tape.as_deref_mut() {
        t.swing(k, v as i32, 0, -1, false, -1);
    }
    let slot = f.hits.iter().position(|h| !h.live).expect("a hit slot");
    f.hits[slot] = Hit { live: true, by: k as u8, to: v as u8, delay: 0, passed: 0, impact: false, est: [est, 0, 0, 0], n: 1, later: -1, plain: false, snap: false, aoe: [(0, -1); _], naoe: 0, split: false, bolt: -1, evoke: false };
    f.q.push(Pulse::Hit(slot as u8));
    true
}

/// A tile some way into is open by its clipping (outside the arena's regions -1, never).
fn open(gr: &Ground, l: (i32, i32)) -> bool {
    let c = gr.clip(l.0, l.1);
    c & 0x12c0102 == 0 || c & 0x12c0108 == 0 || c & 0x12c0120 == 0 || c & 0x12c0180 == 0
}
/// StealingCreationFamiliars.spawnTile for seat s's familiar (2 by 2): the first way round its owner (north, east,
/// south, west, then the diagonals) whose four tiles are open and from whose corner it sees its owner; else the first open one.
fn spawn_location(f: &Fight, s: usize) -> Option<(i32, i32)> {
    let gr = f.ground?;
    let o = at(f, s);
    let mut walled = None;
    for (dx, dy) in [(0, 1), (1, 0), (0, -1), (-1, 0), (1, 1), (1, -1), (-1, -1), (-1, 1)] {
        let l = (o.0 + if dx < 0 { dx - 1 } else { dx }, o.1 + if dy < 0 { dy - 1 } else { dy });
        if !(0..2).all(|x| (0..2).all(|y| open(gr, (l.0 + x, l.1 + y)))) {
            continue;
        }
        if !crate::path::projectile(gr, l, o, false) {
            walled.get_or_insert(l);
            continue;
        }
        return Some(l);
    }
    walled
}
/// DestinationFlag.ENTITY for a familiar following its owner: the tile beside the owner (south, west, north, east) open
/// from the owner's side and nearest the familiar's corner, moved back by its size where it lies south or west.
fn closest_to(gr: &Ground, me: (i32, i32), o: (i32, i32)) -> (i32, i32) {
    let mut best = (o.0, o.1 - 1);
    let mut low = 9999.9;
    for ((dx, dy), mask) in [((0, -1), 0x12c0102), ((-1, 0), 0x12c0108), ((0, 1), 0x12c0120), ((1, 0), 0x12c0180)] {
        let l = (o.0 + dx, o.1 + dy);
        if gr.clip(l.0, l.1) & mask == 0 {
            let d = crate::path::euclid(me, l);
            if d < low {
                low = d;
                best = l;
            }
        }
    }
    (best.0 - (best.0 < o.0) as i32, best.1 - (best.1 < o.1) as i32)
}

/// Familiar.startFollowing for seat s's familiar: a new MovementPulse on its owner (the queue reset by its constructor;
/// PulseManager.run stops its standard pulse, a fight, and refuses while its death runs).
fn start_following(f: &mut Fight, s: usize) {
    let (k, tick) = (g(f).n + s, f.tick);
    f.p[k].q_reset();
    if g(f).fams[s].dying >= 0 {
        return;
    }
    if f.p[k].running {
        f.p[k].stop_combat(tick);
    }
    f.p[k].current = 6;
    let gm = gm(f);
    gm.gen += 1;
    let gen = gm.gen;
    let fm = &mut gm.fams[s];
    (fm.follow, fm.fprev, fm.finteract, fm.ftrunc, fm.fnear) = (gen, None, None, false, false);
    f.q.push(Pulse::ScFollow(k as u8, gen));
}
/// Whether its pulse manager runs something (hasPulseRunning): a fight, its follow, its death.
fn fam_busy(f: &Fight, s: usize) -> bool {
    let k = g(f).n + s;
    let p = &f.p[k];
    g(f).fams[s].dying >= 0 || (p.current == 1 && p.running) || (p.current == 6 && g(f).fams[s].follow != 0)
}
/// Familiar.call: to its owner's side (a teleport its walk lands), a fight given up for the follow; false with nowhere to stand.
fn fam_call(f: &mut Fight, s: usize) -> bool {
    let k = g(f).n + s;
    let Some(dest) = spawn_location(f, s) else { return false };
    gm(f).fams[s].invisible = false;
    f.p[k].teleport = Some(dest);
    if f.p[k].attacking() {
        start_following(f, s);
    }
    true
}
/// FamiliarFollow.lost: three ticks running out of its owner's sight, or standing still while not beside it.
fn fam_lost(f: &mut Fight, s: usize) -> bool {
    let k = g(f).n + s;
    let gr = f.ground.expect("an arena");
    let (here, there) = (at(f, k), at(f, s));
    let reset = |f: &mut Fight, lost: bool| {
        let fm = &mut gm(f).fams[s];
        (fm.lost, fm.last) = (0, Some(here));
        lost
    };
    if f.p[k].attacking() {
        return reset(f, false);
    }
    if g(f).fams[s].called == Some(there) {
        return reset(f, false);
    }
    let last = g(f).fams[s].last;
    gm(f).fams[s].last = Some(here);
    let sees = crate::path::clipped(gr, here, 2, there, 1, false);
    let beside = (there.0 - (here.0 + 1)).max(here.0 - there.0).max(0) <= 1 && (there.1 - (here.1 + 1)).max(here.1 - there.1).max(0) <= 1;
    if sees && beside {
        return reset(f, false);
    }
    let count = if !sees || last == Some(here) { g(f).fams[s].lost + 1 } else { 0 };
    if count >= 3 {
        gm(f).fams[s].called = Some(there);
        return reset(f, true);
    }
    gm(f).fams[s].lost = count;
    false
}

/// The follow's MovementPulse.update for familiar side k: a path to the tile beside its owner, given up once it
/// stands where its path ends (or could reach its owner from where it is) and the path was a near one.
pub(crate) fn follow_pulse(f: &mut Fight, k: usize, gen: u32) -> bool {
    use crate::path::{border, can_interact, euclid, smart_sized, standing_in};
    let s = k - g(f).n;
    if !g(f).fams[s].on || g(f).fams[s].follow != gen || f.p[k].current != 6 {
        return false;
    }
    let gr = f.ground.expect("an arena");
    let (me, them) = (at(f, k), at(f, s));
    // updatePath: from inside its owner (standing still) the border, else DestinationFlag.ENTITY's tile
    let inside = !f.p[s].moving && standing_in(me.0, me.1, 2, 2, them.0, them.1, 1, 1);
    let loc = (if inside { border(gr, me, 2, them, 1) } else { None }).unwrap_or_else(|| closest_to(gr, me, them));
    if g(f).fams[s].finteract.is_none() {
        gm(f).fams[s].finteract = Some(loc);
    }
    if !(g(f).fams[s].fprev == Some(loc) && f.p[k].qlen > 0) {
        let mag = euclid(me, loc);
        let (points, ok, near) = if mag >= 14.0 {
            let (vx, vy) = ((loc.0 - me.0) as f64 / mag * 14.0, (loc.1 - me.1) as f64 / mag * 14.0);
            gm(f).fams[s].ftrunc = true;
            smart_sized(gr, me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0, 2)
        } else {
            let fm = &mut gm(f).fams[s];
            (fm.finteract, fm.ftrunc) = (None, false);
            smart_sized(gr, me, loc, 0, 2)
        };
        gm(f).fams[s].fnear = !ok || near;
        if !points.is_empty() {
            let p = &mut f.p[k];
            p.q_reset();
            for &(x, y) in points.iter() {
                p.add_path(x, y);
            }
            if g(f).fams[s].finteract.is_none() {
                gm(f).fams[s].finteract = points.last().copied();
            }
        }
        gm(f).fams[s].fprev = Some(loc);
    }
    // tryInteract: at the end of its path (a tile off its moving owner), or able to reach its owner from here; a near
    // path then ends the pulse
    let radius = if f.p[s].qlen > 0 { 1 } else { 0 };
    if let Some(il) = g(f).fams[s].finteract {
        let there = cheb(me, il) <= radius;
        let reach = !there && me != them && can_interact(gr, me.0, me.1, 2, them.0, them.1, 1, 1);
        if (there || reach) && g(f).fams[s].fnear {
            gm(f).fams[s].follow = 0;
            f.p[k].current = 0;
            return false;
        }
    }
    true
}

/// The NPCs' ticks (UpdateSequence.tickNpcs, before the players'): each familiar in the order it was made.
pub(crate) fn npc_tick(f: &mut Fight) {
    let n = g(f).n;
    let mut order: Vec<(u32, usize)> = (0..n).filter(|&s| g(f).fams[s].on).map(|s| (g(f).fams[s].seq, s)).collect();
    order.sort_unstable();
    for (_, s) in order {
        fam_tick(f, s);
    }
}
/// NPC.tick for seat s's familiar: Familiar.handleTickActions (its clock; called to its owner when far, lost or unseen,
/// else following when idle), ClayFamiliar.handleFamiliarTick (the game's clock as its own; its owner's foe attacked),
/// then its walking queue.
fn fam_tick(f: &mut Fight, s: usize) {
    if !g(f).fams[s].on {
        return;
    }
    let k = g(f).n + s;
    let gm0 = gm(f);
    let fm = &mut gm0.fams[s];
    fm.ticks -= 1;
    // its drain of its owner's Summoning points
    fm.frac += FAM_DRAIN[fm.class as usize - 1] as f64 / FAM_LIFETIME as f64;
    if fm.frac > 1.0 && fm.ticks > 0 {
        fm.frac -= 1.0;
        gm0.summ[s] = (gm0.summ[s] - 1).max(0);
    }
    let call = if g(f).fams[s].invisible {
        g(f).fams[s].ticks % 25 == 0
    } else {
        crate::path::euclid(at(f, s), at(f, k)) > 12.0 || fam_lost(f, s)
    };
    if call {
        if !fam_call(f, s) {
            gm(f).fams[s].invisible = true;
        }
    } else if !fam_busy(f, s) {
        start_following(f, s);
    }
    if !g(f).active {
        dismiss(f, s, false);
        return;
    }
    let secs = g(f).game_seconds();
    gm(f).fams[s].ticks = secs * 100 / 60 + 102;
    if !g(f).fams[s].invisible && g(f).fams[s].dying < 0 && !f.p[k].attacking() {
        // its owner's victim, else whoever last swung at it, while its owner fights; a player of the other team out of
        // the fog and the bases, and itself out of the fog
        let n = g(f).n;
        let o = &f.p[s];
        let foe = if o.victim { Some(o.target as usize) } else { usize::try_from(g(f).attacker[s]).ok() };
        let fights = g(f).combat[s] >= f.tick || o.attacking();
        if let Some(foe) = foe.filter(|&j| j < n && fights) {
            let gm = g(f);
            let theirs = at(f, foe);
            if gm.in_game[s] && gm.in_game[foe] && team(n, s) != team(n, foe) && !gm.in_fog(theirs) && gm.team_at(theirs).is_none() && !gm.in_fog(at(f, k)) {
                f.attack_on(k, foe);
            }
        }
    }
    f.p[k].walk();
    // its timers: SkillRestore's hitpoint
    let most = data().npc(fam_data()[g(f).fams[s].class as usize - 1].0).hp;
    let fm = &mut gm(f).fams[s];
    let old = fm.restore;
    fm.restore += 1;
    if old >= 100 {
        fm.restore = 0;
        let p = &mut f.p[k];
        p.hp = (p.hp + 1).min(most).max(p.hp);
    }
}

/// ImpactHandler on a familiar at 0 hitpoints: its fight stopped, DeathTask.start (its queue reset, its follow stopped;
/// the player who landed the most on it, its killer, out of combat).
fn fam_fall(f: &mut Fight, k: usize) {
    let (s, tick, n) = (owner(f, k).unwrap(), f.tick, g(f).n);
    if g(f).fams[s].dying >= 0 {
        return;
    }
    gm(f).fams[s].dying = tick;
    let (log, first) = (g(f).fams[s].log, g(f).fams[s].first);
    let most = |b: usize, j: usize| log[j] > log[b] || (log[j] == log[b] && first[j] < first[b]);
    if let Some(j) = (0..n).filter(|&j| log[j] > 0).fold(None, |b: Option<usize>, j| if b.map_or(true, |b| most(b, j)) { Some(j) } else { b }) {
        gm(f).combat[j] = -1;
    }
    gm(f).fams[s].follow = 0;
    let p = &mut f.p[k];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.current = 0;
    f.q.push(Pulse::ScDeath(k as u8));
}
/// DeathTask.exec, then Familiar.finalizeDeath: dismissed, its load dropped where it fell.
fn fam_death_pulse(f: &mut Fight, k: usize) -> bool {
    let s = owner(f, k).unwrap();
    // dismissed while it died (the game's end): the NPC left the world and its pulses with it, whatever stands there now
    if !g(f).fams[s].on || g(f).fams[s].dying < 0 {
        return false;
    }
    let ticks = fam_data()[g(f).fams[s].class as usize - 1].1;
    if g(f).fams[s].dying > f.tick - ticks {
        return true;
    }
    dismiss(f, s, true);
    false
}
/// Familiar.dismiss for seat s's (BurdenBeast's: what it carries to the ground where it stands, its owner's, for 500
/// ticks; the game's end strips it first): gone from the world.
fn dismiss(f: &mut Fight, s: usize, drop: bool) {
    let (k, tick) = (g(f).n + s, f.tick);
    let here = at(f, k);
    let c = catalogue();
    let gm = gm(f);
    if drop {
        for x in gm.fams[s].load.iter().filter(|x| x.n > 0) {
            gm.items.push(Gi { id: x.id, n: x.n, x: here.0, y: here.1, by: s as u8, decay: tick + 500, private: !c.tradeable[x.id as usize] });
        }
    }
    let seq = gm.fams[s].seq;
    gm.fams[s] = Fam { seq, ..Fam::NONE };
    let p = &mut f.p[k];
    if p.running {
        p.stop_combat(tick);
    }
    p.current = 0;
}

/// A shot's arrows that fall (RangeSwingHandler.useAmmo's drop): onto the victim's tile, joined to the shooter's own
/// stack there while it is still the shooter's alone (GroundItemManager.increase), else a new one.
pub(crate) fn arrows(f: &mut Fight, i: usize, id: i32, n: i32, at: (i32, i32)) {
    let tick = f.tick;
    let g = gm(f);
    match g.items.iter_mut().find(|it| it.id == id && (it.x, it.y) == at && it.by as usize == i && tick < it.decay && (it.private || it.decay - tick > 100)) {
        Some(it) => it.n += n,
        None => g.items.push(Gi { id, n, x: at.0, y: at.1, by: i as u8, decay: tick + 200, private: !catalogue().tradeable[id as usize] }),
    }
}

/// StealingCreationBarriers.attack's Pulse(4) for side i: it ends once the barrier's door is gone (Pulse.hasInactiveNode)
/// or the barrier repaired; every fourth tick a blow of 1 to 2 + Strength / 10.
pub(crate) fn bash_pulse(f: &mut Fight, i: usize, gen: u32) -> bool {
    let (g0, k, serial, repairs, _) = g(f).bash[i];
    if g0 != gen || f.p[i].current != 5 {
        return false;
    }
    let k = k as usize;
    let alive = g(f).rings[k].bar.is_some_and(|b| b.serial == serial);
    if !alive {
        f.p[i].current = 0;
        return false;
    }
    gm(f).bash[i].4 += 1;
    if g(f).bash[i].4 < 4 {
        return true;
    }
    gm(f).bash[i].4 = 0;
    if g(f).rings[k].bar.unwrap().repairs != repairs {
        f.p[i].current = 0;
        return false;
    }
    let hit = f.r.random2(1, 2 + f.p[i].fixed[STR] / 10);
    f.damage(k, hit);
    if !g(f).rings[k].bar.is_some_and(|b| b.serial == serial) {
        gm(f).tally[i][T_BROKEN] += 1; // the eval's tally: its blow broke it
        f.p[i].current = 0;
        return false;
    }
    true
}

/// The game's gather pulse for side i (StealingCreationGame.gather's Pulse(1)): every fourth tick a roll for a clay.
pub(crate) fn gather_pulse(f: &mut Fight, i: usize, gen: u32) -> bool {
    let (g0, d, tool, _) = g(f).gather[i];
    if g0 != gen || f.p[i].current != 3 {
        return false;
    }
    let dep = g(f).deps[d as usize];
    if !g(f).active || dep.stock <= 0 {
        f.p[i].current = 0;
        return false;
    }
    let ticks = {
        let gm = gm(f);
        gm.gather[i].3 += 1;
        gm.gather[i].3
    };
    // StealingCreationGame.gather animates the first pulse and every fourth pulse thereafter.
    if ticks % 4 == 1 {
        if let Some(t) = f.tape.as_deref_mut() {
            t.gather(i, dep.plot, tool);
        }
    }
    if ticks % 4 != 0 {
        return true;
    }
    let chance = if tool == 0 { 6 } else { 20 + 30 * tool / dep.class };
    if f.r.random(100) >= chance {
        return true;
    }
    take(f, i, d as usize);
    let stop = f.p[i].free_slots() == 0 || g(f).deps[d as usize].stock <= 0;
    if stop {
        f.p[i].current = 0;
    }
    !stop
}

/// StealingCreationGame.take: a clay of the deposit's class into the pack, its points, the stock down.
fn take(f: &mut Fight, i: usize, d: usize) {
    if f.p[i].free_slots() == 0 {
        return;
    }
    let c = g(f).deps[d].class;
    f.p[i].add(KINDS[CLAY].item(c), 1, None);
    let gm = gm(f);
    gm.add_score(i, 15 * c);
    gm.tally[i][T_GATHERED] += 1;
    gm.deps[d].stock -= 1;
    if gm.deps[d].stock <= 0 {
        // spent: SceneryBuilder.replace by its empty form, whose flags may differ
        let dep = gm.deps[d];
        f.reflag(dep.x, dep.y, dep.kind, dep.rot, dep.id, empty_of(dep.id));
    }
}

/// The game's clock (its world pulse): a tick off, the damage points, its end.
pub(crate) fn pulse(f: &mut Fight) -> bool {
    if !g(f).active {
        return false;
    }
    gm(f).ticks_left -= 1;
    gm(f).at = f.tick;
    settle_damage(f);
    if g(f).ticks_left <= 0 {
        end(f);
        return false;
    }
    true
}

/// settleDamage: five points a hitpoint dealt to the other team, read off the logs since the last look.
fn settle_damage(f: &mut Fight) {
    let gm = gm(f);
    let n = gm.n;
    for v in 0..n {
        if !gm.in_game[v] {
            continue;
        }
        for a in 0..n {
            let (total, before) = (gm.log[v][a], gm.seen[v][a]);
            if total <= before || !gm.in_game[a] {
                continue;
            }
            gm.seen[v][a] = total;
            if team(n, a) != team(n, v) {
                gm.add_score(a, 5 * (total - before));
            }
        }
    }
}

/// StealingCreationGame.end: the last damage counted, everyone out to the camp, the game's items gone.
fn end(f: &mut Fight) {
    settle_damage(f);
    if DRILLS[g(f).roster.drill as usize] == "hold" {
        for t in 0..2 {
            let k = g(f).held[t];
            if k >= 0 && g(f).rings[k as usize].bar.is_some_and(|b| b.team == t) {
                gm(f).goals[t] += 1; // R21's hold drill: its barrier on its ring at the clock's end
            }
        }
    }
    let tick = f.tick;
    let base = g(f).base;
    let n = g(f).n;
    {
        let gm = gm(f);
        gm.active = false;
        gm.items.clear(); // the arena's clay goes with it
    }
    for i in 0..n {
        gm(f).in_game[i] = false;
        gm(f).pass[i].clear();
        if g(f).fams[i].on {
            gm(f).fams[i].load = [Slot::default(); 24]; // StealingCreationFamiliars.dismiss: its load stripped, nothing dropped
            dismiss(f, i, false);
        }
        let p = &mut f.p[i];
        p.fence = None;
        // leave: what it was doing ends, the arena's items go, out to the camp
        p.clear_pulse(tick);
        for s in 0..28 {
            if p.inv[s].n > 0 && is_arena_item(p.inv[s].id) {
                p.put(s, Slot::default());
            }
        }
        let mut weapon = false;
        for s in 0..14 {
            if p.equip[s].n > 0 && is_arena_item(p.equip[s].id) {
                p.equip[s] = Slot::default();
                weapon |= s == 3;
            }
        }
        p.worn_changed(weapon);
        p.teleport = Some((CAMP.0 - base.0, CAMP.1 - base.1));
    }
}
/// StealingCreation.isArenaItem.
fn is_arena_item(id: i32) -> bool {
    (14122..=14431).contains(&id) || id == 12850 || id == 12851
}

// ---- reading the game (Sc's) ----

impl Fight {
    fn sg(&self) -> &Game {
        g(self)
    }
    fn sc_at(&self, i: usize) -> (i32, i32) {
        (self.p[i].x, self.p[i].y)
    }
    fn sc_dying(&self, i: usize) -> bool {
        dead(self, i) || self.p[i].hp <= 0
    }
    fn sc_in(&self, i: usize) -> bool {
        self.sg().active && self.sg().in_game[i]
    }
    /// Sc.live: in the game, not dying, not held by a pass.
    fn sc_live(&self, i: usize) -> bool {
        !self.sg().over && self.sc_in(i) && !self.sc_dying(i) && self.sg().locked[i] <= self.tick
    }
    fn clay(&self, i: usize, c: i32) -> i32 {
        self.p[i].count(KINDS[CLAY].item(c))
    }
    fn kind_count(&self, i: usize, kind: usize) -> i32 {
        let d = KINDS[kind];
        if d.step == 0 { self.p[i].count(d.first) } else { (1..=5).map(|c| self.p[i].count(d.item(c))).sum() }
    }
    fn sc_carried(&self, i: usize) -> i32 {
        self.p[i].inv.iter().filter(|s| s.n > 0 && kind_of(s.id).is_some()).count() as i32
    }
    fn weapon_of(&self, i: usize) -> Option<(usize, i32)> {
        let w = self.p[i].equip[3];
        if w.n == 0 { None } else { kind_of(w.id).filter(|k| WEAPONS.contains(&k.0)) }
    }
    fn style_cols(&self, i: usize) -> [f64; 3] {
        let w = self.weapon_of(i).map(|k| k.0);
        [b(matches!(w, Some(SCIMITAR) | Some(WARHAMMER) | Some(DAGGER))), b(w == Some(BOW)), b(w == Some(STAFF))]
    }
    /// Sc.styles: the styles player i could attack in with what it wears and carries: a melee weapon, a bow with arrows, a
    /// spell of its book its staff, runes and level pay for.
    fn sc_styles(&self, i: usize) -> [bool; 3] {
        let worn = self.weapon_of(i).map(|w| w.0);
        let has = |k: usize| worn == Some(k) || self.kind_count(i, k) > 0;
        let quiver = self.p[i].equip[13].n > 0 && kind_of(self.p[i].equip[13].id).is_some_and(|k| k.0 == ARROWS);
        [has(SCIMITAR) || has(WARHAMMER) || has(DAGGER), has(BOW) && (quiver || self.kind_count(i, ARROWS) > 0), self.castable_k(i).is_some()]
    }
    fn armour(&self, i: usize) -> i32 {
        self.p[i].equip.iter().filter(|s| s.n > 0).filter_map(|s| kind_of(s.id)).filter(|k| ARMOUR.contains(&k.0)).map(|k| k.1).sum()
    }
    /// StealingCreation.toolClass: the best of a tool kind worn or carried.
    fn tool_class(&self, i: usize, kind: usize) -> i32 {
        (1..=5).rev().find(|&c| { let id = KINDS[kind].item(c); self.p[i].wears(id) || self.p[i].equip.iter().any(|s| s.n > 0 && s.id == id) || self.p[i].count(id) > 0 }).unwrap_or(0)
    }
    /// Its level in skill s (SKILLS' index).
    fn level(&self, i: usize, s: usize) -> i32 {
        self.sg().levels[i][s]
    }
    /// A deposit with clay its plot's skill works (the fragments' class 1 asks none).
    fn workable(&self, i: usize, d: &Dep) -> bool {
        d.stock > 0 && (d.plot == 4 || level_for(d.class) <= self.level(i, PLOT_SKILL[d.plot]))
    }
    fn near_deposit(&self, i: usize, c: i32) -> Option<usize> {
        let me = self.sc_at(i);
        let mut best: Option<(i32, usize)> = None;
        for (k, d) in self.sg().deps.iter().enumerate() {
            if d.class == c && self.workable(i, d) {
                let dist = cheb((d.x, d.y), me);
                if best.map_or(true, |b| dist < b.0) {
                    best = Some((dist, k));
                }
            }
        }
        best.map(|b| b.1)
    }
    /// near_deposit of each class 1-5 in one pass (index 0 unused).
    fn near_deposits(&self, i: usize) -> [Option<usize>; 6] {
        let me = self.sc_at(i);
        let mut best: [Option<(i32, usize)>; 6] = [None; 6];
        for (k, d) in self.sg().deps.iter().enumerate() {
            if (1..=5).contains(&d.class) && self.workable(i, d) {
                let dist = cheb((d.x, d.y), me);
                let b = &mut best[d.class as usize];
                if b.map_or(true, |b| dist < b.0) {
                    *b = Some((dist, k));
                }
            }
        }
        best.map(|b| b.map(|b| b.1))
    }
    fn beside_deposit(&self, i: usize) -> Option<usize> {
        let me = self.sc_at(i);
        self.sg().deps.iter().position(|d| self.workable(i, d) && reach(d.x, d.y, d.w, d.h, me) == 1)
    }
    fn beside_kiln(&self, i: usize) -> bool {
        let me = self.sc_at(i);
        self.sg().kilns.iter().any(|k| reach(k.x, k.y, k.w, k.h, me) == 1)
    }
    fn near_kiln(&self, i: usize) -> Option<Spot> {
        let me = self.sc_at(i);
        let mut best: Option<(i32, Spot)> = None;
        for k in &self.sg().kilns {
            let d = cheb((k.x, k.y), me);
            if best.map_or(true, |b| d < b.0) {
                best = Some((d, *k));
            }
        }
        best.map(|b| b.1)
    }
    fn at_table(&self, i: usize) -> bool {
        let (gm, me) = (self.sg(), self.sc_at(i));
        let t = team(gm.n, i);
        let s = gm.tables[t];
        s.w > 0 && reach(s.x, s.y, s.w, s.h, me) == 1 && gm.team_at(me) == Some(t)
    }
    /// The game's items on the ground side i may take (clay, what it makes, arrows shot), nearest first (Sc.grounds).
    fn grounds(&self, i: usize) -> Vec<usize> {
        let (gm, me, tick) = (self.sg(), self.sc_at(i), self.tick);
        let mut v: Vec<usize> = (0..gm.items.len()).filter(|&k| {
            let it = &gm.items[k];
            tick < it.decay && kind_of(it.id).is_some() && (it.by as usize == i || !(it.private || it.decay - tick > 100))
        }).collect();
        v.sort_by_key(|&k| { let it = &gm.items[k]; (cheb((it.x, it.y), me), it.x, it.y, it.id) });
        v
    }
    fn front(f: &Spot, inside: bool) -> (i32, i32) {
        if inside {
            return (f.x, f.y);
        }
        match f.rot { 0 => (f.x - 1, f.y), 1 => (f.x, f.y + 1), 2 => (f.x + 1, f.y), _ => (f.x, f.y - 1) }
    }
    fn near_field(&self, i: usize) -> Option<Spot> {
        let (gm, me) = (self.sg(), self.sc_at(i));
        let t = team(gm.n, i);
        let inside = gm.team_at(me) == Some(t);
        let mut best: Option<(i32, Spot)> = None;
        for fl in &gm.fields[t] {
            let d = cheb(Self::front(fl, inside), me);
            if best.map_or(true, |b| d < b.0) {
                best = Some((d, *fl));
            }
        }
        best.map(|b| b.1)
    }
    fn at_field(&self, i: usize) -> Option<Spot> {
        let (gm, me) = (self.sg(), self.sc_at(i));
        gm.fields[team(gm.n, i)].iter().copied().find(|fl| Self::front(fl, true) == me || Self::front(fl, false) == me)
    }
    /// Sc.better: the best of each kind it holds that beats what it wears, in inventory order (slots).
    fn better(&self, i: usize) -> Vec<usize> {
        let p = &self.p[i];
        let held: Vec<(usize, usize, i32)> = (0..28).filter(|&s| p.inv[s].n > 0).filter_map(|s| kind_of(p.inv[s].id).map(|k| (s, k.0, k.1))).collect();
        let mut out: Vec<usize> = Vec::new();
        let mut weapon: Option<(usize, usize, i32)> = None;
        for &h in held.iter().filter(|h| WEAPONS.contains(&h.1)) {
            let rank = |x: &(usize, usize, i32)| (x.2, -(WEAPONS.iter().position(|&w| w == x.1).unwrap() as i32));
            if weapon.map_or(true, |w| rank(&h) > rank(&w)) {
                weapon = Some(h);
            }
        }
        let worn_weapon = self.weapon_of(i);
        if let Some(w) = weapon {
            if w.2 > worn_weapon.map_or(0, |x| x.1) {
                out.push(w.0);
            }
        }
        for &kind in &ARMOUR {
            let mut best: Option<(usize, usize, i32)> = None;
            for &h in held.iter().filter(|h| h.1 == kind) {
                if best.map_or(true, |b| h.2 > b.2) {
                    best = Some(h);
                }
            }
            let Some(best) = best else { continue };
            let slot = it(p.inv[best.0].id).slot;
            if slot < 0 {
                continue;
            }
            let worn = if p.equip[slot as usize].n > 0 { kind_of(p.equip[slot as usize].id).map_or(0, |k| k.1) } else { 0 };
            if best.2 > worn && !out.iter().any(|&s| it(p.inv[s].id).slot == slot) {
                out.push(best.0);
            }
        }
        let chosen = weapon.filter(|w| out.contains(&w.0)).map(|w| w.1).or(worn_weapon.map(|w| w.0));
        if chosen == Some(BOW) {
            let mut best: Option<(usize, usize, i32)> = None;
            for &h in held.iter().filter(|h| h.1 == ARROWS) {
                if best.map_or(true, |b| h.2 > b.2) {
                    best = Some(h);
                }
            }
            if let Some(a) = best {
                out.push(a.0);
            }
        }
        out.sort();
        out
    }
    fn food_slot(&self, i: usize) -> Option<usize> {
        let p = &self.p[i];
        let mut best: Option<(usize, i32)> = None;
        for s in 0..28 {
            if let Some((FOOD, c)) = kind_of(p.inv[s].id).filter(|_| p.inv[s].n > 0) {
                if best.map_or(true, |b| c > b.1) {
                    best = Some((s, c));
                }
            }
        }
        best.map(|b| b.0)
    }
    fn potion_slot(&self, i: usize) -> Option<usize> {
        let p = &self.p[i];
        (0..28).find(|&s| p.inv[s].n > 0 && kind_of(p.inv[s].id).is_some_and(|k| k.0 == POTION))
    }
    /// Sc.nearest: the players a row's slots show, those in the game in its view, the other team's first, each nearest
    /// first (ties to the lower seat).
    pub fn nearest_others(&self, i: usize) -> ([usize; SLOTS], usize) {
        let (n, me) = (self.sg().n, self.sc_at(i));
        let mut v: Vec<(bool, i32, usize)> = (0..n).filter(|&j| j != i && self.sc_in(j) && self.sc_sees(i, j)).map(|j| (team(n, j) == team(n, i), cheb(self.sc_at(j), me), j)).collect();
        v.sort_unstable();
        let mut out = [0usize; SLOTS];
        let k = v.len().min(SLOTS);
        for s in 0..k {
            out[s] = v[s].2;
        }
        (out, k)
    }
    /// Sc.sees: seat i's view holds j (super::sight).
    fn sc_sees(&self, i: usize, j: usize) -> bool {
        super::sight::sees(self, i, j)
    }
    fn enemies(&self, i: usize) -> std::ops::Range<usize> {
        let n = self.sg().n;
        if i < n / 2 { n / 2..n } else { 0..n / 2 }
    }
    fn sc_attacking_on(&self, o: usize, v: usize) -> bool {
        self.p[o].attacking() && self.target(o) == v
    }
    /// Sc.attackable: side i may attack o.
    fn sc_attackable(&self, i: usize, o: usize) -> bool {
        let gm = self.sg();
        let side = gm.size as i32 * 8;
        let inside = |l: (i32, i32)| (0..side).contains(&l.0) && (0..side).contains(&l.1);
        inside(self.sc_at(i)) && inside(self.sc_at(o)) && self.sc_in(o) && !self.sc_dying(o) && team(gm.n, i) != team(gm.n, o) && !gm.in_fog(self.sc_at(i)) && !gm.in_fog(self.sc_at(o)) && gm.team_at(self.sc_at(o)).is_none()
    }
    /// The best spell of its book the runes and the level allow, in crate::data's casts; an Ancient one only with the
    /// game's staff in hand (Sc.castable).
    fn castable_k(&self, i: usize) -> Option<usize> {
        let p = &self.p[i];
        if p.ancient && self.weapon_of(i).map(|w| w.0) != Some(STAFF) {
            return None;
        }
        (if p.ancient { 0..8 } else { 8..16 }).find(|&j| { let sp = &data().casts[j]; p.dynamic[MAG] >= sp.level && p.has_runes(sp) })
    }
    /// StealingCreationKiln.usableClass: the best clay it holds the kind's skill works.
    fn usable(&self, i: usize, kind: usize) -> i32 {
        // a pouch and a scroll by its Summoning points (the kiln's getDynLevel), the rest by the skill's level
        let lv = if KIND_SKILL[kind] == S_SUMMONING { self.sg().summ[i] } else { self.level(i, KIND_SKILL[kind]) };
        (1..=5).rev().find(|&c| self.clay(i, c) > 0 && lv >= level_for(c)).unwrap_or(0)
    }
    fn focus_ok(&self, i: usize) -> bool {
        let f = self.foe(i);
        f != i && self.sc_in(f) && !self.sc_dying(f) && self.sc_sees(i, f)
    }

    // ---- the fog, the obstacles, the altar, the barriers, the take tables, pickpocketing (Sc's) ----

    fn fog_dist(f: (i32, i32), l: (i32, i32)) -> i32 {
        reach(f.0, f.1, FOG_SIZE, FOG_SIZE, l)
    }
    /// The nearest fog bank (its corner), the first of the nearest.
    fn near_fog(&self, i: usize) -> Option<(i32, i32)> {
        let me = self.sc_at(i);
        let mut best: Option<(i32, (i32, i32))> = None;
        for &f in &self.sg().fogs {
            let d = Self::fog_dist(f, me);
            if best.map_or(true, |b| d < b.0) {
                best = Some((d, f));
            }
        }
        best.map(|b| b.1)
    }
    /// StealingCreationObstacles.entry: the fog bank's tile nearest l.
    fn fog_entry(f: (i32, i32), l: (i32, i32)) -> (i32, i32) {
        (l.0.clamp(f.0, f.0 + FOG_SIZE - 1), l.1.clamp(f.1, f.1 + FOG_SIZE - 1))
    }
    fn beside_fog(&self, i: usize) -> Option<(i32, i32)> {
        let me = self.sc_at(i);
        if self.sg().in_fog(me) {
            return None;
        }
        self.sg().fogs.iter().copied().find(|&f| Self::fog_dist(f, me) == 1)
    }
    fn crossable(&self, i: usize, o: &Obstacle) -> bool {
        self.level(i, S_AGILITY) >= if o.rift { 40 } else { 60 }
    }
    fn near_obstacle(&self, i: usize) -> Option<usize> {
        let me = self.sc_at(i);
        let mut best: Option<(i32, usize)> = None;
        for (k, o) in self.sg().obstacles.iter().enumerate() {
            let d = cheb((o.x, o.y), me);
            if self.crossable(i, o) && best.map_or(true, |b| d < b.0) {
                best = Some((d, k));
            }
        }
        best.map(|b| b.1)
    }
    fn beside_obstacle(&self, i: usize) -> Option<usize> {
        let me = self.sc_at(i);
        self.sg().obstacles.iter().position(|o| self.crossable(i, o) && reach(o.x, o.y, o.w, o.h, me) == 1)
    }
    fn near_altar(&self, i: usize) -> Option<Spot> {
        let me = self.sc_at(i);
        let mut best: Option<(i32, Spot)> = None;
        for a in &self.sg().altars {
            let d = cheb((a.x, a.y), me);
            if best.map_or(true, |b| d < b.0) {
                best = Some((d, *a));
            }
        }
        best.map(|b| b.1)
    }
    fn beside_altar(&self, i: usize) -> bool {
        let me = self.sc_at(i);
        self.sg().altars.iter().any(|a| reach(a.x, a.y, a.w, a.h, me) == 1)
    }
    /// The altar would restore something (StealingCreationListeners.pray's check: prayer, summoning points, run energy).
    fn prayable(&self, i: usize) -> bool {
        let p = &self.p[i];
        p.prayer_points < p.fixed[PRAY] as f64 || self.sg().summ[i] < self.level(i, S_SUMMONING) || p.run_energy < 100.0
    }
    /// StealingCreationBarriers.siteClass: a kiln 5, an altar 2, a deposit its class while it holds clay.
    fn site_class(&self, k: usize) -> i32 {
        let g = self.sg();
        let r = &g.rings[k];
        r.deps.iter().filter(|&&d| g.deps[d].stock > 0).map(|&d| g.deps[d].class).fold(r.fixed, i32::max)
    }
    /// The nearest base of a free ring that guards something: ring, base.
    fn near_ring(&self, i: usize) -> Option<(usize, usize)> {
        let me = self.sc_at(i);
        let mut best: Option<(i32, (usize, usize))> = None;
        for (k, r) in self.sg().rings.iter().enumerate() {
            // a ring no nearer than the best so far changes nothing: its class is asked only of a nearer one
            let near = r.bases.iter().map(|b| cheb((b.x, b.y), me)).min();
            if r.bar.is_some() || best.is_some_and(|x| near.map_or(true, |d| d >= x.0)) || self.site_class(k) <= 0 {
                continue;
            }
            for (b, base) in r.bases.iter().enumerate() {
                let d = cheb((base.x, base.y), me);
                if best.map_or(true, |x| d < x.0) {
                    best = Some((d, (k, b)));
                }
            }
        }
        best.map(|b| b.1)
    }
    /// The first free ring with a base within a tile, and that base.
    fn ring_at(&self, i: usize) -> Option<(usize, usize)> {
        let me = self.sc_at(i);
        self.sg().rings.iter().enumerate().filter(|(_, r)| r.bar.is_none()).find_map(|(k, r)| r.bases.iter().position(|b| cheb((b.x, b.y), me) <= 1).map(|b| (k, b)))
    }
    /// StealingCreationBarriers.enemyInside: one of the other team stands within ring k or on it.
    fn enemy_inside(&self, k: usize, t: usize) -> bool {
        let (n, o) = (self.sg().n, self.sg().rings[k].origin);
        (0..n).any(|j| team(n, j) != t && self.sc_in(j) && { let l = self.sc_at(j); (o.0 + 1..=o.0 + 6).contains(&l.0) && (o.1 + 1..=o.1 + 6).contains(&l.1) })
    }
    /// The barrier classes it could build: four carried and the Construction for it (the best first).
    fn buildable(&self, i: usize) -> Vec<i32> {
        (1..=5).rev().filter(|&c| self.p[i].count(KINDS[BARRIER].item(c)) >= 4 && self.level(i, S_CONSTRUCTION) >= level_for(c)).collect()
    }
    /// The rings with a barrier standing, by their corner (x, then y).
    fn standing(&self) -> Vec<usize> {
        let g = self.sg();
        let mut v: Vec<usize> = (0..g.rings.len()).filter(|&k| g.rings[k].bar.is_some()).collect();
        v.sort_by_key(|&k| g.rings[k].origin);
        v
    }
    fn barrier_at(&self, i: usize, own: bool) -> Option<usize> {
        let (g, me, t) = (self.sg(), self.sc_at(i), team(self.sg().n, i));
        self.standing().into_iter().find(|&k| (g.rings[k].bar.unwrap().team == t) == own && g.rings[k].bases.iter().any(|b| cheb((b.x, b.y), me) <= 1))
    }
    fn near_barrier(&self, i: usize) -> Option<(usize, usize)> {
        let me = self.sc_at(i);
        let mut best: Option<(i32, (usize, usize))> = None;
        for k in self.standing() {
            for (b, base) in self.sg().rings[k].bases.iter().enumerate() {
                let d = cheb((base.x, base.y), me);
                if best.map_or(true, |x| d < x.0) {
                    best = Some((d, (k, b)));
                }
            }
        }
        best.map(|b| b.1)
    }
    fn repairable(&self, i: usize) -> Option<usize> {
        let k = self.barrier_at(i, true)?;
        let b = self.sg().rings[k].bar.unwrap();
        (b.hp < max_hp(b.class) && self.p[i].count(KINDS[BARRIER].item(b.class)) > 0).then_some(k)
    }
    /// Its team's nearest barrier door within a tile: ring, base.
    fn own_door(&self, i: usize) -> Option<(usize, usize)> {
        let (g, me, t) = (self.sg(), self.sc_at(i), team(self.sg().n, i));
        let mut best: Option<(i32, (usize, usize))> = None;
        for k in self.standing().into_iter().filter(|&k| g.rings[k].bar.unwrap().team == t) {
            for (b, base) in g.rings[k].bases.iter().enumerate() {
                let d = cheb((base.x, base.y), me);
                if base.id != CORNER && d <= 1 && best.map_or(true, |x| d < x.0) {
                    best = Some((d, (k, b)));
                }
            }
        }
        best.map(|b| b.1)
    }
    /// The best its team's store holds for take table k: the highest class, then the table's kind order.
    fn store_best(&self, i: usize, k: usize) -> Option<i32> {
        let kinds = TABLE_KINDS[k];
        let mut best: Option<((i32, i32), i32)> = None;
        for &(id, n) in &self.sg().stores[team(self.sg().n, i)] {
            let Some((kind, c)) = kind_of(id) else { continue };
            let Some(at) = kinds.iter().position(|&x| x == kind) else { continue };
            let rank = (c, -(at as i32));
            if n > 0 && best.map_or(true, |b| rank > b.0) {
                best = Some((rank, id));
            }
        }
        best.map(|b| b.1)
    }
    fn beside_take(&self, i: usize, k: usize) -> Option<Spot> {
        let (g, me) = (self.sg(), self.sc_at(i));
        let t = team(g.n, i);
        g.takes[t][k].filter(|s| reach(s.x, s.y, s.w, s.h, me) == 1 && g.team_at(me) == Some(t))
    }
    /// Its combat-time runs (a swing at it in the last ten seconds).
    fn in_combat(&self, i: usize) -> bool {
        self.sg().combat[i] >= self.tick
    }
    /// The focus it may pickpocket now (the listener's checks, and beside it).
    fn pickable(&self, i: usize) -> Option<usize> {
        let (g, f) = (self.sg(), self.foe(i));
        let ok = f != i && self.sc_in(f) && !self.sc_dying(f) && self.sc_sees(i, f) && team(g.n, f) != team(g.n, i) && g.team_at(self.sc_at(f)).is_none() && cheb(self.sc_at(f), self.sc_at(i)) <= 1
            && g.levels[f][S_THIEVING] <= g.levels[i][S_THIEVING] + 20 && !self.in_combat(i) && self.p[i].free_slots() > 0;
        ok.then_some(f)
    }

    /// Sc.masks for side i.
    pub fn sc_masks(&self, i: usize, out: &mut [i8]) {
        if !self.sc_live(i) {
            let mut k = 0;
            for &n in HEADS.iter() {
                for j in 0..n {
                    out[k] = (j == 0) as i8;
                    k += 1;
                }
            }
            return;
        }
        let mut k = 0;
        let mut put = |v: bool| {
            out[k] = v as i8;
            k += 1;
        };
        let walk = self.p[i].frozen_ticks(self.tick) == 0;
        let focus = self.focus_ok(i);
        let ground = self.grounds(i);
        put(true);
        for _ in 0..8 {
            put(walk);
        }
        put(walk && focus);
        // what is open needs only whether there is one, not the nearest (near_deposit, near_obstacle, near_ring)
        let mut class = [false; 6];
        for d in &self.sg().deps {
            if (1..=5).contains(&d.class) && !class[d.class as usize] && self.workable(i, d) {
                class[d.class as usize] = true;
            }
        }
        for c in 1..=5 {
            put(walk && class[c]);
        }
        put(walk && !self.sg().kilns.is_empty());
        put(walk);
        put(walk);
        put(walk && !ground.is_empty());
        put(walk && !self.sg().fogs.is_empty());
        put(walk && self.sg().obstacles.iter().any(|o| self.crossable(i, o)));
        put(walk && !self.sg().altars.is_empty());
        put(walk && self.sg().rings.iter().enumerate().any(|(k, r)| r.bar.is_none() && !r.bases.is_empty() && self.site_class(k) > 0));
        put(walk && self.sg().rings.iter().any(|r| r.bar.is_some()));
        let p = &self.p[i];
        let free = p.free_slots();
        let at_table = self.at_table(i);
        let any = p.inv.iter().any(|s| s.n > 0 && kind_of(s.id).is_some());
        let me = self.sc_at(i);
        let under = ground.iter().copied().find(|&g| { let it = &self.sg().items[g]; (it.x, it.y) == me });
        let space = under.is_some_and(|g| { let gi = &self.sg().items[g]; (it(gi.id).stackable && p.count(gi.id) > 0) || free > 0 });
        put(true);
        put(self.beside_deposit(i).is_some() && free > 0);
        put(at_table && any);
        put(at_table && any);
        put(self.food_slot(i).is_some() && p.hp < p.fixed[HP]);
        put(self.potion_slot(i).is_some());
        put(space);
        put(!self.better(i).is_empty());
        put(self.at_field(i).is_some());
        let held = |kinds: &[usize]| p.inv.iter().any(|s| s.n > 0 && kind_of(s.id).is_some_and(|k| kinds.contains(&k.0)));
        put(at_table && held(&[CLAY]));
        put(at_table && held(&PLOT_TOOLS));
        for k in 0..TABLES {
            put(self.store_best(i, k).is_some() && (walk || self.beside_take(i, k).is_some()));
        }
        put(self.beside_fog(i).is_some());
        put(self.beside_obstacle(i).is_some());
        put(self.beside_altar(i) && self.prayable(i));
        put(self.ring_at(i).is_some_and(|(k, _)| !self.enemy_inside(k, team(self.sg().n, i))) && !self.buildable(i).is_empty());
        put(self.repairable(i).is_some());
        put(self.own_door(i).is_some());
        put(self.barrier_at(i, false).is_some());
        put(self.pickable(i).is_some());
        put(self.summonable(i));
        put(self.storable(i));
        put(self.scrollable(i));
        put(self.fam_target(i).is_some());
        put(self.withdrawable(i));
        let kiln = self.beside_kiln(i);
        put(true);
        for &kind in MAKES.iter() {
            put(kiln && self.usable(i, kind) > 0);
        }
        let f = self.foe(i);
        let o = focus && self.sc_attackable(i, f);
        put(true);
        put(o);
        put(o && self.castable_k(i).is_some());
        put(true);
        let n = self.sg().n;
        let (near, k) = self.nearest_others(i);
        for s in 0..SLOTS {
            let j = near[s];
            put(s < k && team(n, j) != team(n, i) && !self.sc_dying(j));
        }
        let pts = p.prayer_points > 0.0;
        put(true);
        for pr in OVERHEADS {
            put(pts && p.fixed[PRAY] >= data().prayers[pr as usize].level);
        }
        put(true);
    }

    /// Sc.act for side i: one integer a head, in its order.
    pub fn sc_act(&mut self, i: usize, a: &[i32]) {
        if !self.sc_live(i) {
            return;
        }
        let tick = self.tick;
        let (t, n) = (a[4], self.sg().n);
        let (near, k) = self.nearest_others(i);
        if (1..=k as i32).contains(&t) {
            let j = near[t as usize - 1];
            if team(n, j) != team(n, i) && !self.sc_dying(j) {
                self.refocus_sc(i, j);
            }
        }
        match a[5] {
            pr @ 1..=3 => {
                let q = OVERHEADS[pr as usize - 1];
                let p = &mut self.p[i];
                if !p.praying(q) && p.prayer_points > 0.0 && p.fixed[PRAY] >= data().prayers[q as usize].level {
                    p.toggle(q);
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
        let (mut passed, mut wore) = (false, false);
        match a[1] {
            1 => {
                if let Some(d) = self.beside_deposit(i) {
                    if self.p[i].free_slots() > 0 {
                        self.gather(i, d);
                    }
                }
            }
            m @ 2..=3 => {
                if self.at_table(i) {
                    self.deposit(i, if m == 2 { 1 } else { 0 });
                }
            }
            4 => {
                if let Some(s) = self.food_slot(i) {
                    let id = self.p[i].inv[s].id;
                    let s = self.p[i].slot_of(id).unwrap();
                    self.packets.push(Packet::Item(i as u8, s as u8, id, 1));
                }
            }
            5 => {
                if let Some(s) = self.potion_slot(i) {
                    let id = self.p[i].inv[s].id;
                    let s = self.p[i].slot_of(id).unwrap();
                    self.packets.push(Packet::Item(i as u8, s as u8, id, 2));
                }
            }
            6 => {
                let me = self.sc_at(i);
                if let Some(k) = self.grounds(i).into_iter().find(|&k| { let it = &self.sg().items[k]; (it.x, it.y) == me }) {
                    self.pick_up(i, k);
                }
            }
            7 => {
                for s in self.better(i) {
                    let id = self.p[i].inv[s].id;
                    if let Some(s) = self.p[i].slot_of(id) {
                        self.packets.push(Packet::Item(i as u8, s as u8, id, 0));
                        wore = true;
                    }
                }
            }
            8 => {
                if let Some(fl) = self.at_field(i) {
                    self.pass(i, &fl);
                    passed = true;
                }
            }
            m @ 9..=10 => {
                if self.at_table(i) {
                    self.deposit(i, m as u8 - 7);
                }
            }
            m if (TAKE as i32..FOG as i32).contains(&m) => {
                let k = m as usize - TAKE;
                if let Some(id) = self.store_best(i, k) {
                    if self.beside_take(i, k).is_some() {
                        self.withdraw(i, id, if KINDS[kind_of(id).unwrap().0].stack { i32::MAX } else { 1 });
                    } else if let (Some(s), 0) = (self.sg().takes[team(self.sg().n, i)][k], self.p[i].frozen_ticks(tick)) {
                        self.packets.push(Packet::Walk(i as u8, s.x, s.y));
                        return;
                    }
                }
            }
            m if m == FOG as i32 => {
                if let Some(f) = self.beside_fog(i) {
                    let to = Self::fog_entry(f, self.sc_at(i));
                    self.force_move(i, to, 30);
                    passed = true;
                }
            }
            m if m == FOG as i32 + 1 => {
                if let Some(k) = self.beside_obstacle(i) {
                    let o = self.sg().obstacles[k];
                    let (me, (x0, y0, x1, y1)) = (self.sc_at(i), o.line);
                    // StealingCreationObstacles.across: over the line, at its place along it
                    let to = if y1 - y0 >= x1 - x0 { (if me.0 < x0 { x1 + 1 } else { x0 - 1 }, me.1.clamp(y0, y1)) } else { (me.0.clamp(x0, x1), if me.1 < y0 { y1 + 1 } else { y0 - 1 }) };
                    self.force_move(i, to, if o.rift { 60 } else { 45 });
                    gm(self).tally[i][T_CROSSED] += 1;
                    passed = true;
                }
            }
            m if m == FOG as i32 + 2 => {
                if self.beside_altar(i) && self.prayable(i) {
                    // StealingCreationListeners.pray: locked three ticks, prayer, summoning points and run energy full
                    let p = &mut self.p[i];
                    p.prayer_points = p.prayer_points.max(p.fixed[PRAY] as f64);
                    p.run_energy = 100.0;
                    let gm = gm(self);
                    gm.summ[i] = gm.summ[i].max(gm.levels[i][S_SUMMONING]);
                    gm.locked[i] = gm.locked[i].max(tick + 3);
                }
            }
            m if m == FOG as i32 + 3 => {
                if let (Some((k, _)), Some(&c)) = (self.ring_at(i).filter(|&(k, _)| !self.enemy_inside(k, team(self.sg().n, i))), self.buildable(i).first()) {
                    let site = self.site_class(k);
                    let all = self.buildable(i);
                    let class = all.iter().copied().filter(|&x| x <= site).max().unwrap_or(*all.last().unwrap_or(&c));
                    self.build(i, k, class);
                }
            }
            m if m == FOG as i32 + 4 => {
                if let Some(k) = self.repairable(i) {
                    self.repair(i, k);
                }
            }
            m if m == FOG as i32 + 5 => {
                if let Some((k, b)) = self.own_door(i) {
                    let (r, me) = (&self.sg().rings[k], self.sc_at(i));
                    let d = r.bases[b];
                    let (dx, dy) = match d.rot { 0 => (-1, 0), 1 => (0, 1), 2 => (1, 0), _ => (0, -1) };
                    self.p[i].teleport = Some(if r.encloses(me) { (d.x, d.y) } else { (d.x + dx, d.y + dy) });
                    passed = true;
                }
            }
            m if m == FOG as i32 + 6 => {
                if let Some(k) = self.barrier_at(i, false) {
                    self.bash(i, k);
                }
            }
            m if m == FOG as i32 + 7 => {
                if let Some(j) = self.pickable(i) {
                    self.pickpocket(i, j);
                }
            }
            m if m == SUMMON as i32 => self.summon(i),
            m if m == SUMMON as i32 + 1 => self.fam_store(i),
            m if m == SUMMON as i32 + 2 => self.fam_scroll(i),
            m if m == SUMMON as i32 + 3 => {
                if let Some(j) = self.fam_target(i) {
                    let k = self.sg().n + j;
                    self.attack_on(i, k);
                }
            }
            m if m == SUMMON as i32 + 4 => self.fam_withdraw(i),
            _ => {}
        }
        let mk = a[2];
        if (1..=MAKES.len() as i32).contains(&mk) && self.beside_kiln(i) {
            self.make(i, MAKES[mk as usize - 1]);
        }
        // a crossing under way or a door gone through; or the altar's lock, which refuses the walk and the attack
        if passed || g(self).locked[i] > tick {
            return;
        }
        let o = self.foe(i);
        let seen = self.sc_sees(i, o); // a walk to and an attack on the focus need it in view
        let go = a[0];
        let to = if self.p[i].frozen_ticks(tick) > 0 {
            None
        } else {
            match go {
                1..=8 => { let d = DIRS[go as usize - 1]; Some((self.p[i].x + d.0, self.p[i].y + d.1)) }
                9 => (seen && self.sc_in(o)).then(|| self.sc_at(o)),
                10..=14 => self.near_deposit(i, go - 9).map(|d| { let d = &self.sg().deps[d]; (d.x, d.y) }),
                15 => self.near_kiln(i).map(|k| (k.x, k.y)),
                16 => { let s = self.sg().tables[team(self.sg().n, i)]; Some((s.x, s.y)) }
                17 => { let inside = self.sg().team_at(self.sc_at(i)) == Some(team(self.sg().n, i)); self.near_field(i).map(|fl| Self::front(&fl, inside)) }
                18 => self.grounds(i).first().map(|&k| { let it = &self.sg().items[k]; (it.x, it.y) }),
                19 => self.near_fog(i).map(|f| Self::fog_entry(f, self.sc_at(i))),
                20 => self.near_obstacle(i).map(|k| { let o = &self.sg().obstacles[k]; (o.x, o.y) }),
                21 => self.near_altar(i).map(|a| (a.x, a.y)),
                22 => self.near_ring(i).map(|(k, b)| { let s = &self.sg().rings[k].bases[b]; (s.x, s.y) }),
                23 => self.near_barrier(i).map(|(k, b)| { let s = &self.sg().rings[k].bases[b]; (s.x, s.y) }),
                _ => None,
            }
        };
        if let Some((x, y)) = to {
            self.packets.push(Packet::Walk(i as u8, x, y));
            return;
        }
        let fighting = self.sc_attacking_on(i, o);
        match a[3] {
            1 => {
                if seen && self.sc_attackable(i, o) && (wore || !fighting) {
                    self.packets.push(Packet::Attack(i as u8)); // behind the wields that clear it
                }
            }
            2 => {
                if seen && self.sc_attackable(i, o) {
                    if let Some(j) = self.castable_k(i) {
                        self.packets.push(Packet::Cast(i as u8, (CASTS + j) as u8));
                    }
                }
            }
            _ => {}
        }
    }

    /// Duel.refocus: side i's partner from now on o.
    fn refocus_sc(&mut self, i: usize, o: usize) {
        if self.foe(i) == o {
            return;
        }
        let (food, combo, doses, weapon) = { let q = &self.p[o]; let ob = &q.build; (q.count(ob.food), q.count(ob.combo), q.all_doses(ob), q.weapon()) };
        let p = &mut self.p[i];
        p.foe = o as u8;
        p.last_opp = (food + combo, doses, weapon);
        (p.opp_food, p.opp_combo, p.opp_doses) = (food, combo, doses);
    }

    /// StealingCreationGame.gather: the fragments' clay at once, else the gather pulse (what it was doing stops).
    fn gather(&mut self, i: usize, d: usize) {
        let dep = self.sg().deps[d];
        if dep.stock <= 0 {
            return;
        }
        if dep.plot == 4 {
            take(self, i, d);
            return;
        }
        let tool = self.tool_class(i, PLOT_TOOLS[dep.plot]);
        let tick = self.tick;
        self.p[i].clear_pulse(tick);
        self.p[i].current = 3;
        let gm = gm(self);
        gm.gen += 1;
        gm.gather[i] = (gm.gen, d as u16, tool, 0);
        let gen = gm.gen;
        self.q.push(Pulse::ScGather(i as u8, gen));
    }

    /// StealingCreationGame.deposit by its mode (0 ALL, 1 ALL_BUT_KIT, 2 CLAY, 3 TOOLS): all but the best tools (and with
    /// the kit the food, potions, its weapon's ammunition), the clay alone, or the tools alone but the best; into the team's
    /// store.
    fn deposit(&mut self, i: usize, mode: u8) {
        let kit = mode == 1;
        let p = &self.p[i];
        let mut kept = [false; 28];
        for (plot, &tool) in PLOT_TOOLS.iter().enumerate().filter(|_| mode != 2) {
            let level = self.level(i, PLOT_SKILL[plot]);
            let mut best: Option<(usize, i32)> = None;
            for s in 0..28 {
                if p.inv[s].n == 0 {
                    continue;
                }
                let c = KINDS[tool].class_of(p.inv[s].id);
                if c > 0 && level >= level_for(c) && best.map_or(true, |b| c > b.1) {
                    best = Some((s, c));
                }
            }
            if let Some(b) = best {
                kept[b.0] = true;
            }
        }
        if kit {
            let ammo: &[usize] = match self.weapon_of(i).map(|w| w.0) { Some(BOW) => &[ARROWS], Some(STAFF) => &[ELEMENTAL, CATALYTIC], _ => &[] };
            for s in 0..28 {
                if p.inv[s].n > 0 && kind_of(p.inv[s].id).is_some_and(|k| k.0 == FOOD || k.0 == POTION || ammo.contains(&k.0)) {
                    kept[s] = true;
                }
            }
        }
        let (mut points, mut clay) = (0, 0);
        let t = team(self.sg().n, i);
        for s in 0..28 {
            let slot = self.p[i].inv[s];
            if slot.n == 0 || kept[s] {
                continue;
            }
            let Some((kind, c)) = kind_of(slot.id) else { continue };
            if mode == 2 && kind != CLAY || mode == 3 && !PLOT_TOOLS.contains(&kind) {
                continue;
            }
            // Container.remove: the first slot that holds it
            let at = self.p[i].slot_of(slot.id).unwrap();
            let n = self.p[i].inv[at].n.min(slot.n);
            self.p[i].put(at, Slot::default());
            store_add(gm(self), t, slot.id, n);
            points += worth(kind, c, slot.n);
            if kind == CLAY {
                clay += n;
            }
        }
        if points != 0 {
            gm(self).add_score(i, points);
        }
        let gm = gm(self);
        gm.tally[i][T_DEPOSITED] += clay;
        if clay > 0 && DRILLS[gm.roster.drill as usize] == "gather" {
            gm.goals[t] += 1; // R21's gather drill: clay home
        }
    }

    /// StealingCreationKiln.makeMany(1): one clay of the best usable class into the kind, its points.
    fn make(&mut self, i: usize, kind: usize) {
        let c = self.usable(i, kind);
        if c == 0 {
            return;
        }
        let (id, n) = (KINDS[kind].item(c), KINDS[kind].made(c));
        let clay = KINDS[CLAY].item(c);
        let p = &mut self.p[i];
        let Some(s) = p.slot_of(clay) else { return };
        p.put(s, Slot::default());
        // Container.add: a stack joins its own, else the first free slot (the clay's own, freed)
        let fits = (it(id).stackable && p.count(id) > 0) || p.free_slots() > 0;
        if !fits {
            p.add(clay, 1, None);
            return;
        }
        p.add(id, n, None);
        gm(self).add_score(i, 15 * c);
        gm(self).tally[i][T_MADE] += 1;
    }

    /// StealingCreationGame.withdraw: `count` of the item from its team's store (as many as the store and, but for a stack, the
    /// pack hold), which costs what depositing them paid.
    fn withdraw(&mut self, i: usize, id: i32, count: i32) {
        let t = team(self.sg().n, i);
        let Some(e) = self.sg().stores[t].iter().position(|x| x.0 == id) else { return };
        let have = self.sg().stores[t][e].1;
        let (kind, c) = kind_of(id).unwrap();
        let n = if KINDS[kind].stack { count.min(have) } else { count.min(have).min(self.p[i].free_slots() as i32) };
        if n <= 0 || (!KINDS[kind].stack && self.p[i].free_slots() == 0) || (KINDS[kind].stack && self.p[i].count(id) == 0 && self.p[i].free_slots() == 0) {
            return;
        }
        self.p[i].add(id, n, None);
        let gm = gm(self);
        if have - n <= 0 {
            gm.stores[t].remove(e);
        } else {
            gm.stores[t][e].1 = have - n;
        }
        gm.add_score(i, -worth(kind, c, n));
    }

    /// SceneryBuilder.replace of the scenery at (x, y) (its type and rotation) by another id: the old one's flags off, the
    /// new one's on.
    fn reflag(&mut self, x: i32, y: i32, kind: i32, rot: i32, old: i32, new: i32) {
        let c = catalogue();
        let g = gm(self);
        for &(dx, dy, cf, pf) in c.masks.get(&(old, kind, rot)).map_or(&[][..], |v| &v[..]) {
            g.ground.reflag(x + dx, y + dy, (cf, pf), (0, 0));
        }
        for &(dx, dy, cf, pf) in c.masks.get(&(new, kind, rot)).map_or(&[][..], |v| &v[..]) {
            g.ground.reflag(x + dx, y + dy, (0, 0), (cf, pf));
        }
    }
    fn reflag_base(&mut self, b: Base, old: i32, new: i32) {
        self.reflag(b.x, b.y, b.kind, b.rot, old, new);
    }

    /// StealingCreationBarriers.build: four barriers of the class out of the pack, each base its built piece.
    fn build(&mut self, i: usize, k: usize, class: i32) {
        let id = KINDS[BARRIER].item(class);
        for _ in 0..4 {
            let s = self.p[i].slot_of(id).unwrap();
            self.p[i].put(s, Slot::default());
        }
        let t = team(self.sg().n, i);
        let gm = gm(self);
        gm.built += 1;
        gm.tally[i][T_BARRIERS] += 1;
        let bar = Barrier { team: t, class, hp: max_hp(class), state: 0, repairs: 0, serial: gm.built };
        gm.rings[k].bar = Some(bar);
        for b in self.sg().rings[k].bases.clone() {
            self.reflag_base(b, b.id, built_id(&bar, &b));
        }
    }

    /// StealingCreationBarriers.show: the pillars cracked to the damage state.
    fn show(&mut self, k: usize, state: i32) {
        let bar = self.sg().rings[k].bar.unwrap();
        if bar.state == state {
            return;
        }
        let now = Barrier { state, ..bar };
        for b in self.sg().rings[k].bases.clone().into_iter().filter(|b| b.id == CORNER) {
            self.reflag_base(b, built_id(&bar, &b), built_id(&now, &b));
        }
        gm(self).rings[k].bar = Some(now);
    }

    /// StealingCreationBarriers.damage: its hit points down, cracked at each quarter, at none it falls (each piece its base again).
    fn damage(&mut self, k: usize, amount: i32) {
        let mut bar = self.sg().rings[k].bar.unwrap();
        bar.hp -= amount;
        gm(self).rings[k].bar = Some(bar);
        if bar.hp > 0 {
            self.show(k, state_of(bar.hp, max_hp(bar.class)));
            return;
        }
        for b in self.sg().rings[k].bases.clone() {
            self.reflag_base(b, built_id(&bar, &b), b.id);
        }
        gm(self).rings[k].bar = None;
    }

    /// StealingCreationBarriers.repair: one barrier of its class back on, a quarter of its hit points.
    fn repair(&mut self, i: usize, k: usize) {
        let mut bar = self.sg().rings[k].bar.unwrap();
        let s = self.p[i].slot_of(KINDS[BARRIER].item(bar.class)).unwrap();
        self.p[i].put(s, Slot::default());
        let max = max_hp(bar.class);
        bar.hp = (bar.hp + max / 4).min(max);
        bar.repairs += 1;
        gm(self).rings[k].bar = Some(bar);
        gm(self).tally[i][T_REPAIRS] += 1;
        self.show(k, state_of(bar.hp, max));
    }

    /// StealingCreationBarriers.attack: its pulse (a Pulse(4) on the barrier's door), what it was doing stops.
    fn bash(&mut self, i: usize, k: usize) {
        let tick = self.tick;
        let bar = self.sg().rings[k].bar.unwrap();
        self.p[i].clear_pulse(tick);
        self.p[i].current = 5;
        let gm = gm(self);
        gm.gen += 1;
        gm.bash[i] = (gm.gen, k as u16, bar.serial, bar.repairs, 0);
        let gen = gm.gen;
        self.q.push(Pulse::ScBash(i as u8, gen));
    }

    /// The pickpocket listener past its checks: one of the other's clay items, by the Thieving roll (a failure costs nothing).
    fn pickpocket(&mut self, i: usize, j: usize) {
        let loot: Vec<usize> = (0..28).filter(|&s| self.p[j].inv[s].n > 0 && kind_of(self.p[j].inv[s].id).is_some()).collect();
        if loot.is_empty() {
            return;
        }
        let (mine, theirs) = (self.level(i, S_THIEVING), self.level(j, S_THIEVING));
        let chance = skill_chance(60.0, 240.0, mine + 20 - theirs.min(mine + 20));
        // ThreadLocalRandom.nextDouble(1, 100)
        let roll = { let r = self.t.next_double() * 99.0 + 1.0; if r >= 100.0 { f64::from_bits(100f64.to_bits() - 1) } else { r } };
        if roll > chance {
            return;
        }
        let it = self.p[j].inv[loot[self.r.random(loot.len() as i32) as usize]];
        let at = self.p[j].slot_of(it.id).unwrap();
        self.p[j].put(at, Slot::default());
        self.p[i].add(it.id, it.n, None);
        let t = team(self.sg().n, i);
        let gm = gm(self);
        gm.tally[i][T_PICKED] += 1;
        if DRILLS[gm.roster.drill as usize] == "raid" {
            gm.goals[t] += 1; // R21's raid drill: a pocket picked
        }
    }

    /// PickupHandler.take: the clay underfoot into the pack, gone from the ground.
    fn pick_up(&mut self, i: usize, k: usize) {
        let gi = self.sg().items[k];
        let p = &mut self.p[i];
        let space = (it(gi.id).stackable && p.count(gi.id) > 0) || p.free_slots() > 0;
        if !space {
            return;
        }
        p.add(gi.id, gi.n, None);
        gm(self).items.remove(k);
    }

    /// The force field's Pass-through (forceMove to DoorActionHandler.getEndLocation): held two ticks and a delay, across.
    fn pass(&mut self, i: usize, fl: &Spot) {
        let me = self.sc_at(i);
        let l = (fl.x, fl.y);
        let to = match fl.rot {
            0 => if me.0 >= l.0 { (l.0 - 1, l.1) } else { l },
            1 => if me.1 <= l.1 { (l.0, l.1 + 1) } else { l },
            2 => if me.0 <= l.0 { (l.0 + 1, l.1) } else { l },
            _ => if me.1 >= l.1 { (l.0, l.1 - 1) } else { l },
        };
        self.force_move(i, to, 30);
    }

    /// forceMove(player, its tile, `to`, 0, `cycles`): held (delayEntity's locks) until it lands, a tick after it has stood
    /// still (finishedMoving) once its tick comes. A walk under way keeps them from landing, so they queue on, as many as come.
    fn force_move(&mut self, i: usize, to: (i32, i32), cycles: i32) {
        let tick = self.tick;
        let start = tick + 1;
        // StealingCreation.cycles: the client's cycles at the source game's 600 ms tick, then the world's cyclesToTicks
        let cycles = (cycles as f64 * (self.sg().cycles * 20) as f64 / 600.0).ceil();
        let arrive = start + (cycles / self.sg().cycles as f64).ceil() as i32;
        let gm = gm(self);
        gm.pass[i].push((arrive, to));
        gm.locked[i] = tick + (arrive - tick) + 1;
    }

    // ---- what it sees ----

    /// Sc.arrays: side i's row and masks; a side out of the game waits (Sc.waiting).
    pub fn sc_observe(&self, i: usize, row: &mut [f32], mask: &mut [i8]) {
        if !self.sc_in(i) {
            row.fill(0.0);
            self.sc_masks(i, mask);
            return;
        }
        let gm = self.sg();
        let (n, tick, me) = (gm.n, self.tick, self.sc_at(i));
        let t = team(n, i);
        let p = &self.p[i];
        let f = self.foe(i);
        let w = self.weapon_of(i);
        let style = self.style_cols(i);
        let mut v: Vec<f64> = Vec::with_capacity(ROW);
        v.extend([1.0, p.hp as f64 / p.fixed[HP].max(1) as f64, p.prayer_points / 99.0, p.run_energy / 100.0, me.0 as f64 / SPAN, me.1 as f64 / SPAN,
            b(gm.team_at(me) == Some(t)), b(gm.in_fog(me)), b(p.frozen_ticks(tick) > 0), gm.game_seconds() as f64 / GAME_SECONDS,
            gm.scores[i] as f64 / 10000.0, p.free_slots() as f64 / 28.0]);
        for c in 1..=5 {
            v.push(self.clay(i, c) as f64 / 28.0);
        }
        let quiver = if p.equip[13].n > 0 && kind_of(p.equip[13].id).is_some_and(|k| k.0 == ARROWS) { p.equip[13].n } else { 0 };
        v.extend([self.kind_count(i, FOOD) as f64 / 28.0, self.kind_count(i, POTION) as f64 / 28.0, (self.kind_count(i, ARROWS) + quiver) as f64 / 300.0,
            self.kind_count(i, ELEMENTAL) as f64 / 300.0, self.kind_count(i, CATALYTIC) as f64 / 300.0]);
        v.extend(style);
        let gather = PLOT_SKILL.iter().map(|&s| gm.levels[i][s]).max().unwrap();
        v.extend([w.map_or(0, |x| x.1) as f64 / 5.0, self.armour(i) as f64 / 15.0, gather as f64 / 99.0]);
        for s in [ATT, STR, DEF, RNG, MAG] {
            v.push(p.fixed[s] as f64 / 99.0);
        }
        for kind in [PICKAXE, HATCHET, HARPOON, NET] {
            v.push(self.tool_class(i, kind) as f64 / 5.0);
        }
        let es = self.enemies(i);
        v.extend([b(self.sc_dying(i)), es.clone().filter(|&j| self.sc_in(j) && self.sc_sees(i, j) && self.sc_attacking_on(j, i)).count() as f64 / TEAM as f64, b(self.focus_ok(i))]);
        for pr in OVERHEADS {
            v.push(b(p.praying(pr)));
        }
        v.extend([b(self.beside_deposit(i).is_some()), b(self.beside_kiln(i)), b(self.at_table(i)), b(p.current == 3)]);
        v.extend([b(self.in_combat(i)), self.kind_count(i, BARRIER) as f64 / 28.0, gm.summ[i] as f64 / 99.0, b(self.beside_fog(i).is_some()), b(self.beside_obstacle(i).is_some()),
            b(self.beside_altar(i)), b(self.ring_at(i).is_some()), b(self.barrier_at(i, true).is_some() || self.barrier_at(i, false).is_some()), b(p.current == 5)]);
        // its clay familiar (its class, hitpoints, load, fighting), the pouch it may summon, its scrolls
        if self.fam_up(i) {
            let (fm, q) = (&gm.fams[i], &self.p[n + i]);
            v.extend([1.0, fm.class as f64 / 5.0, q.hp as f64 / data().npc(fam_data()[fm.class as usize - 1].0).hp.max(1) as f64, self.fam_load(i) as f64 / 24.0, b(q.attacking())]);
        } else {
            v.extend([0.0; 5]);
        }
        v.extend([self.pouch_class(i) as f64 / 5.0, p.count(FAM_SCROLL) as f64 / 28.0]);
        // R21: its role's token
        let mut tok = [0.0; ROLE_COLS];
        roles().token(gm.roster.roles[i], &mut tok);
        v.extend(tok);
        let near = self.near_deposits(i);
        for c in 1..=5 {
            match near[c] {
                Some(d) => { let d = &gm.deps[d]; v.extend([1.0, (d.x - me.0) as f64 / SPAN, (d.y - me.1) as f64 / SPAN, cheb((d.x, d.y), me) as f64 / SPAN, d.stock as f64 / 50.0]) }
                None => v.extend([0.0; PLACE]),
            }
        }
        for s in [self.near_kiln(i), Some(gm.tables[t])] {
            match s {
                Some(s) => v.extend([(s.x - me.0) as f64 / SPAN, (s.y - me.1) as f64 / SPAN, cheb((s.x, s.y), me) as f64 / SPAN]),
                None => v.extend([0.0; 3]),
            }
        }
        match self.grounds(i).first() {
            Some(&k) => { let it = &gm.items[k]; v.extend([1.0, (it.x - me.0) as f64 / SPAN, (it.y - me.1) as f64 / SPAN, cheb((it.x, it.y), me) as f64 / SPAN]) }
            None => v.extend([0.0; 4]),
        }
        // the fog, the obstacles, the altar, the rings and barriers (there is one, dx, dy, distance; what more each says)
        let at = |v: &mut Vec<f64>, l: Option<((i32, i32), i32)>, more: &[f64]| match l {
            Some((l, d)) => { v.extend([1.0, (l.0 - me.0) as f64 / SPAN, (l.1 - me.1) as f64 / SPAN, d as f64 / SPAN]); v.extend(more) }
            None => v.extend(std::iter::repeat(0.0).take(4 + more.len())),
        };
        at(&mut v, self.near_fog(i).map(|f| (Self::fog_entry(f, me), Self::fog_dist(f, me))), &[]);
        let ob = self.near_obstacle(i).map(|k| gm.obstacles[k]);
        at(&mut v, ob.map(|o| ((o.x, o.y), cheb((o.x, o.y), me))), &[ob.map_or(0.0, |o| b(o.rift))]);
        at(&mut v, self.near_altar(i).map(|a| ((a.x, a.y), cheb((a.x, a.y), me))), &[]);
        let ring = self.near_ring(i);
        at(&mut v, ring.map(|(k, x)| { let s = gm.rings[k].bases[x]; ((s.x, s.y), cheb((s.x, s.y), me)) }), &[ring.map_or(0, |(k, _)| self.site_class(k)) as f64 / 5.0]);
        let bar = self.near_barrier(i);
        let bm = bar.map(|(k, _)| gm.rings[k].bar.unwrap());
        at(&mut v, bar.map(|(k, x)| { let s = gm.rings[k].bases[x]; ((s.x, s.y), cheb((s.x, s.y), me)) }),
            &[bm.map_or(0.0, |x| b(x.team == t)), bm.map_or(0.0, |x| x.hp as f64 / max_hp(x.class) as f64), bm.map_or(0, |x| x.class) as f64 / 5.0]);
        for k in 0..TABLES {
            v.push(self.store_best(i, k).map_or(0, |id| kind_of(id).unwrap().1) as f64 / 5.0);
        }
        let standing = |own: bool| gm.rings.iter().filter(|r| r.bar.is_some_and(|x| (x.team == t) == own)).count() as f64 / 10.0;
        v.extend([standing(true), standing(false)]);
        // the nearest familiar of the other team's: its hitpoints' share, its class
        match self.enemy_fams(i).first() {
            Some(&j) => {
                let (fm, q) = (&gm.fams[j], &self.p[n + j]);
                let l = (q.x, q.y);
                let most = data().npc(fam_data()[fm.class as usize - 1].0).hp.max(1) as f64;
                v.extend([1.0, (l.0 - me.0) as f64 / SPAN, (l.1 - me.1) as f64 / SPAN, cheb(l, me) as f64 / SPAN, q.hp as f64 / most, fm.class as f64 / 5.0]);
            }
            None => v.extend([0.0; 6]),
        }
        let (near, k) = self.nearest_others(i);
        for s in 0..SLOTS {
            if s >= k {
                v.extend([0.0; SLOT]);
                continue;
            }
            let j = near[s];
            let o = &self.p[j];
            let them = self.sc_at(j);
            v.extend([1.0, b(team(n, j) != t), b(j == f), (them.0 - me.0) as f64 / SPAN, (them.1 - me.1) as f64 / SPAN, cheb(them, me) as f64 / SPAN, o.hp as f64 / o.fixed[HP].max(1) as f64]);
            v.extend(self.style_cols(j));
            v.extend([self.weapon_of(j).map_or(0, |x| x.1) as f64 / 5.0, self.armour(j) as f64 / 15.0, b(gm.team_at(them).is_some()), b(gm.in_fog(them)),
                b(self.sc_attacking_on(j, i)), b(self.sc_dying(j)), self.sc_carried(j) as f64 / 28.0, b(self.fam_up(j))]);
        }
        for s in 0..SLOTS {
            if s >= k {
                v.extend([0.0; PLAYER]);
                continue;
            }
            let o = &self.p[near[s]];
            if team(n, near[s]) == t {
                v.extend(crate::build::mate(self.sc_styles(near[s]), &o.fixed).map(|x| x as f64));
                v.extend([0.0; PLAYER - MATE]);
            } else {
                v.extend((0..SHOWN).map(|k| (o.shown >> k & 1) as f64));
                v.extend([0.0; MATE - SHOWN]);
                let summoning = gm.levels[near[s]][S_SUMMONING] / 8; // Properties.getCurrentCombatLevel's, over the combat stats'
                v.push((crate::bounty::combat_level(&o.fixed) + summoning) as f64 / 126.0);
                v.extend(PROTECT.map(|q| b(o.praying(q))));
            }
        }
        // the build entry: what it wears and the spell it could cast, against its focus in view, else the nearest of the
        // other team in view
        let foe = if self.focus_ok(i) { Some(f) } else { near[..k].iter().copied().find(|&j| team(n, j) != t && !self.sc_dying(j)) };
        let spell = self.castable_k(i).map(|j| data().casts[j].base);
        let mut styles = [(0.0, 0); 3];
        if let Some(o) = foe {
            match w.map(|w| w.0) {
                Some(BOW) => styles[1] = self.as_worn(i, o, 1, 0),
                Some(_) => styles[0] = self.as_worn(i, o, 0, 0),
                None => {}
            }
            styles[2] = spell.map_or((0.0, 0), |most| self.as_worn(i, o, 2, most));
        }
        v.extend(crate::build::block(&p.fixed, styles, false, false).map(|x| x as f64));
        let clay_of = |tt: usize| (0..n).filter(|&j| team(n, j) == tt && gm.in_game[j]).map(|j| self.sc_carried(j)).sum::<i32>() as f64 / 50.0;
        v.extend([clay_of(t), clay_of(1 - t)]);
        debug_assert_eq!(v.len(), ROW);
        for (k, x) in v.iter().enumerate() {
            row[k] = *x as f32;
        }
        self.sc_masks(i, mask);
    }

    // ---- an episode ----

    /// Env.reset's and restart's fixture for every seat (Sc.fixture: duel_macro_mixed's draw, the skills' level after it,
    /// the standard book), each one's first focus (the first of the other team).
    /// R21: each seat in its role's kit (each game's rosters drawn first when they are), its role's skills after the draw.
    fn sc_setup(&mut self, base: (i32, i32)) -> [[i32; NSKILLS]; MAX] {
        let n = self.seats();
        if self.sg().roster.draw {
            for t in 0..2 {
                let seats: Vec<usize> = (0..n).filter(|&i| team(n, i) == t).collect();
                let drawn = roles().draw(seats.len(), &mut gm(self).roster.rng);
                for (&i, &k) in seats.iter().zip(&drawn) {
                    gm(self).roster.roles[i] = k;
                }
            }
        }
        for i in 0..n {
            let k = self.sg().roster.roles[i];
            if k >= 0 && (self.sg().roster.draw || self.p[i].kit < 0) {
                self.p[i].kit = roles().roles[k as usize].kit;
            }
        }
        let mut levels = [[0; NSKILLS]; MAX];
        for i in 0..n {
            self.mixed_setup(i, (OUTSIDE.0 - base.0 + (i % 5) as i32, OUTSIDE.1 - base.1 + (i / 5) as i32), usize::MAX);
            levels[i] = [LEVELS[self.r.random(LEVELS.len() as i32) as usize]; NSKILLS];
            let k = self.sg().roster.roles[i];
            if k >= 0 && self.p[i].kit == roles().roles[k as usize].kit {
                levels[i] = role_skills()[k as usize];
            }
            if let Some(own) = self.p[i].skills {
                levels[i] = own;
            }
            let p = &mut self.p[i];
            p.agility = levels[i][S_AGILITY];
            p.ancient = p.fixed[MAG] >= ANCIENT_LEVEL;
            p.origin = Some(base);
            let f = if i < n / 2 { n / 2 } else { 0 } as u8;
            (p.foe, p.target, p.watch_v) = (f, f, f);
        }
        levels
    }

    /// Sc.start: a new game from the set's rolls (StealingCreationGame: the plan, the arena; start: each player into it,
    /// its own items put away, the team cape on, to a tile of its base), the clock's pulse after.
    fn sc_start(&mut self, base: (i32, i32), levels: [[i32; NSKILLS]; MAX], ticks: i32, tick_ms: i32) {
        let n = self.seats();
        let plan = plan(&mut self.r, size_for(n));
        // start(): each base's mystic made (NPC.init draws once from the game's generator)
        for _ in 0..2 {
            self.r.next_int(1 << 16);
        }
        let roster = self.sg().roster;
        let ticks = if roster.drill > 0 { DRILL_TICKS[roster.drill as usize] } else { ticks };
        let mut gm = Game::build(n, plan, base, levels, ticks, tick_ms);
        gm.roster = roster;
        self.ground = None; // it borrows the game replaced here: re-pointed at the new game's below
        self.sc = Some(Box::new(gm));
        self.sight.clear(); // a new game's views start empty (Sc.start's)
        if roster.scripted[..n].iter().any(|&s| s) {
            self.sc_profiles();
        }
        self.ground = Some(unsafe { &*(self.sg().ground.as_ref() as *const Ground) });
        let tick = self.tick;
        let side = self.sg().size as i32 * 8;
        for i in 0..n {
            let t = team(n, i);
            let room = self.sg().roomy[t].len() as i32;
            let at = if room > 0 { let k = self.t.next_int(room) as usize; self.sg().roomy[t][k] } else { (0, 0) };
            let p = &mut self.p[i];
            p.clear_pulse(tick);
            (p.inv, p.cnt, p.free) = ([Slot::default(); 28], [0; NCLASS], 28);
            p.equip = [Slot::default(); 14];
            p.equip[1] = Slot { id: if t == 0 { 14387 } else { 14389 }, n: 1 };
            p.worn_changed(true);
            p.run = true;
            p.teleport = Some(at);
            // the arena zone's move rule: inside the arena, into the other team's base never (its own any way)
            let o = if t == 0 { side - 8 } else { 0 };
            p.fence = Some([0, 0, side - 1, side - 1, o, o, o + 7, o + 7]);
        }
        // each seat's clay familiar's side (n + seat), none summoned: kept from game to game, so a pulse or hit of an old
        // one still queued finds it gone
        while self.p.len() < 2 * n {
            let mut q = Fighter::new(-1);
            q.index = u16::MAX;
            self.p.push(q);
        }
        self.q.push(Pulse::Sc);
        if roster.drill > 0 {
            self.sc_drill_start();
        }
    }

    /// The game's seats (its familiars' sides follow them).
    fn seats(&self) -> usize {
        self.sc.as_deref().map_or(self.p.len(), |g| g.n)
    }

    // ---- the clay familiars (Sc's) ----

    /// Its clay familiar while it stands (not in its death).
    fn fam_up(&self, s: usize) -> bool {
        let fm = &self.sg().fams[s];
        fm.on && fm.dying < 0
    }
    fn fam_load(&self, s: usize) -> usize {
        self.sg().fams[s].load.iter().filter(|x| x.n > 0).count()
    }
    /// The best pouch class it carries and may summon: its Summoning, the level and the points.
    fn pouch_class(&self, i: usize) -> i32 {
        let (lv, pts) = (self.level(i, S_SUMMONING), self.sg().summ[i]);
        (1..=5).rev().find(|&c| self.p[i].count(KINDS[POUCH].item(c)) > 0 && lv >= level_for(c) && pts >= level_for(c)).unwrap_or(0)
    }
    /// A summon would go through: no follower, out of the fog, a pouch it may, a place beside it for the familiar.
    fn summonable(&self, i: usize) -> bool {
        !self.sg().fams[i].on && !self.sg().in_fog(self.sc_at(i)) && self.pouch_class(i) > 0 && spawn_location(self, i).is_some()
    }
    fn storable(&self, i: usize) -> bool {
        let fm = &self.sg().fams[i];
        self.fam_up(i) && fm.load[..FAM_CAPACITY[fm.class as usize - 1]].iter().any(|x| x.n == 0) && (1..=5).any(|c| self.clay(i, c) > 0)
    }
    fn scrollable(&self, i: usize) -> bool {
        self.fam_up(i) && self.fam_load(i) > 0 && self.p[i].count(FAM_SCROLL) > 0
    }
    /// The summoning orb's Take BoB would move something (SummoningTabListener: the familiar seen and within 15 tiles,
    /// Location.withinDistance's straight line, carrying something), with room in the pack.
    fn withdrawable(&self, i: usize) -> bool {
        let ((fx, fy), (x, y)) = (at(self, self.sg().n + i), self.sc_at(i));
        self.fam_up(i) && !self.sg().fams[i].invisible && (fx - x) * (fx - x) + (fy - y) * (fy - y) <= 15 * 15 && self.fam_load(i) > 0 && self.p[i].free_slots() > 0
    }
    /// BurdenBeast.withdrawAll: its load in its slots' order, each into the pack's first free slot while one is free.
    fn fam_withdraw(&mut self, i: usize) {
        if !self.withdrawable(i) {
            return;
        }
        for k in 0..self.sg().fams[i].load.len() {
            let x = self.sg().fams[i].load[k];
            if x.n == 0 || self.p[i].free_slots() == 0 {
                continue;
            }
            self.p[i].add(x.id, x.n, None);
            gm(self).fams[i].load[k] = Slot::default();
        }
    }
    /// The other team's familiars standing, by seat, nearest first (ties to the lower seat).
    fn enemy_fams(&self, i: usize) -> Vec<usize> {
        let (me, n) = (self.sc_at(i), self.sg().n);
        let mut v: Vec<(i32, usize)> = self.enemies(i).filter(|&j| self.fam_up(j) && fam_seen(self.sg(), i, j)).map(|j| (cheb(at(self, n + j), me), j)).collect();
        v.sort_unstable();
        v.into_iter().map(|x| x.1).collect()
    }
    /// The nearest familiar of the other team's it may attack now (ClayFamiliar.isAttackable), within FAMILIAR_REACH.
    fn fam_target(&self, i: usize) -> Option<usize> {
        let (me, n) = (self.sc_at(i), self.sg().n);
        self.enemy_fams(i).into_iter().find(|&j| cheb(at(self, n + j), me) <= FAMILIAR_REACH && fam_open_to(self, j, i))
    }

    /// StealingCreationFamiliars.summon: the best pouch it may spent, its familiar beside it in its combat form, following.
    fn summon(&mut self, i: usize) {
        if !self.summonable(i) {
            return;
        }
        let c = self.pouch_class(i);
        let Some(spot) = spawn_location(self, i) else { return };
        let slot = self.p[i].slot_of(KINDS[POUCH].item(c)).unwrap();
        self.p[i].put(slot, Slot::default());
        let d = data().npc(fam_data()[c as usize - 1].0);
        let mut q = Fighter::new(-1);
        q.index = u16::MAX;
        (q.fixed, q.dynamic, q.hp, q.bonus, q.attack_speed) = (d.levels, d.levels, d.hp, d.bonus, d.speed);
        (q.style, q.bonus_type, q.cstyle) = (crate::formulas::CONTROLLED, d.bonus_type, 0);
        (q.x, q.y) = spot;
        (q.target, q.foe, q.watch_v) = (i as u8, i as u8, i as u8);
        let k = self.sg().n + i;
        self.p[k] = q;
        let gm = gm(self);
        gm.fam_seq += 1;
        // its SkillRestore runs from the tick after its first (the timer's first run is a tick past its registration)
        gm.fams[i] = Fam { on: true, class: c, seq: gm.fam_seq, ticks: FAM_LIFETIME, restore: -1, ..Fam::NONE };
        start_following(self, i);
        // Familiar.call: beside its owner again (the same place), a teleport its walk lands
        self.p[k].teleport = spawn_location(self, i);
    }
    /// BurdenBeast.transfer's Store-1 of each clay it carries, the highest class first, each in its pack's order.
    fn fam_store(&mut self, i: usize) {
        if !self.storable(i) {
            return;
        }
        let cap = FAM_CAPACITY[self.sg().fams[i].class as usize - 1];
        for c in (1..=5).rev() {
            let id = KINDS[CLAY].item(c);
            for slot in 0..28 {
                if self.p[i].inv[slot].id != id || self.p[i].inv[slot].n == 0 {
                    continue;
                }
                let Some(free) = self.sg().fams[i].load[..cap].iter().position(|x| x.n == 0) else { return };
                self.p[i].put(slot, Slot::default());
                gm(self).fams[i].load[free] = Slot { id, n: 1 };
            }
        }
    }
    /// ClayFamiliar.executeSpecialMove: a scroll spent, everything it carries to its team's store, scoring as a deposit
    /// (StealingCreationGame.depositFrom).
    fn fam_scroll(&mut self, i: usize) {
        if !self.scrollable(i) {
            return;
        }
        let s = self.p[i].slot_of(FAM_SCROLL).unwrap();
        let left = self.p[i].inv[s].n - 1;
        self.p[i].put(s, if left > 0 { Slot { id: FAM_SCROLL, n: left } } else { Slot::default() });
        let t = team(self.sg().n, i);
        let (mut points, mut clay) = (0, 0);
        let load = self.sg().fams[i].load;
        for (k, x) in load.iter().enumerate().filter(|(_, x)| x.n > 0) {
            let Some((kind, c)) = kind_of(x.id) else { continue };
            let gm = gm(self);
            gm.fams[i].load[k] = Slot::default();
            store_add(gm, t, x.id, x.n);
            points += worth(kind, c, x.n);
            if kind == CLAY {
                clay += x.n;
            }
        }
        let gm = gm(self);
        if points > 0 {
            gm.add_score(i, points);
        }
        gm.tally[i][T_DEPOSITED] += clay;
        if clay > 0 && DRILLS[gm.roster.drill as usize] == "gather" {
            gm.goals[t] += 1; // R21's gather drill: clay home
        }
    }

    // ---- R21's role drills ----

    /// Team t's free seat in the first of `roles` one of its free seats has; where none has any, with `fallback` the team's
    /// first free seat, else none.
    fn sc_drill_seat(&self, t: usize, roles_in: &[&str], taken: &[usize], fallback: bool) -> Option<usize> {
        let n = self.seats();
        let mine: Vec<usize> = (0..n).filter(|&i| team(n, i) == t).collect();
        let want: Vec<i8> = roles_in.iter().filter_map(|r| roles().index(r).map(|k| k as i8)).collect();
        let by_role = want.iter().find_map(|&k| mine.iter().copied().find(|&i| self.sg().roster.roles[i] == k && !taken.contains(&i)));
        by_role.or_else(|| mine.iter().copied().find(|i| fallback && !taken.contains(i)))
    }

    /// An open tile (no flags, in the arena, out of the bases and the fog) at chebyshev distance r of the box (x, y, w, h),
    /// the first of the ring by x then y; for r 0 within it.
    fn sc_drill_open(&self, x: i32, y: i32, w: i32, h: i32, r: i32) -> Option<(i32, i32)> {
        let g = self.sg();
        let side = g.size as i32 * 8;
        for tx in x - r..x + w + r {
            for ty in y - r..y + h + r {
                let l = (tx, ty);
                if reach(x, y, w, h, l) == r && (0..side).contains(&tx) && (0..side).contains(&ty) && g.ground.clip(tx, ty) == 0 && g.team_at(l).is_none() && !g.in_fog(l) {
                    return Some(l);
                }
            }
        }
        None
    }
    /// An open tile `d` tiles or fewer from `at` (the nearest ring first).
    fn sc_drill_near(&self, at: (i32, i32), d: i32) -> Option<(i32, i32)> {
        (1..=d).rev().find_map(|r| self.sc_drill_open(at.0, at.1, 1, 1, r))
    }
    fn sc_drill_land(&mut self, i: usize, at: (i32, i32)) {
        self.p[i].teleport = Some(at);
    }
    /// Its own base's corner (blue's at the arena's corner, red's across).
    fn sc_drill_home(&self, t: usize) -> (i32, i32) {
        if t == 0 { (4, 4) } else { let s = self.sg().size as i32 * 8 - 4; (s, s) }
    }
    fn sc_drill_give(&mut self, i: usize, id: i32, n: i32) {
        let stack = it(id).stackable;
        for _ in 0..(if stack { 1 } else { n }) {
            if self.p[i].free_slots() > 0 || (stack && self.p[i].count(id) > 0) {
                self.p[i].add(id, if stack { n } else { 1 }, None);
            }
        }
    }

    /// R21: a role drill's start (DRILLS), once the game has begun and everyone is bound for its base.
    fn sc_drill_start(&mut self) {
        let d = self.sg().roster.drill as usize;
        let mut used: Vec<usize> = Vec::new();
        for t in 0..2 {
            let home = self.sc_drill_home(t);
            match DRILLS[d] {
                "gather" => {
                    let Some(gi) = self.sc_drill_seat(t, &GATHERERS, &used, true) else { continue };
                    used.push(gi);
                    // its best gathering skill's plot, the best class it works there, the nearest such deposit to its base
                    let plot = (0..4).max_by_key(|&k| (self.level(gi, PLOT_SKILL[k]), -(k as i32))).unwrap();
                    let deps: Vec<usize> = (0..self.sg().deps.len()).filter(|&k| { let dp = &self.sg().deps[k]; dp.plot == plot && self.workable(gi, dp) }).collect();
                    let Some(&k) = deps.iter().max_by_key(|&&k| { let dp = &self.sg().deps[k]; (dp.class, -cheb((dp.x, dp.y), home)) }) else { continue };
                    let dp = self.sg().deps[k];
                    let Some(at) = self.sc_drill_open(dp.x, dp.y, dp.w, dp.h, 1) else { continue };
                    self.sc_drill_land(gi, at);
                    self.sc_drill_give(gi, KINDS[PLOT_TOOLS[plot]].item(dp.class), 1);
                    if let Some(fi) = self.sc_drill_seat(1 - t, &["fighter"], &used, false) {
                        if let Some(near) = self.sc_drill_near(at, 4) {
                            used.push(fi);
                            self.sc_drill_land(fi, near);
                        }
                    }
                }
                "arm" => {
                    let Some(ci) = self.sc_drill_seat(t, &["crafter"], &used, true) else { continue };
                    let Some(kl) = self.sg().kilns.iter().copied().min_by_key(|k| cheb((k.x, k.y), home)) else { continue };
                    let Some(at) = self.sc_drill_open(kl.x, kl.y, kl.w, kl.h, 1) else { continue };
                    used.push(ci);
                    self.sc_drill_land(ci, at);
                    self.sc_drill_give(ci, KINDS[CLAY].item(4), 6);
                }
                "hold" => {
                    let Some(bi) = self.sc_drill_seat(t, &["builder"], &used, true) else { continue };
                    let taken = self.sg().held[1 - t];
                    let ring = (0..self.sg().rings.len()).filter(|&k| k as i32 != taken && self.sg().rings[k].bar.is_none() && self.site_class(k) > 0)
                        .min_by_key(|&k| cheb(self.sg().rings[k].origin, home));
                    let Some(k) = ring else { continue };
                    let base = self.sg().rings[k].bases[0];
                    let Some(at) = self.sc_drill_open(base.x, base.y, 1, 1, 1) else { continue };
                    used.push(bi);
                    gm(self).held[t] = k as i32;
                    self.sc_drill_land(bi, at);
                    self.sc_drill_give(bi, KINDS[BARRIER].item(4), 8);
                    if let Some(fi) = self.sc_drill_seat(1 - t, &["fighter"], &used, false) {
                        if let Some(near) = self.sc_drill_near(at, 4) {
                            used.push(fi);
                            self.sc_drill_land(fi, near);
                        }
                    }
                }
                "raid" => {
                    let (Some(th), Some(v)) = (self.sc_drill_seat(t, &["thief"], &used, true), self.sc_drill_seat(1 - t, &GATHERERS, &used, true)) else { continue };
                    if th == v {
                        continue;
                    }
                    // the victim in the open about the arena's middle, the thief beside it
                    let mid = self.sg().size as i32 * 4;
                    let Some(at) = self.sc_drill_near((mid, mid + if t == 0 { -3 } else { 3 }), 6) else { continue };
                    let Some(by) = self.sc_drill_open(at.0, at.1, 1, 1, 1) else { continue };
                    used.extend([th, v]);
                    self.sc_drill_land(v, at);
                    self.sc_drill_land(th, by);
                    self.sc_drill_give(v, KINDS[CLAY].item(3), 10);
                    let p = &mut self.p[th];
                    (p.foe, p.target, p.watch_v) = (v as u8, v as u8, v as u8);
                }
                _ => {}
            }
        }
        // each seat armed already (the arm drill's goal counts a seat newly armed)
        for i in 0..self.seats() {
            gm(self).armed[i] = self.weapon_of(i).is_some_and(|w| w.1 >= 2);
        }
    }

    /// R21's arm drill: a seat newly wielding a clay weapon of class 2 or more scores its team's goal, once a seat.
    fn sc_goals(&mut self) {
        if DRILLS[self.sg().roster.drill as usize] != "arm" {
            return;
        }
        for i in 0..self.seats() {
            if !self.sg().armed[i] && self.sc_in(i) && self.weapon_of(i).is_some_and(|w| w.1 >= 2) {
                let t = team(self.seats(), i);
                let g = gm(self);
                g.armed[i] = true;
                g.goals[t] += 1;
            }
        }
    }

    /// R21's roles for every seat before the reset (kept over its games): each seat's role (ROLES' index, -1 none), or
    /// each game's rosters drawn from the role table's mixes by the kernel's own generator seeded with `seed`. A seat with
    /// a role and no kit fixed takes its role's (a drawn roster's always).
    pub fn sc_roles(&mut self, roles_in: &[i8], draw: bool, seed: i64) {
        if self.sc.is_none() {
            self.sc = Some(Box::new(Game::placeholder(self.seats())));
        }
        let r = &mut gm(self).roster;
        r.roles[..roles_in.len()].copy_from_slice(roles_in);
        (r.draw, r.rng) = (draw, JavaRandom::new(crate::rng::mix(seed)));
    }

    /// The seats the kernel plays itself (scripted.rs), kept over its games: from the next reset or restart.
    pub fn sc_scripted(&mut self, seats: &[bool]) {
        if self.sc.is_none() {
            self.sc = Some(Box::new(Game::placeholder(self.seats())));
        }
        gm(self).roster.scripted[..seats.len()].copy_from_slice(seats);
    }

    /// Each scripted seat's profile for the new game (StealingCreationBots.profile, its team's ORDER by its place among
    /// the team's scripted seats): its skills, its combat levels, its bot.
    fn sc_profiles(&mut self) {
        let n = self.seats();
        let mut bots = vec![None; n];
        let mut k = [0usize; 2];
        for i in 0..n {
            if !self.sg().roster.scripted[i] {
                continue;
            }
            let t = team(n, i);
            let role = scripted::role_for(t, k[t]);
            k[t] += 1;
            let (lv, cb, bot) = scripted::profile(&mut self.t, role);
            gm(self).levels[i] = lv;
            gm(self).summ[i] = lv[S_SUMMONING];
            let p = &mut self.p[i];
            (p.fixed, p.dynamic) = (cb, cb);
            p.set_xp();
            p.hp = cb[HP];
            p.prayer_points = cb[PRAY] as f64;
            p.agility = lv[S_AGILITY];
            p.nprayers = 0;
            p.prayed();
            bots[i] = Some(bot);
        }
        gm(self).bots = bots;
    }

    /// R21: the role drill (DRILLS' index, 0 the game's own start) every game starts from at its next reset or restart.
    pub fn sc_drill(&mut self, drill: u8) {
        assert!((drill as usize) < DRILLS.len(), "no drill {drill}");
        if self.sc.is_none() {
            self.sc = Some(Box::new(Game::placeholder(self.seats())));
        }
        gm(self).roster.drill = drill;
    }

    fn sc_first(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..self.seats() {
            (self.p[i].ev_dealt, self.p[i].ev_taken, self.p[i].credit, self.p[i].landed) = (0, 0, 0, 0);
            self.sc_observe(i, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
        }
    }

    /// env_reset: every seat's character new, its fixture's two ticks, the game begun.
    pub fn sc_reset(&mut self, base: (i32, i32), ticks: i32, tick_ms: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        let roster = self.sc.as_deref().map_or(Roster::default(), |g| g.roster);
        let mut ph = Game::placeholder(self.seats()); // the seats tick in login order from the first tick
        ph.roster = roster;
        self.ground = None; // it borrows the game replaced here; sc_start points it at the next game's
        self.sc = Some(Box::new(ph));
        let room = (4 * self.seats()).max(32); // a hit slot a swing in flight, a crowd's (as castlewars::cw_reset)
        self.hits.resize(room, Hit::default());
        let levels = self.sc_setup(base);
        self.world_tick();
        self.world_tick();
        self.begin();
        self.sc_start(base, levels, ticks, tick_ms);
        self.sc_first(0, rows, masks, outs);
    }

    /// env_step's null acts: every seat starts over, a new game drawn; the step's tick lands them in it.
    pub fn sc_restart(&mut self, base: (i32, i32), ticks: i32, tick_ms: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        if self.sc.as_deref().is_some_and(|g| g.active) {
            end(self);
        }
        // a crossing's or a prayer's lock from the last game's end holds on into this one (delayEntity's lock outlives the
        // game's leave, which drops only the move still to land); so does each player's impact log, cleared only by a
        // death, which StealingCreationGame.enter marks as seen: a death in this game clears the log but not what was
        // seen, so the damage after it scores only past the old total
        let kept = self.sc.as_deref().map(|g| (g.locked, g.log));
        let levels = self.sc_setup(base);
        self.begin();
        self.sc_start(base, levels, ticks, tick_ms);
        if let Some((locked, log)) = kept {
            let gm = gm(self);
            (gm.locked, gm.log, gm.seen) = (locked, log, log);
        }
        self.world_tick();
        self.sc_first(1, rows, masks, outs);
    }

    /// env_step's acts: every seat's acts in seat order, a tick, each step's end, what each was paid.
    pub fn sc_step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        if let Some(gm) = self.sc.as_deref() {
            self.ground = Some(unsafe { &*(gm.ground.as_ref() as *const Ground) }); // a clone's own arena
        }
        let (n, h) = (self.seats(), HEADS.len());
        let scripted = self.sg().roster.scripted;
        for i in 0..n {
            if scripted[i] {
                self.sc_bot(i);
            } else {
                self.sc_act(i, &acts[i * h..(i + 1) * h]);
            }
        }
        self.world_tick();
        for i in 0..n {
            self.step_end(i);
        }
        self.sc_goals();
        for i in 0..n {
            let p = &mut self.p[i];
            p.steps += 1;
            p.ticks += 1;
        }
        if !self.sg().active {
            gm(self).over = true;
        }
        for i in 0..n {
            outs[i] = self.sc_settle(i, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
        }
    }

    /// Sc.settle for side i: its team's lead gained, the end's win or loss, its next row.
    fn sc_settle(&mut self, i: usize, row: &mut [f32], mask: &mut [i8]) -> Out {
        let n = self.seats();
        let mut out = Out::default();
        let t = team(n, i);
        let (over, length) = (self.sg().over, self.sg().length);
        let (mine, theirs) = (self.sg().team_score(t), self.sg().team_score(1 - t));
        let lead = mine - theirs;
        let mut reward = (lead - self.sg().scored[i]) as f64 / PAY;
        gm(self).scored[i] = lead;
        // R21: a drill's goals besides, its own team's less the other's since last paid
        let (goals, net) = (self.sg().goals, self.sg().goals[t] - self.sg().goals[1 - t]);
        reward += (net - self.sg().goals_paid[i]) as f64;
        gm(self).goals_paid[i] = net;
        let dealt = self.p[i].ev_dealt;
        gm(self).tally[i][T_DEALT] += dealt;
        let p = &mut self.p[i];
        if over && !p.done {
            reward += if mine > theirs { 1.0 } else if mine < theirs { -1.0 } else { 0.0 };
        }
        out.reward = reward;
        out.terminated = over;
        out.truncated = !over && p.ticks >= length + 10;
        p.done = out.terminated || out.truncated;
        out.info[0] = p.ev_dealt as f32;
        out.info[1] = p.ev_taken as f32;
        out.info[19] = p.credit as f32; // the hitpoints its own hits took (Player.credit)
        (p.ev_dealt, p.ev_taken, p.credit) = (0, 0, 0);
        out.info[2] = b(over && mine > theirs) as f32;
        out.info[3] = self.sg().scores[i] as f32;
        out.info[4] = mine as f32;
        out.info[5] = theirs as f32;
        out.info[6] = self.sg().tally[i][T_GATHERED] as f32; // the clay it has gathered into its pack this game
        (out.info[8], out.info[9]) = (goals[t] as f32, goals[1 - t] as f32);
        out.info[11] = self.p[i].steps as f32;
        self.sc_observe(i, row, mask);
        out
    }
}

/// Game seat i's place among its game's agents: blue and red alternate (blue's seat j at 2j, red's at 2j + 1), so an
/// agent pair (2p, 2p + 1) is one of each team, as the trainers' pairs are; within the fight the first half is blue.
pub(crate) fn place(i: usize, seats: usize) -> usize {
    if i < seats / 2 { 2 * i } else { 2 * (i - seats / 2) + 1 }
}

/// N games stepped together, each of `seats` sides: agent k * seats + place(i) is game k's seat i.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub seats: usize,
    pub threads: usize,
    pub ticks: i32,
    pool: Option<Pool>,
}

impl Kernel {
    /// `kits`: a kit for each agent (-1 drawn); `ticks` each game's clock (0: the game's own 20 minutes); `roles` (R21): a
    /// role an agent (roles()' index; -1 a roster drawn for its game each game, every seat of it; -2 none).
    pub fn new(games: usize, seats: usize, seed: i64, kits: &[i8], roles_in: &[i8], cfg: Cfg, ticks: i32, threads: usize) -> Kernel {
        assert!((2..=MAX).contains(&seats) && seats % 2 == 0, "a game is 2 to {MAX} seats, an even number");
        let fights: Vec<Fight> = (0..games).map(|k| {
            let kit = |i: usize| kits[k * seats + place(i, seats)];
            let mut f = Fight::new(seed, k as i64, [kit(0), kit(1)], cfg);
            for i in 2..seats {
                f.p.push(Fighter::new(kit(i)));
            }
            for (i, p) in f.p.iter_mut().enumerate() {
                p.index = i as u16 + 1;
            }
            let rs: Vec<i8> = (0..seats).map(|i| roles_in[k * seats + place(i, seats)]).collect();
            if rs.iter().any(|&r| r > -2) {
                let fixed: Vec<i8> = rs.iter().map(|&r| r.max(-1)).collect();
                f.sc_roles(&fixed, rs.iter().any(|&r| r == -1), seed.wrapping_mul(31).wrapping_add(k as i64));
            }
            f
        }).collect();
        Kernel { fights, seats, threads: threads.max(1), ticks: if ticks > 0 { ticks } else { GAME_TICKS }, pool: (threads > 1).then(|| Pool::new(threads - 1)) }
    }

    /// The seats the kernel plays itself as the live world's bots (scripted.rs), one flag an agent, from the next game.
    pub fn scripted(&mut self, flags: &[i8]) {
        let s = self.seats;
        for (k, f) in self.fights.iter_mut().enumerate() {
            let seats: Vec<bool> = (0..s).map(|i| flags[k * s + place(i, s)] != 0).collect();
            f.sc_scripted(&seats);
        }
    }

    /// R21: the role drill (DRILLS' index, 0 the game's own start) every game starts from at its next reset or restart.
    pub fn drill(&mut self, drill: u8) {
        for f in self.fights.iter_mut() {
            f.sc_drill(drill);
        }
    }

    /// R21's eval by role: each agent's TALLY this game (its last step's: read it on the step a game ends; its score the
    /// game's), its role (roles()' index, -1 none) after them; `out` holds agents x (TALLY + 1), in agent order.
    pub fn tally(&self, out: &mut [i32]) {
        let w = TALLY.len() + 1;
        for (k, f) in self.fights.iter().enumerate() {
            let Some(g) = f.sc.as_deref() else { continue };
            for i in 0..self.seats {
                let at = (k * self.seats + place(i, self.seats)) * w;
                out[at..at + TALLY.len()].copy_from_slice(&g.tally[i]);
                out[at + T_SCORE] = g.scores[i];
                out[at + TALLY.len()] = g.roster.roles[i] as i32;
            }
        }
    }

    fn each<F: Fn(&mut Fight, &mut [f32], &mut [i8], &mut [Out], usize) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out], f: F) {
        let (n, s) = (self.fights.len(), self.seats);
        let Some(pool) = self.pool.as_ref().filter(|_| n >= 8) else {
            for (k, (fight, ((row, mask), out))) in self.fights.iter_mut().zip(rows.chunks_mut(s * ROW).zip(masks.chunks_mut(s * MASKS)).zip(outs.chunks_mut(s))).enumerate() {
                f(fight, row, mask, out, k);
            }
            return;
        };
        let per = (n / (self.threads * 8)).clamp(1, 64);
        let parts = std::sync::Mutex::new(self.fights.chunks_mut(per).zip(rows.chunks_mut(per * s * ROW).zip(masks.chunks_mut(per * s * MASKS)).zip(outs.chunks_mut(per * s))).enumerate());
        pool.run(&|| loop {
            let Some((c, (fights, ((rows, masks), outs)))) = parts.lock().unwrap().next() else { break };
            for (k, (fight, ((row, mask), out))) in fights.iter_mut().zip(rows.chunks_mut(s * ROW).zip(masks.chunks_mut(s * MASKS)).zip(outs.chunks_mut(s))).enumerate() {
                f(fight, row, mask, out, c * per + k);
            }
        });
    }

    pub fn reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (n, s, ticks) = ((self.seats * self.fights.len()) as i32, self.seats as i32, self.ticks);
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            seated(row, mask, out, |r, m, o| fight.sc_reset(BASE, ticks, 600, r, m, o));
            for (i, p) in fight.p.iter_mut().enumerate() {
                let c = 2 * (n - s * k as i32 - i as i32);
                (p.restore, p.spec_restore) = (c % 101, c % 51);
            }
        });
    }

    /// env_step with ticks 1: `acts` holds six heads an agent; a game whose first seat's first head is negative starts over.
    pub fn step(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        let (w, ticks) = (self.seats * HEADS.len(), self.ticks);
        let (s, h) = (self.seats, HEADS.len());
        self.each(rows, masks, outs, |fight, row, mask, out, k| {
            let a = &acts[k * w..(k + 1) * w];
            if a[0] < 0 {
                seated(row, mask, out, |r, m, o| fight.sc_restart(BASE, ticks, 600, r, m, o));
            } else {
                let mut by_seat = vec![0i32; w];
                for i in 0..s {
                    by_seat[i * h..(i + 1) * h].copy_from_slice(&a[place(i, s) * h..(place(i, s) + 1) * h]);
                }
                seated(row, mask, out, |r, m, o| fight.sc_step(&by_seat, r, m, o));
            }
        });
    }
}

/// Runs `f` on a game's arrays in seat order and lays them out in agent order (place).
fn seated(row: &mut [f32], mask: &mut [i8], out: &mut [Out], f: impl FnOnce(&mut [f32], &mut [i8], &mut [Out])) {
    let s = out.len();
    let (mut r, mut m, mut o) = (vec![0f32; row.len()], vec![0i8; mask.len()], vec![Out::default(); s]);
    f(&mut r, &mut m, &mut o);
    for i in 0..s {
        let e = place(i, s);
        row[e * ROW..(e + 1) * ROW].copy_from_slice(&r[i * ROW..(i + 1) * ROW]);
        mask[e * MASKS..(e + 1) * MASKS].copy_from_slice(&m[i * MASKS..(i + 1) * MASKS]);
        out[e] = o[i];
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Seat 0's familiar falls, the game's end dismisses it before its death is through (StealingCreationGame.end:
    /// StealingCreationFamiliars.dismiss, the NPC cleared from the world and its pulses with it), and its owner summons
    /// another: the first death's pulse ends at the dismissal and leaves the new familiar standing.
    #[test]
    fn a_familiar_dismissed_while_it_dies_ends_its_death() {
        let mut k = Kernel::new(1, 2, 7, &[-1, -1], &[-2, -2], Cfg::default(), 0, 1);
        let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
        k.reset(&mut rows, &mut masks, &mut outs);
        let acts = vec![0i32; 2 * HEADS.len()];
        k.step(&acts, &mut rows, &mut masks, &mut outs); // into the arena
        let f = &mut k.fights[0];
        let n = g(f).n;
        let summon = |f: &mut Fight| {
            f.p[0].add(KINDS[POUCH].item(1), 1, None);
            // out on the field: the nearest tile out of its base where a familiar has room beside it
            let (x0, y0) = f.sc_at(0);
            let spot = (0..64).flat_map(|d| (-d..=d).flat_map(move |dx| (-d..=d).map(move |dy| (x0 + dx, y0 + dy))))
                .find(|&l| {
                    (f.p[0].x, f.p[0].y) = l;
                    f.summonable(0)
                });
            assert!(spot.is_some(), "seat 0 may summon");
            f.summon(0);
            assert!(g(f).fams[0].on);
        };
        summon(f);
        f.p[n].hp = 0;
        fam_fall(f, n);
        dismiss(f, 0, false);
        assert!(!death_pulse(f, n), "the dismissed familiar's death ends");
        summon(f);
        f.tick += 100;
        assert!(!death_pulse(f, n), "the old death ends without touching the new familiar");
        assert!(g(f).fams[0].on && g(f).fams[0].dying < 0);
    }

    /// Seat 0 takes three clay of its team's store and puts them back on its table: the withdrawal costs what the deposit
    /// pays, from a score of 0 too (StealingCreationGame.addScore falls below it), so the trip nets nothing. Neither counts as
    /// clay gathered (info 6), which a deposit's take alone raises.
    #[test]
    fn a_store_round_trip_earns_nothing_and_never_counts_as_gathered() {
        let mut k = Kernel::new(1, 2, 7, &[-1, -1], &[-2, -2], Cfg::default(), 0, 1);
        let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
        k.reset(&mut rows, &mut masks, &mut outs);
        let acts = vec![0i32; 2 * HEADS.len()];
        k.step(&acts, &mut rows, &mut masks, &mut outs); // into the arena
        let f = &mut k.fights[0];
        let (t, clay) = (team(g(f).n, 0), KINDS[CLAY].item(2));
        store_add(gm(f), t, clay, 3);
        assert_eq!(g(f).scores[0], 0);
        f.withdraw(0, clay, 3);
        assert_eq!(g(f).scores[0], -worth(CLAY, 2, 3), "a withdrawal costs its worth");
        f.deposit(0, 2);
        assert_eq!(g(f).scores[0], 0, "and its deposit pays that back");
        assert_eq!(g(f).tally[0][T_GATHERED], 0);
        let d = (0..g(f).deps.len()).find(|&d| g(f).deps[d].stock > 0).unwrap();
        take(f, 0, d);
        assert_eq!(g(f).tally[0][T_GATHERED], 1, "a take is one clay gathered");
    }
}
