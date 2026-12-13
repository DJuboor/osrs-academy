//! A duel pair's scripted side (platform.rl.Scripted): a Duel Arena bot the world plays itself while its partner
//! learns. Its kit is drawn each episode as the crowd's is (DuelArenaBots.profile, Gear.dress: a role, levels from a
//! band, the gear tier those levels wear, food, a competence; or the maxed main's 99s in the top tier), from the
//! pair's own ThreadLocalRandom, draw for draw; each step it fights as Scripted.act has it: its special's switch
//! (MinigameBot.specials), its prayers (Pvp.pray), its food (Pvp.sustain), its attack or cast (Pvp.engage).
//! What the kits reach of the fight itself (bows, the standard and Ancient spells, Barrows sets, Ava's device, the
//! specials) is in duel/engine.rs beside the rest of the tick.

use crate::data::*;
use crate::duel::*;
use crate::rng::Tlr;

pub const MAIN: u8 = 0;
pub const PURE: u8 = 1;
pub const TANK: u8 = 2;
pub const RANGER: u8 = 3;
pub const MAGE: u8 = 4;

/// Scripted.ROLES and COMPETENCES (novice, average, skilled, elite), DuelArenaBots.BANDS: what an episode draws, by weight.
const ROLES: [(u8, i32); 5] = [(MAIN, 45), (PURE, 20), (TANK, 15), (RANGER, 20), (MAGE, 20)];
const COMPETENCES: [(u8, i32); 4] = [(0, 15), (1, 25), (2, 30), (3, 30)];
const BANDS: [(i32, i32); 4] = [(30, 20), (55, 30), (75, 30), (95, 20)];
/// Competence: the ticks between decisions, the hitpoint share it eats at, the share that pray, the ticks to notice a style.
const REACTION: [(i32, i32); 4] = [(4, 8), (2, 5), (1, 3), (1, 2)];
const EAT_AT: [f64; 4] = [0.30, 0.45, 0.50, 0.55];
const PRAYS: [i32; 4] = [25, 65, 92, 100];
const NOTICE: [(i32, i32); 4] = [(8, 16), (4, 9), (2, 4), (0, 1)];
/// Gear.FOOD by tier: trout, lobster, swordfish, shark.
pub const FOOD: [i32; 4] = [333, 379, 373, 385];

/// What the scripted kits reach that the four builds do not, a bit of Fight.cover each: the golden sample (KernelGoldenTest's
/// SCRIPTED_PAIRS) is one that plays them all, and the crate's test holds it to that.
pub const MECHANICS: [&str; 44] = ["a bot's melee swing", "a bow's shot", "a dark bow's two arrows", "a second arrow that misses", "Karil's crossbow", "Ava's device keeps the shot",
    "Ava's device loses it", "a standard spell", "an Ancient spell's freeze", "a blood spell's heal", "a staff in a rune's place", "a spell that splashes", "the plain dragon dagger's special",
    "Cleave", "Warstrike", "Healing Blade", "Snapshot", "Descent of Darkness", "the whip's Energy Drain", "Sever", "Shatter", "a bot's granite maul by the swing's timer",
    "the bar on with no special to swing", "Dharok's set below full hitpoints", "Verac's set through the roll", "Guthan's heal", "Ahrim's sap", "Torag's roll", "Karil's roll", "a Barrows weapon worn",
    "a Barrows weapon worn without its levels", "Barrows armour worn", "Barrows armour worn without its levels", "a level gained in the fight", "a run's two steps", "a bot eats", "an elite eats and fights on",
    "a novice forgets its food", "a bot's protection prayer", "a bot's boost", "a special's weapon refused for its quest", "a special's weapon refused for its levels", "the switch back after a special",
    "the shield back on"];
