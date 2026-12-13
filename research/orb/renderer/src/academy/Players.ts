// academy: players drawn as the game draws them. A look from the feed (gender, the 12 body parts as kits or worn
// items, the 5 colours, the render animation) becomes the 530 client's body model (rt4 PlayerAppearance:
// kit and worn-item models merged, recoloured from the client's palettes, lit like the client), baked once per
// look with every frame of the stand and walk sequences into its own vertex buffer, and drawn with the viewer's
// NPC shader on the heightmap of the map square the player stands in. NPCs from the feed come the same way, their look
// the NPC's type ({npc: id}): its model and stand and walk sequences from the cache (the viewer's NpcModelLoader).
import { vec2 } from "gl-matrix";
import PicoGL, { DrawCall, Texture, VertexArray } from "picogl";

import { MapViewer } from "../mapviewer/MapViewer";
import { AnimationFrames } from "../mapviewer/webgl/AnimationFrames";
import { DrawRange, NULL_DRAW_RANGE } from "../mapviewer/webgl/DrawRange";
import { SceneBuffer } from "../mapviewer/webgl/buffer/SceneBuffer";
import { RemoteStore } from "../rs/cache/store/RemoteStore";
import { ConfigType } from "../rs/cache/ConfigType";
import { IndexType } from "../rs/cache/IndexType";
import { ArchiveTypeLoader, IndexTypeLoader } from "../rs/config/TypeLoader";
import { BasType } from "../rs/config/bastype/BasType";
import { IdkType } from "../rs/config/idktype/IdkType";
import { SeqType } from "../rs/config/seqtype/SeqType";
import { SpotAnimType } from "../rs/config/spotanimtype/SpotAnimType";
import { Model } from "../rs/model/Model";
import { ModelData } from "../rs/model/ModelData";
import { IndexModelLoader } from "../rs/model/ModelLoader";
import { NpcModelLoader } from "../rs/config/npctype/NpcModelLoader";

/** gender, the body parts (0 none, 256 + kit id, 0x8000 + item id), the colours, the render animation (BAS); or an
 *  NPC's type (an NPC, or a player turned into one); or a spot effect's type at a height (a spell's graphic). */
export type Look = { female?: boolean; parts?: number[]; colors?: number[]; bas?: number; npc?: number; spot?: number; h?: number };

// rt4 PlayerAppearance, game 0 (RuneScape)
const SRC_BODY = [6798, 8741, 25238, 4626, 4550];
const DST_BODY = [
    [6798, 107, 10283, 16, 4797, 7744, 5799, 4634, -31839, 22433, 2983, -11343, 8, 5281, 10438, 3650, -27322, -21845, 200, 571, 908, 21830, 28946, -15701, -14010],
    [8741, 12, -1506, -22374, 7735, 8404, 1701, -27106, 24094, 10153, -8915, 4783, 1341, 16578, -30533, 25239, 8, 5281, 10438, 3650, -27322, -21845, 200, 571, 908, 21830, 28946, -15701, -14010],
    [25238, 8742, 12, -1506, -22374, 7735, 8404, 1701, -27106, 24094, 10153, -8915, 4783, 1341, 16578, -30533, 8, 5281, 10438, 3650, -27322, -21845, 200, 571, 908, 21830, 28946, -15701, -14010],
    [4626, 11146, 6439, 12, 4758, 10270],
    [4550, 4537, 5681, 5673, 5790, 6806, 8076, 4574],
];
const SRC_SKIN = [-10304, 9104, -1, -1, -1];
const DST_SKIN = [
    [6554, 115, 10304, 28, 5702, 7756, 5681, 4510, -31835, 22437, 2859, -11339, 16, 5157, 10446, 3658, -27314, -21965, 472, 580, 784, 21966, 28950, -15697, -14002],
    [9104, 10275, 7595, 3610, 7975, 8526, 918, -26734, 24466, 10145, -6882, 5027, 1457, 16565, -30545, 25486, 24, 5392, 10429, 3673, -27335, -21957, 192, 687, 412, 21821, 28835, -15460, -14019],
    [],
    [],
    [],
];
// the client's default kits when a look carries none: the first selectable kit of each feature
const BASE_PART_MAP = [8, 11, 4, 6, 9, 7, 10, 0];
const MALE_FEATURES = [0, 1, 2, 3, 4, 5, 6, 14];
const FEMALE_FEATURES = [7, 8, 9, 10, 11, 12, 13, 15];
const DEFAULT_BAS = 1426;
const CLIENT_TICK_MS = 20;
const SLOTS = 1024; // players and NPCs drawn at once
// rs-world's page budget: a look's frames are cheap to bake again, GPU memory is not (a 530 body with its stand and walk
// is about 1 MB, and a busy world shows hundreds). Over the budget, looks not drawn for IDLE_MS go, least recently
// drawn first. Bakes run on the page's thread, so a frame bakes a few, nearest first; the rest wait undrawn.
const IDLE_MS = 2000;
const BAKES_PER_FRAME = 4;
const RETRY_MS = 3000; // a look whose build failed is tried again after this
/** Who stands in for a player whose look is not built yet (or cannot be): the client's default body, built first. */
const PLACEHOLDER: Look = {};
const PLACEHOLDER_KEY = JSON.stringify(PLACEHOLDER);

