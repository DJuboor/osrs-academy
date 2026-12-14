import { mat4, vec4 } from "gl-matrix";
import { Schema } from "leva/dist/declarations/src/types";

import { Renderer } from "../components/renderer/Renderer";
import { SceneBuilder } from "../rs/scene/SceneBuilder";
import { DEGREES_TO_RADIANS, RS_TO_RADIANS } from "../rs/MathConstants";
import { clamp } from "../util/MathUtil";
import { ProjectionType } from "./Camera";
import { getAxisDeadzone } from "./InputManager";
import { MapManager, MapSquare } from "./MapManager";
import { MapViewer } from "./MapViewer";
import { MapViewerRendererType } from "./MapViewerRenderers";

// academy (from rs-world): the automatic render distance, in tiles: base + per tile of camera height above the ground,
// clamped, and eased so the fog edge doesn't jump when the ground under the camera changes.
export const AUTO_RENDER_DISTANCE_BASE = 48;
export const AUTO_RENDER_DISTANCE_PER_HEIGHT = 3.25;
const AUTO_RENDER_DISTANCE_EASE_MS = 250;
// academy: a two-finger orbit keeps the camera looking down, between these pitches
const ORBIT_MIN_PITCH = -500;
const ORBIT_MAX_PITCH = -16;
// academy: a mouse drag or the arrow keys tilt within the game client's own pitches (128 to 383 of 2048), and the arrows
// turn and tilt at these rates (camera units a second)
const GAME_MIN_PITCH = -383;
const GAME_MAX_PITCH = -128;
// the client's arrow keys (GameShell.mainInputLoop): calcRenderDelta(24) of yaw and (18) of pitch a frame, 24 x 24 and 18 x 18 a second
const ARROW_YAW_PER_SEC = 576;
const ARROW_PITCH_PER_SEC = 324;
const viewInverse = mat4.create();
const rayNear = vec4.create();
const rayFar = vec4.create();

export abstract class MapViewerRenderer<T extends MapSquare = MapSquare> extends Renderer {
    abstract type: MapViewerRendererType;

    // academy: the render distance follows the zoom (updateRenderDistance) when on, within these bounds
    autoRenderDistance: boolean = false;
    autoRenderDistanceMin: number = 64;
    autoRenderDistanceMax: number = 512;
    // Last known ground height under the camera (fine units), for when that map isn't loaded.
    private lastCameraGroundY: number = 0;
    // academy: the camera's height above the ground under it (tiles) stays within these (clampCameraHeight)
    minCameraHeight: number = 0;
    maxCameraHeight: number = Infinity;
    // academy: while set (the live map following someone), an orbit only turns the camera: the follow places it
    academyTurnOnly: boolean = false;

    mapManager: MapManager<T>;

    constructor(public mapViewer: MapViewer) {
        super();
        this.mapManager = new MapManager(
            mapViewer.workerPool.size * 2,
            this.queueLoadMap.bind(this),
        );
    }

    override async init() {
        this.mapViewer.inputManager.init(this.canvas);
    }

    override cleanUp(): void {
        this.mapViewer.inputManager.cleanUp();
    }

    initCache(): void {
        this.mapManager.init(
            this.mapViewer.mapFileIndex,
            SceneBuilder.fillEmptyTerrain(this.mapViewer.loadedCache.info),
        );
        // academy: no squares queued here around the camera's starting place: the first frame asks for those it looks
        // at, once the live map or a replay has put the camera there (else a replay's fight waits behind nine of Lumbridge's)
    }

    getControls(): Schema {
        return {};
    }

    queueLoadMap(mapX: number, mapY: number): void {}

    handleInput(deltaTime: number) {
        this.handleKeyInput(deltaTime);
        this.handleMouseInput();
        this.handleControllerInput(deltaTime);
        this.handleJoystickInput(deltaTime);

        const inputManager = this.mapViewer.inputManager;
        const panX = inputManager.getPanDeltaX();
        const panY = inputManager.getPanDeltaY();
        if (panX !== 0 || panY !== 0) {
            this.panCamera(panX, panY);
        }
    }

