package net.runelite.client.plugins.runecraft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.runelite.client.plugins.runecraft.EssencePouches.Pouch;
import org.junit.Test;

public class EssencePouchesTest
{
	@Test
	public void theCountIsTheWorldsNotTwoThousandAndNinesSize()
	{
		// Express's medium pouch (60) holding 26, 5 fills from a decay: amount | room << 12 | (fills + 1) << 24
		int varp = 26 | 60 << 12 | 6 << 24;
		assertTrue(EssencePouches.sent(varp));
		assertEquals(26, EssencePouches.amount(varp));
		assertEquals(60, EssencePouches.room(varp));
		assertEquals(5, EssencePouches.fillsLeft(varp));
	}

	@Test
	public void aSmallPouchNeverDecaysAndAnUnsentPouchShowsNothing()
	{
		int small = 0 | 30 << 12;
		assertTrue(EssencePouches.sent(small));
		assertEquals(0, EssencePouches.amount(small));
		assertEquals(-1, EssencePouches.fillsLeft(small));
		assertFalse(EssencePouches.sent(0));
	}

	@Test
	public void aDecayedPouchIsItsPouch()
	{
		assertEquals(Pouch.LARGE, Pouch.forItem(5513));
		assertEquals(FIRST_GIANT, EssencePouches.FIRST_VARP + Pouch.GIANT.ordinal());
	}

	@Test
	public void theUltraPouchCountsPastTwelveBitsAndNeverDecays()
	{
		// the server's UltraPouch.send: 9,876 of its 10,000, amount | room << 14, at FIRST_VARP + 4
		int varp = 9876 | 10_000 << 14;
		assertEquals(Pouch.ULTRA, Pouch.forItem(15680));
		assertEquals(3554, EssencePouches.FIRST_VARP + Pouch.ULTRA.ordinal());
		assertEquals(9876, EssencePouches.amount(Pouch.ULTRA, varp));
		assertEquals(10_000, EssencePouches.room(Pouch.ULTRA, varp));
		assertEquals(-1, EssencePouches.fillsLeft(Pouch.ULTRA, varp));
	}

	private static final int FIRST_GIANT = 3553;
}
