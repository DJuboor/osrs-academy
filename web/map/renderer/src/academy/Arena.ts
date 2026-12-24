type Tile = { x: number; y: number };

/** The Bench tasks fought in the open: the world is drawn round these. */
const OPEN = new Set(["duel-kits", "duel-byok", "wilderness"]);
/** The map squares a Bench run's arena is of, those its fighters and monsters stand on: its template lies beside
 *  unrelated places on the map. Undefined where the world about it is drawn. */
export function arenaOf(d: { kind?: string; task?: string; chunks?: number[][] | null }, frames: { e: (Tile | null)[]; n?: Tile[] }[]): Set<number> | undefined {
    if (d.kind !== "bench" || !d.task || OPEN.has(d.task)) return undefined;
    const squares = new Set<number>();
    for (const f of frames) for (const e of [...f.e, ...(f.n ?? [])]) if (e) squares.add(((e.x >> 6) << 8) | (e.y >> 6));
    // Stealing Creation's whole field, also where nobody walks
    if (d.task === "stealing-creation") for (const [x, y] of d.chunks ?? []) squares.add(((x >> 6) << 8) | (y >> 6));
    return squares.size ? squares : undefined;
}

/** God Wars rooms: cliffs all round, which stand between the fight and a camera outside them. */
const WALLED = new Set(["graardor", "zilyana"]);
/** The turn (0 to 2047, by eighths) a walled room's replay starts on: the one whose camera, [reach] tiles off the fighter
 *  it follows, is over ground the fight walks on for the most ticks. Undefined for another task. */
export function openYaw(task: string | undefined, frames: { e: (Tile | null)[]; n?: Tile[] }[], seat: number, reach: number): number | undefined {
    if (!task || !WALLED.has(task)) return undefined;
    const all = frames.flatMap((f) => [...f.e, ...(f.n ?? [])]).filter((t): t is Tile => !!t);
    const at = frames.map((f) => f.e[seat]).filter((t): t is Tile => !!t);
    const side = (k: "x" | "y") => all.reduce(([a, b], t) => [Math.min(a, t[k]), Math.max(b, t[k])], [Infinity, -Infinity]);
    const [x0, x1] = side("x"), [y0, y1] = side("y");
    let best = 0, most = -1;
    for (let yaw = 0; yaw < 2048; yaw += 256) {
        const a = ((yaw - 1024) * Math.PI) / 1024, dx = Math.sin(a) * reach, dy = Math.cos(a) * reach; // placeOrbit
        const n = at.filter((t) => t.x + dx >= x0 && t.x + dx <= x1 && t.y + dy >= y0 && t.y + dy <= y1).length;
        if (n > most) [best, most] = [yaw, n];
    }
    return best;
}
