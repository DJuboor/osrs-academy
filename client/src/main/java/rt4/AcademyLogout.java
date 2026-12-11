package rt4;

import java.util.ArrayList;
import java.util.List;
import net.runelite.client.RuneLite;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.worldhopper.WorldHopperConfig;

/**
 * academy: OSRS's Logout tab (its interface 182) and World Switcher (69) on 530's logout panel (182), side by side with
 * the wiki's screenshots (Logout button.png, World Switcher interface.png).
 *
 * The Logout view: "Use the buttons below to logout or switch worlds safely." over OSRS's grey World Switcher button
 * and its red "Click here to logout" (their faces OSRS's 812 and 813, stretched to OSRS's 141 x 32), the group in the
 * panel's middle. OSRS's "How much did you enjoy playing" stars above them are left out: they send a rating to Jagex,
 * and there is nobody here to send it to. 530's own text (component 0), its button's first piece (1, the red face)
 * and its clickable text (6, which the world handles) are moved to OSRS's places; its other pieces draw nothing.
 *
 * World Switcher opens the switcher in the same tab until its X closes it: "Current world - N" over the world list
 * (rt4.AcademyHop, the worlds this world lists, read again every few seconds while it shows), a row a world: OSRS's star
 * (gold for members, silver for free), its number (yellow for members, white for free), its player count and its
 * activity; the current world's row is green with its figures dimmed. The columns sort by their arrows (a second
 * click turns the order round). OSRS's flag column is left out: these worlds have no locations. A row's Switch hops
 * (AcademyHop.hop, as the World Hopper's sidebar does); Favourite puts it in the two rows at the bottom, which are the
 * World Hopper's favourites (its "favorite_N" settings, so the sidebar shows the same stars), and the door is Logout.
 * The world switcher's settings (OSRS's gear) are not built: its filters are for OSRS's world types.
 */
public final class AcademyLogout {
	static final int IFACE = 182;
	private static final int OLD = 7; // 530's components: text, five button pieces, the button's text (the world's 6)
	private static final int TEXT = 0, RED = 1, LOGOUT = 6;
	static final int W = 190, H = 261;
	// the Logout view: OSRS's text and buttons, the group in the panel's middle (OSRS's are under its rating stars)
	static final int BUTTON_X = 24, BUTTON_W = 141, BUTTON_H = 32, TEXT_Y = 71, TEXT_H = 30, SWITCH_Y = 110, LOGOUT_Y = 158;
	private static final int ORANGE = 0xff981f, BUTTON_TEXT = 0xf7f0df;
	private static final JagString SAFELY = JagString.of("Use the buttons below to<br>logout or switch worlds safely.");
	// the switcher: title row, rule, header with the sort arrows, the list and its scrollbar, the favourites and the door
	static final int TITLE_H = 22, RULE_Y = 23, HEAD_Y = 24, HEAD_H = 11, LIST_Y = 35, ROW = 16, ROWS = 12, LIST_W = 175, BAR_X = 175;
	static final int FOOT_RULE_Y = 228, FOOT_Y = 229, FAVOURITES = 2, FAV_W = 167;
	private static final int RULE = 0x685b43, HEAD = 0x241f18, LIST = 0x231e17, FOOT = 0x3d3428, CURRENT = 0x2e6120;
	private static final int MEMBERS = 0xf0f000, FREE = 0xe0e0e0, WHITE = 0xffffff, DIMMED = 0x7f7f7f;
	// the columns: star, number, players (right-aligned), activity; and the sort arrows over them
	static final int STAR_X = 0, NUM_X = 19, NUM_W = 22, PLAYERS_X = 42, PLAYERS_W = 24, ACTIVITY_X = 72;
	private static final int[] ARROW_X = {5, 27, 52, 105};
	static final int SORT_STAR = 0, SORT_WORLD = 1, SORT_PLAYERS = 2, SORT_ACTIVITY = 3;
	private static final long REFRESH_MS = 10_000;

