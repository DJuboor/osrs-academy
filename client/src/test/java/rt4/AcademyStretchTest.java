package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Canvas;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import org.junit.After;
import org.junit.Test;

/** Stretched Mode (AcademyStretch), and the places in the game's files that call it. */
public class AcademyStretchTest {
	private final int fw = GameShell.frameWidth, fh = GameShell.frameHeight, cw = GameShell.canvasWidth, ch = GameShell.canvasHeight;
	private final double cs = GameShell.canvasScale;

	@After
	public void off() {
		AcademyStretch.pageEnlarges = false;
		AcademyStretch.set(false, 50, false, false);
		GameShell.frameWidth = GameShell.canvasWidth = 1024;
		GameShell.frameHeight = GameShell.canvasHeight = 768;
		AcademyStretch.apply(); // scale 1 again
		GameShell.frameWidth = fw;
		GameShell.frameHeight = fh;
		GameShell.canvasWidth = cw;
		GameShell.canvasHeight = ch;
		GameShell.canvasScale = cs;
	}

	@Test
	public void offTheGameIsTheWindowsSize() {
		AcademyStretch.Plan p = AcademyStretch.plan(false, 50, false, 1920, 1050);
		assertEquals(1920, p.gameW);
		assertEquals(1050, p.gameH);
		assertEquals(1.0, p.scale, 0);
		p = AcademyStretch.plan(true, 0, false, 1920, 1050);
		assertEquals("0 per cent is no stretch", 1.0, p.scale, 0);
	}

	@Test
	public void fiftyPerCentIsOneAndAHalfTimesAndFillsTheWindow() {
		AcademyStretch.Plan p = AcademyStretch.plan(true, 50, false, 1920, 1050);
		assertEquals(1280, p.gameW);
		assertEquals(700, p.gameH);
		assertEquals(1920, p.shownW);
		assertEquals(1050, p.shownH);
		assertEquals(1.5, p.scale, 0.001);
		p = AcademyStretch.plan(true, 100, false, 2560, 1400);
		assertEquals(1280, p.gameW);
		assertEquals(700, p.gameH);
		assertEquals(2.0, p.scale, 0.001);
	}

	@Test
	public void theGameKeepsItsShapeAndThePictureCoversTheWindow() {
		for (int w = 800; w <= 3840; w += 97) {
			for (int h = 560; h <= 2160; h += 89) {
				for (int percent : new int[] {25, 50, 100, 150}) {
					AcademyStretch.Plan p = AcademyStretch.plan(true, percent, false, w, h);
					String at = w + "x" + h + " at " + percent;
					assertTrue(at, p.gameW >= AcademyStretch.MIN_W && p.gameH >= AcademyStretch.MIN_H);
					assertTrue(at, p.gameW <= w && p.gameH <= h && p.scale >= 1.0);
					assertEquals(at, w, p.shownW);
					assertEquals(at, h, p.shownH);
					// one scale both ways: the picture reaches both edges and overhangs under a game pixel
					assertTrue(at, p.gameW * p.scale >= w - 1e-6 && p.gameH * p.scale >= h - 1e-6);
					assertTrue(at, p.gameW * p.scale < w + p.scale + 1e-6 && p.gameH * p.scale < h + p.scale + 1e-6);
				}
			}
		}
	}

	@Test
	public void neverUnderTheGamesLeastSize() {
		AcademyStretch.Plan p = AcademyStretch.plan(true, 100, false, 1000, 700); // twice would be 500 x 350
		assertEquals(765, p.gameW);
		assertEquals(536, p.gameH);
		p = AcademyStretch.plan(true, 100, false, 765, 534);
		assertEquals("no room to stretch", 1.0, p.scale, 0);
		p = AcademyStretch.plan(true, 100, false, 700, 500); // smaller than the least size (the window cannot be, the test can)
		assertEquals(700, p.gameW);
		assertEquals(1.0, p.scale, 0);
	}

	@Test
	public void integerScalingIsAWholeNumberOfScreenPixelsAGamePixel() {
		AcademyStretch.Plan p = AcademyStretch.plan(true, 100, true, 2560, 1401);
		assertEquals(2.0, p.scale, 0);
		assertEquals(1280, p.gameW);
		assertEquals(700, p.gameH);
		assertEquals(2560, p.shownW);
		assertEquals("the largest whole multiple that fits", 1400, p.shownH);
		p = AcademyStretch.plan(true, 50, true, 3840, 2100); // one and a half rounds to twice
		assertEquals(2.0, p.scale, 0);
		p = AcademyStretch.plan(true, 200, true, 3840, 2100);
		assertEquals(3.0, p.scale, 0);
		assertEquals(1280, p.gameW);
		p = AcademyStretch.plan(true, 100, true, 1920, 1050); // twice would put the game under its least height
		assertEquals(1.0, p.scale, 0);
		assertEquals(1920, p.gameW);
	}

