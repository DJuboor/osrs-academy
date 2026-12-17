//! The wide gear draw: a side's loadout drawn from the gear and levels players and our bots fight in, not only
//! the kit table, so one policy fights in any gear it wears. Five parts, evenly: duel_mixed's four builds varied (the
//! table's draw), any kit of the table varied, a Duel Arena bot's dress (scripted::dress: Gear.dress at the crowd's
//! levels, its food), a kit of the table with pieces swapped for others of their slot and style that its levels
//! wear, and the main kit in the tier-90 gear (tier90). Every loadout is one the engine equips at those levels: each piece's requirements, the quests its pieces ask
//! (QUESTS, set done as a fixture sets them) and the book its spells need. HELD_OUT's pieces never appear in WIDE's
//! draws and appear in every HELD draw (the held-out eval); BOTS is the bots' dress alone (the bot-gear eval). The
//! draws are for the space with the arms open (Cfg.arms: every special, every spell of either book): a bot mage on
//! the standard book has nothing to cast without them.
//!
//! A drawn loadout is named DRAWN (none of the kit entry's builds) and travels as text (`Build::text`, `parse`):
//! env_reset's kits entry that names no kit, the golden files' loadouts (drawn_kits.txt) and the trainers' evals.

use super::engine::{it, spell_def};
use super::space::Layout;
use super::*;
use crate::rng::Tlr;

/// Cfg.gear's draws.
pub const TABLE: u8 = 0;
pub const WIDE: u8 = 1;
pub const HELD: u8 = 2;
pub const BOTS: u8 = 3;
/// A drawn loadout's name: none of the kit entry's builds (the kit id 4, a scripted side's and the own challenger's).
pub const DRAWN: u8 = 4;

