package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class AcademyAccountMenuTest {
	/** Every glyph 8 px wide, as a stand-in for b12. */
	private static final AcademyAccountMenu MENU = new AcademyAccountMenu(Arrays.asList("Lgndesign", "Zander", "Woox"), 533, 294, s -> 8 * s.length());

	/** One "Play as" row per account with a × beside it, then Add account; the menu hangs from the button's right edge. */
	@Test
	public void rowsAreEachAccountThenAddAccount() {
		assertEquals(4, MENU.rows());
		assertEquals("Play as Lgndesign", MENU.text(0));
		assertEquals("Add account", MENU.text(3));
		assertEquals(533, MENU.x + MENU.w);
		assertEquals(8 * "Play as Lgndesign".length() + AcademyAccountMenu.X_GAP + 8 + 8, MENU.w);
		assertEquals(4 * 15 + 22, MENU.h);
	}

	/** A click on a row's text plays that account; on its × it asks to remove it; Add account has no ×; the title bar is no row. */
	@Test
	public void clicksFindTheRowAndItsX() {
		int textX = MENU.x + 10, xX = MENU.xLeft() + 2;
		assertEquals(-1, MENU.rowAt(textX, MENU.y + 5));
		assertEquals(0, MENU.rowAt(textX, MENU.baseline(0) - 5));
		assertEquals(2, MENU.rowAt(textX, MENU.baseline(2) - 5));
		assertFalse(MENU.onX(textX, MENU.baseline(2) - 5));
		assertTrue(MENU.onX(xX, MENU.baseline(2) - 5));
		assertEquals(3, MENU.rowAt(xX, MENU.baseline(3) - 5));
		assertFalse(MENU.onX(xX, MENU.baseline(3) - 5));
		assertEquals(-1, MENU.rowAt(MENU.x + MENU.w + 1, MENU.baseline(0) - 5));
	}
}
