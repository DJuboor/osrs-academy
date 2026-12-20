//! The Kalphite King (content.boss.kalphiteking.KalphiteKing: R42's boss_kalphiteking) as a [Lair] for a party: the King
//! in his 2013 chamber (map square 7715, one copy a team) and the exiled marauders he calls. The King never fights through
//! the combat pulse: his lair's tick runs his stance's rotation (2013's, a step every 6 ticks melee or 5), a stance change
//! (1 in [SWITCH_ODDS]) or an aura (1 in [AURA_ODDS]) before a step, the marauder waves at 1,950 and 650, his hazards on
//! the floor and the world tasks his moves leave (bleeds, Combust's among them, the goo's setting, binds, the
//! incendiary's burst, the stun after Impact, the red aura's heal). Every hit of his is a manual hit (content.boss.BossHits.strike);
//! a protection prayer halves the rolled hits it meets, the marauders' alike. They are ordinary magic monsters capped at
//! [MARAUDER_MAX] (MarauderBehavior), each sent at a random player of the lair as it rises.
//!
//! Not tick for tick: the King's draws come from `r` in the engine's order as far as a party's play reaches it. His world
//! tasks run in the world's pulse list, before the agent's watch and the NPCs' ticks, as the engine's runWorldTask; one
//! at a player who left the lair since does nothing (a way back takes far longer than any task). Held to the engine in
//! distribution: rl/kernel/tests/team.rs against team_outcomes.txt.
//!
//! The ground is kk_data.txt's `chamber` lines, from the copy's south-west corner (the template's 1920, 2240).

use crate::data::data;
use crate::duel::{P_MAGIC, P_MELEE, P_MISSILES, P_PIETY};
use crate::formulas::chance;
use crate::path::{euclid, permitted, smart_sized, Ground};
use crate::pvm::{Fight, General, Hit, Kit, Lair, Mob, Swing, BGS, DEFENDER, PARTY, WHIP};

pub const MELEE: i32 = 8800;
pub const RANGED: i32 = 8801;
pub const MAGIC: i32 = 8802;
pub const STANCES: [i32; 3] = [MELEE, RANGED, MAGIC];
pub const MARAUDER: i32 = 8803;

pub const HITPOINTS: i32 = 2600;
const SWITCH_ODDS: i32 = 31;
const AURA_ODDS: i32 = 21;
const AURA_TICKS: i32 = 8;
const QUAKE_MAX: i32 = 31;
const QUAKE_REACH: i32 = 3;
const SHOVE_MAX: i32 = 12;
const BLEED_HITS: i32 = 5;
const DISMEMBER_MAX: i32 = 8;
const SLAUGHTER_MAX: i32 = 12;
const FRAG_MAX: i32 = 8;
const MOVING: i32 = 3;
const CHARGE_TILES: i32 = 9;
const CHARGE_WINDUP: i32 = 4;
const CHARGE_MIN: i32 = 22;
const CHARGE_MAX: i32 = 44;
const IMPALE_MAX: i32 = 63;
pub const GOO_TICKS: i32 = 12;
pub const GOO_SWINGS: i32 = 3;
pub const GOO_IMPALE: i32 = 292;
const BIND_TICKS: i32 = 12;
const BIND_PERCENT: i32 = 60;
const STUN_TICKS: i32 = 3;
const RANGED_MAX: i32 = 16;
const INCENDIARY_TICKS: i32 = 5;
const INCENDIARY_MIN: i32 = 12;
const INCENDIARY_MAX: i32 = 61;
const IMPACT_MAX: i32 = 49;
const ORB_TICKS: i32 = 7;
const ORB_MIN: i32 = 1;
const ORB_MAX: i32 = 49;
const WILD_MAX: i32 = 50;
const COMBUST_BURN: i32 = 8;
const DIG_TICKS: i32 = 5;
const DIG_DAMAGE: i32 = 61;
const UNDER_AFTER: i32 = 8;
const UNDER_MAX: i32 = 12;
const MARAUDER_AT: [i32; 2] = [1950, 650];
const MARAUDER_WAVES: [i32; 2] = [5, 10];
pub const MARAUDER_MAX: i32 = 8;
const SPAWN_MIN: i32 = 12;
const SPAWN_MAX: i32 = 27;
const REVIVE_BELOW: i32 = 300;
const REVIVE_TO: i32 = 350;

/// Places from the copy's corner (the template's less 1920, 2240): just inside the tunnel, the King's south-west tile,
/// the marauders' fallback along the west wall.
pub const ARRIVE: (i32, i32) = (30, 19);
pub const KING_SPAWN: (i32, i32) = (29, 30);
const MARAUDER_WEST: [(i32, i32); 4] = [(17, 30), (17, 26), (18, 34), (17, 22)];

pub static GENERAL: General = General { key: "kalphiteking", onehot: None, styles: [true, true, true], meleeable: true, hp: HITPOINTS, forms: 1, kings: 1,
    form_ids: [MELEE, 0], chamber: (63, 63), start: ARRIVE };

/// Team.KITS' bis: 99s, a whip and rune defender, Torva, a fire cape, fury, Barrows gloves, dragon boots, a berserker
/// ring; a Bandos godsword; one super attack, strength, defence and antipoison, five prayer potions, three brews, two
/// super restores, nine sharks, three karambwans.
pub static KIT: Kit = Kit { ranged: false, main: [WHIP, DEFENDER, 0], special: [BGS, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 1], foods: 9, combos: 3,
    worn: [WHIP, DEFENDER, 16006, 16007, 16008, 6570, 6585, 7462, 11732, 6737, 0, 0, 0, 0], ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

pub const SOURCES: [&str; 2] = ["kalphite_king", "exiled_kalphite_marauder"];

/// His moves (KalphiteKing.Move).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Move {
    Ranged,
    Dismember,
    Quake,
    Shove,
    Slaughter,
    Charge,
    Goo,
    Binding,
    Frag,
    Stun,
    Incendiary,
    Dig,
    Wrack,
    Impact,
    Combust,
    Wild,
    Green,
    Red,
    Switch,
    Marauders,
}

use Move::*;
const ROT_MELEE: [Move; 9] = [Dismember, Quake, Shove, Slaughter, Dismember, Charge, Quake, Slaughter, Goo];
const ROT_RANGED: [Move; 10] = [Binding, Frag, Stun, Ranged, Ranged, Goo, Incendiary, Binding, Frag, Dig];
const ROT_MAGIC: [Move; 9] = [Wrack, Impact, Stun, Impact, Combust, Dig, Wild, Wrack, Charge];

