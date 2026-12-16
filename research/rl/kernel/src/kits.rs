//! R29's per-boss kits: platform.rl.Boss.KITS (R25's budget, mid and best-in-slot tiers, and the tier-90 max: worn gear, levels and
//! supplies in full) as the engine writes them (KernelBossKitsGoldenTest: tests/golden/boss_kits.txt), one table the
//! engine's seat and the kernel both read, in each fight module's own kit type. A `kit` line:
//! `kit <boss> <tier> <key> <ranged> <boost> <spec_cost> <levels ATT..MAG> <main> <special> <worn> <ammo id:n|-> <packed id:n,..|-> <potions> <foods> <combos> <gear> <second id:n,..|-> [spell]`
//! (lists comma-separated; gear: Boss.gear, what a death costs the bank a spare of; second: R30 (c)'s second set; spell:
//! R30's, the Ancient spell the staff autocasts, absent for none).

use crate::data::data;
use std::sync::OnceLock;

/// env_reset's boss_kit names, tier 1 up (0: each boss's own kit)
pub const TIERS: [&str; 4] = ["budget", "mid", "bis", "max"];

pub struct Entry {
    pub boss: String,
    /// 1 budget, 2 mid, 3 bis
    pub tier: i32,
    pub gwd: &'static crate::gwd::Kit,
    pub pvm: &'static crate::pvm::Kit,
    pub gear: Vec<i32>,
    /// R30 (c): the second set, its items with their counts (the Queen's phase-2 crossbow and bolts)
    pub second: Vec<(i32, i32)>,
}

fn ids(s: &str) -> Vec<i32> {
    if s == "-" { Vec::new() } else { s.split(',').map(|x| x.parse().unwrap()).collect() }
}
fn pair(s: &str) -> (i32, i32) {
    s.split_once(':').map_or((0, 0), |(a, b)| (a.parse().unwrap(), b.parse().unwrap()))
}

fn all() -> &'static [Entry] {
    static T: OnceLock<Vec<Entry>> = OnceLock::new();
    T.get_or_init(|| {
        include_str!("../tests/golden/boss_kits.txt").lines().filter(|l| l.starts_with("kit ")).map(|l| {
            let w: Vec<&str> = l.split_whitespace().collect();
            let tier = TIERS.iter().position(|&t| t == w[2]).expect("a tier") as i32 + 1;
            let (ranged, boost, spec_cost) = (w[4] == "1", w[5].parse::<u8>().unwrap(), w[6].parse().unwrap());
            let levels: [i32; 7] = ids(w[7]).try_into().unwrap();
            let (main, special, worn) = (ids(w[8]), ids(w[9]), ids(w[10]));
            let ammo = pair(w[11]);
            let packed: Vec<(i32, i32)> = if w[12] == "-" { Vec::new() } else { w[12].split(',').map(pair).collect() };
            let spell: i32 = w.get(18).map_or(0, |s| s.parse().unwrap());
            let potions: [i32; 8] = ids(w[13]).try_into().unwrap();
            let (foods, combos) = (w[14].parse().unwrap(), w[15].parse().unwrap());
            let second: Vec<(i32, i32)> = w.get(17).filter(|&&s| s != "-").map_or(Vec::new(), |s| s.split(',').map(pair).collect());
            let mut by_slot = [(0, 0); 14];
            for &id in &worn {
                by_slot[data().item(id).slot as usize] = (id, 1);
            }
            if ammo.0 > 0 {
                by_slot[13] = ammo;
            }
            let leak = |v: Vec<i32>| -> &'static [i32] { Box::leak(v.into_boxed_slice()) };
            let gwd = Box::leak(Box::new(crate::gwd::Kit { ranged, main: leak(main.clone()), special: leak(special.clone()), spec_cost, boost, potions, foods, combos, worn: by_slot,
                packed: Box::leak(packed.clone().into_boxed_slice()), levels }));
            let mut pworn = [0; 14];
            pworn[..worn.len()].copy_from_slice(&worn);
            let pad = |v: &[i32], k: usize| -> Vec<i32> { (0..k).map(|i| v.get(i).copied().unwrap_or(0)).collect() };
            let pvm = Box::leak(Box::new(crate::pvm::Kit { ranged, main: pad(&main, 3).try_into().unwrap(), special: pad(&special, 2).try_into().unwrap(), spec_cost, boost, potions, foods,
                combos, worn: pworn, ammo, packed: std::array::from_fn(|k| packed.get(k).copied().unwrap_or((0, 0))), levels,
                second: std::array::from_fn(|k| second.get(k).copied().unwrap_or((0, 0))), switch: false, spell }));
            Entry { boss: w[1].to_string(), tier, gwd, pvm, gear: ids(w[16]), second }
        }).collect()
    })
}