    // Mouse wheel on the free camera: fly along the view direction, or change the ortho zoom.
    // Positive deltas (scrolling towards the user) zoom out.
    handleWheelInput(wheelDelta: number) {
        if (wheelDelta === 0) {
            return;
        }
        const camera = this.mapViewer.camera;
        // academy: zoom toward the ground the view rests on (a pinch: toward the fingers): the camera slides along the
        // line to it, its height above that ground scaled (about 16% a wheel notch) and kept between its height limits
        const input = this.mapViewer.inputManager;
        const middle = () => this.groundAt(this.canvas.offsetWidth / 2, this.canvas.offsetHeight / 2);
        const target =
            camera.projectionType === ProjectionType.PERSPECTIVE
                ? input.isTouch
                    ? this.groundAt(input.wheelX, input.wheelY) ?? middle()
                    : middle()
                : undefined;
        if (target) {
            const height = Math.max(target[1] - camera.getPosY(), 0.01);
            const scale = clamp(height * Math.exp(wheelDelta * 0.0015), this.minCameraHeight, this.maxCameraHeight) / height;
            camera.pos[0] = target[0] + (camera.pos[0] - target[0]) * scale;
            camera.pos[1] = target[1] + (camera.pos[1] - target[1]) * scale;
            camera.pos[2] = target[2] + (camera.pos[2] - target[2]) * scale;
            camera.updated = true;
            camera.updatedPosition = true;
            return;
        }
        if (camera.projectionType === ProjectionType.ORTHO) {
            camera.orthoZoom = clamp(camera.orthoZoom * Math.exp(-wheelDelta * 0.0015), 1, 60);
            camera.updated = true;
        } else {
            let speedMult = this.mapViewer.cameraSpeed;
            if (this.mapViewer.inputManager.isShiftDown()) {
                speedMult *= 10;
            }
            // About 2 tiles per wheel notch.
            camera.move(0, 0, wheelDelta * 0.02 * speedMult, true);
        }
    }

    // A right drag on the free camera (one finger on a touch screen): slide the camera over the ground so the ground
    // follows the pointer.
    panCamera(deltaX: number, deltaY: number) {
        const camera = this.mapViewer.camera;
        // academy: the ground grabbed stays under the pointer: the camera moves by the ground between where the pointer
        // was and where it is, both on the level of the ground it was over
        const input = this.mapViewer.inputManager;
        const from = this.groundAt(input.mouseX - deltaX, input.mouseY - deltaY);
        const to = from && this.rayAt(input.mouseX, input.mouseY);
        if (camera.projectionType === ProjectionType.PERSPECTIVE && from && to) {
            const hit = this.planeHit(to, from[1]);
            const dx = from[0] - hit[0],
                dz = from[2] - hit[2];
            const far = Math.max(Math.hypot(dx, dz) / 32, 1); // near the horizon a pixel is many tiles: at most 32 a frame
            camera.pos[0] += dx / far;
            camera.pos[2] += dz / far;
            camera.updated = true;
            camera.updatedPosition = true;
            return;
        }
        // Ground distance per screen pixel up/down grows as the camera looks closer to level.
        const lookDown = Math.max(Math.sin(-camera.pitch * RS_TO_RADIANS), 0.2);
        let tilesPerPixel: number;
        if (camera.projectionType === ProjectionType.ORTHO) {
            const cssToDevice = this.canvas.width / Math.max(this.canvas.offsetWidth, 1);
            tilesPerPixel = (2 / camera.orthoZoom) * cssToDevice;
        } else {
            const groundY = this.getGroundHeight(camera.getPosX(), camera.getPosZ()) ?? 0;
            const height = Math.max(groundY / 128 - camera.getPosY(), 1);
            const depth = Math.min(height / lookDown, 256);
            const viewHeight = 2 * depth * Math.tan((camera.fov * DEGREES_TO_RADIANS) / 2);
            tilesPerPixel = viewHeight / Math.max(this.canvas.offsetHeight, 1);
        }
        camera.move(deltaX * tilesPerPixel, 0, (-deltaY * tilesPerPixel) / lookDown);
    }

