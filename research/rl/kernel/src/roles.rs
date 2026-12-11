//! Roles in a team minigame (R21; platform.rl.Roles): a game's role table as its golden data writes it (`role k name
//! kit` and `mix name weight shares...` lines: each role's kit by its name, the team mixes rosters come from), a team's
//! roster drawn from the mixes, and the role token a seat's row carries (a one-hot over the table). The draw is the
//! kernel's own option (the engine takes rosters as given): a mix by its weight, each role's count its share of the team
//! by largest remainder (ties to the earlier role), the roles shuffled over the team's seats.

use crate::duel::kit_id;
use crate::rng::JavaRandom;

#[derive(Clone, Debug)]
pub struct Role {
    pub name: String,
    /// its kit's kernel id (duel::KIT_NAMES)
    pub kit: i8,
}

#[derive(Clone, Debug)]
pub struct Mix {
    pub name: String,
    pub weight: i32,
    pub shares: Vec<f64>,
}

#[derive(Clone, Debug, Default)]
pub struct Table {
    pub roles: Vec<Role>,
    pub mixes: Vec<Mix>,
}

impl Table {
    /// The table in a golden data file's `role` and `mix` lines.
    pub fn read(text: &str) -> Table {
        let mut t = Table::default();
        for line in text.lines() {
            let w: Vec<&str> = line.split_whitespace().collect();
            match w.first() {
                Some(&"role") => {
                    assert_eq!(w[1].parse::<usize>().unwrap(), t.roles.len(), "roles in order");
                    let kit = kit_id(w[3]);
                    assert!(kit >= 0, "role {}'s kit {} is no kernel kit", w[2], w[3]);
                    t.roles.push(Role { name: w[2].to_string(), kit });
                }
                Some(&"mix") => t.mixes.push(Mix { name: w[1].to_string(), weight: w[2].parse().unwrap(), shares: w[3..].iter().map(|x| x.parse().unwrap()).collect() }),
                _ => {}
            }
        }
        assert!(t.mixes.iter().all(|m| m.shares.len() == t.roles.len()), "a mix's shares are one a role");
        t
    }

    pub fn index(&self, name: &str) -> Option<usize> {
        self.roles.iter().position(|r| r.name == name)
    }

    /// A team of `n` seats' roles: a mix drawn by weight, its counts by largest remainder, shuffled over the seats.
    pub fn draw(&self, n: usize, rng: &mut JavaRandom) -> Vec<i8> {
        let total: i32 = self.mixes.iter().map(|m| m.weight).sum();
        let mut x = rng.next_int(total);
        let m = self.mixes.iter().find(|m| {
            x -= m.weight;
            x < 0
        }).unwrap();
        let exact: Vec<f64> = m.shares.iter().map(|s| s * n as f64).collect();
        let mut counts: Vec<usize> = exact.iter().map(|e| e.floor() as usize).collect();
        let mut order: Vec<usize> = (0..counts.len()).collect();
        order.sort_by(|&a, &b| (exact[b] - exact[b].floor()).partial_cmp(&(exact[a] - exact[a].floor())).unwrap().then(a.cmp(&b)));
        let short = n - counts.iter().sum::<usize>();
        for &k in order.iter().take(short) {
            counts[k] += 1;
        }
        let mut out: Vec<i8> = counts.iter().enumerate().flat_map(|(k, &c)| std::iter::repeat(k as i8).take(c)).collect();
        for i in (1..out.len()).rev() {
            let j = rng.next_int(i as i32 + 1) as usize;
            out.swap(i, j);
        }
        out
    }

    /// The role token into `out` (one column a role): 1 at `role`, 0 elsewhere (all 0 for none, -1).
    pub fn token(&self, role: i8, out: &mut [f64]) {
        for (k, x) in out.iter_mut().enumerate().take(self.roles.len()) {
            *x = if k as i8 == role { 1.0 } else { 0.0 };
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn table() -> Table {
        Table::read("role 0 a pure\nrole 1 b nh\nrole 2 c main\nmix one 1 0.5 0.3 0.2\nmix two 1 0 0 1\n")
    }

    #[test]
    fn a_draw_fills_the_team_by_its_mix_and_a_token_is_one_hot() {
        let t = table();
        let mut rng = JavaRandom::new(7);
        for n in [1, 2, 5, 10, 25] {
            for _ in 0..20 {
                let r = t.draw(n, &mut rng);
                assert_eq!(r.len(), n);
                let c = |k: i8| r.iter().filter(|&&x| x == k).count();
                // either mix: all c, or a half a's (by largest remainder) and the rest b's and c's
                assert!(c(2) == n || (c(0) as f64 - 0.5 * n as f64).abs() <= 1.0, "{n}: {r:?}");
            }
        }
        let mut out = [9.0; 3];
        t.token(1, &mut out);
        assert_eq!(out, [0.0, 1.0, 0.0]);
        t.token(-1, &mut out);
        assert_eq!(out, [0.0; 3]);
    }
}
