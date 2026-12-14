//! The engine's generators, bit for bit: java.util.Random (RandomFunction.RANDOM and Math.random()) and
//! ThreadLocalRandom (Kotlin's Random on the JVM), so a forced-roll fight (platform.rl.Rolls) replays here.

const MULT: u64 = 0x5DEECE66D;
const MASK: u64 = (1 << 48) - 1;

/// SplitMix64's finaliser, as platform.rl.Seed.mix.
pub fn mix(z0: i64) -> i64 {
    let mut z = (z0 as u64).wrapping_mul(0x9E3779B97F4A7C15);
    z = (z ^ (z >> 30)).wrapping_mul(0xBF58476D1CE4E5B9);
    z = (z ^ (z >> 27)).wrapping_mul(0x94D049BB133111EB);
    (z ^ (z >> 31)) as i64
}

#[derive(Clone, Copy, Debug, Default)]
pub struct JavaRandom {
    pub s: u64,
}

impl JavaRandom {
    pub fn new(seed: i64) -> Self {
        Self { s: (seed as u64 ^ MULT) & MASK }
    }
    #[cfg_attr(feature = "draws", track_caller)]
    fn next(&mut self, bits: u32) -> i32 {
        self.s = self.s.wrapping_mul(MULT).wrapping_add(0xB) & MASK;
        #[cfg(feature = "draws")]
        draws::drew(self.s, bits, std::panic::Location::caller());
        (self.s >> (48 - bits)) as u32 as i32
    }
    #[cfg_attr(feature = "draws", track_caller)]
    pub fn next_int(&mut self, bound: i32) -> i32 {
        let mut r = self.next(31);
        let m = bound - 1;
        if bound & m == 0 {
            return ((bound as i64 * r as i64) >> 31) as i32;
        }
        let mut u = r;
        loop {
            r = u % bound;
            if u.wrapping_sub(r).wrapping_add(m) >= 0 {
                return r;
            }
            u = self.next(31);
        }
    }
    #[cfg_attr(feature = "draws", track_caller)]
    pub fn next_double(&mut self) -> f64 {
        let a = (self.next(26) as i64) << 27;
        (a + self.next(27) as i64) as f64 * (1.0 / (1u64 << 53) as f64)
    }
    /// Random.nextBoolean (RandomFunction.nextBool).
    #[cfg_attr(feature = "draws", track_caller)]
    pub fn next_bool(&mut self) -> bool {
        self.next(1) != 0
    }
    /// RandomFunction.random(max): 0 without a draw when max <= 0.
    #[cfg_attr(feature = "draws", track_caller)]
    pub fn random(&mut self, max: i32) -> i32 {
        if max <= 0 {
            0
        } else {
            self.next_int(max)
        }
    }
    /// RandomFunction.random(a, b).
    #[cfg_attr(feature = "draws", track_caller)]
    pub fn random2(&mut self, a: i32, b: i32) -> i32 {
        let n = (b - a).abs();
        a.min(b) + if n == 0 { 0 } else { self.random(n) }
    }
}

/// The draws' log, kept with the `draws` feature for a golden test's KERNEL_DRAWS (the world's log of the same game,
/// platform.rl.Rolls.draws by the server's -Dkernel.draws): each draw of a JavaRandom as `<tick> <who> <state> <bits>
/// <caller>`, who the world index of the player whose draw it is ([who]: a swing's, a hit's, a player's tick; none -1),
/// the state the generator's after it. [check] holds each step's draws to the world's: the first state the two draw
/// for another player (the kernel's -1 matching any) or other bits, or that one side draws and the other does not, is
/// where they part. Without the
/// feature every call here is nothing.
pub mod draws {
    #[cfg(feature = "draws")]
    use std::cell::{Cell, RefCell};
    #[cfg(feature = "draws")]
    use std::collections::HashMap;

    #[cfg(feature = "draws")]
    thread_local! {
        static LOG: RefCell<Option<Vec<String>>> = const { RefCell::new(None) };
        static AT: Cell<(i32, i32)> = const { Cell::new((0, -1)) };
        static WORLD: RefCell<HashMap<(usize, usize), Vec<String>>> = RefCell::new(HashMap::new());
    }

    #[cfg(feature = "draws")]
    pub(crate) fn drew(s: u64, bits: u32, at: &std::panic::Location) {
        LOG.with(|l| {
            if let Some(l) = l.borrow_mut().as_mut() {
                let (tick, who) = AT.with(|a| a.get());
                l.push(format!("{tick} {who} {s:x} {bits} {}:{}", at.file().rsplit('/').next().unwrap(), at.line()));
            }
        });
    }

    /// The tick the draws fall in.
    #[inline(always)]
    pub fn tick(_t: i32) {
        #[cfg(feature = "draws")]
        AT.with(|a| a.set((_t, a.get().1)));
    }

    /// Whose the draws are from here: a player's world index, or -1.
    #[inline(always)]
    pub fn who(_w: i32) {
        #[cfg(feature = "draws")]
        AT.with(|a| a.set((a.get().0, _w)));
    }

