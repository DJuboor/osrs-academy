package rt4;

/**
 * academy: bank presets (the server's content.interfaces.BankPresets), as six tabs down the bank's left side, beside the grid: the bank's own top tabs
 * (sprites 1421, and 1419 for the selected one) turned on their side, one per preset, an empty one showing the top
 * row's "+" (1435). Resizable mode hangs them outside the window against its left frame, with the game showing in the
 * gaps between them, and the selected one opens through the frame into the window; fixed mode has no room outside, so
 * they stand just inside the frame, under the bank's top tabs, and the item grid moves right of them.
 *
 * A tab's left click shows its preset in place of the grid, tabs and button bar (the world sends the preset as the
 * inventories INV_WORN, INV_INVENTORY, INV_FAMILIAR and INV_POUCH): worn items as OSRS's worn-equipment screen (its
 * slots and the bars joining them) with Load, Cancel and Save current setup under them, one area showing the 28
 * inventory slots or the familiar's items (as many cells as the beast holds) under a switch, and the pouch's runes (its
 * fourth slot locked without the enhanced pouch, its fifth without the rune collector), on one darker backing. The
 * window is 530's size while it shows, which the preview fills (AcademyBank: no added width or height). A slot whose item the bank, inventory, worn items and rune pouch hold none of is red, and one they hold some but too few of is orange. Change icon opens a picker on the same backing: a search box over every named item, the skills and OSRS's
 * bosses, in groups. A click on a result carries its choice as the click's slot (PICK_ITEM + item, PICK_SKILL + skill,
 * PICK_BOSS + boss): the results are the created components of PICK, each at its choice's index.
 *
 * Every op is a click the world handles; names come from the world as the text of NAME + i. Shown only where the world
 * handles presets (VARP_FLAGS bit 0).
 *
 * The picker also chooses a bank tab's icon (the server's BankTabIcons): VARP_PICKER
 * holds TAB_PICKER + the tab, and the results are First slot (PICK_FIRST_SLOT, the default: the tab's first item) and
 * the tab's own items, the search narrowing them by name. Tabs are named as the bank's menus name them ("View tab 1" for
 * the first after View all).
 */
public final class AcademyBankPresets {
	private static final int BANK = AcademyBankWorn.BANK, ROOT = 61, GRID = 73, GRID_SCROLLBAR = 95, SEARCH_GRID = 102, TITLE = 24;
	// 530's grid shading (2, 3), the line above the bar (12) and the bar's buttons: hidden while the preview or picker covers them
	private static final int LINE = 12; // 530's line over the bar
	private static final int[] BAR = {2, 3, LINE, 14, 15, 16, 17, 18, 19, 20, 21};
	static final int VARP_FLAGS = 3404, VARP_ICON = 3405, VARP_PICKER = 3413, VARP_PREVIEW = 3414, PREVIEW_POUCH_BIT = 1 << 8;
	static final int COUNT = 6, SKILL_ICON = 1 << 16, BOSS_ICON = 2 << 16;
	// the components the world knows (the server's content.interfaces.BankPresets)
	static final int TAB = 300, NAME = 308, PICK = 316, PICK_CANCEL = 376, PREVIEW_LOAD = 377, PREVIEW_SAVE = 378, PREVIEW_CANCEL = 379;
	static final int PICK_ITEM = 200, PICK_SKILL = 30000, PICK_BOSS = 31000, PICK_FIRST_SLOT = PICK_ITEM - 1, TAB_PICKER = 100;
	// a bank tab's items shown at once: the results' faces and heading take the created components' indices under
	// PICK_FIRST_SLOT (drawn before the choices over them), so a tab of more is narrowed by the search
	private static final int TAB_ITEM_LIMIT = 190;
	static final int INV_WORN = 617, INV_INVENTORY = 618, INV_FAMILIAR = 619, INV_POUCH = 620;
	/** The skills' icons by the world's skill index (Skills.SKILL_NAME's order). */
	static final int[] SKILL_SPRITES = {197, 199, 198, 203, 200, 201, 202, 212, 214, 208, 211, 213, 207, 210, 209, 205, 204, 206, 216, 217, 215, 220, 221, 222, 3028};
	static final String[] SKILL_NAMES = {"Attack", "Defence", "Strength", "Hitpoints", "Ranged", "Prayer", "Magic", "Cooking", "Woodcutting",
		"Fletching", "Fishing", "Firemaking", "Crafting", "Smithing", "Mining", "Herblore", "Agility", "Thieving", "Slayer", "Farming", "Runecrafting",
		"Hunter", "Construction", "Summoning", "Dungeoneering"};
	/** OSRS's boss icons (sprites/osrs/bosses, sprites BOSS_SPRITE + i), in the world's order. */
	static final String[] BOSSES = {"Chaos Elemental", "Commander Zilyana", "Corporeal Beast", "Dagannoth Prime", "Dagannoth Rex", "Dagannoth Supreme",
		"General Graardor", "Giant Mole", "Kalphite Queen", "King Black Dragon", "Kree'arra", "K'ril Tsutsaroth", "TzTok-Jad"};
	static final int BOSS_SPRITE = 29720;

	// the bank's top tabs, from which the side tabs are made: 48 px canvases, the tab drawn in rows 10..47
	private static final int TOP_TAB = 1421, TOP_TAB_SELECTED = 1419, PLUS = 1435;
	// window geometry (762's root): the frame's inner edge at x 20, the content under the title band from y 42, the top
	// tabs' line at 82 (the grid under it), the bottom band at 319; the rule over the bar at AcademyBank.RULE_Y
	static final int INNER_X = 20, GRID_TOP = 82, FRAME_X = 13; // the frame's outer line at FRAME_X
	private static final int RIGHT_X = 493, TOP_Y = 42, BOTTOM_Y = 319;
	// the tabs, OSRS's side tabs' size (40 x 40, a whole item icon inside, 1 px apart): the top tab turned on its side, its
	// bottom rule standing as the line between the tabs and the content; shorter where the column has no room for six
	static final int IN_DEPTH = 40, TAB_LEN = 40, IN_GAP = 1;
	/** Resizable: the root stands this far right in its area, the tabs hanging in it outside the frame (AcademyBank.move). */
	static final int OUTSIDE = 24;
	// outside: tabs 35 deep (the top tab less its bottom rule) and the selected one 7 more, through the frame; 32 long, 3 apart
	static final int OUT_DEPTH = 35, OUT_LEN = 32, OUT_GAP = 3;
	// faces made here (sprites 29702-29719): side tabs, the selected ones in each backing's colour, slots, field, buttons
	private static final int FACE_OUT = 29700, FACE_OUT_SEL = 29701, FACE_IN = 29702, FACE_IN_SEL = 29703, FACE_SLOT = 29704, FACE_FIELD = 29705, FACE_FIELD_FIXED = 29706,
		FACE_BUTTON = 29707, FACE_CANCEL = 29708, FACE_WORN_PARTIAL = 29709, TINT_STEP = 10, FACE_SHORT = 31200, FACE_PARTIAL = 31201;
	private static final int SHORT_FILL = 0x6a1c14; // a slot's red when there's none of its item to load
	private static final int PARTIAL_FILL = 0x6a4a14; // its orange when there's some, too few for the saved amount
	private static final int BANK_INV = 95, INVENTORY = 93, WORN = 94;
	private static final java.util.regex.Pattern DOSE = java.util.regex.Pattern.compile("(.*?)\\s*\\((\\d+)\\)"); // as the world's BankPresets.DOSE
	/** The preview's and picker's backing, darker than the bank's 3a342c: 0 a neutral dark, 1 a warm one. */
	public static int tint = 0;
	private static final int[] BACKINGS = {0x24201a, 0x2c2114};
	private static final int CONTENT = 0x3a342c, LINE_DARK = 0x1c180e;
	private static final int[] RULE = {0x827865, 0x4f4835, 0x312a1c}; // the top tab's bottom rule, the line under the tabs
	// the preview's layout: worn items (OSRS's worn-equipment screen) with the buttons under them, then one area for the
	// inventory (4 x 7) or the familiar (up to 5 x 6, a pack yak's 30) under a switch, then the pouch (two a row)
	private static final int SLOT_W = 36, SLOT_H = 32, PITCH_X = 37, PITCH_Y = 36, COL_GAP = 10, LABEL_H = 16;
	private static final int INV_PITCH_Y = 33, FAM_SLOTS = 30, GRID_Y = 40;
	static final int WORN_W = AcademyOsrsUi.GRID_W, MID_W = 5 * PITCH_X - 1, RIGHT_W = 2 * PITCH_X - 1;
	static final int CONTENT_W = WORN_W + COL_GAP + MID_W + COL_GAP + RIGHT_W, CONTENT_H = GRID_Y + 7 * INV_PITCH_Y;
	private static final int BUTTON_H = 22, SEARCH_H = 20, CANCEL_W = 72, BUTTON_GAP = WORN_W - 2 * CANCEL_W;
	private static final int FACE = 170, FACE_SELECTED = 179, LOCK = 1342, INVENTORY_ICON = 29733, SUMMONING_ICON = 222;
	static final int PREVIEW_INVENTORY = 380, PREVIEW_FAMILIAR = 381, PREVIEW_ENHANCED_BIT = 1 << 9, PREVIEW_FAMILIAR_BIT = 1 << 10, PREVIEW_CAPACITY_SHIFT = 11;

