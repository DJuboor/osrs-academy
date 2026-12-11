package rt4;

/**
 * academy: OSRS's quick-prayers on 530's prayer orb (749), which has none. With a world that handles them (the server's
 * content.prayer.QuickPrayers sets VARP_STATE's HANDLED bit) the orb's frame gets OSRS's "Activate"/"Deactivate
 * Quick-prayers" and "Setup", sent to the world as the frame's ops 1 and 2. While they are on, the orb is lit as
 * 530's run orb is: the frame is left as it is, the fill turned to the light lavender of OSRS's active prayer orb
 * (1066) and its star gold, as OSRS's active quick-prayer icon (1058).
 *
 * In setup the prayer book (271) is OSRS's quick-prayer setup (its interface 77): every prayer has OSRS's dark circle
 * at its top left (sprite 180), with the green tick inside it while chosen (VARP_SELECTED bit i, the prayer at
 * component 5 + 2i); the active prayers' glows are hidden, a click is "Toggle" (the world chooses instead of praying),
 * and OSRS's Done button (its stone face 812, 813 hovered, and orange text; component 59, which the world handles)
 * takes the prayer points' place at the bottom. Leaving setup puts the glows and ops back from the varps. 530's
 * prayers keep 530's order and rules.
 *
 * OSRS's Rigour and Augury (the server's content.prayer.ScrollPrayers: PrayerType.RIGOR and AUGURY) follow Piety in the book's
 * last row, where 530 left three places empty; Preserve, which this world lacks, gets no place. They are client-added
 * components 60-63 (glow, icon, glow, icon: the world takes buttons 61 and 63), with OSRS's icons (sprites 1420 and
 * 1421, their dark ones 1424 and 1425 until the account has the levels and has read the scroll: VARP_STATE's
 * KNOWN_RIGOR and KNOWN_AUGURY), 530's glow while on (varps 3438 and 3439 at 1) and the book's own tooltip script.
 * Quick-prayers choose them as VARP_SELECTED bits 28 and 29 (the world's (button - 5) / 2).
 */
public final class AcademyQuickPrayers {
	private static final int ORB = 749, BOOK = 271;
	static final int VARP_SELECTED = 3420, VARP_STATE = 3421;
	static final int HANDLED = 1, ON = 2, SETUP = 4, KNOWN_RIGOR = 8; // KNOWN_RIGOR << 1: Augury's scroll is read

	// the orb: frame (carries the ops), fill, the prayer star
	private static final int ORB_FRAME = 1, ORB_FILL = 2, ORB_ICON = 5;
	private static final int FILL = 1209, ICON = 1198;
	/** Sprites made here from the cache's, under ids no cache sprite has (AcademySpecOrb's are 29000..29003). */
	private static final int FILL_ON = 29020, ICON_ON = 29022;
	private static final float LAVENDER = 0.68F, GOLD = 0.14F;

	// the book: 530's 27 prayers, icon 5 + 2i and its glow 4 + 2i, then Done, then Rigor and Augury (glows 60 and 62,
	// icons 61 and 63); the points icon and number at the bottom
	static final int STOCK = 27, SCROLL = 2, PRAYERS = STOCK + SCROLL, BOOK_LENGTH = 59, DONE = 59, CIRCLES = DONE + 1 + 2 * SCROLL;
	private static final int POINTS_ICON = 0, POINTS_TEXT = 1, CONTAINER = 2, ICONS_LAYER = 3;
	/** Each prayer's on/off varp, in book order (the world's PrayerType configs). */
	private static final int[] VARPS = {83, 84, 85, 862, 863, 86, 87, 88, 89, 90, 91, 864, 865, 92, 93, 94, 95, 96, 97, 866, 867, 98, 99, 100, 1168, 1052, 1053, 3438, 3439};
	private static final int CIRCLE = 180, CHOSEN = 181, CIRCLE_SIZE = 36; // OSRS's circle, and with its tick
	private static final int CHOSEN_GREEN = 31020; // 181 with its tick in OSRS's green (1210's), made here
	static final int DONE_FACE = 812, DONE_OVER = 813, DONE_TEXT = CIRCLES + PRAYERS, BEVEL = DONE_TEXT + 1, LENGTH = BEVEL + 3; // AcademyCurses adds the curses after LENGTH
	// OSRS's places: Done 85 x 22 at 53, 232 of the 190 x 261 tab; a prayer's circle at its 37 px cell's corner, the
	// icon 2 in from it
	static final int DONE_X = 53, DONE_Y = 232, CIRCLE_DX = -2, CIRCLE_DY = -2;
	private static int doneX = -1, doneY, doneAt = -1000;

