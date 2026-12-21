package rt4;

/**
 * academy: the Group Finder (the server's content.system.groupfinder.GroupFinderWindow), drawn on 530's unused 807 to proposal
 * v3's mockups (without its duel window): the activity lists (Bosses, Minigames, Skilling), Create, Your group,
 * the Duels tab's matchmaking and a match's panel. As AcademyQuesting: one window laid out page by page from the world's
 * HEAD ("|" between fields) and DATA ("~" between rows, a row's kind first) texts, its clickable parts the world's ids.
 *
 * The look is the mockup's (its CSS, measured from the client): a 3 px steel checker frame, 0x3e3529 panels with a
 * 0x5a4f45 rule, tabs and chips in 0x3e3529 or 0x902320 when on, red, dark and green buttons, 11 px tick boxes with a
 * green tick, the name icons (AcademyNameIcons) for each kind of player. 552 x 420, so it fits the smallest canvas (765 x 503)
 * left of the minimap cluster; on the phone (AcademyPhone.on) 552 x 495 with taller rows and whole rows to tap.
 */
public final class AcademyGroupFinder {
	public static final int IFACE = 807;
	// the world's ids (the server's GroupFinderWindow)
	static final int CLOSE = 1, HEAD = 2, DATA = 3, TAB = 10, ROW = 20, ROWS = 20, GROUP = 40, KIND = 50, FIND = 60, CREATE = 61, BACK = 62,
		READY = 63, TELEPORT = 64, LEAVE = 65, FIGHT = 66, SIZE = 67, ROLE = 70, NEED = 73, FIRST = 75, LOOT = 80, MY_ROLE = 83;
	static final int LIST = 0, CREATE_PAGE = 1, GROUP_PAGE = 2, DUELS = 3, MATCH = 4;
	/** The varps the world sets (GroupFinder): the group's state, activity, leader and room bits. */
	static final int VARP_STATE = 3466;
	private static final int FIRST_ID = 100;
	/** Composed faces, by kind and size, from this sprite id on (34200-34499: the Group Finder's). */
	private static final int FACE_BASE = 34200;
	private static final java.util.Map<String, Integer> faceIds = new java.util.HashMap<>();

	static final int ORANGE = 0xff981f, WHITE = 0xffffff, YELLOW = 0xffff00, GREEN = 0x00ff00, GREY = 0x8f8676, LABEL = 0xcfc6b4, WHY = 0xa89f8c,
		RED_TEXT = 0xff3c3c, FILL = 0x3e3529, RULE = 0x5a5045, EDGE = 0x1d1a15, SEL = 0x4e4436, CARD = 0x463c30, DARK_LINE = 0x2b2620, TITLE_BAND = 0x483e33;
	// buttons and chips: fill, light edge, dark edge
	private static final int[] RED = {0x902320, 0xc0402c, 0x5a1410}, DARK = {0x4a4033, 0x6b5f4c, 0x2b2620}, GO = {0x2f5a1c, 0x4f8a34, 0x1c3810},
		TAB_OFF = {0x3e3529, 0x5a5045, 0x3e3529};

	private static AcademyOsrsUi ui;
	private static Component root, win, back, list;
	private static AcademyListBar bar;
	private static final AcademyQuesting.Pool pool = new AcademyQuesting.Pool(), listPool = new AcademyQuesting.Pool();
	private static String laidHead = "", laidData = "";
	private static int page = -1;
	/** The buttons laid out: face, hit, palette, lit-on-hover. */
	private static final java.util.List<Object[]> buttons = new java.util.ArrayList<>();

	private AcademyGroupFinder() {
	}

	static boolean phone() {
		return AcademyPhone.on;
	}

	static int W() {
		return 552;
	}

	static int H() {
		return phone() ? 495 : 420;
	}

	/** A list row's height and a kind row's: a finger's on the phone. */
	static int rowH() {
		return phone() ? 40 : 31;
	}

