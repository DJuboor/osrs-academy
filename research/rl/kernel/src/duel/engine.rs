//! The game's tick as a duel pair lives it (MajorUpdateWorker.handleTickActions): the clicks' packets, the world's
//! pulses in their queue's order (combat, hits in flight, item clicks, walks), the agents' watch, then each player's
//! own tick (its walking queue, its timers, its prayer drain). Each function is the engine's of the same name, with
//! what neither the four builds nor a scripted side's kit can reach left out.

use super::space::{layout, weapon_cols};
use crate::scripted::*;
use super::*;
use crate::formulas::{chance, magic_max, Rolls};
use std::borrow::Cow;
use std::cell::RefCell;
use std::sync::OnceLock;

pub(in crate::duel) mod specials;
use specials::{handler, Sp};

pub(super) fn it(id: i32) -> &'static Item {
    data().item(id)
}

/// An item's place in a fighter's counts (Fighter.cnt): the potions' doses first (kind * 4 + dose + 1), then the food,
/// the runes and every piece a kit wears or carries; 0 for anything else.
pub(super) fn class(id: i32) -> usize {
    static C: OnceLock<Vec<u8>> = OnceLock::new();
    let c = C.get_or_init(|| {
        let mut c = vec![0u8; 20000];
        let mut n = 0u8;
        let mut add = |id: i32| {
            if id > 0 && c[id as usize] == 0 {
                n += 1;
                c[id as usize] = n;
            }
        };
        POTIONS.iter().flatten().for_each(|&id| add(id));
        [SHARK, KARAMBWAN].into_iter().chain(RUNES.iter().map(|r| r.0)).chain(LUNAR_RUNES.iter().map(|r| r.0)).chain(SPECS).for_each(&mut add);
        for b in (0..NKITS).flat_map(|k| [kit(k), kit(k).tiered()]) {
            b.kit_items().chain([b.food, b.combo]).for_each(&mut add);
        }
        assert!((n as usize) < NCLASS, "more counted items than a fighter's counts hold");
        c
    });
    c.get(id as usize).map_or(0, |&k| k as usize)
}

impl Fighter {
    pub fn new(kit: i8) -> Fighter {
        let b = super::kit(0);
        Fighter { build: b, fixed: [1; 7], dynamic: [1; 7], hp: 10, prayer_points: 1.0, spec_energy: 100, spec_on: false, equip: [Slot::default(); 14], inv: [Slot::default(); 28], bonus: [0; 15],
            attack_speed: 4, style: 0, bonus_type: 2, prayers: [0; 8], nprayers: 0, prayer_ticks: 0, next_eat: 0, next_consume: 0, next_drink: 0, magic_delay: 0, running: false, victim: false, target: 0, foe: 0, watch_v: 0, chunk_seq: 0, index: 0,
            last_victim: false, combat_stop: -1, next_attack: -1, timeout: 0, cstyle: 0, spell: -1, current: 0, weak: 0, walk_gen: 0, walk_on: false, walk_to: (0, 0), walk_interact: None, walk_near: false,
            walk_truncated: false, stall_at: None, stall: 0, chase_interact: None, chase_prev: None, chase_truncated: false, x: 0, y: 0, teleport: None, teleported: false, queue: [Pt::default(); QUEUE], qhead: 0, qlen: 0,
            moving: false, frozen: 0, frozen_at: 0, immune: 0, immune_at: 0, poison: 0, poison_at: 0, severity: 0, screen: false, restore: 0, spec_restore: 0, dead: false, last_hp: -1, last_max: -1, last_victim_hp: -1, ev_dealt: 0, credit: 0, landed: 0,
            ev_taken: 0, food_start: 0, prayer_start: 0.0, doses_start: 0, dealt: 0, taken: 0, dealt_total: 0, taken_total: 0, opp_ate: 0, opp_drank: 0, opp_switched: 0, last_opp: (0, 0, 0),
            opp_food: 0, opp_combo: 0, opp_doses: 0, opp_swing: None, since: 0, last: 0, reattack: false, respec: false, respec2: false, froze_me: 0, froze_opp: 0, budget: 0, carried: None, swing: None, by_style: [None; 3], log: [Swing::default(); 16],
            nlog: 0, tally: [0; 8], incoming: [Swing::default(); INCOMING], nincoming: 0, hits: [0; 8], nhits: 0, seen: [0; 8], nseen: 0, steps: 0, ticks: 0, done: false, kit, loadout: None, skills: None, cols_at: 0, cols_for: 0,
            lay: layout(0).clone(), cnt: [0; NCLASS], free: 28, pmask: 0, pdef: 0.0, pmag: 0.0, wdef: 0.0, worn: 0, wstyle: 0, witems: 0, shown: 0, wcols: [0.0; 5], sb: [SetBonus::default(); 3], has_loads: 0, has_specs: 0, stale: true,
            scripted: -1, bot: None, spec_attr: 0, quests: 0, run: false, run_energy: 100.0, energy_on: false, agility: 1, origin: None, fence: None, bars: None, scene: (i32::MIN / 4, i32::MIN / 4), rebuild: false, ran: false, ancient: false, xp: [0.0; 7], armour_set: -1,
            venged: false, venge_at: -1, venge_hid: -1, recoil: 40, ev_venge: [0; 4], bound: 0, bind_delay: 0, locked: 0, sol_until: 0, wall_until: 0, severed: 0, slow: false, bleed: [(0, 0, 0, 0); 4], hot: (0, 0, 0),
            cboost: [0; 7], cdrain: [0; curses::NDRAINS], crenewed: [0; curses::NDRAINS], cursed_by: -1, tlv: [0; 3], clv: [0; 3] }
    }

    /// R33: its clicks carried to the next tick (none without a budget).
    pub fn carried_n(&self) -> usize {
        self.carried.as_ref().map_or(0, |q| q.len())
    }

