//! The TzHaar Fight Pit against the engine (tests/golden/pit.txt and pit_data.txt, written and held by the server's
//! KernelPitGoldenTest): forced-roll rounds tick for tick. KERNEL_FULL=<pit_full.txt> (the regen's uncommitted file of
//! whole rows) names the columns that part.

use rs_kernel::duel::{Cfg, Fight, Fighter, Out};
use rs_kernel::pit::{self, MASKS, ROW};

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
fn every_spawn_area_is_ground_to_stand_on() {
    let g = pit::ground();
    for (x0, w, y0, h) in [(2384, 29, 5133, 4), (2410, 4, 5140, 18), (2392, 11, 5141, 26), (2383, 3, 5141, 15), (2392, 12, 5145, 20)] {
        let open = (x0..x0 + w).flat_map(|x| (y0..y0 + h).map(move |y| (x, y))).filter(|&(x, y)| g.clip(x, y) & 0x100 == 0).count();
        assert!(open > 0, "spawn area at {x0},{y0}");
    }
}

#[test]
fn the_rounds_ticks_are_the_engines() {
    let text = golden("pit.txt");
    let mut lines = text.lines().peekable();
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let mut at_full = 0;
    while let Some(head) = lines.next() {
        let head: Vec<&str> = head.split_whitespace().collect();
        let field = |k: &str| head[head.iter().position(|&x| x == k).unwrap() + 1];
        let (round, n, steps): (usize, usize, usize) = (field("round").parse().unwrap(), field("players").parse().unwrap(), field("steps").parse().unwrap());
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
        f.pit_reset(&mut rows, &mut masks, &mut outs);
        for i in 0..n {
            (f.p[i].restore, f.p[i].spec_restore) = (counters[i][0], counters[i][1]);
        }
        // each seat's place among the world's players (the I line's third number): who ticks first, who strikes first on one tile
        for i in 0..n {
            f.p[i].index = counters[i][2] as u16;
        }
        let upto: usize = std::env::var("PIT_UPTO").ok().map_or(steps, |s| s.split(',').nth(round).unwrap().parse().unwrap()).min(steps); // PIT_UPTO=a,b,c: each round's steps replayed
        for step in 0..=steps {
            let want: Vec<Vec<&str>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().collect()).collect();
            if step > upto {
                continue;
            }
            if step > 0 {
                if want[0][2] == "-" {
                    f.pit_restart(&mut rows, &mut masks, &mut outs);
                } else {
                    let acts: Vec<i32> = (0..n).flat_map(|i| want[i][2].split(',').map(|x| x.parse::<i32>().unwrap()).collect::<Vec<_>>()).collect();
                    f.pit_step(&acts, &mut rows, &mut masks, &mut outs);
                }
            }
            if let Ok(t) = std::env::var("PIT_TRACE") {
                let v: Vec<usize> = t.split(',').map(|x| x.parse().unwrap()).collect();
                if round == v[0] && (v[1]..=v[2]).contains(&step) {
                    for (k, p) in f.p.iter().enumerate() {
                        eprintln!("trace r{round} s{step} t{} seat {k}: at {},{} q {} moving {} running {} victim {} target {} foe {} next {} cstyle {} timeout {} chase_prev {:?} chase_int {:?} current {} spec {} spell {} frozen {} {}",
                            f.tick, p.x, p.y, p.qlen, p.moving, p.running, p.victim, p.target, p.foe, p.next_attack, p.cstyle, p.timeout, p.chase_prev, p.chase_interact, p.current, p.spec_on, p.spell, p.frozen, p.frozen_at);
                    }
                }
            }
            let mut parted = String::new();
            for a in 0..n {
                let (w, o, p) = (&want[a], &outs[a], &f.p[a]);
                let g = f.pit.as_deref().unwrap();
                let mask: String = masks[a * MASKS..(a + 1) * MASKS].iter().map(|m| m.to_string()).collect();
                let victim = if p.attacking() { p.target as i32 } else { -1 };
                let got = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | focus {} victim {} in {} | {}", o.reward, o.terminated, o.truncated, o.info[0], o.info[1],
                    p.hp, p.prayer_points, p.spec_energy, p.run_energy, p.x, p.y, p.weapon(), p.foe, victim, g.in_round[a] as i32, mask);
                let expect = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | focus {} victim {} in {} | {}", w[3].parse::<f64>().unwrap(), w[4], w[5], w[6], w[7],
                    w[8], w[9].parse::<f64>().unwrap(), w[10], w[11].parse::<f64>().unwrap(), w[12], w[13], w[14], w[15], w[16], w[17], w[19]);
                let row = &rows[a * ROW..(a + 1) * ROW];
                let lay: Vec<f32> = p.inv.iter().chain(p.equip.iter()).flat_map(|s| if s.n > 0 { [s.id as f32, s.n as f32] } else { [0.0, 0.0] }).collect();
                if got != expect || fnv(row) != w[18] || fnv(&lay) != w[20] {
                    let mut cols = String::new();
                    if let Some(full) = &full {
                        for (c, (x, y)) in row.iter().zip(&full[at_full + step * n + a]).enumerate() {
                            if x != y {
                                cols += &format!(" [{c}] {x} != {y}");
                            }
                        }
                    }
                    let q = &f.p[p.foe as usize];
                    let inc: Vec<_> = q.incoming[..q.nincoming].iter().map(|s| (s.by, s.tick, s.lands, s.damage)).collect();
                    let log: Vec<_> = p.log[..p.nlog.min(6)].iter().map(|s| (s.tick, s.style, s.lands, s.damage)).collect();
                    let hits: Vec<_> = f.hits.iter().filter(|h| h.live).map(|h| (h.by, h.to, h.delay, h.passed, h.est[0])).collect();
                    parted += &format!("  log {log:?}\n  hits {hits:?}\n");
                    parted += &format!("pit.txt round {round} step {step} seat {a} (tick {}):\n  kernel {got}\n  engine {expect}\n  row {} (engine {}){cols}\n  slots {} (engine {})\n  dying {:?} place {:?} over {}\n  focus's incoming {inc:?}\n",
                        f.tick, fnv(row), w[18], fnv(&lay), w[20], &g.dying[..n], &g.place[..n], g.over);
                }
            }
            assert!(parted.is_empty(), "{parted}");
        }
        at_full += (steps + 1) * n;
    }
}
