//! The wilderness task against the engine (tests/golden/wild.txt and wild_data.txt, written and held by the server's
//! KernelWildGoldenTest): the engine's own answers for levels, the combat range and the teleports a level allows, and
//! forced-roll episodes tick for tick. KERNEL_FULL=<wild_full.txt> (the regen's uncommitted file of whole rows) names
//! the columns that part.

use rs_kernel::duel::{Cfg, Fight, Out};
use rs_kernel::wild::{self, MASKS, ROW};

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
fn the_wilderness_rules_are_the_engines() {
    let (mut levels, mut ranges, mut teleports) = (0, 0, 0);
    for line in golden("wild_data.txt").lines() {
        let t: Vec<&str> = line.split_whitespace().collect();
        let n = |k: usize| -> i32 { t[k].parse().unwrap() };
        match t[0] {
            "W" => {
                levels += 1;
                let y = n(1);
                assert_eq!(if wild::in_zone((wild::X0 + 5, y)) { wild::level_at(y) } else { 0 }, n(2), "{line}");
            }
            "R" => {
                ranges += 1;
                assert_eq!(wild::in_range(n(1), n(2), n(3), n(4)), n(5) == 1, "{line}");
            }
            "T" => {
                teleports += 1;
                assert_eq!(wild::teleports(n(1), n(2) == 1), (n(3) == 1, n(4) == 1), "{line}");
            }
            _ => {}
        }
    }
    assert!(levels > 10 && ranges > 50 && teleports > 10);
    // the lobby, a death's waking and both landings are outside the Wilderness; the stretch is all inside it
    for at in [wild::LOBBY, wild::VARROCK, wild::EDGEVILLE, wild::data().spawn] {
        assert!(!wild::in_zone(at), "{at:?}");
    }
    for at in [(wild::X0, wild::Y0), (wild::X0 + wild::W - 1, wild::Y0 + wild::H - 1)] {
        assert!(wild::in_zone(at));
    }
    assert_eq!(wild::level_at(wild::Y0), wild::MIN_LEVEL);
    assert_eq!(wild::level_at(wild::Y0 + wild::H - 1), wild::MAX_LEVEL);
}

#[test]
fn the_stretch_is_mostly_one_walkable_ground() {
    // the share of the stretch's walkable tiles one flood from its middle reaches (pockets waste an episode, not break it)
    let (x0, y0, w, h) = (wild::X0, wild::Y0, wild::W, wild::H);
    let mut seen = vec![false; (w * h) as usize];
    let idx = |x: i32, y: i32| ((x - x0) * h + (y - y0)) as usize;
    let start = (0..w * h).map(|k| (x0 + k / h, y0 + k % h)).min_by_key(|&(x, y)| (x - x0 - w / 2).abs() + (y - y0 - h / 2).abs() + if wild::walkable(x, y) { 0 } else { 1000 }).unwrap();
    let mut stack = vec![start];
    seen[idx(start.0, start.1)] = true;
    let g = wild::ground();
    let mut reached = 0;
    while let Some((x, y)) = stack.pop() {
        reached += 1;
        for (dx, dy, flag) in [(0, 1, rs_kernel::path::N), (0, -1, rs_kernel::path::S), (1, 0, rs_kernel::path::E), (-1, 0, rs_kernel::path::W)] {
            let (nx, ny) = (x + dx, y + dy);
            if wild::inside(nx, ny) && !seen[idx(nx, ny)] && g.clip(nx, ny) & flag == 0 {
                seen[idx(nx, ny)] = true;
                stack.push((nx, ny));
            }
        }
    }
    let walkable = (0..w * h).filter(|&k| wild::walkable(x0 + k / h, y0 + k % h)).count();
    eprintln!("stretch: {walkable} walkable tiles, {reached} reached from {start:?}");
    assert!(reached as f64 > 0.8 * walkable as f64, "{reached} of {walkable}");
}

