import { openYaw } from "./Arena";

test("a walled room's replay starts with its camera over the room's own floor", () => {
    // a room of 20 by 12 whose fighter stands in its south-west corner: the camera goes north of them
    const frames = [{ e: [{ x: 1, y: 1 }], n: [{ x: 0, y: 0 }, { x: 19, y: 11 }] }];
    expect(openYaw("graardor", frames, 0, 6)).toBe(1024);
    expect(openYaw("jad", frames, 0, 6)).toBeUndefined();
});
