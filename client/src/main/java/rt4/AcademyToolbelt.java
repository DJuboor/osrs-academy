package rt4;

/**
 * academy: the toolbelt (the server's content.toolbelt): its panel over the inventory, an OSRS-style one on 530's unused 768 (the
 * world opens it as the inventory's tab), and its button on the worn equipment tab (387), beside Equipment Stats and
 * Items Kept on Death, always there: locked (greyed, OSRS's padlock) until a belt is unlocked. Its hover is OSRS's short
 * "Toolbelt"; while locked, what the belts do, their tiers and prices and where to unlock them (the world's text, 387:INFO).
 *
 * The panel: the title and close button; the sections the world sends (Tools, Crafting tools, Fishing tools, Farming
 * tools, Slayer belt, Sacred clay tools), each a title (the first with the toolbelt's tier circles, the Slayer belt with its own) and five
 * slots a row, in a list that scrolls (OSRS's scrollbar on its right): a tool held drawn in full, one not held faint, a
 * locked tier's slots faint under a padlock; a stocked consumable with its count; and Deposit tools. The world sends the slots as text (PANEL
 * SLOTS_TEXT: sections split by "|", each "title;id:count:flags,...", flags 1 held, 2 locked, 4 usable, 8 digs); a slot's
 * click is SLOT plus its place in the list. A held slot's ops: Dig (a spade), Take, Use (a tool) and Examine; Use is the
 * client's, picking the tool as an inventory item's Use does, so its use-with names the panel's slot and the world takes
 * the tool from the belt.
 */
public final class AcademyToolbelt {
	public static final int PANEL = 768, EQUIPMENT = 387;
	// the panel's components the world handles or fills in (the server's content.toolbelt.ToolbeltInterface)
	static final int CLOSE = 2, DEPOSIT = 3, SLOTS_TEXT = 4, SLOT = 10, SLOTS = 60, START = 70;
	// the equipment tab's: its button and the button's hover text, after 387's 64 and AcademyWornTab's four
	static final int BUTTON = AcademyWornTab.OLD + 4, INFO = BUTTON + 1;
	static final int W = 190, H = 261, COLS = 5, CELL = 34, ROW = 32, SECTIONS = 6;
	// the scrolled list between the title and Deposit tools, its scrollbar on the right
	static final int BAR_W = 16, LIST_Y = 22, LIST_W = W - BAR_W, LIST_H = H - 28 - LIST_Y;
	// the close button: OSRS's small stone X (as the Seed Box's), the arrows' size, over the scrollbar's column
	static final int CLOSE_SIZE = 16, CLOSE_LEFT = LIST_W, CLOSE_TOP = 3;
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, GREY = 0x9f9f9f, GREEN = 0x0dc10d;
	private static final int CLOSE_X = 831, PADLOCK = 1342, BACKING = 297, BUTTON_FACE = 812, BUTTON_HOVER = 813;
	private static final int FACE_DEPOSIT = 30770, FACE_EQUIP_BUTTON = 30772;
	private static final int FADED = 160;
	private static final int USABLE = 4, DIGS = 8, USE_OP = 3; // Use is the slot's third op (Dig, Take, Use, Examine)
	/** The toolbelt's and Slayer belt's places in the server's Gear order (their tiers in AcademyObjIcons.VARP). */
	private static final int TOOLBELT = 7, SLAYER_BELT = 8;

