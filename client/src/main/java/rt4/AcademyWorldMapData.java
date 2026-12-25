package rt4;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * academy: the floating world map's maps (AcademyWorldMap). The surface is the cache's own world map; the maps under it,
 * which 530's cache has no map files for, are put together from the cache's map squares by worldmap/areas.json, as OSRS's
 * world map lays them out: each has a name, sections copied from the world to where they show, labels, the links to other
 * maps and the ones within it. A map's own tiles ("display") are apart from the world's where a section is moved; both
 * have y north. Loaded a piece a frame, the last few kept.
 */
final class AcademyWorldMapData {
	static final String SURFACE = "main";
	private static final String RESOURCE = "/worldmap/areas.json";
	/** The squares decoded in one frame while a map loads, and the maps kept besides the surface. */
	private static final int SQUARES_A_FRAME = 2, MOST_MAPS = 4;
	/** The map's icon of a dungeon (MapList.sprites), and ours of a way to another map: OSRS's link icons, up and down. */
	static final int DUNGEON = 12, LINK_UP = 1535, LINK_DOWN = 1534;

	/** areas.json, as Gson reads it. */
	private static final class File {
		List<Place> areas = new ArrayList<>();
		Map<String, int[]> keys = new HashMap<>();
	}

	/** A map: its name, the zoom it opens at (37, 50, 75, 100, 200) and where. */
	static final class Place {
		String id, name;
		int zoom;
		int[] center;
		/** {plane, world x1, y1, x2, y2 (inclusive), display x, y of x1, y1}: each in one map square. */
		List<int[]> sections = new ArrayList<>();
		/** {text, display x, y, size 0-2, colour}. */
		List<Object[]> labels = new ArrayList<>();
		/** {display x, y, the other map's id, display x, y there}. */
		List<Object[]> links = new ArrayList<>();
		/** {display x, y, display x, y of the other end, 1: both ways}. */
		List<int[]> hops = new ArrayList<>();

		boolean surface() {
			return SURFACE.equals(id);
		}

		/** Where world tile [x], [y], [plane] shows on this map; null: it does not. */
		int[] toDisplay(int x, int y, int plane) {
			if (surface()) {
				// upstairs is over the surface's tile, as OSRS has it; a cellar's tiles are another map's
				return onSurface(x, y) ? new int[] {x, y} : null;
			}
			int[] other = null;
			for (int[] s : sections) {
				if (x >= s[1] && x <= s[3] && y >= s[2] && y <= s[4]) {
					int[] at = {x - s[1] + s[5], y - s[2] + s[6]};
					if (s[0] == plane) {
						return at;
					}
					other = at;
				}
			}
			return other;
		}

		/** The world tile {x, y, plane} at display [x], [y]; null: nothing there. */
		int[] toWorld(int x, int y) {
			if (surface()) {
				return onSurface(x, y) ? new int[] {x, y, 0} : null;
			}
			for (int[] s : sections) {
				int wx = x - s[5] + s[1], wy = y - s[6] + s[2];
				if (wx >= s[1] && wx <= s[3] && wy >= s[2] && wy <= s[4]) {
					return new int[] {wx, wy, s[0]};
				}
			}
			return null;
		}
	}

	/** One of the map's icons at its display tile: [function] in MapList.sprites, or -1 and [to] (the map it opens). */
	static final class Icon {
		final int x, y, function;
		/** The map this icon opens and where on it; null: none. */
		Object[] to;

		Icon(int x, int y, int function) {
			this.x = x;
			this.y = y;
			this.function = function;
		}
	}

	/** A map loaded: its tiles in the world map's arrays, its icons and labels. */
	static final class Loaded {
		final Place place;
		final AcademyFleetMap.Area area;
		final rt4.Map ground;
		final int[] overlayColors;
		final List<Icon> icons = new ArrayList<>();
		MapElementList labels = new MapElementList(0);

		Loaded(Place place, AcademyFleetMap.Area area, rt4.Map ground, int[] overlayColors) {
			this.place = place;
			this.area = area;
			this.ground = ground;
			this.overlayColors = overlayColors;
		}

