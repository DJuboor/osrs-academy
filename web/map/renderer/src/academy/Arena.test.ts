import { openYaw, ringStep } from "./Arena";

test("a walled room's replay starts with its camera over the room's own floor", () => {
    // a room of 20 by 12 whose fighter stands in its south-west corner: the camera goes north of them
    const frames = [{ e: [{ x: 1, y: 1 }], n: [{ x: 0, y: 0 }, { x: 19, y: 11 }] }];
    expect(openYaw("graardor", frames, 0, 6)).toBe(1024);
    expect(openYaw("jad", frames, 0, 6)).toBeUndefined();
});

test("a Bench duel is drawn in the Duel Arena's ring only where it fits between the walls", () => {
    const bout = (wide: number, deep: number) => [{ x: 3430, y: 3130 }, { x: 3430 + wide - 1, y: 3130 + deep - 1 }];
    expect(ringStep(bout(24, 15))).toEqual([3333 - 3430, 3244 - 3130]);
    expect(ringStep(bout(25, 4))).toBeUndefined();
    expect(ringStep(bout(8, 16))).toBeUndefined();
});
