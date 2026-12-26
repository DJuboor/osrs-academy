// academy: the website's live map (/map), on the viewer's own app as rs-world builds it. The world comes from the site's
// delayed feed (/api/map/players: five minutes behind, the part of the world in view and whoever is followed), every tick
// as a client is shown it, in the frames a League replay keeps (Replay): each player and NPC walks, runs, turns to whom or
// what it faces, animates, plays its spot animations, takes hitsplats and shows its health bar, overhead icons and what it
// says, and projectiles fly, all as the client runs them (Motion: each tick hands the entities what the server sent, the
// 20 ms client cycles between walk, turn and animate them). Following someone is rs-world's orbit camera: turning it
// circles them, the wheel or a pinch changes the distance, and moving it yourself lets them go.
import { throughFloor, onFloor, openPassages } from "./ReplayView";
import { vec4 } from "gl-matrix";

import { Camera } from "../mapviewer/Camera";
import { MapViewer } from "../mapviewer/MapViewer";
import { WebGLMapViewerRenderer } from "../mapviewer/webgl/WebGLMapViewerRenderer";
import { getMapSquareId } from "../rs/map/MapFileIndex";
import { Entity } from "./Entity";
import { castlePlace, liveCastle, Sheet } from "./Game";
import { MotionTypes, Mover, Projectile } from "./Motion";
import { Look, PlayerDraw, Players } from "./Players";
import { clientFov, Frame, Shot } from "./Replay";

/** A player's row from the feed: its key, shown name, kind (humans, ai, rl, bots), combat level and look. */
export type Row = { n: string; name: string; kind?: string; combat?: number; look?: Look };
/** A world the map shows, with who plays there now. */
export type MapWorld = { id: number; name: string; online: boolean; players: number; kinds: Record<string, number>; hiscores: boolean; tickMs?: number };
/** Everyone in the world, where they are: [key, x, z, plane]. */
export type RosterEntry = [string, number, number, number];
export type FeedStatus = "connecting" | "open" | "closed";
/** A tick of the feed: a replay's frame, the first of an answer [full] (everyone in the area), and those who left it. */
type LiveFrame = Frame & { full?: number; doors?: number; gone?: string[] };

const PLAY_BEHIND = 2500; // ms behind the newest frame the playback runs, so the next frame is in hand when it is due
const POLL_MS = 2000;
const HOLD_MS = 10000; // the longest a followed player's link holds the squares for the roster
const ROOFS_KEY = "academy.roofs"; // the roofs switch, kept between visits
const ROSTER_MS = 10000; // how often a poll asks where everyone is (the list, the world map's dots); while the map is open, every poll
const WORLDS_MS = 30000;
const DEFAULT_TICK_MS = 600;
const CYCLE_MS = 20; // the client's cycle
const HIT_CYCLES = 70; // a hitsplat shows 70 cycles (rt4 PathingEntity.addHit)
const BAR_CYCLES = 300; // the health bar 300 cycles after a hit (rt4 Protocol: hitpointsBarVisibleUntil)
const SAID_MS = 3000; // overhead text shows 150 cycles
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
// what a tick showed, not what the entity is: never kept on it
const EVENTS = ["anim", "gfx", "gfxH", "gfxD", "hits", "chat", "faceAt"] as const;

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
const MAX_NAMES = 150;

type Hit = { damage: number; type: number; at: number; slot: number };
/** One entity as drawn: what the feed last said of it (its state, the events stripped), the client's motion of it once
 *  its look is known, its hitsplats in the client's four slots, its last hit (the health bar) and what it said. */