	// sprites/sprites.json: academy/worldswitcher (cut from OSRS's World Switcher), and the faces made here
	static final int STAR_FREE = 31700, STAR_MEMBERS = 31701, CLOSE = 31702, SORT = 31703, SORT_ON = 31704, STAR_QUESTING = 33000;
	static final int FACE_SWITCH = 31705, FACE_LOGOUT = 31706, SORT_DOWN = 31707, SORT_ON_DOWN = 31708;
	private static final int GREY_BUTTON = 812, RED_BUTTON = 813, DOOR = 907;
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;

	private static AcademyOsrsUi ui;
	private static Component[] own, standIns;
	private static Component root, logoutView, switcher, title, list, switchHit, closeHit, doorHit;
	private static final Component[] arrows = new Component[4], arrowHits = new Component[4];
	private static final Component[][] rows = new Component[ROWS + FAVOURITES][]; // layer, background, star, number, players, activity, hit
	private static Component[] bar; // track, thumb middle, top, bottom, up, down
	private static final List<AcademyHop.HopWorld> shown = new ArrayList<>(); // the worlds on the list's rows, then the favourites'

	/** The switcher shows in place of the Logout view. */
	static boolean open;
	static int sort = SORT_WORLD, scroll;
	static boolean descending;
	private static volatile boolean refreshing;
	private static volatile long refreshedAt;
	private static long handledClick = -1;

	/** Called when an interface's components are decoded. */
	public static void loaded(int id) {
		Component[] old = InterfaceList.components[id];
		if (id != IFACE || old == null || old.length != OLD) {
			return;
		}
		own = java.util.Arrays.copyOf(old, OLD);
		standIns = new Component[OLD];
		for (int i = 0; i < OLD; i++) { // if1 components draw even when hidden: the switcher puts hidden stand-ins in their places
			standIns[i] = new Component();
			standIns[i].if3 = true;
			standIns[i].hidden = true;
			standIns[i].id = IFACE << 16 | i;
		}
		logoutLayout(old);
		ui = new AcademyOsrsUi(IFACE, old, OLD, 200);
		build();
		ui.finish();
	}

	/** 530's text and button at OSRS's places, as its text and red button. */
	private static void logoutLayout(Component[] old) {
		place(old[TEXT], 0, TEXT_Y, W, TEXT_H);
		place(old[RED], BUTTON_X, LOGOUT_Y, BUTTON_W, BUTTON_H);
		old[RED].spriteId = FACE_LOGOUT;
		for (int i = RED + 1; i < LOGOUT; i++) {
			old[i].spriteId = -1;
		}
		place(old[LOGOUT], BUTTON_X, LOGOUT_Y, BUTTON_W, BUTTON_H);
	}

	private static void place(Component c, int x, int y, int w, int h) {
		c.baseX = c.x = x;
		c.baseY = c.y = y;
		c.baseWidth = c.width = w;
		c.baseHeight = c.height = h;
	}

