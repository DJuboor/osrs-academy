// academy: exports the sprites the /live page draws with, from the server's own cache, by posting PNGs to the serving
// origin (`POST /academy/sprites?path=...`: the world's layer writes it under its data/academy/sprites/, the operator's on a
// fixtures world only (platform/live/Live.kt); the repo's server/data/academy/sprites is copied from there):
//   item/{id}.png   every item's icon, drawn the way the client draws it (the model at its 2D angles and zoom into a
//                   32x32 cell, its textures, the black outline, the shadow; a bank note is the sheet of paper with its
//                   item, smaller, over it)
//   ui/{archive}.png or ui/{archive}_{n}.png   every sprite of the sprite index, for the panel art and the skill icons
//   ui/index.json   what was exported, for the contact sheet
//   map/...         the surface (level 0) as the minimap draws it, for the map view zoomed out past what the 3D
//                   scene holds: a WebP per square, an overview of them all, an index (`?what=map`)
// Opened at /live/export on the serving origin. Software rendering only; no WebGL.
import { fetchCacheList, loadCacheFiles } from "../mapviewer/Caches";
import { COSINE, SINE } from "../rs/MathConstants";
import { CacheSystem } from "../rs/cache/CacheSystem";
import { IndexType } from "../rs/cache/IndexType";
import { getCacheLoaderFactory } from "../rs/cache/loader/CacheLoaderFactory";
import { ObjModelLoader } from "../rs/config/objtype/ObjModelLoader";
import { ObjType } from "../rs/config/objtype/ObjType";
import { Bzip2 } from "../rs/compression/Bzip2";
import { Gzip } from "../rs/compression/Gzip";
import { Model } from "../rs/model/Model";
import { ModelData } from "../rs/model/ModelData";
import { SpriteLoader } from "../rs/sprite/SpriteLoader";
import { ProceduralTextureLoader } from "../rs/texture/ProceduralTextureLoader";
import { TextureLoader } from "../rs/texture/TextureLoader";
import { HSL_RGB_MAP } from "../rs/util/ColorUtil";
import { decodeInterface } from "./Interfaces";
import { LocModelLoader } from "../rs/config/loctype/LocModelLoader";
import { MapImageRenderer } from "../rs/map/MapImageRenderer";
import { LocLoadType, SceneBuilder } from "../rs/scene/SceneBuilder";
import { Scene } from "../rs/scene/Scene";
import { Hasher } from "../util/Hasher";

const SIZE = 32;
const OUTLINE = 1; // marker for the outline pass, painted black at the end
const SHADOW = 3153952;

function el(tag: string, style: string, text?: string): HTMLElement {
    const e = document.createElement(tag);
    e.style.cssText = style;
    if (text) e.textContent = text;
    return e;
}

/** The client's item icon: the lit model projected at the item's 2D angles into a 32x32 cell. 0 = transparent.
 *  [far]: the eye stands that many times further off (1.5 for the item drawn on a bank note). */
