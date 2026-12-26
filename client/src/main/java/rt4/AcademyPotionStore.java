package rt4;

/**
 * academy: OSRS's potion storage in the bank (the server's content.interfaces.PotionStore),
 * a view over the item grid like Show worn items, laid out from the OSRS wiki's screenshot of it ("Potion storage
 * interface.png", measured at 1:1): sections headed in bold orange with "Vials: n" at the right and a rule under them
 * (Favourites n/8, Potions, Unfinished Potions; as in OSRS's script 6080 a section holding nothing has no heading, and
 * with none at all its text on what the storage is for stands there), under each its potions two to a row, every other
 * row darker, a line between the columns; a potion is its item, its name in orange, "Doses: n" ("Quantity: n" for one
 * that comes in a single dose) in white under it and at the right the favourite heart (OSRS's sprites 1341 to add, 1340
 * to remove). The title reads Potion storage while it is open.
 *
 * The button is OSRS's: its face and OSRS's potion storage icon (sprite 7420), the bar's last button in resizable mode
 * and left of Show worn items in fixed mode (AcademyBank.Layout), red while the storage is open. Where it differs
 * from OSRS, and why: the button's right-click also holds Store the bank's potions and Deposit potions here (OSRS's bank
 * setting "Always deposit to potion store", which the world turns on for a person),
 * and while the bank's own slots hold storable potions (VARP_BANKED) a "Store the bank's potions" button under the
 * view's rows (STORE) says how many. The item carries a count, how many potions of that dose the doses make, which he
 * asked the bank to show. A row offers Withdraw-1/5/10/last X/X/All, the bank's quantity mode picking the left click
 * (AcademyBank.swapQuantity), and Doses > (1)..(4) to choose the dose it comes out as, OSRS's right-click dosage. The
 * vial count offers Withdraw too.
 *
 * The heart's second op is Show in bank or Hide from bank: a shown kind has one linked slot in the bank's grid, which
 * the world sends as its full-dose potion at the whole potions its doses make (the server's PotionStore.view); the bank's
 * value (ItemPricesPlugin) and a preset's tally leave such a slot out (linked).
 *
 * The world sends the rows as one container (INV), each item at its kind's withdraw dose with the kind's doses as its
 * amount, where each section starts in the hidden text SECTIONS ("Favourites:0,Potions:2"), the shown kinds' rows and
 * linked items in SHOWN ("0,3;2434,2440"), the vials in VARP_VIALS and the state in VARP_STATE (bit 0 the world has the
 * store, bit 1 the view is open, bit 2 deposits go to it).
 */
public final class AcademyPotionStore {
	// the components the world handles or fills in (the server's content.interfaces.PotionStore)
	static final int TOGGLE = 600, VIALS = 601, SECTIONS = 602, STORE = 603, SHOWN = 604, CELL = 610, CELLS = 96, HEART = 710;
	static final int INV = 622, VARP_STATE = 3500, VARP_VIALS = 3501, VARP_BANKED = 3510, HAS = 1, OPEN = 2, DEPOSIT = 4, FAVOURITES = 8;
	private static final int VARP_LAST_X = 1249; // the bank's last X
	private static final int ICON = 7420; // OSRS's potion storage button icon
	// Store the bank's potions: under the rows, a button of the preset preview's kind (OSRS's nine-slice 1141-1149)
	private static final int STORE_FACE = 39007, STORE_W = 220, STORE_H = 22, STORE_GAP = 10;
	// OSRS's layout: a section's header 7 under the list's top (18 under the rows before it), its rule 17 lower, its
	// rows from the next line, 36 tall; the name 39 in and 4 down, the doses 22 down, the heart 16 from the cell's end
	static final int ROW = 36, HEAD_TOP = 7, HEAD_GAP = 18, RULE_DROP = 17, NAME_X = 39, NAME_Y = 4, DOSES_Y = 20, HEART_W = 13, HEART_H = 12;
	private static final int DARK_ROW = 0x3e3529, RULE = 0x726451, HEART_REMOVE = 1340, HEART_ADD = 1341, BACKING = 297;
	private static final int LIST_X = 7, BAR_GAP = 4, SECTION_MAX = 3;
	private static final int GRID = 73, TITLE = 24, ROOT = 61, RIGHT = 494; // the grid's band's right end (the panel's, from 19, 475 wide)
	static final String NAME = "Potion storage";
	/** OSRS's text for an empty storage (script 6080), its heart sprite in words. */
	static final String EMPTY = "In this potion storage space, you can store your potions, including unfinished ones.<br><br>"
		+ "When you deposit potions, their vials will be stored here, and you can deposit empty vials too. The vials will be needed when you withdraw your potions again.<br><br>"
		+ "The heart icon allows you to mark up to 8 potions as your favourites. These will appear at the top of the list.";
	private static final int EMPTY_Y = 24, EMPTY_H = 136, EMPTY_LINE = 14; // under the vials' count, which stays while there are vials

