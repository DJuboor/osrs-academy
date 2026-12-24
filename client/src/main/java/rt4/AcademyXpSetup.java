package rt4;

import java.awt.Color;
import net.runelite.client.RuneLite;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.xpdrop.XpDropConfig;

/**
 * academy: OSRS's Configure XP Drops window (its interface 137: a 486 x 330 steel-framed window, a panel of dropdowns over
 * a preview panel), opened by the XP button's Setup (AcademyXpOrb). Its settings are RuneLite's XP Drop's, the plugin that
 * draws the drops: drops shown, skill icons, the fake drop every few ticks, OSRS's total XP counter, and the colours, standard and with a melee,
 * ranged or magic prayer on. A choice is written to RuneLite's settings straight away, so the plugin and its
 * Configuration panel see it. Drawn over the game as All Settings is (AcademySettings): while open it takes its area's
 * clicks; the X closes it.
 */
public final class AcademyXpSetup {
	static final int W = 486, H = 330;
	private static final int FACE = 31000, FACE_TOP = 31001, FACE_BOTTOM = 31002; // composed from OSRS's pieces
	// the content (OSRS 137:3, 10 in from the sides and 10 above the bottom), its dropdown panel and its preview panel
	private static final int CX = 10, CY = 40, CW = W - 20, TOP_H = 102, BOTTOM_Y = CY + 280 - 107, BOTTOM_H = 107;
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, YELLOW = 0xffff00, MUTED = 0x9f9f9f;
	private static final int FIELD = 0x463c31, FIELD_LIGHT = 0x454543, FIELD_OVER = 0x625747, EDGE = 0x0c0c0a;
	private static final int CLOSE = 535, CLOSE_OVER = 536, ARROW = 788, BACKING = 1040;
	private static final int ATTACK_ICON = 197, WOODCUTTING_ICON = 214; // sprites/sprites.json: OSRS's skill icons
	private static final int ROW = 16, DROP_ROWS = 10;

	/** OSRS's XP drop colours, and RuneLite's prayer blue (its default for the prayer colours). */
	static final String[] COLOUR_NAMES = {"White", "Lilac", "Cyan", "Jade", "Lime", "Yellow", "Orange", "Pink", "Blue"};
	static final int[] COLOURS = {0xffffff, 0xc8a0ff, 0x00ffff, 0x00c080, 0x80ff00, 0xffff00, 0xff9040, 0xff80c0, 0x1580ad};
	static final String[] DELAYS = {"Off", "1 tick", "2 ticks", "3 ticks", "4 ticks", "5 ticks", "6 ticks", "7 ticks", "8 ticks", "9 ticks", "10 ticks"};

	public static boolean open;
	private static int x0 = -1, y0;
	private static long handledClick = -1;
	private static int dropFor = -1, dropX, dropY, dropW; // the open dropdown: its box, under its field
	private static final java.util.List<int[]> boxes = new java.util.ArrayList<>();
	private static final java.util.List<Runnable> acts = new java.util.ArrayList<>();

	/** A dropdown: its label, its place in the panel, and its choices and value (from and to RuneLite's settings). */
	private static final class Choice {
		final String label;
		final int x, y, w;
		final String[] names;
		final java.util.function.IntSupplier get;
		final java.util.function.IntConsumer set;

		Choice(String label, int x, int y, int w, String[] names, java.util.function.IntSupplier get, java.util.function.IntConsumer set) {
			this.label = label;
			this.x = x;
			this.y = y;
			this.w = w;
			this.names = names;
			this.get = get;
			this.set = set;
		}
	}

	// OSRS's boxes: a row of four at the panel's top and a row under it (137:6-14), 40 high, 8 from the panel's edges
	private static final Choice[] CHOICES = {
		new Choice("XP drops", 8, 8, 115, new String[] {"Hide", "Show"}, () -> AcademyXpOrb.shown() ? 1 : 0, v -> AcademyXpOrb.setShown(v == 1)),
		new Choice("Skill icons", 128, 8, 110, new String[] {"Show", "Hide"}, () -> config() != null && config().hideSkillIcons() ? 1 : 0, v -> set("hideSkillIcons", v == 1)),
		new Choice("Fake drop every", 243, 8, CW - 243 - 110 - 13, DELAYS, () -> config() == null ? 0 : Math.max(0, Math.min(DELAYS.length - 1, config().fakeXpDropDelay())), v -> set("fakeXpDropDelay", v)),
		new Choice("Colour", CW - 8 - 110, 8, 110, COLOUR_NAMES, () -> colour(config() == null ? null : config().standardColor(), 0), v -> set("standardColor", new Color(COLOURS[v]))),
		new Choice("Counter", 8, TOP_H - 48, 108, new String[] {"Off", "Total XP"}, () -> config() == null || config().showCounter() ? 1 : 0, v -> set("showCounter", v == 1)),
		new Choice("Melee prayer", 121, TOP_H - 48, 108, COLOUR_NAMES, () -> colour(config() == null ? null : config().getMeleePrayerColor(), 8), v -> set("meleePrayerColor", new Color(COLOURS[v]))),
		new Choice("Ranged prayer", 234, TOP_H - 48, 108, COLOUR_NAMES, () -> colour(config() == null ? null : config().getRangePrayerColor(), 8), v -> set("rangePrayerColor", new Color(COLOURS[v]))),
		new Choice("Magic prayer", CW - 8 - 108, TOP_H - 48, 108, COLOUR_NAMES, () -> colour(config() == null ? null : config().getMagePrayerColor(), 8), v -> set("magePrayerColor", new Color(COLOURS[v]))),
	};

