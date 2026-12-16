import { vec2 } from "gl-matrix";
import { IJoystickUpdateEvent } from "react-joystick-component/build/lib/Joystick";

export function getMousePos(container: HTMLElement, event: MouseEvent | Touch): vec2 {
    const rect = container.getBoundingClientRect();
    const x = event.clientX - rect.left;
    const y = event.clientY - rect.top;
    return [x, y];
}

export function getAxisDeadzone(axis: number, zone: number): number {
    if (Math.abs(axis) < zone) {
        return 0;
    } else if (axis < 0) {
        return axis + zone;
    } else {
        return axis - zone;
    }
}

// Pixels a press can move and still count as a click rather than a pan.
const PAN_CLICK_THRESHOLD = 4;
// academy: camera units (2048 a turn) a pixel of right or middle drag turns
const ORBIT_PER_PIXEL = 0.9;

export class InputManager {
    element?: HTMLElement;

    keys: Map<string, boolean> = new Map();

    mouseX: number = -1;
    mouseY: number = -1;

    lastMouseX: number = -1;
    lastMouseY: number = -1;

    dragX: number = -1;
    dragY: number = -1;

    deltaMouseX: number = 0;
    deltaMouseY: number = 0;

    // Accumulated wheel scroll (pixels, positive = towards the user) since the last read.
    wheelDelta: number = 0;

    // academy: as the game's camera does, the left or middle button turns the camera around what it looks at, and the
    // right button pans while the camera is free (rightPans) and turns it too while it is held on someone. One finger
    // grabs the ground and pans; two fingers pinch to zoom toward them, twist to turn and slide up or down to tilt.
    panX: number = -1;
    panY: number = -1;
    private panStartX: number = -1;
    private panStartY: number = -1;
    private panMoved: boolean = false;

    isTouch: boolean = false;
    /** academy: a right drag pans (the free map) rather than turns (a camera held on a replay or a followed player). */
    rightPans: boolean = true;

    // academy: the turn (yaw) and tilt (pitch) asked for since the last read, in camera units
    orbitYaw: number = 0;
    orbitPitch: number = 0;
    // academy: where the last wheel or pinch zoomed toward (element pixels)
    wheelX: number = -1;
    wheelY: number = -1;

    pickX: number = -1;
    pickY: number = -1;

    positionJoystickEvent?: IJoystickUpdateEvent;
    cameraJoystickEvent?: IJoystickUpdateEvent;

    gamepadIndex?: number;

    init(element: HTMLElement) {
        if (!this.element) {
            this.cleanUp();
        }
        this.element = element;

        window.addEventListener("gamepadconnected", this.onGamepadConnected);
        window.addEventListener("gamepaddisconnected", this.onGamepadDisconnected);


        element.addEventListener("keydown", this.onKeyDown);
        element.addEventListener("keyup", this.onKeyUp);

        element.addEventListener("mousedown", this.onMouseDown);
        element.addEventListener("mousemove", this.onMouseMove);
        element.addEventListener("mouseup", this.onMouseUp);
        element.addEventListener("mouseleave", this.onMouseLeave);

        element.addEventListener("touchstart", this.onTouchStart, { passive: false });
        element.addEventListener("touchmove", this.onTouchMove, { passive: false });
        element.addEventListener("touchend", this.onTouchEnd);
        element.addEventListener("touchcancel", this.onTouchEnd);

        element.addEventListener("contextmenu", this.onContextMenu);

        element.addEventListener("focusout", this.onFocusOut);

        element.addEventListener("wheel", this.onWheel, { passive: false });
    }

    cleanUp() {
        if (!this.element) {
            return;
        }

        window.removeEventListener("gamepadconnected", this.onGamepadConnected);
        window.removeEventListener("gamepaddisconnected", this.onGamepadDisconnected);


        this.element.removeEventListener("keydown", this.onKeyDown);
        this.element.removeEventListener("keyup", this.onKeyUp);

        this.element.removeEventListener("mousedown", this.onMouseDown);
        this.element.removeEventListener("mousemove", this.onMouseMove);
        this.element.removeEventListener("mouseup", this.onMouseUp);
        this.element.removeEventListener("mouseleave", this.onMouseLeave);

        this.element.removeEventListener("touchstart", this.onTouchStart);
        this.element.removeEventListener("touchmove", this.onTouchMove);
        this.element.removeEventListener("touchend", this.onTouchEnd);
        this.element.removeEventListener("touchcancel", this.onTouchEnd);

        this.element.removeEventListener("contextmenu", this.onContextMenu);

        this.element.removeEventListener("focusout", this.onFocusOut);

        this.element.removeEventListener("wheel", this.onWheel);
    }

