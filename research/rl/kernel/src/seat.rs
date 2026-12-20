//! The seat's episodes (platform.rl.Boss's boss_seat and boss_seat_hour) over the kernel's boss fights: what turns a
//! fight into training. A single fight (boss_seat, no trip: ends at the kill), a trip (boss_seat with env_reset's trip:
//! fights back to back on one inventory, hitpoints, prayer, drains and pack kept, the boss standing again as the game
//! respawns him, until a death, a teleport out or Boss.TRIP ticks, each kill paid) and an hour (boss_seat_hour: trips
//! inside a game hour from a bank, each leg outside the fight charged as game ticks as Boss.LEGS has it: the bank and
//! the way in at the start, the way out or a death's way back, the bank and the way in again at a leave or a death
//! with a kit and every lost gear piece's spare left; a death's lost items priced in kills of the boss's mean drop).
//! Rows, masks and pay are the seat spaces' (boss_seat 241 floats, boss_seat_hour 252, 48 mask bytes, ten heads), so
//! a network moves between the kernel and a world's boss_seat_hour unchanged (rs_rl.entity maps both).
//!
//! The rooms: a boss's fight is a [Room] (boss::Fight for General Graardor, gwd::Fight for the other generals,
//! pvm::Fight for a boss_pvm lair): its reset and kit, its act, its own space's row and masks, which the seat lays into
//! its columns, its NPCs' hitpoints, its pay's share, its boss's death and respawn in a trip. A boss is in [PORTED]
//! (the seat's draw and the lessons) once its port passes tier 3; each kit's gear and prices are seat_data.txt's.
//! The floor's drops and pickups are Cfg.floor's (R43, crate::floor; off by default). Not here (the engine's alone,
//! each a zero column or a closed option): a drawn account's gear, food and potion variants (an account's own gear and pack is here
//! for the accounts of own_kits.txt at the boss_pvm lairs: Cfg.own, R10). A death is priced at the league's exchange
//! (seat_data.txt's V and DV lines: a pool world's guide prices), or with Cfg.league off at the test world's (guide =
//! high alchemy), which the golden files were recorded at.

use crate::boss;
use crate::path::{step_open, COMPASS, TERRAIN};
use crate::duel::Pool;
use crate::rng::{mix, JavaRandom, Tlr};
use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};

/// a single fight, a trip, an hour
pub const FIGHT: i32 = 0;
pub const TRIP: i32 = 1;
pub const HOUR: i32 = 2;
/// boss_seat: general 10, self 59, npcs 5 x 25, events 7, familiar 32, risk 1, terrain 45 (R30); boss_seat_hour adds
/// the general's five later bosses, hour 4 and bank 2 (before risk); privileged 10 either way
pub const SEAT_OBS: usize = 234 + TERRAIN + LATE;
pub const HOUR_OBS: usize = 245 + TERRAIN + LATE;
/// the view's last two entries, `mates` (a party's: build::team_mate) and `build` (build::block), which a golden file recorded
/// before them leaves out
pub const LATE: usize = crate::build::MATES * crate::build::MATE_COLS + crate::build::COLS;
pub const PRIV: usize = 10;
pub const MASKS: usize = 60;
/// the heads: attack 3, target 6, prayer 5, boost 3, potion 9, food 4, move 5, familiar 7, inventory 4, leave 2, tile 9
/// (R30: a step to the tile next to the player that way, path::COMPASS; shut unless Cfg.tiles), set 3 (R30 (c): keep,
/// the kit's main set, its second set; shut unless Cfg.switch)
pub const HEADS: usize = 12;
/// a row's width and mask count before R30 (a golden file recorded without `tiles` hashes these)
pub const OLD_MASKS: usize = 48;
/// the mask count before R30 (c)'s set head (a golden file recorded with `tiles` and without `switch` hashes these)
pub const TILE_MASKS: usize = 57;
/// info: see Episode::info
pub const INFO: usize = 41;
pub const BUDGET_FIGHT: i32 = 1000;
pub const BUDGET_TRIP: i32 = 3000;
pub const BUDGET_HOUR: i32 = 6000;
const KILL: f64 = 1.0;
const DEATH: f64 = -1.0;
const DAMAGE: f64 = 0.25;
const SUPPLY: f64 = -0.005;
const TIME: f64 = -0.0002;
const HOUR_TICK: f64 = -KILL / 400.0;
const SOFT_LOST: f64 = 30.0;
const TELEPORT_TICKS: i32 = 3;
/// the hour's bosses in the general entry's order (the seat's five, then the hour's more)
pub const BOSSES: [&str; 10] = ["graardor", "zilyana", "kreearra", "kril", "kq", "dks", "mole", "chaos", "kbd", "corp"];
/// the bosses whose ports pass tier 3 (BOSSES' index): the seat's draws and the lessons. A boss joins with its tier 3
/// and an engine golden of its trips (KernelEpisodeGoldenTest).
pub const PORTED: [usize; 10] = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9];
/// boss_seat names the first five (its general entry); the hour's later bosses are drawn only in hours
pub const SEAT_BOSSES: usize = 5;
/// The team fights (platform.rl.Team: boss_team's tasks boss_kalphiteking and boss_six), their places after BOSSES; an
/// episode plays one named alone, never a draw's. Their row (general 12, self 61, npcs 7 x 27, events 7, familiar 32,
/// risk 1, terrain 45, team 20, hazard 40, mates 39, build 15) and masks (the target head two wider).
pub const TEAM_BOSSES: [&str; 2] = ["kalphiteking", "six"];
pub const TEAM_OBS: usize = 407 + LATE;
pub const TEAM_MASKS: usize = MASKS + 2;
/// Where a team fight's seat stood outside when its scene was last built (Team.Stage.outside): another region, more than
/// four map chunks from any tile of the fights' copies.
const OUTSIDE_SCENE: (i32, i32) = (-4096, -4096);
/// every boss's place (BOSSES, then TEAM_BOSSES)
pub const ALL_BOSSES: usize = BOSSES.len() + TEAM_BOSSES.len();

/// The name of boss `b` (BOSSES', then TEAM_BOSSES').
pub fn boss_name(b: usize) -> &'static str {
    if b < BOSSES.len() { BOSSES[b] } else { TEAM_BOSSES[b - BOSSES.len()] }
}

/// Boss.lostPrice: a death's lost coins in kills of the boss's mean drop, in full up to SOFT_LOST, log-compressed past it.
pub fn lost_price(kills: f64) -> f64 {
    if kills <= SOFT_LOST { kills } else { SOFT_LOST * (1.0 + (kills / SOFT_LOST).ln()) }
}

/// seat_data.txt (KernelEpisodeGoldenTest's seatData): each kit item's high alchemy and guide price, the items always
/// kept, each boss's mean drop, legs, kit gear (Boss.gear: what a death costs the bank a spare of) and respawn.
pub struct Tables {
    pub alch: HashMap<i32, i64>,
    pub guide: HashMap<i32, i64>,
    /// the league's (a pool world's exchange: the remapped values, an untraded item's guide its value): V and DV lines
    pub league_alch: HashMap<i32, i64>,
    pub league_guide: HashMap<i32, i64>,
    pub league_drop: HashMap<String, f64>,
    /// KeptOnDeath's: kept on a death outside PvP before the three most valuable are chosen (the defenders)
    pub kept: Vec<i32>,
    pub drop: HashMap<String, f64>,
    pub legs: HashMap<String, Legs>,
    pub gear: HashMap<String, Vec<i32>>,
    /// the boss's npc_configs respawn delay as the world scales it (a trip's: he stands again this many ticks after his death)
    pub respawn: HashMap<String, i32>,
    /// each killing form's or king's death sequence in ticks (DeathTask: its death animation's length), by boss
    pub deaths: HashMap<String, Vec<(i32, i32)>>,
}

pub fn tables() -> &'static Tables {
    static T: OnceLock<Tables> = OnceLock::new();
    T.get_or_init(|| {
        let mut t = Tables { alch: HashMap::new(), guide: HashMap::new(), league_alch: HashMap::new(), league_guide: HashMap::new(), league_drop: HashMap::new(), kept: Vec::new(), drop: HashMap::new(), legs: HashMap::new(), gear: HashMap::new(), respawn: HashMap::new(), deaths: HashMap::new() };
        // boss_kits.txt: the tier kits' items' prices (its I, K and V lines) beside the bosses' own kits'
        // own_kits.txt: an own kit's items' (R10); loadout_prices.txt: every piece a loadout may wear (KernelLoadoutGoldenTest)
        for l in include_str!("../tests/golden/seat_data.txt").lines().chain(include_str!("../tests/golden/boss_kits.txt").lines())
            .chain(include_str!("../tests/golden/own_kits.txt").lines()).chain(include_str!("../tests/golden/familiar_data.txt").lines()).chain(include_str!("../tests/golden/loadout_prices.txt").lines()) {
            let w: Vec<&str> = l.split_whitespace().collect();
            match w.first() {
                Some(&"I") => {
                    let id: i32 = w[1].parse().unwrap();
                    t.alch.insert(id, w[2].parse().unwrap());
                    t.guide.insert(id, w[3].parse().unwrap());
                }
                Some(&"K") => t.kept.push(w[1].parse().unwrap()),
                Some(&"V") => {
                    let id: i32 = w[1].parse().unwrap();
                    t.league_alch.insert(id, w[2].parse().unwrap());
                    t.league_guide.insert(id, w[3].parse().unwrap());
                }
                Some(&"DV") => {
                    t.league_drop.insert(w[1].to_string(), w[2].parse().unwrap());
                }
                Some(&"D") => {
                    t.drop.insert(w[1].to_string(), w[2].parse().unwrap());
                }
                Some(&"L") => {
                    let n: Vec<i32> = w[2..8].iter().map(|x| x.parse().unwrap()).collect();
                    t.legs.insert(w[1].to_string(), Legs { inbound: n[0], out: n[1], bank: n[2], death: n[3], kits: n[4], spares: n[5] });
                }
                Some(&"G") => {
                    t.gear.insert(w[1].to_string(), w[2..].iter().map(|x| x.parse().unwrap()).collect());
                }
                Some(&"P") if w[1] == "respawn" => {
                    t.respawn.insert(w[2].to_string(), w[3].parse().unwrap());
                }
                Some(&"P") if w[1] == "death" => {
                    t.deaths.entry(w[2].to_string()).or_default().push((w[3].parse().unwrap(), w[4].parse().unwrap()));
                }
                _ => {}
            }
        }
        t
    })
}

/// Boss.Legs: what a trip costs outside the fight, in game ticks, and the bank's kits and spare gear sets.
#[derive(Clone, Copy, Debug, Default)]
pub struct Legs {
    pub inbound: i32,
    pub out: i32,
    pub bank: i32,
    pub death: i32,
    pub kits: i32,
    pub spares: i32,
}

/// env_reset's `account` as the kernel takes it: levels over the kit's 99s (attack, strength, defence, hitpoints,
/// prayer; 0 keeps 99) and the share of the supplies, or drawn each episode as Boss.Account.drawn draws a seat-like
/// character's levels and supplies (its gear, food and potion variants are the engine's alone).
#[derive(Clone, Copy, Debug)]
pub struct Account {
    pub draw: bool,
    pub levels: [i32; 5],
    pub supplies: f64,
}

impl Default for Account {
    fn default() -> Self {
        Account { draw: false, levels: [0; 5], supplies: 1.0 }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Cfg {
    pub mode: i32,
    /// the fight's own, every room's alike: attack speed, a curriculum's start (boss_hp, sergeants: the boss's three
    /// bodyguards or guards 1-3, hit_scale), the drill (hp, prayer); the boss's respawn is the room's (seat_data.txt)
    pub fight: boss::Cfg,
    pub account: Account,
    /// the hour's legs; None: the boss's own (seat_data.txt)
    pub legs: Option<Legs>,
    /// which of BOSSES an episode draws from (bit k: BOSSES[k]), among those ported, by `weights`
    pub bosses: u32,
    pub weights: [f64; ALL_BOSSES],
    /// a death priced at the league's exchange (training: what the league's worlds charge), else at the test world's
    /// (guide = high alchemy: the golden files')
    pub league: bool,
    /// a single fight's death priced as a trip's (its lost items in kills of the boss's mean drop), not -1 alone: the
    /// fast path's lessons (pvm-seat-ego-3), so a fight's death is no cheaper than the hour's; the engine's boss_seat has
    /// it off
    pub price_fights: bool,
    /// the short-kit drill (the kernel's own): this share of episodes start, and in an hour refit, with their supplies
    /// scaled by the second, so a kit runs dry and a leave pays; (0, 1) off, drawing nothing
    pub short: (f64, f64),
    /// env_reset's boss_kit (R29): every boss's kit at this tier (crate::kits: 1 budget, 2 mid, 3 bis, 4 max), its gear what a
    /// death costs; 0 each boss's own kit
    pub kit: i32,
    /// env_reset's tiles (R30): the tile head open (a one-tile step); off, it stays shut, so an old net plays as it did
    pub tiles: bool,
    /// R30's specials check (KernelBossSpecialsGoldenTest, Boss.forcedSpecial): a lair's kit with this special weapon in
    /// place of its own (crate::kits::with_special); 0 the kit's own. A test's, not env_reset's.
    pub special: i32,
    /// R30's ranged player at the Kings (KernelBossSpecialsGoldenTest, Boss.forcedKitOf): every boss fought in this boss's (BOSSES'
    /// index) `kit` tier; None each boss's own. A test's, not env_reset's.
    pub kit_of: Option<usize>,
    /// env_reset's switch (R30 (c)): the set head open and the kit's second set packed (crate::kits::switched); off, the
    /// kit and the head as before, so an old net plays as it did
    pub switch: bool,
    /// the world's rune_saving dial (R30's magic player, pvm::Cfg's): 0 2009's, Express 0.9
    pub rune_saving: f64,
    /// the character's own kit: env_reset's account with its own gear and pack (crate::kits::owns) or its loadout's text
    /// (crate::kits::loadout, its levels and familiar with it), every boss fought in it, its gear what a death costs; None
    /// each boss's kit. A party's members each have their own.
    pub own: Option<&'static crate::kits::Own>,
    /// R41: env_reset's one_trip: an hour's first trip only, ended by its leave or death (no restock), its budget a trip's
    pub one_trip: bool,
    /// env_reset's walk_back: a party's member that died or left stands outside the fight, every head shut, for the legs back
    /// (a death's way to the bank or the way out, the bank, the way in) before it comes in again; off, it is back at its
    /// restart
    pub walk_back: bool,
    /// env_reset's carry: a team fight won goes on into the next on what each standing seat has left; off, each starts it in a
    /// new kit
    pub carry: bool,
    /// R43: env_reset's familiar, each trip's drawn by these weights (none, then SUMMONS' order); none alone by default
    pub familiar: [f64; 1 + SUMMONS.len()],
    /// R43's gear draw (the kernel's own, off by default): every kit's rune defender the best one the levels allow, and
    /// this share of episodes on the brew-and-restore pack (crate::kits::proper_gwd); None the kits as they are
    pub gear: Option<f64>,
    /// R43's prayer probe (the kernel's own pay, off by default): each style's (melee, ranged, magic) weight on the step's
    /// prayer correctness by style (Room::prayed_by), a met swing paid, an unmet one charged, by its max hit / 99
    pub prayer_pay: [f64; 3],
    /// the world's respawn dial (Scaling.respawn): a trip's boss stands again after his table delay divided by it, at
    /// least a tick; 1 the table's own, Express 2
    pub respawn: f64,
    /// the world's bolt_effects dial (Scaling.boltEffectChance): an enchanted bolt's effect against a monster as if rolled
    /// this many times; 1 OSRS's, Express 2
    pub bolt_effects: f64,
    /// R43's floor (off by default, so a net trained without it plays as it was trained): each boss's and bodyguard's drop on the
    /// room's floor as the engine rolls it (crate::floor), the familiar entry's floor columns and the inventory head's
    /// takes open, as boss_seat has them; a party's room has none (its drops are the killer's)
    pub floor: bool,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { mode: HOUR, fight: boss::Cfg::default(), account: Account::default(), legs: None, bosses: 1, weights: [1.0; ALL_BOSSES], league: true, price_fights: false, short: (0.0, 1.0), kit: 0, tiles: false,
            special: 0, kit_of: None, switch: false, rune_saving: 0.0, own: None, one_trip: false, walk_back: false, carry: false, familiar: NO_FAMILIAR, prayer_pay: [0.0; 3], gear: None, floor: false, respawn: 1.0, bolt_effects: 1.0 }
    }
}

// ---- a trip's familiar (R43: Boss.Summon, boss_trip's and the seat's familiar entry and head) ----

/// The player as a familiar reaches it: its pack, hitpoints and their maximum, its Summoning level now and its static,
/// its Defence now and its static (a war tortoise's Testudo raises it).
pub struct Body<'a> {
    pub inv: &'a mut [crate::duel::Slot; 28],
    pub hp: &'a mut i32,
    pub max_hp: i32,
    pub summoning: &'a mut i32,
    pub summoning_max: &'a mut i32,
    pub defence: &'a mut i32,
    pub defence_max: i32,
}

