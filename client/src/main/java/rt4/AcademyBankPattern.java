package rt4;

/**
 * academy: the sorted bank. The world says where each item of a tab stands (762's PATTERN text, the server's
 * content.interfaces.banksort), in cells ten to a row, and the bank's grid shows it so: its own items, with all their options,
 * moved to their cells; copies of an item that serves in two places, whose clicks are the real item's; outlines of the
 * pieces a set lacks; and the places kept for items taken out. An item the world's text does not name follows at the
 * tab's end, marked New. The drop places for a move by hand (an empty cell, a copy, an outline, a kept place) are the
 * cells of AcademyBankSetup.CELLS.
 *
 * With no text, or one this client cannot read, while a search is on, or on a group's shared storage, the grid is as
 * the bank's scripts lay it out. They stay in charge of it: what they set (each component's base place, the scroll's
 * length) is read, and only where things are drawn this frame is changed.
 */
final class AcademyBankPattern {
	// what a cell's letters say (the server's Cell): a copy, a piece never owned, moved by hand, new; a gold row, a
	// gold block's left and right edge; marked and locked in the clean-up
	static final int COPY = 1, OUTLINE = 2, PINNED = 4, NEW = 8, ROW = 16, LEFT = 32, RIGHT = 64, MARKED = 128, LOCKED = 256, SENT = 512; // sent to a group or a tab by hand
	private static final String LETTERS = "copngabklm";

	/** The cells of a message, ten to a row: each one's item (-1 for an empty cell), its letters and its group (-1 for none). */
	static final class Cells {
		int[] ids = new int[64], flags = new int[64], groups = new int[64];
		int size;
		/** What can be saved as a preset at a cell: its name ("Dharok"). */
		final java.util.Map<Integer, String> kits = new java.util.HashMap<>();

		/** Adds the cells ("0 1 14") that offer the preset [name]. */
		void addKit(String name, String list) {
			for (String cell : list.split(" ")) {
				kits.put(Integer.parseInt(cell), name);
			}
		}

		/** Adds a list's cells ("4151 _ :3 6585c"); throws on one this client does not know. */
		void add(String list) {
			int group = -1;
			for (String token : list.split(" ")) {
				if (token.isEmpty()) {
					continue;
				}
				if (token.charAt(0) == ':') {
					group = Integer.parseInt(token.substring(1));
					continue;
				}
				int at = 0;
				while (at < token.length() && token.charAt(at) >= '0' && token.charAt(at) <= '9') {
					at++;
				}
				int id = at == 0 ? -1 : Integer.parseInt(token.substring(0, at));
				if (at == 0 && token.charAt(at++) != '_') {
					throw new IllegalArgumentException(token);
				}
				int letters = 0;
				for (; at < token.length(); at++) {
					int bit = LETTERS.indexOf(token.charAt(at));
					if (bit < 0) {
						throw new IllegalArgumentException(token);
					}
					letters |= 1 << bit;
				}
				if (size == ids.length) {
					ids = java.util.Arrays.copyOf(ids, size * 2);
					flags = java.util.Arrays.copyOf(flags, size * 2);
					groups = java.util.Arrays.copyOf(groups, size * 2);
				}
				ids[size] = id;
				flags[size] = letters;
				groups[size++] = group;
			}
		}

		boolean is(int cell, int letter) {
			return (flags[cell] & letter) != 0;
		}
	}

	/** The world's text: each tab's cells, [from] to [to] of all of them; from is -1 for a tab it does not name. */
	static final class Pattern {
		final Cells cells = new Cells();
		final int[] from = new int[TABS + 1], to = new int[TABS + 1];
	}

	static final int TABS = 8, COLUMNS = 10, PITCH = 44; // the grid's rows, 44 px apart

	/** Reads the world's text; null for none, and for one this client does not know. */
	static Pattern parse(String text) {
		if (text == null || text.isEmpty()) {
			return null;
		}
		Pattern p = new Pattern();
		java.util.Arrays.fill(p.from, -1);
		try {
			for (String record : text.split("\\|")) {
				String[] f = record.split("~", -1);
				if (f.length != 3 || !f[0].equals("Q") && !f[0].equals("K")) {
					return null;
				}
				if (f[0].equals("K")) {
					p.cells.addKit(f[1], f[2]);
					continue;
				}
				int tab = Integer.parseInt(f[1]);
				p.from[tab] = p.cells.size;
				p.cells.add(f[2]);
				p.to[tab] = p.cells.size;
			}
		} catch (RuntimeException unknown) { // a newer world's
			return null;
		}
		return p;
	}

