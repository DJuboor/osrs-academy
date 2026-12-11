package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademySpellFilterTest {
	@Test
	public void spellsAreTypedByTargetAndName() {
		// target masks as 530's books have them: 10 players and NPCs, 2 NPCs, 16 items, 4 locs, 3 ground items, 0 none
		assertEquals(AcademySpellFilter.COMBAT, AcademySpellFilter.type("Wind Strike", 10, false));
		assertEquals(AcademySpellFilter.COMBAT, AcademySpellFilter.type("Crumble Undead", 2, false));
		assertEquals(AcademySpellFilter.COMBAT, AcademySpellFilter.type("Teleport Block", 10, false));
		assertEquals(AcademySpellFilter.TELEPORT, AcademySpellFilter.type("Varrock Teleport", 0, false));
		assertEquals(AcademySpellFilter.TELEPORT, AcademySpellFilter.type("Teleother Camelot", 10, false));
		assertEquals(AcademySpellFilter.TELEPORT, AcademySpellFilter.type("Tele Group Moonclan", 0, false));
		assertEquals(AcademySpellFilter.TELEPORT, AcademySpellFilter.type("Lumbridge Home Teleport", 0, false));
		assertEquals(AcademySpellFilter.UTILITY, AcademySpellFilter.type("High Level Alchemy", 16, false));
		assertEquals(AcademySpellFilter.UTILITY, AcademySpellFilter.type("Charge Air Orb", 4, false));
		assertEquals(AcademySpellFilter.UTILITY, AcademySpellFilter.type("Telekinetic Grab", 3, false));
		assertEquals(AcademySpellFilter.UTILITY, AcademySpellFilter.type("Bones to Bananas", 0, false));
		assertEquals(AcademySpellFilter.UTILITY, AcademySpellFilter.type("Heal Other", 10, true));
		assertEquals(AcademySpellFilter.COMBAT, AcademySpellFilter.type("Vengeance Other", 10, true));
		assertEquals(AcademySpellFilter.TELEPORT, AcademySpellFilter.type("Tele Group Moonclan", 0, true));
	}

	@Test
	public void lacksAreToldApart() {
		boolean[] all = {true, true, true, true, true, true};
		assertTrue("everything shows by default", AcademySpellFilter.kept(all, AcademySpellFilter.COMBAT, 99, 1, false, false));

		boolean[] noLevel = {true, true, true, false, true, true};
		assertFalse("under the level", AcademySpellFilter.kept(noLevel, AcademySpellFilter.COMBAT, 50, 40, false, true));
		assertTrue("the level met, only runes short", AcademySpellFilter.kept(noLevel, AcademySpellFilter.COMBAT, 50, 60, false, true));

		boolean[] noRunes = {true, true, true, true, false, true};
		assertFalse("level met but not castable: runes", AcademySpellFilter.kept(noRunes, AcademySpellFilter.UTILITY, 50, 60, false, true));
		assertTrue("under the level isn't a lack of runes", AcademySpellFilter.kept(noRunes, AcademySpellFilter.UTILITY, 50, 40, false, true));
		assertTrue(AcademySpellFilter.kept(noRunes, AcademySpellFilter.UTILITY, 50, 60, true, true));

		boolean[] noRequirements = {true, true, true, true, true, false};
		assertFalse("its staff not worn", AcademySpellFilter.kept(noRequirements, AcademySpellFilter.COMBAT, 50, 60, false, false));

		boolean[] noTeleports = {true, false, true, true, true, true};
		assertFalse(AcademySpellFilter.kept(noTeleports, AcademySpellFilter.TELEPORT, 1, 99, true, true));
	}

	@Test
	public void keptSpellsSpreadEvenlyOverTheBook() {
		// a 7 x 10 book of 24 px spells at 530's places, 13..181 by 12..252; the Filters button's top at 237
		int[][] slots = new int[70][];
		for (int i = 0; i < 70; i++) {
			slots[i] = new int[] {13 + (i % 7) * 24, 12 + (i / 7) * 24};
		}
		boolean[] all = new boolean[70];
		java.util.Arrays.fill(all, true);
		assertArrayEquals("nothing hidden: 530's book", slots, AcademySpellFilter.spread(slots, all, 24, 24, 237));

		boolean[] keep = new boolean[70];
		for (int i = 0; i < 70; i += 4) {
			keep[i] = true; // 18 kept, as OSRS's book with the combat spells hidden: 4 columns of 5 rows
		}
		int[][] to = AcademySpellFilter.spread(slots, keep, 24, 24, 237);
		assertNull(to[1]);
		assertArrayEquals("the first in the area's first cell (168 / 4 x 225 / 5)", new int[] {13 + 9, 12 + 10}, to[0]);
		assertArrayEquals("the second beside it", new int[] {13 + 42 + 9, 12 + 10}, to[4]);
		assertArrayEquals("the fifth starts the second row", new int[] {13 + 9, 12 + 45 + 10}, to[16]);
		assertArrayEquals("the last in the fifth row, second column", new int[] {13 + 42 + 9, 12 + 180 + 10}, to[68]);
		assertTrue("a row before the next", AcademySpellFilter.compare(new int[] {157, 12}, new int[] {13, 36}) < 0);
	}

	@Test
	public void theButtonGivesWayToASpellTooltipOverIt() {
		Component layer = new Component(), box = new Component();
		layer.width = AcademySpellFilter.BOOK_W;
		layer.height = AcademySpellFilter.BOOK_H;
		layer.createdComponents = new Component[] {box};
		box.x = 5;
		box.width = 180;
		box.height = 80;
		Component[] all = {layer};
		box.y = 5; // over a spell low in the book: at the top
		assertFalse(AcademySpellFilter.tooltipOver(all, 1));
		box.y = 170; // the home teleport's, at the bottom
		assertTrue(AcademySpellFilter.tooltipOver(all, 1));
	}
}
