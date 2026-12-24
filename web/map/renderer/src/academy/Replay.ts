// academy: a League replay on the website's map (/map?replay=<id>&world=<w>), in place of the live feed. The world kept
// every tick of it (its fighters as the feed draws them, any NPCs in it, each fighter's kit when it changed); here it
// plays tick by tick, a tick every 100 ms to 1 s (the game's 600 ms first): the fighters walk,
// animate, take hitsplats (the hitmark sprite 298), show their health bars and overhead prayers and play their spot
// animations as the client runs them (Motion: each tick hands the entities what the server sent, the 20 ms client
// cycles between walk, turn and animate them), and the camera holds the fight from the side (a two-fighter camera,
// cam.side) as the live map's orbit: turning it circles the fight, the wheel changes the distance, moving it lets go.
import { AUTO_RENDER_DISTANCE_BASE, AUTO_RENDER_DISTANCE_PER_HEIGHT } from "../mapviewer/MapViewerRenderer";
import { arenaOf } from "./Arena";
import { clayPiece, emptyRooms, followZoom, withFalls, onFloor, onSceneTap, openPassages, throughFloor } from "./ReplayView";
import { vec3, vec4 } from "gl-matrix";

import { MapViewer } from "../mapviewer/MapViewer";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { Scene } from "../rs/scene/Scene";
import { SceneBuilder } from "../rs/scene/SceneBuilder";
import { Entity } from "./Entity";
import { BOSSES, Game, Sheet, Team, showcased, teamsOf } from "./Game";
import { Fall, LEAD, falls, standing, walls } from "./Inferno";
import { placeOrbit, snapOrbit, typing } from "./LiveMap";
import { MotionTypes, Mover, Projectile } from "./Motion";
import { key, kingFaces, sideOnPartner } from "./Partner";
import { duelLabels } from "./ReplayLabels";
import { Look, PlayerDraw, Players } from "./Players";

export type Item = { slot?: number; id: number; name: string; count?: number };
/** A fighter's kit on a tick (platform/live/Views.kit): its backpack, what it wears, hitpoints, prayer, special, food. */
export type Kit = {
    inventory?: Item[];
    equipment?: Record<string, Item | null>;
    hp?: [number, number];
    prayer?: { points?: number; max?: number; active?: string[] };
    spec?: number;
    food?: number;
    /** Each skill's level and boosted level (newer replays). */
    skills?: Record<string, { level?: number; boosted?: number }>;
    /** The familiar out, and what it carries (newer replays). */
    familiar?: { name?: string; items?: Item[] } | null;
};
/** One tick: the players as the feed drew them, the NPCs in a boss replay, and the kits that changed. */
export type Frame = {
    t: number;
    e: (Entity | null)[];
    n?: Entity[];
    k?: Record<string, Kit> | null;
    /** The projectiles sent this tick, as clients get them (platform/live/LeagueReplays.projectile). */
    p?: Shot[] | null;
    /** The graphics put on tiles: each its spot animation, tile, height, and the client cycles until it shows. */
    g?: { id: number; x: number; y: number; z: number; h: number; delay: number }[] | null;
    /** A team game's score when it changed, by team as the game names them (newer replays). */
    s?: Record<string, number> | null;
    /** Castle Wars' standards by team (the score's keys), on the first frame and when one changed; null unchanged. */
    f?: Record<string, Standard> | null;
    /** Castle Wars' tunnel mouths' rocks (ROCKS' order: 0 whole, 1 loosened, 2 cleared), when they changed. */
    m?: number[] | null;
    doors?: number | null;
    /** Stealing Creation store changes, each team's [item, quantity] stacks. */
    // Stealing Creation segments [x, y, level, original, built, ring, team, class]. An empty list clears the field.
    barriers?: number[][] | null;
    stores?: number[][][] | null;
    /** A dungeon run's wave (the Fight Caves', the Inferno's), when it changed. */
    w?: number | null;
    /** The Inferno's rocky supports standing, each [loc, x, y, level] (its loc as worn down), when they changed: scenery
     *  a run puts in its arena, which no map holds. */
    r?: number[][] | null;
};
/** A Castle Wars standard: on its stand, carried (by the entity named), or dropped on a tile. */
export type Standard = { state: "stand" | "carried" | "dropped"; by?: string; x?: number; y?: number; z?: number };
/** Each team's stand (CastleWarsTeam: the stand with its standard, the empty stand, the dropped standard; the stand's
 *  tile) as content/minigame/castlewars has them. */
const STANDS: Record<string, { full: number; empty: number; dropped: number; at: [number, number, number] }> = {
    Saradomin: { full: 4902, empty: 4377, dropped: 4900, at: [2429, 3074, 3] },
    Zamorak: { full: 4903, empty: 4378, dropped: 4901, at: [2370, 3133, 3] },
};
/** The tunnels' four mouths, where the rocks stand (CastleWars.rockSites), and the rocks whole and loosened. */
const ROCKS = { at: [[2391, 9501], [2401, 9494], [2409, 9503], [2400, 9512]], whole: 4437, loose: 4438 };
/** TzKal-Zuk's dormant glyph, the loc on its tile in the arena (Inferno.GLYPH_LOC at Zuk.GLYPH_TEMPLATE), which his fight
 *  takes away as it starts (Zuk.begin) for the Ancestral Glyph, the NPC that slides in front of him. */
const ZUK = { npc: 9015, blast: 11907, lands: 4 };
const GLYPH = { npc: 9016, loc: 63411, at: [2270, 5363, 0] };
/** A projectile: its spot animation, its source and target tiles, whom it flies from and at, its start and end heights
 *  (a quarter of fine units, as the packet carries them), the client cycles until it shows and until it lands, its
 *  climb ([angle]) and how far out from its source it starts ([distance], fine units). */
export type Shot = {
    id: number;
    x: number;
    y: number;
    z: number;
    toX?: number | null;
    toY?: number | null;
    from?: string | null;
    at?: string | null;
    startH: number;
    endH: number;
    delay: number;
    speed: number;
    angle: number;
    distance: number;
    /** half tiles east and north of its source's middle it leaves from (a Jal-Xil's spines, one a shoulder) */
    aside?: [number, number];
};
export type ReplayBody = {
    id: string;
    a?: string;
    b?: string;
    winner?: string | null;
    kind?: string;
    /** A League scene's seats (platform/live/LeagueReplays): the players it was recorded for. */
    seats?: string[];
    /** A Bench run's seats shown by their bots' names (platform/live/LeagueReplays). */
    labels?: Record<string, string>;
    kit_name?: string;
    title?: string;
    /** A Bench run's task (rs_rl.grade's name: castle-wars, jad, ...). */
    task?: string;
    /** An instance's place: where its copy stood and the region it copies (platform/live/LeagueReplays.Scene.copy). */
    copy?: { x: number; y: number; of_x: number; of_y: number } | null;
    /** an instance built of template chunks: each [x, y, level, fromX, fromY, fromLevel, rotation] */
    chunks?: number[][] | null;
    /** the scenery the server put over those chunks' templates once built */
    scenery?: { added: number[][]; gone: number[] } | null;
    x?: number;
    y?: number;
    z?: number;
    end?: number;
    frames: Frame[];
    ratings?: Record<string, number>;
    /** The League's names for it: its arena, its sides' entrants and the winner. */
    league?: { source?: string; arena?: string; a?: string | null; b?: string | null; winner?: string | null; score?: number | null };
    /** A Bench run's last word of each seat from the engine (rs_rl.confirm), or a graded fight's bare numbers of it. */
    info?: (Record<string, any> | number[] | null)[] | null;
    tickMs?: number;
    error?: string;
};
/** Something a fighter did ([s] its side): ate, drank, specced, switched, prayed, died; [icon] a sprite (item/385). */
export type ReplayEvent = {
    i: number;
    s: number;
    kind: string;
    icon: string;
    struck?: boolean;
    text: string;
};
/** A line of the fight's log: who (a side, or an NPC's name) and what. */
export type LogLine = { i: number; s: number; who: string; text: string };

/** Each side's colour (a red, b blue), and an NPC's in the log. */
export const SIDE_COLOURS = ["#f2555a", "#5aa8f2", "#5ad27a", "#f2c84b", "#c27af2", "#f28f4b"];
export const NPC_COLOUR = "#ffff00";
/** Where a camera preset goes: a point on a plane, the camera's distance and pitch. */
export type Place = { x: number; z: number; level: number; dist: number; pitch?: number };
/** A camera preset's button: a place to glide to, a seat to follow, or a team's standard to keep wherever it is; the
 *  row of buttons it stands in. */
export type Preset = { label: string; title: string; colour?: string; floor?: number; to?: Place; follow?: string; flag?: string };
/** Who is drawn: everyone, only the seats, only the focus's team, or only the focus. */
export type Only = "all" | "seats" | "team" | "one";
const GLIDE_MS = 900;
/** The Duel Arena's rings (DuelArenaActivity.DUEL_AREAS: x0, y0, x1, y1). */
const ARENAS = [
    [3332, 3244, 3357, 3258],
    [3364, 3244, 3388, 3259],
    [3333, 3224, 3357, 3239],
    [3364, 3225, 3388, 3240],
    [3333, 3205, 3357, 3220],
    [3364, 3206, 3388, 3221],
];
/** Castle Wars' standards, carried: Saradomin's and Zamorak's (the flag a player holds as its weapon). */
const FLAGS = [4037, 4039];
const FLAG_OF: Record<string, number> = { Saradomin: 4037, Zamorak: 4039 };
const TICK_MS = 600;
const CYCLE_MS = 20; // the client's cycle
const WARM_TICKS = 16; // a jump runs the client from this many ticks before it (a step back starts it over there)
const HIT_CYCLES = 70; // a hitsplat shows 70 cycles (rt4 PathingEntity.addHit)
const BAR_CYCLES = 300; // the health bar 300 cycles after a hit (rt4 Protocol: hitpointsBarVisibleUntil)
const LAST_TICK_MS = 10000; // the knockout's tick plays on this long once the replay ends: the death falls whole
const HEADS = [
    "Protect From Melee",
    "Protect From Missiles",
    "Protect From Magic",
    "Retribution",
    "Smite",
    "Redemption",
];
// one mark a tick, the most telling first (a prayer flick every tick would bury the rest)
const RANK = ["dead", "spec", "switch", "eat", "drink", "pray"];
// the camera: the live map's orbit, from the side of the two, standing back as they part (beyond about 8 tiles apart)
const PITCH = -128; // the game camera's lowest
const DISTANCE = 6;
const MIN_DISTANCE = 4;
const MAX_DISTANCE = 40;
const MIN_PITCH = -500;
const MAX_PITCH = -16;
const PIVOT = 96; // fine units above the feet
const TOGETHER = 15; // tiles: seats this near one of a group fight together (together)
const SWING_MS = 480; // ms: the held camera turns to a new side-on and stands back at this time constant
// a followed player's camera, the client's own (rt4 Camera, ScriptRunner's calculateRenderPosition): its zoom (Camera.ZOOM;
// the visitor's reaches further, followZoom), its pitches (128 to 383), the point 50 fine units over
// the player's tile it circles at ZOOM + 3 x pitch, and the 16th of the way a cycle (20 ms) it eases after the player,
// cutting to it past 500 fine units
const FOLLOW_ZOOM = 600;
const FOLLOW_MIN_PITCH = -383;
const FOLLOW_MAX_PITCH = -128;
const FOLLOW_LIFT = 50;
const FOLLOW_CUT = 500 / 128;
// the client's software projection: a point dx across at depth d lands (dx << 9) / d pixels from the viewport's centre
// (rt4 ScriptRunner.projectToScreen), so the field of view is the one a 512 px focal length gives the canvas's height
const FOCAL = 512;
/** The camera's vertical field of view (degrees) that projects as the client does on a canvas [height] px high. */
export const clientFov = (height: number): number =>
    (2 * Math.atan(height / 2 / FOCAL) * 180) / Math.PI;
const COUNT = ["3", "2", "1", "FIGHT!"];
// the server's Direction as the client's angle (0 south, 512 west, 1024 north, 1536 east)
const DIRECTION: Record<string, number> = {
    south: 0,
    south_west: 256,
    west: 512,
    north_west: 768,
    north: 1024,
    north_east: 1280,
    east: 1536,
    south_east: 1792,
};

type Hit = { damage: number; type: number; at: number; slot: number };
type Track = {
    x1: number;
    z1: number;
    level: number;
    e: Entity;
    hits: Hit[];
    hitAt: number;
    said?: { text: string; at: number };
};

const title = (k: string) =>
    k
        .split("_")
        .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
        .join(" ");
const a = (name: string) => (/^[aeiou]/i.test(name) ? "an " : "a ") + name.toLowerCase();

