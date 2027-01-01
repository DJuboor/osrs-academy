//! A player of any loadout against monsters, as the caves' fights hold it (jad.rs, caves.rs, zuk.rs): what it wears and
//! carries (duel::gear's text, parsed once and kept dressed, so an episode's start is a copy), its levels, prayers,
//! clocks and spellbook, and its swing at a monster in every style: any bow, crossbow or thrown weapon with its
//! ammunition and the enchanted bolts' effects, melee with every special, the Barrows sets, the off-hand drygores and
//! the poisoned blades, the barrages and the other books' combat spells with their other targets. Each is the swing
//! handlers' in its order of draws, at an NPC: `r` is RandomFunction.RANDOM, `m` the hit chance's draw.
//!
//! A cave's monster answers as a [Foe]; what a swing, a spell or a curse leaves on it is its [Soft]. The fight keeps the
//! swing's [Shot] until it lands, then asks [bolt] for the shot's effect and does the damage itself.
//!
//! The caves' own kits are loadouts here too ([Loadout::own]: no text given): their fights open the heads the spaces had
//! before loadouts came, and play them alike to the draw.

use crate::data::{data, Item, Spell, ATT, DEF, HP, MAG, PRAY, RNG, STR};
use crate::duel::{self, curses, Build, Slot, P_CURSES, P_DEFLECT_MAGIC, P_DEFLECT_MELEE, P_DEFLECT_MISSILES, P_MAGIC, P_MELEE, P_MISSILES, P_SMITE, P_SOUL_SPLIT, P_TURMOIL};
use crate::formulas::{chance, Rolls, ACCURATE, AGGRESSIVE, CONTROLLED, DEFENSIVE, LONG_RANGE, RANGE_ACCURATE};
use crate::path::{clipped, euclid, Combat, Ground, Walker};
use crate::rng::JavaRandom;
use std::sync::Arc;

pub const BREWS: [i32; 4] = [6685, 6687, 6689, 6691];
/// the restore option's: super restores, then prayer potions
pub const RESTORES: [i32; 8] = [3024, 3026, 3028, 3030, 2434, 139, 141, 143];
/// the boost dose's: ranging, super strength, super attack
pub const BOOSTS: [i32; 12] = [2444, 169, 171, 173, 2440, 157, 159, 161, 2436, 145, 147, 149];
/// the potion head's options 1-6, as duel_macro's: brew, super restore, super attack, super strength, ranging, prayer
pub const POTIONS: [[i32; 4]; 6] = [BREWS, [3024, 3026, 3028, 3030], [2436, 145, 147, 149], [2440, 157, 159, 161], [2444, 169, 171, 173], [2434, 139, 141, 143]];
pub const KARAMBWAN: i32 = 3144;
/// the overhead head's options 1-3 (melee, missiles, magic), and the Deflects they are on the curses
pub const OVERHEADS: [u8; 3] = [P_MELEE, P_MISSILES, P_MAGIC];
const DEFLECTS: [u8; 3] = [P_DEFLECT_MELEE, P_DEFLECT_MISSILES, P_DEFLECT_MAGIC];
/// PrayerType.RIGOR's ordinal: its strength is 23%, not its accuracy's 20%
pub const P_RIGOUR: u8 = 27;
pub const ZCB: i32 = 16012;
pub const BLOWPIPE: i32 = 15703;
const TRIDENT: i32 = 15705;
/// the dragon darts a stage loads a blowpipe with: their ranged strength (ZulrahItems.loadedDart's)
const DART_STRENGTH: i32 = 20;
const STAFF_OF_LIGHT: i32 = 16329;
pub const GRANITE_MAUL: i32 = 4153;
const RECOIL: i32 = 2550;
const DIVINE: i32 = 13740;
/// WeaponInterface.STYLE_RAPID
pub const RAPID: i32 = 5;

/// The loadout heads, after a cave's own: gear (put on set 1-4), item (put on item 1-12), food, karambwan, potion
/// (POTIONS), cast (duel_macro's mage options: 1 ice barrage, 2 blood barrage, 3-15 duel::CASTS) at the slot the attack head
/// names, stance (the weapon's k-th attack style), smite (Smite, or Soul Split on the curses: on, off), venge.
pub const HEADS: [usize; 9] = [5, 13, 2, 2, 7, 16, 5, 3, 2];
pub const NHEADS: usize = HEADS.len();
pub const MASKS: usize = 55;
pub const H_GEAR: usize = 0;
pub const H_ITEM: usize = 1;
pub const H_FOOD: usize = 2;
pub const H_KARAMBWAN: usize = 3;
pub const H_POTION: usize = 4;
pub const H_CAST: usize = 5;
pub const H_STANCE: usize = 6;
pub const H_SMITE: usize = 7;
pub const H_VENGE: usize = 8;

/// The `loadout` entry's columns: 34 of the player now, then 8 a gear set and 3 an item (observe).
pub const COLS: usize = 34 + 4 * 8 + 12 * 3 + 5;

/// WeaponInterface.WeaponInterfaces: each interface's attack styles (style, bonus type) as its combat tab lists them.
const STANCES: [(i32, &[(i32, i32)]); 21] = [(92, &[(0, 2), (1, 2), (3, 2)]), (90, &[(0, 2), (1, 2), (3, 2)]), (75, &[(0, 1), (1, 1), (1, 2), (3, 1)]), (85, &[(0, 2), (1, 2), (3, 2)]),
    (83, &[(0, 0), (1, 0), (1, 2), (3, 0)]), (89, &[(0, 0), (1, 0), (1, 1), (3, 0)]), (81, &[(0, 1), (1, 1), (2, 0), (3, 1)]), (82, &[(0, 1), (1, 1), (1, 2), (3, 1)]),
    (88, &[(0, 2), (1, 2), (2, 0), (3, 2)]), (78, &[(0, 1), (1, 1), (2, 0), (3, 1)]), (76, &[(0, 2), (1, 2), (3, 2)]), (93, &[(0, 1), (2, 1), (3, 1)]), (91, &[(4, 4), (5, 4), (6, 4)]),
    (87, &[(2, 0), (2, 1), (2, 2), (3, 0)]), (84, &[(2, 0), (1, 1), (3, 0)]), (77, &[(4, 4), (5, 4), (6, 4)]), (79, &[(4, 4), (5, 4), (6, 4)]), (473, &[(4, 4), (5, 4), (6, 4)]),
    (80, &[(4, 4), (1, 2)]), (474, &[(1, 1), (4, 4)]), (86, &[(0, 1), (1, 0), (1, 2), (3, 1)])];

fn it(id: i32) -> &'static Item {
    data().item(id)
}
/// The items whose line here has no weight or weapon interface beside it (item_configs.json's: id, weight, interface).
const BARE: [(i32, f64, i32); 5] = [(BLOWPIPE, 0.5, 91), (11716, 3.0, 87), (1540, 5.4, 92), (11718, 0.5, 92), (0, 0.0, 92)];
fn weight(id: i32) -> f64 {
    BARE.iter().find(|x| x.0 == id).map_or_else(|| it(id).weight, |x| x.1)
}
fn iface(id: i32) -> i32 {
    BARE.iter().find(|x| x.0 == id).map_or_else(|| it(id).iface, |x| x.2)
}
/// The style a weapon fights in: 0 melee, 1 ranged, 2 magic (a staff's spells).
fn kind(id: i32) -> usize {
    let w = it(id);
    if id == TRIDENT || w.kind == 2 { 2 } else if w.slot == 3 && w.bonus0 == 4 { 1 } else { 0 }
}
fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
/// Skills.updateLevel(skill, amount, maximum).
fn update(level: &mut i32, amount: i32, maximum: i32) {
    if amount > 0 && *level > maximum {
        return;
    }
    let l = *level + amount;
    *level = if l < 0 { 0 } else if (amount < 0 && l < maximum) || (amount > 0 && l > maximum) { maximum } else { l };
}

// ---- a loadout ----

/// A loadout a fight starts in, worked out once: its build, the player dressed in it, what its sets and prayers fix.
#[derive(Clone, Debug)]
pub struct Loadout {
    pub build: Build,
    /// a cave's own kit (no text given): the loadout heads stay shut, as before there were any
    pub own: bool,
    /// the player as the fixture leaves it
    pub start: Player,
    /// its boost prayers by the style they boost: melee, ranged, magic
    pub boosts: [[u8; 2]; 3],
    /// the gear set it fights in by style, the first whose weapon is of it (melee, ranged, magic; -1 none)
    pub style_set: [i8; 3],
    /// it carries runes a combat spell takes
    pub casts: bool,
    /// each gear set's and item's columns that never move (observe)
    fixed: [f32; COLS],
}

impl Loadout {
    /// A loadout from its text (duel::gear's Build::text); None for text that is none, or that names a piece the item table
    /// has not. Its Barrows pieces are as their first use leaves them ("100", as good as new): a piece that changed id in the
    /// fight would leave its set.
    pub fn parse(text: &str) -> Option<Loadout> {
        let mut build = duel::gear::parse(text)?;
        let worn = (0..build.nsets).flat_map(|k| build.set(k).iter().copied()).chain(build.items.iter().copied().filter(|&x| x != 0)).chain(build.quiver().map(|q| q.0));
        for id in worn {
            if it(id).id != id || it(id).slot < 0 {
                return None;
            }
        }
        if build.stats[HP] < 1 {
            return None;
        }
        for id in build.sets.iter_mut().flatten().chain(&mut build.items).filter(|id| **id != 0 && it(**id).wears_to != 0) {
            *id = it(*id).wears_to;
        }
        Some(Loadout::new(build, false))
    }

    /// A cave's own kit: `worn` by slot (the quiver with its count), `pack` in its order, at 99s with `boost` its prayer.
    pub fn fixed(worn: &[i32; 14], quiver: i32, pack: &[(i32, usize)], boost: u8) -> Loadout {
        let mut sets = [[0; 12]; 4];
        for (k, id) in worn[..13].iter().copied().filter(|&id| id > 0).enumerate() {
            sets[0][k] = id;
        }
        let build = Build { name: duel::gear::DRAWN, stats: [99; 7], sets, nsets: 1, items: [0; 12], food: 385, foods: 0, combo: KARAMBWAN, combos: 0, pots: [0; 6], npots: 6, boosts: [boost, 0], nboosts: 1,
            eagle: false, mystic: false, smite: false, ammo: true, runes: false, ancient: false, tier_down: false, lunar: false, curses: false, quiver: (worn[13], quiver), more_runes: [(0, 0); 10] };
        let mut lo = Loadout::new(build, true);
        lo.start.inv = [Slot::default(); 28];
        let mut s = 0;
        for &(id, n) in pack {
            for _ in 0..n {
                lo.start.inv[s] = Slot { id, n: 1 };
                s += 1;
            }
        }
        lo
    }

    fn new(build: Build, own: bool) -> Loadout {
        let mut p = Player::bare(build.stats);
        (p.curses, p.ancient, p.lunar) = (build.curses, build.ancient, build.lunar);
        for &id in build.set(0) {
            p.equip[it(id).slot as usize] = Slot { id, n: 1 };
        }
        if let Some((id, n)) = build.quiver().filter(|q| q.1 > 0) {
            p.equip[it(id).slot as usize] = Slot { id, n };
        }
        // the fixture's pack: the other sets' pieces and the items, the potions, the runes, then the food
        let mut carried: Vec<i32> = Vec::new();
        for id in (1..build.nsets).flat_map(|k| build.set(k).iter().copied()).chain(build.items.iter().copied().filter(|&x| x != 0)) {
            if !build.set(0).contains(&id) && !carried.contains(&id) {
                carried.push(id);
            }
        }
        for id in carried {
            p.add(id, 1, None);
        }
        // the pots field's kinds: super attack, super strength, prayer, ranging, brew, super restore
        for (k, of) in [2usize, 3, 5, 4, 0, 1].into_iter().enumerate() {
            p.add(POTIONS[of][0], build.pots[k], None);
        }
        if build.runes {
            for (id, n) in [(560, 120), (565, 80), (555, 120), (566, 10)] {
                p.add(id, n, None);
            }
        }
        if build.lunar {
            for (id, n) in duel::LUNAR_RUNES {
                p.add(id, n, None);
            }
        }
        for &(id, n) in build.more_runes.iter().filter(|r| r.1 > 0) {
            p.add(id, n, None);
        }
        p.add(build.food, build.foods, None);
        p.add(build.combo, build.combos, None);
        p.worn_changed(true);
        p.tab(p.weapon());
        p.set_xp();
        let mut lo = Loadout { own, casts: !build.lunar && (build.runes || build.more_runes[0].1 > 0), boosts: [[0; 2]; 3], style_set: [-1; 3], fixed: [0.0; COLS], start: p, build };
        lo.prayers();
        lo.columns();
        lo
    }

    /// Its boost prayers by style: the ones it names, by what each boosts; then its book's Eagle Eye and Mystic Might (Leech
    /// Ranged and Leech Magic) where it names no better.
    fn prayers(&mut self) {
        let mut n = [0usize; 3];
        let bd = self.build;
        let mut put = |style: usize, p: u8| {
            if n[style] < 2 {
                self.boosts[style][n[style]] = p;
                n[style] += 1;
            }
        };
        for &p in &bd.boosts[..bd.nboosts] {
            let on = |s: usize| data().prayers[p as usize].bonuses.iter().any(|x| x.0 == s) || match s {
                RNG => p == duel::P_LEECH_RANGED || p == duel::P_SAP_RANGER,
                MAG => p == duel::P_LEECH_MAGIC || p == duel::P_SAP_MAGE,
                _ => false,
            };
            put(if on(RNG) { 1 } else if on(MAG) { 2 } else { 0 }, p);
        }
        if bd.eagle && n[1] == 0 {
            self.boosts[1][0] = bd.eagle_prayer();
        }
        if bd.mystic && n[2] == 0 {
            self.boosts[2][0] = bd.mystic_prayer();
        }
    }

    fn weapon(&self, k: usize) -> i32 {
        self.build.set(k).iter().copied().find(|&id| it(id).slot == 3).unwrap_or(0)
    }

