//! Fist of Guthix against the engine (tests/golden/fog.txt, fog_shape.txt and fog_data.txt, written and held by the
//! server's KernelFogGoldenTest): the game's numbers and landing tiles, and forced-roll matches tick for tick. KERNEL_FULL=<fog_full.txt>
//! (the regen's uncommitted file of whole rows) names the columns that part.

use rs_kernel::data::HP;
use rs_kernel::duel::{Cfg, Fight, Out};
use rs_kernel::fog::{self, Phase, MASKS, ROW};

fn golden(name: &str) -> String {
    std::fs::read_to_string(format!("{}/tests/golden/{name}", env!("CARGO_MANIFEST_DIR"))).unwrap()
}

fn fnv(row: &[f32]) -> String {
    let mut h: u64 = 0xcbf29ce484222325;
    for x in row {
        for b in x.to_bits().to_le_bytes() {
            h = (h ^ b as u64).wrapping_mul(0x100000001b3);
        }
    }
    format!("{h:x}")
}

#[test]
fn the_games_numbers_are_the_engines() {
    for line in golden("fog_data.txt").lines() {
        let t: Vec<&str> = line.split_whitespace().collect();
        let n = |k: usize| -> i32 { t[k].parse().unwrap() };
        match t[0] {
            "P" => {
                let p = fog::packet(n(1));
                assert_eq!((p, fog::drain(p), fog::hurt(p)), (n(2), t[3].parse::<f64>().unwrap(), n(4)), "{line}");
            }
            "S" => assert_eq!(fog::start_beside((n(1), n(2))), (n(3), n(4)), "{line}"),
            "N" => assert_eq!(fog::free_near((n(1), n(2)), n(3)), (n(4), n(5)), "{line}"),
            _ => {}
        }
    }
}

/// A round both sides stand still in, the hunted with no stone, runs its full time: nobody's waiting ends it early.
#[test]
fn a_round_stood_out_runs_its_full_time() {
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
    let mut f = Fight::new(3, 0, [3, 3], Cfg { attack_speed: 1.0, ..Cfg::default() });
    f.fog_reset(&mut rows, &mut masks, &mut outs);
    let (none, mut played) = ([0i32; 6], 0);
    while f.fog.as_deref().unwrap().round == 1 {
        f.fog_step([&none, &none], &mut rows, &mut masks, &mut outs);
        played += (f.fog.as_deref().unwrap().phase == Phase::Playing) as i32;
        assert!(played <= fog::ROUND_TICKS);
    }
    assert!(played >= fog::ROUND_TICKS - 1, "{played} ticks");
}