fn rotation(stance: i32) -> &'static [Move] {
    match stance {
        MELEE => &ROT_MELEE,
        RANGED => &ROT_RANGED,
        _ => &ROT_MAGIC,
    }
}
fn speed(stance: i32) -> i32 {
    if stance == MELEE { 6 } else { 5 }
}

pub const AURA_GREEN: u8 = 1;
pub const AURA_RED: u8 = 2;

/// What a hazard does as it lands.
#[derive(Clone, Copy, Debug)]
enum Land {
    /// the charge: the King to `to`, a hit on the lane, those under him shoved aside
    Charge { to: (i32, i32) },
    /// orbs of `pair` tiles each (Wild magic's 2)
    Orbs { max: i32, pair: usize, burn: bool },
    /// the dig: he comes up round `at`
    Dig { at: (i32, i32) },
}

/// A danger on the floor (KalphiteKing.Hazard): its tiles and the radius round each, landing at `lands` for up to `max`.
#[derive(Clone, Debug)]
pub struct Hazard {
    pub tiles: Vec<(i32, i32)>,
    pub radius: i32,
    pub lands: i32,
    pub max: i32,
    land: Land,
}

impl Hazard {
    pub fn covers(&self, l: (i32, i32)) -> bool {
        self.tiles.iter().any(|t| (t.0 - l.0).abs() <= self.radius && (t.1 - l.1).abs() <= self.radius)
    }
}

/// A world task his moves leave (runWorldTask).
#[derive(Clone, Copy, Debug)]
enum Task {
    /// a bleed's `left` hits more on player `p`, each of up to `max` (x `moving` on a hit after it moved from `last`)
    Bleed { p: usize, left: i32, max: i32, moving: i32, last: (i32, i32) },
    GooSet { p: usize },
    Bind { p: usize },
    Incendiary { p: usize },
    Stun { p: usize, ticks: i32 },
    Switch { to: i32 },
    Heal { amount: i32 },
}

impl Task {
    /// the player it is at
    fn player(&self) -> Option<usize> {
        match *self {
            Task::Bleed { p, .. } | Task::GooSet { p } | Task::Bind { p } | Task::Incendiary { p } | Task::Stun { p, .. } => Some(p),
            Task::Switch { .. } | Task::Heal { .. } => None,
        }
    }
}

use crate::stage::hitpoints;
pub use crate::stage::Mark;

/// One lair's state (KalphiteKing.Lair).
#[derive(Clone, Debug, Default)]
pub struct State {
    pub step: i32,
    wait: i32,
    pub burrowed: bool,
    pub goo: Option<usize>,
    pub goo_ends: i32,
    pub goo_swings: i32,
    pub aura: u8,
    pub aura_ends: i32,
    pub waves: i32,
    pub revived: bool,
    pub over: bool,
    pub hazards: Vec<Hazard>,
    under: [i32; PARTY],
    /// the world tasks on their way: due tick, pulse tag ([Lair::tagged]), task
    tasks: Vec<(i32, i32, Task)>,
    next_task: i32,
    /// R42's balance: the damage his hits did by kind, the moves made
    pub dealt: [i32; 4],
    /// the lair's players as they came in (Lair.players), and each one's stun clock (core.api.stun's Clocks.STUN)
    pub order: Vec<usize>,
    /// the seats that died in this instance (Team.Room.fallen)
    pub fallen: Vec<usize>,
    pub stun: [i32; PARTY],
    /// the instance (Team.Room): the tick it opened, the King risen in it (Lair.begin)
    pub started: i32,
    pub risen: bool,
}

pub struct Kk;
pub static LAIR: Kk = Kk;

pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/kk_data.txt"), "chamber", 0, 64, 0, 64);
        g.align = (0, 0);
        g
    })
}

/// The lair's state (taken out of the fight, put back by [put]).
fn take(f: &mut Fight) -> Box<dyn std::any::Any + Send + Sync> {
    f.ext.take().unwrap_or_else(|| Box::new(State { wait: 8, ..State::default() }))
}
fn put(f: &mut Fight, b: Box<dyn std::any::Any + Send + Sync>) {
    f.ext = Some(b);
}
pub fn state(f: &Fight) -> Option<&State> {
    f.ext.as_ref().and_then(|b| b.downcast_ref::<State>())
}

/// The King's place in `mobs`.
pub fn king(f: &Fight) -> usize {
    f.slots[0].expect("the King")
}

/// Tiles from his 5x5 (south-west at `sw`) to `l`: 0 under him, 1 beside him.
pub fn gap(sw: (i32, i32), l: (i32, i32)) -> i32 {
    let dx = if l.0 < sw.0 { sw.0 - l.0 } else if l.0 > sw.0 + 4 { l.0 - sw.0 - 4 } else { 0 };
    let dy = if l.1 < sw.1 { sw.1 - l.1 } else if l.1 > sw.1 + 4 { l.1 - sw.1 - 4 } else { 0 };
    dx.max(dy)
}

/// Whether party player `i` is in the lair (Lair.players: a fallen player stays in it until its team lets it go).
pub fn inside(f: &Fight, i: usize) -> bool {
    state(f).map_or(false, |s| s.order.contains(&i))
}

/// Every danger on the floor now (Lair.marks): the hazards' tiles, and his own 5x5 once someone stands under him.
pub fn marks(f: &Fight) -> Vec<Mark> {
    let Some(s) = state(f) else { return Vec::new() };
    let mut out: Vec<Mark> = s.hazards.iter().flat_map(|h| h.tiles.iter().map(move |&t| Mark { tile: t, radius: h.radius, lands: h.lands, max: h.max })).collect();
    // a lair opened and not yet risen (its seats on their way in) has no King under whom to stand
    let Some(k) = f.slots[0].map(|k| f.mobs[k]) else { return out };
    if !s.burrowed && s.under.iter().any(|&u| u > 0) {
        out.push(Mark { tile: (k.w.at().0 + 2, k.w.at().1 + 2), radius: 2, lands: f.tick + 1, max: UNDER_MAX });
    }
    out
}

/// Whether hitting the King now does nothing or helps him.
pub fn shielded(f: &Fight) -> bool {
    state(f).map_or(false, |s| s.burrowed || s.aura == AURA_GREEN)
}

/// Party player `i` held in place: the goo, a bind or a stun.
pub fn held(f: &Fight, i: usize) -> bool {
    state(f).map_or(false, |s| s.goo == Some(i)) || f.player(i).move_lock > f.tick
}

