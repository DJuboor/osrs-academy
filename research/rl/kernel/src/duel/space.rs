//! The macro space (platform.rl.DuelMacro over Duel): what each head's choice does, the masks, the observation rows
//! in the contract's order, and an episode's start, step and end as Env runs them.

use super::engine::{class, it, spell_def};
use crate::build::{attack_roll, chance, max_hit};
use super::*;
use std::sync::OnceLock;

/// The potion head's options 1-6 as potion kinds: brew, restore, super attack, super strength, ranging, prayer.
const POTION_HEAD: [usize; 6] = [4, 5, 0, 1, 3, 2];

fn cheb(a: (i32, i32), b: (i32, i32)) -> i32 {
    (a.0 - b.0).abs().max((a.1 - b.1).abs())
}
fn in_ring(l: (i32, i32)) -> bool {
    l.0.abs().max(l.1.abs()) <= RING
}
fn less(a: (i32, i32), b: (i32, i32)) -> (i32, i32) {
    (a.0 - b.0, a.1 - b.1)
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}

impl Build {
    /// DuelMacro.styleSet: the set for attack 1 magic, 2 ranged, 3 melee (its weapon no special's of SPECS; with no
    /// such set, the first melee set whatever its weapon, a bot's godsword in hand).
    fn style_set(&self, attack: usize) -> Option<usize> {
        let weapon = |k: usize| self.set(k).iter().copied().find(|&id| it(id).slot == 3);
        (0..self.nsets).find(|&k| {
            let Some(w) = weapon(k) else { return false };
            match attack {
                1 => it(w).kind == 2,
                2 => it(w).kind == 1,
                3 => it(w).kind == 0 && !SPECS.contains(&w),
                _ => false,
            }
        }).or_else(|| if attack == 3 { (0..self.nsets).find(|&k| weapon(k).is_some_and(|w| it(w).kind == 0)) } else { None })
    }
    /// DuelMacro.loadout: what attack `attack` with melee option `melee` wears.
    fn loadout(&self, attack: usize, melee: usize) -> Option<([i32; 12], usize)> {
        let mut out = [0; 12];
        let mut n = 0;
        if attack == 3 && (M_SETS..M_ITEMS).contains(&melee) {
            // a gear set as it stands
            let k = melee - M_SETS;
            if k >= self.nsets {
                return None;
            }
            for &id in self.set(k) {
                out[n] = id;
                n += 1;
            }
            return Some((out, n));
        }
        let item = if attack == 3 && melee >= M_ITEMS { self.items[melee - M_ITEMS] } else { 0 };
        if attack == 3 && melee >= M_ITEMS && (item == 0 || it(item).slot != 3) {
            return None;
        }
        let set = self.set(self.style_set(attack)?);
        for &id in set {
            let id = if attack == 3 && melee > 1 {
                let w = if melee >= M_ITEMS { item } else { spec_weapon(melee) };
                if it(id).slot == 3 { w } else if it(id).slot == 5 && it(w).two_handed { continue } else { id }
            } else {
                id
            };
            out[n] = id;
            n += 1;
        }
        Some((out, n))
    }
    /// DuelMacro.tankSet: for each worn slot but the weapon's and the ammunition's, the kit's piece with the most defence
    /// (its five defence bonuses summed; the first among equals) where that is above 0, in slot order.
    fn tank_set(&self) -> Option<([i32; 12], usize)> {
        let mut best = [(0i32, 0i32); 14];
        for id in self.kit_items() {
            let sl = it(id).slot;
            if sl < 0 || sl == 3 || sl == 13 {
                continue;
            }
            let d: i32 = it(id).bonus[5..=9].iter().sum();
            if d > 0 && d > best[sl as usize].1 {
                best[sl as usize] = (id, d);
            }
        }
        let mut out = [0; 12];
        let mut n = 0;
        for &(id, _) in best.iter().filter(|b| b.0 != 0) {
            out[n] = id;
            n += 1;
        }
        (n > 0).then_some((out, n))
    }
}

/// A loadout with each piece's worn slot and counted class beside it.
#[derive(Clone, Debug)]
pub struct Load {
    pub ids: [i32; 12],
    pub slot: [i8; 12],
    pub cls: [u8; 12],
    pub n: usize,
}

/// What a build's sets and prayers fix: its 31 loadouts (magic, ranged, melee, melee with each of SPECS, R30 (d)'s
/// tank set, melee with each of MORE_SPECS, each gear set, melee with each item: melee option k's at k + 1) and the
/// boosts of the prayers its attacks go out under (melee's attack and strength, ranged, magic).
#[derive(Clone, Debug)]
pub struct Layout {
    pub loads: [Option<Load>; 31],
    pub boost: [f64; 4],
}

impl Layout {
    /// A build's own layout (a kit's is the same as `layout` keeps it; a drawn loadout's is made at its setup).
    pub fn of(bd: &Build) -> Layout {
        let load = |attack: usize, melee: usize| if attack == A_TANK { bd.tank_set() } else { bd.loadout(attack, melee) }.map(|(ids, n)| {
            let mut l = Load { ids, slot: [-1; 12], cls: [0; 12], n };
            for j in 0..n {
                (l.slot[j], l.cls[j]) = (it(ids[j]).slot as i8, class(ids[j]) as u8);
            }
            l
        });
        let boost = |prayers: &[u8], skill: usize| -> f64 { prayers.iter().map(|&q| data().prayers[q as usize].bonuses.iter().filter(|x| x.0 == skill).map(|x| x.1).sum::<f64>()).sum() };
        let pr = &bd.boosts[..bd.nboosts];
        let (e, m) = ([bd.eagle_prayer()], [bd.mystic_prayer()]);
        let eagle: &[u8] = if bd.eagle { &e } else { &[] };
        let mystic: &[u8] = if bd.mystic { &m } else { &[] };
        let loads = std::array::from_fn(|k| match k {
            0 => load(1, 1),
            1 => load(2, 1),
            7 => load(A_TANK, 0),
            _ => load(3, k - 1),
        });
        Layout { loads, boost: [boost(pr, ATT), boost(pr, STR), boost(eagle, RNG), boost(mystic, MAG)] }
    }
}

/// The layout of the build named `k / 2`, a tier down when `k` is odd (every kit id's; 4, none of them, the main's).
pub(super) fn layout(k: u8) -> &'static Layout {
    static L: OnceLock<Vec<Layout>> = OnceLock::new();
    &L.get_or_init(|| (0..2 * NKITS).map(|k| Layout::of(&if k % 2 == 1 { kit(k / 2).tiered() } else { kit(k / 2) })).collect())[k as usize]
}

/// A side's layout at its setup: its kit's, kept once (`layout`), or a drawn loadout's own.
pub(super) fn layout_of(bd: &Build) -> Layout {
    if bd.name == gear::DRAWN { Layout::of(bd) } else { layout(bd.name * 2 + bd.tier_down as u8).clone() }
}

impl Fighter {
    fn at(&self) -> (i32, i32) {
        (self.x, self.y)
    }
    fn food(&self, bd: &Build) -> i32 {
        self.count(bd.food) + self.count(bd.combo)
    }
    pub(crate) fn all_doses(&self, bd: &Build) -> i32 {
        (0..bd.npots).map(|k| self.dose(k)).sum()
    }
    fn kind(&self, bd: &Build, k: usize) -> i32 {
        if k < bd.npots { self.dose(k) } else { 0 }
    }
    /// Which loadouts it holds every piece of (DuelMacro.holds: a ring of recoil aside, which shatters on its last
    /// charge), which of SPECS it holds: made again once its inventory or what it wears has changed.
    pub(super) fn derive(&mut self) {
        let mut loads = 0u32;
        for (k, l) in self.lay.loads.iter().enumerate() {
            let Some(l) = l else { continue };
            let held = |j: usize| l.ids[j] == RECOIL || (l.slot[j] >= 0 && self.equip[l.slot[j] as usize].id == l.ids[j] && self.equip[l.slot[j] as usize].n > 0) || if l.cls[j] != 0 { self.cnt[l.cls[j] as usize] > 0 } else { self.slot_of(l.ids[j]).is_some() };
            if (0..l.n).all(held) {
                loads |= 1 << k;
            }
        }
        self.has_loads = loads;
        self.has_specs = (0..4).fold(0, |m, k| m | (self.has(SPECS[k]) as u8) << k);
        self.stale = false;
    }
    /// Duel.casts: casts of the cast head's spell k its runes pay for.
    fn casts(&self, k: usize) -> i32 {
        data().spells[k].runes.iter().map(|&(id, n)| self.count(id) / n).min().unwrap()
    }
    fn boosts_on(&self, bd: &Build) -> bool {
        bd.nboosts > 0 && bd.boosts[..bd.nboosts].iter().all(|&p| self.praying(p))
    }
    pub(super) fn defence(id: i32) -> f64 {
        it(id).bonus[5..=9].iter().sum::<i32>() as f64 / 500.0
    }
    /// DuelMacro.meleeOk past its reach: the melee head's option k is a loadout it holds, with the special's energy
    /// and a free slot for the shield a two-handed one takes off.
    fn melee_ok(&self, k: usize) -> bool {
        let (k, times) = if k == M_DOUBLE_MAUL { (4, 2) } else { (k, 1) }; // the double: the maul's loadout, twice its energy
        if self.has_loads & (2 << k) == 0 {
            return false;
        }
        if k == 1 {
            return true;
        }
        // the loadout's weapon: the special's (2-13), the set's own (14-17), the item (18-29)
        let Some(w) = self.lay.loads[k + 1].as_ref().and_then(|l| l.ids[..l.n].iter().copied().find(|&id| it(id).slot == 3)) else { return false };
        macro_cost(w) >= 0 && self.spec_energy >= macro_cost(w) * times && (!it(w).two_handed || self.equip[5].n == 0 || self.free_slots() > 0)
    }
    /// R30 (d)'s tank open (past the run's option): a piece of the tank set held and not worn.
    fn tank_ok(&self) -> bool {
        self.lay.loads[7].as_ref().is_some_and(|l| l.ids[..l.n].iter().any(|&id| !self.wears(id) && self.slot_of(id).is_some()))
    }
    /// Duel.incoming: the next hit on its way here (the ones landed are dropped).
    fn next_incoming(&mut self, tick: i32) -> Option<Swing> {
        let mut n = 0;
        for k in 0..self.nincoming {
            if self.incoming[k].lands >= tick {
                self.incoming[n] = self.incoming[k];
                n += 1;
            }
        }
        self.nincoming = n;
        let mut best: Option<Swing> = None;
        for s in &self.incoming[..n] {
            if best.map_or(true, |b| s.lands < b.lands) {
                best = Some(*s);
            }
        }
        best
    }
}

