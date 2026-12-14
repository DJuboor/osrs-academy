//! Stealing Creation against the engine (tests/golden/stealingcreation.txt, sc_arena.txt and sc_data.txt, written and
//! held by the server's KernelStealingCreationGoldenTest): the arenas as the kernel builds them from the catalogue, and
//! forced-roll games tick for tick. KERNEL_FULL=<sc_full.txt> (the regen's uncommitted file of whole rows) names the
//! columns that part.

use rs_kernel::duel::{Cfg, Fight, Fighter, Out};
use rs_kernel::stealingcreation::{self as sc, MASKS, ROW};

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

/// Each game's steps replayed (all of them where a game holds whole).
const UPTO: [usize; 11] = [usize::MAX; 11];

#[test]
fn the_role_kits_are_the_engines() {
    // sc_data.txt's rolekit lines (platform.rl.Sc.ROLES' kits: combat levels in duel.rs's order, then Sc.SKILLS') against
    // duel.rs's kits of the same names and the role table's skills
    let mut n = 0;
    for line in golden("sc_data.txt").lines().filter(|l| l.starts_with("rolekit ")) {
        let w: Vec<&str> = line.split_whitespace().collect();
        let id = rs_kernel::duel::kit_id(w[1]);
        assert!(id >= 0, "{} is no kernel kit", w[1]);
        let stats: Vec<i32> = w[2].split(',').map(|x| x.parse().unwrap()).collect();
        assert_eq!(rs_kernel::duel::kit(id as u8).stats.to_vec(), stats, "{}", w[1]);
        let k = sc::roles().roles.iter().position(|r| r.kit == id).unwrap();
        let skills: Vec<i32> = w[3].split(',').map(|x| x.parse().unwrap()).collect();
        assert_eq!(sc::role_skills()[k].to_vec(), skills, "{}", w[1]);
        n += 1;
    }
    assert_eq!(n, sc::ROLE_COLS);
    assert_eq!(sc::roles().roles.len(), sc::ROLE_COLS);
}

struct Head {
    game: usize,
    n: usize,
    steps: usize,
    rolls: i64,
    ticks: i32,
    base: (i32, i32),
    tick_ms: i32,
}

fn head(line: &str) -> Head {
    let t: Vec<&str> = line.split_whitespace().collect();
    let field = |k: &str| t[t.iter().position(|&x| x == k).unwrap() + 1];
    let base_at = t.iter().position(|&x| x == "base").unwrap();
    Head { game: field("game").parse().unwrap(), n: field("players").parse().unwrap(), steps: field("steps").parse().unwrap(), rolls: field("rolls").parse().unwrap(),
        ticks: field("ticks").parse().unwrap(), base: (t[base_at + 1].parse().unwrap(), t[base_at + 2].parse().unwrap()), tick_ms: field("tickms").parse().unwrap() }
}

/// The P line: each cell's template piece (tx * 8 + ty), x major.
fn plan_of(line: &str) -> Vec<u8> {
    line.split_whitespace().skip(1).map(|c| { let (a, b) = c.split_once(',').unwrap(); a.parse::<u8>().unwrap() * 8 + b.parse::<u8>().unwrap() }).collect()
}

/// The engine's arenas (sc_arena.txt): each game's ground and scenery as built.
fn arenas() -> Vec<(Vec<(i32, i32, i32, i32, i32)>, Vec<String>)> {
    let mut out: Vec<(Vec<(i32, i32, i32, i32, i32)>, Vec<String>)> = Vec::new();
    for line in golden("sc_arena.txt").lines() {
        let t: Vec<&str> = line.split_whitespace().collect();
        match t[0] {
            "arena" => out.push((Vec::new(), Vec::new())),
            "g" => {
                let n = |k: usize| -> i32 { t[k].parse().unwrap() };
                out.last_mut().unwrap().0.push((n(1), n(2), n(3), u32::from_str_radix(t[4], 16).unwrap() as i32, u32::from_str_radix(t[5], 16).unwrap() as i32));
            }
            "o" => out.last_mut().unwrap().1.push(line.to_string()),
            _ => {}
        }
    }
    out
}

