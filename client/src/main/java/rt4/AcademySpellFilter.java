package rt4;

/**
 * academy: OSRS's spell filters on 530's magic tab (192 standard, 193 Ancient, 430 Lunar). A "Filters" button at the
 * book's bottom, left of 530's three sort buttons, opens OSRS's "Spell Filters" panel over the book: six rows with
 * OSRS's tick and cross, "Show Combat spells", "Show Teleport spells", "Show Utility spells", and the spells you lack
 * the Magic level, the runes or the requirements to cast. The book shows only the spells the filters keep, spread evenly
 * over the book in its order, as OSRS's does. Choices are kept in academy-settings.json; nothing reaches the world.
 *
 * A spell is what 530's spell script (6) is told on load: its two sprites, level, name and runes (up to four item
 * ids, staffs among them). Its type is read from what it targets: players or NPCs make it combat (Teleother to a
 * place aside, a teleport as OSRS files it), no target and a place in its name a teleport, the rest utility. 530's
 * script shows the castable sprite when the level and runes are there; a spell that isn't castable with the level met
 * and its staff worn lacks runes.
 *
 * 530's spell tooltip is drawn as script-made children of one of the book's own layers, ahead of the button (added
 * after them), so the button hides while a tooltip covers it.
 */
public final class AcademySpellFilter {
	static final int[] BOOKS = {192, 193, 430};
	static final int COMBAT = 0, TELEPORT = 1, UTILITY = 2, LEVEL = 3, RUNES = 4, REQUIREMENTS = 5;
	static final String[] ROWS = {"Show <col=ffffff>Combat</col> spells", "Show <col=ffffff>Teleport</col> spells", "Show <col=ffffff>Utility</col> spells",
		"Show spells you lack the Magic level to cast", "Show spells you lack the runes to cast", "Show spells you lack the requirements to cast"};
	/** What each row shows; all on (nothing hidden) until changed. */
	static final boolean[] show = {true, true, true, true, true, true};
	static boolean panelOpen;

	private static final int MAGIC = 6, EQUIPMENT = 94, SCRIPT = 6;
	/** Staffs a spell needs worn (Iban's, the god staffs, the slayer staff): its "runes" that aren't used up. */
	private static final java.util.Set<Integer> STAFFS = new java.util.HashSet<>(java.util.Arrays.asList(1409, 2415, 2416, 2417, 8841, 8843, 4170));
	// the button (OSRS's 218:209, 80 x 17) and the panel (218:203, 180 x 203). 530's three sort buttons (20 x 20, the
	// leftmost 43 px in from the right, all 5 up from the bottom) take the bottom right in all three books, so the
	// button sits 4 px left of them, bottom aligned, clear of the standard book's last spell (13,228, 24 wide)
	static final int BOOK_W = 190, BOOK_H = 261, BUTTON_W = 80, BUTTON_H = 17, PANEL_W = 180, PANEL_H = 203, PANEL_X = 5, PANEL_Y = 18;
	static final int BUTTON_X = BOOK_W - 43 - 20 - 4 - BUTTON_W, BUTTON_Y = BOOK_H - 5 - BUTTON_H;
	static final int TITLE_H = 28, ROW_H = 25, BOX = 16;
	private static final int FACE_BUTTON = 29040, FACE_PANEL = 29041;
	private static final int TICK = 1217, CROSS = 1216, PANEL_BACK = 897;
	private static final int[] FRAME = {1141, 1142, 1143, 1144, 1145, 1146, 1147, 1148, 1149}; // OSRS's thin frame: TL T TR L (fill) R BL B BR
	static final int ORANGE = 0xff981f, WHITE = 0xffffff;
	// the components added to each book, from its old length: button face and label, panel face, title, then per row a box and its text
	static final int BUTTON = 0, BUTTON_LABEL = 1, PANEL = 2, TITLE = 3, FIRST_BOX = 4, FIRST_TEXT = FIRST_BOX + 6, ADDED = FIRST_TEXT + 6;

