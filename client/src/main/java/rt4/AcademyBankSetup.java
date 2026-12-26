package rt4;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * academy: "Set up sort" and "Clean up bank" in the bank's own window (762), over its tabs, grid and bar. The world does the
 * thinking (the server's content.interfaces.banksort) and says what to show in one text, SCREEN; this draws it and answers
 * with the bank's ordinary button and drag messages, on the components BAR to CELLS, whose slots are the number of what
 * was pressed. With no text, or one this client cannot read, the bank is itself.
 *
 * The screen is a list of boxes (Box): what stands where, in the window or in the scrolled part of it. Drawing, the
 * mouse and the menus all go by that list, so what is under the pointer is what gets clicked. The boxes with options are
 * also children of BAR to CELLS, which gives them the game's own menus. What can be dragged (a group, an item, a row of
 * marks) is pressed here (pointer) and clicked when the button is let go.
 */
final class AcademyBankSetup {
	static final int SCREEN = 820, PATTERN = 821, BAR = 822, TABS = 823, GROUPS = 824, LAYOUTS = 825, STAR = 826, TURN = 827, CELLS = 828;
	/** The world's: it knows all this, a setup is saved, the last sort can be undone. */
	static final int VARP = 3511, KNOWN = 1, SAVED = 2, UNDO = 4;
	// BAR's slots
	static final int AUTO = 4, MISSING = 5, CUSTOMISE = 6, SORT = 7, ON_TABS = 8, ON_LAYOUTS = 9, NEW_TAB = 10, UNDO_EDIT = 11, RESET = 12, DONE = 13, NOW = 14,
		CLOSE = 15, TAKE_BACK = 20, UNMARK = 21, DESTROY = 22, CLEAN_DONE = 23, YES = 24, NO = 25, MARK_ALL = 30;
	static final int PLUS = 9; // TABS' "+"
	private static final int BANK = 762, BANK_INV = 95, TITLE_X = 22, OP_MENU = 61, OP_CELL = 64; // the menu's own actions here: a group to a tab, a cell's option

	// ---- what the world says ----

	static final class Group {
		String name;
		int icon, count, tab, chosen, star, turn; // star, turn: -1 where the group has none
		String[] pictures = {}, layouts = {};
	}

	/** A block of the plan, or a section of the clean-up, and its cells [from] to [to]. */
	static final class Block {
		boolean line;
		int[] groups = {};
		String name, worth;
		int count, all = -1; // all: -1 no button, 0 Mark all, 1 Unmark all
		int from, to;
	}

	static final class Screen {
		boolean clean;
		int style, view;
		String flags = "", title = "Clean up bank";
		final List<Integer> tabs = new ArrayList<>();
		final List<Group> groups = new ArrayList<>();
		final List<Block> blocks = new ArrayList<>();
		final AcademyBankPattern.Cells cells = new AcademyBankPattern.Cells();
		int marked, back;
		String worth = "";
		int[] ask; // the question's items, while it is open
		String askWorth;
		int askCount;

		boolean is(char flag) {
			return flags.indexOf(flag) >= 0;
		}

		/** Customise is open on Tabs with the list of groups. */
		boolean list() {
			return !clean && is('t') && !is('w');
		}

		/** Customise is open on Layouts, whose groups and items can be dragged. */
		boolean shapes() {
			return !clean && is('s') && !is('w');
		}
	}

	/** Reads the world's text; null for none, and for one this client does not know. */
	static Screen parse(String text) {
		if (text == null || text.isEmpty()) {
			return null;
		}
		Screen s = new Screen();
		try {
			String[] records = text.split("\\|");
			String[] f = records[0].split("~", -1);
			s.clean = f[0].equals("clean");
			if (s.clean) {
				s.marked = Integer.parseInt(f[1]);
				s.worth = f[2];
				s.back = Integer.parseInt(f[3]);
			} else if (f[0].equals("setup")) {
				s.style = Integer.parseInt(f[1]);
				s.flags = f[2];
				s.view = Integer.parseInt(f[3]);
				s.title = f[4];
			} else {
				return null;
			}
			for (int r = 1; r < records.length; r++) {
				f = records[r].split("~", -1);
				Block b = new Block();
				b.from = s.cells.size;
				if (f[0].equals("T")) {
					s.tabs.add(Integer.parseInt(f[1]));
				} else if (f[0].equals("G")) {
					s.groups.add(group(f));
				} else if (f[0].equals("S")) {
					b.line = f[1].equals("1");
					b.groups = numbers(f[2]);
					s.cells.add(f[3]);
				} else if (f[0].equals("C")) {
					b.name = f[1];
					b.count = Integer.parseInt(f[2]);
					b.worth = f[3];
					b.all = number(f[4]);
					s.cells.add(f[5]);
				} else if (f[0].equals("A")) {
					s.askCount = Integer.parseInt(f[1]);
					s.askWorth = f[2];
					s.ask = numbers(f[3]);
				} else {
					return null;
				}
				b.to = s.cells.size;
				if (f[0].equals("S") || f[0].equals("C")) {
					s.blocks.add(b);
				}
			}
			for (Block b : s.blocks) {
				for (int g : b.groups) {
					s.groups.get(g); // a block of a group the message does not name is no message of ours
				}
			}
			return s;
		} catch (RuntimeException unknown) { // a newer world's
			return null;
		}
	}

	private static Group group(String[] f) {
		Group g = new Group();
		g.name = f[1];
		g.icon = Integer.parseInt(f[2]);
		g.count = Integer.parseInt(f[3]);
		g.tab = Integer.parseInt(f[4]);
		if (!f[5].equals("-")) {
			String[] each = f[5].split(";");
			g.pictures = new String[each.length];
			g.layouts = new String[each.length];
			for (int i = 0; i < each.length; i++) {
				int cut = each[i].indexOf('=');
				g.pictures[i] = each[i].substring(0, cut);
				g.layouts[i] = each[i].substring(cut + 1);
			}
		}
		g.chosen = Integer.parseInt(f[6]);
		g.star = number(f[7]);
		g.turn = number(f[8]);
		return g;
	}

	private static int number(String s) {
		return s.equals("-") ? -1 : Integer.parseInt(s);
	}

	private static int[] numbers(String s) {
		if (s.trim().isEmpty()) {
			return new int[0];
		}
		String[] each = s.trim().split(" ");
		int[] out = new int[each.length];
		for (int i = 0; i < out.length; i++) {
			out[i] = Integer.parseInt(each[i]);
		}
		return out;
	}

	// ---- where it stands ----

	// a box's kinds: those a component answers for come first
	static final int B_BAR = 0, B_TAB = 1, B_ROW = 2, B_HEAD = 3, B_LAYOUT = 4, B_STAR = 5, B_TURN = 6, B_CELL = 7,
		B_LINE = 8, B_RULE = 9, B_WORDS = 10, B_SECTION = 11, B_CHOSEN = 12, B_ASK = 13, B_ASK_ITEM = 14;
	private static final int[] ANSWERS = {BAR, TABS, GROUPS, GROUPS, LAYOUTS, STAR, TURN, CELLS};

	/** Something on the screen: its kind, the slot its component knows it by, its place and its words. */
	static final class Box {
		final int kind, slot, x, y, w, h;
		final String text;

		Box(int kind, int slot, int x, int y, int w, int h, String text) {
			this.kind = kind;
			this.slot = slot;
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.text = text;
		}

