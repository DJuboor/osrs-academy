package rt4;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * academy: a Fleet view tile's surroundings off the surface map (a dungeon, a floor upstairs, an instance), read from the
 * cache's own map squares (m<x>_<y>, l<x>_<y> with the world's keys) and laid out in the world map's arrays as its files
 * hold them, so the world map's own renderer draws them at the minimap's scale beside the surface's tiles. The terrain is
 * read as SceneGraph.readTile reads it, its underlays blended by WorldMap.readUnderlay; the locs as the minimap draws them
 * (MiniMap.renderMap, renderMapTileFeatures): walls and diagonals as lines, red where the loc is interactable, a loc's
 * mapscene sprite in their place, a ground decoration's map function as its icon; a tile the minimap leaves out (render
 * flags 0x18) left out, and the plane above's tile drawn over one where that tile says so (0x8). An instance's chunks are
 * copied from their source squares, rotated as LoginManager.readDynamicTerrain and readDynamicLocs rotate them.
 */
final class AcademyFleetMap {
	/** A plain area: the 5 x 5 map squares about the character's own. */
	static final int SQUARES = 5;
	/** An instance's area: the build area's 13 chunks a side (104 tiles), in two map squares a side. */
	static final int CHUNKS = 13;
	/** Loc shapes: the walls' last, the diagonal wall, the ground decoration. */
	private static final int LAST_WALL = 3, DIAGONAL = 9, GROUND_DECOR = 22;

	/** The keys of the squares the feed named (region id -> its four; all 0: unencrypted), for their locs: a square
	 *  without one is drawn without its locs. */
	static final Map<Integer, int[]> keys = new ConcurrentHashMap<>();

	/** One map square as the cache holds it: each plane's tiles (x * 64 + y) and its locs. */
	static final class Square {
		final byte[][] under = new byte[4][4096], over = new byte[4][4096], shape = new byte[4][4096], flags = new byte[4][4096];
		/** {id, plane, x, y, shape, rotation}. */
		final List<int[]> locs = new ArrayList<>();
	}

	/** Where the squares come from: the cache, or a test's. Null: none there; [PENDING]: not loaded yet. */
	interface Squares {
		Square get(int squareX, int squareY);
	}

	static final Square PENDING = new Square();

	/**
	 * Part of an area copied from a square: its plane [plane] tiles [srcX], [srcY] on, [width] by [length], to the area's
	 * tiles [dstX], [dstY] on, turned [rotation] quarters (an instance's chunk; a plain square's is 64 a side, unturned).
	 */
	static final class Piece {
		final int squareX, squareY, plane, srcX, srcY, width, length, dstX, dstY, rotation;

		Piece(int squareX, int squareY, int plane, int srcX, int srcY, int size, int dstX, int dstY, int rotation) {
			this(squareX, squareY, plane, srcX, srcY, size, size, dstX, dstY, rotation);
		}

		Piece(int squareX, int squareY, int plane, int srcX, int srcY, int width, int length, int dstX, int dstY, int rotation) {
			this.squareX = squareX;
			this.squareY = squareY;
			this.plane = plane;
			this.srcX = srcX;
			this.srcY = srcY;
			this.width = width;
			this.length = length;
			this.dstX = dstX;
			this.dstY = dstY;
			this.rotation = rotation;
		}
	}

	/** An area in the world map's arrays: its [width] by [length] tiles from [originX], [originY] (y north). */
	static final class Area {
		final int originX, originY, width, length;
		final int[][][] blended, functions, scenery;
		final byte[][][] overlayIds, overlayShapes, walls, secondaryIds, secondaryShapes;

		Area(int originX, int originY, int size) {
			this(originX, originY, size, size);
		}

		Area(int originX, int originY, int width, int length) {
			this.originX = originX;
			this.originY = originY;
			this.width = width;
			this.length = length;
			int w = width / 64, l = length / 64;
			blended = new int[w][l][];
			functions = new int[w][l][];
			scenery = new int[w][l][];
			overlayIds = new byte[w][l][];
			overlayShapes = new byte[w][l][];
			walls = new byte[w][l][];
			secondaryIds = new byte[w][l][];
			secondaryShapes = new byte[w][l][];
		}

		/** The world map's x of world tile [x]. */
		int mapX(int x) {
			return x - originX;
		}

		/** The world map's y (down) of world tile [y]. */
		int mapY(int y) {
			return originY + length - y - 1;
		}
	}

	// ---- the cache ----