pub const M_MELEE: u64 = 1 << 0;
pub const M_BOW: u64 = 1 << 1;
pub const M_DOUBLE: u64 = 1 << 2;
pub const M_COPY: u64 = 1 << 3;
pub const M_KARIL: u64 = 1 << 4;
pub const M_AVA_KEPT: u64 = 1 << 5;
pub const M_AVA_LOST: u64 = 1 << 6;
pub const M_STANDARD: u64 = 1 << 7;
pub const M_FREEZE: u64 = 1 << 8;
pub const M_BLOOD: u64 = 1 << 9;
pub const M_STAFF: u64 = 1 << 10;
pub const M_SPLASH: u64 = 1 << 11;
pub const M_DAGGER: u64 = 1 << 12;
pub const M_CLEAVE: u64 = 1 << 13;
pub const M_WARSTRIKE: u64 = 1 << 14;
pub const M_HEALING: u64 = 1 << 15;
pub const M_SNAPSHOT: u64 = 1 << 16;
pub const M_DESCENT: u64 = 1 << 17;
pub const M_DRAIN: u64 = 1 << 18;
pub const M_SEVER: u64 = 1 << 19;
pub const M_SHATTER: u64 = 1 << 20;
pub const M_MAUL: u64 = 1 << 21;
pub const M_NO_SPECIAL: u64 = 1 << 22;
pub const M_DHAROK: u64 = 1 << 23;
pub const M_VERAC: u64 = 1 << 24;
pub const M_GUTHAN: u64 = 1 << 25;
pub const M_AHRIM: u64 = 1 << 26;
pub const M_TORAG: u64 = 1 << 27;
pub const M_KARIL_SET: u64 = 1 << 28;
pub const M_WEAPON_WORN: u64 = 1 << 29;
pub const M_WEAPON_LOST: u64 = 1 << 30;
pub const M_ARMOUR_WORN: u64 = 1 << 31;
pub const M_ARMOUR_LOST: u64 = 1 << 32;
pub const M_LEVEL: u64 = 1 << 33;
pub const M_RAN: u64 = 1 << 34;
pub const M_ATE: u64 = 1 << 35;
pub const M_ELITE_ATE: u64 = 1 << 36;
pub const M_FORGOT: u64 = 1 << 37;
pub const M_PROTECT: u64 = 1 << 38;
pub const M_BOOST: u64 = 1 << 39;
pub const M_QUEST: u64 = 1 << 40;
pub const M_LEVELS: u64 = 1 << 41;
pub const M_BACK: u64 = 1 << 42;
pub const M_SHIELD: u64 = 1 << 43;
/// The burst role's own (R22: the kernel's, no engine bot plays it, so no golden sample does; tests/burst.rs holds them):
/// a knock-out attempt begun (the special armed with the target in its KO range), and the granite maul's instant
/// special stacked onto a hit landing on the same tick.
pub const M_KO: u64 = 1 << 44;
pub const M_STACK: u64 = 1 << 45;
/// The burst role's KO range: the share of its stack's top damage (the special's and the maul's maximum hits) the
/// target's hitpoints must be at or under (R25's PvP sources: a main keeps above ~70-80 against a claws or AGS stack).
pub const KO_SHARE: f64 = 0.6;

/// env_reset's `scripted` entry as a fighter holds it: role (0-4) and competence (0-3), 7 for one drawn each episode, and maxed.
pub fn entry(role: Option<u8>, competence: Option<u8>, maxed: bool) -> i32 {
    role.unwrap_or(7) as i32 | (competence.unwrap_or(7) as i32) << 3 | (maxed as i32) << 6
}
/// The entry's burst bit (R22, the kernel's own role): a meleer that holds its energy for a knock-out (Fight::burst).
pub const BURST: i32 = 1 << 7;

/// One episode's scripted fighter: its MinigameBot's profile and memory.
#[derive(Clone, Copy, Debug)]
pub struct Bot {
    pub role: u8,
    pub competence: u8,
    pub tier: i32,
    /// the tick before which it does not decide again
    pub next_act: i32,
    /// the weapon it fights with (bot:main)
    pub main: i32,
    /// the shield a two-handed special's weapon took off
    pub shield: i32,
    /// whether it prays at all (-1: not drawn yet), and what its prayers follow
    pub prays: i8,
    pub praying: bool,
    pub seen: i8,
    pub pray_at: i32,
    /// the burst role (BURST): its special's weapon, where its stack stands (0 none, 1 the special armed, 2 the
    /// switch back due) and the tick the special was armed
    pub burst: bool,
    pub spec: i32,
    pub stack: u8,
    pub armed: i32,
}

fn pick<T: Copy>(t: &mut Tlr, items: &[(T, i32)]) -> T {
    let mut r = t.next_int(items.iter().map(|x| x.1).sum::<i32>().max(1));
    for &(x, w) in items {
        r -= w;
        if r < 0 {
            return x;
        }
    }
    items[items.len() - 1].0
}
fn any(t: &mut Tlr, items: &[i32]) -> i32 {
    items[t.next_int(items.len() as i32) as usize]
}
/// Levels.around.
fn around(t: &mut Tlr, centre: i32, spread: i32) -> i32 {
    ((centre as f64 + (t.next_double() + t.next_double() - 1.0) * spread as f64) as i32).clamp(1, 99)
}
/// Levels.tierFor.
fn tier_for(attack: i32, defence: i32) -> i32 {
    match attack.min(defence) {
        70.. => 7,
        60.. => 6,
        40.. => 5,
        30.. => 4,
        20.. => 3,
        5.. => 2,
        _ => 1,
    }
}

