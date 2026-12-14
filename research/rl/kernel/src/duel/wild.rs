//! A wilderness 1v1 with risk and escape (platform.rl.Wild, R32) as a duel pair's episode: the fight is the duel's
//! (engine.rs, space.rs: clicks, swings, walks, prayers with Smite, the macro row) on a stretch of the open Wilderness
//! in absolute tiles ([ground]: wild_data.txt's, the stretch and the scene a pathfinder reaches about it), and this
//! module is what the Wilderness adds under the engine's pre-December-2007 rules: the level by row and the combat range
//! it sets (WildernessZone.continueAttack), the skull on attacking first (SkullManager.checkSkull) and the kept items it
//! takes away, Teleblock (TeleblockSpell: its own accuracy roll, 500 ticks, half under Protect from Magic), the tablet's
//! teleport (refused past level 20) and the glory's (past 30), the log out once 10 s have passed since the side was
//! last attacked, the death the open Wilderness keeps (DeathTask, then Player.finalizeDeath under the PvP rule), the
//! loss priced from the data file's values, and the `wild` space's heads, masks and rows.

use super::engine::it;
use super::*;
use crate::path::Ground;
use std::sync::OnceLock;

pub const BUDGET: i32 = 1000;
pub const PRICE: f64 = 10_000_000.0;
/// A walk's leg toward or away from the opponent, or south, in tiles.
pub const LEG: i32 = 16;
/// Wild's stretch: its south-west corner, width and height (levels 11 to 41), and the ground's margin about it.
pub const X0: i32 = 3008;
pub const Y0: i32 = 3600;
pub const W: i32 = 64;
pub const H: i32 = 248;
pub const MARGIN: i32 = 64;
pub const MIN_LEVEL: i32 = 11;
pub const MAX_LEVEL: i32 = 41;
pub const NEAR: i32 = 10;
/// A tile a side can stand on: none of these clipping flags.
pub const BLOCKED: i32 = 0x12c0100;
pub const TAB: i32 = 8007;
pub const LAW: i32 = 563;
pub const CHAOS: i32 = 562;
pub const DEATH_RUNE: i32 = 560;
/// EnchantedJewellery.AMULET_OF_GLORY's ids, most charges first (the last uncharged).
pub const GLORY: [i32; 5] = [1712, 1710, 1708, 1706, 1704];
/// The spell number Teleblock has here (spell_def): past the cast head's and the bots'.
pub const TELEBLOCK: u8 = 99;
/// Wild.LOBBY, the tablet's landing (Varrock), the glory's (Edgeville).
pub const LOBBY: (i32, i32) = (3087, 3496);
pub const VARROCK: (i32, i32) = (3212, 3423);
pub const EDGEVILLE: (i32, i32) = (3087, 3495);
/// DeathTask's wait: the player's death animation's length in ticks.
pub const DEATH_TICKS: i32 = 4;
pub const P_PROTECT_ITEMS: u8 = 10;
pub const P_PROTECT_MAGIC: u8 = 17;
/// Wild.HEADS: attack, melee, mage, potion, food, karambwan, prayer, walk, wild.
pub const HEADS: [usize; 9] = [4, 6, 3, 7, 2, 2, 5, 12, 7];
pub const MASKS: usize = 48;
/// DuelMacro's row (self 316, opponent 61, events 7, fight 60, kit 23), the wild entry's 25, the privileged 21.
pub const ROW: usize = 513;
const MACRO: usize = 467;
const COLS: usize = 25;
pub const INFO: usize = 16;
/// R35's drills (Wild.DRILLS: env_reset's `drill`), the game's own start first: `catch`, side 1 a runner low on hitpoints;
/// `escape`, side 1 a PvMer at full hitpoints whose hunter casts Teleblock where its kit can. In both the pair lands at
/// [DRILL_LEVEL] or deeper (out of the tablet's reach), side 1 just attacked (no log out for 10 s); the run's pay prices
/// side 1's escape 0 to it and -1 to side 0 (the run got away, the hunter's loss).
pub const DRILLS: [&str; 3] = ["match", "catch", "escape"];
pub const DRILL_LEVEL: i32 = 21;
/// `catch`'s runner: this share of its hitpoints.
pub const RUNNER_HP: f64 = 0.4;
const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];

/// What wild_data.txt (KernelWildGoldenTest's) holds: the ground, where a death wakes, items' alchemy and guide values:
/// [0] the test world's (V lines: the golden files'), [1] the league's (L lines; Cfg.league).
pub struct Data {
    pub ground: Ground,
    pub spawn: (i32, i32),
    alch: [Vec<i32>; 2],
    guide: [Vec<i64>; 2],
}

