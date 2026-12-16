// academy: whom a replay's held camera turns side-on to with a lone seat (Replay.fight), kept apart from the renderer so
// its tests run without one.

/** A name as the replays compare them: lower case, spaces as underscores. */
export const key = (s: string | null | undefined) =>
    String(s ?? "")
        .toLowerCase()
        .replace(/ /g, "_");

/** Of the NPCs [near] a lone seat (in the order drawn), the one the camera turns side-on to: the one it fights (its
 *  target's name; of several so named, the one held), else the one held while it is still near (a target dropped for a
 *  tick between attacks, or a wave's last kill), else the first near it. */
export function sideOnPartner(
    target: string | null | undefined,
    near: { n: string; name?: string }[],
    held?: string,
): string | undefined {
    const fought = target ? near.filter((c) => key(c.name) === key(target)) : [];
    const from = fought.length ? fought : near;
    if (held && from.some((c) => c.n === held)) return held;
    return fought.length ? fought[fought.length - 1].n : near[0]?.n;
}