    /// Starts the log when KERNEL_DRAWS names the world's (`g <game> <step>` heads each step's draws there).
    pub fn open() {
        #[cfg(feature = "draws")]
        if let Ok(p) = std::env::var("KERNEL_DRAWS") {
            let text = std::fs::read_to_string(&p).unwrap_or_else(|e| panic!("KERNEL_DRAWS {p}: {e}"));
            let mut world = HashMap::new();
            let mut at = (usize::MAX, 0);
            for l in text.lines() {
                if let Some(g) = l.strip_prefix("g ") {
                    let v: Vec<usize> = g.split(' ').map(|x| x.parse().unwrap()).collect();
                    at = (v[0], v[1]);
                    world.insert(at, Vec::new());
                } else if !l.starts_with('#') {
                    world.get_mut(&at).unwrap().push(l.to_string()); // `#`: a note of the world's among its draws
                }
            }
            WORLD.with(|w| *w.borrow_mut() = world);
            LOG.with(|l| *l.borrow_mut() = Some(Vec::new()));
        }
        #[cfg(not(feature = "draws"))]
        if std::env::var("KERNEL_DRAWS").is_ok() {
            panic!("KERNEL_DRAWS needs the draws feature: cargo test --release --features draws");
        }
    }

    /// Holds the draws since the last call, game `_game`'s step `_step`'s, to the world's (nothing when [open] found no
    /// log): a panic names the first that parts, with both sides' draws of the step.
    pub fn check(_game: usize, _step: usize) {
        #[cfg(feature = "draws")]
        {
            let Some(ours) = LOG.with(|l| l.borrow_mut().as_mut().map(std::mem::take)) else { return };
            let theirs = WORLD.with(|w| w.borrow().get(&(_game, _step)).cloned().unwrap_or_default());
            let key = |l: &String| -> (String, (String, String)) {
                let f: Vec<&str> = l.splitn(5, ' ').collect();
                (f[2].to_string(), (f[1].to_string(), f[3].to_string()))
            };
            let mine: HashMap<String, (String, String)> = ours.iter().map(key).collect();
            let world: HashMap<String, (String, String)> = theirs.iter().map(key).collect();
            // a draw the kernel gives no player (-1: a reset's, the clock's) is the world's whoever's scope it falls in
            let same = |w: &(String, String), m: &(String, String)| w.1 == m.1 && (m.0 == "-1" || w.0 == m.0);
            let part = theirs.iter().find(|l| { let (s, w) = key(l); !mine.get(&s).is_some_and(|m| same(&w, m)) }).map(|l| format!("the world's {l}"))
                .or_else(|| ours.iter().find(|l| !world.contains_key(&key(l).0)).map(|l| format!("the kernel's {l}, the world's none")));
            if let Some(part) = part {
                panic!("game {_game} step {_step}: the draws part at {part}\nthe world's ({}):\n{}\nthe kernel's ({}):\n{}", theirs.len(), theirs.join("\n"), ours.len(), ours.join("\n"));
            }
        }
    }
}

/// java.util.concurrent.ThreadLocalRandom by its seed.
#[derive(Clone, Copy, Debug, Default)]
pub struct Tlr {
    pub s: u64,
}

impl Tlr {
    fn next_seed(&mut self) -> u64 {
        self.s = self.s.wrapping_add(0x9E3779B97F4A7C15);
        self.s
    }
    fn mix32(mut z: u64) -> i32 {
        z = (z ^ (z >> 33)).wrapping_mul(0xff51afd7ed558ccd);
        (((z ^ (z >> 33)).wrapping_mul(0xc4ceb9fe1a85ec53)) >> 32) as u32 as i32
    }
    fn mix64(mut z: u64) -> u64 {
        z = (z ^ (z >> 33)).wrapping_mul(0xff51afd7ed558ccd);
        z = (z ^ (z >> 33)).wrapping_mul(0xc4ceb9fe1a85ec53);
        z ^ (z >> 33)
    }
    fn int(&mut self) -> i32 {
        let s = self.next_seed();
        Self::mix32(s)
    }
    pub fn next_int(&mut self, bound: i32) -> i32 {
        let mut r = self.int();
        let m = bound - 1;
        if bound & m == 0 {
            return r & m;
        }
        let mut u = ((r as u32) >> 1) as i32;
        loop {
            r = u % bound;
            if u.wrapping_add(m).wrapping_sub(r) >= 0 {
                return r;
            }
            u = ((self.int() as u32) >> 1) as i32;
        }
    }
    /// nextInt(origin, bound), origin < bound.
    pub fn range(&mut self, origin: i32, bound: i32) -> i32 {
        origin + self.next_int(bound - origin)
    }
    pub fn next_double(&mut self) -> f64 {
        let s = self.next_seed();
        (Self::mix64(s) >> 11) as f64 * (1.0 / (1u64 << 53) as f64)
    }
    pub fn next_bool(&mut self) -> bool {
        self.int() < 0
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// java.util.Random(42): its first draws, as the JDK prints them.
    #[test]
    fn java_random_is_the_jdks() {
        let mut r = JavaRandom::new(42);
        assert_eq!([r.next_int(10), r.next_int(10), r.next_int(10)], [0, 3, 8]);
        let mut r = JavaRandom::new(42);
        assert_eq!(r.next_double(), 0.7275636800328681);
    }
}
