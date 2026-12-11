//! The steel titan (R39: Boss.TITAN, content/skill/summoning/SteelTitanNPC) as the seat's rooms fight beside it: a
//! combat familiar that joins its owner's fight in a multi-way room (Familiar.handleTickActions: the owner's victim, else
//! the last to attack the owner), swings a style drawn at random each swing (MultiSwingHandler: ranged, magic, melee;
//! melee only from melee reach, else ranged), rolls as an NPC rolls against an NPC (the handlers' NPC formulas), its
//! damage credited to its owner (ImpactHandler: a kill and the room's damage are the owner's), its Steel of Legends a
//! charge that makes its next swing hit four times (ChargedSpecial: a charge lapses for a recast after 10 ticks). Bosses
//! and bodyguards it hits turn on it as on anyone who hits them; it has 750 hitpoints and dies as an NPC does
//! (DeathTask), its owner's familiar gone with it. Each room (boss.rs, gwd.rs, pvm.rs) holds one and ticks it after its
//! own NPCs (the familiar is the world's newest NPC); what is common is here.

use crate::data::{data, Npc, ATT, DEF, MAG, RNG, STR};
use crate::path::{Combat, Walker};

/// the steel titan's NPC (its summoned form)
pub const ID: i32 = 7343;
/// its swings in MultiSwingHandler's order: ranged, magic, melee (the style kernel numbers: 1, 2, 0)
pub const STYLES: [i32; 3] = [1, 2, 0];
/// ChargedSpecial.EXPIRY
pub const EXPIRY: i32 = 10;
/// the room's `who` for the titan (0 the player, an NPC's place + 1 below it)
pub const WHO: i32 = 64;
/// its summoner's melee defence while it is out (MeleeSwingHandler.familiarDefenceBonus)
pub const SUMMONER_DEFENCE: f64 = 1.15;

pub fn npc() -> &'static Npc {
    data().npc(ID)
}

/// The titan in a room: Familiar's and NPC's state the fight reads.
#[derive(Clone, Copy, Debug)]
pub struct Titan {
    pub hp: i32,
    pub w: Walker,
    pub c: Combat,
    /// MultiSwingHandler's next attack (STYLES' index)
    pub next: usize,
    /// SteelTitanNPC.specialMove: a charge set, and the tick it was set (ChargedSpecial's)
    pub charged: bool,
    pub charged_at: i32,
    /// Familiar.executeSpecialMove's "special-delay": no special before it
    pub special_delay: i32,
    /// the tick its hitpoints reached 0 (its death sequence runs), -1 alive
    pub died: i32,
    /// its SkillRestore clock (from -1: the summon's tick goes by before its first count)
    pub restore: i32,
    /// its own follow (Familiar.startFollowing): running in its pulse manager
    pub follow: bool,
    /// FamiliarFollow.lost's count and last tile
    pub lost: i32,
    pub last: (i32, i32),
    /// FamiliarFollow's academy:follow-called: the owner's tile it was last called to (no call again while it stands there)
    pub called: Option<(i32, i32)>,
    /// a call's teleport waiting for its walking update
    pub teleport: Option<(i32, i32)>,
    /// the step's damage dealt (the boss's and the others') and taken, for the familiar entry
    pub dealt: i32,
}

impl Titan {
    pub fn new(at: (i32, i32)) -> Titan {
        let n = npc();
        Titan { hp: n.hp, w: Walker::new(at.0, at.1), c: Combat::default(), next: 0, charged: false, charged_at: -100, special_delay: 0, died: -1, restore: -1,
            follow: true, lost: 0, last: at, teleport: None, dealt: 0, called: None }
    }
    pub fn size(&self) -> i32 {
        npc().size
    }
    pub fn up(&self) -> bool {
        self.died < 0 && self.hp > 0
    }
    /// ChargedSpecial.pending: a charge set less than EXPIRY ticks ago
    pub fn pending(&self, tick: i32) -> bool {
        self.charged && self.charged_at + EXPIRY > tick
    }
}

