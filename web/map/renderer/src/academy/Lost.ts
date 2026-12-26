// academy: the map when the browser takes its graphics away (a phone's, from a page in the background; any browser's when
// the graphics card runs short). All it draws with is gone then and the 3D view stays blank, so the page is opened again
// where it was: a replay at its tick with the list it was picked from, the live map at its place by the address.
import type { Queue } from "./ReplayPanels";

const KEY = "map-lost";
/** Lost again this soon after it was opened again, it is left to the visitor: a page that keeps losing them would open
 *  without end. */
const AGAIN_MS = 60_000;

/** The replay to come back to, and the tick it showed. */
export type Kept = { id: string; world: number; queue?: Queue; tick: number; playing: boolean };

/** Keeps [replay] for the page about to be opened again; false where it was only just opened again for this, and the
 *  visitor is to do it. */
export function keepPlace(replay: Kept | undefined, now = Date.now()): boolean {
    try {
        const last = JSON.parse(sessionStorage.getItem(KEY) ?? "{}").at ?? 0;
        const again = now - last < AGAIN_MS;
        sessionStorage.setItem(KEY, JSON.stringify({ at: again ? last : now, replay }));
        return !again;
    } catch {
        return false; // no storage, so no telling how often
    }
}

/** The replay [keepPlace] kept, once, if it is the one the address names. */
export function keptPlace(id: string | null): Kept | undefined {
    try {
        const { at, replay } = JSON.parse(sessionStorage.getItem(KEY) ?? "{}");
        if (!replay) return undefined;
        sessionStorage.setItem(KEY, JSON.stringify({ at }));
        return replay.id === id ? replay : undefined;
    } catch {
        return undefined;
    }
}
