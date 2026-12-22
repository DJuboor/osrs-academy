import { useEffect, useMemo, useRef, useState } from "react";
import type { Game, Team } from "./Game";
import type { Frame, Replay } from "./Replay";

type Layer = { west: number; east: number; south: number; north: number };
const floorOf = (castle: boolean, y: number, z: number) => castle && y > 9000 ? -1 : z;
const floorName = (z: number) => z < 0 ? "Under" : ["Ground", "1", "2", "Top"][z]; // as the replay's Floor row

/** Use the same extent for both teams and every time window. Ignore spectators and pets. */
export function movementBounds(frames: Frame[], teams: Team[], castle: boolean, game?: Pick<Game, "down">): Map<number, Layer> {
    const seats = new Set(teams.flatMap(t => t.seats));
    const layers = new Map<number, Layer>();
    for (let i = 0; i < frames.length; i++) for (const e of frames[i].e) {
        if (!e || !seats.has(e.n) || game?.down(e.n, i)) continue;
        const { x, y, z } = e;
        const floor = floorOf(castle, y, z);
        const l = layers.get(floor);
        if (!l) layers.set(floor, { west: x, east: x, south: y, north: y });
        else {
            l.west = Math.min(l.west, x);
            l.east = Math.max(l.east, x);
            l.south = Math.min(l.south, y);
            l.north = Math.max(l.north, y);
        }
    }
    return layers;
}

/** One visit per visible player per recorded tick. Never trace a straight line across a teleport or respawn. */
export function movement(frames: Frame[], team: Team, castle: boolean, floor: number, from: number, to: number, game?: Pick<Game, "down">) {
    const seats = new Set(team.seats);
    const cells = new Map<number, number>();
    let peak = 0, players = 0;
    const positions: number[] = [];
    for (let i = from; i <= to; i++) {
        for (const e of frames[i].e) {
            if (!e || !seats.has(e.n) || game?.down(e.n, i) || floorOf(castle, e.y, e.z) !== floor) continue;
            const key = e.x * 65536 + e.y;
            const count = (cells.get(key) ?? 0) + 1;
            peak = Math.max(peak, count);
            cells.set(key, count);
            players++;
            if (i === to) positions.push(key);
        }
    }
    let cluster = 0;
    for (const p of positions) {
        const nearby = positions.filter(q => Math.abs((p >>> 16) - (q >>> 16)) <= 1 && Math.abs((p & 65535) - (q & 65535)) <= 1);
        cluster = Math.max(cluster, nearby.length);
    }
    return { cells, peak, players, cluster };
}

export function ReplayHeatmap({ replay }: { replay: Replay }) {
    const [side, setSide] = useState(0);
    const [span, setSpan] = useState(100);
    const [floor, setFloor] = useState(0);
    const canvas = useRef<HTMLCanvasElement>(null);
    const { frames, teams, i, game } = replay;
    const castle = replay.body?.task === "castle-wars";
    const levels = useMemo(() => movementBounds(frames, teams, castle, game), [frames, teams, castle, game]);
    const level = levels.has(floor) ? floor : levels.keys().next().value ?? 0;
    const bounds = levels.get(level);
    const team = teams[side] ?? teams[0];
    const from = span ? Math.max(0, i - span + 1) : 0;
    const { cells, peak, players, cluster } = useMemo(
        () => movement(frames, team, castle, level, from, i, game), [frames, team, castle, level, from, i, game],
    );
    useEffect(() => {
        const ctx = canvas.current?.getContext("2d");
        if (!ctx || !bounds) return;
        const { west, east, north, south } = bounds;
        const w = east - west + 1, h = north - south + 1;
        const size = 480;
        const step = (size - 16) / Math.max(w, h);
        ctx.clearRect(0, 0, size, size);
        const max = Math.log1p(peak);
        for (const [key, count] of cells) {
            const x = (key >>> 16) - west, y = north - (key & 65535);
            const intensity = Math.log1p(count) / max;
            ctx.fillStyle = intensity > 0.75 ? "#ffda79" : team.colour;
            ctx.globalAlpha = 0.25 + 0.75 * intensity;
            ctx.fillRect((size - w * step) / 2 + x * step, (size - h * step) / 2 + y * step, Math.ceil(step), Math.ceil(step));
        }
        ctx.globalAlpha = 1;
    }, [bounds, cells, peak, team]);
    if (!bounds) return null;
    return <section className="rp-heat rs-border rs-background" aria-label="Movement heatmap">
        <div className="rp-tool-row">
            {teams.map((t, n) => <button type="button" key={n} className="live-button" aria-pressed={side === n}
                    style={{ color: t.colour }} onClick={() => setSide(n)}>{replay.nameOf(t.name)}</button>)}
        </div>
        {levels.size > 1 && <div className="rp-tool-row">
            {[...levels.keys()].sort((a, b) => a - b).map(z => <button type="button" key={z} className="live-button"
                aria-pressed={level === z} onClick={() => setFloor(z)}>{floorName(z)}</button>)}
        </div>}
        <div className="rp-tool-row">
            {[100, 500, 0].map(n => <button type="button" key={n} className="live-button"
                aria-pressed={span === n} onClick={() => setSpan(n)}>{n ? n + " ticks" : "All"}</button>)}
        </div>
        <div>Ticks {from}–{i} · {cells.size} tiles · North ↑</div>
        <canvas width="480" height="480" ref={canvas} aria-label={team.name + " activity, north up"} />
        <div title="One count per player on the tile per tick. Brightest tiles have the most activity.">
            {players ? <>Busiest tile · <strong>{peak}</strong> player-ticks</> : "No players here in this period"}
        </div>
        <div title="Largest group within one tile of a teammate including the centre player, on the current tick.">
            Largest 3×3 group now · {cluster}
        </div>
    </section>;
}
