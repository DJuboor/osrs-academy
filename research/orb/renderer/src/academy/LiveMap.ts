// academy: the website's live map (/map), on the viewer's own app as rs-world builds it. The world's players come from
// the site's delayed feed (/api/map/players: frames a second or so apart, five minutes behind), played back here in
// order; between two frames a player walks or runs along the tiles between, handed to the client's own motion (Motion)
// a step a tick (two running) as the world sent them, so it walks, turns and animates as the game draws it; only a jump
// past TELEPORT tiles or onto another plane is a teleport. Following someone is rs-world's orbit camera: turning it circles them, the wheel or a pinch changes the
// distance, and moving it yourself lets them go.
import { vec4 } from "gl-matrix";

import { Camera } from "../mapviewer/Camera";
import { MapViewer } from "../mapviewer/MapViewer";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { MotionTypes, Mover } from "./Motion";
import { Look, PlayerDraw, Players } from "./Players";
import { clientFov } from "./Replay";

/** A player's row from the feed: its key, shown name, kind (people, ai, rl, bots), combat level and look. */
export type Row = { n: string; name: string; kind?: string; combat?: number; look?: Look };
/** A world the map shows, with who plays there now. */
export type MapWorld = { id: number; name: string; online: boolean; players: number; kinds: Record<string, number>; hiscores: boolean; tickMs?: number };
/** Everyone in the world, where they are: [key, x, z, plane]. */
export type RosterEntry = [string, number, number, number];
export type FeedStatus = "connecting" | "open" | "closed";

const PLAY_BEHIND = 2500; // ms behind the newest frame the playback runs, so the next frame is in hand when it is due
const POLL_MS = 4000;
const ROOFS_KEY = "academy.roofs"; // the roofs switch, kept between visits
const ROSTER_MS = 10000; // how often a poll asks where everyone is (the list, the world map's dots); while the map is open, every poll
const WORLDS_MS = 30000;
const TELEPORT = 10; // tiles: a step further than this, or onto another plane, is a teleport, not walked
const MAX_ROUTE = 24; // steps queued past this are a teleport too (a player who fell far behind)
const FORGET_FRAMES = 3; // frames a player may be missing (out of the area asked for) before it is no longer drawn
const DEFAULT_TICK_MS = 600;
const CYCLE_MS = 20; // the client's cycle

// rs-world's orbit: around the player's chest, from the south-west a little above when flown to
const FOLLOW_YAW = 182;
const FOLLOW_PITCH = -185;
const FOLLOW_DISTANCE = 11;
// the game client's nearest camera: its closest zoom (250) at its lowest pitch sits 250 + 128 * 3 = 634 fine units off
const MIN_ORBIT_DISTANCE = 5;
const MAX_ORBIT_DISTANCE = 48; // rs-world's farthest orbit
/** Tiles above the ground the camera keeps at least, near the game's nearest camera (about 2 tiles up). */
export const MIN_CAMERA_HEIGHT = 2;
const MIN_ORBIT_PITCH = -500;
const MAX_ORBIT_PITCH = -16;
const ORBIT_PIVOT_HEIGHT = 96; // fine units above the feet
const RS_TO_RADIANS = Math.PI / 1024;
const HEAD = 2.1; // tiles above the ground a name is drawn
const MAX_NAMES = 150;

/** One player as drawn: the client's motion of it (once its look is known), the tile it was last handed, the steps
 *  it has still to be handed, and the newest tile the feed has it on. */
class Walker {
    tileX: number;
    tileZ: number;
    level: number;
    route: number[] = []; // x, z, run (1 or 0) per step, oldest first
    seen: number;
    m?: Mover;
    bas = -2; // the render set its motion was made with
    private atX: number;
    private atZ: number;

    constructor(
        readonly key: string,
        x: number,
        z: number,
        level: number,
        seen: number,
    ) {
        this.atX = this.tileX = x;
        this.atZ = this.tileZ = z;
        this.level = level;
        this.seen = seen;
    }

    /** Where it stands (tiles, fractional: its tile's south-west corner). */
    get x(): number {
        return this.m ? this.m.x : this.atX;
    }

    get z(): number {
        return this.m ? this.m.z : this.atZ;
    }

    place(x: number, z: number, level: number): void {
        this.atX = this.tileX = x;
        this.atZ = this.tileZ = z;
        this.level = level;
        this.route.length = 0;
        this.m?.teleport(x, z, false);
    }

