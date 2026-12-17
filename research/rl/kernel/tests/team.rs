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

/// content.boss.hitpoints: at twice 2009's attack speed the King and the brothers rise with twice their hitpoints, and the
/// whole kill the seat reads is theirs.
#[test]
fn the_bosses_hitpoints_answer_how_fast_the_team_attacks() {
    use rs_kernel::pvm::{Fight, Lair};
    use rs_kernel::{kk, six};
    for (speed, times) in [(1.0, 1), (2.0, 2)] {
        let cfg = Cfg { attack_speed: speed, ..Cfg::default() };
        let mut f = Fight::new(&kk::LAIR, 3, 0, cfg);
        f.begin();
        assert_eq!(kk::LAIR.stage().unwrap().left(&f, 0), times * kk::HITPOINTS, "before he rises");
        kk::begin(&mut f);
        let k = f.mobs[kk::king(&f)];
        assert_eq!((k.hp, k.max, kk::LAIR.stage().unwrap().whole(&f)), (times * 2600, times * 2600, times * 2600));
        let mut f = Fight::new(&six::LAIR, 3, 0, cfg);
        f.begin();
        six::begin(&mut f);
        assert!(six::alive(&f).iter().all(|&k| (f.mobs[k].hp, f.mobs[k].max) == (times * 500, times * 500)));
        assert_eq!(six::LAIR.stage().unwrap().whole(&f), times * 3000);
    }
}

/// boss_team's seats in the kernel (seat.rs over kk.rs and six.rs): a team of four (and one alone), each trip's familiar
/// drawn, plays random acts through many episodes of each fight: rows finite and the space's widths, a benched seat's heads shut, every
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
            // every familiar drawn alike (the steel titan, in no team room, none)
            let cfg = Cfg { mode: FIGHT, bosses: 1 << (BOSSES.len() + b), familiar: [1.0; 6], ..Cfg::default() };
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

/// A monster in combat has its combat pulse in the world's list: the Six's tick, itself a pulse, restarts a stopped one
/// still waiting in the list and never one that ended earlier in the tick (a brother left in combat with no pulse stands
/// still for the rest of the fight). A party of four, each head drawn at random three times in ten.
#[test]
fn a_monster_in_combat_keeps_its_pulse() {
    use rs_kernel::pvm::Pulse;
    use rs_kernel::seat::{Cfg, Kernel, BOSSES, FIGHT, TEAM_MASKS};
    const SIZES: [usize; 12] = [3, 8, 5, 3, 9, 4, 5, 7, 4, 2, 9, 3];
    let mut s: u64 = 42;
    let mut draw = |n: usize| {
        s = s.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        (s >> 33) as usize % n
    };
    for b in 0..2 {
        let name = rs_kernel::seat::boss_name(BOSSES.len() + b);
        let cfg = Cfg { mode: FIGHT, bosses: 1 << (BOSSES.len() + b), ..Cfg::default() };
        let mut k = Kernel::new(4, 7, cfg, 1);
        k.rooms(4);
        let (mut rows, mut masks) = (vec![0f32; 4 * k.row()], vec![0i8; 4 * TEAM_MASKS]);
        k.reset_to(&mut rows, &mut masks, |_, _| {});
        for _ in 0..3000 {
            let mut acts = vec![0i32; 4 * 12];
            for i in 0..4 {
                let m = &masks[i * TEAM_MASKS..(i + 1) * TEAM_MASKS];
                let mut off = 0;
                for (h, &n) in SIZES.iter().enumerate() {
                    let open: Vec<usize> = (0..n).filter(|&j| m[off + j] == 1).collect();
                    acts[i * 12 + h] = if draw(10) < 3 { open[draw(open.len())] as i32 } else { 0 };
                    off += n;
                }
                acts[i * 12 + 9] = 0;
                if draw(3) > 0 && m[4] == 1 {
                    (acts[i * 12], acts[i * 12 + 1]) = (1, 1);
                }
            }
            k.step_to(&acts, &mut rows, &mut masks, |_, _| {});
            let f = k.parties[0].room.as_ref().and_then(|r| r.fight()).expect("the party's fight");
            for (j, m) in f.mobs[..f.n].iter().enumerate() {
                let pulsing = f.q.iter().any(|&e| matches!(e, Pulse::Combat(w) if w as usize == j + 1));
                assert!(!m.c.running || m.hp <= 0 || m.died >= 0 || pulsing, "{name} tick {}: {} in combat with no pulse", f.tick, m.id);
            }
        }
    }
}

