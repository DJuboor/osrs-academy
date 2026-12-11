package rt4;

/**
 * academy: the Stealing Creation kiln's window, drawn on 530's kiln interface (813, whose own components, a tabbed list of
 * names with Make-1/5/X/All, are dropped) when the world opens it (the server's StealingCreationKiln.Window). In the
 * anvil's OSRS style (AcademyAnvil): "Creation Kiln" in a steel frame with a close button and the clay in hand on the
 * right of the title; everything the kiln makes in cells of name, item and clay cost, a row a group (Tools; Melee,
 * Ranged and Magic, each style's weapons, ammunition and armour; Supplies) with the group's name down the left; the cell under the mouse lit; and down the right
 * the quantity buttons 1, 4, 8 and All. A quantity button only chooses (VARP_QTY, the world's); a click on a cell
 * makes that many.
 *
 * The world fills the cells: each item (the class of clay it would use), its name and its cost, with the standard
 * item and text packets on the ids below, the same in the server.
 */
public final class AcademyKiln {
	public static final int IFACE = 813;
	// the components the world handles or fills (the server's StealingCreationKiln.Window)
	static final int CLOSE = 0, QTY = 1, TITLE = 5, ITEM = 6, ITEMS = 26, ICON = ITEM + ITEMS, NAME = ICON + ITEMS, COST = NAME + ITEMS;
	private static final int START = COST + ITEMS, VARP_QTY = 3497;
	static final int W = 500, H = 320, X0 = 6, Y0 = 7, LABEL_W = 50, CELL_X = 58, CELL_Y = 34, CELL_W = 66, CELL_H = 55;
	static final int QTY_X = W - 7 - 37, QTY_STEP = 45, NAME_H = 13;
	private static final String[] QTYS = {"1", "4", "8", "All"};
	/** The groups: their names, first row and rows; the rows' items as indexes into the world's list. */
	static final String[] GROUPS = {"Tools", "Melee", "Ranged", "Magic", "Supplies"};
	static final int[][] GROUP_ROWS = {{0, 1}, {1, 1}, {2, 1}, {3, 1}, {4, 1}};
	static final int[][] ROWS = {{0, 1, 2, 3}, {4, 5, 6, 7, 8, 9}, {10, 11, 12, 13, 14}, {15, 16, 17, 18, 19, 20}, {21, 22, 23, 24, 25}};
	private static final int BUTTON = 1110, HOVER_ALPHA = 0xd8, FACE_WINDOW = 31400; // its own id: on 29600 it showed AcademyHouseOptions' small face, stretched

	private static AcademyOsrsUi ui;
	private static Component closeFace, back;
	private static final Component[] hover = new Component[ITEMS], qtyFace = new Component[4], qtyLabel = new Component[4];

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
		Component root = ui.layer(null, 0, 0, 512, 334);
		back = ui.sprite(root, FACE_WINDOW, X0, Y0, W, H);
		ui.anchor(back);
		Component lit = ui.layer(root, X0, Y0, W, H); // the lit cells, under the items
		Component win = ui.layer(root, X0, Y0, W, H);
		ui.text(win, 0, 7, W, 20, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of("Creation Kiln");
		Component clay = ui.make(TITLE, win, 4, W - 243, 7, 200, 20);
		clay.font = Sprites.p11FullId;
		clay.color = AcademyOsrsUi.ORANGE;
		clay.halign = 2;
		clay.valign = 1;
		clay.shadowed = true;
		clay.text = JagString.of("");
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(AcademyOsrsUi.CLOSE), W - 33, 6, 26, 23);
		ui.hit(CLOSE, win, W - 33, 6, 26, 23, "Close");
		for (int g = 0; g < GROUPS.length; g++) {
			int y = CELL_Y + GROUP_ROWS[g][0] * CELL_H;
			ui.text(win, 6, y, LABEL_W, GROUP_ROWS[g][1] * CELL_H, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of(GROUPS[g]);
			if (g > 0) {
				ui.rect(win, 6, y, QTY_X - 8, 1, AcademyOsrsUi.LINE);
			}
		}
		for (int r = 0; r < ROWS.length; r++) {
			for (int c = 0; c < ROWS[r].length; c++) {
				int i = ROWS[r][c], x = CELL_X + c * CELL_W, y = CELL_Y + r * CELL_H;
				hover[i] = ui.rect(lit, x + 1, y + 1, CELL_W - 2, CELL_H - 2, AcademyOsrsUi.WHITE);
				hover[i].alpha = HOVER_ALPHA;
				Component icon = ui.make(ICON + i, win, 5, x + (CELL_W - 36) / 2, y + 13, 36, 32);
				icon.outlineThickness = 1;
				icon.shadowColor = 0x302020;
				icon.objId = -1;
				text(NAME + i, win, x, y + 3, NAME_H, AcademyOsrsUi.ORANGE); // clear of the group's rule above
				text(COST + i, win, x, y + 43, 12, 0x2de120);
				ui.hit(ITEM + i, win, x, y, CELL_W, CELL_H, "Make");
			}
		}
		for (int i = 0; i < 4; i++) {
			int y = CELL_Y + i * QTY_STEP;
			qtyFace[i] = ui.sprite(win, AcademyOsrsUi.osrs(BUTTON), QTY_X + 1, y + 1, 35, 35);
			qtyLabel[i] = ui.text(win, QTY_X, y, 37, 37, Sprites.p11FullId, AcademyOsrsUi.ORANGE, 1);
			qtyLabel[i].text = JagString.of(QTYS[i]);
			ui.hit(QTY + i, win, QTY_X, y, 37, 37, QTYS[i]);
		}
	}

	private static void text(int id, Component parent, int x, int y, int h, int color) {
		Component c = ui.make(id, parent, 4, x, y, CELL_W, h);
		c.font = Sprites.p11FullId;
		c.color = color;
		c.halign = 1;
		c.valign = 1;
		c.shadowed = true;
		c.text = JagString.of("");
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** Every frame the window is up: the hovered cell, the chosen quantity, the close button's face. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		AcademyOsrsUi.face(FACE_WINDOW, W, H, AcademyOsrsUi::window);
		for (int i = 0; i < ITEMS; i++) {
			Component hit = ui.all[ITEM + i];
			hit.optionBase = JagString.of("<col=ff9040>" + ui.all[NAME + i].text);
			hover[i].hidden = !ui.over(hit);
		}
		int qty = VarpDomain.varp[VARP_QTY];
		for (int i = 0; i < 4; i++) {
			boolean chosen = qty == i;
			qtyFace[i].spriteId = AcademyOsrsUi.osrs(chosen || ui.over(ui.all[QTY + i]) ? BUTTON + 1 : BUTTON);
			qtyLabel[i].color = chosen ? AcademyOsrsUi.WHITE : AcademyOsrsUi.ORANGE;
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? AcademyOsrsUi.CLOSE + 1 : AcademyOsrsUi.CLOSE);
	}

	private AcademyKiln() {
	}
}