impl Kk {
    /// Lair.players, as they came in (the lair's state is out of the fight while it ticks).
    fn alive_players(s: &State) -> Vec<usize> {
        s.order.clone()
    }

    /// The player he goes for: the nearest to his middle.
    fn target(f: &Fight, s: &State) -> Option<usize> {
        let k = f.mobs[king(f)];
        let c = (k.w.at().0 + 2, k.w.at().1 + 2);
        let mut best: Option<(usize, f64)> = None;
        for i in Self::alive_players(s) {
            let d = euclid(c, f.player(i).w.at());
            if best.map_or(true, |b| d < b.1) {
                best = Some((i, d));
            }
        }
        best.map(|b| b.0)
    }

    fn random_players(f: &mut Fight, s: &State, n: usize) -> Vec<usize> {
        let mut left = Self::alive_players(s);
        let mut out = Vec::new();
        for _ in 0..n.min(left.len()) {
            let j = f.r.random(left.len() as i32) as usize;
            out.push(left.remove(j));
        }
        out
    }

    /// Every hit he rolls outside the combat pulse (BossHits.strike), healing him in his red aura what it was before prayer.
    /// `style` the engine's CombatStyle (none for a hit of no style), `max` the hit's most, as BossHits.strike tells them.
    #[allow(clippy::too_many_arguments)]
    fn strike(f: &mut Fight, s: &mut State, i: usize, style: Option<i32>, dmg: i32, delay: i32, max: i32, rolled: i32) {
        f.focus(i);
        let k = king(f);
        f.struck(k, style, dmg, delay, max, 0);
        f.hurt(1, dmg, delay, 0);
        s.dealt[0] += dmg;
        if s.aura == AURA_RED && rolled > 0 {
            Self::later(f, s, f.tick + delay.max(1), Task::Heal { amount: hitpoints(f, rolled) });
        }
    }

    /// A hit of up to `max` by `style` (0 melee, 1 ranged, 2 magic), half through its protection prayer: what landed.
    fn hit(f: &mut Fight, s: &mut State, i: usize, style: i32, max: i32, delay: i32) -> i32 {
        f.focus(i);
        let k = king(f);
        let acc = f.mobs[k].accuracy(style);
        let def = f.player_defence(k, style);
        let rolled = if f.m.next_double() < chance(acc, def, 1.0) { f.r.random(max + 1) } else { 0 };
        let pr = [P_MELEE, P_MISSILES, P_MAGIC][style as usize];
        let dmg = if f.p.praying(pr) { rolled / 2 } else { rolled };
        Self::strike(f, s, i, Some(style), dmg, delay, max, rolled);
        dmg
    }

    /// The engine's stun (core.api.stun): the walk and every pulse stopped, movement locked.
    fn stun(f: &mut Fight, s: &mut State, i: usize, ticks: i32) {
        s.stun[i] = f.tick + ticks;
        f.focus(i);
        f.p.w.reset();
        f.p.clear_pulse();
        f.p.stop_combat();
        f.p.move_lock = f.p.move_lock.max(f.tick + ticks);
    }

    /// runWorldTask: `t` into the world's pulse list, run by [Lair::tagged] once `due`.
    fn later(f: &mut Fight, s: &mut State, due: i32, t: Task) {
        s.next_task += 1;
        s.tasks.push((due, s.next_task, t));
        let k = king(f);
        f.submit_tagged(k, s.next_task);
    }

    fn bleed(f: &mut Fight, s: &mut State, i: usize, max: i32, moving: i32) {
        let last = f.player(i).w.at();
        Self::later(f, s, f.tick + 2, Task::Bleed { p: i, left: BLEED_HITS, max, moving, last });
    }

    fn quake(f: &mut Fight, s: &mut State) {
        let sw = f.mobs[king(f)].w.at();
        for i in Self::alive_players(s) {
            if gap(sw, f.player(i).w.at()) <= QUAKE_REACH {
                Self::hit(f, s, i, 0, QUAKE_MAX, 1);
            }
        }
    }

    /// His target if beside him; else a step toward them, the rotation's step put back.
    fn reached(f: &mut Fight, s: &mut State) -> Option<usize> {
        let k = king(f);
        let t = Self::target(f, s)?;
        let sw = f.mobs[k].w.at();
        let at = f.player(t).w.at();
        if gap(sw, at) <= 1 {
            return Some(t);
        }
        let (points, _, _) = smart_sized(ground(), sw, (at.0 - 2, at.1 - 2), 0, 5);
        let w = &mut f.mobs[k].w;
        w.reset();
        for &(x, y) in &points {
            w.add_path(x, y);
        }
        s.step -= 1;
        None
    }

    fn shove(f: &mut Fight, s: &mut State, t: usize) {
        let k = f.mobs[king(f)];
        let sw = k.w.at();
        let c = (sw.0 + 2, sw.1 + 2);
        let tl = f.player(t).w.at();
        for i in Self::alive_players(s) {
            let at = f.player(i).w.at();
            if gap(sw, at) <= 1 && (at.0 - tl.0).abs().max((at.1 - tl.1).abs()) <= 1 {
                Self::hit(f, s, i, 0, SHOVE_MAX, 1);
                let back = (at.0 + (at.0 - c.0).signum(), at.1 + (at.1 - c.1).signum());
                f.focus(i);
                if permitted(ground(), back) {
                    f.p.teleport = Some(back);
                }
                f.p.c.next_attack += 2;
            }
        }
    }

    /// Charge: along one axis toward his target, up to [CHARGE_TILES]; with room for two or fewer, the wall impale.
    fn charge(f: &mut Fight, s: &mut State) -> i32 {
        let k = king(f);
        let Some(t) = Self::target(f, s) else { return 1 };
        let sw = f.mobs[k].w.at();
        let at = f.player(t).w.at();
        let (dx, dy) = (at.0 - (sw.0 + 2), at.1 - (sw.1 + 2));
        let (sx, sy) = if dx.abs() >= dy.abs() && dx != 0 { (dx.signum(), 0) } else if dy != 0 { (0, dy.signum()) } else { (1, 0) };
        let edge = |d: i32, i: i32| if sx != 0 { (sw.0 + if sx > 0 { 4 + d } else { -d }, sw.1 + i) } else { (sw.0 + i, sw.1 + if sy > 0 { 4 + d } else { -d }) };
        let mut room = 0;
        while room < CHARGE_TILES && (0..5).all(|i| permitted(ground(), edge(room + 1, i))) {
            room += 1;
        }
        let stance = f.mobs[k].id;
        if room <= 2 {
            let d = f.r.random2(IMPALE_MAX / 2, IMPALE_MAX + 1);
            Self::strike(f, s, t, None, d, 1, IMPALE_MAX, d);
            return speed(stance);
        }
        let lane: Vec<(i32, i32)> = (1..=room).flat_map(|d| (0..5).map(move |i| (d, i))).map(|(d, i)| edge(d, i)).collect();
        s.hazards.push(Hazard { tiles: lane, radius: 0, lands: f.tick + CHARGE_WINDUP, max: CHARGE_MAX, land: Land::Charge { to: (sw.0 + sx * room, sw.1 + sy * room) } });
        CHARGE_WINDUP + 2
    }

