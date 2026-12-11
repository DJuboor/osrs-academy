package rt4;

/**
 * academy: OSRS's rune pouch window (its interface 190), drawn on 530's unused 765 (TUTORIAL2_SWITCH_TASK, whose own
 * components are dropped) when the world opens it (the server's content.slayer.RunePouchInterface). As OSRS's: the steel
 * window titled Rune Pouch, the pouch drawn large either side of the Pouch box with its three slots (four, in a wider
 * box, for the enhanced pouch, which looks like OSRS's divine pouch; five, wider again, for the rune collector), the Inventory box with the inventory's 28 slots,
 * runes bright and everything else faded, and the 1 / 5 / X / All buttons. A pouch slot offers Withdraw-1/5/X/All, a
 * rune Deposit-1/5/X/All, the chosen quantity (VARP_QTY, the world's) first.
 *
 * The client fills the window itself: the pouch from AcademyRunePouch's varps, the inventory from the inventory (93). Layout
 * and colours are measured from the OSRS wiki's screenshots of the interface (352 x 326, centred in the main area).
 */
public final class AcademyRunePouchWindow {
	public static final int IFACE = 765;
	// the components the world handles (the server's content.slayer.RunePouchInterface)
	static final int CLOSE = 14, QTY = 15, SLOT = 19, INV = 23, SLOT5 = 51; // QTY..QTY+3: 1, 5, X, All; SLOT..SLOT+3; INV..INV+27; the fifth slot after
	private static final int START = 52, VARP_QTY = 3495, ENHANCED = 14660;
	static final int W = 352, H = 326, X0 = (512 - W) / 2, Y0 = (334 - H) / 2;
	private static final String[] QTYS = {"1", "5", "X", "All"};
	// sprites: the pouch drawn large (left and right, as OSRS renders it there) for each pouch; the faces made here
	private static final int POUCH_L = 29900, POUCH_R = 29901, DIVINE_L = 29902, DIVINE_R = 29903;
	private static final int FACE_WINDOW = 29910, FACE_WINDOW_ENHANCED = 29911, FACE_OUT = 29912, FACE_IN = 29913, FACE_WINDOW_FIVE = 31100;
	// the Pouch box (x, width) for three, four and five slots, its slots' first x and spacing; the inventory's grid
	private static final int[][] POUCH_BOX = {{84, 184, 105, 54}, {69, 213, 85, 49}, {66, 220, 76, 42}};
	private static final int BOX_Y = 40, BOX_H = 60, SLOT_Y = 63, INV_X = 10, INV_Y = 105, INV_W = 332, INV_H = 168;
	private static final int GRID_X = 23, GRID_Y = 129, GRID_DX = 45, GRID_DY = 35, BUTTON_Y = 278, BUTTON = 38;
	private static final int FADED = 142; // a non-rune's transparency
	private static final int RULE_OUTER = 0x383023, RULE_INNER = 0x5a5245;