    /// The columns of its sets and items that never move, and the set it fights in by style.
    fn columns(&mut self) {
        for k in 0..self.build.nsets {
            let w = self.weapon(k);
            let kind = kind(w);
            if w > 0 && self.style_set[kind] < 0 {
                self.style_set[kind] = k as i8;
            }
            let c = &mut self.fixed[34 + 8 * k..34 + 8 * (k + 1)];
            c[0] = 1.0;
            if w > 0 {
                c[2 + kind] = 1.0;
                c[5] = it(w).speed as f32 / 8.0;
                c[6] = duel::macro_cost(w).max(0) as f32 / 100.0;
            }
            c[7] = self.build.set(k).iter().map(|&id| it(id).bonus[5..=9].iter().sum::<i32>()).sum::<i32>() as f32 / 500.0;
        }
        for (k, &id) in self.build.items.iter().enumerate().filter(|x| *x.1 != 0) {
            let c = &mut self.fixed[66 + 3 * k..66 + 3 * (k + 1)];
            (c[0], c[2]) = (1.0, duel::macro_cost(id).max(0) as f32 / 100.0);
        }
    }
}

/// The loadouts a batch's fights draw from at each episode, parsed once: one of its brackets, then one of that bracket's.
#[derive(Clone, Debug)]
pub struct Deck {
    all: Arc<Vec<Arc<Loadout>>>,
    /// where each bracket ends in `all`
    ends: Arc<Vec<usize>>,
}

impl Deck {
    /// Loadout texts, one a line, a blank line between brackets; the first that is none by its place over them all.
    pub fn parse(text: &str) -> Result<Deck, usize> {
        let (mut all, mut ends) = (Vec::new(), Vec::new());
        for bracket in text.split("\n\n") {
            for l in bracket.lines() {
                all.push(Arc::new(Loadout::parse(l.trim()).ok_or(all.len())?));
            }
            if ends.last().map_or(0, |&e| e) == all.len() {
                return Err(all.len()); // a bracket with none
            }
            ends.push(all.len());
        }
        Ok(Deck { all: Arc::new(all), ends: Arc::new(ends) })
    }
    pub fn len(&self) -> usize {
        self.all.len()
    }
    /// One of them, by its place over every bracket.
    pub fn draw(&self, r: &mut JavaRandom) -> (i32, Arc<Loadout>) {
        let b = if self.ends.len() > 1 { r.next_int(self.ends.len() as i32) as usize } else { 0 };
        let from = if b > 0 { self.ends[b - 1] } else { 0 };
        let at = from + r.next_int((self.ends[b] - from) as i32) as usize;
        (at as i32, self.all[at].clone())
    }
}

// ---- the player ----

/// The player, as the engine holds what these fights reach of it.
#[derive(Clone, Copy, Debug)]
pub struct Player {
    pub fixed: [i32; 7],
    pub dynamic: [i32; 7],
    pub hp: i32,
    pub prayer_points: f64,
    pub equip: [Slot; 14],
    pub inv: [Slot; 28],
    pub bonus: [i32; 15],
    /// the attack style (WeaponInterface's) and its bonus type, the weapon's attack speed
    pub style: i32,
    pub bonus_type: i32,
    pub speed: i32,
    pub prayers: [u8; 8],
    pub nprayers: usize,
    pub prayer_ticks: i32,
    pub next_eat: i32,
    pub next_consume: i32,
    pub next_drink: i32,
    pub w: Walker,
    pub c: Combat,
    /// what its pulse manager runs: 0 nothing, 1 its combat pulse, 2 a walk
    pub current: u8,
    pub walk_on: bool,
    pub walk_gen: u32,
    pub walk_to: (i32, i32),
    pub walk_interact: Option<(i32, i32)>,
    pub walk_truncated: bool,
    pub stall_at: Option<(i32, i32)>,
    pub stall: i32,
    pub restore: i32,
    pub spec_restore: i32,
    pub spec_energy: i32,
    pub spec_on: bool,
    /// run toggled, and its energy
    pub run: bool,
    pub run_energy: f64,
    pub lock_until: i32,
    /// Settings.attackStyleIndex: the slot the last combat tab opened at
    pub tab_slot: usize,
    /// CombatPulse.style: the style its fight measures its reach by; a cast's stays until a swing fails or a weapon changes
    pub pulse_style: i32,
    /// WalkingQueue.getRunDir: its last step was two tiles
    pub ran: bool,
    pub dead: bool,
    /// a spell clicked at its victim, waiting for its swing ([spell]'s numbering; -1 none), the spell clock, a binding
    /// spell's wait
    pub spell: i32,
    pub magic_delay: i32,
    pub bind_delay: i32,
    pub xp: [f64; 7],
    /// the armour set its last swing went out in (data's Barrows sets; 6 the berserker necklace's), -1 none
    pub set: i8,
    pub curses: bool,
    pub ancient: bool,
    pub lunar: bool,
    /// Vengeance on, the tick it can be cast again, the ring of recoil's charges left
    pub venged: bool,
    pub venge_at: i32,
    pub recoil: i32,
    /// the tick Power of Light ends, Excalibur's heal over time (0 none, 1 registered, 2 running; its next run; what is left)
    pub sol_until: i32,
    pub hot: (u8, i32, i32),
    /// the tick Vesta's spear's Spear Wall ends; whether the swing just made was the rune claws' special, a tick slower
    pub wall_until: i32,
    pub slow: bool,
    /// its leeches' boosts in whole percent by skill, and its victim's Attack, Strength and Defence (Turmoil's)
    pub cboost: [i8; 7],
    pub foe: [i32; 3],
    /// the tile a monster on its way to it was last waited for on, and for how many looks (close_in)
    pub waited: (Option<(i32, i32)>, i32),
    /// its pack or gear has changed since `held` was made of them ([Loadout::refresh])
    pub stale: bool,
    pub held: Held,
}

/// What a player's pack and gear come to, made again when they change: the masks and rows read it each tick.
#[derive(Clone, Copy, Debug, Default)]
pub struct Held {
    /// each gear set's pieces still to put on (-1: one is neither worn nor held)
    sets: [i8; 4],
    /// the items worn and the items held, a bit each
    worn: u16,
    items: u16,
    food: i32,
    combo: i32,
    /// each potion head kind's doses
    doses: [i32; 6],
    /// each rune's count by [rune], the staff in hand's as many as it likes
    purse: [i32; 14],
}

/// A rune's place in a purse: 554-566, then the astral rune.
fn rune(id: i32) -> usize {
    if id == 9075 { 13 } else { (id - 554) as usize }
}
fn is_rune(id: i32) -> bool {
    (554..=566).contains(&id) || id == 9075
}

pub(crate) fn dose_count(inv: &[Slot; 28], ids: &[i32]) -> i32 {
    inv.iter().filter(|s| s.n > 0).map(|s| ids.iter().position(|&x| x == s.id).map_or(0, |k| 4 - (k as i32) % 4)).sum()
}

/// Skills.getExperienceByLevel: the experience level k + 1 starts at (the world's curve, its divisor 7).
fn xp_table() -> &'static [i32; 100] {
    static T: std::sync::OnceLock<[i32; 100]> = std::sync::OnceLock::new();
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

/// A spell by the cast head's numbering (duel's): the barrages and ice blitz, then the bots' and the arms' spells.
pub fn spell(k: i32) -> &'static Spell {
    if k < 3 { &data().spells[k as usize] } else { &data().casts[k as usize - 3] }
}
/// The spells cast option `k` (1-15) tries, in its order.
fn spells_of(k: usize) -> &'static [i32] {
    match k {
        1 => &[0],
        2 => &[1],
        _ => duel::CASTS[k - 3],
    }
}

