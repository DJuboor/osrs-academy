package rt4;

/**
 * academy: OSRS's scrollbar beside a scrolled if3 layer, made of sprite components (530 draws a scrollbar only for its own
 * plain layers, which do not draw if3 children): the arrows (773 up, 788 down), a track of 792 tiles and a thumb of 789
 * top, 790 middle tiles and 791 bottom, sized and placed from the layer's scroll range each frame, as 530's geometry
 * (Cs1ScriptRunner.renderScrollbar). The wheel scrolls the layer (its owner calls wheel()).
 */
final class AcademyListBar {
	private static final int UP = 773, DOWN = 788, THUMB_TOP = 789, THUMB_MIDDLE = 790, THUMB_BOTTOM = 791, TRACK = 792, W = 16;
	final Component list;
	private final Component track, thumb, top, bottom, up, down;

	AcademyListBar(AcademyOsrsUi ui, Component parent, Component list) {
		this.list = list;
		track = ui.sprite(parent, AcademyOsrsUi.osrs(TRACK), 0, 0, W, 0);
		track.spriteTiling = true;
		thumb = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_MIDDLE), 0, 0, W, 0);
		thumb.spriteTiling = true;
		top = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_TOP), 0, 0, W, 5);
		bottom = ui.sprite(parent, AcademyOsrsUi.osrs(THUMB_BOTTOM), 0, 0, W, 5);
		up = ui.sprite(parent, AcademyOsrsUi.osrs(UP), 0, 0, W, 16);
		down = ui.sprite(parent, AcademyOsrsUi.osrs(DOWN), 0, 0, W, 16);
	}

	/** The thumb's height and top (from the track's top) for a list h tall scrolled to y of max. */
	static int[] thumb(int h, int y, int max) {
		int track = h - 32, th = max <= h ? track : Math.max(10, track * h / max);
		int ty = max <= h ? 0 : y * (track - th) / (max - h);
		return new int[] {th, ty};
	}

	/** Each frame: beside the list, its right edge at x, or hidden with it. */
	void update(int x) {
		boolean shown = !list.hidden;
		for (Component c : new Component[] {track, thumb, top, bottom, up, down}) {
			c.hidden = !shown;
			c.x = c.baseX = x;
		}
		if (!shown) {
			return;
		}
		int y = list.y, h = list.height;
		int[] t = thumb(h, list.scrollY, list.scrollMaxV);
		place(up, y, 16);
		place(down, y + h - 16, 16);
		place(track, y + 16, h - 32);
		place(top, y + 16 + t[1], 5);
		place(thumb, y + 16 + t[1] + 5, Math.max(0, t[0] - 10));
		place(bottom, y + 16 + t[1] + t[0] - 5, 5);
	}

	/** Hidden this frame (a list that fits needs no bar). */
	void hide() {
		for (Component c : new Component[] {track, thumb, top, bottom, up, down}) {
			c.hidden = true;
		}
	}

	private static void place(Component c, int y, int h) {
		c.y = c.baseY = y;
		c.height = c.baseHeight = h;
	}

	/** The wheel over the list scrolls it; true when it did. */
	boolean wheel(AcademyOsrsUi ui, int step) {
		if (list.hidden || list.scrollMaxV <= list.height || !ui.over(list)) {
			return false;
		}
		list.scrollY = Math.max(0, Math.min(list.scrollMaxV - list.height, list.scrollY + MouseWheel.wheelRotation * step));
		return true;
	}
}