    /** The motion, made again when the render set changes, standing where it was last handed. */
    motion(types: MotionTypes, players: Players, look: Look, tickMs: number): Mover {
        const bas = players.basOf(look);
        if (!this.m || this.bas !== bas.id) {
            this.m = new Mover(types, bas, 1, 32, true, tickMs);
            this.m.teleport(this.atX, this.atZ, false);
            this.bas = bas.id;
        }
        return this.m;
    }

    /** One tick's steps handed to the motion, as the world sends them: one walking, two running. */
    send(): void {
        if (!this.route.length) return;
        const run = this.route[2] === 1;
        for (let i = 0; i < (run ? 2 : 1) && this.route.length; i++) {
            const [x, z] = this.route.splice(0, 3);
            this.atX = x;
            this.atZ = z;
            this.m?.move(x, z, run ? 2 : 1);
        }
    }
}

export class LiveMap {
    worlds: MapWorld[] = [];
    world: number;
    status: FeedStatus = "connecting";
    error = "";
    counts: Record<string, number> = {};
    /** Bumped on any change the panels show. */
    version = 0;
    rows = new Map<string, Row>();
    roster: RosterEntry[] = [];
    rosterAt = -1;
    followName?: string;
    /** Who Space puts the camera on: the one followed, or last followed. */
    private lastFollow?: string;
    private spaceHeld = false;
    /** Roofs drawn (the visitor's switch, kept in localStorage and the URL as roofs=0): off, none anywhere. */
    roofs = true;
    playerFilter = "";
    /** The world map is open: the roster is asked for at every poll. */
    worldMapOpen = false;

    private walkers = new Map<string, Walker>();
    private loop = 0; // client cycles run
    private spare = 0; // ms toward the next cycle
    private fovWas = 90;
    private frames = new Map<number, [string, number, number, number][]>();
    private fed = 0;
    private fedCount = 0;
    private offset = 0;
    private delay = 300000;
    private now = 0;
    private after = 0;
    private polling = false;
    private pollAgain = false;
    /** The camera jumped: the next poll asks for the whole window's frames of the new area, not only newer ones. */
    private jumped = false;
    /** Placed by a jump from the roster (its newest frame, a moment ahead of the playback): moved to the played frame's
     *  tile when the jump's frames come. */
    private seeded = new Set<string>();
    private polledAt: [number, number] | null = null;
    private orbitDistance = 0;
    private lastRosterJump = -1;
    private listed?: { roster: RosterEntry[]; filter: string; players: RosterEntry[] };
    private timers: number[] = [];
    private shown: [string, number, number][] = [];
    private press?: { x: number; y: number; at: number };

    constructor(
        readonly mapViewer: MapViewer,
        readonly players: Players,
        readonly names: HTMLCanvasElement,
    ) {
        const params = new URLSearchParams(window.location.search);
        this.world = Number(params.get("world")) || 0;
        const follow = (params.get("follow") || "").toLowerCase().replace(/ /g, "_");
        if (follow) this.followName = follow;
        const roofs = params.get("roofs") ?? localStorage.getItem(ROOFS_KEY);
        this.roofs = roofs !== "0";
    }

    setRoofs(on: boolean): void {
        this.roofs = on;
        localStorage.setItem(ROOFS_KEY, on ? "1" : "0");
        this.writeUrl();
        this.version++;
    }

    private get renderer(): WebGLMapViewerRenderer {
        return this.mapViewer.renderer as WebGLMapViewerRenderer;
    }

    private get camera(): Camera {
        return this.mapViewer.camera;
    }

    start(): void {
        this.fovWas = this.camera.fov;
        this.renderer.academyLive = this;
        const canvas = this.renderer.canvas;
        canvas.addEventListener("pointerdown", this.onPointerDown);
        canvas.addEventListener("pointerup", this.onPointerUp);
        window.addEventListener("keydown", this.onKey);
        window.addEventListener("keyup", this.onKey);
        window.addEventListener("blur", this.onBlur);
        this.loadWorlds().then(() => this.poll());
        this.timers.push(
            window.setInterval(() => this.poll(), POLL_MS),
            window.setInterval(() => this.loadWorlds(), WORLDS_MS),
            window.setInterval(() => this.pollIfMoved(), 1000),
        );
    }