const WHIP: i32 = 4151;
const DDS: i32 = 5698;
const DRAGON_DAGGER: i32 = 1215;
const DLONG: i32 = 1305;
const DSCIM: i32 = 4587;
const DMACE: i32 = 1434;
const GMAUL: i32 = 4153;
const DCLAWS: i32 = 14484;
const AGS: i32 = 11694;
const BGS: i32 = 11696;
const SGS: i32 = 11698;
const ZGS: i32 = 11700;
const DARK_BOW: i32 = 11235;
const MSB: i32 = 861;
const KARIL_CBOW: i32 = 4734;
const RUNE_DEFENDER: i32 = 8850;
const DRAGON_DEFENDER: i32 = 14670;
const AVERNIC: i32 = 14671;
const DRAGON_BOOTS: i32 = 11732;
const FURY: i32 = 6585;
const GLORY: i32 = 1712;
const CAPES_HIGH: [i32; 6] = [6570, 6570, 2412, 2413, 2414, 6568];
const CAPES_MID: [i32; 5] = [6568, 1052, 1019, 2412, 2414];
const MELEE_HELMS: [i32; 5] = [10828, 10828, 3751, 1149, 1163];
/// Gear.BARROWS: helm, weapon, body, legs.
const BARROWS: [[i32; 4]; 4] = [[4716, 4718, 4720, 4722], [4753, 4755, 4757, 4759], [4745, 4747, 4749, 4751], [4724, 4726, 4728, 4730]];
/// Gear.METAL by tier: two weapons, body, legs, shield, helm, boots.
const METAL: [[i32; 7]; 5] = [[1323, 1293, 1115, 1067, 1191, 1153, 4121], [1325, 1295, 1119, 1069, 1193, 1157, 4123], [1329, 1299, 1121, 1071, 1197, 1159, 4127],
    [1331, 1301, 1123, 1073, 1199, 1161, 4129], [1333, 1303, 1127, 1079, 1201, 1163, 4131]];
/// Gear.RANGED by tier: bow, arrows, body, chaps.
const RANGED: [[i32; 4]; 6] = [[841, 884, 1129, 1095], [849, 886, 1129, 1095], [853, 888, 1129, 1095], [853, 890, 1135, 1099], [861, 890, 1135, 1099], [861, 892, 2503, 2497]];
/// Gear.TWO_HANDED: the weapons a shield comes off for, as the bots' gear has it.
fn two_handed(id: i32) -> bool {
    matches!(id, AGS | BGS | SGS | ZGS | GMAUL | DCLAWS | DARK_BOW | MSB | KARIL_CBOW | 4718 | 4755 | 4747 | 4726 | 4710 | 841 | 849 | 853)
}
/// Gear.SPEC_COST: the energy a bot waits for before its special.
fn spec_cost(id: i32) -> Option<i32> {
    Some(match id {
        DDS | DRAGON_DAGGER | DLONG | DMACE => 25,
        DSCIM | DARK_BOW | MSB => 55,
        GMAUL | DCLAWS | AGS | SGS | ZGS | WHIP => 50,
        BGS => 100,
        _ => return None,
    })
}

/// DuelArenaBots.profile: levels around one of the crowd's bands, the role's own skill above it, and the gear tier
/// those levels wear.
fn profile(t: &mut Tlr, role: u8) -> ([i32; 7], i32) {
    let centre = pick(t, &BANDS);
    let mut lv = [1i32; 7];
    for s in [ATT, STR, DEF, RNG, MAG] {
        lv[s] = around(t, centre, 10);
    }
    lv[HP] = around(t, centre + 3, 10).max(10);
    lv[PRAY] = around(t, centre * 2 / 3, 10).max(1);
    match role {
        PURE => {
            lv[DEF] = 1;
            lv[STR] = around(t, centre + 15, 6);
        }
        TANK => lv[DEF] = around(t, centre + 12, 5),
        RANGER => lv[RNG] = around(t, centre + 15, 6),
        MAGE => lv[MAG] = around(t, centre + 15, 6),
        _ => {}
    }
    let tier = match role {
        RANGER => tier_for(lv[RNG], lv[RNG]),
        MAGE => tier_for(lv[MAG], lv[MAG]),
        _ => tier_for(lv[ATT], lv[DEF].max(if role == PURE { 99 } else { 0 })),
    };
    (lv, tier)
}

/// A Duel Arena bot as the crowd draws it, for a side its acts play (gear::draw's BOTS): a role by the crowd's weights
/// (the mage among them, with the mage head's every spell), its levels, Gear.dress's kit for them and
/// DuelArenaBots.outfit's food, as scripted_kit dresses it: its role, its levels, what it wears, its special's weapon (0:
/// none), its food and how many.
pub(crate) fn dress(t: &mut Tlr) -> (u8, [i32; 7], [Slot; 14], i32, (i32, i32)) {
    let role = pick(t, &ROLES);
    let (lv, tier) = profile(t, role);
    let mut p = Fighter::new(-1);
    p.fixed = lv;
    match role {
        RANGER => p.ranged(t, tier, true),
        MAGE => p.mage(t, tier, true),
        _ => p.melee(t, tier, role != PURE),
    }
    if role == PURE {
        p.equip[4] = Slot::default();
    }
    (role, lv, p.equip, p.spec_attr, (FOOD[(tier / 2).clamp(0, 3) as usize], match role { TANK => 10, PURE => 3, _ => 6 }))
}

