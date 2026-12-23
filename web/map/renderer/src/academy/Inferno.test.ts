// The Inferno's falls in a replay (Inferno.ts): the prison's walls and the supports, each scenery until its fall is drawn.
import { falls, LEAD, standing, walls } from "./Inferno";

test("a support gone from the record falls where it stood, as it last looked, and is no scenery from just before", () => {
    const [a, b, worn] = [[63400, 2257, 5349, 0], [63400, 2274, 5351, 0], [63402, 2257, 5349, 0]];
    const frames = Array.from({ length: 12 }, () => ({}) as { r?: number[][] });
    frames[0].r = [a, b];
    frames[4].r = [worn, b];
    frames[8].r = [b];
    const all = falls(frames, -1);
    expect(all).toEqual([{ spot: 2512, x: 2258, y: 5350, level: 0, yaw: 0, at: 8 }]);
    expect(standing([worn, b], all, 8 - LEAD - 1)).toEqual([worn, b]);
    expect(standing([worn, b], all, 8 - LEAD)).toEqual([b]);
    expect(walls(11, -1)).toEqual([]);
});

test("Zuk's prison walls fall the tick after his fight starts, to their rubble", () => {
    const all = falls(Array.from({ length: 20 }, () => ({})), 10);
    expect(all.map((f) => [f.spot, f.at])).toEqual([[2508, 11], [2509, 11]]);
    expect(walls(11 - LEAD - 1, 10)).toEqual([]);
    expect(walls(11 - LEAD, 10)).toEqual([[2273, 5364, 0, 63408, 63406], [2268, 5364, 0, 63409, 63407]]);
});
