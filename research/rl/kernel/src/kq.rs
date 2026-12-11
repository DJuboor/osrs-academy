//! The Kalphite Queen (boss_kq: platform.rl.Boss's KQ in boss_pvm's space) as a [Lair]: the Queen, the four Kalphite
//! Guardians and the seven larvae of her lair under the desert (kq-lair), run by KalphiteQueenNPC's KQCombatSwingHandler:
//! each swing's style was drawn a swing ahead (ranged or magic, the first ranged), turned to melee 4 times in 10 when
//! melee reaches her target; every style up to 31 (magic's calculateHit less one: 16), a swing at the player's overhead
//! hitting 0. Her ranged reaches the players within (distance - 1) of her centre (her target, here); her magic's damage
//! is rolled again as it lands (an accuracy draw and up to 31, the overhead at that tick). Her prayers stop nothing
//! (protectionBlocks). At her first form's death she rises where she fell in the second (1160): full health, locked for
//! the transform's animation, her movement for 10 ticks, hits on her ignored 10 (Entity.finalizeDeath's disabled
//! ticks). The Guardians melee and poison at 30 on a draw of 10 under 4 whatever the overhead (MeleeSwingHandler's
//! adjustBattleState); the larvae walk. The Queen is a boss (configureBossData: aggressive within 64 on a draw of 10 above
//! 6 skipping a tick, targets kept while attacking, her combat over 2 ticks out of reach).
//!
//! The ground is kq_data.txt's `chamber` lines, from the lair's south-west corner (3465, 9482).

use crate::duel::P_PIETY;
use crate::formulas::chance;
use crate::path::{euclid, Ground};
use crate::pvm::{Fight, General, Hit, Kit, Lair, Mob, Swing, BGS, DEFENDER, OVERHEADS};

pub const QUEEN: i32 = 1158;
pub const RISEN: i32 = 1160;
pub const GUARDIAN: i32 = 1157;
pub const LARVA: i32 = 1161;
pub const FLAIL: i32 = 4982;
/// KalphiteQueenNPC.MAX_HIT
const MAX_HIT: i32 = 31;

pub static GENERAL: General = General { key: "kq", onehot: Some(4), styles: [true, true, true], meleeable: true, hp: 255, forms: 2, kings: 1, form_ids: [QUEEN, RISEN],
    chamber: (43, 35), start: (43, 11) };

/// Boss.KALPHITE: Verac's with the rune defender, the melee kit's rest.
pub static KIT: Kit = Kit { ranged: false, main: [FLAIL, DEFENDER, 0], special: [BGS, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 0], foods: 10, combos: 3,
    worn: [FLAIL, DEFENDER, 4976, 6585, 6570, 4988, 4994, 7462, 11732, 6737, 0, 0, 0, 0], ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

/// the sources of info's damage by source (Boss.account's keys: the Queen's, a Guardian's)
pub const SOURCES: [&str; 2] = ["kq", "kalphite_guardian"];

/// the lair's NPCs in npc_spawns.json's order (the world's tick order), from the corner, with their slot: the Guardians
/// as Boss.look finds them (by chunk, x then y, about the lair's middle)
const SPAWNS: [(i32, (i32, i32), Option<usize>); 12] = [(GUARDIAN, (15, 26), Some(2)), (GUARDIAN, (30, 23), Some(4)), (GUARDIAN, (27, 8), Some(3)), (GUARDIAN, (7, 15), Some(1)),
    (QUEEN, (19, 9), Some(0)), (LARVA, (8, 5), None), (LARVA, (11, 14), None), (LARVA, (8, 19), None), (LARVA, (16, 22), None), (LARVA, (23, 32), None), (LARVA, (32, 19), None),
    (LARVA, (21, 8), None)];

/// the Queen's swing state (Mob::x): her next swing's style (1 ranged, 2 magic), drawn at the one before
const NEXT: usize = 0;
/// a hit's tag (Hit::kind): her magic, whose damage is rolled as it lands
const MAGIC_KIND: i32 = 1;
/// the death sequence's ticks of each form, and the transform's lock (its animation's length + 1)
const DEATH: i32 = 4;
const TRANSFORM: i32 = 12;

pub struct Kq;
pub static LAIR: Kq = Kq;

pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/kq_data.txt"), "chamber", -16, 64, -16, 56);
        g.align = (3465 % 8, 9482 % 8);
        g
    })
}