type Baked = { vao: VertexArray; free: () => void; idle?: AnimationFrames; walk?: AnimationFrames; idleSeq?: SeqType; walkSeq?: SeqType; runSeqId?: number; size: number; bytes: number; used: number };
type BakedSeq = { vao: VertexArray; frames: AnimationFrames; seq: SeqType; ms: number; free: () => void; bytes: number; used: number };

/** Who to draw this frame: the renderer's tracks, with each one's interpolated place, facing and gait. */
/** [run]: moving at a run (the look's run sequence, baked when first wanted, the walk until then). [pose]: the frames to
 *  draw, as the client picks them (Motion): an action sequence's frame, a movement sequence's, or both at once. */
/** [lift] (fine units over the ground) and [pitch] (2048 a turn, about the model's x axis before it turns to face
 *  [rotation]) place a projectile in flight (rt4 ProjAnim's height and model.rotateX). */
export type PlayerDraw = { n?: string; look: Look; x: number; z: number; level: number; rotation: number; moving: boolean; run?: boolean; anim?: { seq: number; t0: number; hold?: boolean }; pose?: Pose; lift?: number; pitch?: number };
/** [hold]: the last frame of a death, kept (stepped back past the frames where the body shrinks away). */
export type Pose = { seq?: number; frame?: number; move?: number; moveFrame?: number; hold?: boolean };

export class Players {
    private idk: ArchiveTypeLoader<IdkType>;
    private models: IndexModelLoader;
    private baked = new Map<string, Baked>();
    private failed = new Map<string, number>(); // a look whose build failed, and when
    private warmed = new Set<string>();
    private warming = new Set<string>();
    private textureIdIndexMap = new Map<number, number>();
    private dataTexture?: Texture;
    private data = new Uint16Array(SLOTS * 4);
    private calls = new Map<number, DrawCall>(); // a draw call per map square's heightmap, reused across frames
    private draws: PlayerDraw[] = [];
    /** This frame's draws within the render distance, nearest first (their order is their slot in the data texture). */
    private near: PlayerDraw[] = [];
    /** The sequence each one drew last (by its name): the page's checks read it. */
    readonly drawnSeq = new Map<string, number>();
    private bakes = 0;
    private lastEvict = 0;
    /** The GPU bytes of every baked look and sequence. */
    bytes = 0;
    private npcs: NpcModelLoader;
    private spots: IndexTypeLoader<SpotAnimType>;
    private bodies = new Map<string, Model>();
    /** A look playing one sequence (an attack, a skill, eating): baked when first seen, the oldest dropped past a limit. */
    private seqs = new Map<string, BakedSeq | null>();
    private static readonly SEQS_KEPT = 200;
    /** An action's frame over a movement's (an attack while walking), one frame each, built when first drawn. */
    private duals = new Map<string, BakedSeq | null>();
    private static readonly DUALS_KEPT = 600;

    constructor(
        private mv: MapViewer,
        private budget: number,
    ) {
        const cs = mv.cacheSystem;
        this.idk = new ArchiveTypeLoader(IdkType, mv.loadedCache.info, cs.getIndex(IndexType.DAT2.configs).getArchive(ConfigType.DAT2.identkits));
        this.models = new IndexModelLoader(cs.getIndex(IndexType.DAT2.models));
        this.spots = new IndexTypeLoader(SpotAnimType, mv.loadedCache.info, cs.getIndex(IndexType.RS2.spotAnims));
        const lf = (mv as any).loaderFactory;
        this.npcs = new NpcModelLoader(mv.npcTypeLoader, this.models, mv.textureLoader, mv.seqTypeLoader, mv.seqFrameLoader, lf?.getSkeletalSeqLoader?.(), mv.varManager);
        this.prepare([PLACEHOLDER]);
    }

    /** The players to draw this frame (set by AcademyRenderer before each render). */
    set(draws: PlayerDraw[]): void {
        this.draws = draws;
    }

    private defaults(female: boolean): number[] {
        const parts = new Array(12).fill(0);
        for (let i = 0; i < 8; i++) {
            const want = (female ? FEMALE_FEATURES : MALE_FEATURES)[i];
            for (let id = 0; id < this.idk.getCount(); id++) {
                const t = this.idk.load(id);
                if (!t.nonSelectable && t.bodyPartyId === want) {
                    parts[BASE_PART_MAP[i]] = 256 + id;
                    break;
                }
            }
        }
        return parts;
    }

    /** A spot effect's sequence (rt4 SpotAnimType.seqId), -1 for none. */
    spotSeq(id: number): number {
        try {
            return this.spots.load(id).sequenceId ?? -1;
        } catch {
            return -1;
        }
    }