/// Duel.weapon: a weapon's eight columns (zeros for none); a ranged weapon's strength counts the worn ammo's.
pub(super) fn weapon_cols(id: i32, ammo: i32, out: &mut [f64]) {
    if id <= 0 {
        return;
    }
    let d = it(id);
    let bo = &d.bonus;
    let acc = match d.kind { 0 => bo[0].max(bo[1]).max(bo[2]), 1 => bo[4], 2 => bo[3], _ => *bo[..5].iter().max().unwrap() };
    let strength = match d.kind { 1 => bo[14] + if ammo > 0 { it(ammo).bonus[14] } else { 0 }, 2 => bo[13], _ => bo[11] };
    if d.kind >= 0 {
        out[d.kind as usize] = 1.0;
        out[3] = d.speed as f64 / 8.0;
    }
    out[4] = acc as f64 / 150.0;
    out[5] = strength as f64 / 150.0;
    out[6] = special_cost(id) as f64 / 100.0;
    out[7] = b(d.two_handed);
}

/// The self entry's columns 64-314: its trained levels, each item head's item, each gear set (Duel.observe's stage 5).
fn kit_cols(bd: &Build, ammo: i32) -> [f32; 251] {
    let mut v = [0f64; 251];
    for (k, &s) in [ATT, STR, DEF, HP, RNG, MAG, PRAY].iter().enumerate() {
        v[k] = bd.stats[s] as f64 / 99.0;
    }
    let slots = [0, 1, 2, 3, 4, 5, 7];
    for k in 0..12 {
        let id = bd.items[k];
        if id != 0 {
            let c = &mut v[7 + 17 * k..7 + 17 * (k + 1)];
            c[0] = 1.0;
            weapon_cols(id, ammo, &mut c[1..9]);
            c[9] = Fighter::defence(id);
            if let Some(s) = slots.iter().position(|&s| s == it(id).slot) {
                c[10 + s] = 1.0;
            }
        }
    }
    for k in 0..bd.nsets {
        let c = &mut v[211 + 10 * k..211 + 10 * (k + 1)];
        c[0] = 1.0;
        weapon_cols(bd.set(k).iter().copied().find(|&id| it(id).slot == 3).unwrap_or(0), ammo, &mut c[1..9]);
        c[9] = bd.set(k).iter().map(|&id| Fighter::defence(id)).sum();
    }
    v.map(|x| x as f32)
}

/// DuelMacro.defenceRoll: d's defence roll against attack bonus type `kind` (0-2 stab, slash, crush, 3 magic, 4 ranged), as it stands.
fn defence_roll(d: &Fighter, kind: usize) -> f64 {
    let (l, c) = (d.dynamic[DEF] as f64, d.curse_bonus()); // the prayers' boosts, then the curses' as they stand
    let mut eff = (l + (d.pdef + c[DEF]) * l).floor();
    if kind == 3 {
        let m = d.dynamic[MAG] as f64;
        eff = (eff * 0.3 + (m + (d.pmag + c[MAG]) * m).floor() * 0.7 + 8.0).floor();
    } else {
        eff += 8.0;
    }
    eff * (d.bonus[kind + 5] + 64) as f64
}

impl Fight {
    /// DuelMacro.ownSets: each of side i's own sets (melee, ranged, magic with ice barrage) against o now: its hit chance
    /// and max hit, (0.0, 0) for one it has not.
    pub(crate) fn own_sets(&self, i: usize, o: usize) -> [(f64, i32); 3] {
        let (p, o) = (&self.p[i], &self.p[o]);
        let boost = &p.lay.boost;
        std::array::from_fn(|n| {
            let sb = p.sb[n];
            match n {
                _ if !sb.on => (0.0, 0),
                0 => (chance(attack_roll(p.dynamic[ATT], boost[0], sb.acc), defence_roll(o, sb.kind as usize)), max_hit(p.dynamic[STR], boost[1], sb.strength)),
                1 => (chance(attack_roll(p.dynamic[RNG], boost[2], sb.acc), defence_roll(o, 4)), max_hit(p.dynamic[RNG], boost[2], sb.strength)),
                _ => (chance(attack_roll(p.dynamic[MAG], boost[3], sb.acc), defence_roll(o, 3)), 30),
            }
        })
    }
    /// What side i wields and wears now against o (DuelMacro.gear's reading of the opponent's weapon): the hit chance and
    /// max hit of a swing in style `style` (0 melee, its attack style's bonus type; 1 ranged; 2 magic, its max `spell`).
    pub(crate) fn as_worn(&self, i: usize, o: usize, style: u8, spell: i32) -> (f64, i32) {
        let (p, o) = (&self.p[i], &self.p[o]);
        let r = p.rolls();
        match style {
            1 => (chance(attack_roll(p.dynamic[RNG], r.prayer(RNG), p.bonus[4]), defence_roll(o, 4)), max_hit(p.dynamic[RNG], r.prayer(RNG), p.bonus[14])),
            2 => (chance(attack_roll(p.dynamic[MAG], r.prayer(MAG), p.bonus[3]), defence_roll(o, 3)), spell),
            _ => { let t = p.bonus_type.clamp(0, 2) as usize; (chance(attack_roll(p.dynamic[ATT], r.prayer(ATT), p.bonus[t]), defence_roll(o, t)), max_hit(p.dynamic[STR], r.prayer(STR), p.bonus[11])) }
        }
    }
    /// DuelMacro.spells: the most the strongest spell side i could cast now hits (its set for magic, its book, its level,
    /// its runes; of the mage head's options the task has), None for none, and whether one of them freezes.
    pub(crate) fn spells(&self, i: usize) -> (Option<i32>, bool) {
        let p = &self.p[i];
        if p.lay.loads[0].is_none() {
            return (None, false);
        }
        let barrages = (0..2).filter(|&k| p.ancient && self.staff_set(i) && p.dynamic[MAG] >= data().spells[k].level && p.casts(k) > 0).map(|k| &data().spells[k]);
        let more = CASTS.iter().filter(|_| self.cfg.arms).flat_map(|ks| ks.iter()).map(|&k| spell_def(k))
            .filter(|sp| p.ancient == sp.ancient && (!sp.ancient || self.staff_set(i)) && (sp.ancient || !p.build.lunar) && p.dynamic[MAG] >= sp.level && p.has_runes(sp));
        barrages.chain(more).fold((None, false), |(m, f), sp| (m.max(Some(sp.base)), f || sp.ice))
    }
    /// DuelMacro.build: side i's build entry, `sets` its own against its focus (own_sets); magic's max the strongest spell's.
    fn build_entry(&self, i: usize, mut sets: [(f64, i32); 3]) -> [f32; crate::build::COLS] {
        let (spell, freeze) = self.spells(i);
        sets[2] = spell.map_or((0.0, 0), |most| (sets[2].0, most));
        crate::build::block(&self.p[i].fixed, sets, freeze, false)
    }
    /// PlayerBuilds.mate's styles for player j: the sets it holds, magic with a spell it could cast (its loads up to date: [Fight::derived]).
    pub(crate) fn styles_of(&self, j: usize) -> [bool; 3] {
        let held = |k: usize| self.p[j].has_loads >> k & 1 != 0;
        [held(2), held(1), held(0) && self.spells(j).0.is_some()]
    }
    /// Every player's loads up to date, before the rows that read each other's.
    pub(crate) fn derived(&mut self) {
        for p in self.p.iter_mut().filter(|p| p.stale) {
            p.derive();
        }
    }

