package rt4;

/**
 * academy: the familiar's inventory as an OSRS bank-style window over 530's beast of burden window (671), the store side
 * (665) beside it as the bank's inventory is. As OSRS's bank: the steel window with the familiar's name as its title
 * and, in the corner where the bank counts its items, how many the beast carries over how many it can; under the title
 * a strip with the special move (its name, the points bar, Cast on the scroll's button), the summoning points and the
 * time left; the items eight to a row at the bank's spacing, as many rows as the beast has room for; along the bottom
 * the bank's 1 / 5 / 10 / X / All (the left click on both sides: Withdraw-N on the familiar's, Store-N on yours, Shift
 * the other way round; swapQuantity), then a Take all button and Deposit inventory at the right, as the bank's.
 * Shown while the world handles it (VARP_ACADEMY; the server's content.interfaces.FamiliarPane); the strip, count and name only
 * for a familiar (INFO), since the Summoning cape's scroll store and the seed box open the same window under their own
 * titles.
 *
 * 530's own grid (27), title (14), close (13) and take-all (29) move into the window, so every handler of 671 and 665
 * (the beast of burden's, the scroll store's, the seed box's) sees the clicks it always did; the grid's items, which
 * 530's script lays out six to a row, are moved to the bank's eight each frame.
 */
public final class AcademyFamiliar {
	public static final int BOB = 671, SIDE = 665;
	private static final int VARP_ACADEMY = 3430, PANE = 8, INFO = 16, VARP_QTY = 3432;
	// the components the world knows (the server's content.interfaces.FamiliarPane)
	static final int QTY = 31, DEPOSIT = 36, SPECIAL = 37, NAME = 38, SPECIAL_NAME = 39; // QTY..QTY+4: 1, 5, 10, X, All
	static final int CAPACITY = 40, SCROLL = 41; // the beast's capacity (hidden text) and its special move's scroll
	private static final int OLD = 31, GRID = 27, TITLE = 14, CLOSE = 13, TAKE_ALL = 29, KEY = 30; // KEY: the grid's inv
	// 530's familiar state: special points (0-60), the special's cost (bits 23+), minutes left and the half minute
	private static final int VARP_POINTS = 1177, VARP_COST = 1175, VARBIT_MINUTES = 4534, VARBIT_HALF = 4290, SUMMONING = 23;
	private static final String[] QTYS = {"1", "5", "10", "X", "All"};
	private static final int ALL = 4;
	// the window: the bank's width; the grid eight cells of 48 x 36 (the bank's), centred; the bar the bank's 36 high
	static final int W = 488, COLS = 8, CELL_W = 48, CELL_H = 36, CELLS = 30, X0 = (512 - W) / 2;
	private static final int GRID_X = (W - (COLS * CELL_W - 12)) / 2, STRIP_Y = 34, STRIP_H = 46, TOP_INFO = 84, TOP = 40;
	private static final int BAR_GAP = 6, BAR_H = 36, BOTTOM = 7, QTY_X = (W - 5 * 36 - 4) / 2, QTY_STEP = 37;
	private static final int DEPOSIT_X = W - 8 - 36, TAKE_W = 54, TAKE_X = DEPOSIT_X - 1 - TAKE_W; // Take all: text, beside it
	// sprites: the windows (one per height, 30802-30809)
	private static final int FACE_WINDOW = 30800, FACE_TAKE = 30810, FACE_TAKE_HOVER = 30811; // and Take all's faces
	private static final int DEPOSIT_INV = 1041, RULE = 2546; // OSRS's deposit inventory icon and title rule
	private static final int POINTS_ICON = 1182, TIME_ICON = 1178; // 530's follower details icons (662)
	// OSRS's special attack bar (the combat options, 593, as the wiki's Special_attack.png): its stone box (sprite 657,
	// 150 x 26) with the 144 x 12 bar inset 3, 7, dark red under its green, a 14 px outline round it, the text in black
	private static final int BAR_BOX = 657, BAR_EMPTY = 0x730606, BAR_FULL = 0x397d3b, BAR_OUTLINE = 0x2c2a23, BAR_TEXT = 0x000010;
	private static final int BAR_X = 10, BAR_Y = 10, BOX_W = 150, BOX_H = 26, BAR_W = 144;

	private static AcademyOsrsUi ui;
	private static Component root, back, pane, info, grid, bar, title, close, takeAll, takeFace, depositFace, castFace;
	private static Component points, time, barFill, barText, cost, scroll, castText, have, capacity, countLine;
	private static final Component[] qtyFaces = new Component[5];

