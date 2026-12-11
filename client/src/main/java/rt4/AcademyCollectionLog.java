package rt4;

/**
 * academy: OSRS's collection log (its interface 621), drawn on 530's unused 764 (tutorial2_minimap tutorial, whose own
 * components are dropped) when the world opens it (the server's content.collectionlog.CollectionLogInterface), from the
 * Character Summary's Collections Logged box (AcademyDiary), where OSRS opens it. As OSRS's: the
 * stone window titled "Collection Log - obtained/total"; the tabs along the top (Bosses, Clues, Minigames, Other: this
 * world has no raids); the tab's categories down the left in striped rows, green when complete, the chosen one lit; on
 * the right the category's name, "Obtained: n/m" and its kill or completion counts over a rule, then its items six to
 * a row, the ones not yet obtained faded, a count over any obtained more than once. Both lists scroll. Layout and
 * colours are measured from the OSRS wiki's screenshot of the interface (500 x 314).
 *
 * The world chooses the tab and category (its clicks) and sends the texts; the client lays out from them: CATS is the
 * tab's categories as "name|state" joined by ";" (state 2 when complete), STATE "tab,category", ITEMS "id:count" joined
 * by ",", COUNTERS the count lines joined by "<br>", SOURCES (for the categories that have them: Slayer) each item's
 * source monsters as "id:names" joined by ";", shown after the item's name on its hover and in its menu.
 */
public final class AcademyCollectionLog {
	public static final int IFACE = 764;
	// the components the world handles or fills in (the server's content.collectionlog.CollectionLogInterface)
	static final int CLOSE = 0, TAB = 1, TITLE = 5, CATS = 6, STATE = 7, NAME = 8, OBTAINED = 9, COUNTERS = 10, ITEMS = 11, SOURCES = 12;
	static final int CAT = 20, CATEGORIES = 60, CELL = 80, CELLS = 200;
	private static final int START = CELL + CELLS;
	static final String[] TABS = {"Bosses", "Clues", "Minigames", "Other"};
	static final int W = 500, H = 314, X0 = (512 - W) / 2, Y0 = (334 - H) / 2;
	// OSRS's layout: tabs under the title; the list 182 wide with its scrollbar; the header 44 high over the item grid
	static final int TABS_Y = 36, TAB_H = 20, TAB_X = 6, TAB_GAP = 4, TAB_W = (W - 2 * TAB_X - (TABS.length - 1) * TAB_GAP) / TABS.length;
	static final int TOP = 56, BOTTOM = 307, LIST_X = 7, LIST_W = 182, ROW = 15, RIGHT_X = 205, RIGHT_W = W - 6 - RIGHT_X;
	static final int HEADER_H = 44, LINE_H = 13, GRID_X = 8, GRID_Y = 4, CELL_W = 42, CELL_H = 40, COLUMNS = 6;
	private static final int FADED = 160; // an item not yet obtained
	private static final int ROW_DARK = 0x483f33, ROW_LIGHT = 0x564c42, ROW_LIT = 0x70695f, ROW_HOVER = 0x625a4e;
	private static final int TAB_FILL = 0x28251e, TAB_LIT = 0x3e3529, TAB_EDGE = 0x5d5848, RULE = 0x585040;
	private static final int GREEN = 0x0dc10d, TAB_TEXT_LIT = 0xffa82f;
	private static final int FACE_WINDOW = 31300, FACE_TAB = 31301, FACE_TAB_LIT = 31302;
	private static final int CLOSE_X = 831, UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;

	/** The world's chat line for a first addition (the server's CollectionLog.MESSAGE) and whether it shows (All Settings, Chat). */
	static final String NOTICE = "New item added to your collection log:";
	static boolean notify = true;

