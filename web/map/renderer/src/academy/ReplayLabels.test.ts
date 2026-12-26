import { releases, shortName } from "./Replay";
import { duelLabels, kitLabel } from "./ReplayLabels";

jest.mock("../mapviewer/webgl/WebGLMapViewerRenderer", () => ({ WebGLMapViewerRenderer: class {} })); // it needs WebGL
jest.mock("./Players", () => ({ Players: class {} }));

const match = {
    id: "duel",
    frames: [],
    a: "fighter_a",
    b: "fighter_b",
    winner: "fighter_a",
    league: { source: "tournament", a: "Runner-up", b: "Champion", winner: "Champion" },
};

test("The winner maps the public entrants to characters even with reversed seat order", () => {
    expect(duelLabels(match)).toEqual({ fighter_a: "Champion", fighter_b: "Runner-up" });
    expect(duelLabels({ ...match, winner: "fighter_b" })).toEqual({ fighter_a: "Runner-up", fighter_b: "Champion" });
});

test("Unresolved fights and team recordings keep their own labels", () => {
    expect(duelLabels({ ...match, winner: null })).toBeUndefined();
    expect(duelLabels({ ...match, league: { ...match.league, source: "bench" } })).toBeUndefined();
});

test("Replay headers and brackets agree on presets and BYOK budgets", () => {
    expect(kitLabel("duel-kits", "nh")).toBe("Fixed · NH");
    expect(kitLabel("duel-kits", "Pure kits")).toBe("Fixed · Pure");
    expect(kitLabel("duel-byok/1m", "byok")).toBe("BYOK · <1M");
    expect(kitLabel("duel-byok/max", "Max")).toBe("BYOK · Max");
});

test("A released checkpoint is named by its version, each fighter of its team by its number too", async () => {
    global.fetch = jest.fn().mockResolvedValue({ ok: true, json: async () => ({ "r39-v22-s1/u00168": "1.13.0" }) });
    await releases();
    expect(shortName("r39-v22-s1-u00168")).toBe("RL v1.13.0");
    expect(shortName("r39-v22-s1-u00168 3")).toBe("RL v1.13.0 #3");
    expect(shortName("r39-v7-s1/u00150")).toBe("RL (r39-v7-s1/u00150)");
});
