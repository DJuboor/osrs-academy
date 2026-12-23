//! A graded fight's record: each tick of one fight as the grader played it, for a world to draw (platform.rl.Playback)
//! and the Bench's replays to show. Off unless a fight's `tape` is set (none costs one branch where a swing goes out
//! and a hit lands); a fight with one writes the same rolls and outcome as one without.
//!
//! A frame a tick: `{"t": tick, "a": [[x, y, z, hp, target, shown], ...], "n": {actor: [npc id, max hp]}, "w": {actor:
//! [worn ids, 14 slots]}, "p": {actor: [prayer ids]}, "i": {actor: [[slot, id, count], ...]},
//! "b": {actor: [prayer points, prayer level, special energy]} on change, "e": [events], "s": {the minigame's state}}`, an actor each player
//! or NPC (its place in the fight's own order), `target` the actor it fights (-1 none), `shown` 0 for one gone (its tile
//! then not drawn: an NPC dead and waiting for its respawn, a familiar dismissed). "n", "w", "i" and "p" carry an actor only on
//! its first frame and when they change (an NPC's id changes with its form); an "n" of `[id, max, 1]` is a new NPC at a
//! place another had (a cave's next monster), an id of -2 an empty place (a familiar not summoned yet); an `hp` of -1 is
//! hitpoints the record does not keep (a familiar's). "s" only when it changes. Events, in the order they came in the tick:
//! - `["s", by, at, style, spell, special, weapon]` a swing: style 0 melee, 1 ranged, 2 magic; the spell ([spell]: -1 none);
//!   special 1 for a special attack; the weapon it swung (an NPC's -1)
//! - `["h", to, dmg, kind]` a hitsplat landing: kind 1 a hit (0 damage a block), 2 poison, -1 a splash (no damage)
//! - `["g", who, plot, tool]` gathering clay at a resource plot
//! - `["u", who, item]` an item eaten or drunk
//! - `["v", who]` Vengeance cast
//! - `["l", by, x, y]` a Jal-MejJak's lava ball on its way to a tile (the Inferno's own coordinates)

pub mod boss;
pub mod caves;
pub mod pvm;

use crate::duel::Slot;
use std::fmt::Write;

/// The world's NPC of each of the seat's familiars (crate::seat::SUMMONS' order: PackYakNPC, UnicornStallionNPC,
/// SteelTitanNPC, WarTortoiseNPC and BunyipNPC, each its getIds' first).
pub const FAMILIARS: [i32; 5] = [6873, 6822, 7343, 6815, 6813];

/// A member's familiar as a room's writer draws it: its NPC (-2 none summoned yet: an empty place), its tile in the
/// room's own coordinates, and whether it is out.
#[derive(Clone, Copy, Debug)]
pub struct Familiar {
    pub id: i32,
    pub at: (i32, i32),
    pub out: bool,
    pub bob: [Slot; crate::seat::BOB],
}

impl Familiar {
    pub const EMPTY: Self = Self { id: -2, at: (0, 0), out: false, bob: [Slot { id: 0, n: 0 }; crate::seat::BOB] };
}

pub fn familiar(f: &crate::seat::Fam) -> Familiar {
    Familiar { id: f.summon.map_or(-2, |s| FAMILIARS[s]), at: f.at, out: f.out, bob: f.bob }
}

/// A spell as a swing names it: its id in its book (SpellBook's button id), plus 1000 for the Ancient book.
pub fn spell(s: &crate::data::Spell) -> i32 {
    s.id + if s.ancient { 1000 } else { 0 }
}

/// An item the eat or drink animation uses up: a food, a potion's dose (Boss.POTION_IDS, the duels' among them), Castle
/// Wars' bandages.
fn eaten(id: i32) -> bool {
    crate::duel::gear::heal(id) > 0 || id == 4049 || crate::pvm::POTIONS.iter().any(|p| p.contains(&id))
}

/// An actor as a frame shows it.
#[derive(Clone, Copy, Debug, Default)]
pub struct Actor<'a> {
    pub x: i32,
    pub y: i32,
    pub z: i32,
    pub hp: i32,
    pub max: i32,
    pub target: i32,
    /// an NPC's id, -1 a player
    pub id: i32,
    pub shown: bool,
    pub worn: [i32; 14],
    /// the prayers on, as ids (the engine's PrayerType order)
    pub prayers: &'a [u8],
    pub inv: &'a [Slot],
    pub prayer: [i32; 2],
    pub spec: i32,
    pub venge: i32,
}

#[derive(Clone, Debug, Default, PartialEq)]
struct Seen {
    id: i32,
    max: i32,
    worn: [i32; 14],
    prayers: Vec<u8>,
    inv: Vec<(i32, i32)>,
    slots: Vec<Slot>,
    prayer: [i32; 2],
    spec: i32,
    venge: i32,
}

