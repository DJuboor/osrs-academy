package rt4;

/**
 * academy: OSRS's jewellery box window (its interface 590), drawn on 530's unused 760 (TUTORIAL2_OBJBOX, whose own
 * components are dropped) when the world opens it (the server's content.poh.JewelleryBox). As OSRS's (the wiki's screenshot of
 * it): the box's name over six bordered panels, two to a row, one a piece of jewellery: its icon with its name under it
 * in white on the left, its places spread down the right, each "key: place" in lilac and orange, keyed 1-9 then A-O
 * across the box. A place under the mouse is white, and a click on it or its key goes there. A piece the box doesn't
 * hold yet (a basic box has no combat bracelet) is shown dimmed and does nothing. In the academy's steel window (AcademyKiln).
 *
 * The world sends one hidden text (PANELS): the window's title, '#', then "obj~held~place;place..." per panel, '|'
 * between panels ("held" 1 or 0); the places held are numbered in that order, and row n's click (ROW + n) goes to the nth.
 */
public final class AcademyJewelleryBox {
	public static final int IFACE = 760;
	// the components the world handles or fills in (the server's content.poh.JewelleryBox)
	static final int CLOSE = 1, PANELS = 2, ROW = 3, MAX = 24; // ROW..ROW+23
	static final int LAST = ROW + MAX;
	private static final int START = LAST + 1, PANEL_COUNT = 6, LINES = 7;
	static final int W = 475, H = 315, X0 = (512 - W) / 2, Y0 = (334 - H) / 2;
	// OSRS's panels, measured off its window: 225 by 85, 10 in from either side, 40 down and 5 apart; a 1 px dark rim, a
	// 1 px light one and the lighter fill; the icon and name in the left 80, the places centred in the rest
	private static final int TOP = 40, PANEL_W = 225, PANEL_H = 85, GAP = 5, PAD = 10, NAME_W = 80, TEXT_X = 75, MAX_PITCH = 25;
	private static final int FACE_WINDOW = 29610, DIM = 0x8a7a5a, RIM = 0x0e0e0c, LIGHT = 0x474745, FILL = 0x544b40, KEY = 0xccccff;
	private static final String KEYS = "123456789ABCDEFGHIJKLMNO";

