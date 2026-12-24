package rt4;

import java.awt.image.BufferedImage;

/**
 * academy: a picture of the character for the camera (deploy/camera.py), by the test driver's `picture scene|bank|game <file>`.
 *
 * The scene is the 3D world as it stands before anything flat is drawn over it, so it holds no name, overhead chat,
 * hitsplat, health bar, arrow, interface or chat box: they are drawn after [sceneDrawn] copies the frame. The camera
 * looks from around the character, its front first and low before high, a frame each, until one shows it: [drawing] and
 * [drawn] note the pixels the character's model put down, and once the world is drawn those still as it left them are
 * the ones nothing stands before. None of the views shows enough of it: no picture. Roofs are off throughout.
 *
 * The bank is its window alone, cut from the finished frame while the character has it open.
 *
 * The game is the whole finished frame, interfaces and all. The camera's client takes no chat but the game's own lines
 * ([mayShow], OverheadChat), so it holds nobody's words.
 */
public final class AcademyPicture {
	/** The least of the character that shows (a share of its own pixels), and the fewest pixels it has. */
	static final double CLEAR = 0.9;
	static final int SMALLEST = 1200;
	/** The least of the picture that is not the black past the map's end. */
	static final double FILLED = 0.35;
	/** Camera pitches, low to high, and turns from the character's front. */
	private static final int[] PITCHES = {220, 290, 383}, TURNS = {128, -128, 384, -384, 640, -640, 896, -896};
	private static final int ZOOM = 0;
	/** A view is drawn this often before it is judged: the camera and the roofs follow within a frame, models a few later. */
	private static final int FRAMES = 2;
	/** Quiet time in the game before the first view: everything asked for has come, and the scene is built. */
	private static final long SETTLE_MS = 1500;

	private static volatile boolean scene, bank, game;
	private static volatile BufferedImage taken;
	private static volatile String why;
	private static int view, frames;
	private static long quietSince;
	private static int[] before, put;
	private static int size, sumX, sumY;

	private AcademyPicture() {
	}

	/** The driver's command: waits up to [ms] for the picture; null and [why] when there is none. */
	static BufferedImage take(String kind, long ms) throws InterruptedException {
		taken = null;
		view = frames = 0;
		quietSince = 0;
		why = kind.equals("bank") ? "the bank is not open" : "the world did not load";
		scene = kind.equals("scene");
		bank = kind.equals("bank");
		game = kind.equals("game");
		for (long until = System.currentTimeMillis() + ms; (scene || bank || game) && System.currentTimeMillis() < until; ) {
			Thread.sleep(20);
		}
		scene = bank = game = false;
		return taken;
	}

	/** Chat.add on the [camera]'s client: the game's own lines only. Global chat and the News come as game lines too, each
	 *  with a colon after whose it is. */
	static boolean mayShow(boolean camera, int type, JagString name, JagString message) {
		return !camera || type == 0 && (name == null || name.length() == 0) && !message.toString().contains(": ");
	}

	static String why() {
		return why;
	}

	/** ScriptRunner.renderGameScene, before the camera is placed: this frame's view. */
	public static void aim() {
		if (!scene && !game) {
			return;
		}
		if (Preferences.removeRoofsSelectively) {
			Preferences.removeRoofsSelectively = false;
			ScriptRunner.updateRoofRemovalMode();
		}
		if (game) {
			return; // the camera as the game holds it
		}
		Camera.ZOOM = ZOOM;
		Camera.cameraX = PlayerList.self.xFine;
		Camera.cameraY = PlayerList.self.yFine;
		Camera.yawDrift = 0;
		Camera.pitchTarget = PITCHES[view / TURNS.length];
		Camera.yawTarget = PlayerList.self.currentAngle + TURNS[view % TURNS.length] & 0x7FF;
		size = sumX = sumY = 0;
	}

	/** Player.render, around the character's own model (software). */
	public static void drawing(Player p) {
		if (!scene || p != PlayerList.self) {
			return;
		}
		int n = SoftwareRaster.pixels.length;
		if (before == null || before.length != n) {
			before = new int[n];
			put = new int[n];
		}
		System.arraycopy(SoftwareRaster.pixels, 0, before, 0, n);
	}

