package rt4;

/**
 * academy: OSRS's looting bag Check (its interface 81), drawn on 530's unused 769 (TUTORIAL2_TEXT, whose own components are
 * dropped) in the inventory's place when the world opens it (the server's content.collectors.LootingBagInterface). As OSRS's:
 * the steel window titled Looting bag with its close button, the bag's slots four to a row in a light inset box, and
 * their value under them. The box shows 28 slots; a bag of the larger tiers (the server's content.slayer.Gear's LOOTING_BAG at
 * tier 2 and up) holds 56, or 84 at the third where the world says so, and its grid scrolls by OSRS's scrollbar beside the box, as the toolbelt's list does. Layout measured from the OSRS wiki's screenshot (Looting_bag_storage_interface.png, 204 x
 * 275 with the frame), fitted to 530's 190 x 261 side panel.
 *
 * The world sends the contents as one container (KEY) and the value line as the text VALUE.
 */
public final class AcademyLootingBag {
	public static final int IFACE = 769;
	// the components the world handles or fills in (the server's content.collectors.LootingBagInterface)
	static final int CLOSE = 10, VALUE = 11, CELL = 12, CELLS = 84, SHOWN = 28;
	private static final int START = CELL + CELLS, KEY = 769;
	static final int W = 190, H = 261;
	// the box, its scrollbar on its right, and the grid in a layer inside the box that shows SHOWN slots and scrolls
	static final int BAR_W = 16, BAR_X = W - 10 - BAR_W;
	private static final int BOX_X = 10, BOX_Y = 27, BOX_W = BAR_X - 2 - BOX_X, BOX_H = 214;
	static final int GRID_X = BOX_X + 2, GRID_Y = 29, GRID_DX = 37, GRID_DY = 30;
	static final int LIST_W = BOX_W - 4, LIST_H = SHOWN / 4 * GRID_DY;
	private static final int LOOTING_BAG_GEAR = 6; // its place in the server's Gear order (AcademyObjIcons.VARP)
	private static final int FACE_WINDOW = 29930, CLOSE_X = 831;
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;

