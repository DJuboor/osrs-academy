//! Stealing Creation's scripted side (platform.bots.minigames.stealingcreation: ScBrains, ScCombat and
//! StealingCreationBots.profile): a seat the kernel plays itself as the live world's bots play the game, while the
//! other seats learn. Its profile is drawn each game as the camp draws a bot's (a role by its team's ORDER, a combat
//! style 45/25/30 melee, ranged, magic, levels from a band, a competence and an aggression), and each tick it plays
//! as ScBrains.turn has a bot play: food first (Pvp.sustain), then after its reaction delay the fight
//! (ScCombat.respond: attackers off the impact log, odds over everyone near, fleeing home through the force field,
//! the team's called target), the raiders at its base, a ring it is walled into, a fumble, and its role: the
//! skiller's and supplier's gathering cycle (deposits claimed by score, the haul, its own kit from the kiln once its
//! time comes, the tables stocked), the builder's barrier rings round the deposits its team works (bestSite) and
//! their repair, the PKers' kit, loot and hunt, the pickpocket's marks. Its draws are the fight's ThreadLocalRandom
//! (kotlin.random.Random on the JVM is ThreadLocalRandom's), in the brain's order.
//!
//! The kernel's own: a click on a thing (bot.interact, reachThen, pickUp) is a walk to its tile and the act when it
//! stands beside it (the MovementPulse's arrival); a far target is walked to in one click (MinigameBot.walkTo's spans
//! are the engine pathfinder's search limit); a mage casts its book's best (the arena's runes are the Fist of
//! Guthix's, which the kernel's Sc space casts); the base mystic's Talk-to heals nothing in the engine, so it is left
//! out; nothing is said.

use super::*;

pub const SKILLER: u8 = 0;
pub const BARRIER_ROLE: u8 = 1;
pub const SUPPLIER: u8 = 2;
pub const COLLECTOR: u8 = 3;
pub const BLITZER: u8 = 4;
pub const PICKPOCKET: u8 = 5;
pub const ROLE_NAMES: [&str; 6] = ["skiller", "barrier", "supplier", "collector", "blitzer", "pickpocket"];
const MELEE: u8 = 0;
const RANGED: u8 = 1;
const MAGIC: u8 = 2;

/// StealingCreationBots.ORDER: the roles a team is filled with, first to last (blue, red).
const ORDER: [[u8; 10]; 2] = [
    [SKILLER, SUPPLIER, BLITZER, BARRIER_ROLE, COLLECTOR, PICKPOCKET, SKILLER, BLITZER, SUPPLIER, SKILLER],
    [SKILLER, SUPPLIER, COLLECTOR, BARRIER_ROLE, PICKPOCKET, BLITZER, SKILLER, BLITZER, SUPPLIER, SKILLER],
];
/// StealingCreationBots.STYLES and BANDS.
const STYLES: [(u8, i32); 3] = [(MELEE, 45), (RANGED, 25), (MAGIC, 30)];
const BANDS: [(i32, i32); 4] = [(35, 12), (55, 23), (75, 33), (92, 32)];
/// Competence (novice, average, skilled, elite): reaction, mistake rate, eat-at share, weight; Pvp's prayer share and noticing delay.
const REACTION: [(i32, i32); 4] = [(4, 8), (2, 5), (1, 3), (1, 2)];
const MISTAKE: [f64; 4] = [0.15, 0.07, 0.03, 0.01];
const EAT_AT: [f64; 4] = [0.30, 0.45, 0.50, 0.55];
const COMPETENCES: [(u8, i32); 4] = [(0, 25), (1, 45), (2, 22), (3, 8)];
const PRAYS: [i32; 4] = [25, 65, 92, 100];
const NOTICE: [(i32, i32); 4] = [(8, 16), (4, 9), (2, 4), (0, 1)];
/// a minute of the kernel's 600 ms ticks
const TPM: i32 = 100;
/// ScCombat: a hit counts this many ticks; a target not hurt in STALE ticks is shunned for SHUN.
const HIT_MEMORY: i32 = 12;
const STALE: i32 = 60;
const SHUN: i32 = 150;
/// MinigameBot.STUCK
const STUCK: i32 = 12;
/// The kinds by StealingCreation.Kind's name.
const ROBE_TOP: usize = 12;
const ROBE_BOTTOM: usize = 13;
const HAT: usize = 14;
const PLATEBODY: usize = 15;
const PLATELEGS: usize = 16;
const HELM: usize = 17;
const LEATHER_BODY: usize = 19;
const CHAPS: usize = 20;
const COIF: usize = 21;
const GATHER_TOOLS: [usize; 4] = [PICKAXE, HATCHET, HARPOON, NET];
const PRODUCE: [usize; 8] = [FOOD, ARROWS, ELEMENTAL, POTION, SCIMITAR, HELM, COIF, HAT];
/// skill indices (SKILLS' order) of the profile's draws
const GATHER: [usize; 4] = [0, 1, 2, 3];
const MAKE: [usize; 6] = [4, 5, 6, 7, 9, 8];

/// What a click set going ends in when the bot stands there (the MovementPulse's pulse).
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Job {
    Gather(usize),
    Deposit,
    DepositOne(i32),
    Make(usize, usize),
    Take(usize, i32, i32),
    Build(usize),
    Repair(usize),
    Bash(usize),
    Pickpocket(usize),
    PickUp(i32, i32, i32),
}

#[derive(Clone, Copy, Debug, PartialEq)]
enum Task {
    Idle,
    Gathering,
    Other,
}