export function renderIcon(model: Model, obj: ObjType, textureLoader: TextureLoader, far = 1): Int32Array {
    const px = new Int32Array(SIZE * SIZE);
    const zoom = (obj.zoom2d * far) | 0;
    const sinPitch = (SINE[obj.xan2d] * zoom) >> 16;
    const cosPitch = (COSINE[obj.xan2d] * zoom) >> 16;
    let minY = 0;
    for (let v = 0; v < model.verticesCount; v++) minY = Math.min(minY, model.verticesY[v]);
    const eyeX = obj.offsetX2d;
    const eyeY = sinPitch + ((-minY / 2) | 0) + obj.offsetY2d; // the client lifts by modelHeight / 2, and modelHeight is -minY
    const eyeZ = cosPitch + obj.offsetY2d;
    const yaw = obj.yan2d & 2047, roll = obj.zan2d & 2047, eyePitch = obj.xan2d & 2047;
    const sinYaw = SINE[yaw], cosYaw = COSINE[yaw], sinRoll = SINE[roll], cosRoll = COSINE[roll];
    const sinEye = SINE[eyePitch], cosEye = COSINE[eyePitch];
    const midZ = (eyeY * sinEye + eyeZ * cosEye) >> 16;
    const n = model.verticesCount;
    const sx = new Int32Array(n), sy = new Int32Array(n), sz = new Int32Array(n);
    const vx = new Int32Array(n), vy = new Int32Array(n), vz = new Int32Array(n); // view space, for the textures
    const half = SIZE >> 1;
    for (let v = 0; v < n; v++) {
        let x = model.verticesX[v], y = model.verticesY[v], z = model.verticesZ[v], t;
        if (roll !== 0) { t = (y * sinRoll + x * cosRoll) >> 16; y = (y * cosRoll - x * sinRoll) >> 16; x = t; }
        if (yaw !== 0) { t = (z * sinYaw + x * cosYaw) >> 16; z = (z * cosYaw - x * sinYaw) >> 16; x = t; }
        x += eyeX; y += eyeY; z += eyeZ;
        t = (y * cosEye - z * sinEye) >> 16;
        z = (y * sinEye + z * cosEye) >> 16;
        y = t;
        vx[v] = x; vy[v] = y; vz[v] = z;
        sz[v] = z - midZ;
        sx[v] = z === 0 ? half : half + (((x << 9) / z) | 0);
        sy[v] = z === 0 ? half : half + (((y << 9) / z) | 0);
    }
    // faces back to front by the client's depth buckets (in a bucket, by face), back faces culled
    const order: number[] = [];
    const depth = new Int32Array(model.faceCount);
    for (let f = 0; f < model.faceCount; f++) {
        if (model.faceColors3[f] === -2) continue;
        const a = model.indices1[f], b = model.indices2[f], c = model.indices3[f];
        if ((sx[a] - sx[b]) * (sy[c] - sy[b]) - (sy[a] - sy[b]) * (sx[c] - sx[b]) <= 0) continue;
        depth[f] = ((sz[a] + sz[b] + sz[c]) / 3 | 0) + DEPTH_OFFSET;
        order.push(f);
    }
    order.sort((p, q) => depth[q] - depth[p] || p - q);
    for (const f of model.faceRenderPriorities ? byPriority(order, depth, model.faceRenderPriorities) : order) {
        const a = model.indices1[f], b = model.indices2[f], c = model.indices3[f];
        const alpha = model.faceAlphas ? model.faceAlphas[f] & 0xff : 0;
        const tex = model.faceTextures ? model.faceTextures[f] : -1;
        let c1: number, c2: number, c3: number;
        if (tex !== -1) {
            // a textured face's colours are its lightness (0-127)
            c1 = c2 = c3 = model.faceColors1[f] & 0x7f;
            if (model.faceColors3[f] !== -1) {
                c2 = model.faceColors2[f] & 0x7f;
                c3 = model.faceColors3[f] & 0x7f;
            }
            const t = texture(textureLoader, tex);
            if (t) {
                // the texture's plane: the face's texture vertices P, M, N, or its own corners
                let p = a, m = b, q = c;
                if (model.textureCoords && model.textureCoords[f] !== -1) {
                    const k = model.textureCoords[f] & 0xff;
                    p = model.textureMappingP[k]; m = model.textureMappingM[k]; q = model.textureMappingN[k];
                }
                const shade = texturedShade(t.texels, t.small, t.opaque,
                    vx[p], vx[m], vx[q], vy[p], vy[m], vy[q], vz[p], vz[m], vz[q], c1, c2, c3);
                fill(px, sx[a], sy[a], sx[b], sy[b], sx[c], sy[c], alpha, shade);
                continue;
            }
            // no pixels: the texture's average colour at the face's lightness, as the client falls back to
            const avg = textureLoader.getAverageHsl(tex) & 0xffff;
            c1 = ModelData.adjustLightness(avg, c1);
            c2 = ModelData.adjustLightness(avg, c2);
            c3 = ModelData.adjustLightness(avg, c3);
        } else if (model.faceColors3[f] === -1) {
            c1 = c2 = c3 = model.faceColors1[f] & 0xffff;
        } else {
            c1 = model.faceColors1[f] & 0xffff;
            c2 = model.faceColors2[f] & 0xffff;
            c3 = model.faceColors3[f] & 0xffff;
        }
        fill(px, sx[a], sy[a], sx[b], sy[b], sx[c], sy[c], alpha, (w1, w2, w3) => HSL_RGB_MAP[Math.round(c1 * w1 + c2 * w2 + c3 * w3) & 0xffff] & 0xffffff);
    }
    return px;
}

/** Keeps every depth bucket positive, as the client's offset by the model's size does. */
const DEPTH_OFFSET = 1 << 16;

