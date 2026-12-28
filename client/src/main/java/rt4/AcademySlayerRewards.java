package rt4;

/**
 * academy: OSRS's Slayer Rewards window (interface 426) over 530's Buy tab (164). When 164 loads, the client adds OSRS's
 * window as components of its own after 530's 49, and while the world says it handles them (VARP's HANDLED bit,
 * the server's content.skill.slayer.SlayerRewardsInterface) 530's own are hidden. Laid out from OSRS's screenshots of each tab:
 *  - the steel window, its title and close button; the four 83 px tab buttons, the selected one red, and the reward
 *    points (the Skilling master's, titled Skilling Rewards, when the world opens it in its skilling mode: SKILLING);
 *  - Unlock: two columns of OSRS's panels under Gear and Capabilities headers, scrolled: the icon, a round checkbox
 *    (ticked once owned) or the tier circles of a tiered gear (filled green for each tier unlocked), the name, two lines
 *    of description, and the price on a line of its own at the foot. A tiered gear's panel shows its tier's own icon (AcademyObjIcons), goes dark with a
 *    Reclaim button when its item is lost, and on hover opens the unlock path: each tier's icon, name, what it does and
 *    its price on a green-to-grey timeline;
 *  - Extend: the extends the world sends (the skilling mode's), as Unlock's panels with no header, in Unlock's list;
 *  - Buy: OSRS's frameless grid, each item over its price;
 *  - Tasks: what the buttons do (the world's lines, with their costs), the assignment box, Cancel, Block, Block skill
 *    (the Skilling master's only), and the eight block slots, scrolled;
 *  - the confirm box (426:3's layout).
 *
 * Each Unlock entry is one text the world sends (ENTRY_DATA + i, fields split by "|", see the world's entryData); the
 * clickable parts are invisible layers whose ids the world knows (CLOSE..BLOCKED_NAME). The tab and the confirm box
 * come from VARP.
 */
public final class AcademySlayerRewards {
	public static final int IFACE = 164;
	private static final int OLD = 49; // 530's components
	static final int VARP = 3445, HANDLED = 0x100, CONFIRMING = 4, SKILLING = 0x800;
	// the components the world handles or fills in (server/src/main/content/skill/slayer/SlayerRewardsInterface.kt)
	static final int CLOSE = 49, TAB = 50, POINTS = 54, CONFIRM_TEXT = 55, BACK = 56, CONFIRM = 57;
	static final int ENTRIES = 24, ENTRY = 58, ENTRY_DATA = 82, RECLAIM = 106;
	static final int BUYS = 10, BUY = 130, BUY_ICON = 140, BUY_PRICE = 150;
	static final int TASK = 160, CANCEL = 161, BLOCK = 162, BLOCK_SKILL = 163, TASK_INFO = 166;
	// ids held by hidden layers, unused
	static final int[] RETIRED = {164, 165, 167};
	static final int BLOCKS = 8, BLOCKED = 168, BLOCKED_NAME = 176, VISUALS = 184;
	private static final String[] TABS = {"Unlock", "Extend", "Buy", "Tasks"};
	// OSRS's 488 x 325 window in the 512 x 334 main area; its tabs 83 wide from 11, 39; the content under them
	static final int W = 488, H = 325, MAIN_X = 10, TABS_X = 11, TABS_Y = 39, TAB_W = 83, TAB_H = 20, TAB_STEP = 86;
	static final int CONTENT_Y = 62, CONTENT_W = 468, CONTENT_H = 255, LIST_W = 452, BAR_W = 16;
	// Unlock's panels (two columns), headers; Buy's grid; Tasks' rows
	static final int PANEL_W = 222, PANEL_H = 70, PANEL_GAP = 4, HEADER_H = 20, CIRCLE = 8;
	static final int CELL_W = 90, CELL_H = 60, BOX_W = 268, BOX_H = 200, BUTTON_W = 85, BUTTON_H = 22;
	static final int SLOTS_Y = 106, SLOTS_H = CONTENT_H - SLOTS_Y, SLOT_H = 22, RECLAIM_W = 78, UNBLOCK_W = 81, BLOCK_SKILL_W = RECLAIM_W;
	static final int HOVER_W = 262, HOVER_TIERS = 4;
	// the hover waits this long on one cell, and not while the list was scrolled this recently or its thumb is held
	static final int TIP_DELAY = 500, SCROLL_QUIET = 300;
	// a panel's text clear of its 36 px icon: the name and description start PAD after it, the status top right
	static final int PAD = 6, TEXT_X = 4 + 36 + PAD, CHECK = 14;
	// a panel's description: this many lines of p11 above the price
	static final int DESC_LINES = 2;
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, GREY = 0x9f9f9f, RULE_OUTER = 0x2e2b23, RULE_INNER = 0x726451;
	private static final int GREEN = 0x0dc10d, NODE_LINE = 0x5a5246;
	// OSRS sprites (sprites/osrs): the button face and its hovered (red) one, close, the tick, the window's backing tile
	private static final int BUTTON = 812, BUTTON_HOVER = 813, CLOSE_X = 535, TICK = 1210, BACKING = 297;
	// the scrollbar's pieces (AcademyScrollbar's): arrows, thumb top, middle, bottom, track
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	// faces made here from OSRS's pieces: the window and confirm box (as before), and this pass's
	static final int FACE_WINDOW = 29230, FACE_BOX = 29236;
	static final int FACE_PANEL = 30700, FACE_CHECK = 30701, FACE_DOT_ON = 30703, FACE_DOT_OFF = 30704, FACE_NODE_ON = 30705,
		FACE_NODE_OFF = 30706, FACE_TAB = 30707, FACE_SMALL = 30709, FACE_RECLAIM = 30713, FACE_UNBLOCK = 30715,
		FACE_ASSIGNMENT = 30718;