pub fn data() -> &'static Data {
    static D: OnceLock<Data> = OnceLock::new();
    D.get_or_init(|| {
        let text = include_str!("../../tests/golden/wild_data.txt");
        let mut spawn = (0, 0);
        let (mut alch, mut guide) = ([vec![-1; 20000], vec![-1; 20000]], [vec![0i64; 20000], vec![0i64; 20000]]);
        for line in text.lines() {
            let t: Vec<&str> = line.split_whitespace().collect();
            let n = |k: usize| -> i32 { t[k].parse().unwrap() };
            match t[0] {
                "spawn" => spawn = (n(1), n(2)),
                "V" | "L" => {
                    let k = (t[0] == "L") as usize;
                    alch[k][n(1) as usize] = n(2);
                    guide[k][n(1) as usize] = t[3].parse().unwrap();
                }
                _ => {}
            }
        }
        let ground = Ground::read(text, "g", X0 - MARGIN, X0 + W + MARGIN, Y0 - MARGIN, Y0 + H + MARGIN);
        Data { ground, spawn, alch, guide }
    })
}

/// The stretch's ground in absolute tiles.
pub fn ground() -> &'static Ground {
    &data().ground
}
pub fn alch(id: i32, league: bool) -> i32 {
    let v = data().alch[league as usize][id as usize];
    assert!(v >= 0, "item {id} has no value in wild_data.txt");
    v
}
pub fn guide(id: i32, league: bool) -> i64 {
    data().guide[league as usize][id as usize]
}

/// WildernessZone.getWilderness for a tile in the zone: the level by row.
pub fn level_at(y: i32) -> i32 {
    if y > 6400 { (y - 9920) / 8 + 1 } else { (y - 3520) / 8 + 1 }
}
/// WildernessZone.isInZone for the surface's main border (2944-3400, 3525-3975): all the stretch and its margin touch.
pub fn in_zone(at: (i32, i32)) -> bool {
    at.0 >= 2944 && at.0 <= 3400 && at.1 >= 3525 && at.1 <= 3975
}
/// WildernessZone.continueAttack: combat levels `ca` on `cb` at Wilderness levels `la` and `lb`.
pub fn in_range(ca: i32, cb: i32, la: i32, lb: i32) -> bool {
    let level = la.min(lb);
    !(ca - level > cb || ca + level < cb)
}
/// The teleports a level allows (SkullManager.setLevel's lock past 20, ZoneMonitor.teleport, canTeleportByJewellery):
/// (the tablet's, a glory's); neither under a teleblock.
pub fn teleports(level: i32, teleblocked: bool) -> (bool, bool) {
    if teleblocked {
        return (false, false);
    }
    (level <= 20, level <= 30)
}
pub fn walkable(x: i32, y: i32) -> bool {
    let c = ground().clip(x, y);
    c >= 0 && c & BLOCKED == 0
}
pub fn inside(x: i32, y: i32) -> bool {
    x >= X0 && x < X0 + W && y >= Y0 && y < Y0 + H
}

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
fn round(x: f64) -> i32 {
    (x + 0.5).floor() as i32
}

/// A side's part of the Wilderness as the engine keeps it on the player: in the zone and its level (SkullManager's,
/// set where it last moved), its skull and its skull causes (whether it attacked the opponent first), a teleblock (the
/// timer: 1 registered, 2 running until `tb_at`), when it was last attacked (combat-time's tick), its death, the ticks
/// impacts are refused, a teleport under way, the book.
#[derive(Clone, Copy, Debug)]
pub struct Side {
    pub in_wild: bool,
    pub level: i32,
    pub skulled: bool,
    pub causes: bool,
    pub tb: u8,
    pub tb_at: i32,
    /// the tick combat-time was set on it (an attack's swing at it), none: i32::MIN / 2
    pub combat_at: i32,
    pub dying: i32,
    pub shield: i32,
    /// a tablet's teleport under way (TeleportManager's current teleport): the tick it began, -1 for none; its pulse keeps
    /// its own clock in `tele_at`; a restart stops it (R35: Wild.start)
    pub tele: i32,
    pub tele_at: i32,
    /// the movement lock (Entity.lock: the tablet's 12 ticks then TeleportPulse.stop's 2, a glory's 4), kept across a
    /// restart as the engine's character keeps it; a locked side does not act
    pub lock_until: i32,
    /// the tick the lock was set: the engine takes a tick's clicks before its pulses and scripts lock anyone
    pub lock_set: i32,
    /// the tick the last episode began (Wild.start: a glory's soft script queued before it is dropped)
    pub started: i32,
    pub standard: bool,
}

impl Side {
    fn new() -> Side {
        Side { in_wild: false, level: 0, skulled: false, causes: false, tb: 0, tb_at: 0, combat_at: i32::MIN / 2, dying: -1, shield: 0, tele: -1, tele_at: i32::MIN / 2, lock_until: 0, lock_set: 0, started: 0, standard: false }
    }
}

/// A pair's Wilderness: each side's part, and the episode (Wild.Side: how it went).
#[derive(Clone, Debug)]
pub struct Wild {
    pub s: [Side; 2],
    pub victim: i8,
    pub lost: i64,
    /// what the victim carried as it fell (the run's pay: the share of it lost)
    pub kit: i64,
    pub exited: i8,
    pub logged: i8,
    /// R35: the drill every episode starts from (DRILLS' index; 0 the game's), kept over a reset
    pub drill: u8,
}

impl Wild {
    fn new() -> Wild {
        Wild { s: [Side::new(); 2], victim: -1, lost: 0, kit: 0, exited: -1, logged: -1, drill: 0 }
    }
}