    /** The render set (stand, walks, turns, run) a look moves by: a player's own, or an NPC type's (its bas, else the
     *  stand and walk its type names). */
    basOf(look: Look): BasType {
        if (look.npc == null) return this.mv.basTypeLoader.load(look.bas ?? DEFAULT_BAS);
        const type = this.mv.npcTypeLoader.load(look.npc);
        if (type.basTypeId !== -1) return this.mv.basTypeLoader.load(type.basTypeId);
        const own = new BasType(-1, this.mv.loadedCache.info);
        own.idleSeqId = type.getIdleSeqId(this.mv.basTypeLoader);
        own.walkSeqId = type.getWalkSeqId(this.mv.basTypeLoader);
        return own;
    }

    /** A spot effect's sequence and how long it plays (ms), for the renderer to start and end it. */
    spotPlay(id: number): { seq: number; ms: number } {
        const seqId = this.spots.load(id).sequenceId;
        const seq = seqId >= 0 ? this.mv.seqTypeLoader.load(seqId) : undefined;
        if (!seq?.frameIds?.length) return { seq: -1, ms: 600 };
        let ms = 0;
        for (let i = 0; i < seq.frameIds.length; i++) ms += Math.max(1, seq.getFrameLength(this.mv.seqFrameLoader, i)) * CLIENT_TICK_MS;
        return { seq: seqId, ms };
    }

    /** A spot effect's model at its height, lit as the client lights them. */
    private spot(look: Look): Model | undefined {
        const type = this.spots.load(look.spot!);
        const data = type.modelId != null ? this.models.getModel(type.modelId) : undefined;
        if (!data) return undefined;
        const m = ModelData.merge([data], 1);
        if (type.recolorFrom) for (let i = 0; i < type.recolorFrom.length; i++) m.recolor(type.recolorFrom[i], type.recolorTo[i]);
        if (type.retextureFrom) for (let i = 0; i < type.retextureFrom.length; i++) m.retexture(type.retextureFrom[i], type.retextureTo[i]);
        const model = m.light(this.mv.textureLoader, type.ambient + 64, type.contrast + 850, -30, -50, -30);
        if (type.widthScale !== 128 || type.heightScale !== 128) model.scale(type.widthScale, type.heightScale, type.widthScale);
        if (type.orientation === 90) model.rotate90();
        else if (type.orientation === 180) model.rotate180();
        else if (type.orientation === 270) model.rotate270();
        if (look.h) model.translate(0, -look.h, 0);
        return model;
    }

    /** The look's body model, lit (rt4 PlayerAppearance.getBodyModel without slot animations). */
    private body(look: Look): Model | undefined {
        if (look.spot != null) return this.spot(look);
        const female = !!look.female;
        const parts = look.parts && look.parts.some((p) => p) ? look.parts : this.defaults(female);
        const pieces: ModelData[] = [];
        for (let i = 0; i < 12; i++) {
            const p = parts[i] ?? 0;
            if (p >= 0x8000) {
                const obj = this.mv.objTypeLoader.load(p - 0x8000);
                const ids = female ? [obj.femaleModel, obj.femaleModel1, obj.femaleModel2] : [obj.maleModel, obj.maleModel1, obj.maleModel2];
                if (ids[0] === -1) continue;
                const ms = ids.filter((id) => id !== -1).map((id) => this.models.getModel(id)).filter((m): m is ModelData => !!m);
                if (!ms.length) continue;
                const m = ms.length === 1 ? ms[0] : ModelData.merge(ms, ms.length);
                const off = female ? obj.womanWearOff : obj.manWearOff;
                if (off && (off[0] || off[1] || off[2])) m.translate(off[0], off[1], off[2]);
                if (obj.recolorFrom) for (let j = 0; j < obj.recolorFrom.length; j++) m.recolor(obj.recolorFrom[j], obj.recolorTo[j]);
                if (obj.retextureFrom) for (let j = 0; j < obj.retextureFrom.length; j++) m.retexture(obj.retextureFrom[j], obj.retextureTo[j]);
                pieces.push(m);
            } else if (p >= 256) {
                const kit = this.idk.load(p - 256);
                if (!kit.modelIds) continue;
                const ms = kit.modelIds.map((id) => this.models.getModel(id)).filter((m): m is ModelData => !!m);
                if (!ms.length) continue;
                const m = ms.length === 1 ? ms[0] : ModelData.merge(ms, ms.length);
                if (kit.recolorFrom) for (let j = 0; j < kit.recolorFrom.length; j++) m.recolor(kit.recolorFrom[j], kit.recolorTo[j]);
                if (kit.retextureFrom) for (let j = 0; j < kit.retextureFrom.length; j++) m.retexture(kit.retextureFrom[j], kit.retextureTo[j]);
                pieces.push(m);
            }
        }
        if (!pieces.length) return undefined;
        const merged = ModelData.merge(pieces, pieces.length);
        const colors = look.colors ?? [0, 0, 0, 0, 0];
        for (let i = 0; i < 5; i++) {
            const c = colors[i] ?? 0;
            if (DST_BODY[i].length > c) merged.recolor(SRC_BODY[i], DST_BODY[i][c]);
            if (DST_SKIN[i].length > c) merged.recolor(SRC_SKIN[i], DST_SKIN[i][c]);
        }
        return merged.light(this.mv.textureLoader, 64, 850, -30, -50, -30);
    }