/** The League's tasks as the League page names them (web/static/site.js TASKS). */
export const TASK_NAMES: Record<string, string> = {
    "duel-kits": "Fixed kits",
    "duel-byok": "BYOK",
    "fight-pit": "Fight Pit",
    "bounty-hunter": "Bounty Hunter",
    wilderness: "Wilderness",
    jad: "Jad",
    graardor: "Graardor",
    zilyana: "Zilyana",
    zuk: "Zuk",
    "fist-of-guthix": "Fist of Guthix",
    corp: "Corp",
    "kalphite-king": "Kalphite King",
    "rise-of-the-six": "Rise of the Six",
    "castle-wars": "Castle Wars",
    "stealing-creation": "Stealing Creation",
    "clan-wars": "Clan Wars",
};
/** An arena's task (an own-kit ladder's arena is its budget and build after the task). */
export const taskOf = (arena?: string | null): string => String(arena ?? "").split("/")[0];
export const taskName = (arena?: string | null): string =>
    TASK_NAMES[taskOf(arena)] ?? title(taskOf(arena).replace(/-/g, "_"));

// a Claude model's bot as the Bench and the Ladder name it ("claude-sonnet-5-5@max", its Ladder version "... v1", a seat
// of its side "... 13", its character "sonnet_5_5")
const MODEL = /^(?:claude[-_ ])?(opus|sonnet|haiku|fable)[-_ ](\d+)[-_ ](\d+)(?:@[a-z]+)?(?: v(\d+))?(?: (\d+))?$/i;
const cap = (w: string) => w.charAt(0).toUpperCase() + w.slice(1);
// an OpenAI or a Google model's bot the same way ("gpt-6.1-sol@max", "gemini-helium@high", "openai/gpt-6.2-sol")
const OTHER = /^(?:openai\/|gemini\/|google\/)?(gpt|gemini)[-_ ]([a-z]+|\d+(?:[._]\d+)?)(?:[-_ ]([a-z]+))?(?:[@ ][a-z]+)?(?: v(\d+))?(?: (\d+))?$/i;

/** The released RL checkpoints' versions by "<run>/<update>" (research/rl/league/releases.json, as the website serves
 *  it at /api/league/releases), read once: [releases] resolves when they are known (none where the route is not). */
let RELEASES: Record<string, string> = {};
let asked: Promise<void> | undefined;
export const releases = (): Promise<void> =>
    (asked ??= fetch("/api/league/releases")
        .then((r) => (r.ok ? r.json() : {}))
        .then((d) => void (RELEASES = d && typeof d === "object" ? (d as Record<string, string>) : {}))
        .catch(() => undefined));

/** A bot's or a seat's name said short: "Sonnet 5.5", a later version's "v2", a side's seat "#13"; the scripted
 *  baseline "Baseline"; an RL checkpoint "RL v1.0.0" when released, else "RL (r39-v7-s1/u00150)". */
export function shortName(raw?: string | null): string {
    const s = String(raw ?? "").trim();
    if (/^(baseline|scripted bots?)$/i.test(s)) return "Baseline";
    const side = /^baseline-(?:blue|red)(?: (\d+))?$/i.exec(s);
    if (side) return "Baseline" + (side[1] ? " #" + side[1] : "");
    const rl = /^(r\d+-\S+?)[-/](u\d+)$/.exec(s);
    if (rl) {
        const v = RELEASES[`${rl[1]}/${rl[2]}`];
        return v ? `RL v${v}` : `RL (${rl[1]}/${rl[2]})`;
    }
    const m = MODEL.exec(s);
    if (m)
        return (
            `${cap(m[1].toLowerCase())} ${m[2]}.${m[3]}` +
            (m[4] && m[4] !== "1" ? ` v${m[4]}` : "") +
            (m[5] ? ` #${m[5]}` : "")
        );
    const o = OTHER.exec(s);
    if (o) {
        const gpt = o[1].toLowerCase() === "gpt";
        const first = /^\d/.test(o[2]) ? o[2].replace("_", ".") : cap(o[2].toLowerCase());
        return (
            (gpt ? `GPT-${first}` : `Gemini ${first}`) +
            (o[3] ? ` ${cap(o[3].toLowerCase())}` : "") +
            (o[4] && o[4] !== "1" ? ` v${o[4]}` : "") +
            (o[5] ? ` #${o[5]}` : "")
        );
    }
    const seat = /^(.*[a-z].*) (\d+)$/i.exec(s);
    if (seat && !/ v$/.test(seat[1])) return `${cap(seat[1])} #${seat[2]}`;
    return cap(s);
}

/** A list row's title from its parts: "Jad · Haiku 5.5", "Castle Wars · Sonnet 5.5 v Baseline", "Opus 5.5 beat Haiku 5.5". */
export function rowTitle(r: { id?: string | null; title: string; arena?: string; a?: string; b?: string; winner?: string | null }): string {
    if (!r.a) return r.title;
    const a = shortName(r.a),
        b = r.b ? shortName(r.b) : "";
    if (r.id?.startsWith("bench-") || /^[^:]+: /.test(r.title)) return `${taskName(r.arena)} · ${a}${b ? ` v ${b}` : ""}`;
    if (!r.winner) return b ? `${a} and ${b} drew` : a;
    const w = shortName(r.winner);
    return `${w} beat ${w === a ? b : a}`;
}

/** A name as the game shows it: the text without its <col=rrggbb> markup, and the colour it opens with (an Ancestral
 *  Glyph's cyan). */
export function colName(raw?: string | null): { text: string; colour?: string } {
    const s = String(raw ?? "");
    const m = /<col=([0-9a-f]{6})>/i.exec(s);
    return { text: s.replace(/<\/?col(=[0-9a-f]*)?>/gi, ""), colour: m ? `#${m[1]}` : undefined };
}

/** A list's row of a Bench run, whose task its icon already says: the bot, "Haiku 5.5"; any other row its rowTitle. */
export function listTitle(r: { id?: string | null; title: string; arena?: string; a?: string; b?: string; winner?: string | null }): string {
    if (!r.a || !(r.id?.startsWith("bench-") || /^[^:]+: /.test(r.title))) return rowTitle(r);
    return shortName(r.a);
}

/** The kit of each side at every tick (a frame carries a kit only when it changed). */
export function kitsAt(frames: Frame[], names: string[]): (Kit | null)[][] {
    const out: (Kit | null)[][] = [];
    for (const f of frames) {
        const was = out[out.length - 1];
        // a kit's parts that changed over the one before (a whole kit on its first tick, and in older replays every time)
        out.push(names.map((n, s) => (f.k?.[n] ? (was?.[s] ? { ...was[s], ...f.k[n] } : f.k[n]) : was?.[s] || null)));
    }
    return out;
}

/** What each side did, tick by tick, read from its kit. */
export function events(frames: Frame[], kitAt: (Kit | null)[][], names: string[]): ReplayEvent[] {
    const out: ReplayEvent[] = [];
    const potion = (n: string) => /\(\d\)$/.test(n || "");
    for (let i = 1; i < frames.length; i++)
        for (let s = 0; s < names.length; s++) {
            const was = kitAt[i - 1][s],
                now = kitAt[i][s];
            if (!was || !now || was === now) continue;
            const gone = (was.inventory || []).filter(
                (x) => !(now.inventory || []).some((y) => y.slot === x.slot && y.id === x.id),
            );
            const food = gone.filter((x) => !potion(x.name));
            if ((now.food ?? 0) < (was.food ?? 0))
                out.push({
                    i,
                    s,
                    kind: "eat",
                    icon: `item/${food[0]?.id ?? 385}`,
                    text: `ate ${food.map((x) => a(x.name)).join(" and ") || "food"} (${was
                        .hp?.[0]} → ${now.hp?.[0]} hp)`,
                });
            const drank = gone.filter((x) => potion(x.name));
            if (drank.length)
                out.push({
                    i,
                    s,
                    kind: "drink",
                    icon: `item/${drank[0].id}`,
                    text: `drank ${drank
                        .map((x) => a(x.name.replace(/\(\d\)$/, "").trim()))
                        .join(" and ")}`,
                });
            const intoMelee = names.some(
                (_, o) =>
                    o !== s &&
                    (kitAt[i][o]?.prayer?.active || []).some((p) =>
                        p.startsWith("Protect From Melee"),
                    ),
            );
            const weapon = now.equipment?.weapon ?? was.equipment?.weapon;
            if ((now.spec ?? 0) < (was.spec ?? 0))
                out.push({
                    i,
                    s,
                    kind: "spec",
                    icon: weapon ? `item/${weapon.id}` : "ui/149",
                    text: `special attack${
                        weapon ? ` with ${a(weapon.name.replace(/\(p\+*\)$/, "").trim())}` : ""
                    }${intoMelee ? " into protect melee" : ""}`,
                });
            if (was.equipment?.weapon?.id !== now.equipment?.weapon?.id)
                out.push({
                    i,
                    s,
                    kind: "switch",
                    icon: now.equipment?.weapon ? `item/${now.equipment.weapon.id}` : "ui/902",
                    text: `switched to ${now.equipment?.weapon?.name.toLowerCase() || "nothing"}`,
                });
            const pa = (was.prayer?.active || []).join(", "),
                pb = (now.prayer?.active || []).join(", ");
            // the protect prayer as its icon in the prayer book (149 melee, 148 missiles, 147 magic), the star struck when off
            const prot = (
                {
                    "Protect From Melee": 149,
                    "Protect From Missiles": 148,
                    "Protect From Magic": 147,
                } as Record<string, number>
            )[(now.prayer?.active || []).find((p) => p.startsWith("Protect")) ?? ""];
            if (pa !== pb)
                out.push({
                    i,
                    s,
                    kind: "pray",
                    icon: `ui/${prot ?? 902}`,
                    struck: !pb,
                    text: pb ? `prayed ${pb.toLowerCase()}` : "turned prayers off",
                });
            if (now.hp?.[0] === 0 && (was.hp?.[0] ?? 0) > 0)
                out.push({ i, s, kind: "dead", icon: "item/964", text: "died" });
        }
    return out;
}

/** The marks on the timeline: one a chip's width ([gap] ticks), the most telling first; its tooltip has the rest. */
export function marks(evs: ReplayEvent[], gap: number): ReplayEvent[][] {
    const out: ReplayEvent[][] = [];
    let last: ReplayEvent[] | null = null;
    for (const e of [...evs].sort((x, y) => x.i - y.i)) {
        if (last && e.i - last[0].i < gap) last.push(e);
        else out.push((last = [e]));
    }
    return out.map((g) =>
        [...g].sort((x, y) => RANK.indexOf(x.kind) - RANK.indexOf(y.kind) || x.i - y.i),
    );
}

const replayUrl = (world: number, id: string) => `/api/league/replay?world=${world}&id=${encodeURIComponent(id)}`;
/** Replays asked for before the map could play them (the page's own link, while the cache loads): [Replay.load] takes
 *  the answer instead of asking again. */
const early = new Map<string, Promise<Response>>();

/** A replay as the site has it, never the browser's own copy: a recording may be made again under its id. */
const fetchReplay = (url: string) => fetch(url, { cache: "no-cache" });

/** Asks for a replay now, for its [Replay.load] once the map is ready. */
export function fetchEarly(world: number, id: string): void {
    const u = replayUrl(world, id);
    if (!early.has(u)) early.set(u, fetchReplay(u));
}

export class Replay {
    body?: ReplayBody;
    /** The render distance and camera height kept outside an arena, put back when the replay closes. */
    private reachWas?: [number, number];
    error = "";
    /** Bumped on any change the panels show. */
    version = 0;
    /** The tick shown, and how it plays: [speed] the milliseconds a tick takes, the game's own 600 first. */
    i = 0;
    playing = false;
    speed = TICK_MS;
    /** The fighters (players), a and b first, and their kits, what they did and the fight's log. */
    sides: string[] = [];
    kitAt: (Kit | null)[][] = [];
    events: ReplayEvent[] = [];
    log: LogLine[] = [];
    /** A team game's teams, the first the bot's; none for a duel, a round or a boss. */
    teams: Team[] = [];
    /** Its game's own numbers, and who is down (Game). */
    game?: Game;
    /** The fighter the viewer is inspecting. The camera can follow a seat without opening its inventory. */
    chosen?: string;
    private picked = false;
    private showcase: string[] = [];
    /** The camera holds the fight (until moved by hand). */
    held = true;
    /** Roofs drawn (the map's switch): off, none above the first fighter's plane. */
    roofs = true;
    /** Whom F puts the camera on: the name last clicked in the Replay panel, else the first fighter. */
    focus?: string;
    /** The one the held camera follows alone (a preset's, or a standard's carrier). */
    follow?: string;
    /** The team whose standard the camera keeps (a Flag preset's): its carrier followed, else its stand or the tile it
     *  lies on, and that place's key once the camera went there. */
    flagTeam?: string;
    private flagAt?: string;
    /** Who is drawn. */
    only: Only = "all";
    /** A preset's glide under way, and the place the camera went last (its plane the view's while not held). */
    private glide?: { from: Place; to: Place; t0: number };
    private place?: Place;
    private aim?: [number, number, number];
    private focusHeld = false;

