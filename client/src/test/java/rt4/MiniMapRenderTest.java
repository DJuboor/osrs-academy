package rt4;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

public class MiniMapRenderTest {
	private static final int SCENE = 0x3c8a2e, MAP = 0x6b8f3a, W = 40, H = 40;

	@Test
	public void theMinimapZoomedOutPastTheMapsEdgeDrawsBlackThereNotTheScene() {
		int[] screen = new int[W * H];
		Arrays.fill(screen, SCENE); // the 3D scene under the minimap
		int[] savedPixels = SoftwareRaster.pixels;
		int savedW = SoftwareRaster.width, savedH = SoftwareRaster.height;
		try {
			SoftwareRaster.setSize(screen, W, H);
			SoftwareSprite map = new SoftwareSprite(64, 64);
			Arrays.fill(map.pixels, MAP);
			int[] starts = new int[H], widths = new int[H];
			Arrays.fill(widths, W);
			// the player 6 px from the map's top-left corner, zoomed out 2x: the disc reaches past the map's edges
			map.renderRotated(0, 0, W, H, 6, 6, 0, 512, starts, widths);
			for (int i = 0; i < screen.length; i++) {
				int x = i % W, y = i / W;
				int expected = x < 17 || y < 17 ? 0 : MAP; // left of / above the map: black
				assertEquals("pixel " + x + "," + y, expected, screen[i]);
			}
		} finally {
			SoftwareRaster.setSize(savedPixels, savedW, savedH);
		}
	}
}
