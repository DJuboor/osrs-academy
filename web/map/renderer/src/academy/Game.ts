// academy: what a replay's game says of itself, for the map's game window (GameWindow) and for whom the map selects as a
// replay opens: its teams, who is down, and each game's own few numbers at a tick (score, players, kills, flags, charges),
// read from what the replay keeps (places, hitpoints, kits, its score). A number worked out from the fight is shown only
// where it ends on the result the replay was recorded with; one a replay cannot give is left out. Kept apart from the
// renderer, so its tests run recorded replays without one. The words and colours are the client's own overlays' (Castle
// Wars 58 and 59, Clan Wars 265, the Fight Pits 373, Fist of Guthix 730).
import type { Entity } from "./Entity";
import type { Frame, Kit, ReplayBody } from "./Replay";

/** A team: its name (its bot's), its colour, its seats, and its place in the game's own order (Saradomin's and blue 0,
 *  Zamorak's and red 1), which its score is kept by. */
export type Team = { name: string; colour: string; seats: string[]; at: number };
/** A cell of the window: its text and colour, an item's icon before it, who it names, what it says at length. */
export type Cell = { text: string; colour?: string; icon?: number; who?: string; title?: string };
/** The window at a tick: the game, a line beside its name (the time left, the round), a column a side, and its rows; with
 *  no sides, a row a fighter. */
export type Sheet = {
    title: string;
    head?: string;
    sides: { name: string; colour: string }[];
    rows: { label: string; who?: string; cells: Cell[] }[];
};

/** A team game's two teams as the game colours them: Saradomin's blue and Zamorak's red (Castle Wars), Stealing Creation's
 *  blue and red; Clan Wars' two clans the same. */
export const TEAM_COLOURS = ["#5aa8f2", "#f2555a"];
/** Each boss task's boss and the NPCs that fight with it (its bodyguards, its healers, its marauders), by name. */
export const BOSSES: Record<string, RegExp> = {
    graardor: /^(General Graardor|Sergeant (Strongstack|Steelwill|Grimspike))$/,
    zilyana: /^(Commander Zilyana|Starlight|Bree|Growler)$/,
    corp: /^(Corporeal Beast|Dark energy core)$/,
    "kalphite-king": /^(Kalphite King|Exiled kalphite marauder)$/,
    "rise-of-the-six": /the (Blighted|Infested|Tainted|Defiled|Corrupted|Wretched)$/,
    jad: /^(TzTok-Jad|Yt-HurKot)$/,
    zuk: /^(TzKal-Zuk|Jal-)/,
};
/** The Bench's team games: each side's seats one team (rs_rl.confirm.sides), the bot's the first. */
const TEAM_TASKS = ["castle-wars", "stealing-creation", "clan-wars"];
/** The boss a whole team fights, alone: its name. */
const TEAM_BOSS: Record<string, RegExp> = { corp: /^Corporeal Beast$/, "kalphite-king": /^Kalphite King$/ };
const TITLES: Record<string, string> = {
    "castle-wars": "Castle Wars",
    "stealing-creation": "Stealing Creation",
    "clan-wars": "Clan Wars",
    "fist-of-guthix": "Fist of Guthix",
    "fight-pit": "Fight Pit",
    corp: "Corporeal Beast",
    "kalphite-king": "Kalphite King",
    "rise-of-the-six": "Rise of the Six",
};
/** The games a fighter that falls is out of: a knock-out war's, a round's of the pit. */
const KNOCKOUT = ["clan-wars", "fight-pit"];
/** The bosses fought in a room of the team's own, which one who falls is sent out of till it may come back, and everyone
 *  for a tick between two kills; tiles past which a seat is out of it. */
const ROOMS = ["kalphite-king", "rise-of-the-six"];
const ROOM = 96;

