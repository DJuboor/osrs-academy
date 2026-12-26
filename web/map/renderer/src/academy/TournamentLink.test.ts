import { tournamentQueue } from "./ReplayPanels";

jest.mock("./Replay", () => ({})); // its renderer needs WebGL

test("A tournament's link without a world plays every round from the world that kept it", async () => {
    const bracket = { id: "t1", seats: 2, rounds: [[{ id: "n1", title: "a beat b", decided: true, at: 1 }]] };
    const fetched = jest.fn(async (_url: string) => ({ ok: true, json: async () => ({ items: [], bracket, world: 5 }) }));
    global.fetch = fetched as any;
    const queue = await tournamentQueue(0, "t1");
    expect(fetched.mock.calls[0][0]).not.toContain("world=");
    expect([queue?.world, queue?.items.map((r) => r.id)]).toEqual([5, ["n1"]]);
});