    fn goo(f: &mut Fight, s: &mut State) -> i32 {
        let Some(t) = Self::target(f, s) else { return 1 };
        Self::later(f, s, f.tick + 2, Task::GooSet { p: t });
        5
    }

    fn impale(f: &mut Fight, s: &mut State, i: usize) {
        s.goo = None;
        if !s.order.contains(&i) {
            return;
        }
        // alone in the lair, nobody can draw him off: the player's own Protect from Melee turns it, as it does for one who drew him
        let alone = s.order.len() == 1;
        let turned = alone && f.player(i).praying(P_MELEE);
        Self::strike(f, s, i, alone.then_some(0), if turned { 0 } else { GOO_IMPALE }, 0, GOO_IMPALE, GOO_IMPALE);
    }

    fn ranged(f: &mut Fight, s: &mut State) {
        let sw = f.mobs[king(f)].w.at();
        for i in Self::alive_players(s) {
            let d = euclid(sw, f.player(i).w.at());
            Self::hit(f, s, i, 1, RANGED_MAX, 2 + (d / 6.0) as i32);
        }
    }

    fn binding(f: &mut Fight, s: &mut State) {
        for i in Self::alive_players(s) {
            if f.r.random(100) < BIND_PERCENT {
                Self::later(f, s, f.tick + 2, Task::Bind { p: i });
            }
        }
    }

    fn frag(f: &mut Fight, s: &mut State) {
        for i in Self::random_players(f, s, 3) {
            Self::bleed(f, s, i, FRAG_MAX, MOVING);
        }
    }

    fn stun_aura(f: &mut Fight, s: &mut State, ticks: i32) {
        let sw = f.mobs[king(f)].w.at();
        for i in Self::alive_players(s) {
            if gap(sw, f.player(i).w.at()) <= QUAKE_REACH {
                Self::stun(f, s, i, ticks);
            }
        }
    }

    fn incendiary(f: &mut Fight, s: &mut State) {
        for i in Self::random_players(f, s, 3) {
            Self::later(f, s, f.tick + INCENDIARY_TICKS, Task::Incendiary { p: i });
        }
    }

    fn orbs(f: &mut Fight, s: &mut State, tiles: Vec<(i32, i32)>, max: i32, pair: usize, burn: bool) {
        s.hazards.push(Hazard { tiles, radius: 2, lands: f.tick + ORB_TICKS, max, land: Land::Orbs { max, pair, burn } });
    }

    fn impact(f: &mut Fight, s: &mut State) {
        let sw = f.mobs[king(f)].w.at();
        for i in Self::alive_players(s) {
            let delay = 2 + (euclid(sw, f.player(i).w.at()) / 5.0) as i32;
            if Self::hit(f, s, i, 2, IMPACT_MAX, delay) > 0 {
                Self::later(f, s, f.tick + delay, Task::Stun { p: i, ticks: STUN_TICKS });
            }
        }
    }

    fn dig(f: &mut Fight, s: &mut State) -> i32 {
        let Some(t) = Self::target(f, s) else { return 1 };
        s.burrowed = true;
        let at = f.player(t).w.at();
        s.hazards.push(Hazard { tiles: vec![at], radius: 2, lands: f.tick + 2 + DIG_TICKS, max: DIG_DAMAGE, land: Land::Dig { at } });
        2 + DIG_TICKS + 3
    }

    /// Whoever is under his 5x5 at `sw`, shoved aside to the nearest tile clear of it.
    fn shove_aside(f: &mut Fight, s: &State, sw: (i32, i32)) {
        let under = |l: (i32, i32)| l.0 >= sw.0 && l.0 <= sw.0 + 4 && l.1 >= sw.1 && l.1 <= sw.1 + 4;
        for i in 0..f.np {
            if !s.order.contains(&i) {
                continue;
            }
            let at = f.player(i).w.at();
            if !under(at) {
                continue;
            }
            let out = (1..=4).flat_map(|r| (-r..=r).flat_map(move |dx| (-r..=r).map(move |dy| (at.0 + dx, at.1 + dy)))).find(|&t| !under(t) && permitted(ground(), t));
            if let Some(t) = out {
                f.focus(i);
                f.p.teleport = Some(t);
            }
        }
    }

    fn emerge_at(f: &Fight, at: (i32, i32)) -> (i32, i32) {
        let sw = (at.0 - 2, at.1 - 2);
        if (0..5).all(|dx| (0..5).all(|dy| permitted(ground(), (sw.0 + dx, sw.1 + dy)))) { sw } else { f.mobs[king(f)].w.at() }
    }

    fn switch(f: &mut Fight, s: &mut State) -> i32 {
        let stance = f.mobs[king(f)].id;
        let others: Vec<i32> = STANCES.iter().copied().filter(|&x| x != stance).collect();
        let to = others[f.r.random(others.len() as i32) as usize];
        s.step = 0;
        Self::later(f, s, f.tick + 2, Task::Switch { to });
        6
    }

