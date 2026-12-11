package rt4;

/**
 * academy: OSRS's House Viewer (its interface 422) on 530's unused 772, when the world opens it (the server's
 * content.skill.construction.HouseViewer, from House Options' Viewer). Laid out from OSRS's interface and the OSRS
 * wiki's screenshot (498 x 304, centred in the main area): on the left a floor's rooms on a grid, north up, the
 * selected one ticked; on the right the portal icon, the title and close, the room's name and its icon large, Move and
 * Rotate, Delete and the two turn arrows, the panel's line, Cancel and Done, and the Dungeon, Ground and Upstairs tabs.
 *
 * The grid shows, as OSRS's does, only where the house can be (its rooms and a cell round them: the world's area), so
 * the cells are as large as the map allows: 35 px at the full 8 x 8, 57 px at 5 x 5. Each room is drawn as it stands,
 * from straight above (AcademyRoomView: its floor, walls and doors, and the furniture built in it where it stands, from the
 * world's VIEW text), and turns on the map when it is turned; OSRS's icon (sprites/osrs 1368-1392) stands in until
 * the map file and models are here. Empty furniture spaces aren't drawn: the room then looks as it does out of building
 * mode, and the panel counts the spaces.
 *
 * Better than OSRS: a room is dragged (pressed, moved, let go) and every space it would go to turns green; under the
 * mouse the room shows the way it would face there with its doors that meet a neighbour's lit, and where it can't go
 * the panel says why. The world sends where each room fits (DATA, see the server's HouseViewer.data); a drop it would refuse
 * is never sent. Clicks and right-click options go to the world as the components' ops; a drop is its space's op 1,
 * and a click on an empty space is Build room (530's room list, then the room built there joined up).
 */
public final class AcademyHouseViewer {
	public static final int IFACE = 772;
	// the components the world handles or fills in (the server's HouseViewer)
	static final int CLOSE = 1, DATA = 2, DUNGEON = 3, GROUND = 4, UPSTAIRS = 5, MOVE = 6, ROTATE = 7, DELETE = 8,
		TURN_ANTICLOCKWISE = 9, TURN_CLOCKWISE = 10, CANCEL = 11, DONE = 12, PORTAL = 13, ROOM = 20, SPACE = 84, VIEW = 148;
	private static final int START = VIEW + 1;
	static final int W = 498, H = 304, X0 = (512 - W) / 2, Y0 = (334 - H) / 2;
	// the map: OSRS's 304 wide, its steel divider at 296, the grid at most 288 px; the right panel's left
	static final int MAP = 304, DIVIDER = 296, MAX_GRID = 288, PX = 308;
	// the cells shown (the world's area: the south-west cell ax, ay and n a side), their pitch (a cell and its 1 px line)
	// and the grid's top left in the window
	static int ax, ay, an = 8, pitch = 35, gx, gy;
	private static String area = "";
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, GREY = 0x9f9f9f, LINE = 0xafafaf, DOOR = 0x9f0000, WALL = 0x3f3f3f,
		MEET = 0x30e030, FITS = 0x20a020, PLAIN = 0x77705f;
	// faces made here, and the rooms' turned icons (FACE_ROOM + icon slot * 4 + turn: 38166-38269, after the views;
	// they were 29250-29353, which AcademyMakeX's cards 29240-29303 share)
	private static final int FACE_WINDOW = 29970, FACE_BUTTON = 29971, FACE_BUTTON_OVER = 29972, FACE_SMALL = 29973,
		FACE_SMALL_OVER = 29974, FACE_ICON = 29975, FACE_ICON_OVER = 29976, FACE_TAB = 29977, FACE_TAB_ON = 29978,
		FACE_PREVIEW = 29979, FACE_ROOM = 38166;
	// the rooms drawn from above: a cell's (VIEWS + cell), the dragged room's and the panel's (38100-38165)
	private static final int VIEWS = 38100, VIEW_GHOST = VIEWS + 64, VIEW_PREVIEW = VIEWS + 65, PREVIEW = 64;
	private static final SoftwareSprite[] viewShown = new SoftwareSprite[66];
	private static final Sprite[] viewPut = new Sprite[66];
	/** Each cell's room as the world says it stands (VIEW's "x,y,z,turn:locs"), or null. */
	static final String[] specs = new String[64];
	private static String views0 = "";
	// a room the world turned: the drawn frame its turn began on (frames, not time: the house loading again after a
	// turn stops the frames for longer than the turn takes) and by how many quarters clockwise (-1: one back), so the map
	// turns it from where it was (angle2d counts anticlockwise)
	private static final int[] spinAt = new int[64];
	private static final int[] spinWay = new int[64];
	private static int turnWay = 1; // the way he last asked a room turned (1 clockwise, -1 not)
	private static final int SPIN = 15;
	private static final int FIRST_ICON = 1368, ICONS = 25; // OSRS's room icons 1368-1392; slot ICONS: a room without one
	private static final int CLOSE_X = 831, TICK = 1210, PORTAL_ICON = 355, CLOCKWISE_ICON = 1366, ANTICLOCKWISE_ICON = 1367;
	// the steel divider's columns and the title rule's rows, as OSRS's
	private static final int[] STEEL = {0x0d0d0b, 0x121210, 0x1d1c1a, 0x3e3e3c, 0x2d2b24, 0x4a4945};