impl Fighter {
    fn wear(&mut self, id: i32, slot: usize) {
        self.equip[slot] = Slot { id, n: 1 };
    }
    /// Gear.spec: the special's weapon into the pack, its id on the character.
    fn spec(&mut self, id: i32) {
        self.add(id, 1, None);
        self.spec_attr = id;
    }

    /// Gear.dress's melee kit, draw for draw.
    fn melee(&mut self, t: &mut Tlr, tier: i32, helm: bool) {
        if tier <= 5 {
            let s = METAL[tier as usize - 1];
            self.wear(s[t.next_int(2) as usize], 3);
            self.wear(s[2], 4);
            self.wear(s[3], 7);
            if t.next_int(3) > 0 {
                let shield = if tier == 5 && t.next_int(3) == 0 { RUNE_DEFENDER } else { s[4] };
                self.wear(shield, 5);
            }
            if helm {
                self.wear(s[5], 0);
            }
            if t.next_bool() {
                self.wear(s[6], 10);
            }
            if t.next_bool() {
                self.wear(1059, 9);
            }
            if tier >= 3 {
                let amulet = if tier == 5 && t.next_bool() { GLORY } else { 1725 };
                self.wear(amulet, 2);
            }
            // the dagger wants 60 Attack, which a tier-5 bot may lack (D1 (d))
            if tier == 5 && t.next_int(3) == 0 && self.fixed[ATT] >= 60 {
                self.spec(DRAGON_DAGGER);
            }
        } else if tier == 6 {
            self.wear(any(t, &[DSCIM, DSCIM, DLONG, DMACE]), 3);
            self.wear(if t.next_bool() { 1127 } else { 3140 }, 4);
            self.wear(if t.next_bool() { 4087 } else { 1079 }, 7);
            self.wear(any(t, &[DRAGON_DEFENDER, DRAGON_DEFENDER, DRAGON_DEFENDER, RUNE_DEFENDER, 1187]), 5);
            if helm {
                self.wear(any(t, &MELEE_HELMS), 0);
            }
            let boots = if t.next_int(3) == 0 { DRAGON_BOOTS } else { any(t, &[3105, 4131]) };
            self.wear(boots, 10);
            self.wear(if t.next_int(4) == 0 { 1731 } else { GLORY }, 2);
            self.wear(any(t, &CAPES_MID), 1);
            self.wear(if t.next_bool() { 7460 } else { 7461 }, 9);
            if t.next_bool() {
                self.wear(any(t, &[6735, 6737]), 12);
            }
            if t.next_int(5) < 3 {
                let w = if t.next_int(4) == 0 { DCLAWS } else { DDS };
                self.spec(w);
            }
        } else {
            if t.next_int(5) < 2 {
                // a Barrows set with its own weapon (each takes both hands, as the bots' gear has it)
                let set = BARROWS[t.next_int(4) as usize];
                if helm {
                    self.wear(set[0], 0);
                }
                self.wear(set[2], 4);
                self.wear(set[3], 7);
                self.wear(set[1], 3);
            } else {
                let main = if t.next_int(4) == 0 { any(t, &[AGS, BGS, SGS, ZGS]) } else { WHIP };
                self.wear(main, 3);
                if !two_handed(main) {
                    // Gear.topDefender: an avernic for 85 Attack and Defence, or one in four
                    let top = self.fixed[ATT].min(self.fixed[DEF]) >= 85 || t.next_int(4) == 0;
                    self.wear(if top { AVERNIC } else { DRAGON_DEFENDER }, 5);
                }
                self.wear(any(t, &[11724, 10551, 10551, 1127]), 4);
                self.wear(any(t, &[11726, 4087, 4087]), 7);
                if helm {
                    self.wear(any(t, &MELEE_HELMS), 0);
                }
            }
            self.wear(DRAGON_BOOTS, 10);
            self.wear(if t.next_int(3) > 0 { FURY } else { GLORY }, 2);
            self.wear(any(t, &CAPES_HIGH), 1);
            self.wear(if t.next_int(3) > 0 { 7462 } else { 7461 }, 9);
            self.wear(any(t, &[6737, 6737, 6735]), 12);
            if !matches!(self.equip[3].id, AGS | BGS | SGS | ZGS) {
                let w = any(t, &[DCLAWS, DCLAWS, DCLAWS, DDS, DDS, AGS, GMAUL, DLONG, BGS, SGS]);
                self.spec(w);
            }
        }
    }

