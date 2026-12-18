package rt4;

/**
 * academy: the standard renderer's scene clear with less work, to the same end. ScriptRunner.renderGameScene blacks out
 * the whole viewport before the world is drawn, one pixel at a time (SoftwareRaster.fillRect); [scene] writes the same
 * black to the same pixels a row at a time, many rows on all cores (AcademyHiRes.rows). AcademyClearTest compares it
 * with the game's own.
 */
public final class AcademyClear {
	private AcademyClear() {
	}

	/**
	 * The viewport [x, y, w, h] of the frame being drawn, black, within the raster's clip: what
	 * SoftwareRaster.fillRect(x, y, w, h, 0) writes. True when it is done (also when AcademyHiRes.begin has cleared the
	 * sharp 3D world's own picture, which is drawn in the viewport's place); false: the caller clears it itself.
	 */
	public static boolean scene(int x, int y, int w, int h) {
		if (AcademyHiRes.cleared()) {
			return true;
		}
		final int[] pixels = SoftwareRaster.pixels;
		final int width = SoftwareRaster.width;
		if (pixels == null || width <= 0) {
			return false;
		}
		if (x < SoftwareRaster.clipLeft) {
			w -= SoftwareRaster.clipLeft - x;
			x = SoftwareRaster.clipLeft;
		}
		if (y < SoftwareRaster.clipTop) {
			h -= SoftwareRaster.clipTop - y;
			y = SoftwareRaster.clipTop;
		}
		if (x + w > SoftwareRaster.clipRight) {
			w = SoftwareRaster.clipRight - x;
		}
		if (y + h > SoftwareRaster.clipBottom) {
			h = SoftwareRaster.clipBottom - y;
		}
		if (w <= 0 || h <= 0) {
			return true; // nothing inside the clip: fillRect writes nothing either
		}
		if (x < 0 || y < 0 || x + w > width || (long) (y + h - 1) * width + x + w > pixels.length) {
			return false; // a clip past the picture: left to the game's own loop
		}
		final int left = x, right = x + w;
		AcademyHiRes.rows(y, y + h, (y0, y1) -> {
			for (int row = y0; row < y1; row++) {
				java.util.Arrays.fill(pixels, row * width + left, row * width + right, 0);
			}
		});
		return true;
	}
}
