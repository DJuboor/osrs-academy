// academy: the /live page's renderer. One WebGL scene from the server's cache; a view per tile, each a camera that
// follows a named character (or looks where it is told), drawn into the tile's own canvas at its own rate, so the
// page never holds more than one WebGL context. The page feeds positions each tick; the renderer interpolates
// between ticks and projects world positions for the page's overlays (names, the agent's lines, markers).
//
// Players with a `look` are drawn as the game draws them (Players.ts); the page still names them through the
// overlay hook. Everything the viewer loads (cache, spawns, textures) is loaded once in init().
import { vec4 } from "gl-matrix";
import { registerSerializer } from "threads";

import { Camera, ProjectionType } from "../mapviewer/Camera";
import { fetchCacheList, loadCacheFiles } from "../mapviewer/Caches";
import { MapViewer } from "../mapviewer/MapViewer";
import { WEBGL } from "../mapviewer/MapViewerRenderers";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { fetchNpcSpawns, getNpcSpawnsUrl } from "../mapviewer/data/npc/NpcSpawn";
import { fetchObjSpawns } from "../mapviewer/data/obj/ObjSpawn";
import { renderDataLoaderSerializer } from "../mapviewer/worker/RenderDataLoader";
import { RenderDataWorkerPool } from "../mapviewer/worker/RenderDataWorkerPool";
import { Bzip2 } from "../rs/compression/Bzip2";
import { Gzip } from "../rs/compression/Gzip";
import { checkMobile, isIos, isTouchDevice } from "../util/DeviceUtil";
import { Look, PlayerDraw, Players } from "./Players";

/** An entity on a tick as the server's feeds carry it (the live map's also: whom ([face]) or which tile ([faceAt]) it
 *  faces, its overhead prayer ([head]) and skull, and a player's [combat] and [kind] when its row changes). */
export type Entity = { n: string; x: number; y: number; z: number; dir?: string; anim?: number; hp?: number; maxHp?: number; chat?: string; look?: Look; id?: number; name?: string; target?: string | null; hits?: { damage: number; type: number }[]; gfx?: number; gfxH?: number; gfxD?: number; face?: string | null; faceAt?: [number, number]; head?: number | null; skull?: number | null; combat?: number; kind?: string };
export type FeedTick = { tick: number; t: number; players: Entity[]; npcs?: Entity[] };
/** [of]: the tracked entity the point belongs to (its ring, its bars), which stands on that entity's ground. */
export type Project = (x: number, z: number, y?: number, of?: string) => [number, number] | null;
export type Overlay = (ctx: CanvasRenderingContext2D, view: View, project: Project) => void;
export type ViewOptions = {
    follow?: string | null;
    fps?: number;
    pitch?: number;
    yaw?: number;
    height?: number;
    back?: number;
    ortho?: boolean;
    zoom?: number;
    renderDistance?: number;
    overlay?: Overlay;
    /** false: no roof is ever drawn over the followed character, indoors or out (the planes drawn stop at its own); the
     *  default is the client's rule (roofPlane) */
    roofs?: boolean;
    /** the view's render size in pixels (default 512x334, the game's viewport); the map renders at its own size */
    w?: number;
    h?: number;
};

const TICK_MS = 600;
/** A phone or tablet (rs-world's checks): a phone's browser ends a tab that holds too much, and a 530 map square holds up
 *  to 10 MB of geometry, so it sees a shorter way and drops a square as soon as no view loads it. It runs one worker: each
 *  holds the cache's definitions and builds a square in 100-200 MB of heap, and a second loaded the same squares no
 *  sooner on a phone's view of three or four. */
export const PHONE = isTouchDevice || isIos || checkMobile();
const NO_CACHE = { match: async () => undefined, matchAll: async () => [], put: async () => undefined } as unknown as Cache;

