package rt4;

import java.util.function.Function;

/**
 * academy: the skill tooltip of the Skills tab (interface 320, its script's box under component 202) gains two lines
 * from the XP Tracker: "Xp/hour:" and "Level in:" for its time to the next level (RuneLite's TTL), on the game's own paper,
 * border and font. The tracker starts over when the character in the client changes (a watch included), so its figures
 * are always this character's; with no XP gained in the skill this session the tooltip is the game's.
 */
public final class AcademySkillHover {
	private static final int TAB = 320;
	private static final int TOOLTIP = TAB << 16 | 202;
	private static final int ROOT = TAB << 16;
	/** The script's rows are this far apart. */
	private static final int ROW = 17;

	/** The XP Tracker's figures of a skill by its name on the tooltip, null with none this session; null while the tracker is off. */
	public static volatile Function<String, Rate> rates;

	/** A skill's XP an hour and time to the next level, as the XP Tracker's panel has them. */
	public static final class Rate {
		private final int xpHour;
		private final String timeToLevel;

		public Rate(int xpHour, String timeToLevel) {
			this.xpHour = xpHour;
			this.timeToLevel = timeToLevel;
		}

		public int xpHour() {
			return xpHour;
		}

		public String timeToLevel() {
			return timeToLevel;
		}
	}

	private static int boxX, boxY, boxFrame = -1, tabY, tabH;

	/** A component was drawn: the tooltip's box and the tab, where they are this frame. */
	static void drawn(Component c, int x, int y) {
		if (c.id == TOOLTIP && c.createdComponentId == 0) {
			boxX = x;
			boxY = y;
			boxFrame = AcademyOsrsUi.frame();
		} else if (c.id == ROOT && c.createdComponentId < 0) {
			tabY = y;
			tabH = c.height;
		}
	}

	/** After the interfaces: the open skill tooltip again, two lines taller, kept inside the tab. */
	public static void draw() {
		Function<String, Rate> rate = rates;
		if (rate == null || boxFrame != AcademyOsrsUi.frame()) {
			return;
		}
		Component tip = InterfaceList.getComponent(TOOLTIP);
		Component[] cc = tip == null ? null : tip.createdComponents;
		if (cc == null || cc.length < 9 || cc[0] == null || cc[1] == null || cc[2] == null || cc[7] == null || cc[8] == null
				|| cc[2].text == null || cc[8].text == null || !"Remainder:".equals(String.valueOf(cc[7].text))) {
			return;
		}
		String title = cc[2].text.toString();
		int colon = title.indexOf(':');
		if (colon <= 0) {
			return;
		}
		String[][] more = lines(rate.apply(title.substring(0, colon)), parse(cc[8].text.toString()));
		if (more.length == 0) {
			return;
		}
		Component box = cc[0], edge = cc[1];
		int extra = more.length * ROW;
		int y = boxY;
		if (tabH > 0 && y + box.height + extra > tabY + tabH) {
			y = Math.max(tabY, tabY + tabH - box.height - extra);
		}
		int dy = y - boxY;
		rect(boxX, y, box.width, box.height + extra, box.color, box.filled);
		rect(boxX + edge.x - box.x, y + edge.y - box.y, edge.width, edge.height + extra, edge.color, edge.filled);
		Component last = cc[8];
		for (int i = 2; i < cc.length; i++) {
			if (cc[i] != null && cc[i].type == 4 && cc[i].text != null) {
				text(cc[i], cc[i].text, boxX + cc[i].x - box.x, boxY + cc[i].y - box.y + dy);
			}
		}
		Component label = cc[7];
		for (int i = 0; i < more.length; i++) {
			int ty = boxY + last.y - box.y + dy + (i + 1) * ROW;
			text(label, JagString.of(more[i][0]), boxX + label.x - box.x, ty);
			text(last, JagString.of(more[i][1]), boxX + last.x - box.x, ty);
		}
	}

	/** The lines for a skill's [rate] with [remainder] XP to the next level (none at the top level); none without a rate. */
	static String[][] lines(Rate rate, int remainder) {
		if (rate == null || rate.xpHour <= 0) {
			return new String[0][];
		}
		String[] xp = {"Xp/hour:", String.format("%,d", rate.xpHour)};
		return remainder <= 0 ? new String[][] {xp} : new String[][] {xp, {"Level in:", rate.timeToLevel}};
	}

	private static void text(Component like, JagString s, int x, int y) {
		Font f = like.getFont(Sprites.nameIcons);
		if (f != null) {
			f.drawInterfaceText(s, x, y, like.width, like.height, like.color, like.shadowed ? 0 : -1, like.halign, like.valign, like.vpadding);
		}
	}

	private static void rect(int x, int y, int w, int h, int colour, boolean filled) {
		if (GlRenderer.enabled) {
			if (filled) {
				GlRaster.fillRect(x, y, w, h, colour);
			} else {
				GlRaster.drawRect(x, y, w, h, colour);
			}
		} else if (filled) {
			SoftwareRaster.fillRect(x, y, w, h, colour);
		} else {
			SoftwareRaster.drawRect(x, y, w, h, colour);
		}
	}

	private static int parse(String digits) {
		try {
			return Integer.parseInt(digits.trim().replace(",", ""));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private AcademySkillHover() {
	}
}