/// One seat's bot: its profile and MinigameBot's memory for the game.
#[derive(Clone, Debug)]
pub struct ScBot {
    pub role: u8,
    pub style: u8,
    pub competence: u8,
    pub aggression: f64,
    next_act: i32,
    arrived: bool,
    gear_at: i32,
    haul: i32,
    produce: Option<usize>,
    weapon: Option<usize>,
    plot: Option<usize>,
    roam: Option<(i32, i32)>,
    shaped: bool,
    clay_held: Option<i32>,
    robbed: bool,
    table_tries: i32,
    flee_until: Option<i32>,
    target: Option<usize>,
    hits_seen: [i32; MAX],
    hit_by: [i32; MAX],
    progress: Option<(usize, i32, i32)>,
    shun: Option<(usize, i32)>,
    task: Task,
    job: Option<Job>,
    still: (i32, i32),
    still_since: i32,
    prays: Option<bool>,
    praying: bool,
    seen: i8,
    pray_at: i32,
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
/// Levels.around.
fn around(t: &mut Tlr, centre: i32, spread: i32) -> i32 {
    ((centre as f64 + (t.next_double() + t.next_double() - 1.0) * spread as f64) as i32).clamp(1, 99)
}
/// Location.getDistance: straight-line.
fn ed(a: (i32, i32), b: (i32, i32)) -> f64 {
    (((a.0 - b.0) * (a.0 - b.0) + (a.1 - b.1) * (a.1 - b.1)) as f64).sqrt()
}

/// StealingCreationBots.profile for `role`, its style drawn first (STYLES): its skills (SKILLS' order), its combat
/// levels (data's order), the bot.
pub fn profile(t: &mut Tlr, role: u8) -> ([i32; NSKILLS], [i32; 7], ScBot) {
    let style = pick(t, &STYLES);
    let centre = pick(t, &BANDS);
    let (gather, make, combat) = match role {
        SKILLER => (10, 5, -8),
        SUPPLIER => (0, 12, -5),
        BARRIER_ROLE => (0, 0, 5),
        COLLECTOR => (-5, 5, 12),
        BLITZER => (-15, -10, 12),
        _ => (0, -5, 0),
    };
    let mut lv = [1; NSKILLS];
    for s in GATHER {
        lv[s] = around(t, centre + gather, 15);
    }
    for s in MAKE {
        lv[s] = around(t, centre + make, 15);
    }
    lv[S_CONSTRUCTION] = around(t, centre + if role == BARRIER_ROLE { 15 } else { -5 }, 15);
    lv[S_THIEVING] = around(t, centre + if role == PICKPOCKET { 25 } else { -5 }, 12);
    // Levels.combat(centre + combat, 10)
    let c = centre + combat;
    let mut cb = [1; 7];
    for s in [ATT, STR, DEF, RNG, MAG] {
        cb[s] = around(t, c, 10);
    }
    cb[HP] = around(t, c + 3, 10).max(10);
    cb[PRAY] = around(t, c * 2 / 3, 10).max(1);
    let mut shift = |s: usize, by: i32| cb[s] = (cb[s] + by).clamp(1, 99);
    match style {
        MELEE => { shift(ATT, 8); shift(STR, 10); shift(RNG, -20); shift(MAG, -15); }
        RANGED => { shift(RNG, 14); shift(ATT, -20); shift(STR, -20); shift(MAG, -15); }
        _ => { shift(MAG, 14); shift(ATT, -20); shift(STR, -20); shift(RNG, -20); }
    }
    let base = match role { BLITZER => 0.9, COLLECTOR => 0.8, BARRIER_ROLE => 0.55, SUPPLIER => 0.3, SKILLER => 0.2, _ => 0.15 };
    let aggression = (base + (-0.1 + 0.2 * t.next_double())).clamp(0.0, 1.0);
    let competence = pick(t, &COMPETENCES);
    // ScCombat.style: what its levels make it (the shifts above keep the drawn style's lead, mostly)
    let melee = (cb[ATT] + cb[STR]) / 2;
    let style = if cb[MAG] > melee && cb[MAG] >= cb[RNG] { MAGIC } else if cb[RNG] > melee { RANGED } else { MELEE };
    let bot = ScBot { role, style, competence, aggression, next_act: 0, arrived: false, gear_at: 0, haul: 0, produce: None, weapon: None, plot: None, roam: None,
        shaped: false, clay_held: None, robbed: false, table_tries: 0, flee_until: None, target: None, hits_seen: [0; MAX], hit_by: [-99; MAX], progress: None,
        shun: None, task: Task::Idle, job: None, still: (0, 0), still_since: 0, prays: None, praying: false, seen: -1, pray_at: 0 };
    (lv, cb, bot)
}

/// The role a team's k-th scripted seat plays (ORDER, round).
pub fn role_for(team: usize, k: usize) -> u8 {
    ORDER[team][k % 10]
}

impl Fight {
    fn now(&self) -> i32 {
        self.tick
    }
    fn tm(&self, i: usize) -> usize {
        team(self.sg().n, i)
    }
    fn alive_in(&self, o: usize) -> bool {
        self.sc_in(o) && !self.sc_dying(o)
    }
    fn home(&self, t: usize) -> (i32, i32) {
        let c = if t == 0 { 0 } else { self.sg().size as i32 * 8 - 8 };
        ((2 * c + 7) / 2, (2 * c + 7) / 2)
    }
    /// The built ring enclosing a tile.
    fn ring_enclosing(&self, l: (i32, i32)) -> Option<usize> {
        self.sg().rings.iter().position(|r| r.bar.is_some() && r.encloses(l))
    }
    fn enemy_ringed(&self, i: usize, l: (i32, i32)) -> bool {
        self.ring_enclosing(l).is_some_and(|k| self.sg().rings[k].bar.unwrap().team != self.tm(i))
    }
    fn sclay(&self, i: usize) -> i32 {
        (1..=5).map(|c| self.clay(i, c)).sum()
    }
    fn food_count(&self, i: usize) -> i32 {
        self.kind_count(i, FOOD)
    }
    fn has_weapon(&self, i: usize) -> bool {
        self.p[i].equip.iter().any(|s| s.n > 0 && kind_of(s.id).is_some_and(|k| WEAPONS.contains(&k.0)))
    }
    fn worn_kind(&self, i: usize, k: usize) -> bool {
        let p = &self.p[i];
        p.equip.iter().chain(p.inv.iter()).any(|s| s.n > 0 && kind_of(s.id).is_some_and(|x| x.0 == k))
    }
    fn needs(&self, i: usize, k: usize) -> bool {
        match k {
            ARROWS => {
                let e = self.p[i].equip[13];
                let worn = if e.n > 0 && KINDS[ARROWS].class_of(e.id) > 0 { e.n } else { 0 };
                worn + self.kind_count(i, ARROWS) < 30
            }
            ELEMENTAL | CATALYTIC => self.p[i].count(KINDS[k].first) < 36,
            _ => !self.worn_kind(i, k),
        }
    }
    fn carries_depositable(&self, i: usize, tools_too: bool) -> bool {
        self.p[i].inv.iter().any(|s| s.n > 0 && kind_of(s.id).is_some_and(|k| tools_too || !GATHER_TOOLS.contains(&k.0)))
    }
    fn carries_loot(&self, i: usize) -> bool {
        self.p[i].inv.iter().any(|s| s.n > 0 && kind_of(s.id).is_some_and(|k| !GATHER_TOOLS.contains(&k.0) && !matches!(k.0, FOOD | ELEMENTAL | CATALYTIC)))
    }
    fn last_minutes(&self) -> bool {
        self.sg().ticks_left < 3 * TPM
    }
    fn elapsed(&self) -> i32 {
        self.sg().length - self.sg().ticks_left
    }
    fn busy(&self, i: usize, b: &ScBot) -> bool {
        let p = &self.p[i];
        p.qlen > 0 || b.job.is_some() || p.current == 3 || p.current == 5 || self.sg().locked[i] > self.tick
    }
    fn bot_fighting(&self, i: usize) -> bool {
        self.p[i].attacking() || self.in_combat(i)
    }
    fn walk(&mut self, i: usize, to: (i32, i32)) {
        if self.p[i].frozen_ticks(self.tick) == 0 {
            self.packets.push(Packet::Walk(i as u8, to.0, to.1));
        }
    }
    fn step_aside(&mut self, i: usize) {
        let (dx, dy) = (self.t.range(-2, 3), self.t.range(-2, 3));
        let at = self.sc_at(i);
        self.walk(i, (at.0 + dx, at.1 + dy));
    }
    fn acted(&mut self, b: &mut ScBot, extra: i32) {
        let (lo, hi) = REACTION[b.competence as usize];
        b.next_act = self.now() + self.t.range(lo, hi + 1) + extra;
    }

    // ---- the profile's kit ----

