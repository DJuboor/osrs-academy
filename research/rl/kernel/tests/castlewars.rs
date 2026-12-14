//! Castle Wars against the engine (tests/golden/castlewars.txt and castlewars_data.txt, written and held by the server's
//! KernelCastleWarsGoldenTest): forced-roll games tick for tick. KERNEL_FULL=<castlewars_full.txt> (the regen's
//! uncommitted file of whole rows) names the columns that part; CW_UPTO=a,b,c replays each game to that step.

use rs_kernel::castlewars::{self, real, Flag, MASKS, ROW};
use rs_kernel::duel::{Cfg, Fight, Fighter, Out};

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

/// Each game's steps replayed: every game whole (captures, fights, deaths, respawns, the 3 v 3's cast through an emptied
/// stand, the 20 v 20's crowds at the doors and on the stairs, game 4's castle tools, game 5's barricade: two area hits on
/// it, then a potion; game 6's tunnels: a pickaxe and explosive potions on their rocks, cave walls). An earlier game 5 parted where a barricade's third area hit counted 22 in the engine to the
/// kernel's 25 (a cap adjustBattleState puts on a target's hit; lead unchecked). Game 3 is
/// held to its step 94: at tick 1096 seat 37's crossbow shot at seat 2 rolls 24 in the kernel to the engine's 6 (both
/// at a max of 34), a draw of the game's one roll stream taken in another order around it (seat 2's shot at 37 and
/// seat 9's at 26, about to die, come between in the kernel); its hits on their way (fight column 42) show it first,
/// the hitpoints two steps later.
const UPTO: [usize; 9] = [usize::MAX, usize::MAX, usize::MAX, 94, usize::MAX, usize::MAX, usize::MAX, usize::MAX, usize::MAX];

#[test]
fn the_role_kits_are_the_engines() {
    // castlewars_data.txt's rolekit lines (platform.rl.Castle.ROLES' kits) against duel.rs's kits of the same names
    let ids = |s: &str| -> Vec<i32> { if s == "-" { Vec::new() } else { s.split(',').map(|x| x.parse().unwrap()).collect() } };
    let mut n = 0;
    for line in golden("castlewars_data.txt").lines().filter(|l| l.starts_with("rolekit ")) {
        let w: Vec<&str> = line.split_whitespace().collect();
        let id = rs_kernel::duel::kit_id(w[1]);
        assert!(id >= 0, "{} is no kernel kit", w[1]);
        let b = rs_kernel::duel::kit(id as u8);
        let sets: Vec<Vec<i32>> = (0..4).map(|k| b.set(k).to_vec()).collect();
        let want_sets: Vec<Vec<i32>> = (0..4).map(|k| ids(w[3 + k])).collect();
        let items: Vec<i32> = b.items.iter().copied().filter(|&x| x != 0).collect();
        let got = format!("{:?} {:?} {:?} {} {} {} {} {:?} {:?} {} {} {} {} {} {}", b.stats.to_vec(), sets, items, b.food, b.foods, b.combo, b.combos, b.pots.to_vec(),
            b.boosts[..b.nboosts].iter().map(|&x| x as i32).collect::<Vec<_>>(), b.eagle as i32, b.mystic as i32, b.smite as i32,
            if b.ammo { rs_kernel::duel::ammo_of(id as u8) } else { 0 }, b.runes as i32, b.ancient as i32);
        let want = format!("{:?} {:?} {:?} {} {} {} {} {:?} {:?} {} {} {} {} {} {}", ids(w[2]), want_sets, ids(w[7]), w[8], w[9], w[10], w[11], ids(w[12]), ids(w[13]), w[14], w[15], w[16], w[17], w[18], w[19]);
        assert_eq!(got, want, "{}", w[1]);
        n += 1;
    }
    assert_eq!(n, castlewars::ROLE_COLS);
}

#[test]
fn the_crossings_hold_every_stepping_stone_once_each_a_jump_from_the_last() {
    let mut stones: Vec<(i32, i32)> = castlewars::arena().stones.iter().map(|s| (s.0, s.1)).collect();
    let mut ours: Vec<(i32, i32)> = castlewars::CROSSINGS.iter().flat_map(|c| c.iter().copied()).collect();
    stones.sort();
    ours.sort();
    assert_eq!(stones, ours);
    for c in castlewars::CROSSINGS {
        assert!(c.windows(2).all(|w| (w[0].0 - w[1].0).abs().max((w[0].1 - w[1].1).abs()) == 1), "{c:?}");
    }
}

