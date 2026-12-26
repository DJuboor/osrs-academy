package rt4;

/**
 * academy: scrollbars drawn with OSRS's sprites (sprites/osrs, ids SpriteLoader.OSRS_BASE + OSRS id): the arrows (773 up,
 * 788 down), a track of 792 tiles and a thumb of 789 top, 790 middle tiles and 791 bottom. The geometry is 530's own
 * (Cs1ScriptRunner.renderScrollbar): 16 wide, 16 px arrows, the thumb's height and place from the scroll range.
 */
public final class AcademyScrollbar {
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792;
	private static final java.util.Map<Integer, Sprite> sprites = new java.util.HashMap<>();

	// HD draws GlSprites of the same pixels, kept apart from the software ones (the renderer can change in play)
	private static Sprite sprite(int id) {
		int key = GlRenderer.enabled ? -id : id;
		Sprite s = sprites.get(key);
		if (s == null) {
			SoftwareSprite soft = SpriteLoader.loadSoftwareSprite(0, InterfaceList.spriteProvider, SpriteLoader.OSRS_BASE + id);
			if (soft != null) {
				s = GlRenderer.enabled ? new GlSprite(soft) : soft;
				sprites.put(key, s);
			}
		}
		return s;
	}

	/** Draws the scrollbar; false when a sprite is missing, and 530's own is drawn instead. */
	public static boolean render(int scrollY, int scrollMax, int x, int y, int height) {
		Sprite up = sprite(UP), down = sprite(DOWN), top = sprite(THUMB_TOP), middle = sprite(THUMB_MIDDLE), bottom = sprite(THUMB_BOTTOM), track = sprite(TRACK);
		if (up == null || down == null || top == null || middle == null || bottom == null || track == null) {
			return false;
		}
		int thumbHeight = Math.max(10, height * (height - 32) / scrollMax);
		int thumbY = y + 16 + scrollY * (height - thumbHeight - 32) / (scrollMax - height);
		int[] clip = new int[4];
		saveClip(clip); // the interface's own clip, kept around the tiles' clips
		clip(clip, x, y + 16, x + 16, y + height - 16);
		for (int ty = y + 16; ty < y + height - 16; ty += track.height) {
			track.render(x, ty);
		}
		clip(clip, x, thumbY, x + 16, thumbY + thumbHeight);
		for (int ty = thumbY; ty < thumbY + thumbHeight; ty += middle.height) {
			middle.render(x, ty);
		}
		restoreClip(clip);
		top.render(x, thumbY);
		bottom.render(x, thumbY + thumbHeight - bottom.height);
		up.render(x, y);
		down.render(x, y + height - 16);
		return true;
	}

	/** Narrows drawing to a box inside the saved clip [outer]. */
	static void clip(int[] outer, int left, int top, int right, int bottom) {
		left = Math.max(left, outer[0]);
		top = Math.max(top, outer[1]);
		right = Math.min(right, outer[2]);
		bottom = Math.min(bottom, outer[3]);
		if (GlRenderer.enabled) {
			GlRaster.setClip(left, top, right, bottom);
		} else {
			SoftwareRaster.setClip(left, top, right, bottom);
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

	private AcademyScrollbar() {
	}
}
