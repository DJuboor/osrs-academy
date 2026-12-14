//! The whole Fight Cave's record writer (crate::caves): actor 0 the player, the monsters at places: one keeps its place
//! while it is in the cave's list (its death sequence included), and the next to come takes a place gone free as a fresh
//! actor (a world's NPC there a new one), so a run of every wave holds as many places as monsters at once. In the cave
//! copy's tiles from its corner.

use crate::caves::Fight;
use crate::data::HP;
use crate::tape::Actor;

/// The tick's frame of a run with a record, after its tick; nothing without one.
pub fn frame(f: &mut Fight) {
    let Some(mut t) = f.tape.take() else { return };
    let live = &f.mobs[..f.nmobs];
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
    let p = &f.p;
    let at = p.w.at();
    let place = |key: i32| if key == 0 { 0 } else { places.iter().position(|&k| k == key).map_or(-1, |at| at as i32 + 1) };
    let mut actors = vec![Actor { x: at.0, y: at.1, hp: p.hp, max: p.fixed[HP], target: if p.attacking() { place(p.c.victim) } else { -1 }, id: -1, shown: true,
        worn: p.equip.map(|s| if s.n > 0 { s.id } else { -1 }), prayers: &p.prayers[..p.nprayers], inv: &p.inv, ..Actor::default() }];
    for (k, &key) in places.iter().enumerate() {
        actors.push(match live.iter().find(|m| m.key == key && key >= 0) {
            Some(m) => {
                let at = m.w.at();
                Actor { x: at.0, y: at.1, hp: m.hp, max: m.max, target: if m.c.running { place(m.c.victim) } else { -1 }, id: m.id, shown: true, worn: [-1; 14], ..Actor::default() }
            }
            None => {
                // a free place: hidden, as the last frame had it
                let (id, max) = t.last(k + 1);
                Actor { id, max, worn: [-1; 14], ..Actor::default() }
            }
        });
    }
    t.frame(f.tick, &actors, "");
    f.tape = Some(t);
}