	private static AcademyOsrsUi ui;
	private static Component back, panel, list, face, icon, toggle, title, storeFace, storeText, empty;
	static Component barAnchor;
	private static final Component[] headers = new Component[SECTION_MAX], vials = new Component[SECTION_MAX], rules = new Component[SECTION_MAX], dividers = new Component[SECTION_MAX];
	private static final Component[] stripes = new Component[CELLS], items = new Component[CELLS], names = new Component[CELLS], doses = new Component[CELLS], hearts = new Component[CELLS];
	private static String laidOut = "";
	private static JagString bankTitle;
	private static int scroll, contentH, listH, barX = -1, barY, barAt = -1000;
	private static boolean dragging, wasOpen;
	private static long handledClick;

	/** Added to 762 after the bank's worn items and presets (AcademyBankWorn.loaded), under its root. */
	static void build(AcademyOsrsUi u, Component root, Component[] bank) {
		ui = u;
		title = bank[TITLE];
		u.padTo(TOGGLE);
		toggle = AcademyBank.tip(u.hit(TOGGLE, root, 0, 0, AcademyBankWorn.BUTTON, AcademyBankWorn.BUTTON, NAME, "Store the bank's potions", "Deposit potions here"),
			"Store and withdraw your potions by their doses");
		Component vialsHit = u.hit(VIALS, null, 0, 0, 0, 0);
		Component sections = u.make(SECTIONS, root, 4, 0, 0, 0, 0);
		sections.hidden = true;
		sections.text = JagString.of("");
		Component storeHit = u.hit(STORE, null, 0, 0, STORE_W, STORE_H, "Store the bank's potions");
		Component shown = u.make(SHOWN, root, 4, 0, 0, 0, 0);
		shown.hidden = true;
		shown.text = JagString.of("");
		u.padTo(AcademyBankSetup.CELLS + 1); // the rows' and hearts' ids are the world's, made below once their layer is, and the group tab's and Sort's setup's
		face = u.sprite(root, AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON), 0, 0, AcademyBankWorn.BUTTON, AcademyBankWorn.BUTTON);
		icon = u.sprite(root, AcademyOsrsUi.osrs(ICON), 4, 0, 28, 28);
		back = u.sprite(root, AcademyOsrsUi.osrs(BACKING), 19, 79, 475, 206);
		back.spriteTiling = true;
		panel = u.layer(root, 19, 79, 475, 206);
		barAnchor = u.rect(panel, 0, 0, 1, 1, DARK_ROW);
		list = u.layer(panel, LIST_X, 0, 0, 0);
		for (int s = 0; s < SECTION_MAX; s++) {
			headers[s] = u.text(list, 1, 0, 200, 16, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 0);
			headers[s].valign = 0;
			vials[s] = u.text(list, 0, 0, 200, 16, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 2);
			vials[s].valign = 0;
			rules[s] = u.rect(list, 0, 0, 0, 1, RULE);
		}
		for (int i = 0; i < CELLS; i++) {
			stripes[i] = u.rect(list, 0, 0, 0, ROW, DARK_ROW);
		}
		for (int s = 0; s < SECTION_MAX; s++) {
			dividers[s] = u.rect(list, 0, 0, 1, 0, RULE);
		}
		for (int i = 0; i < CELLS; i++) {
			items[i] = u.item(list, 0, 0);
			names[i] = u.text(list, 0, 0, 170, 14, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 0);
			names[i].valign = 0;
			doses[i] = u.text(list, 0, 0, 170, 12, Sprites.p11FullId, AcademyOsrsUi.WHITE, 0);
			doses[i].valign = 0;
			hearts[i] = u.sprite(list, AcademyOsrsUi.osrs(HEART_ADD), 0, 0, HEART_W, HEART_H);
			u.hit(CELL + i, list, 0, 0, 0, ROW);
			u.hit(HEART + i, list, 0, 0, HEART_W + 6, HEART_H + 6, "Add favourite");
		}
		empty = u.text(list, 10, EMPTY_Y, 0, EMPTY_H, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
		empty.valign = 0;
		empty.vpadding = EMPTY_LINE;
		empty.text = JagString.of(EMPTY);
		storeFace = u.sprite(list, STORE_FACE, 0, 0, STORE_W, STORE_H);
		storeText = u.text(list, 0, 0, STORE_W, STORE_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1);
		storeHit.overlayer = list.id; // after its face: the hit is the world's id, made above
		vialsHit.overlayer = list.id; // over the first header's count
		laidOut = "";
		wasOpen = false;
	}

