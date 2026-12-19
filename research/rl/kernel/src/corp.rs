//! The Corporeal Beast (boss_corp: platform.rl.Boss's CORP in boss_pvm's space) as a [Lair]: the beast alone in a copy of
//! his lair (corp-lair), run by CorporealBeastNPC's CombatHandler (a MultiSwingHandler of five attacks: two melee of 51,
//! the draining magic of 55, the splash of 42, the magic of 65): each swing uses the attack drawn at the one before (the
//! first: melee; melee out of reach turned to the draining magic) and draws the next of five evenly. Before it, a 1-in-8
//! roll for a dark energy core after a hit on him of 32 or more or below half his hitpoints (none while one stands): the
//! core lands on a tile drawn within a tile of the player and comes alive 2 ticks on. A player under him is stomped (0-51,
//! through prayer, a tick on) in place of a swing; the splash, in place of one too, lands on the player's tile as it was
//! (a draw of accuracy and 0-42, 40% off under protect from magic) and throws four copies on tiles drawn within two, each
//! landing 2 ticks later the same way. His melee is met by protect from melee, his magic only takes 40% off under protect
//! from magic; the draining magic, landing anything, takes 1-2 from prayer, Magic or Summoning (a hit of the drain on
//! hitpoints 2 ticks on when that is empty). The player's hits on him are halved unless a spear's stab and capped at 100
//! (his beforeDamageReceived, at the swing). The core leeches 5-13 every other tick from a player within a tile of it,
//! healing him the whole of it, and after three empty turns jumps to his target within 8 tiles (unattackable 2 ticks).
//! A boss (configureBossData): aggressive within 64 on a draw of 10 above 6 skipping a tick, targets kept while
//! attacking, his combat over 2 ticks out of reach. The core never fights (a retaliation stops at its first pulse), leeches
//! on through its 4-tick death sequence, and the fight's npcs entry keeps a dying core until it is gone. A splash in
//! flight, and the stomp's and the drain's hits on their way, go on into the next fight (their pulses check no NPC of
//! the lair); the drain's Summoning is a fresh account's 1, put back by a super restore.
//! With no player in the lair (a party's members all walking back) he is whole again and his core gone, one on its way too
//! (CorporealBeastNPC.tick: the game's rule for an empty lair).
//!
//! The ground is corp_data.txt's `chamber` lines, from the lair's south-west corner (2974, 4369).
//!
//! R41's party (Fight::party: several players at one beast, KernelPartyGoldenTest): his target among them is
//! [Fight]'s select (CorporealBeastNPC.ROOM); the stomp takes every player under him, the splash and its copies every
//! player on their tiles of those about him as it was thrown, the core leeches every player next to it and jumps to his
//! target; each in the players' order (CorporealBeastNPC.byIndex).

use crate::data::MAG;
use crate::duel::P_PIETY;
use crate::formulas::chance;
use crate::path::{euclid, smart, Ground};
use crate::pvm::{update, Fight, General, Hit, Kit, Lair, Mob, Swing, BGS, OUTSIDE, OVERHEADS};

pub const CORP: i32 = 8133;
pub const CORE: i32 = 8127;
pub const SPEAR: i32 = 11716;

pub static GENERAL: General = General { key: "corp", onehot: None, styles: [true, false, true], meleeable: true, hp: 2000, forms: 1, kings: 1, form_ids: [CORP, 0],
    chamber: (33, 31), start: (0, 15) };

/// Boss.CORP_KIT: the Zamorakian spear, the melee kit's armour with the helm of neitiznot, six prayer potions, four brews.
pub static KIT: Kit = Kit { ranged: false, main: [SPEAR, 0, 0], special: [BGS, 0], spec_cost: 100, boost: P_PIETY, potions: [1, 1, 1, 6, 4, 2, 0, 0], foods: 9, combos: 3,
    worn: [SPEAR, 10828, 6585, 6570, 11724, 11726, 7462, 11732, 6737, 0, 0, 0, 0, 0], ammo: (0, 0), packed: [(0, 0); 3], levels: [99; 7], second: [(0, 0); 2], switch: false, spell: 0 };

/// Boss.account's key for every swing of his
pub const SOURCES: [&str; 1] = ["corp"];

