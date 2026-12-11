//! The Chaos Elemental (boss_chaos: platform.rl.Boss's CHAOS in boss_pvm's space) as a [Lair]: the elemental, four wolves,
//! seven scorpions and seven rogues on a copy of its ground in the deep Wilderness (chaos-elemental), run by
//! ChaosElementalNPC's ChaosCombatHandler (a MultiSwingHandler of five attacks): each swing uses the attack drawn at the one
//! before (the first: Discord in melee), Discord's melee turned to its ranged out of melee reach, and draws the next of
//! five evenly; Discord in melee, ranged or magic up to 28 (a draw of 29), Confusion and Madness (magic, the generic
//! magic max) as specials; nothing it does is met by a protection prayer, and Boss.swung accounts none of it. As a hit
//! lands the handler's current attack (its last swing's) does its own: Confusion teleports the player to a tile drawn
//! within 10 of the elemental that a path reaches (three tries, else where it stands), Madness takes 1-4 worn items off
//! into the pack (the weapon first, the rest shuffled; each with a free slot) and locks the player a tick. It walks within
//! 15 of its spawn and is aggressive within 16 (a draw of 10 above 2 skips a tick); the scorpions draw for their
//! aggression and never pick a level-126 player; wolves, scorpions and rogues walk.

use crate::data::{data, ATT, DEF, MAG, RNG, STR};
use crate::duel::{Slot, P_PIETY};
use crate::formulas::chance;
use crate::path::{euclid, smart, smart_sized, Ground};
use crate::pvm::{Fight, General, Hit, Kit, Lair, Mob, Swing, MELEE_WORN};

pub const CHAOS: i32 = 3200;

pub static GENERAL: General = General { key: "chaos", onehot: Some(7), styles: [true, true, true], meleeable: true, hp: 250, forms: 1, kings: 1, form_ids: [CHAOS, 0],
    chamber: (127, 63), start: (63, 11) };

/// Boss.CHAOS_KIT: the Bandos melee kit.
pub static KIT: Kit = Kit { ranged: false, main: [4151, 8850, 0], special: [11696, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 0], foods: 10, combos: 3,
    worn: MELEE_WORN, ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

/// Discord in each style, then Confusion and Madness; the wolves', scorpions' and rogues' melee
pub const SOURCES: [&str; 6] = ["discord_melee", "discord_ranged", "discord_magic", "confusion", "madness", "others"];
const STYLE: [i32; 5] = [0, 1, 2, 2, 2];
/// Discord's max hit (ChaosElementalNPC.MAX_HIT), and the elemental's cap on any hit (its sendImpact)
const MAX_HIT: i32 = 28;

/// the ground's NPCs in npc_spawns.json's order: id, spawn
const SPAWNS: [(i32, (i32, i32)); 19] = [(95, (7, 15)), (95, (18, 20)), (95, (29, 13)), (95, (41, 17)), (107, (56, 50)), (107, (49, 45)), (107, (46, 41)), (107, (39, 39)),
    (107, (31, 36)), (107, (25, 39)), (107, (34, 41)), (187, (91, 20)), (187, (94, 26)), (187, (86, 29)), (187, (85, 24)), (187, (91, 36)), (187, (80, 39)), (187, (78, 22)),
    (CHAOS, (63, 28))];

pub struct Chaos;
pub static LAIR: Chaos = Chaos;

pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/chaos_data.txt"), "chamber", -16, 144, -16, 80);
        g.align = (3200 % 8, 3904 % 8);
        g
    })
}

/// x[0]: the next attack (drawn at the last swing), x[1]: the current one; x[2], x[3]: the anti-safespot rule's last hit
/// taken and the start of its stretch (Entity.checkImpact)
const NEXT: usize = 0;
const CURRENT: usize = 1;
const RECEIVED: usize = 2;
const STRETCH: usize = 3;

