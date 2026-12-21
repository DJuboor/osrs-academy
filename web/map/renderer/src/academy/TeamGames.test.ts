// Recorded Bench replays of the team games (testdata/team-games.json, each trimmed to what its numbers are read from: falls,
// places, kits, the boss's hitpoints): the game window's numbers end on the result each was recorded with, and a replay
// opens on the bot it showcases.
import type { Entity } from "./Entity";
import { Game, TEAM_COLOURS, castlePlace, liveCastle, showcased, sideColours, teamsOf } from "./Game";
import { kingFaces } from "./Partner";
import type { Kit, ReplayBody } from "./Replay";
import data from "./testdata/team-games.json";

type Trimmed = { ticks: number; frames: any[]; seats?: string[]; info?: any[]; labels?: Record<string, string> };
const D = data as unknown as Record<string, Trimmed> & { king: { t: number; king: any; seats: Entity[] }[] };

/** A trimmed replay whole again: each tick everyone as last kept, an animation on its own tick. */
function whole(t: Trimmed, change: Partial<ReplayBody> = {}): { body: ReplayBody; kits: (Kit | null)[][]; seats: string[] } {
    const seats = t.seats ?? t.frames[0].e.map((e: Entity) => e.n);
    const kept = new Map<number, any>(t.frames.map((f) => [f.t, f]));
    const people = new Map<string, Entity>();
    const npcs = new Map<string, Entity>();
    const kits: (Kit | null)[][] = [];
    const frames = Array.from({ length: t.ticks }, (_, i) => {
        const f = kept.get(i) ?? {};
        for (const [n, e] of people) if (e.anim !== undefined) people.set(n, { ...e, anim: undefined });
        for (const e of f.e ?? []) people.set(e.n, { ...people.get(e.n), ...e });
        for (const n of f.gone ?? []) npcs.delete(n);
        for (const e of f.n ?? []) npcs.set(e.n, e);
        kits.push(seats.map((n: string, s: number) => (f.k?.[n] ? { ...kits[i - 1]?.[s], ...f.k[n] } : kits[i - 1]?.[s] ?? null)));
        return { t: i, e: [...people.values()], n: [...npcs.values()], s: f.s, f: f.f };
    });
    return { body: { ...t, frames, ...change } as unknown as ReplayBody, kits, seats };
}

function game(name: string, change: Partial<ReplayBody> = {}): Game {
    const { body, kits, seats } = whole(D[name], change);
    return new Game(body, seats, teamsOf(body, seats), kits);
}

/** A row of the window at a tick, its cells' text. */
const row = (g: Game, i: number, label: string) => g.sheet(i)?.rows.find((r) => r.label === label)?.cells.map((c) => c.text);

// ---- the numbers, each against the replay's recorded result ----

test.each([
    ["clanWars", ["0 / 20", "13 / 20"], ["7", "20"]],
    ["clanWarsHealed", ["0 / 20", "14 / 20"], ["6", "20"]], // one healed as it fell: never shown at no hitpoints
    ["clanWarsMirror", ["0 / 20", "11 / 20"], ["9", "20"]], // one bot on both sides
])("%s: players and kills end on the war's recorded result", (name, players, kills) => {
    const g = game(name);
    const last = D[name].ticks - 1;
    expect(D[name].info![0].kills.map(String)).toEqual(kills);
    expect(D[name].info![0].standing.map((n: number) => `${n} / 20`)).toEqual(players);
    expect(row(g, last, "Players")).toEqual(players);
    expect(row(g, last, "Kills")).toEqual(kills);
    expect(row(g, 0, "Players")).toEqual(["20 / 20", "20 / 20"]);
    expect(row(g, 0, "Kills")).toEqual(["0", "0"]);
});

test("a war whose falls do not come to its recorded result shows neither players nor kills", () => {
    const info = D.clanWars.info!.map((x) => ({ ...x, kills: [8, 20] }));
    expect(game("clanWars", { info }).sheet(100)!.rows).toEqual([]);
});