/** A hit as the feed sent it, with when it landed (performance.now()). */
export type Hit = { damage: number; type: number; at: number };
type Track = { x0: number; z0: number; x1: number; z1: number; t1: number; level: number; e: Entity; rot: number; seen: number; anim?: { seq: number; t0: number; hold?: boolean }; hits: Hit[]; hitAt: number; said?: { text: string; at: number }; spot?: { id: number; h: number; t0: number }; keep?: boolean; ms?: number };
// the world's tick, measured from the feed (prod 600 ms, dev 100 ms): a step is walked over one tick

const DEATH = 836; // the player's death animation

export class View {
    readonly ctx: CanvasRenderingContext2D;
    readonly cam: Camera;
    follow: string | null;
    /** a second one to keep in shot: the camera looks between the two and stands back as they part */
    follow2: string | null = null;
    /** the camera's target moved off what it follows, in tiles (a pan) */
    panX = 0;
    panZ = 0;
    /** draw only these entities (a replay's two fighters); null draws everyone */
    only: Set<string> | null = null;
    maxPlane: number | null = null;
    roofs: boolean;
    ground = 0; // the last ground height under the camera's target
    fps: number;
    pitch: number;
    yaw: number;
    height: number;
    back: number;
    renderDistance: number;
    overlay?: Overlay;
    lastDrawn: number = 0;
    w: number;
    h: number;
    // a free camera's target (ortho = the map view looking straight down)
    lookX: number;
    lookZ: number;

    constructor(
        readonly id: number,
        readonly canvas: HTMLCanvasElement,
        o: ViewOptions,
    ) {
        this.ctx = canvas.getContext("2d")!;
        this.follow = o.follow ?? null;
        this.fps = o.fps ?? 15;
        this.pitch = o.pitch ?? -330;
        this.yaw = o.yaw ?? 0;
        this.height = o.height ?? -8; // tiles above the ground, about the game's default zoom
        this.back = o.back ?? 8;
        this.renderDistance = o.renderDistance ?? (PHONE ? 32 : 48);
        this.overlay = o.overlay;
        this.roofs = o.roofs ?? true;
        this.w = o.w ?? 512;
        this.h = o.h ?? 334;
        this.lookX = 3222;
        this.lookZ = 3218;
        this.cam = new Camera(this.lookX, this.height, this.lookZ + this.back, this.pitch, this.yaw);
        if (o.ortho) {
            this.cam.projectionType = ProjectionType.ORTHO;
            this.cam.orthoZoom = o.zoom ?? 15;
            this.cam.pitch = 0;
        }
    }
}

export class AcademyRenderer {
    mapViewer!: MapViewer;
    players?: Players;
    private renderer: any;
    private views: View[] = [];
    private nextId = 1;
    private tracks: Map<string, Track> = new Map();
    private lastTickAt = 0;
    private feedTicks = 0;
    private tickMs = TICK_MS;
    private loop = 0;
    private lastTime = 0;
    private firstRender = true;
    private lastUnload = 0;
    ready = false;
    readonly W = 512;
    readonly H = 334;
    /** The cache's name, once loaded (for the page's title line). */
    cacheName = "";

