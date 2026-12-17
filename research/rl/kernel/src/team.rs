//! R42: tests.BossFightsTest's scripted teams on the kernel's team fights (kk.rs): four 99s in Torva with a whip and
//! Piety, 50 sharks (20 in the pack and a pack yak's 30: 20 healed at 65 or below, one each 3 ticks), 4 karambwans (18
//! more with the shark at 40 or below) and 8 prayer top-ups (+31 below 25). The playing team prays
//! the King's stance (melee while a teammate is in the goo), frees the goo, kills the marauders first and steps off his
//! marks; the ignoring team only swings at him. Thousands of seeds a setting measure a balance change before it goes to
//! the engine, whose own 40 a side (team_outcomes.txt) these are held to in distribution. The max team ([Script::max]):
//! three in the malevolent helm, cuirass and greaves with dual drygore rapiers, a tank with a rapier and the Elysian
//! spirit shield; a playing team may skip one mechanic ([Script::skip], BossFightsTest.SKIPS).

use crate::duel::{Slot, P_MAGIC, P_MELEE, P_MISSILES, P_PIETY};
use crate::kk;
use crate::path::{permitted, Walker};
use crate::pvm::{Cfg, Fight, Packet};

/// One fight's end: the King dead, the ticks it took, the players who fell.
#[derive(Clone, Copy, Debug, Default)]
pub struct Outcome {
    pub won: bool,
    pub ticks: i32,
    pub deaths: i32,
    /// sharks and prayer top-ups left over the team
    pub sharks: i32,
    pub pots: i32,
}

/// What a team plays (BossFightsTest's): every mechanic but `skip` (the King's "marks", "goo" or "prayer"; the Six's
/// "floor", "spearbind" or "split"), or none; in Torva or the max team's gear.
#[derive(Clone, Copy, Debug, Default)]
pub struct Script {
    pub plays: bool,
    pub max: bool,
    pub skip: Option<&'static str>,
}

impl Script {
    pub fn plays(plays: bool) -> Script {
        Script { plays, ..Script::default() }
    }
    fn skips(&self, what: &str) -> bool {
        self.skip == Some(what)
    }
}

/// BossFightsTest.MAX and TANK by slot: the malevolent helm, cuirass and greaves, a drygore rapier with its off-hand,
/// the tank's the Elysian in its place.
const MAX: [(usize, i32); 5] = [(0, 16309), (4, 16310), (7, 16311), (3, 16300), (5, 16303)];
const ELYSIAN: i32 = 13742;

/// Player `i` (in focus) in the max team's gear.
fn dress(f: &mut Fight, i: usize) {
    for (slot, id) in MAX {
        f.p.equip[slot] = Slot { id: if slot == 5 && i == 3 { ELYSIAN } else { id }, n: 1 };
    }
    f.p.worn_changed(true);
}

#[derive(Clone, Copy, Default)]
struct Fighter {
    sharks: i32,
    combos: i32,
    pots: i32,
    next_eat: i32,
    to: Option<(i32, i32)>,
}

fn upkeep(f: &mut Fight, me: &mut Fighter, t: i32, protect: Option<u8>) {
    let p = &mut f.p;
    if (1..=65).contains(&p.hp) && t >= me.next_eat && me.sharks > 0 {
        me.sharks -= 1;
        let more = p.hp <= 40 && me.combos > 0;
        me.combos -= i32::from(more);
        p.hp = (p.hp + if more { 38 } else { 20 }).min(99);
        me.next_eat = t + 3;
    }
    if p.prayer_points < 25.0 && me.pots > 0 {
        me.pots -= 1;
        p.prayer_points = (p.prayer_points + 31.0).min(99.0);
    }
    for pr in [P_MELEE, P_MISSILES, P_MAGIC] {
        if Some(pr) != protect && p.praying(pr) {
            p.toggle(pr);
        }
    }
    for pr in [Some(P_PIETY), protect].into_iter().flatten() {
        if !p.praying(pr) && p.prayer_points > 0.0 {
            p.toggle(pr);
        }
    }
}

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}

fn swing_at(f: &mut Fight, target: Option<usize>) {
    match target {
        None => f.p.stop_combat(),
        Some(k) => {
            if !(f.p.attacking() && f.p.c.victim == k as i32 + 1) {
                f.attack(k);
            }
        }
    }
}