	/** A spell as the book's script is told it. */
	static final class Spell {
		final int index, inactiveSprite, activeSprite, level, targets;
		final String name;
		final boolean lunar;
		final int[] items = new int[4];

		Spell(int index, Object[] args, int targets, boolean lunar) {
			this.index = index;
			this.lunar = lunar;
			this.activeSprite = (Integer) args[3]; // the castable look, the cache's own
			this.inactiveSprite = (Integer) args[4];
			this.level = (Integer) args[5];
			this.name = String.valueOf(args[6]);
			for (int i = 0; i < 4; i++) {
				items[i] = (Integer) args[8 + 2 * i];
			}
			this.targets = targets;
		}

		int type() {
			return AcademySpellFilter.type(name, targets, lunar);
		}
	}

	private static final java.util.Map<Integer, Spell[]> spells = new java.util.HashMap<>();
	private static final java.util.Map<Integer, Integer> firstAdded = new java.util.HashMap<>();
	/** Each spell's place as 530 last put it (natural) and as the filter last put it, by component. */
	private static final java.util.Map<Component, int[]> natural = new java.util.HashMap<>(), placed = new java.util.HashMap<>();

	/**
	 * Combat, teleport or utility, from the spell's target mask (1 ground items, 2 NPCs, 8 players) and name. Lunar spells cast on
	 * players (Cure Other, Stat Spy, Heal Other...) are utility, as OSRS files them; its Vengeances are combat.
	 */
	static int type(String name, int targets, boolean lunar) {
		String n = name.toLowerCase();
		if (n.startsWith("teleother") || (targets & 0xA) == 0 && (n.contains("teleport") || n.startsWith("tele ") || n.equals("bounty locate"))) {
			return TELEPORT;
		}
		if (lunar) {
			return n.startsWith("vengeance") ? COMBAT : UTILITY;
		}
		return (targets & 0xA) != 0 && (targets & 1) == 0 ? COMBAT : UTILITY; // Telekinetic Grab's 3 is ground items (1) too
	}

	/**
	 * Whether the filters keep a spell: its type's row on, and each lack it has allowed. [magic] the Magic level,
	 * [castable] 530's verdict (level and runes), [staffWorn] its staff worn or none needed.
	 */
	static boolean kept(boolean[] show, int type, int level, int magic, boolean castable, boolean staffWorn) {
		if (!show[type]) {
			return false;
		}
		boolean lacksLevel = level > magic, lacksRequirements = !staffWorn, lacksRunes = !castable && !lacksLevel && !lacksRequirements;
		return (show[LEVEL] || !lacksLevel) && (show[REQUIREMENTS] || !lacksRequirements) && (show[RUNES] || !lacksRunes);
	}

	/**
	 * The new places of the spells, each [x, y], or null for a hidden spell; [slots] are the book's places and [keep]
	 * which spells stay, both in the book's order. With nothing hidden the book is 530's. Otherwise, as OSRS's, the kept
	 * spells spread evenly, in order, over the book's area (the places' bounds, down to [bottom]): as many columns as
	 * keep the grid's cells about as square as the area, each spell ([w] x [h]) centred in its cell.
	 */
	static int[][] spread(int[][] slots, boolean[] keep, int w, int h, int bottom) {
		int n = 0;
		int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, x1 = 0, y1 = 0;
		for (int i = 0; i < keep.length; i++) {
			n += keep[i] ? 1 : 0;
			x0 = Math.min(x0, slots[i][0]);
			y0 = Math.min(y0, slots[i][1]);
			x1 = Math.max(x1, slots[i][0] + w);
			y1 = Math.max(y1, slots[i][1] + h);
		}
		int[][] out = new int[keep.length][];
		if (n == keep.length) {
			return slots.clone();
		}
		y1 = Math.min(y1, bottom);
		int width = x1 - x0, height = y1 - y0;
		int columns = Math.max(1, Math.min(n, (int) Math.round(Math.sqrt(n * (double) width / height))));
		int rows = Math.max(1, (n + columns - 1) / columns);
		int next = 0;
		for (int i = 0; i < keep.length; i++) {
			if (keep[i]) {
				int column = next % columns, row = next / columns;
				out[i] = new int[] {x0 + column * width / columns + (width / columns - w) / 2, y0 + row * height / rows + (height / rows - h) / 2};
				next++;
			}
		}
		return out;
	}

