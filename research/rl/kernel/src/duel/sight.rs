//! What a team game's seat sees: the players and NPCs the world would send its client (PlayerRenderer.view,
//! NPCRenderer.build), each tick after every player's own tick, as the world's render.
//!
//! A player comes into view on the seat's plane within 15 tiles (MapDistance.RENDERING, a circle:
//! Location.withinDistance), at most ten a tick (MAX_ADD_COUNT) in the search's order (RegionManager.getLocalEntities:
//! the chunks about the seat's column by column, each chunk's players in the order they came into it), and stays in it
//! until it is beyond 17 tiles (EDGE 2 more), on another plane, teleporting this tick or hidden; one let go is not taken
//! back in the same tick. An NPC comes into view within 15 tiles each way (the search's square, no cap) and stays to 17
//! each way: one let go comes back in the same tick if it is within 15.

use super::Fight;

pub const RENDER: i32 = 15;
pub const EDGE: i32 = 2;
const ADDS: usize = 10;

/// A tile as the engine has it: x, y and plane.
pub type Tile = (i32, i32, i32);

fn d2(a: Tile, b: Tile) -> i32 {
    (a.0 - b.0) * (a.0 - b.0) + (a.1 - b.1) * (a.1 - b.1)
}

/// Each of the first `n` sides' view of the others this tick (Fight.sight, a bit a seat): `at` each one's tile,
/// `hidden(f, i, j)` whether j is hidden from i (StealingCreationGame.hiddenFrom).
pub(crate) fn players(f: &mut Fight, n: usize, at: impl Fn(&Fight, usize) -> Tile, hidden: impl Fn(&Fight, usize, usize) -> bool) {
    if f.sight.len() != n {
        f.sight = vec![0; n];
    }
    let tiles: Vec<Tile> = (0..n).map(|j| at(f, j)).collect();
    let mut found: Vec<usize> = Vec::with_capacity(n);
    for i in 0..n {
        let (held, me) = (f.sight[i], tiles[i]);
        let mut keep = 0u64;
        for j in 0..n {
            if held >> j & 1 != 0 && tiles[j].2 == me.2 && d2(tiles[j], me) <= (RENDER + EDGE) * (RENDER + EDGE) && !f.p[j].teleported && !hidden(f, i, j) {
                keep |= 1 << j;
            }
        }
        found.clear();
        found.extend((0..n).filter(|&j| j != i && held >> j & 1 == 0 && tiles[j].2 == me.2 && (tiles[j].0 - me.0).abs() <= RENDER && (tiles[j].1 - me.1).abs() <= RENDER));
        found.sort_by_key(|&j| (tiles[j].0 >> 3, tiles[j].1 >> 3, f.p[j].chunk_seq));
        let mut adds = 0;
        for &j in found.iter() {
            if adds == ADDS {
                break;
            }
            if d2(tiles[j], me) <= RENDER * RENDER && !hidden(f, i, j) {
                keep |= 1 << j;
                adds += 1;
            }
        }
        f.sight[i] = keep;
    }
}

/// Whether seat i sees side j (its view this tick).
pub fn sees(f: &Fight, i: usize, j: usize) -> bool {
    f.sight.get(i).is_some_and(|&v| j < 64 && v >> j & 1 != 0)
}

/// An NPC's place in a seat's view after this tick's render: `held` before it, the seat's tile `me`, the NPC's `at`,
/// teleporting this tick or hidden.
pub fn npc(held: bool, me: Tile, at: Tile, teleporting: bool, hidden: bool) -> bool {
    let cheb = (at.0 - me.0).abs().max((at.1 - me.1).abs());
    !hidden && at.2 == me.2 && (cheb <= RENDER || held && cheb <= RENDER + EDGE && !teleporting)
}

#[cfg(test)]
mod tests {
    use super::super::{Cfg, Fight};

    /// Seat 0's view of seat 1 after a render with seat 1 `dy` tiles north of it on one plane.
    fn render(f: &mut Fight, dy: i32) -> bool {
        (f.p[0].x, f.p[0].y, f.p[1].x, f.p[1].y) = (3200, 3200, 3200, 3200 + dy);
        super::players(f, 2, |f, j| (f.p[j].x, f.p[j].y, 0), |_, _, _| false);
        super::sees(f, 0, 1)
    }

    #[test]
    fn an_enemy_comes_into_view_at_15_tiles_and_leaves_it_past_17() {
        let mut f = Fight::new(1, 0, [0, 0], Cfg { attack_speed: 1.0, ..Cfg::default() });
        assert!(!render(&mut f, 16), "beyond 15 tiles it is not added");
        assert!(render(&mut f, 15), "at 15 it comes into view");
        assert!(render(&mut f, 17), "held, it stays to 17");
        assert!(!render(&mut f, 18), "past 17 it leaves");
        assert!(!render(&mut f, 16), "and is not taken back beyond 15");
    }
}