/// Off a marked tile (running to the nearest clear one), or (if `wary`) waiting beside a mark till it lands: true while so.
fn dodging(f: &mut Fight, me: &mut Fighter, marks: &[kk::Mark], wary: bool) -> bool {
    let at = f.p.w.at();
    let danger = |l: (i32, i32)| marks.iter().any(|m| m.covers(l));
    if danger(at) {
        if me.to.map_or(true, danger) || !f.p.w.has_path() {
            let g = kk::ground();
            let near = (1i32..=7).flat_map(|r| (-r..=r).flat_map(move |dx| (-r..=r).map(move |dy| (r, dx, dy))))
                .filter(|&(r, dx, dy)| dx.abs().max(dy.abs()) == r).map(|(_, dx, dy)| (at.0 + dx, at.1 + dy)).find(|&t| permitted(g, t) && !danger(t));
            if let Some(t) = near {
                f.p.stop_combat();
                me.to = Some(t);
                f.packets.push(Packet::Walk(t.0, t.1));
            }
        }
        return true;
    }
    if let Some(to) = me.to {
        if at == to || !f.p.w.has_path() {
            me.to = None;
        } else {
            return true;
        }
    }
    if wary && marks.iter().any(|m| cheb(m.tile, at) <= m.radius + 1) {
        f.p.stop_combat();
        return true;
    }
    false
}

/// BossFightsTest.kalphiteKing on the kernel: seed `seed`, the team `s` plays.
pub fn kalphite_king(seed: i64, s: Script, cfg: Cfg) -> Outcome {
    let plays = s.plays;
    let mut f = Fight::new(&kk::LAIR, seed, 0, cfg);
    f.party(4);
    f.focus(0);
    f.begin();
    kk::begin(&mut f);
    let mut team = [Fighter { sharks: 50, combos: 4, pots: 8, next_eat: 0, to: None }; 4];
    for i in 0..4 {
        f.focus(i);
        if i > 0 {
            f.fixture();
        }
        kk::join(&mut f, i);
        let at = (kk::ARRIVE.0 + (i as i32 % 2), kk::ARRIVE.1 + i as i32 / 2);
        f.p.w = Walker::new(at.0, at.1);
        f.p.teleport = None;
        f.p.run = true;
        if s.max {
            dress(&mut f, i);
        }
    }
    let king = kk::king(&f);
    let mut t = 0;
    while t < 3000 {
        let st = kk::state(&f).cloned().unwrap_or_default();
        if f.mobs[king].hp <= 0 || f.mobs[king].died >= 0 || st.over || (0..4).all(|i| f.player(i).dead) {
            break;
        }
        let marks = kk::marks(&f);
        for i in 0..4 {
            f.focus(i);
            if f.p.dead {
                // a death takes the player out of the lair (the game's own death: it wakes elsewhere)
                if kk::inside(&f, i) {
                    kk::leave(&mut f, i);
                }
                continue;
            }
            let me = &mut team[i];
            if !plays {
                upkeep(&mut f, me, t, None);
                swing_at(&mut f, Some(king));
                continue;
            }
            let stance = f.mobs[king].id;
            let goo_other = st.goo.is_some_and(|g| g != i) && !s.skips("goo");
            let protect = if goo_other || stance == kk::MELEE || s.skips("prayer") { P_MELEE } else if stance == kk::RANGED { P_MISSILES } else { P_MAGIC };
            upkeep(&mut f, me, t, Some(protect));
            let at = f.p.w.at();
            let marauder = (0..f.n).filter(|&j| f.mobs[j].id == kk::MARAUDER && f.mobs[j].up(f.tick) && f.mobs[j].hp > 0 && f.mobs[j].died < 0)
                .min_by(|&a, &b| crate::path::euclid(f.mobs[a].w.at(), at).total_cmp(&crate::path::euclid(f.mobs[b].w.at(), at)));
            let target = if goo_other && !st.burrowed { Some(king) } else { marauder.or(if kk::shielded(&f) { None } else { Some(king) }) };
            let ksw = f.mobs[king].w.at();
            let beside = target == Some(king) && (ksw.0 - 1..=ksw.0 + 5).contains(&at.0) && (ksw.1 - 1..=ksw.1 + 5).contains(&at.1);
            if !kk::held(&f, i) && !s.skips("marks") && dodging(&mut f, me, &marks, !beside) {
                continue;
            }
            swing_at(&mut f, target);
        }
        f.world_tick();
        t += 1;
    }
    let won = f.mobs[king].hp <= 0 || f.mobs[king].died >= 0;
    Outcome { won, ticks: t, deaths: (0..4).filter(|&i| f.player(i).dead).count() as i32, sharks: team.iter().map(|m| m.sharks).sum(), pots: team.iter().map(|m| m.pots).sum() }
}

