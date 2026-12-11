package rt4;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

public class AcademyHintArrowsTest {
	private static final int SCENE = 0x3c8a2e, OVERLAY = 0x00ff00, ARROW = 0xffff00, W = 20, H = 20;

	@Test
	public void theTutorialsArrowIsDrawnOverAPluginsOverlay() {
		int[] screen = new int[W * H];
		int[] savedPixels = SoftwareRaster.pixels;
		int savedW = SoftwareRaster.width, savedH = SoftwareRaster.height;
		try {
			SoftwareRaster.setSize(screen, W, H);
			SoftwareSprite arrow = new SoftwareSprite(4, 4);
			Arrays.fill(arrow.pixels, ARROW);
			frame(arrow, true); // the first frame: no overlay pass seen yet, so the arrow goes with the scene
			assertEquals("before an overlay pass the arrow is drawn with the scene", OVERLAY, screen[3 * W + 3]);
			frame(arrow, true);
			assertEquals("the arrow over the overlay at the same spot", ARROW, screen[3 * W + 3]);
			assertEquals("the overlay elsewhere", OVERLAY, screen[10 * W + 10]);
			frame(arrow, false); // the overlay pass stops (another layout): that frame's arrow is lost
			frame(arrow, false);
			assertEquals("and from then on the arrow is drawn with the scene again", ARROW, screen[3 * W + 3]);
		} finally {
			SoftwareRaster.setSize(savedPixels, savedW, savedH);
		}
	}

	/** One frame: the scene with an arrow at (2, 2), then, with [overlays], a plugin's overlay over all of it. */
	private static void frame(Sprite arrow, boolean overlays) {
		AcademyHintArrows.sceneStart();
		Arrays.fill(SoftwareRaster.pixels, SCENE);
		AcademyHintArrows.render(arrow, 2, 2);
		if (overlays) {
			Arrays.fill(SoftwareRaster.pixels, OVERLAY);
			AcademyHintArrows.drawKept();
		}
	}
}