	private static XpDropConfig config() {
		return RuneLite.isRunning() ? RuneLite.getInstance(XpDropConfig.class) : null;
	}

	private static void set(String key, Object value) {
		if (RuneLite.isRunning()) {
			RuneLite.getInstance(ConfigManager.class).setConfiguration("xpdrop", key, value);
		}
	}

	/** The choice a colour is (its nearest in the list), or fallback when none is set. */
	static int colour(Color c, int fallback) {
		if (c == null) {
			return fallback;
		}
		int best = fallback, bestD = Integer.MAX_VALUE;
		for (int i = 0; i < COLOURS.length; i++) {
			int r = (COLOURS[i] >> 16 & 0xff) - c.getRed(), g = (COLOURS[i] >> 8 & 0xff) - c.getGreen(), b = (COLOURS[i] & 0xff) - c.getBlue();
			int d = r * r + g * g + b * b;
			if (d < bestD) {
				best = i;
				bestD = d;
			}
		}
		return best;
	}

	// ---- in the game loop: the window's clicks ----

	/** Over the window: nothing beneath it gets the menu. */
	public static boolean over() {
		return open && x0 >= 0 && Mouse.lastMouseX >= x0 && Mouse.lastMouseX < x0 + W && Mouse.lastMouseY >= y0 && Mouse.lastMouseY < y0 + H;
	}

