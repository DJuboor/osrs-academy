package rt4;

/**
 * academy: the bank (interface 762) with OSRS's button bar. When 762 loads, the client adds the buttons 530 lacks as
 * components of its own: the quantity buttons (1, 5, 10, X, All), placeholders, deposit inventory and deposit worn
 * items. Their ops reach the server as ordinary button clicks on 762 (component ids BUTTON_QTY_1 and up), which the
 * world handles. 530's own buttons (rearrange, withdraw as, beast of burden, search) move to OSRS's places and take
 * OSRS's faces. Selected states come from varps the world keeps: 115 note mode, 304 insert mode, VARP_QTY the
 * quantity mode, VARP_PLACEHOLDERS whether withdrawing all leaves a placeholder.
 *
 * The quantity mode also sets the left click of bank items (Withdraw-N) and of the inventory beside the bank
 * (Deposit-N); see swapQuantity.
 *
 * Resizable mode draws the window WIDE px wider than 530's (a player's proposal,
 * option C): no column left of the grid, the grid ten columns 52 apart, the bar fifteen buttons with Sort beside Search
 * and the potion storage last (AcademyBankWorn, AcademyPotionStore). Fixed mode has 25 px to spare, so its window keeps 530's
 * width and takes the proposal's option B: quantity buttons 30 px, the top tabs 44 apart, the potion storage on the
 * tab row (Layout).
 */
public final class AcademyBank {
	public static final int BANK = 762, SIDE = 763;
	private static final int ROOT = 61; // the bank's root layer
	private static final int GRID = 73, BANK_INV = 95, BACKPACK_INV = 93;
	private static final int SEARCH_GRID = 102, GRID_SCROLLBAR = 95, GRID_HEIGHT = 197 - AcademyBank.LIFT; // 530's grid was 205 tall, against the bar
	private static final int VARP_LAST_X = 1249; // the item grid (its items are created components), the bank's inventory
	private static final int ARRANGE = 14, NOTE = 16, BOB = 18, SEARCH = 20; // 530's buttons, each face then icon
	// components the client adds; the world knows these ids (BankInterface)
	public static final int BUTTON_QTY_1 = 103, BUTTON_PLACEHOLDERS = 108, BUTTON_DEPOSIT_INV = 109, BUTTON_DEPOSIT_WORN = 110;
	static final int RULE = BUTTON_QTY_1 + 16; // the rule over the bar, among the components added here
	public static final int VARP_QTY = 3400, VARP_PLACEHOLDERS = 3401, VARP_BAR = 3402; // 3402: the world handles the bar
	private static final int VARP_NEW_TAB = 3403; // the tab new items go to (1-8), 0 none
	private static final int TAB_ALL = 41, TAB_LAST = 25, TAB_SIZES = 4885; // varbits 4885..4892: the items in tabs 1-8
	private static final String NEW_ITEMS_HERE = "New items here", CHANGE_ICON = "Change icon";
	// a tab's chosen icon (the server's BankTabIcons): tab t's item + 1, 0 for its first slot; drawn on 762's icon of tab t (TAB_ALL + 1 - 2t)
	static final int VARP_TAB_ICON = 3502, TABS = 8;
	private static final int[] tabIconShown = new int[TABS + 1];
	private static int newTabX, newTabY, newTabDrawn = -1000;
	private static int bankDrawn = -1000; // AcademyOsrsUi.frame() when the bank was drawn (drawn frames, not client.loop's logic loops)
	private static boolean tabsMove; // the world moves tabs (it sent VARP_NEW_TAB)
	private static int[] baseTabEvents;
	private static final int VARP_NOTE = 115, VARP_INSERT = 304;
	// OSRS sprites (sprites/osrs/<id>.png): button face, selected face, the toggles' icons, the bar's icons
	private static final int FACE = 170, FACE_SELECTED = 179, INSERT = 2820, NOTED = 2822;
	private static final int SEARCH_ICON = 1043, DEPOSIT_INV = 1041, DEPOSIT_WORN = 1042, LOCK = 1342;
	static final int BAR_Y = 287; // 530's button row
	// the bar as OSRS's bottom row: its whole 36 px faces with their icons at their own size, in the band of the window's
	// background under 530's shading behind the grid, made LIFT rows taller (the shading's bottom, the line over the band,
	// the rule and the grid's bottom LIFT higher; the window keeps 530's size), so each face has two rows clear above and below
	static final int LIFT = 11, BAND_TOP = BAR_Y + 2 - LIFT, BAND_BOTTOM = BAR_Y + 32, FACE_W = 36, FACE_H = 36, BAR_TOP = BAND_TOP + 3;
	static final int RULE_Y = BAR_Y - 4 - LIFT; // the rule between the items and the bar
	private static final int LINE = 12; // 530's line over the band (sprite 1074): LIFT higher
	private static final int[] SHADES = {2, 3}; // 530's shading behind the grid, whose bottom is the band's top: LIFT shorter
	private static final int OWN_ICON = 35; // 530's own beast of burden icon, at its own size
	private static final int FACE_SMALL = 31812, FACE_SMALL_SELECTED = 31813;
	/** A button on the tab row (Show worn items, fixed mode's potion storage): OSRS's face cut to 35 px, a row clear of
	 *  the row's top and of the line under it (36 px met the line). */
	static final int TAB_ROW_BUTTON = 35;
	private static final int FACE_TAB_ROW = 31814, FACE_TAB_ROW_SELECTED = 31815;
	// OSRS's x for each button (interface 12, +2 for 762's window being 2 px right of OSRS's)
	private static final int X_ARRANGE = 21, X_NOTE = 58, X_QTY = 101, QTY_STEP = 37, X_SEARCH = 292, X_PLACEHOLDERS = 342;
	private static final int X_BOB = 385, X_DEPOSIT_INV = 422, X_DEPOSIT_WORN = 459;
	private static final int[] LINES = {97, 288, 381}; // the bar's separators
	/** Resizable mode: the window this much wider than 530's 488 (a player's proposal, option C). */
	static final int WIDE = 74;
	// fixed mode's slimmer quantity buttons: 30 px places, OSRS's faces cut to NARROW_FACE x FACE_H (made here)
	private static final int FACE_NARROW = 31802, FACE_NARROW_SELECTED = 31803, NARROW = 30, NARROW_FACE = 30;

	/**
	 * Where the bar's buttons, the potion storage and Show worn items go, and how far apart the top tabs are. Resizable
	 * mode (wide): the window 74 px wider, fifteen buttons in the bar at OSRS's 36 px, Sort beside Search and the potion
	 * storage last; fixed mode has 25 px to spare, so its window keeps 530's width and its buttons and tabs are slimmer:
	 * quantity buttons 30 px, tabs 44 apart, the potion storage on the tab row left of Show worn items.
	 */
	static final class Layout {
		final int wide, qtyW, qtyFace, search, sort, placeholders, bob, depositInv, depositWorn, potionsX, potionsY, worn, tabStep;
		final int[] qty = new int[5], lines; // QTY.length (initialised after this class's instances)

		Layout(boolean wide) {
			this.wide = wide ? WIDE : 0;
			qtyW = wide ? 36 : NARROW;
			qtyFace = wide ? FACE_W : NARROW_FACE;
			for (int i = 0; i < qty.length; i++) {
				qty[i] = X_QTY + i * (wide ? QTY_STEP : NARROW + 1);
			}
			search = wide ? X_SEARCH : 262;
			sort = search + 37;
			// the wide bar's right group 4 px left of a whole step, so its last face ends where Show worn items does, inside
			// the frame (a whole step put the potion storage's right edge under the border)
			placeholders = wide ? 375 : X_PLACEHOLDERS;
			bob = X_BOB + (wide ? 33 : 0);
			depositInv = X_DEPOSIT_INV + (wide ? 33 : 0);
			depositWorn = X_DEPOSIT_WORN + (wide ? 33 : 0);
			potionsX = wide ? depositWorn + 37 : 418;
			potionsY = wide ? BAR_Y : 43;
			worn = 455 + this.wide;
			tabStep = wide ? 48 : 44;
			lines = wide ? new int[] {LINES[0], LINES[1], 414} : new int[] {LINES[0], 258, LINES[2]};
		}
	}

