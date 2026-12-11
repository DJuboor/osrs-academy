//! R24's frozen-target drill (the kernel's own: the engine's duel has no such option, so no golden file holds it): the
//! second side starts each fight frozen, as an ice spell's hit leaves it.

use rs_kernel::duel::{Cfg, Fight, Out, MASKS, ROW};

/// Side 1's frozen ticks after each of `steps` steps of a fight in the main kits, both sides sending nothing.
fn frozen(drill: i32, steps: usize) -> Vec<i32> {
    let cfg = Cfg { attack_speed: 2.0, engage: true, frozen: drill, ..Cfg::default() };
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
    let mut f = Fight::new(17, 0, [3, 3], cfg);
    f.reset(&mut rows, &mut masks, &mut outs);
    (0..steps).map(|_| {
        f.step([&[0; 9], &[0; 9]], &mut rows, &mut masks, &mut outs);
        f.p[1].frozen_ticks(f.tick)
    }).collect()
}

#[test]
fn the_drill_freezes_the_second_side_from_the_start_and_off_leaves_it_free() {
    // Given a fight with the second side frozen 20 ticks by the drill, and one without
    let (drilled, plain) = (frozen(20, 25), frozen(0, 25));
    // Then the drilled side counts its freeze down from the start and is free once it runs out; the plain side never freezes
    assert!(drilled[0] > 15 && drilled.windows(2).all(|w| w[1] <= w[0]), "{drilled:?}");
    assert_eq!(*drilled.last().unwrap(), 0, "{drilled:?}");
    assert!(plain.iter().all(|&t| t == 0), "{plain:?}");
}