    // academy: where the line from the camera through a point of the canvas (CSS pixels) meets the ground, in tiles
    // ([x, y, z], y down as the camera's), or undefined where it looks above the horizon
    groundAt(px: number, py: number): [number, number, number] | undefined {
        const d = this.rayAt(px, py);
        if (!d) return undefined;
        const camera = this.mapViewer.camera;
        let groundY = (this.getGroundHeight(camera.getPosX(), camera.getPosZ()) ?? this.lastCameraGroundY) / 128;
        let hit = this.planeHit(d, groundY);
        for (let i = 0; i < 2; i++) {
            groundY = (this.getGroundHeight(hit[0], hit[2]) ?? groundY * 128) / 128;
            hit = this.planeHit(d, groundY);
        }
        return hit;
    }

    // academy: the direction from the camera through a point of the canvas (CSS pixels), or undefined where it looks
    // above the horizon
    private rayAt(px: number, py: number): [number, number, number] | undefined {
        const camera = this.mapViewer.camera;
        const w = this.canvas.offsetWidth,
            h = this.canvas.offsetHeight;
        if (px < 0 || py < 0 || !w || !h || !mat4.invert(viewInverse, camera.viewProjMatrix)) return undefined;
        const nx = (px / w) * 2 - 1,
            ny = 1 - (py / h) * 2;
        vec4.transformMat4(rayNear, vec4.set(rayNear, nx, ny, -1, 1), viewInverse);
        vec4.transformMat4(rayFar, vec4.set(rayFar, nx, ny, 1, 1), viewInverse);
        const dx = rayFar[0] / rayFar[3] - rayNear[0] / rayNear[3],
            dy = rayFar[1] / rayFar[3] - rayNear[1] / rayNear[3],
            dz = rayFar[2] / rayFar[3] - rayNear[2] / rayNear[3];
        const len = Math.hypot(dx, dy, dz);
        return dy / len < 0.02 ? undefined : [dx / len, dy / len, dz / len];
    }

    // academy: where a ray from the camera meets the level y (tiles), at most 512 tiles off
    private planeHit(d: [number, number, number], y: number): [number, number, number] {
        const camera = this.mapViewer.camera;
        const t = Math.min(Math.max((y - camera.getPosY()) / d[1], 0), 512);
        return [camera.getPosX() + d[0] * t, y, camera.getPosZ() + d[2] * t];
    }

    // academy: a turn and tilt around the ground the view's middle rests on, as the game's camera circles what it looks
    // at ([game]: within the game's own pitches)
    orbitCamera(deltaYaw: number, deltaPitch: number, game: boolean = false) {
        const camera = this.mapViewer.camera;
        const pivot =
            this.academyTurnOnly || camera.projectionType !== ProjectionType.PERSPECTIVE
                ? undefined
                : this.groundAt(this.canvas.offsetWidth / 2, this.canvas.offsetHeight / 2);
        const distance = pivot ? Math.hypot(pivot[0] - camera.getPosX(), pivot[1] - camera.getPosY(), pivot[2] - camera.getPosZ()) : 0;
        camera.updateYaw(camera.yaw, deltaYaw);
        camera.pitch = game
            ? clamp(camera.pitch + deltaPitch, Math.min(GAME_MIN_PITCH, camera.pitch), Math.max(GAME_MAX_PITCH, camera.pitch))
            : clamp(camera.pitch + deltaPitch, ORBIT_MIN_PITCH, ORBIT_MAX_PITCH);
        camera.updated = true;
        if (!pivot) return;
        const yaw = (camera.yaw - 1024) * RS_TO_RADIANS;
        const pitch = camera.pitch * RS_TO_RADIANS;
        camera.pos[0] = pivot[0] + Math.cos(pitch) * Math.sin(yaw) * distance;
        camera.pos[1] = pivot[1] + Math.sin(pitch) * distance;
        camera.pos[2] = pivot[2] + Math.cos(pitch) * Math.cos(yaw) * distance;
        camera.updatedPosition = true;
    }

    // academy: the camera's height above the ground under it kept within minCameraHeight and maxCameraHeight
    clampCameraHeight() {
        const camera = this.mapViewer.camera;
        if (camera.projectionType !== ProjectionType.PERSPECTIVE) return;
        const ground = (this.getGroundHeight(camera.getPosX(), camera.getPosZ()) ?? this.lastCameraGroundY) / 128;
        const y = clamp(camera.pos[1], ground - this.maxCameraHeight, ground - this.minCameraHeight);
        if (y !== camera.pos[1]) {
            camera.pos[1] = y;
            camera.updated = true;
            camera.updatedPosition = true;
        }
    }