	private static void build() {
		root = ui.layer(null, 0, 0, W, H);
		Component anchor = ui.make(ui.next, root, 3, 0, 0, 1, 1); // drawn first: where the tab is on screen
		anchor.alpha = 255;
		ui.anchor(anchor);
		// the Logout view's World Switcher button (530's components are the rest of the view)
		logoutView = ui.layer(root, 0, 0, W, H);
		ui.sprite(logoutView, FACE_SWITCH, BUTTON_X, SWITCH_Y, BUTTON_W, BUTTON_H);
		Component label = ui.text(logoutView, BUTTON_X, SWITCH_Y, BUTTON_W, BUTTON_H, Sprites.b12FullId, BUTTON_TEXT, 1);
		label.text = JagString.of("World Switcher");
		switchHit = ui.hit(ui.next, logoutView, BUTTON_X, SWITCH_Y, BUTTON_W, BUTTON_H, "World Switcher");
		// the switcher
		switcher = ui.layer(root, 0, 0, W, H);
		title = ui.text(switcher, 0, 1, W, TITLE_H, Sprites.b12FullId, ORANGE, 1);
		ui.sprite(switcher, CLOSE, 160, 1, 21, 21);
		closeHit = ui.hit(ui.next, switcher, 160, 1, 21, 21, "Close");
		ui.rect(switcher, 0, RULE_Y, W, 1, RULE);
		ui.rect(switcher, 0, HEAD_Y, W, HEAD_H, HEAD);
		String[] sorts = {"Sort by type", "Sort by world", "Sort by players", "Sort by activity"};
		for (int i = 0; i < arrows.length; i++) {
			arrows[i] = ui.sprite(switcher, SORT, ARROW_X[i], HEAD_Y + 3, 7, 5);
			arrowHits[i] = ui.hit(ui.next, switcher, ARROW_X[i] - 3, HEAD_Y, 13, HEAD_H, sorts[i]);
		}
		ui.rect(switcher, 0, LIST_Y, LIST_W, FOOT_RULE_Y - LIST_Y, LIST);
		list = ui.layer(switcher, 0, LIST_Y, LIST_W, ROWS * ROW);
		for (int i = 0; i < ROWS; i++) {
			rows[i] = row(list, 0, i * ROW, LIST_W);
		}
		bar = scrollbar(switcher, BAR_X, LIST_Y, ROWS * ROW);
		ui.rect(switcher, 0, FOOT_RULE_Y, W, 1, RULE);
		ui.rect(switcher, 0, FOOT_Y, W, H - FOOT_Y, FOOT);
		for (int i = 0; i < FAVOURITES; i++) {
			rows[ROWS + i] = row(switcher, 0, FOOT_Y + i * ROW, FAV_W);
		}
		ui.sprite(switcher, AcademyOsrsUi.osrs(DOOR), 168, FOOT_Y + 1, 21, 30);
		doorHit = ui.hit(ui.next, switcher, 168, FOOT_Y + 1, 21, 30, "Logout");
	}

	/** A world's row: its background (the current world's green), star, number, players, activity, and the row's hit. */
	private static Component[] row(Component parent, int x, int y, int w) {
		Component layer = ui.layer(parent, x, y, w, ROW);
		Component back = ui.rect(layer, 0, 0, w, ROW, CURRENT);
		Component star = ui.sprite(layer, STAR_FREE, STAR_X, 0, 16, 16);
		Component number = ui.text(layer, NUM_X, 0, NUM_W, ROW, Sprites.p12FullId, FREE, 0);
		Component players = ui.text(layer, PLAYERS_X, 0, PLAYERS_W, ROW, Sprites.p12FullId, WHITE, 2);
		Component activity = ui.text(layer, ACTIVITY_X, 0, w - ACTIVITY_X, ROW, Sprites.p12FullId, ORANGE, 0);
		Component hit = ui.hit(ui.next, layer, 0, 0, w, ROW, "Switch", "Favourite");
		return new Component[] {layer, back, star, number, players, activity, hit};
	}