const GREEN = "#00ff00";
const RED = "#ff0000";
const YELLOW = "#ffff00";
const ITEM = 0x8000; // a look's part that is a worn item (platform/live/Feed.look)
const CAPE = 1; // a look's parts by equipment slot
const WEAPON = 3;
/** The capes a game puts on its sides, blue's then red's (CastleWarsTeam.cloak; StealingCreation's). */
const CAPES = [
    [4041, 4042],
    [14387, 14389],
];
/** Castle Wars' standards, carried: Saradomin's and Zamorak's (the flag a player holds as its weapon). */
const FLAGS = [4037, 4039];
const CLAY = 14182; // class 1's, a class every 2 after it
const FLAG_TEAMS = ["Saradomin", "Zamorak"];
/** The animation a player falls with, and the ticks from it to waking again (DeathTask). */
const FALL_ANIM = 9055;
const WAKE = 4;
/** Ticks: a seat down longer than this stays dead, and the view leaves it once its fall has played or it is sent out. */
const STAYS_DEAD = 10;
/** The frames a recording keeps after its game's end (LeagueReplays.FALL). */
const FALL = 6;
const TICKS_A_MINUTE = 100;

/** Whether ([x], [y]) is in a Castle Wars castle (its side's: CastleWarsTeam.castle, on every plane), under the ground or on
 *  the field; undefined out of the arena (CastleWarsGameArea). */
export function castlePlace(x: number, y: number): 0 | 1 | "under" | "field" | undefined {
    if (x < 2368 || x > 2431) return undefined;
    if (y >= 9472 && y <= 9535) return "under";
    if (y < 3072 || y > 3135) return undefined;
    if (x >= 2414 && y <= 3089) return 0;
    if (x <= 2385 && y >= 3118) return 1;
    return "field";
}

const part = (e: Entity | null | undefined, slot: number): number => (e?.look?.parts?.[slot] ?? 0) - ITEM;
/** The side a player's cape puts it on: 0 blue's, 1 red's, -1 none. */
const capeSide = (e: Entity | null | undefined): number => {
    for (const pair of CAPES) if (pair.includes(part(e, CAPE))) return pair.indexOf(part(e, CAPE));
    return -1;
};
const sideName = (label?: string) => (label ?? "").replace(/ \d+$/, "");

/** A team game's teams: each side's seats (a seat named for its side's bot, numbered), the bot's side first; where both
 *  sides are one bot, by the sides' capes, else every other seat. */
export function teamsOf(d: ReplayBody, seats: string[]): Team[] {
    if (!TEAM_TASKS.includes(d.task ?? "") || !d.labels) return [];
    const first = new Map((d.frames[0]?.e ?? []).filter((e): e is Entity => !!e).map((e) => [e.n, e]));
    const cape = (n: string) => capeSide(first.get(n));
    const mirror = new Set(seats.map((n) => sideName(d.labels![n]))).size < 2;
    const out = new Map<string, Team>();
    for (const n of seats) {
        const name = sideName(d.labels[n]);
        const key = mirror ? String(cape(n) >= 0 ? cape(n) : (d.seats ?? seats).indexOf(n) % 2) : name;
        if (!out.has(key)) {
            const at = cape(n) >= 0 ? cape(n) : out.size;
            out.set(key, { name, colour: TEAM_COLOURS[at] ?? "#ffffff", seats: [], at });
        }
        out.get(key)!.seats.push(n);
    }
    return out.size > 1 ? [...out.values()] : [];
}

/** A bot's name without what tells its versions apart: "claude-opus-5-5@max" and its character "opus_5_5" alike. */
const plain = (s?: string | null) =>
    String(s ?? "")
        .toLowerCase()
        .replace(/ v\d+$/, "")
        .replace(/@.*$/, "")
        .replace(/^claude[-_ ]/, "")
        .replace(/[^a-z0-9]+/g, "_");

/** The seats of the side a replay showcases, its first seat first: a Bench run's side a (the entrant on the board), a
 *  ladder match's winner, or the [bot] whose page it was opened from. */
export function showcased(d: ReplayBody, seats: string[], teams: Team[], bot?: string): string[] {
    const a = d.league?.a;
    if (teams.length) return (teams.find((t) => t.name === a) ?? teams[0]).seats;
    if (d.labels) {
        const mine = seats.filter((n) => sideName(d.labels![n]) === a);
        // a score task's seats are all the bot's; a match's or a round's, one a side
        return d.league?.b ? (mine.length ? mine : seats).slice(0, 1) : mine.length ? mine : seats;
    }
    const { b, winner } = d.league ?? {};
    const want = [a, b].find((x) => x && bot && plain(x) === plain(bot)) ?? winner;
    // a match names its two characters; which plays which entrant: the winner's is said, else by name, else the one left
    const other = (n?: string | null) => seats.find((s) => s !== n);
    let who: string | undefined;
    if (want && winner && d.winner) who = want === winner ? d.winner : other(d.winner);
    else if (want) {
        const rival = want === a ? b : a;
        who = seats.find((s) => plain(s) === plain(want)) ?? other(seats.find((s) => plain(s) === plain(rival)));
    }
    return [who && seats.includes(who) ? who : seats[0]].filter(Boolean);
}

