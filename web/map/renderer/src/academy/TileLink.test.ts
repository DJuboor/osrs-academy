import { ProjectionType } from "../mapviewer/Camera";
import { MapViewerRenderer } from "../mapviewer/MapViewerRenderer";
import { LiveMap } from "./LiveMap";

// the renderers, which only a browser can load
jest.mock("../mapviewer/webgl/WebGLMapViewerRenderer", () => ({ WebGLMapViewerRenderer: class {} }));
jest.mock("./Players", () => ({ Players: class {} }));

test("a tile's link opens over that tile where the camera may not go as high as it starts, as on a phone", () => {
    const pos = [3200, -26, 3200];
    const camera = {
        pos, pitch: -245, yaw: 1862, projectionType: ProjectionType.PERSPECTIVE,
        getPosX: () => pos[0], getPosY: () => pos[1], getPosZ: () => pos[2],
    };
    const renderer = {
        mapViewer: { camera }, minCameraHeight: 2, maxCameraHeight: 14.8, lastCameraGroundY: 0,
        getGroundHeight: () => undefined,
        clampCameraHeight: MapViewerRenderer.prototype.clampCameraHeight,
    };
    const live = { camera, renderer, unfollow: () => undefined, jump: () => undefined } as any;
    LiveMap.prototype.lookOver.call(live, 2964.5, 3380.5);
    renderer.clampCameraHeight(); // as each frame does
    const [x, z] = LiveMap.prototype.lookAt.call(live);
    expect(x).toBeCloseTo(2964.5);
    expect(z).toBeCloseTo(3380.5);
});
