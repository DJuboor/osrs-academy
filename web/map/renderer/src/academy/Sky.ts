// academy: the sky as the RT4 client draws it. The GL client clears the screen to the fog colour of the camera's chunk
// (FogManager.updateAtmosphere, GlRenderer.clearColorAndDepthBuffers), and a map square's terrain file carries that
// colour after its tiles: an occlusion block (129, then one entry a plane), then entries of 0 (an Environment) or 1
// (lights, the rest of the file) (SceneGraph.readTerrain, Environment's constructor). A square without one takes the
// client's default fog, 0xC8C0A8.
import { ByteBuffer } from "../rs/io/ByteBuffer";

export const DEFAULT_FOG = 13156520;

/** The fog colour (0xRRGGBB) a map square's terrain file gives its chunks, the default where it gives none. */
export function fogOf(data: Int8Array): number {
    const b = new ByteBuffer(data);
    for (let i = 0; i < 4 * 64 * 64; i++) {
        for (;;) {
            const op = b.readUnsignedByte();
            if (op === 0) break;
            if (op === 1) {
                b.readUnsignedByte();
                break;
            }
            if (op <= 49) b.readUnsignedByte();
        }
    }
    while (b.offset < data.length) {
        if (b.readUnsignedByte() !== 129) {
            b.offset--;
            break;
        }
        for (let level = 0; level < 4; level++) if (b.readByte() === 1) b.offset += 256;
    }
    while (b.offset < data.length) {
        if (b.readUnsignedByte() !== 0) break; // lights: no environment after them
        const flag = b.readUnsignedByte();
        if (flag & 0x1) b.readInt(); // screen colour
        if (flag & 0x2) b.readUnsignedShort(); // ambient
        if (flag & 0x4) b.readUnsignedShort(); // light 0
        if (flag & 0x8) b.readUnsignedShort(); // light 1
        if (flag & 0x10) b.offset += 6; // light position
        if (flag & 0x20) return b.readInt() & 0xffffff;
        return DEFAULT_FOG;
    }
    return DEFAULT_FOG;
}
