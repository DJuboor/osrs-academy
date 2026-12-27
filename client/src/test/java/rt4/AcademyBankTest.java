package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class AcademyBankTest {
	private Component[][] saved;

	@Before
	public void noBankLoaded() {
		saved = InterfaceList.components;
		InterfaceList.components = new Component[1000][];
	}

	@After
	public void restore() {
		InterfaceList.components = saved;
	}

	private static Component drawnAt(int index, int x, int y) {
		Component c = new Component();
		c.id = AcademyBank.BANK << 16 | index;
		c.width = 30;
		c.height = 30;
		AcademyBank.drawn(c, x, y);
		return c;
	}

	@Test
	public void aStandingSearchIsReadOffTheTitle() {
		assertEquals("dragon's", AcademyBank.searchedIn("Bank of RuneScape (search: 'dragon's')"));
		assertEquals(null, AcademyBank.searchedIn("Bank of RuneScape (no search entered)"));
		assertEquals(null, AcademyBank.searchedIn("Bank of RuneScape"));
	}

	@Test
	public void theNewTabMarkHoldsWhileLogicLoopsOutrunFrames() {
		int marked = VarpDomain.varp[3403];
		try {
			VarpDomain.varp[3403] = 1; // tab 1
			AcademyOsrsUi.tick(); // a frame
			drawnAt(39, 100, 60); // tab 1's component (41 - 2)
			client.loop += 5; // the frame rate dropped: several logic loops before the next frame
			assertTrue(AcademyBank.newTabShown());
			AcademyOsrsUi.tick();
			AcademyOsrsUi.tick(); // two frames the tab wasn't drawn in
			assertFalse(AcademyBank.newTabShown());
		} finally {
			VarpDomain.varp[3403] = marked;
		}
	}

	@Test
	public void anAltPressOnTheBanksDragBandsIsNoClick() {
		int top = InterfaceList.topLevelInterface;
		try {
			InterfaceList.topLevelInterface = 746; // resizable
			AcademyOsrsUi.tick();
			drawnAt(0, 100, 100); // the background (at 0,0 here): the root at 100,100
			Mouse.clickX = 300;
			Mouse.clickY = 100 + 300; // the bottom band, over the bar's buttons
			Mouse.clickButton = 1;
			AcademyBank.consumeDragClick();
			assertEquals("a plain click on a button stays a click", 1, Mouse.clickButton);
			Keyboard.pressedKeys[Keyboard.KEY_ALT] = true;
			AcademyBank.consumeDragClick();
			assertEquals("Alt on the bottom band starts the resize, not the button", 0, Mouse.clickButton);
			Mouse.clickButton = 1;
			Mouse.clickY = 100 + 30; // the title band
			AcademyBank.consumeDragClick();
			assertEquals(0, Mouse.clickButton);
			Mouse.clickButton = 1;
			Mouse.clickY = 100 + 150; // the items
			AcademyBank.consumeDragClick();
			assertEquals("Alt elsewhere in the bank clicks", 1, Mouse.clickButton);
			Mouse.clickY = 100 + 300;
			AcademyOsrsUi.tick();
			AcademyOsrsUi.tick(); // the bank closed: no longer drawn
			AcademyBank.consumeDragClick();
			assertEquals("where the bank was is no band", 1, Mouse.clickButton);
		} finally {
			InterfaceList.topLevelInterface = top;
			Keyboard.pressedKeys[Keyboard.KEY_ALT] = false;
			Mouse.clickButton = 0;
		}
	}

	/** An item dragged up to a tab crossed the title band and the bank went with it. */
	@Test
	public void onlyAPressOnABandArmsAMoveOrAResize() {
		int top = InterfaceList.topLevelInterface;
		try {
			InterfaceList.topLevelInterface = 746;
			AcademyOsrsUi.tick();
			drawnAt(0, 100, 100);
			Keyboard.pressedKeys[Keyboard.KEY_ALT] = true;
			AcademyBank.armed = 0;
			Mouse.clickButton = 1;
			Mouse.clickX = 300;
			Mouse.clickY = 100 + 150; // the press lands on an item
			AcademyBank.consumeDragClick();
			assertEquals("a press on the items arms nothing, wherever the held button goes next", 0, AcademyBank.armed);
			assertEquals("the title band is there to be crossed", AcademyBank.TITLE, AcademyBank.band(300, 100 + 40));
			Mouse.clickY = 100 + 40;
			AcademyBank.consumeDragClick();
			assertEquals(AcademyBank.TITLE, AcademyBank.armed);
			Mouse.clickButton = 1;
			Mouse.clickY = 100 + 300;
			AcademyBank.consumeDragClick();
			assertEquals(AcademyBank.BOTTOM, AcademyBank.armed);
		} finally {
			InterfaceList.topLevelInterface = top;
			Keyboard.pressedKeys[Keyboard.KEY_ALT] = false;
			Mouse.clickButton = 0;
			AcademyBank.armed = 0;
		}
	}

	/** A taller bank kept the scrollbar laid out for the old height. */
	@Test
	public void theGridsScriptRunsAgainWhenTheScrollbarsPiecesDoNotFitItsHeight() {
		int due = VarcDomain.varcs[193];
		try {
			Component grid = new Component();
			grid.onInvTransmit = new Object[] {1451};
			Component bar = new Component();
			bar.height = 200;
			bar.createdComponents = new Component[6];
			Component down = bar.createdComponents[5] = new Component();
			down.y = 184;
			down.height = 16;
			InterfaceList.lowPriorityRequests.clear();
			VarcDomain.varcs[193] = client.loop - 1;
			AcademyBank.relayScrollbar(grid, bar);
			assertEquals("laid out for this height: nothing to do", null, InterfaceList.lowPriorityRequests.head());
			bar.height = 426; // the bank made taller
			VarcDomain.varcs[193] = client.loop + 5; // within the script's debounce
			AcademyBank.relayScrollbar(grid, bar);
			assertEquals(null, InterfaceList.lowPriorityRequests.head());
			VarcDomain.varcs[193] = client.loop - 1;
			AcademyBank.relayScrollbar(grid, bar);
			HookRequest request = (HookRequest) InterfaceList.lowPriorityRequests.removeHead();
			assertEquals(grid, request.source);
			assertEquals(grid.onInvTransmit, request.arguments);
			AcademyBank.relayScrollbar(grid, bar);
			assertEquals("once for a height", null, InterfaceList.lowPriorityRequests.head());
			down.y = 410; // the script ran: the down arrow at the bar's end
			AcademyBank.relayScrollbar(grid, bar);
			bar.height = 200; // and shorter again
			AcademyBank.relayScrollbar(grid, bar);
			assertEquals(grid, ((HookRequest) InterfaceList.lowPriorityRequests.removeHead()).source);
		} finally {
			VarcDomain.varcs[193] = due;
			InterfaceList.lowPriorityRequests.clear();
		}
	}

	/** 530's script skips a change within 10 loops of the last: a tab chosen then was never shown, as if not clicked. */
	@Test
	public void theGridsScriptRunsAgainWhenAnotherTabWasChosenThanItLaidOut() {
		int due = VarcDomain.varcs[193];
		try {
			VarbitType viewed = new VarbitType(); // 4893, 1 for View all
			viewed.baseVar = 1;
			viewed.endBit = 3;
			VarbitTypeList.types.put(viewed, 4893);
			VarpDomain.activeVarps[1] = 1;
			Component grid = new Component();
			grid.onInvTransmit = new Object[] {1451};
			InterfaceList.lowPriorityRequests.clear();
			assertEquals(1, AcademyBank.layoutTab()); // its script ran for View all
			VarpDomain.activeVarps[1] = 3; // tab 2 chosen
			VarcDomain.varcs[193] = client.loop + 5;
			AcademyBank.refreshIfStale(grid);
			assertEquals("the script would skip it yet", null, InterfaceList.lowPriorityRequests.head());
			VarcDomain.varcs[193] = client.loop - 1;
			AcademyBank.refreshIfStale(grid);
			HookRequest request = (HookRequest) InterfaceList.lowPriorityRequests.removeHead();
			assertEquals(grid, request.source);
			assertEquals(grid.onInvTransmit, request.arguments);
			assertEquals(3, AcademyBank.layoutTab()); // it ran again
			AcademyBank.refreshIfStale(grid);
			assertEquals(null, InterfaceList.lowPriorityRequests.head());
		} finally {
			AcademyBank.laidTab = -1;
			VarcDomain.varcs[193] = due;
			InterfaceList.lowPriorityRequests.clear();
			VarpDomain.activeVarps[1] = 0;
			VarbitTypeList.clear();
		}
	}

	@Test
	public void theGridsScriptRunsAgainWhenItShowsAnOlderBankThanContainer95() {
		int due = VarcDomain.varcs[193], writer = Inv.updatedInventoriesWriterIndex;
		try {
			Inv.updateContainer(379, 0, 222, 95); // lobsters
			Component grid = new Component();
			grid.onInvTransmit = new Object[] {1451};
			Component cell = new Component();
			cell.createdComponentId = 0;
			cell.objId = 379;
			cell.objCount = 228; // set by the script from the bank before the deposit
			grid.createdComponents = new Component[] {cell};
			InterfaceList.lowPriorityRequests.clear();
			VarcDomain.varcs[193] = client.loop + 5; // within 530's debounce: its own script would skip this update
			AcademyBank.refreshIfStale(grid);
			assertEquals(null, InterfaceList.lowPriorityRequests.head());
			VarcDomain.varcs[193] = client.loop - 1; // the debounce is over
			AcademyBank.refreshIfStale(grid);
			HookRequest request = (HookRequest) InterfaceList.lowPriorityRequests.removeHead();
			assertEquals(grid, request.source);
			assertEquals(grid.onInvTransmit, request.arguments);
			AcademyBank.refreshIfStale(grid);
			assertEquals("once for each state of the inventories", null, InterfaceList.lowPriorityRequests.head());
			Inv.updatedInventoriesWriterIndex++;
			cell.objCount = 222; // the script ran again: the grid matches
			AcademyBank.refreshIfStale(grid);
			assertEquals(null, InterfaceList.lowPriorityRequests.head());
			Inv.updateContainer(385, 1, 3, 95); // sharks, whose slot was empty as the script ran: it stopped there
			Component left = new Component();
			left.createdComponentId = 1;
			left.hidden = true;
			grid.createdComponents = new Component[] {cell, left};
			VarbitType viewed = new VarbitType(); // 4893, 1 for View all
			viewed.baseVar = 1;
			viewed.endBit = 3;
			VarbitTypeList.types.put(viewed, 4893);
			VarpDomain.activeVarps[1] = 2;
			AcademyBank.refreshIfStale(grid);
			assertEquals("another tab's item is not shown", null, InterfaceList.lowPriorityRequests.head());
			VarpDomain.activeVarps[1] = 1;
			AcademyBank.refreshIfStale(grid);
			assertEquals(grid, ((HookRequest) InterfaceList.lowPriorityRequests.removeHead()).source);
		} finally {
			VarcDomain.varcs[193] = due;
			Inv.updatedInventoriesWriterIndex = writer;
			InterfaceList.lowPriorityRequests.clear();
			Inv.clear();
			VarpDomain.activeVarps[1] = 0;
			VarbitTypeList.clear();
		}
	}

	/** A player's proposal, option C: no left column; the bar holds Sort and the potion storage. */
	/** 530 leaves Search off after a search is entered; with its prompt closed the button searches again. */
	@Test
	public void theSearchButtonSearchesAgainOnceASearchsPromptHasClosed() {
		HashTable savedOpen = InterfaceList.openInterfaces;
		Component[][] savedComponents = InterfaceList.components;
		int was = VarcDomain.varcs[190];
		try {
			InterfaceList.openInterfaces = new HashTable(8);
			InterfaceList.components = new Component[800][];
			ComponentPointer bank = new ComponentPointer();
			bank.interfaceId = 762;
			InterfaceList.openInterfaces.put(bank, 746L << 16 | 6);
			Component prompt = new Component(); // the chat box's prompt layer, 752:3: showing while a search is typed
			InterfaceList.components[752] = new Component[] {null, null, null, prompt};
			Component title = new Component();
			title.text = JagString.of("Bank of RuneScape");
			InterfaceList.components[762] = new Component[101];
			InterfaceList.components[762][24] = title;
			VarcDomain.varcs[188] = 0;
			AcademyBank.searchAgain(); // no search on: the title as it reads
			VarcDomain.varcs[188] = 1;
			VarcDomain.varcs[190] = 0; // Search clicked: 530 took the button's op away
			for (int frame = 0; frame < 30; frame++) {
				AcademyBank.searchAgain();
			}
			Protocol.applyDelayedStateChanges();
			assertEquals("typing a search: left alone", 0, VarcDomain.varcs[190]);
			prompt.hidden = true; // Enter: the results stay, the prompt goes
			for (int frame = 0; frame < 30; frame++) {
				AcademyBank.searchAgain();
			}
			Protocol.applyDelayedStateChanges();
			assertEquals("the button searches again", 1, VarcDomain.varcs[190]);
			title.text = JagString.of("Bank of RuneScape (search: 'sha')"); // the results are showing: 530's click would only end the search
			MiniMenu.intArgs2[0] = 762 << 16 | 20;
			AcademyBank.doAction(0);
			assertEquals("its one click asks for the next search", 0, VarcDomain.varcs[188]);
			assertEquals("under the bank's own title, not the last search's", "Bank of RuneScape", title.text.toString());
			Component empty = new Component();
			InterfaceList.components[762][100] = empty;
			title.text = JagString.of("Bank of RuneScape (no search entered)");
			VarcDomain.varcs[188] = 1;
			prompt.hidden = false;
			AcademyBank.searchAgain();
			assertFalse(empty.hidden);
			prompt.hidden = true;
			AcademyBank.searchAgain();
			assertTrue(empty.hidden);
			assertEquals(0, VarcDomain.varcs[188]);
			assertEquals("Bank of RuneScape", title.text.toString());
		} finally {
			InterfaceList.openInterfaces = savedOpen;
			InterfaceList.components = savedComponents;
			DelayedStateChange.clear();
			VarcDomain.varcs[190] = was;
			VarcDomain.varcs[188] = 0;
		}
	}

	/** A bank button's tooltip stands centred over it, or under it with no room above, inside the window's edges. */
	@Test
	public void aTooltipStandsOverItsButtonInsideTheWindow() {
		assertArrayEquals("over Deposit inventory, centred", new int[] {455 + (36 - 100) / 2, AcademyBank.BAR_TOP - 30 - 2},
			AcademyBank.tipAt(455, AcademyBank.BAR_TOP, 36, 36, 100, 30, 27, 548));
		assertArrayEquals("under Show worn items, in from the frame", new int[] {19 + 548 - 140, 43 + 35 + 2},
			AcademyBank.tipAt(529, 43, 35, 35, 140, 30, 27, 548));
		assertArrayEquals("over Rearrange, in from the left", new int[] {19, AcademyBank.BAR_TOP - 32},
			AcademyBank.tipAt(21, AcademyBank.BAR_TOP, 36, 36, 120, 30, 27, 548));
	}

	@Test
	public void resizableModesBankIs74WiderWithFifteenButtonsInItsBar() {
		AcademyBank.Layout c = AcademyBank.layout(true);
		assertEquals(74, c.wide);
		assertArrayEquals(new int[] {101, 138, 175, 212, 249}, c.qty);
		assertEquals(36, c.qtyW);
		assertEquals(292, c.search);
		assertEquals(329, c.sort);
		assertEquals(375, c.placeholders);
		assertEquals(418, c.bob);
		assertEquals(455, c.depositInv);
		assertEquals(492, c.depositWorn);
		assertArrayEquals("the potion storage ends the bar", new int[] {529, AcademyBank.BAR_Y}, new int[] {c.potionsX, c.potionsY});
		assertEquals("Show worn items at the tab row's end", 529, c.worn);
		assertTrue("the bar's last face ends inside the frame, under Show worn items", c.potionsX + AcademyBank.FACE_W <= 19 + 474 + c.wide - 2);
		assertArrayEquals(new int[] {97, 288, 414}, c.lines);
		assertEquals(48, c.tabStep);
		assertEquals("ten columns 52 apart", 9 * 52, AcademyBankPresets.squeezed(9 * 44, 447, -c.wide), 1);
	}

	/** Fixed mode has 25 px to spare: the window stays 488 wide, the buttons and tabs slimmer (the proposal's option B). */
	@Test
	public void fixedModesBankKeepsItsWidthWithSlimmerButtonsAndTabs() {
		AcademyBank.Layout b = AcademyBank.layout(false);
		assertEquals(0, b.wide);
		assertArrayEquals(new int[] {101, 132, 163, 194, 225}, b.qty);
		assertEquals(30, b.qtyW);
		assertArrayEquals(new int[] {97, 258, 381}, b.lines);
		assertEquals(262, b.search);
		assertEquals(299, b.sort);
		assertEquals(342, b.placeholders);
		assertEquals(459, b.depositWorn);
		assertArrayEquals("the potion storage left of Show worn items", new int[] {418, 43}, new int[] {b.potionsX, b.potionsY});
		assertEquals(455, b.worn);
		assertEquals(44, b.tabStep);
		assertTrue("nine tabs end before the potion storage", 21 + 9 * b.tabStep <= b.potionsX);
	}

	/** The bar is OSRS's bottom row: its whole 36 px faces, icons at their own size, inside the lighter band behind the bar
	 *  (its light edge rows at BAND_TOP and BAND_BOTTOM) with two of its rows clear above and below, the rule over it; fixed
	 *  mode's narrower faces are OSRS's cut: its 3 px edges kept, the middle from its middle. */
	@Test
	public void barButtonsAreOsrsWholeFacesInsideTheirBand() {
		assertArrayEquals(new int[] {36, 36}, new int[] {AcademyBank.FACE_W, AcademyBank.FACE_H});
		int above = AcademyBank.BAR_TOP - AcademyBank.BAND_TOP - 1, below = AcademyBank.BAND_BOTTOM - (AcademyBank.BAR_TOP + AcademyBank.FACE_H);
		assertTrue("band rows over the face: " + above, above >= 2);
		assertTrue("band rows under the face: " + below, below >= 2);
		assertTrue("the rule over the band", AcademyBank.RULE_Y < AcademyBank.BAND_TOP);
		assertArrayEquals("OSRS's 29 x 22 icons at their own size", new int[] {29, 22}, AcademyBank.fit(29, 22));
		assertArrayEquals(new int[] {28, 28}, AcademyBank.fit(28, 28));
		assertArrayEquals(new int[] {0, 2, 6, 18, 33, 35}, new int[] {AcademyBank.cut(0, 30, 36), AcademyBank.cut(2, 30, 36),
			AcademyBank.cut(3, 30, 36), AcademyBank.cut(15, 30, 36), AcademyBank.cut(27, 30, 36), AcademyBank.cut(29, 30, 36)});
	}

	/** Show worn items draws its figure (901, 33 x 36: drawn in rows 2-33 and columns 3-29) as OSRS's bank does: about
	 *  25 px a side, centred, with five rows and columns of the face clear around it. */
	@Test
	public void wornItemsFigureFitsInsideItsFace() {
		Component face = new Component(), icon = new Component(), hit = new Component();
		icon.width = AcademyBankWorn.FIGURE_W;
		icon.height = AcademyBankWorn.FIGURE_H;
		AcademyBankWorn.button(face, icon, hit, 0, 0, AcademyBankWorn.BUTTON, AcademyBankWorn.BUTTON);
		int[] drawn = {icon.x + 3 * icon.width / 33, icon.y + 2 * icon.height / 36, icon.x + 29 * icon.width / 33, icon.y + 33 * icon.height / 36};
		for (int edge : drawn) {
			assertTrue("the figure's edges " + java.util.Arrays.toString(drawn), edge >= 4 && edge <= AcademyBankWorn.BUTTON - 6);
		}
		assertTrue("as big as OSRS's", drawn[2] - drawn[0] >= 23 && drawn[3] - drawn[1] >= 23);
	}

	@Test
	public void aTabGoesByOsrssNumber() {
		assertEquals("View tab 1", AcademyBank.counted(JagString.of("View tab 2"), 1).toString());
		assertEquals("Click here to select tab 8", AcademyBank.counted(JagString.of("Click here to select tab 9"), 8).toString());
		assertEquals("Create a new tab", AcademyBank.counted(JagString.of("Create a new tab"), 3).toString());
	}
}