    stop(): void {
        for (const t of this.timers) clearInterval(t);
        this.timers = [];
        const canvas = this.renderer.canvas;
        canvas.removeEventListener("pointerdown", this.onPointerDown);
        canvas.removeEventListener("pointerup", this.onPointerUp);
        window.removeEventListener("keydown", this.onKey);
        window.removeEventListener("keyup", this.onKey);
        window.removeEventListener("blur", this.onBlur);
        this.spaceHeld = false;
        this.renderer.academyLive = undefined;
        this.camera.fov = this.fovWas;
        this.camera.updated = true;
    }

    // ---- the feed ----

    async loadWorlds(): Promise<void> {
        try {
            const d = await (await fetch("/api/map/worlds")).json();
            this.worlds = d.worlds || [];
        } catch {
            this.worlds = [];
        }
        if (!this.world || !this.worlds.some((w) => w.id === this.world)) this.world = this.worlds[0]?.id || 0;
        this.version++;
    }

    setWorld(id: number): void {
        if (id === this.world) return;
        this.world = id;
        this.walkers.clear();
        this.frames.clear();
        this.rows.clear();
        this.roster = [];
        this.rosterAt = -1;
        this.fed = this.now = this.after = 0;
        this.status = "connecting";
        this.unfollow();
        this.writeUrl();
        this.poll();
    }

    tickMs(): number {
        return this.worlds.find((w) => w.id === this.world)?.tickMs || DEFAULT_TICK_MS;
    }

    /** Where the camera looks on the ground (tiles): the followed player, or the ground ahead of a free camera. */
    lookAt(): [number, number] {
        const w = this.followName ? this.walkers.get(this.followName) : undefined;
        if (w) return [w.x, w.z];
        const cam = this.camera;
        const height = Math.max(0, -cam.getPosY());
        const down = Math.max(Math.sin(-cam.pitch * RS_TO_RADIANS), 0.2);
        const ahead = Math.min((height * Math.sqrt(1 - down * down)) / down, 64);
        const yaw = (cam.yaw - 1024) * RS_TO_RADIANS;
        return [cam.getPosX() - Math.sin(yaw) * ahead, cam.getPosZ() - Math.cos(yaw) * ahead];
    }

    /** The minimap's dots: everyone within [reach] tiles of where the camera looks (those drawn where they walk, the
     *  rest where the roster has them), white, and the followed one yellow, as [x, z, colour] of the tile's south-west
     *  corner. */
    dots(reach: number): [number, number, string][] {
        const [cx, cz] = this.lookAt();
        const out: [number, number, string][] = [];
        const near = (x: number, z: number) => Math.abs(x - cx) <= reach && Math.abs(z - cz) <= reach;
        for (const w of this.walkers.values()) if (near(w.x, w.z) && w.key !== this.followName) out.push([w.x, w.z, "#ffffff"]);
        for (const [key, x, z] of this.roster) if (near(x, z) && key !== this.followName && !this.walkers.has(key)) out.push([x, z, "#ffffff"]);
        const f = this.followName ? this.walkers.get(this.followName) : undefined;
        if (f) out.push([f.x, f.z, "#ffff00"]); // drawn last, over the rest
        return out;
    }

    /** A player's shown name: its row's, else its key as the game titles names (one past the feed's cap has no row). */
    nameOf(key: string): string {
        return this.rows.get(key)?.name || key.split("_").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(" ");
    }

    /** The area a poll asks for: as far as the camera draws, within reason. */
    private around(): number {
        return Math.round(Math.min(Math.max(this.mapViewer.renderDistance, 64), 160));
    }