    private tracks = new Map<string, Track>();
    /** Each entity as the client runs it, [loop] cycles in (ticks applied through [simTick]). */
    private movers = new Map<string, Mover>();
    /** The projectiles in flight, and whom each flies at; a graphic on a tile is one that stays where it is ([yaw] its
     *  way, [still] one held on its first frame). */
    private flying: { p: Projectile; at?: string; from?: string; level: number; yaw?: number; still?: boolean }[] = [];
    /** What falls in an Inferno run's arena. */
    private falls: Fall[] = [];
    private fovWas = 90;
    /** The camera as the replay found it (the live map's view), put back when it stops. */
    private camWas?: { pos: vec3; pitch: number; yaw: number };
    private roofWas?: number;
    private floors?: number;
    emptyRooms = new Map<number, number>();
    skipEmpty = true;
    private visualNpcs: Entity[][] = [];
    private roomAnchor?: Entity;
    private nodes: {x: number; y: number; label: string}[] = [];
    private pointer?: [number, number];
    private point = (e: PointerEvent) => {
        if (!this.nodes.length) return;
        const box = this.names.getBoundingClientRect();
        this.pointer = [e.clientX - box.left, e.clientY - box.top];
    };
    private leave = () => { this.pointer = undefined; };
    private stopTap?: () => void;
    storeSide?: number;

    showStore(side?: number): void {
        this.storeSide = side;
        this.version++;
    }

    /** Hit-test the projected 8 by 8 footprint, even when the camera is nearly side-on. */
    private inspectBase(e: PointerEvent): boolean {
        if (!this.nodes.length) return false;
        const box = this.names.getBoundingClientRect();
        const mx = e.clientX - box.left, my = e.clientY - box.top;
        const bases = this.nodes.filter(n => n.label.startsWith("Base")).sort((a, b) => a.x - b.x);
        return bases.some(({x, y}, side) => {
            const ground = this.renderer.getGroundHeight(x, y, 0);
            if (ground === undefined) return false;
            const corners = [[-4,-4], [4,-4], [4,4], [-4,4]].map(([dx, dy]) => {
                const v = vec4.fromValues(x + dx, ground / 128, y + dy, 1);
                vec4.transformMat4(v, v, this.mapViewer.camera.viewProjMatrix);
                return [(1 + v[0] / v[3]) * box.width / 2, (1 - v[1] / v[3]) * box.height / 2, v[3]];
            });
            if (corners.some(c => c[2] <= 0)) return false;
            const cross = corners.map(([a,b], i) => {
                const [c,d] = corners[(i + 1) % corners.length];
                return (c - a) * (my - b) - (d - b) * (mx - a);
            });
            if (!cross.every(n => n > 0) && !cross.every(n => n < 0)) return false;
            this.showStore(side);
            return true;
        });
    }

    floorSelected(level: number): boolean {
        return (this.floors ?? throughFloor(this.roofWas ?? 3)) === throughFloor(level);
    }

    floorVisible(level: number): boolean {
        return onFloor(this.floors ?? throughFloor(this.roofWas ?? 3), level);
    }

    private releaseCamera(): void {
        if (!this.held && !this.glide && !this.flagTeam && !this.follow && !this.chosen) return;
        this.picked = true;
        this.held = false;
        this.glide = undefined;
        this.follow = this.flagTeam = this.chosen = undefined;
        this.renderer.academyTurnOnly = this.focusHeld;
        this.version++;
    }
    /** On a jump, the splats the ticks before it left (hitsBefore), for the ones the tick shown draws. */
    private carried?: Map<string, { hits: Hit[]; hitAt: number }>;
    private simTick = -1;
    /** The standards' scenery shown (standards), as its key. */
    private locs?: string;
    private drawnBarriers?: number[][];
    /** The first tick the Ancestral Glyph stands in, -1 for none (standards). */
    private glyphFrom = -1;
    /** The first tick the client ran from (its entities face the way that tick has them). */
    private simFrom = 0;
    private loop = 0;
    private wait = 0; // ms into the current tick
    private turned = false;
    private orbit = DISTANCE;
    /** The followed player's camera zoom (Camera.ZOOM), the visitor's by the wheel. */
    private zoom = FOLLOW_ZOOM;
    private lastYaw?: number;
    private shownYaw = 0;
    /** The held camera's side-on partner (an NPC's key) and the spread its distance stands back for, as eased. */
    private partner?: string;
    private spread?: number;
    private count?: number; // when the countdown started (performance.now())
    private images = new Map<string, HTMLImageElement>();
    private placed = false;
    /** Each map square's ground read from the cache's terrain file (null: none), for a square not drawn yet. */
    private terrain = new Map<number, Int32Array[][] | null>();

    constructor(
        readonly mapViewer: MapViewer,
        readonly players: Players,
        readonly names: HTMLCanvasElement,
        readonly world: number,
        readonly id: string,
        /** The bot whose page it was opened from. */
        readonly bot?: string,
    ) {}

    private get renderer(): WebGLMapViewerRenderer {
        return this.mapViewer.renderer as WebGLMapViewerRenderer;
    }

    get frames(): Frame[] {
        return this.body?.frames ?? [];
    }

    async load(): Promise<void> {
        releases(); // its sides' names, an RL checkpoint's by its version
        try {
            const u = replayUrl(this.world, this.id);
            const r = await (early.get(u) ?? fetchReplay(u));
            early.delete(u);
            const d = await r.json();
            if (!r.ok || !d?.frames?.length)
                throw new Error(d?.error || "Unreadable.");
            d.labels ??= duelLabels(d);
            this.body = d;
            this.roofWas = undefined;
            this.glyphFrom = (d.frames as Frame[]).findIndex((f) => f.n?.some((e) => e.id === GLYPH.npc));
            this.falls = d.task === "zuk" ? falls(d.frames, this.glyphFrom) : [];
            // a Bench run is its seats' fight alone (both sides' in a two-bot task): the world's other players about them
            // (residents at an arena, another set in the same chamber, LeagueReplays.inRoom) are not of it; its NPCs (the
            // task's, the seats' familiars) stay as the recorder kept them, and so does a shot but one to or from those players
            if (d.kind === "bench" && d.seats) {
                const out = new Set<string>();
                for (const f of d.frames as Frame[]) for (const e of f.e) if (e && !d.seats.includes(e.n)) out.add(e.n);
                for (const f of d.frames as Frame[]) {
                    f.e = f.e.filter((e) => !e || d.seats.includes(e.n));
                    if (out.size && f.p) f.p = f.p.filter((s) => !out.has(s.from ?? "") && !out.has(s.at ?? ""));
                }
            }
            // a player's look is kept when it changed (LeagueReplays.frame): each tick's carried forward from the last
            const looks = new Map<string, Look>();
            for (const f of d.frames as Frame[])
                for (const e of f.e)
                    if (e?.look) looks.set(e.n, e.look);
                    else if (e && looks.has(e.n)) e.look = looks.get(e.n);
            placed(d);
            this.visualNpcs = withFalls<Entity>(d.frames);
            this.emptyRooms = BOSSES[d.task] ? emptyRooms(d.frames, this.visualNpcs) : new Map();
            if (BOSSES[d.task]) this.roomAnchor = d.frames[0].n?.find((e: Entity) => BOSSES[d.task].test(e.name ?? ""))
                ?? d.frames[0].e.find(Boolean);
            if (d.task === "stealing-creation") for (const [x, y, , sx, sy] of d.chunks ?? []) {
                const label = clayPiece(sx, sy);
                if (label) this.nodes.push({x: x + 4, y: y + 4, label});
            }
            if (d.chunks?.length) this.renderer.academySetChunks(d.chunks, d.scenery ?? undefined);
        } catch (e: any) {
            this.error = unread(e?.message);
            this.version++;
            return;
        }
        const seen: string[] = [];
        // a scene's sides are its seats (the players about them are drawn, not listed); a duel's, its two and anyone in it
        const seats = this.body!.seats;
        for (const n of seats ?? [this.body!.a, this.body!.b])
            if (n && this.frames.some((f) => f.e.some((e) => e?.n === n))) seen.push(n);
        if (!seats)
            for (const f of this.frames)
                for (const e of f.e) if (e && !seen.includes(e.n)) seen.push(e.n);
        this.sides = seen;
        this.teams = teamsOf(this.body!, seen);
        this.kitAt = kitsAt(this.frames, seen);
        this.game = new Game(this.body!, seen, this.teams, this.kitAt);
        this.showcase = showcased(this.body!, seen, this.teams, this.bot);
        this.events = events(this.frames, this.kitAt, seen);
        this.log = this.lines();
        const looks = this.frames[0].e.filter((e): e is Entity => !!e?.look).map((e) => e.look!);
        for (const e of this.frames[0].n ?? []) if (e.id != null) looks.push({ npc: e.id });
        for (const id of new Set([...this.frames.flatMap((f) => [...(f.p ?? []), ...(f.g ?? [])].map((s) => s.id)), ...this.falls.map((f) => f.spot)]))
            looks.push({ spot: id });
        this.players.prepare(looks);
        const room = arenaOf(this.body!, this.frames);
        this.renderer.mapManager.academyRoom = room;
        // only the arena is drawn, so a phone may stand as far back as a desktop: the whole of it on a narrow screen
        if (room) {
            this.reachWas ??= [this.renderer.autoRenderDistanceMax, this.renderer.maxCameraHeight];
            this.renderer.autoRenderDistanceMax = 512;
            this.renderer.maxCameraHeight = (512 - AUTO_RENDER_DISTANCE_BASE) / AUTO_RENDER_DISTANCE_PER_HEIGHT;
        }
        this.show(0);
        this.hold();
        this.follow = this.focus;
        this.version++;
    }

    start(): void {
        const cam = this.mapViewer.camera;
        this.fovWas = cam.fov;
        this.camWas = { pos: vec3.clone(cam.pos), pitch: cam.pitch, yaw: cam.yaw };
        this.renderer.academyLive = this;
        this.renderer.canvas.addEventListener("pointermove", this.point);
        this.renderer.canvas.addEventListener("pointerleave", this.leave);
        this.stopTap = onSceneTap(this.renderer.canvas, e => {
            if (!this.inspectBase(e)) this.releaseCamera();
        });
        this.renderer.academyHoldMaps = true; // until the camera stands at the fight: its squares load first
        window.addEventListener("keydown", this.onKey);
        window.addEventListener("keyup", this.onKey);
        window.addEventListener("blur", this.onBlur);
    }

    stop(): void {
        this.stopTap?.();
        this.renderer.canvas.removeEventListener("pointermove", this.point);
        this.renderer.canvas.removeEventListener("pointerleave", this.leave);
        this.renderer.mapManager.academyRoom = undefined;
        if (this.reachWas) [this.renderer.autoRenderDistanceMax, this.renderer.maxCameraHeight] = this.reachWas;
        this.reachWas = undefined;
        this.renderer.academyPlanes = throughFloor(3);
        if (this.body?.chunks?.length) this.renderer.academySetChunks([]);
        if (this.locs || this.drawnBarriers) this.renderer.academySetLocs(undefined);
        this.drawnBarriers = undefined;
        this.locs = undefined;
        if (this.renderer.academyLive === this) this.renderer.academyLive = undefined;
        this.renderer.academyHoldMaps = false;
        this.renderer.academyTurnOnly = false;
        const cam = this.mapViewer.camera;
        cam.fov = this.fovWas;
        if (this.camWas) {
            vec3.copy(cam.pos, this.camWas.pos);
            cam.pitch = this.camWas.pitch;
            cam.yaw = this.camWas.yaw;
            cam.updatedPosition = true;
        }
        cam.updated = true;
        window.removeEventListener("keydown", this.onKey);
        window.removeEventListener("keyup", this.onKey);
        window.removeEventListener("blur", this.onBlur);
        this.players.set([]);
        const ctx = this.names.getContext("2d");
        ctx?.clearRect(0, 0, this.names.width, this.names.height);
    }

    // ---- playing ----

    /** Shows tick [i]: every entity walks there over a tick at the speed played. */
    show(i: number): void {
        const n = this.frames.length;
        if (!n) return;
        const to = Math.max(0, Math.min(n - 1, Math.round(i)));
        // the tick shown again (a step past either end) changes nothing: stepped again, its animations would start over
        if (to === this.i && this.tracks.size) return;
        // a jump (anything but the next tick): the splats and bars are the ones the ticks before it left, slot by slot
        this.carried = to !== this.i + 1 ? this.hitsBefore(to) : undefined;
        if (this.carried)
            for (const [n, t] of this.tracks)
                Object.assign(t, this.carried.get(n) ?? { hits: [], hitAt: -Infinity });
        this.i = to;
        const fr = this.frames[this.i];
        const now = performance.now();
        const kits = this.kitAt[this.i];
        // a replay from before the frames carried the overhead prayer: the one its kit has on
        const head = (e: Entity) => {
            const h =
                (e as any).head ??
                HEADS.findIndex((p) =>
                    (kits[this.sides.indexOf(e.n)]?.prayer?.active || []).includes(p),
                );
            return h < 0 ? undefined : h;
        };
        const here = new Set<string>();
        for (const e of fr.e)
            if (e) {
                here.add(e.n);
                this.step({ ...e, chat: undefined, head: head(e) } as Entity, now);
            }
        for (const e of this.visualNpcs[this.i] ?? []) {
            here.add(e.n);
            this.step({ ...e, look: e.look ?? (e.id != null ? { npc: e.id } : undefined) }, now);
        }
        for (const k of [...this.tracks.keys()]) if (!here.has(k)) this.tracks.delete(k);
        this.standards();
        if (!this.picked) this.keepShowcase();
        this.version++;
    }

