//! path::smart and path::walk against the engine's SmartPathfinder searched in full (`reference`: the plain A*, and
//! `walked`: the plain breadth-first search of a player's walk, each without path's shortcuts: a failing search cut
//! short once its pick is settled, a thread's last searches kept), on random questions on every ground with a fixed
//! map: the same path, ok and near.

use rs_kernel::path::{can_interact, smart, walk, Ground, E, N, NE, NW, S, SE, SW, W};
use std::cell::RefCell;

struct Scratch {
    via: Vec<i32>,
    cost: Vec<i32>,
    stamp: Vec<u32>,
    gen: u32,
    heap: Vec<(i32, i32)>,
}
thread_local! {
    static SCRATCH: RefCell<Scratch> = RefCell::new(Scratch { via: vec![0; 104 * 104], cost: vec![0; 104 * 104], stamp: vec![0; 104 * 104], gen: 0, heap: Vec::with_capacity(1024) });
}

const DIR8: [(i32, i32, i32, &[(i32, i32, i32)]); 8] = [
    (0, -1, 1, &[(0, -1, S)]),
    (-1, 0, 2, &[(-1, 0, W)]),
    (0, 1, 4, &[(0, 1, N)]),
    (1, 0, 8, &[(1, 0, E)]),
    (-1, -1, 3, &[(-1, 0, W), (0, -1, S), (-1, -1, SW)]),
    (-1, 1, 6, &[(-1, 0, W), (0, 1, N), (-1, 1, NW)]),
    (1, -1, 9, &[(1, 0, E), (0, -1, S), (1, -1, SE)]),
    (1, 1, 12, &[(1, 0, E), (0, 1, N), (1, 1, NE)]),
];

/// SmartPathfinder.find for a player (size 1), as the kernel searched it before path::smart's shortcuts: to the tile `dest`, or with `ds` > 0 to where an entity of that size
/// standing on `dest` can be reached. (points, ok, near)
fn reference(g: &Ground, start: (i32, i32), dest: (i32, i32), ds: i32) -> (Vec<(i32, i32)>, bool, bool) {
    let mut out = (Vec::new(), false, false);
    let mut end = dest;
    let (vx, vy) = ((dest.0 - start.0) as f64, (dest.1 - start.1) as f64);
    let mag = (vx * vx + vy * vy).sqrt();
    if mag.floor() > 25.0 {
        if mag.floor() >= 50.0 {
            out.2 = true;
            return out;
        }
        end = (start.0 + (vx / mag * 24.0).floor() as i32, start.1 + (vy / mag * 24.0).floor() as i32);
    }
    let (ox, oy) = g.align;
    let base = (((start.0 + ox).div_euclid(8) - 6) * 8 - ox, ((start.1 + oy).div_euclid(8) - 6) * 8 - oy);
    let (sx, sy) = (start.0 - base.0, start.1 - base.1);
    let (dx, dy) = (end.0 - base.0, end.1 - base.1);
    SCRATCH.with(|s| {
        let s = &mut *s.borrow_mut();
        s.gen = s.gen.wrapping_add(1);
        if s.gen == 0 {
            s.stamp.fill(0);
            s.gen = 1;
        }
        let gen = s.gen;
        s.heap.clear();
        let at = |x: i32, y: i32| (x * 104 + y) as usize;
        let (ex, ey) = (48 + (end.0 + ox).rem_euclid(8), 48 + (end.1 + oy).rem_euclid(8));
        let prio = |p: i32| ((p & 0xff0000) >> 16) + (ex - ((p & 0xff00) >> 8)).abs().max((ey - (p & 0xff)).abs());
        macro_rules! push {
            ($p:expr) => {{
                let (point, priority) = ($p, prio($p));
                let mut k = s.heap.len();
                s.heap.push((point, priority));
                while k > 0 {
                    let parent = (k - 1) >> 1;
                    if priority >= s.heap[parent].1 {
                        break;
                    }
                    s.heap[k] = s.heap[parent];
                    k = parent;
                }
                s.heap[k] = (point, priority);
            }};
        }
        s.stamp[at(sx, sy)] = gen;
        s.via[at(sx, sy)] = 99;
        s.cost[at(sx, sy)] = 0;
        push!((sx << 8) | sy);
        let (mut cx, mut cy) = (sx, sy);
        let mut found = false;
        while !s.heap.is_empty() {
            let point = s.heap[0].0;
            let (lp, lprio) = s.heap.pop().unwrap();
            let n = s.heap.len();
            if n > 0 {
                let mut k = 0;
                let half = n >> 1;
                while k < half {
                    let mut child = 2 * k + 1;
                    if child + 1 < n && s.heap[child].1 > s.heap[child + 1].1 {
                        child += 1;
                    }
                    if lprio <= s.heap[child].1 {
                        break;
                    }
                    s.heap[k] = s.heap[child];
                    k = child;
                }
                s.heap[k] = (lp, lprio);
            }
            let c = (point & 0xff0000) >> 16;
            cx = (point & 0xff00) >> 8;
            cy = point & 0xff;
            let (ax, ay) = (base.0 + cx, base.1 + cy);
            if (cx, cy) == (dx, dy) {
                found = true;
                break;
            }
            if ds != 0 && can_interact(g, ax, ay, 1, end.0, end.1, ds, ds) {
                found = true;
                break;
            }
            for (d, &(mx, my, flag, _)) in DIR8.iter().enumerate() {
                let (nx, ny) = (cx + mx, cy + my);
                if nx < 0 || ny < 0 || nx >= 104 || ny >= 104 || (s.stamp[at(nx, ny)] == gen && s.via[at(nx, ny)] != 0) {
                    continue;
                }
                if DIR8[d].3.iter().all(|&(ddx, ddy, f)| g.clip(ax + ddx, ay + ddy) & f == 0) {
                    let cost = c + 1 + mx.abs() + my.abs() - 1;
                    let i = at(nx, ny);
                    s.stamp[i] = gen;
                    s.via[i] = flag;
                    s.cost[i] = cost;
                    push!((cost << 16) | (nx << 8) | ny);
                }
            }
        }
        if !found {
            // the destination's own size: 0 for a tile, which skews the box a tile toward its south-west (the engine's)
            let size = ds;
            let (mut full, mut this) = (1000, 100);
            for x in dx - 10..=dx + 10 {
                for y in dy - 10..=dy + 10 {
                    if x < 0 || y < 0 || x >= 104 || y >= 104 || s.stamp[at(x, y)] != gen || s.cost[at(x, y)] >= 100 {
                        continue;
                    }
                    let ex = if x < dx { dx - x } else if x > dx + size - 1 { x - (dx + size - 1) } else { 0 };
                    let ey = if y < dy { dy - y } else if y > dy + size - 1 { y - (dy + size - 1) } else { 0 };
                    let total = ex * ex + ey * ey;
                    if total < full || (total == full && s.cost[at(x, y)] < this) {
                        full = total;
                        this = s.cost[at(x, y)];
                        (cx, cy) = (x, y);
                    }
                }
            }
            if full == 1000 {
                return;
            }
            out.2 = true;
        }
        let mut back = vec![(cx, cy)];
        while (cx, cy) != (sx, sy) {
            back.push((cx, cy));
            let v = s.via[at(cx, cy)];
            if v & 2 != 0 { cx += 1 } else if v & 8 != 0 { cx -= 1 }
            if v & 1 != 0 { cy += 1 } else if v & 4 != 0 { cy -= 1 }
        }
        out.0 = back.iter().rev().map(|&(x, y)| (base.0 + x, base.1 + y)).collect();
        out.1 = true;
        if end != dest {
            out.2 = true;
        }
    });
    out
}

