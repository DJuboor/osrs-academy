package rt4;

/**
 * academy: sub-menus, as OSRS's. An entry whose op is "group>child" (a '>' outside any colour tag; the server's cache edits
 * name item options so, e.g. "Teleport>Rimmington") is folded, with the other children of that group on the same
 * target, into one "group" entry drawn with an arrow. Hovering that entry opens a second menu beside the first that
 * lists the children; a click on one does that entry's own action, so the world sees the op it always did. The menu
 * stays open while the mouse is over either menu.
 *
 * A child named "category>child" (e.g. "Teleport>Guilds>Warriors' Guild") is listed as "child" under a header row
 * "category", one per run of children in that category: the category's icon if [ICONS] has one, its name in OSRS's
 * orange and a rule under both, a gap above it; not clickable. The world still sees the child's own op. A sub-menu
 * too tall for the canvas is split into columns, never leaving a header at a column's foot.
 *
 * A group entry that is the left click (a swap made it the default, AcademyMenu) opens its sub-menu on its own at the
 * cursor ([alone]): no menu beside it, a child's click runs it, and moving away, a click elsewhere or Esc closes it.
 *
 * The menu is sorted again every frame, open or not (LoginManager), by its rows' actions: under 1000 above the rest. A
 * group row therefore keeps its children's side of 1000 ([LOW] when a plugin made them secondary, 2000 more: with Shift
 * held BetterShiftDrop does that to every row but Drop), and the client's own group row is [LOW], at the menu's foot.
 * Before, every group row was [ACTION]: the Shift menu was built as Remove, Ring of Life, Teleport ... and, a frame
 * after it opened, sorted to Teleport, Spellbook ... Swap left-click, Examine, Remove, and a sub-menu opened in that
 * first frame then showed another group's children in the box laid out for its own (a player's report
 * a player's report: the Max cape's teleport list "huge with a ton of extra space"). The open sub-menu also follows its
 * group's row should rows move under it ([track]).
 */
public final class AcademySubmenu {
	/** A group entry's action: below 1000 so the sort leaves it where its first child was; [LOW] for secondary children. */
	static final short ACTION = 63, LOW = ACTION + 2000;

	/** Whether menu entry i is a group's row. */
	static boolean group(int i) {
		return MiniMenu.actions[i] == ACTION || MiniMenu.actions[i] == LOW;
	}
	/** Room at a menu's right edge for the arrow. */
	static final int ARROW_ROOM = 14, ARROW_INSET = 7; // the arrow's right edge 7 px in from the menu's, clear of the border
	private static final int PAD = 3;

	/** A row's height, the menu's own (a finger's width on the phone). */
	private static int row() {
		return MiniMenu.row();
	}
	/** The least a sub-menu keeps between itself and the canvas's edges. */
	static final int MARGIN = 6;
	/** A header row's height (its rule at the foot), the gap above a header below another row, the text's inset. */
	static final int HEAD = 19, GAP = 6, INSET = 5, ICON_ROOM = 16;
	/** The rule under a header: OSRS's menu brown, a shade darker over a shade lighter. */
	private static final int RULE_DARK = 0x3a3326, RULE_LIGHT = 0x7a6e5b, HOVER = 0x6e6352;
	/** A category's header icon (sprites/sprites.json: academy/menu_*.png, OSRS's skill icons at 13 px). */
	static final java.util.Map<String, Integer> ICONS = new java.util.HashMap<>();
	static {
		ICONS.put("Home & POH", 39002); // Construction
		ICONS.put("Guilds", 39003); // crossed swords
		ICONS.put("Skilling areas", 39004); // the stats icon
		ICONS.put("Misc", 39005); // Magic's wizard hat
	}
	private static final JagString ARROW = JagString.of("<gt>");
	/** A header row's colour: OSRS's menu-title orange. */
	static final int HEADER = 0xff981f;

	/** A folded entry, as MiniMenu holds it. */
	static final class Entry {
		/** label: what its row shows (the op, or the op and its target for a row of More options). */
		final JagString op, base, label;
		final short action;
		final int cursor, arg1, arg2;
		final long key;
		/** A category's header row: drawn, never run. */
		final boolean header;

		Entry(int i, JagString op) {
			this(i, op, op);
		}

