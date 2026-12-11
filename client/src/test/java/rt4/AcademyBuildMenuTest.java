package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyBuildMenuTest {
	@Test
	public void eachNumberClicksItsPiecesSlot() {
		// the world lays the pieces out down the left column, then the right: slots 0, 2, 4, 6, then 1, 3, 5
		int[] want = {0, 2, 4, 6, 1, 3, 5};
		for (int n = 0; n < 7; n++) {
			assertEquals("key " + (n + 1), want[n], AcademyBuildMenu.slotFor(n, 8000 + n, true));
		}
	}

	@Test
	public void greyedOrMissingPiecesIgnoreTheirKey() {
		assertEquals("too high a level or no materials", -1, AcademyBuildMenu.slotFor(0, 8000, false));
		assertEquals("no piece in that place", -1, AcademyBuildMenu.slotFor(5, -1, true));
		assertEquals("8 and 9 build nothing", -1, AcademyBuildMenu.slotFor(7, 8000, true));
	}
}
