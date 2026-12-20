import type { ReplayBody } from "./Replay";

/** A duel records character names and the ladder records entrant names. The two seat orders can differ. */
export function duelLabels({ a, b, winner, league }: ReplayBody): Record<string, string> | undefined {
    if (league?.source !== "tournament" && league?.source !== "ladder") return;
    if (!a || !b || !league.a || !league.b || !winner || !league.winner) return;
    if (winner !== a && winner !== b) return;
    if (league.winner !== league.a && league.winner !== league.b) return;
    const loser = league.winner === league.a ? league.b : league.a;
    return { [winner]: league.winner, [winner === a ? b : a]: loser };
}

export function kitLabel(arena?: string, kit?: string): string {
    if (arena?.startsWith("duel-byok") || kit?.toLowerCase() === "byok") {
        const budget = arena?.split("/")[1]?.toUpperCase();
        return !budget ? "BYOK" : "BYOK · " + (budget === "MAX" ? "Max" : "<" + budget);
    }
    if (!kit) return arena === "duel-kits" ? "Fixed kits" : "";
    const preset = kit.replace(/ kits$/i, "").replace(/_/g, " ");
    const label = /^(nh|f2p)$/i.test(preset) ? preset.toUpperCase() : preset.replace(/^./, c => c.toUpperCase());
    return arena === "duel-kits" ? "Fixed · " + label : label;
}