/// R35: the drill (DRILLS' index) a pair's episodes start from at its next reset or restart.
pub fn set_drill(f: &mut Fight, drill: u8) {
    f.wild.get_or_insert_with(|| Box::new(Wild::new())).drill = drill;
}

fn w(f: &Fight) -> &Wild {
    f.wild.as_deref().unwrap()
}
fn wm(f: &mut Fight) -> &mut Wild {
    f.wild.as_deref_mut().unwrap()
}
fn at(f: &Fight, i: usize) -> (i32, i32) {
    (f.p[i].x, f.p[i].y)
}

/// Teleblock as a spell (TeleblockSpell: 85 Magic, a law, a death and a chaos rune, no damage, 80 experience).
pub fn teleblock_spell() -> &'static crate::data::Spell {
    static S: OnceLock<crate::data::Spell> = OnceLock::new();
    S.get_or_init(|| crate::data::Spell { level: 85, kind: 0, runes: vec![(LAW, 1), (DEATH_RUNE, 1), (CHAOS, 1)], base: 0, ancient: false, ice: false, blood: false, xp: 80.0, id: 63, ..Default::default() })
}

// ---- the engine's hooks (engine.rs) ----

fn dead(f: &Fight, i: usize) -> bool {
    w(f).s[i].dying >= 0
}
/// CombatPulse.pulse's first check: either side in its death.
pub(crate) fn dying(f: &Fight, i: usize) -> bool {
    dead(f, i) || dead(f, 1 - i)
}
/// A side in its death or locked before this tick (a teleport): its clicks are refused.
pub(crate) fn locked(f: &Fight, i: usize) -> bool {
    let s = &w(f).s[i];
    dead(f, i) || s.lock_until > f.tick && s.lock_set < f.tick
}
/// Movement-locked now (a teleport's lock) from the tick after it was set: CombatPulse.interactable refuses a walk to the
/// victim. The engine's pulses run before the scripts that lock (a glory's first stage), so the tick a lock begins its
/// combat pulse still paths and the side walks (R35: wild.txt step 349, wild_catch.txt step 46).
pub(crate) fn held(f: &Fight, i: usize) -> bool {
    let s = &w(f).s[i];
    s.lock_until > f.tick && s.lock_set < f.tick
}
pub(crate) fn shielded(f: &Fight, v: usize) -> bool {
    w(f).s[v].shield > f.tick
}
/// Entity.isAttackable at a swing, side i on its opponent: both in the open Wilderness, within the combat range.
pub(crate) fn attackable(f: &mut Fight, i: usize) -> bool {
    let g = w(f);
    let (a, o) = (&g.s[i], &g.s[1 - i]);
    a.in_wild && o.in_wild && in_range(crate::bounty::combat_level(&f.p[i].fixed), crate::bounty::combat_level(&f.p[1 - i].fixed), a.level, o.level)
}
/// CombatPulse.setCombatFlags after side i's swing: its skull (the first to attack), the victim's combat-time.
pub(crate) fn flags(f: &mut Fight, i: usize) {
    let tick = f.tick;
    let g = wm(f);
    let o = 1 - i;
    if g.s[i].in_wild && !g.s[o].causes && !g.s[i].causes {
        g.s[i].causes = true;
        g.s[i].skulled = true;
    }
    g.s[o].combat_at = tick;
}
/// TeleblockSpell.fireEffect at side i's swing: no teleblock on the victim yet, the spell's own accuracy roll, then
/// 500 ticks (250 under Protect from Magic).
pub(crate) fn teleblock(f: &mut Fight, i: usize) {
    let o = 1 - i;
    if w(f).s[o].tb != 0 {
        return;
    }
    let (a, v) = (f.p[i].rolls(), f.p[o].rolls());
    if f.m.next_double() < crate::formulas::chance(a.magic_accuracy(), v.magic_defence(), 1.0) {
        let ticks = if f.p[o].praying(P_PROTECT_MAGIC) { 250 } else { 500 };
        let s = &mut wm(f).s[o];
        (s.tb, s.tb_at) = (1, ticks);
    }
}
/// TeleblockSpell.cast's own checks at the click: both in the Wilderness, the victim not teleblocked yet.
pub(crate) fn can_cast_teleblock(f: &Fight, i: usize) -> bool {
    let g = w(f);
    g.s[i].in_wild && g.s[1 - i].in_wild && g.s[1 - i].tb == 0
}
/// The timers' tick for side i (Player.tick: TimerManager.processTimers): a running teleblock ends, a new one starts.
pub(crate) fn timers(f: &mut Fight, i: usize) {
    let tick = f.tick;
    let s = &mut wm(f).s[i];
    if s.tb == 2 && s.tb_at <= tick {
        s.tb = 0;
    } else if s.tb == 1 {
        s.tb = 2;
        s.tb_at += tick;
    }
}
/// ImpactHandler: a side at 0 hitpoints starts its death (DeathTask.start): what it was doing stops, it cannot be hit.
pub(crate) fn fall(f: &mut Fight, v: usize) {
    let tick = f.tick;
    if w(f).s[v].dying >= 0 {
        return;
    }
    (wm(f).s[v].dying, wm(f).s[v].shield) = (tick, tick + 50);
    let p = &mut f.p[v];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.clear_pulse(tick);
    f.q.push(Pulse::WildDeath(v as u8));
}

