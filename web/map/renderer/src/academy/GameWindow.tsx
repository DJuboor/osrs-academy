// academy: the map's game window: a team game's own numbers in one place (Game.sheet: its score, players, kills, flags,
// clock), a column a side, small beside the fight, in a replay and, as far as the feed carries them, on the live map. Moved
// by its title bar, closed by its x and opened again by its button (a replay's Stats), both kept between visits.
import { useState, useEffect } from "react";

import { PHONE } from "./Entity";
import type { Cell, Sheet } from "./Game";
import { Dragged, useDrag } from "./ReplayPanels";

const KEY = "academy.game"; // its place and whether it is closed, kept between visits
const read = (): { at?: { x: number; y: number }; closed?: boolean } => {
    try {
        return JSON.parse(localStorage.getItem(KEY) || "{}") || {};
    } catch {
        return {};
    }
};
const was = read();
let closed = was.closed ?? PHONE; // a phone starts on the fight: the window covers half of it
const write = () => {
    try { localStorage.setItem(KEY, JSON.stringify({ at: place.at, closed })); } catch { /* storage disabled */ }
};
const place: Dragged = { at: was.at && Number.isFinite(was.at.x) && Number.isFinite(was.at.y) ? was.at : undefined, keep: write };
const watching = new Set<() => void>();
const setClosed = (c: boolean) => {
    closed = c;
    write();
    watching.forEach((f) => f());
};
/** Whether the window is closed, everywhere it is shown or opened from. */
function useClosed(): boolean {
    const [, redraw] = useState(0);
    useEffect(() => {
        const f = () => redraw((n) => n + 1);
        watching.add(f);
        return () => void watching.delete(f);
    }, []);
    return closed;
}

/** Opens and closes the window. */
export function GameButton({ label = "Game" }: { label?: string }): JSX.Element {
    const shut = useClosed();
    return (
        <button type="button" className={"live-button" + (shut ? "" : " on")} title={`${shut ? "Show" : "Hide"} the game's numbers`} aria-pressed={!shut} onClick={() => setClosed(!shut)}>
            {label}
        </button>
    );
}

/** The window: the game and its clock or round over a column a side, each side's name in its colour. */
export function GameWindow({ sheet, nameOf, colourOf, follow }: { sheet: Sheet; follow: (who: string) => void; nameOf: (who: string) => string; colourOf: (who: string) => string }): JSX.Element | null {
    const shut = useClosed();
    const drag = useDrag(place);
    if (shut) return null;
    const cell = (c: Cell, k: number) => (
        <td key={k} title={c.title} style={c.colour ? { color: c.colour } : undefined}>
            {c.who ? (
                <button type="button" className="gw-carrier" title={`Follow ${nameOf(c.who)}`} onClick={() => follow(c.who!)}>
                    {c.icon && <img src={`/sprite/item/${c.icon}.png`} alt="" draggable={false} />}
                    {c.text}
                    <span className="gw-who" style={{ color: colourOf(c.who) }}>{nameOf(c.who)}</span>
                </button>
            ) : (
                <>{c.icon && <img src={`/sprite/item/${c.icon}.png`} alt="" draggable={false} />}{c.text}</>
            )}
        </td>
    );
    return (
        <div className="gw rs-border rs-background" role="dialog" aria-label={sheet.title} ref={drag.ref} style={drag.style}>
            <div className="gw-head" title="Drag to move" {...drag.head}>
                <span className="gw-title">{sheet.title}</span>
                <span className="gw-time">{sheet.head}</span>
                <span className="info-close" aria-label="Close" onClick={() => setClosed(true)}>
                    x
                </span>
            </div>
            <table>
                {sheet.sides.length > 0 && (
                    <thead>
                        <tr>
                            <td />
                            {sheet.sides.map((s, k) => (
                                <th key={k} style={{ color: s.colour }}>
                                    {nameOf(s.name)}
                                </th>
                            ))}
                        </tr>
                    </thead>
                )}
                <tbody>
                    {sheet.rows.map((r, k) => (
                        <tr key={k}>
                            <th className="gw-label" style={r.who ? { color: colourOf(r.who) } : undefined}>
                                {r.who ? nameOf(r.who) : r.label}
                            </th>
                            {r.cells.map(cell)}
                        </tr>
                    ))}
                </tbody>
            </table>
        </div>
    );
}