type Down = { from: number; to: number };

/** A replay's game: who fell when, and its numbers at any tick. */
export class Game {
    readonly task: string;
    /** Each seat's times down: from its fall to its waking (Infinity where it stays out). */
    private downs = new Map<string, Down[]>();
    /** The tick the game ended on, where the replay shows it: its players sent out of the arena. */
    readonly end?: number;
    private at: Map<string, Entity>[] = [];
    private scores: [number, number[]][] = [];
    private flags: [number, Record<string, { state: string; by?: string }>][] = [];
    private kills?: number[]; // a team's boss kills, the ticks they fell on, where they come to the recorded score
    private charges?: Map<string, number[]>; // Fist of Guthix: each seat's stone, tick by tick
    private rounds: { from: number; hunted: string }[] = [];
    private fellAgree = true;

    constructor(
        readonly body: ReplayBody,
        readonly seats: string[],
        readonly teams: Team[],
        private readonly kitAt: (Kit | null)[][],
    ) {
        this.task = body.task ?? "";
        const frames = body.frames;
        const mine = new Set(seats);
        for (const f of frames) this.at.push(new Map(f.e.filter((e): e is Entity => !!e && mine.has(e.n)).map((e) => [e.n, e])));
        for (const n of seats) this.downs.set(n, this.fallsOf(n));
        frames.forEach((f, i) => {
            if (f.s) this.scores.push([i, Object.values(f.s)]);
            if (f.f) this.flags.push([i, f.f]);
        });
        this.end = this.endOf();
        if (this.task === "fist-of-guthix") this.stones();
        if (TEAM_BOSS[this.task] || this.task === "rise-of-the-six") {
            const kills = this.bossKills(frames);
            // the result counts each kill and the share dealt of the one standing
            if (body.league?.score != null && Math.floor(body.league.score) === kills.length) this.kills = kills;
        }
        // the fallen against the result: a war's kills and its fighters standing, a round's places
        const last = frames.length - 1;
        if (this.task === "clan-wars")
            this.fellAgree = teams.every((t) => {
                const r = this.info(t.seats[0]);
                if (!r?.kills) return true;
                return r.kills[0] === this.killsOf(t, last) && r.standing?.[0] === t.seats.length - this.fallen(t.seats, last);
            });
        if (this.task === "fight-pit") this.fellAgree = seats.every((n) => (this.info(n)?.place ?? this.beaten(n)) === this.beaten(n));
    }

    /** A seat's last word from the engine, where the replay was recorded with it by name. */
    private info(n: string): Record<string, any> | undefined {
        const x = this.body.info?.[(this.body.seats ?? []).indexOf(n)];
        return x && !Array.isArray(x) ? x : undefined;
    }

    // ---- who is down ----

    private fallsOf(n: string): Down[] {
        const out: Down[] = [];
        if (ROOMS.includes(this.task)) {
            this.at.forEach((m, i) => {
                const up = (m.get(n)?.hp ?? 1) > 0 && !this.outside(n, i);
                const d = out[out.length - 1];
                if (up && d?.to === Infinity) d.to = i;
                else if (!up && d?.to !== Infinity) out.push({ from: i, to: Infinity });
            });
            return out.filter((d) => d.to - d.from > 1 || !this.outside(n, d.from));
        }
        const knockout = KNOCKOUT.includes(this.task);
        let was = 1;
        this.at.forEach((m, i) => {
            const e = m.get(n);
            if (!e) return;
            const hp = e.hp ?? 1;
            const d = out[out.length - 1];
            // a hitpoint healed as it lies there does not raise it: the fall's own animation says it fell
            if (((hp <= 0 && was > 0) || e.anim === FALL_ANIM) && (!d || i > d.from + WAKE)) out.push({ from: i, to: Infinity });
            else if (d && d.to === Infinity && !knockout && hp > 0 && i >= d.from + WAKE) d.to = i;
            was = hp;
        });
        return knockout ? out.slice(0, 1) : out;
    }