#[test]
fn the_matches_ticks_are_the_engines() {
    let text = golden("fog.txt");
    let mut lines = text.lines();
    let head: Vec<&str> = lines.next().unwrap().split_whitespace().collect();
    let field = |k: &str| head[head.iter().position(|&x| x == k).unwrap() + 1];
    let (pairs, steps): (usize, usize) = (field("pairs").parse().unwrap(), field("steps").parse().unwrap());
    let rolls: i64 = field("rolls").parse().unwrap();
    let kits: Vec<i8> = field("kits").split(',').map(|k| match k { "pure" => 0, "tribrid" => 1, "nh" => 2, "main" => 3, _ => -1 }).collect();
    let cfg = Cfg { attack_speed: 1.0, ..Cfg::default() };
    let mut fights: Vec<Fight> = (0..pairs).map(|k| Fight::new(rolls, k as i64, [kits[2 * k], kits[2 * k + 1]], cfg)).collect();
    let n = 2 * pairs;
    let counters: Vec<Vec<i32>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().skip(2).map(|x| x.parse().unwrap()).collect()).collect();
    let shape: std::collections::HashMap<(usize, usize), f32> = golden("fog_shape.txt").lines().map(|l| {
        let t: Vec<&str> = l.split_whitespace().collect();
        ((t[0].parse().unwrap(), t[1].parse().unwrap()), t[2].parse::<f64>().unwrap() as f32)
    }).collect();
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let mut rows = vec![0f32; n * ROW];
    let mut masks = vec![0i8; n * MASKS];
    let mut outs = vec![Out::default(); n];
    for (k, f) in fights.iter_mut().enumerate() {
        f.fog_reset(&mut rows[2 * k * ROW..(2 * k + 2) * ROW], &mut masks[2 * k * MASKS..(2 * k + 2) * MASKS], &mut outs[2 * k..2 * k + 2]);
        for i in 0..2 {
            f.p[i].restore = counters[2 * k + i][0];
            f.p[i].spec_restore = counters[2 * k + i][1];
        }
        // each side's place among the world's players (the I line's third number): on one tile the lower attacks and ticks first
        if counters[2 * k].len() > 2 {
            f.low = (counters[2 * k + 1][2] < counters[2 * k][2]) as usize;
        }
    }
    for step in 0..=steps {
        let want: Vec<Vec<&str>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().collect()).collect();
        if step > 0 {
            for (k, f) in fights.iter_mut().enumerate() {
                let (r, m, o) = (&mut rows[2 * k * ROW..(2 * k + 2) * ROW], &mut masks[2 * k * MASKS..(2 * k + 2) * MASKS], &mut outs[2 * k..2 * k + 2]);
                if want[2 * k][2] == "-" {
                    f.fog_restart(r, m, o);
                } else {
                    let acts: Vec<Vec<i32>> = (0..2).map(|i| want[2 * k + i][2].split(',').map(|x| x.parse().unwrap()).collect()).collect();
                    f.fog_step([&acts[0], &acts[1]], r, m, o);
                }
            }
        }
        let mut parted = String::new();
        for a in 0..n {
            let (w, f, o) = (&want[a], &fights[a / 2], &outs[a]);
            let p = &f.p[a % 2];
            let g = f.fog.as_deref().unwrap();
            let game = if g.phase == Phase::Over { "-".to_string() } else { format!("{},{},{},{}", g.phase as i32, g.round, g.ticks, g.charges[a % 2]) };
            let mask: String = masks[a * MASKS..(a + 1) * MASKS].iter().map(|m| m.to_string()).collect();
            let got = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | {} | {}", o.reward, o.terminated, o.truncated, o.info[0], o.info[1],
                p.hp, p.prayer_points, p.spec_energy, p.run_energy, p.x, p.y, p.weapon(), game, mask);
            let expect = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | {} | {}", w[3].parse::<f64>().unwrap(), w[4], w[5], w[6], w[7],
                w[8], w[9].parse::<f64>().unwrap(), w[10], w[11].parse::<f64>().unwrap(), w[12], w[13], w[14], w[15], w[17]);
            let protected = shape.get(&(step, a)).copied().unwrap_or(0.0);
            if o.info[6] != protected {
                parted += &format!("fog_shape.txt step {step} agent {a}: kernel {} engine {protected}\n", o.info[6]);
            }
            let row = &rows[a * ROW..(a + 1) * ROW];
            if got != expect || fnv(row) != w[16] {
                let mut cols = String::new();
                if let Some(full) = &full {
                    for (c, (x, y)) in row.iter().zip(&full[step * n + a]).enumerate() {
                        if x != y {
                            cols += &format!(" [{c}] {x} != {y}");
                        }
                    }
                }
                parted += &format!("fog.txt step {step} agent {a} (pair {} side {}, tick {}):\n  kernel {got}\n  engine {expect}\n  row {} (engine {}){cols}\n  max hp {} hits {:?} bandages {} shield {:?} dying {:?}\n", a / 2, a % 2, f.tick, fnv(row), w[16], p.fixed[HP], &p.hits[..p.nhits], p.count(fog::BANDAGES), g.shield, g.dying);
                parted += &format!("  next_attack {} swing {:?} spec {}\n", p.next_attack, p.swing, p.spec_on);
            }
        }
        assert!(parted.is_empty(), "{parted}");
    }
}

