package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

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

	/** 28 of one item go 9, 9, 9 and 1 across four ticks, never more than the world takes in one. */
	@Test
	public void nineATickUnderTheWorldsLimitOfTen() {
		assertEquals(9, AcademyDropAll.batch(28));
		assertEquals(1, AcademyDropAll.batch(1));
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