/// his attacks: style, max hit (the splash's is its own)
const ATTACKS: [(i32, i32); 5] = [(0, 51), (0, 51), (2, 55), (2, 42), (2, 65)];
const DRAIN: usize = 2;
const SPLASH: usize = 3;

/// his state (Mob::x): the attack drawn for his next swing, the current one, a core roll forced by a hit of 32 or more
const NEXT: usize = 0;
const CURRENT: usize = 1;
const FORCE: usize = 2;
/// a core's state (Mob::x): its ticks, its empty turns, unattackable (jumping) until (i32::MAX in the air)
const TICKS: usize = 0;
const FAILS: usize = 1;
const JUMPING: usize = 2;

/// Fight::lx: a core made and not yet alive (1), where it lands, where a jumping core lands; then the splashes in flight,
/// SPLASH_W each: in use, its ticks to land, its tile, the player in reach as it was thrown, 1 + the style its accuracy
/// is drawn by when it outlived its beast (0: his attack's now), its four copies' tiles
const PENDING: usize = 0;
const SPLASHES: usize = 5;
const SPLASH_W: usize = 14;
const NSPLASH: usize = 4;
/// pulse tags: a core coming alive, a core landing from a jump, a splash (its slot added)
const T_INIT: i32 = 0;
const T_JUMP: i32 = 1;
const T_SPLASH: i32 = 2;
/// CorporealBeastNPC.DEVOUR_TICKS: a familiar's ticks in his lair, from its first there, before he devours it
const DEVOUR_TICKS: i32 = 16;
/// CorpAreaController's borders, from the lair's south-west corner: his lair
const LAIR_TILES: (i32, i32) = (33, 31);

pub struct Corp;
pub static LAIR: Corp = Corp;

pub fn ground() -> &'static Ground {
    static G: std::sync::OnceLock<Ground> = std::sync::OnceLock::new();
    G.get_or_init(|| {
        let mut g = Ground::read(include_str!("../tests/golden/corp_data.txt"), "chamber", -16, 64, -16, 56);
        g.align = (2974 % 8, 4369 % 8);
        g
    })
}

/// RegionManager.isTeleportPermitted: a tile with a way in from some side.
fn permitted(g: &Ground, (x, y): (i32, i32)) -> bool {
    let f = g.clip(x, y);
    f & 0x12c0102 == 0 || f & 0x12c0108 == 0 || f & 0x12c0120 == 0 || f & 0x12c0180 == 0
}

/// The live core (its place in `mobs`), if one stands or dies.
fn core(f: &Fight) -> Option<usize> {
    (1..f.n).rev().find(|&k| f.mobs[k].id == CORE && !f.mobs[k].gone)
}

impl Corp {
    /// rollDarkCore: none while a core stands (made and not dead); else 1 in 8, on a tile drawn within a tile of the player.
    fn roll_core(&self, f: &mut Fight) {
        if f.lx[PENDING] != 0 || core(f).map_or(false, |c| f.mobs[c].died < 0) {
            return;
        }
        if f.r.random(8) != 1 {
            return;
        }
        // getTeleportLocation(the player's tile, 3): a 5 x 5 square from a tile south-west, drawn until a tile lets one in
        let p = f.p.w.at();
        let base = (p.0 - 1, p.1 - 1);
        let g = f.g();
        let mut at = (base.0 + f.r.random(5), base.1 + f.r.random(5));
        let mut count = 0;
        while !permitted(g, at) {
            at = (base.0 + f.r.random(5), base.1 + f.r.random(5));
            count += 1;
            if count > 8 {
                at = (0..5).flat_map(|x| (0..5).map(move |y| (base.0 + x, base.1 + y))).find(|&t| permitted(g, t)).unwrap_or(at);
                break;
            }
        }
        (f.lx[PENDING], f.lx[PENDING + 1], f.lx[PENDING + 2]) = (1, at.0, at.1);
        f.submit_tagged(0, T_INIT);
    }

