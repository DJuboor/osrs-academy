package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyQuickPrayersTest {
	@Test
	public void bitIsTheBookPosition() {
		// the world's bit for Protect from Melee (button 41) is (41 - 5) / 2 = 18; Piety (57) is 26; Augury (63) is the last, 29
		int mask = 1 << 18 | 1 << 29;
		assertTrue(AcademyQuickPrayers.chosen(mask, 18));
		assertTrue(AcademyQuickPrayers.chosen(mask, AcademyQuickPrayers.PRAYERS - 1));
		assertFalse(AcademyQuickPrayers.chosen(mask, 0));
	}

	@Test
	public void setupHasOsrsCirclesAtEachPrayersCornerAndItsDoneButton() {
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
			Component[] book = new Component[AcademyQuickPrayers.BOOK_LENGTH];
			for (int i = 0; i < book.length; i++) {
				book[i] = new Component();
				book[i].baseX = 6 + 37 * ((i - 5) / 2 % 5); // 530's icons: 30 x 30 in OSRS's 37 px grid, 2 in from each cell
				book[i].baseY = 10;
			}
			InterfaceList.components[271] = book;
			AcademyQuickPrayers.loaded(271);
			Component[] all = InterfaceList.components[271];
			Component circle = all[AcademyQuickPrayers.CIRCLES + 1]; // the second prayer's
			assertEquals(41, circle.baseX); // its cell's corner, as OSRS's 36 x 36 circle sprite
			assertEquals(8, circle.baseY);
			assertEquals(AcademyQuickPrayers.DONE_X, all[AcademyQuickPrayers.DONE].baseX);
			assertEquals(SpriteLoader.OSRS_BASE + 812, all[AcademyQuickPrayers.DONE].spriteId);
		} finally {
			InterfaceList.components = saved;
		}
	}

	@Test
	public void setupClosesTheCopilotTabOverThePrayerBook() {
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
			AcademyCopilot.active = true;
			VarpDomain.varp[AcademyQuickPrayers.VARP_STATE] = AcademyQuickPrayers.HANDLED;
			AcademyQuickPrayers.update();
			assertTrue(AcademyCopilot.active);
			VarpDomain.varp[AcademyQuickPrayers.VARP_STATE] = AcademyQuickPrayers.HANDLED | AcademyQuickPrayers.SETUP;
			AcademyQuickPrayers.update();
			assertFalse(AcademyCopilot.active);
		} finally {
			InterfaceList.components = saved;
			VarpDomain.varp[AcademyQuickPrayers.VARP_STATE] = 0;
			AcademyCopilot.active = false;
		}
	}
}