impl Player {
    pub fn bare(stats: [i32; 7]) -> Player {
        Player { fixed: stats, dynamic: stats, hp: stats[HP], prayer_points: stats[PRAY] as f64, equip: [Slot::default(); 14], inv: [Slot::default(); 28], bonus: [0; 15], style: 0, bonus_type: 2, speed: 4,
            prayers: [0; 8], nprayers: 0, prayer_ticks: 0, next_eat: 0, next_consume: 0, next_drink: 0, w: Walker::new(32, 32), c: Combat::default(), current: 0, walk_on: false, walk_gen: 0, walk_to: (0, 0),
            walk_interact: None, walk_truncated: false, stall_at: None, stall: 0, restore: 0, spec_restore: 0, spec_energy: 100, spec_on: false, run: false, run_energy: 100.0, lock_until: 0, tab_slot: 0, pulse_style: 0, ran: false, dead: false,
            spell: -1, magic_delay: 0, bind_delay: 0, xp: [0.0; 7], set: -1, curses: false, ancient: false, lunar: false, venged: false, venge_at: -1, recoil: 40, sol_until: 0, hot: (0, 0, 0), wall_until: 0, slow: false,
            cboost: [0; 7], foe: [0; 3], waited: (None, 0), stale: true, held: Held::default() }
    }
    pub fn weapon(&self) -> i32 {
        if self.equip[3].n > 0 { self.equip[3].id } else { 0 }
    }
    fn on(&self, slot: usize, ids: &[i32]) -> bool {
        self.equip[slot].n > 0 && ids.contains(&self.equip[slot].id)
    }
    pub fn worn(&self) -> [i32; 14] {
        std::array::from_fn(|s| if self.equip[s].n > 0 { self.equip[s].id } else { 0 })
    }
    pub fn wears(&self, id: i32) -> bool {
        let s = it(id).slot;
        s >= 0 && self.on(s as usize, &[id])
    }
    /// EquipmentContainer's listener: the worn bonuses (a dragonfire shield's charged defences with them), and with the
    /// weapon its speed and the special bar off (its attack style: tab).
    pub fn worn_changed(&mut self, weapon: bool) {
        self.stale = true;
        self.bonus = [0; 15];
        for s in self.equip.iter().filter(|s| s.n > 0) {
            for k in 0..15 {
                self.bonus[k] += it(s.id).bonus[k];
            }
            if s.id == 11283 {
                for k in [5, 6, 7, 9, 10] {
                    self.bonus[k] += 50;
                }
            }
        }
        if weapon {
            let w = self.equip[3];
            let d = it(w.id);
            self.speed = if w.n > 0 { d.speed } else { 4 };
            self.spec_on = false;
        }
    }
    /// WeaponInterface.open on a weapon's combat tab (0: bare hands): the attack style of the kind in hand where the tab has
    /// one (ensureStyleIndex), else the one at the slot the last tab left.
    fn tab(&mut self, weapon: i32) {
        let st = stances(weapon);
        let Some(last) = st.len().checked_sub(1) else { return };
        let same = |k: &(i32, i32)| k.0 == self.style;
        if self.tab_slot > last || !same(&st[self.tab_slot]) {
            self.tab_slot = st.iter().rposition(same).unwrap_or(self.tab_slot.min(last));
        }
        (self.style, self.bonus_type) = st[self.tab_slot];
        self.pulse_style = self.cstyle();
    }
    pub fn rolls(&self) -> Rolls<'_> {
        Rolls { dynamic: self.dynamic, fixed: self.fixed, bonus: self.bonus, style: self.style, bonus_type: self.bonus_type, prayers: &self.prayers[..self.nprayers], dharok: 0, void_range: false, curse: self.curse() }
    }
    pub fn piped(&self) -> bool {
        self.weapon() == BLOWPIPE
    }
    pub fn longrange(&self) -> bool {
        self.style == LONG_RANGE
    }
    /// The style its next swing goes out in: 0 melee, 1 ranged, 2 magic (a spell clicked).
    pub fn cstyle(&self) -> i32 {
        if self.spell >= 0 { 2 } else if self.bonus_type == 4 { 1 } else if self.bonus_type == 3 { 2 } else { 0 }
    }
    /// A protection prayer is on also while its Deflect is (the curses protect as the prayers do).
    pub fn praying(&self, pr: u8) -> bool {
        let on = |q: u8| self.prayers[..self.nprayers].contains(&q);
        on(pr) || self.curses && OVERHEADS.iter().position(|&o| o == pr).is_some_and(|k| on(DEFLECTS[k]))
    }
    /// The prayer the open book has for a standard one: a Deflect for an overhead.
    pub fn in_book(&self, pr: u8) -> u8 {
        if !self.curses { return pr; }
        OVERHEADS.iter().position(|&o| o == pr).map_or(if pr == P_SMITE { P_SOUL_SPLIT } else { pr }, |k| DEFLECTS[k])
    }
    pub fn prays(&self, pr: u8) -> bool {
        self.fixed[PRAY] >= data().prayers[pr as usize].level && self.fixed[DEF] >= data().prayers[pr as usize].def_req
    }
    /// Prayer.toggle: the book's click, with what it puts off.
    pub fn toggle(&mut self, pr: u8) {
        let d = &data().prayers[pr as usize];
        if !(self.prayer_points > 0.0) || self.fixed[PRAY] < d.level || self.fixed[DEF] < d.def_req || (pr >= P_CURSES) != self.curses {
            return;
        }
        let leech = |q: u8| match q { duel::P_LEECH_ATTACK => ATT, duel::P_LEECH_RANGED => RNG, duel::P_LEECH_MAGIC => MAG, duel::P_LEECH_DEFENCE => DEF, duel::P_LEECH_STRENGTH => STR, _ => HP };
        if let Some(k) = self.prayers[..self.nprayers].iter().position(|&q| q == pr) {
            self.prayers.copy_within(k + 1..self.nprayers, k);
            self.nprayers -= 1;
            self.cboost[leech(pr)] = 0;
            return;
        }
        let melee = |s: usize| s == STR || s == ATT;
        let other = |s: usize| s == MAG || s == RNG;
        let mut keep = [0u8; 8];
        let mut n = 0;
        for &q in &self.prayers[..self.nprayers] {
            let e = &data().prayers[q as usize];
            let clash = if pr >= P_CURSES { curses::conflicts(q, pr) } else {
                e.restriction == d.restriction || (e.second >= 0 && e.second == d.second)
                    || e.bonuses.iter().any(|&(bb, _)| d.bonuses.iter().any(|&(dd, _)| dd == bb || (melee(bb) && other(dd)) || (other(bb) && melee(dd))))
            };
            if clash {
                self.cboost[leech(q)] = 0;
            } else if n < 7 {
                keep[n] = q;
                n += 1;
            }
        }
        keep[n] = pr;
        self.prayers = keep;
        self.nprayers = n + 1;
    }

    // ---- the pack ----

    pub(crate) fn first_of(&self, ids: &[i32]) -> Option<(usize, i32)> {
        ids.iter().find_map(|&id| self.inv.iter().position(|s| s.n > 0 && s.id == id).map(|k| (k, id)))
    }
    /// A drink's slot and id: of the first kind carried (`ids` four a kind, 4 doses to 1), its emptiest potion, as players do.
    pub(crate) fn sip(&self, ids: &[i32]) -> Option<(usize, i32)> {
        ids.chunks(4).find_map(|kind| kind.iter().rev().find_map(|&id| self.first_of(&[id])))
    }
    pub fn has(&self, id: i32) -> bool {
        self.inv.iter().any(|s| s.n > 0 && s.id == id)
    }
    pub fn count(&self, id: i32) -> i32 {
        self.inv.iter().filter(|s| s.n > 0 && s.id == id).map(|s| s.n).sum()
    }
    /// Container.add: a stack joins its own, anything else takes the first free slots.
    fn add(&mut self, id: i32, n: i32, prefer: Option<usize>) {
        if n < 1 {
            return;
        }
        self.stale = true;
        if it(id).stackable || is_rune(id) {
            let at = self.inv.iter().position(|s| s.id == id && s.n > 0);
            let free = prefer.filter(|&s| self.inv[s].n == 0).or_else(|| self.inv.iter().position(|s| s.n == 0));
            if let Some(s) = at.or(free) {
                self.inv[s] = Slot { id, n: n + if at.is_some() { self.inv[s].n } else { 0 } };
            }
            return;
        }
        for k in 0..n {
            let free = prefer.filter(|&s| k == 0 && self.inv[s].n == 0).or_else(|| self.inv.iter().position(|s| s.n == 0));
            if let Some(s) = free {
                self.inv[s] = Slot { id, n: 1 };
            }
        }
    }
    fn spend(&mut self, id: i32, n: i32) {
        self.stale = true;
        if let Some(s) = self.inv.iter().position(|s| s.id == id && s.n > 0) {
            self.inv[s] = if self.inv[s].n > n { Slot { id, n: self.inv[s].n - n } } else { Slot::default() };
        }
    }
    pub fn can_drink(&self, tick: i32) -> bool {
        self.next_consume < tick && self.next_drink < tick
    }
    pub fn can_eat(&self, tick: i32) -> bool {
        self.next_consume < tick && self.next_eat < tick
    }
    /// EquipmentContainer.add from the inventory (the Wield or Wear click on `slot`): what comes off goes to the slot.
    pub fn wield(&mut self, slot: usize, id: i32) {
        if self.inv[slot].id != id || self.inv[slot].n == 0 {
            return;
        }
        let d = it(id);
        if d.slot < 0 || (0..7).any(|k| self.fixed[k] < d.req[k]) {
            return;
        }
        let es = d.slot as usize;
        let mut off = [0usize; 2];
        let mut n = 0;
        if self.equip[es].n > 0 {
            off[n] = es;
            n += 1;
        }
        if d.two_handed && self.equip[5].n > 0 {
            off[n] = 5;
            n += 1;
        } else if es == 5 && self.equip[3].n > 0 && it(self.equip[3].id).two_handed {
            off[n] = 3;
            n += 1;
        }
        let held = self.inv[slot];
        self.inv[slot] = Slot::default();
        if self.inv.iter().filter(|s| s.n == 0).count() < n {
            self.inv[slot] = held; // no room for what comes off
            return;
        }
        let mut weapon = es == 3;
        for &s in &off[..n] {
            if s == 3 {
                self.tab(0); // it comes off before the next goes on
            }
            let old = self.equip[s];
            self.equip[s] = Slot::default();
            self.add(old.id, old.n, Some(slot));
            weapon |= s == 3;
        }
        self.equip[es] = if d.stackable { held } else { Slot { id, n: 1 } };
        if es == 3 {
            self.tab(id);
        }
        self.worn_changed(weapon);
    }
    /// ConsumableListener: the Eat or Drink click on `slot`.
    pub fn consume(&mut self, slot: usize, id: i32, r: &mut JavaRandom, tick: i32) {
        let max = self.fixed[HP];
        let mut fed = 0;
        self.stale = true;
        match id {
            KARAMBWAN => {
                if self.next_consume < tick {
                    (fed, self.inv[slot]) = (18, Slot::default());
                    self.heal(18);
                    (self.next_consume, self.next_eat) = (tick + 2, tick + 2);
                    self.c.next_attack = self.c.next_attack.max(tick) + 3;
                }
            }
            385 | 333 | 379 | 373 => {
                if self.can_eat(tick) {
                    (fed, self.inv[slot]) = (duel::gear::heal(id), Slot::default());
                    self.heal(fed);
                    self.next_eat = tick + 2;
                    self.c.next_attack = self.c.next_attack.max(tick) + 3;
                }
            }
            _ => {
                if !self.can_drink(tick) {
                    return;
                }
                let Some((kind, dose)) = POTIONS.iter().enumerate().find_map(|(k, ids)| ids.iter().position(|&x| x == id).map(|d| (k, d))) else { return };
                if self.inv[slot].id == id {
                    self.inv[slot] = if dose < 3 { Slot { id: POTIONS[kind][dose + 1], n: 1 } } else { Slot::default() }; // the empty vial smashed (VialSmash)
                }
                let st = self.fixed;
                let boost = |p: &mut Player, s: usize, base: f64, bonus: f64| {
                    let delta = (base + bonus * st[s] as f64) as i32;
                    update(&mut p.dynamic[s], delta, if delta >= 0 { st[s] + delta } else { 0 });
                };
                match kind {
                    0 => {
                        let amount = ((max as f64 * 0.15).floor() as i32).min(((1.0 + 0.15) * max as f64 - self.hp as f64) as i32);
                        self.hp += 2 + amount;
                        for s in [ATT, STR, MAG, RNG] {
                            boost(self, s, 0.0, -0.10);
                        }
                        boost(self, DEF, 2.0, 0.2);
                    }
                    1 => {
                        for s in [ATT, DEF, STR, RNG, PRAY, MAG] {
                            let bb = (8.0 + st[s] as f64 * 0.25) as i32;
                            if self.dynamic[s] < st[s] {
                                update(&mut self.dynamic[s], bb, st[s]);
                            }
                            if s == PRAY {
                                self.prayer_points = (self.prayer_points + bb as f64).max(0.0).min(st[s] as f64);
                            }
                        }
                    }
                    2 => boost(self, ATT, 5.0, 0.15),
                    3 => boost(self, STR, 5.0, 0.15),
                    4 => boost(self, RNG, 4.0, 0.1),
                    _ => self.prayer_points = (self.prayer_points + (7.0 + st[PRAY] as f64 * 0.25).floor()).min(st[PRAY] as f64),
                }
                self.next_drink = tick + 1;
            }
        }
        // food heals a tenth more with the Hitpoints cape or a Max cape worn, the fraction a chance of one more
        if fed > 0 && self.on(1, &HP_CAPES) {
            let bonus = fed as f64 * 0.1;
            let extra = bonus as i32 + (r.next_double() < bonus % 1.0) as i32;
            if extra > 0 && self.hp < max {
                self.hp = (self.hp + extra).min(max);
            }
        }
    }
    /// Skills.heal: never lowers hitpoints over the maximum.
    pub fn heal(&mut self, n: i32) {
        let max = self.fixed[HP];
        self.hp = if self.hp + n > max { max.max(self.hp) } else { self.hp + n };
    }

    // ---- its pulses ----

    pub fn stop_combat(&mut self) {
        self.c.running = false;
        self.c.victim = -1;
        self.spell = -1;
    }
    pub fn clear_pulse(&mut self) {
        match self.current {
            1 if self.c.running => self.stop_combat(),
            2 => self.walk_on = false,
            _ => {}
        }
        self.current = 0;
    }
    /// MovementPulse.checkAllowMovement for its attack on a monster that stands at `at`, on its way to the player in its own
    /// fight: it is waited for, unless (`close_in`) it has stood there three looks running, stuck behind another.
    pub fn waits(&mut self, at: (i32, i32), close_in: bool) -> bool {
        if !close_in {
            return true;
        }
        self.waited = if self.waited.0 == Some(at) { (Some(at), self.waited.1 + 1) } else { (Some(at), 0) };
        self.waited.1 < 3
    }
    pub fn attacking(&self) -> bool {
        self.c.victim >= 0 && self.c.running
    }
    pub fn locked(&self, tick: i32) -> bool {
        self.lock_until > tick
    }
    /// Settings.updateWeight: the inventory's weighing pieces, then what it wears but the ring and the quiver.
    fn weight(&self) -> f64 {
        let mut w = 0.0;
        for s in self.inv.iter().filter(|s| s.n > 0) {
            if weight(s.id) > 0.0 {
                w += weight(s.id);
            }
        }
        for s in self.equip[..11].iter().filter(|s| s.n > 0) {
            w += weight(s.id);
        }
        w
    }
    /// WalkingQueue.updateRunEnergy: a run's second step drains by the weight carried, any other tick restores at 99 Agility.
    pub fn energy(&mut self, running: bool) {
        if !running && self.run_energy >= 100.0 {
            return;
        }
        let drain = if running {
            let w = self.weight();
            let mut rate = 0.55;
            if w > 0.0 {
                rate *= 1.0 + w / 100.0;
            }
            rate
        } else {
            -(100.0 / ((175 - 99) as f64 / 0.6))
        };
        self.run_energy = (self.run_energy - drain).clamp(0.0, 100.0);
    }
    /// Player.tick past its step: SkillRestore (its stats a level toward their own, a hitpoint, special energy), Excalibur's
    /// heal, its prayers' drain.
    pub fn tick(&mut self, tick: i32) {
        let old = self.restore;
        self.restore += 1;
        if old >= 100 {
            for s in [ATT, DEF, STR, RNG, MAG] {
                self.dynamic[s] += (self.fixed[s] - self.dynamic[s]).signum();
            }
            if self.hp < self.fixed[HP] { // a fallen player too (the engine shows 1 hitpoint at its death)
                let n = if self.on(9, &[11133]) { 2 } else { 1 } * if self.on(1, &HP_CAPES) { 2 } else { 1 };
                self.hp = (self.hp + n).min(self.fixed[HP]);
            }
            self.restore = 0;
        }
        let old = self.spec_restore;
        self.spec_restore += 1;
        if old >= 50 {
            self.spec_energy = (self.spec_energy + 10).min(100);
            self.spec_restore = 0;
        }
        if self.hot.0 == 2 && self.hot.1 <= tick {
            let d = self.hot.2.min(4);
            self.heal(d);
            self.hot = if self.hot.2 > d { (2, tick + 3, self.hot.2 - d) } else { (0, 0, 0) };
        } else if self.hot.0 == 1 {
            self.hot = (2, self.hot.1 + tick, self.hot.2);
        }
        if self.nprayers > 0 { self.prayer_ticks += 1 } else { self.prayer_ticks = 0 }
        if self.prayer_ticks > 0 && self.prayer_ticks % 2 == 0 {
            if self.prayer_points == 0.0 {
                self.nprayers = 0;
                self.cboost = [0; 7];
                return;
            }
            let bonus = ((1.0f32 / 30.0f32) * self.bonus[12] as f32) as f64;
            let mut amount = 0.0;
            for &q in &self.prayers[..self.nprayers] {
                amount += 0.6 / (data().prayers[q as usize].drain as f64 * (1.0 + bonus));
            }
            self.prayer_points = (self.prayer_points - amount).max(0.0);
        }
    }

    // ---- its rolls ----

    /// AncientCurses.skillBonus by skill: Turmoil's (its victim's levels counted no higher than its own), its leeches'.
    fn curse(&self) -> [f64; 7] {
        let mut out = [0.0; 7];
        if !self.curses {
            return out;
        }
        let turmoil = self.praying(P_TURMOIL);
        for s in [ATT, DEF, STR, RNG, MAG] {
            let mut v = 0.0;
            if let (true, Some((base, share, k))) = (turmoil, match s { ATT => Some((0.15, 0.15, 0)), STR => Some((0.23, 0.10, 1)), DEF => Some((0.15, 0.15, 2)), _ => None }) {
                let own = self.fixed[s].max(1);
                v = base + share * self.foe[k].min(own) as f64 / own as f64;
            }
            out[s] = v + self.cboost[s] as f64 / 100.0;
        }
        out
    }
    fn prayed(&self, skill: usize) -> f64 {
        self.rolls().prayer(skill)
    }
    /// Player.isWearingVoid with the style's helm.
    fn void(&self, helm: i32) -> bool {
        self.on(0, &[helm]) && self.on(7, &[8840]) && self.on(4, &[8839, 10611]) && self.on(9, &[8842])
    }
    /// The armour set a swing of `style` goes out in (the handlers' getArmourSet): the Barrows sets by data's numbers, 6 the
    /// berserker necklace with an obsidian weapon.
    fn wears_set(&self, style: i32) -> i8 {
        let w = self.weapon();
        if w == 0 {
            return -1;
        }
        let set = it(w).set;
        let fits = match style { 2 => set == 0, 1 => set == 3, _ => matches!(set, 1 | 2 | 4 | 5) };
        if fits && [0usize, 4, 7].iter().all(|&s| self.equip[s].n > 0 && it(self.equip[s].id).set == set) {
            return set as i8;
        }
        if style == 0 && self.on(2, &[11128]) && [6523, 6525, 6527, 6528].contains(&w) { 6 } else { -1 }
    }
    /// calculateAccuracy by the style's handler.
    pub fn accuracy(&self, style: i32) -> i32 {
        let skill = match style { 1 => RNG, 2 => MAG, _ => ATT };
        let l = self.dynamic[skill] as f64;
        let mut e = (l + self.prayed(skill) * l).floor();
        e += match (style, self.style) { (0, ACCURATE) | (1, RANGE_ACCURATE) => 3.0, (0, CONTROLLED) => 1.0, _ => 0.0 };
        e += 8.0;
        match style {
            0 if self.void(11665) => e *= 1.0 + 0.1,
            1 if self.void(11664) => e *= 1.1,
            2 if self.void(11663) => e *= 1.45,
            _ => {}
        }
        let bonus = if style == 2 { 3 } else { self.bonus_type as usize };
        (e.floor() * (self.bonus[bonus] + 64) as f64) as i32
    }
    /// MeleeSwingHandler.calculateHit.
    pub fn melee_max(&self, modifier: f64) -> i32 {
        let l = self.dynamic[STR] as f64;
        let mut e = (l + self.prayed(STR) * l).floor();
        e += match self.style { AGGRESSIVE => 3.0, CONTROLLED => 1.0, _ => 0.0 };
        e += 8.0;
        if self.set == 1 {
            e *= crate::formulas::dharok(self.fixed[HP] - self.hp, self.fixed[HP]);
        } else {
            let mut mult = 1.0;
            if self.void(11665) {
                mult += 0.1;
            }
            if self.set == 6 {
                mult += 0.2;
            }
            e *= mult;
        }
        let e = e.floor() * (self.bonus[11] + 64) as f64;
        ((0.5 + e / 640.0).floor() * modifier) as i32
    }
    /// RangeSwingHandler.calculateHit (a thrown weapon's leaves the quiver's strength out, the blowpipe's its darts' in its
    /// place). `pierce`: a diamond bolt's shot, which a drained Ranged level does not weaken; `bare`: no prayer in it.
    pub fn ranged_max(&self, modifier: f64, pierce: bool, bare: bool) -> i32 {
        let mut l = self.dynamic[RNG] as f64;
        if pierce && (self.fixed[RNG] as f64) > l {
            l = self.fixed[RNG] as f64;
        }
        let bonus = if bare { 0.0 } else if self.praying(P_RIGOUR) { 0.23 } else { self.prayed(RNG) };
        let mut e = (l + bonus * l).floor();
        if self.style == RANGE_ACCURATE {
            e += 3.0;
        }
        e += 8.0;
        if self.void(11664) {
            e *= 1.1;
        }
        let mut strength = self.bonus[14];
        if (self.piped() || it(self.weapon()).ammo_slot == 3) && self.equip[13].n > 0 {
            strength -= it(self.equip[13].id).bonus[14];
        }
        if self.piped() {
            strength += DART_STRENGTH;
        }
        ((0.5 + e.floor() * (strength + 64) as f64 / 640.0).floor() * modifier) as i32
    }
    /// The most an ordinary swing of `style` hits for now (a shot with the quiver worn; a spell's, `sp`).
    pub fn most(&self, style: i32, sp: Option<&Spell>) -> i32 {
        match style {
            0 => self.melee_max(1.0),
            1 => self.ranged_max(1.0, false, false) * if it(self.weapon()).wtype == 2 { 2 } else { 1 },
            _ if self.weapon() == TRIDENT && sp.is_none() => self.dynamic[MAG] / 3 - 2,
            _ => sp.map_or(0, |s| if self.weapon() == STAFF_OF_LIGHT { s.base + (s.base as f64 * 0.15) as i32 } else { s.base }),
        }
    }
    /// The swing handlers' distance: none for melee, else its reach in tiles past the halves of both sizes.
    pub fn reach(&self) -> i32 {
        self.reach_in(self.cstyle())
    }
    /// How far its combat pulse attacks from (Player.getSwingHandler): by the pulse's own style, a toxic weapon's by itself.
    pub fn swing_reach(&self) -> i32 {
        self.reach_in(if self.swings_by_style() { self.pulse_style } else { self.cstyle() })
    }
    /// Whether its pulse's style says how it swings (a toxic weapon says by itself).
    pub fn swings_by_style(&self) -> bool {
        !matches!(self.weapon(), BLOWPIPE | TRIDENT)
    }
    fn reach_in(&self, style: i32) -> i32 {
        let w = it(self.weapon());
        match style {
            0 => 0,
            2 => 10,
            _ if matches!(w.wtype, 2 | 4) => 10,
            _ => 7 - if iface(w.id) == 91 { 2 } else { 0 } + if self.longrange() { 2 } else { 0 } + (w.id == ZCB) as i32,
        }
    }
    /// The attack speed its next swing is followed by, before the world's dial.
    pub fn pace(&self, magic: bool) -> i32 {
        if magic { 5 } else { self.speed - (self.style == RAPID) as i32 }
    }

    // ---- its spells ----

    fn staff_for(&self, rune: i32) -> bool {
        let w = self.weapon();
        w > 0 && data().staves.iter().any(|(r, staves)| *r == rune && staves.contains(&w))
    }
    fn purse(&self) -> [i32; 14] {
        let mut c = [0; 14];
        for s in self.inv.iter().filter(|s| s.n > 0 && is_rune(s.id)) {
            c[rune(s.id)] += s.n;
        }
        for (r, _) in data().staves.iter().filter(|(r, staves)| is_rune(*r) && staves.contains(&self.weapon())) {
            c[rune(*r)] = 1_000_000;
        }
        c
    }
    /// CombatSpell.cast's and MagicSpell.castSpell's asks but the distance: the spell clock, the book, the level, the runes.
    fn can_cast(&self, k: i32, purse: &[i32; 14], tick: i32) -> bool {
        let sp = spell(k);
        self.magic_delay <= tick && sp.ancient == self.ancient && !self.lunar && self.dynamic[MAG] >= sp.level && !(sp.bind > 0 && self.bind_delay > tick) && casts(sp, purse) > 0
    }
    /// The spell cast option `k` (1-15) would send now: the first of its spells that can go out.
    pub fn cast_of(&self, k: usize, tick: i32) -> Option<i32> {
        let purse = self.purse();
        spells_of(k).iter().copied().find(|&s| self.can_cast(s, &purse, tick))
    }
    /// Whether Vengeance would go out now.
    pub fn can_venge(&self, tick: i32) -> bool {
        self.lunar && self.magic_delay <= tick && self.venge_at <= tick && self.dynamic[MAG] >= 94 && VENGE.iter().all(|&(id, n)| self.count(id) >= n)
    }
    pub fn venge(&mut self, tick: i32, xp: f64) {
        for (id, n) in VENGE {
            self.spend(id, n);
        }
        (self.venge_at, self.venged, self.magic_delay) = (tick + duel::VENGE_DELAY, true, tick + 3);
        self.gain(MAG, 112.0 * xp);
    }

    // ---- its experience ----

    pub fn set_xp(&mut self) {
        for s in 0..7 {
            self.xp[s] = xp_table()[(self.fixed[s] - 1).max(0) as usize] as f64;
        }
    }
    /// Skills.addExperience: a hit's experience, and the levels it brings.
    fn gain(&mut self, skill: usize, xp: f64) {
        if xp <= 0.0 || self.fixed[skill] >= 99 {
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
    /// CombatSwingHandler.addExperience: Hitpoints and the attack style's skill by the damage (a spell's own beside it).
    fn learn(&mut self, total: i32, cast: Option<&Spell>, rate: f64) {
        let hit = total.max(0) as f64;
        if let Some(sp) = cast {
            self.gain(MAG, sp.xp * rate);
            if hit >= 1.0 {
                self.gain(HP, hit * 1.33 * rate);
                self.gain(MAG, hit * 4.0 * rate);
            }
            return;
        }
        self.gain(HP, hit * 1.33 * rate);
        match self.style {
            ACCURATE => self.gain(ATT, hit * 4.0 * rate),
            AGGRESSIVE => self.gain(STR, hit * 4.0 * rate),
            DEFENSIVE => self.gain(DEF, hit * 4.0 * rate),
            CONTROLLED => {
                for s in [ATT, STR, DEF] {
                    self.gain(s, hit * 4.0 / 3.0 * rate);
                }
            }
            LONG_RANGE => {
                self.gain(RNG, hit * 2.0 * rate);
                self.gain(DEF, hit * 2.0 * rate);
            }
            _ => self.gain(RNG, hit * 4.0 * rate),
        }
    }

    // ---- hits at it ----

    /// Its worn gear's and prayers' part of a monster's hit as it goes out (Entity.getFormattedHit, then
    /// CombatSwingHandler's: the overhead, Power of Light, the Elysian and Divine shields), capped at its hitpoints; and
    /// what a Deflect sends back.
    pub fn formatted(&mut self, hit: i32, style: i32, r: &mut JavaRandom, tick: i32) -> (i32, i32) {
        let mut back = 0;
        let mut h = hit;
        if self.praying(OVERHEADS[style as usize]) {
            back = self.deflected(hit, style, r);
            h = 0;
        }
        if self.sol_until > tick {
            if self.weapon() != STAFF_OF_LIGHT {
                self.sol_until = 0;
            } else if style == 0 {
                h /= 2;
            }
        }
        if style == 0 && self.wall_until > tick {
            h = 0;
        }
        h = crate::formulas::elysian(r, if self.equip[5].n > 0 { self.equip[5].id } else { 0 }, h);
        if self.on(5, &[DIVINE]) {
            let drain = h as f64 * 0.15;
            if self.prayer_points > drain && drain > 0.0 {
                h = (h - (h as f64 * 0.30) as i32).max(0);
                self.prayer_points = (self.prayer_points - drain.max(1.0)).max(0.0);
            }
        }
        (h.min(self.hp), back)
    }
    /// AncientCurses.deflect: with the style's Deflect on, four times in ten a tenth of the hit goes back.
    fn deflected(&self, hit: i32, style: i32, r: &mut JavaRandom) -> i32 {
        if !self.prayers[..self.nprayers].contains(&DEFLECTS[style as usize]) || r.random(100) >= curses::DEFLECT_PERCENT { 0 } else { hit / 10 }
    }
    /// Player.onImpact on a hit of `est` that landed: what Vengeance, then the ring of recoil deal back (0: nothing); then
    /// its armour's wear.
    pub fn struck(&mut self, est: i32, r: &mut JavaRandom) -> [i32; 2] {
        let mut back = [0; 2];
        if est > 0 {
            if self.venged {
                self.venged = false;
                back[0] = (est as f64 * 0.75) as i32;
            }
            if self.on(12, &[RECOIL]) {
                let mut d = (est as f64 * 0.1).ceil() as i32;
                if d >= self.recoil {
                    d = self.recoil;
                    self.equip[12] = Slot::default();
                    self.worn_changed(false);
                    self.recoil = 40;
                } else {
                    self.recoil -= d;
                }
                back[1] = d;
            }
        }
        // EquipmentDegrader.checkArmourDegrades: a new Barrows piece is worn down, the tier-90 pieces draw their wear
        let mut any = false;
        for s in (0..=12).filter(|&s| s != 3) {
            let e = self.equip[s];
            if e.n > 0 && it(e.id).wears_to != 0 {
                self.equip[s] = Slot { id: it(e.id).wears_to, n: 1 };
                any = true;
            }
        }
        if any {
            self.worn_changed(false);
        }
        crate::formulas::wear_armour(r, self.worn());
        back
    }
}

/// How many casts of `sp` a purse pays for.
fn casts(sp: &Spell, purse: &[i32; 14]) -> i32 {
    sp.runes.iter().map(|&(id, n)| purse[rune(id)] / n.max(1)).min().unwrap_or(0)
}

const HP_CAPES: [i32; 12] = [9768, 9769, 14663, 14692, 14694, 14696, 14698, 14690, 14717, 14719, 14721, 14723];
/// What keeps four shots in five: Ava's devices, the Ranging cape and the Max capes.
const KEEPERS: [i32; 14] = [10498, 10499, 9756, 9757, 14663, 14692, 14694, 14696, 14698, 14690, 14717, 14719, 14721, 14723];
/// Vengeance's runes a cast
const VENGE: [(i32, i32); 3] = [(9075, 4), (560, 2), (557, 10)];

// ---- a monster as a loadout fights it ----

/// What a player's swings, spells and curses leave on a monster, and what they read of it past its table.
#[derive(Clone, Copy, Debug, Default)]
pub struct Soft {
    /// its levels now, by ATT..MAG
    pub lv: [i32; 7],
    /// when it entered the chunk it stands in, by the fight's count (RegionChunk.npcs' order: a barrage's other targets)
    pub seq: u32,
    /// whether the player was the last to hurt it (ImpactHandler.lastHurtBy)
    pub hurt: bool,
    /// something below runs, or a level is off its own
    pub live: bool,
    /// Frozen and its immunity: 0 none, 1 registered this tick, 2 running; the tick each ends
    pub frozen: (u8, i32),
    pub immune: (u8, i32),
    /// the tick a binding spell's hold or a shove's stun ends
    pub bound: i32,
    /// poison (state, its next hit's tick, its severity) and venom (state, its next hit's tick, its damage)
    pub poison: (u8, i32, i32),
    pub venom: (u8, i32, i32),
    /// a javelin's bleed (state, its next hit's tick, what is left)
    pub bleed: (u8, i32, i32),
    /// the curses' drains on it, in whole percent (curses::DRAINS)
    pub cdrain: [i8; curses::NDRAINS],
}

impl Soft {
    pub fn new(id: i32) -> Soft {
        Soft { lv: data().npc(id).levels, ..Soft::default() }
    }
    /// Whether it takes a step this tick.
    pub fn walks(&self, tick: i32) -> bool {
        !self.live || self.frozen.0 == 0 && self.bound <= tick
    }
    pub fn drain(&mut self, skill: usize, amount: i32) {
        self.lv[skill] = (self.lv[skill] - amount).max(0);
        self.live = true;
    }
    fn freeze(&mut self, ticks: i32) {
        if self.frozen.0 == 0 && self.immune.0 == 0 {
            (self.frozen, self.live) = ((1, ticks), true);
        }
    }
    /// ContentAPI.applyPoison: the worse of two runs.
    fn envenom(&mut self, severity: i32) {
        if self.poison.0 == 0 {
            (self.poison, self.live) = ((1, 0, severity), true);
        } else if self.poison.2 <= severity {
            self.poison.2 = severity;
        }
    }
    /// Its timers (TimerManager.processTimers, after its restore): a level toward its own at a restore, a freeze's end and
    /// the immunity after it, then what poison, venom and a bleed take of it, each a hit of its own (0: none).
    pub fn tick(&mut self, own: &[i32; 7], restored: bool, tick: i32) -> [i32; 3] {
        if !self.live {
            return [0; 3];
        }
        if restored {
            for s in [ATT, DEF, STR, RNG, MAG] {
                self.lv[s] += (own[s] - self.lv[s]).signum();
            }
        }
        if self.frozen.0 == 2 && self.frozen.1 <= tick {
            (self.frozen, self.immune) = ((0, 0), (1, 7));
        } else if self.immune.0 == 2 && self.immune.1 <= tick {
            self.immune = (0, 0);
        }
        let mut out = [0; 3];
        if self.poison.0 == 2 && self.poison.1 <= tick {
            out[0] = (self.poison.2 + 4) / 5;
            self.poison = if self.poison.2 > 1 { (2, tick + 30, self.poison.2 - 1) } else { (0, 0, 0) };
        }
        if self.venom.0 == 2 && self.venom.1 <= tick {
            out[1] = self.venom.2;
            self.venom = (2, tick + 30, (self.venom.2 + 2).min(20));
        }
        if self.bleed.0 == 2 && self.bleed.1 <= tick {
            out[2] = self.bleed.2.min(5);
            self.bleed = if self.bleed.2 > 5 { (2, tick + 3, self.bleed.2 - 5) } else { (0, 0, 0) };
        }
        let start = |t: &mut (u8, i32)| if t.0 == 1 { *t = (2, t.1 + tick) };
        start(&mut self.frozen);
        start(&mut self.immune);
        for (t, every) in [(&mut self.poison, 30), (&mut self.venom, 30), (&mut self.bleed, 3)] {
            if t.0 == 1 {
                (t.0, t.1) = (2, tick + every);
            }
        }
        self.live = self.frozen.0 | self.immune.0 | self.poison.0 | self.venom.0 | self.bleed.0 != 0 || self.bound > tick || self.lv != *own || self.cdrain.iter().any(|&d| d != 0);
        out
    }
}

/// A cave's monster, as a swing at it reads it.
pub trait Foe {
    fn key(&self) -> i32;
    fn id(&self) -> i32;
    fn size(&self) -> i32;
    fn at(&self) -> (i32, i32);
    fn hp(&self) -> i32;
    /// standing, and a target a player may take
    fn up(&self) -> bool;
    /// in a fight of its own
    fn fighting(&self) -> bool;
    fn soft(&self) -> &Soft;
    fn soft_mut(&mut self) -> &mut Soft;
    /// whether poison and venom take on it
    fn poisons(&self) -> bool;
    /// calculateDefence against a player's swing of `style` in attack bonus `kind`
    fn defence(&self, style: i32, kind: i32) -> i32 {
        let (n, s) = (data().npc(self.id()), self.soft());
        if style == 2 { (s.lv[MAG] + 9) * (n.bonus[8] + 64) } else { (s.lv[DEF] + 9) * (n.bonus[kind as usize + 5] + 64) }
    }
}

/// What a swing reads of its fight.
pub struct Around<'a> {
    pub tick: i32,
    pub ground: &'a Ground,
    /// the world's bolt_effects, rune_saving and experience dials
    pub bolt_effects: f64,
    pub rune_saving: f64,
    pub xp: f64,
}