/// DeathTask.exec, then stop: Player.finalizeDeath in the open Wilderness (the PvP rule's kept items: three unless
/// skulled, one more under Protect Item; the rest lost; the skull, the teleblock and combat-time gone; everything
/// restored) and the respawn.
pub(crate) fn death_pulse(f: &mut Fight, v: usize) -> bool {
    let tick = f.tick;
    if w(f).s[v].dying > tick - DEATH_TICKS {
        return true;
    }
    wm(f).s[v].dying = -1;
    {
        let p = &mut f.p[v];
        p.spec_energy = 100;
        p.run_energy = 100.0;
    }
    let count = if w(f).s[v].skulled { 0 } else { 3 } + f.p[v].praying(P_PROTECT_ITEMS) as usize;
    let league = f.cfg.league;
    let (kept, _) = crate::bounty::containers_by(&f.p[v], count, |id| alch(id, league), |id| guide(id, league));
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
    {
        let s = &mut wm(f).s[v];
        (s.skulled, s.causes, s.tb, s.combat_at) = (false, false, 0, i32::MIN / 2);
    }
    let p = &mut f.p[v];
    p.nprayers = 0;
    p.prayed();
    p.dynamic = p.fixed;
    p.hp = p.fixed[HP];
    p.prayer_points = p.fixed[PRAY] as f64;
    (p.frozen, p.immune, p.poison) = (0, 0, 0);
    p.teleport = Some(data().spawn);
    wm(f).s[v].shield = tick + 4;
    false
}

/// The tablet's click (TeleTabsListener's break: ZoneMonitor.teleport for a spell's type, then TeleportManager.send):
/// what the side was doing stops, it is locked and takes no hit for 12 ticks, the tablet is gone, the teleport's
/// pulse begins.
pub(crate) fn tab(f: &mut Fight, i: usize, slot: usize) {
    let tick = f.tick;
    let s = w(f).s[i];
    if f.p[i].inv[slot].id != TAB || !teleports(s.level, s.tb != 0).0 {
        return;
    }
    let p = &mut f.p[i];
    p.q_reset();
    if p.running {
        p.stop_combat(tick);
    }
    p.clear_pulse(tick);
    let left = p.inv[slot].n - 1;
    p.put(slot, if left > 0 { Slot { id: TAB, n: left } } else { Slot::default() });
    let g = &mut wm(f).s[i];
    (g.tele, g.tele_at, g.lock_until, g.lock_set, g.shield) = (tick, tick, tick + 12, tick, tick + 12);
    f.q.push(Pulse::WildTele(i as u8));
}

/// TeleportManager.TeleportType.TELETABS's pulse: on its fourth turn the side lands at the tablet's town, on its fifth
/// it stops and leaves the side locked two ticks; a new episode stops it before it lands (R35), locked two ticks as well.
pub(crate) fn tele_pulse(f: &mut Fight, i: usize) -> bool {
    let tick = f.tick;
    if w(f).s[i].tele < 0 {
        return false; // stopped by a new episode (Wild.start)
    }
    let d = tick - w(f).s[i].tele_at;
    if d == 4 {
        f.p[i].teleport = Some(VARROCK);
    } else if d >= 5 {
        let s = &mut wm(f).s[i];
        (s.lock_until, s.lock_set, s.tele) = (tick + 2, tick, -1);
        return false;
    }
    true
}

/// The glory's soft script (EnchantedJewellery.attemptTeleport, queued at the act on tick `start`): its stage 0 a tick on
/// locks the side and refuses impacts for 4 ticks, its stage 1 three ticks after lands it at Edgeville, unlocks it and
/// puts the glory a charge down (GLORY[g + 1]) in the slot the glory GLORY[g] had at the act (28 + the worn slot when
/// worn) as EnchantedJewellery.replaceJewellery does: a pack slot overwritten whatever it holds now; a worn slot
/// replaced if it still holds that glory, else (replaceSlot's other container) the glory taken from the pack and the
/// worn slot overwritten. A new episode drops it (Wild.start).
pub(crate) fn glory_pulse(f: &mut Fight, i: usize, slot: u8, g: u8, start: i32) -> bool {
    let tick = f.tick;
    if start < w(f).s[i].started {
        return false;
    }
    match tick - start {
        1 => {
            let s = &mut wm(f).s[i];
            (s.lock_until, s.lock_set, s.shield) = (tick + 4, tick, tick + 4);
            true
        }
        d if d >= 4 => {
            f.p[i].teleport = Some(EDGEVILLE);
            wm(f).s[i].lock_until = tick + 1; // unlocked: from the next tick (the tick's hits came before the script)
            let (id, next) = (GLORY[g as usize], GLORY[g as usize + 1]);
            let p = &mut f.p[i];
            if slot >= 28 {
                let k = slot as usize - 28;
                // the amulet's slot, no weapon: the combat pulse's style stays as it was (R35, wild.txt step 255: a magic
                // style left by a Teleblock cast fails the crossbow's next swing in the engine, which the kernel's weapon
                // refresh here had put right)
                if p.equip[k].id == id {
                    p.equip[k] = Slot { id: next, n: 1 };
                    p.worn_changed(false);
                } else if let Some(s) = p.slot_of(id) {
                    p.put(s, Slot::default());
                    p.equip[k] = Slot { id: next, n: 1 };
                    p.worn_changed(false);
                }
            } else {
                p.put(slot as usize, Slot { id: next, n: 1 });
            }
            false
        }
        _ => true,
    }
}

