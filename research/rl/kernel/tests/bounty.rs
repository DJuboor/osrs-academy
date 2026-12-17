//! Bounty Hunter against the engine (tests/golden/bounty.txt and bounty_data.txt, written and held by the server's
//! KernelBountyGoldenTest): the craters' brackets and portals, and forced-roll episodes tick for tick.
//! KERNEL_FULL=<bounty_full.txt> (the regen's uncommitted file of whole rows) names the columns that part.

use rs_kernel::bounty::{self, MASKS, ROW};
use rs_kernel::duel::{Cfg, Fight, Out};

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
fn the_craters_are_the_engines() {
    let mut portals = [0; 3];
    for line in golden("bounty_data.txt").lines() {
        let t: Vec<&str> = line.split_whitespace().collect();
        match t[0] {
            "C" => assert_eq!(bounty::crater(t[1].parse().unwrap()), t[2].parse::<u8>().unwrap(), "{line}"),
            "portal" => portals[["low", "mid", "high"].iter().position(|&c| c == t[1]).unwrap()] += 1,
            _ => {}
        }
    }
    assert_eq!(portals, [30, 30, 30]);
    // every entry point is a tile to stand on, and each crater's ground is walled from the next
    let g = bounty::ground();
    for c in bounty::CRATERS {
        for e in bounty::ENTRIES {
            assert_eq!(g.clip(c.1 .0 + e.0, c.1 .1 + e.1) & 0x100, 0, "entry {e:?} of crater {c:?}");
            assert_eq!(bounty::zone_of((c.1 .0 + e.0, c.1 .1 + e.1)), bounty::CRATERS.iter().position(|x| x.1 == c.1).unwrap() as i8);
        }
    }
    assert_eq!(bounty::zone_of(bounty::LOBBY), -1);
    assert_eq!(bounty::zone_of(bounty::SPAWN), -1);
}

#[test]
fn the_episodes_ticks_are_the_engines() {
    let text = golden("bounty.txt");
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
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let upto: usize = std::env::var("BOUNTY_STEPS").ok().map_or(steps, |s| s.parse().unwrap());
    let mut rows = vec![0f32; n * ROW];
    let mut masks = vec![0i8; n * MASKS];
    let mut outs = vec![Out::default(); n];
    for (k, f) in fights.iter_mut().enumerate() {
        f.bounty_reset(&mut rows[2 * k * ROW..(2 * k + 2) * ROW], &mut masks[2 * k * MASKS..(2 * k + 2) * MASKS], &mut outs[2 * k..2 * k + 2]);
        for i in 0..2 {
            f.p[i].restore = counters[2 * k + i][0];
            f.p[i].spec_restore = counters[2 * k + i][1];
        }
        // each side's place among the world's players (the I line's third number): on one tile the lower attacks and ticks first
        if counters[2 * k].len() > 2 {
            f.low = (counters[2 * k + 1][2] < counters[2 * k][2]) as usize;
        }
    }
    for step in 0..=upto {
        let want: Vec<Vec<&str>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().collect()).collect();
        if step > 0 {
            for (k, f) in fights.iter_mut().enumerate() {
                let (r, m, o) = (&mut rows[2 * k * ROW..(2 * k + 2) * ROW], &mut masks[2 * k * MASKS..(2 * k + 2) * MASKS], &mut outs[2 * k..2 * k + 2]);
                if want[2 * k][2] == "-" {
                    f.bounty_restart(r, m, o);
                } else {
                    let acts: Vec<Vec<i32>> = (0..2).map(|i| want[2 * k + i][2].split(',').map(|x| x.parse().unwrap()).collect()).collect();
                    f.bounty_step([&acts[0], &acts[1]], r, m, o);
                }
            }
        }
        let mut parted = String::new();
        for a in 0..n {
            let (w, f, o) = (&want[a], &fights[a / 2], &outs[a]);
            let p = &f.p[a % 2];
            let g = f.bounty.as_deref().unwrap();
            let s = &g.s[a % 2];
            let pen = |v: i32| if s.zone >= 0 { (v - f.tick).max(0) } else { 0 };
            let mask: String = masks[a * MASKS..(a + 1) * MASKS].iter().map(|m| m.to_string()).collect();
            let got = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | {},{},{} | {}", o.reward, o.terminated, o.truncated, o.info[0], o.info[1],
                p.hp, p.prayer_points, p.spec_energy, p.run_energy, p.x, p.y, p.weapon(), pen(s.joined), pen(s.pickup), pen(s.exit), mask);
            let expect = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | {} | {}", w[3].parse::<f64>().unwrap(), w[4], w[5], w[6], w[7],
                w[8], w[9].parse::<f64>().unwrap(), w[10], w[11].parse::<f64>().unwrap(), w[12], w[13], w[14], w[15], w[17]);
            let row = &rows[a * ROW..(a + 1) * ROW];
            // where each item lies, inventory then worn (DeathTask's kept item breaks ties by slot)
            let lay: Vec<f32> = p.inv.iter().chain(p.equip.iter()).flat_map(|s| if s.n > 0 { [s.id as f32, s.n as f32] } else { [0.0, 0.0] }).collect();
            let slots = w.get(18).map_or(true, |&h| fnv(&lay) == h);
            if got != expect || fnv(row) != w[16] || !slots {
                parted += &format!("  slots {} (engine {})\n  inv {:?}\n  worn {:?}\n", fnv(&lay), w.get(18).unwrap_or(&"-"),
                    p.inv.iter().map(|s| (s.id, s.n)).collect::<Vec<_>>(), p.equip.iter().map(|s| (s.id, s.n)).collect::<Vec<_>>());
                let mut cols = String::new();
                if let Some(full) = &full {
                    for (c, (x, y)) in row.iter().zip(&full[step * n + a]).enumerate() {
                        if x != y {
                            cols += &format!(" [{c}] {x} != {y}");
                        }
                    }
                }
                parted += &format!("bounty.txt step {step} agent {a} (pair {} side {}, tick {}):\n  kernel {got}\n  engine {expect}\n  row {} (engine {}){cols}\n  crater {} zone {} victim {} exited {} dying {} target {} hunter {}\n",
                    a / 2, a % 2, f.tick, fnv(row), w[16], g.crater, s.zone, g.victim, g.exited, s.dying, s.target, s.hunter);
            }
        }
        assert!(parted.is_empty(), "{parted}");
    }
}

