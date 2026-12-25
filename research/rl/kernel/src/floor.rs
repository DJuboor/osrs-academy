//! The floor's drops (R43): what a seat boss or bodyguard drops when it dies, rolled as the engine rolls
//! it (NPCDropTables.drop: NPCDropTable's charms, tertiary and main tables, WeightBasedTable.roll and
//! convertWeightedItems, on Express's drop dials), from floor_data.txt (KernelFloorGoldenTest: each table in id order
//! with the weights Drops.weights rolls it by; floor_slots.txt the sub-tables' mean worths). A sub-table's slot (the rare drop table, gems, herbs, seeds, a clue)
//! lays one item of that sub-table's mean worth: the sub-tables are not ported. Express's coins: a table's coins x
//! coin_drops, and kill_coins' pile from every kill.

use crate::rng::{JavaRandom, Tlr};
use std::collections::HashMap;
use std::sync::OnceLock;

/// WeightBasedTable's sub-table slots: the rare drop table, the three clues, CELE's minor, the uncommon seeds, herbs,
/// gems, rare seeds, allotment seeds
pub const SLOTS: [i32; 10] = [31, 1, 5733, 12070, 799, 14422, 14424, 14426, 14428, 14430];
/// the slots rolled again for each of min..max (isSpecialSlot: the herb and uncommon seed tables)
const MANY: [i32; 2] = [14424, 14422];
pub const COINS: i32 = 995;

#[derive(Clone, Copy, Debug)]
pub struct Entry {
    pub id: i32,
    pub min: i32,
    pub max: i32,
    pub weight: f64,
}

#[derive(Default, Debug)]
pub struct Table {
    pub total: f64,
    pub always: Vec<Entry>,
    pub weighted: Vec<Entry>,
}

#[derive(Default, Debug)]
pub struct Npc {
    pub level: i32,
    /// charms, tertiary, main
    pub tables: [Table; 3],
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Item {
    /// Item.getValue: the most of 1, its value and its high alchemy, each
    pub worth: i64,
    pub stacks: bool,
    /// eaten or drunk
    pub supply: bool,
}

#[derive(Default, Debug)]
pub struct Data {
    pub npcs: HashMap<i32, Npc>,
    pub items: HashMap<i32, Item>,
    pub slots: HashMap<i32, i64>,
    pub coin_drops: f64,
    pub kill_coins: bool,
}

pub fn data() -> &'static Data {
    static D: OnceLock<Data> = OnceLock::new();
    D.get_or_init(|| parse(&(include_str!("../tests/golden/floor_data.txt").to_owned() + include_str!("../tests/golden/floor_slots.txt"))))
}

pub fn parse(text: &str) -> Data {
    let mut d = Data::default();
    let (mut npc, mut t) = (0, 0);
    for l in text.lines() {
        let w: Vec<&str> = l.split_whitespace().collect();
        let n = |i: usize| w[i].parse::<i32>().unwrap();
        match w.first() {
            Some(&"N") => {
                npc = n(1);
                d.npcs.insert(npc, Npc { level: n(2), ..Npc::default() });
            }
            Some(&"T") => {
                t = "cxm".find(w[1]).unwrap();
                d.npcs.get_mut(&npc).unwrap().tables[t].total = w[2].parse().unwrap();
            }
            Some(&"G") => d.npcs.get_mut(&npc).unwrap().tables[t].always.push(Entry { id: n(1), min: n(2), max: n(3), weight: 0.0 }),
            Some(&"W") => d.npcs.get_mut(&npc).unwrap().tables[t].weighted.push(Entry { id: n(1), min: n(2), max: n(3), weight: w[4].parse().unwrap() }),
            Some(&"I") => {
                d.items.insert(n(1), Item { worth: w[2].parse().unwrap(), stacks: w[3] == "1", supply: w[4] == "1" });
            }
            Some(&"S") => {
                d.slots.insert(n(1), w[2].parse().unwrap());
            }
            Some(&"P") => {
                d.coin_drops = w[1].parse().unwrap();
                d.kill_coins = w[2] == "1";
            }
            _ => {}
        }
    }
    d
}

/// WeightedItem.amount: from the least to the most, both given; one amount draws nothing.
fn amount(e: &Entry, r: &mut JavaRandom) -> i32 {
    if e.min == e.max { e.min } else { r.random2(e.min, e.max + 1) }
}