/// Boss.Summon: a familiar a trip brings, as the engine's content/skill/summoning has it (the pouch table's level and
/// summon cost, the NPC's minutes and special cost): summoned at the door with one pouch, a spare pouch packed (a shark's
/// slot), `scrolls` of its scroll packed (another shark's slot), what a beast of burden carries (`stock`: Boss.STOCK's
/// shark, prayer potion, brew and super restore, each whole; `slots` the beast of burden's room for them).
pub struct Summon {
    pub key: &'static str,
    pub pouch: i32,
    pub scroll: i32,
    pub scrolls: i32,
    /// what its scroll special does (Boss.Special)
    pub special: Special,
    /// special points a special takes of 60
    pub cost: i32,
    /// how long it stays
    pub ticks: i32,
    /// the pouch's level and the Summoning points a summon takes
    pub level: i32,
    pub summon_cost: i32,
    pub stock: [i32; 4],
    pub slots: usize,
    /// its hitpoints (npc_configs' lifepoints): what the Corporeal Beast heals by a quarter of when he devours it
    pub hp: i32,
}

/// Boss.Special: what a familiar's scroll special does on a trip: nothing (no scroll packed, or none that helps), the unicorn
/// stallion's heal (15% of the maximum hitpoints), the steel titan's charge (crate::titan), the war tortoise's Testudo
/// (Defence 9 up, to 9 over its level: Skills.updateLevel's cap).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Special {
    None,
    Heal,
    Charge,
    Defence,
}

/// Boss.SUMMONS: the pack yak (PackYakNPC: 30 slots, 58 minutes, Winter Storage banks an item, nothing to a trip), the
/// unicorn stallion (UnicornStallionNPC: Healing Aura for 20 points, 54 minutes, 50 scrolls packed), the steel titan
/// (SteelTitanNPC: Steel of Legends for 12 points, 64 minutes, 50 scrolls packed), the war tortoise (WarTortoiseNPC: 18
/// slots, 43 minutes, Testudo for 20 points, 50 scrolls packed) and the bunyip (BunyipNPC: 2 hitpoints every 26 ticks, 44
/// minutes, Swallow Whole eats a raw fish no kit carries: no scrolls). The last three's one-hots are the familiar entry's
/// last columns.
pub const SUMMONS: [Summon; 5] = [
    Summon { key: "yak", pouch: 12093, scroll: 12435, scrolls: 0, special: Special::None, cost: 12, ticks: 5800, level: 96, summon_cost: 10, stock: [12, 6, 6, 6], slots: 30, hp: 710 },
    Summon { key: "unicorn", pouch: 12039, scroll: 12434, scrolls: 50, special: Special::Heal, cost: 20, ticks: 5400, level: 88, summon_cost: 9, stock: [0; 4], slots: 0, hp: 100 },
    Summon { key: "titan", pouch: 12790, scroll: 12825, scrolls: 50, special: Special::Charge, cost: 12, ticks: 6400, level: 99, summon_cost: 10, stock: [0; 4], slots: 0, hp: 750 },
    Summon { key: "tortoise", pouch: 12031, scroll: 12439, scrolls: 50, special: Special::Defence, cost: 20, ticks: 4300, level: 67, summon_cost: 7, stock: [6, 4, 4, 4], slots: 18, hp: 95 },
    Summon { key: "bunyip", pouch: 12029, scroll: 12438, scrolls: 0, special: Special::None, cost: 3, ticks: 4400, level: 68, summon_cost: 7, stock: [0; 4], slots: 0, hp: 40 },
];
/// Cfg.familiar's none alone
pub const NO_FAMILIAR: [f64; 1 + SUMMONS.len()] = [1.0, 0.0, 0.0, 0.0, 0.0, 0.0];
/// the familiar entry's columns
pub const FAM_COLS: usize = 32;
/// SUMMONS' one-hot columns in the familiar entry (the titan's, the tortoise's and the bunyip's came after the entry's others)
const WITH: [usize; 5] = [0, 1, 29, 30, 31];
/// the steel titan's place in SUMMONS, the bunyip's
pub const TITAN: usize = 2;
pub const BUNYIP: usize = 4;
/// BunyipNPC's heal: 2 hitpoints, its next one 25 ticks on and due once the world's clock is past it
const BUNYIP_HEAL: i32 = 2;
const BUNYIP_EVERY: i32 = 26;
/// Testudo's raise of Defence, and the most over its level it raises it to
const TESTUDO: i32 = 9;
/// RegionManager.getSpawnLocation: beside the player at `me`, the first of Direction's values (north, east, south, west,
/// then north-east, south-east, south-west, north-west) whose tiles are all open at a familiar's size (2), one with no
/// wall between it and the player first, else the first walled one.
fn spawn(g: &crate::path::Ground, me: (i32, i32)) -> Option<(i32, i32)> {
    const SIZE: i32 = 2;
    let mut walled = None;
    for (dx, dy) in [(0, 1), (1, 0), (0, -1), (-1, 0), (1, 1), (1, -1), (-1, -1), (-1, 1)] {
        let l = (me.0 + if dx < 0 { dx - (SIZE - 1) } else { dx }, me.1 + if dy < 0 { dy - (SIZE - 1) } else { dy });
        if !(0..SIZE).all(|x| (0..SIZE).all(|y| crate::path::permitted(g, (l.0 + x, l.1 + y)))) {
            continue;
        }
        if !crate::path::clipped(g, l, 1, me, 1, false) {
            walled.get_or_insert(l);
            continue;
        }
        return Some(l);
    }
    walled
}

/// Boss.STOCK's kinds: a shark, then a prayer potion's, Saradomin brew's and super restore's ids from 4 doses to 1
const STOCK: [[i32; 4]; 4] = [[385, 0, 0, 0], [2434, 139, 141, 143], [6685, 6687, 6689, 6691], [3024, 3026, 3028, 3030]];
const STOCK_CARRIED: [i32; 4] = [12, 6, 6, 6];
pub(crate) const BOB: usize = 30;

/// The familiar entry's first column in a seat row (boss_seat's, or boss_seat_hour's with its five more bosses): after
/// general, self 59, npcs 5 x 25 and events 7.
pub fn familiar_at(hour: bool) -> usize {
    (if hour { 15 } else { 10 }) + 59 + 125 + 7
}

/// A trip's familiar now (Familiar's own state the seat's columns read), and the step's events.
#[derive(Clone, Copy, Debug)]
pub struct Fam {
    /// the trip's familiar (SUMMONS' index), drawn at each summon
    pub summon: Option<usize>,
    pub out: bool,
    pub ticks: i32,
    pub special: i32,
    /// the summoning points drained so far between whole points (Familiar.fracDrain)
    pub frac: f64,
    pub bob: [crate::duel::Slot; BOB],
    pub at: (i32, i32),
    /// the player's tile at its last tick (where the familiar steps when the player moves on)
    pub me: (i32, i32),
    /// the scrolls carried at the last step's end
    pub scrolls: i32,
    /// the bunyip's ticks to its next heal
    pub heal_in: i32,
    /// the step's: items withdrawn, hitpoints healed; what the withdrawals added to the pack (not eaten)
    pub withdrew: i32,
    pub healed: i32,
    pub gain_food: i32,
    pub gain_doses: i32,
}

impl Default for Fam {
    fn default() -> Self {
        Fam { summon: None, out: false, ticks: 0, special: 0, frac: 0.0, bob: [crate::duel::Slot::default(); BOB], at: (0, 0), me: (0, 0), scrolls: 0, heal_in: 0, withdrew: 0, healed: 0, gain_food: 0, gain_doses: 0 }
    }
}

fn first_free(inv: &[crate::duel::Slot]) -> Option<usize> {
    inv.iter().position(|s| s.n == 0)
}

/// Container.add of one non-stacking item (a pouch or a withdrawal) or a stack (scrolls) into the first slot that takes it.
fn add(inv: &mut [crate::duel::Slot], id: i32, n: i32, stack: bool) -> bool {
    if stack {
        if let Some(s) = inv.iter_mut().find(|s| s.n > 0 && s.id == id) {
            s.n += n;
            return true;
        }
    }
    let Some(s) = first_free(inv) else { return false };
    inv[s] = crate::duel::Slot { id, n };
    true
}

/// Container.remove of `n` from the first slot holding `id`.
fn remove(inv: &mut [crate::duel::Slot], id: i32, n: i32) -> bool {
    let Some(s) = inv.iter().position(|s| s.n > 0 && s.id == id) else { return false };
    inv[s].n -= n.min(inv[s].n);
    if inv[s].n == 0 {
        inv[s] = crate::duel::Slot::default();
    }
    true
}

fn count(inv: &[crate::duel::Slot], id: i32) -> i32 {
    inv.iter().filter(|s| s.n > 0 && s.id == id).map(|s| s.n).sum()
}

impl Fam {
    fn s(&self) -> Option<&'static Summon> {
        self.summon.map(|k| &SUMMONS[k])
    }

    /// Boss.summon after the fixture: the pack gives up a shark for the spare pouch and one for the scrolls, Summoning
    /// set to 99, a pouch summons it beside the player (the summon's points spent), a beast of burden loaded as at a bank.
    /// `brought`: a loadout's, whose pack has the room for them and whose Summoning is the familiar's level.
    fn summon(&mut self, k: Option<usize>, brought: bool, p: &mut Body, at: (i32, i32)) {
        *self = Fam { summon: k, ..Fam::default() };
        let Some(s) = self.s() else { return };
        let sharks = 1 + (s.scrolls > 0) as i32;
        for _ in 0..if brought { 0 } else { sharks } {
            remove(&mut p.inv[..], STOCK[0][0], 1);
        }
        if s.scrolls > 0 {
            add(&mut p.inv[..], s.scroll, s.scrolls, true);
        }
        add(&mut p.inv[..], s.pouch, 1, false);
        if !brought {
            add(&mut p.inv[..], s.pouch, 1, false);
        }
        let level = if brought { s.level } else { 99 };
        (*p.summoning_max, *p.summoning) = (level, level);
        self.call(p, at);
        if brought {
            add(&mut p.inv[..], s.pouch, 1, false);
        }
        // the fixture's familiar starts its bunyip's clock (BunyipNPC.setLastHeal) a tick after the kernel's summon
        self.heal_in += 1;
        for (kind, &n) in s.stock.iter().enumerate() {
            for _ in 0..n {
                add(&mut self.bob, STOCK[kind][0], 1, false);
            }
        }
        self.scrolls = count(&p.inv[..], s.scroll);
    }

    /// FamiliarManager.summon: a pouch from the pack and its points spent, the familiar out for its whole time beside the
    /// player (RegionManager.getSpawnLocation's first tile: Direction.get(0), north).
    fn call(&mut self, p: &mut Body, at: (i32, i32)) -> bool {
        let Some(s) = self.s() else { return false };
        if *p.summoning < s.summon_cost || !remove(&mut p.inv[..], s.pouch, 1) {
            return false;
        }
        *p.summoning -= s.summon_cost;
        (self.out, self.ticks, self.special, self.frac, self.at, self.me) = (true, s.ticks, 60, 0.0, (at.0, at.1 + 1), at);
        self.heal_in = BUNYIP_EVERY;
        true
    }

    /// Familiar.handleTickActions: a tick of its time, its points drained, its special points back every 50 ticks, gone
    /// at its end (a beast of burden's load with it); the player followed (a familiar steps where the player stood).
    fn tick(&mut self, p: &mut Body, now: (i32, i32)) {
        let Some(s) = self.s() else { return };
        if !self.out {
            return;
        }
        self.ticks -= 1;
        self.frac += (s.level - s.summon_cost + 1) as f64 / s.ticks as f64;
        if self.frac > 1.0 && self.ticks > 0 {
            self.frac -= 1.0;
            *p.summoning = (*p.summoning - 1).max(0);
        }
        if self.ticks % 50 == 0 {
            self.special = (self.special + 15).min(60);
        }
        // BunyipNPC.tick: its heal once the clock is past the one it set (Skills.heal: up to the maximum)
        if self.summon == Some(BUNYIP) {
            self.heal_in -= 1;
            if self.heal_in == 0 {
                self.heal_in = BUNYIP_EVERY;
                *p.hp = (*p.hp + BUNYIP_HEAL).min(p.max_hp).max(*p.hp);
            }
        }
        if self.ticks == 0 {
            self.out = false;
            self.bob = [crate::duel::Slot::default(); BOB];
            return;
        }
        // Familiar.handleTickActions: more than 12 tiles off, it is called beside the player (landing with this tick's
        // walking update); else it follows, a step to where the player stood
        let off = ((self.at.0 - now.0).pow(2) + (self.at.1 - now.1).pow(2)) as f64;
        if off.sqrt() > 12.0 {
            (self.at, self.me) = ((now.0, now.1 + 1), now);
        } else if self.me != now {
            (self.at, self.me) = (self.me, now);
        }
    }

    /// Boss.near and executeSpecialMove's reach: out, within 15 tiles of the player (Location.withinDistance's RENDERING).
    fn near(&self, me: (i32, i32)) -> bool {
        self.out && (((self.at.0 - me.0).pow(2) + (self.at.1 - me.1).pow(2)) as f64).sqrt() <= 15.0
    }

    /// The familiar head's options 1-6 open (Boss.tripMasks): the special, a summon of the spare pouch, a withdrawal of
    /// each stock kind.
    fn masks(&self, p: &Body, live: bool, me: (i32, i32)) -> [bool; 6] {
        let Some(s) = self.s() else { return [false; 6] };
        let hurt = *p.hp < p.max_hp;
        let free = first_free(&p.inv[..]).is_some();
        let mut m = [false; 6];
        // open where it would do something (Boss.tripMasks): the heal while hurt, Testudo while Defence is under its cap
        let does = match s.special {
            Special::Heal => hurt,
            Special::Defence => *p.defence < p.defence_max + TESTUDO,
            Special::None | Special::Charge => false,
        };
        m[0] = live && self.near(me) && does && self.special >= s.cost && count(&p.inv[..], s.scroll) > 0;
        m[1] = live && !self.out && count(&p.inv[..], s.pouch) > 0 && *p.summoning >= s.summon_cost;
        for k in 0..4 {
            m[2 + k] = live && self.near(me) && free && self.bob.iter().any(|x| x.n > 0 && STOCK[k].contains(&x.id));
        }
        m
    }

    /// Boss.tripAct's familiar head: the scroll special (Healing Aura: 15% of the maximum hitpoints; Testudo: Defence 9
    /// up to 9 over its level, nothing when it is above that already; each a scroll and its points), a summon from the
    /// spare pouch, a withdrawal of one of a kind (the first the familiar carries) into the pack.
    fn act(&mut self, o: i32, p: &mut Body, at: (i32, i32)) {
        let Some(s) = self.s() else { return };
        let special = matches!(s.special, Special::Heal | Special::Defence);
        match o {
            1 if special && self.near(at) && self.special >= s.cost && count(&p.inv[..], s.scroll) > 0 => {
                let before = *p.hp;
                if s.special == Special::Heal {
                    *p.hp = (*p.hp + (p.max_hp as f64 * 0.15) as i32).min(p.max_hp).max(before);
                } else if *p.defence <= p.defence_max + TESTUDO {
                    *p.defence = (*p.defence + TESTUDO).min(p.defence_max + TESTUDO);
                }
                remove(&mut p.inv[..], s.scroll, 1);
                self.special -= s.cost;
                self.healed += (*p.hp - before).max(0);
            }
            2 if !self.out => {
                self.call(p, at);
            }
            3..=6 if self.near(at) && first_free(&p.inv[..]).is_some() => {
                let k = (o - 3) as usize;
                if let Some(j) = self.bob.iter().position(|x| x.n > 0 && STOCK[k].contains(&x.id)) {
                    let id = self.bob[j].id;
                    self.bob[j] = crate::duel::Slot::default();
                    add(&mut p.inv[..], id, 1, false);
                    if k == 0 {
                        self.gain_food += 1;
                    } else {
                        self.gain_doses += 4 - STOCK[k].iter().position(|&x| x == id).unwrap() as i32;
                    }
                    self.withdrew += 1;
                }
            }
            _ => {}
        }
    }

    /// Boss.familiarObs' columns but the floor's (the kernel has no floor: zeros), the player's Summoning and empty vials
    /// read from the room.
    fn observe(&self, p: &Body, me: (i32, i32), vials: i32) -> [f64; FAM_COLS] {
        let mut c = [0.0; FAM_COLS];
        let s = self.s();
        if let Some(k) = self.summon {
            c[WITH[k]] = 1.0;
        }
        c[2] = b(self.out);
        c[3] = b(self.out);
        c[4] = if self.out { (self.at.0 - me.0).abs().max((self.at.1 - me.1).abs()) as f64 / 16.0 } else { 0.0 };
        c[6] = *p.summoning as f64 / 99.0;
        c[7] = if self.out { self.special as f64 / 60.0 } else { 0.0 };
        if let Some(s) = s {
            c[8] = if self.out { self.ticks as f64 / s.ticks as f64 } else { 0.0 };
            c[9] = if s.scrolls > 0 { count(&p.inv[..], s.scroll) as f64 / s.scrolls as f64 } else { 0.0 };
            c[10] = count(&p.inv[..], s.pouch) as f64;
        }
        if self.out && s.is_some_and(|s| s.stock[0] > 0) {
            for k in 0..4 {
                let n: i32 = STOCK[k].iter().enumerate().filter(|(_, &id)| id > 0).map(|(d, &id)| count(&self.bob, id) * if k > 0 { 4 - d as i32 } else { 1 }).sum();
                c[11 + k] = n as f64 / if k > 0 { 4.0 * STOCK_CARRIED[k] as f64 } else { STOCK_CARRIED[k] as f64 };
            }
            c[15] = (s.unwrap().slots - self.bob.iter().filter(|x| x.n > 0).count()) as f64 / 30.0;
        }
        c[17] = vials as f64 / 4.0;
        c[26] = self.withdrew as f64;
        c[28] = self.healed as f64 / 20.0;
        c
    }
}

