//! The Inferno (platform.rl.InfernoRl's `zuk` and `inferno` tasks, the `pvm_inferno` space) as a batch of fights: TzKal-Zuk's
//! wave 69 alone, or the whole run from any wave (Cfg::wave) through him, in an arena of the player's own
//! (content.minigame.inferno: Inferno, InfernoRun, Jal, ZukFight), in the kit the engine's fixture gives
//! (a zaryte crossbow with ruby dragon bolts (e) and an Elysian, a toxic blowpipe to switch to, Morrigan's leather, Ava's
//! accumulator; twelve Saradomin brews, ten super restores, four ranging potions; 99s and Rigour), or in any loadout
//! (Fight::kit, or one of Fight::pool drawn each episode: crate::loadout). The fight comes 12
//! ticks after the fixture: the Ancestral Glyph slides a tile a tick east and west in front of Zuk (a 5-tick rest at
//! each end), Zuk blasts 0-148 every 10 ticks (7 enraged) unless the player stands behind the glyph, the hit landing 4
//! ticks after with no prayer. One fight a record, stepped a tick a call.
//!
//! The engine's world here is the lean one its RL worlds run (platform.rl.Lean): an NPC that is not fighting ticks only
//! with a player within Space.RADIUS + 10 tiles (its aggression radius + 2 for an aggressive one), so the glyph, which
//! walks only in its own tick, stands still until the player comes within 25 tiles of its south-west tile.
//!
//! The waves (InfernoWaves) come 9 ticks after the last is cleared, on spots the run shuffles, the Jal-Nibs at their own
//! tiles: Jal-Nibs chew the three rocky supports (each a monster of 255 hitpoints, its loc in the ground) while any stand,
//! a support falling on everyone beside it for half their hitpoints, all of them coming down unhurting when wave 66 is
//! cleared; Jal-MejRah drains, Jal-Ak reads the prayer of 3 ticks before and splits in three, Jal-ImKot digs to the
//! player, Jal-Zek raises the wave's fallen, JalTok-Jad calls Yt-HurKot (five on wave 67, three on 68 where the Jads
//! swing every 9 ticks).
//!
//! The arena is the copy's own ground (zuk_data.txt's `arena` lines, with the supports standing inferno_data.txt's
//! `pillars`), coordinates from its corner (the template's 2240, 5312). Generators: `r` is RandomFunction.RANDOM (the player's pair, which the arena's monsters and the run's pulse draw
//! from too: Rolls.area, InfernoRun.begin), `m` the hit chance's draw.

use crate::data::{data, ATT, DEF, MAG, RNG, STR};
use crate::duel::{Pool, P_MISSILES};
use crate::formulas::{chance, LONG_RANGE};
use crate::loadout::{self, dose_count, Deck, Foe, Loadout, Shot, Soft, BOOSTS, BREWS, KARAMBWAN, OVERHEADS, P_RIGOUR, RAPID, RESTORES};
pub use crate::loadout::{Player, BLOWPIPE, ZCB};
use crate::path::{border, cheb, clipped, dumb, euclid, standing_in, step_open, terrain, tile_to, walk, Combat, Ground, Walker, COMPASS, TERRAIN};
use crate::rng::{mix, JavaRandom};
use std::sync::{Arc, Mutex};

pub const ZUK: i32 = 9015;
pub const XIL: i32 = 9011;
pub const ZEK: i32 = 9012;
pub const JAD: i32 = 9013;
pub const HURKOT: i32 = 9014;
pub const GLYPH: i32 = 9016;
pub const MEJJAK: i32 = 9017;
/// the waves' own (Inferno's ids): their Jal-Xil, Jal-Zek, JalTok-Jad and Yt-HurKot are not Zuk's
pub const NIB: i32 = 9000;
pub const MEJRAH: i32 = 9001;
pub const AK: i32 = 9002;
pub const AK_MEJ: i32 = 9003;
pub const AK_XIL: i32 = 9004;
pub const AK_KET: i32 = 9005;
pub const IMKOT: i32 = 9006;
pub const W_XIL: i32 = 9007;
pub const W_ZEK: i32 = 9008;
pub const W_JAD: i32 = 9009;
pub const W_HURKOT: i32 = 9010;
pub const SUPPORT: i32 = 9018;
pub const ELYSIAN: i32 = 13742;
pub const BOLTS: i32 = 16038;

/// slots the space observes (InfernoRl.SLOTS)
pub const SLOTS: usize = 10;
/// heads: attack 12, weapon 3, style 3, prayer 5, boost 3, consume 4, special 2, move 9, tile 9, then the loadout heads
/// (loadout::HEADS), shut in the fixture's own kit
pub const HEADS: [usize; 18] = [2 + SLOTS, 3, 3, 5, 3, 4, 2, 9, 9, 5, 13, 2, 2, 7, 16, 5, 3, 2];
pub const MASKS: usize = TILE_MASKS + loadout::MASKS;
/// the masks through the tile head
pub const TILE_MASKS: usize = 50;
/// a slot's columns: present, 13 kinds, hitpoints, dx, dy, distance, attacking you, attacking the glyph, healing, its
/// last swing's three styles, the ticks to its next
pub const SLOT_COLS: usize = 25;
/// self 18, npcs 10 x 25, zuk 16, supports 12, fight 4, events 5, terrain 45, loadout, build; privileged 2
pub const OBS: usize = TERRAIN_END + loadout::COLS + crate::build::COLS;
/// the columns through the terrain entry
pub const TERRAIN_END: usize = 18 + SLOTS * SLOT_COLS + 16 + 12 + 4 + 5 + TERRAIN;
pub const ROW: usize = OBS + 2;
/// info: dealt, taken, success, died, reset, steps, kills, waves cleared, ticks, Zuk left, return, the start (0 the arena's, 1 in
/// the glyph's cover, 2 in Jad's phase, 3 both, 4 in the cover with a set up, 5 that with the set weakened, 6 Jad's phase
/// with Jad weakened), Zuk's hitpoints at it, food eaten, the pool's loadout it plays (-1: none drawn)
pub const INFO: usize = 15;
/// the zuk task's budget; the inferno task's is RUN_BUDGET
pub const BUDGET: i32 = 4000;
pub const RUN_BUDGET: i32 = 80000;
/// InfernoRl.WAVE_PAY: a wave cleared pays this share of a kill
pub(crate) const WAVE_PAY: f64 = 0.1;
pub(crate) const KILL: f64 = 1.0;
pub(crate) const DEATH: f64 = -1.0;
pub(crate) const DAMAGE: f64 = 0.25;
pub(crate) const SUPPLY: f64 = -0.005;
pub(crate) const TIME: f64 = -0.0002;

/// InfernoRl's kinds, one-hot in slot priority: zuk, mejjak, hurkot, jad, zek, xil, imkot, ak, akrek_mej, akrek_xil,
/// akrek_ket, mejrah, nib (the waves' and Zuk's Jal-Xil, Jal-Zek, JalTok-Jad and Yt-HurKot alike)
const KINDS: [&[i32]; 13] = [&[ZUK], &[MEJJAK], &[W_HURKOT, HURKOT], &[W_JAD, JAD], &[W_ZEK, ZEK], &[W_XIL, XIL], &[IMKOT], &[AK], &[AK_MEJ], &[AK_XIL], &[AK_KET], &[MEJRAH], &[NIB]];
const NKINDS: usize = 13;
/// the arena's monsters at once (the dead are dropped as each wave starts)
const MOBS: usize = 40;
/// the waves' spawn tiles (Inferno.SPOTS, south-west corners from the arena's corner), north to south
const SPOTS: [(i32, i32); 9] = [(18, 42), (30, 42), (41, 42), (18, 32), (30, 32), (41, 32), (18, 24), (30, 24), (41, 24)];
/// the arena's floor (Inferno.FLOOR_X, FLOOR_Y)
const FLOOR: ((i32, i32), (i32, i32)) = ((17, 45), (17, 46));
/// InfernoRun.RAISABLE: what a Jal-Zek may raise
const RAISABLE: [i32; 4] = [MEJRAH, AK, IMKOT, W_XIL];
pub(crate) const DIRS: [(i32, i32); 8] = [(0, 2), (2, 2), (2, 0), (2, -2), (0, -2), (-2, -2), (-2, 0), (-2, 2)];
/// the fixture's kit (BossStage's `inferno` zcb kit): worn by slot, then carried
const WORN: [i32; 14] = [13876, 10499, 6585, ZCB, 13870, ELYSIAN, 0, 13873, 0, 16013, 2577, 0, 6733, BOLTS];
const PACK: [(i32, usize); 4] = [(BLOWPIPE, 1), (6685, 12), (3024, 10), (2444, 4)];

/// The fixture's own kit.
pub fn kit() -> &'static Arc<Loadout> {
    static K: std::sync::OnceLock<Arc<Loadout>> = std::sync::OnceLock::new();
    K.get_or_init(|| Arc::new(Loadout::fixed(&WORN, 2000, &PACK, P_RIGOUR)))
}

/// The arena's template tiles (from its corner): where the player starts, Zuk, the glyph's lane and rows, the rows behind
/// it, where the set and Jad come, the MejJaks.
pub const START: (i32, i32) = (31, 18);
pub const ZUK_AT: (i32, i32) = (28, 51);
pub const GLYPH_LO: i32 = 17;
pub const GLYPH_HI: i32 = 42;
pub const GLYPH_Y: i32 = 48;
pub const SHIELD_Y: (i32, i32) = (44, 46);
pub const ZEK_AT: (i32, i32) = (18, 37);
pub const XIL_AT: (i32, i32) = (40, 39);
pub const JAD_AT: (i32, i32) = (30, 34);
pub const MEJJAKS: [(i32, i32); 4] = [(24, 51), (26, 52), (36, 52), (38, 51)];
pub const MAX_HIT: i32 = 148;
pub const SET_EVERY: i32 = 350;
/// ticks from the fixture to the wave (Inferno.WAVE_DELAY + 3, two of them spent before the first step)
const WAVE_AFTER: i32 = 10;
/// Inferno.WAVE_DELAY: ticks from a wave's clearing to the next
const WAVE_DELAY: i32 = 9;

/// InfernoWaves.monsters: wave 1-68's monsters, strongest first, the Jal-Nibs last (Zuk's wave is ZukFight's).
pub fn wave_monsters(wave: i32) -> Vec<i32> {
    const LOWER: [&[i32]; 15] = [&[], &[MEJRAH], &[MEJRAH, MEJRAH], &[AK], &[AK, MEJRAH], &[AK, MEJRAH, MEJRAH], &[AK, AK], &[IMKOT], &[IMKOT, MEJRAH],
        &[IMKOT, MEJRAH, MEJRAH], &[IMKOT, AK], &[IMKOT, AK, MEJRAH], &[IMKOT, AK, MEJRAH, MEJRAH], &[IMKOT, AK, AK], &[IMKOT, IMKOT]];
    if matches!(wave, 3 | 8 | 17 | 34) {
        return vec![NIB; 6];
    }
    let mut v: Vec<i32> = match wave {
        1..=2 => LOWER[wave as usize].to_vec(),
        4..=7 => LOWER[wave as usize - 1].to_vec(),
        9..=16 => LOWER[wave as usize - 2].to_vec(),
        18..=32 => [&[W_XIL][..], LOWER[wave as usize - 18]].concat(),
        33 => vec![W_XIL, W_XIL],
        35..=65 => {
            let k = wave as usize - 35;
            let under: Vec<i32> = if k < 15 { LOWER[k].to_vec() } else if k < 30 { [&[W_XIL][..], LOWER[k - 15]].concat() } else { vec![W_XIL, W_XIL] };
            [vec![W_ZEK], under].concat()
        }
        66 => vec![W_ZEK, W_ZEK],
        67 => return vec![W_JAD],
        _ => return vec![W_JAD; 3],
    };
    // strongest first (the kinds' order: Nib, bat, blob, melee, ranger, mager), stable
    let rank = |id: &i32| [MEJRAH, AK, IMKOT, W_XIL, W_ZEK].iter().position(|x| x == id).unwrap();
    v.sort_by_key(|id| std::cmp::Reverse(rank(id)));
    v.extend([NIB; 3]);
    v
}

/// Jal.adjacent: `v` beside `n` on a side (not diagonally, not under it).
fn adjacent(n: (i32, i32), ns: i32, v: (i32, i32), vs: i32) -> bool {
    let dx = if v.0 + vs - 1 < n.0 { n.0 - (v.0 + vs - 1) } else if v.0 > n.0 + ns - 1 { v.0 - (n.0 + ns - 1) } else { 0 };
    let dy = if v.1 + vs - 1 < n.1 { n.1 - (v.1 + vs - 1) } else if v.1 > n.1 + ns - 1 { v.1 - (n.1 + ns - 1) } else { 0 };
    (dx == 1 && dy == 0) || (dx == 0 && dy == 1)
}

/// inferno_data.txt's death lines: a monster's death sequence in ticks (DeathTask: its death animation's length, else 6).
fn death_ticks(id: i32) -> i32 {
    static D: std::sync::OnceLock<Vec<(i32, i32)>> = std::sync::OnceLock::new();
    let d = D.get_or_init(|| {
        include_str!("../tests/golden/inferno_data.txt").lines().filter(|l| l.starts_with("death ")).map(|l| {
            let t: Vec<i32> = l.split_whitespace().skip(1).map(|x| x.parse().unwrap()).collect();
            (t[0], t[1])
        }).collect()
    });
    d.iter().find(|x| x.0 == id).map_or(6, |x| x.1)
}

/// JalSwing.gap: tiles from one's nearest edge to the other's.
fn gap(a: (i32, i32), sa: i32, b: (i32, i32), sb: i32) -> i32 {
    let dx = (a.0 - (b.0 + sb - 1)).max(b.0 - (a.0 + sa - 1)).max(0);
    let dy = (a.1 - (b.1 + sb - 1)).max(b.1 - (a.1 + sa - 1)).max(0);
    dx.max(dy)
}

/// Jal.meleeType: the attack bonus a Jal monster's melee is read from (slash for Jal-ImKot, stab for Zek and Jad, crush else).
fn melee_type(id: i32) -> i32 {
    if id == IMKOT { 1 } else if matches!(id, ZEK | JAD | W_ZEK | W_JAD) { 0 } else { 2 }
}

fn b(v: bool) -> f64 {
    if v { 1.0 } else { 0.0 }
}
/// The arena's clip and projectile flags from its corner, -1..66 each way (zuk_data.txt): no support standing.
pub fn ground() -> &'static Ground {
    grounds(0)
}

