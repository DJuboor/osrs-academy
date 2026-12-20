// academy: the map's replay panels, in rs-world's panel style (rs-border rs-background, live-*): the fight's log as the
// game's chatbox and the timeline strip under the scene while a replay plays (its events, marks and
// controls), the dock's Replay panel (each fighter's hitpoints, special and kit, and what
// is next in the list it came from), and the Replays tab's lists: Picks, the Ladder's 1v1s and tournaments, the Bench's leaders
// and one bot's Bots page, each row a replay a click plays. Never a list of every fight.
import { MutableRefObject, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";

import { BOSSES, Team } from "./Game";
import { colName, Item, Kit, NPC_COLOUR, Only, Replay, ReplayEvent, listTitle, marks, releases, rowTitle, shortName, taskName, taskOf } from "./Replay";
import { GameButton } from "./GameWindow";
import { Bar, PanelData, SidePanel } from "./SidePanel";
import { Entity, PHONE } from "./Entity";
import { Bracket, coins, playOrder } from "./BracketPanel";
import "./ReplayPanel.css";

/** A replay as the lists give it (the world's /api/league/replays). */
export type ReplayRow = {
    id?: string | null;
    title: string;
    why?: string;
    arena?: string;
    a?: string;
    b?: string;
    winner?: string | null;
    at?: number;
    ticks?: number;
    /** the winner's hitpoints at the end, and an upset's rating gap (the winner rated that much under) */
    left?: number;
    gap?: number;
    /** a bracket task's Bench run: its budget as listed ("<10M", "Max") and its place among the task's brackets, 0 the scarcest */
    bracket?: string;
    tier?: number;
};
/** The list a replay was played from, for Prev and Next, and the bot whose page it is; a tournament's (`chain`) plays
 *  on from each replay to the next, its `bracket` shown over the map. */
export type Queue = { items: ReplayRow[]; bot?: string; chain?: boolean; bracket?: Bracket };

/** A tournament's every pair with a replay, in the order they were fought: its whole bracket, played through. */
export async function tournamentQueue(world: number, id: string): Promise<Queue | undefined> {
    const q = new URLSearchParams({ view: "ladder", tournament: id, ...(world ? { world: String(world) } : {}) });
    const r = await fetch(`/api/league/replays?${q}`).catch(() => undefined);
    const d = r?.ok ? await r.json().catch(() => undefined) : undefined;
    const bracket = d?.bracket as Bracket | undefined;
    if (!bracket?.rounds) return undefined;
    const items = playOrder(bracket).map(([r, i]) => bracket.rounds[r][i]).filter((x) => x.id);
    return items.length ? { items, chain: true, bracket } : undefined;
}
export type ListView = "picks" | "ladder" | "bench" | "bot";
/** The Ladder list's two halves: its anytime rated matches, and its tournaments' rounds. */
type LadderMode = "1v1" | "tournaments";
/** Where the lists were when a replay was picked (its world, view and bot, the task, bracket, Ladder half and format
 *  chips, and the scroll), to come back to. */
export type ListSpot = { key: string; task?: string; tier?: number; mode?: LadderMode; format?: string; results?: boolean; top: number };

type Near = { name: string; rating?: number; wl?: [number, number] | string };

/** Whether players' AIs play here (the page's data-ai, config.yaml defaults.ai_play): off, no Bench list (its runs are models'). */
export const AI_PLAY = typeof document !== "undefined" && document.body.dataset.ai === "on";
const VIEWS: [ListView, string][] = [
    ["picks", "Picks"],
    ["ladder", "Ladder"],
    ...(AI_PLAY ? [["bench", "Bench"] as [ListView, string]] : []),
    ["bot", "Bots"],
];
/** The speeds a replay plays at, as tick rates: the dev world's, Express's, the game's own and a slow one. */
const SPEEDS: [number, string][] = [
    [100, "100 ms"],
    [400, "400 ms"],
    [600, "600 ms"],
    [1000, "1 s"],
];
const LOG_LINES = 5;
const MARK_PX = 26; // a mark's width on the strip: marks nearer than this fold into one

/** Why a row is listed, where it tells rows apart: a Bench run's median or best, never its practice seed (every
 *  run the lists keep is one). */
const why = (r: ReplayRow) => (/^practice( seed \d+)?$/.test(r.why ?? "") ? "" : r.why);
/** What a row says on its right: its bracket where it has one, and why it is listed. */
const rightOf = (r: ReplayRow) => [r.bracket, why(r)].filter(Boolean).join(" · ");
/** A bracket chip's name across every task: the one-fighter duels' budgets (a task's own when one is picked). */
const TIERS = ["<1M", "<10M", "<100M", "Max"];
/** The Ladder's formats by its ladders' ids: the fixed kits, then each own-kit bracket (the Bench's duel-byok brackets). */
const FORMATS: [string, string][] = [
    ["duel-kits", "Kits"],
    ["duel-byok/1m", "<1M"],
    ["duel-byok/10m", "<10M"],
    ["duel-byok/100m", "<100M"],
    ["duel-byok/max", "Max"],
];
const MODES: [LadderMode, string, string][] = [
    ["1v1", "1v1s", "Rated anytime matches"],
    ["tournaments", "Tournaments", "Duel Tournaments, each played whole"],
];
/** Picks said short: by task in the order they rank, the same result between the same two once (its newest, and how
 *  many times it was picked). */
function pickGroups(items: ReplayRow[]): { task: string; rows: { r: ReplayRow; n: number }[] }[] {
    const out: { task: string; rows: { r: ReplayRow; n: number }[] }[] = [];
    for (const r of items) {
        const task = taskOf(r.arena);
        let g = out.find((x) => x.task === task);
        if (!g) out.push((g = { task, rows: [] }));
        const same = g.rows.find((x) => rowTitle(x.r) === rowTitle(r));
        if (!same) g.rows.push({ r, n: 1 });
        else {
            same.n++;
            if ((r.at ?? 0) > (same.r.at ?? 0)) same.r = r;
        }
    }
    return out;
}
/** How a pick was won: an upset's rating gap, a close win's hitpoints left, else why it was picked. */
const margin = (r: ReplayRow) => (r.gap ? `upset +${r.gap}` : r.left != null && r.winner ? `${r.left} hp left` : why(r));
const wl = (v?: [number, number] | string) => (Array.isArray(v) ? `${v[0]}-${v[1]}` : v || "");

/** Redraws [of]'s panels as it changes (its version, asked every [ms]). */
export function useVersion(of: { version: number } | undefined, ms = 250): void {
    const [, setVersion] = useState(0);
    useEffect(() => {
        const id = setInterval(() => setVersion(of?.version ?? 0), ms);
        return () => clearInterval(id);
    }, [of, ms]);
}

/** The dock's tab row's width (its stones reach left past the dock's column): the strip under the scene ends before it. */
function useTabsWidth(): number {
    const [w, setW] = useState(250);
    useEffect(() => {
        const el = document.querySelector(".live-tabs") as HTMLElement | null;
        if (!el) return;
        const seen = new ResizeObserver(() => setW(Math.max(250, el.offsetWidth)));
        seen.observe(el);
        return () => seen.disconnect();
    }, []);
    return w;
}

const Icon = ({ src, title }: { src: string; title?: string }) => (
    <img className="rp-icon" src={`/sprite/${src}.png`} alt="" title={title} draggable={false} />
);
/** A task's icon (server/data/academy/sprites/task: a boss's or a game's as RuneLite's hiscore panel shows it, else the
 *  game's item for it), by an arena of the task; a blank of its size where there is none. */
const TaskIcon = ({ arena }: { arena?: string | null }) =>
    arena ? <Icon src={`task/${taskOf(arena)}`} title={taskName(arena)} /> : <span className="rp-icon" />;
/** An item's icon whose name shows at once beside the pointer, as the game's hover text does (ifaces.js's data-tip). */
const ItemIcon = ({ x }: { x: Item }) => (
    <img className="rp-icon" src={`/sprite/item/${x.id}.png`} alt="" data-tip={x.name} draggable={false} />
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
    <span className="rp-stack" data-tip={`${x.name} x ${x.count}`}>
        <img className="rp-icon" src={`/sprite/item/${x.id}.png`} alt="" draggable={false} />
        <b>{x.count}</b>
    </span>
);

/** The fight's log as the game's chatbox, bottom left, and the timeline strip with its controls under the scene. */
export function ReplayBar({ replay }: { replay: Replay }): JSX.Element | null {
    useVersion(replay, 100);
    const strip = useRef<HTMLDivElement>(null);
    const [width, setWidth] = useState(700);
    const [copied, setCopied] = useState(false);
    const tabs = useTabsWidth();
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
        <span style={{ color: s >= 0 ? replay.colourOf(name) : NPC_COLOUR }} title={s >= 0 ? replay.fullName(name) : undefined}>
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
    const presets = replay.presets();
    return (
        <div
            className="rp-bottom"
            style={PHONE ? undefined : { right: tabs + 20 }}
            onMouseDown={
                (e) => e.preventDefault() /* the buttons never take the keys (Space and K) */
            }
        >
            {presets.length > 0 && (
                <div className="rp-cams" role="group" aria-label="Camera">
                    {[...new Set(presets.map((p) => p.row ?? 0))].map((row) => (
                        <div key={row} className="rp-cams-row">
                            {presets
                                .filter((p) => (p.row ?? 0) === row)
                                .map((p) => (
                                    <button
                                        key={p.title + p.label + p.to?.x}
                                        type="button"
                                        className={"live-button" + ((p.flag ? replay.flagTeam === p.flag : p.follow && replay.follow === p.follow) ? " on" : "")}
                                        title={p.title}
                                        onClick={() => replay.goTo(p)}
                                    >
                                        {p.label}
                                    </button>
                                ))}
                        </div>
                    ))}
                </div>
            )}
            <div className="rp-chat rs-border rs-background" aria-label="Log">
                {lines.map((l, k) => (
                    <div key={`${l.i}-${k}`} className={"rp-line" + (l.i < i - 8 ? " old" : "")}>
                        {who(l.s, l.who)} {l.text}.
                    </div>
                ))}
                {!lines.length && <div className="rp-line live-dim">Fight starts.</div>}
            </div>
            <div className="rp-timeline rs-border rs-background">
                <div className="rp-strip" ref={strip} onClick={seek} title="Go to tick">
                    <div className="rp-done" style={{ width: `${pct(i)}%` }} />
                    {groups.map((g) => {
                        const at = Math.min(...g.map((e) => e.i));
                        return (
                            <button
                                key={`${at}-${g[0].kind}`}
                                type="button"
                                className={"rp-mark" + (g[0].struck ? " struck" : "")}
                                style={{ left: `${pct(at)}%`, borderColor: replay.colourOf(replay.sides[g[0].s]) }}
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
                        title="Tick back (,)"
                        onClick={() => replay.stepBy(-1)}
                    >
                        ‹ tick
                    </button>
                    <button
                        type="button"
                        className="live-button"
                        title="Tick on (.)"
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
                                title={`Tick every ${label}`}
                                onClick={() => replay.setSpeed(x)}
                            >
                                {label}
                            </button>
                        ))}
                    </span>
                    <span className="rp-clock live-dim">
                        tick <span className="live-value">{i}</span> / {n - 1} ·{" "}
                        {((i * replay.speed) / 1000).toFixed(1)} s
                    </span>
                    {!PHONE && replay.sheet() && <GameButton />}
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

const SHOWS: [Only, string, string][] = [
    ["all", "Everyone", "Everyone in view"],
    ["seats", "Fighters", "Run players only"],
    ["team", "Team", "Chosen team only"],
    ["one", "Focus", "Chosen player only"],
];

/** One fighter: its name (a click chooses it: the camera on it and its side panel), its rating, hitpoints, prayer and
 *  special as bars, what it wears and what of its pack matters ([full]); else a line: its name, its weapon and its
 *  hitpoints' bar. */
function Fighter(props: {
    replay: Replay;
    n: string;
    k: Kit | null | undefined;
    full: boolean;
    compare: boolean;
    chosen: boolean;
    choose: (n: string) => void;
}): JSX.Element {
    const { replay, n, k, full, compare, chosen, choose } = props;
    const body = replay.body!;
    const [c, m] = k?.hp ?? [0, 0];
    const spec = k?.spec ?? 0;
    const actions = (id: number) => replay.mapViewer.objTypeLoader.load(id).inventoryActions ?? [];
    const name = (
        <button
            type="button"
            aria-pressed={chosen}
            className="rp-name"
            style={{ color: replay.colourOf(n) }}
            title={`${replay.fullName(n)}: panels and camera (Space)`}
            onClick={() => choose(n)}
        >
            {replay.nameOf(n)}
        </button>
    );
    const hp = <Bar kind="hp" v={k?.hp ? [c, m] : undefined} across />;
    if (!full) {
        const w = k?.equipment?.weapon;
        return (
            <div className={"rp-fighter rp-line-fighter" + (chosen ? " chosen" : "")}>
                {name}
                {w ? <ItemIcon x={w} /> : <span className="rp-icon" />}
                {hp}
            </div>
        );
    }
    const { gear, stacks } = compare ? pack(k, actions) : { gear: [], stacks: [] };
    const worn = Object.values(k?.equipment ?? {}).filter((x): x is Item => !!x);
    const prayer = k?.prayer;
    return (
        <div className={"rp-fighter" + (chosen ? " chosen" : "")}>
            <div className="rp-who">
                {name}
                {body.ratings?.[n] != null && <span className="live-dim">Rating {Math.round(body.ratings[n])}</span>}
                <button type="button" className="rp-inspect" onClick={() => choose(n)} aria-pressed={chosen}
                    aria-label={`${chosen ? "Close" : "Inspect"} ${replay.nameOf(n)}`}>{chosen ? "Close" : "Inspect"}</button>
            </div>
            {/* hitpoints, prayer and the special attack as RuneLite's status bars, lying down */}
            <div className="rp-bars">
                {hp}
                {prayer?.max != null && <Bar kind="prayer" v={[prayer.points ?? 0, prayer.max]} across />}
                <Bar kind="spec" v={[spec, 100]} across text={`${spec}%`} />
            </div>
            {compare && worn.length > 0 && (
                <div className="rp-kit">
                    <span className="rp-kit-label live-dim">Worn</span>
                    {worn.map((x, j) => (
                        <ItemIcon key={j} x={x} />
                    ))}
                </div>
            )}
            {(gear.length > 0 || stacks.length > 0) && (
                <div className="rp-kit">
                    <span className="rp-kit-label live-dim">Pack</span>
                    {gear.map((x, j) => (
                        <ItemIcon key={j} x={x} />
                    ))}
                    {stacks.map((x) => (
                        <Stack key={x.name} x={x} />
                    ))}
                </div>
            )}
        </div>
    );
}

/** A fighter's kit at this tick as its side panel shows it: its pack, what it wears, its levels and familiar where the
 *  replay kept them, its hitpoints and prayer. */
export function kitPanel(k: Kit | null | undefined): PanelData | null {
    if (!k) return null;
    return {
        inventory: k.inventory ?? [],
        worn: k.equipment ?? {},
        skills: k.skills,
        familiar: k.familiar,
        hp: k.hp,
        prayer: k.prayer?.max != null ? [k.prayer.points ?? 0, k.prayer.max] : undefined,
    };
}

/** Where a panel was dragged to (its top left, px), and what keeps it past the page's visit. */
export type Dragged = { at?: { x: number; y: number }; keep?: () => void };
/** A fighter's side panel's, kept while the page is open: every fighter's opens there. */
const side: Dragged = {};

/** A panel moved by its title bar, held inside the window: the panel's ref, the head's pointer handlers and its place. */
export function useDrag(kept: Dragged): {
    ref: MutableRefObject<HTMLDivElement | null>;
    head: Pick<React.HTMLAttributes<HTMLElement>, "onPointerDown" | "onPointerMove" | "onPointerUp">;
    style?: React.CSSProperties;
} {
    const ref = useRef<HTMLDivElement | null>(null);
    const grab = useRef<{ dx: number; dy: number }>();
    const [at, setAt] = useState(kept.at);
    const put = (x: number, y: number) => {
        const el = ref.current;
        if (!el) return;
        const p = {
            x: Math.round(Math.max(0, Math.min(x, window.innerWidth - el.offsetWidth))),
            y: Math.round(Math.max(0, Math.min(y, window.innerHeight - el.offsetHeight))),
        };
        kept.at = p;
        setAt(p);
    };
    // a window made smaller keeps it inside
    useEffect(() => {
        const fit = () => kept.at && put(kept.at.x, kept.at.y);
        fit();
        window.addEventListener("resize", fit);
        return () => window.removeEventListener("resize", fit);
    }, []);
    return {
        ref,
        head: {
            onPointerDown: (e) => {
                if (e.button !== 0 || (e.target as HTMLElement).closest(".info-close, button") || !ref.current) return;
                const r = ref.current.getBoundingClientRect();
                grab.current = { dx: e.clientX - r.left, dy: e.clientY - r.top };
                e.currentTarget.setPointerCapture(e.pointerId);
                e.preventDefault();
            },
            onPointerMove: (e) => grab.current && put(e.clientX - grab.current.dx, e.clientY - grab.current.dy),
            onPointerUp: () => {
                if (grab.current) kept.keep?.();
                grab.current = undefined;
            },
        },
        style: at && { left: at.x, top: at.y, right: "auto", bottom: "auto", transform: "none" },
    };
}

/** The dock's Replay panel: who is drawn, each fighter's hitpoints, special and kit at this tick (a team game's by team,
 *  each team's score over it), and what is next in the list it was played from. A fighter's name chooses it: the camera
 *  on it, and its side panel beside the dock. */
export function ReplayBox({
    replay,
    queue,
    fold,
    play,
    back,
}: {
    replay: Replay;
    queue?: Queue;
    fold: () => void;
    play: (row: ReplayRow, queue?: Queue) => void;
    back: () => void;
}): JSX.Element {
    useVersion(replay);
    const chosen = replay.chosen;
    const [compare, setCompare] = useState(false);
    const drag = useDrag(side);
    const body = replay.body;
    const kits = replay.kitAt[replay.i] || [];
    const here = queue?.items.findIndex((r) => r.id === replay.id) ?? -1;
    const playable = queue?.items.filter((r) => r.id) ?? [];
    const at = playable.findIndex((r) => r.id === replay.id);
    const step = (d: number) =>
        playable.length && play(playable[(at + d + playable.length) % playable.length], queue);
    const kit = body?.kit_name?.replace(/_/g, " ").replace(/^./, c => c.toUpperCase());
    const sub = [kit, here >= 0 ? why(queue!.items[here]) : body?.title]
        .filter(Boolean)
        .join(" · ");
    const full = replay.sides.length <= 4;
    const fighter = (n: string) => (
        <Fighter key={n} replay={replay} n={n} k={kits[replay.sides.indexOf(n)]} full={full} compare={compare && !chosen} chosen={chosen === n} choose={(x) => replay.choose(x)} />
    );
    const team = (t: Team) => {
        const sc = replay.scoreOf(t);
        return (
            <div key={t.at} className="rp-team">
                <div className="rp-team-head" style={{ color: t.colour }}>
                    <span title={t.name}>{shortName(t.name)}</span>
                    <span title={sc.what === "kills" ? "Kills: other team's deaths" : "Game score"}>
                        <span className="live-value">{sc.n}</span> <span className="live-dim">{sc.what}</span>
                    </span>
                </div>
                {t.seats.map(fighter)}
            </div>
        );
    };
    const shown = chosen && replay.sides.includes(chosen) ? kitPanel(kits[replay.sides.indexOf(chosen)]) : undefined;
    return (
        <>
            {chosen && (
                <div className="rp-side" role="dialog" aria-label={`${replay.nameOf(chosen)}: panels`} ref={drag.ref} style={drag.style}>
                    <div className="lm-side-head rp-side-head" title="Drag to move" {...drag.head}>
                        <span className="live-name" style={{ color: replay.colourOf(chosen) }} title={replay.fullName(chosen)}>
                            {replay.nameOf(chosen)}
                        </span>
                        <span className="info-close" onClick={() => replay.closePanel()}>
                            x
                        </span>
                    </div>
                    <SidePanel d={shown} note="Not in fight." />
                </div>
            )}
            <div className={"live-panel live-box rs-border rs-background rp-box" + (chosen ? " rp-picked" : "")}>
                <div className="live-header" onClick={fold}>
                    <span className="live-title">Replay</span>
                    <span className="live-host">{sub}</span>
                    <span className="live-toggle">-</span>
                </div>
                {body && (
                    <div className="live-step rp-shows" role="group" aria-label="Who is drawn">
                        {SHOWS.filter(([o]) => o !== "team" || replay.teams.length > 0).map(([o, label, tip]) => (
                            <button
                                key={o}
                                className={"live-button" + (replay.only === o ? " on" : "")}
                                title={o === "one" || o === "team" ? `${tip} (${replay.nameOf(replay.focus ?? replay.sides[0] ?? "")})` : tip}
                                onClick={() => replay.setOnly(o)}
                            >
                                {label}
                            </button>
                        ))}
                        {PHONE && replay.sheet() && <GameButton />}
                    </div>
                )}
                <div className="rp-scroll">
                    {replay.error && <div className="live-error">{replay.error}</div>}
                    {!body && !replay.error && <div className="live-dim rp-pad">Loading...</div>}
                    {body && (replay.teams.length ? replay.teams.map(team) : replay.sides.map(fighter))}
                    {body && full && !chosen && (
                        <button type="button" className="rp-compare" aria-expanded={compare} onClick={() => setCompare(!compare)}>
                            {compare ? "Hide equipment" : "Compare equipment"}
                        </button>
                    )}
                </div>
                <div className="live-step rp-pad rp-steps">
                    {queue && playable.length > 1 && (
                        <button className="live-button" onClick={() => step(-1)}>
                            ‹ Prev
                        </button>
                    )}
                    <button className="live-button" title="Back to list (Esc)" onClick={back}>
                        {at >= 0 && playable.length > 1 ? `List · ${at + 1}/${playable.length}` : "Back"}
                    </button>
                    {queue && playable.length > 1 && (
                        <button className="live-button" onClick={() => step(1)}>
                            Next ›
                        </button>
                    )}
                </div>
            </div>
        </>
    );
}

/** A boss fight's own creatures, left under the minimap: the boss and those that fight beside it (a general's
 *  bodyguards, the King's marauders, the Six), each with its hitpoints as the game's bar over an NPC; the creatures
 *  about that are no part of the fight are not listed. */
export function ReplayNpcs({ replay }: { replay: Replay }): JSX.Element | null {
    useVersion(replay);
    const boss = BOSSES[taskOf(replay.body?.task)];
    const npcs = (replay.frames[replay.i]?.n ?? []).filter((e) => e.maxHp && e.name);
    if (!boss) return null;
    const mine = npcs.filter((e) => boss.test(e.name!)).sort((a, b) => (b.maxHp ?? 0) - (a.maxHp ?? 0));
    if (!mine.length) return null;
    const groups: [string, Entity[]][] = [[taskName(replay.body?.task), mine]];
    return (
        <div className="rp-npcs live-panel live-box rs-border rs-background">
            {groups.map(([label, g]) => (
                <div key={label}>
                    <div className="rp-section live-dim">{label}</div>
                    {g.slice(0, 24).map((e) => {
                        const name = colName(e.name);
                        return (
                            <div key={e.n} className="rp-fighter rp-npc">
                                <div className="rp-meter" title={`${name.text}: ${e.hp}/${e.maxHp}`}>
                                    <span className="rp-name" style={{ color: name.colour ?? NPC_COLOUR }}>
                                        {name.text}
                                    </span>
                                    <div className="rp-track hp">
                                        <i style={{ width: `${(100 * (e.hp ?? 0)) / (e.maxHp || 1)}%` }} />
                                    </div>
                                    <span className="live-value">
                                        {e.hp}/{e.maxHp}
                                    </span>
                                </div>
                            </div>
                        );
                    })}
                    {g.length > 24 && <div className="live-dim rp-pad">and {g.length - 24} more</div>}
                </div>
            ))}
        </div>
    );
}

/** The Replays tab's lists, a world's: Picks (on now, each a tournament's round or a 1v1, and worth watching with why),
 *  the Ladder (a format's rated 1v1s, or its tournaments each with its rounds, the final first), the Bench's leaders (each task's median and best seed) and a bot's page (its picked replays, its Bench runs,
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
    spot: MutableRefObject<ListSpot | undefined>;
}): JSX.Element {
    const { world, worldName, view, bot, setList, fold, follow, watching, back, spot } = props;
    const key = `${world}/${view}/${bot}`;
    const [search, setSearch] = useState(bot);
    const [data, setData] = useState<any>();
    // the chip kept when coming back to this list (Back, Esc), else the page's ?task=<key> (the Bench's task cards)
    const [task, setTask] = useState<string | undefined>(() =>
        spot.current?.key === key ? spot.current.task : new URLSearchParams(window.location.search).get("task") || undefined,
    );
    // the bracket chip, kept as the task chip is
    const [tier, setTier] = useState<number | undefined>(() => (spot.current?.key === key ? spot.current.tier : undefined));
    // the Ladder's half (1v1s or Tournaments) and format chip (a ladder's id; none: every format), kept the same way
    const [mode, setMode] = useState<LadderMode>(() => {
        if (spot.current?.key === key && spot.current.mode) return spot.current.mode;
        const q = new URLSearchParams(window.location.search);
        return q.get("replays") === "brackets" || q.has("tournament") ? "tournaments" : "1v1";
    });
    const [format, setFormat] = useState<string | undefined>(() => (spot.current?.key === key ? spot.current.format : undefined));
    const [error, setError] = useState("");
    const [results, setResults] = useState(spot.current?.key === key && !!spot.current.results);
    // the tournament row whose second and thirds are open
    const [tourOpen, setTourOpen] = useState<string>();
    const scroller = useRef<HTMLDivElement>(null);
    // a replay picked: where the list was, so its way back opens it there
    const play = (row: ReplayRow, queue?: Queue) => {
        spot.current = { key, task, tier, mode, format, results, top: scroller.current?.scrollTop ?? 0 };
        props.play(row, queue);
    };
    // the list back as it was left, once it has loaded
    const restored = useRef(false);
    useLayoutEffect(() => {
        if (!data || restored.current) return;
        restored.current = true;
        if (spot.current?.key === key && scroller.current) scroller.current.scrollTop = spot.current.top;
    }, [data]); // eslint-disable-line react-hooks/exhaustive-deps
    useEffect(() => {
        setData(undefined);
        setError("");
        if (!world || (view === "bot" && !bot)) return;
        let gone = false;
        const q = new URLSearchParams({
            world: String(world),
            view,
            ...(view === "bot" ? { name: bot } : {}),
            ...(view === "ladder" && format ? { format } : {}),
        });
        Promise.all([fetch(`/api/league/replays?${q}`), releases()])
            .then(async ([r]) => {
                const d = await r.json().catch(() => ({}));
                if (gone) return;
                if (r.ok) setData(d);
                else setError(d.error || "Replays unavailable");
            })
            .catch(() => !gone && setError(`${worldName || "World"} not answering`));
        return () => {
            gone = true;
        };
    }, [world, view, bot, worldName, format]);

    // the tasks this list has replays of, each its icon: a chip a task, which keeps only its replays
    const all: ReplayRow[] = data
        ? [...(data.items ?? []), ...(data.bot?.picks ?? []), ...(data.bot?.bench ?? [])]
        : [];
    const tasks = [...new Set(all.filter((r) => r.arena).map((r) => taskOf(r.arena)))];
    // the Bench's brackets (its runs of a bracket task each name one): a chip a bracket, which keeps only its runs
    const tiers = view === "bench" ? [...new Set(all.map((r) => r.tier).filter((x): x is number => x != null))].sort() : [];
    const tierName = (n: number) =>
        (task && all.find((r) => r.tier === n && taskOf(r.arena) === task)?.bracket) || TIERS[n] || `${n + 1}`;
    const keep = (r: ReplayRow) =>
        (!task || taskOf(r.arena) === task) && (tier == null || !tiers.includes(tier) || r.tier === tier);
    const when = (at?: number) => at ? new Date(at).toLocaleString(undefined, {
        month: "short", day: "numeric", hour: "2-digit", minute: "2-digit", hourCycle: "h23",
    }) : "";
    const rows = (items: ReplayRow[] | undefined, queue: Queue) =>
        (items ?? []).filter(keep).map((r, k) => view === "ladder" && r.a && r.b ? (
            <button key={r.id ?? k} type="button" className="rp-duel" disabled={!r.id}
                onClick={() => play(r, { ...queue, items: queue.items.filter(keep) })}>
                <span className="rp-watch" aria-hidden="true">▶</span>
                <span className="rp-match">
                    <span className="rp-pair">
                        <span className={results && r.winner === r.a ? "rp-victor" : ""}>{shortName(r.a)}</span>
                        <span className="live-dim">{results && !r.winner ? "drew" : "vs"}</span>
                        <span className={results && r.winner === r.b ? "rp-victor" : ""}>{shortName(r.b)}</span>
                    </span>
                    <span className="rp-meta">{FORMATS.find(([id]) => id === r.arena)?.[1] ?? taskName(r.arena)}
                        {r.at ? " · " + when(r.at) : ""}{results && r.winner ? " · " + shortName(r.winner) + " won" : ""}</span>
                </span>
            </button>
        ) : (
            <div
                key={`${r.id}-${k}`}
                className={
                    "live-player rp-row" +
                    (r.id ? "" : " off") +
                    (r.id && r.id === watching?.id ? " followed" : "")
                }
                title={r.id ? `Watch: ${r.title}` : "Not fought yet"}
                onClick={() => r.id && play(r, { ...queue, items: queue.items.filter(keep) })}
            >
                <span className="rp-title">
                    <TaskIcon arena={r.arena} />
                    <span className="live-name">{listTitle(r)}</span>
                </span>
                <span className="live-dim">{rightOf(r)}</span>
            </div>
        ));
    const section = (label: string) => <div className="rp-section live-dim">{label}</div>;
    const live = (data?.live ?? []) as (ReplayRow & { tournament?: string; kit?: string; stage?: string; pot?: number; fighting?: boolean })[];
    // a tournament's whole bracket, from its first round
    const playTournament = async (id: string) => {
        setError("");
        const queue = await tournamentQueue(world, id);
        if (queue) play(queue.items[0], queue);
        else setError("No matches are available for this bracket yet.");
    };
    let body: JSX.Element | null = null;
    if (data && view === "picks") {
        const items = ((data.items ?? []) as ReplayRow[]).filter(keep);
        const queue = { items };
        body = (
            <>
                {live.length > 0 && section("Live now")}
                {live.filter(keep).map((r, k) => {
                    const won = r.tournament && r.winner;
                    return (
                        <div
                            key={k}
                            className="live-player rp-live"
                            title={won ? `Watch the tournament ${shortName(r.winner)} won` : r.a ? `Follow ${r.a}: ${r.title}` : r.title}
                            onClick={() => (won ? playTournament(r.tournament!) : r.a && follow(r.a))}
                        >
                            <span className={"live-name rp-ellipsis" + (won ? " rp-won" : "")}>
                                {won ? `${shortName(r.winner)} won the tournament` : r.title.split(" v ").map(shortName).join(" v ")}
                            </span>
                            <span className="rp-tags">
                                {r.stage === "1v1" && <span className="rp-tag dim">1v1</span>}
                                {r.kit && <span className="rp-tag">{r.kit}</span>}
                                {r.stage && r.stage !== "1v1" && <span className="rp-tag">{r.stage}</span>}
                                {!!r.pot && <span className="rp-tag pot">{coins(r.pot)} pot</span>}
                                {r.fighting && <span className="rp-fighting">● fighting</span>}
                            </span>
                        </div>
                    );
                })}
                {pickGroups(items).map((g) => (
                    <div key={g.task}>
                        <div className="rp-section rp-task">
                            <TaskIcon arena={g.task} />
                            <span>{taskName(g.task)}</span>
                        </div>
                        {g.rows.map(({ r, n }) => {
                            const w = r.winner ? shortName(r.winner) : "";
                            const won = w && !r.id?.startsWith("bench-") && r.a && r.b;
                            return (
                                <div
                                    key={r.id ?? rowTitle(r)}
                                    className={"live-player rp-row rp-pick" + (r.id === watching?.id ? " followed" : "")}
                                    title={`Watch: ${r.title}`}
                                    onClick={() => r.id && play(r, queue)}
                                >
                                    <span className="rp-title">
                                        {won ? (
                                            <span className="live-name">
                                                {w} <span className="live-dim">beat</span> {shortName(w === shortName(r.a) ? r.b : r.a)}
                                            </span>
                                        ) : (
                                            <span className="live-name">{listTitle(r)}</span>
                                        )}
                                    </span>
                                    <span>
                                        {n > 1 && <span className="live-value">x{n} </span>}
                                        <span className="live-dim">{margin(r)}</span>
                                    </span>
                                </div>
                            );
                        })}
                    </div>
                ))}
                {!items.length && <div className="live-dim rp-pad">Nothing picked yet.</div>}
            </>
        );
    } else if (data && view === "ladder" && mode === "tournaments") {
        // a row a tournament (the one running first, then newest first): its number, winner, seats and how long it plays;
        // its arrow opens its other placements when results are shown, and a click plays it whole
        const tours = (data.tournaments ?? []) as (Omit<Bracket, "rounds"> & { matches?: number; at?: number })[];
        const clock = (s = 0) => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, "0")}`;
        body = (
            <>
                {tours.map((t) => {
                    const shut = tourOpen !== t.id;
                    return (
                        <div key={t.id}>
                            <div className="rp-tour">
                                <button
                                    type="button"
                                    className="live-player rp-play-tour"
                                    disabled={!t.matches}
                                    title={t.matches ? "Watch from the first match" : "Waiting for the first match"}
                                    onClick={() => playTournament(t.id)}
                                >
                                    <span className="rp-watch" aria-hidden="true">{t.live ? "●" : "▶"}</span>
                                    <span className="rp-tour-label">
                                        <span className="rp-ellipsis rp-no">{t.kit || "Duel"}{t.no ? " · #" + t.no : " · Exhibition"}</span>
                                        <span className={"rp-ellipsis rp-winner" + (t.live ? " on" : "")}>
                                            {t.live ? (t.matches ? "In progress" : "Starting soon") :
                                                results && t.winner ? shortName(t.winner) + " won" : when(t.at) || "Finished"}
                                        </span>
                                    </span>
                                    <span className="rp-meta">{t.seats} seats{!t.live && t.time_s ? " · " + clock(t.time_s) : ""}</span>
                                </button>
                                {!t.live && results && (
                                    <button
                                        type="button"
                                        className="rp-arrow"
                                        aria-expanded={!shut}
                                        aria-label={shut ? "Show runners-up" : "Hide runners-up"}
                                        onClick={() => setTourOpen(shut ? t.id : undefined)}
                                    >
                                        {shut ? "▾" : "▴"}
                                    </button>
                                )}
                            </div>
                            {results && !shut && (
                                <div className="rp-places">
                                    <span>
                                        <span className="rp-place">2nd </span>
                                        {t.second ? shortName(t.second) : "—"}
                                    </span>
                                    <span>
                                        <span className="rp-place">3rd </span>
                                        {t.third?.length ? t.third.map(shortName).join(", ") : "—"}
                                    </span>
                                </div>
                            )}
                        </div>
                    );
                })}
                {!tours.length && <div className="live-dim rp-pad">No tournament yet.</div>}
            </>
        );
    } else if (data && view === "ladder") {
        body = (
            <>
                {rows(data.items, { items: data.items ?? [] })}
                {!data.items?.length && <div className="live-dim rp-pad">No rated match yet.</div>}
            </>
        );
    } else if (data && view === "bench") {
        body = (
            <>
                {rows(data.items, { items: data.items ?? [] })}
                {!data.items?.length && <div className="live-dim rp-pad">No runs yet.</div>}
            </>
        );
    } else if (data && view === "bot" && data.bot) {
        const b = data.bot;
        const name = shortName(b.name || bot);
        const of = b.name || bot; // its page's replays show this bot, whoever won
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
                {section("Replays")}
                {rows(b.picks, { items: b.picks ?? [], bot: of })}
                {!b.picks?.length && <div className="live-dim rp-pad">None kept yet.</div>}
                {b.bench?.length > 0 && section("Bench runs")}
                {rows(b.bench, { items: b.bench ?? [], bot: of })}
                {b.near?.length > 0 && section("Rated near")}
                {(b.near ?? []).map((o: Near) => (
                    <div
                        key={o.name}
                        className="live-player rp-row"
                        title={`${o.name}: replays`}
                        onClick={() => {
                            setSearch(o.name);
                            setList("bot", o.name);
                        }}
                    >
                        <span className="live-name">{shortName(o.name)}</span>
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
        body = <div className="live-dim rp-pad">Find a bot by name.</div>;
    }
    return (
        <div className="live-panel live-box rs-border rs-background rp-box">
            <button type="button" className="live-header" aria-label="Collapse replays" onClick={fold}>
                <span className="live-title">Replays</span>
                <span className="live-host">{worldName}</span>
                <span className="live-toggle">−</span>
            </button>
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
            {view === "bot" && (
                <form className="live-find" onSubmit={(e) => {
                    e.preventDefault();
                    if (search.trim()) setList("bot", search.trim());
                }}>
                    <input
                        className="live-search"
                        aria-label="Bot name"
                        placeholder="Find a bot…"
                        value={search}
                        maxLength={64}
                        onChange={(e) => setSearch(e.target.value)}
                    />
                    <button type="submit" className="live-button" disabled={!search.trim()}>Find</button>
                </form>
            )}
            {watching && (
                <div className="live-follow">
                    Watching <span className="live-name rp-ellipsis">{watching.title}</span>
                    <button className="live-button" onClick={back}>
                        Back
                    </button>
                </div>
            )}
            {view === "ladder" && (
                <>
                    <div className="rp-chips rp-tiers" role="group" aria-label="Ladder">
                        {MODES.map(([m, label, title]) => (
                            <button key={m} type="button" className={"rp-chip" + (mode === m ? " on" : "")} title={title} aria-pressed={mode === m} onClick={() => { setMode(m); if (scroller.current) scroller.current.scrollTop = 0; }}>
                                {label}
                            </button>
                        ))}
                    </div>
                    <div className="rp-filters">
                        <select aria-label="Format" value={format ?? ""} onChange={e => setFormat(e.target.value || undefined)}>
                            <option value="">All formats</option>
                            {FORMATS.map(([f, label]) => <option key={f} value={f}>{f === "duel-kits" ? "Fixed kits" : label}</option>)}
                        </select>
                        <label><input type="checkbox" checked={results} onChange={e => setResults(e.target.checked)} /> Show winners</label>
                    </div>
                </>
            )}
            {tiers.length > 1 && (
                <div className="rp-chips rp-tiers" role="group" aria-label="Brackets">
                    <button type="button" className={"rp-chip" + (tier == null ? " on" : "")} title="Every bracket" onClick={() => setTier(undefined)}>
                        All
                    </button>
                    {tiers.map((n) => (
                        <button
                            key={n}
                            type="button"
                            className={"rp-chip" + (tier === n ? " on" : "")}
                            title={task ? `${taskName(task)}: ${tierName(n)}` : "Each task's own budget at this step"}
                            onClick={() => setTier(tier === n ? undefined : n)}
                        >
                            {tierName(n)}
                        </button>
                    ))}
                </div>
            )}
            {tasks.length > 1 && view !== "ladder" && (
                <div className="rp-chips" role="group" aria-label="Tasks">
                    <button type="button" className={"rp-chip" + (!task ? " on" : "")} title="All tasks" onClick={() => setTask(undefined)}>
                        All
                    </button>
                    {tasks.map((t) => (
                        <button
                            key={t}
                            type="button"
                            className={"rp-chip" + (task === t ? " on" : "")}
                            title={taskName(t)}
                            aria-label={taskName(t)}
                            onClick={() => setTask(task === t ? undefined : t)}
                        >
                            <TaskIcon arena={t} />
                        </button>
                    ))}
                </div>
            )}
            {error && <div className="live-error">{error}</div>}
            <div className="live-players rp-scroll" ref={scroller}>
                {data || error || (view === "bot" && !bot) ? (
                    body
                ) : (
                    <div className="live-dim rp-pad">Loading...</div>
                )}
            </div>
        </div>
    );
}
