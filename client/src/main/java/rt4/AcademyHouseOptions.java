package rt4;

/**
 * academy: OSRS's House Options (Settings > House Options) over 530's house options tab (398), which the Options tab's
 * House Options button opens: the title and close button; OSRS's Viewer button (AcademyHouseViewer); Building mode On/Off, Teleport inside On/Off and Doors
 * Closed/Open/Off, the chosen one pressed in; Expel guests, Leave house, Call servant and Rearrange rooms (the world
 * offers the room he stands in to turn or move); and the world's room count and house value. The world (the server's content.poh.HouseOptions) handles the buttons by the ids here and sets VARP: BUILD
 * while its owner stands in his house in building mode, TELEPORT_INSIDE, the doors at DOORS_SHIFT and HANDLED. Without
 * HANDLED (an older world) 398 shows as 530 drew it.
 *
 * In building mode the house's hotspots and furniture also get Build and Remove as their left click (firstOption):
 * 530 puts a loc's fifth op, which those are, under Walk here.
 */
public final class AcademyHouseOptions {
	static final int IFACE = 398, VARP = 3418, BUILD = 1, TELEPORT_INSIDE = 2, DOORS_SHIFT = 2, HANDLED = 16;
	// the components the world handles or fills (the server's content.poh.HouseOptions), after 398's own 24
	static final int TELEPORT_ON = 30, TELEPORT_OFF = 31, DOORS_CLOSED = 32, CALL_SERVANT = 35, ROOMS_TEXT = 36, VALUE_TEXT = 37;
	static final int BUILD_ON = 38, BUILD_OFF = 39, EXPEL = 40, LEAVE = 41, CLOSE = 42, REARRANGE = 43, VIEWER = 44, START = 30;
	static final int W = 190, H = 266; // the side panel shows 266 of it: every row fits above the tab icons
	private static final int ORANGE = 0xff981f, CLOSE_X = 831, BACKING = 297, RAISED = 929, PRESSED = 921, FILL = 1040;
	// faces made here: a small button raised and pressed, a Doors button raised and pressed, a wide button, the Viewer's
	private static final int FACE_SMALL = 29600, FACE_DOOR = 29602, FACE_WIDE = 29604, FACE_VIEWER = 29606;
	private static final int VIEWER_ICON = 678, VIEWER_H = 30; // OSRS's house icon on its Viewer button
	private static final int SMALL_W = 36, DOOR_W = 38, BUTTON_H = 20, WIDE_W = W - 16, WIDE_H = 22;

