//! What the fights share of the engine's ground and movement: a fight's clip flags (Ground), the projectile and
//! interaction checks, the dumb and smart pathfinders, a walking queue and a combat pulse's state, each as the engine's
//! (ProjectilePathfinder, Pathfinder, DumbPathfinder, SmartPathfinder, WalkingQueue, CombatPulse). Coordinates are a
//! fight's own (from its ground's corner).

use crate::duel::{Pt, Step};
use std::cell::RefCell;

pub fn euclid(a: (i32, i32), b: (i32, i32)) -> f64 {
    let (dx, dy) = (a.0 - b.0, a.1 - b.1);
    ((dx * dx + dy * dy) as f64).sqrt()
}
pub fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}


/// A fight's clip and projectile flags in a box of tiles [x0, x1) x [y0, y1) from its corner (a golden data file's
/// `<kind> x y0 y1 clip projectile` runs up a column); outside it every flag is set.
#[derive(Clone, Debug)]
pub struct Ground {
    /// the corner's absolute tile modulo 8 (the scene the smart pathfinder searches is aligned to the map's chunks)
    pub align: (i32, i32),
    x0: i32,
    x1: i32,
    y0: i32,
    y1: i32,
    clip: std::sync::Arc<[i32]>,
    pclip: std::sync::Arc<[i32]>,
    /// tiles whose flags are set over the shared ones (Castle Wars' emptied stands and dropped standards): index, clip, projectile
    over: [(usize, i32, i32); 4],
    nover: usize,
    /// each tile's open steps as the flags above give them: bit d set when DIR8[d] may be taken from it ([smart]'s)
    moves: std::sync::Arc<[u8]>,
    /// what steps reach from where (worked out when first asked)
    reach: std::sync::OnceLock<std::sync::Arc<Reach>>,
    /// these flags' own number, new with each change to them ([smart]'s routes are kept by it)
    id: u64,
}

/// The tiles each tile reaches by steps ([Ground::reach]): each enterable tile's strongly connected set, and each set's
/// reached sets as bits, `words` u64 a set.
#[derive(Debug)]
struct Reach {
    set: Vec<u32>,
    reached: Vec<u64>,
    words: usize,
}

impl Reach {
    /// The sets reached from tile k (a tile no step enters reaches those its steps enter).
    fn from(&self, g: &Ground, k: usize) -> Vec<u64> {
        if self.set[k] != u32::MAX {
            let c = self.set[k] as usize;
            return self.reached[c * self.words..(c + 1) * self.words].to_vec();
        }
        let h = g.y1 - g.y0;
        let mut out = vec![0u64; self.words];
        for d in (0..8).filter(|&d| g.moves[k] >> d & 1 != 0) {
            let to = self.set[((k as i32 / h + DIR8[d].0) * h + k as i32 % h + DIR8[d].1) as usize] as usize;
            for w in 0..self.words {
                out[w] |= self.reached[to * self.words + w];
            }
        }
        out
    }
}

/// The next ground's id ([Ground::id]).
fn fresh() -> u64 {
    static NEXT: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(1);
    NEXT.fetch_add(1, std::sync::atomic::Ordering::Relaxed)
}

