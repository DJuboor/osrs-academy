package academy.awt;

/** What the platform under this AWT supplies: a screen that shows pixels, and (optionally) text, sound and a desk. */
public final class Host {
	public interface Screen {
		/** The window's pixels (0xRRGGBB), w * h of them, changed. */
		void present(int[] pixels, int w, int h);
	}

	public interface Text {
		/** {ascent, descent} of a font. */
		int[] metrics(String family, int style, int size);

		int width(String family, int style, int size, String s);

		/** The string's coverage, w * h bytes (0 to 255), its baseline at row ascent; or null. */
		byte[] mask(String family, int style, int size, String s, int w, int h, int ascent);
	}

	public interface Desk {
		/** Opens a web address outside the game. */
		void open(String url);

		/** The clipboard's text, or null. */
		String clipboard();

		void clipboard(String text);
	}

	public interface Audio {
		/** A stream of signed 16-bit samples (low byte first, the channels in turn) that holds at most so many bytes unplayed. */
		AudioLine open(int rate, int channels, int bufferBytes);
	}

	public interface AudioLine {
		/** Takes the samples to play after those it has. */
		void write(byte[] b, int off, int len);

		/** The bytes it can take before it holds its most. */
		int available();

		/** Drops what it has not played yet. */
		void flush();

		void close();
	}

	/** The platform's sound, or null where there is none (javax.sound.sampled then has no line to give). */
	public static volatile Audio audio;
	public static volatile Desk desk;
	public static volatile Screen screen;
	public static volatile Text text;
	/** The window's size: the screen's, set before the first window is made. */
	public static volatile int width = 844, height = 390;
	private static int[] surface;

	/** The window's pixels: every component draws into them. */
	public static synchronized int[] surface() {
		if (surface == null || surface.length != width * height) {
			surface = new int[width * height];
		}
		return surface;
	}

	public static void present() {
		Screen s = screen;
		if (s != null) {
			s.present(surface(), width, height);
		}
	}

	private Host() {
	}
}
