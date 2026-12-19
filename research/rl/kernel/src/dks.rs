//! The Dagannoth Kings (platform.rl.Boss's boss_dks, the dk-lair play area) as a [Lair]: Dagannoth Prime (magic),
//! Supreme (ranged) and Rex (melee) at once (DagannothKingNPC: a hit above a king's 2009 max rolls again a little under
//! it; Prime and Supreme draw for a switch to another player near them, which a lair of one never makes), and the eight
//! Spinolyps at the water's edge (SpinolypNPC: never moving, magic or ranged chosen a swing ahead, a miss now and then
//! made a hit, a magic hit draining a prayer point and a ranged one poisoning 1 in 20). In this world every style of a
//! player's hurts every king. The kill is each king down once; kings respawn as the game has them.
//!
//! The ground is dks_data.txt's `chamber` lines, from the lair's south-west corner (2892, 4435).


use crate::formulas::chance;
use crate::path::{euclid, Ground};
use crate::pvm::{Fight, General, Hit, Kit, Lair, Mob, BGS, DEFENDER, WHIP};
use crate::duel::P_PIETY;

pub const PRIME: i32 = 2882;
pub const SUPREME: i32 = 2881;
pub const REX: i32 = 2883;
pub const SPINOLYP: i32 = 2894;

pub static GENERAL: General = General { key: "dks", onehot: Some(5), styles: [true, true, true], meleeable: true, hp: 255, forms: 1, kings: 3, form_ids: [PRIME, PRIME],
    chamber: (40, 29), start: (7, 15) };
pub static KIT: Kit = Kit { ranged: false, main: [WHIP, DEFENDER, 0], special: [BGS, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 5, 3, 2, 0, 0], foods: 10, combos: 3,
    worn: [WHIP, DEFENDER, 10828, 6585, 6570, 11724, 11726, 7462, 11732, 6737, 0, 0, 0, 0], ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

/// The lair's spawns in the order the world makes and ticks them (npc_spawns.json's), from the corner; each king's slot.
const SPAWNS: [(i32, (i32, i32), Option<usize>); 11] = [(SUPREME, (15, 5), Some(1)), (PRIME, (18, 22), Some(0)), (REX, (31, 8), Some(2)),
    (SPINOLYP, (16, 0), None), (SPINOLYP, (32, 1), None), (SPINOLYP, (32, 25), None), (SPINOLYP, (16, 28), None), (SPINOLYP, (9, 23), None),
    (SPINOLYP, (36, 6), None), (SPINOLYP, (37, 14), None), (SPINOLYP, (10, 2), None)];
/// the two Spinolyps boss_pvm's npcs entry sees (Boss.look's first two found about the lair's middle), by their place in SPAWNS
const SEEN: [usize; 2] = [10, 7];
/// each king's 2009 max hit (DagType)
fn cap(id: i32) -> i32 {
    match id { SUPREME => 30, PRIME => 56, _ => 26 }
}

/// A king's magic defence level (DagannothKingNPC.init's academy:magic_defence_level: every style hits every king as magic
/// hits Rex), -1 for any other NPC (its Magic level)
pub fn magic_defence(id: i32) -> i32 {
    if matches!(id, PRIME | SUPREME | REX) { 1 } else { -1 }
}

/// [Fight::taken_by]'s sources
const SOURCES: [&str; 4] = ["prime", "supreme", "rex", "spinolyp"];
fn source(id: i32) -> usize {
    match id { PRIME => 0, SUPREME => 1, REX => 2, _ => 3 }
}

/// a Spinolyp's swing state (Mob::x): its next attack's style (2 magic, 1 ranged) and its last's
const NEXT: usize = 0;
const LAST: usize = 1;

pub struct Dks;
pub static LAIR: Dks = Dks;

pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/dks_data.txt"), "chamber", -16, 64, -16, 56);
        g.align = (2892 % 8, 4435 % 8);
        g
    })
}

impl Dks {
    /// A king's swing: its handler's roll, DagannothKingNPC.sendImpact (a hit over its max rolled again under it; Prime's
    /// and Supreme's draw for a switch), then the prayer and Boss.swung.
    fn king(&self, f: &mut Fight, k: usize) -> bool {
        let m = f.mobs[k];
        let me = m.w.at();
        let dist = euclid(me, f.p.w.at());
        let (style, delay, mut hit, most) = match m.id {
            REX => {
                let most = m.max_hit(0);
                let hit = if f.m.next_double() < chance(m.accuracy(0), f.player_defence(k, 0), 1.0) { f.r.random(most + 1) } else { 0 };
                (0, 1, hit.min(f.p.hp), most)
            }
            SUPREME => {
                let most = m.max_hit(1);
                let hit = if f.m.next_double() < chance(m.accuracy(1), f.player_defence(k, 1), 1.0) { f.r.random(most + 1) } else { 0 };
                // RangeSwingHandler.swing caps the hit at the player's hitpoints before sendImpact sees it
                (1, 1 + (dist * 0.3).ceil() as i32, hit.min(f.p.hp), most)
            }
            _ => {
                // MagicSwingHandler.calculateHit: an NPC's spell is its level's formula (its level modifier unread)
                let max = m.max_hit(2);
                let hit = if f.m.next_double() < chance(m.accuracy(2), f.player_defence(k, 2), 1.0) { f.r.random(max) } else { -1 };
                (2, 2 + (dist * 0.5).ceil() as i32, hit, m.max_hit(2))
            }
        };
        let c = cap(m.id);
        if hit > c {
            hit = f.r.random2(c - 5, c + 1);
        }
        if m.id != REX {
            f.r.random(5); // a switch to another player near it: a lair of one has none
        }
        f.npc_swing(k, style, delay, hit, most, source(m.id))
    }

