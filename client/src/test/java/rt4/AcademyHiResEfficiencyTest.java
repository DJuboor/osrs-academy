package rt4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Stretched Mode's sharp 3D world draws the very same picture as the plain way with less work.
 * The final picture copies untouched world rows whole (AcademySharpStretch.fillClean) instead of testing every screen
 * pixel; the big picture is cleared once, by rows on all cores (AcademyHiRes.begin; ScriptRunner skips its own
 * clear); its reduced copy is written by rows on all cores and the copy's edge is filled only when the viewport
 * changes (AcademyHiRes.reduce). Every test here compares with the plain pixel-by-pixel way.
 */
public class AcademyHiResEfficiencyTest {
	private final int state = client.gameState;
	private final int[] pixels = SoftwareRaster.pixels;
	private final int width = SoftwareRaster.width, height = SoftwareRaster.height;
	private final int cw = GameShell.canvasWidth, ch = GameShell.canvasHeight, fw = GameShell.frameWidth, fh = GameShell.frameHeight;
	private final double cs = GameShell.canvasScale;

	@Before
	public void off() {
		AcademyHiRes.drawnAt = 0;
		AcademyStretch.set(false, 50, false, false);
	}

	@After
	public void back() {
		AcademyHiRes.end();
		AcademyHiRes.drawnAt = 0;
		AcademyStretch.set(false, 50, false, false);
		GameShell.canvasWidth = cw;
		GameShell.canvasHeight = ch;
		GameShell.frameWidth = fw;
		GameShell.frameHeight = fh;
		GameShell.canvasScale = cs;
		AcademyStretch.apply();
		GameShell.canvasWidth = cw;
		GameShell.canvasHeight = ch;
		GameShell.frameWidth = fw;
		GameShell.frameHeight = fh;
		GameShell.canvasScale = cs;
		client.gameState = state;
		if (pixels != null) {
			SoftwareRaster.setSize(pixels, width, height);
		}
	}

	private static void stretch(int w, int h, int percent) {
		GameShell.canvasScale = 1.0;
		GameShell.frameWidth = GameShell.canvasWidth = w;
		GameShell.frameHeight = GameShell.canvasHeight = h;
		AcademyStretch.set(true, percent, false, false, true);
		GameShell.frameWidth = w;
		AcademyStretch.apply();
		client.gameState = 30;
	}

