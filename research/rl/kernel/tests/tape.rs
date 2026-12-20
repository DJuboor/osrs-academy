//! A fight's record (crate::tape): kept, it changes nothing of the fight, and its last frame holds the fight's end.

use rs_kernel::{boss, duel};

/// A legal act on every head, drawn from `r` (an xorshift's state) over the masks' open choices.
fn act(r: &mut u64, heads: &[usize], mask: &[i8]) -> Vec<i32> {
    let mut at = 0;
    heads.iter().map(|&n| {
        *r ^= *r << 13;
        *r ^= *r >> 7;
        *r ^= *r << 17;
        let open: Vec<i32> = (0..n).filter(|&k| mask[at + k] != 0).map(|k| k as i32).collect();
        at += n;
        if open.is_empty() { 0 } else { open[(*r % open.len() as u64) as usize] }
    }).collect()
}

/// The last frame's actors as `[x, y, z, hp, target, shown]`.
fn last_actors(json: &str) -> Vec<Vec<i32>> {
    let at = json.rfind("\"a\":[").unwrap() + 5;
    let end = at + json[at..].find("]]").unwrap() + 1;
    json[at..end].split("],").map(|a| a.trim_matches(|c| c == '[' || c == ']').split(',').map(|x| x.parse().unwrap()).collect()).collect()
}

fn duel_run(taped: bool) -> (String, Vec<f32>, Option<String>) {
    let mut k = duel::Kernel::new(1, 7, &[2, 3], duel::Cfg::default(), 1);
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * duel::ROW], vec![0i8; 2 * duel::MASKS], vec![duel::Out::default(); 2]);
    k.reset(&mut rows, &mut masks, &mut outs);
    if taped {
        duel::tape::on(&mut k.fights[0], true);
    }
    let mut r = 0x9e3779b97f4a7c15u64;
    let mut log = String::new();
    for _ in 0..400 {
        let mut acts = act(&mut r, &duel::HEADS, &masks[..duel::MASKS]);
        acts.extend(act(&mut r, &duel::HEADS, &masks[duel::MASKS..]));
        k.step(&acts, &mut rows, &mut masks, &mut outs);
        duel::tape::frame(&mut k.fights[0]);
        log += &format!("{outs:?}\n");
        if outs[0].terminated || outs[0].truncated {
            break;
        }
    }
    (log, rows, taped.then(|| duel::tape::json(&k.fights[0])))
}

#[test]
fn a_duels_record_changes_nothing_and_ends_where_the_fight_does() {
    let (plain, plain_rows, none) = duel_run(false);
    let (taped, taped_rows, json) = duel_run(true);
    assert!(none.is_none());
    assert_eq!(plain, taped);
    assert_eq!(plain_rows, taped_rows);
    let json = json.unwrap();
    assert_eq!(json.matches("{\"t\":").count(), plain.lines().count(), "a frame a tick");
    assert!(json.contains("[\"s\",") && json.contains("[\"h\","), "swings and hits");
    assert!(json.contains("\"b\":{\"0\":["), "the first frame carries prayer points, prayer level and special energy");
    let hp: Vec<i32> = last_actors(&json).iter().map(|a| a[3]).collect();
    assert!(hp.iter().any(|&h| h <= 0) || plain.lines().count() == 400, "a fight to its end: {hp:?}");
}

fn boss_run(taped: bool) -> (String, Option<(String, Vec<i32>)>) {
    let mut k = boss::Kernel::new(1, 3, boss::Cfg::default(), 1);
    let (mut rows, mut masks) = (vec![0f32; boss::ROW], vec![0i8; boss::MASKS]);
    let outs = std::sync::Mutex::new(Vec::new());
    k.reset_to(&mut rows, &mut masks, |_, _| {});
    if taped {
        rs_kernel::seat::Room::tape(&mut k.fights[0], true);
    }
    let mut r = 0x2545f4914f6cdd1du64;
    for _ in 0..600 {
        let acts = act(&mut r, &boss::HEADS, &masks);
        k.step_to(&acts, &mut rows, &mut masks, |_, o| outs.lock().unwrap().push(format!("{o:?}")));
        rs_kernel::seat::Room::tape_frame(&mut k.fights[0], &[]);
        let o = outs.lock().unwrap();
        if o.last().is_some_and(|l| l.contains("terminated: true") || l.contains("truncated: true")) {
            break;
        }
    }
    let f = &k.fights[0];
    let hp = std::iter::once(f.p.hp).chain(f.mobs.iter().map(|m| m.hp)).collect();
    (outs.into_inner().unwrap().join("\n"), taped.then(|| (rs_kernel::seat::Room::tape_json(f), hp)))
}

