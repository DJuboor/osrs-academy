// A Bench Zuk run's first four Inferno waves, as the world recorded them (testdata/zuk-waves.json, trimmed): the
// replay's room and camera hold steady from wave to wave.
import { getMapSquareId } from "../rs/map/MapFileIndex";
import { MapManager, MapSquare } from "../mapviewer/MapManager";
import { arenaOf } from "./Arena";
import { key, sideOnPartner } from "./Partner";
import run from "./testdata/zuk-waves.json";

type Npc = { n: string; id?: number; name?: string; x: number; y: number; z: number };
const frames = run.frames as { e: { n: string; x: number; y: number; z: number; target?: string }[]; n: Npc[]; r?: number[][] }[];

/** The NPCs near the seat as the camera takes them: within 8 tiles of it or of one already near. */
function near(f: (typeof frames)[number]): Npc[] {
    const seat = f.e[0];
    const pts = [[seat.x, seat.y]];
    const out: Npc[] = [];
    for (const c of f.n) {
        if (c.id == null || c.z !== seat.z) continue;
        if (pts.some(([x, y]) => Math.max(Math.abs(x - c.x), Math.abs(y - c.y)) <= 8)) {
            pts.push([c.x, c.y]);
            out.push(c);
        }
    }
    return out;
}

test("the camera keeps the NPC its seat fights while the seat's target drops between attacks", () => {
    let held: string | undefined;
    const turns: string[] = [];
    frames.forEach((f, i) => {
        const by = near(f);
        const next = sideOnPartner(f.e[0].target, by, held);
        const was = by.find((c) => c.n === held);
        // a turn to another is the one held gone, or the seat attacking another by name
        if (was && next !== held && (!f.e[0].target || key(f.e[0].target) === key(was.name)))
            turns.push(`tick ${i}: ${was.name} to ${by.find((c) => c.n === next)?.name}`);
        held = next;
    });
    expect(turns).toEqual([]);
});

test("a rocky support worn down builds the arena's square again without taking it away meanwhile", () => {
    const loads: string[] = [];
    const m = new MapManager<MapSquare>(4, (x, y) => loads.push(`${x},${y}`));
    let deleted = 0;
    const square = (): MapSquare => ({ mapX: 35, mapY: 83, canRender: () => true, delete: () => deleted++ });
    m.addMap(35, 83, square());
    // the camera over the arena's square, its reach that square alone
    const camera: any = { getPosX: () => 2272, getPosZ: () => 5344, updatedPosition: false, frustum: { intersectsBox: () => true } };
    let shown: number[][] | undefined;
    let builds = 0;
    for (const f of frames) {
        if (!f.r) continue;
        const touched = [...(shown ?? []), ...f.r].map(([, x, y]) => getMapSquareId(x >> 6, y >> 6));
        const first = !shown;
        shown = f.r;
        if (first) continue; // the first tick's supports are those the arena was built with
        m.academyRebuild(new Set(touched));
        // the arena stays drawn while its new build is asked for, and goes only as that build lands in its place
        expect(m.getMap(35, 83)).toBeDefined();
        loads.length = 0;
        m.update(camera, 0, 16, 1);
        expect(loads).toEqual(["35,83"]);
        expect(deleted).toBe(builds);
        m.addMap(35, 83, square());
        builds++;
    }
    expect(builds).toBe(3); // ticks 57, 99 and 115
});

test("a Bench arena is drawn alone, and a fight in the open with the world about it", () => {
    const at = (x: number, y: number) => ({ e: [{ n: "a", x, y, z: 0 }], n: [] });
    const zuk = [at(2271, 5330), at(2275, 5350)] as any;
    expect(arenaOf({ kind: "bench", task: "zuk" }, zuk)).toEqual(new Set([getMapSquareId(35, 83)]));
    expect(arenaOf({ kind: "bench", task: "wilderness" }, zuk)).toBeUndefined();
    expect(arenaOf({ kind: "duel" }, zuk)).toBeUndefined();
    expect(arenaOf({ kind: "bench", task: "stealing-creation", chunks: [[128, 0], [200, 72]] }, [])).toEqual(new Set([getMapSquareId(2, 0), getMapSquareId(3, 1)]));
});