	/** A component was drawn: the anchor at the panel's corner tells where the list's scrollbar goes. */
	static void drawn(Component c, int x, int y) {
		if (ui == null || c != barAnchor || panel.hidden) {
			return;
		}
		barX = x + LIST_X + list.width + BAR_GAP;
		barY = y;
		barAt = AcademyOsrsUi.frame();
		if (contentH > listH) {
			AcademyScrollbar.render(scroll, contentH, barX, barY, listH);
		}
	}

	/**
	 * Every frame the bank is up with the world's worn items on (AcademyBankWorn.update): the button, and the view over the
	 * grid while it is open; true while it is, so the grid and its scrollbar stay under it.
	 */
	static boolean update(Component[] all, boolean covered) {
		if (ui == null) {
			return false;
		}
		int state = VarpDomain.varp[VARP_STATE];
		boolean has = (state & HAS) != 0 && !covered, open = has && (state & OPEN) != 0;
		toggle.hidden = face.hidden = icon.hidden = !has;
		AcademyBank.Layout l = AcademyBank.layout(); // the bar's last button, or fixed mode's on the tab row
		boolean bar = l.potionsY == AcademyBank.BAR_Y; // a bar's face, smaller; fixed mode's on the tab row is full size
		if (bar) {
			AcademyBankWorn.barButton(face, icon, toggle, l.potionsX, all[ROOT].baseHeight - 334);
		} else {
			icon.width = icon.baseWidth = icon.height = icon.baseHeight = 28;
			AcademyBankWorn.button(face, icon, toggle, l.potionsX, l.potionsY, AcademyBank.TAB_ROW_BUTTON, AcademyBank.TAB_ROW_BUTTON);
		}
		AcademyOsrsUi.face(STORE_FACE, STORE_W, STORE_H, s -> AcademyOsrsUi.nine(s, new int[] {1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149}, 0));
		back.hidden = panel.hidden = !open;
		if (open != wasOpen) {
			wasOpen = open;
			scroll = 0;
			laidOut = "";
			dragging = false;
			if (open) {
				bankTitle = title.text;
			} else if (title.text != null && NAME.equals(title.text.toString()) && bankTitle != null) {
				title.text = bankTitle;
			}
		}
		if (!has) {
			return false;
		}
		toggle.ops[0] = JagString.of(open ? "Close potion storage" : NAME);
		toggle.ops[2] = JagString.of("Deposit potions here: " + ((state & DEPOSIT) != 0 ? "on" : "off"));
		face.spriteId = bar ? AcademyBank.smallFace(open || ui.over(toggle))
			: AcademyBank.tabRowFace(open || ui.over(toggle));
		if (!open) {
			return false;
		}
		if (title.text == null || !NAME.equals(title.text.toString())) {
			bankTitle = title.text; // the bank's scripts wrote it again
			title.text = JagString.of(NAME);
		}
		Component grid = all[GRID];
		panel.y = panel.baseY = back.y = back.baseY = grid.baseY - 4; // over the grid, wherever and however tall the bank makes it
		panel.x = panel.baseX = back.x = back.baseX = grid.baseX - 7; // where the grid starts (right of fixed mode's preset tabs)
		back.width = back.baseWidth = panel.width = panel.baseWidth = RIGHT + AcademyBank.wide - panel.x;
		back.height = back.baseHeight = panel.height = panel.baseHeight = grid.baseHeight + 6;
		listH = panel.height;
		list.width = list.baseWidth = grid.baseWidth;
		list.height = list.baseHeight = listH;
		String now = state();
		if (!now.equals(laidOut)) {
			laidOut = now;
			layout(all);
		}
		scroll = Math.max(0, Math.min(scroll, contentH - listH));
		list.scrollY = scroll;
		list.scrollMaxV = Math.max(contentH, listH);
		return true;
	}

