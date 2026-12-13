// academy: the map's replay panels, in rs-world's panel style (rs-border rs-background, live-*): the fight's log as the
// game's chatbox and the timeline strip under the scene while a replay plays (the orb's Fights page's events, marks and
// controls: research/orb/web/fights.js), the dock's Replay panel (each fighter's hitpoints, special and kit, and what
// is next in the list it came from), and the Replays tab's lists: Picks, a tournament's Brackets, the Bench's leaders
// and one bot's Bots page, each row a replay a click plays. Never a list of every fight.
import { useEffect, useMemo, useRef, useState } from "react";

import { Item, Kit, NPC_COLOUR, Replay, ReplayEvent, SIDE_COLOURS, marks } from "./Replay";
import "./ReplayPanel.css";

/** A replay as the lists give it (the world's /api/league/replays). */
export type ReplayRow = {
    id?: string | null;
    title: string;
    why?: string;
    icon?: number;
    arena?: string;
    a?: string;
    b?: string;
    winner?: string | null;
    at?: number;
    ticks?: number;
};
/** The list a replay was played from, for Prev and Next. */
export type Queue = { label: string; items: ReplayRow[] };
export type ListView = "picks" | "brackets" | "bench" | "bot";

/** What a Bench run is: the bot's play in the game itself, on a task's public practice seeds (the grading seeds stay private). */
const PRACTICE = "Bench runs: each bot in the game itself, on its task's public practice seeds.";
type Near = { name: string; rating?: number; wl?: [number, number] | string };

const VIEWS: [ListView, string][] = [
    ["picks", "Picks"],
    ["brackets", "Brackets"],
    ["bench", "Bench"],
    ["bot", "Bots"],
];
const SPEEDS: [number, string][] = [
    [0.25, "¼×"],
    [0.5, "½×"],
    [1, "1×"],
    [2, "2×"],
];
const PACK_ICONS = 9; // a fighter's pack row: its switches, then its food and potions
const LOG_LINES = 5;
const MARK_PX = 26; // a mark's width on the strip: marks nearer than this fold into one

const wl = (v?: [number, number] | string) => (Array.isArray(v) ? `${v[0]}-${v[1]}` : v || "");

/** Redraws [of]'s panels as it changes (its version, asked every [ms]). */
export function useVersion(of: { version: number } | undefined, ms = 250): void {
    const [, setVersion] = useState(0);
    useEffect(() => {
        const id = setInterval(() => setVersion(of?.version ?? 0), ms);
        return () => clearInterval(id);
    }, [of, ms]);
}

const Icon = ({ src, title }: { src: string; title?: string }) => (
    <img className="rp-icon" src={`/sprite/${src}.png`} alt="" title={title} draggable={false} />
);

/** What of a pack matters in a fight, by the items' own options: the gear to switch to (Wield, Wear), and the food (Eat)
 *  and potions (Drink) as stacks: the food counted, a potion by the doses left of all its vials. */
function pack(
    k: Kit | null | undefined,
    actions: (id: number) => (string | null)[],
): { gear: Item[]; stacks: Item[] } {
    const gear: Item[] = [],
        stacks: Item[] = [];
    for (const x of k?.inventory ?? []) {
        const does = actions(x.id).map((a) => (a || "").toLowerCase());
        const doses = Number(/\((\d)\)$/.exec(x.name)?.[1] ?? 0);
        if (does.includes("drink") && doses) {
            const base = x.name.replace(/\(\d\)$/, "").trim();
            const s = stacks.find((y) => y.name === base);
            if (s) {
                s.count = (s.count ?? 0) + doses;
                if (doses > (s.slot ?? 0)) [s.id, s.slot] = [x.id, doses]; // the fullest vial's icon
            } else stacks.push({ id: x.id, name: base, count: doses, slot: doses });
        } else if (does.includes("eat")) {
            const s = stacks.find((y) => y.id === x.id);
            if (s) s.count = (s.count ?? 0) + (x.count || 1);
            else stacks.push({ id: x.id, name: x.name, count: x.count || 1 });
        } else if (
            (does.includes("wield") || does.includes("wear")) &&
            !gear.some((y) => y.id === x.id)
        )
            gear.push(x);
    }
    return { gear, stacks };
}

/** An item with its count over it in the game's yellow, as the inventory draws a stack. */
const Stack = ({ x }: { x: Item }) => (
    <span className="rp-stack" title={`${x.name} x ${x.count}`}>
        <Icon src={`item/${x.id}`} />
        <b>{x.count}</b>
    </span>
);