test("Castle Wars: the score, the clock, the standards and where everyone is", () => {
    const g = game("castleWars");
    const { own_score, their_score } = D.castleWars.info![0];
    expect(row(g, D.castleWars.ticks - 1, "Score")).toEqual([String(own_score), String(their_score)]);
    expect(row(g, 800, "Score")).toEqual(["0", "1"]);
    expect([0, 1000, g.end!].map((i) => g.sheet(i)!.head)).toEqual(["20 Min", "10 Min", "0 Min"]);
    // Saradomin's standard taken by a Zamorak player, dropped, taken up again
    expect(row(g, 109, "Flag")).toEqual(["Safe", "Safe"]);
    expect(g.sheet(110)!.rows.find((r) => r.label === "Flag")!.cells[0]).toEqual({ text: "Taken", colour: "#ff0000", icon: 4037, who: "29" });
    expect(row(g, 112, "Flag")).toEqual(["Dropped", "Safe"]);
    // counted from the whole recording at tick 1000: 7 in Saradomin's castle, 26 in Zamorak's, 6 on the field, 1 underground
    const at = (label: string) => row(g, 1000, label)!.map(Number);
    const [own, enemy, under, field] = ["Own castle", "Enemy castle", "Underground", "Field"].map(at);
    expect([own[0] + enemy[1], own[1] + enemy[0], field[0] + field[1], under[0] + under[1]]).toEqual([7, 26, 6, 1]);
    expect([0, 1].map((k) => own[k] + enemy[k] + under[k] + field[k])).toEqual([20, 20]);
});

test("Stealing Creation: the clay carried, and the score only where the replay has it", () => {
    const g = game("stealingCreation");
    expect(g.sheet(0)!.head).toBe("19:36");
    expect(row(g, 491, "Clay")).toEqual(["45", "199"]);
    expect(row(g, 1376, "Clay")).toEqual(["3", "177"]);
    expect(row(g, 1376, "Score")).toBeUndefined();
    const { team_score, other_score } = D.stealingCreation.info![0];
    expect(row(g, g.end!, "Score")).toEqual([team_score, other_score].map((n) => n.toLocaleString("en-US")));
    // a recording that keeps the score says it as it goes
    const { body, kits, seats } = whole(D.stealingCreation);
    body.frames[5].s = { blue: 15, red: 1200 };
    expect(row(new Game(body, seats, teamsOf(body, seats), kits), 6, "Score")).toEqual(["15", "1,200"]);
});

test("Fist of Guthix: the charges stored end on both fighters' recorded charges", () => {
    const g = game("fog");
    const last = D.fog.ticks - 1;
    expect(row(g, last, "Charge")).toEqual(D.fog.info!.map((x) => String(x.charges)));
    expect([g.sheet(40)!.head, row(g, 40, "Role")]).toEqual(["Round 1 of 2", ["Hunted", "Hunter"]]);
    expect([g.sheet(last)!.head, row(g, last, "Role")]).toEqual(["Round 2 of 2", ["Hunter", "Hunted"]]);
    const info = D.fog.info!.map((x) => ({ ...x, charges: x.charges + 1 }));
    expect(row(game("fog", { info }), last, "Charge")).toBeUndefined();
});

test("Fight Pit: who stands and the places they fell to, as recorded", () => {
    const g = game("fightPit");
    const said = (i: number) => g.sheet(i)!.rows.map((r) => r.cells[0].text);
    expect([g.sheet(20)!.head, said(20)]).toEqual(["Foes Remaining: 2", ["Standing", "Standing", "Standing", "4th"]]);
    // the record's place: how many each outlived
    expect(D.fightPit.info!.map((x) => x.place)).toEqual([2, 1, 3, 0]);
    expect(said(D.fightPit.ticks - 1)).toEqual(["2nd", "3rd", "Champion", "4th"]);
});

