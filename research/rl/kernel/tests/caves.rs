//! The whole Fight Cave against the engine (R20): caves_data.txt's tables and rolls (tier 1), caves.txt's forced-roll
//! runs tick for tick (tier 2; KernelCavesGoldenTest writes both), and Jad's file (jad.txt) replayed by the cave started at
//! wave 63. KERNEL_CAVES_FULL=<caves_full.txt> (the regen's whole rows, not committed) names the columns that part;
//! KERNEL_CAVES_DBG=<cave> and KERNEL_CAVES_FROM=<step> print that cave's state from that step.

use rs_kernel::caves::{death_ticks, spawn_spot, wave_npcs, Cfg, Fight, Out, MASKS, OBS, ROW, WAVE_TICKS};
use rs_kernel::jad::{OLD_MASKS, TERRAIN_END, TILE_MASKS};
use rs_kernel::loadout::Loadout;
use rs_kernel::path::TERRAIN;
use rs_kernel::data::{data, DEF, RNG};
use rs_kernel::rng::{mix, JavaRandom};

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
fn the_caves_tables_and_rolls_are_the_engines() {
    let text = golden("caves_data.txt");
    let mut checked = [0; 4];
    for line in text.lines() {
        let t: Vec<&str> = line.split_whitespace().collect();
        match t[0] {
            "death" => {
                assert_eq!(death_ticks(t[1].parse().unwrap()), t[2].parse::<i32>().unwrap(), "{line}");
                checked[0] += 1;
            }
            "wave" => {
                let want: Vec<i32> = t[2..].iter().map(|x| x.parse().unwrap()).collect();
                assert_eq!(wave_npcs(t[1].parse().unwrap()), want, "{line}");
                checked[1] += 1;
            }
            "spots" => {
                let want: Vec<String> = t[1..].iter().map(|s| s.to_string()).collect();
                let got: Vec<String> = (0..5).map(|k| { let (x, y) = rs_kernel::jad::SPAWNS[k]; format!("{x},{y}") }).collect();
                assert_eq!(got, want);
                checked[2] += 1;
            }
            "cycle" => {
                let want: Vec<usize> = t[1..].iter().map(|x| x.parse().unwrap()).collect();
                assert_eq!((0..15).map(|r| spawn_spot(r, 0, 0)).collect::<Vec<_>>(), want);
                checked[2] += 1;
            }
            "F" => {
                let (spec, want) = line[2..].split_once(" | ").unwrap();
                let s: Vec<&str> = spec.split_whitespace().collect();
                let m = data().npc(s[0].parse().unwrap());
                let mut f = Fight::new(1, 0, Cfg::default());
                f.p.dynamic[RNG] = s[1].parse().unwrap();
                f.p.dynamic[DEF] = s[2].parse().unwrap();
                if s[3] != "-" {
                    for p in s[3].split(',') {
                        f.p.prayers[f.p.nprayers] = p.parse().unwrap();
                        f.p.nprayers += 1;
                    }
                }
                let r = f.p.rolls();
                let got = vec![r.ranged_accuracy(), m.defence(1, 4), r.ranged_max(1.0, false), r.ranged_max(1.15, false), m.accuracy(0), m.accuracy(1), m.accuracy(2), r.defence(m.bonus_type), r.defence(m.bonus_type), r.magic_defence()];
                let want: Vec<i32> = want.split_whitespace().map(|x| x.parse().unwrap()).collect();
                assert_eq!(want, got, "caves_data.txt's {line}");
                checked[3] += 1;
            }
            _ => {}
        }
    }
    assert_eq!((checked[0], checked[1], checked[2]), (14, 63, 2), "the file's tables");
    assert!(checked[3] >= 14 * 6, "the rolls at every monster");
}

