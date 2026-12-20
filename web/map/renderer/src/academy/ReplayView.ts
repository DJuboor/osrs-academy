/** Bits 0..3 mirror the map's four model planes. An explicit selection survives camera changes. */
export function throughFloor(top: number): number {
    return (1 << (top + 1)) - 1;
}

export function onFloor(mask: number, level: number): boolean {
    return (mask & (1 << level)) !== 0;
}

// A closed leaf's cache model blocks the doorway. Remove only that model while the passage is open.
// The two main gates use different pairs of IDs. Lookup includes the tile to leave all other gates alone.
export function openPassages(doors: number): number[][] {
    const swap: number[][] = [];
    for (const [bit, x, y] of [[0, 2426, 3088], [0, 2427, 3088], [1, 2373, 3119], [1, 2372, 3119]]) {
        if (doors & (1 << bit)) for (const id of [4423, 4424, 4427, 4428]) swap.push([x, y, 0, id, -1]);
    }
    if (doors & 4) swap.push([2415, 3073, 0, 4465, -1]);
    if (doors & 8) swap.push([2385, 3134, 0, 4467, -1]);
    return swap;
}

/** Release on a primary click or tap. Orbit drags, pinch gestures and cancelled presses keep the camera attached. */
export function onSceneTap(canvas: HTMLCanvasElement, release: () => void): () => void {
    let start: PointerEvent | undefined;
    const down = (e: PointerEvent) => { start = e.isPrimary && e.button === 0 ? e : undefined; };
    const cancel = () => { start = undefined; };
    const move = (e: PointerEvent) => {
        if (start && Math.hypot(e.clientX - start.clientX, e.clientY - start.clientY) > 6) cancel();
    };
    const up = (e: PointerEvent) => {
        move(e);
        if (start && e.pointerId === start.pointerId && e.timeStamp - start.timeStamp <= 600) release();
        cancel();
    };
    canvas.addEventListener("pointerdown", down);
    canvas.addEventListener("pointermove", move);
    canvas.addEventListener("pointerup", up);
    canvas.addEventListener("pointercancel", cancel);
    return () => {
        canvas.removeEventListener("pointerdown", down);
        canvas.removeEventListener("pointermove", move);
        canvas.removeEventListener("pointerup", up);
        canvas.removeEventListener("pointercancel", cancel);
    };
}
