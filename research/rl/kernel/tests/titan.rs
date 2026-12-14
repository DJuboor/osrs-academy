//! The steel titan in every boss's room: seat hours with the titan each trip, under acts drawn at random from the masks
//! (any head, any open option, the tile steps too) three steps in four replaced by an attack on the boss, run to their
//! budget without a panic and with finite rows. Its tick-for-tick parity with the engine is golden.rs's (seat_titan.txt,
//! Graardor only); this is every room's smoke (KBD's dragon on the titan once panicked the mob's canSwing).

use rs_kernel::seat::{Cfg, Episode, BOSSES, HOUR, MASKS, PRIV};

/// the seat's heads' sizes in mask order (seat::HEADS: attack 3, target 6, prayer 5, boost 3, potion 9, food 4, move 5,
/// familiar 7, inventory 4, leave 2, tile 9, set 3)
const SIZES: [usize; 12] = [3, 6, 5, 3, 9, 4, 5, 7, 4, 2, 9, 3];

#[test]
fn a_titan_in_every_bosss_room_plays_random_hours_without_a_panic() {
    assert_eq!(SIZES.iter().sum::<usize>(), MASKS);
    let mut s: u64 = 20261204;
    let mut draw = |n: usize| {
        s = s.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        (s >> 33) as usize % n
    };
    for b in 0..BOSSES.len() {
        let cfg = Cfg { mode: HOUR, bosses: 1 << b, tiles: true, familiar: [0.0, 0.0, 0.0, 1.0, 0.0, 0.0], ..Cfg::default() };
        for i in 0..16 {
            let mut ep = Episode::new(20261204, i, cfg);
            let (mut row, mut mask) = (vec![0f32; ep.obs_width() + PRIV], [0i8; MASKS]);
            ep.restart(&mut row, &mut mask);
            for _ in 0..3000 {
                let mut act = [0i32; 12];
                let mut off = 0;
                for (h, &n) in SIZES.iter().enumerate() {
                    let open: Vec<usize> = (0..n).filter(|&j| mask[off + j] == 1).collect();
                    act[h] = open.get(draw(open.len().max(1))).copied().unwrap_or(0) as i32;
                    off += n;
                }
                // mostly the boss's fight (attack 1 at target 1), no leave, move or step: the titan fights beside it
                if draw(4) > 0 {
                    (act[0], act[1], act[6], act[9], act[10]) = (i32::from(mask[1] == 1), i32::from(mask[4] == 1), 0, 0, 0);
                }
                let o = ep.step(&act, &mut row, &mut mask);
                assert!(row.iter().all(|x| x.is_finite()), "{}: a row not finite", BOSSES[b]);
                if o.terminated || o.truncated {
                    ep.restart(&mut row, &mut mask);
                }
            }
        }
    }
}