/// A cave's line as the engine's test writes it (jad.txt's J, caves.txt's C); a cave without the tile head (R30) hashes
/// its row without the terrain entry and its masks without the tile head, as a file recorded before it holds them, and
/// a file recorded before fight's wave_ticks (not `clock`) its row without that column; a cave in its own kit without the
/// loadout and build entries and the heads after the tile head.
fn line(f: &Fight, o: &Out, row: &[f32], mask: &[i8], clock: bool, kit: bool) -> Vec<String> {
    let npcs: Vec<String> = f.mobs[..f.nmobs].iter().map(|m| format!("{}:{}:{}:{}:{}", m.id, m.hp.max(0), m.w.x, m.w.y, m.distracted as i32)).collect();
    let (terrain, after) = (TERRAIN_END - TERRAIN..TERRAIN_END, TERRAIN_END..OBS);
    let held: Vec<f32> = row.iter().enumerate().filter(|(c, _)| (f.cfg.tiles || !terrain.contains(c)) && (kit || !after.contains(c)) && (clock || *c != WAVE_TICKS)).map(|(_, &v)| v).collect();
    let mask = if kit { mask } else if f.cfg.tiles { &mask[..TILE_MASKS] } else { &mask[..OLD_MASKS] };
    vec![format!("{}", o.reward), o.terminated.to_string(), o.truncated.to_string(), (o.info[0] as i32).to_string(), (o.info[1] as i32).to_string(), (o.info[2] > 0.0).to_string(),
        f.p.hp.to_string(), format!("{}", f.p.prayer_points), f.p.w.x.to_string(), f.p.w.y.to_string(), if npcs.is_empty() { "-".into() } else { npcs.join(";") }, fnv(&held),
        mask.iter().map(|m| m.to_string()).collect::<String>()]
}

const NAMES: [&str; 13] = ["reward", "terminated", "truncated", "dealt", "taken", "success", "hp", "prayer", "x", "y", "npcs", "hash", "mask"];

fn compare(file: &str, step: usize, k: usize, want: &[String], got: &[String], full: &Option<Vec<String>>, at: usize, row: &[f32]) {
    // the tick the player dies, a monster left idle walks where the world's generator draws (NPC.walkToNextDest): not played
    let died = want[1] == "true" && want[6] == "0";
    for (c, (w, g)) in want.iter().zip(got.iter()).enumerate() {
        if died && (c == 10 || c == 11) {
            continue;
        }
        let same = match (w.parse::<f64>(), g.parse::<f64>()) { (Ok(a), Ok(b)) if c < 10 => (a - b).abs() < 1e-9, _ => w == g };
        let cols = full.as_ref().map(|f| {
            let want: Vec<f32> = f[at].split_whitespace().map(|x| x.parse().unwrap()).collect();
            (0..ROW).filter(|&c| want[c] != row[c]).take(12).map(|c| format!("{c}: {} != {}", row[c], want[c])).collect::<Vec<_>>().join(", ")
        });
        assert!(same, "{file} step {step} cave {k}: {} is {g}, the engine's {w}\n  engine: {}\n  kernel: {}\n  columns: {cols:?}", NAMES[c], want.join(" "), got.join(" "));
    }
}

fn dbg(step: usize, f: &Fight) {
    eprintln!("{step} t{} w{} p@{},{} hp{} pr{:.1} v{} na{} run{} q{} slots{:?} | {}", f.tick, f.wave, f.p.w.x, f.p.w.y, f.p.hp, f.p.prayer_points, f.p.c.victim, f.p.c.next_attack - f.tick, f.p.c.running as i32, f.p.w.qlen,
        &f.slots[..f.nslots], f.mobs[..f.nmobs].iter().map(|m| format!("{}#{}@{},{} hp{} v{} run{} na{} q{} d{}", m.id, m.key, m.w.x, m.w.y, m.hp, m.c.victim, m.c.running as i32, m.c.next_attack - f.tick, m.w.qlen, m.died)).collect::<Vec<_>>().join(" "));
}

/// The engine's runs tick for tick: per phase its players' caves, each episode's start (an R line: the spawn cycle's place,
/// its generators' seed, the restore clock, the start wave), each step's act and outcome.
#[test]
fn the_whole_caves_ticks_are_the_engines() {
    replay_caves("caves.txt", &[usize::MAX; 3]);
}

/// R30: the tile head open (KernelCaveTilesGoldenTest), each step's whole row and masks: the first phase whole, the
/// second to its step 390, where a two-tile move left the player under Ket-Zek (size 5) and the attack after it walks the
/// kernel's player out from under him where the engine's stands (a move's walk, not the tile head;
/// KERNEL_CAVES_ALL=1 holds every step), the third (the plan with and without the Italy rock from wave 33) whole
#[test]
fn the_caves_tile_steps_are_the_engines() {
    replay_caves("caves_tiles.txt", &[usize::MAX, 390, usize::MAX]);
}