/// SmartPathfinder.find for a mover of `size` (a size 1 one: [smart]; larger, checkVariableTraversal: breadth first,

/// SmartPathfinder.find as Pathfinder.WALK runs it for a player (size 1), searched in full: breadth first
/// (checkSingleTraversal: the tiles read in the order they were reached, every step costing one), cut to 48 tiles.
fn walked(g: &Ground, start: (i32, i32), dest: (i32, i32), ds: i32) -> (Vec<(i32, i32)>, bool, bool) {
    let mut end = dest;
    let (vx, vy) = ((dest.0 - start.0) as f64, (dest.1 - start.1) as f64);
    let mag = (vx * vx + vy * vy).sqrt();
    if mag.floor() > 48.0 {
        if mag.floor() >= 50.0 {
            return (Vec::new(), false, true);
        }
        end = (start.0 + (vx / mag * 47.0).floor() as i32, start.1 + (vy / mag * 47.0).floor() as i32);
    }
    let (ox, oy) = g.align;
    let base = (((start.0 + ox).div_euclid(8) - 6) * 8 - ox, ((start.1 + oy).div_euclid(8) - 6) * 8 - oy);
    let (sx, sy) = (start.0 - base.0, start.1 - base.1);
    let (dx, dy) = (end.0 - base.0, end.1 - base.1);
    let at = |x: i32, y: i32| (x * 104 + y) as usize;
    let (mut via, mut cost) = (vec![0; 104 * 104], vec![99999999; 104 * 104]);
    let mut queue = vec![(sx, sy)];
    via[at(sx, sy)] = 99;
    cost[at(sx, sy)] = 0;
    let (mut cx, mut cy) = (sx, sy);
    let (mut found, mut read) = (false, 0);
    while read < queue.len() {
        (cx, cy) = queue[read];
        read += 1;
        let (ax, ay) = (base.0 + cx, base.1 + cy);
        if (cx, cy) == (dx, dy) || (ds != 0 && can_interact(g, ax, ay, 1, end.0, end.1, ds, ds)) {
            found = true;
            break;
        }
        for &(mx, my, flag, checks) in DIR8.iter() {
            let (nx, ny) = (cx + mx, cy + my);
            if nx < 0 || ny < 0 || nx >= 104 || ny >= 104 || via[at(nx, ny)] != 0 {
                continue;
            }
            if checks.iter().all(|&(ddx, ddy, f)| g.clip(ax + ddx, ay + ddy) & f == 0) {
                via[at(nx, ny)] = flag;
                cost[at(nx, ny)] = cost[at(cx, cy)] + 1;
                queue.push((nx, ny));
            }
        }
    }
    let mut near = false;
    if !found {
        let (mut full, mut this) = (1000, 100);
        for x in dx - 10..=dx + 10 {
            for y in dy - 10..=dy + 10 {
                if x < 0 || y < 0 || x >= 104 || y >= 104 || cost[at(x, y)] >= 100 {
                    continue;
                }
                let ex = if x < dx { dx - x } else if x > dx + ds - 1 { x - (dx + ds - 1) } else { 0 };
                let ey = if y < dy { dy - y } else if y > dy + ds - 1 { y - (dy + ds - 1) } else { 0 };
                let total = ex * ex + ey * ey;
                if total < full || (total == full && cost[at(x, y)] < this) {
                    full = total;
                    this = cost[at(x, y)];
                    (cx, cy) = (x, y);
                }
            }
        }
        if full == 1000 {
            return (Vec::new(), false, false);
        }
        near = true;
    }
    let mut back = vec![(cx, cy)];
    while (cx, cy) != (sx, sy) {
        back.push((cx, cy));
        let v = via[at(cx, cy)];
        if v & 2 != 0 { cx += 1 } else if v & 8 != 0 { cx -= 1 }
        if v & 1 != 0 { cy += 1 } else if v & 4 != 0 { cy -= 1 }
    }
    (back.iter().rev().map(|&(x, y)| (base.0 + x, base.1 + y)).collect(), true, near || end != dest)
}

