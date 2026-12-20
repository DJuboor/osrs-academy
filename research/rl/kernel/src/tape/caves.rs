//! The whole Fight Cave's and the Inferno's record writer (crate::caves, crate::zuk): actor 0 the player, the monsters at places: one keeps its place
//! while it is in the cave's list (its death sequence included), and the next to come takes a place gone free as a fresh
//! actor (a world's NPC there a new one), so a run of every wave holds as many places as monsters at once. In the cave
//! copy's tiles from its corner.

use crate::data::HP;
use crate::loadout::Player;
use crate::tape::{Actor, Tape};
use crate::{caves, zuk};

/// A monster as a frame draws it: whom it is at by key, -1 no one.
struct Npc {
    key: i32,
    id: i32,
    hp: i32,
    max: i32,
    at: (i32, i32),
    target: i32,
}

/// The tick's frame of a Fight Cave run with a record, after its tick; nothing without one.
pub fn frame(f: &mut caves::Fight) {
    let Some(t) = f.tape.as_deref_mut() else { return };
    let live: Vec<Npc> = f.mobs[..f.nmobs].iter().map(|m| Npc { key: m.key, id: m.id, hp: m.hp, max: m.max, at: m.w.at(), target: if m.c.running { m.c.victim } else { -1 } }).collect();
    write(t, f.tick, f.wave, &f.p, &live);
}

/// The same of an Inferno run: its monsters, the supports, the glyph and Zuk.
pub fn inferno(f: &mut zuk::Fight) {
    let Some(t) = f.tape.as_deref_mut() else { return };
    let live: Vec<Npc> = f.mobs[..f.nmobs].iter().map(|m| Npc { key: m.key, id: m.id, hp: m.hp, max: m.max, at: m.w.at(), target: if m.c.running { m.c.victim } else { -1 } }).collect();
    write(t, f.tick, f.wave, &f.p, &live);
}

fn write(t: &mut Tape, tick: i32, wave: i32, p: &Player, live: &[Npc]) {
    for k in t.places.iter_mut() {
        if !live.iter().any(|m| m.key == *k) {
            *k = -1;
        }
    }
    for m in live {
        if !t.places.contains(&m.key) {
            let at = t.places.iter().position(|&k| k < 0).unwrap_or_else(|| {
                t.places.push(-1);
                t.places.len() - 1
            });
            t.places[at] = m.key;
            t.fresh(at + 1);
        }
    }
    // the hooks' keys (0 the player) as places
    let places = t.places.clone();
    t.map(|key| if key == 0 { 0 } else { places.iter().position(|&k| k == key).map_or(-1, |at| at as i32 + 1) });
    let at = p.w.at();
    let place = |key: i32| if key == 0 { 0 } else { places.iter().position(|&k| k == key).map_or(-1, |at| at as i32 + 1) };
    let mut actors = vec![Actor { x: at.0, y: at.1, hp: p.hp, max: p.fixed[HP], target: if p.attacking() { place(p.c.victim) } else { -1 }, id: -1, shown: true,
        worn: p.equip.map(|s| if s.n > 0 { s.id } else { -1 }), prayers: &p.prayers[..p.nprayers], inv: &p.inv,
        prayer: [p.prayer_points as i32, p.fixed[crate::data::PRAY]], spec: p.spec_energy, ..Actor::default() }];
    for (k, &key) in places.iter().enumerate() {
        actors.push(match live.iter().find(|m| m.key == key && key >= 0) {
            Some(m) => {
                Actor { x: m.at.0, y: m.at.1, hp: m.hp, max: m.max, target: place(m.target), id: m.id, shown: true, worn: [-1; 14], ..Actor::default() }
            }
            None => {
                // a free place: hidden, as the last frame had it
                let (id, max) = t.last(k + 1);
                Actor { id, max, worn: [-1; 14], ..Actor::default() }
            }
        });
    }
    t.frame(tick, &actors, &format!("{{\"wave\":{wave}}}"));
}