	@Test
	public void theGameIsLaidOutSmallerAndTheMouseComesBackInItsCoordinates() {
		GameShell.canvasScale = 1.25; // a high-DPI screen's own factor
		GameShell.frameWidth = GameShell.canvasWidth = 1920;
		GameShell.frameHeight = GameShell.canvasHeight = 1050;
		AcademyStretch.set(true, 50, false, false);
		GameShell.frameWidth = 1920; // here the test is the game
		AcademyStretch.apply();
		assertEquals(1280, GameShell.canvasWidth);
		assertEquals(700, GameShell.canvasHeight);
		assertEquals(1.5, AcademyStretch.scale, 0.001);
		assertEquals("the renderer's factor: the screen's times ours", 1.875, GameShell.canvasScale, 0.001);
		assertEquals("the canvas on screen stays the window's size", 1920, AcademyStretch.shownW(1280));
		assertEquals(1050, AcademyStretch.shownH(700));
		assertEquals("another size is left alone", 765, AcademyStretch.shownW(765));
		MouseEvent e = new MouseEvent(new Canvas(), MouseEvent.MOUSE_MOVED, 0, 0, 1919, 1049, 1, false);
		AcademyStretch.mouse(e);
		assertEquals(1279, e.getX());
		assertEquals(699, e.getY());
		e = new MouseEvent(new Canvas(), MouseEvent.MOUSE_PRESSED, 0, 0, 300, 150, 1, false, MouseEvent.BUTTON1);
		AcademyStretch.mouse(e);
		assertEquals(200, e.getX());
		assertEquals(100, e.getY());
		assertEquals(MouseEvent.BUTTON1, e.getButton());
		// off again: the window's size, the screen's own factor, the mouse untouched
		AcademyStretch.set(false, 50, false, false);
		GameShell.frameWidth = GameShell.canvasWidth = 1920;
		GameShell.canvasHeight = 1050;
		AcademyStretch.apply();
		assertEquals(1920, GameShell.canvasWidth);
		assertEquals(1.25, GameShell.canvasScale, 0.001);
		e = new MouseEvent(new Canvas(), MouseEvent.MOUSE_MOVED, 0, 0, 300, 150, 1, false);
		AcademyStretch.mouse(e);
		assertEquals(300, e.getX());
	}

	@Test
	public void aBrowsersPageEnlargesTheFrameItself() {
		GameShell.frameWidth = GameShell.canvasWidth = 1920;
		GameShell.frameHeight = GameShell.canvasHeight = 1050;
		AcademyStretch.set(true, 50, false, false, true);
		GameShell.frameWidth = 1920; // here the test is the game
		AcademyStretch.apply();
		assertTrue("a desktop's frame is enlarged here, sharp", AcademyStretch.sharp() && AcademyStretch.hiRes());
		AcademyStretch.page(true);
		assertEquals("the layout is the same", 1280, GameShell.canvasWidth);
		assertEquals(1.5, AcademyStretch.scale, 0);
		assertTrue("the frame is handed over at the game's own size", !AcademyStretch.sharp() && !AcademyStretch.hiRes());
		java.awt.image.BufferedImage to = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics2D g = (java.awt.Graphics2D) AcademyStretch.graphics(to.createGraphics());
		assertEquals("and drawn unscaled", 1.0, g.getTransform().getScaleX(), 0);
		g.dispose();
		assertEquals("the mouse still comes back in the game's coordinates", 100, AcademyStretch.game(150, AcademyStretch.scale));
	}

	/** The size the game's thread last saw stays: it may be making a frame buffer of it as the plugin starts. */
	@Test
	public void aChangedOptionMakesTheGameLayItsCanvasOutAgain() {
		GameShell.frameWidth = 1920;
		AcademyStretch.changed();
		AcademyStretch.set(true, 75, false, false);
		assertEquals(1920, GameShell.frameWidth);
		assertTrue("the game asks each frame (client.mainRedraw)", AcademyStretch.changed());
		assertFalse("once", AcademyStretch.changed());
		AcademyStretch.set(true, 75, false, true); // only how software draws it: no new layout
		assertFalse(AcademyStretch.changed());
	}

	/**
	 * The lines in the game's own files that Stretched Mode hangs on. A change that rewrites one of these places drops
	 * the line without a conflict anyone would notice in the game until it is switched on: this says which.
	 */
	@Test
	public void theGamesFilesStillCallIt() throws Exception {
		String shell = src("rt4/GameShell.java"), mode = src("rt4/DisplayMode.java"), mouse = src("rt4/Mouse.java");
		assertEquals("GameShell.updateCanvasSize", 1, count(shell, "AcademyStretch.apply();"));
		assertEquals("GameShell.mainRedrawWrapper", 1, count(shell, "canvasScale *= AcademyStretch.scale;"));
		assertEquals("DisplayMode.setWindowMode", 1, count(mode, "AcademyStretch.apply();"));
		assertEquals("Mouse: moved, dragged, released, pressed, entered", 5, count(mouse, "AcademyStretch.mouse(event);"));
		assertEquals("GlRenderer.init", 1, count(src("rt4/GlRenderer.java"), "AcademyStretch.scale != 1.0"));
		String canvas = src("rt4/GameCanvas.java");
		assertTrue("GameCanvas.setSize and getGraphics", canvas.contains("AcademyStretch.shownW(width)") && canvas.contains("AcademyStretch.graphics(super.getGraphics())"));
		assertTrue("client.mainRedraw lays out again when the size it last saw differs, or an option", src("rt4/client.java").contains("if (AcademyStretch.changed() | (w != GameShell.frameWidth || h != GameShell.frameHeight)) {"));
		assertEquals("the plugin is on the list", 1, count(src("net/runelite/client/plugins/PluginManager.java"), "stretchedmode.StretchedModePlugin.class"));
		assertEquals("client.main: the window's place (AcademyWindow)", 1, count(src("rt4/client.java"), "AcademyWindow.restore()"));
		assertEquals(1, count(src("rt4/client.java"), "AcademyWindow.watch();"));
	}

	private static String src(String path) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java", path)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what) {
		int n = 0;
		for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) {
			n++;
		}
		return n;
	}
}