    fn ranged(&mut self, t: &mut Tlr, tier: i32, helm: bool) {
        if tier <= 6 {
            let r = RANGED[tier as usize - 1];
            self.wear(r[0], 3);
            self.equip[13] = Slot { id: r[1], n: 150 };
            self.wear(r[2], 4);
            self.wear(r[3], 7);
            if helm {
                let hat = if tier == 6 && t.next_bool() { 3749 } else { 1169 };
                self.wear(hat, 0);
            }
            if tier >= 5 {
                self.wear(GLORY, 2);
                self.wear(2491, 9);
            }
            if tier == 6 {
                self.wear(10499, 1);
                self.wear(2577, 10);
            }
            if t.next_bool() {
                self.wear(1063, 9);
            }
            return;
        }
        match t.next_int(3) {
            0 => {
                self.wear(DARK_BOW, 3);
                self.equip[13] = Slot { id: 11212, n: 100 };
            }
            1 => {
                self.wear(KARIL_CBOW, 3);
                self.equip[13] = Slot { id: 4740, n: 150 };
            }
            _ => {
                self.wear(MSB, 3);
                self.equip[13] = Slot { id: 892, n: 200 };
            }
        }
        let karil = t.next_int(3) == 0;
        self.wear(if karil { 4736 } else { 2503 }, 4);
        self.wear(if karil { 4738 } else { 2497 }, 7);
        if helm {
            self.wear(if karil { 4732 } else { 3749 }, 0);
        }
        self.wear(if t.next_bool() { 7462 } else { 2491 }, 9);
        self.wear(if t.next_bool() { FURY } else { GLORY }, 2);
        self.wear(any(t, &[10499, 10499, 6570]), 1);
        self.wear(any(t, &[2577, 11732]), 10);
        self.wear(6733, 12);
    }

    fn mage(&mut self, t: &mut Tlr, tier: i32, helm: bool) {
        if tier <= 4 {
            self.wear(any(t, &[1387, 1381, 1383]), 3);
            if helm {
                self.wear(579, 0);
            }
            self.wear(577, 4);
            self.wear(1011, 7);
            if tier >= 3 {
                self.wear(1727, 2);
            }
        } else if tier <= 6 {
            self.wear(any(t, &[1393, 1401, 4675]), 3);
            if helm {
                self.wear(4089, 0);
            }
            self.wear(4091, 4);
            self.wear(4093, 7);
            self.wear(4095, 9);
            self.wear(4097, 10);
            self.wear(GLORY, 2);
            self.wear(6889, 5);
            if tier == 6 {
                self.wear(any(t, &CAPES_MID), 1);
            }
        } else {
            self.wear(if t.next_int(3) > 0 { 4675 } else { 4710 }, 3);
            let ahrim = t.next_int(3) > 0;
            if helm {
                self.wear(if ahrim { 4708 } else { 4089 }, 0);
            }
            self.wear(if ahrim { 4712 } else { 4091 }, 4);
            self.wear(if ahrim { 4714 } else { 4093 }, 7);
            if self.equip[3].id != 4710 {
                self.wear(6889, 5);
            }
            self.wear(any(t, &[2412, 2413, 2414, 6570]), 1);
            self.wear(if t.next_bool() { FURY } else { GLORY }, 2);
            self.wear(if t.next_bool() { 7462 } else { 4095 }, 9);
            self.wear(any(t, &[4097, 11732]), 10);
            self.wear(6731, 12);
        }
    }
}