	public static void menu() {
		if (!over() || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		while (MiniMenu.size > 1) {
			AcademyMenu.remove(MiniMenu.size - 1);
		}
	}

	public static void click() {
		if (!open || Mouse.clickButton != 1 || Mouse.clickTime == handledClick || !over()) {
			return;
		}
		handledClick = Mouse.clickTime;
		int x = Mouse.clickX - x0, y = Mouse.clickY - y0;
		for (int i = boxes.size() - 1; i >= 0; i--) {
			int[] b = boxes.get(i);
			if (x >= b[0] && y >= b[1] && x < b[0] + b[2] && y < b[1] + b[3]) {
				acts.get(i).run();
				return;
			}
		}
		dropFor = -1;
	}

	private static void close() {
		open = false;
		dropFor = -1;
	}

	// ---- drawing ----

	public static void draw() {
		if (!open || Fonts.p11Full == null || Fonts.b12Full == null) {
			return;
		}
		if (InterfaceList.topLevelInterface == 548) { // over the fixed game view, as OSRS's
			x0 = 13;
			y0 = 2;
		} else {
			x0 = Math.max(0, (GameShell.canvasWidth - W) / 2);
			y0 = Math.max(0, (GameShell.canvasHeight - H) / 2 - 40);
		}
		boxes.clear();
		acts.clear();
		AcademyOsrsUi.face(FACE, W, H, AcademyOsrsUi::window);
		AcademyOsrsUi.face(FACE_TOP, CW, TOP_H, AcademyOsrsUi::box);
		AcademyOsrsUi.face(FACE_BOTTOM, CW, BOTTOM_H, AcademyOsrsUi::box);
		if (!face(FACE, 0, 0)) {
			return; // OSRS's pieces aren't in sprites/osrs
		}
		hit(0, 0, W, H, () -> dropFor = -1); // the window's own clicks stop here
		int mx = Mouse.lastMouseX - x0, my = Mouse.lastMouseY - y0;
		Fonts.b12Full.renderCenter(JagString.of("Configure XP Drops"), x0 + W / 2, y0 + 22, ORANGE, 0);
		sprite(in(mx, my, W - 33, 6, 26, 23) ? CLOSE_OVER : CLOSE, W - 33, 6);
		hit(W - 33, 6, 26, 23, AcademyXpSetup::close);
		face(FACE_TOP, CX, CY);
		face(FACE_BOTTOM, CX, BOTTOM_Y);
		for (int i = 0; i < CHOICES.length; i++) {
			choice(i, mx, my);
		}
		preview();
		if (dropFor >= 0) {
			dropdown(mx, my);
		}
	}

	/** A box of the panel: its label over its field, the value and the dropdown's arrow. */
	private static void choice(int i, int mx, int my) {
		Choice c = CHOICES[i];
		int x = CX + c.x, y = CY + c.y;
		text(Fonts.p11Full, c.label, x + 2, y + 12, ORANGE);
		int fy = y + 18, v = Math.max(0, Math.min(c.names.length - 1, c.get.getAsInt()));
		field(x, fy, c.w, 20, in(mx, my, x, fy, c.w, 20) ? FIELD_OVER : FIELD);
		text(Fonts.p11Full, c.names[v], x + 5, fy + 14, WHITE);
		sprite(ARROW, x + c.w - 18, fy + 2);
		hit(x, fy, c.w, 20, () -> {
			if (dropFor == i) {
				dropFor = -1;
				return;
			}
			dropFor = i;
			dropX = x;
			dropW = c.w;
			dropY = fy + 20;
		});
	}

	/** The open dropdown's list over everything under its field. */
	private static void dropdown(int mx, int my) {
		Choice c = CHOICES[dropFor];
		int n = Math.min(DROP_ROWS, c.names.length), h = n * ROW + 2, current = c.get.getAsInt();
		field(dropX, dropY, dropW, h, FIELD);
		for (int k = 0; k < n; k++) {
			int ry = dropY + 1 + k * ROW, value = k;
			boolean hover = in(mx, my, dropX + 1, ry, dropW - 2, ROW);
			if (hover) {
				AcademyDraw.fillRect(x0 + dropX + 1, y0 + ry, dropW - 2, ROW, FIELD_OVER);
			}
			text(Fonts.p11Full, c.names[k], dropX + 5, ry + 12, k == current ? YELLOW : hover ? WHITE : ORANGE);
			hit(dropX + 1, ry, dropW - 2, ROW, () -> {
				c.set.accept(value);
				dropFor = -1;
			});
		}
	}

	/** The preview panel: a drop in the standard colour and one with a melee prayer on, as the plugin draws them. */
	private static void preview() {
		boolean icons = config() == null || !config().hideSkillIcons();
		int y = BOTTOM_Y + 34;
		text(Fonts.p11Full, "Preview", CX + 10, BOTTOM_Y + 18, ORANGE);
		drop(WOODCUTTING_ICON, "25", COLOURS[CHOICES[3].get.getAsInt()], icons, CX + CW / 3, y + 18);
		drop(ATTACK_ICON, "1,154", COLOURS[CHOICES[4].get.getAsInt()], icons, CX + 2 * CW / 3, y + 18);
		text(Fonts.p11Full, "Standard", CX + CW / 3 - 30, y + 46, MUTED);
		text(Fonts.p11Full, "With a melee prayer", CX + 2 * CW / 3 - 60, y + 46, MUTED);
	}

	private static void drop(int icon, String amount, int colour, boolean icons, int right, int baseline) {
		JagString t = JagString.of(amount);
		int x = right - Fonts.b12Full.getStringWidth(t);
		Fonts.b12Full.renderLeft(t, x0 + x, y0 + baseline, colour, 0);
		if (icons) {
			Sprite s = loaded(icon);
			if (s != null) {
				s.render(x0 + x - s.width - 2, y0 + baseline - 6 - s.height / 2);
			}
		}
	}

	private static boolean face(int id, int x, int y) {
		Object s = Component.sprites.get(id);
		if (!(s instanceof Sprite)) {
			return false;
		}
		((Sprite) s).render(x0 + x, y0 + y);
		return true;
	}

	private static void sprite(int id, int x, int y) {
		Sprite s = loaded(SpriteLoader.OSRS_BASE + id);
		if (s != null) {
			s.render(x0 + x, y0 + y);
		}
	}

	private static final java.util.Map<Integer, SoftwareSprite> sprites = new java.util.HashMap<>();

	private static Sprite loaded(int id) {
		return AcademyDraw.sprite(sprites.computeIfAbsent(id, k -> SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, k)));
	}

	/** A value's box, as All Settings' (a black edge, a lighter inner top and left). */
	private static void field(int x, int y, int w, int h, int fill) {
		x += x0;
		y += y0;
		AcademyDraw.fillRect(x, y, w, h, fill);
		AcademyDraw.drawRect(x, y, w, h, EDGE);
		AcademyDraw.drawHorizontalLine(x + 1, y + 1, w - 2, FIELD_LIGHT);
		AcademyDraw.drawVerticalLine(x + 1, y + 1, h - 2, FIELD_LIGHT);
	}

	private static void text(Font f, String s, int x, int y, int colour) {
		f.renderLeft(JagString.of(s), x0 + x, y0 + y, colour, 0);
	}

	private static boolean in(int mx, int my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	private static void hit(int x, int y, int w, int h, Runnable act) {
		boxes.add(new int[] {x, y, w, h});
		acts.add(act);
	}

	private AcademyXpSetup() {
	}
}
