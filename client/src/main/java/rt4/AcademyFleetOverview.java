package rt4;

import java.util.Arrays;

/**
 * academy: the world map further out than its own closest-to-whole zoom, for the Fleet view's Command. The map's renderer
 * leaves tiles out where one is less than a pixel, which shimmers as the map moves; so the whole map is drawn once at a
 * pixel a tile, and each further zoom is that picture made smaller, every pixel the mean of its tiles.
 */
final class AcademyFleetOverview {
	/** The zoom of a pixel a tile: from here out the picture is used. */
	static final float FROM = 2F;

	private static Object of; // the loaded map the picture is of
	private static int[] whole, small, view;
	private static int smallW, smallH;
	private static float smallZoom;
	private static int sea; // the map's commonest colour, all round it too

	private AcademyFleetOverview() {
	}

	/** In area t, centred on map unit mapX, mapY at [zoom], as AcademyFleet.map draws the nearer ones; the names with it. */
	static void draw(int[] t, int mapX, int mapY, float zoom) {
		int w = t[2], h = t[3], hw = (int) (w / zoom), hh = (int) (h / zoom), left = mapX - hw, top = mapY - hh;
		picture(zoom);
		if (view == null || view.length != w * h) {
			view = new int[w * h];
		}
		int[] cols = new int[w];
		for (int x = 0; x < w; x++) {
			cols[x] = (int) Math.floor((left + (x + 0.5) * 2 * hw / w) * zoom / 2);
		}
		for (int y = 0; y < h; y++) {
			int row = (int) Math.floor((top + (y + 0.5) * 2 * hh / h) * zoom / 2);
			if (row < 0 || row >= smallH) {
				Arrays.fill(view, y * w, y * w + w, sea);
				continue;
			}
			for (int x = 0; x < w; x++) {
				view[y * w + x] = cols[x] < 0 || cols[x] >= smallW ? sea : small[row * smallW + cols[x]];
			}
		}
		if (GlRenderer.enabled) {
			raster(view, w, h, () -> AcademyFleet.labels(0, 0, w, h, left, top, left + 2 * hw, top + 2 * hh, zoom));
			GlRaster.drawPixels(view, t[0], t[1], w, h);
			return;
		}
		int l = Math.max(t[0], SoftwareRaster.clipLeft), r = Math.min(t[0] + w, SoftwareRaster.clipRight);
		for (int y = Math.max(t[1], SoftwareRaster.clipTop); l < r && y < Math.min(t[1] + h, SoftwareRaster.clipBottom); y++) {
			System.arraycopy(view, (y - t[1]) * w + l - t[0], SoftwareRaster.pixels, y * SoftwareRaster.width + l, r - l);
		}
		AcademyFleet.labels(t[0], t[1], t[0] + w, t[1] + h, left, top, left + 2 * hw, top + 2 * hh, zoom);
	}

	private static void picture(float zoom) {
		int w = WorldMap.width, h = WorldMap.length;
		if (of != WorldMap.blendedUnderlayColors) {
			whole = new int[w * h];
			raster(whole, w, h, () -> {
				WorldMap.renderMapViewport(w, 0, w, 0, 0, h, h, 0);
				java.util.Map<Integer, Integer> seen = new java.util.HashMap<>();
				for (int x = 0; x < w; x += 8) {
					for (int y = 0; y < h; y += 8) {
						if (WorldMap.blendedUnderlayColors[x >> 6][y >> 6] != null) {
							seen.merge(whole[y * w + x], 1, Integer::sum);
						}
					}
				}
				sea = java.util.Collections.max(seen.entrySet(), java.util.Map.Entry.comparingByValue()).getKey();
				for (int x = 0; x < w; x += 64) { // where the map has nothing the renderer draws a chequer, which would not shrink evenly
					for (int y = 0; y < h; y += 64) {
						if (WorldMap.blendedUnderlayColors[x >> 6][y >> 6] == null) {
							SoftwareRaster.fillRect(x, y, 64, 64, sea);
						}
					}
				}
			});
			of = WorldMap.blendedUnderlayColors;
			smallZoom = 0;
		}
		if (smallZoom != zoom) {
			smallW = Math.max(1, (int) (w * zoom / 2));
			smallH = Math.max(1, (int) (h * zoom / 2));
			small = shrink(whole, w, h, smallW, smallH);
			smallZoom = zoom;
		}
	}

	/** [act] drawing in software into [px], w by h; what was drawn to before is again after it. */
	private static void raster(int[] px, int w, int h, Runnable act) {
		int[] was = SoftwareRaster.pixels, clip = {SoftwareRaster.clipLeft, SoftwareRaster.clipTop, SoftwareRaster.clipRight, SoftwareRaster.clipBottom};
		int wasW = SoftwareRaster.width, wasH = SoftwareRaster.height;
		SoftwareRaster.setSize(px, w, h);
		act.run();
		SoftwareRaster.setSize(was, wasW, wasH);
		SoftwareRaster.setClip(clip[0], clip[1], clip[2], clip[3]);
	}

	/** [from], w by h, as tw by th (no larger): each pixel the mean of those it stands for. */
	static int[] shrink(int[] from, int w, int h, int tw, int th) {
		int[] to = new int[tw * th];
		for (int y = 0; y < th; y++) {
			int y1 = (int) ((long) y * h / th), y2 = (int) ((long) (y + 1) * h / th);
			for (int x = 0; x < tw; x++) {
				int x1 = (int) ((long) x * w / tw), x2 = (int) ((long) (x + 1) * w / tw), r = 0, g = 0, b = 0, n = (y2 - y1) * (x2 - x1);
				for (int j = y1; j < y2; j++) {
					for (int i = x1; i < x2; i++) {
						int c = from[j * w + i];
						r += c >> 16 & 0xFF;
						g += c >> 8 & 0xFF;
						b += c & 0xFF;
					}
				}
				to[y * tw + x] = r / n << 16 | g / n << 8 | b / n;
			}
		}
		return to;
	}
}