    /// SpinolpySwingHandler (a MultiSwingHandler of magic and ranged): this swing the one drawn last time, the next drawn
    /// now; SpinolypNPC.sendImpact: a miss made a hit of 1-10 two times in fifteen, a hit over 11 one of 3-8.
    fn spinolyp(&self, f: &mut Fight, k: usize) -> bool {
        let m = f.mobs[k];
        let style = if m.x[NEXT] == 0 { 2 } else { m.x[NEXT] };
        f.mobs[k].x[NEXT] = if f.r.next_int(2) == 0 { 2 } else { 1 };
        f.mobs[k].x[LAST] = style;
        let dist = euclid(m.w.at(), f.p.w.at());
        let delay = 1 + (dist * if style == 2 { 0.5 } else { 0.3 }).ceil() as i32;
        // the ranged defence against either style (SpinolpySwingHandler.calculateDefence)
        let def = f.player_defence(k, 1);
        let mut hit = 0;
        if f.m.next_double() < chance(m.accuracy(style), def, 1.0) {
            hit = if style == 2 { f.r.random(m.max_hit(2)) } else { f.r.random(m.max_hit(1) + 1) };
        }
        if hit == 0 && f.r.random(15) < 2 {
            hit = f.r.random2(1, 11);
        }
        if hit > 11 {
            hit = f.r.random2(3, 9);
        }
        f.npc_swing(k, style, delay, hit, m.max_hit(style), 3)
    }
}

impl Lair for Dks {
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
        for (j, &(id, at, slot)) in SPAWNS.iter().enumerate() {
            let seen = SEEN.iter().position(|&s| s == j).map(|s| s + 3);
            let mut m = Mob::new(id, at, slot.or(seen));
            m.aggressive = true;
            m.agg_ratio = 2;
            // npc_configs' agg_radius and movement_radius, the combat level (AggressiveBehavior's level check), the death
            // sequence's ticks (a Spinolyp's is one: it is gone the tick after it falls); a Spinolyp never walks, its
            // movement locked for good
            if id == SPINOLYP {
                (m.agg_radius, m.walks, m.move_locked, m.level, m.death) = (12, false, i32::MAX, 76, 1);
            } else {
                (m.agg_radius, m.walk_radius, m.level, m.death) = (8, 8, 303, 3);
            }
            f.add(m);
        }
        // the lair's reset draws once an NPC before its first tick (as Graardor's seven; nothing played reads them)
        for _ in 0..SPAWNS.len() {
            f.r.next_int(10);
        }
    }

    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        match f.mobs[k].id {
            REX => f.melee_can_swing(k as i32 + 1, true),
            SUPREME => f.far_can_swing(k, 7),
            PRIME => f.far_can_swing(k, 10),
            // a Spinolyp: RangeSwingHandler's reach, and a moving player out of it is no swing
            _ => if f.far_can_swing(k, 7) == 1 { 1 } else { 0 },
        }
    }

    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        if f.mobs[k].id == SPINOLYP { self.spinolyp(f, k) } else { self.king(f, k) }
    }

    /// a Spinolyp's hit landing: magic takes a prayer point, ranged poisons one time in twenty (SpinolpySwingHandler.impact; a hit that kills drains too)
    fn on_player(&self, f: &mut Fight, h: &Hit, before: bool) {
        let k = h.by as usize - 1;
        if !before || f.mobs[k].id != SPINOLYP || h.est <= 0 {
            return;
        }
        if f.mobs[k].x[LAST] == 2 {
            f.p.prayer_points = (f.p.prayer_points - 1.0).max(0.0);
        } else if f.r.random(20) == 5 {
            f.poison_player(30);
        }
    }

    /// a king's or a Spinolyp's death: back at its spawn after npc_configs' respawn delay
    fn died(&self, f: &mut Fight, k: usize) {
        let ticks = if f.mobs[k].id == SPINOLYP { 55 } else { 60 };
        f.respawn_in(k, ticks)
    }
}