	private static AcademyOsrsUi ui;
	private static Component closeFace, header, grid, list;
	private static final Component[] tabFace = new Component[TABS.length], tabText = new Component[TABS.length];
	private static final Component[] rowStripe = new Component[CATEGORIES], rowText = new Component[CATEGORIES];
	private static final Component[] items = new Component[CELLS], counts = new Component[3], rules = new Component[2];
	private static final Component[][] bars = new Component[2][]; // the list's scrollbar and the grid's
	private static String laidOut = "";
	private static int tab = -1, category = -1, categories, cells, listScroll, gridScroll, gridH;
	private static long handledClick;
	private static final int[] drag = {-1, -1};

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, 2 * CELLS + 2 * CATEGORIES + 80);
		build();
		ui.finish();
		laidOut = "";
		tab = category = -1;
	}

	private static void build() {
		Component root = ui.layer(null, 0, 0, 512, 334);
		Component back = ui.sprite(root, FACE_WINDOW, X0, Y0, W, H);
		ui.anchor(back);
		Component win = ui.layer(root, X0, Y0, W, H);
		Component title = ui.make(TITLE, win, 4, 0, 6, W, 22);
		style(title, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1);
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(CLOSE_X), W - 26, 10, 16, 16);
		ui.hit(CLOSE, win, W - 26, 10, 16, 16, "Close");
		for (int id : new int[] {CATS, STATE, ITEMS, COUNTERS, SOURCES}) {
			Component hidden = ui.make(id, win, 4, 0, 0, 0, 0);
			hidden.hidden = true;
			hidden.text = JagString.of("");
		}
		for (int i = 0; i < TABS.length; i++) {
			int x = TAB_X + i * (TAB_W + TAB_GAP);
			tabFace[i] = ui.sprite(win, FACE_TAB, x, TABS_Y, TAB_W, TAB_H);
			tabText[i] = ui.text(win, x, TABS_Y, TAB_W, TAB_H, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
			tabText[i].text = JagString.of(TABS[i]);
			ui.hit(TAB + i, win, x, TABS_Y, TAB_W, TAB_H, "View").optionBase = JagString.of("<col=ff9040>" + TABS[i]);
		}
		ui.rect(win, TAB_X, TOP - 1, W - 2 * TAB_X, 1, RULE);

		list = ui.layer(win, LIST_X, TOP, LIST_W, BOTTOM - TOP);
		for (int i = 0; i < CATEGORIES; i++) {
			rowStripe[i] = ui.rect(list, 0, i * ROW, LIST_W, ROW, i % 2 == 0 ? ROW_DARK : ROW_LIGHT);
			rowText[i] = ui.text(list, 3, i * ROW, LIST_W - 3, ROW, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 0);
			ui.hit(CAT + i, list, 0, i * ROW, LIST_W, ROW, "View");
		}
		bars[0] = scrollbar(win, LIST_X + LIST_W, TOP, BOTTOM - TOP);
		ui.rect(win, RIGHT_X - 1, TOP, 1, BOTTOM - TOP, 0x000001);

		header = ui.layer(win, RIGHT_X, TOP, RIGHT_W, HEADER_H);
		style(ui.make(NAME, header, 4, 8, 1, RIGHT_W - 8, 16), Sprites.b12FullId, AcademyOsrsUi.ORANGE, 0);
		style(ui.make(OBTAINED, header, 4, 8, 17, RIGHT_W - 8, LINE_H), Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0);
		for (int i = 0; i < counts.length; i++) {
			counts[i] = ui.text(header, 8, 17 + (i + 1) * LINE_H, RIGHT_W - 8, LINE_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0);
		}
		rules[0] = ui.rect(header, 0, HEADER_H - 2, RIGHT_W, 1, RULE);
		rules[1] = ui.rect(header, 0, HEADER_H, RIGHT_W, 1, RULE);

		grid = ui.layer(win, RIGHT_X, TOP + HEADER_H + 1, RIGHT_W - 16, BOTTOM - TOP - HEADER_H - 1);
		for (int i = 0; i < CELLS; i++) {
			items[i] = ui.item(grid, 0, 0);
			items[i].objId = -1;
			ui.hit(CELL + i, grid, 0, 0, 36, 32, "Check");
		}
		bars[1] = scrollbar(win, RIGHT_X + RIGHT_W - 16, TOP + HEADER_H + 1, BOTTOM - TOP - HEADER_H - 1);
	}

	private static void style(Component c, int font, int color, int halign) {
		c.font = font;
		c.color = color;
		c.halign = halign;
		c.valign = 1;
		c.shadowed = true;
		c.text = JagString.of("");
	}

	/** OSRS's v2 scrollbar at x, y: the track, the thumb's middle, top and bottom, the arrows. */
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

	/** The thumb for a view h high showing scrollY of content max. */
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

	/** The categories as the world sent them: names and states (2 complete). */
	static String[][] parseCategories(String cats) {
		if (cats.isEmpty()) {
			return new String[0][];
		}
		String[] parts = cats.split(";");
		String[][] out = new String[parts.length][];
		for (int i = 0; i < parts.length; i++) {
			int bar = parts[i].lastIndexOf('|');
			out[i] = bar < 0 ? new String[] {parts[i], "0"} : new String[] {parts[i].substring(0, bar), parts[i].substring(bar + 1)};
		}
		return out;
	}

	/** The items as the world sent them: id and count pairs. */
	static int[][] parseItems(String text) {
		if (text.isEmpty()) {
			return new int[0][];
		}
		String[] parts = text.split(",");
		int[][] out = new int[parts.length][];
		for (int i = 0; i < parts.length; i++) {
			int colon = parts[i].indexOf(':');
			out[i] = new int[] {Integer.parseInt(parts[i].substring(0, colon).trim()), Integer.parseInt(parts[i].substring(colon + 1).trim())};
		}
		return out;
	}

	private static String text(int id) {
		JagString t = ui.all[id].text;
		return t == null ? "" : t.toString();
	}

	/** Every frame the window is up: the layout when the world's texts change, the scrolls, hovers and faces. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		AcademyOsrsUi.face(FACE_WINDOW, W, H, AcademySeedVault::window);
		AcademyOsrsUi.face(FACE_TAB, TAB_W, TAB_H, s -> tabFace(s, TAB_FILL));
		AcademyOsrsUi.face(FACE_TAB_LIT, TAB_W, TAB_H, s -> tabFace(s, TAB_LIT));
		String state = text(STATE) + "#" + text(CATS) + "#" + text(ITEMS) + "#" + text(COUNTERS) + "#" + text(SOURCES);
		if (!state.equals(laidOut)) {
			laidOut = state;
			layout();
		}
		for (int i = 0; i < TABS.length; i++) {
			boolean lit = i == tab;
			tabFace[i].spriteId = lit ? FACE_TAB_LIT : FACE_TAB;
			tabText[i].color = lit ? TAB_TEXT_LIT : AcademyOsrsUi.ORANGE;
		}
		for (int i = 0; i < categories; i++) {
			rowStripe[i].color = i == category ? ROW_LIT : ui.over(ui.all[CAT + i]) ? ROW_HOVER : i % 2 == 0 ? ROW_DARK : ROW_LIGHT;
		}
		int listH = BOTTOM - TOP, listMax = categories * ROW;
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, listMax - listH)));
		list.scrollY = listScroll;
		list.scrollMaxV = Math.max(listMax, listH);
		thumb(bars[0], listScroll, listMax, listH);
		int viewH = grid.height, gridMax = gridH;
		gridScroll = Math.max(0, Math.min(gridScroll, Math.max(0, gridMax - viewH)));
		grid.scrollY = gridScroll;
		grid.scrollMaxV = Math.max(gridMax, viewH);
		thumb(bars[1], gridScroll, gridMax, viewH);
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
	}

	/** The rows, the header's count lines and the grid, from the world's texts. */
	private static void layout() {
		String[] sel = text(STATE).split(",");
		int newTab = sel.length == 2 ? Integer.parseInt(sel[0].trim()) : 0, newCategory = sel.length == 2 ? Integer.parseInt(sel[1].trim()) : 0;
		if (newTab != tab) {
			listScroll = 0;
		}
		if (newTab != tab || newCategory != category) {
			gridScroll = 0;
		}
		tab = newTab;
		category = newCategory;
		String[][] cats = parseCategories(text(CATS));
		categories = Math.min(cats.length, CATEGORIES);
		for (int i = 0; i < CATEGORIES; i++) {
			boolean shown = i < categories;
			rowStripe[i].hidden = rowText[i].hidden = ui.all[CAT + i].hidden = !shown;
			if (shown) {
				rowText[i].text = JagString.of(cats[i][0]);
				rowText[i].color = "2".equals(cats[i][1]) ? GREEN : AcademyOsrsUi.ORANGE;
				ui.all[CAT + i].optionBase = JagString.of("<col=ff9040>" + cats[i][0]);
			}
		}
		String[] lines = text(COUNTERS).isEmpty() ? new String[0] : text(COUNTERS).split("<br>");
		for (int i = 0; i < counts.length; i++) {
			counts[i].hidden = i >= lines.length;
			counts[i].text = JagString.of(i < lines.length ? lines[i] : "");
		}
		// the header grows a line for each count past the first, and the grid starts under it
		int headerH = HEADER_H + Math.max(0, Math.min(lines.length, counts.length) - 1) * LINE_H;
		resize(header, headerH);
		rules[0].y = rules[0].baseY = headerH - 2;
		rules[1].y = rules[1].baseY = headerH;
		int gridTop = TOP + headerH + 1, viewH = BOTTOM - gridTop;
		grid.y = grid.baseY = gridTop;
		resize(grid, viewH);
		bars[1][0].y = bars[1][0].baseY = gridTop + 16;
		resize(bars[1][0], viewH - 32);
		bars[1][4].y = bars[1][4].baseY = gridTop;
		bars[1][5].y = bars[1][5].baseY = gridTop + viewH - 16;

		int[][] objs = parseItems(text(ITEMS));
		java.util.Map<Integer, String> sources = new java.util.HashMap<>();
		for (String source : text(SOURCES).split(";")) {
			int colon = source.indexOf(':');
			if (colon > 0) {
				sources.put(Integer.parseInt(source.substring(0, colon).trim()), source.substring(colon + 1));
			}
		}
		cells = Math.min(objs.length, CELLS);
		for (int i = 0; i < CELLS; i++) {
			Component item = items[i], hit = ui.all[CELL + i];
			boolean shown = i < cells;
			item.hidden = hit.hidden = !shown;
			if (!shown) {
				continue;
			}
			int x = GRID_X + (i % COLUMNS) * CELL_W, y = GRID_Y + (i / COLUMNS) * CELL_H, count = objs[i][1];
			item.objId = objs[i][0];
			item.objCount = Math.max(1, count);
			item.objDrawText = count > 1;
			item.alpha = count > 0 ? 0 : FADED;
			item.x = item.baseX = hit.x = hit.baseX = x;
			item.y = item.baseY = hit.y = hit.baseY = y;
			String from = sources.get(objs[i][0]);
			hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(objs[i][0]) + (from == null ? "" : "<col=ffffff> (" + from + ")"));
		}
		gridH = GRID_Y + ((cells + COLUMNS - 1) / COLUMNS) * CELL_H;
	}

	private static void resize(Component c, int h) {
		c.height = c.baseHeight = h;
	}

	/** A tab: fill, a lighter edge along its top and sides, its top corners cut, as OSRS's. */
	private static void tabFace(SoftwareSprite s, int fill) {
		int w = s.width, h = s.height;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				boolean corner = y == 0 && (x == 0 || x == w - 1);
				boolean edge = y == 0 || x == 0 || x == w - 1;
				s.pixels[y * w + x] = corner ? 0 : edge ? TAB_EDGE : (y == 1 || x == 1 || x == w - 2) ? 0x494034 : fill;
			}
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

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll both lists. */
	public static void click() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all || !open()) {
			drag[0] = drag[1] = -1;
			return;
		}
		Component[] views = {list, grid};
		int[] maxes = {categories * ROW, gridH};
		for (int b = 0; b < 2; b++) {
			Component[] bar = bars[b];
			if (MouseWheel.wheelRotation != 0 && (ui.over(views[b]) || ui.over(bar[0]))) {
				scroll(b, MouseWheel.wheelRotation * (b == 0 ? ROW * 3 : CELL_H));
				AcademyZoom.consumed = true;
			}
			if (drag[b] >= 0) {
				if (Mouse.pressedButton == 0) {
					drag[b] = -1;
				} else {
					int free = bar[0].height - bar[1].height, viewH = views[b].height;
					if (free > 0 && maxes[b] > viewH) {
						int along = Mouse.lastMouseY - drag[b] - ui.screenY(bar[0]);
						set(b, along * (maxes[b] - viewH) / free);
					}
				}
			}
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		int mx = Mouse.clickX, my = Mouse.clickY;
		for (int b = 0; b < 2; b++) {
			Component[] bar = bars[b];
			int step = b == 0 ? ROW * 3 : CELL_H;
			if (ui.at(bar[4], mx, my)) {
				scroll(b, -step);
			} else if (ui.at(bar[5], mx, my)) {
				scroll(b, step);
			} else if (ui.at(bar[1], mx, my)) {
				drag[b] = my - ui.screenY(bar[1]);
			} else if (ui.at(bar[0], mx, my)) {
				scroll(b, my < ui.screenY(bar[1]) ? -views[b].height : views[b].height);
			} else {
				continue;
			}
			handledClick = Mouse.clickTime;
			return;
		}
	}

	private static void scroll(int b, int by) {
		set(b, (b == 0 ? listScroll : gridScroll) + by);
	}

	private static void set(int b, int to) {
		if (b == 0) {
			listScroll = Math.max(0, to);
		} else {
			gridScroll = Math.max(0, to);
		}
	}

	private AcademyCollectionLog() {
	}
}