	private static AcademyOsrsUi ui;
	private static Component root, back, title, left, right, pouchLabel, closeFace;
	private static final Component[] slots = new Component[5], inv = new Component[28], faces = new Component[4], labels = new Component[4];

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, 120);
		build();
		ui.finish();
	}

	private static void build() {
		root = ui.layer(null, 0, 0, 512, 334);
		back = ui.sprite(root, FACE_WINDOW, X0, Y0, W, H);
		ui.anchor(back);
		Component win = ui.layer(root, X0, Y0, W, H);
		title = ui.text(win, 0, 8, W, 20, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1);
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(AcademyOsrsUi.CLOSE), 323, 6, 26, 23);
		ui.hit(CLOSE, win, 323, 6, 26, 23, "Close");
		left = ui.sprite(win, POUCH_L, 25, 48, 49, 44);
		right = ui.sprite(win, POUCH_R, 283, 48, 49, 44);
		pouchLabel = ui.text(win, 84, BOX_Y, 184, 20, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
		pouchLabel.text = JagString.of("Pouch");
		pouchLabel.valign = 2;
		Component invLabel = ui.text(win, INV_X, INV_Y, INV_W, 20, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
		invLabel.text = JagString.of("Inventory");
		invLabel.valign = 2;
		for (int i = 0; i < 5; i++) {
			slots[i] = ui.item(win, 0, SLOT_Y);
			ui.hit(slot(i), win, 0, SLOT_Y, 36, 32, "Withdraw-1", "Withdraw-5", "Withdraw-X", "Withdraw-All", "Examine");
		}
		for (int i = 0; i < 28; i++) {
			int x = GRID_X + i % 7 * GRID_DX, y = GRID_Y + i / 7 * GRID_DY;
			inv[i] = ui.item(win, x, y);
			ui.hit(INV + i, win, x, y, 36, 32, "Deposit-1", "Deposit-5", "Deposit-X", "Deposit-All", "Examine");
		}
		for (int i = 0; i < 4; i++) {
			int x = 52 + i * 70;
			faces[i] = ui.sprite(win, FACE_OUT, x, BUTTON_Y, BUTTON, BUTTON);
			labels[i] = ui.text(win, x, BUTTON_Y, BUTTON, BUTTON, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
			labels[i].text = JagString.of(QTYS[i]);
			ui.hit(QTY + i, win, x, BUTTON_Y, BUTTON, BUTTON, "Default quantity: " + QTYS[i]);
		}
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** Every frame the window is up: the pouch's slots, the inventory, the chosen quantity. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		faces();
		boolean enhanced = Inv.getSlotTotal(AcademyRunePouch.INVENTORY, ENHANCED) > 0;
		int n = enhanced ? AcademyRunePouch.slots() : 3;
		int[] box = POUCH_BOX[n - 3];
		back.spriteId = n == 5 ? FACE_WINDOW_FIVE : enhanced ? FACE_WINDOW_ENHANCED : FACE_WINDOW;
		title.text = JagString.of(enhanced ? "Enhanced Rune Pouch" : "Rune Pouch");
		place(left, enhanced ? DIVINE_L : POUCH_L, enhanced ? 15 : 25, 48, enhanced ? 48 : 49, enhanced ? 42 : 44);
		place(right, enhanced ? DIVINE_R : POUCH_R, enhanced ? 288 : 283, 48, enhanced ? 48 : 49, enhanced ? 42 : 44);
		pouchLabel.x = pouchLabel.baseX = box[0];
		pouchLabel.width = pouchLabel.baseWidth = box[1];
		for (int i = 0; i < 5; i++) {
			int v = VarpDomain.varp[AcademyRunePouch.FIRST + i];
			boolean shown = i < n && v != 0;
			Component item = slots[i], hit = ui.all[slot(i)];
			item.x = item.baseX = hit.x = hit.baseX = box[2] + i * box[3];
			item.hidden = hit.hidden = !shown;
			item.objId = shown ? v & 0xFFFF : -1;
			item.objCount = v >>> 16;
			if (shown) {
				hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(item.objId));
			}
		}
		for (int i = 0; i < 28; i++) {
			int obj = Inv.getItemType(AcademyRunePouch.INVENTORY, i);
			Component item = inv[i], hit = ui.all[INV + i];
			item.objId = obj;
			item.objCount = Inv.getItemCount(AcademyRunePouch.INVENTORY, i);
			item.hidden = obj < 0;
			boolean rune = obj >= 0 && isRune(obj);
			item.alpha = rune ? 0 : FADED;
			hit.hidden = !rune;
			if (rune) {
				hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(obj));
			}
		}
		int qty = VarpDomain.varp[VARP_QTY];
		for (int i = 0; i < 4; i++) {
			faces[i].spriteId = qty == i ? FACE_IN : FACE_OUT;
			labels[i].color = qty == i ? AcademyOsrsUi.WHITE : AcademyOsrsUi.ORANGE;
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? AcademyOsrsUi.CLOSE + 1 : AcademyOsrsUi.CLOSE);
	}

	/** Pouch slot i's component: 19..22, then the fifth's after the inventory's. */
	static int slot(int i) {
		return i < 4 ? SLOT + i : SLOT5;
	}

	private static void place(Component c, int sprite, int x, int y, int w, int h) {
		c.spriteId = sprite;
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
	}

	/** What the pouch takes, as far as the client can tell: the runes are the items named "... rune". */
	static boolean isRune(int obj) {
		return AcademyOsrsUi.name(obj).toString().endsWith(" rune");
	}

	/** After the menu is sorted (AcademyMenu): the chosen quantity's Withdraw-N or Deposit-N is the left click, as OSRS's. */
	public static void swapQuantity() {
		int top = MiniMenu.size - 1;
		int component = MiniMenu.intArgs2[top];
		if (component >>> 16 != IFACE) {
			return;
		}
		int child = component & 0xFFFF;
		String verb = child >= SLOT && child < SLOT + 4 || child == SLOT5 ? "Withdraw-" : child >= INV && child < INV + 28 ? "Deposit-" : null;
		int qty = VarpDomain.varp[VARP_QTY];
		if (verb == null || qty < 0 || qty >= QTYS.length) {
			return;
		}
		String want = verb + QTYS[qty];
		for (int i = top - 1; i >= 0; i--) {
			if (MiniMenu.intArgs2[i] == component && MiniMenu.ops[i].toString().equals(want)) {
				AcademyMenu.promote(i);
				return;
			}
		}
	}

	// ---- the faces, from OSRS's pieces ----

	private static void faces() {
		AcademyOsrsUi.face(FACE_WINDOW, W, H, s -> window(s, POUCH_BOX[0]));
		AcademyOsrsUi.face(FACE_WINDOW_ENHANCED, W, H, s -> window(s, POUCH_BOX[1]));
		AcademyOsrsUi.face(FACE_WINDOW_FIVE, W, H, s -> window(s, POUCH_BOX[2]));
		AcademyOsrsUi.face(FACE_OUT, BUTTON, BUTTON, s -> AcademyOsrsUi.stoneButton(s, 929, 1040));
		AcademyOsrsUi.face(FACE_IN, BUTTON, BUTTON, s -> AcademyOsrsUi.stoneButton(s, 921, 897));
	}

	/** The steel window, its backing tiled from 1, 1 as OSRS's, with the Pouch and Inventory boxes. */
	private static void window(SoftwareSprite s, int[] box) {
		AcademyOsrsUi.window(s, 1, 14, 5);
		inset(s, box[0], BOX_Y, box[1], BOX_H);
		inset(s, INV_X, INV_Y, INV_W, INV_H);
	}

	/**
	 * OSRS's inset box: a dark and a light rule around the backing with its light tile (1040) laid over it, the tile
	 * from the box's inner corner and 135/255 of the backing showing through (fitted to the screenshots).
	 */
	static void inset(SoftwareSprite s, int x0, int y0, int w, int h) {
		SoftwareSprite light = AcademyOsrsUi.piece(1040);
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) {
				int i = y * s.width + x, edge = Math.min(Math.min(x - x0, x0 + w - 1 - x), Math.min(y - y0, y0 + h - 1 - y));
				if (edge == 0) {
					s.pixels[i] = RULE_OUTER;
				} else if (edge == 1) {
					s.pixels[i] = RULE_INNER;
				} else {
					int t = light.pixels[Math.floorMod(y - y0 - 1, light.height) * light.width + Math.floorMod(x - x0 - 1, light.width)];
					s.pixels[i] = blend(t, s.pixels[i], 135);
				}
			}
		}
	}

	/** a over b with b's share k / 255. */
	static int blend(int a, int b, int k) {
		int r = ((a >> 16 & 0xff) * (255 - k) + (b >> 16 & 0xff) * k) / 255;
		int g = ((a >> 8 & 0xff) * (255 - k) + (b >> 8 & 0xff) * k) / 255;
		int bl = ((a & 0xff) * (255 - k) + (b & 0xff) * k) / 255;
		return r << 16 | g << 8 | bl;
	}

	private AcademyRunePouchWindow() {
	}
}
