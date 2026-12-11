package rt4;

/**
 * academy: the seed box as OSRS's seed vault (the Farming Guild's, its interface 631), drawn on 530's unused 766
 * (TUTORIAL2_DEATH, whose own components are dropped) when the world opens it (the server's content.slayer.SeedBoxInterface),
 * the store side panel (665) beside it for the inventory's Deposit-N. As OSRS's: the stone window, titled Seed Box as the item is;
 * on the left the category list (rows striped, a click scrolls the list to the category); on the right the seeds under
 * a header and rule for each category, five to a row with the count over the seed and its name under it, scrolled by
 * the wheel, the arrows, the track or the thumb; along the bottom 1 / 5 / 10 / X / All (the left click on both sides,
 * VARP_QTY, the world's), Search (the client's own: a chat-line prompt that filters the list as you type) and Deposit
 * All from Inventory. Layout and colours are measured from the OSRS wiki's screenshot (its window is 500 wide; its
 * height is the main area's less 20, 314 here, as OSRS's fixed mode). In resizable mode the title band moves it and the
 * bottom-right corner resizes it (AcademyResize), from that size up to the canvas's: the list takes the extra room, as many
 * seeds to a row as fit and more rows in view.
 *
 * The world sends the seeds as one container (KEY) in category order and the categories as "name:first slot" pairs in
 * the hidden text CATS; the client lays everything out from those.
 */
public final class AcademySeedVault {
	public static final int IFACE = 766, SIDE = 665;
	// the components the world handles or fills in (the server's content.slayer.SeedBoxInterface)
	static final int CLOSE = 32, QTY = 33, SEARCH = 38, DEPOSIT = 39, CATS = 40, CELL = 100, CELLS = 120; // QTY..QTY+4
	private static final int CATEGORY = 41, CATEGORIES = 12; // the category rows: the client's own clicks
	private static final int START = CELL + CELLS, KEY = 766, VARP_QTY = 3494;
	static final String TITLE = "Seed Box"; // the item's name, not OSRS's Seed Vault
	static final int W = 500, H = 314, X0 = (512 - W) / 2, Y0 = (334 - H) / 2;
	private static final String[] QTYS = {"1", "5", "10", "X", "All"};
	// OSRS's layout (631): the content 36 down and 10 in; the left panel 134 wide (its scrollbar the last 16), the right 345
	private static final int TOP = 36, LEFT_X = 10, LEFT_W = 118, CONTENT_H = H - 46, RIGHT_X = 145, LIST_W = 329;
	private static final int LIST_H = CONTENT_H - 40, BAR_Y = TOP + CONTENT_H - 40, ROW = 20, CELL_W = 65;
	private static final int HEADER_H = 42, RULE_Y = 27, NAME_Y = 33, NAME_W = 55; // OSRS wraps a name at about 55 px
	private static final int FACE_WINDOW = 29920, FACE_BUTTON = 29921;
	// OSRS sprites: the stone close button and its hovered face; the scrollbar's arrows, thumb and track; Search, Deposit All
	private static final int CLOSE_X = 831, UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	private static final int SEARCH_ICON = 1043, DEPOSIT_ICON = 1041;
	private static final int RULE = 0x3e3529, BAR_LINE = 0x333333;
	private static final int STRIPE_DARK = 226, STRIPE_LIGHT = 252; // black at these transparencies: OSRS's row stripes

