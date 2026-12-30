package rt4;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * academy: OSRS's floating world map: a window over the game that is moved by its top edge, sized by the others and read
 * while playing, fighting included. Laid out and worked as OSRS's (interface 595): the key at its left, whose rows flash
 * their icons; search over the map's names; the list of maps; zoom in five steps; the overview; "You are here", an arrow
 * at the edge while it is out of view; the links within a map and the icons that open another. The map itself is
 * AcademyWorldMapData's, drawn by the world map's own renderer. RuneLite's points (WorldMapOverlay), Quest Helper's, the
 * clue scrolls' and the routes draw over it through WorldMap.academyViewArea and academyToCanvas, as on the full screen.
 * The minimap's globe opens it; its second option, Fullscreen, is the world's own window (755) as before.
 */
public final class AcademyWorldMap {
	/** OSRS's own action for this window's rows, beside the compass's. */
	static final short ACTION = 1505;
	private static final int BORDER = 6, BAR = 33, MIN_H = 280, HOME_W = 512, HOME_H = 334, MOST_H = 1200;
	private static final int ROW = 16, TOGGLE = 21, TOGGLES = 5, LIST_ROW = 15, LIST_H = 124, SCROLL_W = 16;
	private static final int ORANGE = 0xff981f, WHITE = 0xffffff, GREY = 0x9f9f9f, YELLOW = 0xffff00, HOP = 0xcfcf00;
	private static final String BASE = "<col=ff9040>";
	/** The zooms as the map's files number them, and each one's pixels a tile. */
	private static final int[] ZOOMS = {37, 50, 75, 100, 200};
	private static final float[] PIXELS = {1.5F, 2F, 3F, 4F, 8F};
	// OSRS's sprites (sprites/osrs): the marker and its arrows, its small one, the lightning, the crossed-out toggle,
	// the magnifier, the dropdown's arrow, close, and the two buttons' maps (90003 and 90004, OSRS's models as they show)
	private static final int HERE = 1539, ARROW = 1540, ARROW_CORNER = 1541, HERE_SMALL = 4553, CLUE_SMALL = 4555, EFFECTS = 650, CROSS = 520;
	private static final int MAGNIFIER = 1043, UP = 773, DOWN = 788, CLOSE = 535, CLOSE_OVER = 536, KEY_ICON = 90003, OVERVIEW_ICON = 90004;
	private static final int BUTTON_OUT = 929, BUTTON_IN = 921, BACKING = 297;
	private static final int CLICK_SOUND = 2266;

	/** What each of the map's icons is (MapList.sprites' order), by OSRS's words, and its heading in the key; null: not one of the key's. */
	private static final String[] GROUPS = {"Game features", "Tutors", "Training", "Shopping"};
	private static final String[] NAMES = new String[128];
	/** The Skilling master's icon, past 530's own (server/tools/cache MapIcon.kt SKILLING_ICON). */
	private static final int SKILLING_MASTER = 98;
	private static final int[] GROUP = new int[128];

	private static void names(int group, Object... idsAndNames) {
		for (int i = 0; i < idsAndNames.length; i += 2) {
			NAMES[(Integer) idsAndNames[i]] = (String) idsAndNames[i + 1];
			GROUP[(Integer) idsAndNames[i]] = group;
		}
	}

	static {
		names(0, 5, "Bank", 6, "Quest", 12, "Dungeon", 19, "Altar", 38, "Minigame", 52, "Hairdresser", 54, "Makeover Mage", 56, "Transportation",
			57, "House portal", 70, "Agility shortcut", 72, "Holiday event", 74, "Achievement Diary", 94, "Distraction & Diversion");
		names(1, 55, "Lumbridge Guide");
		names(2, 8, "Mining site", 9, "Furnace", 10, "Anvil", 11, "Combat training", 26, "Fishing spot", 34, "Rare trees", 35, "Spinning wheel",
			39, "Water source", 40, "Cooking range", 42, "Pottery wheel", 43, "Windmill", 49, "Agility training", 51, "Slayer Master", SKILLING_MASTER, "Skilling Master", 53, "Farming patch",
			59, "Loom", 60, "Brewery", 61, "Dairy churn", 63, "Hunter training", 71, "Woodcutting stump", 73, "Sandpit", 76, "Summoning obelisk",
			93, "Mini obelisk", 95, "Beacon");
		names(3, 0, "General store", 1, "Sword shop", 2, "Magic shop", 3, "Axe shop", 4, "Helmet shop", 7, "Amulet shop", 13, "Staff shop",
			14, "Platebody shop", 15, "Platelegs shop", 16, "Scimitar shop", 17, "Archery shop", 18, "Shield shop", 20, "Herbalist", 21, "Jewellery shop",
			22, "Gem shop", 23, "Crafting shop", 24, "Candle shop", 25, "Fishing shop", 27, "Clothes shop", 28, "Apothecary", 29, "Silk trader",
			30, "Kebab seller", 31, "Pub", 32, "Mace shop", 33, "Tannery", 36, "Food shop", 37, "Cookery shop", 41, "Plateskirt shop", 44, "Mining shop",
			45, "Chainmail shop", 46, "Silver shop", 47, "Fur trader", 48, "Spice shop", 50, "Vegetable store", 58, "Farming shop", 65, "Hunter shop",
			67, "Estate agent", 68, "Sawmill", 77, "Summoning shop", 78, "Grand Exchange", 79, "Exchange: herbs", 80, "Exchange: logs", 81, "Exchange: weapons",
			82, "Exchange: ores", 83, "Exchange: food", 84, "Exchange: runes", 92, "Pet shop");
	}

	// ---- what is kept (academy-settings.json: "worldMap") ----

	private static int x = -1, y = -1, w = HOME_W, h = HOME_H;
	private static boolean key = true;
	/** You are here, Intra-map links, Map labels, Icon tooltips, Effects. */
	private static final boolean[] shows = {true, true, true, true, true};
	private static final String[] SHOWS = {"'You are here'", "Intra-map links", "Map labels", "Icon tooltips", "Effects"};
	private static final int S_HERE = 0, S_LINKS = 1, S_LABELS = 2, S_TIPS = 3, S_EFFECTS = 4;

	// ---- the window's state ----

	public static boolean open;
	private static AcademyWorldMapData.Place place;
	private static AcademyWorldMapData.Loaded map;
	private static double viewX, viewY; // the display tile at the view's middle
	private static double panX = Double.NaN, panY;
	private static float pixels = 4F, pixelsTo = 4F;
	private static int[] jump; // {display x, y} to open the loading map at; null: its own start
	private static boolean overview, list, searching;
	private static final StringBuilder search = new StringBuilder();
	private static int[] found; // the search's place on the map, for Enter
	private static int keyScroll, listScroll;
	private static int flashing = -1, flashFrom;
	private static long shutAt;
	/** Where the player was last seen: {world x, y, plane}, and whether the window showed their map then. */
	private static int[] was;
	private static boolean following;

	// the last drawn frame's layout: the map's view, and what is clicked
	private static int mapX, mapY, mapW, mapH, drawnLoop = -100;
	private static Rectangle overviewAt, listAt, keyAt;

	/** A box of the window that does something: its words in the menu, and what it does. */
	private static final class Hit {
		final int x, y, w, h;
		final String op, base;
		final Runnable act;

		Hit(int x, int y, int w, int h, String op, String base, Runnable act) {
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.op = op;
			this.base = base;
			this.act = act;
		}

		boolean has(int px, int py) {
			return px >= x && py >= y && px < x + w && py < y + h;
		}
	}

	private static List<Hit> hits = new ArrayList<>(), drawing = new ArrayList<>();
	/** The rows put in the menu, by their entries' keys; kept while the menu is open. */
	private static final List<Runnable> rows = new ArrayList<>();

	private static final int D_NONE = 0, D_MAP = 1, D_WINDOW = 2, D_OVERVIEW = 3, D_KEY = 4, D_LIST = 5;
	private static final int LEFT = 1, RIGHT = 2, TOP = 4, BOTTOM = 8, MOVE = 16;
	private static int drag, edges, dragX, dragY;
	private static double dragViewX, dragViewY;
	private static int[] from; // the window as the drag began
	private static int[] preview; // the window as it would be let go now
	private static long handled = -1;

	// ---- opening ----

	/** The globe's floating option and Ctrl+M. */
	public static void toggle() {
		if (open) {
			shut();
		} else {
			show();
		}
	}

	static void show() {
		if (open || client.gameState != 30 || fullScreen()) {
			return;
		}
		open = true;
		list = false;
		overview = false;
		drag = D_NONE;
		was = null;
		int[] here = player();
		AcademyWorldMapData.Place at = here == null ? null : AcademyWorldMapData.at(here[0], here[1], here[2]);
		if (at == null) {
			at = here == null || here[0] >= 6400 ? AcademyWorldMapData.place(AcademyWorldMapData.SURFACE) : AcademyWorldMapData.around(here[0], here[1], here[2]);
		}
		select(at, null);
	}

	static void shut() {
		if (!open) {
			return;
		}
		open = false;
		endSearch();
		list = false;
		drag = D_NONE;
		preview = null;
		shutAt = System.currentTimeMillis();
		AcademySettings.persist();
	}

	/** The game was left: shut, and its memory freed. */
	static void left() {
		open = false;
		endSearch();
		preview = null;
		drag = D_NONE;
		place = null;
		map = null;
		view = null;
		overviewPicture = null;
		AcademyWorldMapData.clear();
	}

