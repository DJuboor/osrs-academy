import { TextureLoader } from "../texture/TextureLoader";
import { ModelData } from "./ModelData";

/** One face, its texture laid by a mapping of [type]: 0 flat, 1-3 wrapped round a shape. */
function face(type: number): ModelData {
    const m = new ModelData();
    m.verticesCount = m.usedVertexCount = 3;
    m.verticesX = Int32Array.of(0, 100, 0);
    m.verticesY = Int32Array.of(0, 0, 100);
    m.verticesZ = Int32Array.of(0, 0, 0);
    m.faceCount = 1;
    m.indices1 = Int32Array.of(0);
    m.indices2 = Int32Array.of(1);
    m.indices3 = Int32Array.of(2);
    m.faceColors = Uint16Array.of(924);
    m.faceTextures = Int16Array.of(325);
    m.textureCoords = Int8Array.of(0);
    m.textureFaceCount = 1;
    m.textureRenderTypes = Int8Array.of(type);
    m.textureMappingP = Int16Array.of(0);
    m.textureMappingM = Int16Array.of(1);
    m.textureMappingN = Int16Array.of(2);
    m.textureScaleX = m.textureScaleY = m.textureScaleZ = Int32Array.of(128);
    m.textureRotation = m.textureDirection = Int8Array.of(0);
    m.textureSpeed = m.textureTransU = m.textureTransV = Int32Array.of(0);
    return m;
}
const loader = { isSd: () => true } as unknown as TextureLoader;

test("a texture wrapped round a shape is drawn as the face's own colour, as the client's SoftwareModel does", () => {
    const lit = (type: number) => face(type).light(loader, 64, 850, -30, -50, -30);
    expect(lit(0).faceTextures![0]).toBe(325);
    for (const type of [1, 2, 3]) {
        const m = lit(type);
        expect(m.faceTextures![0]).toBe(-1);
        expect(m.faceColors1[0] & 0xff80).toBe(924 & 0xff80);
    }
});
