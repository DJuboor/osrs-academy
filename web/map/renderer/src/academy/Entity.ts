// academy: what the live map and the replays share: an entity as the server's feeds carry it, and whether this is a phone.
import { checkMobile, isIos, isTouchDevice } from "../util/DeviceUtil";
import { Look } from "./Players";

/** An entity on a tick as the server's feeds carry it (the live map's also: whom ([face]) or which tile ([faceAt]) it
 *  faces, its overhead prayer ([head]) and skull, and a player's [combat] and [kind] when its row changes). */
export type Entity = { n: string; x: number; y: number; z: number; dir?: string; anim?: number; hp?: number; maxHp?: number; chat?: string; look?: Look; id?: number; name?: string; target?: string | null; hits?: { damage: number; type: number }[]; gfx?: number; gfxH?: number; gfxD?: number; face?: string | null; faceAt?: [number, number]; head?: number | null; skull?: number | null; combat?: number; kind?: string };

/** A phone or tablet (rs-world's checks): a phone's browser ends a tab that holds too much, and a 530 map square holds up
 *  to 10 MB of geometry, so it sees a shorter way and drops a square as soon as no view loads it. It runs one worker: each
 *  holds the cache's definitions and builds a square in 100-200 MB of heap, and a second loaded the same squares no
 *  sooner on a phone's view of three or four. */
export const PHONE = isTouchDevice || isIos || checkMobile();