/// One monster a swing hits: its first hit (-1 none: a splash) and a second with it (-1 none).
#[derive(Clone, Copy, Debug)]
pub struct Strike {
    pub key: i32,
    pub est: i32,
    pub second: i32,
}

/// A swing on its way: whom it hits for what, and what it does as it lands.
#[derive(Clone, Copy, Debug)]
pub struct Shot {
    pub live: bool,
    pub to: [Strike; 15],
    pub n: u8,
    /// the ticks to its landing, and the style its state carries (a Tz-Kek answers a melee one)
    pub delay: i32,
    pub style: i32,
    /// a second hit lands a tick after the first (an arrow's, an off-hand's), unless `snap`: from two tiles or nearer with it
    pub later: bool,
    pub snap: bool,
    /// its two hits are states of their own, the second magic's (the Saradomin sword's)
    pub split: bool,
    /// the enchanted bolt's effect it carries ([bolt]; -1 none), certain with Evoke
    pub bolt: i8,
    pub evoke: bool,
    /// the ancient godsword's mark: it bursts 8 ticks on
    pub mark: bool,
    /// a granite maul's special, which lands with its swing
    pub now: bool,
    /// the ammunition as the swing found it (useAmmo spends from that, however often it is asked)
    from: Slot,
}

impl Default for Shot {
    fn default() -> Self {
        Shot { live: false, to: [Strike { key: -1, est: -1, second: -1 }; 15], n: 0, delay: 1, style: 0, later: false, snap: false, split: false, bolt: -1, evoke: false, mark: false, now: false, from: Slot::default() }
    }
}