	/** Rows of the grid for a beast that carries capacity items: eight to a row, as the bank. */
	static int rows(int capacity) {
		return Math.max(1, (Math.min(capacity, CELLS) + COLS - 1) / COLS);
	}

	/** The window's height for rows of items, with the familiar's strip or without it. */
	static int height(int rows, boolean familiar) {
		return (familiar ? TOP_INFO : TOP) + rows * CELL_H + BAR_GAP + BAR_H + BOTTOM;
	}

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != BOB || old == null || old.length != OLD) {
			return;
		}
		ui = new AcademyOsrsUi(BOB, old, SCROLL + 1, 60);
		root = ui.layer(null, 0, 0, 512, 334);
		back = ui.sprite(root, FACE_WINDOW, X0, 0, W, 0);
		ui.anchor(back);
		pane = ui.layer(root, X0, 0, W, 0);
		title = old[TITLE];
		AcademyOsrsUi.adopt(title, pane, 0, 9);
		title.baseWidth = title.width = W;
		title.halign = 1;
		close = old[CLOSE];
		AcademyOsrsUi.adopt(close, pane, W - 33, 6);
		close.baseWidth = close.width = 26;
		close.baseHeight = close.height = 23;
		close.spriteId = AcademyOsrsUi.osrs(AcademyOsrsUi.CLOSE);
		close.onMouseOver = close.onMouseLeave = null;

		// the bank's item count, in its corner: carried over room
		have = ui.text(pane, 4, 4, 30, 12, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1);
		countLine = ui.rect(pane, 7, 17, 24, 1, AcademyOsrsUi.ORANGE);
		capacity = ui.text(pane, 4, 18, 30, 12, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1);
		Component cap = ui.make(CAPACITY, pane, 4, 0, 0, 0, 0);
		cap.hidden = true;
		cap.text = JagString.of("");
		Component name = ui.make(NAME, pane, 4, 0, 0, 0, 0);
		name.hidden = true;
		name.text = JagString.of("");

		// the familiar's strip: its special move and the points bar, the summoning points and time, Cast
		info = ui.layer(pane, 0, STRIP_Y, W, STRIP_H);
		Component special = ui.make(SPECIAL_NAME, info, 4, 0, 0, 0, 0); // the world's name for it, shown in the bar
		special.hidden = true;
		special.text = JagString.of("");
		ui.sprite(info, AcademyOsrsUi.osrs(BAR_BOX), BAR_X, BAR_Y, BOX_W, BOX_H);
		ui.rect(info, BAR_X + 3, BAR_Y + 7, BAR_W, 12, BAR_EMPTY);
		barFill = ui.rect(info, BAR_X + 3, BAR_Y + 7, 0, 12, BAR_FULL);
		Component outline = ui.rect(info, BAR_X + 2, BAR_Y + 6, BAR_W + 2, 14, BAR_OUTLINE);
		outline.filled = false;
		barText = ui.text(info, BAR_X + 3, BAR_Y + 7, BAR_W, 12, Sprites.p11FullId, BAR_TEXT, 1);
		barText.shadowed = false;
		cost = ui.text(info, BAR_X + BOX_W + 6, BAR_Y, 56, BOX_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 0);
		ui.sprite(info, POINTS_ICON, 236, 10, 25, 25);
		points = ui.text(info, 264, 10, 62, 25, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 0);
		ui.sprite(info, TIME_ICON, 330, 10, 25, 25);
		time = ui.text(info, 358, 10, 60, 25, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 0);
		castFace = ui.sprite(info, AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON), W - 8 - 36, 3, 36, 36);
		Component sent = ui.make(SCROLL, info, 5, 0, 0, 0, 0); // the world sets its item; drawn by scroll, over the face
		sent.hidden = true;
		sent.objId = -1;
		scroll = ui.item(info, W - 8 - 36 + 2, 5); // an item's picture sits 2 px left of its box's middle
		scroll.objDrawText = false;
		scroll.objId = -1;
		castText = ui.text(info, W - 8 - 36, 3, 36, 36, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1);
		castText.text = JagString.of("Cast");
		ui.hit(SPECIAL, info, W - 8 - 36, 3, 36, 36, "Cast special move");

		// the familiar's items: 530's grid, its items moved to the bank's places each frame
		grid = old[GRID];
		AcademyOsrsUi.adopt(grid, pane, GRID_X, TOP_INFO);
		grid.baseWidth = grid.width = COLS * CELL_W - 12;

		// the bar: the bank's quantities, Take all, Deposit inventory
		bar = ui.layer(pane, 0, 0, W, BAR_H);
		for (int i = 0; i < QTYS.length; i++) {
			int x = QTY_X + i * QTY_STEP;
			qtyFaces[i] = ui.sprite(bar, AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON), x, 0, 36, BAR_H);
			ui.text(bar, x, 0, 36, BAR_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of(QTYS[i]);
			ui.hit(QTY + i, bar, x, 0, 36, BAR_H, "Default quantity: " + QTYS[i]);
		}
		takeFace = ui.sprite(bar, FACE_TAKE, TAKE_X, 0, TAKE_W, BAR_H);
		ui.text(bar, TAKE_X, 0, TAKE_W, BAR_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of("Take all");
		takeAll = old[TAKE_ALL]; // 530's own button: every handler of 671 already knows it
		AcademyOsrsUi.adopt(takeAll, bar, TAKE_X, 0);
		takeAll.baseWidth = takeAll.width = TAKE_W;
		takeAll.baseHeight = takeAll.height = BAR_H;
		takeAll.spriteId = -1; // drawn by the face and label above
		takeAll.ops = new JagString[] {JagString.of("Take all")};
		depositFace = ui.sprite(bar, AcademyOsrsUi.osrs(AcademyOsrsUi.BUTTON), DEPOSIT_X, 0, 36, BAR_H);
		ui.sprite(bar, AcademyOsrsUi.osrs(DEPOSIT_INV), DEPOSIT_X + 4, 7, 29, 22);
		ui.hit(DEPOSIT, bar, DEPOSIT_X, 0, 36, BAR_H, "Deposit inventory");
		ui.finish();
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** Every frame the window is up: the layout for the beast, the strip, the count, the selected quantity, hovers. */
	public static void update() {
		if (ui == null || InterfaceList.components[BOB] != ui.all) {
			return;
		}
		int academy = VarpDomain.varp[VARP_ACADEMY];
		boolean on = (academy & PANE) != 0;
		ui.show(root, on);
		if (!on) {
			return;
		}
		boolean familiar = (academy & INFO) != 0;
		int room = familiar ? parse(ui.all[CAPACITY].text) : CELLS;
		int rows = rows(room), h = height(rows, familiar), y0 = (334 - h) / 2;
		int face = FACE_WINDOW + rows * 2 + (familiar ? 1 : 0);
		AcademyOsrsUi.face(face, W, h, s -> window(s, familiar));
		AcademyOsrsUi.face(FACE_TAKE, TAKE_W, BAR_H, s -> wide(s, AcademyOsrsUi.BUTTON));
		AcademyOsrsUi.face(FACE_TAKE_HOVER, TAKE_W, BAR_H, s -> wide(s, AcademyOsrsUi.BUTTON_SELECTED));
		back.spriteId = face;
		back.y = back.baseY = pane.y = pane.baseY = y0;
		back.height = back.baseHeight = pane.height = pane.baseHeight = h;
		int top = familiar ? TOP_INFO : TOP;
		grid.y = grid.baseY = top;
		grid.height = grid.baseHeight = rows * CELL_H;
		bar.y = bar.baseY = top + rows * CELL_H + BAR_GAP;
		cells();

		info.hidden = have.hidden = capacity.hidden = countLine.hidden = !familiar;
		if (familiar) {
			JagString name = ui.all[NAME].text;
			if (name != null && name.length() > 0) {
				title.text = name;
			}
			int carried = 0;
			for (int i = 0; i < room; i++) {
				if (Inv.getItemType(KEY, i) >= 0) {
					carried++;
				}
			}
			have.text = JagString.of(String.valueOf(carried));
			capacity.text = JagString.of(String.valueOf(room));
			int pts = VarpDomain.varp[VARP_POINTS], costs = VarpDomain.varp[VARP_COST] >>> 23;
			int summoning = PlayerSkillXpTable.boostedLevels[SUMMONING], max = PlayerSkillXpTable.baseLevels[SUMMONING];
			points.text = JagString.of(summoning + " / " + max);
			int minutes = VarpDomain.getVarbit(VARBIT_MINUTES), half = VarpDomain.getVarbit(VARBIT_HALF);
			time.text = JagString.of(minutes + ":" + (half == 1 ? "30" : "00"));
			int p = Math.max(0, Math.min(60, pts));
			barFill.width = barFill.baseWidth = BAR_W * p / 60;
			JagString move = ui.all[SPECIAL_NAME].text;
			barText.text = JagString.of((move == null || move.length() == 0 ? "Special move" : move.toString()) + ": " + p * 100 / 60 + "%");
			cost.text = JagString.of(costs > 0 ? "Cost " + costs * 100 / 60 + "%" : "");
			scroll.objId = ui.all[SCROLL].objId;
			scroll.objCount = 1;
			castText.hidden = scroll.objId >= 0;
			castFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[SPECIAL]) ? AcademyOsrsUi.BUTTON_SELECTED : AcademyOsrsUi.BUTTON);
		}
		int qty = VarpDomain.varp[VARP_QTY];
		for (int i = 0; i < qtyFaces.length; i++) {
			qtyFaces[i].spriteId = AcademyOsrsUi.osrs(qty == i || ui.over(ui.all[QTY + i]) ? AcademyOsrsUi.BUTTON_SELECTED : AcademyOsrsUi.BUTTON);
		}
		takeFace.spriteId = ui.over(takeAll) ? FACE_TAKE_HOVER : FACE_TAKE;
		depositFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[DEPOSIT]) ? AcademyOsrsUi.BUTTON_SELECTED : AcademyOsrsUi.BUTTON);
		close.spriteId = AcademyOsrsUi.osrs(ui.over(close) ? AcademyOsrsUi.CLOSE + 1 : AcademyOsrsUi.CLOSE);
	}

	/** The steel window; for a familiar, OSRS's title rule again under the strip, as the bank's tabs sit on one. */
	private static void window(SoftwareSprite s, boolean familiar) {
		AcademyOsrsUi.window(s);
		if (familiar) {
			AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(RULE), 6, s.width - 6, STRIP_Y + STRIP_H - 3 - 15);
		}
	}

	/** The grid's items (530's script makes them, six to a row) at the bank's places, eight to a row. */
	private static void cells() {
		Component[] items = grid.createdComponents;
		if (items == null) {
			return;
		}
		for (int i = 0; i < items.length; i++) {
			Component c = items[i];
			if (c == null) {
				continue;
			}
			c.xMode = c.yMode = 0;
			c.x = c.baseX = i % COLS * CELL_W;
			c.y = c.baseY = i / COLS * CELL_H;
		}
	}

	private static int parse(JagString text) {
		try {
			return text == null ? CELLS : Integer.parseInt(text.toString().trim());
		} catch (NumberFormatException none) {
			return CELLS;
		}
	}

	/** The quantity buttons' stone face (face, 36 x 36) made wider: its edges at either side, its stone tiled between. */
	private static void wide(SoftwareSprite s, int face) {
		SoftwareSprite p = AcademyOsrsUi.piece(face);
		int edge = 8, middle = p.width - 2 * edge;
		for (int y = 0; y < s.height && y < p.height; y++) {
			for (int x = 0; x < s.width; x++) {
				int px = x < edge ? x : x >= s.width - edge ? p.width - (s.width - x) : edge + (x - edge) % middle;
				s.pixels[y * s.width + x] = p.pixels[y * p.width + px];
			}
		}
	}

	/**
	 * After the menu is sorted (AcademyMenu): with the pane up, the chosen quantity's Withdraw-N (the familiar's items) or
	 * Store-N (yours, beside it) is the left click, as the bank's quantity buttons make Withdraw-N and Deposit-N. With
	 * Shift held (the bank's Shift setting on) it goes the other way: one when All is chosen, All otherwise.
	 */
	public static void swapQuantity() {
		int top = MiniMenu.size - 1;
		int component = MiniMenu.intArgs2[top] >>> 16;
		if (component != BOB && component != SIDE || (VarpDomain.varp[VARP_ACADEMY] & PANE) == 0) {
			return;
		}
		String verb = component == BOB ? "Withdraw-" : "Store-";
		if (!MiniMenu.ops[top].toString().startsWith(verb)) {
			return;
		}
		int qty = VarpDomain.varp[VARP_QTY];
		qty = qty >= 0 && qty < QTYS.length ? qty : 0;
		if (AcademyBank.shiftOne && Keyboard.pressedKeys[Keyboard.KEY_SHIFT]) {
			qty = qty == ALL ? 0 : ALL; // Shift the other way round: one with All chosen, else All
		}
		String want = verb + QTYS[qty];
		for (int i = top - 1; i >= 0; i--) {
			if (MiniMenu.intArgs2[i] == MiniMenu.intArgs2[top] && MiniMenu.intArgs1[i] == MiniMenu.intArgs1[top]
					&& MiniMenu.ops[i].toString().equals(want)) {
				AcademyMenu.promote(i);
				return;
			}
		}
	}

	private AcademyFamiliar() {
	}
}
