package rt4;

/**
 * academy: OSRS's "Show worn items" in the bank (interface 12's worn-items panel), added to 762 after AcademyBank's buttons.
 * The button sits where OSRS has it, at the right end of the tab row; the bank's item count, which 530 kept there, goes
 * to the title bar's left as OSRS's does. While the panel is shown (VARP_OPEN, the world's) it covers the item grid:
 * the worn equipment in OSRS's places, each with Remove (to the inventory) and Examine, and OSRS's bonus list beside
 * it, filled by the world (the server's content.interfaces.BankWorn). Wearing from the bank is the backpack's own Wield / Wear,
 * which AcademyBank adds beside the bank (Shift makes it the left click). Shown only where the world handles it (VARP_ACADEMY).
 *
 * The academy's Sort (OSRS has none; a player's request), "Sort tab" while a tab is viewed and "Sort bank"
 * while all are (varbit 4893, the tab viewed + 1); the world sorts (the server's content.interfaces.BankSort). OSRS's button
 * face with OSRS's sort arrows (sprites 1050 and 1051, twice their size), in the bar beside Search (AcademyBank.Layout:
 * A player's proposal, option C, took the column left of the grid away); the title bar
 * keeps the title and its value alone (players ran into the buttons there). The layer these
 * are on grows with the bank, wider and taller.
 */
public final class AcademyBankWorn {
	public static final int BANK = 762;
	private static final int VARP_ACADEMY = 3430, BANK_BIT = 4, VARP_OPEN = 3431;
	private static final int VARP_BAR = 3402; // AcademyBank's: the world handles OSRS's bank buttons
	// the components the world knows (the server's content.interfaces.BankWorn)
	static final int TOGGLE = 140, SLOT = 141, LINES = 160; // SLOT + equipment slot (0-13); LINES..LINES+18
	// the server's BankSort.BUTTON
	static final int SORT = 155, SORT_ICON = 39006;
	static final int BUTTON = 36;
	private static final int VARBIT_TAB = 4893, ROOT = 61;
	private static final int START = 179;
	private static final int GRID = 73, SCROLLBAR = 95, COUNT_FRAME = 96, COUNT = 97, CAPACITY = 98;
	private static final int ICON = 901; // OSRS's equipment tab icon
	/** The figure on Show worn items: 901 (33 x 36, drawn in its columns 3-29 and rows 2-33) at 31 x 28, so the figure
	 *  is 25 px a side with five clear inside the face all round, as OSRS's bank draws it. */
	static final int FIGURE_W = 31, FIGURE_H = 28;
	private static final int BACKING = 297; // OSRS's window backing, which the worn items show on in place of the grid

	private static AcademyOsrsUi ui;
	private static Component root, back, panel, toggle, toggleFace, toggleIcon, slash, sort, sortFace, sortIcon;
	/** The options Sort has now. */
	private static String[] sortShown;
	private static final Component[] items = new Component[AcademyOsrsUi.SLOTS.length];
	private static int[] countOrig;

