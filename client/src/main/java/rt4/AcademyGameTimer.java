package rt4;

/**
 * academy: a minigame's time left at the top centre of the game, as the server sends it (StealingCreationGame.VARP_TIMER: the
 * seconds left, 0 for no timer). White until five minutes are left, then flashing yellow, and red for the last minute.
 */
public final class AcademyGameTimer {
	static final int VARP = 3480;
	static final int WHITE = 0xffffff, YELLOW = 0xffff00, RED = 0xff3030;
	private static final int Y = 22; // the baseline, under the top edge of the game
	private static int lastX, lastW;

	/** "m:ss" for [seconds]. */
	static String text(int seconds) {
		return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
	}

	/** The colour at [seconds] left and [millis] of wall time: flashing (half a second on, half off) under 5:00. */
	static int colour(int seconds, long millis) {
		if (seconds > 300) {
			return WHITE;
		}
		boolean on = (millis / 500) % 2 == 0;
		return on ? (seconds > 60 ? YELLOW : RED) : WHITE;
	}

	public static void draw() {
		if (lastW > 0) {
			InterfaceList.redrawScreen(lastX, lastW, 0, Y + 6); // where it was, so a change of width leaves nothing behind
			lastW = 0;
		}
		int seconds = VarpDomain.varp[VARP];
		Font font = Fonts.b12Full;
		if (seconds <= 0 || font == null) {
			return;
		}
		JagString s = JagString.of(text(seconds));
		int x = GameShell.canvasWidth / 2;
		font.renderCenter(s, x, Y, colour(seconds, System.currentTimeMillis()), 0);
		lastW = font.getStringWidth(s) + 4;
		lastX = x - lastW / 2;
	}
}
