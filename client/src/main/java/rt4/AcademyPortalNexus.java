package rt4;

/**
 * academy: OSRS's Portal Nexus windows (its interfaces 17, Teleport Menu, and 19, Configuration), drawn on 530's unused
 * 770 (an unnamed one-component interface, its component dropped) when the world opens it (the server's content.poh.PortalNexus).
 * Layout and colours are measured from the OSRS wiki's screenshots (492 x 314, centred in the main area):
 *
 * - Teleport Menu: the steel window titled Portal Nexus; on the left the slots in a black-ruled list, rows striped,
 *   each the spell's icon (OSRS's sprite, the nexus struct's param 675) and "key: name", keyed 1-9 then A-Z (a key or
 *   a click teleports, or scries in Scry Mode); on the right the nexus model, and the Teleport
 *   Mode / Scry Mode radio buttons in a raised box.
 * - Configuration: Available n/total and Slots n/cap over their lists, << and >> between them (take out, add), the
 *   Left-click tick and >> to the right panel, which names the left-click teleport over the model, and Close. Adding
 *   or taking out asks first in OSRS's dimmed confirm box: the runes it costs as items, Confirm and Cancel.
 *
 * The world sends everything as one hidden text (DATA): fields split by '|' (see the server's PortalNexus.data). Clicks go
 * to the world as components; selection, the confirm and the left click come back in the text.
 */
public final class AcademyPortalNexus {
	public static final int IFACE = 770;
	// the components the world handles or fills in (the server's content.poh.PortalNexus)
	static final int CLOSE = 1, DATA = 2, TELEPORT_MODE = 3, SCRY_MODE = 4, ADD = 5, REMOVE = 6, LEFT_CLICK = 7, DONE = 8,
		CONFIRM = 9, CANCEL = 10, SET_LEFT = 11, LAST = 12, ROW = 20, AVAILABLE = 61, SLOT = 102, ROWS = 41;
	private static final int START = SLOT + ROWS;
	static final int W = 492, H = 314, X0 = (512 - W) / 2, Y0 = (334 - H) / 2;
	private static final String KEYS = "123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, STRIPE_A = 0x483f33, STRIPE_B = 0x40382d, BACK = 0x494034;
	private static final int FACE_TELEPORT = 29960, FACE_CONFIG = 29961, FACE_BUTTON = 29962, FACE_BUTTON_OVER = 29963, FACE_MODES = 29964;
	private static final int CLOSE_X = 831, RADIO_OFF = 1211, RADIO_ON = 1213, CHECK_OFF = 1215, CHECK_ON = 1217;
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	private static final int BAR_W = 16;

	/** A scrolled list: its box (left, top, width with the scrollbar, height inside the rules) and rows. */
	static final class ListBox {
		final int x, y, w, h, rowH, first;
		Component layer;
		Component[] bar, stripes = new Component[ROWS], icons = new Component[ROWS], texts = new Component[ROWS], grips = new Component[ROWS];
		int scroll, contentH, drag = -1;