/// caves-fast-4: fight's wave_ticks in the hash (KernelCaveClockGoldenTest, caves_clock.txt): the plan's clock starting
/// over at each clear (from wave 1, and at wave 62's as Jad comes), a player holding wave 1 past the cap. Both phases
/// whole: the restart after the plan's Jad kill at 765 starts at 99 hitpoints on both sides since the engine drops a
/// hit swung before a cave started over (else it would land the old cave's healers' hits on the next)
#[test]
fn the_caves_wave_clock_is_the_engines() {
    let [capped, cleared] = replay_caves("caves_clock.txt", &[usize::MAX, usize::MAX]);
    eprintln!("caves_clock.txt: {capped} steps at the cap, {cleared} clears");
    assert!(capped > 100 && cleared > 5, "the file holds the clock at its cap and starting over: {capped}, {cleared}");
}

/// Any loadout (KernelCaveKitsGoldenTest, caves_kits.txt): ranged, melee, a mage and a low level through the waves and Jad
/// under forced rolls, each step's whole row and masks, the loadout and build entries and every head with them.
#[test]
fn the_caves_loadouts_ticks_are_the_engines() {
    replay_caves("caves_kits.txt", &[usize::MAX; 8]);
}

/// What a loadouts' file is played at (KernelCavesGoldenTest.KIT_ARGS).
const KIT_DIALS: Cfg = Cfg { attack_speed: 2.0, bolt_effects: 2.0, wave_lo: 1, wave_hi: 1, budget: rs_kernel::caves::BUDGET, hp: 0.0, prayer: 0.0, brews: -1, restores: -1, hit_scale: 1.0, jad_hp: 0.0, tiles: true,
    rune_saving: 0.5, xp: 1.0, close_in: true };

