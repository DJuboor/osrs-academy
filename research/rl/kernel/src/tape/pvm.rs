//! A lair's record writer (crate::pvm: the team bosses, the lairs of the seat's hour): actors 0 to np - 1 the party's
//! players (each its own state, the one in focus the fight's), np to 2np - 1 their familiars (a steel titan's swings its
//! own), then each of the lair's NPCs in `mobs`' order; in the lair's tiles from its south-west corner.

use crate::data::HP;
use crate::pvm::{Fight, Player, MOBS};
use crate::tape::{Actor, Familiar, Tape};
use crate::titan::WHO;

/// A swing out of the fight (Fight::send's `by` and `at`: 0 the player in focus, k + 1 mob k, WHO its titan) as the
/// record's actors.
pub fn swing(t: &mut Tape, np: usize, me: usize, by: u8, at: u8, style: i32, weapon: i32) {
    let actor = |x: u8| match x as i32 {
        0 => me as i32,
        x if x == WHO => (np + me) as i32,
        x if x as usize <= MOBS => (2 * np) as i32 + x - 1,
        _ => -1,
    };
    let by = actor(by);
    if by >= 0 {
        t.swing(by as usize, actor(at), style.min(2), -1, false, weapon);
    }
}

fn player(p: &Player, np: usize) -> Actor<'_> {
    let at = p.w.at();
    Actor { x: at.0, y: at.1, hp: p.hp, max: p.fixed[HP], target: if p.attacking() { 2 * np as i32 + p.c.victim - 1 } else { -1 }, id: -1, shown: true,
        worn: p.equip.map(|s| if s.n > 0 { s.id } else { -1 }), prayers: &p.prayers[..p.nprayers], inv: &p.inv,
        prayer: [p.prayer_points as i32, p.fixed[crate::data::PRAY]], spec: p.spec_energy, ..Actor::default() }
}

/// The tick's frame of a fight with a record, after its tick; nothing without one.
pub fn frame(f: &mut Fight, fams: &[Familiar]) {
    let Some(mut t) = f.tape.take() else { return };
    let np = f.np.max(1);
    let mut actors: Vec<Actor> = (0..np).map(|i| if i == f.me || f.bench.is_empty() { player(&f.p, np) } else { player(&f.bench[i].p, np) }).collect();
    for i in 0..np {
        let fam = fams.get(i).unwrap_or(&Familiar::EMPTY);
        actors.push(Actor { x: fam.at.0, y: fam.at.1, hp: -1, max: -1, target: -1, id: fam.id, shown: fam.out, inv: if fam.out && matches!(fam.id, 6873 | 6815) { &fam.bob } else { &[] }, worn: [-1; 14], ..Actor::default() });
    }
    // an NPC once seen keeps its place, hidden once the lair holds fewer
    for (k, m) in f.mobs[..f.n.max(t.actors().saturating_sub(2 * np))].iter().enumerate() {
        let at = m.w.at();
        // Restoration can tick while dying. Wait for mob_tick to finish moving the fresh spawn.
        let shown = k < f.n && m.id > 0 && if m.died >= 0 {
            m.died >= f.tick - 4
        } else {
            !m.gone && !m.respawning && m.respawn <= f.tick && m.hp > 0
        };
        // its victim: 0 the player (the one in focus as the record has it), k a mob's place + 1
        let target = match m.c.victim {
            _ if !m.c.running => -1,
            0 => f.me as i32,
            v if v == WHO => (np + f.me) as i32,
            v if v > 0 => 2 * np as i32 + v - 1,
            _ => -1,
        };
        actors.push(Actor { x: at.0, y: at.1, hp: if m.died >= 0 { 0 } else { m.hp }, max: m.max, target, id: m.id.max(0), shown, worn: [-1; 14], ..Actor::default() });
    }
    t.frame(f.tick, &actors, "");
    f.tape = Some(t);
}
