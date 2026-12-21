import { movement, movementBounds } from "./ReplayHeatmap";
import type { Frame } from "./Replay";

const red = { name: "Red", at: 0, colour: "red", seats: ["a", "b", "c"] };
const blue = { name: "Blue", at: 1, colour: "blue", seats: ["d"] };
const player = (n: string, x: number, y: number, z = 0) => ({ n, x, y, z });
const frames: Frame[] = [
    { t: 0, e: [player("a", 6, 5), player("b", 6, 5), player("c", 7, 6), player("d", 10, 2), player("guest", 250, 300)] },
    { t: 1, e: [player("a", 6, 5), null, player("c", 7, 6, 1), player("d", 10, 9505)] },
    { t: 2, e: [player("a", 2, 1), null, null, null] },
];

it("keeps a shared extent for both sides and separates tunnels and floors", () => {
    const layers = movementBounds(frames, [red, blue], true);
    expect(layers.get(0)).toEqual({ west: 2, east: 10, south: 1, north: 6 });
    expect(layers.get(-1)?.north).toBe(9505);
    expect(layers.get(1)?.north).toBe(6);
    expect(movement(frames, blue, true, -1, 0, 1).players).toBe(1);
});

it("counts stacked players, handles backward seeks and excludes other floors, gaps and opponents", () => {
    expect(movement(frames, red, true, 0, 0, 2)).toMatchObject({ players: 5, peak: 3, cluster: 1 });
    expect(movement(frames, red, true, 0, 0, 0)).toMatchObject({ players: 3, peak: 2, cluster: 3 });
    expect(movement(frames, red, true, 0, 1, 2).cells.size).toBe(2);
    expect(movement(frames, red, true, 1, 2, 2).cluster).toBe(0);
});

it("omits defeated seats in the lobby until the game reports them back in play", () => {
    const game = { down: (name: string, tick: number) => name === "a" && tick === 1 };
    const data = [frames[0], { t: 1, e: [player("a", 100, 120)] }, frames[2]];
    expect(movementBounds(data, [red], false, game).get(0)?.north).toBe(6);
    expect(movement(data, red, false, 0, 0, 1, game)).toMatchObject({ players: 3, cluster: 0 });
    expect(movement(data, red, false, 0, 0, 2, game)).toMatchObject({ players: 4, cluster: 1 });
});
