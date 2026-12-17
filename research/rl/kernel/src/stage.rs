//! The team fights as the seat reads them (platform.rl.Team.Stage): the Kalphite King's lair (kk.rs) and Rise of the
//! Six (six.rs), each a [Lair] that also answers [Stage], over one pvm::Fight a team (seat.rs's Party). What a stage
//! answers is what Team.Stage asks its content: who is in the fight and in what order, its marks, who is held and
//! for how long, the fight's own state columns, which NPC a hit wastes, which a player may fight from where it stands,
//! where each move head's option goes, the kill and what it still needs. The `team` and `hazard` entries
//! (Team.team, Team.hazard) are built here from those answers.

use crate::path::{cheb, permitted, Ground, COMPASS};
use crate::pvm::Fight;

/// The teammates the `team` entry shows (Team.MATES).
pub const MATES: usize = 3;
/// Team.BUDGET: a fight's ticks; Team.LEG: what a death or a leave costs the seat, in ticks at the hour's price.
pub const BUDGET: i32 = 3000;
pub const LEG: i32 = 400;
pub const TEAM_COLS: usize = 6 * MATES + 2;
pub const HAZARD_COLS: usize = 9 * 2 + 9 + 13;

/// A danger on the floor (content.boss.Mark): a tile, the radius round it, the tick it lands, the most it does.
#[derive(Clone, Copy, Debug)]
pub struct Mark {
    pub tile: (i32, i32),
    pub radius: i32,
    pub lands: i32,
    pub max: i32,
}

impl Mark {
    pub fn covers(&self, l: (i32, i32)) -> bool {
        (self.tile.0 - l.0).abs() <= self.radius && (self.tile.1 - l.1).abs() <= self.radius
    }
}

/// content.boss.hitpoints: a team boss's `n` hitpoints at 2009's attack speed, as many times more as `f`'s players attack
/// faster.
pub fn hitpoints(f: &Fight, n: i32) -> i32 {
    (n as f64 * f.cfg.attack_speed.max(1.0)).round() as i32
}

/// A team fight's content as Team.Stage reads it; `i` a party player's place, `s` an NPC slot.
pub trait Stage: Sync {
    /// the fight's players in the order the content holds them (its LinkedHashSet: as they came in)
    fn players(&self, f: &Fight) -> Vec<usize>;
    /// party player `i` came into the fight (Stage.join) or went out of it (a death, a leave: Team.clear)
    fn joined(&self, f: &mut Fight, i: usize);
    fn left_fight(&self, f: &mut Fight, i: usize);
    /// a new instance (the content's open()): the old one's NPCs and state gone, nobody in it
    fn open(&self, f: &mut Fight);
    /// its NPCs risen (the content's begin(), once its first player is in)
    fn begin(&self, f: &mut Fight);
    fn begun(&self, f: &Fight) -> bool;
    /// the tick the instance opened (Team.Room.started)
    fn started(&self, f: &Fight) -> i32;
    fn marks(&self, f: &Fight) -> Vec<Mark>;
    /// the ticks `i` is still held in place; 0 free
    fn held_ticks(&self, f: &Fight, i: usize) -> i32;
    /// the ticks a shadow still follows `i`; 0 none
    fn followed(&self, _f: &Fight, _i: usize) -> i32 {
        0
    }
    /// the held player the rest of the team frees
    fn freed(&self, f: &Fight) -> Option<usize>;
    /// Team's STATE columns for `i`
    fn state(&self, f: &Fight, i: usize) -> [f64; 13];
    fn shielded(&self, f: &Fight, s: usize) -> bool;
    /// the styles the boss attacks in now (melee, ranged, magic)
    fn styles(&self, f: &Fight) -> [bool; 3];
    fn won(&self, f: &Fight) -> bool;
    /// the hitpoints the kill still has to take off boss `s` (s < the kings)
    fn left(&self, f: &Fight, s: usize) -> i32;
    /// the hitpoints of the whole kill at the players' attack speed ([hitpoints])
    fn whole(&self, f: &Fight) -> i32;
    /// the content ended the fight (a kill, or nobody left in it)
    fn over(&self, f: &Fight) -> bool;
    /// one life a fight: a seat that died waits outside till it ends
    fn one_life(&self) -> bool {
        false
    }
    /// where the move head's option `m` takes the player in focus (before the not-already-there filter)
    fn destination(&self, f: &Fight, m: i32) -> Option<(i32, i32)>;
    /// whether move `m` is one the stage makes itself (the Six's portal: a click, not a walk), and making it
    fn clicks(&self, _m: i32) -> bool {
        false
    }
    fn click(&self, _f: &mut Fight, _m: i32) -> bool {
        false
    }
    /// Team.Room.fallen: party player `i` died in this instance
    fn fallen(&self, f: &Fight, i: usize) -> bool;
    fn fall(&self, f: &mut Fight, i: usize);
}

fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}