    /** Loads the cache list from `cachesUrl` (the layer's /caches/), the latest cache in it, the spawns, and starts
     *  the scene. Resolves when the first frame can be drawn; map squares stream in as views need them. */
    async init(opts: { onProgress?: (text: string) => void } = {}): Promise<void> {
        const say = opts.onProgress ?? (() => {});
        Bzip2.initWasm();
        Gzip.initWasm();
        registerSerializer(renderDataLoaderSerializer);
        const workerPool = RenderDataWorkerPool.create(PHONE ? 1 : 4);
        const cacheList = await fetchCacheList();
        if (!cacheList) throw new Error("no caches.json at /caches/");
        const info = cacheList.latest;
        this.cacheName = info.name;
        const [cache, objSpawns, npcSpawns] = await Promise.all([
            loadCacheFiles(info, undefined, (p) => say(`loading the cache, ${((100 * p.current) / p.total) | 0}%`)),
            fetchObjSpawns(),
            fetchNpcSpawns(getNpcSpawnsUrl(info)),
        ]);
        const mapImageCache = typeof caches !== "undefined" ? await caches.open("map-images") : NO_CACHE;
        WebGLMapViewerRenderer.academyLoadNpcs = false; // the squares queued as the viewer is made load without them too
        this.mapViewer = new MapViewer(workerPool, cacheList, objSpawns, npcSpawns, mapImageCache, WEBGL, cache);
        this.mapViewer.init();
        // map squares: the views share the scene, so a view's own pass never unloads (it would drop every square far from
        // its camera: one character underground, 100 squares north of the rest, emptied the scene each frame and every
        // view drew black); squares no view is near go in unloadUnseen
        this.mapViewer.unloadDistance = Infinity;
        // NPCs come from the feed (the world's own, where they are); the viewer's bundled spawn list wanders on its own
        (this.mapViewer.renderer as any).setLoadNpcs(false);
        this.renderer = this.mapViewer.renderer;
        const canvas: HTMLCanvasElement = this.renderer.canvas;
        canvas.width = this.W;
        canvas.height = this.H;
        canvas.style.width = `${this.W}px`;
        canvas.style.height = `${this.H}px`;
        const holder = document.createElement("div");
        holder.style.cssText = `position:fixed;left:0;top:0;width:${this.W}px;height:${this.H}px;opacity:0;pointer-events:none;overflow:hidden;z-index:-1`;
        holder.appendChild(canvas);
        document.body.appendChild(holder);
        await this.renderer.init();
        this.players = new Players(this.mapViewer, (PHONE ? 48 : 192) << 20);
        this.renderer.academyPlayers = this.players;
        say("scene ready");
        this.ready = true;
        this.loop = requestAnimationFrame(this.frame);
    }

    addView(canvas: HTMLCanvasElement, o: ViewOptions = {}): View {
        const v = new View(this.nextId++, canvas, o);
        canvas.width = v.w;
        canvas.height = v.h;
        this.views.push(v);
        return v;
    }

    removeView(v: View): void {
        this.views = this.views.filter((x) => x !== v);
    }

    setFps(v: View, fps: number): void {
        v.fps = Math.max(0, fps);
    }

    setFollow(v: View, name: string | null): void {
        v.follow = name;
    }

    /** The highest plane a view draws (the map's floor); null: the client's roof rule for the followed character. */
    setMaxPlane(v: View, plane: number | null): void {
        v.maxPlane = plane;
    }

    lookAt(v: View, x: number, z: number): void {
        v.lookX = x;
        v.lookZ = z;
    }

    /** A new render size for a view (the map follows its box). */
    setSize(v: View, w: number, h: number): void {
        v.w = Math.max(64, Math.round(w));
        v.h = Math.max(64, Math.round(h));
        v.canvas.width = v.w;
        v.canvas.height = v.h;
    }

    setZoom(v: View, zoom: number): void {
        v.cam.orthoZoom = zoom;
        v.cam.updated = true;
    }

    /** A tick of the feed: every named entity's tile; the renderer walks each one from where it was to where it is
     *  over the next tick. */
    tick(feed: FeedTick): void {
        const now = performance.now();
        if (this.lastTickAt) this.tickMs = Math.min(1200, Math.max(50, 0.8 * this.tickMs + 0.2 * (now - this.lastTickAt)));
        this.lastTickAt = now;
        this.feedTicks++;
        for (const e of [...feed.players, ...(feed.npcs ?? [])]) this.step(e, now);
        // facing: one that is fighting turns to whom it fights (the nearest of that name within a few tiles)
        for (const t of this.tracks.values()) {
            const target = t.e.target;
            if (!target || t.x0 !== t.x1 || t.z0 !== t.z1) continue;
            let best: Track | undefined, d = 6;
            for (const o of this.tracks.values()) {
                if (o === t || (o.e.n !== target && o.e.name !== target)) continue;
                const dd = Math.max(Math.abs(o.x1 - t.x1), Math.abs(o.z1 - t.z1));
                if (dd < d) { d = dd; best = o; }
            }
            if (best && (best.x1 !== t.x1 || best.z1 !== t.z1)) t.rot = Math.round((Math.atan2(-(best.x1 - t.x1), -(best.z1 - t.z1)) * 1024) / Math.PI) & 2047;
        }
        // gone from the feed (dead, logged out, out of every agent's range) for a few ticks: no longer drawn
        for (const [n, t] of this.tracks) if (!t.keep && this.feedTicks - t.seen > 3) this.tracks.delete(n);
    }

