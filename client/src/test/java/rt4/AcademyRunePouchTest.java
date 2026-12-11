package rt4;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Test;

public class AcademyRunePouchTest {
	private static final int LAW = 563, AIR = 556, FIRE = 554;

	@After
	public void reset() {
		Inv.clear();
		for (int i = 0; i < AcademyRunePouch.SLOTS; i++) {
			VarpDomain.varp[AcademyRunePouch.FIRST + i] = 0;
		}
		VarpDomain.varp[3996] = VarpDomain.varp[3997] = 0;
	}

	@Test
	public void carriedPouchAddsToTheInventorysRuneCount() {
		VarpDomain.varp[AcademyRunePouch.FIRST] = LAW | 5 << 16;
		VarpDomain.varp[AcademyRunePouch.FIRST + 1] = AIR | 16000 << 16;
		Inv.updateContainer(LAW, 0, 2, AcademyRunePouch.INVENTORY);
		assertEquals("no pouch carried", 0, AcademyRunePouch.count(AcademyRunePouch.INVENTORY, LAW));
		Inv.updateContainer(14659, 1, 1, AcademyRunePouch.INVENTORY);
		assertEquals(5, AcademyRunePouch.count(AcademyRunePouch.INVENTORY, LAW));
		assertEquals(16000, AcademyRunePouch.count(AcademyRunePouch.INVENTORY, AIR));
		assertEquals(0, AcademyRunePouch.count(AcademyRunePouch.INVENTORY, FIRE));
		assertEquals("only the inventory", 0, AcademyRunePouch.count(94, LAW));
	}

	/** The key read the pouch's 2nd and 3rd varps, so a pouch change signed with runes. */
	@Test
	public void thePouchsVarpsAreNotTheSessionKeys() {
		VarpDomain.varp[3996] = 0x1234abcd;
		VarpDomain.varp[3997] = 0x0badf00d;
		String key = AcademySession.key();
		for (int i = 0; i < AcademyRunePouch.SLOTS; i++) {
			VarpDomain.varp[AcademyRunePouch.FIRST + i] = LAW | 5 << 16;
		}
		assertEquals("1234abcd0badf00d", key);
		assertEquals(key, AcademySession.key());
	}

	@Test
	public void aPouchVarpMarksTheInventoryChanged() {
		int before = Inv.updatedInventoriesWriterIndex;
		AcademyRunePouch.varpReceived(AcademyRunePouch.FIRST + 3);
		assertEquals(before + 1, Inv.updatedInventoriesWriterIndex);
		assertEquals(AcademyRunePouch.INVENTORY, Inv.updatedInventories[before & 0x1F]);
		AcademyRunePouch.varpReceived(AcademyRunePouch.FIRST + AcademyRunePouch.SLOTS); // past the fifth slot: not a pouch varp
		assertEquals(before + 1, Inv.updatedInventoriesWriterIndex);
	}
}
