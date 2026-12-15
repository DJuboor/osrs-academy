package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The Fleet view's arithmetic: its tiles in the world map's area, a dot's place in a tile, the bar's count. */
public class AcademyFleetTest {
	/** The world map's area in the 993x768 window: 981x719 at 6,7. */
	private static final int X = 6, Y = 7, W = 981, H = 719;

	@Test
	public void tilesFillTheMapAreaWithTheFramesDividers() {
		int[][] t = AcademyFleet.tiles(2, X, Y, W, H);
		assertEquals(4, t.length);
		assertArrayEquals(new int[] {6, 7, 487, 356}, t[0]);
		assertArrayEquals(new int[] {499, 7, 488, 356}, t[1]);
		assertArrayEquals(new int[] {6, 369, 487, 357}, t[2]);
		assertEquals("the last column ends at the area's edge", X + W, t[3][0] + t[3][2]);
		int[][] four = AcademyFleet.tiles(4, X, Y, W, H);
		assertEquals(16, four.length);
		assertEquals(Y + H, four[15][1] + four[15][3]);
	}

	@Test
	public void theCharacterIsInItsTilesMiddleAndATileIsFourPixels() {
		int[] tile = {6, 7, 487, 356};
		int[] me = AcademyFleet.spot(tile, 0, 0);
		assertTrue(Math.abs(me[0] - (6 + 487 / 2)) <= 2);
		assertTrue(Math.abs(me[1] - (7 + 356 / 2)) <= 2);
		int[] east = AcademyFleet.spot(tile, 3, 0), north = AcademyFleet.spot(tile, 0, 2);
		assertTrue("three tiles east, about twelve pixels right", Math.abs(east[0] - me[0] - 12) <= 1);
		assertTrue("north is up the tile", Math.abs(me[1] - north[1] - 8) <= 1);
	}

	@Test
	public void theBarCountsCharactersAndDanger() {
		assertEquals("4 characters · 1 in danger", AcademyFleet.summary(4, 1));
		assertEquals("1 character", AcademyFleet.summary(1, 0));
		assertTrue(AcademyFleet.danger(12, 74, false));
		assertFalse(AcademyFleet.danger(30, 74, false));
		assertTrue("under a half in the Wilderness", AcademyFleet.danger(30, 74, true));
	}

	@Test
	public void aDungeonIsOffTheSurfaceMap() {
		// the surface map as the world map loads it: origin 2048,2496, 1856 wide, 1664 long
		assertTrue(AcademyFleet.onMap(3222, 3218, 2048, 2496, 1856, 1664));
		assertFalse("Lumbridge's cellar, 6400 north", AcademyFleet.onMap(3222, 9618, 2048, 2496, 1856, 1664));
	}
}