    /// fireLocationBasedAttack: the splash thrown at the player's tile, landing 1 + half the distance on.
    fn splash(&self, f: &mut Fight, k: usize) {
        let Some(s) = (0..NSPLASH).find(|&s| f.lx[SPLASHES + s * SPLASH_W] == 0) else { return };
        let (me, at) = (f.mobs[k].w.at(), f.p.w.at());
        let ticks = 1 + (euclid(me, at) * 0.5).ceil() as i32;
        // the players it can land on: RegionManager.getLocalPlayers(his tile), 15 tiles each way (a bit each, R41)
        let near = (0..f.np).filter(|&i| {
            let q = f.player(i).w.at();
            (q.0 - me.0).abs() <= 15 && (q.1 - me.1).abs() <= 15
        }).fold(0, |m, i| m | 1 << i);
        let b = SPLASHES + s * SPLASH_W;
        f.lx[b..b + 6].copy_from_slice(&[1, ticks, at.0, at.1, near, 0]);
        f.submit_tagged(k, T_SPLASH + s as i32);
    }

    /// The splash's hit on the player: the handler's accuracy now (its current attack's) and 0-42, 40% off under
    /// protect from magic; handleImpact.
    fn splash_hit(&self, f: &mut Fight, k: usize, orphan: i32) {
        let m = f.mobs[k];
        let style = if orphan > 0 { orphan - 1 } else { ATTACKS[m.x[CURRENT] as usize].0 };
        let mut hit = 0;
        if f.m.next_double() < chance(m.accuracy(style), f.player_defence(k, style), 1.0) {
            hit = f.r.random(43);
            if f.p.praying(OVERHEADS[0]) {
                hit = (hit as f64 * 0.6) as i32;
            }
        }
        f.hurt(k as u8 + 1, hit, 0, 0);
    }