    /** Whether a seat stands out of its boss's room. */
    private outside(n: string, i: number): boolean {
        const home = this.at[0]?.get(this.seats[0]),
            e = this.at[i]?.get(n);
        return ROOMS.includes(this.task) && !!home && !!e && Math.max(Math.abs(e.x - home.x), Math.abs(e.y - home.y)) > ROOM;
    }

    /** Whether a seat only steps out of its boss's room, as the whole team does for a tick between two kills. */
    stepsOut(n: string, i: number): boolean {
        return this.outside(n, i) && !this.down(n, i);
    }

    /** Whether a seat is down at tick [i]. */
    down(n: string, i: number): boolean {
        return (this.downs.get(n) ?? []).some((d) => d.from <= i && i < d.to);
    }

    /** Whether a seat has died and stays dead: its fall has played and it does not wake. */
    gone(n: string, i: number): boolean {
        return (this.downs.get(n) ?? []).some((d) => d.to - d.from > STAYS_DEAD && i < d.to && (d.from + WAKE <= i || (d.from <= i && this.outside(n, i))));
    }

    /** Of [seats], the one shown at tick [i]: the one [held] while it is in the fight, else the first that is. */
    shown(seats: string[], i: number, held?: string): string | undefined {
        if (held && seats.includes(held) && !this.gone(held, i)) return held;
        return seats.find((n) => !this.gone(n, i)) ?? held ?? seats[0];
    }

    /** How many times [seats] fell by tick [i]. */
    private fallen(seats: string[], i: number): number {
        return seats.reduce((k, n) => k + (this.downs.get(n) ?? []).filter((d) => d.from <= i).length, 0);
    }

    /** A team's kills by tick [i]: the other team's falls. */
    killsOf(t: Team, i: number): number {
        return this.teams.reduce((k, o) => k + (o === t ? 0 : this.fallen(o.seats, i)), 0);
    }

    /** How many of a round's fighters fell before [n] did. */
    private beaten(n: string): number {
        const from = (x: string) => this.downs.get(x)?.[0]?.from ?? Infinity;
        return this.seats.filter((o) => from(o) < from(n)).length;
    }

    // ---- the score, the clock ----

    /** A team's score at tick [i], the game's own: as the replay kept it, or once the game is over its recorded result. */
    scoreOf(t: Team, i: number): number | undefined {
        if (this.end !== undefined && i >= this.end) {
            const r = this.info(t.seats[0]);
            const won = r?.own_score ?? r?.team_score;
            if (won != null) return won;
        }
        return latest(this.scores, i)?.[t.at];
    }

    /** The first tick most of the seats are out of the arena: a Castle Wars or Stealing Creation game sends everyone out as
     *  its clock runs out. A graded fight played back ends with its record instead, its players where they stood. */
    private endOf(): number | undefined {
        if (this.task !== "castle-wars" && this.task !== "stealing-creation") return undefined;
        const first = this.at[0];
        const out = (e: Entity) => {
            if (this.task === "castle-wars") return castlePlace(e.x, e.y) === undefined;
            const s = first?.get(e.n);
            return !!s && Math.max(Math.abs(e.x - s.x), Math.abs(e.y - s.y)) > 128;
        };
        const i = this.at.findIndex((m) => [...m.values()].filter(out).length * 2 > m.size);
        if (i >= 0) return i;
        return Array.isArray(this.body.info?.[0]) ? Math.max(0, this.body.frames.length - FALL) : undefined;
    }

    // ---- Fist of Guthix: the stone's charges ----