    fn marauders(f: &mut Fight, s: &mut State) -> i32 {
        let k = king(f);
        let count = MARAUDER_WAVES[(s.waves as usize).min(MARAUDER_WAVES.len() - 1)];
        s.waves += 1;
        Self::stun_aura(f, s, 1);
        let middle = (KING_SPAWN.0 + 2, KING_SPAWN.1 + 2);
        let sw = f.mobs[k].w.at();
        for i in 0..count {
            let mut at = None;
            for _ in 0..10 {
                let t = (middle.0 + f.r.random2(-10, 10), middle.1 + f.r.random2(-10, 10));
                if permitted(ground(), t) && gap(sw, t) > 0 {
                    at = Some(t);
                    break;
                }
            }
            let at = at.unwrap_or_else(|| Self::free(MARAUDER_WEST[i as usize % 4], i / 4));
            if f.n >= crate::pvm::MOBS {
                break;
            }
            let mut m = Mob::new(MARAUDER, at, None);
            (m.aggressive, m.agg_radius, m.level, m.walks, m.walk_radius, m.death) = (true, 8, 96, true, 0, 3);
            m.max = hitpoints(f, m.max);
            m.hp = m.max;
            let slot = (1..crate::pvm::TEAM_SLOTS).find(|&sl| f.slots[sl].map_or(true, |j| !f.mobs[j].up(f.tick)));
            m.slot = slot;
            let j = f.n;
            f.add(m);
            let near = Self::alive_players(s);
            for &p in &near {
                if f.player(p).w.at() == at {
                    let d = f.r.random2(SPAWN_MIN, SPAWN_MAX + 1);
                    Self::strike(f, s, p, None, d, 1, SPAWN_MAX, d);
                }
            }
            if !near.is_empty() {
                let p = near[f.r.random(near.len() as i32) as usize];
                f.focus(p);
                f.mob_attack(j);
            }
        }
        4
    }

    /// A walkable tile `ring` out from `at` (or `at`).
    fn free(at: (i32, i32), ring: i32) -> (i32, i32) {
        if ring == 0 {
            return at;
        }
        for dx in -ring..=ring {
            for dy in -ring..=ring {
                let t = (at.0 + dx, at.1 + dy);
                if dx.abs().max(dy.abs()) == ring && permitted(ground(), t) {
                    return t;
                }
            }
        }
        at
    }

    /// What he does next: a marauder call due, a stance change or aura, or his rotation's next step.
    fn next(f: &mut Fight, s: &mut State) -> Move {
        let k = king(f);
        let hp = f.mobs[k].hp;
        if (s.waves as usize) < MARAUDER_AT.len() && hp <= hitpoints(f, MARAUDER_AT[s.waves as usize]) {
            s.step += 1;
            return Marauders;
        }
        let rot = rotation(f.mobs[k].id);
        let mv = rot[s.step.rem_euclid(rot.len() as i32) as usize];
        if mv != Goo && f.r.random(SWITCH_ODDS) == 0 {
            return Switch;
        }
        if s.aura == 0 && f.r.random(AURA_ODDS) == 0 {
            return if f.r.random(2) == 0 { Green } else { Red };
        }
        s.step += 1;
        mv
    }

    fn act(f: &mut Fight, s: &mut State, mv: Move) -> i32 {
        let sp = speed(f.mobs[king(f)].id);
        match mv {
            Ranged => { Self::ranged(f, s); sp }
            Dismember => match Self::reached(f, s) { Some(t) => { Self::bleed(f, s, t, DISMEMBER_MAX, 1); sp } None => 1 },
            Quake => { Self::quake(f, s); sp }
            Shove => match Self::reached(f, s) { Some(t) => { Self::shove(f, s, t); sp } None => 1 },
            Slaughter => match Self::reached(f, s) { Some(t) => { Self::bleed(f, s, t, SLAUGHTER_MAX, MOVING); sp } None => 1 },
            Charge => Self::charge(f, s),
            Goo => Self::goo(f, s),
            Binding => { Self::binding(f, s); sp }
            Frag => { Self::frag(f, s); sp }
            Stun => { Self::stun_aura(f, s, STUN_TICKS); sp }
            Incendiary => { Self::incendiary(f, s); sp }
            Dig => Self::dig(f, s),
            Wrack => {
                let tiles = Self::alive_players(s).iter().map(|&i| f.player(i).w.at()).collect();
                Self::orbs(f, s, tiles, ORB_MAX, 1, false);
                sp
            }
            Impact => { Self::impact(f, s); sp }
            Combust => {
                let tiles = Self::random_players(f, s, 1).iter().map(|&i| f.player(i).w.at()).collect();
                Self::orbs(f, s, tiles, ORB_MAX, 1, true);
                sp
            }
            Wild => {
                let tiles = Self::alive_players(s).iter().flat_map(|&i| { let a = f.player(i).w.at(); [(a.0 - 1, a.1), (a.0 + 1, a.1)] }).collect();
                Self::orbs(f, s, tiles, WILD_MAX, 2, false);
                sp
            }
            Green | Red => {
                s.aura = if mv == Green { AURA_GREEN } else { AURA_RED };
                s.aura_ends = f.tick + AURA_TICKS;
                2
            }
            Switch => Self::switch(f, s),
            Marauders => Self::marauders(f, s),
        }
    }

    /// A hazard's landing on whoever is on it.
    fn land(f: &mut Fight, s: &mut State, h: &Hazard) {
        let on: Vec<usize> = Self::alive_players(s).into_iter().filter(|&i| h.covers(f.player(i).w.at())).collect();
        let k = king(f);
        match h.land {
            Land::Charge { to } => {
                f.mobs[k].w.teleport(to);
                for i in on {
                    let d = f.r.random2(CHARGE_MIN, CHARGE_MAX + 1);
                    Self::strike(f, s, i, None, d, 0, CHARGE_MAX, d);
                }
                Self::shove_aside(f, s, to);
            }
            Land::Orbs { max, pair, burn } => {
                for i in on {
                    let at = f.player(i).w.at();
                    for orb in h.tiles.chunks(pair) {
                        if orb.iter().any(|t| (t.0 - at.0).abs() <= h.radius && (t.1 - at.1).abs() <= h.radius) {
                            let d = f.r.random2(ORB_MIN, max + 1);
                            Self::strike(f, s, i, None, d, 0, max, d);
                        }
                    }
                    if burn {
                        Self::bleed(f, s, i, COMBUST_BURN, 1);
                    }
                }
            }
            Land::Dig { at } => {
                let up = Self::emerge_at(f, at);
                f.mobs[k].w.teleport(up);
                for i in on {
                    let d = f.r.random2(DIG_DAMAGE / 2, DIG_DAMAGE + 1);
                    Self::strike(f, s, i, None, d, 0, DIG_DAMAGE, d);
                }
                Self::shove_aside(f, s, up);
                s.burrowed = false;
            }
        }
    }

