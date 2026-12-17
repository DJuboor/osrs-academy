//! R30's scripted safespot check at the seat's bosses (KernelSafespotGoldenTest's plans, one copy each side): where a
//! boss's chase sticks short of its reach, and the plan with and without the walk there.

use rs_kernel::data::data;
use rs_kernel::path::{clipped, dumb, euclid, Ground, COMPASS};
use rs_kernel::seat::{Cfg, Episode, Legs, BOSSES, HOUR, HOUR_OBS, MASKS, PRIV};

const TERRAIN: usize = 45;
/// boss_seat_hour's row: general 15, self 59 (x 29, y 30, ...), then npcs; masks: attack 0, target 3, prayer 9, boost 14,
/// potion 17, food 26, move 30, familiar 35, inventory 42, leave 46, tile 48
const SELF: usize = 15;
const TILE: usize = 48;

/// KernelEpisodeGoldenTest.SPOTS: the Chaos Elemental sticks at (66, 11) north of a rock, its shot from there clipped
/// where the player's is not.
fn spot(boss: &str) -> Option<(i32, i32)> {
    match boss { "chaos" => Some((66, 6)), _ => None }
}

/// A chase from `e` (size `s`) toward a player at `t` as the NPC's combat pulse walks it, a dumb step a tick: None once it
/// can swing (melee at `dist` 0, else a projectile of `dist` tiles from its centre) or leaves its leash, else where it
/// sticks.
fn chase(g: &Ground, mut e: (i32, i32), s: i32, t: (i32, i32), dist: i32, spawn: (i32, i32), leash: f64) -> Option<(i32, i32)> {
    for _ in 0..60 {
        let c = (e.0 + (s >> 1), e.1 + (s >> 1));
        let swings = if dist == 0 { rs_kernel::pvm::Fight::can_melee(e, s, t, 1) && clipped(g, e, s, t, 1, true) } else { clipped(g, e, s, t, 1, false) && euclid(t, c) <= ((s >> 1) + dist) as f64 };
        if swings {
            return None;
        }
        let (p, _) = dumb(g, e, s, t, 1);
        let Some(&next) = p.first() else { return Some(e) };
        e = next;
        if euclid(e, spawn) > leash {
            return None;
        }
    }
    Some(e)
}

/// Of the chases from each tile within 6 of `spawn`, the share that stick where the player's 7-tile shot from `t` reaches.
fn holds(g: &Ground, s: i32, spawn: (i32, i32), dist: i32, leash: f64, t: (i32, i32)) -> f64 {
    let walkable = |p: (i32, i32)| g.clip(p.0, p.1) != -1 && g.clip(p.0, p.1) & 0x1280100 == 0;
    let (mut n, mut held) = (0, 0);
    for dx in -6..=6 {
        for dy in -6..=6 {
            let st = (spawn.0 + dx, spawn.1 + dy);
            if !walkable(st) {
                continue;
            }
            n += 1;
            if let Some(e) = chase(g, st, s, t, dist, spawn, leash) {
                let c = (e.0 + (s >> 1), e.1 + (s >> 1));
                held += (clipped(g, t, 1, e, s, false) && euclid(c, t) <= ((s >> 1) + 7) as f64) as i32;
            }
        }
    }
    held as f64 / n as f64
}

#[test]
fn the_chaos_elementals_spot_is_a_safespot_from_most_of_its_ground() {
    // Given the Chaos Elemental's ground and its 7-tile shot, the player's crossbow of 7 tiles from the plan's spot
    let g = rs_kernel::chaos::ground();
    // When it chases from each tile about its spawn
    let share = holds(g, data().npc(3200).size, (63, 28), 7, 1e9, spot("chaos").unwrap());
    // Then most chases stick where the player's shot reaches it and its own does not (the projectile's way runs diagonal
    // first, so a line one way is not the line back)
    assert!(share > 0.7, "{share}");
}