    async poll(): Promise<void> {
        if (!this.world) return;
        if (this.polling) {
            this.pollAgain = true;
            return;
        }
        const world = this.world;
        const [cx, cz] = this.lookAt().map(Math.round);
        const r = this.around();
        const roster = this.worldMapOpen || Date.now() - this.rosterAt > ROSTER_MS;
        const jumped = this.jumped;
        this.jumped = false;
        const q = new URLSearchParams({
            world: String(world),
            box: [cx - r, cz - r, cx + r, cz + r].map((n) => Math.max(0, n)).join(","),
            since: String(this.now),
            after: String(jumped ? 0 : this.after),
        });
        if (this.followName) q.set("follow", this.followName);
        if (roster) q.set("roster", "1");
        this.polling = true;
        try {
            const res = await fetch(`/api/map/players?${q}`);
            const d = await res.json();
            if (world !== this.world) return;
            if (!res.ok) {
                this.status = "closed";
                this.error = d.error || "This world is not answering";
                return;
            }
            this.status = "open";
            this.error = "";
            this.offset = d.now - Date.now();
            this.delay = d.delay ?? this.delay;
            this.counts = d.counts || {};
            this.polledAt = [cx, cz];
            for (const p of d.players || []) this.rows.set(p.n, p);
            if (d.roster) {
                this.roster = d.roster;
                this.rosterAt = Date.now();
                const here = new Set(this.roster.map((p) => p[0]));
                for (const n of this.rows.keys()) if (!here.has(n)) this.rows.delete(n);
            }
            let lacking = false;
            let played: [string, number, number, number][] | undefined; // a jump's newest frame already played: where they stand now
            for (const f of d.frames || []) {
                this.after = Math.max(this.after, f.t);
                for (const [n] of f.p) if (!this.rows.has(n)) lacking = true;
                if (f.t <= this.fed) played = f.p;
                else this.frames.set(f.t, f.p);
            }
            if (played) {
                for (const [n, x, z, level] of played) {
                    const w = this.walkers.get(n);
                    if (!w) this.walkers.set(n, new Walker(n, x, z, level, this.fedCount));
                    else if (this.seeded.has(n)) w.place(x, z, level);
                }
                this.seeded.clear();
            }
            this.now = lacking ? 0 : d.now; // a player whose row this viewer lacks: every row again next time
            if (!this.after) this.error = "The map fills in five minutes after the world starts";
        } catch {
            this.status = "closed";
            this.error = "This world is not answering";
        } finally {
            this.polling = false;
            this.version++;
            if (this.pollAgain) {
                this.pollAgain = false;
                this.poll();
            }
        }
    }

    /** The camera jumps to a new area (a click on the world map, the minimap or a list): its players are placed at
     *  once where the roster has them and their looks start building, then the area's frames are asked for. */
    private jump(x: number, z: number): void {
        const r = this.around();
        for (const [key, rx, rz, level] of this.roster) {
            if (Math.abs(rx - x) > r || Math.abs(rz - z) > r || this.walkers.has(key) || !this.rows.get(key)?.look) continue;
            this.walkers.set(key, new Walker(key, rx, rz, level, this.fedCount));
            this.seeded.add(key);
        }
        this.players.prepare([...this.walkers.values()].filter((w) => Math.abs(w.x - x) <= r && Math.abs(w.z - z) <= r).map((w) => this.rows.get(w.key)?.look).filter((l): l is Look => !!l));
        this.jumped = true;
        this.poll();
    }

    /** A camera that moved well away from where the last poll asked about asks again at once. */
    private pollIfMoved(): void {
        if (!this.polledAt) return;
        const [x, z] = this.lookAt();
        if (Math.max(Math.abs(x - this.polledAt[0]), Math.abs(z - this.polledAt[1])) > this.around() / 2) this.poll();
    }

    /** Feeds each frame when its time comes (five minutes and a moment ago): every player in it walks there. */
    private play(): void {
        const now = Date.now() + this.offset - this.delay - PLAY_BEHIND;
        const due = [...this.frames.keys()].filter((t) => t <= now && t > this.fed).sort((a, b) => a - b);
        for (const t of due) {
            const ticks = this.fed ? Math.max(1, (t - this.fed) / this.tickMs()) : 1;
            this.step(this.frames.get(t)!, ticks);
            this.frames.delete(t);
            this.fed = t;
        }
        for (const t of [...this.frames.keys()]) if (t <= this.fed) this.frames.delete(t);
    }

    /** One frame: each player's tile, walked to from the last one along the tiles between (diagonal steps first, as the
     *  game's pathing takes them); [ticks] the world's ticks since the last frame, which tell a walk from a run. */
    private step(entries: [string, number, number, number][], ticks: number): void {
        this.fedCount++;
        for (const [n, x, z, level] of entries) {
            const w = this.walkers.get(n);
            if (!w) {
                this.walkers.set(n, new Walker(n, x, z, level, this.fedCount));
                continue;
            }
            w.seen = this.fedCount;
            let dx = x - w.tileX,
                dz = z - w.tileZ;
            if (level !== w.level || Math.max(Math.abs(dx), Math.abs(dz)) > TELEPORT || w.route.length / 3 > MAX_ROUTE) {
                w.place(x, z, level);
                continue;
            }
            const steps = Math.max(Math.abs(dx), Math.abs(dz));
            const run = steps > ticks * 1.3 ? 1 : 0;
            let sx = w.tileX,
                sz = w.tileZ;
            while (dx !== 0 || dz !== 0) {
                const ux = Math.sign(dx),
                    uz = Math.sign(dz);
                sx += ux;
                sz += uz;
                dx -= ux;
                dz -= uz;
                w.route.push(sx, sz, run);
            }
            w.tileX = x;
            w.tileZ = z;
        }
        for (const [n, w] of this.walkers) if (this.fedCount - w.seen > FORGET_FRAMES && n !== this.followName) this.walkers.delete(n);
    }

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

