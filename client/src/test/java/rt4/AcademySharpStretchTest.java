package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** Stretched Mode's sharp smooth picture (AcademySharpStretch). */
public class AcademySharpStretchTest {
	private final int fw = GameShell.frameWidth, fh = GameShell.frameHeight, cw = GameShell.canvasWidth, ch = GameShell.canvasHeight;
	private final double cs = GameShell.canvasScale;

	@After
	public void off() {
		AcademyStretch.set(false, 50, false, false);
		GameShell.frameWidth = GameShell.canvasWidth = 1024;
		GameShell.frameHeight = GameShell.canvasHeight = 768;
		AcademyStretch.apply();
		GameShell.frameWidth = fw;
		GameShell.frameHeight = fh;
		GameShell.canvasWidth = cw;
		GameShell.canvasHeight = ch;
		GameShell.canvasScale = cs;
	}

	private static void stretch(int w, int h, boolean fast) {
		GameShell.canvasScale = 1.0;
		GameShell.frameWidth = GameShell.canvasWidth = w;
		GameShell.frameHeight = GameShell.canvasHeight = h;
		AcademyStretch.set(true, 50, false, fast);
		GameShell.frameWidth = w;
		AcademyStretch.apply();
	}

	@Test
	public void atOneAndAHalfMostScreenPixelsTakeOneGamePixelWhole() {
		int whole = 0;
		for (int i = 0; i < 300; i++) {
			int[] t = AcademySharpStretch.tap(i, 1.5, 200);
			assertTrue(t[2] >= 0 && t[2] < 256);
			if (t[2] == 0) {
				whole++;
			}
		}
		// sharp bilinear at 1.5 (as twice, brought down): two in three screen pixels are one game pixel whole; plain
		// bilinear has none
		assertEquals(200, whole);
	}

	@Test
	public void theTapsFollowTheGamePixelsInOrderAndStayInside() {
		int last = 0;
		for (int i = 0; i < 1920; i++) {
			int[] t = AcademySharpStretch.tap(i, 1.5, 1280);
			assertTrue(t[0] >= last && t[0] <= t[1] && t[1] <= t[0] + 1 && t[1] < 1280);
			int over = (int) Math.floor((i + 0.5) / 1.5); // the game pixel under this screen pixel's middle
			assertTrue("screen pixel " + i, t[0] == over || t[1] == over);
			last = t[0];
		}
		int[] edge = AcademySharpStretch.tap(0, 1.5, 1280);
		assertEquals(0, edge[0]);
		edge = AcademySharpStretch.tap(1919, 1.5, 1280);
		assertEquals(1279, edge[1]);
	}