	private static AcademyOsrsUi ui;
	private static Component closeFace, title, last;
	private static final Component[] panel = new Component[PANEL_COUNT], icon = new Component[PANEL_COUNT], name = new Component[PANEL_COUNT];
	private static final Component[][] line = new Component[PANEL_COUNT][LINES];
	/** For each row hit (ROW + n): the panel and line it sits on, or -1. */
	private static final int[] rowPanel = new int[MAX], rowLine = new int[MAX];
	private static String[] places = new String[0];
	private static String laidOut;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, PANEL_COUNT * (LINES + 6) + 16); // each panel is 6 components and its lines; the window 5 more
		build();
		ui.finish();
		laidOut = null;
	}

	private static void build() {
		Component root = ui.layer(null, 0, 0, 512, 334);
		Component back = ui.sprite(root, FACE_WINDOW, X0, Y0, W, H);
		ui.anchor(back);
		Component win = ui.layer(root, X0, Y0, W, H);
		title = ui.text(win, 0, 7, W, 20, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1);
		title.text = JagString.of("Jewellery Box");
		last = ui.text(win, 12, 6, 128, 22, Sprites.p12FullId, KEY, 1);
		last.text = JagString.of("<u>Last destination</u>");
		last.hidden = ui.hit(LAST, win, 12, 6, 128, 22, "Last destination").hidden = true;
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(AcademyOsrsUi.CLOSE), W - 33, 6, 26, 23);
		ui.hit(CLOSE, win, W - 33, 6, 26, 23, "Close");
		Component sent = ui.make(PANELS, win, 4, 0, 0, 0, 0);
		sent.hidden = true;
		sent.text = JagString.of("");
		for (int p = 0; p < PANEL_COUNT; p++) {
			int x = p % 2 == 0 ? PAD : W - PAD - PANEL_W, y = TOP + (p / 2) * (PANEL_H + GAP);
			panel[p] = ui.layer(win, x, y, PANEL_W, PANEL_H);
			ui.rect(panel[p], 0, 0, PANEL_W, PANEL_H, RIM);
			ui.rect(panel[p], 1, 1, PANEL_W - 2, PANEL_H - 2, LIGHT);
			ui.rect(panel[p], 2, 2, PANEL_W - 4, PANEL_H - 4, FILL);
			icon[p] = ui.item(panel[p], (NAME_W - 36) / 2, 13);
			icon[p].objId = -1;
			name[p] = ui.text(panel[p], 0, 50, NAME_W, 28, Sprites.p12FullId, AcademyOsrsUi.WHITE, 1);
			for (int l = 0; l < LINES; l++) {
				line[p][l] = ui.text(panel[p], TEXT_X, 0, PANEL_W - TEXT_X, 14, Sprites.p12FullId, AcademyOsrsUi.ORANGE, 1);
			}
		}
		for (int i = 0; i < MAX; i++) {
			ui.hit(ROW + i, win, 0, 0, 0, 0, "Teleport").hidden = true;
		}
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** OSRS's name for a piece: no charges, its last word on a line of its own ("Ring of<br>Dueling"). */
	static String pieceName(String name) {
		String n = name.replaceAll("\\s*\\(\\d+\\)$", "");
		int cut = n.lastIndexOf(' ');
		return cut < 0 ? n : n.substring(0, cut) + "<br>" + n.substring(cut + 1);
	}

	/** Where line l of n sits in a panel: spread evenly about its middle, OSRS's 25 apart at most. */
	static int lineY(int l, int n) {
		int pitch = Math.min(MAX_PITCH, 80 / Math.max(n, 1));
		return PANEL_H / 2 - (n * pitch) / 2 + l * pitch + pitch / 2 - 7;
	}

	/** The title and panels from the world's text: names, icons and places, and the row hits over the places held. */
	static void layout(String sent) {
		int hash = sent.indexOf('#');
		title.text = JagString.of(hash < 0 ? "Jewellery Box" : sent.substring(0, hash));
		sent = sent.substring(hash + 1);
		String[] panels = sent.isEmpty() ? new String[0] : sent.split("\\|");
		String previous = panels.length > PANEL_COUNT ? panels[PANEL_COUNT] : "";
		last.hidden = ui.all[LAST].hidden = previous.isEmpty();
		AcademyOsrsUi.setOps(ui.all[LAST], "Teleport to " + previous);
		java.util.List<String> held = new java.util.ArrayList<>();
		java.util.Arrays.fill(rowPanel, -1);
		for (int p = 0; p < PANEL_COUNT; p++) {
			String[] f = p < panels.length ? panels[p].split("~", -1) : null;
			panel[p].hidden = f == null;
			if (f == null) {
				continue;
			}
			int obj = Integer.parseInt(f[0]);
			boolean have = f[1].equals("1");
			String[] names = f[2].isEmpty() ? new String[0] : f[2].split(";");
			icon[p].objId = obj;
			icon[p].objCount = 1;
			icon[p].alpha = have ? 0 : 150;
			name[p].text = JagString.of(pieceName(AcademyOsrsUi.name(obj).toString()));
			name[p].color = have ? AcademyOsrsUi.WHITE : DIM;
			for (int l = 0; l < LINES; l++) {
				Component c = line[p][l];
				c.hidden = l >= names.length;
				if (c.hidden) {
					continue;
				}
				c.y = c.baseY = lineY(l, names.length);
				c.text = JagString.of(names[l]);
				c.color = DIM;
				if (have && held.size() < MAX) {
					int n = held.size();
					held.add(names[l]);
					rowPanel[n] = p;
					rowLine[n] = l;
					Component hit = ui.all[ROW + n];
					hit.hidden = false;
					hit.x = hit.baseX = panel[p].x + TEXT_X;
					hit.y = hit.baseY = panel[p].y + c.y;
					hit.width = hit.baseWidth = PANEL_W - TEXT_X;
					hit.height = hit.baseHeight = 14;
					hit.optionBase = JagString.of("<col=ff9040>" + names[l]);
				}
			}
		}
		for (int n = held.size(); n < MAX; n++) {
			ui.all[ROW + n].hidden = true;
		}
		places = held.toArray(new String[0]);
	}

	/** Every frame the window is up: the panels when the world's text changes, the hovered place, the close button. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		AcademyOsrsUi.face(FACE_WINDOW, W, H, AcademyOsrsUi::window);
		String sent = ui.all[PANELS].text.toString();
		if (!sent.equals(laidOut)) {
			laidOut = sent;
			layout(sent);
		}
		for (int n = 0; n < places.length; n++) {
			Component c = line[rowPanel[n]][rowLine[n]];
			boolean over = ui.over(ui.all[ROW + n]);
			c.text = JagString.of((over ? "" : "<col=" + Integer.toHexString(KEY) + ">") + KEYS.charAt(n) + ":" + (over ? " " : "</col> ") + places[n]);
			c.color = over ? AcademyOsrsUi.WHITE : AcademyOsrsUi.ORANGE;
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? AcademyOsrsUi.CLOSE + 1 : AcademyOsrsUi.CLOSE);
	}

	/** A key while the window is open: 1-9 then A-O choose that place, as a click on it; true if it was one. */
	public static boolean key(int c) {
		int i = KEYS.indexOf(Character.toUpperCase((char) c));
		if (i < 0 || i >= places.length || !isOpen()) {
			return false;
		}
		ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, ui.all[ROW + i].id);
		return true;
	}

	static boolean isOpen() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return false;
		}
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == IFACE) {
				return true;
			}
		}
		return false;
	}

	private AcademyJewelleryBox() {
	}
}