impl Ground {
    pub fn read(text: &str, kind: &str, x0: i32, x1: i32, y0: i32, y1: i32) -> Ground {
        let h = (y1 - y0) as usize;
        let (mut clip, mut pclip) = (vec![0; (x1 - x0) as usize * h], vec![0; (x1 - x0) as usize * h]);
        for line in text.lines().filter(|l| l.split_whitespace().next() == Some(kind)) {
            let t: Vec<&str> = line.split_whitespace().collect();
            let n = |k: usize| -> i32 { t[k].parse().unwrap() };
            for y in n(2)..=n(3) {
                let at = (n(1) - x0) as usize * h + (y - y0) as usize;
                clip[at] = u32::from_str_radix(t[4], 16).unwrap() as i32;
                pclip[at] = u32::from_str_radix(t[5], 16).unwrap() as i32;
            }
        }
        Ground::new(x0, x1, y0, y1, clip, pclip)
    }
    /// A box of tiles' flags laid out column by column (x major), as `read` keeps them.
    pub fn new(x0: i32, x1: i32, y0: i32, y1: i32, clip: Vec<i32>, pclip: Vec<i32>) -> Ground {
        let mut g = Ground { align: (0, 0), x0, x1, y0, y1, clip: clip.into(), pclip: pclip.into(), over: [(usize::MAX, 0, 0); 4], nover: 0, moves: Vec::new().into(), reach: Default::default(), id: fresh() };
        g.moves = (x0..x1).flat_map(|x| (y0..y1).map(move |y| (x, y))).map(|(x, y)| g.steps(x, y)).collect();
        g
    }
    /// This ground with up to four tiles' flags set to (x, y, clip, projectile), its other flags shared.
    pub fn with(&self, tiles: &[(i32, i32, i32, i32)]) -> Ground {
        let mut g = self.clone();
        g.nover = tiles.len();
        for (k, &(x, y, c, p)) in tiles.iter().enumerate() {
            g.over[k] = ((x - self.x0) as usize * (self.y1 - self.y0) as usize + (y - self.y0) as usize, c, p);
        }
        for &(x, y, _, _) in tiles {
            g.restep(x, y);
        }
        g.id = fresh();
        g
    }
    /// The steps DIR8 open from tile (x, y), as [smart] checks them.
    fn steps(&self, x: i32, y: i32) -> u8 {
        let mut m = 0;
        for (d, dir) in DIR8.iter().enumerate() {
            if dir.3.iter().all(|&(dx, dy, f)| self.clip(x + dx, y + dy) & f == 0) {
                m |= 1 << d;
            }
        }
        m
    }
    /// The open steps of the tiles beside (x, y) and its own worked out again after its flags changed.
    fn restep(&mut self, x: i32, y: i32) {
        if std::sync::Arc::get_mut(&mut self.moves).is_none() {
            self.moves = self.moves.to_vec().into();
        }
        for (tx, ty) in (x - 1..=x + 1).flat_map(|tx| (y - 1..=y + 1).map(move |ty| (tx, ty))) {
            if let Some(k) = self.at(tx, ty) {
                let m = self.steps(tx, ty);
                std::sync::Arc::get_mut(&mut self.moves).unwrap()[k] = m;
            }
        }
        self.reach = Default::default();
        self.id = fresh();
    }
    /// What steps reach on this ground: the enterable tiles' strongly connected sets (Tarjan's, numbered as they
    /// complete, so a set reaches only itself and sets numbered before it) and the sets each reaches.
    fn reach(&self) -> &Reach {
        self.reach.get_or_init(|| {
            let (h, n) = (self.y1 - self.y0, self.moves.len());
            let next = |k: usize, d: usize| ((k as i32 / h + DIR8[d].0) * h + k as i32 % h + DIR8[d].1) as usize;
            // a step only ever enters an enterable tile, so the sets are of those alone
            let enterable: Vec<bool> = (0..n).map(|k| self.clip(self.x0 + k as i32 / h, self.y0 + k as i32 % h) & 0x12c0100 == 0).collect();
            let (mut index, mut low, mut set) = (vec![u32::MAX; n], vec![0u32; n], vec![u32::MAX; n]);
            let (mut on, mut stack, mut calls, mut count, mut sets) = (vec![false; n], Vec::new(), Vec::new(), 0u32, 0u32);
            for root in (0..n).filter(|&k| enterable[k]) {
                if index[root] != u32::MAX {
                    continue;
                }
                calls.push((root, 0usize));
                (index[root], low[root], on[root]) = (count, count, true);
                count += 1;
                stack.push(root);
                while let Some(&mut (v, ref mut d)) = calls.last_mut() {
                    if *d < 8 {
                        let dd = *d;
                        *d += 1;
                        if self.moves[v] >> dd & 1 == 0 {
                            continue;
                        }
                        let w = next(v, dd);
                        if index[w] == u32::MAX {
                            (index[w], low[w], on[w]) = (count, count, true);
                            count += 1;
                            stack.push(w);
                            calls.push((w, 0));
                        } else if on[w] {
                            low[v] = low[v].min(index[w]);
                        }
                        continue;
                    }
                    calls.pop();
                    if let Some(&(u, _)) = calls.last() {
                        low[u] = low[u].min(low[v]);
                    }
                    if low[v] == index[v] {
                        while let Some(w) = stack.pop() {
                            (on[w], set[w]) = (false, sets);
                            if w == v {
                                break;
                            }
                        }
                        sets += 1;
                    }
                }
            }
            let words = (sets as usize).div_ceil(64);
            let mut reached = vec![0u64; sets as usize * words];
            let mut tiles: Vec<usize> = (0..n).filter(|&k| set[k] != u32::MAX).collect();
            tiles.sort_by_key(|&k| set[k]);
            for &k in &tiles {
                let c = set[k] as usize;
                reached[c * words + c / 64] |= 1 << (c % 64);
                for d in (0..8).filter(|&d| self.moves[k] >> d & 1 != 0) {
                    let to = set[next(k, d)] as usize;
                    if to != c {
                        for w in 0..words {
                            reached[c * words + w] |= reached[to * words + w];
                        }
                    }
                }
            }
            std::sync::Arc::new(Reach { set, reached, words })
        })
    }
    /// A scenery's flags taken off tile (x, y) or put on it (ChunkFlags.removeFlag, addFlag; Stealing Creation's barriers):
    /// the clip and projectile bits `del` cleared, then `add` set. The ground's own copy is changed (copied first if shared).
    pub fn reflag(&mut self, x: i32, y: i32, del: (i32, i32), add: (i32, i32)) {
        let Some(k) = self.at(x, y) else { return };
        fn own(a: &mut std::sync::Arc<[i32]>) -> &mut [i32] {
            if std::sync::Arc::get_mut(a).is_none() {
                *a = a.to_vec().into();
            }
            std::sync::Arc::get_mut(a).unwrap()
        }
        let c = own(&mut self.clip);
        c[k] = (c[k] & !del.0) | add.0;
        let p = own(&mut self.pclip);
        p[k] = (p[k] & !del.1) | add.1;
        self.restep(x, y);
    }
    #[inline]
    fn at(&self, x: i32, y: i32) -> Option<usize> {
        (x >= self.x0 && x < self.x1 && y >= self.y0 && y < self.y1).then(|| (x - self.x0) as usize * (self.y1 - self.y0) as usize + (y - self.y0) as usize)
    }
    pub fn clip(&self, x: i32, y: i32) -> i32 {
        let Some(k) = self.at(x, y) else { return -1 };
        if self.nover > 0 {
            if let Some(o) = self.over[..self.nover].iter().find(|o| o.0 == k) {
                return o.1;
            }
        }
        self.clip[k]
    }
    pub fn pclip(&self, x: i32, y: i32) -> i32 {
        let Some(k) = self.at(x, y) else { return -1 };
        if self.nover > 0 {
            if let Some(o) = self.over[..self.nover].iter().find(|o| o.0 == k) {
                return o.2;
            }
        }
        self.pclip[k]
    }
}

pub const N: i32 = 0x12c0120;
pub const E: i32 = 0x12c0180;
pub const S: i32 = 0x12c0102;
pub const W: i32 = 0x12c0108;
/// a tile's wall flags alone (Pathfinder's PREVENT_* masks less the whole-tile blocks): CombatSwingHandler.canStepTowards' last step
pub const WALLS: i32 = 0xff;
pub const NE: i32 = 0x12c01e0;
pub const SE: i32 = 0x12c0183;
pub const SW: i32 = 0x12c010e;
pub const NW: i32 = 0x12c0138;

/// ProjectilePathfinder from tile a to tile b: the straight way open.
pub fn projectile(g: &Ground, a: (i32, i32), b: (i32, i32), close: bool) -> bool {
    let flagged = |x: i32, y: i32, f: i32| { let p = g.pclip(x, y); p & f != 0 || p & 0x20000 != 0 || g.clip(x, y) & 0x20000 != 0 };
    let (mut x, mut y) = a;
    let mut steps = 0;
    while (x, y) != b {
        let (sx, sy) = ((b.0 - x).signum(), (b.1 - y).signum());
        let blocked = match (sx, sy) {
            (0, 1) => flagged(x, y + 1, N),
            (0, -1) => flagged(x, y - 1, S),
            (1, 0) => flagged(x + 1, y, E),
            (-1, 0) => flagged(x - 1, y, W),
            (1, 1) => flagged(x + 1, y, E) || flagged(x, y + 1, N) || flagged(x + 1, y + 1, NE),
            (1, -1) => flagged(x + 1, y, E) || flagged(x, y - 1, S) || flagged(x + 1, y - 1, SE),
            (-1, 1) => flagged(x - 1, y, W) || flagged(x, y + 1, N) || flagged(x - 1, y + 1, NW),
            _ => flagged(x - 1, y, W) || flagged(x, y - 1, S) || flagged(x - 1, y - 1, SW),
        };
        if blocked {
            return false;
        }
        x += sx;
        y += sy;
        steps += 1;
    }
    !close || steps <= 1
}