	/**
	 * The place of each of a tab's [items] (in the bank's order) among its cells [from] to [to], counted from the tab's
	 * first: the cell that names it, or the next free place after the last cell. [filled] is set for each cell one takes.
	 */
	static int[] place(int[] items, Cells c, int from, int to, boolean[] filled) {
		java.util.Map<Integer, java.util.ArrayDeque<Integer>> named = new java.util.HashMap<>();
		for (int cell = from; cell < to; cell++) {
			if (c.ids[cell] >= 0 && !c.is(cell, COPY)) {
				named.computeIfAbsent(c.ids[cell], k -> new java.util.ArrayDeque<>()).add(cell);
			}
		}
		int[] out = new int[items.length];
		int after = to - from;
		for (int i = 0; i < items.length; i++) {
			java.util.ArrayDeque<Integer> cells = named.get(items[i]);
			Integer cell = cells == null ? null : cells.poll();
			out[i] = cell == null ? after++ : cell - from;
			if (cell != null) {
				filled[cell] = true;
			}
		}
		return out;
	}

	private static final int BANK = 762, GRID = 73, SCROLLBAR = 95, BANK_INV = 95, TAB_SIZES = 4885, VARBIT_TAB = 4893, VARC_SEARCHING = 188;
	private static final int FIRST_TAB_PART = 43, LAST_TAB_PART = 72; // the grid's own parts between tabs: separators, ends, markers
	private static final int FIRST_END = 51, LAST_END = 60; // of those, the free room after a tab's last item
	private static final int LEAD = 16; // a separator stands this far above its tab's first item, at most
	private static final int SCROLL_SCRIPT = 72; // sizes a scrollbar's thumb for its layer (RuneLite's UPDATE_SCROLLBAR)

	private static final int COPIES = 819; // before CELLS: what is dropped on a copy is dropped on its cell
	private static final int KIT = 1 << 2, PLACE = 1 << 3; // a cell's second option, and its third
	private static final ServerActiveProperties DROP = new ServerActiveProperties(1 << 21 | KIT, -1); // takes what is dropped on it
	private static final ServerActiveProperties ROWS = new ServerActiveProperties(KIT | PLACE, -1);

	private static AcademyOsrsUi ui;
	private static Component copies, painter;
	private static JagString read; // the text [pattern] was read from
	private static Pattern pattern;
	private static boolean on;
	private static int scriptMax, ownMax = -1, ownHeight, lastY, lastView; // the scroll's length as the script set it, and as shown

	// what is drawn over the grid this frame: a mark's kind, item and place in the grid
	private static final int KEPT = 1, MISSING = 2, ARROW = 3, DIAMOND = 4, FRESH = 5;
	private static int screenX, screenY; // where the grid was last drawn, and when
	private static int drawnAt = -2;
	private static final java.util.List<int[]> marks = new java.util.ArrayList<>();
	private static final java.util.List<int[]> menus = new java.util.ArrayList<>(); // the items with options of their own this frame: a place and its cell

	/** Added to 762 with AcademyBankSetup's parts, over the grid. */
	static void build(AcademyOsrsUi u, Component root) {
		ui = u;
		copies = u.make(COPIES, root, 0, 0, 0, 0, 0);
		read = null;
		pattern = null;
		on = false;
		ownMax = -1;
	}

	/** After the drop places: draws the marks over the items. */
	static void buildPainter(AcademyOsrsUi u, Component root) {
		painter = u.text(root, 0, 0, 0, 0, Sprites.p11FullId, 0, 0);
		painter.hidden = copies.hidden = true;
	}

	/** Whether the bank stands in the world's pattern this frame. */
	static boolean shown() {
		return on;
	}