	private static AcademyOsrsUi panel, equip;
	private static Component panelRoot, panelBack, depositFace, list;
	static Component closeFace;
	static Component[] bar; // track, thumb middle, top, bottom, up arrow, down arrow
	static int scroll;
	private static int contentH, drag = -1;
	private static long handledClick;
	private static final Component[] titles = new Component[SECTIONS], locks = new Component[SECTIONS], items = new Component[SLOTS];
	private static final Component[][] dots = new Component[SECTIONS][3];
	private static Component equipButton, equipIcon, equipLock, info, infoBack, infoText;
	private static final Component[] infoEdges = new Component[4];
	private static final int INFO_W = 186;
	private static String laidOut = "";
	private static int buttonX = -1, buttonY, buttonDrawn = -1000;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (old == null) {
			return;
		}
		if (id == PANEL) {
			panel = new AcademyOsrsUi(PANEL, new Component[0], START, 140);
			buildPanel();
			panel.finish();
			laidOut = "";
		} else if (id == EQUIPMENT && old.length == BUTTON) { // after AcademyWornTab's row
			equip = new AcademyOsrsUi(EQUIPMENT, old, INFO + 1, 30);
			buildEquip(old);
			equip.finish();
		}
	}

	private static void buildPanel() {
		AcademyOsrsUi ui = panel;
		panelRoot = ui.layer(null, 0, 0, W, H);
		panelBack = ui.sprite(panelRoot, AcademyOsrsUi.osrs(BACKING), 0, 0, W, H);
		panelBack.spriteTiling = true;
		Component title = ui.text(panelRoot, 0, 3, W, 18, Sprites.b12FullId, ORANGE, 1);
		title.text = JagString.of("Toolbelt");
		closeFace = ui.sprite(panelRoot, AcademyOsrsUi.osrs(CLOSE_X), CLOSE_LEFT, CLOSE_TOP, CLOSE_SIZE, CLOSE_SIZE);
		// not the tiled backing: the software renderer reports a tiled sprite drawn a tile (88 by 60) past its corner
		ui.anchor(closeFace);
		ui.hit(CLOSE, panelRoot, CLOSE_LEFT, CLOSE_TOP, CLOSE_SIZE, CLOSE_SIZE, "Close");
		list = ui.layer(panelRoot, 0, LIST_Y, LIST_W, LIST_H);
		bar = scrollbar(panelRoot, LIST_W, LIST_Y, LIST_H);
		for (int s = 0; s < SECTIONS; s++) {
			titles[s] = ui.text(list, 4, 0, 120, 13, Sprites.p11FullId, ORANGE, 0);
			locks[s] = ui.sprite(list, AcademyOsrsUi.osrs(PADLOCK), LIST_W - 20, 0, 16, 16);
			for (int d = 0; d < 3; d++) {
				dots[s][d] = ui.sprite(list, AcademySlayerRewards.FACE_DOT_OFF, 0, 0, 8, 8);
			}
		}
		for (int i = 0; i < SLOTS; i++) {
			items[i] = ui.item(list, 0, 0);
			ui.hit(SLOT + i, list, 0, 0, CELL, ROW, "Take", "Examine");
		}
		depositFace = ui.sprite(panelRoot, FACE_DEPOSIT, 4, H - 24, W - 8, 20);
		Component label = ui.text(panelRoot, 4, H - 24, W - 8, 20, Sprites.p11FullId, ORANGE, 1);
		label.text = JagString.of("Deposit tools");
		ui.hit(DEPOSIT, panelRoot, 4, H - 24, W - 8, 20, "Deposit tools");
		ui.make(SLOTS_TEXT, panelRoot, 4, 0, 0, 0, 0).hidden = true; // the world's text, laid out here
	}

	/** OSRS's scrollbar at x, y, h high: the track, the thumb's middle, top and bottom, the arrows. */
	private static Component[] scrollbar(Component parent, int x, int y, int h) {
		AcademyOsrsUi ui = panel;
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

	/** The list scrolled to its place, and the thumb. */
	private static void scrollList() {
		scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - LIST_H)));
		list.scrollY = scroll;
		list.scrollMaxV = Math.max(contentH, LIST_H);
		int track = LIST_H - 32, y0 = bar[0].y;
		int th = contentH <= LIST_H ? track : Math.max(10, track * LIST_H / contentH);
		int ty = contentH <= LIST_H ? y0 : y0 + scroll * (track - th) / (contentH - LIST_H);
		bar[1].y = bar[1].baseY = ty;
		bar[1].height = bar[1].baseHeight = th;
		bar[2].y = bar[2].baseY = ty;
		bar[3].y = bar[3].baseY = ty + th - 5;
	}

	/** Whether the panel is open (as the inventory's tab). */
	static boolean open() {
		for (ComponentPointer p = (ComponentPointer) InterfaceList.openInterfaces.head(); p != null; p = (ComponentPointer) InterfaceList.openInterfaces.next()) {
			if (p.interfaceId == PANEL) {
				return true;
			}
		}
		return false;
	}

	/** Esc (AcademyChat): the panel's Close, as its button sends it, so the world closes the tab. */
	static void close() {
		if (InterfaceList.components[PANEL] != null) {
			ClientProt.sendButtonClick(JagString.EMPTY, -1, 1, PANEL << 16 | CLOSE);
		}
	}

	/** The close a side tab's button or key sends while the panel is open; tests catch it. */
	static Runnable closer = AcademyToolbelt::close;

	/** A side tab was chosen, by its button or its key: the panel, open as the inventory's tab, closes with it, as Esc closes it. */
	static void tabChosen() {
		if (open()) {
			closer.run();
		}
	}

	/** Whether screen point x, y is over the list, as drawn. */
	static boolean overList(int x, int y) {
		return panel != null && list != null && panel.at(list, x, y);
	}

	/** In the game loop, before the wheel can zoom: the wheel, the arrows, the track and the thumb scroll the list. */
	public static void click() {
		if (panel == null || list == null || InterfaceList.components[PANEL] != panel.all) {
			return;
		}
		if (MouseWheel.wheelRotation != 0 && (panel.over(list) || panel.over(bar[0]))) {
			scroll += MouseWheel.wheelRotation * ROW;
			AcademyZoom.consumed = true;
		}
		if (drag >= 0) {
			if (Mouse.pressedButton == 0) {
				drag = -1;
			} else {
				int free = bar[0].height - bar[1].height, along = Mouse.lastMouseY - drag - panel.screenY(bar[0]);
				if (free > 0 && contentH > LIST_H && panel.screenY(bar[0]) >= 0) {
					scroll = along * (contentH - LIST_H) / free;
				}
			}
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		int mx = Mouse.clickX, my = Mouse.clickY;
		if (panel.at(bar[4], mx, my)) {
			scroll -= ROW;
		} else if (panel.at(bar[5], mx, my)) {
			scroll += ROW;
		} else if (panel.at(bar[1], mx, my)) {
			drag = my - panel.screenY(bar[1]);
		} else if (panel.at(bar[0], mx, my)) {
			scroll += my < panel.screenY(bar[1]) ? -LIST_H : LIST_H;
		} else {
			return;
		}
		handledClick = Mouse.clickTime;
	}

	/** The toolbelt's button in the fourth of OSRS's places along 387's foot, the row AcademyWornTab lays out. */
	private static void buildEquip(Component[] old) {
		AcademyOsrsUi ui = equip;
		int x = AcademyWornTab.PLACES[3], y = AcademyWornTab.TOP, w = AcademyWornTab.W, h = AcademyWornTab.H;
		equipButton = ui.sprite(null, FACE_EQUIP_BUTTON, x, y, w, h);
		equipIcon = ui.sprite(null, AcademyObjIcons.gearSprite(TOOLBELT, 1), x + (w - 36) / 2, y + (h - 32) / 2, 36, 32);
		equipLock = ui.sprite(null, AcademyOsrsUi.osrs(PADLOCK), x + w - 18, y + h - 18, 16, 16);
		ui.hit(BUTTON, null, x, y, w, h, "Toolbelt");
		ui.make(INFO, null, 4, 0, 0, 0, 0).hidden = true; // the world's text, shown on hover
		info = ui.layer(null, 0, 0, INFO_W, 100); // inside the tab, over the worn slots: the tab clips what it draws
		infoBack = ui.sprite(info, AcademyOsrsUi.osrs(BACKING), 0, 0, INFO_W, 100);
		infoBack.spriteTiling = true;
		for (int i = 0; i < 4; i++) {
			infoEdges[i] = ui.rect(info, 0, 0, 1, 1, 1);
		}
		infoText = ui.text(info, 5, 4, INFO_W - 10, 92, Sprites.p11FullId, WHITE, 0);
		infoText.valign = 0;
		info.hidden = true;
		ui.anchor(equipButton);
	}

	public static void drawn(Component c, int x, int y) {
		if (panel != null) {
			panel.drawn(c, x, y);
		}
		if (equip != null) {
			equip.drawn(c, x, y);
		}
		if (c == equipButton) { // the button is top-level in 387: where it's drawn says where the mouse must be
			buttonX = x;
			buttonY = y;
			buttonDrawn = AcademyOsrsUi.frame(); // drawn frames, not client.loop's logic loops (several a frame at a low frame rate)
		}
	}

	/** A slot's Use: picks its tool as an inventory item's Use does (MiniMenu's UNKNOWN_22), the panel's slot as its place. */
	public static boolean doAction(int i) {
		int action = MiniMenu.actions[i] >= 2000 ? MiniMenu.actions[i] - 2000 : MiniMenu.actions[i];
		int component = MiniMenu.intArgs2[i], child = component & 0xFFFF;
		if (component >>> 16 == InterfaceList.topLevelInterface && MiniMenu.ops[i] != null && java.util.Arrays.asList(AcademyHotkeys.TABS).contains(MiniMenu.ops[i].toString())) {
			tabChosen(); // a side tab's stone: the tab opens as ever
			return false;
		}
		if (action != MiniMenu.UNKNOWN_9 || component >>> 16 != PANEL || (int) MiniMenu.keys[i] != USE_OP || child < SLOT || child >= SLOT + SLOTS) {
			return false;
		}
		int id = items[child - SLOT].objId;
		MiniMenu.cancelTargeting();
		MiniMap.selectedComponentId = component;
		MiniMenu.selectedObjSlot = child - SLOT;
		MiniMenu.itemTargetMode = 1;
		MiniMenu.selectedObjId = id;
		MiniMenu.selectedObjText = JagString.concatenate(new JagString[]{MiniMenu.COLOR_ITEM_ORANGE, ObjTypeList.get(id).name, MiniMenu.COLOR_WHITE});
		return true;
	}

	/** Every frame: the panel laid out from the world's text, the equipment button's lock and hover. */
	public static void update() {
		if (panel != null && InterfaceList.components[PANEL] == panel.all) {
			updatePanel();
		}
		if (equip != null && InterfaceList.components[EQUIPMENT] == equip.all) {
			updateEquip();
		}
	}

	private static int tier(int gear) {
		return VarpDomain.varp[AcademyObjIcons.VARP] >>> (gear * AcademyObjIcons.BITS) & 7;
	}

	private static void updatePanel() {
		AcademyOsrsUi.face(FACE_DEPOSIT, W - 8, 20, s -> AcademySlayerRewards.stretch(s, BUTTON_FACE));
		AcademyOsrsUi.face(FACE_DEPOSIT + 1, W - 8, 20, s -> AcademySlayerRewards.stretch(s, BUTTON_HOVER));
		closeFace.spriteId = AcademyOsrsUi.osrs(panel.over(panel.all[CLOSE]) ? CLOSE_X + 1 : CLOSE_X);
		depositFace.spriteId = FACE_DEPOSIT + (panel.over(panel.all[DEPOSIT]) ? 1 : 0);
		JagString t = panel.all[SLOTS_TEXT].text;
		String text = t == null ? "" : t.toString();
		if (!text.equals(laidOut)) {
			laidOut = text;
			layout(text);
		}
		scrollList();
		// the tab area is drawn only when marked: every frame while open, so the scroll shows and drawn() keeps its place
		int r = panelRoot.rectangle;
		if (r >= 0 && r < InterfaceList.rectangles && open()) {
			InterfaceList.rectangleDirtySnapshot[r] = true;
			InterfaceList.rectangleRedraw[r] = true;
		}
	}

	/** The sections and slots from the world's text (see the class's doc). */
	static void layout(String text) {
		String[] sections = text.isEmpty() ? new String[0] : text.split("\\|");
		int y = 0, slot = 0;
		for (int s = 0; s < SECTIONS; s++) {
			boolean used = s < sections.length;
			titles[s].hidden = locks[s].hidden = !used;
			for (Component d : dots[s]) {
				d.hidden = true;
			}
			if (!used) {
				continue;
			}
			String[] parts = sections[s].split(";", 2);
			String[] slots = parts.length > 1 && !parts[1].isEmpty() ? parts[1].split(",") : new String[0];
			boolean locked = slots.length > 0 && (Integer.parseInt(slots[0].split(":")[2]) & 2) != 0;
			titles[s].text = JagString.of(parts[0]);
			titles[s].color = locked ? GREY : ORANGE;
			titles[s].y = titles[s].baseY = y;
			locks[s].hidden = !locked;
			locks[s].y = locks[s].baseY = y - 2;
			// the circles: the toolbelt's three tiers on the first section, the Slayer belt's two on its own
			boolean slayer = parts[0].equals("Slayer belt");
			int belt = slayer ? SLAYER_BELT : TOOLBELT, n = slayer ? 2 : s == 0 ? 3 : 0, have = tier(belt);
			for (int d = 0; d < n; d++) {
				Component dot = dots[s][d];
				dot.hidden = false;
				dot.x = dot.baseX = LIST_W - 24 - (n - d) * 10;
				dot.y = dot.baseY = y + 2;
				dot.spriteId = d < have ? AcademySlayerRewards.FACE_DOT_ON : AcademySlayerRewards.FACE_DOT_OFF;
			}
			y += 13;
			for (int i = 0; i < slots.length && slot < SLOTS; i++, slot++) {
				String[] f = slots[i].split(":");
				int id = Integer.parseInt(f[0]), count = Integer.parseInt(f[1]), flags = Integer.parseInt(f[2]);
				Component item = items[slot], hit = panel.all[SLOT + slot];
				int x = 1 + (i % COLS) * CELL, iy = y + (i / COLS) * ROW;
				item.x = item.baseX = hit.x = hit.baseX = x;
				item.y = item.baseY = hit.y = hit.baseY = iy;
				item.hidden = false;
				item.objId = id;
				item.objCount = Math.max(1, count);
				item.objDrawText = count > 1;
				item.alpha = (flags & 1) != 0 ? 0 : FADED;
				hit.hidden = false;
				hit.optionBase = JagString.of("<col=ff9040>" + AcademyOsrsUi.name(id));
				AcademyOsrsUi.setOps(hit, ops(flags));
			}
			y += ((slots.length + COLS - 1) / COLS) * ROW + 3;
		}
		contentH = y;
		for (; slot < SLOTS; slot++) {
			items[slot].hidden = panel.all[SLOT + slot].hidden = true;
		}
	}

	/**
	 * A slot's ops from its flags: held, Dig (a spade), Take, Use (a tool) and Examine; not held (or a locked tier's),
	 * Examine alone, so its hover still names the tool.
	 */
	static String[] ops(int flags) {
		boolean held = (flags & 1) != 0;
		return new String[] {held && (flags & DIGS) != 0 ? "Dig" : null, held ? "Take" : null, held && (flags & USABLE) != 0 ? "Use" : null, "Examine"};
	}

	private static void updateEquip() {
		AcademyOsrsUi.face(FACE_EQUIP_BUTTON, equipButton.width, equipButton.height, AcademyToolbelt::equipFace);
		int t = tier(TOOLBELT), s = tier(SLAYER_BELT);
		boolean locked = t == 0 && s == 0;
		equipIcon.spriteId = AcademyObjIcons.gearSprite(t == 0 && s > 0 ? SLAYER_BELT : TOOLBELT, Math.max(1, t == 0 ? s : t));
		equipIcon.alpha = locked ? 150 : 0;
		equipLock.hidden = !locked;
		boolean over = buttonDrawn >= AcademyOsrsUi.frame() - 1 && !Cs1ScriptRunner.isMenuOpen && Mouse.lastMouseX >= buttonX
			&& Mouse.lastMouseY >= buttonY && Mouse.lastMouseX < buttonX + equipButton.width && Mouse.lastMouseY < buttonY + equipButton.height;
		info.hidden = !over;
		if (over) {
			showInfo(locked, t, s);
		}
	}

	/** The button's hover: OSRS's short "Toolbelt", or while locked the belts' tiers and prices from the world's text. */
	private static void showInfo(boolean locked, int toolbelt, int slayerBelt) {
		JagString t = equip.all[INFO].text;
		infoText.text = JagString.of(info(t == null ? "" : t.toString(), locked, new int[] {toolbelt, slayerBelt}));
		Font font = Fonts.p11Full;
		int w = locked || font == null ? INFO_W : font.getStringWidth(infoText.text) + 10;
		int lines = font == null ? 12 : font.getParagraphLineCount(infoText.text, w - 10);
		int h = 8 + lines * 12;
		infoText.width = infoText.baseWidth = w - 10;
		infoText.height = infoText.baseHeight = h - 8;
		info.width = info.baseWidth = infoBack.width = infoBack.baseWidth = w;
		info.height = info.baseHeight = infoBack.height = infoBack.baseHeight = h;
		int[][] edges = {{0, 0, w, 1}, {0, h - 1, w, 1}, {0, 0, 1, h}, {w - 1, 0, 1, h}};
		for (int i = 0; i < 4; i++) {
			Component e = infoEdges[i];
			e.x = e.baseX = edges[i][0];
			e.y = e.baseY = edges[i][1];
			e.width = e.baseWidth = edges[i][2];
			e.height = e.baseHeight = edges[i][3];
		}
		// above the button, as the client's tooltips draw, inside the tab
		info.x = info.baseX = locked ? 2 : Math.max(2, Math.min(INFO_W + 2 - w, equipButton.x + (equipButton.width - w) / 2));
		info.y = info.baseY = Math.max(0, equipButton.y - h - 2);
	}

	/**
	 * The hover's text: "Toolbelt" once a belt is unlocked; while locked, the world's text (belts split by "|":
	 * "label;state;tier^price~...", then what they do and where), a tier's price red unless have says it's owned.
	 */
	static String info(String world, boolean locked, int[] have) {
		if (!locked) {
			return "Toolbelt";
		}
		StringBuilder b = new StringBuilder();
		int belt = 0;
		for (String part : world.isEmpty() ? new String[0] : world.split("\\|")) {
			String[] f = part.split(";");
			if (f.length >= 3) {
				int owned = belt < have.length ? have[belt] : 0;
				belt++;
				b.append("<col=ff981f>").append(f[0]).append("</col>: ").append(f[1]).append("<br>");
				String[] tiers = f[2].split("~");
				for (int i = 0; i < tiers.length; i++) {
					String[] p = tiers[i].split("\\^");
					b.append(" ").append(p[0]).append(": ").append(i < owned ? "<col=0dc10d>Unlocked" : "<col=ff0000>" + (p.length > 1 ? p[1] : "")).append("</col><br>");
				}
			} else {
				b.append("<br>").append(f[0]).append("<br>");
			}
		}
		return b.toString();
	}

	/** The button's face: 387's own button sprite would do, but the toolbelt's is made the same way OSRS's are, a stone square. */
	private static void equipFace(SoftwareSprite s) {
		AcademyOsrsUi.stoneButton(s, 929, 1040);
	}

	private AcademyToolbelt() {
	}
}
