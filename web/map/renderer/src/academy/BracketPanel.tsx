// academy: a tournament's bracket over its whole-tournament replay (?tournament=<id>), top centre of the map: its kit,
// seats and pot, every round a column (an 8-seat bracket whole; a bigger one an overview of every round's bars beside the
// four pairs around the one being watched), the pair being watched outlined, the pairs before it decided and those
// after it still to play. It follows the replay from pair to pair; a click on a pair plays it. A big bracket's overview
// is looked around by its frame (a press or a drag there shows those pairs, and they stay while the replay plays on,
// until a pair is picked); the bar under the bracket is a slider over its matches. Its title bar moves it.
import { useEffect, useRef, useState } from "react";

import { PHONE } from "./Entity";
import { shortName } from "./Replay";
import { Dragged, useDrag } from "./ReplayPanels";
import type { ReplayRow } from "./ReplayPanels";
import "./BracketPanel.css";

/** One pair of seats in a round (the world's /api/league/replays bracket): `a` the upper, its row's replay where kept. */
export type BracketMatch = ReplayRow & { decided?: boolean; walkover?: boolean };
/** A tournament's whole bracket: every round, the first first, each every pair in bracket order. */
export type Bracket = {
    id: string;
    no?: number;
    kit?: string;
    arena?: string;
    seats: number;
    pot?: number;
    live?: boolean;
    winner?: string | null;
    second?: string | null;
    third?: string[];
    time_s?: number;
    rounds: BracketMatch[][];
};

const W = 116; // a pair's box
const GAP = 26; // between two rounds' columns
const ROW = 40; // a pair's height with the space under it
const OV_H = 152; // the overview's height

/** A round said by its pairs: the Final, the Semifinals, the Quarterfinals, else the Round of 16, 32 or 64. */
export const roundName = (pairs: number) =>
    pairs === 1 ? "Final" : pairs === 2 ? "Semifinals" : pairs === 4 ? "Quarterfinals" : `Round of ${pairs * 2}`;
/** Coins said short, as a chip says a pot: 800, 12.5K, 1M. */
export const coins = (n: number) =>
    n >= 1e6 ? `${+(n / 1e6).toFixed(1)}M` : n >= 1e3 ? `${+(n / 1e3).toFixed(1)}K` : `${n}`;

/** The pairs in the order a whole-tournament replay plays them: round by round, those decided without a fight (a bye,
 *  a walkover) first, then the fought ones as they ended, then those still to play. */
export function playOrder(b: Bracket): [number, number][] {
    const out: [number, number][] = [];
    b.rounds.forEach((ms, r) => {
        const key = (m: BracketMatch) => (!m.decided ? 2 : m.at == null ? 0 : 1);
        ms.map((m, i) => [m, i] as [BracketMatch, number])
            .sort(([x, i], [y, j]) => key(x) - key(y) || (x.at ?? 0) - (y.at ?? 0) || i - j)
            .forEach(([, i]) => out.push([r, i]));
    });
    return out;
}

type State = "done" | "live" | "todo";
/** Where the bracket was dragged to, kept while the page is open: each tournament's opens there. */
const placed: Dragged = {};