	/** Every frame the bank is up, after its scripts, AcademyBankWorn and AcademyBankPresets have placed the grid. */
	static void update(boolean known, boolean covered) {
		Component[] all = ui.all;
		Component grid = all[GRID], hits = all[AcademyBankSetup.CELLS];
		JagString text = all[AcademyBankSetup.PATTERN].text;
		if (text != read) {
			read = text;
			pattern = parse(text == null ? null : text.toString());
		}
		boolean was = on;
		on = known && pattern != null && !covered && !grid.hidden && grid.createdComponents != null
			&& VarcDomain.varcs[VARC_SEARCHING] != 1 && !AcademyGroupStorage.shown();
		painter.hidden = copies.hidden = !on;
		if (!on) {
			if (was) {
				putBack(all, grid);
				hits.createdComponents = null;
			}
			return;
		}
		int own = grid.scrollMaxV, view = VarpDomain.getVarbit(VARBIT_TAB);
		boolean again = own != ownMax || !was;
		if (again) { // the grid's script has laid it out again: its own length, and its scroll kept inside that
			scriptMax = own;
			if (was && view == lastView) {
				grid.scrollY = lastY;
			}
		}
		lastView = view;
		int total = lay(all, grid, hits, view);
		int bottom = Math.max(total, grid.height);
		grid.scrollY = Math.max(0, Math.min(grid.scrollY, bottom - grid.height));
		grid.scrollMaxV = bottom;
		if (again || bottom != ownMax || grid.height != ownHeight) {
			resizeThumb(grid, grid.scrollY);
		}
		ownMax = bottom;
		ownHeight = grid.height;
		lastY = grid.scrollY;
		for (Component c : new Component[] {copies, hits, painter}) {
			AcademyBankSetup.move(c, grid.x, grid.y, grid.width, grid.height);
			c.hidden = false;
		}
		copies.scrollY = hits.scrollY = grid.scrollY;
		copies.scrollMaxV = hits.scrollMaxV = bottom;
	}

	/** The grid's parts at the places the bank's script gave them. */
	private static void putBack(Component[] all, Component grid) {
		if (grid.createdComponents != null) {
			for (Component c : grid.createdComponents) {
				if (c != null) {
					c.y = c.baseY;
				}
			}
		}
		for (int i = FIRST_TAB_PART; i <= LAST_TAB_PART; i++) {
			if (part(all[i])) {
				all[i].x = all[i].baseX;
				all[i].y = all[i].baseY;
				all[i].width = all[i].baseWidth;
			}
		}
		if (grid.scrollMaxV == ownMax) {
			grid.scrollMaxV = scriptMax;
			grid.scrollY = Math.max(0, Math.min(grid.scrollY, scriptMax - grid.height));
			resizeThumb(grid, grid.scrollY);
		}
		ownMax = -1;
	}

	private static void resizeThumb(Component grid, int scroll) {
		HookRequest request = new HookRequest();
		request.source = grid;
		request.arguments = new Object[] {SCROLL_SCRIPT, BANK << 16 | SCROLLBAR, BANK << 16 | GRID, scroll};
		InterfaceList.lowPriorityRequests.addTail(request);
	}

