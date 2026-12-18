//! The boss_pvm lairs ported so far (pvm.rs) play whole fights to an end under a scripted plan, on any number of
//! threads alike. Their tick-for-tick parity with the engine is golden.rs's.

use rs_kernel::pvm::{Cfg, Kernel, Lair, MASKS, ROW};

/// The baseline's act from the masks: the special while open, else the main set on the boss; protect from melee and the
/// boost; a shark under half hitpoints; a prayer potion when open and low.
fn plan(m: &[i8], row: &[f32]) -> [i32; 7] {
    let hp = row[13] / row[14];
    let attack = if m[2] == 1 { 2 } else if m[1] == 1 { 1 } else { 0 };
    [attack, if attack > 0 && m[4] == 1 { 1 } else { 0 }, if m[12] == 1 { 3 } else { 0 }, if m[15] == 1 { 1 } else { 0 },
        if m[21] == 1 && row[15] < 0.25 { 4 } else { 0 }, if hp < 0.5 && m[27] == 1 { 1 } else { 0 }, 0]
}

fn play(lair: &'static dyn Lair, threads: usize) -> (u32, u32, u32, f64) {
    let n = 64;
    let mut k = Kernel::new(n, 11, &[lair], Cfg::default(), threads);
    let (mut rows, mut masks) = (vec![0f32; n * ROW], vec![0i8; n * MASKS]);
    let outs = std::sync::Mutex::new(vec![(false, false, false, 0.0); n]);
    k.reset_to(&mut rows, &mut masks, |_, _| {});
    let (mut kills, mut deaths, mut timeouts, mut ret) = (0, 0, 0, 0.0);
    for _ in 0..1100 {
        let acts: Vec<i32> = (0..n).flat_map(|c| {
            let o = outs.lock().unwrap()[c];
            if o.0 || o.1 { [-1, 0, 0, 0, 0, 0, 0] } else { plan(&masks[c * MASKS..(c + 1) * MASKS], &rows[c * ROW..(c + 1) * ROW]) }
        }).collect();
        k.step_to(&acts, &mut rows, &mut masks, |c, o| outs.lock().unwrap()[c] = (o.terminated, o.truncated, o.info[2] > 0.0, o.reward));
        for o in outs.lock().unwrap().iter() {
            if o.0 || o.1 {
                kills += o.2 as u32;
                deaths += (o.0 && !o.2) as u32;
                timeouts += o.1 as u32;
            }
            ret += o.3;
        }
    }
    (kills, deaths, timeouts, ret)
}

#[test]
fn each_lair_plays_its_fights_to_an_end_alike_on_any_threads() {
    let lairs: [&'static dyn Lair; 5] = [&rs_kernel::kbd::LAIR, &rs_kernel::mole::LAIR, &rs_kernel::chaos::LAIR, &rs_kernel::kq::LAIR, &rs_kernel::corp::LAIR];
    for lair in lairs {
        let one = play(lair, 1);
        let (kills, deaths, timeouts, _) = one;
        println!("{}: kills {kills} deaths {deaths} timeouts {timeouts}", lair.general().key);
        assert!(kills + deaths + timeouts > 0, "{}: no fight ended", lair.general().key);
        assert_eq!(one, play(lair, 4), "{}: threads change a fight", lair.general().key);
    }
}

#[test]
fn the_swing_drill_puts_the_bosss_next_swing_at_its_phase() {
    use rs_kernel::pvm::Fight;
    for lair in [&rs_kernel::mole::LAIR as &'static dyn Lair, &rs_kernel::kbd::LAIR] {
        // Given the Mole and KBD at the swing drill's phase 6, and without it
        let (mut row, mut mask) = (vec![0f32; ROW], vec![0i8; MASKS]);
        let mut drilled = Fight::new(lair, 11, 0, Cfg { swing_phase: 6, ..Cfg::default() });
        let mut plain = Fight::new(lair, 11, 0, Cfg::default());
        // When each episode starts (its reset and first tick)
        drilled.restart(&mut row, &mut mask);
        plain.restart(&mut row, &mut mask);
        let boss = |f: &Fight| f.mobs[f.slots[0].unwrap()].c.next_attack;
        // Then the drilled boss's next swing is 6 ticks on from the reset; the plain one's is the engine's (not set)
        assert_eq!(boss(&drilled), drilled.tick - 1 + 6, "{}", lair.general().key);
        assert_ne!(boss(&plain), boss(&drilled), "{}", lair.general().key);
    }
}

/// The Corporeal Beast in a trip stands again after the room's respawn delay (npc_configs' 80 ticks over the world's
/// respawn dial), as a trip's every other boss; a fight without one keeps his 80.
#[test]
fn the_corporeal_beast_respawns_by_the_rooms_delay() {
    use rs_kernel::pvm::Fight;
    for (boss_respawn, wait) in [(40, 40), (0, 80)] {
        let mut f = Fight::new(&rs_kernel::corp::LAIR, 1, 0, Cfg { boss_respawn, ..Cfg::default() });
        f.begin();
        let k = f.slots[0].expect("the beast");
        rs_kernel::corp::LAIR.died(&mut f, k);
        assert_eq!(f.mobs[k].respawn - f.tick, wait, "a respawn dial's delay of {boss_respawn}");
    }
}

/// The Corporeal Beast is whole again at a tick with no player in his lair (CorpAreaController.tick: a party's members all
/// walking back), and keeps what he lost while one stands in it.
#[test]
fn the_corporeal_beast_is_whole_again_once_his_lair_empties() {
    use rs_kernel::path::Walker;
    use rs_kernel::pvm::{Fight, OUTSIDE};
    for (at, whole) in [(None, false), (Some(OUTSIDE), true)] {
        let mut f = Fight::new(&rs_kernel::corp::LAIR, 1, 0, Cfg::default());
        f.begin();
        let k = f.slots[0].expect("the beast");
        f.mobs[k].hp = 500;
        if let Some((x, y)) = at {
            f.p.w = Walker::new(x, y);
        }
        f.world_tick();
        assert_eq!(f.mobs[k].hp == f.mobs[k].max, whole, "the player at {at:?}: his hitpoints {}", f.mobs[k].hp);
    }
}
