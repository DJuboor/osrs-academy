package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/** The HD plugin's options in the renderer's own terms (AcademyHd), and that our windows ask for either mode's drawing. */
public class AcademyHdTest {
	private final int tiles = GlobalConfig.TILE_DISTANCE, view = GlobalConfig.VIEW_DISTANCE, samples = Preferences.antiAliasingMode;
	private final float fade = GlobalConfig.VIEW_FADE_DISTANCE;

	@After
	public void back() {
		GlobalConfig.TILE_DISTANCE = tiles;
		GlobalConfig.VIEW_DISTANCE = view;
		GlobalConfig.VIEW_FADE_DISTANCE = fade;
		Preferences.antiAliasingMode = samples;
	}

	@Test
	public void theOptionsReachTheRendererWithinWhatItCanDraw() {
		AcademyHd.apply(56, 100, 1);
		assertEquals("the game's own distance", 56 * 128, GlobalConfig.VIEW_DISTANCE);
		assertEquals("the game's own fog", 512.0F, GlobalConfig.VIEW_FADE_DISTANCE, 0.01F);
		assertFalse("the same again changes nothing, so HD is not started anew", AcademyHd.apply(56, 100, 1));
		assertTrue(AcademyHd.apply(500, 0, 9));
		assertEquals(AcademyHd.MOST, GlobalConfig.TILE_DISTANCE);
		assertEquals("4x or 8x at most", 2, Preferences.antiAliasingMode);
		assertTrue("fog that starts where it ends is undefined in OpenGL", GlobalConfig.VIEW_FADE_DISTANCE > 0);
		assertTrue("the far plane fits the scene's short", GlobalConfig.VIEW_DISTANCE <= Short.MAX_VALUE);
	}

	/** SoftwareRaster has no picture to draw on in HD: one call from an open window ended the game (All Settings' World). */
	@Test
	public void theSettingsWindowsDrawInEitherMode() throws java.io.IOException {
		for (String name : new String[] {"AcademySettings", "AcademyWorld"}) {
			String code = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/rt4/" + name + ".java")), "UTF-8");
			assertFalse(name + " draws through AcademyDraw", code.contains("SoftwareRaster."));
		}
	}

	/** Stretched, the game's height scaled is up to a game pixel taller than the window: what is over goes off the bottom, as in software. */
	@Test
	public void theStretchedPictureKeepsItsTopEdge() {
		AcademyStretch.Plan p = AcademyStretch.plan(true, 50, false, 1826, 1294);
		int bottom = AcademyGlUi.bottom(p.shownH, p.gameH, p.scale);
		assertTrue("under a game pixel is cut off: " + bottom, bottom <= 0 && bottom > -p.scale - 1);
		assertEquals("the top is the window's top", p.shownH, bottom + (int) (p.gameH * p.scale + 0.5));
		assertEquals("unstretched, nothing moves", 0, AcademyGlUi.bottom(1294, 1294, 1.0));
	}
}
