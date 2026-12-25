package rt4;

import com.google.gson.Gson;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * academy: the Fleet view, the account's characters in this world at once, in the world map's own window (755). The
 * Agents panel's Fleet view button opens the world map as its orb does; while the view is on, the map area is cut into
 * 2x2, 3x3 or 4x4 tiles divided by the frame's own border, each the world map's renderer (renderMapViewport, its icons)
 * at the minimap's scale centred on one character, with the minimap's dots for the NPCs and players about it (the feed,
 * /api/agents/mine/near), its own white square, a red ring on what it fights, the resizable layout's hitpoints and
 * prayer orbs, its name and the skill it trains, and its action line as the Agents panel words it; a red frame while it
 * is in danger. The map's bar holds the view's sizes and the count. One click on a tile watches that character, as its
 * row in the panel does. A character off the surface map (a dungeon, a floor upstairs, an instance) is drawn from the
 * cache's map squares as the world map draws its own (AcademyFleetMap). The bar's Command button shows them all as
 * dots on the world map, for orders to many at once (AcademyFleetCommand). The bar's Bank button (or the Agents panel's) shows the characters' banks as one in the
 * map's place (AcademyFleetBank), its Quests button their quest journal across them (AcademyFleetQuests); a size goes back
 * to the tiles. Each tile of a character an AI drives has an idle bar (/api/agents/mine/idle), as the game's hitpoints bar
 * drawn: green for the share of the last hour's ticks it acted, red for idle, with that share, or how long it has stood
 * idle in red once that is a minute; over the tile, its line says the hour's and the login's shares and its longest stretch. On the title screen, with the account remembered (its
 * Remember-me token reads the feed, as the Agents panel's list there), the view covers the title screen with the surface
 * map loaded from the cache as the world map loads it, the bar below with a Close; a click on a tile logs in watching
 * that character, and any login ends the view. While watching (AcademyWatch), whose clicks the world ignores, the client
 * opens the world map's window itself, and its Close brings back the frame it stood in (closeLocally).
 */
public final class AcademyFleet {
	private static final int WORLD_MAP = 755;
	/** The map's "You are here" marker and the bar's key, zoom and overview buttons and search: hidden while the view is on. */
	private static final int[] HIDDEN = {6, 17, 18, 19, 20};
	/** The world map's buttons that open it: fixed (548:66) and resizable (746:110), as the world sends them. */
	private static final int FIXED = 548, RESIZABLE = 746;
	/** The minimap's scale: 4 px a tile (the world map's zoom 8). */
	private static final float ZOOM = 8F;
	/** The divider between tiles: the frame's border columns, dark, light edge, stone, stone, lit stone, dark. */
	private static final int[] SEP = {0x312a1b, 0x756b59, 0x4e4836, 0x4e4836, 0x565040, 0x312a1b};
	/** The bar's height under the tiles on the title screen, and its ground: the frame's stone. */
	private static final int BAR_H = 32, STONE = 0x3e3529;
	private static final int ORANGE = 0xff981f, YELLOW = 0xffff00, WHITE = 0xffffff, RED = 0xff0000, GREEN = 0x00ff00;
	/** The orbs' sprites: the resizable layout's mirrored frame, the fills, the drained cover, the icons. */
	private static final int ORB_FRAME = 1207, HP_FILL = 1208, PRAYER_FILL = 1209, ORB_EMPTY = 1245, HP_ICON = 1197, PRAYER_ICON = 1198;
	private static final int ORB_W = 57, ORB_H = 34, CIRCLE = 31;
	/** The Skills tab's icon of each skill, by name. */
	private static final Map<String, Integer> SKILL_SPRITE = new HashMap<>();
	private static final String[] SKILLS = {"Attack", "Strength", "Defence", "Ranged", "Prayer", "Magic", "Runecrafting", "Construction",
		"Hitpoints", "Agility", "Herblore", "Thieving", "Crafting", "Fletching", "Slayer", "Hunter", "Mining", "Smithing", "Fishing",
		"Cooking", "Firemaking", "Woodcutting", "Farming", "Summoning", "Dungeoneering"};
	private static final int[] SKILL_IDS = {197, 198, 199, 200, 201, 202, 215, 221, 203, 204, 205, 206, 207, 208, 216, 220, 209, 210, 211,
		212, 213, 214, 217, 222, 3028};
	private static final long POLL_MS = 1000;

	static {
		for (int i = 0; i < SKILLS.length; i++) {
			SKILL_SPRITE.put(SKILLS[i], SKILL_IDS[i]);
		}
	}

	/** One character as the feed gives it. */
	static final class Near {
		String character, name, skill;
		int x, y, z;
		Integer hp, maxHp, prayer, maxPrayer, wilderness;
		List<List<Integer>> players = Collections.emptyList(), npcs = Collections.emptyList();
		Target target;
		/** Its instance's chunk table; null off an instance. */
		Instance instance;
		/** The keys of the squares its tile reads (region id -> four), off the surface. */
		Map<String, int[]> keys;
	}

	/** An instance's build area about its character, as its client gets it: chunks[cx * 13 + cy] from chunk x, y. */
	static final class Instance {
		int x, y;
		int[] chunks;
		transient String key;
	}

	static final class Target {
		int dx, dy;
		String name;
	}

	private static final class Feed {
		List<Near> characters;
	}

	/** One AI-driven character's ticks as /api/agents/mine/idle gives them: idle shares in percent, stretches in seconds. */
	static final class Idle {
		String character, name;
		long hourTicks, hourIdle, loginTicks, loginIdle, longest, idleNow;
	}

	private static final class IdleFeed {
		List<Idle> characters;
	}

	/** The Agents panel's words and colour for a character ({text, rgb}), the plugin's; null while it is off. */
	public static volatile Function<AcademyAgents.Char, Object[]> status;

	private static volatile boolean on;
	/** The view covers the title screen, not the world map's window. */
	private static volatile boolean title;
	/** The Bank in the map's place, not the tiles. */
	private static volatile boolean bank;
	/** The Quests in the map's place, not the tiles. */
	private static volatile boolean quests;
	/** Command in the map's place, not the tiles (AcademyFleetCommand). */
	private static volatile boolean command;
	/** The idle feed by character name. */
	private static volatile Map<String, Idle> idles = Collections.emptyMap();
	private static boolean askingIdle;
	private static long askedIdleAt;
	private static final long IDLE_POLL_MS = 5000;
	/** Idle this long now (seconds) and a character stands out; the idle bar's width. */
	private static final int STUCK_S = 60, IDLE_W = 32;
	private static volatile List<Near> fleet = Collections.emptyList();
	private static int size = 2;
	private static long openedAt;
	/** Whether the world map has opened since the view was asked for. */
	private static boolean seen;
	/** The game frame (548 or 746) the map's window stands in for, opened here while watching; -1: none. */
	private static int localFrame = -1;
	private static int renderedLoop = -100;
	private static boolean asking;
	private static long askedAt;
	private static long handledClick = -1;
	/** How a tile's click watches its character (AcademyWatch.watch: null, or why it can't). */
	static java.util.function.BiFunction<String, Integer, String> watcher = AcademyWatch::watch;
	/** Whether the watch going on began at a tile: Back (Esc, or the watch strip's Back) returns to the tiles. */
	private static boolean watchedFromTile;
	/** The map area and the tiles as drawn last; the bar's buttons. */
	private static int areaX, areaY, areaW, areaH;
	private static int[][] drawnTiles = new int[0][];
	private static final List<Near> drawnFleet = new ArrayList<>();
	private static final int BUTTON_W = 42, BUTTON_H = 26;
	/** The bar's buttons: 2x2, 3x3, 4x4, then Command, Bank and Quests; on the title screen Close at its right end. */
	private static final int COMMAND_BUTTON = 3, BANK_BUTTON = 4, QUESTS_BUTTON = 5, CLOSE_BUTTON = 6;
	private static final int[] BUTTON_WS = {BUTTON_W, BUTTON_W, BUTTON_W, 68, BUTTON_W, 52};
	private static final int CLOSE_W = 52;
	/** With more characters than the 4x4 tiles hold, the view opens on Command until a page is picked. */
	static final int TILES_MOST = 16;
	private static boolean chosen;
	private static final Map<Integer, Sprite> sprites = new HashMap<>();
	private static boolean spritesGl;

	/** Why the Agents panel's Fleet view and Bank buttons can't open the view now; null: they can. */
	public static String unavailable() {
		AcademyAccounts.Account a = AcademyLogin.remembered();
		return unavailable(client.gameState, a != null && a.token != null);
	}

	/** In the game (state 30), or on the title screen (10) with an account remembered whose token reads the feed. */
	static String unavailable(int gameState, boolean remembered) {
		if (gameState == 30 || gameState == 10 && remembered) {
			return null;
		}
		return gameState == 10 ? "Log in once with Remember me ticked to see your characters in the Fleet view." : "Wait for the game to load to open the Fleet view.";
	}

	/** The Agents panel's Fleet view button: the world map opened as its orb opens it, with the view on; on the title
	 *  screen, the view over it. Client thread. */
	public static void open() {
		if (unavailable() != null) {
			return;
		}
		on = true;
		bank = false;
		quests = false;
		seen = false;
		openedAt = System.currentTimeMillis();
		drawnTiles = new int[0][];
		title = client.gameState == 10;
		if (title) {
			surface();
			return;
		}
		if (InterfaceList.topLevelInterface == WORLD_MAP) {
			return;
		}
		if (AcademyWatch.on()) { // a watch's clicks move nothing on the world: the map's window is opened here
			openLocally();
			return;
		}
		int top = InterfaceList.topLevelInterface == RESIZABLE ? RESIZABLE << 16 | 110 : FIXED << 16 | 66;
		Protocol.outboundBuffer.p1isaac(10); // the button, as MiniMenu sends it (530's IF_ACTION_CS)
		Protocol.outboundBuffer.p4(top);
	}

	public static boolean on() {
		return on;
	}

	/** The world map's window in place of the game frame, as the world's IF_OPENSUB opens it, on the watched tile. */
	private static void openLocally() {
		localFrame = InterfaceList.topLevelInterface;
		int tile = Player.plane << 28 | (PlayerList.self.movementQueueX[0] + Camera.originX) << 14 | PlayerList.self.movementQueueY[0] + Camera.originY;
		VarcDomain.varcs[622] = VarcDomain.varcs[674] = tile; // the map's load script opens the area holding it
		top(WORLD_MAP);
	}

	private static void top(int id) {
		InterfaceList.topLevelInterface = id;
		InterfaceList.resetAnimations(id);
		InterfaceList.layoutTopLevel(false);
		InterfaceList.runOnLoadScripts(id);
		for (int i = 0; i < 100; i++) {
			InterfaceList.rectangleDirty[i] = true;
		}
	}

	/**
	 * A click on the map's Close ([componentId]) while its window was opened here: the frame it stood in comes back, as
	 * the world would send it. True: handled, nothing goes to the world.
	 */
	public static boolean closeLocally(int componentId) {
		if (localFrame < 0 || componentId != (WORLD_MAP << 16 | 3)) {
			return false;
		}
		restoreFrame();
		return true;
	}

	private static void restoreFrame() {
		int frame = localFrame;
		localFrame = -1;
		if (frame >= 0 && InterfaceList.topLevelInterface == WORLD_MAP) {
			top(frame);
			WorldMap.reset(); // as the world's close sends it: the map's memory freed and the scene built again
		}
	}

	/** The Agents panel's Bank button: the Fleet view opened on its Bank. Client thread. */
	public static void openBank() {
		open();
		showBank();
	}

	private static void showBank() {
		bank = true;
		quests = false;
		command = false;
		AcademyFleetBank.reset();
	}

	private static void showQuests() {
		quests = true;
		command = false;
		closeBank();
		AcademyFleetQuests.reset();
	}

	private static void showCommand() {
		closeBank();
		closeQuests();
		command = true;
		AcademyFleetCommand.reset();
	}

	/** The view's page by name: "command", "bank", "quests", else the tiles (the driver's `fleet`). */
	static void page(String name) {
		chosen = true;
		if (name.equals("command")) {
			showCommand();
		} else if (name.equals("bank")) {
			showBank();
		} else if (name.equals("quests")) {
			showQuests();
		} else {
			closeBank();
			closeQuests();
			command = false;
		}
	}

	/** The Quests' close button: the tiles again. */
	static void closeQuests() {
		quests = false;
	}

	static boolean bankOn() {
		return on && bank;
	}

	static boolean commandOn() {
		return on && command && !bank && !quests;
	}

	/** The Bank's close button: the tiles again. */
	static void closeBank() {
		bank = false;
		AcademyFleetBank.typing = false;
	}

	private static void off() {
		on = false;
		bank = false;
		quests = false;
		AcademyFleetBank.typing = false;
		AcademyFleetCommand.letGo();
		restoreFrame(); // a window opened here while watching
		if (title) {
			title = false;
			WorldMap.clear(false); // the map the title screen loaded: the game's window loads its own
			return;
		}
		Component[] map = InterfaceList.components[WORLD_MAP];
		if (map != null) {
			for (int i : HIDDEN) {
				if (i < map.length && map[i] != null) {
					map[i].hidden = false;
				}
			}
		}
	}

	// ---- the world map's area (WorldMap.render, once the map is loaded) ----

	/** In place of the map in its area x, y, w, h while the view is on: the tiles. False: the map as it is. */
	static boolean render(int x, int y, int w, int h) {
		if (!on || !title && InterfaceList.topLevelInterface != WORLD_MAP || WorldMap.currentMap == null) {
			return false;
		}
		renderedLoop = client.loop;
		Component[] map = title ? null : InterfaceList.components[WORLD_MAP];
		for (int i : HIDDEN) {
			if (map != null && i < map.length && map[i] != null) {
				map[i].hidden = true;
			}
		}
		areaX = x;
		areaY = y;
		areaW = w;
		areaH = h;
		if (bank) {
			drawnTiles = new int[0][];
			AcademyFleetBank.render(x, y, w, h);
			return true;
		}
		if (quests) {
			drawnTiles = new int[0][];
			AcademyFleetQuests.render(x, y, w, h);
			return true;
		}
		if (command) {
			drawnTiles = new int[0][];
			AcademyFleetCommand.render(x, y, w, h, title);
			return true;
		}
		poll();
		pollIdle();
		List<Near> all = fleet;
		if (!chosen && all.size() > TILES_MOST) {
			chosen = true;
			showCommand();
		}
		int[][] tiles = tiles(size, x, y, w, h);
		drawnTiles = tiles;
		drawnFleet.clear();
		fill(x, y, w, h, 0);
		for (int i = 0; i < tiles.length; i++) {
			int[] t = tiles[i];
			Near n = i < all.size() ? all.get(i) : null;
			drawnFleet.add(n);
			clip(t[0], t[1], t[0] + t[2], t[1] + t[3]);
			if (n != null) {
				tile(n, t, over(t));
			}
			clip(x, y, x + w, y + h);
			// the dividers right of and below the tile, as the frame's border
			if (t[0] + t[2] < x + w) {
				for (int c = 0; c < SEP.length; c++) {
					fill(t[0] + t[2] + c, t[1], 1, t[3] + (t[1] + t[3] < y + h ? SEP.length : 0), SEP[c]);
				}
			}
			if (t[1] + t[3] < y + h) {
				for (int c = 0; c < SEP.length; c++) {
					fill(t[0], t[1] + t[3] + c, t[2], 1, SEP[c]);
				}
			}
		}
		return true;
	}

	/** [name]'s tile in t, as the tiles draw it (Command's close-up); false: not in the feed yet. */
	static boolean closeUp(String name, int[] t) {
		poll();
		pollIdle();
		for (Near n : fleet) {
			if (n.name.equals(name)) {
				tile(n, t, over(t));
				return true;
			}
		}
		return false;
	}

	private static void tile(Near n, int[] t, boolean hover) {
		int x = t[0], y = t[1], w = t[2], h = t[3];
		if (surface(n)) {
			map(t, n.x - WorldMap.originX, WorldMap.originY + WorldMap.length - n.y - 1);
		} else {
			AcademyFleetMap.Area a = AcademyFleetMap.area(n);
			if (a != null) {
				AcademyFleetMap.drawWith(a, () -> map(t, a.mapX(n.x), a.mapY(n.y)));
			}
		}
		for (List<Integer> d : n.npcs) {
			dot(Sprites.mapdots == null ? null : Sprites.mapdots[1], t, d.get(0), d.get(1));
		}
		for (List<Integer> d : n.players) {
			dot(Sprites.mapdots == null ? null : Sprites.mapdots[2], t, d.get(0), d.get(1));
		}
		if (n.target != null) {
			int[] p = spot(t, n.target.dx, n.target.dy);
			dot(Sprites.mapdots == null ? null : Sprites.mapdots[1], t, n.target.dx, n.target.dy);
			rect(p[0] - 4, p[1] - 4, 8, 9, RED);
		}
		int[] me = spot(t, 0, 0);
		fill(me[0] - 1, me[1] - 1, 3, 3, WHITE);
		AcademyAgents.Char c = known(n);
		Object[] said = status(c);
		boolean danger = danger(n.hp == null ? 0 : n.hp, n.maxHp == null ? 0 : n.maxHp, n.wilderness != null && n.wilderness > 0);
		// the name and the line on half-dark bands, as OSRS's transparent chatbox sits on the scene
		alpha(x, y, w - ORB_W - 5, 20, 0, 120);
		alpha(x, y + h - 19, w, 19, 0, 120);
		int nx = x + 4;
		Integer icon = n.skill == null ? null : SKILL_SPRITE.get(n.skill);
		Sprite s = icon == null ? null : sprite(icon);
		if (s != null) {
			int sh = Math.min(18, s.height), sw = s.width * sh / Math.max(1, s.height);
			s.renderResized(nx, y + 1 + (19 - sh) / 2, sw, sh);
			nx += sw + 3;
		}
		Idle idle = idles.get(n.name);
		if (idle != null && idle.hourTicks <= 0) {
			idle = null;
		}
		if (Fonts.p12Full != null) {
			Fonts.p12Full.renderLeft(JagString.of(AcademyCharacters.shownName(n.name)), nx, y + 15, hover ? ORANGE : WHITE, 0);
			String line = danger ? n.hp + "/" + n.maxHp + " hitpoints" : hover && idle != null ? idleLine(idle) : (String) said[0];
			Fonts.p12Full.renderLeft(JagString.of(line), x + 4, y + h - 5, danger ? RED : hover && idle != null ? WHITE : (Integer) said[1], 0);
		}
		if (idle != null) {
			idleBar(idle, x + 4, y + h - 19 - 13);
		}
		int oy = y + (!title && x + w == areaX + areaW && y == areaY ? 22 : 2); // below the map's Close in the top right tile
		orb(x + w - ORB_W - 2, oy, n.hp, n.maxHp, HP_FILL, HP_ICON);
		orb(x + w - ORB_W - 2, oy + ORB_H + 1, n.prayer, n.maxPrayer, PRAYER_FILL, PRAYER_ICON);
		if (hover || danger) {
			int c2 = hover ? YELLOW : RED;
			rect(x, y, w, h, c2);
			rect(x + 1, y + 1, w - 2, h - 2, c2);
		}
	}

	/** Whether the surface's world map draws [n]'s tile: plane 0, off an instance, on a square of the loaded map. */
	private static boolean surface(Near n) {
		return n.instance == null && n.z == 0 && WorldMap.width > 0 && onMap(n.x, n.y, WorldMap.originX, WorldMap.originY, WorldMap.width, WorldMap.length)
			&& WorldMap.currentMap.containsDisplayCoordinate(n.y, n.x);
	}

	/** The world map's renderer in tile t, centred on map tile mapX, mapY (the map's own units, y down). */
	private static void map(int[] t, int mapX, int mapY) {
		map(t, mapX, mapY, ZOOM, false);
	}

	/** At [zoom] (px a tile, twice over), with the map's place names ([labels]) as that zoom writes them. */
	static void map(int[] t, int mapX, int mapY, float zoom, boolean labels) {
		if (zoom <= AcademyFleetOverview.FROM) {
			AcademyFleetOverview.draw(t, mapX, mapY, zoom);
			return;
		}
		int x = t[0], y = t[1], w = t[2], h = t[3];
		int hw = (int) (w / zoom), hh = (int) (h / zoom);
		int left = mapX - hw, right = mapX + hw, top = mapY - hh, bottom = mapY + hh;
		if (GlRenderer.enabled) {
			if (buffer == null || buffer.width != w || buffer.height != h) {
				buffer = new SoftwareSprite(w, h);
			}
			SoftwareRaster.setSize(buffer.pixels, w, h);
			WorldMap.renderMapViewport(w, 0, right, top, 0, bottom, h, left);
			WorldMap.renderMapIcons(w, 0, right, bottom, h, 0, left, top);
			if (labels) {
				labels(0, 0, w, h, left, top, right, bottom, zoom);
			}
			GlRaster.drawPixels(buffer.pixels, x, y, w, h);
			SoftwareRaster.pixels = null;
		} else {
			WorldMap.renderMapViewport(x + w, y, right, top, x, bottom, y + h, left);
			WorldMap.renderMapIcons(x + w, x, right, bottom, y + h, y, left, top);
			if (labels) {
				labels(x, y, x + w, y + h, left, top, right, bottom, zoom);
			}
		}
	}

	private static SoftwareSprite buffer;

	/** The names' sizes go by the world map's own zoom, which its window keeps. */
	static void labels(int dstLeft, int dstTop, int dstRight, int dstBottom, int left, int top, int right, int bottom, float zoom) {
		float was = WorldMap.zoom;
		WorldMap.zoom = zoom;
		WorldMap.renderMapLabels(dstLeft, dstTop, left, dstRight, bottom, top, right, dstBottom);
		WorldMap.zoom = was;
	}

	/** A tile's idle bar at x, y: the game's hitpoints bar (green acting, red idle, over the last hour) and its words on a
	 *  half-dark band. */
	private static void idleBar(Idle i, int x, int y) {
		Font f = Fonts.p11Full;
		String label = idleLabel(i);
		int lw = f == null ? 0 : f.getStringWidth(JagString.of(label));
		alpha(x - 4, y - 2, IDLE_W + lw + 12, 13, 0, 120);
		fill(x, y + 2, IDLE_W, 5, 0);
		int green = (int) ((IDLE_W - 2) * Math.max(0, 100 - i.hourIdle) / 100);
		fill(x + 1, y + 3, green, 3, GREEN);
		fill(x + 1 + green, y + 3, IDLE_W - 2 - green, 3, RED);
		if (f != null) {
			f.renderLeft(JagString.of(label), x + IDLE_W + 4, y + 9, stuck(i) ? RED : WHITE, 0);
		}
	}

	/** The bar's words: the last hour's idle share, or "Idle 3m" once it has stood idle a minute. */
	static String idleLabel(Idle i) {
		return stuck(i) ? "Idle " + duration(i.idleNow) : i.hourIdle + "% idle";
	}

	/** Over the tile: "Idle 42% this hour, 30% since login · longest 7m". */
	static String idleLine(Idle i) {
		return "Idle " + i.hourIdle + "% this hour, " + i.loginIdle + "% since login · longest " + duration(i.longest);
	}

	/** Idle a minute or more now. */
	static boolean stuck(Idle i) {
		return i.idleNow >= STUCK_S;
	}

	/** Seconds as "45s", "3m", "1h 5m". */
	static String duration(long s) {
		if (s < 60) {
			return s + "s";
		}
		long m = s / 60;
		return m < 60 ? m + "m" : m / 60 + "h " + m % 60 + "m";
	}

	/** The resizable layout's orb: mirrored frame, the fill drained from the top, icon, number in p11 as script805 colours it. */
	private static void orb(int x, int y, Integer cur, Integer max, int fillId, int iconId) {
		Sprite frame = sprite(ORB_FRAME), fill = sprite(fillId), empty = sprite(ORB_EMPTY), icon = sprite(iconId);
		if (frame == null || cur == null || max == null || max <= 0) {
			return;
		}
		int cx = x + ORB_W - 1 - CIRCLE;
		frame.render(x, y);
		if (fill != null) {
			fill.render(cx, y + 1);
		}
		int percent = Math.max(0, Math.min(100, cur * 100 / max));
		int drained = AcademySpecOrb.emptyHeight(percent * 10);
		if (empty != null && drained > 0) {
			int l = clipLeft(), tp = clipTop(), r = clipRight(), b = clipBottom();
			clip(Math.max(l, cx), Math.max(tp, y + 1), Math.min(r, cx + CIRCLE), Math.min(b, y + 1 + drained));
			empty.render(cx, y + 1);
			clip(l, tp, r, b);
		}
		if (icon != null) {
			icon.render(cx + 6, y + 7);
		}
		if (Fonts.p11Full != null) {
			Fonts.p11Full.renderCenter(JagString.parseInt(cur), x + 14, y + 26, AcademySpecOrb.colour(percent), 0);
		}
	}

	private static void dot(Sprite s, int[] t, int dx, int dy) {
		if (s == null) {
			return;
		}
		int[] p = spot(t, dx, dy);
		s.render(p[0] - s.width / 2, p[1] - s.height / 2);
	}

	/** The panel's character for [n] in this world, with the feed's live numbers; else one the person plays. */
	private static AcademyAgents.Char known(Near n) {
		AcademyAgents.View v = AcademyAgents.pinned != null ? AcademyAgents.pinned : AcademyAgents.last;
		AcademyAgents.Char c = new AcademyAgents.Char();
		c.name = n.name;
		c.status = "online";
		if (v != null) {
			List<AcademyAgents.Char> all = new ArrayList<>(v.own);
			for (AcademyAgents.Agent a : v.agents) {
				all.addAll(a.characters);
			}
			for (AcademyAgents.Char k : all) {
				if (k.name != null && k.name.equals(n.name) && k.worldId == AcademyHop.currentWorld()) {
					c.status = k.status;
					c.line = k.line;
					c.agent = k.agent;
				}
			}
		}
		c.hp = n.hp;
		c.maxHp = n.maxHp;
		c.wilderness = n.wilderness;
		c.skill = n.skill;
		return c;
	}

	private static Object[] status(AcademyAgents.Char c) {
		Function<AcademyAgents.Char, Object[]> f = status;
		Object[] said = f == null ? null : f.apply(c);
		return said != null ? said : new Object[] {"Online", GREEN};
	}

	// ---- after the interfaces: the bar; clicks ----

	/** The surface's map, whichever map the window named (none, opened from the panel; a dungeon's, below ground). */
	private static void surface() {
		rt4.Map surface = MapList.getContainingSource(3222, 3218);
		if (surface != null && WorldMap.currentMap != surface) {
			WorldMap.switchMap(surface.group);
		}
	}

	/** After the interfaces: the map's bar with the view's sizes and the count; the view ends when the map has closed. */
	public static void draw() {
		if (!on) {
			return;
		}
		if (title) {
			off(); // the game began (a tile's watch, the panel, the title screen's own login): the title's view ends
			return;
		}
		if (InterfaceList.topLevelInterface == WORLD_MAP) {
			seen = true;
			surface();
		} else if (seen || System.currentTimeMillis() - openedAt > 20000) {
			off(); // the map closed (its Close, a watch's login), or never opened (in combat)
			return;
		}
		if (client.loop - renderedLoop > 10) {
			return; // the map still loading
		}
		bar();
	}

	/**
	 * On the title screen while the view is on, in place of the title screen's own (client.mainRedraw): the tiles, or the
	 * Bank, over the canvas, the surface map loading first as the world map's window shows it, the bar below. False:
	 * the title screen as ever.
	 */
	public static boolean drawTitle() {
		if (!on || !title || GlRenderer.enabled) {
			return false;
		}
		GameShell.fullRedraw = true;
		int cw = GameShell.canvasWidth, ch = GameShell.canvasHeight, h = ch - BAR_H - SEP.length;
		SoftwareRaster.resetClip();
		fill(0, 0, cw, ch, STONE);
		for (int c = 0; c < SEP.length; c++) {
			fill(0, h + c, cw, 1, SEP[c]);
		}
		areaX = 0;
		areaY = 0;
		areaW = cw;
		areaH = h;
		WorldMap.render(0, 0, h, cw);
		SoftwareRaster.resetClip();
		bar();
		return true;
	}

	/** On the title screen while the view covers it (AcademyLogin.update, in place of the box's own): the Bank's search
	 *  takes the keys, else Esc closes the view; then the clicks. */
	public static void titleInput() {
		if (AcademyFleetBank.typing()) {
			AcademyFleetBank.keys();
		} else if (!AcademyFleetCommand.keys()) {
			for (int i = 0; i < InterfaceList.keyQueueSize; i++) {
				if (InterfaceList.keyCodes[i] == 13) {
					off();
				}
			}
			InterfaceList.keyQueueSize = 0;
		}
		click();
	}

	/** Whether the view covers the title screen. */
	public static boolean onTitle() {
		return on && title;
	}

	/** The bar under the area: "Fleet view", the sizes and Bank (Close on the title screen), and the count. */
	private static void bar() {
		Font f = Fonts.p12Full, b = Fonts.b12Full;
		if (f == null || b == null) {
			return;
		}
		int by = barY();
		b.renderLeft(JagString.of("Fleet view"), areaX + 14, by + 21, ORANGE, 0);
		int[][] buttons = buttons();
		int over = button(Mouse.lastMouseX, Mouse.lastMouseY);
		for (int i = 0; i < buttons.length; i++) {
			int[] r = buttons[i];
			fill(r[0], r[1], r[2], r[3], 0x4e4836);
			fill(r[0], r[1], r[2], 1, 0x756b59);
			fill(r[0], r[1], 1, r[3], 0x756b59);
			fill(r[0], r[1] + r[3] - 1, r[2], 1, 0x312a1b);
			fill(r[0] + r[2] - 1, r[1], 1, r[3], 0x312a1b);
			int n = i + 2;
			boolean lit = i == COMMAND_BUTTON ? commandOn() : i == BANK_BUTTON ? bank : i == QUESTS_BUTTON ? quests : i < COMMAND_BUTTON && !bank && !quests && !command && n == size;
			String label = i == CLOSE_BUTTON ? "Close" : i == COMMAND_BUTTON ? "Command" : i == BANK_BUTTON ? "Bank" : i == QUESTS_BUTTON ? "Quests" : n + "x" + n;
			f.renderCenter(JagString.of(label), r[0] + r[2] / 2, r[1] + 18, lit || i == over ? WHITE : YELLOW, 0);
		}
		int[] last = buttons[QUESTS_BUTTON];
		if (commandOn()) {
			AcademyFleetCommand.bar(last[0] + last[2] + 14, by, title ? buttons[CLOSE_BUTTON][0] - 8 : areaX + areaW - 4);
			return;
		}
		if (quests) {
			AcademyFleetQuests.Journal j = AcademyFleetQuests.journal;
			f.renderLeft(JagString.of(j == null ? "Reading your quests..." : summary(j.characters.size(), 0)), last[0] + last[2] + 14, by + 21, YELLOW, 0);
			return;
		}
		if (bank) {
			f.renderLeft(JagString.of(AcademyFleetBank.bank == null ? "Reading your banks..." : "Every bank of your characters in this world, read now"), last[0] + last[2] + 14, by + 21, YELLOW, 0);
			return;
		}
		List<Near> all = fleet;
		int danger = 0;
		for (Near n : all) {
			if (danger(n.hp == null ? 0 : n.hp, n.maxHp == null ? 0 : n.maxHp, n.wilderness != null && n.wilderness > 0)) {
				danger++;
			}
		}
		f.renderLeft(JagString.of(all.isEmpty() ? "None of your characters is in this world." : summary(all.size(), danger)), last[0] + last[2] + 14, by + 21, YELLOW, 0);
	}

	/** In the frame's clicks: a size, or a tile's character watched; on the title screen Close. */
	public static void click() {
		boolean drawn = on && client.loop - renderedLoop <= 10;
		if (bank && drawn) {
			AcademyFleetBank.wheel(MouseWheel.wheelRotation);
		}
		if (quests && drawn) {
			AcademyFleetQuests.wheel(MouseWheel.wheelRotation);
		}
		if (commandOn() && drawn) {
			AcademyFleetCommand.wheel(MouseWheel.wheelRotation);
			AcademyFleetCommand.drag();
		}
		if (!on || Mouse.clickButton != 1 || Mouse.clickTime == handledClick) {
			return;
		}
		int b = button(Mouse.clickX, Mouse.clickY);
		if (b == CLOSE_BUTTON) { // the title screen's: the map may still be loading
			handledClick = Mouse.clickTime;
			off();
			return;
		}
		if (!drawn) {
			return;
		}
		if (b >= 0) {
			handledClick = Mouse.clickTime;
			chosen = true;
			if (b == COMMAND_BUTTON) {
				showCommand();
			} else if (b == BANK_BUTTON) {
				showBank();
			} else if (b == QUESTS_BUTTON) {
				showQuests();
			} else {
				size = b + 2;
				command = false;
				closeBank();
				closeQuests();
			}
			return;
		}
		if (command && !bank && !quests) {
			handledClick = Mouse.clickTime;
			AcademyFleetCommand.click(Mouse.clickX, Mouse.clickY);
			return;
		}
		if (quests) {
			if (AcademyFleetQuests.click(Mouse.clickX, Mouse.clickY)) {
				handledClick = Mouse.clickTime;
			}
			return;
		}
		if (bank) {
			if (AcademyFleetBank.click(Mouse.clickX, Mouse.clickY)) {
				handledClick = Mouse.clickTime;
			}
			return;
		}
		Near n = tileAt(Mouse.clickX, Mouse.clickY);
		if (n != null) {
			handledClick = Mouse.clickTime;
			watch(n.name);
		}
	}

	/** [name] watched from the view, which closes; the character this client plays: the game itself. */
	static void watch(String name) {
		boolean onTitle = title;
		off();
		if (!onTitle && !AcademyWatch.on() && name.equals(self())) {
			// its window closed by its Close, as MiniMenu sends it
			Protocol.outboundBuffer.p1isaac(10);
			Protocol.outboundBuffer.p4(WORLD_MAP << 16 | 3);
			return;
		}
		String said = watcher.apply(name, AcademyHop.currentWorld());
		watchedFromTile = said == null;
		if (said != null && onTitle) {
			AcademyLogin.setStatus(said);
		} else if (said != null) {
			AcademyRuneLite.gameMessage(said);
		}
	}

	/** The character this client plays, as the feed names it; null on the title screen. */
	private static String self() {
		return PlayerList.self == null || PlayerList.self.username == null ? null : AcademyAccounts.key(PlayerList.self.username.toString());
	}

	/** The character whose tile is at x, y as last drawn; null: none. */
	static Near tileAt(int x, int y) {
		for (int i = 0; i < drawnTiles.length && i < drawnFleet.size(); i++) {
			if (drawnFleet.get(i) != null && in(drawnTiles[i], x, y)) {
				return drawnFleet.get(i);
			}
		}
		return null;
	}

	/** Whether the watch going on began at a tile, so Back returns to the tiles. */
	static boolean watchedFromTile() {
		if (watchedFromTile && AcademyWatch.target() == null) {
			watchedFromTile = false; // the watch ended (Back to me, Take over, a logout)
		}
		return watchedFromTile;
	}

	/** Back from a watch begun at a tile (Esc, the watch strip's Back): the tiles again. True: done. Client thread. */
	public static boolean back() {
		if (on || !watchedFromTile() || unavailable() != null) {
			return false;
		}
		open();
		return true;
	}

	/** The bar's top: in the map's window, under its area; on the title screen, under the divider. */
	private static int barY() {
		return areaY + areaH + (title ? SEP.length : 3);
	}

	private static int[][] buttons() {
		int by = barY(), x = areaX + 104;
		int[][] out = new int[title ? CLOSE_BUTTON + 1 : QUESTS_BUTTON + 1][];
		for (int i = 0; i <= QUESTS_BUTTON; i++) {
			out[i] = new int[] {x, by + 3, BUTTON_WS[i], BUTTON_H};
			x += BUTTON_WS[i] + 6;
		}
		if (title) {
			out[CLOSE_BUTTON] = new int[] {areaX + areaW - CLOSE_W - 14, by + 3, CLOSE_W, BUTTON_H};
		}
		return out;
	}

	private static int button(int mx, int my) {
		int[][] b = buttons();
		for (int i = 0; i < b.length; i++) {
			if (in(b[i], mx, my)) {
				return i;
			}
		}
		return -1;
	}

	private static boolean over(int[] t) {
		return !Cs1ScriptRunner.isMenuOpen && in(t, Mouse.lastMouseX, Mouse.lastMouseY);
	}

	private static boolean in(int[] r, int mx, int my) {
		return mx >= r[0] && my >= r[1] && mx < r[0] + r[2] && my < r[1] + r[3];
	}

	// ---- the feed ----

	/** Asks the world for the feed now and then, on a thread of its own. */
	private static void poll() {
		long now = System.currentTimeMillis();
		if (asking || now - askedAt < POLL_MS) {
			return;
		}
		asking = true;
		askedAt = now;
		ask("/api/agents/mine/near", text -> {
			try {
				Feed f = text == null ? null : new Gson().fromJson(text, Feed.class);
				if (f != null && f.characters != null) {
					for (Near n : f.characters) {
						if (n.keys != null) {
							n.keys.forEach((region, k) -> AcademyFleetMap.keys.put(Integer.parseInt(region), k));
						}
					}
					fleet = f.characters;
				}
			} catch (RuntimeException e) {
				// the last feed stays
			} finally {
				asking = false;
			}
		});
	}

	/** Asks the world for the idle feed now and then. */
	private static void pollIdle() {
		long now = System.currentTimeMillis();
		if (askingIdle || now - askedIdleAt < IDLE_POLL_MS) {
			return;
		}
		askingIdle = true;
		askedIdleAt = now;
		ask("/api/agents/mine/idle", text -> {
			try {
				IdleFeed f = text == null ? null : new Gson().fromJson(text, IdleFeed.class);
				if (f != null && f.characters != null) {
					Map<String, Idle> by = new HashMap<>();
					for (Idle i : f.characters) {
						by.put(i.name, i);
					}
					idles = by;
				}
			} catch (RuntimeException e) {
				// the last feed stays
			} finally {
				askingIdle = false;
			}
		});
	}

	/** Asks the world for [path] of the account's own (/api/agents/mine/...) on a thread of its own; [then] gets the
	 *  answer's text, null when refused or unanswered. */
	static void ask(String path, java.util.function.Consumer<String> then) {
		boolean inGame = client.gameState == 30 && PlayerList.self != null && PlayerList.self.username != null;
		String[] who = auth(inGame, AcademyWatch.on(), inGame ? PlayerList.self.username.toString() : null, AcademyLogin.remembered());
		if (who == null) {
			then.accept(null);
			return;
		}
		String base = GlobalJsonConfig.agentUrl();
		Thread t = new Thread(() -> then.accept(fetch(base, who[0], who[1], path)), "academy-fleet");
		t.setDaemon(true);
		t.start();
	}

	/**
	 * Who asks for the feed, {player, token}: the character played, with this login's session key (token null), in the
	 * game; else the [remembered] account with its Remember-me token (the title screen, a watch); null: neither.
	 */
	static String[] auth(boolean inGame, boolean watching, String self, AcademyAccounts.Account remembered) {
		if (inGame && !watching && self != null) {
			return new String[] {AcademyAccounts.key(self), null};
		}
		return remembered != null && remembered.token != null ? new String[] {AcademyAccounts.key(remembered.name), remembered.token} : null;
	}

	/** The world's [path] for [player]: with this login's session key, or the Remember-me [token]; null when refused. */
	private static String fetch(String base, String player, String token, String path) {
		try {
			HttpURLConnection c;
			if (token == null) {
				c = (HttpURLConnection) new URL(base + path + "?player=" + URLEncoder.encode(player, "UTF-8")).openConnection();
				AcademySession.sign(c);
			} else {
				c = (HttpURLConnection) new URL(base + path).openConnection();
				c.setRequestMethod("POST");
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json");
				Map<String, String> body = new LinkedHashMap<>();
				body.put("player", player);
				body.put("token", token);
				try (OutputStream out = c.getOutputStream()) {
					out.write(new Gson().toJson(body).getBytes(StandardCharsets.UTF_8));
				}
			}
			c.setConnectTimeout(3000);
			c.setReadTimeout(8000);
			if (c.getResponseCode() != 200) {
				return null;
			}
			try (InputStream in = c.getInputStream()) {
				return AcademyHttp.text(in);
			}
		} catch (Exception e) {
			return null;
		}
	}

	// ---- the arithmetic ----

	/** n x n tiles {x, y, w, h} over the area, divided by the frame's border; the last column and row take what is left. */
	static int[][] tiles(int n, int x, int y, int w, int h) {
		int d = SEP.length, tw = (w - (n - 1) * d) / n, th = (h - (n - 1) * d) / n;
		int[][] out = new int[n * n][];
		for (int i = 0; i < n * n; i++) {
			int r = i / n, c = i % n;
			int tx = x + c * (tw + d), ty = y + r * (th + d);
			out[i] = new int[] {tx, ty, c < n - 1 ? tw : x + w - tx, r < n - 1 ? th : y + h - ty};
		}
		return out;
	}

	/** Where in tile t the middle of the tile dx east, dy north of its character is drawn. */
	static int[] spot(int[] t, int dx, int dy) {
		int hw = (int) (t[2] / ZOOM), hh = (int) (t[3] / ZOOM);
		return new int[] {t[0] + (int) ((hw + dx + 0.5) * t[2] / (2 * hw)), t[1] + (int) ((hh - dy + 0.5) * t[3] / (2 * hh))};
	}

	/** The bar's count: "4 characters · 1 in danger". */
	static String summary(int n, int danger) {
		return n + (n == 1 ? " character" : " characters") + (danger > 0 ? " · " + danger + " in danger" : "");
	}

	/** Under a third of its most, or under a half in the Wilderness: as the Agents panel says danger. */
	static boolean danger(int hp, int max, boolean wilderness) {
		return max > 0 && (wilderness ? hp * 2 < max : hp * 3 < max);
	}

	/** Whether the tile x, y is on the loaded map (its origin and size as WorldMap keeps them, y north). */
	static boolean onMap(int x, int y, int originX, int originY, int width, int length) {
		return x >= originX && x < originX + width && y >= originY && y < originY + length;
	}

	// ---- drawing, in either renderer ----

	/** The Skills tab's icon of [skill]; null: none. */
	static Sprite skill(String skill) {
		Integer icon = skill == null ? null : SKILL_SPRITE.get(skill);
		return icon == null ? null : sprite(icon);
	}

	private static Sprite sprite(int id) {
		if (spritesGl != GlRenderer.enabled) {
			sprites.clear();
			spritesGl = GlRenderer.enabled;
		}
		Sprite s = sprites.get(id);
		if (s == null && !sprites.containsKey(id)) {
			SoftwareSprite soft = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, id);
			s = soft == null ? null : GlRenderer.enabled ? new GlSprite(soft) : soft;
			if (s != null) {
				sprites.put(id, s);
			}
		}
		return s;
	}

	static void fill(int x, int y, int w, int h, int colour) {
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y, w, h, colour);
		} else {
			SoftwareRaster.fillRect(x, y, w, h, colour);
		}
	}

	static void alpha(int x, int y, int w, int h, int colour, int opacity) {
		if (GlRenderer.enabled) {
			GlRaster.fillRectAlpha(x, y, w, h, colour, opacity);
		} else {
			SoftwareRaster.fillRectAlpha(x, y, w, h, colour, opacity);
		}
	}

	static void rect(int x, int y, int w, int h, int colour) {
		if (GlRenderer.enabled) {
			GlRaster.drawRect(x, y, w, h, colour);
		} else {
			SoftwareRaster.drawRect(x, y, w, h, colour);
		}
	}

	static void clip(int l, int t, int r, int b) {
		if (GlRenderer.enabled) {
			GlRaster.setClip(l, t, r, b);
		} else {
			SoftwareRaster.setClip(l, t, r, b);
		}
	}

	static int[] saveClip() {
		return new int[] {clipLeft(), clipTop(), clipRight(), clipBottom()};
	}

	static void restoreClip(int[] c) {
		clip(c[0], c[1], c[2], c[3]);
	}

	private static int clipLeft() {
		return GlRenderer.enabled ? GlRaster.clipLeft : SoftwareRaster.clipLeft;
	}

	private static int clipTop() {
		return GlRenderer.enabled ? GlRaster.clipTop : SoftwareRaster.clipTop;
	}

	private static int clipRight() {
		return GlRenderer.enabled ? GlRaster.clipRight : SoftwareRaster.clipRight;
	}

	private static int clipBottom() {
		return GlRenderer.enabled ? GlRaster.clipBottom : SoftwareRaster.clipBottom;
	}

	private AcademyFleet() {
	}
}