// ---- a boss's fight as the seat plays it ----

/// A swing's kind as the seat's columns read it (Boss.Swing, Layout.swingCols): a special, an area attack, through
/// protection prayers, its attacker's max hit in that style / 99; zeros for none.
pub type Kind = [f64; 4];

/// The space a room's own row is in, which the seat lays into its columns: `boss` (Graardor's, no general entry),
/// `boss_gwd` (general 9, four NPCs of 17), `boss_pvm` (general 13, five NPCs of 26).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Layout {
    Boss,
    Gwd,
    Pvm,
    /// boss_team: a team fight's pvm lair, seven NPC slots, its stage's entries
    Team,
}

/// A boss's fight as the seat plays it: one room (the boss, the NPCs its space observes in slots 0-4, the kit on the
/// player), stepped a tick at a time. Each fight's module implements it over its own Fight; the seat holds the episode
/// (trips, the hour, the pay) and lays the room's own row and masks into the seat's.
pub trait Room: Send {
    /// BOSSES' index; how its own row reads; its own row's width (observation and privileged) and mask count
    fn boss(&self) -> usize;
    fn layout(&self) -> Layout;
    fn width(&self) -> usize;
    fn mask_width(&self) -> usize;
    /// the pay's share: the kill's hitpoints in all (each form's, each king's); the boss's forms; how many NPCs from
    /// slot 0 on must each die once for the kill (the Dagannoth Kings: 3)
    fn whole(&self) -> i32;
    fn forms(&self) -> i32;
    fn kings(&self) -> usize;
    /// the slots its target head names (4 or 5) and the potion kinds its potion head names (6 or 8)
    fn targets(&self) -> usize;
    fn potions(&self) -> usize;

    /// What Graardor's own space has no column or option for and the seat's does: his room's player's ranging potions (the
    /// doses left as a share, whether one would do something now), and whether its main attack reaches slot `s`.
    fn ranging(&self) -> (f64, bool) {
        (0.0, false)
    }
    fn reaches(&self, _s: usize) -> bool {
        false
    }
    /// what the kit's special takes of the bar
    fn special_cost(&self) -> i32 {
        100
    }

    /// The fight's two generators (from a seed as a KernelGoldenTest R line installs them) and the player's restore clocks.
    fn reseed(&mut self, seed: i64, restore: i32, spec_restore: i32);
    /// The player's restore clocks (the character's own: they go with it from one room to another).
    fn clocks(&self) -> (i32, i32);
    fn set_clocks(&mut self, c: (i32, i32));
    /// The room made again and the kit at the door (Boss.clear, resetChamber and the fixture; their draws), no tick;
    /// a curriculum's start and the drill as the fight's Cfg has them. `refit`: a restock's, whose teleport to the
    /// door lands with the next tick, the player seen where it stood till then.
    fn begin(&mut self, refit: bool);
    /// After begin: an account's levels over the kit's 99s (attack, strength, defence, hitpoints, prayer; 0 keeps 99),
    /// hitpoints and prayer as the drill takes them off those, and its supplies' share (each kind's count rounded as
    /// the fixture rounds it).
    fn outfit(&mut self, levels: [i32; 5], supplies: f64);
    fn world_tick(&mut self);
    /// After a tick: where a restock's teleport lands, when the seat must put the player there (`begin(true)`'s).
    fn land(&mut self);
    /// Boss.act's seven heads in the room's own space: attack, target (1 up to `targets`), prayer, boost, potion (1 up
    /// to `potions`), food, move.
    fn act(&mut self, a: &[i32]);
    /// What Boss.settle does first: the special bar on after a weapon switch, the attack again.
    fn resume(&mut self);
    /// The step's end: what the next step's swings are new since (Boss.begin: the player's fight mark back on).
    fn mark(&mut self);
    /// Boss.clear at a restart: the player's fight mark off till [Room::mark] (no swing at it kept meanwhile)
    fn clear_fight(&mut self) {}
    /// The room's clock (its world's tick).
    fn tick(&self) -> i32;

    /// Slot `s`'s NPC (0 the boss): none when the room has none there (or a curriculum's start took it out), else its
    /// hitpoints while it stands, 0 when it does not (dying, waiting to respawn).
    fn hp(&self, s: usize) -> Option<i32>;
    /// The boss's form now (its place in the boss's forms; 0 for a boss of one).
    fn form(&self) -> i32;

    fn dead(&self) -> bool;
    fn hitpoints(&self) -> i32;
    /// food and potion doses carried (the kit's kinds), what a step's eats and drinks are the fall of
    fn supplies(&self) -> (i32, i32);
    /// Every item carried and worn: (id, count).
    fn items(&self, each: &mut dyn FnMut(i32, i32));
    fn vials(&self) -> i32;
    /// The familiar of the player in focus as the room's NPCs see it this tick: its hitpoints (0: none out) and tile
    fn familiar(&mut self, _hp: i32, _at: (i32, i32)) {}
    /// The room devoured the familiar of the player in focus this tick (the Corporeal Beast: CorporealBeastNPC.devour)
    fn devoured(&mut self) -> bool {
        false
    }
    /// the player's Summoning level now (the kit's fixture leaves it at 1; the Corporeal Beast drains it)
    fn summoning(&self) -> i32 {
        1
    }
    /// R43: what a familiar reaches of the player ([Fam]): its pack, hitpoints and Summoning.
    fn body(&mut self) -> Body<'_>;
    /// R39: the steel titan (crate::titan) summoned into the room beside the player, and gone from it (its time up, a new
    /// fixture); a room without its port has none (it is drawn only where it has one).
    fn titan_in(&mut self) {}
    fn titan_out(&mut self) {}
    /// Whether the room fights beside a titan (its port: a party and the lairs not yet ported have none).
    fn titan_ok(&self) -> bool {
        false
    }
    /// The titan's hitpoints, tile and whether an NPC attacks it, while one is in the room.
    fn titan(&self) -> Option<(i32, (i32, i32), bool)> {
        None
    }
    /// Whether the titan died (and was dismissed) since the last call.
    fn titan_died(&mut self) -> bool {
        false
    }
    /// Steel of Legends cast: whether it fired (a charge set, the titan sent at the fight).
    fn titan_special(&mut self) -> bool {
        false
    }
    /// Whether Steel of Legends would fire now.
    fn titan_ready(&self) -> bool {
        false
    }
    /// The player in focus's styles against the monster it attacks, else the nearest standing (build::Arms::styles), and its
    /// levels as trained.
    fn arms(&self) -> ([(f64, i32); 3], [i32; 7]);
    /// Another of the party's players: the styles it can attack in now, its levels as trained; None where there is none.
    fn mate(&self, _i: usize) -> Option<([bool; 3], [i32; 7])> {
        None
    }
    /// The player in focus fights in this own kit (an account's, a loadout's) from its next fixture on.
    fn equip(&mut self, own: &'static crate::kits::Own);
    /// R43's gear draw: the room's kit from its next begin as a good player brings it (crate::kits::proper_gwd: the best
    /// defender these levels wield, with `tank` the brew-and-restore pack).
    fn draw_kit(&mut self, att: i32, def: i32, tank: bool);
    /// R43's floor: slot `s`'s NPC's id and its tile (south-west, NPC.getDropLocation) while the room has one there.
    fn npc(&self, s: usize) -> Option<(i32, (i32, i32))>;
    /// R43's floor: a walk to `to` (a take's: the walk a ground item's Take sends the player on).
    fn walk(&mut self, to: (i32, i32));
    /// The kit's potions by kind (pvm::POTIONS' order): the doses a floor's supplies are.
    fn kit_potions(&self) -> [i32; 8];
    /// Boss.tripAct's drop: an empty vial gone from the pack at once.
    fn drop_vial(&mut self);
    /// A teleport cast: the combat pulse stopped and the pulse manager cleared (the walk and the attack drop out).
    fn cast(&mut self);
    /// The kit's boost prayer is open to this player's levels.
    fn boost_open(&self) -> bool;
    /// The damage taken since the last call.
    fn take_taken(&mut self) -> i32;
    /// The prayer correctness: the step's, the weight protected and in all.
    fn prayed(&mut self) -> &mut [f64; 3];
    /// R43: the step's prayer correctness by the swing's style (melee, ranged, magic): each swing at the player its max
    /// hit / 99, plus where the overhead met it, minus where not.
    fn prayed_by(&mut self) -> &mut [f64; 3];
    /// The fight's damage at the player by source since its begin (its space's sources, up to 8).
    fn taken_by(&self) -> [i32; 8];

    /// The episode's counts the room's columns show (the trip's or the hour's, not the fight's): damage to the boss,
    /// taken, bodyguards killed, the step's events, the boss's form, the kings down.
    fn show(&mut self, dealt_boss: i32, taken_all: i32, minion_kills: i32, ev: [f64; 7], form: i32, downed: [bool; 5]);
    /// Its own space's row (observation and privileged) and masks.
    fn observe(&self, row: &mut [f32]);
    fn masks(&self, m: &mut [i8]);
    /// The soonest hit on its way to the player, and slot `s`'s last swing at it.
    fn incoming(&self) -> Kind;
    fn swing(&self, s: usize) -> Kind;
    /// The player's ranged level / 99 and its boost / 20 (the `boss` space has no column for them).
    fn ranged(&self) -> [f64; 2];
    /// A KernelEpisodeGoldenTest line's player and NPCs: hitpoints, prayer, special energy, x, y; id:hp:x:y:up a slot.
    fn trace(&self) -> (i32, f64, i32, i32, i32, String);
    /// The terrain view's inputs (path::terrain): the room's ground, where the player stands, the boss's south-west
    /// tile and size while it stands (slot 0), the kit's attack range (0 melee, 7 ranged: Boss.inRange).
    fn site(&self) -> (&'static crate::path::Ground, (i32, i32), Option<((i32, i32), i32)>, i32);
    /// The set head's options past keep (R30 (c)): the main set, the second set; shut in a room with no second set.
    fn sets(&self) -> [bool; 2] {
        [false; 2]
    }
    /// R30's barrage measure: the player's spell casts by how many they hit ([crate::pvm::Fight::casts]); none in a room
    /// without a magic player
    fn casts(&self) -> [u32; 10] {
        [0; 10]
    }
    /// A golden replay's debug line (KERNEL_SEAT_DBG): the player's pulses and gear as KernelEpisodeGoldenTest's dbg.
    fn debug(&self) -> String {
        String::new()
    }
    /// R41's party: the room holds `n` players (a boss_pvm lair's alone), and player `i` is the one its calls are about.
    fn party(&mut self, _n: usize) {
        panic!("a party plays a boss_pvm lair (Corp's)")
    }
    /// a boss_pvm lair's fight (a team fight's stage reads it)
    fn fight(&self) -> Option<&crate::pvm::Fight> {
        None
    }
    fn fight_mut(&mut self) -> Option<&mut crate::pvm::Fight> {
        None
    }
    fn focus(&mut self, _i: usize) {}
    /// R41: the player in focus starts over at the door, the room as it stands (Boss.clear and the fixture, no chamber reset).
    fn rejoin(&mut self) {
        panic!("a party plays a boss_pvm lair (Corp's)")
    }
    /// The player in focus goes on with what it has (its hitpoints, prayer, special energy, boosts and pack), its fight's
    /// counts from nothing: a team fight's next after a kill (Cfg.carry).
    fn go_on(&mut self) {
        panic!("only a team fight's seat goes on into the next")
    }
    /// The player in focus out of the room, where nothing reaches it, or in again at the door (Cfg.walk_back).
    fn stand(&mut self, _inside: bool) {
        panic!("a party plays a boss_pvm lair (Corp's)")
    }
    /// The room's record (crate::tape) on (a fresh one) or off; a room without a writer keeps none.
    fn tape(&mut self, _on: bool) {}
    /// The tick's frame of a room with a record, after its tick; `fams` each member's familiar (crate::tape::familiar).
    fn tape_frame(&mut self, _fams: &[crate::tape::Familiar]) {}
    /// The record so far as JSON.
    fn tape_json(&self) -> String {
        "[]".to_string()
    }
}

/// Scaling.respawn: a delay of `ticks` shorter by the world's respawn dial, at least a tick.
fn scaled(ticks: i32, dial: f64) -> i32 {
    if ticks <= 0 { ticks } else { ((ticks as f64 / dial).round() as i32).max(1) }
}

/// The room for BOSSES[b] with the generators of player `index` of a kernel seeded `seed`, if the kernel has a port.
/// A single fight's boss never stands again (it ends at his death); a trip's does, after his respawn delay.
pub fn room(b: usize, seed: i64, index: i64, cfg: &Cfg) -> Option<Box<dyn Room>> {
    let c = &cfg.fight;
    let respawn = if cfg.mode == FIGHT { 0 } else { scaled(tables().respawn.get(boss_name(b)).copied().unwrap_or(150), cfg.respawn) };
    let (own, bolt_effects) = (cfg.own, cfg.bolt_effects);
    match b {
        10 | 11 => {
            // The team fights: Team.KITS' bis (the stage's default kit) with the best defender its levels wield, one fight a team
            let lair: &'static dyn crate::pvm::Lair = if b == 10 { &crate::kk::LAIR } else { &crate::six::LAIR };
            let kit = Some(crate::kits::proper_pvm(lair.kit(), lair.kit().levels[crate::data::ATT], lair.kit().levels[crate::data::DEF], false));
            let cfg = crate::pvm::Cfg { attack_speed: c.attack_speed, boss_hp: 1.0, hit_scale: c.hit_scale, hp: c.hp, prayer: c.prayer, kit, rune_saving: cfg.rune_saving, own, bolt_effects, ..crate::pvm::Cfg::default() };
            Some(Box::new(crate::pvm::Fight::new(lair, seed, index, cfg)))
        }
        0 => Some(Box::new(boss::Fight::new(seed, index, boss::Cfg { boss_respawn: respawn, kit: crate::kits::gwd(BOSSES[b], cfg.kit), own, bolt_effects, ..*c }))),
        1..=3 => {
            let g = crate::gwd::general(BOSSES[b])?;
            let kit = crate::kits::gwd(BOSSES[b], cfg.kit);
            let cfg = crate::gwd::Cfg { attack_speed: c.attack_speed, boss_hp: c.boss_hp, guards: c.sergeants, hit_scale: c.hit_scale, hp: c.hp, prayer: c.prayer, boss_respawn: respawn, kit,
                own, bolt_effects, ..crate::gwd::Cfg::default() };
            Some(Box::new(crate::gwd::Fight::new(g, seed, index, cfg)))
        }
        _ => {
            let lair: &'static dyn crate::pvm::Lair = match BOSSES[b] {
                "dks" => &crate::dks::LAIR,
                "mole" => &crate::mole::LAIR,
                "chaos" => &crate::chaos::LAIR,
                "kbd" => &crate::kbd::LAIR,
                "kq" => &crate::kq::LAIR,
                "corp" => &crate::corp::LAIR,
                _ => return None,
            };
            // a trip's boss dies and stands again as the engine has him (a single fight ends at his death)
            let deaths = if cfg.mode == FIGHT { &[][..] } else { tables().deaths.get(BOSSES[b]).map_or(&[][..], |v| v.as_slice()) };
            let kit = crate::kits::pvm(BOSSES[cfg.kit_of.unwrap_or(b)], cfg.kit);
            let kit = if cfg.special > 0 { Some(crate::kits::with_special(kit.unwrap_or(lair.kit()), cfg.special)) } else { kit };
            let kit = if cfg.switch { Some(crate::kits::switched(kit.unwrap_or(lair.kit()))) } else { kit };
            let cfg = crate::pvm::Cfg { attack_speed: c.attack_speed, boss_hp: c.boss_hp, guards: c.sergeants, hit_scale: c.hit_scale, hp: c.hp, prayer: c.prayer,
                boss_respawn: respawn, deaths, kit, swing_phase: c.swing_phase, rune_saving: cfg.rune_saving, own, bolt_effects, ..crate::pvm::Cfg::default() };
            Some(Box::new(crate::pvm::Fight::new(lair, seed, index, cfg)))
        }
    }
}

/// One player's episodes.
pub struct Episode {
    /// a room a boss, made when first drawn
    pub rooms: Vec<Option<Box<dyn Room>>>,
    pub seed: i64,
    pub index: i64,
    pub cfg: Cfg,
    /// the episode's draws (its boss, a drawn account), apart from the fight's generators
    pub d: JavaRandom,
    /// generators and restore clocks for the next episode's room (rss_rolls, a golden file's R line)
    pub rolls: Option<(i64, i32, i32)>,
    pub boss: usize,
    pub account: Account,
    /// the episode drew the short-kit drill
    pub short: bool,
    pub legs: Legs,
    pub steps: i32,
    pub ticks: i32,
    pub returned: f64,
    pub done: bool,
    pub kills: i32,
    pub deaths: i32,
    pub leaves: i32,
    pub trips: i32,
    pub kits_left: i32,
    pub leg_ticks: i32,
    pub gp_lost: i64,
    /// the spares the bank holds of each gear piece (the boss's gear in seat_data.txt's order)
    pub spares: Vec<i32>,
    pub teleport_at: i32,
    pub leaving: bool,
    /// after a kill, the boss waits to stand again: no kill counts until he does
    pub respawning: bool,
    /// the boss's form reached and the kings down once (Boss.Fight's form and downed)
    pub form: i32,
    pub downed: [bool; 5],
    pub hp: [i32; 5],
    pub dealt_boss: i32,
    pub taken_all: i32,
    pub minion_kills: i32,
    pub food: i32,
    pub doses: i32,
    pub ate_all: i32,
    pub drank_all: i32,
    pub ev: [f64; 7],
    /// the fight's damage at the player by source over the episode's earlier trips (the room's own counts its trip's)
    pub taken_by: [i32; 8],
    /// R43: the trip's familiar
    pub fam: Fam,
    /// R43: the room's floor (Cfg.floor)
    pub floor: Floor,
    /// R41: the episode plays a party's room (no floor: a drop is its killer's)
    pub party: bool,
    /// a team fight's seat that died in a one-life fight waits outside it, every head shut, until it ends
    pub benched: bool,
    /// the loadouts a trainer's episodes draw from (reset_args' pool); a party's is its first member's
    pub draw: Option<Box<Draw>>,
    /// each team NPC's hitpoints as the last step counted them (the kill's still to take, a boss's)
    pub team_hp: [i32; crate::pvm::TEAM_SLOTS],
    /// a team fight's seat on its way back after a death or a leave: the room's tick it comes in at (the legs given:
    /// Boss.restock's way back and in; none given, at once as Boss.begin enters it)
    pub back_at: i32,
    /// a team fight's seat stood as its last fight was won (Cfg.carry)
    pub won: bool,
    /// the start of the fight a benched seat waits on: its wait is over when that fight ends, though the team's next has
    /// opened (Team.enter hands a benched seat its own room, which stays over)
    pub waits: i32,
    /// [Self::lost_gp]'s last pricing: the tables it read (league, floor), the room's items then, their coins
    risk_items: std::cell::RefCell<(Option<(bool, bool)>, Vec<(i32, i32)>, i64)>,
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

fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}

/// Every head of `heads` options shut but its first.
fn shut(m: &mut [i8], heads: &[usize]) {
    let mut o = 0;
    for &n in heads {
        m[o] = 1;
        m[o + 1..o + n].fill(0);
        o += n;
    }
}

impl Episode {
    pub fn new(seed: i64, index: i64, cfg: Cfg) -> Episode {
        Episode { rooms: (0..ALL_BOSSES).map(|_| None).collect(), seed, index, cfg, d: JavaRandom::new(mix(seed.wrapping_mul(1_000_003).wrapping_add(index * 16 + 7))),
            rolls: None, boss: 0, account: cfg.account, short: false, legs: Legs::default(), steps: 0, ticks: 0, returned: 0.0, done: false, kills: 0, deaths: 0, leaves: 0, trips: 0,
            kits_left: 0, leg_ticks: 0, gp_lost: 0, spares: Vec::new(), teleport_at: -1, leaving: false, respawning: false, form: 0, downed: [false; 5], hp: [0; 5],
            dealt_boss: 0, taken_all: 0, minion_kills: 0, food: 0, doses: 0, ate_all: 0, drank_all: 0, ev: [0.0; 7], taken_by: [0; 8], fam: Fam::default(),
            floor: { let b = seed.wrapping_mul(1_000_003).wrapping_add(index * 16 + 11); Floor { r: JavaRandom::new(mix(b)), t: Tlr { s: mix(b + 2) as u64 }, ..Floor::default() } }, party: false,
            benched: false, draw: None, team_hp: [0; crate::pvm::TEAM_SLOTS], back_at: 0, won: false, waits: 0, risk_items: Default::default() }
    }

