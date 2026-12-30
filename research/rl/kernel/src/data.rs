//! The engine's tables as its own test writes them (tests/golden/duel_data.txt and scripted_data.txt, KernelGoldenTest's
//! -Dkernel.regen): items from the cache, the prayer book, the cast head's spells; for the scripted bots' kits each
//! item's weight and ammunition, a Barrows piece's worn states, the bots' spells and the staves that stand in for runes.

use std::sync::OnceLock;

/// Skills in the table's order: attack, defence, strength, hitpoints, ranged, prayer, magic (the engine's ids 0-6).
pub const ATT: usize = 0;
pub const DEF: usize = 1;
pub const STR: usize = 2;
pub const HP: usize = 3;
pub const RNG: usize = 4;
pub const PRAY: usize = 5;
pub const MAG: usize = 6;

#[derive(Clone, Debug, Default)]
pub struct Item {
    pub id: i32,
    pub slot: i32,
    pub speed: i32,
    pub two_handed: bool,
    pub stackable: bool,
    /// the weapon's first attack style (WeaponInterface): style and bonus type
    pub style0: i32,
    pub bonus0: i32,
    pub ammo_slot: i32,
    pub drop_ammo: bool,
    /// as ammunition (Ammunition): its poison's severity (0 none) and its enchanted bolt's effect (BoltEffect's ordinal, -1 none)
    pub ammo_poison: i32,
    pub bolt: i8,
    pub req: [i32; 7],
    pub bonus: [i32; 15],
    /// what a held weapon is by its name (Pvp.kit): 0 melee, 1 ranged, 2 magic; -1 for no weapon
    pub kind: i32,
    /// a poisoned melee weapon's severity by its name, -1 for none
    pub poison: i32,
    /// a ranged weapon's kind (Weapon.WeaponType: 0 default, 1 crossbow, 2 double shot, 3 thrown, 4 degrading), -1 for none
    pub wtype: i32,
    /// what a ranged weapon shoots
    pub ammo: Vec<i32>,
    pub weight: f64,
    /// its weapon interface (91: thrown)
    pub iface: i32,
    /// its worn model (maleWornModelId1; 0 where its table leaves it out)
    pub model: i32,
    /// what its first use in a fight turns it into (a Barrows piece's "100"), 0 for none
    pub wears_to: i32,
    /// the Barrows set it is a piece of (ArmourSet's ordinal: 0 Ahrim, 1 Dharok, 2 Guthan, 3 Karil, 4 Torag, 5 Verac) and its place in it, -1 for none
    pub set: i32,
    pub piece: i32,
}

#[derive(Clone, Debug, Default)]
pub struct Prayer {
    pub level: i32,
    pub drain: f64,
    pub def_req: i32,
    pub restriction: i32,
    pub second: i32,
    pub bonuses: Vec<(usize, f64)>,
}

#[derive(Clone, Debug, Default)]
pub struct Spell {
    pub level: i32,
    pub kind: i32,
    pub runes: Vec<(i32, i32)>,
    /// its base damage (the hit is drawn below this + 1)
    pub base: i32,
    pub ancient: bool,
    /// an ice spell freezes, a blood spell heals
    pub ice: bool,
    pub blood: bool,
    /// the experience a cast gives whatever it hits
    pub xp: f64,
    /// a binding spell's hold (BindSpell.fireEffect: the victim's movement locked this many ticks; 0 for any other), and
    /// whether it holds with no hit (Bind's own: its landed hit is dropped)
    pub bind: i32,
    pub no_hit: bool,
    /// its id in its book (SpellBook's), as the engine registers it
    pub id: i32,
}

/// ArmourSet's pieces as they come new: helm, weapon, body, legs.
pub const SETS: [[i32; 4]; 6] = [[4708, 4710, 4712, 4714], [4716, 4718, 4720, 4722], [4724, 4726, 4728, 4730], [4732, 4734, 4736, 4738], [4745, 4747, 4749, 4751], [4753, 4755, 4757, 4759]];

/// A monster as a spawn configures it (NPC.initConfig, configure): npc_data.txt's line.
#[derive(Clone, Debug, Default)]
pub struct Npc {
    pub id: i32,
    pub size: i32,
    pub hp: i32,
    /// levels by ATT..MAG (Hitpoints and Prayer as the engine's table has them)
    pub levels: [i32; 7],
    pub bonus: [i32; 15],
    pub speed: i32,
    /// its attack style's bonus type: the highest of its stab, slash and crush attack bonuses
    pub bonus_type: i32,
    /// the style it fights in (CombatStyle: 0 melee, 1 ranged, 2 magic)
    pub style: i32,
    /// a Fight Cave monster's top hit (the cave has its own table), 0 for any other
    pub max_hit: i32,
    /// BaneWeapons.isFiery: enchanted pearl bolts do more to it
    pub fiery: bool,
}