/// The kits the table parts draw from: the duel kits, ids 0-23 but 4 (not Stealing Creation's skilling role kits from 24).
const KITS: [u8; 23] = [0, 1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23];
/// Melee weapons a swap draws a main weapon from (none a special of the melee head's).
const MELEE: [i32; 11] = [4151, 4587, 1333, 1331, 1329, 1305, 1303, 1434, 13923, 11716, 16015];
/// Ranged weapons and the ammunition each is drawn with.
const RANGED: [(i32, i32); 6] = [(9185, 9243), (861, 892), (11235, 11212), (4934, 4740), (853, 890), (16012, 9243)];
/// Pvp.equipMage's runes, a bot mage's: air, water, earth, fire, chaos, death, blood, 2000 each.
pub const BOT_RUNES: [(i32, i32); 7] = [(556, 2000), (555, 2000), (557, 2000), (554, 2000), (562, 2000), (560, 2000), (565, 2000)];
/// Staves (the Ancient book's barrages are cast from any).
const STAVES: [i32; 4] = [4675, 1401, 1393, 4862];
/// Pieces a swap draws from, each with the style it is worn for (0 melee, 1 ranged, 2 magic, 3 any). Barrows pieces
/// in their worn state ("100"), as a player who has fought in them has them: a new one turns into it at its first
/// swing, which a set switch would then no longer find.
const PIECES: &[(i32, u8)] = &[
    // head
    (10828, 0), (3751, 0), (1163, 0), (1149, 0), (4880, 0), (4952, 0), (4976, 0), (4904, 0), (3749, 1), (1169, 1), (4928, 1), (4089, 2), (4856, 2),
    (16006, 0), (11718, 1), (16009, 2),
    // cape
    (6570, 3), (6568, 3), (2412, 3), (2413, 3), (2414, 3), (10499, 1), (1052, 3), (1019, 3),
    // neck
    (6585, 3), (1712, 3), (1725, 0), (1727, 2), (1731, 3),
    // body
    (10551, 0), (1127, 0), (3140, 0), (11724, 0), (1113, 0), (4892, 0), (4964, 0), (4988, 0), (4916, 0), (2503, 1), (2501, 1), (1135, 1), (4940, 1),
    (4091, 2), (6916, 2), (4868, 2), (1035, 2), (16007, 0), (14479, 0), (11720, 1), (16010, 2),
    // shield
    (8850, 0), (14670, 0), (14671, 0), (1201, 0), (1187, 0), (6889, 2), (13734, 3), (13736, 3), (13738, 2), (13740, 3), (13742, 3), (13744, 3), (11283, 3),
    // legs
    (1079, 0), (4087, 0), (11726, 0), (4898, 0), (4970, 0), (4994, 0), (4922, 0), (2497, 1), (2495, 1), (1099, 1), (4946, 1), (4093, 2), (6924, 2),
    (4874, 2), (1033, 2), (16008, 0), (11722, 1), (16011, 2),
    // hands
    (7462, 3), (7461, 0), (7460, 0), (2491, 1), (1059, 3), (4095, 2), (1063, 1), (16013, 1),
    // feet
    (11732, 0), (3105, 3), (4131, 0), (2577, 1), (4097, 2),
    // ring
    (6737, 0), (6735, 0), (6733, 1), (6731, 2), (2550, 3),
];
/// The held-out pieces: Torag's and Karil's sets (new and worn). The avernic defender is not one, so the
/// training draws show the game's best defender.
pub const HELD_OUT: [i32; 16] = [4745, 4747, 4749, 4751, 4952, 4958, 4964, 4970, 4732, 4734, 4736, 4738, 4928, 4934, 4940, 4946];
/// The quest each piece asks before it can be worn (ItemQuestRequirementListener), by the engine's Quests name.
const QUESTS: [(i32, &str); 33] = [(1215, "LOST_CITY"), (1231, "LOST_CITY"), (5680, "LOST_CITY"), (5698, "LOST_CITY"), (1305, "LOST_CITY"), (4587, "MONKEY_MADNESS"), (4675, "DESERT_TREASURE"),
    (1127, "DRAGON_SLAYER"), (1135, "DRAGON_SLAYER"), (3751, "THE_FREMENNIK_TRIALS"), (3749, "THE_FREMENNIK_TRIALS"), (10828, "THE_FREMENNIK_ISLES"),
    (10499, "ANIMAL_MAGNETISM"), (1052, "LEGENDS_QUEST"), (1187, "LEGENDS_QUEST"), (7462, "RECIPE_FOR_DISASTER"), (3105, "DEATH_PLATEAU"), (13734, "SUMMERS_END"), (13736, "SUMMERS_END"), (13738, "SUMMERS_END"), (13740, "SUMMERS_END"),
    (13742, "SUMMERS_END"), (13744, "SUMMERS_END"),
    (1434, "HEROES_QUEST"), (1377, "HEROES_QUEST"), (3204, "REGICIDE"), (6746, "SHADOW_OF_THE_STORM"), (11061, "ANOTHER_SLICE_OF_HAM"),
    // the bone daggers' and the Dorgeshuun crossbow's specials, which ask Death to the Dorgeshuun done
    (8872, "DEATH_TO_THE_DORGESHUUN"), (8874, "DEATH_TO_THE_DORGESHUUN"), (8876, "DEATH_TO_THE_DORGESHUUN"), (8878, "DEATH_TO_THE_DORGESHUUN"), (8880, "DEATH_TO_THE_DORGESHUUN")];

/// What a food heals (the engine's: the kits' and the bots' foods), 0 for anything else.
pub fn heal(id: i32) -> i32 {
    match id {
        SHARK => 20,
        373 => 14,
        379 => 12,
        333 => 7,
        KARAMBWAN => 18,
        _ => 0,
    }
}