/** SoftwareModel.draw's order for a model with face priorities: each priority's faces far to near, priorities 0-9 in
 *  turn, and the faces of 10 and then 11 (far to near) slipped in before 0, 3 and 5 while they lie further off than
 *  the mean depth of 1-2, 3-4 and 6-8; the rest of them last. */
function byPriority(order: number[], depth: Int32Array, priorities: Int8Array): number[] {
    const lists: number[][] = Array.from({ length: 12 }, () => []);
    const sums = new Array<number>(12).fill(0);
    for (const f of order) {
        const p = priorities[f];
        lists[p].push(f);
        sums[p] += depth[f];
    }
    const mean = (p: number, q: number) => (lists[p].length + lists[q].length > 0 ? Math.floor((sums[p] + sums[q]) / (lists[p].length + lists[q].length)) : 0);
    const before = [mean(1, 2), -1, -1, mean(3, 4), -1, mean(6, 8)];
    const late = [...lists[10], ...lists[11]];
    const out: number[] = [];
    let t = 0;
    for (let p = 0; p < 10; p++) {
        if (p === 0 || p === 3 || p === 5) while (t < late.length && depth[late[t]] > before[p]) out.push(late[t++]);
        out.push(...lists[p]);
    }
    while (t < late.length) out.push(late[t++]);
    return out;
}

/** The client's brightness, as HSL_RGB_MAP's. */
const BRIGHTNESS = 0.8;
type Texture = { texels: Int32Array; small: boolean; opaque: boolean };
const textures = new WeakMap<TextureLoader, Map<number, Texture | null>>();

/** A texture as the client's software renderer has it (Js5GlTextureProvider.getAnimatedPixels): 64 texels square
 *  when small, else 128, mirrored across, a blurred one's texels each the mean of the 3x3 round it; opaque by its
 *  material (the material's `alpha` byte is the client's opaque flag). Null where the loader has no pixels. */
function texture(loader: TextureLoader, id: number): Texture | null {
    let cache = textures.get(loader);
    if (!cache) textures.set(loader, (cache = new Map()));
    if (!cache.has(id)) {
        let t: Texture | null = null;
        try {
            const small = loader.isSmall(id), size = small ? 64 : 128;
            let texels = loader.getPixelsRgb(id, size, true, BRIGHTNESS);
            const proc = loader instanceof ProceduralTextureLoader ? loader : undefined;
            if (proc?.getTexture(id)?.bool1) texels = blur(texels, size);
            t = { texels, small, opaque: proc ? proc.materials[id]?.alpha ?? false : !loader.isTransparent(id) };
        } catch (e) {
            t = null;
        }
        cache.set(id, t);
    }
    return cache.get(id)!;
}

/** GlTexture's blur: each texel the mean of the 3x3 round it, wrapping at the edges, per channel. */
function blur(px: Int32Array, n: number): Int32Array {
    const out = new Int32Array(n * n);
    for (let y = 0; y < n; y++) {
        for (let x = 0; x < n; x++) {
            let r = 0, g = 0, b = 0;
            for (let dy = -1; dy <= 1; dy++) {
                for (let dx = -1; dx <= 1; dx++) {
                    const p = px[((y + dy + n) % n) * n + ((x + dx + n) % n)];
                    r += (p >> 16) & 0xff; g += (p >> 8) & 0xff; b += p & 0xff;
                }
            }
            out[y * n + x] = (((r / 9) | 0) << 16) | (((g / 9) | 0) << 8) | ((b / 9) | 0);
        }
    }
    return out;
}

/** The client's textured fill (Rasteriser.fillTexturedTriangle and its scanline): a pixel's texel from the plane of
 *  the texture vertices in view space, perspective-correct, darkened by the face's lightness; a transparent
 *  texture's empty texels are not drawn (-1). */