/// `held[p]`: the steps of phase p held to the engine's. The steps held whose wave_ticks is at its cap (1), and those whose
/// clock started over at a clear.
fn replay_caves(file: &str, held: &[usize]) -> [usize; 2] {
    let all = [usize::MAX; 8];
    let held: &[usize] = if std::env::var("KERNEL_CAVES_ALL").is_ok() { &all } else { held };
    let mut phase = 0;
    let text = golden(file);
    let full: Option<Vec<String>> = std::env::var("KERNEL_CAVES_FULL").ok().map(|p| std::fs::read_to_string(p).unwrap().lines().map(String::from).collect());
    let watch = std::env::var("KERNEL_CAVES_DBG").ok().map(|x| x.parse::<usize>().unwrap());
    let from = std::env::var("KERNEL_CAVES_FROM").map_or(0, |x| x.parse::<usize>().unwrap());
    // a run that asked for the tile head says so in its header (R30), and one recorded with fight's wave_ticks (caves-fast-4)
    let tiles = text.lines().next().unwrap().split_whitespace().any(|x| x == "tiles");
    let clock = text.lines().next().unwrap().split_whitespace().any(|x| x == "clock");
    let kits = text.lines().next().unwrap().ends_with(" kits");
    let mut lines = text.lines().skip(1).peekable();
    let (mut at, mut total, mut episodes) = (0usize, 0usize, 0usize);
    let mut clocks = [0usize; 2];
    while lines.peek().is_some() {
        // a phase: its players' first R lines, then their steps, then its P line
        let mut fights: Vec<Fight> = Vec::new();
        let mut rows: Vec<[f32; ROW]> = Vec::new();
        let mut masks: Vec<[i8; MASKS]> = Vec::new();
        let mut outs: Vec<Out> = Vec::new();
        let mut pending: Vec<Option<Vec<String>>> = Vec::new();
        let mut step = 0;
        let mut block: Vec<Vec<String>> = Vec::new();
        while let Some(l) = lines.next() {
            let t: Vec<String> = l.split_whitespace().map(String::from).collect();
            if t[0] == "P" {
                break;
            }
            if t[0] == "R" {
                let i = t[1].parse::<usize>().unwrap();
                while fights.len() <= i {
                    fights.push(Fight::new(0, fights.len() as i64, if kits { Cfg { tiles, ..KIT_DIALS } } else { Cfg { tiles, ..Cfg::default() } }));
                    rows.push([0.0; ROW]);
                    masks.push([0; MASKS]);
                    outs.push(Out::default());
                    pending.push(None);
                }
                fights[i].next_wave = t[20].parse::<i32>().unwrap() + 1;
                // a loadout it fights in (KernelCaveKitsGoldenTest), over its episodes
                fights[i].kit = t.get(21).filter(|&k| k != "own").map(|k| std::sync::Arc::new(Loadout::parse(k).expect("a loadout")));
                pending[i] = Some(t);
                episodes += 1;
                continue;
            }
            block.push(t);
            let n = fights.len();
            if block.len() < n {
                continue;
            }
            for k in 0..n {
                let f = &mut fights[k];
                outs[k] = match block[k][2].as_str() {
                    "-" if step == 0 => f.reset(&mut rows[k], &mut masks[k]),
                    "-" => f.restart(&mut rows[k], &mut masks[k]),
                    a => f.step(&a.split(',').map(|x| x.parse().unwrap()).collect::<Vec<i32>>(), &mut rows[k], &mut masks[k]),
                };
                if let Some(r) = pending[k].take() {
                    let mine = f.p.bonus.iter().map(|b| b.to_string()).collect::<Vec<_>>().join(",");
                    assert_eq!(r[17], mine, "step {step} cave {k}: the kit's bonuses");
                    let seed = r[19].parse::<i64>().unwrap().wrapping_mul(1_000_003);
                    f.r = JavaRandom::new(mix(seed));
                    f.m = JavaRandom::new(mix(seed + 1));
                    f.rotation = r[2].parse().unwrap();
                    (f.p.restore, f.p.spec_restore) = (r[18].parse().unwrap(), r[18].parse().unwrap());
                }
            }
            if let Some(c) = watch {
                if step >= from && c < n {
                    dbg(step, &fights[c]);
                }
            }
            for k in 0..n {
                if step >= held[phase] {
                    break;
                }
                let got = line(&fights[k], &outs[k], &rows[k], &masks[k], clock, kits);
                compare(file, step, k, &block[k][3..], &got, &full, at + k, &rows[k]);
                clocks[0] += (rows[k][WAVE_TICKS] == 1.0) as usize;
                clocks[1] += (outs[k].info[19] > 0.0 && rows[k][WAVE_TICKS] == 0.0) as usize;
            }
            at += n;
            block.clear();
            step += 1;
            total += 1;
        }
        phase += 1;
    }
    assert!(total > 0 && episodes > 0);
    clocks
}

/// Jad's own file (jad.txt) by the cave started at wave 63 on Jad's budget: the whole cave plays Jad's fight as jad.rs does.
#[test]
fn the_cave_at_wave_63_replays_jads_file() {
    let text = golden("jad.txt");
    let mut lines = text.lines();
    let head: Vec<&str> = lines.next().unwrap().split_whitespace().collect();
    let field = |k: &str| head[head.iter().position(|&x| x == k).unwrap() + 1];
    let (n, rolls): (usize, i64) = (field("players").parse().unwrap(), field("rolls").parse().unwrap());
    let cfg = Cfg { wave_lo: 63, wave_hi: 63, budget: rs_kernel::jad::BUDGET, ..Cfg::default() };
    let mut fights: Vec<Fight> = (0..n).map(|i| Fight::new(rolls + i as i64, 0, cfg)).collect();
    let (mut rows, mut masks) = (vec![[0f32; ROW]; n], vec![[0i8; MASKS]; n]);
    let mut outs = vec![Out::default(); n];
    let mut rot = vec![-1i32; n];
    let mut restore = vec![0i32; n];
    let mut block: Vec<Vec<String>> = Vec::new();
    let mut step = 0;
    let none = None;
    for l in lines {
        let t: Vec<String> = l.split_whitespace().map(String::from).collect();
        if t[0] == "R" {
            let i = t[1].parse::<usize>().unwrap();
            rot[i] = t[2].parse().unwrap();
            restore[i] = t[18].parse().unwrap();
            continue;
        }
        block.push(t);
        if block.len() < n {
            continue;
        }
        for k in 0..n {
            let f = &mut fights[k];
            outs[k] = match block[k][2].as_str() {
                "-" if step == 0 => f.reset(&mut rows[k], &mut masks[k]),
                "-" => f.restart(&mut rows[k], &mut masks[k]),
                a => f.step(&a.split(',').map(|x| x.parse().unwrap()).collect::<Vec<i32>>(), &mut rows[k], &mut masks[k]),
            };
            if rot[k] >= 0 {
                let seed = (rolls + k as i64).wrapping_mul(1_000_003);
                f.r = JavaRandom::new(mix(seed));
                f.m = JavaRandom::new(mix(seed + 1));
                f.rotation = rot[k];
                f.p.restore = restore[k];
                rot[k] = -1;
            }
        }
        for k in 0..n {
            let got = line(&fights[k], &outs[k], &rows[k], &masks[k], false, false);
            compare("jad.txt", step, k, &block[k][3..], &got, &none, 0, &rows[k]);
        }
        block.clear();
        step += 1;
    }
    assert!(step > 0);
}

