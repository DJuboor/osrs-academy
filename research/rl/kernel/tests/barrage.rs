//! R30's barrage measure at the Dagannoth Kings (KernelBarrageGoldenTest's in the engine): hours under the seat's scripted
//! plan (KernelEpisodeGoldenTest.seatAct: protect from melee and the boost on, food and potions by thresholds, Prime first
//! with the special while the bar holds it) in the Kings' Blood Barrage kit (their bis tier) against their own melee kit,
//! and the barrage kit under the stacking plan (KernelEpisodeGoldenTest.stackAct), at Express's dials (attack speed 2,
//! rune_saving 0.9). A measure, not a gate: `cargo test --release --test barrage -- --ignored --nocapture`.

use rs_kernel::path::COMPASS;
use rs_kernel::seat::{Cfg, Episode, Legs, BOSSES, HOUR, MASKS, PRIV};

const SELF: usize = 15;
/// boss_seat_hour's npcs entry (five slots of 25 columns: alive 0, dx 3, dy 4) and the tile head's masks
const NPCS: usize = 74;
const NC: usize = 25;
const TILE: usize = 48;

/// safespot.rs's plan without the walk: the seat's heads from the row's self entry and the masks' offsets; with `stack`,
/// [stack_act]'s walk and target.
fn plan(row: &[f32], m: &[i8], k: usize, stack: bool) -> [i32; 12] {
    let s = |c: usize| row[SELF + c] as f64;
    let ok = |off: usize, i: usize| m[off + i] == 1;
    let mut a = [0i32; 12];
    if s(19) == 0.0 && ok(9, 3) {
        a[2] = 3;
    }
    if s(20) == 0.0 && ok(14, 1) {
        a[3] = 1;
    }
    let hp = s(0) / s(1);
    if hp < 0.55 && ok(26, 1) {
        a[5] = if hp < 0.35 && ok(26, 3) { 3 } else { 1 };
    }
    let wants = [(4, s(2) * 99.0 < 25.0), (5, hp < 0.35 && !ok(26, 1)), (6, s(24) < 0.0 || s(25) < 0.0), (1, true), (2, true), (3, true)];
    a[4] = wants.iter().find(|&&(i, w)| w && ok(17, i)).map_or(0, |&(i, _)| i as i32);
    if ok(3, 1) {
        (a[0], a[1]) = (if ok(0, 2) { 2 } else { 1 }, 1);
    } else if let Some(t) = [2, 3, 4].into_iter().find(|&t| ok(3, t)) {
        (a[0], a[1]) = (1, t as i32);
    }
    if k % 40 == 39 && ok(42, 1) {
        a[8] = 1;
    }
    if stack {
        stack_act(row, m, &mut a);
    }
    a
}

/// KernelEpisodeGoldenTest.stackAct: with Supreme up and the player more than a tile off his 3 x 3, a step toward the tile
/// north of its middle; there, the barrage at the king with the most kings within a tile of its south-west tile (what a
/// cast hits), else Supreme.
fn stack_act(row: &[f32], m: &[i8], a: &mut [i32; 12]) {
    let me = ((row[SELF + 29] * 16.0).round() as i32, (row[SELF + 30] * 16.0).round() as i32);
    let kings: Vec<Option<(i32, i32)>> = (0..3)
        .map(|j| (row[NPCS + j * NC] > 0.5).then(|| (me.0 + (row[NPCS + j * NC + 3] * 16.0).round() as i32, me.1 + (row[NPCS + j * NC + 4] * 16.0).round() as i32)))
        .collect();
    let mut best = (0, 0);
    for (j, x) in kings.iter().enumerate() {
        let Some(x) = x else { continue };
        let n = kings.iter().filter(|y| y.map_or(false, |y| (x.0 - y.0).abs() <= 1 && (x.1 - y.1).abs() <= 1)).count();
        if n > best.0 {
            best = (n, j);
        }
    }
    let mut first = if best.0 >= 2 { best.1 + 1 } else { 1 };
    if let Some(sup) = kings[1] {
        let off = [0, me.0 - (sup.0 + 2), sup.0 - me.0, me.1 - (sup.1 + 2), sup.1 - me.1].into_iter().max().unwrap();
        if off > 1 {
            let g = (sup.0 + 1, sup.1 + 3);
            let mut step = (i32::MAX, 0);
            for (i, &(dx, dy)) in COMPASS.iter().enumerate() {
                if m[TILE + i + 1] != 1 {
                    continue;
                }
                let (rx, ry) = (g.0 - me.0 - dx, g.1 - me.1 - dy);
                let r = rx.abs().max(ry.abs()) * 10 + rx.abs() + ry.abs();
                if r < step.0 {
                    step = (r, i as i32 + 1);
                }
            }
            if step.1 > 0 {
                (a[0], a[1], a[10]) = (0, 0, step.1);
                return;
            }
        }
        if best.0 < 2 {
            first = 2;
        }
    }
    if m[3 + first] == 1 {
        (a[0], a[1]) = (if first == 1 && m[2] == 1 { 2 } else { 1 }, first as i32);
    }
}

