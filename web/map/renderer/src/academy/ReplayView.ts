import { key } from "./Partner";

/** Bits 0..3 mirror the map's four model planes. An explicit selection survives camera changes. */
export function throughFloor(top: number): number {
    return (1 << (top + 1)) - 1;
}

export function onFloor(mask: number, level: number): boolean {
    return (mask & (1 << level)) !== 0;
}

// A closed leaf's cache model blocks the doorway. Swing it onto the adjacent tile while open.
// The two main gates use different pairs of IDs. Lookup includes the tile to leave all other gates alone.
export function openPassages(doors: number): number[][] {
    const swap: number[][] = [];
    for (const [bit, x, y] of [[0, 2426, 3088], [0, 2427, 3088], [1, 2373, 3119], [1, 2372, 3119]]) {
        if (doors & (1 << bit)) for (const id of [4423, 4424, 4427, 4428]) swap.push([x, y, 0, id, id + 2, x === 2426 || x === 2372 ? 0 : 2]);
    }
    if (doors & 4) swap.push([2415, 3073, 0, 4465, 4466, -1]);
    if (doors & 8) swap.push([2385, 3134, 0, 4467, 4468, -1]);
    return swap;
}

/** Release on a primary click or tap. Orbit drags, pinch gestures and cancelled presses keep the camera attached. */
export function onSceneTap(canvas: HTMLCanvasElement, release: (e: PointerEvent) => void): () => void {
    let start: PointerEvent | undefined;
    const down = (e: PointerEvent) => { start = e.isPrimary && e.button === 0 ? e : undefined; };
    const cancel = () => { start = undefined; };
    const move = (e: PointerEvent) => {
        if (start && Math.hypot(e.clientX - start.clientX, e.clientY - start.clientY) > 6) cancel();
    };
    const up = (e: PointerEvent) => {
        move(e);
        if (start && e.pointerId === start.pointerId && e.timeStamp - start.timeStamp <= 600) release(e);
        cancel();
    };
    canvas.addEventListener("pointerdown", down);
    canvas.addEventListener("pointermove", move);
    canvas.addEventListener("pointerup", up);
    canvas.addEventListener("pointercancel", cancel);
    return () => {
        canvas.removeEventListener("pointerdown", down);
        canvas.removeEventListener("pointermove", move);
        canvas.removeEventListener("pointerup", up);
        canvas.removeEventListener("pointercancel", cancel);
    };
}

/** StealingCreationLayout's 8-tile template grid. Rotation changes orientation, never class. */
export function clayPiece(x: number, y: number): string | undefined {
    const col = (x - 1920) / 8, row = (y - 5696) / 8;
    if (col >= 2 && col <= 5 && row >= 0 && row <= 3)
        return ["Tree", "Swarm", "Fishing pool", "Rock"][row] + " · Tier " + (7 - col);
    return new Map([[0, "Base · Deposit and supply tables"], [2, "Creation kiln"], [3, "Fog"],
        [4, "Rift"], [10, "Altar"], [12, "Wall"], [20, "Boulder"], [48, "Clay fragments · Tier 1"]]).get(col * 8 + row);
}

/** A recording can drop a dying NPC immediately or retain a zero-HP slot until the next wave.
 *  Keep the fall in the visual tracks alone and cancel it as soon as the slot is reused. */
export function withFalls<T extends {n: string; id?: number; hp?: number; anim?: number; hits?: unknown}>(
    frames: {n?: T[] | null}[],
): T[][] {
    const falling = new Map<string, {first: number; npc: T}>();
    return frames.map((f, i) => {
        const out: T[] = [];
        for (const e of f.n ?? []) {
            const death = falling.get(e.n);
            if (e.hp !== 0 || e.id !== death?.npc.id) falling.delete(e.n);
            if (e.hp !== 0) {
                // Older Jal-Zek recordings used the death sequence for blocks. Its rig has no block.
                const falseFall = (e.id === 9008 || e.id === 9012) && e.anim === 11954 && (e.hp ?? 0) > 0;
                // Legacy tapes showed the melee guardian's bite for an exiled marauder casting from a distance.
                const cast = e.id === 8803 && e.anim === 11427;
                out.push(falseFall ? {...e, anim: undefined} : cast ? {...e, anim: 11439} : e);
            } else if (!falling.has(e.n)) falling.set(e.n, {first: i, npc: e});
        }
        for (const [n, {first, npc}] of falling) {
            if (i - first < 4) out.push(i === first ? npc : {...npc, anim: undefined, hits: undefined});
            else if (!f.n?.some(e => e.n === n)) falling.delete(n);
        }
        return out;
    });
}

/** Only skip sustained, fully empty stretches. Preserve visual deaths, projectiles and the final tick.
 *  Index by the next frame so Play also works from a direct link inside a walk back. */
export function emptyRooms(frames: {e: unknown[]; p?: unknown[] | null}[], visible: unknown[][]): Map<number, number> {
    const skips = new Map<number, number>();
    let start = 0;
    for (let i = 0; i < frames.length; i++) {
        if (i + 1 < frames.length && !frames[i].e.some(Boolean) && !visible[i]?.length && !frames[i].p?.length) continue;
        if (i - start >= 8) for (let j = start; j < i; j++) skips.set(j, i);
        start = i + 1;
    }
    return skips;
}

/** A followed player's camera zoom (Camera.ZOOM) after the wheel or a pinch: its distance, zoom less three times the pitch
 *  in fine units, scaled and kept from 4 tiles to 100 (an arena whole on a phone held upright). */
export function followZoom(zoom: number, pitch: number, wheel: number): number {
    return Math.min(Math.max((zoom - 3 * pitch) * Math.exp(wheel * 0.0015), 4 * 128), 100 * 128) + 3 * pitch;
}

/** The rocky support's NPC, scenery that is struck and strikes nobody. */
const SUPPORT = 9018;

interface Fighting { n: string; id?: number; name?: string; target?: string | null }

/** Who hit [e], of a tick's [all]: one fighting them, else the one they fight, else the only other (of two, or the one
 *  fighter of a cave, whose barrage strikes round its target). */
export function dealer<T extends Fighting>(e: T, all: T[]): T | undefined {
    const others = all.filter((o) => o !== e && o.id !== SUPPORT);
    const at = (o: T, v: T) => key(o.target) === key(v.n) || (!!v.name && key(o.target) === key(v.name));
    const fighters = others.filter((o) => o.id == null);
    return (
        others.find((o) => at(o, e)) ??
        others.find((o) => at(e, o)) ??
        (all.length === 2 ? others[0] : e.id != null && fighters.length === 1 && all.some((o) => o.id === SUPPORT) ? fighters[0] : undefined)
    );
}

interface Pack { inventory?: { slot?: number; id: number; name: string }[]; equipment?: Record<string, { id: number } | null> }

/** What left the pack in a tick, of a kit [was] and [now]: eaten or drunk, not what was put on. */
export function used(was: Pack, now: Pack) {
    const worn = new Set(Object.values(now.equipment ?? {}).map((x) => x?.id));
    return (was.inventory ?? []).filter((x) => !worn.has(x.id) && !(now.inventory ?? []).some((y) => y.slot === x.slot && y.id === x.id));
}