    /// Side i attacking its partner (CombatPulse.isAttacking, its victim the partner).
    pub(crate) fn fighting(&self, i: usize) -> bool {
        self.p[i].attacking() && self.target(i) == self.foe(i)
    }
    fn alive(&self, i: usize) -> bool {
        !self.p[i].dead && !self.p[self.foe(i)].dead
    }
    fn under(&self, i: usize) -> bool {
        self.p[i].at() == self.p[self.foe(i)].at()
    }
    fn melee_range(&self, i: usize) -> bool {
        let o = self.foe(i);
        (self.p[i].x - self.p[o].x).abs() + (self.p[i].y - self.p[o].y).abs() == 1
    }
    /// Duel.anchor: the middle of side i's fight zone, the fight's (0, 0); with `roam` (a duel seat's) where it stands now.
    fn anchor(&self, i: usize) -> (i32, i32) {
        if self.cfg.roam { self.p[i].at() } else { (0, 0) }
    }
    /// Duel.inRing: tile t inside side i's fight zone.
    fn in_zone(&self, i: usize, t: (i32, i32)) -> bool {
        in_ring(less(t, self.anchor(i)))
    }
    /// The nearest of the tiles to side i inside the fight zone (ties: nearer the opponent, then the list's order).
    fn nearest(&self, i: usize, tiles: impl Iterator<Item = (i32, i32)>) -> Option<(i32, i32)> {
        let (p, o) = (self.p[i].at(), self.p[self.foe(i)].at());
        let mut best: Option<((i32, i32), (i32, i32))> = None;
        for t in tiles.filter(|&t| self.in_zone(i, t)) {
            let key = (cheb(p, t), cheb(o, t));
            if best.map_or(true, |(k, _)| key < k) {
                best = Some((key, t));
            }
        }
        best.map(|x| x.1)
    }
    fn adjacent(&self, i: usize) -> Option<(i32, i32)> {
        let o = self.p[self.foe(i)].at();
        self.nearest(i, [(0, 1), (1, 0), (0, -1), (-1, 0)].iter().map(move |d| (o.0 + d.0, o.1 + d.1)))
    }
    fn diagonal(&self, i: usize) -> Option<(i32, i32)> {
        let o = self.p[self.foe(i)].at();
        self.nearest(i, [(1, 1), (1, -1), (-1, -1), (-1, 1)].iter().map(move |d| (o.0 + d.0, o.1 + d.1)))
    }
    fn far(&self, i: usize, d: i32) -> Option<(i32, i32)> {
        let o = self.p[self.foe(i)].at();
        // the ring's tiles in the order a scan of its square meets them: a whole column at either end, two tiles a column between
        self.nearest(i, (-d..=d).flat_map(move |x| {
            let whole = x.abs() == d;
            (0..if whole { 2 * d + 1 } else { 2 }).map(move |j| (o.0 + x, o.1 + if whole { j - d } else if j == 0 { -d } else { d }))
        }))
    }
    /// Whether the nearest of four tiles about the opponent is a tile to walk to: one of them lies in the fight zone,
    /// and side i does not stand on one that does (the nearest is then its own).
    fn open4(&self, i: usize, ds: [(i32, i32); 4]) -> bool {
        let (me, o) = (self.p[i].at(), self.p[self.foe(i)].at());
        let mut any = false;
        for d in ds {
            let t = (o.0 + d.0, o.1 + d.1);
            if self.in_zone(i, t) {
                if t == me {
                    return false;
                }
                any = true;
            }
        }
        any
    }
    /// The same of the ring d tiles from the opponent (far): a tile of it in the fight zone, side i not on one.
    fn ring_open(&self, i: usize, d: i32) -> bool {
        let at = self.anchor(i);
        let (me, o) = (less(self.p[i].at(), at), less(self.p[self.foe(i)].at(), at));
        let side = |v: i32| v.abs() <= RING;
        let span = |c: i32| c - d <= RING && c + d >= -RING;
        let any = ((side(o.0 - d) || side(o.0 + d)) && span(o.1)) || ((side(o.1 - d) || side(o.1 + d)) && span(o.0));
        any && !(cheb(me, o) == d && in_ring(me))
    }
    /// DuelMacro.destination.
    fn destination(&self, i: usize, mv: i32, farcast: i32) -> Option<(i32, i32)> {
        let to = match mv {
            1 => self.adjacent(i),
            2 => Some(self.p[self.foe(i)].at()),
            3 if (1..=6).contains(&farcast) => self.far(i, farcast + 1),
            4 => self.diagonal(i),
            _ => None,
        };
        to.filter(|&t| t != self.p[i].at())
    }
    /// Whether side i's magic set holds a staff the Bench lets it cast the Ancient book from (Cfg.staves; any set where that is off).
    pub(crate) fn staff_set(&self, i: usize) -> bool {
        !self.cfg.staves || self.p[i].lay.loads[0].as_ref().is_some_and(|l| l.ids[..l.n].iter().any(|id| AUTOCASTS.contains(id)))
    }
    /// Duel.castable.
    fn castable(&self, i: usize, k: usize) -> bool {
        let p = &self.p[i];
        p.ancient && self.staff_set(i) && p.dynamic[MAG] >= data().spells[k].level && p.casts(k) > 0 && p.magic_delay <= self.tick && self.dist_of(i, self.foe(i)) <= 10.0
    }
    /// DuelMacro.castableSpell (the arms): spell k (engine::spell_def's) would go out on the opponent now: its book
    /// (the Ancient's, or the standard book's: neither Ancient nor Lunar), the level, the runes or the staff in hand
    /// (SpellUtils.hasRunes), a binding spell's wait since the last, the spell clock, 10 tiles.
    fn cast_ok(&self, i: usize, k: i32) -> bool {
        let (p, sp) = (&self.p[i], spell_def(k));
        p.ancient == sp.ancient && (!sp.ancient || self.staff_set(i)) && (sp.ancient || !p.build.lunar) && p.dynamic[MAG] >= sp.level && p.has_runes(sp) && (sp.bind == 0 || p.bind_delay <= self.tick)
            && p.magic_delay <= self.tick && self.dist_of(i, self.foe(i)) <= 10.0
    }
    /// The spell mage option `m` (3-15) casts now: the first of its CASTS that would go out.
    fn cast_of(&self, i: usize, m: usize) -> Option<i32> {
        CASTS[m - 3].iter().copied().find(|&k| self.cast_ok(i, k))
    }
    /// PulseRunner.runsBefore: side i's attack is ahead of its opponent's in the world's queue.
    fn first(&self, i: usize) -> bool {
        let o = self.foe(i);
        for e in self.q.iter() {
            if let Pulse::Combat(k) = *e {
                if (k as usize == i || k as usize == o) && self.p[k as usize].running {
                    return k as usize == i;
                }
            }
        }
        false
    }

    /// DuelMacro.masks (after side i's row: observe brings what it reads of the inventory up to date).
    pub fn masks(&self, i: usize, m: &mut [i8]) {
        let (p, o) = (&self.p[i], &self.p[self.foe(i)]);
        debug_assert!(!p.stale);
        let bd = &p.build;
        let tick = self.tick;
        let alive = self.alive(i);
        let due = p.next_attack <= tick;
        let free = p.frozen_ticks(tick) == 0;
        let beside = self.melee_range(i);
        let reach = alive && (free || beside);
        let melee: [bool; 5] = std::array::from_fn(|k| reach && p.melee_ok(k + 1));
        let mage: [bool; 2] = std::array::from_fn(|k| alive && p.lay.loads[0].is_some() && self.castable(i, k));
        // the arms (env_reset's `arms`): melee 7-29 and mage 3-15, shut without it
        let arms = self.cfg.arms;
        let more: [bool; 7] = std::array::from_fn(|k| arms && reach && p.melee_ok(M_MORE + k));
        let every: [bool; 16] = std::array::from_fn(|k| arms && reach && p.melee_ok(M_SETS + k));
        let casts: [bool; 13] = std::array::from_fn(|k| arms && alive && p.lay.loads[0].is_some() && self.cast_of(i, k + 3).is_some());
        let ranged = alive && p.has_loads & 2 != 0;
        let double = self.cfg.stack && reach && p.melee_ok(M_DOUBLE_MAUL);
        let tank = self.cfg.tank && alive && p.tank_ok();
        let bow = p.lay.loads[1].as_ref().and_then(|l| l.ids[..l.n].iter().copied().find(|&id| it(id).slot == 3)).unwrap_or(0);
        let ranged_special = (self.cfg.stack || arms) && ranged && macro_cost(bow) >= 0 && p.spec_energy >= macro_cost(bow);
        let attack = [mage.iter().chain(&casts).any(|&x| x), ranged, melee.iter().chain(&more).chain(&every).any(|&x| x), tank, ranged_special];
        let engaged = self.cfg.engage && alive && due && self.in_zone(i, p.at()) && self.in_zone(i, o.at()) && attack.iter().any(|&x| x);
        let st = |s: usize| p.fixed[s];
        let now = |s: usize| p.dynamic[s];
        let most = |s: usize| st(s) + (st(s) as f64 * 0.15).floor() as i32 + 5;
        let hurt = p.hp < p.fixed[HP];
        let useful = [
            hurt || now(DEF) < st(DEF) + (2.0 + 0.2 * st(DEF) as f64).floor() as i32 - 1,
            [ATT, DEF, STR, RNG, MAG].iter().any(|&s| now(s) < st(s)) || p.prayer_points < st(PRAY) as f64,
            now(ATT) + 1 < most(ATT),
            now(STR) + 1 < most(STR),
            now(RNG) + 1 < st(RNG) + (st(RNG) as f64 * 0.1).floor() as i32 + 4,
            p.prayer_points < st(PRAY) as f64,
        ];
        let can_drink = p.next_consume < tick && p.next_drink < tick;
        let moving = alive && free && !due;
        let pts = p.prayer_points > 0.0;
        let level = p.fixed[PRAY];
        let melee_possible = alive && (free || o.frozen_ticks(tick) == 0 || beside);
        // the prayer head's options 1-4 on its book (Build::overheads, smite_prayer): the levels its prayers ask
        let (ov, lv) = (bd.overheads(), |q: u8| data().prayers[q as usize].level);
        let prayer = [alive && pts && level >= lv(ov[0]), alive && pts && level >= lv(ov[1]), melee_possible && pts && level >= lv(ov[2]),
            alive && pts && bd.smite && level >= lv(bd.smite_prayer()) && due];
        let far: [bool; 6] = if alive && free { std::array::from_fn(|k| self.ring_open(i, k as i32 + 2)) } else { [false; 6] };
        let m: &mut [i8; MASKS] = m.try_into().unwrap();
        let mut k = 0;
        let mut put = |v: bool| { m[k] = v as i8; k += 1 };
        put(!engaged);
        attack.iter().for_each(|&v| put(v));
        put(true);
        melee.iter().for_each(|&v| put(v));
        put(double);
        more.iter().for_each(|&v| put(v));
        every.iter().for_each(|&v| put(v));
        put(true);
        mage.iter().for_each(|&v| put(v));
        casts.iter().for_each(|&v| put(v));
        put(true);
        for (h, &kind) in POTION_HEAD.iter().enumerate() {
            put(alive && can_drink && useful[h] && p.kind(bd, kind) > 0);
        }
        put(true);
        put(alive && hurt && p.count(bd.food) > 0 && p.next_consume < tick && p.next_eat < tick);
        put(true);
        put(alive && hurt && p.count(bd.combo) > 0 && p.next_consume < tick);
        put(true);
        put(moving && self.open4(i, [(0, 1), (1, 0), (0, -1), (-1, 0)]));
        put(moving && o.frozen_ticks(tick) > 0 && !self.under(i));
        put(moving && far.iter().any(|&x| x));
        put(moving && self.open4(i, [(1, 1), (1, -1), (-1, -1), (-1, 1)]));
        put(true);
        far.iter().for_each(|&v| put(v));
        put(!prayer.iter().any(|&x| x));
        prayer.iter().for_each(|&v| put(v));
        put(true);
        put(alive && self.cfg.venge && !p.venged && self.venge_ready(i));
    }