    /** The showcased side's seat chosen at the tick shown; the camera goes on to it where it kept the one before. */
    private keepShowcase(): void {
        const n = this.game?.shown(this.showcase, this.i, this.focus);
        if (n === this.focus) return;
        if (this.held && this.follow && this.follow === this.focus) this.follow = n;
        this.focus = n;
    }

    /** The scenery the standards and the tunnels' rocks leave at the tick shown, as the server changes it: a stand
     *  emptied while its standard is away, a dropped standard on its tile (a carried one is the carrier's weapon), a
     *  mouth's rocks loosened or cleared; and Zuk's dormant glyph gone once his fight has begun (the server takes it
     *  away as the Ancestral Glyph comes, and a replay of an instance keeps no loc change); and the Inferno's rocky
     *  supports as they stand, worn down. A replay without the record keeps the map's. */
    private standards(): void {
        if (this.body?.task === "stealing-creation") {
            const barriers = this.game?.barriersAt(this.i);
            if (barriers === this.drawnBarriers) return;
            this.drawnBarriers = barriers;
            const swap = barriers?.map(segment => segment.slice(0, 5));
            this.renderer.academySetLocs(swap?.length ? { added: [], gone: [], swap } : undefined);
            return;
        }
        let at: Record<string, Standard> | undefined;
        for (let k = this.i; k >= 0 && !at; k--) at = this.frames[k]?.f ?? undefined;
        let rocks: number[] | undefined;
        for (let k = this.i; k >= 0 && !rocks; k--) rocks = this.frames[k]?.m ?? undefined;
        const glyph = this.glyphFrom >= 0 && this.i >= this.glyphFrom;
        let supports: number[][] | undefined;
        for (let k = this.i; k >= 0 && !supports; k--) supports = this.frames[k]?.r ?? undefined;
        const fallen = this.falls.length ? walls(this.i, this.glyphFrom) : [];
        if (!at && !rocks && !glyph && !fallen.length && !supports && !this.locs && !this.frames[this.i]?.doors) return;
        const swap = openPassages(this.frames[this.i]?.doors ?? 0),
            added: number[][] = [];
        for (const [team, f] of Object.entries(at ?? {})) {
            const st = STANDS[team];
            if (!st || f.state === "stand") continue;
            swap.push([...st.at, st.full, st.empty]);
            if (f.state === "dropped" && f.x != null && f.y != null) added.push([st.dropped, f.x, f.y, f.z ?? 0, 10, 0]);
        }
        (rocks ?? []).forEach((m, k) => {
            if (m > 0) swap.push([...ROCKS.at[k], 0, ROCKS.whole, m === 1 ? ROCKS.loose : -1]);
        });
        if (glyph) swap.push([...GLYPH.at, GLYPH.loc, -1]);
        swap.push(...fallen);
        for (const [loc, x, y, z] of standing(supports ?? [], this.falls, this.i)) added.push([loc, x, y, z, 10, 0]);
        const key = JSON.stringify([swap, added]);
        if (key === (this.locs ?? JSON.stringify([[], []]))) return;
        this.locs = key;
        this.renderer.academySetLocs(swap.length || added.length ? { added, gone: [], swap } : undefined);
    }

    toggle(): void {
        this.count = -1; // a visitor's play or pause ends the countdown
        if (!this.playing && this.i >= this.frames.length - 1) this.show(0);
        this.playing = !this.playing;
        this.version++;
    }

    stepBy(d: number): void {
        this.seek(this.i + d);
    }

    /** Goes to tick [i], paused (a visitor's own choice ends the countdown). */
    seek(i: number): void {
        this.count = -1;
        this.playing = false;
        this.wait = 0; // the tick stepped to plays out, then holds
        this.show(i);
    }

    /** Change wall time only. The recorded world still advances the same number of cycles per tick. */
    setSpeed(ms: number): void {
        if (ms === this.speed) return;
        this.wait = (this.wait * ms) / this.speed; // as far into the tick shown
        this.speed = ms;
        this.version++;
    }

    /** Puts the camera back on the fight, from the side. */
    hold(): void {
        this.floors = undefined;
        this.held = true;
        this.glide = undefined;
        this.place = undefined;
        this.follow = undefined;
        this.flagTeam = undefined;
        this.turned = false;
        this.orbit = DISTANCE;
        this.mapViewer.camera.pitch = this.sides.length > 2 ? -300 : PITCH;
        this.version++;
    }

    /** Picks whom F puts the camera on, and puts the camera back on the fight. */
    focusOn(name: string): void {
        this.focus = name;
        this.hold();
        this.follow = name; // the camera keeps the one chosen, as the client keeps its own player
        this.renderer.canvas.focus({ preventScroll: true }); // and the arrow keys turn it at once, as the game's do
    }

    /** A fighter clicked: the camera follows it. Click again and the camera holds the fight. */
    choose(name: string, toggle = true): void {
        this.picked = true;
        if (toggle && this.chosen === name) {
            this.chosen = undefined;
            this.hold();
        } else {
            this.chosen = name;
            this.focusOn(name);
        }
    }

    /** Space or K plays or pauses, the comma and the period step a tick; a tap of F puts the camera on the focus as it looks
     *  now (letting go of the fight), and held keeps it there. */
    private onKey = (e: KeyboardEvent) => {
        if (!this.body || typing(e)) return;
        if (e.code === "Space") {
            e.preventDefault();
            if (e.type === "keydown" && !e.repeat) this.toggle();
            return;
        }
        if (e.code === "KeyF") {
            e.preventDefault();
            if (e.type === "keyup") this.focusHeld = false;
            else if (!e.repeat) {
                this.focusHeld = true;
                this.held = false;
                this.version++;
                this.snapToFocus();
            }
            return;
        }
        if (e.type !== "keydown") return;
        if (e.key === "k" || e.key === "K") this.toggle();
        else if (e.key === ".") this.stepBy(1);
        else if (e.key === ",") this.stepBy(-1);
    };

    private onBlur = () => {
        this.focusHeld = false;
    };

    private snapToFocus(): void {
        const m = this.movers.get(this.focus ?? this.sides[0]);
        const t = this.tracks.get(this.focus ?? this.sides[0]);
        if (!m || !t) return;
        const x = m.x + m.size / 2,
            z = m.z + m.size / 2;
        snapOrbit(
            this.mapViewer.camera,
            x,
            (this.ground(x, z, this.drawLevel(t.x1, t.z1, t.level)) - PIVOT) / 128,
            z,
        );
    }

    /** The fight's log: what each did (events) and the hits each landed, a tick's hits on one line. */
    private lines(): LogLine[] {
        const out: LogLine[] = this.events.map((e) => ({
            i: e.i,
            s: e.s,
            who: this.sides[e.s],
            text: e.text,
        }));
        // each tick's special attacks by side, for the hits they landed: looked up, as a whole Inferno run's log is a
        // hundred thousand lines, too many to search through for each tick's hits
        const specs = new Map<string, LogLine>();
        for (const l of out) if (l.text.startsWith("special attack")) specs.set(`${l.i}:${l.s}`, l);
        this.frames.forEach((fr, i) => {
            if (fr.w) out.push({ i, s: -1, who: "Wave", text: String(fr.w) });
            const all = [...fr.e.filter((e): e is Entity => !!e), ...(fr.n ?? [])];
            const dealt = new Map<string, number[]>();
            for (const e of all) {
                if (!e.hits?.length) continue;
                // who hit them: one fighting them, else the one they fight, else (two fighters) the other
                const by =
                    all.find(
                        (o) =>
                            o !== e &&
                            (key(o.target) === key(e.n) ||
                                (e.name && key(o.target) === key(e.name))),
                    ) ??
                    all.find(
                        (o) =>
                            o !== e &&
                            (key(e.target) === key(o.n) ||
                                (o.name && key(e.target) === key(o.name))),
                    ) ??
                    (all.length === 2 ? all.find((o) => o !== e) : undefined);
                if (!by) continue;
                // Zuk's blast lands four ticks after he throws it: any other loss before him is the fighter's own ruby bolt's
                if (by.id === ZUK.npc && !this.frames[i - ZUK.lands]?.n?.some((o) => o.n === by.n && o.anim === ZUK.blast)) continue;
                const k = by.id != null ? `#${colName(by.name).text}` : by.n;
                dealt.set(k, [...(dealt.get(k) ?? []), ...e.hits.map((h) => h.damage)]);
            }
            for (const [k, hits] of dealt) {
                const s = k.startsWith("#") ? -1 : this.sides.indexOf(k);
                const spec = s >= 0 ? specs.get(`${i}:${s}`) : undefined;
                const said = hits.every((h) => h === 0) ? "missed" : `hit ${hits.join(", ")}`;
                if (spec) spec.text += `: ${hits.join(", ")}`;
                else out.push({ i, s, who: k.startsWith("#") ? k.slice(1) : k, text: said });
            }
        });
        return out.sort((x, y) => x.i - y.i);
    }

    // ---- the entities ----

    private step(e: Entity, now: number): void {
        let t = this.tracks.get(e.n);
        if (!t) {
            t = {
                x1: e.x,
                z1: e.y,
                level: e.z,
                e,
                hits: [],
                hitAt: -Infinity,
                ...this.carried?.get(e.n),
            };
            this.tracks.set(e.n, t);
        }
        this.shown(t, e, now);
        t.x1 = e.x;
        t.z1 = e.y;
        t.level = e.z;
        t.e = e;
    }

    /** What this tick showed of an entity that the panels and overlays read: the hits that land. (Its animations and
     *  movement are the client's: applyTick.) */
    private shown(t: Track, e: Entity, now: number): void {
        // the client's four hitsplat slots (rt4 PathingEntity.addHit): a hit takes the first free one for 70 cycles;
        // with all four showing it is not drawn
        const at = this.i * this.perTick(); // the tick's first cycle, when the client reads it
        t.hits = this.landed(t.hits, e.hits, at);
        if (e.hits?.length) t.hitAt = at;
    }

    /** The splats showing after [landing] land at cycle [at] on one already showing [hits]. */
    private landed(hits: Hit[], landing: Entity["hits"], at: number): Hit[] {
        const out = hits.filter((h) => this.showing(h, at));
        for (const h of landing ?? []) {
            const slot = [0, 1, 2, 3].find((k) => !out.some((o) => o.slot === k));
            if (slot !== undefined) out.push({ damage: h.damage, type: h.type, at, slot });
        }
        return out;
    }

    /** Each one's splats and last hit as the ticks before [to] left them: those within a health bar's time of it, as no
     *  splat or bar older shows. */
    private hitsBefore(to: number): Map<string, { hits: Hit[]; hitAt: number }> {
        const out = new Map<string, { hits: Hit[]; hitAt: number }>();
        for (let k = Math.max(0, to - Math.ceil(BAR_CYCLES / this.perTick()) - 1); k < to; k++) {
            const f = this.frames[k];
            for (const e of [...f.e, ...(f.n ?? [])]) {
                if (!e?.hits?.length) continue;
                const was = out.get(e.n);
                const at = k * this.perTick();
                out.set(e.n, { hits: this.landed(was?.hits ?? [], e.hits, at), hitAt: at });
            }
        }
        return out;
    }

    /** Whether a hitsplat still shows at client cycle [cycle]: its 70 cycles from the tick it landed. */
    private showing(h: Hit, cycle: number): boolean {
        return cycle < h.at + HIT_CYCLES;
    }

    /** Client cycles per recorded game tick. */
    private perTick(): number {
        return Math.max(1, Math.round((this.body?.tickMs || TICK_MS) / CYCLE_MS));
    }

    /** The client cycle shown now: the tick's first, and the cycles played since. */
    private cycleNow(): number {
        return this.i * this.perTick() + Math.floor(this.wait * this.perTick() / this.speed);
    }

    /** Where an entity stands now (tiles): where the client has walked it. */
    private at(t: Track, _now?: number): [number, number] {
        const m = this.movers.get(t.e.n);
        return m ? [m.x, m.z] : [t.x1, t.z1];
    }

    // ---- the client's entities (Motion) ----

    private get types(): MotionTypes {
        const loader = this.mapViewer.seqTypeLoader;
        return {
            seq: (id) => {
                try {
                    return loader.load(id);
                } catch {
                    return undefined;
                }
            },
            spotSeq: (id) => this.players.spotSeq(id),
        };
    }

    /** Runs the client up to cycle [cyc] of tick [i]: each tick's update as it arrives, then the cycles to the next
     *  (rt4 client.mainLoop: the server's update is read, then every entity's processEntity once a cycle). A step
     *  back or a jump ahead starts it over [WARM_TICKS] before [i], each entity placed where that tick has it. */
    private simulate(i: number, cyc: number): void {
        const per = this.perTick();
        const target = i * per + cyc;
        if (this.simTick > i || this.loop > target || i - this.simTick > WARM_TICKS) {
            this.movers.clear();
            this.flying = [];
            this.simTick = Math.max(-1, i - WARM_TICKS);
            this.simFrom = this.simTick + 1;
            this.loop = this.simFrom * per;
        }
        const types = this.types;
        while (true) {
            while (this.simTick < i && this.loop >= (this.simTick + 1) * per)
                this.applyTick(++this.simTick, types);
            if (this.loop >= target) break;
            for (const m of this.movers.values()) m.cycle(this.loop);
            this.fly();
            this.loop++;
        }
    }