/// One table's roll (WeightBasedTable.roll, once, and convertWeightedItems): its always items, then one weighted pick
/// (ThreadLocalRandom.nextDouble(0, total) against the dialled weights); each converted in that order, its amount
/// WeightedItem.amount. A slot is (slot, 1) and draws nothing: the sub-table's own draws are the engine's.
/// "Nothing" (id 0) is skipped without a draw.
pub fn roll_table(t: &Table, r: &mut JavaRandom, tl: &mut Tlr, out: &mut Vec<(i32, i32)>) {
    let mut picked: Vec<Entry> = Vec::new();
    for e in &t.always {
        if MANY.contains(&e.id) {
            for _ in 0..amount(e, r) {
                picked.push(*e);
            }
        } else {
            picked.push(*e);
        }
    }
    if !t.weighted.is_empty() {
        let mut w = tl.next_double() * t.total;
        if w >= t.total {
            w = f64::from_bits(t.total.to_bits() - 1);
        }
        for e in &t.weighted {
            w -= e.weight;
            if w <= 0.0 {
                if MANY.contains(&e.id) {
                    for _ in 0..amount(e, r) {
                        picked.push(*e);
                    }
                } else {
                    picked.push(*e);
                }
                break;
            }
        }
    }
    for e in &picked {
        if e.id == 0 {
            continue;
        }
        if SLOTS.contains(&e.id) {
            out.push((e.id, 1));
        } else {
            out.push((e.id, amount(e, r)));
        }
    }
}

/// A kill of `npc`: its three tables (charms, tertiary, main), Express's coins x coin_drops, and kill_coins' pile
/// (Drops.killCoins: by its combat level, half to one and a half of that, at least 2,000, divided by coin_drops before
/// the multiplier puts it back).
pub fn roll(npc: i32, r: &mut JavaRandom, tl: &mut Tlr) -> Vec<(i32, i32)> {
    let d = data();
    let mut out = Vec::new();
    let Some(n) = d.npcs.get(&npc) else { return out };
    for t in &n.tables {
        roll_table(t, r, tl, &mut out);
    }
    if d.kill_coins && n.level > 0 {
        let l = n.level as f64;
        let average = if l >= 150.0 { 55_000.0 } else if l >= 40.0 { 20_000.0 + (l - 40.0) * (10_000.0 / 109.0) } else { 3_000.0 + l * (17_000.0 / 40.0) };
        let pile = (average * (0.5 + r.next_double())).max(2_000.0);
        out.push((COINS, ((pile / d.coin_drops.max(1.0)) as i32).max(1)));
    }
    for x in out.iter_mut().filter(|x| x.0 == COINS) {
        x.1 = ((x.1 as f64 * d.coin_drops) as i64).min(i32::MAX as i64) as i32;
    }
    out
}

/// An item's worth one of it (a slot's: its sub-table's mean).
pub fn worth(id: i32) -> i64 {
    let d = data();
    if id == COINS {
        return 1;
    }
    d.items.get(&id).map(|i| i.worth).or_else(|| d.slots.get(&id).copied()).unwrap_or(1)
}

/// Whether the floor lays it (a table's item, a sub-table's slot, coins).
pub fn known(id: i32) -> bool {
    id == COINS || data().items.contains_key(&id) || data().slots.contains_key(&id)
}

/// Whether it lies as one stack (a non-stacking item of several lies as that many).
pub fn stacks(id: i32) -> bool {
    id == COINS || data().items.get(&id).is_some_and(|i| i.stacks)
}

/// R43 (the seat eats what a player eats there): the floor's food the food head eats after a kit's own
/// (Boss.FLOOR_EATS, its order: best heal first), each with its heal (Consumables' HealingEffect) and what its slot
/// holds after a bite (HalfableFood: a summer pie's half, then its dish; 0 nothing). Each is a bite on the eat clock as
/// a shark is (ConsumableListener). A summer pie's +5 Agility and 10% run energy are left out: the kernel has neither.
pub const EATS: [(i32, i32, i32); 10] =
    [(7060, 22, 0), (7058, 20, 0), (7946, 16, 0), (7054, 14, 0), (373, 14, 0), (365, 13, 0), (379, 12, 0), (7220, 11, 2313), (7218, 11, 7220), (7056, 11, 0)];
/// [EATS]' ids in its order (the food head's click after the kit's own food)
pub const EAT_IDS: [i32; 10] = [7060, 7058, 7946, 7054, 373, 365, 379, 7220, 7218, 7056];
/// A combat potion, 4 doses to 1 (Consumables.COMBAT: Strength and Attack each 3 + 10%): Boss.drinks puts it on the
/// super attack's head after the super attacks.
pub const COMBAT: [i32; 4] = [9739, 9741, 9743, 9745];

/// The floor food `id`'s heal and what its slot holds after the bite, if the food head eats it.
pub fn eat(id: i32) -> Option<(i32, i32)> {
    EATS.iter().find(|e| e.0 == id).map(|e| (e.1, e.2))
}

/// The floor's food carried, by `count` (a whole pie counted once, as the engine's food count has it).
pub fn eats_in(count: impl Fn(i32) -> i32) -> i32 {
    EAT_IDS.iter().map(|&id| count(id)).sum()
}

/// The doses of combat potion carried.
pub fn combat_doses(count: impl Fn(i32) -> i32) -> i32 {
    COMBAT.iter().enumerate().map(|(d, &id)| count(id) * (4 - d as i32)).sum()
}