/** The fight's log as the game's chatbox, bottom left, and the timeline strip with its controls under the scene. */
export function ReplayBar({ replay }: { replay: Replay }): JSX.Element | null {
    useVersion(replay, 100);
    const strip = useRef<HTMLDivElement>(null);
    const [width, setWidth] = useState(700);
    const [copied, setCopied] = useState(false);
    useEffect(() => {
        const box = strip.current;
        if (!box) return;
        const seen = new ResizeObserver(() => setWidth(box.clientWidth || 700));
        seen.observe(box);
        return () => seen.disconnect();
    }, [replay.body]);
    const n = replay.frames.length;
    const groups = useMemo(
        () => marks(replay.events, (MARK_PX * Math.max(1, n - 1)) / Math.max(200, width)),
        [replay.events, n, width],
    );
    if (!replay.body) return null;
    const i = replay.i;
    const pct = (t: number) => (100 * t) / Math.max(1, n - 1);
    const who = (s: number, name: string) => (
        <span style={{ color: s >= 0 ? SIDE_COLOURS[s] ?? "#ffffff" : NPC_COLOUR }}>
            {s >= 0 ? replay.nameOf(name) : name}
        </span>
    );
    const lines = replay.log.filter((l) => l.i <= i).slice(-LOG_LINES);
    const seek = (e: React.MouseEvent<HTMLDivElement>) => {
        const r = e.currentTarget.getBoundingClientRect();
        replay.seek(((e.clientX - r.left) / r.width) * (n - 1));
    };
    const tip = (g: ReplayEvent[]) =>
        g.map((e) => `tick ${e.i}: ${replay.nameOf(replay.sides[e.s])} ${e.text}`).join("\n");
    const link = `${window.location.origin}/map?replay=${encodeURIComponent(replay.id)}&world=${
        replay.world
    }`;
    return (
        <div
            className="rp-bottom"
            onMouseDown={
                (e) => e.preventDefault() /* the buttons never take the keys (Space and K) */
            }
        >
            <div className="rp-chat rs-border rs-background" aria-label="The fight's log">
                {lines.map((l, k) => (
                    <div key={`${l.i}-${k}`} className={"rp-line" + (l.i < i - 8 ? " old" : "")}>
                        {who(l.s, l.who)} {l.text}.
                    </div>
                ))}
                {!lines.length && <div className="rp-line live-dim">The fight starts.</div>}
            </div>
            <div className="rp-timeline rs-border rs-background">
                <div className="rp-strip" ref={strip} onClick={seek} title="Go to a tick">
                    <div className="rp-done" style={{ width: `${pct(i)}%` }} />
                    {groups.map((g) => {
                        const at = Math.min(...g.map((e) => e.i));
                        return (
                            <button
                                key={`${at}-${g[0].kind}`}
                                type="button"
                                className={"rp-mark" + (g[0].struck ? " struck" : "")}
                                style={{ left: `${pct(at)}%`, borderColor: SIDE_COLOURS[g[0].s] }}
                                title={tip(g)}
                                onClick={(e) => {
                                    e.stopPropagation();
                                    replay.seek(at);
                                }}
                            >
                                <Icon src={g[0].icon} />
                            </button>
                        );
                    })}
                    <div className="rp-head" style={{ left: `${pct(i)}%` }} />
                </div>
                <div className="rp-controls">
                    <button
                        type="button"
                        className="live-button rp-play"
                        title="Play or pause (K)"
                        onClick={() => replay.toggle()}
                    >
                        {replay.playing ? "❚❚" : "▶"}
                    </button>
                    <button
                        type="button"
                        className="live-button"
                        title="A tick back (,)"
                        onClick={() => replay.stepBy(-1)}
                    >
                        ‹ tick
                    </button>
                    <button
                        type="button"
                        className="live-button"
                        title="A tick on (.)"
                        onClick={() => replay.stepBy(1)}
                    >
                        tick ›
                    </button>
                    <span className="rp-speeds">
                        {SPEEDS.map(([x, label]) => (
                            <button
                                key={x}
                                type="button"
                                className={"live-button" + (replay.speed === x ? " on" : "")}
                                onClick={() => replay.setSpeed(x)}
                            >
                                {label}
                            </button>
                        ))}
                    </span>
                    <span className="rp-clock live-dim">
                        tick <span className="live-value">{i}</span> / {n - 1} ·{" "}
                        {((i * replay.tickMs) / 1000).toFixed(1)} s
                    </span>
                    <button
                        type="button"
                        className="live-button rp-copy"
                        onClick={() => {
                            navigator.clipboard?.writeText(link);
                            setCopied(true);
                            setTimeout(() => setCopied(false), 2000);
                        }}
                    >
                        {copied ? "Copied" : "Copy link"}
                    </button>
                </div>
            </div>
        </div>
    );
}