    /** One tick's update, as the client reads the server's: a step or two onto each one's queue (a run's two at run
     *  speed, anything further a teleport), whom it faces, the animation and the spot animation it started. */
    private applyTick(i: number, types: MotionTypes): void {
        const fr = this.frames[i];
        if (!fr) return;
        const all: Entity[] = [
            ...fr.e.filter((e): e is Entity => !!e),
            ...(this.visualNpcs[i] ?? []).map((e) => ({
                ...e,
                look: e.look ?? (e.id != null ? { npc: e.id } : undefined),
            })),
        ];
        const here = new Set<string>();
        for (const e of all) {
            if (!e.look) continue;
            here.add(e.n);
            let m = this.movers.get(e.n);
            if (!m) {
                const npc =
                    e.look.npc != null ? this.mapViewer.npcTypeLoader.load(e.look.npc) : undefined;
                m = new Mover(
                    types,
                    this.players.basOf(e.look),
                    npc?.size || 1,
                    npc ? npc.rotationSpeed : 32,
                    npc ? npc.isClickable : true,
                    this.perTick() * CYCLE_MS,
                );
                m.teleport(e.x, e.y, false);
                m.level = e.z;
                this.movers.set(e.n, m);
            }
            // a new look's render set (its weapon's stand and walk) from this tick on, as the client's appearance update
            if (e.look.npc == null) {
                const bas = this.players.basOf(e.look);
                if (bas.id !== m.bas.id) m.bas = bas;
            }
            const dx = e.x - m.queueX[0],
                dy = e.y - m.queueY[0];
            if (e.z !== m.level || Math.max(Math.abs(dx), Math.abs(dy)) > 2)
                m.teleport(e.x, e.y, false);
            else if (Math.max(Math.abs(dx), Math.abs(dy)) === 2) {
                // a run: two steps a tick, the first a step each way it goes
                m.move(m.queueX[0] + Math.sign(dx), m.queueY[0] + Math.sign(dy), 2);
                m.move(e.x, e.y, 2);
            } else if (dx || dy) m.move(e.x, e.y, 1);
            m.level = e.z;
            if (e.hp === 0 && !m.down) m.animate(-1, 0);
            if (e.anim !== undefined) m.animate(e.anim >= 0 && e.anim < 65535 ? e.anim : -1, 0);
            if (e.gfx !== undefined)
                m.spot(
                    e.gfx >= 0 && e.gfx < 65535 ? e.gfx : -1,
                    e.gfxD ?? 0,
                    e.gfxH ?? 0,
                    this.loop,
                );
            m.down = e.hp === 0;
        }
        for (const k of [...this.movers.keys()]) if (!here.has(k)) this.movers.delete(k);
        // whom each faces: the one it fights (a player by name, an NPC by its name)
        for (const e of all) {
            const m = this.movers.get(e.n);
            if (!m) continue;
            // whom it fights, else whom the server turned it to (a replay without that: the King's own rule)
            const t = key(e.target ?? e.face ?? kingFaces(e, all));
            const o = t
                ? all.find((x) => x !== e && (key(x.n) === t || key(x.name) === t))
                : undefined;
            m.faceEntity = o ? this.movers.get(o.n) : undefined;
            // one that never turns (turn speed 0: the Ancestral Glyph) faces south whatever the server says (Protocol)
            if (m.turnSpeed === 0) continue;
            if (i === this.simFrom && !e.target && e.dir && DIRECTION[e.dir] !== undefined) {
                // the way the server had it face when the client starts
                m.currentAngle = m.targetAngle = DIRECTION[e.dir];
            } else if (m.faceEntity && (i === this.simFrom || (e.target && (e.anim ?? -1) > 0))) {
                // Face the recorded victim on the launch frame, including a cast immediately after running.
                const a =
                    Math.round(
                        Math.atan2(m.xFine - m.faceEntity.xFine, m.yFine - m.faceEntity.yFine) *
                            325.949,
                    ) & 0x7ff;
                if (m.xFine !== m.faceEntity.xFine || m.yFine !== m.faceEntity.yFine)
                    m.currentAngle = m.targetAngle = a;
            }
        }
        // the projectiles sent this tick (Protocol's MAP_PROJANIM: the heights four fine units a step, the cycles from now)
        for (const s of fr.p ?? []) {
            const level = this.drawLevel(s.x, s.y, s.z);
            const fine = (v: number) => v * 128 + 64;
            const [ax, ay] = s.aside ?? [0, 0];
            const p = new Projectile(
                types,
                s.id,
                fine(s.x) + ax * 64,
                fine(s.y) + ay * 64,
                this.groundFine(fine(s.x), fine(s.y), level) - s.startH * 4,
                this.loop + s.delay,
                this.loop + s.speed,
                s.angle === 255 ? -1 : s.angle,
                s.distance,
                s.endH * 4,
            );
            const tx = fine(s.toX ?? s.x),
                ty = fine(s.toY ?? s.y);
            p.setTarget(tx, ty, this.groundFine(tx, ty, level) - p.baseZ, this.loop + s.delay);
            this.flying.push({ p, at: s.at ?? undefined, from: s.from ?? undefined, level });
        }
        for (const g of fr.g ?? []) this.flying.push({ ...this.laid(types, g.id, g.x, g.y, this.drawLevel(g.x, g.y, g.z), g.h, g.delay) });
        for (const f of this.falls) {
            if (i >= f.at - LEAD && i < f.at) this.flying.push({ ...this.laid(types, f.spot, f.x, f.y, f.level, 0, 0, 29), yaw: f.yaw, still: true });
            else if (i === f.at) this.flying.push({ ...this.laid(types, f.spot, f.x, f.y, f.level, 0, 0), yaw: f.yaw });
        }
    }

    /** Spot animation [id] on a tile (its middle, tiles), shown [delay] cycles on for [cycles], or as long as it plays. */
    private laid(types: MotionTypes, id: number, x: number, y: number, level: number, height: number, delay: number, cycles?: number): { p: Projectile; level: number } {
        const fx = x * 128 + 64, fy = y * 128 + 64;
        const seq = types.spotSeq(id);
        const plays = cycles ?? (types.seq(seq)?.frameLengths ?? []).reduce((a: number, b: number) => a + b, 0);
        const z = this.groundFine(fx, fy, level) - height * 4;
        const p = new Projectile(types, id, fx, fy, z, this.loop + delay, this.loop + delay + plays, -1, 0, height * 4);
        p.setTarget(fx, fy, z, this.loop + delay);
        return { p, level };
    }

    /** ScriptRunner.updateSceneProjectiles for one cycle: a landed one goes; one under way is aimed again at its
     *  target where it stands now (one gone keeps its last aim) and moved on. */
    private fly(): void {
        this.flying = this.flying.filter((f) => f.p.lastCycle >= this.loop);
        for (const { p, at, level, still } of this.flying) {
            if (this.loop < p.firstCycle || still) continue;
            const m = at ? this.movers.get(at) : undefined;
            if (m)
                p.setTarget(
                    m.xFine,
                    m.yFine,
                    this.groundFine(m.xFine, m.yFine, level) - p.baseZ,
                    this.loop,
                );
            p.update(1);
        }
    }

    /** The ground's height (fine units, negative up) under a point in fine units. */
    private groundFine(x: number, y: number, level: number): number {
        return this.ground(x / 128, y / 128, level);
    }

    private draws(_now: number): PlayerDraw[] {
        const out: PlayerDraw[] = [];
        for (const t of this.tracks.values()) {
            const look = t.e.look;
            const m = this.movers.get(t.e.n);
            if (!look || !m || !this.shows(t.e.n, t.e.id != null)) continue;
            const level = this.drawLevel(t.x1, t.z1, t.level);
            if (!this.floorVisible(level)) continue;
            const p = m.pose();
            const pose = {
                seq: p.seq?.id,
                frame: p.frame,
                next: p.next,
                clock: p.clock,
                move: p.move?.id,
                moveFrame: p.moveFrame,
                moveNext: p.moveNext,
                moveClock: p.moveClock,
                hold: m.held,
            };
            out.push({
                n: t.e.n,
                look,
                x: m.x,
                z: m.z,
                level,
                rotation: m.currentAngle,
                moving: m.queueSize > 0,
                pose,
            });
            const sp = m.spotPose(this.loop);
            if (sp)
                out.push({
                    n: t.e.n,
                    look: { spot: sp.id, h: sp.height } as Look,
                    x: m.x,
                    z: m.z,
                    level,
                    rotation: m.currentAngle, // a slash faces the way its maker does
                    moving: false,
                    pose: { seq: sp.seq, frame: sp.frame },
                });
        }
        for (const { p, level, from, yaw } of this.flying) {
            if (!this.floorVisible(level) || this.loop < p.firstCycle || (from && !from.startsWith("#") && !this.shows(from))) continue;
            const seq = this.players.spotSeq(p.spotanimId);
            out.push({
                look: { spot: p.spotanimId } as Look,
                x: (p.x - 64) / 128,
                z: (p.y - 64) / 128,
                level,
                rotation: yaw ?? p.yaw,
                moving: false,
                pose: seq !== -1 ? { seq, frame: p.seqFrame } : undefined,
                lift: this.groundFine(p.x, p.y, level) - p.z,
                pitch: p.pitch,
            });
        }
        return out;
    }

    /** The plane whose ground an entity on [level] stands on: the client's bridge rule (the Duel Arena's rings are one). */
    private drawLevel(x: number, z: number, level: number): number {
        if (level >= 3) return level;
        const sq: any = this.renderer.mapManager.getMap(Math.floor(x / 64), Math.floor(z / 64));
        try {
            return sq && (sq.getTileRenderFlag(1, x & 63, z & 63) & 2) !== 0 ? level + 1 : level;
        } catch {
            return level;
        }
    }

    /** The planes drawn: the client's roof rule for the first fighter, or with roofs off none above them. */
    private roofPlane(): number {
        // the point the view is of: a place the camera went to, else the held subject (the first seat)
        const t = this.subjects()[0] ?? this.tracks.get(this.sides[0]);
        const p = !this.held && this.place ? { x1: Math.floor(this.place.x), z1: Math.floor(this.place.z), level: this.place.level } : t;
        // gone (teleported out at the end): the plane drawn where it was stays, so its ground does not drop away; none yet,
        // with roofs off the ground where the camera aims (a bridge's plane where one is: the Duel Arena's rings)
        if (!p) return this.roofWas ?? (this.roofs ? 3 : this.aim ? this.drawLevel(Math.floor(this.aim[0]), Math.floor(this.aim[1]), this.aim[2]) : 0);
        if (!this.roofs) return (this.roofWas = this.drawLevel(p.x1, p.z1, p.level));
        const sq: any = this.renderer.mapManager.getMap(
            Math.floor(p.x1 / 64),
            Math.floor(p.z1 / 64),
        );
        try {
            return (this.roofWas =
                sq && (sq.getTileRenderFlag(p.level, p.x1 & 63, p.z1 & 63) & 4) !== 0
                    ? this.drawLevel(p.x1, p.z1, p.level)
                    : 3);
        } catch {
            return 3;
        }
    }

    // ---- the camera ----

    /** A game of many seats (a team game, a team at a boss): a seat clicked is kept alone, and no side-on turn. */
    private wide(): boolean {
        return this.teams.length > 0 || this.sides.length > 4;
    }

    /** Whom the held camera keeps: the one followed (a row clicked, the flag's carrier), else the seats fighting together
     *  (together). */
    private subjects(): Track[] {
        const one = this.follow ?? (this.wide() ? this.focus : undefined);
        if (one && this.tracks.has(one)) return [this.tracks.get(one)!];
        const up = this.sides.filter((n) => !this.game?.gone(n, this.i)); // one out for good waits where it was sent
        return this.together((up.length ? up : this.sides).map((n) => this.tracks.get(n)).filter((t): t is Track => !!t));
    }

    /** Of [ts], the group standing together where the fight is: the seats on one plane within [TOGETHER] tiles of one of
     *  them, the most such, so a seat respawned or sent out (a Castle Wars respawn room, Lumbridge after a Wilderness
     *  death, out of a Clan Wars arena) or a team still at its start does not take the camera from the fight. The group the
     *  camera holds stays while no other is half as big again; first, the first seat's. */
    private together(ts: Track[]): Track[] {
        if (ts.length < 2) return ts;
        const at = ts.map((t) => this.at(t));
        const near = (i: number, j: number) =>
            ts[i].level === ts[j].level &&
            Math.max(Math.abs(at[i][0] - at[j][0]), Math.abs(at[i][1] - at[j][1])) <= TOGETHER;
        const size = ts.map((_, i) => ts.filter((_, j) => near(i, j)).length);
        let best = 0;
        for (let i = 1; i < ts.length; i++) if (size[i] > size[best]) best = i;
        const a = this.aim;
        if (a) {
            // the seat nearest the point held, if it is still in a group there
            let held = -1,
                d = TOGETHER;
            for (let i = 0; i < ts.length; i++) {
                const k = ts[i].level === a[2] ? Math.max(Math.abs(at[i][0] - a[0]), Math.abs(at[i][1] - a[1])) : Infinity;
                if (k <= d) {
                    held = i;
                    d = k;
                }
            }
            if (held >= 0 && size[best] * 2 < size[held] * 3) best = held;
        }
        return ts.filter((_, j) => near(best, j));
    }