    /** One entity's tile this tick: walked to from where it was over the next tick. */
    private step(e: Entity, now: number, keep = false, ms?: number): void {
        // an NPC is drawn as its type's model (the scene's own spawn list is off: these are the world's NPCs)
        if (!e.look && e.id != null) e.look = { npc: e.id };
        const t = this.tracks.get(e.n);
        if (t) {
            const [cx, cz] = this.at(t, now);
            t.x0 = cx;
            t.z0 = cz;
            t.seen = this.feedTicks;
            // a jump (a teleport, a respawn, a new floor) is not walked across the map
            if (Math.abs(e.x - t.x1) + Math.abs(e.y - t.z1) > 4 || e.z !== t.level) { t.x0 = e.x; t.z0 = e.y; }
        } else {
            this.tracks.set(e.n, { x0: e.x, z0: e.y, x1: e.x, z1: e.y, t1: now, level: e.z, e, rot: 0, seen: this.feedTicks, hits: [], hitAt: 0, keep, ms });
            this.shown(this.tracks.get(e.n)!, e, now);
            return;
        }
        this.shown(t, e, now);
        // facing: the way it walks (the client's orientation: 0 south, 512 west, 1024 north, 1536 east)
        if (e.x !== t.x1 || e.y !== t.z1) t.rot = Math.round((Math.atan2(-(e.x - t.x1), -(e.y - t.z1)) * 1024) / Math.PI) & 2047;
        t.x1 = e.x;
        t.z1 = e.y;
        t.t1 = now;
        t.level = e.z;
        t.e = e;
        t.ms = ms;
    }

    /** A replay's tick: its entities (named apart from the live ones), walked over [ms], kept until forgotten (the
     *  feed's ticks do not drop them) and turned to whom they fight. */
    put(entities: Entity[], ms: number): void {
        const now = performance.now();
        for (const e of entities) this.step(e, now, true, ms);
        for (const e of entities) {
            const t = this.tracks.get(e.n), o = e.target ? this.tracks.get(e.target) : undefined;
            if (t && o && t.x0 === t.x1 && t.z0 === t.z1 && (o.x1 !== t.x1 || o.z1 !== t.z1)) t.rot = Math.round((Math.atan2(-(o.x1 - t.x1), -(o.z1 - t.z1)) * 1024) / Math.PI) & 2047;
        }
    }

    /** What this tick showed of an entity: an animation starts (-1 stops one), hits land. */
    private shown(t: Track, e: Entity, now: number): void {
        if (e.anim != null) t.anim = e.anim >= 0 && e.anim < 65535 ? { seq: e.anim, t0: now, hold: e.anim === DEATH } : undefined;
        // a player falls when its hitpoints reach 0 and lies there while they stay 0: the feed's death animation can come a
        // tick after a fight's last frame (a replay ends on the knockout) or never (a fight that ends without the death)
        if (e.hp === 0 && t.e !== e && (t.e.hp ?? 1) > 0 && e.look?.npc == null && t.anim?.seq !== DEATH) t.anim = { seq: DEATH, t0: now, hold: true };
        if (e.hits?.length) {
            for (const h of e.hits) t.hits.push({ damage: h.damage, type: h.type, at: now });
            t.hitAt = now;
        }
        if (t.hits.length) t.hits = t.hits.filter((h) => now - h.at < 1500);
        if (e.chat) t.said = { text: e.chat, at: now };
        if (e.gfx != null) t.spot = e.gfx >= 0 && e.gfx < 65535 ? { id: e.gfx, h: e.gfxH ?? 0, t0: now + (e.gfxD ?? 0) * 20 } : undefined; // its delay is in client cycles
    }