#[derive(Clone, Copy, Debug)]
enum Ev {
    KingMove { by: u16, action: &'static str },
    Gather { by: u16, plot: usize, tool: i32 },
    Swing { by: u16, at: i32, style: i8, spell: i16, special: bool, weapon: i32 },
    Hit { to: u16, dmg: i32, kind: i8 },
    Lava { by: u16, x: i32, y: i32 },
}

#[derive(Clone, Debug, Default)]
pub struct Tape {
    /// the frames so far, comma-separated JSON objects
    out: String,
    ev: Vec<Ev>,
    seen: Vec<Option<Seen>>,
    state: String,
    pub frames: usize,
    /// a writer's own: the key at each actor place, -1 a free one (crate::tape::caves)
    pub places: Vec<i32>,
    /// the places a new actor takes at the next frame (fresh)
    renewed: Vec<usize>,
    /// a writer's own: each actor's tile in the last frame (crate::duel::tape)
    pub last: Vec<(i32, i32, i32)>,
}

fn counts(inv: &[Slot]) -> Vec<(i32, i32)> {
    let mut c: Vec<(i32, i32)> = Vec::new();
    for s in inv.iter().filter(|s| s.n > 0 && s.id > 0) {
        match c.iter_mut().find(|e| e.0 == s.id) {
            Some(e) => e.1 += s.n,
            None => c.push((s.id, s.n)),
        }
    }
    c
}

fn list<T: std::fmt::Display>(out: &mut String, xs: impl IntoIterator<Item = T>) {
    out.push('[');
    for (k, x) in xs.into_iter().enumerate() {
        if k > 0 {
            out.push(',');
        }
        let _ = write!(out, "{x}");
    }
    out.push(']');
}

impl Tape {
    /// The King's scripted attacks bypass the ordinary swing handler.
    pub fn king_move(&mut self, by: usize, action: &'static str) {
        self.ev.push(Ev::KingMove { by: by as u16, action });
    }

    pub fn gather(&mut self, by: usize, plot: usize, tool: i32) {
        self.ev.push(Ev::Gather { by: by as u16, plot, tool });
    }

    pub fn new() -> Box<Tape> {
        Box::default()
    }

    /// A swing going out from actor `by` at `at`.
    pub fn swing(&mut self, by: usize, at: i32, style: i32, spell: i32, special: bool, weapon: i32) {
        self.ev.push(Ev::Swing { by: by as u16, at, style: style as i8, spell: spell as i16, special, weapon });
    }

    /// A Jal-MejJak's lava ball on its way from actor `by` to a tile.
    pub fn lava(&mut self, by: usize, at: (i32, i32)) {
        self.ev.push(Ev::Lava { by: by as u16, x: at.0, y: at.1 });
    }

    /// A hitsplat landing on actor `to` (kind: 1 a hit, 2 poison, -1 a splash).
    pub fn hit(&mut self, to: usize, dmg: i32, kind: i32) {
        self.ev.push(Ev::Hit { to: to as u16, dmg, kind: kind as i8 });
    }