/// CombatSwingHandler.isProjectileClipped: any tile of the one to any tile of the other.
pub fn clipped(g: &Ground, a: (i32, i32), sa: i32, v: (i32, i32), sv: i32, close: bool) -> bool {
    for x1 in 0..sa {
        for y1 in 0..sa {
            for x2 in 0..sv {
                for y2 in 0..sv {
                    if projectile(g, (a.0 + x1, a.1 + y1), (v.0 + x2, v.1 + y2), close) {
                        return true;
                    }
                }
            }
        }
    }
    false
}

pub fn standing_in(x: i32, y: i32, mx: i32, my: i32, dx: i32, dy: i32, sx: i32, sy: i32) -> bool {
    !(x >= sx + dx || mx + x <= dx || dy + sy <= y || y + my <= dy)
}

/// Pathfinder.canInteract (walkFlag 0).
pub fn can_interact(g: &Ground, x: i32, y: i32, size: i32, dx: i32, dy: i32, sx: i32, sy: i32) -> bool {
    if size > 1 {
        return standing_in(x, y, size, size, dx, dy, sx, sy) || interact_sized(g, x, y, size, size, dx, dy, sx, sy);
    }
    let flag = g.clip(x, y);
    let (cx, cy) = (dx + sx - 1, dy + sy - 1);
    (dx <= x && cx >= x && y >= dy && y <= cy)
        || (x == dx - 1 && dy <= y && y <= cy && flag & 0x8 == 0)
        || (x == cx + 1 && dy <= y && cy >= y && flag & 0x80 == 0)
        || (y == dy - 1 && dx <= x && cx >= x && flag & 0x2 == 0)
        || (y == cy + 1 && dx <= x && cx >= x && flag & 0x20 == 0)
}

pub fn interact_sized(g: &Ground, cur_x: i32, cur_y: i32, msx: i32, msy: i32, dx: i32, dy: i32, sx: i32, sy: i32) -> bool {
    let (fcy, fcx, tcx, tcy) = (cur_y + msy, cur_x + msx, sx + dx, sy + dy);
    if dx <= cur_x && cur_x < tcx {
        if dy == fcy {
            return (cur_x..tcx.min(fcx)).any(|x| g.clip(x, fcy - 1) & 0x2 == 0);
        } else if tcy == cur_y {
            return (cur_x..fcx.min(tcx)).any(|x| g.clip(x, cur_y) & 0x20 == 0);
        }
    } else if dx < fcx && tcx >= fcx {
        if fcy == dy {
            return (dx..fcx).any(|x| g.clip(x, fcy - 1) & 0x2 == 0);
        } else if tcy == cur_y {
            return (dx..fcx).any(|x| g.clip(x, cur_y) & 0x20 == 0);
        }
    } else if cur_y < dy || cur_y >= tcy {
        if fcy > dy && tcy >= fcy {
            if fcx == dx {
                return (dy..fcy).any(|y| g.clip(fcx - 1, y) & 0x8 == 0);
            } else if cur_x == tcx {
                return (dy..fcy).any(|y| g.clip(cur_x, y) & 0x80 == 0);
            }
        }
    } else if dx != fcx {
        if cur_x == tcx {
            return (cur_y..fcy.min(tcy)).any(|y| g.clip(cur_x, y) & 0x80 == 0);
        }
    } else {
        return (cur_y..fcy.min(tcy)).any(|y| g.clip(fcx - 1, y) & 0x8 == 0);
    }
    false
}

/// MovementPulse.findBorderLocation: where a mover standing in its target steps out to, or none.
pub fn border(g: &Ground, me: (i32, i32), ms: i32, dest: (i32, i32), ds: i32) -> Option<(i32, i32)> {
    let (cd, c) = ((dest.0 + (ds >> 1), dest.1 + (ds >> 1)), (me.0 + (ms >> 1), me.1 + (ms >> 1)));
    let (ox, oy) = ((c.0 - cd.0).abs(), (c.1 - cd.1).abs());
    // Direction.getLogicalDirection, as its value: 0 north, 1 east, 2 south, 3 west
    let mut dir = if ox > oy { if c.0 > cd.0 { 1 } else { 3 } } else if c.1 < cd.1 { 2 } else { 0 };
    let (dx, dy) = (me.0 - dest.0, me.1 - dest.1);
    'main: for _ in 0..4 {
        let amount = match dir { 0 => ds - dy, 1 => ds - dx, 2 => ms + dy, _ => ms + dx };
        for j in 0..amount {
            for k in 0..ms {
                let (t, f) = match dir { 0 => ((k, j + ms), N), 1 => ((j + ms, k), E), 2 => ((k, -(j + 1)), S), _ => ((-(j + 1), k), W) };
                if g.clip(me.0 + t.0, me.1 + t.1) & f != 0 {
                    dir = (dir + 1) & 3;
                    continue 'main;
                }
            }
        }
        let (sx, sy) = [(0, 1), (1, 0), (0, -1), (-1, 0)][dir as usize];
        return Some((me.0 + sx * amount, me.1 + sy * amount));
    }
    None
}