export function BracketPanel(props: { bracket: Bracket; watching?: string; pick: (m: BracketMatch) => void }): JSX.Element {
    const { bracket: b, watching, pick } = props;
    const [open, setOpen] = useState(!PHONE); // a phone's screen is narrower than the bracket: its header until opened
    // where this tournament's overview frame was put, and the match the slider is held over
    const [view, setView] = useState<{ of: string; r: number; start: number }>();
    const [held, setHeld] = useState<number>();
    const drag = useDrag(placed);
    const n = b.seats;
    const R = b.rounds.length;
    const order = playOrder(b);
    const at = order.findIndex(([r, i]) => b.rounds[r][i].id != null && b.rounds[r][i].id === watching);
    // where the replay is: the pair it plays; with none (its link not yet one of the pairs) the first still to play
    const w = at >= 0 ? at : order.findIndex(([r, i]) => !b.rounds[r][i].decided);
    const pos = new Map(order.map(([r, i], k) => [`${r}/${i}`, k]));
    const state = (r: number, i: number): State => {
        const k = pos.get(`${r}/${i}`)!;
        if (k === w && at >= 0) return "live";
        return b.rounds[r][i].decided && (w < 0 || k < w) ? "done" : "todo";
    };
    const [cur, curIdx] = w >= 0 ? order[w] : [R - 1, 0];
    const pairs = (r: number) => n >> (r + 1);

    // a side as the box says it: known once the pair that sends it through is decided (the first round's from the seats)
    const side = (r: number, i: number, s: "a" | "b") => {
        const m = b.rounds[r][i];
        if (r === 0 || state(r - 1, 2 * i + (s === "a" ? 0 : 1)) === "done") return m[s] ? shortName(m[s]) : m.decided || r === 0 ? "bye" : null;
        return null;
    };

    const focus = n > 8;
    const looked = focus && view && view.of === b.id ? view : undefined;
    const c0 = focus ? (looked ? looked.r : cur) : 0;
    const cols = Math.min(3, R - c0);
    const start = focus ? (looked ? looked.start : Math.floor(curIdx / 4) * 4) : 0;
    // the overview under the pointer: its round's column, and the four pairs of it around that height
    const look = (e: React.PointerEvent<HTMLDivElement>) => {
        const box = e.currentTarget.getBoundingClientRect();
        const r = Math.max(0, Math.min(R - 1, Math.floor((e.clientX - box.left) / 12)));
        const i = Math.max(0, Math.min(pairs(r) - 1, Math.floor(((e.clientY - box.top) / OV_H) * pairs(r))));
        setView({ of: b.id, r, start: Math.floor(i / 4) * 4 });
    };
    const shown = (c: number) => (focus ? Math.min(4 >> c, pairs(c0 + c)) : pairs(c0 + c));
    const heads: JSX.Element[] = [];
    const lines: JSX.Element[] = [];
    const nodes: JSX.Element[] = [];
    const ys: number[][] = [];
    for (let c = 0; c < cols; c++) {
        const r = c0 + c;
        const first = start >> c;
        heads.push(
            <span key={c} className={"bk-head" + (r === cur ? " on" : "")} style={{ left: c * (W + GAP) }}>
                {roundName(pairs(r))}
            </span>,
        );
        ys.push([]);
        for (let k = 0; k < shown(c); k++) {
            const i = first + k;
            const m = b.rounds[r][i];
            const st = state(r, i);
            const y = c === 0 ? k * ROW : (ys[c - 1][2 * k] + ys[c - 1][2 * k + 1]) / 2;
            ys[c].push(y);
            const won = (s: "a" | "b") => st === "done" && m.winner != null && m[s] === m.winner && (s === "a" || m.a !== m.b);
            const line = (s: "a" | "b") => {
                const name = side(r, i, s);
                const lost = st === "done" && !won(s);
                const withdrew = lost && m.walkover && name && name !== "bye";
                const cls = st === "live" ? "" : st === "todo" ? (name ? " wait" : " none") : won(s) ? "" : " lost";
                return (
                    <span className={"bk-side" + cls + (withdrew ? " withdrew" : "")}>
                        <span className="bk-name">{withdrew ? `${name}, withdrew` : name ?? "—"}</span>
                        <span className="bk-hp">{won(s) && !m.walkover && m.left != null ? m.left : ""}</span>
                    </span>
                );
            };
            nodes.push(
                <button
                    type="button"
                    disabled={!m.id}
                    key={`${r}/${i}`}
                    className={"bk-match " + st + (m.id ? " fought" : "")}
                    style={{ left: c * (W + GAP), top: y }}
                    title={m.id ? `Watch: ${m.title}` : undefined}
                    onClick={() => {
                        if (!m.id) return;
                        setView(undefined);
                        pick(m);
                    }}
                >
                    {line("a")}
                    {line("b")}
                </button>,
            );
            if (c > 0) {
                const x0 = (c - 1) * (W + GAP) + W;
                const y1 = ys[c - 1][2 * k] + 17;
                const y2 = ys[c - 1][2 * k + 1] + 17;
                const lc = (j: number) => (state(r - 1, 2 * i + j) === "done" ? "#ff981f" : "#5d5447");
                lines.push(
                    <div key={`${r}/${i}/a`} className="bk-line" style={{ left: x0, top: y1, width: 13, height: 1, background: lc(0) }} />,
                    <div key={`${r}/${i}/b`} className="bk-line" style={{ left: x0, top: y2, width: 13, height: 1, background: lc(1) }} />,
                    <div key={`${r}/${i}/v`} className="bk-line" style={{ left: x0 + 13, top: y1, width: 1, height: y2 - y1 + 1 }} />,
                    <div key={`${r}/${i}/h`} className="bk-line" style={{ left: x0 + 13, top: y + 17, width: 13, height: 1 }} />,
                );
            }
        }
    }
    const tree = useRef<HTMLDivElement>(null);
    useEffect(() => {
        const el = tree.current;
        if (!el) return;
        const active = el.querySelector<HTMLElement>(".bk-match.live");
        el.scrollLeft = active && !looked ? active.offsetLeft : 0;
    }, [open, watching, looked]);
    const treeW = cols * W + (cols - 1) * GAP;
    const treeH = shown(0) * ROW - ROW + 34;

    // the overview of a big bracket: a bar a pair, a column a round, framed where the detail is
    const bars: JSX.Element[] = [];
    for (let r = 0; focus && r < R; r++) {
        const slot = OV_H / pairs(r);
        for (let i = 0; i < pairs(r); i++) {
            const st = state(r, i);
            bars.push(
                <div
                    key={`${r}/${i}`}
                    className={"bk-bar " + st}
                    style={{ left: r * 12, top: Math.round(i * slot + slot * 0.15), height: Math.max(1, Math.round(slot * 0.7)) }}
                />,
            );
        }
    }
    const slot0 = OV_H / pairs(c0);
    const frame = {
        left: c0 * 12 - 2,
        top: Math.round(start * slot0) - 2,
        width: Math.min(3, R - c0) * 12 + 1,
        height: Math.round(Math.min(4, pairs(c0)) * slot0) + 4,
    };

    // the slider runs over the matches that were fought (a bye or a walkover has nothing to watch): the one under the
    // pointer while it is held, played on release
    const fought = order.map(([r, i]) => b.rounds[r][i]).filter((m) => m.id);
    const total = fought.length;
    const now = fought.findIndex((m) => m.id === watching);
    const k = held ?? (now >= 0 ? now : total);
    const share = total > 1 ? Math.min(k, total - 1) / (total - 1) : 1;
    const over = (e: React.PointerEvent<HTMLDivElement>) => {
        const box = e.currentTarget.getBoundingClientRect();
        return Math.max(0, Math.min(total - 1, Math.round(((e.clientX - box.left) / box.width) * (total - 1))));
    };
    const seek = (j: number) => {
        const to = fought[j];
        if (!to) return;
        setView(undefined);
        if (to.id !== watching) pick(to);
    };
    const then = c0 + cols < R ? `Then ${Array.from({ length: R - c0 - cols }, (_, j) => roundName(pairs(c0 + cols + j))).join(", then the ")}` : "";
    const stage = w >= 0 ? roundName(pairs(cur)) + (pairs(cur) > 1 ? ` · ${curIdx + 1}` : "") : b.winner ? `${shortName(b.winner)} won` : "";
    return (
        <section ref={drag.ref} className="bk-panel" aria-label="Tournament bracket" style={{ width: open ? (focus ? 84 : 0) + treeW + 20 : undefined, ...drag.style }}>
            <div className="bk-top" {...drag.head}>
                <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M4 2h8v3a4 4 0 0 1-8 0zM4 3H1.5v1.5A2.5 2.5 0 0 0 4 7M12 3h2.5v1.5A2.5 2.5 0 0 1 12 7M8 9v3M5 14h6" fill="none" stroke="#ffcc00" strokeWidth="1.6" />
                </svg>
                <span className="bk-title">Tournament</span>
                {b.kit && <span className="bk-chip">{b.kit}</span>}
                <span className="bk-chip seats">{n} seats</span>
                {!!b.pot && <span className="bk-chip pot">{coins(b.pot)} pot</span>}
                <span className="bk-stage">{stage}</span>
                <button type="button" className="bk-fold" aria-label={open ? "Hide the bracket" : "Show the bracket"} onClick={() => setOpen(!open)}>
                    {open ? "–" : "+"}
                </button>
            </div>
            {open && (
                <>
                    <div className="bk-body">
                        {focus && (
                            <div className="bk-overview">
                                <span className="bk-all">All {n}</span>
                                <div
                                    className="bk-map"
                                    role="img"
                                    aria-label="The whole bracket: played, being watched, still to play; press or drag to look around it"
                                    style={{ position: "relative", width: 72, height: OV_H }}
                                    onPointerDown={(e) => {
                                        e.currentTarget.setPointerCapture(e.pointerId);
                                        look(e);
                                    }}
                                    onPointerMove={(e) => e.buttons & 1 && look(e)}
                                >
                                    {bars}
                                    <div className="bk-frame" style={frame} />
                                </div>
                            </div>
                        )}
                        <div className="bk-tree" ref={tree}>
                            <div style={{ position: "relative", height: 16, width: treeW }}>{heads}</div>
                            <div style={{ position: "relative", width: treeW, height: treeH }}>
                                {lines}
                                {nodes}
                            </div>
                        </div>
                    </div>
                    <div className="bk-progress">
                        <div
                            role="slider"
                            tabIndex={0}
                            aria-label="The match being watched"
                            aria-valuemin={1}
                            aria-valuemax={total}
                            aria-valuenow={Math.min(k + 1, total)}
                            className="bk-track"
                            onPointerDown={(e) => {
                                e.currentTarget.setPointerCapture(e.pointerId);
                                setHeld(over(e));
                            }}
                            onPointerMove={(e) => held != null && setHeld(over(e))}
                            onPointerUp={(e) => {
                                if (held == null) return;
                                setHeld(undefined);
                                seek(over(e));
                            }}
                            onPointerCancel={() => setHeld(undefined)}
                            onKeyDown={(e) => {
                                const d = e.key === "ArrowRight" ? 1 : e.key === "ArrowLeft" ? -1 : 0;
                                if (d) seek(now >= 0 ? now + d : d > 0 ? 0 : total - 1);
                            }}
                        >
                            <div className="bk-done" style={{ width: `${Math.round(share * 100)}%` }} />
                            <div className="bk-now" style={{ left: `${Math.round(share * 100)}%` }} />
                        </div>
                        <span className="bk-count">
                            Match {Math.min(k + 1, total)} of {total}
                        </span>
                    </div>
                    {then && <div className="bk-then">{then}</div>}
                </>
            )}
        </section>
    );
}
