//! The Inferno against the engine (C7): zuk_data.txt's and inferno_data.txt's rolls both ways, and zuk.txt's,
//! zuk_mejjak.txt's and inferno.txt's forced-roll fights tick for tick (KernelInfernoGoldenTest writes them). KERNEL_ZUK_FIGHTS=<seed,...> replays only those fights; KERNEL_ZUK_DBG=<seed>
//! prints that fight's state at every step.

use rs_kernel::data::{data, DEF, RNG};
use rs_kernel::formulas::LONG_RANGE;
use rs_kernel::rng::{mix, JavaRandom};
use rs_kernel::loadout::Loadout;
use rs_kernel::zuk::{Cfg, Fight, Out, AK, HEADS, IMKOT, MASKS, MEJRAH, OBS, ROW, RUN_BUDGET, TERRAIN_END, ZUK};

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
    format!("{:x}", h)
}

#[test]
fn the_kits_rolls_at_zuk_are_the_engines() {
    rolls("zuk_data.txt");
}

#[test]
fn the_kits_rolls_at_the_waves_are_the_engines() {
    rolls("inferno_data.txt");
}

fn rolls(name: &str) {
    for (n, line) in golden(name).lines().filter(|l| l.starts_with("F ")).enumerate() {
        let (spec, want) = line[2..].split_once(" | ").unwrap();
        let t: Vec<&str> = spec.split_whitespace().collect();
        let m = data().npc(t[0].parse().unwrap());
        // the player as the last fight left it (zuk_data.txt: the crossbow and the Elysian on, longrange) or as a run
        // starts (inferno_data.txt, written at the first fight's reset)
        let mut f = Fight::new(1, 0, Cfg::default());
        if name == "zuk_data.txt" {
            f.p.style = LONG_RANGE;
        }
        f.p.dynamic[RNG] = t[1].parse().unwrap();
        f.p.dynamic[DEF] = t[2].parse().unwrap();
        if t[3] != "-" {
            for p in t[3].split(',') {
                f.p.prayers[f.p.nprayers] = p.parse().unwrap();
                f.p.nprayers += 1;
            }
        }
        let r = f.p.rolls();
        let got = vec![r.ranged_accuracy(), m.defence(1, 4), f.p.ranged_max(1.0, false, false), f.p.ranged_max(1.15, false, false), m.accuracy(0), m.accuracy(1), m.accuracy(2), r.defence(m.bonus_type), r.defence(m.bonus_type), r.magic_defence()];
        let want: Vec<i32> = want.split_whitespace().map(|x| x.parse().unwrap()).collect();
        assert_eq!(want, got, "{name}'s F line {}: {line}", n + 1);
    }
}

/// A step's line as the engine's test writes it, from the reward on (inferno.txt's with the run's wave and the supports'
/// hitpoints after).
fn zuk_line(f: &Fight, o: &Out, row: &[f32], mask: &[i8], whole: bool, kits: bool) -> Vec<String> {
    let glyph = f.find_glyph();
    let victim = |v: i32| -> String {
        match v {
            -1 => "-".into(),
            0 => "p".into(),
            k if glyph.is_some_and(|g| f.mobs[g].key == k) => "g".into(),
            k => f.mobs[..f.nmobs].iter().find(|m| m.key == k).map_or("?".into(), |m| m.id.to_string()),
        }
    };
    let npcs: Vec<String> = f.listed().into_iter().filter(|&k| f.mobs[k].died < 0).map(|k| {
        let m = &f.mobs[k];
        format!("{}:{}:{}:{}:{}", m.id, m.hp.max(0), m.w.x, m.w.y, victim(if m.c.running { m.c.victim } else { -1 }))
    }).collect();
    let fight = if !f.begun { "-".into() } else {
        let z = f.zuk().map_or(0, |z| f.mobs[z].hp.max(0));
        let gx = glyph.map_or(-1, |g| f.mobs[g].w.x);
        [z, f.next_attack - f.tick, gx, f.glyph_dir, f.glyph_pause, f.set_at - f.tick, f.set_paused as i32, f.jad_called as i32, f.enraged as i32].map(|v| v.to_string()).join(",")
    };
    let mut at = 0;
    // the fixture's own kit as its files hold it: no loadout and build entries, no head after the tile head
    let kit = kits;
    let held: Vec<f32> = if kit { row.to_vec() } else { [&row[..TERRAIN_END], &row[OBS..]].concat() };
    let masks: Vec<String> = HEADS[..if kit { HEADS.len() } else { 9 }].iter().map(|&n| {
        let s = mask[at..at + n].iter().map(|m| m.to_string()).collect::<String>();
        at += n;
        s
    }).collect();
    let mut v = vec![format!("{}", o.reward), o.terminated.to_string(), o.truncated.to_string(), (o.info[0] as i32).to_string(), (o.info[1] as i32).to_string(), (o.info[2] > 0.0).to_string(),
        f.p.hp.to_string(), format!("{}", f.p.prayer_points), f.p.w.x.to_string(), f.p.w.y.to_string(), if npcs.is_empty() { "-".into() } else { npcs.join(";") }, fight, fnv(&held), masks.join(",")];
    if whole {
        // the run is gone once Zuk is dead (InfernoRun.won)
        let run = !f.won;
        let sup: Vec<String> = f.supports[..f.nsupports].iter().filter_map(|&k| f.mobs[..f.nmobs].iter().find(|m| m.key == k)).map(|m| m.hp.to_string()).collect();
        v.push(if run { f.wave.to_string() } else { "-".into() });
        v.push(if !run || sup.is_empty() { "-".into() } else { sup.join(",") });
    }
    v
}