    /// The room of this episode's boss.
    pub fn f(&self) -> &dyn Room {
        self.rooms[self.boss].as_deref().expect("the episode's room")
    }
    fn fm(&mut self) -> &mut dyn Room {
        self.rooms[self.boss].as_deref_mut().expect("the episode's room")
    }
    /// The rooms made again from cfg (a changed start or drill) at their next draw.
    pub fn reconfigure(&mut self) {
        let clocks = self.rooms[self.boss].as_ref().map(|r| r.clocks());
        for r in self.rooms.iter_mut() {
            *r = None;
        }
        if let Some(c) = clocks {
            self.rolls = self.rolls.or(Some((-1, c.0, c.1)));
        }
    }

    fn hour(&self) -> bool {
        self.cfg.mode == HOUR
    }
    fn trip(&self) -> bool {
        self.cfg.mode != FIGHT
    }
    /// the episode plays a team fight (its boss named alone)
    pub fn team(&self) -> bool {
        self.cfg.bosses.count_ones() == 1 && (self.cfg.bosses.trailing_zeros() as usize) >= BOSSES.len()
    }
    pub fn obs_width(&self) -> usize {
        if self.team() { TEAM_OBS } else if self.hour() { HOUR_OBS } else { SEAT_OBS }
    }
    pub fn mask_width(&self) -> usize {
        if self.team() { TEAM_MASKS } else { MASKS }
    }
    fn budget(&self) -> i32 {
        if self.team() {
            return crate::stage::BUDGET;
        }
        match self.cfg.mode {
            HOUR if self.cfg.one_trip => BUDGET_TRIP,
            HOUR => BUDGET_HOUR,
            TRIP => BUDGET_TRIP,
            _ => BUDGET_FIGHT,
        }
    }
    fn drop_value(&self) -> f64 {
        let t = tables();
        if self.cfg.league { &t.league_drop } else { &t.drop }.get(boss_name(self.boss)).copied().unwrap_or(1.0).max(1.0)
    }
    fn gear(&self) -> &'static [i32] {
        if let Some(o) = self.cfg.own {
            return &o.gear;
        }
        if self.team() {
            return &[];
        }
        let boss = BOSSES[self.cfg.kit_of.unwrap_or(self.boss)];
        if self.cfg.switch { crate::kits::switched_gear(boss, self.cfg.kit) } else { crate::kits::gear(boss, self.cfg.kit) }.unwrap_or_else(|| tables().gear.get(boss_name(self.boss)).map_or(&[], |v| v.as_slice()))
    }

    /// Boss.Account.drawn's levels and supplies, from the episode's draws.
    fn draw_account(&mut self) -> Account {
        let d = &mut self.d;
        let mut lvl = |lo: i32| lo + d.next_int(100 - lo);
        let levels = [lvl(75), lvl(70), lvl(70), lvl(70), lvl(43)];
        Account { draw: true, levels, supplies: 0.4 + 0.6 * d.next_double() }
    }

    /// The share of the kit's supplies an episode packs (a loadout's are its text's, whole).
    fn supplies(&self) -> f64 {
        if self.cfg.own.is_some_and(|o| o.brings.is_some()) { 1.0 } else { self.account.supplies }
    }

    /// The room made again and a kit at its door (Boss.restock's clear, fixture and resetChamber; an episode's start),
    /// the fight's prayer weights kept over the hour.
    fn refit(&mut self) {
        let (a, supplies) = (self.account, self.supplies());
        let f = self.fm();
        let prayed = *f.prayed();
        let by = f.taken_by();
        f.begin(true);
        *f.prayed() = prayed;
        f.outfit(a.levels, supplies);
        for s in 0..8 {
            self.taken_by[s] += by[s];
        }
        self.summon();
        self.clear_floor();
        self.respawning = false;
        self.teleport_at = -1;
        (self.form, self.downed) = (0, [false; 5]);
        self.snapshot();
    }

    /// What the next step's settle counts from: each slot's hitpoints, the food and doses carried.
    fn snapshot(&mut self) {
        for s in 0..5 {
            self.hp[s] = self.f().hp(s).unwrap_or(0);
        }
        if self.team() {
            for s in 0..crate::pvm::TEAM_SLOTS {
                self.team_hp[s] = self.team_stood(s);
            }
        }
        (self.food, self.doses) = self.f().supplies();
    }

    /// env_reset's or a restart's first row: a boss and account drawn, the room and kit, a tick (env_step's null act),
    /// and for an hour the bank and the way in charged.
    pub fn restart(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        if let Some(own) = self.draw.as_mut().and_then(|d| d.next(0)) {
            self.cfg.own = Some(own);
        }
        self.begin(false);
        self.show_fam(false);
        self.fm().world_tick();
        self.first(row, mask)
    }

    /// A restart's part before the tick: the draws, the room and kit (`join`: R41's party member at the door of the room as
    /// it stands, else the room made again).
    fn begin(&mut self, join: bool) {
        let was = self.boss;
        let hour = self.hour();
        // a boss named alone plays whether ported or not (a golden file's replay); a draw is over the ported ones
        let alone = [self.cfg.bosses.trailing_zeros() as usize];
        let pool: &[usize] = if self.cfg.bosses.count_ones() == 1 && alone[0] < ALL_BOSSES { &alone } else { &PORTED };
        let ported: Vec<usize> = pool.iter().copied().filter(|&k| (hour || k < SEAT_BOSSES || k >= BOSSES.len()) && self.cfg.bosses & (1 << k) != 0 && self.cfg.weights[k] > 0.0).collect();
        self.boss = *ported.first().unwrap_or(&0);
        if ported.len() > 1 {
            let mut x = self.d.next_double() * ported.iter().map(|&k| self.cfg.weights[k]).sum::<f64>();
            for &k in &ported {
                self.boss = k;
                x -= self.cfg.weights[k];
                if x <= 0.0 {
                    break;
                }
            }
        }
        let carried = self.rooms[was].as_ref().filter(|_| was != self.boss).map(|r| r.clocks());
        if self.rooms[self.boss].is_none() {
            self.rooms[self.boss] = Some(room(self.boss, self.seed, self.index, &self.cfg).expect("a ported boss's room"));
        }
        if let Some(c) = carried {
            self.fm().set_clocks(c);
        }
        if let Some((s, r1, r2)) = self.rolls.take() {
            if s >= 0 {
                self.fm().reseed(s, r1, r2);
            } else {
                self.fm().set_clocks((r1, r2));
            }
        }
        self.account = if self.cfg.account.draw { self.draw_account() } else { self.cfg.account };
        self.short = self.cfg.short.0 > 0.0 && self.d.next_double() < self.cfg.short.0;
        if self.short {
            self.account.supplies *= self.cfg.short.1;
        }
        self.legs = self.cfg.legs.unwrap_or_else(|| tables().legs.get(boss_name(self.boss)).copied().unwrap_or_default());
        (self.steps, self.ticks, self.returned, self.done) = (0, 0, 0.0, false);
        (self.kills, self.deaths, self.leaves, self.trips, self.kits_left, self.leg_ticks, self.gp_lost) = (0, 0, 0, 0, 0, 0, 0);
        (self.dealt_boss, self.taken_all, self.minion_kills, self.ate_all, self.drank_all) = (0, 0, 0, 0, 0);
        self.taken_by = [0; 8];
        self.leaving = false;
        (self.form, self.downed) = (0, [false; 5]);
        if let Some(o) = self.cfg.own {
            self.fm().equip(o);
        }
        // R43's gear draw: the kit as a good player brings it, the tank pack in its share of episodes
        if let Some(share) = self.cfg.gear {
            let tank = share > 0.0 && self.d.next_double() < share;
            let lv = |k: usize, base: i32| if self.account.levels[k] > 0 { self.account.levels[k] } else { base };
            let (att, def) = (lv(0, 99), lv(2, 99));
            self.fm().draw_kit(att, def, tank);
        }
        // the fight's begin draws as the chamber's reset; the step's tick; then Boss.begin
        let (a, supplies) = (self.account, self.supplies());
        let carry = self.cfg.carry && std::mem::take(&mut self.won);
        let f = self.fm();
        // a team fight goes on past a seat's episode (Team.Stage.enter: its next joins the fight as it stands)
        let going = f.fight().is_some_and(|x| x.stage().is_some() && x.ext.is_some());
        if carry && going { f.go_on() } else if join || going { f.rejoin() } else { f.begin(false) }
        if !(carry && going) {
            f.clear_fight();
        }
        *f.prayed() = [0.0; 3];
        if !carry {
            f.outfit(a.levels, supplies);
        }
        // a team fight's seat starts outside its fight (Team.Stage.outside), entered at its first row: Boss.clear lets a
        // seat still in it go first (Team.clear), and the fight ends there with its last player out
        self.benched = false;
        if let Some(f) = self.fm().fight_mut().filter(|f| f.stage().is_some()) {
            let (st, me) = (f.stage().unwrap(), f.me);
            if st.players(f).contains(&me) {
                st.left_fight(f, me);
            }
            f.p.w = crate::path::Walker::new(0, 0);
            f.p.teleport = None;
        } else if self.cfg.walk_back && self.party && self.tick() < self.back_at {
            self.benched = true;
            self.fm().stand(false);
        }
        if !carry {
            self.summon();
        }
        self.clear_floor();
    }