    // Ground height (fine units, negative is up) at a tile position, if that map is loaded.
    getGroundHeight(tileX: number, tileZ: number, level?: number): number | undefined {
        return undefined;
    }

    // Zooming out sees further: the render distance grows with the camera's height above the ground.
    updateRenderDistance(deltaTime: number) {
        const mapViewer = this.mapViewer;
        const camera = mapViewer.camera;
        const groundY = this.getGroundHeight(camera.getPosX(), camera.getPosZ());
        if (groundY !== undefined) {
            this.lastCameraGroundY = groundY;
        }
        const height = Math.max(this.lastCameraGroundY / 128 - camera.getPosY(), 0);
        const target = clamp(
            AUTO_RENDER_DISTANCE_BASE + height * AUTO_RENDER_DISTANCE_PER_HEIGHT,
            this.autoRenderDistanceMin,
            this.autoRenderDistanceMax,
        );
        const ease = 1 - Math.exp(-deltaTime / AUTO_RENDER_DISTANCE_EASE_MS);
        mapViewer.renderDistance += (target - mapViewer.renderDistance) * ease;
    }

    handleKeyInput(deltaTime: number) {
        const deltaTimeSec = deltaTime / 1000;

        const inputManager = this.mapViewer.inputManager;
        const camera = this.mapViewer.camera;

        let cameraSpeedMult = 1.0;
        if (inputManager.isShiftDown()) {
            cameraSpeedMult = 10.0;
        }
        if (inputManager.isKeyDown("Tab")) {
            cameraSpeedMult = 0.1;
        }

        // camera position controls
        let deltaX = 0;
        let deltaY = 0;
        let deltaZ = 0;

        const deltaPos = 16 * (this.mapViewer.cameraSpeed * cameraSpeedMult) * deltaTimeSec;
        const deltaHeight = 8 * (this.mapViewer.cameraSpeed * cameraSpeedMult) * deltaTimeSec;

        if (inputManager.isKeyDown("KeyW")) {
            // Forward
            deltaZ -= deltaPos;
        }
        if (inputManager.isKeyDown("KeyA")) {
            // Left
            deltaX += deltaPos;
        }
        if (inputManager.isKeyDown("KeyS")) {
            // Back
            deltaZ += deltaPos;
        }
        if (inputManager.isKeyDown("KeyD")) {
            // Right
            deltaX -= deltaPos;
        }
        if (inputManager.isKeyDown("KeyE") || inputManager.isKeyDown("KeyR")) {
            // Move up
            deltaY -= deltaHeight;
        }
        if (
            inputManager.isKeyDown("KeyQ") ||
            inputManager.isKeyDown("KeyC") ||
            inputManager.isKeyDown("KeyF")
        ) {
            // Move down
            deltaY += deltaHeight;
        }

        if (deltaX !== 0 || deltaZ !== 0) {
            camera.move(deltaX, 0, deltaZ);
        }
        // academy: the arrow keys turn and tilt the camera around what it looks at, as the game's do (GameShell's input
        // loop): left turns the camera left (the scene slides right), up tilts it to look down more steeply. This
        // viewer's yaw runs against the client's (the compass draws 2047 - yaw) and its pitch is negative downward.
        const turn = (inputManager.isKeyDown("ArrowLeft") ? 1 : 0) - (inputManager.isKeyDown("ArrowRight") ? 1 : 0);
        const tilt = (inputManager.isKeyDown("ArrowDown") ? 1 : 0) - (inputManager.isKeyDown("ArrowUp") ? 1 : 0);
        if (turn !== 0 || tilt !== 0) {
            this.orbitCamera(turn * ARROW_YAW_PER_SEC * deltaTimeSec, tilt * ARROW_PITCH_PER_SEC * deltaTimeSec, true);
        }
        if (deltaY !== 0) {
            camera.move(0, deltaY, 0);
        }

        if (inputManager.isKeyDown("KeyP")) {
            camera.pos[0] = 2780;
            camera.pos[2] = 9537;
        }
    }