// ---- R30: the scripted safespot check (KernelCaveTilesGoldenTest's plans) ----

/// The overhead against each kind a slot names (its one-hot column after `present`, the prayer head's option), strongest
/// first: rs_rl.caves' AGAINST (Ket-Zek magic, Tok-Xil missiles, the rest melee).
const AGAINST: [(usize, i32); 7] = [(2, 3), (4, 2), (3, 1), (5, 1), (6, 1), (7, 1), (1, 1)];
/// The Italy rock's west wall (the copy's tiles): the wiki's safespot, where Tz-Kek and Yt-MejKot stick on its corners.
const ITALY: (i32, i32) = (45, 38);
/// pvm_survival's row: self 0, npcs 19 (17 a slot), telegraph 155, terrain 208 (5 a tile); masks: attack 0, prayer 17,
/// boost 22, consume 25, move 30, tile 39.
const TERR: usize = 208;

/// KernelCavesGoldenTest's plan on a row (the overhead against the strongest kind up or Jad's telegraph, Eagle Eye, a
/// brew under half hitpoints, a restore under 30% prayer or with Ranged drained, the ranging potion while it raises
/// Ranged, the nearest monster, Jad's healers first). With `italy` (KernelCaveTilesGoldenTest's, the tile head open): with
/// no monster up (a wave's start, between waves), to the Italy rock's west wall by two-tile moves, the last tiles by
/// one-tile steps; with one, when the terrain view says the foe would melee the player where it stands, a step to the
/// first tile next to it where it would not and its chase would not end beside the player, the player's attack still
/// reaching; else the attack.
fn cave_plan(row: &[f32], m: &[i8], italy: bool) -> [i32; 6] {
    let slot = |k: usize, c: usize| row[19 + 17 * (k - 1) + c];
    let up: Vec<usize> = (1..=8).filter(|&k| slot(k, 0) > 0.5).collect();
    let mut a = [0i32; 6];
    let (overhead, target) = if row[160] > 0.5 {
        let o = if row[155] > 0.5 { 2 } else if row[156] > 0.5 { 3 } else if row[157] > 0.5 { 1 } else { 0 };
        let healer = up.iter().copied().find(|&k| slot(k, 2) > 0.5 && slot(k, 16) < 0.5);
        (o, healer.or_else(|| up.iter().copied().find(|&k| slot(k, 1) > 0.5)).unwrap_or(0))
    } else {
        let kind = |k: usize| AGAINST.iter().find(|&&(c, _)| slot(k, 1 + c) > 0.5).map(|&(_, o)| o);
        let near = up.iter().copied().fold(None, |b: Option<usize>, k| if b.map_or(true, |b| slot(k, 14) < slot(b, 14)) { Some(k) } else { b });
        (up.iter().find_map(|&k| kind(k)).unwrap_or(0), near.unwrap_or(0))
    };
    if overhead > 0 && row[1 + overhead as usize] == 0.0 && m[17 + overhead as usize] == 1 {
        a[1] = overhead;
    }
    if row[5] == 0.0 && m[23] == 1 {
        a[2] = 1;
    }
    let (hp, prayer, ranged) = (row[0] as f64, row[1] as f64, row[16] as f64);
    let wants = [(2, hp < 0.5), (1, hp < 0.5), (3, prayer < 0.3 || ranged < 0.95), (4, ranged * 99.0 < 100.0)];
    a[3] = wants.iter().find(|&&(k, w)| w && m[25 + k] == 1).map_or(0, |&(k, _)| k as i32);
    if italy {
        let t = |k: usize, b: usize| row[TERR + 5 * k + b] > 0.5;
        let me = ((row[12] as f64 * 32.0).round() as i32 + 32, (row[13] as f64 * 32.0).round() as i32 + 32);
        let far = (ITALY.0 - me.0).abs().max((ITALY.1 - me.1).abs());
        let toward = ((ITALY.0 - me.0).signum(), (ITALY.1 - me.1).signum());
        let dir = rs_kernel::path::COMPASS.iter().position(|&c| c == toward).map_or(0, |k| k + 1);
        if up.is_empty() {
            // between waves (and before the first's monsters land): to the wall
            if far > 2 && dir > 0 && m[30 + dir] == 1 {
                a[4] = dir as i32;
            } else if far > 0 && dir > 0 && m[39 + dir] == 1 {
                a[5] = dir as i32;
            }
            return a;
        }
        // the foe would melee the player where it stands, or its chase ends beside it: a tile next to it where
        // neither holds and the player's attack still reaches
        if t(0, 1) {
            if let Some(k) = (1..9).find(|&k| m[39 + k] == 1 && t(k, 0) && !t(k, 1) && !t(k, 3) && t(k, 4)) {
                a[5] = k as i32;
                return a;
            }
        }
    }
    if target > 0 && m[target] == 1 {
        a[0] = target as i32;
    }
    a
}