	private static AcademyOsrsUi panel;
	private static Component root;
	/** The pressable buttons' faces, by the id of their hit: Building mode, Teleport inside and Doors. */
	private static final java.util.Map<Integer, Component> faces = new java.util.HashMap<>();

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != IFACE || old == null || old.length > START) {
			return;
		}
		panel = new AcademyOsrsUi(IFACE, old, START, 70);
		build();
		panel.finish();
	}

	private static void build() {
		AcademyOsrsUi ui = panel;
		faces.clear();
		// the hits and the world's texts take the ids the world knows; the window's own parts follow them
		Component[] hits = new Component[VIEWER - START + 1];
		for (int i = START; i <= VIEWER; i++) {
			hits[i - START] = ui.make(i, null, 0, 0, 0, 0, 0);
		}
		root = ui.layer(null, 0, 0, W, H);
		for (Component c : hits) {
			c.overlayer = root.id;
		}
		Component back = ui.sprite(root, AcademyOsrsUi.osrs(BACKING), 0, 0, W, H);
		back.spriteTiling = true;
		Component front = ui.layer(root, 0, 0, W, H);
		ui.text(front, 0, 3, W, 18, Sprites.b12FullId, ORANGE, 1).text = JagString.of("House Options");
		ui.sprite(front, AcademyOsrsUi.osrs(CLOSE_X), W - 20, 4, 16, 16);
		place(CLOSE, W - 20, 4, 16, 16, "Close");

		int y = 30;
		ui.sprite(front, FACE_VIEWER, 8, y, WIDE_W, VIEWER_H);
		ui.sprite(front, AcademyOsrsUi.osrs(VIEWER_ICON), 12, y + 2, 52, 26); // OSRS's 64 x 32 icon, scaled to the button
		ui.text(front, 66, y, WIDE_W - 66, VIEWER_H, Sprites.b12FullId, ORANGE, 0).text = JagString.of("Viewer");
		place(VIEWER, 8, y, WIDE_W, VIEWER_H, "Viewer");
		y += VIEWER_H + 4;
		label(front, "Building mode:", y);
		button(front, BUILD_ON, "On", FACE_SMALL, W - 8 - 2 * SMALL_W - 4, y, SMALL_W, "Turn building mode on");
		button(front, BUILD_OFF, "Off", FACE_SMALL, W - 8 - SMALL_W, y, SMALL_W, "Turn building mode off");
		y += 24;
		label(front, "Teleport inside:", y);
		button(front, TELEPORT_ON, "On", FACE_SMALL, W - 8 - 2 * SMALL_W - 4, y, SMALL_W, "Teleport inside");
		button(front, TELEPORT_OFF, "Off", FACE_SMALL, W - 8 - SMALL_W, y, SMALL_W, "Teleport to the portal");
		y += 24;
		label(front, "Doors:", y);
		String[] doors = {"Closed", "Open", "Off"};
		for (int i = 0; i < doors.length; i++) {
			button(front, DOORS_CLOSED + i, doors[i], FACE_DOOR, W - 8 - (3 - i) * (DOOR_W + 2) + 2, y, DOOR_W, "Doors " + doors[i].toLowerCase());
		}
		y += 26;
		int[] wide = {EXPEL, LEAVE, CALL_SERVANT, REARRANGE};
		String[] names = {"Expel guests", "Leave house", "Call servant", "Rearrange rooms"};
		for (int i = 0; i < wide.length; i++, y += WIDE_H + 3) {
			ui.sprite(front, FACE_WIDE, 8, y, WIDE_W, WIDE_H);
			ui.text(front, 8, y, WIDE_W, WIDE_H, Sprites.p12FullId, ORANGE, 1).text = JagString.of(names[i]);
			place(wide[i], 8, y, WIDE_W, WIDE_H, names[i]);
		}
		y += 2;
		world(ROOMS_TEXT, front, y);
		world(VALUE_TEXT, front, y + 13);
	}

	private static void label(Component parent, String text, int y) {
		panel.text(parent, 8, y, 90, BUTTON_H, Sprites.p12FullId, ORANGE, 0).text = JagString.of(text);
	}

	/** A pressable button: its face (pressed in while chosen, update()), its label and its hit. */
	private static void button(Component parent, int id, String text, int face, int x, int y, int w, String op) {
		faces.put(id, panel.sprite(parent, face, x, y, w, BUTTON_H));
		panel.text(parent, x, y, w, BUTTON_H, Sprites.p11FullId, ORANGE, 1).text = JagString.of(text);
		place(id, x, y, w, BUTTON_H, op);
	}

	/** One of the hits made first (build()), put where its button is, with its op. */
	private static void place(int id, int x, int y, int w, int h, String op) {
		Component c = panel.all[id];
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		AcademyOsrsUi.setOps(c, op);
	}

	/** A line of the world's text (ROOMS_TEXT, VALUE_TEXT), moved into the window under the buttons. */
	private static void world(int id, Component parent, int y) {
		Component c = panel.all[id];
		c.type = 4;
		c.overlayer = parent.id;
		c.baseX = c.x = 8;
		c.baseY = c.y = y;
		c.baseWidth = c.width = W - 16;
		c.baseHeight = c.height = 13;
		c.font = Sprites.p11FullId;
		c.color = ORANGE;
		c.halign = 1;
		c.valign = 1;
		c.shadowed = true;
		c.text = JagString.of("");
	}

	/** Every frame: the academy window or 530's, and which of each pair of buttons is pressed in. */
	public static void update() {
		if (panel == null || InterfaceList.components[IFACE] != panel.all) {
			return;
		}
		int v = VarpDomain.varp[VARP];
		boolean on = (v & HANDLED) != 0;
		panel.show(root, on);
		if (!on) {
			return;
		}
		AcademyOsrsUi.face(FACE_SMALL, SMALL_W, BUTTON_H, s -> AcademyOsrsUi.stoneButton(s, RAISED, FILL));
		AcademyOsrsUi.face(FACE_SMALL + 1, SMALL_W, BUTTON_H, s -> AcademyOsrsUi.stoneButton(s, PRESSED, FILL));
		AcademyOsrsUi.face(FACE_DOOR, DOOR_W, BUTTON_H, s -> AcademyOsrsUi.stoneButton(s, RAISED, FILL));
		AcademyOsrsUi.face(FACE_DOOR + 1, DOOR_W, BUTTON_H, s -> AcademyOsrsUi.stoneButton(s, PRESSED, FILL));
		AcademyOsrsUi.face(FACE_WIDE, WIDE_W, WIDE_H, s -> AcademyOsrsUi.stoneButton(s, RAISED, FILL));
		AcademyOsrsUi.face(FACE_VIEWER, WIDE_W, VIEWER_H, s -> AcademyOsrsUi.stoneButton(s, RAISED, FILL));
		for (java.util.Map.Entry<Integer, Component> e : faces.entrySet()) {
			Component face = e.getValue();
			int base = face.width == DOOR_W ? FACE_DOOR : FACE_SMALL;
			face.spriteId = base + (pressed(e.getKey(), v) ? 1 : 0);
		}
		// the tab area is drawn only when marked: every frame while up, so a setting's change shows
		int r = root.rectangle;
		if (r >= 0 && r < InterfaceList.rectangles) {
			InterfaceList.rectangleDirtySnapshot[r] = true;
			InterfaceList.rectangleRedraw[r] = true;
		}
	}

	/** Whether the button the world knows as id is pressed in, by the world's VARP v. */
	static boolean pressed(int id, int v) {
		switch (id) {
			case BUILD_ON:
				return (v & BUILD) != 0;
			case BUILD_OFF:
				return (v & BUILD) == 0;
			case TELEPORT_ON:
				return (v & TELEPORT_INSIDE) != 0;
			case TELEPORT_OFF:
				return (v & TELEPORT_INSIDE) == 0;
			default:
				return id >= DOORS_CLOSED && id <= DOORS_CLOSED + 2 && (v >>> DOORS_SHIFT & 3) == id - DOORS_CLOSED;
		}
	}

	// ---- Build and Remove first in building mode ----

	/** After the menu's sort (AcademyMenu): in building mode, the hovered loc's Build or Remove becomes the left click. */
	static void firstOption() {
		if ((VarpDomain.varp[VARP] & BUILD) == 0) {
			return;
		}
		String[] ops = new String[MiniMenu.size];
		for (int i = 0; i < ops.length; i++) {
			ops[i] = MiniMenu.ops[i] == null ? null : MiniMenu.ops[i].toString();
		}
		AcademyMenu.promote(firstOption(ops, MiniMenu.actions, MiniMenu.keys, MiniMenu.size));
	}

	/**
	 * The entry to make the left click, or -1: the topmost loc's (the last loc entry; a loc's entries share its pick
	 * key) Build or Remove, wherever the sort put it.
	 */
	static int firstOption(String[] ops, short[] actions, long[] keys, int size) {
		int top = -1;
		for (int i = size - 1; i >= 0 && top < 0; i--) {
			if (locOp(actions[i])) {
				top = i;
			}
		}
		if (top < 0) {
			return -1;
		}
		for (int i = top; i >= 0; i--) {
			if (locOp(actions[i]) && keys[i] == keys[top] && ("Build".equalsIgnoreCase(ops[i]) || "Remove".equalsIgnoreCase(ops[i]))) {
				return i == size - 1 ? -1 : i;
			}
		}
		return -1;
	}

	/** A loc's ops 1-5 (MiniMenu's 42, 50, 49, 46 and 1001, 2000 more when sorted low). */
	private static boolean locOp(short action) {
		int a = action >= 2000 ? action - 2000 : action;
		return a == 42 || a == 50 || a == 49 || a == 46 || a == 1001;
	}

	private AcademyHouseOptions() {
	}
}