	private static Component[] all;
	private static int next;
	private static boolean[] topLevel;
	private static Component root, window, background, closeFace, confirmBox, backFace, confirmFace, title, points;
	private static final Component[] tabFaces = new Component[4], tabTexts = new Component[4], pages = new Component[4];
	// Unlock
	private static Component list, gearHeader, capHeader;
	static final Component[] cells = new Component[ENTRIES], cellDark = new Component[ENTRIES], cellItem = new Component[ENTRIES],
		cellIcon = new Component[ENTRIES], cellCheck = new Component[ENTRIES], cellName = new Component[ENTRIES], cellDesc = new Component[ENTRIES],
		cellPrice = new Component[ENTRIES],
		reclaimFaces = new Component[ENTRIES], reclaimTexts = new Component[ENTRIES];
	private static final Component[][] cellDots = new Component[ENTRIES][HOVER_TIERS];
	// Buy, Tasks
	private static final Component[] buyCells = new Component[BUYS];
	private static Component cancelFace, blockFace, blockSkill, blockSkillFace, slots;
	private static final Component[] unblocks = new Component[BLOCKS], unblockFaces = new Component[BLOCKS];
	// the hover window
	static Component hover, hoverBack, hoverTitle, hoverCount;
	static final Component[] hoverEdges = new Component[4], hoverNodes = new Component[HOVER_TIERS], hoverLines = new Component[HOVER_TIERS],
		hoverIcons = new Component[HOVER_TIERS], hoverNames = new Component[HOVER_TIERS], hoverCosts = new Component[HOVER_TIERS],
		hoverTexts = new Component[HOVER_TIERS];
	private static final Scroll unlockScroll = new Scroll(), slotScroll = new Scroll();
	private static int winX = -1, winY, winDrawn = -1000;
	private static int frame; // update()'s count: one a drawn frame
	private static int tipCell = -1;
	private static long tipSince, scrolledAt = -SCROLL_QUIET;
	private static long handledClick;

	/** A scrolled list: its layer, its scrollbar's pieces, the content's height and where it's scrolled to. */
	static final class Scroll {
		Component view;
		Component[] bar;
		int scroll, content, drag = -1;
	}

	/** Block slot i's row (its op Unblock). */
	static int blocked(int i) {
		return BLOCKED + i;
	}