	private static final JagString ACTIVATE = JagString.of("Activate"), DEACTIVATE = JagString.of("Deactivate"), SETUP_OP = JagString.of("Setup"), TOGGLE = JagString.of("Toggle");
	private static final JagString QUICK_PRAYERS = JagString.of("<col=ff9040>Quick-prayers");

	// Rigor and Augury: OSRS's sprites (the dark ones 4 on), the levels, and the book's tooltip (script 38's text)
	private static final int SCROLL_SPRITE = 1420, SCROLL_DARK = 1424, GLOW = 155, PRAYER = 5, DEFENCE = 1, SCROLL_DEFENCE = 70;
	private static final int PIETY = 57, CHIVALRY = 55, THIRD_COLUMN = 9, TIP_TEXT = 3;
	private static final int[] SCROLL_LEVEL = {74, 77};
	private static final String[] SCROLL_NAME = {"Rigor", "Augury"};
	private static final JagString[] SCROLL_TIP = {
		JagString.of("Level 74 (Defence 70)<br>Rigor<br>Increases your Ranged attack by 20%, Ranged strength by 23%, and defence by 25%."),
		JagString.of("Level 77 (Defence 70)<br>Augury<br>Increases your Magic attack and Magic defence by 25%, and defence by 25%.")};
	private static final JagString[] SCROLL_LOCKED = {
		JagString.of("Level 74 (Defence 70)<br>Rigor<br>Unlocked with a prayer scroll from Fist of Guthix"),
		JagString.of("Level 77 (Defence 70)<br>Augury<br>Unlocked with a prayer scroll from Fist of Guthix")};

	private static int lastState = -1, lastMask = -1;

	/** The book component of prayer i's icon; its glow is the one before, its VARP_SELECTED bit (icon - 5) / 2. */
	static int icon(int i) {
		return i < STOCK ? 5 + 2 * i : DONE + 2 + 2 * (i - STOCK);
	}