pub struct Data {
    pub items: Vec<Item>,
    /// the monsters of the ported fights
    pub npcs: Vec<Npc>,
    index: Vec<i16>,
    pub prayers: Vec<Prayer>,
    /// the cast head's spells in its order: ice barrage, blood barrage, ice blitz
    pub spells: Vec<Spell>,
    /// the bots' spells, best first as they try them: the Ancient book's eight, then the standard book's eight; then the
    /// mage head's other standard spells (the arms: KernelGoldenTest.MACRO_SPELLS, duel::CASTS)
    pub casts: Vec<Spell>,
    /// the staves that stand in for a rune
    pub staves: Vec<(i32, Vec<i32>)>,
    /// the duel play area's ground, 128 x 128 from (-48, -68) of the fight zone's middle: clip and projectile flags
    clip: Vec<i32>,
    pclip: Vec<i32>,
    none: Item,
}

impl Data {
    pub fn npc(&self, id: i32) -> &Npc {
        self.npcs.iter().find(|m| m.id == id).expect("a monster of npc_data.txt")
    }
    pub fn item(&self, id: i32) -> &Item {
        match self.index.get(id as usize) {
            Some(&i) if i >= 0 => &self.items[i as usize],
            _ => &self.none,
        }
    }
    /// A tile's clip flag by its x and y from the fight zone's middle; -1 (every way shut) off the play area's map.
    #[inline]
    pub fn clip(&self, x: i32, y: i32) -> i32 {
        let (i, j) = (x + 48, y + 68);
        if i < 0 || j < 0 || i >= 128 || j >= 128 { -1 } else { self.clip[(i * 128 + j) as usize] }
    }
    #[inline]
    pub fn pclip(&self, x: i32, y: i32) -> i32 {
        let (i, j) = (x + 48, y + 68);
        if i < 0 || j < 0 || i >= 128 || j >= 128 { -1 } else { self.pclip[(i * 128 + j) as usize] }
    }
}