/// ZoneMonitor.updateLocation for side i after its step or landing: in the Wilderness or not, its level.
pub(crate) fn moved(f: &mut Fight, i: usize) {
    let a = at(f, i);
    let s = &mut wm(f).s[i];
    s.in_wild = in_zone(a);
    s.level = if s.in_wild { level_at(a.1) } else { 0 };
}

impl Fight {
    fn wd(&self) -> &Wild {
        w(self)
    }
    fn in_wild(&self, i: usize) -> bool {
        self.wd().s[i].in_wild
    }
    fn wd_dying(&self, i: usize) -> bool {
        dead(self, i) || self.p[i].hp <= 0
    }
    fn teleporting(&self, i: usize) -> bool {
        self.wd().s[i].lock_until > self.tick && !self.wd_dying(i) && self.wd().exited < 0
    }
    /// Wild.live: both in the Wilderness and standing, nobody gone, not mid-teleport.
    fn wd_live(&self, i: usize) -> bool {
        self.in_wild(i) && self.in_wild(1 - i) && !self.wd_dying(i) && !self.wd_dying(1 - i) && self.wd().exited < 0 && self.wd().s[i].lock_until <= self.tick
    }
    /// Wild.combatTicks: ticks until side i may log out.
    fn combat_ticks(&self, i: usize) -> i32 {
        let ms = (self.wd().s[i].combat_at - self.tick) as i64 * 600 + 10_000;
        if ms <= 0 { 0 } else { ((ms + 599) / 600) as i32 }
    }
    fn glory_slot(&self, i: usize) -> Option<i32> {
        let p = &self.p[i];
        if GLORY[..4].contains(&p.equip[2].id) {
            return Some(30);
        }
        p.inv.iter().position(|s| s.n > 0 && GLORY[..4].contains(&s.id)).map(|s| s as i32)
    }
    fn can_tele(&self, i: usize, glory: bool) -> bool {
        let s = &self.wd().s[i];
        let (tab, g) = teleports(s.level, s.tb != 0);
        if glory { g && self.glory_slot(i).is_some() } else { tab && self.p[i].count(TAB) > 0 }
    }
    fn can_teleblock(&self, i: usize) -> bool {
        let p = &self.p[i];
        !p.ancient && p.dynamic[MAG] >= 85 && p.count(LAW) > 0 && p.count(CHAOS) > 0 && p.count(DEATH_RUNE) > 0 && p.magic_delay <= self.tick && self.dist() <= 10.0 && can_cast_teleblock(self, i)
    }
    fn can_logout(&self, i: usize) -> bool {
        self.combat_ticks(i) == 0 && self.wd().s[i].tele < 0
    }
    /// Wild.carried: what a side carries at guide prices.
    pub fn wild_carried(&self, i: usize) -> i64 {
        let p = &self.p[i];
        p.inv.iter().chain(p.equip.iter()).filter(|s| s.n > 0).map(|s| guide(s.id, self.cfg.league) * s.n as i64).sum()
    }
    /// Wild.atRisk: what a death now would lose at guide prices.
    pub fn at_risk(&self, i: usize) -> i64 {
        let count = if self.wd().s[i].skulled { 0 } else { 3 } + self.p[i].praying(P_PROTECT_ITEMS) as usize;
        let league = self.cfg.league;
        crate::bounty::containers_by(&self.p[i], count, |id| alch(id, league), |id| guide(id, league)).1
    }
    fn wd_leg(&self, i: usize, sign: i32) -> (i32, i32) {
        let (p, o) = (at(self, i), at(self, 1 - i));
        let (dx, dy) = ((o.0 - p.0) * sign, (o.1 - p.1) * sign);
        let d = dx.abs().max(dy.abs());
        if d <= LEG {
            return (p.0 + dx, p.1 + dy);
        }
        (p.0 + round(dx as f64 * LEG as f64 / d as f64), p.1 + round(dy as f64 * LEG as f64 / d as f64))
    }

    /// Wild.masks for side i (after its row).
    pub fn wild_masks(&self, i: usize, out: &mut [i8]) {
        let live = self.wd_live(i);
        let mut m = [0i8; super::MASKS];
        self.masks(i, &mut m);
        let p = &self.p[i];
        let mut k = 0;
        let mut put = |v: bool| {
            out[k] = v as i8;
            k += 1;
        };
        // attack, melee, mage, potion, food, karambwan: duel_macro's first options; then its prayer (after move and farcast there)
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
        put(true);
        put(live && self.can_tele(i, false));
        put(live && self.can_tele(i, true));
        put(live && self.can_teleblock(i));
        put(live && !p.praying(P_PROTECT_ITEMS) && p.prayer_points > 0.0 && p.fixed[PRAY] >= crate::data::data().prayers[P_PROTECT_ITEMS as usize].level);
        put(live && !p.run && p.run_energy >= 1.0);
        put(live && self.can_logout(i));
    }

