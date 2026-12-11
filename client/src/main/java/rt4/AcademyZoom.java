package rt4;

/**
 * academy: the mouse wheel zooms, as in OSRS: over the game it moves the camera in and out (Camera.ZOOM), over the
 * minimap it scales the map (minimap, added to MiniMap's own zoom). A wheel an interface takes to scroll does neither.
 * Over the game means the last menu built had Walk here: the scene adds it only when no interface is under the cursor.
 */
public final class AcademyZoom {
	private static final int CAMERA_MIN = 250, CAMERA_MAX = 1200, CAMERA_STEP = 50;
	private static final int MINIMAP_MIN = -128, MINIMAP_MAX = 256, MINIMAP_STEP = 32; // the scale grows to zoom out
	/** Added to the minimap's scale (256 = 1x). */
	public static int minimap = 0;
	/** All Settings: the wheel zooms at all. */
	public static boolean enabled = true;
	/** An interface scrolled with this loop's wheel. */
	public static boolean consumed;
	/** The cursor was over the minimap when the interfaces were processed. */
	public static boolean overMinimap;

	/** Before the interfaces are processed. */
	public static void reset() {
		consumed = false;
		overMinimap = false;
	}

	/** After the interfaces are processed. */
	public static void apply() {
		int wheel = MouseWheel.wheelRotation;
		if (!enabled || wheel == 0 || consumed || Cs1ScriptRunner.isMenuOpen || Keyboard.pressedKeys[Keyboard.KEY_CTRL]) {
			return;
		}
		if (overMinimap) {
			minimap = Math.max(MINIMAP_MIN, Math.min(MINIMAP_MAX, minimap + wheel * MINIMAP_STEP)); // wheel up (negative) zooms in
		} else if (overScene()) {
			Camera.ZOOM = Math.max(CAMERA_MIN, Math.min(CAMERA_MAX, Camera.ZOOM + wheel * CAMERA_STEP));
		} else {
			return;
		}
		AcademySettings.save(); // the zoom is kept for the next start
	}

	private static boolean overScene() {
		for (int i = 0; i < MiniMenu.size; i++) {
			if ((MiniMenu.actions[i] >= 2000 ? MiniMenu.actions[i] - 2000 : MiniMenu.actions[i]) == MiniMenu.WALK_HERE) {
				return true;
			}
		}
		return false;
	}

	private AcademyZoom() {
	}
}