    /** The middle of the fight (the subjects, and with a duel's two or a boss's seat the NPCs within a few tiles of
     *  them), how far apart they are, its plane, and the two whose side the camera takes (a duel's two; a lone seat and
     *  the one it fights). */
    private fight(now: number):
        | {
              x: number;
              z: number;
              level: number;
              spread: number;
              p?: [number, number];
              q?: [number, number];
          }
        | undefined {
        const people = this.subjects();
        if (!people.length) {
            // During a walk back an entire party can be offstage. A direct link still needs ground to load.
            const anchor = this.roomAnchor;
            return anchor && { x: anchor.x + 0.5, z: anchor.y + 0.5, level: anchor.z, spread: 12 };
        }
        const level = people[0].level;
        const pts = people.filter((t) => t.level === level).map((t) => this.at(t, now));
        let q: [number, number] | undefined = pts[1];
        const boss = BOSSES[this.body?.task ?? ""];
        if (boss && this.sides.length > 2 && !this.follow) {
            // Keep the boss's full footprint in the team shot, even when the party stacks on one tile.
            for (const t of this.tracks.values()) {
                if (t.level !== level || t.e.id == null || !boss.test(t.e.name ?? "")) continue;
                const [x, z] = this.at(t, now);
                const edge = this.size(t) - 1;
                pts.push([x, z], [x + edge, z + edge]);
            }
        } else if (people.length <= 2 && !this.follow) {
            const near: { n: string; name?: string; p: [number, number] }[] = [];
            for (const t of this.tracks.values()) {
                if (t.e.id == null || t.level !== level) continue;
                const half = (this.size(t) - 1) / 2; // an NPC of n tiles stands centred on its n x n
                const p = this.at(t, now).map((v) => v + half) as [number, number];
                if (pts.some(([x, z]) => Math.max(Math.abs(x - p[0]), Math.abs(z - p[1])) <= 8)) {
                    pts.push(p);
                    near.push({ n: t.e.n, name: t.e.name, p });
                }
            }
            // a lone seat's side-on partner: the NPC it fights, kept while its target drops a tick (sideOnPartner)
            if (people.length === 1) {
                this.partner = sideOnPartner(people[0].e.target, near, this.partner);
                q = near.find((c) => c.n === this.partner)?.p;
            }
        }
        const xs = pts.map((p) => p[0]),
            zs = pts.map((p) => p[1]);
        const x = (Math.min(...xs) + Math.max(...xs)) / 2,
            z = (Math.min(...zs) + Math.max(...zs)) / 2;
        const spread = Math.hypot(
            Math.max(...xs) - Math.min(...xs),
            Math.max(...zs) - Math.min(...zs),
        );
        const sideOn = !this.follow && !this.wide() && this.sides.length <= 2;
        return { x: x + 0.5, z: z + 0.5, level, spread, p: sideOn ? pts[0] : undefined, q: sideOn ? q : undefined };
    }

    private placeCamera(now: number, wheel: number, dt: number): boolean {
        if (this.follow && this.tracks.has(this.follow)) return this.followCamera(now, wheel, dt);
        const f = this.fight(now);
        if (!f) return false;
        const cam = this.mapViewer.camera;
        if (!this.placed) {
            this.placed = true;
            cam.pitch = this.sides.length > 2 ? -300 : PITCH;
        }
        if (this.lastYaw !== undefined && cam.yaw !== this.lastYaw) this.turned = true; // turned by hand: it stays where turned
        let took = false;
        if (wheel !== 0) {
            this.orbit = Math.min(
                Math.max(this.orbit * Math.exp(wheel * 0.0015), MIN_DISTANCE),
                MAX_DISTANCE,
            );
            took = true;
        }
        // the point held eases after the fight (a seat changing hands, a group spreading), the turn and the distance
        // slower (a new partner, an NPC coming near), and all cut on a teleport
        const a = this.aim;
        const cut = !a || a[2] !== f.level || Math.hypot(a[0] - f.x, a[1] - f.z) > 12;
        const k = cut ? 1 : 1 - Math.exp(-dt / 160),
            slow = cut ? 1 : 1 - Math.exp(-dt / SWING_MS);
        // side-on to the two (one left, one right, nobody behind the other's bars and splats), the short way round
        if (!this.turned && f.p && f.q && (f.p[0] !== f.q[0] || f.p[1] !== f.q[1])) {
            const yaw =
                ((Math.atan2(-(f.q[1] - f.p[1]), f.q[0] - f.p[0]) * 1024) / Math.PI + 1024 + 2048) %
                2048;
            if (cam.yaw !== Math.round(this.shownYaw)) this.shownYaw = cam.yaw; // from where it is (held again)
            const flip = (yaw + 1024) % 2048,
                d = (y: number) =>
                    Math.min(Math.abs(y - this.shownYaw), 2048 - Math.abs(y - this.shownYaw));
            const to = d(yaw) <= d(flip) ? yaw : flip;
            this.shownYaw = (this.shownYaw + ((((to - this.shownYaw + 3072) % 2048) - 1024) * slow) + 2048) % 2048;
            cam.yaw = Math.round(this.shownYaw);
        }
        cam.pitch = Math.min(Math.max(cam.pitch, MIN_PITCH), MAX_PITCH);
        if (cut) this.aim = [f.x, f.z, f.level];
        else this.aim = [a![0] + (f.x - a![0]) * k, a![1] + (f.z - a![1]) * k, f.level];
        this.spread = cut || this.spread === undefined ? f.spread : this.spread + (f.spread - this.spread) * slow;
        const [x, z] = this.aim;
        const ground = this.ground(x, z, this.drawLevel(Math.floor(x), Math.floor(z), f.level));
        const group = this.sides.length > 2;
        const distance = this.orbit * Math.max(group ? 2 : 1, this.spread / (group ? 6 : 8));
        // no higher than the camera may go (where the world stops drawing): a shorter orbit at a steep pitch
        const down = Math.max(Math.sin((-cam.pitch * Math.PI) / 1024), 0.05);
        placeOrbit(
            cam,
            x,
            (ground - PIVOT) / 128,
            z,
            Math.min(distance, (this.renderer.maxCameraHeight + PIVOT / 128) / down),
        );
        this.lastYaw = cam.yaw;
        this.renderer.academyHoldMaps = false;
        return took;
    }

    /** The camera on the followed player as the client's on its own: centred on them, at the visitor's zoom, turn and
     *  tilt and nothing else (no side-on turn, no zoom out for a crowd). */
    private followCamera(now: number, wheel: number, dt: number): boolean {
        const t = this.tracks.get(this.follow!);
        if (!t) return false;
        const cam = this.mapViewer.camera;
        cam.pitch = Math.min(Math.max(cam.pitch, FOLLOW_MIN_PITCH), FOLLOW_MAX_PITCH);
        // the wheel or a pinch scales the whole distance, as far in and out as a fight of two goes
        const took = wheel !== 0;
        if (took) this.zoom = followZoom(this.zoom, cam.pitch, wheel);
        const half = (this.size(t) - 1) / 2;
        const [px, pz] = this.at(t, now).map((v) => v + half + 0.5);
        const a = this.aim;
        // a team sent out of its boss's room for a tick between two kills: the camera waits in the room
        if (a && this.game?.stepsOut(this.follow!, this.i)) this.aim = a;
        else if (!a || a[2] !== t.level || Math.hypot(a[0] - px, a[1] - pz) > FOLLOW_CUT) this.aim = [px, pz, t.level];
        else {
            const k = 1 - Math.pow(15 / 16, dt / CYCLE_MS);
            this.aim = [a[0] + (px - a[0]) * k, a[1] + (pz - a[1]) * k, t.level];
        }
        const [x, z] = this.aim;
        const ground = this.ground(x, z, this.drawLevel(Math.floor(x), Math.floor(z), t.level));
        // the GL client's longer reach on a taller view (ScriptRunner: 256 to 320 / 256 as it grows from 334 to 434 high)
        const reach = ((Math.min(Math.max(this.renderer.canvas.clientHeight - 334, 0), 100) * 64) / 100 + 256) / 256;
        // no higher than the camera may go, as the fight's own
        const down = Math.max(Math.sin((-cam.pitch * Math.PI) / 1024), 0.05);
        placeOrbit(cam, x, (ground - FOLLOW_LIFT) / 128, z,
            Math.min(((this.zoom - 3 * cam.pitch) / 128) * reach, (this.renderer.maxCameraHeight + FOLLOW_LIFT / 128) / down));
        this.lastYaw = cam.yaw;
        this.renderer.academyHoldMaps = false;
        return took;
    }

    // ---- the camera's places (each arena's worth seeing) and the glide there ----

    /** The places worth seeing in this replay's arena, and its flag's carrier while a flag is carried (Castle Wars). */
    presets(): Preset[] {
        const out: Preset[] = [];
        const task = this.body?.task ?? (this.body?.kind === "duel" ? "duel" : "");
        const add = (label: string, tip: string, x: number, z: number, level: number, dist: number, pitch = -300) =>
            out.push({ label, title: tip, to: { x: x + 0.5, z: z + 0.5, level, dist, pitch } });
        if (task === "castle-wars") {
            ["Ground", "1", "2", "Top"].forEach((label, floor) =>
                out.push({ label, floor, title: "Show through " + ["the ground", "floor 1", "floor 2", "the flag platforms (floor 3)"][floor] }),
            );
            const all = this.spot("all") ?? { x: 2400, z: 3104, level: 0, spread: 60 };
            out.push({ label: "All", title: "Everyone", to: { x: all.x, z: all.z, level: all.level, dist: Math.max(14, all.spread * 0.9), pitch: -420 } });
            add("Tunnels", "Tunnels under field", 2400, 9505, 0, 40, -420);
            out.push({ label: "Red flag", colour: "#ff5a4a", title: "Zamorak standard: stand, carrier or drop tile", flag: "Zamorak" });
            out.push({ label: "Blue flag", colour: "#6aa5ff", title: "Saradomin standard: stand, carrier or drop tile", flag: "Saradomin" });
            for (const t of this.teams) {
                const s = this.spot(t);
                if (s) out.push({ label: shortName(t.name), colour: t.colour, title: `${shortName(t.name)} team`, to: { x: s.x, z: s.z, level: s.level, dist: Math.max(12, s.spread * 0.9), pitch: -400 } });
            }
            return out;
        } else if (task === "duel" || task === "duel-kits" || task === "duel-byok") {
            const t = this.tracks.get(this.sides[0]);
            const ring = ARENAS.find(([x0, y0, x1, y1]) => t && t.x1 >= x0 && t.x1 <= x1 && t.z1 >= y0 && t.z1 <= y1);
            if (ring) add("Ring", "Whole ring", (ring[0] + ring[2]) / 2, (ring[1] + ring[3]) / 2, 0, 22, -380);
        } else if (task === "stealing-creation" && this.spot("all")) {
            const all = this.spot("all")!;
            add("Field", "Whole arena", all.x, all.z, 0, 50, -420);
        }
        // a boss fight: its room, where the boss stands; the Six's crypts, where the brothers stand
        const boss = BOSSES[task];
        if (boss) {
            const npcs = [...this.tracks.values()].filter((t) => t.e.id != null && boss.test(t.e.name ?? ""));
            const first = this.firstNpc(boss);
            if (first) add(task === "rise-of-the-six" ? "Crypts" : "Room", task === "rise-of-the-six" ? "Brothers' crypts" : "Boss room", first[0], first[1], first[2], task === "rise-of-the-six" ? 30 : 18, -400);
            if (npcs.length && !first) add("Boss", "Boss", npcs[0].x1, npcs[0].z1, npcs[0].level, 14);
        }
        // the arena where everyone fights, named as the game names it
        const arena: Record<string, [string, string]> = {
            "clan-wars": ["Arena", "Everyone in arena"],
            "fist-of-guthix": ["Cave", "Everyone in cave"],
            "fight-pit": ["Pit", "Everyone in pit"],
        };
        if (this.teams.length || this.sides.length > 2 || arena[task]) {
            const [label, tip] = arena[task] ?? ["All", "Everyone"];
            const all = this.spot("all");
            if (all) add(label, tip, all.x, all.z, all.level, Math.max(14, all.spread * 0.9), -420);
            for (const t of this.teams) {
                const s = this.spot(t);
                if (!s) continue;
                add(shortName(t.name), `${shortName(t.name)} team`, s.x, s.z, s.level, Math.max(12, s.spread * 0.9), -400);
                out[out.length - 1].colour = t.colour;
            }
        }
        return out;
    }