/// A side's loadout drawn as `mode` says, from the pair's generator.
pub fn draw(r: &mut JavaRandom, mode: u8) -> Build {
    if mode == TABLE {
        let n = r.next_int(4);
        return kit(n as u8).vary(r);
    }
    loop {
        let part = match mode { BOTS => 2, HELD => 2 + r.next_int(2), _ => r.next_int(5) };
        let b = match part {
            0 => { let n = r.next_int(4); Some(kit(n as u8).vary(r)) }
            1 => { let n = KITS[r.next_int(KITS.len() as i32) as usize]; Some(kit(n).vary(r)) }
            2 => bot(r),
            3 => swapped(r),
            _ => Some(tier90(r)),
        };
        let Some(b) = b.filter(valid) else { continue };
        let held = b.kit_items().chain(b.quiver().map(|q| q.0)).any(|id| HELD_OUT.contains(&id));
        if (mode == WIDE && held) || (mode == HELD && !held) {
            continue;
        }
        return b;
    }
}

/// The melee head's boosts a player at these Prayer levels has: Ultimate Strength and Incredible Reflexes, Superhuman
/// Strength and Improved Reflexes, Burst of Strength and Clarity of Thought, by the highest its level reaches.
fn boosts(prayer: i32) -> ([u8; 2], usize) {
    match prayer {
        34.. => ([P_ULTIMATE_STRENGTH, P_INCREDIBLE_REFLEXES], 2),
        16.. => ([P_SUPERHUMAN_STRENGTH, P_IMPROVED_REFLEXES], 2),
        7.. => ([1, 2], 2),
        _ => ([0, 0], 0),
    }
}

/// A Barrows piece as worn ("100"), anything else as it is.
fn worn(id: i32) -> i32 {
    match it(id).wears_to {
        0 => id,
        w => w,
    }
}

/// A Duel Arena bot's dress (scripted::dress) as a side its acts play fights it: what it wears, its special's weapon
/// carried, its food, the prayers its levels reach; each level raised to what its pieces ask.
fn bot(r: &mut JavaRandom) -> Option<Build> {
    let mut t = Tlr { s: (r.next_int(i32::MAX) as u64) << 31 ^ r.next_int(i32::MAX) as u64 };
    let (role, mut lv, equip, spec, (food, foods)) = crate::scripted::dress(&mut t);
    let worn: Vec<i32> = equip[..13].iter().filter(|s| s.n > 0).map(|s| worn(s.id)).collect();
    let quiver = if equip[13].n > 0 { (equip[13].id, equip[13].n) } else { (0, 0) };
    for id in worn.iter().copied().chain([spec, quiver.0]).filter(|&id| id > 0) {
        for s in 0..7 {
            lv[s] = lv[s].max(it(id).req[s]);
        }
    }
    let (boosts, nboosts) = boosts(lv[PRAY]);
    // a mage (Pvp.equipMage): the Ancient book with an ancient staff and 58 Magic, the bots' seven runes; Mystic Might its prayer
    let mage = role == crate::scripted::MAGE;
    let mut more_runes = [(0, 0); 10];
    if mage {
        more_runes[..BOT_RUNES.len()].copy_from_slice(&BOT_RUNES);
    }
    Some(Build { name: DRAWN, stats: lv, sets: [set(&worn), [0; 12], [0; 12], [0; 12]], nsets: 1, items: if spec > 0 { set(&[spec]) } else { [0; 12] }, food, foods, combo: KARAMBWAN,
        combos: 0, pots: [0; 6], npots: 6, boosts, nboosts, eagle: lv[PRAY] >= 44, mystic: mage && lv[PRAY] >= 45, smite: lv[PRAY] >= 52, ammo: quiver.0 > 0, runes: false,
        ancient: mage && equip[3].id == 4675 && lv[MAG] >= 58, tier_down: false, lunar: false, curses: false, quiver, more_runes })
}

