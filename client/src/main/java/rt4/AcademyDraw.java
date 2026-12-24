package rt4;

/** academy: SoftwareRaster's calls for the academy's own windows, drawn by OpenGL in HD, where SoftwareRaster draws nothing seen. */
final class AcademyDraw {
	static void fillRect(int x, int y, int w, int h, int color) {
		if (GlRenderer.enabled) {
			GlRaster.fillRect(x, y, w, h, color);
		} else {
			SoftwareRaster.fillRect(x, y, w, h, color);
		}
	}

	static void fillRectAlpha(int x, int y, int w, int h, int color, int alpha) {
		if (GlRenderer.enabled) {
			GlRaster.fillRectAlpha(x, y, w, h, color, alpha);
		} else {
			SoftwareRaster.fillRectAlpha(x, y, w, h, color, alpha);
		}
	}

	static void drawRect(int x, int y, int w, int h, int color) {
		if (GlRenderer.enabled) {
			GlRaster.drawRect(x, y, w, h, color);
		} else {
			SoftwareRaster.drawRect(x, y, w, h, color);
		}
	}

	static void drawRectAlpha(int x, int y, int w, int h, int color, int alpha) {
		if (GlRenderer.enabled) {
			GlRaster.drawRectAlpha(x, y, w, h, color, alpha);
		} else {
			SoftwareRaster.drawRectAlpha(x, y, w, h, color, alpha);
		}
	}

	static void drawHorizontalLine(int x, int y, int length, int color) {
		if (GlRenderer.enabled) {
			GlRaster.drawHorizontalLine(x, y, length, color);
		} else {
			SoftwareRaster.drawHorizontalLine(x, y, length, color);
		}
	}

	static void drawVerticalLine(int x, int y, int length, int color) {
		if (GlRenderer.enabled) {
			GlRaster.drawVerticalLine(x, y, length, color);
		} else {
			SoftwareRaster.drawVerticalLine(x, y, length, color);
		}
	}

	static void setClip(int left, int top, int right, int bottom) {
		if (GlRenderer.enabled) {
			GlRaster.setClip(left, top, right, bottom);
		} else {
			SoftwareRaster.setClip(left, top, right, bottom);
		}
	}

	static void resetClip() {
		if (GlRenderer.enabled) {
			GlRaster.resetClipRegion();
		} else {
			SoftwareRaster.resetClip();
		}
	}

	static void saveClip(int[] clip) {
		if (GlRenderer.enabled) {
			clip[0] = GlRaster.clipLeft;
			clip[1] = GlRaster.clipTop;
			clip[2] = GlRaster.clipRight;
			clip[3] = GlRaster.clipBottom;
		} else {
			SoftwareRaster.saveClip(clip);
		}
	}

	static void restoreClip(int[] clip) {
		if (GlRenderer.enabled) {
			GlRaster.setClip(clip[0], clip[1], clip[2], clip[3]);
		} else {
			SoftwareRaster.restoreClip(clip);
		}
	}

	private static final java.util.Map<SoftwareSprite, Sprite> textures = new java.util.WeakHashMap<>();

	/** [s] as the mode draws it: in HD its texture, made once. */
	static Sprite sprite(SoftwareSprite s) {
		return s == null || !GlRenderer.enabled ? s : textures.computeIfAbsent(s, k -> k instanceof SoftwareAlphaSprite ? new GlAlphaSprite(k) : new GlSprite(k));
	}

	private AcademyDraw() {
	}
}