	/** What the layout depends on: the rows, the sections, the vials, the width and the bank's last X. */
	private static String state() {
		StringBuilder b = new StringBuilder().append(ui.all[SECTIONS].text).append('|').append(ui.all[SHOWN].text).append('|').append(VarpDomain.varp[VARP_VIALS]).append('|')
			.append(VarpDomain.varp[VARP_LAST_X]).append('|').append(list.width).append('|').append(VarpDomain.varp[VARP_BANKED]);
		for (int i = 0; i < CELLS; i++) {
			int obj = Inv.getItemType(INV, i);
			if (obj < 0) {
				break;
			}
			b.append('|').append(obj).append('x').append(Inv.getItemCount(INV, i));
		}
		return b.toString();
	}

	/** A potion's doses by its name: the n of a trailing "(n)", or 1 (an unfinished potion). */
	static int dose(String name) {
		int open = name.lastIndexOf('(');
		if (open < 0 || !name.endsWith(")") || name.length() - open != 3 || !Character.isDigit(name.charAt(open + 1))) {
			return 1;
		}
		return name.charAt(open + 1) - '0';
	}

	/** The most doses a potion of this name comes in: 4, a barbarian mix's 2, or 1 without a "(n)" ("Guam potion (unf)"). */
	static int fullDose(String name) {
		return name.endsWith(")") && Character.isDigit(name.charAt(name.length() - 2)) ? name.toLowerCase().contains(" mix(") ? 2 : 4 : 1;
	}

	/**
	 * Where OSRS puts things, for sections starting at slots [starts] of [count] rows: each section's header y in
	 * [headerY] (-1 for one that is left out: an empty one), each row's x in [xs] (0 or the second column's) and
	 * y in [ys]; returns the content's height. A column is [column] wide with a 1 px line between the two.
	 */
	static int place(int[] starts, int count, int column, int[] headerY, int[] xs, int[] ys) {
		int y = 0;
		for (int s = 0; s < starts.length; s++) {
			int from = Math.min(starts[s], count), to = s + 1 < starts.length ? Math.min(starts[s + 1], count) : count;
			if (to <= from) {
				headerY[s] = -1;
				continue;
			}
			headerY[s] = y == 0 ? HEAD_TOP : y + HEAD_GAP;
			int top = headerY[s] + RULE_DROP + 1;
			for (int k = from; k < to; k++) {
				xs[k] = (k - from) % 2 * (column + 1);
				ys[k] = top + (k - from) / 2 * ROW;
			}
			y = top + (to - from + 1) / 2 * ROW;
		}
		return y;
	}