    /** Where a group stands now (all seats, or a team's): the middle of the biggest plane's, and how far they spread. */
    private spot(who: "all" | Team): { x: number; z: number; level: number; spread: number } | undefined {
        const names = who === "all" ? this.sides : who.seats;
        const ts = names.map((n) => this.tracks.get(n)).filter((t): t is Track => !!t);
        if (!ts.length) return undefined;
        const levels = new Map<number, number>();
        for (const t of ts) levels.set(t.level, (levels.get(t.level) ?? 0) + 1);
        const level = [...levels.entries()].sort((a, b) => b[1] - a[1])[0][0];
        const on = ts.filter((t) => t.level === level);
        const xs = on.map((t) => t.x1).sort((a, b) => a - b),
            zs = on.map((t) => t.z1).sort((a, b) => a - b);
        // the middle half: a straggler (a seat respawned, one across the map) does not move the view
        const lo = Math.floor(on.length / 4),
            hi = Math.max(lo, Math.ceil((on.length * 3) / 4) - 1);
        const x = (xs[lo] + xs[hi]) / 2,
            z = (zs[lo] + zs[hi]) / 2;
        return { x, z, level, spread: Math.hypot(xs[hi] - xs[lo], zs[hi] - zs[lo]) };
    }

    /** Where the boss of [boss] first stood in the replay: its room. */
    private firstNpc(boss: RegExp): [number, number, number] | undefined {
        const pts: [number, number, number][] = [];
        for (const f of this.frames) {
            for (const e of f.n ?? []) if (boss.test(e.name ?? "") && !pts.some((p) => p[0] === e.x && p[1] === e.y)) pts.push([e.x, e.y, e.z]);
            if (pts.length >= 6) break;
        }
        if (!pts.length) return undefined;
        return [pts.reduce((a, p) => a + p[0], 0) / pts.length, pts.reduce((a, p) => a + p[1], 0) / pts.length, pts[0][2]];
    }

    /** Castle Wars: who carries a flag now (a team's standard in their hands; [team]'s alone when named). */
    carrier(team?: string): string | undefined {
        for (const n of this.sides) {
            const w = this.tracks.get(n)?.e.look?.parts?.[3];
            if (w != null && (team ? w - 0x8000 === FLAG_OF[team] : FLAGS.includes(w - 0x8000))) return n;
        }
        return undefined;
    }

    /** Keeps the camera on [flagTeam]'s standard at the tick shown: its carrier followed, else a glide to the tile it
     *  lies on or to its stand (once each time it moves there; the visitor's own moves stand until it moves again). */
    private keepFlag(): void {
        const team = this.flagTeam!;
        let at: Standard | undefined;
        for (let k = this.i; k >= 0 && !at; k--) at = this.frames[k]?.f?.[team];
        const by = at ? (at.state === "carried" ? at.by : undefined) : this.carrier(team);
        if (by && this.tracks.has(by)) {
            if (this.follow !== by) {
                this.follow = by;
                this.held = true;
                this.turned = true;
                this.glide = undefined;
                this.flagAt = undefined;
                this.version++;
            }
            return;
        }
        const [x, y, z] = at?.state === "dropped" && at.x != null && at.y != null ? [at.x, at.y, at.z ?? 0] : STANDS[team].at;
        const key = `${x},${y},${z}`;
        if (key === this.flagAt) return;
        this.flagAt = key;
        this.follow = undefined;
        this.glideTo({ x: x + 0.5, z: y + 0.5, level: z, dist: 14, pitch: -380 });
    }

    /** The camera glides to a place (then it is the visitor's to move), or follows the one a preset names. */
    goTo(p: Preset): void {
        if (p.floor !== undefined) {
            this.floors = throughFloor(p.floor);
            this.version++;
            return;
        }
        this.glide = undefined;
        this.floors = undefined;
        this.flagTeam = p.flag;
        this.flagAt = undefined;
        if (p.flag) {
            this.follow = undefined;
            this.keepFlag();
            this.version++;
            return;
        }
        if (p.follow) {
            this.follow = p.follow;
            this.held = true;
            this.turned = true; // a followed seat keeps the visitor's turn
            this.version++;
            return;
        }
        this.follow = undefined;
        this.glideTo(p.to!);
    }

    /** The camera glides to [to] from where it looks now, then is the visitor's to move. */
    private glideTo(to: Place): void {
        const cam = this.mapViewer.camera;
        const [x, z] = this.lookAt();
        const from = { x, z, level: this.viewLevel(), dist: this.camDistance(x, z), pitch: cam.pitch };
        // Tunnels and surface are separate scenes thousands of tiles apart.
        const changeScene = Math.hypot(to.x - x, to.z - z) > 128;
        this.glide = changeScene
            ? { from: to, to, t0: performance.now() - GLIDE_MS }
            : { from, to, t0: performance.now() };
        this.place = to;
        this.held = false;
        this.version++;
    }

    /** How far the camera stands from a point on the ground under it. */
    private camDistance(x: number, z: number): number {
        const cam = this.mapViewer.camera;
        const g = this.ground(x, z, this.viewLevel()) / 128;
        return Math.min(Math.max(Math.hypot(cam.getPosX() - x, cam.getPosY() - g, cam.getPosZ() - z), MIN_DISTANCE), 200);
    }

    /** One frame of a glide: eased, the point, its distance and the pitch between where it started and the place. */
    private glideStep(now: number): void {
        const g = this.glide!;
        const k = Math.min(1, (now - g.t0) / GLIDE_MS);
        const e = k < 0.5 ? 2 * k * k : 1 - Math.pow(-2 * k + 2, 2) / 2;
        const lerp = (a: number, b: number) => a + (b - a) * e;
        const cam = this.mapViewer.camera;
        const x = lerp(g.from.x, g.to.x),
            z = lerp(g.from.z, g.to.z);
        const pitch = g.from.pitch ?? PITCH;
        cam.pitch = Math.round(lerp(pitch, g.to.pitch ?? pitch));
        const level = k < 0.5 ? g.from.level : g.to.level;
        const ground = this.ground(x, z, this.drawLevel(Math.floor(x), Math.floor(z), level));
        const down = Math.max(Math.sin((-cam.pitch * Math.PI) / 1024), 0.05);
        placeOrbit(cam, x, (ground - PIVOT) / 128, z, Math.min(lerp(g.from.dist, g.to.dist), (this.renderer.maxCameraHeight + PIVOT / 128) / down));
        if (k >= 1) this.glide = undefined;
    }

    /** The plane the view is of: the held subject's, a place's the camera went to, else the first seat's. */
    private viewLevel(): number {
        if (!this.held && this.place) return this.place.level;
        return this.subjects()[0]?.level ?? this.tracks.get(this.sides[0])?.level ?? this.body?.z ?? 0;
    }

    /** Whether an entity is drawn: everyone, the seats, the focus's team or the focus alone (NPCs always). */
    shows(n: string, npc = false): boolean {
        if (npc || this.only === "all") return true;
        if (this.only === "seats") return this.sides.includes(n);
        const f = this.focus ?? this.sides[0];
        if (this.only === "team") {
            const t = this.teamOf(f);
            return t ? t.seats.includes(n) : n === f;
        }
        return n === f;
    }

    /** Shows everyone, only the seats, only the focus's team or only the focus. */
    setOnly(o: Only): void {
        this.only = o;
        this.version++;
    }

    /** The ground's height (fine units, negative up) at a point: the drawn square's, or before the square is drawn, the
     *  cache's own terrain for it, so the camera stands at its height from the first frame and stays while it streams. */
    private ground(x: number, z: number, level: number): number {
        const drawn = this.renderer.getGroundHeight(x, z, level);
        if (drawn !== undefined) return drawn;
        const mx = Math.floor(x / 64),
            mz = Math.floor(z / 64);
        if (!this.terrain.has(mx * 256 + mz))
            this.terrain.set(mx * 256 + mz, this.readTerrain(mx, mz));
        const h = this.terrain.get(mx * 256 + mz);
        if (!h) return 0;
        const lx = x - mx * 64,
            lz = z - mz * 64;
        const tx = Math.min(Math.floor(lx), 63),
            tz = Math.min(Math.floor(lz), 63),
            ox = lx - tx,
            oz = lz - tz;
        // the square's own corners only: the far edge takes its last tile's
        const at = (ix: number, iz: number) => h[level & 3][Math.min(ix, 63)][Math.min(iz, 63)];
        const d0 = at(tx, tz) * (1 - ox) + at(tx + 1, tz) * ox;
        const d1 = at(tx, tz + 1) * (1 - ox) + at(tx + 1, tz + 1) * ox;
        return d0 * (1 - oz) + d1 * oz;
    }

    private readTerrain(mx: number, mz: number): Int32Array[][] | null {
        try {
            const loader = (this.mapViewer as any).loaderFactory.getMapFileLoader();
            const data = loader.getTerrainData(mx, mz);
            if (!data) return null;
            const scene = new Scene(Scene.MAX_LEVELS, 64, 64);
            const none = undefined as any;
            new SceneBuilder(
                this.mapViewer.loadedCache.info,
                loader,
                none,
                none,
                none,
                none,
                none,
            ).decodeTerrain(scene, data, 0, 0, mx * 64, mz * 64);
            return scene.tileHeights;
        } catch {
            return null;
        }
    }

    // ---- the renderer's hooks ----

    update(deltaTime: number, moved: boolean, wheelDelta: number): boolean {
        const now = performance.now();
        const n = this.frames.length;
        if (n) {
            // paused, the tick shown plays out and holds; the last plays on while its animations do (the knockout)
            this.wait += Math.min(deltaTime, 250);
            while (this.playing && this.wait >= this.speed) {
                if (this.i >= n - 1) {
                    this.playing = false;
                    this.version++;
                } else {
                    this.wait -= this.speed;
                    const next = this.i + 1;
                    this.show(this.skipEmpty ? this.emptyRooms.get(next) ?? next : next);
                }
            }
            this.wait = Math.min(this.wait, this.i >= n - 1 ? LAST_TICK_MS * this.speed / TICK_MS : this.speed);
            this.simulate(this.i, Math.floor(this.wait * this.perTick() / this.speed));
        }
        if (n) this.countdown(now);
        if (moved) this.releaseCamera();
        if (this.flagTeam) this.keepFlag();
        const cam = this.mapViewer.camera,
            fov = clientFov(this.renderer.canvas.clientHeight);
        if (Math.abs(cam.fov - fov) > 1e-6) {
            cam.fov = fov;
            cam.updated = true;
        }
        if (this.glide) this.glideStep(now);
        const took = this.held ? this.placeCamera(now, wheelDelta, deltaTime) : false;
        if (!this.held) this.lastYaw = undefined;
        if (this.focusHeld) this.snapToFocus();
        this.renderer.academyTurnOnly = this.held || this.focusHeld;
        this.renderer.academyPlanes = this.floors ?? throughFloor(this.roofPlane());
        this.players.set(this.draws(now));
        return took;
    }

    /** Once the ground under the fight has loaded: a duel's countdown over both (said before its first tick), then it plays. */
    private countdown(now: number): void {
        if (this.count === -1) return;
        if (this.count === undefined) {
            const f = this.fight(now);
            if (f && this.renderer.getGroundHeight(f.x, f.z, f.level) !== undefined)
                this.count = now + 1500;
            return;
        }
        const words = this.body?.kind === "duel" ? COUNT : [];
        const k = Math.floor((now - this.count) / 600);
        if (k < 0) return;
        if (k < words.length) {
            for (const n of this.sides) {
                const t = this.tracks.get(n);
                if (t && t.said?.text !== words[k]) t.said = { text: words[k], at: now };
            }
            return;
        }
        this.count = -1;
        if (this.i === 0 && !this.playing) {
            this.playing = true;
            this.version++;
        }
    }

    /** Where the camera looks on the ground (tiles): the fight, or the ground ahead of a free camera. */
    lookAt(): [number, number] {
        const f = this.fight(performance.now());
        if (f && this.held) return [f.x - 0.5, f.z - 0.5];
        const cam = this.mapViewer.camera;
        const height = Math.max(0, -cam.getPosY());
        const down = Math.max(Math.sin((-cam.pitch * Math.PI) / 1024), 0.2);
        const ahead = Math.min((height * Math.sqrt(1 - down * down)) / down, 64);
        const yaw = ((cam.yaw - 1024) * Math.PI) / 1024;
        return [cam.getPosX() - Math.sin(yaw) * ahead, cam.getPosZ() - Math.cos(yaw) * ahead];
    }

    /** Whether the scene shows the fight yet: the ground under it is drawn (or the replay could not be read, which its
     *  panel says). */
    sceneReady(): boolean {
        if (this.error) return true;
        const f = this.fight(performance.now());
        return !!f && this.renderer.getGroundHeight(f.x, f.z, f.level) !== undefined;
    }

    /** How much of what the view asks for is built, 0 to 99, while the scene loads; undefined until the replay is read. */
    loadPercent(): number | undefined {
        if (!this.frames.length) return undefined;
        const m = this.renderer.mapManager;
        const want = m.mapSquares.size + m.loadingMapIds.size;
        return want ? Math.min(99, Math.floor((100 * m.mapSquares.size) / want)) : 0;
    }

    /** The plane the minimap draws: the fight's. */
    minimapLevel(): number {
        return this.viewLevel();
    }

    /** The minimap's dots: the fighters white, the NPCs yellow. */
    dots(reach: number): [number, number, string][] {
        const [cx, cz] = this.lookAt();
        const now = performance.now();
        const out: [number, number, string][] = [];
        for (const t of this.tracks.values()) {
            if (!this.shows(t.e.n, t.e.id != null)) continue;
            if (!this.floorVisible(this.drawLevel(t.x1, t.z1, t.level))) continue;
            const [x, z] = this.at(t, now);
            if (Math.abs(x - cx) <= reach && Math.abs(z - cz) <= reach)
                out.push([x, z, t.e.id != null ? "#ffff00" : "#ffffff"]);
        }
        return out;
    }

