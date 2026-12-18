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
    /// `kit` as gwd.rs and boss.rs read one (worn by its items' own slots, the ammunition's count with it)
    pub gwd: &'static crate::gwd::Kit,
    /// a loadout's ([loadout]): the familiar its trips bring (seat::SUMMONS' place, none without one); none for an account's,
    /// whose trips bring what env_reset's familiar names
    pub brings: Option<Option<usize>>,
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
            Own { name, worn_in: ids(a[2]), inv_in: pairs(a[3]), kit, gear: ids(&w[14]), eats: ids(&w[15]), pack, drinks, gwd: by_slots(kit), brings: None }
        }).collect()
    })
}

/// A lair's kit as gwd.rs and boss.rs read one.
fn by_slots(k: &crate::pvm::Kit) -> &'static crate::gwd::Kit {
    let mut by_slot = [(0, 0); 14];
    for &id in k.worn.iter().filter(|&&id| id > 0) {
        by_slot[data().item(id).slot as usize] = (id, 1);
    }
    if k.ammo.0 > 0 {
        by_slot[13] = k.ammo;
    }
    let leak = |v: Vec<i32>| -> &'static [i32] { Box::leak(v.into_boxed_slice()) };
    let packed: Vec<(i32, i32)> = k.packed.iter().copied().filter(|p| p.0 > 0).collect();
    Box::leak(Box::new(crate::gwd::Kit { ranged: k.ranged, main: leak(k.main.iter().copied().filter(|&x| x > 0).collect()),
        special: leak(k.special.iter().copied().filter(|&x| x > 0).collect()), spec_cost: k.spec_cost, boost: k.boost, potions: k.potions,
        foods: k.foods, combos: k.combos, worn: by_slot, packed: Box::leak(packed.into_boxed_slice()), levels: k.levels }))
}

/// The own kit of the account that wears `worn` and carries `inv` ((id, count)s, in its order), if the kernel has it.
pub fn own_of(worn: &[i32], inv: &[(i32, i32)]) -> Option<&'static Own> {
    owns().iter().find(|o| o.worn_in == worn && o.inv_in == inv)
}

// ---- a loadout's text as a character's own kit (Boss.brought) ----

/// Boss.STAVES: the staves the Ancient spell is cast from (the ancient staff, Ahrim's); the spell, Blood Barrage by its id
/// in the book.
const STAVES: [i32; 2] = [4675, 4862];
const BLOOD_BARRAGE: i32 = 7;
/// The specials' weapons the rooms play (Boss.SPECIAL_COST), and a cost the bar never reaches (Boss.own's: no special).
pub const SPECIALS: [i32; 9] = [crate::pvm::BGS, crate::pvm::SGS, crate::pvm::ZGS, crate::pvm::AGS, crate::pvm::CLAWS, crate::pvm::DDS, crate::pvm::DARK_BOW, crate::formulas::LONGSWORD, crate::formulas::MACE];
const NO_SPECIAL: i32 = 101;
/// Boss.BOOSTS: each style's boost prayers, best first (melee, ranged, magic), as PrayerType's ordinals.
const BOOSTS: [&[u8]; 3] = [&[26, 25, 14, 6, 1], &[20, 11, 3], &[21, 12, 4]];

/// A loadout's text (duel::gear::parse, `familiar=` beside it) as the own kit a boss's room plays, each distinct text
/// read once: the main attack's set the first set's weapon with its shield and ammunition; the special's the second set
/// (else the first's weapon where it has one of [SPECIALS], else none); the boost head's prayer the one `boosts=` names,
/// else the best of the main attack's style its levels reach; a Barrows piece in its worn state, as a fight leaves it; the
/// pack the second set, the runes, the potions by kind, the food and the karambwans, in that order. None for text that
/// is no loadout, names no such familiar, has no weapon or carries more than a pack.
pub fn loadout(text: &str) -> Option<&'static Own> {
    static MADE: std::sync::Mutex<std::collections::BTreeMap<String, &'static Own>> = std::sync::Mutex::new(std::collections::BTreeMap::new());
    if let Some(&o) = MADE.lock().unwrap().get(text) {
        return Some(o);
    }
    let o: &'static Own = Box::leak(Box::new(brought(text)?));
    Some(*MADE.lock().unwrap().entry(text.to_string()).or_insert(o))
}