    /** Where a tracked entity is now, in tiles (fractional). */
    position(name: string): { x: number; z: number; level: number; e: Entity; hits: Hit[]; hitAt: number; said?: { text: string; at: number } } | null {
        const t = this.tracks.get(name);
        if (!t) return null;
        const [x, z] = this.at(t, performance.now());
        return { x, z, level: t.level, e: t.e, hits: t.hits, hitAt: t.hitAt, said: t.said };
    }

    entities(): string[] {
        return [...this.tracks.keys()];
    }

    forget(name: string): void {
        this.tracks.delete(name);
    }

    private playerDraws(): PlayerDraw[] {
        const now = performance.now();
        const out: PlayerDraw[] = [];
        for (const t of this.tracks.values()) {
            if (!t.e.look) continue;
            const [x, z] = this.at(t, now);
            const moving = now - t.t1 < this.tickMs * 1.5 && (t.x0 !== t.x1 || t.z0 !== t.z1);
            if (t.anim?.hold && (t.e.hp ?? 0) > 0) t.anim = undefined; // up again (the next fight kits it)
            const level = this.drawLevel(t.x1, t.z1, t.level);
            out.push({ n: t.e.n, look: t.e.look, x, z, level, rotation: t.rot, moving, anim: t.anim });
            if (t.spot && this.players && now >= t.spot.t0) {
                const play = this.players.spotPlay(t.spot.id);
                if (now - t.spot.t0 > play.ms) t.spot = undefined;
                else out.push({ n: t.e.n, look: { spot: t.spot.id, h: t.spot.h }, x, z, level, rotation: 0, moving: false, anim: play.seq >= 0 ? { seq: play.seq, t0: t.spot.t0 } : undefined });
            }
        }
        return out;
    }

    /** The level of the tracked entity nearest a position (0 when none is within a tile), for ground heights. */
    private levelAt(x: number, z: number): number {
        for (const t of this.tracks.values()) if (Math.abs(t.x1 + 0.5 - x) < 1 && Math.abs(t.z1 + 0.5 - z) < 1) return this.drawLevel(t.x1, t.z1, t.level);
        return 0;
    }

    /** The plane whose ground an entity on [level] is drawn on: the client's bridge rule, a tile with setting 2 on
     *  plane 1 carries its ground one plane up (the Duel Arena's rings are one: drawn on plane 0, the fighters stood
     *  under the floor). */
    private drawLevel(x: number, z: number, level: number): number {
        if (level >= 3) return level;
        const sq: any = (this.renderer as any).mapManager?.getMap(Math.floor(x / 64), Math.floor(z / 64));
        try {
            return sq?.getTileRenderFlag && (sq.getTileRenderFlag(1, x & 63, z & 63) & 2) !== 0 ? level + 1 : level;
        } catch {
            return level;
        }
    }

    private at(t: Track, now: number): [number, number] {
        const f = Math.min(1, Math.max(0, (now - t.t1) / (t.ms ?? this.tickMs)));
        return [t.x0 + (t.x1 - t.x0) * f, t.z0 + (t.z1 - t.z0) * f];
    }