test.each(["corp", "kalphiteKing", "sixWiped"])("%s: the team's kills come to its recorded score", (name) => {
    const g = game(name);
    const score = (D[name] as any).league.score;
    expect(row(g, D[name].ticks - 1, "Kills")).toEqual([String(Math.floor(score))]);
    expect(row(g, 0, "Kills")).toEqual(["0"]);
    const other = { ...(D[name] as any).league, score: score + 1 };
    expect(row(game(name, { league: other }), 0, "Kills")).toBeUndefined();
});

// ---- whom a replay opens on ----

test("a ladder match opens on its winner, a bot's own page on that bot", () => {
    const { body, seats } = whole(D.duel);
    // the entrants' order is not the characters': side a is claude-opus-5-5, the first character the scripted bot's
    expect([body.league!.a, seats[0]]).toEqual(["claude-opus-5-5@max", "anchor_bot"]);
    expect(showcased(body, seats, [])).toEqual(["anchor_bot"]);
    expect(showcased(body, seats, [], "claude-opus-5-5@max")).toEqual(["opus_5_5"]);
    expect(showcased(body, seats, [], "Scripted bots")).toEqual(["anchor_bot"]);
    const drawn = { ...body, winner: null, league: { ...body.league, winner: null } };
    expect(showcased(drawn, seats, [], "claude-opus-5-5@max")).toEqual(["opus_5_5"]);
    expect(showcased(drawn, seats, [], "Scripted bots")).toEqual(["anchor_bot"]);
});

test("a Bench run opens on the board's entrant, not the baseline that beat it", () => {
    const { body, seats } = whole(D.fightPit);
    expect(body.league!.winner).toBe("baseline");
    expect(showcased(body, seats, [])).toEqual(["0"]);
    const cw = whole(D.castleWars);
    const teams = teamsOf(cw.body, cw.seats);
    expect(teams.map((t) => [t.name, t.at, t.seats.length])).toEqual([["claude-sonnet-5-5@max", 0, 20], ["baseline", 1, 20]]);
    expect(showcased(cw.body, cw.seats, teams)).toEqual(cw.seats.filter((_, i) => i % 2 === 0));
});

test("in the pit the view goes to a fighter still standing once its own is out", () => {
    const g = game("fightPit");
    const last = D.fightPit.ticks - 1;
    expect(g.shown(["3"], 0, "3")).toBe("3");
    expect(g.gone("3", last)).toBe(true);
    expect(g.shown(["3"], last, "3")).toBe("2"); // its champion
});

test("in a team game the view moves on when its seat dies and stays dead, and only then", () => {
    const follow = (name: string) => {
        const g = game(name);
        const side = showcased(g.body, g.seats, g.teams);
        const out: [number, string][] = [];
        let held: string | undefined;
        for (let i = 0; i < D[name].ticks; i++) {
            const n = g.shown(side, i, held)!;
            if (n !== held) out.push([i, n]);
            held = n;
        }
        return out;
    };
    // a war's dead are out: on to the next of the side's living, the last held once all have fallen
    expect(follow("clanWars")).toEqual([[0, "0"], [43, "6"], [62, "8"], [107, "18"]]);
    // a Castle Wars death wakes in the castle: the same seat all game
    expect(follow("castleWars")).toEqual([[0, "0"]]);
    // one who falls to the Six waits outside their crypts till the team's next go: on to one still in there
    const six = game("sixWiped");
    const out = six.seats.filter((n) => six.down(n, 1000));
    expect([out.length > 0, row(six, 1000, "Alive")]).toEqual([true, [`${4 - out.length} / 4`]]);
    for (const [i, n] of follow("sixWiped")) expect([i, six.gone(n, i)]).toEqual([i, false]);
});

// ---- the live map's Castle Wars, and the King ----