/// The rocky supports' south-west tiles from the arena's corner, in the run's order (inferno_data.txt).
pub fn supports() -> &'static [(i32, i32)] {
    static S: std::sync::OnceLock<Vec<(i32, i32)>> = std::sync::OnceLock::new();
    S.get_or_init(|| {
        include_str!("../tests/golden/inferno_data.txt").lines().filter(|l| l.starts_with("support ")).map(|l| {
            let t: Vec<i32> = l.split_whitespace().skip(1).map(|x| x.parse().unwrap()).collect();
            (t[0], t[1])
        }).collect()
    })
}

/// The arena's ground with the supports of `standing` (a bit each, in supports' order) up: zuk_data.txt's, each standing
/// support's tiles (where inferno_data.txt's `pillars`, all three up, differ, nearest its south-west tile) as they are there.
pub fn grounds(standing: u8) -> &'static Ground {
    static G: std::sync::OnceLock<Vec<Ground>> = std::sync::OnceLock::new();
    &G.get_or_init(|| {
        let bare = Ground::read(include_str!("../tests/golden/zuk_data.txt"), "arena", -1, 66, -1, 66);
        let all = Ground::read(include_str!("../tests/golden/inferno_data.txt"), "pillars", -1, 66, -1, 66);
        let sw = supports();
        (0..8u8).map(|mask| {
            let (mut clip, mut pclip) = (Vec::with_capacity(67 * 67), Vec::with_capacity(67 * 67));
            for x in -1..66 {
                for y in -1..66 {
                    let (c, p) = (all.clip(x, y), all.pclip(x, y));
                    let differs = c != bare.clip(x, y) || p != bare.pclip(x, y);
                    let owner = (0..sw.len()).min_by_key(|&i| cheb((x, y), sw[i]));
                    let up = differs && owner.is_some_and(|i| mask & (1 << i) != 0);
                    clip.push(if up { c } else { bare.clip(x, y) });
                    pclip.push(if up { p } else { bare.pclip(x, y) });
                }
            }
            Ground::new(-1, 66, -1, 66, clip, pclip)
        }).collect::<Vec<_>>()
    })[standing as usize]
}

/// An arena monster.
#[derive(Clone, Copy, Debug)]
pub struct Mob {
    /// who it is for the whole fight (a victim names it by this): 1 the glyph, 2 Zuk, then each the run made in turn
    pub key: i32,
    pub id: i32,
    pub size: i32,
    pub hp: i32,
    pub max: i32,
    pub w: Walker,
    pub c: Combat,
    /// AggressiveHandler: it picks the player (Zuk's and the set's; the glyph and a MejJak none)
    pub aggressive: bool,
    /// the tick it died at, -1 alive
    pub died: i32,
    /// its SkillRestore clock: a hitpoint back every 101 ticks
    pub restore: i32,
    /// Entity.inCombat's "combat-time": the tick through which it counts as in combat (hit by someone)
    pub combat_until: i32,
    /// its JalSwing's last attack's style (0 melee, 1 ranged, 2 magic), -1 before its first
    pub style: i32,
    /// what it heals: a Yt-HurKot its Jad's key (Jal.HEALING), a Jal-MejJak Zuk's while it heals (ZukFight.healing); -1 none
    pub healing: i32,
    /// Jal.NEXT: a healer's next heal
    pub next: i32,
    /// still going for the glyph (ZukFight.onGlyph)
    pub on_glyph: bool,
    /// a Jad that has called its healers (Jal.HEALERS)
    pub healers: bool,
    /// a MejJak's next lava (ZukFight.lavaAt)
    pub lava_at: i32,
    /// its attack speed (Properties.attackSpeed: its table's, 9 for wave 68's Jads)
    pub speed: i32,
    /// its locks' expiry (ActionLocks.lock): locked while past the tick (a Jal-ImKot digging)
    pub lock: i32,
    /// a Jal-ImKot's Jal.DIG_AT, -1 unset (the wave's start + 50)
    pub dig_at: i32,
    /// a dig's pulse: its ticks passed, -1 none
    pub dig: i32,
    /// where a dig puts it up at its next step (Properties.teleportLocation)
    pub tele: Option<(i32, i32)>,
    /// raised by a Jal-Zek (InfernoRun.RAISED): never raised again
    pub raised: bool,
    /// what the player's swings and spells leave on it, its levels now
    pub soft: Soft,
}

impl Foe for Mob {
    fn key(&self) -> i32 {
        self.key
    }
    fn id(&self) -> i32 {
        self.id
    }
    fn size(&self) -> i32 {
        self.size
    }
    fn at(&self) -> (i32, i32) {
        self.w.at()
    }
    fn hp(&self) -> i32 {
        self.hp
    }
    /// The supports and the glyph are no player's target.
    fn up(&self) -> bool {
        self.died < 0 && self.hp > 0 && !matches!(self.id, SUPPORT | GLYPH)
    }
    fn fighting(&self) -> bool {
        self.c.running && self.c.victim >= 0
    }
    fn soft(&self) -> &Soft {
        &self.soft
    }
    fn soft_mut(&mut self) -> &mut Soft {
        &mut self.soft
    }
    /// Every one of the Inferno's is immune.
    fn poisons(&self) -> bool {
        false
    }
}

#[derive(Clone, Copy, Debug)]
pub enum Pulse {
    /// the run's pulse (InfernoRun.tick, ZukFight.tick within)
    Run,
    /// a Jal-ImKot's dig (Jal.dig's pulse): up beside the player 3 ticks on, by its key
    Dig(i32),
    /// the combat pulse of the player (0) or a monster (its key)
    Combat(i32),
    Walk(u32),
    Item(u8, i32),
    /// a swing's hit on its way (CombatPulse's impact pulse)
    Hit(u8),
    /// a manual hit's pulse (ImpactHandler.manualHit with ticks: Zuk's blast)
    Late(u8),
    /// a shot's second hits a tick after its first (its place in Fight::shots)
    After(u8),
    /// what a Deflect sends back at a monster (its key), a tick on
    Back(i32, i32),
    /// the ancient godsword's mark on a monster (its key): the tick it bursts
    Mark(i32, i32),
}

#[derive(Clone, Copy, Debug)]
pub enum Packet {
    Item(u8, i32),
    Walk(i32, i32),
    /// a spell (loadout::spell's numbering) clicked on a monster (its key), Vengeance's button
    Cast(i32, i32),
    Venge,
    /// the Attack click on the monster of a key (Packet.AttackClick)
    Attack(i32),
}

/// A hit in flight: by whom, at whom (0 the player, a monster's key), what it lands.
#[derive(Clone, Copy, Debug, Default)]
pub struct Hit {
    pub live: bool,
    pub by: i32,
    pub at: i32,
    pub delay: i32,
    pub passed: i32,
    pub impact: bool,
    pub est: i32,
    /// 0 melee, 1 ranged, 2 magic, 4 a manual hit, 5 a MejJak's lava (its tile in `to`)
    pub style: i32,
    /// the player's: its place in Fight::shots
    pub shot: u8,
    /// a JalAttack read for prayer as it lands (JalTok-Jad's ranged and magic)
    pub lands: bool,
    pub to: (i32, i32),
}

#[derive(Clone, Copy, Debug)]
pub struct Cfg {
    /// env_reset's attack_speed (the world's player_attack_speed otherwise)
    pub attack_speed: f64,
    /// the world's bolt_effects dial: an enchanted bolt's effect against a monster as if rolled this many times
    pub bolt_effects: f64,
    /// the wave the run starts at (env_reset's `wave`): 69 the zuk task's Zuk alone, else the inferno task's run
    pub wave: i32,
    /// the episode's ticks (the task's budget)
    pub budget: i32,
    /// the world's rune_saving dial (the share of casts that use no runes) and XP rate (a low level rises on the way)
    pub rune_saving: f64,
    pub xp: f64,
    /// env_reset's close_in: a monster attacked that is on its way to the player and gets nowhere is walked to (Player::waits);
    /// off, it is waited for until the attack gives up
    pub close_in: bool,
}

impl Default for Cfg {
    fn default() -> Self {
        Cfg { attack_speed: 1.0, bolt_effects: 1.0, wave: 69, budget: BUDGET, rune_saving: 0.0, xp: 0.0, close_in: false }
    }
}

/// One arena's fight.
#[derive(Clone, Debug)]
pub struct Fight {
    pub p: Player,
    /// the loadout the episode plays, the one every episode does (none: the fixture's own kit), and the pool each draws
    /// from instead, with the place of the one drawn (-1: none)
    pub lo: Arc<Loadout>,
    pub kit: Option<Arc<Loadout>>,
    pub pool: Option<Deck>,
    pub drawn: i32,
    /// the arena's monsters in the world's NPC order (the supports, then the run's in the order it made them: the waves',
    /// the glyph and Zuk, his)
    pub mobs: [Mob; MOBS],
    pub nmobs: usize,
    pub keys: i32,
    pub tick: i32,
    pub r: JavaRandom,
    pub m: JavaRandom,
    /// the world's pulses of this arena, as many as it has (PulseRunner's queue has no bound)
    pub q: crate::duel::Grow<Pulse>,
    pub packets: crate::duel::Line<Packet, 8>,
    /// the hits on their way, a landed one's slot used again
    pub hits: Vec<Hit>,
    /// the player's swings on their way, a landed one's place used again
    pub shots: Vec<Shot>,
    /// the count of entries into a chunk (Soft::seq)
    pub entries: u32,
    pub cfg: Cfg,
    // the run and ZukFight
    /// the run's wave (InfernoRun.wave), the tick its monsters came, the ticks to the next (-1 none due)
    pub wave: i32,
    pub wave_started: i32,
    pub next_wave: i32,
    /// the supports standing, by key, in the run's order
    pub supports: [i32; 3],
    pub nsupports: usize,
    /// the supports whose locs stand (a bit each, supports()'s order): the ground's
    pub standing: u8,
    /// the wave's fallen a Jal-Zek may raise: id and tile (InfernoRun.fallen)
    pub fallen: [(i32, (i32, i32)); 16],
    pub nfallen: usize,
    /// the player's protection prayer each run tick, newest last (0 none, 1 melee, 2 missiles, 3 magic), at most 8
    pub prayed: [u8; 8],
    pub nprayed: usize,
    pub begun: bool,
    pub next_attack: i32,
    pub glyph_dir: i32,
    pub glyph_pause: i32,
    pub set_at: i32,
    pub set_paused: bool,
    pub paused_at: i32,
    pub jad_called: bool,
    /// a second arrow's pulse runs: what it makes draws from the world's generator, not the fight's (RangeSwingHandler.impact's own pulse)
    apart: bool,
    pub enraged: bool,
    // the episode
    pub steps: i32,
    pub ticks: i32,
    pub done: bool,
    pub returned: f64,
    pub slots: [i32; SLOTS],
    pub nslots: usize,
    pub goal_hp: i32,
    /// the wave the episode has reached, and the waves it cleared (InfernoRl.Fight's wave and waves)
    pub reached: i32,
    pub cleared: i32,
    pub doses: i32,
    pub food: i32,
    pub ate: i32,
    pub dealt_total: i32,
    pub kills: i32,
    pub taken: i32,
    pub step_kills: i32,
    /// the ticks the player's kills' death sequences end at (NPC.finalizeDeath's kill event)
    pub dying: [i32; 16],
    pub ndying: usize,
    pub won: bool,
    pub ev: [f64; 5],
    /// the player's hitpoints as the agent's watch last saw them
    pub last_hp: i32,
    /// the training starts (Fight::start_in): the shares of episodes begun in the glyph's cover, in Jad's phase and with a
    /// set up, drawn from `c` alone, so with all 0 the fight is the engine's to the draw
    pub cover: f64,
    pub late: f64,
    pub set: f64,
    pub weak: f64,
    /// the inferno run's training start: above cfg.wave, each episode starts at a wave drawn evenly from cfg.wave to
    /// this one, from `c` alone (0: cfg.wave, no draw)
    pub wave_hi: i32,
    pub c: JavaRandom,
    pub start: i32,
    pub start_hp: i32,
    /// the run's record for a world to draw (crate::tape), none unless asked for
    pub tape: Option<Box<crate::tape::Tape>>,
}

#[derive(Clone, Copy, Debug, Default)]
pub struct Out {
    pub reward: f64,
    pub terminated: bool,
    pub truncated: bool,
    pub info: [f32; INFO],
}

impl Fight {
    pub fn new(rolls: i64, index: i64, cfg: Cfg) -> Fight {
        let seed = rolls.wrapping_mul(1_000_003).wrapping_add(index * 16);
        let mob = Mob { key: 0, id: 0, size: 1, hp: 0, max: 1, w: Walker::new(0, 0), c: Combat::default(), aggressive: false, died: -1, restore: 0, combat_until: -1, style: -1, healing: -1, next: 0, on_glyph: false, healers: false, lava_at: 0,
            speed: 4, lock: 0, dig_at: -1, dig: -1, tele: None, raised: false, soft: Soft::default() };
        Fight { tape: None, p: kit().start, lo: kit().clone(), kit: None, pool: None, drawn: -1, shots: Vec::new(), entries: 0, food: 0, ate: 0, mobs: [mob; MOBS], nmobs: 0, keys: 0, tick: 1000, r: JavaRandom::new(mix(seed)), m: JavaRandom::new(mix(seed + 1)), q: crate::duel::Grow::new(64),
            packets: crate::duel::Line::new(Packet::Walk(0, 0)), hits: Vec::with_capacity(24), cfg, wave: 69, wave_started: 0, next_wave: 0, supports: [0; 3], nsupports: 0, standing: 0,
            fallen: [(0, (0, 0)); 16], nfallen: 0, prayed: [0; 8], nprayed: 0, begun: false, next_attack: 0, glyph_dir: 1, glyph_pause: 0, set_at: 0, set_paused: false,
            paused_at: 0, jad_called: false, apart: false, enraged: false, steps: 0, ticks: 0, done: false, returned: 0.0, slots: [0; SLOTS], nslots: 0, goal_hp: 1200, reached: 69, cleared: 0, doses: 0, dealt_total: 0, kills: 0, taken: 0,
            step_kills: 0, dying: [0; 16], ndying: 0, won: false, ev: [0.0; 5], last_hp: -1, cover: 0.0, late: 0.0, set: 0.0, weak: 0.0, wave_hi: 0, c: JavaRandom::new(mix(seed + 2)), start: 0, start_hp: 1200 }
    }