/// How many of rune `id` a loadout starts with: the barrages', Vengeance's and its other runes.
fn carries(b: &Build, id: i32) -> i32 {
    let barrages = if b.runes { &RUNES[..] } else { &[] };
    let lunar = if b.lunar { &LUNAR_RUNES[..] } else { &[] };
    barrages.iter().chain(lunar).chain(&b.more_runes).filter(|r| r.0 == id).map(|r| r.1).sum()
}

/// Whether a mage head spell would go out from a loadout as it starts (the arms: the barrages, then CASTS): its
/// book, its static Magic, each rune carried or stood in for by the magic set's staff.
fn casts_any(b: &Build, lay: &Layout) -> bool {
    let staff = lay.loads[0].as_ref().and_then(|l| l.ids[..l.n].iter().copied().find(|&id| it(id).slot == 3)).unwrap_or(0);
    let stands = |rune: i32| data().staves.iter().any(|(r, staves)| *r == rune && staves.contains(&staff));
    [0, 1].iter().chain(CASTS.iter().flat_map(|c| c.iter())).any(|&k| {
        let sp = spell_def(k);
        sp.ancient == b.ancient && (sp.ancient || !b.lunar) && b.stats[MAG] >= sp.level && sp.runes.iter().all(|&(id, n)| stands(id) || carries(b, id) >= n)
    })
}

/// The style a piece is worn for (PIECES'), 3 (any) for one it does not list.
fn style(id: i32) -> u8 {
    PIECES.iter().find(|p| p.0 == id).map_or(3, |p| p.1)
}

/// A piece in [id]'s place that [b]'s levels wear: of its slot and style (a weapon of its kind, a staff or a melee
/// weapon taking as many hands), and for a ranged weapon the ammunition it is drawn with; none when nothing else fits.
fn like(r: &mut JavaRandom, id: i32, b: &Build) -> Option<(i32, i32)> {
    let wears = |c: i32| c != id && (0..7).all(|s| it(c).req[s] <= b.stats[s]);
    let d = it(id);
    let got: Vec<(i32, i32)> = if d.slot == 3 {
        match d.kind {
            0 => MELEE.iter().filter(|&&c| it(c).two_handed == d.two_handed && wears(c)).map(|&c| (c, 0)).collect(),
            1 => RANGED.iter().filter(|&&(c, a)| wears(c) && wears(a)).copied().collect(),
            2 => STAVES.iter().filter(|&&c| it(c).two_handed == d.two_handed && wears(c)).map(|&c| (c, 0)).collect(),
            _ => Vec::new(),
        }
    } else {
        let st = style(id);
        PIECES.iter().filter(|p| it(p.0).slot == d.slot && (st == 3 || p.1 == 3 || p.1 == st) && wears(p.0)).map(|p| (p.0, 0)).collect()
    };
    (!got.is_empty()).then(|| got[r.next_int(got.len() as i32) as usize])
}

/// A kit of the table, varied, with each of its pieces (but the melee head's specials' weapons) swapped a third of the
/// time for one `like` draws, the same piece in every set it is in.
fn swapped(r: &mut JavaRandom) -> Option<Build> {
    let n = KITS[r.next_int(KITS.len() as i32) as usize];
    let mut b = kit(n).vary(r);
    b.quiver = b.quiver().unwrap_or((0, 0));
    let mut ids: Vec<i32> = Vec::new();
    for id in b.kit_items() {
        if !ids.contains(&id) && !SPECS.contains(&id) {
            ids.push(id);
        }
    }
    let mut swaps: Vec<(i32, i32)> = Vec::new();
    for id in ids {
        if r.next_int(3) == 0 {
            if let Some((c, ammo)) = like(r, id, &b) {
                swaps.push((id, c));
                if ammo > 0 {
                    b.quiver = (ammo, 100);
                    b.ammo = true;
                }
            }
        }
    }
    let swap = |x: &mut i32| if let Some(s) = swaps.iter().find(|s| s.0 == *x) { *x = s.1 };
    b.sets.iter_mut().flatten().for_each(swap);
    b.items.iter_mut().for_each(swap);
    (b.name, b.tier_down) = (DRAWN, false);
    Some(b)
}

