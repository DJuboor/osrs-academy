package rt4;

/**
 * academy: a house room drawn from straight above for the House Viewer (AcademyHouseViewer), from what the world says stands in
 * it (the server's HouseViewer.views): "x,y,z,turn:locs", and the viewer's "#doors" (east 1, south 2, west 4, north 8).
 * The floor is the minimap's (each tile's underlay and overlay colour, an overlay's shape and turn) read from the
 * cache's map file for the chunk the room is copied from, turned as the house turns it; on it every rug, piece of
 * furniture and wall decoration is its own model drawn looking down, lit from above, each projected about its own
 * place so nothing leans (a near-orthographic view), what stands outlined so it reads at 5 px a tile. Walls are drawn as the
 * minimap draws them, lines on their tiles' edges (a wall's model from above is only its thin top), and the room's
 * doors red, as OSRS's viewer marks them. North is up, as in the game with the camera north.
 *
 * A view is made once per room's text and size and kept; null comes back until the map file and every model are here
 * (the client asks for them), and the viewer tries again on a later frame.
 */
final class AcademyRoomView {
	// the light: from above and the south-west, so tops are lit and sides shade (the scene's -50, -10, -50 lights
	// sides, and from above its tops come out dark)
	private static final int LIGHT_X = -30, LIGHT_Y = -100, LIGHT_Z = -50;
	// the minimap's wall white, a touch warmer; OSRS's viewer's door red; the furniture's outline
	private static final int WALL = 0xe8e0d0, DOOR = 0xc00000, OUTLINE = 0x1c140c, WALLS = 3;
	private static final java.util.Map<String, SoftwareSprite> views = new java.util.HashMap<>();
	private static final java.util.Map<String, SoftwareModel> models = new java.util.HashMap<>();
	private static final java.util.Map<String, int[]> floors = new java.util.HashMap<>();
	/** Views still to be drawn this frame: a house's thirty rooms come over a few frames, not in one hitch. */
	static int budget;

	/** The room spec drawn size x size px, turned [quarters] more clockwise; null until it can be. */
	static SoftwareSprite get(String spec, int size, int quarters) {
		String key = spec + "@" + size + "/" + (quarters & 3);
		SoftwareSprite s = views.get(key);
		if (s != null) {
			return s;
		}
		if ((quarters & 3) != 0) {
			SoftwareSprite base = get(spec, size, 0);
			if (base == null) {
				return null;
			}
			s = turn(base, quarters & 3);
		} else {
			if (budget <= 0) {
				return null;
			}
			budget--;
			s = draw(spec, size);
			if (s == null) {
				return null;
			}
		}
		if (views.size() > 400) {
			views.clear();
		}
		views.put(key, s);
		return s;
	}