    /** An entity's size in tiles (an NPC's type's). */
    private size(t: Track): number {
        if (t.e.id === 9018) return 3; // The support is scenery. Its invisible NPC anchors the south-west tile.
        return t.e.id != null ? this.mapViewer.npcTypeLoader.load(t.e.id).size || 1 : 1;
    }

    /** A side's or NPC's shown name, short: a model and its seat's number ("Sonnet 5.5", then the seat). */
    nameOf(k: string): string {
        return k.startsWith("#") ? colName(k.slice(1)).text : shortName(this.body?.labels?.[k] ?? title(k));
    }

    /** What is being watched, said short ("Castle Wars · Opus 5.5 v Baseline"). */
    title(): string {
        const l = this.body?.league;
        if (l?.a) return rowTitle({ id: this.id, title: "", arena: l.arena, a: l.a, b: l.b ?? undefined, winner: l.winner });
        return this.body?.title || this.sides.map((n) => this.nameOf(n)).join(" v ") || "Replay";
    }

    /** A side's full name, as the world recorded it ("claude-sonnet-5-5@max 13"). */
    fullName(k: string): string {
        return this.body?.labels?.[k] ?? k;
    }

    /** A seat's team, if a team game's. */
    teamOf(k: string): Team | undefined {
        return this.teams.find((t) => t.seats.includes(k));
    }

    /** A team's score at the tick shown: the game's own where the replay kept it, else the other team's deaths (its
     *  kills); and which it is. */
    scoreOf(t: Team): { n: number; what: string } {
        const n = this.game?.scoreOf(t, this.i);
        return n !== undefined ? { n, what: "score" } : { n: this.game?.killsOf(t, this.i) ?? 0, what: "kills" };
    }

    /** Its game's window at the tick shown. */
    sheet(): Sheet | undefined {
        return this.game?.sheet(this.i);
    }

    /** A player's colour: its team's in a team game, else its side's; anyone else white. */
    colourOf(k: string): string {
        const t = this.teamOf(k);
        if (t) return t.colour;
        const s = this.sides.indexOf(k);
        return s >= 0 ? SIDE_COLOURS[s] ?? "#ffffff" : "#ffffff";
    }

    // ---- over the scene: names, health bars, hitsplats, overhead prayers, what is said ----

    private image(id: string): HTMLImageElement {
        let im = this.images.get(id);
        if (!im) {
            im = new Image();
            im.src = `/sprite/ui/${id}.png`;
            this.images.set(id, im);
        }
        return im;
    }

    drawn(): void {
        const canvas = this.names;
        const scale = Math.min(window.devicePixelRatio || 1, 2);
        const w = canvas.clientWidth,
            h = canvas.clientHeight;
        if (canvas.width !== Math.round(w * scale) || canvas.height !== Math.round(h * scale)) {
            canvas.width = Math.round(w * scale);
            canvas.height = Math.round(h * scale);
        }
        const ctx = canvas.getContext("2d")!;
        ctx.setTransform(scale, 0, 0, scale, 0, 0);
        ctx.clearRect(0, 0, w, h);
        const now = performance.now();
        const cam = this.mapViewer.camera;
        const p = vec4.create();
        const taken: [number, number, number][] = []; // the names drawn: a name that would cover one goes above it
        for (const t of this.tracks.values()) {
            if (!this.shows(t.e.n, t.e.id != null)) continue;
            const size = this.size(t);
            const [x, z] = this.at(t, now).map((v) => v + (size - 1) / 2);
            const level = this.drawLevel(t.x1, t.z1, t.level);
            if (!this.floorVisible(level)) continue; // on a floor not drawn
            const ground = this.renderer.getGroundHeight(x + 0.5, z + 0.5, level);
            if (ground === undefined) continue;
            const project = (up: number): [number, number] | null => {
                vec4.set(p, x + 0.5, (ground - up) / 128, z + 0.5, 1);
                vec4.transformMat4(p, p, cam.viewProjMatrix);
                if (p[3] <= 0) return null;
                const sx = ((p[0] / p[3]) * 0.5 + 0.5) * w,
                    sy = (1 - ((p[1] / p[3]) * 0.5 + 0.5)) * h;
                return sx < -60 || sy < -60 || sx > w + 60 || sy > h + 60 ? null : [sx, sy];
            };
            const npc = t.e.id != null;
            // the health bar's and head icons' point: the bar's 5 px and 10 more over the head
            const { head, base } = this.players.heights(t.e.n, t.e.id);
            const top = project((t.e.id === 9018 ? 360 : base) + 15);
            if (!top) continue;
            // the health bar over the head for a few seconds after the last hit, 30 x 5 as the client draws it, 3 px over
            // its point
            const max = t.e.maxHp || 0;
            const barred = max > 0 && this.cycleNow() < t.hitAt + BAR_CYCLES;
            if (barred) {
                const bx = Math.round(top[0] - 15),
                    by = Math.round(top[1] - 3);
                ctx.fillStyle = "#ff0000";
                ctx.fillRect(bx, by, 30, 5);
                ctx.fillStyle = "#00ff00";
                ctx.fillRect(bx, by, Math.round((30 * Math.max(0, t.e.hp ?? 0)) / max), 5);
            }
            // the overhead icons stacked 30 px over it, 25 apart: the skull (439), then the prayer (440)
            const icons = [
                (t.e as any).skull != null && `439_${(t.e as any).skull}`,
                (t.e as any).head != null && `440_${(t.e as any).head}`,
            ].filter(Boolean) as string[];
            icons.forEach((id, k) => {
                const im = this.image(id);
                if (im.complete && im.naturalWidth)
                    ctx.drawImage(
                        im,
                        Math.round(top[0] - 12),
                        Math.round(top[1] - 30 - k * 25),
                    );
            });
            ctx.textAlign = "center";
            ctx.textBaseline = "alphabetic";
            // the name 40 over the head, or 2 px over the top icon (the client's Player Indicators), white (the map's own)
            const named = icons.length ? top : project(head + 40);
            if (!npc && named) {
                const nx = named[0];
                let y = Math.round(icons.length ? named[1] - 30 - 25 * (icons.length - 1) - 2 : named[1]);
                ctx.font = "16px 'OSRS Small', sans-serif";
                const tw = ctx.measureText(this.nameOf(t.e.n)).width;
                const covers = (at: number) =>
                    taken.some(
                        ([bx, by, bw]) =>
                            Math.abs(bx - nx) < (bw + tw) / 2 + 4 && Math.abs(by - at) < 15,
                    );
                // a crowd (a team's respawn room) would stack its names into a tower: past two lifts a name is left out
                let lifts = 0;
                while (covers(y) && lifts <= 2) {
                    y -= 15;
                    lifts++;
                }
                if (lifts <= 2) {
                    taken.push([nx, y, tw]);
                    ctx.fillStyle = "#000";
                    ctx.fillText(this.nameOf(t.e.n), nx + 1, y + 1);
                    ctx.fillStyle = this.colourOf(t.e.n);
                    ctx.fillText(this.nameOf(t.e.n), nx, y);
                }
            }
            // what it said, at the top of its head, in the client's yellow
            const said = t.said && now - t.said.at < 3000 ? project(head) : null;
            if (t.said && said) {
                ctx.font = "16px 'OSRS Bold', sans-serif";
                ctx.fillStyle = "#000";
                ctx.fillText(t.said.text, said[0] + 1, Math.round(said[1]) + 1);
                ctx.fillStyle = "#ffff00";
                ctx.fillText(t.said.text, said[0], Math.round(said[1]));
            }
            // hitsplats: the hitmark sprite (298: miss, hit, poison, ...) with the damage on it, in the client's four slots
            // round the chest (rt4 ScriptRunner: slot 1 20 px up, 2 and 3 10 px up and 15 px to each side)
            const chest = project(t.e.id === 9018 ? 180 : Math.floor(base / 2)); // half the head's height
            // slot by slot, a later slot over an earlier (rt4 ScriptRunner.drawOverheads)
            const hits = t.hits
                .filter((h) => this.showing(h, this.cycleNow()))
                .sort((a, b) => a.slot - b.slot);
            if (!chest || !hits.length) continue;
            ctx.font = "16px 'OSRS Small', sans-serif";
            ctx.textBaseline = "middle";
            hits.forEach((hit) => {
                const im = this.image(
                    `298_${
                        hit.damage > 0 || hit.type > 1 ? Math.min(4, Math.max(1, hit.type)) : 0
                    }`,
                );
                const [dx, dy] = [
                    [0, 0],
                    [0, -20],
                    [-15, -10],
                    [15, -10],
                ][hit.slot];
                const hx = Math.round(chest[0] + dx),
                    hy = Math.round(chest[1] + dy);
                if (im.complete && im.naturalWidth) ctx.drawImage(im, hx - 12, hy - 12);
                ctx.fillStyle = "#000";
                ctx.fillText(String(hit.damage), hx + 1, hy + 2);
                ctx.fillStyle = "#fff";
                ctx.fillText(String(hit.damage), hx, hy + 1);
            });
        }
        if (this.pointer) {
            const [mx, my] = this.pointer;
            let best = 1, text = "";
            for (const {x, y, label} of this.nodes) {
                const ground = this.renderer.getGroundHeight(x, y, 0);
                if (ground === undefined) continue;
                vec4.set(p, x, ground / 128, y, 1);
                vec4.transformMat4(p, p, cam.viewProjMatrix);
                if (p[3] <= 0) continue;
                const sx = (1 + p[0] / p[3]) * w / 2, sy = (1 - p[1] / p[3]) * h / 2;
                const radius = Math.max(9, 1.5 * h * Math.abs(cam.projectionMatrix[5]) / p[3]);
                const d = Math.hypot(sx - mx, sy - my) / radius;
                if (d < best) { best = d; text = label; }
            }
            if (text) {
                ctx.font = "bold 14px sans-serif";
                ctx.textAlign = "left";
                ctx.textBaseline = "middle";
                const width = ctx.measureText(text).width + 18;
                const x = Math.max(0, Math.min(w - width, mx + 14)), y = Math.max(0, my - 34);
                ctx.fillStyle = "#211c16";
                ctx.fillRect(x, y, width, 26);
                ctx.fillStyle = "#ffce73";
                ctx.fillText(text, x + 9, y + 13);
            }
        }
    }
}

// the RL duel's ground: open sand east of the Duel Arena, the fight zone 12 tiles each way of its anchor
// (platform/rl/Duel.ANCHOR, RING), where no zone of the arena's rules in the way; it stands for an arena duel, so a replay
// draws it in the arena's first ring (content/minigame/duel/DuelArenaActivity.DUEL_AREAS[0], no obstacles), the anchor
// at its middle
const RL_DUEL_ANCHOR = [3440, 3140];
const RL_DUEL_RING = 12;
const ARENA_MIDDLE = [3345, 3251];

/** [d]'s places where a map draws them: an instance's (recorded where its copy stood, before the world moved them back)
 *  in the region it copies, and the RL duel's ground in the Duel Arena's ring. */
function placed(d: ReplayBody): void {
    const moves: [(x: number, y: number) => boolean, number, number][] = [];
    const c = d.copy;
    // an instance's tiles: its own regions and those beside it (a copy of two regions or more)
    if (c) moves.push([(x, y) => Math.abs(x - c.x - 32) < 160 && Math.abs(y - c.y - 32) < 160, c.of_x - c.x, c.of_y - c.y]);
    if (d.task === "duel-kits" || d.task === "duel-byok") {
        // Centre the whole recorded bout with one rigid translation.
        const inRing = (x: number, y: number) =>
            Math.max(Math.abs(x - RL_DUEL_ANCHOR[0]), Math.abs(y - RL_DUEL_ANCHOR[1])) <= RL_DUEL_RING + 4;
        let left = Infinity, right = -Infinity, bottom = Infinity, top = -Infinity;
        for (const f of d.frames) for (const e of f.e) if (e && inRing(e.x, e.y)) {
            left = Math.min(left, e.x);
            right = Math.max(right, e.x);
            bottom = Math.min(bottom, e.y);
            top = Math.max(top, e.y);
        }
        if (left <= right) moves.push([inRing, ARENA_MIDDLE[0] - Math.round((left + right) / 2),
            ARENA_MIDDLE[1] - Math.round((bottom + top) / 2)]);
    }
    if (!moves.length) return;
    const move = (o: { x: number; y: number; toX?: number | null; toY?: number | null }) => {
        const m = moves.find(([at]) => at(o.x, o.y));
        if (!m) return;
        o.x += m[1];
        o.y += m[2];
        if (o.toX != null) o.toX += m[1];
        if (o.toY != null) o.toY += m[2];
    };
    for (const f of d.frames) {
        for (const e of f.e) if (e) move(e);
        for (const e of f.n ?? []) move(e);
        for (const p of f.p ?? []) move(p);
    }
}

/** A replay that could not be read, said plainly (the world's own words, or why). */
function unread(message?: string): string {
    return message && !/JSON|fetch/i.test(message)
        ? message
        : "Not kept, or world not answering.";
}
