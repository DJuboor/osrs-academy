package rt4;

import java.io.File;
import java.io.IOException;

/**
 * academy: the HD plugin's half in the client (net.runelite.client.plugins.hd): the game drawn by the client's own OpenGL
 * renderer, resizable, while a character is in the world; the login screen is software's (AcademyLogin). A card or driver
 * that can't is left in software with a line in the chat, and one that takes the whole client down with it is not tried
 * again at the next start: [TRYING] is there from before the first frame until the game has drawn for a while.
 */
public final class AcademyHd {
	/** The furthest the plugin draws, in tiles: a map is 104 of them, a character 16 or more from its edge. */
	public static final int MOST = 88;
	private static final File TRYING = new File(AcademyAccounts.dir(), "hd-trying");
	private static final int SAFE_FRAMES = 500;

	private static boolean on, failed, tried, mine; // mine: HD is on by the plugin, not by the test client or the page
	private static int frames;
	private static volatile boolean lost;
	private static volatile int starts;

	/** The plugin's switch and options; done on the game's thread. */
	public static void set(boolean on, int tiles, int fog, int smoothing) {
		AcademyRuneLite.clientThreadLater(() -> {
			boolean anew = apply(tiles, fog, smoothing);
			if (on && !AcademyHd.on) {
				failed = false;
			}
			AcademyHd.on = on;
			if (!on) {
				AcademyLogin.hdMode = 0;
			}
			if (client.gameState != 30) {
				return; // loggedIn, once it is
			}
			if (on != GlRenderer.enabled) {
				loggedIn();
			} else if (on && anew) {
				DisplayMode.setWindowMode(true, 2, true, 2, -1, -1);
			}
		});
	}

	/** The options in the renderer's own terms; whether any is another than before. */
	static boolean apply(int tiles, int fog, int smoothing) {
		int distance = Math.max(28, Math.min(MOST, tiles)), samples = Math.max(0, Math.min(2, smoothing));
		float fade = distance / 28.0F * 256.0F * Math.max(5, Math.min(100, fog)) / 100.0F; // never none: GL's fog needs a start before its end
		boolean same = GlobalConfig.TILE_DISTANCE == distance && GlobalConfig.VIEW_FADE_DISTANCE == fade && Preferences.antiAliasingMode == samples;
		GlobalConfig.TILE_DISTANCE = distance;
		GlobalConfig.VIEW_DISTANCE = distance * 128;
		GlobalConfig.VIEW_FADE_DISTANCE = fade;
		Preferences.antiAliasingMode = samples;
		return !same;
	}

	/** A character is in the world: HD if the plugin is on. True: the plugin has the say, not the mode the login screen left. */
	static boolean loggedIn() {
		if (on ? !GlRenderer.enabled : GlRenderer.enabled && mine) {
			turn(on);
		}
		return on;
	}

	/** This client takes a game over from one that runs beside it: the mark is that one's, of a start still going well. */
	static void takesOver() {
		tried = true;
	}

	/** How often HD has been started, or tried. */
	static int starts() {
		return starts;
	}

	/** HD's picture no longer reaches the screen (the browser took its graphics context away; AcademyTakeover's restored window): HD starts anew, or the game goes on in software where it can't. */
	public static void lost() {
		lost = true;
	}

	/** Every frame HD has drawn. */
	static void drawn() {
		if (lost && client.gameState == 30) { // a mode changes in the world only; one still loading its map is let finish
			lost = false;
			AcademyRuneLite.clientThreadLater(() -> {
				if (GlRenderer.enabled) {
					boolean by = mine;
					turn(true);
					mine = by;
				}
			});
		}
		if (frames > 0 && GlRenderer.enabled && --frames == 0) {
			TRYING.delete();
		}
	}

	private static void turn(boolean hd) {
		mine = hd;
		if (!hd) {
			TRYING.delete();
			DisplayMode.resizableSD = true;
			DisplayMode.setWindowMode(true, 0, -1, -1);
			return;
		}
		if (failed) {
			return;
		}
		if (!tried && TRYING.exists()) {
			failed = true;
			TRYING.delete();
			AcademyRuneLite.gameMessage("HD closed the game the last time it started, so it is left off. Turn the HD plugin off and on to try again.");
			return;
		}
		tried = true;
		try {
			TRYING.createNewFile();
			TRYING.deleteOnExit(); // closed as it should be, however soon
		} catch (IOException ex) {
			// no such mark: a start that ends the client is tried again
		}
		frames = SAFE_FRAMES;
		DisplayMode.resizableSD = false;
		starts++;
		DisplayMode.setWindowMode(true, 2, -1, -1);
		if (!GlRenderer.enabled) {
			failed = true;
			TRYING.delete();
			DisplayMode.resizableSD = true;
			DisplayMode.setWindowMode(true, 0, -1, -1);
			AcademyRuneLite.gameMessage("Your graphics card or its driver can't show HD, so the game stays as it was.");
		}
	}

	private AcademyHd() {
	}
}