		Entry(int i, JagString op, JagString label) {
			header = false;
			this.op = op;
			this.label = label;
			base = MiniMenu.opBases[i];
			action = MiniMenu.actions[i];
			cursor = MiniMenu.cursors[i];
			arg1 = MiniMenu.intArgs1[i];
			arg2 = MiniMenu.intArgs2[i];
			key = MiniMenu.keys[i];
		}

		Entry(JagString category) {
			header = true;
			op = label = category;
			base = null;
			action = -1;
			cursor = -1;
			arg1 = arg2 = 0;
			key = 0L;
		}

		/** A child of the client's own: no menu row behind it (AcademyMenu's Swap left-click). */
		Entry(JagString op, JagString base, short action, long key) {
			header = false;
			this.op = label = op;
			this.base = base;
			this.action = action;
			cursor = -1;
			arg1 = arg2 = 0;
			this.key = key;
		}
	}

	/** Each group's children, top first; a group entry's intArgs1 indexes this. Kept while the menu is open. */
	static final java.util.List<java.util.List<Entry>> groups = new java.util.ArrayList<>();
	/** The group entry whose sub-menu is open, or -1; the sub-menu's rectangle. */
	static int open = -1, x, y, width, height;
	/** The open sub-menu's column width; each child's column and its top below the sub-menu's top (layout). */
	static int columnWidth;
	static int[] columns = new int[0], tops = new int[0];
	/** True while a sub-menu is open on its own, from a left click on its group entry: the menu's rectangle is its. */
	static boolean alone;
	/** The open sub-menu's group (its index in [groups]): the row to follow if the menu's rows move. */
	static int openGroup = -1;
	/** The rectangle drawn last frame, to redraw under once it is gone (width 0: none). */
	private static int drawnX, drawnY, drawnW, drawnH;

	/** Folds every "group>child" entry into its group's entry (AcademyMenu.apply, after the sort). */
	public static void fold() {
		if (!Cs1ScriptRunner.isMenuOpen) {
			groups.clear();
			open = -1;
		}
		for (int i = MiniMenu.size - 1; i >= 0; i--) { // from the top of the menu, so children keep their order
			String op = String.valueOf(MiniMenu.ops[i]);
			int sep = separator(op);
			if (sep < 0 || MiniMenu.actions[i] == AcademyMenu.ACTION) {
				// the client's own rows are never folded: folded while the menu was open (this runs every frame), the
				// Swap rows of a cape's sub-menu shrank under a menu sized for them and their choice lost its group
				continue;
			}
			String group = op.substring(0, sep), rest = op.substring(sep + 1);
			int cat = separator(rest);
			String category = cat < 0 ? null : rest.substring(0, cat);
			Entry child = new Entry(i, JagString.of(cat < 0 ? rest : rest.substring(cat + 1)));
			int parent = parent(group, String.valueOf(MiniMenu.opBases[i]), i);
			if (parent >= 0) {
				add(groups.get(MiniMenu.intArgs1[parent]), child, category);
				AcademyMenu.remove(i);
			} else {
				java.util.List<Entry> children = new java.util.ArrayList<>();
				add(children, child, category);
				groups.add(children);
				MiniMenu.ops[i] = JagString.of(group);
				MiniMenu.actions[i] = MiniMenu.actions[i] >= 2000 ? LOW : ACTION; // sorted with its children's kind
				MiniMenu.cursors[i] = -1;
				MiniMenu.intArgs1[i] = groups.size() - 1;
				MiniMenu.intArgs2[i] = 0;
				MiniMenu.keys[i] = 0L;
			}
		}
	}

	/** The row of a menu too tall for the canvas that holds its lowest rows. */
	static final String MORE = "More options";