#[test]
fn the_zuk_fights_ticks_are_the_engines() {
    replay("zuk.txt");
}

/// zuk_mejjak.txt: the plan's fights past 240, the enrage with the four Jal-MejJak's heals and lava.
#[test]
fn the_mejjak_phases_ticks_are_the_engines() {
    replay("zuk_mejjak.txt");
}

/// inferno.txt: the whole run from the waves its R lines name.
#[test]
fn the_inferno_runs_ticks_are_the_engines() {
    replay("inferno.txt");
}

/// Any loadout (KernelInfernoKitsGoldenTest, inferno_kits.txt): ranged, melee, a mage and a low level through the waves
/// under forced rolls, each step's whole row and masks, the loadout and build entries and every head with them.
#[test]
fn the_infernos_loadouts_ticks_are_the_engines() {
    replay("inferno_kits.txt");
}

fn replay(name: &str) {
    let text = golden(name);
    let whole = text.starts_with("inferno ");
    // a loadouts' file names each fight's at its R line's end
    let kits = text.lines().next().unwrap().ends_with(" kits");
    let mut lines = text.lines();
    let head: Vec<&str> = lines.next().unwrap().split_whitespace().collect();
    let rolls: i64 = head[head.iter().position(|&x| x == "rolls").unwrap() + 1].parse().unwrap();
    // zuk_hp: Zuk's hitpoints set after the step on which he first stands, as the engine's test set them
    let zuk_hp: Option<i32> = head.iter().position(|&x| x == "zuk_hp").map(|i| head[i + 1].parse().unwrap());
    let mut set = true;
    let only: Option<Vec<i64>> = std::env::var("KERNEL_ZUK_FIGHTS").ok().map(|s| s.split(',').map(|x| x.parse().unwrap()).collect());
    let dbg: Option<i64> = std::env::var("KERNEL_ZUK_DBG").ok().map(|x| x.parse().unwrap());
    // the regen's uncommitted file of whole rows, a line a step: names the columns that part
    let full: Option<Vec<Vec<f32>>> = std::env::var("KERNEL_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(|l| l.split_whitespace().map(|x| x.parse().unwrap()).collect()).collect());
    let mut z = 0;
    let names = ["reward", "terminated", "truncated", "dealt", "taken", "success", "hp", "prayer", "x", "y", "npcs", "fight", "hash", "mask", "wave", "supports"];
    let mut weak = false;
    let (mut row, mut mask) = ([0f32; ROW], [0i8; MASKS]);
    let mut f = Fight::new(rolls, 0, Cfg::default());
    let (mut seed, mut step, mut played) = (0i64, 0usize, 0);
    for line in lines {
        let mut t: Vec<&str> = line.split_whitespace().collect();
        if t[0] == "R" {
            let kit = if kits { t.pop() } else { None };
            seed = t[1].parse().unwrap();
            step = 0;
            if only.as_ref().is_some_and(|o| !o.contains(&seed)) {
                continue;
            }
            played += 1;
            let cfg = if whole { Cfg { wave: t[t.len() - 2].parse().unwrap(), budget: RUN_BUDGET, ..if kits { Cfg { attack_speed: 2.0, bolt_effects: 2.0, rune_saving: 0.5, xp: 1.0, close_in: true, ..Cfg::default() } } else { Cfg::default() } } } else { Cfg::default() };
            weak = whole && t[t.len() - 1] == "1";
            f = Fight::new(rolls, 0, cfg);
            f.kit = kit.filter(|&k| k != "own").map(|k| std::sync::Arc::new(Loadout::parse(k).expect("a loadout")));
            f.reset(&mut row, &mut mask);
            let s = (rolls + seed).wrapping_mul(1_000_003);
            f.r = JavaRandom::new(mix(s));
            f.m = JavaRandom::new(mix(s + 1));
            let counter: i32 = t[t.len() - if whole { 3 } else { 1 }].parse().unwrap();
            (f.p.restore, f.p.spec_restore) = (counter, counter);
            set = zuk_hp.is_none();
            assert_eq!((f.p.w.x, f.p.w.y), (t[2].parse().unwrap(), t[3].parse().unwrap()), "fight {seed}: the start");
            let worn = f.p.equip.iter().map(|s| if s.n > 0 { format!("{}x{}", s.id, s.n) } else { "0".into() }).collect::<Vec<_>>().join(",");
            let carried = f.p.inv.iter().map(|s| if s.n > 0 { format!("{}x{}", s.id, s.n) } else { "0".into() }).collect::<Vec<_>>().join(",");
            assert_eq!((t[6], t[7], t[8]), (worn.as_str(), carried.as_str(), f.p.style.to_string().as_str()), "fight {seed}: the kit");
            continue;
        }
        z += 1;
        if only.as_ref().is_some_and(|o| !o.contains(&seed)) {
            continue;
        }
        step += 1;
        let a: Vec<i32> = t[1].split(',').map(|x| x.parse().unwrap()).collect();
        let o = f.step(&a, &mut row, &mut mask);
        if dbg == Some(seed) {
            eprintln!("{step} t{} p@{},{} v{} na{} run{} cur{} wo{} i{:?} q{} e{:.1} spec{}{} | {}", f.tick, f.p.w.x, f.p.w.y, f.p.c.victim, f.p.c.next_attack - f.tick, f.p.c.running as i32, f.p.current, f.p.walk_on as i32, f.p.c.interact, f.p.w.qlen, f.p.run_energy,
                f.p.spec_energy, if f.p.spec_on { "*" } else { "" },
                f.mobs[..f.nmobs].iter().map(|m| format!("{}#{}@{},{} hp{} na{} v{} run{} to{} q{}", m.id, m.key, m.w.x, m.w.y, m.hp, m.c.next_attack - f.tick, m.c.victim, m.c.running as i32, m.c.timeout, m.w.qlen)).collect::<Vec<_>>().join(" "));
        }
        let want = &t[2..];
        let got = zuk_line(&f, &o, &row, &mask, whole, kits);
        if let Some(theirs) = full.as_ref().filter(|_| kits).map(|v| &v[z - 1]) {
            for (c, (x, y)) in row.iter().zip(theirs).enumerate().filter(|(_, (x, y))| x != y) {
                eprintln!("{name} fight {seed} step {step} column {c}: {x}, the engine's {y}");
            }
        }
        for (c, (w, g)) in want.iter().zip(got.iter()).enumerate() {
            let same = match (w.parse::<f64>(), g.parse::<f64>()) { (Ok(x), Ok(y)) if c < 10 => (x - y).abs() < 1e-9, _ => w == g };
            assert!(same, "{name} fight {seed} step {step}: {} is {g}, the engine's {w}\n  engine: {}\n  kernel: {}", names[c], want.join(" "), got.join(" "));
        }
        if let (false, Some(hp), Some(z)) = (set, zuk_hp, f.zuk().filter(|&z| f.mobs[z].died < 0)) {
            f.mobs[z].hp = hp;
            set = true;
        }
        // a weak run: each monster of the waves before Zuk's back at 1 hitpoint after each step
        if weak && f.wave < 69 {
            for k in f.listed() {
                if f.mobs[k].id != ZUK && f.mobs[k].hp > 1 && f.mobs[k].died < 0 {
                    f.mobs[k].hp = 1;
                }
            }
        }
    }
    assert!(played > 0 || only.is_some(), "no fight replayed");
}

/// A full arena: the blobs split and the bats and the melee shot first, the Jal-Zek left up to raise them, on a player
/// kept on its feet. The run's pulses have no bound in the engine (PulseRunner's queue).
#[test]
fn a_full_arenas_pulses_all_run() {
    let (mut row, mut mask) = ([0f32; ROW], [0i8; MASKS]);
    let mut most = 0;
    for seed in 0..100 {
        let mut f = Fight::new(seed, 0, Cfg { wave: 62, budget: RUN_BUDGET, ..Cfg::default() });
        f.reset(&mut row, &mut mask);
        for _ in 0..1500 {
            (f.p.hp, f.p.prayer_points) = (99, 99.0);
            let first = |ids: &[i32]| f.slots[..f.nslots].iter().position(|&key| f.mobs[..f.nmobs].iter().any(|m| m.key == key && ids.contains(&m.id)));
            let mut a = [0i32; HEADS.len()];
            a[0] = first(&[AK]).or_else(|| first(&[MEJRAH, IMKOT])).map_or(0, |s| s as i32 + 1);
            f.step(&a, &mut row, &mut mask);
            most = most.max(f.q.len());
        }
    }
    assert!(most > 32, "the fullest arena held {most} pulses");
}
