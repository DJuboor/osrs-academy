//! The burst role (R22, the kernel's own scripted opponent: no engine bot plays it, so no golden file holds it): the
//! maxed main holding its energy for a knock-out, the special and the granite maul's instant special landing on one tick.

use rs_kernel::duel::{Cfg, Fight, Out, MASKS, P_MELEE, ROW};
use rs_kernel::scripted::{entry, BURST, M_KO, M_STACK, MAIN};

#[derive(Default)]
struct Seen {
    kos: u32,
    stacks: u32,
    /// the hits side 0 took on each stack's tick
    hits: Vec<usize>,
    /// knock-outs begun while side 0 prayed melee, and of them those with its hitpoints past the cut range
    into_prayer: u32,
    past_range: u32,
}

/// `pairs` fights of the burst role (elite, maxed) against side 0 in the main kit, side 0 sending `act` every step, for
/// `steps` steps.
fn play(pairs: i64, steps: usize, act: [i32; 9]) -> Seen {
    let cfg = Cfg { attack_speed: 2.0, engage: true, ..Cfg::default() };
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
    let mut s = Seen::default();
    for pair in 0..pairs {
        let mut f = Fight::new(17, pair, [3, -1], cfg);
        f.p[1].scripted = entry(Some(MAIN), Some(3), true) | BURST;
        f.reset(&mut rows, &mut masks, &mut outs);
        for _ in 0..steps {
            let praying = f.p[0].praying(P_MELEE) && f.p[0].prayer_points > 0.0;
            let (before, hp, range) = (f.cover, f.p[0].hp, f.ko_range(1, f.p[1].bot.unwrap().spec));
            f.cover &= !(M_KO | M_STACK);
            f.step([&act, &[0; 9]], &mut rows, &mut masks, &mut outs);
            if f.cover & M_KO != 0 {
                s.kos += 1;
                s.into_prayer += praying as u32;
                s.past_range += (praying && hp > range) as u32;
            }
            if f.cover & M_STACK != 0 {
                s.stacks += 1;
                s.hits.push(f.p[0].nseen);
            }
            f.cover |= before;
            if outs.iter().any(|o| o.terminated || o.truncated) {
                break;
            }
        }
    }
    s
}

#[test]
fn the_burst_role_stacks_its_special_and_the_maul_on_one_tick() {
    // Given a side that stands and takes it, against the burst role
    let s = play(32, 600, [0; 9]);
    // Then it begins knock-outs and lands stacks, each stack two hits or more on the tick it lands
    assert!(s.kos > 0 && s.stacks > 0, "attempts {}, stacks {}", s.kos, s.stacks);
    assert!(s.hits.iter().all(|&n| n >= 2), "hits on the stacks' ticks: {:?}", s.hits);
}

#[test]
fn the_burst_role_stacks_into_protect_from_melee_only_inside_the_range_it_cuts() {
    // Given a side that holds protect from melee (the prayer head's third option) and stands
    let s = play(32, 1000, [0, 0, 0, 0, 0, 0, 0, 0, 3]);
    // Then knock-outs are begun into the prayer, each with the side's hitpoints inside the range the prayer cuts
    assert!(s.into_prayer > 0 && s.past_range == 0, "into the prayer {}, past its range {}", s.into_prayer, s.past_range);
}