	public static void drawn(Player p) {
		if (!scene || p != PlayerList.self) {
			return;
		}
		size = sumX = sumY = 0;
		int[] now = SoftwareRaster.pixels;
		for (int i = 0; i < now.length; i++) {
			boolean its = now[i] != before[i];
			put[i] = its ? now[i] : -1;
			if (its) {
				size++;
				sumX += i % SoftwareRaster.width;
				sumY += i / SoftwareRaster.width;
			}
		}
	}

	/** ScriptRunner.renderGameScene, the world drawn and nothing over it yet: the view's judgement, or the next one's turn. */
	public static void sceneDrawn(int left, int top, int width, int height) {
		if (!scene) {
			return;
		}
		long now = System.currentTimeMillis();
		if (ScriptRunner.loadingScene || client.js5NetQueue.getUrgentRequestCount() > 0 || quietSince == 0) {
			quietSince = now;
		}
		if (now - quietSince < SETTLE_MS || ++frames < FRAMES) {
			return;
		}
		frames = 0;
		int[] px = SoftwareRaster.pixels;
		int clear = 0, filled = 0;
		for (int y = top; y < top + height; y++) {
			for (int x = left; x < left + width; x++) {
				int i = y * SoftwareRaster.width + x;
				if (size > 0 && put[i] != -1 && put[i] == px[i]) {
					clear++;
				}
				if ((px[i] & 0xffffff) > 1) {
					filled++;
				}
			}
		}
		String not = Camera.cameraType != 1 ? "the game holds the camera" : judge(size, clear, size == 0 ? 0 : sumX / size - left, size == 0 ? 0 : sumY / size - top, filled, width, height);
		if (not != null) {
			why = not;
			if (++view == PITCHES.length * TURNS.length) {
				scene = false;
			}
			return;
		}
		taken = copy(left, top, width, height);
		scene = false;
	}

	/** Why a view is no picture, or null: the character [size] pixels large at [x], [y], [clear] of them in plain sight. */
	static String judge(int size, int clear, int x, int y, int filled, int width, int height) {
		if (size < SMALLEST) {
			return "the character is not drawn";
		}
		if (clear < size * CLEAR) {
			return "something stands before the character";
		}
		if (x < width / 3 || x > width * 2 / 3 || y < height / 4 || y > height * 3 / 4) {
			return "the character is not in the middle";
		}
		return filled < width * height * FILLED ? "there is little but black around the character" : null;
	}

	/** client.java, the finished frame: all of it, or the open bank's window. */
	public static void framePresented() {
		if (game) {
			long now = System.currentTimeMillis();
			if (client.gameState != 30 || ScriptRunner.loadingScene || client.js5NetQueue.getUrgentRequestCount() > 0 || quietSince == 0) {
				quietSince = now;
			}
			if (now - quietSince >= SETTLE_MS) {
				taken = copy(0, 0, SoftwareRaster.frameBuffer.width, SoftwareRaster.frameBuffer.height);
				game = false;
			}
			return;
		}
		int[] at = bank ? AcademyBank.window() : null;
		if (at == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (!AcademyBank.filled() || quietSince == 0) {
			quietSince = now;
			why = "the bank's items did not load";
		}
		if (now - quietSince < SETTLE_MS) {
			return;
		}
		taken = copy(at[0], at[1], at[2], at[3]);
		bank = false;
	}

	private static BufferedImage copy(int left, int top, int width, int height) {
		int w = SoftwareRaster.frameBuffer.width, h = SoftwareRaster.frameBuffer.height;
		int x = Math.max(0, left), y = Math.max(0, top);
		BufferedImage img = new BufferedImage(Math.min(width, w - x), Math.min(height, h - y), BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, img.getWidth(), img.getHeight(), SoftwareRaster.frameBuffer.pixels, y * w + x, w);
		return img;
	}
}