function texturedShade(texels: Int32Array, small: boolean, opaque: boolean, xA: number, xB: number, xC: number, yA: number, yB: number, yC: number,
    zA: number, zB: number, zC: number, l1: number, l2: number, l3: number): (w1: number, w2: number, w3: number, x: number, y: number) => number {
    const abx = xA - xB, aby = yA - yB, abz = zA - zB;
    const acx = xC - xA, acy = yC - yA, acz = zC - zA;
    const vertA = (Math.imul(acx, yA) - Math.imul(acy, xA)) << 14, horizA = (Math.imul(acy, zA) - Math.imul(acz, yA)) << 5, scanA = (Math.imul(acz, xA) - Math.imul(acx, zA)) << 5;
    const vertB = (Math.imul(abx, yA) - Math.imul(aby, xA)) << 14, horizB = (Math.imul(aby, zA) - Math.imul(abz, yA)) << 5, scanB = (Math.imul(abz, xA) - Math.imul(abx, zA)) << 5;
    const vertC = (Math.imul(aby, acx) - Math.imul(abx, acy)) << 14, horizC = (Math.imul(abz, acy) - Math.imul(aby, acz)) << 5, scanC = (Math.imul(abx, acz) - Math.imul(abz, acx)) << 5;
    const half = SIZE >> 1;
    return (w1, w2, w3, x, y) => {
        const dx = x - half, dy = y - half;
        const A = (vertA + Math.imul(scanA, dy) + Math.imul(horizA, dx)) | 0;
        const B = (vertB + Math.imul(scanB, dy) + Math.imul(horizB, dx)) | 0;
        const C = (vertC + Math.imul(scanC, dy) + Math.imul(horizC, dx)) | 0;
        const d = small ? C >> 12 : C >> 14;
        const u = d === 0 ? 0 : (A / d) | 0, v = d === 0 ? 0 : (B / d) | 0;
        const uv = small ? ((u << 20) + v) | 0 : ((u << 18) + v) | 0;
        const texel = small ? texels[(uv & 0xfc0) + (uv >>> 26)] : texels[(uv & 0x3f80) + (uv >>> 25)];
        if (!opaque && texel === 0) return -1;
        const light = ((l1 * w1 + l2 * w2 + l3 * w3) * 2) | 0;
        return ((((texel & 0xff00ff) * light) & 0xff00ff00) + (((texel & 0xff00) * light) & 0xff0000)) >>> 8 & 0xffffff;
    };
}

/** A triangle filled pixel by pixel at their centres; [shade] gives a pixel's colour from its weights (-1: none). */
function fill(px: Int32Array, x1: number, y1: number, x2: number, y2: number, x3: number, y3: number, alpha: number,
    shade: (w1: number, w2: number, w3: number, x: number, y: number) => number): void {
    const minX = Math.max(0, Math.min(x1, x2, x3)), maxX = Math.min(SIZE - 1, Math.max(x1, x2, x3));
    const minY = Math.max(0, Math.min(y1, y2, y3)), maxY = Math.min(SIZE - 1, Math.max(y1, y2, y3));
    const area = (x2 - x1) * (y3 - y1) - (x3 - x1) * (y2 - y1);
    if (area === 0) return;
    for (let y = minY; y <= maxY; y++) {
        for (let x = minX; x <= maxX; x++) {
            const cx = x + 0.5, cy = y + 0.5;
            let w1 = ((x2 - cx) * (y3 - cy) - (x3 - cx) * (y2 - cy)) / area;
            let w2 = ((x3 - cx) * (y1 - cy) - (x1 - cx) * (y3 - cy)) / area;
            let w3 = 1 - w1 - w2;
            if (w1 < -1e-6 || w2 < -1e-6 || w3 < -1e-6) continue;
            let rgb = shade(w1, w2, w3, x, y);
            if (rgb < 0) continue;
            const i = y * SIZE + x;
            if (alpha > 0) { // over what is drawn, or the empty canvas (black), as the client blends
                const d = px[i], k = alpha / 256, j = 1 - k;
                rgb = ((((d >> 16) & 0xff) * k + ((rgb >> 16) & 0xff) * j) << 16) | ((((d >> 8) & 0xff) * k + ((rgb >> 8) & 0xff) * j) << 8) | ((d & 0xff) * k + (rgb & 0xff) * j);
                rgb &= 0xffffff;
            }
            px[i] = rgb || 2;
        }
    }
}