pub fn data() -> &'static Data {
    static D: OnceLock<Data> = OnceLock::new();
    D.get_or_init(|| {
        // the wilderness task's own pieces (its tablet, runes and glories: KernelWildGoldenTest's item lines)
        let wild: String = include_str!("../tests/golden/wild_data.txt").lines().filter(|l| l.starts_with("item ")).map(|l| format!("{l}\n")).collect();
        // the Fight Pit's Tokkul (KernelPitGoldenTest's item line)
        let pit: String = include_str!("../tests/golden/pit_data.txt").lines().filter(|l| l.starts_with("item ")).map(|l| format!("{l}\n")).collect();
        // Castle Wars' cloaks, hoods, standards, bandages and ticket (KernelCastleWarsGoldenTest's item lines)
        let cw: String = include_str!("../tests/golden/castlewars_data.txt").lines().filter(|l| l.starts_with("item ") || l.starts_with("more ")).map(|l| format!("{l}\n")).collect();
        // Stealing Creation's clay items and its clay familiars (KernelStealingCreationGoldenTest's item, more and npc lines)
        let sc: String = include_str!("../tests/golden/sc_data.txt").lines().filter(|l| l.starts_with("item ") || l.starts_with("more ") || l.starts_with("npc ")).map(|l| format!("{l}\n")).collect();
        let base = [include_str!("../tests/golden/duel_data.txt"), include_str!("../tests/golden/scripted_data.txt"), include_str!("../tests/golden/npc_data.txt"), &wild, &pit, &cw, &sc].concat();
        // the boss_pvm lairs' monsters and the kits' items the tables above lack (a lair data file's npc and item lines)
        let id = |l: &str| -> String { l.split_whitespace().take(2).collect::<Vec<_>>().join(" ") };
        let table = |l: &&str| l.starts_with("item ") || l.starts_with("npc ");
        let mut known: std::collections::HashSet<String> = base.lines().filter(table).map(id).collect();
        let lairs: String = [include_str!("../tests/golden/kq_data.txt"), include_str!("../tests/golden/dks_data.txt"), include_str!("../tests/golden/corp_data.txt"), include_str!("../tests/golden/kbd_data.txt"), include_str!("../tests/golden/mole_data.txt"), include_str!("../tests/golden/chaos_data.txt"), include_str!("../tests/golden/caves_data.txt"), include_str!("../tests/golden/boss_kits.txt"), include_str!("../tests/golden/familiar_data.txt"),
            include_str!("../tests/golden/kk_data.txt"), include_str!("../tests/golden/six_data.txt"), include_str!("../tests/golden/zuk_data.txt"),
            include_str!("../tests/golden/inferno_data.txt")]
            .iter().flat_map(|t| t.lines()).filter(table).filter(|l| known.insert(id(l))).map(|l| format!("{l}\n")).collect();
        // Fist of Guthix's own items (the stone, bandages, orb, the game's runes) and their weights, after everything else
        let fog = include_str!("../tests/golden/fog_data.txt");
        let fog_items: String = fog.lines().filter(|l| l.starts_with("item ") && known.insert(id(l))).chain(fog.lines().filter(|l| l.starts_with("more "))).map(|l| format!("{l}\n")).collect();
        // R25's kits' items the tables above lack (KernelGoldenTest's kits_data.txt), and their weights, ammunition and interfaces
        let kits = include_str!("../tests/golden/kits_data.txt");
        let added: Vec<&str> = kits.lines().filter(|l| l.starts_with("item ") && known.insert(id(l))).collect();
        let ids: std::collections::HashSet<&str> = added.iter().filter_map(|l| l.split_whitespace().nth(1)).collect();
        let more = kits.lines().filter(|l| l.starts_with("more ") && l.split_whitespace().nth(1).is_some_and(|k| ids.contains(k)));
        let kit_items: String = added.iter().copied().chain(more).map(|l| format!("{l}\n")).collect();
        // R10: the own kits' items the tables above lack (KernelOwnKitGoldenTest's own_kits.txt), the same way
        let own = [include_str!("../tests/golden/own_kits.txt"), include_str!("../tests/golden/specials_data.txt")].concat(); // and every special weapon's and bolt's (KernelDrawnGoldenTest's specials_data.txt)
        let added: Vec<&str> = own.lines().filter(|l| l.starts_with("item ") && known.insert(id(l))).collect();
        let ids: std::collections::HashSet<&str> = added.iter().filter_map(|l| l.split_whitespace().nth(1)).collect();
        let more = own.lines().filter(|l| l.starts_with("more ") && l.split_whitespace().nth(1).is_some_and(|k| ids.contains(k)));
        let own_items: String = added.iter().copied().chain(more).map(|l| format!("{l}\n")).collect();
        // every equippable item the tables above lack (a bring-your-own kit wears any: KernelAnyGearGoldenTest's gear_data.txt)
        let gear = include_str!("../tests/golden/gear_data.txt");
        let added: Vec<&str> = gear.lines().filter(|l| l.starts_with("item ") && known.insert(id(l))).collect();
        let ids: std::collections::HashSet<&str> = added.iter().filter_map(|l| l.split_whitespace().nth(1)).collect();
        let more = gear.lines().filter(|l| l.starts_with("more ") && l.split_whitespace().nth(1).is_some_and(|k| ids.contains(k)));
        let gear_items: String = added.iter().copied().chain(more).map(|l| format!("{l}\n")).collect();
        parse(&[base, lairs, fog_items, kit_items, own_items, gear_items].concat())
    })
}