impl Fight {
    /// Scripted.kit: side i (its task's fixture already on it) dressed as this episode's fighter.
    pub(crate) fn scripted_kit(&mut self, i: usize) {
        let tick = self.tick;
        let said = self.p[i].scripted;
        let (role, competence, maxed, burst) = (said & 7, said >> 3 & 7, said >> 6 & 1 == 1, said & BURST != 0);
        let mut t = self.t;
        // a side fixed to the pure's kit fights under its rules, which leave a ranger and a mage no weapon
        let roles: Vec<(u8, i32)> = ROLES.iter().copied().filter(|r| self.p[i].kit != 0 || !matches!(r.0, RANGER | MAGE)).collect();
        let role = if burst { MAIN } else if role < 5 { role as u8 } else { pick(&mut t, &roles) };
        let competence = if competence < 4 { competence as u8 } else { pick(&mut t, &COMPETENCES) };
        // DuelArenaBots.profile
        let (mut lv, mut tier) = profile(&mut t, role);
        t.range(1, 5); // MinigameBot's gamesToPlay
        if maxed {
            lv = [99; 7];
            lv[PRAY] = 70;
            tier = 7;
        }
        let p = &mut self.p[i];
        p.equip = [Slot::default(); 14];
        (p.inv, p.cnt, p.free) = ([Slot::default(); 28], [0; NCLASS], 28);
        p.nprayers = 0;
        p.prayed();
        p.ancient = false;
        p.spec_attr = 0; // Gear.dress forgets the last kit's spec weapon (D1 (c))
        (p.fixed, p.dynamic) = (lv, lv);
        p.set_xp();
        p.hp = lv[HP];
        p.prayer_points = lv[PRAY] as f64;
        p.spec_energy = 100;
        // DuelArenaBots.outfit
        let food = match role { TANK => 10, PURE => 3, _ => 6 };
        let helm = role != PURE;
        match role {
            MAGE => {
                p.mage(&mut t, tier, helm);
                // Pvp.equipMage: the Ancient book with an ancient staff and 58 Magic; air, water, earth, fire, chaos, death, blood
                p.ancient = p.equip[3].id == 4675 && p.fixed[MAG] >= 58;
                for rune in [556, 555, 557, 554, 562, 560, 565] {
                    p.add(rune, 2000, None);
                }
            }
            RANGER => p.ranged(&mut t, tier, helm),
            _ => p.melee(&mut t, tier, helm),
        }
        let mut spec = 0;
        if burst {
            // the burst role's kit: the whip and a defender in hand, the claws or the AGS and a granite maul in the pack
            spec = if t.next_bool() { DCLAWS } else { AGS };
            if let Some(s) = p.slot_of(p.spec_attr) {
                p.put(s, Slot::default());
            }
            p.wear(WHIP, 3);
            if p.equip[5].n == 0 {
                p.wear(DRAGON_DEFENDER, 5);
            }
            p.add(spec, 1, None);
            p.add(GMAUL, 1, None);
            p.spec_attr = spec;
        }
        let main = p.equip[3].id;
        if main == MSB || main == DARK_BOW {
            p.spec_attr = main;
        }
        p.add(FOOD[(tier / 2).clamp(0, 3) as usize], food, None);
        if role == PURE {
            p.equip[4] = Slot::default();
        }
        // the build its side of the fight is counted by: what it wears, its own food, no potions
        let eats = FOOD.iter().copied().find(|&f| p.count(f) > 0).unwrap_or(FOOD[0]);
        let mut worn = [0i32; 12];
        for (k, s) in p.equip.iter().filter(|s| s.n > 0).enumerate() {
            worn[k] = s.id;
        }
        p.build = Build { name: 4, stats: lv, sets: [worn, [0; 12], [0; 12], [0; 12]], nsets: 1, items: [0; 12], food: eats, foods: p.count(eats), combo: KARAMBWAN, combos: 0, pots: [0; 6],
            npots: 0, boosts: [0; 2], nboosts: 0, eagle: false, mystic: false, smite: false, ammo: false, runes: false, ancient: false, tier_down: false, lunar: false, curses: false, quiver: (0, 0), more_runes: [(0, 0); 10] };
        p.worn_changed(true);
        let (lo, hi) = REACTION[competence as usize];
        p.bot = Some(Bot { role, competence, tier, next_act: tick + t.range(lo, hi + 1), main, shield: 0, prays: -1, praying: false, seen: -1, pray_at: 0,
            burst, spec, stack: 0, armed: 0 });
        self.t = t;
    }

    /// MinigameBot.wield: the Wield click on a carried item, straight to the equip handler; false when it carries none.
    fn bot_wield(&mut self, i: usize, id: i32) -> bool {
        let Some(slot) = self.p[i].slot_of(id) else { return false };
        self.wield(i, slot, id);
        true
    }

    /// MinigameBot.rewear: back to a weapon or shield worn before a special, through Wield, else straight into [slot]
    /// from the pack, what it held there going to the pack (D1 (e): Wield refused a quest-locked main for good).
    fn rewear(&mut self, i: usize, id: i32, slot: usize) -> bool {
        if self.bot_wield(i, id) && self.p[i].equip[slot].id == id && self.p[i].equip[slot].n > 0 {
            return true;
        }
        let Some(at) = self.p[i].slot_of(id) else { return false };
        let off = self.p[i].equip[slot];
        self.p[i].put(at, Slot::default());
        self.p[i].equip[slot] = Slot { id, n: 1 };
        if off.n > 0 {
            self.p[i].add(off.id, off.n, None);
        }
        self.p[i].worn_changed(slot == 3);
        true
    }