    /// The client's item click on the first slot holding one of `ids`.
    fn click(&mut self, i: usize, ids: &[i32], op: u8) -> bool {
        for &id in ids {
            if let Some(slot) = self.p[i].slot_of(id) {
                self.packets.push(Packet::Item(i as u8, slot as u8, id, op));
                return true;
            }
        }
        false
    }

    /// DuelMacro.act: one integer a head, applied in the order the game applies a tick's clicks.
    pub fn act(&mut self, i: usize, a: &[i32]) {
        self.act_walk(i, a, None);
    }

    /// DuelMacro.act with a minigame's walk in place of the move (crate::bounty): to its own tile, no fight zone.
    /// R33: a budget's clicks a tick (Fighter.budget): a choice with clicks of its own replaces the ones carried (a person
    /// decides again), one with none lets them go on; at most the budget go in this tick, in order, the rest carried.
    /// Without a budget every click of the choice goes in now.
    pub(crate) fn act_walk(&mut self, i: usize, a: &[i32], walk: Option<(i32, i32)>) {
        if !self.alive(i) {
            return;
        }
        let mut now = self.clicks(i, a, walk);
        let p = &mut self.p[i];
        if let Some(q) = p.carried.as_deref_mut() {
            // this tick's: the new choice's, or what is carried; the rest stay carried
            if now.len() > 0 {
                *q = now;
            }
            let n = (p.budget as usize).min(q.len());
            now = *q;
            now.truncate(n);
            q.shift(n);
        }
        let (bd, fighting) = (p.build, self.fighting(i));
        let mut wielded = false;
        for k in 0..now.len() {
            match now.get(k) {
                Click::Wield(id) => wielded |= self.click(i, &[id], 0),
                Click::Eat => _ = self.click(i, &[bd.food], 1),
                Click::Drink(k) => {
                    if let Some(ids) = bd.potion(k as usize) {
                        self.click(i, &[ids[3], ids[2], ids[1], ids[0]], 2); // the emptiest first
                    }
                }
                Click::Combo => _ = self.click(i, &[bd.combo], 1),
                Click::Pray(pr, boost) => {
                    let p = &mut self.p[i];
                    if !p.praying(pr) && (!boost || (p.prayer_points > 0.0 && p.fixed[PRAY] >= data().prayers[pr as usize].level)) {
                        p.toggle(pr);
                    }
                }
                // the bar on at the step's end when a wield went in this tick (it would put the bar off); a granite maul's goes out on the click
                Click::Spec(again) => {
                    let p = &mut self.p[i];
                    let cost = macro_cost(p.weapon());
                    if wielded {
                        if again { p.respec2 = true } else { p.respec = true }
                    } else if !again && !p.spec_on && cost >= 0 && p.spec_energy >= cost {
                        p.spec_on = true;
                        if fighting {
                            self.instant(i);
                        }
                    } else if again && fighting && !p.spec_on && p.weapon() == MAUL && p.spec_energy >= 50 {
                        p.spec_on = true;
                        self.maul(i, false);
                    }
                }
                Click::SpecOff => self.p[i].spec_on = false,
                // R31: Vengeance, a click on the Lunar book, with the tick's packets before the attack goes out
                Click::Venge => self.packets.push(Packet::Venge(i as u8)),
                Click::Walk(x, y) => self.packets.push(Packet::Walk(i as u8, x, y)),
                // a spell by engine::spell_def's numbering: the barrages 0 and 1 (the cast head's), the arms' from 5
                Click::Cast(k) => {
                    if if k < 2 { self.castable(i, k as usize) } else { self.cast_ok(i, k as i32) } {
                        self.packets.push(Packet::Cast(i as u8, k));
                    }
                }
                // the last click, behind the wields that clear the attack; a special's waits for its bar at the step's end
                Click::Attack => {
                    if self.p[i].respec {
                        self.p[i].reattack = true;
                    } else {
                        self.packets.push(Packet::Attack(i as u8));
                    }
                }
            }
        }
    }

    /// DuelMacro.clicks: a choice's clicks in the order the game applies a tick's (the attack's set, each piece not worn;
    /// food, potion, karambwan; the overhead, the attack's prayers; the special bar; Vengeance; a walk, which breaks the
    /// attack off; the cast or the attack), only those that would do something now.
    pub fn clicks(&self, i: usize, a: &[i32], walk: Option<(i32, i32)>) -> Line<Click, 24> {
        let mut out = Line::new(Click::Attack);
        let tick = self.tick;
        let p = &self.p[i];
        let bd = p.build;
        let attack = if (1..=5).contains(&a[H_ATTACK]) { a[H_ATTACK] as usize } else { 0 };
        let melee = if attack == 3 { a[H_MELEE].clamp(1, 29) as usize } else { 0 };
        let spell = if attack == 1 { a[H_MAGE].clamp(1, 15) as usize } else { 0 };
        let fighting = self.fighting(i);
        let loads = &p.lay.loads;
        let load = match attack { 1 => &loads[0], 2 | A_RANGED_SPECIAL => &loads[1], 3 => &loads[1 + if melee == M_DOUBLE_MAUL { 4 } else { melee }], A_TANK => &loads[7], _ => &None };
        if let Some(l) = load {
            for &id in &l.ids[..l.n] {
                if !p.wears(id) && p.slot_of(id).is_some() {
                    out.push(Click::Wield(id));
                }
            }
        }
        let wields = out.len() > 0;
        if a[H_FOOD] == 1 && p.count(bd.food) > 0 {
            out.push(Click::Eat);
        }
        if (1..=6).contains(&a[H_POTION]) {
            let k = POTION_HEAD[a[H_POTION] as usize - 1];
            if bd.potion(k).is_some_and(|ids| ids.iter().any(|&id| p.count(id) > 0)) {
                out.push(Click::Drink(k as u8));
            }
        }
        if a[H_KARAMBWAN] == 1 && p.count(bd.combo) > 0 {
            out.push(Click::Combo);
        }
        match a[H_PRAYER] {
            pr @ 1..=3 if !p.praying(bd.overheads()[pr as usize - 1]) => out.push(Click::Pray(bd.overheads()[pr as usize - 1], false)),
            4 if bd.smite && !p.praying(bd.smite_prayer()) => out.push(Click::Pray(bd.smite_prayer(), false)),
            _ => {}
        }
        if attack > 0 && attack != A_TANK && p.prayer_points > 0.0 {
            let (e, m) = ([bd.eagle_prayer()], [bd.mystic_prayer()]);
            let prayers: &[u8] = match attack { 1 if bd.mystic => &m, 2 | A_RANGED_SPECIAL if bd.eagle => &e, 3 => &bd.boosts[..bd.nboosts], _ => &[] };
            for &pr in prayers {
                if !p.praying(pr) && p.fixed[PRAY] >= data().prayers[pr as usize].level {
                    out.push(Click::Pray(pr, true));
                }
            }
        }
        if attack > 0 && attack != A_TANK {
            let special = melee >= 2 || attack == A_RANGED_SPECIAL;
            if special && !p.spec_on {
                out.push(Click::Spec(false));
                if melee == M_DOUBLE_MAUL {
                    out.push(Click::Spec(true));
                }
            } else if !special && p.spec_on {
                out.push(Click::SpecOff);
            }
        }
        if a.get(H_VENGE) == Some(&1) && self.cfg.venge {
            out.push(Click::Venge);
        }
        if let Some((x, y)) = walk {
            out.push(Click::Walk(x, y));
            return out;
        }
        let moved = if p.frozen_ticks(tick) == 0 { self.destination(i, a[H_MOVE], a[H_FARCAST]) } else { None };
        if let Some((x, y)) = moved {
            let at = self.anchor(i);
            out.push(Click::Walk(x.clamp(at.0 - RING, at.0 + RING), y.clamp(at.1 - RING, at.1 + RING)));
            return out; // the step breaks an attack off: the set and prayer are on, nothing goes out
        }
        if attack == 1 {
            if spell <= 2 {
                if self.castable(i, spell - 1) {
                    out.push(Click::Cast(spell as u8 - 1));
                }
            } else if let Some(k) = self.cast_of(i, spell) {
                out.push(Click::Cast(k as u8));
            }
        } else if attack > 1 && attack != A_TANK && (wields || !fighting) {
            out.push(Click::Attack); // the tank's set goes on and nothing goes out
        }
        out
    }

    /// Duel.stepEnd: the attack kept for it starts, and a special's bar goes on.
    pub fn step_end(&mut self, i: usize) {
        let alive = self.alive(i);
        if self.p[i].reattack {
            self.p[i].reattack = false;
            if alive {
                self.attack(i);
            }
        }
        if self.p[i].respec {
            self.p[i].respec = false;
            let cost = macro_cost(self.p[i].weapon());
            if alive && !self.p[i].spec_on && cost >= 0 && self.p[i].spec_energy >= cost {
                self.p[i].spec_on = true;
                self.instant(i);
            }
        }
        if self.p[i].respec2 {
            // the maul's second, at once after the first
            self.p[i].respec2 = false;
            let p = &self.p[i];
            if alive && !p.spec_on && p.weapon() == MAUL && p.spec_energy >= 50 {
                self.p[i].spec_on = true;
                self.maul(i, false);
            }
        }
    }