    pub fn rolls(&self) -> Rolls<'_> {
        Rolls { dynamic: self.dynamic, fixed: self.fixed, bonus: self.bonus, style: self.style, bonus_type: self.bonus_type, prayers: &self.prayers[..self.nprayers],
            dharok: if self.armour_set == 1 { self.fixed[HP] - self.hp } else { 0 }, void_range: self.void_range(), curse: self.curse_bonus() }
    }
    /// Player.isWearingVoid(RANGE): the ranger helm, the robe, a top and the gloves.
    pub fn void_range(&self) -> bool {
        let on = |s: usize, id: i32| self.equip[s].n > 0 && self.equip[s].id == id;
        on(0, 11664) && on(7, 8840) && (on(4, 8839) || on(4, 10611)) && on(9, 8842)
    }
    pub fn weapon(&self) -> i32 {
        self.equip[3].id
    }
    /// A slot of the inventory set, its counts kept: every change to `inv` goes through here.
    pub fn put(&mut self, slot: usize, s: Slot) {
        let old = self.inv[slot];
        self.cnt[class(old.id)] -= old.n as i16;
        self.cnt[class(s.id)] += s.n as i16;
        self.free = self.free + (s.n == 0) as u8 - (old.n == 0) as u8;
        self.inv[slot] = s;
        self.stale = true;
    }
    pub fn count(&self, id: i32) -> i32 {
        match class(id) {
            0 => self.inv.iter().filter(|s| s.id == id).map(|s| s.n).sum(),
            c => self.cnt[c] as i32,
        }
    }
    pub fn slot_of(&self, id: i32) -> Option<usize> {
        let c = class(id);
        if c != 0 && self.cnt[c] == 0 {
            return None;
        }
        self.inv.iter().position(|s| s.id == id && s.n > 0)
    }
    pub fn free_slots(&self) -> usize {
        self.free as usize
    }
    /// A piece is worn in its own slot or not at all.
    pub fn wears(&self, id: i32) -> bool {
        let s = it(id).slot;
        s >= 0 && self.equip[s as usize].id == id && self.equip[s as usize].n > 0
    }
    pub fn has(&self, id: i32) -> bool {
        self.wears(id) || self.slot_of(id).is_some()
    }
    /// Container.add: a stack joins its own, anything else takes the first free slots.
    pub fn add(&mut self, id: i32, n: i32, prefer: Option<usize>) {
        if it(id).stackable {
            if let Some(s) = self.inv.iter().position(|s| s.id == id && s.n > 0) {
                self.put(s, Slot { id, n: self.inv[s].n + n });
                return;
            }
        }
        let each = if it(id).stackable { 1 } else { n };
        for k in 0..each {
            let free = prefer.filter(|&s| k == 0 && self.inv[s].n == 0).or_else(|| self.inv.iter().position(|s| s.n == 0));
            if let Some(s) = free {
                self.put(s, Slot { id, n: if it(id).stackable { n } else { 1 } });
            }
        }
    }
    /// Doses of the potion kind `k` (POTIONS) it carries.
    pub fn dose(&self, k: usize) -> i32 {
        let c = &self.cnt[1 + 4 * k..5 + 4 * k];
        4 * c[0] as i32 + 3 * c[1] as i32 + 2 * c[2] as i32 + c[3] as i32
    }
    /// Prayer.get: a protection prayer is on also while its Deflect is (the curses protect as the prayers do).
    pub fn praying(&self, p: u8) -> bool {
        self.pmask >> p & 1 != 0 || PROTECT.iter().position(|&q| q == p).is_some_and(|k| self.pmask >> DEFLECT[k] & 1 != 0)
    }
    /// After its prayers changed: their bits and their boosts as the rolls sum them.
    pub fn prayed(&mut self) {
        self.pmask = self.prayers[..self.nprayers].iter().fold(0, |m, &p| m | 1 << p);
        let mut r = self.rolls();
        r.curse = [0.0; 7]; // the prayers' own: the curses' move with the fight and are read as they stand
        (self.pdef, self.pmag) = (r.prayer(DEF), r.prayer(MAG));
    }
    /// The overhead as the style it protects from (0 melee, 1 missiles, 2 magic), -1 for none.
    pub fn overhead(&self) -> i32 {
        PROTECT.iter().position(|&p| self.praying(p)).map_or(-1, |k| k as i32)
    }
    /// Prayer.toggle: the book's click, with what it puts off; only the open book's prayers (PrayerType.permitted).
    pub fn toggle(&mut self, p: u8) {
        let d = &data().prayers[p as usize];
        if !(self.prayer_points > 0.0) || self.fixed[PRAY] < d.level || self.fixed[DEF] < d.def_req || (p >= P_CURSES) != self.build.curses {
            return;
        }
        if let Some(k) = self.prayers[..self.nprayers].iter().position(|&q| q == p) {
            self.prayers.copy_within(k + 1..self.nprayers, k);
            self.nprayers -= 1;
            curses::off(self, p);
            self.prayed();
            return;
        }
        if self.severed > 0 && (PROTECT.contains(&p) || DEFLECT.contains(&p)) {
            return; // SeverSpecialHandler.blocks
        }
        if p >= P_CURSES {
            curses::on(self, p);
            self.prayed();
            return;
        }
        let melee = |s: usize| s == STR || s == ATT;
        let other = |s: usize| s == MAG || s == RNG;
        let mut keep = [0u8; 8];
        let mut n = 0;
        for &q in &self.prayers[..self.nprayers] {
            let e = &data().prayers[q as usize];
            let clash = e.restriction == d.restriction || (e.second >= 0 && e.second == d.second)
                || e.bonuses.iter().any(|&(b, _)| d.bonuses.iter().any(|&(bb, _)| bb == b || (melee(b) && other(bb)) || (other(b) && melee(bb))));
            if !clash {
                keep[n] = q;
                n += 1;
            }
        }
        keep[n] = p;
        self.prayers = keep;
        self.nprayers = n + 1;
        self.prayed();
    }
    pub fn frozen_now(&self) -> bool {
        self.frozen != 0
    }
    /// Duel.frozen: ticks until it can move again as the timer counts them.
    pub fn frozen_ticks(&self, tick: i32) -> i32 {
        if self.frozen == 2 { (self.frozen_at - tick).max(0) } else { 0 }
    }
    pub fn immune_ticks(&self, tick: i32) -> i32 {
        if self.immune == 2 { (self.immune_at - tick).max(0) } else { 0 }
    }

    /// EquipmentContainer's listener: the worn bonuses, and with the weapon the attack style, its speed and the bar.
    pub fn worn_changed(&mut self, weapon: bool) {
        let mut b = [0; 15];
        for s in self.equip.iter().filter(|s| s.n > 0) {
            for (k, v) in it(s.id).bonus.iter().enumerate() {
                b[k] += v;
            }
        }
        if self.equip[5].id == 11283 && self.equip[5].n > 0 {
            for k in [5, 6, 7, 9, 10] {
                b[k] += 50; // a dragonfire shield's charges (a new one carries 1000), a twentieth each
            }
        }
        self.bonus = b;
        if weapon {
            let w = self.equip[3];
            let d = it(w.id);
            self.attack_speed = if w.n > 0 { d.speed } else { 4 };
            (self.style, self.bonus_type) = if w.n > 0 { (d.style0, d.bonus0) } else { (0, 2) };
            self.spec_on = false;
            self.update_style();
        }
        self.recache();
    }
    /// After what it wears changed: what the rows and masks read of it (the same sums, made once).
    pub fn recache(&mut self) {
        self.stale = true;
        self.wdef = self.equip.iter().map(|s| if s.n > 0 { Self::defence(s.id) } else { 0.0 }).sum();
        let w = self.equip[3];
        let ammo = if self.equip[13].n > 0 { self.equip[13].id } else { 0 };
        self.wstyle = if w.n > 0 { it(w.id).kind.max(0) as u8 } else { 0 };
        self.worn = if w.n == 0 { 0 } else { (0..self.build.nsets).find(|&k| self.build.set(k).contains(&w.id)).map_or(0, |k| k + 1) as u8 };
        self.witems = (0..12).fold(0, |m, k| m | ((self.build.items[k] != 0 && self.wears(self.build.items[k])) as u16) << k);
        // PlayerBuilds.shown: the weapon's style, and each a piece seen on it (no ring, no ammunition) attacks best in
        self.shown = self.equip.iter().enumerate().filter(|(s, x)| x.n > 0 && !matches!(s, 3 | 12 | 13)).fold(1 << self.wstyle, |m, (_, x)| {
            let o = &it(x.id).bonus;
            let a = [o[0].max(o[1]).max(o[2]), o[4], o[3]];
            m | (0..3).filter(|&k| a[k] > 0 && (0..3).all(|j| j == k || a[j] < a[k])).fold(0, |m, k| m | 1 << k)
        });
        let mut wc = [0f64; 8];
        weapon_cols(if w.n > 0 { w.id } else { 0 }, ammo, &mut wc);
        self.wcols.copy_from_slice(&wc[3..]);
        // DuelMacro.bonusesWith: each attack's set (melee, ranged, magic) put on over what it wears
        for (n, load) in [2usize, 1, 0].into_iter().enumerate() {
            let Some(l) = self.lay.loads[load].clone() else {
                self.sb[n] = SetBonus::default();
                continue;
            };
            let mut on = [0i32; 14];
            for s in 0..14 {
                if self.equip[s].n > 0 {
                    on[s] = self.equip[s].id;
                }
            }
            for &id in &l.ids[..l.n] {
                let sl = it(id).slot;
                if sl < 0 {
                    continue;
                }
                on[sl as usize] = id;
                if sl == 3 && it(id).two_handed {
                    on[5] = 0;
                }
                if sl == 5 && on[3] != 0 && it(on[3]).two_handed {
                    on[3] = 0;
                }
            }
            let mut bo = [0i32; 15];
            for &id in on.iter().filter(|&&id| id != 0) {
                let bonus = &it(id).bonus;
                for k in 0..15 {
                    bo[k] += bonus[k];
                }
            }
            self.sb[n] = match load {
                2 => { let kind = (0..3).fold(0, |best, k| if bo[k] > bo[best] { k } else { best }); SetBonus { on: true, acc: bo[kind], strength: bo[11], kind: kind as u8 } }
                1 => SetBonus { on: true, acc: bo[4], strength: bo[14], kind: 4 },
                _ => SetBonus { on: true, acc: bo[3], strength: 0, kind: 3 },
            };
        }
    }
    pub fn update_style(&mut self) {
        self.cstyle = if self.spell >= 0 { 2 } else if self.bonus_type == 4 { 1 } else if self.bonus_type == 3 { 2 } else { 0 };
    }

    // ---- the walking queue ----

    pub fn q_last(&self) -> Option<Step> {
        if self.qlen == 0 { None } else { Some(self.queue[(self.qhead + self.qlen - 1) % QUEUE].step()) }
    }
    pub fn q_reset(&mut self) {
        self.qhead = 0;
        self.qlen = 1;
        self.queue[0] = Pt::of(Step { x: self.x, y: self.y, dir: false, dx: 0, dy: 0 });
    }
    fn q_poll(&mut self) -> Option<Step> {
        if self.qlen == 0 {
            return None;
        }
        let s = self.queue[self.qhead].step();
        self.qhead = (self.qhead + 1) % QUEUE;
        self.qlen -= 1;
        Some(s)
    }
    pub fn add_path(&mut self, x: i32, y: i32) {
        let Some(p) = self.q_last() else { return };
        let (mut dx, mut dy) = (x - p.x, y - p.y);
        for _ in 0..dx.abs().max(dy.abs()) {
            dx -= dx.signum();
            dy -= dy.signum();
            let last = self.q_last().unwrap();
            if self.qlen < QUEUE {
                self.queue[(self.qhead + self.qlen) % QUEUE] = Pt::of(Step { x: x - dx, y: y - dy, dir: true, dx: x - dx - last.x, dy: y - dy - last.y });
                self.qlen += 1;
            }
        }
    }
    /// WalkingQueue.update: a teleport lands, or a step is taken (two at a run; none while frozen).
    pub(super) fn walk(&mut self) {
        self.moving = false;
        self.ran = false;
        self.teleported = false;
        if let Some((x, y)) = self.teleport.take() {
            self.teleported = true;
            self.q_reset(); // the queue's one point is where it stood: WalkingQueue.updateTeleport resets before it moves
            (self.x, self.y) = (x, y);
            self.far_from_scene();
            return;
        }
        // WalkingQueue.updateRegion: four chunks from where its scene was built, this tick builds it again and takes no step
        if self.origin.is_some() && (self.far_from_scene() || self.rebuild) {
            return;
        }
        if self.frozen_now() {
            return;
        }
        let Some(mut p) = self.q_poll() else {
            self.energy(false);
            return;
        };
        if self.run_energy < 1.0 {
            self.run = false;
        }
        let mut none = false;
        if !p.dir {
            match self.q_poll() {
                Some(n) => p = n,
                None => none = true,
            }
        }
        let second = if self.run { self.q_poll() } else { None };
        if none {
            self.energy(false);
            return;
        }
        if !p.dir {
            return;
        }
        let ran = second.is_some();
        self.energy(ran);
        // a zone's move rule (MapZone.move, a Stealing Creation arena's: crate::stealingcreation::fence): a refused step
        // ends the walk where it stands, a refused run's second step after its first
        if !self.fenced((self.x, self.y), (self.x + p.dx, self.y + p.dy)) {
            self.q_reset();
            return;
        }
        self.x += p.dx;
        self.y += p.dy;
        if let Some(s) = second {
            if self.fenced((self.x, self.y), (self.x + s.dx, self.y + s.dy)) {
                self.x += s.dx;
                self.y += s.dy;
                self.ran = true;
            } else {
                // WalkingQueue.reset before the first step's setLocation: the queue's one point is where it stood
                self.q_reset();
                self.queue[0] = Pt::of(Step { x: self.x - p.dx, y: self.y - p.dy, dir: false, dx: 0, dy: 0 });
            }
        }
        self.moving = true;
    }

    /// Whether a step from `a` to `b` is let through by its fence (none: always): inside the arena's box, and into the
    /// barred box only from within it.
    fn fenced(&self, a: (i32, i32), b_: (i32, i32)) -> bool {
        let b = b_;
        if self.bars.as_ref().is_some_and(|b| b.contains(&b_)) {
            return false; // MultiwayCombatZone.move: a barricade stands there
        }
        let Some(f) = self.fence else { return true };
        let inside = |l: (i32, i32), k: usize| (f[k]..=f[k + 2]).contains(&l.0) && (f[k + 1]..=f[k + 3]).contains(&l.1);
        inside(b, 0) && (!inside(b, 4) || inside(a, 4))
    }

    /// Whether it stands four chunks or more from its scene's (a rebuild is then due at the tick's end).
    fn far_from_scene(&mut self) -> bool {
        let Some((ox, oy)) = self.origin else { return false };
        let (cx, cy) = ((self.x + ox) >> 3, (self.y + oy) >> 3);
        if (self.scene.0 - cx).abs() >= 4 || (self.scene.1 - cy).abs() >= 4 {
            self.rebuild = true;
        }
        self.rebuild
    }
    /// ForceMovement.start: a forced walk whose end lies four chunks or more from its scene's: the rebuild is due this tick,
    /// which takes no step and restores no run energy.
    pub(crate) fn forced_to(&mut self, x: i32, y: i32) {
        let Some((ox, oy)) = self.origin else { return };
        if (self.scene.0 - ((x + ox) >> 3)).abs() >= 4 || (self.scene.1 - ((y + oy) >> 3)).abs() >= 4 {
            self.rebuild = true;
        }
    }
    /// Player.update: a scene built again around where it stands.
    fn scene_built(&mut self) {
        if let (true, Some((ox, oy))) = (self.rebuild, self.origin) {
            self.scene = ((self.x + ox) >> 3, (self.y + oy) >> 3);
            self.rebuild = false;
        }
    }

    /// WalkingQueue.updateRunEnergy, for a side that runs (a scripted one): a run's step drains by what it carries,
    /// any other tick restores by its Agility.
    fn energy(&mut self, running: bool) {
        if (self.bot.is_none() && !self.energy_on) || (!running && self.run_energy >= 100.0) {
            return;
        }
        let drain = if running {
            // Settings.updateWeight: the inventory's weighing pieces, then what it wears but the ring and the quiver
            let mut w = 0.0;
            for s in self.inv.iter().filter(|s| s.n > 0) {
                if it(s.id).weight > 0.0 {
                    w += it(s.id).weight;
                }
            }
            for s in self.equip[..11].iter().filter(|s| s.n > 0) {
                w += it(s.id).weight;
            }
            let mut rate = 0.55;
            if w > 0.0 {
                rate *= 1.0 + w / 100.0;
            }
            rate
        } else {
            -(100.0 / ((175 - self.agility) as f64 / 0.6))
        };
        self.run_energy -= drain;
        if self.run_energy < 0.0 {
            self.run_energy = 0.0;
        } else if self.run_energy > 100.0 {
            self.run_energy = 100.0;
        }
    }

    /// The Barrows set a swing of `style` goes out in (the style's handler's getArmourSet): every piece worn, new or
    /// worn down. Melee: Dharok's 1, Guthan's 2, Torag's 4, Verac's 5; ranged: Karil's 3; magic: Ahrim's 0; -1 for none.
    pub fn wears_set(&self, style: usize) -> i32 {
        let w = self.equip[3];
        if w.n == 0 {
            return -1;
        }
        let set = it(w.id).set;
        let fits = match style { 2 => set == 0, 1 => set == 3, _ => matches!(set, 1 | 2 | 4 | 5) };
        if !fits || [0usize, 4, 7].iter().any(|&s| self.equip[s].n == 0 || it(self.equip[s].id).set != set) {
            return -1;
        }
        set
    }

    /// SpellUtils.hasRunes: each rune the spell asks carried, or stood in for by the staff in hand.
    pub fn has_runes(&self, sp: &Spell) -> bool {
        if let Some(pay) = self.combo_runes(sp) {
            return pay.2.iter().all(|&(id, k)| k == 0 || self.count(id) >= k);
        }
        sp.runes.iter().all(|&(id, k)| self.staff_for(id) || self.count(id) >= k)
    }
    /// SpellUtils.hasRunes for a side carrying the Fist of Guthix's runes (crate::fog): an elemental or catalytic rune
    /// stands in for one rune of any of its kinds, taken before plain ones, kind by kind in CombinationRune's order.
    /// (elemental taken, catalytic taken, what is left to plain runes); none for a side carrying neither.
    pub fn combo_runes(&self, sp: &Spell) -> Option<(i32, i32, Vec<(i32, i32)>)> {
        const KINDS: [&[i32]; 2] = [&[556, 555, 557, 554], &[558, 559, 562, 560, 565, 561, 564, 563, 566, 9075]];
        let have = [self.count(12850), self.count(12851)];
        if have == [0, 0] {
            return None;
        }
        let mut cost: Vec<(i32, i32)> = Vec::new();
        for &(id, k) in &sp.runes {
            if self.staff_for(id) {
                continue;
            }
            match cost.iter_mut().find(|c| c.0 == id) { Some(c) => c.1 += k, None => cost.push((id, k)) }
        }
        let mut took = [0, 0];
        for c in 0..2 {
            let mut left = have[c];
            for &kind in KINDS[c] {
                if let Some(e) = cost.iter_mut().find(|e| e.0 == kind) {
                    let take = e.1.max(0).min(left);
                    if take > 0 {
                        e.1 -= take;
                        left -= take;
                        took[c] += take;
                    }
                }
            }
        }
        Some((took[0], took[1], cost))
    }
    fn staff_for(&self, rune: i32) -> bool {
        let w = self.equip[3];
        w.n > 0 && data().staves.iter().any(|(r, staves)| *r == rune && staves.contains(&w.id))
    }

    /// Skills.addExperience: a hit's experience, and the levels it brings (a low level's next is a fight's worth away).
    pub fn gain(&mut self, skill: usize, xp: f64) {
        // Duel.holdsLevels: a loadout written out (or drawn from a pool of them) fights at the levels it names
        if xp <= 0.0 || self.loadout.is_some() && self.build.name == gear::DRAWN {
            return;
        }
        self.xp[skill] = (self.xp[skill] + xp).min(200_000_000.0);
        let mut level = self.fixed[skill].max(1);
        while level < 99 && ((xp_table()[level as usize] - 1) as f64) < self.xp[skill] {
            level += 1;
        }
        if level > self.fixed[skill] {
            let amount = level - self.fixed[skill];
            if self.dynamic[skill] < level {
                self.dynamic[skill] += amount;
            }
            if skill == HP {
                self.hp += amount;
            }
            self.fixed[skill] = level;
        }
    }
    /// Skills.setStaticLevel's experience for each trained level.
    pub fn set_xp(&mut self) {
        for s in 0..7 {
            self.xp[s] = xp_table()[(self.fixed[s] - 1).max(0) as usize] as f64;
        }
    }

    /// CombatPulse.stop.
    pub fn stop_combat(&mut self, tick: i32) {
        self.running = false;
        self.combat_stop = tick;
        if self.victim {
            self.last_victim = true;
        }
        self.victim = false;
        self.spell = -1;
    }
    /// PulseManager.clear(STANDARD): what it was doing stops.
    pub fn clear_pulse(&mut self, tick: i32) {
        self.weak = self.weak.wrapping_add(1); // the weak scripts go
        match self.current {
            1 if self.running => self.stop_combat(tick),
            2 => self.walk_on = false,
            _ => {}
        }
        self.current = 0;
    }
    pub fn attacking(&self) -> bool {
        self.victim && self.running
    }
    /// PulseManager.isMovingPulse.
    fn moving_pulse(&self) -> bool {
        (self.current == 1 && self.running) || (self.current == 2 && self.walk_on)
    }
}

/// Skills.getExperienceByLevel: the experience level k + 1 starts at (the world's curve, its divisor 7).
fn xp_table() -> &'static [i32; 100] {
    static T: OnceLock<[i32; 100]> = OnceLock::new();
    T.get_or_init(|| {
        let mut t = [0i32; 100];
        let mut points = 0i32;
        for lvl in 1..100 {
            points += (lvl as f64 + 300.0 * 2f64.powf(lvl as f64 / 7.0)).floor() as i32;
            t[lvl] = points / 4;
        }
        t
    })
}

/// The quest an item's Wield asks done (ItemQuestRequirementListener), as a bit of Fighter.quests: Lost City 1, Monkey
/// Madness 2, Regicide 8, Shadow of the Storm 16, Another Slice of H.A.M. 32; 128 for Heroes' Quest's dragon mace and
/// Rampage's battleaxe and Legends' Quest's dragon square shield.
fn quest_of(id: i32) -> u8 {
    match id {
        1215 | 1231 | 5680 | DDS | 1305 => 1,
        DSCIM => 2,
        3204 => 8,
        6746 => 16,
        11061 => 32,
        1434 | 1377 | 1187 => 128,
        _ => 0,
    }
}
/// A spell by a fighter's `spell`: the cast head's three, then the bots' sixteen.
pub fn spell_def(k: i32) -> &'static Spell {
    if k == crate::wild::TELEBLOCK as i32 {
        return crate::wild::teleblock_spell();
    }
    if k < 3 { &data().spells[k as usize] } else { &data().casts[k as usize - 3] }
}

/// The spirit shields whose effects getFormattedHit applies to the swing's victim.
const ELYSIAN: i32 = 13742;
const DIVINE: i32 = 13740;

// ---- the ground ----

const S: i32 = 0x12c0102;
const W: i32 = 0x12c0108;
const N: i32 = 0x12c0120;
const E: i32 = 0x12c0180;
/// Direction's traversal: each way's tiles to check, as (dx, dy, flag).
const DIRS: [(i32, i32, i32, &[(i32, i32, i32)]); 8] = [
    (0, -1, 1, &[(0, -1, S)]),
    (-1, 0, 2, &[(-1, 0, W)]),
    (0, 1, 4, &[(0, 1, N)]),
    (1, 0, 8, &[(1, 0, E)]),
    (-1, -1, 3, &[(-1, 0, W), (0, -1, S), (-1, -1, 0x12c010e)]),
    (-1, 1, 6, &[(-1, 0, W), (0, 1, N), (-1, 1, 0x12c0138)]),
    (1, -1, 9, &[(1, 0, E), (0, -1, S), (1, -1, 0x12c0183)]),
    (1, 1, 12, &[(1, 0, E), (0, 1, N), (1, 1, 0x12c01e0)]),
];

fn can_move_from(x: i32, y: i32, d: usize) -> bool {
    DIRS[d].3.iter().all(|&(dx, dy, f)| data().clip(x + dx, y + dy) & f == 0)
}

