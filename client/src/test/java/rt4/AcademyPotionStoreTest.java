package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

/** The bank's potion storage, against the OSRS wiki's screenshot of it. */
public class AcademyPotionStoreTest {
	/**
	 * The screenshot (488 x 331, its list's top at y 88 and left at x 57, columns 204 wide): four favourites, then
	 * potions. "Favourites 4/8" is drawn from y 95, its rule at 112, Prayer potion's row from 113 and Saradomin brew's
	 * from 149; Ranging potion's from x 262; the rows end at 185, "Potions" is drawn from 203 and its rule is at 220,
	 * Ancient brew's row from 221.
	 */
	@Test
	public void rowsAndHeadersAreWhereOsrsPutsThem() {
		int[] headerY = new int[3], xs = new int[12], ys = new int[12];
		int height = AcademyPotionStore.place(new int[] {0, 4, 11}, 11, 204, headerY, xs, ys);
		assertEquals(95 - 88, headerY[0]);
		assertEquals(112 - 88, headerY[0] + AcademyPotionStore.RULE_DROP);
		assertArrayEquals(new int[] {113 - 88, 113 - 88, 149 - 88, 149 - 88}, java.util.Arrays.copyOf(ys, 4));
		assertArrayEquals(new int[] {0, 262 - 57, 0, 262 - 57}, java.util.Arrays.copyOf(xs, 4));
		assertEquals(203 - 88, headerY[1]);
		assertEquals(220 - 88, headerY[1] + AcademyPotionStore.RULE_DROP);
		assertEquals(221 - 88, ys[4]);
		assertEquals(221 - 88 + 3 * 36, ys[10]); // the seventh potion: the fourth row's first
		assertEquals("an empty third section has no header", -1, headerY[2]);
		assertEquals(ys[10] + 36, height);
		AcademyPotionStore.place(new int[] {0, 0}, 2, 204, headerY, xs, ys);
		assertEquals("no favourites: no heading for them", -1, headerY[0]);
		assertEquals("and Potions is at the top", 95 - 88, headerY[1]);
		assertEquals(113 - 88, ys[0]);
		assertEquals("nothing stored: no headings, the text instead", 0, AcademyPotionStore.place(new int[] {0, 0}, 0, 204, headerY, xs, ys));
	}

	/** The scrollbar hangs off its anchor being drawn, so no other part of the bank may take the anchor's id. */
	@Test
	public void theGroupTabLeavesTheScrollbarsAnchorInPlace() {
		Component[] bank = new Component[110];
		java.util.Arrays.setAll(bank, i -> new Component());
		AcademyOsrsUi ui = new AcademyOsrsUi(AcademyBankWorn.BANK, bank, bank.length, 2000);
		Component root = ui.layer(null, 0, 0, 512, 334);
		AcademyPotionStore.build(ui, root, bank);
		AcademyGroupStorage.build(ui, root);
		assertSame(AcademyPotionStore.barAnchor, ui.all[AcademyPotionStore.barAnchor.id & 0xffff]);
	}

	@Test
	public void aNameTellsItsDoses() {
		assertEquals(4, AcademyPotionStore.dose("Prayer potion(4)"));
		assertEquals(2, AcademyPotionStore.dose("Antipoison++(2)"));
		assertEquals(4, AcademyPotionStore.fullDose("Prayer potion(1)"));
		assertEquals("a barbarian mix has two", 2, AcademyPotionStore.fullDose("Prayer mix(1)"));
		assertEquals(1, AcademyPotionStore.dose("Guam potion (unf)"));
		assertEquals("an unfinished potion is one, with no Doses to choose", 1, AcademyPotionStore.fullDose("Guam potion (unf)"));
	}
}
