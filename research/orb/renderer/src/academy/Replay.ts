// academy: a League replay on the website's map (/map?replay=<id>&world=<w>), in place of the live feed. The world kept
// every tick of it (its fighters as the feed draws them, any NPCs in it, each fighter's kit when it changed); here it
// plays tick by tick at ¼× to 2× as the orb's Fights page plays one (research/orb/web/fights.js): the fighters walk,
// animate, take hitsplats (the hitmark sprite 298), show their health bars and overhead prayers and play their spot
// animations as AcademyRenderer's tracks do, and the camera holds the fight from the side (the orb's two-fighter camera,
// cam.side) as the live map's orbit: turning it circles the fight, the wheel changes the distance, moving it lets go.
import { vec4 } from "gl-matrix";

import { MapViewer } from "../mapviewer/MapViewer";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { Scene } from "../rs/scene/Scene";
import { SceneBuilder } from "../rs/scene/SceneBuilder";
import { Entity } from "./AcademyRenderer";
import { placeOrbit } from "./LiveMap";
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
};
/** One tick: the players as the feed drew them, the NPCs in a boss replay, and the kits that changed. */
export type Frame = {
    t: number;
    e: (Entity | null)[];
    n?: Entity[];
    k?: Record<string, Kit> | null;
};
export type ReplayBody = {
    id: string;
    a?: string;
    b?: string;
    winner?: string | null;
    kind?: string;
    kit_name?: string;
    title?: string;
    x?: number;
    y?: number;
    z?: number;
    end?: number;
    frames: Frame[];
    ratings?: Record<string, number>;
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

/** Each side's colour (a red, b blue, as the orb's Fights page), and an NPC's in the log. */
export const SIDE_COLOURS = ["#f2555a", "#5aa8f2", "#5ad27a", "#f2c84b", "#c27af2", "#f28f4b"];
export const NPC_COLOUR = "#ffff00";
const TICK_MS = 600;
const DEATH = 836; // the player's death animation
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
const COUNT = ["3", "2", "1", "FIGHT!"];
const HEAD = 2.05; // tiles above the ground the health bar sits (an NPC's lower)

type Hit = { damage: number; type: number; at: number };
type Track = {
    x0: number;
    z0: number;
    x1: number;
    z1: number;
    t1: number;
    level: number;
    e: Entity;
    rot: number;
    anim?: { seq: number; t0: number; hold?: boolean };
    hits: Hit[];
    hitAt: number;
    said?: { text: string; at: number };
    spot?: { id: number; h: number; t0: number };
};

const key = (s: string | null | undefined) =>
    String(s ?? "")
        .toLowerCase()
        .replace(/ /g, "_");
const title = (k: string) =>
    k
        .split("_")
        .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
        .join(" ");
const a = (name: string) => (/^[aeiou]/i.test(name) ? "an " : "a ") + name.toLowerCase();

/** The kit of each side at every tick (a frame carries a kit only when it changed). */
export function kitsAt(frames: Frame[], names: string[]): (Kit | null)[][] {
    const out: (Kit | null)[][] = [];
    for (const f of frames) {
        const was = out[out.length - 1];
        out.push(names.map((n, s) => f.k?.[n] || was?.[s] || null));
    }
    return out;
}

/** What each side did, tick by tick, read from its kit (fights.js events()). */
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

export class Replay {
    body?: ReplayBody;
    error = "";
    /** Bumped on any change the panels show. */
    version = 0;
    /** The tick shown, and how it plays. */
    i = 0;
    playing = false;
    speed = 1;
    /** The fighters (players), a and b first, and their kits, what they did and the fight's log. */
    sides: string[] = [];
    kitAt: (Kit | null)[][] = [];
    events: ReplayEvent[] = [];
    log: LogLine[] = [];
    /** The camera holds the fight (until moved by hand). */
    held = true;
    /** Roofs drawn (the map's switch): off, none above the first fighter's plane. */
    roofs = true;

    private tracks = new Map<string, Track>();
    private wait = 0; // ms into the current tick
    private turned = false;
    private orbit = DISTANCE;
    private lastYaw?: number;
    private shownYaw = 0;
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
    ) {}

    private get renderer(): WebGLMapViewerRenderer {
        return this.mapViewer.renderer as WebGLMapViewerRenderer;
    }

    get frames(): Frame[] {
        return this.body?.frames ?? [];
    }

    get tickMs(): number {
        return this.body?.tickMs || TICK_MS;
    }

    async load(): Promise<void> {
        try {
            const r = await fetch(
                `/api/league/replay?world=${this.world}&id=${encodeURIComponent(this.id)}`,
            );
            const d = await r.json();
            if (!r.ok || !d?.frames?.length)
                throw new Error(d?.error || "That replay could not be read.");
            this.body = d;
        } catch (e: any) {
            this.error = unread(e?.message);
            this.version++;
            return;
        }
        const seen: string[] = [];
        for (const n of [this.body!.a, this.body!.b])
            if (n && this.frames.some((f) => f.e.some((e) => e?.n === n))) seen.push(n);
        for (const f of this.frames)
            for (const e of f.e) if (e && !seen.includes(e.n)) seen.push(e.n);
        this.sides = seen;
        this.kitAt = kitsAt(this.frames, seen);
        this.events = events(this.frames, this.kitAt, seen);
        this.log = this.lines();
        const looks = this.frames[0].e.filter((e): e is Entity => !!e?.look).map((e) => e.look!);
        for (const e of this.frames[0].n ?? []) if (e.id != null) looks.push({ npc: e.id });
        this.players.prepare(looks);
        this.show(0);
        this.version++;
    }

    start(): void {
        this.renderer.academyLive = this;
        this.renderer.academyHoldMaps = true; // until the camera stands at the fight: its squares load first
        window.addEventListener("keydown", this.onKey);
    }

    stop(): void {
        if (this.renderer.academyLive === this) this.renderer.academyLive = undefined;
        this.renderer.academyHoldMaps = false;
        this.renderer.academyTurnOnly = false;
        window.removeEventListener("keydown", this.onKey);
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
        this.i = to;
        this.wait = 0;
        const fr = this.frames[this.i];
        const now = performance.now(),
            ms = this.tickMs / this.speed;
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
                this.step({ ...e, chat: undefined, head: head(e) } as Entity, now, ms);
            }
        for (const e of fr.n ?? []) {
            here.add(e.n);
            this.step(
                { ...e, look: e.look ?? (e.id != null ? { npc: e.id } : undefined) },
                now,
                ms,
            );
        }
        for (const k of [...this.tracks.keys()]) if (!here.has(k)) this.tracks.delete(k);
        // facing: one standing still turns to whom it fights
        for (const t of this.tracks.values()) {
            if (t.x0 !== t.x1 || t.z0 !== t.z1 || !t.e.target) continue;
            const o = [...this.tracks.entries()].find(
                ([k, x]) => x !== t && (k === key(t.e.target) || key(x.e.name) === key(t.e.target)),
            )?.[1];
            if (o && (o.x1 !== t.x1 || o.z1 !== t.z1))
                t.rot =
                    Math.round((Math.atan2(-(o.x1 - t.x1), -(o.z1 - t.z1)) * 1024) / Math.PI) &
                    2047;
        }
        this.version++;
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
        this.show(i);
    }

    setSpeed(x: number): void {
        this.speed = x;
        this.version++;
    }

    /** Puts the camera back on the fight, from the side. */
    hold(): void {
        this.held = true;
        this.turned = false;
        this.orbit = DISTANCE;
        this.mapViewer.camera.pitch = PITCH;
        this.version++;
    }

    private onKey = (e: KeyboardEvent) => {
        const tag = (e.target as HTMLElement)?.tagName;
        if (
            !this.body ||
            tag === "INPUT" ||
            tag === "SELECT" ||
            tag === "TEXTAREA" ||
            e.metaKey ||
            e.ctrlKey ||
            e.altKey
        )
            return;
        if (e.key === " ") {
            e.preventDefault();
            this.toggle();
        } else if (e.key === ".") this.stepBy(1);
        else if (e.key === ",") this.stepBy(-1);
    };

    /** The fight's log: what each did (events) and the hits each landed, a tick's hits on one line. */
    private lines(): LogLine[] {
        const out: LogLine[] = this.events.map((e) => ({
            i: e.i,
            s: e.s,
            who: this.sides[e.s],
            text: e.text,
        }));
        this.frames.forEach((fr, i) => {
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
                const k = by.id != null ? `#${by.name}` : by.n;
                dealt.set(k, [...(dealt.get(k) ?? []), ...e.hits.map((h) => h.damage)]);
            }
            for (const [k, hits] of dealt) {
                const s = k.startsWith("#") ? -1 : this.sides.indexOf(k);
                const spec = out.find(
                    (l) => l.i === i && l.s === s && s >= 0 && l.text.startsWith("special attack"),
                );
                const said = hits.every((h) => h === 0) ? "missed" : `hit ${hits.join(", ")}`;
                if (spec) spec.text += `: ${hits.join(", ")}`;
                else out.push({ i, s, who: k.startsWith("#") ? k.slice(1) : k, text: said });
            }
        });
        return out.sort((x, y) => x.i - y.i);
    }

    // ---- the entities (AcademyRenderer's tracks) ----

    private step(e: Entity, now: number, ms: number): void {
        const t = this.tracks.get(e.n);
        if (!t) {
            const n: Track = {
                x0: e.x,
                z0: e.y,
                x1: e.x,
                z1: e.y,
                t1: now,
                level: e.z,
                e,
                rot: 0,
                hits: [],
                hitAt: 0,
            };
            this.tracks.set(e.n, n);
            this.shown(n, e, now);
            return;
        }
        const [cx, cz] = this.at(t, now, ms);
        t.x0 = cx;
        t.z0 = cz;
        // a jump (a seek, a teleport, a new floor) is not walked across the map
        if (Math.abs(e.x - t.x1) + Math.abs(e.y - t.z1) > 4 || e.z !== t.level) {
            t.x0 = e.x;
            t.z0 = e.y;
        }
        this.shown(t, e, now);
        // facing: the way it walks (the client's orientation: 0 south, 512 west, 1024 north, 1536 east)
        if (e.x !== t.x1 || e.y !== t.z1)
            t.rot = Math.round((Math.atan2(-(e.x - t.x1), -(e.y - t.z1)) * 1024) / Math.PI) & 2047;
        t.x1 = e.x;
        t.z1 = e.y;
        t.t1 = now;
        t.level = e.z;
        t.e = e;
    }

    /** What this tick showed of an entity: an animation starts (-1 stops one), hits land, a spot animation plays. */
    private shown(t: Track, e: Entity, now: number): void {
        // one at 0 hitpoints holds the last pose of what it does (its death: a boss's or a player's), never stands again
        if (e.anim != null)
            t.anim =
                e.anim >= 0 && e.anim < 65535
                    ? { seq: e.anim, t0: now, hold: e.anim === DEATH || e.hp === 0 }
                    : undefined;
        // a player falls when its hitpoints reach 0 and lies there while they stay 0 (a replay ends on the knockout)
        if (
            e.hp === 0 &&
            t.e !== e &&
            (t.e.hp ?? 1) > 0 &&
            e.look?.npc == null &&
            t.anim?.seq !== DEATH
        )
            t.anim = { seq: DEATH, t0: now, hold: true };
        if (t.anim?.hold && (e.hp ?? 0) > 0) t.anim = undefined; // up again (stepped back before the knockout)
        t.hits = e.hits?.length
            ? e.hits.map((h) => ({ damage: h.damage, type: h.type, at: now }))
            : t.hits.filter((h) => now - h.at < 1500);
        if (e.hits?.length) t.hitAt = now;
        if (e.gfx != null)
            t.spot =
                e.gfx >= 0 && e.gfx < 65535
                    ? { id: e.gfx, h: e.gfxH ?? 0, t0: now + (e.gfxD ?? 0) * 20 }
                    : undefined; // its delay is in client cycles
    }

    private at(t: Track, now: number, ms = this.tickMs / this.speed): [number, number] {
        const f = Math.min(1, Math.max(0, (now - t.t1) / ms));
        return [t.x0 + (t.x1 - t.x0) * f, t.z0 + (t.z1 - t.z0) * f];
    }

    private draws(now: number): PlayerDraw[] {
        const out: PlayerDraw[] = [];
        const ms = this.tickMs / this.speed;
        for (const t of this.tracks.values()) {
            const look = t.e.look;
            if (!look) continue;
            const [x, z] = this.at(t, now, ms);
            const moving = now - t.t1 < ms * 1.5 && (t.x0 !== t.x1 || t.z0 !== t.z1);
            // two tiles in a tick is a run, as the live map's walkers
            const run = Math.max(Math.abs(t.x1 - t.x0), Math.abs(t.z1 - t.z0)) > 1.5;
            const level = this.drawLevel(t.x1, t.z1, t.level);
            out.push({ n: t.e.n, look, x, z, level, rotation: t.rot, moving, run, anim: t.anim });
            if (t.spot && now >= t.spot.t0) {
                const play = this.players.spotPlay(t.spot.id);
                if (now - t.spot.t0 > play.ms) t.spot = undefined;
                else
                    out.push({
                        n: t.e.n,
                        look: { spot: t.spot.id, h: t.spot.h } as Look,
                        x,
                        z,
                        level,
                        rotation: t.rot, // a slash faces the way its maker does
                        moving: false,
                        anim: play.seq >= 0 ? { seq: play.seq, t0: t.spot.t0 } : undefined,
                    });
            }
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
        const t = this.tracks.get(this.sides[0]);
        if (!t) return this.roofs ? 3 : 0;
        if (!this.roofs) return this.drawLevel(t.x1, t.z1, t.level);
        const sq: any = this.renderer.mapManager.getMap(
            Math.floor(t.x1 / 64),
            Math.floor(t.z1 / 64),
        );
        try {
            return sq && (sq.getTileRenderFlag(t.level, t.x1 & 63, t.z1 & 63) & 4) !== 0
                ? this.drawLevel(t.x1, t.z1, t.level)
                : 3;
        } catch {
            return 3;
        }
    }

    // ---- the camera ----

    /** The middle of the fight (the players, and the NPCs within a few tiles of them), how far apart they are, its plane,
     *  and the two whose side the camera takes. */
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
        const people = this.sides.map((n) => this.tracks.get(n)).filter((t): t is Track => !!t);
        if (!people.length) return undefined;
        const level = people[0].level;
        const pts = people.filter((t) => t.level === level).map((t) => this.at(t, now));
        for (const t of this.tracks.values()) {
            if (t.e.id == null || t.level !== level) continue;
            const half = (this.size(t) - 1) / 2; // an NPC of n tiles stands centred on its n x n
            const p = this.at(t, now).map((v) => v + half) as [number, number];
            if (pts.some(([x, z]) => Math.max(Math.abs(x - p[0]), Math.abs(z - p[1])) <= 8))
                pts.push(p);
        }
        const xs = pts.map((p) => p[0]),
            zs = pts.map((p) => p[1]);
        const x = (Math.min(...xs) + Math.max(...xs)) / 2,
            z = (Math.min(...zs) + Math.max(...zs)) / 2;
        const spread = Math.hypot(
            Math.max(...xs) - Math.min(...xs),
            Math.max(...zs) - Math.min(...zs),
        );
        return { x: x + 0.5, z: z + 0.5, level, spread, p: pts[0], q: pts[1] };
    }

    private placeCamera(now: number, wheel: number): boolean {
        const f = this.fight(now);
        if (!f) return false;
        const cam = this.mapViewer.camera;
        if (!this.placed) {
            this.placed = true;
            cam.pitch = PITCH;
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
        // side-on to the two (one left, one right, nobody behind the other's bars and splats), the short way round
        if (!this.turned && f.p && f.q && (f.p[0] !== f.q[0] || f.p[1] !== f.q[1])) {
            const yaw =
                ((Math.atan2(-(f.q[1] - f.p[1]), f.q[0] - f.p[0]) * 1024) / Math.PI + 1024 + 2048) %
                2048;
            const flip = (yaw + 1024) % 2048,
                d = (y: number) =>
                    Math.min(Math.abs(y - this.shownYaw), 2048 - Math.abs(y - this.shownYaw));
            this.shownYaw = d(yaw) <= d(flip) ? yaw : flip;
            cam.yaw = Math.round(this.shownYaw);
        }
        cam.pitch = Math.min(Math.max(cam.pitch, MIN_PITCH), MAX_PITCH);
        const ground = this.ground(
            f.x,
            f.z,
            this.drawLevel(Math.floor(f.x), Math.floor(f.z), f.level),
        );
        const distance = this.orbit * Math.max(1, f.spread / 8);
        // no higher than the camera may go (where the world stops drawing): a shorter orbit at a steep pitch
        const down = Math.max(Math.sin((-cam.pitch * Math.PI) / 1024), 0.05);
        placeOrbit(
            cam,
            f.x,
            (ground - PIVOT) / 128,
            f.z,
            Math.min(distance, (this.renderer.maxCameraHeight + PIVOT / 128) / down),
        );
        this.lastYaw = cam.yaw;
        this.renderer.academyHoldMaps = false;
        return took;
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
        if (n && this.playing) {
            this.wait += Math.min(deltaTime, 250) * this.speed;
            if (this.wait >= this.tickMs) {
                if (this.i >= n - 1) {
                    this.playing = false;
                    this.version++;
                } else this.show(this.i + 1);
            }
        }
        if (n) this.countdown(now);
        if (this.held && moved) {
            this.held = false;
            this.version++;
        }
        const took = this.held ? this.placeCamera(now, wheelDelta) : false;
        if (!this.held) this.lastYaw = undefined;
        this.renderer.academyTurnOnly = this.held;
        this.renderer.academyMaxPlane = this.roofPlane();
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

    /** The plane the minimap draws: the fight's. */
    minimapLevel(): number {
        return this.tracks.get(this.sides[0])?.level ?? this.body?.z ?? 0;
    }

    /** The minimap's dots: the fighters white, the NPCs yellow. */
    dots(reach: number): [number, number, string][] {
        const [cx, cz] = this.lookAt();
        const now = performance.now();
        const out: [number, number, string][] = [];
        for (const t of this.tracks.values()) {
            const [x, z] = this.at(t, now);
            if (Math.abs(x - cx) <= reach && Math.abs(z - cz) <= reach)
                out.push([x, z, t.e.id != null ? "#ffff00" : "#ffffff"]);
        }
        return out;
    }

    /** An entity's size in tiles (an NPC's type's). */
    private size(t: Track): number {
        return t.e.id != null ? this.mapViewer.npcTypeLoader.load(t.e.id).size || 1 : 1;
    }

    /** A side's or NPC's shown name. */
    nameOf(k: string): string {
        return k.startsWith("#") ? k.slice(1) : title(k);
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
            const size = this.size(t);
            const [x, z] = this.at(t, now).map((v) => v + (size - 1) / 2);
            const level = this.drawLevel(t.x1, t.z1, t.level);
            const ground = this.renderer.getGroundHeight(x + 0.5, z + 0.5, level);
            if (ground === undefined) continue;
            const project = (up: number): [number, number] | null => {
                vec4.set(p, x + 0.5, ground / 128 - up, z + 0.5, 1);
                vec4.transformMat4(p, p, cam.viewProjMatrix);
                if (p[3] <= 0) return null;
                const sx = ((p[0] / p[3]) * 0.5 + 0.5) * w,
                    sy = (1 - ((p[1] / p[3]) * 0.5 + 0.5)) * h;
                return sx < -60 || sy < -60 || sx > w + 60 || sy > h + 60 ? null : [sx, sy];
            };
            const npc = t.e.id != null;
            const top = project(npc ? 0.9 + 0.6 * size : HEAD); // a big NPC's bar over its head, not its chest
            if (!top) continue;
            // the health bar over the head for a few seconds after the last hit, 30 x 5 as the client draws it
            const max = t.e.maxHp || 0;
            const barred = max > 0 && now - t.hitAt < 5000;
            if (barred) {
                const bx = Math.round(top[0] - 15),
                    by = Math.round(top[1] - 18);
                ctx.fillStyle = "#ff0000";
                ctx.fillRect(bx, by, 30, 5);
                ctx.fillStyle = "#00ff00";
                ctx.fillRect(bx, by, Math.round((30 * Math.max(0, t.e.hp ?? 0)) / max), 5);
            }
            // the overhead icons stacked over it: the skull (439), then the prayer (440)
            const icons = [
                (t.e as any).skull != null && `439_${(t.e as any).skull}`,
                (t.e as any).head != null && `440_${(t.e as any).head}`,
            ].filter(Boolean) as string[];
            icons.forEach((id, k) => {
                const im = this.image(id);
                if (im.complete && im.naturalWidth)
                    ctx.drawImage(
                        im,
                        Math.round(top[0] - im.naturalWidth / 2),
                        Math.round(top[1] - 45 - k * 25),
                    );
            });
            ctx.textAlign = "center";
            ctx.textBaseline = "alphabetic";
            // the name over it all, white (the map's own), and what is said above the name in the client's yellow
            let y = Math.round(top[1] - (icons.length ? 24 + icons.length * 25 : barred ? 24 : 8));
            if (!npc) {
                ctx.font = "16px 'OSRS Small', sans-serif";
                const tw = ctx.measureText(this.nameOf(t.e.n)).width;
                const covers = (at: number) =>
                    taken.some(
                        ([bx, by, bw]) =>
                            Math.abs(bx - top[0]) < (bw + tw) / 2 + 4 && Math.abs(by - at) < 15,
                    );
                while (covers(y)) y -= 15;
                taken.push([top[0], y, tw]);
                ctx.fillStyle = "#000";
                ctx.fillText(this.nameOf(t.e.n), top[0] + 1, y + 1);
                ctx.fillStyle = SIDE_COLOURS[this.sides.indexOf(t.e.n)] ?? "#ffffff";
                ctx.fillText(this.nameOf(t.e.n), top[0], y);
                y -= 16;
            }
            if (t.said && now - t.said.at < 3000) {
                ctx.font = "16px 'OSRS Bold', sans-serif";
                ctx.fillStyle = "#000";
                ctx.fillText(t.said.text, top[0] + 1, y + 1);
                ctx.fillStyle = "#ffff00";
                ctx.fillText(t.said.text, top[0], y);
            }
            // hitsplats: the hitmark sprite (298: miss, hit, poison, ...) with the damage on it, up to four around the chest
            const chest = project(npc ? 0.6 * size : 1.0);
            if (!chest || !t.hits.length) continue;
            ctx.font = "16px 'OSRS Small', sans-serif";
            ctx.textBaseline = "middle";
            t.hits.slice(-4).forEach((hit, k) => {
                const im = this.image(
                    `298_${
                        hit.damage > 0 || hit.type > 1 ? Math.min(4, Math.max(1, hit.type)) : 0
                    }`,
                );
                const [dx, dy] = [
                    [0, 0],
                    [0, -14],
                    [-12, -7],
                    [12, -7],
                ][k];
                const hx = Math.round(chest[0] + dx),
                    hy = Math.round(chest[1] + dy);
                if (im.complete && im.naturalWidth) ctx.drawImage(im, hx - 12, hy - 12);
                ctx.fillStyle = "#000";
                ctx.fillText(String(hit.damage), hx + 1, hy + 2);
                ctx.fillStyle = "#fff";
                ctx.fillText(String(hit.damage), hx, hy + 1);
            });
        }
    }
}

/** A replay that could not be read, said plainly (the world's own words, or why). */
function unread(message?: string): string {
    return message && !/JSON|fetch/i.test(message)
        ? message
        : "That replay is not kept, or its world is not answering.";
}