impl Shot {
    fn one(style: i32, key: i32, est: i32, delay: i32) -> Shot {
        let mut s = Shot { live: true, n: 1, style, delay, ..Shot::default() };
        s.to[0] = Strike { key, est, second: -1 };
        s
    }
    fn push(&mut self, key: i32, est: i32) {
        self.to[self.n as usize] = Strike { key, est, second: -1 };
        self.n += 1;
    }
    /// Everything it would deal as it stands.
    pub fn total(&self) -> i32 {
        self.to[..self.n as usize].iter().map(|s| s.est.max(0) + s.second.max(0)).sum()
    }
}

/// The specials whose handler swings on the bar's click (CombatTabInterface.instantSpec).
pub fn instant(weapon: i32) -> bool {
    matches!(weapon, GRANITE_MAUL | 35 | 14632 | 1377 | STAFF_OF_LIGHT)
}

/// The specials that need no target (Excalibur's Sanctuary, Rampage, Power of Light): the bar off, the energy drained, the
/// effect; nothing is hit.
pub fn selfish(p: &mut Player, tick: i32) {
    p.spec_on = false;
    if p.spec_energy < 100 {
        return;
    }
    p.spec_energy -= 100;
    let st = p.fixed;
    match p.weapon() {
        35 => update(&mut p.dynamic[DEF], 8, st[DEF] + 8),
        14632 => {
            p.hot = (1, 3, 20);
            update(&mut p.dynamic[DEF], (st[DEF] as f64 * 0.15) as i32, (st[DEF] as f64 * 1.15) as i32);
        }
        1377 => {
            let mut boost = 0;
            for s in [ATT, DEF, RNG, MAG] {
                let drain = (p.dynamic[s] as f64 * 0.1) as i32;
                boost += drain;
                update(&mut p.dynamic[s], -drain, 0);
            }
            let boost = 10 + boost / 4;
            let top = (st[STR] + boost).max(p.dynamic[STR]);
            update(&mut p.dynamic[STR], boost, top);
        }
        _ => p.sol_until = tick + 100,
    }
}

/// Every standing monster but `k` in the square of `d` tiles about `at`, as RegionManager.getLocalEntities finds them:
/// chunk by chunk, west to east, then south to north, each chunk's in the order they came into it.
fn near<F: Foe>(foes: &[F], k: usize, at: (i32, i32), d: i32) -> Vec<usize> {
    let mut v: Vec<usize> = (0..foes.len()).filter(|&j| j != k && foes[j].up() && (foes[j].at().0 - at.0).abs() <= d && (foes[j].at().1 - at.1).abs() <= d).collect();
    v.sort_by_key(|&j| (foes[j].at().0.div_euclid(8), foes[j].at().1.div_euclid(8), foes[j].soft().seq));
    v
}

/// RangeSwingHandler.useAmmo: `amount` from the slot as the swing found it (`q`), unless Ava's device keeps it; a roll says
/// whether it drops where the target stands.
fn use_ammo(p: &mut Player, weapon: i32, r: &mut JavaRandom, g: &Ground, at: Option<(i32, i32)>, q: Slot, amount: i32) {
    let w = it(weapon);
    if w.wtype == 4 {
        return;
    }
    let mut rate = 1.0;
    if p.on(1, &KEEPERS) && !matches!(w.id, 10033 | 10034) && !p.on(13, &[4740]) {
        if r.random(100) < 80 {
            if !(p.equip[4].n > 0 && matches!(it(p.equip[4].id).model, 301 | 306 | 3379)) {
                return;
            }
        } else {
            rate = 0.33;
        }
    }
    let left = q.n - amount;
    let thrown = w.ammo_slot == 3;
    p.equip[if thrown { 3 } else { 13 }] = if left > 0 { Slot { id: q.id, n: left } } else { Slot::default() };
    if thrown {
        if left > 0 { p.spec_on = false } else { p.tab(0); p.worn_changed(true) }
    }
    if at.is_some_and(|at| g.clip(at.0, at.1) & 0x200000 == 0) && w.drop_ammo {
        let rate = (5.0 * (1.0 + p.dynamic[RNG] as f64 * 0.01) * rate) as i32;
        if rate >= 1 {
            r.next_int(rate);
        }
    }
}

/// CombatPulse.swing: the player's swing at `foes[k]`: the special with the bar on and one of the style's handler's in hand,
/// the spell clicked, else the weapon's own. None when nothing goes out (no ammunition, runes or energy, or a special with
/// no target); what it spent and drained is spent.
pub fn swing<F: Foe>(p: &mut Player, foes: &mut [F], k: usize, r: &mut JavaRandom, m: &mut JavaRandom, cx: &Around) -> Option<Shot> {
    let style = if p.spell < 0 && p.swings_by_style() { p.pulse_style } else { p.cstyle() };
    p.foe = [foes[k].soft().lv[ATT], foes[k].soft().lv[STR], foes[k].soft().lv[DEF]];
    p.set = p.wears_set(style);
    let weapon = p.weapon();
    let (key, at) = (foes[k].key(), foes[k].at());
    let dist = euclid(p.w.at(), at);
    let mut shot;
    let mut cast = None;
    if style == 2 {
        if p.spell < 0 {
            if weapon != TRIDENT {
                return None;
            }
            // the trident's own spell: magic's accuracy, up to a third of the level less 2
            let max = p.dynamic[MAG] / 3 - 2;
            let est = if m.next_double() < chance(p.accuracy(2), foes[k].defence(2, 3), 1.0) { r.random(max + 1).min(foes[k].hp()) } else { -1 };
            shot = Shot::one(2, key, est, 2 + (dist / 3.0) as i32);
            if est > 0 && r.random(4) == 0 {
                venom(&mut foes[k]);
            }
        } else {
            let sp = spell(p.spell);
            shot = cast_at(p, foes, k, sp, r, m, cx)?;
            cast = Some(sp);
        }
    } else if style == 1 {
        shot = shoot(p, foes, k, r, m, cx)?;
    } else {
        shot = strike(p, foes, k, r, m, cx)?;
    }
    let own_spell = style == 2 && cast.is_none();
    if style != 2 {
        // adjustBattleState, each state's: a hit capped at what its monster has left, a poisoned blade's or arrow's roll,
        // the weapon's wear, the curses; after which a freeze's
        let poison = if style == 1 { let q = it(if it(weapon).ammo_slot == 3 { weapon } else { p.equip[13].id }).ammo_poison; if q > 8 { q } else { 0 } } else { it(weapon).poison.max(0) };
        for j in 0..shot.n as usize {
            let Some(f) = foes.iter().position(|f| f.key() == shot.to[j].key) else { continue };
            let (st, hp) = (&mut shot.to[j], foes[f].hp());
            if st.est > 0 && poison > 0 && !p.piped() && r.random(10) < 4 && foes[f].poisons() {
                foes[f].soft_mut().envenom(poison);
            }
            st.est = st.est.min(hp);
            st.second = st.second.min(hp);
            let s = p.equip[3];
            if s.n > 0 && it(s.id).wears_to != 0 {
                p.equip[3] = Slot { id: it(s.id).wears_to, n: 1 };
                p.worn_changed(true); // the same combat tab: its style stays
            }
            let worn = p.worn();
            crate::formulas::wear_weapons(r, worn[3], worn[5]);
            let hit = st.est.max(0) + st.second.max(0);
            cursed(p, &mut foes[f], hit, r);
        }
        if shot.split {
            cursed(p, &mut foes[k], 0, r); // its own state after its two
        }
    } else if own_spell {
        cursed(p, &mut foes[k], shot.to[0].est.max(0), r);
    }
    if own_spell {
        p.gain(MAG, shot.to[0].est.max(0) as f64 * 2.0 * cx.xp);
        p.gain(HP, shot.to[0].est.max(0) as f64 * 1.33 * cx.xp);
    } else if shot.split {
        p.learn(shot.to[0].est, None, cx.xp);
        p.gain(MAG, shot.to[1].est as f64 * 2.0 * cx.xp);
        p.gain(HP, shot.to[1].est as f64 * 1.33 * cx.xp);
    } else {
        p.learn(shot.total(), cast, cx.xp);
    }
    if style == 1 && shot.from.n > 0 && !matches!(weapon, 10033 | 10034) {
        use_ammo(p, weapon, r, cx.ground, Some(at), shot.from, if it(weapon).wtype == 2 && shot.from.n > 1 { 2 } else { 1 });
        if shot.snap {
            let left = p.equip[13]; // its second arrow, by a roll of its own
            use_ammo(p, weapon, r, cx.ground, Some(at), left, 1);
        }
    } else if p.piped() {
        if p.on(1, &[10498, 10499]) {
            r.random(5); // ZulrahItems.fireBlowpipe: Ava's keeps the dart four in five, a scale a draw
        }
        r.random(3);
    }
    // the set's effect: Guthan's heals by the hit, Ahrim's saps Strength, Karil's and Torag's roll for nothing here
    let est = if style == 2 && cast.is_some() { 0 } else { shot.to[0].est };
    match p.set {
        2 => if r.random(100) < 25 { p.heal(est.max(0)) },
        0 => if r.random(100) < 25 { foes[k].soft_mut().drain(STR, 5) },
        3 | 4 => if est > 0 { r.random(100); },
        _ => {}
    }
    Some(shot)
}