	/**
	 * Moves each shown tab's items to their cells and what stands between tabs with them; the drop places and marks are
	 * made as it goes. Returns the content's height. A tab's rows start where the script starts them, lower (or higher) by
	 * what the tabs above it have gained in rows.
	 */
	private static int lay(Component[] all, Component grid, Component hits, int view) {
		int[] start = new int[TABS + 2]; // a tab's first slot in the bank; the untabbed items' are after all of them
		for (int t = 1; t <= TABS; t++) {
			start[t + 1] = start[t] + VarpDomain.getVarbit(TAB_SIZES + t - 1);
		}
		start[0] = start[TABS + 1];
		java.util.List<java.util.List<Component>> tabs = new java.util.ArrayList<>();
		for (int t = 0; t <= TABS; t++) {
			tabs.add(new java.util.ArrayList<>());
		}
		int left = Integer.MAX_VALUE;
		for (Component c : grid.createdComponents) {
			if (c == null || c.hidden || c.objId < 0) {
				continue;
			}
			int t = c.createdComponentId >= start[0] ? 0 : 1;
			while (t > 0 && c.createdComponentId >= start[t + 1]) {
				t++;
			}
			tabs.get(t).add(c);
			left = Math.min(left, c.baseX);
		}
		marks.clear();
		menus.clear();
		Component[] drops = new Component[pattern.cells.size], doubles = new Component[pattern.cells.size];
		int[] first = new int[TABS + 1], lower = new int[TABS + 1], last = new int[TABS + 1];
		java.util.Arrays.fill(first, Integer.MAX_VALUE);
		int gained = 0, height = 0;
		for (int t = 0; t <= TABS; t++) {
			java.util.List<Component> items = tabs.get(t);
			if (items.isEmpty()) {
				continue;
			}
			for (Component c : items) {
				first[t] = Math.min(first[t], c.baseY);
			}
			lower[t] = gained;
			int[] ids = new int[items.size()], at;
			for (int i = 0; i < ids.length; i++) {
				ids[i] = items.get(i).objId;
			}
			int from = pattern.from[t], to = from < 0 ? from : pattern.to[t], count = Math.max(ids.length, 1);
			boolean[] filled = new boolean[pattern.cells.size];
			at = place(ids, pattern.cells, Math.max(from, 0), Math.max(to, 0), filled);
			for (int i = 0; i < ids.length; i++) {
				Component c = items.get(i);
				c.x = x(left, at[i]);
				c.y = first[t] + gained + at[i] / COLUMNS * PITCH;
				count = Math.max(count, at[i] + 1);
				if (from >= 0 && (at[i] >= to - from || pattern.cells.is(from + at[i], NEW))) {
					marks.add(new int[] {FRESH, ids[i], c.x, c.y});
				}
				if (from < 0 || at[i] >= to - from) {
					continue;
				}
				int cell = from + at[i];
				if (pattern.cells.is(cell, PINNED)) {
					marks.add(new int[] {DIAMOND, ids[i], c.x, c.y});
				}
				if (pattern.cells.is(cell, PINNED | SENT) || pattern.cells.kits.containsKey(cell)) {
					menus.add(new int[] {c.x, c.y, cell});
					Component own = created(hits, cell, cell, c.x, c.y); // for menu()'s clicks alone: of no size
					own.width = own.height = 0;
					own.properties = ROWS;
					drops[cell] = own;
				}
			}
			for (int cell = Math.max(from, 0); cell < to; cell++) {
				if (filled[cell]) {
					continue;
				}
				int x = x(left, cell - from), y = first[t] + gained + (cell - from) / COLUMNS * PITCH, id = pattern.cells.ids[cell];
				count = Math.max(count, cell - from + 1);
				Component drop = created(hits, cell, cell, x, y);
				drop.properties = DROP;
				drops[cell] = drop;
				if (id < 0) {
					continue;
				}
				Component real = pattern.cells.is(cell, COPY) ? real(grid, id) : null;
				if (real != null) {
					doubles[cell] = copy(real, cell, x, y);
					marks.add(new int[] {ARROW, id, x, y});
					if (pattern.cells.kits.containsKey(cell)) {
						menus.add(new int[] {x, y, cell});
					}
				} else {
					marks.add(new int[] {pattern.cells.is(cell, OUTLINE) ? MISSING : KEPT, id, x, y});
				}
			}
			last[t] = count - 1;
			int rows = (count + COLUMNS - 1) / COLUMNS;
			height = first[t] + gained + rows * PITCH;
			gained += (rows - (ids.length + COLUMNS - 1) / COLUMNS) * PITCH;
		}
		hits.createdComponents = drops;
		copies.createdComponents = doubles;
		for (int i = FIRST_TAB_PART; i <= LAST_TAB_PART; i++) {
			Component c = all[i];
			int t = -1;
			for (int k = 0; part(c) && k <= TABS; k++) {
				if (first[k] != Integer.MAX_VALUE && first[k] - LEAD <= c.baseY) {
					t = k;
				}
			}
			if (t < 0) {
				continue;
			}
			c.y = c.baseY + lower[t];
			if (i >= FIRST_END && i <= LAST_END) {
				int used = last[t] % COLUMNS + 1, end = x(left, COLUMNS - 1) + 36;
				c.x = used == COLUMNS ? end : x(left, used);
				c.width = end - c.x;
				c.y = first[t] + lower[t] + last[t] / COLUMNS * PITCH;
			}
		}
		return height;
	}

	/** Whether a component of that range is the grid's: the window's own root is among them. */
	private static boolean part(Component c) {
		return c != null && c.overlayer == (BANK << 16 | GRID);
	}

	private static int x(int left, int cell) {
		return AcademyBankPresets.column(left + cell % COLUMNS * PITCH);
	}