    /// MinigameBot.specials: the switch to the special's weapon in a fight with the energy for it, the bar, and the
    /// switch back once it is spent.
    fn specials(&mut self, i: usize, bot: &mut Bot) {
        let o = self.foe(i);
        let spec = self.p[i].spec_attr;
        let Some(cost) = spec_cost(spec) else { return };
        let victim = self.p[i].victim;
        let wielding = self.p[i].weapon();
        if wielding == spec && spec != bot.main {
            if !victim || self.p[i].spec_energy < cost {
                if self.rewear(i, bot.main, 3) {
                    self.cover |= M_BACK;
                    if bot.shield != 0 {
                        let shield = std::mem::take(&mut bot.shield);
                        self.rewear(i, shield, 5);
                        self.cover |= M_SHIELD;
                    }
                }
                if victim {
                    self.attack(i);
                }
            } else if !self.p[i].spec_on {
                self.p[i].spec_on = true;
            }
            return;
        }
        if !victim || self.p[i].spec_energy < cost || self.p[i].spec_on {
            return;
        }
        if wielding != spec && self.p[i].slot_of(spec).is_none() {
            return;
        }
        let hurt = (self.p[o].hp as f64) < self.p[o].fixed[HP] as f64 * 0.6;
        if self.t.next_int(if hurt { 3 } else { 10 }) != 0 {
            return;
        }
        if wielding != spec {
            if self.p[i].equip[5].n > 0 && two_handed(spec) {
                bot.shield = self.p[i].equip[5].id;
            }
            // the bar goes on only with the weapon in hand (D1 (f): Wield answers true when it refuses)
            if !self.bot_wield(i, spec) {
                bot.shield = 0;
                return;
            }
            if self.p[i].weapon() != spec {
                self.cover |= if (0..7).any(|k| self.p[i].fixed[k] < data().item(spec).req[k]) { M_LEVELS } else { M_QUEST };
                bot.shield = 0;
                return;
            }
        }
        self.p[i].spec_on = true;
        self.attack(i);
    }

    /// The burst role's KO range against side i's target with [spec] (KO_SHARE of the stack's top: the special's
    /// maximum and the maul's, read off what it wears now: the whip's strength is the maul's within a few points;
    /// cut by protect from melee's 0.4 when the target prays it).
    pub fn ko_range(&self, i: usize, spec: i32) -> i32 {
        let r = self.p[i].rolls();
        let top = r.melee_max(1.0);
        let first = match spec {
            DCLAWS => 2 * top, // the four claws' hits: the first up to its max, then a half and two quarters
            AGS => (r.melee_max(1.1) as f64 * 1.25) as i32,
            _ => top,
        };
        let cut = if self.p[self.foe(i)].praying(P_MELEE) { 0.6 } else { 1.0 };
        ((first + top) as f64 * KO_SHARE * cut) as i32
    }

    /// The burst role's specials, in place of MinigameBot.specials: its energy held for a knock-out. With the target in
    /// the stack's KO range (protect from melee cuts it), beside it, and energy for both: the special's weapon armed; on the
    /// tick its swing went out (its hit lands on the next), the granite maul's instant special, so both land on one
    /// tick before an eat can. With energy for the maul alone: the maul onto a plain hit on its way, in the plain
    /// stack's range. Then the main weapon back.
    fn burst(&mut self, i: usize, bot: &mut Bot) {
        let (o, tick) = (self.foe(i), self.tick);
        let p = &self.p[i];
        let last = if p.nlog > 0 && p.log[0].tick == tick - 1 && p.log[0].style == 0 { Some(p.log[0]) } else { None };
        let (beside, open) = { let q = &self.p[o]; ((p.x - q.x).abs() + (p.y - q.y).abs() <= 1, !q.dead) };
        let (hp, energy, victim) = (self.p[o].hp, self.p[i].spec_energy, self.p[i].victim);
        let maul = |f: &mut Fight| -> bool {
            if f.p[i].weapon() != GMAUL && !f.bot_wield(i, GMAUL) {
                return false;
            }
            f.p[i].spec_on = true;
            let landed = f.maul(i, false);
            f.p[i].spec_on = false;
            if landed {
                f.cover |= M_STACK;
            }
            landed
        };
        match bot.stack {
            1 => {
                if last.is_some_and(|s| s.special) && self.p[i].weapon() == bot.spec {
                    maul(self);
                    bot.stack = 2;
                } else if !victim || tick - bot.armed > 6 || self.p[i].weapon() != bot.spec || !self.p[i].spec_on {
                    bot.stack = 2; // the special did not go out: back to the main weapon
                }
            }
            2 => {
                if self.p[i].weapon() != bot.main && self.bot_wield(i, bot.main) {
                    self.cover |= M_BACK;
                    if bot.shield != 0 {
                        let shield = std::mem::take(&mut bot.shield);
                        self.bot_wield(i, shield);
                        self.cover |= M_SHIELD;
                    }
                }
                bot.stack = 0;
                if victim {
                    self.attack(i);
                }
            }
            _ => {
                if !victim || !beside || !open {
                    return;
                }
                let cost = spec_cost(bot.spec).unwrap_or(50);
                if energy >= cost + 50 && hp <= self.ko_range(i, bot.spec) && self.p[i].slot_of(bot.spec).is_some() {
                    if self.p[i].equip[5].n > 0 && two_handed(bot.spec) {
                        bot.shield = self.p[i].equip[5].id;
                    }
                    if self.bot_wield(i, bot.spec) {
                        self.p[i].spec_on = true;
                        self.attack(i);
                        (bot.stack, bot.armed) = (1, tick);
                        self.cover |= M_KO;
                    }
                } else if energy >= 50 && last.is_some_and(|s| !s.special) && hp <= self.ko_range(i, 0) {
                    if self.p[i].equip[5].n > 0 {
                        bot.shield = self.p[i].equip[5].id;
                    }
                    self.cover |= M_KO;
                    maul(self);
                    bot.stack = 2;
                }
            }
        }
    }