    /** Runs the client's cycles for [dt] ms: at each tick every walker is handed its next steps, and every cycle each
     *  walks, turns and animates as the client runs it (Motion; the client's own catch-up when steps queue up). */
    private walk(dt: number): void {
        const tickMs = this.tickMs();
        const per = Math.max(1, Math.round(tickMs / CYCLE_MS));
        const types = this.types;
        for (const w of this.walkers.values()) {
            const look = this.rows.get(w.key)?.look;
            if (look) w.motion(types, this.players, look, tickMs);
        }
        this.spare += dt;
        while (this.spare >= CYCLE_MS) {
            this.spare -= CYCLE_MS;
            if (this.loop % per === 0) for (const w of this.walkers.values()) w.send();
            for (const w of this.walkers.values()) w.m?.cycle(this.loop);
            this.loop++;
        }
    }

    // ---- the renderer's hooks ----

    update(deltaTime: number, moved: boolean, wheelDelta: number): boolean {
        const dt = Math.min(deltaTime, 250);
        this.play();
        this.walk(dt);
        let tookWheel = false;
        if (this.followName) {
            if (moved) this.unfollow();
            else if (wheelDelta !== 0 && this.orbitDistance !== 0) {
                this.orbitDistance = clamp(this.orbitDistance * Math.exp(wheelDelta * 0.0015), MIN_ORBIT_DISTANCE, MAX_ORBIT_DISTANCE);
                tookWheel = true;
            }
        }
        this.updateFollow();
        if (this.spaceHeld) this.snapToFocus();
        this.renderer.academyTurnOnly = !!this.followName || this.spaceHeld;
        this.renderer.academyMaxPlane = this.roofPlane();
        const fov = clientFov(this.renderer.canvas.clientHeight);
        if (Math.abs(this.camera.fov - fov) > 1e-6) {
            this.camera.fov = fov;
            this.camera.updated = true;
        }
        const draws: PlayerDraw[] = [];
        for (const w of this.walkers.values()) {
            const look = this.rows.get(w.key)?.look;
            const m = w.m;
            if (!look || !m) continue;
            const level = this.drawLevel(Math.floor(w.x), Math.floor(w.z), w.level);
            const p = m.pose();
            const pose = { seq: p.seq?.id, frame: p.frame, next: p.next, clock: p.clock, move: p.move?.id, moveFrame: p.moveFrame, moveNext: p.moveNext, moveClock: p.moveClock };
            draws.push({ n: w.key, look, x: w.x, z: w.z, level, rotation: m.currentAngle, moving: m.queueSize > 0, pose });
        }
        this.players.set(draws);
        return tookWheel;
    }

