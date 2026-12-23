package rt4;

import static org.junit.Assert.assertArrayEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** A face of transparency 254 is heat haze: it moves what is behind it a pixel and has no colour of its own. */
public class RasteriserHeatHazeTest {
	private static final int WIDTH = 16;
	private static final int HEIGHT = 4;
	private final int[] pixels = new int[WIDTH * HEIGHT];

	@Before
	public void screen() {
		for (int i = 0; i < pixels.length; i++) {
			pixels[i] = i + 1;
		}
		SoftwareRaster.setSize(pixels, WIDTH, HEIGHT);
		Rasteriser.prepare();
		Rasteriser.testX = true;
		Rasteriser.alpha = 254;
	}

	@After
	public void reset() {
		Rasteriser.alpha = 0;
	}

	@Test
	public void hazeShiftsWhatIsBehindItAndDrawsNoColour() {
		int[] expected = pixels.clone();
		for (int i = 0; i < pixels.length - 1; i++) {
			expected[i] = i + 2;
		}
		// one triangle over the whole screen, its last pixel included
		Rasteriser.fillTriangle(-10, -10, 100, -100, 200, 0, 0xFF0000);
		assertArrayEquals(expected, pixels);
	}
}
