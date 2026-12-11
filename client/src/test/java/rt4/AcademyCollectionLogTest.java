package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;

import org.junit.Test;

public class AcademyCollectionLogTest {
	@Test
	public void theWorldsTextsParseIntoCategoriesAndItems() {
		String[][] cats = AcademyCollectionLog.parseCategories("Kalphite Queen|1;K'ril Tsutsaroth|2;Giant Mole|0");
		assertEquals(3, cats.length);
		assertArrayEquals(new String[] {"K'ril Tsutsaroth", "2"}, cats[1]);
		int[][] items = AcademyCollectionLog.parseItems("7981:2,14680:0");
		assertArrayEquals(new int[] {7981, 2}, items[0]);
		assertArrayEquals(new int[] {14680, 0}, items[1]);
		assertEquals(0, AcademyCollectionLog.parseItems("").length);
	}

	@Test
	public void theTabsListAndGridFitTheWindow() {
		int lastTab = AcademyCollectionLog.TAB_X + AcademyCollectionLog.TABS.length * (AcademyCollectionLog.TAB_W + AcademyCollectionLog.TAB_GAP) - AcademyCollectionLog.TAB_GAP;
		assertTrue("tabs run off the window", lastTab <= AcademyCollectionLog.W - AcademyCollectionLog.TAB_X);
		assertTrue("the list's scrollbar overlaps the right panel", AcademyCollectionLog.LIST_X + AcademyCollectionLog.LIST_W + 16 <= AcademyCollectionLog.RIGHT_X);
		int gridRight = AcademyCollectionLog.GRID_X + AcademyCollectionLog.COLUMNS * AcademyCollectionLog.CELL_W;
		assertTrue("the grid runs under its scrollbar", gridRight <= AcademyCollectionLog.RIGHT_W - 16);
		assertEquals("the world's ids", 280, AcademyCollectionLog.CELL + AcademyCollectionLog.CELLS);
	}

	@Test
	public void theNotificationToggleIsKeptInTheSettingsFile() throws Exception {
		File file = File.createTempFile("academy-settings", ".json");
		try {
			AcademyCollectionLog.notify = false;
			AcademySettings.save(file);
			AcademyCollectionLog.notify = true;
			AcademySettings.load(file);
			assertFalse(AcademyCollectionLog.notify);
		} finally {
			AcademyCollectionLog.notify = true;
			file.delete();
		}
	}
}