/// AncientCurses.onHit at a monster: Soul Split's heal, each sap's and leech's one chance in four.
fn cursed<F: Foe>(p: &mut Player, foe: &mut F, hit: i32, r: &mut JavaRandom) {
    if !p.curses || p.nprayers == 0 {
        return;
    }
    if p.prayers[..p.nprayers].contains(&P_SOUL_SPLIT) && hit / 5 > 0 {
        p.heal(hit / 5);
    }
    let own = data().npc(foe.id()).levels;
    for j in 0..p.nprayers {
        let t = p.prayers[j];
        let (sap, leech) = ((duel::P_SAP_WARRIOR..=duel::P_SAP_SPIRIT).contains(&t), (duel::P_LEECH_ATTACK..=duel::P_LEECH_SPECIAL).contains(&t));
        if !sap && !leech || r.random(curses::CHANCE) != 0 {
            continue;
        }
        let s = foe.soft_mut();
        for (d, &(q, skill)) in curses::DRAINS.iter().enumerate().filter(|x| x.1 .0 == t) {
            debug_assert_eq!(q, t);
            s.cdrain[d] = if s.cdrain[d] > 0 { (s.cdrain[d] + 1).min(if leech { 25 } else { 20 }) } else { 10 };
            s.live = true;
            // a monster's level drops to the total drained, and restores as any drain does
            let drained = curses::DRAINS.iter().zip(s.cdrain).filter(|(x, _)| x.1 == skill).map(|(_, v)| v as i32).sum::<i32>().min(90);
            let floor = own[skill] * (100 - drained) / 100;
            if s.lv[skill] > floor {
                s.lv[skill] = floor;
            }
            if leech {
                p.cboost[skill] = if p.cboost[skill] == 0 { 5 } else { (p.cboost[skill] + 1).min(10) };
            }
        }
    }
}

fn venom<F: Foe>(foe: &mut F) {
    if foe.poisons() && foe.soft().venom.0 == 0 {
        let s = foe.soft_mut();
        (s.poison, s.venom, s.live) = ((0, 0, 0), (1, 0, 6), true);
    }
}

/// MagicSwingHandler.swing: the level and runes asked again and the runes taken (the rune_saving dial's draw first), its
/// targets (a burst's or barrage's up to eight more in the 3x3 about its own), each its own accuracy and hit, its effect.
fn cast_at<F: Foe>(p: &mut Player, foes: &mut [F], k: usize, sp: &Spell, r: &mut JavaRandom, m: &mut JavaRandom, cx: &Around) -> Option<Shot> {
    if p.dynamic[MAG] < sp.level || casts(sp, &p.purse()) < 1 || (sp.bind > 0 && p.bind_delay > cx.tick) {
        p.spell = -1;
        return None;
    }
    if !(r.next_double() < cx.rune_saving) {
        for &(id, n) in &sp.runes {
            if !p.staff_for(id) {
                p.spend(id, n);
            }
        }
    }
    let mut to = vec![k];
    if sp.ancient && matches!(sp.kind, 6 | 8) {
        to.extend(near(foes, k, foes[k].at(), 1).into_iter().take(8));
    }
    let acc = p.accuracy(2);
    let mut shot = Shot { live: true, style: 2, delay: 2 + (euclid(p.w.at(), foes[k].at()) * 0.5).ceil() as i32 + (sp.kind == 7) as i32, ..Shot::default() };
    for &f in &to {
        let est = if m.next_double() < chance(acc, foes[f].defence(2, 3), 1.0) { r.random(crate::formulas::magic_max(sp.base)) } else { -1 };
        shot.push(foes[f].key(), est);
    }
    p.spell = -1;
    p.stop_combat();
    for (j, &f) in to.iter().enumerate() {
        let st = &mut shot.to[j];
        if st.est > 0 {
            if p.weapon() == STAFF_OF_LIGHT {
                st.est += (st.est as f64 * 0.15) as i32;
            }
            st.est = st.est.min(foes[f].hp());
        }
        cursed(p, &mut foes[f], st.est.max(0), r);
        if st.est < 0 {
            continue;
        }
        if sp.blood {
            p.heal(st.est / 4);
        } else if sp.ice {
            foes[f].soft_mut().freeze((sp.kind - 4) * 8);
        } else if sp.bind > 0 {
            let s = foes[f].soft_mut();
            (s.bound, s.live) = (s.bound.max(cx.tick + sp.bind), true);
            p.bind_delay = cx.tick + sp.bind + 2;
            if sp.no_hit {
                st.est = -2;
            }
        }
    }
    Some(shot)
}

fn lands<F: Foe>(p: &Player, foe: &F, style: i32, m: &mut JavaRandom, accuracy: f64, defence: f64) -> bool {
    lands_on(p, foe, style, p.bonus_type, m, accuracy, defence)
}

/// [lands], rolled against the `kind` of defence (a melee special's own: MeleeSwingHandler.defenceStyle).
fn lands_on<F: Foe>(p: &Player, foe: &F, style: i32, kind: i32, m: &mut JavaRandom, accuracy: f64, defence: f64) -> bool {
    let (a, d) = (p.accuracy(style) as f64 * accuracy * 1.0, foe.defence(style, kind) as f64 * defence);
    m.next_double() < if a > d { 1.0 - (d + 2.0) / (2.0 * (a + 1.0)) } else { a / (2.0 * (d + 1.0)) }
}

/// Backstab's and Snipe's drain: the hit off a Defence nothing has lowered yet.
fn lower<F: Foe>(foe: &mut F, hit: i32) {
    if foe.soft().lv[DEF] >= data().npc(foe.id()).levels[DEF] {
        foe.soft_mut().drain(DEF, hit);
    }
}

/// A ranged swing: RangeSwingHandler's (a dark bow's two arrows, a diamond bolt's pierce), the blowpipe's, a chinchompa's at
/// all within a tile of its target, or the weapon's special.
fn shoot<F: Foe>(p: &mut Player, foes: &mut [F], k: usize, r: &mut JavaRandom, m: &mut JavaRandom, cx: &Around) -> Option<Shot> {
    let w = it(p.weapon());
    let (key, at) = (foes[k].key(), foes[k].at());
    let dist = euclid(p.w.at(), at);
    let shot_delay = 1 + (dist * 0.3).ceil() as i32;
    if p.piped() {
        let est = if lands(p, &foes[k], 1, m, 1.0, 1.0) { r.random(p.ranged_max(1.0, false, false) + 1) } else { 0 };
        let est = est.min(foes[k].hp());
        if est > 0 && r.random(4) == 0 {
            venom(&mut foes[k]);
        }
        return Some(Shot::one(1, key, est, shot_delay));
    }
    let q = p.equip[if w.ammo_slot == 3 { 3 } else { 13 }];
    let double = w.wtype == 2 && q.n > 1;
    if w.wtype != 4 && (q.n < if p.spec_on && w.id == 861 { 2 } else { 1 } || !w.ammo.is_empty() && !w.ammo.contains(&q.id)) {
        p.stop_combat();
        p.spec_on = false;
        return None;
    }
    if matches!(w.id, 10033 | 10034) {
        let hit = lands(p, &foes[k], 1, m, 1.0, 1.0);
        let max = p.ranged_max(1.0, false, false);
        let mut shot = Shot { live: true, style: 1, delay: 2 + (dist * 0.3).ceil() as i32, ..Shot::default() };
        for f in std::iter::once(k).chain(near(foes, k, at, 1).into_iter().take(9)) {
            shot.push(foes[f].key(), if hit { r.random(max + 1) } else { 0 });
        }
        use_ammo(p, w.id, r, cx.ground, None, q, 1);
        return Some(shot);
    }
    let ammo = if w.wtype == 4 { it(0) } else { it(q.id) };
    if p.spec_on && duel::macro_cost(w.id) >= 0 {
        p.spec_on = false;
        let cost = duel::macro_cost(w.id);
        if cost > p.spec_energy {
            return None;
        }
        p.spec_energy -= cost;
        // RangeSwingHandler.specialArrowHit
        let arrow = (0.5 + ((p.dynamic[RNG] + 10) * (it(q.id).bonus[14] + 64)) as f64 / 640.0).floor() as i32;
        let mut shot = Shot::one(1, key, 0, shot_delay);
        match w.id {
            // Snapshot: two arrows at once, by the arrow's strength alone
            861 => {
                let mut e = [0; 2];
                for e in e.iter_mut() {
                    *e = if lands(p, &foes[k], 1, m, 10.0 / 7.0, 1.0) { r.random(arrow + 1) } else { 0 };
                }
                shot.to[0] = Strike { key, est: e[0], second: e[1] };
                (shot.later, shot.snap) = (true, true);
            }
            // Descent of Darkness (of Dragons with dragon arrows): each arrow no less than 5 (8)
            11235 | 13405 | 14803..=14806 => {
                let (by, least) = if q.id == 11212 { (1.5, 8) } else { (1.3, 5) };
                let max = p.ranged_max(by, false, false);
                let mut one = |p: &Player| least + if lands(p, &foes[k], 1, m, 1.0, 1.0) { r.random(max - least + 1) } else { 0 };
                let est = one(p);
                shot.to[0] = Strike { key, est, second: if double { one(p) } else { -1 } };
                shot.later = true;
            }
            // Powershot, Soulshot: no accuracy roll, the arrow's strength alone; the Seercull's hit comes off an undrained Magic
            859 | 10284 | 6724 => {
                let seercull = w.id == 6724;
                let est = r.random(arrow + 1);
                if seercull && foes[k].soft().lv[MAG] >= data().npc(foes[k].id()).levels[MAG] {
                    foes[k].soft_mut().drain(MAG, est);
                }
                shot = Shot::one(1, key, est, if seercull { 1 } else { shot_delay });
            }
            // Snipe: certain on one the player was not the last to hurt; the hit comes off a Defence not lowered yet
            8880 => {
                let est = if !foes[k].soft().hurt || lands(p, &foes[k], 1, m, 1.0, 1.0) { r.random(p.ranged_max(1.0, false, false) + 1) } else { 0 };
                lower(&mut foes[k], est);
                shot.to[0].est = est;
            }
            // Phantom Strike: the hit bleeds again, 5 every 3 ticks; Hamstring: a fifth of the most at least
            13879..=13882 => {
                let max = p.ranged_max(1.0, false, false);
                let est = if lands(p, &foes[k], 1, m, 1.0, 1.0) { r.random(max + 1) } else { 0 };
                let s = foes[k].soft_mut();
                (s.bleed, s.live) = ((1, 0, est), true);
                shot.to[0].est = est;
            }
            13883 => {
                shot.to[0].est = if lands(p, &foes[k], 1, m, 1.0, 1.0) { p.ranged_max(0.2, false, false) + r.random(p.ranged_max(1.0, false, false) + 1) } else { 0 };
            }
            // Evoke: twice the accuracy; a diamond bolt pierces for certain, any other's effect is certain on a hit
            ZCB => {
                let mut est = 0;
                if lands(p, &foes[k], 1, m, 2.0, 1.0) {
                    let top = p.ranged_max(1.0, false, false);
                    est = r.random(if ammo.bolt == DIAMOND { (top as f64 * (1.15 * 1.1)) as i32 } else { top } + 1);
                    shot.bolt = if ammo.bolt == DIAMOND { -1 } else { ammo.bolt };
                }
                (shot.to[0].est, shot.evoke) = (est, true);
            }
            // a rune thrownaxe's Chain-hit, a tick slower (its flight on to others is not played here)
            _ => {
                shot.to[0].est = if lands(p, &foes[k], 1, m, 1.0, 1.0) { r.random(arrow + 1) } else { 0 };
                p.slow = true;
            }
        }
        shot.from = if w.wtype == 4 { Slot::default() } else { q };
        return Some(shot);
    }
    // a diamond bolt's pierce (BoltEffect.canFire: 10% at a monster, as if rolled the bolt_effects dial's times)
    let pierce = ammo.bolt == DIAMOND && r.next_double() < fires(DIAMOND, cx.bolt_effects);
    let mut est = 0;
    if pierce || lands(p, &foes[k], 1, m, 1.0, 1.0) {
        let power = if w.id == ZCB { 1.1 } else { 1.0 };
        est = r.random(if pierce { (p.ranged_max(1.0, true, false) as f64 * 1.15 * power) as i32 } else { p.ranged_max(1.0, false, false) } + 1);
    }
    let mut shot = Shot::one(1, key, est.min(foes[k].hp()), shot_delay);
    if double {
        let second = if lands(p, &foes[k], 1, m, 1.0, 1.0) { r.random(p.ranged_max(1.0, false, false) + 1) } else { 0 };
        (shot.to[0].second, shot.later) = (second.min(foes[k].hp() - shot.to[0].est), true);
    }
    shot.bolt = if ammo.bolt == DIAMOND { -1 } else { ammo.bolt };
    shot.from = if w.wtype == 4 { Slot::default() } else { q };
    Some(shot)
}