    fn weapon_kind(&mut self, b: &mut ScBot) -> usize {
        if b.weapon.is_none() {
            b.weapon = Some([SCIMITAR, SCIMITAR, WARHAMMER, DAGGER][self.t.next_int(4) as usize]);
        }
        b.weapon.unwrap()
    }
    fn kit(&mut self, b: &mut ScBot) -> Vec<usize> {
        match b.style {
            MELEE => vec![self.weapon_kind(b), PLATEBODY, PLATELEGS, HELM],
            RANGED => vec![BOW, ARROWS, LEATHER_BODY, CHAPS, COIF],
            _ => vec![STAFF, ELEMENTAL, CATALYTIC, ROBE_TOP, ROBE_BOTTOM, HAT],
        }
    }
    fn makes(&self, i: usize, k: usize) -> i32 {
        let lv = self.level(i, KIND_SKILL[k]);
        (1..=5).rev().find(|&c| lv >= level_for(c)).unwrap_or(1)
    }
    fn produce_kind(&mut self, i: usize, b: &mut ScBot) -> usize {
        if b.produce.is_none() {
            let mut best: Option<(i32, usize)> = None;
            for k in PRODUCE {
                let v = self.level(i, KIND_SKILL[k]) + self.t.next_int(10);
                if best.map_or(true, |x| v > x.0) {
                    best = Some((v, k));
                }
            }
            b.produce = best.map(|x| x.1);
        }
        b.produce.unwrap()
    }
    /// The gathering tool of the skill it gathers best (Plot's order: rock, pool, swarm, tree).
    fn tool_kind(&self, i: usize) -> usize {
        let mut best = (i32::MIN, PICKAXE);
        for plot in 0..4 {
            let lv = self.level(i, PLOT_SKILL[plot]);
            if lv > best.0 {
                best = (lv, PLOT_TOOLS[plot]);
            }
        }
        best.1
    }
    fn gearing(&self, b: &ScBot) -> bool {
        self.elapsed() >= b.gear_at
    }
    fn arm_now(&mut self, i: usize, b: &mut ScBot) -> bool {
        let w = self.kit(b)[0];
        self.gearing(b) && !self.last_minutes() && self.needs(i, w) && self.usable(i, w) > 0
    }
    fn robbed(&self, i: usize, b: &mut ScBot) -> bool {
        let held = self.sclay(i);
        let was = b.clay_held.replace(held).unwrap_or(held);
        if b.task == Task::Gathering && held < was {
            b.robbed = true;
        }
        if held == 0 {
            b.robbed = false;
        }
        b.robbed
    }
    fn haul(&mut self, b: &mut ScBot) -> i32 {
        if b.haul == 0 {
            b.haul = self.t.range(5, 14);
        }
        b.haul
    }

    // ---- a tick ----

    /// ScBrains.play for scripted seat i.
    pub(super) fn sc_bot(&mut self, i: usize) {
        if !self.sc_live(i) {
            return;
        }
        let Some(mut b) = gm(self).bots[i].take() else { return };
        if !b.arrived {
            b.arrived = true;
            self.p[i].run = true;
            b.gear_at = match b.role {
                COLLECTOR | BLITZER | PICKPOCKET => 0,
                BARRIER_ROLE => self.t.range(1, 4),
                SUPPLIER => self.t.range(3, 8),
                _ => self.t.range(2, 9),
            } * TPM;
        }
        self.arrive(i, &mut b);
        self.turn(i, &mut b);
        gm(self).bots[i] = Some(b);
    }

    /// The click under way: done once it stands there; the target's tile followed (a player's).
    fn arrive(&mut self, i: usize, b: &mut ScBot) {
        let Some(job) = b.job else { return };
        let me = self.sc_at(i);
        let g = self.sg();
        let there = match job {
            Job::Gather(d) => { let d = &g.deps[d]; reach(d.x, d.y, d.w, d.h, me) == 1 }
            Job::Deposit | Job::DepositOne(_) => self.at_table(i),
            Job::Make(k, _) => { let s = g.kilns[k]; reach(s.x, s.y, s.w, s.h, me) <= 1 }
            Job::Take(k, _, _) => self.beside_take(i, k).is_some(),
            Job::Build(k) | Job::Repair(k) | Job::Bash(k) => g.rings[k].bases.iter().any(|s| cheb((s.x, s.y), me) <= 1),
            Job::Pickpocket(j) => cheb(self.sc_at(j), me) <= 1,
            Job::PickUp(_, x, y) => (x, y) == me,
        };
        if !there {
            if let Job::Pickpocket(j) = job {
                if !self.alive_in(j) || g.team_at(self.sc_at(j)).is_some() {
                    b.job = None;
                } else if self.p[i].qlen == 0 || self.p[j].moving {
                    let to = self.sc_at(j);
                    self.walk(i, to);
                }
            }
            return;
        }
        b.job = None;
        match job {
            Job::Gather(d) => {
                if self.p[i].free_slots() > 0 && self.workable(i, &self.sg().deps[d].clone()) {
                    self.gather(i, d);
                }
            }
            Job::Deposit => self.deposit(i, 0),
            Job::DepositOne(id) => self.deposit_one(i, id),
            Job::Make(_, kind) => self.make(i, kind),
            Job::Take(_, id, n) => self.withdraw(i, id, n),
            Job::Build(k) => {
                if self.sg().rings[k].bar.is_none() && !self.enemy_inside(k, self.tm(i)) {
                    let all = self.buildable(i);
                    if let Some(&low) = all.last() {
                        let site = self.site_class(k);
                        let class = all.iter().copied().filter(|&x| x <= site).max().unwrap_or(low);
                        self.build(i, k, class);
                    }
                }
            }
            Job::Repair(k) => {
                if let Some(bar) = self.sg().rings[k].bar {
                    if bar.team == self.tm(i) && bar.hp < max_hp(bar.class) && self.p[i].count(KINDS[BARRIER].item(bar.class)) > 0 {
                        self.repair(i, k);
                    }
                }
            }
            Job::Bash(k) => {
                if self.sg().rings[k].bar.is_some_and(|x| x.team != self.tm(i)) {
                    self.bash(i, k);
                }
            }
            Job::Pickpocket(j) => {
                self.refocus_sc(i, j);
                if self.pickable(i) == Some(j) {
                    self.pickpocket(i, j);
                }
            }
            Job::PickUp(id, x, y) => {
                if let Some(k) = self.sg().items.iter().position(|it| it.id == id && (it.x, it.y) == (x, y) && self.tick < it.decay) {
                    self.pick_up(i, k);
                }
            }
        }
    }

    /// The game's deposit of one carried item (an item used on the deposit table: StealingCreationGame.deposit's `only`).
    fn deposit_one(&mut self, i: usize, id: i32) {
        let Some(at) = self.p[i].slot_of(id) else { return };
        let slot = self.p[i].inv[at];
        let Some((kind, c)) = kind_of(id) else { return };
        self.p[i].put(at, Slot::default());
        let t = self.tm(i);
        store_add(gm(self), t, id, slot.n);
        gm(self).add_score(i, worth(kind, c, slot.n));
    }