	/** The book's order: top to bottom, then left to right. */
	static int compare(int[] a, int[] b) {
		return a[1] != b[1] ? Integer.compare(a[1], b[1]) : Integer.compare(a[0], b[0]);
	}

	public static void loaded(int id) {
		if (id != BOOKS[0] && id != BOOKS[1] && id != BOOKS[2]) {
			return;
		}
		Component[] old = InterfaceList.components[id];
		if (old == null) {
			return;
		}
		java.util.List<Spell> found = new java.util.ArrayList<>();
		for (int i = 0; i < old.length; i++) {
			Component c = old[i];
			if (c != null && c.onLoad != null && c.onLoad.length >= 16 && Integer.valueOf(SCRIPT).equals(c.onLoad[0])) {
				found.add(new Spell(i, c.onLoad, c.properties.getTargetMask(), id == BOOKS[2]));
			}
		}
		spells.put(id, found.toArray(new Spell[0]));
		int base = old.length;
		firstAdded.put(id, base);
		Component[] all = java.util.Arrays.copyOf(old, base + ADDED);
		Component button = part(id, all, base + BUTTON, 5, BUTTON_X, BUTTON_Y, BUTTON_W, BUTTON_H);
		button.spriteId = FACE_BUTTON;
		button.buttonType = 1;
		button.option = JagString.of("Filters");
		text(part(id, all, base + BUTTON_LABEL, 4, BUTTON_X, BUTTON_Y, BUTTON_W, BUTTON_H), "Filters", Sprites.p11FullId);
		part(id, all, base + PANEL, 5, PANEL_X, PANEL_Y, PANEL_W, PANEL_H).spriteId = FACE_PANEL;
		text(part(id, all, base + TITLE, 4, PANEL_X, PANEL_Y, PANEL_W, TITLE_H), "Spell Filters", Sprites.b12FullId);
		for (int r = 0; r < ROWS.length; r++) {
			int y = PANEL_Y + TITLE_H + r * ROW_H;
			part(id, all, base + FIRST_BOX + r, 5, PANEL_X + 8, y + (ROW_H - BOX) / 2, BOX, BOX);
			Component row = text(part(id, all, base + FIRST_TEXT + r, 4, PANEL_X + 8 + BOX + 6, y, PANEL_W - 16 - BOX - 6, ROW_H), ROWS[r], Sprites.p11FullId);
			row.halign = 0;
			row.overColor = WHITE;
			row.buttonType = 1;
			row.option = JagString.of("Change");
		}
		InterfaceList.components[id] = all;
		makeFaces();
	}

	private static Component part(int iface, Component[] all, int index, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = iface << 16 | index;
		c.overlayer = -1;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		c.hidden = index - firstAdded.get(iface) > BUTTON_LABEL;
		all[index] = c;
		return c;
	}

	private static Component text(Component c, String s, int font) {
		c.text = JagString.of(s);
		c.font = font;
		c.color = ORANGE;
		c.halign = 1;
		c.valign = 1;
		c.shadowed = true;
		return c;
	}

	/** Every frame: the open book's spells filtered and placed, the button and panel in their state. */
	public static void update() {
		makeFaces();
		for (int id : BOOKS) {
			Component[] all = InterfaceList.components[id];
			Integer base = firstAdded.get(id);
			if (all == null || base == null || all.length < base + ADDED || all[base] == null || !open(id)) {
				continue;
			}
			apply(id, all, base);
		}
	}

