package rt4;

/**
 * academy: OSRS's anvil (its interface 312) over 530's (300). When 300 loads, the client adds OSRS's window as components
 * of its own after 300's 274, and while the world names the bar being smithed (VARP_BAR, the server's
 * content.skill.Anvil) 530's own are hidden. The window: "What would you like to make?" in a steel frame with a close
 * button; thirty cells, five rows of six, each the item (with how many one smithing makes), its name and the bars it
 * takes (green while the inventory has them, orange when not), the cell greyed (name dimmed, item faded) when its
 * recipe isn't met, as the Make-X menu greys (AcademyRecipe: hovering shows what it needs, a click pins that and smiths
 * nothing); the cell under the mouse lit; and down the right the quantity buttons 1, 5, 10, the custom amount, X and
 * All, OSRS's 45 px apart, shared with the Make-X menu (AcademyMakeX) and toggled the same way.
 *
 * The clickable parts are invisible layers whose ids the world knows (QTY, CELL, CLOSE); what is drawn comes from the
 * world's varps (VARP_CELL + i is cell i's item | amount << 16 | bars << 24; 0: an empty cell) and recipes (RECIPE + i).
 */
public final class AcademyAnvil {
	public static final int IFACE = 300;
	private static final int OLD = 274; // 300's own components
	private static final int VARP_BAR = 3463, VARP_CELL = 3520, // academy: cells at 3520-3549; at 3464 they overran 3480 (game timer) and 3489 (hide self)
		 VARP_QTY = 3451, VARP_X = 3452;
	private static final int INVENTORY = 93;
	static final int CELLS = 30, COLUMNS = 6;
	// the components the world handles (server/src/main/content/skill/Anvil.kt)
	static final int QTY = 274, CELL = 280, CLOSE = 310, RECIPE = 311, VISUALS = 341;
	// OSRS's 312: a 500 x 320 window at 6, 7 of the main area; cells 76 x 55 (the last column 68) from 6, 36; the quantity buttons down the right
	static final int NAME_H = 13;
	static final int W = 500, H = 320, CELL_X = 6, CELL_Y = 36, CELL_W = 76, LAST_W = 68, CELL_H = 55, QTY_X = W - 7 - 37, QTY_STEP = 45;
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, GREEN = 0x2de120, DIM = 0x80, HOVER_ALPHA = 0xd8;
	// OSRS sprites (sprites/osrs): the square button and its lit face, the close button and its hovered face
	private static final int BUTTON = 1110, CLOSE_X = 535;
	private static final int FACE_WINDOW = 29410;
	private static final String[] QTY_LABELS = {"1", "5", "10", "", "X", "All"};