    // Returns the scroll since the last call (lines and pages normalised to pixels).
    takeWheelDelta(): number {
        const delta = this.wheelDelta;
        this.wheelDelta = 0;
        return delta;
    }

    private onWheel = (event: WheelEvent) => {
        event.preventDefault();
        // academy: a trackpad's pinch comes as a wheel with ctrl, in small steps: it zooms the map as a wheel would
        const scale = (event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? 400 : 1) * (event.ctrlKey ? 8 : 1);
        this.wheelDelta += event.deltaY * scale;
        if (this.element) [this.wheelX, this.wheelY] = getMousePos(this.element, event);
    };

    /** academy: the turn and tilt asked for since the last call, [yaw, pitch] in camera units. */
    takeOrbit(): [number, number] {
        const o: [number, number] = [this.orbitYaw, this.orbitPitch];
        this.orbitYaw = this.orbitPitch = 0;
        return o;
    }

    isShiftDown(): boolean {
        return this.isKeyDown("ShiftLeft") || this.isKeyDown("ShiftRight");
    }

    isKeyDown(key: string): boolean {
        return this.keys.has(key);
    }

    isKeyDownEvent(key: string): boolean {
        return !!this.keys.get(key);
    }

    isDragging(): boolean {
        return this.dragX !== -1 && this.dragY !== -1;
    }

    isPanning(): boolean {
        return this.panX !== -1 && this.panY !== -1;
    }

    // Mouse movement to pan by this frame, once a right drag (one finger) has moved past the click threshold.
    getPanDeltaX(): number {
        return this.isPanning() && this.panMoved ? this.mouseX - this.panX : 0;
    }

    getPanDeltaY(): number {
        return this.isPanning() && this.panMoved ? this.mouseY - this.panY : 0;
    }

    isPointerLock(): boolean {
        return document.pointerLockElement === this.element;
    }

    isFocused(): boolean {
        return this.mouseX !== -1 && this.mouseY !== -1;
    }

    hasMovedMouse(): boolean {
        return this.lastMouseX !== this.mouseX || this.lastMouseY !== this.mouseY;
    }

    getDeltaMouseX(): number {
        if (this.isPointerLock()) {
            return this.deltaMouseX;
        }
        if (this.isDragging()) {
            return this.dragX - this.mouseX;
        }
        return 0;
    }

    getDeltaMouseY(): number {
        if (this.isPointerLock()) {
            return this.deltaMouseY;
        }
        if (this.isDragging()) {
            return this.dragY - this.mouseY;
        }
        return 0;
    }

    getGamepad(): Gamepad | null {
        let gamepad: Gamepad | null = null;
        if (this.gamepadIndex !== undefined) {
            const gamepads = navigator.getGamepads();
            if (gamepads) {
                gamepad = gamepads[this.gamepadIndex];
            }
        }
        return gamepad;
    }

    private onGamepadConnected = (event: GamepadEvent) => {
        this.gamepadIndex = event.gamepad.index;
    };

    private onGamepadDisconnected = (event: GamepadEvent) => {
        this.gamepadIndex = undefined;
    };

    private onKeyDown = (event: KeyboardEvent) => {
        event.preventDefault();
        this.keys.set(event.code, true);
    };

    private onKeyUp = (event: KeyboardEvent) => {
        event.preventDefault();
        this.keys.delete(event.code);
    };

    private onMouseDown = (event: MouseEvent) => {
        if (!this.element) {
            return;
        }
        const [x, y] = getMousePos(this.element, event);
        if (event.button === 2 && this.rightPans) {
            this.panX = this.panStartX = x;
            this.panY = this.panStartY = y;
            this.panMoved = false;
            this.mouseX = x;
            this.mouseY = y;
            return;
        }
        if (event.button > 2) {
            return;
        }
        if (event.button === 1) event.preventDefault(); // the middle button's page scroll
        this.dragX = x;
        this.dragY = y;
        this.mouseX = x;
        this.mouseY = y;
    };

    private onMouseMove = (event: MouseEvent) => {
        if (!this.element) {
            return;
        }
        const [x, y] = getMousePos(this.element, event);
        this.mouseX = x;
        this.mouseY = y;

        if (
            this.isPanning() &&
            Math.hypot(x - this.panStartX, y - this.panStartY) > PAN_CLICK_THRESHOLD
        ) {
            this.panMoved = true;
        }

        if (this.isDragging()) {
            this.orbitYaw += (x - this.dragX) * ORBIT_PER_PIXEL;
            this.orbitPitch += (this.dragY - y) * ORBIT_PER_PIXEL;
            this.dragX = x;
            this.dragY = y;
        }
        this.isTouch = false;
    };

    private onMouseUp = (event: MouseEvent) => {
        if (this.isPanning()) {
            this.panX = -1;
            this.panY = -1;
            return;
        }
        this.dragX = -1;
        this.dragY = -1;
    };