	/** The world's own map window is up in the game's place. */
	private static boolean fullScreen() {
		return InterfaceList.topLevelInterface == 755;
	}

	/** Shows [to]: at display tile [at], or where the player is on it, or its own start. */
	private static void select(AcademyWorldMapData.Place to, int[] at) {
		if (to == null) {
			return;
		}
		int[] here = player();
		if (at == null && here != null) {
			at = to.toDisplay(here[0], here[1], here[2]);
		}
		if (place != to) {
			place = to;
			map = null;
			view = null;
			overviewPicture = null;
			flashing = -1;
			for (int i = 0; i < ZOOMS.length; i++) {
				if (ZOOMS[i] == to.zoom) {
					pixels = pixelsTo = PIXELS[i];
				}
			}
			keyRows = null;
		}
		panX = Double.NaN;
		viewX = (at == null ? to.center[0] : at[0]) + 0.5;
		viewY = (at == null ? to.center[1] : at[1]) + 0.5;
		list = false;
	}

	/** RuneLite's setWorldMapPositionTarget: the map moved to world tile [wx], [wy], on the map that holds it. */
	public static void focus(int wx, int wy, int plane) {
		if (!open) {
			if (WorldMap.component != null && WorldMap.loadPercentage == 100) {
				WorldMap.panToCoords(wx, wy);
			}
			return;
		}
		int[] at = place == null ? null : place.toDisplay(wx, wy, plane);
		if (at != null) {
			pan(at[0] + 0.5, at[1] + 0.5);
			return;
		}
		AcademyWorldMapData.Place other = AcademyWorldMapData.at(wx, wy, plane);
		if (other != null) {
			select(other, other.toDisplay(wx, wy, plane));
		}
	}

	private static void pan(double tx, double ty) {
		panX = tx;
		panY = ty;
	}

	/** The player's world tile {x, y, plane}; null: none, or in an instance, which is no place on a map. */
	private static int[] player() {
		if (PlayerList.self == null) {
			return null;
		}
		return new int[] {(PlayerList.self.xFine >> 7) + Camera.originX, (PlayerList.self.yFine >> 7) + Camera.originY, Player.plane};
	}

	/** Where the player's marker stands on the map shown, between tiles as they walk; null: not on it. */
	private static double[] marker() {
		int[] here = player();
		int[] at = here == null || place == null ? null : place.toDisplay(here[0], here[1], here[2]);
		return at == null ? null : new double[] {at[0] + (PlayerList.self.xFine & 0x7F) / 128.0, at[1] + (PlayerList.self.yFine & 0x7F) / 128.0};
	}

	// ---- for what draws over the map (WorldMap.academyViewArea, academyToCanvas) ----

	/** The map's view on the canvas while the window shows one; null: it does not. */
	public static Rectangle viewArea() {
		return open && map != null && client.loop - drawnLoop <= 5 ? new Rectangle(mapX, mapY, mapW, mapH) : null;
	}

	/** Where world tile [wx], [wy]'s middle is on the canvas ([plane] -1: whichever is on the map); null: on another map. */
	public static Point toCanvas(int wx, int wy, int plane) {
		int[] at = place == null ? null : place.toDisplay(wx, wy, plane);
		return at == null ? null : new Point(screenX(at[0] + 0.5), screenY(at[1] + 0.5));
	}

	/** What the window has over its map now (the overview, the list of maps): nothing may be drawn there. */
	public static List<Rectangle> covers() {
		if (!open) {
			return clearAt == null ? java.util.Collections.emptyList() : java.util.Collections.singletonList(clearAt);
		}
		List<Rectangle> out = new ArrayList<>();
		if (clearAt != null) {
			out.add(clearAt);
		}
		if (overviewAt != null) {
			out.add(overviewAt);
		}
		if (listAt != null) {
			out.add(listAt);
		}
		return out;
	}

	private static int pluginTip = -100;

	/** RuneLite's tooltip shows this frame: the icon's own does not, as in OSRS with it. */
	public static void pluginTooltip() {
		pluginTip = client.loop;
	}

	private static int screenX(double tx) {
		return mapX + mapW / 2 + (int) Math.round((tx - viewX) * pixels);
	}

	private static int screenY(double ty) {
		return mapY + mapH / 2 - (int) Math.round((ty - viewY) * pixels);
	}

	private static double tileX(int sx) {
		return viewX + (sx - mapX - mapW / 2) / pixels;
	}

	private static double tileY(int sy) {
		return viewY - (sy - mapY - mapH / 2) / pixels;
	}

	// ---- input ----

	/** The window has the pointer: nothing under it is hovered, clicked or scrolled. */
	public static boolean over() {
		return at(Mouse.lastMouseX, Mouse.lastMouseY);
	}

	static boolean at(int px, int py) {
		return open && client.loop - drawnLoop <= 5 && px >= x && py >= y && px < x + w && py < y + h;
	}

	/** The search has the keyboard. */
	static boolean typing() {
		return open && searching;
	}

