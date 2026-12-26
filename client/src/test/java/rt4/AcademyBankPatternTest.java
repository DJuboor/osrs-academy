package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The sorted bank's text (src/test/resources/banksort), and which cell each of a tab's items takes. */
public class AcademyBankPatternTest {
	@Test
	public void everyExampleIsRead() throws Exception {
		for (String name : new String[] {"bank-combat", "bank-gear-missing", "bank-moved", "bank-own"}) {
			assertNotNull(name, AcademyBankPattern.parse(AcademyBankSetupTest.message(name + ".pattern")));
		}
		AcademyBankPattern.Pattern p = AcademyBankPattern.parse(AcademyBankSetupTest.message("bank-gear-missing.pattern"));
		assertEquals(0, p.from[1]);
		assertEquals("one tab's cells follow another's", p.to[1], p.from[2]);
		assertEquals("no untabbed items: an empty tab", p.from[0], p.to[0]);
		assertEquals("a tab it does not name", -1, p.from[8]);
		AcademyBankPattern.Pattern set = AcademyBankPattern.parse("Q~1~4151 995m _|Q~0~4716 4718p|K~Dharok~3 4|");
		assertEquals("Dharok", set.cells.kits.get(4));
		assertNull(set.cells.kits.get(0));
		assertTrue(set.cells.is(1, AcademyBankPattern.SENT));
		assertTrue(p.cells.is(14, AcademyBankPattern.OUTLINE) || p.cells.is(8, AcademyBankPattern.OUTLINE));
	}

	@Test
	public void noTextAndANewersAreThePlainBank() {
		assertNull(AcademyBankPattern.parse(""));
		assertNull(AcademyBankPattern.parse(null));
		assertNull("another record", AcademyBankPattern.parse("Q~1~4151|Z~1|"));
		assertNull("another letter", AcademyBankPattern.parse("Q~1~4151y|"));
		assertNull("another tab", AcademyBankPattern.parse("Q~12~4151|"));
	}

	/** With one tab viewed the grid keeps the others' items hidden: a copy of one is still a copy, not a taken out item. */
	@Test
	public void aCopyFindsItsItemInAnotherTab() {
		Component fury = new Component();
		fury.objId = 6585;
		fury.hidden = true;
		Component grid = new Component();
		grid.createdComponents = new Component[] {null, new Component(), fury};
		assertEquals(fury, AcademyBankPattern.real(grid, 6585));
		assertNull(AcademyBankPattern.real(grid, 4151));
	}

	/** An item takes the cell that names it, never a copy's; one no cell names follows the last cell; a cell left over is empty. */
	@Test
	public void anItemStandsInTheCellThatNamesIt() {
		AcademyBankPattern.Cells c = new AcademyBankPattern.Cells();
		c.add("4151 _ 6585c 11732");
		c.add("6585 995 4151p");
		boolean[] filled = new boolean[c.size];
		assertArrayEquals(new int[] {1, 5, 2, 6}, AcademyBankPattern.place(new int[] {11732, 385, 6585, 386}, c, 2, 7, filled));
		assertArrayEquals("a copy's cell and the taken out items' are nobody's", new boolean[] {false, false, false, true, true, false, false}, filled);
	}
}
