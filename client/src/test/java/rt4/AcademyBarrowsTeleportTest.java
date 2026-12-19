package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AcademyBarrowsTeleportTest {
	/** The added spell draws in Ghorrock Teleport's turn, ahead of the book's later layers: the spell tooltip (script-made
	 *  children of one of them) covers it as it covers every other spell (a player's report: the Barrows Teleport icon
	 *  drew over the tooltips of the spells above it). */
	@Test
	public void theAddedSpellDrawsRightAfterGhorrockTeleport() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[1000][];
			Component[] book = new Component[AcademyBarrowsTeleport.BUTTON + 1];
			InterfaceList.components[AcademyBarrowsTeleport.BOOK] = book;
			int[] order = new int[book.length];
			for (int k = 0; k < book.length; k++) {
				order[k] = AcademyBarrowsTeleport.drawIndex(book, k);
			}
			assertEquals(AcademyBarrowsTeleport.GHORROCK, order[AcademyBarrowsTeleport.GHORROCK]);
			assertEquals(AcademyBarrowsTeleport.BUTTON, order[AcademyBarrowsTeleport.GHORROCK + 1]);
			assertEquals("the book's later components keep their order after it", AcademyBarrowsTeleport.GHORROCK + 1, order[AcademyBarrowsTeleport.GHORROCK + 2]);
			assertEquals(AcademyBarrowsTeleport.BUTTON - 1, order[book.length - 1]);
			Component[] other = new Component[book.length];
			assertEquals("another interface draws in its own order", AcademyBarrowsTeleport.GHORROCK + 1, AcademyBarrowsTeleport.drawIndex(other, AcademyBarrowsTeleport.GHORROCK + 1));
		} finally {
			InterfaceList.components = saved;
		}
	}
}
