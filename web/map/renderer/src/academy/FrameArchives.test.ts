import { probeFrames } from "./FrameArchives";

test("looks share animation archive probes and retry after the fetch", () => {
    const batch = new Set<number>();
    const frames: number[] = [];
    const read = (frame: number) => frames.push(frame);
    probeFrames([0x10002, 0x10003, 0x20002], batch, read);
    probeFrames([0x20003, 0x30001], batch, read);
    probeFrames([0x10002], new Set(), read);
    expect(frames).toEqual([0x10002, 0x20002, 0x30001, 0x10002]);
});
