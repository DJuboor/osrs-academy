package rt4;

/**
 * academy: the Options tab laid out as OSRS's Settings tab: its quick toggles at the top and a wide "All Settings" button at
 * the bottom that opens the All Settings window, where every setting lives. 530's Graphics Settings and Audio Settings
 * buttons, which opened windows of their own, are gone: their settings are All Settings' Display and Audio categories.
 */
public final class AcademyOptionsTab {
	static final int OPTIONS = 261;
	// the tab's components: the Graphics and Audio buttons and their icons, the band under them, the toggles and their icons
	private static final int GRAPHICS = 16, AUDIO_ICON = 19, BAND = 20, FIRST_TOGGLE = 3, LAST_TOGGLE = 15;
	private static final int UP = 92; // the toggles' rows move from y 133 and 206 to 41 and 114
	private static final int BAND_Y = 168, BUTTON_W = 150, BUTTON_H = 32, BUTTON_Y = 206;
	/** The button's face, made here from OSRS's stone button (sprites/osrs: corners TL TR BL BR, edges L T R B) around its fill. */
	private static final int FACE = 29010, FILL = 0x494034;
	private static final int[] STONE = {929, 930, 931, 932, 933, 934, 935, 936};
	private static int button = -1;

	public static void loaded(int id) {
		if (id != OPTIONS) {
			return;
		}
		Component[] old = InterfaceList.components[id];
		if (old == null || old.length <= BAND) {
			return;
		}
		for (int i = FIRST_TOGGLE; i <= LAST_TOGGLE; i++) {
			old[i].baseY -= UP;
			old[i].y -= UP;
		}
		old[BAND].baseY = old[BAND].y = BAND_Y;
		for (int i = GRAPHICS; i <= AUDIO_ICON; i++) {
			old[i].hidden = true;
		}
		Component[] all = java.util.Arrays.copyOf(old, old.length + 2);
		int x = (old[0].baseWidth - BUTTON_W) / 2;
		Component face = part(id, all, old.length, old[0].id, 5, x, BUTTON_Y, BUTTON_W, BUTTON_H);
		face.spriteId = FACE;
		face.buttonType = 1;
		face.option = JagString.of("All Settings");
		Component label = part(id, all, old.length + 1, old[0].id, 4, x, BUTTON_Y, BUTTON_W, BUTTON_H);
		label.text = JagString.of("All Settings");
		label.font = Sprites.p12FullId;
		label.color = AcademySettings.ORANGE;
		label.halign = 1;
		label.valign = 1;
		label.shadowed = true;
		button = face.id;
		InterfaceList.components[id] = all;
		makeFace();
	}

	private static Component part(int iface, Component[] all, int index, int overlayer, int type, int x, int y, int w, int h) {
		Component c = new Component();
		c.if3 = true;
		c.type = type;
		c.id = iface << 16 | index;
		c.overlayer = overlayer;
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
		all[index] = c;
		return c;
	}

	/** Every frame: the face made again if the sprite cache has let it go. */
	public static void update() {
		if (button >= 0) {
			makeFace();
		}
	}

	private static void makeFace() {
		if (Component.sprites.get(FACE) != null) {
			return;
		}
		SoftwareSprite[] p = new SoftwareSprite[STONE.length];
		for (int i = 0; i < STONE.length; i++) {
			p[i] = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, SpriteLoader.OSRS_BASE + STONE[i]);
			if (p[i] == null) {
				return;
			}
		}
		SoftwareSprite s = new SoftwareSprite(BUTTON_W, BUTTON_H);
		java.util.Arrays.fill(s.pixels, FILL);
		int e = p[0].width; // 9
		for (int x = e; x < BUTTON_W - e; x += e) {
			paste(s, p[5], Math.min(x, BUTTON_W - 2 * e), 0, false);
			paste(s, p[7], Math.min(x, BUTTON_W - 2 * e), BUTTON_H - e, false);
		}
		for (int y = e; y < BUTTON_H - e; y += e) {
			paste(s, p[4], 0, Math.min(y, BUTTON_H - 2 * e), false);
			paste(s, p[6], BUTTON_W - e, Math.min(y, BUTTON_H - 2 * e), false);
		}
		paste(s, p[0], 0, 0, true);
		paste(s, p[1], BUTTON_W - e, 0, true);
		paste(s, p[2], 0, BUTTON_H - e, true);
		paste(s, p[3], BUTTON_W - e, BUTTON_H - e, true);
		Component.sprites.put(GlRenderer.enabled ? new GlSprite(s) : s, FACE);
	}

	/** Copies piece onto s at x y; a corner's clear pixels clear s too (its rounded outside), an edge's are skipped. */
	private static void paste(SoftwareSprite s, SoftwareSprite piece, int x, int y, boolean corner) {
		for (int py = 0; py < piece.height; py++) {
			for (int px = 0; px < piece.width; px++) {
				int v = piece.pixels[py * piece.width + px];
				if (v != 0 || corner) {
					s.pixels[(y + py) * s.width + x + px] = v;
				}
			}
		}
	}

	/** The button's click opens All Settings here; the world never hears of it. */
	public static boolean doAction(int actionIndex) {
		if (button < 0 || MiniMenu.intArgs2[actionIndex] != button) {
			return false;
		}
		AcademySettings.show();
		return true;
	}

	private AcademyOptionsTab() {
	}
}