    /// Wild.act for side i: one integer a head.
    pub fn wild_act(&mut self, i: usize, a: &[i32]) {
        if !self.wd_live(i) {
            return;
        }
        let tick = self.tick;
        let mut teleblock = false;
        match a[8] {
            1 => {
                if self.can_tele(i, false) {
                    let slot = self.p[i].slot_of(TAB).unwrap();
                    self.packets.push(Packet::Item(i as u8, slot as u8, TAB, 1));
                    return;
                }
            }
            2 => {
                if self.can_tele(i, true) {
                    let slot = self.glory_slot(i).unwrap();
                    let id = if slot >= 28 { self.p[i].equip[slot as usize - 28].id } else { self.p[i].inv[slot as usize].id };
                    let g = GLORY.iter().position(|&x| x == id).unwrap() as u8;
                    self.q.push(Pulse::WildGlory(i as u8, slot as u8, g, tick));
                    return;
                }
            }
            3 => teleblock = self.can_teleblock(i),
            4 => {
                if !self.p[i].praying(P_PROTECT_ITEMS) {
                    self.p[i].toggle(P_PROTECT_ITEMS);
                }
            }
            5 => self.p[i].run = true,
            6 => {
                if self.can_logout(i) {
                    let g = wm(self);
                    (g.exited, g.logged) = (i as i8, i as i8);
                    self.p[i].teleport = Some((LOBBY.0 + i as i32, LOBBY.1));
                    return;
                }
            }
            _ => {}
        }
        let wk = if teleblock { 0 } else { a[7] };
        let clamp = |(x, y): (i32, i32)| (x.clamp(X0, X0 + W - 1), y.clamp(Y0, Y0 + H - 1));
        let to = if self.p[i].frozen_ticks(tick) > 0 {
            None
        } else {
            match wk {
                1..=8 => Some((self.p[i].x + DIRS[wk as usize - 1].0, self.p[i].y + DIRS[wk as usize - 1].1)),
                9 => Some(self.wd_leg(i, 1)),
                10 => Some((self.p[i].x, self.p[i].y - LEG)),
                11 => Some(self.wd_leg(i, -1)),
                _ => None,
            }
        }
        .map(clamp);
        let macro_act = if teleblock { [0, 0, 0, a[3], a[4], a[5], 0, 0, a[6], 0] } else { [a[0], a[1], a[2], a[3], a[4], a[5], 0, 0, a[6], 0] };
        self.act_walk(i, &macro_act, to);
        if teleblock {
            self.p[i].spec_on = false; // a spell, no special: the bar goes off (Wild.act)
            self.packets.push(Packet::Cast(i as u8, TELEBLOCK));
        }
    }

    /// Wild.arrays: side i's row (duel_macro's, the wild entry, the privileged block) and masks.
    pub fn wild_observe(&mut self, i: usize, step_ticks: i32, row: &mut [f32], mask: &mut [i8]) {
        self.observe(i, step_ticks, &mut row[..super::ROW]);
        row.copy_within(super::PRIV_AT..super::ROW, MACRO + COLS); // the privileged block after the wild entry, duel_macro's venge and clicks entries left out
        let o = 1 - i;
        // the step's swings met by the right prayer: Wild never calls Duel.watch, so these are the whole fight's (bounty's)
        row[384 + 47] = (self.p[o].tally[7] > 0) as i32 as f32;
        row[384 + 48] = (self.p[i].tally[7] > 0) as i32 as f32;
        let g = self.wd();
        let (me, them) = (at(self, i), at(self, o));
        let live = self.wd_live(i);
        let lv = |k: usize| if g.s[k].in_wild { g.s[k].level } else { 0 };
        let tb = |k: usize| match g.s[k].tb { 1 => g.s[k].tb_at, 2 => (g.s[k].tb_at - self.tick).max(0), _ => 0 };
        let range = g.s[i].in_wild && g.s[o].in_wild && in_range(crate::bounty::combat_level(&self.p[i].fixed), crate::bounty::combat_level(&self.p[o].fixed), lv(i), lv(o));
        let v = [b(g.s[i].in_wild), lv(i) as f64 / MAX_LEVEL as f64, lv(o) as f64 / MAX_LEVEL as f64, b(range), b(g.s[i].skulled), b(g.s[o].skulled),
            tb(i) as f64 / 500.0, tb(o) as f64 / 500.0, self.combat_ticks(i).min(17) as f64 / 17.0, self.combat_ticks(o).min(17) as f64 / 17.0,
            b(self.p[i].praying(P_PROTECT_ITEMS)), self.wild_carried(i) as f64 / PRICE, self.wild_carried(o) as f64 / PRICE, self.at_risk(i) as f64 / PRICE,
            (them.0 - me.0) as f64 / 96.0, (them.1 - me.1) as f64 / 96.0, cheb(them, me) as f64 / 96.0,
            b(live && self.can_tele(i, false)), b(live && self.can_tele(i, true)), b(!self.p[i].ancient), b(self.teleporting(i)), b(self.teleporting(o)),
            (BUDGET - self.p[i].ticks).max(0) as f64 / BUDGET as f64, b(self.wd_dying(i)), b(self.wd_dying(o))];
        for (k, x) in v.iter().enumerate() {
            row[MACRO + k] = *x as f32;
        }
        self.wild_masks(i, mask);
    }

