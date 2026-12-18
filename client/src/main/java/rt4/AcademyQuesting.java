package rt4;

/**
 * academy: the Questing world's windows (the server's content.minigame.questing.QuestingWindow), drawn on 530's unused 767 (its
 * own components dropped) to the approved mockups: quest select (b), kit select Standard (c1) and Open
 * (c2), the leaderboard (e) and a run's kit (e2), and the reward shop's two tabs (f, f2). One window frame, laid out
 * page by page from two texts the world sends: HEAD (the page and its header fields, split by "|") and DATA (its rows,
 * split by "~", each row's fields by "|", its kind first). The layout is redone when either text changes; buttons and
 * tabs light under the mouse each frame. Clickable parts are layers whose ids the world knows (CLOSE..RESULT); a list
 * that can outgrow its panel (the quests, the board, the builds) scrolls in a layer of its own with 530's scrollbar
 * and the wheel.
 *
 * Geometry and colours are the mockups' (their drawing script, mock.py, measured against the game's own windows):
 * OSRS's steel window (AcademyOsrsUi.window), sunk panels in 0x2b2620 with a two-tone rule, cells in 0x3e3529, a selected
 * row in 0x5a4f3e, OSRS's button faces 812 (813 lit or selected), text placed by its baseline in the 530 fonts.
 */
public final class AcademyQuesting {
	public static final int IFACE = 767;
	// the world's ids (the server's QuestingWindow)
	static final int CLOSE = 1, HEAD = 2, DATA = 3, TAB = 220, FILTER = 224, INFO = 230, SHOP = 231, SETUP = 232, BOARD = 233, START = 234,
		BACK = 235, LOAD = 236, SAVE = 237, COPY = 238, SEARCH = 239, ABANDON = 240, ROW = 300, ROWS = 200, WORN = 500, CARRIED = 520, RESULT = 550, RESULTS = 4;
	static final int SELECT = 0, STANDARD = 1, OPEN = 2, BOARD_PAGE = 3, RUN = 4, SHOP_PAGE = 5;
	private static final int FIRST = 600;
	// each page's window size (mock.py)
	static final int[][] SIZE = {{488, 370}, {488, 325}, {660, 476}, {600, 400}, {660, 476}, {640, 470}};
	static final int ORANGE = 0xff981f, WHITE = 0xffffff, YELLOW = 0xffff00, GREY = 0x9f9f9f, QGREEN = 0x0dc10d, QRED = 0xff0000, SOFTRED = 0xff6060,
		TEAL = 0x3fd5c4, PANEL = 0x2b2620, CELL = 0x3e3529, SEL = 0x5a4f3e, HOVER = 0x4a4134, RULE_OUTER = 0x2e2b23, RULE_INNER = 0x726451;
	// faces composed here, by kind and size, from this id on
	private static final int FACE_BASE = 33100;
	private static final java.util.Map<String, Integer> faceIds = new java.util.HashMap<>();
	// the skills' icons (sprites/skills, mapped in sprites.json), by 530's skill name
	private static final java.util.Map<String, Integer> SKILL_ICON = new java.util.HashMap<>();
	static {
		String[] names = {"Attack", "Strength", "Defence", "Ranged", "Prayer", "Magic", "Hitpoints", "Agility", "Herblore", "Thieving", "Crafting", "Fletching",
			"Mining", "Smithing", "Fishing", "Cooking", "Firemaking", "Woodcutting", "Runecrafting", "Slayer", "Farming"};
		for (int i = 0; i < names.length; i++) {
			SKILL_ICON.put(names[i], 197 + i);
		}
		SKILL_ICON.put("Hunter", 220);
		SKILL_ICON.put("Construction", 221);
	}
	/** OSRS's worn slot places (AcademyOsrsUi.SLOTS) by 530's equipment slot. */
	private static final java.util.Map<Integer, int[]> SLOT = new java.util.HashMap<>();
	static {
		for (int[] s : AcademyOsrsUi.SLOTS) {
			SLOT.put(s[0], s);
		}
	}

	private static AcademyOsrsUi ui;
	private static Component root, win, back, title, closeFace, list, list2;
	private static AcademyListBar bar, bar2;
	private static final Pool winPool = new Pool(), listPool = new Pool(), list2Pool = new Pool();
	private static String laidHead = "", laidData = "";
	private static int page = -1;
	/** The buttons and tabs laid out: their face, their hit, and whether selected. */
	private static final java.util.List<Object[]> buttons = new java.util.ArrayList<>();

