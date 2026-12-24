package rt4;

import java.awt.image.BufferedImage;
import java.io.IOException;

/**
 * academy: the login screen while a holiday event is on in the selected world (the server's world.holiday_seasons): the
 * event's name in colour at the bottom centre, its own background (title/titlebg-NAME.png) and its shapes in the torches'
 * fire (title/flames-NAME.png, a strip of square masks). A holiday without a file keeps the normal picture or fire.
 *
 * The world says which event is on in its own row of the world list (AcademyHop.HopWorld.season), asked when the login
 * screen opens, when another world is picked and every few minutes, so the screen turns with the calendar by itself.
 */
final class AcademySeason {
	static final int NONE = 0, HALLOWEEN = 1, CHRISTMAS = 2, EASTER = 3;
	private static final String[] NAMES = {null, "Halloween", "Christmas", "Easter"};
	private static final int[] COLOURS = {0, 0xff981f, 0xff3030, 0xff9ee0};
	private static final long EVERY_MS = 5 * 60_000L;

	/** The event on in the world last asked. */
	static volatile int season = NONE;
	private static volatile boolean asking;
	private static long askedAt;
	private static int askedWorld = -1;
	private static int shown = NONE; // the season whose art is loaded
	private static SoftwareSprite background;

	private AcademySeason() {
	}

	/** Every update of the login screen: asks the selected world again when it is time to. */
	static void poll() {
		long now = System.currentTimeMillis();
		int world = AcademyHop.currentWorld();
		if (asking || world == askedWorld && now - askedAt < EVERY_MS) {
			return;
		}
		asking = true;
		askedAt = now;
		askedWorld = world;
		Thread t = new Thread(() -> {
			try {
				season = AcademyHop.askSeason();
			} catch (IOException | RuntimeException e) {
				// the world does not answer: the screen stays as it is
			} finally {
				asking = false;
			}
		}, "academy-season");
		t.setDaemon(true);
		t.start();
	}

	/** Waits, a second at most, for the answer to [poll]: the first picture of the title is then already the event's. */
	static void await() {
		for (int i = 0; asking && i < 100; i++) {
			ThreadUtils.sleep(10L);
		}
	}

	/** The line that names the event, or null when none is on. */
	static String line() {
		String name = NAMES[season];
		return name == null ? null : "The " + name + " event is on now!";
	}

	static int colour() {
		return COLOURS[season];
	}

	/** The event's background, or [normal]; the fire's shapes change with it. */
	static SoftwareSprite background(SoftwareSprite normal) {
		int now = season;
		if (now != shown) {
			shown = now;
			String name = now == NONE ? null : NAMES[now].toLowerCase(java.util.Locale.ROOT);
			background = name == null ? null : AcademyLogin.load("title/titlebg-" + name + ".png");
			AcademyFlames.shapes = name == null ? null : shapes("title/flames-" + name + ".png");
		}
		return background != null ? background : normal;
	}

	/** The masks of a strip of squares side by side (white is the shape), or null without one. */
	static SoftwareIndexedSprite[] shapes(String path) {
		try {
			BufferedImage img = AcademyBundled.image(path);
			if (img == null || img.getWidth() < img.getHeight()) {
				return null;
			}
			int size = img.getHeight();
			SoftwareIndexedSprite[] out = new SoftwareIndexedSprite[img.getWidth() / size];
			for (int i = 0; i < out.length; i++) {
				byte[] pixels = new byte[size * size];
				for (int p = 0; p < pixels.length; p++) {
					pixels[p] = (byte) ((img.getRGB(i * size + p % size, p / size) & 0xff) > 127 ? 1 : 0);
				}
				out[i] = new SoftwareIndexedSprite(size, size, 0, 0, size, size, pixels, new int[]{0, 0xffffff});
			}
			return out;
		} catch (IOException e) {
			System.err.println("academy login: " + path + ": " + e);
			return null;
		}
	}
}
