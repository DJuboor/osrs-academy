package rt4;

import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import javax.swing.SwingUtilities;

/**
 * academy: RuneLite's Camera plugin for this client (the Camera plugin's switch and options). Off, every answer here
 * is the game's own: the wheel zooms 250 to 1200 in steps of 50 (AcademyZoom), the camera's pitch stays 128 to 383 and
 * the scene is drawn to the Draw distance alone.
 *
 * Zoom: Camera.ZOOM is how far the camera sits from the character on top of 3 x the pitch (ScriptRunner), so 250 to
 * 1200 is about 5 to 18 tiles away. The plugin lets it come in to [INNER_MIN] (about two tiles at the lowest pitch:
 * nearer and the camera is inside the character) and go out [OUTER_MAX] further.
 *
 * Far zoom drawn: the 2009 engine draws the ground [SceneGraph] to the Draw distance setting from the camera, around
 * the camera's tile, and every model (scenery, people) only to 3500 from the camera (SoftwareModel.render). Zoomed
 * far out, the camera itself is up to 30 tiles back, so the world in front of the character would end early and
 * trees, NPCs and players beyond 27 tiles would vanish while their ground stays. With "Draw far when zoomed out" the
 * ground is drawn to the Draw distance plus the camera's own distance, models as far as the ground, and the scene
 * keeps [EXTRA_TILES] more tiles around the camera (from the next map load: [tiles]). The Draw distance setting still
 * decides how far past the character the world goes, and past the loaded map it is black, as at the map's edge in OSRS.
 *
 * Controls: dragging with the middle button (or the right one, "Right-click moves camera") turns the camera
 * ([pressed], [dragged], [released] from Mouse; the turn is applied on the game's own thread in [loop]); the camera
 * speed for the arrow keys and the mouse ([speed], GameShell), no camera shake ([shake], ScriptRunner), Ctrl to zoom to
 * or reset to a chosen zoom ([loop]) and the camera staying low near buildings ([pushUp], ScriptRunner).
 */
public final class AcademyCamera {
	/** The game's own zoom: AcademyZoom's limits and step, Camera.ZOOM's start. */
	static final int ZOOM_MIN = 250, ZOOM_MAX = 1200, ZOOM_STEP = 50;
	/** The nearest zoom with "Expand inner zoom limit". */
	static final int INNER_MIN = -150;
	/** The most "Expand outer zoom limit" adds to [ZOOM_MAX]. */
	static final int OUTER_MAX = 2400;
	/** The game's pitch limits (Camera.clampCameraAngle), and the plugin's wider ones: nearly level, and straight down. */
	static final int PITCH_MIN = 128, PITCH_MAX = 383, RELAXED_PITCH_MIN = 64, RELAXED_PITCH_MAX = 512;
	/** The engine's own depth past which no model is drawn. */
	static final int MODEL_FAR = 3500;
	/** Tiles the scene keeps around the camera beyond the Draw distance, for the camera's own distance zoomed far out. */
	static final int EXTRA_TILES = 32;
	/** The All Settings slider: 0 to this, over the zoom limits of the moment. */
	static final int SLIDER = 1000;

	private static volatile boolean on, inner, relaxPitch, far;
	private static volatile int outer, step = ZOOM_STEP;

	/** Ctrl's use: none, held zooms to [ctrlZoom] and back, pressed resets the zoom to it. */
	public static final int CTRL_NONE = 0, CTRL_HOLD = 1, CTRL_RESET = 2;
	/** Camera turn per pixel the mouse is dragged, at camera speed 100 (2048 is a whole turn). */
	static final double YAW_PER_PIXEL = 2.5, PITCH_PER_PIXEL = 1.5;
	/** What a right-click over the game finds in the menu ([sceneMenu]). */
	static final int NOT_SCENE = 0, NOTHING = 1, EXAMINE = 2, ENTITY = 3;
	private static final int CANCEL = 1005;

	private static volatile boolean rightMoves, rightObjects = true, rightExamine, menuBlocks = true, middleMenu, invertYaw, invertPitch, noShake, staysLow;
	private static volatile int speedPercent = 100, ctrl = CTRL_NONE, ctrlZoom = 600;
	/** A mouse drag turning the camera: its button and where the mouse last was; the turn not yet applied ([loop]). */
	private static boolean dragging;
	private static int dragButton, lastX, lastY;
	private static double pendingYaw, pendingPitch;
	/** Ctrl at the last loop, and with "Hold" the zoom to go back to. */
	private static boolean ctrlWasDown, holding;
	private static int heldFrom;

	/** SoftwareModel.render: no model whose near side is this deep or deeper is drawn (set each frame by [depth]). */
	public static volatile int modelFar = MODEL_FAR;

	private AcademyCamera() {
	}