    /// ScBrains.turn.
    fn turn(&mut self, i: usize, b: &mut ScBot) {
        let t = self.tm(i);
        // Pvp.sustain: a hit bot eats (a novice forgets one time in three); an elite eats and acts on
        let c = b.competence as usize;
        let (hp, max) = (self.p[i].hp as f64, self.p[i].fixed[HP] as f64);
        let forgets = c == 0 && hp > max * 0.15 && self.t.next_int(3) == 0;
        if !forgets && hp <= max * EAT_AT[c] {
            let food = (1..=5).rev().map(|c| KINDS[FOOD].item(c)).find_map(|id| self.p[i].slot_of(id).map(|s| (s, id)));
            if let Some((s, id)) = food {
                self.consume(i, s, id);
                if c != 3 {
                    self.acted(b, 0);
                    return;
                }
            }
        }
        if self.now() < b.next_act {
            return;
        }
        if self.respond(i, b) {
            self.acted(b, 0);
            return;
        }
        if self.sg().team_at(self.sc_at(i)) == Some(t) && self.has_weapon(i) {
            if let Some(o) = self.pick_target(i, b, 10.0) {
                self.engage(i, b, o);
                self.acted(b, 0);
                return;
            }
        }
        // MinigameBot.busy: a click stuck where it stands is given up, with a step aside
        let me = self.sc_at(i);
        if me != b.still {
            (b.still, b.still_since) = (me, self.now());
        }
        if b.job.is_some() && self.now() - b.still_since > STUCK && !self.bot_fighting(i) {
            b.job = None;
            b.still_since = self.now();
            self.step_aside(i);
            return;
        }
        if self.busy(i, b) && !self.interruptible(i, b) {
            return;
        }
        self.wield_best(i, b);
        // walled in by the other team's barrier: Attack on it
        if let Some(k) = self.ring_enclosing(me).filter(|&k| self.sg().rings[k].bar.unwrap().team != t) {
            if let Some(s) = self.nearest_base(i, k) {
                b.task = Task::Other;
                b.job = Some(Job::Bash(k));
                self.walk(i, s);
                self.acted(b, 0);
                return;
            }
        }
        // MinigameBot.fumble: only an idle bot dithers
        if !self.bot_fighting(i) && self.t.next_double() < MISTAKE[c] {
            self.step_aside(i);
            let extra = self.t.range(2, 6);
            self.acted(b, extra);
            return;
        }
        match b.role {
            SKILLER => self.skiller(i, b),
            SUPPLIER => self.supplier(i, b),
            BARRIER_ROLE => self.builder(i, b),
            COLLECTOR => self.pker(i, b, true),
            BLITZER => self.pker(i, b, false),
            _ => self.pocket(i, b),
        }
        self.acted(b, 0);
    }

    fn interruptible(&mut self, i: usize, b: &mut ScBot) -> bool {
        if b.task != Task::Gathering {
            return false;
        }
        let haul = self.haul(b);
        if self.sclay(i) >= haul || self.last_minutes() || self.arm_now(i, b) || self.robbed(i, b) {
            self.p[i].clear_pulse(self.tick);
            b.job = None;
            return true;
        }
        false
    }

    fn nearest_base(&self, i: usize, k: usize) -> Option<(i32, i32)> {
        let me = self.sc_at(i);
        self.sg().rings[k].bases.iter().map(|s| (s.x, s.y)).min_by(|a, c| ed(*a, me).total_cmp(&ed(*c, me)))
    }

    /// Puts on what of its kit it carries, when better than what it wears (arrows once it holds a bow).
    fn wield_best(&mut self, i: usize, b: &mut ScBot) {
        let kit = self.kit(b);
        for s in 0..28 {
            let item = self.p[i].inv[s];
            if item.n == 0 {
                continue;
            }
            let Some((k, c)) = kind_of(item.id) else { continue };
            if !kit.contains(&k) || k == ELEMENTAL || k == CATALYTIC {
                continue;
            }
            if k == ARROWS && self.weapon_of(i).map(|w| w.0) != Some(BOW) {
                continue;
            }
            let wearing = self.p[i].equip.iter().filter(|e| e.n > 0).filter_map(|e| kind_of(e.id)).filter(|x| x.0 == k).map(|x| x.1).max().unwrap_or(0);
            if k == ARROWS || c > wearing {
                self.wield(i, s, item.id);
            }
        }
    }

    // ---- getting about ----

    /// ScBrains.go: through a ring door or our force field first; a far target walked to; else the click.
    fn go(&mut self, i: usize, b: &mut ScBot, at: (i32, i32), job: Job) {
        if self.cross(i, b, at) {
            return;
        }
        let me = self.sc_at(i);
        if cheb(me, at) > 18 {
            self.walk(i, at);
            return;
        }
        b.job = Some(job);
        self.walk(i, at);
    }

    fn go_home(&mut self, i: usize, b: &mut ScBot) {
        let h = self.home(self.tm(i));
        if !self.cross(i, b, h) {
            self.walk(i, h);
        }
    }

    fn at_own_field(&self, i: usize) -> bool {
        let (me, t) = (self.sc_at(i), self.tm(i));
        self.sg().fields[t].iter().any(|f| cheb((f.x, f.y), me) <= 1)
    }

    /// ScBrains.cross: our ring's door, else our force field (Pass-through from its front), when the way to dest crosses them.
    fn cross(&mut self, i: usize, b: &mut ScBot, dest: (i32, i32)) -> bool {
        if self.through_ring(i, b, dest) {
            return true;
        }
        let (me, t) = (self.sc_at(i), self.tm(i));
        let inside = self.sg().team_at(me) == Some(t);
        if inside == (self.sg().team_at(dest) == Some(t)) {
            return false;
        }
        let n = self.sg().n;
        let camped = |f: &Fight, s: &Spot| -> f64 {
            if inside && (0..n).any(|o| team(n, o) != t && f.alive_in(o) && ed(f.sc_at(o), (s.x, s.y)) <= 8.0) { 40.0 } else { 0.0 }
        };
        let mut best: Option<(f64, Spot)> = None;
        for s in self.sg().fields[t].clone() {
            let v = ed((s.x, s.y), me) + ed((s.x, s.y), dest) / 4.0 + camped(self, &s);
            if best.map_or(true, |x| v < x.0) {
                best = Some((v, s));
            }
        }
        let Some((_, fl)) = best else { return false };
        b.task = Task::Other;
        let front = Self::front(&fl, inside);
        if me != front {
            self.walk(i, front);
            return true;
        }
        self.p[i].clear_pulse(self.tick);
        b.job = None;
        self.pass(i, &fl);
        true
    }

    /// ScBrains.throughRing: into or out of one of our rings by its nearest door.
    fn through_ring(&mut self, i: usize, b: &mut ScBot, dest: (i32, i32)) -> bool {
        let me = self.sc_at(i);
        let (mine, theirs) = (self.ring_enclosing(me), self.ring_enclosing(dest));
        if mine == theirs {
            return false;
        }
        let k = mine.or(theirs).unwrap();
        let r = &self.sg().rings[k];
        if r.bar.unwrap().team != self.tm(i) {
            return false;
        }
        let Some(d) = r.bases.iter().filter(|s| s.id != CORNER).copied().min_by(|a, c| ed((a.x, a.y), me).total_cmp(&ed((c.x, c.y), me))) else { return false };
        if self.sg().team_at(me) != self.sg().team_at((d.x, d.y)) {
            return false;
        }
        b.task = Task::Other;
        if cheb(me, (d.x, d.y)) > 1 {
            self.walk(i, (d.x, d.y));
            return true;
        }
        self.p[i].clear_pulse(self.tick);
        b.job = None;
        let (dx, dy) = match d.rot { 0 => (-1, 0), 1 => (0, 1), 2 => (1, 0), _ => (0, -1) };
        self.p[i].teleport = Some(if self.sg().rings[k].encloses(me) { (d.x, d.y) } else { (d.x + dx, d.y + dy) });
        true
    }

    // ---- the roles ----

    fn skiller(&mut self, i: usize, b: &mut ScBot) {
        let tool = self.tool_kind(i);
        if self.tool_class(i, tool) == 0 && self.usable(i, tool) > 0 && self.sclay(i) > 0 && self.process(i, b, tool) {
            return;
        }
        self.cycle(i, b, false);
    }

    fn supplier(&mut self, i: usize, b: &mut ScBot) {
        if self.carries_depositable(i, true) && (self.sclay(i) == 0 || self.p[i].free_slots() < 4) {
            return self.deposit_each(i, b);
        }
        self.cycle(i, b, true);
    }