struct Lcg(u64);
impl Lcg {
    fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        self.0 >> 33
    }
    fn range(&mut self, lo: i32, hi: i32) -> i32 {
        lo + (self.next() % (hi - lo + 1) as u64) as i32
    }
}

#[test]
fn smart_finds_what_the_full_search_finds() {
    // each ground and its box of tiles (x0, x1, y0, y1, inclusive)
    let grounds: [(&str, &Ground, (i32, i32, i32, i32)); 13] = [
        ("bounty", rs_kernel::duel::bounty::ground(), (2688, 3391, 5632, 5823)),
        ("wild", rs_kernel::duel::wild::ground(), (2944, 3135, 3536, 3911)),
        ("fog", rs_kernel::duel::fog::ground(), (-56, 57, -56, 55)),
        ("clanwars", rs_kernel::duel::clanwars::ground(), (2816, 2943, 5888, 5951)),
        ("pit", rs_kernel::duel::pit::ground(), (2368, 2431, 5120, 5183)),
        ("castlewars", rs_kernel::duel::castlewars::ground(0x0f), (2352, 2463, 3040, 3615)),
        ("jad", rs_kernel::jad::ground(), (-16, 79, -16, 79)),
        ("boss", rs_kernel::boss::ground(), (-48, 47, -40, 55)),
        ("zuk", rs_kernel::zuk::ground(), (-1, 65, -1, 65)),
        ("corp", rs_kernel::corp::ground(), (-16, 63, -16, 55)),
        ("kk", rs_kernel::kk::ground(), (0, 63, 0, 63)),
        ("six", rs_kernel::six::ground(), (0, 63, 0, 127)),
        ("chaos", rs_kernel::chaos::ground(), (-16, 143, -16, 79)),
    ];
    let mut rng = Lcg(12345);
    for (name, g, (x0, x1, y0, y1)) in grounds {
        for _ in 0..3000 {
            let s = (rng.range(x0, x1), rng.range(y0, y1));
            let r = [3, 10, 25, 40][rng.range(0, 3) as usize];
            let d = (s.0 + rng.range(-r, r), s.1 + rng.range(-r, r));
            let ds = [0, 0, 0, 1, 2, 3][rng.range(0, 5) as usize];
            let want = reference(g, s, d, ds);
            assert_eq!(smart(g, s, d, ds), want, "{name}: from {s:?} to {d:?} (size {ds})");
            assert_eq!(smart(g, s, d, ds), want, "{name}: from {s:?} to {d:?} (size {ds}), asked again");
            let want = walked(g, s, d, ds);
            assert_eq!(walk(g, s, d, ds), want, "{name}: a walk from {s:?} to {d:?} (size {ds})");
            assert_eq!(walk(g, s, d, ds), want, "{name}: a walk from {s:?} to {d:?} (size {ds}), asked again");
        }
    }
}