    private animate(model: Model, seq: SeqType, frame: number): Model {
        const f = this.mv.seqFrameLoader.load(seq.frameIds[frame]);
        if (!f) return Model.copyAnimated(model, true, true);
        const m = Model.copyAnimated(model, !f.hasAlphaTransform, !f.hasColorTransform);
        m.animate(f, undefined, seq.op14);
        return m;
    }

    private frames(buf: SceneBuffer, model: Model, seq: SeqType | undefined): AnimationFrames | undefined {
        if (!seq || !seq.frameIds || !seq.frameIds.length) return undefined;
        const frames: DrawRange[] = [], alpha: DrawRange[] = [];
        let anyAlpha = false;
        for (let i = 0; i < seq.frameIds.length; i++) {
            const m = this.animate(model, seq, i);
            frames.push(buf.addModelAnimFrame(m, false));
            const a = buf.addModelAnimFrame(m, true);
            alpha.push(a);
            if (a[1] > 0) anyAlpha = true;
        }
        return { frames, framesAlpha: anyAlpha ? alpha : undefined };
    }

    /** Whether what the look (and its sequence) reads is in a cache read archive by archive (the website's map): a
     *  dry build lists what is missing, which is fetched in one bundle while the look is left undrawn; true at once
     *  for a cache held whole. */
    private warm(look: Look, seqId?: number): boolean {
        const remote = RemoteStore.active;
        if (!remote) return true;
        const k = JSON.stringify(look) + "|" + (seqId ?? "");
        if (this.warmed.has(k)) return true;
        if (this.warming.has(k)) return false;
        const missing = remote.deferring(() => this.reads(look, seqId));
        this.npcs.clearCache();
        if (!missing.length) {
            this.warmed.add(k);
            return true;
        }
        this.fetch([k], missing);
        return false;
    }

    /** Reads what building the look (and its sequence) reads: in a dry run, what it lacks. */
    private reads(look: Look, seqId?: number): void {
        const seq = (id: number | undefined) => (id != null && id >= 0 ? this.mv.seqTypeLoader.load(id) : undefined);
        // each read on its own: a missing archive fails only its own read, so one dry run lists every archive the build
        // reads (a run that stopped at the first left the rest to synchronous fetches mid-bake)
        const read = (f: () => unknown) => {
            try {
                f();
            } catch {}
        };
        let frames: number[] = [];
        if (look.npc != null) {
            const type = this.mv.npcTypeLoader.load(look.npc);
            const shown = type.transforms ? type.transform(this.mv.varManager, this.mv.npcTypeLoader) : type;
            if (shown) for (const id of shown.modelIds ?? []) read(() => this.models.getModel(id));
            const bas = this.mv.basTypeLoader;
            for (const s of [seq(type.getIdleSeqId(bas)), seq(type.getWalkSeqId(bas)), seq(seqId)]) frames = frames.concat(s?.frameIds ?? []);
        } else {
            read(() => this.body(look));
            const bas = look.spot != null ? undefined : this.mv.basTypeLoader.load(look.bas ?? DEFAULT_BAS);
            for (const s of [seq(bas?.idleSeqId), seq(bas?.walkSeqId), seq(seqId)]) frames = frames.concat(s?.frameIds ?? []);
        }
        for (const f of frames) read(() => this.mv.seqFrameLoader.load(f));
    }

    private fetch(keys: string[], missing: number[]): void {
        for (const k of keys) this.warming.add(k);
        RemoteStore.active!.prefetch(missing)
            .catch(() => keys.forEach((k) => this.warmed.add(k))) // a bundle that fails: the build reads what it lacks one by one
            .finally(() => keys.forEach((k) => this.warming.delete(k)));
    }

    /** Starts fetching what the looks are built from, in one bundle (a camera that jumped somewhere new: its players'
     *  looks, before they are first drawn). */
    prepare(looks: Look[]): void {
        const remote = RemoteStore.active;
        if (!remote) return;
        const keys = [...new Set(looks.map((l) => JSON.stringify(l) + "|"))].filter((k) => !this.warmed.has(k) && !this.warming.has(k));
        if (!keys.length) return;
        const missing = new Set<number>();
        for (const k of keys) for (const m of remote.deferring(() => this.reads(JSON.parse(k.slice(0, -1))))) missing.add(m);
        this.npcs.clearCache();
        if (missing.size) this.fetch(keys, [...missing]);
        else keys.forEach((k) => this.warmed.add(k));
    }