    /** Each seat's charges, worked out as the game stores them (FogMatch.packet): every 5 ticks of a round while the hunted
     *  holds the stone out of the houses, by how near the Fist they stand. Kept only where both end on the recorded
     *  charges. */
    private stones(): void {
        const held = (n: string, i: number) => {
            const w = this.kitAt[i]?.[this.seats.indexOf(n)]?.equipment?.weapon?.id ?? 0;
            return w >= 12845 && w <= 12849;
        };
        const N = this.at.length;
        const took = this.seats.map((n) => ({ n, on: this.at.findIndex((_, i) => held(n, i)) })).filter((x) => x.on >= 0);
        took.sort((x, y) => x.on - y.on);
        if (!took.length) return;
        // the recording starts two ticks into the first round; the second starts as its hunted is moved to a dispenser
        this.rounds = [{ from: -2, hunted: took[0].n }];
        if (took[1]) {
            let from = took[1].on;
            while (from > took[0].on && !this.jumped(took[1].n, from)) from--;
            this.rounds.push({ from, hunted: took[1].n });
        }
        const all = new Map<string, number[]>();
        this.rounds.forEach(({ from, hunted }, r) => {
            const until = this.rounds[r + 1]?.from ?? N;
            let sum = 0;
            all.set(
                hunted,
                this.at.map((m, i) => {
                    const e = m.get(hunted);
                    // the countdown, then a packet every 5 ticks of play
                    if (e && i >= from + 9 && i < until && (i - from - 9) % 5 === 0 && held(hunted, i) && !inHouse(e)) sum += packet(e);
                    return sum;
                }),
            );
        });
        if (this.seats.every((n) => this.info(n)?.charges != null && (all.get(n)?.[N - 1] ?? 0) === this.info(n)!.charges)) this.charges = all;
    }

    private jumped(n: string, i: number): boolean {
        const a = this.at[i - 1]?.get(n),
            b = this.at[i]?.get(n);
        return !!a && !!b && Math.max(Math.abs(a.x - b.x), Math.abs(a.y - b.y)) > 2;
    }

    // ---- a team at a boss: its kills ----

    /** The ticks the boss fell on (the Six: all six down), up to the trip's end. A killing blow can take it away before a
     *  tick shows it at none: one gone on its last tenth is a kill. */
    private bossKills(frames: Frame[]): number[] {
        const out: number[] = [];
        const until = frames.length - FALL;
        if (this.task === "rise-of-the-six") {
            let low = new Map<string, number>();
            for (let i = 0; i < until; i++) {
                const here = (frames[i].n ?? []).filter((e) => BOSSES[this.task].test(e.name ?? ""));
                for (const e of here) low.set(e.name!, e.hp ?? 0);
                if (low.size < 6 || here.some((e) => (e.hp ?? 0) > 0)) continue;
                if ([...low.values()].every((hp) => hp <= 1)) out.push(i);
                low = new Map();
            }
            return out;
        }
        let was: { n: string; hp: number; max: number; seen: number; dead: boolean } | undefined;
        for (let i = 0; i < until; i++)
            for (const e of frames[i].n ?? []) {
                if (!TEAM_BOSS[this.task].test(e.name ?? "")) continue;
                const hp = e.hp ?? 0,
                    max = e.maxHp || 1;
                const next = !was || was.n !== e.n || hp > was.hp + max * 0.25 || i - was.seen > 8;
                if (next && was && !was.dead && was.hp <= was.max * 0.1) out.push(was.seen + 1);
                if (next) was = { n: e.n, hp, max, seen: i, dead: false };
                Object.assign(was!, { hp, seen: i });
                if (hp > 0 && was!.dead) {
                    was!.dead = false; // the King got up again from the blow (KalphiteKing's revival)
                    out.pop();
                }
                if (hp <= 0 && !was!.dead) {
                    was!.dead = true;
                    out.push(i);
                }
            }
        return out;
    }

    // ---- the window ----

    /** The game's window at tick [i], or undefined for a fight that is no team's. */
    sheet(i: number): Sheet | undefined {
        const title = TITLES[this.task];
        if (!title || !this.seats.length) return undefined;
        if (TEAM_TASKS.includes(this.task)) return this.teams.length ? this.teamSheet(title, i) : undefined;
        if (this.task === "fist-of-guthix") return this.fogSheet(title, i);
        if (this.task === "fight-pit") return this.pitSheet(title, i);
        const rows: Sheet["rows"] = [];
        if (this.kills)
            rows.push({ label: "Kills", cells: [{ text: String(this.kills.filter((k) => k <= i).length), title: this.task === "rise-of-the-six" ? "All six down" : undefined }] });
        rows.push({ label: "Alive", cells: [this.alive(this.seats, i)] });
        if (this.task === "rise-of-the-six") {
            const up = (this.body.frames[i]?.n ?? []).filter((e) => BOSSES[this.task].test(e.name ?? "") && (e.hp ?? 0) > 0);
            rows.push({ label: "Brothers", cells: [{ text: `${up.length} / 6`, title: "Brothers standing" }] });
        }
        return { title, sides: [{ name: sideName(this.body.labels?.[this.seats[0]]), colour: TEAM_COLOURS[0] }], rows };
    }