    /// Env.restart's part for side i in the wild task: the character new, its build drawn, Wild.fixture on
    /// (duel_macro_mixed's kit at the lobby).
    fn wild_setup(&mut self, i: usize) {
        let tick = self.tick;
        let build = if self.p[i].kit >= 0 { kit(self.p[i].kit as u8) } else { let n = self.r.next_int(4); kit(n as u8).vary(&mut self.r) };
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
        p.prayed();
        (p.next_eat, p.next_consume, p.next_drink, p.magic_delay) = (0, 0, 0, 0);
        p.next_attack = tick;
        (p.frozen, p.immune, p.poison) = (0, 0, 0);
        p.spell = -1;
        p.equip = [Slot::default(); 14];
        (p.inv, p.cnt, p.free) = ([Slot::default(); 28], [0; NCLASS], 28);
        let mut carried: Vec<i32> = Vec::new();
        for id in (1..build.nsets).flat_map(|k| build.set(k).iter().copied()).chain(build.items.iter().copied().filter(|&x| x != 0)) {
            if !build.set(0).contains(&id) && !carried.contains(&id) {
                carried.push(id);
            }
        }
        for id in carried {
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
        p.add(build.food, build.foods, None);
        p.add(build.combo, build.combos, None);
        for &id in build.set(0) {
            p.equip[it(id).slot as usize] = Slot { id, n: 1 };
        }
        if build.ammo {
            p.equip[13] = Slot { id: ammo_of(build.name), n: 100 };
        }
        p.worn_changed(true);
        p.teleport = Some((LOBBY.0 + i as i32, LOBBY.1));
        p.done = false;
        p.cols_for = 0;
        (p.steps, p.ticks, p.ev_dealt, p.ev_taken) = (0, 0, 0, 0);
    }

    /// Wild.carry: an item into side i's pack, a shark (the highest slot's) making room in a full one.
    fn carry(&mut self, i: usize, id: i32, n: i32) {
        let p = &mut self.p[i];
        if !p.inv.iter().any(|s| s.n == 0) && !(it(id).stackable && p.count(id) > 0) {
            let Some(s) = (0..28).rev().find(|&s| p.inv[s].n > 0 && p.inv[s].id == SHARK) else { return };
            p.put(s, Slot::default());
        }
        p.add(id, n, None);
    }

    /// Wild.start: the level both can fight at and the two tiles, the books, what the task adds to each pack.
    fn wild_start(&mut self) {
        let (ca, cb) = (crate::bounty::combat_level(&self.p[0].fixed), crate::bounty::combat_level(&self.p[1].fixed));
        let drill = self.wd().drill;
        let lo = (ca - cb).abs().clamp(if drill > 0 { DRILL_LEVEL } else { MIN_LEVEL }, MAX_LEVEL);
        let level = lo + self.r.random(MAX_LEVEL - lo + 1);
        let (mut x, mut y);
        loop {
            x = X0 + self.r.random(W);
            y = 3520 + 8 * (level - 1) + self.r.random(8);
            if walkable(x, y) {
                break;
            }
        }
        let (mut bx, mut by);
        loop {
            bx = x + self.r.random(2 * NEAR + 1) - NEAR;
            by = y + self.r.random(2 * NEAR + 1) - NEAR;
            if inside(bx, by) && walkable(bx, by) && (bx, by) != (x, y) {
                break;
            }
        }
        let caster = |p: &Fighter| p.build.runes && p.fixed[MAG] >= 85;
        let now = self.tick;
        let std0 = caster(&self.p[0]) && (self.r.random(2) == 0 || drill == 2); // escape: the hunter casts Teleblock where it can
        let std1 = caster(&self.p[1]) && self.r.random(2) == 0;
        for (k, (std, to)) in [(std0, (x, y)), (std1, (bx, by))].into_iter().enumerate() {
            {
                let s = &mut wm(self).s[k];
                (s.skulled, s.causes, s.tb, s.combat_at, s.started, s.standard) = (false, false, 0, i32::MIN / 2, now, std);
                // R35: a tablet's teleport begun in the last episode stops (TeleportPulse.stop: locked 2 ticks), not to land in this one
                if s.tele >= 0 {
                    (s.lock_until, s.lock_set, s.tele) = (now + 2, now, -1);
                }
            }
            if std {
                self.p[k].ancient = false;
                self.carry(k, LAW, 2);
                self.carry(k, CHAOS, 2);
            }
            self.carry(k, TAB, 1);
            self.p[k].run = true;
            self.p[k].teleport = Some(to);
        }
        if drill > 0 {
            // R35's drill: side 1 the runner, just attacked (Wild.start's combat-time), low on hitpoints in `catch`
            wm(self).s[1].combat_at = now;
            if drill == 1 {
                self.p[1].hp = (self.p[1].fixed[HP] as f64 * RUNNER_HP) as i32;
            }
        }
        let g = wm(self);
        (g.victim, g.lost, g.kit, g.exited, g.logged) = (-1, 0, 0, -1, -1);
    }

    fn wild_first(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            (self.p[i].ev_dealt, self.p[i].ev_taken) = (0, 0);
            self.wild_observe(i, 0, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
        }
    }

    /// env_reset: both characters new, their fixtures' two ticks, the episode begun.
    pub fn wild_reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.ground = Some(ground());
        let drill = self.wild.as_ref().map_or(0, |g| g.drill);
        self.wild = Some(Box::new(Wild { drill, ..Wild::new() }));
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        self.wild_setup(0);
        self.wild_setup(1);
        self.world_tick();
        self.world_tick();
        self.begin();
        self.wild_start();
        self.wild_first(0, rows, masks, outs);
    }