	/** Called when an interface's components are decoded: the book gets its Done button and ticks. */
	public static void loaded(int id) {
		if (id == ORB) {
			lastState = -1;
		} else if (id == BOOK) {
			Component[] old = InterfaceList.components[BOOK];
			if (old == null || old.length != BOOK_LENGTH) {
				return; // not the 271 this was laid out against
			}
			Component[] all = java.util.Arrays.copyOf(old, LENGTH);
			// OSRS's Done: its stone face takes the click, its text over it (77:5 and 77:6, 85 x 22 at 53, 232)
			Component done = part(all, DONE, CONTAINER, 5, DONE_X, DONE_Y, 85, 22);
			done.spriteId = SpriteLoader.OSRS_BASE + DONE_FACE;
			done.ops = new JagString[] {JagString.of("Done")};
			done.properties = new ServerActiveProperties(1 << 1, -1);
			// Rigor and Augury after Piety: the last row's third and fourth places, a glow under each as 530's
			for (int k = 0; k < SCROLL && old[PIETY] != null && old[CHIVALRY] != null && old[THIRD_COLUMN + 2 * k] != null; k++) {
				int x = old[THIRD_COLUMN + 2 * k].baseX, y = old[CHIVALRY].baseY;
				Component glow = part(all, DONE + 1 + 2 * k, ICONS_LAYER, 5, x - 2, y - 2, 34, 34);
				glow.spriteId = GLOW;
				Component icon = part(all, DONE + 2 + 2 * k, ICONS_LAYER, 5, x, y, 30, 30);
				icon.spriteId = SpriteLoader.OSRS_BASE + SCROLL_DARK + k;
				icon.optionBase = JagString.of("<col=ff9040>" + SCROLL_NAME[k]);
				icon.ops = new JagString[] {ACTIVATE};
				icon.properties = new ServerActiveProperties(1 << 1, -1);
				if (old[PIETY].onMouseRepeat != null && old[PIETY].onMouseRepeat.length > TIP_TEXT) { // the book's tooltip, with this prayer's text
					icon.onMouseRepeat = old[PIETY].onMouseRepeat.clone();
					icon.onMouseRepeat[TIP_TEXT] = SCROLL_LOCKED[k];
					icon.onMouseLeave = old[PIETY].onMouseLeave;
					icon.hasEventHandlers = true;
				}
			}
			for (int i = 0; i < PRAYERS; i++) {
				Component icon = all[icon(i)];
				if (icon == null) {
					continue;
				}
				Component circle = part(all, CIRCLES + i, ICONS_LAYER, 5, icon.baseX + CIRCLE_DX, icon.baseY + CIRCLE_DY, CIRCLE_SIZE, CIRCLE_SIZE);
				circle.spriteId = SpriteLoader.OSRS_BASE + CIRCLE;
			}
			Component text = part(all, DONE_TEXT, CONTAINER, 4, DONE_X, DONE_Y, 85, 22);
			text.text = JagString.of("Done");
			text.font = Sprites.p12FullId;
			text.color = 0xFF981F;
			text.halign = 1;
			text.valign = 1;
			text.shadowed = true;
			for (int i = 0; i < 3; i++) { // OSRS's faint inner border over the tab's stone (77:1-3)
				Component rim = part(all, BEVEL + i, CONTAINER, 3, i, 7 + i, 190 - 2 * i, 223 - 2 * i);
				rim.color = 0xFFFFFF;
				rim.filled = true;
				rim.alpha = 245;
			}
			InterfaceList.components[BOOK] = all;
			lastState = -1;
		}
	}

	private static Component part(Component[] all, int index, int overlayer, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = BOOK << 16 | index;
		c.overlayer = BOOK << 16 | overlayer;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		c.hidden = true;
		all[index] = c;
		return c;
	}

	/** Every frame, before the interfaces draw: the orb's options and lit state, the book's setup. */
	public static void update() {
		int state = VarpDomain.varp[VARP_STATE];
		int mask = VarpDomain.varp[VARP_SELECTED];
		boolean changed = state != lastState || mask != lastMask;
		boolean wasSetup = lastState >= 0 && (lastState & SETUP) != 0;
		lastState = state;
		lastMask = mask;
		if ((state & HANDLED) != 0 && (state & SETUP) != 0 && !wasSetup) {
			AcademyCopilot.closeTab(); // the world shows the prayer book for setup; the co-pilot's panel would cover it
		}
		orb(state, changed);
		book(state, mask, changed, wasSetup);
		scrollPrayers(state);
	}

	private static void orb(int state, boolean changed) {
		Component[] orb = InterfaceList.components[ORB];
		if (orb == null || orb.length <= ORB_ICON || orb[ORB_FRAME] == null || orb[ORB_FILL] == null || orb[ORB_ICON] == null) {
			return;
		}
		boolean handled = (state & HANDLED) != 0, on = handled && (state & ON) != 0;
		Component frame = orb[ORB_FRAME], fill = orb[ORB_FILL], icon = orb[ORB_ICON];
		if (on) {
			makeSprites();
		}
		int fillWant = on ? FILL_ON : FILL, iconWant = on ? ICON_ON : ICON; // the frame is 530's, lit or not, as the run orb's
		if (!changed && fill.spriteId == fillWant && icon.spriteId == iconWant) {
			return;
		}
		if (handled) {
			frame.optionBase = QUICK_PRAYERS;
			frame.ops = new JagString[] {on ? DEACTIVATE : ACTIVATE, SETUP_OP};
			frame.properties = new ServerActiveProperties(1 << 1 | 1 << 2, -1);
		} else {
			frame.ops = null;
			frame.properties = new ServerActiveProperties(0, -1);
		}
		fill.spriteId = fillWant;
		icon.spriteId = iconWant;
		InterfaceList.redraw(frame);
		InterfaceList.redraw(fill);
		InterfaceList.redraw(icon);
	}