    private frame = (time: number): void => {
        this.loop = requestAnimationFrame(this.frame);
        if (time - this.lastUnload > (PHONE ? 1000 : 5000)) {
            this.lastUnload = time;
            this.unloadUnseen();
        }
        const dt = this.lastTime ? time - this.lastTime : 16;
        this.lastTime = time;
        const due = this.views.filter((v) => v.fps > 0 && time - v.lastDrawn >= 1000 / v.fps);
        if (!due.length) return;
        this.renderer.stats.update(time);
        const draws = this.playerDraws();
        for (const v of due) {
            // a view that draws only some (a replay's fighters) leaves the live world's characters out
            this.players?.set(v.only ? draws.filter((d) => v.only!.has(d.n ?? "")) : draws);
            this.place(v);
            this.mapViewer.camera = v.cam;
            this.mapViewer.renderDistance = v.renderDistance;
            v.cam.updated = true;
            v.cam.updatedPosition = true;
            const canvas: HTMLCanvasElement = this.renderer.canvas;
            let resized = this.firstRender;
            if (canvas.width !== v.w || canvas.height !== v.h) {
                // one hidden canvas for every view: it takes the size of the view it draws (tiles share 512x334)
                canvas.width = v.w;
                canvas.height = v.h;
                canvas.style.width = `${v.w}px`;
                canvas.style.height = `${v.h}px`;
                (canvas.parentElement as HTMLElement).style.width = `${v.w}px`;
                (canvas.parentElement as HTMLElement).style.height = `${v.h}px`;
                this.renderer.onResize(v.w, v.h);
                resized = true;
            }
            // the planes drawn: the map's chosen floor, or the followed character's plane (the roofs over it hidden)
            (this.renderer as any).academyMaxPlane = v.maxPlane ?? this.roofPlane(v);
            this.renderer.render(time, dt, resized);
            this.firstRender = false;
            v.ctx.drawImage(canvas, 0, 0, v.w, v.h);
            if (v.overlay) v.overlay(v.ctx, v, (x, z, y = -1, of) => this.project(v, x, y, z, of));
            v.lastDrawn = time;
        }
        this.renderer.onFrameEnd();
    };

    /** Map squares no view loads go: on a phone those outside every view's render distance (the squares MapManager
     *  loads for it), elsewhere those a square further still, so a camera that turns back finds them. */
    private unloadUnseen(): void {
        const mm: any = (this.renderer as any).mapManager;
        if (!mm) return;
        for (const sq of [...mm.mapSquares.values()]) {
            const near = this.views.some((v) => {
                if (PHONE) {
                    const x = v.cam.pos[0], z = v.cam.pos[2], d = v.renderDistance;
                    return sq.mapX >= Math.floor((x - d) / 64) && sq.mapX < Math.ceil((x + d) / 64) && sq.mapY >= Math.floor((z - d) / 64) && sq.mapY < Math.ceil((z + d) / 64);
                }
                const r = Math.ceil(v.renderDistance / 64) + 1;
                return Math.abs(sq.mapX - Math.floor(v.cam.pos[0] / 64)) <= r && Math.abs(sq.mapY - Math.floor(v.cam.pos[2] / 64)) <= r;
            });
            if (!near) mm.removeMap(sq.mapX, sq.mapY);
        }
    }

    private place(v: View): void {
        const cam = v.cam;
        if (cam.projectionType === ProjectionType.ORTHO) {
            cam.pos[0] = v.lookX;
            cam.pos[1] = -200;
            cam.pos[2] = v.lookZ;
            cam.pitch = -512;
            cam.yaw = v.yaw;
            return;
        }
        let x = v.lookX, z = v.lookZ, k = 1;
        if (v.follow) {
            const p = this.position(v.follow), q = v.follow2 ? this.position(v.follow2) : null;
            if (p && q && q.level === p.level) {
                // both in shot: look between them, standing back further as they part (beyond ~8 tiles apart)
                x = (p.x + q.x) / 2 + 0.5;
                z = (p.z + q.z) / 2 + 0.5;
                k = Math.max(1, Math.hypot(p.x - q.x, p.z - q.z) / 8);
            } else if (p) {
                x = p.x + 0.5;
                z = p.z + 0.5;
            }
            if (p) {
                v.lookX = x;
                v.lookZ = z;
            }
        }
        x += v.panX;
        z += v.panZ;
        // stand back along the view direction so the camera looks at the target from its height (the camera's
        // forward: Camera.update's yaw, roll and pitch applied to -z; y grows downward)
        const p = (v.pitch * Math.PI) / 1024, a = ((v.yaw - 1024) * Math.PI) / 1024;
        const fx = -Math.cos(p) * Math.sin(a), fy = -Math.sin(p), fz = -Math.cos(p) * Math.cos(a);
        const dist = (fy > 0.05 ? -v.height / fy : v.back) * k;
        cam.pos[0] = x - fx * dist;
        // the ground under the target; until its map square loads, the last height seen (0 would put the camera
        // inside a mountain)
        if (this.squareLoaded(x, z)) v.ground = this.groundY(x, z, this.levelAt(x, z));
        cam.pos[1] = v.height * k + v.ground;
        cam.pos[2] = z - fz * dist;
        cam.pitch = v.pitch;
        cam.yaw = v.yaw;
    }