    /// The tick's frame: every actor as it stands, what changed, the events since the last frame and the minigame's
    /// state (a JSON object, written only when it changed).
    pub fn frame(&mut self, tick: i32, actors: &[Actor], state: &str) {
        let o = &mut self.out;
        if self.frames > 0 {
            o.push(',');
        }
        let _ = write!(o, "{{\"t\":{tick},\"a\":[");
        for (k, a) in actors.iter().enumerate() {
            if k > 0 {
                o.push(',');
            }
            let _ = write!(o, "[{},{},{},{},{},{}]", a.x, a.y, a.z, a.hp, a.target, a.shown as i32);
        }
        o.push(']');
        self.seen.resize(self.seen.len().max(actors.len()), None);
        let (mut n, mut w, mut p, mut e) = (String::new(), String::new(), String::new(), String::new());
        let mut packs = String::new();
        let mut bars = String::new();
        let mut specials = vec![false; actors.len()];
        for (k, a) in actors.iter().enumerate() {
            let now = Seen { id: a.id, max: a.max, worn: a.worn, prayers: a.prayers.to_vec(), inv: counts(a.inv), slots: a.inv.to_vec(), prayer: a.prayer, spec: a.spec, venge: a.venge };
            let was = self.seen[k].take();
            let sep = |s: &mut String| if !s.is_empty() { s.push(',') };
            if was.as_ref().map_or(true, |s| (s.id, s.max) != (now.id, now.max)) {
                sep(&mut n);
                let _ = write!(n, "\"{k}\":[{},{}{}]", a.id, a.max, if self.renewed.contains(&k) { ",1" } else { "" });
            }
            if was.as_ref().map_or(true, |s| s.worn != now.worn) {
                sep(&mut w);
                let _ = write!(w, "\"{k}\":");
                list(&mut w, a.worn);
            }
            if was.as_ref().map_or(true, |s| s.prayers != now.prayers) {
                sep(&mut p);
                let _ = write!(p, "\"{k}\":");
                list(&mut p, a.prayers.iter());
            }
            if a.id == -1 && was.as_ref().map_or(true, |s| s.prayer != now.prayer || s.spec != now.spec) {
                sep(&mut bars);
                let _ = write!(bars, "\"{k}\":[{},{},{}]", a.prayer[0], a.prayer[1], a.spec);
            }
            // Only changed packs. Empty slots matter when a player banks clay, switches gear or eats.
            if !a.inv.is_empty() && was.as_ref().map_or(true, |s| s.slots != a.inv) {
                sep(&mut packs);
                let _ = write!(packs, "\"{k}\":[");
                let mut comma = "";
                for (slot, item) in a.inv.iter().enumerate().filter(|(_, x)| x.n > 0 && x.id > 0) {
                    let _ = write!(packs, "{comma}[{slot},{},{}]", item.id, item.n);
                    comma = ",";
                }
                packs.push(']');
            }
            if let Some(s) = &was {
                specials[k] = now.spec < s.spec;
                // a food, potion dose or bandage gone from the pack: eaten or drunk (a potion's dose leaves its next dose)
                for &(id, c) in &s.inv {
                    let left = now.inv.iter().find(|x| x.0 == id).map_or(0, |x| x.1);
                    if a.id == -1 && left < c && eaten(id) {
                        sep(&mut e);
                        let _ = write!(e, "[\"u\",{k},{id}]");
                    }
                }
                if now.venge > s.venge {
                    sep(&mut e);
                    let _ = write!(e, "[\"v\",{k}]");
                }
            }
            self.seen[k] = Some(now);
        }
        self.renewed.clear();
        for ev in self.ev.drain(..) {
            if !e.is_empty() {
                e.push(',');
            }
            match ev {
                Ev::KingMove { by, action } => {
                    let _ = write!(e, "[\"kk\",{by},\"{action}\"]");
                }
                Ev::Gather { by, plot, tool } => {
                    let _ = write!(e, "[\"g\",{by},{plot},{tool}]");
                }
                Ev::Swing { by, at, style, spell, special, weapon } => {
                    let sp = special || specials.get(by as usize).copied().unwrap_or(false);
                    let _ = write!(e, "[\"s\",{by},{at},{style},{spell},{},{weapon}]", sp as i32);
                }
                Ev::Lava { by, x, y } => {
                    let _ = write!(e, "[\"l\",{by},{x},{y}]");
                }
                Ev::Hit { to, dmg, kind } => {
                    let _ = write!(e, "[\"h\",{to},{dmg},{kind}]");
                }
            }
        }
        for (key, s) in [("n", &n), ("w", &w), ("i", &packs), ("p", &p), ("b", &bars)] {
            if !s.is_empty() {
                let _ = write!(o, ",\"{key}\":{{{s}}}");
            }
        }
        if !e.is_empty() {
            let _ = write!(o, ",\"e\":[{e}]");
        }
        if !state.is_empty() && state != self.state {
            let _ = write!(o, ",\"s\":{state}");
            self.state = state.to_string();
        }
        o.push('}');
        self.frames += 1;
    }

    /// Actor `k` comes anew: the next frame writes it as its first (its "n", "w" and "p"), a world's NPC there a new one.
    pub fn fresh(&mut self, k: usize) {
        if let Some(s) = self.seen.get_mut(k) {
            *s = None;
            self.renewed.push(k);
        }
    }

    /// The tick's events' actors through `f` (a writer whose hooks name them otherwise, by key).
    pub fn map(&mut self, f: impl Fn(i32) -> i32) {
        for e in &mut self.ev {
            match e {
                Ev::Swing { by, at, .. } => (*by, *at) = (f(*by as i32) as u16, if *at >= 0 { f(*at) } else { *at }),
                Ev::Gather { by, .. } | Ev::KingMove { by, .. } | Ev::Lava { by, .. } => *by = f(*by as i32) as u16,
                Ev::Hit { to, .. } => *to = f(*to as i32) as u16,
            }
        }
    }

    /// How many actors the frames have held so far (a fight whose NPCs come as it goes: the next is this one).
    pub fn actors(&self) -> usize {
        self.seen.len()
    }

    /// Actor `k`'s NPC id and most hitpoints as the last frame had them.
    pub fn last(&self, k: usize) -> (i32, i32) {
        self.seen.get(k).and_then(|s| s.as_ref()).map_or((-1, 0), |s| (s.id, s.max))
    }

    /// The frames as a JSON array.
    pub fn json(&self) -> String {
        format!("[{}]", self.out)
    }
}

/// `s` into `buf` with a NUL when it fits in `cap` bytes; its length either way (the C side's read: ask, then read).
pub unsafe fn copy_out(s: &str, buf: *mut u8, cap: usize) -> usize {
    if !buf.is_null() && s.len() < cap {
        std::ptr::copy_nonoverlapping(s.as_ptr(), buf, s.len());
        *buf.add(s.len()) = 0;
    }
    s.len()
}
