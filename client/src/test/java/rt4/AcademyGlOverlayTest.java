package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

// HD's overlay layer is blended onto the frame only where overlays drew
public class AcademyGlOverlayTest {
	@Test
	public void theBoxRoundWhatWasDrawn() {
		int w = 10, h = 8;
		int[] px = new int[w * h];
		assertNull("nothing drawn: nothing blended", AcademyGlOverlay.drawn(px, w, h));
		px[2 * w + 7] = 0x40ffffff; // a see-through pixel counts
		px[5 * w + 3] = 0xff000000;
		assertArrayEquals(new int[]{3, 2, 7, 5}, AcademyGlOverlay.drawn(px, w, h));
	}
}
