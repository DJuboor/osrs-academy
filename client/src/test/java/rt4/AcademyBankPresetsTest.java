package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyBankPresetsTest {
	@Test
	public void aSavedTabCanShareAndOnlyAnEmptyOneCanImport() {
		String[] empty = AcademyBankPresets.ops(false), saved = AcademyBankPresets.ops(true);
		assertNull(empty[0]);
		assertEquals("Save current setup", empty[1]);
		assertNull(empty[6]);
		assertEquals("Import setup", empty[7]);
		assertEquals("Share setup", saved[6]);
		assertEquals(7, saved.length);
		assertEquals("View", saved[0]);
		assertEquals(empty[1], saved[1]); // the same op, so the same click for the world
		assertEquals("Load", saved[5]);
	}

	@Test
	public void iconsAreAnItemASkillOrABoss() {
		assertArrayEquals(new int[] {-1, -1}, AcademyBankPresets.icon(0));
		assertArrayEquals(new int[] {4151, -1}, AcademyBankPresets.icon(4152)); // an item's id + 1
		assertArrayEquals(new int[] {-1, 197}, AcademyBankPresets.icon(AcademyBankPresets.SKILL_ICON)); // Attack
		assertArrayEquals(new int[] {-1, 222}, AcademyBankPresets.icon(AcademyBankPresets.SKILL_ICON + 23)); // Summoning
		assertArrayEquals(new int[] {-1, 3028}, AcademyBankPresets.icon(AcademyBankPresets.SKILL_ICON + 24)); // Dungeoneering
		assertArrayEquals(new int[] {-1, -1}, AcademyBankPresets.icon(AcademyBankPresets.SKILL_ICON + 25));
		assertArrayEquals(new int[] {-1, AcademyBankPresets.BOSS_SPRITE + 7}, AcademyBankPresets.icon(AcademyBankPresets.BOSS_ICON + 7)); // the Giant Mole
		assertArrayEquals(new int[] {-1, -1}, AcademyBankPresets.icon(AcademyBankPresets.BOSS_ICON + AcademyBankPresets.BOSSES.length));
	}

	@Test
	public void theGridsColumnsSqueezeIntoTheWidthTheStripLeaves() {
		assertEquals(396, AcademyBankPresets.squeezed(396, 447, 0));
		assertEquals(396 * 365 / 403, AcademyBankPresets.squeezed(396, 447, 38)); // the tenth column still ends inside
	}

	@Test
	public void aPresetLacksWhatTheBankInventoryAndWornHoldTooFewOfAndMissesOnlyWhatTheyHoldNoneOf() {
		java.util.Map<String, Integer> need = new java.util.HashMap<>(), have = new java.util.HashMap<>();
		need.put("#4151", 1);
		need.put("#385", 20);
		need.put("super restore", 4);
		have.put("#4151", 1);
		have.put("#385", 12);
		java.util.Map<String, Boolean> expected = new java.util.HashMap<>();
		expected.put("#385", false); // some: orange, not red
		expected.put("super restore", true);
		assertEquals(expected, AcademyBankPresets.lacking(need, have));
	}

	@Test
	public void thePouchsRunesCountWithTheBanks() {
		int[] varps = new int[VarpDomain.varp.length];
		varps[AcademyRunePouch.FIRST] = 561 | 400 << 16; // 400 nature runes in the pouch
		java.util.Map<String, Integer> need = new java.util.HashMap<>(), have = new java.util.HashMap<>();
		need.put("#561", 1000);
		have.put("#561", 600);
		AcademyBankPresets.pouch(varps).forEach((obj, n) -> have.merge("#" + obj, n, Integer::sum));
		assertTrue(AcademyBankPresets.lacking(need, have).isEmpty());
		have.put("#561", 300); // short of 1000 in all
		assertEquals(java.util.Collections.singletonMap("#561", false), AcademyBankPresets.lacking(need, have));
	}

	@Test
	public void aBarrowsPiecesDegradeStatesAndTheCrystalBowsChargesAreOneItem() {
		for (int hood : new int[] {4856, 4857, 4858, 4859, 4860}) { // Ahrim's hood 100 .. broken
			assertEquals(4708, AcademyBankPresets.family(hood));
		}
		assertEquals(4759, AcademyBankPresets.family(4998)); // Verac's plateskirt 0
		assertEquals(4861, AcademyBankPresets.family(4861)); // between two pieces' states
		assertEquals(4212, AcademyBankPresets.family(4223)); // crystal bow 1/10
		assertEquals(4224, AcademyBankPresets.family(4234)); // crystal shield 1/10
		assertEquals(4151, AcademyBankPresets.family(4151));
	}

	@Test
	public void theWorldsOtherItemFamiliesAreOneItemToo() {
		// content.items.ItemFamily: Max capes and hoods, skillcapes and their (t), Slayer helmets, the Skilling master's cape
		for (int cape : new int[] {14663, 14690, 14692, 14694, 14696, 14698, 14717, 14719, 14721, 14723}) {
			assertEquals(14663, AcademyBankPresets.family(cape));
			assertEquals(14664, AcademyBankPresets.family(cape + 1));
		}
		for (int cape : new int[] {9747, 9753, 9750, 9768, 9756, 9759, 9762, 9801, 9807, 9783, 9798, 9804, 9780, 9795, 9792, 9774, 9771, 9777, 9786, 9810, 9765, 9948, 9789, 12169}) {
			assertEquals(cape, AcademyBankPresets.family(cape));
			assertEquals(cape, AcademyBankPresets.family(cape + 1));
			assertEquals("a hood is its own", cape + 2, AcademyBankPresets.family(cape + 2));
		}
		for (int helmet : new int[] {13263, 14636, 14637, 14669}) {
			assertEquals(13263, AcademyBankPresets.family(helmet));
		}
		assertEquals(14702, AcademyBankPresets.family(14703));
		assertEquals(14702, AcademyBankPresets.family(14702));
		for (int[] pair : new int[][] {{15703, 15702}, {15705, 15706}, {15709, 15708}, {15724, 15723}, {15726, 15725}, {11283, 11284}, {16725, 16724}, {16743, 16742}, {16745, 16744}}) {
			assertEquals("charged and empty", pair[0], AcademyBankPresets.family(pair[1]));
			assertEquals(pair[0], AcademyBankPresets.family(pair[0]));
		}
	}

	@Test
	public void theIconPickerListsItsChoicesAgainOnceTheBankIsReopened() {
		// a table of its own: another test's may be shorter than the bank's id (762) and was left in place
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
		for (int open = 0; open < 2; open++) { // the bank closed and opened again is decoded anew: a new picker
			AcademyOsrsUi u = new AcademyOsrsUi(AcademyBankWorn.BANK, new Component[0], 0, 2000);
			AcademyBankPresets.build(u, u.layer(null, 0, 0, 512, 334));
			u.finish();
			VarpDomain.varp[AcademyBankPresets.VARP_PICKER] = 1;
			AcademyBankPresets.updatePicker(473, 277, 0);
			Component[] results = u.all[AcademyBankPresets.PICK].createdComponents;
			assertNotNull("bank opened " + (open + 1) + " times: Attack listed", results[AcademyBankPresets.PICK_SKILL]);
			assertNotNull(results[AcademyBankPresets.PICK_BOSS]);
		}
		} finally {
			VarpDomain.varp[AcademyBankPresets.VARP_PICKER] = 0;
			InterfaceList.components = saved;
		}
	}

	/** The tabs belong to the bank's root, so they go wherever the window is placed, widened or dragged. */
	@Test
	public void theTabsAreTheBankRootsOwn() {
		Component[][] saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
		try {
			AcademyOsrsUi u = new AcademyOsrsUi(AcademyBankWorn.BANK, new Component[0], 0, 2000);
			Component bank = u.layer(null, 0, 0, 512, 334);
			AcademyBankPresets.build(u, bank);
			u.finish();
			for (int i = 0; i < AcademyBankPresets.COUNT; i++) {
				Component c = u.all[AcademyBankPresets.TAB + i];
				while (c.overlayer != -1 && c != bank) {
					c = u.all[c.overlayer & 0xFFFF];
				}
				assertTrue("tab " + i + " under the bank's root", c == bank);
			}
		} finally {
			InterfaceList.components = saved;
		}
	}

	/** Resizable: the tabs hang left of the root's frame, against its outer line, inside the strip's reach left of the
	 *  root, from the top tabs' line down; the grid keeps its place. */
	@Test
	public void resizableTabsHangOffTheFramesLeftEdge() {
		int[][] tabs = AcademyBankPresets.tabs(true, 0);
		int strip = -AcademyBankPresets.OUTSIDE; // the strip's x in the root
		assertEquals(AcademyBankPresets.GRID_TOP - 1, tabs[0][1]);
		for (int[] t : tabs) {
			assertEquals("against the frame's outer line", AcademyBankPresets.FRAME_X, strip + t[0] + t[2]);
			assertTrue("on the canvas when the root is", strip + t[0] >= -AcademyBankPresets.OUTSIDE);
		}
		for (int i = 1; i < tabs.length; i++) {
			assertTrue("apart", tabs[i][1] >= tabs[i - 1][1] + tabs[i - 1][3]);
		}
	}

	/** Fixed mode: inside the frame's left column, from just under the top tabs down, each at most 40 long. */
	@Test
	public void theTabsRunDownTheFramesLeftColumnFromUnderTheTopTabs() {
		for (int grow : new int[] {0, 60, 300}) {
			int[][] tabs = AcademyBankPresets.tabs(false, grow);
			assertEquals(AcademyBankPresets.GRID_TOP + 1, tabs[0][1]);
			for (int[] t : tabs) {
				assertEquals(AcademyBankPresets.INNER_X, t[0]);
				assertEquals(AcademyBankPresets.IN_DEPTH, t[2]);
				assertTrue("grow " + grow + ": " + t[3] + " long", t[3] >= 30 && t[3] <= AcademyBankPresets.TAB_LEN);
			}
			int[] last = tabs[AcademyBankPresets.COUNT - 1];
			assertTrue("grow " + grow + ": above the bar", last[1] + last[3] <= AcademyBank.RULE_Y + grow);
		}
		assertEquals("room for their whole length", AcademyBankPresets.TAB_LEN, AcademyBankPresets.tabs(false, 60)[0][3]);
	}

	/** A preset's preview fills 530's window (473 x 277 inside its frame) beside the tabs, with a margin each side: the
	 *  worn items as OSRS's worn-equipment screen with the buttons under them, the inventory, the pouch. */
	@Test
	public void thePreviewFitsTheWindowBesideTheTabs() {
		int across = 473 - AcademyBankPresets.IN_DEPTH - AcademyBankPresets.CONTENT_W, down = 277 - AcademyBankPresets.CONTENT_H;
		assertTrue("room across: " + across, across >= 8);
		assertTrue("room down: " + down, down >= 4);
		assertEquals(AcademyOsrsUi.GRID_W, AcademyBankPresets.WORN_W);
	}
}
