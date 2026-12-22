import { Mover } from "./Motion";

test("a fighter that shoots every other tick as it runs keeps to the recording's tiles", () => {
    // a crossbow's shot: longer than the two ticks between shots, and it holds the feet
    const shot = { frameIds: [1, 2], frameLengths: [40, 40], frameStep: -1, maxLoops: 1, forcedPriority: 6, precedenceAnimating: 0, priority: 0, replyMode: 1 };
    const bas = new Proxy({}, { get: () => -1 }); // no sequence and no acceleration of its own
    const m = new Mover({ seq: () => shot, spotSeq: () => -1 } as any, bas as any, 1, 32, true);
    m.teleport(10, 10, false);
    let loop = 0, x = 10, behind = 0;
    for (let tick = 0; tick < 20; tick++) {
        if (tick % 2) m.animate(4230, 0);
        else {
            m.move(++x, 10, 2);
            m.move(++x, 10, 2);
        }
        for (let c = 0; c < 30; c++) m.cycle(loop++);
        behind = Math.max(behind, x - m.x);
    }
    expect(behind).toBeLessThanOrEqual(2);
});
