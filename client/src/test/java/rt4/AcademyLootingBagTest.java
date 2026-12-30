package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyLootingBagTest {
	@Test
	public void theBagsSlotsAreFourToARowInsideTheSidePanel() {
		assertEquals(AcademyLootingBag.cellX(0), AcademyLootingBag.cellX(4));
		assertEquals(AcademyLootingBag.cellY(0) + AcademyLootingBag.GRID_DY, AcademyLootingBag.cellY(4));
		assertTrue("a row fits the grid", AcademyLootingBag.cellX(3) + 36 <= AcademyLootingBag.LIST_W);
		assertTrue("the grid clears the scrollbar", AcademyLootingBag.GRID_X + AcademyLootingBag.LIST_W <= AcademyLootingBag.BAR_X);
		assertTrue(AcademyLootingBag.BAR_X + AcademyLootingBag.BAR_W <= AcademyLootingBag.W);
		assertEquals("28 slots show", AcademyLootingBag.cellY(AcademyLootingBag.SHOWN - 1) + AcademyLootingBag.GRID_DY, AcademyLootingBag.LIST_H);
		assertTrue("the value line fits under the grid", AcademyLootingBag.GRID_Y + AcademyLootingBag.LIST_H <= AcademyLootingBag.H - 20);
	}

	@Test
	public void theLargerTiersHoldFiftySixSlotsAndEightyFourWhereTheWorldSendsThem() {
		int bagTier = 6 * AcademyObjIcons.BITS; // the looting bag's place in the gear varp
		assertEquals(28, AcademyLootingBag.slots(0, 28));
		assertEquals(28, AcademyLootingBag.slots(1 << bagTier, 28));
		assertEquals(56, AcademyLootingBag.slots(2 << bagTier, 56));
		assertEquals("a world whose third tier loots", 56, AcademyLootingBag.slots(3 << bagTier, 56));
		assertEquals("one where it holds more", 84, AcademyLootingBag.slots(3 << bagTier, 84));
		assertEquals(84, AcademyLootingBag.CELLS);
	}

	@Test
	public void containersOfferEmptyAndFillBesideTheBank() {
		assertTrue(AcademyBank.sideOp("Empty"));
		assertTrue(AcademyBank.sideOp("Fill"));
		assertTrue(AcademyBank.sideOp("Wield"));
		assertFalse(AcademyBank.sideOp("Check"));
		assertFalse(AcademyBank.sideOp("Destroy"));
	}
}