impl Kq {
    /// KQCombatSwingHandler.swing and adjustBattleState, Boss.swung.
    fn queen(&self, f: &mut Fight, k: usize) -> bool {
        let tick = f.tick;
        let mut style = if f.mobs[k].x[NEXT] == 0 { 1 } else { f.mobs[k].x[NEXT] };
        f.mobs[k].x[NEXT] = 1 + f.r.next_int(2);
        let mut ticks = 1;
        if f.melee_can_swing(k as i32 + 1, true) != 0 && f.r.random(10) < 4 {
            style = 0;
        } else {
            ticks += (euclid(f.mobs[k].w.at(), f.p.w.at()) * if style == 2 { 0.5 } else { 0.3 }).ceil() as i32;
        }
        let m = f.mobs[k];
        let max = MAX_HIT.min(m.max_hit(style) - if style == 2 { 1 } else { 0 });
        let mut hit = 0;
        if f.m.next_double() < chance(m.accuracy(style), f.player_defence(k, style), 1.0) {
            hit = f.r.random(max + 1);
        }
        let prayed = f.p.praying(OVERHEADS[2 - style as usize]);
        if prayed {
            hit = 0;
        }
        let hit = f.at_player(hit, style, false);
        let most = MAX_HIT.min(m.max_hit(style));
        f.swung(k, Swing { tick, style, lands: tick + ticks, damage: hit, special: false, area: style != 0, through: false, max: most }, Some(prayed), Some(0));
        // her magic lands as a splash here: its damage is rolled as it lands (on_player)
        f.send(k as u8 + 1, 0, ticks, if style == 2 { -1 } else { hit }, style, most, if style == 2 { MAGIC_KIND } else { 0 });
        true
    }
}

impl Lair for Kq {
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
        for &(id, at, slot) in SPAWNS.iter() {
            let mut m = Mob::new(id, at, slot);
            match id {
                QUEEN => {
                    (m.aggressive, m.agg_ratio, m.agg_radius, m.agg_switch, m.walk_radius, m.timeout_max, m.level, m.death) = (true, 6, 64, true, 64, 2, 333, DEATH);
                    m.x[NEXT] = 1;
                    m.protects = [false, true, true];
                }
                GUARDIAN => (m.aggressive, m.level, m.poison) = (true, 141, 30),
                _ => {}
            }
            f.add(m);
        }
        for _ in 0..SPAWNS.len() {
            f.r.next_int(10);
        }
    }

    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        match f.mobs[k].id {
            QUEEN | RISEN => {
                // her handler's type: the style drawn for her next swing
                let d = if f.mobs[k].x[NEXT] == 2 { 10 } else { 7 };
                f.far_can_swing(k, d)
            }
            _ => f.melee_can_swing(k as i32 + 1, true),
        }
    }

    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        match f.mobs[k].id {
            QUEEN | RISEN => self.queen(f, k),
            _ => f.npc_melee(k, 1),
        }
    }

    /// handleMagicImpact: her magic's damage as it lands, an accuracy draw and up to 31, the overhead now.
    fn on_player(&self, f: &mut Fight, h: &Hit, before: bool) {
        if !before || h.kind != MAGIC_KIND {
            return;
        }
        let m = f.mobs[h.by as usize - 1];
        let mut hit = 0;
        if f.m.next_double() < chance(m.accuracy(2), f.player_defence(h.by as usize - 1, 2), 1.0) {
            hit = f.r.random(MAX_HIT + 1);
        }
        if f.p.praying(OVERHEADS[0]) {
            hit = 0;
        }
        f.hurt(h.by, hit, 0, 0);
    }

    /// The first form's death: she rises where she fell in the second (KalphiteQueenNPC.finalizeDeath); a Guardian
    /// respawns at its spawn after npc_configs' 65 ticks, a larva after the default 17.
    fn died(&self, f: &mut Fight, k: usize) {
        let tick = f.tick;
        match f.mobs[k].id {
            QUEEN => {
                let d = crate::data::data().npc(RISEN);
                let m = &mut f.mobs[k];
                m.id = RISEN;
                (m.hp, m.max, m.lv, m.fixed) = (d.hp, d.hp, d.levels, d.levels);
                m.died = -1;
                m.protects = [true, false, false];
                (m.respawn, m.respawning) = (-1, true);
                m.c = crate::path::Combat::default();
                m.w.reset();
                (m.locked, m.move_locked, m.immune) = (tick + TRANSFORM, tick + 10, tick + 4);
            }
            GUARDIAN => f.respawn_in(k, 65),
            RISEN if f.cfg.boss_respawn > 0 => {
                // a trip's Queen (seat.rs): the second form's death ends in the first again (finalizeDeath's reTransform:
                // her first form's levels and prayers), standing after the second form's respawn delay
                let d = crate::data::data().npc(QUEEN);
                let m = &mut f.mobs[k];
                m.id = QUEEN;
                (m.max, m.fixed) = (d.hp, d.levels);
                m.protects = [false, true, true];
                let ticks = f.cfg.boss_respawn;
                f.respawn_in(k, ticks);
            }
            RISEN => f.respawn_in(k, 45),
            _ => f.respawn_in(k, 17),
        }
    }
}