	private static boolean open(int id) {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == id) {
				return true;
			}
		}
		return false;
	}

	static void apply(int id, Component[] all, int base) {
		Spell[] book = spells.get(id);
		int magic = PlayerSkillXpTable.boostedLevels[MAGIC];
		// the places 530 gave the spells (kept up to date if its scripts move one), in the book's order
		// 530's layout script places every spell at once, so one moved from where the filter put it means all are 530's again:
		// a spell the filter moved may land back where the script puts it in another sort order
		boolean moved = false;
		for (Spell s : book) {
			Component c = all[s.index];
			int[] mine = placed.get(c);
			moved |= natural.get(c) == null || mine == null || c.baseX != mine[0] || c.baseY != mine[1];
		}
		Integer[] order = new Integer[book.length];
		int[][] naturals = new int[book.length][];
		for (int i = 0; i < book.length; i++) {
			Component c = all[book[i].index];
			if (moved) {
				natural.put(c, new int[] {c.baseX, c.baseY});
			}
			naturals[i] = natural.get(c);
			order[i] = i;
		}
		if (id == AcademyBarrowsTeleport.BOOK) {
			AcademyBarrowsTeleport.place(book, naturals); // at its level, the spells after it one cell on, in every sort order
		}
		java.util.Arrays.sort(order, (a, b) -> compare(naturals[a], naturals[b]));
		int[][] slots = new int[book.length][];
		boolean[] keep = new boolean[book.length];
		for (int k = 0; k < book.length; k++) {
			Spell s = book[order[k]];
			Component c = all[s.index];
			slots[k] = naturals[order[k]];
			keep[k] = !panelOpen && kept(show, s.type(), s.level, magic, c.spriteId == s.activeSprite, staffWorn(s));
		}
		Component first = all[book[0].index];
		int[][] to = spread(slots, keep, first.baseWidth, first.baseHeight, BUTTON_Y - 2); // clear of the Filters button
		for (int k = 0; k < book.length; k++) {
			Component c = all[book[order[k]].index];
			int[] at = to[k];
			set(c, at == null, at == null ? c.baseX : at[0], at == null ? c.baseY : at[1]);
			placed.put(c, new int[] {c.baseX, c.baseY});
		}
		boolean tip = tooltipOver(all, base);
		set(all[base + BUTTON], tip, BUTTON_X, BUTTON_Y);
		set(all[base + BUTTON_LABEL], tip, BUTTON_X, BUTTON_Y);
		set(all[base + PANEL], !panelOpen, PANEL_X, PANEL_Y);
		set(all[base + TITLE], !panelOpen, PANEL_X, PANEL_Y);
		for (int r = 0; r < ROWS.length; r++) {
			Component box = all[base + FIRST_BOX + r];
			int sprite = SpriteLoader.OSRS_BASE + (show[r] ? TICK : CROSS);
			if (box.spriteId != sprite) {
				box.spriteId = sprite;
				InterfaceList.redraw(box);
			}
			set(box, !panelOpen, box.baseX, box.baseY);
			set(all[base + FIRST_TEXT + r], !panelOpen, all[base + FIRST_TEXT + r].baseX, all[base + FIRST_TEXT + r].baseY);
		}
	}

	/** Whether a script-made child of one of the book's own layers (530's spell tooltip) is shown over the button. */
	static boolean tooltipOver(Component[] all, int base) {
		for (int i = 0; i < base; i++) {
			Component layer = all[i];
			if (layer == null || layer.hidden || layer.createdComponents == null) {
				continue;
			}
			for (Component c : layer.createdComponents) {
				if (c != null && !c.hidden && layer.x + c.x < BUTTON_X + BUTTON_W && layer.x + c.x + c.width > BUTTON_X
					&& layer.y + c.y < BUTTON_Y + BUTTON_H && layer.y + c.y + c.height > BUTTON_Y) {
					return true;
				}
			}
		}
		return false;
	}

	private static void set(Component c, boolean hide, int x, int y) {
		if (c.hidden != hide) {
			c.hidden = hide;
			InterfaceList.redraw(c);
		}
		if (c.baseX != x || c.baseY != y) {
			c.baseX = x;
			c.baseY = y;
			InterfaceList.redraw(c);
			InterfaceList.update(c);
		}
	}

	private static boolean staffWorn(Spell s) {
		for (int item : s.items) {
			if (STAFFS.contains(item) && Inv.getSlotTotal(EQUIPMENT, item) <= 0) {
				return false;
			}
		}
		return true;
	}

	/** The button opens or shuts the panel, a row's Change flips it; the world never hears of either. */
	public static boolean doAction(int actionIndex) {
		int target = MiniMenu.intArgs2[actionIndex];
		Integer base = firstAdded.get(target >>> 16);
		if (base == null) {
			return false;
		}
		int part = (target & 0xFFFF) - base;
		if (part == BUTTON) {
			panelOpen = !panelOpen;
		} else if (part >= FIRST_TEXT && part < FIRST_TEXT + ROWS.length) {
			show[part - FIRST_TEXT] = !show[part - FIRST_TEXT];
			AcademySettings.persist();
		} else {
			return false;
		}
		return true;
	}

	/** academy-settings.json's "spellFilters": the six rows' choices. */
	static void load(Object saved) {
		if (saved instanceof java.util.List) {
			java.util.List<?> l = (java.util.List<?>) saved;
			for (int i = 0; i < Math.min(l.size(), show.length); i++) {
				show[i] = Boolean.TRUE.equals(l.get(i));
			}
		}
	}

	static boolean[] saved() {
		return show.clone();
	}

	// ---- the button's and panel's faces, made from OSRS's sprites (sprites/osrs) ----

	private static void makeFaces() {
		if (Component.sprites.get(FACE_BUTTON) != null && Component.sprites.get(FACE_PANEL) != null) {
			return;
		}
		SoftwareSprite[] f = new SoftwareSprite[FRAME.length];
		for (int i = 0; i < FRAME.length; i++) {
			f[i] = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, SpriteLoader.OSRS_BASE + FRAME[i]);
			if (f[i] == null) {
				return;
			}
		}
		SoftwareSprite back = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, SpriteLoader.OSRS_BASE + PANEL_BACK);
		if (back == null) {
			return;
		}
		put(FACE_BUTTON, framed(BUTTON_W, BUTTON_H, back, f));
		put(FACE_PANEL, framed(PANEL_W, PANEL_H, back, f));
	}

	private static void put(int id, SoftwareSprite s) {
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, id);
	}

	/** [back] tiled, OSRS's thin frame round it (corners, then edges repeated between them). */
	static SoftwareSprite framed(int w, int h, SoftwareSprite back, SoftwareSprite[] f) {
		SoftwareSprite s = new SoftwareSprite(w, h);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				s.pixels[y * w + x] = back.pixels[(y % back.height) * back.width + x % back.width];
			}
		}
		int c = f[0].width;
		for (int x = c; x < w - c; x += f[1].width) {
			paste(s, f[1], x, 0, w - c);
			paste(s, f[7], x, h - f[7].height, w - c);
		}
		for (int y = c; y < h - c; y += f[3].height) {
			paste(s, f[3], 0, y, w);
			paste(s, f[5], w - f[5].width, y, w);
		}
		paste(s, f[0], 0, 0, w);
		paste(s, f[2], w - f[2].width, 0, w);
		paste(s, f[6], 0, h - f[6].height, w);
		paste(s, f[8], w - f[8].width, h - f[8].height, w);
		return s;
	}

	/** Copies [piece]'s opaque pixels onto [s] at x y, cut at column [right] and the bottom. */
	private static void paste(SoftwareSprite s, SoftwareSprite piece, int x, int y, int right) {
		for (int py = 0; py < piece.height && y + py < s.height; py++) {
			for (int px = 0; px < piece.width && x + px < right; px++) {
				int v = piece.pixels[py * piece.width + px];
				if (v != 0) {
					s.pixels[(y + py) * s.width + x + px] = v;
				}
			}
		}
	}

	private AcademySpellFilter() {
	}
}