    /// Pvp.pray: protection against the style its opponent hits with, after the delay its competence takes to notice;
    /// the skilled keep their own style's boost up.
    fn pray(&mut self, i: usize, bot: &mut Bot) {
        let tick = self.tick;
        let c = bot.competence as usize;
        if bot.prays < 0 {
            bot.prays = (self.t.next_int(100) < PRAYS[c]) as i8;
        }
        if bot.prays == 0 || self.p[i].prayer_points <= 0.0 {
            if std::mem::take(&mut bot.praying) {
                self.p[i].nprayers = 0;
                self.p[i].prayed();
            }
            bot.seen = -1;
            return;
        }
        bot.praying = true;
        // Pvp.styleOf: its swing's style while it attacks, else what it holds
        let o = &self.p[self.foe(i)];
        let style = if o.attacking() { o.cstyle as i8 } else { o.wstyle as i8 };
        if bot.seen != style {
            bot.seen = style;
            let (lo, hi) = NOTICE[c];
            bot.pray_at = tick + self.t.range(lo, hi + 1);
        }
        if tick < bot.pray_at {
            return;
        }
        let p = &mut self.p[i];
        let level = p.fixed[PRAY];
        let mut want = [0u8; 3];
        let mut n = 0;
        let mut ask = |pr: u8| {
            if level >= data().prayers[pr as usize].level {
                want[n] = pr;
                n += 1;
            }
        };
        ask(PROTECT[style as usize]);
        if c >= 2 {
            match data().item(bot.main).kind {
                1 => ask(P_EAGLE_EYE),
                2 => ask(P_MYSTIC_MIGHT),
                _ => {
                    ask(P_ULTIMATE_STRENGTH);
                    ask(P_INCREDIBLE_REFLEXES);
                }
            }
        }
        for pr in PROTECT {
            if !want[..n].contains(&pr) && p.praying(pr) {
                p.toggle(pr);
            }
        }
        let mut marks = 0;
        for &pr in &want[..n] {
            if !p.praying(pr) {
                p.toggle(pr);
                marks |= if PROTECT.contains(&pr) { M_PROTECT } else { M_BOOST };
            }
        }
        self.cover |= marks;
    }

    /// Scripted.act: one step of a scripted side, in place of its acts.
    pub(crate) fn scripted_act(&mut self, i: usize) {
        if self.p[0].dead || self.p[1].dead {
            return;
        }
        let tick = self.tick;
        let Some(mut bot) = self.p[i].bot else { return };
        let c = bot.competence as usize;
        if bot.burst { self.burst(i, &mut bot) } else { self.specials(i, &mut bot) }
        self.pray(i, &mut bot);
        let acted = |f: &mut Fight, bot: &mut Bot| {
            let (lo, hi) = REACTION[c];
            bot.next_act = tick + f.t.range(lo, hi + 1);
        };
        // Pvp.sustain: food under its competence's threshold (a novice forgets one time in three; an elite eats and fights on)
        let (hp, most) = (self.p[i].hp as f64, self.p[i].fixed[HP] as f64);
        let forgets = c == 0 && hp > most * 0.15 && self.t.next_int(3) == 0;
        if forgets && !(hp > most * EAT_AT[c]) {
            self.cover |= M_FORGOT;
        }
        if !forgets && !(hp > most * EAT_AT[c]) {
            if let Some((slot, id)) = FOOD.iter().find_map(|&id| self.p[i].slot_of(id).map(|s| (s, id))) {
                self.consume(i, slot, id);
                self.cover |= if c == 3 { M_ATE | M_ELITE_ATE } else { M_ATE };
                if c != 3 {
                    acted(self, &mut bot);
                    self.p[i].bot = Some(bot);
                    return;
                }
            }
        }
        if tick >= bot.next_act {
            // Pvp.engage: a mage casts the best spell its book, level and runes give, spell by spell; anyone else attacks
            self.p[i].run = true;
            let mut cast = false;
            if data().item(bot.main).kind == 2 {
                let p = &self.p[i];
                let book = if p.ancient { 0..8 } else { 8..16 };
                if let Some(k) = book.into_iter().find(|&k| p.dynamic[MAG] >= data().casts[k].level && p.has_runes(&data().casts[k])) {
                    self.cast(i, 3 + k as i32);
                    cast = true;
                }
            }
            if !cast && !self.p[i].attacking() {
                self.attack(i);
            }
            acted(self, &mut bot);
        }
        self.p[i].bot = Some(bot);
    }
}