    /// Team.Stage.enter: into the team's fight (a new one once its last is won, ended or its budget old), unless the
    /// seat died in a one-life fight still going or is on its way back (benched); the fight's NPCs rise with its first
    /// player in.
    fn enter(&mut self) {
        let back = self.back_at;
        let f = self.fm().fight_mut().expect("a team fight's room");
        let st = f.stage().expect("a team fight's stage");
        let me = f.me;
        if !st.begun(f) || st.over(f) || f.tick - st.started(f) >= crate::stage::BUDGET {
            st.open(f);
        }
        let benched = st.one_life() && st.fallen(f, me) || f.tick < back;
        if !benched {
            let fresh = !st.begun(f);
            st.joined(f, me);
            if fresh {
                st.begin(f);
            }
            // the way in is a teleport from outside, another region, where the scene was built: the first tick in builds
            // it again and the walk waits (WalkingQueue.updateRegion)
            f.focus(me);
            f.p.scene = OUTSIDE_SCENE;
        }
        self.waits = st.started(f);
        self.benched = benched;
    }

    /// R43: Boss.summon after a fixture: the trip's familiar drawn by Cfg.familiar (no draw for one alone) and summoned.
    fn summon(&mut self) {
        let w = self.cfg.familiar;
        // a loadout's own familiar, no draw
        let brings = self.cfg.own.and_then(|o| o.brings);
        let pick = if let Some(k) = brings {
            k.map_or(0, |k| 1 + k)
        } else if w.iter().filter(|&&x| x > 0.0).count() > 1 {
            let mut x = self.d.next_double() * w.iter().sum::<f64>();
            (0..w.len()).find(|&k| { x -= w[k]; w[k] > 0.0 && x <= 0.0 }).unwrap_or(0)
        } else {
            w.iter().position(|&x| x > 0.0).unwrap_or(0)
        };
        // R39: a steel titan only where the room fights beside one (its port: crate::titan); elsewhere none
        let pick = if pick == 1 + TITAN && !self.f().titan_ok() { 0 } else { pick };
        let k = (pick > 0).then(|| pick - 1);
        if k.is_none() && self.fam.summon.is_none() {
            return;
        }
        let at = self.f().site().1;
        let mut fam = self.fam;
        fam.summon(k, brings.is_some(), &mut self.fm().body(), at);
        self.fam = fam;
        self.titan_in();
    }

    /// The familiar into the room as its NPCs see it at the tick to come ([Room::familiar]): none at a restart's tick
    /// (`out` false: the engine summons once the fixture has landed, after it).
    fn show_fam(&mut self, out: bool) {
        let (hp, at) = match self.fam.s() {
            Some(s) if out && self.fam.out => (s.hp, self.fam.at),
            _ => (0, (0, 0)),
        };
        self.fm().familiar(hp, at);
    }

    /// Devoured at the tick (CorporealBeastNPC.devour): dismissed ahead of its own tick, a beast of burden's load with it.
    fn devoured(&mut self) {
        if self.fm().devoured() {
            self.fam.out = false;
            self.fam.bob = [crate::duel::Slot::default(); BOB];
            if self.fam.summon == Some(TITAN) {
                self.fm().titan_out();
            }
        }
    }

    /// R39: a steel titan just summoned (Fam.call) into the room as an NPC there (crate::titan), beside the player.
    fn titan_in(&mut self) {
        if self.fam.out && self.fam.summon == Some(TITAN) {
            self.fm().titan_in();
            if let Some((_, at, _)) = self.f().titan() {
                self.fam.at = at;
            }
        }
    }

    /// A restart's part after the tick (Boss.begin): its first row. A boss not standing (R41: a party's room joined while he
    /// dies or waits to respawn) is a kill only once he stands again.
    fn first(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        if self.team() {
            self.enter();
        }
        self.respawning = !self.team() && self.f().hp(0) == Some(0);
        // Boss.begin: a party's member on its way back is out of the room once its teleport has landed, no monster after it
        if self.benched && !self.team() {
            self.fm().stand(false);
        }
        self.teleport_at = -1;
        // a trip has no bank: no spares
        self.spares = vec![if self.hour() { self.legs.spares } else { 0 }; self.gear().len()];
        if self.hour() {
            self.kits_left = self.legs.kits - 1;
            self.trips = 1;
            // a member walking back walks its legs tick by tick
            self.leg_ticks = if self.benched { 0 } else { self.legs.bank + self.legs.inbound };
            self.ticks += self.leg_ticks;
        }
        self.snapshot();
        self.fm().take_taken();
        *self.fm().prayed_by() = [0.0; 3];
        // the engine summons once the fixture has landed at the door: the familiar beside where the player now stands
        if self.fam.out {
            let (g, me, _, _) = self.f().site();
            (self.fam.at, self.fam.me) = (spawn(g, me).unwrap_or((me.0 - 2, me.1 + 1)), me);
            self.titan_in();
        }
        self.ev = [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0 / 8.0];
        // Boss.begin's new fight counts swings from now (R41: a party's boss swung at the others in the restart's tick)
        self.fm().mark();
        self.observe(row);
        self.masks(mask);
        let mut out = Out::default();
        out.info[4] = 1.0;
        self.info(&mut out, 0, 0, false, false, 0, false);
        out.info[40] = b(self.benched && !self.team()) as f32;
        out
    }

    /// Boss.act for the seat's heads.
    fn act(&mut self, a: &[i32]) {
        if self.f().dead() || self.benched {
            return;
        }
        if self.hour() && a[9] == 1 && self.kits_left > 0 {
            self.leaving = true; // settled at the step's end (restock)
            return;
        }
        if !self.hour() {
            if self.teleport_at >= 0 {
                return;
            }
            if a[9] == 1 {
                // the combat pulse stopped and the pulse manager cleared: the walk and the attack drop out at their next turn
                self.teleport_at = self.tick() + TELEPORT_TICKS;
                self.fm().cast();
                return;
            }
        }
        // Steel of Legends (Familiar.executeSpecialMove: its points, a scroll, within 15 tiles; the room's charge),
        // before the step's attack (Boss.act: tripAct, then the attack): the titan is sent at the fight the player is in
        let steel = a[7] == 1 && self.fam.summon == Some(TITAN);
        if steel {
            let at = self.f().site().1;
            let mut fam = self.fam;
            let s = &SUMMONS[TITAN];
            if fam.near(at) && fam.special >= s.cost && count(&self.fm().body().inv[..], s.scroll) > 0 && self.fm().titan_special() {
                remove(&mut self.fm().body().inv[..], s.scroll, 1);
                fam.special -= s.cost;
            }
            self.fam = fam;
        }
        // the fight's heads: a target past the room's slots, or a potion kind the kit does not carry, is no choice
        let team = self.team();
        let tile = if self.cfg.tiles || team { a.get(10).copied().unwrap_or(0) } else { 0 };
        let set = if self.cfg.switch { a.get(11).copied().unwrap_or(0) } else { 0 };
        let f = self.fm();
        let target = if (1..=f.targets() as i32).contains(&a[1]) { a[1] } else { 0 };
        let potion = if (1..=f.potions() as i32).contains(&a[4]) { a[4] } else { 0 };
        // a move the stage makes itself (the Six's portal: a click), after the other heads and with no attack
        let click = team && a[6] > 0 && f.fight().is_some_and(|x| x.stage().is_some_and(|st| st.clicks(a[6])) && x.destination(a[6]).is_some());
        if click {
            f.act(&[0, 0, a[2], a[3], potion, a[5], 0, 0, set]);
            let x = f.fight_mut().unwrap();
            x.stage().unwrap().click(x, a[6]);
        } else {
            f.act(&[if target > 0 { a[0] } else { 0 }, target, a[2], a[3], potion, a[5], a[6], tile, set]);
        }
        // R43: the familiar head (Boss.tripAct: after the potion's click, before the vial's drop)
        if a[7] > 0 && self.fam.summon.is_some() {
            let at = self.f().site().1;
            let mut fam = self.fam;
            let titan = fam.summon == Some(TITAN);
            if !steel {
                let was = fam.out;
                fam.act(a[7], &mut self.fm().body(), at);
                self.fam = fam;
                if titan && !was && fam.out {
                    self.titan_in();
                }
            }
            self.fam = fam;
        }
        let f = self.fm();
        if a[8] == 1 {
            f.drop_vial();
        }
        // R43's floor (Boss.tripAct's takes): the nearest supply the kit uses, or the most valuable other item, walked to
        // and picked up on its tile; a move, a step or an attack sent instead puts a take under way aside
        if a[8] == 2 || a[8] == 3 {
            if let Some(g) = self.floor_pick(a[8] == 2).filter(|_| self.free()) {
                self.floor.take = Some((g.id, g.at));
                self.fm().walk(g.at);
                self.floor.took += 1;
            }
        } else if a[0] > 0 || a[6] > 0 || tile > 0 {
            self.floor.take = None;
        }
    }

    /// R43: the supplies the kit uses as the floor's takes read them (Boss.supplies: its food, every dose of its kinds).
    fn kinds(&self) -> Vec<i32> {
        let p = self.f().kit_potions();
        let combat = if p[0] > 0 { &crate::floor::COMBAT[..] } else { &[] };
        FOODS.iter().chain(&crate::floor::EAT_IDS).copied().chain((0..8).filter(|&k| p[k] > 0).flat_map(|k| crate::pvm::POTIONS[k])).chain(combat.iter().copied()).collect()
    }

    /// A slot free in the pack.
    fn free(&mut self) -> bool {
        self.fm().body().inv.iter().any(|s| s.n == 0)
    }

    /// The take's item: the nearest supply the kit uses (`supply`) or the most valuable other item on the floor.
    fn floor_pick(&self, supply: bool) -> Option<Ground> {
        let (me, kinds) = (self.f().site().1, self.kinds());
        let mut best: Option<Ground> = None;
        for g in self.floor.items.iter().copied().filter(|g| kinds.contains(&g.id) == supply) {
            let better = match best {
                None => true,
                Some(b) if supply => cheb(g.at, me) < cheb(b.at, me),
                Some(b) => crate::floor::worth(g.id) * g.n as i64 > crate::floor::worth(b.id) * b.n as i64,
            };
            if better {
                best = Some(g);
            }
        }
        best
    }

    fn clear_floor(&mut self) {
        let f = &mut self.floor;
        (f.items, f.due, f.take, f.carried) = (Vec::new(), Vec::new(), None, 0);
    }

    /// R43's floor at a step's end: each death's drop landing (rolled as the engine rolls it), the drops decayed, and a
    /// take's pickup once the player stands on its tile with a slot free.
    fn floor_tick(&mut self, died: &[(i32, (i32, i32), bool)]) {
        let tick = self.tick();
        let deaths = tables().deaths.get(boss_name(self.boss));
        for &(npc, at, killing) in died {
            let delay = if killing { deaths.and_then(|v| v.iter().find(|x| x.0 == npc)).map_or(GUARD_DEATH, |x| x.1) } else { GUARD_DEATH };
            self.floor.due.push((tick + delay, npc, at));
        }
        let ready: Vec<(i32, i32, (i32, i32))> = self.floor.due.iter().copied().filter(|d| d.0 <= tick).collect();
        self.floor.due.retain(|d| d.0 > tick);
        for (_, npc, at) in ready {
            let f = &mut self.floor;
            for (id, n) in crate::floor::roll(npc, &mut f.r, &mut f.t) {
                if crate::floor::stacks(id) {
                    f.items.push(Ground { id, n, at, gone: tick + DECAY });
                } else {
                    for _ in 0..n {
                        f.items.push(Ground { id, n: 1, at, gone: tick + DECAY });
                    }
                }
            }
        }
        self.floor.items.retain(|g| g.gone > tick);
        if let Some((id, at)) = self.floor.take {
            if self.f().site().1 == at {
                self.floor.take = None;
                if let Some(j) = self.floor.items.iter().position(|g| g.id == id && g.at == at) {
                    let (g, kinds) = (self.floor.items[j], self.kinds());
                    if add(&mut self.fm().body().inv[..], g.id, g.n, crate::floor::stacks(g.id)) {
                        self.floor.items.remove(j);
                        if !kinds.contains(&g.id) {
                            self.floor.carried += crate::floor::worth(g.id) * g.n as i64;
                        }
                    }
                }
            }
        }
    }

    /// The familiar entry's floor columns (Boss.familiarObs): the supplies the kit uses lying there,
    /// the nearest's offset and distance, the other items, the most valuable's worth and distance, the worth of the
    /// other items carried, the step's takes.
    fn floor_cols(&self, c: &mut [f64; FAM_COLS]) {
        let (me, kinds) = (self.f().site().1, self.kinds());
        let worth = |v: i64| (1.0 + v as f64).log10() / 6.0;
        let sup: Vec<&Ground> = self.floor.items.iter().filter(|g| kinds.contains(&g.id)).collect();
        let loot = self.floor.items.len() - sup.len();
        c[18] = sup.len().min(8) as f64 / 8.0;
        if let Some(g) = self.floor_pick(true) {
            c[19] = (g.at.0 - me.0) as f64 / 16.0;
            c[20] = (g.at.1 - me.1) as f64 / 16.0;
            c[21] = cheb(g.at, me) as f64 / 16.0;
        }
        c[22] = loot.min(8) as f64 / 8.0;
        if let Some(g) = self.floor_pick(false) {
            c[23] = worth(crate::floor::worth(g.id) * g.n as i64);
            c[24] = cheb(g.at, me) as f64 / 16.0;
        }
        c[25] = worth(self.floor.carried);
        c[27] = self.floor.took as f64;
    }

    /// The room's tick (its world's clock).
    fn tick(&self) -> i32 {
        self.f().tick()
    }

    /// DeathTask's lost items (all but the always kept and the three most valuable by high alchemy, unskulled, no Protect Item) and their
    /// guide prices, over what the player carries and wears now, with what a beast of burden carries (R43).
    fn lost(&self) -> (i64, Vec<i32>) {
        let t = tables();
        let (alch, guide) = if self.cfg.league { (&t.league_alch, &t.league_guide) } else { (&t.alch, &t.guide) };
        let (mut units, mut floor): (Vec<i32>, i64) = (Vec::new(), 0);
        self.f().items(&mut |id, n| {
            // R43: what the floor gave that no kit carries goes whole, at its worth
            if self.cfg.floor && !alch.contains_key(&id) && crate::floor::known(id) {
                floor += crate::floor::worth(id) * n as i64;
            } else if !t.kept.contains(&id) {
                for _ in 0..n {
                    units.push(id);
                }
            }
        });
        let mut order: Vec<usize> = (0..units.len()).collect();
        order.sort_by_key(|&k| std::cmp::Reverse(alch.get(&units[k]).copied().unwrap_or(0)));
        let lost: Vec<i32> = order.iter().skip(3).map(|&k| units[k]).collect();
        // and a beast of burden's load (Boss.lose, atRisk: it drops with the familiar's dismissal)
        let bob: i64 = if self.fam.out { self.fam.bob.iter().filter(|x| x.n > 0).map(|x| guide.get(&x.id).copied().unwrap_or(0) * x.n as i64).sum() } else { 0 };
        (lost.iter().map(|id| guide.get(id).copied().unwrap_or(0)).sum::<i64>() + bob + floor, lost)
    }

    /// Boss.lose: a death's loss into gp_lost, each lost gear piece a spare from the bank; whether one was left for each.
    fn lose(&mut self) -> bool {
        let (gp, lost) = self.lost();
        self.gp_lost += gp;
        let gear = self.gear();
        let mut refit = true;
        for id in lost {
            if let Some(k) = gear.iter().position(|&g| g == id) {
                if self.spares[k] > 0 { self.spares[k] -= 1 } else { refit = false }
            }
        }
        refit
    }