    fn builder(&mut self, i: usize, b: &mut ScBot) {
        let t = self.tm(i);
        if self.has_weapon(i) {
            if let Some(o) = self.pick_target(i, b, 7.0) {
                if self.t.next_double() < b.aggression + 0.2 {
                    self.engage(i, b, o);
                    return;
                }
            }
        }
        // a damaged barrier of ours, and a barrier of its class to mend it with
        let me = self.sc_at(i);
        let mut hurt: Option<(f64, usize)> = None;
        for (k, r) in self.sg().rings.iter().enumerate() {
            let Some(bar) = r.bar else { continue };
            if bar.team == t && bar.hp < max_hp(bar.class) && self.p[i].count(KINDS[BARRIER].item(bar.class)) > 0 {
                let d = ed(r.origin, me);
                if hurt.map_or(true, |x| d < x.0) {
                    hurt = Some((d, k));
                }
            }
        }
        if let Some((_, k)) = hurt {
            if let Some(s) = self.nearest_base(i, k) {
                b.task = Task::Other;
                return self.go(i, b, s, Job::Repair(k));
            }
        }
        // four of a class make a ring: round a good deposit our gatherers work, else near our base
        let ready: Vec<i32> = (1..=5).rev().filter(|&c| self.p[i].count(KINDS[BARRIER].item(c)) >= 4 && self.level(i, S_CONSTRUCTION) >= level_for(c)).collect();
        if !ready.is_empty() {
            let worked: Vec<usize> = self.claims(i).into_iter().map(|x| x.0).filter(|&d| self.sg().deps[d].class >= 3).collect();
            let anchor = if worked.is_empty() { self.home(t) } else { let d = worked[self.t.next_int(worked.len() as i32) as usize]; (self.sg().deps[d].x, self.sg().deps[d].y) };
            if let Some(k) = ready.iter().find_map(|&c| self.best_site(c, anchor, self.tm(i))) {
                let s = self.sg().rings[k].bases[0];
                b.task = Task::Other;
                return self.go(i, b, (s.x, s.y), Job::Build(k));
            }
        }
        if self.sclay(i) >= 1 && self.usable(i, BARRIER) > 0 && self.t.next_int(3) > 0 {
            self.process(i, b, BARRIER);
            return;
        }
        self.cycle(i, b, false);
    }

    /// StealingCreationBarriers.bestSite: the free ring worth at least the class, the closest in worth, then to `from`.
    fn best_site(&self, class: i32, from: (i32, i32), t: usize) -> Option<usize> {
        let mut best: Option<((i32, f64), usize)> = None;
        for (k, r) in self.sg().rings.iter().enumerate() {
            if r.bar.is_some() {
                continue;
            }
            let site = self.site_class(k);
            if site < class || self.enemy_inside(k, t) {
                continue;
            }
            let key = (site - class, ed(r.origin, from));
            if best.map_or(true, |x| key.0 < x.0 .0 || key.0 == x.0 .0 && key.1 < x.0 .1) {
                best = Some((key, k));
            }
        }
        best.map(|x| x.1)
    }

    fn pker(&mut self, i: usize, b: &mut ScBot, collector: bool) {
        let food = self.food_count(i);
        let wanted = if collector { 5 } else { 2 };
        let late = self.sg().ticks_left < 6 * TPM;
        let mut kit = self.kit(b);
        if !collector {
            kit.truncate(if b.style == MAGIC { 3 } else { 2 });
        }
        let missing: Vec<usize> = kit.iter().copied().filter(|&k| self.needs(i, k)).collect();
        if (!missing.is_empty() || food < wanted) && !late && !(self.has_weapon(i) && food > 0 && self.t.next_double() < b.aggression * 0.3) {
            if self.take_from_tables(i, b, &missing, food < wanted) {
                return;
            }
            let kind = missing.iter().copied().find(|&k| self.usable(i, k) > 0).or_else(|| (food < wanted && self.usable(i, FOOD) > 0).then_some(FOOD));
            if let Some(k) = kind {
                if self.process(i, b, k) {
                    return;
                }
            }
            if self.sclay(i) > 0 {
                return self.deposit_all(i, b);
            }
            let max = self.makes(i, missing.first().copied().unwrap_or(FOOD));
            return self.gather_at(i, b, max);
        }
        // loot: clay dropped where someone fell, food or kit of its own style; not the bases'
        let full_kit = self.kit(b);
        let me = self.sc_at(i);
        let mut loot: Option<(f64, Gi)> = None;
        for k in self.grounds(i) {
            let it = self.sg().items[k];
            let Some((kind, _)) = kind_of(it.id) else { continue };
            if !(full_kit.contains(&kind) || matches!(kind, CLAY | FOOD | POTION)) || ed((it.x, it.y), me) > 6.0 || self.sg().team_at((it.x, it.y)).is_some() {
                continue;
            }
            let d = ed((it.x, it.y), me);
            if loot.map_or(true, |x| d < x.0) {
                loot = Some((d, it));
            }
        }
        if let (Some((_, it)), true) = (loot, self.p[i].free_slots() > 0) {
            b.task = Task::Other;
            b.job = Some(Job::PickUp(it.id, it.x, it.y));
            self.walk(i, (it.x, it.y));
            return;
        }
        if self.carries_loot(i) && (self.p[i].free_slots() < 3 || self.sclay(i) >= 6 || self.last_minutes()) {
            return self.deposit_all(i, b);
        }
        if self.p[i].hp < self.p[i].fixed[HP] / 3 && food == 0 {
            return self.go_home(i, b);
        }
        let target = if self.has_weapon(i) { self.pick_target(i, b, (10.0 + b.aggression * 12.0).floor()) } else { None };
        if let Some(o) = target {
            return self.engage(i, b, o);
        }
        self.roam(i, b, true);
    }

    /// Steals from the other team's gatherers out in the field, and carries the takings home.
    fn pocket(&mut self, i: usize, b: &mut ScBot) {
        let (t, n, me) = (self.tm(i), self.sg().n, self.sc_at(i));
        if self.food_count(i) < 2 && self.sclay(i) > 0 && self.sg().ticks_left > 4 * TPM && self.process(i, b, FOOD) {
            return;
        }
        if self.carries_loot(i) && (self.p[i].free_slots() < 4 || self.sc_carried_items(i) >= 10 || self.last_minutes()) {
            return self.deposit_all(i, b);
        }
        let thieving = self.level(i, S_THIEVING);
        let mut mark: Option<(f64, usize)> = None;
        for o in 0..n {
            if team(n, o) == t || !self.alive_in(o) || self.sg().team_at(self.sc_at(o)).is_some() || self.sg().in_fog(self.sc_at(o)) || ed(self.sc_at(o), me) > 18.0
                || self.level(o, S_THIEVING) > thieving + 20 || self.p[o].victim || self.odds(i, o) <= 0.5 {
                continue;
            }
            let v = ed(self.sc_at(o), me) - if self.p[o].current == 3 || self.p[o].current == 5 { 6.0 } else { 0.0 };
            if mark.map_or(true, |x| v < x.0) {
                mark = Some((v, o));
            }
        }
        if let Some((_, o)) = mark {
            if !self.in_combat(i) && self.p[i].free_slots() > 0 {
                b.task = Task::Other;
                b.job = Some(Job::Pickpocket(o));
                let to = self.sc_at(o);
                self.walk(i, to);
                let extra = self.t.range(1, 3);
                self.acted(b, extra);
                return;
            }
        }
        if self.food_count(i) < 2 && self.sclay(i) == 0 && self.sg().ticks_left > 4 * TPM {
            let max = self.makes(i, FOOD);
            return self.gather_at(i, b, max);
        }
        self.roam(i, b, false);
    }

    /// The inventory's item count (Container.itemCount: its stacks' and items' slots).
    fn sc_carried_items(&self, i: usize) -> i32 {
        self.p[i].inv.iter().filter(|s| s.n > 0).count() as i32
    }