    // ---- an episode ----

    /// Env.restart's part for one side: the character as a fight's start has it, its build drawn, its fixture on.
    fn setup(&mut self, i: usize) {
        if i == 0 {
            self.draw_pool();
        }
        let tick = self.tick;
        let build = match (self.p[i].loadout, self.p[i].kit) {
            (Some(b), _) => b,
            (None, k) if k >= 0 => kit(k as u8),
            (None, k) => gear::draw(&mut self.r, if k == -1 { self.cfg.gear } else { (-k - 1) as u8 }),
        };
        // DuelMacro.start: within five of the middle, the second of a pair never on the first's tile
        let at = loop {
            let at = (self.r.next_int(11) - 5, self.r.next_int(11) - 5);
            if i == 0 {
                self.first = at;
                break at;
            }
            if at != self.first {
                break at;
            }
        };
        let p = &mut self.p[i];
        if p.running {
            p.stop_combat(tick);
        }
        p.clear_pulse(tick);
        p.q_reset();
        p.build = build;
        p.lay = layout_of(&build);
        p.bot = None;
        // the fixture's quests, which stay done on the character: Lost City for the dragon dagger's builds, Monkey Madness with a dragon scimitar
        p.quests |= (build.name < 2) as u8 | ((build.tier_down as u8) << 1);
        if build.name >= ZERKER_BUDGET {
            p.quests |= (build.kit_has(DDS) as u8) | ((build.kit_has(DSCIM) as u8) << 1);
        }
        if build.name == gear::DRAWN {
            p.quests |= gear::quest_bits(&build);
        }
        (p.run, p.run_energy, p.ancient, p.armour_set) = (false, 100.0, build.ancient, -1);
        p.fixed = build.stats;
        p.dynamic = build.stats;
        p.set_xp();
        p.hp = build.stats[HP];
        p.prayer_points = build.stats[PRAY] as f64;
        p.spec_energy = 100;
        p.dead = false;
        p.nprayers = 0;
        curses::clear(p);
        p.prayed();
        (p.next_eat, p.next_consume, p.next_drink, p.magic_delay) = (0, 0, 0, 0);
        p.next_attack = tick;
        (p.frozen, p.immune, p.poison) = (0, 0, 0);
        p.spell = -1;
        p.equip = [Slot::default(); 14];
        (p.inv, p.cnt, p.free) = ([Slot::default(); 28], [0; NCLASS], 28);
        let mut carried: Vec<i32> = Vec::new();
        for id in (1..build.nsets).flat_map(|k| build.set(k).iter().copied()).chain(build.items.iter().copied().filter(|&x| x != 0)) {
            if !build.set(0).contains(&id) && !carried.contains(&id) {
                carried.push(id);
            }
        }
        for id in carried {
            p.add(id, 1, None);
        }
        for k in 0..build.npots {
            if build.pots[k] > 0 {
                p.add(build.potion(k).unwrap()[0], build.pots[k], None);
            }
        }
        if build.runes {
            for (id, n) in RUNES {
                p.add(id, n, None);
            }
        }
        if build.lunar {
            for (id, n) in LUNAR_RUNES {
                p.add(id, n, None);
            }
        }
        for &(id, n) in build.more_runes.iter().filter(|r| r.1 > 0) {
            p.add(id, n, None); // a drawn loadout's other runes, after the barrages' and Vengeance's (Duel.loadout's order)
        }
        // Duel.fresh: no Vengeance on or waiting, a new ring of recoil's charges
        (p.venged, p.venge_at, p.venge_hid, p.recoil, p.ev_venge) = (false, -1, -1, 40, [0; 4]);
        p.add(build.food, build.foods, None);
        p.add(build.combo, build.combos, None);
        for &id in build.set(0) {
            p.equip[it(id).slot as usize] = Slot { id, n: 1 };
        }
        if let Some((id, n)) = build.quiver() {
            p.equip[it(id).slot as usize] = Slot { id, n }; // the fixture's: in the ammunition's own slot (a thrown weapon's is the weapon's)
        }
        p.worn_changed(true);
        p.teleport = Some(at);
        p.done = false;
        p.cols_for = 0;
    }

    /// Duel.begin for both sides, once both fixtures are on.
    pub(crate) fn begin(&mut self) {
        // R33: each side's click budget for the fight (Env.budget: a range drawn from the pair's generator, side 0 first)
        for i in 0..self.p.len() {
            let (lo, hi) = self.cfg.clicks;
            let budget = if self.cfg.clicks_drawn { lo + self.r.next_int(hi - lo + 1) } else { lo };
            let budget = match self.cfg.clicks_side.get(i) { Some(&own) if own >= 0 => own, _ => budget }; // a wall tier's own (rsk_tier)
            let p = &mut self.p[i];
            p.budget = budget;
            match (budget, p.carried.as_deref_mut()) {
                (0, _) => p.carried = None,
                (_, Some(q)) => q.truncate(0),
                (_, None) => p.carried = Some(Box::new(Line::new(Click::Attack))),
            }
        }
        // a drill's start (the kernel's own: the engine's duel has no such option)
        for i in 0..2 {
            let (hp, prayer) = (self.cfg.hp[i], self.cfg.prayer[i]);
            let p = &mut self.p[i];
            if hp > 0.0 {
                p.hp = ((p.fixed[HP] as f64 * hp) as i32).clamp(1, p.fixed[HP]);
                p.last_hp = p.hp; // no hit took the rest
            }
            if prayer > 0.0 {
                p.prayer_points = (p.fixed[PRAY] as f64 * prayer).floor();
            }
            if i == 1 && self.cfg.frozen > 0 {
                (p.frozen, p.frozen_at) = (1, self.cfg.frozen); // as an ice spell's hit sets it: held from the side's next tick
            }
            if i == 1 && self.cfg.no_food {
                for slot in 0..28 {
                    if p.inv[slot].n > 0 && (p.inv[slot].id == p.build.food || p.inv[slot].id == p.build.combo) {
                        p.put(slot, Slot::default());
                    }
                }
            }
        }
        for i in 0..self.p.len() {
            let (o_food, o_combo, o_doses, o_weapon) = { let o = &self.p[self.foe(i)]; let ob = &o.build; (o.count(ob.food), o.count(ob.combo), o.all_doses(ob), o.weapon()) };
            let tick = self.tick;
            let p = &mut self.p[i];
            let bd = p.build;
            p.food_start = p.food(&bd);
            p.prayer_start = p.prayer_points;
            p.doses_start = p.all_doses(&bd);
            (p.dealt, p.taken, p.dealt_total, p.taken_total, p.opp_ate, p.opp_drank, p.opp_switched) = (0, 0, 0, 0, 0, 0, 0);
            p.last_opp = (o_food + o_combo, o_doses, o_weapon);
            (p.opp_food, p.opp_combo, p.opp_doses) = (o_food, o_combo, o_doses);
            p.opp_swing = None;
            p.since = tick;
            p.last = 0;
            (p.reattack, p.respec, p.respec2, p.froze_me, p.froze_opp) = (false, false, false, 0, 0);
            p.swing = None;
            p.by_style = [None; 3];
            p.hurt_by = -1; // Duel.clear: nobody has hurt it yet in this fight
            p.nlog = 0;
            p.tally = [0; 8];
            p.nincoming = 0;
            (p.nhits, p.nseen) = (0, 0);
            (p.steps, p.ticks) = (0, 0);
        }
    }

    fn first_rows(&mut self, step_ticks: i32, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            self.p[i].ev_dealt = 0;
            self.p[i].ev_taken = 0;
            (self.p[i].credit, self.p[i].landed) = (0, 0);
            self.see(i, step_ticks, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
            outs[i] = Out::default();
            outs[i].info[12] = if step_ticks > 0 { 1.0 } else { 0.0 };
            self.drew(i, &mut outs[i]);
        }
    }

    /// info.scripted: what side i's fighter drew this episode.
    fn drew(&self, i: usize, out: &mut Out) {
        out.info[13] = -1.0;
        if let Some(b) = self.p[i].bot {
            (out.info[13], out.info[14], out.info[15]) = (b.role as f32, b.competence as f32, b.tier as f32);
        }
    }

    /// Side i's row and masks; a scripted side's are left at zero (the world plays it: nothing reads them, and its
    /// kit is none of the space's builds).
    fn see(&mut self, i: usize, step_ticks: i32, row: &mut [f32], mask: &mut [i8]) {
        if self.p[i].scripted >= 0 {
            row.fill(0.0);
            mask.fill(0);
            return;
        }
        self.observe(i, step_ticks, row);
        self.masks(i, mask);
    }

    /// env_reset: both characters new, their fixtures' two ticks, a scripted side's kit, the fight begun.
    pub fn reset(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for p in self.p.iter_mut() {
            (p.quests, p.spec_attr) = (0, 0);
        }
        self.setup(0);
        self.setup(1);
        self.world_tick();
        self.world_tick();
        for i in 0..2 {
            if self.p[i].scripted >= 0 {
                self.scripted_kit(i);
            }
        }
        self.begin();
        self.first_rows(0, rows, masks, outs);
    }