#[test]
fn the_runs_pay_prices_the_exit_and_scales_a_death() {
    // Given pairs on the run's pay at the league's prices: each pair's side 0 fights (attacks, closes in, eats, Protect
    // Item); its side 1 fights too in odd pairs, and in even pairs makes for the portal and leaves
    let cfg = Cfg { attack_speed: 1.0, league: true, bounty_run_pay: true, ..Cfg::default() };
    let pairs = 48;
    let mut fights: Vec<Fight> = (0..pairs).map(|k| Fight::new(11, k as i64, [-1, -1], cfg)).collect();
    let (mut rows, mut outs) = (vec![0f32; 2 * ROW], vec![Out::default(); 2]);
    let mut masks = vec![vec![0i8; 2 * MASKS]; pairs];
    let mut done = vec![false; pairs];
    for (k, f) in fights.iter_mut().enumerate() {
        f.bounty_reset(&mut rows, &mut masks[k], &mut outs);
    }
    let open = |m: &[i8], at: usize, j: usize| m[at + j] != 0;
    let (mut exits, mut deaths) = (0, 0);
    for step in 0..2500usize {
        for (k, f) in fights.iter_mut().enumerate() {
            if done[k] {
                f.bounty_restart(&mut rows, &mut masks[k], &mut outs);
                done[k] = false;
                continue;
            }
            let mut acts = [[0i32; 9]; 2];
            for i in 0..2 {
                let (m, a) = (&masks[k][i * MASKS..(i + 1) * MASKS], &mut acts[i]);
                if i == 1 && k % 2 == 0 {
                    (a[7], a[8]) = (10, open(m, 41, 1) as i32);
                    continue;
                }
                a[0] = (1..4).rev().find(|&j| open(m, 0, j)).unwrap_or(0) as i32;
                if a[0] == 3 {
                    a[1] = (1..6).find(|&j| open(m, 4, j)).unwrap_or(0) as i32;
                }
                if a[0] == 1 {
                    a[2] = (1..3).find(|&j| open(m, 10, j)).unwrap_or(0) as i32;
                }
                a[4] = (step % 7 == 0 && open(m, 20, 1)) as i32;
                a[7] = if step % 3 == 0 && open(m, 29, 9) { 9 } else { 0 };
                a[8] = if open(m, 41, 2) { 2 } else { 0 };
            }
            f.bounty_step([&acts[0], &acts[1]], &mut rows, &mut masks[k], &mut outs);
            done[k] = outs[0].terminated || outs[0].truncated;
            // Then every step's pay is the run's: an exit -1 to the leaver and 0 to the side left, a death -(1 + the share
            // of its carried value lost) and the killer as much won, nothing else
            for i in 0..2 {
                let (o, q) = (&outs[i], &outs[1 - i]);
                if o.info[4] > 0.0 {
                    exits += 1;
                    assert_eq!((o.reward, q.reward), (-1.0, 0.0), "pair {k} step {step}: an exit");
                    assert!(q.info[14] > 0.0);
                } else if o.info[3] > 0.0 {
                    deaths += 1;
                    assert!((-2.0..=-1.0).contains(&o.reward) && q.reward == -o.reward, "pair {k} step {step}: a death {} {}", o.reward, q.reward);
                    assert!(q.info[2] > 0.0 && o.info[5] > 0.0);
                } else if o.info[2] == 0.0 && o.info[14] == 0.0 {
                    assert_eq!(o.reward, 0.0, "pair {k} step {step}: no end, no pay");
                }
            }
        }
    }
    assert!(exits > 10 && deaths > 10, "exits {exits} deaths {deaths}");
}

/// Every item a kit may hold (byok's, which `byok.refused` lets through) has a value in the craters and the Wilderness, on
/// the test world and the league's: a death that meets one without ends the whole process.
#[test]
fn every_item_a_kit_may_hold_has_a_value_where_a_death_drops_it() {
    let items = include_str!("../../rs_rl/byok_items.json");
    let ids: Vec<i32> = items.lines().filter_map(|l| l.trim().strip_suffix("\": {")?.strip_prefix('"')?.parse().ok()).collect();
    assert!(ids.len() > 2000, "{} ids read", ids.len());
    let bare: Vec<i32> = ids.into_iter().filter(|&i| {
        std::panic::catch_unwind(|| for league in [false, true] {
            rs_kernel::duel::bounty::alch(i, league);
            rs_kernel::duel::wild::alch(i, league);
        }).is_err()
    }).collect();
    assert!(bare.is_empty(), "no value for {bare:?}");
}
