import { onFloor, onSceneTap, openPassages, throughFloor } from "./ReplayView";

test("a hidden intermediate floor leaves the flags and field alone", () => {
    const mask = throughFloor(3) ^ (1 << 1);
    expect([0, 1, 2, 3].map(z => onFloor(mask, z))).toEqual([true, false, true, true]);
    expect(throughFloor(0)).toBe(1);
});

test("gate and side door changes affect only the correct passages", () => {
    expect(openPassages(0)).toEqual([]);
    expect(openPassages(4)).toEqual([[2415, 3073, 0, 4465, -1]]);
    expect(openPassages(8)).toEqual([[2385, 3134, 0, 4467, -1]]);
    expect([...new Set(openPassages(1).map(s => s[0]))]).toEqual([2426, 2427]);
    expect([...new Set(openPassages(2).map(s => s[0]))]).toEqual([2373, 2372]);
});

test("click releases the follow camera, orbit, pinch and cancel do not", () => {
    const canvas = document.createElement("canvas");
    const release = jest.fn();
    const stop = onSceneTap(canvas, release);
    const hit = (type: string, x = 0, primary = true) =>
        canvas.dispatchEvent(Object.assign(new MouseEvent("pointer" + type, { clientX: x }), { isPrimary: primary, pointerId: primary ? 1 : 2 }));
    hit("down"); hit("move", 20); hit("up");
    hit("down"); hit("down", 0, false); hit("up");
    hit("down"); hit("cancel"); hit("up");
    expect(release).not.toHaveBeenCalled();
    hit("down"); hit("up", 2);
    expect(release).toHaveBeenCalledTimes(1);
    stop();
    hit("down"); hit("up");
    expect(release).toHaveBeenCalledTimes(1);
});