	@Test
	public void aCheckerboardStaysCrispWhereSmoothEnlargingWouldGreyIt() throws Exception {
		stretch(1920, 1050, false); // game 1280 x 700, shown 1920 x 1050 at 1.5
		assertTrue(AcademyStretch.sharp());
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] px = new int[gw * gh + 1];
		for (int y = 0; y < gh; y++) {
			for (int x = 0; x < gw; x++) {
				px[y * gw + x] = ((x / 2 + y / 2) & 1) == 0 ? 0xffffff : 0x000000; // 2 x 2 squares: OSRS-sized text strokes
			}
		}
		BufferedImage canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		Graphics g = AcademyStretch.graphics(canvas.createGraphics());
		assertTrue(AcademySharpStretch.draw(g, px, gw, gh, 0, 0, gw, gh));
		g.dispose();
		int pure = 0, n = 0;
		for (int y = 0; y < 1049; y++) {
			for (int x = 0; x < 1920; x++, n++) {
				int v = canvas.getRGB(x, y) & 0xffffff;
				if (v == 0xffffff || v == 0) {
					pure++;
				}
			}
		}
		assertTrue("solid black or white: " + pure + " of " + n, pure > n * 0.5);
		// the same board through plain bilinear enlarging, as before
		BufferedImage game = new BufferedImage(gw, gh, BufferedImage.TYPE_INT_RGB);
		game.setRGB(0, 0, gw, gh, px, 0, gw);
		BufferedImage soft = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D s = soft.createGraphics();
		s.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		s.scale(1.5, 1.5);
		s.drawImage(game, 0, 0, null);
		s.dispose();
		int softPure = 0;
		for (int y = 0; y < 1049; y++) {
			for (int x = 0; x < 1920; x++) {
				int v = soft.getRGB(x, y) & 0xffffff;
				if (v == 0xffffff || v == 0) {
					softPure++;
				}
			}
		}
		assertTrue("sharper than before: " + pure + " vs " + softPure, pure > softPure * 1.3);
	}

	@Test
	public void aRedrawnRectangleChangesOnlyTheScreenAroundIt() {
		stretch(1920, 1050, false);
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] px = new int[gw * gh + 1];
		BufferedImage canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		Graphics g = AcademyStretch.graphics(canvas.createGraphics());
		AcademySharpStretch.draw(g, px, gw, gh, 0, 0, gw, gh);
		java.util.Arrays.fill(px, 0x00ff00);
		AcademySharpStretch.draw(g, px, gw, gh, 100, 100, 50, 40); // the game redrew only this
		g.dispose();
		assertEquals(0x00ff00, canvas.getRGB(200, 180) & 0xffffff);
		assertEquals("outside it nothing was drawn", 0, canvas.getRGB(600, 600) & 0xffffff);
		assertEquals(0, canvas.getRGB(10, 10) & 0xffffff);
	}

	@Test
	public void wholeNumbersTheFastOptionAndOffAreNotItsToDraw() {
		stretch(1200, 700, true);
		assertFalse(AcademyStretch.sharp());
		stretch(1200, 700, false);
		assertTrue(AcademyStretch.sharp());
		Graphics g = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB).createGraphics();
		assertFalse("a frame of another size (the login screen's own)", AcademySharpStretch.draw(g, new int[101], 10, 10, 0, 0, 10, 10));
		AcademyStretch.set(false, 50, false, false);
		GameShell.frameWidth = GameShell.canvasWidth = 1200;
		GameShell.canvasHeight = 700;
		AcademyStretch.apply();
		assertFalse(AcademyStretch.sharp());
	}

	@Test
	public void aFullFrameAt1080pIsQuickEnough() {
		stretch(1920, 1050, false); // game 1280 x 700
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] px = new int[gw * gh + 1];
		java.util.Random r = new java.util.Random(1);
		for (int i = 0; i < px.length; i++) {
			px[i] = r.nextInt(0x1000000);
		}
		BufferedImage canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		Graphics g = AcademyStretch.graphics(canvas.createGraphics());
		for (int i = 0; i < 10; i++) {
			AcademySharpStretch.draw(g, px, gw, gh, 0, 0, gw, gh); // warm up
		}
		long t = System.nanoTime();
		for (int i = 0; i < 20; i++) {
			AcademySharpStretch.draw(g, px, gw, gh, 0, 0, gw, gh);
		}
		double ms = (System.nanoTime() - t) / 20 / 1e6;
		System.out.println("sharp stretch, full 1920 x 1050 frame: " + ms + " ms");
		assertTrue(ms + " ms a frame", ms < 40); // a slow shared test machine; a desktop is several times faster
	}

	@Test
	public void sharpPictureOnAllCoresIsTheSame() {
		int gw = 1707, gh = 960, sw = 2560, sh = 1440;
		int[] px = new int[gw * gh];
		java.util.Random r = new java.util.Random(4);
		for (int i = 0; i < px.length; i++) {
			px[i] = r.nextInt(0x1000000);
		}
		int[] one = new int[sw * sh], all = new int[sw * sh];
		setTaps(gw, gh, sw, sh); // the column and row taps for 1.5 times
		AcademySharpStretch.fill(px, gw, one, sw, 0, 0, sw, sh);
		AcademySharpStretch.fillRows(px, gw, all, sw, 0, 0, sw, sh);
		assertArrayEquals(one, all);
		java.util.Arrays.fill(all, 0);
		AcademySharpStretch.fillRows(px, gw, all, sw, 10, 33, 2000, 1111);
		for (int y = 33; y < 1111; y++) {
			for (int x = 10; x < 2000; x++) {
				assertEquals(one[y * sw + x], all[y * sw + x]);
			}
		}
	}

	private static void setTaps(int gw, int gh, int sw, int sh) {
		try {
			java.lang.reflect.Method m = AcademySharpStretch.class.getDeclaredMethod("prepare", int.class, int.class, int.class, int.class, double.class);
			m.setAccessible(true);
			m.invoke(null, gw, gh, sw, sh, 1.5);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	@Test
	public void theFrameBufferStillCallsIt() throws Exception {
		String fb = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/BufferedImageFrameBuffer.java")), StandardCharsets.UTF_8);
		assertEquals("BufferedImageFrameBuffer.draw and drawAt", 2, fb.split("AcademySharpStretch.draw\\(", -1).length - 1);
		String sharp = new String(Files.readAllBytes(Paths.get("src/main/java/rt4/AcademySharpStretch.java")), StandardCharsets.UTF_8);
		assertTrue("the picture is worked out on all cores", sharp.contains("fillRows(px, bw, out, sw, sx0, sy0, sx1, sy1);"));
	}
}
