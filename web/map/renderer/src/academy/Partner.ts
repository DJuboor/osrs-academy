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

/** The Kalphite King's three stances (KalphiteKing.STANCES), and his middle tile from his south-west one (a 5x5's). */
const KING = [8800, 8801, 8802];
const KING_MIDDLE = 2;

/** Whom the Kalphite King faces while he fights no one by name, by his own rule (KalphiteKing.Lair.target): the player
 *  nearest to his middle, of the living; nobody once he is down. No other NPC turns by a rule of its own here. */
export function kingFaces(
    e: { id?: number; x: number; y: number; z: number; hp?: number },
    all: { n: string; id?: number; x: number; y: number; z: number; hp?: number }[],
): string | undefined {
    if (e.id == null || !KING.includes(e.id) || (e.hp ?? 1) <= 0) return undefined;
    const far = (p: { x: number; y: number }) => Math.hypot(p.x - (e.x + KING_MIDDLE), p.y - (e.y + KING_MIDDLE));
    const seats = all.filter((p) => p.id == null && p.z === e.z && (p.hp ?? 1) > 0);
    return seats.length ? seats.reduce((a, p) => (far(p) < far(a) ? p : a)).n : undefined;
}