    /// CombatHandler.swing: the core's roll, the stomp, the splash, else MultiSwingHandler.swing and adjustBattleState
    /// (his formatted hit, the drain), Boss.swung.
    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        let tick = f.tick;
        if f.mobs[k].x[FORCE] != 0 || f.mobs[k].hp < f.mobs[k].max >> 1 {
            self.roll_core(f);
            f.mobs[k].x[FORCE] = 0;
        }
        let (me, p) = (f.mobs[k].w.at(), f.p.w.at());
        let size = f.mobs[k].size;
        // doStompAttack: every player under him (R41: a party's in order), the victim in focus again after
        let under = (0..f.np).filter(|&i| {
            let q = f.player(i).w.at();
            q.0 >= me.0 && q.1 >= me.1 && q.0 < me.0 + size && q.1 < me.1 + size
        }).fold(0u32, |m, i| m | 1 << i);
        if under != 0 {
            let victim = f.me;
            for i in (0..f.np).filter(|&i| under & 1 << i != 0) {
                f.focus(i);
                let hit = f.r.random(52);
                f.hurt(k as u8 + 1, hit, 1, 0);
            }
            f.focus(victim);
            f.mobs[k].c.next_attack = tick + 4;
            return false;
        }
        if f.mobs[k].x[NEXT] as usize == SPLASH {
            f.mobs[k].x[CURRENT] = SPLASH as i32;
            f.mobs[k].x[NEXT] = f.r.next_int(5);
            self.splash(f, k);
            f.mobs[k].c.next_attack = tick + 4;
            return false;
        }
        let mut cur = f.mobs[k].x[NEXT] as usize;
        if ATTACKS[cur].0 == 0 && f.melee_can_swing(k as i32 + 1, true) != 1 {
            cur = DRAIN;
        }
        let style = ATTACKS[cur].0;
        f.mobs[k].x[CURRENT] = cur as i32;
        f.mobs[k].x[NEXT] = f.r.next_int(5);
        let ticks = if style == 0 { 1 } else { 1 + (euclid(me, p) * 0.5).ceil() as i32 };
        let m = f.mobs[k];
        let mut hit = 0;
        if f.m.next_double() < chance(m.accuracy(style), f.player_defence(k, style), 1.0) {
            hit = f.r.random(ATTACKS[cur].1 + 1);
        }
        // getFormattedHit: protect from melee stops his melee; protect from magic takes 40% off his magic
        let prayed = f.p.praying(OVERHEADS[2 - style as usize]);
        if hit > 0 && prayed {
            hit = if style == 0 { 0 } else { (hit as f64 * 0.6) as i32 };
        }
        hit = hit.min(f.p.hp);
        if cur == DRAIN && hit > 0 {
            let skill = f.r.random(3);
            let drain = 1 + f.r.random(2);
            let empty = match skill { 0 => f.p.prayer_points < 1.0, 1 => f.p.dynamic[MAG] < 1, _ => f.p.summoning < 1 };
            if empty {
                f.hurt(k as u8 + 1, drain, 2, 0);
            } else {
                match skill {
                    0 => f.p.prayer_points = (f.p.prayer_points - drain as f64).max(0.0),
                    1 => {
                        update(&mut f.p.dynamic[MAG], -drain, 0);
                    }
                    _ => {
                        update(&mut f.p.summoning, -drain, 0);
                    }
                }
            }
        }
        let hit = if f.cfg.hit_scale < 1.0 && hit > 0 { (hit as f64 * f.cfg.hit_scale) as i32 } else { hit };
        let most = m.max_hit(style);
        f.swung(k, Swing { tick, style, lands: tick + ticks, damage: hit, special: false, area: false, through: false, max: most }, Some(prayed), Some(0));
        f.send(k as u8 + 1, 0, ticks, hit, style, most, 0);
        true
    }

    /// The core's tick (DarkEnergyCoreNPC.handleTickActions): every other tick a leech on a player within a tile of it,
    /// healing him; after three empty turns a jump to his target within 8 tiles.
    fn core_tick(&self, f: &mut Fight, k: usize) {
        let tick = f.tick;
        f.mobs[k].x[TICKS] += 1;
        if f.mobs[k].x[JUMPING] > tick || f.mobs[k].x[TICKS] % 2 != 0 {
            return;
        }
        let me = f.mobs[k].w.at();
        let corp = f.slots[0].unwrap();
        // every player next to it (R41: a party's in order) loses some life to him
        let next = (0..f.np).filter(|&i| {
            let p = f.player(i).w.at();
            euclid(me, p) <= 1.0 && (p.0 - me.0).abs() <= 15
        }).fold(0u32, |m, i| m | 1 << i);
        if next != 0 {
            for i in (0..f.np).filter(|&i| next & 1 << i != 0) {
                f.focus(i);
                let hit = 5 + f.r.random(9);
                f.hurt(corp as u8 + 1, hit, 0, 0);
                let c = &mut f.mobs[corp];
                c.hp = (c.hp + hit).min(c.max);
            }
            f.mobs[k].x[FAILS] = 0;
            return;
        }
        f.mobs[k].x[FAILS] += 1;
        let c = f.mobs[corp];
        // the jump is to his target (his combat pulse's victim)
        if c.c.victim == 0 {
            f.focus(c.vp as usize);
        }
        let p = f.p.w.at();
        if f.mobs[k].x[FAILS] >= 3 && c.c.running && c.c.victim == 0 && euclid(me, p) <= 8.0 {
            let (_, ok, near) = smart(f.g(), me, p, 0);
            if ok || !near {
                f.mobs[k].x[JUMPING] = i32::MAX; // invisible until its landing pulse runs
                f.lx[PENDING + 3] = p.0;
                f.lx[PENDING + 4] = p.1;
                f.submit_tagged(k, T_JUMP);
                f.mobs[k].x[FAILS] = 0;
            }
        }
    }
}