	/** Block slot i's text: its task, Empty, or what it needs. */
	static int blockedName(int i) {
		return BLOCKED_NAME + i;
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE) {
			return;
		}
		Component[] old = InterfaceList.components[IFACE];
		if (old == null || old.length != OLD) {
			return; // not the 164 this was laid out against
		}
		all = java.util.Arrays.copyOf(old, OLD + 700);
		topLevel = new boolean[OLD];
		for (int i = 0; i < OLD; i++) {
			topLevel[i] = old[i] != null && old[i].overlayer == -1;
		}
		next = VISUALS;
		build();
		all = java.util.Arrays.copyOf(all, next);
		InterfaceList.components[IFACE] = all;
	}

	/** The components, built without a cache: for tests and offscreen renders. */
	static Component[] build(int size) {
		all = new Component[size];
		next = VISUALS;
		build();
		return all = java.util.Arrays.copyOf(all, next);
	}

	private static void build() {
		root = layer(null, 0, 0, 512, 334);
		background = sprite(root, FACE_WINDOW, 12, 4, W, H); // before the window: if3 children draw in id order
		window = layer(root, 12, 4, W, H);
		title = text(window, 0, 7, W, 20, Sprites.b12FullId, ORANGE, 1);
		title.text = JagString.of("Slayer Rewards");
		closeFace = sprite(window, AcademyExchange.osrs(CLOSE_X), W - 33, 6, 26, 23);
		hit(CLOSE, window, W - 33, 6, 26, 23, "Close");
		for (int i = 0; i < 4; i++) { // OSRS's tab buttons, the selected one red
			int x = TABS_X + i * TAB_STEP;
			tabFaces[i] = sprite(window, FACE_TAB, x, TABS_Y, TAB_W, TAB_H);
			tabTexts[i] = text(window, x, TABS_Y, TAB_W, TAB_H, Sprites.p11FullId, ORANGE, 1);
			tabTexts[i].text = JagString.of(TABS[i]);
			hit(TAB + i, window, x, TABS_Y, TAB_W, TAB_H, TABS[i]);
		}
		points = text(window, TABS_X + 4 * TAB_STEP, TABS_Y, W - 11 - (TABS_X + 4 * TAB_STEP), TAB_H, Sprites.p12FullId, ORANGE, 2, POINTS);
		for (int i = 0; i < 4; i++) {
			pages[i] = layer(window, MAIN_X, CONTENT_Y, CONTENT_W, CONTENT_H);
		}
		buildUnlock(pages[0]);
		text(pages[1], 0, 0, CONTENT_W, 200, Sprites.p12FullId, ORANGE, 1).text = JagString.of("There are no task extensions to unlock."); // the extends, when the world sends some, are laid out in Unlock's list
		buildBuy(pages[2]);
		buildTasks(pages[3]);
		buildConfirm();
		buildHover();
	}

	private static void buildUnlock(Component page) {
		list = layer(page, 0, 0, LIST_W, CONTENT_H);
		unlockScroll.view = list;
		unlockScroll.bar = scrollbar(page, LIST_W, 0, CONTENT_H);
		gearHeader = text(list, 0, 0, LIST_W, HEADER_H, Sprites.b12FullId, ORANGE, 1);
		gearHeader.text = JagString.of("Gear");
		capHeader = text(list, 0, 0, LIST_W, HEADER_H, Sprites.b12FullId, ORANGE, 1);
		capHeader.text = JagString.of("Capabilities");
		for (int i = 0; i < ENTRIES; i++) { // OSRS's panel: a two-tone rule over the backing
			Component c = cells[i] = layer(list, 0, 0, PANEL_W, PANEL_H);
			sprite(c, FACE_PANEL, 0, 0, PANEL_W, PANEL_H);
			cellDark[i] = rect(c, 2, 2, PANEL_W - 4, PANEL_H - 4, 0, true);
			cellDark[i].alpha = 110;
			cellItem[i] = item(c, 4, 3);
			cellIcon[i] = sprite(c, -1, 4, 3, 36, 32);
			cellCheck[i] = sprite(c, FACE_CHECK, PANEL_W - 4 - CHECK, 4, CHECK, CHECK);
			for (int d = 0; d < HOVER_TIERS; d++) {
				cellDots[i][d] = sprite(c, FACE_DOT_OFF, 0, 5, CIRCLE, CIRCLE);
			}
			cellName[i] = text(c, TEXT_X, 4, PANEL_W - TEXT_X - 4, 16, Sprites.p12FullId, ORANGE, 0);
			cellDesc[i] = text(c, TEXT_X, 21, PANEL_W - TEXT_X - 4, 26, Sprites.p11FullId, ORANGE, 0); // two lines, beside the icon
			cellDesc[i].valign = 0;
			cellPrice[i] = text(c, 4, PANEL_H - 16, PANEL_W - 8, 14, Sprites.p11FullId, 0xff0000, 2); // the price on a line of its own
			text(c, 0, 0, 0, 0, Sprites.p11FullId, ORANGE, 0, ENTRY_DATA + i).hidden = true; // the world's text, laid out here
			hit(ENTRY + i, c, 0, 0, PANEL_W, PANEL_H, "Unlock");
			reclaimFaces[i] = sprite(c, FACE_RECLAIM, PANEL_W - RECLAIM_W - 6, PANEL_H - 25, RECLAIM_W, 20);
			reclaimTexts[i] = text(c, PANEL_W - RECLAIM_W - 6, PANEL_H - 25, RECLAIM_W, 20, Sprites.p11FullId, ORANGE, 1);
			reclaimTexts[i].text = JagString.of("Reclaim");
			hit(RECLAIM + i, c, PANEL_W - RECLAIM_W - 6, PANEL_H - 25, RECLAIM_W, 20, "Reclaim");
		}
	}

	private static void buildBuy(Component page) {
		for (int i = 0; i < BUYS; i++) { // OSRS's: the item over its price, no frame
			Component c = buyCells[i] = layer(page, (i % 5) * CELL_W, 4 + (i / 5) * CELL_H, CELL_W, CELL_H);
			Component icon = make(BUY_ICON + i, c, 5, (CELL_W - 36) / 2, 0, 36, 32);
			icon.outlineThickness = 1;
			icon.shadowColor = 0x302020;
			text(c, 0, 34, CELL_W, 14, Sprites.p12FullId, ORANGE, 1, BUY_PRICE + i);
			hit(BUY + i, c, (CELL_W - 36) / 2, 0, 36, 48, "Value", "Buy-1", "Buy-5", "Buy-10", "Buy-50");
		}
	}

	private static void buildTasks(Component tasks) {
		Component info = text(tasks, 0, 1, CONTENT_W, 44, Sprites.p11FullId, ORANGE, 1, TASK_INFO);
		info.valign = 0;
		sprite(tasks, FACE_ASSIGNMENT, 0, 46, 219, 39);
		text(tasks, 0, 48, 219, 18, Sprites.b12FullId, ORANGE, 1).text = JagString.of("Current assignment:");
		text(tasks, 0, 65, 219, 18, Sprites.p12FullId, WHITE, 1, TASK);
		cancelFace = sprite(tasks, FACE_SMALL, 222, 47, 54, TAB_H);
		text(tasks, 222, 47, 54, TAB_H, Sprites.p11FullId, ORANGE, 1).text = JagString.of("Cancel");
		hit(CANCEL, tasks, 222, 47, 54, TAB_H, "Cancel task");
		blockFace = sprite(tasks, FACE_SMALL, 279, 47, 54, TAB_H);
		text(tasks, 279, 47, 54, TAB_H, Sprites.p11FullId, ORANGE, 1).text = JagString.of("Block");
		hit(BLOCK, tasks, 279, 47, 54, TAB_H, "Block task");
		blockSkill = layer(tasks, 336, 47, BLOCK_SKILL_W, TAB_H); // the Skilling master's only: every task of the current one's skill
		blockSkillFace = sprite(blockSkill, FACE_RECLAIM, 0, 0, BLOCK_SKILL_W, TAB_H);
		text(blockSkill, 0, 0, BLOCK_SKILL_W, TAB_H, Sprites.p11FullId, ORANGE, 1).text = JagString.of("Block skill");
		hit(BLOCK_SKILL, blockSkill, 0, 0, BLOCK_SKILL_W, TAB_H, "Block skill");
		for (int id : RETIRED) {
			make(id, tasks, 0, 0, 0, 0, 0).hidden = true;
		}
		text(tasks, 0, 87, LIST_W, 18, Sprites.b12FullId, ORANGE, 1).text = JagString.of("Blocked tasks:");
		slots = layer(tasks, 0, SLOTS_Y, LIST_W, SLOTS_H);
		slotScroll.view = slots;
		slotScroll.bar = scrollbar(tasks, LIST_W, SLOTS_Y, SLOTS_H);
		slotScroll.content = BLOCKS * SLOT_H;
		for (int i = 0; i < BLOCKS; i++) {
			Component row = layer(slots, 0, i * SLOT_H, LIST_W, SLOT_H);
			text(row, 35, 0, 70, SLOT_H, Sprites.p12FullId, ORANGE, 0).text = JagString.of("Slot " + (i + 1) + ":");
			text(row, 105, 0, 236, SLOT_H, Sprites.p12FullId, WHITE, 1, blockedName(i));
			unblocks[i] = layer(row, 351, 1, UNBLOCK_W, 20);
			unblockFaces[i] = sprite(unblocks[i], FACE_UNBLOCK, 0, 0, UNBLOCK_W, 20);
			text(unblocks[i], 0, 0, UNBLOCK_W, 20, Sprites.p11FullId, ORANGE, 1).text = JagString.of("Unblock task");
			hit(blocked(i), unblocks[i], 0, 0, UNBLOCK_W, 20, "Unblock");
		}
	}

	private static void buildConfirm() {
		confirmBox = layer(window, (W - BOX_W) / 2, 77, BOX_W, BOX_H); // OSRS's (426:3): centred, 15 px below the middle
		Component box = backed(confirmBox, sprite(confirmBox, FACE_BOX, 0, 0, BOX_W, BOX_H));
		text(box, 10, 10, BOX_W - 20, 155, Sprites.p12FullId, ORANGE, 1, CONFIRM_TEXT);
		backFace = sprite(box, AcademyExchange.osrs(BUTTON), 33, 165, BUTTON_W, BUTTON_H);
		text(box, 33, 165, BUTTON_W, BUTTON_H, Sprites.p11FullId, ORANGE, 1).text = JagString.of("Back");
		hit(BACK, box, 33, 165, BUTTON_W, BUTTON_H, "Back");
		confirmFace = sprite(box, AcademyExchange.osrs(BUTTON), 150, 165, BUTTON_W, BUTTON_H);
		text(box, 150, 165, BUTTON_W, BUTTON_H, Sprites.p11FullId, ORANGE, 1).text = JagString.of("Confirm");
		hit(CONFIRM, box, 150, 165, BUTTON_W, BUTTON_H, "Confirm");
	}

	/** The unlock path window: the backing inside a black edge, the title, a row a tier on a timeline. Last, so on top. */
	private static void buildHover() {
		hover = layer(root, 0, 0, HOVER_W, 100);
		hoverBack = sprite(hover, AcademyExchange.osrs(BACKING), 0, 0, HOVER_W, 100);
		hoverBack.spriteTiling = true;
		for (int i = 0; i < 4; i++) {
			hoverEdges[i] = rect(hover, 0, 0, 1, 1, 0, true);
		}
		hoverTitle = text(hover, 8, 4, HOVER_W - 16, 18, Sprites.b12FullId, ORANGE, 0);
		hoverCount = text(hover, 8, 20, HOVER_W - 16, 14, Sprites.p11FullId, WHITE, 0); // a line of its own under the title
		for (int t = 0; t < HOVER_TIERS; t++) {
			hoverLines[t] = rect(hover, 11, 0, 2, 1, GREEN, true);
			hoverNodes[t] = sprite(hover, FACE_NODE_OFF, 7, 0, 10, 10);
			hoverIcons[t] = sprite(hover, -1, 24, 0, 36, 32);
			hoverNames[t] = text(hover, 64, 0, HOVER_W - 72, 16, Sprites.p12FullId, ORANGE, 0);
			hoverCosts[t] = text(hover, 64, 0, HOVER_W - 72, 14, Sprites.p11FullId, GREEN, 0);
			hoverTexts[t] = text(hover, 64, 0, HOVER_W - 72, 40, Sprites.p11FullId, WHITE, 0);
			hoverTexts[t].valign = 0;
		}
		hover.hidden = true;
	}

	/** A layer over [back], parent's first child: what the world fills in has lower ids than [back] and would draw under it. */
	private static Component backed(Component parent, Component back) {
		return layer(parent, 0, 0, back.width, back.height);
	}

	/** OSRS's scrollbar at x, y, h high: the track, the thumb's middle, top and bottom, the arrows. */
	private static Component[] scrollbar(Component parent, int x, int y, int h) {
		Component track = sprite(parent, AcademyExchange.osrs(TRACK), x, y + 16, BAR_W, h - 32);
		track.spriteTiling = true;
		Component middle = sprite(parent, AcademyExchange.osrs(THUMB_MIDDLE), x, y + 16, BAR_W, h - 32);
		middle.spriteTiling = true;
		Component top = sprite(parent, AcademyExchange.osrs(THUMB_TOP), x, y + 16, BAR_W, 5);
		Component bottom = sprite(parent, AcademyExchange.osrs(THUMB_BOTTOM), x, y + h - 21, BAR_W, 5);
		Component up = sprite(parent, AcademyExchange.osrs(UP), x, y, BAR_W, 16);
		Component down = sprite(parent, AcademyExchange.osrs(DOWN), x, y + h - 16, BAR_W, 16);
		return new Component[] {track, middle, top, bottom, up, down};
	}

	private static Component make(int at, Component parent, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = IFACE << 16 | at;
		c.overlayer = parent == null ? -1 : parent.id;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		all[at] = c;
		return c;
	}

	private static Component layer(Component parent, int x, int y, int w, int h) {
		return make(next++, parent, 0, x, y, w, h);
	}

	private static Component sprite(Component parent, int sprite, int x, int y, int w, int h) {
		Component c = make(next++, parent, 5, x, y, w, h);
		c.spriteId = sprite;
		return c;
	}

	private static Component item(Component parent, int x, int y) {
		Component c = make(next++, parent, 5, x, y, 36, 32);
		c.outlineThickness = 1;
		c.shadowColor = 0x302020;
		c.objDrawText = false;
		return c;
	}

	private static Component text(Component parent, int x, int y, int w, int h, int font, int color, int halign) {
		return text(parent, x, y, w, h, font, color, halign, next++);
	}

	/** A text at id: one the world fills in, or the next visual. */
	private static Component text(Component parent, int x, int y, int w, int h, int font, int color, int halign, int id) {
		Component c = make(id, parent, 4, x, y, w, h);
		c.font = font;
		c.color = color;
		c.halign = halign;
		c.valign = 1;
		c.shadowed = true;
		return c;
	}

	private static Component rect(Component parent, int x, int y, int w, int h, int color, boolean filled) {
		Component c = make(next++, parent, 3, x, y, w, h);
		c.color = color;
		c.filled = filled;
		return c;
	}

	/** A clickable area the world handles (its id is one of CLOSE..BLOCKED_NAME), its ops in order. */
	private static Component hit(int id, Component parent, int x, int y, int w, int h, String... ops) {
		Component c = make(id, parent, 0, x, y, w, h);
		AcademyExchange.setOps(c, ops);
		return c;
	}

	private static void place(Component c, int x, int y, int w, int h) {
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
	}

	/** A component was drawn at x, y: the window's background says where the window is on screen. */
	public static void drawn(Component c, int x, int y) {
		if (c == background) {
			winX = x;
			winY = y;
			winDrawn = frame;
		}
	}

	/** Every frame: OSRS's window or 530's, the tab, the confirm box, the entries, cells and slots in use, hovered faces. */
	public static void update() {
		frame++;
		AcademyObjIcons.watch();
		Component[] cur = InterfaceList.components[IFACE];
		if (all == null || cur != all) {
			return;
		}
		int state = VarpDomain.varp[VARP];
		boolean on = (state & HANDLED) != 0;
		root.hidden = !on;
		if (!on) {
			return; // a world without SlayerRewardsInterface keeps 530's tabs as they were
		}
		for (int i = 0; i < OLD; i++) {
			if (topLevel[i] && all[i] != null) {
				all[i].hidden = true;
			}
		}
		faces();
		show(state);
		hover(state);
	}

	/** One Unlock entry as the world sent it (see the world's SlayerRewardsInterface.entryData). */
	static final class Entry {
		final boolean gear, headed, dark, check, greyed;
		final String icon, name, desc, price;
		final int tiers, have;
		final String[][] path; // the hover's tiers: icon, name, text, price

		Entry(String data) {
			String[] f = data.split("\\|", -1);
			gear = f[0].equals("G");
			headed = !f[0].equals("E"); // an Extend tab's entry sits under no header
			icon = f[1];
			name = f[2];
			desc = f[3];
			tiers = Integer.parseInt(f[4]);
			have = Integer.parseInt(f[5]);
			dark = f[6].contains("d");
			check = f[6].contains("c");
			greyed = f[6].contains("g");
			String[] p = f.length > 7 && !f[7].isEmpty() ? f[7].split("~") : new String[0];
			path = new String[p.length][];
			for (int i = 0; i < p.length; i++) {
				path[i] = p[i].split("\\^", -1);
			}
			price = f.length > 8 ? f[8] : "";
		}

		boolean maxed() {
			return check ? have > 0 : tiers > 0 && have >= tiers;
		}
	}

	static Entry entry(int i) {
		String data = text(ENTRY_DATA + i);
		return data.isEmpty() ? null : new Entry(data);
	}

	/** An icon field: a tiered gear's "g<ordinal>:<tier>" is its tier's sprite; a one-off's "obj:0" its item. */
	private static void icon(Component sprite, Component item, String field) {
		String[] f = field.split(":");
		if (f[0].startsWith("g")) {
			sprite.spriteId = AcademyObjIcons.gearSprite(Integer.parseInt(f[0].substring(1)), Integer.parseInt(f[1]));
			sprite.hidden = false;
			if (item != null) {
				item.hidden = true;
			}
		} else {
			sprite.hidden = true;
			if (item != null) {
				item.hidden = false;
				item.objId = Integer.parseInt(f[0]);
				item.objCount = 1;
			}
		}
	}

	/** The tab's page, the confirm box over it, the Unlock list laid out, and only the cells and buttons in use. */
	static void show(int state) {
		int tab = state & 3;
		boolean confirming = (state & CONFIRMING) != 0;
		confirmBox.hidden = !confirming;
		title.text = JagString.of((state & SKILLING) != 0 ? "Skilling Rewards" : "Slayer Rewards");
		points.font = text(POINTS).length() > 20 ? Sprites.p11FullId : Sprites.p12FullId; // OSRS's fits beside the tabs
		int page = tab == 1 && entry(0) != null ? 0 : tab; // Extend's entries come in Unlock's slots: its list shows them
		for (int i = 0; i < 4; i++) {
			pages[i].hidden = i != page;
			tabFaces[i].spriteId = FACE_TAB + (i == tab ? 1 : 0);
			all[TAB + i].hidden = confirming; // OSRS's box is modal
		}
		layoutUnlock(confirming);
		for (int i = 0; i < BUYS; i++) {
			int obj = all[BUY_ICON + i].objId;
			buyCells[i].hidden = text(BUY_PRICE + i).isEmpty() || obj < 0;
			all[BUY + i].hidden = confirming;
		}
		all[CANCEL].hidden = all[BLOCK].hidden = confirming;
		blockSkill.hidden = (state & SKILLING) == 0;
		all[BLOCK_SKILL].hidden = confirming || blockSkill.hidden;
		for (int i = 0; i < BLOCKS; i++) {
			String task = text(blockedName(i)); // a blocked task's name; Empty and a slot's requirement come greyed
			unblocks[i].hidden = task.isEmpty() || task.startsWith("<col=9f9f9f>Requires");
			all[blocked(i)].hidden = confirming || task.startsWith("<col=9f9f9f>");
		}
		scroll(unlockScroll, CONTENT_H);
		scroll(slotScroll, SLOTS_H);
	}

	/** Unlock: Gear's header and entries, then Capabilities', two to a row; the list's height for the scrollbar. */
	private static void layoutUnlock(boolean confirming) {
		int y = 2, col = 0;
		Boolean section = null;
		gearHeader.hidden = capHeader.hidden = true;
		for (int i = 0; i < ENTRIES; i++) {
			Entry e = entry(i);
			cells[i].hidden = e == null;
			if (e == null) {
				continue;
			}
			if (e.headed && (section == null || section != e.gear)) {
				if (col == 1) {
					y += PANEL_H + PANEL_GAP;
					col = 0;
				}
				if (section != null) {
					y += 4;
				}
				Component header = e.gear ? gearHeader : capHeader;
				header.hidden = false;
				place(header, 0, y, LIST_W, HEADER_H);
				y += HEADER_H;
				section = e.gear;
			}
			place(cells[i], col * (PANEL_W + PANEL_GAP), y, PANEL_W, PANEL_H);
			if (col == 1) {
				y += PANEL_H + PANEL_GAP;
			}
			col ^= 1;
			fill(i, e, confirming);
		}
		if (col == 1) {
			y += PANEL_H + PANEL_GAP;
		}
		unlockScroll.content = y;
	}

	private static void fill(int i, Entry e, boolean confirming) {
		icon(cellIcon[i], cellItem[i], e.icon);
		if (e.dark) {
			cellIcon[i].alpha = cellItem[i].alpha = 150;
		} else {
			cellIcon[i].alpha = cellItem[i].alpha = 0;
		}
		cellDark[i].hidden = !e.dark;
		cellCheck[i].hidden = !e.check;
		cellCheck[i].spriteId = FACE_CHECK + (e.have > 0 ? 1 : 0);
		int dots = e.tiers;
		for (int d = 0; d < HOVER_TIERS; d++) {
			Component dot = cellDots[i][d];
			dot.hidden = d >= dots;
			dot.x = dot.baseX = PANEL_W - 4 - (dots - d) * (CIRCLE + 2);
			dot.spriteId = d < e.have ? FACE_DOT_ON : FACE_DOT_OFF;
		}
		int nameRight = dots > 0 ? PANEL_W - 6 - dots * (CIRCLE + 2) : e.check ? PANEL_W - 8 - CHECK : PANEL_W - 4;
		place(cellName[i], TEXT_X, 4, nameRight - TEXT_X, 16);
		nameIn(cellName[i], e.name, nameRight - TEXT_X);
		cellName[i].color = e.dark || e.greyed ? GREY : ORANGE;
		descIn(cellDesc[i], e.desc);
		cellDesc[i].color = e.dark || e.greyed ? GREY : ORANGE;
		cellPrice[i].text = JagString.of(e.price);
		cellPrice[i].hidden = e.dark;
		reclaimFaces[i].hidden = reclaimTexts[i].hidden = !e.dark;
		all[RECLAIM + i].hidden = confirming || !e.dark;
		all[ENTRY + i].hidden = confirming || e.dark || e.maxed();
		all[ENTRY + i].optionBase = JagString.of("<col=ff9040>" + e.name);
	}

	/** A row's title kept left of its tier circles or check: the small font when the usual is too wide, then cut short. */
	private static void nameIn(Component c, String name, int width) {
		Font big = Fonts.p12Full, small = Fonts.p11Full;
		boolean fits = big == null || small == null || big.getStringWidth(JagString.of(name)) <= width;
		c.font = fits ? Sprites.p12FullId : Sprites.p11FullId;
		c.text = JagString.of(fits ? name : fit(name, width, n -> small.getStringWidth(JagString.of(n))));
	}

	/** A panel's description in its two lines (DESC_LINES) of the small font, cut short with "..." if the world's is longer. */
	private static void descIn(Component c, String desc) {
		Font small = Fonts.p11Full;
		c.text = JagString.of(small == null ? desc : fit(desc, DESC_LINES, n -> small.getParagraphLineCount(JagString.of(n), c.width)));
	}

	/** name, or as much of it as fits in width with "..." after it, by the font's widths. */
	static String fit(String name, int width, java.util.function.ToIntFunction<String> w) {
		if (w.applyAsInt(name) <= width) {
			return name;
		}
		for (int n = name.length() - 1; n > 0; n--) {
			String cut = name.substring(0, n).trim() + "...";
			if (w.applyAsInt(cut) <= width) {
				return cut;
			}
		}
		return "...";
	}

	/** The view scrolled to its place, and its thumb. */
	private static void scroll(Scroll s, int h) {
		s.scroll = Math.max(0, Math.min(s.scroll, Math.max(0, s.content - h)));
		s.view.scrollY = s.scroll;
		s.view.scrollMaxV = Math.max(s.content, h);
		Component[] bar = s.bar;
		int track = h - 32, y0 = bar[0].y;
		int th = s.content <= h ? track : Math.max(10, track * h / s.content);
		int ty = s.content <= h ? y0 : y0 + s.scroll * (track - th) / (s.content - h);
		place(bar[1], bar[1].x, ty, BAR_W, th);
		bar[2].y = bar[2].baseY = ty;
		bar[3].y = bar[3].baseY = ty + th - 5;
	}

	private static String text(int id) {
		JagString t = all[id].text;
		return t == null ? "" : t.toString();
	}

	/** The hovered faces, and the unlock path of the tiered entry under the mouse. */
	private static void hover(int state) {
		int tab = state & 3;
		for (int i = 0; i < 4; i++) {
			tabTexts[i].color = i == tab || over(all[TAB + i]) ? WHITE : ORANGE;
		}
		closeFace.spriteId = AcademyExchange.osrs(over(all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
		backFace.spriteId = AcademyExchange.osrs(over(all[BACK]) ? BUTTON_HOVER : BUTTON);
		confirmFace.spriteId = AcademyExchange.osrs(over(all[CONFIRM]) ? BUTTON_HOVER : BUTTON);
		cancelFace.spriteId = FACE_SMALL + (over(all[CANCEL]) ? 1 : 0);
		blockFace.spriteId = FACE_SMALL + (over(all[BLOCK]) ? 1 : 0);
		blockSkillFace.spriteId = FACE_RECLAIM + (over(all[BLOCK_SKILL]) ? 1 : 0);
		for (int i = 0; i < BLOCKS; i++) {
			unblockFaces[i].spriteId = FACE_UNBLOCK + (over(all[blocked(i)]) ? 1 : 0);
		}
		for (int i = 0; i < BUYS; i++) { // the item's name on its menu (names need the cache: not in show)
			int obj = all[BUY_ICON + i].objId;
			all[BUY + i].optionBase = JagString.of("<col=ff9040>" + (obj < 0 ? "" : AcademyExchange.name(obj)));
		}
		int shown = -1;
		for (int i = 0; i < ENTRIES; i++) {
			reclaimFaces[i].spriteId = FACE_RECLAIM + (over(all[RECLAIM + i]) ? 1 : 0);
			if (shown < 0 && !cells[i].hidden && (state & CONFIRMING) == 0 && overArea(cells[i])) {
				shown = i;
			}
		}
		Entry e = shown < 0 ? null : entry(shown);
		boolean dragging = unlockScroll.drag >= 0 || slotScroll.drag >= 0;
		hover.hidden = e == null || e.path.length == 0 || !tipDue(shown, MonotonicClock.currentTimeMillis(), dragging);
		if (!hover.hidden) {
			path(e);
		}
	}

	/** Whether the hover over cell (-1 none) is due at now: on the same cell TIP_DELAY, the list still SCROLL_QUIET. */
	static boolean tipDue(int cell, long now, boolean dragging) {
		if (cell != tipCell) {
			tipCell = cell;
			tipSince = now;
		}
		return cell >= 0 && !dragging && now - tipSince >= TIP_DELAY && now - scrolledAt >= SCROLL_QUIET;
	}

	static void scrolled(long now) {
		scrolledAt = now;
	}

	/**
	 * Where a w by h tooltip goes for the mouse at mx, my: right of and below it, flipped to the other side when that
	 * side has no room, as RuneLite's tooltips, then kept inside left, top, right, bottom.
	 */
	static int[] tipAt(int mx, int my, int w, int h, int left, int top, int right, int bottom) {
		int x = mx + 12, y = my - 16;
		if (x + w > right) {
			x = mx - 12 - w;
		}
		if (y + h > bottom) {
			y = my - h;
		}
		x = Math.max(left, Math.min(x, right - w));
		y = Math.max(top, Math.min(y, bottom - h));
		return new int[] {x, y};
	}

	/** The hover window for e: its tiers on the timeline, beside the mouse and inside the main area. */
	static void path(Entry e) {
		Font small = Fonts.p11Full;
		int y = 40;
		int n = Math.min(e.path.length, HOVER_TIERS);
		hoverTitle.text = JagString.of(e.name.isEmpty() ? "" : e.path[0][1]);
		hoverCount.text = JagString.of(e.have + " of " + e.tiers + " unlocked");
		for (int t = 0; t < HOVER_TIERS; t++) {
			boolean used = t < n;
			hoverNodes[t].hidden = hoverIcons[t].hidden = hoverNames[t].hidden = hoverCosts[t].hidden = hoverTexts[t].hidden = !used;
			hoverLines[t].hidden = !used || t == 0;
			if (!used) {
				continue;
			}
			String[] p = e.path[t];
			boolean got = t < e.have, next = t == e.have;
			JagString body = JagString.of(p[2]);
			int lines = small == null ? 2 : Math.max(1, small.getParagraphLineCount(body, HOVER_W - 72));
			int h = Math.max(36, 30 + 12 * lines); // the name, the price or Unlocked under it, then what it does
			icon(hoverIcons[t], null, p[0]);
			hoverIcons[t].alpha = got ? 0 : 120;
			place(hoverIcons[t], 24, y, 36, 32);
			place(hoverNames[t], 64, y, HOVER_W - 72, 16);
			hoverNames[t].text = JagString.of(p[1]);
			hoverNames[t].color = got ? ORANGE : GREY;
			place(hoverCosts[t], 64, y + 15, HOVER_W - 72, 14);
			hoverCosts[t].text = JagString.of(got ? "Unlocked" : p[3]);
			hoverCosts[t].color = got ? GREEN : next ? 0xff0000 : GREY;
			place(hoverTexts[t], 64, y + 29, HOVER_W - 72, 12 * lines + 2);
			hoverTexts[t].text = body;
			hoverTexts[t].color = got ? WHITE : GREY;
			place(hoverNodes[t], 8, y + 12, 10, 10);
			hoverNodes[t].spriteId = got ? FACE_NODE_ON : FACE_NODE_OFF;
			if (t > 0) { // the path from the tier above
				int top = hoverNodes[t - 1].y + 10;
				place(hoverLines[t], 12, top, 2, y + 12 - top);
				hoverLines[t].color = got ? GREEN : NODE_LINE;
			}
			y += h + 6;
		}
		int h = y + 2;
		place(hover, 0, 0, HOVER_W, h);
		place(hoverBack, 0, 0, HOVER_W, h);
		place(hoverEdges[0], 0, 0, HOVER_W, 1);
		place(hoverEdges[1], 0, h - 1, HOVER_W, 1);
		place(hoverEdges[2], 0, 0, 1, h);
		place(hoverEdges[3], HOVER_W - 1, 0, 1, h);
		// beside the mouse, kept inside the root (which clips it) and the canvas; the root's origin is at winX - 12, winY - 4
		int ox = winX - 12, oy = winY - 4;
		int[] at = tipAt(Mouse.lastMouseX - ox, Mouse.lastMouseY - oy, HOVER_W, h, Math.max(0, -ox), Math.max(0, -oy),
			Math.min(root.width, GameShell.canvasWidth - ox), Math.min(root.height, GameShell.canvasHeight - oy));
		hover.x = hover.baseX = at[0];
		hover.y = hover.baseY = at[1];
	}

	/** Whether the mouse is over c, a component of the window drawn this frame (and no menu is open). */
	private static boolean over(Component c) {
		return !c.hidden && overArea(c);
	}

	/** Whether the mouse is over c's area, inside its scrolled parents. */
	private static boolean overArea(Component c) {
		if (winX < 0 || winDrawn < frame - 1 || Cs1ScriptRunner.isMenuOpen) {
			return false;
		}
		int[] p = place(c);
		if (p == null) {
			return false;
		}
		int mx = Mouse.lastMouseX - winX, my = Mouse.lastMouseY - winY;
		return mx >= p[0] && my >= p[1] && mx < p[0] + c.width && my < p[1] + c.height && p[2] == 1;
	}

	/** c's place in the window (its parents' offsets and scrolls) and whether the point is inside every clipping view (2). */
	private static int[] place(Component c) {
		int x = 0, y = 0;
		for (Component p = c; p != null && p != window; p = p.overlayer == -1 ? null : all[p.overlayer & 0xFFFF]) {
			if (p.hidden) {
				return null;
			}
			x += p.x;
			y += p.y;
			if (p != c) {
				x -= p.scrollX;
				y -= p.scrollY;
			}
		}
		int mx = Mouse.lastMouseX - winX, my = Mouse.lastMouseY - winY;
		boolean visible = true;
		for (Scroll s : new Scroll[] {unlockScroll, slotScroll}) { // a cell scrolled out of its view isn't under the mouse
			if (inside(c, s.view)) {
				int[] v = place(s.view);
				visible &= v != null && mx >= v[0] && my >= v[1] && mx < v[0] + s.view.width && my < v[1] + s.view.height;
			}
		}
		return new int[] {x, y, visible ? 1 : 0};
	}

	private static boolean inside(Component c, Component view) {
		for (Component p = c; p != null; p = p.overlayer == -1 ? null : all[p.overlayer & 0xFFFF]) {
			if (p != c && p == view) {
				return true;
			}
		}
		return false;
	}

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll Unlock and the slots. */
	public static void click() {
		if (all == null || InterfaceList.components[IFACE] != all || root.hidden || winX < 0 || winDrawn < frame - 1) {
			return;
		}
		for (Scroll s : new Scroll[] {unlockScroll, slotScroll}) {
			if (s.view.hidden || isHidden(s.view)) {
				continue;
			}
			int h = s.view.height;
			if (MouseWheel.wheelRotation != 0 && (overArea(s.view) || overArea(s.bar[0]))) {
				s.scroll += MouseWheel.wheelRotation * 30;
				AcademyZoom.consumed = true;
				scrolled(MonotonicClock.currentTimeMillis());
			}
			if (s.drag >= 0) {
				if (Mouse.pressedButton == 0) {
					s.drag = -1;
				} else {
					int free = s.bar[0].height - s.bar[1].height;
					int[] t = place(s.bar[0]);
					if (free > 0 && t != null && s.content > h) {
						s.scroll = (Mouse.lastMouseY - winY - s.drag - t[1]) * (s.content - h) / free;
					}
				}
			}
			if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
				continue;
			}
			int[] up = place(s.bar[4]), down = place(s.bar[5]), thumb = place(s.bar[1]), track = place(s.bar[0]);
			int mx = Mouse.clickX - winX, my = Mouse.clickY - winY;
			if (at(up, s.bar[4], mx, my)) {
				s.scroll -= 30;
			} else if (at(down, s.bar[5], mx, my)) {
				s.scroll += 30;
			} else if (at(thumb, s.bar[1], mx, my)) {
				s.drag = my - thumb[1];
			} else if (at(track, s.bar[0], mx, my)) {
				s.scroll += my < thumb[1] ? -h : h;
			} else {
				continue;
			}
			handledClick = Mouse.clickTime;
			scrolled(MonotonicClock.currentTimeMillis());
		}
	}

	private static boolean isHidden(Component c) {
		for (Component p = c; p != null; p = p.overlayer == -1 ? null : all[p.overlayer & 0xFFFF]) {
			if (p.hidden) {
				return true;
			}
		}
		return false;
	}

	private static boolean at(int[] p, Component c, int mx, int my) {
		return p != null && mx >= p[0] && my >= p[1] && mx < p[0] + c.width && my < p[1] + c.height;
	}

	// ---- the faces made from OSRS's pieces, kept in the sprite cache under ids of their own ----

	static void faces() {
		AcademyExchange.face(FACE_WINDOW, W, H, AcademySlayerRewards::window);
		AcademyExchange.face(FACE_TAB, TAB_W, TAB_H, s -> stretch(s, BUTTON));
		AcademyExchange.face(FACE_TAB + 1, TAB_W, TAB_H, s -> stretch(s, BUTTON_HOVER));
		AcademyExchange.face(FACE_SMALL, 54, TAB_H, s -> stretch(s, BUTTON));
		AcademyExchange.face(FACE_SMALL + 1, 54, TAB_H, s -> stretch(s, BUTTON_HOVER));
		AcademyExchange.face(FACE_RECLAIM, RECLAIM_W, 20, s -> stretch(s, BUTTON));
		AcademyExchange.face(FACE_RECLAIM + 1, RECLAIM_W, 20, s -> stretch(s, BUTTON_HOVER));
		AcademyExchange.face(FACE_UNBLOCK, UNBLOCK_W, 20, s -> stretch(s, BUTTON));
		AcademyExchange.face(FACE_UNBLOCK + 1, UNBLOCK_W, 20, s -> stretch(s, BUTTON_HOVER));
		AcademyExchange.face(FACE_PANEL, PANEL_W, PANEL_H, AcademySlayerRewards::rule);
		AcademyExchange.face(FACE_ASSIGNMENT, 219, 39, AcademySlayerRewards::rule);
		AcademyExchange.face(FACE_CHECK, 14, 14, s -> check(s, false));
		AcademyExchange.face(FACE_CHECK + 1, 14, 14, s -> check(s, true));
		AcademyExchange.face(FACE_DOT_ON, CIRCLE, CIRCLE, s -> circle(s, GREEN, 1));
		AcademyExchange.face(FACE_DOT_OFF, CIRCLE, CIRCLE, s -> circle(s, RULE_OUTER, RULE_INNER));
		AcademyExchange.face(FACE_NODE_ON, 10, 10, s -> circle(s, GREEN, 1));
		AcademyExchange.face(FACE_NODE_OFF, 10, 10, s -> circle(s, RULE_OUTER, RULE_INNER));
		AcademyExchange.face(FACE_BOX, BOX_W, BOX_H, AcademySlayerRewards::box);
	}

	/** The window: OSRS's steel frame and title bar over the dark backing, as the Grand Exchange's (AcademyExchange). */
	static void window(SoftwareSprite s) {
		SoftwareSprite tile = AcademyExchange.piece(BACKING);
		for (int y = 0; y < H; y += tile.height) {
			AcademyExchange.tileX(s, tile, 0, W, y);
		}
		AcademyExchange.tileX(s, AcademyExchange.piece(2546), 6, W - 6, 31 - 15);
		AcademyExchange.tileX(s, AcademyExchange.piece(314), 25, W - 25, -15);
		AcademyExchange.tileX(s, AcademyExchange.piece(173), 25, W - 25, H - 21);
		AcademyExchange.tileY(s, AcademyExchange.piece(172), -15, 30, H - 30);
		AcademyExchange.tileY(s, AcademyExchange.piece(315), W - 21, 30, H - 30);
		AcademyExchange.blit(s, AcademyExchange.piece(310), 0, 0);
		AcademyExchange.blit(s, AcademyExchange.piece(311), W - 25, 0);
		AcademyExchange.blit(s, AcademyExchange.piece(312), 0, H - 30);
		AcademyExchange.blit(s, AcademyExchange.piece(313), W - 25, H - 30);
	}

	/** OSRS's 85 x 22 button face (osrs id) at another size: its 4 px edges kept, its middle repeated. */
	static void stretch(SoftwareSprite s, int osrs) {
		SoftwareSprite p = AcademyExchange.piece(osrs);
		int e = 4;
		for (int y = 0; y < s.height; y++) {
			int py = y < e ? y : y >= s.height - e ? p.height - (s.height - y) : e + (y - e) * (p.height - 2 * e) / (s.height - 2 * e);
			for (int x = 0; x < s.width; x++) {
				int px = x < e ? x : x >= s.width - e ? p.width - (s.width - x) : e + (x - e) * (p.width - 2 * e) / (s.width - 2 * e);
				s.pixels[y * s.width + x] = p.pixels[py * p.width + px];
			}
		}
	}

	/** OSRS's two-tone rule (426's rects, 2e2b23 outside 726451) around a clear middle: the backing shows through. */
	static void rule(SoftwareSprite s) {
		for (int y = 0; y < s.height; y++) {
			for (int x = 0; x < s.width; x++) {
				boolean outer = x == 0 || y == 0 || x == s.width - 1 || y == s.height - 1;
				boolean inner = x == 1 || y == 1 || x == s.width - 2 || y == s.height - 2;
				s.pixels[y * s.width + x] = outer ? RULE_OUTER : inner ? RULE_INNER : 0;
			}
		}
	}

	/** A filled circle with an edge: the tier circles and the timeline's nodes. */
	static void circle(SoftwareSprite s, int fill, int edge) {
		double r = s.width / 2.0;
		for (int y = 0; y < s.height; y++) {
			for (int x = 0; x < s.width; x++) {
				double d = Math.hypot(x + 0.5 - r, y + 0.5 - r);
				s.pixels[y * s.width + x] = d > r ? 0 : d > r - 1.2 ? edge : fill;
			}
		}
	}

	/** OSRS's round checkbox: a dark well in a black ring and a light inner ring, OSRS's tick (1210) on it when owned. */
	static void check(SoftwareSprite s, boolean ticked) {
		circle(s, 0x3c362d, 1);
		double r = s.width / 2.0;
		for (int y = 0; y < s.height; y++) {
			for (int x = 0; x < s.width; x++) {
				double d = Math.hypot(x + 0.5 - r, y + 0.5 - r);
				if (d <= r - 1.2 && d > r - 2.2) {
					s.pixels[y * s.width + x] = 0x6e6455;
				}
			}
		}
		if (ticked) {
			AcademyExchange.blit(s, AcademyExchange.piece(TICK), (s.width - 15) / 2, (s.height - 15) / 2);
		}
	}

	/** The confirm box: OSRS's backing tile inside a 1 px black edge (426:3, 426:6). */
	static void box(SoftwareSprite s) {
		SoftwareSprite tile = AcademyExchange.piece(BACKING);
		for (int y = 1; y < s.height - 1; y += tile.height) {
			AcademyExchange.tileX(s, tile, 1, s.width - 1, y, s.height - 1);
		}
		for (int x = 0; x < s.width; x++) {
			s.pixels[x] = s.pixels[(s.height - 1) * s.width + x] = 1;
		}
		for (int y = 0; y < s.height; y++) {
			s.pixels[y * s.width] = s.pixels[y * s.width + s.width - 1] = 1;
		}
	}

	private AcademySlayerRewards() {
	}
}