    /** The client's rule for the roofs: the planes above the followed character go only while the tile it stands on
     *  is under a roof (the tile setting 4); outside, everything is drawn (a bridge or the Grand Exchange's upper
     *  plane included). A view without roofs draws up to the character's own plane wherever it stands. */
    private roofPlane(v: View): number {
        const p = v.follow ? this.position(v.follow) : null;
        if (!p) return v.roofs ? 3 : 0;
        const x = Math.floor(p.x), z = Math.floor(p.z);
        const sq: any = (this.renderer as any).mapManager?.getMap(Math.floor(x / 64), Math.floor(z / 64));
        if (!sq?.getTileRenderFlag) return v.roofs ? 3 : p.level;
        try {
            // a bridge tile (setting 2 on plane 1) carries its ground one plane up, so that plane counts as the character's
            const level = p.level < 3 && (sq.getTileRenderFlag(1, x & 63, z & 63) & 2) !== 0 ? p.level + 1 : p.level;
            return !v.roofs || (sq.getTileRenderFlag(p.level, x & 63, z & 63) & 4) !== 0 ? level : 3;
        } catch {
            return v.roofs ? 3 : p.level;
        }
    }

    private squareLoaded(x: number, z: number): boolean {
        return !!(this.renderer as any).mapManager?.getMap(Math.floor(x / 64), Math.floor(z / 64))?.academyHeights;
    }

    /** The ground's height (tiles, negative up) at a world position, from the loaded map square's heightmap; 0 where
     *  no square is loaded. Interpolated like the shader (height-map.glsl). */
    groundY(x: number, z: number, level: number = 0): number {
        const mapX = Math.floor(x / 64), mapY = Math.floor(z / 64);
        const sq: any = (this.renderer as any).mapManager?.getMap(mapX, mapY);
        const h: Int16Array | undefined = sq?.academyHeights;
        if (!h) return 0;
        const size = 64 + 12, lx = (x - mapX * 64) * 128, lz = (z - mapY * 64) * 128;
        const tx = Math.floor(lx / 128), tz = Math.floor(lz / 128), ox = lx - tx * 128, oz = lz - tz * 128;
        const at = (ix: number, iz: number) => h[(level & 3) * size * size + (6 + iz) * size + 6 + ix] * 8;
        const d0 = (at(tx, tz) * (128 - ox) + at(tx + 1, tz) * ox) / 128;
        const d1 = (at(tx, tz + 1) * (128 - ox) + at(tx + 1, tz + 1) * ox) / 128;
        return -((d0 * (128 - oz) + d1 * oz) / 128) / 128;
    }

    /** A world position (tiles; y above the ground there, negative up: -1 is about head height) to the view's
     *  pixels, or null when behind the camera. Valid after the view was drawn this frame. */
    private project(v: View, x: number, y: number, z: number, of?: string): [number, number] | null {
        // an entity's own points take its plane: the nearest-entity search goes by the tile it walks to, which a point
        // beside it, or it mid-step, is too far from (a fighter's ring fell to the floor under the arena as it walked)
        const t = of ? this.tracks.get(of) : undefined;
        const p = vec4.fromValues(x, y + this.groundY(x, z, t ? this.drawLevel(t.x1, t.z1, t.level) : this.levelAt(x, z)), z, 1);
        vec4.transformMat4(p, p, v.cam.viewProjMatrix);
        if (p[3] <= 0) return null;
        const nx = p[0] / p[3], ny = p[1] / p[3];
        return [(nx * 0.5 + 0.5) * v.w, (1 - (ny * 0.5 + 0.5)) * v.h];
    }
}