	/** The grid's own item [id], wherever it stands: hidden, but with its amount and options, while another tab is viewed (script 1452). Null when it is not in the bank. */
	static Component real(Component grid, int id) {
		for (Component c : grid.createdComponents) {
			if (c != null && c.objId == id) {
				return c;
			}
		}
		return null;
	}

	/** A layer's child for [cell] with the slot [slot], at x, y: last frame's where there is one, so a press on it stays one. */
	private static Component created(Component layer, int cell, int slot, int x, int y) {
		Component[] old = layer.createdComponents;
		Component c = old != null && cell < old.length && old[cell] != null && old[cell].createdComponentId == slot ? old[cell] : new Component();
		c.if3 = true;
		c.type = 5;
		c.overlayer = c.id = layer.id;
		c.createdComponentId = slot;
		AcademyBankSetup.move(c, x, y, 36, 32);
		return c;
	}

	/** The item shown again at x, y: the real one's id, slot and options, so a click on it is a click on that. */
	private static Component copy(Component real, int cell, int x, int y) {
		Component c = created(copies, cell, real.createdComponentId, x, y);
		c.id = real.id;
		c.properties = real.properties;
		c.ops = real.ops;
		c.optionBase = real.optionBase;
		c.dragDeadzone = real.dragDeadzone; // how far and how long a press goes before it is a drag, not a click
		c.dragDeadtime = real.dragDeadtime;
		c.objId = real.objId;
		c.objCount = real.objCount;
		c.outlineThickness = real.outlineThickness;
		c.shadowColor = real.shadowColor;
		c.alpha = 128;
		return c;
	}

	/** With the mouse on an item moved by hand, or of a gold line or a set, rows of its own over Examine. */
	static void menu() {
		if (!on || drawnAt < AcademyOsrsUi.frame() - 1) {
			return;
		}
		int mx = Mouse.lastMouseX - screenX, my = Mouse.lastMouseY - screenY;
		if (mx < 0 || mx >= painter.width || my < 0 || my >= painter.height) {
			return;
		}
		my += ui.all[GRID].scrollY;
		for (int[] m : menus) {
			if (mx >= m[0] && mx < m[0] + 36 && my >= m[1] && my < m[1] + 32) {
				int rows = MiniMenu.size;
				AcademyBankSetup.rows(pattern.cells, m[2], MiniMenu.opBases[rows - 1]);
				for (int i = 2; i < rows; i++) {
					AcademyMenu.promote(2); // the rows over Examine stay over this one, the left click first
				}
				return;
			}
		}
	}

	/** A component was drawn: the painter's turn, over the grid's items and the copies. */
	static void drawn(Component c, int x, int y) {
		if (c != painter || painter.hidden) {
			return;
		}
		screenX = x;
		screenY = y;
		drawnAt = AcademyOsrsUi.frame();
		int[] clip = new int[4];
		AcademyScrollbar.saveClip(clip);
		AcademyScrollbar.clip(clip, x, y, x + c.width, y + c.height);
		int top = y - ui.all[GRID].scrollY;
		for (int[] m : marks) {
			int mx = x + m[2], my = top + m[3];
			if (my > y + c.height || my < y - PITCH) {
				continue;
			}
			switch (m[0]) {
				case KEPT:
					AcademyBankSetup.kept(m[1], mx, my);
					break;
				case MISSING:
					AcademyBankSetup.missing(m[1], mx, my);
					break;
				case ARROW:
					AcademyBankSetup.arrow(mx + 31, my + 25);
					break;
				case DIAMOND:
					AcademyBankSetup.diamond(mx + 34, my + 1);
					break;
				default:
					AcademyBankSetup.centred("New", mx, my + 26, 36, 12, 0xffff00);
			}
		}
		if (Cs1ScriptRunner.isDragging && Cs1ScriptRunner.draggedComponent != null && Cs1ScriptRunner.draggedComponent.id == (BANK << 16 | GRID)) {
			int mx = Mouse.lastMouseX - x, my = Mouse.lastMouseY - top;
			for (Component d : ui.all[AcademyBankSetup.CELLS].createdComponents) {
				if (d != null && mx >= d.x && mx < d.x + d.width && my >= d.y && my < d.y + d.height) {
					AcademyBankSetup.outline(x + d.x - 2, top + d.y - 2, d.width + 4, d.height + 4, 0xffff00);
				}
			}
		}
		AcademyScrollbar.restoreClip(clip);
	}

	private AcademyBankPattern() {
	}
}