/** The dock's Replay panel: each fighter's hitpoints, special and kit at this tick (an NPC's hitpoints), and what is
 *  next in the list it was played from. A fighter's name puts the camera back on the fight. */
export function ReplayBox({
    replay,
    queue,
    fold,
    play,
}: {
    replay: Replay;
    queue?: Queue;
    fold: () => void;
    play: (row: ReplayRow, queue?: Queue) => void;
}): JSX.Element {
    useVersion(replay);
    const body = replay.body;
    const kits = replay.kitAt[replay.i] || [];
    const here = queue?.items.findIndex((r) => r.id === replay.id) ?? -1;
    const playable = queue?.items.filter((r) => r.id) ?? [];
    const at = playable.findIndex((r) => r.id === replay.id);
    const step = (d: number) =>
        playable.length && play(playable[(at + d + playable.length) % playable.length], queue);
    const npcs = (replay.frames[replay.i]?.n ?? []).filter((e) => e.maxHp);
    const actions = (id: number) => replay.mapViewer.objTypeLoader.load(id).inventoryActions ?? [];
    const sub = [body?.kit_name, here >= 0 ? queue!.items[here].why : body?.title]
        .filter(Boolean)
        .join(" · ");
    return (
        <div className="live-panel live-box rs-border rs-background rp-box">
            <div className="live-header" onClick={fold}>
                <span className="live-dot open" />
                <span className="live-title">Replay</span>
                <span className="live-host">{sub}</span>
                <span className="live-toggle">-</span>
            </div>
            <div className="rp-scroll">
                {replay.error && <div className="live-error">{replay.error}</div>}
                {!body && !replay.error && (
                    <div className="live-dim rp-pad">Loading the replay...</div>
                )}
                {body &&
                    replay.sides.map((n, s) => {
                        const k = kits[s];
                        const [c, m] = k?.hp ?? [0, 0];
                        const spec = k?.spec ?? 0;
                        const { gear, stacks } = pack(k, actions);
                        const prayer = k?.prayer;
                        return (
                            <div key={n} className="rp-fighter">
                                <div className="rp-who">
                                    <span
                                        className="rp-name"
                                        style={{ color: SIDE_COLOURS[s] ?? "#ffffff" }}
                                        title="Back on the fight; Space puts the camera on them"
                                        onClick={() => replay.focusOn(n)}
                                    >
                                        {replay.nameOf(n)}
                                    </span>
                                    {body.ratings?.[n] != null && (
                                        <span className="live-dim">
                                            {Math.round(body.ratings[n])}
                                        </span>
                                    )}
                                </div>
                                <div className="rp-meter" title="Hitpoints">
                                    <div className="rp-track hp">
                                        <i style={{ width: `${m ? (100 * c) / m : 0}%` }} />
                                    </div>
                                    <span className="live-value">
                                        {c}/{m}
                                    </span>
                                </div>
                                <div className="rp-meters">
                                    {prayer?.max != null && (
                                        <div className="rp-meter" title="Prayer points">
                                            <div className="rp-track prayer">
                                                <i
                                                    style={{
                                                        width: `${
                                                            prayer.max
                                                                ? (100 * (prayer.points ?? 0)) /
                                                                  prayer.max
                                                                : 0
                                                        }%`,
                                                    }}
                                                />
                                            </div>
                                            <span className="live-value">{prayer.points ?? 0}</span>
                                        </div>
                                    )}
                                    <div className="rp-meter" title="Special attack">
                                        <div className="rp-track spec">
                                            <i style={{ width: `${spec}%` }} />
                                        </div>
                                        <span className="live-value">{spec}%</span>
                                    </div>
                                </div>
                                {(gear.length > 0 || stacks.length > 0) && (
                                    <div className="rp-kit" title="In the pack">
                                        {gear
                                            .slice(0, Math.max(0, PACK_ICONS - stacks.length))
                                            .map((x, j) => (
                                                <Icon key={j} src={`item/${x.id}`} title={x.name} />
                                            ))}
                                        {stacks.slice(0, PACK_ICONS).map((x) => (
                                            <Stack key={x.name} x={x} />
                                        ))}
                                    </div>
                                )}
                            </div>
                        );
                    })}
                {npcs.map((e) => (
                    <div key={e.n} className="rp-fighter rp-npc">
                        <div className="rp-meter" title="Hitpoints">
                            <span className="rp-name" style={{ color: NPC_COLOUR }}>
                                {e.name}
                            </span>
                            <div className="rp-track hp">
                                <i style={{ width: `${(100 * (e.hp ?? 0)) / (e.maxHp || 1)}%` }} />
                            </div>
                            <span className="live-value">
                                {e.hp}/{e.maxHp}
                            </span>
                        </div>
                    </div>
                ))}
                {queue && playable.length > 1 && (
                    <>
                        <div className="rp-section live-dim">{queue.label}</div>
                        {[1, 2]
                            .map((d) => playable[at + d])
                            .filter((r): r is ReplayRow => !!r)
                            .map((r) => (
                                <div
                                    key={r.id!}
                                    className="live-player rp-row"
                                    onClick={() => play(r, queue)}
                                >
                                    <span className="live-name">{r.title}</span>
                                    <span className="live-dim">{r.why}</span>
                                </div>
                            ))}
                        <div className="live-step rp-pad">
                            <button className="live-button" onClick={() => step(-1)}>
                                ‹ Prev
                            </button>
                            <button className="live-button" onClick={() => step(1)}>
                                Next ›
                            </button>
                        </div>
                    </>
                )}
            </div>
        </div>
    );
}