/// The main kit (duel_mixed's 3, every level 99) in the tier-90 gear, varied: a drygore of the three for its whip
/// (every set and the pack), in the melee set its off-hand (one time in two), the malevolent kiteshield or the Elysian
/// for the dragonfire shield, and each malevolent piece for the helm, body and legs it replaces one time in two. Its
/// levels vary no lower than the pieces' 90s (Build::floor).
fn tier90(r: &mut JavaRandom) -> Build {
    let mut b = kit(3);
    let k = r.next_int(3) as usize;
    let mut swaps = vec![(WHIP, crate::formulas::DRYGORES[k])];
    for (from, to) in [(10828, crate::formulas::MALEVOLENT[0]), (11724, crate::formulas::MALEVOLENT[1]), (11726, crate::formulas::MALEVOLENT[2])] {
        if r.next_int(2) == 0 {
            swaps.push((from, to));
        }
    }
    let shield = match r.next_int(4) { 0 | 1 => crate::formulas::OFF_HANDS[k], 2 => crate::formulas::KITESHIELDS[0], _ => crate::formulas::ELYSIAN };
    let swap = |x: &mut i32| if let Some(s) = swaps.iter().find(|s| s.0 == *x) { *x = s.1 };
    b.sets.iter_mut().flatten().for_each(swap);
    b.items.iter_mut().for_each(swap);
    let melee = (0..b.nsets).find(|&s| b.set(s).contains(&crate::formulas::DRYGORES[k])).expect("the main kit's melee set");
    for x in b.sets[melee].iter_mut().filter(|x| **x != 0 && it(**x).slot == 5) {
        *x = shield;
    }
    let mut b = b.vary(r);
    (b.name, b.tier_down) = (DRAWN, false);
    b
}

/// A loadout the engine fights in as the space plays it with the arms open (the draws are for them): every piece in
/// the item table and worn at its levels, the ammunition the ranged set shoots, room for what it carries, something to
/// attack with, a mage head spell's book, runes and level wherever it has a staff's set.
pub fn valid(b: &Build) -> bool {
    let ids: Vec<i32> = b.kit_items().chain(b.quiver().map(|q| q.0)).collect();
    if ids.iter().any(|&id| it(id).id != id || (0..7).any(|s| it(id).req[s] > b.stats[s])) {
        return false;
    }
    let lay = Layout::of(b);
    if let (Some(l), Some((ammo, _))) = (&lay.loads[1], b.quiver()) {
        if l.ids[..l.n].iter().any(|&id| it(id).slot == 3 && !it(id).ammo.is_empty() && !it(id).ammo.contains(&ammo)) {
            return false;
        }
    }
    let mut carried: Vec<i32> = Vec::new();
    for id in (1..b.nsets).flat_map(|k| b.set(k).iter().copied()).chain(b.items.iter().copied().filter(|&x| x != 0)) {
        if !b.set(0).contains(&id) && !carried.contains(&id) {
            carried.push(id);
        }
    }
    let more = b.more_runes.iter().filter(|r| r.1 > 0).count() as i32;
    let slots = carried.len() as i32 + b.pots.iter().sum::<i32>() + if b.runes { RUNES.len() as i32 } else { 0 } + if b.lunar { LUNAR_RUNES.len() as i32 } else { 0 } + more + b.foods + b.combos;
    let magic = casts_any(b, &lay);
    slots <= 28 && (lay.loads[1].is_some() || lay.loads[2].is_some() || (lay.loads[0].is_some() && magic)) && (lay.loads[0].is_none() || magic)
}

/// The quests a loadout's pieces ask (QUESTS' names, in its order).
pub fn quests(b: &Build) -> Vec<&'static str> {
    let mut out: Vec<&'static str> = Vec::new();
    for &(id, q) in &QUESTS {
        if b.kit_has(id) && !out.contains(&q) {
            out.push(q);
        }
    }
    out
}

