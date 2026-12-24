package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyDropAllTest {
	/** Drop all drops the item from every slot holding it, and nothing else. */
	@Test
	public void everySlotOfTheItemAndNoOther() {
		// a backpack of a shark (id 385, stored as id + 1), a lobster, two more sharks and an empty slot
		int[] backpack = {386, 380, 386, 0, 386};
		assertArrayEquals(new int[]{0, 2, 4}, AcademyDropAll.slotsOf(backpack, 386));
		assertArrayEquals(new int[]{1}, AcademyDropAll.slotsOf(backpack, 380));
		assertArrayEquals("an empty slot drops nothing", new int[0], AcademyDropAll.slotsOf(backpack, 0));
	}

	/** A backpack of one item goes in one click: the world takes a backpack's drops in a tick (a player's report: it went
	 *  in batches). */
	@Test
	public void aWholeBackpackInOneGo() {
		assertEquals(28, AcademyDropAll.batch(28));
		assertEquals(1, AcademyDropAll.batch(1));
	}

	/** Drop all is a choice of Swap left-click, and once chosen it is the item's left click with no Shift held. */
	@Test
	public void dropAllCanBeTheLeftClick() {
		JagString shark = JagString.of("<col=ff9040>Shark");
		MiniMenu.size = 0;
		boolean shift = Keyboard.pressedKeys[Keyboard.KEY_SHIFT];
		try {
			Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = true;
			shark(shark);
			AcademyMenu.addDropAll();
			AcademyMenu.addSwapEntries();
			assertTrue("Swap left-click offers it", AcademyMenu.choices.contains(AcademyDropAll.DROP_ALL));
			int drop = -1;
			for (int i = 0; i < MiniMenu.size; i++) {
				if (AcademyDropAll.DROP_ALL.equals(String.valueOf(MiniMenu.ops[i]))) {
					drop = i;
				}
			}
			assertTrue("Drop all's own entry drops", AcademyMenu.dropsAll(drop));
			// Swap left-click's child of the same name sets the left click (AcademySubmenu's entries carry no component)
			AcademyMenu.insertAtBottom(AcademyDropAll.DROP_ALL, shark);
			assertFalse("its swap choice only sets the left click", AcademyMenu.dropsAll(0));

			Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = false;
			AcademyMenu.swaps().put("shark", AcademyDropAll.DROP_ALL);
			MiniMenu.size = 0;
			shark(shark);
			AcademyMenu.addDropAll();
			AcademyMenu.swapLeftClick();
			assertEquals(AcademyDropAll.DROP_ALL, MiniMenu.ops[MiniMenu.size - 1].toString());
			assertEquals(AcademyMenu.ACTION, MiniMenu.actions[MiniMenu.size - 1]);
			assertTrue("the item can still be dragged", AcademyDropAll.isEntry(MiniMenu.size - 1));
		} finally {
			AcademyMenu.swaps().remove("shark");
			Keyboard.pressedKeys[Keyboard.KEY_SHIFT] = shift;
			AcademyMenu.choices.clear();
			MiniMenu.size = 0;
		}
	}

	private static void shark(JagString shark) {
		add("Examine", shark, 1004, 0, 0);
		add(LocalizedText.DROP.toString(), shark, MiniMenu.OBJ_ACTION_5, 2, AcademyDropAll.BACKPACK << 16 | 0);
		add("Eat", shark, 33, 2, AcademyDropAll.BACKPACK << 16 | 0);
	}

	/** With Shift, the menu gets a Drop all entry carrying the item's Drop; the click is no longer taken (the swapper's). */
	@Test
	public void dropAllIsAnEntryOfTheShiftMenu() {
		JagString shark = JagString.of("<col=ff9040>Shark");
		MiniMenu.size = 0;
		try {
			add("Examine", shark, 1004, 0, 0);
			add(LocalizedText.DROP.toString(), shark, MiniMenu.OBJ_ACTION_5, 2, AcademyDropAll.BACKPACK << 16 | 0);
			add("Eat", shark, 33, 2, AcademyDropAll.BACKPACK << 16 | 0);
			AcademyDropAll.addEntry();
			assertEquals(4, MiniMenu.size);
			assertEquals("Drop all", MiniMenu.ops[0].toString());
			assertEquals(AcademyMenu.ACTION, MiniMenu.actions[0]);
			assertEquals("the slot it repeats", 2, MiniMenu.intArgs1[0]);
			assertEquals(AcademyDropAll.BACKPACK << 16, MiniMenu.intArgs2[0]);
			assertEquals("the left click is unchanged", "Eat", MiniMenu.ops[3].toString());
		} finally {
			MiniMenu.size = 0;
		}
	}

	private static void add(String op, JagString base, int action, int arg1, int arg2) {
		int i = MiniMenu.size++;
		MiniMenu.ops[i] = JagString.of(op);
		MiniMenu.opBases[i] = base;
		MiniMenu.actions[i] = (short) action;
		MiniMenu.cursors[i] = -1;
		MiniMenu.intArgs1[i] = arg1;
		MiniMenu.intArgs2[i] = arg2;
		MiniMenu.keys[i] = 0L;
	}
}