/** The client's outline and, with [shadow], drop shadow around what was drawn. */
export function decorate(px: Int32Array, shadow = true): void {
    for (let x = SIZE - 1; x >= 0; x--) {
        for (let y = SIZE - 1; y >= 0; y--) {
            const i = x + y * SIZE;
            if (px[i] !== 0) continue;
            if ((x > 0 && px[i - 1] > 1) || (y > 0 && px[i - SIZE] > 1) || (x < SIZE - 1 && px[i + 1] > 1) || (y < SIZE - 1 && px[i + SIZE] > 1)) px[i] = OUTLINE;
        }
    }
    if (!shadow) return;
    for (let x = SIZE - 1; x >= 0; x--) {
        for (let y = SIZE - 1; y >= 0; y--) {
            const i = x + y * SIZE;
            if (px[i] === 0 && x > 0 && y > 0 && px[i - SIZE - 1] > 0) px[i] = SHADOW;
        }
    }
}

function toImageData(px: Int32Array, w: number, h: number): ImageData {
    const img = new ImageData(w, h);
    for (let i = 0; i < w * h; i++) {
        const p = px[i];
        if (p === 0) continue;
        const rgb = p === OUTLINE ? 0 : p;
        img.data[i * 4] = (rgb >> 16) & 0xff;
        img.data[i * 4 + 1] = (rgb >> 8) & 0xff;
        img.data[i * 4 + 2] = rgb & 0xff;
        img.data[i * 4 + 3] = 255;
    }
    return img;
}

async function toPng(img: ImageData): Promise<Blob> {
    const c = new OffscreenCanvas(img.width, img.height);
    c.getContext("2d")!.putImageData(img, 0, 0);
    return c.convertToBlob({ type: "image/png" });
}

async function post(path: string, blob: Blob): Promise<void> {
    const r = await fetch(`/academy/sprites?path=${encodeURIComponent(path)}`, { method: "POST", body: blob });
    if (!r.ok) throw new Error(`${path}: ${r.status}`);
}