	/**
	 * A menu taller than the canvas (a Daemonheim floor's pile of items, past the foot of the phone's
	 * 503 pixels) keeps its top rows, and its lowest rows go under one [MORE] row where the first of them was, its
	 * sub-menu in columns ([layout]), each child its op and target, so every row is reached and the menu fits. Cancel
	 * and group rows stay (a sub-menu holds no sub-menu). As the menu opens (AcademyMenu.arrange), last.
	 */
	public static void overflow(int canvasHeight) {
		int fit = (canvasHeight - (InterfaceList.useStyledMenu ? 26 : 22)) / row();
		if (Cs1ScriptRunner.isMenuOpen || MiniMenu.size <= fit || fit < 3) {
			return;
		}
		java.util.List<Entry> moved = new java.util.ArrayList<>();
		int at = -1;
		for (int i = 0; i < MiniMenu.size && MiniMenu.size + 1 > fit; ) {
			if (group(i) || LocalizedText.CANCEL.equalsIgnoreCase(MiniMenu.ops[i])) {
				i++;
				continue;
			}
			moved.add(0, new Entry(i, MiniMenu.ops[i], MiniMenu.getOp(i))); // the menu's order: the lowest row last
			at = at < 0 ? i : at;
			AcademyMenu.remove(i);
		}
		if (moved.isEmpty()) {
			return;
		}
		groups.add(moved);
		for (int j = MiniMenu.size; j > at; j--) {
			MiniMenu.ops[j] = MiniMenu.ops[j - 1];
			MiniMenu.opBases[j] = MiniMenu.opBases[j - 1];
			MiniMenu.actions[j] = MiniMenu.actions[j - 1];
			MiniMenu.cursors[j] = MiniMenu.cursors[j - 1];
			MiniMenu.intArgs1[j] = MiniMenu.intArgs1[j - 1];
			MiniMenu.intArgs2[j] = MiniMenu.intArgs2[j - 1];
			MiniMenu.keys[j] = MiniMenu.keys[j - 1];
		}
		MiniMenu.size++;
		MiniMenu.ops[at] = JagString.of(MORE);
		MiniMenu.opBases[at] = JagString.EMPTY;
		MiniMenu.actions[at] = LOW; // with the menu's foot in the sort
		MiniMenu.cursors[at] = -1;
		MiniMenu.intArgs1[at] = groups.size() - 1;
		MiniMenu.intArgs2[at] = 0;
		MiniMenu.keys[at] = 0L;
	}

	/** The full ops ("group>child", "group>category>child") of group entry i's children, top first. */
	static java.util.List<String> childOps(int i) {
		java.util.List<String> out = new java.util.ArrayList<>();
		int g = MiniMenu.intArgs1[i];
		if (g < 0 || g >= groups.size()) {
			return out;
		}
		String group = MiniMenu.ops[i].toString(), category = null;
		for (Entry e : groups.get(g)) {
			if (e.header) {
				category = e.op.toString();
			} else {
				out.add(group + ">" + (category == null ? "" : category + ">") + e.op);
			}
		}
		return out;
	}

