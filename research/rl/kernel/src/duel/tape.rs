//! The duel engine's record writer (crate::tape) for every game on it: a duel, Fist of Guthix, Bounty Hunter, the
//! Wilderness, the Fight Pit, Castle Wars, Stealing Creation and Clan Wars. An actor a side, in the fight's order (a
//! Stealing Creation seat's clay familiar is the side past the seats, an NPC). Tiles are the map's (x, y, plane), but a
//! duel's, which count from its fight zone's middle, and Stealing Creation's, from its arena's corner (the arena is
//! built each game, its plan in the state).

use super::*;
use crate::tape::{Actor, Tape};
use std::fmt::Write;

/// Turns the record on (a fresh one) or off.
pub fn on(f: &mut Fight, on: bool) {
    f.tape = on.then(Tape::new);
}

/// Actor [i]'s tile; on a record's [first] frame where a pending teleport lands it (a Stealing Creation seat is kitted
/// at the camp and goes into the arena on the first tick: the fight starts there, where a world stages it).
fn tile(f: &Fight, i: usize, first: bool) -> (i32, i32, i32) {
    let p = &f.p[i];
    let (x, y) = if first { p.teleport.unwrap_or((p.x, p.y)) } else { (p.x, p.y) };
    if f.cw.is_some() {
        return crate::castlewars::real(x, y);
    }
    if f.fog.is_some() {
        return (x + 1663, y + 5694, 0);
    }
    (x, y, 0)
}

/// The minigame's state as drawn: Castle Wars' score and standards (each 0 on its stand, 1 carried, 2 dropped; its
/// carrier; where it lies), its barricades standing (each `[id, team, x, y, z, burning, dying]`, in the order they went
/// up) and its tunnel mouths' rocks (each 0 whole, 1 loosened, 2 cleared: a collapse makes them whole again), Stealing
/// Creation's points a team and arena plan, Fist of Guthix's charges by seat, Clan Wars' fighters standing.
fn state(f: &Fight) -> String {
    let mut s = String::new();
    if let Some(g) = f.cw.as_deref() {
        use crate::castlewars::Flag;
        let flag = |t: usize| match g.flag[t] { Flag::Safe => 0, Flag::Taken => 1, Flag::Dropped => 2 };
        let _ = write!(s, "{{\"doors\":{},\"score\":[{},{}],\"flags\":[", g.doors, g.score[0], g.score[1]);
        for t in 0..2 {
            let d = g.dropped[t];
            let _ = write!(s, "{}[{},{},{},{},{}]", if t > 0 { "," } else { "" }, flag(t), g.carrier[t], d.0, d.1, d.2);
        }
        s.push_str("],\"bars\":[");
        for (k, b) in g.bars.iter().filter(|b| !b.gone).enumerate() {
            let (x, y, z) = crate::castlewars::real(b.at.0, b.at.1);
            let _ = write!(s, "{}[{},{},{x},{y},{z},{},{}]", if k > 0 { "," } else { "" }, b.id, b.team, b.fire as u8, (b.dying >= 0) as u8);
        }
        let m = g.mouths;
        let _ = write!(s, "],\"mouths\":[{},{},{},{}]}}", m[0], m[1], m[2], m[3]);
    } else if let Some(g) = f.fog.as_deref() {
        let _ = write!(s, "{{\"score\":[{},{}]}}", g.charges[0], g.charges[1]);
    } else if let Some(g) = f.sc.as_deref() {
        let team = |t: usize| (0..g.n).filter(|&i| (i >= g.n / 2) as usize == t).map(|i| g.scores[i]).sum::<i32>();
        let _ = write!(s, "{{\"score\":[{},{}],\"size\":{},\"plan\":", team(0), team(1), g.size);
        s.push('[');
        for (k, x) in g.plan.iter().enumerate() {
            let _ = write!(s, "{}{x}", if k > 0 { "," } else { "" });
        }
        s.push_str("],\"stores\":[");
        for (team, store) in g.stores.iter().enumerate() {
            s.push_str(if team == 0 { "[" } else { ",[" });
            for (k, (id, count)) in store.iter().filter(|x| x.1 > 0).enumerate() {
                let _ = write!(s, "{}[{id},{count}]", if k == 0 { "" } else { "," });
            }
            s.push(']');
        }
        // Record only changes to the models. Every segment retains its template rotation.
        s.push_str("],\"barriers\":[");
        let mut sep = "";
        for (ring, r) in g.rings.iter().enumerate() {
            let Some(bar) = &r.bar else { continue };
            for b in &r.bases {
                let id = crate::stealingcreation::built_id(bar, b);
                let _ = write!(s, "{sep}[{},{},{},{id},{ring},{},{}]", b.x, b.y, b.id, bar.team, bar.class);
                sep = ",";
            }
        }
        s.push_str("]}");
    } else if let Some(w) = f.cl.as_deref() {
        let _ = write!(s, "{{\"standing\":[{},{}],\"winner\":{}}}", w.standing[0], w.standing[1], w.winner);
    }
    s
}

/// The tick's frame of a fight with a record, after its step; nothing without one.
pub fn frame(f: &mut Fight) {
    let Some(mut t) = f.tape.take() else { return };
    let actors: Vec<Actor> = (0..f.p.len())
        .map(|i| {
            let p = &f.p[i];
            // a Stealing Creation seat out of the game (its end sends it to the camp, a tile of the map, not the arena's
            // own) stands where it last stood in the arena: the record's tiles stay the arena's to its last frame
            let left = f.sc.as_deref().is_some_and(|g| i < g.n && !g.in_game[i]);
            let (x, y, z) = match t.last.get(i) {
                Some(&at) if left => at,
                _ => tile(f, i, t.frames == 0),
            };
            let fam = f.sc.as_deref().and_then(|g| (i >= g.n).then(|| &g.fams[i - g.n]));
            let id = fam.map_or(-1, |m| if m.class > 0 { crate::stealingcreation::fam_data()[m.class as usize - 1].0 } else { -2 });
            let shown = fam.map_or(true, |m| m.on && !m.invisible);
            Actor { x, y, z, hp: p.hp, max: p.fixed[crate::data::HP], target: if p.attacking() { p.target as i32 } else { -1 }, id, shown,
                worn: p.equip.map(|s| if s.n > 0 { s.id } else { -1 }), prayers: &p.prayers[..p.nprayers], inv: fam.map_or(&p.inv[..], |m| if m.on { &m.load[..] } else { &[] }),
                prayer: [p.prayer_points as i32, p.fixed[crate::data::PRAY]], spec: p.spec_energy, venge: p.venge_at }
        })
        .collect();
    t.last = actors.iter().map(|a| (a.x, a.y, a.z)).collect();
    t.frame(f.tick, &actors, &state(f));
    f.tape = Some(t);
}

/// The record so far as JSON (an empty array without one).
pub fn json(f: &Fight) -> String {
    f.tape.as_ref().map_or_else(|| "[]".to_string(), |t| t.json())
}