	private static void layout(Component[] all) {
		java.util.List<String> sectionNames = new java.util.ArrayList<>();
		int[] starts = AcademySeedVault.parse(String.valueOf(ui.all[SECTIONS].text), sectionNames);
		int count = 0;
		while (starts.length > 0 && count < CELLS && Inv.getItemType(INV, count) >= 0) { // no sections yet (the rows came first): nothing to place
			count++;
		}
		int w = list.width, column = (w - 1) / 2;
		int[] headerY = new int[SECTION_MAX], xs = new int[CELLS], ys = new int[CELLS];
		java.util.Arrays.fill(headerY, -1);
		contentH = place(java.util.Arrays.copyOf(starts, Math.min(starts.length, SECTION_MAX)), count, column, headerY, xs, ys);
		empty.hidden = contentH > 0 || starts.length == 0;
		if (!empty.hidden) {
			empty.width = empty.baseWidth = w - 20;
			contentH = EMPTY_Y + EMPTY_H;
		}
		// Store the bank's potions, under the rows while the bank's slots hold any
		int banked = VarpDomain.varp[VARP_BANKED];
		Component storeHit = all[STORE];
		storeFace.hidden = storeText.hidden = storeHit.hidden = banked <= 0;
		if (banked > 0) {
			int sx = (w - STORE_W) / 2, sy = contentH + STORE_GAP;
			move(storeFace, sx, sy);
			move(storeText, sx, sy);
			move(storeHit, sx, sy);
			storeText.text = JagString.of("Store the bank's potions (" + String.format("%,d", banked) + ")");
			contentH = sy + STORE_H + STORE_GAP;
		}
		String vialsText = "Vials: <col=ffffff>" + String.format("%,d", VarpDomain.varp[VARP_VIALS]);
		java.util.Set<Integer> favourites = new java.util.HashSet<>(), shownRows = shown(0);
		int potionsFrom = starts.length > 1 ? Math.min(starts[1], count) : 0;
		for (int i = 0; i < potionsFrom; i++) {
			favourites.add(Inv.getItemType(INV, i));
		}
		int top = -1; // the first heading
		for (int s = 0; s < SECTION_MAX; s++) {
			boolean shown = s < starts.length && headerY[s] >= 0;
			headers[s].hidden = vials[s].hidden = rules[s].hidden = dividers[s].hidden = !shown;
			if (shown && top < 0) {
				top = headerY[s];
			}
			if (!shown) {
				continue;
			}
			int from = Math.min(starts[s], count), to = s + 1 < starts.length ? Math.min(starts[s + 1], count) : count;
			headers[s].text = JagString.of(s == 0 ? sectionNames.get(s) + " " + (to - from) + "/" + FAVOURITES : sectionNames.get(s));
			move(headers[s], 1, headerY[s]);
			vials[s].text = JagString.of(vialsText);
			move(vials[s], w - 204, headerY[s] + 2);
			move(rules[s], 0, headerY[s] + RULE_DROP);
			rules[s].width = rules[s].baseWidth = w;
			move(dividers[s], column, headerY[s] + RULE_DROP + 1);
			dividers[s].height = dividers[s].baseHeight = (to - from + 1) / 2 * ROW;
		}
		Component vialsHit = all[VIALS];
		vialsHit.hidden = top < 0 && VarpDomain.varp[VARP_VIALS] <= 0;
		if (!vialsHit.hidden && top < 0) { // vials and no potions: OSRS shows no count, and no way to them
			top = HEAD_TOP;
			vials[0].hidden = false;
			vials[0].text = JagString.of(vialsText);
			move(vials[0], w - 204, top + 2);
		}
		move(vialsHit, w - 100, top);
		vialsHit.width = vialsHit.baseWidth = 100;
		vialsHit.height = vialsHit.baseHeight = 16;
		int lastX = VarpDomain.varp[VARP_LAST_X];
		AcademyOsrsUi.setOps(vialsHit, "Withdraw-1", "Withdraw-5", "Withdraw-10", "Withdraw-" + lastX, "Withdraw-X", "Withdraw-All");
		vialsHit.optionBase = JagString.of("<col=ff9040>Vial");
		int section = 0;
		for (int i = 0; i < CELLS; i++) {
			boolean shown = i < count;
			Component hit = all[CELL + i], heart = all[HEART + i];
			stripes[i].hidden = items[i].hidden = names[i].hidden = doses[i].hidden = hearts[i].hidden = hit.hidden = heart.hidden = !shown;
			if (!shown) {
				continue;
			}
			while (section + 1 < starts.length && i >= starts[section + 1]) {
				section++;
			}
			int obj = Inv.getItemType(INV, i), held = Inv.getItemCount(INV, i), x = xs[i], y = ys[i];
			String name = AcademyOsrsUi.name(obj).toString();
			int full = fullDose(name), each = dose(name);
			stripes[i].hidden = (i - Math.min(starts[section], count)) / 2 % 2 != 0; // OSRS's first, third ... rows are the darker
			move(stripes[i], x, y);
			stripes[i].width = stripes[i].baseWidth = column;
			items[i].objId = obj;
			items[i].objCount = Math.max(1, held / each);
			items[i].alpha = held == 0 ? 0x90 : 0; // a favourite with none stored, as a placeholder
			move(items[i], x + 1, y + 2);
			names[i].text = JagString.of(name);
			move(names[i], x + NAME_X, y + NAME_Y);
			doses[i].text = JagString.of((full == 1 ? "Quantity: " : "Doses: ") + String.format("%,d", held));
			move(doses[i], x + NAME_X, y + DOSES_Y);
			boolean favourite = favourites.contains(obj);
			hearts[i].spriteId = AcademyOsrsUi.osrs(favourite ? HEART_REMOVE : HEART_ADD);
			move(hearts[i], x + column - HEART_W - 4, y + 21);
			move(hit, x, y);
			hit.width = hit.baseWidth = column - HEART_W - 10;
			AcademyOsrsUi.setOps(hit, "Withdraw-1", "Withdraw-5", "Withdraw-10", "Withdraw-" + lastX, "Withdraw-X", "Withdraw-All",
				full >= 2 ? "Doses>(1)" : null, full >= 2 ? "Doses>(2)" : null, full >= 4 ? "Doses>(3)" : null, full >= 4 ? "Doses>(4)" : null);
			hit.optionBase = JagString.of("<col=ff9040>" + name);
			move(heart, x + column - HEART_W - 7, y + 18);
			AcademyOsrsUi.setOps(heart, favourite ? "Remove favourite" : "Add favourite", shownRows.contains(i) ? "Hide from bank" : "Show in bank");
			heart.optionBase = hit.optionBase;
		}
	}