	private static final Layout WIDE_LAYOUT = new Layout(true), NARROW_LAYOUT = new Layout(false);

	static Layout layout(boolean wide) {
		return wide ? WIDE_LAYOUT : NARROW_LAYOUT;
	}

	/** This frame's layout: the wide one in resizable mode with the world's bar. */
	static Layout layout() {
		return layout(wide > 0);
	}

	/** How much wider than 530's the bank is drawn this frame. */
	static int wide;
	private static final String[] QTY = {"1", "5", "10", "X", "All"};
	private static final int TEXT = 0xff981f; // OSRS's orange button text
	private static int first = -1; // the index of the first added component
	/** All Settings: Shift-click in the bank moves one, or eats and wears; the OSRS buttons where the world has them. */
	public static boolean shiftOne = true, barEnabled = true;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != BANK || System.getProperty("academy.nobank") != null) { // BISECT
			return;
		}
		Component[] old = InterfaceList.components[BANK];
		if (old == null || old.length <= ROOT || old[ROOT] == null || old.length != BUTTON_QTY_1) {
			return; // not the 762 this was laid out against
		}
		int font = old[97] != null ? old[97].font : -1; // the tab count's small font
		// the tabs' own permissions, for a world that doesn't move tabs (see tabs())
		baseTabEvents = new int[TAB_ALL + 1];
		for (int tab = TAB_LAST; tab <= TAB_ALL; tab += 2) {
			if (old[tab] != null) {
				baseTabEvents[tab] = InterfaceList.getServerActiveProperties(old[tab]).events;
			}
		}
		for (Component c : old) { // the headings between tabs under View all
			if (c != null && c.text != null && c.text.toString().matches("Tab [2-9]")) {
				c.text = counted(c.text, c.text.toString().charAt(4) - '0' - 1);
			}
		}
		java.util.List<Component> add = new java.util.ArrayList<>();
		for (int i = 0; i < QTY.length; i++) {
			add.add(tip(button(X_QTY + i * QTY_STEP, "Default quantity: " + QTY[i]), QTY_TIPS[i]));
		}
		Component custom = add.get(3);
		custom.ops = new JagString[] {JagString.of("Default quantity: X"), JagString.of("Set custom quantity")};
		custom.properties = new ServerActiveProperties(1 << 1 | 1 << 2, -1);
		Component placeholders = tip(button(X_PLACEHOLDERS, "Toggle placeholders"), "Leave a placeholder for an item you withdraw all of");
		placeholders.ops = new JagString[] {JagString.of("Toggle placeholders"), JagString.of("Release all placeholders")};
		placeholders.properties = new ServerActiveProperties(1 << 1 | 1 << 2, -1);
		add.add(placeholders);
		add.add(tip(button(X_DEPOSIT_INV, "Deposit inventory"), "Deposit your inventory into your bank"));
		add.add(tip(button(X_DEPOSIT_WORN, "Deposit worn items"), "Deposit your worn items into your bank"));
		for (int i = 0; i < QTY.length; i++) {
			Component t = component(4, X_QTY + i * QTY_STEP + (36 - FACE_W) / 2, BAR_TOP, FACE_W, FACE_H);
			t.text = JagString.of(QTY[i]);
			t.font = font;
			t.color = TEXT;
			t.halign = 1;
			t.valign = 1;
			t.shadowed = true;
			add.add(t);
		}
		add.add(icon(X_PLACEHOLDERS, LOCK));
		add.add(icon(X_DEPOSIT_INV, DEPOSIT_INV));
		add.add(icon(X_DEPOSIT_WORN, DEPOSIT_WORN));
		Component rule = component(3, 19, RULE_Y, 474, 1); // between the items and the bar
		rule.color = 0x2e2b23;
		rule.filled = true;
		add.add(rule);
		for (int x : LINES) {
			Component line = component(3, x, BAR_TOP + 2, 1, FACE_H - 4);
			line.color = 0x2e2b23; // OSRS's separator
			line.filled = true;
			add.add(line);
		}
		Component[] all = java.util.Arrays.copyOf(old, old.length + add.size());
		for (int i = 0; i < add.size(); i++) {
			Component c = add.get(i);
			c.id = (BANK << 16) | (old.length + i);
			all[old.length + i] = c;
		}
		InterfaceList.components[BANK] = all;
		first = old.length;
		// each component's place and height as decoded (before any frame lays it out), for the bank's added height
		origY = new int[all.length];
		origH = new int[all.length];
		origX = new int[all.length];
		origW = new int[all.length];
		for (int i = 0; i < all.length; i++) {
			if (all[i] != null) {
				origY[i] = all[i].baseY;
				origH[i] = all[i].baseHeight;
				origX[i] = all[i].baseX;
				origW[i] = all[i].baseWidth;
			}
		}
		narrowTabs.clear();
	}

	private static Component component(int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.overlayer = (BANK << 16) | ROOT;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		return c;
	}

	private static Component button(int x, String op) {
		Component c = component(5, x + (36 - FACE_W) / 2, BAR_TOP, FACE_W, FACE_H);
		c.spriteId = FACE_SMALL;
		c.ops = new JagString[] {JagString.of(op)};
		c.properties = new ServerActiveProperties(1 << 1, -1); // op 1 enabled
		return c;
	}

	// 530's bank tooltip: a button's hover runs script 38 with the button (EVENT_COMPONENT), the layer TIP and its text,
	// which fills TIP with the yellow box; leaving runs 1501, which empties it. TIP stands at 530's one place above the
	// middle of its bar, and draws under every button added after it, so it goes into a layer of its own drawn last,
	// moved each frame to put the box over the button it is for (placeTip).
	static final int TIP = 101;
	private static final int EVENT_COMPONENT = Integer.MIN_VALUE + 3, TIP_SCRIPT = 38, UNTIP_SCRIPT = 1501, TIP_DELAY = 25, TIP_WIDTH = 150;
	private static final String[] QTY_TIPS = {"Withdraw and deposit one at a time", "Withdraw and deposit five at a time",
		"Withdraw and deposit ten at a time", "Withdraw and deposit the amount you choose", "Withdraw and deposit all"};
	private static Component tipLayer;

	/** Gives [c] the tooltip [text], as 530's own bank buttons have theirs. */
	static Component tip(Component c, String text) {
		c.onMouseRepeat = new Object[] {TIP_SCRIPT, EVENT_COMPONENT, BANK << 16 | TIP, JagString.of(text), TIP_DELAY, TIP_WIDTH};
		c.onMouseLeave = new Object[] {UNTIP_SCRIPT, EVENT_COMPONENT, BANK << 16 | TIP};
		c.hasEventHandlers = true;
		return c;
	}

	/** The tooltip's own layer, the bank's last component (AcademyBankWorn.loaded adds it after everything else). */
	static void tipLayer(AcademyOsrsUi u, Component root) {
		tipLayer = u.layer(root, 0, 0, 2000, 2000); // as big as any bank: the box is clipped by the bank's root alone
		u.all[TIP].overlayer = tipLayer.id;
	}

	/**
	 * Each frame: the tooltip's box centred over the hovered button that shows it, or under it where there is no room
	 * above (Show worn items on the tab row), kept inside the window.
	 */
	static void placeTip(Component[] all) {
		if (tipLayer == null || all[TIP] == null) {
			return;
		}
		tipLayer.hidden = AcademyBankSetup.shown(); // a button it covered under the mouse is not told that the mouse leaves
		Component tip = all[TIP], box = tip.createdComponents == null || tip.createdComponents.length == 0 ? null : tip.createdComponents[0];
		Component over = null;
		for (Component c : all) {
			if (c != null && c.mouseOver && c.onMouseRepeat != null && c.onMouseRepeat.length > 2
				&& Integer.valueOf(BANK << 16 | TIP).equals(c.onMouseRepeat[2])) {
				over = c;
			}
		}
		if (box == null || over == null) {
			tipLayer.x = tipLayer.baseX = tipLayer.y = tipLayer.baseY = 0;
			return;
		}
		int[] at = tipAt(over.x, over.y, over.width, over.height, box.width, box.height, all[BACKGROUND].y + 2, 474 + wide);
		tipLayer.x = tipLayer.baseX = at[0] - tip.x - box.x;
		tipLayer.y = tipLayer.baseY = at[1] - tip.y - box.y;
	}

	/**
	 * Where a w x h box goes for a button at x, y, bw x bh: centred over it, else under it where [top] leaves no room
	 * above, and inside the frame: between the ends of the rule over the bar (19 and [inner] across).
	 */
	static int[] tipAt(int x, int y, int bw, int bh, int w, int h, int top, int inner) {
		int left = 19, right = 19 + inner - w;
		int tx = Math.max(left, Math.min(right, x + (bw - w) / 2));
		int ty = y - h - 2 >= top ? y - h - 2 : y + bh + 2;
		return new int[] {tx, ty};
	}

	private static Component icon(int x, int sprite) {
		int[] size = fit(29, 22);
		Component c = component(5, x + (36 - size[0]) / 2, BAR_TOP + (FACE_H - size[1]) / 2, size[0], size[1]); // centred on the face
		c.spriteId = SpriteLoader.OSRS_BASE + sprite;
		return c;
	}

	/** An icon [w] x [h] at its own size, or scaled, its shape kept, to fit inside a bar face's 3 px bevel: {width, height}. */
	static int[] fit(int w, int h) {
		int boxW = FACE_W - 6, boxH = FACE_H - 6;
		if (w <= boxW && h <= boxH) {
			return new int[] {w, h};
		}
		return w * boxH > h * boxW ? new int[] {boxW, Math.max(1, h * boxW / w)} : new int[] {Math.max(1, w * boxH / h), boxH};
	}

	// Alt-drag moves the bank by its title band (resizable mode); the offset holds for the session, as OSRS's does
	private static final int BACKGROUND = 0; // the window's background rectangle, drawn once at 17,25 of the root (the sprite at 1 is tiled)
	private static int rootX = -1, rootY = -1, offsetX, offsetY, lastX, lastY;
	private static boolean dragging;

	/** A component was drawn at x, y: the bank's background tells where the bank's root is on screen. */
	public static void drawn(Component c, int x, int y) {
		if (c.id == ((BANK << 16) | BACKGROUND)) {
			rootX = x - c.x;
			rootY = y - c.y;
			bankDrawn = AcademyOsrsUi.frame();
		}
		int marked = VarpDomain.varp[VARP_NEW_TAB];
		if (marked > 0 && c.id == ((BANK << 16) | (TAB_ALL - 2 * marked))) {
			newTabX = x + c.width / 2;
			newTabY = y + c.height - 4;
			newTabDrawn = AcademyOsrsUi.frame();
		}
	}

	/** The open bank's window on the game's frame, x, y, width and height; null while it is not shown. */
	static int[] window() {
		Component[] all = InterfaceList.components[BANK];
		if (all == null || AcademyOsrsUi.frame() - bankDrawn > 2) {
			return null;
		}
		Component b = all[BACKGROUND];
		return new int[] {rootX + b.x - 4, rootY + b.y - 5, b.width - 1, b.height + 1}; // its border stands around its background
	}

	/** Whether the bank's items have come and each icon in the grid can be drawn (an icon whose model is on its way is left out). */
	static boolean filled() {
		if (Inv.objectContainerCache.get(BANK_INV) == null) {
			return false;
		}
		boolean any = false;
		Component[] items = InterfaceList.components[BANK][GRID].createdComponents;
		for (Component c : items == null ? new Component[0] : items) {
			if (c != null && c.objId >= 0) {
				any = true;
				if (Inv.getObjectSprite(c.outlineThickness, c.objId, c.objDrawText, c.objCount, c.shadowColor) == null) {
					return false;
				}
			}
		}
		for (int slot = 0; !any && slot < 500; slot++) {
			if (Inv.getItemType(BANK_INV, slot) >= 0) {
				return false; // it holds something, and the grid is not laid out yet
			}
		}
		return true;
	}

	/** The world sent a varp: the "new" tab's mark (VARP_NEW_TAB) only comes from a world that moves tabs too. */
	public static void varpReceived(int id) {
		if (id == VARP_NEW_TAB) {
			tabsMove = true;
		}
	}

	/**
	 * With a world that moves tabs: the tabs drag onto each other and each offers "New items here" (View all, to turn it
	 * off), and a tab Change icon (the server's BankTabIcons: the preset tabs' picker, AcademyBankPresets). The bank's scripts
	 * rewrite a filled tab's ops ("View tab 2", "Collapse tab 2"), so ours go back on after, and its number is OSRS's: 1 for the
	 * first after View all, where 530's scripts say 2.
	 */
	private static void tabs(Component[] all) {
		if (!tabsMove || baseTabEvents == null) {
			return;
		}
		for (int tab = TAB_LAST; tab <= TAB_ALL; tab += 2) {
			Component c = all[tab];
			if (c == null || c.ops == null) {
				continue;
			}
			int place = tab == TAB_ALL ? 1 : 2, last = tab == TAB_ALL ? 4 : place + 1;
			if (c.ops.length <= last) {
				c.ops = java.util.Arrays.copyOf(c.ops, last + 1);
			}
			for (Object[] words : new Object[][] {c.ops, c.onMouseRepeat}) {
				for (int i = 0; tab != TAB_ALL && words != null && i < words.length; i++) {
					if (words[i] instanceof JagString) {
						words[i] = counted((JagString) words[i], (TAB_ALL - tab) / 2);
					}
				}
			}
			c.ops[place] = JagString.of(NEW_ITEMS_HERE);
			c.ops[last] = JagString.of(tab == TAB_ALL ? "Banked Herblore XP" : CHANGE_ICON);
			int events = baseTabEvents[tab] | 1 << 1 | 1 << 2 | (tab == TAB_ALL ? 1 << 5 : 1 << 3 | 1 << 4 | 1 << 18);
			if (c.properties == null || c.properties.events != events) {
				c.properties = new ServerActiveProperties(events, -1);
			}
		}
	}

	/** [words] with [tab] for the number they end with ("View tab 2"); others as they are. */
	static JagString counted(JagString words, int tab) {
		String s = words.toString();
		int end = s.length() - 1;
		return end < 1 || s.charAt(end) < '0' || s.charAt(end) > '9' || s.charAt(end - 1) != ' ' || s.charAt(end) == '0' + tab ? words : JagString.of(s.substring(0, end) + tab);
	}

	/**
	 * A tab's chosen icon over the one the bank's scripts drew from its first slot; back to the first slot's when it is
	 * chosen again. The scripts redraw a tab when the bank changes, so the choice goes back on every frame.
	 */
	private static void tabIcons(Component[] all) {
		int slot = 0;
		for (int t = 1; t <= TABS; t++) {
			int size = VarpDomain.getVarbit(TAB_SIZES + t - 1), v = VarpDomain.varp[VARP_TAB_ICON + t - 1];
			Component icon = all[TAB_ALL + 1 - 2 * t];
			int want = v > 0 ? v - 1 : tabIconShown[t] != 0 && size > 0 ? Inv.getItemType(BANK_INV, slot) : -1;
			slot += size;
			if (icon == null || want < 0 || size == 0) {
				tabIconShown[t] = 0;
				continue;
			}
			if (icon.objId != want) {
				setObj(icon, want);
			}
			tabIconShown[t] = v;
		}
	}

	/** Shows [obj] on [c] as the bank's scripts show a tab's first item (cs2 setItemNoNum). */
	static void setObj(Component c, int obj) {
		ObjType type = ObjTypeList.get(obj);
		c.objId = obj;
		c.objCount = 1;
		c.modelYOffset = type.zAngle2D;
		c.modelXOffset = type.xOffset2D;
		c.modelXAngle = type.xAngle2D;
		c.modelZOffset = type.yOffset2D;
		c.modelYAngle = type.yAngle2D;
		c.modelZoom = type.zoom2d;
		if (c.modelViewportWidth > 0) {
			c.modelZoom = c.modelZoom * 32 / c.modelViewportWidth;
		} else if (c.baseWidth > 0) {
			c.modelZoom = c.modelZoom * 32 / c.baseWidth;
		}
		c.objDrawText = false;
	}

	/** Over the frame: "New" on the tab new items go to, drawn this frame. */
	public static void drawNewTab() {
		if (newTabShown() && Fonts.p11Full != null) { // a GlFont in HD
			Fonts.p11Full.renderCenter(JagString.of("New"), newTabX, newTabY, 0xffff00, 0);
		}
	}

	static boolean newTabShown() {
		return newTabDrawn >= AcademyOsrsUi.frame() - 1 && VarpDomain.varp[VARP_NEW_TAB] > 0;
	}

	/**
	 * Before the frame's click reaches the interfaces: Alt pressed on the bank's title or bottom band starts a drag (see
	 * move), so it is no click on the button under it.
	 */
	public static void consumeDragClick() {
		if (Mouse.clickButton != 1 || !Keyboard.pressedKeys[Keyboard.KEY_ALT] || InterfaceList.topLevelInterface != RESIZABLE
				|| bankDrawn < AcademyOsrsUi.frame() - 1 || rootX < 0) {
			return;
		}
		int band = band(Mouse.clickX, Mouse.clickY);
		if (band != 0) {
			Mouse.clickButton = 0;
			armed = band;
		}
	}

	// the band an Alt press landed on, until move() takes it or the button is let go. Only a press on a band starts a
	// move or a resize: a held button that enters one (an item dragged up to a tab crosses the title band, whose lower
	// part the tab row shares) starts nothing
	static final int TITLE = 1, BOTTOM = 2;
	static int armed;

	/** The drag band at a canvas point: TITLE (short of help and close), BOTTOM (the bar's band), or 0. */
	static int band(int mx, int my) {
		if (mx >= rootX + 14 && mx < rootX + 450 + wide && my >= rootY + 18 && my < rootY + 50) {
			return TITLE;
		}
		return mx >= rootX + 14 && mx < rootX + 500 + wide && my >= rootY + 294 + grow && my < rootY + 334 + grow ? BOTTOM : 0;
	}

	// in resizable mode the bank sits in 746:6, the main window area; the drag moves that area while the bank is open, and
	// the seed vault's title drag (AcademySeedVault.drag) while the vault is
	private static final int RESIZABLE = 746, MODAL = 6;
	private static int layoutX = Integer.MIN_VALUE, layoutY, layoutH, layoutW, setX, setY, setH, setW;
	// Alt-drag on the bottom band makes the bank taller (OSRS's resizable bank): expanded is the height the player added
	// (kept in academy-settings.json), grow what this frame has room for (none in fixed mode or over a short window)
	public static int expanded;
	private static final int FRAME_RIGHT = 7; // the window's frame ends this far left of its area's right edge
	private static final int PHONE_TOP = 20, PHONE_BOTTOM = -6; // the window's frame starts 25 px into its area: on the phone 5 from the top
	private static int grow;
	private static boolean resizing;
	private static final int[] GROWS = {0, 1, 2, 3, 4, 6, 95}; // backgrounds, side edges, the grid's scrollbar: taller
	private static final int[] SHIFTS = {8, 9, 11, 12, 101}; // bottom edge and corners, the bar's band: lower
	// the wider window (WIDE): backgrounds, top and bottom edges, the rules and the root wider; the right edge and
	// corners, help, close and the grid's scrollbar right; the title and the search's line centred again
	private static final int[] WIDENS = {0, 1, 2, 7, 8, 12, 13, ROOT}, RIGHTS = {6, 10, 11, 22, 23, 95}, CENTRES = {24, 101};
	private static int[] origY, origH, origX, origW; // each component's place and size as 530 laid it out

	public static boolean open() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == BANK) {
				return true;
			}
		}
		return false;
	}

	private static void move() {
		Component[] top = InterfaceList.topLevelInterface == RESIZABLE ? InterfaceList.components[RESIZABLE] : null;
		Component area = top != null && top.length > MODAL ? top[MODAL] : null;
		if (area == null) {
			dragging = resizing = false;
			grow = 0; // fixed mode: the bank as 530 drew it
			return;
		}
		if (layoutX == Integer.MIN_VALUE || area.x != setX || area.y != setY || area.height != setH || area.width != setW) { // laid out again
			layoutX = area.x;
			layoutY = area.y;
			layoutH = area.height;
			layoutW = area.width;
		}
		if (!open()) {
			boolean vault = AcademySeedVault.open();
			if (vault) {
				AcademySeedVault.drag(layoutX, layoutY);
			}
			// the Questing windows are bigger than 530's 512 x 334 area: it grows about its centre to hold them, inside the canvas
			int[] q = AcademyQuesting.size();
			boolean finder = q == null && AcademyGroupFinder.size() != null;
			if (finder) q = AcademyGroupFinder.size(); // and the Group Finder (552 x 420; the phone's 552 x 495)
			int growW = q == null ? 0 : Math.max(0, Math.min(q[0], GameShell.canvasWidth) - layoutW);
			int growH = q == null ? 0 : Math.max(0, Math.min(q[1] + 8, GameShell.canvasHeight) - layoutH);
			area.x = setX = layoutX + (vault ? AcademySeedVault.offsetX : 0) - growW / 2; // other windows use the area where the layout put it
			area.y = setY = Math.max(0, layoutY + (vault ? AcademySeedVault.offsetY : 0) - growH / 2);
			area.height = setH = layoutH + (vault ? AcademySeedVault.size.h - AcademySeedVault.H : 0) + growH; // and holds the vault's resize
			area.width = setW = layoutW + (vault ? AcademySeedVault.size.w - AcademySeedVault.W : 0) + growW;
			// a grown area keeps left of the minimap cluster (746:7), which takes the clicks over it (a window's close button)
			int minimap = top.length > MODAL + 1 && top[MODAL + 1] != null ? top[MODAL + 1].x : GameShell.canvasWidth;
			if (finder && AcademyPhone.on) {
				minimap = Math.min(minimap, AcademyPhone.overlayBottomRight(GameShell.canvasWidth)); // the phone: left of the side tabs' grid
			}
			if (q != null && area.x + area.width > minimap) {
				area.x = setX = Math.max(0, minimap - area.width);
			}
			if (AcademyPhone.on && q == null) {
				area.x = setX = AcademyPhone.clearOfSide(area.x, area.width);
			}
			if (finder && !AcademyPhone.on) { // the Group Finder's title band drags it, as the seed vault's
				AcademyGroupFinder.drag(area.x + Math.max(0, (area.width - q[0]) / 2), area.y + Math.max(0, (area.height - q[1]) / 2));
				area.x = setX = area.x + AcademyGroupFinder.offsetX;
				area.y = setY = area.y + AcademyGroupFinder.offsetY;
			}
			dragging = resizing = false;
			return;
		}
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		int start = Mouse.pressedButton == 1 ? armed : 0; // the band this press began on (consumeDragClick)
		armed = 0;
		if (resizing) {
			if (Mouse.pressedButton == 0) {
				resizing = false;
				AcademySettings.save(); // the bank opens this tall from now on
			} else {
				expanded += my - lastY;
				lastY = my;
			}
		} else if (!dragging && start == BOTTOM) {
			resizing = true;
			lastY = my;
		}
		if (dragging) {
			if (Mouse.pressedButton == 0) {
				dragging = false;
			} else {
				offsetX += mx - lastX;
				offsetY += my - lastY;
				lastX = mx;
				lastY = my;
			}
		} else if (start == TITLE) {
			dragging = true;
			lastX = mx;
			lastY = my;
		}
		// the title band stays on the canvas
		offsetX = Math.max(-layoutX - 400, Math.min(GameShell.canvasWidth - layoutX - 120, offsetX));
		offsetY = Math.max(-layoutY - 18, Math.min(GameShell.canvasHeight - layoutY - 60, offsetY));
		int out = AcademyBankPresets.outside(); // the preset tabs outside the window, on its left: the window moves right as much
		offsetX = Math.max(offsetX, out + wide / 2 - layoutX); // the window placed so they stay on the canvas
		area.x = setX = layoutX + offsetX - out - wide / 2; // the wider window centred where 530's was: clear of the side panel
		area.width = setW = layoutW + out + wide; // the wider window (option C)
		area.y = setY = layoutY + offsetY;
		// down to the canvas's bottom, or to the chat box's top when the bank is over it (the chat draws on top)
		int bottom = GameShell.canvasHeight - 4;
		Component chat = top.length > 70 ? top[70] : null;
		if (AcademyPhone.on) {
			// the phone: no drag moves or sizes it; the window is the screen's whole height (the chat is put away while
			// a window is open: AcademyPhone), its frame's top at the screen's, its right edge left of the backpack
			area.x = setX = AcademyPhone.clearOfSide(area.x - offsetX, area.width - FRAME_RIGHT);
			area.y = setY = layoutY - PHONE_TOP;
			grow = Math.max(0, bottom + PHONE_BOTTOM - area.y - layoutH);
			area.height = setH = layoutH + grow;
			dragging = resizing = false;
			return;
		}
		if (chat != null && !chat.hidden && area.x < chat.x + chat.width) {
			bottom = Math.min(bottom, chat.y - 2);
		}
		grow = Math.max(0, Math.min(bottom - area.y - layoutH, expanded)); // a frame short of room doesn't shrink what was set
		if (resizing) {
			expanded = grow; // dragging past the edge adds nothing to undo
		}
		if (AcademyBankPresets.previewing()) {
			grow = 0; // a preset's preview fills 530's window: no taller (expanded stays for the bank)
		}
		area.height = setH = layoutH + grow;
	}

	private static final int VARC_SEARCH = 190; // 1: the Search button searches
	private static int searchedFrames;

	/**
	 * 530 turns Search off (varc 190 to 0: the button loses its op) at the click that opens its prompt, and only the
	 * world turns it on again, at a tab or an item: once a search was entered the button did nothing until one of those
	 * was clicked. With the prompt gone for ten frames, a search entered or left, it searches again.
	 */
	static void searchAgain() {
		Component[] all = InterfaceList.components[BANK];
		// An empty or cancelled prompt can leave 530's message over a populated grid.
		// Do not clear a real filtered search, even one matching no items.
		if (all != null && all.length > NO_SEARCH && all[NO_SEARCH] != null
				&& !all[NO_SEARCH].hidden && open() && !AcademyChat.promptOpen()) {
			all[NO_SEARCH].hidden = true;
			InterfaceList.redraw(all[NO_SEARCH]);
			VarcDomain.varcs[VARC_SEARCHING] = 0;
			if (plainTitle != null && all[TITLE_TEXT] != null) {
				all[TITLE_TEXT].text = plainTitle;
				InterfaceList.redraw(all[TITLE_TEXT]);
			}
		}
		if (VarcDomain.varcs[VARC_SEARCHING] == 0 && all != null && all.length > TITLE_TEXT && all[TITLE_TEXT] != null) {
			plainTitle = all[TITLE_TEXT].text;
		}
		if (!open() || VarcDomain.varcs[VARC_SEARCH] != 0 || AcademyChat.promptOpen()) {
			searchedFrames = 0;
		} else if (++searchedFrames == 10) {
			DelayedStateChange.updateVarC(VARC_SEARCH, 1);
		}
	}

	/**
	 * The search whose results stand in the grid, read off its title ("... (search: 'sha')"), or null. 530's layout script
	 * keeps a search through a change of the bank only while the tab viewed is 0, which the world never sends, and takes its
	 * text from the last prompt, which Withdraw-X's amount writes over: it is answered from here (ScriptRunner).
	 */
	static String searched() {
		Component[] all = InterfaceList.components[BANK];
		if (VarcDomain.varcs[VARC_SEARCHING] != 1 || all == null || all.length <= TITLE_TEXT || all[TITLE_TEXT] == null || all[TITLE_TEXT].text == null) {
			return null;
		}
		return searchedIn(all[TITLE_TEXT].text.toString());
	}

	static String searchedIn(String title) {
		int from = title.indexOf(SEARCHED);
		return from < 0 || !title.endsWith("')") ? null : title.substring(from + SEARCHED.length(), title.length() - 2);
	}

	private static final String SEARCHED = "(search: '";
	static final int LAYOUT_SCRIPT = 1452, VARBIT_TAB = 4893, VARCSTR_TYPED = 22;

	private static final int VARC_SEARCHING = 188; // 1: a search is on (its prompt, then its results)
	private static final int TITLE_TEXT = 24;
	private static JagString plainTitle; // the bank's title as it reads with no search on

	/**
	 * A click on Search with a search's results showing: 530's button is a switch, so that click only ended the search
	 * (its title gone, its results left standing) and the prompt took a second click. The search is ended here
	 * first, so the one click asks for the next.
	 */
	static void doAction(int i) {
		if (MiniMenu.intArgs2[i] == (BANK << 16 | SEARCH) && VarcDomain.varcs[VARC_SEARCHING] == 1 && !AcademyChat.promptOpen()) {
			VarcDomain.varcs[VARC_SEARCHING] = 0;
			// the title is the ended search's ("(search: 'sha')") until 530's script ends it, which this click skips
			Component title = InterfaceList.getComponent(BANK << 16 | TITLE_TEXT);
			if (title != null && plainTitle != null) {
				title.text = plainTitle;
				InterfaceList.redraw(title);
			}
		}
	}

	private static int emptyFrames;
	private static final int NO_MATCHES = 99, NO_SEARCH = 100; // the search's messages

	/**
	 * The grid sometimes opens empty (an upstream race: its script lays it out from the state before the items came,
	 * and nothing runs it again until a tab changes). Open, holding items, no search message, and every cell hidden for
	 * 15 frames: its own scripts run again, as a tab click makes them.
	 */
	private static void redrawIfEmpty(Component[] all) {
		Component grid = all[GRID];
		if (grid == null || grid.createdComponents == null || !open() || Inv.getItemType(BANK_INV, 0) < 0
				|| all[NO_MATCHES] != null && !all[NO_MATCHES].hidden || all[NO_SEARCH] != null && !all[NO_SEARCH].hidden) {
			emptyFrames = 0;
			return;
		}
		for (Component c : grid.createdComponents) {
			if (c != null && !c.hidden) {
				emptyFrames = 0;
				return;
			}
		}
		emptyFrames++;
		Object[] script = emptyFrames == 15 ? grid.onInvTransmit : emptyFrames == 45 ? grid.onVarpTransmit : null;
		if (script != null) {
			HookRequest request = new HookRequest();
			request.source = grid;
			request.arguments = script;
			InterfaceList.lowPriorityRequests.addTail(request);
			System.out.println("academy bank: the grid was empty; its script runs again");
		}
	}

	private static final int VARC_GRID_DUE = 193; // 530's grid script (1451) skips an update within 10 loops of the one before
	static int laidTab = -1; // the tab (VARBIT_TAB) the grid's script last laid out; -1 before it ran
	private static int staleRunAt = -1; // Inv.updatedInventoriesWriterIndex when the grid's script last ran again for stale cells

	/**
	 * The grid's own script (1451) debounces: an update to the bank within 10 client loops of the one it laid out is
	 * dropped, so after Deposit inventory or a preset (several updates in a burst) the cells keep the first update's
	 * items and counts until a tab changes; a tab chosen within them is dropped as well, and the click seems lost. Once the
	 * debounce is over, a grid showing another tab than the one chosen, or other or less than container 95, has its script
	 * run again, for the items once for each state of the inventories.
	 */
	static void refreshIfStale(Component grid) {
		if (grid == null || grid.onInvTransmit == null || client.loop <= VarcDomain.varcs[VARC_GRID_DUE]) {
			return;
		}
		boolean otherTab = laidTab >= 0 && laidTab != VarpDomain.getVarbit(VARBIT_TAB);
		if (!otherTab && (staleRunAt == Inv.updatedInventoriesWriterIndex || !stale(grid) && !cutShort(grid))) {
			return;
		}
		staleRunAt = Inv.updatedInventoriesWriterIndex;
		HookRequest request = new HookRequest();
		request.source = grid;
		request.arguments = grid.onInvTransmit;
		InterfaceList.lowPriorityRequests.addTail(request);
	}

	/** The tab the grid's script (1452) is to lay out: the one chosen, or while a search's results show 0, for a search stands through a change of the bank. */
	static int layoutTab() {
		laidTab = VarpDomain.getVarbit(VARBIT_TAB);
		return searched() != null ? 0 : laidTab;
	}

	private static int relaidAt = -1; // the scrollbar's height the grid's script was last run again for

	/**
	 * The grid's script lays the scrollbar's pieces (95's created components: track, thumb, arrows) out for the height the
	 * bar has when it runs. A bank made taller or shorter after that kept the old bar: the down arrow and the track's end
	 * part-way up, the thumb sized for the old window. When the pieces do not fit
	 * the bar, the grid's script runs again, once its debounce is over and once for a height.
	 */
	static void relayScrollbar(Component grid, Component bar) {
		if (!scrollbarStale(bar)) {
			relaidAt = -1; // it fits: the next change of height is laid out again, a return to this one too
			return;
		}
		if (grid == null || grid.onInvTransmit == null || relaidAt == bar.height || client.loop <= VarcDomain.varcs[VARC_GRID_DUE]) {
			return;
		}
		relaidAt = bar.height;
		HookRequest request = new HookRequest();
		request.source = grid;
		request.arguments = grid.onInvTransmit;
		InterfaceList.lowPriorityRequests.addTail(request);
	}

	private static final int BAR_DOWN = 5; // the scrollbar's down arrow among its created components

	/** Whether the scrollbar's down arrow ends elsewhere than the bar does. */
	static boolean scrollbarStale(Component bar) {
		Component[] parts = bar == null ? null : bar.createdComponents;
		return parts != null && parts.length > BAR_DOWN && parts[BAR_DOWN] != null && parts[BAR_DOWN].y + parts[BAR_DOWN].height != bar.height;
	}

	/** Whether a shown cell holds other than its slot of container 95 (the script sets each from its slot, 1453). */
	private static boolean stale(Component grid) {
		if (grid.createdComponents == null) {
			return false;
		}
		for (Component c : grid.createdComponents) {
			if (c == null || c.hidden || c.createdComponentId < 0) {
				continue;
			}
			int type = Inv.getItemType(BANK_INV, c.createdComponentId);
			if (c.objId != type || type >= 0 && c.objCount != scriptCount(BANK_INV, c.createdComponentId)) {
				return true;
			}
		}
		return false;
	}

	/** Whether an item is left out under View all: the script (1456) stops at a slot that was empty between two updates. */
	private static boolean cutShort(Component grid) {
		for (Component c : grid.createdComponents == null ? new Component[0] : grid.createdComponents) {
			if (c != null && c.hidden && c.createdComponentId >= 0 && Inv.getItemType(BANK_INV, c.createdComponentId) >= 0) {
				return VarcDomain.varcs[VARC_SEARCHING] != 1 && VarpDomain.getVarbit(VARBIT_TAB) == 1;
			}
		}
		return false;
	}

	/** The extra height on the bank's own components: what grows taller, what moves down with the bottom; with the bar, its band LIFT taller. */
	private static void stretch(Component[] all, boolean bar) {
		int lift = bar ? LIFT : 0;
		if (origY == null || origY.length > all.length) { // longer: AcademyBankWorn's components follow these
			return; // recorded when 762 loads (its decoded layout)
		}
		for (int i : GROWS) {
			if (all[i] != null) {
				all[i].height = all[i].baseHeight = origH[i] + grow;
			}
		}
		for (int i : SHIFTS) {
			if (all[i] != null) {
				all[i].y = all[i].baseY = origY[i] + grow;
			}
		}
		if (all[LINE] != null) {
			all[LINE].y = all[LINE].baseY = origY[LINE] - lift + grow;
		}
		for (int i : SHADES) {
			if (all[i] != null) {
				all[i].height = all[i].baseHeight = origH[i] - lift + grow;
			}
		}
		for (int i = first; i < origY.length; i++) { // the bar's own components
			all[i].y = all[i].baseY = origY[i] + grow;
		}
		if (all[ROOT] != null) {
			all[ROOT].height = all[ROOT].baseHeight = origH[ROOT] + grow;
		}
		for (int i : WIDENS) {
			if (all[i] != null) {
				all[i].width = all[i].baseWidth = origW[i] + wide;
			}
		}
		for (int i : RIGHTS) {
			if (all[i] != null) {
				all[i].x = all[i].baseX = origX[i] + wide;
			}
		}
		for (int i : CENTRES) {
			if (all[i] != null) {
				all[i].x = all[i].baseX = origX[i] + wide / 2;
			}
		}
	}

	/** The bar's own buttons, their text and icons, its rule and separators, and the top tabs, as the layout has them. */
	private static void layout(Component[] all, Layout l) {
		for (int i = 0; i < QTY.length; i++) {
			for (Component c : new Component[] {all[first + i], all[first + 8 + i]}) {
				c.x = c.baseX = l.qty[i] + (l.qtyW - l.qtyFace) / 2;
				c.width = c.baseWidth = l.qtyFace;
			}
		}
		int[] xs = {l.placeholders, l.depositInv, l.depositWorn};
		for (int k = 0; k < xs.length; k++) {
			all[first + 5 + k].x = all[first + 5 + k].baseX = xs[k] + (36 - FACE_W) / 2;
			all[first + 13 + k].x = all[first + 13 + k].baseX = xs[k] + (36 - all[first + 13 + k].width) / 2;
		}
		Component rule = all[first + 16];
		rule.width = rule.baseWidth = 474 + l.wide;
		for (int k = 0; k < l.lines.length; k++) {
			all[first + 17 + k].x = all[first + 17 + k].baseX = l.lines[k];
		}
		AcademyOsrsUi.face(FACE_SMALL, FACE_W, FACE_H, s -> cutFace(s, FACE));
		AcademyOsrsUi.face(FACE_SMALL_SELECTED, FACE_W, FACE_H, s -> cutFace(s, FACE_SELECTED));
		AcademyOsrsUi.face(FACE_TAB_ROW, TAB_ROW_BUTTON, TAB_ROW_BUTTON, s -> cutFace(s, FACE));
		AcademyOsrsUi.face(FACE_TAB_ROW_SELECTED, TAB_ROW_BUTTON, TAB_ROW_BUTTON, s -> cutFace(s, FACE_SELECTED));
		if (l.qtyW == NARROW) {
			AcademyOsrsUi.face(FACE_NARROW, NARROW_FACE, FACE_H, s -> cutFace(s, FACE));
			AcademyOsrsUi.face(FACE_NARROW_SELECTED, NARROW_FACE, FACE_H, s -> cutFace(s, FACE_SELECTED));
		}
		// the top tabs: each frame (TAB_ALL, TAB_ALL - 2, ...) and its icon after it, tabStep apart; a slimmer frame is
		// its face cut 4 px narrower in the middle (narrowTab)
		for (int tab = TAB_ALL, k = 0; tab >= TAB_LAST; tab -= 2, k++) {
			Component frame = all[tab], icon = all[tab + 1];
			if (frame == null || icon == null) {
				continue;
			}
			int x = origX[TAB_ALL] + k * l.tabStep;
			frame.x = frame.baseX = x;
			frame.width = frame.baseWidth = origW[tab] - (48 - l.tabStep);
			icon.x = icon.baseX = x + origX[tab + 1] - origX[tab] - (48 - l.tabStep) / 2;
			frame.spriteId = narrowTab(frame.spriteId, l.tabStep != 48);
		}
	}

	/** OSRS's button face [sprite] cut to [s]'s size: its 3 px edges and the middle between them, across and down. */
	private static void cutFace(SoftwareSprite s, int sprite) {
		SoftwareSprite face = AcademyOsrsUi.piece(sprite);
		for (int y = 0; y < s.height; y++) {
			int fy = cut(y, s.height, face.height);
			for (int x = 0; x < s.width; x++) {
				s.pixels[y * s.width + x] = face.pixels[fy * face.width + cut(x, s.width, face.width)];
			}
		}
	}

	/** Where [at] of a face cut to [to] px is in the [from] px one: its 3 px edges kept, the middle from the middle. */
	static int cut(int at, int to, int from) {
		return at < 3 ? at : at >= to - 3 ? from - (to - at) : at + (from - to) / 2;
	}

	/** The bar's face, OSRS's cut to FACE_W x FACE_H; [selected] its red one. */
	static int smallFace(boolean selected) {
		return selected ? FACE_SMALL_SELECTED : FACE_SMALL;
	}

	/** A tab row button's face, OSRS's cut to TAB_ROW_BUTTON a side; [selected] its red one. */
	static int tabRowFace(boolean selected) {
		return selected ? FACE_TAB_ROW_SELECTED : FACE_TAB_ROW;
	}

	// the top tabs' faces cut narrower: the cache sprite a script set -> the face made from it (ids NARROW_TAB..)
	private static final int NARROW_TAB = 31804, NARROW_TABS = 8;
	private static final java.util.Map<Integer, Integer> narrowTabs = new java.util.HashMap<>();

	/** The sprite a tab frame shows: [sprite]'s 44 px face while [narrow], else the cache sprite a face was made from. */
	static int narrowTab(int sprite, boolean narrow) {
		if (sprite < 0) {
			return sprite;
		}
		for (java.util.Map.Entry<Integer, Integer> e : narrowTabs.entrySet()) {
			if (e.getValue() == sprite) {
				return narrow ? sprite : e.getKey(); // a face: back to its sprite in the wider layout
			}
		}
		if (!narrow) {
			return sprite;
		}
		Integer face = narrowTabs.get(sprite);
		if (face == null) {
			if (narrowTabs.size() >= NARROW_TABS) {
				return sprite; // drawn resized
			}
			face = NARROW_TAB + narrowTabs.size();
			narrowTabs.put(sprite, face);
		}
		int from = sprite;
		AcademyOsrsUi.face(face, 44, 48, s -> {
			int[] canvas = AcademyBankPresets.canvas(from);
			for (int y = 0; y < 48; y++) {
				for (int x = 0; x < 44; x++) {
					s.pixels[y * 44 + x] = canvas[y * 48 + (x < 22 ? x : x + 4)];
				}
			}
		});
		return Component.sprites.get(face) != null ? face : sprite; // a sprite not loaded yet: the next frame
	}

	/** The placeholders button, face and lock: the own bank's, hidden while the group storage shows (AcademyGroupStorage). */
	static void hideOwnBankButtons(Component[] all) {
		if (first >= 0) {
			all[first + QTY.length].hidden = all[first + 8 + QTY.length].hidden = true;
		}
	}

	/** Every frame the bank is drawn: 530's buttons at OSRS's places and faces, and the selected states. */
	public static void update() {
		// a world without the bar's handlers (VARP_BAR unset) keeps 530's bank as it was
		boolean bar = VarpDomain.varp[VARP_BAR] == 1 && barEnabled;
		// a preset's preview fills 530's window: no wider (AcademyBankPresets)
		wide = bar && first >= 0 && InterfaceList.topLevelInterface == RESIZABLE && !AcademyBankPresets.previewing() ? WIDE : 0;
		move(); // also before a bank has loaded: it moves the seed vault too
		Component[] all = InterfaceList.components[BANK];
		if (first < 0 || all == null || all.length <= first) {
			return;
		}
		for (int i = first; i < (origY != null ? origY.length : all.length); i++) { // the bar's own, not AcademyBankWorn's after it
			all[i].hidden = !bar;
		}
		redrawIfEmpty(all);
		searchAgain();
		if (open()) {
			refreshIfStale(all[GRID]);
		}
		if (!bar) {
			grow = 0; // 530's own bank keeps its size
		}
		stretch(all, bar);
		if (!bar) {
			layout(all, WIDE_LAYOUT); // the top tabs as 530 drew them (the bar's own are hidden)
			return;
		}
		tabs(all);
		tabIcons(all);
		Layout l = layout();
		layout(all, l);
		// the toggles show what they turn on, on a red face while it is on
		place(all[ARRANGE], all[ARRANGE + 1], X_ARRANGE, INSERT, VarpDomain.varp[VARP_INSERT] != 0);
		place(all[NOTE], all[NOTE + 1], X_NOTE, NOTED, VarpDomain.varp[VARP_NOTE] != 0);
		place(all[BOB], all[BOB + 1], l.bob, -1, false);
		place(all[SEARCH], all[SEARCH + 1], l.search, SEARCH_ICON, false);
		// the items end above the bar, with a gap and a line, not against its faces
		for (int id : new int[] {GRID, SEARCH_GRID}) {
			if (all[id] != null) {
				all[id].height = all[id].baseHeight = GRID_HEIGHT + grow;
			}
		}
		if (all[GRID_SCROLLBAR] != null) {
			all[GRID_SCROLLBAR].height = all[GRID_SCROLLBAR].baseHeight = GRID_HEIGHT + 3 + grow;
			if (open()) {
				relayScrollbar(all[GRID], all[GRID_SCROLLBAR]);
			}
		}
		all[first + 3].ops[0] = JagString.of("Default quantity: X (" + VarpDomain.varp[VARP_LAST_X] + ")");
		int qty = VarpDomain.varp[VARP_QTY];
		for (int i = 0; i < QTY.length; i++) {
			all[first + i].spriteId = l.qtyW == NARROW ? (qty == i ? FACE_NARROW_SELECTED : FACE_NARROW) : smallFace(qty == i);
		}
		all[first + QTY.length].spriteId = smallFace(VarpDomain.varp[VARP_PLACEHOLDERS] != 0);
		// placeholders (amount 0) are drawn faded and without a count, as OSRS draws them
		Component grid = all[GRID];
		if (grid != null && grid.createdComponents != null) {
			for (Component item : grid.createdComponents) {
				if (item != null && item.objId >= 0) {
					// the script made this from slot createdComponentId; the true count says whether it is a placeholder
					boolean placeholder = Inv.getItemType(BANK_INV, item.createdComponentId) >= 0 && Inv.getItemCount(BANK_INV, item.createdComponentId) == 0;
					item.alpha = placeholder ? 0x90 : 0;
					item.objDrawText = !placeholder;
				}
			}
		}
	}

	private static void place(Component face, Component icon, int x, int iconSprite, boolean on) {
		if (face == null || icon == null) {
			return;
		}
		face.x = face.baseX = x + (36 - FACE_W) / 2;
		face.y = face.baseY = BAR_TOP + grow;
		face.width = face.baseWidth = FACE_W;
		face.height = face.baseHeight = FACE_H;
		face.spriteId = smallFace(on);
		if (iconSprite >= 0) {
			icon.spriteId = SpriteLoader.OSRS_BASE + iconSprite;
		} // else 530's own icon
		int[] size = iconSprite >= 0 ? fit(29, 22) : new int[] {OWN_ICON, OWN_ICON};
		icon.width = icon.baseWidth = size[0];
		icon.height = icon.baseHeight = size[1];
		icon.x = icon.baseX = face.x + (FACE_W - icon.width) / 2; // centred on the face
		icon.y = icon.baseY = face.y + (FACE_H - icon.height) / 2;
	}

	/**
	 * With the bank open, the quantity mode picks the left click of bank items and of the inventory beside it; a
	 * placeholder's menu is Release (sent as Withdraw-All but one, which the world reads as release) and Examine.
	 */
	public static void swapQuantity() {
		int top = MiniMenu.size - 1;
		int component = MiniMenu.intArgs2[top] >>> 16;
		if (component != BANK && component != SIDE || VarpDomain.varp[VARP_BAR] != 1 || !barEnabled) {
			return;
		}
		if (component == BANK && MiniMenu.ops[top].toString().startsWith("Withdraw-")
				&& Inv.getItemType(BANK_INV, MiniMenu.intArgs1[top]) >= 0 && Inv.getItemCount(BANK_INV, MiniMenu.intArgs1[top]) == 0) {
			placeholderMenu(top);
			return;
		}
		String verb = component == BANK ? "Withdraw-" : "Deposit-";
		String top0 = MiniMenu.ops[top].toString();
		if (!top0.startsWith(verb)) {
			return;
		}
		boolean shift = shiftOne && Keyboard.pressedKeys[Keyboard.KEY_SHIFT];
		if (component == SIDE && !Cs1ScriptRunner.isMenuOpen && sideItemOps(top, shift)) { // open: already added
			return; // Shift on something worn or eaten: that is the left click
		}
		top = MiniMenu.size - 1; // the item's ops were added above the deposit, which is back on top
		int qty = shift ? 0 : VarpDomain.varp[VARP_QTY]; // Shift: one, whatever the mode
		String want = qty == 1 ? "5" : qty == 2 ? "10" : qty == 4 ? "All" : qty == 3 ? null : "1";
		for (int i = top; i >= 0; i--) {
			if (MiniMenu.intArgs2[i] != MiniMenu.intArgs2[top] || MiniMenu.intArgs1[i] != MiniMenu.intArgs1[top]) {
				continue; // another component or slot
			}
			String op = MiniMenu.ops[i].toString();
			if (!op.startsWith(verb)) {
				continue;
			}
			String amount = op.substring(verb.length());
			// X: the last amount entered ("Withdraw-50"), which 530 lists after 1, 5 and 10
			// (a custom amount of 5 or 10 reads as the fixed op does, and either moves that many)
			boolean match = want != null ? amount.equals(want) : amount.equals(String.valueOf(VarpDomain.varp[VARP_LAST_X]))
				|| amount.matches("\\d+") && !amount.equals("1") && !amount.equals("5") && !amount.equals("10");
			if (match) {
				AcademyMenu.promote(i);
				return;
			}
		}
	}

	// the backpack beside the bank: its items' own Wield / Wear / Eat / Drink, as the backpack offers them (149), and a
	// container's Empty (into the bank, OSRS's) and Fill (the seed box's, from the bank)
	private static final String[] SIDE_OPS = {"wield", "wear", "eat", "drink", "empty", "fill"};
	private static final short[] OBJ_ACTIONS = {47, 5, 43, 35, 58}; // MiniMenu's actions for an item's ops 1-5
	private static final int BACKPACK = 149;

	/** Adds the hovered backpack item's equip and consume ops; with Shift the first is the left click (true). */
	private static boolean sideItemOps(int top, boolean shift) {
		int slot = MiniMenu.intArgs1[top];
		int obj = Inv.getItemType(BACKPACK_INV, slot);
		if (obj < 0) {
			return false;
		}
		ObjType type = ObjTypeList.get(obj);
		if (type == null || type.iops == null) {
			return false;
		}
		int added = -1;
		for (int i = type.iops.length - 1; i >= 0; i--) {
			JagString op = type.iops[i];
			if (op == null || i >= OBJ_ACTIONS.length || !sideOp(op.toString())) {
				continue;
			}
			AcademyMenu.addTop(op.toString(), MiniMenu.opBases[top], OBJ_ACTIONS[i]);
			int at = MiniMenu.size - 1;
			MiniMenu.keys[at] = obj;
			MiniMenu.intArgs1[at] = slot;
			MiniMenu.intArgs2[at] = BACKPACK << 16;
			added = at;
		}
		if (added < 0) {
			return false;
		}
		if (shift) {
			AcademyMenu.promote(added); // the first such op
			return true;
		}
		AcademyMenu.promote(top); // the deposit stays the left click
		return false;
	}

	/** Whether a backpack item's op is offered beside the bank too. */
	static boolean sideOp(String op) {
		return java.util.Arrays.asList(SIDE_OPS).contains(op.toLowerCase());
	}

	private static void placeholderMenu(int top) {
		int slot = MiniMenu.intArgs1[top], target = MiniMenu.intArgs2[top];
		int release = -1;
		for (int i = top; i >= 0; i--) {
			if (MiniMenu.intArgs1[i] != slot || MiniMenu.intArgs2[i] != target) {
				continue;
			}
			String op = MiniMenu.ops[i].toString();
			if (op.equals("Withdraw-All but one")) {
				MiniMenu.ops[i] = JagString.of("Release");
				release = i;
			} else if (op.startsWith("Withdraw-")) {
				AcademyMenu.remove(i);
				if (release > i) {
					release--;
				}
			}
		}
		if (release >= 0) {
			AcademyMenu.promote(release);
		}
	}

	/**
	 * The count of an inventory slot as scripts see it: a bank placeholder (an item at amount 0) reads as 1, since the
	 * bank's script ends its grid at the first 0 and every item after a placeholder went missing. Drawing and menus
	 * read the true count (Inv.getItemCount).
	 */
	public static int scriptCount(int inv, int slot) {
		int count = Inv.getItemCount(inv, slot);
		return count == 0 && inv == BANK_INV && Inv.getItemType(inv, slot) >= 0 ? 1 : count;
	}

	private AcademyBank() {
	}
}
