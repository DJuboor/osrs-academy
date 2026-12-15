package rt4;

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

/** Stretched Mode's sharp 3D world (AcademyHiRes). */
public class AcademyHiResTest {
	private final int fw = GameShell.frameWidth, fh = GameShell.frameHeight, cw = GameShell.canvasWidth, ch = GameShell.canvasHeight;
	private final double cs = GameShell.canvasScale;
	private final int state = client.gameState;

	@After
	public void off() {
		AcademyHiRes.focal = 512;
		AcademyHiRes.drawnAt = 0;
		AcademyStretch.set(false, 50, false, false);
		GameShell.frameWidth = GameShell.canvasWidth = 1024;
		GameShell.frameHeight = GameShell.canvasHeight = 768;
		AcademyStretch.apply();
		GameShell.frameWidth = fw;
		GameShell.frameHeight = fh;
		GameShell.canvasWidth = cw;
		GameShell.canvasHeight = ch;
		GameShell.canvasScale = cs;
		client.gameState = state;
		SoftwareRaster.pixels = null;
	}

	private static void stretch(int w, int h, int percent, boolean integer, boolean fast, boolean sharp3d) {
		GameShell.canvasScale = 1.0;
		GameShell.frameWidth = GameShell.canvasWidth = w;
		GameShell.frameHeight = GameShell.canvasHeight = h;
		AcademyStretch.set(true, percent, integer, fast, sharp3d);
		GameShell.frameWidth = w;
		AcademyStretch.apply();
	}

	private static String src(String f) throws Exception {
		return new String(Files.readAllBytes(Paths.get("src/main/java/rt4/" + f)), StandardCharsets.UTF_8);
	}

	private static int count(String s, String what) {
		return s.split(java.util.regex.Pattern.quote(what), -1).length - 1;
	}

	@Test
	public void onOnlyWhenStretchedWithTheOptionAndNotTheFastOne() {
		stretch(2560, 1400, 50, false, false, true);
		assertTrue(AcademyStretch.hiRes());
		assertTrue(AcademyStretch.sharp());
		stretch(2560, 1400, 100, true, false, true);
		assertTrue("whole number scales too", AcademyStretch.hiRes());
		assertTrue("drawn by AcademySharpStretch, which lays the world over", AcademyStretch.sharp());
		stretch(2560, 1400, 50, false, true, true);
		assertFalse("Increased performance mode", AcademyStretch.hiRes());
		stretch(2560, 1400, 50, false, false, false);
		assertFalse("the option off", AcademyStretch.hiRes());
		AcademyStretch.set(false, 50, false, false, true);
		GameShell.frameWidth = GameShell.canvasWidth = 2560;
		GameShell.canvasHeight = 1400;
		AcademyStretch.apply();
		assertFalse("Stretched Mode off", AcademyStretch.hiRes());
	}

	@Test
	public void theWidenedProjectionIsTheGamesAtItsSize() {
		assertEquals(512, AcademyHiRes.focal);
		for (int x = -5000; x <= 5000; x += 37) {
			for (int z = 50; z < 9000; z += 211) {
				assertEquals((x << 9) / z, x * AcademyHiRes.focal / z);
			}
		}
		assertEquals(77, AcademyHiRes.down(77));
		AcademyHiRes.focal = 768; // one and a half times
		assertEquals(100, AcademyHiRes.down(150));
		assertEquals(-100, AcademyHiRes.down(-150));
		assertEquals("behind the camera stays so", -5000, AcademyHiRes.down(-5000));
		assertEquals("texture steps follow the pixels", 2000, AcademyHiRes.step(3000));
	}

	@Test
	public void theSceneIsDrawnIntoTheBigPictureAndReducedBack() {
		stretch(1920, 1050, 50, false, false, true); // game 1280 x 700, screen 1920 x 1050
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[gw * gh + 1];
		SoftwareRaster.setSize(frame, gw, gh);
		SoftwareRaster.setClip(100, 50, 100 + 600, 50 + 400);
		Rasteriser.prepare();
		AcademyHiRes.begin(100, 50, 600, 400);
		assertEquals(768, AcademyHiRes.focal);
		assertEquals(1920, SoftwareRaster.width);
		assertEquals("the viewport at its place in the big picture", 150, SoftwareRaster.clipLeft);
		assertEquals(75, SoftwareRaster.clipTop);
		assertEquals(1050, SoftwareRaster.clipRight);
		assertEquals(675, SoftwareRaster.clipBottom);
		assertEquals(450, Rasteriser.centerX);
		SoftwareRaster.fillRect(150, 75, 900, 600, 0x336699); // "the world"
		AcademyHiRes.end();
		assertEquals(512, AcademyHiRes.focal);
		assertTrue(SoftwareRaster.pixels == frame);
		assertEquals(100, SoftwareRaster.clipLeft);
		assertEquals(300, Rasteriser.centerX);
		assertEquals("reduced into the game's viewport", 0x336699, frame[60 * gw + 120]);
		assertEquals("nothing outside it", 0, frame[10 * gw + 10]);
		assertEquals(0x336699, AcademyHiRes.down[60 * gw + 120]);
		assertEquals(-1, AcademyHiRes.down[10 * gw + 10]);
	}