    /** Names over heads, on the canvas over the scene: the followed one yellow, the rest white where they don't overlap. */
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
        ctx.font = "16px 'OSRS Small', sans-serif";
        ctx.textAlign = "center";
        const cam = this.camera,
            far = this.mapViewer.renderDistance;
        const list = [...this.walkers.values()]
            .filter((p) => Math.max(Math.abs(p.x - cam.getPosX()), Math.abs(p.z - cam.getPosZ())) <= far)
            .sort((a, b) => (a.key === this.followName ? -1 : b.key === this.followName ? 1 : 0));
        const taken: [number, number, number][] = [];
        const p = vec4.create();
        this.shown = [];
        for (const walker of list) {
            if (taken.length >= MAX_NAMES) break;
            const ground = this.renderer.getGroundHeight(walker.x + 0.5, walker.z + 0.5, this.drawLevel(Math.floor(walker.x), Math.floor(walker.z), walker.level));
            if (ground === undefined) continue;
            vec4.set(p, walker.x + 0.5, ground / 128 - HEAD, walker.z + 0.5, 1);
            vec4.transformMat4(p, p, cam.viewProjMatrix);
            if (p[3] <= 0) continue;
            const sx = ((p[0] / p[3]) * 0.5 + 0.5) * w,
                sy = (1 - ((p[1] / p[3]) * 0.5 + 0.5)) * h;
            if (sx < 0 || sy < 0 || sx > w || sy > h) continue;
            this.shown.push([walker.key, sx, sy + 24]);
            const me = walker.key === this.followName;
            const label = this.rows.get(walker.key)?.name || walker.key;
            const tw = ctx.measureText(label).width;
            if (!me && taken.some((b) => Math.abs(b[0] - sx) < (b[2] + tw) / 2 && Math.abs(b[1] - sy) < 14)) continue;
            taken.push([sx, sy, tw]);
            ctx.fillStyle = "#000";
            ctx.fillText(label, sx + 1, sy + 1);
            ctx.fillStyle = me ? "#ffff00" : "#ffffff";
            ctx.fillText(label, sx, sy);
        }
    }

    // ---- a click on a character follows it ----

    private onPointerDown = (e: PointerEvent) => {
        this.press = { x: e.clientX, y: e.clientY, at: performance.now() };
    };

    private onPointerUp = (e: PointerEvent) => {
        const press = this.press;
        this.press = undefined;
        if (!press || Math.hypot(e.clientX - press.x, e.clientY - press.y) > 6 || performance.now() - press.at > 600) return;
        const r = this.names.getBoundingClientRect();
        const x = e.clientX - r.left,
            y = e.clientY - r.top;
        let best: string | undefined,
            d = 30;
        for (const [n, sx, sy] of this.shown) {
            const dd = Math.hypot(sx - x, sy - y);
            if (dd < d) {
                d = dd;
                best = n;
            }
        }
        if (best) this.follow(best);
    };

    // ---- following ----

    /** Follows a player in view: the camera turns to them from where it is. */
    follow(key: string): void {
        this.followName = key;
        this.orbitDistance = 0;
        this.writeUrl();
        this.version++;
        this.poll();
    }

    /** Flies to a player, wherever the roster has them, and follows them. */
    goToPlayer(key: string): void {
        const w = this.walkers.get(key);
        const entry = this.roster.find((p) => p[0] === key);
        const at = w ? [w.x, w.z] : entry ? [entry[1], entry[2]] : undefined;
        if (!at) return;
        this.flyTo(at[0] + 0.5, at[1] + 0.5);
        this.followName = key;
        this.lastRosterJump = this.rosterAt;
        this.writeUrl();
        this.version++;
        this.jump(at[0], at[1]);
    }

    /** Follows a player on [world]: there at once if the map shows that world, else after switching to it (the camera
     *  goes to them once the world's roster has them). */
    goTo(world: number, key: string): void {
        if (world !== this.world) this.setWorld(world);
        if (this.walkers.has(key) || this.roster.some((p) => p[0] === key)) return this.goToPlayer(key);
        this.followName = key;
        this.lastRosterJump = -1;
        this.writeUrl();
        this.version++;
    }

    /** The plane the minimap draws: the followed one's, else the ground's. */
    minimapLevel(): number {
        const w = this.followName ? this.walkers.get(this.followName) : undefined;
        return w ? w.level : 0;
    }

    unfollow(): void {
        if (this.followName === undefined) return;
        this.lastFollow = this.followName;
        this.followName = undefined;
        this.writeUrl();
        this.version++;
    }

    isFollowing(): boolean {
        return this.followName !== undefined;
    }

    /** The followed one is drawn here (not only on the roster). */
    followedInView(): boolean {
        return !!this.followName && this.walkers.has(this.followName);
    }

    /** Online players matching the panel's search, by name. */
    listPlayers(): RosterEntry[] {
        const filter = this.playerFilter.trim().toLowerCase().replace(/ /g, "_");
        if (this.listed?.roster !== this.roster || this.listed.filter !== filter) {
            const players = this.roster.filter((p) => !filter || p[0].includes(filter)).sort((a, b) => a[0].localeCompare(b[0]));
            this.listed = { roster: this.roster, filter, players };
        }
        return this.listed.players;
    }

    /** Goes to the listed player after (1) or before (-1) the followed one, wrapping around. */
    followAdjacent(step: 1 | -1): void {
        const players = this.listPlayers();
        if (!players.length) return;
        let index = step > 0 ? -1 : players.length;
        if (this.followName) {
            const i = players.findIndex((p) => p[0] === this.followName);
            if (i !== -1) index = i;
        }
        this.goToPlayer(players[(index + step + players.length) % players.length][0]);
    }

    /** Moves a free camera over a tile, keeping its height and angle. */
    lookOver(x: number, z: number): void {
        this.unfollow();
        const cam = this.camera;
        const height = Math.max(0, -cam.getPosY());
        const down = Math.max(Math.sin(-cam.pitch * RS_TO_RADIANS), 0.2);
        const back = Math.min((height * Math.sqrt(1 - down * down)) / down, 64);
        const yaw = (cam.yaw - 1024) * RS_TO_RADIANS;
        cam.pos[0] = x + Math.sin(yaw) * back;
        cam.pos[2] = z + Math.cos(yaw) * back;
        cam.updated = true;
        cam.updatedPosition = true;
        this.jump(x, z);
    }

    /** The orbit's default view over a tile, so the area streams in before the player is found. */
    private flyTo(x: number, z: number): void {
        const cam = this.camera;
        cam.yaw = FOLLOW_YAW;
        cam.pitch = FOLLOW_PITCH;
        this.orbitDistance = FOLLOW_DISTANCE;
        const ground = this.renderer.getGroundHeight(x, z);
        placeOrbit(cam, x, (ground ?? 0) / 128 - ORBIT_PIVOT_HEIGHT / 128, z, FOLLOW_DISTANCE);
    }

    /** Space: a tap puts the camera on the one followed (or last followed), as it looks now; held, it stays on them. */
    private onKey = (e: KeyboardEvent) => {
        if (e.code !== "Space" || typing(e)) return;
        e.preventDefault();
        if (e.type === "keyup") this.spaceHeld = false;
        else if (!e.repeat) {
            this.spaceHeld = true;
            this.snapToFocus();
        }
    };

    private onBlur = () => {
        this.spaceHeld = false;
    };

    private snapToFocus(): void {
        if (this.followName) return; // already on them
        const w = this.lastFollow ? this.walkers.get(this.lastFollow) : undefined;
        if (!w) return;
        const ground = this.renderer.getGroundHeight(w.x + 0.5, w.z + 0.5, this.drawLevel(Math.floor(w.x), Math.floor(w.z), w.level));
        if (ground === undefined) return;
        snapOrbit(this.camera, w.x + 0.5, (ground - ORBIT_PIVOT_HEIGHT) / 128, w.z + 0.5);
    }

    private updateFollow(): void {
        if (!this.followName) return;
        const cam = this.camera;
        const w = this.walkers.get(this.followName);
        if (!w) {
            // not drawn here (not yet polled for, or teleported away): go where the roster has them, once a roster
            if (this.rosterAt !== this.lastRosterJump) {
                this.lastRosterJump = this.rosterAt;
                const entry = this.roster.find((p) => p[0] === this.followName);
                if (entry && Math.max(Math.abs(entry[1] + 0.5 - cam.getPosX()), Math.abs(entry[2] + 0.5 - cam.getPosZ())) > 32) {
                    this.flyTo(entry[1] + 0.5, entry[2] + 0.5);
                    this.jump(entry[1], entry[2]);
                }
            }
            return;
        }
        const ground = this.renderer.getGroundHeight(w.x + 0.5, w.z + 0.5, this.drawLevel(Math.floor(w.x), Math.floor(w.z), w.level));
        if (ground === undefined) {
            // the ground under them is not loaded yet: hold the camera, or go there (a ?follow= link) so it loads
            if (Math.max(Math.abs(w.x - cam.getPosX()), Math.abs(w.z - cam.getPosZ())) > 32) this.flyTo(w.x + 0.5, w.z + 0.5);
            return;
        }
        const tx = w.x + 0.5,
            ty = (ground - ORBIT_PIVOT_HEIGHT) / 128,
            tz = w.z + 0.5;
        if (this.orbitDistance === 0) {
            // just started following: face the player from where the camera is
            const dx = tx - cam.getPosX(),
                dy = ty - cam.getPosY(),
                dz = tz - cam.getPosZ();
            const distance = Math.hypot(dx, dy, dz);
            this.orbitDistance = clamp(distance, MIN_ORBIT_DISTANCE, MAX_ORBIT_DISTANCE);
            cam.yaw = Math.round((Math.atan2(dx, dz) * 1024) / Math.PI) & 2047;
            cam.pitch = Math.round(Math.asin(clamp(-dy / Math.max(distance, 0.001), -1, 1)) / RS_TO_RADIANS);
        }
        cam.pitch = clamp(cam.pitch, MIN_ORBIT_PITCH, MAX_ORBIT_PITCH);
        // no higher than the camera may go (where the world stops drawing): a shorter orbit at a steep pitch
        const down = Math.max(Math.sin(-cam.pitch * RS_TO_RADIANS), 0.05);
        const highest = (this.renderer.maxCameraHeight + ORBIT_PIVOT_HEIGHT / 128) / down;
        this.orbitDistance = clamp(this.orbitDistance, MIN_ORBIT_DISTANCE, Math.max(Math.min(MAX_ORBIT_DISTANCE, highest), MIN_ORBIT_DISTANCE));
        placeOrbit(cam, tx, ty, tz, this.orbitDistance);
    }

    private writeUrl(): void {
        const u = new URL(window.location.href);
        if (this.followName) u.searchParams.set("follow", this.followName);
        else u.searchParams.delete("follow");
        if (this.world) u.searchParams.set("world", String(this.world));
        if (this.roofs) u.searchParams.delete("roofs");
        else u.searchParams.set("roofs", "0");
        window.history.replaceState(null, "", u);
    }

    // ---- planes ----

    private square(x: number, z: number): any {
        return this.renderer.mapManager.getMap(Math.floor(x / 64), Math.floor(z / 64));
    }

    /** The plane whose ground a player on [level] stands on: the client's bridge rule (a tile with setting 2 on plane 1
     *  carries its ground one plane up). */
    private drawLevel(x: number, z: number, level: number): number {
        if (level >= 3) return level;
        const sq = this.square(x, z);
        try {
            return sq && (sq.getTileRenderFlag(1, x & 63, z & 63) & 2) !== 0 ? level + 1 : level;
        } catch {
            return level;
        }
    }

    /** The planes drawn. Following, the client's rule for roofs: the planes above the player go while the tile they
     *  stand on is under a roof, and always with roofs off. A free camera draws them all, or with roofs off the ground
     *  plane alone. */
    private roofPlane(): number {
        const w = this.followName ? this.walkers.get(this.followName) : undefined;
        if (!w) return this.roofs ? 3 : 0;
        const x = Math.floor(w.x),
            z = Math.floor(w.z);
        if (!this.roofs) return this.drawLevel(x, z, w.level);
        const sq = this.square(x, z);
        if (!sq) return 3;
        try {
            return (sq.getTileRenderFlag(w.level, x & 63, z & 63) & 4) !== 0 ? this.drawLevel(x, z, w.level) : 3;
        } catch {
            return 3;
        }
    }
}

