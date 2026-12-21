package rt4;

/**
 * academy: 530's fairy ring interfaces, for RuneLite's Fairy Rings plugin. 734 is the dials (21 the teleport button, 22
 * its hidden twin); 735 the travel log beside it: in its list (13) a text for each of the 64 codes (14 to 77, in code
 * order, the world writing "&lt;br&gt;place" into each one that has a place), and script 959 (by 13's varp 816 hook) lays
 * those out as rows, each with a code label it makes (13's created children) at the row's top.
 */
public final class AcademyFairyRing {
	static final int RINGS = 734, LOG = 735, CONFIRM = 21, CONFIRM_TWIN = 22, TITLE = 11, LIST = 13, SCROLLBAR = 79;
	static final int FIRST_ENTRY = 14, CODES = 64;
	private static final String[] LEFT = {"A", "B", "C", "D"}, MIDDLE = {"I", "J", "K", "L"}, RIGHT = {"P", "Q", "R", "S"};
	/** The scrollbar script 959 ends with: the bar, the list, then the track, thumb and arrow sprites. */
	private static final int SCROLLBAR_SCRIPT = 31;
	private static final int[] SCROLLBAR_SPRITES = {792, 789, 790, 791, 773, 788};

	/** A travel log row: its code, its text (the place) and the two components drawn for it. */
	public static final class Row {
		public final String code;
		public final String description;
		final Component entry;
		final Component label;

		Row(String code, String description, Component entry, Component label) {
			this.code = code;
			this.description = description;
			this.entry = entry;
			this.label = label;
		}
	}

	/** The code of a log entry (735's child 14 is AIP, then in order to DLS). */
	static String code(int child) {
		int i = child - FIRST_ENTRY;
		return LEFT[i / 16] + MIDDLE[i / 4 % 4] + RIGHT[i % 4];
	}

	public static boolean ringsOpen() {
		return open(RINGS);
	}

	public static boolean logOpen() {
		return open(LOG) && list() != null;
	}