	@Test
	public void untouchedWorldPixelsShowTheBigPictureAndDrawnOverOnesTheFrame() {
		stretch(1920, 1050, 50, false, false, true);
		client.gameState = 30;
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[gw * gh + 1];
		SoftwareRaster.setSize(frame, gw, gh);
		SoftwareRaster.setClip(0, 0, gw, gh);
		Rasteriser.prepare();
		AcademyHiRes.begin(0, 0, gw, gh);
		// the world at the screen's size: one-pixel stripes the game's size could never hold
		for (int y = 0; y < 1050; y++) {
			for (int x = 0; x < 1920; x++) {
				AcademyHiRes.hi[y * 1920 + x] = (x & 1) == 0 ? 0xffffff : 0x000080;
			}
		}
		AcademyHiRes.end();
		SoftwareRaster.fillRect(400, 300, 100, 50, 0xff0000); // something drawn over the world (an interface)
		BufferedImage canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		Graphics g = AcademyStretch.graphics(canvas.createGraphics());
		assertTrue(AcademySharpStretch.draw(g, frame, gw, gh, 0, 0, gw, gh));
		g.dispose();
		assertEquals("the world's own pixel", 0xffffff, canvas.getRGB(100, 100) & 0xffffff);
		assertEquals(0x000080, canvas.getRGB(101, 100) & 0xffffff);
		assertEquals(0xffffff, canvas.getRGB(1000, 900) & 0xffffff);
		assertEquals("the interface over it, enlarged", 0xff0000, canvas.getRGB(675, 487) & 0xffffff);
		client.gameState = 10; // the title screen: never the world
		canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		g = AcademyStretch.graphics(canvas.createGraphics());
		AcademySharpStretch.draw(g, frame, gw, gh, 0, 0, gw, gh);
		g.dispose();
		assertEquals((canvas.getRGB(100, 100) & 0xffffff), (canvas.getRGB(101, 100) & 0xffffff));
	}

	@Test
	public void offItLeavesTheSceneAlone() {
		stretch(1920, 1050, 50, false, false, false);
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		int[] frame = new int[gw * gh + 1];
		SoftwareRaster.setSize(frame, gw, gh);
		AcademyHiRes.begin(0, 0, gw, gh);
		assertEquals(512, AcademyHiRes.focal);
		assertTrue(SoftwareRaster.pixels == frame);
		AcademyHiRes.end();
		assertTrue(SoftwareRaster.pixels == frame);
	}

	@Test
	public void theWalkAndHoverPointsAreMovedForTheSceneAndBack() {
		stretch(1920, 1050, 50, false, false, true);
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight;
		SoftwareRaster.setSize(new int[gw * gh + 1], gw, gh);
		MiniMenu.walkPending = true;
		MiniMenu.walkDestTileX = -40;
		MiniMenu.walkDestTileY = 20;
		AcademyHiRes.begin(0, 0, gw, gh);
		assertEquals(-60, MiniMenu.walkDestTileX);
		assertEquals(30, MiniMenu.walkDestTileY);
		AcademyHiRes.end();
		assertEquals(-40, MiniMenu.walkDestTileX);
		assertEquals(20, MiniMenu.walkDestTileY);
		MiniMenu.walkPending = false;
	}

	@Test
	public void aFrameTheWindowsSizeIsDrawnSharpToo() {
		// DisplayMode makes the software frame the window's size; the stretched game draws in its top left corner
		stretch(1920, 1050, 50, false, false, true);
		client.gameState = 30;
		int gw = GameShell.canvasWidth, gh = GameShell.canvasHeight, bw = 1920, bh = 1050;
		int[] frame = new int[bw * bh + 1];
		SoftwareRaster.setSize(frame, bw, bh);
		SoftwareRaster.setClip(0, 0, gw, gh);
		Rasteriser.prepare();
		AcademyHiRes.begin(0, 0, gw, gh);
		assertEquals("the world is drawn big", 768, AcademyHiRes.focal);
		java.util.Arrays.fill(AcademyHiRes.hi, 0x00ff00);
		AcademyHiRes.end();
		assertTrue(SoftwareRaster.pixels == frame);
		assertEquals(bw, SoftwareRaster.width);
		assertEquals(0x00ff00, frame[699 * bw + 1279]);
		SoftwareRaster.fillRect(400, 300, 100, 50, 0xff0000);
		BufferedImage canvas = new BufferedImage(1920, 1050, BufferedImage.TYPE_INT_RGB);
		Graphics g = AcademyStretch.graphics(canvas.createGraphics());
		assertTrue(AcademySharpStretch.draw(g, frame, bw, bh, 0, 0, bw, bh));
		g.dispose();
		assertEquals(0xff0000, canvas.getRGB(675, 487) & 0xffffff);
		assertEquals(0x00ff00, canvas.getRGB(1900, 1000) & 0xffffff);
		assertEquals(0x00ff00, canvas.getRGB(100, 100) & 0xffffff);
	}

	/** The lines in the game's files the sharp 3D world hangs on: a change that drops one fails here. */
	@Test
	public void theGamesFilesStillCallIt() throws Exception {
		String model = src("SoftwareModel.java"), scene = src("SceneGraph.java");
		assertEquals("SoftwareModel's projection (render's cull, pick and vertices; the near-plane clip)", 20, count(model, "AcademyHiRes.focal"));
		assertEquals("SceneGraph's tiles and visibility", 14, count(scene, "AcademyHiRes.focal"));
		assertEquals("no tile is projected at the old fixed distance", 0, count(scene, "<< 9) /"));
		assertEquals("only setCamera's and renderOnInterface's (interfaces, never in the scene) keep it", 4, count(model, "<< 9) /"));
		assertEquals("both textured triangles", 2, count(src("Rasteriser.java"), "texScanStepC = AcademyHiRes.step(texScanStepC)"));
		String sr = src("ScriptRunner.java");
		assertEquals(1, count(sr, "AcademyHiRes.begin(left, top, width, height);"));
		assertEquals(1, count(sr, "AcademyHiRes.end();"));
		assertEquals("hulls", 2, count(src("AcademyRuneLite.java"), "AcademyHiRes.down(screen"));
		assertEquals("outlines", 6, count(src("AcademyOutline.java"), "AcademyHiRes.down(screen"));
	}
}