/// Team.Stage.enter: a seat comes in by teleport from outside, another region, so its first tick in the fight builds the
/// scene again and its walk waits (WalkingQueue.updateRegion), at the first start and at each rejoin. The world's own
/// trace: four seats at the King, each attacking him every step, the first leaving at its seventh.
#[test]
fn a_seat_in_from_outside_waits_its_first_tick() {
    use rs_kernel::seat::{Cfg, Kernel, BOSSES, FIGHT, TEAM_MASKS};
    let cfg = Cfg { mode: FIGHT, bosses: 1 << BOSSES.len(), ..Cfg::default() };
    let mut k = Kernel::new(4, 5, cfg, 1);
    k.rooms(4);
    let (mut rows, mut masks) = (vec![0f32; 4 * k.row()], vec![0i8; 4 * TEAM_MASKS]);
    k.reset_to(&mut rows, &mut masks, |_, _| {});
    // the first seat's tiles before each step, as the world's rlw seats stood (its leave, step 6, lands at step 8)
    let world = [(30, 19), (30, 19), (30, 20), (30, 21), (30, 22), (30, 23), (30, 24), (30, 25), (30, 26)];
    let again = [(30, 19), (30, 19), (30, 20), (30, 21)];
    let mut seen = Vec::new();
    let mut back = Vec::new();
    let mut done0 = None;
    for step in 0..14 {
        let f = k.parties[0].room.as_ref().and_then(|r| r.fight()).expect("the party's fight");
        let at = f.player(0).w.at();
        if step < world.len() {
            seen.push(at);
        }
        if done0.is_some_and(|d| step >= d + 2 && back.len() < again.len()) {
            back.push(at);
        }
        let mut acts = vec![0i32; 4 * 12];
        for i in 0..4 {
            (acts[i * 12], acts[i * 12 + 1]) = (1, 1);
        }
        if step == 6 {
            acts[9] = 1;
        }
        if done0.is_some_and(|d| step == d + 1) {
            acts[0] = -1; // the ended seat starts over (env_step's null acts)
        }
        let ended = std::sync::Mutex::new(false);
        k.step_to(&acts, &mut rows, &mut masks, |i, o| {
            if i == 0 && (o.terminated || o.truncated) {
                *ended.lock().unwrap() = true;
            }
        });
        if *ended.lock().unwrap() && done0.is_none() {
            done0 = Some(step);
        }
    }
    assert_eq!(seen, world, "the first seat's way in against the world's");
    assert_eq!(done0, Some(8), "the leave lands as the world's");
    assert_eq!(back, again, "the first seat's way back in against the world's");
}

/// A player gone out of a team fight stands in another region (Team.Stage.outside): a monster fighting it keeps it as
/// its victim and makes no path to it (the world's marauders stand while their player is out, and walk to it once it
/// is back in), nor swings at it.
#[test]
fn a_monster_stands_while_its_player_is_out() {
    use rs_kernel::kk;
    use rs_kernel::path::Walker;
    use rs_kernel::pvm::Fight;
    let mut f = Fight::new(&kk::LAIR, 3, 0, Cfg::default());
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
    }
    // the King below his first wave's mark: his marauders rise, each on a player
    let king = kk::king(&f);
    f.mobs[king].hp = 1900;
    let mut on = None;
    for _ in 0..200 {
        f.world_tick();
        on = (0..f.n).find(|&j| f.mobs[j].id == kk::MARAUDER && f.mobs[j].c.running && f.mobs[j].c.victim == 0);
        if on.is_some() {
            break;
        }
    }
    let j = on.expect("a marauder on a player");
    let i = f.mobs[j].vp as usize;
    // its player out, where the seat waits
    kk::leave(&mut f, i);
    f.focus(i);
    f.p.w = Walker::new(0, 0);
    let (at, hp) = (f.mobs[j].w.at(), f.p.hp);
    for _ in 0..3 {
        f.world_tick();
    }
    f.focus(i);
    assert_eq!((f.mobs[j].w.at(), f.mobs[j].vp as usize, f.mobs[j].c.running), (at, i, true), "the marauder stands, its player kept");
    assert_eq!(f.p.hp, hp, "no hit on a player out of the fight");
}