#[test]
fn the_kernels_arenas_are_the_engines() {
    let text = golden("stealingcreation.txt");
    let arenas = arenas();
    let mut k = 0;
    for line in text.lines() {
        if line.starts_with("sc game") {
            let h = head(line);
            let plan_line = text.lines().skip_while(|l| *l != line).nth(1).unwrap();
            let g = sc::Game::build(h.n, plan_of(plan_line), h.base, [[99; sc::NSKILLS]; sc::MAX], h.ticks, h.tick_ms);
            let (ground, _) = &arenas[k];
            let side = ((g.size as i32 * 8 + 63) / 64 * 64).max(128); // the reserved area's whole regions, two by two at least
            let mut want = vec![(0i32, 0i32); (side * side) as usize];
            for &(x, y0, y1, c, p) in ground.iter().filter(|g| g.0 < side) {
                for y in y0..=y1.min(side - 1) {
                    want[(x * side + y) as usize] = (c, p);
                }
            }
            let mut parted = Vec::new();
            for x in 0..side {
                for y in 0..side {
                    let got = (g.ground.clip(x, y), g.ground.pclip(x, y));
                    if got != want[(x * side + y) as usize] {
                        parted.push(format!("({x},{y}) kernel {:x},{:x} engine {:x},{:x}", got.0, got.1, want[(x * side + y) as usize].0, want[(x * side + y) as usize].1));
                    }
                }
            }
            assert!(parted.is_empty(), "game {} arena: {} tiles part, first {:?}", h.game, parted.len(), &parted[..parted.len().min(12)]);
            k += 1;
        }
    }
    assert!(k > 0);
}