	/** Called when 762's components are decoded, after AcademyBank has added its own. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != BANK || old == null || old.length > TOGGLE || old.length <= CAPACITY) {
			return; // not the 762 this was laid out against, or AcademyBank's additions reach this class's ids
		}
		Component bank = old[61];
		ui = new AcademyOsrsUi(BANK, old, START, 1400); // room for AcademyBankPresets' and AcademyPotionStore's components after these
		root = ui.layer(bank, 0, 0, 512, 334);
		toggleFace = ui.sprite(root, AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON), 455, 43, 36, 36);
		ui.anchor(toggleFace);
		toggleIcon = ui.sprite(root, AcademyOsrsUi.osrs(ICON), 456, 46, FIGURE_W, FIGURE_H);
		toggle = AcademyBank.tip(ui.hit(TOGGLE, root, 455, 43, 36, 36, "Show worn items"), "Show the items you are wearing");
		sortFace = ui.sprite(root, AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON), 0, 0, BUTTON, BUTTON);
		sortIcon = ui.sprite(root, SORT_ICON, 4, 0, 28, 28);
		sort = AcademyBank.tip(ui.hit(SORT, root, 0, 0, BUTTON, BUTTON, "Sort bank"), "Sort your bank's items");
		sortShown = null;
		slash = ui.text(root, 54, 23, 8, 14, Sprites.p11FullId, 0xb4965a, 1);
		slash.text = JagString.of("/");

		back = ui.sprite(root, AcademyOsrsUi.osrs(BACKING), 19, 79, 475, 206); // ahead of the panel: the world's lines (160-178) draw over it
		back.spriteTiling = true;
		panel = ui.layer(root, 19, 79, 475, 206);
		Component grid = ui.layer(panel, 8, 6, AcademyOsrsUi.GRID_W, AcademyOsrsUi.GRID_H);
		ui.gridLines(grid);
		for (int i = 0; i < AcademyOsrsUi.SLOTS.length; i++) {
			int[] s = AcademyOsrsUi.SLOTS[i];
			items[i] = ui.slot(grid, s);
			ui.hit(SLOT + s[0], grid, s[1], s[2], 36, 36, "Remove", "Examine");
		}
		ui.bonuses(panel, 164, 6, LINES, 2, 345, 81);
		AcademyBankPresets.build(ui, bank);
		AcademyPotionStore.build(ui, root, old); // OSRS's potion storage, the other view over the grid
		AcademyGroupStorage.build(ui, root); // a Group Iron Man's tab for the group's storage
		AcademyBankSetup.build(ui, bank); // Sort's setup, the clean-up and the sorted bank
		AcademyBank.tipLayer(ui, bank); // last, so the tooltip draws over every button
		ui.finish();
		countOrig = new int[] {old[COUNT].baseX, old[COUNT].baseY, old[CAPACITY].baseX, old[CAPACITY].baseY, old[COUNT].halign, old[CAPACITY].halign};
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
			AcademyBankPresets.drawn(c, x, y);
			AcademyPotionStore.drawn(c, x, y);
			AcademyBankSetup.drawn(c, x, y);
		}
	}

	/** Whether the world handles the bank's academy buttons, so the column and the worn items button are shown. */
	static boolean on() {
		return ui != null && InterfaceList.components[BANK] == ui.all
			&& (VarpDomain.varp[VARP_ACADEMY] & BANK_BIT) != 0 && VarpDomain.varp[VARP_BAR] == 1 && AcademyBank.barEnabled;
	}

	/** Puts a button's face and hit, [w] x [h], at x, y, and its icon centred on the face. */
	static void button(Component face, Component icon, Component hit, int x, int y, int w, int h) {
		face.x = face.baseX = hit.x = hit.baseX = x;
		face.y = face.baseY = hit.y = hit.baseY = y;
		face.width = face.baseWidth = hit.width = hit.baseWidth = w;
		face.height = face.baseHeight = hit.height = hit.baseHeight = h;
		icon.x = icon.baseX = x + (w - icon.width) / 2;
		icon.y = icon.baseY = y + (h - icon.height) / 2;
	}

	/** A button in the bank's bar, in its 36 px place at [x]: the bar's face, and its 28 x 28 icon scaled to fit it. */
	static void barButton(Component face, Component icon, Component hit, int x, int grow) {
		int[] size = AcademyBank.fit(28, 28);
		icon.width = icon.baseWidth = size[0];
		icon.height = icon.baseHeight = size[1];
		button(face, icon, hit, x + (BUTTON - AcademyBank.FACE_W) / 2, AcademyBank.BAR_TOP + grow, AcademyBank.FACE_W, AcademyBank.FACE_H);
	}

