package rt4;

/**
 * academy: what making an item takes, as the world sends it for the Make-X menu and the anvil (the server's
 * content.skill.MakeX.Recipe: "skill:level;item:amount,item:amount", ":1" after a material the belts hold), checked live
 * against the skill's level and the inventory; a material on the toolbelt (thread, a needle) is always there. An item whose recipe isn't met is greyed; hovering it, or clicking it (which pins it), shows its needs in
 * OSRS's pale-yellow tooltip over the item: the item, a row per material with have/need, and the level, red where
 * short. The windows say each frame which tooltip to show ([show]); [draw] draws it over the interfaces.
 */
public final class AcademyRecipe {
	private static final int INVENTORY = 93;
	static final String[] SKILLS = AcademyBankPresets.SKILL_NAMES;
	// the tooltip: OSRS's interface tooltip in the small font. A row's letters stand in rows CAP_TOP..CAP_BOTTOM of
	// its line (drawn at BASELINE); lines are PITCH apart; the rule under the name has RULE_GAP clear above and below
	// it, and the edge PAD_Y clear above the first line's letters and below the last's.
	static final int PAD_X = 4, PAD_Y = 4, PITCH = 13, RULE_GAP = 4, COLUMN_GAP = 10, BASELINE = 10, CAP_TOP = 1, CAP_BOTTOM = 8;
	private static final int BACK = 0xffffa0, EDGE = 0x000000, INK = 0x000000, SHORT = 0xb00000, RULE = 0xaaa064, PIN = 0xc80000;

	final int skill, level;
	final int[] items, amounts;
	final int[] extra; // notes and bag contents at menu open
	final boolean[] held; // on the belts: the world takes it from there

	AcademyRecipe(int skill, int level, int[] items, int[] amounts, boolean[] held, int[] extra) {
		this.extra = extra;
		this.skill = skill;
		this.level = level;
		this.items = items;
		this.amounts = amounts;
		this.held = held;
	}

	/** A recipe from the world's text; null for none (an item that is never greyed) or text this doesn't read. */
	static AcademyRecipe parse(String s) {
		if (s == null || s.isEmpty()) {
			return null;
		}
		try {
			int semi = s.indexOf(';'), colon = s.indexOf(':');
			String[] mats = s.substring(semi + 1).isEmpty() ? new String[0] : s.substring(semi + 1).split(",");
			int[] items = new int[mats.length], amounts = new int[mats.length];
			boolean[] held = new boolean[mats.length];
			int[] extra = new int[mats.length];
			for (int i = 0; i < mats.length; i++) {
				String[] m = mats[i].split(":");
				items[i] = Integer.parseInt(m[0]);
				amounts[i] = Integer.parseInt(m[1]);
				extra[i] = m.length > 3 ? Integer.parseInt(m[3]) : 0;
				held[i] = m.length > 2 && m[2].equals("1");
			}
			return new AcademyRecipe(Integer.parseInt(s.substring(0, colon)), Integer.parseInt(s.substring(colon + 1, semi)), items, amounts, held, extra);
		} catch (RuntimeException bad) {
			return null;
		}
	}

	/** Component c's text as a recipe, parsed again only when the text changes. */
	static AcademyRecipe of(Component c, AcademyRecipe last) {
		String s = c == null || c.text == null ? "" : c.text.toString();
		return last != null && s.equals(last.source) ? last : withSource(parse(s), s);
	}

	private String source;

	private static AcademyRecipe withSource(AcademyRecipe r, String s) {
		if (r != null) {
			r.source = s;
		}
		return r;
	}

	int levelNow() {
		return skill >= 0 && skill < PlayerSkillXpTable.boostedLevels.length ? PlayerSkillXpTable.boostedLevels[skill] : 0;
	}

	static int have(int item) {
		return Inv.getSlotTotal(INVENTORY, item);
	}

	/** Material i as counted: what the inventory holds, or at least what's needed when the belts hold it. */
	int have(int i, int carried) {
		carried += extra[i];
		return held[i] ? Math.max(carried, amounts[i]) : carried;
	}

	/** Whether the level is there and the inventory holds every material for at least one. */
	boolean met() {
		if (levelNow() < level) {
			return false;
		}
		for (int i = 0; i < items.length; i++) {
			if (have(i, have(items[i])) < amounts[i]) {
				return false;
			}
		}
		return true;
	}

