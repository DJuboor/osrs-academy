//! General Graardor's chamber's record writer (crate::boss): actor 0 the player, 1-7 the chamber's NPCs in their
//! order (the boss, his sergeants, the three nameless ones), in the map's tiles (the chamber's corner (2864, 5351)).

use crate::boss::{Fight, NPCS};
use crate::data::HP;
use crate::tape::Actor;

const CORNER: (i32, i32) = (2864, 5351);

/// The tick's frame of a fight with a record, after its tick; nothing without one.
pub fn frame(f: &mut Fight) {
    let Some(mut t) = f.tape.take() else { return };
    let p = &f.p;
    let at = p.w.at();
    let mut actors = vec![Actor { x: CORNER.0 + at.0, y: CORNER.1 + at.1, z: 2, hp: p.hp, max: p.fixed[HP], target: if p.attacking() { p.c.victim } else { -1 }, id: -1, shown: true,
        worn: p.equip.map(|s| if s.n > 0 { s.id } else { -1 }), prayers: &p.prayers[..p.nprayers], inv: &p.inv, spec: p.spec_energy, venge: 0 }];
    for k in 0..NPCS {
        let m = &f.mobs[k];
        let at = m.w.at();
        let shown = !(k < 4 && f.gone[k]) && (m.died >= 0 || m.respawn <= f.tick && m.hp > 0);
        actors.push(Actor { x: CORNER.0 + at.0, y: CORNER.1 + at.1, z: 2, hp: m.hp, max: m.max, target: if m.c.running { m.c.victim } else { -1 }, id: m.id, shown,
            worn: [-1; 14], ..Actor::default() });
    }
    t.frame(f.tick, &actors, "");
    f.tape = Some(t);
}