    /** The baked frames' buffers on the GPU, counted against the budget. */
    private upload(buf: SceneBuffer): { vao: VertexArray; free: () => void; bytes: number } {
        const app = (this.mv.renderer as any).app;
        const verts = buf.vertexBuf.byteArray(), indices = new Int32Array(buf.indices);
        const vb = app.createInterleavedBuffer(12, verts);
        const ib = app.createIndexBuffer(PicoGL.UNSIGNED_INT, indices);
        const vao = app.createVertexArray().vertexAttributeBuffer(0, vb, { type: PicoGL.UNSIGNED_INT, size: 3, stride: 12, integer: true as any }).indexBuffer(ib);
        const bytes = verts.byteLength + indices.byteLength;
        this.bytes += bytes;
        return { vao, bytes, free: () => { vao.delete(); vb.delete(); ib.delete(); this.bytes -= bytes; } };
    }

    private bake(look: Look): Baked | undefined {
        const key = JSON.stringify(look);
        const have = this.baked.get(key);
        if (have) return have;
        const failedAt = this.failed.get(key);
        if (failedAt !== undefined && performance.now() - failedAt < RETRY_MS) return undefined;
        if (this.bakes >= BAKES_PER_FRAME) return undefined;
        if (!this.warm(look)) return undefined;
        this.bakes++;
        const r = this.mv.renderer as any;
        if (!this.textureIdIndexMap.size && r.textureIds?.length) (r.textureIds as number[]).forEach((id, i) => this.textureIdIndexMap.set(id, i));
        try {
            if (look.npc != null) {
                const b = this.bakeNpc(look.npc, r);
                this.baked.set(key, b);
                return b;
            }
            const model = this.body(look);
            if (!model) throw new Error("no body parts");
            const bas = look.spot != null ? undefined : this.mv.basTypeLoader.load(look.bas ?? DEFAULT_BAS); // a spot effect stands still until played
            const idleSeq = bas && bas.idleSeqId >= 0 ? this.mv.seqTypeLoader.load(bas.idleSeqId) : undefined;
            const walkSeq = bas && bas.walkSeqId >= 0 ? this.mv.seqTypeLoader.load(bas.walkSeqId) : undefined;
            const buf = new SceneBuffer(this.mv.textureLoader, this.textureIdIndexMap, 20000);
            let idle = this.frames(buf, model, idleSeq);
            const walk = this.frames(buf, model, walkSeq);
            if (!idle) {
                const still = { frames: [buf.addModelAnimFrame(model, false)], framesAlpha: undefined };
                idle = still;
            }
            const b: Baked = { ...this.upload(buf), idle, walk, idleSeq, walkSeq, runSeqId: bas?.runSeqId, size: 1, used: 0 };
            this.baked.set(key, b);
            return b;
        } catch (e) {
            console.warn("academy: player look failed", look, e);
            this.failed.set(key, performance.now()); // tried again in a while: a fetch that failed may not fail twice
            this.warmed.delete(JSON.stringify(look) + "|");
            return undefined;
        }
    }

    /** An NPC type's model with every frame of its stand and walk sequences, as the viewer's NPC loader builds them. */
    private bakeNpc(id: number, r: any): Baked {
        const type = this.mv.npcTypeLoader.load(id);
        // a type of this cache names its stand and walk through its render set (bas), as the map's own NPC loader reads them
        const idleId = type.getIdleSeqId(this.mv.basTypeLoader), walkId = type.getWalkSeqId(this.mv.basTypeLoader);
        const idleSeq = idleId >= 0 ? this.mv.seqTypeLoader.load(idleId) : undefined;
        const walkSeq = walkId >= 0 ? this.mv.seqTypeLoader.load(walkId) : undefined;
        const runSeqId = type.basTypeId !== -1 ? this.mv.basTypeLoader.load(type.basTypeId).runSeqId : undefined;
        const buf = new SceneBuffer(this.mv.textureLoader, this.textureIdIndexMap, 20000);
        const frames = (seq: SeqType | undefined): AnimationFrames | undefined => {
            const n = seq ? (seq.isSkeletalSeq() ? seq.getSkeletalDuration() : seq.frameIds?.length ?? 0) : 0;
            if (!seq || !n) return undefined;
            const fs: DrawRange[] = [], alpha: DrawRange[] = [];
            let anyAlpha = false;
            for (let i = 0; i < n; i++) {
                const m = this.npcs.getModel(type, seq.id, i);
                if (!m) return undefined;
                fs.push(buf.addModelAnimFrame(m, false));
                const a = buf.addModelAnimFrame(m, true);
                alpha.push(a);
                if (a[1] > 0) anyAlpha = true;
            }
            return { frames: fs, framesAlpha: anyAlpha ? alpha : undefined };
        };
        let idle = frames(idleSeq);
        const walk = frames(walkSeq);
        if (!idle) {
            const m = this.npcs.getModel(type, -1, -1);
            if (!m) throw new Error(`no model for npc ${id}`);
            idle = { frames: [buf.addModelAnimFrame(m, false)], framesAlpha: undefined };
        }
        return { ...this.upload(buf), idle, walk, idleSeq, walkSeq, runSeqId, size: type.size || 1, used: 0 };
    }

