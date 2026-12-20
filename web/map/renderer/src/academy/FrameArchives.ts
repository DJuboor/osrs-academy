// Build 530 loads an entire frame archive per lookup. A missing skeleton prevents the loader
// from caching the result, so share probes across looks only until the next fetch.
export function probeFrames(frames: number[], archives: Set<number>, probe: (frame: number) => void): void {
    for (const frame of frames) {
        const id = frame >> 16;
        if (archives.has(id)) continue;
        archives.add(id);
        probe(frame);
    }
}