	private static final int MOST_SQUARES = 64, MOST_AREAS = 16;
	private static final Map<Integer, Square> squares = new LinkedHashMap<Integer, Square>(16, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, Square> e) {
			return size() > MOST_SQUARES;
		}
	};
	private static final Map<String, Area> areas = new LinkedHashMap<String, Area>(16, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Area> e) {
			return size() > MOST_AREAS;
		}
	};
	/** A square the cache does not hold, said once. */
	private static final java.util.Set<Integer> missingSaid = new java.util.HashSet<>();
	private static final Square NONE = new Square();

	/** The cache's squares, decoded once each. Client thread. */
	static final Squares CACHE = (x, y) -> {
		int id = x << 8 | y;
		Square s = squares.get(id);
		if (s != null) {
			return s == NONE ? null : s;
		}
		Js5 js5 = client.js5Archive5;
		if (js5 == null || js5.capacity() < 0) {
			return PENDING;
		}
		int terrain = js5.getGroupId(JagString.of("m" + x + "_" + y));
		if (terrain == -1) {
			squares.put(id, NONE);
			if (missingSaid.add(id)) {
				System.out.println("Fleet view: the cache has no map square m" + x + "_" + y);
			}
			return null;
		}
		// the locs only with the world's key, as the game's own scene reads them: a guessed one unpacks to garbage
		s = fetch(js5, terrain, x, y, keys.get(id));
		if (s != PENDING) {
			squares.put(id, s);
		}
		return s;
	};

	/** Square [x], [y] from the cache, its terrain group [terrain], its locs with [key] (null: left out). */
	private static Square fetch(Js5 js5, int terrain, int x, int y, int[] key) {
		byte[] t = js5.fetchFile(terrain, 0);
		int locGroup = js5.getGroupId(JagString.of("l" + x + "_" + y));
		byte[] l = locGroup == -1 || key == null ? null : js5.fetchFile(locGroup, key, 0);
		if (t == null || locGroup != -1 && key != null && l == null) {
			return PENDING;
		}
		return decode(t, l);
	}

	/** The same outside the Fleet view, with the caller's key (all 0: unencrypted): the caller keeps it. Null: no such square. */
	static Square fetch(int x, int y, int[] key) {
		Js5 js5 = client.js5Archive5;
		if (js5 == null || js5.capacity() < 0) {
			return PENDING;
		}
		int terrain = js5.getGroupId(JagString.of("m" + x + "_" + y));
		return terrain == -1 ? null : fetch(js5, terrain, x, y, key);
	}

	/** A character's area, built once its squares are loaded: null while they load. Client thread. */
	static Area area(AcademyFleet.Near n) {
		String key = key(n);
		Area a = areas.get(key);
		if (a == null) {
			a = n.instance != null ? instance(n.z, n.instance.x, n.instance.y, n.instance.chunks, CACHE) : plain(n.x, n.y, n.z, CACHE);
			if (a != null) {
				areas.put(key, a);
			}
		}
		return a;
	}

	/** The area's name: its plane and square, or its instance's chunks (named once a feed). */
	private static String key(AcademyFleet.Near n) {
		if (n.instance == null) {
			return n.z + ":" + (n.x >> 6) + "," + (n.y >> 6);
		}
		if (n.instance.key == null) {
			n.instance.key = n.z + ":" + n.instance.x + "," + n.instance.y + ":" + java.util.Arrays.toString(n.instance.chunks);
		}
		return n.instance.key;
	}

	// ---- reading a square ----

	/** A square's terrain file ([terrain], as SceneGraph.readTile reads it) and locs ([locs], as SceneGraph.readLocs; null: none). */
	static Square decode(byte[] terrain, byte[] locs) {
		Square s = new Square();
		Buffer b = new Buffer(terrain);
		for (int plane = 0; plane < 4; plane++) {
			for (int x = 0; x < 64; x++) {
				for (int y = 0; y < 64; y++) {
					int i = x << 6 | y;
					while (true) {
						int op = b.g1();
						if (op == 0) {
							break;
						}
						if (op == 1) {
							b.g1();
							break;
						}
						if (op <= 49) {
							s.over[plane][i] = b.g1b();
							s.shape[plane][i] = (byte) ((op - 2) / 4 << 2 | op - 2 & 0x3);
						} else if (op > 81) {
							s.under[plane][i] = (byte) (op - 81);
						} else {
							s.flags[plane][i] = (byte) (op - 49);
						}
					}
				}
			}
		}
		if (locs == null) {
			return s;
		}
		Buffer l = new Buffer(locs);
		int id = -1;
		while (l.offset < locs.length) {
			int step = l.gVarSmart();
			if (step == 0) {
				break;
			}
			id += step;
			int position = 0;
			while (true) {
				int offset = l.gsmarts();
				if (offset == 0) {
					break;
				}
				position += offset - 1;
				int attributes = l.g1();
				s.locs.add(new int[] {id, position >> 12, position >> 6 & 0x3F, position & 0x3F, attributes >> 2, attributes & 0x3});
			}
		}
		return s;
	}

	// ---- building an area ----

	/** The 5 x 5 squares about world tile [x], [y] on [plane]; null while one loads. */
	static Area plain(int x, int y, int plane, Squares from) {
		int sx = (x >> 6) - SQUARES / 2, sy = (y >> 6) - SQUARES / 2;
		List<Piece> pieces = new ArrayList<>();
		for (int dx = 0; dx < SQUARES; dx++) {
			for (int dy = 0; dy < SQUARES; dy++) {
				pieces.add(new Piece(sx + dx, sy + dy, plane, 0, 0, 64, dx * 64, dy * 64, 0));
			}
		}
		return build(sx * 64, sy * 64, 64 * SQUARES, 64 * SQUARES, pieces, plane < 3, from);
	}

	/**
	 * An instance's build area: [chunks] (13 x 13, chunks[cx * 13 + cy], as the feed gives them) from chunk [chunkX],
	 * [chunkY]; null while a square loads.
	 */
	static Area instance(int plane, int chunkX, int chunkY, int[] chunks, Squares from) {
		List<Piece> pieces = new ArrayList<>();
		for (int i = 0; i < chunks.length && i < CHUNKS * CHUNKS; i++) {
			int c = chunks[i];
			if (c == -1) {
				continue;
			}
			int srcX = c >> 14 & 0x3FF, srcY = c >> 3 & 0x7FF;
			pieces.add(new Piece(srcX >> 3, srcY >> 3, c >> 24 & 0x3, (srcX & 0x7) * 8, (srcY & 0x7) * 8, 8, i / CHUNKS * 8, i % CHUNKS * 8, c >> 1 & 0x3));
		}
		// the plane above each chunk is another chunk's, which the feed does not give: only the character's plane is drawn
		return build(chunkX * 8, chunkY * 8, 128, 128, pieces, false, from);
	}

	/** The area's tiles as the minimap takes them (MiniMap.renderMap) from [pieces], the plane above too if [above]; null while a square loads. */
	static Area build(int originX, int originY, int width, int length, List<Piece> pieces, boolean above, Squares from) {
		Square[] src = new Square[pieces.size()];
		for (int i = 0; i < src.length; i++) {
			Piece p = pieces.get(i);
			src[i] = from.get(p.squareX, p.squareY);
			if (src[i] == PENDING) {
				return null;
			}
		}
		byte[][] under = new byte[width][length], over = new byte[width][length], shape = new byte[width][length];
		boolean[][] drawn = new boolean[width][length], fromAbove = new boolean[width][length];
		for (int i = 0; i < src.length; i++) {
			Square s = src[i];
			Piece p = pieces.get(i);
			if (s == null) {
				continue;
			}
			for (int x = p.srcX; x < p.srcX + p.width; x++) {
				for (int y = p.srcY; y < p.srcY + p.length; y++) {
					int t = x << 6 | y;
					int dx = p.dstX + (p.rotation == 0 ? x - p.srcX : SceneGraph.rotateX(p.rotation, y & 0x7, x & 0x7));
					int dy = p.dstY + (p.rotation == 0 ? y - p.srcY : SceneGraph.rotateY(p.rotation, x & 0x7, y & 0x7));
					int plane = p.plane;
					if (above && plane < 3 && (s.flags[plane + 1][t] & 0x8) != 0) {
						plane++; // drawn over the tile below (MiniMap.renderMap's plane + 1)
						fromAbove[dx][dy] = true;
					} else if ((s.flags[plane][t] & 0x18) != 0) {
						continue;
					}
					drawn[dx][dy] = true;
					under[dx][dy] = s.under[plane][t];
					over[dx][dy] = s.over[plane][t];
					int sh = s.shape[plane][t];
					shape[dx][dy] = (byte) (sh & 0xFC | (sh & 0x3) + p.rotation & 0x3);
				}
			}
		}
		Area a = new Area(originX, originY, width, length);
		blend(a, under);
		for (int x = 0; x < width; x++) {
			for (int y = 0; y < length; y++) {
				if (over[x][y] != 0) {
					set(a.overlayIds, a, x, y, over[x][y]);
					set(a.overlayShapes, a, x, y, shape[x][y]);
				}
			}
		}
		for (int i = 0; i < src.length; i++) {
			if (src[i] != null) {
				locs(a, src[i], pieces.get(i), drawn, fromAbove);
			}
		}
		return a;
	}

	/** The piece's locs on its plane (the plane above's on a tile drawn from it), as the minimap draws them. */
	private static void locs(Area a, Square s, Piece p, boolean[][] drawn, boolean[][] fromAbove) {
		for (int[] loc : s.locs) {
			int x = loc[2], y = loc[3];
			if (x < p.srcX || x >= p.srcX + p.width || y < p.srcY || y >= p.srcY + p.length || loc[4] > LAST_WALL && loc[4] < DIAGONAL) {
				continue; // wall decorations: nothing on the minimap
			}
			LocType type = LocTypeList.get(loc[0]);
			int rotation = loc[5];
			int dx = p.dstX + (p.rotation == 0 ? x - p.srcX : LoginManager.rotateLocX(y & 0x7, p.rotation, rotation, type.length, type.width, x & 0x7));
			int dy = p.dstY + (p.rotation == 0 ? y - p.srcY : LoginManager.rotateLocY(type.width, p.rotation, type.length, x & 0x7, rotation, y & 0x7));
			if (dx < 0 || dy < 0 || dx >= a.width || dy >= a.length || !drawn[dx][dy] || loc[1] != p.plane + (fromAbove[dx][dy] ? 1 : 0)) {
				continue;
			}
			loc(a, type, loc[4], rotation + p.rotation & 0x3, dx, dy);
		}
	}

	/** One loc at the area's tile [x], [y] (its south-west), as MiniMap.renderMapTileFeatures draws it. */
	static void loc(Area a, LocType type, int shape, int rotation, int x, int y) {
		if (type.mapscene != -1 && (shape <= LAST_WALL || shape >= DIAGONAL)) {
			int angle = type.mapSceneRotated ? rotation + type.mapSceneAngleOffset & 0x3 : 0;
			set(a.scenery, a, x, y, type.mapscene + 1 | angle << 14 | type.width << 16 | type.length << 20);
		} else if (shape == 0 || shape == 2 || shape == 3 || shape == DIAGONAL) {
			int wall = wall(shape, rotation, type.interactable != 0);
			if (wall != 0) {
				set(a.walls, a, x, y, (byte) wall);
			}
		}
		if (shape == GROUND_DECOR) {
			LocType f = function(type);
			if (f != null && (MapList.sprites == null || f.mapfunction < MapList.sprites.length)) {
				set(a.functions, a, x, y, f.id + 1);
			}
		}
	}

	/** The loc with the map function [type] shows (one of its multilocs' first, as MiniMap.renderMap takes it); null: none. */
	private static LocType function(LocType type) {
		if (type.multiLocs != null) {
			for (int m : type.multiLocs) {
				if (m != -1) {
					LocType t = LocTypeList.get(m);
					if (t.mapfunction >= 0) {
						return t;
					}
				}
			}
		}
		return type.mapfunction >= 0 ? type : null;
	}

	/**
	 * The world map's wall code (WorldMap.renderMapTiles) for a wall of [shape] (0 straight, 2 corner, 3 pillar, 9
	 * diagonal) turned [rotation], the lines the minimap draws for it: 1-4 a side (west, north, east, south), 9-12 two,
	 * 17-20 a corner's pixel, 25-26 a diagonal; four on (red) for one that is interactable, but a diagonal, which the
	 * world map has no red one of. 0: none.
	 */
	static int wall(int shape, int rotation, boolean interactable) {
		int code;
		if (shape == 0) {
			code = 1 + rotation;
		} else if (shape == 2) {
			code = 9 + rotation;
		} else if (shape == 3) {
			code = 17 + rotation;
		} else if (shape == DIAGONAL) {
			code = (rotation & 0x1) == 0 ? 25 : 26;
		} else {
			return 0;
		}
		return interactable && code < 25 ? code + 4 : code;
	}

	/** The area's underlays blended as the world map blends its own (WorldMap.readUnderlay, on its file's layout). */
	private static void blend(Area a, byte[][] under) {
		int across = a.width / 64, down = a.length / 64;
		Buffer file = new Buffer(across * down * (3 + 4096));
		for (int cx = 0; cx < across; cx++) {
			for (int cy = 0; cy < down; cy++) {
				file.p1(0);
				file.p1(cx);
				file.p1(cy);
				for (int x = 0; x < 64; x++) {
					for (int y = 0; y < 64; y++) {
						file.p1(under[cx * 64 + x][cy * 64 + y]);
					}
				}
			}
		}
		file.offset = 0;
		int ox = WorldMap.originX, oy = WorldMap.originY, w = WorldMap.width, l = WorldMap.length;
		int[][][] blended = WorldMap.blendedUnderlayColors;
		try {
			WorldMap.originX = 0;
			WorldMap.originY = 0;
			WorldMap.width = a.width;
			WorldMap.length = a.length;
			WorldMap.blendedUnderlayColors = a.blended;
			WorldMap.readUnderlay(file);
		} finally {
			WorldMap.originX = ox;
			WorldMap.originY = oy;
			WorldMap.width = w;
			WorldMap.length = l;
			WorldMap.blendedUnderlayColors = blended;
		}
	}

	/** The world map's chunk and index of the area's tile [x], [y] (y north), as its files place one. */
	private static void set(byte[][][] arrays, Area a, int x, int y, byte value) {
		int cy = (a.length - 1 - y) >> 6;
		byte[] c = arrays[x >> 6][cy];
		if (c == null) {
			c = arrays[x >> 6][cy] = new byte[4096];
		}
		c[(63 - (y & 0x3F)) << 6 | x & 0x3F] = value;
	}

	private static void set(int[][][] arrays, Area a, int x, int y, int value) {
		int cy = (a.length - 1 - y) >> 6;
		int[] c = arrays[x >> 6][cy];
		if (c == null) {
			c = arrays[x >> 6][cy] = new int[4096];
		}
		c[(63 - (y & 0x3F)) << 6 | x & 0x3F] = value;
	}

	// ---- drawing ----

	/** The area's own black ground past its squares, as the minimap's. */
	static final rt4.Map BLACK = new rt4.Map(JagString.of("fleet"), JagString.of("fleet"), 0, 0, 0, false, 100);

	/** [draw] (the world map's renderer) run on area [a] in the world map's place; the world map's own after. */
	static void drawWith(Area a, Runnable draw) {
		drawWith(a, BLACK, draw);
	}

	/** The same over [ground]'s background (the surface's: the sea's). */
	static void drawWith(Area a, rt4.Map ground, Runnable draw) {
		int ox = WorldMap.originX, oy = WorldMap.originY, w = WorldMap.width, l = WorldMap.length;
		rt4.Map map = WorldMap.currentMap;
		int[][][] blended = WorldMap.blendedUnderlayColors, functions = WorldMap.underlayColors, scenery = WorldMap.scenery;
		byte[][][] ids = WorldMap.overlayIds, shapes = WorldMap.overlayShapes, walls = WorldMap.wallData, ids2 = WorldMap.secondaryOverlayIds, shapes2 = WorldMap.secondaryOverlayShapes;
		try {
			WorldMap.originX = a.originX;
			WorldMap.originY = a.originY;
			WorldMap.width = a.width;
			WorldMap.length = a.length;
			WorldMap.currentMap = ground;
			WorldMap.blendedUnderlayColors = a.blended;
			WorldMap.underlayColors = a.functions;
			WorldMap.scenery = a.scenery;
			WorldMap.overlayIds = a.overlayIds;
			WorldMap.overlayShapes = a.overlayShapes;
			WorldMap.wallData = a.walls;
			WorldMap.secondaryOverlayIds = a.secondaryIds;
			WorldMap.secondaryOverlayShapes = a.secondaryShapes;
			draw.run();
		} finally {
			WorldMap.originX = ox;
			WorldMap.originY = oy;
			WorldMap.width = w;
			WorldMap.length = l;
			WorldMap.currentMap = map;
			WorldMap.blendedUnderlayColors = blended;
			WorldMap.underlayColors = functions;
			WorldMap.scenery = scenery;
			WorldMap.overlayIds = ids;
			WorldMap.overlayShapes = shapes;
			WorldMap.wallData = walls;
			WorldMap.secondaryOverlayIds = ids2;
			WorldMap.secondaryOverlayShapes = shapes2;
		}
	}

	private AcademyFleetMap() {
	}
}
