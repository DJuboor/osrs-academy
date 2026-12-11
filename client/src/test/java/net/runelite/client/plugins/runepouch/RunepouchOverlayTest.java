package net.runelite.client.plugins.runepouch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class RunepouchOverlayTest
{
	/** The world's pouch varps (rune id | amount << 16), for RuneLite's overlay. */
	@Test
	public void thePouchsRunesAndAmountsComeFromItsVarps()
	{
		int[][] c = RunepouchOverlay.contents(new int[]{561 | 1267 << 16, 0, 0, 4694 | 9991 << 16, 9075 | 15 << 16});
		assertArrayEquals(new int[]{561, 0, 0, 4694, 9075}, c[0]);
		assertArrayEquals(new int[]{1267, 0, 0, 9991, 15}, c[1]);
		assertNotNull("nature", RunepouchOverlay.getRuneImage(561));
		assertNotNull("steam", RunepouchOverlay.getRuneImage(4694));
		assertNotNull("astral", RunepouchOverlay.getRuneImage(9075));
		assertNull("not a rune", RunepouchOverlay.getRuneImage(995));
	}
}
