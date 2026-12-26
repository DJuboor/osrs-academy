import { keepPlace, keptPlace } from "./Lost";

test("a page that lost its graphics comes back to its replay once, and not again and again", () => {
    sessionStorage.clear();
    const at = { id: "r1", world: 6, tick: 40, playing: true };
    expect(keepPlace(at, 1_000_000)).toBe(true);
    expect(keptPlace("r1")).toEqual(at);
    expect(keptPlace("r1")).toBeUndefined(); // the visitor's own reload starts it from its beginning
    expect(keepPlace(at, 1_030_000)).toBe(false); // lost again half a minute later
    expect(keepPlace(at, 1_061_000)).toBe(true);
    expect(keptPlace("r2")).toBeUndefined(); // another replay's address
});