/// Fighter.quests' bits for a drawn loadout (engine::quest_of's): Lost City for a dragon dagger or longsword, Monkey
/// Madness for a dragon scimitar, Death to the Dorgeshuun for the bone weapons' specials, Regicide for a dragon halberd,
/// Shadow of the Storm for Darklight, Another Slice of H.A.M. for the ancient mace, 128 for Heroes' Quest's dragon mace
/// and battleaxe or Legends' Quest's dragon square shield.
pub fn quest_bits(b: &Build) -> u8 {
    let q = quests(b);
    q.contains(&"LOST_CITY") as u8 | (q.contains(&"MONKEY_MADNESS") as u8) << 1 | (q.contains(&"DEATH_TO_THE_DORGESHUUN") as u8) << 2 | (q.contains(&"REGICIDE") as u8) << 3
        | (q.contains(&"SHADOW_OF_THE_STORM") as u8) << 4 | (q.contains(&"ANOTHER_SLICE_OF_HAM") as u8) << 5 | ((q.contains(&"HEROES_QUEST") || q.contains(&"LEGENDS_QUEST")) as u8) << 7
}

fn list(xs: &[i32]) -> String {
    xs.iter().map(|x| x.to_string()).collect::<Vec<_>>().join(",")
}

impl Build {
    /// The loadout as text, one token (no spaces): stats (attack, defence, strength, hitpoints, ranged, prayer, magic),
    /// the sets (set 0 worn), the carried items, food and karambwans, the potion kinds' counts (Duel.POTIONS' order),
    /// the melee head's boosts (PrayerType ordinals), Eagle Eye, Mystic Might, Smite, the ammunition, the barrages'
    /// runes, the book, and the quests its pieces ask (with Piety, the Knight Waves done); then the Ancient Curses
    /// (curses=1: its boosts are curses, and Eagle Eye, Mystic Might and Smite stand for Leech Ranged, Leech Magic and
    /// Soul Split) when it prays them, and its other runes (the arms: id x count each) when it carries any.
    pub fn text(&self) -> String {
        let book = if self.lunar { "lunar" } else if self.ancient { "ancient" } else { "modern" };
        let q = self.quiver().unwrap_or((0, 0));
        format!("stats={};sets={};items={};food={}x{};combo={}x{};pots={};boosts={};eagle={};mystic={};smite={};ammo={}x{};runes={};book={};quests={}",
            list(&self.stats), (0..self.nsets).map(|k| list(self.set(k))).collect::<Vec<_>>().join("/"), list(&self.items.iter().copied().filter(|&x| x != 0).collect::<Vec<_>>()),
            self.food, self.foods, self.combo, self.combos, list(&self.pots), list(&self.boosts[..self.nboosts].iter().map(|&x| x as i32).collect::<Vec<_>>()),
            self.eagle as i32, self.mystic as i32, self.smite as i32, q.0, q.1, self.runes as i32, book, quests(self).join(","))
            + if self.curses { ";curses=1" } else { "" }
            + &if self.more_runes[0].1 > 0 {
                format!(";more_runes={}", self.more_runes.iter().filter(|r| r.1 > 0).map(|r| format!("{}x{}", r.0, r.1)).collect::<Vec<_>>().join(","))
            } else {
                String::new()
            }
    }
}