export async function runExport(root: HTMLElement): Promise<void> {
    root.style.cssText = "background:#0e0f12;color:#e7e9ed;font:13px/1.5 system-ui;padding:16px;min-height:100vh";
    const status = el("div", "white-space:pre;margin-bottom:12px", "loading the cache…");
    root.appendChild(status);
    const sheet = el("div", "display:flex;flex-wrap:wrap;gap:2px;max-width:1200px");
    root.appendChild(sheet);
    const params = new URLSearchParams(window.location.search);
    const what = params.get("what") || "items,ui";
    const limit = Number(params.get("limit") || 0);

    await Promise.all([Bzip2.initWasm(), Gzip.initWasm(), Hasher.init()]);
    const cacheList = await fetchCacheList();
    if (!cacheList) throw new Error("no caches.json");
    const cache = await loadCacheFiles(cacheList.latest, undefined, (p) => { status.textContent = `loading the cache, ${((100 * p.current) / p.total) | 0}%`; });
    const cacheSystem = CacheSystem.fromFiles(cache.type, cache.files);
    const factory = getCacheLoaderFactory(cache.info, cacheSystem);
    const objTypeLoader = factory.getObjTypeLoader();
    const modelLoader = factory.getModelLoader();
    const textureLoader = factory.getTextureLoader();
    const objModels = new ObjModelLoader(objTypeLoader, modelLoader, textureLoader);
    let sent = 0, failed = 0;
    let queue: Promise<void>[] = [];
    // at most eight posts in flight
    const send = async (path: string, blob: Blob): Promise<void> => {
        queue.push(post(path, blob).then(() => { sent++; }, (e) => { failed++; console.warn(e); }));
        if (queue.length >= 8) { await Promise.all(queue); queue = []; }
    };

    // "notes": the bank notes alone (an item with a note template)
    if (what.includes("items") || what.includes("notes")) {
        const count = limit || objTypeLoader.getCount();
        const icons = new Map<number, Int32Array>();
        // the item a bank note is of, as the client draws it on the note: ten of it (a stack's own model), the eye half
        // as far again, outlined, no shadow
        const onNote = (id: number): Int32Array | undefined => {
            let obj = objTypeLoader.load(id);
            let stack = -1;
            if (obj.countObj) for (let i = 0; i < 10; i++) if (obj.countCo[i] !== 0 && 10 >= obj.countCo[i]) stack = obj.countObj[i];
            if (stack !== -1) obj = objTypeLoader.load(stack);
            const model = obj.model ? objModels.getModel(obj.id, 1) : undefined;
            if (!model) return undefined;
            const px = renderIcon(model, obj, textureLoader, 1.5);
            decorate(px, false);
            return px;
        };
        const icon = (id: number): Int32Array | undefined => {
            if (icons.has(id)) return icons.get(id);
            const obj = objTypeLoader.load(id);
            // a bank note (note: the item it is of; noteTemplate: the sheet of paper) is the template's model with the
            // item drawn over it
            const note = obj.noteTemplate !== -1 && obj.note !== -1;
            const shape = note ? objTypeLoader.load(obj.noteTemplate) : obj;
            if (shape.model === undefined || shape.model === 0 || (!note && obj.name === "null")) return undefined;
            const model = objModels.getModel(shape.id, 1);
            if (!model) return undefined;
            const px = renderIcon(model, shape, textureLoader);
            decorate(px);
            if (note) {
                const over = onNote(obj.note);
                if (!over) return undefined;
                for (let i = 0; i < px.length; i++) if (over[i] !== 0) px[i] = over[i];
            }
            icons.set(id, px);
            return px;
        };
        const from = Number(params.get("from") || 0);
        for (let id = from; id < count; id++) {
            if (id % 200 === 0) { objModels.clearCache(); icons.clear(); }
            if (!what.includes("items") && objTypeLoader.load(id).noteTemplate === -1) continue;
            let px: Int32Array | undefined;
            try { px = icon(id); } catch (e) { px = undefined; }
            if (!px) continue;
            const img = toImageData(px, SIZE, SIZE);
            await send(`item/${id}.png`, await toPng(img));
            if (id % 50 === 0 || id < 40) {
                const c = document.createElement("canvas");
                c.width = SIZE; c.height = SIZE;
                c.getContext("2d")!.putImageData(img, 0, 0);
                c.title = `${id} ${objTypeLoader.load(id).name}`;
                sheet.appendChild(c);
            }
            if (id % 200 === 0) { status.textContent = `items: ${id} of ${count}, sent ${sent}, failed ${failed}`; await new Promise((r) => setTimeout(r, 0)); }
        }
        status.textContent = `items done: sent ${sent}, failed ${failed}`;
    }

    if (what.includes("map")) {
        // every square with terrain, level 0, as the minimap draws it: map/{x}_{y}.webp at 2 px a tile for the map's
        // middle zoom, map/overview.webp (the bounding box of them all at half a pixel a tile) for the far one, and
        // map/index.json ({v, squares, overview: {x0, y0, cols, rows, px}}); v versions the image URLs
        const locTypeLoader = factory.getLocTypeLoader();
        const locModelLoader = new LocModelLoader(locTypeLoader, modelLoader, textureLoader, factory.getSeqTypeLoader(), factory.getSeqFrameLoader(), factory.getSkeletalSeqLoader());
        const mapFileLoader = factory.getMapFileLoader();
        const builder = new SceneBuilder(cache.info, mapFileLoader, factory.getUnderlayTypeLoader(), factory.getOverlayTypeLoader(), locTypeLoader, locModelLoader, cache.xteas);
        const images = new MapImageRenderer(textureLoader, locTypeLoader, factory.getMapScenes(), factory.getMapFunctions());
        const border = 6, n = Scene.MAP_SQUARE_SIZE, OV = 32;
        const squares: number[][] = [];
        for (let x = 0; x < 100; x++) for (let y = 0; y < 200; y++) if (mapFileLoader.getTerrainData(x, y)) squares.push([x, y]);
        const x0 = Math.min(...squares.map((q) => q[0])), y0 = Math.min(...squares.map((q) => q[1]));
        const cols = Math.max(...squares.map((q) => q[0])) - x0 + 1, rows = Math.max(...squares.map((q) => q[1])) - y0 + 1;
        const overview = new OffscreenCanvas(cols * OV, rows * OV);
        const oc = overview.getContext("2d")!;
        oc.fillStyle = "#566275"; // the minimap's sea
        oc.fillRect(0, 0, overview.width, overview.height);
        oc.imageSmoothingQuality = "high";
        const done: number[][] = [];
        for (const [x, y] of squares) {
            try {
                const scene = builder.buildScene(x * n - border, y * n - border, n + border * 2, n + border * 2, false, LocLoadType.NO_MODELS);
                const px = images.renderMinimapHd(scene, 0, true); // 4 px a tile, the border around
                const full = new ImageData((n + border * 2) * 4, (n + border * 2) * 4);
                const view = new DataView(full.data.buffer);
                for (let i = 0; i < px.length; i++) view.setUint32(i * 4, (px[i] << 8) | 0xff);
                const big = new OffscreenCanvas(n * 4, n * 4);
                big.getContext("2d")!.putImageData(full, -border * 4, -border * 4);
                const small = new OffscreenCanvas(n * 2, n * 2);
                const sc = small.getContext("2d")!;
                sc.imageSmoothingQuality = "high";
                sc.drawImage(big, 0, 0, n * 2, n * 2);
                oc.drawImage(big, (x - x0) * OV, (rows - 1 - (y - y0)) * OV, OV, OV); // north up
                await send(`map/${x}_${y}.webp`, await small.convertToBlob({ type: "image/webp", quality: 0.82 }));
                done.push([x, y]);
            } catch (e) {
                if (!failed) { console.warn("map square", x, y, e); sheet.appendChild(el("div", "color:#f2555a", `map square ${x},${y}: ${e instanceof Error ? e.stack || e.message : e}`)); }
                failed++;
            }
            if (done.length % 20 === 0) { status.textContent = `map: ${done.length} of ${squares.length} squares, sent ${sent}, failed ${failed}`; await new Promise((r) => setTimeout(r, 0)); }
        }
        await send("map/overview.webp", await overview.convertToBlob({ type: "image/webp", quality: 0.8 }));
        await send("map/index.json", new Blob([JSON.stringify({ v: Date.now(), squares: done, overview: { x0, y0, cols, rows, px: OV } })], { type: "application/json" }));
        status.textContent = `map done: ${done.length} squares`;
    }

    if (what.includes("ui")) {
        const spriteIndex = cacheSystem.getIndex(IndexType.DAT2.sprites);
        const ids = spriteIndex.getArchiveIds();
        const index: { archive: number; count: number; width: number; height: number }[] = [];
        for (let k = 0; k < ids.length; k++) {
            const archive = ids[k];
            let sprites;
            try { sprites = SpriteLoader.loadIntoIndexedSprites(spriteIndex, archive); } catch (e) { sprites = undefined; }
            if (!sprites || !sprites.length) continue;
            index.push({ archive, count: sprites.length, width: sprites[0].width, height: sprites[0].height });
            for (let i = 0; i < sprites.length; i++) {
                const s = sprites[i];
                const w = s.width, h = s.height;
                if (!w || !h || w > 1024 || h > 1024) continue;
                const px = new Int32Array(w * h);
                for (let y = 0; y < s.subHeight; y++) {
                    for (let x = 0; x < s.subWidth; x++) {
                        const p = s.pixels[y * s.subWidth + x];
                        if (p === 0) continue;
                        const X = x + s.xOffset, Y = y + s.yOffset;
                        if (X < 0 || Y < 0 || X >= w || Y >= h) continue;
                        px[Y * w + X] = (s.palette[p & 0xff] & 0xffffff) || 2;
                    }
                }
                const img = toImageData(px, w, h);
                await send(sprites.length === 1 ? `ui/${archive}.png` : `ui/${archive}_${i}.png`, await toPng(img));
                if (k % 10 === 0 && i === 0 && w <= 200 && h <= 200) {
                    const c = document.createElement("canvas");
                    c.width = w; c.height = h;
                    c.getContext("2d")!.putImageData(img, 0, 0);
                    c.title = `ui ${archive}`;
                    sheet.appendChild(c);
                }
            }
            if (k % 100 === 0) { status.textContent = `ui: ${k} of ${ids.length} groups, sent ${sent}, failed ${failed}`; await new Promise((r) => setTimeout(r, 0)); }
        }
        await send("ui/index.json", new Blob([JSON.stringify(index)], { type: "application/json" }));
    }

    if (what.includes("ifaces")) {
        // the interfaces the page lays out: the fixed-mode frame, the side panel tabs, the bank
        const ids = (params.get("ifaces") || "548,149,320,387,271,192,274,762,763,551,550").split(",").map(Number);
        const ifaceIndex = cacheSystem.getIndex(IndexType.DAT2.interfaces);
        const all: Record<string, unknown> = {};
        for (const id of ids) all[id] = decodeInterface(ifaceIndex, id);
        await send("ui/interfaces.json", new Blob([JSON.stringify(all)], { type: "application/json" }));
        status.textContent = `interfaces: ${ids.length} exported`;
    }
    await Promise.all(queue);
    status.textContent = `done: sent ${sent}, failed ${failed}`;
    document.title = "export done";
}
