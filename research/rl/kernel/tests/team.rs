//! R42: the kernel's Kalphite King and Rise of the Six under BossFightsTest's scripted teams, held to the engine's own
//! fights (golden/team_outcomes.txt, KernelTeamGoldenTest) in distribution: each script's team wins as often and the
//! fights last about as long. Scripts: `p` plays, `i` ignores (Torva); the max team's `mp`, `mi` and `m-<skip>` (each
//! of BossFightsTest.SKIPS). `TEAM_N` seeds a script (default the engine's 40); `--nocapture` prints the table a balance
//! change is measured by.

use rs_kernel::pvm::Cfg;
use rs_kernel::team::{kalphite_king, rise_of_the_six, Outcome, Script};

/// The engine's rows of `boss` under `side`: their count, win rate and mean ticks.
fn engine(boss: &str, side: &str) -> (f64, f64, f64) {
    let rows: Vec<Vec<f64>> = include_str!("golden/team_outcomes.txt").lines().map(|l| l.split_whitespace().collect::<Vec<_>>())
        .filter(|t| t[0] == boss && t[1] == side).map(|t| t[3..].iter().map(|x| x.parse().unwrap()).collect()).collect();
    let n = rows.len() as f64;
    assert!(n > 0.0, "team_outcomes.txt has no {boss} {side} rows");
    (n, rows.iter().map(|r| r[0]).sum::<f64>() / n, rows.iter().map(|r| r[1]).sum::<f64>() / n)
}