	static int kindH() {
		return phone() ? 26 : 17;
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], FIRST_ID, 900);
		laidHead = laidData = "";
		page = -1;
		build();
		ui.finish();
	}

	private static void build() {
		root = ui.layer(null, 0, 0, 0, 0);
		root.dynamicWidthValue = 1;
		root.dynamicHeightValue = 1;
		win = ui.layer(root, 0, 0, W(), H());
		back = ui.sprite(win, -1, 0, 0, W(), H());
		ui.anchor(back);
		Component head = ui.make(HEAD, root, 4, 0, 0, 0, 0);
		head.hidden = true;
		head.text = JagString.of("");
		Component data = ui.make(DATA, root, 4, 0, 0, 0, 0);
		data.hidden = true;
		data.text = JagString.of("");
		ui.hit(CLOSE, win, 0, 0, 0, 0, "Close");
		for (int i = 0; i < 5; i++) ui.hit(TAB + i, win, 0, 0, 0, 0, "Select");
		for (int i = 0; i < ROWS; i++) ui.hit(ROW + i, win, 0, 0, 0, 0, "Select");
		for (int i = 0; i < 8; i++) ui.hit(GROUP + i, win, 0, 0, 0, 0, "Join");
		for (int i = 0; i < 5; i++) ui.hit(KIND + i, win, 0, 0, 0, 0, "Toggle");
		for (int id = FIND; id <= MY_ROLE; id++) {
			if (ui.all[id] == null || id >= FIND) ui.hit(id, win, 0, 0, 0, 0, "Select");
		}
		back(pool, win, 90, 40, false);
		list = ui.layer(win, 0, 0, 0, 0);
		bar = new AcademyListBar(ui, win, list);
		back(listPool, list, 60, 30, true);
		front(listPool, list, 140);
		front(pool, win, 160);
	}

	/** A pool's panels and fills, made first so they draw under what is on them: the fills over the panels, or ([under]) the
	 *  fills first (a list's selected row under its icons). */
	private static void back(AcademyQuesting.Pool p, Component parent, int sprites, int rects, boolean under) {
		p.parent = parent;
		p.sprites.clear();
		p.rects.clear();
		for (int k = 0; under && k < rects; k++) p.rects.add(ui.rect(parent, 0, 0, 0, 0, 0));
		for (int k = 0; k < sprites; k++) p.sprites.add(ui.sprite(parent, -1, 0, 0, 0, 0));
		for (int k = 0; !under && k < rects; k++) p.rects.add(ui.rect(parent, 0, 0, 0, 0, 0));
	}

	/** A pool's texts, over its panels. */
	private static void front(AcademyQuesting.Pool p, Component parent, int texts) {
		p.texts.clear();
		p.items.clear();
		for (int k = 0; k < texts; k++) p.texts.add(ui.text(parent, 0, 0, 0, 0, Sprites.p11FullId, WHITE, 0));
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** The chat box's interface (752) in resizable mode. */
	private static final int CHAT_IFACE = 752;

	/** Whether the window's bottom reaches the chat box's top (the canvas is too short for both). */
	private static boolean overChat() {
		Component holder = parentOf();
		if (holder == null) {
			return false;
		}
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == CHAT_IFACE) {
				Component slot = InterfaceList.getComponent((int) p.key);
				// the window's place on screen: the holder's, then centred in it (update)
				int top = holder.y + Math.max(0, (holder.height - H()) / 2);
				return slot != null && top + H() > slot.y && holder.x + Math.max(0, (holder.width - W()) / 2) < slot.x + slot.width;
			}
		}
		return false;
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

	// a press on the title band (short of Close) drags the window: AcademyBank.move moves 746:6, the main window area, by this
	// offset while it is open; it holds for the session, as the seed vault's does. The phone's stays put.
	static int offsetX, offsetY;
	private static int lastX, lastY;
	private static boolean pressed, moving;

	/** Each frame the window is up in resizable mode, at x, y on screen before the drag's offset. */
	static void drag(int x, int y) {
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		boolean down = Mouse.pressedButton == 1;
		int wx = x + offsetX, wy = y + offsetY;
		if (down && !pressed) { // a new press: on the title band?
			moving = mx >= wx && mx < wx + W() - 30 && my >= wy && my < wy + 30;
			lastX = mx;
			lastY = my;
		}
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
		offsetX = Math.max(-x - W() + 120, Math.min(GameShell.canvasWidth - x - 120, offsetX));
		offsetY = Math.max(-y, Math.min(GameShell.canvasHeight - y - 30, offsetY));
	}

	/** The window's size while it is up (AcademyBank.move grows resizable mode's main area to hold it), else null. */
	static int[] size() {
		return open() ? new int[] {W(), H()} : null;
	}

	private static Component parentOf() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IFACE) {
				return InterfaceList.getComponent((int) p.key);
			}
		}
		return null;
	}

	/** Every frame: the layout when the world's texts changed, lit buttons, the window centred in its area. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		if (!AcademyPhone.on) { // the phone puts its chat away for any window (AcademyPhone)
			chat(open() && overChat());
		}
		String head = String.valueOf(ui.all[HEAD].text), data = String.valueOf(ui.all[DATA].text);
		if (head.isEmpty()) {
			win.hidden = true;
			return;
		}
		win.hidden = false;
		if (evicted()) {
			laidHead = ""; // a face left the sprite cache (an LRU of 200): laid out again, which composes it again
		}
		if (!head.equals(laidHead) || !data.equals(laidData) || win.height != H()) {
			laidHead = head;
			laidData = data;
			layout(AcademyQuesting.fields(head), AcademyQuesting.rows(data));
		}
		Component holder = parentOf();
		if (holder != null) {
			root.width = root.baseWidth = holder.width;
			root.height = root.baseHeight = holder.height;
		}
		win.x = win.baseX = Math.max(0, (root.width - W()) / 2);
		win.y = win.baseY = Math.max(0, (root.height - H()) / 2);
		bar.update(list.x + list.width);
		if (list.scrollMaxV <= list.height) {
			bar.hide(); // the list fits: no bar, as the mockups
		}
		for (Object[] b : buttons) {
			Component face = (Component) b[0];
			int[] pal = (int[]) b[2];
			boolean lit = (Boolean) b[3] && ui.over((Component) b[1]);
			face.spriteId = box(face.width, face.height, lit ? lighter(pal) : pal);
		}
	}

	/** Whether a composed face the layout drew has left the sprite cache. */
	private static boolean evicted() {
		if (back.spriteId >= FACE_BASE && Component.sprites.get(back.spriteId) == null) {
			return true;
		}
		for (AcademyQuesting.Pool p : new AcademyQuesting.Pool[] {pool, listPool}) {
			for (int k = 0; k < p.s && k < p.sprites.size(); k++) {
				int id = p.sprites.get(k).spriteId;
				if (id >= FACE_BASE && id < FACE_BASE + 300 && Component.sprites.get(id) == null) {
					return true;
				}
			}
		}
		return false;
	}

	/** At the smallest canvases the window reaches down over the chat box: the chat is put away while it does (and
	 *  comes back when the window closes or moves clear), as the proposal's view 10. */
	private static boolean chatHidden;

	private static void chat(boolean over) {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId != CHAT_IFACE) {
				continue;
			}
			Component slot = InterfaceList.getComponent((int) p.key);
			if (slot == null) {
				return;
			}
			if (over && !slot.hidden) {
				slot.hidden = chatHidden = true;
			} else if (!over && chatHidden) {
				slot.hidden = chatHidden = false;
			}
			return;
		}
	}

	/** In the game loop: the wheel scrolls the list under the mouse. */
	public static void wheel() {
		if (open() && MouseWheel.wheelRotation != 0 && bar.wheel(ui, rowH())) {
			AcademyZoom.consumed = true;
		}
	}

	// ---- layout helpers (on AcademyQuesting's pools) ----

	private static String f(String[] r, int i) {
		return AcademyQuesting.field(r, i);
	}

	private static int n(String s, int d) {
		return AcademyQuesting.number(s, d);
	}

	private static Font font(int id) {
		return id == Sprites.b12FullId ? Fonts.b12Full : id == Sprites.p12FullId ? Fonts.p12Full : Fonts.p11Full;
	}

	/** Text with its baseline at y: from x (0), centred on x (1), or ending at x (2). Tags (<img=n>, <col>) kept. */
	private static Component text(AcademyQuesting.Pool p, String s, int x, int y, int color, int fontId, int halign) {
		if (p.t >= p.texts.size()) {
			return p.texts.get(p.texts.size() - 1);
		}
		Component c = p.texts.get(p.t++);
		Font fnt = font(fontId);
		int w = Math.max(1, fnt == null ? s.length() * 6 : fnt.getStringWidth(JagString.of(s))) + 2;
		c.hidden = false;
		c.font = fontId;
		c.color = color;
		c.halign = 0;
		c.valign = 0;
		c.text = JagString.of(s.equals("<") ? "<lt>" : s); // a lone "<" is text, not a tag
		c.x = c.baseX = halign == 1 ? x - w / 2 : halign == 2 ? x - w + 2 : x;
		c.y = c.baseY = y - (fnt == null ? 10 : fnt.topPadding());
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = 16;
		return c;
	}

	private static Component sprite(AcademyQuesting.Pool p, int id, int x, int y, int w, int h) {
		Component c = p.sprites.get(Math.min(p.s++, p.sprites.size() - 1));
		c.hidden = false;
		c.spriteId = id;
		c.alpha = 0;
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
		return c;
	}

	private static Component rect(AcademyQuesting.Pool p, int x, int y, int w, int h, int color) {
		Component c = p.rects.get(Math.min(p.r++, p.rects.size() - 1));
		c.hidden = false;
		c.color = color;
		c.alpha = 0;
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
		return c;
	}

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

	/** A button: its face in a palette (lit under the mouse when [live]), its label centred, the world's hit. */
	private static void button(AcademyQuesting.Pool p, Component parent, int id, int x, int y, int w, int h, String label, int[] pal, int color, boolean live) {
		Component face = sprite(p, box(w, h, pal), x, y, w, h);
		Font fnt = font(Sprites.p12FullId);
		text(p, label, x + w / 2, y + h / 2 + (fnt == null ? 12 : fnt.topPadding()) / 2 - 1, color, Sprites.p12FullId, 1);
		if (id > 0) {
			hit(id, parent, x, y, w, h, null, label);
			buttons.add(new Object[] {face, ui.all[id], pal, live});
		}
	}

	/** A chip (a tab, a choice): red when on. */
	private static int chip(AcademyQuesting.Pool p, Component parent, int id, int x, int y, String label, boolean on) {
		int w = AcademyQuesting.width(label, Sprites.p12FullId) + 14, h = 21;
		button(p, parent, id, x, y, w, h, label, on ? RED : DARK, on ? WHITE : ORANGE, !on);
		return w;
	}

	private static void tick(AcademyQuesting.Pool p, int x, int y, boolean on, boolean dim) {
		sprite(p, tickFace(on), x, y, 13, 13).alpha = dim ? 140 : 0;
	}

	private static void panel(AcademyQuesting.Pool p, int x, int y, int w, int h) {
		sprite(p, box(w, h, new int[] {FILL, RULE, RULE}, EDGE), x, y, w, h);
	}

	private static void hideHits() {
		for (int id = TAB; id <= MY_ROLE; id++) {
			if (ui.all[id] != null) ui.all[id].hidden = true;
		}
	}

	private static java.util.List<String> wrap(String s, int width, int fontId) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			String next = line.length() == 0 ? word : line + " " + word;
			if (AcademyQuesting.width(next, fontId) > width && line.length() > 0) {
				lines.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(next);
			}
		}
		if (line.length() > 0) lines.add(line.toString());
		return lines;
	}

	private static int paragraph(AcademyQuesting.Pool p, String s, int x, int y, int width, int color) {
		for (String l : wrap(s, width, Sprites.p11FullId)) {
			text(p, l, x, y, color, Sprites.p11FullId, 0);
			y += 14;
		}
		return y;
	}

	private static void begin(AcademyQuesting.Pool p) {
		p.t = p.i = p.s = p.r = 0;
	}

	private static void end(AcademyQuesting.Pool p) {
		for (int k = p.t; k < p.texts.size(); k++) p.texts.get(k).hidden = true;
		for (int k = p.i; k < p.items.size(); k++) p.items.get(k).hidden = true;
		for (int k = p.s; k < p.sprites.size(); k++) p.sprites.get(k).hidden = true;
		for (int k = p.r; k < p.rects.size(); k++) p.rects.get(k).hidden = true;
	}

	/** The <img> tag of a name icon kind (the server's NameIcon). */
	static String icon(int kind) {
		return AcademyNameIcons.tag(kind).toString();
	}

	/** The name icons a fill kind shows (the server's GroupFinder.Kind: people, co-pilots, residents, RL agents, scripted bots). */
	private static final int[][] KIND_ICONS = {{AcademyNameIcons.HUMAN, AcademyNameIcons.MOBILE}, {AcademyNameIcons.COPILOT}, {AcademyNameIcons.RESIDENT}, {AcademyNameIcons.RL_AGENT}, {AcademyNameIcons.BOT}};
	private static final String[] KIND_NAMES = {"People", "Co-pilots", "Residents", "RL agents", "Scripted bots"},
		KIND_NAMES_NO_AI = {"People", "Co-pilots", "Resident bots", "Trained bots", "Scripted bots"}; // AcademyAiPlay off: bots, never agents
	private static final String[] LOOTS = {"FFA", "LootShare", "CoinShare"};

	private static int lootColour(int loot) {
		return loot == 0 ? YELLOW : GREEN;
	}

	// ---- the frame: title, close, tabs, the two panels ----

	private static int LX, LY, LW, LH, RX, RW;

	private static void layout(String[] head, java.util.List<String[]> data) {
		int was = page;
		page = n(f(head, 0), LIST);
		if (page != was) list.scrollY = 0;
		int w = W(), h = H();
		win.width = win.baseWidth = w;
		win.height = win.baseHeight = h;
		back.spriteId = windowFace(w, h);
		back.width = back.baseWidth = w;
		back.height = back.baseHeight = h;
		buttons.clear();
		hideHits();
		list.hidden = true;
		begin(pool);
		begin(listPool);
		text(pool, "Group Finder", w / 2, 21, ORANGE, Sprites.b12FullId, 1);
		button(pool, win, CLOSE, w - 26, 5, 20, 19, "X", DARK, ORANGE, true);
		// the tabs: the page's own on; Your group while in a group or looking for a match
		int tab = page == GROUP_PAGE || page == MATCH ? 4 : page == DUELS ? 3 : n(f(head, 1), 0);
		String[] names = {"Bosses", "Minigames", "Skilling", "Duels"};
		int x = 12;
		for (int i = 0; i < 4; i++) {
			x += chip(pool, win, TAB + i, x, 36, names[i], tab == i) + 5;
		}
		if ((VarpDomain.varp[VARP_STATE] & 7) != 0 || tab == 4) {
			int tw = AcademyQuesting.width("Your group", Sprites.p12FullId) + 14;
			chip(pool, win, TAB + 4, w - 12 - tw, 36, "Your group", tab == 4);
		}
		LX = 12; LY = 64; RW = 222; LH = h - LY - 12; LW = w - 24 - 8 - RW; RX = LX + LW + 8;
		panel(pool, LX, LY, LW, LH);
		panel(pool, RX, LY, RW, LH);
		int top = page == GROUP_PAGE || page == MATCH ? 26 : 22;
		showList(top, content(data)); // its width before the rows are drawn to it
		list.hidden = page == CREATE_PAGE;
		switch (page) {
			case CREATE_PAGE: create(head, data); break;
			case GROUP_PAGE: group(head, data); break;
			case DUELS: duels(head, data); break;
			case MATCH: match(head, data); break;
			default: list(head, data);
		}
		end(pool);
		end(listPool);
	}

	/** How tall the left list's rows will be. */
	private static int content(java.util.List<String[]> data) {
		int h = 0;
		for (String[] r : data) {
			switch (r[0]) {
				case "A": h += rowH(); break;
				case "D": h += rowH(); break;
				case "M": h += phone() ? 52 : 46; break;
				case "E": case "I": h += phone() ? 48 : 42; break;
				default:
			}
		}
		return page == DUELS ? h + 64 : h;
	}

	/** The left panel's scrolling list, [content] tall. */
	private static void showList(int top, int content) {
		list.hidden = false;
		list.x = list.baseX = LX + 2;
		list.y = list.baseY = LY + top;
		list.width = list.baseWidth = LW - 4 - (content > LH - top - 2 ? 16 : 0);
		list.height = list.baseHeight = LH - top - 2;
		list.scrollMaxV = Math.max(list.height, content);
		list.scrollY = Math.min(list.scrollY, list.scrollMaxV - list.height);
	}

	private static void header(String a, String b, String c) {
		text(pool, a, LX + 36, LY + 16, LABEL, Sprites.p12FullId, 0);
		text(pool, b, LX + LW - 66, LY + 16, LABEL, Sprites.p12FullId, 1);
		text(pool, c, LX + LW - 24, LY + 16, LABEL, Sprites.p12FullId, 1);
	}

	/** The right panel's title, and a key-value line. */
	private static int title(String s, int y) {
		text(pool, s, RX + RW / 2, y + 14, ORANGE, Sprites.p12FullId, 1);
		return y + 22;
	}

	private static int kv(String k, String v, int color, int y) {
		text(pool, k, RX + 8, y + 13, LABEL, Sprites.p12FullId, 0);
		text(pool, v, RX + RW - 8, y + 13, color, Sprites.p12FullId, 2);
		return y + 20;
	}

	private static int sub(String s, int y) {
		rect(pool, RX + 6, y + 2, RW - 12, 1, DARK_LINE);
		text(pool, s, RX + 8, y + 17, ORANGE, Sprites.p12FullId, 0);
		return y + 22;
	}

	/** The fill kinds as rows: a tick, the kind's icons, its name, why it is greyed; the whole row is the hit. */
	private static int kinds(java.util.List<String[]> data, int y, String rlNote) {
		for (String[] r : data) {
			if (!r[0].equals("K")) continue;
			int k = n(f(r, 1), 0);
			if (!AcademyAiPlay.kind(k)) continue; // no co-pilot fill while AI play is off
			boolean on = f(r, 2).equals("1"), dim = !f(r, 3).isEmpty();
			int kx = RX + 8;
			tick(pool, kx, y + 2, on, dim);
			kx += 18;
			StringBuilder icons = new StringBuilder();
			for (int kind : KIND_ICONS[k]) icons.append(icon(kind));
			text(pool, icons + "<col=" + Integer.toHexString(dim ? GREY : on ? WHITE : ORANGE) + ">" + AcademyAiPlay.says(KIND_NAMES, KIND_NAMES_NO_AI)[k], kx, y + 13, dim ? GREY : WHITE, Sprites.p12FullId, 0);
			String why = dim ? f(r, 3) : k == 3 ? rlNote : "";
			if (!why.isEmpty()) text(pool, why, RX + RW - 8, y + 12, WHY, Sprites.p11FullId, 2);
			hit(KIND + k, win, RX + 4, y, RW - 8, kindH(), AcademyAiPlay.says(KIND_NAMES, KIND_NAMES_NO_AI)[k], dim ? "Why" : on ? "Untick" : "Tick");
			y += kindH() + 1;
		}
		return y;
	}

	// ---- LIST: an activity tab ----
	private static void list(String[] head, java.util.List<String[]> data) {
		header("Activity", "Team", "Wait");
		int y = 0, k = 0, rh = rowH();
		for (String[] r : data) {
			if (!r[0].equals("A")) continue;
			boolean sel = f(r, 6).equals("1"), off = f(r, 5).equals("1");
			if (sel) rect(listPool, 0, y, list.width, rh, SEL);
			sprite(listPool, n(f(r, 4), 197), 4, y + (rh - 25) / 2, 25, 25).alpha = off ? 150 : 0;
			int base = y + rh / 2 + 5;
			text(listPool, f(r, 1), 34, base, off ? GREY : sel ? WHITE : ORANGE, Sprites.p12FullId, 0);
			text(listPool, f(r, 2), LW - 4 - 66, base, off ? GREY : YELLOW, Sprites.p12FullId, 1);
			String wait = f(r, 3);
			text(listPool, wait, LW - 4 - 24, base, wait.equals("-") || off ? GREY : YELLOW, Sprites.p12FullId, 1);
			if (k < ROWS) hit(ROW + k++, list, 0, y, list.width, rh, f(r, 1), "Select");
			y += rh;
		}
		showList(22, y);
		// the right panel: the activity, its needs, its open groups, the filter, Find group and Create
		int ry = title(f(head, 2), LY + 4);
		ry = kv("Needs", f(head, 3), WHITE, ry);
		ry = sub("Open groups", ry);
		int g = 0;
		for (String[] r : data) {
			if (!r[0].equals("G")) continue;
			ry = card(r, ry, GROUP + g++, true);
		}
		if (g == 0) {
			text(pool, "None yet: Find group starts one.", RX + 8, ry + 12, GREY, Sprites.p11FullId, 0);
			ry += 18;
		}
		ry = sub("Fill empty places with", ry + 2);
		kinds(data, ry, "");
		int by = LY + LH - 30;
		button(pool, win, FIND, RX + 6, by, (RW - 18) / 2, 23, "Find group", RED, WHITE, true);
		button(pool, win, CREATE, RX + 12 + (RW - 18) / 2, by, (RW - 18) / 2, 23, "Create", DARK, ORANGE, true);
	}

	/** An open group's card: kind icon, leader, members, loot rule and wants, Join. */
	private static int card(String[] r, int y, int id, boolean join) {
		int ch = phone() ? 44 : 38;
		sprite(pool, box(RW - 12, ch, new int[] {CARD, DARK_LINE, DARK_LINE}), RX + 6, y, RW - 12, ch);
		boolean invited = f(r, 5).equals("1");
		text(pool, icon(n(f(r, 2), 3)) + f(r, 1) + (invited ? " <col=00ff00>invited" : ""), RX + 11, y + 15, WHITE, Sprites.p12FullId, 0);
		text(pool, f(r, 3), RX + RW - 56, y + 15, YELLOW, Sprites.p12FullId, 2);
		// the world's line: the loot rule first (if the activity has one), then what the group wants
		String rules = f(r, 4);
		String loot = "";
		for (String l : new String[] {"FFA", "LootShare", "CoinShare", "own"}) {
			if (rules.equals(l) || rules.startsWith(l + " · ")) loot = l;
		}
		int lc = loot.equals("own") ? GREY : loot.equals("FFA") ? YELLOW : GREEN;
		text(pool, "<col=" + Integer.toHexString(lc) + ">" + loot + "<col=" + Integer.toHexString(WHY) + ">" + rules.substring(loot.length()), RX + 11, y + 31, WHY, Sprites.p11FullId, 0);
		if (join) button(pool, win, id, RX + RW - 50, y + 7, 40, ch - 14, "Join", DARK, ORANGE, true);
		return y + ch + 4;
	}

	// ---- CREATE ----
	private static void create(String[] head, java.util.List<String[]> data) {
		int x0 = LX + 10, cx = LX + 100, y = LY + 10, step = phone() ? 40 : 34;
		text(pool, "Activity", x0, y + 15, LABEL, Sprites.p12FullId, 0);
		sprite(pool, n(f(head, 3), 197), cx, y + 1, 25, 25);
		text(pool, f(head, 2), cx + 30, y + 17, WHITE, Sprites.p12FullId, 0);
		y += step;
		int size = n(f(head, 4), 1), min = n(f(head, 5), 1), max = n(f(head, 6), 1);
		text(pool, "Team size", x0, y + 15, LABEL, Sprites.p12FullId, 0);
		button(pool, win, SIZE, cx, y, 22, 21, "-", DARK, ORANGE, size > min);
		text(pool, String.valueOf(size), cx + 34, y + 15, WHITE, Sprites.p12FullId, 1);
		button(pool, win, SIZE + 1, cx + 46, y, 22, 21, "+", DARK, ORANGE, size < max);
		text(pool, min == max ? String.valueOf(min) : min + " to " + max, cx + 76, y + 15, GREY, Sprites.p11FullId, 0);
		y += step;
		text(pool, "Roles", x0, y + 15, LABEL, Sprites.p12FullId, 0);
		String places = f(head, 14);
		int tanks = n(f(head, 7), -1);
		if (!places.isEmpty()) {
			for (String l : wrap(places, LX + LW - cx - 8, Sprites.p12FullId)) {
				text(pool, l, cx, y + 15, WHITE, Sprites.p12FullId, 0);
				y += 16;
			}
			y += step - 16;
		} else {
			int x = cx;
			x += chip(pool, win, ROLE, x, y, "Tank " + Math.max(0, tanks), tanks > 0) + 4;
			x += chip(pool, win, ROLE + 1, x, y, "Damage " + (tanks < 0 ? size : size - tanks), tanks >= 0) + 4;
			chip(pool, win, ROLE + 2, x, y, "Any", tanks < 0);
			y += step;
		}
		text(pool, "Needs", x0, y + 15, LABEL, Sprites.p12FullId, 0);
		int combat = n(f(head, 8), 0), x = cx;
		tick(pool, x, y + 4, combat > 0, false);
		hit(NEED, win, x, y, 100, 21, null, "Combat");
		text(pool, combat > 0 ? "Combat " + combat + "+" : "Combat", x + 17, y + 15, WHITE, Sprites.p12FullId, 0);
		String own = f(head, 10);
		if (!own.isEmpty()) {
			x += 100;
			tick(pool, x, y + 4, f(head, 9).equals("1"), false);
			hit(NEED + 1, win, x, y, LX + LW - x - 6, 21, null, "Toggle");
			text(pool, own, x + 17, y + 15, WHITE, Sprites.p12FullId, 0);
		}
		y += step;
		text(pool, "Loot", x0, y + 15, LABEL, Sprites.p12FullId, 0);
		int loot = n(f(head, 11), 0);
		if (f(head, 12).equals("1")) {
			x = cx;
			String[] chips = {"Off", "LootShare", "CoinShare"};
			for (int i = 0; i < 3; i++) x += chip(pool, win, LOOT + i, x, y, chips[i], loot == i) + 4;
		} else {
			text(pool, "own: nothing to share", cx, y + 15, GREY, Sprites.p12FullId, 0);
		}
		y += step;
		text(pool, "Who may fill", x0, y + 15, LABEL, Sprites.p12FullId, 0);
		x = cx;
		for (String[] r : data) {
			if (!r[0].equals("K")) continue;
			int k = n(f(r, 1), 0);
			if (!AcademyAiPlay.kind(k)) continue; // no co-pilot fill while AI play is off
			boolean dim = !f(r, 3).isEmpty();
			tick(pool, x, y + 4, f(r, 2).equals("1"), dim);
			StringBuilder icons = new StringBuilder();
			for (int kind : KIND_ICONS[k]) icons.append(icon(kind));
			text(pool, icons.toString(), x + 15, y + 15, WHITE, Sprites.p12FullId, 0);
			int kw = 16 + 14 * KIND_ICONS[k].length + 6;
			hit(KIND + k, win, x, y, kw, 21, AcademyAiPlay.says(KIND_NAMES, KIND_NAMES_NO_AI)[k] + (dim ? ": " + f(r, 3) : ""), dim ? "Why" : "Toggle");
			x += kw;
		}
		y += step;
		text(pool, "People first", x0, y + 15, LABEL, Sprites.p12FullId, 0);
		int first = n(f(head, 13), 30);
		int[] firsts = {0, 30, 120, -1};
		String[] labels = {"0:00", "0:30", "2:00", "Always"};
		x = cx;
		for (int i = 0; i < 4; i++) x += chip(pool, win, FIRST + i, x, y, labels[i], first == firsts[i]) + 4;
		// the right panel: how it is listed, and the loot rules
		int ry = title("Listed as", LY + 4);
		for (String[] r : data) {
			if (r[0].equals("L")) {
				int top = ry;
				ry = card(new String[] {"G", f(r, 1), f(r, 2), f(r, 3), f(r, 4), "0"}, ry, 0, false);
				if (f(r, 4).contains("you: ")) hit(MY_ROLE, win, RX + 6, top, RW - 12, ry - top - 4, "Your place", "Change role");
			}
		}
		ry = sub("The loot rules", ry + 2);
		ry = paragraph(pool, "<col=ffff00>Off:<col=ffffff> drops go to whoever the game gives them to.", RX + 8, ry + 12, RW - 16, WHITE);
		ry = paragraph(pool, "<col=00ff00>LootShare:<col=ffffff> 2009's: each drop goes to one member, and the chances even out over time.", RX + 8, ry + 4, RW - 16, WHITE);
		paragraph(pool, "<col=00ff00>CoinShare:<col=ffffff> drops worth 20,000+ are sold, and the coins are split by each member's share of the fight.", RX + 8, ry + 4, RW - 16, WHITE);
		int by = LY + LH - 30;
		button(pool, win, CREATE, RX + 6, by, (RW - 18) / 2, 23, "Create group", RED, WHITE, true);
		button(pool, win, BACK, RX + 12 + (RW - 18) / 2, by, (RW - 18) / 2, 23, "Back", DARK, ORANGE, true);
	}

	// ---- GROUP: Your group ----
	private static void strip(String[] steps, int now) {
		int x = LX + 8;
		for (int i = 0; i < steps.length; i++) {
			if (i > 0) {
				text(pool, ">", x, LY + 17, GREY, Sprites.p11FullId, 0);
				x += 10;
			}
			text(pool, steps[i], x, LY + 17, i == now ? YELLOW : GREY, Sprites.p11FullId, 0);
			x += AcademyQuesting.width(steps[i], Sprites.p11FullId) + 6;
		}
		rect(pool, LX + 2, LY + 24, LW - 4, 1, DARK_LINE);
	}

	/** A member's two lines: kind icon, name (crown for the leader), Ready; combat, role and a note. */
	private static int member(String[] r, int y, boolean readyCol) {
		int mh = phone() ? 52 : 46, w = list.width;
		boolean ready = f(r, 6).equals("1");
		text(listPool, icon(n(f(r, 1), 3)) + f(r, 2) + (f(r, 7).equals("1") ? " <img=1>" : ""), 8, y + 18, WHITE, Sprites.p12FullId, 0);
		if (readyCol) text(listPool, ready ? "Ready" : "Not ready", w - 8, y + 18, ready ? GREEN : YELLOW, Sprites.p12FullId, 2);
		else if (!f(r, 8).isEmpty()) text(listPool, f(r, 8), w - 8, y + 18, GREEN, Sprites.p12FullId, 2);
		StringBuilder meta = new StringBuilder();
		if (n(f(r, 3), 0) > 0) meta.append("Combat ").append(f(r, 3));
		for (int i : new int[] {4, 5}) {
			if (!f(r, i).isEmpty()) meta.append(meta.length() > 0 ? " · " : "").append(f(r, i));
		}
		text(listPool, meta.toString(), 8, y + 36, LABEL, Sprites.p11FullId, 0);
		rect(listPool, 0, y + mh - 1, w, 1, DARK_LINE);
		if (readyCol && f(r, 5).startsWith("you")) hit(MY_ROLE, list, 0, y, w, mh, f(r, 4), "Change role"); // your place, the next free kind of it
		return y + mh;
	}

	private static int empty(String a, String right, String line, int y) {
		int mh = phone() ? 48 : 42, w = list.width;
		sprite(listPool, dashedFace(w - 16, mh - 8), 8, y + 5, w - 16, mh - 8);
		text(listPool, a, 20, y + 21, GREY, Sprites.p12FullId, 0);
		if (!right.isEmpty()) text(listPool, right, w - 20, y + 21, YELLOW, Sprites.p12FullId, 2);
		text(listPool, line, 20, y + 36, LABEL, Sprites.p11FullId, 0);
		return y + mh;
	}

	private static void group(String[] head, java.util.List<String[]> data) {
		int state = n(f(head, 5), 1), kills = n(f(head, 13), 0);
		String in = f(head, 17).isEmpty() ? "In" : f(head, 17);
		strip(new String[] {"Forming " + f(head, 6) + "/" + f(head, 7), "All ready", in, kills > 0 ? "Kills " + kills : "Kills", "Done"},
			state == 1 ? 0 : state == 2 ? 1 : state == 3 ? (kills > 0 ? 3 : 2) : 4);
		int y = 0;
		for (String[] r : data) {
			if (r[0].equals("M")) y = member(r, y, state < 3);
			else if (r[0].equals("I")) y = empty("Invited: " + f(r, 1), AcademyQuesting.number(f(r, 2), 0) + "s", AcademyAiPlay.says("Their place is held while their agent answers.", "Their place is held while they answer."), y);
			else if (r[0].equals("E")) {
				long left = n(f(r, 1), -1);
				y = empty("Empty place", left > 0 ? String.format("%d:%02d", left / 60, left % 60) : "", f(r, 2), y);
			}
		}
		showList(26, y);
		int ry = title(f(head, 1), LY + 4);
		ry = kv("Activity", f(head, 2), WHITE, ry);
		ry = kv("Leader", f(head, 3), WHITE, ry);
		ry = kv("Chat", "Clan: " + f(head, 1), WHITE, ry);
		int loot = n(f(head, 4), 0);
		boolean lootable = f(head, 15).equals("1");
		ry = kv("Loot", lootable ? LOOTS[loot] : "own", lootable ? lootColour(loot) : GREY, ry);
		int mask = n(f(head, 11), 1);
		StringBuilder fills = new StringBuilder();
		for (int k = 0; k < 5; k++) if ((mask >> k & 1) != 0) fills.append(icon(KIND_ICONS[k][0]));
		ry = kv("Fills", fills.toString(), WHITE, ry);
		int size = n(f(head, 7), 0), min = n(f(head, 18), size), max = n(f(head, 19), size);
		if (state == 1 && f(head, 8).equals("1") && min < max) {
			int held = n(f(head, 20), size);
			text(pool, "Team size", RX + 8, ry + 15, LABEL, Sprites.p12FullId, 0);
			int x = RX + RW - 86;
			button(pool, win, SIZE, x, ry, 24, 21, "-", DARK, ORANGE, size > Math.max(held, min));
			text(pool, String.valueOf(size), x + 39, ry + 15, WHITE, Sprites.p12FullId, 1);
			button(pool, win, SIZE + 1, x + 54, ry, 24, 21, "+", DARK, ORANGE, size < max);
			ry += 25;
		}
		if (f(head, 12).equals("1")) {
			int x = RX + 8;
			String[] chips = {"Off", "LootShare", "CoinShare"};
			for (int i = 0; i < 3; i++) x += chip(pool, win, LOOT + i, x, ry + 2, chips[i], loot == i) + 3;
			ry += 26;
		}
		if (kills > 0) ry = kv("Time", f(head, 14), WHITE, kv("Kills", String.valueOf(kills), WHITE, ry));
		int by = LY + LH - 30;
		boolean ready = f(head, 10).equals("1");
		if (state < 3) button(pool, win, READY, RX + 6, by - 30, RW - 12, 25, ready ? "Not ready" : "Ready", GO, WHITE, true);
		String tp = f(head, 9);
		button(pool, win, TELEPORT, RX + 6, by, (RW - 18) / 2, 23, tp.isEmpty() || tp.equals("none") ? "Teleport" : "Teleport " + tp, DARK,
			tp.isEmpty() ? ORANGE : GREY, tp.isEmpty());
		button(pool, win, LEAVE, RX + 12 + (RW - 18) / 2, by, (RW - 18) / 2, 23, "Leave", DARK, RED_TEXT, true);
	}

	// ---- DUELS: matchmaking ----
	private static void duels(String[] head, java.util.List<String[]> data) {
		header("Kit", "Rating", "Wait");
		int y = 0, k = 0, rh = rowH();
		for (String[] r : data) {
			if (!r[0].equals("D")) continue;
			boolean sel = f(r, 4).equals("1");
			if (sel) rect(listPool, 0, y, list.width, rh, SEL);
			sprite(listPool, 197, 4, y + (rh - 25) / 2, 25, 25);
			int base = y + rh / 2 + 5;
			text(listPool, f(r, 1), 34, base, sel ? WHITE : ORANGE, Sprites.p12FullId, 0);
			String rating = f(r, 2);
			text(listPool, rating, LW - 4 - 74, base, YELLOW, rating.startsWith("Novice") ? Sprites.p11FullId : Sprites.p12FullId, 1);
			text(listPool, f(r, 3), LW - 4 - 24, base, GREY, Sprites.p12FullId, 1);
			if (k < ROWS) hit(ROW + k++, list, 0, y, list.width, rh, f(r, 1), "Select");
			y += rh;
		}
		y = paragraph(listPool, "Rated duels in the kit, as on the wall. Your rating comes from your kit duels on this world. The champion tiers are Novice, Adept, Expert and Champion.",
			8, y + 16, list.width - 16, LABEL);
		showList(22, y);
		int ry = title(f(head, 2), LY + 4);
		ry = kv("Your rating", f(head, 3), YELLOW, ry);
		ry = kv("In range", f(head, 4), WHITE, ry);
		ry = sub("Fight against", ry);
		ry = kinds(data, ry, f(head, 7));
		text(pool, "People first", RX + 8, ry + 16, LABEL, Sprites.p12FullId, 0);
		ry += 22;
		int first = n(f(head, 5), 30), x = RX + 8;
		int[] firsts = {0, 30, 120, -1};
		String[] labels = {"0:00", "0:30", "2:00", "Always"};
		for (int i = 0; i < 4; i++) x += chip(pool, win, FIRST + i, x, ry, labels[i], first == firsts[i]) + 3;
		boolean searching = f(head, 6).equals("1");
		button(pool, win, FIND, RX + 6, LY + LH - 30, RW - 12, 23, searching ? "Looking for a match" : "Find match", searching ? DARK : RED, searching ? GREY : WHITE, !searching);
	}

	// ---- MATCH: the member panel of a match ----
	private static void match(String[] head, java.util.List<String[]> data) {
		boolean found = n(f(head, 2), 5) == 6;
		strip(new String[] {"Searching " + f(head, 3), "Match found", "Fight"}, found ? 1 : 0);
		int y = 0, rows = 0;
		for (String[] r : data) {
			if (!r[0].equals("M")) continue;
			y = member(r, y, found);
			rows++;
		}
		if (rows < 2) {
			long left = n(f(head, 5), -1);
			y = empty("Opponent", "", left > 0 ? "A person in your range first; a champion in " + left + "s." : left == 0 ? "A person in your range, or a champion." : "A person in your range.", y);
		}
		showList(26, y);
		int ry = title(f(head, 1), LY + 4);
		ry = kv("State", found ? "Match found" : "Searching", found ? GREEN : YELLOW, ry);
		ry = kv("Waited", f(head, 3), WHITE, ry);
		if (found) ry = kv("Your chance", f(head, 4), YELLOW, ry);
		text(pool, "Fight goes straight into the kit duel:", RX + 8, ry + 14, LABEL, Sprites.p11FullId, 0);
		text(pool, "both of you in the kit, yours back after.", RX + 8, ry + 28, LABEL, Sprites.p11FullId, 0);
		int by = LY + LH - 30;
		if (found) {
			boolean waiting = f(head, 6).equals("1");
			button(pool, win, FIGHT, RX + 6, by - 30, RW - 12, 25, waiting ? "Waiting for them" : "Fight", waiting ? DARK : GO, waiting ? GREY : WHITE, !waiting);
		}
		button(pool, win, LEAVE, RX + 6, by, RW - 12, 23, "Leave", DARK, RED_TEXT, true);
	}

	// ---- faces ----

	private static int faceId(String key) {
		Integer id = faceIds.get(key);
		if (id == null) {
			id = FACE_BASE + faceIds.size();
			faceIds.put(key, id);
		}
		return id;
	}

	private static int[] lighter(int[] pal) {
		return new int[] {mix(pal[0], 0xffffff, 0.12), pal[1], pal[2]};
	}

	private static int mix(int a, int b, double t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | g << 8 | bl;
	}

	/** A box: a 1 px edge, a light top-left and dark bottom-right inset, its fill. */
	static int box(int w, int h, int[] pal) {
		return box(w, h, pal, EDGE);
	}

	static int box(int w, int h, int[] pal, int edge) {
		int id = faceId("b" + w + "x" + h + ":" + pal[0] + ":" + pal[1] + ":" + pal[2] + ":" + edge);
		AcademyOsrsUi.face(id, w, h, s -> {
			java.util.Arrays.fill(s.pixels, pal[0]);
			for (int x = 1; x < w - 1; x++) {
				s.pixels[w + x] = pal[1];
				s.pixels[(h - 2) * w + x] = pal[2];
			}
			for (int y = 1; y < h - 1; y++) {
				s.pixels[y * w + 1] = pal[1];
				s.pixels[y * w + w - 2] = pal[2];
			}
			AcademyQuesting.border(s, 0, edge);
		});
		return id;
	}

	/** The mockup's window: a 3 px checker frame, a dark edge, the fill, the title band. */
	private static int windowFace(int w, int h) {
		int id = faceId("w" + w + "x" + h);
		AcademyOsrsUi.face(id, w, h, s -> {
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					s.pixels[y * w + x] = ((x >> 1) + (y >> 1) & 1) == 0 ? 0x4a4b44 : 0x33342f;
				}
			}
			AcademyQuesting.border(s, 0, 0x010101);
			for (int y = 3; y < h - 3; y++) {
				for (int x = 3; x < w - 3; x++) {
					boolean edge = x == 3 || y == 3 || x == w - 4 || y == h - 4;
					s.pixels[y * w + x] = edge ? EDGE : y < 30 ? TITLE_BAND : y < 32 ? DARK_LINE : FILL;
				}
			}
		});
		return id;
	}

	private static int tickFace(boolean on) {
		int id = faceId("t" + on);
		AcademyOsrsUi.face(id, 13, 13, s -> {
			java.util.Arrays.fill(s.pixels, 0x241f19);
			AcademyQuesting.border(s, 0, 0x010101);
			for (int i = 1; i < 12; i++) {
				s.pixels[12 * 13 + i] = RULE;
				s.pixels[i * 13 + 12] = RULE;
				s.pixels[13 + i] = 0x16130f;
			}
			if (on) {
				int[][] pts = {{3, 6}, {4, 7}, {5, 8}, {6, 7}, {7, 6}, {8, 5}, {9, 4}, {10, 3}};
				for (int[] p : pts) {
					s.pixels[p[1] * 13 + p[0]] = GREEN;
					s.pixels[(p[1] + 1) * 13 + p[0]] = GREEN;
				}
			}
		});
		return id;
	}

	private static int dashedFace(int w, int h) {
		int id = faceId("d" + w + "x" + h);
		AcademyOsrsUi.face(id, w, h, s -> {
			java.util.Arrays.fill(s.pixels, 0x362e24);
			for (int x = 0; x < w; x++) {
				int c = (x / 3) % 2 == 0 ? 0x6b5f4c : 0x362e24;
				s.pixels[x] = c;
				s.pixels[(h - 1) * w + x] = c;
			}
			for (int y = 0; y < h; y++) {
				int c = (y / 3) % 2 == 0 ? 0x6b5f4c : 0x362e24;
				s.pixels[y * w] = c;
				s.pixels[y * w + w - 1] = c;
			}
		});
		return id;
	}

	// ---- the right-click entries: Invite while leading a group with room, Find match on a champion ----

	static final String INVITE = "Invite", FIND_MATCH = "Find match";

	/** MiniMenu.addPlayerEntries, for [other] named [label] (its name, icon and level, coloured). */
	public static void playerEntries(int playerIndex, int key, Player other, JagString label, int intArg2) {
		int v = VarpDomain.varp[VARP_STATE];
		if ((v & 7) == 1 && (v >> 11 & 1) != 0 && (v >> 12 & 1) != 0) {
			MiniMenu.add(-1, playerIndex, JagString.concatenate(new JagString[] {MiniMenu.COLOR_WHITE, label, JagString.of("<col=ffffff> to your group")}), intArg2, AcademyMenu.ACTION, JagString.of(INVITE), key);
		}
		if (other.nameKind == AcademyNameIcons.RL_AGENT && (v & 7) == 0) {
			MiniMenu.add(-1, playerIndex, JagString.concatenate(new JagString[] {MiniMenu.COLOR_WHITE, label}), intArg2, AcademyMenu.ACTION, JagString.of(FIND_MATCH), key);
		}
	}

	/** AcademyMenu.run: one of these was chosen; the world checks who and where (/groupfinder invite|match <name>, a player command). */
	static boolean run(int i) {
		String op = String.valueOf(MiniMenu.ops[i]);
		if (!op.equals(INVITE) && !op.equals(FIND_MATCH)) {
			return false;
		}
		String name = String.valueOf(MiniMenu.opBases[i]).replaceAll("<[^>]*>", "").replace(" to your group", "").replaceAll("\\s*\\((level|rating|skill)[^)]*\\)", "").trim();
		Cheat.sendCheatPacket(JagString.of("::/groupfinder " + (op.equals(INVITE) ? "invite " : "match ") + name));
		return true;
	}

	/** The clan list's world column for a group's channel: the world sends "@k<kind>@ <share>", drawn with the icon. */
	public static JagString column(JagString world) {
		String s = String.valueOf(world);
		if (!s.startsWith("@k")) {
			return world;
		}
		int end = s.indexOf('@', 2);
		if (end < 0) {
			return world;
		}
		return JagString.of(icon(AcademyQuesting.number(s.substring(2, end), 3)) + s.substring(end + 1));
	}
}