    fn mob(&self, key: i32) -> Option<usize> {
        self.mobs[..self.nmobs].iter().position(|m| m.key == key)
    }
    fn alive(&self, k: usize) -> bool {
        self.mobs[k].hp > 0 && self.mobs[k].died < 0
    }
    fn find(&self, id: i32) -> Option<usize> {
        self.mobs[..self.nmobs].iter().position(|m| m.id == id)
    }
    pub fn zuk(&self) -> Option<usize> {
        self.find(ZUK)
    }
    /// the glyph, alive or not
    pub fn find_glyph(&self) -> Option<usize> {
        self.find(GLYPH)
    }
    pub fn glyph(&self) -> Option<usize> {
        self.find(GLYPH).filter(|&g| self.alive(g))
    }
    /// An entity's tile and size: 0 the player, else a monster's key.
    fn place(&self, key: i32) -> ((i32, i32), i32) {
        if key == 0 { (self.p.w.at(), 1) } else { self.mob(key).map_or(((0, 0), 1), |k| (self.mobs[k].w.at(), self.mobs[k].size)) }
    }
    fn moving(&self, key: i32) -> bool {
        if key == 0 { self.p.w.moving } else { self.mob(key).map_or(false, |k| self.mobs[k].w.moving) }
    }
    /// The ground as it stands: the supports' locs up.
    fn g(&self) -> &'static Ground {
        grounds(self.standing)
    }
    /// One of the run's monsters (InfernoRun.monsters: the waves', what they made, Zuk's minions): not a support, the
    /// glyph or Zuk.
    fn monster(&self, k: usize) -> bool {
        !matches!(self.mobs[k].id, SUPPORT | GLYPH | ZUK)
    }
    /// The dead dropped, the rest in their order (the glyph and Zuk kept: a monster may still name them).
    fn compact(&mut self) {
        let mut n = 0;
        for k in 0..self.nmobs {
            if self.mobs[k].died < 0 || matches!(self.mobs[k].id, GLYPH | ZUK) {
                self.mobs[n] = self.mobs[k];
                n += 1;
            }
        }
        self.nmobs = n;
    }
    /// InfernoRun.prayerAgo: the protection prayed `ago` run ticks before this one's (0 none, else its style + 1).
    fn prayed_ago(&self, ago: usize) -> u8 {
        if self.nprayed > ago { self.prayed[self.nprayed - 1 - ago] } else { 0 }
    }

    // ---- an episode ----

    /// The fixture: the player in the kit at the arena's start, the wave WAVE_AFTER ticks on.
    fn begin(&mut self) {
        if let Some(pool) = self.pool.as_ref().filter(|_| self.kit.is_none()) {
            (self.drawn, self.lo) = pool.draw(&mut self.c);
        } else {
            self.lo = self.kit.as_ref().unwrap_or_else(|| kit()).clone();
        }
        let mut p = self.lo.start;
        (p.w, p.run) = (Walker::new(START.0, START.1), true);
        (p.restore, p.spec_restore) = (self.p.restore, self.p.spec_restore);
        if !self.lo.own {
            p.lock_until = self.tick + 1; // Inferno.enter's 3 ticks, two of them the reset's: a click of the first step is dropped
        }
        self.p = p;
        self.nmobs = 0;
        self.keys = 0;
        self.q.truncate(0);
        self.packets = crate::duel::Line::new(Packet::Walk(0, 0));
        self.hits.clear();
        self.shots.clear();
        self.q.push(Pulse::Run);
        // InfernoRun.begin: the supports before Zuk's wave (made outside the player's rolls: no draw), the first wave 12 ticks on
        let wave = if self.wave_hi > self.cfg.wave { self.cfg.wave + self.c.random(self.wave_hi.min(69) - self.cfg.wave + 1) } else { self.cfg.wave };
        (self.wave, self.wave_started, self.reached, self.cleared, self.nfallen, self.nprayed, self.nsupports, self.standing) = (wave, 0, wave, 0, 0, 0, 0, 0);
        if self.wave < 69 {
            for (i, &sw) in supports().iter().enumerate() {
                let k = self.add_mob(SUPPORT, sw, false);
                self.mobs[k].restore = 0; // made at the reset, its SkillRestore joined by the first tick
                self.supports[i] = self.mobs[k].key;
                self.nsupports += 1;
                self.standing |= 1 << i;
            }
        }
        self.next_wave = self.tick + WAVE_AFTER;
        (self.begun, self.next_attack, self.glyph_dir, self.glyph_pause, self.set_at, self.set_paused, self.paused_at, self.jad_called, self.enraged) = (false, 0, 1, 0, 0, false, 0, false, false);
        (self.steps, self.ticks, self.done, self.returned) = (0, 0, false, 0.0);
        (self.goal_hp, self.dealt_total, self.kills, self.taken, self.step_kills, self.won, self.ndying) = (1200, 0, 0, 0, 0, false, 0);
        self.ev = [0.0; 5];
        self.last_hp = self.p.hp;
        self.doses = self.all_doses();
        (self.food, self.ate) = (self.foods(), 0);
        self.lo.refresh(&mut self.p);
        self.start_in();
        self.look();
    }

    /// A training start (C7's curriculum, never the engine's): with share `cover` the fight already begun and the
    /// player in the middle of the glyph's cover (its x anywhere on its run, either way), and with share `late` Zuk at
    /// 241-479 hitpoints, so Jad comes on the first tick, the player in the cover too; and with share `set` of the episodes
    /// not begun in Jad's phase Zuk at 601-1200 with a set (Jal-Xil and Jal-Zek) coming for the glyph on the first tick, the
    /// player in the cover (zuk-spec2-result: every death came with a monster up, a phase under 1% of its samples); in any,
    /// Zuk's blast 1-14 ticks off. With share `weak` of the set and Jad-phase starts their monsters are there from the start
    /// at 1 to their full hitpoints each, drawn evenly (zuk-spec3-result: from a full set or Jad every start died, and none shot a monster).
    /// All 0: no draw.
    fn start_in(&mut self) {
        let draw = |c: &mut JavaRandom, share: f64| share > 0.0 && (c.random(1 << 20) as f64) < share * (1 << 20) as f64;
        let (cover, late) = (draw(&mut self.c, self.cover), draw(&mut self.c, self.late));
        let set = !late && draw(&mut self.c, self.set);
        let cover = cover || late || set; // Jad's phase in cover, as a fight reaches 480 there (zuk-spec: out of it every late start died to the first blast)
        let weak = (late || set) && draw(&mut self.c, self.weak);
        self.start = if weak { 5 + late as i32 } else if set { 4 } else { cover as i32 + 2 * late as i32 };
        self.start_hp = 1200;
        if self.start == 0 {
            return;
        }
        self.zuk_begin();
        let gx = GLYPH_LO + self.c.random(GLYPH_HI - GLYPH_LO + 1);
        let g = self.find(GLYPH).expect("the glyph");
        self.mobs[g].w = Walker::new(gx, GLYPH_Y);
        self.glyph_dir = if self.c.random(2) == 0 { 1 } else { -1 };
        self.next_attack = self.tick + 1 + self.c.random(14);
        if cover {
            self.p.w = Walker::new(gx + 1, SHIELD_Y.0 + self.c.random(SHIELD_Y.1 - SHIELD_Y.0 + 1));
        }
        if late || set {
            let z = self.zuk().expect("Zuk");
            self.mobs[z].hp = if late { 241 + self.c.random(239) } else { 601 + self.c.random(600) };
            self.goal_hp = self.mobs[z].hp;
            self.start_hp = self.goal_hp;
        }
        if set && !weak {
            self.set_at = self.tick; // zuk_tick sends the set on the first tick, the next 350 on
        }
        if weak {
            let sent: &[(i32, (i32, i32))] = if set { &[(XIL, XIL_AT), (ZEK, ZEK_AT)] } else { &[(JAD, JAD_AT)] };
            for &(id, at) in sent {
                self.minion(id, at);
                let k = self.nmobs - 1;
                self.mobs[k].hp = 1 + self.c.random(self.mobs[k].max);
            }
            if set {
                self.set_at = self.tick + SET_EVERY;
            } else {
                self.jad_called = true; // the set as zuk_tick's pause and call leave it, 175 later
                self.set_at += 175;
            }
        }
    }

    fn all_doses(&self) -> i32 {
        dose_count(&self.p.inv, &BREWS) + dose_count(&self.p.inv, &RESTORES) + dose_count(&self.p.inv, &BOOSTS)
    }

    /// The food and karambwans it carries.
    fn foods(&self) -> i32 {
        if self.lo.own { 0 } else { self.p.count(self.lo.build.food) + self.p.count(KARAMBWAN) }
    }

    /// NPC.create and init at `at`.
    fn spawn(&mut self, id: i32, at: (i32, i32), aggressive: bool) -> usize {
        let k = self.add_mob(id, at, aggressive);
        // Entity.init's auto timers: AntiMacro.onRegister draws its first delay before it drops itself from an NPC
        if !self.apart {
            self.r.random2(3000, 9001);
        }
        k
    }

    /// A monster made at `at`, no draw (the supports, made outside the player's rolls).
    fn add_mob(&mut self, id: i32, at: (i32, i32), aggressive: bool) -> usize {
        let d = data().npc(id);
        self.keys += 1;
        let k = self.nmobs;
        assert!(k < MOBS, "the arena's monsters overflow");
        self.entries += 1;
        // its SkillRestore joins the running timers at the end of its first tick's pass (TimerManager.newTimers): -1
        self.mobs[k] = Mob { key: self.keys, id, size: d.size, hp: d.hp, max: d.hp, w: Walker::new(at.0, at.1), c: Combat::default(), aggressive, died: -1, restore: -1, combat_until: -1, style: -1, healing: -1, next: 0, on_glyph: false, healers: false, lava_at: 0,
            speed: d.speed, lock: 0, dig_at: -1, dig: -1, tele: None, raised: false, soft: Soft { seq: self.entries, ..Soft::new(id) } };
        self.nmobs += 1;
        k
    }

    /// InfernoRun.spawn: a monster of the run, after the player when [target] unless it is a Jal-Nib with supports left
    /// to chew. Each is aggressive, a Jal-Nib too: NPC.init takes its config's `aggressive` over the run's setting.
    fn run_spawn(&mut self, id: i32, at: (i32, i32), target: bool) -> usize {
        let k = self.spawn(id, at, true);
        if target && (id != NIB || self.nsupports == 0) {
            self.mob_attack(k, 0);
        }
        k
    }

    /// CombatPulse.attack by a monster at `victim` (0 the player, a monster's key).
    fn mob_attack(&mut self, k: usize, victim: i32) {
        if self.mobs[k].lock > self.tick || (victim == self.mobs[k].c.victim && self.mobs[k].c.running) {
            return;
        }
        if victim > 0 {
            if let Some(v) = self.mob(victim) {
                self.mobs[v].w.reset();
            }
        }
        let m = &mut self.mobs[k];
        m.c.victim = victim;
        m.c.prev = None;
        m.c.timeout = 0;
        if !m.c.running {
            m.c.running = true;
            m.w.reset();
            let key = m.key;
            self.q.push(Pulse::Combat(key));
        }
    }

    /// The player clicks a monster (its key).
    fn attack(&mut self, key: i32) {
        if self.p.c.victim == key && self.p.attacking() {
            return;
        }
        if let Some(v) = self.mob(key) {
            if self.mobs[v].id != ZUK {
                self.mobs[v].w.reset();
            }
        }
        let p = &mut self.p;
        p.c.victim = key; // the chase keeps its last path's end over a new attack (MovementPulse.previousLoc)
        p.c.timeout = 0;
        if !p.attacking() || !p.c.running {
            if p.current == 2 {
                p.walk_on = false;
            }
            p.current = 1;
            p.c.running = true;
            p.w.reset();
            self.q.push(Pulse::Combat(0));
        }
    }

    // ---- the run and Zuk ----

    /// InfernoRun.tick: the protection prayed now, ZukFight.tick once he came, then the wave when it is due or the last
    /// one cleared.
    fn run_pulse(&mut self) {
        if self.nmobs > MOBS - 16 {
            self.compact();
        }
        let pr = OVERHEADS.iter().position(|&o| self.p.praying(o)).map_or(0, |k| k as u8 + 1);
        if self.nprayed == 8 {
            self.prayed.copy_within(1.., 0);
            self.nprayed -= 1;
        }
        self.prayed[self.nprayed] = pr;
        self.nprayed += 1;
        if self.begun {
            self.zuk_tick();
        }
        if self.next_wave >= 0 && self.next_wave <= self.tick {
            self.next_wave = -1;
            self.spawn_wave();
        } else if self.next_wave < 0 && !self.begun && !(0..self.nmobs).any(|k| self.monster(k) && self.alive(k)) {
            self.wave_cleared();
        }
    }

    /// InfernoRun.spawnWave: Zuk's (the supports down unhurting), or the wave's monsters on the shuffled spots, the
    /// Jal-Nibs on their own tiles.
    fn spawn_wave(&mut self) {
        self.wave_started = self.tick;
        self.nfallen = 0;
        if self.wave == 69 {
            while self.nsupports > 0 {
                self.collapse(0, false);
            }
            self.zuk_begin();
            return;
        }
        self.compact();
        let mut spots = SPOTS;
        for i in (2..=spots.len()).rev() {
            let j = self.r.next_int(i as i32) as usize; // Collections.shuffle
            spots.swap(i - 1, j);
        }
        let (mut spot, mut nib) = (0, 0);
        for id in wave_monsters(self.wave) {
            if id == NIB {
                self.run_spawn(NIB, (30 + nib % 3, 28 + nib / 3), true);
                nib += 1;
                continue;
            }
            let k = self.run_spawn(id, spots[spot % spots.len()], true);
            spot += 1;
            if id == W_JAD && self.wave == 68 {
                self.mobs[k].speed = 9;
            }
        }
    }

    /// InfernoRun.cleared: wave 66's brings the supports down unhurting; the next wave 9 ticks on.
    fn wave_cleared(&mut self) {
        if self.wave >= 69 {
            return;
        }
        if self.wave == 66 {
            while self.nsupports > 0 {
                self.collapse(0, false);
            }
        }
        self.wave += 1;
        self.next_wave = self.tick + WAVE_DELAY;
    }

    /// InfernoRun.collapse: the support's loc and monster gone and, when [hurts], half the hitpoints of everyone beside
    /// it (the player, then the run's monsters standing), the Jal-Nibs then after the player once no support stands.
    fn collapse(&mut self, i: usize, hurts: bool) {
        let key = self.supports[i];
        self.supports.copy_within(i + 1..self.nsupports, i);
        self.nsupports -= 1;
        let s = self.mob(key).expect("the support");
        let sw = self.mobs[s].w.at();
        if let Some(b) = supports().iter().position(|&x| x == sw) {
            self.standing &= !(1 << b);
        }
        if self.mobs[s].died < 0 {
            self.mobs[s].died = self.tick;
        }
        if !hurts {
            return;
        }
        let near = |at: (i32, i32), size: i32| at.0 + size - 1 >= sw.0 - 1 && at.0 <= sw.0 + 3 && at.1 + size - 1 >= sw.1 - 1 && at.1 <= sw.1 + 3;
        let standing: Vec<i32> = (0..self.nmobs).filter(|&k| self.monster(k) && self.alive(k)).map(|k| self.mobs[k].key).collect();
        if near(self.p.w.at(), 1) {
            let h = self.p.hp / 2;
            self.hurt(0, h);
        }
        for key in standing {
            if let Some(k) = self.mob(key).filter(|&k| self.alive(k)) {
                if near(self.mobs[k].w.at(), self.mobs[k].size) {
                    let h = self.mobs[k].hp / 2;
                    self.mob_hurt(k, h);
                }
            }
        }
        for k in 0..self.nmobs {
            if self.mobs[k].id == NIB && self.alive(k) && self.nsupports == 0 {
                self.mob_attack(k, 0);
            }
        }
    }

    /// ImpactHandler.manualHit on a monster: capped at its hitpoints, no retaliation; its death if it falls.
    fn mob_hurt(&mut self, k: usize, hit: i32) {
        if !self.alive(k) {
            return;
        }
        self.hit_of(self.mobs[k].key, hit.min(self.mobs[k].hp));
        self.mobs[k].hp -= hit.min(self.mobs[k].hp);
        if self.mobs[k].hp < 1 {
            self.mob_died(k);
        }
    }

    /// A monster's death as it starts (DeathTask.start): its fight over, the player's at it too; a support's fall
    /// (SupportBehavior), a Jal-Ak's split and the fallen a Jal-Zek may raise (InfernoRun.died).
    fn mob_died(&mut self, k: usize) {
        let m = self.mobs[k];
        self.mobs[k].died = self.tick;
        self.mobs[k].c.running = false;
        self.won |= m.id == ZUK;
        if self.p.c.victim == m.key {
            self.p.stop_combat();
        }
        if m.id == SUPPORT {
            if let Some(i) = self.supports[..self.nsupports].iter().position(|&x| x == m.key) {
                self.collapse(i, true);
            }
            return;
        }
        let at = m.w.at();
        if m.id == AK {
            self.run_spawn(AK_MEJ, at, true);
            self.run_spawn(AK_XIL, (at.0 + 1, at.1), true);
            self.run_spawn(AK_KET, (at.0, at.1 + 1), true);
        }
        if RAISABLE.contains(&m.id) && !m.raised && self.nfallen < self.fallen.len() {
            self.fallen[self.nfallen] = (m.id, at);
            self.nfallen += 1;
        }
    }

    /// Jal-Zek's tick: every 4 ticks while the wave has fallen, a 1 in 10 to raise the first (InfernoRun.raise: back at
    /// half its hitpoints, never raised again), its next attack 8 ticks off.
    fn zek_tick(&mut self, k: usize) {
        if self.nfallen == 0 || self.tick < self.mobs[k].next {
            return;
        }
        self.mobs[k].next = self.tick + 4;
        if self.r.random(10) == 0 {
            let (id, at) = self.fallen[0];
            self.fallen.copy_within(1..self.nfallen, 0);
            self.nfallen -= 1;
            let n = self.run_spawn(id, at, true);
            self.mobs[n].raised = true;
            self.mobs[n].hp = self.mobs[n].max / 2;
            let c = &mut self.mobs[k].c;
            c.next_attack = c.next_attack.max(self.tick) + 8;
        }
    }

    /// Jal-ImKot's tick: its timer run out (the wave's start + 50 at first) and not beside the player, it digs (Jal.dig):
    /// its fight stopped, locked, up beside the player 3 ticks on.
    fn imkot_tick(&mut self, k: usize) {
        let at = if self.mobs[k].dig_at < 0 { self.wave_started + 50 } else { self.mobs[k].dig_at };
        if self.tick < at || adjacent(self.mobs[k].w.at(), self.mobs[k].size, self.p.w.at(), 1) {
            return;
        }
        let m = &mut self.mobs[k];
        m.dig_at = self.tick + 1000;
        m.c.running = false;
        m.c.victim = -1;
        m.lock = self.tick + 10;
        m.dig = 0;
        let key = m.key;
        self.q.push(Pulse::Dig(key));
    }

    /// The dig's pulse: beside the player (south, north, west, east, the first whose tiles are on the floor), unlocked,
    /// after the player with its next attack 6 ticks off, its timer 40-60 on.
    fn emerge(&mut self, k: usize) {
        let (p, s) = (self.p.w.at(), self.mobs[k].size);
        let sides = [(p.0 - 1, p.1 - s), (p.0 - 1, p.1 + 1), (p.0 - s, p.1 - 1), (p.0 + 1, p.1 - 1)];
        let floor = |(x, y): (i32, i32)| x >= FLOOR.0 .0 && y >= FLOOR.1 .0 && x + s - 1 <= FLOOR.0 .1 && y + s - 1 <= FLOOR.1 .1;
        let to = sides.iter().copied().find(|&t| floor(t)).unwrap_or(sides[0]);
        self.mobs[k].tele = Some(to);
        self.mobs[k].lock = 0;
        self.mob_attack(k, 0);
        let c = &mut self.mobs[k].c;
        c.next_attack = c.next_attack.max(self.tick) + 6;
        self.mobs[k].dig_at = self.tick + self.r.random2(40, 61);
    }

    /// Jal.chew: a Jal-Nib walks to the nearest support's south side and hits it 2-4 every 4 ticks once beside it.
    fn chew(&mut self, k: usize) {
        let me = self.mobs[k].w.at();
        let dist = |sw: (i32, i32)| (((sw.0 - me.0) * (sw.0 - me.0) + (sw.1 - me.1) * (sw.1 - me.1)) as f64).sqrt();
        let mut best: Option<(usize, f64)> = None;
        for i in 0..self.nsupports {
            let s = self.mob(self.supports[i]).unwrap();
            let d = dist(self.mobs[s].w.at());
            if best.map_or(true, |(_, b)| d < b) {
                best = Some((s, d));
            }
        }
        let Some((s, _)) = best else { return };
        let (sw, ss) = (self.mobs[s].w.at(), self.mobs[s].size);
        if !adjacent(me, self.mobs[k].size, sw, ss) {
            if !self.mobs[k].w.moving {
                let w = &mut self.mobs[k].w;
                w.reset();
                w.add_path(sw.0 + 1, sw.1 - 1);
            }
            return;
        }
        if self.tick < self.mobs[k].next {
            return;
        }
        self.mobs[k].next = self.tick + 4;
        let hit = self.r.random2(2, 5);
        self.mob_hurt(s, hit);
    }

    /// ZukFight.begin: the glyph, then Zuk.
    fn zuk_begin(&mut self) {
        self.begun = true;
        self.spawn(GLYPH, ((GLYPH_LO + GLYPH_HI) / 2, GLYPH_Y), false);
        self.spawn(ZUK, ZUK_AT, true);
        self.next_attack = self.tick + 14;
        self.set_at = self.tick + SET_EVERY;
    }

    fn zuk_tick(&mut self) {
        let Some(z) = self.zuk().filter(|&z| self.alive(z)) else { return };
        let now = self.tick;
        self.move_glyph();
        let hp = self.mobs[z].hp;
        if !self.set_paused && !self.jad_called && hp <= 600 {
            self.set_paused = true;
            self.paused_at = now;
            self.set_at += 175;
        }
        if !self.jad_called && hp <= 480 {
            self.jad_called = true;
            if self.set_paused {
                self.set_at += now - self.paused_at;
            }
            self.set_paused = false;
            self.minion(JAD, JAD_AT);
        }
        if !self.set_paused && now >= self.set_at {
            self.set_at = now + SET_EVERY;
            self.minion(XIL, XIL_AT);
            self.minion(ZEK, ZEK_AT);
        }
        if !self.enraged && hp <= 240 {
            // enrage: four Jal-MejJak heal him until the player hits them
            self.enraged = true;
            let zk = self.mobs[z].key;
            for at in MEJJAKS {
                let m = self.spawn(MEJJAK, at, false);
                self.mobs[m].healing = zk;
            }
        }
        if now >= self.next_attack {
            self.next_attack = now + if self.enraged { 7 } else { 10 };
            let zk = self.mobs[z].key;
            if !self.shielded() {
                let hit = self.r.random(MAX_HIT + 1);
                self.late(zk, 0, hit, 4);
            } else if let Some(g) = self.glyph() {
                self.swing_of(zk, self.mobs[g].key, 1, -1); // a blast the glyph takes, on the record
            }
        }
        // the minions (the run's monsters but Jad's healers), in the order they came
        let glyph = self.glyph();
        for k in 0..self.nmobs {
            let m = self.mobs[k];
            if !self.alive(k) || matches!(m.id, ZUK | GLYPH | HURKOT) {
                continue;
            }
            if m.id == MEJJAK && m.healing >= 0 {
                if now % 3 == 0 {
                    let heal = self.r.random2(15, 25);
                    self.mobs[z].hp = (self.mobs[z].hp + heal).min(self.mobs[z].max);
                    self.swing_of(m.key, self.mobs[z].key, 2, -1);
                }
            } else if m.id == MEJJAK {
                self.lava(k, now);
            } else if m.on_glyph && glyph.is_none() {
                self.mobs[k].on_glyph = false;
                self.mob_attack(k, 0);
            }
        }
    }

    /// ZukFight.minion: a monster of the run's that goes for the glyph while it stands, else the player.
    fn minion(&mut self, id: i32, at: (i32, i32)) {
        let n = self.spawn(id, at, true);
        match self.glyph() {
            Some(g) => {
                let gk = self.mobs[g].key;
                self.mobs[n].on_glyph = true;
                self.mob_attack(n, gk);
            }
            None => self.mob_attack(n, 0),
        }
    }

    /// Jal.callHealers: a Jad at half its hitpoints calls Yt-HurKot along its north edge, each beside it: Zuk's three of
    /// his own, wave 67's five, else three.
    fn call_healers(&mut self, j: usize) {
        self.mobs[j].healers = true;
        let (jat, js, jk) = (self.mobs[j].w.at(), self.mobs[j].size, self.mobs[j].key);
        let zuks = self.mobs[j].id == JAD;
        let (n, id) = if zuks { (3, HURKOT) } else { (if self.wave == 67 { 5 } else { 3 }, W_HURKOT) };
        for i in 0..n {
            let h = self.spawn(id, (jat.0 + i + (js - n) / 2, jat.1 + js), false);
            self.mobs[h].healing = jk;
        }
    }

    /// Jal.heal: a healer beside its Jad heals it 15-24 every 4 ticks; away from it, it walks back; its Jad gone, it
    /// comes for the player.
    fn heal(&mut self, h: usize) {
        let Some(j) = self.mob(self.mobs[h].healing).filter(|&j| self.alive(j)) else {
            self.mobs[h].healing = -1;
            self.mobs[h].aggressive = true;
            self.mob_attack(h, 0);
            return;
        };
        if self.tick < self.mobs[h].next {
            return;
        }
        let (jat, js) = (self.mobs[j].w.at(), self.mobs[j].size);
        if !adjacent(self.mobs[h].w.at(), self.mobs[h].size, jat, js) {
            let w = &mut self.mobs[h].w;
            w.reset();
            w.add_path(jat.0, jat.1 - 1);
            return;
        }
        self.mobs[h].next = self.tick + 4;
        let heal = self.r.random2(15, 25);
        self.mobs[j].hp = (self.mobs[j].hp + heal).min(self.mobs[j].max);
        self.swing_of(self.mobs[h].key, self.mobs[j].key, 0, -1);
    }

    /// ZukFight.lava: a MejJak no longer healing rains lava every 3 ticks on a tile 2-5 south of it, 5-10 to the player
    /// in its 3x3 as it lands 2 ticks on.
    fn lava(&mut self, k: usize, now: i32) {
        if now < self.mobs[k].lava_at {
            return;
        }
        self.mobs[k].lava_at = now + 3;
        self.swing_of(self.mobs[k].key, 0, 2, -1);
        let dx = self.r.random2(-2, 3);
        let dy = self.r.random2(2, 6);
        let to = (self.mobs[k].w.x + dx, self.mobs[k].w.y - dy);
        let slot = self.put_hit(Hit { live: true, by: self.mobs[k].key, at: 0, delay: 2, passed: 0, impact: false, est: 0, style: 5, shot: 0, lands: false, to });
        self.q.push(Pulse::Late(slot));
    }

    /// ZukFight.moveGlyph: a tile a tick (walked in the glyph's own tick), 5 ticks' rest at each end.
    fn move_glyph(&mut self) {
        let Some(g) = self.glyph() else { return };
        if self.glyph_pause > 0 {
            self.glyph_pause -= 1;
            return;
        }
        let x = self.mobs[g].w.x + self.glyph_dir;
        let w = &mut self.mobs[g].w;
        w.reset();
        w.add_path(x.clamp(GLYPH_LO, GLYPH_HI), GLYPH_Y);
        if x <= GLYPH_LO || x >= GLYPH_HI {
            self.glyph_dir = -self.glyph_dir;
            self.glyph_pause = 5;
        }
    }

    /// ZukFight.glyphXIn: the glyph's x in `ticks` ticks as moveGlyph will move it.
    pub fn glyph_x_in(&self, ticks: i32) -> i32 {
        let Some(g) = self.find(GLYPH) else { return -1 };
        let (mut x, mut d, mut p) = (self.mobs[g].w.x, self.glyph_dir, self.glyph_pause);
        for _ in 0..ticks {
            if p > 0 {
                p -= 1;
            } else {
                let nx = x + d;
                x = nx.clamp(GLYPH_LO, GLYPH_HI);
                if nx <= GLYPH_LO || nx >= GLYPH_HI {
                    d = -d;
                    p = 5;
                }
            }
        }
        x
    }

    /// ZukFight.shielded: the player behind the glyph now.
    pub fn shielded(&self) -> bool {
        let Some(g) = self.glyph() else { return false };
        let (gx, at) = (self.mobs[g].w.x, self.p.w.at());
        at.0 >= gx - 1 && at.0 <= gx + 3 && at.1 >= SHIELD_Y.0 && at.1 <= SHIELD_Y.1
    }

    /// A hit on the record: `est` on the player (0) or the monster of a key.
    fn hit_of(&mut self, to: i32, est: i32) {
        if let Some(t) = self.tape.as_deref_mut() {
            t.hit(to as usize, est.max(0), if est >= 0 { 1 } else { -1 });
        }
    }
    /// A swing on the record, by key (crate::tape::caves places them at the frame).
    fn swing_of(&mut self, by: i32, at: i32, style: i32, weapon: i32) {
        if let Some(t) = self.tape.as_deref_mut() {
            t.swing(by as usize, at, style, -1, false, weapon);
        }
    }

    /// Whom Turmoil counts by (AncientCurses.turmoil): the monster the player fights now, none between fights.
    fn faced(&mut self) {
        if self.p.curses {
            self.p.foe = self.mob(self.p.c.victim).map_or([0; 3], |k| { let lv = &self.mobs[k].soft.lv; [lv[ATT], lv[STR], lv[DEF]] });
        }
    }

    /// ImpactHandler.manualHit with ticks: a pulse that lands `hit` after `ticks`.
    fn late(&mut self, by: i32, at: i32, hit: i32, ticks: i32) {
        self.swing_of(by, at, 1, -1);
        let slot = self.put_hit(Hit { live: true, by, at, delay: ticks, passed: 0, impact: false, est: hit, style: 4, shot: 0, lands: false, to: (0, 0) });
        self.q.push(Pulse::Late(slot));
    }

    // ---- swinging ----

    /// The player's canSwing at its victim by the style in hand: 0 no, 1 from where it stands, 2 while its victim moves.
    fn player_can_swing(&mut self) -> u8 {
        let v = self.p.c.victim;
        let ((vx, vy), vs) = self.place(v);
        let me = self.p.w.at();
        let reach = self.p.swing_reach();
        if reach == 0 {
            let m = self.mobs[self.mob(v).expect("its victim")];
            let kind = loadout::can_melee(self.g(), &self.p, (vx, vy), vs, m.w.moving, m.c.running && m.c.victim == 0);
            if kind == 1 && !loadout::striding(&self.p, (vx, vy)) {
                self.p.w.reset();
            }
            return kind;
        }
        if !clipped(self.g(), me, 1, (vx, vy), vs, false) {
            return 0;
        }
        let reach = (vs >> 1) + reach;
        let centre = (vx + (vs >> 1), vy + (vs >> 1));
        let mut kind = 1;
        let mut good = euclid(centre, me) <= reach as f64;
        if self.moving(v) && !good {
            good = euclid(centre, me) <= (reach + 1) as f64;
            kind = 2;
        }
        let inside = me.0 >= vx && me.0 < vx + vs && me.1 >= vy && me.1 < vy + vs;
        if good && !inside {
            if self.p.pulse_style == 2 && self.p.swings_by_style() {
                self.p.spec_on = false; // a spell's reach read: the weapon's tab is put up again, the bar off
            }
            if kind == 1 {
                self.p.w.reset();
            }
            return kind;
        }
        0
    }

    fn around(&self) -> loadout::Around<'static> {
        loadout::Around { tick: self.tick, ground: self.g(), bolt_effects: self.cfg.bolt_effects, rune_saving: self.cfg.rune_saving, xp: self.cfg.xp }
    }

    /// The player's swing (loadout::swing), on its way until it lands.
    fn player_swing(&mut self) -> bool {
        let Some(vk) = self.mob(self.p.c.victim) else { return false };
        let cx = self.around();
        let Some(shot) = loadout::swing(&mut self.p, &mut self.mobs[..self.nmobs], vk, &mut self.r, &mut self.m, &cx) else { return false };
        self.throw(shot, self.mobs[vk].key);
        true
    }

    /// The player's `shot` at `victim` on its way.
    fn throw(&mut self, shot: Shot, victim: i32) {
        self.swing_of(0, victim, shot.style, self.p.weapon());
        if shot.mark {
            self.q.push(Pulse::Mark(victim, self.tick + 8));
        }
        let at = self.shots.iter().position(|s| !s.live).unwrap_or(self.shots.len());
        if at == self.shots.len() {
            self.shots.push(shot);
        } else {
            self.shots[at] = shot;
        }
        if shot.now {
            self.land_shot(at);
            return;
        }
        let slot = self.put_hit(Hit { live: true, by: 0, at: victim, delay: shot.delay - 1, passed: 0, impact: false, est: 0, style: shot.style, shot: at as u8, lands: false, to: (0, 0) });
        self.q.push(Pulse::Hit(slot));
    }

    /// The player's shot landing: the bolt's effect, every hit, then each one hit's answer (CombatSwingHandler.impact, onImpact).
    fn land_shot(&mut self, at: usize) {
        let shot = self.shots[at];
        let hits = &shot.to[..shot.n as usize];
        let mut after = false;
        for (j, h) in hits.iter().enumerate() {
            let Some(k) = self.mob(h.key).filter(|&k| self.mobs[k].hp > 0) else { continue };
            let (est, own) = if j == 0 && shot.bolt >= 0 { loadout::bolt(&mut self.p, &mut self.mobs[k], &shot, h.est, &mut self.r, self.cfg.bolt_effects) } else { (h.est, 0) };
            if own > 0 {
                self.hurt(0, own);
            }
            self.mobs[k].combat_until = self.tick + 16;
            if est >= 0 {
                self.strike(k, est);
            }
            if h.second >= 0 {
                if shot.later && !(shot.snap && euclid(self.p.w.at(), self.mobs[k].w.at()) <= 2.0) {
                    after = true
                } else {
                    self.apart = shot.style == 1;
                    self.strike(k, h.second);
                    self.apart = false;
                }
            }
        }
        if after {
            self.q.push(Pulse::After(at as u8));
        } else {
            self.shots[at].live = false;
        }
        if shot.now {
            return; // handleImpact alone
        }
        for h in hits {
            if let Some(k) = self.mob(h.key).filter(|&k| self.alive(k)) {
                self.felt(k);
            }
        }
    }

    /// The player's damage on a monster: capped at what it has left, its death if it falls.
    fn strike(&mut self, k: usize, est: i32) {
        if self.mobs[k].hp <= 0 || self.mobs[k].died >= 0 {
            return;
        }
        self.hit_of(self.mobs[k].key, est.min(self.mobs[k].hp));
        self.mobs[k].hp -= est.min(self.mobs[k].hp);
        if self.mobs[k].hp <= 0 {
            // the player's kill: its kill event as its death sequence ends (DeathTask.stop, NPC.finalizeDeath)
            if self.monster(k) && self.ndying < self.dying.len() {
                self.dying[self.ndying] = self.tick + death_ticks(self.mobs[k].id);
                self.ndying += 1;
            }
            self.mob_died(k);
        }
    }

    /// The player's hit on a monster left standing: a healer stops healing and comes for the player (Jal.removeHealing), a
    /// minion leaves the glyph for them, a MejJak stops healing (ZukFight.attacked); one idle fights back (Entity.onImpact).
    fn felt(&mut self, k: usize) {
        // a shot landing after the player fell answers nothing: the run is over, every fight with it stopped (InfernoRl.intercept)
        if self.p.dead {
            return;
        }
        let m = self.mobs[k];
        if matches!(m.id, HURKOT | W_HURKOT) && m.healing >= 0 {
            self.mobs[k].healing = -1;
            self.mobs[k].aggressive = true;
            self.mob_attack(k, 0);
        }
        if m.on_glyph {
            self.mobs[k].on_glyph = false;
            self.mob_attack(k, 0);
        }
        if m.id == MEJJAK {
            self.mobs[k].healing = -1;
        }
        let m = self.mobs[k];
        if m.id != ZUK && !(m.c.running && m.c.victim >= 0) && m.lock <= self.tick && m.c.next_attack < self.tick {
            self.mob_attack(k, 0);
        }
    }

    /// A hit on its way: the first slot free, else one more.
    fn put_hit(&mut self, hit: Hit) -> u8 {
        let slot = self.hits.iter().position(|h| !h.live).unwrap_or(self.hits.len());
        if slot == self.hits.len() {
            self.hits.push(hit);
        } else {
            self.hits[slot] = hit;
        }
        slot as u8
    }

    // ---- hits landing ----

    /// A hit that is no swing (ImpactHandler.manualHit): capped at the hitpoints, no prayer, no retaliation.
    fn hurt(&mut self, at: i32, hit: i32) {
        if at == 0 {
            if self.p.dead {
                return;
            }
            self.hit_of(0, hit.min(self.p.hp));
            self.p.hp -= hit.min(self.p.hp);
            if self.p.hp < 1 {
                self.player_died();
            }
        }
    }

    /// A swing's hit landing (CombatSwingHandler.impact: the bolt's effect, then handleImpact).
    fn land(&mut self, h: Hit) {
        if h.at == 0 {
            // JalSwing.impact: a hit read as it lands meets the prayer now; capped at the hitpoints
            // the hits after the one that kills still land (InfernoRl.intercept: no death sequence); the own kit's runs are held without
            if self.p.dead && self.lo.own {
                return;
            }
            let mut est = h.est;
            if h.lands && self.p.praying(OVERHEADS[h.style as usize]) {
                est = 0;
            }
            self.hit_of(0, est.min(self.p.hp));
            self.p.hp -= est.min(self.p.hp);
            if self.p.hp < 1 {
                self.player_died();
            }
            // Entity.onImpact: a player idle when hit fights back, the hit that kills it too (InfernoRl.intercept has
            // stopped its fight by then)
            if !self.p.attacking() && self.p.c.next_attack < self.tick && !self.p.w.has_path() && !(self.p.current == 2 && self.p.walk_on) {
                self.attack(h.by);
            }
            // JalSwing's onHit: a Jal-MejRah's unprayed hit drains 3 run energy and a combat stat a level; a Jal-ImKot's
            // starts its dig timer again past the wave's first 30 ticks
            match self.mob(h.by).map(|b| self.mobs[b].id) {
                Some(MEJRAH) if !self.p.praying(P_MISSILES) => {
                    self.p.run_energy = (self.p.run_energy - 3.0).max(0.0);
                    let s = [ATT, STR, DEF, RNG, MAG][self.r.random(5) as usize];
                    self.p.dynamic[s] = (self.p.dynamic[s] - 1).max(0);
                }
                Some(IMKOT) if self.tick - self.wave_started >= 30 => {
                    let b = self.mob(h.by).unwrap();
                    self.mobs[b].dig_at = self.tick + self.r.random2(40, 61);
                }
                _ => {}
            }
            if !self.lo.own {
                for d in self.p.struck(est, &mut self.r) {
                    if let Some(j) = self.mob(h.by).filter(|_| d > 0) {
                        self.strike(j, d);
                    }
                }
            }
            return;
        }
        let Some(k) = self.mob(h.at) else { return };
        if self.mobs[k].hp <= 0 {
            return;
        }
        // a monster's on another: the glyph's, which answers nothing
        self.hit_of(h.at, h.est.min(self.mobs[k].hp));
        self.mobs[k].hp -= h.est.min(self.mobs[k].hp);
        if self.mobs[k].hp <= 0 {
            self.mob_died(k);
        }
    }

    /// InfernoRl.intercept: no death sequence; the player's fight and the monsters' at it stop where they stand.
    fn player_died(&mut self) {
        self.p.dead = true;
        self.p.stop_combat();
        self.p.current = 0;
        self.p.walk_on = false;
        let at = self.p.w.at();
        for k in 0..self.nmobs {
            if self.mobs[k].c.victim == 0 && cheb(self.mobs[k].w.at(), at) <= 32 {
                self.mobs[k].c.running = false;
                self.mobs[k].c.victim = -1;
            }
        }
    }

    // ---- moving ----

    /// The player's combat pulse's MovementPulse.updatePath toward its victim (jad.rs's).
    fn player_chase(&mut self) {
        let v = self.p.c.victim;
        let (at, vs) = self.place(v);
        // MovementPulse.checkAllowMovement: a victim walking at the player in its own fight is waited for
        if let Some(k) = self.mob(v) {
            let x = &self.mobs[k];
            let path1 = x.w.qlen == 1 && (x.w.queue[x.w.qhead].x as i32, x.w.queue[x.w.qhead].y as i32) == at;
            if x.w.has_path() && x.c.running && x.c.victim == 0 && self.p.waits(at, self.cfg.close_in) && !path1 {
                return;
            }
        }
        let me = self.p.w.at();
        let loc = if !self.moving(v) && standing_in(me.0, me.1, 1, 1, at.0, at.1, vs, vs) { border(self.g(), me, 1, at, vs) } else { None };
        if loc.is_some() && self.p.c.prev == loc && self.p.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _, _) = if mag >= crate::path::WALK_REACH {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (to.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
            self.p.c.truncated = true;
            walk(self.g(), me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            self.p.c.interact = None;
            self.p.c.truncated = false;
            walk(self.g(), me, to, if loc.is_some() { 0 } else { vs })
        };
        if !points.is_empty() {
            self.p.w.reset();
            for &(x, y) in &points {
                self.p.w.add_path(x, y);
            }
            if self.p.c.interact.is_none() {
                self.p.c.interact = points.last().copied();
            }
        }
        self.p.c.prev = loc;
    }

    /// The walk click's MovementPulse.update; true when it ends.
    fn walk_pulse(&mut self) -> bool {
        let g = self.g();
        let p = &mut self.p;
        let me = p.w.at();
        if p.walk_interact.is_none() || (p.w.qlen <= 1 && euclid(p.walk_interact.unwrap(), me) > 0.0) || (p.walk_truncated && euclid(p.walk_to, me) < 14.0) {
            let mag = euclid(me, p.walk_to);
            let (points, _, _) = if mag >= crate::path::WALK_REACH {
                let (vx, vy) = ((p.walk_to.0 - me.0) as f64 / mag * crate::path::WALK_REACH, (p.walk_to.1 - me.1) as f64 / mag * crate::path::WALK_REACH);
                p.walk_truncated = true;
                walk(g, me, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
            } else {
                p.walk_interact = None;
                p.walk_truncated = false;
                walk(g, me, p.walk_to, 0)
            };
            if !points.is_empty() {
                p.w.reset();
                for &(x, y) in &points {
                    p.w.add_path(x, y);
                }
                if p.walk_interact.is_none() {
                    p.walk_interact = points.last().copied();
                }
            }
        }
        if p.walk_interact == Some(me) {
            return true;
        }
        if p.stall_at == Some(me) && p.w.qlen == 0 {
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

    /// WalkingQueue.update for the player: a step, a second when it runs, run energy drained or restored.
    fn player_walk(&mut self) {
        let p = &mut self.p;
        p.w.moving = false;
        p.ran = false;
        let Some(first) = p.w.poll() else {
            p.energy(false);
            return;
        };
        if p.run_energy < 1.0 {
            p.run = false;
        }
        let point = if first.dir { Some(first) } else { p.w.poll() };
        let second = if p.run { p.w.poll() } else { None };
        if point.is_some_and(|pt| !pt.dir) {
            return;
        }
        p.energy(second.is_some());
        p.ran = second.is_some();
        let (mut dx, mut dy) = point.map_or((0, 0), |pt| (pt.dx, pt.dy));
        if let Some(s) = second {
            dx += s.dx;
            dy += s.dy;
        }
        if dx != 0 || dy != 0 {
            p.w.x += dx;
            p.w.y += dy;
            p.w.moving = true;
        }
    }

    // ---- the tick ----

    fn attack_delay(&self, speed: i32) -> i32 {
        if self.cfg.attack_speed <= 1.0 { speed } else { ((speed as f64 / self.cfg.attack_speed).floor() as i32).max(1) }
    }

    /// CombatPulse.pulse for the player; true when it ends.
    fn player_combat(&mut self) -> bool {
        let v = self.p.c.victim;
        let Some(vk) = self.mob(v) else { return true };
        if self.mobs[vk].hp <= 0 || self.p.dead && self.lo.own {
            return true;
        }
        let kind = self.player_can_swing();
        if kind != 1 {
            self.player_chase();
            if kind != 2 {
                if self.p.w.moving {
                    return false;
                }
                self.p.c.timeout += 1;
                return self.p.c.timeout - 1 > 10;
            }
        }
        self.p.c.timeout = 0;
        if self.p.c.next_attack <= self.tick {
            let magic = self.p.cstyle() == 2;
            if !self.player_swing() {
                self.p.pulse_style = self.p.cstyle();
                return false;
            }
            let speed = self.p.pace(magic);
            self.p.c.next_attack = self.tick + self.attack_delay(speed);
            self.mobs[vk].combat_until = self.tick + 16;
        }
        self.mobs[vk].hp < 1 || self.p.hp < 1
    }

    /// CombatPulse.pulse for a monster; true when it ends.
    fn mob_combat(&mut self, k: usize) -> bool {
        let m = self.mobs[k];
        if !self.alive(k) {
            return true;
        }
        let vdead = if m.c.victim == 0 { self.p.dead } else { self.mob(m.c.victim).map_or(true, |j| !self.alive(j)) };
        if vdead {
            return true;
        }
        if m.id == ZUK {
            // his melee never reaches and he never walks (MovementPulse.updatePath leaves a never-walking NPC be): he
            // counts out his timeout
            let to = self.mobs[k].c.timeout;
            self.mobs[k].c.timeout += 1;
            return to > 10;
        }
        let kind = self.mob_can_swing(k);
        if kind != 1 {
            if m.soft.live && m.soft.bound > self.tick {
                return false; // CombatPulse.interactable: held, it makes no path
            }
            self.mob_chase(k);
            if kind != 2 {
                if self.mobs[k].w.moving {
                    return false;
                }
                let to = self.mobs[k].c.timeout;
                self.mobs[k].c.timeout += 1;
                return to > 10;
            }
        }
        self.mobs[k].c.timeout = 0;
        if m.c.next_attack <= self.tick {
            self.mob_swing(k);
            self.mobs[k].c.next_attack = self.tick + self.mobs[k].speed;
            // setCombatFlags: its victim is in combat for 10 seconds
            if let Some(v) = self.mob(m.c.victim) {
                self.mobs[v].combat_until = self.tick + 16;
            }
        }
        false
    }

    /// Jal.pick: the attack a Jal monster would make at its victim now (style, max hit, read for prayer as it lands);
    /// JalTok-Jad draws it each time. A Jal-MejJak has none of its own: an NPC's default melee.
    fn pick(&mut self, k: usize) -> (i32, i32, bool) {
        let m = self.mobs[k];
        let (v, vs) = self.place(m.c.victim);
        let close = adjacent(m.w.at(), m.size, v, vs);
        match m.id {
            NIB => (0, 4, false),
            MEJRAH => (1, 19, false),
            AK => {
                // Jal.akAttack: a style the prayer of 3 ticks before leaves open (melee only from beside)
                let prayed = self.prayed_ago(3) as i32 - 1;
                let styles: Vec<i32> = [1, 2, 0].into_iter().filter(|&st| (st != 0 || close) && st != prayed).collect();
                (styles[self.r.random(styles.len() as i32) as usize], 29, false)
            }
            AK_MEJ => (2, 18, false),
            AK_XIL => (1, 18, false),
            AK_KET => (0, 18, false),
            IMKOT => (0, 49, false),
            XIL | W_XIL => if close { (0, 19, false) } else { (1, 46, false) },
            ZEK | W_ZEK => if close { (0, 52, false) } else { (2, 70, false) },
            JAD | W_JAD => match self.r.random(if close { 3 } else { 2 }) {
                0 => (2, 113, true),
                1 => (1, 113, true),
                _ => (0, 113, false),
            },
            HURKOT | W_HURKOT => (0, 18, false),
            _ => (0, data().npc(m.id).max(0), false),
        }
    }

    /// JalSwing.canSwing: a melee from beside its victim (MeleeSwingHandler's), else a clear shot within 15 tiles. It runs
    /// in the combat pulse, outside the pair's scope: JalTok-Jad's and Jal-Ak's picks there draw from the world's
    /// generator, so beside its victim (where it may pick melee) it is taken as melee's.
    fn mob_can_swing(&mut self, k: usize) -> u8 {
        let m = self.mobs[k];
        let style = if matches!(m.id, JAD | W_JAD | AK) {
            let (v, vs) = self.place(m.c.victim);
            if adjacent(m.w.at(), m.size, v, vs) { 0 } else { 1 }
        } else {
            self.pick(k).0
        };
        if style == 0 {
            return self.melee_can_swing(k);
        }
        let m = self.mobs[k];
        let (v, vs) = self.place(m.c.victim);
        let me = m.w.at();
        if !clipped(self.g(), me, m.size, v, vs, false) {
            return 0;
        }
        let reach = (m.size >> 1) + (vs >> 1) + 15;
        if euclid((v.0 + (vs >> 1), v.1 + (vs >> 1)), (me.0 + (m.size >> 1), me.1 + (m.size >> 1))) <= reach as f64 {
            self.mobs[k].w.reset();
            return 1;
        }
        0
    }

    /// MeleeSwingHandler.canSwing for a monster (jad.rs's).
    fn melee_can_swing(&mut self, k: usize) -> u8 {
        use crate::jad::Fight as J;
        let m = self.mobs[k];
        let (v, vs) = self.place(m.c.victim);
        let me = m.w.at();
        let mut kind = 1;
        let mut good = J::can_melee(me, m.size, v, vs);
        let victim_fights_me = if m.c.victim == 0 { self.p.c.victim == m.key && self.p.c.running } else { self.mob(m.c.victim).map_or(false, |j| self.mobs[j].c.victim == m.key) };
        if !good && !victim_fights_me && self.moving(m.c.victim) && m.size == 1 {
            kind = 2;
            // from middle to middle (MeleeSwingHandler.canMelee); the own kit's runs are held with it from corner to corner
            good = if self.lo.own { euclid(me, v) <= 2.0 || J::can_melee(me, m.size, v, vs) } else { euclid(me, (v.0 + (vs >> 1), v.1 + (vs >> 1))) <= (2 + (vs >> 1)) as f64 };
        }
        if !clipped(self.g(), me, m.size, v, vs, true) || !J::step_towards(me, m.size, v, vs) {
            return 0;
        }
        let inside = me.0 >= v.0 && me.0 < v.0 + vs && me.1 >= v.1 && me.1 < v.1 + vs;
        if me == v || inside {
            return 0;
        }
        if m.w.moving && euclid(me, v) <= 2.0 && good {
            return kind;
        } else if good {
            if kind == 1 {
                self.mobs[k].w.reset();
            }
            return kind;
        }
        0
    }

    /// JalSwing.swing (an NPC's default melee for a MejJak): the attack picked again, its accuracy and the player's
    /// defence by its own style, the hit rolled, then adjustBattleState's prayer and Elysian unless it is read as it lands.
    fn mob_swing(&mut self, k: usize) {
        let m = self.mobs[k];
        let v = m.c.victim;
        let mut a = self.pick(k);
        if a.0 == 0 && self.melee_can_swing(k) != 1 {
            a = self.pick(k);
            if a.0 == 0 {
                return; // JalSwing.swing's `return 1`: nothing goes out
            }
        }
        let (style, max, lands) = a;
        self.mobs[k].style = style;
        self.swing_of(m.key, v, style, -1);
        let d = data().npc(m.id);
        let bt = match style { 2 => 3, 1 => 4, _ => if m.id == MEJJAK { d.bonus_type } else { melee_type(m.id) } };
        let level = m.soft.lv[match style { 2 => MAG, 1 => RNG, _ => ATT }]; // as it stands, drained or not
        let acc = (level + 9) * (d.bonus[bt as usize] + 64);
        self.faced();
        let def = if v == 0 {
            if style == 2 { self.p.rolls().magic_defence() } else { self.p.rolls().defence(bt) }
        } else {
            let vk = self.mob(v).unwrap();
            data().npc(self.mobs[vk].id).defence(style, bt)
        };
        let mut est = if self.m.next_double() < chance(acc, def, 1.0) { self.r.random(max + 1) } else { 0 };
        let (vat, vs) = self.place(v);
        let delay = if lands {
            4
        } else if style == 0 {
            1
        } else if style == 2 {
            1 + (1 + gap(m.w.at(), m.size, vat, vs)) / 3
        } else {
            1 + (euclid(m.w.at(), vat) * 0.3).ceil() as i32
        };
        if !lands && est > 0 && v == 0 {
            // CombatSwingHandler.formatHit among it: capped at the hitpoints the player has as it goes out
            let back;
            (est, back) = self.p.formatted(est, style, &mut self.r, self.tick);
            if back > 0 {
                self.q.push(Pulse::Back(m.key, back));
            }
        }
        let slot = self.put_hit(Hit { live: true, by: m.key, at: v, delay: delay - 1, passed: 0, impact: false, est, style, shot: 0, lands, to: (0, 0) });
        self.q.push(Pulse::Hit(slot));
    }

    /// A monster's combat MovementPulse.updatePath toward its victim (jad.rs's: the dumb path, at most 14 tiles a go).
    fn mob_chase(&mut self, k: usize) {
        let m = self.mobs[k];
        let (at, vs) = self.place(m.c.victim);
        let (vfights, vpath1) = if m.c.victim == 0 {
            (self.p.c.running && self.p.c.victim == m.key, self.p.w.qlen == 1 && (self.p.w.queue[self.p.w.qhead].x as i32, self.p.w.queue[self.p.w.qhead].y as i32) == at)
        } else {
            let x = &self.mobs[self.mob(m.c.victim).unwrap()];
            (x.c.running && x.c.victim == m.key, x.w.qlen == 1 && (x.w.queue[x.w.qhead].x as i32, x.w.queue[x.w.qhead].y as i32) == at)
        };
        let has_path = if m.c.victim == 0 { self.p.w.has_path() } else { self.mob(m.c.victim).map_or(false, |j| self.mobs[j].w.has_path()) };
        if has_path && vfights && !vpath1 {
            return;
        }
        let me = m.w.at();
        let loc = if !self.moving(m.c.victim) && standing_in(me.0, me.1, m.size, m.size, at.0, at.1, vs, vs) { border(self.g(), me, m.size, at, vs) } else { None };
        if loc.is_some() && m.c.prev == loc && m.w.has_path() {
            return;
        }
        let to = loc.unwrap_or(at);
        let mag = euclid(me, to);
        let (points, _) = if mag >= 14.0 {
            let (vx, vy) = ((to.0 - me.0) as f64 / mag * 14.0, (to.1 - me.1) as f64 / mag * 14.0);
            dumb(self.g(), me, m.size, (me.0 + vx.floor() as i32, me.1 + vy.floor() as i32), 0)
        } else {
            dumb(self.g(), me, m.size, to, if loc.is_some() { 0 } else { vs })
        };
        if !points.is_empty() {
            let w = &mut self.mobs[k].w;
            w.reset();
            for &(x, y) in &points {
                w.add_path(x, y);
            }
            if self.mobs[k].c.interact.is_none() {
                self.mobs[k].c.interact = points.last().copied();
            }
        }
        self.mobs[k].c.prev = loc;
    }

    fn packets(&mut self) {
        for k in 0..self.packets.len() {
            match self.packets.get(k) {
                Packet::Item(slot, id) => {
                    let p = &mut self.p;
                    if p.locked(self.tick) || p.inv[slot as usize].id != id || p.inv[slot as usize].n == 0 {
                        continue;
                    }
                    p.clear_pulse();
                    self.q.push(Pulse::Item(slot, id));
                }
                Packet::Walk(x, y) => {
                    let p = &mut self.p;
                    if p.locked(self.tick) {
                        continue;
                    }
                    p.w.reset();
                    p.clear_pulse();
                    p.walk_gen += 1;
                    p.walk_on = true;
                    p.walk_to = (x, y);
                    p.walk_interact = None;
                    p.walk_truncated = false;
                    p.stall_at = None;
                    p.stall = 0;
                    p.current = 2;
                    let g = p.walk_gen;
                    self.q.push(Pulse::Walk(g));
                }
                Packet::Cast(spell, key) => self.cast(spell, key),
                Packet::Venge => if self.p.can_venge(self.tick) { self.p.venge(self.tick, self.cfg.xp) },
                Packet::Attack(key) => if self.mob(key).is_some_and(|k| self.alive(k)) { self.attack(key) },
            }
        }
        self.packets.shift(self.packets.len());
    }

    /// A spell clicked on a monster (MagicSpell.castSpell, CombatSpell.cast): within 15 tiles, its level and runes there.
    fn cast(&mut self, spell: i32, key: i32) {
        let Some(k) = self.mob(key).filter(|&k| self.alive(k)) else { return };
        if euclid(self.p.w.at(), self.mobs[k].w.at()) > 15.0 {
            return;
        }
        (self.p.spell, self.p.pulse_style) = (spell, 2);
        if self.p.attacking() {
            self.p.w.reset();
            let c = &mut self.p.c;
            c.timeout = 0;
            if c.victim != key {
                c.victim = key;
            }
        } else {
            self.attack(key);
            (self.p.spell, self.p.pulse_style) = (spell, 2);
        }
        self.p.magic_delay = self.tick + 3;
    }

    /// An item click's pulse: food or a dose taken (ConsumableListener) or a piece put on.
    fn item(&mut self, slot: usize, id: i32) {
        if data().item(id).slot >= 0 {
            self.p.wield(slot, id);
        } else {
            self.p.consume(slot, id, &mut self.r, self.tick);
        }
    }

    /// Whether monster `k` ticks this tick (Lean.ticks): fighting, hit lately, or a player within its reach.
    fn ticks_now(&self, k: usize) -> bool {
        let m = &self.mobs[k];
        if (m.c.running && m.c.victim >= 0) || m.combat_until >= self.tick {
            return true;
        }
        let reach = 15 + if m.aggressive { 10.max(64 + 2) } else { 10 };
        cheb(self.p.w.at(), m.w.at()) <= reach
    }

    /// One tick of the world for this arena.
    pub fn world_tick(&mut self) {
        self.packets();
        let n = self.q.len();
        for k in 0..n {
            let keep = match self.q.get(k) {
                Pulse::Run => {
                    self.run_pulse();
                    true
                }
                Pulse::Combat(0) => {
                    if !self.p.c.running {
                        false
                    } else if self.player_combat() {
                        if self.p.c.running {
                            self.p.stop_combat();
                        }
                        false
                    } else {
                        self.p.c.running
                    }
                }
                Pulse::Combat(key) => match self.mob(key) {
                    Some(m) if self.mobs[m].c.running => {
                        if self.mob_combat(m) {
                            self.mobs[m].c.running = false;
                            self.mobs[m].c.victim = -1;
                            false
                        } else {
                            self.mobs[m].c.running
                        }
                    }
                    _ => false,
                },
                Pulse::Walk(gen) => {
                    if !self.p.walk_on || self.p.walk_gen != gen {
                        false
                    } else if self.walk_pulse() {
                        self.p.walk_on = false;
                        false
                    } else {
                        true
                    }
                }
                Pulse::Item(slot, id) => {
                    self.item(slot as usize, id);
                    false
                }
                Pulse::Dig(key) => match self.mob(key) {
                    Some(m) if self.mobs[m].dig >= 0 => {
                        self.mobs[m].dig += 1;
                        if self.mobs[m].dig < 3 {
                            true
                        } else {
                            self.mobs[m].dig = -1;
                            if self.alive(m) {
                                self.emerge(m);
                            }
                            false
                        }
                    }
                    _ => false,
                },
                Pulse::After(at) => {
                    let shot = self.shots[at as usize];
                    self.shots[at as usize].live = false;
                    self.apart = shot.style == 1; // a second arrow's; a second weapon's hit runs in the fight's rolls
                    for h in shot.to[..shot.n as usize].iter().filter(|h| h.second >= 0) {
                        if let Some(k) = self.mob(h.key) {
                            self.strike(k, h.second);
                        }
                    }
                    self.apart = false;
                    false
                }
                Pulse::Back(key, d) => {
                    if let Some(k) = self.mob(key) {
                        self.strike(k, d);
                    }
                    false
                }
                Pulse::Mark(key, at) => {
                    if self.tick < at {
                        true
                    } else {
                        if let Some(k) = self.mob(key).filter(|&k| euclid(self.p.w.at(), self.mobs[k].w.at()) <= 5.0) {
                            self.strike(k, 25);
                            self.p.heal(25);
                        }
                        false
                    }
                }
                Pulse::Late(h) => {
                    let h = h as usize;
                    self.hits[h].passed += 1;
                    if self.hits[h].passed < self.hits[h].delay {
                        true
                    } else {
                        self.hits[h].live = false;
                        let hit = self.hits[h];
                        if hit.style == 5 {
                            let at = self.p.w.at();
                            if (at.0 - hit.to.0).abs() <= 1 && (at.1 - hit.to.1).abs() <= 1 {
                                let d = self.r.random2(5, 11);
                                self.hurt(0, d);
                            }
                        } else {
                            self.hurt(hit.at, hit.est);
                        }
                        false
                    }
                }
                Pulse::Hit(h) => {
                    let h = h as usize;
                    let hit = self.hits[h];
                    let gone = |f: &Fight, key: i32| if key == 0 { false } else { f.mob(key).map_or(true, |m| f.mobs[m].hp <= 0) };
                    if gone(self, hit.by) || gone(self, hit.at) {
                        self.hits[h].live = false;
                        if hit.by == 0 {
                            self.shots[hit.shot as usize].live = false;
                        }
                        false
                    } else {
                        self.hits[h].passed += 1;
                        if self.hits[h].passed < hit.delay {
                            true
                        } else {
                            self.hits[h].passed = 0;
                            if hit.impact || hit.delay == 0 {
                                self.hits[h].live = false;
                                if hit.by == 0 { self.land_shot(hit.shot as usize) } else { self.land(hit) }
                                false
                            } else {
                                self.hits[h].delay = 1;
                                self.hits[h].impact = true;
                                true
                            }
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
        // the agent's watch (Agent.watch): what the player lost over the tick's pulses, heals netted
        if self.last_hp >= 0 && self.p.hp < self.last_hp {
            self.taken += self.last_hp - self.p.hp;
        }
        self.last_hp = self.p.hp;
        let tick = self.tick;
        let mut i = 0;
        while i < self.ndying {
            if self.dying[i] <= tick {
                self.step_kills += 1;
                self.ndying -= 1;
                self.dying[i] = self.dying[self.ndying];
            } else {
                i += 1;
            }
        }
        // the monsters' ticks, the lean world's near ones (NPC.tick: its behaviour's tick, its aggression, then its step
        // and SkillRestore); one made this tick waits for the next
        for k in 0..self.nmobs {
            // a Jal-Nib in its death sequence still ticks: a hitpoint its SkillRestore gives back has it chew again
            // (InfernoRun.alive reads its hitpoints alone); it selects no one (AggressiveHandler: DeathTask.isDead)
            if self.mobs[k].id == NIB && self.mobs[k].died >= 0 && self.tick < self.mobs[k].died + death_ticks(NIB) && self.ticks_now(k) {
                if self.mobs[k].hp > 0 && self.nsupports > 0 {
                    self.chew(k);
                }
                let m = &mut self.mobs[k];
                let old = m.restore;
                m.restore += 1;
                if old >= 100 {
                    m.hp += 1;
                    m.restore = 0;
                }
                continue;
            }
            if !self.alive(k) || !self.ticks_now(k) {
                continue;
            }
            match self.mobs[k].id {
                JAD | W_JAD if !self.mobs[k].healers && self.mobs[k].hp <= self.mobs[k].max / 2 => self.call_healers(k),
                HURKOT | W_HURKOT if self.mobs[k].healing >= 0 => self.heal(k),
                NIB if self.nsupports > 0 => self.chew(k),
                IMKOT => self.imkot_tick(k),
                ZEK | W_ZEK => self.zek_tick(k),
                _ => {}
            }
            // the behaviour's tick may have felled it (a support's collapse)
            if !self.alive(k) {
                continue;
            }
            let locked = self.mobs[k].lock > self.tick;
            // a Jal-Nib rolls too but selects no one while supports stand (Jal.Behavior.canSelectTarget), nor a player of
            // more than twice its combat level, 32 (AggressiveBehavior.canSelectTarget)
            if self.mobs[k].aggressive && !locked && !(self.mobs[k].c.running && self.mobs[k].c.victim >= 0) && self.r.next_int(10) <= 2
                && !(self.mobs[k].id == NIB && (self.nsupports > 0 || crate::bounty::combat_level(&self.p.fixed) > 64))
            {
                self.mob_attack(k, 0);
            }
            let mut w = self.mobs[k].w;
            match self.mobs[k].tele.take() {
                Some(to) => w.teleport(to),
                None if !self.mobs[k].soft.walks(tick) => w.moving = false,
                None => w.walk(),
            }
            let was = self.mobs[k].w.at();
            self.mobs[k].w = w;
            if (was.0 >> 3, was.1 >> 3) != (w.x >> 3, w.y >> 3) {
                self.entries += 1;
                self.mobs[k].soft.seq = self.entries;
            }
            let m = &mut self.mobs[k];
            let old = m.restore;
            m.restore += 1;
            if old >= 100 {
                if m.hp < m.max {
                    m.hp += 1;
                }
                m.restore = 0;
            }
            if m.soft.live {
                m.soft.tick(&data().npc(m.id).levels, old >= 100, tick); // none of them takes poison
            }
        }
        self.player_tick();
        self.tick += 1;
    }

    fn player_tick(&mut self) {
        self.player_walk();
        self.p.tick(self.tick);
    }

    // ---- the space ----

    fn kind(id: i32) -> Option<usize> {
        KINDS.iter().position(|ids| ids.contains(&id))
    }

    /// InfernoRl.npcs: the fight's monsters alive (not the glyph), in slot order: by kind, the nearer first among one kind.
    fn look(&mut self) {
        let me = self.p.w.at();
        let mut idx: Vec<usize> = self.listed().into_iter().filter(|&k| self.alive(k) && Self::kind(self.mobs[k].id).is_some()).collect();
        idx.sort_by_key(|&k| (Self::kind(self.mobs[k].id).unwrap(), cheb(self.mobs[k].w.at(), me)));
        self.nslots = idx.len().min(SLOTS);
        for (s, &k) in idx.iter().take(SLOTS).enumerate() {
            self.slots[s] = self.mobs[k].key;
        }
    }

    /// The run's list as InfernoRl reads it: its monsters in the order they came, then Zuk.
    pub fn listed(&self) -> Vec<usize> {
        let mut v: Vec<usize> = (0..self.nmobs).filter(|&k| self.monster(k)).collect();
        v.extend(self.zuk());
        v
    }

    fn zuk_hp(&self) -> i32 {
        self.zuk().filter(|&z| self.alive(z)).map_or(0, |z| self.mobs[z].hp)
    }

    pub fn masks(&self, m: &mut [i8]) {
        let dead = self.p.dead;
        let open = |v: bool| (v && !dead) as i8;
        let p = &self.p;
        m[0] = 1;
        for s in 0..SLOTS {
            m[1 + s] = open(s < self.nslots && self.mob(self.slots[s]).map_or(false, |k| self.alive(k)));
        }
        m[11] = open(p.attacking() || p.w.has_path());
        m[12] = 1;
        let own = self.lo.own; // a loadout's gear, stances and potions have heads of their own
        m[13] = open(own && p.piped() && p.has(ZCB));
        m[14] = open(own && !p.piped() && p.has(BLOWPIPE));
        m[15] = 1;
        m[16] = open(own && p.longrange());
        m[17] = open(own && !p.longrange());
        let points = p.prayer_points > 0.0;
        m[18] = 1;
        for k in 0..3 {
            m[19 + k] = open(points && p.prays(p.in_book(OVERHEADS[k])));
        }
        m[22] = 1;
        m[23] = 1;
        m[24] = open(points && (0..3).any(|k| self.lo.boost(p, k).0));
        m[25] = 1;
        let drink = own && p.can_drink(self.tick);
        m[26] = 1;
        m[27] = open(drink && dose_count(&p.inv, &BREWS) > 0);
        m[28] = open(drink && dose_count(&p.inv, &RESTORES) > 0);
        m[29] = open(drink && dose_count(&p.inv, &BOOSTS) > 0);
        m[30] = 1;
        m[31] = open(self.specials());
        m[32] = 1;
        for k in 0..8 {
            m[33 + k] = open(true);
        }
        m[41] = 1;
        for (k, &d) in COMPASS.iter().enumerate() {
            m[42 + k] = (!dead && step_open(self.g(), p.w.at(), d)) as i8;
        }
        self.lo.masks(p, self.tick, m[1..1 + SLOTS].contains(&1), &mut m[TILE_MASKS..]);
    }

    /// Whether the special bar would go on: the weapon in hand has one and the bar holds its cost.
    fn specials(&self) -> bool {
        let cost = crate::duel::macro_cost(self.p.equip[3].id);
        self.p.equip[3].n > 0 && cost >= 0 && self.p.spec_energy >= cost && !self.p.spec_on
    }

    /// CombatTabInterface.instantSpec: a special that swings on the bar's click: the granite maul's at the monster fought, from
    /// beside it; the ones that need no target.
    fn instant(&mut self) {
        let w = self.p.weapon();
        if !loadout::instant(w) {
            return;
        }
        if w != loadout::GRANITE_MAUL {
            loadout::selfish(&mut self.p, self.tick);
            return;
        }
        let key = self.p.c.victim;
        let Some(k) = self.mob(key).filter(|&k| self.alive(k) && self.p.attacking()) else { return };
        if crate::jad::Fight::can_melee(self.p.w.at(), 1, self.mobs[k].w.at(), self.mobs[k].size) {
            let cx = self.around();
            if let Some(shot) = loadout::swing(&mut self.p, &mut self.mobs[..self.nmobs], k, &mut self.r, &mut self.m, &cx) {
                self.throw(shot, key);
            }
        }
    }

    /// InfernoRl.act: consume, weapon, style, prayer, boost, special, then a move, a tile, or the attack.
    pub fn act(&mut self, a: &[i32]) {
        if self.p.dead {
            return;
        }
        let own = self.lo.own;
        match a[5] {
            _ if !own => {}
            1 => if let Some((s, id)) = self.p.sip(&BREWS) { self.packets.push(Packet::Item(s as u8, id)) },
            2 => if let Some((s, id)) = self.p.sip(&RESTORES) { self.packets.push(Packet::Item(s as u8, id)) },
            3 => if let Some((s, id)) = self.p.sip(&BOOSTS) { self.packets.push(Packet::Item(s as u8, id)) },
            _ => {}
        }
        let heads: [i32; loadout::NHEADS] = if own { [0; loadout::NHEADS] } else { std::array::from_fn(|k| a.get(9 + k).copied().unwrap_or(0)) };
        match a[1] {
            _ if !own => {}
            1 => if self.p.piped() {
                if let Some((s, id)) = self.p.first_of(&[ZCB]) {
                    self.packets.push(Packet::Item(s as u8, id));
                    if let Some((s, id)) = self.p.first_of(&[ELYSIAN]) {
                        self.packets.push(Packet::Item(s as u8, id));
                    }
                }
            },
            2 => if !self.p.piped() {
                if let Some((s, id)) = self.p.first_of(&[BLOWPIPE]) {
                    self.packets.push(Packet::Item(s as u8, id));
                }
            },
            _ => {}
        }
        match a[2] {
            _ if !own => {}
            1 => (self.p.style, self.p.bonus_type) = (RAPID, 4),
            2 => (self.p.style, self.p.bonus_type) = (LONG_RANGE, 4),
            _ => {}
        }
        // a gear, item, food or dose click's packet clears the attack the engine has under way: its own click goes in behind them
        let was = if self.p.attacking() { self.p.c.victim } else { -1 };
        let mut clicked = false;
        if !own {
            for (slot, id) in self.lo.clicks(&self.p, &heads) {
                self.packets.push(Packet::Item(slot, id));
                clicked = true;
            }
            let stances = loadout::stances(self.p.weapon());
            if let Some(&(style, bonus)) = stances.get((heads[loadout::H_STANCE] - 1).max(-1) as usize) {
                (self.p.style, self.p.bonus_type) = (style, bonus);
            }
        }
        let points = self.p.prayer_points > 0.0;
        match a[3] {
            k @ 1..=3 => {
                let pr = self.p.in_book(OVERHEADS[k as usize - 1]);
                if !self.p.praying(pr) && points {
                    self.p.toggle(pr);
                }
            }
            4 => {
                for pr in OVERHEADS.map(|o| self.p.in_book(o)) {
                    if self.p.praying(pr) {
                        self.p.toggle(pr);
                    }
                }
            }
            _ => {}
        }
        let style = self.lo.style_of(&self.p, &heads);
        match a[4] {
            1 => self.lo.pray(&mut self.p, style, true),
            2 => for k in 0..3 { self.lo.pray(&mut self.p, k, false) },
            _ => {}
        }
        if !own {
            self.lo.smite(&mut self.p, heads[loadout::H_SMITE]);
        }
        if a[6] == 1 && self.specials() {
            self.p.spec_on = true;
            self.instant();
        }
        if heads[loadout::H_VENGE] == 1 {
            self.packets.push(Packet::Venge);
        }
        if (1..=8).contains(&a[7]) {
            let (dx, dy) = DIRS[a[7] as usize - 1];
            let (x, y) = self.p.w.at();
            self.packets.push(Packet::Walk(x + dx, y + dy));
            return;
        }
        if let Some(to) = tile_to(self.g(), self.p.w.at(), a.get(8)) {
            self.packets.push(Packet::Walk(to.0, to.1));
            return;
        }
        let k = a[0];
        if !own && (0..=SLOTS as i32).contains(&k) {
            let key = if k < 1 { -1 } else { self.slots[..self.nslots].get(k as usize - 1).copied().unwrap_or(-1) };
            if heads[loadout::H_CAST] > 0 && key > 0 {
                if let Some(spell) = self.p.cast_of(heads[loadout::H_CAST].min(15) as usize, self.tick) {
                    self.packets.push(Packet::Cast(spell, key));
                }
                return; // the cast is the tick's click on the monster
            }
            if clicked {
                let to = if key > 0 { key } else { was };
                if to > 0 {
                    self.packets.push(Packet::Attack(to)); // behind the clicks that clear it
                }
                return;
            }
        }
        if (1..=SLOTS as i32).contains(&k) {
            let s = (k - 1) as usize;
            if s < self.nslots {
                let key = self.slots[s];
                if self.mob(key).map_or(false, |m| self.alive(m)) && !(self.p.attacking() && self.p.c.victim == key) {
                    self.attack(key);
                }
            }
        }
        if k == SLOTS as i32 + 1 {
            self.p.stop_combat();
            self.p.w.reset();
        }
    }

    /// InfernoRl.settle: what the step paid.
    pub fn settle(&mut self) -> Out {
        self.steps += 1;
        self.ticks += 1;
        self.lo.refresh(&mut self.p);
        self.look();
        let killed = self.won;
        let now = if killed { 0 } else if self.zuk().map_or(false, |z| self.alive(z)) { self.zuk_hp() } else { self.goal_hp };
        let dealt = (self.goal_hp - now).max(0);
        self.goal_hp = self.goal_hp.min(now);
        let doses = self.all_doses();
        let drank = (self.doses - doses).max(0);
        self.doses = doses;
        let foods = self.foods();
        let ate = (self.food - foods).max(0);
        self.food = foods;
        self.ate += ate;
        let taken = self.taken;
        self.taken = 0;
        let kills = self.step_kills;
        self.step_kills = 0;
        self.kills += kills;
        self.dealt_total += dealt;
        let died = self.p.dead;
        // the waves cleared since the last step (Zuk's kill takes the run past his)
        let wave = if killed { 70 } else { self.wave };
        let cleared = (wave.min(69) - self.reached).max(0);
        self.reached = self.reached.max(wave);
        self.cleared += cleared;
        let r = (if killed { KILL } else { 0.0 }) + WAVE_PAY * KILL * cleared as f64 + DAMAGE * dealt as f64 / 1200.0 - DAMAGE * taken as f64 / 99.0 + (if died { DEATH } else { 0.0 }) + SUPPLY * (ate + drank) as f64 + TIME;
        let terminated = killed || died;
        let truncated = !terminated && self.ticks >= self.cfg.budget;
        self.done = terminated || truncated;
        self.returned += r;
        let mut out = Out { reward: r, terminated, truncated, info: [0.0; INFO] };
        out.info[0] = dealt as f32;
        out.info[1] = taken as f32;
        out.info[2] = killed as i32 as f32;
        out.info[3] = died as i32 as f32;
        out.info[5] = self.steps as f32;
        out.info[6] = self.kills as f32;
        out.info[7] = self.cleared as f32;
        out.info[8] = self.ticks as f32;
        out.info[9] = (if killed { 0 } else { self.goal_hp }) as f32 / 1200.0;
        out.info[10] = self.returned as f32;
        out.info[11] = self.start as f32;
        out.info[12] = self.start_hp as f32;
        (out.info[13], out.info[14]) = (self.ate as f32, self.drawn as f32);
        self.ev = [dealt as f64 / 50.0, taken as f64 / 50.0, 1.0 / 8.0, kills as f64, drank as f64];
        out
    }

    /// InfernoRl.arrays: the row, each column worked out as a double and written as a float.
    pub fn observe(&self, row: &mut [f32]) {
        let t = self.tick;
        let p = &self.p;
        let at = p.w.at();
        let mut c = 0;
        let mut put = |row: &mut [f32], v: f64| {
            row[c] = v as f32;
            c += 1;
        };
        put(row, p.hp as f64 / 99.0);
        put(row, p.prayer_points / 99.0);
        for pr in OVERHEADS {
            put(row, b(p.praying(pr)));
        }
        put(row, b(self.lo.boosting(p)));
        put(row, dose_count(&p.inv, &BREWS) as f64 / 48.0);
        put(row, dose_count(&p.inv, &RESTORES) as f64 / 40.0);
        put(row, dose_count(&p.inv, &BOOSTS) as f64 / 8.0);
        put(row, p.spec_energy as f64 / 100.0);
        put(row, (at.0 - START.0) as f64 / 32.0);
        put(row, (at.1 - START.1) as f64 / 32.0);
        put(row, b(p.attacking()));
        put(row, p.dynamic[RNG] as f64 / 99.0);
        put(row, p.dynamic[DEF] as f64 / 99.0);
        put(row, b(p.piped()));
        put(row, b(p.longrange()));
        put(row, b(p.spec_on));
        let glyph = self.glyph();
        let gkey = glyph.map_or(-2, |g| self.mobs[g].key);
        for s in 0..SLOTS {
            let k = if s < self.nslots { self.mob(self.slots[s]).filter(|&k| self.alive(k)) } else { None };
            let Some(k) = k else {
                for _ in 0..SLOT_COLS {
                    put(row, 0.0);
                }
                continue;
            };
            let m = &self.mobs[k];
            put(row, 1.0);
            let kind = Self::kind(m.id).unwrap();
            for j in 0..NKINDS {
                put(row, b(j == kind));
            }
            put(row, m.hp as f64 / m.max.max(1) as f64);
            put(row, (m.w.x - at.0) as f64 / 16.0);
            put(row, (m.w.y - at.1) as f64 / 16.0);
            put(row, cheb(m.w.at(), at) as f64 / 16.0);
            let victim = if m.c.running { m.c.victim } else { -1 };
            put(row, b(victim == 0));
            put(row, b(glyph.is_some() && victim == gkey));
            put(row, b(m.healing >= 0));
            for s in 0..3 {
                put(row, b(m.style == s));
            }
            put(row, (m.c.next_attack - t).max(0) as f64 / 8.0);
        }
        let z = self.zuk().filter(|&z| self.alive(z));
        let dt = if self.begun { (self.next_attack - t).max(0) } else { 0 };
        match z {
            Some(z) => {
                let covers = |gx: i32| (-1..=3).contains(&(at.0 - gx)) && (0..=2).contains(&(at.1 - SHIELD_Y.0));
                put(row, 1.0);
                put(row, self.mobs[z].hp as f64 / 1200.0);
                put(row, dt as f64 / 10.0);
                put(row, b(glyph.is_some()));
                put(row, glyph.map_or(0, |g| self.mobs[g].hp) as f64 / 600.0);
                put(row, (glyph.map_or(at.0, |g| self.mobs[g].w.x) - at.0) as f64 / 16.0);
                put(row, (glyph.map_or(at.1, |g| self.mobs[g].w.y) - at.1) as f64 / 16.0);
                put(row, (if glyph.is_none() { 0 } else { self.glyph_x_in(dt) - at.0 }) as f64 / 16.0);
                put(row, if glyph.is_none() || self.glyph_pause > 0 { 0.0 } else { self.glyph_dir as f64 });
                put(row, self.glyph_pause as f64 / 5.0);
                put(row, b(self.shielded()));
                put(row, b(glyph.is_some() && covers(self.glyph_x_in(dt))));
                put(row, (self.set_at - t).max(0) as f64 / 350.0);
                put(row, b(self.set_paused));
                put(row, b(self.jad_called));
                put(row, b(self.enraged));
            }
            None => {
                for _ in 0..16 {
                    put(row, 0.0);
                }
            }
        }
        // the supports standing, in the run's order
        for i in 0..3 {
            match (i < self.nsupports).then(|| self.mob(self.supports[i])).flatten().filter(|&k| self.alive(k)) {
                Some(k) => {
                    let m = &self.mobs[k];
                    put(row, 1.0);
                    put(row, m.hp as f64 / m.max.max(1) as f64);
                    put(row, (m.w.x - at.0) as f64 / 16.0);
                    put(row, (m.w.y - at.1) as f64 / 16.0);
                }
                None => {
                    for _ in 0..4 {
                        put(row, 0.0);
                    }
                }
            }
        }
        put(row, self.reached as f64 / 69.0);
        put(row, self.listed().into_iter().filter(|&k| self.mobs[k].id != ZUK && self.alive(k)).count() as f64 / 9.0);
        put(row, self.ticks as f64 / self.cfg.budget as f64);
        put(row, z.map_or(0, |z| self.mobs[z].hp) as f64 / 1200.0);
        for v in self.ev {
            put(row, v);
        }
        // terrain: against the monster the player attacks, else the nearest in its slots
        let alive: Vec<usize> = (0..self.nslots).filter_map(|s| self.mob(self.slots[s]).filter(|&k| self.alive(k))).collect();
        let foe = alive.iter().find(|&&k| p.c.running && self.mobs[k].key == p.c.victim).or_else(|| alive.iter().min_by_key(|&&k| cheb(self.mobs[k].w.at(), at)))
            .map(|&k| (self.mobs[k].w.at(), self.mobs[k].size));
        let mut tv = [0f32; TERRAIN];
        terrain(self.g(), at, foe, self.lo.range(p), &mut tv);
        for v in tv {
            put(row, v as f64);
        }
        self.lo.observe(p, t, &mut row[TERRAIN_END..]);
        let near = alive.iter().find(|&&k| p.c.running && self.mobs[k].key == p.c.victim).or_else(|| alive.iter().min_by_key(|&&k| cheb(self.mobs[k].w.at(), at)));
        self.lo.build(p, t, near.map(|&k| (self.mobs[k].id, &self.mobs[k].soft.lv)), &mut row[TERRAIN_END + loadout::COLS..]);
        c = OBS;
        let mut put = |row: &mut [f32], v: f64| {
            row[c] = v as f32;
            c += 1;
        };
        put(row, z.map_or(0, |z| self.mobs[z].hp) as f64 / 1000.0);
        put(row, p.hp as f64 / 1000.0);
    }
}

impl Fight {
    /// env_reset: the episode's first row and masks.
    pub fn reset(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.begin();
        self.observe(row);
        self.masks(mask);
        let mut out = Out::default();
        out.info[14] = self.drawn as f32;
        out
    }

    /// A null act: the episode starts over in place, its row the new one's first after the step's tick.
    pub fn restart(&mut self, row: &mut [f32], mask: &mut [i8]) -> Out {
        self.begin();
        self.world_tick();
        self.look();
        self.observe(row);
        self.masks(mask);
        let mut out = Out::default();
        (out.info[4], out.info[14]) = (1.0, self.drawn as f32);
        out
    }

    /// One step: the act, a tick, what it paid.
    pub fn step(&mut self, a: &[i32], row: &mut [f32], mask: &mut [i8]) -> Out {
        self.act(a);
        self.world_tick();
        let out = self.settle();
        self.observe(row);
        self.masks(mask);
        out
    }
}

/// N arenas stepped together: rows and masks into the caller's arrays, an arena a row.
pub struct Kernel {
    pub fights: Vec<Fight>,
    pub threads: usize,
    pool: Option<Pool>,
}

impl Kernel {
    pub fn new(n: usize, seed: i64, cfg: Cfg, threads: usize) -> Kernel {
        Kernel { fights: (0..n).map(|k| Fight::new(seed, k as i64, cfg)).collect(), threads: threads.max(1), pool: (threads > 1).then(|| Pool::new(threads - 1)) }
    }

    fn each<F: Fn(&mut Fight, &mut [f32], &mut [i8], usize) -> Out + Sync, S: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], f: F, sink: S) {
        let n = self.fights.len();
        let Some(pool) = self.pool.as_ref().filter(|_| n >= 64) else {
            for (k, (fight, (row, mask))) in self.fights.iter_mut().zip(rows.chunks_mut(ROW).zip(masks.chunks_mut(MASKS))).enumerate() {
                sink(k, &f(fight, row, mask, k));
            }
            return;
        };
        let per = (n / (self.threads * 16)).clamp(8, 256);
        let parts = Mutex::new(self.fights.chunks_mut(per).zip(rows.chunks_mut(per * ROW).zip(masks.chunks_mut(per * MASKS))).enumerate());
        pool.run(&|| loop {
            let Some((c, (fights, (rows, masks)))) = parts.lock().unwrap().next() else { break };
            for (k, (fight, (row, mask))) in fights.iter_mut().zip(rows.chunks_mut(ROW).zip(masks.chunks_mut(MASKS))).enumerate() {
                sink(c * per + k, &f(fight, row, mask, c * per + k));
            }
        });
    }

    pub fn reset_to<S: Fn(usize, &Out) + Sync>(&mut self, rows: &mut [f32], masks: &mut [i8], sink: S) {
        self.each(rows, masks, |f, row, mask, _| f.reset(row, mask), sink);
    }

    /// `acts`: HEADS.len() heads an arena; a negative first head starts that arena's episode over.
    pub fn step_to<S: Fn(usize, &Out) + Sync>(&mut self, acts: &[i32], rows: &mut [f32], masks: &mut [i8], sink: S) {
        self.each(rows, masks, |f, row, mask, k| {
            let a = &acts[k * HEADS.len()..(k + 1) * HEADS.len()];
            if a[0] < 0 { f.restart(row, mask) } else { f.step(a, row, mask) }
        }, sink);
    }
}
