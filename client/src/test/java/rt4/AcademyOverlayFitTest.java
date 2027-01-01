package rt4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademyOverlayFitTest {
	// a 1000 x 700 canvas: 746's minimap layer (220 x 186) at x 780, the wiki banner at 177, 172 in it
	private static final int[] WIKI = {957, 172, 40, 14};
	private static final int[] RING = {836, 0, 164, 164};
	private static final int[] HP_ORB = {791, 38, 57, 34};
	private static final int[] SPEC_ORB = {855, 162, 57, 34}; // its place down the ring while the summoning orb shows

	@Test
	public void theMultiCombatSwordsStepLeftOfTheWikiBanner() {
		// 746:17 at 880, 172; 745:1 at 57, 0 in it
		int shift = AcademyOverlayFit.shiftLeft(new int[] {937, 172, 25, 25}, new int[][] {WIKI, RING, HP_ORB, SPEC_ORB});
		assertEquals(9, shift); // 928..953: the banner's 4 px to its right, the spec orb's 16 to its left
	}

	@Test
	public void aTopRightPanelMovesLeftOfTheMinimapAndItsOrbs() {
		// Bounty Hunter's target panel (653), right-anchored at the top
		int shift = AcademyOverlayFit.shiftLeft(new int[] {816, 0, 184, 63}, new int[][] {WIKI, RING, HP_ORB, SPEC_ORB});
		assertEquals(816 - (791 - AcademyOverlayFit.GAP - 184), shift);
	}

	@Test
	public void anOverlayClearOfTheClusterOrOneThatCannotClearItStays() {
		assertEquals(0, AcademyOverlayFit.shiftLeft(new int[] {10, 10, 100, 50}, new int[][] {WIKI, RING, HP_ORB}));
		assertEquals(0, AcademyOverlayFit.shiftLeft(new int[] {100, 0, 900, 40}, new int[][] {RING}));
	}

	@Test
	public void aBottomRightOverlayMovesUpClearOfTheSidePanel() {
		// a 1024 x 740 canvas: the side panel (746:73) and the two rows of tabs (746:24); Clan Wars' "On death" (789:0)
		int[][] panel = {{824, 397, 200, 271}, {793, 668, 231, 72}};
		assertEquals(333 - (397 - AcademyOverlayFit.GAP - 74), AcademyOverlayFit.shiftUp(new int[] {961, 333, 58, 74}, panel));
		assertEquals(0, AcademyOverlayFit.shiftUp(new int[] {362, 5, 300, 50}, panel));
		assertEquals(0, AcademyOverlayFit.shiftUp(new int[] {900, 300, 100, 500}, panel)); // no room above: it stays
	}

	@Test
	public void theAreaStatusSlotsOverlayIsMovedEachFrameAndOnlyItsShownPartsCount() {
		Component[][] saved = InterfaceList.components;
		int savedTop = InterfaceList.topLevelInterface;
		try {
			InterfaceList.components = new Component[747][];
			Component[] top = new Component[19];
			for (int i = 0; i < top.length; i++) {
				top[i] = part(746, i, -1, 0, 0, 0, 0, 0);
			}
			top[7] = part(746, 7, -1, 0, 780, 0, 220, 186);
			top[17] = part(746, 17, -1, 0, 880, 172, 115, 35);
			top[18] = part(746, 18, 746 << 16 | 7, 5, 177, 172, 40, 14); // the wiki banner
			top[18].spriteId = 1;
			InterfaceList.components[746] = top;
			Component root = part(745, 0, -1, 0, 0, 0, 82, 25);
			Component swords = part(745, 1, root.id, 5, 57, 0, 25, 25);
			swords.spriteId = 442;
			Component skull = part(745, 3, root.id, 5, 0, 0, 25, 25);
			skull.spriteId = 1576;
			skull.hidden = true;
			InterfaceList.components[745] = new Component[] {root, swords, null, skull};
			ComponentPointer ptr = new ComponentPointer();
			ptr.interfaceId = 745;
			InterfaceList.openInterfaces.put(ptr, 746 << 16 | 17);
			InterfaceList.topLevelInterface = 746;

			AcademyOverlayFit.update();
			assertEquals(-9, root.x);
			AcademyOverlayFit.update(); // from its own place again, not 9 more
			assertEquals(-9, root.x);
			AcademyXpOrb.counter = new int[] {900, 165, 50, 29}; // and left of the XP counter
			AcademyOverlayFit.update();
			assertEquals(900 - AcademyOverlayFit.GAP - 25 - 937, root.x);
			swords.hidden = true;
			AcademyOverlayFit.update();
			assertEquals(0, root.x);
			ptr.unlink();
		} finally {
			AcademyXpOrb.counter = null;
			InterfaceList.components = saved;
			InterfaceList.topLevelInterface = savedTop;
		}
	}

	@Test
	public void onlyTheMinimapsRoundMapAndItsPartsTakeTheClicksOfTheirLayer() {
		Component[][] saved = InterfaceList.components;
		try {
			InterfaceList.components = new Component[747][];
			Component under = part(746, 2, -1, 0, 840, 0, 160, 158), layer = part(746, 7, -1, 0, 780, 0, 220, 186);
			Component map = part(746, 8, layer.id, 5, 56, 0, 164, 164), orb = part(746, 9, layer.id, 5, 11, 38, 57, 34);
			Component other = part(746, 3, -1, 0, 0, 0, 100, 100);
			InterfaceList.components[746] = new Component[] {null, null, under, other, null, null, null, layer, map, orb};
			under.noClickThrough = layer.noClickThrough = other.noClickThrough = true;

			for (Component c : new Component[] {under, layer}) {
				assertTrue(AcademyOverlayFit.takesClick(c, c.x, c.y, 918, 82)); // the middle of the map
				assertTrue(AcademyOverlayFit.takesClick(c, c.x, c.y, 918, 2)); // its top
				assertFalse(AcademyOverlayFit.takesClick(c, c.x, c.y, 997, 3)); // the corner outside the ring
				assertFalse(AcademyOverlayFit.takesClick(c, c.x, c.y, 845, 160));
			}
			assertTrue(AcademyOverlayFit.takesClick(layer, layer.x, layer.y, 795, 50)); // an orb
			assertFalse(AcademyOverlayFit.takesClick(layer, layer.x, layer.y, 785, 180));
			orb.hidden = true;
			assertFalse(AcademyOverlayFit.takesClick(layer, layer.x, layer.y, 795, 50));
			assertTrue(AcademyOverlayFit.takesClick(other, 0, 0, 1, 1)); // any other layer takes them all
			other.noClickThrough = false;
			assertFalse(AcademyOverlayFit.takesClick(other, 0, 0, 1, 1));
		} finally {
			InterfaceList.components = saved;
		}
	}

	@Test
	public void anOverlayOnRootsThatStretchMovesItsPanelsAsOne() {
		Component[][] saved = InterfaceList.components;
		int savedTop = InterfaceList.topLevelInterface;
		try {
			InterfaceList.components = new Component[747][];
			Component[] top = new Component[20];
			for (int i = 0; i < top.length; i++) {
				top[i] = part(746, i, -1, 0, 0, 0, 0, 0);
			}
			top[5] = part(746, 5, -1, 0, 0, 0, 1000, 700); // the walkable overlay's slot: the whole canvas
			top[7] = part(746, 7, -1, 0, 780, 0, 220, 186);
			top[18] = part(746, 18, 746 << 16 | 7, 5, 177, 172, 40, 14); // the wiki banner
			top[18].spriteId = 1;
			top[19] = part(746, 19, 746 << 16 | 7, 5, 56, 0, 164, 164); // the minimap's ring
			top[19].spriteId = 2;
			InterfaceList.components[746] = top;
			// the Duel Tournament lobby's (635): two roots the canvas's size, the boxed column in one and the rank in the other
			Component column = stretched(part(635, 35, -1, 0, 0, 0, 1000, 700));
			Component box = part(635, 1, column.id, 3, 906, 74, 90, 131);
			Component blank = part(635, 26, column.id, 4, 20, 650, 254, 32);
			blank.text = JagString.parse(" ");
			Component rankRoot = stretched(part(635, 36, -1, 0, 0, 50, 1000, 650));
			Component rank = part(635, 38, rankRoot.id, 4, 910, 54, 60, 12);
			rank.text = JagString.parse("1500");
			InterfaceList.components[635] = new Component[] {null, box, column, blank, rankRoot, rank};
			ComponentPointer ptr = new ComponentPointer();
			ptr.interfaceId = 635;
			InterfaceList.openInterfaces.put(ptr, 746 << 16 | 5);
			InterfaceList.topLevelInterface = 746;

			AcademyOverlayFit.update();
			AcademyOverlayFit.update(); // from their own places again
			int shift = 906 - (836 - AcademyOverlayFit.GAP - 90); // left of the ring; a blank text counts for nothing
			assertEquals(906 - shift, box.x);
			assertEquals(910 - shift, rank.x);
			assertEquals(0, column.x);
			ptr.unlink();
		} finally {
			InterfaceList.components = saved;
			InterfaceList.topLevelInterface = savedTop;
		}
	}

	@Test
	public void panelsInOppositeCornersEachClearTheirOwn() {
		Component[][] saved = InterfaceList.components;
		int savedTop = InterfaceList.topLevelInterface;
		try {
			InterfaceList.components = new Component[747][];
			Component[] top = new Component[71];
			for (int i = 0; i < top.length; i++) {
				top[i] = part(746, i, -1, 0, 0, 0, 0, 0);
			}
			top[5] = part(746, 5, -1, 0, 0, 0, 1000, 700);
			top[7] = part(746, 7, -1, 0, 780, 0, 220, 186);
			top[19] = part(746, 19, 746 << 16 | 7, 5, 56, 0, 164, 164); // the minimap's ring
			top[19].spriteId = 2;
			top[70] = part(746, 70, -1, 0, 0, 535, 519, 142); // the chat box
			InterfaceList.components[746] = top;
			// Fist of Guthix's (730): the charges top right and the time bottom left, under one root the canvas's size
			Component root = stretched(part(730, 8, -1, 0, 0, 0, 1000, 700));
			Component charges = part(730, 21, root.id, 0, 488, 7, 512, 334);
			Component chargesBox = part(730, 9, charges.id, 3, 336, 17, 159, 50);
			Component time = part(730, 24, root.id, 0, -287, 368, 512, 334);
			Component timeBox = part(730, 0, time.id, 3, 306, 263, 190, 26);
			InterfaceList.components[730] = new Component[] {timeBox, chargesBox, root, charges, time};
			ComponentPointer ptr = new ComponentPointer();
			ptr.interfaceId = 730;
			InterfaceList.openInterfaces.put(ptr, 746 << 16 | 5);
			InterfaceList.topLevelInterface = 746;

			AcademyOverlayFit.update();
			AcademyOverlayFit.update(); // from their own places again
			assertEquals(836 - AcademyOverlayFit.GAP, charges.x + 336 + 159); // left of the ring
			assertEquals(7, charges.y);
			assertEquals(535 - AcademyOverlayFit.GAP, time.y + 263 + 26); // over the chat box
			assertEquals(-287, time.x);
			ptr.unlink();
			// Castle Wars' (58): the castle's state in the bottom left, a root of its own
			Component state = part(58, 6, -1, 0, 0, 546, 106, 148);
			Component door = part(58, 7, state.id, 3, 5, 6, 100, 137);
			InterfaceList.components[58] = new Component[] {state, door};
			ComponentPointer castle = new ComponentPointer();
			castle.interfaceId = 58;
			InterfaceList.openInterfaces.put(castle, 746 << 16 | 5);
			AcademyOverlayFit.update();
			assertEquals(535 - AcademyOverlayFit.GAP, state.y + 6 + 137);
			castle.unlink();
		} finally {
			InterfaceList.components = saved;
			InterfaceList.topLevelInterface = savedTop;
		}
	}

	private static Component stretched(Component c) {
		c.dynamicWidthValue = 1;
		c.dynamicHeightValue = 1;
		return c;
	}

	private static Component part(int iface, int index, int overlayer, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.id = iface << 16 | index;
		c.overlayer = overlayer;
		c.type = type;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		return c;
	}
}