		/** [draw] with this map in the world map's place. */
		void with(Runnable draw) {
			int[] colors = WorldMap.overlayColors;
			MapElementList labels = WorldMap.labels;
			try {
				WorldMap.overlayColors = overlayColors;
				WorldMap.labels = this.labels;
				AcademyFleetMap.drawWith(area, ground, draw);
			} finally {
				WorldMap.overlayColors = colors;
				WorldMap.labels = labels;
			}
		}
	}

	private static File file;
	private static final Map<String, Loaded> maps = new java.util.LinkedHashMap<String, Loaded>(8, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Loaded> e) {
			return size() > MOST_MAPS;
		}
	};
	private static Loaded surface;
	// the map being loaded: the surface by its files, one a frame; another by its squares
	private static Place loading;
	private static Loaded partial;
	private static int step;
	private static final Map<Integer, AcademyFleetMap.Square> squares = new HashMap<>();
	/** How far the map asked for last has loaded, of 100. */
	static int percent;

	private static File file() {
		if (file == null) {
			try (InputStreamReader in = new InputStreamReader(AcademyWorldMapData.class.getResourceAsStream(RESOURCE), StandardCharsets.UTF_8)) {
				file = new com.google.gson.Gson().fromJson(in, File.class);
			} catch (Exception e) {
				System.err.println("world map: areas.json not read: " + e);
				file = new File();
			}
		}
		return file;
	}

	/** Every map, the surface first, then by name. */
	static List<Place> places() {
		return file().areas;
	}

	static Place place(String id) {
		for (Place p : places()) {
			if (p.id.equals(id)) {
				return p;
			}
		}
		return null;
	}

	/** The surface map's tiles: 29 by 26 map squares, the cache's own. */
	private static boolean onSurface(int x, int y) {
		return x >= 2048 && x < 3904 && y >= 2496 && y < 4160;
	}

	/** The map world tile [x], [y], [plane] is on: the ones under the surface first, since some lie beside it; null: none. */
	static Place at(int x, int y, int plane) {
		Place other = null;
		for (Place p : places()) {
			for (int[] s : p.sections) {
				if (x >= s[1] && x <= s[3] && y >= s[2] && y <= s[4]) {
					if (s[0] == plane) {
						return p;
					}
					other = p;
				}
			}
		}
		return other != null ? other : onSurface(x, y) ? place(SURFACE) : null;
	}

	/** A map of its own for a tile on none: the 5 x 5 map squares about it, on its plane. */
	static Place around(int x, int y, int plane) {
		Place p = new Place();
		int sx = x >> 6, sy = y >> 6;
		p.id = "around " + plane + ":" + sx + "," + sy;
		p.name = "Local area";
		p.zoom = 100;
		p.center = new int[] {x, y};
		for (int dx = -2; dx <= 2; dx++) {
			for (int dy = -2; dy <= 2; dy++) {
				int bx = (sx + dx) * 64, by = (sy + dy) * 64;
				if (bx >= 0 && by >= 0) {
					p.sections.add(new int[] {plane, bx, by, bx + 63, by + 63, bx, by});
				}
			}
		}
		return p;
	}

	/** [place], loaded; null while it loads, a piece further each call. Client thread, once a frame. */
	static Loaded get(Place place) {
		Loaded done = place.surface() ? surface : maps.get(place.id);
		if (done != null) {
			percent = 100;
			return done;
		}
		if (loading != place) {
			loading = place;
			partial = null;
			step = 0;
			percent = 0;
			squares.clear();
		}
		try {
			done = place.surface() ? stepSurface(place) : stepSquares(place);
		} catch (RuntimeException e) {
			e.printStackTrace();
			partial = null;
			step = 0;
			return null;
		}
		if (done == null) {
			return null;
		}
		finish(done);
		if (place.surface()) {
			surface = done;
		} else {
			maps.put(place.id, done);
		}
		loading = null;
		partial = null;
		squares.clear();
		percent = 100;
		return done;
	}

	/** Every map let go: the window has been shut a while, or the game was left. */
	static void clear() {
		surface = null;
		maps.clear();
		loading = null;
		partial = null;
		squares.clear();
	}

	static boolean holding() {
		return surface != null || loading != null || !maps.isEmpty();
	}

	// ---- the surface: the cache's map files, as WorldMap.load reads them ----

	private static Loaded stepSurface(Place place) {
		if (MapList.archive == null) {
			return null;
		}
		if (WorldMap.currentMap != null) {
			WorldMap.clear(true); // the full-screen map, shut: it reads the same files into the same place, and again when it opens
		}
		rt4.Map map = MapList.get(JagString.of(SURFACE));
		if (map == null) {
			return null;
		}
		if (step == 0) {
			if (!MapList.archive.isGroupReady(map.group)) {
				percent = client.js5Archive23.getPercentageComplete(map.group) / 2;
				return null;
			}
			int originX = map.displayMinX >> 6 << 6, originY = map.displayMaxX >> 6 << 6;
			int length = (map.displayMinZ >> 6 << 6) + 64 - originY, width = (map.displayMaxZ >> 6 << 6) + 64 - originX;
			int[] colors = overlayColors();
			// past the map's squares OSRS has the sea; 530 a chequer of it
			rt4.Map sea = new rt4.Map(map.group, map.name, 0, 0, map.backgroundColor != -1 ? map.backgroundColor : colors[FloType.waterOverlayId + 1], true, 100);
			partial = new Loaded(place, new AcademyFleetMap.Area(originX, originY, width, length), sea, colors);
		}
		if (step < 4) {
			JagString[] files = {WorldMap.UNDERLAY, WorldMap.OVERLAY, WorldMap.OVERLAY2, WorldMap.LOC};
			Buffer data = new Buffer(MapList.archive.fetchFile(files[step], map.group));
			partial.with(() -> {
				if (step == 0) {
					WorldMap.readUnderlay(data);
				} else if (step == 1) {
					WorldMap.readOverlay(data);
				} else if (step == 2) {
					WorldMap.readOverlay2(data);
				} else {
					WorldMap.readLocs(data);
					WorldMap.mapElements.clear();
				}
			});
			step++;
			percent = 50 + step * 12;
			return null;
		}
		JagString labels = JagString.concatenate(new JagString[] {map.group, WorldMap.LABELS});
		if (MapList.archive.isGroupNameValid(labels)) {
			if (!MapList.archive.isGroupReady(labels)) {
				return null;
			}
			partial.labels = MapElementList.create(labels, MapList.archive);
		}
		return partial;
	}

	private static int[] overlayColors() {
		int[] was = WorldMap.overlayColors;
		try {
			WorldMap.overlayColors = new int[FloTypeList.capacity + 1];
			WorldMap.loadOverlayColors(SceneGraph.hueJitter >> 1, SceneGraph.lightnessJitter >> 2 << 10);
			return WorldMap.overlayColors;
		} finally {
			WorldMap.overlayColors = was;
		}
	}

	// ---- the other maps: the cache's map squares ----

	private static Loaded stepSquares(Place place) {
		int decoded = 0, wanted = 0, have = 0;
		for (int[] s : place.sections) {
			int id = s[1] >> 6 << 8 | s[2] >> 6;
			wanted++;
			if (squares.containsKey(id)) {
				have++;
				continue;
			}
			if (decoded >= SQUARES_A_FRAME) {
				continue;
			}
			int[] key = file().keys.get(Integer.toString(id));
			AcademyFleetMap.Square square = AcademyFleetMap.fetch(s[1] >> 6, s[2] >> 6, key == null ? new int[4] : key);
			if (square != AcademyFleetMap.PENDING) {
				squares.put(id, square);
				decoded++;
			}
		}
		percent = have * 95 / Math.max(1, wanted);
		if (have < wanted) {
			return null;
		}
		int[] r = bounds(place);
		AcademyFleetMap.Area area = AcademyFleetMap.build(r[0], r[1], r[2], r[3], pieces(place, r[0], r[1]), true, (x, y) -> squares.get(x << 8 | y));
		return new Loaded(place, area, AcademyFleetMap.BLACK, overlayColors());
	}

	/** The map squares [place] covers of its own tiles: {origin x, y, width, length}. */
	static int[] bounds(Place place) {
		int left = Integer.MAX_VALUE, bottom = Integer.MAX_VALUE, right = 0, top = 0;
		for (int[] s : place.sections) {
			left = Math.min(left, s[5]);
			bottom = Math.min(bottom, s[6]);
			right = Math.max(right, s[5] + s[3] - s[1]);
			top = Math.max(top, s[6] + s[4] - s[2]);
		}
		left = left >> 6 << 6;
		bottom = bottom >> 6 << 6;
		return new int[] {left, bottom, (right >> 6 << 6) + 64 - left, (top >> 6 << 6) + 64 - bottom};
	}

	static List<AcademyFleetMap.Piece> pieces(Place place, int originX, int originY) {
		List<AcademyFleetMap.Piece> out = new ArrayList<>();
		for (int[] s : place.sections) {
			out.add(new AcademyFleetMap.Piece(s[1] >> 6, s[2] >> 6, s[0], s[1] & 0x3F, s[2] & 0x3F, s[3] - s[1] + 1, s[4] - s[2] + 1, s[5] - originX, s[6] - originY, 0));
		}
		return out;
	}

	// ---- its icons and labels ----

	private static void finish(Loaded l) {
		AcademyFleetMap.Area a = l.area;
		for (int cx = 0; cx < a.functions.length; cx++) {
			for (int cy = 0; cy < a.functions[cx].length; cy++) {
				int[] c = a.functions[cx][cy];
				for (int i = 0; c != null && i < c.length; i++) {
					if (c[i] != 0) {
						int function = LocTypeList.get(c[i] - 1).mapfunction;
						if (function >= 0 && function < MapList.sprites.length) {
							l.icons.add(new Icon(a.originX + cx * 64 + (i & 0x3F), a.originY + a.length - 1 - cy * 64 - (i >> 6), function));
						}
					}
				}
			}
		}
		for (Object[] link : l.place.links) {
			link(l.icons, link);
		}
		List<Object[]> labels = l.place.labels;
		if (!labels.isEmpty()) {
			l.labels = new MapElementList(labels.size());
			for (int i = 0; i < labels.size(); i++) {
				Object[] b = labels.get(i);
				l.labels.names[i] = JagString.of((String) b[0]);
				l.labels.coordX[i] = (short) number(b[1]);
				l.labels.coordY[i] = (short) number(b[2]);
				l.labels.flags[i] = (byte) (number(b[3]) | 0x8);
				l.labels.colors[i] = number(b[4]);
			}
		}
	}

	/** How far from a way down its dungeon icon may stand (its ladder is beside the icon's loc). */
	private static final int NEAR = 12;

	/** The map's dungeon icon by [link] opens its map; where there is none, OSRS's link icon is put there. */
	static void link(List<Icon> icons, Object[] link) {
		int x = number(link[0]), y = number(link[1]);
		Icon best = null;
		int most = NEAR + 1;
		for (Icon i : icons) {
			int d = Math.max(Math.abs(i.x - x), Math.abs(i.y - y));
			if (i.function == -1 && i.to != null && i.to[0].equals(link[2]) && d <= 3) {
				return; // a second ladder beside it to the same map
			}
			if (i.function == DUNGEON && i.to == null && d < most) {
				best = i;
				most = d;
			}
		}
		if (best == null) {
			best = new Icon(x, y, -1);
			icons.add(best);
		}
		best.to = new Object[] {link[2], number(link[3]), number(link[4])};
	}

	static int number(Object o) {
		return ((Number) o).intValue();
	}

	private AcademyWorldMapData() {
	}
}