	/** A room on the shown floor, from the world's text. */
	static final class Room {
		int cell, icon, turn, built, spaces;
		boolean[] exits = new boolean[4]; // unturned: east, south, west, north
		String name, fits;
	}

	static AcademyOsrsUi ui;
	static Component root, back, grid, ghost, nameText, preview, lineText, closeFace;
	static final Component[] arrows = new Component[2];
	static final Component[] icons = new Component[64], ticks = new Component[64], tints = new Component[64], meets = new Component[4],
		lines = new Component[18];
	/** The panel's buttons: [face, label] by the id of their hit. */
	static final java.util.Map<Integer, Component[]> buttons = new java.util.HashMap<>();
	private static String laidOut = "";
	static final Room[] rooms = new Room[64];
	static int floor, selected = -1;
	static boolean building, moving;
	static String line = "", rooms0 = "";
	static String[] reasons = new String[0];
	// a drag: the room pressed (-1: none), where, whether it has moved off, the cell under the mouse; a drop sent and
	// shown until the world's answer, and a refusal said here until then
	static int press = -1, pressX, pressY, hover = -1, sentFrom = -1, sentTo = -1, sentTurn;
	static boolean dragging;
	static String said;
	private static final JagString MOVE_HERE = JagString.of("Move here");

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, 400);
		build();
		ui.finish();
		laidOut = "";
	}

	private static void build() {
		root = ui.layer(null, 0, 0, 512, 334);
		back = ui.sprite(root, FACE_WINDOW, X0, Y0, W, H);
		ui.anchor(back);
		Component win = ui.layer(root, X0, Y0, W, H);
		Component text = ui.make(DATA, win, 4, 0, 0, 0, 0);
		text.hidden = true;
		text.text = JagString.of("");
		Component view = ui.make(VIEW, win, 4, 0, 0, 0, 0);
		view.hidden = true;
		view.text = JagString.of("");

		// the map: its lines, each cell's tint (where the dragged room fits), its room and tick, and its hits, all
		// placed by place() for the cells shown
		grid = ui.layer(win, 0, 0, 0, 0);
		for (int i = 0; i < lines.length; i++) {
			lines[i] = ui.rect(win, 0, 0, 0, 0, LINE);
		}
		for (int c = 0; c < 64; c++) {
			tints[c] = ui.rect(win, 0, 0, 0, 0, FITS);
			tints[c].alpha = 140;
			tints[c].hidden = true;
		}
		for (int c = 0; c < 64; c++) {
			icons[c] = ui.sprite(win, -1, 0, 0, 0, 0);
			icons[c].hidden = true;
			ticks[c] = ui.sprite(win, AcademyOsrsUi.osrs(TICK), 0, 0, 17, 17);
			ticks[c].hidden = true;
			ui.hit(ROOM + c, win, 0, 0, 0, 0, "Select", "Rotate clockwise", "Rotate anticlockwise", "Move", "Remove").hidden = true;
			ui.hit(SPACE + c, win, 0, 0, 0, 0, "Move here", "Build room").hidden = true;
		}
		ghost = ui.sprite(win, -1, 0, 0, 0, 0);
		ghost.hidden = true;
		for (int i = 0; i < 4; i++) {
			meets[i] = ui.rect(win, 0, 0, 0, 0, MEET);
			meets[i].hidden = true;
		}

		// the right panel, as OSRS's: its parts measured from its interface 422
		ui.sprite(win, AcademyOsrsUi.osrs(PORTAL_ICON), DIVIDER + 10, 5, 24, 24);
		ui.hit(PORTAL, win, DIVIDER + 10, 5, 24, 24, "Return to portal");
		ui.text(win, DIVIDER, 6, W - DIVIDER, 20, Sprites.b12FullId, ORANGE, 1).text = JagString.of("House Viewer");
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(CLOSE_X), W - 26, 8, 16, 16);
		ui.hit(CLOSE, win, W - 28, 6, 20, 20, "Close");
		nameText = ui.text(win, PX, 40, 180, 20, Sprites.p12FullId, ORANGE, 1);
		ui.sprite(win, FACE_PREVIEW, PX + 56, 60, 68, 68);
		preview = ui.sprite(win, -1, PX + 58, 62, PREVIEW, PREVIEW);
		button(win, MOVE, "Move", FACE_BUTTON, PX, 130, 89, 25);
		button(win, ROTATE, "Rotate", FACE_BUTTON, PX + 91, 130, 89, 25);
		button(win, DELETE, "Delete", FACE_BUTTON, PX, 157, 89, 25);
		button(win, TURN_ANTICLOCKWISE, null, FACE_ICON, PX + 105, 157, 25, 25);
		arrows[0] = ui.sprite(win, AcademyOsrsUi.osrs(ANTICLOCKWISE_ICON), PX + 105, 157, 25, 25);
		button(win, TURN_CLOCKWISE, null, FACE_ICON, PX + 142, 157, 25, 25);
		arrows[1] = ui.sprite(win, AcademyOsrsUi.osrs(CLOCKWISE_ICON), PX + 142, 157, 25, 25);
		lineText = ui.text(win, PX, 184, 180, 60, Sprites.p12FullId, ORANGE, 1);
		button(win, CANCEL, "Cancel", FACE_SMALL, PX, 247, 80, 25);
		button(win, DONE, "Done", FACE_SMALL, PX + 100, 247, 80, 25);
		button(win, DUNGEON, "Dungeon", FACE_TAB, PX, 276, 50, 20);
		button(win, GROUND, "Ground", FACE_TAB, PX + 65, 276, 50, 20);
		button(win, UPSTAIRS, "Upstairs", FACE_TAB, PX + 130, 276, 50, 20);
		place();
	}

	/** The grid for the cells shown: its pitch as large as fits, centred on the map, every cell's parts placed. */
	private static void place() {
		pitch = (MAX_GRID - 1) / an;
		int size = an * pitch + 1;
		gx = (DIVIDER - size) / 2;
		gy = (H - size) / 2;
		set(grid, gx + 1, gy + 1, size - 2, size - 2);
		for (int i = 0; i <= 8; i++) {
			lines[i].hidden = lines[9 + i].hidden = i > an;
			set(lines[i], gx + i * pitch, gy, 1, size);
			set(lines[9 + i], gx, gy + i * pitch, size, 1);
		}
		for (int c = 0; c < 64; c++) {
			int x = cellX(c), y = cellY(c), in = pitch - 1;
			set(tints[c], x, y, in, in);
			set(icons[c], x, y, in, in);
			set(ticks[c], x, y, 17, 17);
			set(ui.all[ROOM + c], x, y, in, in);
			set(ui.all[SPACE + c], x, y, in, in);
		}
		set(ghost, 0, 0, pitch - 1, pitch - 1);
	}

	private static void set(Component c, int x, int y, int w, int h) {
		c.x = c.baseX = x;
		c.y = c.baseY = y;
		c.width = c.baseWidth = w;
		c.height = c.baseHeight = h;
	}

	/** Whether cell c is among those shown. */
	static boolean shown(int c) {
		int x = c / 8, y = c % 8;
		return x >= ax && x < ax + an && y >= ay && y < ay + an;
	}

	private static final String[] OPS = {null, "Return to portal", null, "View dungeon", "View ground floor", "View upstairs", "Move",
		"Rotate", "Delete", "Rotate anticlockwise", "Rotate clockwise", "Cancel", "Done"};

	/** A panel button: its face, its label (or none: an icon drawn over it) and the world's hit. */
	private static void button(Component parent, int id, String label, int face, int x, int y, int w, int h) {
		Component f = ui.sprite(parent, face, x, y, w, h);
		Component t = null;
		if (label != null) {
			t = ui.text(parent, x, y, w, h, face == FACE_TAB ? Sprites.p11FullId : Sprites.p12FullId, ORANGE, 1);
			t.text = JagString.of(label);
		}
		ui.hit(id, parent, x, y, w, h, OPS[id]);
		buttons.put(id, new Component[] {f, t});
	}

	/** The left and top of cell c's inside (x * 8 + y, north up). */
	static int cellX(int c) {
		return gx + 1 + (c / 8 - ax) * pitch;
	}

	static int cellY(int c) {
		return gy + 1 + (ay + an - 1 - c % 8) * pitch;
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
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

	// ---- the world's text ----

	/** The window from the world's text (the server's HouseViewer.data). */
	static void layout(String text) {
		String[] f = text.split("\\|", -1);
		if (f.length < 8) {
			return;
		}
		floor = parse(f[0], 0);
		building = f[1].equals("1");
		rooms0 = f[2];
		selected = parse(f[3], -1);
		moving = f[4].equals("1");
		line = f[5];
		reasons = f[6].isEmpty() ? new String[0] : f[6].split("~", -1);
		Room[] was = rooms.clone();
		java.util.Arrays.fill(rooms, null);
		for (String e : f[7].isEmpty() ? new String[0] : f[7].split(";")) {
			String[] p = e.split(",", -1);
			if (p.length < 8 || p[7].length() != 64) {
				continue;
			}
			Room r = new Room();
			r.cell = parse(p[0], 0);
			r.icon = parse(p[1], -1);
			r.turn = parse(p[2], 0) & 3;
			for (int i = 0; i < 4 && i < p[3].length(); i++) {
				r.exits[i] = p[3].charAt(i) == '1';
			}
			r.name = p[4];
			r.built = parse(p[5], 0);
			r.spaces = parse(p[6], 0);
			r.fits = p[7];
			if (r.cell >= 0 && r.cell < 64) {
				rooms[r.cell] = r;
				ui.all[ROOM + r.cell].optionBase = JagString.of("<col=ff9040>" + r.name);
				Room old = was[r.cell];
				if (old != null && old.name.equals(r.name) && old.turn != r.turn) { // turned: the map turns it
					spinAt[r.cell] = AcademyOsrsUi.frame();
					int q = r.turn - old.turn & 3;
					spinWay[r.cell] = q == 3 ? -1 : q == 2 ? 2 * turnWay : q; // a half turn the way it was asked
				}
			}
		}
		String a = f.length > 8 ? f[8] : "0,0,8";
		if (!a.equals(area)) {
			area = a;
			String[] p = a.split(",");
			ax = parse(p[0], 0);
			ay = parse(p.length > 1 ? p[1] : "", 0);
			an = Math.max(1, Math.min(8, parse(p.length > 2 ? p[2] : "", 8)));
			place();
		}
		sentFrom = sentTo = -1;
		said = null;
	}

	/** Each cell's room as built, from the world's VIEW text (the server's HouseViewer.views). */
	static void views(String text) {
		java.util.Arrays.fill(specs, null);
		for (String e : text.isEmpty() ? new String[0] : text.split(";")) {
			int colon = e.indexOf(':');
			int c = colon < 0 ? -1 : parse(e.substring(0, colon), -1);
			if (c >= 0 && c < 64) {
				specs[c] = e.substring(colon + 1);
			}
		}
	}

	private static int parse(String s, int fallback) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** Where room r would face moved to cell c (0-3), or -1 with why not in reason(r, c). */
	static int fit(Room r, int c) {
		char ch = r.fits.charAt(c);
		return ch >= '0' && ch <= '3' ? ch - '0' : -1;
	}

	static String reason(Room r, int c) {
		int i = r.fits.charAt(c) - 'a';
		return i >= 0 && i < reasons.length ? reasons[i] : "";
	}

	/** Room doors turned [turn] quarters clockwise: east, south, west, north. */
	static boolean[] turned(boolean[] exits, int turn) {
		boolean[] out = new boolean[4];
		for (int i = 0; i < 4; i++) {
			out[(i + turn) % 4] = exits[i];
		}
		return out;
	}

	/** The cell beside c on side (0 east, 1 south, 2 west, 3 north), or -1 off the grid. */
	static int beside(int c, int side) {
		int x = c / 8 + (side == 0 ? 1 : side == 2 ? -1 : 0), y = c % 8 + (side == 3 ? 1 : side == 1 ? -1 : 0);
		return x < 0 || y < 0 || x > 7 || y > 7 ? -1 : x * 8 + y;
	}

	// ---- every frame ----

	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		faces();
		JagString t = ui.all[DATA].text;
		String sent = t == null ? "" : t.toString();
		if (!sent.equals(laidOut)) {
			laidOut = sent;
			layout(sent);
		}
		JagString v = ui.all[VIEW].text;
		String viewText = v == null ? "" : v.toString();
		if (!viewText.equals(views0)) {
			views0 = viewText;
			views(viewText);
		}
		int now = AcademyOsrsUi.frame();
		AcademyRoomView.budget = 4;
		int sel = press >= 0 ? press : selected;
		Room held = dragging && press >= 0 ? rooms[press] : null;
		Room moveRoom = held != null ? held : moving && sel >= 0 ? rooms[sel] : null;
		for (int c = 0; c < 64; c++) {
			Room r = rooms[c];
			boolean inside = shown(c), drawn = inside && r != null && c != sentFrom;
			icons[c].hidden = !drawn;
			if (drawn) {
				icons[c].spriteId = view(c, r, specs[c], pitch - 1, 0);
				icons[c].alpha = held == r ? 160 : 0;
				int since = now - spinAt[c];
				icons[c].angle2d = since < SPIN ? spinWay[c] * 16384 * (SPIN - since) / SPIN & 0xffff : 0;
			}
			ticks[c].hidden = !drawn || c != sel;
			ui.all[ROOM + c].hidden = r == null || !inside;
			// an empty space: Build room, and Move here while Move is chosen (op 1 stays on: a drop is sent as it)
			Component space = ui.all[SPACE + c];
			space.hidden = r != null || !building || !inside;
			space.ops[0] = moving && sel >= 0 ? MOVE_HERE : null;
			boolean fits = inside && moveRoom != null && r == null && building && fit(moveRoom, c) >= 0;
			tints[c].hidden = !fits;
			tints[c].alpha = c == hover ? 60 : 150;
		}
		ghostAndDoors(held);
		panel(sel, held);
		// the main area is drawn only when marked: every frame while up, so a drag shows as it goes
		int r = root.rectangle;
		if (r >= 0 && r < InterfaceList.rectangles) {
			InterfaceList.rectangleDirtySnapshot[r] = true;
			InterfaceList.rectangleRedraw[r] = true;
		}
	}

	/** The dragged room where it would go under the mouse (or a sent drop where it went), its meeting doors lit. */
	private static void ghostAndDoors(Room held) {
		int at = -1, turn = 0;
		Room r = null;
		if (held != null && hover >= 0 && rooms[hover] == null && building && fit(held, hover) >= 0) {
			r = held;
			at = hover;
			turn = fit(held, hover);
		} else if (sentFrom >= 0 && rooms[sentFrom] != null) {
			r = rooms[sentFrom];
			at = sentTo;
			turn = sentTurn;
		}
		ghost.hidden = r == null;
		for (Component m : meets) {
			m.hidden = true;
		}
		if (r == null) {
			return;
		}
		ghost.spriteId = view(VIEW_GHOST - VIEWS, r, specs[r.cell], pitch - 1, turn - r.turn);
		ghost.x = ghost.baseX = cellX(at);
		ghost.y = ghost.baseY = cellY(at);
		boolean[] doors = turned(r.exits, turn);
		for (int side = 0; side < 4; side++) {
			int n = beside(at, side);
			Room other = n < 0 || n == r.cell ? null : rooms[n];
			if (!doors[side] || other == null || !turned(other.exits, other.turn)[(side + 2) % 4]) {
				continue;
			}
			Component m = meets[side];
			int x = cellX(at), y = cellY(at), len = Math.max(12, pitch / 3), mid = (pitch - 1 - len) / 2;
			boolean across = side == 0 || side == 2;
			set(m, side == 0 ? x + pitch - 4 : side == 2 ? x - 3 : x + mid, side == 3 ? y - 3 : side == 1 ? y + pitch - 4 : y + mid,
				across ? 6 : len, across ? len : 6);
			m.hidden = false;
		}
	}

	/** The right panel: the room's name, icon and buttons, the line, the tabs. */
	private static void panel(int sel, Room held) {
		Room r = sel >= 0 ? rooms[sel] : null;
		nameText.text = JagString.of(r == null ? "---" : r.name);
		preview.hidden = r == null;
		if (r != null) {
			preview.spriteId = view(VIEW_PREVIEW - VIEWS, r, specs[r.cell], PREVIEW, 0);
		}
		String text;
		if (held != null && hover >= 0 && hover != held.cell && rooms[hover] == null) {
			text = !building ? line : fit(held, hover) >= 0 ? "Let go to move the " + held.name.toLowerCase() + " here." : reason(held, hover);
		} else if (said != null) {
			text = said;
		} else {
			text = line;
		}
		if (r != null && held == null) {
			text += "<br><col=c8b9a0>Furniture: " + r.built + " of " + r.spaces + " spaces built</col>";
		} else if (r == null) {
			text += "<br><br><col=c8b9a0>Rooms: " + rooms0.replace("/", " of ") + "</col>";
		}
		lineText.text = JagString.of(text);
		boolean editable = r != null && building;
		for (Component a : arrows) {
			a.alpha = editable ? 0 : 150;
		}
		for (java.util.Map.Entry<Integer, Component[]> e : buttons.entrySet()) {
			int id = e.getKey();
			Component face = e.getValue()[0], label = e.getValue()[1];
			Component hit = ui.all[id];
			boolean over = ui.over(hit);
			boolean on = id == MOVE || id == ROTATE || id == DELETE || id == TURN_CLOCKWISE || id == TURN_ANTICLOCKWISE ? editable
				: id != CANCEL || r != null;
			boolean tab = id == DUNGEON || id == GROUND || id == UPSTAIRS;
			boolean chosen = tab && floor == (id == DUNGEON ? 3 : id == GROUND ? 0 : 1) || id == MOVE && moving && r != null;
			if (tab) {
				face.spriteId = chosen ? FACE_TAB_ON : FACE_TAB;
			} else if (face.width == 89) {
				face.spriteId = chosen || over && on ? FACE_BUTTON_OVER : FACE_BUTTON;
			} else if (face.width == 80) {
				face.spriteId = over && on ? FACE_SMALL_OVER : FACE_SMALL;
			} else {
				face.spriteId = over && on ? FACE_ICON_OVER : FACE_ICON;
			}
			if (label != null) {
				label.color = tab ? (chosen ? WHITE : GREY) : on ? (over ? WHITE : ORANGE) : GREY;
			}
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
	}

	// ---- the drag ----

	/** A menu row chosen: a press on a room starts a drag (its Select still goes to the world). Never consumes it. */
	public static boolean doAction(int i) {
		int component = MiniMenu.intArgs2[i];
		if (ui == null || component >>> 16 != IFACE) {
			return false;
		}
		int child = component & 0xFFFF, op = (int) MiniMenu.keys[i];
		boolean room = child >= ROOM && child < ROOM + 64;
		if (child == TURN_ANTICLOCKWISE || room && op == 3) {
			turnWay = -1;
		} else if (child == TURN_CLOCKWISE || child == ROTATE || room && op == 2) {
			turnWay = 1;
		}
		if (child >= ROOM && child < ROOM + 64 && op == 1 && Mouse.pressedButton == 1) {
			press = child - ROOM;
			pressX = Mouse.clickX;
			pressY = Mouse.clickY;
			dragging = false;
			said = null;
		}
		return false;
	}

	/** In the game loop: the held room follows the mouse; let go on a space it fits, it goes there (the space's op 1). */
	public static void click() {
		if (!isOpen()) {
			press = -1;
			dragging = false;
			return;
		}
		if (press < 0) {
			hover = -1;
			return;
		}
		int mx = Mouse.lastMouseX, my = Mouse.lastMouseY;
		if (!dragging && (Math.abs(mx - pressX) > 3 || Math.abs(my - pressY) > 3)) {
			dragging = true;
		}
		hover = cellAt(mx, my);
		if (Mouse.pressedButton != 0) {
			return;
		}
		Room r = rooms[press];
		if (dragging && r != null && hover >= 0 && hover != press) {
			drop(r, hover);
		}
		press = -1;
		dragging = false;
		hover = -1;
	}

	private static void drop(Room r, int to) {
		if (!building) {
			said = line;
			return;
		}
		int turn = rooms[to] == null ? fit(r, to) : -1;
		if (turn < 0) {
			said = rooms[to] != null ? "There's already a room there." : reason(r, to);
			return;
		}
		ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, IFACE << 16 | SPACE + to);
		sentFrom = r.cell;
		sentTo = to;
		sentTurn = turn;
	}

	/** The grid cell at screen x, y, or -1. */
	static int cellAt(int x, int y) {
		int left = ui.screenX(grid) - 1, top = ui.screenY(grid) - 1;
		if (left < 0 || top < 0) {
			return -1;
		}
		int cx = (x - left) / pitch, row = (y - top) / pitch;
		if (x < left || y < top || cx >= an || row >= an) {
			return -1;
		}
		return (ax + cx) * 8 + ay + an - 1 - row;
	}

	// ---- the faces ----

	/**
	 * Room r drawn from above (its spec, size px, turned [quarters] more clockwise) under sprite VIEWS + slot, put in the
	 * sprite cache again when it changed or the cache let it go; OSRS's icon until the view can be drawn.
	 */
	static int view(int slot, Room r, String spec, int size, int quarters) {
		int doors = 0;
		boolean[] exits = turned(r.exits, r.turn);
		for (int side = 0; side < 4; side++) {
			doors |= exits[side] ? 1 << side : 0;
		}
		SoftwareSprite s = spec == null ? null : AcademyRoomView.get(spec + "#" + doors, size, quarters);
		if (s == null) {
			return face(r, r.turn + quarters & 3);
		}
		int id = VIEWS + slot;
		if (viewShown[slot] != s || Component.sprites.get(id) != viewPut[slot]) {
			viewShown[slot] = s;
			viewPut[slot] = GlRenderer.enabled ? new GlSprite(s) : s;
			Component.sprites.put(viewPut[slot], id);
		}
		return id;
	}

	/** Room r's icon turned [turn] quarters clockwise, with its doors (OSRS's icon's are cleared and drawn again). */
	static int face(Room r, int turn) {
		boolean known = r.icon >= FIRST_ICON && r.icon < FIRST_ICON + ICONS;
		int id = FACE_ROOM + (known ? r.icon - FIRST_ICON : ICONS) * 4 + turn;
		boolean[] doors = turned(r.exits, turn);
		AcademyOsrsUi.face(id, 32, 32, s -> room(s, known ? AcademyOsrsUi.piece(r.icon) : null, turn, doors));
		return id;
	}

	static void room(SoftwareSprite s, SoftwareSprite icon, int turn, boolean[] doors) {
		int n = 32;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				int v;
				if (icon == null) {
					v = x == 0 || y == 0 || x == n - 1 || y == n - 1 ? WALL : PLAIN;
				} else {
					int sx = x, sy = y; // the icon's pixel that turning puts here: (x, y) <- (y, n - 1 - x), turn times
					for (int k = 0; k < turn; k++) {
						int was = sx;
						sx = sy;
						sy = n - 1 - was;
					}
					v = sx < icon.width && sy < icon.height ? icon.pixels[sy * icon.width + sx] : 0;
				}
				s.pixels[y * n + x] = v;
			}
		}
		for (int side = 0; side < 4; side++) {
			for (int a = 12; a < 20; a++) {
				int inner = s.pixels[door(side, a, 2)];
				for (int d = 0; d < 2; d++) {
					s.pixels[door(side, a, d)] = doors[side] ? DOOR : d == 0 ? WALL : inner;
				}
			}
		}
	}

	/** The pixel index along side (0 east, 1 south, 2 west, 3 north) at a, d in from the edge. */
	private static int door(int side, int a, int d) {
		switch (side) {
			case 0:
				return a * 32 + 31 - d;
			case 1:
				return (31 - d) * 32 + a;
			case 2:
				return a * 32 + d;
			default:
				return d * 32 + a;
		}
	}

	private static void faces() {
		AcademyOsrsUi.face(FACE_WINDOW, W, H, s -> {
			AcademyOsrsUi.backing(s, 0);
			SoftwareSprite tile = AcademyOsrsUi.piece(1040);
			for (int y = 0; y < H; y += tile.height) {
				AcademyOsrsUi.tileX(s, tile, 0, DIVIDER, y, H);
			}
			for (int y = 0; y < H; y++) {
				for (int i = 0; i < STEEL.length; i++) {
					s.pixels[y * W + DIVIDER + i] = STEEL[i];
				}
			}
			for (int x = DIVIDER + STEEL.length; x < W; x++) {
				for (int i = 0; i < STEEL.length; i++) {
					s.pixels[(27 + i) * W + x] = STEEL[i];
				}
			}
			AcademyOsrsUi.frame(s);
		});
		AcademyOsrsUi.face(FACE_BUTTON, 89, 25, s -> AcademyOsrsUi.stoneButton(s, 929, 1040));
		AcademyOsrsUi.face(FACE_BUTTON_OVER, 89, 25, s -> AcademyOsrsUi.stoneButton(s, 921, 897));
		AcademyOsrsUi.face(FACE_SMALL, 80, 25, s -> AcademyOsrsUi.stoneButton(s, 929, 1040));
		AcademyOsrsUi.face(FACE_SMALL_OVER, 80, 25, s -> AcademyOsrsUi.stoneButton(s, 921, 897));
		AcademyOsrsUi.face(FACE_ICON, 25, 25, s -> AcademyOsrsUi.stoneButton(s, 929, 1040));
		AcademyOsrsUi.face(FACE_ICON_OVER, 25, 25, s -> AcademyOsrsUi.stoneButton(s, 921, 897));
		AcademyOsrsUi.face(FACE_TAB, 50, 20, s -> AcademyOsrsUi.stoneButton(s, 929, 1040));
		AcademyOsrsUi.face(FACE_TAB_ON, 50, 20, s -> {
			AcademyOsrsUi.stoneButton(s, 929, 1040);
			for (int i = 0; i < s.pixels.length; i++) { // OSRS's red tab: the stone face in red
				int v = s.pixels[i];
				if (v != 0) {
					int lum = ((v >> 16 & 0xff) + (v >> 8 & 0xff) + (v & 0xff)) / 3;
					s.pixels[i] = Math.min(255, lum * 2 + 40) << 16 | lum / 4 << 8 | lum / 4;
				}
			}
		});
		AcademyOsrsUi.face(FACE_PREVIEW, 68, 68, s -> {
			SoftwareSprite tile = AcademyOsrsUi.piece(1040);
			for (int y = 0; y < 68; y += tile.height) {
				AcademyOsrsUi.tileX(s, tile, 0, 68, y, 68);
			}
			for (int k = 0; k < 68; k++) { // OSRS's box: a black rule outside a 0x303030 one
				for (int d = 0; d < 2; d++) {
					int c = d == 0 ? 0x000001 : 0x303030;
					s.pixels[d * 68 + k] = s.pixels[(67 - d) * 68 + k] = s.pixels[k * 68 + d] = s.pixels[k * 68 + 67 - d] = c;
				}
			}
		});
	}

	private AcademyHouseViewer() {
	}
}