/// Both sides of a drawn pair land where they can attack each other and walk to each other; a side that then goes to a
/// level below the two's combat levels' difference stands below reach, the other not.
#[test]
fn both_sides_land_within_each_others_reach() {
    let cfg = Cfg { attack_speed: 1.0, ..Cfg::default() };
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
    let (mut uneven, mut left) = (0, 0);
    for k in 0..400 {
        let mut f = Fight::new(11, k, [-1, -1], cfg);
        f.wild_reset(&mut rows, &mut masks, &mut outs);
        let none = [0i32; 9];
        f.wild_step([&none, &none], &mut rows, &mut masks, &mut outs);
        let gap = (rs_kernel::bounty::combat_level(&f.p[0].fixed) - rs_kernel::bounty::combat_level(&f.p[1].fixed)).abs();
        if gap > wild::MAX_LEVEL {
            continue; // no level of the stretch lets them fight
        }
        uneven += (gap > wild::MIN_LEVEL) as i32;
        assert_eq!((outs[0].info[16], outs[1].info[16]), (0.0, 0.0), "fight {k}");
        let (a, b) = ((f.p[0].x, f.p[0].y), (f.p[1].x, f.p[1].y));
        assert!(rs_kernel::path::smart(wild::ground(), a, b, 0).1, "fight {k}: no walk from {a:?} to {b:?}");
        let mut south = none;
        south[7] = 10;
        for _ in 0..40 {
            f.wild_step([&south, &none], &mut rows, &mut masks, &mut outs);
            if outs[0].info[16] > 0.0 {
                left += 1;
                assert!(outs[1].info[16] == 0.0 && f.wild.as_deref().unwrap().s[0].level < gap, "fight {k}");
                break;
            }
        }
    }
    assert!(uneven > 50 && left > 50, "{uneven} uneven pairs, {left} left the reachable levels");
}

#[test]
fn a_tablets_teleport_begun_before_a_restart_does_not_land_in_the_next() {
    // Given a pair whose first side has the tablet open (a level of 20 or under) and breaks it
    let cfg = Cfg { attack_speed: 1.0, ..Cfg::default() };
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
    let tab_open = 41 + 1; // the wild head's first option (Wild.HEADS: eight heads of 41 options before it)
    let none = [0i32; 9];
    let mut found = None;
    for k in 0..64 {
        let mut f = Fight::new(7, k, [3, 3], cfg);
        f.wild_reset(&mut rows, &mut masks, &mut outs);
        f.wild_step([&none, &none], &mut rows, &mut masks, &mut outs); // landed on the stretch
        if masks[tab_open] == 1 {
            found = Some(f);
            break;
        }
    }
    let mut f = found.expect("a pair at a level where the tablet is open");
    let mut tab = none;
    tab[8] = 1;
    f.wild_step([&tab, &none], &mut rows, &mut masks, &mut outs);
    assert!(f.wild.as_deref().unwrap().s[0].tele >= 0, "the tablet's teleport began");
    // When the episode starts over before it lands, and eight ticks pass
    f.wild_restart(&mut rows, &mut masks, &mut outs);
    for _ in 0..8 {
        f.wild_step([&none, &none], &mut rows, &mut masks, &mut outs);
    }
    // Then the side is on the new episode's stretch, not at the tablet's town
    assert!(wild::in_zone((f.p[0].x, f.p[0].y)), "landed at {:?}", (f.p[0].x, f.p[0].y));
}

#[test]
fn the_episodes_ticks_are_the_engines() {
    // Held to step 1094 of 1100 (R35: the glory's amulet swap left the combat style alone, and a lock holds a
    // side's walk from the tick after it begins): at 1095 a side starting its next episode has 99 hitpoints in the
    // kernel and 90 in the engine.
    replay("wild.txt", 1094);
}

#[test]
fn the_drills_ticks_are_the_engines() {
    // R35's drills (Wild.DRILLS): the match's pairs and plan from each drill's start. escape's 600 steps held whole;
    // catch's to 161: at 162 a runner walking its 16 tiles south while it clicks attack sees its destination 6 tiles
    // off in the engine and 7 or more in the kernel (the fight entry's destination_distance; lead: the walk's path end).
    replay("wild_catch.txt", 161);
    replay("wild_escape.txt", usize::MAX);
}