#[test]
fn the_games_ticks_are_the_engines() {
    // SC_GOLDEN=<file> (the server test's -Dsc.many games): replays that file instead, each game to its first parting, and
    // names every game that parts
    let scan = std::env::var("SC_GOLDEN").ok();
    let text = scan.as_ref().map_or_else(|| golden("stealingcreation.txt"), |p| std::fs::read_to_string(p).unwrap());
    let mut fails: Vec<String> = Vec::new();
    let mut lines = text.lines().peekable();
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let mut at_full = 0;
    // a game headed "restart" is the last one's players' next game, started by a step of null acts (sc_restart)
    let mut last: Option<(Fight, bool)> = None;
    while let Some(hl) = lines.next() {
        let h = head(hl);
        let plan = plan_of(lines.next().unwrap());
        let n = h.n;
        assert_eq!(plan.len(), sc::size_for(n) * sc::size_for(n), "game {}: the arena's size", h.game);
        let restart = hl.split_whitespace().any(|x| x == "restart");
        let mut rows = vec![0f32; n * ROW];
        let mut masks = vec![0i8; n * MASKS];
        let mut outs = vec![Out::default(); n];
        let (mut f, mut parted_at) = if restart {
            let (mut f, parted) = last.take().unwrap();
            if !parted {
                f.sc_restart(h.base, h.ticks, h.tick_ms, &mut rows, &mut masks, &mut outs);
                assert_eq!(f.sc.as_deref().unwrap().plan, plan, "game {}: the kernel drew another arena", h.game);
            }
            (f, parted)
        } else {
            let mut f = Fight::new(h.rolls, 0, [-1, -1], Cfg { attack_speed: 1.0, ..Cfg::default() });
            for _ in 2..n {
                f.p.push(Fighter::new(-1));
            }
            // each I line: the restore counters, the seat's index, its skills' levels (Sc.SKILLS' order)
            let seat_lines: Vec<Vec<String>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().map(String::from).collect()).collect();
            let ids: Vec<Vec<i32>> = seat_lines.iter().map(|w| w[2..5].iter().map(|x| x.parse().unwrap()).collect()).collect();
            let levels: Vec<Vec<i32>> = seat_lines.iter().map(|w| w[5].split(',').map(|x| x.parse().unwrap()).collect()).collect();
            for i in 0..n {
                f.p[i].index = ids[i][2] as u16;
            }
            // R21: the header's roles, each seat's
            let t: Vec<&str> = hl.split_whitespace().collect();
            if let Some(k) = t.iter().position(|&x| x == "roles") {
                let rs: Vec<i8> = t[k + 1].split(',').map(|r| sc::roles().index(r).map_or(-1, |x| x as i8)).collect();
                f.sc_roles(&rs, false, 0);
            }
            f.sc_reset(h.base, h.ticks, h.tick_ms, &mut rows, &mut masks, &mut outs);
            assert_eq!(f.sc.as_deref().unwrap().plan, plan, "game {}: the kernel drew another arena", h.game);
            for i in 0..n {
                assert_eq!(f.sc.as_deref().unwrap().levels[i].to_vec(), levels[i], "game {} seat {i}: the skills' levels", h.game);
            }
            // the restore counters as the world's logins left them, after the reset's ticks (the I line's)
            for i in 0..n {
                (f.p[i].restore, f.p[i].spec_restore) = (ids[i][0], ids[i][1]);
            }
            (f, false)
        };
        let upto: usize = std::env::var("SC_UPTO").ok().and_then(|s| s.split(',').nth(h.game).map(|x| x.parse().unwrap())).unwrap_or(UPTO.get(h.game).copied().unwrap_or(usize::MAX)).min(h.steps);
        let mut step = 0;
        loop {
            let Some(gl) = lines.peek().copied() else { break };
            if !gl.starts_with("G ") {
                break;
            }
            lines.next();
            let want: Vec<Vec<&str>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().collect()).collect();
            if step > upto || parted_at {
                step += 1;
                continue;
            }
            if step > 0 {
                let acts: Vec<i32> = (0..n).flat_map(|i| want[i][2].split(',').map(|x| x.parse::<i32>().unwrap()).collect::<Vec<_>>()).collect();
                f.sc_step(&acts, &mut rows, &mut masks, &mut outs);
            }
            let g = f.sc.as_deref().unwrap();
            let gw: Vec<&str> = gl.split_whitespace().collect();
            let mut stock: Vec<f32> = Vec::new();
            for d in &g.deps {
                stock.extend([d.x as f32, d.y as f32, d.stock as f32]);
            }
            let mut items: Vec<&sc::Gi> = g.items.iter().filter(|it| f.tick < it.decay).collect();
            items.sort_by_key(|it| (it.x, it.y, it.id));
            let ground: String = if items.is_empty() { "-".into() } else { items.iter().map(|it| format!("{}:{}@{},{}", it.id, it.n, it.x, it.y)).collect::<Vec<_>>().join(";") };
            let want_ground: String = if gw[4] == "-" { "-".into() } else { gw[4].split(';').map(|s| s.rsplit_once(':').unwrap().0).collect::<Vec<_>>().join(";") };
            let want_ground = if want_ground.is_empty() { "-".to_string() } else { want_ground };
            let mut parted = String::new();
            let rolls_at = gw.iter().position(|&x| x == "R").unwrap();
            // each seat's clay familiar: seat, hitpoints, tile, its load, the seat it attacks
            let fams: Vec<String> = (0..n).filter(|&s| g.fams[s].on).map(|s| {
                let q = &f.p[n + s];
                let v = if q.attacking() && (q.target as usize) < n { q.target as i32 } else { -1 };
                format!("{s}:{}@{},{}:{}:{v}", q.hp, q.x, q.y, g.fams[s].load.iter().filter(|x| x.n > 0).count())
            }).collect();
            let fams = if fams.is_empty() { "-".to_string() } else { fams.join(";") };
            let want_fams = gw.iter().position(|&x| x == "F").map_or("-", |k| gw[k + 1]);
            let got_g = format!("{} {} {} | {} | rolls {} {} {} | fams {fams}", g.ticks_left, g.active, fnv(&stock), ground, f.r.s, f.m.s, f.t.s);
            let want_g = format!("{} {} {} | {} | rolls {} {} {} | fams {want_fams}", gw[1], gw[2], gw[3], want_ground, gw[rolls_at + 1], gw[rolls_at + 2], gw[rolls_at + 3]);
            if got_g != want_g {
                parted += &format!("stealingcreation.txt game {} step {step} (tick {}): the game\n  kernel {got_g}\n  engine {want_g}\n", h.game, f.tick);
            }
            for a in 0..n {
                let (w, o, p) = (&want[a], &outs[a], &f.p[a]);
                let mask: String = masks[a * MASKS..(a + 1) * MASKS].iter().map(|m| m.to_string()).collect();
                let victim = if p.attacking() && (p.target as usize) < n { p.target as i32 } else { -1 }; // a familiar is no seat

                let got = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} run {:.6} at {},{} weapon {} | focus {} victim {} score {} | {}", o.reward, o.terminated, o.truncated, o.info[0], o.info[1],
                    p.hp, p.prayer_points, p.run_energy, p.x, p.y, p.weapon(), p.foe, victim, g.scores[a], mask);
                let expect = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} run {:.6} at {},{} weapon {} | focus {} victim {} score {} | {}", w[3].parse::<f64>().unwrap(), w[4], w[5], w[6], w[7],
                    w[8], w[9].parse::<f64>().unwrap(), w[10].parse::<f64>().unwrap(), w[11], w[12], w[13], w[14], w[15], w[16], w[18]);
                let row = &rows[a * ROW..(a + 1) * ROW];
                let lay: Vec<f32> = p.inv.iter().chain(p.equip.iter()).flat_map(|s| if s.n > 0 { [s.id as f32, s.n as f32] } else { [0.0, 0.0] }).collect();
                if got != expect || fnv(row) != w[17] || fnv(&lay) != w[19] {
                    let mut cols = String::new();
                    if let Some(full) = &full {
                        for (c, (x, y)) in row.iter().zip(&full[at_full + step * n + a]).enumerate() {
                            if x != y {
                                cols += &format!(" [{c}] {x} != {y}");
                            }
                        }
                    }
                    let log: Vec<_> = p.log[..p.nlog.min(8)].iter().map(|s| (s.tick, s.style, s.lands, s.roll, s.damage, s.max)).collect();
                    parted += &format!("  seat {a} swings {log:?} style {}/{} bonus {:?}\n", p.style, p.bonus_type, &p.bonus[..]);
                    parted += &format!("stealingcreation.txt game {} step {step} seat {a} (tick {}):\n  kernel {got}\n  engine {expect}\n  row {} (engine {}){cols}\n  slots {} (engine {}) inv {:?}\n  dying {:?} gather {:?} current {} q {} walk_on {} pass {:?}\n",
                        h.game, f.tick, fnv(row), w[17], fnv(&lay), w[19], p.inv.iter().filter(|s| s.n > 0).map(|s| (s.id, s.n)).collect::<Vec<_>>(), &g.dying[..n], g.gather[a], p.current, p.qlen, p.walk_on, g.pass[a]);
                }
            }
            if !parted.is_empty() {
                assert!(scan.is_some(), "{parted}");
                fails.push(parted);
                parted_at = true;
            }
            step += 1;
        }
        at_full += step * n;
        last = Some((f, parted_at));
    }
    assert!(fails.is_empty(), "{} games part:\n{}", fails.len(), fails.join("\n"));
}

#[test]
fn a_games_time_left_reads_its_ticks_on_a_world_of_any_clock() {
    // the row's time_left (Sc.GLOBAL's tenth column): a game of 2,000 ticks starts at its whole twenty minutes on a 100 ms
    // world as on a 600 ms one, as the engine's row reads it (Sc.gameSeconds)
    let read = |tick_ms: i32| {
        let n = 4;
        let mut f = Fight::new(7, 0, [-1, -1], Cfg { attack_speed: 1.0, ..Cfg::default() });
        for _ in 2..n {
            f.p.push(Fighter::new(-1));
        }
        let (mut rows, mut masks, mut outs) = (vec![0f32; n * ROW], vec![0i8; n * MASKS], vec![Out::default(); n]);
        f.sc_reset(sc::BASE, 2000, tick_ms, &mut rows, &mut masks, &mut outs);
        rows[9]
    };
    assert_eq!(read(600), 1.0);
    assert_eq!(read(100), 1.0);
}