fn held(boss: &str, skips: [&'static str; 3], fight: fn(i64, Script, Cfg) -> Outcome) {
    let n: i64 = std::env::var("TEAM_N").ok().and_then(|s| s.parse().ok()).unwrap_or(40);
    let mut sides = vec![("p".to_string(), Script::plays(true)), ("i".to_string(), Script::plays(false)),
        ("mp".to_string(), Script { plays: true, max: true, skip: None }), ("mi".to_string(), Script { plays: false, max: true, skip: None })];
    sides.extend(skips.map(|k| (format!("m-{k}"), Script { plays: true, max: true, skip: Some(k) })));
    for (side, s) in sides {
        let outs: Vec<_> = (1..=n).map(|seed| fight(seed, s, Cfg::default())).collect();
        let won = outs.iter().filter(|o| o.won).count() as f64 / n as f64;
        let ticks = outs.iter().map(|o| o.ticks as f64).sum::<f64>() / n as f64;
        let deaths = outs.iter().map(|o| o.deaths as f64).sum::<f64>() / n as f64;
        let supplied = outs.iter().filter(|o| o.won && o.sharks > 0).count() as f64 / n as f64;
        let (en, ew, et) = engine(boss, &side);
        println!("{boss} {side}: n {n} won {won:.4} (engine {ew:.3}) ticks {ticks:.0} (engine {et:.0}) deaths {deaths:.2}, won with sharks left {supplied:.4}");
        // a rate between the ends is two samples' noise apart: three standard errors of their difference, at least 0.1
        let p = (won * n as f64 + ew * en) / (n as f64 + en);
        let tol = (3.0 * (p * (1.0 - p) * (1.0 / n as f64 + 1.0 / en)).sqrt()).max(0.1);
        assert!((won - ew).abs() <= tol, "{boss} {side}: won {won} against the engine's {ew} (within {tol:.3})");
        assert!((ticks / et - 1.0).abs() <= 0.35, "{boss} {side}: {ticks} ticks against the engine's {et}");
    }
}

#[test]
fn the_kings_scripted_teams_end_as_the_engines_do() {
    held("kk", ["marks", "goo", "prayer"], kalphite_king);
}

#[test]
fn the_sixs_scripted_teams_end_as_the_engines_do() {
    held("six", ["floor", "spearbind", "split"], rise_of_the_six);
}

/// boss_team's seats in the kernel (seat.rs over kk.rs and six.rs): a team of four (and one alone) plays random
/// acts through many episodes of each fight: rows finite and the space's widths, a benched seat's heads shut, every
/// episode ending (a kill, a death, a leave or the fight's budget).
#[test]
fn team_seats_play_both_fights_through_their_episodes() {
    use rs_kernel::seat::{Cfg, Kernel, BOSSES, FIGHT, PRIV, TEAM_MASKS, TEAM_OBS};
    const SIZES: [usize; 12] = [3, 8, 5, 3, 9, 4, 5, 7, 4, 2, 9, 3];
    assert_eq!(SIZES.iter().sum::<usize>(), TEAM_MASKS);
    let mut s: u64 = 42;
    let mut draw = |n: usize| {
        s = s.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        (s >> 33) as usize % n
    };
    for b in 0..2 {
        for room in [4, 1] {
            let cfg = Cfg { mode: FIGHT, bosses: 1 << (BOSSES.len() + b), ..Cfg::default() };
            let mut k = Kernel::new(4, 7 + b as i64, cfg, 1);
            if room > 1 {
                k.rooms(room);
            }
            assert_eq!((k.row(), k.masks()), (TEAM_OBS + PRIV, TEAM_MASKS));
            let (mut rows, mut masks) = (vec![0f32; 4 * k.row()], vec![0i8; 4 * TEAM_MASKS]);
            let ends = std::sync::Mutex::new(0);
            k.reset_to(&mut rows, &mut masks, |_, _| {});
            let mut done = [false; 4];
            for _ in 0..4000 {
                let mut acts = vec![0i32; 4 * 12];
                for i in 0..4 {
                    let m = &masks[i * TEAM_MASKS..(i + 1) * TEAM_MASKS];
                    let mut off = 0;
                    for (h, &n) in SIZES.iter().enumerate() {
                        let open: Vec<usize> = (0..n).filter(|&j| m[off + j] == 1).collect();
                        assert!(m[off] == 1, "every head's first option is open");
                        acts[i * 12 + h] = open[draw(open.len())] as i32;
                        off += n;
                    }
                    // mostly at the boss: attack slot 1, no leave
                    if draw(3) > 0 {
                        acts[i * 12 + 9] = 0;
                        if m[4] == 1 {
                            (acts[i * 12], acts[i * 12 + 1]) = (1, 1);
                        }
                    }
                    if done[i] {
                        acts[i * 12] = -1;
                    }
                }
                let out = std::sync::Mutex::new([false; 4]);
                k.step_to(&acts, &mut rows, &mut masks, |i, o| {
                    if o.terminated || o.truncated {
                        out.lock().unwrap()[i] = true;
                        *ends.lock().unwrap() += 1;
                    }
                });
                done = *out.lock().unwrap();
                assert!(rows.iter().all(|x| x.is_finite()), "{} room {room}: a row not finite", rs_kernel::seat::boss_name(BOSSES.len() + b));
            }
            assert!(*ends.lock().unwrap() > 0, "{} room {room}: no episode ended", rs_kernel::seat::boss_name(BOSSES.len() + b));
        }
    }
}

/// Boss.struck: the King's hits go out by hand (BossHits.strike, outside the combat pulse), and each still counts in its
/// player's prayer correctness and damage split by source, and lands on the player's swings on their way, a special.
#[test]
fn the_kings_hand_rolled_hits_count_as_his_swings() {
    use rs_kernel::kk;
    use rs_kernel::path::Walker;
    use rs_kernel::pvm::Fight;
    let mut f = Fight::new(&kk::LAIR, 7, 0, Cfg::default());
    f.party(4);
    f.focus(0);
    f.begin();
    kk::begin(&mut f);
    for i in 0..4 {
        f.focus(i);
        if i > 0 {
            f.fixture();
        }
        kk::join(&mut f, i);
        f.p.w = Walker::new(kk::ARRIVE.0 + i as i32 % 2, kk::ARRIVE.1 + i as i32 / 2);
        f.p.teleport = None;
    }
    let (mut weighed, mut by_king, mut specials) = (0.0, 0, 0);
    for _ in 0..400 {
        f.world_tick();
        for i in 0..4 {
            f.focus(i);
            specials += f.inc[..f.ninc].iter().filter(|s| s.special).count();
        }
    }
    for i in 0..4 {
        f.focus(i);
        weighed += f.prayed[2];
        by_king += f.taken_by[0];
    }
    assert!(weighed > 0.0, "no hit of the King's weighed in any seat's prayer correctness");
    assert!(by_king > 0, "no damage taken by the King's source");
    assert!(specials > 0, "none of his hits on its way to a seat");
}

/// RangeSwingHandler's and MagicSwingHandler's canSwing, no NPC definition here setting a combat distance: a magic NPC
/// (Ahrim, the King's marauders) casts from 10 tiles of the player, a ranged one (Karil) shoots from 7.
#[test]
fn the_team_fights_far_attackers_reach_as_the_engines_handlers() {
    use rs_kernel::path::Walker;
    use rs_kernel::pvm::{Fight, Lair, Mob};
    use rs_kernel::{kk, six};
    fn reach(f: &mut Fight, lair: &dyn Lair, k: usize) -> i32 {
        let s = f.mobs[k].size >> 1;
        let c = (f.mobs[k].w.at().0 + s, f.mobs[k].w.at().1 + s);
        f.mobs[k].c.victim = 0;
        let mut most = 0;
        for (dx, dy) in [(1, 0), (-1, 0), (0, 1), (0, -1)] {
            for d in 1..=14 {
                f.p.w = Walker::new(c.0 + dx * d, c.1 + dy * d);
                if lair.can_swing(f, k) == 1 {
                    most = most.max(d - s);
                }
            }
        }
        most
    }
    let mut f = Fight::new(&six::LAIR, 1, 0, Cfg::default());
    f.party(1);
    f.focus(0);
    f.begin();
    six::begin(&mut f);
    six::join(&mut f, 0);
    for (id, want) in [(six::AHRIM, 10), (six::KARIL, 7)] {
        let k = (0..f.n).find(|&k| f.mobs[k].id == id).unwrap();
        assert_eq!(reach(&mut f, &six::LAIR, k), want, "{} reaches", six::SOURCES[(id - six::AHRIM) as usize]);
    }
    let mut f = Fight::new(&kk::LAIR, 1, 0, Cfg::default());
    f.party(1);
    f.focus(0);
    f.begin();
    kk::begin(&mut f);
    kk::join(&mut f, 0);
    f.add(Mob::new(kk::MARAUDER, (kk::ARRIVE.0, kk::ARRIVE.1 + 4), None));
    let k = f.n - 1;
    assert_eq!(reach(&mut f, &kk::LAIR, k), 10, "a marauder reaches");
}

/// RiseOfTheSix.Fight.tick: every tick a brother no one has swung at for 10 s of game clock (NPC.inCombat) takes the
/// nearest player on his side, though he is fighting another; CombatPulse.attack's switch keeps his attack timer. One
/// swung at within it keeps his victim. A player in his death is still the fight's (targetFor keeps him): the brother
/// turns on him, his pulse ends on the dead victim when it next runs, and the fight turns him on him again: no swing
/// while the dying player is nearest.
#[test]
fn a_brother_out_of_combat_turns_on_the_nearest_player_his_timer_kept() {
    use rs_kernel::path::Walker;
    use rs_kernel::pvm::Fight;
    use rs_kernel::six;
    /// A tick on from the second player put beside a brother fighting the first: the fight, the brother and the next
    /// attack he had.
    fn after(swung_at_now: bool, dying: bool) -> (Fight, usize, i32) {
        let mut f = Fight::new(&six::LAIR, 3, 0, Cfg::default());
        f.party(2);
        f.focus(0);
        f.begin();
        six::begin(&mut f);
        for i in 0..2 {
            f.focus(i);
            if i > 0 {
                f.fixture();
            }
            six::join(&mut f, i);
        }
        f.world_tick();
        let (k, at) = six::alive(&f)
            .into_iter()
            .filter(|&k| f.mobs[k].c.running && f.mobs[k].vp == 0)
            .find_map(|k| {
                let (x, y) = f.mobs[k].w.at();
                let side = six::west_of((x, y));
                [(-1, 0), (0, -1), (0, 1), (1, 0)].into_iter().map(|(dx, dy)| (x + dx * 2, y + dy * 2)).find(|&t| six::west_of(t) == side).map(|t| (k, t))
            })
            .expect("a brother on the first player");
        f.focus(1);
        f.p.w = Walker::new(at.0, at.1);
        f.p.teleport = None;
        f.p.dead = dying;
        f.focus(0);
        let next = f.tick + 3;
        f.mobs[k].c.next_attack = next;
        f.mobs[k].swung_at = if swung_at_now { f.tick } else { -100 };
        f.world_tick();
        (f, k, next)
    }
    let (f, k, was) = after(false, false);
    assert_eq!((f.mobs[k].vp, f.mobs[k].c.running), (1, true), "a brother out of combat takes the player beside him");
    assert_eq!(f.mobs[k].c.next_attack, was, "the switch keeps his attack timer");
    let (f, k, _) = after(true, false);
    assert_eq!(f.mobs[k].vp, 0, "a brother swung at keeps his victim");
    let (mut f, k, was) = after(false, true);
    assert_eq!(f.mobs[k].vp, 1, "a brother out of combat turns on a dying player beside him");
    for _ in 0..5 {
        f.world_tick();
    }
    assert_eq!((f.mobs[k].vp, f.mobs[k].c.next_attack), (1, was), "no swing while the dying player is nearest");
}