	/** Components of one parent handed out in order as a page is laid out; the rest hidden. */
	static final class Pool {
		Component parent;
		final java.util.List<Component> texts = new java.util.ArrayList<>(), items = new java.util.ArrayList<>(), sprites = new java.util.ArrayList<>(),
			rects = new java.util.ArrayList<>();
		int t, i, s, r;
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], FIRST, 2200);
		laidHead = laidData = ""; // a new decode (after a login) has none of the last layout
		page = -1;
		build();
		ui.finish();
	}

	private static void build() {
		root = ui.layer(null, 0, 0, 0, 0);
		root.dynamicWidthValue = 1; // the parent's size: the window is centred in it each frame
		root.dynamicHeightValue = 1;
		win = ui.layer(root, 0, 0, 488, 370);
		back = ui.sprite(win, -1, 0, 0, 488, 370);
		ui.anchor(back);
		title = ui.text(win, 0, 7, 488, 20, Sprites.b12FullId, ORANGE, 1);
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(AcademyOsrsUi.CLOSE), 455, 6, 26, 23);
		ui.hit(CLOSE, win, 455, 6, 26, 23, "Close");
		Component head = ui.make(HEAD, root, 4, 0, 0, 0, 0);
		head.hidden = true;
		head.text = JagString.of("");
		Component data = ui.make(DATA, root, 4, 0, 0, 0, 0);
		data.hidden = true;
		data.text = JagString.of("");
		for (int i = 0; i < 4; i++) {
			ui.hit(TAB + i, win, 0, 0, 0, 0, "Select");
		}
		for (int i = 0; i < 3; i++) {
			ui.hit(FILTER + i, win, 0, 0, 0, 0, "Show");
		}
		String[] labels = {"Info", "Reward Shop", "Set Up Speedrun", "Leaderboard", "Start run", "Back", "Load", "Save current", "Copy kit", "Search", "Abandon run"};
		for (int i = 0; i < labels.length; i++) {
			ui.hit(INFO + i, win, 0, 0, 0, 0, labels[i]);
		}
		// draw order is array order: the window's panels, then the lists over them, then the window's items and texts
		back(winPool, win, 70, 30);
		list = ui.layer(win, 0, 0, 0, 0);
		list2 = ui.layer(win, 0, 0, 0, 0);
		bar = new AcademyListBar(ui, win, list);
		bar2 = new AcademyListBar(ui, win, list2);
		for (int i = 0; i < ROWS; i++) {
			ui.hit(ROW + i, win, 0, 0, 0, 0, "Select");
		}
		for (int i = 0; i < 14; i++) {
			ui.hit(WORN + i, win, 0, 0, 36, 32, "Remove");
		}
		for (int i = 0; i < 28; i++) {
			ui.hit(CARRIED + i, win, 0, 0, 36, 32, "Remove");
		}
		for (int i = 0; i < RESULTS; i++) {
			ui.hit(RESULT + i, win, 0, 0, 36, 32, "Add", "Wear");
		}
		ui.padTo(FIRST);
		front(winPool, win, 140, 70);
		back(listPool, list, 4, 60);
		front(listPool, list, 420, 220);
		back(list2Pool, list2, 12, 12);
		front(list2Pool, list2, 40, 4);
	}

	/** A pool's panels and fills, made first so they draw under what is on them; a new decode's components only. */
	private static void back(Pool p, Component parent, int sprites, int rects) {
		p.parent = parent;
		p.sprites.clear();
		p.rects.clear();
		for (int k = 0; k < sprites; k++) {
			p.sprites.add(ui.sprite(parent, -1, 0, 0, 0, 0));
		}
		for (int k = 0; k < rects; k++) {
			p.rects.add(ui.rect(parent, 0, 0, 0, 0, 0));
		}
	}

	/** A pool's items and texts, over its panels. */
	private static void front(Pool p, Component parent, int texts, int items) {
		p.texts.clear();
		p.items.clear();
		for (int k = 0; k < items; k++) {
			p.items.add(ui.item(parent, 0, 0));
		}
		for (int k = 0; k < texts; k++) {
			p.texts.add(ui.text(parent, 0, 0, 0, 0, Sprites.p11FullId, WHITE, 0));
		}
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** Whether the window is up. */
	static boolean open() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all || page < 0 || win.hidden) {
			return false;
		}
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IFACE) {
				return true;
			}
		}
		return false;
	}

	/** The component 767 is open in (the main area), or null. */
	private static Component parentOf() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IFACE) {
				return InterfaceList.getComponent((int) p.key);
			}
		}
		return null;
	}

	/** The window's size while it is up (AcademyBank.move grows resizable mode's main area to hold it: 530's is 512 x 334), else null. */
	static int[] size() {
		return open() ? SIZE[page] : null;
	}

	// ---- the texts the world sends ----

	/** A text's rows: split by "~", empty rows dropped. */
	static java.util.List<String[]> rows(String data) {
		java.util.List<String[]> out = new java.util.ArrayList<>();
		for (String r : data.split("~")) {
			if (!r.isEmpty()) {
				out.add(fields(r));
			}
		}
		return out;
	}

	/** A row's fields, split by "|" (empty ones kept). */
	static String[] fields(String row) {
		return row.split("\\|", -1);
	}

	static String field(String[] f, int i) {
		return i < f.length ? f[i] : "";
	}

	static int number(String s, int fallback) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** Every frame the window is up: the layout when the world's texts changed, the lit buttons, the window's place. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		String head = String.valueOf(ui.all[HEAD].text), data = String.valueOf(ui.all[DATA].text);
		if (head.isEmpty()) {
			win.hidden = true;
			return;
		}
		win.hidden = false;
		if (!head.equals(laidHead) || !data.equals(laidData)) {
			laidHead = head;
			laidData = data;
			layout(fields(head), rows(data));
		}
		int[] size = SIZE[Math.max(0, page)];
		Component holder = parentOf();
		if (holder != null) { // the area the window is open in, as AcademyBank.move sized it this frame
			root.width = root.baseWidth = holder.width;
			root.height = root.baseHeight = holder.height;
		}
		win.x = win.baseX = Math.max(0, (root.width - size[0]) / 2);
		win.y = win.baseY = Math.max(0, (root.height - size[1]) / 2 - 20);
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? AcademyOsrsUi.CLOSE + 1 : AcademyOsrsUi.CLOSE);
		bar.update(list.x + list.width);
		bar2.update(list2.x + list2.width);
		for (Object[] b : buttons) {
			Component face = (Component) b[0];
			boolean lit = (Boolean) b[2] || ui.over((Component) b[1]);
			face.spriteId = buttonFace(face.width, face.height, lit);
			((Component) b[3]).color = (Boolean) b[2] || (Boolean) b[4] ? WHITE : ORANGE;
		}
	}

	/** In the game loop, before the wheel can zoom: the wheel scrolls the list under the mouse. */
	public static void wheel() {
		if (!open() || MouseWheel.wheelRotation == 0) {
			return;
		}
		if (bar.wheel(ui, 26) || bar2.wheel(ui, 24)) {
			AcademyZoom.consumed = true;
		}
	}

	// ---- laying a page out ----

	private static void begin(Pool p) {
		p.t = p.i = p.s = p.r = 0;
	}

	private static void end(Pool p) {
		for (int k = p.t; k < p.texts.size(); k++) p.texts.get(k).hidden = true;
		for (int k = p.i; k < p.items.size(); k++) p.items.get(k).hidden = true;
		for (int k = p.s; k < p.sprites.size(); k++) p.sprites.get(k).hidden = true;
		for (int k = p.r; k < p.rects.size(); k++) p.rects.get(k).hidden = true;
	}

	private static Font font(int id) {
		return id == Sprites.b12FullId ? Fonts.b12Full : id == Sprites.p12FullId ? Fonts.p12Full : Fonts.p11Full;
	}

	static int width(String s, int fontId) {
		Font f = font(fontId);
		return f == null ? s.length() * 6 : f.getStringWidth(JagString.of(s));
	}

	/** Text with its baseline at y: from x (left), centred on x, or ending at x (right). */
	private static Component text(Pool p, String s, int x, int y, int color, int fontId, int halign) {
		if (p.t >= p.texts.size()) {
			return p.texts.get(p.texts.size() - 1);
		}
		Component c = p.texts.get(p.t++);
		Font f = font(fontId);
		s = s.replace("<", "<lt>"); // "<= 1M" is text here, not a tag
		int w = Math.max(1, width(s, fontId)) + 2;
		c.hidden = false;
		c.font = fontId;
		c.color = color;
		c.halign = 0;
		c.valign = 0;
		c.text = JagString.of(s);
		c.x = c.baseX = halign == 1 ? x - w / 2 : halign == 2 ? x - w + 2 : x;
		c.y = c.baseY = y - (f == null ? 10 : f.topPadding());
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = 16;
		return c;
	}

	private static Component item(Pool p, int id, int count, int x, int y) {
		Component c = p.items.get(Math.min(p.i++, p.items.size() - 1));
		c.hidden = id < 0;
		c.objId = id;
		c.objCount = count;
		c.objDrawText = count > 1 || (id >= 0 && ObjTypeList.get(id).stackable == 1);
		c.alpha = 0;
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		return c;
	}

	private static Component sprite(Pool p, int id, int x, int y, int w, int h) {
		Component c = p.sprites.get(Math.min(p.s++, p.sprites.size() - 1));
		c.hidden = false;
		c.spriteId = id;
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
		return c;
	}

	private static Component rect(Pool p, int x, int y, int w, int h, int color, int alpha) {
		Component c = p.rects.get(Math.min(p.r++, p.rects.size() - 1));
		c.hidden = false;
		c.color = color;
		c.alpha = alpha;
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
		return c;
	}

	/** OSRS's sunk panel (fill and a two-tone rule), or a cell (fill and one dark rule). */
	private static void panel(Pool p, int x, int y, int w, int h, int fill) {
		sprite(p, panelFace(w, h, fill, true), x, y, w, h);
	}

	private static void cell(Pool p, int x, int y, int w, int h, int fill) {
		sprite(p, panelFace(w, h, fill, false), x, y, w, h);
	}

	/** A clickable part the world knows, placed in parent. */
	private static Component hit(int id, Component parent, int x, int y, int w, int h, String name, String... ops) {
		Component c = ui.all[id];
		c.hidden = false;
		c.overlayer = parent.id;
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
		if (ops.length > 0) {
			AcademyOsrsUi.setOps(c, ops);
		}
		c.optionBase = JagString.of(name == null ? "" : "<col=ff9040>" + name);
		return c;
	}

	/** A button: OSRS's face (lit under the mouse, or when selected), its label centred, and the world's hit. */
	private static void button(Pool p, int id, int x, int y, int w, int h, String label, boolean selected, int fontId, String... ops) {
		Component face = sprite(p, buttonFace(w, h, selected), x, y, w, h);
		Font f = font(fontId);
		int line = f == null ? 12 : f.topPadding();
		Component t = text(p, label, x + w / 2, y + h / 2 + line / 2 - 1, selected ? WHITE : ORANGE, fontId, 1);
		hit(id, win, x, y, w, h, null, ops.length > 0 ? ops : new String[] {label});
		buttons.add(new Object[] {face, ui.all[id], selected, t, false});
	}

	private static void hideHits() {
		for (int id = TAB; id < RESULT + RESULTS; id++) {
			if (ui.all[id] != null && id != CLOSE) {
				ui.all[id].hidden = true;
			}
		}
	}

	private static void layout(String[] head, java.util.List<String[]> data) {
		int was = page;
		page = number(field(head, 0), SELECT);
		if (page != was) {
			list.scrollY = list2.scrollY = 0;
		}
		int[] size = SIZE[page];
		int w = size[0], h = size[1];
		win.width = win.baseWidth = w;
		win.height = win.baseHeight = h;
		back.spriteId = windowFace(w, h);
		back.width = back.baseWidth = w;
		back.height = back.baseHeight = h;
		title.width = title.baseWidth = w;
		closeFace.x = closeFace.baseX = w - 33;
		Component close = ui.all[CLOSE];
		close.x = close.baseX = w - 33;
		buttons.clear();
		hideHits();
		list.hidden = list2.hidden = true;
		begin(winPool);
		begin(listPool);
		begin(list2Pool);
		switch (page) {
			case STANDARD: standard(head, data); break;
			case OPEN: open(head, data); break;
			case BOARD_PAGE: board(head, data); break;
			case RUN: run(head, data); break;
			case SHOP_PAGE: shop(head, data); break;
			default: select(head, data);
		}
		end(winPool);
		end(listPool);
		end(list2Pool);
	}

	private static void list(Component l, int x, int y, int w, int h, int content) {
		boolean was = l.width != w || l.height != h; // a new page's list starts at its top; a refresh keeps the scroll
		l.hidden = false;
		l.x = l.baseX = x;
		l.y = l.baseY = y;
		l.width = l.baseWidth = w;
		l.height = l.baseHeight = h;
		l.scrollMaxV = Math.max(h, content);
		if (was) {
			l.scrollY = 0;
		}
		l.scrollY = Math.min(l.scrollY, l.scrollMaxV - h);
	}

	// ---- (b) quest select ----
	private static void select(String[] head, java.util.List<String[]> data) {
		Pool p = winPool;
		title.text = JagString.of("Questing");
		int LX = 7, LY = 33, LW = 236, LH = 250;
		panel(p, LX, LY, LW, LH, PANEL);
		text(p, "Quest", LX + 6, LY + 14, ORANGE, Sprites.p11FullId, 0);
		text(p, "Best", LX + 160, LY + 14, ORANGE, Sprites.p11FullId, 2);
		text(p, "Record", LX + 212, LY + 14, ORANGE, Sprites.p11FullId, 2);
		rect(p, LX + 2, LY + 18, LW - 20, 1, RULE_INNER, 0);
		// the list, by length: a header 8 px below the group above, its first quest 18 px under it, quests 13 apart
		Pool l = listPool;
		int y = 16, k = 0;
		boolean first = true;
		for (String[] r : data) {
			if (r[0].equals("H")) {
				if (!first) y += 8;
				first = false;
				text(l, field(r, 1), 4, y, ORANGE, Sprites.b12FullId, 0);
				y += 18;
			} else if (r[0].equals("Q")) {
				boolean sel = field(r, 5).equals("1");
				if (sel) rect(l, 0, y - 10, LW - 20, 13, SEL, 0);
				String name = field(r, 1);
				String shown = width(name, Sprites.p11FullId) < 118 ? name : cut(name, 118);
				text(l, shown, 4, y, sel ? WHITE : field(r, 4).equals("1") ? QGREEN : QRED, Sprites.p11FullId, 0);
				text(l, field(r, 2), 158, y, WHITE, Sprites.p11FullId, 2);
				text(l, field(r, 3), 210, y, YELLOW, Sprites.p11FullId, 2);
				if (k < ROWS) hit(ROW + k++, list, 0, y - 10, LW - 20, 13, name, "Select");
				y += 13;
			}
		}
		list(list, LX + 2, LY + 20, LW - 20, LH - 22, y);
		// points
		int PX = 7, PY = LY + LH + 4;
		panel(p, PX, PY, LW, 76, PANEL);
		text(p, "Questing Points", PX + LW / 2, PY + 17, ORANGE, Sprites.b12FullId, 1);
		text(p, field(head, 3), PX + LW / 2, PY + 32, WHITE, Sprites.b12FullId, 1);
		button(p, INFO, PX + 18, PY + 42, 90, 26, "Info", false, Sprites.p12FullId);
		button(p, SHOP, PX + LW - 108, PY + 42, 90, 26, "Reward Shop", false, Sprites.p12FullId);
		// the selected quest
		int RX = 247, RW = 234;
		panel(p, RX, LY, RW, LH + 80, PANEL);
		text(p, field(head, 1), RX + RW / 2, LY + 18, ORANGE, Sprites.b12FullId, 1);
		boolean open = field(head, 2).equals("1");
		button(p, TAB, RX + 8, LY + 26, 107, 22, "Standard", !open, Sprites.p12FullId);
		button(p, TAB + 1, RX + RW - 115, LY + 26, 107, 22, "Open", open, Sprites.p12FullId);
		// in a run (head 12, its quest): the row names the run's quest, and Abandon run stands where Set Up Speedrun does
		String running = field(head, 12);
		infoRow(p, RX, RW, LY + 56, running.isEmpty() ? "Current speedrun" : width(running, Sprites.p12FullId) <= 120 ? running : cut(running, 112), field(head, 4), WHITE, "");
		infoRow(p, RX, RW, LY + 88, "Personal best", field(head, 5), WHITE, field(head, 6));
		infoRow(p, RX, RW, LY + 128, "World record", field(head, 7), YELLOW, field(head, 8));
		if (running.isEmpty()) {
			button(p, SETUP, RX + 8, LY + 170, 107, 26, "Set Up Speedrun", false, Sprites.p12FullId);
		} else {
			button(p, ABANDON, RX + 8, LY + 170, 107, 26, "Abandon Run", false, Sprites.p12FullId);
		}
		button(p, BOARD, RX + RW - 115, LY + 170, 107, 26, "Leaderboard", false, Sprites.p12FullId);
		cell(p, RX + 8, LY + 206, RW - 16, 116, CELL);
		String[] times = field(head, 9).isEmpty() ? new String[0] : field(head, 9).split(",");
		int met = number(field(head, 10), 0), tw = (RW - 20) / 5;
		for (int i = 0; i < 5; i++) {
			int tx = RX + 10 + i * tw + tw / 2;
			item(p, 16218 + i, 1, tx - 18, LY + 240).alpha = times.length == 0 ? 160 : 0;
			if (i < times.length) text(p, times[i], tx, LY + 302, (met >> i & 1) != 0 ? QGREEN : WHITE, Sprites.p11FullId, 1);
		}
		if (times.length == 0) text(p, field(head, 11), RX + RW / 2, LY + 302, GREY, Sprites.p11FullId, 1);
	}

	private static void infoRow(Pool p, int RX, int RW, int y, String a, String b, int color, String sub) {
		cell(p, RX + 8, y, RW - 16, sub.isEmpty() ? 26 : 34, CELL);
		text(p, a, RX + 16, y + 17, ORANGE, Sprites.p12FullId, 0);
		text(p, b, RX + RW - 16, y + 17, color, Sprites.p12FullId, 2);
		if (!sub.isEmpty()) text(p, sub, RX + RW - 16, y + 30, GREY, Sprites.p11FullId, 2);
	}

	static String cut(String s, int w) {
		String c = s;
		while (c.length() > 1 && width(c + "...", Sprites.p11FullId) > w) c = c.substring(0, c.length() - 1);
		return c.trim() + "...";
	}

	// ---- (c1) kit select, Standard ----
	private static void standard(String[] head, java.util.List<String[]> data) {
		Pool p = winPool;
		int W = SIZE[STANDARD][0], H = SIZE[STANDARD][1];
		title.text = JagString.of("Set Up: " + field(head, 1));
		tabs(p, new String[] {"Standard", "Open"}, 0, 83);
		boolean derived = field(head, 4).equals("derived");
		text(p, derived ? "Ranked: one start for everyone; derived from its requirements." : AcademyAiPlay.says("Ranked: one start for everyone, people and agents.", "Ranked: one start for everyone, people and bots."),
			196, 54, YELLOW, Sprites.p11FullId, 0);
		int SX = 11, SY = 66;
		panel(p, SX, SY, 210, 210, PANEL);
		text(p, "Stats", SX + 105, SY + 15, ORANGE, Sprites.b12FullId, 1);
		int n = 0;
		for (String[] r : data) {
			if (!r[0].equals("S") || n >= 15) continue;
			int c = n % 3, row = n / 3, x = SX + 8 + c * 68, y = SY + 22 + row * 36;
			cell(p, x, y, 64, 33, CELL);
			Integer icon = SKILL_ICON.get(field(r, 1));
			if (icon != null) sprite(p, icon, x + 3, y + 4, 25, 25);
			text(p, field(r, 2), x + 48, y + 22, YELLOW, Sprites.b12FullId, 1);
			n++;
		}
		if (n <= 13) text(p, "Every other skill 1", SX + 105 + 34, SY + 22 + 4 * 36 + 22, GREY, Sprites.p11FullId, 1);
		int IX = 227, IY = 66;
		panel(p, IX, IY, 250, 104, PANEL);
		text(p, "Items", IX + 125, IY + 15, ORANGE, Sprites.b12FullId, 1);
		java.util.List<String[]> items = new java.util.ArrayList<>();
		for (String[] r : data) if (r[0].equals("I")) items.add(r);
		if (items.size() <= 3) {
			for (int i = 0; i < items.size(); i++) {
				String[] r = items.get(i);
				int x = IX + 12 + i * 80;
				item(p, number(field(r, 1), -1), number(field(r, 2), 1), x + 18, IY + 24);
				text(p, shortName(field(r, 3)), x + 36, IY + 70, WHITE, Sprites.p11FullId, 1);
			}
		} else {
			for (int i = 0; i < items.size() && i < 12; i++) {
				String[] r = items.get(i);
				item(p, number(field(r, 1), -1), number(field(r, 2), 1), IX + 10 + i % 6 * 39, IY + 22 + i / 6 * 34);
				hitItemName(r);
			}
		}
		text(p, field(head, 3), IX + 125, IY + 92, GREY, Sprites.p11FullId, 1);
		int UY = IY + 110;
		panel(p, IX, UY, 250, 100, PANEL);
		text(p, "Unlocks", IX + 125, UY + 15, ORANGE, Sprites.b12FullId, 1);
		String[] lines = field(head, 2).split("\\^");
		for (int j = 0; j < lines.length && j < 4; j++) text(p, lines[j], IX + 8, UY + 34 + j * 15, WHITE, Sprites.p11FullId, 0);
		button(p, START, W - 200, H - 40, 90, 26, "Start run", true, Sprites.p12FullId);
		button(p, BACK, W - 104, H - 40, 90, 26, "Back", false, Sprites.p12FullId);
		text(p, "Every Standard run of this quest", 14, H - 28, GREY, Sprites.p11FullId, 0);
		text(p, "starts from exactly this.", 14, H - 15, GREY, Sprites.p11FullId, 0);
	}

	private static void hitItemName(String[] r) {
		// names show on the icons' own examine; nothing to click in a Standard kit
	}

	/** An item's name as the kit select writes it under its icon: "Super energy(4)" as "Super energy". */
	static String shortName(String s) {
		return s.replaceAll("\\(\\d\\)$", "").trim();
	}

	private static void tabs(Pool p, String[] names, int sel, int w) {
		for (int i = 0; i < names.length; i++) {
			button(p, TAB + i, 11 + i * (w + 3), 39, w, 20, names[i], i == sel, Sprites.p11FullId);
		}
	}

	// ---- (c2) Open, (e2) a run's kit: the stats strip, worn, value, carried ----
	private static void strip(Pool p, java.util.List<String[]> data, int W) {
		int x = 11, y = 66, w = W - 22;
		panel(p, x, y, w, 32, PANEL);
		String label = "Stats: as Standard";
		text(p, label, x + 8, y + 20, ORANGE, Sprites.p11FullId, 0);
		java.util.List<String[]> stats = new java.util.ArrayList<>();
		for (String[] r : data) if (r[0].equals("S")) stats.add(r);
		int sx = x + 16 + width(label, Sprites.p11FullId), step = stats.isEmpty() ? 0 : (x + w - 6 - sx) / stats.size();
		for (int i = 0; i < stats.size(); i++) {
			int ix = sx + i * step;
			Integer icon = SKILL_ICON.get(field(stats.get(i), 1));
			if (icon != null) sprite(p, icon, ix, y + 4, 25, 25);
			text(p, field(stats.get(i), 2), ix + 26, y + 21, YELLOW, Sprites.p11FullId, 0);
		}
	}

	private static void worn(Pool p, java.util.List<String[]> data, boolean editable) {
		int x = 11, y = 104;
		panel(p, x, y, 200, 240, PANEL);
		text(p, "Worn", x + 100, y + 15, ORANGE, Sprites.b12FullId, 1);
		int gx = x + 24, gy = y + 32;
		sprite(p, AcademyOsrsUi.osrs(172), gx + 56, gy + 18, 36, 124).spriteTiling = true;
		sprite(p, AcademyOsrsUi.osrs(172), gx, gy + 114, 36, 45).spriteTiling = true;
		sprite(p, AcademyOsrsUi.osrs(172), gx + 112, gy + 114, 36, 45).spriteTiling = true;
		sprite(p, AcademyOsrsUi.osrs(173), gx + 35, gy + 77, 78, 36).spriteTiling = true;
		sprite(p, AcademyOsrsUi.osrs(173), gx + 50, gy + 38, 48, 36).spriteTiling = true;
		java.util.Map<Integer, String[]> worn = new java.util.HashMap<>();
		for (String[] r : data) if (r[0].equals("W")) worn.put(number(field(r, 1), -1), r);
		for (int[] s : AcademyOsrsUi.SLOTS) {
			sprite(p, AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON), gx + s[1], gy + s[2], 36, 36);
			String[] r = worn.get(s[0]);
			if (r == null) {
				sprite(p, AcademyOsrsUi.osrs(s[3]), gx + s[1] + 2, gy + s[2] + 2, 32, 32);
			} else {
				int id = number(field(r, 2), -1);
				item(p, id, number(field(r, 3), 1), gx + s[1], gy + s[2] + 2);
				if (editable) hit(WORN + s[0], win, gx + s[1], gy + s[2] + 2, 36, 32, String.valueOf(AcademyOsrsUi.name(id)), "Remove");
			}
		}
	}

	private static void value(Pool p, String value, String bracket) {
		int x = 11, y = 350;
		panel(p, x, y, 200, 48, PANEL);
		text(p, "Kit value", x + 10, y + 19, ORANGE, Sprites.p12FullId, 0);
		text(p, value, x + 190, y + 19, WHITE, Sprites.p12FullId, 2);
		text(p, "Bracket", x + 10, y + 38, ORANGE, Sprites.p12FullId, 0);
		text(p, bracket, x + 190, y + 38, YELLOW, Sprites.p12FullId, 2);
	}

	private static void carried(Pool p, java.util.List<String[]> data, boolean editable) {
		int x = 217, y = 104;
		panel(p, x, y, 182, 294, PANEL);
		text(p, "Carried", x + 91, y + 15, ORANGE, Sprites.b12FullId, 1);
		int i = 0;
		for (String[] r : data) {
			if (!r[0].equals("C") || i >= 28) continue;
			int ix = x + 9 + i % 4 * 42, iy = y + 29 + i / 4 * 36, id = number(field(r, 1), -1);
			item(p, id, number(field(r, 2), 1), ix, iy);
			if (field(r, 3).equals("1")) rect(p, ix, iy, 36, 32, 0xff0000, 150);
			if (editable) hit(CARRIED + i, win, ix, iy, 36, 32, String.valueOf(AcademyOsrsUi.name(id)), "Remove");
			i++;
		}
	}

	private static void open(String[] head, java.util.List<String[]> data) {
		Pool p = winPool;
		int W = SIZE[OPEN][0], H = SIZE[OPEN][1];
		title.text = JagString.of("Set Up: " + field(head, 1));
		tabs(p, new String[] {"Standard", "Open"}, 1, 83);
		text(p, "Your loadout on Standard's stats and quests. The kit's value sets the bracket.", 190, 54, YELLOW, Sprites.p11FullId, 0);
		strip(p, data, W);
		worn(p, data, true);
		value(p, field(head, 2), field(head, 3));
		carried(p, data, true);
		int BX = 405, BW = W - 405 - 11, PY = 104;
		panel(p, BX, PY, BW, 152, PANEL);
		text(p, "Saved builds", BX + BW / 2, PY + 15, ORANGE, Sprites.b12FullId, 1);
		Pool l = list2Pool;
		int k = 0, y = 0;
		for (String[] r : data) {
			if (!r[0].equals("B")) continue;
			boolean sel = field(r, 5).equals("1");
			cell(l, 0, y, BW - 8 - 16, 22, sel ? SEL : CELL);
			text(l, field(r, 1) + "  " + field(r, 2), 5, y + 15, sel ? WHITE : ORANGE, Sprites.p11FullId, 0);
			text(l, field(r, 3), BW - 8 - 16 - 46, y + 15, YELLOW, Sprites.p11FullId, 2);
			text(l, field(r, 4), BW - 8 - 16 - 5, y + 15, WHITE, Sprites.p11FullId, 2);
			hit(ROW + k++, list2, 0, y, BW - 24, 22, field(r, 2), "Select", "Load");
			y += 24;
		}
		if (k == 0) text(l, "No builds yet: Save current keeps one.", 5, 15, GREY, Sprites.p11FullId, 0);
		list(list2, BX + 4, PY + 22, BW - 24, 96, y);
		button(p, LOAD, BX + 6, PY + 122, BW / 2 - 9, 22, "Load", false, Sprites.p11FullId);
		button(p, SAVE, BX + BW / 2 + 3, PY + 122, BW / 2 - 9, 22, "Save current", false, Sprites.p11FullId);
		int AY = PY + 158;
		panel(p, BX, AY, BW, 136, PANEL);
		text(p, "Add item", BX + BW / 2, AY + 15, ORANGE, Sprites.b12FullId, 1);
		rect(p, BX + 6, AY + 22, BW - 12, 18, RULE_INNER, 0);
		rect(p, BX + 7, AY + 23, BW - 14, 16, 0, 0);
		String search = field(head, 4);
		text(p, search.isEmpty() ? "Click to search" : search, BX + 10, AY + 35, search.isEmpty() ? GREY : WHITE, Sprites.p12FullId, 0);
		hit(SEARCH, win, BX + 6, AY + 22, BW - 12, 18, null, "Search");
		int i = 0;
		String reason = "";
		for (String[] r : data) {
			if (!r[0].equals("R") || i >= RESULTS) continue;
			int x = BX + 8 + i * ((BW - 16) / 4), id = number(field(r, 1), -1);
			item(p, id, 1, x + 6, AY + 46).objDrawText = false;
			boolean red = field(r, 3).equals("1");
			if (red) {
				rect(p, x + 6, AY + 46, 36, 32, 0xff0000, 150);
				if (reason.isEmpty()) reason = "(" + AcademyOsrsUi.name(id).toString().toLowerCase() + " " + field(r, 4) + ").";
			}
			text(p, field(r, 2), x + 24, AY + 92, YELLOW, Sprites.p11FullId, 1);
			hit(RESULT + i, win, x + 6, AY + 46, 36, 32, String.valueOf(AcademyOsrsUi.name(id)), "Add", "Wear");
			i++;
		}
		if (!reason.isEmpty()) {
			text(p, "Red: these stats or quests can't use it", BX + 8, AY + 110, SOFTRED, Sprites.p11FullId, 0);
			text(p, reason, BX + 8, AY + 124, SOFTRED, Sprites.p11FullId, 0);
		}
		button(p, START, W - 200, H - 36, 90, 26, "Start run", true, Sprites.p12FullId);
		button(p, BACK, W - 104, H - 36, 90, 26, "Back", false, Sprites.p12FullId);
		text(p, "Saved builds are kept on your account, per quest.", 14, H - 18, GREY, Sprites.p11FullId, 0);
	}

	// ---- (e) the leaderboard ----
	private static void board(String[] head, java.util.List<String[]> data) {
		Pool p = winPool;
		int W = SIZE[BOARD_PAGE][0];
		title.text = JagString.of("Leaderboard: " + field(head, 1));
		tabs(p, new String[] {"Standard", "Open <= 100k", "Open <= 1M", "Open: any"}, number(field(head, 2), 0), 96);
		String[] filters = {"All", "People", AcademyAiPlay.says("Agents", "Bots")};
		int f = number(field(head, 3), 0);
		for (int i = 0; i < 3; i++) {
			int x = 448 + i * 48;
			text(p, filters[i], x, 54, i == f ? WHITE : ORANGE, Sprites.p11FullId, 0);
			if (i == f) rect(p, x, 57, width(filters[i], Sprites.p11FullId), 1, WHITE, 0);
			hit(FILTER + i, win, x, 44, width(filters[i], Sprites.p11FullId), 14, null, "Show " + filters[i]);
		}
		int TX = 11, TY = 66, TW = 400, TH = 318;
		panel(p, TX, TY, TW, TH, PANEL);
		text(p, "#", TX + 8, TY + 14, ORANGE, Sprites.p11FullId, 0);
		text(p, "Name", TX + 28, TY + 14, ORANGE, Sprites.p11FullId, 0);
		text(p, "Time", TX + 190, TY + 14, ORANGE, Sprites.p11FullId, 2);
		text(p, "Ticks", TX + 232, TY + 14, ORANGE, Sprites.p11FullId, 2);
		text(p, "Kit", TX + 246, TY + 14, ORANGE, Sprites.p11FullId, 0);
		rect(p, TX + 2, TY + 18, TW - 20, 1, RULE_INNER, 0);
		Pool l = listPool;
		int k = 0, y = 0;
		for (String[] r : data) {
			if (!r[0].equals("L") || k >= 50) continue;
			if (field(r, 8).equals("1")) rect(l, 0, y, TW - 20, 35, SEL, 0);
			text(l, field(r, 1), 6, y + 22, WHITE, Sprites.b12FullId, 0);
			text(l, field(r, 2), 26, y + 16, WHITE, Sprites.p12FullId, 0);
			String kind = field(r, 3);
			if (!kind.isEmpty()) text(l, AcademyAiPlay.kindLabel(kind), 26, y + 30, kind.equals("RL") ? TEAL : kind.equals("resident") ? 0x9fbfff : 0xd0a0ff, Sprites.p11FullId, 0);
			text(l, field(r, 5), 188, y + 16, k == 0 ? YELLOW : WHITE, Sprites.p12FullId, 2);
			text(l, field(r, 4), 188, y + 30, GREY, Sprites.p11FullId, 2);
			text(l, field(r, 6), 230, y + 22, YELLOW, Sprites.p11FullId, 2);
			String[] ids = field(r, 7).isEmpty() ? new String[0] : field(r, 7).split(",");
			for (int j = 0; j < ids.length && j < 4; j++) item(l, number(ids[j], -1), 1, 238 + j * 36, y + 2);
			hit(ROW + k++, list, 0, y, TW - 20, 35, field(r, 2), "View kit", "Copy kit");
			y += 36;
		}
		if (k == 0) text(l, "No runs on this board yet.", 6, 20, GREY, Sprites.p11FullId, 0);
		list(list, TX + 2, TY + 22, TW - 20, TH - 26, y);
		int SX = TX + TW + 6, SW = W - TW - 28;
		panel(p, SX, TY, SW, 220, PANEL);
		text(p, "Top 10 carry", SX + SW / 2, TY + 15, ORANGE, Sprites.b12FullId, 1);
		int i = 0;
		for (String[] r : data) {
			if (!r[0].equals("T") || i >= 6) continue;
			int x = SX + 8 + i % 2 * 82, yy = TY + 24 + i / 2 * 62;
			item(p, number(field(r, 1), -1), 1, x + 4, yy);
			text(p, field(r, 2), x + 22, yy + 46, WHITE, Sprites.p11FullId, 1);
			i++;
		}
		panel(p, SX, TY + 226, SW, 92, PANEL);
		text(p, "You", SX + SW / 2, TY + 241, ORANGE, Sprites.b12FullId, 1);
		int j = 0;
		for (String[] r : data) {
			if (!r[0].equals("Y") || j >= 3) continue;
			text(p, field(r, 1), SX + 8, TY + 258 + j * 15, ORANGE, Sprites.p11FullId, 0);
			text(p, field(r, 2), SX + SW - 8, TY + 258 + j * 15, WHITE, Sprites.p11FullId, 2);
			j++;
		}
		if (j == 0) text(p, "No run of yours here yet.", SX + SW / 2, TY + 262, GREY, Sprites.p11FullId, 1);
	}

	// ---- (e2) a run's kit ----
	private static void run(String[] head, java.util.List<String[]> data) {
		Pool p = winPool;
		int W = SIZE[RUN][0];
		title.text = JagString.of(field(head, 1));
		text(p, field(head, 2), 14, 54, WHITE, Sprites.p12FullId, 0);
		text(p, field(head, 3), W - 14, 54, YELLOW, Sprites.p12FullId, 2);
		strip(p, data, W);
		worn(p, data, false);
		String value = "", bracket = "", quest = field(head, 1).replaceAll("^.*: ", "");
		for (String[] r : data) if (r[0].equals("V")) { value = field(r, 1); bracket = field(r, 2); }
		value(p, value, bracket);
		carried(p, data, false);
		int BX = 405, BW = W - 405 - 11, PY = 104;
		panel(p, BX, PY, BW, 196, PANEL);
		text(p, "The run", BX + BW / 2, PY + 15, ORANGE, Sprites.b12FullId, 1);
		int j = 0;
		for (String[] r : data) {
			if (!r[0].equals("K") || j >= 8) continue;
			int y = PY + 38 + j * 19;
			text(p, field(r, 1), BX + 10, y, ORANGE, Sprites.p12FullId, 0);
			text(p, field(r, 2), BX + BW - 10, y, field(r, 1).equals("Time") ? YELLOW : WHITE, Sprites.p12FullId, 2);
			j++;
		}
		panel(p, BX, PY + 202, BW, 92, PANEL);
		text(p, "Copy kit saves this loadout to", BX + BW / 2, PY + 222, WHITE, Sprites.p11FullId, 1);
		text(p, "your builds for " + quest + ".", BX + BW / 2, PY + 236, WHITE, Sprites.p11FullId, 1);
		button(p, COPY, BX + 8, PY + 252, BW / 2 - 12, 30, "Copy kit", true, Sprites.p12FullId);
		button(p, BACK, BX + BW / 2 + 4, PY + 252, BW / 2 - 12, 30, "Back", false, Sprites.p12FullId);
	}

	// ---- (f, f2) the reward shop ----
	private static void shop(String[] head, java.util.List<String[]> data) {
		Pool p = winPool;
		int W = SIZE[SHOP_PAGE][0], H = SIZE[SHOP_PAGE][1];
		title.text = JagString.of("Questing Reward Shop");
		int tab = number(field(head, 1), 0);
		tabs(p, new String[] {"Speedrun", "Holiday"}, tab, 96);
		text(p, field(head, 3), 216, 54, YELLOW, Sprites.p11FullId, 0);
		text(p, "Questing Points:", W - 62, 54, ORANGE, Sprites.p12FullId, 2);
		text(p, field(head, 2), W - 14, 54, WHITE, Sprites.b12FullId, 2);
		int GX = 11, GY = 66, GW = W - 22;
		panel(p, GX, GY, GW, 360, PANEL);
		int lw = tab == 0 ? 140 : 72, per = 12, y = GY + 6, k = 0;
		for (String[] r : data) {
			if (!r[0].equals("N")) continue;
			String[] cells = field(r, 4).isEmpty() ? new String[0] : field(r, 4).split(";");
			int rows = Math.max(1, (cells.length + per - 1) / per);
			cell(p, GX + 4, y, GW - 8, rows * 46, CELL);
			text(p, field(r, 1), GX + 12, y + 18, ORANGE, Sprites.b12FullId, 0);
			String col = field(r, 3);
			text(p, field(r, 2), GX + 12, y + 33, colour(col), Sprites.p11FullId, 0);
			for (int i = 0; i < cells.length; i++) {
				String[] c = cells[i].split(":", -1);
				int cx = GX + lw + i % per * 46, cy = y + 2 + i / per * 46, id = number(field(c, 0), -1);
				Component it = item(p, id, 1, cx + 5, cy);
				String under = field(c, 1);
				if (under.endsWith("to go")) it.alpha = 150;
				if (!under.isEmpty()) text(p, under, cx + 23, cy + 42, colour(field(c, 2)), Sprites.p11FullId, 1);
				boolean trophy = field(r, 1).equals("Trophies");
				if (k < ROWS) hit(ROW + k++, win, cx + 5, cy, 36, 32, String.valueOf(AcademyOsrsUi.name(id)), "Value", trophy ? "Claim" : "Buy", "Examine");
			}
			if (field(r, 1).equals("Trophies")) {
				text(p, "Claimed when every quest", GX + lw + 5 * 46 + 16, y + 20, WHITE, Sprites.p11FullId, 0);
				text(p, "meets the tier's time.", GX + lw + 5 * 46 + 16, y + 34, WHITE, Sprites.p11FullId, 0);
			}
			y += rows * 46 + 4;
		}
		text(p, "Bought on the main world, an item goes in your pack; bought on Questing, Diango in Draynor keeps it for you.", 14, H - 32, GREY, Sprites.p11FullId, 0);
		text(p, tab == 0 ? "Lose one and he gives it back free. Nothing here changes combat or skills."
			: "Lose one and he gives it back free. Each season still brings its holiday gift too.", 14, H - 18, GREY, Sprites.p11FullId, 0);
	}

	static int colour(String code) {
		switch (code) {
			case "g": return QGREEN;
			case "r": return SOFTRED;
			case "w": return GREY;
			default: return YELLOW;
		}
	}

	// ---- faces, composed from OSRS's pieces and cached by size ----

	private static int faceId(String key) {
		Integer id = faceIds.get(key);
		if (id == null) {
			id = FACE_BASE + faceIds.size();
			faceIds.put(key, id);
		}
		return id;
	}

	private static int windowFace(int w, int h) {
		int id = faceId("w" + w + "x" + h);
		AcademyOsrsUi.face(id, w, h, AcademyOsrsUi::window);
		return id;
	}

	private static int panelFace(int w, int h, int fill, boolean inset) {
		int id = faceId((inset ? "p" : "c") + w + "x" + h + ":" + fill);
		AcademyOsrsUi.face(id, w, h, s -> {
			java.util.Arrays.fill(s.pixels, fill);
			border(s, 0, RULE_OUTER);
			if (inset) border(s, 1, RULE_INNER);
		});
		return id;
	}

	static void border(SoftwareSprite s, int in, int color) {
		for (int x = in; x < s.width - in; x++) {
			s.pixels[in * s.width + x] = color;
			s.pixels[(s.height - 1 - in) * s.width + x] = color;
		}
		for (int y = in; y < s.height - in; y++) {
			s.pixels[y * s.width + in] = color;
			s.pixels[y * s.width + s.width - 1 - in] = color;
		}
	}

	/** OSRS's button face 812 (813 lit), 9-sliced to w x h from 4 px edges, as the mockups draw it. */
	private static int buttonFace(int w, int h, boolean lit) {
		int id = faceId((lit ? "B" : "b") + w + "x" + h);
		AcademyOsrsUi.face(id, w, h, s -> nine(s, AcademyOsrsUi.piece(lit ? 813 : 812), 4));
		return id;
	}

	static void nine(SoftwareSprite s, SoftwareSprite src, int e) {
		int sw = src.width, sh = src.height, w = s.width, h = s.height;
		for (int y = 0; y < h; y++) {
			int sy = y < e ? y : y >= h - e ? sh - (h - y) : e + (y - e) % (sh - 2 * e);
			for (int x = 0; x < w; x++) {
				int sx = x < e ? x : x >= w - e ? sw - (w - x) : e + (x - e) % (sw - 2 * e);
				int v = src.pixels[sy * sw + sx];
				if (v != 0) s.pixels[y * w + x] = v;
			}
		}
	}

	private AcademyQuesting() {
	}
}
