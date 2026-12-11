//! The King Black Dragon (boss_kbd: platform.rl.Boss's KBD in boss_pvm's space) as a [Lair]: the dragon alone in a copy of
//! his lair beneath the Lava Maze (kbd-lair), run by KingBlackDragonNPC's KBDCombatSwingHandler: beside him (his centre
//! within 3 tiles) melee 7 swings in 10, up to 25; else, and the rest, one of four breaths drawn evenly at any range up to
//! 11 tiles from his centre, landing 1 + 0.3 a tile after it: fire (65; the anti-dragon shield takes it to 6, protect from
//! magic alone to 26), and shock, poison and ice (50; 10 through the shield; 20 under protect from magic alone), a
//! breath's accuracy and the player's defence magic's. As a breath lands its kind does its own (the handler's kind at that
//! tick, its last swing's): shock takes 2 off every combat stat 3 times in 10, poison at 40, ice freezes 10 ticks. Every
//! swing pauses his aggression 2 ticks. He stands (no idle walk), aggressive within 64 tiles (configureBossData: a draw
//! of 10 above 6 skips a tick, targets kept while attacking), his combat over 2 ticks out of reach.

use crate::path::Ground;
use crate::pvm::{Fight, General, Kit, Lair, Mob, Swing, MELEE_WORN};
use crate::data::{data, ATT, DEF, MAG, RNG, STR};
use crate::duel::P_PIETY;
use crate::formulas::chance;
use crate::path::euclid;

pub const KBD: i32 = 50;
pub const ADS: i32 = 1540;
/// his melee's max, fire's and the other breaths' unprotected (KingBlackDragonNPC)
const MELEE_MAX: i32 = 25;
const FIRE_MAX: i32 = 65;
const BREATH_MAX: i32 = 50;

pub static GENERAL: General = General { key: "kbd", onehot: None, styles: [true, true, false], meleeable: true, hp: 240, forms: 1, kings: 1, form_ids: [KBD, 0],
    chamber: (31, 31), start: (16, 0) };

const fn worn() -> [i32; 14] {
    let mut w = MELEE_WORN;
    w[1] = ADS;
    w
}

/// Boss.KBD_KIT: the whip and the anti-dragon shield, the melee kit's armour, four prayer potions, a super antipoison,
/// fourteen sharks.
pub static KIT: Kit = Kit { ranged: false, main: [4151, ADS, 0], special: [11696, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 4, 0, 0, 0, 1], foods: 14, combos: 3,
    worn: worn(), ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

/// the sources of info's damage by source: his melee, then each breath
pub const SOURCES: [&str; 5] = ["melee", "fire", "shock", "poison", "ice"];

pub struct Kbd;
pub static LAIR: Kbd = Kbd;

/// The lair's ground from its corner (kbd_data.txt's `chamber` lines).
pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/kbd_data.txt"), "chamber", -16, 64, -16, 56);
        g.align = (2256 % 8, 4680 % 8);
        g
    })
}

/// calculateDragonfireMaxHit for the player: the shield takes 90%, protect from magic alone 60%; never below what goes
/// through (10 for the three other breaths).
fn breath_max(f: &Fight, fire: bool) -> i32 {
    let max = if fire { FIRE_MAX } else { BREATH_MAX };
    let shield = f.p.wears(ADS) || f.p.wears(11283) || f.p.wears(11284);
    let prayer = f.p.praying(crate::duel::P_MAGIC);
    let mut e = max as f64;
    if prayer && !shield {
        e -= 0.6 * max as f64;
    } else if shield {
        e -= 0.9 * max as f64;
    }
    (if fire { 0 } else { 10 }).max(e as i32)
}