    /// Heads for where the clay is good and the other team gathers, a new spot each time it gets there.
    fn roam(&mut self, i: usize, b: &mut ScBot, hunting: bool) {
        let (t, me, n) = (self.tm(i), self.sc_at(i), self.sg().n);
        if b.roam.map_or(true, |r| cheb(me, r) <= 4) {
            let enemy_base = self.home(1 - t);
            let mut spots: Vec<(f64, (i32, i32))> = Vec::new();
            for d in self.sg().deps.clone() {
                if d.stock <= 0 || d.class < 2 || self.enemy_ringed(i, (d.x, d.y)) {
                    continue;
                }
                let near = (0..n).filter(|&o| team(n, o) != t && self.sc_in(o) && ed(self.sc_at(o), (d.x, d.y)) <= 10.0).count() as f64;
                let v = d.class as f64 * 10.0 + near * 15.0 - ed((d.x, d.y), enemy_base) * if hunting { 0.15 } else { 0.05 } + 25.0 * self.t.next_double();
                spots.push((v, (d.x, d.y)));
            }
            spots.sort_by(|a, c| c.0.total_cmp(&a.0));
            spots.truncate(6);
            let side = self.sg().size as i32 * 8;
            let mut to = if spots.is_empty() { (self.t.next_int(side), self.t.next_int(side)) } else { spots[self.t.next_int(spots.len() as i32) as usize].1 };
            if hunting && self.t.next_int(5) == 0 {
                let s = if t == 0 { -9 } else { 9 };
                to = (enemy_base.0 + s, enemy_base.1 + s);
            }
            b.roam = Some(to);
        }
        b.task = Task::Other;
        let to = b.roam.unwrap();
        if !self.cross(i, b, to) {
            self.walk(i, to);
        }
    }

    // ---- the gathering cycle ----

    fn kind_for(&mut self, i: usize, b: &mut ScBot, tools_too: bool) -> Option<usize> {
        match b.role {
            SUPPLIER if tools_too => self.lacking(i),
            BARRIER_ROLE => Some(BARRIER),
            _ => Some(self.produce_kind(i, b)),
        }
    }

    /// Gather a haul, make its own kit once it is time, shape what the role makes, carry it home, deposit.
    fn cycle(&mut self, i: usize, b: &mut ScBot, tools_too: bool) {
        let t = self.tm(i);
        if self.arm_now(i, b) {
            let w = self.kit(b)[0];
            if self.process(i, b, w) {
                return;
            }
        }
        if b.shaped && self.sclay(i) == 0 {
            if self.carries_depositable(i, tools_too) {
                return if tools_too { self.deposit_each(i, b) } else { self.deposit_all(i, b) };
            }
            b.shaped = false;
        }
        let haul = self.haul(b);
        let clay = self.sclay(i);
        let done = clay >= haul || self.p[i].free_slots() == 0 || ((self.last_minutes() || self.robbed(i, b)) && clay > 0);
        if done {
            if !self.last_minutes() && self.gear_up(i, b) {
                return;
            }
            let k = self.kind_for(i, b, tools_too);
            if let Some(k) = k {
                if !self.last_minutes() && self.process(i, b, k) {
                    if k != BARRIER {
                        b.shaped = true;
                    }
                    return;
                }
            }
            if self.sclay(i) > 0 && !self.last_minutes() {
                if let Some(any) = PRODUCE.iter().copied().find(|&k| self.usable(i, k) > 0) {
                    if self.t.next_int(3) > 0 && self.process(i, b, any) {
                        b.shaped = true;
                        return;
                    }
                }
            }
            return if tools_too { self.deposit_each(i, b) } else { self.deposit_all(i, b) };
        }
        if self.carries_depositable(i, tools_too) && self.sclay(i) == 0 && self.sg().team_at(self.sc_at(i)) == Some(t) {
            return self.deposit_all(i, b);
        }
        let weapon = self.kit(b)[0];
        if self.gearing(b) && self.needs(i, weapon) {
            if self.sg().team_at(self.sc_at(i)) == Some(t) && self.take_from_tables(i, b, &[weapon], false) {
                return;
            }
            let max = self.makes(i, weapon);
            return self.gather_at(i, b, max);
        }
        self.gather_at(i, b, 5);
    }

    fn gear_up(&mut self, i: usize, b: &mut ScBot) -> bool {
        if !self.gearing(b) {
            return false;
        }
        let kit = self.kit(b);
        let kind = kit.iter().copied().find(|&k| self.needs(i, k) && self.usable(i, k) > 0)
            .or_else(|| (self.food_count(i) < 3 && self.usable(i, FOOD) > 0).then_some(FOOD));
        match kind {
            Some(k) => self.process(i, b, k),
            None => false,
        }
    }

    /// The clay class it can take from deposit d, or 0 when its level is short.
    fn class_for(&self, i: usize, d: &Dep) -> i32 {
        if d.plot == 4 { 1 } else if self.level(i, PLOT_SKILL[d.plot]) >= level_for(d.class) { d.class } else { 0 }
    }

    /// The deposits its scripted teammates are working, with how many on each.
    fn claims(&self, i: usize) -> Vec<(usize, i32)> {
        let (g, t) = (self.sg(), self.tm(i));
        let mut out: Vec<(usize, i32)> = Vec::new();
        for (j, b) in g.bots.iter().enumerate() {
            let Some(d) = b.as_ref().and_then(|b| b.plot) else { continue };
            if j == i || team(g.n, j) != t {
                continue;
            }
            match out.iter_mut().find(|x| x.0 == d) {
                Some(x) => x.1 += 1,
                None => out.push((d, 1)),
            }
        }
        out
    }

    /// ScBrains.gather: the deposit it likes best (class, a tool to hand, few teammates on it, enemies by its boldness),
    /// kept until the haul is done or the deposit spent.
    fn gather_at(&mut self, i: usize, b: &mut ScBot, max_class: i32) {
        let keep = b.plot.filter(|&d| { let dep = self.sg().deps[d]; dep.stock > 0 && !self.enemy_ringed(i, (dep.x, dep.y)) && (1..=max_class).contains(&self.class_for(i, &dep)) });
        let plot = match keep {
            Some(d) => Some(d),
            None => {
                let claimed = self.claims(i);
                let (t, n, me) = (self.tm(i), self.sg().n, self.sc_at(i));
                let mut best: Option<(f64, usize)> = None;
                for (k, d) in self.sg().deps.clone().into_iter().enumerate() {
                    if d.stock <= 0 || self.enemy_ringed(i, (d.x, d.y)) {
                        continue;
                    }
                    let class = self.class_for(i, &d);
                    if class == 0 || class > max_class {
                        continue;
                    }
                    let tool = if d.plot == 4 { 1 } else { self.tool_class(i, PLOT_TOOLS[d.plot]) };
                    let enemies = (0..n).filter(|&o| team(n, o) != t && self.sc_in(o) && ed(self.sc_at(o), (d.x, d.y)) <= 6.0).count() as f64;
                    let mine = claimed.iter().find(|x| x.0 == k).map_or(0, |x| x.1) as f64;
                    let v = (class as f64).powf(1.6) * 12.0 * if tool == 0 && class > 1 { 0.4 } else { 1.0 } - ed((d.x, d.y), me) * 0.35 - mine * 18.0
                        + enemies * if b.aggression > 0.5 { 6.0 } else { -12.0 } + 14.0 * self.t.next_double();
                    if best.map_or(true, |x| v > x.0) {
                        best = Some((v, k));
                    }
                }
                b.plot = best.map(|x| x.1);
                b.plot
            }
        };
        let Some(d) = plot else { return self.go_home(i, b) };
        b.task = Task::Gathering;
        let dep = self.sg().deps[d];
        self.go(i, b, (dep.x, dep.y), Job::Gather(d));
    }