	/**
	 * Part [part] of the world's SHOWN text ("0,3;2434,2440"): 0 the rows of the kinds shown in the bank, 1 the items
	 * of their linked slots (a bank slot of one of these is no item: the bank's value leaves it out).
	 */
	static java.util.Set<Integer> shown(int part) {
		java.util.Set<Integer> out = new java.util.HashSet<>();
		Component c = ui == null || ui.all.length <= SHOWN ? null : ui.all[SHOWN];
		String[] parts = c == null || c.text == null ? new String[0] : c.text.toString().split(";", -1);
		if (parts.length > part) {
			for (String n : parts[part].split(",")) {
				if (!n.isEmpty()) {
					out.add(Integer.parseInt(n));
				}
			}
		}
		return out;
	}

	/** The items whose bank slot is a potion kind's linked slot (the server's PotionStore.view). */
	public static java.util.Set<Integer> linked() {
		return InterfaceList.components[AcademyBankWorn.BANK] == (ui == null ? null : ui.all) ? shown(1) : java.util.Collections.emptySet();
	}

	private static void move(Component c, int x, int y) {
		c.x = c.baseX = x;
		c.y = c.baseY = y;
	}

	/** In the game loop, before the wheel can zoom (Protocol): the wheel, the arrows, the track and the thumb scroll the list. */
	public static void click() {
		if (ui == null || !wasOpen || barAt < AcademyOsrsUi.frame() - 1 || contentH <= listH) {
			dragging = false;
			return;
		}
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		int listX = barX - BAR_GAP - list.width;
		if (MouseWheel.wheelRotation != 0 && mx >= listX && mx < barX + 16 && my >= barY && my < barY + listH) {
			scroll += MouseWheel.wheelRotation * ROW;
			AcademyZoom.consumed = true;
		}
		int thumb = Math.max(10, listH * (listH - 32) / contentH);
		if (dragging) {
			if (Mouse.pressedButton == 0) {
				dragging = false;
			} else {
				scroll = (my - barY - 16 - thumb / 2) * (contentH - listH) / Math.max(1, listH - 32 - thumb);
			}
		}
		if (Mouse.clickButton == 1 && Mouse.clickTime != handledClick && !Cs1ScriptRunner.isMenuOpen
				&& Mouse.clickX >= barX && Mouse.clickX < barX + 16 && Mouse.clickY >= barY && Mouse.clickY < barY + listH) {
			handledClick = Mouse.clickTime;
			if (Mouse.clickY < barY + 16) {
				scroll -= ROW;
			} else if (Mouse.clickY >= barY + listH - 16) {
				scroll += ROW;
			} else {
				dragging = true;
			}
		}
		scroll = Math.max(0, Math.min(scroll, contentH - listH));
	}

	private AcademyPotionStore() {
	}
}