    /// env_step's null acts: the pair starts over, its next episode drawn; the step's tick lands both in the Wilderness.
    pub fn wild_restart(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        self.wild_setup(0);
        self.wild_setup(1);
        self.begin();
        self.wild_start();
        self.world_tick();
        self.wild_first(1, rows, masks, outs);
    }

    /// env_step's acts: both sides' acts, a tick, the step ends (a wield's attack again), and what it paid.
    pub fn wild_step(&mut self, acts: [&[i32]; 2], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            self.wild_act(i, acts[i]);
        }
        self.world_tick();
        self.step_end(0);
        self.step_end(1);
        for i in 0..2 {
            outs[i] = self.wild_settle(i, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
        }
    }

    /// Wild.settle for side i: a fall priced as it is seen, a side out of the Wilderness alive an escape, the end once
    /// the death is over or the escaper is out, its next row.
    fn wild_settle(&mut self, i: usize, row: &mut [f32], mask: &mut [i8]) -> Out {
        {
            let p = &mut self.p[i];
            p.steps += 1;
            p.ticks += 1;
        }
        for q in 0..2 {
            if self.wd().victim < 0 && self.wd_dying(q) && self.in_wild(q) {
                let (lost, kit) = (self.at_risk(q), self.wild_carried(q));
                let g = wm(self);
                (g.victim, g.lost, g.kit) = (q as i8, lost, kit);
            }
        }
        if self.wd().victim < 0 && self.wd().exited < 0 {
            for q in 0..2 {
                if self.wd().exited < 0 && !self.in_wild(q) && !self.wd_dying(q) {
                    wm(self).exited = q as i8;
                }
            }
        }
        let (v, x) = (self.wd().victim, self.wd().exited);
        let over = (v >= 0 && !dead(self, v as usize) && !self.in_wild(v as usize)) || (x >= 0 && !self.in_wild(x as usize));
        let mut out = Out::default();
        let (lost, kit) = (self.wd().lost, self.wd().kit);
        if over && v >= 0 {
            // the engine's pay: +-(1 + the gp lost / PRICE); the run's: +-(1 + the share of the victim's carried value lost)
            let gp = if self.cfg.bounty_run_pay { lost as f64 / kit.max(1) as f64 } else { lost as f64 / PRICE };
            out.reward = if v as usize == i { -1.0 - gp } else { 1.0 + gp };
        }
        if over && v < 0 && self.cfg.bounty_run_pay {
            if self.wd().drill > 0 && x == 1 {
                out.reward = if i == 1 { 0.0 } else { -1.0 }; // R35's drill: the runner got away, the hunter's loss
            } else if x as usize == i {
                out.reward = -1.0; // the run's: an escape is the leaver's loss (the side left keeps 0)
            }
        }
        let logged = self.wd().logged;
        let p = &mut self.p[i];
        out.terminated = over;
        out.truncated = !over && p.ticks >= BUDGET;
        p.done = out.terminated || out.truncated;
        out.info[0] = p.ev_dealt as f32;
        out.info[1] = p.ev_taken as f32;
        (p.ev_dealt, p.ev_taken) = (0, 0);
        out.info[2] = b(over && v >= 0 && v as usize != i) as f32;
        out.info[3] = b(over && v as i32 == i as i32) as f32;
        out.info[4] = b(over && v < 0 && x as i32 == i as i32) as f32;
        out.info[5] = if over && v as i32 == i as i32 { lost as f32 } else { 0.0 };
        out.info[15] = b(over && v < 0 && logged as i32 == i as i32) as f32; // past the duel's macro columns (6-10), which the fast loop pays
        out.info[13] = if over && v >= 0 && v as usize != i { lost as f32 } else { 0.0 };
        out.info[14] = b(over && v < 0 && x >= 0 && x as usize != i) as f32;
        out.info[11] = p.steps as f32;
        self.wild_observe(i, 1, row, mask);
        out
    }
}

/// N pairs stepped together, agent 2k and 2k+1 pair k's sides: the duel's Kernel over the wild space's rows.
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
            fight.wild_reset(row, mask, out);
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
                fight.wild_restart(row, mask, out);
            } else {
                fight.wild_step([&a[..9], &a[9..]], row, mask, out);
            }
        }, sink);
    }
}