/// A melee swing: MeleeSwingHandler's, both hands' of a drygore with its off-hand, or the weapon's special.
fn strike<F: Foe>(p: &mut Player, foes: &mut [F], k: usize, r: &mut JavaRandom, m: &mut JavaRandom, cx: &Around) -> Option<Shot> {
    let w = p.weapon();
    let (key, hp) = (foes[k].key(), foes[k].hp());
    let mut shot = Shot::one(0, key, 0, 1);
    let cost = duel::macro_cost(w);
    if p.spec_on && cost >= 0 {
        if matches!(w, 35 | 14632 | 1377 | STAFF_OF_LIGHT) {
            selfish(p, cx.tick);
            return None;
        }
        p.spec_on = false;
        if matches!(w, 1249 | 1263 | 3176 | 5716 | 5730 | 11716 | 14662) && foes[k].size() > 1 {
            return None; // too large to knock back
        }
        if cost > p.spec_energy {
            return None;
        }
        p.spec_energy -= cost;
        // the defence most of them are rolled against whatever the style
        let kind = match w {
            1215 | 1231 | 5680 | 5698 | 13465..=13468 | 1305 | 13475 | 4151 | 4587 | 13477 | 3204 | 11730 => 1,
            11694 | 11696 | 11698 | 11700 | 13450..=13453 | 14484 | 14486 => 1,
            1434 | 13479 | 11061 => 2,
            6746 => 0,
            _ => p.bonus_type,
        };
        // an accuracy and a strength modifier, the plain roll most specials are
        let mut roll = |p: &Player, f: &F, r: &mut JavaRandom, acc: f64, def: f64, top: i32| if lands_on(p, f, 0, kind, m, acc, def) { r.random(top + 1) } else { 0 };
        let one = &mut shot.to[0];
        match w {
            1215 | 1231 | 5680 | 5698 | 13465..=13468 => {
                one.est = roll(p, &foes[k], r, 1.15, 1.0, p.melee_max(1.15));
                one.second = roll(p, &foes[k], r, 1.15, 1.0, p.melee_max(1.15));
            }
            11694 | 13450 => one.est = roll(p, &foes[k], r, 2.0, 1.0, (p.melee_max(1.1) as f64 * 1.25) as i32),
            11696 | 13451 => {
                one.est = roll(p, &foes[k], r, 2.0, 1.0, (p.melee_max(1.1) as f64 * 1.1) as i32);
                let s = foes[k].soft_mut();
                crate::formulas::warstrike(&mut s.lv, one.est);
                s.live = true;
            }
            11698 | 13452 => {
                if lands_on(p, &foes[k], 0, kind, m, 2.0, 1.0) {
                    one.est = r.random(p.melee_max(1.1) + 1);
                    p.heal((one.est / 2).max(10));
                    p.prayer_points = (p.prayer_points + (one.est as f64 * 0.25).max(5.0)).min(p.fixed[PRAY] as f64);
                }
            }
            11700 | 13453 => {
                one.est = roll(p, &foes[k], r, 2.0, 1.0, p.melee_max(1.1));
                if one.est > 0 {
                    foes[k].soft_mut().freeze(33);
                }
            }
            16015 => {
                one.est = roll(p, &foes[k], r, 2.0, 1.0, p.melee_max(1.1));
                shot.mark = one.est > 0;
            }
            14484 | 14486 => {
                // Slice and Dice: four hits, each a state of its own, from the first of four rolls that lands
                let top = p.melee_max(1.0);
                let mut cut = |hi: i32, lo: i32| if lands_on(p, &foes[k], 0, kind, m, 1.0, 1.0) { r.random2(lo, hi + 1) } else { 0 };
                let h = cut(top - 1, top / 2);
                let e = if h > 0 {
                    [h, h / 2, h / 2 / 2, h / 2 / 2 + 1]
                } else {
                    let h = cut(top * 7 / 8, top * 3 / 8);
                    if h > 0 {
                        [0, h, h / 2, h / 2 + 1]
                    } else {
                        let h = cut(top * 3 / 4, top / 4);
                        if h > 0 {
                            [0, 0, h, h + 1]
                        } else {
                            let h = cut(top * 5 / 4, top / 4);
                            if h > 0 { [0, 0, 0, h] } else { let h = r.random(2); [0, 0, h, h] }
                        }
                    }
                };
                shot.to[0].est = e[0];
                for e in &e[1..] {
                    shot.push(key, *e);
                }
            }
            4151 => one.est = roll(p, &foes[k], r, 1.25, 1.0, p.melee_max(1.0)),
            4587 | 13477 => one.est = roll(p, &foes[k], r, 1.25, 1.0, p.melee_max(1.0)),
            1434 | 13479 => one.est = roll(p, &foes[k], r, 1.25, 1.0, p.melee_max(1.5)),
            1305 | 13475 => one.est = roll(p, &foes[k], r, 1.0, 1.0, p.melee_max(1.25)),
            // Impale: its next swing a tick later
            3101 => {
                one.est = roll(p, &foes[k], r, 1.0, 1.0, p.melee_max(1.1));
                p.slow = true;
            }
            // Sweep: a second hit on one wider than a tile
            3204 => {
                one.est = roll(p, &foes[k], r, 1.0, 1.0, p.melee_max(1.1));
                if foes[k].size() > 1 {
                    one.second = roll(p, &foes[k], r, 0.75, 1.0, p.melee_max(1.1));
                }
            }
            13902 | 13904 => {
                if lands_on(p, &foes[k], 0, kind, m, 1.0, 1.0) {
                    let top = p.melee_max(1.0);
                    one.est = top / 4 + r.random(top + 1);
                    let lower = (foes[k].soft().lv[DEF] as f64 * 0.30) as i32;
                    foes[k].soft_mut().drain(DEF, lower);
                }
            }
            13899 | 13901 => {
                if lands_on(p, &foes[k], 0, kind, m, 1.0, 0.25) {
                    one.est = p.melee_max(0.2) + r.random(p.melee_max(1.0) + 1);
                }
            }
            8872 | 8874 | 8876 | 8878 => {
                if !foes[k].soft().hurt || lands_on(p, &foes[k], 0, kind, m, 1.0, 1.0) {
                    one.est = r.random(p.melee_max(1.0) + 1);
                    lower(&mut foes[k], one.est);
                }
            }
            11061 => {
                one.est = roll(p, &foes[k], r, 1.0, 1.0, p.melee_max(1.0));
                // above its Prayer level too, by this hit at most
                p.prayer_points = p.prayer_points.max((p.prayer_points + one.est as f64).min((p.fixed[PRAY] + one.est) as f64));
            }
            1249 | 1263 | 3176 | 5716 | 5730 | 11716 | 14662 => {
                // Shove: no hit; its walk and fight stop, it is stunned for 5 ticks
                one.est = -1;
                let s = foes[k].soft_mut();
                (s.bound, s.live) = (s.bound.max(cx.tick + 5), true);
            }
            6739 => {
                one.est = roll(p, &foes[k], r, 1.0, 1.0, p.melee_max(1.0));
                foes[k].soft_mut().drain(DEF, one.est);
                foes[k].soft_mut().drain(MAG, one.est);
            }
            6746 => {
                if lands_on(p, &foes[k], 0, kind, m, 1.0, 1.0) {
                    one.est = r.random(p.melee_max(1.0) + 1);
                    let own = data().npc(foes[k].id()).levels;
                    for s in [DEF, ATT, STR] {
                        foes[k].soft_mut().drain(s, (own[s] as f64 * 0.05) as i32 + 1);
                    }
                }
            }
            // Saradomin's Lightning: a melee hit and one of 1-16 of magic, each a state of its own
            11730 => {
                let mut bolt = 0;
                if lands_on(p, &foes[k], 0, kind, m, 1.0, 1.0) {
                    one.est = r.random(p.melee_max(1.1) + 1);
                    bolt = 1 + r.random(16);
                }
                shot.push(key, bolt);
                shot.split = true;
            }
            // Disrupt: half to one and a half of the most, never missing, half as much at each of two more within three tiles
            16590 => {
                let top = p.melee_max(1.0);
                let first = top / 2 + r.random(top + 1);
                shot = Shot { n: 0, style: 2, ..shot };
                let mut from = k;
                let mut seen = vec![k];
                for n in 0..3 {
                    shot.push(foes[from].key(), first >> n);
                    let at = foes[from].at();
                    let next = near(foes, from, at, 3).into_iter().filter(|j| !seen.contains(j)).min_by(|&a, &c| euclid(foes[a].at(), at).total_cmp(&euclid(foes[c].at(), at)));
                    let Some(j) = next else { break };
                    seen.push(j);
                    from = j;
                }
            }
            10887 => {
                if lands_on(p, &foes[k], 0, kind, m, 2.0, 1.0) {
                    one.est = r.random(p.melee_max(1.1) + 1);
                    let s = [DEF, ATT, RNG, MAG].into_iter().find(|&s| foes[k].soft().lv[s] > 1).unwrap_or(MAG);
                    foes[k].soft_mut().drain(s, one.est / 10);
                }
            }
            // Powerstab: everyone beside the player with its target; Spear Wall: its target and nine about it, no melee
            // hit hurting its wielder for 8 ticks
            7158 | 13905 | 13907 => {
                let wall = w != 7158;
                let (at, most) = if wall { (foes[k].at(), 9) } else { (p.w.at(), 14) };
                let top = p.melee_max(1.0);
                if wall {
                    p.wall_until = cx.tick + 8;
                }
                shot.n = 0;
                for f in std::iter::once(k).chain(near(foes, k, at, 1).into_iter().take(most)) {
                    let est = if lands_on(p, &foes[f], 0, kind, m, 1.0, 1.0) { r.random(top + 1) } else { 0 };
                    shot.push(foes[f].key(), est);
                }
            }
            GRANITE_MAUL => {
                one.est = roll(p, &foes[k], r, 1.0, 1.0, p.melee_max(1.0));
                shot.now = true;
            }
            _ => one.est = roll(p, &foes[k], r, 1.0, 1.0, p.melee_max(1.0)),
        }
        return Some(shot);
    }
    let shield = if p.equip[5].n > 0 { p.equip[5].id } else { 0 };
    if crate::formulas::dual(w, shield) {
        let hit = chance(p.accuracy(0), foes[k].defence(0, p.bonus_type), 1.0);
        let (a, c) = crate::formulas::dual_rolls(m, r, hit, p.melee_max(1.0));
        let (est, second) = crate::formulas::dual_cap(a, c, hp);
        (shot.to[0], shot.later) = (Strike { key, est, second }, true);
        return Some(shot);
    }
    let verac = p.set == 5 && r.random(4) == 1;
    if verac || lands(p, &foes[k], 0, m, 1.0, 1.0) {
        shot.to[0].est = r.random(p.melee_max(1.0) + 1).min(hp);
    }
    Some(shot)
}

// ---- the enchanted bolts as a shot lands ----

const OPAL: i8 = 0;
const PEARL: i8 = 2;
const EMERALD: i8 = 5;
const RUBY: i8 = 6;
const DIAMOND: i8 = 7;
const DRAGON: i8 = 8;
const ONYX: i8 = 9;
/// BoltEffect's chances against a monster, in hundredths, in its order.
const PVM: [f64; 10] = [5.0, 6.0, 6.0, 0.0, 0.0, 55.0, 6.0, 10.0, 6.0, 11.0];

/// An effect's chance as if rolled the bolt_effects dial's times.
fn fires(effect: i8, dial: f64) -> f64 {
    1.0 - (1.0 - PVM[effect as usize] / 100.0f64).powf(dial)
}

/// BoltEffect.canFire then impact at a monster with `hp` left, the shot's hit `est`: what it lands now, and what the player
/// takes itself (a ruby bolt's tenth).
pub fn bolt<F: Foe>(p: &mut Player, foe: &mut F, shot: &Shot, est: i32, r: &mut JavaRandom, dial: f64) -> (i32, i32) {
    let effect = shot.bolt;
    if effect < 0 {
        return (est, 0);
    }
    let own = (p.hp as f64 * 0.10) as i32;
    let allows = effect != RUBY || own >= 1 && p.hp - own >= 1;
    if !allows || !(shot.evoke || r.next_double() < fires(effect, dial)) {
        return (est, 0);
    }
    use crate::formulas::{pearl_share, ranged_share};
    let power = if p.weapon() == ZCB { 1.1 } else { 1.0 };
    match effect {
        OPAL => (est + ranged_share(p.dynamic[RNG], 1.0 / 10.0, power), 0),
        PEARL => (est + ranged_share(p.dynamic[RNG], pearl_share(foe.id()), power), 0),
        EMERALD => {
            if foe.poisons() {
                foe.soft_mut().envenom((40.0 * power) as i32);
            }
            (est, 0)
        }
        RUBY => (((foe.hp() as f64 * 0.20 * power) as i32).min((100.0 * power).round() as i32), own),
        DRAGON => (est + ranged_share(p.dynamic[RNG], 1.0 / 5.0, power), 0),
        ONYX => {
            let est = est + (est as f64 * 0.20 * power) as i32;
            p.heal((est as f64 * 0.25) as i32);
            (est, 0)
        }
        _ => (est, 0),
    }
}

// ---- the player's reach ----

/// MeleeSwingHandler.canSwing for the player at a monster standing at `v`, `vs` tiles wide (a halberd's from two tiles): 0
/// no, 1 from where it stands, 2 while the monster `moving` and not `fighting` it.
pub fn can_melee(g: &Ground, p: &Player, v: (i32, i32), vs: i32, moving: bool, fighting: bool) -> u8 {
    use crate::jad::Fight as J;
    let me = p.w.at();
    let halberd = matches!(p.weapon(), 3190..=3204 | 6599);
    // canMelee at `d` tiles past beside: the centres that near
    let within = |d: i32| euclid((v.0 + (vs >> 1), v.1 + (vs >> 1)), me) <= (d + (vs >> 1)) as f64;
    let mut kind = 1;
    let mut good = if halberd { within(2) } else { J::can_melee(me, 1, v, vs) };
    if !good && !fighting && moving {
        kind = 2;
        good = within(if halberd { 2 } else { 1 } + if p.run { 2 } else { 1 });
    }
    if !clipped(g, me, 1, v, vs, !halberd) || !J::step_towards_on(g, me, 1, v, vs) {
        return 0;
    }
    let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
    if inside || !good { 0 } else { kind }
}
/// Whether it strikes on its way (MeleeSwingHandler.canSwing): moving, near its victim's tile, it walks on.
pub fn striding(p: &Player, v: (i32, i32)) -> bool {
    p.w.moving && euclid(p.w.at(), v) <= if p.ran { 4.0 } else { 2.0 }
}

// ---- the space ----

impl Loadout {
    /// The blood barrages its runes pay for (none in a cave's own kit).
    pub fn barrages(&self, p: &Player) -> i32 {
        if self.casts && p.ancient { casts(spell(1), &p.held.purse) } else { 0 }
    }
    /// How far it attacks from now, for the terrain entry: 0 beside, else tiles off the footprint; a staff's the spells'.
    pub fn range(&self, p: &Player) -> i32 {
        if self.casts && kind(p.weapon()) == 2 { 10 } else { p.reach() }
    }

    /// What the player's pack and gear come to, if they have changed (Player::held).
    pub fn refresh(&self, p: &mut Player) {
        if !p.stale {
            return;
        }
        let mut h = Held { purse: p.purse(), ..Held::default() };
        for k in 0..self.build.nsets {
            for &id in self.build.set(k) {
                if !p.wears(id) {
                    if !p.has(id) {
                        h.sets[k] = -1;
                        break;
                    }
                    h.sets[k] += 1;
                }
            }
        }
        for (k, &id) in self.build.items.iter().enumerate().filter(|x| *x.1 != 0) {
            h.worn |= (p.wears(id) as u16) << k;
            h.items |= (p.has(id) as u16) << k;
        }
        (h.food, h.combo) = (p.count(self.build.food), p.count(KARAMBWAN));
        for (k, ids) in POTIONS.iter().enumerate() {
            h.doses[k] = dose_count(&p.inv, ids);
        }
        (p.held, p.stale) = (h, false);
    }