    /** The look with every frame of one sequence (the feed's animation), or null when it cannot be built. */
    private bakeSeq(look: Look, seqId: number): BakedSeq | null {
        const key = JSON.stringify(look) + "|" + seqId;
        if (this.seqs.has(key)) return this.seqs.get(key)!;
        if (this.bakes >= BAKES_PER_FRAME) return null;
        if (!this.warm(look, seqId)) return null;
        this.bakes++;
        let out: BakedSeq | null = null;
        try {
            const seq = this.mv.seqTypeLoader.load(seqId);
            if (seq && seq.frameIds?.length) {
                const buf = new SceneBuffer(this.mv.textureLoader, this.textureIdIndexMap, 20000);
                let frames: AnimationFrames | undefined;
                if (look.npc != null) {
                    const type = this.mv.npcTypeLoader.load(look.npc);
                    const fs: DrawRange[] = [], alpha: DrawRange[] = [];
                    let anyAlpha = false;
                    for (let i = 0; i < seq.frameIds.length; i++) {
                        const m = this.npcs.getModel(type, seqId, i);
                        if (!m) throw new Error("no frame");
                        fs.push(buf.addModelAnimFrame(m, false));
                        const a = buf.addModelAnimFrame(m, true);
                        alpha.push(a);
                        if (a[1] > 0) anyAlpha = true;
                    }
                    frames = { frames: fs, framesAlpha: anyAlpha ? alpha : undefined };
                } else {
                    const lk = JSON.stringify(look);
                    let body = this.bodies.get(lk);
                    if (!body) { body = this.body(look); if (body) this.bodies.set(lk, body); }
                    if (body) frames = this.frames(buf, body, seq);
                }
                if (frames) {
                    let ms = 0;
                    for (let i = 0; i < seq.frameIds.length; i++) ms += Math.max(1, seq.getFrameLength(this.mv.seqFrameLoader, i)) * CLIENT_TICK_MS;
                    out = { ...this.upload(buf), frames, seq, ms, used: 0 };
                }
            }
        } catch (e) {
            out = null;
        }
        this.seqs.set(key, out);
        if (this.seqs.size > Players.SEQS_KEPT) {
            const [oldest, v] = this.seqs.entries().next().value as [string, any];
            v?.free();
            this.seqs.delete(oldest);
        }
        return out;
    }

    /** rt4 Model.applyDualAnimation: the action's frame on the skeleton's groups outside its framegroup, the movement's
     *  on those inside (the legs walk while the arms attack). One frame of the look, built when first drawn. */
    private bakeDual(look: Look, seq: SeqType, frame: number, move: SeqType, moveFrame: number): BakedSeq | null {
        const key = `${JSON.stringify(look)}|${seq.id}:${frame}|${move.id}:${moveFrame}`;
        if (this.duals.has(key)) return this.duals.get(key)!;
        if (this.bakes >= BAKES_PER_FRAME) return null;
        if (!this.warm(look, seq.id) || !this.warm(look, move.id)) return null;
        this.bakes++;
        let out: BakedSeq | null = null;
        try {
            const f1 = this.mv.seqFrameLoader.load(seq.frameIds[frame]);
            const f2 = this.mv.seqFrameLoader.load(move.frameIds[moveFrame]);
            let base: Model | undefined, type;
            if (look.npc != null) {
                type = this.mv.npcTypeLoader.load(look.npc);
                if (type.transforms) type = type.transform(this.mv.varManager, this.mv.npcTypeLoader) ?? undefined;
                if (type) {
                    this.npcs.getModel(type, -1, -1);
                    base = (this.npcs as any).modelCache.get(type.id); // unscaled: scaled after it is posed, as the loader does
                }
            } else {
                const lk = JSON.stringify(look);
                base = this.bodies.get(lk);
                if (!base) {
                    base = this.body(look);
                    if (base) this.bodies.set(lk, base);
                }
            }
            if (base && f1 && f2) {
                const m = Model.copyAnimated(base, !(f1.hasAlphaTransform || f2.hasAlphaTransform), !(f1.hasColorTransform || f2.hasColorTransform));
                const group: boolean[] = [];
                for (const g of seq.masks!) if (g < 256) group[g] = true;
                Model.resetAnimateOrigin();
                m.transformInterpolated(f1.base, f1, undefined, group, false, seq.op14, 0xffff);
                Model.resetAnimateOrigin();
                m.transformInterpolated(f1.base, f2, undefined, group, true, move.op14, 0xffff);
                m.postAnimate();
                if (type && (type.widthScale !== 128 || type.heightScale !== 128)) m.scale(type.widthScale, type.heightScale, type.widthScale);
                const buf = new SceneBuffer(this.mv.textureLoader, this.textureIdIndexMap, 20000);
                const a = buf.addModelAnimFrame(m, true);
                const frames = { frames: [buf.addModelAnimFrame(m, false)], framesAlpha: a[1] > 0 ? [a] : undefined };
                out = { ...this.upload(buf), frames, seq, ms: 0, used: 0 };
            }
        } catch (e) {
            out = null;
        }
        this.duals.set(key, out);
        if (this.duals.size > Players.DUALS_KEPT) {
            const [oldest, v] = this.duals.entries().next().value as [string, any];
            v?.free();
            this.duals.delete(oldest);
        }
        return out;
    }

