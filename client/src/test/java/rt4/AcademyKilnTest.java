package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyKilnTest {
	@Test
	public void everyItemHasOneCellInsideTheWindow() {
		boolean[] seen = new boolean[AcademyKiln.ITEMS];
		for (int[] row : AcademyKiln.ROWS) {
			assertTrue("a row past the quantity buttons", AcademyKiln.CELL_X + row.length * AcademyKiln.CELL_W <= AcademyKiln.QTY_X);
			for (int i : row) {
				assertTrue("item " + i + " twice", !seen[i]);
				seen[i] = true;
			}
		}
		for (int i = 0; i < AcademyKiln.ITEMS; i++) {
			assertTrue("item " + i + " has no cell", seen[i]);
		}
		assertTrue("the rows run off the window", AcademyKiln.CELL_Y + AcademyKiln.ROWS.length * AcademyKiln.CELL_H <= AcademyKiln.H - 6);
		int[] last = AcademyKiln.GROUP_ROWS[AcademyKiln.GROUP_ROWS.length - 1];
		assertEquals("the groups label every row", AcademyKiln.ROWS.length, last[0] + last[1]);
		assertEquals("grouped by combat style", java.util.Arrays.asList("Tools", "Melee", "Ranged", "Magic", "Supplies"), java.util.Arrays.asList(AcademyKiln.GROUPS));
	}
}
