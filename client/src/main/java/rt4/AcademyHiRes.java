package rt4;

/**
 * academy: Stretched Mode's sharp 3D world. Stretched, the game is laid out for a smaller size than the window and
 * every frame is enlarged to fill it, so the 3D world is drawn at the small size and enlarged with the interface: soft
 * on a large screen. With this on, the standard (software) renderer draws the 3D world straight at the screen's own
 * resolution, into a picture the window's size, while the interface is still laid out and drawn at the game's size
 * and enlarged sharp (AcademySharpStretch).
 *
 * How: in the scene's draw (ScriptRunner.renderGameScene, software) [begin] points the rasteriser at the big picture,
 * at the viewport's place there, and widens the projection by the same factor ([focal], the distance from the eye to
 * the screen in pixels: 512 in the game's own size; SoftwareModel, SceneGraph and Rasteriser's textures read it where
 * they had 512). [end] points it back at the game's frame and puts a reduced copy of the big picture into the
 * viewport, so whatever the game draws over the world afterwards (names, hitsplats, the see-through chat box, the
 * interface) blends with it as before; the copy is remembered. When the frame is shown, a screen pixel whose game
 * pixels are still that copy (nothing drawn over them) is the big picture's own pixel; any other is the enlarged game
 * frame. Mouse picking works in the big picture's pixels; the walk point, RuneLite's hover tile, hulls and outlines
 * are moved between the two sizes here.
 *
 * Only while stretched in a window, in software, with the option on and Increased performance mode off; otherwise
 * nothing here does anything and [focal] stays 512.
 */
public final class AcademyHiRes {
	/** The projection's distance from the eye to the screen, in pixels: 512 at the game's size, larger in the big picture. */
	public static int focal = 512;

	/** The big picture (the window's size) and its size. */
	static int[] hi;
	static int hiW, hiH;
	/** The viewport in the big picture's pixels: [hl, hr) x [ht, hb). */
	static int hl, ht, hr, hb;
	/** The reduced copy put into the game's frame, laid out as the frame (rows [downW] long); -1 outside the viewport. */
	static int[] down;
	static int downW, downH;
	/** When the last big picture was finished (System.nanoTime), 0 for never. */
	static long drawnAt;

	private static boolean drawing;
	private static double scale;
	private static int[] gamePixels;
	private static int gameW, gameH;
	private static int left, top, width, height;
	private static int walkX, walkY, hoverX, hoverY;
	private static boolean walkMoved, hoverMoved;
	/** Per game column and row of the viewport: the big picture's column and row it takes its colour from. */
	private static int[] sampleX = new int[0], sampleY = new int[0];

	private AcademyHiRes() {
	}

	/** Whether the 3D world is drawn at the screen's resolution now. */
	static boolean on() {
		return AcademyStretch.hiRes() && !GlRenderer.enabled;
	}

	/** Whether the big picture can stand in for the viewport's untouched pixels when the frame is shown. */
	static boolean live() {
		return on() && hi != null && down != null && drawnAt != 0 && System.nanoTime() - drawnAt < 250_000_000L && client.gameState == 30;
	}

	/** A coordinate in the big picture's pixels (relative to its viewport) back in the game's, while it is drawn; else as it is. */
	public static int down(int v) {
		return focal == 512 || v == -5000 ? v : Math.floorDiv(v * 512, focal);
	}

	/** A per-pixel texture step for the widened projection (Rasteriser's textured triangles). */
	public static int step(int v) {
		return (int) ((long) v * 512 / focal);
	}

	/**
	 * The scene's draw is about to start, the rasteriser on the game's viewport [left, top, width, height]
	 * (ScriptRunner.renderGameScene, software, after Rasteriser.prepare): from here it draws into the big picture.
	 */
	public static void begin(int left, int top, int width, int height) {
		if (drawing || !on() || SoftwareRaster.pixels == null || SoftwareRaster.width < GameShell.canvasWidth || SoftwareRaster.height < GameShell.canvasHeight || width <= 0 || height <= 0) {
			return;
		}
		double s = AcademyStretch.scale;
		int sw = AcademyStretch.shownW(GameShell.canvasWidth), sh = AcademyStretch.shownH(GameShell.canvasHeight);
		if (sw <= GameShell.canvasWidth || sh <= GameShell.canvasHeight) {
			return;
		}
		if (hi == null || hiW != sw || hiH != sh) {
			hi = new int[sw * sh];
			hiW = sw;
			hiH = sh;
		}
		AcademyHiRes.scale = s;
		AcademyHiRes.left = left;
		AcademyHiRes.top = top;
		AcademyHiRes.width = width;
		AcademyHiRes.height = height;
		gamePixels = SoftwareRaster.pixels;
		gameW = SoftwareRaster.width;
		gameH = SoftwareRaster.height;
		hl = Math.max(0, (int) Math.round(left * s));
		ht = Math.max(0, (int) Math.round(top * s));
		hr = Math.min(sw, (int) Math.round((left + width) * s));
		hb = Math.min(sh, (int) Math.round((top + height) * s));
		SoftwareRaster.setSize(hi, sw, sh);
		SoftwareRaster.setClip(hl, ht, hr, hb);
		rows(ht, hb, (y0, y1) -> { // the big picture cleared by rows on all cores
			for (int y = y0; y < y1; y++) {
				java.util.Arrays.fill(hi, y * hiW + hl, y * hiW + hr, 0);
			}
		});
		focal = (int) Math.round(512 * s);
		Rasteriser.prepare();
		// the walk click's and RuneLite's hover points are offsets from the viewport's middle, in the game's pixels
		walkMoved = MiniMenu.walkPending;
		if (walkMoved) {
			walkX = MiniMenu.walkDestTileX;
			walkY = MiniMenu.walkDestTileY;
			MiniMenu.walkDestTileX = up(walkX);
			MiniMenu.walkDestTileY = up(walkY);
		}
		hoverMoved = AcademyRuneLite.hoverPending;
		if (hoverMoved) {
			hoverX = AcademyRuneLite.hoverX;
			hoverY = AcademyRuneLite.hoverY;
			AcademyRuneLite.hoverX = up(hoverX);
			AcademyRuneLite.hoverY = up(hoverY);
		}
		drawing = true;
	}