    private alive(seats: string[], i: number): Cell {
        return { text: `${seats.filter((n) => !this.down(n, i)).length} / ${seats.length}` };
    }

    private teamSheet(title: string, tick: number): Sheet {
        // once everyone is sent out, the game as its last tick had it
        const i = this.end === undefined ? tick : Math.min(tick, this.end - 1);
        const left = this.end === undefined ? undefined : Math.max(0, this.end - tick);
        const rows: Sheet["rows"] = [];
        const row = (label: string, of: (t: Team) => Cell | undefined) => {
            const cells = this.teams.map(of);
            if (cells.every((c): c is Cell => !!c)) rows.push({ label, cells });
        };
        const num = (n: number | undefined): Cell | undefined => (n === undefined ? undefined : { text: n.toLocaleString("en-US") });
        const castle = this.task === "castle-wars";
        row("Score", (t) => num(this.scoreOf(t, tick)));
        if (castle) row("Flag", (t) => this.flagOf(t, i));
        // a Clan Wars overlay's "Players" is who still fights
        if (this.fellAgree) row(this.task === "clan-wars" ? "Players" : "Alive", (t) => this.alive(t.seats, i));
        if (this.fellAgree) row("Kills", (t) => num(this.killsOf(t, i)));
        if (this.task === "stealing-creation") row("Clay", (t) => ({ ...num(this.clayOf(t, i))!, icon: CLAY + 8, title: "Sacred clay carried" }));
        if (castle) for (const [label, n] of places(this.teams, (n) => this.at[i]?.get(n))) rows.push({ label, cells: n.map((k) => ({ text: String(k) })) });
        const head =
            left === undefined ? undefined : castle ? `${Math.ceil(left / TICKS_A_MINUTE)} Min` : clock(left);
        return { title, head, sides: this.teams, rows };
    }

    /** A team's standard, as its overlay says it: safe, taken (and who carries it) or dropped. */
    private flagOf(t: Team, i: number): Cell | undefined {
        const name = FLAG_TEAMS[t.at];
        const at = latest(this.flags, i)?.[name];
        const icon = FLAGS[t.at];
        if (at) return at.state === "carried" ? { text: "Taken", colour: RED, icon, who: at.by } : at.state === "dropped" ? { text: "Dropped", colour: YELLOW, icon } : { text: "Safe", colour: GREEN, icon };
        const by = this.seats.find((n) => part(this.at[i]?.get(n), WEAPON) === icon);
        return by ? { text: "Taken", colour: RED, icon, who: by } : undefined;
    }

    /** The sacred clay a team's packs hold (items 14182 to 14190, a class each). */
    private clayOf(t: Team, i: number): number {
        let n = 0;
        for (const seat of t.seats)
            for (const x of this.kitAt[i]?.[this.seats.indexOf(seat)]?.inventory ?? [])
                if (x.id >= CLAY && x.id <= CLAY + 8 && x.id % 2 === 0) n += x.count || 1;
        return n;
    }

    private fogSheet(title: string, i: number): Sheet {
        const r = this.rounds.filter((x) => x.from <= i);
        const hunted = r[r.length - 1]?.hunted;
        const rows: Sheet["rows"] = [];
        if (hunted) rows.push({ label: "Role", cells: this.seats.map((n) => ({ text: n === hunted ? "Hunted" : "Hunter" })) });
        if (this.charges) rows.push({ label: "Charge", cells: this.seats.map((n) => ({ text: String(this.charges!.get(n)?.[i] ?? 0) })) });
        return {
            title,
            head: r.length ? `Round ${r.length} of 2` : undefined,
            sides: this.seats.map((n, k) => ({ name: this.body.labels?.[n] ?? n, colour: SIDES[k] })),
            rows,
        };
    }

    /** The pit's fighters, a row each: who stands, who fell and what place that left them; the last one standing its champion. */
    private pitSheet(title: string, i: number): Sheet {
        const up = this.seats.filter((n) => !this.down(n, i));
        const place = (n: string): Cell => {
            if (up.includes(n)) return up.length === 1 ? { text: "Champion", colour: YELLOW } : { text: "Standing", colour: GREEN };
            return { text: this.fellAgree ? ["1st", "2nd", "3rd"][this.seats.length - 1 - this.beaten(n)] ?? `${this.seats.length - this.beaten(n)}th` : "Out", colour: "#9f9f9f" };
        };
        return {
            title,
            head: up.length > 1 ? `Foes Remaining: ${up.length - 1}` : undefined,
            sides: [],
            rows: this.seats.map((n) => ({ label: "", who: n, cells: [place(n)] })),
        };
    }
}

