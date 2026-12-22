type Tile = { x: number; y: number };

/** The Bench tasks fought in the open, or whose instance is all there is about it: the world is drawn round these. */
const OPEN = new Set(["duel-kits", "duel-byok", "wilderness", "stealing-creation"]);
/** The map squares a Bench run's arena is of, those its fighters and monsters stand on: its template lies beside
 *  unrelated places on the map. Undefined where the world about it is drawn. */
export function arenaOf(d: { kind?: string; task?: string }, frames: { e: (Tile | null)[]; n?: Tile[] }[]): Set<number> | undefined {
    if (d.kind !== "bench" || !d.task || OPEN.has(d.task)) return undefined;
    const squares = new Set<number>();
    for (const f of frames) for (const e of [...f.e, ...(f.n ?? [])]) if (e) squares.add(((e.x >> 6) << 8) | (e.y >> 6));
    return squares.size ? squares : undefined;
}