    fn run_task(f: &mut Fight, s: &mut State, t: Task) {
        let k = king(f);
        match t {
            Task::Bleed { p, left, max, moving, last } => {
                if !s.order.contains(&p) {
                    return;
                }
                let at = f.player(p).w.at();
                let m = if at != last { max * moving } else { max };
                let d = f.r.random(m + 1);
                Self::strike(f, s, p, None, d, 0, m, d);
                if left > 1 {
                    Self::later(f, s, f.tick + 2, Task::Bleed { p, left: left - 1, max, moving, last: at });
                }
            }
            Task::GooSet { p } => {
                if !s.order.contains(&p) {
                    return;
                }
                Self::stun(f, s, p, GOO_TICKS);
                s.goo = Some(p);
                s.goo_ends = f.tick + GOO_TICKS;
                s.goo_swings = 0;
            }
            Task::Bind { p } => {
                if !s.order.contains(&p) {
                    return;
                }
                f.focus(p);
                f.p.w.reset();
                f.p.move_lock = f.p.move_lock.max(f.tick + BIND_TICKS);
            }
            Task::Incendiary { p } => {
                if !s.order.contains(&p) {
                    return;
                }
                let rolled = f.r.random2(INCENDIARY_MIN, INCENDIARY_MAX + 1);
                let d = if f.player(p).praying(P_MISSILES) { rolled * 2 / 5 } else { rolled };
                Self::strike(f, s, p, Some(1), d, 0, INCENDIARY_MAX, rolled);
            }
            Task::Stun { p, ticks } => {
                if s.order.contains(&p) {
                    Self::stun(f, s, p, ticks);
                }
            }
            Task::Switch { to } => {
                if f.mobs[k].hp > 0 {
                    // NPC.transformWithHpCarryover: initConfig sets every level to the new stance's own (a drain is gone),
                    // his hitpoints carried over
                    let lv = data().npc(to).levels;
                    let m = &mut f.mobs[k];
                    (m.id, m.lv, m.fixed) = (to, lv, lv);
                }
            }
            Task::Heal { amount } => {
                if !s.over {
                    let m = &mut f.mobs[k];
                    m.hp = (m.hp + amount).min(m.max);
                }
            }
        }
    }

    /// KalphiteKing.Lair.tick, with the world tasks due.
    fn lair_tick(f: &mut Fight, s: &mut State) {
        if s.over {
            return;
        }
        let k = king(f);
        let now = f.tick;
        if Self::alive_players(s).is_empty() {
            Self::end(f, s);
            return;
        }
        if f.mobs[k].hp <= 0 || f.mobs[k].died >= 0 {
            return;
        }
        let mut hz = std::mem::take(&mut s.hazards);
        hz.retain(|h| {
            if now < h.lands {
                true
            } else {
                Self::land(f, s, h);
                false
            }
        });
        hz.append(&mut s.hazards);
        s.hazards = hz;
        if let Some(p) = s.goo {
            if now >= s.goo_ends {
                Self::impale(f, s, p);
            }
        }
        if s.aura != 0 && now >= s.aura_ends {
            s.aura = 0;
        }
        if s.burrowed {
            return;
        }
        // under him too long: rapid small hits
        let sw = f.mobs[k].w.at();
        for i in 0..f.np {
            if s.order.contains(&i) && gap(sw, f.player(i).w.at()) == 0 { s.under[i] += 1 } else { s.under[i] = 0 }
        }
        for i in 0..f.np {
            if s.under[i] >= UNDER_AFTER {
                let d = f.r.random2(1, UNDER_MAX + 1);
                Self::strike(f, s, i, None, d, 0, UNDER_MAX, d);
            }
        }
        if s.wait > 0 {
            s.wait -= 1;
            return;
        }
        let mv = Self::next(f, s);
        s.wait = Self::act(f, s, mv);
        if f.tape.is_some() {
            let actor = 2 * f.np.max(1) + king(f);
            let action = match mv {
                Dismember | Shove | Slaughter if s.wait == 1 => return, // still closing
                Quake => "quake",
                Goo => "goo",
                Stun => "stun",
                Dig => "burrow",
                Switch => "transform",
                Green | Red | Marauders => return,
                _ => "attack",
            };
            if let Some(tape) = &mut f.tape {
                tape.king_move(actor, action);
            }
        }
    }
}

/// Lair.begin: the King in a random stance on his spawn.
pub fn begin(f: &mut Fight) {
    let stance = STANCES[f.r.random(3) as usize];
    let mut m = Mob::new(stance, KING_SPAWN, Some(0));
    (m.walks, m.aggressive, m.walk_radius, m.level, m.death) = (false, false, 0, 2500, 5);
    m.max = hitpoints(f, HITPOINTS);
    m.hp = m.max;
    f.add(m);
    if let Some(s) = f.ext.as_mut().and_then(|b| b.downcast_mut::<State>()) {
        s.risen = true;
    }
}

/// Lair.join: party player `i` into the lair at the tunnel's mouth (the teleport lands at once: Team.enter).
pub fn join(f: &mut Fight, i: usize) {
    if let Some(s) = f.ext.as_mut().and_then(|b| b.downcast_mut::<State>()) {
        if !s.order.contains(&i) {
            s.order.push(i);
        }
    }
    f.focus(i);
    f.p.w = crate::path::Walker::new(ARRIVE.0, ARRIVE.1);
    f.p.teleport = None;
}

/// Lair.leave: party player `i` out of the lair, which ends once nobody is in it.
pub fn leave(f: &mut Fight, i: usize) {
    let mut b = take(f);
    let s = b.downcast_mut::<State>().unwrap();
    s.order.retain(|&j| j != i);
    s.tasks.retain(|t| t.2.player() != Some(i));
    s.under[i] = 0;
    if s.goo == Some(i) {
        s.goo = None;
    }
    if s.order.is_empty() {
        Kk::end(f, s);
    }
    put(f, b);
}

impl Kk {
    /// Lair.killed and end's clearUp: over, his marauders gone, the floor clear, the goo let go.
    fn end(f: &mut Fight, s: &mut State) {
        s.over = true;
        for j in 0..f.n {
            if f.mobs[j].id == MARAUDER {
                f.mobs[j].gone = true;
            }
        }
        s.hazards.clear();
        s.under = [0; PARTY];
        if let Some(g) = s.goo.take() {
            let me = f.me;
            f.focus(g);
            f.p.move_lock = 0;
            f.focus(me);
        }
    }
}