/// KernelEpisodeGoldenTest.seatAct's plan on an hour's row (protect from melee, the boost, food under 55% hitpoints, the
/// potions, the boss first with the special when open; the inventory's drop on every 40th step), with `spot` its safespot
/// walk ([spot_step]).
fn plan(row: &[f32], m: &[i8], k: usize, boss: &str, spot: bool) -> [i32; 11] {
    let s = |c: usize| row[SELF + c] as f64;
    let ok = |off: usize, i: usize| m[off + i] == 1;
    let mut a = [0i32; 11];
    if s(19) == 0.0 && ok(9, 3) {
        a[2] = 3;
    }
    if s(20) == 0.0 && ok(14, 1) {
        a[3] = 1;
    }
    let hp = s(0) / s(1);
    if hp < 0.55 && ok(26, 1) {
        a[5] = if hp < 0.35 && ok(26, 3) { 3 } else { 1 };
    }
    let wants = [(4, s(2) * 99.0 < 25.0), (5, hp < 0.35 && !ok(26, 1)), (6, s(24) < 0.0 || s(25) < 0.0), (1, true), (2, true), (3, true)];
    a[4] = wants.iter().find(|&&(i, w)| w && ok(17, i)).map_or(0, |&(i, _)| i as i32);
    if ok(3, 1) {
        (a[0], a[1]) = (if ok(0, 2) { 2 } else { 1 }, 1);
    } else if let Some(t) = [2, 3, 4].into_iter().find(|&t| ok(3, t)) {
        (a[0], a[1]) = (1, t as i32);
    }
    if k % 40 == 39 && ok(42, 1) {
        a[8] = 1;
    }
    if spot {
        if let Some(t) = spot_step(row, m, boss) {
            (a[0], a[1], a[10]) = (0, 0, t);
        }
    }
    a
}

/// KernelEpisodeGoldenTest.spotStep: with the boss standing, where its danger reaches the player (the Chaos Elemental:
/// its projectile reaches the tile; a melee boss: it would melee there or its chase ends beside it), a step to the first
/// tile next to it where it does not and the player's attack reaches; else, short of the spot, a step toward it; else
/// None (the plan's attack).
fn spot_step(row: &[f32], m: &[i8], boss: &str) -> Option<i32> {
    let spot = spot(boss)?;
    let t0 = HOUR_OBS - rs_kernel::seat::LATE - TERRAIN;
    let t = |k: usize, b: usize| row[t0 + 5 * k + b] > 0.5;
    let danger = |k: usize| if boss == "chaos" { t(k, 2) } else { t(k, 1) || t(k, 3) };
    let me = ((row[SELF + 29] as f64 * 16.0).round() as i32, (row[SELF + 30] as f64 * 16.0).round() as i32);
    let foe = (0..9).any(|k| (1..5).any(|b| t(k, b)));
    if foe && !danger(0) && t(0, 4) {
        return None;
    }
    if foe {
        if let Some(k) = (1..9).find(|&k| m[TILE + k] == 1 && t(k, 0) && !danger(k) && t(k, 4)) {
            return Some(k as i32);
        }
    }
    if me == spot {
        return None;
    }
    let toward = ((spot.0 - me.0).signum(), (spot.1 - me.1).signum());
    let dir = COMPASS.iter().position(|&c| c == toward).map_or(0, |k| k + 1);
    (dir > 0 && m[TILE + dir] == 1).then_some(dir as i32)
}

/// `players` hours at `boss` in its budget kit under the plan, `steps` steps each: the damage taken, the kills, the deaths.
fn play(boss: &str, players: i64, steps: usize, spot: bool) -> [i64; 3] {
    let b = BOSSES.iter().position(|&x| x == boss).unwrap();
    let legs = Some(Legs { inbound: 1500, out: 32, bank: 27, death: 72, kits: 3, spares: 1 });
    let cfg = Cfg { mode: HOUR, legs, bosses: 1 << b, league: false, kit: 1, tiles: true, ..Cfg::default() };
    let mut sum = [0i64; 3];
    for i in 0..players {
        let mut ep = Episode::new(20261205, i, cfg);
        let (mut row, mut mask) = (vec![0f32; ep.obs_width() + PRIV], [0i8; MASKS]);
        ep.restart(&mut row, &mut mask);
        for k in 0..steps {
            let o = ep.step(&plan(&row, &mask, k, boss, spot), &mut row, &mut mask);
            sum[0] += o.info[1] as i64;
            sum[1] += o.info[2] as i64;
            sum[2] += o.info[3] as i64;
            if o.terminated || o.truncated {
                ep.restart(&mut row, &mut mask);
            }
        }
    }
    sum
}

#[test]
fn the_chaos_elementals_safespot_cuts_the_damage_taken_and_the_kills_hold() {
    // Given 64 hours at the Chaos Elemental in its ranged budget kit, 1,500 steps each, under the plan and under it with
    // the walk to its safespot
    // When both play them
    let (b, s) = (play("chaos", 64, 1500, false), play("chaos", 64, 1500, true));
    eprintln!("chaos: taken {} -> {}, kills {} -> {}, deaths {} -> {}", b[0], s[0], b[1], s[1], b[2], s[2]);
    // Then the damage taken falls by more than a fifth and the kills hold (within a fifth)
    assert!(s[0] * 10 < b[0] * 8 && s[1] * 10 >= b[1] * 8, "{b:?} -> {s:?}");
}