	/** The tooltip's rows under the name: per material {name, "have/need", short?}, then {skill level, "(you: L)" when short, short?}. */
	String[][] rows() {
		String[][] out = new String[items.length + 1][];
		for (int i = 0; i < items.length; i++) {
			JagString n = ObjTypeList.get(items[i]).name;
			int h = have(i, have(items[i]));
			out[i] = new String[] {n == null ? "?" : n.toString(), h + "/" + amounts[i], h < amounts[i] ? "1" : ""};
		}
		int now = levelNow();
		String name = skill >= 0 && skill < SKILLS.length ? SKILLS[skill] : "Level";
		out[items.length] = new String[] {name + " " + level, now < level ? "(you: " + now + ")" : "", now < level ? "1" : ""};
		return out;
	}

	// ---- the tooltip this frame ----

	private static AcademyRecipe shown;
	private static String shownName;
	private static int anchorX, anchorY, anchorW, anchorH;
	private static boolean pinned;

	/** Shows r's needs over the item at screen x, y (w x h) this frame; pinned outlines the item in red. */
	static void show(AcademyRecipe r, String name, int x, int y, int w, int h, boolean pin) {
		shown = r;
		shownName = name;
		anchorX = x;
		anchorY = y;
		anchorW = w;
		anchorH = h;
		pinned = pin;
	}

	/** The first row's top under the name's line at 0: the name's letters, RULE_GAP, the rule, RULE_GAP, the row's letters. */
	static int firstRow() {
		return CAP_BOTTOM + 1 + RULE_GAP + 1 + RULE_GAP - CAP_TOP;
	}

	/** The tooltip's height for n rows under the name: the edges, PAD_Y, the lines, PAD_Y. */
	static int height(int rows) {
		return 1 + PAD_Y + firstRow() + (rows - 1) * PITCH + CAP_BOTTOM + 1 + PAD_Y + 1 - CAP_TOP;
	}

	/** Every frame after the interfaces: the tooltip a window asked for, if any. */
	public static void draw() {
		AcademyRecipe r = shown;
		shown = null;
		Font font = Fonts.p11Full;
		if (lastW > 0) {
			InterfaceList.redrawScreen(lastX, lastW, lastY, lastH); // where it was: redrawn without it, or under it again
			lastW = 0;
		}
		if (r == null || font == null) {
			return;
		}
		if (pinned) {
			SoftwareRaster.drawRect(anchorX, anchorY, anchorW, anchorH, PIN);
			SoftwareRaster.drawRect(anchorX + 1, anchorY + 1, anchorW - 2, anchorH - 2, PIN);
		}
		String[][] rows = r.rows();
		int left = font.getStringWidth(JagString.of(shownName)), right = 0;
		for (String[] row : rows) {
			left = Math.max(left, font.getStringWidth(JagString.of(row[0])));
			right = Math.max(right, row[1].isEmpty() ? 0 : font.getStringWidth(JagString.of(row[1])));
		}
		int w = 2 * PAD_X + left + (right > 0 ? COLUMN_GAP + right : 0), h = height(rows.length);
		int x = Math.max(0, Math.min(anchorX + (anchorW - w) / 2, GameShell.canvasWidth - w));
		int y = anchorY - h - 2;
		if (y < 0) {
			y = anchorY + anchorH + 2;
		}
		SoftwareRaster.fillRect(x, y, w, h, BACK);
		SoftwareRaster.drawRect(x, y, w, h, EDGE);
		int top = y + 1 + PAD_Y - CAP_TOP; // the name's line
		font.renderLeft(JagString.of(shownName), x + PAD_X, top + BASELINE, INK, -1);
		SoftwareRaster.drawHorizontalLine(x + PAD_X - 1, top + CAP_BOTTOM + 1 + RULE_GAP, w - 2 * PAD_X + 2, RULE);
		top += firstRow();
		for (String[] row : rows) {
			int c = row[2].isEmpty() ? INK : SHORT;
			font.renderLeft(JagString.of(row[0]), x + PAD_X, top + BASELINE, c, -1);
			if (!row[1].isEmpty()) {
				font.renderRight(JagString.of(row[1]), x + w - PAD_X, top + BASELINE, c, -1);
			}
			top += PITCH;
		}
		InterfaceList.redrawScreen(x, w, y, h);
		lastX = x - 3;
		lastY = y - 3;
		lastW = w + 6;
		lastH = h + 6 + anchorH + 6; // and the pin's outline under it
	}

	private static int lastX, lastY, lastW, lastH;
}