impl Lair for Kk {
    fn general(&self) -> &'static General {
        &GENERAL
    }
    fn kit(&self) -> &'static Kit {
        &KIT
    }
    fn ground(&self) -> &'static Ground {
        ground()
    }
    fn sources(&self) -> &'static [&'static str] {
        &SOURCES
    }

    /// KalphiteKing.open: a lair of its own, nobody in it and no King until [begin].
    fn spawn(&self, f: &mut Fight) {
        f.ext = Some(Box::new(State { wait: 8, started: f.tick, ..State::default() }));
    }

    fn slots(&self) -> usize {
        crate::pvm::TEAM_SLOTS
    }
    fn stage(&self) -> Option<&'static dyn crate::stage::Stage> {
        Some(&LAIR)
    }

    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        // MagicSwingHandler's 10 tiles (its definition sets no combat distance)
        if f.mobs[k].id == MARAUDER { f.far_can_swing(k, 10) } else { 0 }
    }

    /// The King never swings through the combat pulse; a marauder's magic, half through Protect from Magic (KalphiteKing.Exile), is
    /// capped at [MARAUDER_MAX] and poisons 1 in 4.
    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        if f.mobs[k].id != MARAUDER {
            f.mobs[k].c.running = false;
            return false;
        }
        let m = f.mobs[k];
        let max = m.max_hit(2);
        let tick = f.tick;
        let delay = 2 + (euclid(m.w.at(), f.p.w.at()) * 0.5).ceil() as i32;
        let mut hit = if f.m.next_double() < chance(m.accuracy(2), f.player_defence(k, 2), 1.0) { f.r.random(max) } else { -1 };
        let prayed = f.p.praying(P_MAGIC);
        if hit > 0 {
            if prayed {
                hit /= 2;
            }
            hit = crate::formulas::elysian(&mut f.r, f.p.worn()[5], hit);
            if max > MARAUDER_MAX {
                hit = hit * MARAUDER_MAX / max;
            }
            hit = hit.min(f.p.hp);
        }
        if hit > 0 && f.r.random(4) == 0 {
            f.poison_player(20);
        }
        f.swung(k, Swing { tick, style: 2, lands: tick + delay, damage: hit.max(0), special: false, area: false, through: false, max: MARAUDER_MAX }, Some(prayed), Some(1));
        f.send(k as u8 + 1, 0, delay, hit, 2, MARAUDER_MAX, 0);
        true
    }

    fn attackable(&self, f: &Fight, k: usize) -> bool {
        f.mobs[k].id == MARAUDER || !state(f).map_or(false, |s| s.burrowed)
    }

    fn holds(&self, f: &Fight, i: usize) -> bool {
        inside(f, i)
    }

    /// Lair.cheatsDeath: a killing blow below [REVIVE_BELOW] fails one time in five, once, as he revives to [REVIVE_TO].
    fn on_swing_at(&self, f: &mut Fight, k: usize, h: &mut Hit) {
        if f.mobs[k].id == MARAUDER {
            return;
        }
        let mut b = take(f);
        let s = b.downcast_mut::<State>().unwrap();
        let hp = f.mobs[k].hp;
        let total = h.est.max(0) + h.second.max(0);
        if !s.revived && hp <= hitpoints(f, REVIVE_BELOW) && total >= hp && f.r.random(5) == 0 {
            s.revived = true;
            f.mobs[k].hp = hitpoints(f, REVIVE_TO);
            h.est = 0;
            h.second = -1;
        }
        // DualWield's two hitsplats: Lair.damaged reads the battle state's total (the goo's one swing, the aura's heal)
        if h.style == 0 && h.second >= 0 {
            h.est = h.est.max(0) + h.second;
            h.second = -1;
        }
        put(f, b);
    }

    /// A hit landing on the King (no retaliation: he fights by his rotation): Lair.damaged's goo count and green aura.
    fn on_npc(&self, f: &mut Fight, k: usize, h: &Hit) {
        if f.mobs[k].id == MARAUDER {
            f.land_npc(k, h);
            return;
        }
        let me = f.me;
        if !f.damage_npc(k, h.est) {
            return;
        }
        let mut b = take(f);
        let s = b.downcast_mut::<State>().unwrap();
        if let Some(g) = s.goo {
            if g != me {
                s.goo_swings += 1;
                if s.goo_swings >= GOO_SWINGS {
                    s.goo = None;
                    f.focus(g);
                    f.p.move_lock = 0;
                    f.focus(me);
                    let turned = f.p.praying(P_MELEE);
                    Self::strike(f, s, me, Some(0), if turned { 0 } else { GOO_IMPALE }, 1, GOO_IMPALE, GOO_IMPALE);
                }
            }
        }
        if s.aura == AURA_GREEN && h.est > 0 && f.mobs[k].hp > 0 {
            f.mobs[k].hp = (f.mobs[k].hp + h.est * 3 / 4).min(f.mobs[k].max);
        }
        f.focus(me);
        put(f, b);
    }

    /// KalphiteKing.onDeathStarted: Lair.killed, whatever hit felled him.
    fn fell(&self, f: &mut Fight, k: usize) {
        if f.mobs[k].id == MARAUDER {
            return;
        }
        let mut b = take(f);
        Self::end(f, b.downcast_mut::<State>().unwrap());
        put(f, b);
    }

    fn tick(&self, f: &mut Fight, k: usize) {
        if f.mobs[k].id == MARAUDER {
            if state(f).map_or(false, |s| s.over) {
                f.mobs[k].gone = true;
                return;
            }
            f.mob_tick(k);
            return;
        }
        let mut b = take(f);
        let s = b.downcast_mut::<State>().unwrap();
        Self::lair_tick(f, s);
        if s.over || f.mobs[k].died >= 0 {
            // KalphiteKing.killed / end: his marauders gone with him
            for j in 0..f.n {
                if f.mobs[j].id == MARAUDER {
                    f.mobs[j].gone = true;
                }
            }
        }
        put(f, b);
        f.mob_step(k);
    }

    /// A world task's pulse: run once due, none once the lair is over or the task is gone with its player.
    fn tagged(&self, f: &mut Fight, _k: usize, _count: i32, tag: i32) -> bool {
        let Some(mut b) = f.ext.take() else { return false };
        let s = b.downcast_mut::<State>().unwrap();
        let me = f.me;
        let again = match s.tasks.iter().position(|t| t.1 == tag) {
            None => false,
            Some(j) if s.over => {
                s.tasks.remove(j);
                false
            }
            Some(j) if s.tasks[j].0 <= f.tick => {
                let (_, _, t) = s.tasks.remove(j);
                Self::run_task(f, s, t);
                false
            }
            Some(_) => true,
        };
        f.focus(me);
        put(f, b);
        again
    }

    fn died(&self, f: &mut Fight, k: usize) {
        if f.mobs[k].id == MARAUDER {
            f.mobs[k].gone = true;
            for s in 1..crate::pvm::SLOTS {
                if f.slots[s] == Some(k) {
                    f.slots[s] = None;
                }
            }
        } else if let Some(s) = f.ext.as_mut().and_then(|b| b.downcast_mut::<State>()) {
            s.over = true;
        }
    }
}

