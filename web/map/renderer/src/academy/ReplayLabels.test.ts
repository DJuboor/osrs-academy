import { duelLabels, kitLabel } from "./ReplayLabels";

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