/// A combat pulse stopped and started again before its turn is in the world's pulse list twice (PulseManager.run submits
/// it again while the stopped one waits), each running on: the King's team that only swings piles its players' pulses
/// up past 160 at seed 184, and the fight plays through.
#[test]
fn the_pulse_list_holds_a_long_fights_piled_up_pulses() {
    let o = kalphite_king(184, Script { plays: false, max: true, skip: None }, Cfg::default());
    assert!(o.ticks > 0);
}

/// A seat's leave lets it go from its fight at its restart (Boss.clear: Team.clear, the content's leave, then
/// Team.enter), not as its teleport lands: the fight ends only when the last of its players go out in one step. Over
/// two world reads of the Six, none of 62 fights whose last seats left a step apart ended, and every one whose last
/// left together did.
#[test]
fn a_fight_goes_on_while_its_last_seats_leave_a_step_apart() {
    use rs_kernel::seat::{Cfg, Kernel, BOSSES, FIGHT, TEAM_MASKS};
    for b in 0..2 {
        for apart in [true, false] {
            let cfg = Cfg { mode: FIGHT, bosses: 1 << (BOSSES.len() + b), ..Cfg::default() };
            let mut k = Kernel::new(4, 5, cfg, 1);
            k.rooms(4);
            let (mut rows, mut masks) = (vec![0f32; 4 * k.row()], vec![0i8; 4 * TEAM_MASKS]);
            k.reset_to(&mut rows, &mut masks, |_, _| {});
            let started = |k: &Kernel| {
                let f = k.parties[0].room.as_ref().and_then(|r| r.fight()).expect("the party's fight");
                f.stage().unwrap().started(f)
            };
            let first = started(&k);
            let mut done = [false; 4];
            let mut ended = [None; 4];
            for step in 0..20 {
                let mut acts = vec![0i32; 4 * 12];
                for i in 0..4 {
                    // three leave at step 6, the first seat at 6 or 7 (it settles before the others come back in)
                    if step == 6 && (i > 0 || !apart) || step == 7 && i == 0 && apart {
                        acts[i * 12 + 9] = 1;
                    }
                    if done[i] {
                        acts[i * 12] = -1;
                    }
                }
                let out = std::sync::Mutex::new([false; 4]);
                k.step_to(&acts, &mut rows, &mut masks, |i, o| {
                    if o.terminated || o.truncated {
                        out.lock().unwrap()[i] = true;
                    }
                });
                done = *out.lock().unwrap();
                for i in 0..4 {
                    if done[i] && ended[i].is_none() {
                        ended[i] = Some(step);
                    }
                }
            }
            let boss = rs_kernel::seat::boss_name(BOSSES.len() + b);
            assert!(ended.iter().all(|e| e.is_some()), "{boss}: every seat left ({ended:?})");
            assert_eq!(ended[0].unwrap() - ended[3].unwrap(), apart as i32, "{boss}: the last seat's leave lands as it was cast");
            assert_eq!(started(&k) == first, apart, "{boss}: the fight {} (seats out at {ended:?})", if apart { "goes on" } else { "starts over" });
        }
    }
}