	/** Every frame the bank is up: the button, the count's place, and the panel over the grid while it is shown. */
	public static void update() {
		if (ui == null || InterfaceList.components[BANK] != ui.all) {
			return;
		}
		Component[] all = ui.all;
		AcademyBank.placeTip(all);
		boolean on = on();
		root.hidden = !on;
		// OSRS keeps the item count at the top left: the button takes its place
		all[COUNT_FRAME].hidden = on;
		place(all[COUNT], on ? 22 : countOrig[0] + AcademyBank.wide, on ? 23 : countOrig[1], on ? 2 : countOrig[4]);
		place(all[CAPACITY], on ? 62 : countOrig[2] + AcademyBank.wide, on ? 23 : countOrig[3], on ? 0 : countOrig[5]);
		if (!on) {
			return;
		}
		// the layer grows with the bank, wider and taller (it stayed 512 x 334 and cut the bar off a taller bank)
		root.width = root.baseWidth = all[ROOT].baseWidth;
		root.height = root.baseHeight = all[ROOT].baseHeight;
		int grow = all[ROOT].baseHeight - 334;
		AcademyBank.Layout l = AcademyBank.layout();
		boolean covered = AcademyBankPresets.covering(); // a preset's preview or the icon picker stands in place of the grid
		toggle.hidden = toggleFace.hidden = toggleIcon.hidden = covered;
		sort.hidden = sortFace.hidden = sortIcon.hidden = covered || AcademyGroupStorage.shown();
		button(toggleFace, toggleIcon, toggle, l.worn, 43, AcademyBank.TAB_ROW_BUTTON, AcademyBank.TAB_ROW_BUTTON);
		barButton(sortFace, sortIcon, sort, l.sort, grow); // beside Search
		int tab = VarpDomain.getVarbit(VARBIT_TAB) - 1;
		String[] ops = sortOps(tab >= 1 && tab <= 9, AcademyBankSetup.known(), VarpDomain.varp[AcademyBankSetup.VARP]);
		if (!java.util.Arrays.equals(ops, sortShown)) {
			AcademyOsrsUi.setOps(sort, ops);
			sortShown = ops;
		}
		sortFace.spriteId = AcademyBank.smallFace(ui.over(sort));
		boolean open = VarpDomain.varp[VARP_OPEN] == 1 && !covered;
		boolean potions = AcademyPotionStore.update(all, covered); // the potion storage open over the grid
		AcademyGroupStorage.update(all, ui, covered);
		panel.hidden = back.hidden = !open;
		all[GRID].hidden = open || potions; // the grid and its scrollbar stay under the panel, out of reach
		all[SCROLLBAR].hidden = open || potions;
		Component grid = all[GRID];
		panel.y = panel.baseY = back.y = back.baseY = grid.baseY - 4; // over the grid, wherever and however tall the bank makes it
		back.height = back.baseHeight = grid.baseHeight + 6;
		back.width = back.baseWidth = panel.width = panel.baseWidth = 475 + AcademyBank.wide;
		toggle.ops[0] = JagString.of(open ? "Hide worn items" : "Show worn items");
		toggleFace.spriteId = AcademyBank.tabRowFace(open || ui.over(toggle));
		if (!open) {
			return;
		}
		for (int i = 0; i < items.length; i++) {
			int slot = AcademyOsrsUi.SLOTS[i][0];
			ui.worn(items[i], slot);
			Component hit = all[SLOT + slot];
			hit.hidden = items[i].objId < 0;
			if (items[i].objId >= 0) {
				hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(items[i].objId));
			}
		}
	}

	/**
	 * Sort's options: with a world that [knows] setups always in this order, Undo only while there is something to undo (null: its
	 * place stays empty, so the one after it keeps its number).
	 * Without a saved setup Sort sorts what is viewed, a [tab] or the bank.
	 */
	static String[] sortOps(boolean tab, boolean knows, int state) {
		String sort = tab && !(knows && (state & AcademyBankSetup.SAVED) != 0) ? "Sort tab" : "Sort bank";
		if (!knows) {
			return new String[] {sort};
		}
		String undo = (state & AcademyBankSetup.UNDO) != 0 ? "Undo last sort" : null;
		return (state & AcademyBankSetup.RESETS) != 0 ? new String[] {sort, "Set up sort", "Clean up bank", undo, "Reset sort to default"}
			: undo != null ? new String[] {sort, "Set up sort", "Clean up bank", undo} : new String[] {sort, "Set up sort", "Clean up bank"};
	}

	private static void place(Component c, int x, int y, int halign) {
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.halign = halign;
	}

	/** Whether a component of the bank window is one of the worn items' slots (the Emote Clue Items plugin marks those). */
	public static boolean wornItem(int componentId) {
		for (Component c : items) {
			if (c != null && c.id == componentId) {
				return true;
			}
		}
		return false;
	}

	private AcademyBankWorn() {
	}
}