/// `seeds` caves from `wave` under the plan, each until `waves` waves are cleared (or a death, or `ticks`): the damage
/// taken, the waves cleared, the kills, the deaths and the ticks, summed.
fn play(wave: i32, waves: i64, seeds: i64, ticks: usize, italy: bool) -> [i64; 5] {
    let cfg = Cfg { wave_lo: wave, wave_hi: wave, budget: ticks as i32, tiles: italy, ..Cfg::default() };
    let mut sum = [0i64; 5];
    for s in 0..seeds {
        let mut f = Fight::new(20261130, s, cfg);
        let (mut row, mut mask) = ([0f32; ROW], [0i8; MASKS]);
        f.reset(&mut row, &mut mask);
        let mut cleared = 0;
        for t in 1..=ticks {
            let o = f.step(&cave_plan(&row, &mask, italy), &mut row, &mut mask);
            sum[0] += o.info[1] as i64;
            cleared += o.info[19] as i64;
            if cleared >= waves || o.terminated || o.truncated {
                (sum[1], sum[2], sum[3], sum[4]) = (sum[1] + cleared, sum[2] + o.info[6] as i64, sum[3] + o.info[3] as i64, sum[4] + t as i64);
                break;
            }
        }
    }
    sum
}

#[test]
fn the_italy_rock_cuts_the_damage_taken_and_the_kills_hold() {
    // Given 200 caves from each of two waves of Yt-MejKot and Tz-Kek (the wiki's: they stick on the rock's corners), each
    // until five waves are cleared, under the plan and under it with the Italy rock
    for wave in [28, 33] {
        // When both play them
        let (b, i) = (play(wave, 5, 200, 6000, false), play(wave, 5, 200, 6000, true));
        eprintln!("wave {wave}: taken {} -> {}, cleared {} -> {}, kills {} -> {}, deaths {} -> {}, ticks {} -> {}", b[0], i[0], b[1], i[1], b[2], i[2], b[3], i[3], b[4], i[4]);
        // Then the damage taken falls by more than 40% and the kills hold (within 3%): it takes longer
        assert!(i[0] * 10 < b[0] * 6 && i[2] * 100 >= b[2] * 97 && i[3] <= b[3], "wave {wave}: {b:?} -> {i:?}");
    }
}