/** Two sides' colours where each is one fighter (Replay's SIDE_COLOURS). */
const SIDES = ["#f2555a", "#5aa8f2"];

const latest = <T>(changes: [number, T][], i: number): T | undefined => {
    let out: T | undefined;
    for (const [at, v] of changes) {
        if (at > i) break;
        out = v;
    }
    return out;
};

const clock = (ticks: number) => {
    const s = Math.ceil((ticks * 60) / TICKS_A_MINUTE);
    return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
};

/** A packet's charges by the distance from the Fist (FogRules.packet), and the houses, where none are stored. */
const FIST = [1663, 5694];
const HOUSES = [[1651, 5703], [1667, 5704], [1656, 5683], [1676, 5688]]; // prettier-ignore
const inHouse = (e: Entity) => HOUSES.some(([x, y]) => Math.abs(e.x - x) <= 1 && Math.abs(e.y - y) <= 1);
function packet(e: Entity): number {
    const d = Math.max(Math.abs(e.x - FIST[0]), Math.abs(e.y - FIST[1]));
    return d <= 3 ? 28 : d <= 8 ? 21 : d <= 16 ? 15 : d <= 24 ? 10 : d <= 32 ? 6 : 3;
}

/** Where each team's players are in Castle Wars' arena: their own castle, the enemy's, underground, the field. */
function places(teams: Team[], at: (n: string) => { x: number; y: number } | undefined): [string, number[]][] {
    const count = (want: (t: Team, p: ReturnType<typeof castlePlace>) => boolean) =>
        teams.map((t) => t.seats.filter((n) => ((e) => !!e && want(t, castlePlace(e.x, e.y)))(at(n))).length);
    return [
        ["Own castle", count((t, p) => p === t.at)],
        ["Enemy castle", count((t, p) => p === 1 - t.at)],
        ["Underground", count((_, p) => p === "under")],
        ["Field", count((_, p) => p === "field")],
    ];
}

/** A Castle Wars game on the live map, from what its feed carries: everyone in the arena by the side their cloak puts them
 *  on, where they are, and a standard while someone carries it (one safe or dropped is in no player's hands, and which of
 *  the two the feed does not say; nor the score, the clock or the kills). A place with someone whose look the feed has not
 *  sent yet (the tunnels, far from the field) is not counted. */
export function liveCastle(players: Entity[]): Sheet | undefined {
    const inside = players.filter((p) => castlePlace(p.x, p.y) !== undefined);
    const here = inside.filter((p) => capeSide(p) >= 0);
    const unseen = new Set(inside.filter((p) => !p.look).map((p) => castlePlace(p.x, p.y)));
    const teams: Team[] = FLAG_TEAMS.map((name, at) => ({ name, at, colour: TEAM_COLOURS[at], seats: here.filter((p) => capeSide(p) === at).map((p) => p.n) }));
    if (teams.some((t) => !t.seats.length)) return undefined;
    const by = new Map(here.map((p) => [p.n, p]));
    const flags = teams.map((t): Cell => {
        const p = here.find((e) => part(e, WEAPON) === FLAGS[t.at]);
        return p ? { text: "Taken", colour: RED, icon: FLAGS[t.at], who: p.n } : { text: "" };
    });
    return {
        title: TITLES["castle-wars"],
        sides: teams,
        rows: [
            ...(flags.some((f) => f.text) ? [{ label: "Flag", cells: flags }] : []),
            ...(unseen.size ? [] : [{ label: "Players", cells: teams.map((t) => ({ text: String(t.seats.length) })) }]),
            ...places(teams, (n) => by.get(n))
                .filter(([label]) => !(label === "Underground" ? ["under" as const] : label === "Field" ? ["field" as const] : [0 as const, 1 as const]).some((p) => unseen.has(p)))
                .map(([label, n]) => ({ label, cells: n.map((k) => ({ text: String(k) })) })),
        ],
    };
}