	/** The plugin's switch and its zoom and angle options. A zoom outside the new limits is brought inside them. */
	public static synchronized void set(boolean on, boolean inner, int outer, int step, boolean relaxPitch, boolean far) {
		AcademyCamera.on = on;
		AcademyCamera.inner = inner;
		AcademyCamera.outer = Math.max(0, Math.min(OUTER_MAX, outer));
		AcademyCamera.step = Math.max(1, step);
		AcademyCamera.relaxPitch = relaxPitch;
		AcademyCamera.far = far;
		if (!on || !far) {
			modelFar = MODEL_FAR;
		}
		Camera.ZOOM = clampZoom(Camera.ZOOM);
		Camera.pitchTarget = Math.max(minPitch(), Math.min(maxPitch(), Camera.pitchTarget));
	}

	public static boolean on() {
		return on;
	}

	public static int minZoom() {
		return on && inner ? INNER_MIN : ZOOM_MIN;
	}

	public static int maxZoom() {
		return on ? ZOOM_MAX + outer : ZOOM_MAX;
	}

	/** A zoom asked for now (the wheel, the slider, ::zoom), inside the limits of the moment. */
	public static int clampZoom(int zoom) {
		return Math.max(minZoom(), Math.min(maxZoom(), zoom));
	}

	/**
	 * AcademySettings.load: the saved zoom, inside the widest limits the plugin has. The plugin may start after the
	 * settings are read; switching it off brings the zoom back inside the game's own limits ([set]).
	 */
	public static int clampSaved(int zoom) {
		return Math.max(INNER_MIN, Math.min(ZOOM_MAX + OUTER_MAX, zoom));
	}

	/** AcademyZoom: the zoom after [rotation] notches of the wheel (up, negative, comes closer). */
	public static int wheel(int zoom, int rotation) {
		return clampZoom(zoom + rotation * (on ? step : ZOOM_STEP));
	}

	/** All Settings' Camera zoom slider: where the knob is, 0 to [SLIDER] over the limits of the moment. */
	public static int toSlider(int zoom) {
		int min = minZoom(), max = maxZoom();
		return Math.round((clampZoom(zoom) - min) * (float) SLIDER / (max - min));
	}

	/** And the zoom for a place of the knob. */
	public static int fromSlider(int v) {
		int min = minZoom(), max = maxZoom();
		return clampZoom(min + Math.round(Math.max(0, Math.min(SLIDER, v)) * (float) (max - min) / SLIDER));
	}

	/** Camera.clampCameraAngle: the lowest and highest pitch. */
	public static int minPitch() {
		return on && relaxPitch ? RELAXED_PITCH_MIN : PITCH_MIN;
	}

	public static int maxPitch() {
		return on && relaxPitch ? RELAXED_PITCH_MAX : PITCH_MAX;
	}

	/** LoginManager: the tiles the scene keeps around the camera, for a Draw distance of [drawDistance]. */
	public static int tiles(int drawDistance) {
		return on && far ? drawDistance + EXTRA_TILES : drawDistance;
	}

	/**
	 * SceneGraph, each frame: how deep from the camera the ground is drawn, for the game's own [base] (the Draw distance x
	 * 140). With far drawing, the camera's own distance is added, and models are drawn as deep ([modelFar]).
	 */
	public static int depth(int base) {
		if (!on || !far) {
			modelFar = MODEL_FAR;
			return base;
		}
		int d = Math.min(Short.MAX_VALUE, base + distance());
		modelFar = Math.max(MODEL_FAR, d);
		return d;
	}

	/** How far the camera is from the point it looks at (ScriptRunner: Camera.ZOOM + 3 x the pitch). */
	static int distance() {
		return Math.max(0, Camera.ZOOM + Camera.cameraPitch * 3);
	}

	/** The plugin's mouse and key options. */
	public static synchronized void setControls(boolean rightMoves, boolean rightObjects, boolean rightExamine, boolean menuBlocks, boolean middleMenu, boolean invertYaw, boolean invertPitch, int speedPercent, boolean noShake, int ctrl, int ctrlZoom, boolean staysLow) {
		AcademyCamera.rightMoves = rightMoves;
		AcademyCamera.rightObjects = rightObjects;
		AcademyCamera.rightExamine = rightExamine;
		AcademyCamera.menuBlocks = menuBlocks;
		AcademyCamera.middleMenu = middleMenu;
		AcademyCamera.invertYaw = invertYaw;
		AcademyCamera.invertPitch = invertPitch;
		AcademyCamera.speedPercent = Math.max(10, Math.min(500, speedPercent));
		AcademyCamera.noShake = noShake;
		AcademyCamera.ctrl = ctrl;
		AcademyCamera.ctrlZoom = ctrlZoom;
		AcademyCamera.staysLow = staysLow;
		dragging = false;
	}

	/** GameShell: the arrow keys' camera speed, 1 off. */
	public static double speed() {
		return on ? speedPercent / 100.0 : 1.0;
	}

	/** ScriptRunner: the camera shakes the world asks for (an earthquake, a big hit) are shown. */
	public static boolean shake() {
		return !(on && noShake);
	}