    private onMouseLeave = (event: MouseEvent) => {
        this.resetMouse();
    };

    // academy: two fingers as they were last: their distance apart, angle and middle
    private pinch: number = -1;
    private twist: number = 0;
    private middleY: number = 0;

    private onTouchStart = (event: TouchEvent) => {
        event.preventDefault();
        if (!this.element) {
            return;
        }
        this.isTouch = true;
        this.startTouches(event);
    };

    private startTouches(event: TouchEvent): void {
        const element = this.element!;
        if (event.touches.length >= 2) {
            const [x0, y0] = getMousePos(element, event.touches[0]);
            const [x1, y1] = getMousePos(element, event.touches[1]);
            this.pinch = Math.hypot(x1 - x0, y1 - y0);
            this.twist = Math.atan2(y1 - y0, x1 - x0);
            this.middleY = (y0 + y1) / 2;
            this.panX = this.panY = -1;
            return;
        }
        this.pinch = -1;
        if (event.touches.length === 1) {
            const [x, y] = getMousePos(element, event.touches[0]);
            this.panX = this.panStartX = x;
            this.panY = this.panStartY = y;
            this.panMoved = false;
            this.mouseX = x;
            this.mouseY = y;
        }
    }

    private onTouchMove = (event: TouchEvent) => {
        event.preventDefault();
        if (!this.element) {
            return;
        }
        if (event.touches.length >= 2 && this.pinch !== -1) {
            const [x0, y0] = getMousePos(this.element, event.touches[0]);
            const [x1, y1] = getMousePos(this.element, event.touches[1]);
            const d = Math.hypot(x1 - x0, y1 - y0);
            const a = Math.atan2(y1 - y0, x1 - x0);
            const my = (y0 + y1) / 2;
            this.wheelDelta += Math.log(this.pinch / Math.max(d, 1)) * 670; // a pinch to half the span doubles the distance
            this.wheelX = (x0 + x1) / 2;
            this.wheelY = my;
            let turn = a - this.twist;
            if (turn > Math.PI) turn -= 2 * Math.PI;
            if (turn < -Math.PI) turn += 2 * Math.PI;
            this.orbitYaw -= (turn * 1024) / Math.PI;
            this.orbitPitch += (this.middleY - my) * ORBIT_PER_PIXEL; // both fingers up tilts toward the horizon, as a mouse drag up does
            this.pinch = d;
            this.twist = a;
            this.middleY = my;
            return;
        }
        const [x, y] = getMousePos(this.element, event.touches[0]);
        this.mouseX = x;
        this.mouseY = y;
        if (this.isPanning() && Math.hypot(x - this.panStartX, y - this.panStartY) > PAN_CLICK_THRESHOLD) {
            this.panMoved = true;
        }
    };

    private onTouchEnd = (event: TouchEvent) => {
        this.dragX = -1;
        this.dragY = -1;
        this.panX = -1;
        this.panY = -1;
        if (this.element && event.touches.length > 0) {
            this.startTouches(event);
        } else {
            this.pinch = -1;
        }
    };

    private onContextMenu = (event: MouseEvent) => {
        // The menu opens on right button release instead (see onMouseUp), so a drag can pan.
        event.preventDefault();
    };

    onPositionJoystickMove = (event: IJoystickUpdateEvent) => {
        this.positionJoystickEvent = event;
    };

    onPositionJoystickStop = (event: IJoystickUpdateEvent) => {
        this.positionJoystickEvent = undefined;
    };

    onCameraJoystickMove = (event: IJoystickUpdateEvent) => {
        this.cameraJoystickEvent = event;
    };

    onCameraJoystickStop = (event: IJoystickUpdateEvent) => {
        this.cameraJoystickEvent = undefined;
    };

    private onFocusOut = () => {
        console.log("Focus lost");
        this.keys.clear();
        this.resetMouse();
    };

    resetMouse() {
        this.mouseX = -1;
        this.mouseY = -1;
        this.dragX = -1;
        this.dragY = -1;
        this.panX = -1;
        this.panY = -1;
    }

    onFrameEnd() {
        for (const key of this.keys.keys()) {
            this.keys.set(key, false);
        }
        if (this.isDragging() && !this.isTouch) {
            this.dragX = this.mouseX;
            this.dragY = this.mouseY;
        }
        if (this.isPanning() && this.panMoved) {
            this.panX = this.mouseX;
            this.panY = this.mouseY;
        }
        this.deltaMouseX = 0;
        this.deltaMouseY = 0;
        this.pickX = -1;
        this.pickY = -1;
        this.lastMouseX = this.mouseX;
        this.lastMouseY = this.mouseY;
    }
}