	/** OSRS's scrollbar at x, y, h high: the track, the thumb's middle, top and bottom, the arrows. */
	private static Component[] scrollbar(Component parent, int x, int y, int h) {
		Component track = ui.sprite(parent, AcademyOsrsUi.osrs(TRACK), x, y + 16, 16, h - 32);
		track.spriteTiling = true;
		Component middle = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_MIDDLE), x, y + 16, 16, h - 32);
		middle.spriteTiling = true;
		Component top = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_TOP), x, y + 16, 16, 5);
		Component bottom = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_BOTTOM), x, y + h - 21, 16, 5);
		Component up = ui.sprite(parent, AcademyOsrsUi.osrs(UP), x, y, 16, 16);
		Component down = ui.sprite(parent, AcademyOsrsUi.osrs(DOWN), x, y + h - 16, 16, 16);
		return new Component[] {track, middle, top, bottom, up, down};
	}

	public static void drawn(Component c, int x, int y) {
		if (ui != null) {
			ui.drawn(c, x, y);
		}
	}

	/** Every frame: the view, the faces, and the switcher's rows. */
	public static void update() {
		if (ui == null || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		for (int i = 0; i < OLD; i++) {
			ui.all[i] = open ? standIns[i] : own[i];
		}
		if (own[TEXT].text != SAFELY) { // OSRS's words over the world's 530 ones ("When you have finished playing ...")
			own[TEXT].text = SAFELY;
		}
		logoutView.hidden = open;
		switcher.hidden = !open;
		faces();
		if (open) {
			refresh();
			rows();
		}
	}

	private static void faces() {
		AcademyOsrsUi.face(FACE_SWITCH, BUTTON_W, BUTTON_H, s -> stretch(s, GREY_BUTTON));
		AcademyOsrsUi.face(FACE_LOGOUT, BUTTON_W, BUTTON_H, s -> stretch(s, RED_BUTTON));
		AcademyOsrsUi.face(SORT_DOWN, 7, 5, s -> flip(s, SORT));
		AcademyOsrsUi.face(SORT_ON_DOWN, 7, 5, s -> flip(s, SORT_ON));
	}

	/**
	 * OSRS's 85 x 22 stone button face (a transparent pixel round it) at 141 x 32: its chamfered corners (5 px) kept,
	 * its edges and its stone tiled between them.
	 */
	static void stretch(SoftwareSprite s, int face) {
		SoftwareSprite p = AcademyOsrsUi.piece(face);
		int c = 6, pw = p.width - 2, ph = p.height - 2; // the face inside its margin; corners c square
		for (int y = 0; y < s.height; y++) {
			int sy = y < c ? y : y >= s.height - c ? ph - (s.height - y) : c + (y - c) % (ph - 2 * c);
			for (int x = 0; x < s.width; x++) {
				int sx = x < c ? x : x >= s.width - c ? pw - (s.width - x) : c + (x - c) % (pw - 2 * c);
				s.pixels[y * s.width + x] = p.pixels[(sy + 1) * p.width + sx + 1];
			}
		}
	}

	/** The sort arrow upside down: a column sorted the other way. */
	private static void flip(SoftwareSprite s, int arrow) {
		SoftwareSprite p = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, arrow);
		for (int y = 0; y < s.height; y++) {
			System.arraycopy(p.pixels, (p.height - 1 - y) * p.width, s.pixels, y * s.width, Math.min(s.width, p.width));
		}
	}

	/** The world list read again off the game thread, now and then while the switcher shows. */
	private static void refresh() {
		long now = System.currentTimeMillis();
		if (refreshing || now - refreshedAt < REFRESH_MS) {
			return;
		}
		refreshing = true;
		refreshedAt = now;
		Thread t = new Thread(() -> {
			try {
				AcademyHop.refresh();
			} finally {
				refreshing = false;
			}
		}, "world-switcher");
		t.setDaemon(true);
		t.start();
	}

	/** The listed worlds and the current one (which may be unlisted, as a test world is) in the chosen order. */
	static List<AcademyHop.HopWorld> sorted(List<AcademyHop.HopWorld> worlds, int current, int sort, boolean descending) {
		List<AcademyHop.HopWorld> out = new ArrayList<>();
		for (AcademyHop.HopWorld w : worlds) {
			if (!w.unlisted() || w.id == current) {
				out.add(w);
			}
		}
		java.util.Comparator<AcademyHop.HopWorld> by;
		switch (sort) {
			case SORT_STAR: by = java.util.Comparator.comparing((AcademyHop.HopWorld w) -> !w.members()); break;
			case SORT_PLAYERS: by = java.util.Comparator.comparingInt((AcademyHop.HopWorld w) -> w.players); break;
			case SORT_ACTIVITY: by = java.util.Comparator.comparing((AcademyHop.HopWorld w) -> activity(w).toLowerCase()); break;
			default: by = java.util.Comparator.comparingInt((AcademyHop.HopWorld w) -> w.number);
		}
		by = by.thenComparingInt(w -> w.id);
		out.sort(descending ? by.reversed() : by);
		return out;
	}

	static String activity(AcademyHop.HopWorld w) {
		return w.activity == null || w.activity.isEmpty() ? "-" : w.activity;
	}

	private static void rows() {
		int current = AcademyHop.currentWorld();
		title.text = JagString.of("Current world - " + current);
		for (int i = 0; i < arrows.length; i++) {
			boolean on = i == sort;
			arrows[i].spriteId = on ? descending ? SORT_ON_DOWN : SORT_ON : SORT;
		}
		List<AcademyHop.HopWorld> worlds = sorted(AcademyHop.worlds(), current, sort, descending);
		scroll = Math.max(0, Math.min(scroll, Math.max(0, worlds.size() - ROWS)));
		shown.clear();
		for (int i = 0; i < ROWS; i++) {
			AcademyHop.HopWorld w = scroll + i < worlds.size() ? worlds.get(scroll + i) : null;
			shown.add(w);
			fill(rows[i], w, current, LIST);
		}
		List<AcademyHop.HopWorld> favourites = favourites(worlds);
		for (int i = 0; i < FAVOURITES; i++) {
			AcademyHop.HopWorld w = i < favourites.size() ? favourites.get(i) : null;
			shown.add(w);
			fill(rows[ROWS + i], w, current, FOOT);
		}
		thumb(worlds.size());
	}

	private static void fill(Component[] row, AcademyHop.HopWorld w, int current, int back) {
		row[0].hidden = w == null;
		if (w == null) {
			return;
		}
		boolean here = w.id == current;
		row[1].hidden = !here;
		row[1].color = CURRENT;
		row[2].spriteId = w.questing() ? STAR_QUESTING : w.members() ? STAR_MEMBERS : STAR_FREE; // OSRS marks a speedrun world teal
		row[3].text = JagString.of(Integer.toString(w.number));
		row[3].color = here ? DIMMED : w.members() ? MEMBERS : FREE;
		row[4].text = JagString.of(w.players < 0 ? "-" : Integer.toString(w.players));
		row[4].color = here ? DIMMED : WHITE;
		row[5].text = JagString.of(fit(activity(w), row[5].width));
		boolean favourite = favourite(w.id);
		AcademyOsrsUi.setOps(row[6], "Switch", favourite ? null : "Favourite", favourite ? "Unfavourite" : null);
		row[6].optionBase = JagString.of("<col=ff9040>World " + w.number);
	}

	/** The text cut to width with "...", as OSRS's activity column. */
	static String fit(String text, int width) {
		Font f = Fonts.p12Full;
		if (f == null || f.getStringWidth(JagString.of(text)) <= width) {
			return text;
		}
		String s = text;
		while (s.length() > 0 && f.getStringWidth(JagString.of(s + "...")) > width) {
			s = s.substring(0, s.length() - 1);
		}
		return s.trim() + "...";
	}

	/** The thumb's height and place for n worlds, ROWS of them showing. */
	private static void thumb(int n) {
		int track = ROWS * ROW - 32, y0 = LIST_Y + 16;
		int th = n <= ROWS ? track : Math.max(10, track * ROWS / n);
		int ty = n <= ROWS ? y0 : y0 + scroll * (track - th) / (n - ROWS);
		bar[1].y = bar[1].baseY = ty;
		bar[1].height = bar[1].baseHeight = th;
		bar[2].y = bar[2].baseY = ty;
		bar[3].y = bar[3].baseY = ty + th - 5;
	}

	// ---- favourites: the World Hopper's ----

	private static ConfigManager config() {
		return RuneLite.isRunning() ? RuneLite.getInstance(ConfigManager.class) : null;
	}

	static boolean favourite(int world) {
		ConfigManager c = config();
		return c != null && Boolean.parseBoolean(c.getConfiguration(WorldHopperConfig.GROUP, "favorite_" + world));
	}

	/** The favourites among the listed worlds, by world: the first two take the bottom rows. */
	private static List<AcademyHop.HopWorld> favourites(List<AcademyHop.HopWorld> worlds) {
		List<AcademyHop.HopWorld> out = new ArrayList<>();
		for (AcademyHop.HopWorld w : worlds) {
			if (favourite(w.id)) {
				out.add(w);
			}
		}
		out.sort(java.util.Comparator.comparingInt(w -> w.id));
		return out;
	}

	static void setFavourite(int world, boolean on) { // academy: the title screen's world select stars too
		ConfigManager c = config();
		if (c == null) {
			return;
		}
		if (on) {
			c.setConfiguration(WorldHopperConfig.GROUP, "favorite_" + world, "true");
		} else {
			c.unsetConfiguration(WorldHopperConfig.GROUP, "favorite_" + world);
		}
	}

	// ---- the clicks ----

	/** A menu row is about to run; true when it was one of the tab's own, handled here. */
	public static boolean doAction(int i) {
		short action = MiniMenu.actions[i];
		if (ui == null || MiniMenu.intArgs2[i] >>> 16 != IFACE || action != MiniMenu.UNKNOWN_9 && action != MiniMenu.UNKNOWN_1003) {
			return false;
		}
		int id = MiniMenu.intArgs2[i], op = (int) MiniMenu.keys[i];
		if (id == switchHit.id) {
			open = true;
			scroll = 0;
			refreshedAt = 0;
		} else if (id == closeHit.id) {
			open = false;
		} else if (id == doorHit.id) {
			// the Logout button (182:6), as MiniMenu sends it: the world says no in combat or mid-teleport
			AcademyWatch.loggedOutByPlayer(); // the player's own Logout ends a watch
			Protocol.outboundBuffer.p1isaac(10);
			Protocol.outboundBuffer.p4(IFACE << 16 | LOGOUT);
		} else {
			for (int a = 0; a < arrowHits.length; a++) {
				if (id == arrowHits[a].id) {
					descending = sort == a && !descending;
					sort = a;
					return true;
				}
			}
			for (int r = 0; r < rows.length; r++) {
				if (id == rows[r][6].id) {
					AcademyHop.HopWorld w = r < shown.size() ? shown.get(r) : null;
					if (w != null) {
						row(w, op);
					}
					return true;
				}
			}
			return false;
		}
		return true;
	}

	private static void row(AcademyHop.HopWorld w, int op) {
		if (op == 1) {
			String refused = AcademyHop.hop(w.id);
			if (refused != null) {
				AcademyRuneLite.gameMessage(refused);
			}
		} else if (op == 2) {
			if (favourites(sorted(AcademyHop.worlds(), AcademyHop.currentWorld(), SORT_WORLD, false)).size() >= FAVOURITES) {
				AcademyRuneLite.gameMessage("You can only have " + FAVOURITES + " favourite worlds.");
			} else {
				setFavourite(w.id, true);
			}
		} else if (op == 3) {
			setFavourite(w.id, false);
		}
	}

	/** In the game loop, before the wheel can zoom: the wheel and the scrollbar's arrows and track move the list. */
	public static void click() {
		if (ui == null || !open || InterfaceList.components[IFACE] != ui.all) {
			return;
		}
		if (MouseWheel.wheelRotation != 0 && (ui.over(list) || ui.over(bar[0]))) {
			scroll += MouseWheel.wheelRotation;
			AcademyZoom.consumed = true;
		}
		if (Mouse.clickButton != 1 || Mouse.clickTime == handledClick || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		int mx = Mouse.clickX, my = Mouse.clickY;
		if (ui.at(bar[4], mx, my)) {
			scroll--;
		} else if (ui.at(bar[5], mx, my)) {
			scroll++;
		} else if (ui.at(bar[0], mx, my)) {
			scroll += my < ui.screenY(bar[1]) ? -ROWS : ROWS;
		} else {
			return;
		}
		handledClick = Mouse.clickTime;
	}

	private AcademyLogout() {
	}
}