	/**
	 * ScriptRunner: the lowest pitch the scene allows here, [least] (the game raises the camera near tall buildings and
	 * walls so they do not hide you). With "Camera stays low near buildings", none.
	 */
	public static int pushUp(int least) {
		return on && staysLow ? 0 : least;
	}

	/**
	 * What a right-click over the game would open, from the menu built for the cursor ([actions], the first [size]):
	 * NOT_SCENE over an interface (the scene adds Walk here only when no interface is under the cursor), ENTITY when
	 * something there has an option of its own, EXAMINE when only Examine, NOTHING for bare ground.
	 */
	static int sceneMenu(int size, short[] actions) {
		boolean walk = false, examine = false, entity = false;
		for (int i = 0; i < size; i++) {
			int a = actions[i] >= 2000 ? actions[i] - 2000 : actions[i];
			if (a == MiniMenu.WALK_HERE) {
				walk = true;
			} else if (a == MiniMenu.NPC_EXAMINE || a == MiniMenu.OBJ_EXAMINE || a == MiniMenu.LOC_ACTION_EXAMINE) {
				examine = true;
			} else if (a != CANCEL) {
				entity = true;
			}
		}
		return !walk ? NOT_SCENE : entity ? ENTITY : examine ? EXAMINE : NOTHING;
	}

	/**
	 * Mouse.mousePressed: the press the game should see. Off, [event] itself. A middle press turns the camera, or with
	 * "Middle-button opens menu" is a right press. With "Right-click moves camera", a right press over the game turns
	 * the camera unless something there has a menu worth opening (options, or Examine), which opens as ever. Null when
	 * the camera took the press.
	 */
	public static synchronized MouseEvent pressed(MouseEvent event) {
		if (!on) {
			return event;
		}
		if (SwingUtilities.isMiddleMouseButton(event)) {
			if (middleMenu) {
				return asRight(event);
			}
			startDrag(event);
			return null;
		}
		if (rightMoves && SwingUtilities.isRightMouseButton(event)) {
			int menu = sceneMenu(MiniMenu.size, MiniMenu.actions);
			if (menu == NOT_SCENE) {
				return event;
			}
			if (rightObjects && menu == ENTITY || rightExamine && (menu == ENTITY || menu == EXAMINE)) {
				if (!menuBlocks) {
					startDrag(event);
				}
				return event;
			}
			startDrag(event);
			return null;
		}
		return event;
	}

	/** Mouse.mouseDragged: true when the drag turns the camera (the game's cursor stays where it was). */
	public static synchronized boolean dragged(MouseEvent event) {
		if (!dragging) {
			return false;
		}
		double s = speed();
		pendingYaw += (event.getX() - lastX) * YAW_PER_PIXEL * s * (invertYaw ? -1 : 1);
		pendingPitch += (lastY - event.getY()) * PITCH_PER_PIXEL * s * (invertPitch ? -1 : 1); // up raises the camera, as the Up key
		lastX = event.getX();
		lastY = event.getY();
		return true;
	}

	/** Mouse.mouseReleased: the drag's button let go ends it. */
	public static synchronized void released(MouseEvent event) {
		if (dragging && event.getButton() == dragButton) {
			dragging = false;
		}
	}

	private static void startDrag(MouseEvent event) {
		dragging = true;
		dragButton = event.getButton();
		lastX = event.getX();
		lastY = event.getY();
	}

	private static MouseEvent asRight(MouseEvent e) {
		int mods = e.getModifiersEx() & ~InputEvent.BUTTON2_DOWN_MASK | InputEvent.BUTTON3_DOWN_MASK;
		return new MouseEvent(e.getComponent(), e.getID(), e.getWhen(), mods, e.getX(), e.getY(), e.getClickCount(), true, MouseEvent.BUTTON3);
	}

	/** Protocol, each loop on the game's thread: the mouse's turn so far, and Ctrl's zoom. */
	public static void loop() {
		turn();
		boolean down = on && ctrl != CTRL_NONE && Keyboard.pressedKeys[Keyboard.KEY_CTRL];
		if (ctrl == CTRL_HOLD && down && !holding) {
			holding = true;
			heldFrom = Camera.ZOOM;
			Camera.ZOOM = clampZoom(ctrlZoom);
		} else if (holding && !down) {
			holding = false;
			Camera.ZOOM = clampZoom(heldFrom);
		} else if (ctrl == CTRL_RESET && down && !ctrlWasDown) {
			Camera.ZOOM = clampZoom(ctrlZoom);
		}
		ctrlWasDown = down;
	}

	/** The mouse drag's camera turn not yet applied, applied now (each game step; each frame with Unlock FPS, AcademyFps). */
	static void turn() {
		double yaw, pitch;
		synchronized (AcademyCamera.class) {
			yaw = pendingYaw;
			pitch = pendingPitch;
			pendingYaw = pendingPitch = 0;
		}
		if (yaw != 0 || pitch != 0) {
			Camera.yawTarget += yaw;
			Camera.pitchTarget += pitch;
			Camera.clampCameraAngle();
		}
	}
}
