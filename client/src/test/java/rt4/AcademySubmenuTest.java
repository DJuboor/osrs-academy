package rt4;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AcademySubmenuTest {
	@Test
	public void chargesShareChoicesAndShiftIsIndependent() throws Exception {
		java.lang.reflect.Field f = AcademyMenu.class.getDeclaredField("swaps");
		f.setAccessible(true);
		Object saved = f.get(null);
		try {
			String ring = AcademyMenu.name("<col=ff9040>Ring of slaying(8)");
			assertEquals(ring, AcademyMenu.name("Ring of slaying (1)"));
			assertEquals("amulet of glory (t)", AcademyMenu.name("Amulet of glory (t)(3)"));
			f.set(null, java.util.Map.of(ring, "Wear", "shift:" + ring, "Teleport>Sumona"));
			assertEquals("Wear", AcademyMenu.choice(ring, false));
			assertEquals("Teleport>Sumona", AcademyMenu.choice(ring, true));
		} finally {
			f.set(null, saved);
		}
	}

	@Test
	public void childrenFoldUnderOneEntryPerGroupAndTarget() {
		JagString ring = JagString.of("<col=ff9040>Ring of slaying(8)"), cape = JagString.of("<col=ff9040>Construction cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			// bottom first, as the menu holds them: the last entry is the top row
			add("Examine", ring, 1004, 0);
			add("Teleport>Tarn's Lair", ring, AcademyItemOps.ACTION, 3);
			add("Teleport>Sumona", ring, AcademyItemOps.ACTION, 1);
			add("Teleport>Rimmington", cape, AcademyItemOps.ACTION, 2);
			add("Check", ring, AcademyItemOps.ACTION, 0);
			add("Remove", ring, 9, 0);
			AcademySubmenu.fold();

			assertEquals(5, MiniMenu.size);
			assertEquals("Remove", MiniMenu.ops[4].toString());
			assertEquals("Check", MiniMenu.ops[3].toString());
			assertEquals("the cape's group is its own", "Teleport", MiniMenu.ops[2].toString());
			assertEquals(cape, MiniMenu.opBases[2]);
			assertEquals("Teleport", MiniMenu.ops[1].toString());
			assertEquals(AcademySubmenu.ACTION, MiniMenu.actions[1]);
			assertEquals("Examine", MiniMenu.ops[0].toString());

			java.util.List<AcademySubmenu.Entry> slaying = AcademySubmenu.groups.get(MiniMenu.intArgs1[1]);
			assertEquals(2, slaying.size());
			assertEquals("in menu order", "Sumona", slaying.get(0).op.toString());
			assertEquals("Tarn's Lair", slaying.get(1).op.toString());
			assertEquals("the child keeps its own op", 3L << 32, slaying.get(1).key);
			assertEquals(AcademyItemOps.ACTION, slaying.get(1).action);
			assertEquals(" > Sumona; Tarn's Lair;", AcademySubmenu.describe(1));
		} finally {
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	private static java.util.List<String> rows() {
		java.util.List<String> top = new java.util.ArrayList<>();
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			top.add(MiniMenu.ops[i].toString());
		}
		return top;
	}

	/**
	 * A player's report and the menu "reordering" after it opened: with Shift held every row but Drop is
	 * secondary (BetterShiftDrop adds 2000 to its action), a group's row was not, and the sort the open menu gets every
	 * frame lifted the groups above Remove. The menu reads the same before and after that sort, the client's own group
	 * at its foot.
	 */
	@Test
	public void theSortLeavesAFoldedMenuAsItWasBuilt() {
		JagString cape = JagString.of("<col=ff9040>Max cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			add("Cancel", JagString.EMPTY, 1012 + 2000, 0);
			add("Examine", cape, 1002 + 2000, 0);
			add("Spellbook>Lunar", cape, AcademyItemOps.ACTION + 2000, 4);
			add("Teleport>Rimmington", cape, AcademyItemOps.ACTION + 2000, 2);
			add("Teleport>Home", cape, AcademyItemOps.ACTION + 2000, 1);
			add("Ring of Life", cape, AcademyItemOps.ACTION + 2000, 0);
			add("Remove", cape, 9 + 2000, 0);
			AcademySubmenu.fold();
			AcademySubmenu.addGroup("Swap left-click", cape, AcademyMenu.ACTION, java.util.Arrays.asList("Remove", "Ring of Life"), 0);
			java.util.List<String> built = rows();
			assertEquals(java.util.Arrays.asList("Remove", "Ring of Life", "Teleport", "Spellbook", "Examine", "Cancel", "Swap left-click"), built);
			MiniMenu.sort(); // the next frame, the menu open
			assertEquals(built, rows());
			assertEquals("a secondary group still opens its sub-menu and nothing else", true, AcademySubmenu.group(4));

			MiniMenu.size = 0; // without Shift: rows as the game adds them
			add("Cancel", JagString.EMPTY, 1012, 0);
			add("Examine", cape, 1002, 0);
			add("Teleport>Home", cape, AcademyItemOps.ACTION, 1);
			add("Remove", cape, 9, 0);
			AcademySubmenu.fold();
			assertEquals(AcademySubmenu.ACTION, MiniMenu.actions[2]);
			built = rows();
			MiniMenu.sort();
			assertEquals(built, rows());
		} finally {
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	/** The open sub-menu is its group's, wherever that group's row is: rows moved under it showed another group's children in its box. */
	@Test
	public void theOpenSubMenuFollowsItsGroupsRow() {
		JagString cape = JagString.of("<col=ff9040>Max cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			add("Examine", cape, 1002, 0);
			add("Spellbook>Lunar", cape, AcademyItemOps.ACTION, 4);
			add("Teleport>Home", cape, AcademyItemOps.ACTION, 1);
			add("Remove", cape, 9, 0);
			AcademySubmenu.fold();
			Cs1ScriptRunner.isMenuOpen = true;
			int teleport = 2;
			assertEquals("Teleport", MiniMenu.ops[teleport].toString());
			AcademySubmenu.open = teleport; // as open(teleport) leaves it, without the fonts its layout measures with
			AcademySubmenu.openGroup = MiniMenu.intArgs1[teleport];
			AcademyMenu.promote(1); // Spellbook's row to the top: Teleport's row is one lower
			AcademySubmenu.track();
			assertEquals("Teleport", MiniMenu.ops[AcademySubmenu.open].toString());
			AcademyMenu.remove(AcademySubmenu.open); // its row gone
			AcademySubmenu.track();
			assertEquals(-1, AcademySubmenu.open);
		} finally {
			AcademySubmenu.open = -1;
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	/** A swap to a child (the construction cape's Teleport>Home) puts that child's own entry on top: one click home. */
	@Test
	public void aSwapToAChildMakesItTheLeftClick() {
		JagString cape = JagString.of("<col=ff9040>Construction cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			add("Teleport>Rimmington", cape, AcademyItemOps.ACTION, 2);
			add("Teleport>Home", cape, AcademyItemOps.ACTION, 1);
			add("Wear", cape, 9, 0);
			AcademySubmenu.fold();
			assertEquals(java.util.Arrays.asList("Teleport>Home", "Teleport>Rimmington"), AcademySubmenu.childOps(0));

			AcademySubmenu.unfold("teleport>home", cape);
			assertEquals(3, MiniMenu.size);
			assertEquals("Home", MiniMenu.ops[2].toString());
			assertEquals("its own action, not the group's", AcademyItemOps.ACTION, MiniMenu.actions[2]);
			assertEquals(1L << 32, MiniMenu.keys[2]);
		} finally {
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	/**
	 * Shift + right-click on a Max or Construction cape listed "Swap: Teleport>Home",
	 * which the next frame's fold (it runs while the menu is open) folded again: the menu kept its size with the rows gone,
	 * and the choice ran as "Home", which swapped nothing.
	 */
	@Test
	public void theClientsOwnRowsAreNeverFolded() {
		JagString cape = JagString.of("<col=ff9040>Construction cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = true;
		try {
			add("Swap: Teleport>Home", cape, AcademyMenu.ACTION, 0);
			AcademySubmenu.fold();
			assertEquals(1, MiniMenu.size);
			assertEquals("Swap: Teleport>Home", MiniMenu.ops[0].toString());
			assertEquals(AcademyMenu.ACTION, MiniMenu.actions[0]);
		} finally {
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	/** RuneLite's Swap left-click: one row, its options in a sub-menu, a cape's Teleport places under "Teleport", each its full op. */
	@Test
	public void swapLeftClickListsEveryOptionAndACapesPlaces() throws Exception {
		JagString cape = JagString.of("<col=ff9040>Max cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = false;
		java.lang.reflect.Field f = AcademyMenu.class.getDeclaredField("swaps");
		f.setAccessible(true);
		Object saved = f.get(null);
		java.util.Map<String, String> swaps = new java.util.TreeMap<>();
		f.set(null, swaps);
		try {
			add("Examine", cape, 1004, 0);
			add("Teleport>Guilds>Fishing Guild", cape, AcademyItemOps.ACTION, 2);
			add("Teleport>Home & POH>Home", cape, AcademyItemOps.ACTION, 1);
			add("Remove", cape, 9, 0);
			AcademySubmenu.fold();
			AcademyMenu.addSwapEntries();
			assertEquals(AcademyMenu.SWAP, MiniMenu.ops[0].toString());
			assertTrue("a sub-menu", AcademySubmenu.group(0));
			assertEquals(" > Remove; #Teleport; Home; Fishing Guild;", AcademySubmenu.describe(0));
			java.util.List<AcademySubmenu.Entry> children = AcademySubmenu.groups.get(MiniMenu.intArgs1[0]);
			assertEquals("Teleport>Home & POH>Home", AcademyMenu.choices.get((int) children.get(2).key - 1));
			assertEquals("Remove", AcademyMenu.choices.get((int) children.get(0).key - 1));

			int size = MiniMenu.size;
			Cs1ScriptRunner.isMenuOpen = true; // the next frame, the menu open
			AcademySubmenu.fold();
			assertEquals("nothing folds under the open menu", size, MiniMenu.size);

			Cs1ScriptRunner.isMenuOpen = false;
			swaps.put("max cape", "Teleport>Home & POH>Home");
			MiniMenu.size = 0;
			add("Examine", cape, 1004, 0);
			add("Remove", cape, 9, 0);
			AcademySubmenu.fold();
			AcademyMenu.addSwapEntries();
			assertEquals("one option: Reset alone", " > Reset;", AcademySubmenu.describe(0));
			assertEquals(null, AcademyMenu.choices.get((int) AcademySubmenu.groups.get(MiniMenu.intArgs1[0]).get(0).key - 1));
		} finally {
			f.set(null, saved);
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	@Test
	public void categoriesGetOneUnclickableHeaderEach() {
		JagString cape = JagString.of("<col=ff9040>Max cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			add("Teleport>Guilds>Fishing Guild", cape, AcademyItemOps.ACTION, 2);
			add("Teleport>Guilds>Warriors' Guild", cape, AcademyItemOps.ACTION, 1);
			add("Teleport>Home & POH>Home", cape, AcademyItemOps.ACTION, 0);
			AcademySubmenu.fold();

			assertEquals(1, MiniMenu.size);
			assertEquals("Teleport", MiniMenu.ops[0].toString());
			assertEquals(" > #Home & POH; Home; #Guilds; Warriors' Guild; Fishing Guild;", AcademySubmenu.describe(0));
			java.util.List<AcademySubmenu.Entry> children = AcademySubmenu.groups.get(MiniMenu.intArgs1[0]);
			assertEquals("the child keeps its own op", 2L << 32, children.get(4).key);
			assertArrayEquals("find skips the header", new int[]{0, 3}, AcademySubmenu.find("guild"));

			// one column: a header is 19 tall, a child 15, a gap of 6 above every header but the first
			assertArrayEquals(new int[]{1, 77 + 15 + 3}, AcademySubmenu.layout(children, 503));
			assertArrayEquals(new int[]{3, 22, 43, 62, 77}, AcademySubmenu.tops);
			AcademySubmenu.open = 0;
			AcademySubmenu.x = 100;
			AcademySubmenu.y = 0;
			AcademySubmenu.columnWidth = 50;
			AcademySubmenu.width = 50;
			AcademySubmenu.height = 95;
			assertEquals("a header is not clickable", -1, AcademySubmenu.childAt(110, 3 + 7));
			assertEquals(1, AcademySubmenu.childAt(110, 22 + 7));
			assertEquals("nor the gap above one", -1, AcademySubmenu.childAt(110, 39));
			assertEquals(3, AcademySubmenu.childAt(110, 62 + 7));
			assertEquals(4, AcademySubmenu.childAt(110, 77 + 14));
			assertArrayEquals(new int[]{110, 62 + 8}, AcademySubmenu.point(3));
			assertEquals("the Max cape's categories have icons", 4, AcademySubmenu.ICONS.size());
			assertEquals(Integer.valueOf(39003), AcademySubmenu.ICONS.get("Guilds"));
		} finally {
			AcademySubmenu.open = -1;
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	@Test
	public void aSwappedLeftClickOnAGroupOpensItsSubmenuAloneAtTheCursor() {
		JagString cape = JagString.of("<col=ff9040>Max cape");
		MiniMenu.size = 0;
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen;
		Font font = Fonts.b12Full;
		int canvasW = GameShell.canvasWidth, canvasH = GameShell.canvasHeight, mouseX = ScriptRunner.interfaceMouseX, mouseY = ScriptRunner.interfaceMouseY;
		byte[] metrics = new byte[257];
		java.util.Arrays.fill(metrics, (byte) 6);
		Fonts.b12Full = new SoftwareFont(metrics); // every glyph 6 px
		Cs1ScriptRunner.isMenuOpen = false;
		try {
			add("Examine", cape, 1004, 0);
			add("Remove", cape, 9, 0);
			// Teleport made the left click (AcademyMenu's swap): its children are the menu's last entries
			add("Teleport>Guilds>Fishing Guild", cape, AcademyItemOps.ACTION, 2);
			add("Teleport>Home & POH>Home", cape, AcademyItemOps.ACTION, 1);
			AcademySubmenu.fold();
			int top = MiniMenu.size - 1;
			assertEquals("the hover text names the swapped default", "Teleport <col=ff9040>Max cape", MiniMenu.getOp(top).toString());

			GameShell.canvasWidth = 765;
			GameShell.canvasHeight = 503;
			ScriptRunner.interfaceMouseX = 400;
			ScriptRunner.interfaceMouseY = 200;
			assertEquals("the click is the group's", true, AcademySubmenu.doAction(top));
			assertEquals(true, Cs1ScriptRunner.isMenuOpen);
			assertEquals(true, AcademySubmenu.alone);
			assertEquals(top, AcademySubmenu.open);
			assertEquals("centred on the cursor", 400 - AcademySubmenu.width / 2, AcademySubmenu.x);
			assertEquals(200, AcademySubmenu.y);
			assertArrayEquals("the menu is the sub-menu", new int[]{AcademySubmenu.x, 200, AcademySubmenu.width, AcademySubmenu.height},
				new int[]{InterfaceList.menuX, InterfaceList.menuY, InterfaceList.menuWidth, InterfaceList.menuHeight});
			assertEquals("Home, under its header", 1, AcademySubmenu.childAt(AcademySubmenu.x + 10, 200 + AcademySubmenu.tops[1] + 7));
			assertEquals(-1, AcademySubmenu.childAt(AcademySubmenu.x + 10, 200 + AcademySubmenu.tops[0] + 7));

			assertEquals("a click elsewhere closes it", true, AcademySubmenu.click(AcademySubmenu.x - 50, 400));
			assertEquals(false, Cs1ScriptRunner.isMenuOpen);
			assertEquals("Esc with no menu open is not the menu's", false, AcademySubmenu.escape());

			GameShell.canvasWidth = 120; // at the canvas edge it stays inside, a margin in
			ScriptRunner.interfaceMouseX = 110;
			ScriptRunner.interfaceMouseY = 495;
			AcademySubmenu.doAction(top);
			assertEquals(120 - AcademySubmenu.MARGIN - AcademySubmenu.width, AcademySubmenu.x);
			assertEquals("too low to fit below the cursor: moved up", 503 - AcademySubmenu.MARGIN - AcademySubmenu.height, AcademySubmenu.y);
			assertEquals("Esc closes it", true, AcademySubmenu.escape());
			assertEquals(false, Cs1ScriptRunner.isMenuOpen);
		} finally {
			AcademySubmenu.open = -1;
			AcademySubmenu.alone = false;
			MiniMenu.size = 0;
			Fonts.b12Full = font;
			GameShell.canvasWidth = canvasW;
			GameShell.canvasHeight = canvasH;
			ScriptRunner.interfaceMouseX = mouseX;
			ScriptRunner.interfaceMouseY = mouseY;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
		}
	}

	@Test
	public void aSubmenuStaysAMarginInsideTheCanvas() {
		int m = AcademySubmenu.MARGIN;
		assertEquals("fits: where it was", 200, AcademySubmenu.inside(200, 100, 503));
		assertEquals("would overflow the bottom: its bottom a margin above it", 503 - m - 100, AcademySubmenu.inside(450, 100, 503));
		assertEquals("would start above the top: a margin below it", m, AcademySubmenu.inside(-20, 100, 503));
		assertEquals("bigger than the room: from the top margin", m, AcademySubmenu.inside(10, 600, 503));
	}

	@Test
	public void theHoverFlyoutStaysInsideTheCanvas() {
		JagString cape = JagString.of("<col=ff9040>Max cape");
		MiniMenu.size = 0;
		Font font = Fonts.b12Full;
		int canvasW = GameShell.canvasWidth, canvasH = GameShell.canvasHeight;
		int menuX = InterfaceList.menuX, menuY = InterfaceList.menuY, menuW = InterfaceList.menuWidth;
		byte[] metrics = new byte[257];
		java.util.Arrays.fill(metrics, (byte) 6);
		Fonts.b12Full = new SoftwareFont(metrics);
		try {
			add("Teleport>Guilds>Fishing Guild", cape, AcademyItemOps.ACTION, 2);
			add("Teleport>Home & POH>Home", cape, AcademyItemOps.ACTION, 1);
			add("Remove", cape, 9, 0);
			AcademySubmenu.fold();
			int group = -1;
			for (int i = 0; i < MiniMenu.size; i++) {
				if (MiniMenu.actions[i] == AcademySubmenu.ACTION) {
					group = i;
				}
			}
			GameShell.canvasWidth = 765;
			GameShell.canvasHeight = 503;
			InterfaceList.menuX = 700; // a menu at the bottom right, its Teleport row near the canvas's foot
			InterfaceList.menuWidth = 60;
			InterfaceList.menuY = 503 - 19 - MiniMenu.size * 15;
			AcademySubmenu.open = -1;
			AcademySubmenu.open(group);
			assertEquals("no room right: to the menu's left", 700 - AcademySubmenu.width, AcademySubmenu.x);
			assertEquals("moved up off the bottom edge", 503 - AcademySubmenu.MARGIN - AcademySubmenu.height, AcademySubmenu.y);
		} finally {
			AcademySubmenu.open = -1;
			MiniMenu.size = 0;
			Fonts.b12Full = font;
			GameShell.canvasWidth = canvasW;
			GameShell.canvasHeight = canvasH;
			InterfaceList.menuX = menuX;
			InterfaceList.menuY = menuY;
			InterfaceList.menuWidth = menuW;
		}
	}

	@Test
	public void aSubmenuTallerThanTheCanvasSplitsIntoColumns() {
		java.util.List<AcademySubmenu.Entry> plain = new java.util.ArrayList<>();
		for (int j = 0; j < 40; j++) {
			plain.add(new AcademySubmenu.Entry(0, JagString.of("Place " + j)));
		}
		assertArrayEquals("fits in one column", new int[]{1, 21 * 15 + 6}, AcademySubmenu.layout(plain.subList(0, 21), 503));
		assertArrayEquals("(300 - 6) / 15 rows a column", new int[]{3, 19 * 15 + 6}, AcademySubmenu.layout(plain, 300));
		assertEquals(1, AcademySubmenu.columns[19]);
		assertEquals(3, AcademySubmenu.tops[19]);

		java.util.List<AcademySubmenu.Entry> sections = java.util.Arrays.asList(new AcademySubmenu.Entry(JagString.of("Home & POH")),
			plain.get(0), new AcademySubmenu.Entry(JagString.of("Guilds")), plain.get(1), plain.get(2));
		// room for the second header (34 + 6 + 19) but not the row under it: both go to the next column, without the gap
		assertArrayEquals(new int[]{2, 3 + 19 + 15 + 15 + 3}, AcademySubmenu.layout(sections, 66));
		assertArrayEquals(new int[]{0, 0, 1, 1, 1}, AcademySubmenu.columns);
		assertArrayEquals(new int[]{3, 22, 3, 22, 37}, AcademySubmenu.tops);
	}

	@Test
	public void aTagsClosingBracketIsNotASeparator() {
		assertEquals(8, AcademySubmenu.separator("Teleport>Taverley"));
		assertEquals(-1, AcademySubmenu.separator("<col=ff9040>Wield"));
		assertEquals(20, AcademySubmenu.separator("<col=ffffff>Teleport>Taverley"));
		assertEquals("no child", -1, AcademySubmenu.separator("Teleport>"));
		assertEquals(-1, AcademySubmenu.separator("Use"));
	}

	/**
	 * Barbarian Assault's egg launcher (interface 495) names its buttons "Poison egg -> Healer": folded into a sub-menu, a
	 * left click only opened it and no egg was ever fired.
	 */
	@Test
	public void anArrowIsNotASeparator() {
		assertEquals(-1, AcademySubmenu.separator("Poison egg -> Healer"));
		assertEquals(-1, AcademySubmenu.separator("Omega egg -> Queen"));
		assertEquals("a group's own '>' still ends it", 5, AcademySubmenu.separator("Shoot>Egg -> Healer"));
	}

	/**
	 * A Daemonheim floor's pile of items made a menu taller than the phone's 503 pixels, its foot off
	 * the screen. A menu that would not fit keeps its top rows and Cancel, and its lowest rows go under one "More
	 * options" row above Cancel, whose sub-menu lists each with its target and runs its own action.
	 */
	@Test
	public void aMenuTallerThanTheCanvasPutsItsLowestRowsUnderMoreOptions() {
		boolean wasOpen = Cs1ScriptRunner.isMenuOpen, wasPhone = AcademyPhone.on, wasStyled = InterfaceList.useStyledMenu;
		MiniMenu.size = 0;
		Cs1ScriptRunner.isMenuOpen = false;
		AcademyPhone.on = true; // 23 pixels a row
		InterfaceList.useStyledMenu = false; // 22 for the title
		try {
			add("Cancel", JagString.EMPTY, 1006, 0);
			add("Teleport>Home", JagString.of("Ring"), AcademyItemOps.ACTION, 0);
			AcademySubmenu.fold(); // a group row of its own: never moved (a sub-menu holds no sub-menu)
			for (int n = 1; n <= 20; n++) {
				add("Examine", JagString.of("<col=ff9040>Item " + n), 1004, n);
			}
			for (int n = 1; n <= 20; n++) {
				add("Take", JagString.of("<col=ff9040>Item " + n), 20, n);
			}
			int built = MiniMenu.size; // 42 rows: 988 pixels
			String top = MiniMenu.ops[built - 1] + " " + MiniMenu.opBases[built - 1];

			AcademySubmenu.overflow(503);

			int fit = (503 - 22) / 23;
			assertEquals("as many rows as the phone shows", fit, MiniMenu.size);
			assertEquals("the left click stays on top", top, MiniMenu.ops[MiniMenu.size - 1] + " " + MiniMenu.opBases[MiniMenu.size - 1]);
			assertEquals("Cancel", MiniMenu.ops[0].toString());
			assertEquals("the group row stays", "Teleport", MiniMenu.ops[1].toString());
			assertEquals("where the lowest row it holds was", "More options", MiniMenu.ops[2].toString());
			assertTrue(AcademySubmenu.group(2));
			java.util.List<AcademySubmenu.Entry> more = AcademySubmenu.groups.get(MiniMenu.intArgs1[2]);
			assertEquals("every row is in the menu or under More options", built + 1, MiniMenu.size + more.size());
			AcademySubmenu.Entry last = more.get(more.size() - 1);
			assertEquals("the lowest row is the sub-menu's last, its target shown", "Examine <col=ff9040>Item 1", last.label.toString());
			assertEquals("and run as it was", "Examine", last.op.toString());
			assertEquals(1L << 32, last.key);
			assertEquals((short) 1004, last.action);

			AcademySubmenu.overflow(503); // the next frame: nothing moves again
			assertEquals(fit, MiniMenu.size);
		} finally {
			MiniMenu.size = 0;
			Cs1ScriptRunner.isMenuOpen = wasOpen;
			AcademyPhone.on = wasPhone;
			InterfaceList.useStyledMenu = wasStyled;
		}
	}

	private static void add(String op, JagString base, int action, int n) {
		int i = MiniMenu.size++;
		MiniMenu.ops[i] = JagString.of(op);
		MiniMenu.opBases[i] = base;
		MiniMenu.actions[i] = (short) action;
		MiniMenu.cursors[i] = -1;
		MiniMenu.intArgs1[i] = 5;
		MiniMenu.intArgs2[i] = 149 << 16;
		MiniMenu.keys[i] = (long) n << 32;
	}
}