impl Lair for Kbd {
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
        let mut m = Mob::new(KBD, (17, 18), Some(0));
        (m.walks, m.walk_radius, m.aggressive, m.agg_ratio, m.agg_radius, m.agg_switch, m.level, m.timeout_max) = (false, 64, true, 6, 64, true, 276, 2);
        f.add(m);
        // the lair's reset draws once an NPC before its first tick
        f.r.next_int(10);
    }
    /// R39: the steel titan fights here (he never turns on it: he switches among the players)
    fn titan_ok(&self) -> bool {
        true
    }
    /// KBDCombatSwingHandler.canSwing: a clear line, the player's tile within 11 of his centre, not under him.
    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        let m = f.mobs[k];
        let (me, v) = (m.w.at(), f.p.w.at());
        if !crate::path::clipped(f.g(), me, m.size, v, 1, false) {
            return 0;
        }
        let c = (me.0 + (m.size >> 1), me.1 + (m.size >> 1));
        if (v.0 - c.0).abs().max((v.1 - c.1).abs()) <= (m.size >> 1) + 9 && me != v {
            f.mobs[k].w.reset();
            return 1;
        }
        0
    }
    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        let tick = f.tick;
        let m = f.mobs[k];
        let (me, v) = (m.w.at(), f.p.w.at());
        let c = (me.0 + (m.size >> 1), me.1 + (m.size >> 1));
        let mut melee = false;
        let mut ticks = 1;
        if (v.0 - c.0).abs().max((v.1 - c.1).abs()) <= (m.size >> 1) + 1 && f.r.random(10) < 7 {
            melee = true;
        } else {
            ticks += (euclid(me, v) * 0.3).ceil() as i32;
        }
        let kind = f.r.random(4); // FireType: fiery, shocking, toxic, icy
        let style = if melee { 0 } else { 2 };
        let mut hit = 0;
        if f.m.next_double() < chance(m.accuracy(style), f.player_defence(k, style), 1.0) {
            let max = if melee { MELEE_MAX } else { breath_max(f, kind == 0) };
            hit = f.r.random(max + 1);
        }
        let mm = &mut f.mobs[k];
        mm.agg_pause = tick + 2;
        mm.x[0] = melee as i32;
        mm.x[1] = kind;
        // adjustBattleState: melee's protect from melee; a breath has no style there (no overhead takes it)
        let hit = f.at_player(hit, if melee { 0 } else { 1 }, !melee);
        // Boss.swung: the swing's style is melee or ranged (the handler's), its max the generic handler's; a breath is
        // prayed under protect from magic only
        let shown = if melee { 0 } else { 1 };
        let most = f.mobs[k].max_hit(shown);
        let prayed = f.p.praying(if melee { crate::duel::P_MELEE } else { crate::duel::P_MAGIC });
        f.swung(k, Swing { tick, style: shown, lands: tick + ticks, damage: hit, special: false, area: false, through: false, max: most }, Some(prayed),
            Some(if melee { 0 } else { 1 + kind as usize }));
        f.send(k as u8 + 1, 0, ticks, hit, shown, most, if melee { -1 } else { kind });
        true
    }
    /// KBDCombatSwingHandler.impact: a breath's kind as the handler holds it now (its last swing's) before the damage.
    fn on_player(&self, f: &mut Fight, h: &crate::pvm::Hit, before: bool) {
        let k = h.by as usize - 1;
        if !before || f.mobs[k].x[0] == 1 {
            return;
        }
        match f.mobs[k].x[1] {
            1 => {
                if f.r.random(10) < 3 {
                    for s in [ATT, STR, DEF, RNG, MAG] {
                        crate::pvm::update(&mut f.p.dynamic[s], -2, 0);
                    }
                }
            }
            2 => f.poison_player(40),
            3 => f.freeze_player(10),
            _ => {}
        }
    }
}

/// kbd_data.txt's F lines' rolls for the dragon as the kernel computes them (the formulas tier).
pub fn rolls(f: &Fight, k: usize) -> Vec<i32> {
    let r = f.p.rolls();
    let m = &f.mobs[k];
    let d = data().npc(m.id);
    vec![r.melee_accuracy(), m.defence(f.p.bonus_type), r.melee_max(1.0), (r.melee_max(1.1) as f64 * 1.1) as i32, m.accuracy(0), m.accuracy(1), m.accuracy(2),
        r.defence(d.bonus_type), r.defence(d.bonus_type), r.magic_defence(), m.max_hit(0), m.max_hit(1), 1]
}