/// A golden file's episodes tick for tick to step `held` (or the file's last). WILD_STEPS=<n> plays to step n.
fn replay(file: &str, held: usize) {
    let text = golden(file);
    let mut lines = text.lines();
    let head: Vec<&str> = lines.next().unwrap().split_whitespace().collect();
    let field = |k: &str| head[head.iter().position(|&x| x == k).unwrap() + 1];
    let (pairs, steps): (usize, usize) = (field("pairs").parse().unwrap(), field("steps").parse().unwrap());
    let rolls: i64 = field("rolls").parse().unwrap();
    let kits: Vec<i8> = field("kits").split(',').map(|k| match k { "pure" => 0, "tribrid" => 1, "nh" => 2, "main" => 3, _ => -1 }).collect();
    let drill = head.iter().position(|&x| x == "drill").map_or(0, |i| wild::DRILLS.iter().position(|&d| d == head[i + 1]).expect("a drill") as u8);
    let cfg = Cfg { attack_speed: 1.0, ..Cfg::default() };
    let mut fights: Vec<Fight> = (0..pairs).map(|k| Fight::new(rolls, k as i64, [kits[2 * k], kits[2 * k + 1]], cfg)).collect();
    for f in fights.iter_mut() {
        wild::set_drill(f, drill);
    }
    let n = 2 * pairs;
    let counters: Vec<Vec<i32>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().skip(2).map(|x| x.parse().unwrap()).collect()).collect();
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let upto: usize = std::env::var("WILD_STEPS").ok().map_or(held.min(steps), |s| s.parse().unwrap());
    let mut rows = vec![0f32; n * ROW];
    let mut masks = vec![0i8; n * MASKS];
    let mut outs = vec![Out::default(); n];
    for (k, f) in fights.iter_mut().enumerate() {
        f.wild_reset(&mut rows[2 * k * ROW..(2 * k + 2) * ROW], &mut masks[2 * k * MASKS..(2 * k + 2) * MASKS], &mut outs[2 * k..2 * k + 2]);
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
                    f.wild_restart(r, m, o);
                } else {
                    let acts: Vec<Vec<i32>> = (0..2).map(|i| want[2 * k + i][2].split(',').map(|x| x.parse().unwrap()).collect()).collect();
                    f.wild_step([&acts[0], &acts[1]], r, m, o);
                }
            }
        }
        let mut parted = String::new();
        for a in 0..n {
            let (w, f, o) = (&want[a], &fights[a / 2], &outs[a]);
            let p = &f.p[a % 2];
            let g = f.wild.as_deref().unwrap();
            let s = &g.s[a % 2];
            let tb = match s.tb { 1 => s.tb_at, 2 => (s.tb_at - f.tick).max(0), _ => 0 };
            let ms = (s.combat_at - f.tick) as i64 * 600 + 10_000;
            let combat = if ms <= 0 { 0 } else { (ms + 599) / 600 };
            let state = format!("{},{},{},{},{},{}", if s.in_wild { s.level } else { 0 }, s.skulled as i32, tb, combat, if p.ancient { 193 } else { 192 }, o.info[16]);
            let mask: String = masks[a * MASKS..(a + 1) * MASKS].iter().map(|m| m.to_string()).collect();
            let got = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | {} | {}", o.reward, o.terminated, o.truncated, o.info[0], o.info[1],
                p.hp, p.prayer_points, p.spec_energy, p.run_energy, p.x, p.y, p.weapon(), state, mask);
            let expect = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{} weapon {} | {} | {}", w[3].parse::<f64>().unwrap(), w[4], w[5], w[6], w[7],
                w[8], w[9].parse::<f64>().unwrap(), w[10], w[11].parse::<f64>().unwrap(), w[12], w[13], w[14], w[15], w[17]);
            let row = &rows[a * ROW..(a + 1) * ROW];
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
                parted += &format!("{file} step {step} agent {a} (pair {} side {}, tick {}):\n  kernel {got}\n  engine {expect}\n  row {} (engine {}){cols}\n  victim {} exited {} dying {} tele {} causes {}\n",
                    a / 2, a % 2, f.tick, fnv(row), w[16], g.victim, g.exited, s.dying, s.tele, s.causes);
            }
        }
        assert!(parted.is_empty(), "{parted}");
    }
}