	private static Component[] all;
	private static int next;
	private static boolean[] topLevel;
	private static Component root, window, background, closeFace;
	private static final Component[] cell = new Component[CELLS], cellIcon = new Component[CELLS], cellName = new Component[CELLS];
	private static final Component[] cellBars = new Component[CELLS], cellHover = new Component[CELLS];
	private static final AcademyRecipe[] recipe = new AcademyRecipe[CELLS];
	private static int pinned = -1;
	private static final Component[] qtyFace = new Component[6], qtyLabel = new Component[6];
	private static int winX = -1, winY, winDrawn = -1000;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || System.getProperty("academy.noanvil") != null) {
			return;
		}
		Component[] old = InterfaceList.components[IFACE];
		if (old == null || old.length != OLD) {
			return; // not the 300 this was laid out against
		}
		all = java.util.Arrays.copyOf(old, VISUALS + 300);
		topLevel = new boolean[OLD];
		for (int i = 0; i < OLD; i++) {
			topLevel[i] = old[i] != null && old[i].overlayer == -1;
		}
		next = VISUALS;
		build();
		all = java.util.Arrays.copyOf(all, next);
		InterfaceList.components[IFACE] = all;
	}

	private static void build() {
		root = layer(null, 0, 0, 512, 334);
		window = layer(root, 6, 7, W, H);
		background = sprite(window, FACE_WINDOW, 0, 0, W, H);
		text(window, 0, 7, W, 20, Sprites.b12FullId, ORANGE, 1).text = JagString.of("What would you like to make?");
		closeFace = sprite(window, osrs(CLOSE_X), W - 33, 6, 26, 23);
		hit(CLOSE, window, W - 33, 6, 26, 23, "Close");
		for (int i = 0; i < CELLS; i++) {
			int col = i % COLUMNS, row = i / COLUMNS;
			int w = col == COLUMNS - 1 ? LAST_W : CELL_W;
			Component c = cell[i] = layer(window, CELL_X + col * CELL_W, CELL_Y + row * CELL_H, w, CELL_H);
			cellHover[i] = rect(c, 1, 1, w - 2, CELL_H - 2, WHITE);
			cellHover[i].alpha = HOVER_ALPHA;
			cellIcon[i] = make(next++, c, 5, (w - 36) / 2, 13, 36, 32);
			cellIcon[i].outlineThickness = 1;
			cellIcon[i].shadowColor = 0x302020;
			cellName[i] = text(c, 0, 1, w, NAME_H, Sprites.p11FullId, ORANGE, 1); // after the item: a wrapped name's second line goes over it
			cellBars[i] = text(c, 0, 43, w, 12, Sprites.p11FullId, GREEN, 1);
			hit(CELL + i, window, CELL_X + col * CELL_W, CELL_Y + row * CELL_H, w, CELL_H, "Smith");
			make(RECIPE + i, window, 4, 0, 0, 0, 0).hidden = true;
		}
		for (int i = 0; i < 6; i++) {
			int y = CELL_Y + i * QTY_STEP;
			qtyFace[i] = sprite(window, osrs(BUTTON), QTY_X + 1, y + 1, 35, 35);
			qtyLabel[i] = text(window, QTY_X, y, 37, 37, Sprites.p11FullId, ORANGE, 1);
			qtyLabel[i].text = JagString.of(QTY_LABELS[i]);
			hit(QTY + i, window, QTY_X, y, 37, 37, i == AcademyMakeX.X ? "Enter amount" : QTY_LABELS[i]);
		}
	}

	/** Every frame: OSRS's window or 530's, the cells, the quantity buttons and the hovered faces. */
	public static void update() {
		if (all == null || InterfaceList.components[IFACE] != all) {
			return;
		}
		int bar = VarpDomain.varp[VARP_BAR];
		boolean on = bar > 0;
		root.hidden = !on;
		for (int i = 0; i < OLD; i++) {
			if (topLevel[i]) {
				all[i].hidden = on;
			}
		}
		if (!on) {
			pinned = -1;
			return; // a world without OSRS's anvil keeps 530's as it was
		}
		face();
		int bars = Inv.getSlotTotal(INVENTORY, bar);
		int tip = -1;
		for (int i = 0; i < CELLS; i++) {
			int v = VarpDomain.varp[VARP_CELL + i];
			Component hit = all[CELL + i];
			cell[i].hidden = hit.hidden = v == 0;
			if (v == 0) {
				continue;
			}
			int item = v & 0xFFFF, need = (v >>> 24) & 7;
			boolean grey = greyed(i), lit = over(hit);
			cellIcon[i].objId = item;
			cellIcon[i].objCount = (v >>> 16) & 0xFF;
			cellIcon[i].alpha = grey ? DIM : 0;
			JagString name = ObjTypeList.get(item).name;
			cellName[i].text = JagString.of(shortName(name == null ? "" : name.toString()));
			cellName[i].color = grey ? 0x9f8f6f : ORANGE;
			cellBars[i].text = JagString.of(need + (need == 1 ? " bar" : " bars"));
			int available = recipe[i] == null || recipe[i].items.length == 0 ? bars : recipe[i].have(0, bars);
			cellBars[i].color = available >= need ? GREEN : ORANGE;
			fitName(cellName[i]);
			hit.optionBase = JagString.of("<col=ff9040>" + name);
			cellHover[i].hidden = !lit;
			if (grey && lit || i == pinned && tip < 0) {
				tip = i;
			}
		}
		if (tip >= 0 && winX >= 0) {
			JagString name = ObjTypeList.get(VarpDomain.varp[VARP_CELL + tip] & 0xFFFF).name;
			AcademyRecipe.show(recipe[tip], name == null ? "" : name.toString(), winX + cell[tip].x, winY + cell[tip].y, cell[tip].width, CELL_H, tip == pinned);
		}
		int custom = VarpDomain.varp[VARP_X];
		int chosen = AcademyMakeX.chosenButton(VarpDomain.varp[VARP_QTY], custom);
		qtyLabel[AcademyMakeX.OTHER].text = JagString.of(AcademyMakeX.shortAmount(custom));
		for (int i = 0; i < 6; i++) {
			Component hit = all[QTY + i];
			boolean shown = i != AcademyMakeX.OTHER || custom > 0;
			hit.hidden = qtyFace[i].hidden = qtyLabel[i].hidden = !shown;
			int y = qtyY(i, custom > 0);
			hit.baseY = hit.y = qtyLabel[i].baseY = qtyLabel[i].y = y;
			qtyFace[i].baseY = qtyFace[i].y = y + 1;
			if (i == AcademyMakeX.OTHER) {
				hit.ops[0] = qtyLabel[i].text;
			}
			boolean toggled = i == chosen;
			qtyFace[i].spriteId = osrs(toggled || over(hit) ? BUTTON + 1 : BUTTON);
			qtyLabel[i].color = toggled ? WHITE : ORANGE;
		}
		closeFace.spriteId = osrs(over(all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
	}

	/** Whether cell i's recipe isn't met with what is carried. */
	private static boolean greyed(int i) {
		recipe[i] = AcademyRecipe.of(all[RECIPE + i], recipe[i]);
		return recipe[i] != null && !recipe[i].met();
	}

	/** A menu action (a click or a chosen option): on a greyed cell it smiths nothing and pins its needs; any other unpins. */
	public static boolean doAction(int action) {
		int component = MiniMenu.intArgs2[action], i = (component & 0xFFFF) - CELL;
		boolean grey = all != null && component >>> 16 == IFACE && i >= 0 && i < CELLS && VarpDomain.varp[VARP_BAR] > 0 && greyed(i);
		pinned = grey ? i : -1;
		return grey;
	}

	/** Quantity button i's top: the shown buttons QTY_STEP apart, so with no custom amount X follows 10 without a gap. */
	static int qtyY(int i, boolean custom) {
		return CELL_Y + (!custom && i > AcademyMakeX.OTHER ? i - 1 : i) * QTY_STEP;
	}

	/** A name wider than its cell wraps onto a second line, over the top of the item, as OSRS's long names do. */
	private static void fitName(Component name) {
		Font font = name.getFont(Sprites.nameIcons);
		boolean wide = font != null && font.getStringWidth(name.text) > name.width;
		name.vpadding = wide ? font.lineHeight + 2 : 0; // the line spacing: the font's own runs a descender into the next line
		name.baseHeight = name.height = wide ? 2 * name.vpadding : NAME_H;
		name.valign = wide ? 0 : 1;
	}

	/** An item's name as a cell shows it: without the metal, as OSRS's anvil does ("Bronze platebody" is "Platebody"). */
	static String shortName(String name) {
		for (String metal : new String[] {"Bronze ", "Iron ", "Steel ", "Mithril ", "Mith ", "Adamant ", "Adamantite ", "Rune ", "Blurite "}) {
			if (name.startsWith(metal)) {
				String rest = name.substring(metal.length());
				return Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
			}
		}
		return name;
	}

	/** A component was drawn at x, y: the window's background says where the window is on screen. */
	public static void drawn(Component c, int x, int y) {
		if (c == background) {
			winX = x;
			winY = y;
			winDrawn = AcademyOsrsUi.frame(); // drawn frames, not client.loop's logic loops (several a frame at a low frame rate)
		}
	}

	/** Whether the mouse is over c, a child of the window drawn this frame (and no menu is open). */
	private static boolean over(Component c) {
		if (winX < 0 || winDrawn < AcademyOsrsUi.frame() - 1 || Cs1ScriptRunner.isMenuOpen || c.hidden) {
			return false;
		}
		int mx = Mouse.lastMouseX - winX, my = Mouse.lastMouseY - winY;
		return mx >= c.x && my >= c.y && mx < c.x + c.width && my < c.y + c.height;
	}

	// ---- components ----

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

	private static Component text(Component parent, int x, int y, int w, int h, int font, int color, int halign) {
		Component c = make(next++, parent, 4, x, y, w, h);
		c.font = font;
		c.color = color;
		c.halign = halign;
		c.valign = 1;
		c.shadowed = true;
		return c;
	}

	private static Component rect(Component parent, int x, int y, int w, int h, int color) {
		Component c = make(next++, parent, 3, x, y, w, h);
		c.color = color;
		c.filled = true;
		return c;
	}

	private static Component hit(int id, Component parent, int x, int y, int w, int h, String op) {
		Component c = make(id, parent, 0, x, y, w, h);
		c.ops = new JagString[] {JagString.of(op)};
		c.properties = new ServerActiveProperties(1 << 1, -1);
		return c;
	}

	private static int osrs(int id) {
		return SpriteLoader.OSRS_BASE + id;
	}

	/** The window: OSRS's dark backing and steel frame, with the rule under the title, as the Grand Exchange's. */
	private static void face() {
		AcademyExchange.face(FACE_WINDOW, W, H, s -> {
			SoftwareSprite tile = AcademyExchange.piece(297);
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
		});
	}

	private AcademyAnvil() {
	}
}
