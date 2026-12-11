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