/// Its accuracy in a style (the handlers' NPC rolls: its level + 9 times its bonus + 64; ranged and melee read its attack
/// style's bonus type, magic its magic bonus).
pub fn accuracy(style: i32) -> i32 {
    let n = npc();
    match style {
        2 => (n.levels[MAG] + 9) * (n.bonus[3] + 64),
        1 => (n.levels[RNG] + 9) * (n.bonus[n.bonus_type as usize] + 64),
        _ => (n.levels[ATT] + 9) * (n.bonus[n.bonus_type as usize] + 64),
    }
}

/// Its max hit in a style (calculateHit's NPC branches; magic MagicSwingHandler's at a modifier of 1).
pub fn max_hit(style: i32) -> i32 {
    let n = npc();
    match style {
        2 => {
            let l = n.levels[MAG] as f64;
            let bo = n.bonus[13] as f64;
            1 + ((14.0 + l + bo / 8.0 + l * bo * 0.016865) * 1.0) as i32 / 10
        }
        1 => (0.5 + ((n.levels[RNG] + 9) * (n.bonus[14] + 64)) as f64 / 640.0).floor() as i32,
        _ => (0.5 + ((n.levels[STR] + 9) * (n.bonus[11] + 64)) as f64 / 640.0).floor() as i32,
    }
}

/// Its defence against a style from an attacker whose attack style's bonus type is `kind` (magic: its magic level and
/// magic defence bonus).
pub fn defence(style: i32, kind: i32) -> i32 {
    let n = npc();
    if style == 2 { (n.levels[MAG] + 9) * (n.bonus[8] + 64) } else { (n.levels[DEF] + 9) * (n.bonus[kind as usize + 5] + 64) }
}

/// An NPC victim's defence against the titan's style (`lv` its levels now, `magic_def` its magic defence level where the
/// engine gives it one apart from its magic level).
pub fn npc_defence(victim: &Npc, lv: &[i32; 7], style: i32, magic_def: Option<i32>) -> i32 {
    if style == 2 {
        (magic_def.unwrap_or(lv[MAG]) + 9) * (victim.bonus[8] + 64)
    } else {
        (lv[DEF] + 9) * (victim.bonus[npc().bonus_type as usize + 5] + 64)
    }
}

/// Where its follow paths to (MovementPulse.updatePath toward its owner, an exact tile): standing over a player who stands
/// still (isInsideEntity), the tile it steps out to (findBorderLocation); else DestinationFlag.ENTITY's getClosestTo: of
/// the tiles south, west, north and east of the player (`me`), each open on its side away from the player, the nearest
/// to the titan's south-west tile (`at`), the first of equals (none open: the south one); then shifted by the titan's
/// size where it lies west or south of the player.
pub fn follow_to(g: &crate::path::Ground, at: (i32, i32), size: i32, me: (i32, i32), moving: bool) -> (i32, i32) {
    use crate::path::{E, N, S, W};
    if !moving && crate::path::standing_in(at.0, at.1, size, size, me.0, me.1, 1, 1) {
        if let Some(out) = crate::path::border(g, at, size, me, 1) {
            return out;
        }
    }
    let mut best = (me.0, me.1 - 1);
    let mut dist = 9999.9;
    for (t, mask) in [((me.0, me.1 - 1), S), ((me.0 - 1, me.1), W), ((me.0, me.1 + 1), N), ((me.0 + 1, me.1), E)] {
        let d = crate::path::euclid(at, t);
        if g.clip(t.0, t.1) & mask == 0 && d < dist {
            (best, dist) = (t, d);
        }
    }
    if best.0 < me.0 {
        best.0 -= size - 1;
    }
    if best.1 < me.1 {
        best.1 -= size - 1;
    }
    best
}

/// Whether its follow ends this tick (MovementPulse.tryInteract): a path that cannot reach the tile (near), with the
/// titan at the path's end (a tile off it while the player walks a path) or able to reach the player from where it
/// stands; Familiar.handleTickActions starts the follow again at its own tick.
pub fn follow_ends(g: &crate::path::Ground, at: (i32, i32), size: i32, me: (i32, i32), walking: bool, points: &[(i32, i32)], near: bool) -> bool {
    let Some(&end) = points.last() else { return false };
    if !near {
        return false;
    }
    crate::path::cheb(at, end) <= i32::from(walking) || (at != me && crate::path::can_interact(g, at.0, at.1, size, me.0, me.1, 1, 1))
}