	private static AcademyOsrsUi ui;
	private static Component root, back, win, title, left, list, closeFace, barLine;
	private static final java.util.List<Component> bottomRow = new java.util.ArrayList<>(), deposit = new java.util.ArrayList<>();
	// the size as the corner drag left it (held for the session, as the offset is), and as the components are laid out
	static final AcademyResize size = new AcademyResize(W, H);
	private static int shownW = W, shownH = H, listW = LIST_W, listH = LIST_H, panelH = CONTENT_H;
	private static final Component[] rowStripe = new Component[CATEGORIES], rowText = new Component[CATEGORIES];
	private static final Component[] headers = new Component[CATEGORIES], rules = new Component[CATEGORIES];
	private static final Component[] items = new Component[CELLS], names = new Component[CELLS];
	private static final Component[] labels = new Component[QTYS.length];
	private static final Component[][] bars = new Component[2][]; // the right list's scrollbar and the left one's
	private static final int[] sectionY = new int[CATEGORIES];
	private static String[] categoryNames = new String[0];
	private static String laidOut = "";
	static String filter = "";
	private static int scroll, contentH, drag = -1;
	private static long handledClick;
	private static boolean wasOpen;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, 4 * CELLS + 100);
		bottomRow.clear();
		deposit.clear();
		build();
		ui.finish();
		shownW = W; // built at the first size: update() lays it out at the size held
		shownH = H;
		listW = LIST_W;
		listH = LIST_H;
		panelH = CONTENT_H;
		wasOpen = false; // the window is decoded again each time it opens: lay these components out afresh
		laidOut = "";
	}

	private static void build() {
		root = ui.layer(null, 0, 0, 512, 334);
		back = ui.sprite(root, FACE_WINDOW, X0, Y0, W, H);
		ui.anchor(back);
		win = ui.layer(root, X0, Y0, W, H);
		title = ui.text(win, 0, 6, W, 22, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1);
		title.text = JagString.of(TITLE);
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(CLOSE_X), W - 26, 10, 16, 16);
		ui.hit(CLOSE, win, W - 26, 10, 16, 16, "Close");
		Component cats = ui.make(CATS, win, 4, 0, 0, 0, 0);
		cats.hidden = true;
		cats.text = JagString.of("");

		left = ui.layer(win, LEFT_X, TOP, LEFT_W, CONTENT_H);
		for (int i = 0; i < CATEGORIES; i++) {
			rowStripe[i] = ui.rect(left, 0, i * ROW, LEFT_W, ROW, 0);
			rowStripe[i].alpha = i % 2 == 0 ? STRIPE_DARK : STRIPE_LIGHT;
			rowText[i] = ui.text(left, 5, i * ROW, LEFT_W - 5, ROW, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 0);
			ui.hit(CATEGORY + i, left, 0, i * ROW, LEFT_W, ROW, "View");
		}
		bars[1] = scrollbar(win, LEFT_X + LEFT_W, TOP, CONTENT_H);

		list = ui.layer(win, RIGHT_X, TOP, LIST_W, LIST_H);
		for (int i = 0; i < CATEGORIES; i++) {
			headers[i] = ui.text(list, 6, 0, 300, 22, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 0);
			rules[i] = ui.rect(list, 2, 0, LIST_W - 4, 2, RULE);
		}
		for (int i = 0; i < CELLS; i++) {
			items[i] = ui.item(list, 0, 0);
			names[i] = ui.text(list, 0, 0, NAME_W, 40, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1);
			names[i].valign = 0;
			ui.hit(CELL + i, list, 0, 0, 36, 32, "Withdraw-1", "Withdraw-5", "Withdraw-10", "Withdraw-X", "Withdraw-All", "Examine");
		}
		bars[0] = scrollbar(win, RIGHT_X + LIST_W, TOP, LIST_H);

		barLine = ui.rect(win, RIGHT_X, BAR_Y, W - 10 - RIGHT_X, 1, BAR_LINE);
		for (int i = 0; i < QTYS.length; i++) {
			int x = RIGHT_X + 45 + i * 40;
			bottomRow.add(ui.sprite(win, FACE_BUTTON, x, BAR_Y + 5, 30, 30));
			labels[i] = ui.text(win, x, BAR_Y + 5, 30, 30, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1);
			labels[i].text = JagString.of(QTYS[i]);
			bottomRow.add(labels[i]);
			bottomRow.add(ui.hit(QTY + i, win, x, BAR_Y + 5, 30, 30, "Default quantity: " + QTYS[i]));
		}
		button(win, SEARCH, RIGHT_X + 255, SEARCH_ICON, "Search", bottomRow);
		button(win, DEPOSIT, W - 10 - 10 - 30, DEPOSIT_ICON, "Deposit All from Inventory", deposit);
	}

	private static void button(Component win, int id, int x, int icon, String op, java.util.List<Component> into) {
		into.add(ui.sprite(win, FACE_BUTTON, x, BAR_Y + 5, 30, 30));
		into.add(ui.sprite(win, AcademyOsrsUi.osrs(icon), x, BAR_Y + 5 + 4, 29, 22));
		into.add(ui.hit(id, win, x, BAR_Y + 5, 30, 30, op));
	}

	/**
	 * The window at the size held, from the size it is laid out at: the frame, the list and its scrollbar take the
	 * change; Close and Deposit All keep to the right edge, the bottom bar to the bottom; the category panel grows down.
	 */
	private static void resize() {
		int dw = size.w - shownW, dh = size.h - shownH;
		shownW = size.w;
		shownH = size.h;
		listW += dw;
		listH += dh;
		panelH += dh;
		for (Component c : new Component[] {root, back, win, list}) {
			grow(c, dw, dh);
		}
		grow(title, dw, 0);
		grow(barLine, dw, 0);
		grow(left, 0, dh);
		for (Component c : new Component[] {closeFace, ui.all[CLOSE]}) {
			shift(c, dw, 0);
		}
		for (Component c : bars[0]) {
			shift(c, dw, 0);
		}
		for (Component[] bar : bars) {
			grow(bar[0], 0, dh); // the track; the thumb follows it each frame
			shift(bar[5], 0, dh); // the down arrow
		}
		shift(barLine, 0, dh);
		for (Component c : bottomRow) {
			shift(c, 0, dh);
		}
		for (Component c : deposit) {
			shift(c, dw, dh);
		}
		Component.sprites.remove(FACE_WINDOW); // the frame is painted again at the new size
		laidOut = ""; // the seeds reflow to the new width
	}

	private static void grow(Component c, int dw, int dh) {
		c.width = c.baseWidth += dw;
		c.height = c.baseHeight += dh;
	}

	private static void shift(Component c, int dx, int dy) {
		c.x = c.baseX += dx;
		c.y = c.baseY += dy;
	}

	/** OSRS's v2 scrollbar at x, y: the track, the thumb's top, middle and bottom, the arrows. */
	private static Component[] scrollbar(Component parent, int x, int y, int h) {
		Component track = ui.sprite(parent, AcademyOsrsUi.osrs(TRACK), x, y + 16, 16, h - 32);
		track.spriteTiling = true;
		Component middle = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_MIDDLE), x, y + 16, 16, h - 32);
		middle.spriteTiling = true;
		Component top = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_TOP), x, y + 16, 16, 5);
		Component bottom = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_BOTTOM), x, y + h - 21, 16, 5);
		Component up = ui.sprite(parent, AcademyOsrsUi.osrs(UP), x, y, 16, 16);
		Component down = ui.sprite(parent, AcademyOsrsUi.osrs(DOWN), x, y + h - 16, 16, 16);
		return new Component[] {track, middle, top, bottom, up, down};
	}

	/** The thumb for a view of h (the track h - 32) showing scrollY of max. */
	private static void thumb(Component[] bar, int scrollY, int max, int h) {
		int track = h - 32, y0 = bar[0].y;
		int th = max <= h ? track : Math.max(10, track * h / max);
		int ty = max <= h ? y0 : y0 + scrollY * (track - th) / (max - h);
		bar[1].y = bar[1].baseY = ty;
		bar[1].height = bar[1].baseHeight = th;
		bar[2].y = bar[2].baseY = ty;
		bar[3].y = bar[3].baseY = ty + th - 5;
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	static boolean open() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IFACE) {
				return true;
			}
		}
		return false;
	}

	// in resizable mode a press on the title band (short of Close) drags the window: AcademyBank.move moves 746:6, the main
	// window area, by this offset while the vault is open, and widens it by the size's growth; it holds for the session,
	// as the bank's does. A press on the bottom-right corner resizes the window (size), up to the canvas.
	static int offsetX, offsetY;
	private static int lastX, lastY;
	private static boolean pressed, moving;

	/** Each frame the vault is open in resizable mode, with the area's place as the layout put it. */
	static void drag(int layoutX, int layoutY) {
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		boolean down = Mouse.pressedButton == 1;
		int x = layoutX + offsetX + X0, y = layoutY + offsetY + Y0;
		if (down && !pressed) { // a new press: on the title band?
			moving = mx >= x && mx < x + size.w - 30 && my >= y && my < y + 28;
			lastX = mx;
			lastY = my;
		}
		size.drag(down && !pressed, x + size.w, y + size.h, GameShell.canvasWidth, GameShell.canvasHeight);
		pressed = down;
		if (!down) {
			moving = false;
		} else if (moving) {
			offsetX += mx - lastX;
			offsetY += my - lastY;
			lastX = mx;
			lastY = my;
		}
		// the title band stays on the canvas
		offsetX = Math.max(-layoutX - X0 - size.w + 120, Math.min(GameShell.canvasWidth - layoutX - X0 - 120, offsetX));
		offsetY = Math.max(-layoutY - Y0, Math.min(GameShell.canvasHeight - layoutY - Y0 - 28, offsetY));
	}

	/** Every frame the window is up: the layout when the seeds, categories or search change, the scroll, the faces. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		boolean open = open();
		if (open != wasOpen) {
			wasOpen = open;
			filter = "";
			scroll = 0;
			laidOut = "";
			if (!open && AcademyPrompt.isOpen() && searching) {
				AcademyPrompt.close();
			}
		}
		if (!open) {
			return;
		}
		if (size.w != shownW || size.h != shownH) {
			resize();
		}
		AcademyOsrsUi.face(FACE_WINDOW, size.w, size.h, AcademySeedVault::window);
		AcademyOsrsUi.face(FACE_BUTTON, 30, 30, s -> AcademyOsrsUi.stoneButton(s, 913, -1));
		String state = state();
		if (!state.equals(laidOut)) {
			laidOut = state;
			layout();
		}
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - listH)));
		list.scrollY = scroll;
		list.scrollMaxV = Math.max(contentH, listH);
		thumb(bars[0], scroll, contentH, listH);
		thumb(bars[1], 0, categoryNames.length * ROW, panelH);
		int qty = VarpDomain.varp[VARP_QTY];
		for (int i = 0; i < labels.length; i++) {
			labels[i].color = qty == i ? AcademyOsrsUi.WHITE : AcademyOsrsUi.ORANGE;
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
	}

	/** What the layout depends on: the seeds and their counts, the categories, the search. */
	private static String state() {
		StringBuilder b = new StringBuilder(filter).append('|').append(ui.all[CATS].text);
		for (int i = 0; i < CELLS; i++) {
			int obj = Inv.getItemType(KEY, i);
			if (obj < 0) {
				break;
			}
			b.append('|').append(obj).append('x').append(Inv.getItemCount(KEY, i));
		}
		return b.toString();
	}

	/** The categories as the world sent them: names, and each one's first slot (then the end). */
	static int[] parse(String cats, java.util.List<String> namesOut) {
		java.util.List<Integer> starts = new java.util.ArrayList<>();
		for (String pair : cats.split(",")) {
			int colon = pair.lastIndexOf(':');
			if (colon > 0) {
				namesOut.add(pair.substring(0, colon));
				starts.add(Integer.parseInt(pair.substring(colon + 1).trim()));
			}
		}
		int[] out = new int[starts.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = starts.get(i);
		}
		return out;
	}

	/** As many seeds to a row as a list w wide fits: five at the first size. */
	static int columns(int w) {
		return Math.max(1, w / CELL_W);
	}

	/** The list as OSRS lays it out: per category a header and rule, then rows of seeds (five at the first size); a row as tall as its longest name. */
	private static void layout() {
		java.util.List<String> cats = new java.util.ArrayList<>();
		int[] starts = parse(String.valueOf(ui.all[CATS].text), cats);
		int count = 0;
		while (count < CELLS && Inv.getItemType(KEY, count) >= 0) {
			count++;
		}
		categoryNames = cats.toArray(new String[0]);
		for (int i = 0; i < CATEGORIES; i++) {
			boolean shown = i < categoryNames.length;
			rowStripe[i].hidden = rowText[i].hidden = ui.all[CATEGORY + i].hidden = !shown;
			if (shown) {
				rowText[i].text = JagString.of(categoryNames[i]);
				ui.all[CATEGORY + i].optionBase = JagString.of("<col=ff9040>" + categoryNames[i]);
			}
			headers[i].hidden = rules[i].hidden = true;
		}
		for (int i = 0; i < CELLS; i++) {
			items[i].hidden = names[i].hidden = ui.all[CELL + i].hidden = true;
		}
		String want = filter.toLowerCase();
		int y = 0, cols = columns(listW);
		for (int c = 0; c < categoryNames.length && c < CATEGORIES; c++) {
			int from = starts[c], to = c + 1 < starts.length ? starts[c + 1] : count;
			java.util.List<Integer> shown = new java.util.ArrayList<>();
			for (int slot = from; slot < to && slot < count; slot++) {
				if (want.isEmpty() || AcademyOsrsUi.name(Inv.getItemType(KEY, slot)).toString().toLowerCase().contains(want)) {
					shown.add(slot);
				}
			}
			sectionY[c] = y;
			if (shown.isEmpty()) {
				continue;
			}
			headers[c].hidden = rules[c].hidden = false;
			headers[c].text = JagString.of(categoryNames[c]);
			move(headers[c], 6, y + 2);
			move(rules[c], 2, y + RULE_Y);
			rules[c].width = rules[c].baseWidth = listW - 4;
			y += HEADER_H;
			for (int r = 0; r * cols < shown.size(); r++) {
				int lines = 1;
				for (int k = r * cols; k < Math.min(shown.size(), r * cols + cols); k++) {
					int slot = shown.get(k), x = (k % cols) * CELL_W;
					int obj = Inv.getItemType(KEY, slot);
					Component item = items[slot], name = names[slot], hit = ui.all[CELL + slot];
					item.objId = obj;
					item.objCount = Inv.getItemCount(KEY, slot);
					JagString n = AcademyOsrsUi.name(obj);
					name.text = n;
					hit.optionBase = JagString.of("<col=ff9040>" + n);
					move(item, x + 14, y);
					move(hit, x + 14, y);
					move(name, x + (CELL_W - NAME_W) / 2, y + NAME_Y);
					item.hidden = name.hidden = hit.hidden = false;
					if (Fonts.p11Full != null) {
						lines = Math.max(lines, Fonts.p11Full.getParagraphLineCount(n, NAME_W));
					}
				}
				y += 22 + 20 * lines;
			}
		}
		contentH = y;
	}

	private static void move(Component c, int x, int y) {
		c.x = c.baseX = x;
		c.y = c.baseY = y;
	}

	/** A category row's View (scroll to it) or Search: the client's own; true if it was one. */
	public static boolean doAction(int i) {
		int component = MiniMenu.intArgs2[i];
		if (ui == null || component >>> 16 != IFACE) {
			return false;
		}
		int child = component & 0xFFFF;
		if (child >= CATEGORY && child < CATEGORY + CATEGORIES) {
			scroll = sectionY[child - CATEGORY];
			return true;
		}
		if (child == SEARCH) {
			search();
			return true;
		}
		return false;
	}

	private static boolean searching;

	/** OSRS's search: a prompt on the chat line that filters the list as you type; Search again clears it. */
	private static void search() {
		if (searching || !filter.isEmpty()) {
			filter = "";
			searching = false;
			if (AcademyPrompt.isOpen()) {
				AcademyPrompt.close();
			}
			return;
		}
		searching = true;
		AcademyPrompt.open("Show seeds whose names contain the following text:", "", v -> filter = v, () -> searching = false, v -> {
			filter = v;
			scroll = 0;
		});
	}

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll the list. */
	public static void click() {
		if (ui == null || !wasOpen || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		Component[] bar = bars[0];
		if (MouseWheel.wheelRotation != 0 && (ui.over(list) || ui.over(bar[0]))) {
			scroll += MouseWheel.wheelRotation * 45;
			AcademyZoom.consumed = true;
		}
		if (drag >= 0) {
			if (Mouse.pressedButton == 0) {
				drag = -1;
			} else {
				dragTo(Mouse.lastMouseY - drag);
			}
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		int mx = Mouse.clickX, my = Mouse.clickY;
		if (ui.at(bar[4], mx, my)) {
			scroll -= 45;
		} else if (ui.at(bar[5], mx, my)) {
			scroll += 45;
		} else if (ui.at(bar[1], mx, my)) {
			drag = my - ui.screenY(bar[1]);
		} else if (ui.at(bar[0], mx, my)) {
			scroll += my < ui.screenY(bar[1]) ? -listH : listH;
		} else {
			return;
		}
		handledClick = Mouse.clickTime;
	}

	/** The thumb's top dragged to screen y. */
	private static void dragTo(int y) {
		Component track = bars[0][0], middle = bars[0][1];
		int free = track.height - middle.height;
		if (free > 0 && contentH > listH) {
			int along = y - ui.screenY(track);
			scroll = Math.max(0, Math.min(contentH - listH, along * (contentH - listH) / free));
		}
	}

	/** After the menu is sorted (AcademyMenu): the chosen quantity's Withdraw-N (the vault) or Deposit-N (the side panel). */
	public static void swapQuantity() {
		int top = MiniMenu.size - 1;
		int component = MiniMenu.intArgs2[top] >>> 16;
		if (component != IFACE && component != SIDE) {
			return;
		}
		String verb = component == IFACE ? "Withdraw-" : "Deposit-";
		int qty = VarpDomain.varp[VARP_QTY];
		if (!MiniMenu.ops[top].toString().startsWith(verb) || qty < 0 || qty >= QTYS.length) {
			return;
		}
		String want = verb + QTYS[qty];
		for (int i = top - 1; i >= 0; i--) {
			if (MiniMenu.intArgs2[i] == MiniMenu.intArgs2[top] && MiniMenu.intArgs1[i] == MiniMenu.intArgs1[top] && MiniMenu.ops[i].toString().equals(want)) {
				AcademyMenu.promote(i);
				return;
			}
		}
	}

	/** The stone window (OSRS's v2 borders; AcademyCollectionLog's too), its backing tiled from 1, 1 as OSRS's, the rule under the title at 15. */
	static void window(SoftwareSprite s) {
		int w = s.width, h = s.height;
		AcademyOsrsUi.backing(s, 1);
		for (int x = 32; x < w - 32; x += 32) {
			AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(820), x, -13, w - 32, h);
			AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(822), x, h - 20, w - 32, h);
		}
		for (int y = 32; y < h - 32; y += 32) {
			AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(821), -13, y, w, h - 32);
			AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(823), w - 20, y, w, h - 32);
		}
		for (int x = 11; x < w - 11; x += 32) {
			AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(828), x, 15, w - 11, h);
		}
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(824), 0, 0);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(825), w - 32, 0);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(826), 0, h - 32);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(827), w - 32, h - 32);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(829), 0, 17);
		AcademyOsrsUi.blit(s, AcademyOsrsUi.piece(830), w - 32, 17);
	}

	private AcademySeedVault() {
	}
}
