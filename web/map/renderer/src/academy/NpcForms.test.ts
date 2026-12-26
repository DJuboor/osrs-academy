import { ByteBuffer } from "../rs/io/ByteBuffer";
import { NpcType } from "../rs/config/npctype/NpcType";
import { LiveMap } from "./LiveMap";
import { Replay } from "./Replay";

// the renderers, which only a browser can load
jest.mock("../mapviewer/webgl/WebGLMapViewerRenderer", () => ({ WebGLMapViewerRenderer: class {} }));
jest.mock("./Players", () => ({ Players: class {} }));

/** Types as the cache writes them, and a player whose every state is [state]. */
function world(types: Record<number, number[]>, state: number) {
    const info = { game: "runescape", revision: 530 } as any;
    const loader = {
        load: (id: number) => {
            const type = new NpcType(id, info);
            type.decode(new ByteBuffer(new Int8Array([...(types[id] ?? []), 0])));
            return type;
        },
    } as any;
    return (id: number) => loader.load(id).form({ getVarbit: () => state } as any, loader)?.id;
}

const MODEL = [1, 1, 0, 9]; // one model, 9
const SMITH = [106, 5, 73, 255, 255, 1, 255, 255, 11, 4]; // by varbit 1353: nobody, then 2820
const LORD = [118, 21, 11, 255, 255, 8, 2, 1, 255, 255, 11, 4]; // nobody named at 0, 2820 at 1, else 2050

test("an NPC that goes by a player's progress is the form the client gives that state, or nobody", () => {
    const types = { 2816: SMITH, 664: LORD, 2820: MODEL, 2050: MODEL };
    const fresh = world(types, 0), done = world(types, 1);
    expect(fresh(2820)).toBe(2820);
    expect(fresh(2816)).toBeUndefined();
    expect(done(2816)).toBe(2820);
    expect(fresh(664)).toBe(2050);
    expect(done(664)).toBe(2820);
    // a type this cache has no model for
    expect(fresh(8615)).toBeUndefined();
});

test("the minimap has no dot for an NPC the client shows nobody of", () => {
    const at = { x: 3200, z: 3200 };
    const people = [{ n: "Ada" }, { n: "#1", id: 2820 }, { n: "#2", id: 2816 }].map((e) => [e.n, { e }] as const);
    const scene = {
        ents: new Map(people),
        tracks: new Map(people),
        roster: [],
        players: { form: world({ 2816: SMITH, 2820: MODEL }, 0) },
        lookAt: () => [at.x, at.z],
        where: () => at,
        at: () => [at.x, at.z],
        shows: () => true,
        floorVisible: () => true,
        drawLevel: () => 0,
    } as any;
    const drawn = [[at.x, at.z, "#ffffff"], [at.x, at.z, "#ffff00"]];
    expect(LiveMap.prototype.dots.call(scene, 10)).toEqual(drawn);
    expect(Replay.prototype.dots.call(scene, 10)).toEqual(drawn);
});