	private static String src(String f) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java/rt4/" + f)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what) {
		return s.split(java.util.regex.Pattern.quote(what), -1).length - 1;
	}

	/**
	 * A frame as the game leaves it: the window [sw] x [sh], the game's frame (rows as long as the window's, as
	 * DisplayMode makes it) with the world drawn in [viewport] and [patches] things drawn over it. Returns the frame.
	 */
	private static int[] frame(int sw, int sh, int percent, int[] viewport, int patches, Random r) {
		stretch(sw, sh, percent);
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[sw * sh + 1];
		for (int i = 0; i < frame.length; i++) {
			frame[i] = r.nextInt() & 0xffffff; // the interface around the world
		}
		SoftwareRaster.setSize(frame, sw, sh);
		int[] v = viewport == null ? new int[] {0, 0, gw, gh} : viewport;
		SoftwareRaster.setClip(v[0], v[1], v[0] + v[2], v[1] + v[3]);
		Rasteriser.prepare();
		AcademyHiRes.begin(v[0], v[1], v[2], v[3]);
		assertTrue(AcademyHiRes.cleared());
		for (int y = AcademyHiRes.ht; y < AcademyHiRes.hb; y++) {
			for (int x = AcademyHiRes.hl; x < AcademyHiRes.hr; x++) {
				if (r.nextInt(5) != 0) { // the rest stays the sky's black
					AcademyHiRes.hi[y * AcademyHiRes.hiW + x] = r.nextInt() & 0xffffff;
				}
			}
		}
		AcademyHiRes.end();
		assertFalse(AcademyHiRes.cleared());
		for (int k = 0; k < patches; k++) { // names, hitsplats, windows: from one pixel to a large box
			int w = 1 + r.nextInt(k % 5 == 0 ? 300 : 12), h = 1 + r.nextInt(k % 5 == 0 ? 200 : 6);
			int x = r.nextInt(gw - 1), y = r.nextInt(gh - 1);
			for (int yy = y; yy < Math.min(gh, y + h); yy++) {
				for (int xx = x; xx < Math.min(gw, x + w); xx++) {
					if (k % 3 != 0 || r.nextBoolean()) { // some see-through: untouched pixels inside
						frame[yy * sw + xx] = r.nextInt() & 0xffffff;
					}
				}
			}
		}
		return frame;
	}

	@Test
	public void theFinalPictureIsPixelForPixelThePlainWaysForWholeFramesAndAnyPart() {
		Random r = new Random(530);
		int[][] windows = {{1920, 1050, 50}, {1531, 867, 30}, {2560, 1400, 100}, {1403, 911, 75}, {1280, 720, 20}};
		for (int[] win : windows) {
			for (int[] viewport : new int[][] {null, {4, 4, 512, 334}, {37, 21, 700, 390}}) {
				int sw = win[0], sh = win[1];
				int[] frame = frame(sw, sh, win[2], viewport, 120, r);
				int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
				AcademySharpStretch.prepare(gw, gh, sw, sh, AcademyStretch.scale);
				assertTrue("the sharp 3D world is shown", AcademySharpStretch.clean(frame, sw, sw));
				int[] plain = new int[sw * sh], fast = new int[sw * sh];
				AcademyHiRes.drawnAt = System.nanoTime();
				AcademySharpStretch.fill(frame, sw, plain, sw, 0, 0, sw, sh);
				AcademySharpStretch.fillRows(frame, sw, fast, sw, 0, 0, sw, sh);
				assertArrayEquals("whole frame " + sw + "x" + sh, plain, fast);
				for (int k = 0; k < 25; k++) {
					int x0 = r.nextInt(sw), y0 = r.nextInt(sh), x1 = x0 + 1 + r.nextInt(sw - x0), y1 = y0 + 1 + r.nextInt(sh - y0);
					Arrays.fill(plain, 7);
					Arrays.fill(fast, 7);
					AcademyHiRes.drawnAt = System.nanoTime();
					AcademySharpStretch.fill(frame, sw, plain, sw, x0, y0, x1, y1);
					AcademySharpStretch.fillRows(frame, sw, fast, sw, x0, y0, x1, y1);
					assertArrayEquals("part " + x0 + "," + y0 + " to " + x1 + "," + y1 + " of " + sw + "x" + sh, plain, fast);
				}
			}
		}
	}

	@Test
	public void theWorldsPixelsAreShownWhereNothingWasDrawnOverThem() {
		Random r = new Random(7);
		int sw = 1920, sh = 1050;
		int[] frame = frame(sw, sh, 50, null, 0, r);
		AcademySharpStretch.prepare(GameShell.canvasWidth, GameShell.canvasHeight, sw, sh, AcademyStretch.scale);
		int[] out = new int[sw * sh];
		AcademyHiRes.drawnAt = System.nanoTime();
		AcademySharpStretch.fillRows(frame, sw, out, sw, 0, 0, sw, sh);
		assertArrayEquals("an untouched world: the big picture itself", Arrays.copyOf(AcademyHiRes.hi, sw * sh), out);
	}

	@Test
	public void theSpansAreWhereTheFrameIsNotTheWorldsCopy() {
		int gw = 40, stride = 50;
		int[] px = new int[stride * 3], down = new int[stride * 3];
		for (int c : new int[] {3, 4, 5, 30, 39}) {
			px[stride + c] = 9; // row 1: 3..5, then 30 (25 away: its own span), then 39 (9 away: joined to 30's)
		}
		px[2 * stride + 45] = 9; // row 2: only beyond the game's columns
		AcademySharpStretch.findSpans(px, down, stride, gw, 0, 3);
		int[][] rows = new int[3][];
		java.lang.reflect.Field at, sp;
		try {
			at = AcademySharpStretch.class.getDeclaredField("spanAt");
			sp = AcademySharpStretch.class.getDeclaredField("spans");
			at.setAccessible(true);
			sp.setAccessible(true);
			int[] a = (int[]) at.get(null), s = (int[]) sp.get(null);
			for (int i = 0; i < 3; i++) {
				rows[i] = Arrays.copyOfRange(s, a[i], a[i + 1]);
			}
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
		assertArrayEquals(new int[0], rows[0]);
		assertArrayEquals(new int[] {3, 6, 30, 40}, rows[1]);
		assertArrayEquals(new int[0], rows[2]);
	}

	/** AcademyHiRes.reduce as it was written first: every pixel of the copy -1, then the viewport one by one. */
	private static int[][] plainReduce(int[] before, int stride, int rows, int[] v, int[] hi, int hiW, double s, int hl, int ht, int hr, int hb) {
		int[] frame = before.clone(), down = new int[stride * rows];
		Arrays.fill(down, -1);
		if (hr > hl && hb > ht) {
			for (int y = Math.max(0, v[1]); y < Math.min(rows, v[1] + v[3]); y++) {
				for (int x = Math.max(0, v[0]); x < Math.min(stride, v[0] + v[2]); x++) {
					int hx = Math.max(hl, Math.min(hr - 1, (int) ((x + 0.5) * s))), hy = Math.max(ht, Math.min(hb - 1, (int) ((y + 0.5) * s)));
					frame[y * stride + x] = down[y * stride + x] = hi[hy * hiW + hx] & 0xFFFFFF;
				}
			}
		}
		return new int[][] {frame, down};
	}

	@Test
	public void theReducedCopyAndItsEdgeAreThePlainWaysThroughChangingViewports() {
		Random r = new Random(11);
		int sw = 1920, sh = 1050;
		stretch(sw, sh, 50);
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[sw * sh + 1];
		int[][] viewports = {{0, 0, gw, gh}, {0, 0, gw, gh}, {4, 4, 512, 334}, {4, 4, 512, 334}, {100, 50, 700, 500}, {0, 0, gw, gh}, {-6, -3, gw + 12, gh + 9}, {0, 0, gw, gh}};
		for (int[] v : viewports) {
			for (int i = 0; i < frame.length - 1; i++) {
				frame[i] = r.nextInt() & 0xffffff;
			}
			int[] before = Arrays.copyOf(frame, sw * sh);
			SoftwareRaster.setSize(frame, sw, sh);
			SoftwareRaster.setClip(Math.max(0, v[0]), Math.max(0, v[1]), Math.min(sw, v[0] + v[2]), Math.min(sh, v[1] + v[3]));
			Rasteriser.prepare();
			AcademyHiRes.begin(v[0], v[1], v[2], v[3]);
			for (int y = AcademyHiRes.ht; y < AcademyHiRes.hb; y++) {
				for (int x = AcademyHiRes.hl; x < AcademyHiRes.hr; x++) {
					assertEquals("begin clears the big picture's viewport", 0, AcademyHiRes.hi[y * sw + x]);
					AcademyHiRes.hi[y * sw + x] = r.nextInt(); // any top byte: the copy drops it
				}
			}
			AcademyHiRes.end();
			int[][] plain = plainReduce(before, sw, sh, v, AcademyHiRes.hi, sw, AcademyStretch.scale, AcademyHiRes.hl, AcademyHiRes.ht, AcademyHiRes.hr, AcademyHiRes.hb);
			String where = "viewport " + Arrays.toString(v);
			assertArrayEquals(where + ": the game's frame", plain[0], Arrays.copyOf(frame, sw * sh));
			assertArrayEquals(where + ": the copy, -1 outside the viewport", plain[1], Arrays.copyOf(AcademyHiRes.down, sw * sh));
		}
	}

	@Test
	public void rowsAreAllDoneOnceWhetherFewOrMany() {
		for (int[] range : new int[][] {{0, 0}, {5, 6}, {3, 200}, {0, 1400}, {17, 1399}}) {
			int[] done = new int[1500];
			AcademyHiRes.rows(range[0], range[1], (a, b) -> {
				for (int y = a; y < b; y++) {
					synchronized (done) {
						done[y]++;
					}
				}
			});
			for (int y = 0; y < done.length; y++) {
				assertEquals("row " + y + " of " + Arrays.toString(range), y >= range[0] && y < range[1] ? 1 : 0, done[y]);
			}
		}
	}

	/** The lines in the game's own files and the calls between the stretch classes: a change that loses one fails here. */
	@Test
	public void everyHookIsInPlace() throws Exception {
		String sr = src("ScriptRunner.java"), hi = src("AcademyHiRes.java"), sharp = src("AcademySharpStretch.java");
		assertEquals("the scene's own clear is AcademyClear's, skipped while the big picture is drawn (begin cleared it)", 1,
			count(sr, "if (!AcademyClear.scene(left, top, width, height)) SoftwareRaster.fillRect(left, top, width, height, 0); // academy:"));
		assertEquals(1, count(src("AcademyClear.java"), "if (AcademyHiRes.cleared()) {"));
		assertEquals("right before the scene is drawn", 1, count(sr, "cleared the big picture the scene goes into\n\t\t\tSceneGraph.setPlainTile("));
		assertTrue("the clear comes after begin", sr.indexOf("AcademyHiRes.begin(left, top, width, height);") < sr.indexOf("if (!AcademyClear.scene("));
		assertEquals("begin clears by rows", 1, count(hi, "java.util.Arrays.fill(hi, y * hiW + hl, y * hiW + hr, 0);"));
		assertEquals("on all cores", 1, count(hi, "rows(ht, hb, (y0, y1) -> {"));
		assertEquals("the reduced copy by rows on all cores", 1, count(hi, "rows(y0, y1, (ya, yb) -> {"));
		assertEquals("the final picture finds the drawn-over spans", 1, count(sharp, "findSpans(px, AcademyHiRes.down, gw, gameW, y0[sy0], y1[sy1 - 1] + 1);"));
		assertEquals("and copies the rest, alone or in bands", 2, count(sharp, "fillClean(px, gw, dst, sw, sx0,"));
	}
}