		ListBox(int x, int y, int w, int h, int rowH, int first) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.rowH = rowH;
			this.first = first;
		}
	}

	static AcademyOsrsUi ui;
	static Component root, back, teleport, config, closeFace, model, modelConfig, leftName, overlay, confirmText, availHeader, slotsHeader;
	static Component last, teleportRadio, scryRadio, check, confirmFace, cancelFace, doneFace;
	static final Component[] costs = new Component[4];
	static final ListBox tele = new ListBox(31, 49, 262, 244, 24, ROW);
	static final ListBox avail = new ListBox(16, 81, 128, 215, 18, AVAILABLE);
	static final ListBox slots = new ListBox(177, 81, 138, 215, 18, SLOT);
	private static String laidOut = "";
	private static String[] fields = new String[0];
	private static String[] slotNames = new String[0];
	private static long handledClick;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		if (id != IFACE || InterfaceList.components[id] == null) {
			return;
		}
		ui = new AcademyOsrsUi(IFACE, new Component[0], START, 600);
		build();
		ui.finish();
		laidOut = "";
	}

	private static void build() {
		root = ui.layer(null, 0, 0, 512, 334);
		back = ui.sprite(root, FACE_TELEPORT, X0, Y0, W, H);
		ui.anchor(back);
		Component win = ui.layer(root, X0, Y0, W, H);
		Component title = ui.text(win, 0, 6, W, 20, Sprites.b12FullId, ORANGE, 1);
		title.text = JagString.of("Portal Nexus");
		closeFace = ui.sprite(win, AcademyOsrsUi.osrs(CLOSE_X), W - 26, 8, 16, 16);
		ui.hit(CLOSE, win, W - 28, 6, 20, 20, "Close");
		Component text = ui.make(DATA, win, 4, 0, 0, 0, 0);
		text.hidden = true;
		text.text = JagString.of("");

		teleport = ui.layer(win, 0, 0, W, H);
		list(teleport, tele, true);
		model = model(teleport, 300, 140, 176, 120, 2500);
		last = ui.text(teleport, 304, 48, 170, 36, Sprites.p12FullId, ORANGE, 1);
		last.hidden = ui.hit(LAST, teleport, 304, 48, 170, 36, "Last destination").hidden = true;
		ui.sprite(teleport, FACE_MODES, 327, 229, 144, 66);
		teleportRadio = ui.sprite(teleport, AcademyOsrsUi.osrs(RADIO_ON), 339, 236, 16, 16);
		ui.text(teleport, 356, 233, 112, 22, Sprites.p12FullId, ORANGE, 1).text = JagString.of("Teleport Mode");
		ui.hit(TELEPORT_MODE, teleport, 335, 233, 132, 22, "Teleport Mode");
		scryRadio = ui.sprite(teleport, AcademyOsrsUi.osrs(RADIO_OFF), 339, 262, 16, 16);
		ui.text(teleport, 356, 259, 112, 22, Sprites.p12FullId, ORANGE, 1).text = JagString.of("Scry Mode");
		ui.hit(SCRY_MODE, teleport, 335, 259, 132, 22, "Scry Mode");

		config = ui.layer(win, 0, 0, W, H);
		availHeader = ui.text(config, 15, 50, 130, 18, Sprites.p12FullId, ORANGE, 1);
		slotsHeader = ui.text(config, 176, 50, 140, 18, Sprites.p12FullId, ORANGE, 1);
		list(config, avail, false);
		list(config, slots, false);
		Component arrows = ui.text(config, 145, 129, 32, 32, Sprites.b12FullId, ORANGE, 1);
		arrows.text = JagString.of("<lt><lt><br><gt><gt>");
		ui.hit(REMOVE, config, 145, 129, 32, 16, "Remove");
		ui.hit(ADD, config, 145, 145, 32, 16, "Add");
		Component right = ui.text(config, 316, 112, 26, 32, Sprites.b12FullId, ORANGE, 1);
		right.text = JagString.of("<gt><gt>");
		ui.hit(SET_LEFT, config, 316, 112, 26, 32, "Set left-click");
		check = ui.sprite(config, AcademyOsrsUi.osrs(CHECK_OFF), 368, 51, 16, 16);
		ui.text(config, 386, 50, 70, 18, Sprites.p12FullId, ORANGE, 0).text = JagString.of("Left-click");
		ui.hit(LEFT_CLICK, config, 366, 49, 92, 20, "Toggle left-click");
		leftName = ui.text(config, 344, 98, 134, 20, Sprites.b12FullId, ORANGE, 1);
		modelConfig = model(config, 344, 200, 134, 80, 2700);
		doneFace = ui.sprite(config, FACE_BUTTON, 351, 263, 120, 26);
		ui.text(config, 351, 263, 120, 26, Sprites.p12FullId, ORANGE, 1).text = JagString.of("Close");
		ui.hit(DONE, config, 351, 263, 120, 26, "Close");

		// OSRS's confirm: the window dimmed, the cost's runes as items, Confirm and Cancel
		overlay = ui.layer(win, 0, 0, W, H);
		Component dim = ui.rect(overlay, 4, 30, W - 8, H - 34, 0);
		dim.alpha = 128;
		confirmText = ui.text(overlay, 20, 50, W - 40, 40, Sprites.b12FullId, ORANGE, 1);
		for (int i = 0; i < costs.length; i++) {
			costs[i] = ui.item(overlay, 0, 130);
		}
		confirmFace = ui.sprite(overlay, FACE_BUTTON, W / 2 - 70 - 60, H - 64, 120, 30);
		ui.text(overlay, W / 2 - 130, H - 64, 120, 30, Sprites.p12FullId, ORANGE, 1).text = JagString.of("Confirm");
		ui.hit(CONFIRM, overlay, W / 2 - 130, H - 64, 120, 30, "Confirm");
		cancelFace = ui.sprite(overlay, FACE_BUTTON, W / 2 + 10, H - 64, 120, 30);
		ui.text(overlay, W / 2 + 10, H - 64, 120, 30, Sprites.p12FullId, ORANGE, 1).text = JagString.of("Cancel");
		ui.hit(CANCEL, overlay, W / 2 + 10, H - 64, 120, 30, "Cancel");
	}

	/** A model component: the nexus's, still, as OSRS's windows show it (no seq on their model); the world names the tier's model. */
	private static Component model(Component parent, int x, int y, int w, int h, int zoom) {
		Component c = ui.make(ui.next, parent, 6, x, y, w, h);
		c.modelType = 1;
		c.modelId = -1;
		c.modelZoom = zoom;
		c.modelXAngle = 160;
		c.modelYAngle = 0;
		return c;
	}

	/** A list's rows (stripe, icon or grip, text, the world's hit) in a scrolled layer, and its scrollbar. */
	private static void list(Component parent, ListBox l, boolean icons) {
		l.layer = ui.layer(parent, l.x, l.y, l.w - BAR_W, l.h);
		for (int i = 0; i < ROWS; i++) {
			int y = i * l.rowH;
			l.stripes[i] = ui.rect(l.layer, 0, y, l.w - BAR_W, l.rowH, i % 2 == 0 ? STRIPE_A : STRIPE_B);
			if (icons) {
				l.icons[i] = ui.sprite(l.layer, -1, 2, y, 24, 24);
			} else {
				l.grips[i] = ui.text(l.layer, 2, y, 8, l.rowH, Sprites.p11FullId, 0x8a7c5e, 0);
				l.grips[i].text = JagString.of("::");
			}
			l.texts[i] = ui.text(l.layer, icons ? 31 : 12, y, l.w - BAR_W - (icons ? 33 : 14), l.rowH, Sprites.p12FullId, ORANGE, 0);
			ui.hit(l.first + i, l.layer, 0, y, l.w - BAR_W, l.rowH, icons ? "Teleport" : "Select");
		}
		int bx = l.x + l.w - BAR_W;
		Component track = ui.sprite(parent, AcademyOsrsUi.osrs(TRACK), bx, l.y + 16, BAR_W, l.h - 32);
		track.spriteTiling = true;
		Component middle = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_MIDDLE), bx, l.y + 16, BAR_W, l.h - 32);
		middle.spriteTiling = true;
		Component top = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_TOP), bx, l.y + 16, BAR_W, 5);
		Component bottom = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_BOTTOM), bx, l.y + l.h - 21, BAR_W, 5);
		Component up = ui.sprite(parent, AcademyOsrsUi.osrs(UP), bx, l.y, BAR_W, 16);
		Component down = ui.sprite(parent, AcademyOsrsUi.osrs(DOWN), bx, l.y + l.h - 16, BAR_W, 16);
		l.bar = new Component[] {track, middle, top, bottom, up, down};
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

	private static String field(int i) {
		return i < fields.length ? fields[i] : "";
	}

	/** Every frame the window is up: laid out from the world's text, the hovered faces and scrolls. */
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
		boolean configMode = field(0).equals("C");
		for (ListBox l : configMode ? new ListBox[] {avail, slots} : new ListBox[] {tele}) {
			scroll(l);
			for (int i = 0; i < ROWS; i++) {
				Component hit = ui.all[l.first + i];
				if (!hit.hidden && !selected(l, i)) {
					l.texts[i].color = ui.over(hit) ? WHITE : ORANGE;
				}
			}
		}
		closeFace.spriteId = AcademyOsrsUi.osrs(ui.over(ui.all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
		doneFace.spriteId = ui.over(ui.all[DONE]) ? FACE_BUTTON_OVER : FACE_BUTTON;
		confirmFace.spriteId = ui.over(ui.all[CONFIRM]) ? FACE_BUTTON_OVER : FACE_BUTTON;
		cancelFace.spriteId = ui.over(ui.all[CANCEL]) ? FACE_BUTTON_OVER : FACE_BUTTON;
	}

	private static boolean selected(ListBox l, int i) {
		String sel = field(5);
		return !sel.isEmpty() && (l == avail && sel.charAt(0) == 'a' || l == slots && sel.charAt(0) == 's') && sel.substring(1).equals(String.valueOf(i));
	}

	/** The window from the world's text (the server's PortalNexus.data). */
	static void layout(String text) {
		fields = text.split("\\|", -1);
		boolean configMode = field(0).equals("C");
		back.spriteId = configMode ? FACE_CONFIG : FACE_TELEPORT;
		teleport.hidden = configMode;
		config.hidden = !configMode;
		int modelId = parse(field(1), -1);
		model.modelId = modelConfig.modelId = modelId;
		String cap = field(2), left = field(3);
		String[] available = entries(field(7)), inSlots = entries(field(8));
		slotNames = new String[inSlots.length];
		for (int i = 0; i < inSlots.length; i++) {
			slotNames[i] = inSlots[i].split("~", 2)[1];
		}
		boolean scry = field(4).equals("1");
		String previous = field(10);
		last.hidden = ui.all[LAST].hidden = configMode || scry || previous.isEmpty();
		last.text = JagString.of("Last destination<br><col=ffffff><u>" + previous + "</u></col>");
		AcademyOsrsUi.setOps(ui.all[LAST], "Teleport to " + previous);
		teleportRadio.spriteId = AcademyOsrsUi.osrs(scry ? RADIO_OFF : RADIO_ON);
		scryRadio.spriteId = AcademyOsrsUi.osrs(scry ? RADIO_ON : RADIO_OFF);
		fill(tele, inSlots, true);
		fill(avail, available, false);
		fill(slots, inSlots, false);
		availHeader.text = JagString.of("Available " + available.length + "/" + field(9));
		slotsHeader.text = JagString.of("Slots " + inSlots.length + "/" + cap);
		leftName.text = JagString.of(left.isEmpty() ? "None set" : left);
		String sel = field(5);
		boolean leftSelected = sel.startsWith("s") && parse(sel.substring(1), -1) >= 0 && parse(sel.substring(1), -1) < slotNames.length
			&& slotNames[parse(sel.substring(1), -1)].equals(left);
		check.spriteId = AcademyOsrsUi.osrs(leftSelected ? CHECK_ON : CHECK_OFF);
		String confirm = field(6);
		overlay.hidden = confirm.isEmpty();
		for (Component c : costs) {
			c.hidden = true;
		}
		if (confirm.startsWith("add:")) {
			confirmText.text = JagString.of("These changes to your portal nexus will cost:");
			String[] runes = confirm.substring(4).split(",");
			int n = Math.min(runes.length, costs.length), x0 = W / 2 - n * 22;
			for (int i = 0; i < n; i++) {
				String[] r = runes[i].split("\\*");
				Component c = costs[i];
				c.hidden = false;
				c.objId = parse(r[0], -1);
				c.objCount = parse(r[1], 1);
				c.objDrawText = true;
				c.x = c.baseX = x0 + i * 44 + 4;
			}
		} else if (confirm.equals("remove")) {
			confirmText.text = JagString.of("Taking this teleport out of your portal nexus means<br>paying for it again to put it back.");
		}
	}

	private static String[] entries(String f) {
		return f.isEmpty() ? new String[0] : f.split(",");
	}

	private static int parse(String s, int fallback) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** A list's rows from "icon~name" entries: the teleport menu's keyed and with icons, Configuration's with grips. */
	private static void fill(ListBox l, String[] entries, boolean keyed) {
		for (int i = 0; i < ROWS; i++) {
			boolean shown = i < entries.length;
			Component hit = ui.all[l.first + i];
			l.stripes[i].hidden = l.texts[i].hidden = hit.hidden = !shown;
			if (l.icons[i] != null) {
				l.icons[i].hidden = !shown;
			}
			if (l.grips[i] != null) {
				l.grips[i].hidden = !shown;
			}
			if (!shown) {
				continue;
			}
			String[] e = entries[i].split("~", 2);
			if (l.icons[i] != null) {
				l.icons[i].spriteId = AcademyOsrsUi.osrs(parse(e[0], 0));
			}
			boolean sel = selected(l, i);
			l.texts[i].text = JagString.of(keyed && i < KEYS.length() ? "<col=ffffff>" + KEYS.charAt(i) + ":</col> " + e[1] : e[1]);
			l.texts[i].color = sel ? WHITE : ORANGE;
			l.stripes[i].color = sel ? 0x6b5d45 : i % 2 == 0 ? STRIPE_A : STRIPE_B;
			hit.optionBase = JagString.of("<col=ff9040>" + e[1]);
		}
		l.contentH = entries.length * l.rowH;
	}

	/** The list scrolled to its place, and its thumb. */
	private static void scroll(ListBox l) {
		l.scroll = Math.max(0, Math.min(l.scroll, Math.max(0, l.contentH - l.h)));
		l.layer.scrollY = l.scroll;
		l.layer.scrollMaxV = Math.max(l.contentH, l.h);
		int track = l.h - 32, y0 = l.bar[0].y;
		int th = l.contentH <= l.h ? track : Math.max(10, track * l.h / l.contentH);
		int ty = l.contentH <= l.h ? y0 : y0 + l.scroll * (track - th) / (l.contentH - l.h);
		l.bar[1].y = l.bar[1].baseY = ty;
		l.bar[1].height = l.bar[1].baseHeight = th;
		l.bar[2].y = l.bar[2].baseY = ty;
		l.bar[3].y = l.bar[3].baseY = ty + th - 5;
	}

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll the lists. */
	public static void click() {
		if (!isOpen()) {
			return;
		}
		boolean configMode = field(0).equals("C");
		for (ListBox l : configMode ? new ListBox[] {avail, slots} : new ListBox[] {tele}) {
			if (MouseWheel.wheelRotation != 0 && (ui.over(l.layer) || ui.over(l.bar[0]))) {
				l.scroll += MouseWheel.wheelRotation * l.rowH;
				AcademyZoom.consumed = true;
			}
			if (l.drag >= 0) {
				if (Mouse.pressedButton == 0) {
					l.drag = -1;
				} else {
					int free = l.bar[0].height - l.bar[1].height, along = Mouse.lastMouseY - l.drag - ui.screenY(l.bar[0]);
					if (free > 0 && l.contentH > l.h && ui.screenY(l.bar[0]) >= 0) {
						l.scroll = along * (l.contentH - l.h) / free;
					}
				}
			}
			if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
				continue;
			}
			int mx = Mouse.clickX, my = Mouse.clickY;
			if (ui.at(l.bar[4], mx, my)) {
				l.scroll -= l.rowH;
			} else if (ui.at(l.bar[5], mx, my)) {
				l.scroll += l.rowH;
			} else if (ui.at(l.bar[1], mx, my)) {
				l.drag = my - ui.screenY(l.bar[1]);
			} else if (ui.at(l.bar[0], mx, my)) {
				l.scroll += my < ui.screenY(l.bar[1]) ? -l.h : l.h;
			} else {
				continue;
			}
			handledClick = Mouse.clickTime;
		}
	}

	/** A key while the teleport menu is open: 1-9 then A-Z choose that row, as a click on it; true if it was one. */
	public static boolean key(int c) {
		if (!isOpen() || field(0).equals("C") || !field(6).isEmpty()) {
			return false;
		}
		int i = KEYS.indexOf(Character.toUpperCase((char) c));
		if (i < 0 || i >= slotNames.length) {
			return false;
		}
		ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, IFACE << 16 | ROW + i);
		return true;
	}

	// ---- the faces, from OSRS's pieces ----

	private static void faces() {
		AcademyOsrsUi.face(FACE_TELEPORT, W, H, s -> {
			AcademyOsrsUi.window(s);
			rule(s, tele);
		});
		AcademyOsrsUi.face(FACE_CONFIG, W, H, s -> {
			AcademyOsrsUi.window(s);
			rule(s, avail);
			rule(s, slots);
			panel(s, 342, 80, 137, 217);
		});
		AcademyOsrsUi.face(FACE_MODES, 144, 66, AcademyOsrsUi::box);
		AcademyOsrsUi.face(FACE_BUTTON, 120, 26, s -> AcademyOsrsUi.stoneButton(s, 929, 1040));
		AcademyOsrsUi.face(FACE_BUTTON_OVER, 120, 26, s -> AcademyOsrsUi.stoneButton(s, 921, 897));
	}

	/** A list's black rules: around its box (the scrollbar inside), as OSRS's 1 px border. */
	private static void rule(SoftwareSprite s, ListBox l) {
		int x0 = l.x - 1, y0 = l.y - 1, x1 = l.x + l.w, y1 = l.y + l.h;
		for (int x = x0; x <= x1; x++) {
			s.pixels[y0 * s.width + x] = 1;
			s.pixels[y1 * s.width + x] = 1;
		}
		for (int y = y0; y <= y1; y++) {
			s.pixels[y * s.width + x0] = 1;
			s.pixels[y * s.width + x1] = 1;
		}
	}

	/** The right panel: a dark rule outside a light one, as OSRS's (0x303030, 0x5d5848). */
	private static void panel(SoftwareSprite s, int x0, int y0, int w, int h) {
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) {
				int edge = Math.min(Math.min(x - x0, x0 + w - 1 - x), Math.min(y - y0, y0 + h - 1 - y));
				if (edge == 0) {
					s.pixels[y * s.width + x] = 0x303030;
				} else if (edge == 1) {
					s.pixels[y * s.width + x] = 0x5d5848;
				}
			}
		}
	}

	private AcademyPortalNexus() {
	}
}