	private static void book(int state, int mask, boolean changed, boolean wasSetup) {
		Component[] all = InterfaceList.components[BOOK];
		if (all == null || all.length < LENGTH) {
			return;
		}
		boolean setup = (state & HANDLED) != 0 && (state & SETUP) != 0;
		if (setup) {
			boolean over = !Cs1ScriptRunner.isMenuOpen && doneAt >= client.loop - 1 && Mouse.lastMouseX >= doneX && Mouse.lastMouseY >= doneY && Mouse.lastMouseX < doneX + 85 && Mouse.lastMouseY < doneY + 22;
			all[DONE].spriteId = SpriteLoader.OSRS_BASE + (over ? DONE_OVER : DONE_FACE);
			makeChosen();
			for (int i = 0; i < STOCK; i++) {
				Component glow = all[4 + 2 * i];
				if (glow != null && !glow.hidden) { // the book's scripts show a glow when its prayer goes on
					glow.hidden = true;
					InterfaceList.redraw(glow);
				}
				Component icon = all[5 + 2 * i];
				if (icon != null && icon.ops != null && icon.ops.length > 0 && icon.ops[0] != TOGGLE) {
					icon.ops[0] = TOGGLE;
				}
			}
		}
		if (!changed) {
			return;
		}
		all[POINTS_ICON].hidden = setup;
		all[POINTS_TEXT].hidden = setup;
		all[DONE].hidden = all[DONE_TEXT].hidden = !setup;
		for (int i = 0; i < 3; i++) {
			all[BEVEL + i].hidden = !setup;
		}
		for (int i = 0; i < PRAYERS; i++) {
			Component circle = all[CIRCLES + i];
			if (circle == null || all[icon(i)] == null) {
				continue;
			}
			circle.hidden = !setup;
			circle.spriteId = chosen(mask, i) ? CHOSEN_GREEN : SpriteLoader.OSRS_BASE + CIRCLE;
			all[icon(i)].alpha = setup ? 50 : 0; // OSRS's setup draws the prayers a little faded (77, script 466)
			if (!setup && wasSetup && i < STOCK) { // back as the book's scripts keep them; scrollPrayers keeps the other two
				boolean prayerOn = VarpDomain.varp[VARPS[i]] == 1;
				Component glow = all[4 + 2 * i], icon = all[5 + 2 * i];
				if (glow != null) {
					glow.hidden = !prayerOn;
				}
				if (icon != null && icon.ops != null && icon.ops.length > 0) {
					icon.ops[0] = prayerOn ? DEACTIVATE : ACTIVATE;
				}
			}
		}
		for (Component c : all) {
			if (c != null) {
				InterfaceList.redraw(c);
			}
		}
	}