/// BossFightsTest's FINISH: every brother worn down to this, then all killed inside the revive window.
const FINISH: i32 = 60;

/// The nearest walkable tile `ok` allows, out to 7 tiles.
fn nearest(g: &crate::path::Ground, from: (i32, i32), ok: impl Fn((i32, i32)) -> bool) -> Option<(i32, i32)> {
    (1i32..=7).flat_map(|r| (-r..=r).flat_map(move |dx| (-r..=r).map(move |dy| (r, dx, dy)))).filter(|&(r, dx, dy)| dx.abs().max(dy.abs()) == r)
        .map(|(_, dx, dy)| (from.0 + dx, from.1 + dy)).find(|&t| permitted(g, t) && ok(t))
}

fn run_to(f: &mut Fight, me: &mut Fighter, to: (i32, i32)) {
    f.p.stop_combat();
    me.to = Some(to);
    f.packets.push(Packet::Walk(to.0, to.1));
}

fn running(f: &Fight, me: &mut Fighter) -> bool {
    if let Some(to) = me.to {
        if f.p.w.at() == to || !f.p.w.has_path() {
            me.to = None;
        }
    }
    me.to.is_some()
}

/// BossFightsTest.seat: where seat `i` starts, the middle brother's nearest whichever keeps Ahrim and Dharok off one seat.
fn seat(i: usize, west: [i32; 3]) -> (i32, i32) {
    use crate::six::{AHRIM, BROTHERS, DHAROK};
    let east: Vec<i32> = BROTHERS.iter().copied().filter(|b| !west.contains(b)).collect();
    let side = if i % 2 == 0 { &west[..] } else { &east[..] };
    let pair = |b: i32| b == AHRIM || b == DHAROK;
    let south = if pair(side[0]) && pair(side[1]) { 1 } else { 0 };
    (if i % 2 == 0 { 33 } else { 52 }, if i < 2 { 33 + south } else { 26 + south })
}