fn entry(boss: &str, tier: i32) -> Option<&'static Entry> {
    all().iter().find(|e| e.boss == boss && e.tier == tier)
}

/// A boss's kit at `tier` (1-3; 0 or none listed: None, the boss's own) for boss.rs and gwd.rs.
pub fn gwd(boss: &str, tier: i32) -> Option<&'static crate::gwd::Kit> {
    entry(boss, tier).map(|e| e.gwd)
}
/// ... for pvm.rs's lairs.
pub fn pvm(boss: &str, tier: i32) -> Option<&'static crate::pvm::Kit> {
    entry(boss, tier).map(|e| e.pvm)
}
/// Its gear (Boss.gear: what a death costs the bank a spare of), in the engine's order.
pub fn gear(boss: &str, tier: i32) -> Option<&'static [i32]> {
    entry(boss, tier).map(|e| e.gear.as_slice())
}
/// R30's specials check: `kit` with `special` (its weapon alone) in place of its own special set, its cost the handler's.
pub fn with_special(kit: &'static crate::pvm::Kit, special: i32) -> &'static crate::pvm::Kit {
    static MADE: std::sync::Mutex<Vec<(usize, i32, &'static crate::pvm::Kit)>> = std::sync::Mutex::new(Vec::new());
    let mut made = MADE.lock().unwrap();
    let key = kit as *const crate::pvm::Kit as usize;
    if let Some(&(_, _, k)) = made.iter().find(|m| m.0 == key && m.1 == special) {
        return k;
    }
    let k: &'static crate::pvm::Kit = Box::leak(Box::new(crate::pvm::Kit { special: [special, 0], spec_cost: crate::pvm::special_cost(special), ..*kit }));
    made.push((key, special, k));
    k
}

/// R30 (c): `kit` as a switch run carries it (Boss.Kit.switched): its second set packed after the rest, a shark less for each
/// of its items, the set head open; itself when it has no second set.
pub fn switched(kit: &'static crate::pvm::Kit) -> &'static crate::pvm::Kit {
    if kit.second[0].0 == 0 || kit.switch {
        return kit;
    }
    static MADE: std::sync::Mutex<Vec<(usize, &'static crate::pvm::Kit)>> = std::sync::Mutex::new(Vec::new());
    let mut made = MADE.lock().unwrap();
    let key = kit as *const crate::pvm::Kit as usize;
    if let Some(&(_, k)) = made.iter().find(|m| m.0 == key) {
        return k;
    }
    let n = kit.second.iter().filter(|s| s.0 > 0).count() as i32;
    let k: &'static crate::pvm::Kit = Box::leak(Box::new(crate::pvm::Kit { foods: kit.foods - n, switch: true, ..*kit }));
    made.push((key, k));
    k
}
/// A switch run's gear (Boss.gear): the tier's, then its second set's items.
pub fn switched_gear(boss: &str, tier: i32) -> Option<&'static [i32]> {
    static MADE: std::sync::Mutex<Vec<(String, i32, &'static [i32])>> = std::sync::Mutex::new(Vec::new());
    let e = entry(boss, tier)?;
    if e.second.is_empty() {
        return Some(e.gear.as_slice());
    }
    let mut made = MADE.lock().unwrap();
    if let Some(m) = made.iter().find(|m| m.0 == boss && m.1 == tier) {
        return Some(m.2);
    }
    let mut g = e.gear.clone();
    for &(id, _) in &e.second {
        if !g.contains(&id) {
            g.push(id);
        }
    }
    let g: &'static [i32] = Box::leak(g.into_boxed_slice());
    made.push((boss.to_string(), tier, g));
    Some(g)
}

/// A tier by its name (0: none, the bosses' own kits).
pub fn tier(name: &str) -> i32 {
    TIERS.iter().position(|&t| t == name).map_or(0, |k| k as i32 + 1)
}

/// R10: a character's own kit (Boss.own: what it wears and carries, read as a kit), as the engine reads it off an account
/// (tests/golden/own_kits.txt: KernelOwnKitGoldenTest). The kernel plays the accounts listed there, matched by what they
/// wear and carry: the owner's league account, whose Avernic defender in the anti-dragon shield's place is what the league's
/// KBD hours die of (rl/experiments.jsonl r10-kbd-gear-read).
#[derive(Debug)]
pub struct Own {
    pub name: String,
    /// the account as env_reset takes it: worn ids, the inventory's (id, count)s
    pub worn_in: Vec<i32>,
    pub inv_in: Vec<(i32, i32)>,
    /// the heads' kit (Boss.own: the main set the worn weapon and shield, the special a kit's special carried, each
    /// potion head's 4-dose equivalents, the food and karambwans at least 1)
    pub kit: &'static crate::pvm::Kit,
    /// Boss.gear: what a death costs the bank a spare of, in the engine's order
    pub gear: Vec<i32>,
    /// the food head's, best first
    pub eats: Vec<i32>,
    /// the pack as the fixture lays it out, by slot ((0, 0) empty)
    pub pack: [(i32, i32); 28],
    /// each potion head's variants (Boss.VARIANTS: the strongest first, each 4 doses to 1)
    pub drinks: Vec<Vec<Vec<i32>>>,
}

pub fn owns() -> &'static [Own] {
    static T: OnceLock<Vec<Own>> = OnceLock::new();
    T.get_or_init(|| {
        let text = include_str!("../tests/golden/own_kits.txt");
        let lines = |kind: &str, name: &str| -> Vec<Vec<String>> {
            text.lines().map(|l| l.split_whitespace().map(String::from).collect::<Vec<_>>()).filter(|w| w.len() > 1 && w[0] == kind && w[1] == name).collect()
        };
        let pairs = |s: &str| -> Vec<(i32, i32)> { if s == "-" { Vec::new() } else { s.split(',').map(pair).collect() } };
        text.lines().filter(|l| l.starts_with("account ")).map(|l| {
            let a: Vec<&str> = l.split_whitespace().collect();
            let name = a[1].to_string();
            let w = &lines("own", &name)[0];
            let (ranged, boost, spec_cost) = (w[2] == "1", w[3].parse::<u8>().unwrap(), w[4].parse().unwrap());
            let levels: [i32; 7] = ids(&w[5]).try_into().unwrap();
            let (main, special, worn) = (ids(&w[6]), ids(&w[7]), ids(&w[8]));
            let ammo = pair(&w[9]);
            let packed = pairs(&w[10]);
            let potions: [i32; 8] = ids(&w[11]).try_into().unwrap();
            let (foods, combos) = (w[12].parse().unwrap(), w[13].parse().unwrap());
            let pad = |v: &[i32], k: usize| -> Vec<i32> { (0..k).map(|i| v.get(i).copied().unwrap_or(0)).collect() };
            let kit: &'static crate::pvm::Kit = Box::leak(Box::new(crate::pvm::Kit { ranged, main: pad(&main, 3).try_into().unwrap(), special: pad(&special, 2).try_into().unwrap(),
                spec_cost, boost, potions, foods, combos, worn: pad(&worn, 14).try_into().unwrap(), ammo, packed: std::array::from_fn(|k| packed.get(k).copied().unwrap_or((0, 0))),
                levels, second: [(0, 0); 2], switch: false, spell: 0 }));
            let p = &lines("pack", &name)[0];
            let slots: Vec<&str> = p[2].split(',').collect();
            let pack = std::array::from_fn(|s| if slots[s] == "-" { (0, 0) } else { pair(slots[s]) });
            let mut drinks = vec![Vec::new(); 8];
            for d in lines("drinks", &name) {
                drinks[d[2].parse::<usize>().unwrap()] = d.get(3).map_or(Vec::new(), |g| g.split(';').map(ids).collect());
            }
            Own { name, worn_in: ids(a[2]), inv_in: pairs(a[3]), kit, gear: ids(&w[14]), eats: ids(&w[15]), pack, drinks }
        }).collect()
    })
}