	/**
	 * Every frame: Rigor and Augury as the book's scripts keep 530's prayers. Shown only on a world that has them
	 * (HANDLED); dark until the scroll is read and the levels are there; the glow while on; the op and the tooltip.
	 */
	private static void scrollPrayers(int state) {
		Component[] all = InterfaceList.components[BOOK];
		if (all == null || all.length < LENGTH) {
			return;
		}
		boolean handled = (state & HANDLED) != 0, setup = handled && (state & SETUP) != 0;
		for (int k = 0; k < SCROLL; k++) {
			Component glow = all[DONE + 1 + 2 * k], icon = all[DONE + 2 + 2 * k], circle = all[CIRCLES + STOCK + k];
			if (glow == null || icon == null) {
				continue;
			}
			boolean known = (state & KNOWN_RIGOR << k) != 0, on = VarpDomain.varp[VARPS[STOCK + k]] == 1;
			boolean usable = known && PlayerSkillXpTable.baseLevels[PRAYER] >= SCROLL_LEVEL[k] && PlayerSkillXpTable.baseLevels[DEFENCE] >= SCROLL_DEFENCE;
			int sprite = SpriteLoader.OSRS_BASE + (usable ? SCROLL_SPRITE : SCROLL_DARK) + k;
			boolean glowHidden = !handled || !on || setup;
			JagString op = setup ? TOGGLE : on ? DEACTIVATE : ACTIVATE;
			if (icon.onMouseRepeat != null) {
				icon.onMouseRepeat[TIP_TEXT] = known ? SCROLL_TIP[k] : SCROLL_LOCKED[k];
			}
			if (icon.spriteId == sprite && icon.hidden == !handled && glow.hidden == glowHidden && icon.ops[0] == op) {
				continue;
			}
			icon.spriteId = sprite;
			icon.hidden = !handled;
			glow.hidden = glowHidden;
			icon.ops[0] = op;
			if (circle != null) {
				circle.hidden = !setup;
				InterfaceList.redraw(circle);
			}
			InterfaceList.redraw(glow);
			InterfaceList.redraw(icon);
		}
	}

	public static void drawn(Component c, int x, int y) {
		Component[] all = InterfaceList.components[BOOK];
		if (all != null && all.length > DONE && c == all[DONE]) {
			doneX = x;
			doneY = y;
			doneAt = client.loop;
		}
	}

	/** OSRS's chosen circle (181) with its red tick turned to the green of OSRS's tick (1210), as the setup shows it. */
	private static void makeChosen() {
		if (Component.sprites.get(CHOSEN_GREEN) != null) {
			return;
		}
		SoftwareSprite s = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, SpriteLoader.OSRS_BASE + CHOSEN);
		if (s == null) {
			return;
		}
		float[] hsb = new float[3];
		for (int i = 0; i < s.pixels.length; i++) {
			int p = s.pixels[i];
			java.awt.Color.RGBtoHSB(p >> 16 & 0xFF, p >> 8 & 0xFF, p & 0xFF, hsb);
			if (p != 0 && hsb[1] > 0.8F && (hsb[0] < 0.05F || hsb[0] > 0.95F)) { // the tick's reds
				s.pixels[i] = java.awt.Color.HSBtoRGB(0.32F, 0.6F, hsb[2] * 0.65F) & 0xFFFFFF;
			}
		}
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, CHOSEN_GREEN);
	}

	/** Whether prayer i (530's 27 in book order, then Rigor and Augury) is chosen. */
	static boolean chosen(int mask, int i) {
		return (mask & 1 << (icon(i) - 5) / 2) != 0;
	}

	/** The lavender fill and gold star, made again whenever the sprite cache has let them go. */
	private static void makeSprites() {
		make(FILL_ON, FILL, LAVENDER, 0.3F, 2.6F);
		make(ICON_ON, ICON, GOLD, 0.9F, 1.15F);
	}

	/** Sprite id made from the cache's from: in hue at saturation sat, brightness scaled. */
	private static void make(int id, int from, float hue, float sat, float scale) {
		if (Component.sprites.get(id) != null) {
			return;
		}
		SoftwareSprite s = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, from);
		if (s == null) {
			return;
		}
		float[] hsb = new float[3];
		for (int i = 0; i < s.pixels.length; i++) {
			int p = s.pixels[i];
			if (p == 0) {
				continue; // transparent
			}
			java.awt.Color.RGBtoHSB(p >> 16 & 0xFF, p >> 8 & 0xFF, p & 0xFF, hsb);
			int rgb = java.awt.Color.HSBtoRGB(hue, sat, Math.min(1F, hsb[2] * scale));
			s.pixels[i] = (rgb & 0xFFFFFF) == 0 ? 1 : rgb & 0xFFFFFF;
		}
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, id);
	}

	private AcademyQuickPrayers() {
	}
}