fn brought(text: &str) -> Option<Own> {
    let b = crate::duel::gear::parse(text)?;
    let brings = match text.split(';').find_map(|f| f.strip_prefix("familiar=")).filter(|k| !k.is_empty()) {
        None => None,
        Some(k) => Some(crate::seat::SUMMONS.iter().position(|s| s.key == k)?),
    };
    let it = |id: i32| data().item(id);
    let used = |id: i32| if it(id).wears_to > 0 { it(id).wears_to } else { id };
    let set = |k: usize| -> Vec<i32> { b.set(k).iter().copied().filter(|&x| x > 0).map(used).collect() };
    let worn = set(0);
    if worn.len() > 14 || worn.iter().any(|&id| it(id).id != id || !(0..14).contains(&it(id).slot)) {
        return None;
    }
    let at = |ids: &[i32], slot: i32| ids.iter().copied().find(|&id| it(id).slot == slot);
    let weapon = at(&worn, 3)?;
    let ammo = b.quiver().filter(|q| q.0 > 0 && q.1 > 0).unwrap_or((0, 0));
    let shoots = |id: i32| it(id).ammo_slot >= 0;
    let ranged = shoots(weapon);
    let mut main = [weapon, 0, 0];
    let quiver = (ranged && ammo.0 > 0).then_some(ammo.0);
    for (k, id) in at(&worn, 5).into_iter().chain(quiver).enumerate() {
        main[1 + k] = id;
    }
    let other: Vec<i32> = if b.nsets > 1 { set(1).into_iter().filter(|id| !worn.contains(id)).collect() } else { Vec::new() };
    let hand = if b.nsets > 1 { at(&set(1), 3) } else { Some(weapon) }.filter(|id| SPECIALS.contains(id));
    let (special, spec_cost) = match hand {
        Some(id) => ([id, if shoots(id) { ammo.0 } else { at(&other, 5).unwrap_or(0) }], crate::pvm::special_cost(id)),
        None => ([crate::pvm::BGS, 0], NO_SPECIAL),
    };
    // the runes, each kind one stack (the duel's fixture adds them kind by kind)
    let mut runes: Vec<(i32, i32)> = Vec::new();
    for &(id, n) in (if b.runes { &crate::duel::RUNES[..] } else { &[] }).iter().chain(b.more_runes.iter()).filter(|r| r.1 > 0) {
        match runes.iter_mut().find(|r| r.0 == id) {
            Some(r) => r.1 += n,
            None => runes.push((id, n)),
        }
    }
    let spell = if b.ancient && STAVES.contains(&weapon) { BLOOD_BARRAGE } else { 0 };
    let boost = b.boosts[..b.nboosts].first().copied().unwrap_or_else(|| {
        let of = BOOSTS[if ranged { 1 } else if spell > 0 { 2 } else { 0 }];
        of.iter().copied().find(|&p| { let d = &data().prayers[p as usize]; b.stats[crate::data::PRAY] >= d.level && b.stats[crate::data::DEF] >= d.def_req }).unwrap_or(of[of.len() - 1])
    });
    let potions = [b.pots[0], b.pots[1], 0, b.pots[2], b.pots[4], b.pots[5], b.pots[3], 0];
    let mut pack: Vec<(i32, i32)> = other.iter().map(|&id| (id, 1)).chain(runes.iter().copied()).collect();
    for k in 0..8 {
        pack.extend(std::iter::repeat((crate::pvm::POTIONS[k][0], 1)).take(potions[k].max(0) as usize));
    }
    pack.extend(std::iter::repeat((b.food, 1)).take(b.foods.max(0) as usize));
    pack.extend(std::iter::repeat((crate::pvm::COMBO, 1)).take(b.combos.max(0) as usize));
    if pack.len() > 28 {
        return None;
    }
    let pad = |v: &[i32]| -> [i32; 14] { std::array::from_fn(|i| v.get(i).copied().unwrap_or(0)) };
    let kit: &'static crate::pvm::Kit = Box::leak(Box::new(crate::pvm::Kit { ranged, main, special, spec_cost, boost, potions, foods: b.foods.max(1), combos: b.combos.max(1), worn: pad(&worn), ammo,
        packed: std::array::from_fn(|k| runes.get(k).copied().unwrap_or((0, 0))), levels: b.stats, second: [(0, 0); 2], switch: false, spell }));
    let mut gear: Vec<i32> = Vec::new();
    for id in worn.iter().chain(&main).chain(&special).copied().filter(|&id| id > 0) {
        if !gear.contains(&id) {
            gear.push(id);
        }
    }
    // a kit's own potions, a combat potion on the super attack's head (Boss.drinks)
    let mut drinks: Vec<Vec<Vec<i32>>> = crate::pvm::POTIONS.iter().map(|p| vec![p.to_vec()]).collect();
    drinks[0].push(crate::floor::COMBAT.to_vec());
    // Boss.brought's eats: the sharks a beast of burden gives up and the floor's manta rays, then its own food
    let mut eats = vec![crate::duel::SHARK, 391];
    if !eats.contains(&b.food) {
        eats.push(b.food);
    }
    Some(Own { name: "brought".to_string(), worn_in: worn, inv_in: pack.clone(), kit, gear, eats, pack: std::array::from_fn(|s| pack.get(s).copied().unwrap_or((0, 0))), drinks,
        gwd: by_slots(kit), brings: Some(brings) })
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
