//! The Giant Mole (boss_mole: platform.rl.Boss's MOLE in boss_pvm's space) as a [Lair]: the Mole and the fourteen baby
//! moles of her lair under Falador Park (mole-lair), run by GiantMoleNPC: melee (the generic handler), not aggressive, an
//! idle walk anywhere in her lair (radius 128, a walk at most 14 tiles); each hit landing on her while she is not locked
//! draws 100 and, under 24 with her in combat (swung at in the last 16 ticks) and 6-99 hitpoints, she digs: locked 5
//! ticks, her combat stopped, a direction and one of her twelve holes drawn (the next one when it is within 15 tiles of
//! her), a pulse that lands her at the hole on its fourth run; not attackable meanwhile (the pulse's mud draws from the
//! world's generator, not the lair's). The baby moles walk and draw.

use crate::path::{euclid, Ground};
use crate::pvm::{Fight, General, Hit, Kit, Lair, Mob, MELEE_WORN};
use crate::duel::P_PIETY;

pub const MOLE: i32 = 3340;

pub static GENERAL: General = General { key: "mole", onehot: Some(6), styles: [true, false, false], meleeable: true, hp: 200, forms: 1, kings: 1, form_ids: [MOLE, 0],
    chamber: (63, 127), start: (31, 71) };

/// Boss.MOLE_KIT: the Bandos melee kit.
pub static KIT: Kit = Kit { ranged: false, main: [4151, 8850, 0], special: [11696, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 0], foods: 10, combos: 3,
    worn: MELEE_WORN, ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

pub const SOURCES: [&str; 1] = ["melee"];

/// her holes (GiantMoleNPC.DIG_LOCATIONS) from the lair's corner (1728, 5120)
const HOLES: [(i32, i32); 12] = [(32, 63), (8, 103), (49, 115), (11, 30), (41, 28), (22, 75), (50, 87), (44, 79), (46, 53), (32, 42), (25, 31), (11, 32)];

/// the lair's NPCs in npc_spawns.json's order: id, spawn
const SPAWNS: [(i32, (i32, i32)); 15] = [(MOLE, (31, 62)), (3341, (11, 34)), (3341, (31, 71)), (3341, (26, 80)), (3341, (20, 103)), (3341, (56, 79)), (3342, (40, 55)),
    (3342, (32, 32)), (3342, (17, 49)), (3342, (17, 88)), (3342, (9, 95)), (3342, (30, 90)), (3343, (45, 29)), (3343, (36, 78)), (3343, (46, 75))];

pub struct Mole;
pub static LAIR: Mole = Mole;

pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/mole_data.txt"), "chamber", -16, 80, -16, 144);
        g.align = (1728 % 8, 5120 % 8);
        g
    })
}

/// x[0]: digging (1); x[1]: the hole she digs to
const DIGGING: usize = 0;
const HOLE: usize = 1;

impl Lair for Mole {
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
        for (k, &(id, at)) in SPAWNS.iter().enumerate() {
            let mut m = Mob::new(id, at, if k == 0 { Some(0) } else { None });
            if k == 0 {
                m.walk_radius = 128;
            }
            f.add(m);
        }
        // the lair's reset draws once an NPC before its first tick
        for _ in 0..SPAWNS.len() {
            f.r.next_int(10);
        }
    }
    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        f.npc_melee(k, 0)
    }
    fn attackable(&self, f: &Fight, k: usize) -> bool {
        f.mobs[k].x[DIGGING] == 0
    }
    /// GiantMoleNPC.onImpact: the damage, then (not locked) the draw of 100 and her dig, else Entity.onImpact.
    fn on_npc(&self, f: &mut Fight, k: usize, h: &Hit) {
        let alive = f.damage_npc(k, h.est);
        let tick = f.tick;
        // her death sequence locks her (DeathTask): a killing hit draws nothing
        if !alive {
            return;
        }
        if k != 0 || f.mobs[k].interaction_locked(tick) {
            f.retaliate(k);
            return;
        }
        let roll = f.r.random(100);
        let m = f.mobs[k];
        if roll < 24 && tick - m.swung_at <= 16 && m.hp < 100 && m.hp > 5 {
            // dig(): locked, her combat stopped, a direction, a hole (the next when this one is within 15 of her)
            let mm = &mut f.mobs[k];
            mm.x[DIGGING] = 1;
            mm.locked = tick + 5;
            mm.move_locked = tick + 5;
            mm.c.running = false;
            mm.c.victim = -1;
            mm.w.reset();
            f.r.random(4);
            let i = f.r.random(12) as usize;
            let at = f.mobs[k].w.at();
            let hole = if euclid(HOLES[i], at) <= 15.0 { (i + 1) % 12 } else { i };
            f.mobs[k].x[HOLE] = hole as i32;
            f.submit(k);
            return;
        }
        f.retaliate(k);
    }
    /// The dig's pulse: her at the hole on its fourth run, done on its fifth. Its mud on the second run draws from the
    /// world's generator, not the lair's (the pulse runs outside every NPC's tick and swing: Rolls.with), so not here.
    fn pulse(&self, f: &mut Fight, k: usize, count: i32) -> bool {
        match count {
            3 => f.mobs[k].teleport = Some(HOLES[f.mobs[k].x[HOLE] as usize]),
            4 => {
                f.mobs[k].x[DIGGING] = 0;
                return false;
            }
            _ => {}
        }
        true
    }
}