#[test]
fn a_swing_at_a_side_pays_its_protected_column_by_its_overhead() {
    // Given tribrid pairs, the hunter ranging the hunted, the hunted under protect from missiles (right) or magic (wrong)
    for (overhead, sign) in [(2, 1.0f32), (1, -1.0)] {
        for k in 0..4 {
            let mut f = Fight::new(11, k, [1, 1], Cfg { attack_speed: 1.0, ..Cfg::default() });
            let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
            f.fog_reset(&mut rows, &mut masks, &mut outs);
            let null = [0i32; 6];
            while f.fog.as_deref().unwrap().phase != Phase::Playing {
                f.fog_step([&null, &null], &mut rows, &mut masks, &mut outs);
            }
            let h = f.fog.as_deref().unwrap().hunted;
            let mut swings = 0;
            for _ in 0..300 {
                if swings == 3 {
                    break;
                }
                let hunter = if masks[(1 - h) * MASKS + 2] == 1 { [2, 0, 0, 0, 0, 0] } else { [0, 0, 0, 0, 9, 0] };
                let hunted = [0, 0, 0, overhead, 9, 0];
                let mut acts = [&null[..]; 2];
                (acts[h], acts[1 - h]) = (&hunted, &hunter);
                let before = f.p[1 - h].nlog;
                // When a step's tick sends the hunter's swing out
                f.fog_step(acts, &mut rows, &mut masks, &mut outs);
                // Then the hunted's protected column is its speed / 5, + under the right overhead and - under the wrong one
                if f.p[1 - h].nlog > before {
                    let sw = f.p[1 - h].log[0];
                    assert_eq!(sw.style, 1, "pair {k}");
                    assert_eq!(outs[h].info[6], sign * sw.speed as f32 / 5.0, "pair {k} overhead {overhead} prayer {}", sw.prayer);
                    swings += 1;
                } else {
                    assert_eq!(outs[h].info[6], 0.0, "pair {k}");
                }
                assert_eq!((outs[h].info[7], outs[h].info[8], outs[h].info[9], outs[h].info[10]), (0.0, 0.0, 0.0, 0.0));
            }
            assert_eq!(swings, 3, "pair {k} overhead {overhead}");
        }
    }
}

#[test]
fn the_drills_start_the_hunted_nearer_its_charges() {
    // Given matches from each drill (the stone worn, in hand, beside a dispenser), every act null
    for drill in 1..=3u8 {
        let cfg = Cfg { attack_speed: 1.0, fog_drill: drill, ..Cfg::default() };
        for k in 0..8 {
            let mut f = Fight::new(11, k, [-1, -1], cfg);
            let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
            f.fog_reset(&mut rows, &mut masks, &mut outs);
            let null = [0i32; 6];
            // When the countdown is over
            while f.fog.as_deref().unwrap().phase != Phase::Playing {
                f.fog_step([&null, &null], &mut rows, &mut masks, &mut outs);
            }
            // Then the hunted starts as its drill says, and only the hunted
            let h = f.fog.as_deref().unwrap().hunted;
            let (p, at) = (&f.p[h], (f.p[h].x, f.p[h].y));
            let near = fog::DISPENSERS.iter().map(|d| (d.0 - at.0).abs().max((d.1 - at.1).abs())).min().unwrap();
            match drill {
                1 => assert!(fog::stone_worn(p), "drill 1 pair {k}"),
                2 => assert!(fog::stone_carried(p) && !fog::stone_worn(p), "drill 2 pair {k}"),
                _ => assert!(near <= 1 && masks[h * MASKS + 31] == 1 && !fog::stone_carried(p), "drill 3 pair {k}: {at:?} {near}"),
            }
            assert!(!fog::stone_worn(&f.p[1 - h]) && !fog::stone_carried(&f.p[1 - h]));
            // and the worn stone pays its packets with nothing else done
            if drill == 1 {
                for _ in 0..10 {
                    f.fog_step([&null, &null], &mut rows, &mut masks, &mut outs);
                }
                assert!(f.fog.as_deref().unwrap().charges[h] > 0, "pair {k}");
            }
        }
    }
}
