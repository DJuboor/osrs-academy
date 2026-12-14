//! The Fight Cave's record writer (crate::jad): actor 0 the player, each monster after by the key it came with (1 TzTok-Jad,
//! then each healer in the order it came), so one gone from the cave's list keeps its place; in the cave copy's tiles
//! (the record's relative: a world stages them from its player).

use crate::data::HP;
use crate::jad::Fight;
use crate::tape::Actor;

/// The tick's frame of a fight with a record, after its tick; nothing without one.
pub fn frame(f: &mut Fight) {
    let Some(mut t) = f.tape.take() else { return };
    let p = &f.p;
    let at = p.w.at();
    let n = f.mobs[..f.nmobs].iter().map(|m| m.key as usize + 1).max().unwrap_or(1).max(t.actors());
    let mut actors = vec![Actor { x: at.0, y: at.1, hp: p.hp, max: p.fixed[HP], target: if p.attacking() { p.c.victim } else { -1 }, id: -1, shown: true,
        worn: p.equip.map(|s| if s.n > 0 { s.id } else { -1 }), prayers: &p.prayers[..p.nprayers], inv: &p.inv, ..Actor::default() }];
    for key in 1..n {
        actors.push(match f.mobs[..f.nmobs].iter().find(|m| m.key == key as i32) {
            Some(m) => {
                let at = m.w.at();
                Actor { x: at.0, y: at.1, hp: m.hp, max: m.max, target: if m.c.running { m.c.victim } else { -1 }, id: m.id, shown: m.hp > 0 || m.died >= f.tick - 4,
                    worn: [-1; 14], ..Actor::default() }
            }
            None => {
                // gone from the cave's list: hidden where it fell (a hidden actor's tile is not drawn)
                let (id, max) = t.last(key);
                Actor { id, max, worn: [-1; 14], ..Actor::default() }
            }
        });
    }
    t.frame(f.tick, &actors, "");
    f.tape = Some(t);
}