test("a live Castle Wars game says what its feed carries: the sides, where they are, a standard carried", () => {
    const players = whole(D.castleWars).body.frames[1000].e as Entity[];
    const sheet = liveCastle([...players, { n: "bystander", x: 2440, y: 3090, z: 0 }])!;
    expect(sheet.rows.map((r) => r.label)).toEqual(["Players", "Own castle", "Enemy castle", "Underground", "Field"]);
    expect(sheet.rows[0].cells.map((c) => c.text)).toEqual(["20", "20"]);
    const carrying = players.map((e) => (e.n === "29" ? { ...e, look: { parts: [0, 4042 + 0x8000, 0, 4037 + 0x8000] } } : e));
    expect(liveCastle(carrying)!.rows[0]).toEqual({ label: "Flag", cells: [{ text: "Taken", colour: "#ff0000", icon: 4037, who: "29" }, { text: "" }] });
    // one underground whose look the feed has not sent: neither the tunnels nor the whole are counted
    const under = players.map((e) => (castlePlace(e.x, e.y) === "under" ? { ...e, look: undefined } : e));
    expect(liveCastle(under)!.rows.map((r) => r.label)).toEqual(["Own castle", "Enemy castle", "Field"]);
    expect(liveCastle(players.slice(0, 1))).toBeUndefined();
    expect(castlePlace(2440, 3090)).toBeUndefined();
});

test("the Kalphite King faces the living player nearest to his middle, whichever way he last walked", () => {
    expect(D.king.map(({ king, seats }) => kingFaces(king, [king, ...seats]))).toEqual(["0", "1", "2", "2"]);
    const { king, seats } = D.king[1];
    expect(kingFaces(king, seats.map((s) => (s.n === "1" ? { ...s, hp: 0 } : s)))).toBe("3");
    expect(kingFaces({ ...king, hp: 0 }, seats)).toBeUndefined();
    expect(kingFaces({ ...king, id: 8803 }, seats)).toBeUndefined(); // a marauder fights by name
});

test("recorded charges follow seat names through score changes and backward seeks", () => {
    const { body, seats, kits } = whole(D.fog);
    const [a, b] = seats;
    body.frames[0].s = { [b]: 0, [a]: 0 };
    body.frames[2].s = { [b]: 0, [a]: 28 };
    body.frames[20].s = { [b]: 15, [a]: 28 };
    const g = new Game(body, seats, [], kits);
    expect(row(g, 21, "Charge")).toEqual(["28", "15"]);
    expect(row(g, 19, "Charge")).toEqual(["28", "0"]);
    expect(row(g, 0, "Charge")).toEqual(["0", "0"]);
});

test("clay barriers count rings, survive sparse frames and disappear when cleared, including after a seek", () => {
    const { body, seats, kits } = whole(D.stealingCreation);
    body.frames[1].barriers = [
        [2, 3, 0, 39615, 39619, 1, 0, 1],
        [2, 4, 0, 39617, 39650, 1, 0, 1],
        [9, 6, 0, 39615, 39623, 3, 1, 2],
    ];
    body.frames[4].barriers = [];
    const g = new Game(body, seats, teamsOf(body, seats), kits);
    expect(row(g, 5, "Barriers")).toEqual(["0", "0"]);
    expect(row(g, 3, "Barriers")).toEqual(["1", "1"]);
    expect(row(g, 0, "Barriers")).toBeUndefined();
});

test("clay scores use team keys and distinguish carried class 5 weapons and tools from armour and ammunition", () => {
    const { body, seats, kits } = whole(D.stealingCreation);
    const teams = teamsOf(body, seats);
    const item = (id: number) => ({ id, name: String(id) });
    kits[5] = seats.map(() => ({ inventory: [], equipment: {} }));
    kits[5][seats.indexOf(teams[0].seats[0])] = {
        equipment: { weapon: item(14295), body: item(14355) },
        inventory: [item(14130), item(14206), item(14128)],
        familiar: { items: [item(14160)] },
    };
    body.frames[4].s = { red: 876, blue: 345 };
    const g = new Game(body, seats, teams, kits);
    expect(row(g, 5, "Score")).toEqual(["345", "876"]);
    expect(row(g, 5, "T5 weapons")).toEqual(["1", "0"]);
    expect(row(g, 5, "T5 tools")).toEqual(["2", "0"]);
    expect(row(g, 5, "Final score")).toBeUndefined();
    expect(row(g, 3, "Final score")).toBeDefined();
});

