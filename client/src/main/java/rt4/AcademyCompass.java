package rt4;

/**
 * academy: OSRS's compass: left click looks North, the right-click menu has Look North, East, South and West. The compass
 * draws itself and never reaches the menu's component entries, so its rows are added where it is drawn.
 */
public final class AcademyCompass {
	public static final short ACTION = 1504;
	private static final String[] OPS = {"Look North", "Look East", "Look South", "Look West"};
	private static final int[] YAWS = {0, 1536, 1024, 512}; // the client's angles: 2048 a turn, anticlockwise from North

	/** The compass was drawn here: with the mouse over it, its rows on the menu (North last, so on top). */
	public static void drawn(int x, int y, int width, int height) {
		int mx = ScriptRunner.interfaceMouseX, my = ScriptRunner.interfaceMouseY;
		if (mx < x || my < y || mx >= x + width || my >= y + height) {
			return;
		}
		for (int i = OPS.length - 1; i >= 0; i--) {
			MiniMenu.add(-1, i, JagString.EMPTY, -1, ACTION, JagString.of(OPS[i]), -1);
		}
	}

	/** A menu entry was chosen; true when it was the compass's. */
	public static boolean doAction(int i) {
		if (MiniMenu.actions[i] != ACTION) {
			return false;
		}
		Camera.yawTarget = YAWS[(int) MiniMenu.keys[i]];
		Camera.clampCameraAngle();
		return true;
	}

	private AcademyCompass() {
	}
}