/// `players` hours of `steps` ticks each at the Kings in `kit`'s tier (0 their own), the stacking plan or not: damage
/// taken, kills, deaths, and the casts by how many kings each hit.
fn play(kit: i32, stack: bool, players: i64, steps: usize) -> ([i64; 3], [u64; 10]) {
    let b = BOSSES.iter().position(|&x| x == "dks").unwrap();
    let legs = Some(Legs { inbound: 1500, out: 32, bank: 27, death: 72, kits: 3, spares: 1 });
    let mut cfg = Cfg { mode: HOUR, legs, bosses: 1 << b, league: false, kit, rune_saving: 0.9, tiles: stack, ..Cfg::default() };
    cfg.fight.attack_speed = 2.0;
    let (mut sum, mut casts) = ([0i64; 3], [0u64; 10]);
    for i in 0..players {
        let mut ep = Episode::new(20261206, i, cfg);
        let (mut row, mut mask) = (vec![0f32; ep.obs_width() + PRIV], [0i8; MASKS]);
        ep.restart(&mut row, &mut mask);
        let mut last = ep.f().casts();
        for k in 0..steps {
            let o = ep.step(&plan(&row, &mask, k, stack), &mut row, &mut mask);
            // a fight's tally starts over with a new fight
            let now = ep.f().casts();
            let fresh = now.iter().sum::<u32>() < last.iter().sum::<u32>();
            for j in 0..10 {
                casts[j] += if fresh { now[j] } else { now[j] - last[j] } as u64;
            }
            last = now;
            sum[0] += o.info[1] as i64;
            sum[1] += o.info[2] as i64;
            sum[2] += o.info[3] as i64;
            if o.terminated || o.truncated {
                ep.restart(&mut row, &mut mask);
                last = ep.f().casts();
            }
        }
    }
    (sum, casts)
}

#[test]
#[ignore]
fn the_barrage_kit_against_the_melee_kit_at_the_kings() {
    let (players, steps) = (64, 6000);
    // each player's steps are a tick each: `players` hours of 6,000 ticks (a 600 ms hour)
    for (name, kit, stack) in [("melee", 0, false), ("barrage", 3, false), ("barrage, stacking", 3, true)] {
        let (s, c) = play(kit, stack, players, steps);
        let n: u64 = c.iter().sum();
        let kings: u64 = c.iter().enumerate().map(|(j, &x)| j as u64 * x).sum();
        let per = |x: i64| x as f64 / players as f64;
        eprintln!("R30 {name} at the Kings, {players} x {steps} ticks, an hour each: taken {:.0}, kills {:.2}, deaths {:.2}; casts {n}, kings a cast {:.3}, \
                   by kings {:?}", per(s[0]), per(s[1]), per(s[2]), kings as f64 / n.max(1) as f64, &c[1..4]);
    }
}