impl Lair for Chaos {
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
    fn spawn(&self, f: &mut Fight) {
        for &(id, at) in SPAWNS.iter() {
            let mut m = Mob::new(id, at, if id == CHAOS { Some(0) } else { None });
            match id {
                CHAOS => (m.walk_radius, m.aggressive, m.agg_radius, m.level) = (30, true, 16, 305),
                107 => (m.aggressive, m.level) = (true, 14),
                _ => {}
            }
            f.add(m);
        }
        // the lair's reset draws once an NPC before its first tick
        for _ in 0..SPAWNS.len() {
            f.r.next_int(10);
        }
    }
    /// MultiSwingHandler.canSwing with melee distance: the ranged handler's (7 tiles).
    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        if f.mobs[k].id != CHAOS {
            return f.melee_can_swing(k as i32 + 1, true);
        }
        f.far_can_swing(k, 7)
    }
    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        if f.mobs[k].id != CHAOS {
            return f.npc_melee(k, 5);
        }
        let tick = f.tick;
        let mut cur = f.mobs[k].x[NEXT] as usize;
        if cur == 0 && f.melee_can_swing(k as i32 + 1, true) != 1 {
            cur = 1;
        }
        let style = STYLE[cur];
        f.mobs[k].x[NEXT] = f.r.random(5);
        f.mobs[k].x[CURRENT] = cur as i32;
        let m = f.mobs[k];
        let (me, v) = (m.w.at(), f.p.w.at());
        let ticks = if style == 0 { 1 } else { 1 + (euclid(me, v) * if style == 2 { 0.5 } else { 0.3 }).ceil() as i32 };
        let mut hit = 0;
        if f.m.next_double() < chance(m.accuracy(style), f.player_defence(k, style), 1.0) {
            hit = if cur < 3 { f.r.random(MAX_HIT + 1) } else { f.r.random(m.max_hit(2)) };
        }
        // its sendImpact: past 28 a hit is drawn again in 20-28
        if hit > MAX_HIT {
            hit = f.r.random2(20, 29);
        }
        let hit = f.at_player(hit, style, true);
        let most = m.max_hit(style).min(MAX_HIT);
        f.swung(k, Swing { tick, style, lands: tick + ticks, damage: hit, special: cur >= 3, area: false, through: false, max: most }, None, None);
        f.taken_by[cur] += hit;
        f.send(k as u8 + 1, 0, ticks, hit, style, most, cur as i32);
        true
    }
    /// ChaosCombatHandler.impact after the damage: the current attack's Confusion or Madness, on a player its damage
    /// felled too (the damage draws nothing, so it is done here, before it).
    fn on_player(&self, f: &mut Fight, h: &Hit, before: bool) {
        let k = h.by as usize - 1;
        if !before || f.mobs[k].id != CHAOS {
            return;
        }
        match f.mobs[k].x[CURRENT] {
            3 => {
                // getPathableRandomLocalCoordinate(player, 10, its tile, 3)
                let c = f.mobs[k].w.at();
                let mut to = f.p.w.at();
                for _ in 0..3 {
                    let dest = (c.0 - 10 + f.r.next_int(21), c.1 - 10 + f.r.next_int(21));
                    let (_, ok, near) = smart(f.g(), c, dest, 0);
                    if ok && !near {
                        to = dest;
                        break;
                    }
                }
                f.p.teleport = Some(to);
            }
            4 => {
                let count = 1 + f.r.random(4);
                madness(f, count);
            }
            _ => {}
        }
    }
    /// Entity.checkImpact at the player's swing: the anti-safespot rule's clock (it fires only after 10 ticks of hits
    /// with no swing of the elemental's), and the walk it starts.
    fn on_swing_at(&self, f: &mut Fight, k: usize, _h: &mut Hit) {
        let tick = f.tick;
        let m = &mut f.mobs[k];
        if m.id != CHAOS {
            return;
        }
        if tick - m.x[RECEIVED] > 10 {
            m.x[STRETCH] = tick;
        }
        m.x[RECEIVED] = tick;
        // past 10 ticks of hits with no swing of its own (a safespot: R30's check reaches it), the player walks toward
        // its tile and it toward the player's (Pathfinder.find to a Location, the smart pathfinder, Path.walk)
        let ticks = tick - m.swing.map_or(0, |s| s.tick).max(m.x[STRETCH]);
        if ticks > 10 {
            let g = ground();
            let (me, at, size) = (f.p.w.at(), m.w.at(), m.size);
            let (points, _, _) = smart(g, me, at, 0);
            set_path(&mut f.p.w, &points);
            let free = f.mobs[k].move_locked <= tick;
            if free {
                let (points, _, _) = smart_sized(g, at, me, 0, size);
                set_path(&mut f.mobs[k].w, &points);
            }
            // past 40, Entity.moveStep (a dumb step west, else south, east, north, where one is whole) and each one's
            // combat pulse stopped
            if ticks > 40 {
                if let Some(points) = move_step(g, me, 1) {
                    set_path(&mut f.p.w, &points);
                }
                f.p.stop_combat();
                f.p.current = 0;
                if free {
                    if let Some(points) = move_step(g, at, size) {
                        set_path(&mut f.mobs[k].w, &points);
                    }
                }
                f.mobs[k].c.running = false;
                f.mobs[k].c.victim = -1;
            }
        }
    }
}

