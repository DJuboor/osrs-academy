import { Replay } from "./Replay";

jest.mock("../mapviewer/webgl/WebGLMapViewerRenderer", () => ({ WebGLMapViewerRenderer: class {} })); // it needs WebGL

test("a replay left before its answer came leaves the scene to the one picked after it", async () => {
    let answer: (r: unknown) => void = () => undefined;
    const asked = global.fetch;
    global.fetch = jest.fn((u: string) =>
        u.startsWith("/api/league/replay?") ? new Promise((r) => (answer = r)) : Promise.resolve({ ok: false, json: async () => ({}) }),
    ) as any;
    const next = new Set([9551]);
    const renderer = {
        canvas: { removeEventListener: jest.fn() },
        mapManager: { academyRoom: undefined as Set<number> | undefined },
        academySetChunks: jest.fn(),
        academySetLocs: jest.fn(),
    };
    const players = { prepare: jest.fn(), set: jest.fn() };
    const left = new Replay({ renderer, camera: {} } as any, players as any, { getContext: () => null } as any, 6, "left");
    const loaded = left.load();
    left.stop();
    renderer.mapManager.academyRoom = next; // the next replay's arena
    const e = { n: "a", x: 3100, y: 3100, z: 0, hp: 99 };
    answer({ ok: true, json: async () => ({ task: "corp", a: "a", kind: "bench", seats: ["a"], chunks: [[3096, 3096, 0, 0, 0, 0, 0]], frames: [{ e: [e] }] }) });
    await loaded;
    global.fetch = asked;
    expect(renderer.academySetChunks).not.toHaveBeenCalled();
    expect(renderer.mapManager.academyRoom).toBe(next);
});