impl Lair for Corp {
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
        // a splash still in flight from the last fight lands in this one, its accuracy the old beast's attack's (his last)
        let style = ATTACKS[f.mobs[0].x[CURRENT] as usize].0;
        f.lx[..SPLASHES].fill(0);
        for s in 0..NSPLASH {
            let b = SPLASHES + s * SPLASH_W;
            if f.lx[b] != 0 && f.lx[b + 5] == 0 {
                f.lx[b + 5] = 1 + style;
            }
        }
        let mut m = Mob::new(CORP, (19, 11), Some(0));
        (m.aggressive, m.agg_ratio, m.agg_radius, m.agg_switch, m.walk_radius, m.timeout_max, m.level) = (true, 6, 64, true, 64, 2, 785);
        f.add(m);
        f.r.next_int(10);
    }

    /// R39: the steel titan fights here (he and the core never turn on it: he switches among the players)
    fn titan_ok(&self) -> bool {
        true
    }

    /// MultiSwingHandler.canSwing with melee distance: the ranged handler's (7 tiles); the core never attacks.
    fn can_swing(&self, f: &mut Fight, k: usize) -> u8 {
        if f.mobs[k].id == CORE {
            // canStartCombat: never (a retaliation's combat stops at its first pulse)
            (f.mobs[k].c.running, f.mobs[k].c.victim) = (false, -1);
            return 0;
        }
        f.far_can_swing(k, 7)
    }

    fn swing(&self, f: &mut Fight, k: usize) -> bool {
        if f.mobs[k].id == CORE {
            return false;
        }
        Corp::swing(self, f, k)
    }

    /// beforeDamageReceived at the player's swing: halved unless a spear's stab or magic (landsWhole), a forced core roll
    /// from 32, capped at 100.
    fn on_swing_at(&self, f: &mut Fight, k: usize, h: &mut Hit) {
        if f.mobs[k].id != CORP {
            return;
        }
        // (the titan's melee and ranged land halved: landsWhole is a player's spear)
        let whole = h.style == 2 || (h.by == 0 && f.p.equip[3].id == SPEAR && f.p.bonus_type == 0);
        if !whole && h.est > 0 {
            h.est /= 2;
        }
        // a battle state's secondary hit (R30: a dragon dagger's second stab, a dark bow's second arrow)
        if !whole && h.second > 0 {
            h.second /= 2;
        }
        if h.est >= 32 {
            f.mobs[k].x[FORCE] = 1;
        }
        h.est = h.est.min(100);
        h.second = h.second.min(100);
    }

    fn attackable(&self, f: &Fight, k: usize) -> bool {
        f.mobs[k].id != CORE || f.mobs[k].x[JUMPING] <= f.tick
    }

    /// the core in its jump is invisible (DarkEnergyCoreNPC.jump): a player's combat pulse on it stops
    fn hidden(&self, f: &Fight, k: usize) -> bool {
        !self.attackable(f, k)
    }

    /// CorporealBeastNPC.tick, at his tick ahead of the lair's others: with no player in the lair (a party's members all
    /// walking back) he is whole again and his core gone, one on its way too (its init finds none); then his devour
    fn listen(&self, f: &mut Fight) {
        if (0..f.np).all(|i| f.player(i).w.at() == OUTSIDE) {
            // a dying beast's death goes on (his respawn makes him whole)
            if f.mobs[0].died < 0 {
                f.mobs[0].hp = f.mobs[0].max;
            }
            f.lx[PENDING] = 0;
            if let Some(c) = core(f) {
                f.mobs[c].gone = true;
                f.slots[1] = None;
            }
        }
        devour(f);
    }

    fn tick(&self, f: &mut Fight, k: usize) {
        if f.mobs[k].id != CORE {
            return f.mob_tick(k);
        }
        if f.mobs[k].gone {
            return;
        }
        // its tick goes on through its death sequence (DarkEnergyCoreNPC.handleTickActions checks no death)
        self.core_tick(f, k);
        f.mob_step(k);
    }

    fn tagged(&self, f: &mut Fight, k: usize, count: i32, tag: i32) -> bool {
        match tag {
            T_INIT => {
                if count < 1 {
                    return true;
                }
                // the lair emptied since it was made: no core
                if f.lx[PENDING] == 0 {
                    return false;
                }
                // the core made alive (init): into the world's NPC list, after the others
                f.lx[PENDING] = 0;
                let at = (f.lx[PENDING + 1], f.lx[PENDING + 2]);
                // the fight's npcs entry takes it when it holds no core (Boss.look: a dying one stays there until it is gone)
                let free = f.slots[1].map_or(true, |c| f.mobs[c].gone);
                let mut m = Mob::new(CORE, at, if free { Some(1) } else { None });
                (m.walks, m.death, m.move_locked) = (false, 4, i32::MAX);
                while f.n > 1 && f.mobs[f.n - 1].gone {
                    f.n -= 1;
                }
                f.add(m);
                false
            }
            T_JUMP => {
                if count < 1 {
                    return true;
                }
                f.mobs[k].teleport = Some((f.lx[PENDING + 3], f.lx[PENDING + 4]));
                // setInvisible(false) in the pulse: a player's combat pulse ahead of it in the tick still finds it hidden
                f.mobs[k].x[JUMPING] = f.tick;
                false
            }
            _ => {
                let b = SPLASHES + (tag - T_SPLASH) as usize * SPLASH_W;
                let ticks = f.lx[b + 1];
                let tile = (f.lx[b + 2], f.lx[b + 3]);
                let near = f.lx[b + 4];
                let orphan = f.lx[b + 5];
                // the players about him as it was thrown, each on the tile it lands on, in order (R41)
                let on = |f: &Fight, t: (i32, i32)| (0..f.np).filter(|&i| near & 1 << i != 0 && f.player(i).w.at() == t).fold(0u32, |m, i| m | 1 << i);
                if count == ticks - 1 {
                    let hit = on(f, tile);
                    for i in (0..f.np).filter(|&i| hit & 1 << i != 0) {
                        f.focus(i);
                        self.splash_hit(f, k, orphan);
                    }
                    for c in 0..4 {
                        let x = tile.0 - 2 + f.r.random(5);
                        let y = tile.1 - 2 + f.r.random(5);
                        (f.lx[b + 6 + 2 * c], f.lx[b + 7 + 2 * c]) = (x, y);
                    }
                    return true;
                }
                if count == ticks + 1 {
                    for c in 0..4 {
                        let hit = on(f, (f.lx[b + 6 + 2 * c], f.lx[b + 7 + 2 * c]));
                        for i in (0..f.np).filter(|&i| hit & 1 << i != 0) {
                            f.focus(i);
                            self.splash_hit(f, k, orphan);
                        }
                    }
                    f.lx[b] = 0;
                    return false;
                }
                true
            }
        }
    }

    /// a splash goes on through the reset (its pulse checks no NPC); a core's pulses end with their NPC
    fn keeps(&self, tag: i32) -> bool {
        tag >= T_SPLASH
    }

    /// his and his core's (Boss.CORP's all)
    fn entries(&self) -> usize {
        2
    }

    /// The core's death: gone (it never respawns); his: the fight's end, his respawn as npc_configs has it (a trip's by
    /// the world's respawn dial: [Fight::respawn_boss]).
    fn died(&self, f: &mut Fight, k: usize) {
        if f.mobs[k].id == CORE {
            f.mobs[k].gone = true;
            if f.slots[1] == Some(k) {
                f.slots[1] = core(f);
                if let Some(c) = f.slots[1] {
                    f.mobs[c].slot = Some(1);
                }
            }
            return;
        }
        if let Some(c) = core(f) {
            f.mobs[c].gone = true;
            f.slots[1] = None;
        }
        let ticks = f.respawn_boss(k, 80);
        f.respawn_in(k, ticks)
    }
}


/// CorporealBeastNPC.devour, at his tick while he stands (no death sequence, no respawn wait): each familiar in his lair
/// counts a tick down from DEVOUR_TICKS, from its first tick there since it came in (or since he stood again), and at 0 he
/// devours it and heals a quarter of its hitpoints (Skills.heal: up to his maximum).
fn devour(f: &mut Fight) {
    let m = &f.mobs[0];
    if m.gone || m.died >= 0 || m.respawn > f.tick {
        return;
    }
    for i in 0..f.np {
        let (tick, d) = (f.tick, &mut f.fams[i]);
        if d.hp <= 0 || !(0..=LAIR_TILES.0).contains(&d.at.0) || !(0..=LAIR_TILES.1).contains(&d.at.1) {
            continue;
        }
        let left = if d.seen == tick - 1 { d.left } else { DEVOUR_TICKS };
        d.seen = tick;
        if left > 0 {
            d.left = left - 1;
            continue;
        }
        let heal = d.hp / 4;
        (d.hp, d.seen, d.eaten) = (0, i32::MIN, true);
        let m = &mut f.mobs[0];
        m.hp = (m.hp + heal).min(m.max).max(m.hp);
    }
}