/// A loadout from its text (Build::text), named DRAWN; None for text that is not one.
pub fn parse(text: &str) -> Option<Build> {
    let field = |k: &str| text.split(';').find_map(|f| f.strip_prefix(k).and_then(|v| v.strip_prefix('=')));
    let ints = |v: &str| -> Option<Vec<i32>> { if v.is_empty() { Some(Vec::new()) } else { v.split(',').map(|x| x.parse().ok()).collect() } };
    let pair = |v: &str| -> Option<(i32, i32)> { let (a, b) = v.split_once('x')?; Some((a.parse().ok()?, b.parse().ok()?)) };
    let stats: [i32; 7] = ints(field("stats")?)?.try_into().ok()?;
    let sets: Vec<Vec<i32>> = field("sets")?.split('/').map(ints).collect::<Option<_>>()?;
    let items = ints(field("items")?)?;
    let (food, foods) = pair(field("food")?)?;
    let (combo, combos) = pair(field("combo")?)?;
    let pots: [i32; 6] = ints(field("pots")?)?.try_into().ok()?;
    let bo = ints(field("boosts")?)?;
    let quiver = pair(field("ammo")?)?;
    let book = field("book")?;
    let more: Vec<(i32, i32)> = match field("more_runes") { Some(v) => v.split(',').map(pair).collect::<Option<_>>()?, None => Vec::new() };
    if more.len() > 10 {
        return None;
    }
    if sets.is_empty() || sets.len() > 4 || sets.iter().any(|s| s.len() > 12) || items.len() > 12 || bo.len() > 2 {
        return None;
    }
    let mut b = Build { name: DRAWN, stats, sets: [[0; 12]; 4], nsets: sets.len(), items: set(&items), food, foods, combo, combos, pots, npots: 6, boosts: [0; 2], nboosts: bo.len(),
        eagle: field("eagle")? == "1", mystic: field("mystic")? == "1", smite: field("smite")? == "1", ammo: quiver.0 > 0, runes: field("runes")? == "1",
        ancient: book == "ancient", tier_down: false, lunar: book == "lunar", curses: field("curses") == Some("1"), quiver, more_runes: [(0, 0); 10] };
    b.more_runes[..more.len()].copy_from_slice(&more);
    for (k, s) in sets.iter().enumerate() {
        b.sets[k] = set(s);
    }
    for (k, &x) in bo.iter().enumerate() {
        b.boosts[k] = x as u8;
    }
    Some(b)
}

/// A loadout text's Stealing Creation skills (`skills=`, stealingcreation::SKILLS' order); None where it names none.
pub fn skills(text: &str) -> Option<[i32; super::stealingcreation::NSKILLS]> {
    let v = text.split(';').find_map(|f| f.strip_prefix("skills="))?;
    v.split(',').map(|x| x.parse().ok()).collect::<Option<Vec<i32>>>()?.try_into().ok()
}

/// A loadout as a seat wears it: its build and its Stealing Creation skills.
pub type Loadout = (Build, Option<[i32; super::stealingcreation::NSKILLS]>);

/// The loadouts a trainer's games draw from (reset_args' pool), by bracket: each entry one seat's loadout, or a whole
/// side's, a loadout a seat.
#[derive(Debug)]
pub struct Pool {
    pub brackets: Vec<Vec<Vec<Loadout>>>,
}

impl Pool {
    /// A pool's text: an entry a line, a side's loadouts parted by `|`, the brackets by an empty line. None where a line is
    /// no loadout or a bracket is empty.
    pub fn parse(text: &str) -> Option<Pool> {
        let entry = |line: &str| line.split('|').map(|t| Some((parse(t)?, skills(t)))).collect::<Option<Vec<_>>>();
        let brackets = text.split("\n\n").map(|b| b.lines().map(entry).collect::<Option<Vec<_>>>()).collect::<Option<Vec<_>>>()?;
        (!brackets.is_empty() && brackets.iter().all(|b| !b.is_empty())).then_some(Pool { brackets })
    }
}

/// A fight's draws from a pool: its own generator (the fight's rolls stay as they are without one), the seats a kit of
/// their own fixes, and what each seat drew last (its entry's place in the pool, counted over the brackets; -1 none).
#[derive(Clone, Debug)]
pub struct Draw {
    pub pool: std::sync::Arc<Pool>,
    pub r: JavaRandom,
    pub fixed: Vec<bool>,
    pub drawn: Vec<i32>,
}

