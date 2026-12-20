package rt4;

/**
 * academy: OSRS's Make-X menu (its interface 270, "skillmulti") over 530's chat box make dialogue (309). When 309 loads,
 * the client adds OSRS's menu as components of its own after 309's 8, and while the world says a menu is open
 * (VARP_MENU, its item count: the server's content.skill.MakeX) 530's own are hidden. The menu: the title ("What would
 * you like to make?") and under it "Choose a quantity, then click an item to begin." on the left of the top row, the
 * stone quantity buttons 1, 5, 10, the last custom amount, X and All on the right (the chosen one pressed in), and below
 * them a row of up to ten items on OSRS's parchment cards, each with its hotkey under it (Space, then 2-9); the card
 * under the mouse lights up, and its name is the option's ("Smelt Iron bar"). 1-9 make that item and space the first,
 * with the chosen quantity (AcademyChat hands the keys over while the menu is open).
 *
 * An item whose recipe (RECIPE, AcademyRecipe) isn't met with what is carried is greyed: a darker card and a faded item.
 * Hovering it shows what it needs; clicking it, or pressing its key, makes nothing (the world refuses it too) and pins
 * that until the next click or key.
 *
 * The clickable parts are invisible layers whose ids the world knows (QTY, ITEM); the names, recipes, title and verb
 * are text the world sets (NAME, RECIPE, TITLE, VERB); everything else is drawn here from the world's varps.
 */
public final class AcademyMakeX {
	public static final int IFACE = 309;
	private static final int OLD = 8; // 309's own components
	private static final int VARP_MENU = 3450, VARP_QTY = 3451, VARP_X = 3452, VARP_ITEM = 3700; // the items at 3700-3709 (the server's MakeX.VARP_ITEM): 3453 on was shared
	static final int MAX = 10;
	// the components the world handles or fills (server/src/main/content/skill/MakeX.kt)
	static final int QTY = 8, ITEM = 14, NAME = 24, TITLE = 34, VERB = 35, RECIPE = 36, VISUALS = 46;
	/** The quantity buttons in order (1, 5, 10, Other, X, All) and the button each chosen quantity (VARP_QTY) toggles. */
	static final int QTY_BUTTONS = 6, OTHER = 3, X = 4, ALL = 5;
	private static final int[] CHOSEN_BUTTON = {0, 1, 2, OTHER, ALL};
	// the menu in the chat box, laid out as OSRS's 270: the title and quantity row on top (TOP_H), the cards under it, their hotkeys under them
	static final int W = 479, H = 124, TOP_Y = 2, TOP_H = 30, ITEMS_Y = 36, ITEMS_H = 72, KEY_H = 12, GAP = 4, MAX_BOX = 100;
	static final int QTY_W = 30, ALL_W = 35, QTY_GAP = 5;
	private static final int TITLE_COLOUR = 0x403020, SUBTITLE_COLOUR = 0x605048, WHITE = 0xffffff, KEY_GREYED = 0x80715c;
	private static final String SUBTITLE = "Choose a quantity, then click an item to begin.";
	// OSRS's stone button, its 9-slice pieces (v2_stone_button_out and _in 8-15, sprites/osrs 1546-1561) around a fill
	private static final int[] OUT = {1554, 1559, 1555, 1558, -1, 1560, 1556, 1561, 1557};
	private static final int[] IN = {1546, 1551, 1547, 1550, -1, 1552, 1548, 1553, 1549};
	private static final int CARD = 0xb29d7b, CARD_HOVER = 0xc4af8b, PRESSED = 0x89785e, PRESSED_HOVER = 0x968469;
	/** A greyed card: its face darkened this far toward GREY (less while hovered); its item drawn this transparent. */
	static final int GREYED = 0x6c, GREYED_HOVER = 0x48, GREY = 0x282016, ICON_GREYED = 0xaa;
	// faces made here: a card by item count and state (plain, hovered, greyed, greyed hovered), the quantity buttons (plain, hovered, pressed, pressed hovered; narrow and All's width)
	private static final int FACE_CARD = 29240, FACE_QTY = 29400;