/// BossFightsTest.riseOfTheSix on the kernel: four players two a side, the day's sides from `seed`, the team `sc` plays.
pub fn rise_of_the_six(seed: i64, sc: Script, cfg: Cfg) -> Outcome {
    use crate::six;
    let plays = sc.plays;
    let split = plays && !sc.skips("split");
    let g = six::ground();
    let mut f = Fight::new(&six::LAIR, seed, 0, cfg);
    f.party(4);
    f.focus(0);
    f.begin();
    six::set_west(&mut f, six::west(seed));
    six::begin(&mut f);
    let mut team = [Fighter { sharks: 50, combos: 4, pots: 8, next_eat: 0, to: None }; 4];
    for i in 0..4 {
        f.focus(i);
        if i > 0 {
            f.fixture();
        }
        six::join(&mut f, i);
        let at = if split { seat(i, six::west(seed)) } else { (if i % 2 == 0 { 33 } else { 52 }, 29 + i as i32 / 2) };
        f.p.w = Walker::new(at.0, at.1);
        f.p.teleport = None;
        f.p.run = true;
        if sc.max {
            dress(&mut f, i);
        }
    }
    let mut t = 0;
    while t < 4000 {
        let s = six::state(&f).cloned().unwrap_or_default();
        if s.over || (0..4).all(|i| f.player(i).dead) {
            break;
        }
        let now = f.tick;
        let marks = six::marks(&f);
        let spinning = |f: &Fight, k: usize| marks.iter().any(|m| m.tile == f.mobs[k].w.at() && m.radius >= 1);
        let up = six::alive(&f);
        if split && t < 5 && up.iter().any(|&k| !f.mobs[k].c.running) {
            // the seats held while each brother takes his
            f.world_tick();
            t += 1;
            continue;
        }
        for i in 0..4 {
            f.focus(i);
            if f.p.dead {
                if six::state(&f).is_some_and(|s| s.order.contains(&i)) {
                    six::leave(&mut f, i);
                }
                continue;
            }
            let me = &mut team[i];
            let at = f.p.w.at();
            let west = six::west_of(at);
            let mine: Vec<usize> = up.iter().copied().filter(|&k| six::west_of(f.mobs[k].w.at()) == west).collect();
            let near = |f: &Fight, ks: &[usize]| ks.iter().copied().min_by(|&a, &b| crate::path::euclid(f.mobs[a].w.at(), at).total_cmp(&crate::path::euclid(f.mobs[b].w.at(), at)));
            if mine.is_empty() {
                if !up.is_empty() {
                    f.p.teleport = Some((if west { six::EAST_LANDING } else { six::WEST_LANDING }, at.1));
                    me.to = None;
                }
                continue;
            }
            if !plays {
                upkeep(&mut f, me, t, None);
                let k = near(&f, &mine);
                swing_at(&mut f, k);
                continue;
            }
            let on: Vec<i32> = mine.iter().filter(|&&k| f.mobs[k].c.running && f.mobs[k].vp as usize == i && f.mobs[k].c.victim == 0).map(|&k| f.mobs[k].id).collect();
            let protect = if on.contains(&six::AHRIM) { P_MAGIC } else if on.iter().any(|&id| id != six::KARIL) { P_MELEE } else if !on.is_empty() { P_MISSILES } else { P_MELEE };
            upkeep(&mut f, me, t, Some(protect));
            if six::held(&f, i) {
                continue;
            }
            let guthan = up.iter().copied().find(|&k| f.mobs[k].id == six::GUTHAN);
            if !sc.skips("spearbind") && s.speared == Some(i) && guthan.is_some_and(|k| !spinning(&f, k)) {
                swing_at(&mut f, guthan);
                continue;
            }
            if let (Some(b), Some(tile)) = (s.bound, s.bind_tile) {
                if b == i && !sc.skips("spearbind") && marks.iter().all(|m| !m.covers(tile)) {
                    if at != tile && me.to != Some(tile) {
                        run_to(&mut f, me, tile);
                    }
                    if at == tile {
                        let k = mine.iter().copied().find(|&k| cheb(f.mobs[k].w.at(), at) <= 1 && !six::shielded(&f, k));
                        swing_at(&mut f, k);
                    }
                    continue;
                }
            }
            let floor = !sc.skips("floor");
            let followed = s.followed == Some(i) && now < s.follow_ends && floor;
            if followed && !running(&f, me) {
                if let Some(t2) = nearest(g, at, |l| marks.iter().all(|m| !m.covers(l)) && six::west_of(l) == west && cheb(l, at) >= 2) {
                    run_to(&mut f, me, t2);
                }
                continue;
            }
            // dodging, the far side of the rift excluded
            if floor && marks.iter().any(|m| m.covers(at)) {
                if me.to.map_or(true, |to| marks.iter().any(|m| m.covers(to))) || !f.p.w.has_path() {
                    if let Some(t2) = nearest(g, at, |l| marks.iter().all(|m| !m.covers(l)) && six::west_of(l) == west) {
                        run_to(&mut f, me, t2);
                    }
                }
                continue;
            }
            if floor && running(&f, me) {
                continue;
            }
            if floor && marks.iter().any(|m| cheb(m.tile, at) <= m.radius + 1) {
                f.p.stop_combat();
                continue;
            }
            let ok: Vec<usize> = mine.iter().copied().filter(|&k| !six::shielded(&f, k) && !spinning(&f, k)).collect();
            let torag = ok.iter().copied().find(|&k| f.mobs[k].id == six::TORAG);
            let current = ok.iter().copied().find(|&k| f.p.attacking() && f.p.c.victim == k as i32 + 1);
            let finishing = up.iter().all(|&k| f.mobs[k].hp <= FINISH);
            let target = if s.pinned.is_some_and(|p| p != i) && torag.is_some() {
                torag
            } else if finishing {
                current.or_else(|| ok.iter().copied().min_by_key(|&k| f.mobs[k].hp))
            } else if current.is_some_and(|k| f.mobs[k].hp > FINISH) {
                current
            } else {
                ok.iter().copied().filter(|&k| f.mobs[k].hp > FINISH).max_by_key(|&k| f.mobs[k].hp)
            };
            if target.is_none() && !finishing && mine.iter().all(|&k| f.mobs[k].hp <= FINISH)
                && up.iter().any(|&k| six::west_of(f.mobs[k].w.at()) != west && f.mobs[k].hp > FINISH) {
                f.p.teleport = Some((if west { six::EAST_LANDING } else { six::WEST_LANDING }, at.1));
                me.to = None;
                continue;
            }
            swing_at(&mut f, target);
        }
        f.world_tick();
        t += 1;
    }
    let s = six::state(&f).cloned().unwrap_or_default();
    let won = s.over && six::alive(&f).is_empty();
    Outcome { won, ticks: t, deaths: (0..4).filter(|&i| f.player(i).dead).count() as i32, sharks: team.iter().map(|m| m.sharks).sum(), pots: team.iter().map(|m| m.pots).sum() }
}