#[test]
fn graardors_record_changes_nothing_and_ends_with_the_chambers_hitpoints() {
    let (plain, none) = boss_run(false);
    let (taped, got) = boss_run(true);
    assert!(none.is_none());
    assert_eq!(plain, taped);
    let (json, hp) = got.unwrap();
    assert_eq!(json.matches("{\"t\":").count(), plain.lines().count());
    assert_eq!(json.matches("\"1\":[6260,").count(), 1, "the boss named once");
    let last = last_actors(&json);
    assert_eq!(last.last().map(|a| a[3]), Some(-1), "the familiar's place, its hitpoints not kept");
    assert_eq!(last[..last.len() - 1].iter().map(|a| a[3]).collect::<Vec<_>>(), hp);
}

/// The last frame's minigame state ("s"), as written.
fn last_state(json: &str) -> &str {
    let at = json.rfind("\"s\":").unwrap() + 4;
    &json[at..at + json[at..].find("]}").unwrap() + 2]
}

#[test]
fn a_castle_wars_record_draws_its_barricades_and_tunnel_rocks() {
    use rs_kernel::castlewars::{self, Bar, ROW, MASKS};
    let kits = [duel::kit_id("main"), duel::kit_id("nh")];
    let mut f = duel::Fight::new(20261211, 0, kits, duel::Cfg::default());
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![duel::Out::default(); 2]);
    f.cw_reset(650, &mut rows, &mut masks, &mut outs);
    duel::tape::on(&mut f, true);
    let at = castlewars::kernel((2425, 3077, 2)); // Saradomin's gate, the stair's head on the second floor
    let g = f.cw.as_mut().unwrap();
    g.bars.push(Bar { team: 0, at, hp: 50, dying: -1, gone: false, fire: false, id: 7, lit_by: 0 });
    g.mouths[1] = 1;
    duel::tape::frame(&mut f);
    let json = duel::tape::json(&f);
    assert!(last_state(&json).contains("\"bars\":[[7,0,2425,3077,2,0,0]],\"mouths\":[0,1,0,0]"), "{}", last_state(&json));
    // alight, then dying, then gone; the mouth cleared, then a collapse's rocks back
    let g = f.cw.as_mut().unwrap();
    g.bars[0].fire = true;
    g.mouths[1] = 2;
    f.tick += 1;
    duel::tape::frame(&mut f);
    assert!(last_state(&duel::tape::json(&f)).contains("\"bars\":[[7,0,2425,3077,2,1,0]],\"mouths\":[0,2,0,0]"));
    let g = f.cw.as_mut().unwrap();
    g.bars[0].dying = f.tick;
    f.tick += 1;
    duel::tape::frame(&mut f);
    assert!(last_state(&duel::tape::json(&f)).contains("\"bars\":[[7,0,2425,3077,2,1,1]]"));
    let g = f.cw.as_mut().unwrap();
    g.bars[0].gone = true;
    g.mouths[1] = 0;
    f.tick += 1;
    duel::tape::frame(&mut f);
    assert!(last_state(&duel::tape::json(&f)).contains("\"bars\":[],\"mouths\":[0,0,0,0]"));
}

#[test]
fn zilyanas_chamber_records_each_tick_without_changing_the_fight() {
    use rs_kernel::gwd::{Cfg, Fight, HEADS, MASKS, ROW, ZILYANA};
    use rs_kernel::seat::Room;

    let mut plain = Fight::new(&ZILYANA, 3, 0, Cfg::default());
    let (mut row, mut mask) = ([0.; ROW], [0; MASKS]);
    plain.restart(&mut row, &mut mask);
    let mut taped = plain.clone();
    taped.tape(true);
    let mut rng = 0x2545f4914f6cdd1du64;
    let mut ticks = 0;
    for _ in 0..400 {
        let a = act(&mut rng, &HEADS, &mask);
        let (mut recorded_row, mut recorded_mask) = (row, mask);
        let result = plain.step(&a, &mut row, &mut mask);
        let other = taped.step(&a, &mut recorded_row, &mut recorded_mask);
        taped.tape_frame(&[]);
        ticks += 1;
        assert_eq!(result.info, other.info);
        assert_eq!(row, recorded_row);
        assert_eq!(mask, recorded_mask);
        if result.terminated || result.truncated {
            break;
        }
    }
    let json = taped.tape_json();
    assert_eq!(json.matches("{\"t\":").count(), ticks);
    assert!(json.contains("\"1\":[6247,") && json.contains("\"b\":{\"0\":["));
    assert!(json.contains("[\"s\",") && json.contains("[\"h\","));
    let last = last_actors(&json);
    assert_eq!(last[0][3], plain.p.hp);
    assert_eq!(last[1][3], plain.mobs[0].hp);
    assert_eq!(last[1][2], 0);
}
