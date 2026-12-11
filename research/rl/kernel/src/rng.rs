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
    fn next(&mut self, bits: u32) -> i32 {
        self.s = self.s.wrapping_mul(MULT).wrapping_add(0xB) & MASK;
        (self.s >> (48 - bits)) as u32 as i32
    }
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
    pub fn next_double(&mut self) -> f64 {
        let a = (self.next(26) as i64) << 27;
        (a + self.next(27) as i64) as f64 * (1.0 / (1u64 << 53) as f64)
    }
    /// Random.nextBoolean (RandomFunction.nextBool).
    pub fn next_bool(&mut self) -> bool {
        self.next(1) != 0
    }
    /// RandomFunction.random(max): 0 without a draw when max <= 0.
    pub fn random(&mut self, max: i32) -> i32 {
        if max <= 0 {
            0
        } else {
            self.next_int(max)
        }
    }
    /// RandomFunction.random(a, b).
    pub fn random2(&mut self, a: i32, b: i32) -> i32 {
        let n = (b - a).abs();
        a.min(b) + if n == 0 { 0 } else { self.random(n) }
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