/// ProjectilePathfinder: the straight way from a to b is open, in at most `max` steps.
fn projectile(a: (i32, i32), b: (i32, i32), close: bool) -> bool {
    let d = data();
    let flagged = |x: i32, y: i32, f: i32| { let p = d.pclip(x, y); p & f != 0 || p & 0x20000 != 0 || d.clip(x, y) & 0x20000 != 0 };
    let (mut x, mut y) = a;
    let mut steps = 0;
    while (x, y) != b {
        let (sx, sy) = ((b.0 - x).signum(), (b.1 - y).signum());
        let blocked = match (sx, sy) {
            (0, 1) => flagged(x, y + 1, N),
            (0, -1) => flagged(x, y - 1, S),
            (1, 0) => flagged(x + 1, y, E),
            (-1, 0) => flagged(x - 1, y, W),
            (1, 1) => flagged(x + 1, y, E) || flagged(x, y + 1, N) || flagged(x + 1, y + 1, 0x12c01e0),
            (1, -1) => flagged(x + 1, y, E) || flagged(x, y - 1, S) || flagged(x + 1, y - 1, 0x12c0183),
            (-1, 1) => flagged(x - 1, y, W) || flagged(x, y + 1, N) || flagged(x - 1, y + 1, 0x12c0138),
            _ => flagged(x - 1, y, W) || flagged(x, y - 1, S) || flagged(x - 1, y - 1, 0x12c010e),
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

struct Path {
    pub points: Vec<(i32, i32)>,
    pub ok: bool,
    pub near: bool,
}

fn euclid(a: (i32, i32), b: (i32, i32)) -> f64 {
    let (dx, dy) = (a.0 - b.0, a.1 - b.1);
    ((dx * dx + dy * dy) as f64).sqrt()
}

/// A found path as it is kept: the ground never changes, so a start, an end and a size have one answer.
#[derive(Clone)]
pub(super) struct Route {
    pub points: Box<[(i16, i16)]>,
    pub ok: bool,
    pub near: bool,
}

/// A player's walk (Pathfinder.WALK: crate::path::walk on the fight zone), searched once for each start, end and size
/// within 16 tiles of the fight zone's middle and read from then on (a search opens hundreds of tiles).
pub(super) fn find(start: (i32, i32), dest: (i32, i32), size: i32) -> Cow<'static, Route> {
    static MEMO: OnceLock<Box<[OnceLock<Route>]>> = OnceLock::new();
    let route = || {
        let p = search(start, dest, size);
        Route { points: p.points.iter().map(|&(x, y)| (x as i16, y as i16)).collect(), ok: p.ok, near: p.near }
    };
    let close = |v: i32| (-16..16).contains(&v);
    if !(close(start.0) && close(start.1) && close(dest.0) && close(dest.1) && (0..2).contains(&size)) {
        return Cow::Owned(route());
    }
    let key = ((((start.0 + 16) << 5 | (start.1 + 16)) << 5 | (dest.0 + 16)) << 5 | (dest.1 + 16)) << 1 | size;
    Cow::Borrowed(MEMO.get_or_init(|| (0..1 << 21).map(|_| OnceLock::new()).collect())[key as usize].get_or_init(route))
}

/// A player's walk on a fight's ground: a minigame's own (crate::path::walk over it), else the duel zone's ([find]). No
/// memo of a thread's routes on a ground (65,536 of them): Bounty Hunter's kernel ran 6% faster
/// with one on one thread and 8% slower on eight (rl/experiments.jsonl r21-bounty-route-memo).
pub(super) fn route(g: Option<&'static crate::path::Ground>, start: (i32, i32), dest: (i32, i32), size: i32) -> Cow<'static, Route> {
    match g {
        Some(g) => {
            let (points, ok, near) = crate::path::walk(g, start, dest, size);
            Cow::Owned(Route { points: points.iter().map(|&(x, y)| (x as i16, y as i16)).collect(), ok, near })
        }
        None => find(start, dest, size),
    }
}
/// ProjectilePathfinder on a fight's ground.
fn los(g: Option<&'static crate::path::Ground>, a: (i32, i32), b: (i32, i32), close: bool) -> bool {
    match g {
        Some(g) => crate::path::projectile(g, a, b, close),
        None => projectile(a, b, close),
    }
}
/// CombatSwingHandler.canStepTowards for two players (melee's isAttackable): from within three tiles, the straight
/// steps to the victim's tile, each refused by the clipping a step that way would cross.
fn step_towards(g: Option<&'static crate::path::Ground>, me: (i32, i32), them: (i32, i32)) -> bool {
    use crate::path::{E, N, NE, NW, S, SE, SW, W};
    let dir = ((them.0 - me.0).signum(), (them.1 - me.1).signum());
    if dir == (0, 0) {
        return true;
    }
    let mut next = me;
    for _ in 0..euclid(next, them) as i32 + 1 {
        if euclid(next, them) <= 3.0 {
            break;
        }
        next = (next.0 + dir.0, next.1 + dir.1);
    }
    if euclid(next, them) > 3.0 {
        return true;
    }
    let c = |x: i32, y: i32| clip_at(g, x, y);
    for _ in 0..euclid(next, them) as i32 {
        next = (next.0 + dir.0, next.1 + dir.1);
        let blocked = match dir {
            (0, 1) => c(next.0, next.1) & N != 0,
            (1, 0) => c(next.0, next.1) & E != 0,
            (0, -1) => c(next.0, next.1) & S != 0,
            (-1, 0) => c(next.0, next.1) & W != 0,
            (dx, dy) => {
                let diag = match (dx, dy) { (1, 1) => NE, (-1, 1) => NW, (1, -1) => SE, _ => SW };
                c(next.0 - dx, next.1) & (if dx > 0 { E } else { W }) != 0 || c(next.0, next.1 - dy) & (if dy > 0 { N } else { S }) != 0 || c(next.0, next.1) & diag != 0
            }
        };
        if blocked {
            return false;
        }
    }
    true
}
/// A tile's clip flag on a fight's ground.
fn clip_at(g: Option<&'static crate::path::Ground>, x: i32, y: i32) -> i32 {
    match g {
        Some(g) => g.clip(x, y),
        None => data().clip(x, y),
    }
}

/// SmartPathfinder.find for a player's walk: breadth first over the scene around `start` (checkSingleTraversal), to
/// the tile `dest` or, with `size` 1, to where a player on `dest` can be reached from.
fn search(start: (i32, i32), dest: (i32, i32), size: i32) -> Path {
    let mut path = Path { points: Vec::new(), ok: false, near: false };
    let mut end = dest;
    let (vx, vy) = ((dest.0 - start.0) as f64, (dest.1 - start.1) as f64);
    let mag = (vx * vx + vy * vy).sqrt();
    let far = crate::path::WALK_REACH;
    if mag.floor() > far {
        if mag.floor() >= 50.0 {
            path.near = true;
            return path;
        }
        end = (start.0 + (vx / mag * (far - 1.0)).floor() as i32, start.1 + (vy / mag * (far - 1.0)).floor() as i32);
    }
    // the scene's corner: the start's chunk less six (the fight zone's middle is 3440, 3140)
    let base = ((start.0.div_euclid(8) - 6) * 8, ((start.1 + 4).div_euclid(8) - 6) * 8 - 4);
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
        s.stamp[at(sx, sy)] = gen;
        s.via[at(sx, sy)] = 99;
        s.cost[at(sx, sy)] = 0;
        s.heap.push(((sx << 8) | sy, 0));
        let (mut cx, mut cy) = (sx, sy);
        let mut found = false;
        // the queue is read in the order it was written, from `head` on: a tile enters it once, when first reached
        let mut head = 0;
        while head < s.heap.len() {
            let point = s.heap[head].0;
            head += 1;
            cx = (point & 0xff00) >> 8;
            cy = point & 0xff;
            let c = s.cost[at(cx, cy)];
            let (ax, ay) = (base.0 + cx, base.1 + cy);
            if (cx, cy) == (dx, dy) {
                found = true;
                break;
            }
            if size != 0 {
                // Pathfinder.canInteract: on the tile, or beside it with no wall between
                let flag = data().clip(ax, ay);
                if (ax, ay) == end || (ax == end.0 - 1 && ay == end.1 && flag & 0x8 == 0) || (ax == end.0 + 1 && ay == end.1 && flag & 0x80 == 0)
                    || (ay == end.1 - 1 && ax == end.0 && flag & 0x2 == 0) || (ay == end.1 + 1 && ax == end.0 && flag & 0x20 == 0) {
                    found = true;
                    break;
                }
            }
            for (d, &(mx, my, flag, _)) in DIRS.iter().enumerate() {
                let (nx, ny) = (cx + mx, cy + my);
                if nx < 0 || ny < 0 || nx >= 104 || ny >= 104 || (s.stamp[at(nx, ny)] == gen && s.via[at(nx, ny)] != 0) {
                    continue;
                }
                if can_move_from(ax, ay, d) {
                    let i = at(nx, ny);
                    s.stamp[i] = gen;
                    s.via[i] = flag;
                    s.cost[i] = c + 1;
                    s.heap.push(((nx << 8) | ny, 0));
                }
            }
        }
        if !found {
            // near: the reached tile closest to the end (within ten of it), the cheapest of those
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
            path.near = true;
        }
        // back along the ways each tile was reached by; the last tile is named twice, as the engine's queue has it
        let mut back = vec![(cx, cy)];
        while (cx, cy) != (sx, sy) {
            back.push((cx, cy));
            let v = s.via[at(cx, cy)];
            if v & 2 != 0 { cx += 1 } else if v & 8 != 0 { cx -= 1 }
            if v & 1 != 0 { cy += 1 } else if v & 4 != 0 { cy -= 1 }
        }
        path.points = back.iter().rev().map(|&(x, y)| (base.0 + x, base.1 + y)).collect();
        path.ok = true;
        if end != dest {
            path.near = true;
        }
    });
    path
}

impl Fight {
    /// The distance from side i to side j.
    pub fn dist_of(&self, i: usize, j: usize) -> f64 {
        euclid((self.p[i].x, self.p[i].y), (self.p[j].x, self.p[j].y))
    }
    /// A pair's distance.
    pub fn dist(&self) -> f64 {
        self.dist_of(0, 1)
    }
    fn same_tile(&self, i: usize, j: usize) -> bool {
        (self.p[i].x, self.p[i].y) == (self.p[j].x, self.p[j].y)
    }
    /// Whether side o's combat pulse is on side i (CombatPulse.getVictim() === i).
    fn on(&self, o: usize, i: usize) -> bool {
        self.p[o].victim && self.target(o) == i
    }
    /// Side i's combat victim (CombatPulse.victim) and its partner (Duel.partner): the other side of a pair.
    pub fn target(&self, i: usize) -> usize {
        self.p[i].target as usize
    }
    pub fn foe(&self, i: usize) -> usize {
        self.p[i].foe as usize
    }

    // ---- attacking ----

    /// CombatPulse.attack: side i clicks its partner.
    pub fn attack(&mut self, i: usize) {
        let o = self.foe(i);
        self.attack_on(i, o);
    }

    /// CombatPulse.attack on side t (a retaliation's on its attacker).
    pub fn attack_on(&mut self, i: usize, t: usize) {
        if self.bounty.is_some() && crate::bounty::locked(self, i) || self.wild.is_some() && crate::wild::locked(self, i) || self.pit.is_some() && crate::pit::locked(self, i) || self.cl.is_some() && crate::clanwars::locked(self, i) || self.cw.is_some() && crate::castlewars::locked(self, i) || self.sc.is_some() && crate::stealingcreation::locked(self, i) {
            return; // CombatPulse.attack: a death's lock refuses it
        }
        let tick = self.tick;
        let p = &mut self.p[i];
        if p.attacking() && p.target as usize == t || p.locked > tick {
            return; // already on it, or its interactions locked (a jade bolt's)
        }
        if self.sc.is_some() && crate::stealingcreation::npc(self, t) {
            self.p[t].q_reset(); // CombatPulse.attack: an NPC victim's walking queue is reset
        }
        let lv = curses::levels(&self.p[t]); // what Turmoil reads of its victim
        let p = &mut self.p[i];
        if p.attacking() {
            // a new victim while attacking another (the Fight Pit's): CombatPulse.setVictim, its pulse runs on (its movement's
            // last path end and the tile it walks for stay: setVictim changes only the destination)
            (p.target, p.timeout, p.tlv) = (t as u8, 0, lv);
            self.p[t].weak = self.p[t].weak.wrapping_add(1); // and the victim's weak scripts go
            return;
        }
        p.weak = p.weak.wrapping_add(1); // PulseManager.run's clear: its own weak scripts go
        p.victim = true;
        p.target = t as u8;
        p.tlv = lv;
        p.timeout = 0;
        // PulseManager.run: what it was doing stops, the combat pulse starts and joins the queue's end
        if p.current == 2 && p.walk_on {
            p.walk_on = false;
        }
        let _ = tick;
        p.current = 1;
        p.running = true;
        p.q_reset();
        self.q.push(Pulse::Combat(i as u8));
    }

    /// CombatSwingHandler.isAttackable's own-tile rule after the style's range check.
    fn attackable(&self, i: usize) -> bool {
        !self.same_tile(i, self.target(i)) // a side on its victim's tile steps off first
    }
    fn mark(&mut self, m: u64) {
        self.cover |= m;
    }

    /// The style's canSwing: 0 no, 1 from where it stands, 2 while its victim moves.
    fn can_swing(&mut self, i: usize) -> u8 {
        if self.sc.is_some() && crate::stealingcreation::sized(self, i) {
            return crate::stealingcreation::sized_can_swing(self, i); // a clay familiar's (2x2) reach, or a reach at one
        }
        let o = self.target(i);
        let (a, b) = ((self.p[i].x, self.p[i].y), (self.p[o].x, self.p[o].y));
        let d = euclid(a, b);
        match self.p[i].cstyle {
            0 => {
                // a halberd's two tiles (MeleeSwingHandler.usingHalberd: its line of sight over what blocks no projectile)
                let w = self.p[i].weapon();
                let halberd = (3190..=3204).contains(&w) || w == 6599;
                let adjacent = if halberd { d <= 2.0 } else { (a.0 - b.0).abs() + (a.1 - b.1).abs() <= 1 };
                let (mut kind, mut good) = (1, adjacent);
                if !good && !self.on(o, i) && self.p[o].moving {
                    kind = 2;
                    good = d <= if halberd { 2.0 } else { 1.0 } + if self.p[i].run { 2.0 } else { 1.0 };
                }
                if !los(self.ground, a, b, !halberd) || !self.attackable(i) || !good || !step_towards(self.ground, a, b) {
                    return 0;
                }
                let far = if self.p[i].ran { if self.p[o].ran { 3.0 } else { 4.0 } } else { 2.0 };
                if !(self.p[i].moving && d <= far) && kind == 1 {
                    self.p[i].q_reset();
                }
                kind
            }
            style => {
                if !los(self.ground, a, b, false) {
                    return 0;
                }
                // a bow's seven tiles (a dark bow's ten, a thrown weapon's five), a spell's ten
                let w = it(self.p[i].weapon());
                let zaryte = if self.p[i].weapon() == specials::ZARYTE { 1.0 } else { 0.0 }; // a tile past other crossbows
                let reach = if style != 1 || matches!(w.wtype, 2 | 4) { 10.0 } else if w.iface == 91 { 5.0 } else { 7.0 + zaryte };
                let (mut kind, mut good) = (1, d <= reach);
                if self.p[o].moving && !good {
                    good = d <= reach + 1.0;
                    kind = 2;
                }
                if !good || !self.attackable(i) {
                    return 0;
                }
                if kind == 1 {
                    self.p[i].q_reset();
                }
                kind
            }
        }
    }

    /// The combat pulse's own MovementPulse.updatePath: a path to where its victim can be reached.
    fn chase(&mut self, i: usize) {
        if self.sc.is_some() && crate::stealingcreation::sized(self, i) {
            return crate::stealingcreation::sized_chase(self, i); // a clay familiar's (2x2) chase, or a chase of one
        }
        let o = self.target(i);
        let (me, them) = ((self.p[i].x, self.p[i].y), (self.p[o].x, self.p[o].y));
        // inside its victim (on its tile, it standing still): a step off, north first
        let mut loc = None;
        if me == them && !self.p[o].moving {
            let mut d = 0;
            for _ in 0..4 {
                let (dx, dy, f) = [(0, 1, N), (1, 0, E), (0, -1, S), (-1, 0, W)][d];
                if clip_at(self.ground, me.0 + dx, me.1 + dy) & f != 0 {
                    d = (d + 1) & 3;
                    continue;
                }
                loc = Some((me.0 + dx, me.1 + dy));
                break;
            }
        }
        if self.p[i].chase_interact.is_none() {
            self.p[i].chase_interact = loc;
        }
        // checkAllowMovement: a victim on its way here is waited for
        let v = &self.p[o];
        if v.qlen > 0 && !(me == them && v.frozen_now()) && v.running && v.victim && v.target as usize == i && !(v.qlen == 1 && (v.queue[v.qhead].x as i32, v.queue[v.qhead].y as i32) == them) {
            return;
        }
        if self.p[i].chase_prev.is_some() && self.p[i].chase_prev == loc && self.p[i].qlen > 0 {
            return;
        }
        let target = loc.unwrap_or(them);
        let mag = euclid(me, target);
        let path = if mag >= crate::path::WALK_REACH {
            let (vx, vy) = ((target.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (target.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
            self.p[i].chase_truncated = true;
            route(self.ground, me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            self.p[i].chase_interact = None;
            self.p[i].chase_truncated = false;
            route(self.ground, me, target, if loc.is_some() { 0 } else { 1 })
        };
        if !path.points.is_empty() {
            let p = &mut self.p[i];
            p.q_reset();
            for &(x, y) in path.points.iter() {
                p.add_path(x as i32, y as i32);
            }
            if p.chase_interact.is_none() {
                p.chase_interact = path.points.last().map(|&(x, y)| (x as i32, y as i32));
            }
        }
        self.p[i].chase_prev = loc;
    }

    fn attack_delay(&self, speed: i32) -> i32 {
        if self.cfg.attack_speed <= 1.0 { speed } else { ((speed as f64 / self.cfg.attack_speed).floor() as i32).max(1) }
    }

    /// Side i or its target in its death (a minigame's DeathTask).
    fn dying(&self, i: usize) -> bool {
        self.fog.is_some() && crate::fog::dying(self, i) || self.bounty.is_some() && crate::bounty::dying(self, i) || self.wild.is_some() && crate::wild::dying(self, i) || self.pit.is_some() && crate::pit::dying(self, i) || self.cl.is_some() && crate::clanwars::dying(self, i) || self.cw.is_some() && crate::castlewars::dying(self, i) || self.sc.is_some() && crate::stealingcreation::dying(self, i)
    }

    /// CombatPulse.pulse; true when the pulse ends.
    fn combat(&mut self, i: usize) -> bool {
        let o = self.target(i);
        if !self.p[i].victim {
            return true;
        }
        if self.dying(i) {
            return true; // CombatPulse.pulse: either side in its death stops the fight
        }
        let mut kind = self.can_swing(i);
        let held = self.p[i].bound > self.tick || self.wild.is_some() && crate::wild::held(self, i) || self.sc.is_some() && crate::stealingcreation::held(self, i);
        if kind == 2 && held {
            kind = 0; // CombatPulse.interactable: a movement-locked side makes no move toward its victim
        }
        if kind != 1 {
            if !held {
                self.chase(i); // and makes no path (R35: a glory's lock)
            }
            if kind != 2 {
                if self.p[i].moving {
                    return false;
                }
                self.p[i].timeout += 1;
                return self.p[i].timeout - 1 > 10;
            }
        }
        self.p[i].timeout = 0;
        if self.p[i].next_attack <= self.tick {
            if self.p[i].cstyle == 2 && self.p[i].spell < 0 && !(self.sc.is_some() && crate::stealingcreation::npc(self, i)) {
                // CombatPulse.pulse: a spell cast by hand is spent but leaves its style behind; this swing only puts the
                // weapon's back, before the zone is asked (a pair out of the level range chases a tick more)
                self.p[i].update_style();
                return false;
            }
            if self.fog.is_some() && !crate::fog::attackable(self, i) || self.bounty.is_some() && !crate::bounty::attackable(self, i) || self.wild.is_some() && !crate::wild::attackable(self, i) || self.pit.is_some() && !crate::pit::attackable(self, i) || self.cl.is_some() && !crate::clanwars::attackable(self, i) || self.cw.is_some() && !crate::castlewars::attackable(self, i) || self.sc.is_some() && !crate::stealingcreation::attackable(self, i) {
                return true; // isAttackable: the zone's continueAttack refuses
            }
            if self.p[i].dead || self.p[o].dead {
                return true; // the fight zone lets nobody attack once one has died
            }
            let magic = self.p[i].spell >= 0;
            if !self.swing(i) {
                self.p[i].update_style();
                return false;
            }
            let speed = if magic { 5 } else { self.p[i].attack_speed } + std::mem::take(&mut self.p[i].slow) as i32;
            self.p[i].next_attack = self.tick + self.attack_delay(speed);
            (self.p[i].screen, self.p[o].screen) = (false, false); // CombatPulse.setCombatFlags closes both players' windows
            if self.wild.is_some() {
                crate::wild::flags(self, i); // CombatPulse.setCombatFlags: the skull, the victim's combat-time
            }
            if self.sc.is_some() {
                crate::stealingcreation::flags(self, i); // CombatPulse.setCombatFlags: the victim's pulse cleared (a gather)
            }
            if self.cw.is_some() {
                crate::castlewars::flags(self, i); // CombatPulse.setCombatFlags: the victim's pulse cleared (a collapse)
            }
        }
        (self.p[i].victim && self.p[o].hp < 1) || self.p[i].hp < 1
    }

    fn chance(&mut self, i: usize, accuracy_mod: f64) -> bool {
        self.chance_on(i, self.target(i), accuracy_mod)
    }
    /// The accuracy roll of side i's swing on side t (a multi-target spell's other victims too).
    fn chance_on(&mut self, i: usize, t: usize, accuracy_mod: f64) -> bool {
        if let Some((acc, def)) = self.sc.as_ref().and_then(|_| crate::stealingcreation::npc_rolls(self, i, t)) {
            return self.m.next_double() < chance(acc, def, accuracy_mod); // a clay familiar's side (an NPC's rolls)
        }
        let (a, v) = (self.p[i].rolls(), self.p[t].rolls());
        let (acc, def) = match self.p[i].cstyle {
            _ if self.p[i].spell >= 0 => (a.magic_accuracy(), v.magic_defence()),
            1 => (a.ranged_accuracy(), v.defence(a.bonus_type)),
            _ => (a.melee_accuracy(), v.defence(a.bonus_type)),
        };
        self.m.next_double() < chance(acc, def, accuracy_mod)
    }

    /// CombatSwingHandler.getFormattedHit: the victim's protection prayer (a player's takes 40% off a player's hit;
    /// Verac's set, when it tells, goes through it), the swing's victim's spirit shield (the elysian takes a quarter off
    /// seven hits in ten, the divine 30% off each while it has the prayer to pay 15% of the hit), then no more than it has left.
    fn formatted(&mut self, i: usize, style: usize, hit: i32, verac: bool) -> i32 {
        let o = self.target(i);
        self.formatted_on(i, o, o, style, hit, verac)
    }
    /// Side i's hit at side t (o the swing's victim); a Deflect on t may send some back (curses).
    /// `style` 3: a state with no style (the Seercull's), which no prayer cuts.
    fn formatted_on(&mut self, i: usize, t: usize, o: usize, style: usize, hit: i32, verac: bool) -> i32 {
        let blocks = style < 3 && !verac && self.p[t].praying(PROTECT[style]);
        if blocks {
            self.deflect(t, i, style, hit);
        }
        let mut h = if blocks { (hit as f64 * 0.6) as i32 } else { hit };
        // StaffOfLight.shield: Power of Light halves a melee hit while the staff is in hand, and ends on a hit without it
        if self.p[o].sol_until > self.tick {
            if self.p[o].weapon() != specials::STAFF_OF_LIGHT {
                self.p[o].sol_until = 0;
            } else if style == 0 {
                h /= 2;
            }
        }
        if style == 0 && self.p[o].wall_until > self.tick {
            h = 0; // SpearWallSpecialHandler.turnsAside
        }
        let shield = self.p[o].equip[5];
        if shield.n > 0 && shield.id == ELYSIAN && self.r.random(100) < 70 {
            h = (h - (h as f64 * 0.25) as i32).max(0);
        }
        if shield.n > 0 && shield.id == DIVINE {
            let w = &mut self.p[o];
            let drain = h as f64 * 0.15;
            if w.prayer_points > drain && drain > 0.0 {
                h = (h - (h as f64 * 0.30) as i32).max(0);
                w.prayer_points = (w.prayer_points - drain.max(1.0)).max(0.0);
            }
        }
        if style == 2 && self.p[i].weapon() == specials::STAFF_OF_LIGHT {
            h += (h as f64 * 0.15) as i32; // the staff of light's own: its wielder's magic hits 15% harder
        }
        h.min(self.p[t].hp)
    }

    /// RangeSwingHandler.useAmmo: the shot's ammunition leaves the quiver as it stood when the swing began (a special
    /// asks twice and spends once), unless Ava's device keeps it, and a roll says whether it drops beside the victim.
    fn use_ammo(&mut self, i: usize, weapon: i32, before: Slot, amount: i32) {
        let o = self.target(i);
        // getDropRate: Ava's device, the Ranging cape and the Max capes save four shots in five (never a bolt rack's, nor a
        // chinchompa's) and a third of the rest drop; a metal body in the way (its worn model) keeps none and drops as usual
        let (cape, quiver, body) = (self.p[i].equip[1], self.p[i].equip[13], self.p[i].equip[4]);
        let mut rate = 1.0;
        if cape.n > 0 && matches!(cape.id, 10498 | 10499 | 9756 | 9757 | 14663 | 14692 | 14694 | 14696 | 14698 | 14690 | 14717 | 14719 | 14721 | 14723)
            && !matches!(weapon, 10033 | 10034) && !(quiver.n > 0 && quiver.id == 4740) {
            if self.r.random(100) < 80 {
                if !(body.n > 0 && matches!(it(body.id).model, 301 | 306 | 3379)) {
                    self.mark(M_AVA_KEPT);
                    return;
                }
            } else {
                self.mark(M_AVA_LOST);
                rate = 0.33;
            }
        }
        let left = before.n - amount;
        let at = if it(weapon).ammo_slot == 3 { 3 } else { 13 };
        self.p[i].equip[at] = if left > 0 { Slot { id: before.id, n: left } } else { Slot::default() };
        if at == 3 {
            // a thrown weapon's own slot: the equipment's listener puts the weapon's interface up again, the bar off
            if left > 0 {
                self.p[i].spec_on = false;
            } else {
                self.p[i].worn_changed(true);
            }
        } else if left <= 0 {
            self.p[i].worn_changed(false); // an emptied quiver's strength is gone with it
        }
        if clip_at(self.ground, self.p[o].x, self.p[o].y) & 0x200000 == 0 && it(weapon).drop_ammo {
            let rate = (5.0 * (1.0 + self.p[i].dynamic[RNG] as f64 * 0.01) * rate) as i32;
            if rate >= 1 && self.r.next_int(rate) != 0 && self.sc.is_some() {
                let at = (self.p[o].x, self.p[o].y);
                crate::stealingcreation::arrows(self, i, before.id, amount, at); // the arrows that fall stay on the arena's ground
            }
        }
    }

    /// EquipmentDegrader's swap of a Barrows piece for its worn state (its "100") in place, levels or not (D1 (b): the
    /// equipment's own add asked its levels, so a piece a bot was dressed in without them was gone); whether the side
    /// has the levels for it.
    fn worn_state(p: &Fighter, id: i32) -> (Slot, bool) {
        let to = it(id).wears_to;
        (Slot { id: to, n: 1 }, (0..7).all(|k| p.fixed[k] >= it(to).req[k]))
    }
    /// EquipmentDegrader.checkWeaponDegrades: a Barrows weapon's first swing leaves it worn.
    fn wear_weapon(&mut self, i: usize) {
        let w = self.p[i].equip[3];
        if w.n > 0 && it(w.id).wears_to != 0 {
            let (worn, able) = Self::worn_state(&self.p[i], w.id);
            let cstyle = self.p[i].cstyle;
            self.p[i].equip[3] = worn;
            self.p[i].worn_changed(true);
            if it(worn.id).iface == it(w.id).iface {
                self.p[i].cstyle = cstyle; // WeaponInterface.updateInterface: the same interface, no updateStyle (a mage's stays magic until a swing fails)
            }
            self.mark(if able { M_WEAPON_WORN } else { M_WEAPON_LOST });
        }
        let (w, s) = (self.p[i].equip[3], self.p[i].equip[5]);
        crate::formulas::wear_weapons(&mut self.r, if w.n > 0 { w.id } else { 0 }, if s.n > 0 { s.id } else { 0 }); // Tier90.wearWeapons
    }
    /// EquipmentDegrader.checkArmourDegrades (Player.onImpact): a hit landed, its Barrows armour is worn, then its
    /// tier-90 kiteshield and malevolent armour draw their wear (Tier90.wearArmour).
    fn wear_armour(&mut self, v: usize) {
        let mut any = false;
        for s in (0..=12).filter(|&s| s != 3) {
            let e = self.p[v].equip[s];
            if e.n > 0 && it(e.id).wears_to != 0 {
                let (worn, able) = Self::worn_state(&self.p[v], e.id);
                self.p[v].equip[s] = worn;
                self.mark(if able { M_ARMOUR_WORN } else { M_ARMOUR_LOST });
                any = true;
            }
        }
        if any {
            self.p[v].worn_changed(false); // swapped in place: no refresh of what is worn, so the bar stays as it was (D1 (b))
        }
        let worn = std::array::from_fn(|s| if self.p[v].equip[s].n > 0 { self.p[v].equip[s].id } else { 0 });
        crate::formulas::wear_armour(&mut self.r, worn);
    }

    /// CombatPulse.swing: the swing's rolls, its record (Duel.swing, Duel.swung), its effects, and the hit sent on its way.
    fn swing(&mut self, i: usize) -> bool {
        if self.sc.is_some() && crate::stealingcreation::npc(self, i) {
            return crate::stealingcreation::fam_swing(self, i); // a clay familiar's (an NPC's MeleeSwingHandler)
        }
        let o = self.target(i);
        let tick = self.tick;
        let weapon = self.p[i].weapon();
        let mut est = [0i32; 4];
        let (mut aoe, mut naoe) = ([(0u16, -1i32); _], 0usize);
        let mut n = 1;
        let (style, mut max) = (if self.p[i].spell >= 0 { 2 } else { self.p[i].cstyle as usize }, 0);
        // Player.getSwingHandler: the bar on and a special of this weapon's in its style's handler (none: an ordinary swing, the bar left on)
        let sp = handler(weapon);
        let special = style != 2 && self.p[i].spec_on && sp.is_some_and(|s| s.style() == style as i32);
        let set = self.p[i].wears_set(style);
        self.p[i].armour_set = set;
        let bot = self.p[i].bot.is_some();
        if style != 2 && self.p[i].spec_on && !special {
            self.mark(M_NO_SPECIAL);
        }
        let flight = true;
        let delay;
        let mut spell = -1;
        let mut verac = false;
        // two hits of one swing: Smite counts them as one; a second arrow lands behind the first
        let mut two = false;
        let mut second = false;
        let mut snap = false;
        if special && sp.is_some_and(|s| s.dorgeshuun()) && self.p[i].quests & specials::DORGESHUUN == 0 {
            self.p[i].spec_on = false; // DeathToTheDorgeshuun.maySpecial: the bar off, no swing
            return false;
        }
        // RangeSwingHandler.hasAmmo for a ranged swing: the quiver (a thrown weapon's own slot) as it stands, and whether both of a dark bow's arrows go
        let quiver = self.p[i].equip[if it(weapon).ammo_slot == 3 { 3 } else { 13 }];
        let mut shots = if it(weapon).wtype == 2 { 2 } else { 1 };
        if style == 1 {
            if shots == 2 && quiver.n < 2 {
                shots = 1;
            }
            if quiver.n < 1 || (!it(weapon).ammo.is_empty() && !it(weapon).ammo.contains(&quiver.id)) {
                self.p[i].stop_combat(tick);
                if special {
                    self.p[i].spec_on = false;
                }
                return false;
            }
        }
        // the specials that need no target, by the swing's timer with the bar left on: their effect, and no swing
        if let Some(s) = sp.filter(|s| special && s.instant() && *s != Sp::QuickSmash) {
            self.sanctuary(i, s);
            return false;
        }
        // the specials whose handler drains the bar and swings as its style's own (Liquefy drains none; a single-combat
        // zone's Powerstab and Spear Wall; Chain-hit, which lands from its own pulse)
        let plain = special && matches!(sp, Some(Sp::Liquefy | Sp::Powerstab | Sp::SpearWall | Sp::Chainhit));
        let chain = plain && sp == Some(Sp::Chainhit);
        if plain {
            let cost = sp.unwrap().cost();
            self.p[i].spec_on = false;
            if cost > self.p[i].spec_energy {
                return false;
            }
            self.p[i].spec_energy -= cost;
            if sp == Some(Sp::SpearWall) {
                self.p[i].wall_until = self.tick + 8; // SpearWallSpecialHandler: no melee hit hurts its wielder for 8 ticks
            }
        }
        let effect = it(quiver.id).bolt;
        let mut bolt = if style == 1 && effect != specials::DIAMOND { effect } else { -1 };
        let (mut fstyle, mut raw, mut freeze, mut disrupt, mut evoke) = (style, false, false, false, false);
        if style == 2 {
            if self.p[i].spell < 0 {
                return false; // a magic style left over with no spell clicked: the swing fails and the style follows the weapon again
            }
            spell = self.p[i].spell;
            let sp = spell_def(spell);
            // meetsRequirements: the level and the runes, which the swing takes (the world's rune_saving draws either way)
            if self.p[i].dynamic[MAG] < sp.level || !self.staff_held(i, sp) || !self.p[i].has_runes(sp) || (sp.bind > 0 && self.p[i].bind_delay > tick) {
                self.p[i].spell = -1;
                return false;
            }
            let combo = self.p[i].combo_runes(sp);
            let pays = !(self.r.next_double() < self.cfg.rune_saving);
            if let (true, Some((e, c, rest))) = (pays, combo.clone()) {
                for (id, k) in [(12850, e), (12851, c)].into_iter().chain(rest) {
                    if k > 0 {
                        let s = self.p[i].slot_of(id).unwrap();
                        let left = self.p[i].inv[s].n - k;
                        self.p[i].put(s, if left == 0 { Slot::default() } else { Slot { id, n: left } });
                    }
                }
            } else if pays && combo.is_none() {
                for &(id, k) in &sp.runes {
                    if self.p[i].staff_for(id) {
                        self.mark(M_STAFF);
                        continue;
                    }
                    let s = self.p[i].slot_of(id).unwrap();
                    let left = self.p[i].inv[s].n - k;
                    self.p[i].put(s, if left == 0 { Slot::default() } else { Slot { id, n: left } });
                }
            }
            let top = magic_max(sp.base);
            max = sp.base; // Duel.swung: the spell's most
            est[0] = if self.chance(i, 1.0) { self.r.random(top) } else { -1 };
            // a burst's or barrage's other targets in the 3x3 about the victim, in a multi-combat zone (BloodSpells, IceSpells.getTargets)
            if (self.pit.is_some() || self.cw.is_some() || self.cl.is_some() || self.sc.is_some()) && matches!(sp.kind, 6 | 8) {
                for t in if self.cw.is_some() { crate::castlewars::multihit(self, i, o) } else if self.cl.is_some() { crate::clanwars::multihit(self, i, o) } else if self.sc.is_some() { crate::stealingcreation::multihit(self, i, o) } else { crate::pit::multihit(self, i, o) } {
                    let hits = if t >= crate::castlewars::BAR { crate::castlewars::bar_chance(self, i) } else { self.chance_on(i, t, 1.0) };
                    let e = if hits { self.r.random(top) } else { -1 };
                    aoe[naoe] = (t as u16, e);
                    naoe += 1;
                }
            }
            if bot {
                self.mark(if est[0] < 0 { M_SPLASH } else if !sp.ancient { M_STANDARD } else { 0 });
            }
            self.p[i].spell = -1;
            self.p[i].stop_combat(tick);
            delay = 2 + (self.dist_of(i, o) * 0.5).ceil() as i32 + if sp.kind == 7 { 1 } else { 0 };
        } else if special && weapon == MAUL {
            // the maul's special by the swing's timer (its bar was on with no instant swing): the hit lands now
            if !self.maul(i, true) {
                return false;
            }
            if bot {
                self.mark(M_MAUL);
            }
            delay = 1;
        } else if special && !plain {
            let s = sp.unwrap();
            self.p[i].spec_on = false;
            let cost = s.cost();
            if cost > self.p[i].spec_energy {
                return false;
            }
            self.p[i].spec_energy -= cost;
            let mut d = if style == 1 { 1 + (self.dist_of(i, o) * 0.3).ceil() as i32 } else { 1 };
            self.mark(match weapon { 1215 => M_DAGGER, 1305 => M_CLEAVE, 11696 => M_WARSTRIKE, 11698 => M_HEALING, 861 => M_SNAPSHOT, 11235 => M_DESCENT, WHIP => M_DRAIN, DSCIM => M_SEVER, 1434 => M_SHATTER, _ => 0 });
            match s {
                Sp::Puncture => {
                    n = 2;
                    two = true;
                    for e in est.iter_mut().take(2) {
                        *e = if self.chance(i, 1.15) { let top = self.p[i].rolls().melee_max(1.15); self.r.random(top + 1) } else { 0 };
                    }
                }
                Sp::Judgement => {
                    if self.chance(i, 2.0) {
                        let top = (self.p[i].rolls().melee_max(1.1) as f64 * 1.25) as i32;
                        est[0] = self.r.random(top + 1);
                    }
                }
                Sp::SliceAndDice => {
                    n = 4;
                    let top = self.p[i].rolls().melee_max(1.0);
                    let roll = |f: &mut Fight, hi: i32, lo: i32| if f.chance(i, 1.0) { f.r.random2(lo, hi + 1) } else { 0 };
                    let h = roll(self, top - 1, top / 2);
                    est = if h > 0 {
                        [h, h / 2, h / 2 / 2, h / 2 / 2 + 1]
                    } else {
                        let h = roll(self, top * 7 / 8, top * 3 / 8);
                        if h > 0 {
                            [0, h, h / 2, h / 2 + 1]
                        } else {
                            let h = roll(self, top * 3 / 4, top / 4);
                            if h > 0 {
                                [0, 0, h, h + 1]
                            } else {
                                let h = roll(self, top * 5 / 4, top / 4);
                                if h > 0 { [0, 0, 0, h] } else { let h = self.r.random(2); [0, 0, h, h] }
                            }
                        }
                    };
                }
                // a dragon longsword's Cleave
                Sp::Cleave => {
                    if self.chance(i, 1.0) {
                        let top = self.p[i].rolls().melee_max(1.25);
                        est[0] = self.r.random(top + 1);
                    }
                }
                // a Bandos godsword's Warstrike: the hit as rolled comes off the victim's Defence, then its Strength,
                // prayer points, Attack, Magic and Ranged
                Sp::Warstrike => {
                    if self.chance(i, 2.0) {
                        let top = (self.p[i].rolls().melee_max(1.1) as f64 * 1.1) as i32;
                        est[0] = self.r.random(top + 1);
                    }
                    let v = &mut self.p[o];
                    let mut left = est[0];
                    for s in [DEF, STR, PRAY, ATT, MAG, RNG] {
                        if left <= 0 {
                            break;
                        }
                        let had = if s == PRAY { v.prayer_points.ceil() as i32 } else { v.dynamic[s] };
                        if s == PRAY {
                            v.prayer_points = (v.prayer_points - left as f64).max(0.0);
                        } else {
                            v.dynamic[s] = (had - left).max(0);
                        }
                        left -= had;
                    }
                }
                // a Saradomin godsword's Healing Blade
                Sp::HealingBlade => {
                    if self.chance(i, 2.0) {
                        let top = self.p[i].rolls().melee_max(1.1);
                        est[0] = self.r.random(top + 1);
                        let p = &mut self.p[i];
                        p.hp = (p.hp + (est[0] / 2).max(10)).min(p.fixed[HP]).max(p.hp);
                        p.prayer_points = (p.prayer_points + (est[0] as f64 * 0.25).max(5.0)).min(p.fixed[PRAY] as f64);
                    }
                }
                // the whip's Energy Drain (ten of the victim's run energy to the attacker), the dragon scimitar's Sever
                // (the victim's protection prayers off, and not on again for 8 ticks), the dragon mace's Shatter
                Sp::EnergyDrain | Sp::Sever | Sp::Shatter => {
                    if self.chance(i, 1.25) {
                        let top = self.p[i].rolls().melee_max(if s == Sp::Shatter { 1.5 } else { 1.0 });
                        est[0] = self.r.random(top + 1);
                        if s == Sp::Sever {
                            let off = self.p[o].build.overheads(); // the open book's: a Deflect on the curses
                            for pr in [off[0], off[2], off[1]] {
                                if self.p[o].praying(pr) {
                                    self.p[o].toggle(pr);
                                }
                            }
                            self.p[o].severed = 8;
                        }
                    }
                    if s == Sp::EnergyDrain {
                        self.p[o].run_energy = (self.p[o].run_energy - 10.0).max(0.0);
                        self.p[i].run_energy = (self.p[i].run_energy + 10.0).min(100.0);
                    }
                }
                // a magic shortbow's Snapshot: two arrows at once, no prayer in their strength
                Sp::Snapshot => {
                    two = true;
                    second = true;
                    snap = true;
                    max = { let mut r = self.p[i].rolls(); (r.prayers, r.curse) = (&[], [0.0; 7]); r.ranged_max(1.0, false) };
                    for e in est.iter_mut().take(2) {
                        *e = if self.chance(i, 1.43) { self.r.random(max + 1) } else { 0 };
                    }
                    self.use_ammo(i, weapon, quiver, 1);
                }
                // a dark bow's Descent of Darkness (of Dragons with dragon arrows): each arrow no less than 5 (8)
                Sp::Descent => {
                    let (m, least) = if quiver.id == 11212 { (1.5, 8) } else { (1.3, 5) };
                    max = self.p[i].rolls().ranged_max(m, false);
                    for e in est.iter_mut().take(shots as usize) {
                        *e = least + if self.chance(i, 1.0) { self.r.random(max - least + 1) } else { 0 };
                    }
                    two = shots == 2;
                    second = two; // its arrows spent once, in postSwing (D1 (a2): its swing spent them too)
                }
                _ => {
                    let out = self.special(i, o, s, quiver);
                    (est, n, two, max, d) = (out.est, out.n, out.two, out.max, out.delay);
                    (fstyle, raw, freeze, disrupt, evoke) = (out.pstyle, out.raw, out.freeze, out.disrupt, out.evoke);
                    if evoke {
                        bolt = out.bolt;
                    }
                }
            }
            delay = d;
        } else if style == 1 {
            // a diamond bolt's armour piercing: BoltEffect.canFire, OSRS's 5% against a player; a tenth more from a zaryte crossbow
            let pierce = effect == specials::DIAMOND && self.r.next_double() < 0.05;
            if pierce || self.chance(i, 1.0) {
                let power = if weapon == specials::ZARYTE { 1.1 } else { 1.0 };
                max = if pierce { (self.p[i].rolls().ranged_max(1.0, true) as f64 * 1.15 * power) as i32 } else { self.ranged_hit(i, 1.0, chain) };
                est[0] = self.r.random(max + 1);
            }
            if shots == 2 {
                // a dark bow's second arrow; one that misses hits 0 (D1 (a): it had landed the first's hit again)
                two = true;
                second = true;
                est[1] = if self.chance(i, 1.0) { let top = self.p[i].rolls().ranged_max(1.0, false); self.r.random(top + 1) } else { self.mark(M_COPY); 0 };
                self.mark(M_DOUBLE);
            }
            let hp = self.p[o].hp;
            if !self.p[o].praying(PROTECT[1]) { // CombatSwingHandler.capAtSwing: a protected hit is capped after the cut
                est[0] = est[0].min(hp);
                if est[0] + est[1] > hp {
                    est[1] -= est[0] + est[1] - hp;
                }
            }
            delay = 1 + (self.dist_of(i, o) * 0.3).ceil() as i32;
            if bot {
                self.mark(if it(weapon).set == 3 { M_KARIL } else { M_BOW });
            }
        } else {
            // Verac's set: one swing in four goes through armour and prayer
            if set == 5 && self.r.random(4) == 1 {
                verac = true;
                self.mark(M_VERAC);
            }
            if bot {
                self.mark(M_MELEE | if set == 1 && self.p[i].hp < self.p[i].fixed[HP] { M_DHAROK } else { 0 });
            }
            // DualWield: a drygore with its off-hand rolls each hand, the main hand's to two thirds of the max, the
            // off-hand's to the rest, as two hitsplats in one battle state; an off-hand at 0 shows none
            let shield = self.p[i].equip[5];
            let dual = shield.n > 0 && crate::formulas::dual(weapon, shield.id);
            if dual {
                max = self.p[i].rolls().melee_max(1.0);
                est[0] = if self.chance(i, 1.0) { self.r.random(max - max / 3 + 1) } else { 0 };
                est[1] = if self.chance(i, 1.0) { self.r.random(max / 3 + 1) } else { 0 };
            } else if verac || self.chance(i, 1.0) {
                max = self.p[i].rolls().melee_max(1.0);
                est[0] = self.r.random(max + 1);
            }
            if !self.p[o].praying(PROTECT[0]) { // CombatSwingHandler.capAtSwing: a protected hit is capped after the cut
                let hp = self.p[o].hp;
                est[0] = est[0].min(hp);
                if est[0] + est[1] > hp {
                    est[1] -= est[0] + est[1] - hp;
                }
            }
            two = dual && est[1] > 0;
            second = two; // DualWield.impact: the off-hand a tick after the main hand's, as a second arrow
            delay = 1;
        }
        if i == 1 && self.cfg.hit_scale != 1.0 {
            for e in est.iter_mut().filter(|e| **e > 0) {
                *e = (*e as f64 * self.cfg.hit_scale) as i32; // a drill's scaled hits (no engine option)
            }
        }
        if two {
            n = 2;
        }
        // Duel.swing: the swing as its victim sees it go out
        let a = self.p[i].rolls();
        let roll = match style { 2 => a.magic_accuracy(), 1 => a.ranged_accuracy(), _ => a.melee_accuracy() };
        // its special by the weapon worn now: a thrown special's last javelin gone with it is a swing of no special
        let seen = special && handler(self.p[i].weapon()) == sp;
        let mut sw = Swing { by: i as u8, tick, style: style as i32, special: seen, lands: tick + delay, prayer: self.p[o].overhead(), speed: if style == 2 { 5 } else { self.p[i].attack_speed },
            bonus_type: if style == 2 { 3 } else { self.p[i].bonus_type }, roll, damage: 0, max: 0 };
        // adjustBattleState: a poisoned blade's roll, protection, the weapon's wear, Smite, a spell's effect
        if style == 0 && est[0] > 0 && it(weapon).poison > 0 && self.r.random(10) < 4 {
            let s = it(weapon).poison;
            let v = &mut self.p[o];
            if v.poison == 0 {
                v.poison = 1;
                v.severity = s;
            } else if v.severity <= s {
                v.severity = s;
            }
        }
        // RangeSwingHandler.adjustBattleState: a poisoned arrow's, bolt's or thrown weapon's roll
        if style == 1 && it(quiver.id).ammo_poison > 8 && est[0] > 0 && self.r.random(10) < 4 {
            let s = it(quiver.id).ammo_poison;
            let v = &mut self.p[o];
            if v.poison == 0 {
                v.poison = 1;
                v.severity = s;
            } else if v.severity <= s {
                v.severity = s;
            }
        }
        let smite = self.p[i].praying(P_SMITE);
        let mut total = 0;
        for k in 0..n {
            if est[k] > 0 {
                est[k] = if raw { est[k].min(self.p[o].hp) } else { self.formatted(i, fstyle, est[k], verac) };
                total += est[k];
                if smite && !two && est[k] > 0 && self.p[o].prayer_points > 0.0 {
                    self.p[o].prayer_points = (self.p[o].prayer_points - est[k] as f64 * 0.25).max(0.0);
                }
            }
        }
        for (t, e) in aoe[..naoe].iter_mut() {
            if *e > 0 && *t as usize >= crate::castlewars::BAR {
                // adjustBattleState on each target with the main victim (formatHit caps at its hitpoints), then the barricade's own
                *e = (*e).min(self.p[o].hp).min(crate::castlewars::bar_hp(self, *t as usize));
                total += *e;
            } else if *e > 0 {
                *e = self.formatted_on(i, *t as usize, o, 2, *e, false);
                total += *e;
                let v = &mut self.p[*t as usize];
                if smite && *e > 0 && v.prayer_points > 0.0 {
                    v.prayer_points = (v.prayer_points - *e as f64 * 0.25).max(0.0);
                }
            }
        }
        self.wear_weapon(i);
        // AncientCurses.onHit, after each state's weapon wear (checkWeaponDegrades draws first)
        if !two {
            for k in 0..n {
                self.cursed(i, o, est[k].max(0)); // each battle state's own (the claws' four)
            }
            if n == 4 {
                self.cursed(i, o, 0); // the claws' own state after its four, its hit none
            }
        }
        if disrupt {
            // Korasi's sword: its hit is a target state's, adjusted first; then its own state's, with no hit
            self.wear_weapon(i);
            self.cursed(i, o, 0);
        }
        if freeze && est[0] > 0 && self.p[o].frozen == 0 && self.p[o].immune == 0 {
            self.p[o].frozen = 1; // Ice Cleave: Frozen for 33 ticks, refused while frozen or immune
            self.p[o].frozen_at = 33;
        }
        for k in 0..naoe {
            let (t, e) = aoe[k];
            if (t as usize) < crate::castlewars::BAR {
                self.cursed(i, t as usize, e.max(0)); // MagicSwingHandler: each target's own state, on that target
            }
        }
        if smite && two && total > 0 && self.p[o].prayer_points > 0.0 {
            self.p[o].prayer_points = (self.p[o].prayer_points - total as f64 * 0.25).max(0.0);
        }
        if two {
            self.cursed(i, o, est[0].max(0) + est[1].max(0)); // one state, its secondary hit with it
        }
        if style == 2 && spell == crate::wild::TELEBLOCK as i32 && self.wild.is_some() {
            crate::wild::teleblock(self, i); // TeleblockSpell.fireEffect
        }
        if style == 2 && est[0] != -1 {
            let sp = spell_def(spell);
            if sp.blood {
                let heal = est[0] / 4;
                if heal > 0 {
                    let p = &mut self.p[i];
                    p.hp = (p.hp + heal).min(p.fixed[HP]).max(p.hp);
                }
            } else if sp.ice && self.p[o].frozen == 0 && self.p[o].immune == 0 {
                self.p[o].frozen = 1;
                self.p[o].frozen_at = (sp.kind - 4) * 8;
                if bot {
                    self.mark(M_FREEZE);
                }
            } else if sp.bind > 0 {
                // BindSpell.fireEffect (the arms): the victim's walk reset and its movement locked (Lock.lock: never
                // shortened), the caster's next binding spell held off; Bind's own hit dropped (estimatedHit -2: no impact)
                let v = &mut self.p[o];
                v.q_reset();
                if sp.bind > v.bound - tick {
                    v.bound = tick + sp.bind;
                }
                self.p[i].bind_delay = tick + sp.bind + 2;
                if sp.no_hit {
                    total -= est[0].max(0);
                    est[0] = -1;
                }
            }
            if bot && sp.blood && est[0] / 4 > 0 {
                self.mark(M_BLOOD);
            }
        }
        if style == 2 && naoe > 0 {
            let sp = spell_def(spell);
            for &(t, e) in &aoe[..naoe] {
                let t = t as usize;
                if e == -1 {
                    continue;
                }
                if sp.blood {
                    let p = &mut self.p[i];
                    p.hp = (p.hp + e / 4).min(p.fixed[HP]).max(p.hp);
                } else if sp.ice && t < self.p.len() && self.p[t].frozen == 0 && self.p[t].immune == 0 {
                    self.p[t].frozen = 1;
                    self.p[t].frozen_at = (sp.kind - 4) * 8;
                }
            }
        }
        sw.damage = total.max(0);
        sw.max = max.max(0);
        if let Some(t) = self.tape.as_deref_mut() {
            t.swing(i, o as i32, style as i32, if style == 2 { crate::tape::spell(spell_def(spell)) } else { -1 }, sw.special, weapon);
        }
        self.record(i, sw, flight);
        // addExperience: Hitpoints and the attack style's skill by the damage (a spell's own beside it)
        if !(special && weapon == MAUL) {
            let hit = total.max(0) as f64;
            let rate = self.cfg.xp;
            let was = self.p[i].fixed;
            let p = &mut self.p[i];
            if style == 2 {
                p.gain(MAG, spell_def(spell).xp * rate);
                if hit >= 1.0 {
                    p.gain(HP, hit * 1.33 * rate);
                    p.gain(MAG, hit * 4.0 * rate);
                }
            } else {
                p.gain(HP, hit * 1.33 * rate);
                match p.style {
                    crate::formulas::ACCURATE => p.gain(ATT, hit * 4.0 * rate),
                    crate::formulas::AGGRESSIVE => p.gain(STR, hit * 4.0 * rate),
                    crate::formulas::DEFENSIVE => p.gain(DEF, hit * 4.0 * rate),
                    crate::formulas::CONTROLLED => {
                        let each = hit * 4.0 / 3.0 * rate;
                        p.gain(ATT, each);
                        p.gain(STR, each);
                        p.gain(DEF, each);
                    }
                    crate::formulas::RANGE_ACCURATE | 5 => p.gain(RNG, hit * 4.0 * rate),
                    crate::formulas::LONG_RANGE => {
                        p.gain(RNG, hit * 2.0 * rate);
                        p.gain(DEF, hit * 2.0 * rate);
                    }
                    _ => {}
                }
            }
            if self.p[i].fixed != was {
                self.mark(M_LEVEL);
            }
        }
        if style == 1 {
            // postSwing's useAmmo (a special's second asking)
            self.use_ammo(i, weapon, quiver, shots);
        }
        // the set's effect: Guthan's heals by the hit, Ahrim's saps Strength, Karil's and Torag's roll for what a duel does not feel
        match set {
            2 => {
                if self.r.random(100) < 25 {
                    let p = &mut self.p[i];
                    p.hp = (p.hp + est[0]).min(p.fixed[HP]).max(p.hp);
                    self.mark(M_GUTHAN);
                }
            }
            0 => {
                if self.r.random(100) < 25 {
                    let v = &mut self.p[o];
                    v.dynamic[STR] = (v.dynamic[STR] - 5).max(0);
                    self.mark(M_AHRIM);
                }
            }
            3 | 4 => {
                if est[0] > 0 {
                    self.mark(if set == 4 { M_TORAG } else { M_KARIL_SET });
                    if self.r.random(100) < 25 && set == 4 {
                        self.p[o].run_energy = (self.p[o].run_energy - 20.0).max(0.0);
                    }
                }
            }
            _ => {}
        }
        let later = if second { est[1] } else { -1 };
        let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
        self.hits[slot] = Hit { live: true, by: i as u8, to: o as u8, delay: delay - 1, passed: 0, impact: false, est, n: if second { 1 } else { n }, later, plain: false, snap, aoe, naoe: naoe as u8, chain: chain as u8, bolt, evoke };
        self.q.push(Pulse::Hit(slot as u8));
        if chain && delay - 1 < 1 {
            self.chain_hit(slot); // visualizeImpact at the swing
        }
        true
    }

    /// ChainhitSpecialHandler.visualizeImpact: the throw's hit lands from a pulse of its own a tick on (handleHit).
    fn chain_hit(&mut self, h: usize) {
        let hit = self.hits[h];
        let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
        self.hits[slot] = Hit { delay: 0, passed: 0, impact: true, n: 1, later: -1, plain: true, chain: 2, bolt: -1, evoke: false, ..hit };
        self.q.push(Pulse::Hit(slot as u8));
    }

    /// Duel.swing and Duel.swung: the swing in its side's record and, when its hit is in flight, in its victim's.
    fn record(&mut self, i: usize, sw: Swing, flight: bool) {
        let o = self.target(i);
        if o != self.foe(i) {
            return; // Duel.swing's hook keeps a swing at its partner only
        }
        let p = &mut self.p[i];
        if p.venged && p.venge_at - VENGE_DELAY == sw.tick {
            p.venge_hid = sw.tick; // DuelMacro.swung: the swing's animation hides the tick's Vengeance cast
            p.ev_venge[1] += sw.special as i32; // the lesson's measure: hidden on its own special
        }
        if sw.special {
            let v = &mut self.p[o];
            v.ev_venge[2] += 1;
            v.ev_venge[3] += v.venged as i32;
        }
        let p = &mut self.p[i];
        p.swing = Some(sw);
        p.by_style[sw.style as usize] = Some(sw);
        p.log.copy_within(0..15, 1);
        p.log[0] = sw;
        p.nlog += 1;
        p.tally[sw.style as usize] += 1;
        if (0..3).contains(&sw.prayer) {
            p.tally[3 + sw.prayer as usize] += 1;
        }
        p.tally[if sw.prayer != sw.style { 6 } else { 7 }] += 1;
        let v = &mut self.p[o];
        if flight && v.nincoming < INCOMING {
            v.incoming[v.nincoming] = sw;
            v.nincoming += 1;
        }
    }

    /// QuickSmashSpecialHandler.swing: the granite maul's special, landed at once; false when it does not go out.
    /// `cycle`: by the swing's timer, not the bar's click.
    pub fn maul(&mut self, i: usize, cycle: bool) -> bool {
        let o = self.target(i);
        let (a, b) = ((self.p[i].x, self.p[i].y), (self.p[o].x, self.p[o].y));
        let beside = (a.0 - b.0).abs() + (a.1 - b.1).abs() <= 1;
        if !self.p[i].victim || !beside || self.dying(i) {
            return false; // no victim (the special is not for a first strike), out of reach or in its death (DeathTask.isDead): the bar stays as it is
        }
        if !self.p[i].spec_on {
            return false;
        }
        self.p[i].spec_on = false;
        if self.p[i].spec_energy < 50 {
            return false;
        }
        self.p[i].spec_energy -= 50;
        let mut hit = 0;
        let (accuracy, defence, top) = { let (ar, vr) = (self.p[i].rolls(), self.p[o].rolls()); (ar.melee_accuracy(), vr.defence(ar.bonus_type), ar.melee_max(1.0)) };
        if self.m.next_double() < chance(accuracy, defence, 1.0) {
            hit = self.r.random(top + 1);
        }
        if self.p[o].praying(P_MELEE) {
            hit = (hit as f64 * 0.6) as i32;
        }
        if i == 1 && self.cfg.hit_scale != 1.0 {
            hit = (hit as f64 * self.cfg.hit_scale) as i32;
        }
        self.impact(o, hit, false, Some(i));
        if !cycle {
            let sw = Swing { by: i as u8, tick: self.tick, style: 0, special: true, lands: self.tick, prayer: self.p[o].overhead(), speed: self.p[i].attack_speed, bonus_type: self.p[i].bonus_type,
                roll: accuracy, damage: 0, max: 0 };
            if let Some(t) = self.tape.as_deref_mut() {
                t.swing(i, o as i32, 0, -1, true, MAUL);
            }
            self.record(i, sw, false);
        }
        true
    }

    /// ImpactHandler.handleImpact on side v: the hitsplat, and the fight's end when it has nothing left.
    fn impact(&mut self, v: usize, hit: i32, poison: bool, by: Option<usize>) {
        if self.fog.is_some() && crate::fog::shielded(self, v) || self.bounty.is_some() && crate::bounty::shielded(self, v) || self.wild.is_some() && crate::wild::shielded(self, v) || self.pit.is_some() && crate::pit::shielded(self, v) || self.cl.is_some() && crate::clanwars::shielded(self, v) || self.cw.is_some() && crate::castlewars::shielded(self, v) || self.sc.is_some() && crate::stealingcreation::shielded(self, v) {
            return; // ImpactHandler's disabled ticks: a death and the ticks after it take no hit
        }
        let tick = self.tick;
        let p = &mut self.p[v];
        let hit = hit.min(p.hp);
        p.hp -= hit;
        if let Some(b) = by.filter(|&b| b != v) {
            self.p[b].credit += hit;
        }
        if let Some(t) = self.tape.as_deref_mut().filter(|_| !poison || hit > 0) {
            t.hit(v, hit, if poison { 2 } else { 1 });
        }
        if self.sc.is_some() {
            crate::stealingcreation::logged(self, v, hit); // ImpactHandler's player log
        }
        let p = &mut self.p[v];
        if poison && hit == 0 {
            return;
        }
        if p.nhits < 8 {
            p.hits[p.nhits] = hit;
            p.nhits += 1;
        }
        if p.hp < 1 && self.fog.is_some() {
            crate::fog::fall(self, v);
        } else if p.hp < 1 && self.bounty.is_some() {
            crate::bounty::fall(self, v);
        } else if p.hp < 1 && self.wild.is_some() {
            crate::wild::fall(self, v);
        } else if p.hp < 1 && self.pit.is_some() {
            crate::pit::fall(self, v);
        } else if p.hp < 1 && self.cl.is_some() {
            crate::clanwars::fall(self, v);
        } else if p.hp < 1 && self.cw.is_some() {
            crate::castlewars::fall(self, v);
        } else if p.hp < 1 && self.sc.is_some() {
            crate::stealingcreation::fall(self, v);
        } else if p.hp < 1 {
            // the fight zone's death: both stop where they stand
            p.dead = true;
            for q in self.p.iter_mut() {
                if q.running {
                    q.stop_combat(tick);
                }
                q.clear_pulse(tick);
            }
        }
    }

    /// ImpactHandler.manualHit (core.api.impact): a hit no swing made, at most what is left, now.
    pub(super) fn impact_manual(&mut self, v: usize, hit: i32) {
        let hit = hit.min(self.p[v].hp);
        self.impact(v, hit, false, None);
    }

    /// Player.onImpact's Vengeance and ring of recoil on side v, struck by a battle state's hit `est` and its secondary
    /// hit (-1: none): Vengeance deals three quarters of the hit back and is spent, the ring a tenth (up) of each. A duel's
    /// death starts no DeathTask, so a killing blow is answered too.
    pub fn struck(&mut self, v: usize, by: usize, est: i32, secondary: i32) {
        let recoil = self.p[v].equip[12].n > 0 && self.p[v].equip[12].id == RECOIL; // read once, as the engine's
        if est > 0 {
            if self.p[v].venged {
                self.p[v].venged = false;
                self.impact_manual(by, (est as f64 * 0.75) as i32);
            }
            if recoil {
                self.recoil(v, by, est);
            }
        }
        if secondary > 0 && recoil {
            self.recoil(v, by, secondary);
        }
    }

    /// ImpactHandler.handleRecoilEffect: a tenth of the hit (up) back, at most the charges left; the ring shatters on its
    /// last (off the hand, the next ring's 40 charges kept).
    fn recoil(&mut self, v: usize, by: usize, hit: i32) {
        let mut damage = (hit as f64 * 0.1).ceil() as i32;
        let p = &mut self.p[v];
        if damage >= p.recoil {
            damage = p.recoil;
            p.equip[12] = Slot::default();
            p.worn_changed(false);
            p.recoil = 40;
        } else {
            p.recoil -= damage;
        }
        if damage > 0 {
            self.impact_manual(by, damage);
        }
    }

    /// Whether Vengeance would go out from side i now (MagicSpell.castSpell, VengeanceSpell.cast).
    pub fn venge_ready(&self, i: usize) -> bool {
        let p = &self.p[i];
        p.build.lunar && p.magic_delay <= self.tick && p.venge_at <= self.tick && p.dynamic[MAG] >= 94 && VENGE_COST.iter().all(|&(id, n)| p.count(id) >= n)
    }

    /// The Vengeance click (MagicTabInterface, MagicSpell.castSpell, VengeanceSpell.cast): the runes, Vengeance on, 50
    /// ticks to the next, the spell's experience, the magic delay. The click is a packet's, outside the pair's rolls:
    /// the rune_saving dial's draw is the world's, which the kernel has none of, so a cast always pays (20 casts' runes,
    /// at most 20 casts in a fight's 1,000 ticks).
    fn venge(&mut self, i: usize) {
        if !self.venge_ready(i) {
            return;
        }
        let tick = self.tick;
        let xp = 112.0 * self.cfg.xp;
        let p = &mut self.p[i];
        for (id, n) in VENGE_COST {
            let s = p.slot_of(id).unwrap();
            let left = p.inv[s].n - n;
            p.put(s, if left == 0 { Slot::default() } else { Slot { id, n: left } });
        }
        p.venge_at = tick + VENGE_DELAY;
        p.venged = true;
        p.ev_venge[0] += 1;
        p.gain(MAG, xp);
        p.magic_delay = tick + 3;
    }

    /// Entity.onImpact: a side hit while idle fights back, at whoever hit it.
    fn retaliate(&mut self, v: usize, by: usize) {
        let p = &self.p[v];
        let npc = self.sc.is_some() && crate::stealingcreation::npc(self, v); // an NPC fights back walking or not
        if !p.attacking() && p.locked <= self.tick && p.next_attack < self.tick && (npc || p.qlen == 0 && !p.moving_pulse()) {
            self.attack_on(v, by);
        }
    }

    // ---- the clicks ----

    /// EquipmentContainer.add from the inventory: the Wield or Wear click on `slot`.
    pub(crate) fn wield(&mut self, i: usize, slot: usize, id: i32) {
        let p = &mut self.p[i];
        if p.inv[slot].id != id || p.inv[slot].n == 0 {
            return;
        }
        let d = it(id);
        if p.quests & quest_of(id) != quest_of(id) || d.slot < 0 || (0..7).any(|k| p.fixed[k] < d.req[k]) {
            return;
        }
        let es = d.slot as usize;
        let count = p.inv[slot].n; // a stack (thrown weapons, arrows) is worn whole, onto the same one already worn
        if d.stackable && p.wears(id) {
            p.put(slot, Slot::default());
            p.equip[es].n += count;
            p.worn_changed(false);
            return;
        }
        let mut off = [0usize; 2];
        let mut n = 0;
        if p.equip[es].n > 0 {
            off[n] = es;
            n += 1;
        }
        if d.two_handed && p.equip[5].n > 0 {
            off[n] = 5;
            n += 1;
        } else if es == 5 && p.equip[3].n > 0 && it(p.equip[3].id).two_handed {
            off[n] = 3;
            n += 1;
        }
        p.put(slot, Slot::default());
        if p.free_slots() < n {
            p.add(id, count, None); // no room for what comes off: the item goes back
            return;
        }
        let mut weapon = es == 3;
        for &s in &off[..n] {
            let old = p.equip[s];
            p.equip[s] = Slot::default();
            p.add(old.id, old.n, Some(slot));
            weapon |= s == 3;
        }
        p.equip[es] = Slot { id, n: count };
        p.worn_changed(weapon);
    }

    /// ConsumableListener: the Eat or Drink click on `slot`.
    pub(crate) fn consume(&mut self, i: usize, slot: usize, id: i32) {
        let tick = self.tick;
        let p = &mut self.p[i];
        let max = p.fixed[HP];
        let heal = |p: &mut Fighter, n: i32| p.hp = if p.hp + n > max { max.max(p.hp) } else { p.hp + n }; // Skills.heal: never lowers hitpoints over the maximum
        let eaten = |p: &mut Fighter| if p.inv[slot].id == id { p.put(slot, Slot::default()) };
        let mut fed = 0;
        match id {
            KARAMBWAN => {
                if p.next_consume < tick {
                    eaten(p);
                    heal(p, 18);
                    fed = 18;
                    p.next_consume = tick + 2;
                    p.next_eat = tick + 2;
                    p.next_attack = p.next_attack.max(tick) + 3;
                }
            }
            SHARK | 333 | 379 | 373 => {
                if p.next_consume < tick && p.next_eat < tick {
                    eaten(p);
                    fed = match id { 333 => 7, 379 => 12, 373 => 14, _ => 20 }; // a bot's trout, lobster, swordfish
                    heal(p, fed);
                    p.next_eat = tick + 2;
                    p.next_attack = p.next_attack.max(tick) + 3;
                }
            }
            _ => {
                if !(p.next_consume < tick && p.next_drink < tick) {
                    return;
                }
                let Some((kind, dose)) = POTIONS.iter().enumerate().find_map(|(k, ids)| ids.iter().position(|&x| x == id).map(|d| (k, d))) else { return };
                if p.inv[slot].id == id {
                    p.put(slot, Slot { id: if dose < 3 { POTIONS[kind][dose + 1] } else { VIAL }, n: 1 });
                }
                // Skills.updateLevel(skill, amount, maximum)
                fn update(p: &mut Fighter, s: usize, amount: i32, maximum: i32) {
                    if amount > 0 && p.dynamic[s] > maximum {
                        return;
                    }
                    let l = p.dynamic[s] + amount;
                    p.dynamic[s] = if l < 0 { 0 } else if (amount < 0 && l < maximum) || (amount > 0 && l > maximum) { maximum } else { l };
                }
                let boost = |p: &mut Fighter, s: usize, base: f64, bonus: f64| {
                    let st = p.fixed[s];
                    let delta = (base + bonus * st as f64) as i32;
                    update(p, s, delta, if delta >= 0 { st + delta } else { 0 });
                };
                match kind {
                    0 => boost(p, ATT, 5.0, 0.15),
                    1 => boost(p, STR, 5.0, 0.15),
                    2 => p.prayer_points = (p.prayer_points + (7.0 + p.fixed[PRAY] as f64 * 0.25).floor()).min(p.fixed[PRAY] as f64),
                    3 => boost(p, RNG, 4.0, 0.1),
                    4 => {
                        let amount = ((max as f64 * 0.15).floor() as i32).min(((1.0 + 0.15) * max as f64 - p.hp as f64) as i32);
                        p.hp += 2 + amount;
                        boost(p, ATT, 0.0, -0.10);
                        boost(p, STR, 0.0, -0.10);
                        boost(p, MAG, 0.0, -0.10);
                        boost(p, RNG, 0.0, -0.10);
                        boost(p, DEF, 2.0, 0.2);
                    }
                    _ => {
                        for s in [ATT, DEF, STR, RNG, PRAY, MAG] {
                            let st = p.fixed[s];
                            let b = (8.0 + st as f64 * 0.25) as i32;
                            if p.dynamic[s] < st {
                                update(p, s, b, st);
                            }
                            if s == PRAY {
                                p.prayer_points = (p.prayer_points + b as f64).max(0.0).min(st as f64);
                            }
                        }
                    }
                }
                p.next_drink = tick + 1;
            }
        }
        // Consumable.consume: food heals a tenth more with the Hitpoints cape or a Max cape worn (SkillcapeFunctions.extra:
        // the fraction a chance of one more, drawn whatever it is), once there is room
        let cape = self.p[i].equip[1];
        if fed > 0 && cape.n > 0 && matches!(cape.id, 9768 | 9769 | 14663 | 14692 | 14694 | 14696 | 14698 | 14690 | 14717 | 14719 | 14721 | 14723) {
            let bonus = fed as f64 * 0.1;
            let extra = bonus as i32 + (self.r.next_double() < bonus % 1.0) as i32;
            let p = &mut self.p[i];
            if extra > 0 && p.hp < max {
                p.hp = (p.hp + extra).min(max);
            }
        }
    }

    /// The walk click's MovementPulse.update; true when it ends.
    fn walk_pulse(&mut self, i: usize) -> bool {
        let (g, tick) = (self.ground, self.tick);
        let p = &mut self.p[i];
        p.weak = p.weak.wrapping_add(1); // MovementPulse.update's clearInferiorScripts
        let me = (p.x, p.y);
        if p.walk_interact.is_none() || (p.qlen <= 1 && euclid(p.walk_interact.unwrap(), me) > 0.0) || (p.walk_truncated && euclid(p.walk_to, me) < 14.0) {
            let mag = euclid(me, p.walk_to);
            let path = if mag >= crate::path::WALK_REACH {
                let (vx, vy) = ((p.walk_to.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (p.walk_to.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
                p.walk_truncated = true;
                route(g, me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
            } else {
                p.walk_interact = None;
                p.walk_truncated = false;
                route(g, me, p.walk_to, 0)
            };
            p.walk_near = !path.ok || path.near;
            if !path.points.is_empty() {
                p.q_reset();
                for &(x, y) in path.points.iter() {
                    p.add_path(x as i32, y as i32);
                }
                if p.walk_interact.is_none() {
                    p.walk_interact = path.points.last().map(|&(x, y)| (x as i32, y as i32));
                }
            }
        }
        if p.walk_interact == Some(me) {
            return true;
        }
        if p.stall_at == Some(me) && (p.qlen == 0 || p.bound > tick) {
            p.stall += 1;
            if p.stall >= 15 {
                return true;
            }
        } else {
            p.stall_at = Some(me);
            p.stall = 0;
        }
        false
    }

    /// Whether side i holds what the Bench lets it cast `sp` from (Cfg.staves).
    fn staff_held(&self, i: usize, sp: &Spell) -> bool {
        !self.cfg.staves || !sp.ancient || AUTOCASTS.contains(&self.p[i].weapon())
    }

    /// MagicSpell.castSpell on the opponent: the spell clock, the book, 15 tiles; CombatSpell.cast: level and runes.
    pub(crate) fn cast(&mut self, i: usize, spell: i32) {
        let tick = self.tick;
        let sp = spell_def(spell);
        let p = &self.p[i];
        if p.magic_delay > tick || p.ancient != sp.ancient || !self.staff_held(i, sp) || self.dist_of(i, self.foe(i)) > 15.0 || p.dynamic[MAG] < sp.level || !p.has_runes(sp) || (sp.bind > 0 && p.bind_delay > tick) {
            return;
        }
        if spell == crate::wild::TELEBLOCK as i32 && !(self.wild.is_some() && crate::wild::can_cast_teleblock(self, i)) {
            return; // TeleblockSpell.cast: both in the Wilderness, the victim not teleblocked yet
        }
        self.p[i].spell = spell;
        self.p[i].update_style(); // Properties.setSpell
        if self.p[i].attacking() {
            let o = self.foe(i);
            let p = &mut self.p[i];
            p.timeout = 0;
            p.q_reset();
            if p.target as usize != o {
                // CombatSpell.cast: the pulse's victim the spell's target (CombatPulse.setVictim)
                (p.target, p.chase_prev, p.chase_interact) = (o as u8, None, None);
            }
        } else {
            self.attack(i);
        }
        self.p[i].magic_delay = tick + 3;
    }

    /// The minigames' interaction locks (a death's, a climb's, a barrier's): an item click does nothing.
    fn item_locked(&self, i: usize) -> bool {
        self.p[i].locked > self.tick || self.fog.is_some() && crate::fog::locked(self, i) || self.bounty.is_some() && crate::bounty::locked(self, i) || self.wild.is_some() && crate::wild::locked(self, i) || self.pit.is_some() && crate::pit::locked(self, i) || self.cl.is_some() && crate::clanwars::locked(self, i) || self.cw.is_some() && crate::castlewars::locked(self, i) || self.sc.is_some() && crate::stealingcreation::locked(self, i)
    }

    fn packets(&mut self) {
        let tick = self.tick;
        for k in 0..self.packets.len() {
            match self.packets.get(k) {
                Packet::Item(i, slot, id, op) => {
                    let p = &mut self.p[i as usize];
                    if p.inv[slot as usize].id != id || p.inv[slot as usize].n == 0 {
                        continue;
                    }
                    if self.item_locked(i as usize) {
                        continue; // InteractPlugin.handleItemOption: a locked player's click does nothing, its walk goes on
                    }
                    let p = &mut self.p[i as usize];
                    p.clear_pulse(tick);
                    self.q.push(Pulse::Item(i, slot, id, op));
                }
                Packet::Walk(i, x, y) => {
                    if self.p[i as usize].bound > tick {
                        continue; // PacketProcessor's canWalk: a movement-locked player's walk click does nothing (a bind's)
                    }
                    let p = &mut self.p[i as usize];
                    let (mut x, mut y) = (x, y);
                    let mag = euclid((p.x, p.y), (x, y));
                    if mag > crate::path::WALK_REACH {
                        (x, y) = (p.x + ((x - p.x) as f64 / mag * (crate::path::WALK_REACH - 1.0)).floor() as i32, p.y + ((y - p.y) as f64 / mag * (crate::path::WALK_REACH - 1.0)).floor() as i32);
                    }
                    p.screen = false;
                    // a new MovementPulse: the walk before it stops and the queue is cleared, then what it was doing
                    p.q_reset();
                    p.clear_pulse(tick);
                    p.walk_gen += 1;
                    p.walk_on = true;
                    p.walk_to = (x, y);
                    p.walk_interact = None;
                    p.walk_truncated = false;
                    p.stall_at = None;
                    p.stall = 0;
                    p.current = 2;
                    self.q.push(Pulse::Walk(i, p.walk_gen));
                }
                Packet::Cast(i, spell) => self.cast(i as usize, spell as i32),
                Packet::Venge(i) => self.venge(i as usize),
                Packet::Attack(i) => self.attack(i as usize),
            }
        }
        self.packets.shift(self.packets.len());
    }

    /// One tick of the world for this pair.
    pub fn world_tick(&mut self) {
        crate::rng::draws::tick(self.tick);
        self.packets();
        // the queue as it stood when the tick came to it; what stays goes back to its end in turn
        let n = self.q.len();
        for k in 0..n {
            #[cfg(feature = "draws")]
            crate::rng::draws::who(match self.q.get(k) {
                Pulse::Combat(i) | Pulse::Walk(i, _) | Pulse::Item(i, ..) => self.p[i as usize].index as i32,
                Pulse::Hit(h) => self.p[self.hits[h as usize].by as usize].index as i32,
                _ => -1,
            });
            let keep = match self.q.get(k) {
                Pulse::Combat(i) => {
                    let i = i as usize;
                    if !self.p[i].running {
                        false
                    } else if self.combat(i) {
                        if self.p[i].running {
                            let t = self.tick;
                            self.p[i].stop_combat(t);
                        }
                        false
                    } else {
                        self.p[i].running
                    }
                }
                Pulse::Walk(i, gen) => {
                    let i = i as usize;
                    if !self.p[i].walk_on || self.p[i].walk_gen != gen {
                        false
                    } else if self.walk_pulse(i) {
                        self.p[i].walk_on = false;
                        false
                    } else {
                        true
                    }
                }
                Pulse::Item(i, slot, id, op) => {
                    if self.item_locked(i as usize) {
                        // a death's lock refuses the click
                    } else if self.sc.is_some() && crate::stealingcreation::item(self, i as usize, slot as usize, id, op) {
                        // Stealing Creation's clay food and potions
                    } else if self.wild.is_some() && id == crate::wild::TAB {
                        crate::wild::tab(self, i as usize, slot as usize);
                    } else if op == 0 { self.wield(i as usize, slot as usize, id) } else { self.consume(i as usize, slot as usize, id) }
                    false
                }
                Pulse::Fog => crate::fog::pulse(self),
                Pulse::FogDeath(i) => crate::fog::death_pulse(self, i as usize),
                Pulse::BountyExit(i) => crate::bounty::exit_pulse(self, i as usize),
                Pulse::BountyDeath(i) => crate::bounty::death_pulse(self, i as usize),
                Pulse::PitDeath(i) => crate::pit::death_pulse(self, i as usize),
                Pulse::ClDeath(i) => crate::clanwars::death_pulse(self, i as usize),
                Pulse::CwDeath(i) => crate::castlewars::death_pulse(self, i as usize),
                Pulse::CwClimb(i) => crate::castlewars::climb_pulse(self, i as usize),
                Pulse::CwDoor(k, gen) => crate::castlewars::door_pulse(self, k as usize, gen),
                Pulse::CwRock(k) => crate::castlewars::rock_pulse(self, k as usize),
                Pulse::CwRope(k) => crate::castlewars::rope_pulse(self, k as usize),
                Pulse::CwBar(k) => crate::castlewars::bar_pulse(self, k as usize),
                Pulse::CwCollapse(i, gen) => crate::castlewars::collapse_pulse(self, i as usize, gen),
                Pulse::CwBurn(t, end) => crate::castlewars::burn_pulse(self, t as usize, end),
                Pulse::CwBarBurn(k, id, end) => crate::castlewars::bar_burn_pulse(self, k as usize, id, end),
                Pulse::CwSpawn(k, end) => crate::castlewars::spawn_pulse(self, k as usize, end),
                Pulse::Sc => crate::stealingcreation::pulse(self),
                Pulse::ScGather(i, gen) => crate::stealingcreation::gather_pulse(self, i as usize, gen),
                Pulse::ScDeath(i) => crate::stealingcreation::death_pulse(self, i as usize),
                Pulse::ScBash(i, gen) => crate::stealingcreation::bash_pulse(self, i as usize, gen),
                Pulse::ScFollow(i, gen) => crate::stealingcreation::follow_pulse(self, i as usize, gen),
                Pulse::WildDeath(i) => crate::wild::death_pulse(self, i as usize),
                Pulse::WildTele(i) => crate::wild::tele_pulse(self, i as usize),
                Pulse::WildGlory(i, slot, g, start) => crate::wild::glory_pulse(self, i as usize, slot, g, start),
                Pulse::Deflect(_, to, d) => {
                    self.impact_manual(to as usize, d);
                    false
                }
                Pulse::Mark(by, to, at) => {
                    let (by, to) = (by as usize, to as usize);
                    if self.tick < at {
                        true
                    } else {
                        // the ancient godsword's mark bursts on a victim within five tiles of its wielder
                        if euclid((self.p[by].x, self.p[by].y), (self.p[to].x, self.p[to].y)) <= 5.0 {
                            self.impact_manual(to, 25);
                            let p = &mut self.p[by];
                            p.hp = if p.hp + 25 > p.fixed[HP] { p.fixed[HP].max(p.hp) } else { p.hp + 25 };
                        }
                        false
                    }
                }
                Pulse::Hit(h) => {
                    let h = h as usize;
                    let hit = &mut self.hits[h];
                    hit.passed += 1;
                    let (by, to) = (hit.by as usize, hit.to as usize);
                    if hit.passed < hit.delay {
                        true
                    } else if self.fog.is_some() && crate::fog::dying(self, by) || self.bounty.is_some() && crate::bounty::dropped(self, by) || self.wild.is_some() && crate::wild::dying(self, by) || self.pit.is_some() && crate::pit::dropped(self, by, to) || self.cl.is_some() && crate::clanwars::dropped(self, by, to) || self.cw.is_some() && crate::castlewars::dropped(self, by, to) || self.sc.is_some() && crate::stealingcreation::dropped(self, by, to) {
                        self.hits[h].live = false; // the swing's pulse: either side in its death, and the hit is gone
                        false
                    } else {
                        self.hits[h].passed = 0;
                        let lands = self.hits[h].impact || self.hits[h].delay == 0;
                        if self.sc.is_some() && lands && crate::stealingcreation::fogged(self, to) {
                            self.hits[h].live = false; // StealingCreationGame.missesInFog: it lands on fog and misses
                            false
                        } else if lands && self.hits[h].chain == 2 {
                            // Chain-hit's pulse, outside the pair's rolls: Entity.onImpact, then the hitsplat
                            let hit = self.hits[h];
                            self.hits[h].live = false;
                            let (v, by) = (hit.to as usize, hit.by as usize);
                            self.retaliate(v, by);
                            self.struck(v, by, hit.est[0], -1);
                            let r = self.r;
                            self.wear_armour(v);
                            self.r = r;
                            self.impact(v, hit.est[0], false, Some(by));
                            false
                        } else if lands {
                            let mut hit = self.hits[h];
                            self.hits[h].live = false;
                            if let Some(g) = self.sc.as_deref_mut() {
                                g.by = Some(hit.by);
                            }
                            let (v, by) = (hit.to as usize, hit.by as usize);
                            if hit.bolt >= 0 {
                                self.bolt(by, v, hit.bolt, hit.evoke, &mut hit.est[0]); // RangeSwingHandler.impact: the bolt's effect first
                            }
                            for k in 0..hit.n {
                                if hit.est[k] >= 0 && hit.chain == 0 {
                                    self.impact(v, hit.est[k], false, Some(by));
                                } else if let Some(t) = self.tape.as_deref_mut() {
                                    t.hit(v, 0, -1); // a splash
                                }
                            }
                            for &(t, e) in &hit.aoe[..hit.naoe as usize] {
                                if e >= 0 && t as usize >= crate::castlewars::BAR {
                                    crate::castlewars::bar_hit(self, t as usize, e);
                                } else if e >= 0 {
                                    self.impact(t as usize, e, false, Some(by));
                                }
                            }
                            if hit.later >= 0 {
                                // a second arrow: a tick behind (a snapshot's lands with the first from two tiles or nearer)
                                if hit.snap && self.dist_of(by, v) <= 2.0 {
                                    self.impact(v, hit.later, false, Some(by));
                                } else {
                                    let slot = self.hits.iter().position(|h| !h.live).expect("a hit slot");
                                    self.hits[slot] = Hit { live: true, by: hit.by, to: hit.to, delay: 1, passed: 0, impact: true, est: [hit.later, 0, 0, 0], n: 1, later: -1, plain: true, snap: false, aoe: [(0, -1); _], naoe: 0, chain: 0, bolt: -1, evoke: false };
                                    self.q.push(Pulse::Hit(slot as u8));
                                }
                            }
                            if !hit.plain {
                                self.retaliate(v, by);
                                // Player.onImpact: the dragon claws' four battle states each in turn, else the one with
                                // its secondary hit (the dragon dagger's second stab, a second arrow landing behind)
                                if hit.n == 4 {
                                    for k in 0..4 {
                                        self.struck(v, by, hit.est[k], -1);
                                        self.wear_armour(v); // each state's own onImpact: a tier-90 piece draws four times
                                    }
                                } else {
                                    self.struck(v, by, hit.est[0], if hit.n == 2 { hit.est[1] } else { hit.later });
                                    self.wear_armour(v);
                                }
                                // each other target's Entity.onImpact after the victim's (CombatSwingHandler.onImpact)
                                for &(t, e) in hit.aoe[..hit.naoe as usize].iter().filter(|a| (a.0 as usize) < crate::castlewars::BAR) {
                                    self.retaliate(t as usize, by);
                                    self.struck(t as usize, by, e, -1);
                                    self.wear_armour(t as usize);
                                }
                            }
                            false
                        } else {
                            self.hits[h].delay = 1;
                            self.hits[h].impact = true;
                            if self.hits[h].chain == 1 {
                                self.chain_hit(h); // visualizeImpact
                            }
                            true
                        }
                    }
                }
            };
            if keep {
                let e = self.q.get(k);
                self.q.push(e);
            }
        }
        self.q.shift(n);
        // the agents' watch (Agent.watch): what each lost, and what the one it attacks lost
        for i in 0..self.p.len() {
            // what the one it attacked last tick lost (a multi-combat fight's others' hits on it count too), then the one it attacks now
            let (was, t) = (self.p[self.p[i].watch_v as usize].hp, self.target(i));
            let vhp = self.p[t].hp;
            let p = &mut self.p[i];
            // hitpoints set lower with the level (a kit's fixture) are no hit: only a drop at the same level is
            if p.last_hp != -1 && p.hp < p.last_hp && p.fixed[HP] >= p.last_max {
                p.ev_taken += p.last_hp - p.hp;
            }
            (p.last_hp, p.last_max) = (p.hp, p.fixed[HP]);
            if p.last_victim_hp != -1 && was < p.last_victim_hp {
                p.ev_dealt += p.last_victim_hp - was;
            }
            p.last_victim_hp = if p.attacking() { vhp } else { -1 };
            p.watch_v = t as u8;
        }
        crate::rng::draws::who(-1);
        // Castle Wars' clock (a tick listener: after the pulses, before the players)
        if self.cw.is_some() {
            crate::castlewars::clock(self);
        }
        // the NPCs' ticks before the players' (UpdateSequence.start): Stealing Creation's clay familiars
        if self.sc.is_some() {
            crate::stealingcreation::npc_tick(self);
        }
        // each player's own tick in login order, the first logged in first (UpdateSequence's renderablePlayers, in the
        // order they joined it: env_reset logs the seats in in seat order, whatever index each is given)
        if self.pit.is_some() || self.cw.is_some() || self.sc.is_some() || self.cl.is_some() {
            let np = self.sc.as_deref().map_or(self.p.len(), |g| g.n.min(self.p.len())); // a familiar's side is no player
            for k in 0..np {
                crate::rng::draws::who(self.p[k].index as i32);
                self.player_tick(k);
            }
            crate::rng::draws::who(-1);
        } else {
            self.player_tick(self.low);
            self.player_tick(1 - self.low);
        }
        for p in self.p.iter_mut() {
            p.scene_built();
        }
        if self.cw.is_some() {
            crate::castlewars::landed(self);
        }
        // the render: what each seat's client is sent (crate::duel::sight)
        if self.cw.is_some() {
            crate::castlewars::sight(self);
        }
        if self.cl.is_some() {
            crate::clanwars::sight(self);
        }
        if self.sc.is_some() {
            crate::stealingcreation::sight(self);
        }
        self.tick += 1;
        for p in self.p.iter_mut() {
            p.severed = (p.severed - 1).max(0);
        }
    }

    /// Player.tick: its step, its timers, its prayers' drain.
    fn player_tick(&mut self, i: usize) {
        let tick = self.tick;
        let chunk = (self.p[i].x >> 3, self.p[i].y >> 3);
        if self.cw.is_some() {
            crate::castlewars::scripts(self, i); // ScriptProcessor.preMovement: a door Attack's hit
        }
        if self.sc.is_some() {
            crate::stealingcreation::before_walk(self, i); // a force field's pass lands
        }
        let was = (self.p[i].x, self.p[i].y);
        self.p[i].walk();
        if self.sc.is_some() {
            crate::stealingcreation::after_walk(self, i, was);
        }
        if (self.p[i].x >> 3, self.p[i].y >> 3) != chunk {
            self.seq += 1; // RegionManager.move: to the end of its new chunk's players
            self.p[i].chunk_seq = self.seq;
        }
        if self.bounty.is_some() {
            crate::bounty::moved(self, i); // ZoneMonitor.updateLocation: a crater left or entered where it landed
        }
        if self.cw.is_some() {
            crate::castlewars::moved(self, i); // CastleWarsGameArea: the arrival's respawn tile, a carrier home
        }
        if self.wild.is_some() {
            crate::wild::moved(self, i); // ZoneMonitor.updateLocation: the Wilderness and its level where it stands
            crate::wild::timers(self, i);
        }
        if self.p[i].ran {
            self.mark(M_RAN);
        }
        // SkillRestore, a tick each: stats a level toward what they were trained to, a hitpoint, special energy
        let p = &mut self.p[i];
        let old = p.restore;
        p.restore += 1;
        if old >= 100 {
            for s in [ATT, DEF, STR, RNG, MAG] {
                p.dynamic[s] += (p.fixed[s] - p.dynamic[s]).signum();
            }
            if p.hp < p.fixed[HP] {
                // getHealAmount: twice with the regen bracelet, twice again with the Hitpoints cape or a Max cape
                let worn = |s: usize, ids: &[i32]| p.equip[s].n > 0 && ids.contains(&p.equip[s].id);
                let heal = if worn(9, &[11133]) { 2 } else { 1 } * if worn(1, &[9768, 9769, 14663, 14692, 14694, 14696, 14698, 14690, 14717, 14719, 14721, 14723]) { 2 } else { 1 };
                p.hp = (p.hp + heal).min(p.fixed[HP]);
            }
            p.restore = 0;
        }
        let old = p.spec_restore;
        p.spec_restore += 1;
        if old >= 50 {
            p.spec_energy = (p.spec_energy + 10).min(100);
            p.spec_restore = 0;
        }
        let due = !p.screen;
        if due && p.frozen == 2 && p.frozen_at <= tick {
            p.frozen = 0;
            p.immune = 1;
            p.immune_at = 7;
        } else if due && p.immune == 2 && p.immune_at <= tick {
            p.immune = 0;
        }
        let mut poisoned = 0;
        if due && p.poison == 2 && p.poison_at <= tick {
            poisoned = (p.severity + 4) / 5;
            p.severity -= 1;
            if p.severity > 0 { p.poison_at = tick + 30 } else { p.poison = 0 }
        }
        if p.frozen == 1 {
            p.frozen = 2;
            p.frozen_at += tick;
        }
        if p.immune == 1 {
            p.immune = 2;
            p.immune_at += tick;
        }
        if p.poison == 1 {
            p.poison = 2;
            p.poison_at = tick + 30;
        }
        if poisoned > 0 {
            self.impact(i, poisoned, true, None);
        }
        self.special_timers(i);
        // Prayer.tick: the drains others' curses put on it ease off first (AncientCurses.tick)
        curses::ease(&mut self.p[i], tick);
        let p = &mut self.p[i];
        if p.nprayers > 0 { p.prayer_ticks += 1 } else { p.prayer_ticks = 0 }
        if p.prayer_ticks > 0 && p.prayer_ticks % 2 == 0 {
            if p.prayer_points == 0.0 {
                p.nprayers = 0;
                p.cboost = [0; 7]; // Prayer.reset: AncientCurses.prayersOff
                p.prayed();
                return;
            }
            let bonus = ((1.0f32 / 30.0f32) * p.bonus[12] as f32) as f64;
            let mut amount = 0.0;
            for &q in &p.prayers[..p.nprayers] {
                amount += 0.6 / (data().prayers[q as usize].drain as f64 * (1.0 + bonus));
            }
            p.prayer_points = (p.prayer_points - amount).max(0.0);
        }
    }
}