/// The own kit of the account that wears `worn` and carries `inv` ((id, count)s, in its order), if the kernel has it.
/// R10: an own kit's heads' kit as gwd.rs and boss.rs read one (worn by its items' own slots, the ammunition's count with
/// it; the pack itself is the Own's): one a kit, made once.
pub fn own_gwd(i: usize) -> &'static crate::gwd::Kit {
    static T: OnceLock<Vec<&'static crate::gwd::Kit>> = OnceLock::new();
    T.get_or_init(|| {
        owns().iter().map(|o| {
            let k = o.kit;
            let mut by_slot = [(0, 0); 14];
            for &id in k.worn.iter().filter(|&&id| id > 0) {
                by_slot[data().item(id).slot as usize] = (id, 1);
            }
            if k.ammo.0 > 0 {
                by_slot[13] = k.ammo;
            }
            let leak = |v: Vec<i32>| -> &'static [i32] { Box::leak(v.into_boxed_slice()) };
            let packed: Vec<(i32, i32)> = k.packed.iter().copied().filter(|p| p.0 > 0).collect();
            &*Box::leak(Box::new(crate::gwd::Kit { ranged: k.ranged, main: leak(k.main.iter().copied().filter(|&x| x > 0).collect()),
                special: leak(k.special.iter().copied().filter(|&x| x > 0).collect()), spec_cost: k.spec_cost, boost: k.boost, potions: k.potions,
                foods: k.foods, combos: k.combos, worn: by_slot, packed: Box::leak(packed.into_boxed_slice()), levels: k.levels }))
        }).collect()
    })[i]
}