	private static AcademyOsrsUi ui;
	private static Component strip, preview, picker, backing, pickBacking, pickInner, field, fieldText, cancelFace, cancelText, results;
	private static final Component[] rules = new Component[3];
	private static final Component[] faces = new Component[COUNT], icons = new Component[COUNT], hits = new Component[COUNT];
	private static final Component[] wornItems = new Component[AcademyOsrsUi.SLOTS.length], invItems = new Component[28], famItems = new Component[FAM_SLOTS], pouchItems = new Component[5];
	private static final Component[] labels = new Component[3], famFaces = new Component[FAM_SLOTS], invFaces = new Component[28];
	private static final Component[] wornFaces = new Component[AcademyOsrsUi.SLOTS.length], pouchFaces = new Component[5];
	private static Component preview0, switchInv, switchFam, famNone, pouchLock, pouchFace4, pouchLock5, pouchFace5;
	private static int gridX = -1, gridW, gridShift, searchX, searchW;
	private static String bankTitle;
	private static boolean covered;
	private static final boolean[] topTabHidden = new boolean[43];

	/** Called by AcademyBankWorn while it builds 762, before its builder finishes. */
	static void build(AcademyOsrsUi u, Component bank) {
		ui = u;
		u.padTo(PREVIEW_FAMILIAR + 1); // the ids the world knows are filled in below, over the padding
		preview = u.layer(bank, INNER_X, TOP_Y, RIGHT_X - INNER_X, BOTTOM_Y - TOP_Y); // after AcademyBankWorn's panel: over it
		picker = u.layer(bank, INNER_X, TOP_Y, RIGHT_X - INNER_X, BOTTOM_Y - TOP_Y);
		// the window's root's own, so placed, widened and dragged with it; after the preview and picker: over their backing
		strip = u.layer(bank, 0, 0, INNER_X + IN_DEPTH, 334);
		// the strip: the line between the tabs and the content runs behind them
		for (int k = 0; k < 3; k++) {
			rules[k] = u.rect(strip, 0, 0, 1, 1, RULE[k]);
		}
		for (int i = 0; i < COUNT; i++) {
			faces[i] = u.sprite(strip, FACE_IN, 0, 0, IN_DEPTH, TAB_LEN);
			icons[i] = u.item(strip, 0, 0);
			icons[i].outlineThickness = 0;
			icons[i].shadowColor = 0x302020;
			hits[i] = u.hit(TAB + i, strip, 0, 0, IN_DEPTH, TAB_LEN, ops(false));
		}
		for (int i = 0; i < COUNT; i++) {
			Component name = u.make(NAME + i, strip, 4, 0, 0, 0, 0);
			name.hidden = true;
			name.text = JagString.of("");
		}
		buildPreview(u);
		buildPicker(u);
	}