    /// Boss.restock: the way back and in again, a new kit, the room as a new arrival finds it; the legs charged.
    fn restock(&mut self, died: bool) {
        self.refit();
        self.kits_left -= 1;
        self.trips += 1;
        if !died {
            self.leaves += 1;
        }
        let cost = if died { self.legs.death } else { self.legs.out } + self.legs.bank + self.legs.inbound;
        self.leg_ticks += cost;
        self.ticks += cost;
    }

    /// The share of the kill's hitpoints still to take off (Boss.remaining).
    fn remaining(&self) -> f64 {
        let f = self.f();
        let (kings, whole) = (f.kings(), f.whole() as f64);
        if self.team() {
            return (0..kings).map(|s| self.team_hp[s]).sum::<i32>() as f64 / whole;
        }
        if kings > 1 {
            (0..kings).map(|s| if self.downed[s] { 0 } else { self.hp[s] }).sum::<i32>() as f64 / whole
        } else {
            (self.hp[0] as f64 + (whole / f.forms() as f64) * (f.forms() - 1 - self.form) as f64) / whole
        }
    }

    /// One step: the act, a tick, Boss.settle for the seat.
    pub fn step(&mut self, a: &[i32], row: &mut [f32], mask: &mut [i8]) -> Out {
        self.act(a);
        self.show_fam(true);
        self.fm().world_tick();
        self.settle(row, mask)
    }