    /// The style a choice attacks in: a cast's magic, a set's or item's weapon's, else the weapon in hand's.
    pub fn style_of(&self, p: &Player, a: &[i32]) -> i32 {
        if a[H_CAST] > 0 {
            return 2;
        }
        let item = if a[H_ITEM] > 0 { self.build.items[a[H_ITEM] as usize - 1] } else { 0 };
        let w = if item > 0 && it(item).slot == 3 { item } else if a[H_GEAR] > 0 { self.weapon(a[H_GEAR] as usize - 1) } else { 0 };
        if w > 0 && !p.wears(w) { kind(w) as i32 } else if kind(p.weapon()) == 2 { 2 } else { p.cstyle().min(1) }
    }

    /// The loadout heads' masks (MASKS of them): all shut but each head's 0 for a cave's own kit, the dead and the locked.
    pub fn masks(&self, p: &Player, tick: i32, target: bool, m: &mut [i8]) {
        m[..MASKS].fill(0);
        let mut at = 0;
        for n in HEADS {
            m[at] = 1;
            at += n;
        }
        if self.own || p.dead {
            return;
        }
        let h = &p.held;
        for k in 0..self.build.nsets {
            m[1 + k] = (h.sets[k] > 0) as i8;
        }
        for k in 0..12 {
            m[6 + k] = ((h.items & !h.worn) >> k & 1) as i8;
        }
        m[19] = (p.can_eat(tick) && h.food > 0) as i8;
        m[21] = (p.next_consume < tick && h.combo > 0) as i8;
        if p.can_drink(tick) {
            for k in 0..6 {
                m[23 + k] = (h.doses[k] > 0) as i8;
            }
        }
        if target && self.casts && p.magic_delay <= tick {
            for k in 1..16 {
                m[29 + k] = spells_of(k).iter().any(|&s| p.can_cast(s, &h.purse, tick)) as i8;
            }
        }
        for (k, s) in stances(p.weapon()).iter().enumerate().take(4) {
            m[46 + k] = (*s != (p.style, p.bonus_type)) as i8;
        }
        let smite = p.in_book(P_SMITE);
        m[51] = (self.build.smite && p.prayer_points > 0.0 && p.prays(smite)) as i8;
        m[52] = p.praying(smite) as i8;
        m[54] = p.can_venge(tick) as i8;
    }

    /// The `loadout` entry (COLS): hitpoints' and prayer's most / 99; food, karambwans / 20; each potion head kind's doses / 40;
    /// the ammunition left / 1000, thrown or quivered; the best spell's casts / 100; the weapon in hand one-hot (melee, ranged,
    /// magic), its speed / 8, reach / 10, two-handed, special's cost / 100; the bar on, its energy / 100; the stance one-hot
    /// (4); the ticks until it may swing / 8, eat / 4, drink / 4, cast / 4; Vengeance on, the ticks to its next / 50; Smite or
    /// Soul Split on; its boost prayers of the style in hand on. Then each gear set (present, worn, its weapon's style
    /// one-hot, speed / 8, special's cost / 100, its pieces' defence bonuses summed / 500) and item (present, worn, its
    /// special's cost / 100). Last its Attack, Defence, Strength, Ranged and Magic as they stand, boosted or drained, / 99.
    pub fn observe(&self, p: &Player, tick: i32, out: &mut [f32]) {
        out[..COLS].copy_from_slice(&self.fixed);
        let w = it(p.weapon());
        let wait = |t: i32, n: f64| ((t - tick).max(0) as f64 / n) as f32;
        let mut c = [0f32; 34];
        c[0] = p.fixed[HP] as f32 / 99.0;
        c[1] = p.fixed[PRAY] as f32 / 99.0;
        (c[2], c[3]) = (p.held.food as f32 / 20.0, p.held.combo as f32 / 20.0);
        for k in 0..6 {
            c[4 + k] = p.held.doses[k] as f32 / 40.0;
        }
        c[10] = p.equip[if w.ammo_slot == 3 { 3 } else { 13 }].n as f32 / 1000.0;
        c[11] = self.best(p).map_or(0.0, |k| casts(spell(k), &p.held.purse).min(1000) as f32 / 100.0);
        c[12 + if kind(w.id) == 2 { 2 } else { p.cstyle() as usize }] = 1.0;
        (c[15], c[16], c[17]) = (p.speed as f32 / 8.0, p.reach() as f32 / 10.0, w.two_handed as i32 as f32);
        c[18] = duel::macro_cost(w.id).max(0) as f32 / 100.0;
        (c[19], c[20]) = (p.spec_on as i32 as f32, p.spec_energy as f32 / 100.0);
        if let Some(k) = stances(w.id).iter().position(|s| *s == (p.style, p.bonus_type)) {
            c[21 + k.min(3)] = 1.0;
        }
        c[25] = wait(p.c.next_attack, 8.0);
        c[26] = wait(p.next_eat.max(p.next_consume) + 1, 4.0);
        c[27] = wait(p.next_drink.max(p.next_consume) + 1, 4.0);
        c[28] = wait(p.magic_delay, 4.0);
        (c[29], c[30]) = (p.venged as i32 as f32, wait(p.venge_at, 50.0));
        c[31] = p.praying(p.in_book(P_SMITE)) as i32 as f32;
        c[32] = b(self.boosting(p)) as f32;
        c[33] = p.prayers[..p.nprayers].len() as f32 / 8.0;
        out[..34].copy_from_slice(&c);
        for k in 0..self.build.nsets {
            out[34 + 8 * k + 1] = (p.held.sets[k] == 0) as i32 as f32;
        }
        for k in 0..12 {
            out[66 + 3 * k + 1] = (p.held.worn >> k & 1) as f32;
        }
        for (k, s) in [ATT, DEF, STR, RNG, MAG].into_iter().enumerate() {
            out[102 + k] = p.dynamic[s] as f32 / 99.0;
        }
    }

    /// The `build` entry against `foe` (a monster's id and its levels now; none: no style is read): each style's hit chance
    /// and max hit in the set it fights in, put on over what it wears, its boosts on, and whether it can cast a freeze now.
    pub fn build(&self, p: &Player, tick: i32, foe: Option<(i32, &[i32; 7])>, out: &mut [f32]) {
        let mut styles = [(0.0, 0); 3];
        let best = self.best(p);
        if let Some((id, lv)) = foe {
            let n = data().npc(id);
            for (k, style) in styles.iter_mut().enumerate() {
                let Some(g) = self.gear(p, k, best) else { continue };
                let mult = |s: usize| self.boosts[k].iter().filter(|&&q| q > 0 && p.prays(q)).flat_map(|&q| &data().prayers[q as usize].bonuses).filter(|x| x.0 == s).map(|x| x.1).sum::<f64>();
                let (skill, kind) = match k { 0 => (ATT, (0..3).fold(0, |a, c| if g[c] > g[a] { c } else { a })), 1 => (RNG, 4), _ => (MAG, 3) };
                let def = if k == 2 { (lv[MAG] + 9) * (n.bonus[8] + 64) } else { (lv[DEF] + 9) * (n.bonus[kind + 5] + 64) };
                let top = match k {
                    0 => crate::build::max_hit(p.dynamic[STR], mult(STR), g[11]),
                    1 => crate::build::max_hit(p.dynamic[RNG], mult(RNG), g[14]),
                    _ => best.map_or(0, |s| spell(s).base),
                };
                *style = (crate::build::chance(crate::build::attack_roll(p.dynamic[skill], mult(skill), g[kind]), def as f64), top);
            }
        }
        let freeze = self.casts && [0, 2, 5, 7, 9].into_iter().any(|s| spell(s).ice && p.can_cast(s, &p.held.purse, tick));
        out[..crate::build::COLS].copy_from_slice(&crate::build::block(&p.fixed, styles, freeze, false));
    }

    /// The bonuses it attacks with in `style`: its set of that style put on over what it wears, else what it wears when the
    /// weapon in hand is of it; None where it has neither (or no spell to cast). A blowpipe's are with its darts' strength.
    fn gear(&self, p: &Player, style: usize, best: Option<i32>) -> Option<[i32; 15]> {
        if style == 2 && best.is_none() {
            return None;
        }
        let mut on = p.worn();
        if self.style_set[style] >= 0 {
            for &id in self.build.set(self.style_set[style] as usize) {
                let s = it(id).slot as usize;
                on[s] = id;
                if s == 3 && it(id).two_handed {
                    on[5] = 0;
                } else if s == 5 && it(on[3]).two_handed {
                    on[3] = 0;
                }
            }
        } else if style < 2 && kind(on[3]) != style {
            return None;
        }
        let mut g = [0; 15];
        for &id in on.iter().filter(|&&id| id > 0) {
            for k in 0..15 {
                g[k] += it(id).bonus[k];
            }
        }
        if style == 1 && (on[3] == BLOWPIPE || it(on[3]).ammo_slot == 3) && on[13] > 0 {
            g[14] -= it(on[13]).bonus[14];
        }
        g[14] += if on[3] == BLOWPIPE { DART_STRENGTH } else { 0 };
        Some(g)
    }

    /// Whether a boost prayer of `style` is one its levels reach, and whether every one of those is on.
    pub fn boost(&self, p: &Player, style: i32) -> (bool, bool) {
        let (mut any, mut on) = (false, true);
        for q in self.boosts[style as usize] {
            if q > 0 && p.prays(q) {
                any = true;
                on &= p.praying(q);
            }
        }
        (any, any && on)
    }
    /// Whether the boost prayers of the style in hand are on.
    pub fn boosting(&self, p: &Player) -> bool {
        self.boost(p, self.style_of(p, &[0; NHEADS])).1
    }

    /// Whether gear set `k` (0 the first) is all worn or held, and not all worn.
    pub fn open_set(&self, p: &Player, k: usize) -> bool {
        k < self.build.nsets && p.held.sets[k] > 0
    }

    /// The item clicks of a choice's loadout heads, in their order: gear, the item, food, the dose, the karambwan (which would
    /// bar the other two first), each the inventory slot and its item.
    pub fn clicks(&self, p: &Player, a: &[i32; NHEADS]) -> Vec<(u8, i32)> {
        let mut out = Vec::new();
        let mut click = |ids: &[i32]| if let Some((s, id)) = p.first_of(ids) { out.push((s as u8, id)) };
        let mut wear = |id: i32| if id > 0 && !p.wears(id) { click(&[id]) };
        if (1..=self.build.nsets as i32).contains(&a[H_GEAR]) {
            for &id in self.build.set(a[H_GEAR] as usize - 1) {
                wear(id);
            }
        }
        if (1..=12).contains(&a[H_ITEM]) {
            wear(self.build.items[a[H_ITEM] as usize - 1]);
        }
        if a[H_FOOD] == 1 {
            click(&[self.build.food]);
        }
        if (1..=6).contains(&a[H_POTION]) {
            click(&p.sip(&POTIONS[a[H_POTION] as usize - 1]).map_or([0], |(_, id)| [id]));
        }
        if a[H_KARAMBWAN] == 1 {
            click(&[KARAMBWAN]);
        }
        out
    }

    /// The smite head's click: Smite (Soul Split on the curses) on (1) or off (2).
    pub fn smite(&self, p: &mut Player, k: i32) {
        let pr = p.in_book(P_SMITE);
        if k == 1 && self.build.smite && p.prayer_points > 0.0 && !p.praying(pr) || k == 2 && p.praying(pr) {
            p.toggle(pr);
        }
    }

    /// The boost head's click: the prayers of `style` on, or its boosts off.
    pub fn pray(&self, p: &mut Player, style: i32, on: bool) {
        for k in 0..2 {
            let q = self.boosts[style as usize][k];
            if q > 0 && p.praying(q) != on && (!on || p.prayer_points > 0.0 && p.prays(q)) {
                p.toggle(q);
            }
        }
    }

    /// The hardest-hitting spell its levels, book and runes cast, the spell clock aside.
    pub fn best(&self, p: &Player) -> Option<i32> {
        if !self.casts {
            return None;
        }
        let can = |s: i32| { let sp = spell(s); sp.ancient == p.ancient && p.dynamic[MAG] >= sp.level && casts(sp, &p.held.purse) > 0 };
        (1..13).flat_map(|k| spells_of(k).iter().copied()).filter(|&s| can(s)).max_by_key(|&s| spell(s).base)
    }
}

/// The attack styles of a weapon's combat tab (a spell's left out), the unarmed's for none.
pub fn stances(weapon: i32) -> &'static [(i32, i32)] {
    STANCES.iter().find(|s| s.0 == iface(weapon)).map_or(&[], |s| s.1)
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A loadout's text dressed: set 0 worn, the rest in the pack in the fixture's order, stats its own.
    #[test]
    fn a_loadout_is_dressed_from_its_text() {
        let lo = Loadout::parse("stats=70,60,80,85,1,43,1;sets=4151,10828,1127/5698;items=;food=385x10;combo=3144x2;pots=1,1,2,0,0,0;boosts=14,15;eagle=0;mystic=0;smite=0;ammo=0x0;runes=0;book=modern;quests=").unwrap();
        let p = &lo.start;
        assert_eq!((p.hp, p.prayer_points, p.weapon(), p.style, p.bonus_type), (85, 43.0, 4151, ACCURATE, 1));
        assert_eq!(p.inv[0].id, 5698);
        assert_eq!((p.count(385), p.count(3144), dose_count(&p.inv, &POTIONS[5])), (10, 2, 8));
        assert_eq!((lo.style_set, lo.boosts[0]), ([0, -1, -1], [14, 15]));
        assert!(Loadout::parse("stats=1;sets=").is_none());
    }

    /// Every stance table row is the weapon's own first style (the item table's).
    #[test]
    fn a_weapons_first_stance_is_its_tables() {
        for w in [4151, 4587, 11694, 9185, 861, 4675, 5698, 1434, 14484, 11716, 3204] {
            assert_eq!(stances(w).first().copied(), Some((it(w).style0, it(w).bonus0)), "{w}");
        }
    }
}