    /// env_step's null acts: the pair starts over in place, and the step's tick lands its fixtures.
    pub fn restart(&mut self, rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            self.setup(i);
            if self.p[i].scripted >= 0 {
                self.scripted_kit(i);
            }
        }
        self.begin();
        self.world_tick();
        self.first_rows(1, rows, masks, outs);
    }

    /// env_step's acts: both sides' clicks, a tick, and what it paid.
    pub fn step(&mut self, acts: [&[i32]; 2], rows: &mut [f32], masks: &mut [i8], outs: &mut [Out]) {
        for i in 0..2 {
            if self.p[i].scripted >= 0 { self.scripted_act(i) } else { self.act(i, acts[i]) }
        }
        self.world_tick();
        self.step_end(0);
        self.step_end(1);
        for i in 0..2 {
            outs[i] = self.settle(i);
            self.drew(i, &mut outs[i]);
            self.see(i, 1, &mut rows[i * ROW..(i + 1) * ROW], &mut masks[i * MASKS..(i + 1) * MASKS]);
        }
    }

    /// Duel.watch for side i at its step's end, once its focus is settled: the damage it dealt and took in the step and
    /// over the fight, what its opponent (a minigame's focus) did in it.
    pub(crate) fn watch(&mut self, i: usize) {
        let tick = self.tick;
        let (o_snap, o_swing) = { let o = &self.p[self.foe(i)]; let ob = &o.build; ((o.food(ob), o.all_doses(ob), o.weapon()), o.swing) };
        let p = &mut self.p[i];
        (p.dealt, p.taken) = (p.ev_dealt, p.ev_taken);
        p.dealt_total += p.dealt;
        p.taken_total += p.taken;
        (p.ev_dealt, p.ev_taken) = (0, 0);
        (p.landed, p.credit) = (p.credit, 0);
        p.opp_swing = o_swing.filter(|s| s.tick >= p.since);
        p.last = p.since;
        p.since = tick;
        p.opp_ate = (p.last_opp.0 - o_snap.0).max(0);
        p.opp_drank = (p.last_opp.1 - o_snap.1).max(0);
        p.opp_switched = (p.last_opp.2 != o_snap.2) as i32;
        p.last_opp = o_snap;
    }

    /// Env.settleDuel: the step's outcome for side i (Duel.watch, Duel.outcome, DuelMacro.shape).
    pub fn settle(&mut self, i: usize) -> Out {
        let tick = self.tick;
        let (o_dead, o_frozen) = { let o = &self.p[self.foe(i)]; (o.dead, o.frozen_ticks(tick)) };
        let sign = |s: &Swing, right: bool| (if (s.prayer == s.style) == right { 1.0 } else { -1.0 }) * s.speed as f64 / 5.0;
        // DuelMacro.shape's first term: the opponent's swings since this side's last step (which `since` still names)
        let protected = { let (o, since) = (&self.p[self.foe(i)], self.p[i].since); o.log[..o.nlog.min(16)].iter().rev().filter(|s| s.tick >= since).map(|s| sign(s, true)).sum::<f64>() as f32 };
        self.watch(i);
        let p = &mut self.p[i];
        p.steps += 1;
        p.ticks += 1;
        (p.seen, p.nseen) = (p.hits, p.nhits);
        p.nhits = 0;
        let mut out = Out::default();
        let max = p.fixed[HP] as f64;
        (out.terminated, out.reward, out.info[2]) = match (p.dead, o_dead) {
            (true, true) => (true, 0.0, 0.0),
            (false, true) => (true, 1.0 + MARGIN * p.hp as f64 / max, 1.0),
            (true, false) => (true, -1.0, 0.0),
            _ => (false, 0.0, 0.0),
        };
        out.truncated = !out.terminated && p.ticks >= BUDGET;
        p.done = out.terminated || out.truncated;
        out.info[0] = p.dealt as f32;
        out.info[19] = p.landed as f32; // the hitpoints its own hits took (Player.credit)
        out.info[1] = p.taken as f32;
        if p.done {
            let frac = |a: f64, b: f64| if b <= 0.0 { 1.0 } else { (a / b).clamp(0.0, 1.0) };
            let bd = p.build;
            let food = p.food(&bd) as f64;
            out.info[3] = b(p.dead) as f32;
            out.info[4] = (0.35 * frac(p.hp as f64, max) + 0.35 * frac(food, p.food_start as f64) + 0.2 * frac(p.prayer_points, p.prayer_start) + 0.1 * frac(p.all_doses(&bd) as f64, p.doses_start as f64)) as f32;
            out.info[5] = if p.food_start <= 0 { 0.0 } else { (food / p.food_start as f64).clamp(0.0, 1.0) as f32 };
        }
        // DuelMacro.shape: each of the step's swings by whether its victim's prayer met it, the freeze each side gained
        out.info[6] = protected;
        out.info[7] = p.log[..p.nlog.min(16)].iter().rev().filter(|s| s.tick >= p.last).map(|s| sign(s, false)).sum::<f64>() as f32;
        let fm = p.frozen_ticks(tick);
        out.info[8] = (fm - p.froze_me).max(0) as f32;
        out.info[9] = (o_frozen - p.froze_opp).max(0) as f32;
        out.info[10] = b(p.prayer_points <= 0.0) as f32;
        (p.froze_me, p.froze_opp) = (fm, o_frozen);
        out.info[11] = p.steps as f32;
        for k in 0..4 {
            out.info[16 + k] = p.ev_venge[k] as f32;
        }
        p.ev_venge = [0; 4];
        out
    }

    /// DuelMacro.observe and Duel.privileged: side i's row, each column worked out as a double and written as a float.
    /// Columns 64-314 (what its build is) stay in the caller's row from the step that last made them; what a column
    /// reads of the inventory, the gear and the prayers comes from the counts and sums kept as those change.
    pub fn observe(&mut self, i: usize, step_ticks: i32, row: &mut [f32]) {
        let tick = self.tick;
        let row: &mut [f32; ROW] = row.try_into().unwrap();
        if self.p[i].stale {
            self.p[i].derive();
        }
        let quiver = if self.p[i].equip[13].n > 0 { self.p[i].equip[13].id } else { 0 };
        let at = row.as_ptr() as usize;
        if self.p[i].cols_for != quiver + 1 || self.p[i].cols_at != at {
            row[64..315].copy_from_slice(&kit_cols(&self.p[i].build, quiver));
            (self.p[i].cols_for, self.p[i].cols_at) = (quiver + 1, at);
        }
        let incoming = self.p[i].next_incoming(tick);
        let landing = { let o = self.foe(i); self.p[o].next_incoming(tick).filter(|s| s.by as usize == i).map_or(0, |s| s.lands - tick + 1) }; // the next hit on its way there, if it is this side's
        let (p, o) = (&self.p[i], &self.p[self.foe(i)]);
        let (bd, ob) = (&p.build, &o.build);
        let wait = |t: i32, n: f64| (t - tick).max(0) as f64 / n;
        let levels = [ATT, STR, DEF, HP, RNG, MAG, PRAY];
        row[..64].fill(0.0);
        row[315..].fill(0.0);
        macro_rules! put {
            ($k:expr, $v:expr) => {
                row[$k] = ($v) as f32
            };
        }
        // self
        put!(0, p.hp as f64 / 99.0);
        put!(1, p.fixed[HP] as f64 / 99.0);
        put!(2, p.prayer_points / 99.0);
        put!(3, p.spec_energy as f64 / 100.0);
        put!(4, b(p.spec_on));
        put!(5, wait(p.next_attack, 8.0));
        put!(6, wait(p.next_eat + 1, 3.0));
        put!(7, wait(p.next_consume + 1, 3.0));
        put!(8, wait(p.next_drink + 1, 3.0));
        put!(9, b(self.fighting(i)));
        for k in 0..3 {
            put!(10 + k, b(p.praying(PROTECT[k])));
        }
        put!(13, b(p.boosts_on(bd)));
        if p.worn < 4 {
            row[14 + p.worn as usize] = 1.0;
        }
        put!(18, p.count(bd.food) as f64 / 28.0);
        put!(19, p.count(bd.combo) as f64 / 28.0);
        for k in 0..3 {
            put!(20 + k, p.kind(bd, k) as f64 / 8.0);
        }
        put!(23, p.dynamic[ATT] as f64 / 99.0);
        put!(24, p.dynamic[STR] as f64 / 99.0);
        put!(25, p.dynamic[DEF] as f64 / 99.0);
        put!(26, b(p.worn == 4));
        put!(27, p.kind(bd, 3) as f64 / 8.0);
        put!(28, p.dynamic[MAG] as f64 / 99.0);
        put!(29, p.dynamic[RNG] as f64 / 99.0);
        put!(30, p.frozen_ticks(tick) as f64 / 32.0);
        for k in 0..3 {
            put!(31 + k, p.casts(k) as f64 / 28.0);
        }
        put!(34, b(p.ancient)); // the book it is on (the Wilderness can put a caster on the standard book)
        row[35 + p.wstyle as usize] = 1.0;
        put!(38, p.kind(bd, 4) as f64 / 8.0);
        put!(39, p.kind(bd, 5) as f64 / 8.0);
        put!(40, b(p.praying(bd.smite_prayer()))); // on the curses each column is its book's own prayer's
        put!(41, b(self.under(i)));
        put!(42, p.dynamic[DEF] as f64 / 99.0);
        if let Some(h) = incoming {
            put!(43, (h.lands - tick + 1) as f64 / 8.0);
            row[44 + h.style as usize] = 1.0;
        }
        put!(47, b(self.first(i)));
        put!(48, p.dealt_total as f64 / 200.0);
        put!(49, p.taken_total as f64 / 200.0);
        put!(50, b(p.praying(bd.eagle_prayer())));
        put!(51, b(p.praying(bd.mystic_prayer())));
        for k in 0..12 {
            put!(52 + k, (p.witems >> k & 1) as f64);
        }
        put!(315, p.wdef);
        // opponent
        const W: usize = 316;
        put!(W, o.hp as f64 / (o.fixed[HP].max(1)) as f64);
        for k in 0..3 {
            put!(W + 1 + k, b(o.praying(PROTECT[k])));
        }
        if o.worn < 4 {
            row[W + 4 + o.worn as usize] = 1.0;
        }
        put!(W + 8, b(o.attacking() && o.target as usize == i));
        put!(W + 9, (o.x - p.x) as f64 / 10.0);
        put!(W + 10, (o.y - p.y) as f64 / 10.0);
        put!(W + 11, self.dist_of(i, self.foe(i)) / 10.0);
        put!(W + 12, b(o.dead));
        put!(W + 14, b(o.worn == 4));
        put!(W + 15, o.frozen_ticks(tick) as f64 / 32.0);
        row[W + 16 + o.wstyle as usize] = 1.0;
        put!(W + 19, b(o.praying(ob.smite_prayer())));
        if let Some(s) = p.opp_swing {
            row[W + 20] = 1.0;
            row[W + 21 + s.style as usize] = 1.0;
            put!(W + 24, b(s.special));
        }
        put!(W + 25, wait(o.next_attack, 8.0));
        let (o_food, o_combo, o_doses) = (o.count(ob.food), o.count(ob.combo), o.all_doses(ob));
        put!(W + 26, (p.opp_food - o_food).max(0) as f64 / 28.0);
        put!(W + 27, (p.opp_combo - o_combo).max(0) as f64 / 28.0);
        put!(W + 28, (p.opp_doses - o_doses).max(0) as f64 / 24.0);
        for k in 0..12 {
            put!(W + 29 + k, (o.witems >> k & 1) as f64);
        }
        for (k, &s) in levels.iter().enumerate() {
            put!(W + 41 + k, o.fixed[s] as f64 / 99.0);
            put!(W + 48 + k, match s { HP => o.hp as f64, PRAY => o.prayer_points, _ => o.dynamic[s] as f64 } / 99.0);
        }
        for k in 0..5 {
            put!(W + 55 + k, o.wcols[k]);
        }
        put!(W + 60, o.wdef);
        // events
        const E: usize = 377;
        put!(E, p.dealt as f64 / 50.0);
        put!(E + 1, p.taken as f64 / 50.0);
        put!(E + 2, p.opp_ate as f64);
        put!(E + 3, p.opp_drank as f64);
        put!(E + 4, p.opp_switched as f64);
        put!(E + 5, step_ticks as f64 / 8.0);
        put!(E + 6, p.ticks as f64 / if self.pit.is_some() { crate::pit::BUDGET } else if self.cl.is_some() { crate::clanwars::BUDGET } else if self.cw.is_some() { crate::castlewars::BUDGET } else { BUDGET } as f64); // the task's budget
        // fight: the opponent model, each own set against it now, hits on their way
        const F: usize = 384;
        let (mine, theirs) = (&p.log[..p.nlog.min(16)], &o.log[..o.nlog.min(16)]);
        let share = |c: i32, n: usize| if n == 0 { 0.0 } else { c as f64 / n as f64 };
        put!(F, (o.nlog as f64 / 20.0).min(1.0));
        for k in 0..3 {
            put!(F + 1 + k, share(o.tally[k], o.nlog));
            put!(F + 4 + k, share(p.tally[k], p.nlog));
            put!(F + 9 + k, share(p.tally[3 + k], p.nlog));
            put!(F + 12 + k, share(o.tally[3 + k], o.nlog));
        }
        put!(F + 7, share(o.tally[6], o.nlog));
        put!(F + 8, (p.nlog as f64 / 20.0).min(1.0));
        put!(F + 15, share(p.tally[7], p.nlog));
        // the newest five swings of each: how many of each style, met by each prayer, met and not met by the right one
        let recent = |l: &[Swing]| {
            let (mut style, mut prayer, mut met) = ([0i32; 3], [0i32; 3], 0);
            for s in l.iter().take(5) {
                style[s.style as usize] += 1;
                if (0..3).contains(&s.prayer) {
                    prayer[s.prayer as usize] += 1;
                }
                met += (s.prayer == s.style) as i32;
            }
            (style, prayer, met, l.len().min(5) as i32 - met)
        };
        let (m, t) = (recent(mine), recent(theirs));
        for k in 0..3 {
            put!(F + 16 + k, t.0[k] as f64 / 5.0);
            put!(F + 19 + k, m.0[k] as f64 / 5.0);
            put!(F + 23 + k, m.1[k] as f64 / 5.0);
            put!(F + 26 + k, t.1[k] as f64 / 5.0);
        }
        put!(F + 22, t.3 as f64 / 5.0);
        put!(F + 29, m.2 as f64 / 5.0);
        // DuelMacro's own rolls (no stance): each set as it would be worn, against the opponent as it stands
        let sets = self.own_sets(i, self.foe(i));
        for (n, (c, m)) in sets.into_iter().enumerate() {
            put!(F + 30 + 2 * n, c);
            put!(F + 31 + 2 * n, m as f64 / 99.0);
        }
        for k in 0..3 {
            if let Some(s) = o.by_style[k] {
                let kind = match k { 2 => 3, 1 => 4, _ => s.bonus_type.clamp(0, 2) as usize };
                put!(F + 36 + 2 * k, chance(s.roll as f64, defence_roll(p, kind)));
                put!(F + 37 + 2 * k, s.max as f64 / 99.0);
            }
        }
        put!(F + 42, o.incoming[..o.nincoming].iter().filter(|s| s.lands >= tick && s.by as usize == i).map(|s| s.damage).sum::<i32>() as f64 / o.fixed[HP].max(1) as f64);
        put!(F + 43, landing as f64 / 8.0);
        put!(F + 44, p.immune_ticks(tick) as f64 / 32.0);
        put!(F + 45, o.immune_ticks(tick) as f64 / 32.0);
        put!(F + 46, ((p.dealt_total as f64 + 1.0) / (p.taken_total as f64 + 1.0)).clamp(0.5, 2.0) / 2.0);
        put!(F + 47, b(theirs.iter().any(|s| s.tick >= p.last && s.prayer == s.style)));
        put!(F + 48, b(mine.iter().any(|s| s.tick >= p.last && s.prayer == s.style)));
        put!(F + 49, b(self.melee_range(i)));
        put!(F + 50, b(p.moving));
        put!(F + 51, b(o.moving));
        put!(F + 52, p.q_last().map_or(0, |s| cheb(p.at(), (s.x, s.y))).min(7) as f64 / 7.0);
        let most = |s: usize| p.fixed[s] + (p.fixed[s] as f64 * 0.15).floor() as i32 + 5;
        for (k, m) in [most(ATT), most(STR), most(DEF), p.fixed[RNG] + (p.fixed[RNG] as f64 * 0.1).floor() as i32 + 4, p.fixed[MAG]].into_iter().enumerate() {
            put!(F + 53 + k, p.dynamic[[ATT, STR, DEF, RNG, MAG][k]] as f64 / m.max(1) as f64);
        }
        put!(F + 58, b(self.castable(i, 0)));
        put!(F + 59, b(self.castable(i, 1)));
        // kit
        const K: usize = 444;
        if bd.name < 4 {
            row[K + bd.name as usize] = 1.0;
        }
        put!(K + 4, b(bd.tier_down));
        for a in 0..3 {
            put!(K + 5 + a, (p.has_loads >> a & 1) as f64);
        }
        for k in 0..4 {
            put!(K + 8 + k, (p.has_specs >> k & 1) as f64);
        }
        for k in 0..2 {
            put!(K + 12 + k, b(p.ancient && self.staff_set(i) && p.fixed[MAG] >= data().spells[k].level && p.casts(k) > 0));
        }
        put!(K + 14, b(bd.boosts[0] == P_PIETY || bd.boosts[..bd.nboosts].contains(&P_TURMOIL)));
        put!(K + 15, b(bd.eagle));
        put!(K + 16, b(bd.mystic));
        put!(K + 17, b(bd.smite));
        if ob.name < 4 {
            row[K + 18 + ob.name as usize] = 1.0;
        }
        put!(K + 22, b(ob.tier_down));
        // venge (R31): its Vengeance, the wait to the next cast, a cast would go out, the opponent's seen, the rings of recoil
        const V: usize = VENGE_AT;
        put!(V, b(p.venged));
        put!(V + 1, wait(p.venge_at, VENGE_DELAY as f64));
        put!(V + 2, b(self.venge_ready(i)));
        put!(V + 3, b(o.venged && o.venge_hid != o.venge_at - VENGE_DELAY));
        let ring = |f: &Fighter| f.equip[12].n > 0 && f.equip[12].id == RECOIL;
        put!(V + 4, if ring(p) { p.recoil as f64 / 40.0 } else { 0.0 });
        put!(V + 5, b(ring(o)));
        // clicks (R33): 1 / its budget (0: none), its clicks carried
        put!(CLICKS_AT, if p.budget > 0 { 1.0 / p.budget as f64 } else { 0.0 });
        put!(CLICKS_AT + 1, p.carried_n() as f64 / 8.0);
        // gear: its food's and karambwan's heal / 30, its ammunition / 200, its worn defence bonuses (stab, slash,
        // crush, magic, ranged) / 300; the opponent's weapon now against it: hit chance and max hit / 99 (DuelMacro.GEAR)
        put!(GEAR_AT, gear::heal(bd.food) as f64 / 30.0);
        put!(GEAR_AT + 1, if bd.combos > 0 { gear::heal(bd.combo) as f64 / 30.0 } else { 0.0 });
        put!(GEAR_AT + 2, if p.equip[13].n > 0 { p.equip[13].n as f64 / 200.0 } else { 0.0 });
        for k in 0..5 {
            put!(GEAR_AT + 3 + k, p.bonus[5 + k] as f64 / 300.0);
        }
        let (oc, om) = self.as_worn(self.foe(i), i, o.wstyle, if o.ancient { 30 } else { 0 });
        put!(GEAR_AT + 8, oc);
        put!(GEAR_AT + 9, om as f64 / 99.0);
        row[BUILD_AT..PRIV_AT].copy_from_slice(&self.build_entry(i, sets));
        // privileged: what a critic may read of the opponent
        const Q: usize = PRIV_AT;
        put!(Q, o.hp as f64 / 99.0);
        put!(Q + 1, o.prayer_points / 99.0);
        put!(Q + 2, o.spec_energy as f64 / 100.0);
        put!(Q + 3, wait(o.next_attack, 8.0));
        put!(Q + 4, o_food as f64 / 28.0);
        put!(Q + 5, o_combo as f64 / 28.0);
        put!(Q + 6, o_doses as f64 / 24.0);
        put!(Q + 7, b(o.boosts_on(ob)));
        put!(Q + 8, b(o.spec_on));
        put!(Q + 9, wait(o.next_eat + 1, 3.0));
        put!(Q + 10, o.dynamic[ATT] as f64 / 99.0);
        put!(Q + 11, o.dynamic[STR] as f64 / 99.0);
        put!(Q + 12, o.dynamic[MAG] as f64 / 99.0);
        put!(Q + 13, o.dynamic[RNG] as f64 / 99.0);
        put!(Q + 14, o.frozen_ticks(tick) as f64 / 32.0);
        for k in 0..3 {
            put!(Q + 15 + k, o.casts(k) as f64 / 28.0);
        }
        put!(Q + 18, o.kind(ob, 4) as f64 / 8.0);
        put!(Q + 19, o.kind(ob, 5) as f64 / 8.0);
        put!(Q + 20, o.dynamic[DEF] as f64 / 99.0);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A ring of recoil that shatters leaves its set whole: the attack and the specials in that set stay open
    /// (DuelMacro.holds), in the duel's masks and the Fist of Guthix's (they read the same loads).
    #[test]
    fn a_shattered_ring_of_recoil_closes_no_set() {
        let (mut rows, mut masks, mut outs) = (vec![0.0; 2 * ROW], vec![0; 2 * MASKS], [Out::default(); 2]);
        let mut f = Fight::new(1, 0, [ZERKER_BUDGET as i8, 0], Cfg::default());
        f.reset(&mut rows, &mut masks, &mut outs);
        let melee = HEAD_AT[H_MELEE];
        let open = masks[melee..melee + 6].to_vec();
        assert!(masks[3] == 1 && open[1] == 1 && open[5] == 1, "the melee set and the dagger's special open with the ring on");
        f.p[0].recoil = 1;
        f.struck(0, 1, 20, -1);
        assert!(!f.p[0].has(RECOIL), "its last charge shattered it");
        f.observe(0, 1, &mut rows[..ROW]);
        f.masks(0, &mut masks[..MASKS]);
        assert!(masks[3] == 1 && masks[melee..melee + 6] == open[..], "the same melee options without it");
    }

    /// A switch and the attack behind it swing in one tick, as a person's two clicks do; a special's swing waits a tick for its
    /// bar, which the wield would put off (DuelMacro.act).
    #[test]
    fn a_switch_swings_in_its_own_tick_and_a_special_the_tick_after() {
        let (mut rows, mut masks, mut outs) = (vec![0.0; 2 * ROW], vec![0; 2 * MASKS], [Out::default(); 2]);
        let idle = [0; HEADS.len()];
        for (melee, wait) in [(1, 0), (2, 1)] {
            let mut f = Fight::new(1, 0, [2, 2], Cfg::default());
            f.reset(&mut rows, &mut masks, &mut outs);
            (f.p[0].x, f.p[0].y, f.p[1].x, f.p[1].y) = (0, 0, 1, 0);
            assert!(f.p[0].next_attack <= f.tick && f.p[0].swing.is_none(), "its attack is due");
            let (mut a, at) = (idle, f.tick);
            (a[H_ATTACK], a[H_MELEE]) = (3, melee);
            f.step([&a, &idle], &mut rows, &mut masks, &mut outs);
            f.step([&idle, &idle], &mut rows, &mut masks, &mut outs);
            let s = f.p[0].swing.expect("a swing");
            assert_eq!((s.tick - at, s.special), (wait, melee > 1), "melee {melee}");
        }
    }

    /// Nobody swings from its victim's own tile, whoever logged in first: it steps off, out from over a frozen one too, and swings.
    #[test]
    fn a_shared_tile_is_stepped_off_before_a_swing() {
        let (mut rows, mut masks, mut outs) = (vec![0.0; 2 * ROW], vec![0; 2 * MASKS], [Out::default(); 2]);
        for (low, frozen) in [(0, true), (1, true), (0, false), (1, false)] {
            let mut f = Fight::new(1, 0, [2, 2], Cfg::default());
            f.reset(&mut rows, &mut masks, &mut outs);
            f.low = low;
            (f.p[0].x, f.p[0].y, f.p[1].x, f.p[1].y) = (0, 0, 0, 0);
            if frozen {
                (f.p[1].frozen, f.p[1].frozen_at) = (2, f.tick + 30);
            }
            let mut a = [0; HEADS.len()];
            a[H_ATTACK] = 3;
            let mut swung = [false; 2];
            for _ in 0..8 {
                let (from, tick) = ([f.p[0].at(), f.p[1].at()], f.tick);
                f.step([&a, &a], &mut rows, &mut masks, &mut outs);
                for i in 0..2 {
                    if f.p[i].swing.is_some_and(|s| s.tick >= tick) {
                        assert!(from[0] != from[1] || f.p[0].at() != f.p[1].at(), "side {i} swung from a shared tile (low {low}, frozen {frozen})");
                        swung[i] = true;
                    }
                }
            }
            assert_eq!(swung, [true; 2], "both fight on once apart (low {low}, frozen {frozen})");
        }
    }

    /// A stack of thrown weapons swapped off and on again is still the whole stack, and joins one already worn.
    #[test]
    fn a_stack_is_worn_whole() {
        const AXE: i32 = 805; // a rune thrownaxe
        const SWORD: i32 = 1289; // a rune sword
        let mut f = Fight::new(1, 0, [2, 2], Cfg::default());
        f.reset(&mut vec![0.0; 2 * ROW], &mut vec![0; 2 * MASKS], &mut [Out::default(); 2]);
        let p = &mut f.p[0];
        for s in 0..p.inv.len() {
            p.put(s, Slot::default());
        }
        (p.equip[3], p.equip[5]) = (Slot { id: AXE, n: 40 }, Slot::default());
        p.put(0, Slot { id: SWORD, n: 1 });
        f.wield(0, 0, SWORD);
        assert_eq!((f.p[0].equip[3].id, f.p[0].inv[0].id, f.p[0].inv[0].n), (SWORD, AXE, 40));
        f.wield(0, 0, AXE);
        assert_eq!((f.p[0].equip[3].id, f.p[0].equip[3].n), (AXE, 40), "all forty go back on");
        f.p[0].put(5, Slot { id: AXE, n: 7 });
        f.wield(0, 5, AXE);
        assert_eq!((f.p[0].equip[3].n, f.p[0].inv[5].n), (47, 0), "a second stack joins the first");
    }

    /// A side in a loadout written out ends a fight at the levels it came with, whatever it dealt; one of the kits gains.
    #[test]
    fn a_written_loadout_keeps_its_levels() {
        let mut low = kit(0);
        (low.name, low.stats) = (gear::DRAWN, [40, 1, 40, 40, 1, 43, 1]);
        for (loadout, held) in [(gear::parse(&low.text()), true), (None, false)] {
            assert!(loadout.is_some() == held, "the text is a loadout");
            let mut f = Fight::new(1, 0, [0, 0], Cfg { xp: 5.0, ..Cfg::default() });
            f.p[0].loadout = loadout;
            f.reset(&mut vec![0.0; 2 * ROW], &mut vec![0; 2 * MASKS], &mut [Out::default(); 2]);
            let came = f.p[0].fixed;
            for s in [ATT, STR, DEF, HP] {
                f.p[0].gain(s, 500_000.0);
            }
            assert_eq!(f.p[0].fixed == came, held);
        }
    }

    /// The move head's tiles (DuelMacro.destination: next to the opponent, each farcast ring, diagonal to it) and
    /// their masks from KernelDrawnGoldenTest's drawn places, a side's fight zone fixed or roaming (a duel seat's: about
    /// where it stands), against the engine's (roam_moves.txt).
    #[test]
    fn the_moves_tiles_are_the_engines() {
        let text = std::fs::read_to_string(format!("{}/tests/golden/roam_moves.txt", env!("CARGO_MANIFEST_DIR"))).unwrap();
        let tile = |t: Option<(i32, i32)>| t.map_or("-".to_string(), |(x, y)| format!("{x},{y}"));
        let mut roamed = 0;
        for (n, line) in text.lines().enumerate() {
            let w: Vec<&str> = line.split_whitespace().collect();
            let v = |k: usize| w[k].parse::<i32>().unwrap();
            let roam = w[0] == "1";
            let mut f = Fight::new(1, 0, [0, 0], Cfg { roam, ..Cfg::default() });
            (f.p[0].x, f.p[0].y, f.p[1].x, f.p[1].y) = (v(1), v(2), v(3), v(4));
            let mut got = vec![tile(f.destination(0, 1, 0))];
            got.extend((1..=6).map(|k| tile(f.destination(0, 3, k))));
            got.push(tile(f.destination(0, 4, 0)));
            assert_eq!(got.join(" "), w[5..].join(" "), "roam_moves.txt line {}: {line}", n + 1);
            // the masks' quick forms say the same
            assert_eq!(f.open4(0, [(0, 1), (1, 0), (0, -1), (-1, 0)]), w[5] != "-", "line {}: move 1's mask", n + 1);
            assert_eq!(f.open4(0, [(1, 1), (1, -1), (-1, -1), (-1, 1)]), w[12] != "-", "line {}: move 4's mask", n + 1);
            for k in 1..=6 {
                assert_eq!(f.ring_open(0, k + 1), w[5 + k as usize] != "-", "line {}: farcast {k}'s mask", n + 1);
            }
            roamed += (roam && cheb((v(1), v(2)), (0, 0)) > RING && w[5] != "-") as usize;
        }
        assert!(roamed > 20, "{roamed} roaming sides out of the fixed zone with a move open");
    }
}