    handleMouseInput() {
        const inputManager = this.mapViewer.inputManager;
        const camera = this.mapViewer.camera;

        if (inputManager.isPointerLock()) {
            this.mapViewer.closeMenu();
        }

        // academy: a left or middle drag (a right one while the camera is held), or a two-finger twist or slide, orbits;
        // a right drag pans the free camera
        inputManager.rightPans = !this.academyTurnOnly;
        const [orbitYaw, orbitPitch] = inputManager.takeOrbit();
        if (orbitYaw !== 0 || orbitPitch !== 0) {
            this.orbitCamera(orbitYaw, orbitPitch, !inputManager.isTouch);
        }
        if (inputManager.isPointerLock()) {
            camera.updatePitch(camera.pitch, inputManager.getDeltaMouseY() * 0.9);
            camera.updateYaw(camera.yaw, inputManager.getDeltaMouseX() * -0.9);
        }
    }

    handleControllerInput(deltaTime: number) {
        const deltaPitch = deltaTime;
        const deltaYaw = deltaTime;

        const inputManager = this.mapViewer.inputManager;
        const camera = this.mapViewer.camera;

        // controller
        const gamepad = inputManager.getGamepad();

        if (gamepad && gamepad.connected && gamepad.mapping === "standard") {
            let cameraSpeedMult = 0.01;
            // X, R1
            if (gamepad.buttons[0].pressed || gamepad.buttons[5].pressed) {
                cameraSpeedMult = 0.1;
            }

            const zone = 0.1;

            const leftX = getAxisDeadzone(gamepad.axes[0], zone);
            const leftY = getAxisDeadzone(-gamepad.axes[1], zone);
            const leftTrigger = gamepad.buttons[6].value;

            const rightX = getAxisDeadzone(gamepad.axes[2], zone);
            const rightY = getAxisDeadzone(-gamepad.axes[3], zone);
            const rightTrigger = gamepad.buttons[7].value;

            const trigger = leftTrigger - rightTrigger;

            if (leftX !== 0 || leftY !== 0 || trigger !== 0) {
                camera.move(
                    leftX * cameraSpeedMult * -deltaTime,
                    0,
                    leftY * cameraSpeedMult * -deltaTime,
                    false,
                );
                camera.move(0, trigger * cameraSpeedMult * -deltaTime, 0);
            }

            if (rightX !== 0) {
                camera.updateYaw(camera.yaw, deltaYaw * 1.5 * rightX);
            }
            if (rightY !== 0) {
                camera.updatePitch(camera.pitch, deltaPitch * 1.5 * rightY);
            }
        }
    }

    handleJoystickInput(deltaTime: number) {
        const deltaTimeSec = deltaTime / 1000;

        const inputManager = this.mapViewer.inputManager;
        const camera = this.mapViewer.camera;

        const deltaPitch = 64 * 5 * deltaTimeSec;
        const deltaYaw = 64 * 5 * deltaTimeSec;

        // joystick controls
        const positionJoystickEvent = inputManager.positionJoystickEvent;
        const cameraJoystickEvent = inputManager.cameraJoystickEvent;

        if (positionJoystickEvent) {
            const moveX = positionJoystickEvent.x ?? 0;
            const moveY = positionJoystickEvent.y ?? 0;

            camera.move(moveX * 32 * -deltaTimeSec, 0, moveY * 32 * -deltaTimeSec);
        }

        if (cameraJoystickEvent) {
            const moveX = cameraJoystickEvent.x ?? 0;
            const moveY = cameraJoystickEvent.y ?? 0;
            camera.updatePitch(camera.pitch, deltaPitch * 1.5 * moveY);
            camera.updateYaw(camera.yaw, deltaYaw * 1.5 * moveX);
        }
    }

    override onFrameEnd(): void {
        super.onFrameEnd();

        if (window.wallpaperFpsLimit !== undefined) {
            this.fpsLimit = window.wallpaperFpsLimit;
        }

        if (this.mapViewer.camera.updated) {
            this.mapViewer.updateSearchParams();
        }

        this.mapViewer.inputManager.onFrameEnd();
        this.mapViewer.camera.onFrameEnd();

        // this.mapViewer.debugText = `Frame Time Js: ${this.stats.frameTimeJs.toFixed(3)}`;
    }
}
