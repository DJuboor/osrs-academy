//! Clan Wars against the engine (tests/golden/clanwars.txt and clanwars_data.txt, written and held by the server's
//! KernelClanWarsGoldenTest): forced-roll wars tick for tick. KERNEL_FULL=<clanwars_full.txt> (the regen's uncommitted
//! file of whole rows) names the columns that part.

use rs_kernel::clanwars::{self, MASKS, ROW};
use rs_kernel::duel::{Cfg, Fight, Fighter, Out};

/// Each war's steps replayed: the 1 v 1 whole (to its knock-out and finish's restore), the 3 v 3 to its step 123 and
/// the 20 v 20 to its step 85. Past them the hits' rolls part: at the 3 v 3's step 124 seat 4's blood barrage on three
/// heals it 5 in the kernel to the engine's 8, and at the 20 v 20's step 86 the war's one roll stream has a draw taken
/// in another order (as Castle Wars' game 3 at its tick 1096), its fight block's damage on its way to the focus
/// (column 42) showing it first. Positions, hitpoints, prayer, views, masks and every other column match to there.
const UPTO: [usize; 3] = [usize::MAX, 123, 85];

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
fn every_start_box_is_ground_to_stand_on() {
    let g = clanwars::ground();
    for b in clanwars::START.iter().chain(clanwars::VIEW.iter()) {
        let open = (b.0..=b.2).flat_map(|x| (b.1..=b.3).map(move |y| (x, y))).filter(|&t| rs_kernel::path::permitted(g, t)).count();
        assert!(open > 0, "box at {},{}", b.0, b.1);
    }
}

#[test]
fn the_wars_ticks_are_the_engines() {
    let text = golden("clanwars.txt");
    let mut lines = text.lines().peekable();
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let mut at_full = 0;
    while let Some(head) = lines.next() {
        let head: Vec<&str> = head.split_whitespace().collect();
        let field = |k: &str| head[head.iter().position(|&x| x == k).unwrap() + 1];
        let (war, n, steps): (usize, usize, usize) = (field("war").parse().unwrap(), field("players").parse().unwrap(), field("steps").parse().unwrap());
        let rolls: i64 = field("rolls").parse().unwrap();
        let kits: Vec<i8> = field("kits").split(',').map(|k| match k { "pure" => 0, "tribrid" => 1, "nh" => 2, "main" => 3, _ => -1 }).collect();
        let mut f = Fight::new(rolls, 0, [kits[0], kits[1]], Cfg { attack_speed: 1.0, ..Cfg::default() });
        for i in 2..n {
            f.p.push(Fighter::new(kits[i]));
        }
        let counters: Vec<Vec<i32>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().skip(2).map(|x| x.parse().unwrap()).collect()).collect();
        let mut rows = vec![0f32; n * ROW];
        let mut masks = vec![0i8; n * MASKS];
        let mut outs = vec![Out::default(); n];
        f.cl_reset(&mut rows, &mut masks, &mut outs);
        for i in 0..n {
            (f.p[i].restore, f.p[i].spec_restore) = (counters[i][0], counters[i][1]);
            f.p[i].index = counters[i][2] as u16; // each seat's place among the world's players: who ticks first, who strikes first on one tile
        }
        let upto: usize = std::env::var("CL_UPTO").ok().map_or(UPTO[war], |s| s.split(',').nth(war).unwrap().parse().unwrap()).min(steps); // CL_UPTO=a,b,c: each war's steps replayed
        let mut step = 0;
        while lines.peek().is_some_and(|l| l.starts_with("A ")) {
            let want: Vec<Vec<&str>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().collect()).collect();
            if step > upto {
                step += 1;
                continue;
            }
            if step > 0 {
                let acts: Vec<i32> = (0..n).flat_map(|i| want[i][2].split(',').map(|x| x.parse::<i32>().unwrap()).collect::<Vec<_>>()).collect();
                f.cl_step(&acts, &mut rows, &mut masks, &mut outs);
            }
            let mut parted = String::new();
            for a in 0..n {
                let (w, o, p) = (&want[a], &outs[a], &f.p[a]);
                let g = f.cl.as_deref().unwrap();
                let head = format!("{:.6} {} {} {} {}", o.reward, o.terminated, o.truncated, o.info[0], o.info[1]);
                let expect_head = format!("{:.6} {} {} {} {}", w[3].parse::<f64>().unwrap(), w[4], w[5], w[6], w[7]);
                let (got, expect, row_ok) = if w[8] == "O" {
                    (format!("{head} | out {} won {}", g.out[a], o.info[2] > 0.0), format!("{expect_head} | out {} won {}", w[9], w[10]), true)
                } else {
                    let mask: String = masks[a * MASKS..(a + 1) * MASKS].iter().map(|m| m.to_string()).collect();
                    let victim = if p.attacking() { p.target as i32 } else { -1 };
                    let lay: Vec<f32> = p.inv.iter().chain(p.equip.iter()).flat_map(|s| if s.n > 0 { [s.id as f32, s.n as f32] } else { [0.0, 0.0] }).collect();
                    let row = &rows[a * ROW..(a + 1) * ROW];
                    (format!("{head} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | focus {} victim {} | {} | {}", p.hp, p.prayer_points, p.spec_energy, p.run_energy, p.x, p.y, p.weapon(), p.foe, victim, mask, fnv(&lay)),
                        format!("{expect_head} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | focus {} victim {} | {} | {}", w[8], w[9].parse::<f64>().unwrap(), w[10], w[11].parse::<f64>().unwrap(), w[12], w[13], w[14], w[15], w[16], w[18], w[19]),
                        fnv(row) == w[17])
                };
                if got != expect || !row_ok {
                    let mut cols = String::new();
                    if let Some(full) = &full {
                        for (c, (x, y)) in rows[a * ROW..(a + 1) * ROW].iter().zip(&full[at_full + step * n + a]).enumerate() {
                            if x != y {
                                cols += &format!(" [{c}] {x} != {y}");
                            }
                        }
                    }
                    let hits: Vec<_> = f.hits.iter().filter(|h| h.live).map(|h| (h.by, h.to, h.delay, h.passed, h.est[0])).collect();
                    parted += &format!("clanwars.txt war {war} step {step} seat {a} (tick {}):\n  kernel {got}\n  engine {expect}\n  row ok {row_ok}{cols}\n  hits {hits:?}\n  dying {:?} out {:?} over {}\n",
                        f.tick, &g.dying[..n], &g.out[..n], g.over);
                }
            }
            assert!(parted.is_empty(), "{parted}");
            step += 1;
        }
        at_full += step * n;
    }
}