/// A seat that fell in the Six's one-life fight waits on that fight: when its last player's leave ends it, the wait is
/// over (Team.enter handed the benched seat its own room, which stays over) though that player's way back in has opened
/// the team's next fight, and the team goes into the next together.
#[test]
fn a_fallen_seats_wait_ends_with_its_fight() {
    use rs_kernel::seat::{Cfg, Kernel, BOSSES, FIGHT, TEAM_MASKS};
    let cfg = Cfg { mode: FIGHT, bosses: 1 << (BOSSES.len() + 1), ..Cfg::default() };
    let mut k = Kernel::new(4, 5, cfg, 1);
    k.rooms(4);
    let (mut rows, mut masks) = (vec![0f32; 4 * k.row()], vec![0i8; 4 * TEAM_MASKS]);
    k.reset_to(&mut rows, &mut masks, |_, _| {});
    // three seats fall in it
    {
        let f = k.parties[0].room.as_mut().and_then(|r| r.fight_mut()).expect("the party's fight");
        let st = f.stage().unwrap();
        for i in 1..4 {
            st.left_fight(f, i);
            st.fall(f, i);
        }
    }
    let mut restart = [false, true, true, true];
    let mut ended = [None; 4];
    for step in 0..20 {
        let mut acts = vec![0i32; 4 * 12];
        if step == 3 {
            acts[9] = 1; // the last player leaves
        }
        for i in 0..4 {
            if restart[i] {
                acts[i * 12] = -1;
            }
        }
        let out = std::sync::Mutex::new([false; 4]);
        k.step_to(&acts, &mut rows, &mut masks, |i, o| {
            if o.terminated || o.truncated {
                out.lock().unwrap()[i] = true;
            }
        });
        restart = *out.lock().unwrap();
        for i in 0..4 {
            if restart[i] && step > 0 && ended[i].is_none() {
                ended[i] = Some(step);
            }
        }
        if step == 0 {
            assert!((1..4).all(|i| k.eps[i].benched), "the fallen seats wait outside");
        }
    }
    let gone = ended[0].expect("the last player's leave lands");
    for i in 1..4 {
        assert!(ended[i].is_some_and(|e| e <= gone + 1), "seat {i}'s wait ends with its fight ({ended:?})");
    }
}

/// A seat back from the bank counts the boss's fall from where he stands as it comes in (Boss.settle reads his hitpoints
/// again then): what the team dealt while it was out is not its first step's.
#[test]
fn a_seat_back_from_the_bank_counts_from_the_fight_it_finds() {
    use rs_kernel::seat::{Cfg, Kernel, Legs, BOSSES, FIGHT, TEAM_MASKS};
    let legs = Some(Legs { inbound: 20, kits: 1, ..Legs::default() });
    for boss in [BOSSES.len(), BOSSES.len() + 1] {
        let cfg = Cfg { mode: FIGHT, bosses: 1 << boss, legs, ..Cfg::default() };
        let mut k = Kernel::new(4, 5, cfg, 1);
        k.rooms(4);
        let (mut rows, mut masks) = (vec![0f32; 4 * k.row()], vec![0i8; 4 * TEAM_MASKS]);
        k.reset_to(&mut rows, &mut masks, |_, _| {});
        let (mut restart, mut out_at, mut back) = (false, None, None);
        for step in 0..60 {
            let mut acts = vec![0i32; 4 * 12];
            acts[12 + 9] = (step == 0) as i32; // seat 1 leaves
            if restart {
                acts[12] = -1;
            }
            if out_at.is_some_and(|s| step == s + 5) {
                let f = k.parties[0].room.as_mut().and_then(|r| r.fight_mut()).expect("the party's fight");
                f.mobs[0].hp -= 500; // the team's work meanwhile
            }
            let seen = std::sync::Mutex::new(([0f32; 4], false));
            k.step_to(&acts, &mut rows, &mut masks, |i, o| {
                let mut s = seen.lock().unwrap();
                s.0[i] = o.info[0];
                s.1 |= i == 1 && (o.terminated || o.truncated);
            });
            let (dealt, ended) = *seen.lock().unwrap();
            restart = ended;
            if ended && out_at.is_none() {
                out_at = Some(step);
            } else if out_at.is_some_and(|s| step > s + 5) && !k.eps[1].benched && back.is_none() {
                back = Some(step);
                assert_eq!(dealt[1], 0.0, "its first step in, {} of {boss}", step);
            }
        }
        assert!(back.is_some(), "seat 1 came back in ({out_at:?})");
    }
}
