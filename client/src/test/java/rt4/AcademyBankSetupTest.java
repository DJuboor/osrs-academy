package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import org.junit.Test;

/** The bank's setup and clean-up screens, from the world's example messages (src/test/resources/banksort). */
public class AcademyBankSetupTest {
	private static final ToIntFunction<String> FONT = s -> s.length() * 6; // about the small font's width

	static String message(String name) throws Exception {
		try (java.io.InputStream in = AcademyBankSetupTest.class.getResourceAsStream("/banksort/" + name + ".txt")) {
			return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1).trim();
		}
	}

	private static AcademyBankSetup.Screen screen(String name) throws Exception {
		AcademyBankSetup.Screen s = AcademyBankSetup.parse(message(name + ".screen"));
		assertNotNull(name, s);
		return s;
	}

	private static List<AcademyBankSetup.Box> content(AcademyBankSetup.Screen s, boolean wide) {
		List<AcademyBankSetup.Box> out = new ArrayList<>();
		AcademyBankSetup.content(s, new AcademyBankSetup.Layout(wide, 0), FONT, FONT, out);
		return out;
	}

	private static AcademyBankSetup.Box box(List<AcademyBankSetup.Box> in, int kind, int slot) {
		return in.stream().filter(b -> b.kind == kind && b.slot == slot).findFirst().orElse(null);
	}

	@Test
	public void everyExampleIsRead() throws Exception {
		for (String name : new String[] {"setup-combat", "setup-skills", "setup-gear", "setup-value", "setup-gear-missing", "setup-gear-tab1", "setup-now", "tabs-list",
			"tabs-list-tab2", "own-setup", "own-tabs-list", "layouts", "layouts-gear", "clean", "clean-marked", "clean-ask"}) {
			screen(name);
		}
		AcademyBankSetup.Screen gear = screen("setup-gear");
		assertEquals("Sort setup: Gear", gear.title);
		assertEquals(2, gear.style);
		assertEquals(7, gear.tabs.size());
		assertTrue(gear.is('a'));
		AcademyBankSetup.Group melee = gear.groups.get(3);
		assertEquals("Melee", melee.name);
		assertArrayEquals(new String[] {"Sets across", "Sets down", "By slot"}, melee.layouts);
		assertEquals(1, melee.star);
		assertEquals("a group with no star says none", -1, gear.groups.get(0).star);
		assertTrue("a gold block's left edge", gear.cells.is(0, AcademyBankPattern.LEFT));
		assertEquals("the first cell is Melee's", 3, gear.cells.groups[0]);
		AcademyBankSetup.Screen ask = screen("clean-ask");
		assertEquals(15, ask.askCount);
		assertEquals(15, ask.ask.length);
		assertEquals("Junk", ask.blocks.get(0).name);
		assertEquals(1, ask.blocks.get(0).all);
	}

	@Test
	public void whatItCannotReadIsThePlainBank() {
		assertNull(AcademyBankSetup.parse(""));
		assertNull("another kind of screen", AcademyBankSetup.parse("wardrobe~1|"));
		assertNull("another kind of record", AcademyBankSetup.parse("setup~0~a~0~Sort setup: Combat|X~1|"));
		assertNull("a letter it does not know", AcademyBankSetup.parse("setup~0~a~0~Sort setup: Combat|S~0~~4151z|"));
		assertNull("a field short", AcademyBankSetup.parse("setup~0~a|"));
		assertNull("a block of a group not named", AcademyBankSetup.parse("setup~0~a~0~Sort setup: Combat|S~0~4~:4 4151|"));
	}

	/** The mock's places: ten columns 52 apart, rows of 41, a line of 11 between two tabs' blocks. */
	@Test
	public void aCellIsWhereItsNumberSays() throws Exception {
		AcademyBankSetup.Screen s = screen("setup-gear");
		for (boolean wide : new boolean[] {true, false}) {
			int across = wide ? 52 : 44;
			List<AcademyBankSetup.Box> boxes = content(s, wide);
			AcademyBankSetup.Box first = box(boxes, AcademyBankSetup.B_CELL, 0), other = box(boxes, AcademyBankSetup.B_CELL, 23);
			assertEquals(10, first.x);
			assertEquals(3, first.y);
			assertEquals(10 + 3 * across, other.x);
			assertEquals(3 + 2 * 41, other.y);
			int to = s.blocks.get(0).to;
			assertEquals("the next tab's first cell, under the line", 3 + (to + 9) / 10 * 41 + 11, box(boxes, AcademyBankSetup.B_CELL, to).y);
			for (AcademyBankSetup.Box b : boxes) {
				if (b.kind == AcademyBankSetup.B_CELL) {
					for (AcademyBankSetup.Box o : boxes) {
						assertTrue("a point is in one cell", o == b || o.kind != AcademyBankSetup.B_CELL || !o.at(b.x + 1, b.y + 1));
					}
				}
			}
		}
	}

	/** Every control of the bar, in the window, none over another, in both widths. */
	@Test
	public void theBarFitsBothWidths() throws Exception {
		for (String name : new String[] {"setup-gear", "tabs-list", "layouts", "clean", "clean-marked"}) {
			for (boolean wide : new boolean[] {true, false}) {
				List<AcademyBankSetup.Box> boxes = new ArrayList<>();
				AcademyBankSetup.window(screen(name), new AcademyBankSetup.Layout(wide, 0), s -> s.length() * 5, boxes);
				int end = 0;
				for (AcademyBankSetup.Box b : boxes) {
					if (b.kind == AcademyBankSetup.B_BAR && b.slot != AcademyBankSetup.NOW && b.slot != AcademyBankSetup.CLOSE) {
						assertTrue(name + " " + b.text, b.x >= end);
						end = b.x + b.w;
					}
				}
				assertTrue(name + " ends at " + end, end <= 21 + (wide ? 544 : 470));
			}
		}
	}

	@Test
	public void aDragSaysWhereItWent() throws Exception {
		AcademyBankSetup.Screen s = screen("layouts-gear");
		List<AcademyBankSetup.Box> boxes = content(s, true);
		AcademyBankSetup.Box melee = box(boxes, AcademyBankSetup.B_HEAD, 3), food = box(boxes, AcademyBankSetup.B_HEAD, 10);
		AcademyBankSetup.Drop d = AcademyBankSetup.drop(s, melee, food, true);
		assertEquals(AcademyBankSetup.GROUPS, d.component);
		assertEquals("after Food", 10 * 2 + 1, d.slot);
		assertEquals("before Food", 10 * 2, AcademyBankSetup.drop(s, melee, food, false).slot);
		assertNull("onto itself", AcademyBankSetup.drop(s, melee, melee, true));
		AcademyBankSetup.Box newTab = new AcademyBankSetup.Box(AcademyBankSetup.B_TAB, AcademyBankSetup.PLUS, 0, 0, 1, 1, null);
		d = AcademyBankSetup.drop(s, melee, newTab, false);
		assertEquals(AcademyBankSetup.TABS, d.component);
		assertEquals(9, d.slot);
		AcademyBankSetup.Box item = box(boxes, AcademyBankSetup.B_CELL, 0), cell = box(boxes, AcademyBankSetup.B_CELL, 7);
		assertNull("an item makes no tab", AcademyBankSetup.drop(s, item, newTab, false));
		d = AcademyBankSetup.drop(s, item, cell, false);
		assertEquals(AcademyBankSetup.CELLS, d.component);
		assertEquals(7, d.slot);
		assertEquals("to a group: always its first half", 10 * 2, AcademyBankSetup.drop(s, item, food, true).slot);
		assertNull("its own group", AcademyBankSetup.drop(s, item, melee, true));
	}

	@Test
	public void sortKeepsItsOptionsInOneOrder() {
		assertArrayEquals("a world without setups", new String[] {"Sort tab"}, AcademyBankWorn.sortOps(true, false, 0));
		assertArrayEquals(new String[] {"Sort bank", "Set up sort", "Clean up bank"}, AcademyBankWorn.sortOps(false, true, 1));
		assertArrayEquals(new String[] {"Sort bank", "Set up sort", "Clean up bank", "Undo last sort"}, AcademyBankWorn.sortOps(true, true, 7));
		assertArrayEquals("nothing to undo leaves its place empty", new String[] {"Sort bank", "Set up sort", "Clean up bank", null, "Reset sort to default"},
			AcademyBankWorn.sortOps(false, true, 9));
		assertArrayEquals(new String[] {"Sort bank", "Set up sort", "Clean up bank", "Undo last sort", "Reset sort to default"}, AcademyBankWorn.sortOps(true, true, 15));
	}

	/** The scrollbar hangs off its anchor and the tooltips off theirs: the setup's parts take ids of their own. */
	@Test
	public void itsPartsHaveTheIdsTheWorldKnows() {
		Component[] bank = new Component[110];
		java.util.Arrays.setAll(bank, i -> new Component());
		AcademyOsrsUi ui = new AcademyOsrsUi(AcademyBankWorn.BANK, bank, bank.length, 2000);
		Component root = ui.layer(null, 0, 0, 512, 334);
		AcademyPotionStore.build(ui, root, bank);
		AcademyGroupStorage.build(ui, root);
		for (int id = AcademyBankSetup.SCREEN; id <= AcademyBankSetup.CELLS; id++) {
			assertTrue("nothing else stands there: " + id, ui.all[id].hidden && ui.all[id].overlayer == -1);
		}
		AcademyBankSetup.build(ui, root);
		for (int id = AcademyBankSetup.SCREEN; id <= AcademyBankSetup.CELLS; id++) {
			assertEquals(AcademyBankWorn.BANK << 16 | id, ui.all[id].id);
			assertEquals(root.id, ui.all[id].overlayer);
		}
		assertFalse(AcademyBankSetup.shown());
	}
}