/// Team.King: the lair as the seat reads it.
impl crate::stage::Stage for Kk {
    fn players(&self, f: &Fight) -> Vec<usize> {
        state(f).map_or(Vec::new(), |s| s.order.clone())
    }
    fn joined(&self, f: &mut Fight, i: usize) {
        join(f, i);
    }
    fn left_fight(&self, f: &mut Fight, i: usize) {
        leave(f, i);
    }
    fn open(&self, f: &mut Fight) {
        f.reopen();
        self.spawn(f);
    }
    fn begin(&self, f: &mut Fight) {
        begin(f);
    }
    fn begun(&self, f: &Fight) -> bool {
        state(f).is_some_and(|s| s.risen)
    }
    fn started(&self, f: &Fight) -> i32 {
        state(f).map_or(f.tick, |s| s.started)
    }
    fn marks(&self, f: &Fight) -> Vec<Mark> {
        if f.slots[0].is_none() { Vec::new() } else { marks(f) }
    }
    fn held_ticks(&self, f: &Fight, i: usize) -> i32 {
        let Some(s) = state(f) else { return 0 };
        if s.goo == Some(i) {
            (s.goo_ends - f.tick).max(1)
        } else if f.player(i).move_lock > f.tick {
            (s.stun[i] - f.tick).max(1)
        } else {
            0
        }
    }
    fn freed(&self, f: &Fight) -> Option<usize> {
        state(f).and_then(|s| s.goo)
    }
    fn state(&self, f: &Fight, _i: usize) -> [f64; 13] {
        let Some(s) = state(f) else { return [0.0; 13] };
        let stance = f.slots[0].map_or(MELEE, |k| f.mobs[k].id);
        let turn = rotation(stance).len() as i32;
        let b = |v: bool| if v { 1.0 } else { 0.0 };
        [b(s.aura == AURA_GREEN), b(s.aura == AURA_RED), b(s.burrowed), 0.0, 0.0, 0.0, 0.0, s.step.rem_euclid(turn) as f64 / turn as f64, 0.0, 0.0, 0.0, 0.0,
            if s.goo.is_some() { (s.goo_swings as f64 / GOO_SWINGS as f64).min(1.0) } else { 0.0 }]
    }
    fn shielded(&self, f: &Fight, slot: usize) -> bool {
        slot == 0 && f.slots[0].is_some() && shielded(f)
    }
    fn styles(&self, f: &Fight) -> [bool; 3] {
        let stance = f.slots[0].map_or(MELEE, |k| f.mobs[k].id);
        [stance == MELEE, stance == RANGED, stance == MAGIC]
    }
    fn won(&self, f: &Fight) -> bool {
        f.slots[0].is_some_and(|k| f.mobs[k].hp <= 0 || f.mobs[k].died >= 0)
    }
    fn left(&self, f: &Fight, _slot: usize) -> i32 {
        match f.slots[0] {
            Some(k) if f.mobs[k].hp <= 0 || f.mobs[k].died >= 0 => 0,
            Some(k) => f.mobs[k].hp.max(0),
            None => if state(f).is_some_and(|s| s.over) { 0 } else { hitpoints(f, HITPOINTS) },
        }
    }
    fn whole(&self, f: &Fight) -> i32 {
        hitpoints(f, HITPOINTS)
    }
    fn over(&self, f: &Fight) -> bool {
        state(f).map_or(true, |s| s.over)
    }
    fn fallen(&self, f: &Fight, i: usize) -> bool {
        state(f).is_some_and(|s| s.fallen.contains(&i))
    }
    fn fall(&self, f: &mut Fight, i: usize) {
        if let Some(s) = f.ext.as_mut().and_then(|b| b.downcast_mut::<State>()) {
            s.fallen.push(i);
        }
    }
    fn destination(&self, f: &Fight, m: i32) -> Option<(i32, i32)> {
        let k = f.slots[0].filter(|_| f.alive(0));
        match m {
            1 => f.clear_of(ground(), &marks(f)),
            2 => k.and_then(|k| f.away_from(ground(), k, 5)),
            3 => k.and_then(|k| f.beside(ground(), k)),
            4 => Some(ARRIVE),
            _ => None,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::data::DEF;
    use crate::pvm::Cfg;

    /// KalphiteKing.switch: his stance change is NPC.transformWithHpCarryover, whose initConfig sets every level to the
    /// new stance's own (a drain is gone), his hitpoints carried over.
    #[test]
    fn a_stance_change_restores_his_drained_levels() {
        let mut f = Fight::new(&LAIR, 5, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        let k = king(&f);
        let to = STANCES.into_iter().find(|&x| x != f.mobs[k].id).unwrap();
        f.mobs[k].lv[DEF] = 1;
        f.mobs[k].hp -= 100;
        let hp = f.mobs[k].hp;
        let mut b = take(&mut f);
        Kk::run_task(&mut f, b.downcast_mut::<State>().unwrap(), Task::Switch { to });
        f.ext = Some(b);
        assert_eq!(f.mobs[k].id, to);
        assert_eq!(f.mobs[k].lv, data().npc(to).levels, "his levels the new stance's");
        assert_eq!(f.mobs[k].hp, hp, "his hitpoints carried over");
    }

    /// KalphiteKing.onDeathStarted: Lair.killed, whatever hit fells him; a spell's (its damage on every target before any
    /// onImpact, the one it fells taking none) ends the lair as a swing's does.
    #[test]
    fn the_king_felled_by_a_spell_ends_the_lair() {
        let mut f = Fight::new(&LAIR, 5, 0, Cfg::default());
        f.party(1);
        f.focus(0);
        f.begin();
        begin(&mut f);
        join(&mut f, 0);
        let k = king(&f);
        let hp = f.mobs[k].hp;
        f.send(0, k as u8 + 1, 1, hp, 2, hp, 0);
        for _ in 0..3 {
            f.world_tick();
        }
        assert!(f.mobs[k].died >= 0, "the spell felled him");
        assert!(state(&f).unwrap().over, "the lair over");
    }
}