	/** The frame's key queue, first: Ctrl+M; with the window open its search's typing, and Esc. True: it took all of it. */
	static boolean keys() {
		int kept = 0;
		boolean typed = typing();
		for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
			int code = InterfaceList.keyCodes[i], c = InterfaceList.keyChars[i];
			if (code == Keyboard.CODE_MAP[java.awt.event.KeyEvent.VK_M] && Keyboard.pressedKeys[Keyboard.KEY_CTRL] && !fullScreen()) {
				sound();
				toggle();
			} else if (typed) {
				type(code, c);
			} else if (code == 13 && open && !Cs1ScriptRunner.isMenuOpen) {
				sound();
				if (list) {
					list = false;
				} else {
					shut();
				}
			} else {
				InterfaceList.keyCodes[kept] = code;
				InterfaceList.keyChars[kept++] = c;
			}
		}
		InterfaceList.keyQueueSize = kept;
		return typed;
	}

	private static void type(int code, int c) {
		if (code == 13) {
			sound();
			endSearch();
		} else if (code == Keyboard.KEY_ENTER) {
			if (found != null) {
				sound();
				pan(found[0] + 0.5, found[1] + 0.5);
				endSearch();
			}
		} else if (code == Keyboard.KEY_BACK_SPACE) {
			if (search.length() > 0) {
				search.setLength(search.length() - 1);
			}
		} else if (c >= 32 && c < 127 && search.length() < 40) {
			search.append((char) c);
		}
	}

	private static void endSearch() {
		searching = false;
		search.setLength(0);
		found = null;
	}

	private static int[] mouse;

	/** Before the interfaces are processed: with the pointer on the window they see none of it (unshield puts it back). */
	static void shield() {
		mouse = null;
		if (!open || Cs1ScriptRunner.isMenuOpen || !over() && drag == D_NONE && !(Mouse.clickButton != 0 && at(Mouse.clickX, Mouse.clickY))) {
			return;
		}
		mouse = new int[] {Mouse.clickButton, Mouse.pressedButton, Mouse.lastMouseX, Mouse.lastMouseY, MouseWheel.wheelRotation};
		Mouse.clickButton = 0;
		Mouse.lastMouseX = -10000;
		Mouse.lastMouseY = -10000;
		MouseWheel.wheelRotation = 0;
	}

	static void unshield() {
		if (mouse != null) {
			Mouse.clickButton = mouse[0];
			Mouse.pressedButton = mouse[1];
			Mouse.lastMouseX = mouse[2];
			Mouse.lastMouseY = mouse[3];
			MouseWheel.wheelRotation = mouse[4];
			mouse = null;
		}
	}

	/** In the game loop, after the interfaces: the map's movement, the wheel, drags. */
	static void loop() {
		if (!open) {
			if (shutAt != 0 && AcademyWorldMapData.holding() && System.currentTimeMillis() - shutAt > 60_000) {
				AcademyWorldMapData.clear(); // a minute shut: its memory back to the game
				map = null;
				view = null;
				overviewPicture = null;
				shutAt = 0;
			}
			return;
		}
		if (fullScreen()) {
			shut();
			return;
		}
		int px = Mouse.lastMouseX, py = Mouse.lastMouseY;
		if (!Cs1ScriptRunner.isMenuOpen) {
			wheel(px, py);
			if (drag != D_NONE) {
				if (Mouse.pressedButton == 0) {
					release();
				} else {
					drag(px, py);
				}
			} else if (Mouse.clickButton == 1 && Mouse.clickTime != handled && at(Mouse.clickX, Mouse.clickY)) {
				handled = Mouse.clickTime;
				press(Mouse.clickX, Mouse.clickY);
			} else if (Mouse.clickButton == 1 && Mouse.clickTime != handled && searching) {
				handled = Mouse.clickTime;
				endSearch(); // a click on the game: the keyboard is the game's again
			}
		}
		follow();
		move();
	}

	private static void wheel(int px, int py) {
		int turn = MouseWheel.wheelRotation;
		if (turn == 0 || !over()) {
			return;
		}
		AcademyZoom.consumed = true;
		if (listAt != null && listAt.contains(px, py)) {
			listScroll += turn * LIST_ROW * 2;
		} else if (keyAt != null && keyAt.contains(px, py)) {
			keyScroll += turn * ROW * 2;
		} else if (onMap(px, py)) {
			zoom(turn < 0 ? 1 : -1);
		}
	}

	private static boolean onMap(int px, int py) {
		return px >= mapX && py >= mapY && px < mapX + mapW && py < mapY + mapH && (overviewAt == null || !overviewAt.contains(px, py))
			&& (listAt == null || !listAt.contains(px, py)) && (clearAt == null || !clearAt.contains(px, py));
	}

	private static int step() {
		for (int i = 0; i < PIXELS.length; i++) {
			if (pixelsTo <= PIXELS[i]) {
				return i;
			}
		}
		return PIXELS.length - 1;
	}

	private static void zoom(int by) {
		int to = step() + by;
		if (to >= 0 && to < PIXELS.length) {
			pixelsTo = PIXELS[to];
		}
	}

	private static void press(int px, int py) {
		if (AcademyPhone.on) {
			for (Hit t : hits) { // a tap: the pointer has left the screen with the finger, so the menu has no row for it
				if (t.act != null && t.has(px, py)) {
					t.act.run();
					return;
				}
			}
		}
		int e = edge(px, py);
		dragX = px;
		dragY = py;
		if (e != 0) {
			drag = D_WINDOW;
			edges = e;
			from = new int[] {x, y, w, h};
			preview = from.clone();
			return;
		}
		if (list && (listAt == null || !listAt.contains(px, py)) && !over(hits, px, py)) {
			list = false;
			return;
		}
		if (listAt != null && listAt.contains(px, py)) {
			drag = px >= listAt.x + listAt.width - SCROLL_W - 2 ? D_LIST : D_NONE;
		} else if (overviewAt != null && overviewAt.contains(px, py)) {
			drag = D_OVERVIEW;
		} else if (keyAt != null && keyAt.contains(px, py)) {
			drag = px >= keyAt.x + keyAt.width - SCROLL_W ? D_KEY : D_NONE;
		} else if (onMap(px, py) && map != null && !over(hits, px, py)) {
			boolean staff = Keyboard.pressedKeys[Keyboard.KEY_CTRL] && LoginManager.staffModLevel > 0;
			int[] at = place.toWorld((int) Math.floor(tileX(px)), (int) Math.floor(tileY(py)));
			if (at != null && Keyboard.pressedKeys[Keyboard.KEY_SHIFT]) { // as on the full screen: a route there
				AcademyChat.runCommand("/route " + at[0] + " " + at[1] + " " + at[2] + (Keyboard.pressedKeys[Keyboard.KEY_ALT] ? " wild" : ""));
				return;
			}
			if (at != null && staff) {
				Cheat.teleport(at[0], at[1], at[2]);
				return;
			}
			drag = D_MAP;
			dragViewX = viewX;
			dragViewY = viewY;
			panX = Double.NaN;
		}
		if (drag != D_NONE) {
			drag(px, py);
		}
	}

	private static boolean over(List<Hit> on, int px, int py) {
		for (Hit t : on) {
			if (t.act != null && t.has(px, py)) {
				return true;
			}
		}
		return false;
	}

	/** The window's edges at a point: the top moves it, the others size it (OSRS's); a corner both its sides. */
	private static int edge(int px, int py) {
		int e = 0;
		int reach = AcademyPhone.on ? BORDER * 2 : BORDER;
		if (py < y + reach) {
			if (px >= x + reach && px < x + w - reach) {
				return MOVE;
			}
			e |= TOP;
		} else if (py >= y + h - reach) {
			e |= BOTTOM;
		}
		if (px < x + reach) {
			e |= LEFT;
		} else if (px >= x + w - reach) {
			e |= RIGHT;
		}
		return e;
	}

	private static void drag(int px, int py) {
		if (drag == D_MAP) {
			viewX = dragViewX - (px - dragX) / pixels;
			viewY = dragViewY + (py - dragY) / pixels;
		} else if (drag == D_WINDOW) {
			int dx = px - dragX, dy = py - dragY, l = from[0], t = from[1], r = l + from[2], b = t + from[3];
			int minW = minWidth(), cw = GameShell.canvasWidth, ch = GameShell.canvasHeight;
			if (edges == MOVE) {
				preview = new int[] {clamp(l + dx, 0, cw - from[2]), clamp(t + dy, 0, ch - from[3]), from[2], from[3]};
				return;
			}
			if ((edges & LEFT) != 0) {
				l = clamp(l + dx, 0, Math.max(0, r - minW));
			}
			if ((edges & RIGHT) != 0) {
				r = clamp(r + dx, Math.min(cw, l + minW), cw);
			}
			if ((edges & TOP) != 0) {
				t = clamp(t + dy, 0, Math.max(0, b - MIN_H));
			}
			if ((edges & BOTTOM) != 0) {
				b = clamp(b + dy, Math.min(ch, t + MIN_H), ch);
			}
			preview = new int[] {l, t, r - l, b - t};
		} else if (drag == D_OVERVIEW && map != null && overviewAt != null) {
			AcademyFleetMap.Area a = map.area;
			viewX = a.originX + clamp(px - overviewAt.x, 0, overviewAt.width) * a.width / (double) overviewAt.width;
			viewY = a.originY + a.length - clamp(py - overviewAt.y, 0, overviewAt.height) * a.length / (double) overviewAt.height;
			panX = Double.NaN;
		} else if (drag == D_KEY && keyAt != null) {
			keyScroll = scrollTo(py, keyAt.y, keyAt.height, keyTall);
		} else if (drag == D_LIST && listAt != null) {
			listScroll = scrollTo(py, listAt.y + 2, listAt.height - 4, listTall);
		}
	}

	private static void release() {
		if (drag == D_WINDOW && preview != null) {
			x = preview[0];
			y = preview[1];
			w = preview[2];
			h = preview[3];
			AcademySettings.persist();
		}
		preview = null;
		drag = D_NONE;
	}

	/** A scrollbar's position for the pointer at [py]: its arrows step, its track goes there. */
	private static int scrollTo(int py, int top, int height, int tall) {
		return (int) ((py - top - 16) / (double) Math.max(1, height - 32) * tall - height / 2.0);
	}

	/** The player's steps: the map keeps to them while they are near its middle, and to the next map they enter. */
	private static void follow() {
		int[] here = player();
		if (here == null || place == null) {
			return;
		}
		if (was != null && (was[0] != here[0] || was[1] != here[1] || was[2] != here[2]) && drag == D_NONE) {
			int[] at = place.toDisplay(here[0], here[1], here[2]);
			boolean own = at != null && !(place.surface() && AcademyWorldMapData.at(here[0], here[1], here[2]) != place);
			if (own) {
				if (Math.abs(at[0] + 0.5 - viewX) <= 25 && Math.abs(at[1] + 0.5 - viewY) <= 25) {
					pan(at[0] + 0.5, at[1] + 0.5);
				}
			} else if (following && here[0] < 6400) {
				AcademyWorldMapData.Place next = AcademyWorldMapData.at(here[0], here[1], here[2]);
				select(next != null ? next : AcademyWorldMapData.around(here[0], here[1], here[2]), null);
			}
		}
		was = here;
		following = place.toDisplay(here[0], here[1], here[2]) != null;
	}

	private static void move() {
		if (pixels < pixelsTo) {
			pixels = Math.min(pixelsTo, pixels * 1.08F);
		} else if (pixels > pixelsTo) {
			pixels = Math.max(pixelsTo, pixels / 1.08F);
		}
		if (!Double.isNaN(panX)) {
			viewX += (panX - viewX) / 8;
			viewY += (panY - viewY) / 8;
			if (Math.abs(panX - viewX) < 0.1 && Math.abs(panY - viewY) < 0.1) {
				viewX = panX;
				viewY = panY;
				panX = Double.NaN;
			}
		}
		if (map != null) { // the view's middle stays on the map
			AcademyFleetMap.Area a = map.area;
			viewX = Math.max(a.originX, Math.min(a.originX + a.width, viewX));
			viewY = Math.max(a.originY, Math.min(a.originY + a.length, viewY));
		}
	}

	private static int clamp(int v, int least, int most) {
		return Math.max(least, Math.min(most, v));
	}

	// ---- the menu ----

	private static final int GLOBE_FIXED = 548 << 16 | 66, GLOBE_RESIZABLE = 746 << 16 | 110;

	/** Once the frame's menu is built: the globe's two options; with the pointer on the window its own rows alone. */
	public static void menu() {
		if (Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		rows.clear();
		quiet = false;
		if (!over()) {
			globe();
			if (!open && fullScreen()) {
				fullScreenMenu();
			}
			return;
		}
		for (int i = MiniMenu.size - 1; i >= 1; i--) {
			if (MiniMenu.actions[i] != AcademyRuneLiteClient.ACTION || !FOCUS.equals(String.valueOf(MiniMenu.ops[i]))) {
				AcademyMenu.remove(i);
			}
		}
		if (drag != D_NONE) {
			return;
		}
		int px = Mouse.lastMouseX, py = Mouse.lastMouseY;
		for (Hit t : hits) {
			if (t.act != null && t.op != null && t.has(px, py)) {
				row(t.op, t.base, t.act);
			}
		}
		if (MiniMenu.size == 1 && VarpDomain.mouseButtons != 1 && onMap(px, py) && map != null) {
			rightClick(px, py);
		} else if (onMap(px, py) && map != null && onRouteEnd(px, py)) {
			clearRow();
			AcademyMenu.promote(MiniMenu.size - 2); // under what a left click there does
		}
	}

	/** The full screen's: its button, and a right-click on the route's end. */
	private static void fullScreenMenu() {
		int px = Mouse.lastMouseX, py = Mouse.lastMouseY;
		Rectangle on = clearAt == null ? null : WorldMap.academyViewArea();
		if (on == null) {
			return;
		}
		if (clearAt.contains(px, py)) {
			clearRow();
		} else if (on.contains(px, py) && onRouteEnd(px, py)) {
			quiet = MiniMenu.size == 1;
			clearRow();
			if (!quiet) {
				AcademyMenu.promote(MiniMenu.size - 2);
			}
		}
	}

	// ---- the route on show ----

	private static final String CLEAR_ROUTE = "Clear route";
	private static final int CLEAR_W = 82, CLEAR_H = 24;
	private static java.util.function.Supplier<int[]> routeEnd;
	private static Runnable clearRoute;
	private static Rectangle clearAt; // the button, while a route is drawn on the map

	/** Where the Route Planner's route ends (world tile {x, y, plane}; it gives null while there is none), and what takes it away. */
	public static void route(java.util.function.Supplier<int[]> end, Runnable clear) {
		routeEnd = end;
		clearRoute = clear;
	}

	/** Has the world forget the route. */
	public static void routeOff() {
		AcademyChat.runCommand("/route off");
	}

	private static int[] routeEnd() {
		return routeEnd == null ? null : routeEnd.get();
	}

	/** On the dot the route ends in. */
	private static boolean onRouteEnd(int px, int py) {
		int[] end = routeEnd();
		Point p = end == null ? null : WorldMap.academyToCanvas(end[0], end[1], end[2]);
		return p != null && Math.abs(px - p.x) <= 8 && Math.abs(py - p.y) <= 8;
	}

	private static void clearRow() {
		row(CLEAR_ROUTE, null, clearRoute);
	}

	/** The button's place in the bottom left of a map's view; at its top where the overview is in the way. */
	static Rectangle clearButton(Rectangle on, Rectangle overview) {
		Rectangle at = new Rectangle(on.x + 5, on.y + on.height - CLEAR_H - 5, CLEAR_W, CLEAR_H);
		if (overview != null && overview.intersects(at)) {
			at.y = on.y + 5;
		}
		return at;
	}

	private static void drawClear() {
		boolean lit = in(clearAt.x, clearAt.y, CLEAR_W, CLEAR_H);
		button(clearAt.x, clearAt.y, CLEAR_W, CLEAR_H, lit);
		Fonts.p12Full.renderCenter(JagString.of(CLEAR_ROUTE), clearAt.x + CLEAR_W / 2, clearAt.y + 16, lit ? WHITE : ORANGE, 0);
	}

	// the rows of a right-click on the map itself: a left click there is a drag's
	private static boolean quiet;
	private static List<int[]> markers;
	private static java.util.function.Consumer<int[]> mark;

	/** The player's own markers (world tiles {x, y, plane}) and what places or removes one; null: none may be placed. */
	public static void markers(List<int[]> at, java.util.function.Consumer<int[]> change) {
		markers = at;
		mark = change;
	}

	private static void rightClick(int px, int py) {
		int[] at = place.toWorld((int) Math.floor(tileX(px)), (int) Math.floor(tileY(py)));
		if (mark != null && markers != null) {
			int[] over = null;
			for (int[] m : markers) {
				Point p = toCanvas(m[0], m[1], m[2]);
				if (p != null && Math.abs(px - p.x) <= 16 && py <= p.y && py > p.y - 39) { // on the pin, its tip on the tile
					over = m;
				}
			}
			int[] to = over != null ? over : at;
			if (to != null) {
				row(over != null ? "Remove marker" : "Place marker", null, () -> mark.accept(to));
			}
		}
		if (at != null) {
			row("Route here", null, () -> AcademyChat.runCommand("/route " + at[0] + " " + at[1] + " " + at[2]));
		}
		if (onRouteEnd(px, py)) {
			clearRow();
		}
		quiet = !rows.isEmpty();
	}

	/** The menu has only a right-click's rows now, which no left click does and the line of what one does leaves out. */
	static boolean quiet() {
		return quiet && (open || fullScreen()) && MiniMenu.size > 1 && MiniMenu.actions[MiniMenu.size - 1] == ACTION;
	}

	/** RuneLite's option for one of its points, which stands on this window too. */
	private static final String FOCUS = "Focus on";

	private static void row(String op, String base, Runnable act) {
		MiniMenu.add(-1, rows.size(), JagString.of(base == null ? "" : BASE + base), -1, ACTION, JagString.of(op), -1);
		rows.add(act);
	}

	/** The globe's own row, as the world gives it, makes way for OSRS's two; on a Dungeoneering floor it opens the floor's map. */
	private static void globe() {
		for (int i = MiniMenu.size - 1; i >= 1; i--) {
			int component = MiniMenu.intArgs2[i];
			if ((component == GLOBE_FIXED || component == GLOBE_RESIZABLE) && !AcademyDungeonKeys.onFloor() && !AcademyWatch.on() && isButton(MiniMenu.actions[i])) {
				AcademyMenu.remove(i);
				row("Fullscreen", "World Map", () -> {
					shut();
					Protocol.outboundBuffer.p1isaac(10); // the button, as MiniMenu sends it (530's IF_ACTION_CS)
					Protocol.outboundBuffer.p4(component);
				});
				if (open) {
					row("Close", "Floating panel", AcademyWorldMap::toggle);
				} else {
					row("Floating", "World Map", AcademyWorldMap::toggle);
				}
				return;
			}
		}
	}

	private static boolean isButton(int action) {
		return action == MiniMenu.UNKNOWN_8 || action == 9; // 9: a component's own op
	}

	/** A menu entry was chosen; true when it was this window's. */
	static boolean doAction(int i) {
		if (MiniMenu.actions[i] != ACTION) {
			return false;
		}
		int n = (int) MiniMenu.keys[i];
		if (quiet && !Cs1ScriptRunner.isMenuOpen) {
			return true;
		}
		if (n >= 0 && n < rows.size()) {
			sound();
			rows.get(n).run();
		}
		return true;
	}

	private static void sound() {
		SoundPlayer.play(1, CLICK_SOUND, 0);
	}

	// ---- drawing the window ----

	private static SoftwareSprite frame;
	private static String frameOf;

	/** OSRS's steel window: its backing, its frame, the rule over the bar and the one beside the key. */
	private static SoftwareSprite frame(int keyW) {
		String of = w + "x" + h + "k" + keyW;
		if (!of.equals(frameOf)) {
			SoftwareSprite s = new SoftwareSprite(w, h);
			try {
				AcademyOsrsUi.backing(s, 0);
				AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(2546), BORDER, w - BORDER, h - BORDER - BAR - BORDER - 15);
				if (keyW > 0) {
					AcademyOsrsUi.tileY(s, AcademyOsrsUi.piece(172), BORDER + keyW - 15, BORDER, h - BORDER - BAR - BORDER);
					AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(2546), BORDER, BORDER + keyW, BORDER + 21 - 15);
					AcademyOsrsUi.tileX(s, AcademyOsrsUi.piece(2546), BORDER, BORDER + keyW, h - BORDER - BAR - BORDER - TOGGLES * TOGGLE - BORDER - 15);
				}
				AcademyOsrsUi.frame(s);
			} catch (NullPointerException missing) {
				return null; // a piece not fetched yet
			}
			frame = s;
			frameOf = of;
		}
		return frame;
	}

	private static final java.util.Map<String, SoftwareSprite> made = new java.util.HashMap<>();

	/** An OSRS sprite, or a button's face of a size, kept. */
	private static void sprite(int id, int sx, int sy) {
		SoftwareSprite s = made.computeIfAbsent("" + id, k -> AcademyOsrsUi.piece(id));
		if (s != null) {
			AcademyDraw.sprite(s).render(sx, sy);
		}
	}

	private static void button(int bx, int by, int bw, int bh, boolean in) {
		SoftwareSprite s = made.get(bw + "x" + bh + in);
		if (s == null) {
			s = new SoftwareSprite(bw, bh);
			try {
				AcademyOsrsUi.stoneButton(s, in ? BUTTON_IN : BUTTON_OUT, BACKING);
			} catch (NullPointerException missing) {
				return;
			}
			made.put(bw + "x" + bh + in, s);
		}
		AcademyDraw.sprite(s).render(bx, by);
	}

	private static void hit(int hx, int hy, int hw, int hh, String op, String base, Runnable act) {
		drawing.add(new Hit(hx, hy, hw, hh, op, base, act));
	}

	private static boolean in(int hx, int hy, int hw, int hh) {
		int px = Mouse.lastMouseX, py = Mouse.lastMouseY;
		return drag == D_NONE && !Cs1ScriptRunner.isMenuOpen && px >= hx && py >= hy && px < hx + hw && py < hy + hh;
	}

	private static int width(Font f, String s) {
		return f.getStringWidth(JagString.of(s));
	}

	private static int listWidth;

	/** The dropdown's width: its longest name, and its arrow and markers (OSRS's sums). */
	private static int dropWidth() {
		if (listWidth == 0) {
			int most = 0;
			for (AcademyWorldMapData.Place p : AcademyWorldMapData.places()) {
				most = Math.max(most, width(p.surface() ? Fonts.p12Full : Fonts.p11Full, p.name));
			}
			listWidth = 3 + most + 2 + 26 + 2 + 16 + 3;
		}
		return listWidth;
	}

	private static int minWidth() {
		return 262 + dropWidth();
	}

	public static void draw() {
		clearAt = null;
		if (Fonts.p11Full == null || Fonts.p12Full == null || Fonts.b12Full == null) {
			return;
		}
		if (fullScreen()) {
			Rectangle on = open || routeEnd() == null ? null : WorldMap.academyViewArea();
			if (on != null) {
				clearAt = clearButton(on, null);
				clearAt.x = on.x + (on.width - CLEAR_W) / 2; // its key opens over the left of the map, its overview over the right
				drawClear();
			}
			return;
		}
		if (!open) {
			return;
		}
		place();
		drawing = new ArrayList<>();
		int keyW = key && w >= 420 ? keyWidth() : 0;
		SoftwareSprite f = frame(keyW);
		if (f == null) {
			return;
		}
		int[] clip = new int[4];
		AcademyDraw.saveClip(clip);
		AcademyDraw.setClip(x, y, x + w, y + h);
		AcademyDraw.sprite(f).render(x, y);
		mapX = x + BORDER + (keyW > 0 ? keyW + BORDER : 0);
		mapY = y + BORDER;
		mapW = x + w - BORDER - mapX;
		mapH = h - 3 * BORDER - BAR;
		drawnLoop = client.loop;
		map = place == null ? null : AcademyWorldMapData.get(place);
		if (map != null && !list && routeEnd() != null) {
			clearAt = clearButton(new Rectangle(mapX, mapY, mapW, mapH), overview ? overviewAt : null);
		}
		AcademyDraw.setClip(mapX, mapY, mapX + mapW, mapY + mapH);
		if (map == null) {
			loading();
		} else {
			drawMap();
			hops();
			icons();
			here();
		}
		AcademyDraw.setClip(x, y, x + w, y + h);
		keyAt = null;
		if (keyW > 0) {
			drawKey(keyW);
		}
		overviewAt = null;
		if (overview && map != null) {
			drawOverview();
		}
		if (clearAt != null) {
			drawClear();
			hit(clearAt.x, clearAt.y, CLEAR_W, CLEAR_H, CLEAR_ROUTE, null, clearRoute);
		}
		int cx = x + w - BORDER - 29, cy = y + 9;
		sprite(in(cx, cy, 26, 23) ? CLOSE_OVER : CLOSE, cx, cy);
		hit(cx, cy, 26, 23, "Close", null, AcademyWorldMap::shut);
		drawBar();
		listAt = null;
		if (list) {
			drawList();
		}
		AcademyDraw.restoreClip(clip);
		if (preview != null) { // OSRS's outline of where it would go
			for (int i = 0; i < 4; i++) {
				AcademyDraw.drawRectAlpha(preview[0] + i, preview[1] + i, preview[2] - 2 * i, preview[3] - 2 * i, GREY, 155 - 10 * i);
			}
		}
		hits = drawing;
	}

	/** The window's place on the canvas: at first over the game's view; never past an edge. */
	private static void place() {
		int cw = GameShell.canvasWidth, ch = GameShell.canvasHeight;
		w = clamp(w, Math.min(cw, minWidth()), cw);
		h = clamp(h, Math.min(ch, MIN_H), Math.min(ch, MOST_H));
		if (x < 0) {
			boolean fixed = InterfaceList.topLevelInterface == 548;
			x = fixed ? 4 : (cw - w) / 2;
			y = fixed ? 4 : Math.max(0, (ch - h) / 2 - 40);
		}
		x = clamp(x, 0, cw - w);
		y = clamp(y, 0, ch - h);
	}

	private static void loading() {
		AcademyDraw.fillRect(mapX, mapY, mapW, mapH, 0);
		int cx = mapX + mapW / 2, cy = mapY + mapH / 2 - 17, most = Math.min(300, mapW - 20);
		AcademyDraw.drawRect(cx - most / 2 - 2, cy, most + 4, 34, 0x8c1111);
		AcademyDraw.fillRect(cx - most / 2, cy + 2, most * clamp(AcademyWorldMapData.percent, 0, 100) / 100, 30, 0x8c1111);
		Fonts.b12Full.renderCenter(LocalizedText.LOADINGDOTDOTDOT, cx, cy + 21, WHITE, -1);
	}

	private static void drawBar() {
		int top = y + h - BORDER - BAR, by = top + 1;
		// the key's button
		int bx = x + 8;
		button(bx, by, 36, 30, key);
		sprite(KEY_ICON, bx + 8, by + 5);
		hit(bx, by, 36, 30, key ? "Hide" : "Show", "Menu", () -> {
			key = !key;
			AcademySettings.persist();
		});
		int dw = dropWidth(), dx = x + (w - dw) / 2, sw = Math.min(200, (w - dw) / 2 - 54), sx = x + 48, sy = top + 6;
		// the search
		box(sx, sy, sw, 20);
		String shown = "Search";
		int colour = GREY;
		if (searching) {
			shown = find();
			colour = WHITE;
		} else if (in(sx, sy, sw, 20)) {
			AcademyDraw.fillRectAlpha(sx + 2, sy + 2, sw - 4, 16, WHITE, 20);
		}
		int[] clip = new int[4];
		AcademyDraw.saveClip(clip);
		AcademyDraw.setClip(sx + 2, sy, sx + sw - 2, sy + 20);
		int tw = width(Fonts.p11Full, shown);
		if (tw > sw - 6) {
			Fonts.p11Full.renderLeft(JagString.of(shown), sx + sw - 4 - tw, sy + 14, colour, 0);
		} else {
			Fonts.p11Full.renderCenter(JagString.of(shown), sx + sw / 2, sy + 14, colour, 0);
		}
		AcademyDraw.restoreClip(clip);
		hit(sx, sy, sw, 20, searching ? "Quit" : "Search", null, () -> {
			boolean on = !searching;
			endSearch();
			searching = on;
		});
		// the maps
		box(dx, sy, dw, 20);
		boolean lit = in(dx, sy, dw, 20);
		Fonts.p11Full.renderCenter(JagString.of(place == null ? "" : place.name), dx + (dw - 16) / 2, sy + 14, lit ? WHITE : ORANGE, 0);
		sprite(list ? UP : DOWN, dx + dw - 18, sy + 2);
		hit(dx, sy, dw, 20, "Select", "Map", () -> {
			list = !list;
			if (list) {
				listScroll = Math.max(0, AcademyWorldMapData.places().indexOf(place) - 3) * LIST_ROW;
			}
		});
		// the zoom, and the overview
		zoomButton(x + w - 127, top + 4, "-", -1);
		zoomButton(x + w - 86, top + 4, "+", 1);
		int ox = x + w - 44;
		button(ox, by, 36, 30, overview);
		sprite(OVERVIEW_ICON, ox + 9, by + 5);
		hit(ox, by, 36, 30, overview ? "Hide" : "Show", "Overview", () -> overview = !overview);
		for (int i = 0; i < 3; i++) { // the corner's grip
			for (int j = 0; j <= i; j++) {
				AcademyDraw.fillRect(x + w - 3 - 2 * j, y + h - 7 + 2 * i, 1, 1, 0xc8c8c8);
			}
		}
	}

	private static void zoomButton(int bx, int by, String sign, int by1) {
		int to = step() + by1;
		boolean can = to >= 0 && to < ZOOMS.length;
		button(bx, by, 36, 24, !can || in(bx, by, 36, 24));
		sprite(MAGNIFIER, bx + 3, by + 1);
		Fonts.p12Full.renderCenter(JagString.of(sign), bx + 14, by + 14, can ? 0 : 0xff0000, -1);
		if (can) {
			hit(bx, by, 36, 24, "Zoom to", ZOOMS[to] + "%", () -> zoom(by1));
		} else {
			hit(bx, by, 36, 24, null, null, null);
		}
	}

	/** OSRS's sunk box: the dark backing in a black and a grey line. */
	private static void box(int bx, int by, int bw, int bh) {
		SoftwareSprite s = made.get("box" + bw + "x" + bh);
		if (s == null) {
			s = new SoftwareSprite(bw, bh);
			SoftwareSprite tile = AcademyOsrsUi.piece(897);
			if (tile == null) {
				return;
			}
			for (int ty = 0; ty < bh; ty += tile.height) {
				AcademyOsrsUi.tileX(s, tile, 0, bw, ty);
			}
			made.put("box" + bw + "x" + bh, s);
		}
		AcademyDraw.sprite(s).render(bx, by);
		AcademyDraw.drawRect(bx, by, bw, bh, 0x0e0e0c);
		AcademyDraw.drawRect(bx + 1, by + 1, bw - 2, bh - 2, 0x474745);
	}

	/** The search's line: the first of the map's names holding what is typed, those letters white in it; found: its place. */
	private static String find() {
		found = null;
		String typed = search.toString();
		if (typed.isEmpty()) {
			return "<col=ff0000>*</col>";
		}
		if (typed.length() > 1 && map != null) {
			MapElementList labels = map.labels;
			for (int i = 0; i < labels.count; i++) {
				String name = labels.names[i].toString().replace("<br>", " ");
				int at = name.toLowerCase().indexOf(typed.toLowerCase());
				if (at >= 0 && labels.isTextLabel(i)) {
					found = new int[] {labels.coordX[i], labels.coordY[i]};
					int end = at + typed.length();
					return "<col=ff0000>" + name.substring(0, at) + "<col=ffffff>" + name.substring(at, end) + "<col=ff0000>" + name.substring(end) + "</col>";
				}
			}
		}
		return "<col=ffffff>" + typed.replace("<", "(").replace(">", ")") + "<col=ff0000>*</col>";
	}

	// ---- the list of maps ----

	private static int listTall;

	private static void drawList() {
		List<AcademyWorldMapData.Place> places = AcademyWorldMapData.places();
		int dw = dropWidth(), lx = x + (w - dw) / 2, lh = Math.min(LIST_H, mapH), ly = y + h - BORDER - BAR + 6 - lh + 1;
		listAt = new Rectangle(lx, ly, dw, lh);
		listTall = places.size() * LIST_ROW + 2;
		listScroll = clamp(listScroll, 0, listTall - (lh - 4));
		box(lx, ly, dw, lh);
		hit(lx, ly, dw - SCROLL_W - 2, lh, null, null, null);
		int[] clip = new int[4];
		AcademyDraw.saveClip(clip);
		AcademyDraw.setClip(lx + 2, ly + 2, lx + dw - 2, ly + lh - 2);
		int[] here = player();
		AcademyWorldMapData.Place at = here == null ? null : AcademyWorldMapData.at(here[0], here[1], here[2]);
		int ry = ly + 2 - listScroll, textW = dw - SCROLL_W - 4;
		for (AcademyWorldMapData.Place p : places) {
			if (ry + LIST_ROW > ly + 2 && ry < ly + lh - 2) {
				int shownY = Math.max(ry, ly + 2), shownH = Math.min(ry + LIST_ROW, ly + lh - 2) - shownY;
				if (in(lx + 2, shownY, textW, shownH)) {
					AcademyDraw.fillRectAlpha(lx + 2, ry - 1, textW, LIST_ROW + 2, WHITE, 55);
				}
				(p.surface() ? Fonts.p12Full : Fonts.p11Full).renderCenter(JagString.of(p.name), lx + 2 + textW / 2, ry + 12, ORANGE, 0);
				if (p == at) {
					sprite(HERE_SMALL, lx + 3, ry - 1);
				}
				if (clue != null && p == AcademyWorldMapData.at(clue[0], clue[1], clue[2])) {
					sprite(CLUE_SMALL, lx + (p == at ? 6 : 3), ry - 1);
				}
				hit(lx + 2, shownY, textW, shownH, "Select", p.name, () -> select(p, null));
			}
			ry += LIST_ROW;
		}
		AcademyDraw.restoreClip(clip);
		scrollbar(lx + dw - SCROLL_W - 2, ly + 2, lh - 4, listScroll, listTall, n -> listScroll += n * LIST_ROW);
	}

	private static int[] clue;

	/** The clue scroll's step, for its mark in the list of maps: world tile {x, y, plane}; null: none. */
	public static void clue(int[] at) {
		clue = at;
	}

	private static void scrollbar(int bx, int by, int bh, int at, int tall, java.util.function.IntConsumer step) {
		sprite(UP, bx, by);
		sprite(DOWN, bx, by + bh - 16);
		int track = bh - 32;
		int[] clip = new int[4];
		AcademyDraw.saveClip(clip);
		AcademyDraw.setClip(Math.max(clip[0], bx), by + 16, bx + 16, by + 16 + track);
		for (int ty = 0; ty < track; ty += 5) {
			sprite(792, bx, by + 16 + ty);
		}
		int thumb = tall <= bh ? track : Math.max(12, track * bh / tall), ty = by + 16 + (tall <= bh ? 0 : (track - thumb) * at / (tall - bh));
		for (int i = 5; i < thumb - 5; i += 5) {
			sprite(790, bx, ty + Math.min(i, thumb - 10));
		}
		sprite(789, bx, ty);
		sprite(791, bx, ty + thumb - 5);
		AcademyDraw.restoreClip(clip);
	}

	// ---- the key ----

	private static List<Object> keyRows; // a heading (String) or an icon (Integer)
	private static int keyTall;

	/** Every kind of icon the maps show, under OSRS's headings, by name. */
	private static List<Object> keyRows() {
		if (keyRows == null) {
			keyRows = new ArrayList<>();
			for (int g = 0; g < GROUPS.length; g++) {
				int group = g;
				List<Integer> ids = new ArrayList<>();
				for (int i = 0; i < NAMES.length && i < MapList.sprites.length; i++) {
					if (NAMES[i] != null && GROUP[i] == group) {
						ids.add(i);
					}
				}
				if (g == 0) {
					ids.add(MAP_LINK);
				}
				ids.sort(java.util.Comparator.comparing(AcademyWorldMap::name));
				keyRows.add(GROUPS[g]);
				keyRows.addAll(ids);
			}
		}
		return keyRows;
	}

	/** The key's row for the icons that open another map with none of the cache's own. */
	private static final int MAP_LINK = 1000;

	private static String name(int icon) {
		return icon == MAP_LINK ? "Map link" : icon >= 0 && icon < NAMES.length ? NAMES[icon] : null;
	}

	private static int keyWidth() {
		int most = 0;
		for (Object r : keyRows()) {
			most = Math.max(most, r instanceof String ? width(Fonts.p12Full, (String) r) : 18 + width(Fonts.p12Full, name((Integer) r)));
		}
		for (String s : SHOWS) {
			most = Math.max(most, 26 + width(Fonts.p12Full, s));
		}
		return most + 22;
	}

	private static void drawKey(int kw) {
		int kx = x + BORDER, bottom = y + h - 2 * BORDER - BAR, togglesY = bottom - TOGGLES * TOGGLE, top = y + 2 * BORDER + 21, kh = togglesY - BORDER - top;
		Fonts.b12Full.renderCenter(JagString.of("Key"), kx + kw / 2, y + BORDER + 15, ORANGE, 0);
		List<Object> all = keyRows();
		keyTall = 2;
		for (Object r : all) {
			keyTall += r instanceof String ? 25 : ROW;
		}
		keyScroll = clamp(keyScroll, 0, Math.max(0, keyTall - kh));
		keyAt = new Rectangle(kx, top, kw, kh);
		int[] clip = new int[4];
		AcademyDraw.saveClip(clip);
		AcademyDraw.setClip(kx, top, kx + kw - SCROLL_W, top + kh);
		int ry = top - keyScroll, rw = kw - SCROLL_W;
		for (Object r : all) {
			int tall = r instanceof String ? 25 : ROW;
			if (ry + tall > top && ry < top + kh) {
				if (r instanceof String) {
					Fonts.p12Full.renderCenter(JagString.of((String) r), kx + rw / 2, ry + 18, WHITE, 0);
				} else {
					int icon = (Integer) r, shownY = Math.max(ry, top), shownH = Math.min(ry + ROW, top + kh) - shownY;
					if (in(kx, shownY, rw, shownH)) {
						AcademyDraw.fillRectAlpha(kx, ry, rw, ROW, WHITE, 35);
					}
					if (icon == MAP_LINK) {
						sprite(AcademyWorldMapData.LINK_DOWN, kx + 1, ry);
					} else {
						AcademyDraw.sprite(MapList.sprites[icon]).render(kx + 1, ry);
					}
					Fonts.p12Full.renderLeft(JagString.of(name(icon)), kx + 18, ry + 13, ORANGE, 0);
					hit(kx, shownY, rw, shownH, "Flash icons", name(icon), () -> {
						flashing = icon;
						flashFrom = client.loop;
					});
				}
			}
			ry += tall;
		}
		AcademyDraw.restoreClip(clip);
		scrollbar(kx + kw - SCROLL_W, top, kh, keyScroll, keyTall, n -> keyScroll += n * ROW);
		for (int i = 0; i < TOGGLES; i++) {
			int n = i, ty = togglesY + i * TOGGLE;
			if (in(kx, ty, kw, TOGGLE)) {
				AcademyDraw.fillRectAlpha(kx, ty, kw, TOGGLE, WHITE, 35);
			}
			toggleIcon(i, kx + 2, ty);
			if (!shows[i]) {
				sprite(CROSS, kx + 4, ty + 2);
			}
			Fonts.p12Full.renderLeft(JagString.of(SHOWS[i]), kx + 26, ty + 15, ORANGE, 0);
			hit(kx, ty, kw, TOGGLE, shows[i] ? "Hide" : "Show", SHOWS[i], () -> {
				shows[n] = !shows[n];
				view = null;
				AcademySettings.persist();
			});
		}
	}

	private static void toggleIcon(int i, int tx, int ty) {
		if (i == S_HERE) {
			sprite(HERE_SMALL, tx + 1, ty + 2);
		} else if (i == S_LINKS) {
			hop(tx + 3, ty + 10, YELLOW);
			hop(tx + 14, ty + 10, YELLOW);
			AcademyDraw.fillRect(tx + 6, ty + 9, 9, 2, YELLOW);
		} else if (i == S_LABELS) {
			Fonts.p11Full.renderCenter(JagString.of("AB"), tx + 10, ty + 10, WHITE, 0);
			Fonts.p11Full.renderCenter(JagString.of("YZ"), tx + 10, ty + 20, WHITE, 0);
		} else if (i == S_TIPS) {
			AcademyDraw.fillRect(tx, ty + 3, 20, 15, 0xffffa0);
			AcademyDraw.drawRect(tx, ty + 3, 20, 15, 0);
		} else {
			sprite(EFFECTS, tx + 2, ty + 1);
		}
	}

	// ---- the map ----

	private static SoftwareSprite view; // the map drawn over tiles viewLeft.. and viewTop.. (its arrays', y down), wider than the window's view
	private static int viewLeft, viewTop, viewTilesW, viewTilesH;
	private static float viewPixels;
	private static SoftwareSprite window; // the part of it the window shows
	private static final WorldMapFont[] fonts = new WorldMapFont[8];
	private static final int[] FONT_SIZES = {11, 12, 14, 17, 19, 22, 26, 30};

	/** The world map's label fonts, made as each zoom first needs its own: the full screen's own load lets them go. */
	private static WorldMapFont font(int i) {
		if (fonts[i] == null) {
			fonts[i] = new WorldMapFont(FONT_SIZES[i], true, GameShell.canvas);
		}
		return fonts[i];
	}

	private static void labels(int right, int bottom, int left, int top, int tilesRight, int tilesBottom) {
		int[] need = viewPixels == 1.5F ? new int[] {0, 2, 4} : viewPixels == 2F ? new int[] {1, 3, 5} : viewPixels == 3F ? new int[] {2, 4, 6}
			: viewPixels >= 4F && viewPixels == pixelsTo ? new int[] {3, 5, 7} : null;
		if (need == null) {
			return; // between two zooms: none, as the world map
		}
		for (int i : need) {
			font(i);
		}
		WorldMapFont[] own = {WorldMap.font11, WorldMap.font12, WorldMap.font14, WorldMap.font17, WorldMap.font19, WorldMap.font22, WorldMap.font26, WorldMap.font30};
		float zoom = WorldMap.zoom;
		try {
			fonts(fonts);
			WorldMap.zoom = viewPixels * 2;
			WorldMap.renderMapLabels(0, 0, left, right, tilesBottom, top, tilesRight, bottom);
		} finally {
			fonts(own);
			WorldMap.zoom = zoom;
		}
	}

	private static void fonts(WorldMapFont[] f) {
		WorldMap.font11 = f[0];
		WorldMap.font12 = f[1];
		WorldMap.font14 = f[2];
		WorldMap.font17 = f[3];
		WorldMap.font19 = f[4];
		WorldMap.font22 = f[5];
		WorldMap.font26 = f[6];
		WorldMap.font30 = f[7];
	}

	/** [draw] with the software renderer on [on]'s pixels, whichever mode the game is in. */
	private static void into(SoftwareSprite on, Runnable draw) {
		int[] pixelsWas = SoftwareRaster.pixels, clip = new int[4];
		int rw = SoftwareRaster.width, rh = SoftwareRaster.height;
		SoftwareRaster.saveClip(clip);
		try {
			SoftwareRaster.setSize(on.pixels, on.width, on.height);
			draw.run();
		} finally {
			SoftwareRaster.pixels = pixelsWas;
			SoftwareRaster.width = rw;
			SoftwareRaster.height = rh;
			SoftwareRaster.restoreClip(clip);
		}
	}

	/** The map's tiles, icons and names over the window's view: drawn anew only when the view leaves what was drawn. */
	private static void drawMap() {
		AcademyFleetMap.Area a = map.area;
		double left = viewX - a.originX - mapW / 2 / pixels, top = a.originY + a.length - viewY - mapH / 2 / pixels;
		int first = (int) Math.floor(left) - 1, firstY = (int) Math.floor(top) - 1, last = (int) Math.ceil(left + mapW / pixels) + 1, lastY = (int) Math.ceil(top + mapH / pixels) + 1;
		int pulse = pulse();
		if (view == null || viewPixels != pixels || pulse >= 0 || pulseDrawn || first < viewLeft || firstY < viewTop || last > viewLeft + viewTilesW || lastY > viewTop + viewTilesH) {
			int margin = pixels == pixelsTo && pulse < 0 ? Math.round(64 / pixels) : 0; // room to drag in before it is drawn again
			viewLeft = first - margin;
			viewTop = firstY - margin;
			viewTilesW = last + margin - viewLeft;
			viewTilesH = lastY + margin - viewTop;
			viewPixels = pixels;
			pulseDrawn = pulse >= 0;
			int vw = Math.round(viewTilesW * pixels), vh = Math.round(viewTilesH * pixels);
			if (view == null || view.width != vw || view.height != vh) {
				view = new SoftwareSprite(vw, vh);
			}
			into(view, () -> map.with(() -> {
				WorldMap.renderMapViewport(vw, 0, viewLeft + viewTilesW, viewTop, 0, viewTop + viewTilesH, vh, viewLeft);
				mapIcons(pulse);
				if (shows[S_LABELS]) {
					labels(vw, vh, viewLeft, viewTop, viewLeft + viewTilesW, viewTop + viewTilesH);
				}
			}));
		}
		if (window == null || window.width != mapW || window.height != mapH) {
			window = new SoftwareSprite(mapW, mapH);
		}
		int ox = screenX(a.originX + viewLeft) - mapX, oy = screenY(a.originY + a.length - viewTop) - mapY;
		for (int row = 0; row < mapH; row++) {
			int from = row - oy;
			if (from >= 0 && from < view.height) {
				int l = Math.max(0, ox), r = Math.min(mapW, ox + view.width);
				if (r > l) {
					System.arraycopy(view.pixels, from * view.width + l - ox, window.pixels, row * mapW + l, r - l);
				}
			}
		}
		if (GlRenderer.enabled) {
			GlRaster.drawPixels(window.pixels, mapX, mapY, mapW, mapH);
		} else {
			window.drawPixels(mapX, mapY);
		}
	}

	/** An icon's middle in the drawn view. */
	private static int viewX(AcademyWorldMapData.Icon i) {
		return Math.round((i.x - map.area.originX - viewLeft + 0.5F) * viewPixels);
	}

	private static int viewY(AcademyWorldMapData.Icon i) {
		return Math.round((map.area.originY + map.area.length - 1 - i.y - viewTop + 0.5F) * viewPixels);
	}

	private static void mapIcons(int pulse) {
		for (int pass = 0; pass < 2; pass++) { // the flashing ones last, over the rest
			for (AcademyWorldMapData.Icon i : map.icons) {
				boolean lit = pulse >= 0 && (flashing == MAP_LINK ? i.function == -1 : i.function == flashing);
				int ix = viewX(i), iy = viewY(i);
				if (lit != (pass == 1) || ix < -15 || iy < -15 || ix > view.width + 15 || iy > view.height + 15) {
					continue;
				}
				if (i.function >= 0 && MapList.visibility[i.function]) {
					continue;
				}
				if (lit) {
					for (int radius = 15; radius >= 9; radius -= 2) {
						SoftwareRaster.fillCircleAlpha(ix, iy, radius, pulse);
					}
				}
				SoftwareSprite s = i.function >= 0 ? MapList.sprites[i.function] : made.computeIfAbsent("" + linkSprite(i), k -> AcademyOsrsUi.piece(linkSprite(i)));
				if (s != null) {
					s.render(ix - 7, iy - 7);
				}
			}
		}
	}

	/** A way up (to the surface) or down. */
	private static int linkSprite(AcademyWorldMapData.Icon i) {
		return AcademyWorldMapData.SURFACE.equals(i.to[0]) ? AcademyWorldMapData.LINK_UP : AcademyWorldMapData.LINK_DOWN;
	}

	private static boolean pulseDrawn;

	/** The flash's strength now, as the world map pulses it: three beats; -1: none. */
	private static int pulse() {
		int t = client.loop - flashFrom;
		if (flashing < 0 || t >= 120) {
			flashing = -1;
			return -1;
		}
		int beat = t % 40;
		return beat < 20 ? beat * 5 / 2 : (40 - beat) * 5 / 2;
	}

	/** The icon under the pointer: its row where it opens a map, its name in a tooltip. */
	private static void icons() {
		int px = Mouse.lastMouseX, py = Mouse.lastMouseY;
		if (!onMap(px, py) || drag != D_NONE || Cs1ScriptRunner.isMenuOpen) {
			return;
		}
		AcademyWorldMapData.Icon over = null;
		for (AcademyWorldMapData.Icon i : map.icons) {
			int ix = screenX(i.x + 0.5), iy = screenY(i.y + 0.5);
			if (px >= ix - 7 && px < ix + 8 && py >= iy - 7 && py < iy + 8 && (i.function < 0 || !MapList.visibility[i.function])) {
				over = i;
			}
		}
		if (over == null) {
			return;
		}
		Object[] to = over.to;
		if (to != null) {
			AcademyWorldMapData.Place other = AcademyWorldMapData.place((String) to[0]);
			if (other != null) {
				hit(px, py, 1, 1, "Open Map", other.name, () -> select(other, new int[] {(Integer) to[1], (Integer) to[2]}));
			}
		}
		String tip = over.function < 0 ? "Map link" : name(over.function);
		if (tip != null && shows[S_TIPS] && client.loop - pluginTip > 2) {
			tooltip(tip, px, py);
		}
	}

	/** OSRS's tooltip: black on pale yellow, below and right of the pointer, turned at the view's edge. */
	private static void tooltip(String text, int px, int py) {
		int tw = width(Fonts.p12Full, text) + 4, th = 19, tx = px + 5, ty = py + 20;
		if (tx + tw > mapX + mapW) {
			tx = Math.max(mapX, mapX + mapW - tw);
		}
		if (ty + th > mapY + mapH) {
			ty = py - th - 5;
		}
		AcademyDraw.fillRect(tx, ty, tw, th, 0xffffa0);
		AcademyDraw.drawRect(tx, ty, tw, th, 0);
		Fonts.p12Full.renderLeft(JagString.of(text), tx + 2, ty + 14, 0, -1);
	}

	// ---- the links within a map ----

	private static void hop(int cx, int cy, int colour) {
		AcademyDraw.fillRect(cx - 2, cy - 2, 6, 6, 0);
		AcademyDraw.fillRect(cx - 3, cy - 3, 6, 6, colour);
	}

	private static void hops() {
		if (!shows[S_LINKS]) {
			return;
		}
		int px = Mouse.lastMouseX, py = Mouse.lastMouseY;
		boolean on = onMap(px, py) && drag == D_NONE && !Cs1ScriptRunner.isMenuOpen;
		for (int[] l : map.place.hops) {
			int ax = screenX(l[0] + 0.5), ay = screenY(l[1] + 0.5), bx = screenX(l[2] + 0.5), by = screenY(l[3] + 0.5);
			boolean first = on && Math.abs(px - ax) <= 4 && Math.abs(py - ay) <= 4, second = on && l[4] == 1 && Math.abs(px - bx) <= 4 && Math.abs(py - by) <= 4;
			if (first || second) {
				line(ax, ay, bx, by, YELLOW);
				int[] end = first ? new int[] {l[2], l[3]} : new int[] {l[0], l[1]};
				hit(px, py, 1, 1, "Scroll map", null, () -> pan(end[0] + 0.5, end[1] + 0.5));
			}
			hop(ax, ay, first ? YELLOW : HOP);
			if (l[4] == 1) {
				hop(bx, by, second ? YELLOW : HOP);
			}
		}
	}

	/** A line two wide, by small squares: neither renderer's own line keeps to the clip in both modes. */
	private static void line(int ax, int ay, int bx, int by, int colour) {
		double length = Math.hypot(bx - ax, by - ay);
		int most = (int) Math.min(length, 4000);
		for (int i = 0; i <= most; i++) {
			int lx = ax + (int) Math.round((bx - ax) * i / Math.max(1, length)), ly = ay + (int) Math.round((by - ay) * i / Math.max(1, length));
			if (lx >= mapX - 2 && ly >= mapY - 2 && lx < mapX + mapW && ly < mapY + mapH) {
				AcademyDraw.fillRect(lx, ly, 2, 2, colour);
			}
		}
	}

	// ---- you are here ----

	/** The marker turning as OSRS's does, or at the view's edge with the arrow towards it. */
	private static void here() {
		double[] at = marker();
		if (at == null || !shows[S_HERE]) {
			return;
		}
		int sx = screenX(at[0]), sy = screenY(at[1]), room = 20;
		int cx = clamp(sx, mapX + room, mapX + mapW - room), cy = clamp(sy, mapY + room, mapY + mapH - room);
		boolean off = sx < mapX || sy < mapY || sx >= mapX + mapW || sy >= mapY + mapH;
		if (!off) {
			int t = client.loop % 40;
			int turn = !shows[S_EFFECTS] ? 0 : t < 20 ? t * t * 8192 / 400 : 16384 - (40 - t) * (40 - t) * 8192 / 400;
			turned(HERE, turn, sx, sy);
			return;
		}
		int dx = sx < cx ? -1 : sx > cx ? 1 : 0, dy = sy < cy ? -1 : sy > cy ? 1 : 0;
		turned(HERE, 0, cx, cy);
		if (dx != 0 && dy != 0) {
			turned(ARROW_CORNER, dx > 0 ? dy < 0 ? 0 : 49152 : dy < 0 ? 16384 : 32768, cx, cy);
		} else {
			turned(ARROW, dx > 0 ? 0 : dx < 0 ? 32768 : dy < 0 ? 16384 : 49152, cx, cy);
		}
		hit(cx - 20, cy - 20, 40, 40, FOCUS, "You are here", () -> pan(at[0], at[1]));
	}

	/** Sprite [id] turned [angle] (65536 a turn, anticlockwise) about its middle at sx, sy. */
	private static void turned(int id, int angle, int sx, int sy) {
		SoftwareSprite s = made.computeIfAbsent(id + "@" + angle, k -> {
			SoftwareSprite p = AcademyOsrsUi.piece(id);
			return p == null ? null : turn(p, angle);
		});
		if (s != null) {
			AcademyDraw.sprite(s).render(sx - s.width / 2, sy - s.height / 2);
		}
	}

	static SoftwareSprite turn(SoftwareSprite p, int angle) {
		int side = 52;
		SoftwareSprite out = new SoftwareSprite(side, side);
		double a = angle * Math.PI * 2 / 65536, cos = Math.cos(a), sin = Math.sin(a), mid = (side - 1) / 2.0;
		for (int py = 0; py < side; py++) {
			for (int px = 0; px < side; px++) {
				double dx = px - mid, dy = py - mid;
				int fx = (int) Math.round(mid + dx * cos - dy * sin) - p.xOffset, fy = (int) Math.round(mid + dx * sin + dy * cos) - p.yOffset;
				if (fx >= 0 && fy >= 0 && fx < p.width && fy < p.height) {
					out.pixels[py * side + px] = p.pixels[fy * p.width + fx];
				}
			}
		}
		return out;
	}

	// ---- the overview ----

	private static SoftwareSprite overviewPicture;

	private static void drawOverview() {
		AcademyFleetMap.Area a = map.area;
		if (overviewPicture == null) {
			double fit = Math.min(200.0 / a.width, 200.0 / a.length);
			int ow = Math.max(50, (int) (a.width * fit)), oh = Math.max(50, (int) (a.length * fit));
			SoftwareSprite s = new SoftwareSprite(ow, oh);
			into(s, () -> map.with(() -> WorldMap.renderMapViewport(ow, 0, a.width, 0, 0, a.length, oh, 0)));
			overviewPicture = s;
		}
		int ow = overviewPicture.width, oh = overviewPicture.height, ox = mapX + mapW - ow - 3, oy = mapY + mapH - oh - 3;
		overviewAt = new Rectangle(ox, oy, ow, oh);
		AcademyDraw.drawRect(ox - 1, oy - 1, ow + 2, oh + 2, 0x474745);
		AcademyDraw.drawRect(ox - 2, oy - 2, ow + 4, oh + 4, 0x0e0e0c);
		AcademyDraw.sprite(overviewPicture).render(ox, oy);
		int l = (int) ((viewX - a.originX - mapW / 2 / pixels) * ow / a.width), t = (int) ((a.originY + a.length - viewY - mapH / 2 / pixels) * oh / a.length);
		int rw = Math.max(2, (int) (mapW / pixels * ow / a.width)), rh = Math.max(2, (int) (mapH / pixels * oh / a.length));
		int[] clip = new int[4];
		AcademyDraw.saveClip(clip);
		AcademyDraw.setClip(ox, oy, ox + ow, oy + oh);
		AcademyDraw.fillRectAlpha(ox + l, oy + t, rw, rh, 0xff3f3f, 55);
		AcademyDraw.drawRectAlpha(ox + l, oy + t, rw, rh, 0xff3f3f, 155);
		double[] at = marker();
		if (at != null && shows[S_HERE]) {
			AcademyDraw.fillRect(ox + (int) ((at[0] - a.originX) * ow / a.width) - 1, oy + (int) ((a.originY + a.length - at[1]) * oh / a.length) - 1, 3, 3, WHITE);
		}
		AcademyDraw.restoreClip(clip);
	}

	// ---- keeping it ----

	static java.util.Map<String, Object> saved() {
		java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
		m.put("window", new int[] {x, y, w, h});
		m.put("key", key);
		m.put("shows", shows);
		return m;
	}

	static void load(Object o) {
		if (!(o instanceof java.util.Map)) {
			return;
		}
		java.util.Map<?, ?> m = (java.util.Map<?, ?>) o;
		if (m.get("window") instanceof List && ((List<?>) m.get("window")).size() == 4) {
			List<?> r = (List<?>) m.get("window");
			x = ((Number) r.get(0)).intValue();
			y = ((Number) r.get(1)).intValue();
			w = ((Number) r.get(2)).intValue();
			h = ((Number) r.get(3)).intValue();
		}
		if (m.get("key") instanceof Boolean) {
			key = (Boolean) m.get("key");
		}
		if (m.get("shows") instanceof List) {
			List<?> s = (List<?>) m.get("shows");
			for (int i = 0; i < Math.min(shows.length, s.size()); i++) {
				shows[i] = !Boolean.FALSE.equals(s.get(i));
			}
		}
	}

	/** The driver's line on the window: its state for the tests. */
	static String describe() {
		return !open ? "shut" : (place == null ? "-" : place.id) + (map == null ? " loading " + AcademyWorldMapData.percent : " at " + Math.round(viewX * 10) / 10.0 + "," + Math.round(viewY * 10) / 10.0)
			+ " zoom " + ZOOMS[step()] + " window " + x + "," + y + " " + w + "x" + h + " map " + mapX + "," + mapY + " " + mapW + "x" + mapH;
	}

	private AcademyWorldMap() {
	}
}