test("a trip uses its full budget and ignores the partial kill, a dungeon reports a single attempt", () => {
    const seats = ["bot"];
    const glyph = { id: 9016, n: "#1", x: 10, y: 20, z: 0, hp: 600 };
    const frames = [13, 14].map((x, t) => ({ t, e: [{ n: "bot", x, y: 17, z: 0 }], n: [glyph] }));
    const body = { id: "test", task: "graardor", seats, frames, league: { score: 7.9 } };
    const trip = new Game(body, seats, [], []);
    expect(row(trip, 1, "Final kills")).toEqual(["7"]);
    expect(row(trip, 1, "Trip kills/hr")).toEqual(["14"]);
    const dungeon = new Game({ ...body, task: "zuk", info: [[0, 0, 1, 0, 0, 0, 0, 68, 150]] }, seats, [], []);
    expect(row(dungeon, 0, "Final kills")).toEqual(["1"]);
    expect(row(dungeon, 0, "Run time")).toEqual(["1:30"]);
    expect(row(dungeon, 0, "Trip kills/hr")).toBeUndefined();
    expect(row(dungeon, 0, "Glyph")).toEqual(["Covered"]);
    expect(row(dungeon, 1, "Glyph")).toEqual(["Exposed"]);
});

test("Jad separates food from healing doses and excludes prayer before and after the run", () => {
    const info = Array(22).fill(0);
    info[10] = 2;
    info[14] = 3;
    const frame = (t: number, id: number, active: string[]) => ({
        t, e: [{n: "solo", x: 1, y: 1, z: 0}], k: {solo: {inventory: [{ id }], prayer: {active}}},
    });
    const { body, kits, seats } = whole({ ticks: 4, seats: ["solo"], info: [info], frames: [
        frame(0, 6685, ["Eagle Eye"]), frame(1, 6687, []),
        frame(2, 6689, ["Protect From Magic"]), frame(3, 6691, ["Protect From Magic"]),
    ] }, {task: "jad"});
    const g = new Game(body, seats, [], kits);
    expect(row(g, 1, "Food eaten")).toEqual(["0"]);
    expect(row(g, 1, "Doses used")).toEqual(["3"]);
    expect(row(g, 1, "Brew doses")).toEqual(["2"]);
    expect(row(g, 1, "Prayer ticks")).toEqual(["1"]);
});

test("Inferno counts doses from inventory, not Jad's indices, through a backward seek", () => {
    const info = Array(15).fill(0);
    info[8] = 2;
    info[10] = -0.6;
    info[13] = 2;
    info[14] = -1;
    const frame = (t: number, ids: number[]) => ({
        t, e: [{n: "p", x: 1, y: 1, z: 0}], k: {p: {inventory: ids.map(id => ({id})), food: 4 - t, prayer: {active: ["Eagle Eye"]}}},
    });
    const { body, kits, seats } = whole({ticks: 4, seats: ["p"], info: [info], frames: [
        frame(0, [6685, 3024, 2444]), frame(1, [6687, 3024, 169]), frame(2, [6687, 3028, 169]), frame(3, []),
    ]}, {task: "zuk"});
    const g = new Game(body, seats, [], kits);
    for (const [name, value] of [["Doses used","4"],["Brew doses","1"],["Restore doses","2"],["Food eaten","2"],["Prayer ticks","2"]])
        expect(row(g, 2, name)).toEqual([value]);
    expect(row(g, 2, "Restores left")).toEqual(["2"]);
    expect(row(g, 0, "Restores left")).toEqual(["4"]);
    expect(row(g, 1, "Food left")).toEqual(["3"]);
});

test("a side named blue or red is drawn in that colour, whichever seat it has", () => {
    const [blue, red] = TEAM_COLOURS;
    expect(sideColours("baseline-blue").slice(0, 2)).toEqual([blue, red]);
    expect(sideColours("baseline-red").slice(0, 2)).toEqual([red, blue]);
});