	private static AcademyOsrsUi ui;
	private static Component root, list, closeFace;
	private static Component[] bar; // track, thumb middle, top, bottom, up arrow, down arrow
	private static int scroll, drag = -1;
	private static long handledClick;
	private static final Component[] items = new Component[CELLS];

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, CELLS + 16);
		build();
		ui.finish();
	}

	private static void build() {
		root = ui.layer(null, 0, 0, W, H);
		ui.anchor(ui.sprite(root, FACE_WINDOW, 0, 0, W, H));
		Component win = ui.layer(root, 0, 0, W, H);
		ui.text(win, 0, 5, W, 22, Sprites.b12FullId, AcademyOsrsUi.ORANGE, 1).text = JagString.of("Looting bag");
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(CLOSE_X), W - 26, 8, 16, 16);
		ui.hit(CLOSE, win, W - 28, 6, 20, 20, "Close");
		list = ui.layer(win, GRID_X, GRID_Y, LIST_W, LIST_H);
		for (int i = 0; i < CELLS; i++) {
			int x = cellX(i), y = cellY(i);
			items[i] = ui.item(list, x, y);
			ui.hit(CELL + i, list, x, y, 36, 32, "Examine");
		}
		bar = scrollbar(win, BAR_X, BOX_Y, BOX_H);
		Component value = ui.make(VALUE, win, 4, 0, H - 20, W, 16);
		value.font = Sprites.p12FullId;
		value.color = AcademyOsrsUi.ORANGE;
		value.halign = 1;
		value.valign = 1;
		value.shadowed = true;
		value.text = JagString.of("");
	}

	/** A slot's place in the grid's layer. */
	static int cellX(int slot) {
		return slot % 4 * GRID_DX;
	}

	static int cellY(int slot) {
		return slot / 4 * GRID_DY;
	}

	/** OSRS's scrollbar at x, y, h high: the track, the thumb's middle, top and bottom, the arrows. */
	private static Component[] scrollbar(Component parent, int x, int y, int h) {
		Component track = ui.sprite(parent, AcademyOsrsUi.osrs(TRACK), x, y + 16, BAR_W, h - 32);
		track.spriteTiling = true;
		Component middle = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_MIDDLE), x, y + 16, BAR_W, h - 32);
		middle.spriteTiling = true;
		Component top = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_TOP), x, y + 16, BAR_W, 5);
		Component bottom = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_BOTTOM), x, y + h - 21, BAR_W, 5);
		Component up = ui.sprite(parent, AcademyOsrsUi.osrs(UP), x, y, BAR_W, 16);
		Component down = ui.sprite(parent, AcademyOsrsUi.osrs(DOWN), x, y + h - 16, BAR_W, 16);
		return new Component[] {track, middle, top, bottom, up, down};
	}

	/**
	 * The bag's slots at its tier: 28, 56 from the second tier, and 84 from the third where the world's container has a slot
	 * for each (the server's Collectors.lootSlots: only where looting is by hand).
	 */
	static int slots(int gearVarp, int sent) {
		int tier = gearVarp >>> (LOOTING_BAG_GEAR * AcademyObjIcons.BITS) & 7;
		return tier >= 3 && sent > 2 * SHOWN ? CELLS : tier >= 2 ? 2 * SHOWN : SHOWN;
	}

	/** How many slots the world's container has. */
	private static int sent() {
		Inv inv = (Inv) Inv.objectContainerCache.get(KEY);
		return inv == null ? 0 : inv.objectIds.length;
	}

	private static int contentH() {
		return slots(VarpDomain.varp[AcademyObjIcons.VARP], sent()) / 4 * GRID_DY;
	}

	/** The grid scrolled to its place, and the thumb. */
	private static void scrollGrid() {
		int contentH = contentH();
		scroll = Math.max(0, Math.min(scroll, contentH - LIST_H));
		list.scrollY = scroll;
		list.scrollMaxV = Math.max(contentH, LIST_H);
		int track = BOX_H - 32, y0 = bar[0].y;
		int th = contentH <= LIST_H ? track : Math.max(10, track * LIST_H / contentH);
		int ty = contentH <= LIST_H ? y0 : y0 + scroll * (track - th) / (contentH - LIST_H);
		bar[1].y = bar[1].baseY = ty;
		bar[1].height = bar[1].baseHeight = th;
		bar[2].y = bar[2].baseY = ty;
		bar[3].y = bar[3].baseY = ty + th - 5;
	}

	/** Where the window is on screen: without it the wheel, the scrollbar and the slots past the first 28 are out of reach. */
	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll the grid. */
	public static void click() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		int contentH = contentH();
		if (MouseWheel.wheelRotation != 0 && (ui.over(list) || ui.over(bar[0]))) {
			scroll += MouseWheel.wheelRotation * GRID_DY;
			AcademyZoom.consumed = true;
		}
		if (drag >= 0) {
			if (Mouse.pressedButton == 0) {
				drag = -1;
			} else {
				int free = bar[0].height - bar[1].height, along = Mouse.lastMouseY - drag - ui.screenY(bar[0]);
				if (free > 0 && contentH > LIST_H && ui.screenY(bar[0]) >= 0) {
					scroll = along * (contentH - LIST_H) / free;
				}
			}
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		int mx = Mouse.clickX, my = Mouse.clickY;
		if (ui.at(bar[4], mx, my)) {
			scroll -= GRID_DY;
		} else if (ui.at(bar[5], mx, my)) {
			scroll += GRID_DY;
		} else if (ui.at(bar[1], mx, my)) {
			drag = my - ui.screenY(bar[1]);
		} else if (ui.at(bar[0], mx, my)) {
			scroll += my < ui.screenY(bar[1]) ? -LIST_H : LIST_H;
		} else {
			return;
		}
		handledClick = Mouse.clickTime;
	}

	/** Every frame the window is up: the bag's items from the world's container. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		AcademyOsrsUi.face(FACE_WINDOW, W, H, AcademyLootingBag::window);
		for (int i = 0; i < CELLS; i++) {
			int obj = Inv.getItemType(KEY, i);
			Component item = items[i], hit = ui.all[CELL + i];
			item.objId = obj;
			item.objCount = Inv.getItemCount(KEY, i);
			item.hidden = hit.hidden = obj < 0;
			if (obj >= 0) {
				hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(obj));
			}
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
		scrollGrid();
		// the tab area is drawn only when marked: every frame while up, so the scroll shows (as the toolbelt's)
		int r = root.rectangle;
		if (r >= 0 && r < InterfaceList.rectangles) {
			InterfaceList.rectangleDirtySnapshot[r] = true;
			InterfaceList.rectangleRedraw[r] = true;
		}
	}

	/** The steel window, no rule under the title, and the light inset box the items sit in. */
	private static void window(SoftwareSprite s) {
		AcademyOsrsUi.window(s, 0, 0, W); // a rule from W to W - W: none
		AcademyRunePouchWindow.inset(s, BOX_X, BOX_Y, BOX_W, BOX_H);
	}

	private AcademyLootingBag() {
	}
}