/// DumbPathfinder.find for a mover of `size` to an entity of `ds` at `end` (near: true).
pub fn dumb(g: &Ground, start: (i32, i32), size: i32, end: (i32, i32), ds: i32) -> (Vec<(i32, i32)>, bool) {
    let c = |x: i32, y: i32| g.clip(x, y);
    let (mut x, mut y) = start;
    let mut points = Vec::new();
    while (x, y) != end {
        // getDirection: the diagonal first, then its two parts
        let (ex, ey) = end;
        let (mut three, n) = if x == ex {
            ([(0, if y > ey { -1 } else { 1 }), (0, 0), (0, 0)], 1)
        } else if y == ey {
            ([(if x > ex { -1 } else { 1 }, 0), (0, 0), (0, 0)], 1)
        } else {
            let (sx, sy) = ((ex - x).signum(), (ey - y).signum());
            ([(sx, sy), (sx, 0), (0, sy)], 3)
        };
        let dirs = &mut three[..n];
        if ds != 0 {
            if can_interact(g, x, y, size, ex, ey, ds, ds) {
                break;
            }
            if dirs.len() > 1 && x + dirs[0].0 == ex && y + dirs[0].1 == ey {
                let l = dirs.len() - 1;
                dirs.swap(0, l);
            }
        }
        let mut found = false;
        for &(sx, sy) in dirs.iter() {
            let ok = match size {
                1 => match (sx, sy) {
                    (0, 1) => c(x, y + 1) & N == 0,
                    (1, 1) => c(x + 1, y) & E == 0 && c(x, y + 1) & N == 0 && c(x + 1, y + 1) & NE == 0,
                    (1, 0) => c(x + 1, y) & E == 0,
                    (1, -1) => c(x + 1, y) & E == 0 && c(x, y - 1) & S == 0 && c(x + 1, y - 1) & SE == 0,
                    (0, -1) => c(x, y - 1) & S == 0,
                    (-1, -1) => c(x - 1, y) & W == 0 && c(x, y - 1) & S == 0 && c(x - 1, y - 1) & SW == 0,
                    (-1, 0) => c(x - 1, y) & W == 0,
                    _ => c(x - 1, y) & W == 0 && c(x, y + 1) & N == 0 && c(x - 1, y + 1) & NW == 0,
                },
                _ => {
                    let s = size;
                    let all = |k: &dyn Fn(i32) -> bool| (1..s - 1).all(|i| k(i));
                    match (sx, sy) {
                        (0, 1) => c(x, y + s) & NW == 0 && c(x + s - 1, y + s) & NE == 0 && all(&|i| c(x + i, y + s) & 0x12c01f8 == 0),
                        (1, 1) => c(x + 1, y + s) & NW == 0 && c(x + s, y + s) & NE == 0 && c(x + s, y + 1) & SE == 0
                            && all(&|i| c(x + i + 1, y + s) & 0x12c01f8 == 0 && c(x + s, y + i + 1) & 0x12c01e3 == 0),
                        (1, 0) => c(x + s, y) & SE == 0 && c(x + s, y + s - 1) & NE == 0 && all(&|i| c(x + s, y + i) & 0x12c01e3 == 0),
                        (1, -1) => c(x + 1, y - 1) & SW == 0 && c(x + s, y + s - 2) & NE == 0 && c(x + s, y - 1) & SE == 0
                            && all(&|i| c(x + s, y + i - 1) & 0x12c01e3 == 0 && c(x + i + 1, y - 1) & 0x12c018f == 0),
                        (0, -1) => c(x, y - 1) & SW == 0 && c(x + s - 1, y - 1) & SE == 0 && all(&|i| c(x + i, y - 1) & 0x12c018f == 0),
                        (-1, -1) => c(x - 1, y + s - 2) & NW == 0 && c(x - 1, y - 1) & SW == 0 && c(x + s - 2, y - 1) & SE == 0
                            && all(&|i| c(x - 1, y + i - 1) & 0x12c013e == 0 && c(x + i - 1, y - 1) & 0x12c018f == 0),
                        (-1, 0) => c(x - 1, y) & SW == 0 && c(x - 1, y + s - 1) & NW == 0 && all(&|i| c(x - 1, y + i) & 0x12c013e == 0),
                        _ => c(x - 1, y + 1) & SW == 0 && c(x - 1, y + s) & NW == 0 && c(x, y + s) & NE == 0
                            && all(&|i| c(x - 1, y + i + 1) & 0x12c013e == 0 && c(x + i - 1, y + s) & 0x12c01f8 == 0),
                    }
                }
            };
            if ok {
                x += sx;
                y += sy;
                points.push((x, y));
                found = true;
                break;
            }
        }
        if !found {
            break;
        }
    }
    (points, true)
}