    /// A step's part after the tick: Boss.settle for the seat.
    fn settle(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        if self.team() {
            return self.settle_team(row, mask);
        }
        // R39: a titan killed in the room is gone (Familiar.finalizeDeath: dismissed)
        if self.fm().titan_died() {
            self.fam.out = false;
        }
        self.devoured();
        // R43: the familiar's tick (an NPC's, after the room's pulses and NPCs)
        if self.fam.out {
            let me = self.f().site().1;
            let mut fam = self.fam;
            fam.tick(&mut self.fm().body(), me);
            self.fam = fam;
            if self.fam.summon == Some(TITAN) {
                // its own tile is the room's (it walks and fights there); its time up, it leaves the room
                if !self.fam.out {
                    self.fm().titan_out();
                } else if let Some((_, at, _)) = self.f().titan() {
                    self.fam.at = at;
                }
            }
        }
        let f = self.fm();
        f.land();
        if !f.dead() {
            f.resume();
        }
        self.steps += 1;
        self.ticks += 1;
        if self.benched {
            return self.settle_out(row, mask);
        }
        let (kings, forms) = (self.f().kings(), self.f().forms());
        // the boss's form: the Queen's first dies and she rises in her second; a trip's boss, after a kill, waits to stand in his first again
        if self.f().hp(0).is_some() {
            if self.respawning {
                if self.f().hp(0).unwrap_or(0) > 0 && self.f().form() == 0 {
                    self.respawning = false;
                }
            } else {
                self.form = self.form.max(self.f().form());
            }
        }
        let (mut dealt_boss, mut dealt_minions, mut kills) = (0, 0, 0);
        // R43's floor: the NPCs that died this step (id, tile, a killing form or king), whose drops land
        let mut died: Vec<(i32, (i32, i32), bool)> = Vec::new();
        let floor = self.cfg.floor && !self.party;
        for s in 0..5 {
            let now = self.f().hp(s).unwrap_or(0);
            let fell = (self.hp[s] - now).max(0);
            if floor && self.hp[s] > 0 && now == 0 && (s > 0 || kings > 1 || self.f().form() == forms - 1) {
                if let Some((id, at)) = self.f().npc(s) {
                    died.push((id, at, s == 0 || s < kings));
                }
            }
            if kings > 1 && s < kings {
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
        if self.cfg.floor {
            self.floor_tick(&died);
        }
        let taken = self.fm().take_taken();
        self.dealt_boss += dealt_boss;
        self.minion_kills += kills;
        self.taken_all += taken;
        let (food, doses) = self.f().supplies();
        // a withdrawal's food and doses added back, and the scrolls a special read (Boss.settle's gainFood, gainDoses, read)
        let ate = (self.food + self.fam.gain_food - food).max(0);
        let drank = (self.doses + self.fam.gain_doses - doses).max(0);
        (self.food, self.doses) = (food, doses);
        (self.fam.gain_food, self.fam.gain_doses) = (0, 0);
        let read = match self.fam.s() {
            Some(s) => {
                let now = count(&self.fm().body().inv[..], s.scroll);
                std::mem::replace(&mut self.fam.scrolls, now) - now
            }
            None => 0,
        }
        .max(0);
        self.ate_all += ate;
        self.drank_all += drank;
        let died = self.f().dead();
        let killed = !died && if kings > 1 { (0..kings).all(|s| self.downed[s]) } else { self.f().hp(0).is_some() && self.hp[0] == 0 && self.form == forms - 1 && !self.respawning };
        let trip = self.trip();
        if killed && trip {
            self.kills += 1;
            self.form = 0;
            self.downed = [false; 5];
            self.respawning = kings == 1;
        }
        let teleported = !died && self.teleport_at >= 0 && self.tick() >= self.teleport_at;
        let hour = self.hour();
        if hour && died {
            self.deaths += 1;
        }
        let legs_before = self.leg_ticks;
        let lost_before = self.gp_lost;
        let refit = !died || self.lose();
        let lost_kills = if trip || self.cfg.price_fights { lost_price((self.gp_lost - lost_before) as f64 / self.drop_value()) } else { 0.0 };
        let one = self.cfg.one_trip;
        let restocked = hour && !one && (died || self.leaving) && self.kits_left > 0 && refit;
        let gone = one && self.leaving;
        // the step's prayer correctness, before a restock's refit carries the hour's on
        let protected = self.fm().prayed()[0];
        if restocked {
            self.restock(died);
        }
        self.leaving = false;
        let share = dealt_boss as f64 / self.f().whole() as f64;
        let by = std::mem::take(self.fm().prayed_by());
        let prayer: f64 = (0..3).map(|s| self.cfg.prayer_pay[s] * by[s]).sum();
        let spent = if hour { (self.leg_ticks - legs_before) + if died && !restocked { (BUDGET_HOUR - self.ticks).max(0) } else { 0 } } else { 0 };
        let parts = [if killed { KILL } else { 0.0 }, DAMAGE * share, if died { DEATH } else { 0.0 } - KILL * lost_kills, SUPPLY * (ate + drank + read) as f64,
            TIME + HOUR_TICK * spent as f64, prayer];
        let r: f64 = parts.iter().sum();
        let terminated = (killed && !trip) || (died && !restocked) || teleported || gone;
        let truncated = !terminated && self.ticks >= self.budget();
        if self.party && (died || teleported || gone) {
            self.back_at = self.tick() + if died { self.legs.death } else { self.legs.out } + self.legs.bank + self.legs.inbound;
        }
        self.done = terminated || truncated;
        self.returned += r;
        self.ev = [dealt_boss as f64 / 50.0, dealt_minions as f64 / 50.0, taken as f64 / 50.0, kills as f64, ate as f64, drank as f64, 1.0 / 8.0];
        self.observe(row);
        self.masks(mask);
        (self.fam.withdrew, self.fam.healed, self.floor.took) = (0, 0, 0);
        self.fm().mark();
        let mut out = Out { reward: r, terminated, truncated, info: [0.0; INFO] };
        self.info(&mut out, dealt_boss, taken, killed, died, dealt_minions, teleported);
        out.info[17] = protected as f32;
        self.fm().prayed()[0] = 0.0;
        out
    }

    /// A party member's step on its way back (Cfg.walk_back): paid nothing, every head shut, in at the door once its legs are
    /// walked.
    fn settle_out(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        let back = self.tick() >= self.back_at;
        if back {
            self.benched = false;
            self.fm().stand(true);
            self.respawning = self.f().hp(0) == Some(0);
            // Boss.settle: its familiar called in beside it at once (Familiar.call)
            if self.fam.out {
                let me = self.f().site().1;
                (self.fam.at, self.fam.me) = ((me.0, me.1 + 1), me);
            }
        }
        self.snapshot();
        self.fm().take_taken();
        *self.fm().prayed_by() = [0.0; 3];
        self.ev = [0.0; 7];
        self.observe(row);
        self.masks(mask);
        self.fm().mark();
        let mut out = Out::default();
        self.info(&mut out, 0, 0, false, false, 0, false);
        out.info[40] = 1.0;
        out
    }

    /// info: 0 dealt the boss (the step's), 1 taken (the step's), 2 a kill this step, 3 died this step, 4 reset, 5 steps,
    /// 6 ticks (the legs in), 7 return, 8 bodyguards killed, 9 timeout, 10 boss left, 11 dealt the boss, 12 taken, 13
    /// food used, 14 doses used, 15 hitpoints left, 16 prayed right, 17 the step's prayer correctness, 18 dealt the
    /// bodyguards (the step's), 19-23 taken by source (the room's first five: Graardor's melee and slam and each
    /// sergeant's; a general's melee, ranged and magic and its melee and magic bodyguard's; a lair's own), 24 kills, 25
    /// deaths, 26 leaves, 27 trips, 28 leg ticks, 29 kits left, 30 gp lost, 31 the boss's mean drop (gp), 32
    /// teleported, 33 the boss (BOSSES' index), 34 the fewest spares left, 35 kills an hour, 36-38 taken by the room's
    /// sources 6-8, 39 the short-kit drill drawn, 40 a benched seat's step (Boss.settle's: a team fight's fallen seat
    /// waiting outside it); the episode's unless said.
    fn info(&mut self, out: &mut Out, dealt: i32, taken: i32, killed: bool, died: bool, dealt_minions: i32, teleported: bool) {
        let remaining = self.remaining();
        let (hp, by) = (self.f().hitpoints(), self.f().taken_by());
        let pr = *self.fm().prayed();
        let i = &mut out.info;
        i[0] = dealt as f32;
        i[1] = taken as f32;
        i[2] = killed as i32 as f32;
        i[3] = died as i32 as f32;
        i[5] = self.steps as f32;
        i[6] = self.ticks as f32;
        i[7] = self.returned as f32;
        i[8] = self.minion_kills as f32;
        i[9] = out.truncated as i32 as f32;
        i[10] = remaining as f32;
        i[11] = self.dealt_boss as f32;
        i[12] = self.taken_all as f32;
        i[13] = self.ate_all as f32;
        i[14] = self.drank_all as f32;
        i[15] = hp as f32;
        i[16] = if pr[2] > 0.0 { (pr[1] / pr[2]) as f32 } else { 0.0 };
        i[17] = pr[0] as f32;
        i[18] = dealt_minions as f32;
        for s in 0..8 {
            i[if s < 5 { 19 + s } else { 31 + s }] = (self.taken_by[s] + by[s]) as f32;
        }
        i[24] = if self.trip() { self.kills } else { killed as i32 } as f32;
        i[25] = self.deaths as f32;
        i[26] = self.leaves as f32;
        i[27] = self.trips as f32;
        i[28] = self.leg_ticks as f32;
        i[29] = self.kits_left as f32;
        i[30] = self.gp_lost as f32;
        i[31] = self.drop_value() as f32;
        i[32] = teleported as i32 as f32;
        i[33] = self.boss as f32;
        i[34] = if self.hour() { self.spares.iter().copied().min().unwrap_or(0) as f32 } else { 0.0 };
        i[35] = (self.kills as f64 * BUDGET_HOUR as f64 / self.ticks.max(BUDGET_HOUR) as f64) as f32;
        i[39] = self.short as i32 as f32;
    }

    /// What a death now would lose, in kills of the boss's mean drop: the risk entry's log10(1 + kills) / 2.
    fn risk(&self) -> f64 {
        (1.0 + self.lost_gp() as f64 / self.drop_value()).log10() / 2.0
    }

    /// lost()'s coins without its list, for every tick's risk entry: the items priced again only when what the room
    /// holds changed (items_gp), a beast of burden's load added.
    fn lost_gp(&self) -> i64 {
        let key = (self.cfg.league, self.cfg.floor);
        let mut memo = self.risk_items.take();
        let (mut k, mut same) = (0, memo.0 == Some(key));
        if !same {
            memo.1.clear();
        }
        self.f().items(&mut |id, n| {
            if same && memo.1.get(k) != Some(&(id, n)) {
                same = false;
                memo.1.truncate(k);
            }
            if !same {
                memo.1.push((id, n));
            }
            k += 1;
        });
        if !same || k != memo.1.len() {
            memo.1.truncate(k);
            memo.2 = self.items_gp(&memo.1);
            memo.0 = Some(key);
        }
        let gp = memo.2;
        self.risk_items.replace(memo);
        let guide = if self.cfg.league { &tables().league_guide } else { &tables().guide };
        let bob: i64 = if self.fam.out { self.fam.bob.iter().filter(|x| x.n > 0).map(|x| guide.get(&x.id).copied().unwrap_or(0) * x.n as i64).sum() } else { 0 };
        gp + bob
    }

    /// The coins lost() gives for these items, without its list: each item looked up once, not each unit of a stack,
    /// and the three kept found as its stable sort ranks them (the higher alchemy first, the earlier on a tie).
    fn items_gp(&self, items: &[(i32, i32)]) -> i64 {
        let t = tables();
        let (alch, guide) = if self.cfg.league { (&t.league_alch, &t.league_guide) } else { (&t.alch, &t.guide) };
        let (mut all, mut floor) = (0i64, 0i64);
        let (mut top, mut kept) = ([(0i64, 0i64); 3], 0usize); // the three kept units' (alchemy, guide), best first
        for &(id, n) in items {
            if self.cfg.floor && !alch.contains_key(&id) && crate::floor::known(id) {
                floor += crate::floor::worth(id) * n as i64;
            } else if !t.kept.contains(&id) && n > 0 {
                let (a, g) = (alch.get(&id).copied().unwrap_or(0), guide.get(&id).copied().unwrap_or(0));
                all += g * n as i64;
                for _ in 0..n.min(3) {
                    let k = top[..kept].iter().position(|u| u.0 < a).unwrap_or(kept);
                    if k < 3 {
                        top.copy_within(k..2, k + 1);
                        top[k] = (a, g);
                        kept = (kept + 1).min(3);
                    }
                }
            }
        }
        all - top[..kept].iter().map(|u| u.1).sum::<i64>() + floor
    }

    /// Boss.observe and privileged for the seat's layouts: the room's own row laid out in the seat's columns, with what
    /// the seat adds.
    pub fn observe(&mut self, row: &mut [f32]) {
        if self.team() {
            return self.observe_team(row);
        }
        let (form, downed) = (self.form, self.downed);
        let (dealt, taken, kills, ev) = (self.dealt_boss, self.taken_all, self.minion_kills, self.ev);
        self.fm().show(dealt, taken, kills, ev, form, downed);
        let mut fam_cols = {
            let (me, vials, fam) = (self.f().site().1, self.f().vials(), self.fam);
            fam.observe(&self.fm().body(), me, vials)
        };
        // R39: a steel titan's health and whether an NPC attacks it (a yak's and a unicorn's: whole, never)
        if let (Some(TITAN), Some((hp, _, attacked))) = (self.fam.summon, self.f().titan()) {
            fam_cols[3] = hp as f64 / crate::titan::npc().hp as f64;
            fam_cols[5] = b(attacked);
        }
        // manta rays carried (an own kit's, or the floor's picked up), floor or none
        fam_cols[16] = {
            let mut n = 0;
            self.f().items(&mut |id, k| if id == MANTA { n += k });
            n as f64 / 4.0
        };
        if self.cfg.floor {
            self.floor_cols(&mut fam_cols);
        }
        let f = self.f();
        let mut own = [0f32; 256];
        f.observe(&mut own);
        let lay = f.layout();
        let progress = (self.ticks as f64 / self.budget() as f64) as f32;
        let hour = self.hour();
        let mut c = 0;
        let mut put = |row: &mut [f32], v: f32| {
            row[c] = v;
            c += 1;
        };
        // general: which of the five, the boss's styles (melee, ranged, magic), melee reaches it, the kit is ranged;
        // the hour's five more
        for k in 0..5 {
            put(row, b(self.boss == k) as f32);
        }
        let traits: &[f32] = match lay {
            Layout::Boss => &[1.0, 1.0, 0.0, 1.0, if f.site().3 > 0 { 1.0 } else { 0.0 }],
            Layout::Gwd => &own[4..9],
            Layout::Pvm | Layout::Team => &own[8..13],
        };
        for &v in traits {
            put(row, v);
        }
        if hour {
            for k in 5..10 {
                put(row, b(self.boss == k) as f32);
            }
        }
        // self: the room's columns to the fight's progress (a fifth guard's target, the potion kinds its space lacks
        // as zeros), the seat's progress, the ranged and special columns, the next hit's kind
        let (s0, npc0, ncols, ev0, priv0) = match lay {
            Layout::Boss => (0, 48, 16, 112, 119),
            Layout::Gwd => (9, 63, 17, 131, 138),
            Layout::Pvm | Layout::Team => (13, 72, 26, 202, 209),
        };
        let s = &own[s0..];
        match lay {
            Layout::Boss => {
                for &v in s[0..16].iter().chain([0.0].iter()).chain(&s[16..39]).chain([f.ranging().0 as f32, 0.0].iter()).chain(&s[39..47]) {
                    put(row, v);
                }
                put(row, progress);
                let [rl, rb] = f.ranged();
                for v in [rl as f32, rb as f32, 0.0, (f.special_cost() as f64 / 100.0) as f32] {
                    put(row, v);
                }
            }
            Layout::Gwd => {
                for &v in s[0..16].iter().chain([0.0].iter()).chain(&s[16..49]) {
                    put(row, v);
                }
                put(row, progress);
                for &v in &s[50..54] {
                    put(row, v);
                }
            }
            Layout::Pvm | Layout::Team => {
                for &v in &s[0..50] {
                    put(row, v);
                }
                put(row, progress);
                for &v in &s[51..55] {
                    put(row, v);
                }
            }
        }
        for v in f.incoming() {
            put(row, v as f32);
        }
        // npcs: each slot's columns as the room has them to its main attack's reach (the `boss` space's melee kit: next
        // to it), then its last swing's kind, its protection prayers, a later form
        for k in 0..5 {
            if f.hp(k).is_none() {
                for _ in 0..25 {
                    put(row, 0.0);
                }
                continue;
            }
            let nb = &own[npc0 + ncols * k..npc0 + ncols * (k + 1)];
            match lay {
                Layout::Pvm | Layout::Team => {
                    for &v in &nb[0..25] {
                        put(row, v);
                    }
                    continue;
                }
                Layout::Boss => {
                    for &v in &nb[0..16] {
                        put(row, v);
                    }
                    put(row, b(f.reaches(k)) as f32);
                }
                Layout::Gwd => {
                    for &v in &nb[0..17] {
                        put(row, v);
                    }
                }
            }
            for v in f.swing(k) {
                put(row, v as f32);
            }
            for _ in 0..3 {
                put(row, 0.0);
            }
            put(row, b(k == 0 && self.form > 0) as f32);
        }
        // events
        for &v in &own[ev0..ev0 + 7] {
            put(row, v);
        }
        // familiar (R43): the trip's familiar, its state, what a beast of burden carries, the step's; the summoning level
        // (the kit's fixture leaves it at 1), empty vials carried
        for v in fam_cols {
            put(row, v as f32);
        }
        if hour {
            let l = self.legs;
            put(row, (1.0 - self.ticks as f64 / BUDGET_HOUR as f64).max(0.0) as f32);
            put(row, (self.kits_left as f64 / l.kits.max(1) as f64) as f32);
            put(row, (self.trips as f64 / 10.0) as f32);
            put(row, ((l.out + l.bank + l.inbound) as f64 / 1000.0) as f32);
            put(row, (self.spares.iter().copied().min().unwrap_or(0) as f64 / l.spares.max(1) as f64) as f32);
            put(row, ((1.0 + self.gp_lost as f64).log10() / 8.0) as f32);
        }
        put(row, self.risk() as f32);
        // terrain (R30): the player's tile and the eight a step away, five bits each (path::terrain)
        let (g, me, boss, range) = f.site();
        let mut t = [0f32; TERRAIN];
        crate::path::terrain(g, me, boss, range, &mut t);
        for v in t {
            put(row, v);
        }
        for v in self.late() {
            put(row, v);
        }
        // privileged: the boss's hitpoints, five guards', the boss's defence, the hits on their way, progress, bodyguards
        // killed, the forms still to beat
        let p = &own[priv0..];
        let guards = match lay {
            Layout::Pvm => 4,
            _ => 3,
        };
        for &v in &p[0..1 + guards] {
            put(row, v);
        }
        for _ in guards..4 {
            put(row, 0.0);
        }
        put(row, p[1 + guards]);
        put(row, p[2 + guards]);
        put(row, progress);
        put(row, p[4 + guards]);
        put(row, ((f.forms() - self.form) as f64 / 2.0) as f32);
    }

    /// The `mates` and `build` entries: a party's other players (the others of a team fight in the order they came in, else of
    /// the room in theirs), then the player's own build.
    fn late(&self) -> [f32; LATE] {
        let (f, mut out) = (self.f(), [0.0; LATE]);
        let (me, others) = match f.fight() {
            Some(x) => (x.me, x.stage().map_or_else(|| (0..x.np).collect(), |st| st.players(x))),
            None => (0, Vec::new()),
        };
        for (k, i) in others.into_iter().filter(|&i| i != me).take(crate::build::MATES).enumerate() {
            if let Some((styles, levels)) = f.mate(i) {
                let at = k * crate::build::MATE_COLS;
                out[at..at + crate::build::MATE_COLS].copy_from_slice(&crate::build::team_mate(styles, &levels));
            }
        }
        let (styles, levels) = f.arms();
        out[LATE - crate::build::COLS..].copy_from_slice(&crate::build::block(&levels, styles, false, false));
        out
    }

    /// Boss.masks for the seat's heads.
    pub fn masks(&mut self, m: &mut [i8]) {
        if self.team() {
            return self.masks_team(m);
        }
        let fm = {
            let (fam, live, me) = (self.fam, !self.f().dead(), self.f().site().1);
            let mut m = fam.masks(&self.fm().body(), live, me);
            if fam.summon == Some(TITAN) {
                // R39: Steel of Legends, open where it would fire (Boss.titanReady)
                let s = &SUMMONS[TITAN];
                m[0] = live && fam.near(me) && fam.special >= s.cost && count(&self.fm().body().inv[..], s.scroll) > 0 && self.f().titan_ready();
            }
            m
        };
        // R43's floor: a take, open with a slot free and such an item lying there
        let free = self.cfg.floor && !self.f().dead() && self.free();
        let takes = [free && self.floor_pick(true).is_some(), free && self.floor_pick(false).is_some()];
        let f = self.f();
        let mut own = [0i8; 64];
        f.masks(&mut own);
        let live = !f.dead();
        // attack 3, target 6, prayer 5, boost 3, potion 9, food 4, move 5: the room's own with what its space lacks shut
        match f.layout() {
            Layout::Pvm | Layout::Team => m[0..35].copy_from_slice(&own[0..35]),
            Layout::Gwd => {
                m[0..8].copy_from_slice(&own[0..8]);
                m[8] = 0;
                m[9..35].copy_from_slice(&own[8..34]);
            }
            Layout::Boss => {
                m[0..8].copy_from_slice(&own[0..8]);
                m[8] = 0;
                m[9..17].copy_from_slice(&own[8..16]);
                m[17..24].copy_from_slice(&own[16..23]);
                m[24] = f.ranging().1 as i8;
                m[25] = 0;
                m[26..35].copy_from_slice(&own[23..32]);
            }
        }
        // the kit's boost prayer by its levels (Piety: 70 Prayer and 70 Defence)
        if !f.boost_open() {
            m[15] = 0;
        }
        // familiar 7 (R43): the special, the spare pouch, a withdrawal of each kind; inventory 4: a vial to drop; leave 2
        m[35] = 1;
        for k in 0..6 {
            m[36 + k] = fm[k] as i8;
        }
        m[42] = 1;
        m[43] = (live && f.vials() > 0) as i8;
        m[44] = takes[0] as i8;
        m[45] = takes[1] as i8;
        m[46] = 1;
        m[47] = (live && if self.hour() { self.kits_left > 0 } else { self.teleport_at < 0 }) as i8;
        // tile 9: a step to each open tile next to the player, when the run asks for them
        let (g, me, _, _) = f.site();
        m[48] = 1;
        for (k, &d) in COMPASS.iter().enumerate() {
            m[49 + k] = (self.cfg.tiles && live && step_open(g, me, d)) as i8;
        }
        // set 3 (R30 (c)): the main set, the second set, open in a switch run's kit while the other is in use
        let sets = f.sets();
        m[57] = 1;
        m[58] = (self.cfg.switch && sets[0]) as i8;
        m[59] = (self.cfg.switch && sets[1]) as i8;
        if self.benched {
            shut(m, &[3, 6, 5, 3, 9, 4, 5, 7, 4, 2, 9, 3]);
        }
    }
}

// ---- the team fights (platform.rl.Team over Boss's seat) ----

impl Episode {
    /// Boss.stood in a staged fight: a boss's hitpoints the kill still has to take off (Stage.left), another NPC's while it stands.
    fn team_stood(&self, s: usize) -> i32 {
        let x = self.f().fight().expect("a team fight's room");
        if s < x.general().kings as usize {
            x.stage().unwrap().left(x, s)
        } else {
            self.f().hp(s).unwrap_or(0)
        }
    }

    /// Boss.settle for a staged fight's seat: a benched seat waits, paid nothing; the bosses' fall (a heal or a brother
    /// risen again taken back), a death let go by the fight and the way back in charged (Team.LEG at the hour's price),
    /// the kill ending every seat in it, the fight's age its budget.
    fn settle_team(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.devoured();
        // the familiar's tick, as a trip's (its NPC ticks wherever its player is, benched outside or in the fight)
        if self.fam.out {
            let me = self.f().site().1;
            let mut fam = self.fam;
            fam.tick(&mut self.fm().body(), me);
            self.fam = fam;
        }
        let benched = self.benched;
        let f = self.fm();
        f.land();
        if !f.dead() && !benched {
            f.resume();
        }
        self.steps += 1;
        self.ticks += 1;
        let budget = crate::stage::BUDGET;
        if self.benched {
            let x = self.f().fight().unwrap();
            let st = x.stage().unwrap();
            let end = st.over(x) || st.started(x) != self.waits || x.tick - self.waits >= budget;
            if !end && self.back_at > 0 && x.tick >= self.back_at {
                // back from the bank: in, as Boss.begin enters a seat
                self.back_at = 0;
                self.enter();
                if !self.benched {
                    self.snapshot(); // what the team dealt while it was out is not this step's
                }
            }
        }
        if self.benched {
            let x = self.f().fight().unwrap();
            let st = x.stage().unwrap();
            let end = st.over(x) || st.started(x) != self.waits || x.tick - self.waits >= budget;
            self.done = end;
            self.ev = [0.0; 7];
            self.observe(row);
            self.masks(mask);
            self.fm().mark();
            let mut out = Out { reward: 0.0, terminated: false, truncated: end, info: [0.0; INFO] };
            self.info(&mut out, 0, 0, false, false, 0, false);
            out.info[40] = 1.0;
            return out;
        }
        let kings = self.f().kings();
        let (mut dealt_boss, mut dealt_minions, mut kills) = (0, 0, 0);
        for s in 0..crate::pvm::TEAM_SLOTS {
            let now = self.team_stood(s);
            if s < kings {
                dealt_boss += self.team_hp[s] - now;
            } else {
                dealt_minions += (self.team_hp[s] - now).max(0);
                if self.team_hp[s] > 0 && now == 0 {
                    kills += 1;
                }
            }
            self.team_hp[s] = now;
        }
        let taken = self.fm().take_taken();
        self.dealt_boss += dealt_boss;
        self.minion_kills += kills;
        self.taken_all += taken;
        let (food, doses) = self.f().supplies();
        // a withdrawal's food and doses added back, and the scrolls a special read (Boss.settle's gainFood, gainDoses, read)
        let ate = (self.food + self.fam.gain_food - food).max(0);
        let drank = (self.doses + self.fam.gain_doses - doses).max(0);
        (self.food, self.doses) = (food, doses);
        (self.fam.gain_food, self.fam.gain_doses) = (0, 0);
        let read = match self.fam.s() {
            Some(s) => {
                let now = count(&self.fm().body().inv[..], s.scroll);
                std::mem::replace(&mut self.fam.scrolls, now) - now
            }
            None => 0,
        }
        .max(0);
        self.ate_all += ate;
        self.drank_all += drank;
        let died = self.f().dead();
        let teleport_at = self.teleport_at;
        let x = self.fm().fight_mut().unwrap();
        let st = x.stage().unwrap();
        let me = x.me;
        // the fight lets its dead go (Team.clear), here and not as the hit lands
        if died {
            st.left_fight(x, me);
            st.fall(x, me);
        }
        let killed = !died && st.won(x);
        let left = !died && !st.players(x).contains(&me);
        // a leave's seat stays in the fight till its restart lets it go (Boss.clear), as its dead go now (Team.clear)
        let teleported = !died && teleport_at >= 0 && x.tick >= teleport_at;
        let expired = x.tick - st.started(x) >= budget;
        let now = x.tick;
        let protected = self.fm().prayed()[0];
        let share = dealt_boss as f64 / self.f().whole() as f64;
        let by = std::mem::take(self.fm().prayed_by());
        let prayer: f64 = (0..3).map(|s| self.cfg.prayer_pay[s] * by[s]).sum();
        let spent = if died || teleported { crate::stage::LEG } else { 0 };
        if died || teleported || left {
            let way = if died { self.legs.death } else { self.legs.out } + self.legs.bank + self.legs.inbound;
            self.back_at = if way > 0 { now + way } else { 0 };
        }
        let parts = [if killed { KILL } else { 0.0 }, DAMAGE * share, if died { DEATH } else { 0.0 }, SUPPLY * (ate + drank + read) as f64, TIME + HOUR_TICK * spent as f64, prayer];
        let r: f64 = parts.iter().sum();
        let terminated = killed || died || left || teleported;
        self.won = killed;
        let truncated = !terminated && (self.ticks >= budget || expired);
        self.done = terminated || truncated;
        self.returned += r;
        self.ev = [dealt_boss as f64 / 50.0, dealt_minions as f64 / 50.0, taken as f64 / 50.0, kills as f64, ate as f64, drank as f64, 1.0 / 8.0];
        self.observe(row);
        self.masks(mask);
        (self.fam.withdrew, self.fam.healed) = (0, 0);
        self.fm().mark();
        let mut out = Out { reward: r, terminated, truncated, info: [0.0; INFO] };
        self.info(&mut out, dealt_boss, taken, killed, died, dealt_minions, teleported);
        out.info[17] = protected as f32;
        self.fm().prayed()[0] = 0.0;
        out
    }

    /// Boss.observe and privileged in boss_team: the lair's own row (seven NPCs) in the seat's columns, the stage's.
    fn observe_team(&mut self, row: &mut [f32]) {
        let (dealt, taken, kills, ev) = (self.dealt_boss, self.taken_all, self.minion_kills, self.ev);
        self.fm().show(dealt, taken, kills, ev, 0, [false; 5]);
        let mut fam_cols = {
            let (me, vials, fam) = (self.f().site().1, self.f().vials(), self.fam);
            fam.observe(&self.fm().body(), me, vials)
        };
        fam_cols[16] = {
            let mut n = 0;
            self.f().items(&mut |id, k| if id == MANTA { n += k });
            n as f64 / 4.0
        };
        let budget = crate::stage::BUDGET;
        let progress = (self.ticks as f64 / budget as f64) as f32;
        let boss = self.boss;
        let f = self.f();
        let x = f.fight().expect("a team fight's room");
        let st = x.stage().expect("a team fight's stage");
        let mut own = [0f32; 320];
        x.observe(&mut own);
        let mut c = 0;
        let mut put = |row: &mut [f32], v: f32| {
            row[c] = v;
            c += 1;
        };
        // general: the five generals (none of them), the boss's styles now, melee reaches it, the kit is ranged, which team fight
        for _ in 0..5 {
            put(row, 0.0);
        }
        for v in st.styles(x) {
            put(row, b(v) as f32);
        }
        put(row, own[11]);
        put(row, own[12]);
        for k in 0..TEAM_BOSSES.len() {
            put(row, b(boss == BOSSES.len() + k) as f32);
        }
        // self (61: the target one-hot of 1 + 7)
        let s = &own[13..];
        for &v in &s[0..52] {
            put(row, v);
        }
        put(row, progress);
        for &v in &s[53..57] {
            put(row, v);
        }
        for v in f.incoming() {
            put(row, v as f32);
        }
        // npcs: 7 x (25 + shielded, reachable)
        let npc0 = 13 + 61;
        for k in 0..crate::pvm::TEAM_SLOTS {
            if x.in_slot(k).is_none() {
                for _ in 0..27 {
                    put(row, 0.0);
                }
                continue;
            }
            for &v in &own[npc0 + 26 * k..npc0 + 26 * k + 25] {
                put(row, v);
            }
            let up = x.alive(k);
            put(row, b(up && st.shielded(x, k)) as f32);
            put(row, b(up && x.lair.reachable(x, k)) as f32);
        }
        let ev0 = npc0 + 26 * crate::pvm::TEAM_SLOTS;
        for &v in &own[ev0..ev0 + 7] {
            put(row, v);
        }
        for v in fam_cols {
            put(row, v as f32);
        }
        // risk: a staged fight's death is safe
        put(row, 0.0);
        let (g, me, foe, range) = f.site();
        let mut t = [0f32; TERRAIN];
        crate::path::terrain(g, me, foe, range, &mut t);
        for v in t {
            put(row, v);
        }
        let mut team = [0f32; crate::stage::TEAM_COLS];
        x.team_cols(st, x.tick - st.started(x), &mut team);
        for v in team {
            put(row, v);
        }
        let mut hz = [0f32; crate::stage::HAZARD_COLS];
        x.hazard_cols(st, x.g(), &mut hz);
        for v in hz {
            put(row, v);
        }
        for v in self.late() {
            put(row, v);
        }
        // privileged: the boss's and four more NPCs' hitpoints, the boss's defence, the hits on their way, progress,
        // the NPCs killed, the forms still to beat
        let p = &own[ev0 + 7..];
        for &v in &p[0..5] {
            put(row, v);
        }
        put(row, p[5]);
        put(row, p[6]);
        put(row, progress);
        put(row, p[8]);
        put(row, (x.general().forms as f64 / 2.0) as f32);
    }

    /// Boss.masks in boss_team: a benched seat's every head shut.
    fn masks_team(&mut self, m: &mut [i8]) {
        let fm = {
            let (fam, live, me) = (self.fam, !self.f().dead(), self.f().site().1);
            fam.masks(&self.fm().body(), live, me)
        };
        let f = self.f();
        let x = f.fight().expect("a team fight's room");
        let st = x.stage().unwrap();
        let mut own = [0i8; 64];
        f.masks(&mut own);
        let live = !f.dead();
        // attack 3, target 8, prayer 5, boost 3, potion 9, food 4, move 5: the lair's own
        m[0..37].copy_from_slice(&own[0..37]);
        if !f.boost_open() {
            m[17] = 0;
        }
        m[37] = 1;
        for k in 0..6 {
            m[38 + k] = fm[k] as i8;
        }
        m[44] = 1;
        m[45] = (live && f.vials() > 0) as i8;
        m[46] = 0;
        m[47] = 0;
        m[48] = 1;
        m[49] = (live && self.teleport_at < 0) as i8;
        // tile: only off a marked tile, and never while held
        let (g, me, _, _) = f.site();
        let open = live && st.held_ticks(x, x.me) == 0 && st.marks(x).iter().any(|mk| mk.covers(me));
        m[50] = 1;
        for (k, &d) in COMPASS.iter().enumerate() {
            m[51 + k] = (open && step_open(g, me, d)) as i8;
        }
        let sets = f.sets();
        m[59] = 1;
        m[60] = (self.cfg.switch && sets[0]) as i8;
        m[61] = (self.cfg.switch && sets[1]) as i8;
        if self.benched {
            shut(m, &[3, 8, 5, 3, 9, 4, 5, 7, 4, 2, 9, 3]);
        }
    }
}

// ---- the floor (R43: what the bosses drop) ----

/// GroundItem's decay: a drop lies 200 ticks.
const DECAY: i32 = 200;
/// A death's drop lands after its death sequence (NPC.finalizeDeath): a killing form's or king's as seat_data.txt has
/// it, a bodyguard's this many ticks (the kernel's own: their death animations are not in the tables).
const GUARD_DEATH: i32 = 4;
/// the food a kit eats (Boss.Kit's eats, sharks and manta rays, and the combo's karambwan)
const FOODS: [i32; 3] = [385, 391, 3144];
const MANTA: i32 = 391;

/// A drop on the room's floor (GroundItem): what, how many (a stack; a non-stacking item lies one apiece), its tile and
/// the tick it is gone.
#[derive(Clone, Copy, Debug)]
pub struct Ground {
    pub id: i32,
    pub n: i32,
    pub at: (i32, i32),
    pub gone: i32,
}

/// The room's floor in one episode's hands: its drops, the deaths whose drops are still to land, its generators (the
/// world's own in the engine: drops are not forced rolls), the take under way (an item's id and tile: the walk, then
/// the pickup on its tile), and the worth of the other items picked up this trip.
#[derive(Clone, Debug, Default)]
pub struct Floor {
    pub items: Vec<Ground>,
    pub due: Vec<(i32, i32, (i32, i32))>,
    pub r: JavaRandom,
    pub t: Tlr,
    pub take: Option<(i32, (i32, i32))>,
    pub took: i32,
    pub carried: i64,
}

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}

/// The loadouts a trainer's episodes draw from (reset_args' pool, duel::gear::Pool's text: an entry a line, a side's
/// loadouts parted by `|`, the brackets by an empty line), each a boss's own kit ([crate::kits::loadout]).
pub struct Drawn {
    pub brackets: Vec<Vec<Vec<&'static crate::kits::Own>>>,
}

impl Drawn {
    /// None where a line is no loadout or a bracket is empty.
    pub fn parse(text: &str) -> Option<Drawn> {
        let entry = |line: &str| line.split('|').map(crate::kits::loadout).collect::<Option<Vec<_>>>();
        let brackets = text.split("\n\n").map(|b| b.lines().map(entry).collect::<Option<Vec<_>>>()).collect::<Option<Vec<_>>>()?;
        (!brackets.is_empty() && brackets.iter().all(|b| !b.is_empty())).then_some(Drawn { brackets })
    }
}

/// A room's draws from a pool, from a generator of its own (the fights' rolls stay as they are without one): a bracket,
/// then an entry, which is every member's where it is a whole side's, else each member draws its own from the bracket. A
/// party never ends as one, so a member that starts over under an entry it has already played draws the next, which the
/// others take as they start over.
pub struct Draw {
    pub pool: std::sync::Arc<Drawn>,
    pub r: JavaRandom,
    /// the members with a loadout of their own, which keep it
    pub fixed: Vec<bool>,
    /// what each member drew last (its entry's place in the pool, counted over the brackets; -1 none)
    pub drawn: Vec<i32>,
    /// the bracket and entry now, and who has played it
    now: Option<(usize, usize)>,
    played: Vec<bool>,
}

impl Draw {
    pub fn new(pool: std::sync::Arc<Drawn>, seed: i64, fixed: Vec<bool>) -> Draw {
        let n = fixed.len();
        Draw { pool, r: JavaRandom::new(mix(seed)), fixed, drawn: vec![-1; n], now: None, played: vec![false; n] }
    }
    /// Member `i`'s loadout for the episode it starts; none for one that keeps its own.
    fn next(&mut self, i: usize) -> Option<&'static crate::kits::Own> {
        if self.fixed[i] {
            return None;
        }
        let pool = self.pool.clone();
        if self.now.is_none() || self.played[i] {
            let k = self.r.next_int(pool.brackets.len() as i32) as usize;
            self.now = Some((k, self.r.next_int(pool.brackets[k].len() as i32) as usize));
            self.played.iter_mut().for_each(|p| *p = false);
        }
        let (k, mut e) = self.now.unwrap();
        let bracket = &pool.brackets[k];
        if bracket[e].len() == 1 && self.played.iter().any(|&p| p) {
            e = self.r.next_int(bracket.len() as i32) as usize;
        }
        self.played[i] = true;
        self.drawn[i] = (pool.brackets[..k].iter().map(|b| b.len()).sum::<usize>() + e) as i32;
        Some(bracket[e][i % bracket[e].len()])
    }
}