    /// Shapes one clay into `kind` at the nearest kiln no enemy ring holds; false if it can't.
    fn process(&mut self, i: usize, b: &mut ScBot, kind: usize) -> bool {
        if self.usable(i, kind) == 0 {
            return false;
        }
        let me = self.sc_at(i);
        let mut best: Option<(f64, usize)> = None;
        for (k, s) in self.sg().kilns.iter().enumerate() {
            if self.enemy_ringed(i, (s.x, s.y)) {
                continue;
            }
            let d = ed((s.x, s.y), me);
            if best.map_or(true, |x| d < x.0) {
                best = Some((d, k));
            }
        }
        let Some((d, k)) = best else { return false };
        b.task = Task::Other;
        if d <= 2.0 {
            self.make(i, kind);
        } else {
            let s = self.sg().kilns[k];
            self.go(i, b, (s.x, s.y), Job::Make(k, kind));
        }
        true
    }

    fn deposit_all(&mut self, i: usize, b: &mut ScBot) {
        let s = self.sg().tables[self.tm(i)];
        b.task = Task::Other;
        b.table_tries = 0;
        b.plot = None;
        self.go(i, b, (s.x, s.y), Job::Deposit);
    }

    /// A supplier hands each tool over by using it on the table.
    fn deposit_each(&mut self, i: usize, b: &mut ScBot) {
        let tool = self.p[i].inv.iter().find(|s| s.n > 0 && kind_of(s.id).is_some_and(|k| GATHER_TOOLS.contains(&k.0))).map(|s| s.id);
        let Some(id) = tool else { return self.deposit_all(i, b) };
        let s = self.sg().tables[self.tm(i)];
        b.task = Task::Other;
        self.go(i, b, (s.x, s.y), Job::DepositOne(id));
    }

    fn take_from_tables(&mut self, i: usize, b: &mut ScBot, missing: &[usize], want_food: bool) -> bool {
        let t = self.tm(i);
        let mut wanted = missing.to_vec();
        if want_food {
            wanted.push(FOOD);
        }
        for k in wanted {
            let mut best: Option<(i32, i32)> = None;
            for &(id, n) in &self.sg().stores[t] {
                if let Some((kind, c)) = kind_of(id) {
                    if kind == k && n > 0 && best.map_or(true, |x| c > x.0) {
                        best = Some((c, id));
                    }
                }
            }
            let Some((_, id)) = best else { continue };
            let Some(tk) = TABLE_KINDS.iter().position(|ks| ks.contains(&k)) else { continue };
            let Some(s) = self.sg().takes[t][tk] else { continue };
            b.table_tries += 1;
            if b.table_tries > 12 {
                if b.table_tries > 150 {
                    b.table_tries = 0;
                }
                return false;
            }
            b.task = Task::Other;
            let n = if KINDS[k].stack { 60 } else { 1 };
            self.go(i, b, (s.x, s.y), Job::Take(tk, id, n));
            return true;
        }
        false
    }

    /// What the team's tables lack most, for a supplier: a tool of each kind, then fighting kit of every style, then food.
    fn lacking(&self, i: usize) -> Option<usize> {
        const ORDER_KINDS: [usize; 18] = [PICKAXE, HATCHET, HARPOON, NET, SCIMITAR, PLATEBODY, PLATELEGS, HELM, FOOD, FOOD, BOW, ARROWS, STAFF, ELEMENTAL, CATALYTIC,
            LEATHER_BODY, ROBE_TOP, POTION];
        let store = &self.sg().stores[self.tm(i)];
        let has = |k: usize| store.iter().filter(|x| kind_of(x.0).is_some_and(|y| y.0 == k)).count();
        let mut best: Option<(usize, usize)> = None;
        for k in ORDER_KINDS {
            if self.usable(i, k) == 0 {
                continue;
            }
            let h = has(k);
            if best.map_or(true, |x| h < x.0) {
                best = Some((h, k));
            }
        }
        best.map(|x| x.1)
    }

    // ---- fighting (ScCombat) ----

    /// ScCombat.power: combat level, scaled by clay gear and hitpoints left.
    fn power(&self, o: usize) -> f64 {
        let p = &self.p[o];
        let cb = crate::bounty::combat_level(&p.fixed) as f64;
        let mut gear = 0;
        for s in p.equip.iter().filter(|s| s.n > 0) {
            if let Some((k, c)) = kind_of(s.id) {
                gear += if WEAPONS.contains(&k) { 2 * c } else if ARMOUR.contains(&k) { c } else { 0 };
            }
        }
        let hp = p.hp as f64 / p.fixed[HP].max(1) as f64;
        cb * (0.6 + gear.min(25) as f64 / 25.0 * 0.8) * (0.35 + 0.65 * hp)
    }

    /// ScCombat.odds: our strength about us over theirs about the foe, everyone in the open within eight tiles.
    fn odds(&self, i: usize, foe: usize) -> f64 {
        let (n, t, me) = (self.sg().n, self.tm(i), self.sc_at(i));
        let food = self.food_count(i).min(5);
        let mut ours = self.power(i) * (1.0 + 0.05 * food as f64);
        let mut theirs = 0.0;
        for o in 0..n {
            if !self.alive_in(o) || self.sg().team_at(self.sc_at(o)).is_some() {
                continue;
            }
            if team(n, o) == t {
                if o != i && ed(self.sc_at(o), me) <= 8.0 {
                    ours += self.power(o);
                }
            } else if o == foe || ed(self.sc_at(o), self.sc_at(foe)) <= 8.0 {
                theirs += self.power(o);
            }
        }
        ours / f64::max(theirs, 1.0)
    }

    /// ScCombat.attackers: the enemies who hit it lately (its impact log) and anyone swinging at it now.
    fn attackers(&self, i: usize, b: &mut ScBot) -> Vec<usize> {
        let (n, t, me, now) = (self.sg().n, self.tm(i), self.sc_at(i), self.now());
        for o in 0..n {
            let total = self.sg().log[i][o];
            if total > b.hits_seen[o] {
                b.hits_seen[o] = total;
                b.hit_by[o] = now;
            }
        }
        (0..n).filter(|&o| team(n, o) != t && self.alive_in(o) && self.sg().team_at(self.sc_at(o)).is_none() && ed(self.sc_at(o), me) <= 15.0
            && (b.hit_by[o] >= now - HIT_MEMORY || (self.p[o].victim && self.target(o) == i))).collect()
    }

    fn shunned(&self, b: &ScBot, o: usize) -> bool {
        b.shun.is_some_and(|(f, until)| f == o && self.now() < until)
    }