/** The Replays tab's lists, a world's: Picks (on now, and worth watching with why), a tournament's bracket (the final
 *  first), the Bench's leaders (each task's median and best seed) and a bot's page (its picked replays, its Bench runs,
 *  the bots rated near it). A row plays its replay; one on now follows its fighter on the live map. */
export function ReplaysBox(props: {
    world: number;
    worldName: string;
    view: ListView;
    bot: string;
    setList: (view: ListView, bot: string) => void;
    fold: () => void;
    play: (row: ReplayRow, queue?: Queue) => void;
    follow: (name: string) => void;
    watching?: { id: string; title: string };
    back: () => void;
}): JSX.Element {
    const { world, worldName, view, bot, setList, fold, play, follow, watching, back } = props;
    const [search, setSearch] = useState(bot);
    const [data, setData] = useState<any>();
    const [error, setError] = useState("");
    useEffect(() => {
        setData(undefined);
        setError("");
        if (!world || (view === "bot" && !bot)) return;
        let gone = false;
        const q = new URLSearchParams({
            world: String(world),
            view,
            ...(view === "bot" ? { name: bot } : {}),
        });
        fetch(`/api/league/replays?${q}`)
            .then(async (r) => {
                const d = await r.json().catch(() => ({}));
                if (gone) return;
                if (r.ok) setData(d);
                else setError(d.error || "The replays are unavailable right now");
            })
            .catch(() => !gone && setError(`${worldName || "This world"} is not answering`));
        return () => {
            gone = true;
        };
    }, [world, view, bot, worldName]);

    const rows = (items: ReplayRow[] | undefined, queue: Queue) =>
        (items ?? []).map((r, k) => (
            <div
                key={`${r.id}-${k}`}
                className={
                    "live-player rp-row" +
                    (r.id ? "" : " off") +
                    (r.id && r.id === watching?.id ? " followed" : "")
                }
                title={r.id ? "Watch it" : "Not fought yet"}
                onClick={() => r.id && play(r, queue)}
            >
                <span className="rp-title">
                    {r.icon ? <Icon src={`item/${r.icon}`} /> : <span className="rp-icon" />}
                    <span className="live-name">{r.title}</span>
                </span>
                <span className="live-dim">{r.why}</span>
            </div>
        ));
    const section = (label: string) => <div className="rp-section live-dim">{label}</div>;
    const live = (data?.live ?? []) as ReplayRow[];
    let body: JSX.Element | null = null;
    if (data && view === "picks") {
        const queue = { label: "Next in Picks", items: data.items ?? [] };
        body = (
            <>
                {live.length > 0 && section("Live now")}
                {live.map((r, k) => (
                    <div
                        key={k}
                        className="live-player rp-row"
                        title={r.a ? `Follow ${r.a} on the live map` : undefined}
                        onClick={() => r.a && follow(r.a)}
                    >
                        <span className="rp-title">
                            <span className="rp-icon">
                                <span className="live-dot closed" />
                            </span>
                            <span className="live-name">{r.title}</span>
                        </span>
                        <span className="live-dim">{r.why}</span>
                    </div>
                ))}
                {section("Worth watching")}
                {rows(data.items, queue)}
                {!data.items?.length && <div className="live-dim rp-pad">Nothing picked yet.</div>}
            </>
        );
    } else if (data && view === "brackets") {
        const b = data.bracket;
        const all: ReplayRow[] = (b?.rounds ?? []).flatMap((r: any) => r.nodes ?? []);
        const queue = { label: "Next in the bracket", items: all };
        body = b ? (
            <>
                <div className="rp-section">
                    <span className="live-name">{b.title}</span>
                </div>
                {(b.rounds ?? []).map((r: any) => (
                    <div key={r.name}>
                        {section(r.name)}
                        {rows(r.nodes, queue)}
                    </div>
                ))}
            </>
        ) : (
            <div className="live-dim rp-pad">No tournament yet.</div>
        );
    } else if (data && view === "bench") {
        body = (
            <>
                <div className="live-dim rp-pad">{PRACTICE}</div>
                {rows(data.items, { label: "Next on the Bench", items: data.items ?? [] })}
                {!data.items?.length && <div className="live-dim rp-pad">No Bench runs yet.</div>}
            </>
        );
    } else if (data && view === "bot" && data.bot) {
        const b = data.bot;
        const name = b.name || bot;
        body = (
            <>
                <div className="live-player rp-row followed">
                    <span className="live-name">{name}</span>
                    <span>
                        {b.rating != null && (
                            <span className="live-value">{Math.round(b.rating)}</span>
                        )}{" "}
                        <span className="live-dim">{wl(b.wl)}</span>
                    </span>
                </div>
                {section("Its replays")}
                {rows(b.picks, { label: `Next of ${name}'s`, items: b.picks ?? [] })}
                {!b.picks?.length && <div className="live-dim rp-pad">None kept yet.</div>}
                {b.bench?.length > 0 && section("Its Bench runs")}
                {b.bench?.length > 0 && <div className="live-dim rp-pad">{PRACTICE}</div>}
                {rows(b.bench, { label: `${name}'s Bench runs`, items: b.bench ?? [] })}
                {b.near?.length > 0 && section("Others near it")}
                {(b.near ?? []).map((o: Near) => (
                    <div
                        key={o.name}
                        className="live-player rp-row"
                        title={`${o.name}'s replays`}
                        onClick={() => {
                            setSearch(o.name);
                            setList("bot", o.name);
                        }}
                    >
                        <span className="live-name">{o.name}</span>
                        <span>
                            {o.rating != null && (
                                <span className="live-value">{Math.round(o.rating)}</span>
                            )}{" "}
                            <span className="live-dim">{wl(o.wl)}</span>
                        </span>
                    </div>
                ))}
            </>
        );
    } else if (view === "bot" && !bot) {
        body = <div className="live-dim rp-pad">Find a bot by its name.</div>;
    }
    return (
        <div className="live-panel live-box rs-border rs-background rp-box">
            <div className="live-header" onClick={fold}>
                <span className="live-dot open" />
                <span className="live-title">Replays</span>
                <span className="live-host">{worldName}</span>
                <span className="live-toggle">-</span>
            </div>
            <div className="live-worlds" role="group" aria-label="Replays">
                {VIEWS.map(([v, label]) => (
                    <button
                        key={v}
                        className={"live-button" + (v === view ? " on" : "")}
                        onClick={() => setList(v, bot)}
                    >
                        {label}
                    </button>
                ))}
            </div>
            <input
                className="live-search"
                placeholder="Find a bot..."
                value={search}
                maxLength={64}
                onChange={(e) => setSearch(e.target.value)}
                onKeyDown={(e) => {
                    if (e.key === "Enter" && search.trim()) setList("bot", search.trim());
                }}
            />
            {watching && (
                <div className="live-follow">
                    Watching <span className="live-name rp-ellipsis">{watching.title}</span>
                    <button className="live-button" onClick={back}>
                        Back
                    </button>
                </div>
            )}
            {error && <div className="live-error">{error}</div>}
            <div className="live-players rp-scroll">
                {data || error || (view === "bot" && !bot) ? (
                    body
                ) : (
                    <div className="live-dim rp-pad">Loading...</div>
                )}
            </div>
        </div>
    );
}