impl Fight {
    /// A new game's loadouts: a bracket, then an entry for each seat, or where the entry is a whole side's for each side.
    pub(crate) fn draw_pool(&mut self) {
        let Some(mut d) = self.pool.take() else { return };
        let n = d.fixed.len(); // its seats (a Stealing Creation game's fighters are more)
        let k = d.r.next_int(d.pool.brackets.len() as i32) as usize;
        let before: usize = d.pool.brackets[..k].iter().map(|b| b.len()).sum();
        let pool = d.pool.clone();
        let bracket = &pool.brackets[k];
        let side = |i: usize| if self.pit.is_some() { i } else if self.sc.is_some() { (i >= n / 2) as usize } else { i % 2 };
        let mut sides: Vec<(usize, usize)> = Vec::new(); // a side's entry, and its next seat
        for i in 0..n {
            let t = side(i);
            while sides.len() <= t {
                sides.push((d.r.next_int(bracket.len() as i32) as usize, 0));
            }
            let (mut e, at) = sides[t];
            if bracket[e].len() == 1 && at > 0 {
                e = d.r.next_int(bracket.len() as i32) as usize;
            }
            let place = at % bracket[e].len();
            sides[t].1 += 1;
            if !d.fixed[i] {
                (self.p[i].loadout, self.p[i].skills) = (Some(bracket[e][place].0), bracket[e][place].1);
                d.drawn[i] = (before + e) as i32;
            }
        }
        self.pool = Some(d);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Every draw of every mode is a loadout the engine fights in, its text is itself, and the held-out pieces are where
    /// their mode puts them.
    #[test]
    fn every_draw_is_a_loadout_and_the_held_out_split_holds() {
        for mode in [WIDE, HELD, BOTS] {
            let mut r = JavaRandom::new(mode as i64 + 7);
            let mut drawn = 0;
            for _ in 0..3000 {
                let b = draw(&mut r, mode);
                assert!(valid(&b), "mode {mode}: {}", b.text());
                let held = b.kit_items().chain(b.quiver().map(|q| q.0)).any(|id| HELD_OUT.contains(&id));
                assert!(mode == BOTS || held == (mode == HELD), "mode {mode}: {}", b.text());
                if b.name == DRAWN {
                    drawn += 1;
                    let back = parse(&b.text()).unwrap();
                    assert_eq!(back.text(), b.text());
                }
            }
            assert!(drawn > if mode == WIDE { 1000 } else { 2999 }, "mode {mode}: {drawn} drawn loadouts");
        }
    }

    /// The bots' draw has its mages, on either book, each with a spell to cast.
    #[test]
    fn the_bots_draw_has_mages_on_both_books() {
        let mut r = JavaRandom::new(12);
        let (mut modern, mut ancient) = (0, 0);
        for _ in 0..3000 {
            let b = draw(&mut r, BOTS);
            if b.more_runes[0].1 > 0 {
                assert!(casts_any(&b, &Layout::of(&b)), "{}", b.text());
                if b.ancient { ancient += 1 } else { modern += 1 }
            }
        }
        assert!(modern > 100 && ancient > 100, "{modern} standard and {ancient} Ancient mages");
    }

    /// The pieces a swap draws from are in the item table, each in the slot its list says.
    #[test]
    fn the_catalogue_is_the_item_tables() {
        for &id in MELEE.iter().chain(STAVES.iter()).chain(RANGED.iter().flat_map(|r| [&r.0, &r.1])).chain(PIECES.iter().map(|p| &p.0)).chain(HELD_OUT.iter()) {
            assert_eq!(it(id).id, id, "{id} is not in the item table");
        }
        for &id in MELEE.iter().chain(STAVES.iter()) {
            assert_eq!(it(id).slot, 3, "{id}");
        }
    }
}