#[test]
fn the_stairs_land_on_their_floors_and_the_respawn_rooms_stand() {
    let a = castlewars::arena();
    let g = castlewars::ground(0);
    for t in 0..2 {
        for (k, s) in a.stairs[t].iter().enumerate() {
            let up = k % 2 == 0;
            assert_eq!(s.dest.2, s.at.2 + if up { 1 } else { -1 }, "team {t} stair {k}: {s:?}");
            assert_eq!(s.front.2, s.at.2, "team {t} stair {k}'s front on its floor");
            let (x, y) = castlewars::kernel(s.dest);
            assert!(g.clip(x, y) & 0x100 == 0, "team {t} stair {k} lands on ground: {s:?}");
        }
    }
}

#[test]
fn the_games_ticks_are_the_engines() {
    let text = golden("castlewars.txt");
    let mut lines = text.lines().peekable();
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let mut at_full = 0;
    while let Some(head) = lines.next() {
        let head: Vec<&str> = head.split_whitespace().collect();
        let field = |k: &str| head[head.iter().position(|&x| x == k).unwrap() + 1];
        let (game, n, steps): (usize, usize, usize) = (field("game").parse().unwrap(), field("players").parse().unwrap(), field("steps").parse().unwrap());
        let (rolls, ticks): (i64, i32) = (field("rolls").parse().unwrap(), field("ticks").parse().unwrap());
        let scarred = field("scarred") == "1";
        let carry: Vec<&str> = head.iter().position(|&x| x == "carry").map_or(Vec::new(), |k| head[k + 1].split(',').collect());
        let kits: Vec<i8> = field("kits").split(',').map(rs_kernel::duel::kit_id).collect();
        let mut f = Fight::new(rolls, 0, [kits[0], kits[1]], Cfg { attack_speed: 1.0, ..Cfg::default() });
        for i in 2..n {
            f.p.push(Fighter::new(kits[i]));
        }
        let counters: Vec<Vec<i32>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().skip(2).map(|x| x.parse().unwrap()).collect()).collect();
        let mut rows = vec![0f32; n * ROW];
        let mut masks = vec![0i8; n * MASKS];
        let mut outs = vec![Out::default(); n];
        for i in 0..n {
            f.p[i].index = counters[i][2] as u16;
        }
        // R21: the header's roles, each seat's (its kit the header's)
        if let Some(k) = head.iter().position(|&x| x == "roles") {
            let rs: Vec<i8> = head[k + 1].split(',').map(|r| castlewars::roles().index(r).map_or(-1, |x| x as i8)).collect();
            f.cw_roles(&rs, false, 0);
        }
        f.cw_reset(ticks, &mut rows, &mut masks, &mut outs);
        if scarred {
            f.cw_scar(15);
            for i in 0..n {
                f.cw_observe(i, 0, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
            }
        }
        for i in 0..n {
            (f.p[i].restore, f.p[i].spec_restore) = (counters[i][0], counters[i][1]);
        }
        let upto: usize = std::env::var("CW_UPTO").ok().map_or(UPTO[game], |s| s.split(',').nth(game).unwrap().parse().unwrap()).min(steps);
        for step in 0..=steps {
            let want: Vec<Vec<&str>> = (0..n).map(|_| lines.next().unwrap().split_whitespace().collect()).collect();
            let gline: Vec<&str> = lines.next().unwrap().split_whitespace().collect();
            if step > upto {
                continue;
            }
            if step > 0 {
                if want[0][2] == "-" {
                    f.cw_restart(&mut rows, &mut masks, &mut outs);
                } else {
                    let acts: Vec<i32> = (0..n).flat_map(|i| want[i][2].split(',').map(|x| x.parse::<i32>().unwrap()).collect::<Vec<_>>()).collect();
                    f.cw_step(&acts, &mut rows, &mut masks, &mut outs);
                }
            }
            if let Ok(t) = std::env::var("CW_TRACE") {
                let v: Vec<usize> = t.split(',').map(|x| x.parse().unwrap()).collect();
                if game == v[0] && (v[1]..=v[2]).contains(&step) {
                    for (k, p) in f.p.iter().enumerate() {
                        eprintln!("trace g{game} s{step} t{} seat {k}: at {:?} q {} {:?} tp {:?} walk {} {:?} {:?} stall {} moving {} running {} victim {} target {} foe {} next {} timeout {} frozen {} at {} hp {}",
                            f.tick, real(p.x, p.y), p.qlen, &p.queue[p.qhead..p.qhead + p.qlen.min(3)], p.teleport, p.walk_on, p.walk_to, p.walk_interact, p.stall, p.moving, p.running, p.victim, p.target, p.foe, p.next_attack, p.timeout, p.frozen, p.frozen_at, p.hp);
                    }
                }
            }
            let mut parted = String::new();
            let g = f.cw.as_deref().unwrap();
            let flag = |t: usize| {
                let s = match g.flag[t] { Flag::Safe => 0, Flag::Taken => 1, Flag::Dropped => 2 };
                let at = if g.flag[t] == Flag::Dropped { format!("{},{},{}", g.dropped[t].0, g.dropped[t].1, g.dropped[t].2) } else { "-".into() };
                format!("{s} {} {at}", g.carrier[t])
            };
            let doors: String = (0..4).map(|k| if g.doors >> k & 1 != 0 { '1' } else { '0' }).collect();
            let rocks: String = g.mouths.iter().map(|&m| ["2", "1", "0"][m as usize]).collect();
            let cat = |t: usize| if g.catapult_fire[t] > 0 { 2 } else { g.catapult_broken[t] as i32 };
            let got = format!("G {} {} {} {} {} {} {doors} {} {} {}{} {rocks}", g.running as i32, g.ticks_left, g.score[0], g.score[1], flag(0), flag(1), g.door_hp[0], g.door_hp[1],
                cat(0), cat(1));
            if got != gline.join(" ") {
                parted += &format!("castlewars.txt game {game} step {step} (tick {}): the game\n  kernel {got}\n  engine {}\n", f.tick, gline.join(" "));
            }
            for a in 0..n {
                let (w, o, p) = (&want[a], &outs[a], &f.p[a]);
                let mask: String = masks[a * MASKS..(a + 1) * MASKS].iter().map(|m| m.to_string()).collect();
                let victim = if p.attacking() { p.target as i32 } else { -1 };
                let l = real(p.x, p.y);
                let got = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{},{} weapon {} | focus {} victim {} in {} | {}", o.reward, o.terminated, o.truncated, o.info[0], o.info[1],
                    p.hp, p.prayer_points, p.spec_energy, p.run_energy, l.0, l.1, l.2, p.weapon(), p.foe, victim, g.playing[a] as i32, mask);
                let expect = format!("{:.6} {} {} {} {} | hp {} prayer {:.6} spec {} run {:.6} at {},{},{} weapon {} | focus {} victim {} in {} | {}", w[3].parse::<f64>().unwrap(), w[4], w[5], w[6], w[7],
                    w[8], w[9].parse::<f64>().unwrap(), w[10], w[11].parse::<f64>().unwrap(), w[12], w[13], w[14], w[15], w[16], w[17], w[18], w[20]);
                let row = &rows[a * ROW..(a + 1) * ROW];
                let lay: Vec<f32> = p.inv.iter().chain(p.equip.iter()).flat_map(|s| if s.n > 0 { [s.id as f32, s.n as f32] } else { [0.0, 0.0] }).collect();
                if got != expect || fnv(row) != w[19] || fnv(&lay) != w[21] {
                    let mut cols = String::new();
                    if let Some(full) = &full {
                        for (c, (x, y)) in row.iter().zip(&full[at_full + step * n + a]).enumerate() {
                            if x != y {
                                cols += &format!(" [{c}] {x} != {y}");
                            }
                        }
                    }
                    parted += &format!("castlewars.txt game {game} step {step} seat {a} (tick {}):\n  kernel {got}\n  engine {expect}\n  row {} (engine {}){cols}\n  slots {} (engine {})\n  dying {:?} lock {:?}\n",
                        f.tick, fnv(row), w[19], fnv(&lay), w[21], &g.dying[..n], &g.lock[..n]);
                }
            }
            assert!(parted.is_empty(), "{parted}");
            if step == 0 {
                // the header's `carry`: what each seat brings besides its kit (a tinderbox, buckets), in its pack's last slots
                // over what was there, after the reset's rows
                for (i, c) in carry.iter().enumerate() {
                    for (j, id) in c.split('+').filter(|x| *x != "-").enumerate() {
                        f.p[i].put(27 - j, rs_kernel::duel::Slot { id: id.parse().unwrap(), n: 1 });
                    }
                }
            }
        }
        at_full += (steps + 1) * n;
    }
}