    /** What a posed draw shows: the frames the client picked (Motion), or null while they build. */
    private posed(d: PlayerDraw): { vao: VertexArray; anim: AnimationFrames; f: number; seq: SeqType } | null {
        const p = d.pose!;
        const seq = p.seq != null && p.seq >= 0 ? this.mv.seqTypeLoader.load(p.seq) : undefined;
        const move = p.move != null && p.move >= 0 ? this.mv.seqTypeLoader.load(p.move) : undefined;
        // Player.render: both drawn as one only when the action names a framegroup (Model.applyDualAnimation)
        if (seq && move && seq.masks && seq.frameIds?.length && move.frameIds?.length) {
            const dual = this.bakeDual(d.look, seq, Math.min(p.frame ?? 0, seq.frameIds.length - 1), move, Math.min(p.moveFrame ?? 0, move.frameIds.length - 1));
            if (dual) dual.used = performance.now();
            return dual ? { vao: dual.vao, anim: dual.frames, f: 0, seq } : null;
        }
        const one = seq ?? move;
        if (!one) return null;
        const baked = this.bakeSeq(d.look, one.id);
        if (!baked) return null;
        baked.used = performance.now();
        let f = Math.min(Math.max(0, (seq ? p.frame : p.moveFrame) ?? 0), baked.frames.frames.length - 1);
        // a held death stops on its last whole frame: the game's own ends with the body shrunk to nothing
        if (p.hold) while (f > 0 && baked.frames.frames[f][1] < baked.frames.frames[0][1] / 2) f--;
        return { vao: baked.vao, anim: baked.frames, f, seq: one };
    }

    /** The frame of a sequence at a time, by the sequence's own frame lengths (client ticks). */
    private frameAt(seq: SeqType | undefined, count: number, time: number, loop = true): number {
        if (!seq || count <= 1) return 0;
        let total = 0;
        for (let i = 0; i < count; i++) total += Math.max(1, seq.getFrameLength(this.mv.seqFrameLoader, i));
        let t = Math.floor(time / CLIENT_TICK_MS);
        t = loop ? t % total : Math.min(t, total - 1);
        for (let i = 0; i < count; i++) {
            t -= Math.max(1, seq.getFrameLength(this.mv.seqFrameLoader, i));
            if (t < 0) return i;
        }
        return 0;
    }

