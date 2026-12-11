//! Stealing Creation's scripted side (src/duel/stealingcreation/scripted.rs, ScBrains' port): whole games of the live
//! world's bots in the kernel play as its bots play them: they gather and bank, make their kit in each of the three
//! styles and wear it, ring deposits with barriers, fight and score; every row they leave stays finite.

use rs_kernel::duel::{Cfg, Out};
use rs_kernel::stealingcreation::{self as sc, MASKS, ROW, TALLY};

struct Read {
    scores: Vec<(i32, i32)>,
    barriers: i32,
    kills: i32,
    deposited: i32,
    made: i32,
    picked: i32,
    /// seat-ticks wielding a melee weapon, a bow, a staff, nothing; seat-ticks a barrier stands
    styles: [i64; 4],
    standing: i64,
    seat_ticks: i64,
}

/// `games` games of `seats` for a game's clock, the seats `scripted` says the kernel plays and the rest standing still.
fn play(games: usize, seats: usize, scripted: impl Fn(usize) -> bool, seed: i64) -> Read {
    let n = games * seats;
    let mut k = sc::Kernel::new(games, seats, seed, &vec![-1; n], &vec![-2; n], Cfg { attack_speed: 1.0, ..Cfg::default() }, 0, 1);
    let flags: Vec<i8> = (0..n).map(|a| scripted(a % seats) as i8).collect();
    k.scripted(&flags);
    let (mut rows, mut masks, mut outs) = (vec![0f32; n * ROW], vec![0i8; n * MASKS], vec![Out::default(); n]);
    k.reset(&mut rows, &mut masks, &mut outs);
    let acts = vec![0i32; n * sc::HEADS.len()];
    let mut r = Read { scores: Vec::new(), barriers: 0, kills: 0, deposited: 0, made: 0, picked: 0, styles: [0; 4], standing: 0, seat_ticks: 0 };
    for _ in 0..sc::GAME_TICKS + 5 {
        k.step(&acts, &mut rows, &mut masks, &mut outs);
        assert!(rows.iter().all(|v| v.is_finite()), "a row went non-finite");
        for f in &k.fights {
            let Some(g) = f.sc.as_deref() else { continue };
            if !g.active {
                continue;
            }
            r.standing += g.rings.iter().filter(|x| x.bar.is_some()).count() as i64;
            for i in 0..g.n {
                let w = f.p[i].equip[3];
                let s = match sc::kind_of(w.id).filter(|_| w.n > 0).map(|x| x.0) {
                    Some(sc::SCIMITAR | sc::DAGGER | sc::WARHAMMER) => 0,
                    Some(sc::BOW) => 1,
                    Some(sc::STAFF) => 2,
                    _ => 3,
                };
                r.styles[s] += 1;
                r.seat_ticks += 1;
            }
        }
        if outs.iter().any(|o| o.terminated) {
            break;
        }
    }
    let w = TALLY.len() + 1;
    let mut tally = vec![0i32; n * w];
    k.tally(&mut tally);
    for a in 0..n {
        let t = &tally[a * w..(a + 1) * w];
        r.barriers += t[6];
        r.kills += t[3];
        r.deposited += t[1];
        r.made += t[2];
        r.picked += t[9];
    }
    for gk in 0..games {
        let (mut blue, mut red) = (0, 0);
        for a in 0..seats {
            let s = tally[(gk * seats + a) * w + 11];
            if a % 2 == 0 { blue += s } else { red += s }
        }
        r.scores.push((blue, red));
    }
    r
}

#[test]
fn scripted_games_play_as_the_live_bots_do() {
    let r = play(6, 10, |_| true, 7);
    let share = |x: i64| x as f64 / r.seat_ticks as f64;
    println!("scores {:?} barriers {} kills {} deposited {} made {} picked {} melee {:.3} bow {:.3} staff {:.3} bare {:.3} standing/tick {:.3}",
        r.scores, r.barriers, r.kills, r.deposited, r.made, r.picked, share(r.styles[0]), share(r.styles[1]), share(r.styles[2]), share(r.styles[3]),
        r.standing as f64 / (r.seat_ticks / 10) as f64);
    assert!(r.scores.iter().all(|&(b, x)| b > 0 && x > 0), "every team scores");
    assert!(r.deposited > 0 && r.made > 0, "clay banked and shaped");
    assert!(r.barriers > 0 && r.standing > 0, "the builders ring deposits");
    assert!(r.styles[..3].iter().all(|&s| s > 0), "every style's weapon worn");
    assert!(r.kills > 0, "the PKers kill");
}

#[test]
fn a_scripted_team_beats_a_team_that_stands_still() {
    // agent order alternates blue and red: odd agents are red
    let r = play(4, 10, |a| a % 2 == 1, 11);
    println!("scores {:?}", r.scores);
    assert!(r.scores.iter().all(|&(b, x)| x > b), "the bots outscore a still team");
}