	/** s turned [quarters] clockwise (its pixel at x, y comes from y, n - 1 - x, once per quarter). */
	static SoftwareSprite turn(SoftwareSprite s, int quarters) {
		int n = s.width;
		SoftwareSprite out = new SoftwareSprite(n, n);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				int sx = x, sy = y;
				for (int k = 0; k < quarters; k++) {
					int was = sx;
					sx = sy;
					sy = n - 1 - was;
				}
				out.pixels[y * n + x] = s.pixels[sy * n + sx];
			}
		}
		return out;
	}

	private static SoftwareSprite draw(String spec, int size) {
		int hash = spec.lastIndexOf('#');
		int doors = hash < 0 ? 0 : Integer.parseInt(spec.substring(hash + 1));
		String[] parts = (hash < 0 ? spec : spec.substring(0, hash)).split(":", -1);
		String[] at = parts[0].split(",");
		if (parts.length < 2 || at.length < 4) {
			return null;
		}
		int bx = Integer.parseInt(at[0]), by = Integer.parseInt(at[1]), bz = Integer.parseInt(at[2]), turn = Integer.parseInt(at[3]) & 3;
		int[] tiles = floor(bx, by, bz, turn);
		if (tiles == null) {
			return null;
		}
		String[] entries = parts[1].isEmpty() ? new String[0] : parts[1].split(" ");
		int n = entries.length;
		LocType[] types = new LocType[n];
		int[] x = new int[n], y = new int[n], shape = new int[n], rot = new int[n];
		int[] walloff = new int[64];
		java.util.Arrays.fill(walloff, -1);
		boolean ready = true;
		for (int i = 0; i < n; i++) {
			int dot = entries[i].indexOf('.');
			int p = Integer.parseInt(entries[i].substring(dot + 1));
			LocType type = LocTypeList.get(Integer.parseInt(entries[i].substring(0, dot)));
			if (type.multiLocs != null) {
				type = type.getMultiLoc();
			}
			if (type == null) {
				continue;
			}
			types[i] = type;
			x[i] = p >> 10;
			y[i] = p >> 7 & 7;
			shape[i] = p >> 2 & 31;
			rot[i] = p & 3;
			ready &= type.isReady(modelShape(shape[i]));
			if (shape[i] <= LocType.WALL_SQUARECORNER) {
				walloff[x[i] * 8 + y[i]] = type.walloff;
			}
		}
		if (!ready) {
			return null;
		}
		// rugs (and a garden's grass) on the floor as they are; what stands on them outlined
		SoftwareSprite s = new SoftwareSprite(size, size), things = new SoftwareSprite(size, size);
		paintFloor(s.pixels, size, tiles);
		int[] pixels = SoftwareRaster.pixels;
		int width = SoftwareRaster.width, height = SoftwareRaster.height;
		int[] clip = new int[4];
		SoftwareRaster.saveClip(clip);
		Rasteriser.jagged = false;
		try {
			for (int layer = 0; layer < 3; layer++) { // rugs, furniture, then what hangs on the walls
				SoftwareRaster.setSize(layer == 0 ? s.pixels : things.pixels, size, size);
				Rasteriser.prepare();
				for (int i = 0; i < n; i++) {
					if (types[i] != null && layer(shape[i]) == layer) {
						loc(types[i], x[i], y[i], shape[i], rot[i], walloff[x[i] * 8 + y[i]], size);
					}
				}
			}
		} finally {
			SoftwareRaster.setSize(pixels, width, height);
			SoftwareRaster.restoreClip(clip);
			Rasteriser.prepare();
			Rasteriser.jagged = true;
		}
		things.drawOutline(OUTLINE);
		for (int i = 0; i < s.pixels.length; i++) {
			if (things.pixels[i] != 0) {
				s.pixels[i] = things.pixels[i];
			}
		}
		// walls as the minimap draws them (a wall's model from above is only its thin top), then the room's doors
		int t = Math.max(1, size / 32);
		for (int i = 0; i < n; i++) {
			if (types[i] != null && layer(shape[i]) == WALLS) {
				wall(s.pixels, size, t, x[i], y[i], shape[i], rot[i]);
			}
		}
		for (int side = 0; side < 4; side++) {
			if ((doors >> side & 1) != 0) {
				door(s.pixels, size, t, side);
			}
		}
		return s;
	}

	/** A wall on tile x, y along its edge (or corner, or across it diagonally) as MiniMap draws it, t px thick. */
	private static void wall(int[] px, int size, int t, int x, int y, int shape, int rot) {
		int x0 = x * size / 8, x1 = (x + 1) * size / 8, y0 = size - (y + 1) * size / 8, y1 = size - y * size / 8;
		if (shape == LocType.WALL_STRAIGHT || shape == LocType.WALL_L) {
			edge(px, size, x0, x1, y0, y1, t, rot);
			if (shape == LocType.WALL_L) {
				edge(px, size, x0, x1, y0, y1, t, rot + 1 & 3);
			}
		} else if (shape == LocType.WALL_DIAGONALCORNER || shape == LocType.WALL_SQUARECORNER) {
			int cx = rot == 0 || rot == 3 ? x0 : x1 - t, cy = rot == 0 || rot == 1 ? y0 : y1 - t;
			fill(px, size, cx, cy, cx + t, cy + t, WALL);
		} else if (shape == LocType.WALL_DIAGONAL) {
			for (int k = 0; k < x1 - x0; k++) {
				int yy = rot == 0 || rot == 2 ? y1 - 1 - k * (y1 - y0) / (x1 - x0) : y0 + k * (y1 - y0) / (x1 - x0);
				fill(px, size, x0 + k, yy, x0 + k + 1, yy + 1, WALL);
			}
		}
	}

	/** Tile x0..x1, y0..y1's edge [rot] (0 west, 1 north, 2 east, 3 south), t px in. */
	private static void edge(int[] px, int size, int x0, int x1, int y0, int y1, int t, int rot) {
		switch (rot & 3) {
			case 0: fill(px, size, x0, y0, x0 + t, y1, WALL); break;
			case 1: fill(px, size, x0, y0, x1, y0 + t, WALL); break;
			case 2: fill(px, size, x1 - t, y0, x1, y1, WALL); break;
			default: fill(px, size, x0, y1 - t, x1, y1, WALL);
		}
	}

	/** The room's door on [side] (0 east, 1 south, 2 west, 3 north): the middle two tiles of that wall, in red. */
	private static void door(int[] px, int size, int t, int side) {
		int a = size * 3 / 8, b = size * 5 / 8, d = t + 1;
		switch (side) {
			case 0: fill(px, size, size - d, a, size, b, DOOR); break;
			case 1: fill(px, size, a, size - d, b, size, DOOR); break;
			case 2: fill(px, size, 0, a, d, b, DOOR); break;
			default: fill(px, size, a, 0, b, d, DOOR);
		}
	}

	private static void fill(int[] px, int size, int x0, int y0, int x1, int y1, int rgb) {
		for (int y = Math.max(0, y0); y < Math.min(size, y1); y++) {
			for (int x = Math.max(0, x0); x < Math.min(size, x1); x++) {
				px[y * size + x] = rgb;
			}
		}
	}

	/** The order a loc of [shape] is drawn in: rugs, furniture, wall decorations; walls ([WALLS]) as lines; -1 not at all (a roof). */
	private static int layer(int shape) {
		if (shape == LocType.GROUNDDECOR) {
			return 0;
		} else if (shape == LocType.CENTREPIECE_STRAIGHT || shape == LocType.CENTREPIECE_DIAGONAL) {
			return 1;
		} else if (shape <= LocType.WALL_SQUARECORNER || shape == LocType.WALL_DIAGONAL) {
			return WALLS;
		} else if (shape <= LocType.WALLDECOR_DIAGONAL_BOTH) {
			return 2;
		}
		return -1;
	}

	/** The shape whose model a loc of [shape] is drawn with (as SceneGraph.addLoc picks it). */
	private static int modelShape(int shape) {
		if (shape == LocType.CENTREPIECE_DIAGONAL) {
			return LocType.CENTREPIECE_STRAIGHT;
		}
		return shape >= LocType.WALLDECOR_STRAIGHT_XOFFSET && shape <= LocType.WALLDECOR_DIAGONAL_BOTH ? LocType.WALLDECOR_STRAIGHT_XOFFSET : shape;
	}

	/** One loc at tile x, y (its south-west), placed and turned as SceneGraph.addLoc places it, drawn from above. */
	private static void loc(LocType type, int x, int y, int shape, int rot, int walloff, int size) {
		int w = type.width, l = type.length;
		if ((rot & 1) == 1) {
			w = type.length;
			l = type.width;
		}
		int fx = (x << 7) + (w << 6), fy = (y << 7) + (l << 6);
		int opposite = (rot + 2 & 3) + 4;
		switch (shape) {
			case LocType.CENTREPIECE_DIAGONAL:
				model(type, rot + 4, LocType.CENTREPIECE_STRAIGHT, fx, fy, size);
				break;
			case LocType.WALL_L:
				model(type, rot + 4, shape, fx, fy, size);
				model(type, rot + 1 & 3, shape, fx, fy, size);
				break;
			case LocType.WALLDECOR_STRAIGHT_YOFFSET: {
				int off = walloff < 0 ? 16 : walloff;
				model(type, rot, 4, fx + off * SceneGraph.WALL_DECO_ROT_SIZE_X_DIR[rot], fy + off * SceneGraph.WALL_DECO_ROT_SIZE_Y_DIR[rot], size);
				break;
			}
			case LocType.WALLDECOR_DIAGONAL_XOFFSET:
			case LocType.WALLDECOR_DIAGONAL_BOTH: {
				int off = walloff < 0 ? 8 : walloff / 2;
				int ox = off * SceneGraph.WALL_OFFSET_X[rot], oy = off * SceneGraph.WALL_OFFSET_Y[rot];
				model(type, rot + 4, 4, fx + ox, fy + oy, size);
				if (shape == LocType.WALLDECOR_DIAGONAL_BOTH) {
					model(type, opposite, 4, fx - ox, fy - oy, size);
				}
				break;
			}
			case LocType.WALLDECOR_DIAGONAL_YOFFSET:
				model(type, opposite, 4, fx, fy, size);
				break;
			default:
				model(type, rot, shape, fx, fy, size);
		}
	}

	/**
	 * The model looking straight down from far enough above that its own height barely scales it, centred where it
	 * stands (fx, fy in 1/128 tiles from the room's south-west corner), 8 tiles across size px.
	 */
	private static void model(LocType type, int rotation, int shape, int fx, int fy, int size) {
		String key = type.id + "," + rotation + "," + shape;
		SoftwareModel m = models.get(key);
		if (m == null && !models.containsKey(key)) {
			m = type.litModel(rotation, shape, LIGHT_X, LIGHT_Y, LIGHT_Z);
			if (models.size() > 600) {
				models.clear();
			}
			models.put(key, m);
		}
		if (m == null) {
			return;
		}
		// 128 units a tile: size / 1024 px a unit at the floor, which the projection (512 / depth) gives at this depth
		int depth = 524288 / size;
		Rasteriser.setBounds(fx * size / 1024, size - fy * size / 1024);
		m.setCamera(0, 0, 512, 0, depth, 0, -1L);
	}

	// ---- the floor ----

	/** Paints the room's 8 x 8 tiles (packed by [floor]) as the minimap does: each overlay's shape over its underlay. */
	private static void paintFloor(int[] px, int size, int[] tiles) {
		for (int py = 0; py < size; py++) {
			int ty = 7 - py * 8 / size, row = py * 32 / size & 3;
			for (int qx = 0; qx < size; qx++) {
				int tx = qx * 8 / size, col = qx * 32 / size & 3;
				int t = tx * 8 + ty;
				int under = tiles[t], over = tiles[64 + t], shapeTurn = tiles[128 + t];
				int v = under;
				if (over != -1) {
					int[] mask = MiniMap.tileShapeMasks[shapeTurn >> 2];
					int[] turned = MiniMap.tileShapeRotations[shapeTurn & 3];
					if (mask[turned[row * 4 + col]] != 0) {
						v = over;
					}
				}
				px[py * size + qx] = v == -1 ? 0 : v == 0 ? 1 : v;
			}
		}
	}

	/**
	 * The chunk at tile bx, by on plane bz of the cache's map turned [turn] quarters clockwise, as the house's copy of it:
	 * each tile's underlay colour (-1: none) at x * 8 + y, its overlay colour (-1: none) at 64 + that, and its overlay's
	 * shape << 2 | turn at 128 + that. Null until the map file is here.
	 */
	private static int[] floor(int bx, int by, int bz, int turn) {
		String key = bx + "," + by + "," + bz + "," + turn;
		int[] tiles = floors.get(key);
		if (tiles != null) {
			return tiles;
		}
		Js5 maps = client.js5Archive5;
		int group = maps == null ? -1 : maps.getGroupId(JagString.of("m" + (bx >> 6) + "_" + (by >> 6)));
		byte[] file = group < 0 ? null : maps.fetchFile(group, 0);
		if (file == null) {
			return null;
		}
		tiles = new int[192];
		java.util.Arrays.fill(tiles, -1);
		int cx = bx & 63, cy = by & 63;
		Buffer b = new Buffer(file);
		for (int z = 0; z < 4; z++) {
			for (int x = 0; x < 64; x++) {
				for (int y = 0; y < 64; y++) {
					boolean mine = z == bz && x >= cx && x < cx + 8 && y >= cy && y < cy + 8;
					int t = mine ? SceneGraph.rotateX(turn, y & 7, x & 7) * 8 + SceneGraph.rotateY(turn, x & 7, y & 7) : -1;
					while (true) {
						int op = b.g1();
						if (op == 0) {
							break;
						} else if (op == 1) {
							b.g1();
							break;
						} else if (op <= 49) {
							int overlay = b.g1();
							if (t >= 0 && overlay > 0) {
								tiles[64 + t] = overlay(overlay - 1);
								tiles[128 + t] = ((op - 2) / 4 + 1) << 2 | (op - 2 + turn & 3);
							}
						} else if (op > 81 && t >= 0) {
							tiles[t] = underlay(op - 82);
						}
					}
				}
			}
		}
		floors.put(key, tiles);
		return tiles;
	}

	/** An underlay's colour on the minimap, unblended (the scene blends it with its neighbours'). */
	private static int underlay(int id) {
		FluType f = FluTypeList.get(id);
		int hsl = ColorUtils.packHsl(f.lightness, f.saturation, f.weightedHue * 256 / f.chroma);
		return Rasteriser.palette[ColorUtils.multiplyLightnessSafe(96, hsl)];
	}

	/** An overlay's colour on the minimap (its texture's average, else its colour), or -1 if it shows the underlay. */
	private static int overlay(int id) {
		FloType f = FloTypeList.get(id);
		int texture = f.texture;
		if (texture >= 0 && !Rasteriser.textureProvider.isTextureRepeating(texture)) {
			texture = -1;
		}
		if (f.secondaryColor >= 0) {
			return Rasteriser.palette[ColorUtils.multiplyLightnessGrayscale(f.secondaryColor, 96)];
		} else if (texture >= 0) {
			return Rasteriser.palette[ColorUtils.multiplyLightnessGrayscale(Rasteriser.textureProvider.getAverageColor(texture), 96)];
		} else if (f.baseColor == -1) {
			return -1;
		}
		return Rasteriser.palette[ColorUtils.multiplyLightnessGrayscale(f.baseColor, 96)];
	}

	private AcademyRoomView() {
	}
}