fn parse(text: &str) -> Data {
    let mut d = Data { items: Vec::new(), npcs: Vec::new(), index: vec![-1; 32768], prayers: Vec::new(), spells: Vec::new(), casts: Vec::new(), staves: Vec::new(), clip: vec![0; 128 * 128], pclip: vec![0; 128 * 128], none: Item { slot: -1, speed: 4, ammo_slot: -1, kind: -1, poison: -1, wtype: -1, set: -1, piece: -1, bolt: -1, ..Default::default() } };
    for line in text.lines() {
        let t: Vec<&str> = line.split_whitespace().collect();
        let n = |k: usize| -> i32 { t[k].parse().unwrap() };
        match t.first().copied() {
            Some("item") => {
                let name = t[35].to_lowercase();
                let slot = n(2);
                let kind = if slot != 3 {
                    -1
                } else if ["bow", "dart", "knife", "javelin", "thrownaxe"].iter().any(|s| name.contains(s)) {
                    1
                } else if name.contains("staff") || name.contains("wand") {
                    2
                } else {
                    0
                };
                let poison = if name.contains("(p++") || name.contains("(s)") || name.contains("(kp)") {
                    30
                } else if name.contains("(p+)") {
                    25
                } else if name.contains("(p)") {
                    20
                } else {
                    -1
                };
                let mut it = Item { id: n(1), slot, speed: n(3), two_handed: n(4) == 1, stackable: n(5) == 1, style0: n(6), bonus0: n(7), ammo_slot: n(8), wtype: n(9), drop_ammo: n(10) == 1, ammo_poison: n(11), bolt: n(12) as i8, kind, poison, set: -1, piece: -1, ..Default::default() };
                for k in 0..7 {
                    it.req[k] = n(13 + k);
                }
                for k in 0..15 {
                    it.bonus[k] = n(20 + k);
                }
                d.index[it.id as usize] = d.items.len() as i16;
                d.items.push(it);
            }
            Some("prayer") => {
                let bonuses = if t[7] == "-" { Vec::new() } else { t[7..t.len() - 1].iter().map(|b| { let (s, v) = b.split_once(':').unwrap(); (s.parse().unwrap(), v.parse().unwrap()) }).collect() };
                d.prayers.push(Prayer { level: n(2), drain: t[3].parse().unwrap(), def_req: n(4), restriction: n(5), second: n(6), bonuses });
            }
            Some("spell") => {
                let runes = t[4].split(',').map(|r| { let (a, b) = r.split_once(':').unwrap(); (a.parse().unwrap(), b.parse().unwrap()) }).collect();
                d.spells.push(Spell { level: n(2), kind: n(3), runes, base: [30, 29, 26][d.spells.len()], ancient: true, ice: d.spells.len() != 1, blood: d.spells.len() == 1, xp: [52.0, 51.0, 46.0][d.spells.len()], id: n(1), ..Default::default() });
            }
            Some("cast") => {
                let runes = t[6].split(',').map(|r| { let (a, b) = r.split_once(':').unwrap(); (a.parse().unwrap(), b.parse().unwrap()) }).collect();
                // BindSpell's holds by its spell id: bind 9 ticks (and no hit), snare 17, entangle 25
                let bind = if t[7] == "BindSpell" { match n(2) { 30 => 17, 56 => 25, _ => 9 } } else { 0 };
                d.casts.push(Spell { level: n(3), kind: n(4), runes, base: n(5), ancient: n(1) == 1, ice: t[7] == "IceSpells", blood: t[7] == "BloodSpells", xp: t[8].parse().unwrap(), bind, no_hit: bind == 9, id: n(2) });
            }
            Some("npc") => {
                let mut m = Npc { id: n(1), size: n(2), hp: n(3), speed: n(26), bonus_type: n(28), style: n(29), max_hit: n(30), ..Default::default() };
                let name = t[31..].join(" ").to_lowercase();
                m.fiery = matches!(&name[..], "fire elemental" | "fire giant" | "pyrefiend" | "king black dragon") || name.ends_with(" dragon");
                for k in 0..7 {
                    m.levels[k] = n(4 + k);
                }
                for k in 0..15 {
                    m.bonus[k] = n(11 + k);
                }
                d.npcs.push(m);
            }
            Some("staff") => d.staves.push((n(1), t[2..].iter().map(|x| x.parse().unwrap()).collect())),
            Some("more") => {
                let at = d.index[n(1) as usize] as usize;
                d.items[at].weight = t[2].parse().unwrap();
                d.items[at].ammo = if t[3] == "-" { Vec::new() } else { t[3].split(',').map(|x| x.parse().unwrap()).collect() };
                d.items[at].iface = n(4);
                d.items[at].model = t.get(6).map_or(0, |m| m.parse().unwrap());
            }
            Some("worn") => {
                let ids: Vec<i32> = t[2..].iter().map(|x| x.parse().unwrap()).collect();
                d.items[d.index[ids[0] as usize] as usize].wears_to = ids[1];
                if let Some((set, piece)) = SETS.iter().enumerate().find_map(|(s, ps)| ps.iter().position(|&p| p == ids[0]).map(|k| (s, k))) {
                    for &id in &ids[..5] {
                        let at = d.index[id as usize] as usize;
                        (d.items[at].set, d.items[at].piece) = (set as i32, piece as i32);
                    }
                }
            }
            Some("clip") => {
                for y in n(2)..=n(3) {
                    let at = ((n(1) + 48) * 128 + y + 68) as usize;
                    d.clip[at] = u32::from_str_radix(t[4], 16).unwrap() as i32;
                    d.pclip[at] = u32::from_str_radix(t[5], 16).unwrap() as i32;
                }
            }
            _ => {}
        }
    }
    d
}