impl Fight {
    /// The fight's stage, where its lair is a team fight's.
    pub fn stage(&self) -> Option<&'static dyn Stage> {
        self.lair.stage()
    }

    /// The instance's NPCs gone for a new one (the old one's end): their pulses and every hit in flight dropped, each
    /// player's pulses kept.
    pub fn reopen(&mut self) {
        use crate::pvm::Pulse;
        self.n = 0;
        self.slots = [None; crate::pvm::TEAM_SLOTS];
        let old = self.q;
        self.q = crate::duel::Line::new(Pulse::Hit(0));
        for j in 0..old.len() {
            match old.get(j) {
                e @ (Pulse::Combat(100..) | Pulse::Walk(..) | Pulse::Item(..)) => self.q.push(e),
                _ => {}
            }
        }
        for h in self.hits.iter_mut() {
            h.live = false;
        }
        for i in 0..self.np {
            self.focus(i);
            if self.p.c.victim > 0 {
                self.p.stop_combat();
            }
        }
    }

    /// Team.clear: the nearest open tile to the player in focus under none of `marks` (its own when it stands clear); none
    /// within 8.
    pub fn clear_of(&self, g: &Ground, marks: &[Mark]) -> Option<(i32, i32)> {
        let at = self.p.w.at();
        if marks.iter().all(|m| !m.covers(at)) {
            return Some(at);
        }
        for r in 1..=8i32 {
            for dx in -r..=r {
                for dy in -r..=r {
                    if dx.abs().max(dy.abs()) != r {
                        continue;
                    }
                    let t = (at.0 + dx, at.1 + dy);
                    if marks.iter().all(|m| !m.covers(t)) && permitted(g, t) {
                        return Some(t);
                    }
                }
            }
        }
        None
    }

    /// Team.away: `d` tiles off mob `k`'s footprint on the line from its middle through the player in focus (nearer where
    /// that is not open).
    pub fn away_from(&self, g: &Ground, k: usize, d: i32) -> Option<(i32, i32)> {
        let m = &self.mobs[k];
        let half = m.size / 2;
        let c = (m.w.x + half, m.w.y + half);
        let at = self.p.w.at();
        let sy = (at.1 - c.1).signum();
        let sx = { let x = (at.0 - c.0).signum(); if x != 0 || sy != 0 { x } else { 1 } };
        (1..=d).rev().map(|t| (c.0 + sx * (half + t), c.1 + sy * (half + t))).find(|&t| permitted(g, t))
    }

    /// Team.beside: the open tile beside mob `k`'s footprint (a side, not a corner) nearest the player in focus.
    pub fn beside(&self, g: &Ground, k: usize) -> Option<(i32, i32)> {
        let m = &self.mobs[k];
        let (s, x, y) = (m.size, m.w.x, m.w.y);
        let at = self.p.w.at();
        let mut best: Option<(i32, (i32, i32))> = None;
        for i in 0..s {
            for t in [(x + i, y - 1), (x + i, y + s), (x - 1, y + i), (x + s, y + i)] {
                if permitted(g, t) && best.map_or(true, |b| cheb(t, at) < b.0) {
                    best = Some((cheb(t, at), t));
                }
            }
        }
        best.map(|b| b.1)
    }

    /// Team.team for the player in focus: the fight's other players (the first MATES as they came in), six each, then the
    /// players in the fight / 4 and its age / BUDGET.
    pub fn team_cols(&self, st: &dyn Stage, age: i32, out: &mut [f32]) {
        let all = st.players(self);
        let me = self.me;
        let at = self.p.w.at();
        let mates: Vec<usize> = all.iter().copied().filter(|&i| i != me).collect();
        let mut c = 0;
        for k in 0..MATES {
            let cols = match mates.get(k) {
                None => [0.0; 6],
                Some(&i) => {
                    let q = self.player(i);
                    let l = q.w.at();
                    [1.0, q.hp as f64 / q.fixed[crate::data::HP].max(1) as f64, (l.0 - at.0) as f64 / 16.0, (l.1 - at.1) as f64 / 16.0, cheb(l, at) as f64 / 16.0,
                        b(st.held_ticks(self, i) > 0)]
                }
            };
            for v in cols {
                out[c] = v as f32;
                c += 1;
            }
        }
        out[c] = (all.len() as f64 / 4.0) as f32;
        out[c + 1] = (age as f64 / BUDGET as f64).min(1.0) as f32;
    }

    /// Team.hazard for the player in focus.
    pub fn hazard_cols(&self, st: &dyn Stage, g: &Ground, out: &mut [f32]) {
        let now = self.tick;
        let at = self.p.w.at();
        let marks = st.marks(self);
        let mut c = 0;
        for k in 0..9 {
            let t = if k == 0 { at } else { (at.0 + COMPASS[k - 1].0, at.1 + COMPASS[k - 1].1) };
            let on: Vec<&Mark> = marks.iter().filter(|m| m.covers(t)).collect();
            out[c] = on.iter().map(|m| (9 - (m.lands - now - 1).clamp(0, 8)) as f64 / 9.0).fold(None, |a: Option<f64>, v| Some(a.map_or(v, |a| a.max(v)))).unwrap_or(0.0) as f32;
            out[c + 1] = (on.iter().map(|m| m.max).max().unwrap_or(0) as f64 / 99.0).min(4.0) as f32;
            c += 2;
        }
        let clear = self.clear_of(g, &marks);
        let held = st.held_ticks(self, self.me);
        let shadow = st.followed(self, self.me);
        let me = self.me;
        let cols = [
            match clear { None => 1.0, Some(t) => cheb(t, at) as f64 / 8.0 },
            (clear.map_or(at.0, |t| t.0) - at.0) as f64 / 8.0,
            (clear.map_or(at.1, |t| t.1) - at.1) as f64 / 8.0,
            (marks.len() as f64 / 8.0).min(1.0),
            b(held > 0),
            (held as f64 / 16.0).min(1.0),
            b(shadow > 0),
            (shadow as f64 / 8.0).min(1.0),
            b(st.freed(self).is_some_and(|i| i != me)),
        ];
        for v in cols.into_iter().chain(st.state(self, me)) {
            out[c] = v as f32;
            c += 1;
        }
    }
}