    /** Draws every player into the current frame: opaque faces, or the transparent ones. Called by the viewer's
     *  renderer right after its own NPC passes, with the same program and scene uniforms. */
    render(transparent: boolean): void {
        const r = this.mv.renderer as any;
        if (!this.draws.length || !r.npcProgram || !r.textureArray || !r.textureMaterials || !r.sceneUniformBuffer) return;
        const app = r.app;
        const time = performance.now();
        if (!transparent) {
            // who is drawn: those on a loaded square within the render distance of the camera, as the map draws its own;
            // their looks build (nearest first) while their ground still loads, and the placeholder first of all
            const cam = this.mv.camera, cx = cam.getPosX(), cz = cam.getPosZ(), far = this.mv.renderDistance;
            const dist = (d: PlayerDraw) => Math.max(Math.abs(d.x - cx), Math.abs(d.z - cz));
            const close = this.draws.filter((d) => dist(d) <= far);
            close.sort((a, b) => dist(a) - dist(b));
            this.bakes = 0;
            this.bake(PLACEHOLDER);
            for (const d of close) if (this.bakes < BAKES_PER_FRAME) this.bake(d.look);
            this.near = close.filter((d) => r.mapManager.getMap(Math.floor(d.x / 64), Math.floor(d.z / 64)));
            if (this.near.length > SLOTS) this.near.length = SLOTS;
            if (time - this.lastEvict > 500) {
                this.lastEvict = time;
                this.evict(time);
            }
            // the per-player data the shader reads: local position in the square (1/128 tile), facing and plane
            for (let i = 0; i < this.near.length; i++) {
                const d = this.near[i];
                const half = ((this.bake(d.look)?.size ?? 1) * 128) / 2; // an NPC of n tiles stands centred on its n x n
                const lx = Math.round((d.x - (Math.floor(d.x / 64) * 64)) * 128 + half);
                const lz = Math.round((d.z - (Math.floor(d.z / 64) * 64)) * 128 + half);
                this.data[i * 4] = lx;
                this.data[i * 4 + 1] = lz;
                this.data[i * 4 + 2] = ((d.rotation & 2047) << 2) | (d.level & 3);
                this.data[i * 4 + 3] = 0;
            }
            if (!this.dataTexture) this.dataTexture = app.createTexture2D(this.data, 16, SLOTS / 16, { internalFormat: PicoGL.RGBA16UI, minFilter: PicoGL.NEAREST, magFilter: PicoGL.NEAREST });
            else this.dataTexture.data(this.data);
        }
        if (!this.dataTexture) return;
        for (let i = 0; i < this.near.length; i++) {
            const d = this.near[i];
            const mapX = Math.floor(d.x / 64), mapY = Math.floor(d.z / 64);
            const square = r.mapManager.getMap(mapX, mapY);
            if (!square) continue;
            const own = this.bake(d.look);
            const b = own ?? (d.look.spot == null ? this.baked.get(PLACEHOLDER_KEY) : undefined); // a spot effect waits for its own
            if (!b) continue;
            b.used = time;
            const posed = own && d.pose ? this.posed(d) : null;
            if (d.pose && !posed && d.look.spot != null) continue; // a spot effect's frames still build: nothing yet
            // a posed one whose frames still build stands or walks meanwhile, as below
            if (posed) {
                if (d.n && d.look.spot == null) this.drawnSeq.set(d.n, posed.seq.id);
                const range = transparent ? (posed.anim.framesAlpha ? posed.anim.framesAlpha[posed.f] : NULL_DRAW_RANGE) : posed.anim.frames[posed.f];
                if (!range || range[1] === 0) continue;
                this.drawCall(app, r, posed.vao, mapX, mapY, i, square, range, d);
                continue;
            }
            // the feed's animation plays once from when it started, then the stand or walk again
            const played = own && d.anim && time - d.anim.t0 >= 0 ? this.bakeSeq(d.look, d.anim.seq) : null;
            if (played) played.used = time;
            const playing = played && d.anim && (d.anim.hold || time - d.anim.t0 < played.ms); // a held one stays on its last frame
            // a runner loops the look's run sequence, baked like a played one
            const ran = own && !playing && d.moving && d.run && (b.runSeqId ?? -1) >= 0 ? this.bakeSeq(d.look, b.runSeqId!) : null;
            if (ran) ran.used = time;
            const anim = playing ? played!.frames : ran ? ran.frames : d.moving && b.walk ? b.walk : b.idle!;
            const seq = playing ? played!.seq : ran ? ran.seq : d.moving && b.walk ? b.walkSeq : b.idleSeq;
            if (d.n) this.drawnSeq.set(d.n, seq?.id ?? -1);
            let f = playing ? this.frameAt(seq, anim.frames.length, time - d.anim!.t0, false) : this.frameAt(seq, anim.frames.length, time);
            // a held animation (a death) stops on its last whole frame: the game's own ends with the body shrunk to nothing
            if (playing && d.anim!.hold) while (f > 0 && anim.frames[f][1] < anim.frames[0][1] / 2) f--;
            const vao = playing ? played!.vao : ran ? ran.vao : b.vao;
            const range = transparent ? (anim.framesAlpha ? anim.framesAlpha[f] : NULL_DRAW_RANGE) : anim.frames[f];
            if (!range || range[1] === 0) continue;
            this.drawCall(app, r, vao, mapX, mapY, i, square, range, d);
        }
    }

    private drawCall(app: any, r: any, vao: VertexArray, mapX: number, mapY: number, slot: number, square: any, range: DrawRange, d: PlayerDraw): void {
        const call: DrawCall = app
            .createDrawCall(r.npcProgram, vao)
            .uniformBlock("SceneUniforms", r.sceneUniformBuffer)
            .uniform("u_timeLoaded", -1000)
            .uniform("u_mapPos", vec2.fromValues(mapX, mapY))
            .uniform("u_npcDataOffset", slot)
            .uniform("u_drawId", 0)
            .uniform("u_lift", d.lift ?? 0)
            .uniform("u_pitch", d.pitch ?? 0)
            .texture("u_textures", r.textureArray)
            .texture("u_textureMaterials", r.textureMaterials)
            .texture("u_heightMap", square.heightMapTexture)
            .texture("u_npcDataTexture", this.dataTexture!)
            .drawRanges(range);
        call.draw();
    }

    /** Over the budget, the looks and sequences not drawn for IDLE_MS go (their GPU buffers), least recently drawn first. */
    private evict(time: number): void {
        if (this.bytes <= this.budget) return;
        const idle: [string, Baked | BakedSeq, boolean][] = [];
        for (const [k, b] of this.baked) if (time - b.used > IDLE_MS && k !== PLACEHOLDER_KEY) idle.push([k, b, false]);
        for (const [k, b] of this.seqs) if (b && time - b.used > IDLE_MS) idle.push([k, b, true]);
        for (const [k, b] of this.duals) if (b && time - b.used > IDLE_MS) idle.push(["dual|" + k, b, true]);
        idle.sort((a, b) => a[1].used - b[1].used);
        for (const [k, b, seq] of idle) {
            if (this.bytes <= this.budget) break;
            b.free();
            if (k.startsWith("dual|")) this.duals.delete(k.slice(5));
            else if (seq) this.seqs.delete(k);
            else {
                this.baked.delete(k);
                this.bodies.delete(k);
            }
        }
    }
}