pub fn own_of(worn: &[i32], inv: &[(i32, i32)]) -> Option<usize> {
    owns().iter().position(|o| o.worn_in == worn && o.inv_in == inv)
}

// ---- R43: a kit as a good player brings it (the seat's gear draw, the kernel's own) ----

const RUNE_DEFENDER: i32 = 8850;
const DRAGON_DEFENDER: i32 = 14670;
const AVERNIC_DEFENDER: i32 = 14671;

/// The best defender a player of these levels wields (content.item.Defenders: the avernic at 70 Attack and Defence, the
/// dragon at 60 Defence), else the rune one.
pub fn defender(att: i32, def: i32) -> i32 {
    if att >= 70 && def >= 70 { AVERNIC_DEFENDER } else if def >= 60 { DRAGON_DEFENDER } else { RUNE_DEFENDER }
}

/// A brew-and-restore pack in the kit's slots (potion kinds as [crate::gwd::POTIONS]' order): one super attack and super
/// strength where it carried them, no super defence, four prayer potions, eight Saradomin brews, five super restores, its
/// ranging potion and antipoison kept, no karambwans, sharks in the slots left.
fn tank(potions: [i32; 8], foods: i32, combos: i32) -> ([i32; 8], i32, i32) {
    let slots = potions.iter().sum::<i32>() + foods + combos;
    let p = [potions[0].min(1), potions[1].min(1), 0, 4, 8, 5, potions[6].min(1), potions[7]];
    (p, (slots - p.iter().sum::<i32>()).max(0), 0)
}

fn swap(ids: &[i32], to: i32) -> Vec<i32> {
    ids.iter().map(|&x| if x == RUNE_DEFENDER { to } else { x }).collect()
}

/// `kit` with the best defender these levels allow in its rune defender's place and, with `tanked`, the brew-and-restore
/// pack (made once a kind).
pub fn proper_gwd(kit: &'static crate::gwd::Kit, att: i32, def: i32, tanked: bool) -> &'static crate::gwd::Kit {
    static MADE: std::sync::Mutex<Vec<(usize, i32, bool, &'static crate::gwd::Kit)>> = std::sync::Mutex::new(Vec::new());
    let d = defender(att, def);
    let mut made = MADE.lock().unwrap();
    let key = kit as *const crate::gwd::Kit as usize;
    if let Some(m) = made.iter().find(|m| m.0 == key && m.1 == d && m.2 == tanked) {
        return m.3;
    }
    let (potions, foods, combos) = if tanked { tank(kit.potions, kit.foods, kit.combos) } else { (kit.potions, kit.foods, kit.combos) };
    let leak = |v: Vec<i32>| -> &'static [i32] { Box::leak(v.into_boxed_slice()) };
    let worn = kit.worn.map(|(id, n)| (if id == RUNE_DEFENDER { d } else { id }, n));
    let k: &'static crate::gwd::Kit = Box::leak(Box::new(crate::gwd::Kit { main: leak(swap(kit.main, d)), special: leak(swap(kit.special, d)), potions, foods, combos, worn, ..*kit }));
    made.push((key, d, tanked, k));
    k
}

/// ... for pvm.rs's lairs.
pub fn proper_pvm(kit: &'static crate::pvm::Kit, att: i32, def: i32, tanked: bool) -> &'static crate::pvm::Kit {
    static MADE: std::sync::Mutex<Vec<(usize, i32, bool, &'static crate::pvm::Kit)>> = std::sync::Mutex::new(Vec::new());
    let d = defender(att, def);
    let mut made = MADE.lock().unwrap();
    let key = kit as *const crate::pvm::Kit as usize;
    if let Some(m) = made.iter().find(|m| m.0 == key && m.1 == d && m.2 == tanked) {
        return m.3;
    }
    let (potions, foods, combos) = if tanked { tank(kit.potions, kit.foods, kit.combos) } else { (kit.potions, kit.foods, kit.combos) };
    let sw = |id: i32| if id == RUNE_DEFENDER { d } else { id };
    let k: &'static crate::pvm::Kit = Box::leak(Box::new(crate::pvm::Kit { main: kit.main.map(sw), special: kit.special.map(sw), worn: kit.worn.map(sw), potions, foods, combos, ..*kit }));
    made.push((key, d, tanked, k));
    k
}