struct Scratch {
    via: Vec<i32>,
    cost: Vec<i32>,
    stamp: Vec<u32>,
    gen: u32,
    /// [smart]'s queue: a tile enters it once a search (when first reached), so it never holds more than the scene
    heap: Vec<(i32, i32)>,
}
thread_local! {
    static SCRATCH: RefCell<Scratch> = RefCell::new(Scratch { via: vec![0; 104 * 104], cost: vec![0; 104 * 104], stamp: vec![0; 104 * 104], gen: 0, heap: vec![(0, 0); 104 * 104] });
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

type Found = (Vec<(i32, i32)>, bool, bool);
type RouteKey = (u64, (i32, i32), (i32, i32), (i32, i32), i32, bool);
thread_local! {
    /// a thread's last searches, one a slot by a hash of what was asked: a player standing where it stood, after the
    /// same tile on the same flags, asks again each tick (most of Castle Wars' and the Fist of Guthix's searches)
    static ROUTES: RefCell<Vec<(RouteKey, Found)>> = RefCell::new(vec![((0, (0, 0), (0, 0), (0, 0), 0, false), (Vec::new(), false, false)); 1 << 16]);
}

/// A walk's reach (Pathfinder.SCENE_REACH): how far a player's own walk is searched and cut to, where [smart] and a
/// monster's keep the engine's 25 tiles.
pub const WALK_REACH: f64 = 48.0;

/// SmartPathfinder.find for a size 1 mover as Pathfinder.SMART searches it (A*, cut to 25 tiles): a search the engine
/// asks of Pathfinder.find itself, whoever it is for. To the tile `dest`, or with `ds` > 0 to where an entity of that
/// size standing on `dest` can be reached. (points, ok, near) The same question on the same ground is answered from a
/// thread's last searches.
pub fn smart(g: &Ground, start: (i32, i32), dest: (i32, i32), ds: i32) -> Found {
    routed(g, start, dest, ds, false)
}

/// A player's own walk (Pathfinder.WALK, what a player's MovementPulse searches with, a server bot's apart): [smart]
/// searched breadth first, as the game client walks a click, and cut to [WALK_REACH] tiles.
pub fn walk(g: &Ground, start: (i32, i32), dest: (i32, i32), ds: i32) -> Found {
    routed(g, start, dest, ds, true)
}

fn routed(g: &Ground, start: (i32, i32), dest: (i32, i32), ds: i32, walk: bool) -> Found {
    let key = (g.id, g.align, start, dest, ds, walk);
    let h = [g.id as i64, g.align.0 as i64, g.align.1 as i64, start.0 as i64, start.1 as i64, dest.0 as i64, dest.1 as i64, ds as i64, walk as i64]
        .iter().fold(0u64, |h, &v| (h ^ v as u64).wrapping_mul(0x9e37_79b9_7f4a_7c15));
    let slot = (h >> 48) as usize;
    if let Some(got) = ROUTES.with(|r| { let r = r.borrow(); (r[slot].0 == key).then(|| r[slot].1.clone()) }) {
        return got;
    }
    let out = search_smart(g, start, dest, ds, walk);
    ROUTES.with(|r| r.borrow_mut()[slot] = (key, out.clone()));
    out
}

fn search_smart(g: &Ground, start: (i32, i32), dest: (i32, i32), ds: i32, walk: bool) -> Found {
    let mut out = (Vec::new(), false, false);
    let mut end = dest;
    let (vx, vy) = ((dest.0 - start.0) as f64, (dest.1 - start.1) as f64);
    let mag = (vx * vx + vy * vy).sqrt();
    let far = if walk { WALK_REACH } else { 25.0 };
    if mag.floor() > far {
        if mag.floor() >= 50.0 {
            out.2 = true;
            return out;
        }
        end = (start.0 + (vx / mag * (far - 1.0)).floor() as i32, start.1 + (vy / mag * (far - 1.0)).floor() as i32);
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
        let Scratch { via, cost: costs, stamp, heap, .. } = s;
        let (heap, mut n) = (&mut heap[..], 0usize);
        // SAFETY of the unchecked reads and writes below: a tile index is of a scene tile (0..104 each way, the steps
        // leaving the scene masked off), so under 104 * 104, the arrays' length; a tile enters the heap once a search
        // (stamped as it does), so the heap's count never passes its length either
        assert!(stamp.len() == 104 * 104 && via.len() == 104 * 104 && costs.len() == 104 * 104 && heap.len() == 104 * 104);
        let at = |x: i32, y: i32| (x * 104 + y) as usize;
        let (ex, ey) = (48 + (end.0 + ox).rem_euclid(8), 48 + (end.1 + oy).rem_euclid(8));
        let prio = |p: i32| ((p & 0xff0000) >> 16) + (ex - ((p & 0xff00) >> 8)).abs().max((ey - (p & 0xff)).abs());
        // a binary heap's push and pop, as a Vec's (the order of tiles of one priority is the engine's)
        macro_rules! push {
            ($p:expr) => {{
                let (point, priority) = ($p, prio($p));
                let mut k = n;
                n += 1;
                while k > 0 {
                    let parent = (k - 1) >> 1;
                    let up = unsafe { *heap.get_unchecked(parent) };
                    if priority >= up.1 {
                        break;
                    }
                    unsafe { *heap.get_unchecked_mut(k) = up };
                    k = parent;
                }
                unsafe { *heap.get_unchecked_mut(k) = (point, priority) };
            }};
        }
        stamp[at(sx, sy)] = gen;
        via[at(sx, sy)] = 99;
        costs[at(sx, sy)] = 0;
        push!((sx << 8) | sy);
        let (mut cx, mut cy) = (sx, sy);
        let mut found = false;
        // A destination the search can never pop (outside its scene, a tile no step may enter: every step's flags hold
        // 0x12c0100 for the tile stepped to, or a tile steps from the start never reach) and no entity to reach: the
        // search cannot succeed and ends in the fallback below, which picks of the tiles within ten of the destination
        // that it reached at a cost under 100 the nearest (`off`), then the cheapest, then the first in its scan. A tile
        // reached later costs at least the queue's least priority less its heuristic (the heuristic is consistent), and
        // only a tile that steps from the start reach can be reached (`cands`). So the pick is settled, and the
        // search ends, once: every such tile is reached; or that least priority is 100 over the heuristic's largest in
        // the box; or no tile nearer than the best so far is left and none as near can come in at its cost or under. The
        // path and its flags are the whole search's.
        let in_scene = |x: i32, y: i32| x >= 0 && y >= 0 && x < 104 && y < 104;
        let reach = if ds == 0 { g.at(start.0, start.1).map(|k| (g.reach(), g.reach().from(g, k))) } else { None };
        let reachable = |x: i32, y: i32| {
            g.clip(x, y) & 0x12c0100 == 0
                && reach.as_ref().map_or(true, |(r, from)| g.at(x, y).map_or(true, |k| r.set[k] != u32::MAX && from[r.set[k] as usize / 64] >> (r.set[k] % 64) & 1 != 0))
        };
        let never = ds == 0 && (dx, dy) != (sx, sy) && (!in_scene(dx, dy) || !reachable(end.0, end.1));
        let in_box = |x: i32, y: i32| (x - dx).abs() <= 10 && (y - dy).abs() <= 10;
        // the fallback's distance from the destination's box (a tile's: size 0)
        let off = |x: i32, y: i32| {
            let ox = if x < dx { dx - x } else { x - dx + 1 };
            let oy = if y < dy { dy - y } else { y - dy + 1 };
            (ox * ox + oy * oy) as usize
        };
        let (mut want, mut settled) = (0, i32::MAX);
        let mut cands: Vec<(i32, i32)> = Vec::new();
        let mut left = [0u16; 2 * 11 * 11 + 1]; // tiles left to reach, by off
        let (mut best, mut below, mut near_h) = ((usize::MAX, 0), 0, None); // (off, cost) of the best so far; tiles left nearer; the heuristic's largest of those left as near
        if never {
            let mut hmax = 0;
            for x in (dx - 10).max(0)..=(dx + 10).min(103) {
                for y in (dy - 10).max(0)..=(dy + 10).min(103) {
                    hmax = hmax.max((ex - x).abs().max((ey - y).abs()));
                    if (x, y) != (sx, sy) && reachable(base.0 + x, base.1 + y) {
                        want += 1;
                        cands.push((x, y));
                        left[off(x, y)] += 1;
                    }
                }
            }
            settled = 100 + hmax;
            if in_box(sx, sy) {
                best = (off(sx, sy), 0);
                below = left[..best.0].iter().map(|&k| k as i32).sum();
            }
        }
        // A walk (checkSingleTraversal) reads its tiles in the order it reached them, from `head` on, each step costing
        // one; the A* (checkSingleTraversalAstar) takes its queue's least priority, a diagonal step costing two.
        let mut head = 0;
        while head < n {
            let (point, c);
            if walk {
                point = heap[head].0;
                c = costs[at((point & 0xff00) >> 8, point & 0xff)];
                // a failing walk's pick is settled as the A*'s is: every tile it could pick is reached; or a tile reached
                // from here on costs 100 or more (a walk reaches its tiles in the order of their cost); or none
                // nearer than the best so far is left and one reached from here on costs more than it
                if never && (want == 0 || c >= 99 || (below == 0 && best.0 != usize::MAX && c >= best.1)) {
                    break;
                }
                head += 1;
            } else {
                if never && (want == 0 || heap[0].1 >= settled) {
                    break;
                }
                if never && below == 0 && best.0 != usize::MAX {
                    let h = *near_h.get_or_insert_with(|| {
                        cands.iter().filter(|&&(x, y)| off(x, y) == best.0 && stamp[at(x, y)] != gen).map(|&(x, y)| (ex - x).abs().max((ey - y).abs())).max().unwrap_or(-1)
                    });
                    if h < 0 || heap[0].1 - h > best.1 {
                        break;
                    }
                }
                point = heap[0].0;
                n -= 1;
                let (lp, lprio) = heap[n];
                if n > 0 {
                    let h = &mut heap[..n];
                    let mut k = 0;
                    let half = n >> 1;
                    while k < half {
                        let mut child = 2 * k + 1;
                        if child + 1 < n && unsafe { h.get_unchecked(child).1 > h.get_unchecked(child + 1).1 } {
                            child += 1;
                        }
                        let down = unsafe { *h.get_unchecked(child) };
                        if lprio <= down.1 {
                            break;
                        }
                        unsafe { *h.get_unchecked_mut(k) = down };
                        k = child;
                    }
                    h[k] = (lp, lprio);
                }
                c = (point & 0xff0000) >> 16;
            }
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
            // the steps open from here, those leaving the scene off (a tile stamped this search has its via set, never 0)
            let mut open = g.at(ax, ay).map_or_else(|| g.steps(ax, ay), |k| g.moves[k]);
            if cx == 0 || cy == 0 || cx == 103 || cy == 103 {
                open &= (0..8).filter(|&d| in_scene(cx + DIR8[d].0, cy + DIR8[d].1)).fold(0, |m, d| m | 1 << d);
            }
            while open != 0 {
                let d = open.trailing_zeros() as usize;
                open &= open - 1;
                let (mx, my, flag, _) = DIR8[d];
                let (nx, ny) = (cx + mx, cy + my);
                let i = at(nx, ny);
                if unsafe { *stamp.get_unchecked(i) } == gen {
                    continue;
                }
                let cost = if walk { c + 1 } else { c + 1 + mx.abs() + my.abs() - 1 };
                unsafe {
                    *stamp.get_unchecked_mut(i) = gen;
                    *via.get_unchecked_mut(i) = flag;
                    *costs.get_unchecked_mut(i) = cost;
                }
                if never && in_box(nx, ny) {
                    want -= 1;
                    let o = off(nx, ny);
                    left[o] -= 1;
                    if o < best.0 {
                        below -= 1;
                    }
                    if cost < 100 && (o, cost) < best {
                        best = (o, cost);
                        below = left[..o].iter().map(|&k| k as i32).sum();
                        near_h = None;
                    }
                }
                if walk {
                    heap[n] = ((nx << 8) | ny, 0); // a tile enters once a search: the queue's count stays under its length
                    n += 1;
                } else {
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
                    if x < 0 || y < 0 || x >= 104 || y >= 104 || stamp[at(x, y)] != gen || costs[at(x, y)] >= 100 {
                        continue;
                    }
                    let ex = if x < dx { dx - x } else if x > dx + size - 1 { x - (dx + size - 1) } else { 0 };
                    let ey = if y < dy { dy - y } else if y > dy + size - 1 { y - (dy + size - 1) } else { 0 };
                    let total = ex * ex + ey * ey;
                    if total < full || (total == full && costs[at(x, y)] < this) {
                        full = total;
                        this = costs[at(x, y)];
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
            let v = via[at(cx, cy)];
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
/// each step checked along its footprint's leading edges). (points, ok, near)
pub fn smart_sized(g: &Ground, start: (i32, i32), dest: (i32, i32), ds: i32, size: i32) -> (Vec<(i32, i32)>, bool, bool) {
    if size < 2 {
        return smart(g, start, dest, ds);
    }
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
    let at = |x: i32, y: i32| (x * 104 + y) as usize;
    let mut via = vec![0i32; 104 * 104];
    let mut cost = vec![99_999_999i32; 104 * 104];
    let (mut qx, mut qy) = (vec![0i32; 4096], vec![0i32; 4096]);
    let (mut w, mut r) = (0usize, 0usize);
    macro_rules! check {
        ($x:expr, $y:expr, $dir:expr, $c:expr) => {{
            let (x, y, c) = ($x, $y, $c);
            if cost[at(x, y)] > c {
                (qx[w], qy[w]) = (x, y);
                via[at(x, y)] = $dir;
                cost[at(x, y)] = c;
                w = (w + 1) & 0xfff;
            }
        }};
    }
    check!(sx, sy, 99, 0);
    let f = |x: i32, y: i32| g.clip(x, y);
    let (mut cx, mut cy) = (sx, sy);
    let mut found = false;
    let s = size;
    while w != r {
        (cx, cy) = (qx[r], qy[r]);
        r = (r + 1) & 0xfff;
        if (cx, cy) == (dx, dy) {
            found = true;
            break;
        }
        let (ax, ay) = (base.0 + cx, base.1 + cy);
        if ds != 0 && can_interact(g, ax, ay, s, end.0, end.1, ds, ds) {
            found = true;
            break;
        }
        let c = cost[at(cx, cy)] + 1;
        let free = |x: i32, y: i32, m: i32| f(x, y) & m == 0;
        if cy > 0 && via[at(cx, cy - 1)] == 0 && free(ax, ay - 1, 0x12c010e) && free(ax + s - 1, ay - 1, 0x12c0183) && (1..s - 1).all(|i| free(ax + i, ay - 1, 0x12c018f)) {
            check!(cx, cy - 1, 1, c);
        }
        if cx > 0 && via[at(cx - 1, cy)] == 0 && free(ax - 1, ay, 0x12c010e) && free(ax - 1, ay + s - 1, 0x12c0138) && (1..s - 1).all(|i| free(ax - 1, ay + i, 0x12c013e)) {
            check!(cx - 1, cy, 2, c);
        }
        if cy < 102 && via[at(cx, cy + 1)] == 0 && free(ax, ay + s, 0x12c0138) && free(ax + s - 1, ay + s, 0x12c01e0) && (1..s - 1).all(|i| free(ax + i, ay + s, 0x12c01f8)) {
            check!(cx, cy + 1, 4, c);
        }
        if cx < 102 && via[at(cx + 1, cy)] == 0 && free(ax + s, ay, 0x12c0183) && free(ax + s, ay + s - 1, 0x12c01e0) && (1..s - 1).all(|i| free(ax + s, ay + i, 0x12c01e3)) {
            check!(cx + 1, cy, 8, c);
        }
        if cx > 0 && cy > 0 && via[at(cx - 1, cy - 1)] == 0 && free(ax - 1, ay + s - 2, 0x12c0138) && free(ax - 1, ay - 1, 0x12c010e) && free(ax + s - 2, ay - 1, 0x12c0183)
            && (1..s - 1).all(|i| free(ax - 1, ay + i - 1, 0x12c013e) && free(ax + i - 1, ay - 1, 0x12c018f)) {
            check!(cx - 1, cy - 1, 3, c);
        }
        if cx > 0 && cy < 102 && via[at(cx - 1, cy + 1)] == 0 && free(ax - 1, ay + 1, 0x12c010e) && free(ax - 1, ay + s, 0x12c0138) && free(ax, ay + s, 0x12c01e0)
            && (1..s - 1).all(|i| free(ax - 1, ay + i + 1, 0x12c013e) && free(ax + i - 1, ay + s, 0x12c01f8)) {
            check!(cx - 1, cy + 1, 6, c);
        }
        if cx < 102 && cy > 0 && via[at(cx + 1, cy - 1)] == 0 && free(ax + 1, ay - 1, 0x12c010e) && free(ax + s, ay - 1, 0x12c0183) && free(ax + s, ay + s - 2, 0x12c01e0)
            && (1..s - 1).all(|i| free(ax + s, ay + i - 1, 0x12c01e3) && free(ax + i + 1, ay - 1, 0x12c018f)) {
            check!(cx + 1, cy - 1, 9, c);
        }
        if cx < 102 && cy < 102 && via[at(cx + 1, cy + 1)] == 0 && free(ax + 1, ay + s, 0x12c0138) && free(ax + s, ay + s, 0x12c01e0) && free(ax + s, ay + 1, 0x12c0183)
            && (1..s - 1).all(|i| free(ax + i + 1, ay + s, 0x12c01f8) && free(ax + s, ay + i + 1, 0x12c01e3)) {
            check!(cx + 1, cy + 1, 12, c);
        }
    }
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
                    (full, this) = (total, cost[at(x, y)]);
                    (cx, cy) = (x, y);
                }
            }
        }
        if full == 1000 {
            return out;
        }
        out.2 = true;
    }
    let mut back = vec![(cx, cy)];
    while (cx, cy) != (sx, sy) {
        back.push((cx, cy));
        let v = via[at(cx, cy)];
        if v & 2 != 0 { cx += 1 } else if v & 8 != 0 { cx -= 1 }
        if v & 1 != 0 { cy += 1 } else if v & 4 != 0 { cy -= 1 }
    }
    out.0 = back.iter().rev().map(|&(x, y)| (base.0 + x, base.1 + y)).collect();
    out.1 = true;
    if end != dest {
        out.2 = true;
    }
    out
}

// ---- who fights ----

/// The steps a walking queue holds: a player's walk is cut to WALK_REACH tiles away and may wind on its way there.
pub const QUEUE: usize = 128;

/// A walking queue (WalkingQueue): its points, the first where the mover stood.
#[derive(Clone, Copy, Debug)]
pub struct Walker {
    pub x: i32,
    pub y: i32,
    pub queue: [Pt; QUEUE],
    pub qhead: usize,
    pub qlen: usize,
    pub moving: bool,
}

impl Walker {
    pub fn new(x: i32, y: i32) -> Walker {
        let mut w = Walker { x, y, queue: [Pt::default(); QUEUE], qhead: 0, qlen: 0, moving: false };
        w.reset();
        w
    }
    pub fn at(&self) -> (i32, i32) {
        (self.x, self.y)
    }
    /// WalkingQueue.updateTeleport: the queue reset where it stood (that one point, no step), then it stands at `to`
    pub fn teleport(&mut self, to: (i32, i32)) {
        self.reset();
        (self.x, self.y) = to;
        self.moving = false;
    }
    pub fn last(&self) -> Option<Step> {
        if self.qlen == 0 { None } else { Some(self.queue[(self.qhead + self.qlen - 1) % QUEUE].step()) }
    }
    pub fn reset(&mut self) {
        self.qhead = 0;
        self.qlen = 1;
        self.queue[0] = Pt::of(Step { x: self.x, y: self.y, dir: false, dx: 0, dy: 0 });
    }
    pub fn poll(&mut self) -> Option<Step> {
        if self.qlen == 0 {
            return None;
        }
        let s = self.queue[self.qhead].step();
        self.qhead = (self.qhead + 1) % QUEUE;
        self.qlen -= 1;
        Some(s)
    }
    pub fn has_path(&self) -> bool {
        self.qlen > 0
    }
    pub fn add_path(&mut self, x: i32, y: i32) {
        let Some(p) = self.last() else { return };
        let (mut dx, mut dy) = (x - p.x, y - p.y);
        for _ in 0..dx.abs().max(dy.abs()) {
            dx -= dx.signum();
            dy -= dy.signum();
            let last = self.last().unwrap();
            if self.qlen < QUEUE {
                self.queue[(self.qhead + self.qlen) % QUEUE] = Pt::of(Step { x: x - dx, y: y - dy, dir: true, dx: x - dx - last.x, dy: y - dy - last.y });
                self.qlen += 1;
            }
        }
    }
    /// WalkingQueue.update for a walker that never runs.
    pub fn walk(&mut self) {
        self.moving = false;
        let Some(mut p) = self.poll() else { return };
        if !p.dir {
            match self.poll() {
                Some(n) => p = n,
                None => return,
            }
        }
        if !p.dir {
            return;
        }
        self.x += p.dx;
        self.y += p.dy;
        self.moving = true;
    }
}

/// A combat pulse's state (CombatPulse and its MovementPulse).
#[derive(Clone, Copy, Debug)]
pub struct Combat {
    pub running: bool,
    /// its victim: 0 the player, k > 0 the cave's k-th monster (by `Mob::key`), -1 none
    pub victim: i32,
    pub next_attack: i32,
    pub timeout: i32,
    pub prev: Option<(i32, i32)>,
    pub interact: Option<(i32, i32)>,
    pub truncated: bool,
}

impl Default for Combat {
    fn default() -> Self {
        Combat { running: false, victim: -1, next_attack: -1, timeout: 0, prev: None, interact: None, truncated: false }
    }
}

// ---- the terrain view and the one-tile step (R30: platform.rl.Terrain) ----

/// RegionManager.isTeleportPermitted: a tile with a way in from some side.
pub fn permitted(g: &Ground, (x, y): (i32, i32)) -> bool {
    let f = g.clip(x, y);
    f & S == 0 || f & W == 0 || f & N == 0 || f & E == 0
}

/// The tile head's directions after its "none": north, north-east, east, south-east, south, south-west, west,
/// north-west (pvm_survival's step order).
pub const COMPASS: [(i32, i32); 8] = [(0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1)];
/// A terrain view's columns a tile (Terrain.BITS) and in all (where the player stands, then COMPASS's eight).
pub const TERRAIN_BITS: usize = 5;
pub const TERRAIN: usize = 9 * TERRAIN_BITS;

/// Whether a one-tile step from `at` by `d` is open (DumbPathfinder's size-1 checks: Terrain.open).
pub fn step_open(g: &Ground, at: (i32, i32), d: (i32, i32)) -> bool {
    let c = |x: i32, y: i32| g.clip(x, y);
    let (x, y) = at;
    match d {
        (0, 1) => c(x, y + 1) & N == 0,
        (1, 1) => c(x + 1, y) & E == 0 && c(x, y + 1) & N == 0 && c(x + 1, y + 1) & NE == 0,
        (1, 0) => c(x + 1, y) & E == 0,
        (1, -1) => c(x + 1, y) & E == 0 && c(x, y - 1) & S == 0 && c(x + 1, y - 1) & SE == 0,
        (0, -1) => c(x, y - 1) & S == 0,
        (-1, -1) => c(x - 1, y) & W == 0 && c(x, y - 1) & S == 0 && c(x - 1, y - 1) & SW == 0,
        (-1, 0) => c(x - 1, y) & W == 0,
        (-1, 1) => c(x - 1, y) & W == 0 && c(x, y + 1) & N == 0 && c(x - 1, y + 1) & NW == 0,
        _ => false,
    }
}

/// The tile head's option `k` (1-8: COMPASS; a seat's act passes it after the move) from `me`: the tile a step that
/// way, when the step is open (Terrain.tile).
pub fn tile_to(g: &Ground, me: (i32, i32), k: Option<&i32>) -> Option<(i32, i32)> {
    let d = COMPASS[(*k.filter(|k| (1..=8).contains(*k))? - 1) as usize];
    step_open(g, me, d).then_some((me.0 + d.0, me.1 + d.1))
}

/// Tile `t` is next to the footprint of size `s` at `f` on a side (not a corner, not under it).
pub fn beside(t: (i32, i32), f: (i32, i32), s: i32) -> bool {
    let in_x = t.0 >= f.0 && t.0 < f.0 + s;
    let in_y = t.1 >= f.1 && t.1 < f.1 + s;
    (in_x && (t.1 == f.1 - 1 || t.1 == f.1 + s)) || (in_y && (t.0 == f.0 - 1 || t.0 == f.0 + s))
}

/// The tiles from `t` to the nearest tile of the footprint of size `s` at `f` (0 under it).
pub fn off(t: (i32, i32), f: (i32, i32), s: i32) -> i32 {
    let dx = 0.max((f.0 - t.0).max(t.0 - (f.0 + s - 1)));
    let dy = 0.max((f.1 - t.1).max(t.1 - (f.1 + s - 1)));
    dx.max(dy)
}

/// Terrain.view: for where the player stands (`me`) and each tile a step away (COMPASS), five bits: the step there is
/// open (1 where it stands); the foe (`foe`: its south-west tile and size; none: these four 0) would melee a player
/// there from where it stands (beside it, Pathfinder.canInteract); its projectile reaches there
/// (isProjectileClipped); its dumb chase from where it stands (DumbPathfinder toward that tile) ends beside it; the
/// player's attack reaches it from there (`range` 0: melee as the foe's; else 1..range tiles off its footprint with the
/// projectile clear). The same view on the same ground is answered from a thread's last ones (a seat reads it at each
/// observation, often from where it stood).
pub fn terrain(g: &Ground, me: (i32, i32), foe: Option<((i32, i32), i32)>, range: i32, out: &mut [f32]) {
    type Key = (u64, (i32, i32), (i32, i32), (i32, i32));
    thread_local! {
        static VIEWS: RefCell<Vec<(Key, [f32; TERRAIN])>> = RefCell::new(vec![((0, (0, 0), (0, 0), (0, 0)), [0.0; TERRAIN]); 1 << 10]);
    }
    let (f, s) = foe.unwrap_or(((0, 0), -1));
    let key = (g.id, me, f, (s, range));
    let h = [g.id as i64, me.0 as i64, me.1 as i64, f.0 as i64, f.1 as i64, s as i64, range as i64]
        .iter().fold(0u64, |h, &v| (h ^ v as u64).wrapping_mul(0x9e37_79b9_7f4a_7c15));
    let slot = (h >> 54) as usize;
    let out = &mut out[..TERRAIN];
    if VIEWS.with(|v| { let v = v.borrow(); (v[slot].0 == key).then(|| out.copy_from_slice(&v[slot].1)).is_some() }) {
        return;
    }
    view(g, me, foe, range, out);
    VIEWS.with(|v| v.borrow_mut()[slot] = (key, out.try_into().unwrap()));
}

fn view(g: &Ground, me: (i32, i32), foe: Option<((i32, i32), i32)>, range: i32, out: &mut [f32]) {
    for k in 0..9 {
        let (t, open) = if k == 0 {
            (me, true)
        } else {
            let d = COMPASS[k - 1];
            ((me.0 + d.0, me.1 + d.1), step_open(g, me, d))
        };
        let o = &mut out[k * TERRAIN_BITS..(k + 1) * TERRAIN_BITS];
        o.fill(0.0);
        o[0] = open as i32 as f32;
        let Some((f, s)) = foe else { continue };
        let melee = beside(t, f, s) && can_interact(g, t.0, t.1, 1, f.0, f.1, s, s);
        o[1] = melee as i32 as f32;
        o[2] = clipped(g, f, s, t, 1, false) as i32 as f32;
        let (points, _) = dumb(g, f, s, t, 1);
        o[3] = beside(t, points.last().copied().unwrap_or(f), s) as i32 as f32;
        let reach = if range == 0 { melee } else { (1..=range).contains(&off(t, f, s)) && clipped(g, t, 1, f, s, false) };
        o[4] = reach as i32 as f32;
    }
}

