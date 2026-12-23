// What falls in the Inferno's arena, which a replay of an instance keeps no scenery change of: TzKal-Zuk's prison walls as
// his fight starts (content/minigame/inferno Zuk.fall) and the rocky supports (InfernoRun.collapse). The game animates the
// loc it has; the viewer builds scenery a square at a time, so each fall is drawn as its spot animation (server/tools/cache
// Inferno.kt, 2508-2513), standing from [LEAD] ticks before, while the square is built again without the loc.

/** Ticks a square is given to be built again before the fall it is for. */
export const LEAD = 3;

/** One fall: the spot animation, its middle (tiles), its loc's turn as an entity's angle, the tick it starts on. */
export type Fall = { spot: number; x: number; y: number; level: number; yaw: number; at: number };

/** The prison's east wall and west: standing, fallen, its tile, its spot animation and middle (2 tiles by 5). */
const WALLS = [
    { stands: 63408, fallen: 63406, at: [2273, 5364, 0], spot: 2508 },
    { stands: 63409, fallen: 63407, at: [2268, 5364, 0], spot: 2509 },
];
/** A rocky support's loc at its fullest, and its fall's spot animation; each of its four looks is one on. */
const SUPPORT = { loc: 63400, spot: 2510 };

type Held = { r?: number[][] | null };
const same = (a: number[], b: number[]) => a[1] === b[1] && a[2] === b[2];

/** Every fall of a run's [frames], Zuk's fight starting at [zukFrom] (-1 none). */
export function falls(frames: Held[], zukFrom: number): Fall[] {
    const out: Fall[] = [];
    // the game swaps each wall for its falling loc, then animates it a tick on
    if (zukFrom >= 0)
        for (const w of WALLS)
            out.push({ spot: w.spot, x: w.at[0] + 0.5, y: w.at[1] + 2, level: w.at[2], yaw: 1536, at: zukFrom + 1 });
    let was: number[][] = [];
    frames.forEach((f, at) => {
        if (!f.r) return;
        for (const s of was)
            if (!f.r.some((o) => same(o, s)))
                out.push({ spot: SUPPORT.spot + s[0] - SUPPORT.loc, x: s[1] + 1, y: s[2] + 1, level: s[3], yaw: 0, at });
        was = f.r;
    });
    return out;
}

/** The walls' scenery at tick [i], each [x, y, level, loc, loc or -1] (AcademyScenery.swap); none before it changes. */
export function walls(i: number, zukFrom: number): number[][] {
    if (zukFrom < 0 || i < zukFrom + 1 - LEAD) return [];
    return WALLS.map((w) => [...w.at, w.stands, w.fallen]);
}

/** Those of [supports] still scenery at tick [i]: one about to fall is its fall's by then. */
export function standing(supports: number[][], all: Fall[], i: number): number[][] {
    return supports.filter((s) => !all.some((f) => f.x === s[1] + 1 && f.y === s[2] + 1 && i >= f.at - LEAD && i < f.at));
}