// Camera.update: yaw 0 faces north (+z), negative pitch looks down; the view direction is
// (-cos(p) sin(t), -sin(p), -cos(p) cos(t)) with t = yaw - 1024 and p = pitch in RS angle units.
/** Puts the camera over a point as it looks now: its yaw and pitch kept, and its distance (its height over the point's
 *  ground, along the way it looks). */
export function snapOrbit(camera: Camera, x: number, y: number, z: number): void {
    const down = Math.sin(camera.pitch * RS_TO_RADIANS);
    const distance = down < -0.05 ? (camera.getPosY() - y) / down : MAX_ORBIT_DISTANCE;
    placeOrbit(camera, x, y, z, clamp(distance, MIN_ORBIT_DISTANCE, MAX_ORBIT_DISTANCE));
}

/** Whether a key went to a text field (not the map). */
export function typing(e: KeyboardEvent): boolean {
    const tag = (e.target as HTMLElement)?.tagName;
    return tag === "INPUT" || tag === "SELECT" || tag === "TEXTAREA" || e.metaKey || e.ctrlKey || e.altKey;
}

export function placeOrbit(camera: Camera, x: number, y: number, z: number, distance: number): void {
    const yaw = (camera.yaw - 1024) * RS_TO_RADIANS;
    const pitch = camera.pitch * RS_TO_RADIANS;
    camera.pos[0] = x + Math.cos(pitch) * Math.sin(yaw) * distance;
    camera.pos[1] = y + Math.sin(pitch) * distance;
    camera.pos[2] = z + Math.cos(pitch) * Math.cos(yaw) * distance;
    camera.updated = true;
    camera.updatedPosition = true;
}

function clamp(value: number, min: number, max: number): number {
    return Math.min(Math.max(value, min), max);
}