/// R41: a party's one room (env_reset's room: a group at one boss), which each member's episode plays in turn: the
/// room in a member's hands ([Party::with]) is in focus on it.
#[derive(Default)]
pub struct Party {
    pub room: Option<Box<dyn Room>>,
    /// its first start is over: a member's restart from then on rejoins the room as it stands
    pub started: bool,
}

impl Party {
    /// Member `i` of `eps` plays `f` with the party's room as its own.
    pub fn with<R>(&mut self, eps: &mut [Episode], i: usize, f: impl FnOnce(&mut Episode) -> R) -> R {
        let e = &mut eps[i];
        let b = e.cfg.bosses.trailing_zeros() as usize;
        assert!(e.cfg.bosses.count_ones() == 1, "a party's room is one boss's");
        if self.room.is_none() {
            let mut r = room(b, e.seed, e.index, &e.cfg).expect("a ported boss's room");
            r.party(eps.len());
            self.room = Some(r);
        }
        let e = &mut eps[i];
        e.party = true;
        e.rooms[b] = self.room.take();
        e.rooms[b].as_deref_mut().unwrap().focus(i);
        let out = f(e);
        self.room = e.rooms[b].take();
        out
    }

    /// One step of the party (env_step over its members, in their order): each member's act, or its restart (`acts`
    /// none, or a member's first head negative); one tick of the room; each one's settle or first row. Every member
    /// starts together the first time (the room made, the first member's generators its, then each one at the door);
    /// after, a restart rejoins the room as it stands.
    pub fn step(&mut self, eps: &mut [Episode], acts: Option<&[i32]>, rows: &mut [f32], masks: &mut [i8], sink: &mut dyn FnMut(usize, Out)) {
        let n = eps.len();
        let width = rows.len() / n;
        let fresh: Vec<bool> = (0..n).map(|i| !self.started || acts.map_or(true, |a| a[i * HEADS] < 0)).collect();
        let first = !self.started;
        for i in 0..n {
            if let Some(own) = eps[0].draw.as_mut().filter(|_| fresh[i]).and_then(|d| d.next(i)) {
                eps[i].cfg.own = Some(own);
            }
            if first && i > 0 {
                // the room's generators are its first member's; the others bring their restore clocks
                if let Some((_, c1, c2)) = eps[i].rolls {
                    eps[i].rolls = Some((-1, c1, c2));
                }
            }
            self.with(eps, i, |e| {
                if fresh[i] { e.begin(!first || i > 0) } else { e.act(&acts.unwrap()[i * HEADS..(i + 1) * HEADS]) }
                e.show_fam(!fresh[i]);
            });
        }
        self.started = true;
        self.room.as_deref_mut().unwrap().world_tick();
        for i in 0..n {
            let mw = masks.len() / n;
            let (r, m) = (&mut rows[i * width..(i + 1) * width], &mut masks[i * mw..(i + 1) * mw]);
            let o = self.with(eps, i, |e| if fresh[i] { e.first(r, m) } else { e.settle(r, m) });
            sink(i, o);
        }
    }
}

/// N players' episodes stepped together: rows (the mode's width + PRIV) and masks into the caller's arrays. With `room`
/// over 1 (R41), each `room` players in turn are a party at one boss ([Party]).
pub struct Kernel {
    pub eps: Vec<Episode>,
    pub threads: usize,
    pool: Option<Pool>,
    pub room: usize,
    pub parties: Vec<Party>,
}

impl Kernel {
    pub fn new(n: usize, seed: i64, cfg: Cfg, threads: usize) -> Kernel {
        Kernel { eps: (0..n).map(|k| Episode::new(seed, k as i64, cfg)).collect(), threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)), room: 1,
            parties: Vec::new() }
    }

    /// R41: every `room` players a party at one boss (env_reset's room), each episode one trip of the hour (one_trip);
    /// the parties start afresh at the next reset.
    pub fn rooms(&mut self, room: usize) {
        assert!(room >= 1 && self.eps.len() % room == 0, "a room divides the players");
        self.room = room;
        for e in self.eps.iter_mut() {
            e.cfg.one_trip = room > 1 || e.cfg.one_trip;
        }
        self.parties = if room > 1 { (0..self.eps.len() / room).map(|_| Party::default()).collect() } else { Vec::new() };
    }

    /// The parties' steps (`acts` none: every one's reset), a party a job.
    fn each_party<T: Fn(usize, &Out) + Sync>(&mut self, acts: Option<&[i32]>, rows: &mut [f32], masks: &mut [i8], sink: T) {
        let (k, row, mw, many) = (self.room, self.row(), self.masks(), self.parties.len() >= 16);
        if acts.is_none() {
            for p in self.parties.iter_mut() {
                *p = Party::default();
            }
        }
        let jobs = self.parties.iter_mut().zip(self.eps.chunks_mut(k)).zip(rows.chunks_mut(k * row).zip(masks.chunks_mut(k * mw))).enumerate();
        let run = |(c, ((p, eps), (rs, ms))): (usize, ((&mut Party, &mut [Episode]), (&mut [f32], &mut [i8])))| {
            p.step(eps, acts.map(|a| &a[c * k * HEADS..(c + 1) * k * HEADS]), rs, ms, &mut |i, o| sink(c * k + i, &o));
        };
        match self.pool.as_ref().filter(|_| many) {
            None => jobs.for_each(run),
            Some(pool) => {
                let jobs = Mutex::new(jobs);
                pool.run(&|| loop {
                    let Some(j) = jobs.lock().unwrap().next() else { break };
                    run(j);
                });
            }
        }
    }

    pub fn row(&self) -> usize {
        self.eps.first().map_or(HOUR_OBS, |e| e.obs_width()) + PRIV
    }
    /// a player's mask bytes (a team fight's target head is two wider)
    pub fn masks(&self) -> usize {
        self.eps.first().map_or(MASKS, |e| e.mask_width())
    }

    fn each<F: Fn(&mut Episode, &mut [f32], &mut [i8], usize) -> Out + Sync, T: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], f: F, sink: T) {
        let n = self.eps.len();
        let row = self.row();
        let mw = self.masks();
        let Some(pool) = self.pool.as_ref().filter(|_| n >= 64) else {
            for (k, (ep, (r, m))) in self.eps.iter_mut().zip(rows.chunks_mut(row).zip(masks.chunks_mut(mw))).enumerate() {
                sink(k, &f(ep, r, m, k));
            }
            return;
        };
        let per = (n / (self.threads * 16)).clamp(8, 256);
        let parts = Mutex::new(self.eps.chunks_mut(per).zip(rows.chunks_mut(per * row).zip(masks.chunks_mut(per * mw))).enumerate());
        pool.run(&|| loop {
            let Some((c, (eps, (rs, ms)))) = parts.lock().unwrap().next() else { break };
            for (k, (ep, (r, m))) in eps.iter_mut().zip(rs.chunks_mut(row).zip(ms.chunks_mut(mw))).enumerate() {
                sink(c * per + k, &f(ep, r, m, c * per + k));
            }
        });
    }

    pub fn reset_to<T: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: T) {
        if self.room > 1 {
            return self.each_party(None, rows, masks, sink);
        }
        self.each(rows, masks, |e, r, m, _| e.restart(r, m), sink);
    }

    /// `acts`: HEADS a player; a negative first head starts that player's episode over.
    pub fn step_to<T: Fn(usize, &Out) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: T) {
        if self.room > 1 {
            return self.each_party(Some(acts), rows, masks, sink);
        }
        self.each(rows, masks, |e, r, m, k| {
            let a = &acts[k * HEADS..(k + 1) * HEADS];
            if a[0] < 0 { e.restart(r, m) } else { e.step(a, r, m) }
        }, sink);
    }
}