	private static boolean open(int id) {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == id) {
				return true;
			}
		}
		return false;
	}

	private static Component component(int group, int child) {
		Component[][] all = InterfaceList.components;
		if (all == null || group >= all.length || all[group] == null || child >= all[group].length) {
			return null;
		}
		return all[group][child];
	}

	private static Component list() {
		return component(LOG, LIST);
	}

	/** The dials' code: the three varbits 2341-2343 the world turns (0 to 3 each, in the order A D C B, I L K J, P S R Q). */
	public static String dialCode() {
		String[] left = {"A", "D", "C", "B"}, middle = {"I", "L", "K", "J"}, right = {"P", "S", "R", "Q"};
		return left[VarpDomain.getVarbit(2341) & 3] + middle[VarpDomain.getVarbit(2342) & 3] + right[VarpDomain.getVarbit(2343) & 3];
	}

	/** The teleport button's text (and its twin's), as RuneLite writes the destination on it. */
	public static void setConfirmText(String text) {
		JagString s = JagString.of(text);
		for (int child : new int[] {CONFIRM, CONFIRM_TWIN}) {
			Component c = component(RINGS, child);
			if (c != null && !s.strEquals(c.text)) {
				c.text = s;
				InterfaceList.redraw(c);
			}
		}
	}

	/** Where the travel log's title is on the canvas, for the search button beside it; null when the log is shut. */
	public static java.awt.Rectangle titleBounds() {
		return logOpen() ? AcademyRuneLite.rl.getComponentBounds(LOG << 16 | TITLE) : null;
	}

	/** What script 959 made last: changes each time it lays the list out (its first code label). */
	public static Object layoutKey() {
		Component list = list();
		return list == null || list.createdComponents == null || list.createdComponents.length == 0 ? null : list.createdComponents[0];
	}

	/** The rows as the script laid them out (top to bottom); empty when the log is shut. */
	public static java.util.List<Row> rows() {
		java.util.List<Row> rows = new java.util.ArrayList<>();
		Component list = list();
		if (list == null || !logOpen()) {
			return rows;
		}
		java.util.Map<Integer, Component> labels = new java.util.HashMap<>();
		if (list.createdComponents != null) {
			for (Component c : list.createdComponents) {
				if (c != null) {
					labels.put(c.baseY, c);
				}
			}
		}
		for (int child = FIRST_ENTRY; child < FIRST_ENTRY + CODES; child++) {
			Component c = component(LOG, child);
			String text = c == null || c.text == null ? "" : c.text.toString().replaceAll("<[^>]*>", " ").trim();
			if (!text.isEmpty()) {
				rows.add(new Row(code(child), text, c, labels.get(c.baseY)));
			}
		}
		rows.sort(java.util.Comparator.comparingInt(r -> r.entry.baseY));
		return rows;
	}

	/** The new tops of the rows: the shown ones stacked from 0, as the script stacks them; -1 for a hidden row. The last is the list's height. */
	static int[] stack(int[] heights, boolean[] shown) {
		int[] y = new int[heights.length + 1];
		int at = 0;
		for (int i = 0; i < heights.length; i++) {
			y[i] = shown[i] ? at : -1;
			if (shown[i]) {
				at += heights[i];
			}
		}
		y[heights.length] = at;
		return y;
	}

	/** Shows only the rows kept, stacked from the top, the list scrolled to the top and its scrollbar redrawn. */
	public static void filter(java.util.List<Row> rows, boolean[] keep) {
		Component list = list();
		if (list == null) {
			return;
		}
		int[] heights = new int[rows.size()];
		for (int i = 0; i < heights.length; i++) {
			heights[i] = rows.get(i).entry.baseHeight;
		}
		int[] y = stack(heights, keep);
		java.util.Set<Component> inRows = new java.util.HashSet<>();
		for (int i = 0; i < rows.size(); i++) {
			Row r = rows.get(i);
			inRows.add(r.entry);
			place(r.entry, y[i]);
			if (r.label != null) {
				place(r.label, y[i]);
			}
		}
		for (int child = FIRST_ENTRY; child < FIRST_ENTRY + CODES; child++) { // the unvisited (empty) ones the script spaced out
			Component c = component(LOG, child);
			if (c != null && !inRows.contains(c)) {
				place(c, -1);
			}
		}
		list.scrollMaxV = y[rows.size()];
		list.scrollY = 0;
		InterfaceList.redraw(list);
		InterfaceList.layoutComponent(list, false);
		HookRequest bar = new HookRequest();
		bar.source = list;
		bar.arguments = new Object[] {SCROLLBAR_SCRIPT, LOG << 16 | SCROLLBAR, LOG << 16 | LIST, SCROLLBAR_SPRITES[0], SCROLLBAR_SPRITES[1], SCROLLBAR_SPRITES[2], SCROLLBAR_SPRITES[3], SCROLLBAR_SPRITES[4], SCROLLBAR_SPRITES[5]};
		InterfaceList.lowPriorityRequests.addTail(bar);
	}

	private static void place(Component c, int y) {
		boolean hide = y < 0;
		if (c.hidden != hide) {
			c.hidden = hide;
			InterfaceList.redraw(c);
		}
		if (!hide && c.baseY != y) {
			c.baseY = y;
			InterfaceList.redraw(c);
			InterfaceList.update(c);
		}
	}

	/** Every entry shown again and the script run to lay the list out as it does (the filter gone). */
	public static void unfilter() {
		Component list = list();
		if (list == null || list.onVarpTransmit == null || !logOpen()) {
			return;
		}
		for (int child = FIRST_ENTRY; child < FIRST_ENTRY + CODES; child++) {
			Component c = component(LOG, child);
			if (c != null && c.hidden) {
				c.hidden = false;
				InterfaceList.redraw(c);
			}
		}
		HookRequest request = new HookRequest();
		request.source = list;
		request.arguments = list.onVarpTransmit;
		InterfaceList.lowPriorityRequests.addTail(request);
	}

	private AcademyFairyRing() {
	}

	/** The world's last fairy ring code (the server's content.travel.FairyRingLastDestination): 0 for none, else 1 + left + 4 * middle + 16 * right. */
	static final int LAST_VARP = 3434;
	static final String LAST_OP = "Last-destination";

	/** The code varp 3434 holds, or null for none. */
	static String lastCode(int value) {
		if (value <= 0) {
			return null;
		}
		int v = value - 1;
		return LEFT[v & 3] + MIDDLE[v >> 2 & 3] + RIGHT[v >> 4 & 3];
	}

	/** A loc option as the menu shows it: Last-destination with the code ("Last-destination (BKS)"), or null (hidden) before any. */
	public static JagString locOp(JagString op) {
		if (!LAST_OP.equalsIgnoreCase(op.toString())) {
			return op;
		}
		String code = lastCode(VarpDomain.varp[LAST_VARP]);
		return code == null ? null : JagString.of(LAST_OP + " (" + code + ")");
	}

	/** For a fairy ring's left click (menu entry top): its Last-destination entry, as OSRS's left click once a code is known; else -1. */
	public static int lastDestinationEntry(int top) {
		String target = AcademyMenu.name(String.valueOf(MiniMenu.opBases[top]));
		if (target.equals("portal nexus") || target.endsWith("jewellery box")) {
			return -1; // theirs is an option, the left click only where a swap makes it so
		}
		for (int i = top - 1; i >= 0; i--) {
			if (String.valueOf(MiniMenu.opBases[i]).equals(String.valueOf(MiniMenu.opBases[top])) && MiniMenu.ops[i] != null && MiniMenu.ops[i].toString().startsWith(LAST_OP + " (")) {
				return i;
			}
		}
		return -1;
	}
}