/// Path.walk: the walking queue reset and the path's points added.
fn set_path(w: &mut crate::path::Walker, points: &[(i32, i32)]) {
    w.reset();
    for &(x, y) in points {
        w.add_path(x, y);
    }
}

/// Entity.moveStep's path for a mover of `size` at `at`: the dumb pathfinder's to the tile west, else south, east, north,
/// the first that reaches it.
fn move_step(g: &Ground, at: (i32, i32), size: i32) -> Option<Vec<(i32, i32)>> {
    [(-1, 0), (0, -1), (1, 0), (0, 1)].iter().find_map(|&(dx, dy)| {
        let to = (at.0 + dx, at.1 + dy);
        let (points, _) = crate::path::dumb(g, at, size, to, 0);
        (points.last() == Some(&to)).then_some(points)
    })
}

/// ChaosCombatHandler.madness: up to `count` worn items into the pack, the weapon first and the rest in a shuffled order,
/// each only with a free slot; a lock of a tick when any went.
fn madness(f: &mut Fight, count: i32) {
    let mut worn: Vec<usize> = (0..14).filter(|&s| f.p.equip[s].n > 0).collect();
    for i in (2..=worn.len()).rev() {
        let j = f.r.next_int(i as i32) as usize;
        worn.swap(i - 1, j);
    }
    if f.p.equip[3].n > 0 {
        worn.retain(|&s| s != 3);
        worn.insert(0, 3);
    }
    let mut taken = 0;
    let mut weapon = false;
    for s in worn {
        if taken >= count {
            break;
        }
        let Some(free) = f.p.inv.iter().position(|x| x.n == 0) else { continue };
        f.p.inv[free] = f.p.equip[s];
        f.p.equip[s] = Slot::default();
        weapon |= s == 3;
        taken += 1;
    }
    if taken > 0 {
        f.p.worn_changed(weapon);
        if weapon {
            f.weapon_changed();
        }
        f.p.lock_until = f.tick + 1;
    }
}

/// chaos_data.txt's F lines' rolls for the elemental as the kernel computes them (the formulas tier).
pub fn rolls(f: &Fight, k: usize) -> Vec<i32> {
    let r = f.p.rolls();
    let m = &f.mobs[k];
    let d = data().npc(m.id);
    let _ = (ATT, DEF, MAG, RNG, STR);
    vec![r.melee_accuracy(), m.defence(f.p.bonus_type), r.melee_max(1.0), (r.melee_max(1.1) as f64 * 1.1) as i32, m.accuracy(0), m.accuracy(1), m.accuracy(2),
        r.defence(d.bonus_type), r.defence(d.bonus_type), r.magic_defence(), m.max_hit(0), m.max_hit(1), m.max_hit(2)]
}
