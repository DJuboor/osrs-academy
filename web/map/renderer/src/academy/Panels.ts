// academy: which of a replay's panels are shown (the health box, the log), kept between visits. The stats window keeps
// its own, with its place (GameWindow).
import { useEffect, useState } from "react";

export type Panel = "health" | "log";
const KEY = "academy.panels";
const shown: Record<Panel, boolean> = { health: false, log: true };
try {
    Object.assign(shown, JSON.parse(localStorage.getItem(KEY) || "{}"));
} catch { /* storage disabled */ }
const watching = new Set<() => void>();

export function togglePanel(p: Panel): void {
    shown[p] = !shown[p];
    try { localStorage.setItem(KEY, JSON.stringify(shown)); } catch { /* storage disabled */ }
    watching.forEach((f) => f());
}

/** Whether [p] is shown, everywhere it is drawn or switched from. */
export function usePanel(p: Panel): boolean {
    const [, redraw] = useState(0);
    useEffect(() => {
        const f = () => redraw((n) => n + 1);
        watching.add(f);
        return () => void watching.delete(f);
    }, []);
    return shown[p];
}