    /// ScCombat.respond: a bot under attack or in a fight fights or runs, and does nothing else.
    fn respond(&mut self, i: usize, b: &mut ScBot) -> bool {
        let (t, me, now) = (self.tm(i), self.sc_at(i), self.now());
        if let Some(until) = b.flee_until {
            if now < until && self.sg().team_at(me) != Some(t) {
                self.run_home(i, b);
                return true;
            }
            b.flee_until = None;
        }
        if self.sg().team_at(me).is_some() {
            self.bot_pray(i, b, None);
            return false;
        }
        let hitters = self.attackers(i, b);
        let nearest = hitters.iter().copied().min_by(|&a, &c| ed(self.sc_at(a), me).total_cmp(&ed(self.sc_at(c), me)));
        self.bot_pray(i, b, nearest);
        let current = if self.p[i].victim { Some(self.target(i)) } else { b.target };
        let target = current.filter(|&o| o < self.sg().n && self.alive_in(o) && team(self.sg().n, o) != t && self.sg().team_at(self.sc_at(o)).is_none()
            && ed(self.sc_at(o), me) <= 16.0 && !self.shunned(b, o));
        if target.is_none() {
            b.target = None;
        }
        let Some(foe) = target.or_else(|| hitters.iter().copied().filter(|&o| !self.shunned(b, o)).min_by(|&a, &c| ed(self.sc_at(a), me).total_cmp(&ed(self.sc_at(c), me))))
        else { return false };
        let odds = self.odds(i, foe);
        let food = self.food_count(i);
        let hp = self.p[i].hp as f64 / self.p[i].fixed[HP] as f64;
        let losing = odds < 0.55 || (hp < 0.5 && odds < 0.9) || (hp < EAT_AT[b.competence as usize] && food == 0);
        let timid = matches!(b.role, SKILLER | SUPPLIER | PICKPOCKET) && target.is_none() && odds < 1.2;
        let unarmed = !self.has_weapon(i);
        if unarmed && target.is_some() && hitters.is_empty() {
            b.target = None;
            self.p[i].stop_combat(now);
            return false;
        }
        if !hitters.is_empty() && (losing || timid || unarmed) {
            self.flee(i, b);
            return true;
        }
        if target.is_none() && odds < 0.75 {
            self.flee(i, b);
            return true;
        }
        self.engage(i, b, foe);
        true
    }

    fn flee(&mut self, i: usize, b: &mut ScBot) {
        let now = self.now();
        b.flee_until = Some(now + self.t.range(15, 35));
        b.target = None;
        self.p[i].stop_combat(now);
        self.p[i].run = true;
        if self.t.next_int(5) == 0 {
            self.t.next_int(6); // a word as it goes ("run", "nope", ...)
        }
        self.run_home(i, b);
    }

    fn run_home(&mut self, i: usize, b: &mut ScBot) {
        b.task = Task::Other;
        if self.p[i].qlen > 0 && !self.at_own_field(i) {
            return;
        }
        self.go_home(i, b);
    }

    /// ScCombat.stale: on a foe it has not hurt for STALE ticks (behind a barrier, in the fog): left alone for SHUN.
    fn stale(&mut self, b: &mut ScBot, o: usize) -> bool {
        let (hp, now) = (self.p[o].hp, self.now());
        match b.progress {
            Some((f, seen, _)) if f == o && hp >= seen => {}
            _ => {
                b.progress = Some((o, hp, now));
                return false;
            }
        }
        if now - b.progress.unwrap().2 < STALE {
            return false;
        }
        b.progress = None;
        b.shun = Some((o, now + SHUN));
        true
    }

    /// ScCombat.engage and Pvp.engage: the foe called for the team; a mage casts the first spell its runes allow, anyone
    /// else attacks.
    fn engage(&mut self, i: usize, b: &mut ScBot, o: usize) {
        let now = self.now();
        if self.stale(b, o) {
            b.target = None;
            self.p[i].stop_combat(now);
            return;
        }
        b.target = Some(o);
        let t = self.tm(i);
        gm(self).calls[t] = Some((o as u8, now));
        self.p[i].run = true;
        self.refocus_sc(i, o);
        if !self.sc_attackable(i, o) {
            return;
        }
        if b.style == MAGIC {
            if let Some(j) = self.castable_k(i) {
                self.packets.push(Packet::Cast(i as u8, (CASTS + j) as u8));
                return;
            }
        }
        if !(self.p[i].attacking() && self.target(i) == o) {
            self.attack(i);
        }
    }

    /// ScCombat.called: the enemy a teammate is fighting, called in the last twenty ticks, still in the open and near.
    fn called(&self, i: usize, range: f64) -> Option<usize> {
        let (o, at) = self.sg().calls[self.tm(i)]?;
        let o = o as usize;
        if self.now() - at > 20 || !self.alive_in(o) || self.sg().team_at(self.sc_at(o)).is_some() {
            return None;
        }
        (ed(self.sc_at(o), self.sc_at(i)) <= range).then_some(o)
    }

    /// ScCombat.pickTarget: the called target if near, else the enemy in the open it most fancies, if the odds say yes.
    fn pick_target(&self, i: usize, b: &ScBot, range: f64) -> Option<usize> {
        if let Some(o) = self.called(i, range + 6.0) {
            if !self.shunned(b, o) && self.odds(i, o) >= 0.7 {
                return Some(o);
            }
        }
        let (n, t, me) = (self.sg().n, self.tm(i), self.sc_at(i));
        let mut best: Option<(f64, usize)> = None;
        for o in 0..n {
            if team(n, o) == t || !self.alive_in(o) || self.sg().team_at(self.sc_at(o)).is_some() || self.sg().in_fog(self.sc_at(o)) || ed(self.sc_at(o), me) > range || self.shunned(b, o) {
                continue;
            }
            let odds = self.odds(i, o);
            let d = ed(self.sc_at(o), me);
            if !(odds >= 1.25 - 0.5 * b.aggression || d <= 2.0 && odds >= 1.0) {
                continue;
            }
            let v = odds * 10.0 - d + if self.p[o].free_slots() < 24 { 5.0 } else { 0.0 };
            if best.map_or(true, |x| v > x.0) {
                best = Some((v, o));
            }
        }
        best.map(|x| x.1)
    }

    /// Pvp.pray: protection against the threat's style after its competence's noticing delay; the skilled keep their own
    /// style's boost up; everything off with no threat.
    fn bot_pray(&mut self, i: usize, b: &mut ScBot, threat: Option<usize>) {
        let c = b.competence as usize;
        let prays = match (threat, b.prays) {
            (None, _) => false,
            (Some(_), Some(p)) => p,
            (Some(_), None) => { let p = self.t.next_int(100) < PRAYS[c]; b.prays = Some(p); p }
        };
        if threat.is_none() || !prays || self.p[i].prayer_points <= 0.0 {
            if std::mem::take(&mut b.praying) {
                self.p[i].nprayers = 0;
                self.p[i].prayed();
            }
            b.seen = -1;
            return;
        }
        let o = threat.unwrap();
        b.praying = true;
        let q = &self.p[o];
        let style = if q.attacking() { q.cstyle as i8 } else { q.wstyle as i8 };
        if b.seen != style {
            b.seen = style;
            let (lo, hi) = NOTICE[c];
            b.pray_at = self.now() + self.t.range(lo, hi + 1);
        }
        if self.now() < b.pray_at {
            return;
        }
        let p = &mut self.p[i];
        let level = p.fixed[PRAY];
        let mut want: Vec<u8> = Vec::new();
        let protect = PROTECT[style.clamp(0, 2) as usize];
        if level >= data().prayers[protect as usize].level {
            want.push(protect);
        }
        if c >= 2 {
            let boosts: &[u8] = match b.style { RANGED => &[P_EAGLE_EYE], MAGIC => &[P_MYSTIC_MIGHT], _ => &[P_ULTIMATE_STRENGTH, P_INCREDIBLE_REFLEXES] };
            want.extend(boosts.iter().copied().filter(|&pr| level >= data().prayers[pr as usize].level));
        }
        for pr in PROTECT {
            if !want.contains(&pr) && p.praying(pr) {
                p.toggle(pr);
            }
        }
        for pr in want {
            if !p.praying(pr) {
                p.toggle(pr);
            }
        }
    }
}