	/**
	 * A left-click swap to a child (AcademyMenu.swapLeftClick): the child of [base]'s group whose full op is [full] gets an
	 * entry of its own on top of the menu, its own action, so one click runs it; the group stays below with it inside.
	 */
	static void unfold(String full, JagString base) {
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			if (!group(i) || !String.valueOf(MiniMenu.opBases[i]).equals(String.valueOf(base))) {
				continue;
			}
			java.util.List<String> ops = childOps(i);
			for (int c = 0, k = 0; c < groups.get(MiniMenu.intArgs1[i]).size(); c++) {
				Entry e = groups.get(MiniMenu.intArgs1[i]).get(c);
				if (e.header) {
					continue;
				}
				if (ops.get(k++).equalsIgnoreCase(full) && MiniMenu.size < MiniMenu.ops.length) {
					int top = MiniMenu.size++;
					MiniMenu.ops[top] = e.op;
					MiniMenu.opBases[top] = e.base;
					MiniMenu.actions[top] = e.action;
					MiniMenu.cursors[top] = e.cursor;
					MiniMenu.intArgs1[top] = e.arg1;
					MiniMenu.intArgs2[top] = e.arg2;
					MiniMenu.keys[top] = e.key;
					return;
				}
			}
		}
	}

	/**
	 * A group entry of the client's own at the menu's foot (AcademyMenu's Swap left-click): op on base's row, its children
	 * labels ("category>child" lists the child under a header), the k-th run as [action] with key first + k + 1.
	 */
	static void addGroup(String op, JagString base, short action, java.util.List<String> labels, int first) {
		if (MiniMenu.size >= MiniMenu.ops.length) {
			return;
		}
		java.util.List<Entry> children = new java.util.ArrayList<>();
		for (int k = 0; k < labels.size(); k++) {
			String label = labels.get(k);
			int sep = separator(label);
			add(children, new Entry(JagString.of(sep < 0 ? label : label.substring(sep + 1)), base, action, first + k + 1), sep < 0 ? null : label.substring(0, sep));
		}
		groups.add(children);
		AcademyMenu.insertAtBottom(op, base);
		MiniMenu.actions[0] = LOW; // stays at the foot: ACTION there rose above Examine a frame after the menu opened
		MiniMenu.intArgs1[0] = groups.size() - 1;
	}

	/** Adds child to a group's children, under a header for its category if the last header isn't it. */
	private static void add(java.util.List<Entry> children, Entry child, String category) {
		String last = null;
		for (int j = children.size() - 1; j >= 0 && last == null; j--) {
			if (children.get(j).header) {
				last = children.get(j).op.toString();
			}
		}
		if (category != null && !category.equals(last)) {
			children.add(new Entry(JagString.of(category)));
		}
		children.add(child);
	}

	/**
	 * Lays children out in columns no taller than canvasHeight: fills [columns] and [tops] and returns the columns'
	 * count and the tallest one's height, PAD above and below included. A header goes to the next column with the row
	 * under it if the two don't fit.
	 */
	static int[] layout(java.util.List<Entry> children, int canvasHeight) {
		int n = children.size(), room = canvasHeight - PAD * 2, col = 0, top = 0, tallest = 0;
		columns = new int[n];
		tops = new int[n];
		for (int j = 0; j < n; j++) {
			Entry e = children.get(j);
			int h = e.header ? (top > 0 ? GAP : 0) + HEAD + (j + 1 < n ? row() : 0) : row();
			if (top > 0 && top + h > room) {
				col++;
				top = 0;
			}
			if (e.header && top > 0) {
				top += GAP;
			}
			columns[j] = col;
			tops[j] = PAD + top;
			top += e.header ? HEAD : row();
			tallest = Math.max(tallest, top);
		}
		return new int[]{col + 1, tallest + PAD * 2};
	}

	/**
	 * Where op's group ends: its first '>' that closes no tag, with text either side; -1 if it has none. An arrow is no
	 * group's end: the egg launcher's buttons are "Poison egg -> Healer" in the game's own cache, and folded, a left click
	 * opened a sub-menu of one and fired nothing.
	 */
	static int separator(String op) {
		boolean tag = false;
		for (int i = 0; i < op.length(); i++) {
			char c = op.charAt(i);
			if (c == '<') {
				tag = true;
			} else if (c == '>' && (tag || i == 0 || op.charAt(i - 1) != '-')) {
				if (!tag) {
					return i > 0 && i < op.length() - 1 ? i : -1;
				}
				tag = false;
			}
		}
		return -1;
	}

	/** The group entry above entry i with this group and target, or -1. */
	private static int parent(String group, String base, int i) {
		for (int j = i + 1; j < MiniMenu.size; j++) {
			if (group(j) && MiniMenu.ops[j].toString().equals(group) && String.valueOf(MiniMenu.opBases[j]).equals(base)) {
				return j;
			}
		}
		return -1;
	}

	/** The menu's extra width for the arrow, if it has a group entry. */
	public static int arrowRoom() {
		for (int i = 0; i < MiniMenu.size; i++) {
			if (group(i)) {
				return ARROW_ROOM;
			}
		}
		return 0;
	}

	/**
	 * A group entry does nothing itself: true if entry i is one (MiniMenu.doAction). Run with the menu closed, it was the
	 * left click, and its sub-menu opens on its own at the cursor.
	 */
	public static boolean doAction(int i) {
		if (!group(i)) {
			return false;
		}
		if (!Cs1ScriptRunner.isMenuOpen) {
			openAlone(i, ScriptRunner.interfaceMouseX, ScriptRunner.interfaceMouseY);
		}
		return true;
	}

	/** Opens group entry i's sub-menu on its own, centred on (mx, my) across and its top there, inside the canvas. */
	static void openAlone(int i, int mx, int my) {
		open = -1;
		open(i);
		x = inside(mx - width / 2, width, GameShell.canvasWidth);
		y = inside(my, height, GameShell.canvasHeight);
		InterfaceList.menuX = x; // the menu is the sub-menu: moving away closes it (Protocol.processDefaultAction)
		InterfaceList.menuY = y;
		InterfaceList.menuWidth = width;
		InterfaceList.menuHeight = height;
		alone = true;
		Cs1ScriptRunner.isMenuOpen = true;
	}

	/** Esc (AcademyChat): closes an open menu; true if one was. */
	public static boolean escape() {
		if (!Cs1ScriptRunner.isMenuOpen) {
			return false;
		}
		Cs1ScriptRunner.isMenuOpen = false;
		InterfaceList.redrawScreen(InterfaceList.menuX, InterfaceList.menuWidth, InterfaceList.menuY, InterfaceList.menuHeight);
		return true;
	}

	/**
	 * Each frame, before the sub-menu is used: [open] is the row of the open sub-menu's group wherever that row is now,
	 * or -1 once the menu is closed or the row is gone (an interface opening took entries out from under it).
	 */
	static void track() {
		if (open < 0) {
			return;
		}
		if (!Cs1ScriptRunner.isMenuOpen) {
			open = -1;
			return;
		}
		if (open < MiniMenu.size && group(open) && MiniMenu.intArgs1[open] == openGroup) {
			return;
		}
		open = -1;
		for (int i = 0; i < MiniMenu.size; i++) {
			if (group(i) && MiniMenu.intArgs1[i] == openGroup) {
				open = i;
			}
		}
	}

	/** The baseline of the open menu's entry i, as MiniMenu.drawA and drawB place it. */
	private static int baseline(int i) {
		return (MiniMenu.size - i - 1) * row() + InterfaceList.menuY + (InterfaceList.useStyledMenu ? 35 : 31) + MiniMenu.pad();
	}

	/** The open menu's entry under (mx, my), or -1. */
	private static int entryAt(int mx, int my) {
		if (mx <= InterfaceList.menuX || mx >= InterfaceList.menuX + InterfaceList.menuWidth) {
			return -1;
		}
		for (int i = 0; i < MiniMenu.size; i++) {
			int b = baseline(i);
			if (my > b - 13 - MiniMenu.pad() && my < b + 3 + MiniMenu.pad()) {
				return i;
			}
		}
		return -1;
	}

	/** True if (mx, my) is within margin of the open sub-menu. */
	public static boolean near(int mx, int my, int margin) {
		return open >= 0 && mx >= x - margin && mx <= x + width + margin && my >= y - margin && my <= y + height + margin;
	}

	/** The open sub-menu's clickable child under (mx, my), or -1 (a header is not one). */
	static int childAt(int mx, int my) {
		if (!near(mx, my, 0) || columnWidth <= 0) {
			return -1;
		}
		java.util.List<Entry> children = children();
		int col = Math.min((mx - x) / columnWidth, width / columnWidth - 1);
		for (int j = 0; j < children.size() && j < tops.length; j++) {
			Entry e = children.get(j);
			if (columns[j] == col && !e.header && my >= y + tops[j] && my < y + tops[j] + row()) {
				return j;
			}
		}
		return -1;
	}

	private static java.util.List<Entry> children() {
		return groups.get(MiniMenu.intArgs1[open]);
	}

	/** Opens group entry i's sub-menu beside the menu, its first child level with the entry. */
	static void open(int i) {
		if (open == i) {
			return;
		}
		open = i;
		openGroup = MiniMenu.intArgs1[i];
		java.util.List<Entry> children = children();
		int w = 0;
		for (Entry e : children) {
			w = Math.max(w, Fonts.b12Full.getStringWidth(e.label) + (e.header && ICONS.containsKey(e.op.toString()) ? ICON_ROOM : 0));
		}
		columnWidth = w + INSET * 2;
		int[] size = layout(children, GameShell.canvasHeight - MARGIN * 2);
		width = columnWidth * size[0];
		height = size[1];
		x = InterfaceList.menuX + InterfaceList.menuWidth;
		if (x + width > GameShell.canvasWidth - MARGIN) {
			x = InterfaceList.menuX - width;
		}
		x = inside(x, width, GameShell.canvasWidth);
		y = inside(baseline(i) - 13 - MiniMenu.pad() - PAD, height, GameShell.canvasHeight);
	}

	/**
	 * Where a sub-menu of the given size that would start at [at] starts so it stays MARGIN inside a canvas of the given
	 * size: one that would run past the far edge moves back until its far side is MARGIN short of it (up, below), as
	 * OSRS's do; one bigger than the room starts at MARGIN.
	 */
	static int inside(int at, int size, int canvas) {
		return Math.max(MARGIN, Math.min(at, canvas - MARGIN - size));
	}

	/** Follows the mouse: a group entry opens its sub-menu, another entry closes it. */
	private static void hover(int mx, int my) {
		if (near(mx, my, 0)) {
			return;
		}
		int i = entryAt(mx, my);
		if (i >= 0 && group(i)) {
			open(i);
		} else if (i >= 0) {
			open = -1;
		}
	}

	/**
	 * A left click while the menu is open (Protocol.processDefaultAction): on a child, its entry's action, and the menu
	 * closes; on a group entry, its sub-menu opens and the menu stays. False if the click was elsewhere.
	 */
	public static boolean click(int mx, int my) {
		if (near(mx, my, 0)) {
			int child = childAt(mx, my);
			if (child >= 0) {
				run(children().get(child));
				Cs1ScriptRunner.isMenuOpen = false;
				InterfaceList.redrawScreen(InterfaceList.menuX, InterfaceList.menuWidth, InterfaceList.menuY, InterfaceList.menuHeight);
			}
			return true; // a click on the sub-menu's border does nothing
		}
		if (alone) { // elsewhere: closes it, never running an entry of the menu it stands in for
			escape();
			return true;
		}
		int i = entryAt(mx, my);
		if (i < 0 || !group(i)) {
			return false;
		}
		open(i);
		return true;
	}

	/** Does a folded entry's action: it goes in the slot past the menu's last for the duration of the call. */
	private static void run(Entry e) {
		int i = MiniMenu.size;
		if (i >= MiniMenu.ops.length) {
			return;
		}
		MiniMenu.ops[i] = e.op;
		MiniMenu.opBases[i] = e.base;
		MiniMenu.actions[i] = e.action;
		MiniMenu.cursors[i] = e.cursor;
		MiniMenu.intArgs1[i] = e.arg1;
		MiniMenu.intArgs2[i] = e.arg2;
		MiniMenu.keys[i] = e.key;
		MiniMenu.doAction(i);
	}

	/** Every frame, after the menu is drawn: the group entries' arrows and the open sub-menu; redraws under a closed one. */
	public static void draw() {
		track();
		if (!Cs1ScriptRunner.isMenuOpen || open < 0) {
			alone = false;
		}
		if (open < 0 && drawnW > 0) {
			InterfaceList.redrawScreen(drawnX, drawnW, drawnY, drawnH);
			drawnW = 0;
		}
		if (!Cs1ScriptRunner.isMenuOpen || groups.isEmpty()) {
			return;
		}
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		int before = open, beforeX = x, beforeY = y, beforeW = width, beforeH = height;
		if (!alone) {
			hover(mx, my);
		}
		if (before >= 0 && open != before) {
			InterfaceList.redrawScreen(beforeX, beforeW, beforeY, beforeH);
		}
		boolean styled = InterfaceList.useStyledMenu;
		int text = styled ? LoginManager.menuTextColor : 0xffffff, lit = styled ? LoginManager.menuHighlightTextColor : 0xffff00;
		int over = entryAt(mx, my);
		for (int i = 0; i < MiniMenu.size && !alone; i++) {
			if (!group(i)) {
				continue;
			}
			int b = baseline(i);
			if (i == open && over != i) { // the group stays lit while the mouse is in its sub-menu
				if (styled) {
					fillAlpha(InterfaceList.menuX, b - 13 - MiniMenu.pad(), InterfaceList.menuWidth, row() + 1, LoginManager.menuHighlightColor, 256 - LoginManager.menuHighlightTransparency);
				}
				Fonts.b12Full.renderLeft(MiniMenu.getOp(i), InterfaceList.menuX + 3, b, lit, 0);
			}
			Fonts.b12Full.renderRight(ARROW, InterfaceList.menuX + InterfaceList.menuWidth - ARROW_INSET, b, i == open || i == over ? lit : text, 0);
		}
		if (open < 0) {
			return;
		}
		if (styled) {
			fillAlpha(x, y, width, height, LoginManager.menuFillColor, 256 - LoginManager.menuFillTransparency);
		} else if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y, width, height, 6116423);
			GlRaster.drawRect(x + 1, y + 1, width - 2, height - 2, 0);
		} else {
			SoftwareRaster.fillRect(x, y, width, height, 6116423);
			SoftwareRaster.drawRect(x + 1, y + 1, width - 2, height - 2, 0);
		}
		java.util.List<Entry> children = children();
		int hit = childAt(mx, my);
		for (int j = 1; j < width / columnWidth; j++) { // a line between columns
			fill(x + j * columnWidth, y + 3, 1, height - 6, 0);
		}
		for (int j = 0; j < children.size() && j < tops.length; j++) {
			int left = x + columns[j] * columnWidth, top = y + tops[j];
			Entry e = children.get(j);
			if (e.header) {
				Integer id = ICONS.get(e.op.toString());
				Sprite icon = id == null ? null : icon(id);
				if (icon != null) {
					icon.render(left + INSET, top + 1);
				}
				Fonts.b12Full.renderLeft(e.op, left + INSET + (id == null ? 0 : ICON_ROOM), top + 12, HEADER, 0);
				fill(left + 3, top + 16, columnWidth - 6, 1, RULE_DARK);
				fill(left + 3, top + 17, columnWidth - 6, 1, RULE_LIGHT);
				continue;
			}
			if (j == hit) {
				if (styled) {
					fillAlpha(left, top, columnWidth, row(), LoginManager.menuHighlightColor, 256 - LoginManager.menuHighlightTransparency);
				} else {
					fill(left + 2, top, columnWidth - 4, row(), HOVER);
				}
			}
			Fonts.b12Full.renderLeft(e.label, left + INSET, top + 13 + MiniMenu.pad(), j == hit ? lit : text, 0);
		}
		InterfaceList.forceRedrawScreen(x, y, height, width);
		drawnX = x;
		drawnY = y;
		drawnW = width;
		drawnH = height;
	}

	private static void fill(int x, int y, int w, int h, int color) {
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y, w, h, color);
		} else {
			SoftwareRaster.fillRect(x, y, w, h, color);
		}
	}

	/** Sprite id from sprites/, kept in the interfaces' sprite cache as they are; null if it isn't there. */
	private static Sprite icon(int id) {
		Sprite s = (Sprite) Component.sprites.get(id);
		if (s == null) {
			SoftwareSprite soft = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, id);
			if (soft == null) {
				return null;
			}
			s = GlRenderer.enabled ? new GlSprite(soft) : soft;
			Component.sprites.put(s, id);
		}
		return s;
	}

	private static void fillAlpha(int x, int y, int w, int h, int color, int alpha) {
		if (GlRenderer.enabled) {
			GlRaster.fillRectAlpha(x, y, w, h, color, alpha);
		} else {
			SoftwareRaster.fillRectAlpha(x, y, w, h, color, alpha);
		}
	}

	/** For the test driver: [group entry, child] of the first child whose text contains want (lower case), or null. */
	static int[] find(String want) {
		for (int i = MiniMenu.size - 1; i >= 0; i--) {
			if (!group(i)) {
				continue;
			}
			java.util.List<Entry> children = groups.get(MiniMenu.intArgs1[i]);
			for (int j = 0; j < children.size(); j++) {
				if (!children.get(j).header && children.get(j).label.toString().replaceAll("<[^>]*>", "").toLowerCase().contains(want)) {
					return new int[]{i, j};
				}
			}
		}
		return null;
	}

	/** For the test driver: the open sub-menu's child j, as a point to click, or null if none is open. */
	static int[] point(int j) {
		return open < 0 || j >= tops.length ? null : new int[]{x + columns[j] * columnWidth + 10, y + tops[j] + 8};
	}

	/** For the test driver's menu listing: a group entry's children, or "". */
	static String describe(int i) {
		if (!group(i) || MiniMenu.intArgs1[i] >= groups.size()) {
			return "";
		}
		StringBuilder b = new StringBuilder(" >");
		for (Entry e : groups.get(MiniMenu.intArgs1[i])) {
			b.append(' ').append(e.header ? "#" : "").append(e.label).append(';');
		}
		return b.toString();
	}

	private AcademySubmenu() {
	}
}