type Ent = { e: Entity; m?: Mover; bas: number; hits: Hit[]; hitAt: number; said?: { text: string; at: number } };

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

    /** Everyone in the area, by key (an NPC's is #index). */
    private ents = new Map<string, Ent>();
    private flying: { p: Projectile; at?: string; level: number }[] = [];
    private loop = 0; // client cycles run
    private spare = 0; // ms toward the next cycle
    private fovWas = 90;
    private heldAt?: number;
    /** The frames in hand, by their time, to be played when it comes. */
    private doors = 0;
    private frames = new Map<number, LiveFrame>();
    private fed = 0;
    private offset = 0;
    private delay = 300000;
    private now = 0;
    private after = 0;
    private polling = false;
    private pollAgain = false;
    /** The camera jumped: the next poll asks for the new area from the moment played, not only after the last frame. */
    private jumped = false;
    private images = new Map<string, HTMLImageElement>();
    private polledAt: [number, number] | null = null;
    private orbitDistance = 0;
    private lastRosterJump = -1;
    private listed?: { roster: RosterEntry[]; filter: string; players: RosterEntry[] };
    private timers: number[] = [];
    private shown: [string, number, number][] = [];
    private press?: { x: number; y: number; at: number };
    /** The tile a wiki page's link asked for (?tile=x,y,plane): the camera starts over it. */
    private tile?: [number, number];

    constructor(
        readonly mapViewer: MapViewer,
        readonly players: Players,
        readonly names: HTMLCanvasElement,
    ) {
        const params = new URLSearchParams(window.location.search);
        this.world = Number(params.get("world")) || 0;
        const follow = (params.get("follow") || "").toLowerCase().replace(/ /g, "_");
        if (follow) this.followName = follow;
        else this.tile = tileOf(params.get("tile"));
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
        this.renderer.mapManager.academyFocus = () => this.lookAt();
        if (WebGLMapViewerRenderer.academyHoldAtFirst) this.heldAt = performance.now();
        const canvas = this.renderer.canvas;
        canvas.addEventListener("pointerdown", this.onPointerDown);
        canvas.addEventListener("pointerup", this.onPointerUp);
        window.addEventListener("keydown", this.onKey);
        window.addEventListener("keyup", this.onKey);
        window.addEventListener("blur", this.onBlur);
        if (this.tile) this.lookOver(this.tile[0] + 0.5, this.tile[1] + 0.5);
        this.loadWorlds().then(() => this.poll());
        this.timers.push(
            window.setInterval(() => this.poll(), POLL_MS),
            window.setInterval(() => this.loadWorlds(), WORLDS_MS),
            window.setInterval(() => this.pollIfMoved(), 1000),
        );
    }

    private setDoors(bits: number): void {
        if (bits === this.doors) return;
        this.doors = bits;
        const swap = openPassages(bits);
        this.renderer.academySetLocs(swap.length ? { added: [], gone: [], swap } : undefined);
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
        this.setDoors(0);
        this.renderer.academyPlanes = throughFloor(3);
        this.renderer.academyLive = undefined;
        this.renderer.mapManager.academyFocus = undefined;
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
        this.setDoors(0);
        this.ents.clear();
        this.flying = [];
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
        const w = this.followName ? this.where(this.followName) : undefined;
        if (w) return [w.x, w.z];
        const cam = this.camera;
        const height = Math.max(0, -cam.getPosY());
        const down = Math.max(Math.sin(-cam.pitch * RS_TO_RADIANS), 0.2);
        const ahead = Math.min((height * Math.sqrt(1 - down * down)) / down, 64);
        const yaw = (cam.yaw - 1024) * RS_TO_RADIANS;
        return [cam.getPosX() - Math.sin(yaw) * ahead, cam.getPosZ() - Math.cos(yaw) * ahead];
    }

    /** The minimap's dots: everyone within [reach] tiles of where the camera looks (those drawn where they walk, the
     *  rest where the roster has them), players white and NPCs yellow as the client has them, and the followed one
     *  yellow, as [x, z, colour] of the tile's south-west corner. */
    dots(reach: number): [number, number, string][] {
        const [cx, cz] = this.lookAt();
        const out: [number, number, string][] = [];
        const near = (x: number, z: number) => Math.abs(x - cx) <= reach && Math.abs(z - cz) <= reach;
        for (const t of this.ents.values()) {
            const type = t.e.id != null ? this.players.form(t.e.id) : undefined;
            if (t.e.id != null && !(type?.drawMapDot && type.isInteractable)) continue; // nobody stands there, or one the client's minimap leaves out
            const at = this.where(t.e.n)!;
            if (near(at.x, at.z) && t.e.n !== this.followName) out.push([at.x, at.z, t.e.id != null ? "#ffff00" : "#ffffff"]);
        }
        for (const [key, x, z] of this.roster) if (near(x, z) && key !== this.followName && !this.ents.has(key)) out.push([x, z, "#ffffff"]);
        const f = this.followName ? this.where(this.followName) : undefined;
        if (f) out.push([f.x, f.z, "#ffff00"]); // drawn last, over the rest
        return out;
    }

    /** A player's shown name: its row's, else its key as the game titles names (one past the feed's cap has no row). */
    nameOf(key: string): string {
        return this.rows.get(key)?.name || key.split("_").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(" ");
    }

    /** The game the camera looks at, as far as the feed says: a Castle Wars game's players, those drawn where they stand and
     *  the rest (the tunnels are far from the field) where the roster last had them. */
    game(): Sheet | undefined {
        const [x, z] = this.lookAt();
        if (castlePlace(Math.floor(x), Math.floor(z)) === undefined) return undefined;
        return liveCastle(this.roster.map(([n, rx, ry, rz]) => ({ n, x: rx, y: ry, z: rz, ...this.ents.get(n)?.e, look: this.rows.get(n)?.look })));
    }

    /** The area a poll asks for: as far as the camera draws, within reason. */
    private around(): number {
        return Math.round(Math.min(Math.max(this.mapViewer.renderDistance, 64), 160));
    }

    /** Where someone in the area stands (tiles, fractional: its tile's south-west corner), and its plane. */
    private where(key: string): { x: number; z: number; level: number } | undefined {
        const t = this.ents.get(key);
        if (!t) return undefined;
        return t.m ? { x: t.m.x, z: t.m.z, level: t.e.z } : { x: t.e.x, z: t.e.y, level: t.e.z };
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
            since: String(jumped ? 0 : this.now),
            // a jump asks from the moment played: its first frame is the new area as it stands then
            after: String(jumped ? this.fed : this.after),
        });
        if (this.followName) q.set("follow", this.followName);
        if (roster) q.set("roster", "1");
        this.polling = true;
        this.polledAt = [cx, cz];
        try {
            const res = await fetch(`/api/map/players?${q}`);
            const d = await res.json();
            if (world !== this.world) return;
            if (!res.ok) {
                this.status = "closed";
                this.error = d.error || "World not answering";
                return;
            }
            this.status = "open";
            this.error = "";
            this.offset = d.now - Date.now();
            this.delay = d.delay ?? this.delay;
            this.counts = d.counts || {};
            const looks: Look[] = [];
            for (const p of d.players || []) {
                this.rows.set(p.n, p);
                if (p.look) looks.push(p.look);
            }
            if (d.roster) {
                this.roster = d.roster;
                this.rosterAt = Date.now();
                const here = new Set(this.roster.map((p) => p[0]));
                for (const n of this.rows.keys()) if (!here.has(n)) this.rows.delete(n);
            }
            let lacking = false;
            // a jump's answer replaces what was in hand: its frames are the new area's
            if (jumped) this.frames.clear();
            for (const f of (d.frames || []) as LiveFrame[]) {
                for (const e of f.e) if (e && !this.rows.has(e.n) && !e.look) lacking = true;
                for (const e of f.n ?? []) if (e.id != null) looks.push({ npc: e.id });
                for (const s of f.p ?? []) looks.push({ spot: s.id });
                this.frames.set(f.t, f);
            }
            this.players.prepare(looks);
            this.after = Math.max(d.end ?? 0, jumped ? 0 : this.after);
            this.now = lacking ? 0 : d.now; // a player whose row this viewer lacks: every row again next time
            if (!this.after) this.error = "Map fills in five minutes after world start";
        } catch {
            this.status = "closed";
            this.error = "World not answering";
        } finally {
            this.polling = false;
            this.version++;
            if (this.pollAgain) {
                this.pollAgain = false;
                this.poll();
            }
        }
    }

    /** The camera jumps to a new area (a click on the world map, the minimap or a list): its frames are asked for. */
    private jump(x: number, z: number): void {
        const r = this.around();
        this.players.prepare(this.roster.filter(([, rx, rz]) => Math.abs(rx - x) <= r && Math.abs(rz - z) <= r).map(([k]) => this.rows.get(k)?.look).filter((l): l is Look => !!l));
        this.jumped = true;
        this.poll();
    }

    /** A camera that moved well away from where the last poll asked about asks again at once, for its new area whole
     *  (those standing in it since before are in no later frame). */
    private pollIfMoved(): void {
        if (!this.polledAt) return;
        const [x, z] = this.lookAt();
        if (Math.max(Math.abs(x - this.polledAt[0]), Math.abs(z - this.polledAt[1])) <= this.around() / 2) return;
        this.jumped = true;
        this.poll();
    }

    /** Plays each frame when its time comes (five minutes and a moment ago); a frame played late (a jump's first, the
     *  playback held up) sets everyone where it says without the walk between. */
    private play(): void {
        const now = Date.now() + this.offset - this.delay - PLAY_BEHIND;
        const due = [...this.frames.keys()].filter((t) => t <= now).sort((a, b) => a - b);
        for (const t of due) {
            const f = this.frames.get(t)!;
            this.frames.delete(t);
            if (t <= this.fed && !f.full) continue;
            this.apply(f, t <= this.fed || now - t > 2 * this.tickMs());
            this.fed = Math.max(this.fed, t);
        }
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

    /** The look an entity is drawn with: a player's row's, an NPC's type. */
    private lookOf(e: Entity): Look | undefined {
        return e.id != null ? { npc: e.id } : this.rows.get(e.n)?.look;
    }

    /** One tick as the client reads the server's update (rt4 Protocol, then the frame's projectiles): a step or two onto
     *  each one's queue (a run's two at run speed, anything further a teleport), whom it faces, the animation and spot
     *  animation it started, its hits and what it said. A [full] frame is everyone in the area: anyone else has left it.
     *  [late]: a frame caught up on, whose walks and animations are long over: each is set where the frame has it. */
    private apply(f: LiveFrame, late: boolean): void {
        this.setDoors(f.doors ?? 0);
        const types = this.types;
        const all = [...f.e.filter((e): e is Entity => !!e), ...(f.n ?? [])];
        if (f.full) {
            const here = new Set(all.map((e) => e.n));
            for (const k of [...this.ents.keys()]) if (!here.has(k) && k !== this.followName) this.ents.delete(k);
        }
        for (const k of f.gone ?? []) this.ents.delete(k);
        for (const e of all) {
            let t = this.ents.get(e.n);
            const state: Entity = { ...(t?.e ?? {}), ...e };
            for (const k of EVENTS) delete (state as any)[k];
            if (!t) this.ents.set(e.n, (t = { e: state, bas: -2, hits: [], hitAt: -Infinity }));
            t.e = state;
            if (e.look) this.rows.set(e.n, { ...(this.rows.get(e.n) ?? { n: e.n, name: this.nameOf(e.n) }), look: e.look, combat: e.combat, kind: e.kind });
            const look = this.lookOf(state);
            if (!look) continue;
            const bas = this.players.basOf(look);
            let m = t.m;
            const fresh = !m || t.bas !== bas.id;
            if (fresh) {
                const npc = state.id != null ? this.mapViewer.npcTypeLoader.load(state.id) : undefined;
                m = t.m = new Mover(types, bas, npc?.size || 1, npc ? npc.rotationSpeed : 32, npc ? npc.isClickable : true, this.tickMs());
                t.bas = bas.id;
                m.teleport(e.x, e.y, false);
                m.level = e.z;
                // a new observer's view: the way it faces, and the tile it was told to face
                // (one that never turns, turn speed 0, faces south whatever the server says: Protocol)
                if (state.dir && DIRECTION[state.dir] !== undefined && m.turnSpeed !== 0) m.currentAngle = m.targetAngle = DIRECTION[state.dir];
                if (state.faceAt) m.faceTile(state.faceAt[0], state.faceAt[1]);
            } else {
                const dx = e.x - m!.queueX[0],
                    dy = e.y - m!.queueY[0];
                if (late || e.z !== m!.level || Math.max(Math.abs(dx), Math.abs(dy)) > 2) m!.teleport(e.x, e.y, false);
                else if (Math.max(Math.abs(dx), Math.abs(dy)) === 2) {
                    // a run: two steps a tick, the first a step each way it goes
                    m!.move(m!.queueX[0] + Math.sign(dx), m!.queueY[0] + Math.sign(dy), 2);
                    m!.move(e.x, e.y, 2);
                } else if (dx || dy) m!.move(e.x, e.y, 1);
                m!.level = e.z;
            }
            if (late) continue;
            if (e.anim !== undefined) m!.animate(e.anim >= 0 && e.anim < 65535 ? e.anim : -1, 0);
            if (e.gfx !== undefined) m!.spot(e.gfx >= 0 && e.gfx < 65535 ? e.gfx : -1, e.gfxD ?? 0, e.gfxH ?? 0, this.loop);
            if (e.faceAt) m!.faceTile(e.faceAt[0], e.faceAt[1]);
            m!.down = state.hp === 0;
            // the client's four hitsplat slots (rt4 PathingEntity.addHit): a hit takes the first free one for 70 cycles;
            // with all four showing it is not drawn
            if (e.hits?.length) {
                t.hits = t.hits.filter((h) => this.loop < h.at + HIT_CYCLES);
                for (const h of e.hits) {
                    const slot = [0, 1, 2, 3].find((k) => !t!.hits.some((o) => o.slot === k));
                    if (slot !== undefined) t.hits.push({ damage: h.damage, type: h.type, at: this.loop, slot });
                }
                t.hitAt = this.loop;
            }
            // the client capitalises a line's first letter as it shows it overhead
            if (e.chat) t.said = { text: e.chat.charAt(0).toUpperCase() + e.chat.slice(1), at: performance.now() };
        }
        // whom each faces: the entity its face mask names
        for (const t of this.ents.values()) if (t.m) t.m.faceEntity = t.e.face ? this.ents.get(t.e.face)?.m : undefined;
        if (late) return;
        // the projectiles sent this tick (Protocol's MAP_PROJANIM: the heights four fine units a step, the cycles from now)
        for (const s of (f.p ?? []) as Shot[]) {
            const level = this.drawLevel(s.x, s.y, s.z);
            const fine = (v: number) => v * 128 + 64;
            const p = new Projectile(types, s.id, fine(s.x), fine(s.y), this.groundFine(fine(s.x), fine(s.y), level) - s.startH * 4,
                this.loop + s.delay, this.loop + s.speed, s.angle === 255 ? -1 : s.angle, s.distance, s.endH * 4);
            const tx = fine(s.toX ?? s.x),
                ty = fine(s.toY ?? s.y);
            p.setTarget(tx, ty, this.groundFine(tx, ty, level) - p.baseZ, this.loop + s.delay);
            this.flying.push({ p, at: s.at ?? undefined, level });
        }
    }

    /** ScriptRunner.updateSceneProjectiles for one cycle: a landed one goes; one under way is aimed again at its
     *  target where it stands now and moved on. */
    private fly(): void {
        this.flying = this.flying.filter((f) => f.p.lastCycle >= this.loop);
        for (const { p, at, level } of this.flying) {
            if (this.loop < p.firstCycle) continue;
            const m = at ? this.ents.get(at)?.m : undefined;
            if (m) p.setTarget(m.xFine, m.yFine, this.groundFine(m.xFine, m.yFine, level) - p.baseZ, this.loop);
            p.update(1);
        }
    }

    /** The ground's height (fine units, negative up) under a point in fine units. */
    private groundFine(x: number, y: number, level: number): number {
        return this.renderer.getGroundHeight(x / 128, y / 128, level) ?? 0;
    }

    /** Runs the client's cycles for [dt] ms: every cycle each entity walks, turns and animates as the client runs it
     *  (Motion), and the projectiles fly. */
    private walk(dt: number): void {
        this.spare += dt;
        while (this.spare >= CYCLE_MS) {
            this.spare -= CYCLE_MS;
            for (const t of this.ents.values()) t.m?.cycle(this.loop);
            this.fly();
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
        this.renderer.academyPlanes = throughFloor(this.roofPlane());
        const fov = clientFov(this.renderer.canvas.clientHeight);
        if (Math.abs(this.camera.fov - fov) > 1e-6) {
            this.camera.fov = fov;
            this.camera.updated = true;
        }
        this.players.set(this.draws());
        return tookWheel;
    }

    /** Everyone's model as the client poses it, their spot animations, and the projectiles in flight. */
    private draws(): PlayerDraw[] {
        const out: PlayerDraw[] = [];
        for (const t of this.ents.values()) {
            const look = this.lookOf(t.e);
            const m = t.m;
            if (!look || !m) continue;
            const level = this.drawLevel(Math.floor(m.x), Math.floor(m.z), t.e.z);
            if (!onFloor(this.renderer.academyPlanes, level)) continue;
            const p = m.pose();
            const pose = { seq: p.seq?.id, frame: p.frame, next: p.next, clock: p.clock, move: p.move?.id, moveFrame: p.moveFrame, moveNext: p.moveNext, moveClock: p.moveClock, hold: m.held };
            out.push({ n: t.e.n, look, x: m.x, z: m.z, level, rotation: m.currentAngle, moving: m.queueSize > 0, pose });
            const sp = m.spotPose(this.loop);
            if (sp)
                out.push({ n: t.e.n, look: { spot: sp.id, h: sp.height } as Look, x: m.x, z: m.z, level, rotation: m.currentAngle, moving: false, pose: { seq: sp.seq, frame: sp.frame } });
        }
        for (const { p, level } of this.flying) {
            if (!onFloor(this.renderer.academyPlanes, level) || this.loop < p.firstCycle) continue;
            const seq = this.players.spotSeq(p.spotanimId);
            out.push({
                look: { spot: p.spotanimId } as Look,
                x: (p.x - 64) / 128,
                z: (p.y - 64) / 128,
                level,
                rotation: p.yaw,
                moving: false,
                pose: seq !== -1 ? { seq, frame: p.seqFrame } : undefined,
                lift: this.groundFine(p.x, p.y, level) - p.z,
                pitch: p.pitch,
            });
        }
        return out;
    }

    private image(id: string): HTMLImageElement {
        let im = this.images.get(id);
        if (!im) {
            im = new Image();
            im.src = `/sprite/ui/${id}.png`;
            this.images.set(id, im);
        }
        return im;
    }

    /** Over the scene, as the client draws them (rt4 ScriptRunner.drawOverheads): each one's health bar for a while after
     *  a hit, its overhead icons, what it said, and its hitsplats; and the players' names, the followed one yellow, the
     *  rest white where they don't overlap. */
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
        ctx.textAlign = "center";
        const cam = this.camera,
            far = this.mapViewer.renderDistance;
        const now = performance.now();
        const list = [...this.ents.values()]
            .filter((t) => t.m && Math.max(Math.abs(t.m.x - cam.getPosX()), Math.abs(t.m.z - cam.getPosZ())) <= far)
            .sort((a, b) => (a.e.n === this.followName ? -1 : b.e.n === this.followName ? 1 : 0));
        const taken: [number, number, number][] = [];
        const p = vec4.create();
        this.shown = [];
        for (const t of list) {
            const m = t.m!;
            const npc = t.e.id != null;
            if (npc && !this.players.form(t.e.id!)) continue; // nobody stands there, and nothing shows over it
            const size = m.size;
            const x = m.x + (size - 1) / 2,
                z = m.z + (size - 1) / 2;
            const level = this.drawLevel(Math.floor(x), Math.floor(z), t.e.z);
            if (!onFloor(this.renderer.academyPlanes, level)) continue;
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
            // the health bar's and head icons' point: the bar's 5 px and 10 more over the head
            const { head, base } = this.players.heights(t.e.n, t.e.id);
            const top = project(base + 15);
            if (!top) continue;
            if (!npc && top[0] >= 0 && top[1] >= 0 && top[0] <= w && top[1] <= h) this.shown.push([t.e.n, top[0], top[1] + 24]);
            // the health bar over the head for a while after the last hit, 30 x 5 as the client draws it, 3 px over its point
            const max = t.e.maxHp || 0;
            const barred = max > 0 && this.loop < t.hitAt + BAR_CYCLES;
            if (barred) {
                const bx = Math.round(top[0] - 15),
                    by = Math.round(top[1] - 3);
                ctx.fillStyle = "#ff0000";
                ctx.fillRect(bx, by, 30, 5);
                ctx.fillStyle = "#00ff00";
                ctx.fillRect(bx, by, Math.round((30 * Math.max(0, t.e.hp ?? 0)) / max), 5);
            }
            // the overhead icons stacked 30 px over it, 25 apart: the skull (439), then the prayer (440)
            const icons = [t.e.skull != null && `439_${t.e.skull}`, t.e.head != null && `440_${t.e.head}`].filter(Boolean) as string[];
            icons.forEach((id, k) => {
                const im = this.image(id);
                if (im.complete && im.naturalWidth) ctx.drawImage(im, Math.round(top[0] - 12), Math.round(top[1] - 30 - k * 25));
            });
            ctx.textBaseline = "alphabetic";
            // the name 40 over the head, or 2 px over the top icon (the client's Player Indicators)
            const named = icons.length ? top : project(head + 40);
            const y = named && Math.round(icons.length ? named[1] - 30 - 25 * (icons.length - 1) - 2 : named[1]);
            // the name: players only (an NPC's is in its menu, never over it), within the cap, never over another's
            if (!npc && named && y != null && taken.length < MAX_NAMES) {
                ctx.font = "16px 'OSRS Small', sans-serif";
                const me = t.e.n === this.followName;
                const label = this.nameOf(t.e.n);
                const tw = ctx.measureText(label).width;
                const nx = named[0];
                if (me || !taken.some((b) => Math.abs(b[0] - nx) < (b[2] + tw) / 2 && Math.abs(b[1] - y) < 14)) {
                    taken.push([nx, y, tw]);
                    ctx.fillStyle = "#000";
                    ctx.fillText(label, nx + 1, y + 1);
                    ctx.fillStyle = me ? "#ffff00" : "#ffffff";
                    ctx.fillText(label, nx, y);
                }
            }
            // what it said, at the top of its head, in the client's yellow
            const said = t.said && now - t.said.at < SAID_MS ? project(head) : null;
            if (t.said && said) {
                ctx.font = "16px 'OSRS Bold', sans-serif";
                ctx.fillStyle = "#000";
                ctx.fillText(t.said.text, said[0] + 1, Math.round(said[1]) + 1);
                ctx.fillStyle = "#ffff00";
                ctx.fillText(t.said.text, said[0], Math.round(said[1]));
            }
            // hitsplats: the hitmark sprite (298: miss, hit, poison, ...) with the damage on it, in the client's four slots
            // round the chest (slot 1 20 px up, 2 and 3 10 px up and 15 px to each side), a later slot over an earlier
            const hits = t.hits.filter((hit) => this.loop < hit.at + HIT_CYCLES).sort((a, b) => a.slot - b.slot);
            const chest = hits.length ? project(Math.floor(base / 2)) : null; // half the head's height
            if (!chest) continue;
            ctx.font = "16px 'OSRS Small', sans-serif";
            ctx.textBaseline = "middle";
            for (const hit of hits) {
                const im = this.image(`298_${hit.damage > 0 || hit.type > 1 ? Math.min(4, Math.max(1, hit.type)) : 0}`);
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
            }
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
        else this.unfollow();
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
        const w = this.where(key);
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
        if (this.ents.has(key) || this.roster.some((p) => p[0] === key)) return this.goToPlayer(key);
        this.followName = key;
        this.lastRosterJump = -1;
        this.writeUrl();
        this.version++;
    }

    /** The plane the minimap draws: the followed one's, else the ground's. */
    minimapLevel(): number {
        const w = this.followName ? this.where(this.followName) : undefined;
        return w ? w.level : 0;
    }

    unfollow(): void {
        if (this.followName === undefined) return;
        this.lastFollow = this.followName;
        this.followName = undefined;
        this.writeUrl();
        this.version++;
    }

    /** The followed one is drawn here (not only on the roster). */
    followedInView(): boolean {
        return !!this.followName && this.ents.has(this.followName);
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
        this.renderer.clampCameraHeight(); // aimed from the height it will have: a phone's camera stays lower than it starts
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
        const w = this.lastFollow ? this.where(this.lastFollow) : undefined;
        if (!w) return;
        const ground = this.renderer.getGroundHeight(w.x + 0.5, w.z + 0.5, this.drawLevel(Math.floor(w.x), Math.floor(w.z), w.level));
        if (ground === undefined) return;
        snapOrbit(this.camera, w.x + 0.5, (ground - ORBIT_PIVOT_HEIGHT) / 128, w.z + 0.5);
    }

    /** Whether the ground the camera looks at is drawn, or there is none to draw (the sea past the map). */
    groundShown(): boolean {
        const [x, z] = this.lookAt();
        const m = this.renderer.mapManager;
        const id = getMapSquareId(Math.floor(x / 64), Math.floor(z / 64));
        return m.mapSquares.has(id) || m.invalidMapIds.has(id);
    }

    /** A link to a tile or a player holds the squares (LiveMapApp: academyHoldAtFirst), as those around the first camera
     *  would load before theirs: a tile's until the first frame over it, a followed player's until the roster says where
     *  they are, the world does not answer, or [HOLD_MS] pass. */
    private releaseHold(): void {
        if (this.heldAt === undefined) return;
        if (!this.followName || this.rosterAt > 0 || this.status === "closed" || performance.now() - this.heldAt > HOLD_MS) {
            this.heldAt = undefined;
            this.renderer.academyHoldMaps = false;
        }
    }

    private updateFollow(): void {
        this.releaseHold(); // after the roster's jump below, on the next frame
        if (!this.followName) return;
        const cam = this.camera;
        const w = this.where(this.followName);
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
        u.searchParams.delete("tile");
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
     *  where it looks and none above it (a bridge's plane where one is, as the Duel Arena's rings are). */
    private roofPlane(): number {
        const w = this.followName ? this.where(this.followName) : undefined;
        if (!w) {
            if (this.roofs) return 3;
            const [x, z] = this.lookAt().map(Math.floor);
            return this.drawLevel(x, z, 0);
        }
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

/** "x,y" or "x,y,plane" as a tile, or undefined. */
export function tileOf(text: string | null): [number, number] | undefined {
    const m = /^(\d{1,5}),(\d{1,5})(?:,[0-3])?$/.exec(text || "");
    return m ? [Number(m[1]), Number(m[2])] : undefined;
}

function clamp(value: number, min: number, max: number): number {
    return Math.min(Math.max(value, min), max);
}