	private static void buildPreview(AcademyOsrsUi u) {
		backing = u.rect(preview, 0, 0, RIGHT_X - INNER_X, BOTTOM_Y - TOP_Y, BACKINGS[0]);
		preview0 = u.layer(preview, 0, 0, CONTENT_W, BOTTOM_Y - TOP_Y); // the columns, centred each frame
		int mx = WORN_W + COL_GAP, rx = mx + MID_W + COL_GAP, top = 4 + LABEL_H;
		String[] heads = {"Worn equipment", "Inventory", "Rune pouch"};
		int[][] at = {{0, 4}, {mx + 2 * 38 + 6, 12}, {rx, 4}};
		for (int k = 0; k < 3; k++) {
			labels[k] = u.text(preview0, at[k][0], at[k][1], 120, LABEL_H - 2, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 0);
			labels[k].text = JagString.of(heads[k]);
		}
		// worn: OSRS's worn-equipment screen, its slots and the bars joining them (the bank's worn items' layout)
		Component worn = u.layer(preview0, 0, top, AcademyOsrsUi.GRID_W, AcademyOsrsUi.GRID_H);
		u.gridLines(worn);
		for (int i = 0; i < AcademyOsrsUi.SLOTS.length; i++) {
			int[] s = AcademyOsrsUi.SLOTS[i];
			wornFaces[i] = u.sprite(worn, AcademyOsrsUi.osrs(FACE), s[1], s[2], 36, 36);
			u.sprite(worn, AcademyOsrsUi.osrs(s[3]), s[1] + 2, s[2] + 2, 32, 32); // the silhouette, just before the item
			wornItems[i] = icon(u, worn, s[1], s[2] + 2);
		}
		// the switch: OSRS's backpack and the Summoning icon, on the bank bar's faces (the shown one selected)
		switchInv = u.sprite(preview0, AcademyOsrsUi.osrs(FACE), mx, 0, 36, 36);
		u.sprite(preview0, INVENTORY_ICON, mx + 5, 4, 25, 27);
		switchFam = u.sprite(preview0, AcademyOsrsUi.osrs(FACE), mx + 38, 0, 36, 36);
		u.sprite(preview0, SUMMONING_ICON, mx + 38 + 6, 5, 25, 25);
		u.hit(PREVIEW_INVENTORY, preview0, mx, 0, 36, 36, "Inventory");
		u.hit(PREVIEW_FAMILIAR, preview0, mx + 38, 0, 36, 36, "Familiar");
		int ix = mx; // both grids start under the switch, at the area's left
		for (int i = 0; i < 28; i++) {
			int x = ix + (i % 4) * PITCH_X, y = GRID_Y + (i / 4) * INV_PITCH_Y;
			invFaces[i] = slot(u, preview0, x, y);
			invItems[i] = icon(u, preview0, x, y);
		}
		for (int i = 0; i < FAM_SLOTS; i++) { // placed each frame, by the familiar's size
			famFaces[i] = slot(u, preview0, mx, GRID_Y);
			famItems[i] = icon(u, preview0, mx, GRID_Y);
		}
		famNone = u.text(preview0, mx, GRID_Y + 40, MID_W, 30, Sprites.p12FullId, 0x8f8573, 1);
		famNone.text = JagString.of("Nothing saved for a familiar");
		// the pouch, two a row; the fourth slot locked without the enhanced pouch, as OSRS's, the fifth without the rune collector
		for (int i = 0; i < 5; i++) {
			int x = rx + (i % 2) * PITCH_X, y = top + (i / 2) * INV_PITCH_Y;
			Component face = pouchFaces[i] = slot(u, preview0, x, y);
			if (i == 3) {
				pouchFace4 = face;
				pouchLock = u.sprite(preview0, AcademyOsrsUi.osrs(LOCK), x + 4, y + 5, 29, 22);
			} else if (i == 4) {
				pouchFace5 = face;
				pouchLock5 = u.sprite(preview0, AcademyOsrsUi.osrs(LOCK), x + 4, y + 5, 29, 22);
			}
			pouchItems[i] = icon(u, preview0, x, y);
		}
		// under the worn items, their bottom level with the inventory's: Load and Cancel, then Save current setup
		int by = CONTENT_H - 2 * BUTTON_H - 3;
		int[][] buttons = {{PREVIEW_LOAD, 0, by, CANCEL_W}, {PREVIEW_CANCEL, CANCEL_W + BUTTON_GAP, by, CANCEL_W}, {PREVIEW_SAVE, 0, by + BUTTON_H + 3, WORN_W}};
		String[] names = {"Load", "Cancel", "Save current setup"};
		for (int k = 0; k < 3; k++) {
			int[] b = buttons[k];
			u.sprite(preview0, b[3] == WORN_W ? FACE_BUTTON : FACE_CANCEL, b[1], b[2], b[3], BUTTON_H);
			u.text(preview0, b[1], b[2], b[3], BUTTON_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of(names[k]);
		}
		for (int k = 0; k < 3; k++) {
			int[] b = buttons[k];
			u.hit(b[0], preview0, b[1], b[2], b[3], BUTTON_H, names[k]);
		}
	}

	private static final java.util.List<Component> slots = new java.util.ArrayList<>();

	private static Component slot(AcademyOsrsUi u, Component parent, int x, int y) {
		Component c = u.sprite(parent, FACE_SLOT, x, y, SLOT_W, SLOT_H);
		slots.add(c);
		return c;
	}

	private static Component icon(AcademyOsrsUi u, Component parent, int x, int y) {
		Component c = u.item(parent, x, y);
		c.outlineThickness = 1;
		return c;
	}

	private static void buildPicker(AcademyOsrsUi u) {
		pickBacking = u.rect(picker, 0, 0, RIGHT_X - INNER_X, BOTTOM_Y - TOP_Y, BACKINGS[0]);
		pickInner = u.layer(picker, 0, 0, RIGHT_X - INNER_X, BOTTOM_Y - TOP_Y); // right of the strip in fixed mode
		field = u.sprite(pickInner, FACE_FIELD, 8, 8, 300, SEARCH_H);
		fieldText = u.text(pickInner, 14, 8, 290, SEARCH_H, Sprites.p12FullId, AcademyOsrsUi.WHITE, 0);
		cancelFace = u.sprite(pickInner, FACE_CANCEL, 300, 7, CANCEL_W, BUTTON_H);
		cancelText = u.text(pickInner, 300, 7, CANCEL_W, BUTTON_H, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
		cancelText.text = JagString.of("Cancel");
		u.hit(PICK_CANCEL, pickInner, 300, 7, CANCEL_W, BUTTON_H, "Cancel");
		// the results' own id (the world's, below this layer's) is drawn ahead of the backing: a layer of its own, after it
		Component holder = u.layer(pickInner, 0, 0, RIGHT_X - INNER_X, BOTTOM_Y - TOP_Y);
		results = u.make(PICK, holder, 0, 8, 36, 300, 200);
		results.createdComponents = new Component[PICK_BOSS + BOSSES.length];
		shownQuery = null; // a bank opened again is decoded anew: its empty results are laid out on the picker's first frame
		u.anchor(field);
	}

	/** A tab's ops: View first (the left click); Import is available only on an empty tab. */
	static String[] ops(boolean saved) {
		return saved ? new String[] {"View", "Save current setup", "Rename", "Change icon", "Delete", "Load", "Share setup"} : new String[] {null, "Save current setup", null, null, null, null, null, "Import setup"};
	}

	/** An icon as the world sends it: {objId, spriteId}, -1 where unused (0 is no icon). */
	static int[] icon(int v) {
		if (v <= 0) {
			return new int[] {-1, -1};
		}
		int kind = v >> 16, n = v & 0xFFFF;
		if (kind == 1) {
			return new int[] {-1, n < SKILL_SPRITES.length ? SKILL_SPRITES[n] : -1};
		}
		if (kind == 2) {
			return new int[] {-1, n < BOSSES.length ? BOSS_SPRITE + n : -1};
		}
		return new int[] {v - 1, -1};
	}

	static boolean on() {
		return ui != null && InterfaceList.components[BANK] == ui.all && (VarpDomain.varp[VARP_FLAGS] & 1) != 0
			&& VarpDomain.varp[AcademyBank.VARP_BAR] == 1 && AcademyBank.barEnabled;
	}


	static boolean picking() {
		return on() && VarpDomain.varp[VARP_PICKER] > 0;
	}

	/** The bank tab (1-8) whose icon the picker is choosing, or 0 (a preset's, or none). */
	static int pickingTab() {
		int v = VarpDomain.varp[VARP_PICKER];
		return v > TAB_PICKER ? v - TAB_PICKER : 0;
	}

	static boolean previewing() {
		return on() && (VarpDomain.varp[VARP_PREVIEW] & 0xFF) > 0;
	}

	/** Whether the picker, the preview or Sort's setup stands in place of the grid, tabs and bar (AcademyBankWorn hides its own). */
	static boolean covering() {
		return picking() || previewing() || AcademyBankSetup.shown();
	}

	/** The tab shown open: the one being previewed or given an icon; -1 for none. */
	static int selected() {
		int pick = VarpDomain.varp[VARP_PICKER], shown = VarpDomain.varp[VARP_PREVIEW] & 0xFF;
		return pick > 0 && pick <= COUNT ? pick - 1 : pick == 0 && shown > 0 ? shown - 1 : -1;
	}

	/** Every frame the bank is up. */
	public static void update() {
		if (ui == null || InterfaceList.components[BANK] != ui.all) {
			return;
		}
		Component[] all = ui.all;
		Component root = all[ROOT], grid = all[GRID], search = all[SEARCH_GRID];
		faces(tabs(false, root.baseHeight - 334)[0][3]);
		if (gridX < 0) {
			gridX = grid.baseX;
			gridW = grid.baseWidth;
			searchX = search.baseX;
			searchW = search.baseWidth;
		}
		boolean on = on(), outside = on && resizable(), inside = on && !outside;
		root.x = root.baseX = outside ? OUTSIDE : 0;
		reach = outside ? OUTSIDE : 0;
		strip.hidden = !on || AcademyBankSetup.shown();
		// fixed mode: the grid starts right of the strip (the strip stands under the bank's top tabs, beside the grid);
		// resizable mode's wider window (AcademyBank.wide) makes it wider
		int shift = inside ? IN_DEPTH : 0, wide = AcademyBank.wide;
		grid.x = grid.baseX = gridX + shift;
		grid.width = grid.baseWidth = gridW - shift + wide;
		search.x = search.baseX = searchX + shift;
		search.width = search.baseWidth = searchW - shift + wide;
		gridShift = shift - wide;
		squeeze(grid, gridW, gridShift); // the script lays out ten 44 px columns for 530's width: closer together, or further apart
		squeeze(search, searchW, shift - wide);
		cover(all, covering());
		if (!on) {
			preview.hidden = picker.hidden = true;
			return;
		}
		int grow = root.baseHeight - 334, bottom = BOTTOM_Y + grow;
		strip(all, outside, grow);
		// the preview and the picker: the content right of the strip, from under the title band to the bottom band
		// one backing over the whole content, under the strip too, which stands on it; its contents right of the strip
		int px = INNER_X, pw = RIGHT_X + AcademyBank.wide - px, ph = bottom - TOP_Y;
		for (Component c : new Component[] {preview, picker}) {
			c.x = c.baseX = px;
			c.y = c.baseY = TOP_Y;
			c.width = c.baseWidth = pw;
			c.height = c.baseHeight = ph;
		}
		backing.color = pickBacking.color = BACKINGS[tint];
		backing.width = backing.baseWidth = pickBacking.width = pickBacking.baseWidth = pw;
		backing.height = backing.baseHeight = pickBacking.height = pickBacking.baseHeight = ph;
		picker.hidden = !picking();
		if (picker.hidden) {
			shownTab = -1; // the next picker starts with an empty search
		}
		preview.hidden = !previewing() || picking();
		for (Component c : slots) {
			c.spriteId = FACE_SLOT + TINT_STEP * tint;
		}
		if (!preview.hidden) {
			updatePreview(all, pw, ph, shift);
		}
		if (!picker.hidden) {
			updatePicker(pw, ph, shift);
		}
	}

	static boolean resizable() {
		return InterfaceList.topLevelInterface == 746;
	}

	/** How far the bank's area widens left for the strip: resizable mode only (AcademyBank.move). */
	static int outside() {
		return on() && resizable() ? OUTSIDE : 0;
	}

	/** How far left of the bank's root its children draw and take clicks (Cs1ScriptRunner, InterfaceList): the strip. */
	static int reach;

	/** How far left of [c] its children draw: [reach] for the bank's root, else 0. */
	static int reach(Component c) {
		return c.id == (BANK << 16 | ROOT) ? reach : 0;
	}

	/**
	 * Each tab's {x, y, depth, length} in the strip, outside the frame or inside it. Outside: down from the bank's top
	 * tabs' line, against the frame's outer line. Inside: down the frame's left column from just under the top tabs' line,
	 * TAB_LEN long, or as long as six fit above the rule over the bar (a bank [grow] px taller has more room).
	 */
	static int[][] tabs(boolean outside, int grow) {
		int[][] out = new int[COUNT][];
		if (outside) {
			for (int i = 0; i < COUNT; i++) {
				out[i] = new int[] {OUTSIDE + FRAME_X - OUT_DEPTH, GRID_TOP - 1 + i * (OUT_LEN + OUT_GAP), OUT_DEPTH, OUT_LEN};
			}
			return out;
		}
		int top = GRID_TOP + 1, len = Math.min(TAB_LEN, (AcademyBank.RULE_Y + grow - top - (COUNT - 1) * IN_GAP) / COUNT);
		for (int i = 0; i < COUNT; i++) {
			out[i] = new int[] {INNER_X, top + i * (len + IN_GAP), IN_DEPTH, len};
		}
		return out;
	}

	/** The tabs: their faces, icons and ops, outside the frame or inside it. */
	private static void strip(Component[] all, boolean outside, int grow) {
		int[][] at = tabs(outside, grow);
		int depth = at[0][2], len = at[0][3], x0 = at[0][0];
		strip.x = strip.baseX = outside ? -OUTSIDE : 0; // the root's own: outside, it reaches left of the root
		strip.y = strip.baseY = 0;
		strip.width = strip.baseWidth = OUTSIDE + INNER_X + IN_DEPTH;
		strip.height = strip.baseHeight = 334 + grow;
		// fixed mode: the rule between the tabs and the content, from the top tabs' line down to the bar
		for (int k = 0; k < 3; k++) {
			Component r = rules[k];
			r.hidden = outside;
			r.x = r.baseX = INNER_X + IN_DEPTH - 3 + k;
			r.y = r.baseY = GRID_TOP;
			r.width = r.baseWidth = 1;
			r.height = r.baseHeight = AcademyBank.RULE_Y + grow - GRID_TOP;
		}
		int flags = VarpDomain.varp[VARP_FLAGS], open = selected();
		for (int i = 0; i < COUNT; i++) {
			boolean saved = (flags & 1 << (i + 1)) != 0, sel = i == open;
			int y = at[i][1];
			Component face = faces[i], icon = icons[i], hit = hits[i];
			face.spriteId = outside ? (sel ? FACE_OUT_SEL + TINT_STEP * tint : FACE_OUT) : (sel ? FACE_IN_SEL + TINT_STEP * tint : FACE_IN);
			face.x = face.baseX = hit.x = hit.baseX = x0;
			face.y = face.baseY = hit.y = hit.baseY = y;
			face.width = face.baseWidth = outside && sel ? OUT_DEPTH + INNER_X - FRAME_X : depth;
			face.height = face.baseHeight = hit.height = hit.baseHeight = len;
			hit.width = hit.baseWidth = depth;
			int[] ic = saved ? icon(VarpDomain.varp[VARP_ICON + i]) : new int[] {-1, PLUS};
			icon.objId = ic[0];
			icon.objCount = 1;
			icon.objDrawText = false;
			icon.spriteId = ic[1];
			icon.hidden = ic[0] < 0 && ic[1] < 0;
			// right of the tab's 4 px top edge (now its left), centred; an item whole (36 x 32) as OSRS's side tabs draw
			// it, smaller in a shorter tab; a skill or boss sprite square, the "+" on its own 36 x 32 canvas
			// outside: items at 36:32 as wide as the tab holds, the "+" on its own 36 x 32 canvas
			int iw, ih;
			if (ic[1] >= 0 && ic[1] != PLUS) {
				iw = ih = Math.min(26, len - 6);
			} else if (outside && ic[1] != PLUS) {
				ih = Math.min(32, len - 6);
				iw = Math.min(depth - 7, ih * 36 / 32);
			} else {
				ih = Math.min(32, len - 4);
				iw = ih * 36 / 32;
			}
			icon.width = icon.baseWidth = iw;
			icon.height = icon.baseHeight = ih;
			icon.x = icon.baseX = x0 + 4 + (depth - 4 - iw) / 2;
			icon.y = icon.baseY = y + (len - ih) / 2;
			JagString name = all[NAME + i].text;
			String n = name == null || name.length() == 0 ? "Preset " + (i + 1) : name.toString();
			if (saved != (hit.ops != null && hit.ops[0] != null)) {
				AcademyOsrsUi.setOps(hit, ops(saved));
			}
			hit.optionBase = JagString.of("<col=ff9040>" + n);
		}
	}

	/** While the picker or preview covers them: the grid, the bank's top tabs, the worn items button and the bar hidden. */
	private static void cover(Component[] all, boolean on) {
		Component title = all[TITLE];
		if (on != covered) {
			covered = on;
			for (int c = 25; c <= 42; c++) {
				if (on) {
					topTabHidden[c] = all[c].hidden;
				}
				all[c].hidden = on || topTabHidden[c];
			}
			if (!on) {
				for (int c : BAR) {
					all[c].hidden = false;
				}
				all[GRID].hidden = all[GRID_SCROLLBAR].hidden = false;
				if (bankTitle != null) {
					title.text = JagString.of(bankTitle);
				}
			}
		}
		for (int c = 25; c <= 42 && on; c++) { // the bank's script can lay its tabs out under the cover, as the bank changes
			if (!all[c].hidden) {
				all[c].hidden = true;
				topTabHidden[c] = false;
			}
		}
		if (!on) {
			bankTitle = title.text == null ? null : title.text.toString();
			return;
		}
		boolean setup = AcademyBankSetup.shown(); // it keeps the bank's shading, and the lines over its bar
		for (int c : BAR) {
			all[c].hidden = !setup || c > LINE;
		}
		for (int c = AcademyBank.BUTTON_QTY_1; c < AcademyBank.BUTTON_QTY_1 + 20 && c < all.length; c++) {
			all[c].hidden = !setup || c != AcademyBank.RULE; // AcademyBank's own buttons and their faces, rules and icons
		}
		all[GRID].hidden = all[GRID_SCROLLBAR].hidden = all[SEARCH_GRID].hidden = true;
		int shown = selected(), bankTab = pickingTab();
		JagString name = shown >= 0 ? all[NAME + shown].text : null;
		String n = bankTab > 0 ? "tab " + bankTab : name == null || name.length() == 0 ? "Preset " + (shown + 1) : name.toString();
		title.text = JagString.of(AcademyBankSetup.shown() ? AcademyBankSetup.title() : picking() ? "Choose an icon for " + n : n);
	}

	private static void updatePreview(Component[] all, int pw, int ph, int inset) {
		preview0.x = preview0.baseX = inset + (pw - inset - CONTENT_W) / 2;
		preview0.y = preview0.baseY = Math.max(0, (ph - CONTENT_H) / 2);
		int v = VarpDomain.varp[VARP_PREVIEW];
		java.util.Map<String, Integer> need = new java.util.HashMap<>(), have = new java.util.HashMap<>();
		for (int inv : new int[] {INV_WORN, INV_INVENTORY, INV_FAMILIAR, INV_POUCH}) {
			tally(need, inv);
		}
		for (int inv : new int[] {BANK_INV, INVENTORY, WORN, AcademyPotionStore.INV}) { // what a load has to take from: it banks the rest first (a potion the bank lacks comes from the potion storage)
			tally(have, inv);
		}
		pouch(VarpDomain.varp).forEach((obj, n) -> have.merge(key(obj), n, Integer::sum)); // the pouch keeps what the preset's pouch wants and banks the rest
		java.util.Map<String, Boolean> lacking = lacking(need, have);
		for (int i = 0; i < wornItems.length; i++) {
			show(wornItems[i], INV_WORN, AcademyOsrsUi.SLOTS[i][0]);
			wornFaces[i].spriteId = AcademyOsrsUi.osrs(FACE);
			mark(wornFaces[i], wornItems[i], lacking, AcademyOsrsUi.osrs(FACE_SELECTED), FACE_WORN_PARTIAL); // OSRS's red face, or its face in orange
			all[(wornItems[i].id & 0xFFFF) - 1].hidden = wornItems[i].objId >= 0; // the silhouette, while something is worn
		}
		boolean fam = (v & PREVIEW_FAMILIAR_BIT) != 0;
		int capacity = Math.min(FAM_SLOTS, v >>> PREVIEW_CAPACITY_SHIFT), held = 0;
		for (int i = 0; i < FAM_SLOTS; i++) {
			if (Inv.getItemType(INV_FAMILIAR, i) >= 0) {
				held++;
			}
		}
		switchInv.spriteId = AcademyOsrsUi.osrs(fam ? FACE : FACE_SELECTED);
		switchFam.spriteId = AcademyOsrsUi.osrs(fam ? FACE_SELECTED : FACE);
		labels[1].text = JagString.of(fam ? "Familiar" + (capacity > 0 ? "  <col=8f8573>" + held + " / " + capacity : "") : "Inventory");
		for (int i = 0; i < 28; i++) {
			show(invItems[i], INV_INVENTORY, i);
			mark(invFaces[i], invItems[i], lacking, FACE_SHORT, FACE_PARTIAL);
			invItems[i].hidden |= fam;
			invFaces[i].hidden = fam;
		}
		// the familiar's grid: four columns, five for a beast bigger than twenty (a pack yak's 30 in 5 x 6), from the
		// area's left under the switch, as the inventory's
		int cols = capacity > 20 ? 5 : 4, fx = WORN_W + COL_GAP;
		for (int i = 0; i < FAM_SLOTS; i++) {
			int x = fx + (i % cols) * PITCH_X, y = GRID_Y + (i / cols) * INV_PITCH_Y;
			Component face = famFaces[i], item = famItems[i];
			face.x = face.baseX = item.x = item.baseX = x;
			face.y = face.baseY = y;
			item.y = item.baseY = y;
			show(item, INV_FAMILIAR, i);
			mark(face, item, lacking, FACE_SHORT, FACE_PARTIAL);
			face.hidden = !fam || i >= capacity;
			item.hidden |= !fam || i >= capacity;
		}
		famNone.hidden = !fam || capacity > 0;
		boolean pouch = (v & PREVIEW_POUCH_BIT) != 0, enhanced = (v & PREVIEW_ENHANCED_BIT) != 0;
		for (int i = 0; i < 5; i++) { // faded when the preset has no pouch
			show(pouchItems[i], INV_POUCH, i);
			mark(pouchFaces[i], pouchItems[i], lacking, FACE_SHORT, FACE_PARTIAL);
			pouchFaces[i].alpha = pouch ? 0 : 0x80;
		}
		boolean five = enhanced && AcademyRunePouch.slots() >= 5;
		pouchLock.hidden = enhanced;
		pouchFace4.alpha = enhanced && pouch ? 0 : 0x80;
		pouchLock5.hidden = five;
		pouchFace5.alpha = five && pouch ? 0 : 0x80;
	}

	/** Adds each item of the inventory to [counts], under its key. */
	private static void tally(java.util.Map<String, Integer> counts, int inv) {
		Inv in = (Inv) Inv.objectContainerCache.get(inv);
		if (in == null) {
			return;
		}
		java.util.Set<Integer> linked = inv == BANK_INV ? AcademyPotionStore.linked() : java.util.Collections.emptySet(); // counted in the store's
		for (int i = 0; i < in.objectIds.length; i++) {
			if (in.objectIds[i] >= 0 && in.objectStackSizes[i] > 0 && !linked.contains(in.objectIds[i])) {
				counts.merge(key(in.objectIds[i]), in.objectStackSizes[i], Integer::sum);
			}
		}
	}

	/** The rune pouch's runes by id, from the varps the world sends them in (AcademyRunePouch), carried or not. */
	static java.util.Map<Integer, Integer> pouch(int[] varps) {
		java.util.Map<Integer, Integer> out = new java.util.HashMap<>();
		for (int i = 0; i < AcademyRunePouch.SLOTS; i++) {
			int v = varps[AcademyRunePouch.FIRST + i];
			if (v != 0) {
				out.merge(v & 0xFFFF, v >>> 16, Integer::sum);
			}
		}
		return out;
	}

	/**
	 * What a load can take for an item: its unnoted form, any of its degrade or charge states ([family]), and a potion or
	 * charged item any of its family's doses, as the world's BankPresets.source takes the family's highest.
	 */
	private static String key(int obj) {
		ObjType t = ObjTypeList.get(obj);
		if (t.certtemplate != -1 && t.certlink != -1) {
			t = ObjTypeList.get(obj = t.certlink);
		}
		java.util.regex.Matcher m = t.name == null ? null : DOSE.matcher(t.name.toString());
		return m != null && m.matches() ? m.group(1).toLowerCase() : "#" + family(obj);
	}

	// a Barrows piece's repaired obj, in the order of its degraded objs: 100 75 50 25 broken from 4856, six objs apart
	private static final int[] BARROWS = {4708, 4710, 4712, 4714, 4716, 4718, 4720, 4722, 4724, 4726, 4728, 4730, 4732, 4734, 4736, 4738,
		4745, 4747, 4749, 4751, 4753, 4755, 4757, 4759};
	private static final int BARROWS_DEGRADED = 4856, NEW_CRYSTAL_BOW = 4212, NEW_CRYSTAL_SHIELD = 4224;
	// the world's Max capes (MaxCape.CAPES: red, the Fire max cape, the recolours, then the Fire max cape recoloured), each hood the cape's next obj
	private static final int MAX_CAPE = 14663, MAX_HOOD = 14664;
	private static final int[] MAX_CAPES = {14663, 14690, 14692, 14694, 14696, 14698, 14717, 14719, 14721, 14723};
	// 530's skillcapes (Skillcape.SKILLCAPES), each trimmed one the next obj
	private static final int[] SKILLCAPES = {9747, 9753, 9750, 9768, 9756, 9759, 9762, 9801, 9807, 9783, 9798, 9804, 9780, 9795, 9792, 9774,
		9771, 9777, 9786, 9810, 9765, 9948, 9789, 12169};
	// the Slayer helmet, (e), (charged) and (ring) (SlayerItems.HELMETS, SlayerHelmetRing.HELM); the Skilling master's cape
	private static final int[] SLAYER_HELMETS = {13263, 14636, 14637, 14669};
	private static final int SKILLING_MASTER_CAPE = 14702;
	/** Zulrah's blowpipe, trident and three serpentine helms, the dragonfire shield, Bryophyta's staff, the bottomless milk bucket and the cowbell amulet: each charged, then empty. */
	private static final int[][] CHARGED_AND_EMPTY = {{15703, 15702}, {15705, 15706}, {15709, 15708}, {15724, 15723}, {15726, 15725}, {11283, 11284},
		{16725, 16724}, {16743, 16742}, {16745, 16744}};

	/**
	 * The obj standing for [obj]'s family, its own if it has none, as the world's content.items.ItemFamily: every Max cape
	 * colour and the Fire max cape (the red one), every Max hood (the red one's), a skillcape and its trimmed one (the
	 * untrimmed), the Slayer helmets (the plain one), the Skilling master's cape and its trimmed one, a Barrows piece's
	 * degrade states (its repaired obj) and the crystal bow's and shield's charges (their new ones; from
	 * BarrowsEquipment and CrystalEquipmentRegister), and what is held charged or empty (the charged one). AcademyBankPresetsTest lists ItemFamily's ids.
	 */
	static int family(int obj) {
		for (int cape : MAX_CAPES) {
			if (obj == cape || obj == cape + 1) {
				return obj == cape ? MAX_CAPE : MAX_HOOD;
			}
		}
		for (int cape : SKILLCAPES) {
			if (obj == cape + 1) {
				return cape;
			}
		}
		for (int helmet : SLAYER_HELMETS) {
			if (obj == helmet) {
				return SLAYER_HELMETS[0];
			}
		}
		if (obj == SKILLING_MASTER_CAPE + 1) {
			return SKILLING_MASTER_CAPE;
		}
		for (int[] pair : CHARGED_AND_EMPTY) {
			if (obj == pair[1]) {
				return pair[0];
			}
		}
		int d = obj - BARROWS_DEGRADED;
		if (d >= 0 && d < BARROWS.length * 6 && d % 6 < 5) {
			return BARROWS[d / 6];
		}
		if (obj >= NEW_CRYSTAL_BOW && obj <= NEW_CRYSTAL_BOW + 11 && obj != NEW_CRYSTAL_BOW + 1) { // 4213 is the bow's note
			return NEW_CRYSTAL_BOW;
		}
		if (obj > NEW_CRYSTAL_SHIELD && obj <= NEW_CRYSTAL_SHIELD + 10) {
			return NEW_CRYSTAL_SHIELD;
		}
		return obj;
	}

	/** The keys [need] has more of than [have]: true for none at all, false for some (a short stack is no missing item). */
	static java.util.Map<String, Boolean> lacking(java.util.Map<String, Integer> need, java.util.Map<String, Integer> have) {
		java.util.Map<String, Boolean> out = new java.util.HashMap<>();
		need.forEach((k, n) -> {
			int held = have.getOrDefault(k, 0);
			if (n > held) {
				out.put(k, held <= 0);
			}
		});
		return out;
	}

	/** A slot's face [shortFace] (red) while there's none of its item, [partialFace] (orange) while there's too little. */
	private static void mark(Component face, Component item, java.util.Map<String, Boolean> lacking, int shortFace, int partialFace) {
		Boolean none = item.objId >= 0 ? lacking.get(key(item.objId)) : null;
		if (none != null) {
			face.spriteId = none ? shortFace : partialFace;
		}
	}

	private static void show(Component c, int inv, int slot) {
		int obj = Inv.getItemType(inv, slot);
		c.objId = obj;
		c.objCount = Inv.getItemCount(inv, slot);
		c.objDrawText = obj >= 0 && (ObjTypeList.get(obj).stackable == 1 || c.objCount > 1);
		c.hidden = obj < 0;
	}

	// ---- the picker ----

	private static final StringBuilder query = new StringBuilder();
	private static String shownQuery;
	private static int shownTab = -1, shownWidth;
	private static java.util.List<int[]> itemNames; // every named item, once: {id}; its name in itemNameList
	private static java.util.List<String> itemNameList;
	private static final java.util.List<Component> pool = new java.util.ArrayList<>();
	private static final java.util.List<Component> textPool = new java.util.ArrayList<>();
	private static final int ITEM_LIMIT = 120;
	private static final ServerActiveProperties NONE = new ServerActiveProperties(0, -1); // a created component needs one

	/** The picker has the keyboard while it is open (AcademyChat.filterKeys). */
	public static boolean searching() {
		return picking() && AcademyBank.open();
	}

	/** The frame's key queue: typing goes to the search. Empties the queue. */
	public static void keys() {
		for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (code == Keyboard.KEY_BACK_SPACE) {
				if (query.length() > 0) {
					query.setLength(query.length() - 1);
				}
			} else if (c >= 32 && c < 127 && query.length() < 30) {
				query.append((char) c);
			}
		}
		InterfaceList.keyQueueSize = 0;
	}

	static void updatePicker(int pw0, int ph, int inset) {
		int pw = pw0 - inset;
		Component holder = ui.all[results.overlayer & 0xFFFF];
		pickInner.x = pickInner.baseX = inset;
		pickInner.width = pickInner.baseWidth = holder.width = holder.baseWidth = pw;
		pickInner.height = pickInner.baseHeight = ph;
		holder.height = holder.baseHeight = ph;
		int tab = VarpDomain.varp[VARP_PICKER] - 1;
		if (tab != shownTab) { // a new picker: an empty search
			shownTab = tab;
			query.setLength(0);
			results.scrollY = 0;
		}
		int fw = pw - 16 - CANCEL_W - 8;
		field.width = field.baseWidth = fw;
		field.spriteId = inset > 0 ? FACE_FIELD_FIXED : FACE_FIELD; // fixed mode: right of the tabs
		fieldText.width = fieldText.baseWidth = fw - 12;
		boolean blink = client.loop / 20 % 2 == 0;
		fieldText.text = JagString.of(query.length() == 0 ? "<col=8f8573>" + (pickingTab() > 0 ? "Search this tab's items" : "Search items, skills and bosses") : query + (blink ? "*" : ""));
		int cx = 8 + fw + 8;
		cancelFace.x = cancelFace.baseX = cancelText.x = cancelText.baseX = cx;
		ui.all[PICK_CANCEL].x = ui.all[PICK_CANCEL].baseX = cx;
		results.width = results.baseWidth = pw - 16 - 16;
		results.height = results.baseHeight = ph - 36 - 6;
		String q = query.toString().trim().toLowerCase();
		if (pickingTab() > 0) {
			q = "tab " + pickingTab() + ":" + tabItems(pickingTab()) + "|" + q; // the tab's items change as the bank does
		}
		if (!q.equals(shownQuery) || shownWidth != results.width) {
			shownQuery = q;
			shownWidth = results.width;
			results.scrollY = 0;
			layout(q);
		}
	}

	/** Bank tab [tab]'s items (container 95, tabs 1-8 first, each tab's size in varbits 4885..4892), each once. */
	static java.util.List<Integer> tabItems(int tab) {
		int from = 0;
		for (int t = 1; t < tab; t++) {
			from += VarpDomain.getVarbit(4885 + t - 1);
		}
		java.util.List<Integer> out = new java.util.ArrayList<>();
		for (int i = from, to = from + VarpDomain.getVarbit(4885 + tab - 1); i < to; i++) {
			int obj = Inv.getItemType(BANK_INV, i);
			if (obj >= 0 && !out.contains(obj)) {
				out.add(obj);
			}
		}
		return out;
	}

	/** The results for q: Items, Skills and Bosses, each a heading and rows of cells, as created components of PICK. */
	private static void layout(String q) {
		int bankTab = pickingTab();
		if (bankTab > 0) {
			q = q.substring(q.indexOf('|') + 1);
		}
		java.util.List<Integer> items;
		java.util.List<Integer> skills = new java.util.ArrayList<>(), bosses = new java.util.ArrayList<>();
		boolean more = false;
		if (bankTab > 0) { // First slot, then the tab's items whose names hold q
			items = new java.util.ArrayList<>();
			java.util.List<Integer> held = tabItems(bankTab);
			if (q.isEmpty() && !held.isEmpty()) {
				items.add(-1 - held.get(0)); // First slot: drawn as the first item, chosen as PICK_FIRST_SLOT
			}
			for (int obj : held) {
				if (q.isEmpty() || AcademyOsrsUi.name(obj).toString().toLowerCase().contains(q)) {
					if (items.size() == TAB_ITEM_LIMIT) {
						more = true;
						break;
					}
					items.add(obj);
				}
			}
		} else {
			items = q.isEmpty() ? carried() : search(q);
			for (int i = 0; i < SKILL_NAMES.length; i++) {
				if (q.isEmpty() || SKILL_NAMES[i].toLowerCase().contains(q)) {
					skills.add(i);
				}
			}
			for (int i = 0; i < BOSSES.length; i++) {
				if (q.isEmpty() || BOSSES[i].toLowerCase().contains(q)) {
					bosses.add(i);
				}
			}
		}
		Component[] cells = results.createdComponents;
		java.util.Arrays.fill(cells, null);
		int cols = Math.max(1, (results.width + 1) / PITCH_X), y = 0, used = 0, texts = 0;
		int faceSlot = 0;
		String[] heads = {bankTab > 0 ? "Tab " + bankTab : "Items", "Skills", "Bosses"};
		java.util.List<java.util.List<Integer>> groups = java.util.Arrays.asList(items, skills, bosses);
		for (int g = 0; g < 3; g++) {
			java.util.List<Integer> group = groups.get(g);
			if (group.isEmpty() && !(g == 0 && q.isEmpty())) {
				continue;
			}
			Component head = text(texts++);
			head.y = head.baseY = y;
			head.text = JagString.of(heads[g] + (g == 0 && bankTab > 0 ? "<col=8f8573>  " + (q.isEmpty() ? "First slot, or one of the tab's items" : "") + (more ? "; type to find the rest" : "")
				: g == 0 && q.isEmpty() ? "<col=8f8573>  what you wear and carry; type to search every item" : ""));
			cells[faceSlot] = head;
			head.createdComponentId = faceSlot++;
			y += LABEL_H + 2;
			for (int k = 0; k < group.size(); k++) {
				int v = group.get(k), x = (k % cols) * PITCH_X, cy = y + (k / cols) * PITCH_Y;
				Component face = cell(used++);
				face.type = 5;
				face.objId = -1;
				face.spriteId = FACE_SLOT + TINT_STEP * tint;
				face.ops = null;
				face.properties = NONE;
				place(face, x, cy, SLOT_W, SLOT_H);
				cells[faceSlot] = face;
				face.createdComponentId = faceSlot++;
				Component c = cell(used++);
				c.type = 5;
				int index;
				String name;
				if (g == 0) {
					boolean firstSlot = v < 0; // a bank tab's First slot, its first item standing for it
					int obj = firstSlot ? -1 - v : v;
					index = firstSlot ? PICK_FIRST_SLOT : PICK_ITEM + obj;
					c.objId = obj;
					c.objCount = 1;
					c.objDrawText = false;
					c.spriteId = -1;
					place(c, x, cy, SLOT_W, SLOT_H);
					name = firstSlot ? "First slot" : AcademyOsrsUi.name(obj).toString();
				} else {
					index = (g == 1 ? PICK_SKILL : PICK_BOSS) + v;
					c.objId = -1;
					c.spriteId = g == 1 ? SKILL_SPRITES[v] : BOSS_SPRITE + v;
					place(c, x + 5, cy + 3, 26, 26);
					name = g == 1 ? SKILL_NAMES[v] : BOSSES[v];
				}
				AcademyOsrsUi.setOps(c, "Choose");
				c.optionBase = JagString.of("<col=ff9040>" + name);
				cells[index] = c;
				c.createdComponentId = index;
			}
			y += (group.size() + cols - 1) / cols * PITCH_Y + 4;
		}
		results.scrollMaxV = Math.max(y, results.height);
	}

	private static Component cell(int n) {
		while (pool.size() <= n) {
			Component c = new Component();
			c.if3 = true;
			c.outlineThickness = 1;
			c.shadowColor = 0x302020;
			pool.add(c);
		}
		Component c = pool.get(n);
		c.id = results.id;
		c.overlayer = results.id;
		c.hidden = false;
		return c;
	}

	private static Component text(int n) {
		while (textPool.size() <= n) {
			Component c = new Component();
			c.if3 = true;
			c.type = 4;
			c.font = Sprites.b12FullId;
			c.color = AcademyOsrsUi.ORANGE;
			c.valign = 1;
			c.shadowed = true;
			c.properties = NONE;
			textPool.add(c);
		}
		Component c = textPool.get(n);
		c.id = results.id;
		c.overlayer = results.id;
		place(c, 0, 0, results.width, LABEL_H);
		return c;
	}

	private static void place(Component c, int x, int y, int w, int h) {
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
	}

	/** What the player wears and carries, each item once, unnoted. */
	private static java.util.List<Integer> carried() {
		java.util.LinkedHashSet<Integer> ids = new java.util.LinkedHashSet<>();
		for (int inv : new int[] {94, 93}) {
			for (int s = 0; s < 28; s++) {
				int obj = Inv.getItemType(inv, s);
				if (obj >= 0) {
					ObjType t = ObjTypeList.get(obj);
					ids.add(t.certtemplate >= 0 && t.certlink >= 0 ? t.certlink : obj);
				}
			}
		}
		return new java.util.ArrayList<>(ids);
	}

	/** Every named item whose name holds q: names starting with it first, then by name; at most ITEM_LIMIT. */
	static java.util.List<Integer> search(String q) {
		names();
		java.util.List<Integer> first = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
		for (int k = 0; k < itemNameList.size(); k++) {
			String n = itemNameList.get(k);
			int at = n.indexOf(q);
			if (at == 0) {
				first.add(k);
			} else if (at > 0) {
				rest.add(k);
			}
		}
		java.util.Comparator<Integer> byName = java.util.Comparator.comparing(itemNameList::get);
		first.sort(byName);
		rest.sort(byName);
		first.addAll(rest);
		java.util.List<Integer> out = new java.util.ArrayList<>();
		for (int k = 0; k < first.size() && out.size() < ITEM_LIMIT; k++) {
			out.add(itemNames.get(first.get(k))[0]);
		}
		return out;
	}

	/** Every named item once (its first id; one per look), notes and lent copies left out: read the first time a search runs. */
	private static void names() {
		if (itemNames != null) {
			return;
		}
		itemNames = new java.util.ArrayList<>();
		itemNameList = new java.util.ArrayList<>();
		java.util.Set<String> seen = new java.util.HashSet<>(), looks = new java.util.HashSet<>();
		for (int id = 0; id < ObjTypeList.capacity; id++) {
			ObjType t = ObjTypeList.get(id);
			if (t == null || t.name == null || t.certtemplate >= 0 || t.lentTemplate >= 0) { // notes and lent copies
				continue;
			}
			String n = t.name.toString();
			// once by name, and once by look: items drawn the same (a jar's many contents, an item's variants) show once
			if (n.isEmpty() || n.equalsIgnoreCase("null") || !seen.add(n.toLowerCase()) || !looks.add(t.academyIconKey())) {
				continue;
			}
			itemNames.add(new int[] {id});
			itemNameList.add(n.toLowerCase());
		}
	}

	/** A component was drawn: the picker's field tells where the results' scrollbar goes. */
	static void drawn(Component c, int x, int y) {
		if (ui == null || c != field || picker.hidden) {
			return;
		}
		if (results.scrollMaxV > results.height) {
			int bx = x - field.x + results.x + results.width, by = y - field.y + results.y;
			AcademyScrollbar.render(results.scrollY, results.scrollMaxV, bx, by, results.height);
		}
	}

	/** The grid's items at the script's places (baseX) drawn closer together, so its columns fit width less shift. */
	private static void squeeze(Component grid, int width, int shift) {
		if (grid.createdComponents == null) {
			return;
		}
		for (Component c : grid.createdComponents) {
			if (c != null) {
				c.x = squeezed(c.baseX, width, shift);
			}
		}
	}

	/** Where a column the script puts at [x] is drawn this frame (AcademyBankPattern). */
	static int column(int x) {
		return squeezed(x, gridW, gridShift);
	}

	static int squeezed(int x, int width, int shift) {
		return shift == 0 ? x : x * (width - shift - 44) / (width - 44);
	}

	// ---- faces made from the bank's own sprites and OSRS's pieces ----

	private static int facesLen;

	/** The faces, the side tabs' [len] long: painted again when a taller or shorter window changes it. */
	private static void faces(int len) {
		if (len != facesLen) {
			facesLen = len;
			Component.sprites.remove(FACE_IN);
			for (int t = 0; t < BACKINGS.length; t++) {
				Component.sprites.remove(FACE_IN_SEL + TINT_STEP * t);
			}
		}
		for (int t = 0; t < BACKINGS.length; t++) {
			int fill = BACKINGS[t];
			AcademyOsrsUi.face(FACE_OUT_SEL + TINT_STEP * t, OUT_DEPTH + INNER_X - FRAME_X, OUT_LEN, s -> blitSide(s, tab(TOP_TAB_SELECTED, OUT_LEN, OUT_DEPTH, INNER_X - FRAME_X, fill)));
			AcademyOsrsUi.face(FACE_IN_SEL + TINT_STEP * t, IN_DEPTH, len, s -> blitSide(s, tab(TOP_TAB_SELECTED, len, IN_DEPTH, 0, fill)));
			AcademyOsrsUi.face(FACE_SLOT + TINT_STEP * t, SLOT_W, SLOT_H, s -> slotFace(s, fill));
		}
		AcademyOsrsUi.face(FACE_SHORT, SLOT_W, SLOT_H, s -> slotFace(s, SHORT_FILL));
		AcademyOsrsUi.face(FACE_PARTIAL, SLOT_W, SLOT_H, s -> slotFace(s, PARTIAL_FILL));
		AcademyOsrsUi.face(FACE_WORN_PARTIAL, 36, 36, s -> orange(s, AcademyOsrsUi.piece(FACE)));
		AcademyOsrsUi.face(FACE_OUT, OUT_DEPTH, OUT_LEN, s -> blitSide(s, tab(TOP_TAB, OUT_LEN, OUT_DEPTH, 0, -1)));
		AcademyOsrsUi.face(FACE_IN, IN_DEPTH, len, s -> blitSide(s, tab(TOP_TAB, len, IN_DEPTH, 0, -1)));
		AcademyOsrsUi.face(FACE_FIELD, RIGHT_X + AcademyBank.WIDE - INNER_X - 16 - CANCEL_W - 8, SEARCH_H, AcademyBankPresets::field); // resizable: the wider window
		AcademyOsrsUi.face(FACE_FIELD_FIXED, RIGHT_X - INNER_X - IN_DEPTH - 16 - CANCEL_W - 8, SEARCH_H, AcademyBankPresets::field);
		AcademyOsrsUi.face(FACE_BUTTON, WORN_W, BUTTON_H, s -> AcademyOsrsUi.nine(s, new int[] {1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149}, 0));
		AcademyOsrsUi.face(FACE_CANCEL, CANCEL_W, BUTTON_H, s -> AcademyOsrsUi.nine(s, new int[] {1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149}, 0));
	}

	/** OSRS's stone face [face] turned orange, as a slot with too few of its item: each pixel's light on PARTIAL_FILL's hue. */
	private static void orange(SoftwareSprite s, SoftwareSprite face) {
		for (int i = 0; i < s.pixels.length && i < face.pixels.length; i++) {
			int p = face.pixels[i];
			if (p == 0) {
				continue;
			}
			double light = ((p >> 16 & 0xFF) + (p >> 8 & 0xFF) + (p & 0xFF)) / 3.0 / 0x4a; // the face's stone is about 4a4a4a
			int v = shade(PARTIAL_FILL, light);
			s.pixels[i] = v == 0 ? 1 : v;
		}
	}

	private static void field(SoftwareSprite s) {
		AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(1124), 4, s.width - 4, 0);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(1123), 0, 0);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(1125), s.width - 4, 0);
	}

	/**
	 * A slot: the preview's backing a shade darker inside a 1 px line, dark on its top and left and the backing's own
	 * light on its bottom and right, as OSRS's inset item slots.
	 */
	private static void slotFace(SoftwareSprite s, int fill) {
		int inner = shade(fill, 0.8), dark = shade(fill, 0.55), light = shade(fill, 1.35);
		for (int y = 0; y < s.height; y++) {
			for (int x = 0; x < s.width; x++) {
				int v = inner;
				if (x == 0 || y == 0) {
					v = dark;
				} else if (x == s.width - 1 || y == s.height - 1) {
					v = light;
				}
				s.pixels[y * s.width + x] = v == 0 ? 1 : v;
			}
		}
	}

	static int shade(int rgb, double f) {
		int r = Math.min(255, (int) ((rgb >> 16 & 0xFF) * f)), g = Math.min(255, (int) ((rgb >> 8 & 0xFF) * f)), b = Math.min(255, (int) ((rgb & 0xFF) * f));
		return r << 16 | g << 8 | b;
	}

	private static void blitSide(SoftwareSprite s, int[] px) {
		System.arraycopy(px, 0, s.pixels, 0, px.length);
	}

	/**
	 * A top tab (cache sprite id) made a side tab: its 38 drawn rows (10 to 47), cut to len along the row (the left 10
	 * and right 12 columns kept whole, the middle's columns between them) and set to depth across (its top 10 rows and
	 * bottom 10 kept whole, the plain middle rows between them), or, shallower than its 38 rows, its top depth rows;
	 * then extend rows more of its last row (through the frame); turned a quarter left, so its top faces left and its
	 * bottom faces the window. Its fill (the bank's 3a342c) becomes fill, unless fill is -1. Returns depth + extend wide
	 * by len tall pixels.
	 */
	static int[] tab(int sprite, int len, int depth, int extend, int fill) {
		int[] canvas = canvas(sprite);
		int w = depth + extend;
		int[] out = new int[w * len];
		for (int a = 0; a < len; a++) { // along the tab: the source column
			int sx = a < 10 ? a : a >= len - 12 ? 48 - (len - a) : 10 + (a - 10) % Math.max(1, 48 - 22);
			for (int d = 0; d < w; d++) { // across: the source row
				int sy = depth < 38 ? 10 + Math.min(d, depth - 1) : d < 10 ? 10 + d : d >= depth - 10 ? 47 - (depth - 1 - d) : 20 + (d - 10) % 18;
				int v = canvas[sy * 48 + sx];
				if (fill >= 0 && v == CONTENT) {
					v = fill;
				}
				out[(len - 1 - a) * w + d] = v; // a quarter left: the tab's top (row 0) at the left, its left end at the bottom
			}
		}
		return out;
	}

	/** A cache sprite on its full 48 x 48 canvas (its offsets applied), 0 where transparent. */
	static int[] canvas(int sprite) {
		SoftwareSprite s = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, sprite);
		int[] out = new int[48 * 48];
		if (s == null) {
			throw new NullPointerException("sprite " + sprite); // face() leaves the face for a later frame
		}
		for (int y = 0; y < s.height; y++) {
			for (int x = 0; x < s.width; x++) {
				int tx = x + s.xOffset, ty = y + s.yOffset;
				if (tx < 48 && ty < 48) {
					out[ty * 48 + tx] = s.pixels[y * s.width + x];
				}
			}
		}
		return out;
	}

	private AcademyBankPresets() {
	}
}