	private static Component[] all;
	/** 309's own components, and hidden stand-ins for them while the menu shows: if1 components draw even when hidden. */
	private static Component[] own, standIns;
	private static int next;
	private static Component root, anchor, titleLayer, subtitle;
	private static final Component[] box = new Component[MAX], boxFace = new Component[MAX], icon = new Component[MAX], hotkey = new Component[MAX];
	private static final AcademyRecipe[] recipe = new AcademyRecipe[MAX];
	private static int pinned = -1;
	private static final Component[] qtyFace = new Component[QTY_BUTTONS], qtyLabel = new Component[QTY_BUTTONS];
	private static int rootX = -1, rootY;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || System.getProperty("academy.nomakex") != null) {
			return;
		}
		Component[] old = InterfaceList.components[IFACE];
		if (old == null || old.length != OLD) {
			return; // not the 309 this was laid out against
		}
		all = java.util.Arrays.copyOf(old, VISUALS + 200);
		own = java.util.Arrays.copyOf(old, OLD);
		standIns = new Component[OLD];
		for (int i = 0; i < OLD; i++) {
			standIns[i] = new Component();
			standIns[i].if3 = true;
			standIns[i].hidden = true;
			standIns[i].id = IFACE << 16 | i;
		}
		next = VISUALS;
		build();
		all = java.util.Arrays.copyOf(all, next);
		InterfaceList.components[IFACE] = all;
	}

	private static void build() {
		root = layer(null, 0, 0, W, H);
		anchor = make(next++, root, 3, 0, 0, 1, 1); // drawn first: where the menu is on screen
		anchor.alpha = 255;
		titleLayer = layer(root, 0, TOP_Y, W, TOP_H);
		text(TITLE, titleLayer, 0, 0, W, TOP_H, Sprites.b12FullId, TITLE_COLOUR, 1).valign = 0;
		subtitle = text(next++, titleLayer, 0, 0, W, TOP_H, Sprites.p11FullId, SUBTITLE_COLOUR, 1);
		subtitle.valign = 2;
		subtitle.text = JagString.of(SUBTITLE);
		text(VERB, root, 0, 0, 0, 0, Sprites.p11FullId, 0, 0).hidden = true;
		for (int i = 0; i < QTY_BUTTONS; i++) {
			qtyFace[i] = sprite(root, -1, 0, TOP_Y, QTY_W, TOP_H);
			qtyLabel[i] = text(next++, root, 0, TOP_Y, QTY_W, TOP_H, Sprites.p12FullId, TITLE_COLOUR, 1);
			hit(QTY + i, root, 0, TOP_Y, QTY_W, TOP_H);
		}
		qtyLabel[X].text = JagString.of("X");
		qtyLabel[ALL].text = JagString.of("All");
		for (int i = 0; i < MAX; i++) {
			box[i] = layer(root, 0, ITEMS_Y, MAX_BOX, ITEMS_H + 1 + KEY_H);
			boxFace[i] = sprite(box[i], -1, 0, 0, MAX_BOX, ITEMS_H);
			icon[i] = make(next++, box[i], 5, 0, (ITEMS_H - 32) / 2, 36, 32);
			icon[i].outlineThickness = 1;
			icon[i].shadowColor = 0x302020;
			hotkey[i] = text(next++, box[i], 0, ITEMS_H + 1, MAX_BOX, KEY_H, Sprites.p11FullId, TITLE_COLOUR, 1);
			hotkey[i].text = JagString.of(i == 0 ? "Space" : i < 9 ? Integer.toString(i + 1) : "");
			text(NAME + i, box[i], 0, 0, 0, 0, Sprites.p11FullId, 0, 0).hidden = true; // the option's name, not drawn: OSRS's cards have none
			text(RECIPE + i, box[i], 0, 0, 0, 0, Sprites.p11FullId, 0, 0).hidden = true;
			hit(ITEM + i, root, 0, ITEMS_Y, MAX_BOX, ITEMS_H);
		}
	}

	/** Every frame: OSRS's menu or 530's, its items, the quantity row and the hovered box. */
	public static void update() {
		if (all == null || InterfaceList.components[IFACE] != all) {
			return;
		}
		int n = Math.min(VarpDomain.varp[VARP_MENU], MAX);
		root.hidden = n <= 0;
		for (int i = 0; i < OLD; i++) {
			all[i] = n > 0 ? standIns[i] : own[i];
		}
		if (n <= 0 || !isOpen()) {
			pinned = -1;
		}
		if (n <= 0) {
			return; // a world without the menu keeps 530's dialogue as it was
		}
		int w = boxWidth(n);
		int x0 = (W - (n * w + (n - 1) * GAP)) / 2;
		String verb = all[VERB].text == null || all[VERB].text.length() == 0 ? "Make" : all[VERB].text.toString();
		int tip = -1;
		for (int i = 0; i < MAX; i++) {
			boolean on = i < n;
			Component hit = all[ITEM + i];
			box[i].hidden = hit.hidden = !on;
			if (!on) {
				continue;
			}
			int v = VarpDomain.varp[VARP_ITEM + i];
			place(box[i], x0 + i * (w + GAP), w);
			place(hit, x0 + i * (w + GAP), w);
			place(boxFace[i], 0, w);
			place(hotkey[i], 0, w);
			place(icon[i], (w - 36) / 2, 36);
			icon[i].objId = v & 0xFFFF;
			icon[i].objCount = Math.max(1, v >>> 16);
			setOps(hit, verb);
			hit.optionBase = JagString.of("<col=ff9040>" + all[NAME + i].text);
			boolean grey = greyed(i), lit = over(hit);
			boxFace[i].spriteId = FACE_CARD + 16 * ((grey ? 2 : 0) + (lit ? 1 : 0)) + n;
			icon[i].alpha = grey ? ICON_GREYED : 0;
			hotkey[i].color = grey ? KEY_GREYED : TITLE_COLOUR;
			if (grey && lit || i == pinned && tip < 0) {
				tip = i;
			}
		}
		if (tip >= 0 && rootX >= 0) {
			AcademyRecipe.show(recipe[tip], all[NAME + tip].text.toString(), rootX + box[tip].x, rootY + ITEMS_Y, w, ITEMS_H, tip == pinned);
		}
		faces(n, w);
		quantities();
		if (rootX >= 0) {
			InterfaceList.redrawScreen(rootX, W, rootY, H); // the chat box only redraws when asked: the lit card and the greying follow the mouse and the inventory
		}
	}

	/** Whether item i's recipe isn't met with what is carried (an item without one never is). */
	static boolean greyed(int i) {
		recipe[i] = AcademyRecipe.of(all[RECIPE + i], recipe[i]);
		return recipe[i] != null && !recipe[i].met();
	}

	/** A menu action (a click or a chosen option): on a greyed item it makes nothing and pins its needs; any other unpins. */
	public static boolean doAction(int action) {
		int component = MiniMenu.intArgs2[action], i = (component & 0xFFFF) - ITEM;
		boolean grey = all != null && component >>> 16 == IFACE && i >= 0 && i < Math.min(VarpDomain.varp[VARP_MENU], MAX) && greyed(i);
		pinned = grey ? i : -1;
		return grey;
	}

	/** An item box's width for n items: OSRS's 100 at most, narrower when they don't fit. */
	static int boxWidth(int n) {
		return Math.min(MAX_BOX, (W - (n - 1) * GAP) / n);
	}

	/** The quantity row, right to left from All: the chosen one toggled, Other only once there is a custom amount. */
	private static void quantities() {
		int custom = VarpDomain.varp[VARP_X];
		int chosen = chosenButton(VarpDomain.varp[VARP_QTY], custom);
		qtyLabel[0].text = JagString.of("1");
		qtyLabel[1].text = JagString.of("5");
		qtyLabel[2].text = JagString.of("10");
		qtyLabel[OTHER].text = JagString.of(shortAmount(custom));
		int x = W;
		int left = W;
		for (int i = QTY_BUTTONS - 1; i >= 0; i--) {
			Component hit = all[QTY + i];
			boolean shown = i != OTHER || custom > 0;
			hit.hidden = qtyFace[i].hidden = qtyLabel[i].hidden = !shown;
			if (!shown) {
				continue;
			}
			int bw = i == ALL ? ALL_W : QTY_W;
			x -= bw;
			place(hit, x, bw);
			place(qtyFace[i], x, bw);
			place(qtyLabel[i], x, bw);
			left = x;
			x -= QTY_GAP;
			setOps(hit, i == X ? "Enter amount" : qtyLabel[i].text.toString());
			boolean toggled = i == chosen, hovered = over(hit);
			qtyFace[i].spriteId = FACE_QTY + (toggled ? 2 : 0) + (hovered ? 1 : 0) + (bw == ALL_W ? 4 : 0);
			qtyLabel[i].color = toggled ? WHITE : TITLE_COLOUR;
		}
		place(titleLayer, 0, left - 4);
		place(all[TITLE], 0, left - 4);
		place(subtitle, 0, left - 4);
	}

	/** The quantity button the chosen quantity toggles (VARP_QTY: 1, 5, 10, Other, All); Other falls back to 1 with no custom amount. */
	static int chosenButton(int qty, int custom) {
		int b = qty >= 0 && qty < CHOSEN_BUTTON.length ? CHOSEN_BUTTON[qty] : 0;
		return b == OTHER && custom <= 0 ? 0 : b;
	}

	/** A custom amount as OSRS's button shows it: 27, 1K, 10M. */
	static String shortAmount(int n) {
		if (n >= 10_000_000) {
			return n / 1_000_000 + "M";
		}
		if (n >= 100_000) {
			return n / 1000 + "K";
		}
		return Integer.toString(n);
	}

	/** A key while the chat box shows the menu: 0-8 (a digit's item, the first for space); true if it made something. */
	public static boolean key(int index) {
		if (!isOpen() || index < 0 || index >= Math.min(VarpDomain.varp[VARP_MENU], MAX)) {
			return false;
		}
		if (greyed(index)) {
			pinned = index; // nothing to make: show what it needs
			return true;
		}
		pinned = -1;
		ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, all[ITEM + index].id);
		return true;
	}

	/** Whether 309 is open in the chat box with the world's menu in it. */
	static boolean isOpen() {
		if (all == null || InterfaceList.components[IFACE] != all || root.hidden) {
			return false;
		}
		for (int slot : new int[] {6, 8, 12}) {
			ComponentPointer ptr = (ComponentPointer) InterfaceList.openInterfaces.get((752 << 16) | slot);
			if (ptr != null && ptr.interfaceId == IFACE) {
				return true;
			}
		}
		return false;
	}

	/** A component was drawn at x, y: the anchor says where the menu is on screen. */
	public static void drawn(Component c, int x, int y) {
		if (c == anchor) {
			rootX = x;
			rootY = y;
		}
	}

	/** Whether the mouse is over c, a child of the menu's root (and no menu is open). */
	private static boolean over(Component c) {
		if (root.hidden || Cs1ScriptRunner.isMenuOpen || rootX < 0 || c.hidden) {
			return false;
		}
		int mx = Mouse.lastMouseX - rootX, my = Mouse.lastMouseY - rootY;
		return mx >= c.x && my >= c.y && mx < c.x + c.width && my < c.y + c.height;
	}

	private static void place(Component c, int x, int w) {
		c.x = c.baseX = x;
		c.width = c.baseWidth = w;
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

	private static Component text(int at, Component parent, int x, int y, int w, int h, int font, int color, int halign) {
		Component c = make(at, parent, 4, x, y, w, h);
		c.font = font;
		c.color = color;
		c.halign = halign;
		c.valign = 1;
		return c; // unshadowed, as OSRS's parchment text
	}

	private static Component hit(int id, Component parent, int x, int y, int w, int h) {
		return make(id, parent, 0, x, y, w, h);
	}

	private static void setOps(Component c, String op) {
		if (c.ops != null && c.ops.length == 1 && c.ops[0].toString().equals(op)) {
			return;
		}
		c.ops = new JagString[] {JagString.of(op)};
		c.properties = new ServerActiveProperties(1 << 1, -1);
	}

	// ---- the faces, made from OSRS's stone button ----

	/** The cards for n items (w wide) and the quantity buttons. */
	private static void faces(int n, int w) {
		AcademyExchange.face(FACE_CARD + n, w, ITEMS_H, s -> AcademyExchange.nine(s, OUT, CARD));
		AcademyExchange.face(FACE_CARD + 16 + n, w, ITEMS_H, s -> AcademyExchange.nine(s, OUT, CARD_HOVER));
		AcademyExchange.face(FACE_CARD + 32 + n, w, ITEMS_H, s -> darken(s, OUT, CARD, GREYED));
		AcademyExchange.face(FACE_CARD + 48 + n, w, ITEMS_H, s -> darken(s, OUT, CARD_HOVER, GREYED_HOVER));
		for (int wide = 0; wide < 2; wide++) {
			int bw = wide == 1 ? ALL_W : QTY_W;
			AcademyExchange.face(FACE_QTY + wide * 4, bw, TOP_H, s -> AcademyExchange.nine(s, OUT, CARD));
			AcademyExchange.face(FACE_QTY + wide * 4 + 1, bw, TOP_H, s -> AcademyExchange.nine(s, OUT, CARD_HOVER));
			AcademyExchange.face(FACE_QTY + wide * 4 + 2, bw, TOP_H, s -> AcademyExchange.nine(s, IN, PRESSED));
			AcademyExchange.face(FACE_QTY + wide * 4 + 3, bw, TOP_H, s -> AcademyExchange.nine(s, IN, PRESSED_HOVER));
		}
	}

	/** A greyed card: the card, every pixel moved toward GREY by amount / 256. */
	private static void darken(SoftwareSprite s, int[] pieces, int fill, int amount) {
		AcademyExchange.nine(s, pieces, fill);
		for (int i = 0; i < s.pixels.length; i++) {
			s.pixels[i] = mix(s.pixels[i], GREY, amount);
		}
	}

	/** Colour a moved toward b by t / 256 (a transparent pixel stays so). */
	static int mix(int a, int b, int t) {
		if (a == 0) {
			return 0;
		}
		int r = ((a >> 16 & 0xff) * (256 - t) + (b >> 16 & 0xff) * t) >> 8;
		int g = ((a >> 8 & 0xff) * (256 - t) + (b >> 8 & 0xff) * t) >> 8;
		int bl = ((a & 0xff) * (256 - t) + (b & 0xff) * t) >> 8;
		return Math.max(1, r << 16 | g << 8 | bl);
	}

	private AcademyMakeX() {
	}
}