	/** Whether [begin] has just cleared the picture the scene is drawn into (ScriptRunner.renderGameScene skips its own clear). */
	public static boolean cleared() {
		return drawing;
	}

	private static int up(int v) {
		return (int) Math.round(v * scale);
	}

	/**
	 * The scene's 3D world is drawn (after SceneGraph.setPlainTile): the rasteriser goes back to the game's frame and
	 * viewport, which gets the big picture reduced.
	 */
	public static void end() {
		if (!drawing) {
			return;
		}
		drawing = false;
		focal = 512;
		if (walkMoved) {
			MiniMenu.walkDestTileX = walkX;
			MiniMenu.walkDestTileY = walkY;
		}
		if (hoverMoved) {
			AcademyRuneLite.hoverX = hoverX;
			AcademyRuneLite.hoverY = hoverY;
		}
		SoftwareRaster.setSize(gamePixels, gameW, gameH);
		SoftwareRaster.setClip(left, top, left + width, top + height);
		Rasteriser.prepare();
		reduce();
		drawnAt = System.nanoTime();
	}

	/** The big picture's viewport, reduced into the game's viewport (one sample per game pixel), and remembered. */
	static void reduce() {
		int x0 = Math.max(0, left), y0 = Math.max(0, top);
		int x1 = Math.min(gameW, left + width), y1 = Math.min(gameH, top + height);
		if (down == null || downW != gameW || downH != gameH || down.length < gameW * gameH) {
			down = new int[gameW * gameH];
			downW = gameW;
			downH = gameH;
		}
		if (sampleX.length < gameW) {
			sampleX = new int[gameW];
		}
		if (sampleY.length < gameH) {
			sampleY = new int[gameH];
		}
		for (int x = x0; x < x1; x++) {
			sampleX[x] = Math.max(hl, Math.min(hr - 1, (int) ((x + 0.5) * scale)));
		}
		for (int y = y0; y < y1; y++) {
			sampleY[y] = Math.max(ht, Math.min(hb - 1, (int) ((y + 0.5) * scale)));
		}
		// only the viewport is the world's: -1 everywhere else. The viewport is written whole below,
		// so the rest is filled again only when the viewport is another one than last time
		boolean drawn = hr > hl && hb > ht;
		if (!drawn || down != edged || x0 != edgeX0 || y0 != edgeY0 || x1 != edgeX1 || y1 != edgeY1) {
			java.util.Arrays.fill(down, -1);
			edged = drawn ? down : null;
			edgeX0 = x0;
			edgeY0 = y0;
			edgeX1 = x1;
			edgeY1 = y1;
		}
		if (!drawn) {
			return;
		}
		int[] hi = AcademyHiRes.hi, down = AcademyHiRes.down, game = gamePixels, sx = sampleX, sy = sampleY;
		int gw = gameW, hw = hiW, n = x1 - x0;
		rows(y0, y1, (ya, yb) -> {
			for (int y = ya; y < yb; y++) {
				int o = y * gw, h = sy[y] * hw;
				for (int x = x0; x < x1; x++) {
					game[o + x] = hi[h + sx[x]] & 0xFFFFFF;
				}
				if (n > 0) {
					System.arraycopy(game, o + x0, down, o + x0, n);
				}
			}
		});
	}

	/** The [down] whose pixels outside the viewport [edgeX0, edgeX1) x [edgeY0, edgeY1) are known to be -1 ([reduce]). */
	private static int[] edged;
	private static int edgeX0, edgeY0, edgeX1, edgeY1;

	/** Rows [y0, y1), a piece at a time. */
	interface Rows {
		void run(int y0, int y1);
	}

	/**
	 * [work] on the rows [y0, y1): many rows are cut into bands done at once on the computer's
	 * cores (as AcademySharpStretch.fillRows; each row's work must not depend on another's), few on the game's thread.
	 */
	static void rows(int y0, int y1, Rows work) {
		int bands = (y1 - y0 + AcademySharpStretch.BAND - 1) / AcademySharpStretch.BAND;
		if (bands < 4 || java.util.concurrent.ForkJoinPool.getCommonPoolParallelism() < 2) {
			if (y1 > y0) {
				work.run(y0, y1);
			}
			return;
		}
		java.util.stream.IntStream.range(0, bands).parallel().forEach(b -> {
			int ya = y0 + b * AcademySharpStretch.BAND;
			work.run(ya, Math.min(y1, ya + AcademySharpStretch.BAND));
		});
	}
}