		boolean at(int px, int py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	// the window, in the bank's root: its left and top inside the frame, the tab row, the scrolled part, the bar
	private static final int LEFT = 13, TOP = 21, TAB_Y = 33, TAB_SIZE = 48, FACE_Y = 43, VIEW_Y = 81, INDENT = 10, CELL_H = 41, HEAD_H = 23;

	/** Where things stand in a window [wide] or narrow (fixed mode), and [grow] px taller than 530's. */
	static final class Layout {
		final int cell, content, bar, viewH, scrollX, tabStep, nowX, barY, tabW;
		final boolean wide;

		Layout(boolean wide, int grow) {
			this.wide = wide;
			cell = wide ? 52 : 44;
			content = wide ? 522 : 446; // from INDENT to where the headings and the list end
			bar = wide ? 544 : 470;
			tabW = tabStep = wide ? 48 : 44;
			nowX = LEFT + (wide ? 516 : 444);
			viewH = AcademyBank.RULE_Y - 1 + grow - VIEW_Y;
			scrollX = wide ? 551 : 477;
			barY = AcademyBank.BAR_TOP + grow;
		}
	}

	/** The scrolled part's boxes, from its top left at 0, 0, into [out]; returns its height. */
	static int content(Screen s, Layout l, ToIntFunction<String> plain, ToIntFunction<String> bold, List<Box> out) {
		if (s.list()) {
			return list(s, l, out);
		}
		int y = 3;
		for (Block b : s.blocks) {
			if (b.line) {
				out.add(new Box(B_LINE, 0, INDENT + 4, y + 5, l.content - 8, 1, null));
				y += 11;
			}
			if (s.clean) {
				if (b.from == b.to) {
					continue; // its button keeps its number: the sections are counted, shown or not
				}
				int n = s.blocks.indexOf(b);
				out.add(new Box(B_SECTION, n, INDENT, y, l.content, HEAD_H, b.name));
				if (b.all >= 0) {
					String words = b.all == 0 ? "Mark all" : "Unmark all";
					int w = plain.applyAsInt(words) + 14;
					out.add(new Box(B_BAR, MARK_ALL + n, INDENT + l.content - 4 - w, y + 2, w, 18, words));
				}
				y += HEAD_H;
			} else if (s.shapes() && b.groups.length > 0) {
				y = heads(s, b, l, y + 2, plain, bold, out) + 2;
			}
			for (int c = b.from; c < b.to; c++) {
				int at = c - b.from;
				out.add(new Box(B_CELL, c, INDENT + at % AcademyBankPattern.COLUMNS * l.cell, y + at / AcademyBankPattern.COLUMNS * CELL_H, l.cell, CELL_H, null));
			}
			y += Math.max(4, (b.to - b.from + AcademyBankPattern.COLUMNS - 1) / AcademyBankPattern.COLUMNS * CELL_H);
		}
		return y + 10;
	}

	/** A block's headings from y: one alone across the row, several side by side and on to the next row; returns their end. */
	private static int heads(Screen s, Block b, Layout l, int y, ToIntFunction<String> plain, ToIntFunction<String> bold, List<Box> out) {
		int right = INDENT + l.content - 4, x = INDENT;
		boolean one = b.groups.length == 1;
		for (int n : b.groups) {
			Group g = s.groups.get(n);
			int buttons = g.layouts.length * 31 + (g.star >= 0 ? 31 : 0) + (g.turn >= 0 ? 23 : 0);
			int w = 2 + 8 + 5 + bold.applyAsInt(g.name) + 5 + plain.applyAsInt("" + g.count) + buttons + 4;
			if (one) {
				w = right - INDENT;
			} else if (x > INDENT && x + w > right) {
				x = INDENT;
				y += HEAD_H;
			}
			out.add(new Box(B_HEAD, n, x, y, w, HEAD_H, g.name));
			int at = x + w - 4 - buttons;
			if (one && g.layouts.length > 0) {
				String chosen = g.chosen < g.layouts.length ? g.layouts[g.chosen] : "";
				int cw = plain.applyAsInt(chosen);
				out.add(new Box(B_CHOSEN, n, at - cw, y, cw, HEAD_H, chosen));
			}
			for (int i = 0; i < g.layouts.length; i++, at += 31) {
				out.add(new Box(B_LAYOUT, n * 10 + i, at + 5, y + 2, 26, 18, g.pictures[i]));
			}
			if (g.star >= 0) {
				out.add(new Box(B_STAR, n, at + 5, y + 2, 26, 18, null));
				at += 31;
			}
			if (g.turn >= 0) {
				out.add(new Box(B_TURN, n, at + 5, y + 2, 18, 18, null));
			}
			x += w + 7;
		}
		if (!one) {
			out.add(new Box(B_RULE, 0, INDENT, y + HEAD_H, l.content - 4, 1, null));
		}
		return y + HEAD_H + (one ? 0 : 1);
	}

	/** Customise's list: every group and its tab, in two columns under a sentence. */
	private static int list(Screen s, Layout l, List<Box> out) {
		int w = l.content - 12, column = (w - 8) / 2, y = 5;
		String words = s.view > 0 ? "Click the groups that go in tab " + s.view + ". Click one again to take it out."
			: s.is('a') ? "Every group and its tab. Click one to change it."
			: "Every group. Click one to give it a tab; the rest stay in the tab they are in now.";
		out.add(new Box(B_WORDS, 0, INDENT + 2, y, w - 2, 18, words));
		y += 21;
		for (int g = 0; g < s.groups.size(); g++) {
			out.add(new Box(B_ROW, g, INDENT + g % 2 * (column + 8), y + g / 2 * 28, column, 25, s.groups.get(g).name));
		}
		return y + (s.groups.size() + 1) / 2 * 28 + 6;
	}

	/** The window's own boxes: the tabs, Now, the close button and the bar. */
	static void window(Screen s, Layout l, ToIntFunction<String> plain, List<Box> out) {
		int tabs = s.clean ? 0 : s.tabs.size();
		for (int t = 0; t <= tabs; t++) {
			out.add(new Box(B_TAB, t, LEFT + 8 + t * l.tabStep, TAB_Y, l.tabW, TAB_SIZE, null));
		}
		if (!s.clean && tabs < AcademyBankPattern.TABS) {
			out.add(new Box(B_TAB, PLUS, LEFT + 8 + (tabs + 1) * l.tabStep, TAB_Y, l.tabW, TAB_SIZE, null));
		}
		if (!s.clean) {
			out.add(new Box(B_BAR, NOW, l.nowX, FACE_Y, 36, 36, "Now"));
		}
		int x = LEFT + 8;
		int[] slots;
		String[] words;
		int gap = 3, words0 = -1; // words0: before which control the bar's sentence stands
		if (s.clean) {
			boolean back = s.back > 0;
			slots = back ? new int[] {TAKE_BACK, UNMARK, DESTROY, CLEAN_DONE} : new int[] {UNMARK, DESTROY, CLEAN_DONE};
			words = back ? new String[] {"Take back " + s.back, "Unmark", "Destroy", "Done"} : new String[] {"Unmark", "Destroy", "Done"};
			words0 = 0;
		} else if (s.is('t') || s.is('s')) {
			boolean onTabs = s.is('t');
			slots = onTabs ? new int[] {ON_TABS, ON_LAYOUTS, NEW_TAB, UNDO_EDIT, RESET, DONE} : new int[] {ON_TABS, ON_LAYOUTS, UNDO_EDIT, RESET, DONE};
			words = onTabs ? new String[] {"Tabs", "Layouts", "New tab", "Undo", "Reset", "Done"} : new String[] {"Tabs", "Layouts", "Undo", "Reset", "Done"};
			words0 = 2;
		} else {
			slots = new int[] {0, 1, 2, 3, AUTO, MISSING, CUSTOMISE, SORT};
			words = new String[] {"Combat", "Skills", "Gear", "Value", "Auto tabs", "Missing", "Customise", "Sort"};
		}
		int[] w = new int[slots.length];
		int used = 0, share = 0, pad = 6;
		for (; pad >= 3; pad -= 3) { // the narrow window's bar: closer together
			used = 0;
			for (int i = 0; i < w.length; i++) {
				boolean box = slots[i] == AUTO || slots[i] == MISSING;
				w[i] = words0 < 0 && slots[i] < AUTO ? 0 : plain.applyAsInt(words[i]) + 2 * pad + (box ? 17 : 0);
				used += w[i];
			}
			gap = pad == 6 ? 3 : 2;
			used += gap * (w.length - 1);
			share = (l.bar - used) / 4;
			if (words0 >= 0 || share >= plain.applyAsInt("Combat") + 24 + 6) {
				break;
			}
		}
		for (int i = 0; i < w.length; i++) {
			if (i == words0) {
				int room = l.bar - used - gap;
				out.add(new Box(B_WORDS, 1, x + 6, l.barY, room - 6, 36, null));
				x += room + gap;
			}
			if (w[i] == 0) { // the styles share what the rest leave
				w[i] = share + (slots[i] < (l.bar - used) % 4 ? 1 : 0);
			}
			out.add(new Box(B_BAR, slots[i], x, l.barY, w[i], 36, words[i]));
			x += w[i] + gap;
		}
		out.add(new Box(B_BAR, CLOSE, l.scrollX, 23, 16, 16, null));
	}

	/** The question's boxes, the frame first, over the window's middle; its items scroll in [rows] rows. */
	private static void question(Screen s, Layout l, List<Box> out) {
		int w = 420, x = LEFT + (l.bar + 16 - w) / 2, rows = Math.max(1, (s.ask.length + 9) / 10);
		askRows = Math.min(rows, Math.max(1, Math.min(4, (l.barY - TOP - 106) / 32)));
		int h = 126 + askRows * 32, y = Math.max(TOP + 20, Math.min(TOP + 78, l.barY + 40 - h));
		askMax = rows - askRows;
		out.add(new Box(B_ASK, 0, x, y, w, h, "Destroy " + s.askCount + (s.askCount > 1 ? " items" : " item") + " worth " + s.askWorth + "?"));
		askScroll = Math.max(0, Math.min(askScroll, askMax));
		for (int i = askScroll * 10; i < s.ask.length && i < (askScroll + askRows) * 10; i++) {
			int row = i / 10 * 10, inRow = Math.min(10, s.ask.length - row);
			out.add(new Box(B_ASK_ITEM, i, x + (w - inRow * 36) / 2 + i % 10 * 36, y + 38 + (i / 10 - askScroll) * 32, 36, 32, null));
		}
		out.add(new Box(B_BAR, YES, x + w / 2 - 93, y + h - 50, 90, 36, "Destroy"));
		out.add(new Box(B_BAR, NO, x + w / 2 + 3, y + h - 50, 90, 36, "Cancel"));
	}

	private static int askRows, askScroll, askMax;

	// ---- the components, and the screen's state ----

	private static AcademyOsrsUi ui;
	private static Component painter;
	private static JagString read;
	private static Screen screen;
	private static Layout layout = new Layout(true, 0);
	private static boolean known, showing, closeHidden;
	private static List<Box> windowBoxes = new ArrayList<>(), contentBoxes = new ArrayList<>();
	private static int height, scroll, originX, originY, drawnAt = -1000;
	private static String scrolledFor = "", laidOutFor = "";
	private static final java.util.Map<Component, Box> scrolled = new java.util.HashMap<>(); // the BAR buttons that move with the scrolled part
	private static final java.util.Map<Integer, Integer> amounts = new java.util.HashMap<>();

	// what was pressed and is on its way to the world: shown pressed until its answer comes
	private static int sentTo = -1, sentSlot, sentAt;
	private static final int ANSWER = 75; // loops: a second and a half
	/** Cells marked or unmarked here, by item: 1 or 0 and when, until the world's own marks say the same. */
	private static final java.util.Map<Integer, int[]> marking = new java.util.HashMap<>();

	/** Added to 762 after its other parts (AcademyBankWorn.loaded): the world's texts, what is pressed, and the drawing over them. */
	static void build(AcademyOsrsUi u, Component bank) {
		ui = u;
		for (int id = SCREEN; id <= PATTERN; id++) {
			Component text = u.make(id, bank, 4, 0, 0, 0, 0);
			text.hidden = true;
			text.text = JagString.of("");
		}
		for (int id = BAR; id <= CELLS; id++) {
			u.make(id, bank, 0, 0, 0, 0, 0);
		}
		AcademyBankPattern.build(u, bank);
		AcademyBankPattern.buildPainter(u, bank);
		painter = u.text(bank, 0, 0, 0, 0, Sprites.p11FullId, 0, 0);
		painter.hidden = true;
		read = null;
		screen = null;
		showing = closeHidden = false;
		laidOutFor = "";
		drag = null;
		press = null;
		picked = null;
	}

	/** Whether the world knows of setups: Sort's options, its screens and the sorted bank. */
	static boolean known() {
		return known && AcademyBankWorn.on();
	}

	/** Whether the setup or the clean-up stands in place of the bank's tabs, grid and bar. */
	static boolean shown() {
		return showing;
	}

	static String title() {
		return screen == null ? "" : screen.title;
	}

	/** Before the bank's parts are placed: what the world's text says now. */
	static void read() {
		if (ui == null || InterfaceList.components[BANK] != ui.all) {
			showing = false;
			return;
		}
		known = (VarpDomain.varp[VARP] & KNOWN) != 0;
		JagString text = ui.all[SCREEN].text;
		if (text != read) {
			read = text;
			screen = parse(text == null ? null : text.toString());
			sentTo = -1;
			laidOutFor = "";
			if (screen == null || screen.ask == null) {
				askScroll = 0;
			}
			settleMarks();
		}
		boolean was = showing;
		showing = known() && screen != null && !AcademyBankPresets.picking() && !AcademyBankPresets.previewing();
		if (was && !showing) {
			drag = press = picked = null;
			marking.clear();
			sentTo = -1;
		}
	}

	/** Every frame the bank is up, after AcademyBankWorn and AcademyBankPresets. */
	static void update() {
		if (ui == null || InterfaceList.components[BANK] != ui.all) {
			return;
		}
		Component[] all = ui.all;
		int w = all[61].baseWidth, h = all[61].baseHeight;
		painter.hidden = !showing;
		if (showing != closeHidden) { // its own close button leaves the screen, not the bank
			closeHidden = showing;
			all[TITLE_X].hidden = showing;
		}
		for (int id = BAR; id <= TURN; id++) {
			all[id].hidden = !showing;
		}
		AcademyBankPattern.update(known(), AcademyBankPresets.covering());
		if (!showing) {
			if (!AcademyBankPattern.shown()) {
				all[CELLS].hidden = true;
			}
			laidOutFor = "";
			scrolledFor = "";
			return;
		}
		all[CELLS].hidden = false;
		move(painter, 0, 0, w, h);
		if (client.loop - sentAt > ANSWER) {
			sentTo = -1;
		}
		settleMarks();
		String place = (screen.clean ? "c" : screen.style + screen.flags.replaceAll("[amue-]", "")) + screen.view;
		if (!place.equals(scrolledFor)) { // another view, style or page: from its top
			scrolledFor = place;
			scroll = 0;
		}
		String now = AcademyBank.wide + " " + h + " " + Inv.updatedInventoriesWriterIndex + " " + sentTo + " " + sentSlot + " " + marking.size() + " " + marks + " " + askScroll;
		if (!now.equals(laidOutFor)) {
			laidOutFor = now;
			layOut(new Layout(AcademyBank.wide > 0, h - 334));
		}
		scroll = Math.max(0, Math.min(scroll, height - layout.viewH));
		for (int id = GROUPS; id <= CELLS; id++) {
			move(all[id], LEFT, VIEW_Y, layout.scrollX - LEFT, layout.viewH);
			all[id].scrollY = scroll;
			all[id].scrollMaxV = Math.max(height, layout.viewH);
		}
		for (int id = BAR; id <= TABS; id++) {
			move(all[id], 0, 0, w, h);
			all[id].scrollY = 0;
		}
		for (java.util.Map.Entry<Component, Box> e : scrolled.entrySet()) {
			Box b = e.getValue();
			int top = VIEW_Y + b.y - scroll, from = Math.max(top, VIEW_Y), to = Math.min(top + b.h, VIEW_Y + layout.viewH);
			e.getKey().hidden = from >= to;
			move(e.getKey(), LEFT + b.x, from, b.w, to - from);
		}
		InterfaceList.redraw(painter);
	}

	/** The boxes, and the ones with options as children of the components that answer for them. */
	private static void layOut(Layout l) {
		layout = l;
		amounts.clear();
		for (int slot = 0; slot < 500; slot++) {
			int id = Inv.getItemType(BANK_INV, slot);
			if (id >= 0) {
				amounts.merge(id, Inv.getItemCount(BANK_INV, slot), Integer::sum);
			}
		}
		windowBoxes = new ArrayList<>();
		contentBoxes = new ArrayList<>();
		scrolled.clear();
		height = content(screen, l, w -> width(Fonts.p11Full, w), w -> width(Fonts.b12Full, w), contentBoxes);
		window(screen, l, w -> width(Fonts.p11Full, w), windowBoxes);
		if (screen.ask != null) {
			question(screen, l, windowBoxes);
		}
		List<List<Component>> children = new ArrayList<>();
		for (int id = BAR; id <= CELLS; id++) {
			children.add(new ArrayList<>());
		}
		for (int part = 0; part < 2; part++) {
			for (Box b : part == 0 ? windowBoxes : contentBoxes) {
				String[] ops = b.kind >= ANSWERS.length || !live(b) ? null : options(b);
				if (ops == null) {
					continue;
				}
				List<Component> in = children.get(ANSWERS[b.kind] - BAR);
				while (in.size() <= b.slot) {
					Component gap = child(ANSWERS[b.kind], in.size());
					gap.hidden = true;
					in.add(gap);
				}
				Component c = in.get(b.slot);
				c.hidden = false;
				move(c, b.x, b.y, b.w, b.h);
				if (part == 1 && b.kind == B_BAR) { // Mark all: BAR's, in the scrolled part
					scrolled.put(c, b);
				}
				AcademyOsrsUi.setOps(c, ops);
				if (b.kind == B_CELL) { // the options its menu rows send (menu)
					c.properties = new ServerActiveProperties(1 << 1 | 1 << 2 | 1 << 3, -1);
				}
				c.optionBase = JagString.of(base(b));
			}
		}
		for (int id = BAR; id <= CELLS; id++) {
			ui.all[id].createdComponents = children.get(id - BAR).toArray(new Component[0]);
		}
	}

	private static Component child(int layer, int slot) {
		Component c = new Component();
		c.if3 = true;
		c.type = 5;
		c.overlayer = c.id = BANK << 16 | layer;
		c.createdComponentId = slot;
		return c;
	}

	static void move(Component c, int x, int y, int w, int h) {
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
	}

	private static boolean sent(int component, int slot) {
		return sentTo == component && sentSlot == slot;
	}

	/** A button was sent to the world (ClientProt): shown pressed at once. */
	static void sent(int component, int slot, int option) {
		int own = component & 0xFFFF;
		if (component >>> 16 != BANK || own < BAR || own > TURN) {
			return;
		}
		sentTo = own;
		sentSlot = slot;
		sentAt = client.loop;
		if (own == BAR && screen != null && screen.clean) {
			int section = slot - MARK_ALL;
			for (int b = 0; b < screen.blocks.size(); b++) {
				Block block = screen.blocks.get(b);
				for (int c = block.from; c < block.to; c++) {
					if (slot == UNMARK && marked(c)) {
						mark(c, false);
					} else if (b == section && !screen.cells.is(c, AcademyBankPattern.LOCKED)) {
						mark(c, block.all == 0);
					}
				}
			}
		}
	}

	private static int marks; // counts the changes to [marking]

	private static void mark(int cell, boolean on) {
		marking.put(screen.cells.ids[cell], new int[] {on ? 1 : 0, client.loop});
		marks++;
	}

	/** Whether a cell of the clean-up is marked: here, or by the world. */
	private static boolean marked(int cell) {
		int[] own = marking.get(screen.cells.ids[cell]);
		return own != null ? own[0] == 1 : screen.cells.is(cell, AcademyBankPattern.MARKED);
	}

	private static int markedCount() {
		int n = 0;
		for (int c = 0; c < screen.cells.size; c++) {
			n += marked(c) ? 1 : 0;
		}
		return n;
	}

	/** Drops the marks made here that the world now shows too, and those it has not taken. */
	private static void settleMarks() {
		if (marking.isEmpty()) {
			return;
		}
		if (screen == null || !screen.clean) {
			marking.clear();
			return;
		}
		for (int c = 0; c < screen.cells.size; c++) {
			int[] own = marking.get(screen.cells.ids[c]);
			if (own != null && (client.loop - own[1] > ANSWER || own[0] == 1 == screen.cells.is(c, AcademyBankPattern.MARKED))) {
				marking.remove(screen.cells.ids[c]);
				marks++;
			}
		}
	}

	/** Whether a press on it does something now. */
	private static boolean live(Box b) {
		return (screen.ask == null || b.kind == B_BAR && (b.slot == YES || b.slot == NO)) && has(b);
	}

	/** Whether a button has something to do: else it is drawn grey. */
	private static boolean has(Box b) {
		if (b.kind != B_BAR) {
			return true;
		}
		switch (b.slot) {
			case UNDO_EDIT:
				return screen.is('u');
			case RESET:
				return screen.is('e');
			case NEW_TAB:
				return screen.tabs.size() < AcademyBankPattern.TABS;
			case UNMARK:
			case DESTROY:
				return markedCount() > 0;
			default:
				return true;
		}
	}

	/** A box's options in its menu, the first its left click; null for none. */
	private static String[] options(Box b) {
		switch (b.kind) {
			case B_BAR:
				return new String[] {b.slot == CLOSE ? "Close" : b.text};
			case B_TAB:
				return new String[] {b.slot == 0 ? "View all" : b.slot == PLUS ? "New tab" : "View tab " + b.slot};
			case B_ROW:
				return screen.view == 0 ? null : new String[] {(screen.groups.get(b.slot).tab == screen.view ? "Take out of tab " : "Put in tab ") + screen.view};
			case B_LAYOUT:
				return new String[] {screen.groups.get(b.slot / 10).layouts[b.slot % 10]};
			case B_STAR:
				return new String[] {"Best worn, in gold"};
			case B_TURN:
				return new String[] {"Turn the order round"};
			case B_CELL:
				return screen.cells.ids[b.slot] < 0 ? null : !screen.clean ? new String[] {"Examine"} : marked(b.slot) ? new String[] {null, "Unmark"} : new String[] {"Mark"};
			default:
				return null;
		}
	}

	/** What a box's options are about, after them in the menu. */
	private static String base(Box b) {
		String of = b.kind == B_CELL ? AcademyOsrsUi.name(screen.cells.ids[b.slot]).toString()
			: b.kind == B_ROW || b.kind == B_STAR || b.kind == B_TURN ? screen.groups.get(b.slot).name
			: b.kind == B_LAYOUT ? screen.groups.get(b.slot / 10).name : "";
		return of.isEmpty() ? "" : "<col=ff9040>" + of;
	}

	/**
	 * With the mouse on a group of the list, a row for each tab it can go to; on an item, the options only some have.
	 * What a gold line or a set is saved as is the world's to say.
	 */
	static void menu() {
		Box b = !showing || Cs1ScriptRunner.isMenuOpen ? null : under(Mouse.lastMouseX, Mouse.lastMouseY);
		if (b == null || !live(b) || drag != null) {
			return;
		}
		int before = MiniMenu.size;
		if (b.kind == B_ROW) {
			Group g = screen.groups.get(b.slot);
			if (g.tab > 0) {
				row(screen.is('a') ? "No tab" : "Leave where it is", OP_MENU, b.slot, 0);
			}
			if (screen.tabs.size() < AcademyBankPattern.TABS) {
				row(g.name + " to a new tab", OP_MENU, b.slot, PLUS);
			}
			for (int t = screen.tabs.size(); t > 0; t--) {
				if (t != g.tab) {
					row(g.name + " to tab " + t, OP_MENU, b.slot, t);
				}
			}
			if (screen.view > 0) {
				AcademyMenu.promote(before - 1); // Put in, Take out stays the left click
			}
		} else if (b.kind == B_CELL && screen.cells.ids[b.slot] >= 0 && !screen.is('w')) {
			JagString name = JagString.of(base(b));
			String kit = kit(b.slot);
			if (screen.clean) {
				if (screen.cells.is(b.slot, AcademyBankPattern.LOCKED)) {
					row("Unlock", name, OP_CELL, b.slot, 3);
				}
			} else {
				if (screen.cells.is(b.slot, AcademyBankPattern.PINNED)) {
					letSortPlace(name, b.slot);
				}
				if (kit != null) {
					row("Save " + kit + " gear as preset", OP_CELL, b.slot, 2);
				}
			}
			if (before > 1) {
				AcademyMenu.promote(before - 1);
			}
		}
	}

	/** The row that gives an item moved by hand back to Sort. */
	static void letSortPlace(JagString item, int cell) {
		row("Let Sort place", item, OP_CELL, cell, 3);
	}

	private static void row(String words, int action, int slot, int what) {
		row(words, JagString.EMPTY, action, slot, what);
	}

	private static void row(String words, JagString of, int action, int slot, int what) {
		AcademyMenu.addTop(words, of, (short) action);
		MiniMenu.intArgs1[MiniMenu.size - 1] = slot;
		MiniMenu.intArgs2[MiniMenu.size - 1] = what;
	}

	/** One of menu()'s rows was chosen: true. */
	static boolean doAction(int i) {
		int action = MiniMenu.actions[i], slot = MiniMenu.intArgs1[i], what = MiniMenu.intArgs2[i];
		if (!showing && !AcademyBankPattern.shown() || action != OP_MENU && action != OP_CELL) {
			return false;
		}
		if (action == OP_MENU) {
			dropped(GROUPS, slot, TABS, what);
		} else {
			press(CELLS, slot, what);
		}
		return true;
	}

	private static void press(int component, int slot, int option) {
		ClientProt.sendButtonClick(JagString.EMPTY, slot, option, BANK << 16 | component);
	}

	private static void dropped(int from, int slot, int to, int toSlot) {
		ClientProt.sendDrag(BANK << 16 | from, slot, BANK << 16 | to, toSlot);
	}

	/**
	 * What the gear at a cell is called as a preset: its style on a gold line, its set where two or more pieces of it stand
	 * in the plan ("Dharok"); null for the rest.
	 */
	static String kit(int cell) {
		AcademyBankPattern.Cells c = screen.cells;
		int g = c.groups[cell];
		if (g < 0 || c.is(cell, AcademyBankPattern.OUTLINE)) {
			return null;
		}
		Group group = screen.groups.get(g);
		if (c.is(cell, AcademyBankPattern.ROW | AcademyBankPattern.LEFT | AcademyBankPattern.RIGHT)) {
			return group.name;
		}
		if (group.name.equals("Void") || group.name.equals("Slayer gear")) {
			return group.name.replace(" gear", "");
		}
		String set = setOf(c.ids[cell]);
		if (group.star < 0 || set == null) {
			return null;
		}
		for (int i = 0; i < c.size; i++) {
			if (i != cell && c.groups[i] == g && c.ids[i] != c.ids[cell] && c.ids[i] >= 0 && !c.is(i, AcademyBankPattern.OUTLINE) && set.equals(setOf(c.ids[i]))) {
				return set;
			}
		}
		return null;
	}

	/** The set a piece of armour names ("Dharok's helm"): its first word, without its 's; null for what is not worn. */
	private static String setOf(int id) {
		ObjType type = ObjTypeList.get(id);
		String name = AcademyOsrsUi.name(id).toString();
		int cut = name.indexOf(' ');
		boolean worn = false;
		for (int i = 0; type.iops != null && i < type.iops.length; i++) {
			String op = String.valueOf(type.iops[i]);
			worn |= op.equals("Wear");
		}
		return !worn || cut < 0 ? null : name.substring(0, cut).replace("'s", "");
	}

	// ---- the mouse ----

	private static Box press, picked; // what the button went down on, and what a phone's tap picked up
	private static int pressX, pressY, pressScroll, lastX, lastY, paint = -1; // paint: 1 marking, 0 unmarking, -1 not yet known
	private static Box drag;
	private static boolean thumb, panned;
	private static long handledClick;

	/** What a drag would do where it is now: the message, and what lights up. */
	static final class Drop {
		int component, slot, group = -1; // group: the one that lights up
		boolean after;
		Box over;
	}

	private static boolean drawn() {
		return showing && drawnAt >= AcademyOsrsUi.frame() - 1;
	}

	/** The topmost box at a point of the canvas; null for none. */
	private static Box under(int mx, int my) {
		if (!drawn()) {
			return null;
		}
		int x = mx - originX, y = my - originY;
		for (int i = windowBoxes.size() - 1; i >= 0; i--) {
			Box b = windowBoxes.get(i);
			if (b.at(x, y)) {
				return b;
			}
		}
		if (screen.ask != null || !inView(x, y)) {
			return null;
		}
		for (int i = contentBoxes.size() - 1; i >= 0; i--) {
			Box b = contentBoxes.get(i);
			if (b.at(x - LEFT, y - VIEW_Y + scroll)) {
				return b;
			}
		}
		return null;
	}

	private static boolean inView(int x, int y) {
		return x >= LEFT && x < layout.scrollX && y >= VIEW_Y && y < VIEW_Y + layout.viewH;
	}

	/** Whether it is pressed here and clicked when let go: it can be dragged, or a drag across it marks it. */
	private static boolean held(Box b) {
		return b != null && (b.kind == B_ROW || b.kind == B_HEAD || b.kind == B_CELL);
	}

	/** Whether a drag can take it along: a group, and an item that really stands there. */
	private static boolean dragged(Box b) {
		return b.kind == B_ROW || screen.shapes() && (b.kind == B_HEAD
			|| b.kind == B_CELL && screen.cells.ids[b.slot] >= 0 && !screen.cells.is(b.slot, AcademyBankPattern.COPY | AcademyBankPattern.OUTLINE));
	}

	/** Every loop, before the click reaches the interfaces: the wheel, the scrollbar, and what is held and let go. */
	static void pointer() {
		if (!drawn()) {
			drag = press = null;
			thumb = false;
			return;
		}
		int x = Mouse.lastMouseX - originX, y = Mouse.lastMouseY - originY;
		if (MouseWheel.wheelRotation != 0 && (inView(x, y) || x >= layout.scrollX && x < layout.scrollX + 16 && y >= VIEW_Y && y < VIEW_Y + layout.viewH)) {
			if (screen.ask != null) {
				askScroll = Math.max(0, Math.min(askMax, askScroll + MouseWheel.wheelRotation));
			} else {
				scroll += MouseWheel.wheelRotation * CELL_H;
			}
			AcademyZoom.consumed = true;
		}
		bar(x, y);
		if (Mouse.clickButton == 1 && Mouse.clickTime != handledClick && !Cs1ScriptRunner.isMenuOpen) {
			pressed(Mouse.clickX, Mouse.clickY);
		}
		if (press != null) {
			if (!AcademyPhone.on || Mouse.pressedButton != 0) { // a finger that is gone has taken the pointer off the screen
				hold(x, y);
			}
			if (Mouse.pressedButton == 0) {
				letGo();
			}
		}
		scroll = Math.max(0, Math.min(scroll, height - layout.viewH));
	}

	/** The scrollbar: its arrows, its track and its thumb. */
	private static void bar(int x, int y) {
		int range = height - layout.viewH, size = Math.max(10, layout.viewH * (layout.viewH - 32) / Math.max(1, height));
		if (range <= 0 || screen.ask != null) {
			thumb = false;
			return;
		}
		thumb &= Mouse.pressedButton != 0;
		int cx = Mouse.clickX - originX, cy = Mouse.clickY - originY - VIEW_Y;
		if (Mouse.clickButton == 1 && Mouse.clickTime != handledClick && !Cs1ScriptRunner.isMenuOpen
				&& cx >= layout.scrollX && cx < layout.scrollX + 16 && cy >= 0 && cy < layout.viewH) {
			handledClick = Mouse.clickTime;
			Mouse.clickButton = 0;
			if (cy < 16) {
				scroll -= CELL_H;
			} else if (cy >= layout.viewH - 16) {
				scroll += CELL_H;
			} else {
				thumb = true;
				y = Mouse.clickY - originY;
			}
		}
		if (thumb) {
			scroll = (y - VIEW_Y - 16 - size / 2) * range / Math.max(1, layout.viewH - 32 - size);
		}
	}

	private static void pressed(int mx, int my) {
		handledClick = Mouse.clickTime;
		Box b = under(mx, my);
		boolean place = picked != null && b != null && (b.kind == B_TAB || held(b));
		boolean pan = AcademyPhone.on && inView(mx - originX, my - originY) && screen.ask == null && (b == null || held(b) || b.kind >= ANSWERS.length);
		if (!held(b) && !place && !pan) {
			picked = null;
			return; // a button: the click is the component's
		}
		Mouse.clickButton = 0;
		press = b == null ? new Box(B_LINE, 0, 0, 0, 0, 0, null) : b;
		pressX = lastX = mx - originX;
		pressY = lastY = my - originY;
		pressScroll = scroll;
		panned = false;
		paint = -1;
		if (!AcademyPhone.on && screen.clean && b.kind == B_CELL) {
			paint(b, true);
		}
	}

	private static void hold(int x, int y) {
		boolean moved = Math.abs(x - pressX) + Math.abs(y - pressY) >= 6;
		if (AcademyPhone.on) { // a finger moves the list
			panned |= moved;
			if (panned) {
				scroll = pressScroll + pressY - y;
			}
			return;
		}
		if (screen.clean) {
			int steps = Math.max(Math.abs(x - lastX), Math.abs(y - lastY)) / 8 + 1;
			for (int i = 1; i <= steps && press.kind == B_CELL; i++) { // every cell on the way, however fast the hand
				Box b = under(originX + lastX + (x - lastX) * i / steps, originY + lastY + (y - lastY) * i / steps);
				if (b != null && b.kind == B_CELL) {
					paint(b, false);
				}
			}
			lastX = x;
			lastY = y;
			return;
		}
		if (drag == null && moved && press.kind < ANSWERS.length && dragged(press)) {
			drag = press;
		}
		if (drag != null && x >= LEFT && x < layout.scrollX + 16) { // the list moves under a drag held at its edge
			if (y > VIEW_Y && y < VIEW_Y + 26) {
				scroll -= 11;
			} else if (y > VIEW_Y + layout.viewH - 26 && y < layout.barY + 36) {
				scroll += 11;
			}
		}
	}

	/** Marks or unmarks a cell of the clean-up: the first one of a drag says which. A locked one only when it is [first]. */
	private static void paint(Box b, boolean first) {
		boolean locked = screen.cells.is(b.slot, AcademyBankPattern.LOCKED);
		if (locked) {
			if (first) {
				press(CELLS, b.slot, 1); // the world says why it stays
			}
			return;
		}
		boolean is = marked(b.slot);
		if (paint < 0) {
			paint = is ? 0 : 1;
		}
		if (is != (paint == 1)) {
			mark(b.slot, paint == 1);
			press(CELLS, b.slot, paint == 1 ? 1 : 2);
		}
	}

	private static void letGo() {
		Box from = press, at = under(pointX(), pointY());
		boolean wasDrag = drag != null;
		Drop to = wasDrag ? drop(drag) : null;
		press = drag = null;
		if (wasDrag) {
			send(from, to);
			return;
		}
		if (panned || at == null || at.kind != from.kind || at.slot != from.slot) {
			return;
		}
		if (picked != null) { // a phone's second tap: where it goes
			Box what = picked;
			picked = null;
			send(what, drop(what));
		} else if (at.kind == B_ROW) {
			if (screen.view > 0) {
				press(GROUPS, at.slot, 1);
			} else {
				ScriptRunner.layoutMiniMenu(); // its tabs to choose from
			}
		} else if (at.kind == B_CELL && screen.clean) {
			if (AcademyPhone.on && screen.cells.ids[at.slot] >= 0) {
				paint = -1;
				paint(at, true);
			}
		} else if (AcademyPhone.on && dragged(at)) {
			picked = at;
		} else if (at.kind == B_CELL && screen.cells.ids[at.slot] >= 0) {
			press(CELLS, at.slot, 1);
		}
	}

	private static void send(Box from, Drop to) {
		if (to != null) {
			dropped(from.kind == B_CELL ? CELLS : GROUPS, from.slot, to.component, to.slot);
		}
	}

	/** Where what is held is let go: under the mouse, or where a finger tapped, whose pointer leaves the screen with it. */
	private static int pointX() {
		return AcademyPhone.on ? originX + pressX : Mouse.lastMouseX;
	}

	private static int pointY() {
		return AcademyPhone.on ? originY + pressY : Mouse.lastMouseY;
	}

	/** Where [what] would go if it were let go now; null for nowhere. */
	private static Drop drop(Box what) {
		Box at = under(pointX(), pointY());
		return at == null || at.kind >= ANSWERS.length ? null : drop(screen, what, at, pointX() - originX - LEFT >= at.x + at.w / 2);
	}

	/** Where [what] goes when it is let go on [at], the mouse in its [right] half or not. */
	static Drop drop(Screen s, Box what, Box at, boolean right) {
		boolean group = what.kind != B_CELL;
		Drop d = new Drop();
		d.over = at;
		if (at.kind == B_TAB) {
			d.component = TABS;
			d.slot = at.slot;
			return group || at.slot != PLUS ? d : null;
		}
		boolean head = at.kind == B_HEAD || at.kind == B_LAYOUT || at.kind == B_STAR || at.kind == B_TURN;
		if (!head && at.kind != B_CELL) {
			return null;
		}
		int to = at.kind == B_CELL ? s.cells.groups[at.slot] : at.kind == B_LAYOUT ? at.slot / 10 : at.slot;
		if (group) {
			if (to < 0 || to == what.slot) {
				return null;
			}
			d.component = GROUPS;
			d.group = to;
			d.after = head ? right : nth(s, at.slot) * 2 >= size(s, to);
			d.slot = to * 2 + (d.after ? 1 : 0);
			return d;
		}
		if (at.kind == B_CELL) {
			d.component = CELLS;
			d.slot = at.slot;
			return at.slot == what.slot || s.cells.is(at.slot, AcademyBankPattern.COPY) ? null : d;
		}
		d.component = GROUPS;
		d.group = to;
		d.slot = to * 2;
		return to == s.cells.groups[what.slot] ? null : d;
	}

	/** A cell's place among its group's. */
	private static int nth(Screen s, int cell) {
		int n = 0;
		for (int c = 0; c < cell; c++) {
			n += s.cells.groups[c] == s.cells.groups[cell] ? 1 : 0;
		}
		return n;
	}

	private static int size(Screen s, int group) {
		int n = 0;
		for (int c = 0; c < s.cells.size; c++) {
			n += s.cells.groups[c] == group ? 1 : 0;
		}
		return n;
	}

	// ---- drawing ----

	private static final int GOLD = 0xc79a2e, EDGE = 0x5b5140, DARK = 0x2b251e, LIT = 0x4c3417, PALE = 0xffd9a0, COUNT = 0x9f9278, SHADOW = 0x302020;
	private static Box hovered; // under the mouse, and since when, for its tooltip
	private static int hoveredAt;

	/** A component was drawn: the painter's turn, after all of the bank. */
	static void drawn(Component c, int x, int y) {
		AcademyBankPattern.drawn(c, x, y);
		if (c != painter || painter == null || !showing || screen == null) {
			return;
		}
		originX = x;
		originY = y;
		drawnAt = AcademyOsrsUi.frame();
		Box mouse = AcademyPhone.on || Cs1ScriptRunner.isMenuOpen ? null : under(Mouse.lastMouseX, Mouse.lastMouseY);
		if (mouse == null || hovered == null || mouse.kind != hovered.kind || mouse.slot != hovered.slot) {
			hoveredAt = client.loop;
		}
		hovered = mouse;
		Box moving = drag != null ? drag : picked;
		Drop drop = drag != null ? drop(drag) : null;
		int lit = drop != null ? drop.group : drag == null && mouse != null && mouse.kind >= B_HEAD && mouse.kind <= B_TURN && mouse.kind != B_CELL
			? mouse.kind == B_LAYOUT ? mouse.slot / 10 : mouse.slot : -1;
		int[] clip = new int[4];
		AcademyScrollbar.saveClip(clip);
		AcademyScrollbar.clip(clip, x + LEFT, y + VIEW_Y, x + layout.scrollX, y + VIEW_Y + layout.viewH);
		for (Box b : contentBoxes) {
			int by = y + VIEW_Y + b.y - scroll;
			if (by < y + VIEW_Y + layout.viewH && by + b.h > y + VIEW_Y) {
				draw(b, x + LEFT + b.x, by, b == mouse && drag == null, lit, drop, moving);
			}
		}
		AcademyScrollbar.restoreClip(clip);
		if (height > layout.viewH) {
			AcademyScrollbar.render(scroll, height, x + layout.scrollX, y + VIEW_Y, layout.viewH);
		}
		for (Box b : windowBoxes) {
			draw(b, x + b.x, y + b.y, b == mouse && drag == null, -1, drop, moving);
		}
		if (drag != null) {
			ghost(Mouse.lastMouseX + 10, Mouse.lastMouseY + 8);
		} else if (mouse != null && client.loop - hoveredAt > 25) {
			tooltip(tip(mouse), Mouse.lastMouseX, Mouse.lastMouseY, x + LEFT, x + layout.scrollX + 16);
		}
	}

	private static void draw(Box b, int x, int y, boolean over, int lit, Drop drop, Box moving) {
		over &= live(b);
		switch (b.kind) {
			case B_BAR:
				control(b, x, y, over, has(b));
				break;
			case B_TAB:
				tab(b, x, y, drop != null && drop.over == b);
				break;
			case B_ROW:
				row(b, x, y, over);
				break;
			case B_HEAD: {
				Group g = screen.groups.get(b.slot);
				boolean own = moving != null && moving.kind == B_HEAD && moving.slot == b.slot;
				if (over || own || lit == b.slot && drop == null) {
					fill(x, y, b.w, b.h, 0xffffff, own ? 40 : 13);
				} else if (lit == b.slot) {
					fill(x, y, b.w, b.h, AcademyOsrsUi.ORANGE, 51);
				}
				for (int i = 0; i < 6; i++) {
					fill(x + 3 + i % 2 * 4, y + 6 + i / 2 * 4, 2, 2, 0xb4965a, 256);
				}
				int at = x + 15;
				at += text(Fonts.b12Full, g.name, at, y, b.h, AcademyOsrsUi.ORANGE) + 5;
				at += text(Fonts.p11Full, "" + g.count, at, y, b.h, COUNT) + 8;
				if (b.w == layout.content - 4) { // alone in its row: a line to its layout's name
					int end = x + b.w - 4 - g.layouts.length * 31 - (g.star >= 0 ? 31 : 0) - (g.turn >= 0 ? 23 : 0);
					end -= g.layouts.length > 0 ? 8 + width(Fonts.p11Full, g.layouts[Math.min(g.chosen, g.layouts.length - 1)]) : 0;
					fill(at, y + 12, end - at, 1, EDGE, 256);
				}
				if (drop != null && lit == b.slot && drop.component == GROUPS && moving.kind != B_CELL) {
					fill(drop.after ? x + b.w : x - 2, y, 2, b.h, 0xffff00, 256);
				}
				break;
			}
			case B_CHOSEN:
				text(Fonts.p11Full, b.text, x, y, b.h, 0xffff00);
				break;
			case B_LAYOUT: {
				Group g = screen.groups.get(b.slot / 10);
				int chosen = sentTo == LAYOUTS && sentSlot / 10 == b.slot / 10 ? sentSlot % 10 : g.chosen;
				small(b, x, y, over, chosen == b.slot % 10);
				picture(b.text, x + 3, y + 3);
				break;
			}
			case B_STAR: {
				boolean on = screen.groups.get(b.slot).star == 1 ^ sent(STAR, b.slot);
				small(b, x, y, over, on);
				star(x + 6, y + 2, on ? 0xffd24a : 0x7d735f);
				break;
			}
			case B_TURN: {
				boolean up = screen.groups.get(b.slot).turn == 1 ^ sent(TURN, b.slot);
				for (int i = 0; i < 5; i++) {
					fill(x + 9 - 1 - i, y + (up ? 5 + i * 2 : 13 - i * 2), 2 + i * 2, 2, over ? 0xffffff : AcademyOsrsUi.ORANGE, 256);
				}
				break;
			}
			case B_CELL:
				cell(b, x, y, over, lit, drop, moving);
				break;
			case B_LINE:
				fill(x, y, b.w, b.h, 0x6d624d, 256);
				break;
			case B_RULE:
				fill(x, y, b.w, b.h, EDGE, 256);
				break;
			case B_WORDS:
				if (b.slot == 0) {
					text(Fonts.p11Full, b.text, x, y, b.h, 0xd8ccb2);
				} else {
					String words = sentence();
					text(width(Fonts.p12Full, words) <= b.w ? Fonts.p12Full : Fonts.p11Full, words, x, y, b.h, 0xffffff);
				}
				break;
			case B_SECTION: {
				Block k = screen.blocks.get(b.slot);
				int at = x + 2;
				at += text(Fonts.b12Full, k.name, at, y, b.h, AcademyOsrsUi.ORANGE) + 5;
				at += text(Fonts.p11Full, k.count + ", worth " + k.worth, at, y, b.h, COUNT) + 8;
				int end = x + b.w - 8 - (k.all < 0 ? 0 : width(Fonts.p11Full, k.all == 0 ? "Mark all" : "Unmark all") + 19);
				fill(at, y + 12, end - at, 1, EDGE, 256);
				break;
			}
			case B_ASK:
				fill(x - 1, y - 1, b.w + 2, b.h + 2, 0, 256);
				fill(x, y, b.w, b.h, 0x6d624d, 256);
				fill(x + 2, y + 2, b.w - 4, b.h - 4, 0x3d342c, 256);
				centred(b.text, Fonts.p12Full, x, y + 14, b.w, 16, AcademyOsrsUi.ORANGE);
				centred("You can take them back until you log out.", Fonts.p11Full, x, y + b.h - 80, b.w, 18, 0xffffff);
				if (askMax > 0) {
					AcademyScrollbar.render(askScroll, askMax + askRows, x + b.w - 22, y + 38, askRows * 32);
				}
				break;
			default:
				item(screen.ask[b.slot], x, y, 256);
		}
	}

	/** The words in the bar's free room. */
	private static String sentence() {
		if (screen.clean) {
			int n = markedCount();
			return n == 0 ? AcademyPhone.on ? "Tap the items to destroy" : "Click or drag across items" : n + " marked" + (n == screen.marked ? ", worth " + screen.worth : "");
		}
		return !screen.shapes() ? "" : !AcademyPhone.on ? "Drag a group to move it" : picked == null ? "Tap a group, then where it goes" : "Now tap where it goes";
	}

	/** A cell: the gold behind it, its item as it stands there, and its marks. */
	private static void cell(Box b, int x, int y, boolean over, int lit, Drop drop, Box moving) {
		AcademyBankPattern.Cells c = screen.cells;
		int id = c.ids[b.slot], ix = x + (b.w - 36) / 2, iy = y + (b.h - 32) / 2;
		boolean row = c.is(b.slot, AcademyBankPattern.ROW), left = c.is(b.slot, AcademyBankPattern.LEFT), right = c.is(b.slot, AcademyBankPattern.RIGHT);
		if (row || left || right) {
			fill(x, y, b.w, b.h, 0xffd24a, 18);
		}
		if (lit >= 0 && c.groups[b.slot] == lit) {
			fill(x, y, b.w, b.h, AcademyOsrsUi.ORANGE, 31);
		}
		boolean marked = screen.clean && id >= 0 && marked(b.slot);
		if (marked) {
			fill(x, y, b.w, b.h, 0x8a1a12, 170);
		} else if (id >= 0 && (over || moving != null && moving.kind == B_CELL && moving.slot == b.slot)) {
			fill(x, y, b.w, b.h, 0xffffff, 20);
		}
		if (row) {
			fill(x, y + b.h - 1, b.w, 1, GOLD, 256);
			fill(x, y, b.w, 1, GOLD, 85);
		}
		if (left) {
			fill(x, y, 1, b.h, GOLD, 256);
		}
		if (right) {
			fill(x + b.w - 1, y, 1, b.h, GOLD, 256);
		}
		if (id < 0) {
			if (row || left || right) {
				dashed(x + (b.w - 14) / 2, y + (b.h - 14) / 2, 14, 14, 0x6d624d);
			}
			if (drop != null && drop.over == b && drop.component == CELLS) {
				outline(x + 1, y + 1, b.w - 2, b.h - 2, 0xffff00);
			}
			return;
		}
		Integer amount = amounts.get(id);
		if (c.is(b.slot, AcademyBankPattern.OUTLINE)) {
			missing(id, ix, iy);
		} else if (c.is(b.slot, AcademyBankPattern.COPY)) {
			item(id, ix, iy, 128);
			arrow(x + b.w - 14, y + b.h - 13);
		} else if (amount == null || amount == 0) {
			kept(id, ix, iy);
		} else {
			item(id, ix, iy, 256);
			if (amount > 1) {
				Fonts.p11Full.renderLeft(Inv.formatObjAmount(amount), x + 4, y + 13, 0xffff00, 0);
			}
		}
		if (c.is(b.slot, AcademyBankPattern.NEW)) {
			centred("New", x, y + b.h - 12, b.w, 12, 0xffff00);
		}
		if (!screen.clean && c.is(b.slot, AcademyBankPattern.PINNED)) {
			diamond(x + b.w - 8, y + 6);
		}
		if (marked) {
			for (int i = 0; i < 11; i++) {
				fill(x + b.w - 15 + i, y + 3 + i, 3, 2, 0xff3b2f, 256);
				fill(x + b.w - 15 + i, y + 13 - i, 3, 2, 0xff3b2f, 256);
			}
		}
		if (screen.clean && c.is(b.slot, AcademyBankPattern.LOCKED)) {
			padlock(x + b.w - 15, y + b.h - 10);
		}
		if (drop != null && drop.over == b && drop.component == CELLS) {
			outline(x + 1, y + 1, b.w - 2, b.h - 2, 0xffff00);
		}
		if (screen.ask == null) {
			labelled(b.slot, id, ix, iy);
		}
	}

	private static Component[] slots = {};

	/** Tells RuneLite's item overlays (the herb and seed names) where an item of the screen is, as the bank's own are. */
	private static void labelled(int slot, int id, int x, int y) {
		if (slot >= slots.length) {
			slots = java.util.Arrays.copyOf(slots, slot + 100);
		}
		Component c = slots[slot];
		if (c == null) {
			c = slots[slot] = child(CELLS, slot);
			c.width = 36;
			c.height = 32;
		}
		c.objId = id;
		c.objCount = 1;
		c.rectangle = painter.rectangle;
		c.rectangleLoop = InterfaceList.currentRenderLoop;
		AcademyRuneLiteClient.componentDrawn(c, x, y);
	}

	private static void control(Box b, int x, int y, boolean over, boolean live) {
		if (b.slot == CLOSE) {
			Sprite s = sprite(ui.all[TITLE_X].spriteId);
			if (s != null) {
				s.render(x, y);
			}
			if (over) {
				fill(x, y, b.w, b.h, 0xffffff, 40);
			}
			return;
		}
		if (b.slot >= MARK_ALL) {
			small(b, x, y, over, false);
			centred(b.text, Fonts.p11Full, x, y, b.w, b.h, AcademyOsrsUi.ORANGE);
			return;
		}
		boolean pressed = sent(BAR, b.slot), on, tick = false;
		switch (b.slot) {
			case 0: case 1: case 2: case 3:
				on = sentTo == BAR && sentSlot < AUTO ? pressed : screen.style == b.slot;
				break;
			case AUTO:
				on = false;
				tick = screen.is('a') ^ pressed;
				break;
			case MISSING:
				on = false;
				tick = screen.is('m') ^ pressed;
				break;
			case NOW:
				on = screen.is('w') ^ pressed;
				break;
			case ON_TABS: case ON_LAYOUTS:
				on = sentTo == BAR && (sentSlot == ON_TABS || sentSlot == ON_LAYOUTS) ? pressed : screen.is(b.slot == ON_TABS ? 't' : 's');
				break;
			case DESTROY: case YES:
				on = live;
				break;
			default:
				on = pressed;
		}
		face(x, y, b.w, b.h, on, over, live);
		int colour = !live ? 0x737373 : b.slot == DESTROY || b.slot == YES ? 0xffffff : AcademyOsrsUi.ORANGE;
		int w = width(Fonts.p11Full, b.text);
		if (b.slot == AUTO || b.slot == MISSING) {
			int bx = x + (b.w - w - 17) / 2;
			outline(bx, y + 12, 12, 12, colour);
			if (tick) {
				for (int i = 0; i < 8; i++) { // down to the third column and up again
					fill(bx + 2 + i, y + 17 + (i < 3 ? i : 5 - i) - (i < 3 ? 0 : 1), 1, 3, 0x00ff00, 256);
				}
			}
			text(Fonts.p11Full, b.text, bx + 17, y, b.h, colour);
		} else if (b.slot < AUTO) {
			int icon = STYLE_ICONS[b.slot], iw = Math.min(26, b.w - w - 6), ih = iw * 32 / 36, at = x + (b.w - iw - w) / 2;
			icon(icon, at, y + (b.h - ih) / 2, iw, ih, 256);
			text(Fonts.p11Full, b.text, at + iw, y, b.h, colour);
		} else {
			centred(b.text, Fonts.p11Full, x, y, b.w, b.h, colour);
		}
	}

	private static final int COINS = 995;
	private static final int[] STYLE_ICONS = {4151, 1275, 11724, COINS}; // Combat, Skills, Gear, Value

	private static final int FACE_TAB = 1421, FACE_TAB_SELECTED = 1419; // the bank's tab faces (762's scripts set them)

	private static void tab(Box b, int x, int y, boolean lit) {
		int view = sentTo == TABS ? sentSlot : screen.view;
		Sprite s = sprite(AcademyBank.narrowTab(view == b.slot && b.slot != PLUS ? FACE_TAB_SELECTED : FACE_TAB, b.w != TAB_SIZE));
		if (s != null) {
			s.render(x, y);
		}
		int cy = FACE_Y - TAB_Y + y;
		if (b.slot == 0) {
			Component all = ui.all[42]; // the bank's own mark for all of it
			Sprite mark = sprite(all.spriteId);
			if (mark != null) {
				mark.renderResized(x + (b.w - all.width) / 2, y + all.baseY - ui.all[41].baseY, all.width, all.height);
			}
		} else if (b.slot == PLUS) {
			Sprite plus = sprite(1435);
			if (plus != null) {
				plus.render(x + (b.w - 36) / 2, cy + 2);
			}
		} else if (screen.tabs.get(b.slot - 1) > 0) {
			icon(screen.tabs.get(b.slot - 1), x + (b.w - 31) / 2, cy + 5, 31, 28, 256);
		} else {
			centred("" + b.slot, Fonts.b12Full, x, cy, b.w, 36, 0x8f8a7c);
		}
		if (lit) {
			fill(x + 1, cy, b.w - 2, 37, 0xffffff, 60);
		}
	}

	/** A group of the list: its icon, name and count, and the tab it goes to. */
	private static void row(Box b, int x, int y, boolean over) {
		Group g = screen.groups.get(b.slot);
		boolean lit = screen.view > 0 && g.tab == screen.view ^ sent(GROUPS, b.slot), none = g.count == 0;
		fill(x, y, b.w, b.h, lit ? LIT : DARK, 256);
		outline(x, y, b.w, b.h, over ? PALE : lit ? AcademyOsrsUi.ORANGE : EDGE);
		icon(g.icon, x + 5, y + 2, 24, 21, none ? 102 : 256);
		int chipW = layout.wide ? 36 : 32, chip = x + b.w - 4 - chipW, at = x + (layout.wide ? 35 : 31), gap = layout.wide ? 6 : 4;
		String count = "" + g.count;
		Font font = at + width(Fonts.p12Full, g.name) + gap + width(Fonts.p11Full, count) < chip ? Fonts.p12Full : Fonts.p11Full;
		at += text(font, g.name, at, y, b.h, lit ? 0xffffff : none ? 0xa98d63 : AcademyOsrsUi.ORANGE) + gap;
		text(Fonts.p11Full, count, at, y, b.h, COUNT);
		fill(chip, y + 3, chipW, 19, 0x1f1a14, 256);
		int icon = g.tab > 0 && g.tab <= screen.tabs.size() ? screen.tabs.get(g.tab - 1) : 0;
		if (icon > 0) {
			int w = width(Fonts.p11Full, "" + g.tab) + 20;
			text(Fonts.p11Full, "" + g.tab, chip + (chipW - w) / 2, y + 3, 19, 0xffff00);
			icon(icon, chip + (chipW - w) / 2 + w - 19, y + 4, 19, 17, 256);
		} else {
			centred(g.tab > 0 ? "" + g.tab : "-", Fonts.p11Full, chip, y + 3, chipW, 19, g.tab > 0 ? 0xffff00 : 0x7d735f);
		}
	}

	/** What is dragged, by the mouse: a group's name, or the item. */
	private static void ghost(int x, int y) {
		if (drag.kind == B_CELL) {
			item(screen.cells.ids[drag.slot], x, y, 256);
			return;
		}
		String name = screen.groups.get(drag.slot).name;
		int w = width(Fonts.b12Full, name) + 14;
		fill(x, y, w, 24, DARK, 238);
		outline(x, y, w, 24, AcademyOsrsUi.ORANGE);
		text(Fonts.b12Full, name, x + 7, y, 24, AcademyOsrsUi.ORANGE);
	}

	/** A box's tooltip: what a picture means, and what is in a tab; null for what says so itself. */
	private static String tip(Box b) {
		if (b.kind == B_TAB && b.slot > 0 && b.slot != PLUS) {
			StringBuilder in = new StringBuilder();
			for (Group g : screen.groups) {
				if (g.tab == b.slot) {
					in.append(in.length() == 0 ? "" : ", ").append(g.name);
				}
			}
			return in.length() == 0 ? null : in.toString();
		}
		return b.kind == B_TAB && b.slot == PLUS ? "New tab" : b.kind == B_LAYOUT ? options(b)[0] : b.kind == B_STAR ? "Best worn, in gold"
			: b.kind == B_TURN ? screen.groups.get(b.slot).turn == 1 ? "Weakest first" : "Best first"
			: b.kind == B_BAR && b.slot == MISSING ? "Outline the pieces you have never owned" : null;
	}

	/** The bank's yellow tooltip under the mouse, kept between [left] and [right]. */
	private static void tooltip(String words, int x, int y, int left, int right) {
		if (words == null) {
			return;
		}
		JagString text = JagString.of(words);
		int w = Math.min(220, width(Fonts.p12Full, words)), lines = Fonts.p12Full.getParagraphLineCount(text, w);
		int h = lines * 14 + 5;
		x = Math.max(left, Math.min(right - w - 7, x + 4));
		y += 22;
		fill(x, y, w + 7, h, 0, 256);
		fill(x + 1, y + 1, w + 5, h - 2, 0xffffa0, 256);
		Fonts.p12Full.drawInterfaceText(text, x + 4, y + 1, w, h - 2, 0, -1, 0, 1, 14);
	}

	// ---- the pieces ----

	/** A small dark button of the headings. */
	private static void small(Box b, int x, int y, boolean over, boolean on) {
		fill(x, y, b.w, b.h, on ? LIT : DARK, 256);
		outline(x, y, b.w, b.h, over ? PALE : on ? AcademyOsrsUi.ORANGE : EDGE);
	}

	/** A layout's pictures: which item stands where, four rows of them, an item kind a letter. */
	private static final String[][] PICTURES = {{"row", "aaaabbbbccccdddd"}, {"col", "abcdabcdabcdabcd"}, {"slot", "aaaaaabbbbbbcccc"}, {"pair", "abababcdcdcdefef"},
		{"over", "aaaabbbbaaaabbbb"}, {"flow", "abcdefabcdefabcd"}, {"size", "aaaaaaaabbbbcccc"}, {"trip", "aabccdeefgghiijk"}};
	private static final int[] PICTURE_COLOURS = {0xff981f, 0x5fb0e8, 0x7fd069, 0xe36b6b, 0xe8dc6a, 0xc58be8, 0xffffff};

	private static void picture(String name, int x, int y) {
		for (String[] p : PICTURES) {
			if (p[0].equals(name)) {
				int across = name.equals("slot") || name.equals("flow") || name.equals("pair") ? 6 : 4, step = across == 6 ? 3 : 5;
				for (int i = 0; i < 16; i++) {
					fill(x + (across == 6 ? 1 : 0) + i % across * step, y + 1 + i / across * 3, step - 1, 2, PICTURE_COLOURS[(p[1].charAt(i) - 'a') % 7], 256);
				}
			}
		}
	}

	private static final String[] STAR_ROWS = {"......#......", "......#......", ".....###.....", ".....###.....", "#############", ".###########.", "...#######...",
		"...#######...", "...#######...", "..####.####..", "..###...###..", ".##.......##."};

	private static void star(int x, int y, int colour) {
		shape(STAR_ROWS, x, y, colour);
	}

	private static void shape(String[] rows, int x, int y, int colour) {
		for (int r = 0; r < rows.length; r++) {
			for (int c = 0; c < rows[r].length(); c++) {
				int from = c;
				while (c < rows[r].length() && rows[r].charAt(c) == '#') {
					c++;
				}
				if (c > from) {
					fill(x + from, y + r, c - from, 1, colour, 256);
				}
			}
		}
	}

	private static final String[] ARROW = {"#######", ".######", "..#####", "..#####", ".######", "####.##", "###...#"};

	/** A copy's mark: a small gold arrow. */
	static void arrow(int x, int y) {
		shape(ARROW, x + 1, y + 1, 0);
		shape(ARROW, x - 1, y, 0);
		shape(ARROW, x, y, 0xffd24a);
	}

	/** The mark of what was moved by hand: a diamond about x, y. */
	static void diamond(int x, int y) {
		for (int pass = 0; pass < 2; pass++) {
			for (int i = 0; i < 7; i++) {
				int half = i < 4 ? i : 6 - i;
				fill(x - half + 1 - pass, y - 3 + i + 1 - pass, half * 2 + 1, 1, pass == 0 ? 0 : AcademyOsrsUi.ORANGE, 256);
			}
		}
	}

	private static void padlock(int x, int y) {
		fill(x + 1, y + 1, 9, 7, 0, 256);
		fill(x, y, 9, 7, 0xe0a22a, 256);
		fill(x + 2, y - 5, 5, 1, 0xcfc6b0, 256);
		fill(x + 1, y - 4, 2, 4, 0xcfc6b0, 256);
		fill(x + 6, y - 4, 2, 4, 0xcfc6b0, 256);
	}

	/** An item taken out, whose place is kept: faded, with a 0. */
	static void kept(int id, int x, int y) {
		item(id, x, y, 97);
		text(Fonts.p11Full, "0", x, y - 2, 12, 0xb9b08f);
	}

	/** A piece never owned: grey and faint in a dashed box. */
	static void missing(int id, int x, int y) {
		Sprite s = made("grey " + id, () -> {
			SoftwareSprite from = (SoftwareSprite) Inv.renderObjectSprite(SHADOW, true, id, false, 1, 1, false);
			if (from == null) {
				return null; // its model is on its way
			}
			for (int i = 0; i < from.pixels.length; i++) {
				int p = from.pixels[i], g = ((p >> 16 & 255) * 54 + (p >> 8 & 255) * 183 + (p & 255) * 19) >> 8;
				from.pixels[i] = p == 0 ? 0 : Math.max(1, g) * 0x10101;
			}
			return from;
		});
		if (s != null) {
			s.renderAlpha(x, y, 36, 32, 77);
		}
		dashed(x, y - 1, 36, 34, 0x8f8469);
	}

	/** An item as the bank shows it (its picture is its amount's: coins, arrows), [opacity] of 256. */
	static void item(int id, int x, int y, int opacity) {
		Integer amount = amounts.get(id);
		Sprite s = Inv.getObjectSprite(1, id, false, amount == null ? 1 : Math.max(1, amount), SHADOW);
		if (s == null) {
			return; // its model is on its way
		}
		if (opacity < 256) {
			s.renderAlpha(x, y, 36, 32, opacity);
		} else {
			s.render(x, y);
		}
	}

	/** An item as a picture [w] x [h] px, each pixel the mean of those it stands for: a small one stays smooth. */
	private static void icon(int id, int x, int y, int w, int h, int opacity) {
		Sprite s = made("icon " + id + " " + w, () -> {
			SoftwareSprite from = (SoftwareSprite) Inv.renderObjectSprite(SHADOW, true, id, false, 1, id == COINS ? 25 : 1, false);
			return from == null ? null : shrunk(from, w, h);
		});
		if (s != null && opacity < 256) {
			s.renderAlpha(x, y, w, h, opacity);
		} else if (s != null) {
			s.render(x, y);
		}
	}

	static SoftwareSprite shrunk(SoftwareSprite from, int w, int h) {
		SoftwareSprite to = new SoftwareSprite(w, h);
		int n = 4; // samples a side
		for (int i = 0; i < w * h; i++) {
			int r = 0, g = 0, b = 0, full = 0;
			for (int k = 0; k < n * n; k++) {
				int p = from.pixels[(i / w * n + k / n) * from.height / (h * n) * from.width + (i % w * n + k % n) * from.width / (w * n)];
				if (p != 0) {
					full++;
					r += p >> 16 & 255;
					g += p >> 8 & 255;
					b += p & 255;
				}
			}
			to.pixels[i] = full * 2 < n * n ? 0 : Math.max(1, r / full << 16 | g / full << 8 | b / full);
		}
		return to;
	}

	private static final java.util.Map<String, Sprite> made = new java.util.HashMap<>();

	/** A sprite made here, kept for the renderer it was made for. */
	private static Sprite made(String name, java.util.function.Supplier<SoftwareSprite> paint) {
		String key = (GlRenderer.enabled ? "gl " : "") + name;
		Sprite s = made.get(key);
		if (s == null) {
			SoftwareSprite soft = paint.get();
			if (soft != null) {
				s = GlRenderer.enabled ? new GlSprite(soft) : soft;
				made.put(key, s);
			}
		}
		return s;
	}

	private static final Component held = new Component(); // asks for the cache's sprites as a component does

	private static Sprite sprite(int id) {
		held.spriteId = id;
		return held.getSprite(false);
	}

	/** The game's stone button stretched to w x h: its 6 px edges kept; red while [on], bright under the mouse, grey when dead. */
	private static void face(int x, int y, int w, int h, boolean on, boolean over, boolean live) {
		Sprite s = made("face " + w + "x" + h + on + over + live, () -> {
			SoftwareSprite from = AcademyOsrsUi.piece(on ? AcademyOsrsUi.BUTTON_SELECTED : AcademyOsrsUi.BUTTON), to = new SoftwareSprite(w, h);
			if (from == null) {
				return null;
			}
			for (int py = 0; py < h; py++) {
				for (int px = 0; px < w; px++) {
					int p = from.pixels[stretched(py, h, from.height) * from.width + stretched(px, w, from.width)];
					int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
					if (!live) {
						r = g = b = (r * 54 + g * 183 + b * 19 >> 8) * 7 / 10;
					} else if (over) {
						r = Math.min(255, r * 115 / 100);
						g = Math.min(255, g * 115 / 100);
						b = Math.min(255, b * 115 / 100);
					}
					to.pixels[py * w + px] = p == 0 ? 0 : Math.max(1, r << 16 | g << 8 | b);
				}
			}
			return to;
		});
		if (s != null) {
			s.render(x, y);
		}
	}

	/** Where [at] of [to] px is in [from] px: the 6 at either end kept, the middle stretched. */
	static int stretched(int at, int to, int from) {
		return at < 6 ? at : at >= to - 6 ? from - (to - at) : 6 + (at - 6) * (from - 12) / Math.max(1, to - 12);
	}

	private static int width(Font font, String s) {
		return font.getStringWidth(JagString.of(s));
	}

	/** Writes a line in the middle of h px; returns its width. */
	private static int text(Font font, String s, int x, int y, int h, int colour) {
		int w = width(font, s);
		font.drawInterfaceText(JagString.of(s), x, y, w + 50, h, colour, 0, 0, 1, 0);
		return w;
	}

	private static void centred(String s, Font font, int x, int y, int w, int h, int colour) {
		text(font, s, x + (w - width(font, s)) / 2, y, h, colour);
	}

	static void centred(String s, int x, int y, int w, int h, int colour) {
		centred(s, Fonts.p11Full, x, y, w, h, colour);
	}

	/** A filled box, [opacity] of 256. */
	static void fill(int x, int y, int w, int h, int colour, int opacity) {
		if (w <= 0 || h <= 0) {
			return;
		}
		if (GlRenderer.enabled) {
			GlRaster.fillRectAlpha(x, y, w, h, colour, opacity);
		} else if (opacity >= 256) {
			SoftwareRaster.fillRect(x, y, w, h, colour);
		} else {
			SoftwareRaster.fillRectAlpha(x, y, w, h, colour, opacity);
		}
	}

	static void outline(int x, int y, int w, int h, int colour) {
		fill(x, y, w, 1, colour, 256);
		fill(x, y + h - 1, w, 1, colour, 256);
		fill(x, y + 1, 1, h - 2, colour, 256);
		fill(x + w - 1, y + 1, 1, h - 2, colour, 256);
	}

	private static void dashed(int x, int y, int w, int h, int colour) {
		for (int i = 0; i < w; i += 5) {
			fill(x + i, y, Math.min(3, w - i), 1, colour, 256);
			fill(x + i, y + h - 1, Math.min(3, w - i), 1, colour, 256);
		}
		for (int i = 0; i < h; i += 5) {
			fill(x, y + i, 1, Math.min(3, h - i), colour, 256);
			fill(x + w - 1, y + i, 1, Math.min(3, h - i), colour, 256);
		}
	}

	private AcademyBankSetup() {
	}
}
