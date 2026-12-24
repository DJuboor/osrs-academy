import { dealer, followZoom, emptyRooms, clayPiece, withFalls, onFloor, onSceneTap, openPassages, throughFloor, used } from "./ReplayView";

test("each castle selection keeps every supporting floor", () => {
    expect([0, 1, 2, 3].map(throughFloor)).toEqual([1, 3, 7, 15]);
    for (let top = 0; top < 4; top++)
        for (let z = 0; z < 4; z++) expect(onFloor(throughFloor(top), z)).toBe(z <= top);
});

test("clay hover reads the template coordinates, including fragments and blank ground", () => {
    expect(clayPiece(1936, 5720)).toBe("Rock · Tier 5");
    expect(clayPiece(1960, 5696)).toBe("Tree · Tier 2");
    expect(clayPiece(1968, 5696)).toBe("Clay fragments · Tier 1");
    expect(clayPiece(1928, 5720)).toBeUndefined();
});

test("a death plays once, expires even in a retained slot, and yields to a respawn", () => {
    const dead = { n: "#1", id: 8800, hp: 0, anim: 11419 };
    const alive = {...dead, hp: 100, anim: 11405};
    const fall = {n: [dead]};
    const frames = withFalls([fall, {}, {}, {}, {}, fall, fall, fall, fall, fall, {n:[alive]}]);
    expect(frames.map(z => z.length)).toEqual([1,1,1,1,0,1,1,1,1,0,1]);
    expect(frames[1][0].anim).toBeUndefined();
    expect(frames[10][0]).toEqual(alive);
    expect(withFalls([fall, {n:[alive]}])[1]).toEqual([alive]);
    expect(dead.anim).toBe(11419);
});

test("gate and side door changes affect only the correct passages", () => {
    expect(openPassages(1)).toContainEqual([2426, 3088, 0, 4423, 4425, 0]);
    expect(openPassages(2)).toContainEqual([2373, 3119, 0, 4428, 4430, 2]);
    expect(openPassages(0)).toEqual([]);
    expect(openPassages(4)).toEqual([[2415, 3073, 0, 4465, 4466, -1]]);
    expect(openPassages(8)).toEqual([[2385, 3134, 0, 4467, 4468, -1]]);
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

test("both Jal-Zeks roll only on death in legacy recordings", () => {
    for (const id of [9008, 9012]) {
        const block = {n: "zek", id, hp: 93, anim: 11954};
        const frames = withFalls([{n: [block]}, {n: [{...block, hp: 0}]}]);
        expect(frames[0][0].anim).toBeUndefined();
        expect(frames[1][0].anim).toBe(11954);
        expect(block.anim).toBe(11954);
    }
});

test("only skip long empty rooms, retaining deaths, a stray shot, a returning fighter and the final frame", () => {
    const frames = Array.from({length: 40}, (_, t) => ({e: t === 20 ? [{}] : [], p: t === 8 ? [{}] : null}));
    const visible = frames.map((_, t) => t < 4 ? [{}] : []);
    const skips = emptyRooms(frames, visible);
    expect(skips.has(2)).toBe(false);
    expect(skips.has(5)).toBe(false);
    expect(skips.has(8)).toBe(false);
    expect(skips.get(9)).toBe(20);
    expect(skips.get(14)).toBe(20);
    expect(skips.has(20)).toBe(false);
    expect(skips.get(21)).toBe(39);
    expect(skips.has(39)).toBe(false);
});

test("legacy marauder casts use the caster sequence without changing the recorded entity", () => {
    const caster = {n: "#10", id: 8803, hp: 25, anim: 11427};
    const guard = {...caster, n: "#11", id: 8804};
    const result = withFalls([{n: [caster, guard]}]);
    expect(result[0].map(e => e.anim)).toEqual([11439, 11427]);
    expect(caster.anim).toBe(11427);
});

test("a pinch scales a followed player's camera from close in to the whole room", () => {
    const tiles = (zoom: number) => (zoom + 3 * 300) / 128;
    const pinch = (span: number) => Math.log(1 / span) * 670; // InputManager's wheel for fingers spread to [span] times
    expect(tiles(followZoom(600, -300, pinch(0.5)))).toBeCloseTo(tiles(600) * 2, 0);
    expect(tiles(followZoom(600, -300, pinch(20)))).toBeCloseTo(4);
    expect(tiles(followZoom(600, -300, pinch(0.05)))).toBeCloseTo(100);
});

test("a nibbler struck at a support is the fighter's hit, not the support's", () => {
    const [ada, support] = [{ n: "Ada", target: "#3" }, { n: "#1", id: 9018, name: "Rocky support" }];
    const nibbler = { n: "#2", id: 9005, name: "Jal-Nib", target: "#1" };
    expect(dealer(nibbler, [ada, support, nibbler])).toBe(ada);
    expect(dealer(support, [ada, support, nibbler])).toBe(nibbler);
});

test("a set put on in the tick of a shark is not eaten with it", () => {
    const [shark, plate] = [{ slot: 1, id: 385, name: "Shark" }, { slot: 2, id: 11724, name: "Bandos chestplate" }];
    const robe = { slot: 2, id: 6916, name: "Infinity top" };
    expect(used({ inventory: [shark, plate], equipment: { body: robe } }, { inventory: [robe], equipment: { body: plate } })).toEqual([shark]);
});
